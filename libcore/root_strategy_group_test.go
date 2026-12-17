// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"encoding/json"
	"testing"
)

// fakeStrategyGroups 模拟 rootbox 内 BoxInstance 的策略组控制面：只认 "proxy" 一个组。
type fakeStrategyGroups struct {
	pinned  string
	checked int
}

func (f *fakeStrategyGroups) snapshot(tag string) string {
	if tag != "proxy" {
		return ""
	}
	data, _ := json.Marshal(map[string]any{"groupTag": tag, "pinnedTag": f.pinned, "members": []map[string]any{{"tag": "a"}, {"tag": "b"}}})
	return string(data)
}

func (f *fakeStrategyGroups) GetGroupSnapshotJSON(tag string) string { return f.snapshot(tag) }

func (f *fakeStrategyGroups) CheckGroupOutboundsJSONContext(_ context.Context, tag string) string {
	f.checked++
	return f.snapshot(tag)
}

func (f *fakeStrategyGroups) PinGroupOutbound(tag, member string) bool {
	if tag != "proxy" || (member != "" && member != "a" && member != "b" && member != ":clear_learned") {
		return false
	}
	if member != ":clear_learned" {
		f.pinned = member
	}
	return true
}

func TestRootStrategyGroupSnapshotCheckAndPin(t *testing.T) {
	groups := &fakeStrategyGroups{}
	result, err := rootStrategyGroup(context.Background(), rootTraceInput{Mode: "group-snapshot", Target: "proxy"}, groups)
	if err != nil || result.Outcome != "group-snapshot" || result.Target != "proxy" {
		t.Fatalf("snapshot: %+v %v", result, err)
	}
	var snap map[string]any
	if err := json.Unmarshal(result.Snapshot, &snap); err != nil || snap["groupTag"] != "proxy" {
		t.Fatalf("snapshot payload %s: %v", result.Snapshot, err)
	}

	if _, err := rootStrategyGroup(context.Background(), rootTraceInput{Mode: "group-check", Target: "proxy"}, groups); err != nil || groups.checked != 1 {
		t.Fatalf("check: checked=%d err=%v", groups.checked, err)
	}

	result, err = rootStrategyGroup(context.Background(), rootTraceInput{Mode: "group-pin", Target: "proxy", Member: "b"}, groups)
	if err != nil || groups.pinned != "b" {
		t.Fatalf("pin: %+v %v pinned=%q", result, err, groups.pinned)
	}
	if err := json.Unmarshal(result.Snapshot, &snap); err != nil || snap["pinnedTag"] != "b" {
		t.Fatalf("pin must answer with the post-pin snapshot, got %s", result.Snapshot)
	}

	if _, err := rootStrategyGroup(context.Background(), rootTraceInput{Mode: "group-pin", Target: "proxy"}, groups); err != nil || groups.pinned != "" {
		t.Fatalf("empty member must unpin: pinned=%q err=%v", groups.pinned, err)
	}
}

func TestRootStrategyGroupFailsClosed(t *testing.T) {
	groups := &fakeStrategyGroups{}
	for _, input := range []rootTraceInput{
		{Mode: "group-snapshot", Target: ""},
		{Mode: "group-snapshot", Target: "missing"},
		{Mode: "group-check", Target: "missing"},
		{Mode: "group-pin", Target: "proxy", Member: "not-a-member"},
		{Mode: "group-pin", Target: "missing", Member: "a"},
	} {
		if result, err := rootStrategyGroup(context.Background(), input, groups); err == nil {
			t.Errorf("%+v: expected error, got %+v", input, result)
		}
	}
	if groups.pinned != "" {
		t.Fatalf("rejected pins must not change state, pinned=%q", groups.pinned)
	}
}

func TestRootTraceInputCarriesBoundedMember(t *testing.T) {
	var input rootTraceInput
	if err := json.Unmarshal([]byte(`{"target":"proxy","mode":"group-pin","network":"tcp","port":1,"member":"b"}`), &input); err != nil || input.Member != "b" {
		t.Fatalf("member not decoded: %+v %v", input, err)
	}
}
