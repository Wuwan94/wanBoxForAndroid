// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import "time"

const (
	passiveFirstByteTimeout = 8 * time.Second
	passiveBulkWriteBytes   = 32 << 10
)

// passiveFirstByte tracks application writes, not a successful local dial.
// Small writes do not postpone the watchdog indefinitely; bulk writes give
// a streaming upload time to make progress before a response is expected.
type passiveFirstByte struct {
	deadline time.Time
	done     bool
}

func (s *passiveFirstByte) wrote(now time.Time, n int) {
	if !s.done && n > 0 && (s.deadline.IsZero() || n >= passiveBulkWriteBytes) {
		s.deadline = now.Add(passiveFirstByteTimeout)
	}
}

func (s *passiveFirstByte) read(n int) {
	if n > 0 {
		s.close()
	}
}

func (s *passiveFirstByte) close() { s.done = true }

func (s *passiveFirstByte) due(now time.Time) bool {
	if s.done || s.deadline.IsZero() || now.Before(s.deadline) {
		return false
	}
	s.done = true
	return true
}
