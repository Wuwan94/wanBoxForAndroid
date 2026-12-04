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

// SingleCarrierTracker observes one fixed outbound at the router's inbound
// connection seam: Read is an app upload; Write delivers the remote response.
// It does not change routing or watch group outbounds a second time.
type SingleCarrierTracker struct {
	ctx          context.Context
	carrier      adapter.Outbound
	probeURL     string
	resetDNS     func()
	probing      atomic.Bool
	responseSeq  atomic.Uint64
	lastResponse atomic.Int64
}

func NewSingleCarrierTracker(ctx context.Context, carrier adapter.Outbound, probeURL string, resetDNS func()) *SingleCarrierTracker {
	return &SingleCarrierTracker{ctx: ctx, carrier: carrier, probeURL: probeURL, resetDNS: resetDNS}
}

func (s *SingleCarrierTracker) RoutedConnection(_ context.Context, conn net.Conn, _ adapter.InboundContext, _ adapter.Rule, selected adapter.Outbound) net.Conn {
	if selected == nil || selected.Tag() != s.carrier.Tag() {
		return conn
	}
	return watchFirstResponse(conn, true, func() {
		s.lastResponse.Store(time.Now().UnixMilli())
		s.responseSeq.Add(1)
	}, func(pending func() bool, closeStalled func()) {
		if !s.probing.CompareAndSwap(false, true) {
			return
		}
		defer s.probing.Store(false)
		seq := s.responseSeq.Load()
		current := func() bool { return s.ctx.Err() == nil && pending() && s.responseSeq.Load() == seq }
		if !current() {
			return
		}
		attempts := 1
		if last := s.lastResponse.Load(); last > 0 && time.Now().UnixMilli()-last < 30_000 {
			attempts = 2
		}
		for i := 0; i < attempts; i++ {
			if _, err := ProbeOutbound(s.ctx, s.carrier, s.probeURL, 2*time.Second); err == nil || !current() {
				return
			}
		}
		closeStalled()
		if s.resetDNS != nil {
			s.resetDNS()
		}
	})
}

func (*SingleCarrierTracker) RoutedPacketConnection(_ context.Context, conn N.PacketConn, _ adapter.InboundContext, _ adapter.Rule, _ adapter.Outbound) N.PacketConn {
	return conn
}
func (*SingleCarrierTracker) RoutedFlow(context.Context, adapter.InboundContext, adapter.Rule, adapter.Outbound) tun.FlowTracker {
	return nil
}
