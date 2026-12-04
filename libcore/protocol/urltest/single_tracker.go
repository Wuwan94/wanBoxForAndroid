// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"net"
	"sync/atomic"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-tun"
	N "github.com/sagernet/sing/common/network"
)

// SingleCarrierTracker observes the outbound that actually carries a connection
// at the router's inbound connection seam: Read is an app upload; Write delivers
// the remote response. It does not change routing or watch group outbounds a
// second time.
//
// B2: 原实现只认「selector 单成员解包出的节点」且要求 tag 与路由目标相等，
// 手选多成员时永不生效；组里只有 1 个节点时路由目标是 proxy，也永不相等。
// 现在改为由 ChainTracker 按 metadata.OutboundChain 的实际叶子注入 carrier。
type SingleCarrierTracker struct {
	ctx          context.Context
	carrier      atomic.Pointer[adapter.Outbound]
	probeURL     string
	resetDNS     func()
	probing      atomic.Bool
	responseSeq  atomic.Uint64
	lastResponse atomic.Int64
}

func NewSingleCarrierTracker(ctx context.Context, carrier adapter.Outbound, probeURL string, resetDNS func()) *SingleCarrierTracker {
	tracker := &SingleCarrierTracker{ctx: ctx, probeURL: probeURL, resetDNS: resetDNS}
	if carrier != nil {
		tracker.carrier.Store(&carrier)
	}
	return tracker
}

// currentCarrier 返回当前实际承载节点；尚未确定时返回 nil。
func (s *SingleCarrierTracker) currentCarrier() adapter.Outbound {
	if pointer := s.carrier.Load(); pointer != nil {
		return *pointer
	}
	return nil
}

func (s *SingleCarrierTracker) RoutedConnection(_ context.Context, conn net.Conn, _ adapter.InboundContext, _ adapter.Rule, selected adapter.Outbound) net.Conn {
	carrier := s.currentCarrier()
	if carrier == nil || selected == nil || selected.Tag() != carrier.Tag() {
		return conn
	}
	return watchFirstResponse(conn, true, func() {
		s.lastResponse.Store(time.Now().UnixMilli())
		s.responseSeq.Add(1)
	}, func(pending func() bool, closeStalled func()) {
		s.probeStalled(pending, closeStalled)
	})
}

// probeStalled 在首包超时后确认承载节点是否真的不可用，确认失败才关闭停滞连接。
// pending 必须在每次异步探测后重新检查，避免迟到的探测结果误关已恢复的连接。
func (s *SingleCarrierTracker) probeStalled(pending func() bool, closeStalled func()) {
	if !s.probing.CompareAndSwap(false, true) {
		return
	}
	defer s.probing.Store(false)
	carrier := s.currentCarrier()
	if carrier == nil {
		return
	}
	seq := s.responseSeq.Load()
	current := func() bool { return s.ctx.Err() == nil && pending() && s.responseSeq.Load() == seq }
	if !current() {
		return
	}
	attempts := 1
	if last := s.lastResponse.Load(); last > 0 && time.Now().UnixMilli()-last < recentResponseWindow.Milliseconds() {
		attempts = 2
	}
	for i := 0; i < attempts; i++ {
		if _, err := ProbeOutbound(s.ctx, carrier, s.probeURL, probeMemberTimeout); err == nil || !current() {
			return
		}
	}
	closeStalled()
	if s.resetDNS != nil {
		s.resetDNS()
	}
}

func (*SingleCarrierTracker) RoutedPacketConnection(_ context.Context, conn N.PacketConn, _ adapter.InboundContext, _ adapter.Rule, _ adapter.Outbound) N.PacketConn {
	return conn
}
func (*SingleCarrierTracker) RoutedFlow(context.Context, adapter.InboundContext, adapter.Rule, adapter.Outbound) tun.FlowTracker {
	return nil
}
