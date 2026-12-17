// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"encoding/json"
	"errors"
)

// @author 雾晚: preview.9 复审 P1-2（方案 A）——thin 构建下 App 进程没有 box，
// 策略组快照/手动检测/严格锁定改由 rootbox 守护进程经 route-trace socket 提供，
// 复用 BoxInstance 上同一套 customUrltest.StrategyGroupController 端点。

// rootStrategyGroups 是 rootbox 内 BoxInstance 暴露给 trace socket 的策略组控制面。
type rootStrategyGroups interface {
	GetGroupSnapshotJSON(groupTag string) string
	CheckGroupOutboundsJSONContext(ctx context.Context, groupTag string) string
	PinGroupOutbound(groupTag, memberTag string) bool
}

var errRootStrategyGroupUnavailable = errors.New("strategy group unavailable")

// rootStrategyGroup 处理 group-snapshot / group-check / group-pin。
// 组不存在、不是策略组或锁定被拒绝时一律报错（socket 不回写结果，channel 返回 503），
// 绝不伪造空快照冒充“已连接”。
func rootStrategyGroup(ctx context.Context, input rootTraceInput, groups rootStrategyGroups) (rootTraceResult, error) {
	tag := input.Target
	if tag == "" || groups == nil {
		return rootTraceResult{}, errRootStrategyGroupUnavailable
	}
	var raw string
	switch input.Mode {
	case "group-snapshot":
		raw = groups.GetGroupSnapshotJSON(tag)
	case "group-check":
		raw = groups.CheckGroupOutboundsJSONContext(ctx, tag)
	case "group-pin":
		if !groups.PinGroupOutbound(tag, input.Member) {
			return rootTraceResult{}, errRootStrategyGroupUnavailable
		}
		raw = groups.GetGroupSnapshotJSON(tag)
	default:
		return rootTraceResult{}, errors.New("unsupported strategy group mode")
	}
	if raw == "" || !json.Valid([]byte(raw)) {
		return rootTraceResult{}, errRootStrategyGroupUnavailable
	}
	return rootTraceResult{Target: tag, Outcome: input.Mode, Steps: []rootTraceStep{}, Snapshot: json.RawMessage(raw)}, nil
}
