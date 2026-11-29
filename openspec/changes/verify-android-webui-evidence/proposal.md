## Why

`verify-android.yml` 的 `Root WebUI tests and size` 作业只在 `pull_request` 运行；`app` 作业里对真实模块 ZIP 的 WebUI 检查也只在 PR 上运行。手动 `workflow_dispatch`（无论 main 还是功能分支）因此拿不到 WebUI 行为与体积证据，`skip_app=true` 与「完整 CI」之间也没有可审查的区分。探针 ZIP 与真实模块 ZIP 写同一个 JSON 名（`$RUNNER_TEMP/webui-size-budget.json`），且两者都不上传为 artifact，探针结论可能被误读为实包结论。

现有 `size_budget.py --webui-source` 已对源与 ZIP 内 WebUI 执行 1 MiB 硬判，合并门禁（PR）因此并非完全未校验；缺口在于：手动派发不跑、实包与探针证据不分离、只比文件集与字节数而不比内容、同步产出的合一包没有核对 WebUI 与内嵌 APK。

## What Changes

- `Root WebUI tests and size` 去掉仅 PR 的条件：`pull_request` 与所有 `workflow_dispatch`（含 `skip_app=true`）都运行；Node 行为结果以 TAP 文件保留，源/探针结论写入 `webui-source-probe.{zip,json,md}` 与 `status.json`（`real_package=false`），上传为 artifact `webui-source-probe-evidence`。
- `app` 作业在 `Build Magisk module` 之后无论前序成败（APK 缺失、模拟器失败）都对真实普通模块 ZIP 运行 `--webui-only`，产出 `module-zip-webui.{json,md}` 与 `status.json`（`real_package=true`），上传为 `module-zip-webui-evidence`；ZIP 未生成时写「未测」及原因并使该步失败。
- 新增 `WebUI evidence summary` 作业（`needs: [webui-budget, app]`、`always()`）：输出事件、ref、head SHA、run 链接和各项 通过/失败/未测；完整运行缺实包证据或任一失败即红；`skip_app=true` 记为明确跳过、不是完整 CI。
- `tools/size_budget.py`：WebUI 文件集错误指出缺少/多出项；四个 WebUI 文件按 SHA-256 与源逐一比对；新增 `--bundle`，同步产出的合一包须 WebUI 与源一致、`manager.apk` 与 `--apk` 一致，合一包不计入下载总量（总量仍为普通模块 ZIP + APK ≤ 27,262,976 B）。`preview.yml` 候选校验传入 `--bundle`。
- 新增 `tools/workflow_conditions.py`：离线解析 workflow（不依赖 PyYAML）并按 GitHub 语义评估 `if`/`needs`，供单测模拟事件与失败组合。
- 不改 Release/Tag 语义、版本号、签名、权限（顶层仍 `contents: read`）；不改 `verify-android.yml` 中 25 MiB 注释（由发布状态切片处理）。

## Capabilities

### New Capabilities

无。

### Modified Capabilities

- `root-module-webui`：WebUI 门禁在 PR 与手动派发都运行；源/探针与真实模块 ZIP 证据分开命名；实包缺失显式「未测」且完整运行不标绿；ZIP 内容与源逐一比对；合一包核对 WebUI 与内嵌 APK。

## Impact

- 构建链 / CI：`.github/workflows/verify-android.yml`、`.github/workflows/preview.yml`（仅候选体积校验一行）。
- 开发工具：`tools/size_budget.py`、`tools/webui_evidence.py`、`tools/workflow_conditions.py` 及其测试（`tools/test_size_budget.py`、`tools/test_webui_evidence.py`、`tools/test_verify_android_workflow.py`）。CI 直接调用的工具与既有 `size_budget.py` 同放 `tools/`，以便 `unittest discover -s tools` 收录。
- 不涉及 libcore、Android 应用代码、模块运行时与发布资产。
