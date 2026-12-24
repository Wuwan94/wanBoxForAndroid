package module

import (
	"context"
	"errors"
	"strings"
	"testing"
)

func TestSelectNodeHotSwitchStateWriteFailureRecordsEventAndPreservesStateFile(t *testing.T) {
	r, _ := fixture(t)
	fake := &fakeClash{selector: "proxy", now: "a", secret: "s3cret"}
	tags := map[string]ProfileTag{"1": {Tag: "a", Name: "node-a"}, "2": {Tag: "b", Name: "node-b"}}
	stageSelectNode(t, r, fake, tags, true)

	orig := hotSwitchStateWriteJSON
	hotSwitchStateWriteJSON = func(path string, v any) error {
		if strings.HasSuffix(path, "state.json") {
			return errors.New("simulated state.json disk write failure")
		}
		// Delegate to real writer so recordEvent -> events.json really persists.
		return orig(path, v)
	}
	t.Cleanup(func() { hotSwitchStateWriteJSON = orig })

	// Hot switch itself must still succeed (manager's selection is source of truth).
	if err := r.SelectNode(context.Background(), 2); err != nil {
		t.Fatalf("hot switch must not fail just because state.json publish failed: %v", err)
	}
	codes := eventCodes(r)
	if !codes["node_hot_switch_state_write_failed"] {
		t.Fatalf("missing node_hot_switch_state_write_failed event after failed state.json write: %v", codes)
	}
	if !codes["node_hot_switched"] {
		t.Fatalf("node_hot_switched event should still be recorded: %v", codes)
	}
	var st State
	if err := readJSON(r.path("state.json"), &st, 1<<20); err != nil {
		t.Fatalf("previous state.json must remain intact/readable: %v", err)
	}
	if st.ProfileID != 1 {
		t.Fatalf("failed publish must not partially overwrite state.json: ProfileID=%d want 1", st.ProfileID)
	}
}

func TestSelectNodeHotSwitchStateWriteSuccessOmitsFailureEvent(t *testing.T) {
	r, _ := fixture(t)
	fake := &fakeClash{selector: "proxy", now: "a", secret: "s3cret"}
	tags := map[string]ProfileTag{"1": {Tag: "a", Name: "node-a"}, "2": {Tag: "b", Name: "node-b"}}
	stageSelectNode(t, r, fake, tags, true)

	if err := r.SelectNode(context.Background(), 2); err != nil {
		t.Fatal("select:", err)
	}
	if eventCodes(r)["node_hot_switch_state_write_failed"] {
		t.Fatal("successful state.json publish must not record failure event")
	}
}
