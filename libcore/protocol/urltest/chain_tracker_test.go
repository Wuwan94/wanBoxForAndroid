// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"io"
	"net"
	"testing"

	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/adapter/outbound"
	M "github.com/sagernet/sing/common/metadata"
)

// chainFixture 是一个只承载 tag 的假出站，用于构造 OutboundChain。
type chainFixture struct {
	outbound.Adapter
}

func newChainFixture(tag string) *chainFixture {
	return &chainFixture{outbound.NewAdapter("fixture", tag, []string{"tcp"}, nil)}
}

func (f *chainFixture) DialContext(context.Context, string, M.Socksaddr) (net.Conn, error) {
	return nil, io.ErrUnexpectedEOF
}

func (f *chainFixture) ListenPacket(context.Context, M.Socksaddr) (net.PacketConn, error) {
	return nil, io.ErrUnexpectedEOF
}

// TestChainTrackerWrapsGroupResolvedByRouter 是 B1 的行为测试：
// alpha.16 的 Router 把组解析到叶子后直接拨号，不经过组的 DialContext，
// 因此看门狗必须在 tracker 这一层按 OutboundChain 归属重新挂上。
// 旧实现（无 ChainTracker）下这条连接不会被包装，断言必然失败。
func TestChainTrackerWrapsGroupResolvedByRouter(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	member := newChainFixture("leaf")
	group := startupGroupWithMembers(t, ctx, "http://probe.invalid/generate_204", member)

	ut := &URLTest{group: group}
	tracker := NewChainTracker(ctx)

	inward, app := net.Pipe()
	defer inward.Close()
	defer app.Close()

	metadata := adapter.InboundContext{
		OutboundChain: []adapter.Outbound{ut, member},
	}
	watched := tracker.RoutedConnection(ctx, inward, metadata, nil, ut)
	if _, ok := watched.(*passiveConn); !ok {
		t.Fatalf("B1: connection resolved by Router was not wrapped by the group watchdog, got %T", watched)
	}
}

// TestChainTrackerWrapsSingleCarrierByActualLeaf 是 B2 的行为测试：
// 手选多成员 selector 与单成员组（路由目标为 proxy）两种真实形态下，
// 都必须按链上实际叶子挂看门狗。旧实现依赖 rootSingleCarrier 解包 +
// tag 相等，这两种形态都永不生效。
func TestChainTrackerWrapsSingleCarrierByActualLeaf(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	leaf := newChainFixture("actual-leaf")
	tracker := NewChainTracker(ctx, NewSingleCarrierTracker(ctx, nil, "http://probe.invalid/generate_204", nil))

	inward, app := net.Pipe()
	defer inward.Close()
	defer app.Close()

	// 形态一：链上只有实际叶子（组里只有 1 个节点，路由目标解析到叶子）。
	metadata := adapter.InboundContext{OutboundChain: []adapter.Outbound{leaf}}
	watched := tracker.RoutedConnection(ctx, inward, metadata, nil, leaf)
	if _, ok := watched.(*passiveConn); !ok {
		t.Fatalf("B2: single actual leaf was not wrapped, got %T", watched)
	}
	if carrier := tracker.watchers[0].(*SingleCarrierTracker).currentCarrier(); carrier == nil || carrier.Tag() != "actual-leaf" {
		t.Fatalf("B2: tracker did not adopt the actual leaf as carrier, got %v", carrier)
	}
}

// TestChainTrackerSkipsDirectLeaf 断言直连/拦截类叶子不挂看门狗：
// 这类出站没有「服务端先回包」语义，挂了只会误判。
func TestChainTrackerSkipsDirectLeaf(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	direct := &chainFixture{outbound.NewAdapter("direct", "direct", []string{"tcp"}, nil)}
	tracker := NewChainTracker(ctx, NewSingleCarrierTracker(ctx, nil, "http://probe.invalid/generate_204", nil))

	inward, app := net.Pipe()
	defer inward.Close()
	defer app.Close()

	metadata := adapter.InboundContext{OutboundChain: []adapter.Outbound{direct}}
	watched := tracker.RoutedConnection(ctx, inward, metadata, nil, direct)
	if _, ok := watched.(*passiveConn); ok {
		t.Fatal("direct leaf must not be wrapped by the first-byte watchdog")
	}
}

// TestChainTrackerIgnoresEmptyChain 断言没有链信息时原样返回，不做包装。
func TestChainTrackerIgnoresEmptyChain(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	tracker := NewChainTracker(ctx, NewSingleCarrierTracker(ctx, nil, "http://probe.invalid/generate_204", nil))
	inward, app := net.Pipe()
	defer inward.Close()
	defer app.Close()

	watched := tracker.RoutedConnection(ctx, inward, adapter.InboundContext{}, nil, nil)
	if watched != inward {
		t.Fatal("empty chain must be returned unwrapped")
	}
}
