// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"net"
	"sync"
	"sync/atomic"
	"time"

	"github.com/sagernet/sing/common"
	N "github.com/sagernet/sing/common/network"
)

// passiveConn 在首包到达前必须拦截每一次读写以取得证据；首包之后看门狗使命
// 结束，此时向 bufio.Copy 暴露 Upstream/ReaderReplaceable/WriterReplaceable，
// 让内核卸掉这层包装走 splice/向量化写（B10）。
//
// B3：包装层必须透传内层的 EarlyWriter/Upstream 等可选接口，否则
// kickWriteHandshake 看不到 VLESS/Trojan/SS2022 的「写前需握手」语义，
// 客户端不先发请求头，SSH/SMTP 等服务端先发协议的连接会挂死。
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
	// watchDone 在首包（或关闭）后置位，此后包装层可被安全替换。
	watchDone atomic.Bool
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
	c.watchDone.Store(true)
}

func (c *passiveConn) Close() error {
	c.mu.Lock()
	c.closed = true
	c.finishWatchLocked()
	c.mu.Unlock()
	return c.Conn.Close()
}

// --- B3：透传内层的握手与上游语义 ---

// NeedHandshakeForWrite 透传内层 EarlyWriter，使 kickWriteHandshake 能看到
// 「写前需先握手」的协议（VLESS/Trojan/SS2022），避免服务端先发协议挂死。
func (c *passiveConn) NeedHandshakeForWrite() bool {
	return N.NeedHandshakeForWriteAny(c.Conn)
}

// NeedHandshakeForRead 透传内层 EarlyReader。
func (c *passiveConn) NeedHandshakeForRead() bool {
	return N.NeedHandshakeForReadAny(c.Conn)
}

// NeedHandshake 兼容已废弃的 EarlyConn 接口。
func (c *passiveConn) NeedHandshake() bool {
	if early, ok := common.Cast[N.EarlyConn](c.Conn); ok {
		return early.NeedHandshake()
	}
	return N.NeedHandshakeForWriteAny(c.Conn) || N.NeedHandshakeForReadAny(c.Conn)
}

// Upstream 暴露内层连接，供内核的 unwrap 链路使用。
func (c *passiveConn) Upstream() any {
	return c.Conn
}

// UpstreamReader / UpstreamWriter 供 UnwrapCountReader/UnwrapCountWriter 使用。
func (c *passiveConn) UpstreamReader() any { return c.Conn }

func (c *passiveConn) UpstreamWriter() any { return c.Conn }

// ReaderReplaceable / WriterReplaceable 只在首包看门狗使命结束后才允许替换：
// 此前每次读写都必须经过包装层以取得证据，替换掉会丢失停滞检测。
func (c *passiveConn) ReaderReplaceable() bool { return c.watchDone.Load() }

func (c *passiveConn) WriterReplaceable() bool { return c.watchDone.Load() }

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
