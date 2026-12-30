# v3.0.23-preview.4 发行说明

**状态：已发布的稳定性预览版。** 本说明已随发布证据更新，发布资产、签名与校验和以精确提交上的候选构建和 [GitHub Release v3.0.23-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.4) 回读为准。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.4` / `PRE_VERSION_CODE=2059`，派生 APK `versionCode=10299`、Root 模块码 `2059`；严格高于已发布预览 `v3.0.23-preview.3`（APK `10293` / 模块 `2058`）与正式版 `v3.0.22`（APK `10275` / 模块 `2055`），满足 `tools/version_code.py --published-floor` 的 APK 与模块码双严格递增。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.7`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `1914b7044e237153661c19205a4f9f9fc525354d`，补丁 `sing-box-beta7-wanbox-compat.patch`），由 `v3.0.23-preview.3` 与正式版 `v3.0.22` 的 `v1.15.0-beta.6` 升级（[PR #260](https://github.com/Wuwan94/wanBoxForAndroid/pull/260)）：`SING_BOX_REPO` 仍为官方仓库，兼容补丁按 beta.7 重建并保留 pin / origin / `git apply --check` / 路径白名单校验，libcore 对齐 beta.7 依赖与 `PlatformInterface`。
- DNS 规则：[PR #261](https://github.com/Wuwan94/wanBoxForAndroid/pull/261)——接入 beta.7 新 DNS 规则项 `ip_match_ptr`：PTR 查询把 `*.in-addr.arpa` / `*.ip6.arpa` 反解成 IP，再去匹配 `ip_cidr` / `ip_is_private` / `ip_accept_any`；App 侧 DNS 规则 POJO 支持该字段与 IP 类条件，并加入与内核一致的互斥校验（不可与 `match_response`、`rule_set_ip_cidr_match_source` 同用）。生成器不主动写入，自定义配置里的 `ip_match_ptr` 原样交给内核。
- NetBird：[PR #262](https://github.com/Wuwan94/wanBoxForAndroid/pull/262)——内核默认构建加入 `with_netbird`，支持 beta.7 新增的 NetBird endpoint 与 NetBird DNS transport；App 侧补 `Endpoint_NetBirdOptions` 与 DNS 服务器 `endpoint` / `accept_default_resolvers` / `accept_search_domain` 字段（序列化键与内核一致）。本版只支持以 `setup_key` 或已保存的 NetBird 状态接入（写在自定义配置里），**不支持交互式登录**（留待后续版本）。普通 Root 模块 ZIP 因此增大约 1.47 MB，APK + 普通 Root 模块合计仍低于 30 MiB 硬门禁。
- Root 错误提示：[PR #258](https://github.com/Wuwan94/wanBoxForAndroid/pull/258)——Root 主路径（模块启动/重载）遇到 DNS 地址带 `user:pass@` 而失败关闭时，错误信息先识别 `UnsupportedDnsCredentialsException`，显示「DNS 地址含凭据，不受支持」及脱敏后的原因（凭据以 `***` 代替），不再只显示笼统的模块错误。
- 规则资源：[PR #263](https://github.com/Wuwan94/wanBoxForAndroid/pull/263)——上游 `SagerNet/sing-geosite` 删除了原钉定的 `20261216034132` release，geo 资产钉版升到 `20261230035147`（`geo-assets.lock.json` 同步 SHA-256），构建不再因 404 失败。
- 回填与工具：preview.3 发布证据与版本码地板回填 [PR #257](https://github.com/Wuwan94/wanBoxForAndroid/pull/257)（地板 → APK `10293` / 模块 `2058`）；回填工具与 README / 发行说明模板对齐 [PR #259](https://github.com/Wuwan94/wanBoxForAndroid/pull/259)；回填工具按发布证据中模块 `package-manifest.json` 的 `build.singBoxVersion` 改写检查器的已发布内核常量 [PR #264](https://github.com/Wuwan94/wanBoxForAndroid/pull/264)，换内核的预览发布后回填不再被检查器 7b 拦下。
- 发布流程：预览发布及文档回填核验完成后，旧预览 Release 与 tag 只经仓库单独的清理门控处理；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：本版换内核（beta.6 → beta.7），回退到 preview.3 或正式版 `v3.0.22` 时请成套安装目标版本的 APK 与模块，不要跨版本混用；含 userinfo 的 DNS 地址仍被拒绝，请改用不含凭据的地址。
- 验证边界：Root 真机矩阵尚未执行；beta.7 内核、NetBird 接入与 `ip_match_ptr` 规则在真机上的表现，以及 Root 主路径 DNS 凭据提示的真机表现均待验证；Kotlin/JVM 与插桩测试以 CI 为准。

---

## 历史归档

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
