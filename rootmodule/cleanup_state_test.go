package module

import (
	"os"
	"sync"
	"testing"
)

func TestMarkCleanupFailureDistinguishesUnwritableJournal(t *testing.T) {
	r := newChannelTestRuntime(t)
	runtimeDir := r.path("runtime")
	if e := os.MkdirAll(runtimeDir, 0700); e != nil {
		t.Fatal(e)
	}
	// A directory at cleanup.json makes jsonWrite fail deterministically.
	if e := os.Mkdir(r.path("runtime", "cleanup.json"), 0700); e != nil {
		t.Fatal(e)
	}
	s := State{Phase: "connected"}
	var mu sync.Mutex
	persisted := false
	r.markCleanupFailure(&s, &mu, func() { persisted = true }, nil)
	if s.Phase != "failed" || s.Error != "cleanup_unrecoverable" || !persisted {
		t.Fatalf("unexpected state: %+v persisted=%v", s, persisted)
	}
	if !eventCodes(r)["cleanup_journal_write_failed"] {
		t.Fatal("cleanup_journal_write_failed event missing")
	}
}
