// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import "time"

// rootCPUSampler reports usage relative to one logical CPU (100% per core).
// The initial sample and discontinuities have no measured rate.
type rootCPUSampler struct {
	at   time.Time
	used time.Duration
}

func (s *rootCPUSampler) sample(at time.Time, used time.Duration) *float64 {
	priorAt, priorUsed := s.at, s.used
	s.at, s.used = at, used
	if priorAt.IsZero() || !at.After(priorAt) || used < priorUsed {
		return nil
	}
	pct := 100 * float64(used-priorUsed) / float64(at.Sub(priorAt))
	return &pct
}
