# wanBox 全面跟进上游：阶段 1 上游变更全清单（2026-12-24）

状态：**阶段 1 取证完成，尚未修改内核、TUN、schema、接口或依赖行为**；按工作词「清单随 PR 提交，主人可见后再适配」，后续阶段在主人看过本清单后开始。

- 仓库基线：`origin/main` = `e9790ec`（含 PR #216 `48730b1`、PR #218 `e9790ec`）；本清单分支 `docs/upstream-follow-20261224` 从 `origin/main` 切出，不包含未合并的 PR #219/#220 与 D1/D2/D3/D5。
- 上游对照：SagerNet/sing-box `v1.15.0-beta.4`（`cabe4b2386ce26fac20e9309bc1e59d45e84170d`）→ `v1.15.0-beta.5`（`ec013e24c229f04e61fe99d8e93d50af51798e98`，2026-12-23 预发布）。
- 当前发布线：工作词默认继续 beta 线；同日上游稳定版为 `v1.14.11`。若主人改跟稳定线，本清单第 2–5 阶段需改用 beta.4 → v1.14.11 的 diff 重新取证，不能混用 beta.5 结论。

## 1. 上游 beta.4 → beta.5 全量统计

实测命令与结果：

- `gh api repos/SagerNet/sing-box/compare/v1.15.0-beta.4...v1.15.0-beta.5` → `ahead_by=184`、`status=diverged`、`total_commits=184`。
- `git diff --shortstat v1.15.0-beta.4 v1.15.0-beta.5` → **254 files changed, 6,446 insertions(+), 9,404 deletions(-)**。
- `git diff --name-status` → **M 213 / A 23 / D 18**。
- 补丁规模：`buildScript/lib/core/patches/sing-box-beta4-wanbox-compat.patch` 共 **379 文件**、`+41,856/-1,269` 行，SHA-256 `866ac62723df28ed8d4dc5bf6d8d67037a88f2302f9de0c178d2433c07b56624`。
- 历史自述「beta.5 有 16 处补丁冲突」无逐文件清单，**以本次实测 25 个冲突文件替代**（见第 2 节）。

### 1.1 184 个上游提交按主题分类

按提交主题关键词归类（一提交只归一个主类，避免重复计数；逐条可回溯 `v1.15.0-beta.4..v1.15.0-beta.5`）：

| 分类 | 提交数 | 代表提交（短哈希 + 主题） |
|---|---:|---|
| TUN / gVisor / auto_redirect / 路由 | 25 | `c529b18` Add go TUN stack；`e1d8e51` Remove dependency on gVisor；`b7e6547` Implement fully functional auto redirect for Android；`f424599` Remove auto_redirect_tproxy_mark option；`87fb989` Unify auto-redirect route address sets；`686d270` Fall back gVisor TUN stacks without with_gvisor；`59524ab` Fix Android auto-redirect routing；`79ebc67` Fix IPv6 DNS hijack in auto-redirect on Android；`db6cbab` Fix Android platform auto-redirect VPN routes；`f96ad2c` Fix TUN auto-redirect hijacking |
| 配置 schema / option / 规则 | 21 | `a04a53c` Format plural list options as arrays；`19c7f5c` Use Prefixable for ip_cidr rule options；`5ff08b3` Add dns_server_address and dns_search_domain rule items；`653a4a1` Deprecate numeric fallback_delay；`8f5dd6b` Deprecate allowed IPs in WireGuard peers；`785547a` Support parameterized outbound references；`ec013e2` Unify VPN endpoint and DERP server options；`587b46f` Validate IP addresses and prefixes in JSON schema |
| 接口 / API / libbox / daemon / Windows | 26 | `aa83408` Migrate libbox bindings to sing-ffi；`5a2f527` Use async DNS callbacks and native collections in libbox；`afd8860` Pass libbox data types by value；`079bd10` Unify connection queries and search in libbox；`0570918` Add Windows platform support to libbox；`9b11c3e` Fix daemon stream subscriptions；`ceafd1e` Support per-user VPN address pools；`3e17a28` Unify VPN endpoint status and authentication |
| 协议 / 传输实现 | 79 | `f92c069` Migrate anytls into our own library；`f5b3dca` Add MASQUE support；`7930ba9` Rewrite HTTP proxy protocol；`ccb0994` Rewrite HTTP/2 tunnel client；`44c5462` Migrate WireGuard and Tailscale to sing-wireguard and sing-tailscale；`965f0d7` Add IKEv2 endpoints and DNS support；`6b4c1c9` Add SSTP client and server endpoints；`e802918` 等 |
| 构建 / 工具链 / 依赖 / 文档 | 9 | `8e0e646` Require Go 1.26 and update base dependencies；`2306894` Update Go to 1.27.4；`d9dca75` Update Go to 1.27.5；`602d8f4` Update quic-go to v0.66.0；`77fb277` / `22782dd` Update tailscale to v1.106.1 / v1.106.3；`bcb056d` Move documentation to sing-box.sagernet.org |
| 其他修复（质量 / 性能 / 进程 / 测试等） | 24 | 包括 `717d2bd` 限制 Linux 进程扫描并发、`bfd88e7` FakeIP 同步批量写入、`ed70164` multiplex min_streams、`ee74f45` 52 种语言本地化、`7ea68fd` 缓存文件写入缓冲等 |

### 1.2 现有 379 文件兼容补丁对 beta.5 的实测结果

在干净 worktree（`v1.15.0-beta.5`）执行：

```bash
git apply --check buildScript/lib/core/patches/sing-box-beta4-wanbox-compat.patch
```

结果：**rc=1，25 个文件冲突**（错误 25 条，去重后 25 个路径）；`git apply --numstat` 与上游 diff 交集为 **49 个文件**，其中 25 个文本/删除冲突，另外 24 个文件补丁文本上可套用但上游同文件有改动，阶段 2 必须逐个人工复核语义：

- 可套用但需语义复核（24）：`adapter/outbound.go`、`adapter/platform.go`、`box.go`、`common/dialer/dialer.go`、`common/tls/windows_client.go`、`daemon/started_service.go`、`dns/transport/https.go`、`experimental/deprecated/constants.go`、`option/outbound.go`、`option/route.go`、`option/rule.go`、`option/rule_set.go`、`protocol/group/selector.go`、`protocol/group/urltest.go`、`protocol/tun/redirect_platform_linux.go`、`route/conn.go`、`route/rule/rule_default.go`、`service/api/server.go`、`test/openvpn_test.go`、`test/tailcat_test.go`、`test/wireguard_test.go`、`transport/device/stack.go`、`transport/http/client.go`、`transport/http/client_h3.go`。
- 补丁未触及上游变更的文件（330 个）按原补丁内容保留；阶段 2 仍需全量 `go test` 检查上游 API 变化导致的间接编译失败。

## 2. 25 个冲突文件逐项清单（实测）

分类列含义：**删除** = 上游删除该文件；**文本** = 上下文/签名/类型变化导致 `git apply --check` 失败；**语义** = 文本可改但需核对行为（本表含文本冲突中需语义判断的项）。处理方式为阶段 2 计划，不是已实施改动。

| # | 文件 | 冲突类型 | 上游 beta.5 变化（文件级） | 补丁改动意图 | 阶段 2 处理方式 |
|---|---|---|---|---|---|
| 1 | `common/dialer/default.go` | 文本 / fail-closed | 42+/8-；拨号器与 Go 版本/依赖调整 | 增加 `appendEBPFSelfBypass`、`bindEBPFSelfBypass*Lifecycle`、`disableGSO` + `gsobufio`、TCPKeepAliveCount | 保留 EBPF 自旁路与 GSO 关闭语义，按 beta.5 新 API 重放；不得为过编译移除 EBPF 旁路保护 |
| 2 | `common/dialer/detour.go` | 文本 / fail-closed | 9+/4-；detour 初始化与接口 | 去掉 `sync.Once` 惰性初始化差异，增加 `DisableGSO()` 透传 | 对照 beta.5 detour API 重新落位，保留 `DirectDialer` 空直连报错与 `DisableGSO` |
| 3 | `common/httpclient/client.go` | 文本 | 2+/2-；`Detour` 改为 `OutboundReference`（`.Tag`） | 补丁调用 `newAppleTransport`/`newTransport` 带 `resourceDownload` 参数与 `rebuild(epoch,..)` | 在 beta.5 新 factory 签名上保留 resourceDownload 拨号器逻辑，避免覆盖 `OutboundReference` 改动 |
| 4 | `common/tls/std_client.go` | 文本 / fail-closed | 3+/8-；`resolveServerName` 重构与证书 pinning API | 增加 `CertificateServerName`、`certificatePinSHA256`、`verificationServerName()`、`VerifyCertificatePinSHA256` 校验回调 | 合并上游 `resolveServerName` 与 pin API，保留 pin 替换系统链校验/服务器名校验的 fail-closed 语义 |
| 5 | `common/tls/system_client_engine.go` | 文本 / fail-closed | 3+/8-；系统 TLS 引擎与 pin 校验 | 增加 `certificateServerName`、`certificatePinSHA256`、验证名计算方法 | 同上，确认系统 TLS 引擎在 pin 时不会静默跳过校验 |
| 6 | `common/tls/utls_client.go` | 文本 / fail-closed | 3+/8-；uTLS 新 API/配置 | 增加 `CertificateServerName`、pin 回调与 `verifyServerName` 组合条件 | 同上；保留 `DisableSNI` 报错与 SNI 变更后 pin 仍生效 |
| 7 | `go.mod` | 文本 | 18+/36-；Go/依赖升级、`sing-box` 依赖变化 | 增加 `sing-ebpf`、`genetlink`、`wifi`、`proxyproto`、`yaml`、`sing-snell`/`tailscale` replace | 以 beta.5 `go.mod` 为底重建；保留 EBPF、sing-snell、tailscale replace 与 wanBox 直接依赖，重新 `go mod tidy`，不手抄旧版本 |
| 8 | `go.sum` | 文本 | 53+/89-；依赖校验和变化 | 旧补丁新增依赖校验和 | 不手工合并；在 `go.mod` 定稿后由 `go mod tidy` 重新生成并 `go mod verify` |
| 9 | `option/experimental.go` | 文本 / schema | 1+/1-；`ExternalUIDownloadDetour` 改 `OutboundReference` | 增加 `ObservabilityOptions`、`URLTestUnifiedDelay`、ClashAPI `ExternalUIHTTPClient`/`ExternalUIUpdateInterval`，旧 detour 标弃用 | 以 beta.5 字段为准合并新增字段；生成侧 ConfigBuilder 如使用 `external_ui_download_detour` 需同步类型，删/改字段出迁移说明 |
| 10 | `option/group.go` | 文本 / schema | 9+/9-；`Selector`/`URLTest` 的 `Outbounds` 改为 `[]OutboundReference` | 增加 `GroupCommonOption`、`URLTestFallbackOptions`、`LoadBalanceOutboundOptions` | 合并为 `GroupCommonOption` 使用 `OutboundReference`（或确认是否保留兼容字符串类型），核对管理器生成配置 schema |
| 11 | `option/tailscale.go` | 文本 / schema | 61+/21-；Tailscale endpoint 选项统一格式 | 增加 `InnerDomainResolver`、`TCPCongestionControl`、`SystemInterfaceGSO` | 按 beta.5 结构重放字段；确认生成侧是否暴露设置项，未暴露写明理由 |
| 12 | `protocol/openvpn/dns_transport.go` | 文本 | 2+/8-；使用 `badhttp.FormatHostPort` | `NewHTTPSRaw` 增加 `http.MethodGet` 参数 | 在 beta.5 新签名上重放 HTTP method；确认 GET/HEAD 语义 |
| 13 | `protocol/tailscale/dns_transport.go` | 文本 / fail-closed | 109+/467-；Tailscale DNS 重构，大量删除 | `NewHTTPSRaw` 增加 `http.MethodPost` 参数 | 随上游新 Tailscale 实现迁移，核对 DNS 查询失败路径不静默直连 |
| 14 | `protocol/tailscale/endpoint.go` | 文本 / fail-closed | 303+/808-；Tailscale endpoint 重构 | 增加 GSO 开关、TCP congestion control、inner DNS resolver、`FlowDomainResolveOptions` 断言 | 在 beta.5 新 endpoint 上重放；保留 inner domain resolver 与 GSO 禁用语义 |
| 15 | `protocol/tailscale/port.go` | 文本 | 179+/90-；`PreMatchFlow`/端口逻辑变化 | 增加 `FlowDomainResolveOptions()` | 按 beta.5 接口重放；若接口已移除则改为新回调并记录 |
| 16 | `protocol/tailscale/system_binding.go` | 删除 / fail-closed | **上游删除（-149）**；迁移到 sing-tailscale | 原补丁向 `netmon.Hooks` 传 `DisableUDPGSO` | 文件随上游迁移删除；把 `DisableUDPGSO` 语义落到新 sing-tailscale/netmon hook；验证禁用 GSO 仍生效 |
| 17 | `protocol/tailscale/tailcat_node.go` | 文本 | 31+/622-；tailcat 迁移/重构 | `netstack.Create(..., "")` 增加拥塞控制参数 | 按 beta.5 新 `netstack.Create` 签名重放拥塞控制参数 |
| 18 | `protocol/tailscale/tun_device_unix.go` | 删除 / fail-closed | **上游删除（-160）**；迁移到 sing-tailscale | 修正 Linux TUN `FrontHeadroom() > 0` 判断（virtio header） | 文件删除；把该 headroom 保护迁移到新模块/新 TUN 封装并补行为测试 |
| 19 | `service/derp/service.go` | 文本 | 108+/342-；DERP 服务重构 | `stunConn.(*net.UDPConn)` 改 `common.MustCast[*net.UDPConn]` | 按 beta.5 重构后的类型断言/安全检查重放，不放松错误处理 |
| 20 | `transport/device/device.go` | 文本 / fail-closed | 28+/17-；新增 `StackFlow`、`InterfaceRoute`、`Routes`、buffer 生命周期修复 | 增加 `TCPCongestionControl`、`GSO` 字段与传递 | 合并字段与上游 buffer 修复；保证 GSO/TCP 拥塞参数从选项传到设备，配合阶段 3 新栈 |
| 21 | `transport/device/system.go` | 文本 / fail-closed | 21+/15-；system stack 重构 | `GSO: true` 改为 `GSO: d.options.GSO` | 在 beta.5 system stack 保留可配置 GSO，默认值需在阶段 3 评估并写快照 |
| 22 | `transport/wireguard/device.go` | 删除 | **上游删除（-74）**；迁移到 sing-wireguard | 增加 `TCPCongestionControl`/`GSO` 字段 | 随上游删除；在新 `sing-wireguard` 依赖/封装层重放字段，验证 `with_wireguard` 构建 |
| 23 | `transport/wireguard/device_system.go` | 删除 | **上游删除（-220）**；迁移到 sing-wireguard | `GSO: w.options.GSO` 与 import 调整 | 同上；确认 GSO 开关仍可关闭，不把系统栈硬编码为开启 |
| 24 | `transport/wireguard/endpoint_options.go` | 删除 | **上游删除（-48）**；迁移到 sing-wireguard | 增加 `GSO`/`DisableUDPGSO` | 同上，必要时通过 sing-wireguard 选项结构传入 |
| 25 | `transport/wireguard/port.go` | 删除 | **上游删除（-162）**；迁移到 sing-wireguard | `UpstreamPort` 启动改为 `Start(false)`（不等待网络唤醒） | 迁移到新 sing-wireguard API；保留共享 TUN 接收循环不阻塞语义 |

### 2.1 上游已吸收 / 可删除内容（阶段 2 逐项验证）

- **6 个上游删除文件**（上表 16、18、22–25）：补丁段不再适用，阶段 2 必须删除旧文件补丁并将仍需要的行为移植到新上游模块（`sing-tailscale` / `sing-wireguard` 及 `transport/device` 新字段）。
- 49 个重叠文件中，凡属于上游 beta.5 新功能重名或重构的（如 TLS pinning、`OutboundReference`、`GroupCommonOption`、Tailscale/WireGuard 迁移、TUN `StackFlow/Routes`），优先采用上游实现，再重放 wanBox 独有补丁；不得整段覆盖上游文件。
- 24 个「可套用但上游同文件有改动」文件在阶段 2 不做自动接受：逐文件 review diff 后再 `git apply`，语义不清的写明确认项。

## 3. Fail-Closed 相关冲突专节

以下冲突直接涉及 fail-closed 或网络隔离，阶段 2/3 禁止为通过编译弱化：

1. **TLS 证书 pin 与服务器名校验**（`common/tls/std_client.go`、`system_client_engine.go`、`utls_client.go`）：补丁增加 `CertificateServerName` + `CertificatePinSHA256` 校验；上游 beta.5 自身也有 `VerifyPinnedCertificate` / `CertificateSHA256` 变更（`54b3041`）。必须保留「pin 存在时不跳过校验、SNI 改名后仍校验、disable_sni 不被静默放宽」的测试证据；若上游已提供等价能力，删除重复补丁并补回归测试证明等价。
2. **EBPF 自旁路**（`common/dialer/default.go`、`detour.go`）：`appendEBPFSelfBypass` / `bindEBPFSelfBypassConnLifecycle` / `bindEBPFSelfBypassPacketConnLifecycle` 与 `DisableGSO()` 必须迁移；不能因 beta.5 dialer API 变化而丢失自旁路或把 detour 空直连改成静默直连。
3. **Tailscale / WireGuard GSO 与 TUN 转发**（`protocol/tailscale/*`、`transport/device/*`、`transport/wireguard/*`）：`DisableUDPGSO`、`GSO: d.options.GSO`、Linux TUN `FrontHeadroom` 保护与共享 TUN 接收循环 `Start(false)` 语义需逐项迁移并测试；上游删除 6 个文件不能直接当作“无需处理”。
4. **TUN 新栈与 auto_redirect**（阶段 3 验收）：beta.5 引入 `c529b18 Add go TUN stack`、`e1d8e51 Remove dependency on gVisor`、`b7e6547` Android auto redirect、`f424599` 移除 `auto_redirect_tproxy_mark`、`87fb989` 合并地址族路由集合；迁移后必须复验「核心不可达报错、黑洞守护、订阅专用入站、回环绑定」四项，不允许回退为静默直连。
5. **schema/选项**（`option/experimental.go`、`group.go`、`tailscale.go`、`protocol/openvpn/dns_transport.go`）：新字段解析失败或未知字段按既有 fail-closed 配置校验处理；不得为兼容旧配置默默忽略错误字段。旧配置迁移需有快照测试与明确报错路径。

## 4. TUN 新栈与阶段 3 预判（尚未实施）

beta.5 相关上游事实：

- `option/tun.go` 仍有 `Stack string json:"stack,omitempty" schema:"omit"`，旧字段未被完全移除；`f424599` 删除 `auto_redirect_tproxy_mark`，`87fb989` 统一 auto-redirect 地址集，`59524ab`/`db6cbab`/`79ebc67`/`f96ad2c` 修 Android auto-redirect 与 TUN 路由/劫持。
- `e1d8e51` 移除 gVisor 依赖，`c529b18` 新增 Go TUN stack；现有 `libcore/build.sh` 的默认 `CORE_TAGS` 已不含 `with_gvisor`，但补丁与注释仍提及 `with_gvisor` 回退，阶段 2/3 需同步清理。
- 阶段 3 迁移时再决定新栈字段写法、`auto_redirect` 完整性与 `stack="system"` 旧配置迁移；本清单不改变 `ConfigBuilder.kt` 当前的 `stack="system"`。

## 5. 工具链与依赖盘点（核对日期 2026-12-24）

数据来源：`buildSrc/build.gradle.kts`、`buildSrc/src/main/kotlin/Helpers.kt`、`gradle/wrapper/gradle-wrapper.properties`、`app/build.gradle.kts`、`libcore/init.sh`、`.github/workflows/*.yml`；最新版来自 Gradle `versions/current`、Google Maven / Maven Central metadata、go.dev/dl、Android SDK `repository2-3.xml`、GitHub API。未做本地升级或构建验证。

### 5.1 构建工具链 / SDK / 内核构建链

| 项目 | 当前 | 上游最新稳定 | 阶段 6 结论 | 理由 / 再评估时机 |
|---|---|---|---|---|
| Gradle | 8.13（wrapper，SHA-256 固定） | 9.9.4 | 暂缓 | AGP 8.11.1 与 Gradle 9 大版本组合需单独评估；不与内核跟进混做 |
| Android Gradle Plugin | 8.11.1 | 9.5.3 | 暂缓 | AGP 9 内置 Kotlin/变体 API breaking change；需单独迁移 PR 与 CI 验证 |
| Kotlin | 2.2.21 | 2.5.0 | 暂缓 / 跟随 AGP 排期 | 与 KSP、Room、AGP 强耦合；先保持 2.2.21 保证内核升级可定位 |
| KSP | 2.2.21-2.0.4 | 2.3.16（KSP 独立版本线） | 暂缓 / 跟随 Kotlin | Room/KSP 处理器需同步验证，避免与 beta.5 变更互相污染 |
| compileSdk | 36 | 36（Android 平台最新稳定） | 保持 | 当前已对齐最新稳定平台 |
| targetSdk | 35 | 36 | 暂缓 | 已有 `docs/target-sdk-36-assessment.zh-CN.md`，需 UI/后台/设备矩阵单独验收；compileSdk 36 不等于 target 36 |
| Build Tools | 35.0.1 | 37.0.0 | 暂缓（随 AGP 升级） | 与 AGP/compileSdk 绑定；跨两级需单独评估 |
| NDK | 25.0.8775105 | 31.0.16996043 | 暂缓 | rootmodule C/Go/ebpf 交叉编译链大版本，需单独验证 ABI 与体积；不与 beta.5 内核混做 |
| JDK | 17 | 25（LTS；当前 CI 用 Temurin 17） | 暂缓 | AGP 8/Gradle 8.13 与现有 CI 固定 JDK 17 兼容；下次 AGP 大版本时再评估 |
| Go | 1.27.4（CI 与 `libcore/go.mod`） | 1.27.5（go.dev/dl；上游 beta.5 提交 `d9dca75` 也更新到 1.27.5） | 跟进（小版本） | 阶段 2/6 评估后原子更新 CI `WANBOX_GO_VERSION` 与 `libcore/go.mod`，补构建验证；beta.5 `go.mod` 自身 `go 1.26.11` |
| gomobile | MatsuriDayo/gomobile pin `17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f`（2025-08-30） | 仓库 `master` head `9582413`（2022-08-27，旧于当前 pin） | 保持当前 pin | 当前 pin 更新；`libcore/init.sh` 已有 Go 1.27 删除 `gotypesalias` 的处理，升级 Go 后复验 gomobile 绑定 |
| sing-box 内核 | v1.15.0-beta.4 / `cabe4b2` | beta.5 / `ec013e2`（预发布，2026-12-23）；同稳定版 v1.14.11 | 默认跟进 beta.5（工作词 beta 线） | beta.5 为预发布；如主人改跟稳定线，改用 v1.14.11 重新取证，不混用本清单 |

### 5.2 AndroidX / 第三方依赖（app 模块）

| 依赖 | 当前 | 最新稳定 | 阶段 6 结论 | 说明 |
|---|---|---|---|---|
| `androidx.core:core-ktx` | 1.9.0 | 1.20.0 | 跟进候选 | 跨多个 minor，需配合 compileSdk 与 lint |
| `androidx.recyclerview:recyclerview` | 1.3.0 | 1.4.0 | 跟进候选 | 小版本 |
| `androidx.activity:activity-ktx` | 1.10.1 | 1.13.1 | 跟进候选 | 小版本 |
| `androidx.fragment:fragment-ktx` | 1.5.6 | 1.9.2 | 评估 | 需回归 Fragment/生命周期行为 |
| `androidx.browser:browser` | 1.5.0 | 1.10.0 | 跟进候选 | 外部浏览器/自定义 tab 行为回归 |
| `androidx.swiperefreshlayout` | 1.1.0 | 1.2.0 | 跟进候选 | 小版本 |
| `androidx.navigation:navigation-*-ktx` | 2.5.3 | 2.10.2 | 暂缓/单独 | 跨多 minor，导航/深链回归面大 |
| `androidx.preference:preference-ktx` | 1.2.0 | 1.2.1（1.3.0-rc01 为预发布不跟） | 跟进候选 | 仅稳定版 |
| `androidx.appcompat:appcompat` | 1.6.1 | 1.8.0 | 评估 | 主题/系统栏回归 |
| `androidx.work:work-runtime-ktx` / `work-multiprocess` | 2.8.1 | 2.12.0 | 暂缓/单独 | 后台任务与 RemoteWorkManager 行为需重点验收 |
| `com.google.android.material:material` | 1.12.0 | 1.14.0 | 评估 | UI/主题/大屏回归 |
| `androidx.profileinstaller:profileinstaller` | 1.3.1 | 1.4.1 | 跟进候选 | 启动 profile 体积/性能复测 |
| `androidx.room:room-runtime/compiler/ktx/testing` | 2.7.2 | 2.8.5 | 暂缓/单独 | Room/KSP 处理器升级需与数据库迁移测试一起 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-*` | 1.6.4 | 1.11.0 | 评估 | 大跨度，并发/测试行为回归 |
| `com.google.code.gson:gson` | 2.10.1 | 2.15.0 | 跟进候选 | 配置序列化快照回归 |
| `org.tukaani:xz` | 1.10 | 1.13 | 跟进候选 | 资源解压回归 |
| `com.github.jenly1314:zxing-lite` | 2.1.1 | 3.5.0 | 评估 | 主版本跨度，二维码功能回归 |
| `com.blacksquircle.ui:editorkit/language-*` | 2.6.0 | 2.9.0 | 评估 | 编辑器 UI 回归 |
| `com.squareup.okhttp3:okhttp` | 5.4.0 | 5.5.1 | 跟进候选 | 小版本 |
| `org.yaml:snakeyaml` | 2.7 | 2.7 | 保持 | 已是最新稳定 |
| `com.github.daniel-stoneuk:material-about-library` | 3.2.0-rc01 | 未查到更新（JitPack 源） | 保持 | 源较旧，单独评估替代 |
| `com.jakewharton:process-phoenix` | 2.1.2 | 3.0.0 | 评估 | 主版本，进程重启行为回归 |
| `com.esotericsoftware:kryo` | 5.7.1 | 5.7.1 | 保持 | 已是最新稳定 |
| `com.google.guava:guava` | 33.8.0-android | 33.8.0-jre（同版本线，Android artifact 沿用） | 保持 | 无更新版本线 |
| `com.github.MatrixDev.Roomigrant` | 0.3.4 | 未查到更新（JitPack 源） | 保持 | 数据库迁移编译器，随 Room 评估 |

说明：JitPack 坐标（`material-about-library`、`Roomigrant`）未独立回读最新版本，按「未查到更新、保持」记录；阶段 6 逐项升级时必须重新核对 Maven/JitPack 并记录实测结果。依赖升级按工作词每项单独提交、CI 全绿再下一项，不把工具链大幅升级与内核 beta.5/TUN 新栈混做。

## 6. 阶段 1 结论与下阶段门禁

- **已完成取证**：184 个上游提交分类、254 文件 diff 统计、379 文件补丁对 beta.5 实测 25 个冲突（6 个删除、19 个文本/语义）、24 个重叠但可套用文件清单、fail-closed 冲突专节、工具链与依赖对照表。
- **待主人确认**：① 确认跟 beta.5 预发布线（或改跟稳定 v1.14.11）；② 确认按清单进入阶段 2（先接口/API、再 schema、再 TUN，每区一提交，保持 TUN 旧字段）；③ fail-closed 相关 6 个删除文件与 TLS/EBPF/GSO 冲突按第 3 节红线处理。
- **本 PR 不变更**：`nb4a.properties`、`libcore` 代码/构建、`ConfigBuilder.kt` TUN `stack`、任何补丁文件、依赖版本与发布流程。

## 7. 阶段 2 实施记录（v1.15.0-beta.5 兼容补丁适配）

- **内核与补丁**：`SINGBOX_VERSION=v1.15.0-beta.5`，pin `ec013e24c229f04e61fe99d8e93d50af51798e98`；旧 `sing-box-beta4-wanbox-compat.patch` 删除，新 `sing-box-beta5-wanbox-compat.patch` 由 beta.4 补丁在干净 beta.5 上 `git apply --reject` 适配生成（372 文件，+41,914 / -1,268，SHA-256 `31dcfb55e17bef98ace932efdd05dad52caf5c0c8a3cf1a7df6c5c28e9afccfd`）。上游已吸收或删除的 6 个文件改动丢弃；19 个 reject 语义冲突逐项适配。
- **语义冲突处理**：`common/dialer` 保留补丁 `disableGSO` 并沿用 beta.5 `OutboundReference`；`common/httpclient` 采用 beta.5 新 `HTTPClientOptions.Detour` 引用结构；`common/tls` 在 beta.5 `resolveServerName` 流程中保留 `CertificateServerName` 与证书 pin 校验；`option/group`、`adapter/provider` 的字符串 detour 全部迁移到 `OutboundReference` 并保留 `Providers/Exclude/Include/UseAllProviders`；`option/tailscale`、`transport/device` 补齐 `TCPCongestionControl` / `GSO` / `InnerDomainResolver`，不传 beta.5 已移除的旧字段；OpenVPN/Tailscale DNS transport 按 `NewHTTPSRaw` 新签名传 Method。fail-closed 相关逻辑保持原语义，未弱化。
- **libcore 适配**：`loadbalance`、`vless` 入站、`autoselect`/`urltest`/`root_route_trace` 测试与 mock 同步到 `OutboundReference` / `BindReference`；`go.mod`/`go.sum` 对齐 beta.5 的 sing 系列模块版本并移除旧 `sagernet/tailscale`、`sagernet/wireguard-go` 间接依赖。
- **版本与文档三件套**：`nb4a.properties`、`buildScript/lib/core/get_source.sh`、`libcore` 与 Root 模块文档同提交原子更新；已发布预览仍记录 beta.4，主线 / preview.8 候选标注 beta.5。TUN 仍保持旧字段，仅替换内核；preview.8 版本号三元组与发行说明留待阶段 7。
- **提交说明**：兼容补丁为单文件原子应用，阶段 2 未拆成“接口/API → schema → TUN”三个可独立构建提交，而是在一个可回退的阶段 2 提交中按区说明适配；避免产生无法单独编译的中间提交。TUN 新栈迁移仍留待后续阶段。

## 8. 阶段 4 配置 schema 与管理器生成侧对齐记录

- **上游 schema 差异（beta.4 → beta.5）**：新增 `OutboundReference`（字符串或 `{tag,...}` 对象）并替换 `detour`、`final`、`outbounds`、`default`、`outbound` 等引用字段；新增 `DERPServerOptions`/`DERPDialer`/`WireGuardDialer` 等 Tailscale DERP 选项；WireGuard peer 增加 `tag` 且显式空 `allowed_ips` 改为报错；新增 `dns_server_address`、`dns_search_domain` 规则项；MASQUE `capsule_include_context_id` 改为 `disable_capsule_context_id` 并新增服务端 `AllowedRoutes`；`fallback_delay` 数字写法标记弃用；TUN/WireGuard/DNS 默认值未变化。
- **生成侧处理**：`ConfigBuilder` 对所有引用字段仍输出字符串 tag（beta.5 `OutboundReference` 兼容字符串与对象两种形态），因此现有配置不改字段名与默认值；`SingBoxOptions.Inbound_TunOptions` 同步到 beta.5 `option.TunInboundOptions`，删除已移除的 `sniff`/`domain_strategy`/`inet4_route_address`/`inet6_route_address`/`endpoint_independent_nat`/`stack` 字段，补齐 `dns_mode`、`dns_address`、`route_address*`、`auto_redirect_*_mark`、`multi_queue`、`udp_mapping/filtering/nat_max` 等字段；`WireGuardPeer`/`Endpoint_WireGuardPeer` 增加 `tag`；规则类补充 `dns_server_address`/`dns_search_domain` 类型字段。`HTTPProxyOptions` 补 `match_domain`。
- **不暴露设置项的新字段及理由**：Tailscale DERP/WireGuard dialer、MASQUE 服务端路由、SSTP/IKEv2 服务端字段、WireGuard peer 多 peer tag 与 `dns_mode` 高级枚举未暴露 UI：wanBox 当前只生成 Root/VPN 单出口客户端配置，未提供 Tailscale/MASQUE/SSTP/IKEv2 服务端管理；新增 UI 会增加存储与迁移面，留待对应协议接入阶段。规则 `dns_server_address`/`dns_search_domain` 可通过规则高级 JSON 使用，未新增专用控件。
- **删除/改名与迁移**：生成侧未使用任何 beta.5 删除字段；`OutboundReference` 对象形态为新增可选写法，不要求存量配置迁移；`fallback_delay` 生成侧继续输出字符串时长，不输出已弃用的数字形态；WireGuard 生成器继续输出非空 `allowed_ips = ["0.0.0.0/0", "::/0"]`，不会触发 beta.5 空 allowed_ips 报错。旧版配置在新内核下由 `sing-box check` / Root 模块启动校验，未知字段继续按核心严格解析失败，不静默直连。
- **快照与测试**：本仓库无常驻 schema 快照文件，配置由 Kotlin 对象每次生成；新增 `Beta5SchemaAlignmentTest` 覆盖 TUN beta.5 字段与旧字段清理、WireGuard peer `tag`/非空 `allowed_ips`、规则新字段序列化；`ConfigBuilderLoadBalanceTest` 覆盖生成配置不含 `stack`；真实核心 `sing-box check` 与 `RouteRuleCompatibilityTest` 由 CI 的 libcore / diagnostic 通道执行。全量默认值核对结论：TUN、路由、DNS、出站默认值无行为变化，唯一有意行为变化是阶段 3 的 TUN 新 Go 栈。

## 9. 阶段 5 接口/API 与协议对齐记录

- **管理器 ↔ 内核接口**：`rootmodule` channel（`/v1/route-trace` 的 trace/group-check/group-pin/speed-*/core-info）、`libcore/root_route_trace`、`root_strategy_group` 与 external control（Clash API / mode_sync）均为仓库自有协议与适配层，不依赖 beta.5 迁移到 `sing-ffi` 的官方 libbox 绑定；阶段 2 后 `libcore`、`rootmodule` 编译与 Go 测试（含 `channel_route_trace_test`、`mode_sync_test`、`root_strategy_group_test`）已在 CI 通过，本阶段不改变请求/响应契约。
- **协议评估**：beta.5 中现有 wanBox 支持的协议（Shadowsocks/VMess/VLESS/Trojan/Hysteria/AnyTLS/WireGuard/TUNA 等）由 `ConfigBuilder`/解析器继续生成既有字段，由真实核心 `sing-box check` 与 libcore 测试覆盖；上游新增的 MASQUE、IKEv2、SSTP 服务端/客户端及重写后的 HTTP/2 传输需要新的 UI、凭据存储、订阅解析与回归矩阵，本阶段不接入（不在现有管理器功能范围内，避免仅生成无法配置的 schema）。后续计划：若主人要求支持这些协议，单独立项分别补协议配置生成、UI/存储与互通测试，不与内核升级混做。
- **真实核心 schema 覆盖**：`RouteRuleCompatibilityTest` 的 diagnostic JNI 用例新增 beta.5 `OutboundReference` 对象形态作为合法 route 动作 `{"action":"route","outbound":{"tag":"proxy"}}`，并断言空对象 `{"outbound":{}}` 被核心拒绝（fail-closed，不静默放行）；原有 `route-options`/`hijack-dns`/`resolve`/`sniff` 与 RE2/未知字段拒绝用例保留。
- **本地验证**：`sing-box check` 对上述合法对象引用配置返回 0；`tools` 288 项与版本文档检查通过；Android diagnostic 用例由 CI 验证。

## 10. 阶段 6 工具链与依赖跟进记录

- **已跟进**：Go 工具链由 `1.27.4` 升到 `1.27.5`，同步更新 `.github/workflows/{verify-android,preview,release}.yml` 的 `WANBOX_GO_VERSION`、`libcore/go.mod` 的 `go` 指令、`CONTRIBUTING.md` 与 `docs/release-checklist.zh-CN.md`；与上游 beta.5 提交 `d9dca75 Update Go to 1.27.5` 对齐。阶段 2 已在 Go 1.27.5 下完成 sing-box 全标签构建与 libcore test/race 验证。
- **暂缓项及再评估时机**（沿用阶段 1 清单）：Gradle 8.13 / AGP 8.11.1 / Kotlin 2.2.21 / KSP、targetSdk 36、NDK 31、JDK 25、compileSdk 36（已最新）、gomobile pin 均保持：大版本或 SDK 组合需要独立迁移与真机/CI 验证，不与 beta.5 内核升级混做；AndroidX/第三方依赖升级（core-ktx、recyclerview、activity、browser、swiperefreshlayout、preference、profileinstaller、gson、xz、okhttp 等）留待后续单独 PR 逐项升级并复测体积，本阶段不改 APK 体积基线；`material-about-library` JitPack 较旧单独评估。
- **体积与验证**：升级 Go 小版本不改变运行时依赖与 APK/模块产物大小预算；Go 1.27.5 构建与 libcore/rootmodule 测试由本阶段 CI 验证，基线仍按 APK + Root 模块 ≤30 MiB（兼顾旧偏好 ≤26 MiB）核对。

## 11. 阶段 7 全量验证与 preview.8 候选记录

- **版本三件套**：`PRE_VERSION_NAME=3.0.22-preview.8`、`PRE_VERSION_CODE=2052`（APK `versionCode = 2052×5+8 = 10268`，Root 模块码保持 `2052`），`SINGBOX_VERSION=v1.15.0-beta.5`；同步 `tools/diagnostics/check_current_version_docs.py` 的 `SOURCE_PREVIEW`、README/版本对照/发布清单当前区与 `PREVIEW_NOTES.md`、`docs/release-notes-next.zh-CN.md`。最近已发布预览仍为 `v3.0.22-preview.6`（`v1.15.0-beta.4`），未变更发布徽章与发布资产证据。
- **候选边界**：本候选是 beta.5 全面跟进（阶段 1–6），不包含未合并的 PR #219/#220 修复及 D1/D2/D3/D5 决策；preview.7 升版草案未发布，不在线上，回退目标为 preview.6 或正式版 v3.0.19。
- **验证状态**：阶段 2 本地与 CI 已全绿；阶段 3–7 分支的 `Verify Android Build` 正在运行，合并前要求每个 PR 的 Build LibCore / Root WebUI / Build Android Debug APK 全绿。未执行 Root 真机验收，不将 CI 结果替代真机签核；未在候选版本上执行 `Preview Build` 产物核对。
- **发布流程（等待主人拍板）**：阶段 PR 审核合并（按阶段顺序，独立可 revert）→ 在合并后的精确 `main` SHA 上 dispatch `Preview Build`（`publish_release=false`）→ 核对 APK `10268` / 模块 `2052` / 签名 / SHA-256 / 30 MiB 门禁与 `version.json` → 主人确认后发布 prerelease preview.8。本阶段不擅自合并、不发布。
