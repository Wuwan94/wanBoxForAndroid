package libcore

import (
	"context"
	"fmt"
	"strings"
	"testing"

	box "github.com/sagernet/sing-box"
	C "github.com/sagernet/sing-box/constant"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/service"

	customVless "libcore/protocol/vless"
)

func tlsMigrationContext() context.Context {
	ctx := box.Context(
		context.Background(),
		nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(),
		nekoboxAndroidOutboundRegistry(),
		nekoboxAndroidEndpointRegistry(),
		nekoboxAndroidDNSTransportRegistry(nil),
		nekoboxAndroidServiceRegistry(),
		nekoboxAndroidCertificateProviderRegistry(),
	)
	return service.ContextWithDefaultRegistry(ctx)
}

func parseTLSMigrationConfig(config string) (*customVless.VLESSOutboundOptions, error) {
	var options option.Options
	if err := options.UnmarshalJSONContext(tlsMigrationContext(), []byte(config)); err != nil {
		return nil, err
	}
	outbound, ok := options.Outbounds[0].Options.(*customVless.VLESSOutboundOptions)
	if !ok {
		return nil, fmt.Errorf("unexpected outbound options type %T", options.Outbounds[0].Options)
	}
	return outbound, nil
}

func TestMigrateLegacyTLSFragmentPair(t *testing.T) {
	config := `{
	  "outbounds": [
	    {
	      "type": "vless",
	      "tag": "proxy",
	      "uuid": "bf000d23-0752-40b4-affe-68f7707a9661",
	      "server": "192.0.2.1",
	      "server_port": 1080,
	      "tls": {
	        "enabled": true,
	        "server_name": "example.com",
	        "fragment": true,
	        "record_fragment": true,
	        "fragment_fallback_delay": "20ms"
	      }
	    }
	  ]
	}`
	// Sanity: beta.4 rejects the legacy pair when it reaches the parser untouched.
	if _, err := parseTLSMigrationConfig(config); err == nil {
		t.Fatal("expected legacy fragment + record_fragment pair to be rejected without migration")
	}

	migrated := migrateLegacyTLS(config)
	if strings.Contains(migrated, "record_fragment") {
		t.Fatalf("record_fragment should be removed after migration: %s", migrated)
	}
	if !strings.Contains(migrated, `"fragment":"segment"`) {
		t.Fatalf("fragment should become segment: %s", migrated)
	}
	outbound, err := parseTLSMigrationConfig(migrated)
	if err != nil {
		t.Fatalf("parse migrated config: %v", err)
	}
	if outbound.TLS == nil {
		t.Fatal("tls options missing after migration")
	}
	if outbound.TLS.Fragment != option.TLSFragment(C.TLSFragmentSegment) {
		t.Fatalf("fragment = %q, want %q", outbound.TLS.Fragment, C.TLSFragmentSegment)
	}
	if outbound.TLS.ServerName != "example.com" {
		t.Fatalf("server_name = %q, want example.com", outbound.TLS.ServerName)
	}
	if outbound.TLS.FragmentFallbackDelay.Build().String() != "20ms" {
		t.Fatalf("fragment_fallback_delay = %s, want 20ms", outbound.TLS.FragmentFallbackDelay.Build())
	}
}

func TestMigrateLegacyTLSKeepsStringFragmentModes(t *testing.T) {
	for _, method := range []string{C.TLSFragmentRecord, C.TLSFragmentDisorder} {
		config := `{"outbounds":[{"type":"vless","tag":"proxy","uuid":"bf000d23-0752-40b4-affe-68f7707a9661","server":"192.0.2.1","server_port":1080,"tls":{"enabled":true,"fragment":"` + method + `"}}]}`
		if got := migrateLegacyTLS(config); got != config {
			t.Fatalf("method %s: migrateLegacyTLS changed config: %s", method, got)
		}
		outbound, err := parseTLSMigrationConfig(config)
		if err != nil {
			t.Fatalf("method %s: parse: %v", method, err)
		}
		if outbound.TLS == nil || outbound.TLS.Fragment != option.TLSFragment(method) {
			t.Fatalf("method %s: unexpected fragment %#v", method, outbound.TLS)
		}
	}
}

func TestMigrateLegacyTLSLeavesStandaloneRecordFragment(t *testing.T) {
	config := `{"outbounds":[{"type":"vless","tag":"proxy","uuid":"bf000d23-0752-40b4-affe-68f7707a9661","server":"192.0.2.1","server_port":1080,"tls":{"enabled":true,"record_fragment":true}}]}`
	if got := migrateLegacyTLS(config); got != config {
		t.Fatalf("migrateLegacyTLS should leave standalone record_fragment untouched: %s", got)
	}
	outbound, err := parseTLSMigrationConfig(config)
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if outbound.TLS == nil || outbound.TLS.Fragment != option.TLSFragment(C.TLSFragmentRecord) {
		t.Fatalf("fragment = %#v, want record", outbound.TLS)
	}
}

func TestMigrateLegacyTLSLeavesLegacyBooleanFragment(t *testing.T) {
	config := `{"outbounds":[{"type":"vless","tag":"proxy","uuid":"bf000d23-0752-40b4-affe-68f7707a9661","server":"192.0.2.1","server_port":1080,"tls":{"enabled":true,"fragment":true}}]}`
	if got := migrateLegacyTLS(config); got != config {
		t.Fatalf("migrateLegacyTLS should leave legacy boolean fragment untouched: %s", got)
	}
	outbound, err := parseTLSMigrationConfig(config)
	if err != nil {
		t.Fatalf("parse: %v", err)
	}
	if outbound.TLS == nil || outbound.TLS.Fragment != option.TLSFragment(C.TLSFragmentSegment) {
		t.Fatalf("fragment = %#v, want segment", outbound.TLS)
	}
}

func TestMigrateLegacyTLSIgnoresInvalidJSON(t *testing.T) {
	config := `{"outbounds": [ {"tls": {"fragment": true, "record_fragment": true}`
	if got := migrateLegacyTLS(config); got != config {
		t.Fatalf("invalid JSON should be returned unchanged: %s", got)
	}
}
