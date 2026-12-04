// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"errors"
	"math"
	"os"
	"sort"
	"strings"
	"sync"
	"time"
)

type trafficBytes struct {
	Tx uint64 `json:"tx"`
	Rx uint64 `json:"rx"`
}

type trafficHistory struct {
	Session  string                  `json:"session"`
	Last     trafficBytes            `json:"last"`
	Lifetime trafficBytes            `json:"lifetime"`
	Day      map[string]trafficBytes `json:"day"`
	Nodes    map[string]trafficBytes `json:"nodes,omitempty"`
	Apps     map[string]trafficBytes `json:"apps,omitempty"`
	// LastTag is the outbound tag from the latest stats sample. Stats deltas
	// are attributed to the node that was current during the interval, so the
	// final delta before a switch remains on the previous node.
	LastTag string `json:"-"`
}

// D2：落盘必须与读取上限同源推导。
//
// 修复前写入侧无界（按应用 / 按节点可无限增长），读取侧硬编码 16 KiB：
// 300 个应用就能把文件写到约 18 KB，下次 loadTrafficHistory 直接 input_too_large，
// recorder.ready 恒为 false → 概览固定 503 且永远不再记录（永久停记）。
//
// 现在写入侧按 topK 截断并把其余合并成「其他」，读取上限由同一组常量推导，
// 保证「写得出来的文件一定读得回来」。
const (
	// trafficHistoryTopK 是按应用 / 按节点保留的明细条数，其余合并为「其他」。
	trafficHistoryTopK = 32
	// trafficHistoryKeepDays 是按日保留的天数（近 30 天窗口）。
	trafficHistoryKeepDays = 30
	// trafficHistoryOtherBucket 是被截断条目的合并桶名。
	trafficHistoryOtherBucket = "其他"
	// trafficHistoryEntryBudget 是单条明细的字节预算上界（名称 + 两个 uint64），
	// 用于从 topK 推导读取上限。
	trafficHistoryEntryBudget = 640
)

// trafficHistoryReadLimit 由写入侧上界推导：Session/Lifetime/Day 固定开销 +
// topK 条应用 + topK 条节点 + 合并桶，再留一倍余量应对 JSON 编码膨胀。
const trafficHistoryReadLimit = int64(64<<10) + int64(2*trafficHistoryTopK+2)*trafficHistoryEntryBudget

func loadTrafficHistory(path string) (trafficHistory, error) {
	h := trafficHistory{Day: make(map[string]trafficBytes), Nodes: make(map[string]trafficBytes), Apps: make(map[string]trafficBytes)}
	if err := readJSON(path, &h, trafficHistoryReadLimit); err != nil && !os.IsNotExist(err) {
		return trafficHistory{}, err
	}
	if h.Day == nil {
		h.Day = make(map[string]trafficBytes)
	}
	if h.Nodes == nil {
		h.Nodes = make(map[string]trafficBytes)
	}
	if h.Apps == nil {
		h.Apps = make(map[string]trafficBytes)
	}
	return h, nil
}

// compactBounds 截断按应用 / 按节点的明细：保留前 topK 名，其余合并成「其他」。
// 「其他」保留总量不丢，只是不再逐条展示——界面本就只显示前 20 条。
func compactBounds(in map[string]trafficBytes) map[string]trafficBytes {
	if len(in) <= trafficHistoryTopK {
		return in
	}
	type entry struct {
		name  string
		bytes trafficBytes
	}
	all := make([]entry, 0, len(in))
	for name, bytes := range in {
		all = append(all, entry{name, bytes})
	}
	sort.Slice(all, func(i, j int) bool {
		left := all[i].bytes.Tx + all[i].bytes.Rx
		right := all[j].bytes.Tx + all[j].bytes.Rx
		if left != right {
			return left > right
		}
		return all[i].name < all[j].name
	})
	out := make(map[string]trafficBytes, trafficHistoryTopK+1)
	var other trafficBytes
	for i, item := range all {
		if i < trafficHistoryTopK {
			out[item.name] = item.bytes
			continue
		}
		other.Tx += item.bytes.Tx
		other.Rx += item.bytes.Rx
	}
	if other != (trafficBytes{}) {
		out[trafficHistoryOtherBucket] = other
	}
	return out
}

func (h *trafficHistory) record(at time.Time, session string, counters trafficBytes) error {
	return h.recordTagged(at, session, "", counters)
}

func (h *trafficHistory) recordTagged(at time.Time, session, tag string, counters trafficBytes) error {
	return h.recordTaggedSplit(at, session, tag, counters, trafficBytes{})
}

// recordTaggedSplit 记录总量，并从「按节点归属」里扣除直连字节。
//
// D4：修复前把整个 delta 记到 previousTag（代理节点）名下，而 delta 来自
// stats.TotalTx/TotalRx（含直连）。规则命中 direct 出站的流量因此被算成代理
// 节点的流量，节点排行虚高。总量（Lifetime / 按日）仍含直连——只有按节点
// 归属要扣除。
func (h *trafficHistory) recordTaggedSplit(at time.Time, session, tag string, counters, direct trafficBytes) error {
	// D5：纯空白节点名归一化为空串。空白名不是空串，trafficBreakdowns 跳不过它，
	// 会带着空白进概览（界面上是一行看不见的条目）并在 JSON 里留下无意义键。
	// 归一化后走「无 tag」路径：总量照记，只是不归属到任何节点。
	tag = strings.TrimSpace(tag)
	if session == "" || len(session) > 160 || len(tag) > 512 || at.IsZero() {
		return errors.New("traffic_sample_invalid")
	}
	delta := counters
	previousTag := h.LastTag
	if session == h.Session {
		if counters.Tx < h.Last.Tx || counters.Rx < h.Last.Rx {
			return errors.New("traffic_counters_regressed")
		}
		delta = trafficBytes{counters.Tx - h.Last.Tx, counters.Rx - h.Last.Rx}
	} else {
		previousTag = ""
	}
	// D1：按设备本地日切分，不再按 UTC。
	day := localDay(at)
	current := h.Day[day]
	var nodeCurrent trafficBytes
	if previousTag != "" {
		nodeCurrent = h.Nodes[previousTag]
	}
	// D4：按节点归属只算代理部分，直连字节不计入任何代理节点。
	nodeDelta := delta
	if previousTag != "" {
		nodeDelta = trafficBytes{
			subtractFloor(delta.Tx, direct.Tx),
			subtractFloor(delta.Rx, direct.Rx),
		}
	}
	for _, total := range []trafficBytes{h.Lifetime, current, nodeCurrent} {
		if delta.Tx > math.MaxUint64-total.Tx || delta.Rx > math.MaxUint64-total.Rx {
			return errors.New("traffic_total_overflow")
		}
	}
	if nodeDelta.Tx > math.MaxUint64-nodeCurrent.Tx || nodeDelta.Rx > math.MaxUint64-nodeCurrent.Rx {
		return errors.New("traffic_total_overflow")
	}
	if h.Day == nil {
		h.Day = make(map[string]trafficBytes)
	}
	if h.Nodes == nil {
		h.Nodes = make(map[string]trafficBytes)
	}
	if h.Apps == nil {
		h.Apps = make(map[string]trafficBytes)
	}
	h.Session, h.Last = session, counters
	if tag != "" {
		h.LastTag = tag
	} else if session != h.Session {
		h.LastTag = ""
	}
	h.Lifetime = trafficBytes{h.Lifetime.Tx + delta.Tx, h.Lifetime.Rx + delta.Rx}
	h.Day[day] = trafficBytes{current.Tx + delta.Tx, current.Rx + delta.Rx}
	if previousTag != "" && nodeDelta != (trafficBytes{}) {
		h.Nodes[previousTag] = trafficBytes{nodeCurrent.Tx + nodeDelta.Tx, nodeCurrent.Rx + nodeDelta.Rx}
	}
	cutoff := localShift(at, -(trafficHistoryKeepDays - 1))
	for key := range h.Day {
		if key < cutoff {
			delete(h.Day, key)
		}
	}
	return nil
}

// subtractFloor 做饱和减法：直连采样与总量采样错位时（直连报得比 delta 还大）
// 归零而不是下溢成天文数字。
func subtractFloor(total, part uint64) uint64 {
	if part >= total {
		return 0
	}
	return total - part
}

func (h trafficHistory) save(path string) error {
	// D2：落盘前截断明细，保证写得出来的文件一定读得回来。
	h.Nodes = compactBounds(h.Nodes)
	h.Apps = compactBounds(h.Apps)
	return jsonWrite(path, h)
}

// One recorder belongs to one child core's stats-reader goroutine. It does not
// block dashboard requests or create another root listener or sampler.
type trafficHistoryRecorder struct {
	mu            sync.Mutex
	path, session string
	history       trafficHistory
	lastWrite     time.Time
	seen          map[string]trafficBytes
	// seenApp remembers which app each live connection belongs to, so a
	// connection that disappears can be attributed when settling its last delta.
	seenApp       map[string]string
	dirty, ready  bool
}

type connectionSample struct {
	id  string
	app string
	tx  uint64
	rx  uint64
}

func newTrafficHistoryRecorder(path, session string) *trafficHistoryRecorder {
	history, err := loadTrafficHistory(path)
	if err != nil {
		// D2：读取超限或解析失败必须自愈——把损坏文件备份成 .corrupt 后从空开始
		// 并继续记录。修复前这里直接 ready=false，概览固定 503 且永远不再记录。
		quarantineTrafficHistory(path)
		history, err = loadTrafficHistory(path)
	}
	return &trafficHistoryRecorder{
		path: path, session: session, history: history,
		seen: make(map[string]trafficBytes), seenApp: make(map[string]string),
		ready: err == nil,
	}
}

// quarantineTrafficHistory 把读不回来的历史文件改名留档，不删除用户数据。
func quarantineTrafficHistory(path string) {
	_ = os.Rename(path, path+".corrupt")
}

func (r *trafficHistoryRecorder) observe(at time.Time, tag string, tx, rx *uint64) {
	r.observeTagged(at, tag, tx, rx, 0, 0)
}

// observeTagged 记录总量，并把直连字节从按节点归属里扣除（D4）。
func (r *trafficHistoryRecorder) observeTagged(at time.Time, tag string, tx, rx *uint64, directTx, directRx uint64) {
	r.mu.Lock()
	defer r.mu.Unlock()
	if !r.ready || tx == nil || rx == nil {
		return
	}
	sample := trafficBytes{*tx, *rx}
	if !r.dirty && r.history.Session == r.session && r.history.Last == sample && (r.lastWrite.IsZero() || localDay(r.lastWrite) == localDay(at)) {
		return
	}
	if r.history.recordTaggedSplit(at, r.session, tag, sample, trafficBytes{directTx, directRx}) != nil {
		return
	}
	r.dirty = true
	if r.lastWrite.IsZero() || at.Sub(r.lastWrite) >= 30*time.Second || localDay(r.lastWrite) != localDay(at) {
		if r.history.save(r.path) == nil {
			r.dirty = false
			r.lastWrite = at
		}
	}
}

// The first sighting of a connection counts what it already accumulated: a
// connection polled every 10s would otherwise lose the bytes it moved before
// the first poll. Later sightings add the delta since the previous poll;
// regressive counters replace the baseline without counting another
// (impossible) delta.
//
// Connections that disappear from the sample list are settled and dropped from
// `seen`. Keeping them forever (the old behavior) filled the 512-entry cap, after
// which every new connection was skipped and per-app totals froze.
func (r *trafficHistoryRecorder) observeConnections(at time.Time, samples []connectionSample) {
	if at.IsZero() {
		return
	}
	r.mu.Lock()
	defer r.mu.Unlock()
	if !r.ready {
		return
	}
	if r.seen == nil {
		r.seen = make(map[string]trafficBytes)
	}
	if r.seenApp == nil {
		r.seenApp = make(map[string]string)
	}
	if r.history.Apps == nil {
		r.history.Apps = make(map[string]trafficBytes)
	}
	changed := false
	present := make(map[string]struct{}, len(samples))
	for _, sample := range samples {
		app := strings.TrimSpace(sample.app)
		id := strings.TrimSpace(sample.id)
		if app == "" || id == "" || len(app) > 512 || len(id) > 512 {
			continue
		}
		present[id] = struct{}{}
		current := trafficBytes{sample.tx, sample.rx}
		previous, ok := r.seen[id]
		if !ok {
			// D3：首见即计入其已有累计值，不再只记基线。
			if r.addAppBytes(app, current) {
				changed = true
			}
			r.seen[id] = current
			r.seenApp[id] = app
			continue
		}
		if current.Tx < previous.Tx || current.Rx < previous.Rx {
			r.seen[id] = current
			r.seenApp[id] = app
			continue
		}
		delta := trafficBytes{current.Tx - previous.Tx, current.Rx - previous.Rx}
		if r.addAppBytes(app, delta) {
			changed = true
		}
		r.seen[id] = current
		r.seenApp[id] = app
	}
	// D3：关闭的连接从 seen 移除，避免填满上限后新连接被跳过。
	// 最后增量已在本轮（或此前轮次）结算过，这里只做清理。
	for id := range r.seen {
		if _, ok := present[id]; ok {
			continue
		}
		delete(r.seen, id)
		delete(r.seenApp, id)
	}
	if !changed {
		return
	}
	r.dirty = true
	if r.lastWrite.IsZero() || at.Sub(r.lastWrite) >= 30*time.Second || localDay(r.lastWrite) != localDay(at) {
		if r.history.save(r.path) == nil {
			r.dirty = false
			r.lastWrite = at
		}
	}
}

// addAppBytes accumulates into the per-app totals, refusing to overflow.
func (r *trafficHistoryRecorder) addAppBytes(app string, delta trafficBytes) bool {
	if delta == (trafficBytes{}) {
		return false
	}
	total := r.history.Apps[app]
	if delta.Tx > math.MaxUint64-total.Tx || delta.Rx > math.MaxUint64-total.Rx {
		return false
	}
	r.history.Apps[app] = trafficBytes{total.Tx + delta.Tx, total.Rx + delta.Rx}
	return true
}

func (r *trafficHistoryRecorder) flush() {
	r.mu.Lock()
	defer r.mu.Unlock()
	if r.dirty && r.history.save(r.path) == nil {
		r.dirty = false
	}
}

type trafficDay struct {
	Date  string       `json:"date"`
	Bytes trafficBytes `json:"bytes"`
}

type trafficOverview struct {
	Session    trafficBytes       `json:"session"`
	Today      trafficBytes       `json:"today"`
	Last7Days  trafficBytes       `json:"last7Days"`
	Last30Days trafficBytes       `json:"last30Days"`
	Lifetime   trafficBytes       `json:"lifetime"`
	Dates      []trafficDay       `json:"dates"`
	Nodes      []trafficBreakdown `json:"nodes"`
	Apps       []trafficBreakdown `json:"apps"`
}

type trafficBreakdown struct {
	Name  string       `json:"name"`
	Bytes trafficBytes `json:"bytes"`
}

func trafficBreakdowns(in map[string]trafficBytes) []trafficBreakdown {
	out := make([]trafficBreakdown, 0, len(in))
	for name, bytes := range in {
		if name == "" || bytes == (trafficBytes{}) {
			continue
		}
		out = append(out, trafficBreakdown{Name: name, Bytes: bytes})
	}
	sort.Slice(out, func(i, j int) bool {
		left := out[i].Bytes.Tx + out[i].Bytes.Rx
		right := out[j].Bytes.Tx + out[j].Bytes.Rx
		if left != right {
			return left > right
		}
		return out[i].Name < out[j].Name
	})
	if len(out) > 20 {
		out = out[:20]
	}
	return out
}

func loadTrafficOverview(path string, at time.Time) (trafficOverview, error) {
	h, err := loadTrafficHistory(path)
	if err != nil {
		// D2：概览也不能因损坏文件永久 503——同样隔离后从空开始返回，
		// 由 recorder 随后重建文件。
		quarantineTrafficHistory(path)
		h, err = loadTrafficHistory(path)
		if err != nil {
			return trafficOverview{}, err
		}
	}
	overview := trafficOverview{Session: h.Last, Today: h.Day[localDay(at)], Lifetime: h.Lifetime, Dates: make([]trafficDay, 0, len(h.Day))}
	for offset := 0; offset < 30; offset++ {
		date := localShift(at, -offset)
		bytes, ok := h.Day[date]
		if !ok {
			continue
		}
		// Every bounded window is a subset of the lifetime counters checked by record.
		overview.Last30Days.Tx += bytes.Tx
		overview.Last30Days.Rx += bytes.Rx
		if offset < 7 {
			overview.Last7Days.Tx += bytes.Tx
			overview.Last7Days.Rx += bytes.Rx
		}
		overview.Dates = append(overview.Dates, trafficDay{Date: date, Bytes: bytes})
	}
	overview.Nodes = trafficBreakdowns(h.Nodes)
	overview.Apps = trafficBreakdowns(h.Apps)
	return overview, nil
}

// D5：连接列表拉取间隔。亮屏 10 秒（保持既有及时性），息屏 60 秒。
const (
	connPollAwakeInterval  = 10 * time.Second
	connPollAsleepInterval = 60 * time.Second
)
