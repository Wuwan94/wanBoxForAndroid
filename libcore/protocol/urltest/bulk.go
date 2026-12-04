// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"sync"
	"sync/atomic"
	"time"
)

const (
	bulkSampleWindow = time.Second
	bulkQuietWindow  = 2 * time.Second
	// recentResponseWindow 是「近期有回包」的统一判定窗口。
	// B11：原先 URLTest 用 15 秒、负载均衡与单节点用 30 秒，三处不一致；
	// 现统一为 15 秒（与组内探测轮次节奏一致），三处共用本常量。
	recentResponseWindow = 15 * time.Second
	bulkSampleBytes      = 32 << 10
)

// RecentResponseWindow 是「近期有回包」判定窗口的导出形式，供负载均衡与
// 单节点追踪共用同一口径（B11）。
const RecentResponseWindow = recentResponseWindow

// bulkWindow 记录单个方向（下行/上行）的流量证据。
//
// B10：原先每次读写都要拿组级 bulkMu，热路径上竞争严重。现在写入侧只做
// 原子累加与原子时间戳更新，读取侧（每轮探测/停滞复查，低频）才取锁取快照。
type bulkWindow struct {
	// startNanos 与 bytes 共同构成「当前采样窗口」；写入侧无锁更新，
	// 读取侧用 Load 取得一致性足够的快照即可（不要求跨字段原子）。
	startNanos  atomic.Int64
	bytes       atomic.Int64
	lastBulk    atomic.Int64
	lastPayload atomic.Int64
}

type bulkTagState struct {
	down bulkWindow
	up   bulkWindow
}

type bulkStore struct {
	mu   sync.Mutex
	tags map[string]*bulkTagState
}

// tagState 取得（必要时创建）某 tag 的流量状态。仅在首次见到该 tag 时持锁。
func (s *bulkStore) tagState(tag string) *bulkTagState {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.tags == nil {
		s.tags = make(map[string]*bulkTagState)
	}
	state := s.tags[tag]
	if state == nil {
		state = new(bulkTagState)
		s.tags[tag] = state
	}
	return state
}

// lookup 只读取得某 tag 的流量状态；不存在时返回 nil（不创建）。
func (s *bulkStore) lookup(tag string) *bulkTagState {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.tags[tag]
}

// record 无锁记录一次流量。热路径调用，不再取组级锁。
func (w *bulkWindow) record(at time.Time, n int) {
	if n <= 0 {
		return
	}
	atNanos := at.UnixNano()
	if atNanos > w.lastPayload.Load() {
		w.lastPayload.Store(atNanos)
	}
	start := w.startNanos.Load()
	if start == 0 || atNanos-start >= int64(bulkSampleWindow) {
		w.startNanos.Store(atNanos)
		w.bytes.Store(0)
	}
	if n >= bulkSampleBytes-int(w.bytes.Load()) {
		w.bytes.Store(bulkSampleBytes)
		w.lastBulk.Store(atNanos)
	} else {
		w.bytes.Add(int64(n))
	}
}

func (w *bulkWindow) snapshot() (lastBulk, lastPayload time.Time) {
	if nanos := w.lastBulk.Load(); nanos != 0 {
		lastBulk = time.Unix(0, nanos)
	}
	if nanos := w.lastPayload.Load(); nanos != 0 {
		lastPayload = time.Unix(0, nanos)
	}
	return
}

func (g *URLTestGroup) recordBulkTraffic(tag string, at time.Time, n int, upload bool) {
	if n <= 0 {
		return
	}
	state := g.bulk.tagState(tag)
	if upload {
		state.up.record(at, n)
	} else {
		state.down.record(at, n)
	}
}

func (g *URLTestGroup) hasBulkTraffic(tag string, now time.Time) bool {
	state := g.bulk.lookup(tag)
	if state == nil {
		return false
	}
	for _, w := range [2]*bulkWindow{&state.down, &state.up} {
		lastBulk, _ := w.snapshot()
		if !lastBulk.IsZero() && now.Sub(lastBulk) < bulkQuietWindow {
			return true
		}
	}
	return false
}

// Recent incoming payload is evidence of a real remote response, independently of rate.
func (g *URLTestGroup) hasRecentResponse(tag string, now time.Time) bool {
	state := g.bulk.lookup(tag)
	if state == nil {
		return false
	}
	_, lastPayload := state.down.snapshot()
	return !lastPayload.IsZero() && now.Sub(lastPayload) < recentResponseWindow
}
