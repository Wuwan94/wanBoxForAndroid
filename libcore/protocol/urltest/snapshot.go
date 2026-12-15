package urltest

// @author 雾晚
// PR-3/OwnBox v26.12.12 同步：策略组快照类型与接口缝合层。
// 本地 urltest 为单体演进实现，此处只补 autoselect 需要的快照类型、
// StrategyGroupController 接口与真实 tag 解析，不替换本地探测/被动逻辑。

import (
	"context"
	"maps"
	"sync"
	"time"

	"github.com/sagernet/sing-box/adapter"
)

// ProbeMeta stores the latest probe outcome for a single strategy group member.
type ProbeMeta struct {
	Delay     uint16
	Error     string
	CheckedAt time.Time
}

// MemberSnapshot represents one member inside a strategy group for UI inspection.
type MemberSnapshot struct {
	Tag                 string `json:"tag"`
	Delay               int    `json:"delay"`
	Error               string `json:"error,omitempty"`
	LastCheckMs         int64  `json:"lastCheckMs"`
	Role                string `json:"role,omitempty"`
	CheckCount          int    `json:"checkCount,omitempty"`
	FailCount           int    `json:"failCount,omitempty"`
	SuspectUntilMs      int64  `json:"suspectUntilMs,omitempty"`
	SuspectRemainingSec int    `json:"suspectRemainingSec,omitempty"`
	Tier                int    `json:"tier,omitempty"`
}

// GroupSnapshot represents the live state of a strategy group inside the Go core.
type GroupSnapshot struct {
	GroupTag         string           `json:"groupTag"`
	StrategyType     string           `json:"strategyType"`
	ActiveTag        string           `json:"activeTag"`
	PinnedTag        string           `json:"pinnedTag"`
	Checking         bool             `json:"checking"`
	LastCheckMs      int64            `json:"lastCheckMs"`
	SelectionMode    string           `json:"selectionMode,omitempty"`
	BalanceEnabled   bool             `json:"balanceEnabled,omitempty"`
	AvailableCount   int              `json:"availableCount,omitempty"`
	TotalCount       int              `json:"totalCount,omitempty"`
	LastSwitchMs     int64            `json:"lastSwitchMs,omitempty"`
	SwitchReason     string           `json:"switchReason,omitempty"`
	NextCheckSec     int              `json:"nextCheckSec,omitempty"`
	LearnedSiteCount int              `json:"learnedSiteCount,omitempty"`
	LearnEnabled     bool             `json:"learnEnabled,omitempty"`
	LocalOffline     bool             `json:"localOffline,omitempty"`
	ActiveTier       int              `json:"activeTier,omitempty"`
	TierCount        int              `json:"tierCount,omitempty"`
	Members          []MemberSnapshot `json:"members"`
}

// StrategyGroupController is implemented by runtime strategy groups (URLTest / LoadBalance)
// so Android UI can inspect live state, trigger probes, and pin members directly without Clash API.
type StrategyGroupController interface {
	GroupSnapshot() GroupSnapshot
	PinOutbound(tag string) bool
	PinnedOutbound() string
	CheckAndSnapshot(ctx context.Context) GroupSnapshot
}

// ResolveGroupRealTag returns the leaf outbound tag currently chosen by a nested group.
func ResolveGroupRealTag(grp adapter.OutboundGroup, network string) string {
	return ResolveOutboundRealTag(nil, grp, network)
}

// ResolveOutboundRealTag returns the leaf outbound tag currently chosen by a nested group
// (including strategy groups such as AutoSelect that avoid adapter.OutboundGroup).
func ResolveOutboundRealTag(outboundMgr adapter.OutboundManager, cur adapter.Outbound, network string) string {
	visited := make(map[string]bool)
	for cur != nil {
		tag := cur.Tag()
		if visited[tag] {
			return tag
		}
		visited[tag] = true
		if nested, isGrp := cur.(adapter.OutboundGroup); isGrp {
			selected := nested.Selected(network)
			if selected == nil {
				return tag
			}
			cur = selected
			continue
		}
		if nowGrp, hasNow := cur.(interface{ Now() string }); hasNow {
			activeTag := nowGrp.Now()
			if activeTag == "" || activeTag == tag {
				return tag
			}
			if outboundMgr == nil {
				return activeTag
			}
			next, loaded := outboundMgr.Outbound(activeTag)
			if !loaded || next == nil {
				return activeTag
			}
			cur = next
			continue
		}
		return tag
	}
	return ""
}

// CopyMetaLocked returns a shallow clone of a ProbeMeta map guarded by mu.
func CopyMetaLocked(mu *sync.RWMutex, src map[string]ProbeMeta) map[string]ProbeMeta {
	mu.RLock()
	defer mu.RUnlock()
	if len(src) == 0 {
		return nil
	}
	out := make(map[string]ProbeMeta, len(src))
	maps.Copy(out, src)
	return out
}

// MergeProbeMeta writes updated probe entries into dst guarded by mu.
func MergeProbeMeta(mu *sync.RWMutex, dst *map[string]ProbeMeta, src map[string]ProbeMeta) {
	if len(src) == 0 {
		return
	}
	mu.Lock()
	defer mu.Unlock()
	if *dst == nil {
		*dst = make(map[string]ProbeMeta, len(src))
	}
	for k, v := range src {
		(*dst)[k] = v
	}
}
