// SPDX-License-Identifier: GPL-3.0-or-later
package loadbalance

import (
	"context"
	"errors"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	"github.com/sagernet/sing-box/common/interrupt"
	M "github.com/sagernet/sing/common/metadata"
)

type passiveBalanceFixture struct {
	outbound.Adapter
	appTarget  M.Socksaddr
	probeFails bool
}

func (f *passiveBalanceFixture) DialContext(ctx context.Context, network string, dst M.Socksaddr) (net.Conn, error) {
	if dst == f.appTarget {
		left, right := net.Pipe()
		go func() { defer right.Close(); _, _ = io.Copy(io.Discard, right) }()
		return left, nil
	}
	if f.probeFails {
		return nil, errors.New("carrier is stalled")
	}
	return (&net.Dialer{}).DialContext(ctx, network, dst.String())
}

func (*passiveBalanceFixture) ListenPacket(context.Context, M.Socksaddr) (net.PacketConn, error) {
	return nil, errors.New("UDP unsupported by fixture")
}

func TestLoadBalanceStalledFirstResponseMovesNextConnectionToProvedCarrier(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { w.WriteHeader(http.StatusNoContent) }))
	defer server.Close()
	target := M.ParseSocksaddr("fixture.invalid:443")
	members := []adapter.Outbound{
		&passiveBalanceFixture{outbound.NewAdapter("fixture", "a", []string{"tcp"}, nil), target, true},
		&passiveBalanceFixture{outbound.NewAdapter("fixture", "b", []string{"tcp"}, nil), target, false},
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	lb := &LoadBalance{ctx: ctx, link: server.URL, tags: []string{"a", "b"}, strategy: "leastPing", stats: []*nodeStats{{}, {}}, outbounds: members, interruptGroup: interrupt.NewGroup()}
	defer lb.Close()
	lb.stats[0].recordSuccess(10)
	lb.stats[1].recordSuccess(100)
	conn, err := lb.DialContext(ctx, "tcp", target)
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	if lb.LastSelectedTag() != "a" {
		t.Fatal("initial dial did not use the preferred carrier")
	}
	if err = conn.SetReadDeadline(time.Now().Add(11 * time.Second)); err != nil {
		t.Fatal(err)
	}
	if _, err = conn.Write([]byte("request")); err != nil {
		t.Fatal(err)
	}
	if _, err = conn.Read(make([]byte, 1)); err == nil {
		t.Fatal("blackhole returned an unexpected response")
	} else if e, ok := err.(net.Error); ok && e.Timeout() {
		t.Fatal("stalled request reached read timeout without watchdog recovery")
	}
	next, err := lb.DialContext(ctx, "tcp", target)
	if err != nil {
		t.Fatal(err)
	}
	defer next.Close()
	if lb.LastSelectedTag() != "b" {
		t.Fatal("next dial did not use the verified alternative")
	}
}
