// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"os"
	"strings"
	"time"
)

const resumeWindow = 30 * time.Second

type resumeDetector struct {
	lastAwake time.Time
	lastBoot  time.Duration
	lastWake  time.Time
}

// Linux /proc/uptime includes suspend, whereas Go's monotonic clock does not.
// Normal scheduler delays advance both clocks and must not count as sleep.
func (r *resumeDetector) observe(awake time.Time, boot time.Duration) bool {
	previousAwake, previousBoot := r.lastAwake, r.lastBoot
	r.lastAwake, r.lastBoot = awake, boot
	if previousAwake.IsZero() || boot < previousBoot || awake.Before(previousAwake) || boot-previousBoot-awake.Sub(previousAwake) < resumeWindow {
		return false
	}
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
