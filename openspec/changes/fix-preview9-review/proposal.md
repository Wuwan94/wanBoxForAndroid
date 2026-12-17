## Why

v3.0.21-preview.9 复审发现：唯一发行形态 thin Root（`BuildConfig.WITH_CORE=false`）下 `BaseService.Data.proxy` 恒为空，策略组统计页在已连接时仍报「当前没有正在运行的策略组」且四个按钮无效；节点拓扑弹窗永远给出「未测到本机公网 IP / 落地 IP」误导结论；`ConfigBuilder` 的 autoselect 出站没有任何 UI 可达；关于页头像用裸 `URL.openConnection()` 无超时、无大小与并发上限；日志脱敏与规则集解析存在缺口；CI 没有测试 `./protocol/...` 新增协议包。

## What Changes

- CI：三条流水线 `go test` 覆盖 `./internal/... ./protocol/...`，`./protocol/autoselect` 跑 `-race`（独立提交）。
- P1-2 方案 A：rootbox trace socket 新增 `group-snapshot` / `group-check` / `group-pin` 模式，复用 `BoxInstance` 上同一 `StrategyGroupController`；模块 `/v1/route-trace`（既有 token 鉴权）放行这三种模式与仅 `group-pin` 可带的 `member`；App 经 `RootModuleClient.routeTrace` → `RootStrategyBridge` 把快照按本代配置的 tag↔profile 映射交给 `StrategySnapshotHelper` 解释。失败一律返回空串，UI 如实显示不可用。
- P1-3 方案 B：thin 构建打开拓扑弹窗前直接提示不支持（`node_topology_thin_unsupported`），不创建任何探测。
- P1-4：策略组编辑页新增「自动择优」分类（selectionMode 与 balance* / fallback* / interruptOnSwitch / learnFromConnections），经 `BalancerAutoSelectForm` 归一化读写 `BalancerBean`；显式模式隐藏旧 strategy 菜单。`countryFilter` / `countryMatchMode` 目前没有任何配置生成或核心侧消费者，不暴露（字段与备份格式不变）。
- P1-5：关于页头像改走 `ContributorAvatars`：仅 https 且禁止降级重定向（`WanHttpRequest.httpsOnly()`）、5 秒整体超时、256 KiB 流式上限（`setMaxBodyBytes()`）、`Semaphore(4)`、解码前 `inJustDecodeBounds` 校验、7 天缓存 TTL、协程取消即取消请求。
- P2-1：模块随包 README 内核口径改为 sing-box v1.15.0-beta.1。
- P2-2：`LogRedactor` 补 wireguard/wg/awg/hysteria/anytls/shadowtls 链接与 private_key/preshared_key/auth/passphrase 字段。
- P2-3：`RuleSetCatalog` 规则集类型按 `geoip-`/`geoip:` 前缀判定、无法识别条目 Fail-Closed、`local:` 校验 canonicalPath 位于本地规则集目录下、`safeTag` 用无符号哈希。
- P2-5：h3 探活失败回退 h2 前显式 `Close()` http3 Transport；结束时可关闭的 Transport 一律 `Close()`。
- P2-6：远程规则集 `download_detour` 跟随实际 `mainProxyTag`。镜像失败回退原始 GitHub URL：sing-box remote rule_set 只接受单一 `url`，配置层无法表达回退，本次不做。

## Capabilities

### Modified Capabilities

- `android-application`：thin 构建下策略统计、拓扑探测、自动择优编辑与关于页头像的行为要求。
- `root-module-runtime`：route-trace 通道新增策略组模式。

## Impact

- libcore：`root_strategy_group.go`、`rootbox.go`、`box.go`、`root_route_trace.go`、`root_tool_speed_tool.go`。
- rootmodule：`channel_route_trace.go`、`package/README.md`、`README.zh-CN.md`。
- Android：`bg/`（BaseService、RootModuleClient/Channel、RootStrategyBridge/Meta、StrategySnapshotHelper）、`ui/`（NodeTopologyPopup、AboutFragment、ContributorAvatars、BalancerSettingsActivity）、`core/WanHttp.kt`、`ktx/LogRedactor.kt`、`route/RuleSetCatalog.kt`、`fmt/internal/BalancerAutoSelectForm.kt`、`SingBoxOptionsUtil.kt`、`ConfigBuilder.kt`、资源与 DataStore 键。
- 不改版本号、签名、内核 pin、`nb4a.properties`；不新增依赖。体积以 PR CI 体积门禁为准（本地 libcore.aar 为存根无法出 APK）。
