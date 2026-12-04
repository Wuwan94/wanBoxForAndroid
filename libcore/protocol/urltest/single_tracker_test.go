// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"io"
	"net"
	"testing"
	"time"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	M "github.com/sagernet/sing/common/metadata"
)

type singleWatchFixture struct{ outbound.Adapter }

func (f *singleWatchFixture) DialContext(context.Context, string, M.Socksaddr) (net.Conn, error) {
	return nil, io.ErrUnexpectedEOF
}
func (f *singleWatchFixture) ListenPacket(context.Context, M.Socksaddr) (net.PacketConn, error) {
	return nil, io.ErrUnexpectedEOF
}

func TestSingleCarrierTrackerClosesBlackholedRequestAndResetsDNS(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	carrier := &singleWatchFixture{outbound.NewAdapter("fixture", "only", []string{"tcp"}, nil)}
	reset := make(chan struct{}, 1)
	tracker := NewSingleCarrierTracker(ctx, carrier, "http://probe.invalid/generate_204", func() { reset <- struct{}{} })
	inward, app := net.Pipe()
	defer inward.Close()
	defer app.Close()
	watched := tracker.RoutedConnection(ctx, inward, adapter.InboundContext{}, nil, carrier)
	defer watched.Close()
	go func() { _, _ = app.Write([]byte("request")) }()
	if _, err := io.ReadFull(watched, make([]byte, 7)); err != nil {
		t.Fatal(err)
	}
	select {
	case <-reset:
		t.Fatal("probe recovery ran before the eight-second watchdog")
	case <-time.After(7 * time.Second):
	}
	select {
	case <-reset:
	case <-time.After(4 * time.Second):
		t.Fatal("confirmed carrier failure did not reset DNS")
	}
	_ = app.SetReadDeadline(time.Now().Add(time.Second))
	if _, err := app.Read(make([]byte, 1)); err != io.EOF {
		t.Fatalf("stalled connection remained open: %v", err)
	}
}
