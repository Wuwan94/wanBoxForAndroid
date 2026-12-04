// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"testing"
	"time"
)

func TestResumeDetectorRequiresThirtySecondsOfSleepAndDebounces(t *testing.T) {
	base := time.Unix(42, 0)
	var resume resumeDetector
	for _, tc := range []struct {
		awake, boot time.Duration
		want        bool
	}{
		{0, 500 * time.Second, false},
		{5 * time.Second, 505 * time.Second, false},
		{10 * time.Second, 544 * time.Second, true},  // slept 34 s
		{15 * time.Second, 584 * time.Second, false}, // second wake in 5 awake seconds
		{40 * time.Second, 609 * time.Second, false},
		{45 * time.Second, 646 * time.Second, true},
	} {
		if got := resume.observe(base.Add(tc.awake), tc.boot); got != tc.want {
			t.Errorf("wake at awake=%v boot=%v: got %v want %v", tc.awake, tc.boot, got, tc.want)
		}
	}
}

// TestDisplayWakeUsesExactThirtySecondsAndKeepsOffStartOnFailure 覆盖 B5/P3：
//
//   - 息屏阈值精确到 30 秒（>=），不再因 5 秒 tick 落在 30–35 秒之间；
//   - dumpsys 失败一次或状态矛盾时 MUST NOT 清掉熄屏起点——旧实现会把
//     displayOffSince 归零，使已累积的熄屏时长作废、唤醒永远达不到阈值。
func TestDisplayWakeUsesExactThirtySecondsAndKeepsOffStartOnFailure(t *testing.T) {
	base := time.Unix(42, 0)
	var wake resumeDetector
	for _, tc := range []struct {
		seconds int
		dump    string
		want    bool
	}{
		{0, "  mWakefulness=Awake\n", false},
		{5, "  mWakefulness=Dozing\n", false},
		// 熄屏起点为 5s，35s 时恰好满 30 秒：按精确阈值应判定为唤醒。
		{35, "  mWakefulness=Awake\n", true},
		// 共享冷却期内不得二次唤醒（距上次唤醒 35s < 30s 之外的 30s 窗口）。
		{40, "  mWakefulness=Asleep\n", false},
		{75, "  mWakefulness=Awake\n", true},
		{80, "  mWakefulness=Asleep\n", false},
		// 读取失败/状态矛盾：不得清掉 80s 起的熄屏起点。
		{100, "power service unavailable", false},
		// 起点保留后，120s 距 80s 已满 40 秒 → 应判定为唤醒。
		{120, "  mWakefulness=Awake\n", true},
	} {
		if got := wake.observeDisplay(base.Add(time.Duration(tc.seconds)*time.Second), tc.dump); got != tc.want {
			t.Errorf("display wake at %ds: got %v want %v", tc.seconds, got, tc.want)
		}
	}
	var shared resumeDetector
	shared.observeDisplay(base, "mWakefulness=Asleep")
	shared.observe(base.Add(30*time.Second), 500*time.Second)
	if !shared.observe(base.Add(35*time.Second), 540*time.Second) {
		t.Fatal("expected suspend wake after sufficient sleep")
	}
	if shared.observeDisplay(base.Add(35*time.Second), "mWakefulness=Awake") {
		t.Fatal("same transition must not cause a second wake")
	}
}

// TestNeedDisplayPollThrottlesSteadyState 覆盖 B5 的 dumpsys 查询节流：
// 稳态（无熄屏跟踪）下每 displayPollInterval 才查一次；正在跟踪熄屏时必须查。
func TestNeedDisplayPollThrottlesSteadyState(t *testing.T) {
	base := time.Unix(42, 0)
	var detector resumeDetector

	if !detector.needDisplayPoll(base) {
		t.Fatal("first poll must be allowed")
	}
	detector.lastDisplayPoll = base
	if detector.needDisplayPoll(base.Add(5 * time.Second)) {
		t.Fatal("B5: steady state polled dumpsys again within the throttle interval")
	}
	if !detector.needDisplayPoll(base.Add(displayPollInterval)) {
		t.Fatal("poll must be allowed once the throttle interval elapsed")
	}

	// 正在跟踪熄屏时必须查询，否则无法得知何时亮屏。
	detector.displayOffSince = base
	if !detector.needDisplayPoll(base.Add(time.Second)) {
		t.Fatal("B5: display-off tracking must not be throttled")
	}
}
