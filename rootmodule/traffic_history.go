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
