# 2026-11 借鉴项总对照（F1–F5）

基线：`origin/main` `303aa996`（行号均基于此提交）。参考项目版本以各自发布页为准。结论分三类：直接实施、评估后实施、不借鉴/待拍板。本文只记录结论与证据；实施项各自走独立 PR，均未合并。

## 总对照表

| 项 | 功能 | 参考来源与版本 | wanBox 现状与证据 | 结论 | 落点 PR |
|---|---|---|---|---|---|
| F1 | 备份 / 插件可执行任意程序的同类面排查 | Husi v2.4.3（2026-11-27），GHSA-q6pm-rh93-9hr5，修复提交 `dfba1c44` | 备份导入、插件调用、订阅与分享链接三个面均**不可达**：Bean 类与字段逐键白名单；外部程序只有 4 个固定插件 ID，参数为常量加 App 生成的路径；详见 `docs/ghsa-q6pm-rh93-9hr5-audit.zh-CN.md` | 不可达，只记录证据，不改代码 | #119 |
| F2 | 测速结果分列：延迟 / 出口 IP / 速度 | Throne 1.4.5（2026-11-26 发布） | 延迟和速度已经在 `ConfigurationFragment.bindTestResult()` 里分行显示；每个节点的出口 IP 在现有测试链路中没有数据来源（`libcore/speedtest.go` 的 `SpeedTestResult` 不含客户端 IP），只有当前节点的 `LandingIpCache`（60 秒） | 用户选 A：节点卡片把延迟、出口 IP、速度分成三项；出口 IP 只在已连接的当前节点显示，取自现有落地 IP 结果，其余节点留空；不新增外部请求 | 分支 `feat/testresult-split-exit-ip`（PR #126） |
| F3 | 订阅更新时保留本地自定义覆写，其余字段遵循订阅 | NekoBoxForAndroid 1.4.2（2026-02-09），提交 `01bf49f765` | **已等价**：`RawUpdater.kt` L277–L290 按「清洗后名称 + 去重哈希」匹配旧节点（找不到时退回只按名称），然后把旧节点的 `customOutboundJson` / `customConfigJson` 复制到新 Bean，其他字段一律取订阅。改动、代码和注释都与 NekoBox 1.4.2 一致；仓库从基线提交 `790f33e` 起就是这样 | 已等价，关闭，不改代码 | 无（本文记录） |
| F4 | 分享链接 / 剪贴板 / 批量导入的失败逐项报告 | Throne 1.4.5 发布说明「Improve share link import」 | 修改前：`ktx/Formats.kt` `parseProxies()` 每个协议分支都是 `runCatching { … }.onFailure { Logs.w(it) }`，失败的链接只写日志；未知 scheme 直接忽略；剪贴板自动提示导入全部失败时界面无任何提示（`MainActivity.kt` L270–L284） | 评估后实施：结束时显示成功 N 条、失败 M 条及每项原因，失败项不阻止成功项落库，不改协议解析规则 | 分支 `feat/import-per-item-report`（PR #123） |
| F5 | Shadowquic 出站与端口跳跃 | Husi v2.4.3（2026-11-27），要求 shadowquic v0.4.14+ | 内核与 App 都没有 shadowquic；端口跳跃与 Hysteria2 不同构（见下文） | **只评估，按当前前提不可做**，等用户确认 | 无 |

## F3 证据与边界

- 匹配与保留（`app/src/main/java/io/nekohasekai/sagernet/group/RawUpdater.kt`）：
  - L277–L285：先按 `SubscriptionCleanup.cleanName(displayName)` 加 `Protocols.Deduplication` 哈希匹配，失败时只按名称匹配。
  - L287–L289：`bean.customOutboundJson = existsBean.customOutboundJson`、`bean.customConfigJson = existsBean.customConfigJson`。
  - L291–L303：保留后的 Bean 与旧 Bean 比较，有差异就 `putBean` 更新，实体 ID 不变。
- 两个字段的用户入口：`ui/profile/ProfileSettingsActivity.kt` L308–L309、L324–L325；生效位置：`fmt/ConfigBuilder.kt` L1467、L2350。
- NekoBox 1.4.2 的提交 `01bf49f765` 删掉了各 Bean 的 `applyFeatureSettings()`（它会保留 `allowInsecure`、uTLS、Mux 等字段），改成只保留这两个 JSON 字段。wanBox 仓库里搜不到 `applyFeatureSettings`，现状与改后一致。
- 当前优先级（未写入 openspec 主规范，因为本项按「已等价」关闭）：
  1. 本地的自定义出站 JSON、自定义配置 JSON 优先于订阅。
  2. 其余字段（服务器、端口、凭据、传输、TLS 等）以订阅为准；用户在订阅节点上手动改过的这些字段，下次更新会被覆盖。
  3. 顺序 `userOrder` 以订阅为准。
- 边界：
  - 订阅端给节点改了名，而且去重哈希也变了，就匹配不上：旧节点按删除处理，自定义 JSON 不会带到新节点。NekoBox 也按名称匹配，行为相同。
  - 节点数缩水到七成以下（`isShrunkTooMuch`，L327）时只更新不删除。
  - 这条行为目前没有专门的回归测试。完整更新流程依赖 `SagerDatabase`，只能写成 androidTest。要不要补，留给用户决定。

## F4 说明

参考说明：Throne 1.4.5 发布说明只写了「Improve share link import」。对应提交 `0da43a7e76` 的内容是保留更多链接字段，不是逐项失败报告。本项的实施口径来自本轮工作词，wanBox 自己实现，不移植 Throne 代码。实施内容见 F4 的 PR 说明与 openspec `android-application`「手动批量导入逐项报告失败项」。

## F5 评估：Shadowquic 与端口跳跃（不写代码）

**① 固定内核是否已注册 shadowquic 出站：没有。**
- `libcore/box_include.go` L88–L135 的出站注册表里没有 shadowquic。扩展层出站只有 `customVless`、`juicity`、`customUrltest`、`loadbalance` 等。
- 固定内核 reF1nd `v1.15.0-alpha.13-reF1nd`（`17397d02`）：`constant/proxy.go` 的类型常量和 `protocol/` 目录都没有 shadowquic，全仓库 `*.go` 中检索不到 `shadowquic`。上游 SagerNet/sing-box issue #3140 中维护者表示，没人移植到 Go 就不考虑支持。
- 有 Go 实现可用：`exclavenetwork/sing-shadowquic`（GPL-3.0，sing 风格客户端，基于 `metacubex/jls-quic-go`），以及 mihomo `transport/shadowquic`。按 `libcore/protocol/juicity`（使用同一组织的 `sing-juicity`）的先例，可以在 libcore 扩展层注册，不动 fork，也不改 `SINGBOX_VERSION`。
- Husi 自己的做法是外部 Rust 插件：`plugin/shadowquic` 加 `buildScript/plugin/shadowquic.sh`，用 cargo-ndk 编译上游 Rust 二进制，由 `PluginProcess` 拉起。

**② wanBox 现有 Bean / UI 里有没有 shadowquic 的位置：没有，下面每一层都缺。**
- Bean 与 Kryo 序列化、`ProxyEntity` 类型 ID、`TypeMap`。
- `sq://` 分享链接解析与导出（`ktx/Formats.kt`）。
- `ConfigBuilder` 出站构建。
- 编辑界面。
- `PortableBackup.beanClasses` 白名单与 Root 快照分支。
- 内核出站：libcore 扩展层，或第 5 个插件 ID。
- 插件路线还要新增「外部可执行文件加配置文件」的执行面，与 F1 刚确认的「只有 4 个固定插件 ID」安全边界冲突，不建议。

**③ 端口跳跃配置形态是否与 Hysteria2 同构：不同构。**
- shadowquic v0.4.14 `shadowquic/src/config/shadowquic.rs` L409–L435：`port-hopping: { enable, interval, interval-jitter }`。文档注释是「Change client outgoing port randomly」，即**客户端源端口**随机更换，服务端仍是单个 `addr` 端口。Husi `ShadowQUICFmt.kt` 只写 `port-hopping.enable/interval/interval-jitter`，`serverPort` 是单个 Int。
- wanBox 的 Hysteria2（`fmt/hysteria/HysteriaFmt.kt` L284–L286、L326–L328）是 sing-box 的 `server_ports`（**目的端口范围列表**）加 `hop_interval`，`serverPorts` 字段是字符串范围。
- 两者语义、字段和 UI 都不能复用。另外，`sing-shadowquic` 当前源码里没有端口跳跃实现，仓库最近一次推送是 2026-11-09，早于 v0.4.14。

**结论：**
- 端口跳跃：**按当前前提不可做**，因为可在扩展层使用的 Go 实现还不支持。
- Shadowquic 基础出站：**有条件可做**。
- 前提（都需要用户确认）：
  1. 接受引入 `sing-shadowquic` 及其独立的 `jls-quic-go` / `jls-tls` 依赖树，并实测是否超出 26 MiB 体积门禁。
  2. 许可证兼容（GPL-3.0）。
  3. 端口跳跃要等 Go 实现跟进 v0.4.14。不走 Rust 插件路线。
- 预计工作量（推断）：基础出站约 3–5 个工作日，含扩展层注册与 Go 测试、Bean / 解析 / 导出 / ConfigBuilder / 编辑界面 / 备份白名单、双语文案与单测；端口跳跃要等上游 Go 实现，之后约 1 天。真机互通需要用户自备 shadowquic 服务端。

## 与发布的关系

按第 4 份工作词：内容冻结时已合并的借鉴项计入 v3.0.20-preview.1，没合并的顺延到 preview.2，发布说明如实区分。当前 F4、F2 带代码；F1 和本文是纯文档；F5 等待拍板；F3 已关闭。本文不改 #120。
