// SPDX-License-Identifier: GPL-3.0-or-later
package loadbalance

import (
	"context"
	"net"
	"time"

	urltestPkg "libcore/protocol/urltest"

	"github.com/sagernet/sing-box/adapter"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"
)

// B7：与 URLTest 侧 B6 同一恢复门槛——连续 2 次稳定探测 + 60 秒无失败。
const (
	passiveRecoveryMinChecks      = 2
	passiveRecoveryMinFailureFree = 60 * time.Second
)

func (s *LoadBalance) watchFirstResponse(conn net.Conn, idx int, candidates []int) net.Conn {
	if s.ctx == nil || idx >= len(s.stats) || s.stats[idx] == nil {
		return conn
	}
	stats := s.stats[idx]
	return urltestPkg.WatchFirstResponse(conn, func() {
		if s.closed.Load() || s.ctx.Err() != nil {
			return
		}
		stats.lastResponseTime.Store(time.Now().UnixMilli())
		stats.consecutiveFails.Store(0)
	}, func(pending func() bool, closeStalled func()) {
		if !stats.passiveProbeActive.CompareAndSwap(false, true) {
			return
		}
		defer stats.passiveProbeActive.Store(false)
		lastResponse := stats.lastResponseTime.Load()
		current := func() bool {
			return !s.closed.Load() && s.ctx.Err() == nil && pending() && stats.lastResponseTime.Load() == lastResponse
		}
		if !current() {
			return
		}
		ctx, cancel := context.WithTimeout(s.ctx, 7*time.Second)
		defer cancel()
		probe := func(member adapter.Outbound) (uint16, error) {
			return urltestPkg.ProbeOutbound(ctx, member, s.link, 2*time.Second)
		}
		if _, err := probe(s.outbounds[idx]); err == nil || !current() || ctx.Err() != nil {
			return
		}
		// B11：「近期有回包」窗口与 URLTest 侧统一为同一常量，不再各写 30 秒。
		if lastResponse > 0 && time.Now().UnixMilli()-lastResponse < urltestPkg.RecentResponseWindow.Milliseconds() {
			if _, err := probe(s.outbounds[idx]); err == nil || !current() || ctx.Err() != nil {
				return
			}
		}
		for _, next := range candidates {
			if !current() || ctx.Err() != nil {
				return
			}
			if next == idx || next >= len(s.stats) || s.stats[next] == nil {
				continue
			}
			member := s.outbounds[next]
			if !supportsTCP(member) {
				continue
			}
			delay, err := probe(member)
			if err != nil {
				continue
			}
			if !current() || ctx.Err() != nil {
				return
			}
			stats.lastFailTime.Store(time.Now().UnixMilli())
			// B7：被判定假死的成员进入冷静期，须通过与 B6 相同的恢复门槛
			// 才重新参与选路，不再只维持 10 秒。
			stats.markPassiveDemoted(time.Now().UnixMilli())
			for found := stats.consecutiveFails.Load(); found < 2 && !stats.consecutiveFails.CompareAndSwap(found, 2); found = stats.consecutiveFails.Load() {
			}
			s.stats[next].recordSuccess(int64(delay))
			closeStalled()
			if router := service.FromContext[adapter.DNSRouter](s.ctx); router != nil {
				router.ResetNetwork()
			}
			return
		}
	})
}

func supportsTCP(member adapter.Outbound) bool {
	for _, network := range member.Network() {
		if N.NetworkName(network) == N.NetworkTCP {
			return true
		}
	}
	return false
}
