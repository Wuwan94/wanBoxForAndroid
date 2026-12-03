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

func loadTrafficHistory(path string) (trafficHistory, error) {
	h := trafficHistory{Day: make(map[string]trafficBytes), Nodes: make(map[string]trafficBytes), Apps: make(map[string]trafficBytes)}
	if err := readJSON(path, &h, 16<<10); err != nil && !os.IsNotExist(err) {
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

func (h *trafficHistory) record(at time.Time, session string, counters trafficBytes) error {
	return h.recordTagged(at, session, "", counters)
}

func (h *trafficHistory) recordTagged(at time.Time, session, tag string, counters trafficBytes) error {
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
	day := at.Format(time.DateOnly)
	current := h.Day[day]
	var nodeCurrent trafficBytes
	if previousTag != "" {
		nodeCurrent = h.Nodes[previousTag]
	}
	for _, total := range []trafficBytes{h.Lifetime, current, nodeCurrent} {
		if delta.Tx > math.MaxUint64-total.Tx || delta.Rx > math.MaxUint64-total.Rx {
			return errors.New("traffic_total_overflow")
		}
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
	if previousTag != "" && delta != (trafficBytes{}) {
		h.Nodes[previousTag] = trafficBytes{nodeCurrent.Tx + delta.Tx, nodeCurrent.Rx + delta.Rx}
	}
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
	mu            sync.Mutex
	path, session string
	history       trafficHistory
	lastWrite     time.Time
	seen          map[string]trafficBytes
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
	return &trafficHistoryRecorder{path: path, session: session, history: history, seen: make(map[string]trafficBytes), ready: err == nil}
}

func (r *trafficHistoryRecorder) observe(at time.Time, tag string, tx, rx *uint64) {
	r.mu.Lock()
	defer r.mu.Unlock()
	if !r.ready || tx == nil || rx == nil {
		return
	}
	sample := trafficBytes{*tx, *rx}
	if !r.dirty && r.history.Session == r.session && r.history.Last == sample && (r.lastWrite.IsZero() || r.lastWrite.Format(time.DateOnly) == at.Format(time.DateOnly)) {
		return
	}
	if r.history.recordTagged(at, r.session, tag, sample) != nil {
		return
	}
	r.dirty = true
	if r.lastWrite.IsZero() || at.Sub(r.lastWrite) >= 30*time.Second || r.lastWrite.Format(time.DateOnly) != at.Format(time.DateOnly) {
		if r.history.save(r.path) == nil {
			r.dirty = false
			r.lastWrite = at
		}
	}
}

// The first sighting of a connection is only a baseline. Later sightings add
// the delta since the previous poll; regressive counters replace the baseline
// without counting another (impossible) delta.
func (r *trafficHistoryRecorder) observeConnections(at time.Time, samples []connectionSample) {
	if at.IsZero() || len(samples) == 0 {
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
	if r.history.Apps == nil {
		r.history.Apps = make(map[string]trafficBytes)
	}
	changed := false
	for _, sample := range samples {
		app := strings.TrimSpace(sample.app)
		id := strings.TrimSpace(sample.id)
		if app == "" || id == "" || len(app) > 512 || len(id) > 512 {
			continue
		}
		current := trafficBytes{sample.tx, sample.rx}
		previous, ok := r.seen[id]
		if !ok {
			if len(r.seen) >= 512 {
				continue
			}
			r.seen[id] = current
			continue
		}
		if current.Tx < previous.Tx || current.Rx < previous.Rx {
			r.seen[id] = current
			continue
		}
		delta := trafficBytes{current.Tx - previous.Tx, current.Rx - previous.Rx}
		if delta == (trafficBytes{}) {
			continue
		}
		total := r.history.Apps[app]
		if delta.Tx > math.MaxUint64-total.Tx || delta.Rx > math.MaxUint64-total.Rx {
			continue
		}
		r.history.Apps[app] = trafficBytes{total.Tx + delta.Tx, total.Rx + delta.Rx}
		r.seen[id] = current
		changed = true
	}
	if !changed {
		return
	}
	r.dirty = true
	if r.lastWrite.IsZero() || at.Sub(r.lastWrite) >= 30*time.Second || r.lastWrite.Format(time.DateOnly) != at.Format(time.DateOnly) {
		if r.history.save(r.path) == nil {
			r.dirty = false
			r.lastWrite = at
		}
	}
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
	overview.Nodes = trafficBreakdowns(h.Nodes)
	overview.Apps = trafficBreakdowns(h.Apps)
	return overview, nil
}
