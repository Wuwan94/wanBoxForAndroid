# v3.0.21-preview.9 发行说明

**状态：已发布的稳定性预览版。** 本版即最近已发布预览 v3.0.21-preview.9，上一已发布预览 v3.0.21-preview.8 已被取代；正式版仍为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)。

本版把 OwnBox v26.12.12 的五组改动搬进 wanBox：sing-box 内核升到 `v1.15.0-beta.1`，路由匹配、策略组、出口诊断、工具箱与关于页一起更新。纯 Root 架构不变。

### 【升级前先看】

- 路由规则里的多个条件已由「全部满足」改为「满足其一」，升级前请先备份配置，并在工具箱的「规则匹配追踪」里核对一遍分流规则。
- 管理器 APK（`10259`）与 Root 模块（`2050`）须从本版成套下载，不要与 preview.8（APK `10258`、内核 `v1.15.0-alpha.17`）混用。

### 【内核与协议】

- sing-box 内核升级到 `v1.15.0-beta.1`（[PR #183](https://github.com/Wuwan94/wanBoxForAndroid/pull/183)，合并提交 `403faac28240b353a1a75372a68420969940f1b9`）。
- 新增 AmneziaWG 协议支持，同时优化了 WireGuard 适配（[PR #184](https://github.com/Wuwan94/wanBoxForAndroid/pull/184)，合并提交 `71b0ae4e58f04c079a27afa07f793347b2426473`）。

### 【路由与策略组】

- 同一条路由规则里的多个条件改为 OR 匹配。
- 新增自动择优策略组、链式代理与节点拓扑探测（[PR #185](https://github.com/Wuwan94/wanBoxForAndroid/pull/185)，合并提交 `14f9d1e2f5e9db2ba2d3ffc8fbdd73708cd7e838`）。

### 【出口诊断与局域网管理】

- 新增出口诊断、公网 IP 归属与风险评分，方便判断当前出口干不干净。
- 支持局域网设备追踪，可以单独断开指定设备的会话。
- 备份凭据、日志脱敏与订阅导入安全一并加固（[PR #186](https://github.com/Wuwan94/wanBoxForAndroid/pull/186)，合并提交 `fe605b7015957c8fa0054d9333a2796f0f0a5499`）。

### 【工具箱与完整测速】

- 网络工具新增规则匹配追踪、已载入规则集速查，以及 Root DNS / IP 查询。
- 测速支持 Cloudflare、Apple CDN 与 Ookla，可选 HTTP/1.1/2/3 与多并发，带采样波形和最近 10 条历史（[PR #187](https://github.com/Wuwan94/wanBoxForAndroid/pull/187)，合并提交 `87e41b52ab10edf1f530a312c00a75472c19e811`）。

### 【关于页焕新】

- 重绘波纹页首与双排贡献者名单，直接展示当前运行的 Root 内核与构建信息。

### 来源与验证

- 版本码：`3.0.21-preview.9 / 2050`，预览 APK `versionCode=10259`，高于 preview.8 的 `10258`；Root 模块码沿用 `2050`。
- 构建与发布：候选 run `49651239152`、发布 run `49660645789`，tag 与 `APPROVED_SHA` 同为 `92f7ffbdba0da8d9d6066df40d72a9c6cca4edad`。
- 发布资产：APK `6760429` B、普通 Root ZIP `20421950` B、合一 ZIP `26428861` B；APK + 普通模块 `27182379` B（25.92 MiB），低于 26 MiB 上限 `27262976` B。
- Root 真机未测：真实设备验收尚未完成，CI 模拟器结果不代表真机验证；Root 真机矩阵与真实 mTLS 端到端联网也尚未实测。

---

## 历史归档

### v3.0.21-preview.8 已发布说明

`3.0.21` 预览线第八版（2026-12-12，APK `10258` / 模块 `2050`）：节点页「更多」菜单弹窗遮挡修复，内核仍为 `v1.15.0-alpha.17`。Release 已按单预览策略清理（原链接现为 404）；原资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.7 已发布说明

`3.0.21` 预览线第七版（2026-12-09，APK `10257` / 模块 `2050`）：升级官方 sing-box 至 `v1.15.0-alpha.17` 并精简「高级设置」（PR #173 / #174）。Release 已按单预览策略清理（原链接现为 404）；原资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上做稳定性与安全收尾，内核为 `v1.15.0-alpha.16`。已由 preview.7 取代，Release 已按单预览策略清理（原链接现为 404）；资产与 SHA-256 见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗与节点身份修复、流量按本地时区分日、扫码与 ZIP 导入修复。已由 preview.6 取代，Release 已按单预览策略清理（原链接现为 404）。

更早的预览（preview.4 及以前、`3.0.20` 线）只留索引，版本码与清理状态见[版本对照](./docs/current-version.zh-CN.md)与 [CHANGELOG](./CHANGELOG.md)。
