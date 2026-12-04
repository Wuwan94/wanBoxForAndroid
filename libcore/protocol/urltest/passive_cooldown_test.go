// SPDX-License-Identifier: GPL-3.0-or-later
package urltest

import (
	"context"
	"testing"
	"time"

	"github.com/sagernet/sing-box/adapter"
)

// adapterHistory 构造一条 URLTest 历史记录。
func adapterHistory(at time.Time, delay uint16) *adapter.URLTestHistory {
	return &adapter.URLTestHistory{Time: at, Delay: delay}
}

// TestDemotedMemberNeedsCooldownAndTwoRounds 是 B6 的行为测试：
// 看门狗切走后，同层成员也必须走冷静期 + 连续 2 轮稳定探测才能切回，
// 与跨层回切门槛一致。旧实现下主选成功一轮就按延迟切回。
func TestDemotedMemberNeedsCooldownAndTwoRounds(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	group := startupGroupWithMembers(t, ctx, "http://probe.invalid/generate_204",
		newChainFixture("primary"), newChainFixture("backup"))

	now := time.Now()
	group.markMemberDemoted("primary", now)

	if !group.memberDemoted("primary", now.Add(time.Second)) {
		t.Fatal("B6: demoted member was selectable immediately after the watchdog switched away")
	}

	// 冷静期未满：即使连续探测成功也不得恢复。
	for i := 0; i < 5; i++ {
		group.recordMemberRecovery("primary", now.Add(time.Duration(i)*time.Second))
	}
	if !group.memberDemoted("primary", now.Add(10*time.Second)) {
		t.Fatal("B6: member recovered before the failure-free window elapsed")
	}

	// 冷静期已满但只成功 1 轮：仍不得恢复。
	demotedAt := now.Add(-tierSwitchBackMinFailureFree)
	group.markMemberDemoted("primary", demotedAt)
	group.recordMemberRecovery("primary", time.Now())
	if !group.memberDemoted("primary", time.Now()) {
		t.Fatal("B6: member recovered after a single successful probe")
	}

	// 冷静期已满且连续 2 轮：恢复资格。
	group.recordMemberRecovery("primary", time.Now())
	if group.memberDemoted("primary", time.Now()) {
		t.Fatal("B6: member stayed demoted after cooldown + two consecutive healthy probes")
	}
}

// TestDemotedMemberIsExcludedFromSelection 断言冷静期内的成员不参与层内择优。
func TestDemotedMemberIsExcludedFromSelection(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	fast := newChainFixture("fast")
	slow := newChainFixture("slow")
	group := startupGroupWithMembers(t, ctx, "http://probe.invalid/generate_204", fast, slow)

	seed := time.Now()
	group.history.StoreURLTestHistory("fast", adapterHistory(seed, 20))
	group.history.StoreURLTestHistory("slow", adapterHistory(seed, 200))

	if selected, _ := group.Select("tcp"); selected == nil || selected.Tag() != "fast" {
		t.Fatalf("precondition: expected fast to be selected, got %v", selected)
	}

	group.markMemberDemoted("fast", time.Now())
	selected, _ := group.Select("tcp")
	if selected == nil {
		t.Fatal("no member selected after demotion")
	}
	if selected.Tag() == "fast" {
		t.Fatal("B6: demoted member was selected again inside the cooldown window")
	}
}

// TestPassiveProbeGateEnforcesInterval 是 B8 的行为测试：
// 两次探活之间必须留间隔，避免同一死节点上的多条停滞流把探测打成风暴。
func TestPassiveProbeGateEnforcesInterval(t *testing.T) {
	gate := probeIntervalGate{interval: passiveProbeMinInterval}

	if !gate.TryAcquire() {
		t.Fatal("B8: first probe was blocked by a cold gate")
	}
	gate.Release()

	if gate.TryAcquire() {
		t.Fatal("B8: second probe ran immediately; no interval between probes")
	}

	gate.nextFree = time.Now().Add(-time.Second)
	if !gate.TryAcquire() {
		t.Fatal("B8: probe stayed blocked after the interval elapsed")
	}
}
