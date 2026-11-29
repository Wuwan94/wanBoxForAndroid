## 1. 取消语义与安全原因分类

- [ ] 1.1 红测：`ImportSubscriptionUseCase` 取消时抛出 `CancellationException` 且不写 `lastErrorCode`；兜底消息不含原始异常文本。
- [ ] 1.2 红测：`SubscriptionFailureReason.classify` 对超时/不可达/TLS/非 HTTPS/无节点/数据重置挂起/订阅已变更/未知异常给出稳定分类，结果不含输入中的 URL/令牌。
- [ ] 1.3 实现：用例与 `GroupUpdater.executeUpdate`、`RawUpdater`、`parseProxies`、`SubscriptionUpdater.checkPendingUpdates` 改用分类/类名日志，取消上抛；契约测试锁定 App 入口接线。
- [ ] 1.4 本地：`:core-domain:test`、相关 `:app:testOssDebugUnitTest` 用例、`git diff --check`。

## 2. CI 与真机验证

- [ ] 2.1 `verify-android` 的 OSS/Preview 单测与构建通过（未推送，待授权）。
- [ ] 2.2 真机：断网/非 HTTPS/无效订阅各手动更新一次，提示为分类文案，`logcat` 与导出诊断中无订阅 URL/query；更新中退出分组页或停止服务，不出现「服务不可用」（无设备，未测）。
