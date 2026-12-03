// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import "time"

const (
	bulkSampleWindow = time.Second
	bulkQuietWindow  = 2 * time.Second
	bulkSampleBytes  = 32 << 10
)

type bulkWindow struct {
	start, lastBulk time.Time
	bytes           int
}

func (g *URLTestGroup) recordBulkTraffic(tag string, at time.Time, n int, upload bool) {
	if n <= 0 {
		return
	}
	g.bulkMu.Lock()
	defer g.bulkMu.Unlock()
	if g.bulk == nil {
		g.bulk = make(map[string]*[2]bulkWindow)
	}
	windows := g.bulk[tag]
	if windows == nil {
		windows = new([2]bulkWindow)
		g.bulk[tag] = windows
	}
	idx := 0
	if upload {
		idx = 1
	}
	w := &windows[idx]
	if w.start.IsZero() || at.Sub(w.start) >= bulkSampleWindow {
		w.start, w.bytes = at, 0
	}
	if n >= bulkSampleBytes-w.bytes {
		w.bytes, w.lastBulk = bulkSampleBytes, at
	} else {
		w.bytes += n
	}
}

func (g *URLTestGroup) hasBulkTraffic(tag string, now time.Time) bool {
	g.bulkMu.Lock()
	defer g.bulkMu.Unlock()
	if windows := g.bulk[tag]; windows != nil {
		for _, w := range windows {
			if !w.lastBulk.IsZero() && now.Sub(w.lastBulk) < bulkQuietWindow {
				return true
			}
		}
	}
	return false
}
