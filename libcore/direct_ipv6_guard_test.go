package libcore

import (
	"context"
	"testing"

	mDNS "github.com/miekg/dns"
	box "github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/adapter"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/option"
)

type testDirectDNS struct {
	adapter.DNSTransport
	calls int
}

func (s *testDirectDNS) Exchange(_ context.Context, msg *mDNS.Msg) (*mDNS.Msg, error) {
	s.calls++
	return new(mDNS.Msg).SetRcode(msg, mDNS.RcodeNameError), nil
}
func (s *testDirectDNS) ExchangeAsync(ctx context.Context, msg *mDNS.Msg, cb func(*mDNS.Msg, error)) {
	cb(s.Exchange(ctx, msg))
}

func TestRootDirectIPv6Guard(t *testing.T) {
	for _, tt := range []struct {
		name           string
		mode, strategy C.DomainStrategy
		ipv6           bool
		q              uint16
		suppressed     bool
	}{
		{"v4-only physical network", C.DomainStrategyAsIS, C.DomainStrategyAsIS, false, mDNS.TypeAAAA, true},
		{"dual-stack restored", C.DomainStrategyAsIS, C.DomainStrategyAsIS, true, mDNS.TypeAAAA, false},
		{"explicit ipv6-only with offline IPv6", C.DomainStrategyIPv6Only, C.DomainStrategyIPv4Only, false, mDNS.TypeAAAA, false},
		{"explicit ipv6-only rejects A", C.DomainStrategyIPv6Only, C.DomainStrategyAsIS, true, mDNS.TypeA, true},
		{"direct override rejects AAAA", C.DomainStrategyPreferIPv6, C.DomainStrategyIPv4Only, true, mDNS.TypeAAAA, true},
		{"direct override rejects A", C.DomainStrategyAsIS, C.DomainStrategyIPv6Only, true, mDNS.TypeA, true},
		{"not an address query", C.DomainStrategyIPv4Only, C.DomainStrategyAsIS, false, mDNS.TypeHTTPS, false},
	} {
		t.Run(tt.name, func(t *testing.T) {
			state := &rootDirectIPv6Policy{mode: tt.mode, strategy: tt.strategy}
			state.available.Store(tt.ipv6)
			base := &testDirectDNS{}
			guard := &rootDirectGuardTransport{DNSTransport: base, policy: state}
			query := new(mDNS.Msg).SetQuestion("example.test.", tt.q)
			want := mDNS.RcodeNameError
			wantCalls := 2
			if tt.suppressed {
				want = mDNS.RcodeSuccess
				wantCalls = 0
			}
			check := func(resp *mDNS.Msg, err error) {
				t.Helper()
				if err != nil || resp == nil || resp.Rcode != want || resp.Id != query.Id || len(resp.Answer) != 0 {
					t.Fatalf("response=%v err=%v want rcode %d", resp, err, want)
				}
			}
			check(guard.Exchange(context.Background(), query))
			guard.ExchangeAsync(context.Background(), query, check)
			if base.calls != wantCalls {
				t.Fatalf("upstream calls=%d want %d", base.calls, wantCalls)
			}
		})
	}
}

// Decode the same JSON boundary as the Root process, including an IP-literal
// resolver with no bootstrap resolver options and untouched proxy DNS.
func TestRootDirectIPv6PolicyFromSnapshot(t *testing.T) {
	policy := newRootDirectIPv6Policy()
	outbound := rootOutboundRegistry(policy)
	dns := &rootDirectDNSRegistry{DNSTransportRegistry: nekoboxAndroidDNSTransportRegistry(nil), policy: policy}
	ctx := box.Context(context.Background(), nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(), outbound, nekoboxAndroidEndpointRegistry(), dns, nekoboxAndroidServiceRegistry(), nekoboxAndroidCertificateProviderRegistry())
	var opts option.Options
	if err := opts.UnmarshalJSONContext(ctx, []byte(`{"outbounds":[{"type":"direct","tag":"direct","domain_strategy":"ipv6_only"}],"dns":{"servers":[{"type":"udp","tag":"dns-direct","server":"223.5.5.5"},{"type":"udp","tag":"dns-remote","server":"192.0.2.1"}],"final":"dns-remote"}}`)); err != nil {
		t.Fatal(err)
	}
	policy.loadOptions(&opts)
	if !policy.suppress(mDNS.TypeA) || policy.suppress(mDNS.TypeAAAA) {
		t.Fatal("explicit IPv6-only direct strategy was not preserved")
	}
}
