// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/netip"
	"os"
	"strings"
	"time"
	"unicode"

	"github.com/miekg/dns"

	"github.com/sagernet/sing-box/adapter"
	R "github.com/sagernet/sing-box/route/rule"
	M "github.com/sagernet/sing/common/metadata"
	"golang.org/x/net/idna"
)

type rootTraceInput struct {
	Target  string `json:"target"`
	Mode    string `json:"mode"`
	Network string `json:"network"`
	Port    uint16 `json:"port"`
	// Member 只用于 group-pin：目标成员 tag；空串 = 解除锁定。
	Member string `json:"member,omitempty"`
}

type rootTraceStep struct {
	Index     int    `json:"index"`
	Action    string `json:"action"`
	Matched   bool   `json:"matched"`
	Condition string `json:"condition,omitempty"`
}

type rootTraceResult struct {
	Target          string          `json:"target"`
	Steps           []rootTraceStep `json:"steps"`
	Outcome         string          `json:"outcome"`
	Outbound        string          `json:"outbound,omitempty"`
	Total           int             `json:"total"`
	Records         []string        `json:"records,omitempty"`
	Bytes           int64           `json:"bytes,omitempty"`
	BitsPerSecond   int64           `json:"bitsPerSecond,omitempty"`
	LoadedLatencyMs int64           `json:"loadedLatencyMs,omitempty"`
	LatencyMs       int64           `json:"latencyMs,omitempty"`
	Protocol        string          `json:"protocol,omitempty"`
	Provider        string          `json:"provider,omitempty"`
	Server          string          `json:"server,omitempty"`
	City            string          `json:"city,omitempty"`
	Colo            string          `json:"colo,omitempty"`
	Country         string          `json:"country,omitempty"`
	Rpm             int             `json:"rpm,omitempty"`
	Samples         []float64       `json:"samples,omitempty"`
	DownloadBps     int64           `json:"downloadBps,omitempty"`
	UploadBps       int64           `json:"uploadBps,omitempty"`
	// Snapshot 是 group-* 模式的策略组快照原文（BoxInstance.GetGroupSnapshotJSON 形状）。
	Snapshot json.RawMessage `json:"snapshot,omitempty"`
}

func traceRootRules(input rootTraceInput, inbound, inboundType string, rules []adapter.Rule, defaultTag string) (rootTraceResult, error) {
	result := rootTraceResult{Total: len(rules), Steps: []rootTraceStep{}}
	target, md, err := rootTraceTarget(input, inbound, inboundType)
	if err != nil {
		return result, err
	}
	result.Target = target
	for i, rule := range rules {
		if i == 512 {
			result.Outcome = "truncated"
			return result, nil
		}
		md.ResetRuleCache()
		matched := rule.Match(&md)
		action := rule.Action()
		result.Steps = append(result.Steps, rootTraceStep{i + 1, action.Type(), matched, boundedDiagnosticText(rule.String(), 64)})
		if !matched {
			continue
		}
		switch value := action.(type) {
		case *R.RuleActionRoute:
			result.Outcome, result.Outbound = "route", value.Outbound
		case *R.RuleActionBypass:
			if value.Outbound == "" {
				continue
			}
			result.Outcome, result.Outbound = "bypass", value.Outbound
		case *R.RuleActionReject, *R.RuleActionHijackDNS:
			result.Outcome = action.Type()
		case *R.RuleActionRouteOptions:
			if value.OverrideAddress.IsValid() || value.OverridePort != 0 {
				result.Outcome = "needs_context"
			} else {
				continue
			}
		case *R.RuleActionSniff:
			// No packet exists for this dry run; for a hostname the caller supplied the
			// candidate domain explicitly. Do not claim any packet/application metadata.
			continue
		default:
			// Resolve and newer actions can transform later rule inputs. Never pretend
			// later steps still describe what the live router would do.
			result.Outcome = "needs_context"
		}
		return result, nil
	}
	result.Outcome, result.Outbound = "fallback", defaultTag
	return result, nil
}

func boundedDiagnosticText(s string, maxRunes int) string {
	var b strings.Builder
	for i, r := range []rune(s) {
		if i >= maxRunes {
			b.WriteRune('…')
			break
		}
		if !unicode.IsControl(r) && !unicode.Is(unicode.Cf, r) {
			b.WriteRune(r)
		}
	}
	return b.String()
}

func rootTraceTarget(input rootTraceInput, inbound, inboundType string) (string, adapter.InboundContext, error) {
	target := strings.TrimSpace(input.Target)
	md := adapter.InboundContext{Network: input.Network, Inbound: inbound, InboundType: inboundType}
	invalid := errors.New("invalid diagnostic input")
	if target == "" || len(target) > 255 || input.Port == 0 || (input.Network != "tcp" && input.Network != "udp") {
		return "", md, invalid
	}
	if ip, err := netip.ParseAddr(target); err == nil && ip.Zone() == "" {
		ip = ip.Unmap()
		md.Destination = M.Socksaddr{Addr: ip, Port: input.Port}
		md.IPVersion = 4
		if ip.Is6() {
			md.IPVersion = 6
		}
		return ip.String(), md, nil
	}
	host, err := idna.Lookup.ToASCII(strings.TrimSuffix(target, "."))
	if err != nil || host == "" || len(host) > 253 {
		return "", md, invalid
	}
	host = strings.ToLower(host)
	for _, label := range strings.Split(host, ".") {
		if label == "" || len(label) > 63 || label[0] == '-' || label[len(label)-1] == '-' {
			return "", md, invalid
		}
		for _, c := range label {
			if !(c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-') {
				return "", md, invalid
			}
		}
	}
	md.Domain = host
	md.Destination = M.Socksaddr{Fqdn: host, Port: input.Port}
	return host, md, nil
}

func rootRulesetLookup(input rootTraceInput, inbound, inboundType string, tags []string, router adapter.Router) (rootTraceResult, error) {
	target, md, err := rootTraceTarget(input, inbound, inboundType)
	if err != nil {
		return rootTraceResult{}, err
	}
	result := rootTraceResult{Target: target, Total: len(tags), Outcome: "rulesets", Steps: []rootTraceStep{}}
	for i, tag := range tags {
		if i == 256 {
			result.Outcome = "truncated"
			break
		}
		set, ok := router.RuleSet(tag)
		if !ok {
			continue
		}
		md.ResetRuleCache()
		if set.Match(&md) {
			result.Records = append(result.Records, boundedDiagnosticText(tag, 96))
		}
	}
	return result, nil
}

func rootToolDNS(ctx context.Context, input rootTraceInput, inbound, inboundType string, router adapter.DNSRouter) (rootTraceResult, error) {
	target, md, err := rootTraceTarget(input, inbound, inboundType)
	if err != nil || md.Domain == "" || router == nil {
		return rootTraceResult{}, errors.New("invalid DNS query")
	}
	qtype := map[string]uint16{"dns-a": dns.TypeA, "dns-aaaa": dns.TypeAAAA, "dns-cname": dns.TypeCNAME, "dns-mx": dns.TypeMX, "dns-ns": dns.TypeNS, "dns-txt": dns.TypeTXT, "dns-soa": dns.TypeSOA}[input.Mode]
	if qtype == 0 {
		return rootTraceResult{}, errors.New("unsupported DNS type")
	}
	ctx, cancel := context.WithTimeout(ctx, 1400*time.Millisecond)
	defer cancel()
	msg := new(dns.Msg).SetQuestion(dns.Fqdn(target), qtype)
	reply, err := router.Exchange(ctx, msg, adapter.DNSQueryOptions{DisableCache: true, DisableReverseMapping: true})
	if err != nil || reply == nil {
		return rootTraceResult{}, errors.New("DNS exchange failed")
	}
	result := rootTraceResult{Target: target, Steps: []rootTraceStep{}, Total: len(reply.Answer), Outcome: dns.RcodeToString[reply.Rcode]}
	for i, answer := range reply.Answer {
		if i == 32 {
			result.Outcome = "truncated"
			break
		}
		result.Records = append(result.Records, boundedDiagnosticText(answer.String(), 300))
	}
	return result, nil
}

// Unix socket in the supervisor-owned 0700 runtime directory. It is not a
// second network listener: only the authenticated supervisor channel relays it.
func startRootTraceSocket(ctx context.Context, path string, trace func(context.Context, rootTraceInput) (rootTraceResult, error)) (func(), error) {
	if err := os.Remove(path); err != nil && !errors.Is(err, os.ErrNotExist) {
		return nil, err
	}
	listener, err := net.Listen("unix", path)
	if err != nil {
		return nil, err
	}
	if err := os.Chmod(path, 0600); err != nil {
		_ = listener.Close()
		return nil, err
	}
	handle := func(conn net.Conn, input rootTraceInput) {
		defer conn.Close()
		if input.Mode == "speed-tool" {
			_ = conn.SetDeadline(time.Now().Add(30 * time.Second))
		} else if input.Mode == "group-check" {
			// 手动检测上限 manualCheckTimeout = 60 秒。
			_ = conn.SetDeadline(time.Now().Add(65 * time.Second))
		}
		requestCtx, cancel := context.WithCancel(ctx)
		peerDone := make(chan struct{})
		// 只在对端真正断开（Read 出错/EOF）时取消：请求 JSON 后的换行符
		// 可能未被 Decoder 消费，若读到杂字节就 cancel，长检测（group-check）
		// 会被误杀且不回结果。杂字节直接丢弃，继续等断开。
		go func() {
			defer close(peerDone)
			var b [1]byte
			for {
				if _, err := conn.Read(b[:]); err != nil {
					cancel()
					return
				}
			}
		}()
		if result, err := trace(requestCtx, input); err == nil && requestCtx.Err() == nil {
			_ = json.NewEncoder(conn).Encode(result)
		}
		cancel()
		_ = conn.Close()
		<-peerDone
	}
	done := make(chan struct{})
	go func() {
		defer close(done)
		for {
			conn, err := listener.Accept()
			if err != nil {
				return
			}
			_ = conn.SetDeadline(time.Now().Add(9 * time.Second))
			if ctx.Err() != nil {
				_ = conn.Close()
				continue
			}
			var input rootTraceInput
			if json.NewDecoder(io.LimitReader(conn, 1024)).Decode(&input) != nil {
				_ = conn.Close()
				continue
			}
			// preview.1 复审 P2-2：长请求（group-check/speed-*）起 goroutine，
			// accept 循环立即继续，短查询（group-snapshot/core-info 等）不再
			// 被最长 65s 的检测挡在 accept 队列里；短请求照旧串行处理。
			// stop 关闭 listener 后不等待在途长请求，ctx 会取消它们。
			if input.Mode == "group-check" || input.Mode == "speed-tool" ||
				strings.HasPrefix(input.Mode, "speed-") {
				go handle(conn, input)
			} else {
				handle(conn, input)
			}
		}
	}()
	return func() { _ = listener.Close(); <-done }, nil
}
