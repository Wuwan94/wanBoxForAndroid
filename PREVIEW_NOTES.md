# v3.0.23-preview.3 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 本说明是 `v3.0.23-preview.3` 的候选稿，发布资产、签名与校验和以精确提交上的候选构建和发布回读为准；发布前不会创建 tag 或 Release。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.3` / `PRE_VERSION_CODE=2058`，派生 APK `versionCode=10293`、Root 模块码 `2058`；严格高于已发布预览 `v3.0.23-preview.2`（APK `10287` / 模块 `2057`）与正式版 `v3.0.22`（APK `10275` / 模块 `2055`），满足 `tools/version_code.py --published-floor` 的 APK 与模块码双严格递增。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.6`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`），与 `v3.0.23-preview.2` 及正式版 `v3.0.22` 相同，本版不换内核。
- 主线内核：本版发布之后，主线 `main` 内核已升级为官方 sing-box `v1.15.0-beta.7`（pin `1914b7044e237153661c19205a4f9f9fc525354d`，补丁 `sing-box-beta7-wanbox-compat.patch`），下一预览候选将使用该内核（`nb4a.properties` 的 `SINGBOX_VERSION=v1.15.0-beta.7`）；本版已发布构建仍为 `v1.15.0-beta.6`，不随主线改变。
- 内容：收录 preview.2 复审修复 [PR #254](https://github.com/Wuwan94/wanBoxForAndroid/pull/254)——DNS 地址（如 `https://user:pass@host/dns-query`）带 userinfo 时失败关闭：不生成该 DNS 服务器并给出脱敏提示，凭据不会写进配置或日志；旧明文 HTTP DNS 回退提示脱敏，改为每次构建按槽位观察（设置改回正常即清除状态，再改回旧地址会重新提醒），订阅解析器按整体集合指纹只汇总一条提醒，去重状态最多保存 3 个 HMAC 指纹；DNS 地址规范化与服务器选项构建移出 `buildConfig`。
- 界面：节点页工具栏「更多」是子菜单项，AppCompat 会在点击回调后同步打开子菜单，原输入法闸门挡不住，输入法未收起时弹窗会被压进缩小区域并盖住工具栏；现于点按时决策并在输入法收起前抑制同步打开。`NodeToolbarPopupLayoutTest` 的弹窗等待改用单一共享截止时间。
- 发布流程：预览发布及文档回填核验完成后，旧预览 Release 与 tag 只经仓库单独的清理门控处理；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：本版无数据格式变化；含 userinfo 的 DNS 地址在本版会被拒绝，请改用不含凭据的地址。回退到 preview.2 或正式版 `v3.0.22` 时请成套安装目标版本的 APK 与模块；WorkManager 与 AnyTLS 的回退说明同 preview.2。
- 验证边界：Root 真机矩阵尚未执行；DNS 提醒在真机上的出现与去重时机、输入法弹出时「更多」菜单的真机表现均待真机验证；Kotlin/JVM 与插桩测试以 CI 为准。

---

## 历史归档

### v3.0.23-preview.2 已发布说明

`v3.0.23-preview.2`（2026-12-29 02:03 CST 发布，tag `61bda66f`，APK `10287` / 模块 `2057`）：preview.1 复审修复 PR #247/#248/#249（ui-tooling-preview 仅 debug、明文 DNS 回退提示去重与 userinfo 端口误判、降级旧模块版本码滞留、TUN 回退提示不变量契约）与依赖对齐/升级 PR #250/#251（coroutines 1.9.0、core-ktx 1.19.0、fragment 1.9.2、appcompat 1.8.0、navigation 2.9.8、preference 1.2.1、work 2.12.0）；内核官方 `v1.15.0-beta.6`。资产 APK 6,846,719 B + 普通 Root 模块 20,663,041 B，低于 30 MiB 硬门禁。Root 真机未测。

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
