## Why

Root 模块静态 WebUI（`rootmodule/package/webroot/app.mjs`）有两个会调用特权 bridge 的入口：生命周期按钮触发的 `perform()` 与“导出事件”按钮触发的 `exportEvents()`。两者都通过 `managerExecutor` 调用 `globalThis.ksu.exec`，并依赖同一个模块级 `busy` 标志拒绝重入。现有 `rootmodule/test_webui.mjs` 只覆盖了无桥接禁用与首屏 `logs`/单次刷新，**没有任何测试覆盖两个入口的交错**：一个操作进行中点另一个按钮、桥接同步回调、桥接抛错、非零退出以及 60 秒超时后的恢复与回调清理。共享 `busy` 契约因此只靠阅读代码保证，一旦有人给导出单独加忙标志或漏掉 `finally`，现有测试仍会全绿。

本变更先补双向交错测试，再观察是否存在缺口；只有测试暴露缺口时才做最小修正，不重写状态机。

## What Changes

- 在 `rootmodule/test_webui.mjs` 新增可编排的桥接 stub（挂起 / 同步成功 / 同步失败 / 抛错，迟到回调按 KernelSU `evaluateJavascript` 语义静默丢弃）与 `node:test` 可控时钟（`setTimeout`、`Date`）。
- 新增 2 个方向 × 6 种结果（成功、非零退出、同步回调成功、同步回调失败、抛错、60 秒超时）共 12 个交错测试：进行中所有按钮禁用、重入点击不触发 bridge、结束后按钮恢复、错误文案稳定且不含 stderr/秘密、不残留 `__wanboxWebUIExec*` 全局回调、恢复后另一入口可立即执行；超时用例验证 59.999 秒仍忙、60 秒恢复、迟到回调不复活旧操作。
- 新增导出内容用例（仅 `time`/`code`、导出时间来自可控时钟、Blob URL 释放）与“桥接对象缺少 `exec` 时全部禁用”用例。
- 实施结果：新测试在基线实现上即全部通过，未发现缺口，**未修改 `app.mjs`/`controller.mjs`/`index.html`/`style.css`**。测试灵敏度用 7 个人工变异验证（见 tasks）。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `root-module-webui`: 明确 `perform()` 与 `exportEvents()` MUST 共享同一忙态并拒绝重入，任一结果（含 60 秒超时）后 MUST 恢复且不残留全局回调。

## Impact

- 仅 Root 模块 WebUI 测试：`rootmodule/test_webui.mjs`。
- 不涉及 libcore、Android App、构建链、打包白名单或工具布局；WebUI 四个分发文件字节不变，1 MiB 体积预算不受影响。
- 固定命令白名单、CSP、无 HTTP 服务、不输出 stderr/秘密的约束保持不变。
- 测试使用 `node:test` 的 MockTimers（Node 22 标记为 experimental，会打印 ExperimentalWarning）；`Date` mock 需要 Node ≥ 20.11。CI 工作流当前未固定 Node 版本，依赖 runner 自带 Node。
