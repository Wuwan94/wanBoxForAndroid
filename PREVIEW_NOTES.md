# v3.0.23-preview.2 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 本说明是 `v3.0.23-preview.2` 的候选稿，发布资产、签名与校验和以精确提交上的候选构建和发布回读为准；发布前不会创建 tag 或 Release。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.2` / `PRE_VERSION_CODE=2057`，派生 APK `versionCode=10287`、Root 模块码 `2057`；严格高于已发布预览 `v3.0.23-preview.1`（APK `10281` / 模块 `2056`）与正式版 `v3.0.22`（APK `10275` / 模块 `2055`），满足 `tools/version_code.py --published-floor` 的 APK 与模块码双严格递增。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.6`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`），与 `v3.0.23-preview.1` 及正式版 `v3.0.22` 相同，本版不换内核。
- 内容：收录 preview.1 复审修复——[PR #247](https://github.com/Wuwan94/wanBoxForAndroid/pull/247)（Compose `ui-tooling-preview` 改为 `debugImplementation`，`@Preview` 移到 debug 源集，release 不再打包预览工具，新增契约测试）、[PR #249](https://github.com/Wuwan94/wanBoxForAndroid/pull/249)（旧明文 HTTP DNS 回退提示按槽位与地址去重，不再每次生成配置都弹；`http://user:pass@host/` 的 userinfo 不再被误判为显式端口；降级到不报 `moduleVersionCode` 的旧模块后不再沿用旧的高版本码）、[PR #248](https://github.com/Wuwan94/wanBoxForAndroid/pull/248)（TUN 回退提示写明 `v3.0.19` 是最后一个旧栈正式版，契约测试改为断言不变量而非写死版本号）。
- 依赖：[PR #250](https://github.com/Wuwan94/wanBoxForAndroid/pull/250)（声明版本对齐实际解析版本：coroutines `1.9.0`、core-ktx `1.19.0`、profileinstaller `1.4.0`，运行时解析不变）与 [PR #251](https://github.com/Wuwan94/wanBoxForAndroid/pull/251)（AndroidX 升级：fragment `1.9.2`、appcompat `1.8.0`、navigation `2.9.8`、preference `1.2.1`、work `2.12.0`；navigation 2.10.x 需 lifecycle 2.11，暂不升），并以 `tools/test_dependency_floor_contract.py` 守住声明版本下限。
- 文档：preview.1 发布后合入的 [PR #245](https://github.com/Wuwan94/wanBoxForAndroid/pull/245)（preview.1 发布证据与版本码地板回填）与 [PR #246](https://github.com/Wuwan94/wanBoxForAndroid/pull/246)（旧预览 `v3.0.22-preview.9` 清理墓碑与导航标记）同样包含在本版源码中。
- 发布流程：预览发布及文档回填核验完成后，旧预览 Release 与 tag 只经仓库单独的清理门控处理；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：WorkManager 升到 `2.12.0` 后其内部数据库可能随之升级，回退到 preview.1 或正式版 `v3.0.22` 时如遇后台任务异常，请清除应用数据或从备份恢复；AnyTLS 节点的 Kryo v3 回退说明同 preview.1。回退时请成套安装目标版本的 APK 与模块。
- 验证边界：Root 真机矩阵尚未执行；AndroidX 升级后的真机表现（设置页、导航、后台任务）、明文 DNS 回退提示去重与降级旧模块后的版本码显示均待真机验证；Kotlin/JVM 与插桩测试以 CI 为准。

---

## 历史归档

### v3.0.23-preview.1 已发布说明

`v3.0.23-preview.1`（2026-12-28 19:11 CST 发布，tag `64000127`，APK `10281` / 模块 `2056`）：正式版 `v3.0.22` 之后的首个预览，收录 v3.0.22 复审修复 PR #238–#241（libcore 初始化目录栈与 UI 测试稳定性、AnyTLS `client_metadata` 导入/持久化/生成、文档链接与回退提示、旧明文 HTTP DNS 安全回退与 LAN link-local 路由）以及 PR #242（MTU ComposeView 最小试点）、PR #243（Gradle 9.6.1 / AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00）；内核官方 `v1.15.0-beta.6`。资产 APK 6,819,563 B + 普通 Root 模块 20,663,034 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.22-preview.9 已发布说明

`v3.0.22-preview.9`（2026-12-25 18:21 CST 发布，tag `09792680`，APK `10274` / 模块 `2053`）：针对 preview.8 复审结论的修复预览（PR #230）——诊断包导出改用 `renameat2(RENAME_NOREPLACE)` 原子落位（不支持时 `O_EXCL` 回退），修复公共 Download 目录导出失败；APK ↔ Root 模块成套校验（`configProtocol=2` + `moduleVersionCode`），不配套 fail-closed；偏好事务 `endTransaction()` 异常时只回滚一次；应用内回退目标改为正式版 `v3.0.19`。内核由 `v1.15.0-beta.5` 升到官方 `v1.15.0-beta.6`（PR #231，pin `ad93cbc1`，兼容补丁重建为 `sing-box-beta6-wanbox-compat.patch`）。资产 APK 6,682,118 B + 普通 Root 模块 20,657,987 B = 27,340,105 B（26.07 MiB）：低于 30 MiB 硬门禁，**未达成** ≤26 MiB 目标。其后的复审修复 PR #235（`configProtocol` 缺省补 2、构建可追溯 `build` 段、诊断导出稳定错误码、目录 fsync 兼容 FUSE 等）未单独发预览，直接进入正式版 `v3.0.22`。Root 真机未测。


### v3.0.22-preview.8 已发布说明

`v3.0.22-preview.8`（2026-12-25 发布，tag `d37ff842`，APK `10268` / 模块 `2052`）：sing-box 上游全量跟进到 `v1.15.0-beta.5`（PR #221–#227），TUN 迁移到 sing-box 1.15 新 Go 协议栈（生成配置省略 `stack`），schema 对齐 beta.5、Go 1.27.5，并收录 preview.7 剩余修复（PR #219）与 D1/D3/D4 拍板项（PR #220）。资产 APK 6,680,843 B + 普通 Root 模块 20,657,387 B = 27,338,230 B（26.07 MiB）：低于 30 MiB 硬门禁，但**未达成** ≤26 MiB 目标。复审发现其模块码沿用 preview.6 的 `2052`、诊断包导出在公共 Download 目录失败等问题，由 v3.0.22-preview.9 候选修复。

### v3.0.22-preview.6 已发布说明

`v3.0.22-preview.6`（2026-12-22 发布，APK `10266` / 模块 `2052`）：精简清理（PR #209–#213），删除零引用资源、死代码、旧草稿与两个未使用依赖；内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.5 已发布说明

`v3.0.22-preview.5`（2026-12-22 发布，APK `10265` / 模块 `2052`）：前端大改版（PR #203 / #205 / #206），sing-box 内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.4 已发布说明

`v3.0.22-preview.4`（2026-12-21 发布，APK `10264` / 模块 `2052`）：sing-box 内核升级到 `v1.15.0-beta.4`（PR #201）。

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](docs/current-version.zh-CN.md)与[CHANGELOG](CHANGELOG.md)。
