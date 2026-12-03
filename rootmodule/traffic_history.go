// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"errors"
	"math"
	"os"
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
}

func loadTrafficHistory(path string) (trafficHistory, error) {
	h := trafficHistory{Day: make(map[string]trafficBytes)}
	if err := readJSON(path, &h, 16<<10); err != nil && !os.IsNotExist(err) {
		return trafficHistory{}, err
	}
	if h.Day == nil {
		h.Day = make(map[string]trafficBytes)
	}
	return h, nil
}

func (h *trafficHistory) record(at time.Time, session string, counters trafficBytes) error {
	if session == "" || len(session) > 160 || at.IsZero() {
		return errors.New("traffic_sample_invalid")
	}
	delta := counters
	if session == h.Session {
		if counters.Tx < h.Last.Tx || counters.Rx < h.Last.Rx {
			return errors.New("traffic_counters_regressed")
		}
		delta = trafficBytes{counters.Tx - h.Last.Tx, counters.Rx - h.Last.Rx}
	}
	day := at.Format(time.DateOnly)
	current := h.Day[day]
	for _, total := range []trafficBytes{h.Lifetime, current} {
		if delta.Tx > math.MaxUint64-total.Tx || delta.Rx > math.MaxUint64-total.Rx {
			return errors.New("traffic_total_overflow")
		}
	}
	if h.Day == nil {
		h.Day = make(map[string]trafficBytes)
	}
	h.Session, h.Last = session, counters
	h.Lifetime = trafficBytes{h.Lifetime.Tx + delta.Tx, h.Lifetime.Rx + delta.Rx}
	h.Day[day] = trafficBytes{current.Tx + delta.Tx, current.Rx + delta.Rx}
	cutoff := at.AddDate(0, 0, -29).Format(time.DateOnly)
	for key := range h.Day {
		if key < cutoff {
			delete(h.Day, key)
		}
	}
	return nil
}

func (h trafficHistory) save(path string) error { return jsonWrite(path, h) }

// One recorder belongs to one child core's stats-reader goroutine. It does not
// block dashboard requests or create another root listener or sampler.
type trafficHistoryRecorder struct {
	path, session string
	history       trafficHistory
	lastWrite     time.Time
	dirty, ready  bool
}

func newTrafficHistoryRecorder(path, session string) *trafficHistoryRecorder {
	history, err := loadTrafficHistory(path)
	return &trafficHistoryRecorder{path: path, session: session, history: history, ready: err == nil}
}

func (r *trafficHistoryRecorder) observe(at time.Time, tx, rx *uint64) {
	if !r.ready || tx == nil || rx == nil {
		return
	}
	sample := trafficBytes{*tx, *rx}
	if !r.dirty && r.history.Session == r.session && r.history.Last == sample && (r.lastWrite.IsZero() || r.lastWrite.Format(time.DateOnly) == at.Format(time.DateOnly)) {
		return
	}
	if r.history.record(at, r.session, sample) != nil {
		return
	}
	r.dirty = true
	if r.lastWrite.IsZero() || at.Sub(r.lastWrite) >= 30*time.Second || r.lastWrite.Format(time.DateOnly) != at.Format(time.DateOnly) {
		r.flush()
		if !r.dirty {
			r.lastWrite = at
		}
	}
}

func (r *trafficHistoryRecorder) flush() {
	if r.dirty && r.history.save(r.path) == nil {
		r.dirty = false
	}
}

type trafficDay struct {
	Date  string       `json:"date"`
	Bytes trafficBytes `json:"bytes"`
}

type trafficOverview struct {
	Session    trafficBytes `json:"session"`
	Today      trafficBytes `json:"today"`
	Last7Days  trafficBytes `json:"last7Days"`
	Last30Days trafficBytes `json:"last30Days"`
	Lifetime   trafficBytes `json:"lifetime"`
	Dates      []trafficDay `json:"dates"`
}

func loadTrafficOverview(path string, at time.Time) (trafficOverview, error) {
	h, err := loadTrafficHistory(path)
	if err != nil {
		return trafficOverview{}, err
	}
	overview := trafficOverview{Session: h.Last, Today: h.Day[at.Format(time.DateOnly)], Lifetime: h.Lifetime, Dates: make([]trafficDay, 0, len(h.Day))}
	for offset := 0; offset < 30; offset++ {
		date := at.AddDate(0, 0, -offset).Format(time.DateOnly)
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
	return overview, nil
}
