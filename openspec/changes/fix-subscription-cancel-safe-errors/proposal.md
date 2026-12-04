## Why

`ImportSubscriptionUseCase`（core-domain，U-07）用 `catch (error: Exception)` 兜底，Kotlin 协程的 `CancellationException` 也是 `Exception`：用户/系统取消一次订阅解析时，它被写成 `subscription_unavailable`（「订阅服务不可用」）并吞掉取消；兜底分支还把原始异常文本（可能含订阅 URL 与 query 令牌）当作面向用户的消息返回。

追踪实际执行路径发现：该用例目前**未接入生产路径**（App 只声明了 `:core-domain` 依赖，没有任何调用）。真正的订阅刷新入口是：

- 手动：分组页「更新」→ `GroupUpdater.startUpdate(byUser = true)` → `GroupUpdater.executeUpdate` → `RawUpdater.doUpdate`；
- 后台：`SubscriptionUpdater.UpdateTask`（:bg 进程 RemoteWorkManager 周期任务）与 `SubscriptionUpdater.checkPendingUpdates`（进入分组页/连接后补跑）→ `GroupUpdater.executeUpdate(byUser = false)`；
- 状态呈现：`GroupManager.Interface.onUpdateSuccess / onUpdateFailure`（GroupFragment）与 `GroupUpdater.updating/progress`。

#123 的手动粘贴/扫码导入（`RawUpdater.parseRaw` 在 ConfigurationFragment/MainActivity/ScannerActivity 的调用）不是订阅刷新，不在本变更范围。

真实路径上的缺口：
1. `executeUpdate` 失败时 `Logs.w(e)` 打完整异常，并把 `e.readableMessage`（可能含 URL/query）直接给用户；
2. `RawUpdater` 每个 UA 尝试把 `readableMessage` 写进日志；过滤正则写进日志；Clash 单节点解析失败 `Logs.w(e)` 打完整异常；`parseProxies` 以 debug 级打印整条节点链接（含凭据）；
3. `checkPendingUpdates` 用 `runCatching` 包住整个补跑循环，取消被吞并记为「checkPendingUpdates failed」。

## What Changes

- core-domain：`ImportSubscriptionUseCase` 取消信号原样向上抛，不改 `lastErrorCode`；非模块错误映射为稳定码 `subscription_unavailable`，消息为固定文案，不含原始异常文本。
- App：新增纯 JVM 的 `SubscriptionFailureReason.classify(Throwable)`，把失败归入稳定安全分类（`network_timeout`、`network_unreachable`、`tls_error`、`insecure_link`、`invalid_link`、`no_nodes`、`data_update_pending`、`subscription_changed`、`storage_error`、`unknown`）。`executeUpdate` 的日志与用户提示都只用分类；取消继续向上抛。
- App 日志：上述日志点改为只写异常类名或分类，不写 URL/query、节点链接、过滤正则或异常消息。
- `checkPendingUpdates` 的取消向上抛，不记为失败。
- 部分成功沿用既有契约：只有通过解析与校验的节点在同一事务内提交；`customOutboundJson/customConfigJson` 覆写保留逻辑不改。

## Capabilities

### Modified Capabilities

- `android-application`：订阅刷新的取消语义与失败原因分类、日志脱敏。

## Impact

- core：`core/domain/.../ImportSubscriptionUseCase.kt` 及其测试。
- Android：`group/GroupUpdater.kt`、`group/RawUpdater.kt`、`ktx/Formats.kt`（仅日志与失败计数挂钩）、`bg/SubscriptionUpdater.kt`、新增 `group/SubscriptionFailureReason.kt`、中英文字符串。
- 不涉及 libcore、构建链、版本号、Room schema。
