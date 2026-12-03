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
	recorder.observe(now, &tx, nil)
	h, err := loadTrafficHistory(path)
	if err != nil || h.Session != "" {
		t.Fatalf("old/missing counters must stay unknown: %+v %v", h, err)
	}
	recorder.observe(now, &tx, &rx)
	tx, rx = 19, 22
	recorder.observe(now.Add(time.Second), &tx, &rx)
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
	recorder.observe(now, &tx, &rx)
	tx, rx = 201, 302
	recorder.observe(now.Add(time.Second), &tx, &rx)
	recorder.observe(now.Add(31*time.Second), &tx, &rx)
	h, err := loadTrafficHistory(path)
	if err != nil || h.Lifetime != (trafficBytes{201, 302}) {
		t.Fatalf("idle loss would exceed the checkpoint interval: %+v %v", h, err)
	}
}
