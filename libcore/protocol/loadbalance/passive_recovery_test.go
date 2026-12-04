// SPDX-License-Identifier: GPL-3.0-or-later
package loadbalance

import (
	"testing"
	"time"
)

// TestPassiveDemotedNodeStaysOutOfSelection 是 B7 的行为测试：
// 被看门狗判定假死的成员在通过与 B6 相同的恢复门槛前不再被选中，
// 不再只维持 10 秒。
func TestPassiveDemotedNodeStaysOutOfSelection(t *testing.T) {
	stats := new(nodeStats)
	now := time.Now().UnixMilli()

	if stats.passiveDemoted(now) {
		t.Fatal("precondition: fresh node must not be demoted")
	}

	stats.markPassiveDemoted(now)
	if !stats.passiveDemoted(now + 1_000) {
		t.Fatal("B7: demoted node became selectable again immediately")
	}

	// 10 秒后仍须被排除（旧实现只维持 10 秒）。
	if !stats.passiveDemoted(now + 11_000) {
		t.Fatal("B7: demoted node returned to selection after only 10 seconds")
	}

	// 冷静期未满：连续成功也不得恢复。
	for i := 0; i < 5; i++ {
		stats.recordPassiveRecovery(now + int64(i)*1_000)
	}
	if !stats.passiveDemoted(now + 30_000) {
		t.Fatal("B7: node recovered before the failure-free window elapsed")
	}

	// 冷静期已满但只成功 1 轮：仍不得恢复。
	demotedAt := now - passiveRecoveryMinFailureFree.Milliseconds()
	stats.markPassiveDemoted(demotedAt)
	stats.recordPassiveRecovery(time.Now().UnixMilli())
	if stats.passiveDemoted(time.Now().UnixMilli()) {
		// 只成功 1 轮，仍在冷静期是正确行为；此处断言「1 轮不够」。
		return
	}
	t.Fatal("B7: node recovered after a single successful probe")
}

// TestPassiveDemotedNodeRecoversAfterTwoRounds 断言冷静期 + 连续 2 轮后恢复资格。
func TestPassiveDemotedNodeRecoversAfterTwoRounds(t *testing.T) {
	stats := new(nodeStats)
	demotedAt := time.Now().UnixMilli() - passiveRecoveryMinFailureFree.Milliseconds()
	stats.markPassiveDemoted(demotedAt)

	stats.recordPassiveRecovery(time.Now().UnixMilli())
	if !stats.passiveDemoted(time.Now().UnixMilli()) {
		t.Fatal("B7: node recovered after only one healthy probe")
	}
	stats.recordPassiveRecovery(time.Now().UnixMilli())
	if stats.passiveDemoted(time.Now().UnixMilli()) {
		t.Fatal("B7: node stayed demoted after cooldown + two consecutive healthy probes")
	}
}

// TestIsNodeDegradedRespectsPassiveDemotion 断言选路层的降级判定包含看门狗冷静期。
func TestIsNodeDegradedRespectsPassiveDemotion(t *testing.T) {
	s := &LoadBalance{stats: []*nodeStats{new(nodeStats)}}
	now := time.Now().UnixMilli()

	if s.isNodeDegraded(0, now) {
		t.Fatal("precondition: fresh node must not be degraded")
	}

	s.stats[0].markPassiveDemoted(now)
	if !s.isNodeDegraded(0, now+1_000) {
		t.Fatal("B7: isNodeDegraded ignored the watchdog demotion")
	}
	// 旧实现的 10 秒窗口过后仍须保持降级。
	if !s.isNodeDegraded(0, now+11_000) {
		t.Fatal("B7: isNodeDegraded dropped the demotion after 10 seconds")
	}
}
