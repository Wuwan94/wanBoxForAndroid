package libcore

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	mDNS "github.com/miekg/dns"
	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/dns"
	"github.com/sagernet/sing-box/log"
	"github.com/sagernet/sing-box/option"
	sbDirect "github.com/sagernet/sing-box/protocol/direct"
	"github.com/sagernet/sing/common/control"
	M "github.com/sagernet/sing/common/metadata"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing/service"
)

// Each Root process derives its policy from the exact snapshot it starts, not from gomobile state.
type rootDirectIPv6Policy struct {
	mode, strategy C.DomainStrategy
	available      atomic.Bool
}

func newRootDirectIPv6Policy() *rootDirectIPv6Policy {
	p := &rootDirectIPv6Policy{}
	p.available.Store(true) // Do not suppress without a known default interface.
	return p
}

func (p *rootDirectIPv6Policy) loadOptions(options *option.Options) {
	if options.DNS == nil {
		return
	}
	p.mode = C.DomainStrategy(options.DNS.Strategy)
	for _, outbound := range options.Outbounds {
		if outbound.Tag != "direct" || outbound.Type != C.TypeDirect {
			continue
		}
		if direct, ok := outbound.Options.(*option.DirectOutboundOptions); ok {
			// The manager serializes explicit per-direct family preference here even
			// for local DNS or an IP-literal resolver with no bootstrap strategy.
			//nolint:staticcheck
			strategy := C.DomainStrategy(direct.DomainStrategy)
			if strategy == C.DomainStrategyIPv4Only || strategy == C.DomainStrategyIPv6Only {
				p.strategy = strategy
				return
			}
		}
		break
	}
	for _, server := range options.DNS.Servers {
		if server.Tag != "dns-direct" {
			continue
		}
		if s, ok := server.Options.(option.DialerOptionsWrapper); ok {
			dialer := s.TakeDialerOptions()
			if resolver := dialer.DomainResolver; resolver != nil && resolver.Strategy != 0 {
				p.strategy = C.DomainStrategy(resolver.Strategy)
			} else {
				//nolint:staticcheck
				p.strategy = C.DomainStrategy(dialer.DomainStrategy)
			}
		}
		break
	}
}

func (p *rootDirectIPv6Policy) suppress(q uint16) bool {
	switch p.mode {
	case C.DomainStrategyIPv4Only:
		return q == mDNS.TypeAAAA
	case C.DomainStrategyIPv6Only:
		return q == mDNS.TypeA
	}
	switch p.strategy {
	case C.DomainStrategyIPv4Only:
		return q == mDNS.TypeAAAA
	case C.DomainStrategyIPv6Only:
		return q == mDNS.TypeA
	}
	return q == mDNS.TypeAAAA && !p.available.Load()
}

var publicIPv6Prefix = netip.MustParsePrefix("2000::/3")

func (p *rootDirectIPv6Policy) monitor(network adapter.NetworkManager, dnsRouter adapter.DNSRouter) func() {
	monitor := network.InterfaceMonitor()
	if monitor == nil {
		return func() {}
	}
	var mu sync.Mutex
	closed := false
	refresh := func(_ *control.Interface, _ int) {
		mu.Lock()
		defer mu.Unlock()
		if closed {
			return
		}
		iface := network.DefaultNetworkInterface()
		if iface == nil {
			return
		} // Monitor can be uninitialized (or between networks).
		for _, name := range monitor.MyInterfaces() {
			if name == iface.Interface.Name {
				return
			}
		}
		available := false
		for _, addr := range iface.Interface.Addresses {
			if publicIPv6Prefix.Contains(addr.Addr()) {
				available = true
				break
			}
		}
		if p.available.Swap(available) != available && dnsRouter != nil {
			dnsRouter.ClearCache()
		}
	}
	element := monitor.RegisterCallback(refresh)
	refresh(nil, 0)
	return func() {
		monitor.UnregisterCallback(element)
		mu.Lock()
		closed = true
		mu.Unlock()
	}
}

type rootDirectDNSRegistry struct {
	adapter.DNSTransportRegistry
	policy *rootDirectIPv6Policy
}

func (r *rootDirectDNSRegistry) CreateDNSTransport(ctx context.Context, logger log.ContextLogger, tag, kind string, opts any) (adapter.DNSTransport, error) {
	inner, err := r.DNSTransportRegistry.CreateDNSTransport(ctx, logger, tag, kind, opts)
	if err != nil || tag != "dns-direct" {
		return inner, err
	}
	guard := &rootDirectGuardTransport{DNSTransport: inner, policy: r.policy}
	// Local DNS exposes extra rule metadata; preserve its optional interfaces.
	switch local := inner.(type) {
	case interface {
		adapter.DNSTransportWithConfiguration
		adapter.DNSTransportWithPreferredDomain
	}:
		return &rootDirectGuardLocalTransport{rootDirectGuardTransport: guard, local: local}, nil
	case adapter.DNSTransportWithConfiguration:
		return &rootDirectGuardConfigTransport{rootDirectGuardTransport: guard, local: local}, nil
	case adapter.DNSTransportWithPreferredDomain:
		return &rootDirectGuardPreferredTransport{rootDirectGuardTransport: guard, local: local}, nil
	}
	return guard, nil
}

type rootDirectGuardTransport struct {
	adapter.DNSTransport
	policy *rootDirectIPv6Policy
}
type rootDirectGuardLocalTransport struct {
	*rootDirectGuardTransport
	local interface {
		adapter.DNSTransportWithConfiguration
		adapter.DNSTransportWithPreferredDomain
	}
}

func (t *rootDirectGuardLocalTransport) PreferredDomain(domain string) bool {
	return t.local.PreferredDomain(domain)
}
func (t *rootDirectGuardLocalTransport) ServerAddresses() []netip.Addr {
	return t.local.ServerAddresses()
}
func (t *rootDirectGuardLocalTransport) SearchDomains() []string { return t.local.SearchDomains() }

type rootDirectGuardConfigTransport struct {
	*rootDirectGuardTransport
	local adapter.DNSTransportWithConfiguration
}

func (t *rootDirectGuardConfigTransport) ServerAddresses() []netip.Addr {
	return t.local.ServerAddresses()
}
func (t *rootDirectGuardConfigTransport) SearchDomains() []string { return t.local.SearchDomains() }

type rootDirectGuardPreferredTransport struct {
	*rootDirectGuardTransport
	local adapter.DNSTransportWithPreferredDomain
}

func (t *rootDirectGuardPreferredTransport) PreferredDomain(domain string) bool {
	return t.local.PreferredDomain(domain)
}

func (t *rootDirectGuardTransport) blocked(message *mDNS.Msg) *mDNS.Msg {
	if message == nil || len(message.Question) != 1 || !t.policy.suppress(message.Question[0].Qtype) {
		return nil
	}
	return dns.FixedResponseStatus(message, mDNS.RcodeSuccess)
}
func (t *rootDirectGuardTransport) Exchange(ctx context.Context, message *mDNS.Msg) (*mDNS.Msg, error) {
	if response := t.blocked(message); response != nil {
		return response, nil
	}
	return t.DNSTransport.Exchange(ctx, message)
}
func (t *rootDirectGuardTransport) ExchangeAsync(ctx context.Context, message *mDNS.Msg, callback func(*mDNS.Msg, error)) {
	if response := t.blocked(message); response != nil {
		callback(response, nil)
		return
	}
	t.DNSTransport.ExchangeAsync(ctx, message, callback)
}

func rootOutboundRegistry(policy *rootDirectIPv6Policy) *outbound.Registry {
	registry := nekoboxAndroidOutboundRegistry()
	outbound.Register[option.DirectOutboundOptions](registry, C.TypeDirect, func(ctx context.Context, router adapter.Router, logger log.ContextLogger, tag string, opts option.DirectOutboundOptions) (adapter.Outbound, error) {
		inner, err := sbDirect.NewOutbound(ctx, router, logger, tag, opts)
		direct, ok := inner.(*sbDirect.Outbound)
		if err != nil || !ok || (tag != "direct" && tag != "bypass") {
			return inner, err
		}
		return &rootDirectOutbound{Outbound: direct, policy: policy, router: service.FromContext[adapter.DNSRouter](ctx), transports: service.FromContext[adapter.DNSTransportManager](ctx)}, nil
	})
	return registry
}

type rootDirectOutbound struct {
	*sbDirect.Outbound
	policy     *rootDirectIPv6Policy
	router     adapter.DNSRouter
	transports adapter.DNSTransportManager
}

func (o *rootDirectOutbound) DialContext(ctx context.Context, network string, dest M.Socksaddr) (net.Conn, error) {
	return o.dialIPv6(ctx, network, dest, nil, nil, 0, func() (net.Conn, error) { return o.Outbound.DialContext(ctx, network, dest) })
}
func (o *rootDirectOutbound) DialParallel(ctx context.Context, network string, dest M.Socksaddr, addrs []netip.Addr) (net.Conn, error) {
	return o.dialIPv6(ctx, network, dest, addrs, nil, 0, func() (net.Conn, error) { return o.Outbound.DialParallel(ctx, network, dest, addrs) })
}
func (o *rootDirectOutbound) DialParallelNetwork(ctx context.Context, network string, dest M.Socksaddr, addrs []netip.Addr, strategy *C.NetworkStrategy, delay time.Duration) (net.Conn, error) {
	return o.dialIPv6(ctx, network, dest, addrs, strategy, delay, func() (net.Conn, error) {
		return o.Outbound.DialParallelNetwork(ctx, network, dest, addrs, strategy, delay)
	})
}

type rootIPv4RetryKey struct{}

func (o *rootDirectOutbound) dialIPv6(ctx context.Context, network string, dest M.Socksaddr, addrs []netip.Addr, strategy *C.NetworkStrategy, delay time.Duration, original func() (net.Conn, error)) (net.Conn, error) {
	p := o.policy
	if N.NetworkName(network) != N.NetworkTCP || !publicIPv6Prefix.Contains(dest.Addr) || dest.IsFqdn() || len(addrs) != 0 || p.mode == C.DomainStrategyIPv6Only || p.mode == C.DomainStrategyIPv4Only || p.strategy == C.DomainStrategyIPv6Only || ctx.Value(rootIPv4RetryKey{}) != nil || o.router == nil || o.transports == nil {
		return original()
	}
	meta := adapter.ContextFrom(ctx)
	if meta == nil || meta.Destination != dest {
		return original()
	}
	domain := strings.TrimSuffix(strings.TrimSpace(meta.Domain), ".")
	if domain == "" {
		return original()
	}
	if _, err := netip.ParseAddr(domain); err == nil {
		return original()
	}
	transport, ok := o.transports.Transport("dns-direct")
	if !ok {
		return original()
	}
	var originalErr error
	if p.available.Load() && p.strategy != C.DomainStrategyIPv4Only {
		conn, err := original()
		if err == nil || (!errors.Is(err, syscall.ENETUNREACH) && !errors.Is(err, syscall.EHOSTUNREACH)) {
			return conn, err
		}
		originalErr = err
	}
	fallbackCtx := context.WithValue(ctx, rootIPv4RetryKey{}, struct{}{})
	addresses, err := o.router.Lookup(fallbackCtx, domain, adapter.DNSQueryOptions{Strategy: C.DomainStrategyIPv4Only, Transport: transport})
	if err == nil {
		var ipv4 []netip.Addr
		for _, addr := range addresses {
			if ip := addr.Unmap(); ip.Is4() {
				ipv4 = append(ipv4, ip)
			}
		}
		if len(ipv4) > 0 {
			return o.Outbound.DialParallelNetwork(fallbackCtx, network, M.Socksaddr{Fqdn: domain, Port: dest.Port}, ipv4, strategy, delay)
		}
	}
	if originalErr != nil {
		return nil, originalErr
	}
	return original()
}
