// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"testing"
	"time"

	N "github.com/sagernet/sing/common/network"
)

func TestSwitchBackExactlyTwoVerifiedRoundsAndCooldown(t *testing.T) {
	g := &URLTestGroup{tierTCP: newTierNetworkState()}
	gate := &g.tierTCP.gate
	failedAt := time.Unix(1000, 0)
	gate.lastFailure[0] = failedAt
	gate.consecutiveOK[0] = 1
	if g.canSwitchBackTo(N.NetworkTCP, 0, failedAt.Add(time.Minute)) {
		t.Fatal("one success cannot switch back")
	}
	gate.consecutiveOK[0]++
	if g.canSwitchBackTo(N.NetworkTCP, 0, failedAt.Add(time.Minute-time.Nanosecond)) {
		t.Fatal("two successes cannot bypass cooldown")
	}
	if !g.canSwitchBackTo(N.NetworkTCP, 0, failedAt.Add(time.Minute)) {
		t.Fatal("two successes and elapsed cooldown must permit switching back")
	}
}
