// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"errors"
	"testing"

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
