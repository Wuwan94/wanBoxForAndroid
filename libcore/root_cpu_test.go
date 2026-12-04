// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"testing"
	"time"
)

func TestRootCPUSharesOneLogicalCore(t *testing.T) {
	var s rootCPUSampler
	now := time.Unix(1, 0)
	if got := s.sample(now, 5*time.Second); got != nil {
		t.Fatalf("first sample should be unknown, got %v", *got)
	}
	if got := s.sample(now.Add(time.Second), 5500*time.Millisecond); got == nil || *got != 50 {
		t.Fatalf("expected 50%% of one logical core, got %v", got)
	}
	if got := s.sample(now.Add(2*time.Second), 5500*time.Millisecond); got == nil || *got != 0 {
		t.Fatalf("expected measured zero, got %v", got)
	}
	if got := s.sample(now.Add(3*time.Second), time.Second); got != nil {
		t.Fatalf("regressed counter should be unknown, got %v", *got)
	}
	if got := s.sample(now.Add(4*time.Second), 2250*time.Millisecond); got == nil || *got != 125 {
		t.Fatalf("expected 125%% across cores after rebaselining, got %v", got)
	}
}
