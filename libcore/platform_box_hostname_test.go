// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later

package libcore

import (
	"testing"

	"github.com/sagernet/sing-box/adapter"
)

// sing-box v1.15.0-beta.7 renamed PlatformInterface.TailscaleHostname to
// DeviceHostname (also used by NetBird). The root wrapper reports no device
// hostname so the kernel keeps its own default.
func TestRootPlatformReportsNoDeviceHostname(t *testing.T) {
	var platform adapter.PlatformInterface = &boxPlatformInterfaceWrapper{}
	if hostname := platform.DeviceHostname(); hostname != "" {
		t.Fatalf("DeviceHostname() = %q, want empty", hostname)
	}
}
