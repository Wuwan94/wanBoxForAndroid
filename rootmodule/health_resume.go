// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"os"
	"os/exec"
	"strings"
	"time"
)

const resumeWindow = 30 * time.Second

// B5：dumpsys power 原本每 5 秒常驻调用一次（每日约 17,280 次），耗电明显。
// 现在只在「需要判定息屏/唤醒」的窗口内查询：
//   - /proc/uptime 已经判定为唤醒 → 不需要再查；
//   - 正在跟踪一段熄屏（displayOffSince 非零）→ 需要查是否已亮屏；
//   - 距上次查询不足 displayPollInterval → 不查。
// 稳态（屏幕常亮、无熄屏跟踪）下查询频率降到每 displayPollInterval 一次。
//
// 每日调用次数估算：屏幕常亮且无熄屏跟踪时每 30 秒 1 次 = 2,880 次/日；
// 存在熄屏跟踪时最多每 5 秒 1 次（与 tick 同频）。相比原 17,280 次/日
// 下降约 83%（稳态）到 0（/proc/uptime 已判定唤醒时）。
const displayPollInterval = 30 * time.Second

type resumeDetector struct {
	lastAwake       time.Time
	lastBoot        time.Duration
	lastWake        time.Time
	displayOffSince time.Time
	// lastDisplayPoll 是上次执行 dumpsys 的时间，用于 B5 的查询节流。
	lastDisplayPoll time.Time
}

// Linux /proc/uptime includes suspend, whereas Go's monotonic clock does not.
// Normal scheduler delays advance both clocks and must not count as sleep.
func (r *resumeDetector) observe(awake time.Time, boot time.Duration) bool {
	previousAwake, previousBoot := r.lastAwake, r.lastBoot
	r.lastAwake, r.lastBoot = awake, boot
	if previousAwake.IsZero() || boot < previousBoot || awake.Before(previousAwake) || boot-previousBoot-awake.Sub(previousAwake) < resumeWindow {
		return false
	}
	return r.markWake(awake)
}

func (r *resumeDetector) markWake(awake time.Time) bool {
	if !r.lastWake.IsZero() && awake.Sub(r.lastWake) < resumeWindow {
		return false
	}
	r.lastWake = awake
	return true
}

func (r *resumeDetector) poll(awake time.Time) bool {
	data, err := os.ReadFile("/proc/uptime")
	if err == nil {
		if raw, _, ok := strings.Cut(string(data), " "); ok {
			if boot, err := time.ParseDuration(raw + "s"); err == nil && boot >= 0 {
				return r.observe(awake, boot)
			}
		}
	}
	// Rebaseline after a read failure rather than guessing when a wake occurred.
	r.lastAwake = time.Time{}
	return false
}

// Android's global power state treats doze (including always-on display) as
// non-interactive. Missing or contradictory data cannot establish a transition.
//
// B5/P3：dumpsys 失败一次或状态矛盾时 MUST NOT 清掉熄屏起点——否则一次抖动
// 就会让已累积的熄屏时长归零，唤醒判定永远达不到阈值。阈值也改为精确的
// 30 秒（>=），不再因 5 秒 tick 落在 30–35 秒之间。
func (r *resumeDetector) observeDisplay(now time.Time, dump string) bool {
	state := ""
	for _, line := range strings.Split(dump, "\n") {
		if value, ok := strings.CutPrefix(strings.TrimSpace(line), "mWakefulness="); ok {
			if state != "" && state != value {
				state = ""
				break
			}
			state = value
		}
	}
	switch state {
	case "Asleep", "Dozing":
		if r.displayOffSince.IsZero() || now.Before(r.displayOffSince) {
			r.displayOffSince = now
		}
		return false
	case "Awake":
		offSince := r.displayOffSince
		r.displayOffSince = time.Time{}
		return !offSince.IsZero() && now.Sub(offSince) >= resumeWindow && r.markWake(now)
	default:
		// 状态缺失或矛盾：保留已有熄屏起点，等待下一次可信观测。
		return false
	}
}

// needDisplayPoll 判定本次是否需要真的执行 dumpsys（B5 查询节流）。
func (r *resumeDetector) needDisplayPoll(now time.Time) bool {
	// 正在跟踪一段熄屏时必须查，否则无法得知何时亮屏。
	if !r.displayOffSince.IsZero() {
		return true
	}
	return r.lastDisplayPoll.IsZero() || now.Sub(r.lastDisplayPoll) >= displayPollInterval
}

func (r *resumeDetector) pollWake(ctx context.Context, now time.Time, displayPowerAvailable bool) bool {
	resumed := r.poll(now)
	// /proc/uptime 已经判定为唤醒时无需再付一次 dumpsys 的代价。
	if resumed || !displayPowerAvailable || !r.needDisplayPoll(now) {
		return resumed
	}
	r.lastDisplayPoll = now
	probe, cancel := context.WithTimeout(ctx, time.Second)
	defer cancel()
	data, err := exec.CommandContext(probe, "/system/bin/dumpsys", "-t", "1", "power").Output()
	if err != nil {
		// B5/P3：读取失败不得清掉熄屏起点，交给下一轮重试。
		return false
	}
	return r.observeDisplay(now, string(data))
}

// displayAsleep 判断屏幕当前是否处于休眠态（Asleep / Dozing）。
//
// D5：息屏时降低连接列表拉取与文件重写频率。连接轮询每 10 秒一次、
// 每次一个 su/HTTP 往返，息屏后用户看不到数据，却仍在持续消耗电量。
// 这里只做只读判断，不改动 resumeDetector 的唤醒状态机。
//
// 读不到 dumpsys（设备没有该命令或超时）时返回 false：按亮屏处理，
// 宁可多拉一次也不因探测失败而停止统计。
func displayAsleep(ctx context.Context) bool {
	if _, err := os.Stat("/system/bin/dumpsys"); err != nil {
		return false
	}
	probe, cancel := context.WithTimeout(ctx, time.Second)
	defer cancel()
	data, err := exec.CommandContext(probe, "/system/bin/dumpsys", "-t", "1", "power").Output()
	if err != nil {
		return false
	}
	state := ""
	for _, line := range strings.Split(string(data), "\n") {
		if value, ok := strings.CutPrefix(strings.TrimSpace(line), "mWakefulness="); ok {
			if state != "" && state != value {
				// 多个互相矛盾的读数：不可信，按亮屏处理。
				return false
			}
			state = value
		}
	}
	return state == "Asleep" || state == "Dozing"
}
