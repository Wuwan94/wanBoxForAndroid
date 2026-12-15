# v3.0.21-preview.9 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.8](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.8)。

本版收录 `v3.0.21-preview.8` 发布后合入 `main` 的 OwnBox v26.12.12 五专题同步（PR #183–#187）；PR #182 先区分已发布内核与下一候选内核口径。纯 Root 架构保持不变。

### 【内核与协议：sing-box v1.15.0-beta.1】

- [PR #183](https://github.com/Wuwan94/wanBoxForAndroid/pull/183)（合并提交 `403faac28240b353a1a75372a68420969940f1b9`）：同步 sing-box beta.1 与协议兼容性。已发布的 preview.8 内核仍为 `v1.15.0-alpha.17`，不可与本候选包混用。

### 【OwnBox v26.12.12 五专题同步】

- [PR #184](https://github.com/Wuwan94/wanBoxForAndroid/pull/184)（合并提交 `71b0ae4e58f04c079a27afa07f793347b2426473`）：同步 OwnBox v26.12.12 AmneziaWG 适配。
- [PR #185](https://github.com/Wuwan94/wanBoxForAndroid/pull/185)（合并提交 `14f9d1e2f5e9db2ba2d3ffc8fbdd73708cd7e838`）：同步路由匹配与策略组/节点拓扑。
- [PR #186](https://github.com/Wuwan94/wanBoxForAndroid/pull/186)（合并提交 `fe605b7015957c8fa0054d9333a2796f0f0a5499`）：同步出口诊断、局域网设备与隐私加固。
- [PR #187](https://github.com/Wuwan94/wanBoxForAndroid/pull/187)（合并提交 `87e41b52ab10edf1f530a312c00a75472c19e811`）：同步工具箱诊断、测速与关于页。

### 验证与边界

- PR #186、#187 合入前 CI 分别为 run `49624294098` 与 `49633339951` 全绿；本版候选资产另按 `Preview Build` 两阶段流程核验后发布。
- Root 真机未测：真实设备验收尚未完成；CI 模拟器结果不代表真机验证。Root 真机矩阵与真实 mTLS 端到端联网也尚未实测。
- 版本码：`3.0.21-preview.9 / 2050`，预览 APK `versionCode=10259`，高于已发布 preview.8 的 `10258`；Root 模块码沿用 `2050`。管理器 APK 与 Root 模块须从同一 Release 成套下载。

---

## 历史归档

### v3.0.21-preview.8 已发布说明

`3.0.21` 预览线第八版（2026-12-12，APK `10258` / 模块 `2050`）：节点页「更多」菜单弹窗遮挡修复，内核仍为 `v1.15.0-alpha.17`。已发布 Release 的资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.7 已发布说明

`3.0.21` 预览线第七版（2026-12-09，APK `10257` / 模块 `2050`）：升级官方 sing-box 至 `v1.15.0-alpha.17` 并精简「高级设置」（PR #173 / #174）。已发布 Release 的资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上做稳定性与安全收尾，内核为 `v1.15.0-alpha.16`。已由 preview.7 取代；资产与 SHA-256 见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗与节点身份修复、流量按本地时区分日、扫码与 ZIP 导入修复。已由 preview.6 取代，Release 已按单预览策略清理（原链接现为 404）。

更早的预览（preview.4 及以前、`3.0.20` 线）只留索引，版本码与清理状态见[版本对照](./docs/current-version.zh-CN.md)与 [CHANGELOG](./CHANGELOG.md)。
