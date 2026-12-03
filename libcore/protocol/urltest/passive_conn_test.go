// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"net"
	"testing"
	"time"
)

func TestPassiveConnStallWithoutReadingOrClosing(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()
	stalled := make(chan struct{}, 1)
	conn := newPassiveConn(local, nil, func() { stalled <- struct{}{} })
	defer conn.Close()
	go func() { _, _ = remote.Read(make([]byte, 8)) }()
	start := time.Now()
	if _, err := conn.Write([]byte("request")); err != nil {
		t.Fatal(err)
	}
	select {
	case <-stalled:
		if time.Since(start) < 8*time.Second {
			t.Fatal("early stall")
		}
	case <-time.After(12 * time.Second):
		t.Fatal("no first-byte notification")
	}
}

func TestPassiveConnFirstReadCarriesEvidenceOnlyOnce(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()
	evidence := 0
	conn := newPassiveConn(local, func() { evidence++ }, func() {})
	defer conn.Close()
	go func() { _, _ = remote.Write([]byte("ok")) }()
	for i := 0; i < 2; i++ {
		if _, err := conn.Read(make([]byte, 1)); err != nil {
			t.Fatal(err)
		}
	}
	if evidence != 1 {
		t.Fatalf("observed %d first bytes", evidence)
	}
}
