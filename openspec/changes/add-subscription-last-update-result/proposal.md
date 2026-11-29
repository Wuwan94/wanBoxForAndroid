## Why

订阅组的后台/手动更新结果目前只在手动更新时弹一次 Snackbar/对话框，后台更新（周期任务、补跑）的成败用户完全看不到；失败原因还可能带原始 URL。参考 FlClash 的可展开诊断与 sing-box Android 区分本地/远程来源的做法，在既有订阅组详情（分组设置页）内提供「上次更新」区块，只展示已经确认的最近一次结果。

## What Changes

- 领域（core-contracts / core-domain，纯 JVM）：
  - `SubscriptionUpdateRecord`：组 ID、开始/结束时间、结果（成功 / 部分成功 / 失败）、已更新/失败/跳过数、按分类聚合的原因（最多 10 条，每条为安全分类码 + 次数）。
  - `SubscriptionUpdateAttempt`：`Completed` / `Failed(reason)` / `Cancelled`。
  - `RecordSubscriptionUpdateUseCase`：把一次尝试折叠成记录并通过 `SubscriptionUpdateRecordStore.update(groupId, transform)` 原子写入；`Cancelled` 不写；开始时间早于已存记录的结果不覆盖（同组旧请求晚到）；只按组隔离。
  - `SubscriptionUpdateRecordCodec`：紧凑文本编码，只含数字与分类码；解码失败视为「未更新」。
- App：
  - 持久化复用现有 `PublicDatabase` 键值表（`DataStore.configurationStore` 同表），键 `subscriptionLastUpdate_<groupId>`，每组只存最新一条；读-合并-写在同一 Room 事务内，跨 main/:bg 进程安全。不改 Room schema，无迁移。删除分组时删除该键。
  - `GroupUpdater.executeUpdate` 在真实刷新结束后记录：成功/部分成功（`RawUpdater.doUpdate` 在事务提交后返回计数）、失败（安全分类）、取消（不记录并上抛）。被跳过的早退（无订阅、数据重置挂起、已在更新、用户拒绝确认）不算一次运行，不记录。
  - 计数口径：已更新 = 新增 + 变更/重排 + 删除；跳过 = 未变化 + 去重 + 被过滤 + 熔断保留未删；失败 = 单节点解析失败（只计最终被采用的解析策略）。
  - 分组设置页订阅分类内新增「上次更新」偏好项：未运行显示「未更新」；有记录显示时间、结果与三项计数；点击展开/收起最多 10 条原因的本地化文案；进入页面与回到前台时重新读取。
- 不保存原始订阅文本、URL、凭据或完整异常；不加依赖、轮询、通知、重试队列或云同步；不主动触发刷新或网络探测。

## Capabilities

### Modified Capabilities

- `android-application`：订阅组「上次更新」结果的记录、持久化与展示。

## Impact

- core：`core/contracts/.../Dtos.kt`、`SubscriptionPort.kt`（新增存储端口）、`core/domain/.../RecordSubscriptionUpdateUseCase.kt`、`core/testing` 假存储及测试。
- Android：`group/GroupUpdater.kt`、`group/RawUpdater.kt`、`ktx/Formats.kt`（失败计数挂钩）、新增 `group/SubscriptionUpdateHistory.kt`、`group/SubscriptionUpdateSummary.kt`、`database/GroupManager.kt`（删除清理）、`utils/BackupHelper.kt` 与 `group/editor/GroupEditorService.kt`（排除记录键）、新增 `group/SubscriptionUpdateRecordKeys.kt`、`widget/MultilineSummaryPreference.kt`、`ui/GroupSettingsActivity.kt`、`res/xml/group_preferences.xml`、中英文字符串。
- 备份与编辑器：记录键是本机展示状态，导出便携备份时排除，也不计入分组编辑器的输入版本（避免一次后台失败写入让 Root 侧候选提交误判 `input_version_conflict`）。崩溃报告会列出键值表，记录内容只有计数与分类码。
- 不涉及 libcore、构建链、版本号。
