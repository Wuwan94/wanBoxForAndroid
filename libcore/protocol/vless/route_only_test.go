package vless

import (
	"testing"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/common/mux"
	N "github.com/sagernet/sing/common/network"
)

func TestOutboundIPOnly(t *testing.T) {
	udp := &adapter.InboundContext{Network: N.NetworkUDP}
	tcp := &adapter.InboundContext{Network: N.NetworkTCP}

	cases := []struct {
		name     string
		outbound *Outbound
		metadata *adapter.InboundContext
		want     bool
	}{
		{name: "udp packetaddr", outbound: &Outbound{packetAddr: true}, metadata: udp, want: true},
		{name: "tcp packetaddr", outbound: &Outbound{packetAddr: true}, metadata: tcp, want: false},
		{name: "udp mux", outbound: &Outbound{packetAddr: true, multiplexDialer: &mux.Client{}}, metadata: udp, want: false},
		{name: "udp xudp", outbound: &Outbound{xudp: true}, metadata: udp, want: false},
		{name: "udp plain", outbound: &Outbound{}, metadata: udp, want: false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := tc.outbound.IPOnly(tc.metadata); got != tc.want {
				t.Fatalf("IPOnly() = %v, want %v", got, tc.want)
			}
		})
	}
}
