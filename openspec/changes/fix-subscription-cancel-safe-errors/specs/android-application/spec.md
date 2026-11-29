## ADDED Requirements

### Requirement: 订阅刷新的取消必须向上传递

订阅刷新（core-domain `ImportSubscriptionUseCase` 与 App 实际路径 `GroupUpdater.executeUpdate` / `SubscriptionUpdater`）收到协程取消时 MUST 把 `CancellationException` 原样向上抛出，MUST NOT 把取消记录为失败、`subscription_unavailable` 或「服务不可用」，MUST NOT 改写引擎的 `lastErrorCode`。

#### Scenario: 解析中被取消

- **GIVEN** 订阅端口在解析时抛出 `CancellationException`
- **WHEN** 调用 `ImportSubscriptionUseCase`
- **THEN** 调用方收到 `CancellationException`
- **AND** 引擎 `lastErrorCode` 保持为空

### Requirement: 订阅失败只暴露稳定安全的原因分类

订阅刷新失败时，面向用户的提示与日志 MUST 只包含稳定的原因分类码（`[a-z_]{1,80}`）或其本地化文案，MUST NOT 包含原始订阅 URL、query、节点链接、配置文本、令牌、PEM 或原始异常消息。无法识别的异常 MUST 归为 `unknown`。

#### Scenario: 含令牌的网络异常

- **GIVEN** 刷新时抛出消息为 `https://sub.example/?token=SECRET` 的 `UnknownHostException`
- **WHEN** 对该异常分类
- **THEN** 得到 `network_unreachable`
- **AND** 分类结果与用户提示均不含 `SECRET` 或 URL

#### Scenario: 用例兜底不泄露异常文本

- **GIVEN** 订阅端口抛出消息含 URL 的普通异常
- **WHEN** 调用 `ImportSubscriptionUseCase`
- **THEN** 返回 `Failure("subscription_unavailable", …)`，消息为固定文案且不含 URL
