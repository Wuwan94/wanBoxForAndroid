// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"encoding/json"
	"net"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/option"
	R "github.com/sagernet/sing-box/route/rule"
)

func TestRootTraceUsesEngineLogicalOrAndOrderedFallback(t *testing.T) {
	childDomain := option.Rule{DefaultOptions: option.DefaultRule{RawDefaultRule: option.RawDefaultRule{Domain: []string{"xn--fiqs8s.example"}}}}
	childPort := option.Rule{DefaultOptions: option.DefaultRule{RawDefaultRule: option.RawDefaultRule{Port: []uint16{8443}}}}
	for _, mode := range []string{"or", "and"} {
		compiled, err := R.NewLogicalRule(context.Background(), nil, option.LogicalRule{
			RawLogicalRule: option.RawLogicalRule{Mode: mode, Rules: []option.Rule{childDomain, childPort}},
			RuleAction:     option.RuleAction{Action: "route", RouteOptions: option.RouteActionOptions{Outbound: "chosen"}},
		})
		if err != nil {
			t.Fatal(err)
		}
		cases := []struct {
			host string
			port uint16
			want bool
		}{
			{"中国.example", 443, mode == "or"}, {"other.example", 8443, mode == "or"},
			{"中国.example", 8443, true}, {"other.example", 443, false},
		}
		for _, tc := range cases {
			got, err := traceRootRules(rootTraceInput{Target: tc.host, Network: "tcp", Port: tc.port}, "tun-in", "tun", []adapter.Rule{compiled}, "default")
			if err != nil || len(got.Steps) != 1 || got.Steps[0].Matched != tc.want || (got.Outbound == "chosen") != tc.want || (!tc.want && got.Outcome != "fallback") {
				t.Fatalf("%s %s:%d matched=%t, got %+v %v", mode, tc.host, tc.port, tc.want, got, err)
			}
		}
	}
}

func TestRootTraceRejectsNonTargetsWithoutResolution(t *testing.T) {
	for _, target := range []string{"https://example.org", "a..b", "127.0.0.1:443", "fe80::1%wlan0", "x\ny.example"} {
		if _, err := traceRootRules(rootTraceInput{Target: target, Network: "tcp", Port: 443}, "tun-in", "tun", nil, ""); err == nil {
			t.Errorf("accepted %q", target)
		}
	}
}

func TestRootTraceSocketPrivateAndCancelsOnPeerClose(t *testing.T) {
	if os.PathSeparator != '/' {
		t.Skip("requires Unix socket permissions")
	}
	path := filepath.Join(t.TempDir(), "trace.sock")
	entered := make(chan struct{})
	cancelled := make(chan struct{})
	stop, err := startRootTraceSocket(context.Background(), path, func(ctx context.Context, input rootTraceInput) (rootTraceResult, error) {
		close(entered)
		<-ctx.Done()
		close(cancelled)
		return rootTraceResult{}, ctx.Err()
	})
	if err != nil {
		t.Fatal(err)
	}
	defer stop()
	info, err := os.Stat(path)
	if err != nil {
		t.Fatal(err)
	}
	if info.Mode().Perm() != 0600 {
		t.Fatalf("socket permissions %o", info.Mode().Perm())
	}
	c, err := net.DialTimeout("unix", path, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	defer c.Close()
	if err := json.NewEncoder(c).Encode(rootTraceInput{Target: "example.org", Network: "tcp", Port: 443}); err != nil {
		t.Fatal(err)
	}
	select {
	case <-entered:
	case <-time.After(time.Second):
		t.Fatal("request did not reach callback")
	}
	if err := c.Close(); err != nil {
		t.Fatal(err)
	}
	select {
	case <-cancelled:
	case <-time.After(time.Second):
		t.Fatal("peer closure did not cancel the request")
	}
}
