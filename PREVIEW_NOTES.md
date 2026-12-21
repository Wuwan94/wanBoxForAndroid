# v3.0.22-preview.5 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.4)。

本版是一轮界面大改，收录连续合入的三个提交：[PR #203](https://github.com/Wuwan94/wanBoxForAndroid/pull/203)（合并提交 `c2e183f466ad6db63bf89255ecc124f474a378f6`）、[PR #205](https://github.com/Wuwan94/wanBoxForAndroid/pull/205)（合并提交 `f12d9c745861167c234d558efab69f65efc1e624`）与 [PR #206](https://github.com/Wuwan94/wanBoxForAndroid/pull/206)（合并提交 `d04842f3e1940f124764495169dca373e3b4e268`）。视觉底座、设置页结构、主页面与文案一起翻新，代理逻辑、设置键与订阅数据都没动；内核仍是 sing-box `v1.15.0-beta.4`，纯 Root 架构与包名不变。

### 【升级前先看】

- **APK 与 Root 模块仍要成套安装，不要和 preview.4 混用。** APK `versionCode=10265` 高于 preview.4 的 `10264`；Root 模块码仍是 `2052`，本版只改管理器界面，Root 模块与内核未改动，但仍请按同一个 Release 成套下载。
- 升级后设置项的入口位置会变，原有设置项与数值全部保留，不需要重新配置。

### 【这一版看得见的变化】

- **整体视觉换新**：统一了语义色（成功 / 警告 / 错误）、字体层级与页面间距；卡片、按钮、下拉框统一成 16dp 圆角卡片风格，约 30 个原先没有图标的设置项补上了图标并按用途着色。
- **设置页重新整理**：设置首页改为 4 张卡片（连接与代理 / 网络与安全 / 外观与语言 / 系统与关于）；设置细分为连接、核心、DNS、网络、安全、测试、外观、维护 8 个分区，长分组默认折叠、点开即用；核心页把核心状态、健康检查与模块操作收在一处。
- **设置搜索**：设置首页顶部新增搜索框，中英文都能搜全部设置项和常用操作，点结果直接跳到对应设置并自动展开折叠的分组。
- **页面与无障碍收尾**：路由、应用、文档、日志、自定义图标、局域网共享等页面统一卡片与按钮样式；复制、关闭等小按钮的点击区域放大到 48dp；默认语言改为英文、中文同步补齐，文档页移除了过时的「Sing-box 仪表盘」章节。

### 【三处缺陷修复】

- **「按网络规则」页面不再闪退**：该页面此前没有在 Manifest 注册、标题栏也一直不可用，现已修复并改为页面自带标题栏 + 卡片化规则列表，规则逻辑没变。
- **文档页清理过时说明**：删掉了早已不存在的「侧边栏 Sing-box 仪表盘」章节和无用的相关文案。
- **瘦管理器不再隐藏测速设置**：「测速模式 / 测速超时 / 简单下载地址」三项以前在瘦管理器下会被隐藏，现在可以正常看到和设置。

### 【验证范围与尚未完成】

- **未做 Root 真机验证**：本版只改界面与文案，未在真实设备上做全量界面走查（深色主题、1.3× / 2× 大字体等仍待真机确认）；CI 的模拟器流程与截图不代表真机验收。
- preview.1 复审的 P2-7 仍为已知遗留；Root 侧节点拓扑探测尚未实现，瘦管理器下会提示不支持。

### 版本与校验

- 版本码：`3.0.22-preview.5 / 2052`，预览 APK `versionCode=10265`；Root 模块码 `2052`。
- 发布资产包含 APK、Root 模块、带管理器的 Root 模块、`SHA256SUMS` 与 `version.json`；体积门禁为 30 MiB（31,457,280 B），以候选构建核验为准。

---

## 历史归档

### v3.0.22-preview.4 已发布说明

**状态：已发布的稳定性预览版。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.3)。

本版收录 [PR #201](https://github.com/Wuwan94/wanBoxForAndroid/pull/201)（合并提交 `dd3b34d82c5d653f8c428efbf30658e3039badef`）：代理内核 sing-box 由官方 `v1.15.0-beta.1` 升级到官方 `v1.15.0-beta.4`，仓库内兼容补丁随之重建并适配 beta.2～beta.4 的接口与配置变更。纯 Root 架构不变，正式线与应用包名不变。

### 【升级前先看】

- **APK 与 Root 模块必须一起升级，不要与 preview.3 混用。** APK `versionCode=10264` 高于 preview.3 的 `10263`；Root 模块码沿用 `2052`，但模块内含新内核，请成套下载、成套安装。
- 这是内核大版本跟进：beta.4 相对 beta.1 有上游行为变化，如遇节点连接、规则集或测速异常，请先回退 preview.3 成套版本并反馈。

### 【内核：sing-box v1.15.0-beta.1 → v1.15.0-beta.4】

- 内核 pin 到官方 tag `v1.15.0-beta.4`（commit `cabe4b2386ce26fac20e9309bc1e59d45e84170d`）。
- 兼容补丁重建为 `sing-box-beta4-wanbox-compat.patch`（约 1.7 MB，379 个文件），在干净 beta.4 源码上可完整应用；上游已迁移或重写的部分（文档、Windows 守护、部分上游测试）取 beta.4 原版，不再携带旧补丁。
- 管理器侧配置生成（`ConfigBuilder`）已适配 beta.4 的配置变更，现有订阅与设置无需迁移。

### 【验证范围与尚未完成】

- **未做 Root 真机验证**：新内核下的节点连接、规则集、测速与策略组行为尚未在真实设备验收。
- preview.1 复审的 P2-7 仍为已知遗留；P2-8 / P2-9 仍为说明记录。Root 侧节点拓扑探测尚未实现，瘦管理器下会提示不支持。

### 版本与校验

- 版本码：`3.0.22-preview.4 / 2052`，预览 APK `versionCode=10264`；Root 模块码 `2052`。
- 发布资产包含 APK、Root 模块、带管理器的 Root 模块、`SHA256SUMS` 与 `version.json`；体积门禁为 30 MiB（31,457,280 B），以候选构建核验为准。

---

### v3.0.22-preview.3 已发布说明

**状态：已发布的稳定性预览版。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；上一已发布预览为 [v3.0.22-preview.2](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.2)。

本版收录 [PR #198](https://github.com/Wuwan94/wanBoxForAndroid/pull/198)（合并提交 `2ce9634a9939892a1472d46ad6282a68422c98a4`），针对 preview.2 复审的 P2-1～P2-4 做稳定性修复。内核仍为 sing-box `v1.15.0-beta.1`，纯 Root 架构不变。

### 【升级前先看】

- **APK 与 Root 模块必须一起升级，不要与 preview.2 混用。** APK `versionCode=10263` 高于 preview.2 的 `10262`；Root 模块码沿用 `2052`，但模块内容有更新，请成套下载。
- 正式线、应用包名和代理内核版本不变；候选 APK 的发布签名、版本信息、资产 SHA-256 与体积门禁均已通过 Preview Build 候选构建核验。

### 【测速与策略组：长请求不再堵住短查询】

- `group-check` 与测速类长请求使用独立并发槽位；长请求运行时，统计快照等短查询仍可处理。
- Root 模块忙碌时以 HTTP 429 和 `Retry-After` 表示。短 route-trace 查询最多自动重试一次，等待时间上限为 1 秒；长请求不自动重试。

### 【规则集：失败集中提示并脱敏】

- 无法解析的规则集条目汇总为一次限长提示，其他可用规则继续处理。
- 日志中的规则集条目会移除 URL 用户信息、查询参数和片段，避免把凭据或敏感参数写入日志。

### 【主代理：生产配置使用同一选择器快照】

- 主代理 wiring 从顶层选择器快照读取并传递 active strategy，避免生产配置遗漏当前策略状态。

### 【验证范围与尚未完成】

- 本候选在合入 `main` 的精确提交上通过 `Preview Build`：LibCore、Root 模块、APK 构建与候选资产校验成功。
- **未做 Root 真机验证**：测速与统计并发、429 重试恢复、规则集多项失败提示/日志脱敏，以及生产主代理 wiring 尚未在真实设备验收。
- 候选构建的模拟器冷启动测量任务已完成；候选校验报告的运行时回归状态仍为“未验证”，不代表已完成运行时回归比较。
- preview.1 复审的 P2-7 仍为已知遗留（`RootStrategyBridge` binder 线程同步等待的取消机制未完成）；P2-8 / P2-9 仍为说明记录。Root 侧节点拓扑探测也尚未实现，瘦管理器下会提示不支持。

### 版本与校验

- 版本码：`3.0.22-preview.3 / 2052`，预览 APK `versionCode=10263`；Root 模块码 `2052`。候选 APK 高于已发布 preview.2 的 `10262`。
- 发布资产包含 APK、Root 模块、带管理器的 Root 模块、`SHA256SUMS` 与 `version.json`。
- 本版候选构建已通过 APK 发布签名、版本信息、SHA-256 与 30 MiB（31,457,280 B）体积门禁。

---

### v3.0.22-preview.2 已发布说明

`3.0.22` 预览线第二版，于 2026-12-19 发布（APK `versionCode=10262` / Root 模块码 `2052`）。收录 [PR #194](https://github.com/Wuwan94/wanBoxForAndroid/pull/194) 的 preview.1 复审修复与本地规则集约束更新；发布 run、tag、资产与 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。已由 preview.3 取代。

### v3.0.22-preview.1 已发布说明

`3.0.22` 预览线第一版（2026-12-17，APK `10261` / 模块 `2052`）：preview.9 复审修复（PR #191），thin Root 策略组统计经 route-trace 新模式接通、拓扑探测明示不支持、自动择优编辑项、关于页头像安全加载与日志脱敏补全，内核仍为 `v1.15.0-beta.1`。已由 preview.2 取代；资产与 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。

### v3.0.21-preview.9 已发布说明

`3.0.21` 预览线第九版（2026-12-16，APK `10259` / 模块 `2050`）：收录 OwnBox v26.12.12 五专题同步（PR #183–#187），内核由 `v1.15.0-alpha.17` 升至 `v1.15.0-beta.1`；路由规则多条件改为「满足其一」，新增自动择优策略组、AmneziaWG、出口诊断、局域网设备管理与完整测速。其预览 Release 已由后续清理门控移除；历史资产快照见版本对照文档。

### 更早预览

`v3.0.21-preview.8` 及更早版本、`3.0.20` 线仅保留历史记录；版本状态和资产快照见[版本对照](docs/current-version.zh-CN.md)与 [CHANGELOG](CHANGELOG.md)。
