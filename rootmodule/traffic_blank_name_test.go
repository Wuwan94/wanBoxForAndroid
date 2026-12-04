// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"path/filepath"
	"testing"
	"time"
)

// D5：节点名为纯空白时不得让整个概览解析失败。
//
// 修复前 recordTagged 只校验 len(tag) > 512，纯空白 tag（"   "）能落进
// h.Nodes；虽然 trafficBreakdowns 会跳过空串，但纯空白名不是空串，
// 会带着空白进概览，界面上是一行看不见的条目，且 JSON 里留下无意义键。

func TestBlankNodeNameDoesNotBreakOverview(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(100), uint64(200)
	rec.observe(now, "   ", &totalTx, &totalRx)
	totalTx, totalRx = uint64(300), uint64(400)
	rec.observe(now.Add(5*time.Second), "   ", &totalTx, &totalRx)
	rec.flush()

	// 概览必须能正常返回。
	got, err := loadTrafficOverview(path, now)
	if err != nil {
		t.Fatalf("D5: 空白节点名不得让概览解析失败: %v", err)
	}
	// 空白名不得出现在节点明细里。
	for _, node := range got.Nodes {
		if node.Name == "" || node.Name == "   " {
			t.Fatalf("D5: 空白节点名不得进概览明细: %+v", got.Nodes)
		}
	}
	// 总量仍须如实记录（不因节点名无效而丢流量）。
	if got.Lifetime != (trafficBytes{300, 400}) {
		t.Fatalf("D5: 空白节点名下总量仍须记录，got %+v", got.Lifetime)
	}
}

func TestBlankNodeNameIsNotStoredAsKey(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(100), uint64(200)
	rec.observe(now, "\t\n ", &totalTx, &totalRx)
	totalTx, totalRx = uint64(300), uint64(400)
	rec.observe(now.Add(5*time.Second), "\t\n ", &totalTx, &totalRx)
	rec.flush()

	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	for name := range h.Nodes {
		if name == "" || name == "\t\n " {
			t.Fatalf("D5: 纯空白节点名不得落盘成键: %q", name)
		}
	}
}

// 正常节点名不受影响。
func TestNormalNodeNameStillAttributed(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	totalTx, totalRx := uint64(100), uint64(200)
	rec.observe(now, "node-a", &totalTx, &totalRx)
	totalTx, totalRx = uint64(300), uint64(400)
	rec.observe(now.Add(5*time.Second), "node-a", &totalTx, &totalRx)
	rec.flush()

	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Nodes["node-a"] != (trafficBytes{200, 200}) {
		t.Fatalf("D5: 正常节点名归属不受影响，got %+v", h.Nodes["node-a"])
	}
}
