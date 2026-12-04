// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"net"
	"time"

	"github.com/sagernet/sing-box/adapter"
	N "github.com/sagernet/sing/common/network"
	"github.com/sagernet/sing-tun"
)

// ChainWatchGroup 是本仓库自有出站组对外暴露的「按连接归属挂看门狗」入口。
//
// alpha.16 的 route/route.go 在 resolveOutbound 里把组解析到叶子成员后直接拨号，
// 不经过组的 DialContext/dialOne，因此挂在组拨号路径上的首包看门狗对真实路由
// 流量不生效（B1）。Router 在调用 tracker 之前已经把完整的
// metadata.OutboundChain（组 + 叶子）填好，所以这里按 chain 归属重新挂一次，
// 无需改动内核补丁。
//
// leaf 是 chain 的最后一个元素，即实际承载这条连接的出站。
type ChainWatchGroup interface {
	// WatchChainConnection 包装一条已经由 Router 解析到 leaf 的连接。
	// 返回 nil 表示本组当前不接管这条连接（例如已关闭、leaf 不是本组成员）。
	WatchChainConnection(conn net.Conn, leaf adapter.Outbound) net.Conn
}

// ChainCarrierWatcher 是单节点（非组）场景的看门狗入口。
//
// B2：rootSingleCarrier 只解包「单成员 selector」，手选多成员时返回 nil；
// 且组里只有 1 个节点时路由目标是 proxy，与解包出的节点 tag 永不相等。
// 改为按 metadata.OutboundChain 的实际叶子判定，覆盖两种真实模块配置形态。
type ChainCarrierWatcher interface {
	WatchChainCarrier(conn net.Conn, leaf adapter.Outbound) net.Conn
}

// ChainTracker 在 Router 的连接建立接缝处按 OutboundChain 归属挂看门狗。
// 它不改变路由，也不二次看护组自身的拨号路径：链上若存在本仓库的组，
// 只取最外层的一个组接管，避免重复包装。
type ChainTracker struct {
	ctx      context.Context
	watchers []ChainCarrierWatcher
}

// NewChainTracker 创建一个按链归属的 tracker。watchers 用于链上没有组、
// 只剩单个实际承载出站时的兜底看护（B2）。
func NewChainTracker(ctx context.Context, watchers ...ChainCarrierWatcher) *ChainTracker {
	return &ChainTracker{ctx: ctx, watchers: watchers}
}

func (t *ChainTracker) RoutedConnection(ctx context.Context, conn net.Conn, metadata adapter.InboundContext, _ adapter.Rule, _ adapter.Outbound) net.Conn {
	if conn == nil {
		return conn
	}
	chain := metadata.OutboundChain
	if len(chain) == 0 {
		return conn
	}
	leaf := chain[len(chain)-1]
	if leaf == nil || t.ctx.Err() != nil {
		return conn
	}
	// 组优先：只让链上最外层的本仓库组接管，避免嵌套组重复包装。
	for _, hop := range chain[:len(chain)-1] {
		group, ok := hop.(ChainWatchGroup)
		if !ok {
			continue
		}
		if watched := group.WatchChainConnection(conn, leaf); watched != nil {
			return watched
		}
		break
	}
	// 链上没有组（或组拒绝接管）时，按实际叶子兜底。
	if isPassiveCarrier(leaf) {
		for _, watcher := range t.watchers {
			if watcher == nil {
				continue
			}
			if watched := watcher.WatchChainCarrier(conn, leaf); watched != nil {
				return watched
			}
		}
	}
	return conn
}

func (*ChainTracker) RoutedPacketConnection(_ context.Context, conn N.PacketConn, _ adapter.InboundContext, _ adapter.Rule, _ adapter.Outbound) N.PacketConn {
	return conn
}

func (*ChainTracker) RoutedFlow(context.Context, adapter.InboundContext, adapter.Rule, adapter.Outbound) tun.FlowTracker {
	return nil
}

// isPassiveCarrier 判定一个叶子出站是否值得挂首包看门狗。
// 直连/拦截/DNS 类出站没有「服务端先回包」语义，挂了只会误判。
func isPassiveCarrier(leaf adapter.Outbound) bool {
	if leaf == nil {
		return false
	}
	switch leaf.Type() {
	case "direct", "block", "dns", "selector", "urltest", "loadbalance":
		return false
	}
	return true
}

// WatchChainConnection 让 URLTest 组按链归属接管一条连接。
//
// 与 dialOne 的差别：dialOne 在组自己的拨号路径上包装，这里在 Router 已经
// 解析到叶子之后包装，因此两条路径不会同时命中同一条连接。
func (s *URLTest) WatchChainConnection(conn net.Conn, leaf adapter.Outbound) net.Conn {
	group := s.group
	if group == nil || s.closed.Load() || leaf == nil {
		return nil
	}
	// 只接管本组的直接成员；嵌套组由更外层的组负责。
	member := group.memberByTag(leaf.Tag())
	if member == nil {
		return nil
	}
	group.updateAccess.RLock()
	epoch := group.tierTCP.gate.epoch
	group.updateAccess.RUnlock()

	var watched *passiveConn
	watched = newPassiveConn(conn, func() {
		group.updateAccess.RLock()
		defer group.updateAccess.RUnlock()
		if group.ctx.Err() == nil && epoch == group.tierTCP.gate.epoch {
			group.resetMemberFailure(member.Tag())
		}
	}, func() {
		group.confirmPassiveStall(member, epoch, watched.waitingForResponse, func() { _ = watched.Close() }, func(ctx context.Context, candidate adapter.Outbound) (uint16, error) {
			return ProbeOutbound(ctx, candidate, group.link, probeMemberTimeout)
		})
	})
	watched.onTraffic = func(n int, upload bool) {
		group.recordBulkTraffic(member.Tag(), time.Now(), n, upload)
	}
	return watched
}

// memberByTag 返回本组中 tag 匹配的成员；不是本组成员时返回 nil。
func (g *URLTestGroup) memberByTag(tag string) adapter.Outbound {
	if tag == "" {
		return nil
	}
	for _, member := range g.outbounds {
		if member != nil && member.Tag() == tag {
			return member
		}
	}
	return nil
}

// WatchChainCarrier 让单节点追踪器按链上的实际叶子接管连接。
// 取代原先「selector 单成员才解包 + tag 相等」的判定（B2）。
func (s *SingleCarrierTracker) WatchChainCarrier(conn net.Conn, leaf adapter.Outbound) net.Conn {
	if leaf == nil || s.ctx.Err() != nil {
		return nil
	}
	s.carrier.Store(&leaf)
	return watchFirstResponse(conn, true, func() {
		s.lastResponse.Store(time.Now().UnixMilli())
		s.responseSeq.Add(1)
	}, func(pending func() bool, closeStalled func()) {
		s.probeStalled(pending, closeStalled)
	})
}
