## MODIFIED Requirements

### Requirement: WebUI 和下载体积必须有自动门禁

源 WebUI 文件总量与模块 ZIP 内 WebUI 未压缩内容 MUST 各不超过 1 MiB（恰为 1,048,576 字节通过，多 1 字节失败）。`index.html`、`app.mjs`、`controller.mjs`、`style.css` 四个固定文件 MUST 在源与 ZIP 中恰好各出现一次，缺少、多出或重名 MUST 失败并指出具体文件；ZIP 内每个文件的内容 MUST 与源文件 SHA-256 一致，不得只比较字节数；ZIP 无法解析 MUST 作为输入错误失败。

每个 PR（包括 fork PR）与每次 `workflow_dispatch`（无论派发在 main 还是其他分支、无论 `skip_app` 取值）MUST 运行不依赖 `libcore`/Android app 作业成败的 WebUI 检查：Node 行为测试，以及按固定 `webroot/` 路径生成的门禁探针 ZIP 与源的检查。探针 MUST 标记为非实包，其 JSON、报告与 artifact 名 MUST 与真实模块 ZIP 证据不同，且 MUST NOT 被当作实包证据。

app 作业一旦运行，MUST 在模块构建步骤之后、不论 APK 构建或模拟器步骤是否失败，都对真实普通模块 ZIP 单独运行 `--webui-only`，且不要求 APK、模拟器或签名 secret。ZIP 未生成时 MUST 记录「未测」与原因并使该检查失败。汇总 MUST 列出事件、ref、head SHA、run 链接与各项 通过/失败/未测；完整运行（未设 `skip_app=true`）缺少真实 ZIP 证据 MUST NOT 判为通过；`skip_app=true` MUST 记为明确跳过并注明不是完整 CI。fork PR MUST 保持只读 token 权限。

Preview 候选 MUST 对实际模块 ZIP 执行该门禁；若同步产出带管理器的合一包，MUST 核对其 WebUI 与源一致、内嵌 `manager.apk` 与配套 APK 一致。模块 ZIP 与配套 APK 的下载总量仍 MUST 独立满足 27,262,976 字节预算（恰等于通过，多 1 字节失败），合一包 MUST NOT 替代该总量口径；不得改变 Release/Tag 语义。

#### Scenario: WebUI 体积超过上限

- **GIVEN** 源 WebUI 或 ZIP 内静态资源超过 1 MiB
- **WHEN** PR、手动派发或 Preview 候选体积门禁运行
- **THEN** 门禁失败并指出超限项
- **AND** 不以压缩率掩盖 ZIP 内过大的 WebUI 原始 payload

#### Scenario: ZIP 内 WebUI 与源同大小但内容不同

- **GIVEN** 真实模块 ZIP 内 `controller.mjs` 与源字节数相同但内容不同
- **WHEN** 运行 `size_budget.py --webui-only`
- **THEN** 门禁失败并指出 `controller.mjs`
- **AND** JSON 中 `webui_content_match` 为 false

#### Scenario: 手动派发在功能分支上运行

- **GIVEN** 维护者在非 main 分支上手动派发 `Verify Android Build`，未勾选 `skip_app`
- **WHEN** workflow 运行
- **THEN** `Root WebUI tests and size` 与真实模块 ZIP 的 `--webui-only` 检查都运行，与 main 派发执行的步骤相同
- **AND** 汇总记录该分支 ref 与 head SHA，不以同树 PR 的结果代替

#### Scenario: 模拟器失败但模块已生成

- **GIVEN** app 作业中模拟器步骤失败，模块 ZIP 已构建
- **WHEN** 后续步骤运行
- **THEN** 真实模块 ZIP 的 `--webui-only` 检查仍运行并上传 `module-zip-webui-evidence`

#### Scenario: 完整运行缺实包

- **GIVEN** 未设 `skip_app=true`，而 libcore 失败导致 app 被跳过或模块 ZIP 未生成
- **WHEN** WebUI 证据汇总运行
- **THEN** 真实普通模块 ZIP 一项记为「未测」并写明原因
- **AND** 汇总判定失败，不标绿

#### Scenario: skip_app 明确跳过

- **GIVEN** 手动派发并设 `skip_app=true`
- **WHEN** workflow 运行
- **THEN** 源/探针与 Node 行为检查照常运行
- **AND** 真实 ZIP 记为「未测（skip_app=true，不是完整 CI）」

#### Scenario: 合一包内嵌 APK 与配套 APK 不一致

- **GIVEN** Preview 候选同时产出普通模块 ZIP、APK 与带管理器合一包，合一包内 `manager.apk` 与配套 APK 不同
- **WHEN** 运行 `size_budget.py --bundle`
- **THEN** 门禁失败并指出 `manager.apk`
- **AND** 下载总量仍按普通模块 ZIP + APK 计算
