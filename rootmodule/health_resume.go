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

type resumeDetector struct {
	lastAwake       time.Time
	lastBoot        time.Duration
	lastWake        time.Time
	displayOffSince time.Time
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
		return !offSince.IsZero() && now.Sub(offSince) > resumeWindow && r.markWake(now)
	default:
		r.displayOffSince = time.Time{}
		return false
	}
}

func (r *resumeDetector) pollWake(ctx context.Context, now time.Time, displayPowerAvailable bool) bool {
	resumed := r.poll(now)
	if !displayPowerAvailable {
		return resumed
	}
	probe, cancel := context.WithTimeout(ctx, time.Second)
	defer cancel()
	data, err := exec.CommandContext(probe, "/system/bin/dumpsys", "-t", "1", "power").Output()
	if err != nil {
		data = nil
	}
	display := r.observeDisplay(now, string(data))
	return resumed || display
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
