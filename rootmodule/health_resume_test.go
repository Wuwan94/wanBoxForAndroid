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

func TestDisplayWakeRequiresMoreThanThirtySecondsAndSharesResumeCooldown(t *testing.T) {
	base := time.Unix(42, 0)
	var wake resumeDetector
	for _, tc := range []struct {
		seconds int
		dump    string
		want    bool
	}{
		{0, "  mWakefulness=Awake\n", false},
		{5, "  mWakefulness=Dozing\n", false},
		{35, "  mWakefulness=Awake\n", false},
		{40, "  mWakefulness=Asleep\n", false},
		{75, "  mWakefulness=Awake\n", true},
		{80, "  mWakefulness=Asleep\n", false},
		{100, "power service unavailable", false},
		{120, "  mWakefulness=Awake\n", false},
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
