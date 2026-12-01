## ADDED Requirements

### Requirement: WebUI 特权操作必须共享忙态并拒绝重入

WebUI 中生命周期/刷新操作（`perform()`）与事件导出（`exportEvents()`）MUST 共享同一个忙态。任一操作进行中，所有动作按钮与导出按钮 MUST 处于禁用状态，且对任一入口的再次调用 MUST NOT 调用管理器 bridge。操作以成功、非零退出、同步回调、bridge 抛错或 60 秒超时任一方式结束后，页面 MUST 释放忙态、恢复按钮、显示稳定且不含 stderr 或秘密的文案，并 MUST NOT 残留本次调用注册的全局回调；超时后迟到的回调 MUST NOT 改变页面状态。无可用 bridge 时所有按钮 MUST 保持禁用。

#### Scenario: perform 进行中点击导出

- **GIVEN** 页面已连接 bridge，用户点击“启动”且 bridge 尚未回调
- **WHEN** 用户点击“导出事件”或任一生命周期按钮
- **THEN** bridge 只收到一次 `wanboxctl start` 调用
- **AND** 所有按钮保持禁用直到启动流程结束
- **AND** 结束后按钮恢复、无残留全局回调，随后导出可立即执行

#### Scenario: 导出进行中点击启停

- **GIVEN** 用户点击“导出事件”且 `wanboxctl logs` 尚未回调
- **WHEN** 用户点击“启动”“停止”“重启”或“刷新状态”
- **THEN** bridge 不收到新的调用
- **AND** 导出结束后（成功下载一次或显示稳定错误）按钮恢复，启停可立即执行

#### Scenario: 60 秒超时恢复

- **GIVEN** 任一操作进行中且 bridge 从不回调
- **WHEN** 时钟推进到 60 秒
- **THEN** 页面显示稳定失败文案并恢复按钮，回调已被清理
- **AND** 59.999 秒时页面仍处于忙态
- **AND** 超时后 bridge 迟到的回调被丢弃，不改变页面状态
