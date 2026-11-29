## 1. 领域契约（core-contracts / core-domain）

- [x] 1.1 红测：成功 / 混合失败 / 全失败 / 取消 / 旧结果晚到 / 跨组隔离 / 原因上限 10 / 不安全原因码归一为 `unknown` / 编解码往返与损坏输入。
- [x] 1.2 实现 `SubscriptionUpdateRecord`、`SubscriptionUpdateAttempt`、`SubscriptionUpdateRecordStore`、`RecordSubscriptionUpdateUseCase`、`SubscriptionUpdateRecordCodec`，`:core-domain:test` 转绿。

## 2. App 端到端切片

- [x] 2.1 红测（App JVM）：摘要格式化（未更新、三种结果、展开原因、长文案）；入口契约（`executeUpdate` 在成功/失败/取消三处调用记录、`RawUpdater` 返回计数、设置页读取记录、删除分组清理键）。
- [x] 2.2 实现键值表存储、`executeUpdate` 接线、设置页「上次更新」项与中英文字符串；相关 `:app:testOssDebugUnitTest` 与 `:app:testPreviewDebugUnitTest` 用例转绿。
- [x] 2.3 本地：`git diff --check`、`:core-domain:test`。

## 3. CI 与真机验证

- [ ] 3.1 `verify-android` OSS/Preview 单测与构建（未推送，待授权）。
- [ ] 3.2 真机（无设备，未测）：成功、部分失败、全失败、更新中取消、重进页面、强杀进程重启、系统字号最大、中英文切换各截图；导出诊断中无订阅 URL。

> 本地插桩用例 `SubscriptionUpdateHistoryPersistenceTest`（真实 PublicDatabase、重开数据库、备份与编辑器排除）已编译通过（`:app:compileOssDebugAndroidTestKotlin`），本地无模拟器，**未运行**。
