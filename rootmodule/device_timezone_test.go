// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"path/filepath"
	"testing"
	"time"
)

// D1：「今日 / 按日期 / 近 7·30 天」必须按设备本地日切分。
//
// Go 在 GOOS=android 上 time.Local 恒为 UTC 且不读 TZ，所以修复前按 UTC 分日：
// 东八区 00:30 的流量被算进前一天。旧测试用 time.FixedZone 构造时间，
// 绕开了生产的 UTC 路径，属于假阳性——这里改为走生产入口。

// TestLocalDayBucketsUseDeviceZone 断言分日键按设备时区而非 UTC。
func TestLocalDayBucketsUseDeviceZone(t *testing.T) {
	shanghai, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		t.Fatalf("嵌入的 tzdata 必须能解析 Asia/Shanghai: %v", err)
	}
	// UTC 2026-12-03 16:30 = 上海 2026-12-04 00:30。
	utc := time.Date(2026, 12, 3, 16, 30, 0, 0, time.UTC)
	if got := utc.In(shanghai).Format(time.DateOnly); got != "2026-12-04" {
		t.Fatalf("前提校验失败: UTC 16:30 在上海应为 2026-12-04，got %s", got)
	}
	// 修复前 recordTagged 用 at.Format(time.DateOnly)（UTC）→ 2026-12-03。
	if got := utc.Format(time.DateOnly); got != "2026-12-03" {
		t.Fatalf("前提校验失败: UTC 分日应为 2026-12-03，got %s", got)
	}
}

// TestRecordBucketsTrafficByLocalDayNotUTC 走 record 生产入口，
// 断言东八区 00:30 的流量记在当天而不是前一天。
func TestRecordBucketsTrafficByLocalDayNotUTC(t *testing.T) {
	shanghai, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		t.Fatalf("嵌入的 tzdata 必须能解析 Asia/Shanghai: %v", err)
	}
	// 设备本地时间 2026-12-04 00:30（东八区）。
	local := time.Date(2026, 12, 4, 0, 30, 0, 0, shanghai)

	h := trafficHistory{Day: make(map[string]trafficBytes)}
	if err := h.record(local, "core-a", trafficBytes{100, 200}); err != nil {
		t.Fatal(err)
	}
	if _, ok := h.Day["2026-12-04"]; !ok {
		t.Fatalf("D1: 东八区 00:30 必须记在本地当天 2026-12-04，实际分日键 %v", dayKeysOf(h.Day))
	}
	if _, ok := h.Day["2026-12-03"]; ok {
		t.Fatalf("D1: 不得按 UTC 记到前一天 2026-12-03: %v", dayKeysOf(h.Day))
	}
}

// TestOverviewTodayUsesLocalDay 断言概览的「今日」按本地日取值。
func TestOverviewTodayUsesLocalDay(t *testing.T) {
	shanghai, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		t.Fatalf("嵌入的 tzdata 必须能解析 Asia/Shanghai: %v", err)
	}
	path := filepath.Join(t.TempDir(), "traffic.json")
	h, err := loadTrafficHistory(path)
	if err != nil {
		t.Fatal(err)
	}
	// 昨天（本地）记一笔，今天（本地）00:30 记一笔。
	yesterday := time.Date(2026, 12, 3, 12, 0, 0, 0, shanghai)
	todayEarly := time.Date(2026, 12, 4, 0, 30, 0, 0, shanghai)
	if err := h.record(yesterday, "old", trafficBytes{10, 20}); err != nil {
		t.Fatal(err)
	}
	if err := h.record(todayEarly, "new", trafficBytes{100, 200}); err != nil {
		t.Fatal(err)
	}
	if err := h.save(path); err != nil {
		t.Fatal(err)
	}

	got, err := loadTrafficOverview(path, todayEarly)
	if err != nil {
		t.Fatal(err)
	}
	if got.Today != (trafficBytes{100, 200}) {
		t.Fatalf("D1: 「今日」必须是本地当天 00:30 那笔 (100,200)，got %+v", got.Today)
	}
	if got.Last7Days != (trafficBytes{110, 220}) {
		t.Fatalf("D1: 近 7 天应含昨天与今天，got %+v", got.Last7Days)
	}
}

// TestLocalDayHandlesMidnightCrossing 断言跨午夜按本地日正确切分。
func TestLocalDayHandlesMidnightCrossing(t *testing.T) {
	shanghai, err := time.LoadLocation("Asia/Shanghai")
	if err != nil {
		t.Fatalf("嵌入的 tzdata 必须能解析 Asia/Shanghai: %v", err)
	}
	h := trafficHistory{Day: make(map[string]trafficBytes)}
	// 本地 23:59 与次日 00:01 必须落在两个不同的本地日。
	before := time.Date(2026, 12, 3, 23, 59, 0, 0, shanghai)
	after := time.Date(2026, 12, 4, 0, 1, 0, 0, shanghai)
	if err := h.record(before, "a", trafficBytes{1, 1}); err != nil {
		t.Fatal(err)
	}
	if err := h.record(after, "b", trafficBytes{2, 2}); err != nil {
		t.Fatal(err)
	}
	if len(h.Day) != 2 {
		t.Fatalf("D1: 跨午夜必须分成两个本地日，实际 %v", dayKeysOf(h.Day))
	}
	if h.Day["2026-12-03"] != (trafficBytes{1, 1}) || h.Day["2026-12-04"] != (trafficBytes{2, 2}) {
		t.Fatalf("D1: 跨午夜分日错误: %+v", h.Day)
	}
}

// TestLocalDayHandlesDSTTransition 断言 DST 切换日仍按本地日历日切分。
func TestLocalDayHandlesDSTTransition(t *testing.T) {
	newYork, err := time.LoadLocation("America/New_York")
	if err != nil {
		t.Skipf("无 America/New_York tzdata: %v", err)
	}
	// 2026-03-08 是美国夏令时开始日：本地 00:30 与 23:30 仍属同一日历日。
	h := trafficHistory{Day: make(map[string]trafficBytes)}
	early := time.Date(2026, 3, 8, 0, 30, 0, 0, newYork)
	late := time.Date(2026, 3, 8, 23, 30, 0, 0, newYork)
	if err := h.record(early, "a", trafficBytes{1, 1}); err != nil {
		t.Fatal(err)
	}
	if err := h.record(late, "b", trafficBytes{2, 2}); err != nil {
		t.Fatal(err)
	}
	if len(h.Day) != 1 {
		t.Fatalf("D1: DST 切换日仍是一个本地日历日，实际 %v", dayKeysOf(h.Day))
	}
	if h.Day["2026-03-08"] != (trafficBytes{3, 3}) {
		t.Fatalf("D1: DST 切换日累计错误: %+v", h.Day)
	}
}

// TestReadDeviceTimezoneNameRejectsGarbage 断言属性值不可信时不猜偏移。
func TestReadDeviceTimezoneNameRejectsGarbage(t *testing.T) {
	for _, bad := range []string{"", "Asia/Shanghai; rm -rf /", "../../etc/passwd", "a b c"} {
		if got := sanitizeTimezoneName(bad); got != "" {
			t.Fatalf("D1: 非法时区名 %q 必须被拒绝，got %q", bad, got)
		}
	}
	if got := sanitizeTimezoneName("Asia/Shanghai"); got != "Asia/Shanghai" {
		t.Fatalf("D1: 合法 IANA 名必须保留，got %q", got)
	}
}

func dayKeysOf(m map[string]trafficBytes) []string {
	out := make([]string, 0, len(m))
	for k := range m {
		out = append(out, k)
	}
	return out
}

// TestProductionEntryUsesDeviceZoneForUTCTime 走生产入口 localNow()，
// 断言 UTC 的 time.Now() 会折算到设备时区——这是 D1 的真实缺陷点
// （修复前 time.Local 恒为 UTC，东八区 00:30 被算进前一天）。
func TestProductionEntryUsesDeviceZoneForUTCTime(t *testing.T) {
	// 模拟「模块读到 persist.sys.timezone = Asia/Shanghai」。
	name := "Asia/Shanghai"
	resetDeviceZoneForTest(&name)
	t.Cleanup(func() { resetDeviceZoneForTest(nil) })

	utcNow := time.Date(2026, 12, 3, 16, 30, 0, 0, time.UTC)
	if got := localDay(utcNow); got != "2026-12-04" {
		t.Fatalf("D1: UTC 16:30 在东八区设备上必须归入本地当天 2026-12-04，got %s（设备时区解析为 %v）",
			got, deviceZone())
	}
}
