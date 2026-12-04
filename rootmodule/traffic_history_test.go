// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"path/filepath"
	"testing"
	"time"
)

func TestTrafficHistoryPersistsDeltasWithoutDoubleCountingAcrossRestarts(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	day := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	for _, sample := range []struct {
		when    time.Time
		session string
		bytes   trafficBytes
	}{
		{day, "core-a", trafficBytes{100, 40}},
		{day, "core-a", trafficBytes{100, 40}},
		{day, "core-a", trafficBytes{150, 70}},
		{day.AddDate(0, 0, 1), "core-a", trafficBytes{200, 80}},
		{day.AddDate(0, 0, 1), "core-b", trafficBytes{7, 8}},
		{day.AddDate(0, 0, 1), "core-b", trafficBytes{9, 10}},
	} {
		h, err := loadTrafficHistory(path)
		if err != nil {
			t.Fatal(err)
		}
		if err := h.record(sample.when, sample.session, sample.bytes); err != nil {
			t.Fatal(err)
		}
		if err := h.save(path); err != nil {
			t.Fatal(err)
		}
	}
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Lifetime != (trafficBytes{209, 90}) || h.Day["2026-12-03"] != (trafficBytes{150, 70}) || h.Day["2026-12-04"] != (trafficBytes{59, 20}) {
		t.Fatalf("wrong totals after reopening history: %+v", h)
	}
	if h.Last != (trafficBytes{9, 10}) {
		t.Fatalf("wrong current core session: %+v", h.Last)
	}
}

func TestTrafficHistoryRecorderIgnoresMissingCountersAndFlushesNewestSample(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	recorder := newTrafficHistoryRecorder(path, "boot-core")
	tx, rx := uint64(11), uint64(12)
	recorder.observe(now, "", &tx, nil)
	h, err := loadTrafficHistory(path)
	if err != nil || h.Session != "" {
		t.Fatalf("old/missing counters must stay unknown: %+v %v", h, err)
	}
	recorder.observe(now, "", &tx, &rx)
	tx, rx = 19, 22
	recorder.observe(now.Add(time.Second), "", &tx, &rx)
	h, err = loadTrafficHistory(path)
	if err != nil || h.Lifetime != (trafficBytes{11, 12}) {
		t.Fatalf("subinterval should not write again: %+v %v", h, err)
	}
	recorder.flush()
	h, err = loadTrafficHistory(path)
	if err != nil || h.Lifetime != (trafficBytes{19, 22}) {
		t.Fatalf("last valid sample lost on shutdown: %+v %v", h, err)
	}
}

func TestTrafficHistoryRecorderWritesPendingSampleAfterTrafficGoesIdle(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	recorder := newTrafficHistoryRecorder(path, "core")
	tx, rx := uint64(11), uint64(12)
	recorder.observe(now, "", &tx, &rx)
	tx, rx = 201, 302
	recorder.observe(now.Add(time.Second), "", &tx, &rx)
	recorder.observe(now.Add(31*time.Second), "", &tx, &rx)
	h, err := loadTrafficHistory(path)
	if err != nil || h.Lifetime != (trafficBytes{201, 302}) {
		t.Fatalf("idle loss would exceed the checkpoint interval: %+v %v", h, err)
	}
}

func TestSavedTrafficOverviewUsesCalendarDayWindowsAcrossCoreRestarts(t *testing.T) {
	// D1：不再用 time.FixedZone 构造时间——那会绕开生产的 UTC 路径，
	// 让「按 UTC 分日」的缺陷在测试里看不见（假阳性）。
	// 时区正确性由 device_timezone_test.go 覆盖，这里只验窗口口径。
	zone := time.UTC
	today := time.Date(2026, 12, 4, 0, 5, 0, 0, zone)
	path := filepath.Join(t.TempDir(), "traffic.json")
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []struct {
		offset  int
		session string
		bytes   trafficBytes
	}{
		{-30, "old", trafficBytes{100, 10}}, {-29, "month", trafficBytes{50, 5}},
		{-7, "outside-week", trafficBytes{20, 2}}, {-6, "week", trafficBytes{10, 1}},
		{-1, "previous-day", trafficBytes{5, 3}}, {0, "current", trafficBytes{7, 9}},
	} {
		if err := h.record(today.AddDate(0, 0, s.offset), s.session, s.bytes); err != nil {
			t.Fatal(err)
		}
	}
	if err := h.save(path); err != nil {
		t.Fatal(err)
	}
	got, err := loadTrafficOverview(path, today)
	if err != nil {
		t.Fatal(err)
	}
	if got.Session != (trafficBytes{7, 9}) || got.Today != (trafficBytes{7, 9}) || got.Last7Days != (trafficBytes{22, 13}) || got.Last30Days != (trafficBytes{92, 20}) || got.Lifetime != (trafficBytes{192, 30}) {
		t.Fatalf("unexpected overview: %+v", got)
	}
	if len(got.Dates) != 5 || got.Dates[0].Date != "2026-12-04" || got.Dates[4].Date != "2026-11-05" {
		t.Fatalf("unexpected dates: %+v", got.Dates)
	}
}

func TestTrafficHistoryAttributesDeltasToPreviousNodeTag(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")
	tx, rx := uint64(100), uint64(40)
	rec.observe(now, "node-a", &tx, &rx)
	tx, rx = 150, 70
	rec.observe(now.Add(time.Second), "node-b", &tx, &rx)
	tx, rx = 200, 90
	rec.observe(now.Add(2*time.Second), "node-b", &tx, &rx)
	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	if h.Nodes["node-a"] != (trafficBytes{50, 30}) {
		t.Fatalf("delta before the switch must stay on node-a: %+v", h.Nodes)
	}
	if h.Nodes["node-b"] != (trafficBytes{50, 20}) {
		t.Fatalf("delta after the switch must land on node-b: %+v", h.Nodes)
	}
}

func TestTrafficHistoryRecorderAccumulatesPerAppConnectionDeltas(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")
	rec.observeConnections(now, []connectionSample{
		{id: "c1", app: "com.example.chat", tx: 100, rx: 200},
		{id: "c2", app: "com.example.chat", tx: 50, rx: 60},
		{id: "c3", app: "", tx: 999, rx: 999},
	})
	rec.observeConnections(now.Add(10*time.Second), []connectionSample{
		{id: "c1", app: "com.example.chat", tx: 130, rx: 260},
		{id: "c2", app: "com.example.chat", tx: 50, rx: 60},
	})
	rec.observeConnections(now.Add(20*time.Second), []connectionSample{
		{id: "c1", app: "com.example.chat", tx: 120, rx: 250},
	})
	rec.flush()
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	// D3 之后首见即计入：c1(100,200) + c2(50,60) = (150,260)，
	// 加上 c1 第二轮的增量 (30,60)；c2 无变化；c1 第三轮计数回退只替换基线。
	if h.Apps["com.example.chat"] != (trafficBytes{180, 320}) {
		t.Fatalf("per-app deltas must accumulate once and ignore regressive counters: %+v", h.Apps)
	}
	if _, ok := h.Apps[""]; ok {
		t.Fatalf("unattributed connections must not create an empty app entry: %+v", h.Apps)
	}
}

func TestTrafficOverviewIncludesNodeAndAppDetails(t *testing.T) {
	path := filepath.Join(t.TempDir(), "traffic.json")
	now := time.Date(2026, 12, 3, 1, 0, 0, 0, time.UTC)
	rec := newTrafficHistoryRecorder(path, "core-a")
	tx, rx := uint64(100), uint64(100)
	rec.observe(now, "node-a", &tx, &rx)
	tx, rx = 300, 200
	rec.observe(now.Add(time.Second), "node-b", &tx, &rx)
	rec.observeConnections(now, []connectionSample{{id: "c1", app: "com.example.chat", tx: 10, rx: 20}})
	rec.observeConnections(now.Add(time.Second), []connectionSample{{id: "c1", app: "com.example.chat", tx: 25, rx: 45}})
	rec.flush()
	got, err := loadTrafficOverview(path, now)
	if err != nil {
		t.Fatal(err)
	}
	if len(got.Nodes) != 1 || got.Nodes[0].Name != "node-a" || got.Nodes[0].Bytes != (trafficBytes{200, 100}) {
		t.Fatalf("overview must carry per-node details: %+v", got.Nodes)
	}
	// D3 之后首见即计入：(10,20) + 第二轮增量 (15,25) = (25,45)。
	if len(got.Apps) != 1 || got.Apps[0].Name != "com.example.chat" || got.Apps[0].Bytes != (trafficBytes{25, 45}) {
		t.Fatalf("overview must carry per-app details: %+v", got.Apps)
	}
}
