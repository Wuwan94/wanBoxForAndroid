// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"net"
	"testing"

	"github.com/sagernet/sing-box/adapter/outbound"
	M "github.com/sagernet/sing/common/metadata"
)

func TestOneWayUDPAssociationAndCloseDoNotChangeExistingFailureEvidence(t *testing.T) {
	receiver, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer receiver.Close()
	dst := M.ParseSocksaddr(receiver.LocalAddr().String())
	ctx := context.Background()
	for _, path := range []string{"packet", "connected"} {
		t.Run(path, func(t *testing.T) {
			member := &startupOutbound{Adapter: outbound.NewAdapter("loopback", "a", []string{"tcp", "udp"}, nil)}
			group := startupGroupWithMembers(t, ctx, "http://example.invalid/204", member)
			group.applyMemberFailure(member.Tag())
			urltest := &URLTest{group: group}
			if path == "packet" {
				c, err := urltest.listenOne(ctx, false, member, dst)
				if err != nil {
					t.Fatal(err)
				}
				_, err = c.WriteTo([]byte{1, 2, 3}, receiver.LocalAddr())
				_ = c.Close()
				if err != nil {
					t.Fatal(err)
				}
			} else {
				c, err := urltest.dialOne(ctx, false, member, "udp", dst)
				if err != nil {
					t.Fatal(err)
				}
				_, err = c.Write([]byte{1, 2, 3})
				_ = c.Close()
				if err != nil {
					t.Fatal(err)
				}
			}
			if got := group.applyMemberFailure(member.Tag()); got != 2 {
				t.Fatalf("one-way UDP changed prior failure evidence: next failure = %d, want 2", got)
			}
		})
	}
}
