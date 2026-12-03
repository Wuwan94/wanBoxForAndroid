// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"slices"
	"time"

	"github.com/sagernet/sing-box/adapter"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"
)

type passiveProbe func(context.Context, adapter.Outbound) (uint16, error)

// A slow site is not a failed carrier. Probe the current outbound first, and
// only commit a proved replacement while the flow and selection still match.
// Never move the scheduled check or feed passive samples into the recovery gate.
func (g *URLTestGroup) confirmPassiveStall(primary adapter.Outbound, epoch uint64, pending func() bool, closeStalled func(), probe passiveProbe) {
	if !g.passiveProbeActive.CompareAndSwap(false, true) {
		return
	}
	defer g.passiveProbeActive.Store(false)
	isCurrent := func() bool {
		g.updateAccess.RLock()
		defer g.updateAccess.RUnlock()
		return g.selectedOutboundTCP == primary && g.tierTCP.gate.epoch == epoch && g.ctx.Err() == nil
	}
	if !pending() || !isCurrent() {
		return
	}
	budget := probeBudget
	if g.hasRecentResponse(primary.Tag(), time.Now()) {
		budget += 2 * time.Second
	}
	ctx, cancel := context.WithTimeout(g.ctx, budget)
	defer cancel()
	if _, err := probe(ctx, primary); err == nil || ctx.Err() != nil {
		return
	}
	if pending() && isCurrent() && g.hasRecentResponse(primary.Tag(), time.Now()) {
		if _, err := probe(ctx, primary); err == nil || ctx.Err() != nil {
			return
		}
	}
	// Emergency candidates normally held behind the recovery cooldown can
	// be tried last when the selected carrier is itself unavailable.
	candidates := g.failoverCandidates(primary, N.NetworkTCP)
	for _, member := range g.outbounds {
		if member != primary && slices.Contains(member.Network(), N.NetworkTCP) && !slices.Contains(candidates, member) {
			candidates = append(candidates, member)
		}
	}
	for _, member := range candidates {
		if ctx.Err() != nil || !pending() || !isCurrent() {
			return
		}
		delay, err := probe(ctx, member)
		if err != nil {
			continue
		}
		g.updateAccess.Lock()
		if g.selectedOutboundTCP != primary || g.tierTCP.gate.epoch != epoch || ctx.Err() != nil || !pending() {
			g.updateAccess.Unlock()
			return
		}
		g.history.DeleteURLTestHistory(primary.Tag())
		g.history.StoreURLTestHistory(member.Tag(), &adapter.URLTestHistory{Time: time.Now(), Delay: delay})
		g.resetMemberFailure(member.Tag())
		g.promoteFailoverLocked(member, N.NetworkTCP, false)
		g.updateAccess.Unlock()
		closeStalled()
		if router := service.FromContext[adapter.DNSRouter](g.ctx); router != nil {
			router.ResetNetwork()
		}
		return
	}
}
