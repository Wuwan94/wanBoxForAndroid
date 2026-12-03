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
