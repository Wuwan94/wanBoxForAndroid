## ADDED Requirements

### Requirement: thin Root 构建不得留下空页与死按钮

thin 构建（`CoreRuntime.available == false`）下，策略组统计 MUST 经 Root 模块 route-trace 通道读取 rootbox 内策略组快照；任一环节失败 MUST 返回空结果并如实显示不可用，MUST NOT 伪造快照。拓扑探测在 Root 端点补齐前 MUST 在创建任何探测之前提示不支持。

#### Scenario: Root 已连接时读取策略组快照
- **GIVEN** thin 构建处于 Root 模式且已连接，当前配置含策略组
- **WHEN** 用户打开策略统计页或点击检测/锁定
- **THEN** App 经 `/v1/route-trace?mode=group-snapshot|group-check|group-pin` 取得快照并按本代配置映射显示成员

#### Scenario: thin 构建打开拓扑弹窗
- **GIVEN** `CoreRuntime.available == false`
- **WHEN** 用户触发节点拓扑探测
- **THEN** 显示 `node_topology_thin_unsupported` 提示且不发起任何探测

### Requirement: 自动择优策略组可在编辑页配置

策略组编辑页 MUST 提供 selectionMode（沿用策略/latency/priority/fallback）及其 balance*/fallback*/interruptOnSwitch/learnFromConnections 编辑项，写回前 MUST 归一化非法值；没有消费者的 `countryFilter` MUST NOT 暴露。

#### Scenario: 选择延迟最低并开启负载均衡
- **GIVEN** 用户在编辑页选择 latency 并开启负载均衡、间隔 45 秒
- **WHEN** 保存并生成配置
- **THEN** 该组生成 `autoselect` 出站，`balance_enabled=true`、`balance_interval=45s`

### Requirement: 关于页头像下载受限

头像下载 MUST 仅允许 https 且不得跟随降级重定向，MUST 有 5 秒整体超时、256 KiB 流式上限、最多 4 个并发，解码前 MUST 校验尺寸，缓存 MUST 7 天过期。

#### Scenario: 超大响应
- **GIVEN** 头像响应体超过 256 KiB 且无 Content-Length
- **WHEN** 流式读取越过上限
- **THEN** 请求立即中止，头像回退为首字母
