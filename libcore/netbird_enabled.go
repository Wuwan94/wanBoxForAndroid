//go:build with_netbird

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"github.com/sagernet/sing-box/adapter/endpoint"
	"github.com/sagernet/sing-box/dns"
	"github.com/sagernet/sing-box/protocol/netbird"
)

// libcore builds its own registries instead of sing-box's include package, so
// NetBird (sing-box v1.15.0-beta.7) must be registered here as well.
func registerNetBirdEndpoint(registry *endpoint.Registry) {
	netbird.RegisterEndpoint(registry)
}

func registerNetBirdTransport(registry *dns.TransportRegistry) {
	netbird.RegisterTransport(registry)
}
