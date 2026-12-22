# v3.0.22-preview.6 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.5](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.5)。

本版是一轮精简清理，收录 [PR #209](https://github.com/Wuwan94/wanBoxForAndroid/pull/209)（文档与发布说明精简）、[PR #210](https://github.com/Wuwan94/wanBoxForAndroid/pull/210)（Phase 1 孤儿资源与零引用 Kotlin 文件清理）、[PR #211](https://github.com/Wuwan94/wanBoxForAndroid/pull/211)（Phase 2 Kotlin / Go 零引用死代码清理）、[PR #212](https://github.com/Wuwan94/wanBoxForAndroid/pull/212)（Phase 3 旧草稿与未用依赖清理）与 [PR #213](https://github.com/Wuwan94/wanBoxForAndroid/pull/213)（Phase 4 已确认删除项）。界面、代理与路由逻辑、65 个设置键和订阅数据都没有变；内核仍是 sing-box `v1.15.0-beta.4`，纯 Root 架构、包名与签名不变。

### 升级前先看

- **APK 与 Root 模块仍要成套安装，不要和 preview.5 混用。** APK `versionCode=10266`（高于 preview.5 的 `10265`），Root 模块码保持 `2052`，请从同一个 Release 页成套下载。
- 本版只做仓库与安装包瘦身，原有设置、节点与订阅数据原样保留，不需要重新配置。

### 这一版改了什么

- **界面资源瘦身**：删除 109 个零引用资源文件（layout / drawable / color selector / xml / raw）与 750 条孤儿 values 条目，并删除 11 个零引用 Kotlin 文件与 3 处死代码；界面布局与功能不变。
- **Kotlin / Go 死代码清理**：删除零引用 Kotlin helper / 常量、测试专用生产代码（`LiveLatencyOrder`、`NodeSearchMatcher` 及对应单测），以及 Go 侧 2 个整文件与 5 个零引用函数；协议、代理与路由行为不变。
- **仓内杂物精简**：清理 30 个无引用诊断脚本、过时 workflow 与配套工具、历史草稿 / 文档、`arch/` 与 `openspec/` 旧目录，并移除两个未使用依赖（`constraintlayout`、`ini4j`）。
- **文档收口**：README、PREVIEW_NOTES 与文档导航改为更简短的大白话说明，历史细节保留在版本对照与 CHANGELOG。

### 已知限制

- 未做 Root 真机全量验收；CI 的模拟器流程与截图不代表真机验收。

### 下载与校验

- 资产包含管理器 APK、Root 模块、带管理器的合一包、`SHA256SUMS` 与 `version.json`，安装前用 `SHA256SUMS` 校验；体积门禁 30 MiB（31,457,280 B）。
- 回退：换回正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19) 的 APK 与配套模块（模块码 `2044`）成套重装，不要跨版本混用。

---

## 历史归档

### v3.0.22-preview.5 已发布说明

`v3.0.22-preview.5`（2026-12-22 发布，APK `10265` / 模块 `2052`）：前端大改版（PR #203 / #205 / #206），sing-box 内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.4 已发布说明

`v3.0.22-preview.4`（2026-12-21 发布，APK `10264` / 模块 `2052`）：sing-box 内核升级到 `v1.15.0-beta.4`（PR #201）。

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](./current-version.zh-CN.md)与[CHANGELOG](../CHANGELOG.md)。
