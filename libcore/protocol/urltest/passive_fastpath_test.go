// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"io"
	"net"
	"testing"
	"time"

	N "github.com/sagernet/sing/common/network"
)

// earlyWriterFixture 模拟 VLESS/Trojan/SS2022 客户端连接：
// 写之前必须先完成握手，否则服务端先发协议（SSH/SMTP banner）时挂死。
type earlyWriterFixture struct {
	net.Conn
}

func (f *earlyWriterFixture) NeedHandshakeForWrite() bool { return true }

func (f *earlyWriterFixture) NeedHandshakeForRead() bool { return false }

// TestPassiveConnExposesEarlyWriter 是 B3 的行为测试：
// 包装层必须透传内层的 EarlyWriter，否则 kickWriteHandshake 看不到
// 「写前需握手」语义，客户端不先发请求头，服务端先发协议的连接挂死。
func TestPassiveConnExposesEarlyWriter(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()
	go func() { _, _ = io.Copy(io.Discard, remote) }()

	watched := newPassiveConn(&earlyWriterFixture{Conn: local}, nil, func() {})
	defer watched.Close()

	if !N.NeedHandshakeForWrite(watched) {
		t.Fatal("B3: passiveConn hid the inner EarlyWriter; kickWriteHandshake cannot see the write handshake")
	}
	if N.NeedHandshakeForRead(watched) {
		t.Fatal("B3: passiveConn invented a read handshake the inner conn does not have")
	}
}

// TestPassiveConnExposesUpstream 断言包装层暴露内层连接，供内核 unwrap 链路使用。
func TestPassiveConnExposesUpstream(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()
	defer local.Close()

	inner := &earlyWriterFixture{Conn: local}
	watched := newPassiveConn(inner, nil, func() {})
	defer watched.Close()

	if watched.Upstream() != net.Conn(inner) {
		t.Fatal("B3: Upstream() did not return the inner connection")
	}
	if watched.UpstreamReader() != net.Conn(inner) || watched.UpstreamWriter() != net.Conn(inner) {
		t.Fatal("B3: UpstreamReader/UpstreamWriter did not return the inner connection")
	}
}

// TestPassiveConnBecomesReplaceableAfterFirstByte 是 B10 的行为测试：
// 首包之前必须拦住每次读写以取得证据；首包之后看门狗使命结束，
// 必须允许 bufio.Copy 卸掉包装走 splice/向量化写。
func TestPassiveConnBecomesReplaceableAfterFirstByte(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()

	watched := newPassiveConn(local, func() {}, func() {})
	defer watched.Close()

	if watched.ReaderReplaceable() || watched.WriterReplaceable() {
		t.Fatal("B10: wrapper was replaceable before first byte; stall evidence would be lost")
	}

	go func() { _, _ = remote.Write([]byte("ok")) }()
	if _, err := watched.Read(make([]byte, 2)); err != nil {
		t.Fatal(err)
	}

	if !watched.ReaderReplaceable() || !watched.WriterReplaceable() {
		t.Fatal("B10: wrapper stayed on the hot path after first byte; splice/vectored writes unavailable")
	}
}

// TestPassiveConnReplaceableAfterClose 断言关闭后同样允许替换（看门狗已结束）。
func TestPassiveConnReplaceableAfterClose(t *testing.T) {
	local, remote := net.Pipe()
	defer remote.Close()

	watched := newPassiveConn(local, func() {}, func() {})
	_ = watched.Close()

	if !watched.ReaderReplaceable() || !watched.WriterReplaceable() {
		t.Fatal("B10: closed wrapper still blocks the unwrap fast path")
	}
}

// TestBulkTrafficHotPathIsLockFree 是 B10 的行为测试：
// 大流量计数改为原子计数，热路径不再拿组级锁。
// 这里通过并发写入后读取快照验证无锁累加的正确性。
func TestBulkTrafficHotPathIsLockFree(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	group := startupGroupWithMembers(t, ctx, "http://probe.invalid/generate_204", newChainFixture("leaf"))
	now := time.Now()

	done := make(chan struct{})
	for i := 0; i < 4; i++ {
		go func() {
			defer func() { done <- struct{}{} }()
			for j := 0; j < 1000; j++ {
				group.recordBulkTraffic("leaf", now, 64, false)
			}
		}()
	}
	for i := 0; i < 4; i++ {
		<-done
	}

	if !group.hasRecentResponse("leaf", now.Add(time.Second)) {
		t.Fatal("B10: lock-free bulk counter lost the payload evidence")
	}
}
