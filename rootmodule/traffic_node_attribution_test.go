// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"path/filepath"
	"testing"
	"time"
)

// D4：按节点统计把直连字节算进代理节点。
//
// 修复前 observe 传的是 stats.TotalTx/TotalRx（含直连），而 recordTagged 把整个
// delta 记到 previousTag（代理节点）名下。规则命中 direct 出站的流量因此被
// 记成代理节点的流量，节点排行虚高。
//
// stats 已经带 DirectTx / DirectRx，可据此把直连部分从节点归属里扣除。

func TestDirectBytesAreNotAttributedToProxyNode(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	// 第一轮：建立基线，tag = node-a。
	totalTx, totalRx := uint64(1000), uint64(2000)
	rec.observe(now, "node-a", &totalTx, &totalRx)

	// 第二轮：总量增加 300/500，其中直连占 100/200。
	totalTx, totalRx = uint64(1300), uint64(2500)
	rec.observeTagged(now.Add(5*time.Second), "node-a", &totalTx, &totalRx, 100, 200)

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	// 节点只应拿到代理部分 (200,300)，直连 (100,200) 不计入任何代理节点。
	if h.Nodes["node-a"] != (trafficBytes{200, 300}) {
		t.Fatalf("D4: 直连字节不得计入代理节点，node-a 应为 (200,300)，got %+v", h.Nodes["node-a"])
	}
}

// 总量（Lifetime / 按日）必须仍含直连——只有按节点归属要扣除。
func TestDirectBytesStillCountTowardTotals(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(1000), uint64(2000)
	rec.observe(now, "node-a", &totalTx, &totalRx)
	totalTx, totalRx = uint64(1300), uint64(2500)
	rec.observeTagged(now.Add(5*time.Second), "node-a", &totalTx, &totalRx, 100, 200)

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Lifetime != (trafficBytes{1300, 2500}) {
		t.Fatalf("D4: 总量必须仍含直连，Lifetime 应为 (1300,2500)，got %+v", h.Lifetime)
	}
	day := localDay(now)
	if h.Day[day] != (trafficBytes{1300, 2500}) {
		t.Fatalf("D4: 按日总量必须仍含直连，got %+v", h.Day[day])
	}
}

// 直连字节超过本轮 delta（采样错位）时，节点归属不得变成负数或下溢。
func TestDirectBytesLargerThanDeltaDoNotUnderflow(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(1000), uint64(2000)
	rec.observe(now, "node-a", &totalTx, &totalRx)
	// delta 只有 (10,10)，但直连报了 (500,500)：采样错位时不得下溢。
	totalTx, totalRx = uint64(1010), uint64(2010)
	rec.observeTagged(now.Add(5*time.Second), "node-a", &totalTx, &totalRx, 500, 500)

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Nodes["node-a"] != (trafficBytes{}) {
		t.Fatalf("D4: 直连超过 delta 时节点归属应归零而非下溢，got %+v", h.Nodes["node-a"])
	}
}

// 没有直连数据（老模块不带该字段）时行为不变。
func TestMissingDirectBytesKeepsPreviousAttribution(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(1000), uint64(2000)
	rec.observe(now, "node-a", &totalTx, &totalRx)
	totalTx, totalRx = uint64(1300), uint64(2500)
	rec.observeTagged(now.Add(5*time.Second), "node-a", &totalTx, &totalRx, 0, 0)

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Nodes["node-a"] != (trafficBytes{300, 500}) {
		t.Fatalf("D4: 无直连时归属不变，应为 (300,500)，got %+v", h.Nodes["node-a"])
	}
}
