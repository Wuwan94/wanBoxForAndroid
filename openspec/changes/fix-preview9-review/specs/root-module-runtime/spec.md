## ADDED Requirements

### Requirement: route-trace 通道提供策略组控制面

模块 `/v1/route-trace`（token 鉴权）MUST 接受 `group-snapshot`、`group-check`、`group-pin` 模式；`member` 参数 MUST 只允许与 `group-pin` 同时出现且不超过 255 字节，否则返回 400。rootbox MUST 复用 `BoxInstance` 的策略组控制器；组不存在、不是策略组或锁定被拒绝时 MUST 返回 503 而非空快照。`group-check` 的预算 MUST 覆盖 60 秒手动检测上限。

#### Scenario: 非 group-pin 模式携带 member
- **GIVEN** 已鉴权请求 `mode=trace&member=x`
- **WHEN** 模块校验查询参数
- **THEN** 返回 400 且不连接 rootbox socket

#### Scenario: 组不存在
- **GIVEN** rootbox 当前配置不存在 tag 为 `missing` 的策略组
- **WHEN** 请求 `mode=group-snapshot&target=missing`
- **THEN** 模块返回 503
