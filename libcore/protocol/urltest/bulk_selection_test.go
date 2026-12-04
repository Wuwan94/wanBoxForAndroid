// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"testing"
	"time"

	N "github.com/sagernet/sing/common/network"
)

func TestHealthyBulkTransferDefersLatencySwitch(t *testing.T) {
	for _, upload := range []bool{true, false} {
		current, faster := tierMemberTCP("current"), tierMemberTCP("faster")
		g := tierGroup(t, current, faster)
		storeTierHistory(t, g, current.Tag(), 500)
		g.performUpdateCheck()
		now := time.Now()
		for i := 0; i < 8; i++ {
			g.recordBulkTraffic(current.Tag(), now, 8<<10, upload)
		}
		storeTierHistory(t, g, faster.Tag(), 10)
		g.performUpdateCheck()
		if got, _ := g.Select(N.NetworkTCP); got != current {
			t.Fatal("latency-only optimization replaced a busy healthy carrier")
		}
		g.history.DeleteURLTestHistory(current.Tag())
		g.performUpdateCheck()
		if got, _ := g.Select(N.NetworkTCP); got != faster {
			t.Fatal("failed carrier was held behind the traffic guard")
		}
	}
}
