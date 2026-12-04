// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"net"
	"sync"
	"time"
)

// passiveConn intentionally does not expose an unwrapping fast path: payload
// copy must enter Read/Write for first-byte evidence, not the dial handshake.
type passiveConn struct {
	net.Conn
	mu         sync.Mutex
	state      passiveFirstByte
	timer      *time.Timer
	received   bool
	reversed   bool
	closed     bool
	onResponse func()
	onStall    func()
	onTraffic  func(int, bool)
}

func newPassiveConn(conn net.Conn, onResponse, onStall func()) *passiveConn {
	return &passiveConn{Conn: conn, onResponse: onResponse, onStall: onStall}
}

func (c *passiveConn) Read(p []byte) (int, error) {
	n, err := c.Conn.Read(p)
	if c.reversed {
		c.observeRequest(n)
	} else {
		c.observeResponse(n)
	}
	return n, err
}

func (c *passiveConn) observeResponse(n int) {
	if n > 0 && c.onTraffic != nil {
		c.onTraffic(n, false)
	}
	c.mu.Lock()
	var response func()
	if n > 0 && !c.received && !c.closed {
		c.received = true
		c.finishWatchLocked()
		response = c.onResponse
	}
	c.mu.Unlock()
	if response != nil {
		response()
	}
}

func (c *passiveConn) Write(p []byte) (int, error) {
	n, err := c.Conn.Write(p)
	if c.reversed {
		c.observeResponse(n)
	} else {
		c.observeRequest(n)
	}
	return n, err
}

func (c *passiveConn) observeRequest(n int) {
	if n > 0 && c.onTraffic != nil {
		c.onTraffic(n, true)
	}
	if n > 0 && c.onStall != nil {
		c.mu.Lock()
		now := time.Now()
		before := c.state.deadline
		c.state.wrote(now, n)
		if before != c.state.deadline {
			if c.timer == nil {
				c.timer = time.AfterFunc(time.Until(c.state.deadline), c.checkDeadline)
			} else {
				c.timer.Reset(time.Until(c.state.deadline))
			}
		}
		c.mu.Unlock()
	}
}

func (c *passiveConn) checkDeadline() {
	c.mu.Lock()
	if !c.state.due(time.Now()) {
		c.mu.Unlock()
		return
	}
	c.mu.Unlock()
	c.onStall()
}

func (c *passiveConn) waitingForResponse() bool {
	c.mu.Lock()
	defer c.mu.Unlock()
	return !c.received && !c.closed
}

func (c *passiveConn) finishWatchLocked() {
	c.state.close()
	if c.timer != nil {
		c.timer.Stop()
	}
}

func (c *passiveConn) Close() error {
	c.mu.Lock()
	c.closed = true
	c.finishWatchLocked()
	c.mu.Unlock()
	return c.Conn.Close()
}

// WatchFirstResponse shares the payload-based TCP watchdog with the other
// outbound groups. The callback must recheck pending after any async probe.
func WatchFirstResponse(conn net.Conn, onResponse func(), onStall func(pending func() bool, closeStalled func())) net.Conn {
	return watchFirstResponse(conn, false, onResponse, onStall)
}

func watchFirstResponse(conn net.Conn, reversed bool, onResponse func(), onStall func(func() bool, func())) net.Conn {
	var watched *passiveConn
	watched = newPassiveConn(conn, onResponse, func() { onStall(watched.waitingForResponse, func() { _ = watched.Close() }) })
	watched.reversed = reversed
	return watched
}
