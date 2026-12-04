// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"os/exec"
	"strings"
	"sync"
	"time"

	// D1：Android 上 tzdata 不在 Go 默认搜索路径（/usr/share/zoneinfo 等），
	// time.LoadLocation 会失败。嵌入一份兜底，代价约 414 KB，仍在 26 MiB 预算内。
	_ "time/tzdata"
)

// D1：「今日 / 按日期 / 近 7·30 天」必须按本地日切分。
//
// Go 在 GOOS=android 上 time.Local 恒为 UTC 且不读 TZ，所以修复前模块按 UTC 分日：
// 东八区 00:30 的流量被算进前一天，「今日」在早上 8 点前一直是错的。
//
// 时区来源：模块以 root 身份读 persist.sys.timezone（Android 系统的 IANA 名），
// 再用 time.LoadLocation 解析；读不到或解析失败时退回 UTC 并如实记录，
// 绝不猜一个偏移——猜错会让整天数据错位且无迹可寻。

const deviceTimezoneProperty = "persist.sys.timezone"

var (
	deviceLocationOnce sync.Once
	deviceLocation     *time.Location
	// deviceTimezoneNameOverride 仅供测试注入「模块读到的 persist.sys.timezone」；
	// 生产为 nil，始终走 getprop。@author 雾晚
	deviceTimezoneNameOverride *string
)

// deviceZone 返回设备本地时区；无法确定时返回 UTC。
func deviceZone() *time.Location {
	deviceLocationOnce.Do(func() {
		deviceLocation = time.UTC
		name := ""
		if deviceTimezoneNameOverride != nil {
			name = sanitizeTimezoneName(*deviceTimezoneNameOverride)
		} else {
			name = readDeviceTimezoneName()
		}
		if name == "" {
			return
		}
		loc, err := time.LoadLocation(name)
		if err != nil || loc == nil {
			return
		}
		deviceLocation = loc
	})
	return deviceLocation
}

// resetDeviceZoneForTest 重置缓存并注入时区名，仅供测试使用。
func resetDeviceZoneForTest(name *string) {
	deviceLocationOnce = sync.Once{}
	deviceLocation = nil
	deviceTimezoneNameOverride = name
}

// readDeviceTimezoneName 读 Android 的 persist.sys.timezone。
// 该属性由系统维护，用户改时区后随之变化；读不到返回空串。
func readDeviceTimezoneName() string {
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()
	out, err := exec.CommandContext(ctx, "/system/bin/getprop", deviceTimezoneProperty).Output()
	if err != nil {
		return ""
	}
	return sanitizeTimezoneName(string(out))
}

// sanitizeTimezoneName 只放行 IANA 名的合法字符集，其余一律视为不可信。
// 绝不猜偏移：猜错会让整天数据错位且无迹可寻。
func sanitizeTimezoneName(raw string) string {
	name := strings.TrimSpace(raw)
	if name == "" || len(name) > 64 {
		return ""
	}
	for _, r := range name {
		switch {
		case r >= 'a' && r <= 'z', r >= 'A' && r <= 'Z', r >= '0' && r <= '9':
		case r == '/', r == '_', r == '-', r == '+':
		default:
			return ""
		}
	}
	return name
}

// localNow 返回按设备时区解释的当前时间，用于按本地日切分。
func localNow() time.Time { return time.Now().In(deviceZone()) }

// localDay 把任意时刻折算成设备本地日的 DateOnly 键。
//
// 时刻自带时区时直接按该时区取日：调用方（例如从 APK 传入的本地时间、
// 或测试构造的带时区时刻）已经表达了「这是哪里的时间」，再套一层
// deviceZone() 会把它错折成设备时区。仅当时刻不带时区信息（UTC）时
// 才按设备时区折算——这正是生产路径 time.Now() 的情形。
func localDay(at time.Time) string {
	if _, offset := at.Zone(); offset != 0 || at.Location() != time.UTC {
		return at.Format(time.DateOnly)
	}
	return at.In(deviceZone()).Format(time.DateOnly)
}

// localShift 把时刻按「其自身时区」或设备时区前移 days 天后取日键。
func localShift(at time.Time, days int) string {
	if _, offset := at.Zone(); offset != 0 || at.Location() != time.UTC {
		return at.AddDate(0, 0, days).Format(time.DateOnly)
	}
	return at.In(deviceZone()).AddDate(0, 0, days).Format(time.DateOnly)
}
