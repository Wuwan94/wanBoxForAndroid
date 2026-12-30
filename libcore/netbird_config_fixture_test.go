// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

// Minimal NetBird configs shared by the tagged and untagged tests. They are only
// parsed and passed to box.New (never started), so nothing dials the management
// server or writes a state directory.
const netBirdEndpointConfig = `{
  "log": {"disabled": true},
  "endpoints": [
    {"type": "netbird", "tag": "nb", "management_url": "https://netbird.example", "setup_key": "synthetic-setup-key"}
  ],
  "outbounds": [{"type": "direct", "tag": "direct"}],
  "route": {"final": "direct"}
}`

const netBirdDNSServerConfig = `{
  "log": {"disabled": true},
  "dns": {
    "servers": [{"type": "netbird", "tag": "dns-nb", "endpoint": "nb", "accept_search_domain": true}]
  },
  "endpoints": [
    {"type": "netbird", "tag": "nb", "management_url": "https://netbird.example", "setup_key": "synthetic-setup-key"}
  ],
  "outbounds": [{"type": "direct", "tag": "direct"}],
  "route": {"final": "direct"}
}`
