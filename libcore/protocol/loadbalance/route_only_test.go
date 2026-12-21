package loadbalance

import (
	"context"
	"net"
	"testing"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
)

type routeOnlyFakeOutbound struct {
	outbound.Adapter
}

func newRouteOnlyFakeOutbound(tag string) *routeOnlyFakeOutbound {
	return &routeOnlyFakeOutbound{
		Adapter: outbound.NewAdapter("mock", tag, []string{N.NetworkTCP, N.NetworkUDP}, nil),
	}
}

func (f *routeOnlyFakeOutbound) DialContext(ctx context.Context, network string, destination M.Socksaddr) (net.Conn, error) {
	return nil, nil
}

func (f *routeOnlyFakeOutbound) ListenPacket(ctx context.Context, destination M.Socksaddr) (net.PacketConn, error) {
	return nil, nil
}

type routeOnlyFakeIPOnlyOutbound struct {
	*routeOnlyFakeOutbound
}

func newRouteOnlyFakeIPOnlyOutbound(tag string) *routeOnlyFakeIPOnlyOutbound {
	return &routeOnlyFakeIPOnlyOutbound{routeOnlyFakeOutbound: newRouteOnlyFakeOutbound(tag)}
}

func (f *routeOnlyFakeIPOnlyOutbound) IPOnly(metadata *adapter.InboundContext) bool {
	return metadata != nil && metadata.Network == N.NetworkUDP
}

func TestLoadBalanceIPOnly(t *testing.T) {
	udp := &adapter.InboundContext{Network: N.NetworkUDP}
	tcp := &adapter.InboundContext{Network: N.NetworkTCP}

	ipOnly := newRouteOnlyFakeIPOnlyOutbound("packetaddr")
	plain := newRouteOnlyFakeOutbound("plain")

	// packetAddr member needs the resolved IP for UDP.
	lb := &LoadBalance{outbounds: []adapter.Outbound{ipOnly}}
	if !lb.IPOnly(udp) {
		t.Fatal("expected UDP IPOnly=true for a packetaddr member")
	}
	if lb.IPOnly(tcp) {
		t.Fatal("expected TCP IPOnly=false for a packetaddr member")
	}

	// Non-IPOnly member only.
	plainLB := &LoadBalance{outbounds: []adapter.Outbound{plain}}
	if plainLB.IPOnly(udp) {
		t.Fatal("expected UDP IPOnly=false for a plain member")
	}

	// Mixed members: any fallback candidate needing an IP keeps it.
	mixedLB := &LoadBalance{outbounds: []adapter.Outbound{plain, ipOnly}}
	if !mixedLB.IPOnly(udp) {
		t.Fatal("expected UDP IPOnly=true for mixed members")
	}

	// No members.
	emptyLB := &LoadBalance{}
	if emptyLB.IPOnly(udp) {
		t.Fatal("expected IPOnly=false when there are no members")
	}
}
