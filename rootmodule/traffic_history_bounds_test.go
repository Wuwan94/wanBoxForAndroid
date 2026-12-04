// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"fmt"
	"os"
	"path/filepath"
	"testing"
	"time"
)

// D3：按应用统计在见过 512 个连接后失效。
// 修复前 seen 只增不减且有 512 上限：连接关闭后条目永留，seen 填满后
// 新连接直接 continue，于是 600 个短连接只计到第 512 个，之后新 App 恒为 0。
// 另外首见只记基线不计数，连接在被首次轮询到之前已产生的字节全部丢失。
func TestTrafficHistoryCountsEveryShortConnectionBeyondSeenCap(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	const connections = 600
	const perConn = uint64(100)

	// 第一轮：600 个连接各自已累计 perConn 字节（首见即应计入）。
	first := make([]connectionSample, 0, connections)
	for i := 0; i < connections; i++ {
		first = append(first, connectionSample{
			id: fmt.Sprintf("c%d", i), app: "com.example.chat", tx: perConn, rx: 0,
		})
	}
	rec.observeConnections(now, first)

	// 第二轮：全部连接已关闭（不再出现在采样里），应结算最后增量并从 seen 移除。
	rec.observeConnections(now.Add(10*time.Second), nil)

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	want := trafficBytes{connections * perConn, 0}
	if h.Apps["com.example.chat"] != want {
		t.Fatalf("D3: 600 个短连接应精确计 %d 字节（每连接首见即计入），got %+v",
			want.Tx, h.Apps["com.example.chat"])
	}
}

// D3：seen 填满后新 App 仍须正确计入（修复前恒为 0）。
func TestTrafficHistoryCountsNewAppAfterSeenCapReached(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	// 先塞满并关闭 512 个连接。
	first := make([]connectionSample, 0, 512)
	for i := 0; i < 512; i++ {
		first = append(first, connectionSample{
			id: fmt.Sprintf("old%d", i), app: "com.example.old", tx: 10, rx: 0,
		})
	}
	rec.observeConnections(now, first)
	rec.observeConnections(now.Add(10*time.Second), nil)

	// 之后出现的新 App 必须被计入。
	rec.observeConnections(now.Add(20*time.Second), []connectionSample{
		{id: "new1", app: "com.example.new", tx: 777, rx: 0},
	})

	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Apps["com.example.new"] != (trafficBytes{777, 0}) {
		t.Fatalf("D3: seen 填满后新 App 仍须计入，got %+v", h.Apps["com.example.new"])
	}
}

// D2：落盘无上限、读取限 16 KiB 导致永久停记。
// 修复前 300 个应用 → 约 18 KB → 下次 loadTrafficHistory 读 16 KiB 上限报
// input_too_large → recorder.ready=false → 概览固定 503 且永远不再记录。
func TestTrafficHistoryFileStaysBoundedWithManyApps(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")

	const apps = 300
	for round := 0; round < 2; round++ {
		samples := make([]connectionSample, 0, apps)
		for i := 0; i < apps; i++ {
			samples = append(samples, connectionSample{
				id:  fmt.Sprintf("r%d-c%d", round, i),
				app: fmt.Sprintf("com.example.app%03d", i),
				tx:  1000, rx: 2000,
			})
		}
		rec.observeConnections(now.Add(time.Duration(round)*10*time.Second), samples)
	}
	rec.flush()

	// 写入侧必须有界：300 个应用不该把文件撑到读不回来。
	info, err := statFileSize(path)
	if err != nil {
		t.Fatal(err)
	}
	if info > trafficHistoryReadLimit {
		t.Fatalf("D2: 落盘必须有界（≤ %d 字节），实际 %d 字节", trafficHistoryReadLimit, info)
	}

	// 下一代 recorder 必须能读回并继续记录，不能永久停记。
	next := newTrafficHistoryRecorder(path, "core-b")
	if !next.ready {
		t.Fatalf("D2: 下一代 recorder 必须能读回有界文件并继续记录")
	}
	next.observeConnections(now.Add(time.Minute), []connectionSample{
		{id: "after", app: "com.example.app001", tx: 5, rx: 5},
	})
	next.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatalf("D2: 有界文件必须可读: %v", err)
	}
	if h.Apps["com.example.app001"] == (trafficBytes{}) {
		t.Fatalf("D2: 下一代 recorder 必须继续记录")
	}
}

// D2：读取超限或解析失败时自愈——备份损坏文件后从空开始继续记录，不得永久 503。
func TestTrafficHistoryRecoversFromCorruptFile(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "traffic.json")
	if err := writeRaw(path, []byte("{not json at all")); err != nil {
		t.Fatal(err)
	}
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)

	rec := newTrafficHistoryRecorder(path, "core-a")
	if !rec.ready {
		t.Fatalf("D2: 损坏文件必须自愈为可用 recorder，而不是永久停记")
	}
	rec.observeConnections(now, []connectionSample{
		{id: "c1", app: "com.example.chat", tx: 42, rx: 0},
	})
	rec.flush()

	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatalf("D2: 自愈后文件必须可读: %v", err)
	}
	if h.Apps["com.example.chat"] != (trafficBytes{42, 0}) {
		t.Fatalf("D2: 自愈后必须继续记录，got %+v", h.Apps)
	}
}

// D2：读取超限同样要自愈，而不是永久 503。
func TestTrafficHistoryRecoversFromOversizedFile(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "traffic.json")
	blob := make([]byte, trafficHistoryReadLimit+4096)
	for i := range blob {
		blob[i] = 'a'
	}
	if err := writeRaw(path, blob); err != nil {
		t.Fatal(err)
	}
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)

	rec := newTrafficHistoryRecorder(path, "core-a")
	if !rec.ready {
		t.Fatalf("D2: 超限文件必须自愈为可用 recorder，而不是永久停记")
	}
	rec.observeConnections(now, []connectionSample{
		{id: "c1", app: "com.example.chat", tx: 7, rx: 0},
	})
	rec.flush()
	if _, err := loadTrafficHistory(path); err != nil {
		t.Fatalf("D2: 自愈后文件必须可读: %v", err)
	}
}

// statFileSize 返回文件字节数；文件不存在时返回错误。
func statFileSize(path string) (int64, error) {
	info, err := os.Stat(path)
	if err != nil {
		return 0, err
	}
	return info.Size(), nil
}

// writeRaw 直接写原始字节，用于构造损坏 / 超限文件。
func writeRaw(path string, data []byte) error {
	return os.WriteFile(path, data, 0600)
}
