package urltest

import (
	"testing"
	"time"
)

func TestPassiveFirstByteBoundary(t *testing.T) {
	var s passiveFirstByte
	start := time.Unix(100, 0)
	if s.due(start.Add(time.Minute)) {
		t.Fatal("idle dial is not a request")
	}
	s.wrote(start, 32)
	if s.due(start.Add(8*time.Second - time.Nanosecond)) {
		t.Fatal("early alarm")
	}
	if !s.due(start.Add(8 * time.Second)) {
		t.Fatal("missing 8s alarm")
	}
	if s.due(start.Add(9 * time.Second)) {
		t.Fatal("duplicate alarm")
	}
}

func TestPassiveFirstByteIgnoresProgressAndClose(t *testing.T) {
	start := time.Unix(100, 0)
	var streaming passiveFirstByte
	streaming.wrote(start, 32)
	for i := 1; i <= 10; i++ {
		now := start.Add(time.Duration(i) * time.Second)
		streaming.wrote(now, 512<<10)
		if streaming.due(now) {
			t.Fatal("active upload reported stalled")
		}
	}
	if !streaming.due(start.Add(18 * time.Second)) {
		t.Fatal("upload stopped making progress")
	}
	for _, finish := range []func(*passiveFirstByte){func(s *passiveFirstByte) { s.read(1) }, (*passiveFirstByte).close} {
		var s passiveFirstByte
		s.wrote(start, 32)
		finish(&s)
		if s.due(start.Add(8 * time.Second)) {
			t.Fatal("completed or closed connection reported stalled")
		}
	}
}

func TestPassiveFirstByteRecognizesBulkUploadSplitIntoSmallWrites(t *testing.T) {
	start := time.Unix(100, 0)
	var s passiveFirstByte
	s.wrote(start, 32)
	for second := 1; second <= 10; second++ {
		now := start.Add(time.Duration(second) * time.Second)
		for chunk := 0; chunk < 8; chunk++ {
			s.wrote(now, 8<<10)
		}
		if s.due(now) {
			t.Fatalf("ongoing split-write upload stalled at %v", now.Sub(start))
		}
	}
	if !s.due(start.Add(18 * time.Second)) {
		t.Fatal("the watchdog did not resume after upload activity ceased")
	}
}
