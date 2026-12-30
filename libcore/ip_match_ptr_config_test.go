// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"strings"
	"testing"

	"github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/service"
)

// ip_match_ptr (sing-box v1.15.0-beta.7) must reach the kernel through the
// libcore registries unchanged: a plain PTR rule starts, and the kernel's
// mutual-exclusion checks still reject the invalid combinations.

func startDNSRuleConfig(t *testing.T, rule string) error {
	t.Helper()
	config := `{
  "log": {"disabled": true},
  "dns": {
    "servers": [{"type": "udp", "tag": "dns-direct", "server": "127.0.0.1", "server_port": 53}],
    "rules": [` + rule + `]
  },
  "outbounds": [{"type": "direct", "tag": "direct"}],
  "route": {"final": "direct"}
}`
	ctx := box.Context(
		context.Background(),
		nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(),
		nekoboxAndroidOutboundRegistry(),
		nekoboxAndroidEndpointRegistry(),
		nekoboxAndroidDNSTransportRegistry(nil),
		nekoboxAndroidServiceRegistry(),
		nekoboxAndroidCertificateProviderRegistry(),
	)
	ctx = service.ContextWithDefaultRegistry(ctx)
	var options option.Options
	if err := options.UnmarshalJSONContext(ctx, []byte(config)); err != nil {
		return err
	}
	instance, err := box.New(box.Options{Options: options, Context: ctx})
	if err != nil {
		return err
	}
	defer instance.Close()
	return instance.Start()
}

func requireDNSRuleError(t *testing.T, err error, fragments ...string) {
	t.Helper()
	if err == nil {
		t.Fatalf("expected an error containing %q, got nil", fragments)
	}
	for _, fragment := range fragments {
		if !strings.Contains(err.Error(), fragment) {
			t.Fatalf("error %q does not contain %q", err, fragment)
		}
	}
}

func TestIPMatchPTRRuleStarts(t *testing.T) {
	err := startDNSRuleConfig(t, `{"ip_match_ptr": true, "ip_cidr": ["203.0.113.0/24"], "server": "dns-direct"}`)
	if err != nil {
		t.Fatalf("ip_match_ptr rule without match_response must start: %v", err)
	}
}

func TestIPMatchPTRRejectsMatchResponse(t *testing.T) {
	for _, matchResponse := range []string{`true`, `"tag1"`} {
		err := startDNSRuleConfig(t, `{"ip_match_ptr": true, "match_response": `+matchResponse+`, "ip_cidr": ["203.0.113.0/24"], "server": "dns-direct"}`)
		requireDNSRuleError(t, err, "`ip_match_ptr` and `match_response` are mutually exclusive")
	}
}

func TestIPMatchPTRRejectsRuleSetIPCIDRMatchSource(t *testing.T) {
	err := startDNSRuleConfig(t, `{"ip_match_ptr": true, "rule_set_ip_cidr_match_source": true, "ip_cidr": ["203.0.113.0/24"], "server": "dns-direct"}`)
	requireDNSRuleError(t, err, "`ip_match_ptr` and `rule_set_ip_cidr_match_source` are mutually exclusive")
}

// ip_match_ptr disables legacy DNS mode, so a sibling rule using ip_cidr as a
// response filter must enable match_response (beta.7 behavior; in legacy mode
// the same lone rule is still accepted as a deprecated address limit).
func TestDNSRuleIPCIDRWithoutIPMatchPTRStillNeedsMatchResponse(t *testing.T) {
	err := startDNSRuleConfig(t, `{"ip_match_ptr": true, "ip_cidr": ["198.51.100.0/24"], "server": "dns-direct"},
      {"ip_cidr": ["203.0.113.0/24"], "server": "dns-direct"}`)
	requireDNSRuleError(t, err, "require match_response to be enabled")
}
