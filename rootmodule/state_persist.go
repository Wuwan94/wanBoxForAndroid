// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"sync"
)

// persistMerged 写 state.json，但节点身份（ProfileID / ProfileName）以磁盘为准。
//
// 背景（C2）：`wanboxctl node select` 是独立子进程，它在 supervisor 之外持文件锁
// 热切换成功后会直接把磁盘上的 state.json 的 ProfileID 改成新节点
// （node_select.go:209-215）。supervisor 的内存 State 仍停在启动时的旧节点，
// 于是之后任何触发 persist() 的路径——健康状态变化（health.go 的 setHealth）、
// 统计刷新、阶段切换——都会用内存旧值整体覆盖磁盘，把 ProfileID 悄悄回退。
// 后果是 RootTunService 把 currentProfile 改回旧 id、DashboardFragment 严格匹配
// 失败导致横幅一直隐藏、节点卡片把新出口 IP 显示在旧节点名下。
//
// 修法：合并写——先读磁盘，仅对节点身份字段采用磁盘值，其余字段用内存值。
// 读不到（文件缺失或损坏）时退化为直接写内存态，绝不因此卡死或丢掉本次写入。
//
// 调用方必须已持 mu；本函数在锁内完成「读-合并-写」，避免与子进程的写入交错。
func persistMerged(mu *sync.Mutex, s *State, path string) error {
	mu.Lock()
	defer mu.Unlock()

	var onDisk State
	if readJSON(path, &onDisk, 1<<20) == nil {
		// 只有子进程会改这两个字段，且它代表「模块实际正在跑的节点」，
		// 比 supervisor 的内存快照更新，必须以磁盘为准。
		s.ProfileID = onDisk.ProfileID
		s.ProfileName = onDisk.ProfileName
	}
	return jsonWrite(path, s)
}
