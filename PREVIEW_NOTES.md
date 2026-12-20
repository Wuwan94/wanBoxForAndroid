# v3.0.22-preview.3 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.2](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.2)。

本版收录 [PR #198](https://github.com/Wuwan94/wanBoxForAndroid/pull/198)（合并提交 `2ce9634a9939892a1472d46ad6282a68422c98a4`），针对 preview.2 复审的 P2-1～P2-4 做稳定性修复。内核仍为 sing-box `v1.15.0-beta.1`，纯 Root 架构不变。

### 【升级前先看】

- **APK 与 Root 模块必须一起升级，不要与 preview.2 混用。** APK `versionCode=10263` 高于 preview.2 的 `10262`；Root 模块码沿用 `2052`，但模块内容有更新，请成套下载。
- 正式线、应用包名和代理内核版本不变；候选 APK 的发布签名与最终资产需在候选构建中核验。

### 【测速与策略组：长请求不再堵住短查询】

- `group-check` 与测速类长请求使用独立并发槽位；长请求运行时，统计快照等短查询仍可处理。
- Root 模块忙碌时以 HTTP 429 和 `Retry-After` 表示。短 route-trace 查询最多自动重试一次，等待时间上限为 1 秒；长请求不自动重试。

### 【规则集：失败集中提示并脱敏】

- 无法解析的规则集条目汇总为一次限长提示，其他可用规则继续处理。
- 日志中的规则集条目会移除 URL 用户信息、查询参数和片段，避免把凭据或敏感参数写入日志。

### 【主代理：生产配置使用同一选择器快照】

- 主代理 wiring 从顶层选择器快照读取并传递 active strategy，避免生产配置遗漏当前策略状态。

### 【验证范围与尚未完成】

- PR #198 已合入 `main`（提交 `2ce9634a9939892a1472d46ad6282a68422c98a4`）；其最终 `Verify Android Build` [run 50545292521](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50545292521) 全绿：LibCore、Root WebUI 与体积检查、Android Debug APK、WebUI evidence summary 均成功。该 run 基于 PR head `a682bceacfef059a0f46a0cd63c26b3732619bef`；本候选版本/文档变更合入 `main` 后，仍须在精确合并 SHA 上构建并核对发行资产。
- **未做 Root 真机验证**：测速与统计并发、429 重试恢复、规则集多项失败提示/日志脱敏，以及生产主代理 wiring 尚未在真实设备验收。
- preview.1 复审的 P2-7 仍为已知遗留（`RootStrategyBridge` binder 线程同步等待的取消机制未完成）；P2-8 / P2-9 仍为说明记录。Root 侧节点拓扑探测也尚未实现，瘦管理器下会提示不支持。

### 版本与校验

- 版本码：`3.0.22-preview.3 / 2052`，预览 APK `versionCode=10263`；Root 模块码 `2052`。候选 APK 高于已发布 preview.2 的 `10262`。
- 发布资产计划包含 APK、Root 模块、带管理器的 Root 模块、`SHA256SUMS` 与 `version.json`。
- 本候选版本/文档变更合入 `main` 后，须在该精确 `main` SHA 上运行 `Preview Build`（`publish_release=false`），核验签名/版本信息、SHA-256 与 30 MiB（31,457,280 B）体积门禁；用户审阅并明确确认前不创建 tag 或 GitHub Release。

---

## 历史归档

### v3.0.22-preview.2 已发布说明

`3.0.22` 预览线第二版，于 2026-12-19 发布（APK `versionCode=10262` / Root 模块码 `2052`）。收录 [PR #194](https://github.com/Wuwan94/wanBoxForAndroid/pull/194) 的 preview.1 复审修复与本地规则集约束更新；发布 run、tag、资产与 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。已由 preview.3 取代。

### v3.0.22-preview.1 已发布说明

`3.0.22` 预览线第一版（2026-12-17，APK `10261` / 模块 `2052`）：preview.9 复审修复（PR #191），thin Root 策略组统计经 route-trace 新模式接通、拓扑探测明示不支持、自动择优编辑项、关于页头像安全加载与日志脱敏补全，内核仍为 `v1.15.0-beta.1`。已由 preview.2 取代；资产与 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。

### v3.0.21-preview.9 已发布说明

`3.0.21` 预览线第九版（2026-12-16，APK `10259` / 模块 `2050`）：收录 OwnBox v26.12.12 五专题同步（PR #183–#187），内核由 `v1.15.0-alpha.17` 升至 `v1.15.0-beta.1`；路由规则多条件改为「满足其一」，新增自动择优策略组、AmneziaWG、出口诊断、局域网设备管理与完整测速。其预览 Release 已由后续清理门控移除；历史资产快照见版本对照文档。

### 更早预览

`v3.0.21-preview.8` 及更早版本、`3.0.20` 线仅保留历史记录；版本状态和资产快照见[版本对照](docs/current-version.zh-CN.md)与 [CHANGELOG](CHANGELOG.md)。
