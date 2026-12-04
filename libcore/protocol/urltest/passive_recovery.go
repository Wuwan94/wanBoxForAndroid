// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"slices"
	"sync"
	"time"

	"github.com/sagernet/sing-box/adapter"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"
)

type passiveProbe func(context.Context, adapter.Outbound) (uint16, error)

// B8：备选并发探测的并发上限。取 4 的依据：单次探测超时 2 秒、整轮预算
// 5 秒，4 路并发可在预算内完成「主选确认 + 首批候选」，同时避免成员很多时
// 一次性拉起几十个连接把热点打满。
const failoverProbeConcurrency = 4

// B8：两次探活之间的最小间隔，避免同一死节点上的多条停滞流把探测打成风暴。
const passiveProbeMinInterval = 3 * time.Second

// A slow site is not a failed carrier. Probe the current outbound first, and
// only commit a proved replacement while the flow and selection still match.
// Never move the scheduled check or feed passive samples into the recovery gate.
func (g *URLTestGroup) confirmPassiveStall(primary adapter.Outbound, epoch uint64, pending func() bool, closeStalled func(), probe passiveProbe) {
	if !g.passiveProbeActive.CompareAndSwap(false, true) {
		return
	}
	defer g.passiveProbeActive.Store(false)
	// B8：两次探活之间留间隔。
	if !g.passiveProbeGate.TryAcquire() {
		return
	}
	defer g.passiveProbeGate.Release()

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
	// B8：备选并发探测（有并发上限），取首个健康者，不再串行等满每个死备选。
	winner, delay, ok := g.probeFirstHealthy(ctx, candidates, probe, func() bool {
		return pending() && isCurrent()
	})
	if !ok {
		return
	}
	g.updateAccess.Lock()
	if g.selectedOutboundTCP != primary || g.tierTCP.gate.epoch != epoch || ctx.Err() != nil || !pending() {
		g.updateAccess.Unlock()
		return
	}
	g.history.DeleteURLTestHistory(primary.Tag())
	g.history.StoreURLTestHistory(winner.Tag(), &adapter.URLTestHistory{Time: time.Now(), Delay: delay})
	g.resetMemberFailure(winner.Tag())
	g.promoteFailoverLocked(winner, N.NetworkTCP, false)
	// B6：同层切走也要走冷静期 + 连续 2 轮稳定探测才能切回，与跨层回切
	// 门槛一致；备用挂掉时的零等待应急切回（failoverCandidates 里的应急
	// 候选）保持不变。
	g.markMemberDemoted(primary.Tag(), time.Now())
	g.updateAccess.Unlock()
	// B9：切走后按 interrupt_exist_connections 语义处理该节点上的其余停滞
	// 连接；未开启时至少让后续停滞流能在下一轮再次触发复查。
	g.revisitStalledOnMember()
	closeStalled()
	if router := service.FromContext[adapter.DNSRouter](g.ctx); router != nil {
		router.ResetNetwork()
	}
}

// probeFirstHealthy 并发探测候选，取首个健康者。
//
// B8：原先串行探测，排在前面的死备选会把 5/7 秒预算耗尽导致切不走。
// 这里按 failoverProbeConcurrency 并发拉起，先返回的成功者胜出，其余探测
// 通过 ctx 取消；stillCurrent 在提交前仍会被复查，避免迟到结果误提交。
func (g *URLTestGroup) probeFirstHealthy(ctx context.Context, candidates []adapter.Outbound, probe passiveProbe, stillCurrent func() bool) (adapter.Outbound, uint16, bool) {
	if len(candidates) == 0 {
		return nil, 0, false
	}
	type result struct {
		member adapter.Outbound
		delay  uint16
	}
	probeCtx, cancel := context.WithCancel(ctx)
	defer cancel()
	results := make(chan result, len(candidates))
	sem := make(chan struct{}, failoverProbeConcurrency)
	var wg sync.WaitGroup
	for _, member := range candidates {
		if !stillCurrent() || probeCtx.Err() != nil {
			break
		}
		wg.Add(1)
		go func(member adapter.Outbound) {
			defer wg.Done()
			select {
			case sem <- struct{}{}:
				defer func() { <-sem }()
			case <-probeCtx.Done():
				return
			}
			delay, err := probe(probeCtx, member)
			if err != nil {
				return
			}
			select {
			case results <- result{member: member, delay: delay}:
			default:
			}
		}(member)
	}
	go func() {
		wg.Wait()
		close(results)
	}()
	for res := range results {
		if !stillCurrent() || probeCtx.Err() != nil {
			return nil, 0, false
		}
		cancel()
		return res.member, res.delay, true
	}
	return nil, 0, false
}

// memberDemotion 记录被看门狗判定假死的成员及其恢复进度（B6）。
type memberDemotion struct {
	sync.Mutex
	demotedAt     map[string]time.Time
	consecutiveOK map[string]int
}

// markMemberDemoted 记录成员被看门狗判定假死的时间，冷静期内不再被选回。
func (g *URLTestGroup) markMemberDemoted(tag string, at time.Time) {
	g.demotion.Lock()
	defer g.demotion.Unlock()
	if g.demotion.demotedAt == nil {
		g.demotion.demotedAt = make(map[string]time.Time)
		g.demotion.consecutiveOK = make(map[string]int)
	}
	g.demotion.demotedAt[tag] = at
	g.demotion.consecutiveOK[tag] = 0
}

// recordMemberRecovery 记录成员一次新的健康探测观测；连续达标后才解除冷静期。
func (g *URLTestGroup) recordMemberRecovery(tag string, at time.Time) {
	g.demotion.Lock()
	defer g.demotion.Unlock()
	demotedAt, demoted := g.demotion.demotedAt[tag]
	if !demoted {
		return
	}
	g.demotion.consecutiveOK[tag]++
	if g.demotion.consecutiveOK[tag] >= tierSwitchBackMinChecks &&
		at.Sub(demotedAt) >= tierSwitchBackMinFailureFree {
		delete(g.demotion.demotedAt, tag)
		delete(g.demotion.consecutiveOK, tag)
	}
}

// memberDemoted 判定成员是否仍处于看门狗冷静期（未满足连续 2 轮 + 无失败窗口）。
func (g *URLTestGroup) memberDemoted(tag string, now time.Time) bool {
	g.demotion.Lock()
	defer g.demotion.Unlock()
	demotedAt, demoted := g.demotion.demotedAt[tag]
	if !demoted {
		return false
	}
	if now.Sub(demotedAt) < tierSwitchBackMinFailureFree {
		return true
	}
	return g.demotion.consecutiveOK[tag] < tierSwitchBackMinChecks
}

// revisitStalledOnMember 按 interrupt_exist_connections 语义处理该节点上的
// 其余停滞连接（B9）。未开启时只让后续停滞流能在下一轮再次触发复查：
// 被动探测的成员门在本函数返回后已由 defer 释放，下一条停滞流不再被
// CAS 门永久丢弃。
func (g *URLTestGroup) revisitStalledOnMember() {
	if g.interruptExternalConnections {
		g.interruptGroup.Interrupt(true)
	}
}

// passiveProbeGate 把「两次探活之间留间隔」实现为时间门：
// TryAcquire 在冷却未过时失败，Release 在一次探活结束后启动冷却。
type probeIntervalGate struct {
	mu       sync.Mutex
	nextFree time.Time
	interval time.Duration
}

func (g *probeIntervalGate) TryAcquire() bool {
	g.mu.Lock()
	defer g.mu.Unlock()
	return time.Now().After(g.nextFree)
}

func (g *probeIntervalGate) Release() {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.nextFree = time.Now().Add(g.interval)
}
