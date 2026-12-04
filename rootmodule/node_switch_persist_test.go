// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"os"
	"path/filepath"
	"sync"
	"testing"
	"time"
)

// C2：supervisor 的 persist() 把内存里的 State 整体写回 state.json，而
// wanboxctl 的 node_select 在子进程锁内已经把磁盘上的 ProfileID 改成新节点。
// 之后任何触发 persist() 的路径（健康状态变化、统计刷新……）都会用内存旧值
// 覆盖磁盘新值，把 ProfileID 悄悄回退成旧节点。
//
// 这里按生产实际入口复现：磁盘先被外部改成新 id（模拟 node_select 子进程），
// 再走一次「内存态 persist」写入，断言磁盘上的 ProfileID 不被回退。

// persistLikeSupervisor 复刻修复前 supervisor.go 里 persist() 的语义：
// 持锁后把内存 State 整体 jsonWrite 到 state.json，不读磁盘。
// 保留它是为了让下面这个测试同时钉住「旧实现会回退」与「修复后不回退」：
// 前者证明缺陷真实存在（RED），后者证明修复生效（GREEN）。
func persistLikeSupervisor(mu *sync.Mutex, s *State, path string) error {
	mu.Lock()
	defer mu.Unlock()
	return jsonWrite(path, s)
}

func TestHotSwitchProfileIDSurvivesSupervisorPersist(t *testing.T) {
	dir := t.TempDir()
	statePath := filepath.Join(dir, "state.json")

	// supervisor 启动时载入的旧节点（内存态）。
	memory := State{
		SchemaVersion: Version,
		Phase:         "running",
		Revision:      "rev-1",
		ProfileID:     1001,
		ProfileName:   "old-node",
	}
	if err := jsonWrite(statePath, memory); err != nil {
		t.Fatalf("seed state.json: %v", err)
	}

	// wanboxctl node_select 在子进程锁内热切换成功，把磁盘上的 ProfileID
	// 改成新节点（node_select.go:209-215 的真实行为）。
	var onDisk State
	if err := readJSON(statePath, &onDisk, 1<<20); err != nil {
		t.Fatalf("read seeded state: %v", err)
	}
	onDisk.ProfileID = 2002
	onDisk.ProfileName = "new-node"
	if err := jsonWrite(statePath, onDisk); err != nil {
		t.Fatalf("hot switch write: %v", err)
	}

	// RED 基线：修复前的 persist() 会把磁盘上的新节点覆盖回旧值。
	var mu sync.Mutex
	stale := memory
	stale.Health = "degraded"
	if err := persistLikeSupervisor(&mu, &stale, statePath); err != nil {
		t.Fatalf("legacy persist: %v", err)
	}
	var legacy State
	if err := readJSON(statePath, &legacy, 1<<20); err != nil {
		t.Fatalf("read after legacy persist: %v", err)
	}
	if legacy.ProfileID != 1001 {
		t.Fatalf("RED 基线失效：旧实现本应把 ProfileID 回退成 1001，实际 %d", legacy.ProfileID)
	}

	// 重新把磁盘置为热切换后的状态，再走修复后的 persist。
	if err := jsonWrite(statePath, onDisk); err != nil {
		t.Fatalf("restore hot switched state: %v", err)
	}
	memory.Health = "degraded"
	if err := persistMerged(&mu, &memory, statePath); err != nil {
		t.Fatalf("supervisor persist: %v", err)
	}

	var after State
	if err := readJSON(statePath, &after, 1<<20); err != nil {
		t.Fatalf("read state after persist: %v", err)
	}
	if after.ProfileID != 2002 {
		t.Fatalf("C2: 热切换后的 ProfileID 被 supervisor persist() 回退成旧节点: "+
			"got %d (%s), want 2002 (new-node)", after.ProfileID, after.ProfileName)
	}
	if after.Health != "degraded" {
		t.Fatalf("persist() 应同时写回内存里的健康状态, got %q", after.Health)
	}
}

// 合并写必须保留磁盘上由子进程改过的字段，同时接受内存里的新字段。
func TestMergedPersistKeepsDiskProfileAndMemoryHealth(t *testing.T) {
	dir := t.TempDir()
	statePath := filepath.Join(dir, "state.json")

	if err := jsonWrite(statePath, State{
		SchemaVersion: Version,
		Phase:         "running",
		ProfileID:     1001,
		ProfileName:   "old-node",
	}); err != nil {
		t.Fatalf("seed: %v", err)
	}

	// 子进程把磁盘改成新节点。
	if err := jsonWrite(statePath, State{
		SchemaVersion: Version,
		Phase:         "running",
		ProfileID:     2002,
		ProfileName:   "new-node",
	}); err != nil {
		t.Fatalf("hot switch: %v", err)
	}

	// supervisor 内存仍是旧节点，只想更新健康状态。
	memory := State{
		SchemaVersion: Version,
		Phase:         "running",
		ProfileID:     1001,
		ProfileName:   "old-node",
		Health:        "degraded",
	}

	var mu sync.Mutex
	if err := persistMerged(&mu, &memory, statePath); err != nil {
		t.Fatalf("merged persist: %v", err)
	}

	var after State
	if err := readJSON(statePath, &after, 1<<20); err != nil {
		t.Fatalf("read after: %v", err)
	}
	if after.ProfileID != 2002 || after.ProfileName != "new-node" {
		t.Fatalf("磁盘上的节点身份应保留: got %d/%s, want 2002/new-node",
			after.ProfileID, after.ProfileName)
	}
	if after.Health != "degraded" {
		t.Fatalf("内存里的健康状态应写回: got %q", after.Health)
	}
}

// 磁盘上还没有 state.json（首次启动）时，合并写退化为直接写内存态。
func TestMergedPersistFallsBackWhenStateMissing(t *testing.T) {
	dir := t.TempDir()
	statePath := filepath.Join(dir, "state.json")

	memory := State{SchemaVersion: Version, Phase: "starting", ProfileID: 1001}
	var mu sync.Mutex
	if err := persistMerged(&mu, &memory, statePath); err != nil {
		t.Fatalf("merged persist: %v", err)
	}
	var after State
	if err := readJSON(statePath, &after, 1<<20); err != nil {
		t.Fatalf("read after: %v", err)
	}
	if after.ProfileID != 1001 {
		t.Fatalf("首次写入应取内存值: got %d", after.ProfileID)
	}
}

// 磁盘上的 state.json 损坏时不能因此卡死或丢掉本次写入。
func TestMergedPersistSurvivesCorruptState(t *testing.T) {
	dir := t.TempDir()
	statePath := filepath.Join(dir, "state.json")
	if err := os.WriteFile(statePath, []byte("{not json"), 0600); err != nil {
		t.Fatalf("seed corrupt: %v", err)
	}

	memory := State{SchemaVersion: Version, Phase: "running", ProfileID: 1001, Health: "ok"}
	var mu sync.Mutex
	if err := persistMerged(&mu, &memory, statePath); err != nil {
		t.Fatalf("merged persist on corrupt state: %v", err)
	}
	var after State
	if err := readJSON(statePath, &after, 1<<20); err != nil {
		t.Fatalf("read after: %v", err)
	}
	if after.ProfileID != 1001 || after.Health != "ok" {
		t.Fatalf("损坏时应以内存态重建: got %d/%s", after.ProfileID, after.Health)
	}
}

// persistMerged 被生产调用点（health.go 的 setHealth）在已持 mu 的情况下调用。
// 若函数内部再次 Lock 会自死锁，CI 的 Linux 测试曾因此撞满 10 分钟超时。
// 这条测试在持锁状态下调用，必须在极短时间内返回。
func TestMergedPersistDoesNotDeadlockWhenCallerHoldsLock(t *testing.T) {
	dir := t.TempDir()
	statePath := filepath.Join(dir, "state.json")
	if err := jsonWrite(statePath, State{
		SchemaVersion: Version, Phase: "running", ProfileID: 1001,
	}); err != nil {
		t.Fatalf("seed: %v", err)
	}

	var mu sync.Mutex
	mu.Lock()
	defer mu.Unlock()

	done := make(chan error, 1)
	go func() {
		s := State{SchemaVersion: Version, Phase: "running", ProfileID: 1001, Health: "degraded"}
		done <- persistMerged(&mu, &s, statePath)
	}()

	select {
	case err := <-done:
		if err != nil {
			t.Fatalf("merged persist: %v", err)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("C2: persistMerged 在调用方已持锁时自死锁（生产 setHealth 路径会永久卡住）")
	}
}
