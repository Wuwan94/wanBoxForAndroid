//go:build with_netbird

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import "testing"

// With with_netbird the libcore registries accept NetBird endpoints and DNS
// servers. Only box.New runs (no Start): nothing dials the management server or
// writes the state directory. CI's default libcore test tags do not include
// with_netbird; run locally with the CORE_TAGS set plus with_netbird.
func TestNetBirdEndpointConfigBuildsWithTag(t *testing.T) {
	instance, err := checkConfig(netBirdEndpointConfig)
	if err != nil {
		t.Fatalf("NetBird endpoint config must pass box.New with with_netbird: %v", err)
	}
	if err := instance.Close(); err != nil {
		t.Fatalf("close checked instance: %v", err)
	}
}

func TestNetBirdDNSServerConfigBuildsWithTag(t *testing.T) {
	instance, err := checkConfig(netBirdDNSServerConfig)
	if err != nil {
		t.Fatalf("NetBird DNS server config must pass box.New with with_netbird: %v", err)
	}
	if err := instance.Close(); err != nil {
		t.Fatalf("close checked instance: %v", err)
	}
}
