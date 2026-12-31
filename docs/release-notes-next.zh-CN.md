# v3.0.23-preview.5 发行说明

**状态：已发布的稳定性预览版。** 本说明已随发布证据更新，发布资产、签名与校验和以精确提交上的候选构建和 [GitHub Release v3.0.23-preview.5](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.5) 回读为准。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.5` / `PRE_VERSION_CODE=2060`，派生 APK `versionCode=10305`、Root 模块码 `2060`；严格高于已发布预览 `v3.0.23-preview.4`（APK `10299` / 模块 `2059`）与正式版 `v3.0.22`（APK `10275` / 模块 `2055`），满足 `tools/version_code.py --published-floor` 的 APK 与模块码双严格递增。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.7`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `1914b7044e237153661c19205a4f9f9fc525354d`，补丁 `sing-box-beta7-wanbox-compat.patch`），与 `v3.0.23-preview.4` 相同，本版不换内核；`with_netbird` 与 tor 均保留。
- 本版性质：死代码清理预览，只删除零引用或未接线的代码与资源，不新增功能。
- 体积与 CI：[PR #267](https://github.com/Wuwan94/wanBoxForAndroid/pull/267)——`buildScript/size-verify.sh` 去掉从未生效的 `--tags-matrix` / `CORE_TAGS_OVERRIDE`，Root 模块改用 `bash build.sh` 构建，预算文案对齐 30 MiB 硬门禁；三条流水线里 libcore 的 `go test` 标签改为与 `libcore/build.sh` 默认 `CORE_TAGS` 一致，契约测试从 `build.sh` 读取标签。
- App 侧清理：[PR #270](https://github.com/Wuwan94/wanBoxForAndroid/pull/270)——删除零引用的类与成员（如 `ServiceButton`、`MarqueeTextView`、`Subnet` 及若干工具函数）、未用字符串 / 图标 / 颜色等资源、未用 import，以及未使用的 `activity-compose` 依赖。
- 核心侧清理：[PR #271](https://github.com/Wuwan94/wanBoxForAndroid/pull/271)——删除 libcore 中零引用的旧 `HTTPClient`（`http.go`，App 早已改用 OkHttp）及仅被它引用的 `ech`、`internal/bounded`，`upload_queue.go`、`crypto.go`、`io.go` 中的 `Unzip`、vendored xray `signal/pubsub`、恒为空操作的 `GoDebug` 等；App 侧对应的 `HTTPClient.tryProxyOutbound` 扩展一并删除。
- 链式详情：[PR #272](https://github.com/Wuwan94/wanBoxForAndroid/pull/272)——删除生产中从未接线的 `ChainDisplayHelper` 整组（含其测试与 15 个 `chain_detail_*` / `chain_hop_*` 字符串）；链式出站的配置生成（`ConfigBuilder`）不受影响。
- MTU 帮助：[PR #273](https://github.com/Wuwan94/wanBoxForAndroid/pull/273)——移除 Compose 试点（Compose 插件、BOM 与相关依赖、`MtuHelpCompose` 及其预览 / 测试），MTU 帮助对话框回退为试点前的普通 `TextView`，显示文本与弹出方式不变；CI 实测 release APK 约小 391 KB。
- 回填：preview.4 发布证据与版本码地板回填 [PR #266](https://github.com/Wuwan94/wanBoxForAndroid/pull/266)（地板 → APK `10299` / 模块 `2059`）。
- 发布流程：预览发布及文档回填核验完成后，旧预览 Release 与 tag 只经仓库单独的清理门控处理；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：本版无数据格式变化、不换内核；回退到 preview.4 或正式版 `v3.0.22` 时请成套安装目标版本的 APK 与模块，不要跨版本混用。
- 验证边界：Root 真机矩阵尚未执行；MTU 帮助对话框回退后的真机显示待验证；Kotlin/JVM 与插桩测试以 CI 为准。

---

## 历史归档

### v3.0.23-preview.4 已发布说明

`v3.0.23-preview.4`（2026-12-30 20:16 CST 发布，tag `e6b23f21`，APK `10299` / 模块 `2059`）：内核由 `v1.15.0-beta.6` 升级到官方 sing-box `v1.15.0-beta.7`（PR #260），接入 DNS 规则项 `ip_match_ptr`（PR #261）与 NetBird endpoint / DNS transport（PR #262，`with_netbird`，仅 `setup_key`），Root 主路径 DNS 凭据失败提示（PR #258），geo 资产钉版升到 `20261230035147`（PR #263），以及回填与工具修正 PR #257 / #259 / #264。资产 APK 6,852,410 B + 普通 Root 模块 22,114,833 B = 28,967,243 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.23-preview.3 已发布说明

`v3.0.23-preview.3`（2026-12-30 03:09 CST 发布，tag `1aee11c2`，APK `10293` / 模块 `2058`）：preview.2 复审修复 PR #254（DNS 地址含 userinfo 时失败关闭并脱敏提示、旧明文 HTTP DNS 回退提示按槽位观察与 HMAC 指纹去重、「更多」子菜单在输入法收起前不再同步打开、弹窗测试共享截止时间）；内核官方 `v1.15.0-beta.6`。资产 APK 6,850,463 B + 普通 Root 模块 20,663,044 B，低于 30 MiB 硬门禁。Root 真机未测。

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

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](./current-version.zh-CN.md)与[CHANGELOG](../CHANGELOG.md)。
