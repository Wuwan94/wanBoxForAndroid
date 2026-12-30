//go:build !with_netbird

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"strings"
	"testing"
)

const netBirdNotIncluded = "NetBird is not included in this build, rebuild with -tags with_netbird"

// Default builds (no with_netbird tag) still parse NetBird endpoints and DNS
// servers, and fail with an explicit capability error instead of
// "unknown endpoint type".
func TestNetBirdEndpointWithoutTagReportsNotIncluded(t *testing.T) {
	instance, err := checkConfig(netBirdEndpointConfig)
	if err == nil {
		_ = instance.Close()
		t.Fatal("NetBird endpoint must fail in a build without with_netbird")
	}
	if !strings.Contains(err.Error(), netBirdNotIncluded) {
		t.Fatalf("want %q, got: %v", netBirdNotIncluded, err)
	}
}

func TestNetBirdDNSServerWithoutTagReportsNotIncluded(t *testing.T) {
	instance, err := checkConfig(netBirdDNSServerConfig)
	if err == nil {
		_ = instance.Close()
		t.Fatal("NetBird DNS server must fail in a build without with_netbird")
	}
	if !strings.Contains(err.Error(), netBirdNotIncluded) {
		t.Fatalf("want %q, got: %v", netBirdNotIncluded, err)
	}
}
