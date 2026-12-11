# v3.0.21-preview.8 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.7](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.7)。

本版只收录 `v3.0.21-preview.7` 之后合入 `main` 的 [PR #176](https://github.com/Wuwan94/wanBoxForAndroid/pull/176)（合并提交 `9254215fd5ce151100e0cd2643b5be7703105631`）：修复节点页「更多」菜单弹出时与顶部工具栏重叠的问题；本版不升级 sing-box 内核。

### 【节点页：修复「更多」菜单遮挡顶部工具栏】

- 节点页常规浏览模式下，在父类初始化 Toolbar 菜单 presenter 前设置节点专用 popup theme，并关闭菜单锚点重叠；避免首行菜单内容跑到工具栏上方。
- 仅作用于节点页常规浏览模式；不改菜单项目、点击行为或共享 Toolbar，也不使用固定像素偏移。
- PR #176 的 API 35 触摸插桩回归覆盖白、浅灰、黑、自定义四种主题，以及 SearchView 展开/收起时的「更多」和其他菜单弹窗布局。

### 验证与边界

- `Verify Android Build` [run 48310784951](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48310784951) 在 PR head `916d9764dcceea0efb0791b44ea63fbda2947ae8` 上通过；包括 API 35 四主题 UI 插桩和展开搜索场景。该运行只验证 PR #176 的 head，不代表 preview.8 候选资产已构建。
- 真实设备验收尚未完成；CI 模拟器结果不代表真机验证。Root 真机矩阵与真实 mTLS 端到端联网也尚未实测。
- 版本码：`3.0.21-preview.8 / 2050`，预览 APK `versionCode=10258`，高于已发布 preview.7 的 `10257`；Root 模块码沿用 `2050`。管理器 APK 与 Root 模块须从同一 Release 成套下载。
- 候选构建：本升版 PR 合入 `main` 后，在其合并产生的精确 `main` SHA 上运行 `Preview Build`（`publish_release=false`）；将完整 40 位 SHA 写入 `approved_sha` 并核对其与该次 workflow 的 `GITHUB_SHA` 完全一致。候选资产与校验报告须来自同一 run；run ID、SHA 与 `SHA256SUMS` 文件 SHA-256 记录于审批载荷。不得沿用 PR #176 的合并 SHA `9254215fd5ce151100e0cd2643b5be7703105631`，因为该 SHA 不含 preview.8 元数据。
- 负责人批准前须逐项核对资产字节数与 SHA-256（包括 `SHA256SUMS` 文件自身）、APK 签名和证书、`module.prop` / `version.json` 版本、ZIP 完整性、`candidate-validation.json` 与 `candidate-size-budget.json`；APK + 普通 Root ZIP 不超过 26 MiB。

---

## 历史归档

### v3.0.21-preview.7 已发布说明

`3.0.21` 预览线第七版（2026-12-09，APK `10257` / 模块 `2050`）：升级官方 sing-box 至 `v1.15.0-alpha.17` 并精简「高级设置」（PR #173 / #174）。已发布 Release 的资产、SHA-256 与下载量记录见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上做稳定性与安全收尾，内核为 `v1.15.0-alpha.16`。已由 preview.7 取代；资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗与节点身份修复、流量按本地时区分日、扫码与 ZIP 导入修复。已由 preview.6 取代，Release 已按单预览策略清理（原链接现为 404）。

更早的预览（preview.4 及以前、`3.0.20` 线）只留索引，版本码与清理状态见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
