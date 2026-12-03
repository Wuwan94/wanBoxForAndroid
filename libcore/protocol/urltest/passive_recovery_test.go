// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"errors"
	"testing"
	"time"

	N "github.com/sagernet/sing/common/network"

	"github.com/sagernet/sing-box/adapter"
)

func TestWatchdogProbesCurrentAndSwitchesOnlyToVerifiedBackup(t *testing.T) {
	for _, failed := range []bool{false, true} {
		primary, backup := tierMemberTCP("current [T1]"), tierMemberTCP("verified [T2]")
		group := tierGroup(t, primary, backup)
		storeTierHistory(t, group, primary.Tag(), 30)
		storeTierHistory(t, group, backup.Tag(), 60)
		group.selectedOutboundTCP = primary
		var probes []string
		closed := false
		group.confirmPassiveStall(primary, group.tierTCP.gate.epoch, func() bool { return true }, func() { closed = true }, func(_ context.Context, member adapter.Outbound) (uint16, error) {
			probes = append(probes, member.Tag())
			if failed && member == primary {
				return 0, errors.New("no response")
			}
			return 40, nil
		})
		if !failed && (group.selectedOutboundTCP != primary || closed || len(probes) != 1) {
			t.Fatalf("responsive current node must not be interrupted or replaced: %v, closed=%v", probes, closed)
		}
		if failed && (group.selectedOutboundTCP != backup || !closed || len(probes) != 2 || probes[0] != primary.Tag() || probes[1] != backup.Tag()) {
			t.Fatalf("only a verified backup can replace and interrupt the stalled flow: %v, closed=%v", probes, closed)
		}
	}
}

func TestWatchdogRechecksCurrentCarrierAfterOneFailedProbeWithRecentTraffic(t *testing.T) {
	primary, backup := tierMemberTCP("current [T1]"), tierMemberTCP("verified [T2]")
	group := tierGroup(t, primary, backup)
	storeTierHistory(t, group, primary.Tag(), 30)
	storeTierHistory(t, group, backup.Tag(), 60)
	group.performUpdateCheck()
	group.recordBulkTraffic(primary.Tag(), time.Now(), 4, false)
	var probes []string
	group.confirmPassiveStall(primary, group.tierTCP.gate.epoch, func() bool { return true }, func() { t.Error("healthy flow was interrupted") }, func(_ context.Context, member adapter.Outbound) (uint16, error) {
		probes = append(probes, member.Tag())
		if len(probes) == 1 {
			return 0, context.DeadlineExceeded
		}
		return 40, nil
	})
	if got, _ := group.Select(N.NetworkTCP); got != primary || len(probes) != 2 || probes[1] != primary.Tag() {
		t.Fatalf("one failed check with recent remote traffic requires current-carrier confirmation: %v", probes)
	}
}
