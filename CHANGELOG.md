# wanBoxForAndroid 更新日志

> 维护范围：下列 wanBox 3.0.x 条目按各自 GitHub Release 汇总；详细回归覆盖与兼容/升级信息请见对应版本页面。发布状态以 GitHub Releases 中实际存在的 tag 和资产为准，源码元数据本身不构成已发布证据，边界见 [版本对照](docs/current-version.zh-CN.md)。更早条目保留为历史记录；预览渠道的旧版清理策略不适用于正式版。项目起源与当前定位见 [README](README.md)。

## wanBox 3.0.x 发布记录

### v3.0.23-preview.6（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.6:begin -->
- 发布：[GitHub Release v3.0.23-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.6) 由 `Preview Build` [run `52990709363`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52990709363) 于 Thu 2026-12-31 11:28 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `3a6294d928719f91f0e175b798f8884368be4b1c`。四件套：APK `6493593` B / `400f5149…7679be0f`、普通 Root ZIP `22113790` B / `7804ddc0…1bf5fc07`、合一 ZIP `27931759` B / `e8a2b45f…0e68f872`、`SHA256SUMS` `412` B / `264f86f2…b880bf70`。APK + 普通模块合计 `28607383` B（27.28 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.6:end -->
- 内容：`PRE_VERSION_NAME=3.0.23-preview.6` / `PRE_VERSION_CODE=2061`，派生 APK `versionCode=10311`、Root 模块码 `2061`；内核为官方 sing-box `v1.15.0-beta.7`（不变，未升 beta.8）。
- 内容：管理器 UI 全面重设计 [PR #276](https://github.com/Wuwan94/wanBoxForAndroid/pull/276)——五栏带标签导航（概览／节点／订阅／规则／设置，≥600dp 导航轨）；概览状态带 + 全宽主操作；节点默认单列密集行、切换以模块确认为准、「上次测速／已过期」；订阅行内上次更新结果与链接摘要掩码；规则页头摘要、优先级序号与本地搜索；设置诊断分层卡；危险操作确认文案（`DangerConfirm`）；数据库 Room 11→12 新增 `ProxyEntity.lastTestedAt`（显式幂等迁移，无降级迁移）；修复主题切换重建后节点分组页停在两页之间。
- 验证边界：Root 真机、平板、TalkBack 与性能均未验证；Kotlin/JVM 与插桩测试以 CI 为准。降级到 preview.5 及更早版本前须先导出备份（数据库 schema 12 不可降级）。

### v3.0.23-preview.5（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.5:begin -->
- 发布：[GitHub Release v3.0.23-preview.5](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.5) 由 `Preview Build` [run `52926823055`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52926823055) 于 Thu 2026-12-31 3:53 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `524311b190067a3cdb0b94b6940e80037236f0f6`。四件套：APK `6458617` B / `e1d1a215…22fa8246`、普通 Root ZIP `22113791` B / `da6f40a8…5aea724c`、合一 ZIP `27913429` B / `3725f27e…0b945e2e`、`SHA256SUMS` `412` B / `b13e14d6…e69b221f`。APK + 普通模块合计 `28572408` B（27.25 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.5:end -->
- 内容：`PRE_VERSION_NAME=3.0.23-preview.5` / `PRE_VERSION_CODE=2060`，派生 APK `versionCode=10305`、Root 模块码 `2060`；内核为官方 sing-box `v1.15.0-beta.7`（不变）。
- 内容：死代码清理——[PR #267](https://github.com/Wuwan94/wanBoxForAndroid/pull/267)（`size-verify.sh` 体积账本修正，CI 的 libcore `go test` 标签对齐发布 `CORE_TAGS`）；[PR #270](https://github.com/Wuwan94/wanBoxForAndroid/pull/270)（App 侧零引用代码、未用资源与 import 删除）；[PR #271](https://github.com/Wuwan94/wanBoxForAndroid/pull/271)（核心侧零引用代码删除：旧 `HTTPClient` / `ech` / `bounded`、`upload_queue`、`crypto`、`Unzip`、vendored `pubsub` 等）；[PR #272](https://github.com/Wuwan94/wanBoxForAndroid/pull/272)（删除未接线的 `ChainDisplayHelper` 整组）；[PR #273](https://github.com/Wuwan94/wanBoxForAndroid/pull/273)（移除 Compose 试点，MTU 帮助回退普通 `TextView`，release APK 约小 390 KB）；preview.4 发布回填 [PR #266](https://github.com/Wuwan94/wanBoxForAndroid/pull/266)。
- 验证边界：Root 真机矩阵、MTU 帮助对话框回退后的真机显示均未验证；Kotlin/JVM 与插桩测试以 CI 为准。

### v3.0.23-preview.4（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.4:begin -->
- 发布：[GitHub Release v3.0.23-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.4) 由 `Preview Build` [run `52748046282`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52748046282) 于 Wed 2026-12-30 8:16 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `e6b23f21abd62ecbdc7f39394d41d23685cd6220`。四件套：APK `6852410` B / `e224f717…6352e4fe`、普通 Root ZIP `22114833` B / `8021f075…5fff9997`、合一 ZIP `28291445` B / `6c4d8f32…593e8ec3`、`SHA256SUMS` `412` B / `78320c5e…8a2ca700`。APK + 普通模块合计 `28967243` B（27.63 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.4:end -->
- 内容：`PRE_VERSION_NAME=3.0.23-preview.4` / `PRE_VERSION_CODE=2059`，派生 APK `versionCode=10299`、Root 模块码 `2059`；构建内核以 `nb4a.properties` 的 `SINGBOX_VERSION` 为准。
- 内核：[PR #260](https://github.com/Wuwan94/wanBoxForAndroid/pull/260) 升级官方 sing-box `v1.15.0-beta.7`（pin `1914b704`，兼容补丁按 beta.7 重建）；[PR #261](https://github.com/Wuwan94/wanBoxForAndroid/pull/261) 接入 DNS 规则项 `ip_match_ptr`（PTR 反解后按 IP 规则匹配，App 侧互斥校验与内核一致）；[PR #262](https://github.com/Wuwan94/wanBoxForAndroid/pull/262) 默认构建加入 `with_netbird`（NetBird endpoint 与 DNS transport，仅 `setup_key` / 已保存状态接入，不含交互式登录）。
- 内容：[PR #258](https://github.com/Wuwan94/wanBoxForAndroid/pull/258)（Root 主路径遇到 DNS 地址含凭据而失败关闭时，显示 `dns_credentials_unsupported` 与脱敏原因，不再只显示笼统错误）；[PR #263](https://github.com/Wuwan94/wanBoxForAndroid/pull/263)（上游 sing-geosite 删除旧 release 后，geo 资产钉版升到 `20261230035147` 并更新 SHA-256）；preview.3 发布回填 [PR #257](https://github.com/Wuwan94/wanBoxForAndroid/pull/257)、回填工具模板对齐 [PR #259](https://github.com/Wuwan94/wanBoxForAndroid/pull/259) 与回填工具按发布证据改写已发布内核常量 [PR #264](https://github.com/Wuwan94/wanBoxForAndroid/pull/264)。
- 验证边界：Root 真机矩阵、beta.7 内核 / NetBird / `ip_match_ptr` 的真机表现、Root 主路径 DNS 凭据提示的真机表现均未验证；Kotlin/JVM 与插桩测试以 CI 为准。

### v3.0.23-preview.3（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.3:begin -->
- 发布：[GitHub Release v3.0.23-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3) 由 `Preview Build` [run `52593242470`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52593242470) 于 Wed 2026-12-30 3:09 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `1aee11c207dcceda25dff4f5e34e2e69889e5182`。四件套：APK `6850463` B / `f1a4b749…fb9f2ce7`、普通 Root ZIP `20663044` B / `2488ff51…222c9f56`、合一 ZIP `26832736` B / `f383ca5f…e55fcae1`、`SHA256SUMS` `412` B / `c4c096e3…215c0c2c`。APK + 普通模块合计 `27513507` B（26.24 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.3:end -->
- 内容：收录 [PR #254](https://github.com/Wuwan94/wanBoxForAndroid/pull/254)（preview.2 复审修复）：DNS 地址带 `user:password@` 时失败关闭并给出脱敏提示（不再把凭据写进配置）；旧明文 HTTP DNS 回退提示脱敏，按每次构建观察各槽位、订阅解析器按整体集合汇总一条，去重状态限 3 个 HMAC 指纹；节点页「更多」子菜单在输入法收起前不再同步打开，修复弹窗盖住工具栏；`NodeToolbarPopupLayoutTest` 改用单一共享截止时间。
- 验证边界：Root 真机矩阵、DNS 提醒在真机上的出现与去重时机、输入法弹出时「更多」菜单的真机表现均未验证；Kotlin/JVM 与插桩测试以 CI 为准。

### v3.0.23-preview.2（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.2:begin -->
- 发布：GitHub Release `v3.0.23-preview.2`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `52353738260`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52353738260) 于 Tue 2026-12-29 2:03 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `61bda66feb4a715aaea5d5e681447c0479379f4f`。四件套：APK `6846719` B / `979dc8b5…2ed97fa1`、普通 Root ZIP `20663041` B / `085f3dbd…b1f0906f`、合一 ZIP `26827500` B / `d07218d9…d7b1a2ae`、`SHA256SUMS` `412` B / `5fbe1821…741d7c2a`。APK + 普通模块合计 `27509760` B（26.24 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.2:end -->
- 内容：`PRE_VERSION_NAME=3.0.23-preview.2` / `PRE_VERSION_CODE=2057`，派生 APK `versionCode=10287`、Root 模块码 `2057`；内核为官方 sing-box `v1.15.0-beta.6`（不变）。发布资产、签名、版本码、SHA-256 与 30 MiB 门禁已在候选构建及发布回读中核验，详见上方发布证据。
- 内容：收录 [PR #247](https://github.com/Wuwan94/wanBoxForAndroid/pull/247)（ui-tooling-preview 仅 debug 依赖）、[PR #249](https://github.com/Wuwan94/wanBoxForAndroid/pull/249)（明文 DNS 回退提示去重、userinfo 端口误判、降级旧模块版本码滞留）、[PR #248](https://github.com/Wuwan94/wanBoxForAndroid/pull/248)（TUN 回退提示与不变量契约测试）、[PR #250](https://github.com/Wuwan94/wanBoxForAndroid/pull/250)（依赖声明版本对齐实际解析版本）、[PR #251](https://github.com/Wuwan94/wanBoxForAndroid/pull/251)（AndroidX fragment 1.9.2 / appcompat 1.8.0 / navigation 2.9.8 / preference 1.2.1 / work 2.12.0）；以及 preview.1 之后的文档回填 [PR #245](https://github.com/Wuwan94/wanBoxForAndroid/pull/245) 与清理墓碑 [PR #246](https://github.com/Wuwan94/wanBoxForAndroid/pull/246)。
- 验证边界：Root 真机矩阵、AndroidX 升级后的真机表现与回退到旧版时的 WorkManager 数据库兼容均未验证；Kotlin/JVM 与插桩测试以 CI 为准。

### v3.0.23-preview.1（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.23-preview.1:begin -->
- 发布：GitHub Release `v3.0.23-preview.1`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `52282740138`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52282740138) 于 Mon 2026-12-28 7:11 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `640001273370770726668f300cb435eaf8996b4b`。四件套：APK `6819563` B / `658c7fb7…e7e97663`、普通 Root ZIP `20663034` B / `f1494e2f…95d025af`、合一 ZIP `26802845` B / `f4bc5b03…00b9b2d6`、`SHA256SUMS` `412` B / `9b5c064e…8373f785`。APK + 普通模块合计 `27482597` B（26.21 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.23-preview.1:end -->
- 内容：`PRE_VERSION_NAME=3.0.23-preview.1` / `PRE_VERSION_CODE=2056`，派生 APK `versionCode=10281`、Root 模块码 `2056`；内核为官方 sing-box `v1.15.0-beta.6`。发布资产、签名、版本码、SHA-256 与 30 MiB 门禁已在候选构建及发布回读中核验，详见上方发布证据。
- 内容：收录 [PR #238](https://github.com/Wuwan94/wanBoxForAndroid/pull/238)（libcore 初始化目录栈修复与 UI 测试稳定性）、[PR #239](https://github.com/Wuwan94/wanBoxForAndroid/pull/239)（AnyTLS `client_metadata` 导入、持久化与生成）、[PR #240](https://github.com/Wuwan94/wanBoxForAndroid/pull/240)（文档链接、资产口径、错误文案与回退提示）、[PR #241](https://github.com/Wuwan94/wanBoxForAndroid/pull/241)（旧明文 HTTP DNS 安全回退、LAN link-local 路由与 `moduleVersionFlow` 展示）；同时包含正式版 `v3.0.22` 之后已合入的 [PR #242](https://github.com/Wuwan94/wanBoxForAndroid/pull/242)（MTU ComposeView 最小试点）与 [PR #243](https://github.com/Wuwan94/wanBoxForAndroid/pull/243)（Gradle 9.6.1 / AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00）。旧预览 Release 与 tag 在发布及文档回填核验后按仓库门控清理；正式版不受影响。
- 验证边界：Root 真机矩阵、要求 `mihomo` client metadata 的真实 AnyTLS 服务端握手、Root 模块加载含该字段的配置均未验证；Kotlin/JVM 与插桩测试以 CI 为准。

### v3.0.22（正式版）

- **晋升说明**：3.0.22 由预览线晋升为正式版，把 `v3.0.19` 之后的全部预览成果（`v3.0.20-preview.1`–`.4`、`v3.0.21-preview.1`–`.9`、`v3.0.22-preview.1`–`.9`，preview.7 从未发布）与 preview.9 之后的复审修复 PR #235 收进一个版本——内核由 `reF1nd v1.15.0-alpha.13` 换为官方 sing-box `v1.15.0-beta.6`（加仓库内兼容补丁）、TUN 迁移到 sing-box 1.15 新 Go 协议栈、Go 1.27.5、OwnBox 五专题同步（AmneziaWG、路由匹配与拓扑、出口诊断、工具箱）、前端大改版与设置 IA 重组、策略组统计与防假死、订阅拉取安全加固、APK ↔ Root 模块成套校验、诊断包原子导出与构建可追溯 `build` 段，以及多轮复审修复与精简清理。详见 `RELEASE_NOTES.md`。
- 版本映射为 Root 模块码 `2055`、APK `versionCode=10275`（`VERSION_CODE=2055` × 5），严格高于已发布预览 `v3.0.22-preview.9`（`10274 / 2053`）与 `v3.0.19`（`10220 / 2044`），同包名同签名可覆盖安装；`PRE_VERSION_NAME=3.0.23-preview.1` / `PRE_VERSION_CODE=2056` 仅为下一预览线占位。发布走 `release.yml` 两阶段（候选 `publish_release=false` → 核对 `SHA256SUMS` → 正式 `publish_release=true` 带 `candidate_run_id` 与 `expected_checksums_sha256`），正式版不触发旧预览清理。
- 发布：[GitHub Release v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22) 由 `Release Build` [run `51912086923`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51912086923) 于 2026-12-26 15:15 CST 发布（候选 run `51909604008`）；tag 与 `APPROVED_SHA` 同为 `059302e3`。四件套：APK `6684307` B / `df662fdf…b160dcd`、普通 Root ZIP `20663026` B / `b00f185b…030ef7b`、合一 ZIP `26625676` B / `fc22fc21…3e3c2c59`、`SHA256SUMS` `394` B / `e2527e8c…abf4e16`。APK + 普通模块合计 `27347333` B（26.08 MiB），低于 30 MiB 上限 `31457280` B。
- 验证边界：Root 真机矩阵未执行；beta.6 WebSocket Origin 校验下的 WebUI / Clash API、新 Go TUN 栈吞吐与长稳、诊断包在真机公共 Download 目录导出均待真机实测。

### v3.0.22-preview.9（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.9:begin -->
- 发布：GitHub Release `v3.0.22-preview.9`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `51769714766`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51769714766) 于 Fri 2026-12-25 6:21 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `0979268095548583206110d4d91ad1353976d1db`。四件套：APK `6682118` B / `f6678402…a2cfbc04`、普通 Root ZIP `20657987` B / `de8b779f…9bb65fc7`、合一 ZIP `26618631` B / `8ca48eaf…06a4e141`、`SHA256SUMS` `412` B / `e237e5f5…701352a9`。APK + 普通模块合计 `27340105` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.9:end -->
- 内容：针对 preview.8 复审结论的修复（[#230](https://github.com/Wuwan94/wanBoxForAndroid/pull/230)）：诊断包导出改用 `renameat2(RENAME_NOREPLACE)` 原子落位（不支持时 `O_EXCL` 回退），修复公共 Download 下导出失败；APK 与 Root 模块成套校验（`configProtocol=2` + 模块码），不配套时明确阻断；偏好事务 `endTransaction()` 异常时只回滚一次；应用内回退目标改为正式版 `v3.0.19`。内核由 `v1.15.0-beta.5` 升到官方 `v1.15.0-beta.6`（[#231](https://github.com/Wuwan94/wanBoxForAndroid/pull/231)，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`，兼容补丁重建为 `sing-box-beta6-wanbox-compat.patch`，option schema 与 libbox 绑定无字段变化）。
- 状态：`PRE_VERSION_NAME=3.0.22-preview.9` / `PRE_VERSION_CODE=2053`，派生 APK `versionCode=10274`、Root 模块码 `2053`；新 APK 必须搭配本版 Root 模块。
- 验证边界：Root 真机未测；beta.6 收紧 WebSocket Origin 校验，WebUI / Clash API 连接与诊断包在真机 `/storage/emulated/0/Download` 导出待真机实测。

### v3.0.22-preview.8（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.8:begin -->
- 发布：GitHub Release `v3.0.22-preview.8`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `51678016396`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51678016396) 于 Fri 2026-12-25 6:25 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `d37ff842b2fbae0f71f62d5ed434ff22d1b665d8`。四件套：APK `6680843` B / `5b1f4161…349cf370`、普通 Root ZIP `20657387` B / `fbd29bbd…0fa7da52`、合一 ZIP `26618488` B / `865ac0b0…13b80f81`、`SHA256SUMS` `412` B / `a3c4ddf3…6cdb4114`。APK + 普通模块合计 `27338230` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.8:end -->
- 内容：sing-box 升级到 `v1.15.0-beta.5`（pin `ec013e24c229f04e61fe99d8e93d50af51798e98`），重建仓库兼容补丁并适配 libcore；TUN 迁移到 sing-box 1.15 新 Go 协议栈（生成配置省略已弃用的 `stack` 字段）；配置 schema 与管理器生成侧对齐 beta.5；Go 工具链升到 1.27.5 并复核接口/协议契约。
- 状态：上游跟进 PR [#223](https://github.com/Wuwan94/wanBoxForAndroid/pull/223)、[#224](https://github.com/Wuwan94/wanBoxForAndroid/pull/224)、[#225](https://github.com/Wuwan94/wanBoxForAndroid/pull/225)、[#226](https://github.com/Wuwan94/wanBoxForAndroid/pull/226)、[#227](https://github.com/Wuwan94/wanBoxForAndroid/pull/227) 与 preview.7 剩余修复 PR #219、拍板项 PR #220（D1/D3/D4）均已合入 `main`；`PRE_VERSION_NAME=3.0.22-preview.8` / `PRE_VERSION_CODE=2052`，派生 APK `versionCode=10268`、Root 模块码 `2052`。
- 内容：另含 Root 模块守护规则残留清理、订阅事务内重算与并发保护、偏好设置事务缓存提交后发布、SQLite 连接池死锁修复、诊断包落盘与卸载回收加固、CI 连接测试防挂起与模拟器 ANR 清理，以及「入口旁路 / 内核路由直连」文案区分与 `test_pack.py` 结构化 shell token 删除守卫。
- 验证边界：Root 真机未测；CI 构建、单测与模拟器结果不代表真机签核，TUN 新 Go 栈未做真机性能测量。

### v3.0.22-preview.6（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.6:begin -->
- 发布：GitHub Release `v3.0.22-preview.6`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `51054909384`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51054909384) 于 Tue 2026-12-22 8:15 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `8dc83b2113f7f941713afb6632634f5a62594751`。四件套：APK `6671765` B / `67c285ef…dc42640b`、普通 Root ZIP `20520039` B / `c7888d07…7ee27cc2`、合一 ZIP `26467984` B / `f597a454…243f880d`、`SHA256SUMS` `412` B / `521f8698…454f245e`。APK + 普通模块合计 `27191804` B（25.93 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.6:end -->
- 状态：精简清理 PR [#209](https://github.com/Wuwan94/wanBoxForAndroid/pull/209)（文档与发布说明精简）、[#210](https://github.com/Wuwan94/wanBoxForAndroid/pull/210)（Phase 1 孤儿资源与零引用 Kotlin 文件清理）、[#211](https://github.com/Wuwan94/wanBoxForAndroid/pull/211)（Phase 2 Kotlin / Go 零引用死代码清理）、[#212](https://github.com/Wuwan94/wanBoxForAndroid/pull/212)（Phase 3 旧草稿与未用依赖清理）、[#213](https://github.com/Wuwan94/wanBoxForAndroid/pull/213)（Phase 4 已确认删除项）已分别以合并提交 `b8178379e29de7f02ad8a0be3034ee0914e1b951`、`957b530d1372bb9a3e804e55cff2b3b079ce93c1`、`52b3505fabdf8c1438fb43ff02199b68f89630e4`、`5a0a69e5ca2ec6da4e45fd8830533cd2b23e6d08`、`29cb2b6680cd0a1bd279ee2963554641c5b338e5` 合入 `main`；本候选版本/文档变更待合入。`PRE_VERSION_NAME=3.0.22-preview.6` / `PRE_VERSION_CODE=2052`，派生 APK `versionCode=10266`、Root 模块码 `2052`；高于已发布 preview.5 的 APK `10265`，模块码相同。tag 与 GitHub Release 均尚未创建。
- 内容：删除 109 个零引用资源文件、750 条 values 孤儿条目、11 个零引用 Kotlin 文件与测试专用生产代码（`LiveLatencyOrder`、`NodeSearchMatcher` 及对应单测）、Kotlin / Go 零引用 helper 与函数（含 Go 2 个整文件与 5 个函数）、无引用诊断脚本、过时 workflow / 文档 / `arch/` 与 `openspec/` 旧目录，以及 `constraintlayout`、`ini4j` 两个未使用依赖；README 与发布说明精简。界面、代理逻辑、65 个设置键与数据格式未动，内核仍为 `v1.15.0-beta.4`。
- 验证边界：Root 真机未测。本候选合入 `main` 后须在精确合并 SHA 上运行 `Preview Build`（`publish_release=false`），核对资产、签名、版本码、SHA-256 和 30 MiB 门禁后再发布。

### v3.0.22-preview.5（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.5:begin -->
- 发布：GitHub Release `v3.0.22-preview.5`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `50945890015`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50945890015) 于 Tue 2026-12-22 9:34 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `38cb307a7bd20df7e81173c2b4ea893033296719`。四件套：APK `6818547` B / `249f96a7…2e584a42`、普通 Root ZIP `20519984` B / `3c55c2b4…e926a984`、合一 ZIP `26569309` B / `6558e800…57de952d`、`SHA256SUMS` `412` B / `8ba6b38f…a9ff3a84`。APK + 普通模块合计 `27338531` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.5:end -->
- 状态：前端改版 [PR #203](https://github.com/Wuwan94/wanBoxForAndroid/pull/203)、[PR #205](https://github.com/Wuwan94/wanBoxForAndroid/pull/205)、[PR #206](https://github.com/Wuwan94/wanBoxForAndroid/pull/206) 已分别以合并提交 `c2e183f466ad6db63bf89255ecc124f474a378f6`、`f12d9c745861167c234d558efab69f65efc1e624`、`d04842f3e1940f124764495169dca373e3b4e268` 合入 `main`；本候选版本/文档变更待合入。`PRE_VERSION_NAME=3.0.22-preview.5` / `PRE_VERSION_CODE=2052`，派生 APK `versionCode=10265`、Root 模块码 `2052`；高于已发布 preview.4 的 APK `10264`，模块码相同且模块未改动。tag 与 GitHub Release 均尚未创建。
- 内容：设计系统底座（语义色 / 字体层级 / 卡片按钮 / Preference 主题 / 图标统一）、设置页 IA 重组（8 个分区 / 新首页 4 张卡片 / 折叠分组 / 三处缺陷修复：`NetworkRulesActivity` 注册与标题栏、文档过时文案、瘦管理器测速设置隐藏）、主页面视觉升级与设置搜索、i18n 与无障碍收尾（48dp 触控目标、默认英文 + 中文补齐）。内核仍为 `v1.15.0-beta.4`，代理逻辑、65 个设置键与数据格式未动。
- 验证边界：Root 真机未测。本候选合入 `main` 后须在精确合并 SHA 上运行 `Preview Build`（`publish_release=false`），核对资产、签名、版本码、SHA-256 和 30 MiB 门禁后再发布。

### v3.0.22-preview.4（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.4:begin -->
- 发布：GitHub Release `v3.0.22-preview.4`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `50782643955`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50782643955) 于 Mon 2026-12-21 6:41 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `6eb019856320881fac8fd065b6c7499e47738ce3`。四件套：APK `6777081` B / `10180406…ed5ff939`、普通 Root ZIP `20519971` B / `874ab7a5…dfc7f7d0`、合一 ZIP `26544149` B / `59a6c1a5…0ef7d523`、`SHA256SUMS` `412` B / `33e2e028…9080204c`。APK + 普通模块合计 `27297052` B（26.03 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.4:end -->
- 状态：内核升级 [PR #201](https://github.com/Wuwan94/wanBoxForAndroid/pull/201) 已于 `dd3b34d82c5d653f8c428efbf30658e3039badef` 合入 `main`；本候选版本/文档变更待合入。`PRE_VERSION_NAME=3.0.22-preview.4` / `PRE_VERSION_CODE=2052`，派生 APK `versionCode=10264`、Root 模块码 `2052`；高于已发布 preview.3 的 APK `10263`，模块码相同但内容更新（新内核）。tag 与 GitHub Release 均尚未创建。
- 内容：sing-box 内核由官方 `v1.15.0-beta.1` 升级到 `v1.15.0-beta.4`（pin commit `cabe4b2386ce26fac20e9309bc1e59d45e84170d`），兼容补丁重建（379 文件，约 1.7 MB），适配 beta.2～beta.4 接口与配置变更；管理器配置生成同步适配。纯 Root 架构不变。
- 验证边界：Root 真机未测。本候选合入 `main` 后须在精确合并 SHA 上运行 `Preview Build`（`publish_release=false`），核对资产、签名、版本码、SHA-256 和 30 MiB 门禁；公开发布等待用户确认。

### v3.0.22-preview.3（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.3:begin -->
- 发布：GitHub Release `v3.0.22-preview.3`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `50735150781`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50735150781) 于 Mon 2026-12-21 1:26 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `408e2701ba94c2bfc33d6d3fcbea3e237c5836cb`。四件套：APK `6777361` B / `3ea61003…d0c7cb2c`、普通 Root ZIP `20431362` B / `33bcbb4e…f477f0c5`、合一 ZIP `26457545` B / `fbbac927…a500f9e2`、`SHA256SUMS` `412` B / `bf6a9b9e…06582781`。APK + 普通模块合计 `27208723` B（25.95 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.3:end -->
- 状态：代码修复 [PR #198](https://github.com/Wuwan94/wanBoxForAndroid/pull/198) 已于 `2ce9634a9939892a1472d46ad6282a68422c98a4` 合入 `main`；`PRE_VERSION_NAME=3.0.22-preview.3` / `PRE_VERSION_CODE=2052`，派生 APK `versionCode=10263`、Root 模块码 `2052`；高于已发布 preview.2 的 APK `10262`，模块码相同但内容更新。
- 内容：收录 [PR #198](https://github.com/Wuwan94/wanBoxForAndroid/pull/198)（合并提交 `2ce9634a9939892a1472d46ad6282a68422c98a4`）针对 preview.2 复审 P2-1～P2-4 的修复：测速与 group-check 长请求隔离短请求槽位；短 route-trace 遇 HTTP 429 最多重试一次（遵守 `Retry-After`，最多等待 1 秒），长请求不重试；规则集错误集中提示并对日志内容脱敏；生产主代理 wiring 使用完整 selector 快照及 `activeStrategyTag`。sing-box 仍为 `v1.15.0-beta.1`。
- 验证边界：PR #198 最终 `Verify Android Build` run `50545292521` 全绿（PR head `a682bceacfef059a0f46a0cd63c26b3732619bef`）；真实 Root 设备未测。本候选版本/文档变更合入 `main` 后，须在精确合并 SHA 上运行 `Preview Build`（`publish_release=false`），核对资产、签名、版本码、SHA-256 和 30 MiB 门禁；公开发布等待用户审阅确切载荷并明确确认。

### v3.0.22-preview.2（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.2:begin -->
- 发布：GitHub Release `v3.0.22-preview.2`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `50495883389`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50495883389) 于 Sat 2026-12-19 9:57 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `31db75c268efe59c21f8c70e7842a242227decad`。核心四件套：APK `6775475` B / `3a33962d…a1597c53`、普通 Root ZIP `20431423` B / `8d27bd46…1814c8b9`、合一 ZIP `26455602` B / `60684dc1…827744e5`、`SHA256SUMS` `412` B / `7ef729e5…7afb59c0`。另有 `version.json` `178` B / `bf888666…38151d11`。APK + 普通模块合计 `27206898` B（25.95 MiB），低于 30 MiB 上限 `31457280` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.2:end -->
- 状态：版本元数据 `3.0.22-preview.2 / 2052`，派生 APK `versionCode=10262`、Root 模块码沿用 `2052`（内容已更新）；tag 与 GitHub Release 已创建，发布证据见上。
- 内容：收录 [PR #194](https://github.com/Wuwan94/wanBoxForAndroid/pull/194)（合并提交 `5d4889b8f33472df8a7248abf97aa6b79a4296d6`）preview.1 复审 P2 修复：P2-1 策略组统计入口/空状态文案；P2-2 group-check 独立槽位 + `Retry-After: 1`、长请求不阻塞短请求，并修复模块侧 `peerDone` 误读请求换行符误杀长检测的潜伏 bug；P2-3 无法识别规则集条目跳过并本地化提示；P2-4 新增 `local-ip:` / `local-domain:` 前缀；P2-5 `local:` 白名单收紧为两个 `rulesets/` 目录（根目录条目 fail-closed，须移入 `rulesets/`）；P2-6 `planMainProxyWiring` 抽取与 autoselect 链路测试。内核仍为 `v1.15.0-beta.1`。新 APK 须搭配本版 Root 模块，不得与 preview.1 混用（模块码同为 `2052`）。
- 未完成：P2-7 已知遗留未做；P2-8 / P2-9 仅说明记录；未做真机验证。
- 验证边界：PR #194 CI 全绿（Build LibCore / Root WebUI / Build Android Debug APK；仪器测试一轮 flaky，空提交重跑后全绿）；候选资产须在本升版 PR 合入后的精确 `main` SHA 上构建并核对体积（preview.1 合计 `27201372` B，距 26 MiB 上限余 `61604` B）、SHA-256 与签名/版本信息。

### v3.0.22-preview.1（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.22-preview.1:begin -->
- 发布：GitHub Release `v3.0.22-preview.1`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `50035290994`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50035290994) 于 Thu 2026-12-17 6:49 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `11fe639ed9582625f8ac46cefd55c7e90bec70e1`。四件套：APK `6774199` B / `d707afed…6b09db13`、普通 Root ZIP `20427173` B / `7d77967d…fddc6bfc`、合一 ZIP `26450648` B / `49cd7178…c5087687`、`SHA256SUMS` `412` B / `6ac61a89…4eee105f`。APK + 普通模块合计 `27201372` B（25.94 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.22-preview.1:end -->
- 状态：版本元数据 `3.0.22-preview.1 / 2052`，派生 APK `versionCode=10261`、Root 模块码 `2052`；tag 与 GitHub Release 已创建，发布证据见上（候选 run `50029962371` → 发布 run `50035290994`）。
- 内容：收录 [PR #191](https://github.com/Wuwan94/wanBoxForAndroid/pull/191)（合并提交 `ed6599cc74b404bfa7c5fb553beac46cb172ca42`）preview.9 复审修复：CI 测试 `./protocol/...` 并对 autoselect 跑 `-race`；P1-2 thin Root 策略组统计经 `/v1/route-trace` 的 `group-snapshot` / `group-check` / `group-pin` 模式接通；P1-3 thin 构建拓扑探测明示不支持（方案 B）；P1-4 策略组编辑补齐自动择优 selectionMode 等参数；P1-5 关于页头像安全加载；P2-1 模块 README 内核口径、P2-2 日志脱敏、P2-3 规则集 Fail-Closed、P2-5 h3 Transport 释放、P2-6 `download_detour` 跟随主出站；GeoSite 固定版本前移至 `20261216034132`。内核仍为 `v1.15.0-beta.1`。新 APK 须搭配本版 Root 模块。
- 未完成：P1-3 方案 A（Root 侧拓扑探测）未做；P2-6 镜像失败回退原始 URL 因 sing-box remote rule_set 只接受单一 `url` 不可行；未做真机验证。
- 验证边界：PR #191 合入前 CI run `49881890858` 全绿；升版 PR #192 CI run `50021653520` 全绿；候选 run `50029962371` 在精确 `main` SHA `11fe639ed9582625f8ac46cefd55c7e90bec70e1` 上构建，资产 SHA-256、签名证书（`80ecee1c…a33521f6`）、`module.prop` / `version.json` 与 26 MiB 门禁（合计 `27201372` B，余 `61604` B）均已核对；Root 真机未测。

### v3.0.21-preview.9（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.9:begin -->
- 发布：GitHub Release `v3.0.21-preview.9`（已由 v3.0.22-preview.1 取代，Release 与 tag 随本回填后的门控按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `49660645789`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/49660645789) 于 Wed 2026-12-16 6:13 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `92f7ffbdba0da8d9d6066df40d72a9c6cca4edad`。四件套：APK `6760429` B / `9ecef794…3d38798f`、普通 Root ZIP `20421950` B / `ee1a6f88…5742a99a`、合一 ZIP `26428861` B / `47349e83…03aa33ac`、`SHA256SUMS` `412` B / `71ad3082…ddec564f`。APK + 普通模块合计 `27182379` B（25.92 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.9:end -->
- 状态：版本元数据 `3.0.21-preview.9 / 2050`，派生 APK `versionCode=10259`；tag 与 GitHub Release 已创建，发布证据见上。
- 内容：收录 OwnBox v26.12.12 五专题同步：PR #183（合并提交 `403faac28240b353a1a75372a68420969940f1b9`，sing-box beta.1 与协议兼容性）、PR #184（合并提交 `71b0ae4e58f04c079a27afa07f793347b2426473`，AmneziaWG 适配）、PR #185（合并提交 `14f9d1e2f5e9db2ba2d3ffc8fbdd73708cd7e838`，路由匹配与策略组/节点拓扑）、PR #186（合并提交 `fe605b7015957c8fa0054d9333a2796f0f0a5499`，出口诊断、局域网设备与隐私加固）、PR #187（合并提交 `87e41b52ab10edf1f530a312c00a75472c19e811`，工具箱诊断、测速与关于页）。内核由 `v1.15.0-alpha.17` 升至 `v1.15.0-beta.1`。
- 验证边界：PR #186、#187 合入前 CI run `49624294098`、`49633339951` 全绿；Root 真机未测，真实设备验收仍未完成；发布资产已在发布后回读并与公开 `SHA256SUMS` 核对。

### v3.0.21-preview.8（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.8:begin -->
- 发布：GitHub Release `v3.0.21-preview.8`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `48994715109`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48994715109) 于 Sat 2026-12-12 11:59 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `d3630a649f8a2851adabdb7dfd5699387708bfbc`。四件套：APK `6616534` B / `3d04ed4b…d9416d53`、普通 Root ZIP `18816798` B / `03450f13…0d9f2e0a`、合一 ZIP `24696722` B / `3f47d62b…66e703d0`、`SHA256SUMS` `412` B / `1e7df6dd…1a1f962b`。APK + 普通模块合计 `25433332` B（24.26 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.8:end -->
- 状态：版本元数据 `3.0.21-preview.8 / 2050`，派生 APK `versionCode=10258`；tag 与 GitHub Release 已创建，发布证据见上。
- 内容：收录 PR #176（合并提交 `9254215fd5ce151100e0cd2643b5be7703105631`），修复节点页「更多」菜单弹窗遮挡顶部 Toolbar；内核仍为 `v1.15.0-alpha.17`。
- 验证边界：Verify Android Build run `48310784951` 在 PR head `916d9764dcceea0efb0791b44ea63fbda2947ae8` 上通过；真实设备验收仍未完成。

### v3.0.21-preview.7（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.7:begin -->
- 发布：GitHub Release `v3.0.21-preview.7`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `48144063040`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48144063040) 于 Wed 2026-12-09 3:36 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `a131dc8759f484321a8ea174551b57263f9f34fb`。四件套：APK `6615150` B / `b7858376…a0e945a0`、普通 Root ZIP `18816789` B / `97805d52…59ba293e`、合一 ZIP `24694362` B / `b98533f3…5d8bab8b`、`SHA256SUMS` `412` B / `f53dbcc7…89a1160d`。APK + 普通模块合计 `25431939` B（24.25 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.7:end -->
- 内容：`3.0.21` 预览线第七版，收录 preview.6 发布后合入 `main` 的 PR #173（合并提交 `91e0d88e`，官方 sing-box 升级至 `v1.15.0-alpha.17`（`fcb5e9cd`），重新适配 wanBox 兼容补丁）与 PR #174（合并提交 `55471a4`，精简「高级设置」并拆入各设置页）。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.7` / `PRE_VERSION_CODE=2050`，派生 APK `10257` / Root 模块 `2050`；APK 高于已发布 preview.6 的 `10256`，模块码与 preview.6 同为 `2050`。正式线 `3.0.19 / 2044` 不变。
- 验证边界：PR #173、#174 在各自 head 上的 `Verify Android Build` 全绿（#174 run `48055803496` attempt 2）；Muse 尚未复审，Root 真机未测，真机点击/落盘、配置快照、旧备份真机恢复与截图均未实测；候选 OSS Release 产物合计 25,328,880 B（24.16 MiB），低于 26 MiB 上限。

### v3.0.21-preview.6（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.6:begin -->
- 发布：GitHub Release `v3.0.21-preview.6`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `47606700950`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47606700950) 于 Sun 2026-12-06 12:08 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `4446efdb6ce81320e440973496443ac8fcff85b7`。四件套：APK `6615082` B / `1c30ab1a…eabffe09`、普通 Root ZIP `18771314` B / `2c893904…e9d72f2e`、合一 ZIP `24648500` B / `00b2c4a1…b5a602e4`、`SHA256SUMS` `412` B / `8098af75…09f457db`。APK + 普通模块合计 `25386396` B（24.21 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.6:end -->
- 内容：在 preview.5 基础上合入 preview.5 复审修复批次（PR #170）与复审收尾（PR #171 的 R1–R5）：配置/备份读取长度边界与图标包解压限额、Clash 控制端口持久化与监听者校验、数据库与偏好回调线程化、全局 scope 门禁；Release 新增 `version.json` 资产。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.6` / `PRE_VERSION_CODE=2050`，派生 APK `10256` / Root 模块 `2050`；正式线 `3.0.19 / 2044` 不变。

### v3.0.21-preview.5（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.5:begin -->
- 发布：GitHub Release `v3.0.21-preview.5`（Release 与 tag 已在 preview.6 发布后按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `47388208207`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47388208207) 于 Sat 2026-12-05 1:33 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `aceb57c6600c739c3a990797691f0e1543b3f3b9`。四件套：APK `6529134` B / `fbd9e898…7043b4b6`、普通 Root ZIP `18767632` B / `ae9a8075…12521a6b`、合一 ZIP `24557531` B / `bba58a9a…547ed711`、`SHA256SUMS` `333` B / `7e436064…57f51b79`。APK + 普通模块合计 `25296766` B（24.12 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.5:end -->
- 内容：`3.0.21` 预览线第五版，收录 PR #160–#165 六组修复——订阅拉取入站安全加固（随机端口、高熵凭据、UID 白名单、拉取前对端预检）；看门狗改挂真实出站链，修换 IP 误断连；节点身份改为磁盘合并，热切换失败给出明确提示；流量按设备本地时区分日并修读写边界；扫码与 ZIP 导入报告修复。
- 元数据与边界：`PRE_VERSION_NAME=3.0.21-preview.5` / `PRE_VERSION_CODE=2050`，派生 APK `10255` / 模块 `2050`，高于 preview.4 的 `10249 / 2049`；正式线 `3.0.19 / 2044` 与 `SINGBOX_VERSION=v1.15.0-alpha.16` 不变。六 PR 的 `Verify Android Build` 在各自 head 上全绿，均未真机验收。

### v3.0.21-preview.4（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.4:begin -->
- 发布：GitHub Release `v3.0.21-preview.4`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `47284219346`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47284219346) 于 Fri 2026-12-04 2:49 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `65c5b238b8c3360188dc66f99eb83f623733024d`。四件套：APK `6524724` B / `22ae0dc9…39a5b5a6`、普通 Root ZIP `18649182` B / `baaf3b4a…2a7dc181`、合一 ZIP `24433154` B / `3b1ef937…5ec4c4c4`、`SHA256SUMS` `333` B / `c3831a1d…e13c56af`。APK + 普通模块合计 `25173906` B（24.01 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.4:end -->
- 内容：`3.0.21` 预览线第四版，收录 preview.3 发布后合入 `main` 的 PR #154（合并提交 `73cc30a2`，Release APK v1+v2+v3 三重签名）、#155（`4ba642a8`，策略组切换状态串台与落地 IP 旧出口修复）、#156（`3990e71c`，策略组防假死、8 秒首包看门狗与大流量防断流六项稳定性）和 #157（`324984e3`，订阅更新默认仅代理与实时流量图表/三维度统计），即基于 OwnBox `v26.12.1` 的上游对标移植。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.4` / `PRE_VERSION_CODE=2049`，派生 APK `10249` / Root 模块 `2049`；APK 高于已发布 preview.3 的 `10248`，模块码与 preview.1 / .2 / .3 同为 `2049`。正式线 `3.0.19 / 2044` 不变；`SINGBOX_VERSION=v1.15.0-alpha.16` 不变。
- 验证边界：四 PR 的 `Verify Android Build` 与 `Verify Core` 在各自 head 上全绿（#154 runs `47151337158` / `47151474400`；#155 runs `47157438907` / `47162826016`；#156 runs `47179348825` / `47183515098`；#157 runs `47186501830` / `47186600679`）。签名块由 `tools/verify_preview_candidate.py` 对成品 APK 断言 v1/v2/v3 三块均存在且为 true、证书唯一（该断言自本次复审起加入）；此前 PR #154 的 CI 只在 `3.0.19` 命名的包上跑过 `apksigner`，未对本预览 APK 实测。上述场景均未真机验收；Root 真机矩阵与真实 mTLS 联网仍未实测。

### v3.0.21-preview.3（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.3:begin -->
- 发布：GitHub Release `v3.0.21-preview.3`（Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `47070117239`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47070117239) 于 Thu 2026-12-03 4:50 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `7419d76c81d0cfecf99ff98b39b09f9b707f7db9`。四件套：APK `6416171` B / `947039f1…d8183e6d`、普通 Root ZIP `18613501` B / `10f9b4be…e68e5d28`、合一 ZIP `24293756` B / `3f2bb638…67122248`、`SHA256SUMS` `333` B / `04f38f38…23eed6a0`。APK + 普通模块合计 `25029672` B（23.87 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.3:end -->
- 内容：`3.0.21` 预览线第三版，收录 preview.2 发布后合入 `main` 的 PR #149（合并提交 `d914bb21`）与 #150（`b0f47473`），即 preview.2 复审的两项 P2 修复：扫码页相册选择器无法启动（无文件选择器或被系统拒绝）时单飞门闩不再永久卡住、相册按钮可再次点击，并把门闩抽成 `ScanImportGate` 补 17 条回归测试；ZIP 导入报告里排在被跳过订阅条目之后的失败编号恢复为来源原始位置（例：项目 1 是订阅、项目 2 解析失败 → `#2`，原为 `#1`；`#N` 是整个压缩包内的项目序号，一个条目可占多个号，第几个文件看来源里的 `[zip [k] 名]`），行格式与失败原因不变。另：复审第 3 项只更正已合并 PR #147 的正文（L2 孤儿历史清扫与 M2 HTTP 失败分类属获准范围，代码不变），本版无对应代码改动。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.3` / `PRE_VERSION_CODE=2049`，派生 APK `10248` / Root 模块 `2049`；APK 高于已发布 preview.2 的 `10247`，模块码与 preview.1 / .2 同为 `2049`。正式线 `3.0.19 / 2044` 不变；`SINGBOX_VERSION=v1.15.0-alpha.16` 不变。
- 验证边界：#149、#150 的 `Verify Android Build` 在各自 PR head 上全绿（#149 首跑与首次重跑红在三项已知模拟器 UiAutomation 抖动 `activeRootIsTarget=false`，同签名此前也出现在与本改动无关的分支上，再次重跑后全绿）。相册选择器启动失败路径、ZIP 订阅条目编号均未真机验收；Root 真机矩阵与真实 mTLS 联网仍未实测。

### v3.0.21-preview.2（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.2:begin -->
- 发布：GitHub Release `v3.0.21-preview.2`（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `47032295539`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47032295539) 于 Thu 2026-12-03 12:03 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `201b39a8208140a65e977b42806f52bb0ca948ab`。四件套：APK `6415999` B / `557239d3…ffcc9dc1`、普通 Root ZIP `18613525` B / `386daa8c…18d1a7a9`、合一 ZIP `24293091` B / `06746cd8…b51565c2`、`SHA256SUMS` `333` B / `1e25ed98…24bfe2ee`。APK + 普通模块合计 `25029524` B（23.87 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.2:end -->
- 内容：`3.0.21` 预览线第二版，收录 preview.1 发布后合入 `main` 的 PR #146（合并提交 `bfeacda1`，工作项 N2 / N1 / N3 / M1）、#147（`0dcefb36`，L3 / L7 / L2 / M2）与 #148（`5cbbc281`，L1 / L4 / L6 / L5）共十二项修复：多图扫码批次隔离与单飞、剪贴板导入协程作用域、内核补丁应用前校验、订阅更新调度与历史读写重构、删组历史清理、订阅失败原因细分、偏好读缓存（写入保持同步）、落地 IP 明文回退移除、链接解析默认值收敛、配置导入协调器抽取。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.2` / `PRE_VERSION_CODE=2049`，派生 APK `10247` / Root 模块 `2049`；高于已发布 preview.1 的 `10246 / 2049`。正式线 `3.0.19 / 2044` 不变；`SINGBOX_VERSION=v1.15.0-alpha.16` 不变。
- 验证边界：#146、#147 的 `Verify Android Build` 在各自 PR head 上全绿；#148 的 PR head `2469eb37` 由手动触发的 Verify run `46934724389` 全绿（该次推送 GitHub 未自动触发 PR 检查）。多图批次、删组历史清理等真机验收未做，Root 真机矩阵与真实 mTLS 联网仍未实测。

### v3.0.21-preview.1（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.21-preview.1:begin -->
- 发布：GitHub Release `v3.0.21-preview.1`（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `46848489176`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46848489176) 于 Wed 2026-12-02 5:11 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `512700652c6a6c5dd786dcc89ffdbd089b4d1c25`。四件套：APK `6407695` B / `1c3edf4b…8e84c8d3`、普通 Root ZIP `18613494` B / `de7ac808…38947921`、合一 ZIP `24287961` B / `76f97615…386968f1`、`SHA256SUMS` `333` B / `4e2804af…bf4f9dc5`。APK + 普通模块合计 `25021189` B（23.86 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.21-preview.1:end -->
- 内容：`3.0.21` 预览线首版（`3.0.20` 预览序号已用完），收录 `.4` 发布后合入 `main` 的 PR #123（合并提交 `b605ace1`，手动批量导入逐项报告失败）、#138（`2a60d45a`，底部导航只显示图标）、#139（`2b3c3715`，内核升级为官方 sing-box `v1.15.0-alpha.16` + 仓库内兼容补丁）、#140（`ad8d8658`，文档内核口径与底栏死配置清理）、#141（`10f2739b`，WireGuard `peers` 导入误判、截断链接计入失败、失败原因脱敏、多图扫码计数）、#142（`098ce073`，默认 TLS / uTLS 证书固定恢复、`domain_match_strategy` 兼容、补丁测试与构建脚本收口）与 #143（`a500d9dc`，`with_quic` 独立编译修复）。
- 元数据：`PRE_VERSION_NAME=3.0.21-preview.1` / `PRE_VERSION_CODE=2049`，派生 APK `10246` / Root 模块 `2049`；高于已发布 preview.4 的 `10244 / 2048`。正式线 `3.0.19 / 2044` 不变；`SINGBOX_VERSION=v1.15.0-alpha.16`（主线自 PR #139 起，本版首次进入发布资产）。
- 验证边界：各 PR 在其 head 上的 `Verify Android Build` 均全绿（#142 run `46825847798`、#143 run `46833019662`）；Root 真机矩阵、真实 mTLS / 证书固定端到端联网、`domain_match_strategy` 真实路由、WireGuard peers 真实连通、底部导航 TalkBack 与 HTTP/3 测速联网均未真机实测。

### v3.0.20-preview.4（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.20-preview.4:begin -->
- 发布：GitHub Release `v3.0.20-preview.4`（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `46587691395`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46587691395) 于 Tue 2026-12-01 2:05 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `650185d72c40564a8fe2eb06844321d79759b418`。四件套：APK `6396915` B / `4e8eae62…7ea52b2c`、普通 Root ZIP `18333498` B / `afb09edf…aab1080d`、合一 ZIP `24000924` B / `1424f6ed…1dd1055c`、`SHA256SUMS` `333` B / `d9798526…43d8474a`。APK + 普通模块合计 `24730413` B（23.58 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.20-preview.4:end -->
- 内容：收录 `.3` 发布后合入 `main` 的 PR #126（合并提交 `c958c58e`）——节点卡片的测速结果把延迟、出口 IP、速度分成三项；出口 IP 只在已连接的当前节点显示，取自仪表盘现有落地 IP 缓存（60 秒），其余节点留空，不新增网络请求；补 5 条展示层单测与主规范条目。另收 PR #124（合并提交 `87544626`）的 2026-11 借鉴项 F1–F5 总对照，纯文档。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.4` / `PRE_VERSION_CODE=2048`，派生 APK `10244` / Root 模块 `2048`；高于已发布 preview.3 的 `10238 / 2047`。正式线 `3.0.19 / 2044` 与 `SINGBOX_VERSION` 不变。
- 验证边界：PR #126 head `ca5a4709` 的 `Verify Android Build` run `46152289768`、PR #124 head `82e23ac2` 的 run `46152339818` 均全绿；两个合并提交没有单独的 Android 构建 run；节点卡片排版、双栈 IP 与窄屏折行尚未真机验收，Root 真机矩阵未执行。

### v3.0.20-preview.3（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.20-preview.3:begin -->
- 发布：GitHub Release `v3.0.20-preview.3`（该 Release 与 tag 已在 `.4` 发布后按单预览策略清理，原链接现为 404）由 `Preview Build` [run `46402339017`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46402339017) 于 Mon 2026-11-30 6:41 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `8645a3c1d3eaff3b1322161b2c602b595f8eeda3`。四件套：APK `6396459` B / `a8f386bd…8186c350`、普通 Root ZIP `18333495` B / `d049c0a6…83203420`、合一 ZIP `24000720` B / `b790a7ae…51f39b79`、`SHA256SUMS` `333` B / `2bcd221b…d7e57e40`。APK + 普通模块合计 `24729954` B（23.58 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.20-preview.3:end -->
- 本版内容：收录 `.2` 发布后合入 `main` 的 PR #132（合并提交 `8ee8e586`）——主界面底部导航自行处理系统底部 inset，主内容根不再重复叠加；改用纵向布局划分内容与底栏，并补充 Insets / 布局接线合同测试。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.3` / `PRE_VERSION_CODE=2047`，派生 APK `10238` / Root 模块 `2047`；高于已发布 preview.2 的 `10232 / 2046`。正式线 `3.0.19 / 2044` 与 `SINGBOX_VERSION` 不变。
- 验证边界：PR #132 的 Android CI run `46374170033` 成功，但验证提交为 PR head `f2432fcf`，不是合并提交；Android 14/15 手势导航、三键导航、横屏 cutout 与 IME 尚未真机或模拟器验收。

### v3.0.20-preview.2（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.20-preview.2:begin -->
- 发布：GitHub Release `v3.0.20-preview.2`（该 Release 与 tag 已在 `.3` 发布后按单预览策略清理，原链接现为 404）由 `Preview Build` [run `46295535394`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46295535394) 于 Mon 2026-11-30 2:53 AM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `4c0d93a60145bbd15a0eb9b7ce6f55abed12ffeb`。四件套：APK `6396271` B / `0536cf4c…ad545cb9`、普通 Root ZIP `18333510` B / `4e768c6b…75af63af`、合一 ZIP `24000503` B / `dd621c0c…73c993a1`、`SHA256SUMS` `333` B / `2ca613d1…153d9a05`。APK + 普通模块合计 `24729781` B（23.58 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.20-preview.2:end -->
- 内容：收口 `v3.0.20-preview.1`（tag `81d93670`）之后合入 main 的 PR #128（合并提交 `1c63610b`）——订阅组「上次更新」结果、订阅刷新取消上抛与安全错误分类（移除 17 处打印完整节点链接的 debug 日志）、Geo 资产不可变代际整组切换、Root WebUI 证据门禁（探针与实包分离、缺实包判红）、发布后文档回填工具与旧预览门控清理、`settings.gradle.kts` core 模块映射修正（`:core-domain:test` 此前空跑）。PR #123 / #124 / #126 仍未合入。
- 元数据为模块 `2046` / APK `10232`（`tools/version_code.py` 派生，高于 preview.1 的 `2045 / 10226` 与 `v3.0.19` 的 `2044 / 10220`）；正式线 `3.0.19 / 2044` 与 `SINGBOX_VERSION` 不变。边界：Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`）。

### v3.0.20-preview.1（已发布预览）

<!-- wanbox:published-preview-changelog:v3.0.20-preview.1:begin -->
- 发布：GitHub Release `v3.0.20-preview.1`（该 Release 与 tag 已按单预览策略清理，原链接现为 404）由 `Preview Build` [run `46160374652`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46160374652) 于 Sat 2026-11-28 11:54 PM CST (UTC+08:00) 发布；tag 与 `APPROVED_SHA` 同为 `81d9367055109878966e1bbf090a62c04b739105`。四件套：APK `6384635` B / `6fdca0a8…4300bef0`、普通 Root ZIP `18333498` B / `bae46f53…050598b4`、合一 ZIP `23993887` B / `14830015…cc0fdbfe`、`SHA256SUMS` `333` B / `218022d6…a9fb8ff4`。APK + 普通模块合计 `24718133` B（23.57 MiB），低于 26 MiB 上限 `27262976` B。
<!-- wanbox:published-preview-changelog:v3.0.20-preview.1:end -->
- 内容：3.0.20 预览线首版，收口 `v3.0.19-preview.4`（tag `cfb1e25c`）之后合入 main 的全部改动——构建输入 GeoSite 前移到 `20261127135030`（PR #121，合并提交 `27925ae7`），文档补记 PR #117 / #118 / #119 与正式版升版、回填 PR #122 / #125；PR #115 / #116 已在 preview.4 重发包中。`v3.0.19`（`40a493b0`）之后没有代码变更，本版二进制与正式版同源。PR #123（F4）、#124（借鉴总对照）、#126（F2）未合入，顺延 preview.2。
- 元数据为模块 `2045` / APK `10226`（`tools/version_code.py` 派生，高于 `v3.0.19` 的 `2044 / 10220` 与 preview.4 的 `2043 / 10219`）；正式线 `3.0.19 / 2044` 与 `SINGBOX_VERSION` 不变。边界：Root 真机矩阵与 OpenSpec §3.2 真机任务未执行（CI 自标 `runtime_regression: not_verified`）。

### v3.0.19（正式版）

- **晋升说明**：3.0.19 由预览线晋升为正式版，把 `v3.0.17` 之后的全部预览成果收进一个版本——智能选路的 TCP / UDP 分账与 UDP 真实回显、开机自启「下发 → 回读 → 落库」闭环、Root 模块静态 WebUI 与 KernelSU / APatch 桥接、AnyTLS 客户端证书、XHTTP 服务端入站与长上传稳定性、官方 Xray v26.11.9 互通硬门禁、VLESS 标签与手动 XHTTP 入口、edge-to-edge 与预测性返回、OEM Google 联网兼容，另含两项 AnyTLS 导入修复（PR #115 / #116）与 GeoSite 固定版本前移（PR #121）；逐项说明见 [RELEASE_NOTES.md](RELEASE_NOTES.md) 与本文件后续各预览条目。
- 版本映射为 Root 模块码 `2044`、APK `versionCode=10220`（`VERSION_CODE=2044` × 5），严格高于 `v3.0.19-preview.4`（`10219 / 2043`）、`v3.0.17`（`10175 / 2035`）与 `v3.0.14`（`10130 / 2026`），同包名同签名可覆盖安装；`PRE_VERSION_NAME=3.0.20-preview.1` / `PRE_VERSION_CODE=2045` 仅为下一预览线占位。发布走 `release.yml` 两阶段（候选 `publish_release=false` → 核对 `SHA256SUMS` → 正式 `publish_release=true` 带 `candidate_run_id` 与 `expected_checksums_sha256`）；正式版不触发 `prune_prereleases.py`，`v3.0.17`、`v3.0.14`、`v3.0.11` 与 `v3.0.19-preview.4` 均保留。发布结果：阶段一候选 run `46145795043` → 阶段二正式 run `46147428482`，2026-11-28T13:25:53Z 上架（`Latest`、非 prerelease）；tag / `targetCommitish` / APK 内 `version-control-info` / `APPROVED_SHA` 四处同为合并提交 `40a493b`。四件套：APK `6384919` B / `0dc37e00…79e867c`、Root ZIP `18333487` B / `86f17267…7d756aa5`、合一 ZIP `23994309` B / `ced46f5b…12cd3d8f7`、`SHA256SUMS` `315` B / `0d9a403d…326fe0c0`；APK + 模块 `24718406` 字节（23.57 MiB），低于 26 MiB 上限。逐项回读见[版本对照](docs/current-version.zh-CN.md)。

### v3.0.19-preview.4（已发布预览）

- GitHub Release v3.0.19-preview.4（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `45890957065`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/45890957065)（dispatch `publish_release=true`、`approved_sha=cfb1e25c`）于 2026-11-26T20:54:52Z 首发；首发时 tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与 `APPROVED_SHA` 四者同为 `cfb1e25c4b02f261dee17baa77a4fa4a1fa60565`（升版 PR #113 合并提交），四个作业全绿。之后两次同标签修复重发只替换资产、不移动 tag：PR #115（合并提交 `d4ae3418`）由 `Preview Build` run `45957528901` 出候选，`Replace Existing Preview Assets` prepare run `45959760577` / execute run `45959837985` 于 2026-11-27T07:38:44Z 替换；PR #116（合并提交 `303aa996`）由 run `45978054821` 出候选，prepare run `45980842300` / execute run `45980952801` 再次替换，Release API 的 `published_at` 随之更新为 2026-11-27T10:18:51Z。现行 APK 内 `version-control-info` 为 `303aa996567969ce0801ce5c7c30740f5404ae31`，tag 与 `targetCommitish` 仍为 `cfb1e25c`。
- 内容：preview.3 之后合入 main 的十二条改动——Root 静态 WebUI（PR #107，合并提交 `b3479bec`）与 KernelSU / APatch 注入桥接修复（PR #112，`9a89b25b`）；AnyTLS 本地 mTLS 客户端身份与分享/诊断包脱敏（PR #111，`bb8e1099`，含 `2c466b51` 私钥脱敏修复）；VLESS XHTTP / Reality 展示标签（PR #109，`4ad3c28f`）与手动 VLESS + XHTTP 入口（PR #110，`77586048`）；XHTTP 客户端总/读/写期限（PR #102，`f428f446`）、`stream-up` 服务端有界 padding 保活（PR #103，`c3b1b613`）与成功响应持续排空（PR #108，`609ff4c0`）；官方 Xray v26.11.9 的 12 项互通成为 PR / 预览 / 正式发布硬门禁（PR #101，`040efef0`）；edge-to-edge 避让与预测性返回（PR #105，`48597d9d`）；`urltest` TCP 成功态按门代次隔离（PR #104，`d7f22c97`）；Root 模块严格白名单 OEM Google 联网兼容（PR #106，`d3962e07`）。
- 元数据为模块 `2043` / APK `10219`（preview.3 为 `2042` / `10213`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6382851` 字节 / `002407d904023fb6463c5b7e0561d534fdb8c675cf4f60917f944ff3c97b9f72`、普通 Root ZIP `18333508` 字节 / `e88d46a3a193567283d59360924d9b5c150331770b994843927ed27c8053bc88`、合一 ZIP `23991715` 字节 / `63d4da6012e2fb371512a852af1fa05f73c00a4061473be65084b85e9b8a66b6`、`SHA256SUMS` `333` 字节 / `e203b0214089b509d1f17ec364d1e8c0e9e000a345ed2bc0911c4e8e3078df79`；APK + 普通模块 `24716359` 字节（23.57 MiB），低于 26 MiB 上限 `27262976` 字节，余量 `2546617` 字节（2.43 MiB）；合一包 22.88 MiB。APK `versionCode=10219` 且 `lib/` 条目为 0、证书与 `v3.0.17` 同源；模块 `module.prop` 为 `3.0.19-preview.4` / `2043` 且含 4 个 `webroot/` 文件。发布后 `prune_prereleases.py` 删除了 `v3.0.19-preview.3` 的 Release/tag（现均 404），正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：Root 真机矩阵（Magisk / KernelSU / APatch）、KernelSU/APatch 里真实打开 WebUI、真实 mTLS 服务端连通、OEM Google 联网兼容（真机）与 Android 14/15 手势实机表现均未验证（CI 自标 `runtime_regression: not_verified`）；本版不晋升正式版。

### v3.0.19-preview.3（已发布预览）

- GitHub Release v3.0.19-preview.3（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `45573982693`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/45573982693)（dispatch `publish_release=true`、`approved_sha=7d193fe`）于 2026-11-25T08:32:21Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与 `APPROVED_SHA` 四者同为 `7d193fe45aa3060c9e03aa0befbc4f349f6a712d`（升版 PR #99 合并提交），四个作业全绿。
- 内容：PR #96（合并提交 `c698ac7e726a45c8519eef2a8f822991732bc2e9`，14 个文件 +529/−71，`Verify Android Build` run `45471279983` 全绿）修复 XHTTP `stream-one` 客户端 session ID（连 Xray v26.11.9 服务端不再被识别为 `stream-up` 并返回 400）、把 `invalid()` 拒绝日志从 Info 降回 Debug、新增 12 项真实 Xray 双向 loopback 互通矩阵与记录文档，并修正 OpenSpec 过期口径；PR #98（合并提交 `48ea8efddda29d4116cba80fdb21635c8f004e16`，4 个文件 +103，run `45562021260` 全绿）把该矩阵接进 `Verify Android Build` 的 `Build LibCore` 作业：官方 `Xray-linux-64.zip`（v26.11.9）按 SHA-256 `b651f7e1…ed95f82` 校验（Fail-Closed），12 项子用例必须真跑，`--- SKIP` 或少跑直接失败（`tools/test_xhttp_xray_interop_ci.py` 锁住门禁）。
- 元数据为模块 `2042` / APK `10213`（preview.2 为 `2041` / `10207`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6381543` 字节 / `4c8ef03eec5534d6b21e5964cb333cfc4799621db58043a394f5199c65aaabfc`、普通 Root ZIP `18308150` 字节 / `2665ba1de7ce390fbbe752a0a5edcd5208b022ed32b187ff947766db8f2640dc`、合一 ZIP `23965116` 字节 / `595f35409f91896261babddf96bf112eceb33ce7e5bf36ff79186913d84f0c37`、`SHA256SUMS` `333` 字节 / `eff1f1d491ee8932f527e90c2af50f76151ea19f14d2cf169a046d1b5484d215`；APK + 普通 Root ZIP 为 `24689693` 字节（23.55 MiB），`size_budget --enforce-limit` PASS，合一包 22.85 MiB。发布后 `prune_prereleases.py` 删除了 `v3.0.19-preview.2` 的 Release/tag，正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：12 项互通矩阵为本机 loopback + 模拟器 CI，不代表真机与真实网络；Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），本版不晋升正式版。

### v3.0.19-preview.2（已发布预览）
- GitHub Release v3.0.19-preview.2（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` [run `45426378108`（#63）](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/45426378108) 于 2026-11-24T15:55:00Z 发布；tag 与资产提交 `9f4299e50aa88bc6f385daf4663828e07528036d`（升版 PR #95）。内容收录 PR #94 XHTTP 服务端加固；PR #94 Android 验证 run `45399072399` 已通过。正式线 `3.0.17 / 2035`、sing-box pin 不变；预览 APK `versionCode=10207`、模块码 `2041`。
- GitHub Release API 四件套：APK `wanBoxForAndroid-3.0.19-preview.2-arm64-v8a-release.apk` `6381543` B / `c9884dcc06a38fb620ba0f6684ba545730f07987de5b2701306e83373c6cef1e`；普通 Root ZIP `18308156` B / `e070088063692787f184068aec32082468c12a317f4b573ad38cc10bf0f059c6`；合一 ZIP `23965220` B / `8fcaa9d3f68186daedb97d9a514fdfc52235d535c6e76a008340129e184c7d48`；`SHA256SUMS` `333` B / `52eefd6f5a091193c691fee2187370760681d45bc6284091024542251d85abc2`。APK + 普通模块 `24689699` B（23.55 MiB），低于 26 MiB 上限；合一包 22.86 MiB。上一版 `v3.0.19-preview.1` 的 Release 与 tag-ref API 均返回 404（已 prune）。[Xray 互通记录](docs/testing/xhttp-xray-interop.md)使用后续本地 `stream-one` 修复分支，不代表已发布 preview.2 资产或真机测试。

### v3.0.18-preview.4（已发布预览）

- GitHub Release v3.0.18-preview.4（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `45175762344` 在 main commit/tag `a8cec2fa6676ec0c9a5fb3b7186a9c84e3e44893`（轻量 tag，升版 PR #88 合并提交，2026-11-23T12:35:23Z）于 2026-11-23T12:55:32Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `a8cec2fa`，四个作业全绿。升版 PR #88 的 `Verify Android Build` run `45170090295`（head `a14713f`）全绿。
- 内容：收口 v3.0.18-preview.3 发布后合入 main 的三批复审修复——PR #84（合并提交 `00cfeedddc07249cccd8a8344eb1bf7df97d75dc`，5 个文件 +71/−3，`Verify Android Build` run `44898283085` 在 head `c6c6f038` 全绿）：门代次在轮内变化时仍删除已明确失败成员的 UDP 证据，「导出/一次性测速排除 UDP 探测端点」判定抽成可测函数并补四种组合 JVM 回归；PR #86（合并提交 `2add76212e54c54b6d4dda02b1077ab373352e24`，12 个文件 +535/−147，run `45152559766` 在 head `d6426d10` 全绿）：UDP 回包按来源校验（来源不可核对记 `unverified`、来源不一致或内容不符记 `rejected`），截止判定抽成 `udpProbeContextOutcome`——父上下文取消优先 `canceled`、单探针超时 `unverified`，并在关联/发送/读取后各复核一次，自启结果改 `MutableStateFlow` 发布；PR #87（合并提交 `f0f80b92d597a334440c25171648b19b76573b59`，11 个文件 +534/−45，run `45165265102` 在 head `0c1cbba` 全绿；首跑 `45162179175` 红在测试方法返回非 Unit，已用 `runBlocking<Unit>` 修掉）：`AutoStartUiGate.accepts(...)` 纯函数门补 8 条用例、`consume(id)` 呈现一次即清、失败在页面有效时 Toast 一次，锁只保护 `sequence` 与内存态（Room 读写与 IPC 移到锁外）、`settle()` 落库异常兜底，`udpProbeContextOutcome` 未停止返回值改零值 `UDPProbeUnobserved` 并补三条迟到回包用例与 spec 来源效力边界。
- 元数据为模块 `2039` / APK `10199`（preview.3 为 `2038` / `10193`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6381547` 字节 / `2856c050…1424d5`、普通 Root ZIP `18151369` 字节 / `d5a549c3…f4705b`、合一 ZIP `23807498` 字节 / `5bc8c2fb…b39239`、`SHA256SUMS` `333` 字节 / `cd10c434…4f0115`；APK + 普通 Root ZIP 为 `24532916` 字节（23.40 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py` 在 12:55:40Z 删除了 `v3.0.18-preview.3` 的 Release/tag，正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：UDP 探测为本机可控回显端点，非真实代理服务端往返；Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`）。

### v3.0.18-preview.3（已发布预览）

- GitHub Release v3.0.18-preview.3（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44882104257` 在 main commit/tag `8881dd1c59481b3d23ab3766fb21e3b651fa1d65`（轻量 tag，PR #83 合并提交，2026-11-21T07:50:34Z）于 2026-11-21T08:13:01Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `8881dd1c`，四个作业全绿。PR #83 的 `Verify Android Build` run `44879210932`（head `dbdbf0b`）全绿。
- 内容：收口 v3.0.18-preview.2 复审的四项缺陷（PR #83，25 个文件 +332/−78）——「设置 → 连接与核心 → UDP 回显端点」可填自管数字 IP 与端口，各优先级层子组独立做 UDP 回显验证（默认留空即零流量，fail-closed；不向任何默认第三方端点发包；不支持 UDP 回显的服务不能作端点）；仅支持 UDP 的上层成员凭有效回显进入候选，不再借用 TCP 延迟记录（回切仍要连续三轮新观测 + 60 秒无失败，TCP/UDP 记录互不替代）；首次应用配置前也回读已保存的开机自启设置（无有效配置不启动核心、损坏配置照旧不可用）；自启等待确认期间连点按最后一次选择落地、旧回调不覆盖新选择。
- 元数据为模块 `2038` / APK `10193`（preview.2 为 `2037` / `10187`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6374839` 字节 / `e7832733…893507`、普通 Root ZIP `18149655` 字节 / `1fbfc62a…bdc280`、合一 ZIP `23797772` 字节 / `2fe93950…88c80d`、`SHA256SUMS` `333` 字节 / `2a6b50f3…296343`；APK + 普通 Root ZIP 为 `24524494` 字节（23.39 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py` 在 08:13:09Z 删除了 `v3.0.18-preview.2` 的 Release/tag，正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：UDP 探测为本机可控回显端点，非真实代理服务端往返；Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`）。发布后 main 另合入 PR #84（合并提交 `00cfeed`，head `c6c6f038`）两项复审修复（门代次轮内变化时仍删除失败成员的 UDP 证据、导出/一次性测速排除探测端点补 JVM 回归），**不在本版二进制中**，随下一预览发布。

### v3.0.18-preview.2（已发布预览）

- GitHub Release v3.0.18-preview.2（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44728368529` 在 main commit/tag `e7f1f9366316974d8318e8708dcaaa669bc896a0`（轻量 tag，升版 PR #81 合并提交，2026-11-20T11:31:39Z）于 2026-11-20T11:51:54Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `e7f1f936`，四个作业全绿。升版 PR #81 的 `Verify Android Build` run `44723295827` 首跑红在 plugins.gradle.org 解析 `kotlin-gradle-plugin:2.0.21` 瞬时不可用（未创建 tag/Release），`gh run rerun --failed` 后全绿。
- 内容：收口 v3.0.18-preview.1 源码复审与代码复审的六项缺陷（PR #80，合并提交 `ad032285b3ff181677ed6c0ea9c88a7bb4e482a6`，22 个文件 +2887/−167，`Verify Android Build` run `44717598549` 在 head `58ed0c7` 全绿）：URLTest 观测按（成员, 网络）分账（tcp/udp 两张观测表，两层恢复门只读自己那份，嵌套组 summary 按网络各算一份）；UDP 探测改真实往返回显（`verified` / `rejected` / `unverified` / `skipped` / `canceled`，目标只来自用户配置 `udp_probe`，无配置零流量）；降级即作废旧回切资格（`promoteFailover` 同锁清空失败层与更高层计数、`currentTier` 只下移、门代次递增使迟到观测失效）；组关闭停拨备用（`bindGroupLifecycle` + `wrapConn` / `wrapPacketConn`）；开机自启「下发→回读→落库」闭环（模块只读 `autoStart`、`AutoStartSync` 重试与「待同步」提示）；`boot.json` 三态与 `Boot()` 同口径（`boot_settings_invalid` / `boot_settings_unreadable`，坏文件不改写、`SetAutoStart` 为唯一修复路径）。
- 元数据为模块 `2037` / APK `10187`（preview.1 为 `2036` / `10181`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6371663` 字节 / `2ecd6d93…b8666b`、普通 Root ZIP `18149031` 字节 / `b191ff89…07be3b`、合一 ZIP `23794995` 字节 / `96055b46…072295`、`SHA256SUMS` `333` 字节 / `b199faa8…10d5be`；APK + 普通 Root ZIP 为 `24520694` 字节（23.38 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py` 在 11:52:04Z 删除了 `v3.0.18-preview.1` 的 Release/tag，正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：UDP 探测为本机可控回显端点，非真实代理服务端往返；该版 UDP 探测默认零流量，自管端点的入口在 preview.3 才落地（『设置 → 连接与核心 → UDP 回显端点』，默认留空即零流量，fail-closed）；Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`）。

### v3.0.18-preview.1（已发布预览）

- GitHub Release v3.0.18-preview.1（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44516333684` 在 main commit/tag `0a30baaf939a97b1941210609ce377e00d386157`（轻量 tag）于 2026-11-19T11:55:25Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `0a30baaf`，发布 job 四作业全绿。`0a30baa` 是 PR #78 合入后直接推 main 的 `preview.yml` 热修（正式版 APK 版本断言改读 `nb4a.properties` 的 `VERSION_NAME`，替代硬编码 `3.0.14`）；该提交只有 `Preview Build` 运行、未单独经过 `Verify Android Build`，其 Go/Kotlin 树与已过门禁的 `4a8ab9b` 相同。首个 `Preview Build` run `44511891425`（`6215b45`）红在这条硬编码断言，未创建 Release/tag。
- 内容：PR #77（`fix(urltest): 层级状态按 TCP/UDP 拆分，消除跨协议污染`，合并提交 `31b3b07334ba6a8ee6b3a38c087798291ad1b128`，2026-11-19T08:55:54Z，+591/−109，5 文件，`Verify Android Build` run `44486772559` 全绿）——`currentTier`/`tierGate` 按网络各存一份，`effectiveTierLocked`/`canSwitchBackTo` 按网络取状态，`promoteFailover` 只动被拨网络，新增 11 条隔离回归；PR #78（`feat(app): UI 对齐模块功能`，合并提交 `6215b450c3345bccd2ba0ab059939f5b34b8ba52`，2026-11-19T11:07:00Z，+123/−7，8 文件，run `44506930043` 全绿）——恢复开机自启开关（写回 DataStore 并即时 `setAutoStart`）、新增「重启核心」与「回滚配置」入口（白名单补 `config rollback`）、顶栏副标题跟随 `moduleVersionFlow`，模块侧零改动。
- 元数据为模块 `2036` / APK `10181`（preview.4 为 `2034` / `10174`）；正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。
- 四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6366243` 字节 / `459e5bee…bdacd4d`、普通 Root ZIP `18134172` 字节 / `b53e8653…3b5f398f`、合一 ZIP `23778516` 字节 / `8d219e33…e2b6be794`、`SHA256SUMS` `333` 字节 / `5ac21d47…062234e5`；APK + 普通 Root ZIP 为 `24500415` 字节（23.37 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py` 在 11:55:35Z 删除了 `v3.0.17-preview.4` 的 Release/tag，正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 保留。
- 边界：跨协议隔离做到 `currentTier`/`tierGate` 层，一次探测的观测仍按 tag 共享、嵌套组聚合 summary 仍与网络无关；两个新 UI 入口无自动化覆盖。Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），本版不宣称真机通过。

### v3.0.17（正式版）

- **晋升说明**：3.0.17 由预览线（preview.1–.4）晋升为正式版，聚合 v3.0.14 之后的全部变更：OwnBox 移植 B1–B4/B7a–c（含 O9a 落地 IP 缓存按实际在跑节点失效）、NetProxy 线 B5/B6/N6/B8、preview.3 的 URLTest 预算到期回切与诊断包 Android 12+ 读取、preview.4 的层级回切门与过期候选兜底，以及 PR #74（合并提交 `6a20a0ca7113decbe6155500dd9e70c79650bb5a`，`Verify Android Build` run `44465876305` 全绿）的分层向下容灾与回切门新观测计数。正式说明见 [RELEASE_NOTES.md](RELEASE_NOTES.md)。
- 版本映射为 Root 模块码 `2035`、APK `versionCode=10175`，严格高于 v3.0.14（`10130 / 2026`）、v3.0.17-preview.4（`10174 / 2034`）与 v3.0.11（`10065 / 2013`），同包名同签名可覆盖安装；`PRE_VERSION_NAME=3.0.18-preview.1` / `PRE_VERSION_CODE=2036` 仅为下一预览占位。
- 发布方式：`release.yml` 两阶段（阶段一候选构建 `publish_release=false` → 核对 `SHA256SUMS` → 阶段二 `publish_release=true` 带 `candidate_run_id` 与 `expected_checksums_sha256`）；不执行 merge 之外的清理，正式版不触发 `prune_prereleases.py`，v3.0.14、v3.0.11 与 v3.0.17-preview.4 均保留。
- 发布结果：升版 PR #75 合并提交 `d4e7c5d049d877660108ea11f7212a9f04824cd6`；候选 run `44474557410`、正式 run `44477065390`（首次因 plugins.gradle.org 解析 Kotlin 插件瞬时不可用红在 `Build OSS APK`，未创建 Release/tag，重跑后全绿），2026-11-19T07:24:49Z 上架。四件套：APK `6363231` B / `5e21c0bf…b76dba`、Root ZIP `18133473` B / `8e4d9d16…493ef4`、合一 ZIP `23776260` B / `2a7ea8b1…b50b29`、`SHA256SUMS` `315` B / `c513a2c5…066d1ca`；APK + 模块 `24496704` 字节（23.36 MiB），低于 26 MiB 上限。逐项回读与四处同源核验见[版本对照](docs/current-version.zh-CN.md)。
- 未做 Magisk / KernelSU / APatch 真机矩阵；自动化结果不等于 Root 真机签核，本版不宣称真机通过。

### v3.0.17-preview.4（已发布预览）

- GitHub Release v3.0.17-preview.4（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44378329740` 在 main commit/tag `906a6ea3f48779cc96c7a4116cfd1faeb63aa354`（PR #72，2026-11-18T19:13:48Z 合并；`Verify Android Build` run `44372679147` 全绿）于 2026-11-18T19:38:07Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `906a6ea3`。
- 元数据为模块 `2034` / APK `10174`（preview.3 为 `2033` / `10168`）；正式线 `3.0.14 / 2026` 与 `SINGBOX_VERSION` 不变。
- 修复 preview.3 复审发现的两个新引入缺陷：故障转移候选限定当前生效层且不再改写 `currentTier`（回切仍由 3 轮健康 + 60 秒门控制）；过期候选保留为最后梯队兜底，新鲜候选全败时不再直接断连。
- 副作用收口：direct 模式切换失败改 15s/1min/5min 有界退避重试；区分 `su` 超时与真正的空白名单并补中/英本地化文案（查询失败退回只代理已解析部分）；supervisor 不再吞 `readUnifiedPolicy` 错误；预算到期零观测轮次不再推进恢复门；`BalancerTierScheduler` 零引用符号标注 `@Deprecated` 并写明 Go 侧为唯一实现。
- 发布后 `prune_prereleases.py --keep-tag v3.0.17-preview.4` 清理了 preview.3 的 Release/tag（19:38:15Z）；四件套字节与 digest 见[版本对照](docs/current-version.zh-CN.md)。Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），仍未验证。

### v3.0.17-preview.3（已发布预览）

- GitHub Release v3.0.17-preview.3（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44306599880` 在 main commit/tag `6adc5ac0bcbd87bf9ff4b2097fe367761a4bc841`（PR #69，2026-11-18T12:04:41Z 合并；`Verify Android Build` run `44295650161` 全绿）于 2026-11-18T13:08:01Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `6adc5ac0`。
- 元数据为模块 `2033` / APK `10168`（preview.2 为 `2032` / `10162`）；正式线 `3.0.14 / 2026` 与 `SINGBOX_VERSION` 不变。
- P1：URLTest 5 秒整轮预算到期时仍执行轮次收尾，层级恢复门可推进并回切；诊断包最终 0644、按 Download 属主 `Chown`，App 侧媒体扫描，Android 12+ 可读取。
- P2：补 Room 11 schema；非法网络规则记录限频 `network_policy_invalid`；direct 失败只在状态变化时重试；`su -c` 5 秒超时强制结束；空白名单显式报错；Root 测速会话互斥；故障转移按新鲜历史排序并提升选择；订阅日志只记 ID；清理 Go 侧重复死代码并对齐系统组件名单注释。
- 发布后 `prune_prereleases.py --keep-tag v3.0.17-preview.3` 清理了 preview.2 的 Release/tag；四件套字节数与 digest 见[版本对照](docs/current-version.zh-CN.md)。

### v3.0.17-preview.2（已发布预览）

- GitHub Release v3.0.17-preview.2（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44281162788` 在 main commit/tag `49e966197dd608b687b36eecdaf394274dacfe15`（PR #67，2026-11-18T08:44:27Z 合并；PR #68，2026-11-18T08:48:15Z 合并；`Verify Android Build` run `44270851087` 第 2 次尝试全绿）于 2026-11-18T10:18:19Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `49e96619`。
- 两路借鉴移植批次合入 main（PR #67 port OwnBox 线：B1/B2/B3/B4/B7a/B7b/B7c；PR #68 feat NetProxy 线：B5/B6/N6/B8）后的首个预览；O8 自选统一引擎与 N8 eBPF 入站本轮未实施（前者只做评估不采，后者只做可行性评估）。
- 内容摘要：核心稳定性与故障转移（DNS 完成信号、惩罚饱和封顶、单步超时 3 秒）、订阅自动更新、智能分流与规则集校验、冷启动秒连、策略组混搭/手动锁定/优先级调度、停核可编辑与脱敏诊断包、按网络规则与共享/分应用、路由规则指定策略组、热更新契约测试与 pref 9001 守卫泄漏修复。URLTest 间隔 ≥10 秒、空闲 ≥30 分钟、切换不中断连接等约束未放宽。Root 真机矩阵未执行，仍未验证。
- 验证证据：分支验证 port `Verify Android Build` #190（头 `921ca47`）与 feat #194（头 `b157e4d`）全绿，PR 门禁 #195/#196 全绿；main 头 `49e96619` 的 `Verify Android Build` #197 第 1 次尝试红在 release 变体 3 项插桩测试（`GroupDraftAbandonPersistenceTest.rebuildFailureSurvivesActivityDestructionAndUserCanRetry`、`OutboundReferenceAlarmTest.failedInstallerRestorationLeavesReviewPendingWithoutWarning`、`SubscriptionGroupOwnershipTest.ordinaryEditorCannotTakeSubscriptionNodesOrPartiallySave`），定位为 UiAutomation 窗口上报超时抖动、未改代码，第 2 次尝试全绿（debug 81 项 0 失败 2 skip、release 79 项 0 失败 2 skip）。
- 元数据为模块 `2032` / APK `10162`；四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6362163` 字节 / `b45b2758…7b3500`、普通 Root ZIP `18128414` 字节 / `bfd8f9ea…f7f562`、合一 ZIP `23769177` 字节 / `b849607b…a53859`、`SHA256SUMS` `333` 字节；APK + 普通 Root ZIP 为 `24490577` 字节（23.36 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py --keep-tag v3.0.17-preview.2` 清理了 preview.1 的 Release/tag。Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），仍未验证。

### v3.0.17-preview.1（历史预览，Release/tag 已在 preview.2 发布后清理）

- GitHub Release v3.0.17-preview.1（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44076008956` 在 main commit/tag `33391d1dfa851fce7998431eb4ab614407ffbb25`（PR #65，2026-11-17T11:39:26Z 合并，`Verify Android Build` run `44071339331`）于 2026-11-17T12:01:45Z 发布；tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `33391d1`。
- 修复 preview.4 复审发现的 P1 回归：存在悬空出站引用（启用规则指向已删除节点）且恢复标记仍在时，首页连接被出站告警与恢复屏障双重拦住，「放弃未完成编辑」又在锁内重建的同一条告警上失败并被包成「需要恢复」，恢复标记永不释放，形成死循环。现由**同一次构建快照**算出的告警替代该次重建的确认；正常启动/重连/重载仍照旧要求确认，提交点（确认成功才清标记）未放宽。
- 同批修复同一状态下的第二层缺陷：配置构建在 IO 线程创建 Toast 抛 `NullPointerException: Can't toast on a thread that has not called Looper.prepare()`，用户确认告警后的重建同样被打回失败；两处规则告警改为主线程分发，文案与「丢弃该规则」的判定不变。
- 回归证据：纯测试提交 `419fdc5` 的 run `44064100226` 只红一项（`GroupDraftAbandonPersistenceTest.danglingOutboundRuleDoesNotDeadlockDiscard` → `group_editor_recovery_required`）；未修 Toast 的 `624fc8e` run `44067193911` 在同一用例上红于上述 `NullPointerException`；修复后 run `44071339331` 全绿（debug / release 各 79 项 0 失败 2 skip，internal 2 项）。
- 元数据为模块 `2031` / APK `10156`；四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6301506` 字节 / `4d7fe5f5…f6cd48`、普通 Root ZIP `17956394` 字节 / `82a3e48e…c21f1f`、合一 ZIP `23549099` 字节 / `f16dff37…7fdc8e`、`SHA256SUMS` `333` 字节；APK + 普通 Root ZIP 为 `24257900` 字节（23.13 MiB），`size_budget --enforce-limit` PASS。发布后 `prune_prereleases.py --keep-tag v3.0.17-preview.1` 清理了 preview.4 的 Release/tag。Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），仍未验证。

### v3.0.16-preview.4（历史预览，Release/tag 已在 preview.1 发布后清理）

- GitHub Release v3.0.16-preview.4（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `44013891166` 在 main commit/tag `9283ccb0886805bddbd6856835d23a548f20b9d6`（PR #62，2026-11-17T03:58:26Z 合并，`Verify Android Build` run `44011037428`）发布；tag、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与发布 job 的 `APPROVED_SHA` 四者同为 `9283ccb`，源码与二进制重新同源。
- 收口 preview.3 复审遗留：组成员以节点归属为唯一真相（组草稿只负责顺序与 URLTest 参数，保存时同步节点归属）、订阅节点与组重名时自动加后缀并补 `duplicate_tag` 明确提示、选中节点移出主组时显式回落并同步、恢复失败时可放弃未完成编辑、组设置页与编辑器统一锁定「中断现有连接」。元数据升为模块 `2030` / APK `10154`；稳定版 v3.0.14 与 `SINGBOX_VERSION` 不变。
- 发布四件套经 API digest 与公开 `SHA256SUMS` 回读一致（本地 `sha256sum -c` 三件 OK）：APK `6300006` 字节 / `ee36f3ba…a244b`、普通 Root ZIP `17956386` 字节 / `10ff382f…f0def`、合一 ZIP `23548016` 字节 / `f3570d64…d6d2b3a`、`SHA256SUMS` `333` 字节；APK + 普通 Root ZIP 为 `24256392` 字节（23.13 MiB），`size_budget --enforce-limit` PASS。逐项数据见[版本对照](docs/current-version.zh-CN.md)。
- `Verify Android Build` 的 instrumented 实测：debug / release（thin）各 70 项 0 失败 2 skip，internal 变体 2 项 0 skip；发布 run 的四个 job 全部成功，发布后 `prune_prereleases.py --keep-tag v3.0.16-preview.4` 清理了 preview.3 的 Release/tag。Root 真机矩阵未执行（CI 自标 `runtime_regression: not_verified`），仍未验证。

### v3.0.16-preview.3（历史预览，Release/tag 已在 preview.4 发布后清理）

- GitHub Release v3.0.16-preview.3（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `43906481811` 在 main commit/tag `fa6b95b9a39d2d441280021968d4b914eb5b20d3`（PR #60，`verify-android` run `43897997343`）首发。PR #61（合并提交 `000d3023571153d975d2868eeb7083da57b1a9e4`，`verify-android` run `43934149499`）修复策略组编辑与备份恢复后，资产经 `Preview Build` run `43939217515` 与 `Replace Existing Preview Assets` run `43942306964` / `43942569933` 受审查替换，tag 未移动。
- 四批次汇总：图形化策略组编辑、策略组浏览/选择/测速、统一资源页与重名消歧、备份与迁移规范化（「兼容旧版」导出禁用）、模块退出诊断上屏、网关缓存深拷贝。元数据为模块 `2029` / APK `10148`。
- 替换后资产经 API digest 与公开 `SHA256SUMS` 回读一致；APK + 普通 Root ZIP 为 `24250411` 字节（23.13 MiB），合一 ZIP 为 `23544348` 字节，均低于 26 MiB。逐项数据见[版本对照](docs/current-version.zh-CN.md)。Root 真机矩阵未执行。

### v3.0.16-preview.2（历史预览，Release/tag 已清理）

- GitHub Release v3.0.16-preview.2（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `43684289336` 在 main commit/tag `c5701a0979ef2a8ee4d28020f513f7f4aac07358` 发布；`verify-android` run `43679580768`（修复 PR #47）与 run `43682068186`（升版 PR #48）成功。
- 四项修复：手动恢复抑制令牌与自动启停监控统一指纹口径（IP/CIDR-only 规则下手动恢复不再被首个监控周期误清并重新挂起，附生产路径回归测试）、网关缓存发现移到锁外执行并返回副本、确认定时器引入单调序号防旧定时器误清续期等待、出站告警弹窗在确认失效时给出明确提示。稳定版仍为 v3.0.14，正式元数据 `3.0.14 / 2026` 与 `SINGBOX_VERSION=v1.15.0-alpha.13-reF1nd` 未变；preview.2 元数据为模块 `2029` / APK `10147`。
- 发布下载的 APK、普通 Root ZIP 和合一 ZIP 均通过公开 `SHA256SUMS` 校验；APK + 普通 Root ZIP 为 `24187995` 字节（23.07 MiB），合一 ZIP 为 `23493445` 字节，均低于 26 MiB。四件套逐项字节数和 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。
- `verify-android` 的 instrumentation、迁移、manifest 和体积门禁通过；Root Magisk / KernelSU / APatch 真机矩阵未执行，仍未验证。

### v3.0.16-preview.1（历史预览，Release/tag 已清理）

- 曾由 `Preview Build` run `43673447000` 在 main commit/tag `7630ddd90e6092f9ce5647d34fb7d9a892db5769` 发布（修复由 PR #45 合入，升版 PR #46）；preview.2 发布后其 Release/tag 按单预览策略清理。本条为其迟到的发布记录，与 preview.2 的发布文档同步一并补齐。
- 内容为 v3.0.15-preview.4 复审修复：智能启停禁用时不再每 5 秒 fork `ip`、全局指纹与自动启停指纹解耦、网关读取优先 `/system/bin/ip`、管理器规则解析容错、确认锁有界超时释放、手动恢复令牌按真实网络计算。元数据为模块 `2029` / APK `10146`。
- 发布四件套经 API 回读一致并通过公开 `SHA256SUMS` 校验；APK + 普通 Root ZIP 为 `24186742` 字节，合一 ZIP 为 `23492569` 字节，均低于 26 MiB。逐项数据见[版本对照](docs/current-version.zh-CN.md)。Root 真机矩阵未执行。

### v3.0.15-preview.4（历史预览，Release/tag 已清理）

- GitHub Release v3.0.15-preview.4（该 Release 与 tag 已按单预览策略清理，原链接现为 404） 由 `Preview Build` run `43628453020` 在 main commit/tag `d6914e70d730c63ee3c3cbb2b00fe2e754b6737e` 发布，四个 job 全部成功；`verify-android` run `43625363368` 在集成提交 `69de6eac6a23d0af65525991c6fff3cbf1a6e620` 成功。3.0.16-preview.1 发布后其 Release/tag 按单预览策略清理。
- 六项更新：Root 网络智能挂起/恢复、QUIC UDP 443 独立开关、无效出站规则提醒、路由与默认规则修正、分组测速地址动态继承、备份格式兼容。稳定版仍为 v3.0.14，正式元数据 `3.0.14 / 2026` 与 `SINGBOX_VERSION=v1.15.0-alpha.13-reF1nd` 未变；preview.4 元数据为模块 `2028` / APK `10144`。
- 发布下载的 APK、普通 Root ZIP 和合一 ZIP 均通过公开 `SHA256SUMS` 校验；APK + 普通 Root ZIP 为 `24184170` 字节（23.06 MiB），合一 ZIP 为 `23490404` 字节，均低于 25 MiB。四件套逐项字节数和 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。
- `verify-android` 的 instrumentation、迁移、manifest 和体积门禁通过；Root Magisk / KernelSU / APatch 真机矩阵未执行，仍未验证。

### v3.0.15-preview.3（历史预览，Release/tag 已清理）

- 曾由官方 `Preview Build` run `43404430362` 发布；preview.4 发布后其 Release/tag 按单预览策略清理。历史 commit 为 `fe193f1134a80ff38fb0cb3ed4677eb2b79c1dce`。稳定版 v3.0.14 未变。
- 修正已知内存下限：`MemTotal/4` 钳制至 `[256 MiB, 4 GiB]`；修正卸载脚本在 `pref 9001` 清理错误或 128 次触顶时错误报告网络恢复的问题，规则未确认时明确标记状态未知。
- 发布 Root 模块码 `2028`、APK `versionCode=10143` 和四件套；下载后的 `SHA256SUMS` 校验通过，资产名称、字节数和 SHA-256 见[版本对照](docs/current-version.zh-CN.md)。Root 真机矩阵未执行。

### v3.0.15-preview.2（历史预览，已清理）

- 曾由官方 `Preview Build` run `43393988473` 发布；tag 原指向 PR #38 合并提交 `2a57973623db59cb635a869b5d552dd971f8235c`（优化由 PR #37 合入）。preview.3 验证发布后，preview.2 Release/tag 已按单预览保留规则清理；稳定版 v3.0.14 未变。
- 新增仅监听回环的长轮询状态通道、专属子 cgroup 与内存软限制，并收敛热更新守护和卸载流程中的 `pref 9001` 规则清理；另含健康迁移阈值及管理器读取聚合优化。
- 发布 Root 模块码 `2027`、APK `versionCode=10137`，四件套包含瘦管理器 APK、普通模块 ZIP、带管理器模块 ZIP 和 `SHA256SUMS`。API 回读资产共低于 26 MiB 包体预算；未做 Magisk / KernelSU / APatch 真机矩阵。
- preview.2 发布后复审发现：低于 1 GiB 内存时 `MemTotal/4` 被错误地变为 0；卸载 Shell 在规则删除触顶或异常时仍报告网络恢复。这两项修复已由 preview.3 发布版承载，preview.2 历史资产不含修复。

### v3.0.15-preview.1（历史预览，已删除）

- 由仓库正式 `Preview Build` run `43203156796` 发布；Release/tag `v3.0.15-preview.1` 指向 PR #34 合并提交 `5aca93bee39a9d07a56d750908e0d9c88ad5f90c`（功能由 PR #33 合入）。稳定版 v3.0.14 未变。
- 模块免重启热更新加固：新核心 5 秒 Canary 健康观察与自动回滚、提交后清除 Magisk `update` 标记并广播 `module_hot_update_committed:<versionCode>`、切换间隙 pref 9001 黑洞守护（严格 Fail-Closed）；App 侧 `RootModuleClient` 新增版本跃迁感知，设置页免重启刷新模块版本码。
- 卸载纯净治理：`uninstall.sh` 五轨兜底（优雅停止、原生信号强退、强清 TUN 与 pref 9000/9001 策略路由、运行时清理、用户数据默认保留，仅 `.purge_user_data` 标志全清），始终 exit 0。
- 版本映射为 Root 模块码 `2027`、APK `versionCode=10136`。正式签名 APK、普通 Root 模块、带管理器模块与 `SHA256SUMS` 四件套均由正式 workflow 生成；下载文件与 GitHub API digest、SHA256SUMS 相符。APK+普通模块为 22.84 MiB，低于 26 MiB。
- 发布前经 code-review 双轴自审并落实三项修复（守护 Fail-Closed 收紧、广播仅限活提交、卸载补清 pref 9001）；上一预览 v3.0.14-preview.1 的 Release/tag 已按单预览保留策略删除；未做 Magisk / KernelSU / APatch 真机矩阵；v3.0.14 稳定版保留。

### v3.0.14（正式版）

- **晋升说明**：3.0.14 由预览线晋升为正式版，聚合 3.0.12 ~ 3.0.14 预览线的全量稳定性成果（瘦架构、分应用 LruCache、Controller 延时探测、生命周期后台下载、更新器同版导出）；v3.0.13-preview.4 代码复查的六项修复已随 v3.0.14-preview.1 先行发布，本版全量承接，正式说明见 [RELEASE_NOTES.md](RELEASE_NOTES.md)。
- **稳定性演进要点**：分应用代理列表新增 120 项原生 `LruCache` 与协程异步化，消除滑动掉帧；瘦管理器 Controller 支持 REST 回环探测与鉴权、解耦核心测速；代理切换在 fresh 状态与共享变更锁内原子决策，消除状态翻转竞态；更新器后台稳定下载、`release-tag.txt` 版本戳同版强校验导出、代理状态脱敏与版本规则漂移守卫收口。
- 版本映射为 Root 模块码 `2026`、APK `versionCode=10130`，可在 v3.0.11（`10065 / 2013`）上覆盖安装；设置、节点、订阅备份与 v3.0.11 双向兼容。正式发布走 `release.yml` 两阶段（候选构建→核对→正式上架），不执行 prune，v3.0.11 正式版保留。
- 未做 Magisk / KernelSU / APatch 真机矩阵；自动化结果不等于 Root 真机签核。

### v3.0.14-preview.1（已发布预览）

- 由仓库正式 `Preview Build` run `43003022425` 发布；Release/tag `v3.0.14-preview.1` 指向 PR #26 合并提交 `8b4e60893dc4d783caeab1b0f5ddb6667aa0549d`。稳定版 v3.0.11 未变。
- 落实 v3.0.13-preview.4 代码复查确认的剩余六项修复：版本规则漂移守卫补齐（`--check-app-tag`）、更新包按版本戳绑定同版、导出独立守卫、发布 tag 检查按 HTTP 状态码判定、代理不可用只认源头标记、清理 14 个已提交 `.pyc`；无功能增减，preview.4 的功能内容保持不变。修复由 PR #25 合入（合并提交 `1d769fad65768029374134a37bcb67d163deb42f`，Verify CI run `42976607018` 全绿）。
- 版本映射为 Root 模块码 `2025`、APK `versionCode=10126`。正式签名 APK、普通 Root 模块、带管理器模块与 `SHA256SUMS` 四件套均由正式 workflow 生成；下载文件与 GitHub API digest、SHA256SUMS 相符，APK 证书匹配固定发布签名，带管理器 ZIP 内 APK 与独立 APK 字节一致。APK+普通模块为 22.83 MiB，低于 26 MiB。
- preview.4 的同版覆盖重发被发布说明状态机拒绝，其 Release/tag 已删除并由本版取代；未做 Magisk / KernelSU / APatch 真机矩阵；v3.0.11 稳定版保留。

### v3.0.13-preview.4（历史发布预览，已删除）

- 由仓库正式 `Preview Build` run `42962314460` 发布；Release/tag `v3.0.13-preview.4` 指向 PR #23 合并提交 `e7a6411e03c30ec4bcf4a8a00244362664d070a6`。其同版覆盖重发被发布说明状态机拒绝后，Release/tag 已删除并由 v3.0.14-preview.1 取代。稳定版 v3.0.11 未变。
- 修正更新器页面生命周期和代理失败提示；新增瘦模式节点延迟探测；QS Tile 对 Connecting/Stopping 状态拒绝切换，并在 fresh Root 状态与共享锁内原子决策；分应用列表查询/图标加载移至后台。
- 版本映射为 Root 模块码 `2024`、APK `versionCode=10124`。正式签名 APK、普通 Root 模块、带管理器模块与 `SHA256SUMS` 四件套均由正式 workflow 生成；下载文件与 GitHub API digest、SHA256SUMS 相符，APK 证书匹配固定发布签名，带管理器 ZIP 内 APK 与独立 APK 字节一致。APK+普通模块为 22.83 MiB，低于 26 MiB。
- preview.3 的备份导出/导入与 preview.4 双向互通在 Android 35 x86_64 模拟器通过；未做 Magisk / KernelSU / APatch 真机矩阵。preview.3 Release/tag 在 .4 完整核验后按单预览偏好清理；v3.0.11 稳定版保留。

### v3.0.13-preview.3（历史发布预览，已清理）

- preview.3 曾发布，tag `v3.0.13-preview.3` 指向 `77e291a150819a70d87c0af8458f1c603088e432`；在 preview.4 正式资产和哈希核验后，其 Release/tag 已清理。版本映射为 Root 模块码 `2023`、APK `versionCode=10118`；正式版 v3.0.11 不变。
- 本版更新器通过本地 mixed 代理检查与下载、保持失败关闭；同步收紧 Release tag、最终 packaged Manifest 安全检查，并固定 GeoIP / GeoSite 来源与 SHA-256。完整历史说明归档于 [PREVIEW_NOTES.md](PREVIEW_NOTES.md)。
- **历史边界**：preview.3 的旧构建统计和 22.76 MiB 记录不作为 preview.4 构建或体积证据；preview.4 体积与正式资产已由本轮工作流和发布后回读另行核验。

### v3.0.13-preview.2（已发布预览）

- 状态：**已发布预览**（prerelease），由 `Preview Build` 工作流从 main 提交 `320f8173e59576d7891ac824c262db68bccf936c` 发布；Release 提供 arm64-v8a 瘦 APK、普通 Root 模块、带管理器 Root 模块与 `SHA256SUMS` 四件套。发布前后状态分别更新，正式版 v3.0.11 不受影响。
- 更新渠道与版本身份：以校验后的 `tag_name` 判定版本，`name` 只作展示；正式/预览渠道各自严格筛选与排序，分页有界；资产不全明确提示并给发布页入口，不跨 Release 拼接。
- 更新包交接：受限 FileProvider 只暴露 `cache/updates/`，新增「保存 Root 模块 ZIP」与升级重启后「导出最近校验的 Root 模块」入口；明确「1 小时、最多 2 份」是有界缓存策略，不是永久持有保证。
- 文档一致性：新增离线检查 `tools/check_current_version_docs.py` 与注入漂移的回归测试，挂入现有 Python 验证流程；历史数值保留归档语境。
- 本版元数据 `PRE_VERSION_NAME=3.0.13-preview.2`、`PRE_VERSION_CODE=2022`，实际 APK `versionCode=10112`；正式线不动。**未做真机回归**，不晋升正式版。

### v3.0.13-preview.1（已发布预览）

- 修复更新包过早清理、地址显示开关返回后不重绑，以及 Python/Kotlin 版本码固定向量一致性；这三项是本轮回归基线，不是 preview.2 的新增成果。
- 预览名 `3.0.13-preview.1`，Root 模块码 `2021`，APK `versionCode=10106`；发布来源 tag/commit `7b21b3d87e4f080b05fd1a109bd19b71c66fad23`。
- 详细已发布说明随单预览策略清理，仅保留在本文件与 [版本对照](docs/current-version.zh-CN.md) 的资产快照里；未做真机回归。

### v3.0.12-preview.1（预览版）

- 内核核对：`SINGBOX_VERSION` 使用 `v1.15.0-alpha.13-reF1nd`（commit `17397d022647b73378705e1f91ff031dddaaec21`），为当前最新 1.15 预览；`libcore/go.mod` 的 sing / sing-tun / sing-quic / sing-vmess / quic-go 与该 tag 逐项一致，Go 1.25.5 未变。未引入稳定版内核或 1.14.x 回退。
- 自动选择启动先测速：URLTest 组启动时先完成一轮受限测速（上限 5s），首次选路依据真实延迟跳过不可用成员，不再先连列表第一个节点。
- 延迟测试超时统一：移除节点测速硬编码 5000ms，单节点与批量延迟测试共用高级设置里的 `speedTestTimeoutMs`（默认 8000，钳制 1–60s）。
- 应用内检查更新：只读本仓库 GitHub Releases，仅接受同一 Release 内的管理器 APK、Root 模块与 `SHA256SUMS`；提示两者必须同页同版更新，下载后逐文件校验 SHA256，校验通过才打开系统安装器，模块 ZIP 交由用户在 Root 管理器中安装，不静默安装。
- 出口 IP 探测沿用既有 `showLandingIp` 能力与首页卡片，默认开启，可在设置关闭。
- 工具链：Gradle 8.10.2 / AGP 8.8.1 / Kotlin 2.0.21 / compileSdk 与 targetSdk 35 保持不变。Gradle 9 + AGP 9 + Kotlin 2.2 + SDK 36 的升级因旧 `applicationVariants` 与内置 Kotlin 迁移未完成而整体回退，未混入本版。
- 版本元数据：`PRE_VERSION_NAME=3.0.12-preview.1`、`PRE_VERSION_CODE=2017`；预览 APK `10086`、Root 模块 `2017`，均高于 preview.3 的 `10083/2016`。
- 本版未经真机验证，不承诺覆盖升级后的数据保留、TUN 重启或模块状态读取；升级前请导出备份。

### v3.0.11-preview.3（稳定性预览）

- 基线包含 preview.2 tag `2fbe17f662`；保留当前主分支已有 UI，不重做全局布局。
- 将启动和配置主路径的磁盘查询移到后台；保留进程池启动所需主线程契约。
- 损坏、截断、尾垃圾和不支持格式的导入明确失败，不替换现有 bean、不修改数据库；复用原有导入/备份测试覆盖。
- 收敛内部读取超时、外部取消和启动终态错误的处理，保留模块失败原因；一次读取失败不改为未连接。
- 构建门禁依据 APK 与 Root 模块实物核验包名、签名、ABI、双渠道版本码、模块内容及 SHA256 清单；发布资产沿用同一次验证生成的候选文件。
- 预览发布仅能由 main 上的人工工作流发布，并需精确匹配已审查提交 SHA；普通推送不会公开发布。新预览资产校验完成后，才清理被替代的旧预览版，正式版保持不变。
- 详细范围和自动化验收门禁见 [preview.3 验收记录](docs/preview3-validation.zh-CN.md)。

### v3.0.11-preview.1（界面布局预览）

- 基于 v3.0.11 调整首页、节点与订阅列表、日志和设置页的留白、分组卡片及统一间距/文字样式。
- 保留奶茶粉与奶糖猫品牌、164dp 四态连接按钮；只改布局/资源 XML，不改 Kotlin 业务逻辑、代理策略、核心或 Root 模块。
- 本地 `assembleFdroidDebug`、预览单元测试、Android 测试 Kotlin 编译、38 项工具测试、安全检查、XML 解析和 `git diff --check` 均通过；未完成模拟器/真机运行截图与运行时回归。
- 预览包仍为 Android 12+ / arm64-v8a Root 瘦管理器，需配合同一发布页 Root 模块使用。

### 未发布：界面与精简优化（分支 `optimize/phase2`，基于 v3.0.10）

来源：本仓库本地分支 `optimize/phase2`，**未发布**；完整说明见 [下一版发行说明草稿](docs/release-notes-next.zh-CN.md)。

- **视觉**：Material 3 + 奶茶粉「奶糖猫」主题，颜色跟随主题与深浅色，圆角/间距/线性图标统一；首页 164dp 四态连接按钮（未连接/连接中/已连接/异常）配吉祥物与轻量动效；修复主题色选择不生效。
- **精简**：删除 D1–D10、D15、D16 共计十余类死入口、重复入口与瘦管理器不可用入口（每项独立提交）；低频设置下沉到「高级设置」；设置键与默认值均不变。D11–D14 保留。
- **行为修复**：首页模式按钮不再关闭分应用代理；打开分应用页不再自动开启；恢复节点页统一「+」；首页新增更新订阅。
- **稳定性**：Root 模块限次退避看门狗、退出原因落盘、断线五类原因、切网验活、节点健康检查（默认仅提示）；管理端读状态失败退避重试，不再误报未连接；日志页显示模块事件。
- **流畅度**：节点列表加载移出主线程、批量查询、减少整表刷新与首页重绘、geo 资源后台解压；可选 Macrobenchmark 模块。
- **未做**：Baseline Profile 文件、设置跨进程缓存、超大列表 DiffUtil。

### 3.0.10（正式版候选，尚未发布）

来源：本仓库独立分支 `release/3.0.10-stabilization`，**不是已发布 Release**。

- **版本码修正**：正式线从 `3.0.9` / APK `1810` / 模块 `362` 改为 `3.0.10` / `10055`（`2011 × 5`）/ `2011`，严格高于已发布 `.32` 的 `10050` / `2010`，消除降级；`PRE` 同步预置为 `.33` / `2012`（未发布候选，仅为满足既有「预览码 > 正式码」断言）。
- **同为瘦管理器**：正式构建带 `-PwanboxThin=true`，ABI 校验带 `--thin`，APK 不含 `lib/` 原生库，与 `.32` 形态一致。
- **版本规则收敛**：新增 `tools/version_code.py`（`×5` 与渠道判定的唯一规则）+ 9 条单测；两条渠道共用。
- **TLS 默认启用证书验证**：`allowInsecure` / `globalAllowInsecure` 默认 false，跳过必须显式开启；新增自签 / 过期 / 域名不匹配三类无效证书必须失败的 Go 回归测试与 Kotlin 默认值测试。澄清 Hysteria v1 `--no-check` 是「关闭版本更新检查」，不是 TLS 开关。
- **发布 CI 加固**：所有工作流固定 `ubuntu-24.04` / Go `1.26.10` / JDK 17 / NDK `25.0.8775105`；纳入 Go / Kotlin / Android / Python 测试、正式模块渠道与版本断言、APK 身份与 `.32` 跨版本签名比对、两个 ZIP 完整性、资产白名单、上传前后 SHA256、发布后资产回读、tag 与获批合并提交断言。
- **Root 模块归档上限**（已复现缺陷）：`data_update.go` 此前归档无限增长，现保留最近 5 份并拒绝符号链接，配 4 个 Go 行为测试。
- **建议优化未改代码**：`GlobalScope` / 页面生命周期、主线程数据库查询、订阅失败重试三项未复现缺陷，只补静态契约记录。
- **升级口径**：包名 / 签名 / 版本码满足覆盖安装的静态前提，但真机 D1–D10 全部未验证；推荐备份 → 卸载 → 安装 → 导入，**不承诺无损覆盖升级**。详见 [RELEASE_NOTES.md](RELEASE_NOTES.md)。

### v3.0.10-preview.32（预览版，2026-11-03）

来源：本仓库 Release（该 Release 与 tag 已按单预览策略清理，原链接现为 404），tag → `de59193`，4 个资产。

- 唯一已发布的公开版本；`versionName=3.0.10-preview.32`、APK `versionCode=10050`、Root 模块码 `2010`。
- 内核升级至 sing-box `v1.15.0-alpha.13-reF1nd`；管理器界面、代理策略与配置格式未改动。
- **瘦管理器**：APK 内 `lib/` 条目为 0，必须配合同发布页的 Root 模块使用；实测包名 `com.lit008834.pixel.wanboxforandroid`、签名证书 SHA-256 `80ecee…21f6`、`minSdk 31` / `targetSdk 35`。
- APK SHA-256 `4ec372492e0c9b54c091f0693bc416db6726e5cd727d936a6edee6e0b8aa0016`（`aapt` / `apksigner` 实测，见 `docs/current-version.zh-CN.md`）。

### v3.0.10-preview.31（预览版）

- 重排代理首页的连接状态、当前节点、路由模式、实时流量与运行概况；适配浅色/深色主题，数值对齐并将缺失数据显示为灰色占位。
- 保留连接开关、节点跳转和模式切换逻辑，不改配置格式或代理策略；按候选发行说明与 preview.30 同签名，可直接升级。
- 版本元数据：`PRE_VERSION_NAME=3.0.10-preview.31`、Root 模块版本码 `2009`、Android APK `versionCode=10045`；内核 `sing-box v1.15.0-alpha.11-reF1nd`。

### v3.0.10-preview.30（预览版，2026-11-01）

来源：本仓库 Release（该 Release 与 tag 已按单预览策略清理，原链接现为 404）。

- 修复订阅更新取消/超时处理、分组选择显示与网络诊断措辞；网络诊断不等同于完整 DNS 泄漏测试。
- 管理器版本 `3.0.10-preview.30`，Root 模块版本码 `2008`；该版说明签名不变、可覆盖安装，瘦管理器需配合同发布页的 Root 模块。

### v3.0.10-preview.16（预览版，发行说明日期 2026-10-20）

来源：本仓库 Release（该 Release 与 tag 已按单预览策略清理，原链接现为 404）。以下为发行说明摘要，不是本次文档更新重新执行的测试。

- 管理器更换签名密钥，旧管理器必须先卸载再安装，不能沿用旧版的覆盖升级保证。
- APK `versionCode` 改为历史峰值 1875 加提交数；发布版 `versionName` 去除 `-ci.<sha>` 测试后缀。
- 模块自更新清单改用固定 `update-index` 分支，避免 prerelease 通过 `releases/latest` 解析到正式版。
- 安装失败显示签名冲突/版本降级等处置说明，清理旧 Release 时同时清理旧 tag。
- 支持范围按该版说明为 arm64-v8a / Android 12+ / Magisk、KernelSU、APatch。对应 tag 是模块项目结构，不能由此推定 `main` 的全部功能已发布。

### v3.0.10-preview.6（预览版，2026-10-18）

作者：@author 雾晚

- **模块成为节点/订阅/配置的真实数据源**：新增 `store/nodes.json`、`store/subscriptions.json`、`store/config.json` 与 `store/meta.json`，原子写入，与核心生命周期解耦；核心停止或启动失败时数据照常可读写。
- **补全模块回环 HTTPS 管理接口**：新增 `/v1/nodes`（列表/新增/修改/删除）、`/v1/subscriptions`（列表/新增/更新/删除）、`/v1/config`（读取/应用）、`/v1/service/reload`、`/v1/service/autostart`、`/v1/data/prepare|finish|rollback|selection-finish`；鉴权仍为每安装独立 token + 自签证书钉扎 + 仅回环。
- **App 删除 `su` 传输层**：`ModuleApiClient` 请求层泛化并新增全部新端点方法，`RootModuleClient` 收敛为 HTTPS 门面；启停、切节点、配置应用与状态查询不再经 Root Shell。
- **配置改为意图下发**：App 不再生成完整配置快照，只提交路由、入站、DNS、实验项与资源文件，模块合并自身节点数据后生成完整 sing-box 配置并走校验、generation 与 Apply，失败保留上一份有效配置。
- 节点热切换、事件流优先/轮询兜底、六组设置与移除 Root 标识的界面成果均保持不变；包名、签名、数据库与备份格式兼容，可覆盖 v3.0.9 与 v3.0.10-preview.5。
- 预览版本 `3.0.10-preview.6`，模块版本代码 `368`，APK 版本代码 `1840`，内核 `sing-box v1.15.0-alpha.12`。

### v3.0.9（正式版，2026-10-12）

作者：@author 雾晚

- 四页 UI 重设计：仪表盘、节点、订阅、设置按浅灰简洁风格重做，去蓝去绿；节点页支持订阅筛选、分组标题、圆形选中标记与实时生效的列数/字号/间距/密度。
- 设置页提供分应用代理、Root 模块管理、DNS、路由规则、网络自动策略、主题外观、日志诊断、备份恢复与关于九个入口。
- 底部四个入口统一细线图标；上传、下载与累计流量使用服务回调，未连接时不显示旧采样。
- 正式版 `versionName=3.0.9`，元数据 `VERSION_CODE=362`，Android `versionCode=1810`，可直接覆盖安装。

### v3.0.8（正式版，2026-10-11）

作者：@author 雾晚

- 直连模式不再停止服务，修复模式切换自动回弹。

### v3.0.7-preview.15（预览版，2026-10-09）

作者：@author 雾晚

- 安装数据恢复逐步保存进度，确认失败后只完成剩余步骤，避免重复归档和重写已经提交的数据库。
- 数据恢复只在管理 App 主进程执行，后台磁贴不会同时执行恢复；保留安装器的原始选择、令牌和完整备份。
- 修复批量测速随页面销毁或取消后忙碌标记残留，在所有子任务结束后释放，避免阻塞后续数据处理。
- 修正订阅 WorkManager 服务进程配置；取消请求有 15 秒边界，失败时不绕过数据保护。
- 待处理状态不再误报缺少 Root 权限；恢复失败显示完整步骤和过滤后的错误代码，日志不写入备份或凭据。
- APK versionCode=1780，模块 versionCode=356；包名、签名、核心及数据格式保持兼容。

### v3.0.7-preview.14（预览版，2026-10-09）

作者：@author 雾晚

- 修复未完成“仅保留节点/全新安装”导致模块再次刷写失败：允许校验后的代码更新，继承原请求令牌和数据方式，保持节点/订阅及恢复事务安全。
- 正在执行数据事务时仍阻止更新；待处理期间不启动旧配置，不覆盖不同的数据选择，不重复执行已完成请求。
- 补齐安装恢复/冲突/重放回归测试和独立 R8 仪器测试入口；设置测试验证当前 Root 控制项，不恢复已删除的 App 网络控制项。
- 保留 preview.13 的立即节点切换、运行节点隔离、分应用自动应用及国内外分流预设。
- 修复模块内版本标记遗漏：由 nb4a.properties 自动生成，发布前校验两个模块包的版本及身份，不再依赖手工同步。
- 修正审查流程对已移除 v3.0.3 附件的引用，使用已下载校验的正式版 v3.0.6 ARM64 基线；不跳过校验。
- APK versionCode=1775，模块 versionCode=355；签名、包名、核心与数据兼容保持不变，可保留数据覆盖安装。

### v3.0.7-preview.13（预览版，2026-10-09）

作者：@author 雾晚

- 手动切换节点立即提交，绕过编辑合并窗口；连续点击使用有界顺序队列，以最后选择为准，同一节点可重试。进行中的原子应用仍完整结束，失败保留模块回滚。
- 模块回报实际运行节点，旧回报不再覆盖新的选择；切换期间不把旧节点的落地 IP 或通道延迟记到新节点。
- 分应用代理名单、白/黑名单模式及开关保存后自动合并应用；停止时只保存，不启动模块。
- 新增可选“国内域名/IP 直连，其余走代理”路由预设，复用已有 geosite/geoip 数据；保留自定义应用/节点规则优先级和 DNS 分流。
- 旧式纯 geosite/geoip 宽泛规则作为兜底，显式应用/域名/IP 规则先匹配；纯地理 IP 兜底前使用官方 resolve 动作，不复制参考项目私有字段。
- APK versionCode=1770；首次发布的模块包内遗留 preview.12/versionCode=353 标记，已在 preview.14 修正并增加自动同步校验。包名、签名、核心及数据格式不变。

### v3.0.7-preview.12（预览版，2026-10-09）

作者：@author 雾晚

- 规则、节点和设置的被动重载共用 400ms 合并窗口，不取消进行中的原子应用；停止时仅保存候选配置、不自启。
- 显式域名/IP/应用等规则优先于只有规则集条件的兜底规则，各层保留用户排序；自定义 JSON、DNS/防回环与全局模式边界不变。
- 删除“显示直连的速度”“速度通知更新间隔”及帮助条目，保留流量统计开关和历史存储兼容。
- IP 查询使用单调时间，新查询退休旧票据；补齐流量 tag、无效采样时间和溢出测试。
- 安装文档明确仅保留节点/订阅会清除路由和其他设置，保留全部为默认。
- APK versionCode=1765、模块 versionCode=353；保留原签名、包名、核心 pin 及两种 Root 模块包。

### v3.0.7-preview.11（预览版，2026-10-08）

作者：@author 雾晚

- 修复路由保存、删除、排序后只重启旧模块快照的问题：重新生成配置并原子应用，失败沿用原有回滚；停止状态不自动启动。
- 修复返回前台时模块状态和网速刷新等待 App 网络回调的问题；补齐规则独立节点及 endpoint 的真实流量统计。
- 修复落地 IP 缓存过期与后台取消：查询使用可取消的本地代理请求，拒绝旧请求回填与代理失败后的直连误报。
- 移除通知栏通知、停止/切换/重置控制按钮、订阅与测速通知及通知权限弹窗；启动时清理旧版通知。应用内控制、订阅更新和测速进度保留。
- 就绪后停止启动探测；相同配置避免重复写盘、校验与重启，空闲统计避免重复写入。
- 从管理 APK 排除模块专用的重复核心，保留 JNI 桥接和模块核心，继续使用原有压缩打包。保留包名、签名、数据格式及核心版本。
- Android APK versionCode=1760；模块 versionCode=352。提供 ARM64 管理 APK 及带/不带 APK 的模块包。

### v3.0.7-preview.10（预览版，2026-10-08）

作者：@author 雾晚

- 模块安装器使用音量上循环选择、音量下确认，支持保留全部、仅保留节点和订阅、全新安装。
- 带管理 APK 包可安装/覆盖更新或跳过；不带 APK 包不操作管理 App。
- 移除 App 内「模块更新数据」按钮，数据方式统一由安装器确认。全新/仅节点方式由配套新版 App 首次打开时先备份再完成事务，未完成前暂停连接。
- 修复重新打开 App 自动测速，移除状态栏生命周期及刷新回调中的静默测速；手动与节点批量测速保留。
- 热更新和标准开机共用请求令牌；已完成请求不会重复重置新数据，取消及读取失败不触发清理。
- 保持包名、原签名、数据库格式、核心 pin 和其余界面；公开管理 APK 与两个模块包均为 ARM64、Android 12+。

### v3.0.7-preview.7（预览版，2026-10-08）

作者：@author 雾晚

- 修复桌面应用图标退回 Android 默认图标：解除自适应图标前景的循环引用，恢复原有猫耳图标，保留启动入口及历史图标别名。
- 修复 VPN 跨进程 socket 保护接口接收的文件描述符副本未释放的问题；正常完成和回调异常均释放副本，拒绝不完整或多描述符请求，不关闭发送端原始 socket。
- 核验官方 sing-box v1.15.0-alpha.10 与 Android/Root 集成。核心版本保持不变；已包含的 GSO、UDP 和连接中断修复不重复移植，不宣称网速提升。
- 新增启动器资源循环回归测试、安装后图标加载/绘制测试与 SCM_RIGHTS 生命周期测试；保留现有网络监听、Root/VPN 分派、测速与路由行为。
- 预览版本 `3.0.7-preview.7`，Android `versionCode=1740`；公开 APK 为 arm64-v8a，最低 Android 12。


### v3.0.7-preview.6（预览版，2026-10-07）

作者：@author 雾晚

- 公开 APK 仅 ARM64；精确 R8 保留规则、中英文资源和重复图片去重，保留压缩原生库与 Root 加载。
- 修复前台服务失败传播、通知权限变化与熄屏刷新；自动订阅按各自到期时间安排，避免重新取消周期任务。
- Android 14+ 的 Root/本地代理补齐 specialUse 前台服务声明，VPN 类型与授权保持原样。
- 增加四并发、可取消、网络隔离缓存的真实 TCP RTT，排除 DNS/TLS；保留状态栏代理通道检测。
- 新建 URLTest 分组默认 600 秒、100ms、gstatic HTTP 204，不中断连接，保存的显式设置优先。
- WebDAV 复用安全客户端；保留签名、包名、用户数据、核心与全部协议。
- 使用桌面代理快捷方式时取消应用内二次确认；通过私有控制 Activity 保持外部调用隔离，系统 VPN/Root 授权保留。

### v3.0.7-preview.5（预览版，2026-10-06）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.7-preview.5)

- 取消高斯模糊，弹窗恢复原有 Material 效果；移除窗口模糊监听、模糊强度设置及相关实现。
- 保留现有主题和静态材质样式。

### v3.0.7-preview.4（预览版，2026-10-06）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.7-preview.4)

- **输入法直连并入路由规则**：移除设置中的独立开关；将已有选项迁移为普通应用直连规则并保留启用状态，可编辑、停用、排序和删除，删除后不会自动重建。路由调整后重新加载完整服务配置，避免快速切换节点时漏应用更改。
- **弹窗背景模糊**：新增 Android 系统窗口模糊效果及 0–25 强度设置（默认 12），用于主界面、订阅、路由和设置等弹窗；不支持低版本兼容模糊。
- **运行时资源与 TUN 身份处理**：减少后台未就绪时的空转和自动触发 GC，并完善按 TUN 实例报告本机身份的处理。
- 保持 sing-box 核心版本为 v1.15.0-alpha.10。

### v3.0.7-preview.2（预览版，2026-10-05）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.7-preview.2)

- 为工具栏、订阅信息卡和主题颜色弹窗加入轻量静态玻璃材质，以主题表面色、柔和渐变和细描边呈现；保留原有布局、导航、信息与操作。
- 适配浅色、深色、自定义主题色及系统取色；纯黑、纯白和减少效果场景使用实体底色，以保持文字可读。不使用实时模糊、截图合成或持续动画。
- 节点卡片、设置行、单双列选择和桌面小组件维持原有样式与行为。

### v3.0.7-preview.1（预览版，2026-10-05）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.7-preview.1)

- **电源锁管理**：加固 VPN、Root TUN 与代理服务的电源锁生命周期；避免重复持有，获取失败时回滚，释放异常时继续清理其他资源并保留可重试句柄。
- **设置整理与说明**：将常用模式和连接测速设置前置，后台相关选项归入“连接与后台”，低频分片设置收进核心设置；保留原有设置值和高级功能。补充中英文电量、内存、安全及自定义配置说明；WakeLock 与性能优先仍默认关闭。
- **延续修复**：包含 3.0.6 正式版的 VPN/Root TUN 应用分流修复。

### v3.0.6（正式版，2026-10-04）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.6)

- **应用分流修复：**修复包名和 UID 必须同时匹配、导致指定出站规则失效的问题；VPN 与 Root TUN 统一使用应用规则。包名暂不可解析时仍可使用有效 socket UID；共享 UID 保留全部关联包名，并支持在其他 Android 用户中识别已有包名规则。
- **规则语义保持：**同步修复应用规则的 DNS/FakeIP 分支，同时保留原有规则顺序、出站、反向条件和高级动作参数；不增加针对特定应用或域名的绕行规则。
- **网络与订阅处理：**隔离网络监听者异常，避免单个监听者影响其他监听者及后续通知；订阅强制 DNS 解析共享最多 5 个并发名额，取消更新后不应用迟到的解析结果，并保留既有解析路径、IP 偏好和 TLS 主机名。包含本版本前序预览中的备份、路由与仪表盘改进。

### v3.0.6-preview.3（预览版，2026-10-04）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.6-preview.3)

#### 网络切换通知更具容错性

- 修复单个网络观察者抛出异常后中断同轮其他通知及后续网络事件处理的问题。
- 隔离单个观察者的普通异常，使其他服务、核心和观察者继续收到网络变化。
- 保留既有 VPN/Root 网络监听、事件顺序和网络状态记账路径，不更改路由或网络权限。

#### 订阅强制域名解析更可控

- 多个订阅分组共享最多 **5 个**并发解析名额，避免同时更新时并发数叠加。
- 更新取消后，迟到返回的 DNS 结果不会写回节点地址；单个节点解析失败时仍继续处理其他节点。
- 保留 VPN + FakeDNS + 活动服务及 Root 的既有解析路径、Naive/IP 字面量跳过、IPv4/IPv6 偏好和 TLS SNI。
- 修正进度统计，仅计算真正需要解析的节点；失败日志仅记录异常类别，不包含节点地址或解析器错误正文。

### v3.0.6-preview.2（预览版，2026-10-04）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.6-preview.2)

#### 自动测速组与负载均衡组生命周期

- 修复自动测速组初始化不完整导致测速或代理请求触发空指针、后台进程反复退出的问题。
- 修复负载均衡组仍使用旧启动接口、成员未初始化并导致首次请求数组越界的问题。
- 对齐 sing-box alpha.10 的分阶段启动与资源回收流程；核心尚未初始化或已经关闭时返回明确错误。
- 停止时清理测速定时器、监听回调及受管理连接，避免服务关闭后再次创建测速定时器。

### v3.0.5（正式版，2026-10-03）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.5)

#### 便携备份与恢复

- 统一手动、分享、自动及 WebDAV 备份为 wanBox Android Backup JSON 格式 2，减少不同备份/恢复路径之间的格式不兼容。
- 导入前校验文件结构与引用，再以事务恢复；遇到错误或取消时回滚，避免留下部分恢复状态。
- 保留真实旧版备份的读取路径；对 JSON、ZIP、文件名、MIME、条目数量及解压大小设置边界，拒绝损坏或超限输入。
- 不改变 Room schema、备份范围或 WebDAV 凭据存储；日志不输出节点凭据或完整备份正文。

#### 首次批量测速

- 最多同时运行 **4 个**临时测速实例，每个节点网络探测预算为 **5 秒**。
- 使用 `http://cp.cloudflare.com/generate_204`；符合条件的临时核心/测速插件失败延迟 300ms 后最多重试一次，取消不写入失败结果。
- 已连接 VPN/Root 的测速入口、URL、超时及分派路径保持不变。

#### 路由规则与面板

- 增强高级路由规则编辑、字段校验与当前 sing-box 核心配置检查，并保留旧规则兼容。
- 包含 v3.0.5-preview.2 的规则编辑及内置 YACD 修复。

### v3.0.5-preview.2（预览版，2026-10-03）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.5-preview.2)

#### 高级路由规则编辑

- 改进规则编辑器，支持常用项、可折叠高级项、多行输入、现有 geodata 规则集选择，以及动作/匹配字段控件。
- 增加地址/CIDR、端口/范围、规则集与动作校验；保存前由当前 sing-box 核心校验配置及 Go RE2 正则，全匹配规则需要明确确认。
- 修正非路由动作携带 outbound、reject 方法字段、反转域名/IP 组合及多行 network 的配置生成问题。
- 保留规则 ID、排序、启用、出站、应用包名、自定义 JSON、导入及备份格式；不改变数据库版本。

#### 内置面板

- 包含内置 YACD 首次首页落点与本地 API 失败提示修复。

### v3.0.5-preview.1（预览版，2026-10-03）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.5-preview.1)

#### 负载均衡健康探测

- 修复业务 TCP/UDP 拨号耗时污染健康探测延迟的问题；普通 TCP/UDP 业务连接不再改变“最低延迟”策略的探测排序。
- 保留 VPN/Root TUN 现有测速、默认网卡初始化、防抖及服务清理路径。

### v3.0.4（正式版，2026-10-01）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.4)

#### 节点卡片与应用图标设置

- 移除设置页“修改应用图标”入口、选择弹窗、预览布局及切换图标代码；系统应用图标、启动/电视入口、历史启动别名和工具页快捷方式功能保持原样。
- 紧凑化双列节点卡片：标题中间省略，地址与流量单行，协议/状态在宽度允许时同排显示；状态最多两行，点击仍可查看完整错误或测速结果。
- 连接标记更紧凑，同时保留无障碍状态说明与菜单触控区域；切回单列恢复完整多行文本和原有间距。
- 继续保留手动列数选择，不按字体大小或窗口宽度自动退回单列。

### v3.0.4-preview.4（预览版，2026-10-01）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.4-preview.4)

#### 手动列数选择

- 修复菜单已选择“双列”但节点列表仍显示单列的问题。
- 手动选择双列时始终显示两列，手动选择单列时始终显示一列，不再因屏幕宽度或系统字体大小自动切换。
- 保留文字换行、无障碍点击区域与底部安全距离等已有布局优化。

### v3.0.4-preview.2（预览版，2026-10-01）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.4-preview.2)

#### 已连接服务测速

- 修复 Root TUN 已连接测速分派：按实际服务类型执行探测，不依赖可能尚未启动的应用进程核心；VPN 继续使用当前运行核心测速。
- Root TUN 探测前后检查连接状态、ready 文件、root 进程及连接实例；服务退出或切换期间返回的旧结果会被丢弃。
- 移除延迟显示的随机 ±2ms 偏移；失败、0 值、断开或服务/节点切换时清除旧延迟。
- 测速请求绑定当前服务、模式、节点、目标地址及超时；重复点击只保留一个在途请求，取消后不应用迟到结果。
- 保留现有地址/超时设置与批量测速路径；该延迟是 HTTP/HTTPS 响应头探测耗时，不是 ICMP ping。

### v3.0.4-preview.1（预览版，2026-09-30）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.4-preview.1)

#### 数据与服务生命周期

- 桌面快捷方式启停代理前增加确认；小组件控制改用应用内部接收器，避免外部广播直接修改连接状态。
- 补齐历史数据库迁移；升级失败时保留原数据库，并提供诊断导出入口。
- 备份恢复先检查全部记录，再将节点、分组、规则与设置放入同一事务，失败时完整回滚。
- 限制备份、订阅、ZIP、WebDAV 响应和扫码图片的读取大小，并清理已销毁页面引用。
- 服务清理等待流量任务与子进程结束；取消测速时同步取消核心网络请求。

#### 远程访问安全

- 订阅和 WebDAV 远程请求要求 HTTPS；内置面板加入认证，并限制外部 HTTPS 页面访问本地明文 API。
- 系统云备份要求客户端加密；不支持该能力时使用应用内手动导出和恢复。

### v3.0.3（正式版，2026-09-30）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.3)

#### 测速与 Root 模式

- 统一节点列表与 Root 底栏测速口径，计时到响应头并包含建连/TLS，不再采用预热后取低值的旧方式。
- Root 测速使用标准本地代理 HTTP 客户端，并为连接、认证与 TLS 使用总超时；默认测试目标进入当前代理，避免额外嗅探、预解析及分流绕行。
- 默认测试地址改为 gstatic generate_204；手动测速默认总超时 3000ms，组测试默认间隔 300 秒。
- 保留 Root 首次连接、切换节点及回退 VPN 的生命周期修复；测速失败不作为 Root 权限失效处理。

#### DNS、订阅与默认配置

- Fake-IP 增加 localhost、lan/local 及 NTP/time 排除规则；订阅更新过滤套餐与推广类条目并清理 Emoji。
- 对完全相同的完整协议配置去重，同时保留地址相同但认证、TLS 或传输参数不同的有效节点。
- 新安装本地代理默认端口为 7890；升级保留现有端口和自定义测速地址。
- 提供本地代理/TUN Fake-IP JSON 模板、中文设置指南及离线订阅清洗脚本。

### v3.0.3-preview.4（预览版，2026-09-29）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.3-preview.4)

#### Root TUN 连接与测速

- 修复 Root TUN 首次连接和切换节点时旧启动任务与旧进程争用的问题。
- Root 模式测速改经本地代理测试当前核心，避免 FakeIP 被直连请求误判；本地代理关闭时使用独立节点测试。
- 节点或配置失败时保留 Root 模式；仅 Root 权限或本地运行环境不可用时回退 VPN。
- 回退 VPN 后立即刷新服务连接，不必退出应用再打开。

### v3.0.2（正式版，2026-09-29）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.2)

#### 浅灰主题配色

- 修复选择“浅灰”底色后主题高亮和颜色标记仍显示亮蓝色的问题。
- 浅灰模式下按钮、图标、选中状态和对话框统一使用灰色系；蓝色预设仍可单独选择。

### v3.0.2-preview.1-app-id.10（预览版，2026-09-29）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.2-preview.1-app-id.10)

#### 独立应用身份与主题自定义

- 为 wanBox 启用独立应用包名 `com.lit008834.pixel.wanboxforandroid`，与使用 `com.ownbox.app` 的 OwnBox 分开安装和更新。
- 增加主题颜色网格与自定义 HEX 色值选择，并检查快捷方式目标，避免资源优化后引用失效。

### v3.0.1（正式版，2026-09-28）

[完整发行说明](https://github.com/lit008834-pixel/wanBoxForAndroid/releases/tag/v3.0.1)

#### 品牌与界面

- 应用显示名称改为 **wanBox**，并采用亮蓝色主题。
- 修复修改 MTU 后返回节点页的问题。

## OwnBox 历史来源记录（wanBox 独立维护前）

> wanBoxForAndroid 从 OwnBoxForAndroid 早期代码基础发展而来，现由本仓库独立维护代码、版本发布与功能路线。以下仅保留项目起源相关的 OwnBox 历史版本记录，不代表当前 wanBox 版本的功能状态；当前项目定位见 [README](README.md)。

### OwnBox for Android v2.9.0 正式版

##### 1. 新加的功能等
* 侧边栏 Sing-box 仪表盘支持自定义面板链接与主流预设切换
* 仪表盘新增集成 Zashboard 与内置 Yacd 预设
* 策略组支持一致性哈希（consistentHash）策略
* 策略组新增最低负载（leastLoad）调度策略
* 策略组新增随机选择（random）调度策略
* 策略组新增轮询（roundRobin）调度策略
* 节点操作菜单新增独立 URLTEST 单节点测速功能
* 分组列表菜单新增删除功能与状态自动重置
* 自定义分组与全部节点标签置顶卡片实时展示节点数量
* 控制中心快捷开关磁贴支持从任意状态直接启停代理

##### 2. 优化和修复
* 修复连接过程中切换 WiFi 与移动数据时断联或无法自动重连的问题
* 修复下拉控制中心快捷开关启动时后台容易被系统终止的问题
* 修复路由设置中自定义规则与分流预设不生效的问题
* 修复路由设置与代理应用设置中的绕过应用和代理应用分流失效问题
* 修复设置中 MTU 设置为 1500、9000 或自定义数值时不生效的问题
* 修复设置页面清除缓存后返回主页导致的落地 IP 卡片与连接按钮重叠问题
* 修复仪表盘加载时误报连接错误需要手动二次提交的问题
* 修复策略组设置中除最低延迟外的多种策略退化失效问题
* 修复轮询策略在具有目标域名时粘滞固定节点的问题
* 修复最低负载策略在并发较小时被目的哈希覆盖的问题
* 修复策略组探测任务在非最低延迟策略下的状态污染问题
* 修复 IPv6 优先模式导致 IPv4 节点无法使用的问题
* 移除前置路由对 Fake-IP 强制触发解析的异常逻辑
* 优化远程 DNS 代理出站连接策略与安全通道
* 完善双栈环境下节点服务器域名解析与快速容灾回退
* 优化直连与绕过出站在 IPv6 优先模式下的自适应双栈
* 完善 Fake-IP 在仅 IPv6 模式下的查询类型与地址过滤
* 修复订阅更新批量域名解析中的地址排序逻辑
* 优化策略组延迟探测基准与真实往返时延测量
* 修复策略组节点并发探测异常导致的误报超时
* 移除针对非最低延迟策略的过激动态超时设置
* 优化最低延迟策略出站优先级与调度效率
* 增加策略组探测容灾机制防止网络抖动误判
* 移除抽屉导航冗余的网络工具菜单组并精简底层代码
* 重构抽屉导航结构并将 Sing-box 实时网络仪表盘置于工具下方
* 保持仪表盘与 Clash API 开启状态无缝联动显示
* 修复未分组状态下自定义分组清空后无法删除的问题
* 优化内核零拷贝传输吞吐量与性能表现

### OwnBox for Android v2.8.15 预览版 (v2.8.15-preview)

* 侧边栏「Sing-box 仪表盘」全面支持自定义面板链接与主流预设一键切换：
  - 深度适配全新现代轻量面板 Zashboard (`https://board.zash.run.place/`)，开箱即用，界面视觉精致现代
  - 内置快捷面板预设选择：Zashboard（现代推荐）、内置 Yacd（官方离线轻量）及自定义 URL
  - 启用 WebView 混合内容放行（Mixed Content Always Allow），彻底解决 HTTPS 外部面板访问本机 HTTP Clash API（127.0.0.1:9090）被系统拦截的问题
  - 智能探测并自动完成 Zashboard 初始连接与自动提交（自动消除短暂误报的连接报错浮窗），持久记忆直达仪表盘主页，免去重复点击提交
  - 工具栏新增一键刷新按钮与当前活跃面板状态副标题指示，支持随时切换面板与一键恢复默认
* 递增版本号至 2.8.15 预览版（versionCode 318），支持无损覆盖升级安装

### OwnBox for Android v2.8.14 预览版 (v2.8.14-preview)

* 彻底修复策略组设置中除“最低延迟”外的 4 种策略（最低负载、随机选择、轮询、一致性哈希）不起作用并退化为最低延迟的问题：
  - 严格保障 5 种策略各行其道：最低延迟 (leastPing)、最低负载 (leastLoad)、随机选择 (random)、轮询 (roundRobin)、一致性哈希 (consistentHash)
  - 完整保留“最低延迟”原有的高效测速探测、容差防抖与快速故障转移机制，体验与原版完全一致
  - 修复“轮询 (roundRobin)”在具有目的域名/IP 时错误进行目的哈希导致固定节点粘滞的问题，恢复为纯正的按连接请求顺序轮换分发
  - 修复“最低负载 (leastLoad)”在连接数较小时被目的哈希强行覆盖的缺陷，严格依据节点实时活跃连接数（activeConns）调度，同负载节点平滑均匀分配
  - 移除针对非最低延迟策略的 800ms~2000ms 过激动态超时，避免正常海外节点因跨境握手耗时被误判超时并降级，确保所有健康节点享有平等的调度与建连机会
  - 隔离周期性 URLTest 探测任务，仅在“最低延迟”策略下激活背景测速，防止非延迟策略被测速延迟与状态污染
* 递增版本号至 2.8.14 预览版（versionCode 317），支持无损覆盖升级安装

### OwnBox for Android v2.8.13 预览版 (v2.8.13-preview)

* 彻底移除“网络工具”菜单组及其包含的 IP 纯净度检测、流媒体解锁检测、连通性测试 3 项功能，精简抽屉导航并清理底层冗余代码与测试逻辑
* 重构抽屉导航结构，将 Sing-box 实时网络仪表盘移至“日志和工具”下方（即位于“工具”正下方、“Telegram 官方频道”正上方）
* 保持与 Clash API 开启状态无缝联动（未开启 Clash API 时自动隐匿仪表盘，开启后在“工具”下方展现）
* 递增版本号至 2.8.13 预览版（versionCode 316），支持无损覆盖升级安装


### OwnBox for Android v2.8.12 预览版 (v2.8.12-preview)

* 彻底修复 IPv6 路由“优先”模式导致 IPv4 节点无法使用的严重问题
* 移除前置路由中对 Fake-IP 强制触发 `action: resolve` 的错误逻辑，保留原始域名由节点远端自适应解析与回退，绝不向纯 IPv4 节点强推无法路由的 IPv6 裸地址
* 优化远程 DNS（dns-remote）代理出站连接策略，在双栈与 IPv6 优先环境下使用安全通道，彻底消除纯 IPv4 节点下远程 DNS 超时挂死故障
* 完善节点服务器域名解析策略（domain_strategy_for_server），在“IPv6 优先”模式下优先通过 IPv6 连接双栈节点，并在 IPv6 不可用时自动在 300ms 内平滑回退 IPv4
* 直连与绕过（Direct / Bypass）出站在“IPv6 优先”模式下支持 prefer_ipv6 并自动回退，国内直连流量自适应双栈
* 完善 Fake-IP 在“仅 IPv6（ONLY）”模式下的 query_type 与地址范围过滤，严格保障 IPv6-only 语义
* 修复订阅更新批量域名解析中的地址排序逻辑，确保 ipv6First 模式正确优先选取 IPv6 地址
* 递增版本号至 2.8.12 预览版（versionCode 315），保障现有配置无缝覆盖升级


### OwnBox for Android v2.8.11 预览版 (v2.8.11-preview)

* 架构全面回退还原至 v2.8.9 经典版本，恢复原版策略组与落地 IP 探测机制
* 保持原版纯粹直接的节点交互习惯，确保极致性能与绝对稳定
* 递增版本号与构建编号（versionCode 314），支持直接覆盖升级安装且无损保留现有全部节点、订阅与配置

### OwnBox for Android v2.8.9 预览版 (v2.8.9-preview)

* 优化策略组延迟测试基准，采用真实往返时延测量并消除虚高延迟
* 修复策略组节点并发探测异常导致的误报超时与节点失效
* 优化最低延迟策略出站优先级，优先调度已实测的健康低延迟节点
* 增加策略组探测容灾机制，防止网络瞬态抖动误删节点有效历史
* 优化策略组出站动态超时与快速故障转移，大幅缩短连接重试等待
* 完善策略组接口定义并支持 Dashboard 与外部控制器实时获取节点健康状态
* 修复未分组状态下自定义分组清空后无法删除的问题

### OwnBox for Android v2.8.8 预览版 (v2.8.8-preview)

* 分组列表菜单增加“删除”功能并支持自动清理节点与重置状态
* 节点操作菜单增加独立“URLTEST”单节点测速功能
* 修复 WiFi 与移动数据切换时连接未及时自动恢复的问题
* 自定义分组与全部节点标签置顶卡片适配并实时展示节点数量
* 修复用户自定义路由规则优先级与动态重载生效问题
* 负载均衡新增 leastPing 最低延迟调度策略并优化建连效率

### OwnBox for Android v2.8.7 预览版 (v2.8.7-preview)

* 新增一致性哈希（consistentHash）策略组并支持会话保持
* 修复策略组页面底部“添加服务器配置”按钮被手势导航栏遮挡问题
* 优化内核零拷贝传输吞吐量与性能表现

### OwnBox for Android v2.7.0 正式版

* 软件与仓库全量更名为 OwnBox
* 修复彩色预设主题下节点卡片背景颜色溢出与混色缺陷
* 修复应用启动及界面填充中多处主题属性与颜色资源解析闪退
* 规范主题色彩系统为预设色彩矩阵，内置纯黑、纯白与经典预设色
* 修复暗色主题与纯黑模式下顶部标签、悬浮按钮及图标渲染对比度
* 修复顶部导航栏异常变黑与前景色反转，优化状态栏沉浸适配
* 重构节点多级操作与级联菜单，支持多格式二维码与链接快速分享
* 升级节点配置直接导出为文件（SAF）并支持多格式剪贴板复制
* 全面落地 Material Design 3 规范，重构圆角、边框、卡片与胶囊指示
* 修复 Remote DNS 路由规则穿透与域名解析异常，优化出站映射
* 修复 XHTTP、REALITY 及 Hysteria 2 协议在弱网及特定配置下的握手与断流
* 优化 Sing-box 实时仪表盘，完善连接多维排序与流式日志查看
* 修复负载均衡设置滑动与多选合并，优化测速观测间隔与参数展示
* 修复特定机场节点 URL Test 测速误报与连接被拒，优化低延迟探测
* 优化落地 IP 卡片静默刷新与旋转动画，加固 IPv6 虚拟 DNS 防泄漏

### Own for Android v2.6.4 预览版 (v2.6.4-preview)

* 修复测速时节点卡片、底栏与通知栏网速不实时同步的问题
* 修复设置中自定义路由资源后菜单折叠失效的问题
* 修复简单下载模式测速中断与结果不刷新的问题
* 修复部分机场节点 URL 测速误报超时或连接被拒的问题

### Own for Android v2.6.3 预览版 (v2.6.3-preview)

* 靶向修复特定机场节点 URL Test 测速误报（超时/EOF）问题并保持真实低延迟水准不退化
* 放大并发测速 Unix 域套接字保护超时与重试，彻底杜绝 QUIC/UDP 拒绝 (recvmsg: connection refused)
* 优化测速主探测与备用回退超时预算分配，避免协程过早超时中断
* 彻底修复负载均衡设置页面节点列表“半屏滑动”局限，实现全屏顺滑无障碍滚动
* 全面纠正侧边栏“教程文档”设置项文案（更正为“显示直连的速度”并明确手机通知中心提示）
* 教程文档新增“侧边栏网络工具”专题（连通性测试、流媒体解锁、IP纯净度，醒目标注仅供参考）
* 教程文档全量补齐桌面图标、本地备份、WebDAV云同步、流量图表、STUN穿透、DNS泄漏等全系统功能

#### 核心修复与体验优化

* **URL Test 测速误报修复与低延迟防退化保护**：
  - 针对特定机场中转节点不支持 HTTP HEAD 请求（返回 EOF、405、403）导致的测速假死/失败，在阶段一握手探活遇到错误时自动使用 HTTP GET 进行兜底预热；
  - 阶段二保活长连接复用算法继续严格保持，纯 1-RTT 网络往返时延测量机制维持在 ~150-250ms 的真实低延迟区间，零退化；
  - 修复多并发测速下向后台进程请求套接字保护（protect）的超时硬编码缺陷，将 100ms 放大至 2 秒并引入 3 次防抖重试，彻底杜绝 Hysteria 2 / TUIC 等 UDP 流量回环进 tun0 触发 QUIC 拒绝（recvmsg: connection refused）；
  - 优化主探测与备用回退探测（gstatic 204）的超时预算配比，并将外层协程等待时间放宽至 `connectionTestTimeout * 2 + 2500L`，确保备用探测链路完整执行。
* **负载均衡页面节点列表“半屏滑动”彻底修复**：
  - 重构 `layout_balancer_settings.xml`，采用固定 Toolbar + `NestedScrollView` 整体协同滚动架构；
  - 彻底解除 RecyclerView 底部高度受限的布局约束，上滑时顶部各项参数设置自然顺滑滚出屏幕，节点列表撑满全屏，带来沉浸式的大列表操作空间。
* **侧边栏“教程文档”纠错与全功能覆盖完善**：
  - 修正“用户界面设置”中文案，精准更正为“显示直连的速度 (showDirectSpeed)”，详细阐明其在“手机通知中心”中展示非代理流量速度的防偷跑机制；
  - 新增“侧边栏网络工具”独立章节，系统化阐述“连通性测试”、“流媒体解锁检测”、“IP 纯净度检测”三大工具，并醒目标注“**这 3 个功能仅供参考**”；
  - 全量补齐桌面图标定制、本地配置备份恢复、WebDAV 云同步、实时流量图表、STUN NAT 穿透、DNS 泄漏检测、负载均衡调度策略等全 APP 系统功能说明；
  - 严格保持【功能说明】、【优劣分析】、【设置推荐】（最稳为原则）三段式排版并健全内置搜索过滤索引。

### Own for Android v2.6.2 预览版 (v2.6.2-preview)

* 修复负载均衡自定义测试 URL 说明汉化与动态展示逻辑
* 规范观测间隔时间单位 (s) 与动态数值展示
* 优化负载均衡节点列表滑动交互为全屏展开
* 新增侧边栏教程文档入口及全设置项深度解析

#### 核心修复与体验优化

* **负载均衡“自定义测试 URL”汉化与动态展示逻辑**：
  - 修复多语言字符串缺失，将说明文字恢复为准确易读的中文描述；
  - 增加动态 SummaryProvider：未设置时显示中文引导说明，配置 URL 后自动隐藏说明文字并直接展示所设链接。
* **“观测间隔”数值动态展示与单位规范化**：
  - 标题后缀统一使用字母 `(s)` 明确标注秒数单位（如 `观测间隔 (s)`）；
  - 增加动态展示逻辑：未自定义时直观显示默认数值 `300s`，已自定义时标题下方直接展示用户设定的具体数值，消除长串冗余文案。
* **负载均衡服务器列表滑动交互优化（半屏改全屏）**：
  - 升级布局为 `CoordinatorLayout` + `AppBarLayout`，保持顶部 Toolbar 导航与保存按钮常驻；
  - 顶部设置区域支持协同折叠滑动，向上滑动节点列表时设置区域平滑折叠，使节点列表顺畅撑满全屏，大幅改善浏览与操作体验。
* **侧边栏新增“教程文档”入口及内容体系构建**：
  - 在侧边栏“Telegram 官方频道”与“关于”之间新增“教程文档”入口，图标与间距精细对齐；
  - 系统化覆盖 APP 全量 8 大分类、50+ 项设置，严格按照【功能说明】、【优劣分析】、【设置推荐】三段式结构系统化排版；
  - 推荐原则以“最稳定”为绝对核心，并配备顶部快速即时搜索过滤。

### Own for Android v2.6.1 预览版 (v2.6.1-preview)

* 优化落地 IP 卡片就地静默刷新与负载均衡策略实时联动
* 加固 IPv6 路由规则与虚拟 DNS 防泄露机制
* 修复单节点删除触发重复确认弹窗的问题
* 修复免重载切换节点（Selector）开关偶发失效的问题
* 规范观测间隔（Interval）的秒数单位与默认参数提示
* 优化 URL 测速链路与真实网络连通性对齐

#### 核心修复与体验优化

* **负载策略同步与落地 IP 卡片实时刷新失效修复**：
  - 点击底部状态栏刷新按钮直接就地静默触发实时测速与 IP 查询，并辅以 360° 平滑旋转动画，彻底消除额外弹窗打扰；
  - 强制刷新时显式清空旧缓存与销毁客户端连接池，杜绝 TCP Keep-Alive 导致复用旧出口节点历史 IP；
  - 落地 IP 详情弹窗调整为长按触发，满足精细查看需求。
* **IPv6 路由规则配置与防泄露机制加固**：
  - VPN 虚拟网卡声明补齐 IPv6 虚拟 DNS 服务器地址，杜绝 Android netd 将 AAAA 解析旁路至物理网络造成泄漏；
  - 禁用 IPv6 模式下在内核路由顶层强制域名解析策略锁定为 `ipv4_only` 并拒绝 IPv6 流量及 AAAA 查询，杜绝远端节点建立双栈出站连接；
  - 仅 IPv6 模式下强制单栈 `ipv6_only` 解析并阻断 IPv4 流量。
* **单节点删除“双重确认”弹窗 Bug 消除**：
  - 移除操作菜单与删除方法之间的重复确认对话框，收口为单次确认；
  - 保留对正在运行中节点的删除拦截与友好提示。
* **“启用 selector（免重载切换节点）”开关与配置联动修复**：
  - 统一 selector、urltest 与 loadbalance 出站标签为 `TAG_PROXY` ("proxy")，与 Go 核心层严格对齐；
  - Go 内核层增加 selector 实例自动遍历查找容错；
  - 分组配置保存后若服务处于运行中，自动联动触发内核平滑重载。
* **观测间隔 (Interval) 数值单位与 UI 提示规范**：
  - 全面规范所有多语言 strings 与设置界面提示为“观测间隔 (秒)”；
  - 校准默认值为 300 秒，下发内核配置时加入 10 秒下限安全保护，防止高频测速打满连接。
* **测速链路与实际网络连通性对齐**：
  - 测速模式下保留 `dns-remote` 经节点自身出站远端解析，消除本地 ISP DNS 污染造成的测速假死或本地解析成功的假通；
  - Go 内核层严格校验 HTTP 响应状态码，状态码 `>= 400` 时明确抛出错误，防止报错页面被误判为极低延迟。

### Own for Android v2.6.0 正式版

* 增加应用名称正式更名为 Own
* 增加设置页面分类折叠与手风琴展开交互
* 增加应用图标与通知栏快捷开关自适应系统深浅色主题
* 增加多规格纯净液态玻璃桌面快捷开关小组件
* 增加主页置顶机场订阅资产信息卡片
* 增加全自由自定义主题色与纯白模式
* 优化 URL Test 测速与网络握手延迟准确度，消除虚高
* 优化控制中心快捷开关磁贴图标尺寸适配
* 优化主页底部落地 IP 与实时速率排版
* 优化节点卡片操作菜单与重复节点清理逻辑
* 修复 Hysteria 2、TUIC、WireGuard 协议连通性与测速异常
* 修复批量更新订阅时的并发冲突与闪退崩溃
* 修复剪贴板导入节点时的强制去重缺陷
* 修复禁用 IPv6 时的流量与 DNS 泄露问题
* 隐藏设置中冗余的“忽略电池优化”选项

#### 核心修复与体验重构

* **系统控制中心（Tile）快捷开关图标放大适配**：
  - 针对原生四柱主体在通知栏磁贴圆圈中偏小的问题，进行精细边界提取与居中放大重绘，将四柱主体高度占比提升至 ~76%（居中约 390px，留白缩减至合理的 ~60px）；
  - 适配输出高对比、抗锯齿纯白单色透明矢量风格 `ic_throne_tile.png` 及 `ic_launcher_monochrome.png`，与系统手电筒、蓝牙、飞行模式等原生开关视觉尺寸完美平衡。
* **设置界面折叠式 UI 全面重构（参考 V2RayNG）**：
  - 将设置页面由扁平冗长的平铺列表重构为 8 个独立的折叠分类组：用户界面设置、VPN 设置、模式与入站设置、核心设置、DNS 设置、分片 (Fragment) 设置、连接观测设置 (Observatory)、进阶设置；
  - 引入原生支持展开/收起的分类组件 `ExpandablePreferenceCategory`，默认全部处于收起状态（一屏尽览，清爽规范，严格对齐 V2RayNG 交互标准）；
  - 支持手风琴/自由折叠交互与动态主题色箭头（`˅` / `˄`）指示；所有内部 Key、DataStore 持久化及子项动态联动规则完整保留无损。
* **“忽略电池优化”设置项的静默隐藏**：
  - 从设置页面的可视列表中彻底移除“忽略电池优化”选项，消除界面冗余；
  - 保持后台常驻与服务运行时的静默电池优化兼容检测机制，不在前台设置 UI 打扰用户。
* **全局软件 App 名称更改**：
  - 面向用户的显示名称全面由 `OwnBox` 统一更新为 `Own`（如桌面图标名称、应用长名称 `Own for Android`、小组件选择器标签 `Own 1×1 / 2×2 / 4×1 / 4×2`、崩溃日志标题等）；
  - 严格保持内部代码包名（`moe.nb4a` / `com.ownbox.app`）及代码仓库工程结构不变。

### Own for Android v2.5.8 预览版 (v2.5.8-preview)

#### 核心修复与体验优化

* **全新应用默认图标与系统深浅色主题无缝自适应**：
  - 应用默认图标全面升级为全新四柱竖条设计（浅色模式采用纯白背景配海蓝/青蓝竖条，深色模式采用深空黑夜背景配亮蓝渐变竖条，出厂默认为浅色背景）。
  - 下拉控制中心（Quick Settings Tile）磁贴图标全品牌规范统一：升级为纯白单色剪影矢量透明风格（`ic_throne_tile`），与新版默认图标样式严格对齐。
  - 系统主题自适应无缝切换：当处于“动态”（默认）模式时，图标随系统深浅色主题无缝自动切换；通过 `DONT_KILL_APP` 标志位与异常防御性保护，切换过程丝滑流畅，绝不闪退崩溃，绝不打断或杀死后台正在运行的 VPN 服务。
* **清理“修改应用图标”设置中的冗余选项**：
  - 彻底清理移除万圣节、赛博朋克、粉红、德鲁伊、红色、俄罗斯方块、胡桃、芙宁娜、雷电将军、甘雨共 10 个冗余动漫/杂色图标选项及对应资源与清单声明；
  - 保持精简纯粹的 9 款核心质感图标：动态（自适应系统主题）、浅色模式、深色模式、旧版 NekoBox+、NekoBox、午夜、天空、黑白、文本。
* **全局 URL Test 节点测速延迟算法对齐与虚高消除**：
  - 重构内核测速探针，全面对齐 Throne 业界主流的两阶段长连接保活（Keep-Alive Warm Probe）算法；
  - 阶段一完成目标端建链与 TLS 握手并保留至连接池，阶段二通过复用长连接发起极轻量 HTTP HEAD 探测，测得纯 1-RTT 真实物理往返时延（~100-180ms），彻底消除冷启动建链开销造成的 350-500ms+ 虚高读数。
* **主页底部落地 IP 卡片 HTTP 握手延迟校准**：
  - 彻底解耦落地 IP 查询（GeoIP API 下载解析整体耗时）与网络握手延迟，防止 ~372ms 的 API 接口解析耗时污染握手延迟指标；
  - 统一由 `urlTest()` 内核探针精确测量真实的 HTTP/HTTPS 握手往返延迟，使主页底部卡片延迟回归真实的 150-170ms 区间（严格对齐 Throne 的 163ms 表现）。


#### 核心修复与体验优化

* **HY2 节点 TCP Ping 与 URL Test 连通性彻底修复**：
  - 剔除 `HysteriaFmt` 中硬编码的错误 `alpn = ["h3"]` 配置，解除与 Hysteria 2 协议标准 ALPN 冲突导致的 `EOF` 握手阻断；为 Hysteria 1/2 与 TUIC 全面引入 `serverAddress` 智能 SNI 兜底策略。
  - 废弃已失效且会产生 3 秒超时挂起的伪造 QUIC 协商包探测，对纯 UDP 协议节点（HY2、TUIC、WireGuard）直接透传由 URL Test 高效测试，彻底消除 UDP 协议探测黑洞。
* **URL Test / TCP Ping 延迟严重虚高彻底消除与算法对齐**：
  - 移除 URL Test 启动前针对测试目标域名在未代理环境下的主线程阻塞式 DNS 预解析（`InetAddress.getAllByName`），消除测速启动排队与首节点卡死问题。
  - 内核层（libcore）测速机制无缝升级为官方 `sing-box` 原生 `urltest.URLTest` 链路标准（结合 `NeedHandshakeForWrite` 与高效 HTTP HEAD 探针），仅测量真实的代理网络往返首包延迟（TTFB），彻底消除 2000ms+ 虚高读数，测速数值精准对齐主流客户端（~150-300ms）。
  - TCP Ping 计时严格隔离：将 `InetSocketAddress` 域名解析前置于计时器外，仅精确测量纯 TCP 三次握手 RTT 时间；并为测速并发协程增加超时安全保护。
* **落地 IP 详情弹窗底部按钮颜色冲突与对比度优化**：
  - 彻底重构“复制信息”、“重新测速”及“完成”底部按钮的主题色与文字对比度适配；
  - 描边线框按钮采用清晰的主题色高对比文字、图标与边框，主要操作按钮采用主题色背景搭配白色文字，全面消除浅色、纯白、深色及 AMOLED 黑色主题下的按钮隐形与不可见问题。

### OwnBox for Android v2.5.6 预览版 (v2.5.6-preview)

#### 核心修复与体验升级

* **主页底部落地 IP 卡片加高与两行排版**：底部状态栏高度参照 Throne 适度加高，右侧延迟全新重构为清晰的上下两行排版（上行严格独立展示“HTTP/HTTPS 握手延迟”，下行加粗展示具体延迟数值），彻底解决系统大字号下的文本截断与字串拼接错位。
* **路由与规则资源更新 403 频控绕过与提示**：直连 GitHub Releases 官方下载地址，彻底绕过 GitHub REST API 60次/小时的未认证 403 速率限制，并补充完善检查更新、更新成功与失败的友好 Toast 状态通知。
* **节点去重逻辑重构（保留首个/选中项）**：彻底重构右上角“删除重复的服务器”功能，保留各重复组的首个（或当前选中的）节点，仅安全剔除多余冗余节点，并平滑迁移当前选中状态与同步刷新列表。
* **URL Test 测速延迟虚高与算法对齐**：全面对齐官方 sing-box 及 Throne 测速标准，改用显式出站拨号建立隧道后单次 HTTP GET 精确测量 TTFB 延迟（~150-350ms），彻底消除包含冷启动建链的 1000~2000ms+ 虚高读数。
* **Hysteria2 与 TUIC 测速 EOF 及死锁修复**：消除人工设置的 `udpSemaphore(2)` 并发瓶颈，加入超时熔断保护，防止异常节点阻塞整队；彻底杜绝在已关闭 QUIC 流上重用连接导致的 EOF 伪失败。
* **Trojan 节点 URL Test 可用性修复**：修复构建 Trojan 出站时缺失 TLS enabled 与 server_name/SNI 导致的握手协商失败。
* **IPv6 禁用开关泄露与黑洞拦截**：解决 Android VPN 服务未捕获 IPv6 导致的物理网卡直连泄露，在 VPN 顶层完整接管 IPv6 路由与地址，并在 sing-box 内核层严格阻断并丢弃所有 IPv6 流量及 AAAA 查询。
* **极端白底与纯黑/AMOLED 主题对比度校准**：全面优化落地 IP 详情弹窗等界面在纯白和暗黑/AMOLED 模式下的背景、边框与文字对比度，文字清晰锐利易读。

### OwnBox for Android v2.5.5 预览版 (v2.5.5-preview)

#### 核心修复与生命周期稳定性

* **订阅批量更新闪退修复 (Fragment Lifecycle)**：彻底修复在订阅分组列表点击“一键更新所有订阅”时，因用户离开页面或页面切换导致 Fragment 解除绑定（Detached）而抛出 `java.lang.IllegalStateException: Fragment not attached to an activity` 的致命闪退问题。
* **全局异步通知与生命周期防御性加固**：全面重构 Fragment 提示组件，新增 `safeSnackbar` 安全派发机制与全局活动回退兜底，针对所有后台并发任务、导入导出操作实施全方位生命周期安全保护，杜绝任何页面脱离导致的空指针与状态异常崩溃。

### OwnBox for Android v2.5.4 预览版 (v2.5.4-preview)

#### 核心修复与体验优化

* **剪贴板导入去重开关修复**：严格遵循设置中“去重（更新时移除重复配置）”开关状态，关闭时从剪贴板导入节点不再强制去重，彻底保留完整节点。
* **一键更新并发与异常隔离**：重构订阅列表“一键更新所有订阅”机制，改为多线程高并发同时更新，并引入单个订阅异常独立隔离保护，避免单链网络超时导致批处理崩溃中断。
* **URL Test 测速超时全面修复**：优化节点测速内核调用与预热逻辑，采用完整单轮端到端测量并在预热超时异常时自动无缝兜底，彻底解决测速大面积报 context deadline exceeded 缺陷。
* **IPv6 禁用开关彻底生效**：修复在设置中禁用 IPv6 路由解析失效的问题，全面强制 DNS 采用 ipv4_only 策略并拦截 AAAA 查询与 IPv6 路由规则。
* **节点扫描完整度校准**：移除与官方 NekoBox 冲突的节点名称过滤规则，杜绝有效订阅节点被错误误杀或吞掉，确保扫描入库数量完全一致。
* **Cloudflare Shadowsocks 连通性支持**：完善 SS v2ray-plugin 协议参数构造逻辑，规范注入 `;mux=0` 关键参数，彻底恢复 Cloudflare SS 节点的可用性。
* **主页置顶资产卡片数据严格同步**：统一主页置顶信息卡片与侧边栏分组列表的流量计算公式与 Room 实体数据源，彻底解决流量数据不同步与脱节问题。
* **主页底部状态栏排版防溢出**：加宽落地 IP 卡片可用宽度并微调上下行速率弹性权重与字号自适应区间，彻底杜绝高速下载时下行速率文字超出面板右侧边界。
* **节点操作交互升级**：移除易造成误触的长按手势操作，在每个节点卡片右侧增设明确的“三个点（...）”操作按钮，点击即呼出节点管理操作弹窗。
* **清理单分组冗余设置项**：彻底移除单个订阅分组设置中无实际作用的“自动优选 / URLTest”与“负载均衡 / Load Balance”冗余选项及相关配置绑定。

### OwnBox for Android v2.5.3 预览版 (v2.5.3-preview)

#### 核心修复与稳定性

* **修复批量更新订阅异常中断**：修复订阅列表点击“一键更新所有订阅”因单个订阅连接异常导致整体批处理中断报错的问题，实施循环内异常隔离机制并支持代理拉取失败自动无缝回退本地直连。
* **修复主页底部高速下行排版溢出**：重构主页底部落地 IP 状态栏为对称三段式弹性排版，增设中央悬浮按钮物理避让间距与动态字号缩放，彻底杜绝高速下载时下行速率文本超出面板右侧边界的排版 Bug。
* **校准主页置顶卡片流量资产数据**：重构流量解析优先级，优先读取订阅节点下发的真实用户流量信息（`Subscription-Userinfo`），彻底解决主页置顶卡片已用流量显示为 0 Bytes 的数据脱节问题，与侧边栏分组列表数据严格对齐。

### OwnBox for Android v2.5.2 预览版 (v2.5.2-preview)

#### 核心修复与体验优化

* **修复 HTTPS 测速 UNAVAILABLE 缺陷**：修复测速设置使用 HTTPS 链接（带 S）时右上角 URL 测试报 UNAVAILABLE 的问题，底层对齐 NekoBox 官方实现并支持双重回退兜底机制。
* **重构 URL Test 测速算法**：全面对齐 NekoBox 官方首字节计时 (TTFB)，在保证全协议高精度的同时还原真实低延迟。
* **重构主页底部落地 IP 卡片排版**：全面优化状态栏为两行式优雅紧凑布局，左侧并列网速、右侧延迟握手、下方独占全宽落地 IP，彻底解决文字截断与省略号挤压问题。
* **侧边栏设置全局默认 UA 出厂预设**：出厂预设设为高兼容稳定版（`NekoBox/Android/1.4.2 (Prefer ClashMeta Format)`），保留自由修改与重置能力，并加入订阅更新节点防误删安全保护机制。
* **卡片精简与资产数据统一**：彻底移除主页置顶卡片中的冗余进度条，统一流量数据展示单位与侧边栏分组列表一致，回滚侧边栏分组列表至初始稳定代码。
* **修复剪贴板导入去重逻辑缺陷**：修复从剪贴板导入订阅/节点时，即便关闭“去重”开关仍被强行去重的缺陷，严格遵循用户去重开关状态。
* **重构“去除重复的服务器”功能**：彻底解决右上角菜单“去除重复的服务器”点击无响应问题，实现基于物理连接特征的精准去重与数据库安全联动。

### OwnBox for Android v2.5.1 预览版 (v2.5.1-preview)

#### 核心修复与稳定性

* **分组标签滑动防回弹**：彻底修复在 VPN 运行中或启用负载均衡时，主页顶部左右滑动切换订阅分组被后台轮询与状态变更强制回弹原分组的问题，保障标签滑动顺畅自如。
* **状态卡片三行紧凑排版**：全面重构主页底部 Landing IP 状态栏为紧凑三行式布局，消除小屏或长地名下 HTTPS 握手延迟被文字截断或省略号遮挡的缺陷。
* **Hysteria2 与 TUIC 测速修复**：修复 Hysteria2 与 TUIC 协议节点在 HTTPS 测速下因 ALPN/H2 升级异常而错误显示 Unavailable 的缺陷，支持 UDP Fragment 与平滑回退。
* **UDP 协议 TCP Ping 探测支持**：针对 Hysteria2、TUIC 等纯 UDP 协议，新增 QUIC Version Negotiation 握手探测与物理 RTT 测算，并在超时后平滑兜底，彻底解决 TCP Ping 3000ms 超时报错。
* **去重功能深度修复**：彻底修复主页右上角菜单“去除重复的服务器”点击无响应的 Bug，剥离节点名称差异比较协议核心连接指纹，精准定位当前浏览分组并提供友好操作反馈。
* **订阅资产卡片与 UA 同步**：重构订阅资产卡片为三行对称排版，分离并完整展示“可用流量”与“已用流量”；打通节点回退提取与 Room 数据库双向持久化，消除主页卡片与抽屉分组数据脱节；内置预设新增推荐 UA（`NekoBox/Android/1.4.2 (Prefer ClashMeta Format)`）。
* **URL Test 测速算法官方对齐**：对标 NekoBox 官方测速核心，实施 TTFB（首包 Header 到达）即刻截断并切断 Body 读取，消除原本五六百至上千毫秒的虚高延迟，还原节点最真实网络质量。
* **机场名称智能识别**：完善订阅导入与更新时的机场名称提取逻辑，优先解析 RFC 5987 文件名与 User-Agent/URL 标识，彻底杜绝残留的“MY GROUP”默认分组名。

### OwnBox for Android v2.5.0

#### 全新功能

* 纯净液态玻璃多规格桌面小组件
* 流媒体、AI 与网络服务解锁检测全链路重构
* 网络安全与链路审计探测（Google 送中与 GFW 阻断检测）
* 订阅分组顶部资产信息卡片
* 全自由 HEX/RGB 自定义主题色与极简纯白模式

#### 交互与体验

* 顶栏长按直达分组设置
* 节点列表卡片精简与操作弹窗重构
* 订阅分组独立 User-Agent 设置与防覆盖锁定
* 失效节点自动软屏蔽
* 设置页偏好项视觉规范化（重构“修改应用图标”展示，移除突兀大色块）

#### 核心修复与稳定性

* VPN 核心长效后台保活
* 负载均衡流量统计校准
* 订阅资产卡片解析校准与回退探测
* 订阅导入防重复与自动改名
* 内核协议解析与连通性测试校正
* Room 数据库平滑迁移
