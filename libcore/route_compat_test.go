package libcore

import (
	"testing"
)

// Beta.4 config surface: HTTP client connection rotation, wireguard /
// tailscale-disco sniffers, and resolve route_only. The config must pass the
// sing-box option parser and box initialization without errors.
const routeCompatBeta4Config = `{
  "log": { "disabled": true },
  "http_clients": [
    {
      "tag": "http-client",
      "version": 2,
      "connection_rotation_interval": "10m"
    }
  ],
  "outbounds": [
    { "type": "direct", "tag": "direct" }
  ],
  "route": {
    "rules": [
      {
        "action": "sniff",
        "sniffer": ["wireguard", "tailscale-disco"],
        "protocol": ["wireguard", "tailscale-disco"]
      },
      {
        "action": "resolve",
        "route_only": true,
        "strategy": "prefer_ipv4"
      }
    ]
  }
}`

func TestBeta4RouteOnlyAndRotationConfigAccepted(t *testing.T) {
	instance, err := checkConfig(routeCompatBeta4Config)
	if err != nil {
		t.Fatalf("beta.4 config check failed: %v", err)
	}
	if err := instance.Close(); err != nil {
		t.Fatalf("close checked instance: %v", err)
	}
}
