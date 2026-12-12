# v3.0.21-preview.8 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 当前为未发布候选准备中，尚无候选构建产物；弹窗验证门禁未通过，当前不可供负责人审批。正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.7](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.7)。

本版在 `v3.0.21-preview.7` 之后新增的用户可见变更为节点页菜单修复：[PR #176](https://github.com/Wuwan94/wanBoxForAndroid/pull/176) 先设置节点专用 popup theme 并关闭 AppCompat 锚点重叠；后续 [PR #179](https://github.com/Wuwan94/wanBoxForAndroid/pull/179)（合并提交 `5564ee2ba94a12a823132c07d55496b3122ea592`）再关闭平台层锚点重叠。本版不升级 sing-box 内核。

### 【节点页：修复「更多」菜单遮挡顶部工具栏】

- 节点页常规浏览模式下，在父类初始化 Toolbar 菜单 presenter 前设置节点专用 popup theme；平台层与 AppCompat 层同时明确设置 `overlapAnchor=false`，避免菜单首行跑到工具栏上方。
- 仅作用于节点页常规浏览模式；不改菜单项目、点击行为或共享 Toolbar，也不使用固定像素偏移。
- API 35 Release 触摸插桩回归用例按白→浅灰→黑→custom 顺序覆盖四种主题；每种主题检查 SearchView 收起与展开时的「更多」菜单，并检查节点卡菜单等弹窗几何。PR #179 补齐平台层 `android:overlapAnchor=false` 设置，既有回归测试继续检查两项 overlap 属性与菜单首行几何关系。

### 验证与边界

- `Verify Android Build` [run `48814694294`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48814694294) 在 PR #179 head `38d67e6f876278db2604abb3145733323e646466` 上通过（4 项成功、2 项按条件跳过）；Release 插桩 JUnit 90 项、0 失败/0 错误/2 跳过。该 run 中 custom + 展开搜索的 Toolbar 底边 y=368、菜单首行 y=387（净空 19px），两项 overlap 属性关闭，且 0–300 ms 几何稳定；此 run 验证 PR 代码，不是 preview.8 候选构建。
- 修复后证据仍有冲突：修复前 PR #178 head `8fe701a0bb4a3378ec2633a121f7dc9487bf6506` 的 [run `48786628290`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48786628290) 失败；PR #179 的上述 run 通过，但后续 PR #178 head `c6340767d835549a6573a4dc07dabe9181659541` 的 [run `48824486503`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48824486503) 再次在 custom 主题展开搜索时失败。失败发生于白→浅灰→黑→custom 的主题顺序；首行 y=190、Toolbar 底边 y=368，`appCompatOverlap=false`、`platformOverlap=false`、`actualOverlap=false`，但 `aboveAnchor=true`，且几何持续错误至 300 ms。
- 同为修复后源码的诊断 [run `48944203214`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48944203214)（head `bd9a1c997b0837d70323257b5f51bfca8b1b6d21`，包含 main `5564ee2ba94a12a823132c07d55496b3122ea592`）中，4 个 fresh custom-first 样本均为首行 y=387、Toolbar 底边 y=368、13 行；但它没有复现失败的白→浅灰→黑→custom 顺序。根因与稳定性尚未确认；须在最新 main 上复验该完整顺序后，才可放行 preview.8 候选构建。
- 真实设备验收尚未完成；CI 模拟器结果不代表真机验证。Root 真机矩阵与真实 mTLS 端到端联网也尚未实测。
- 版本码：`3.0.21-preview.8 / 2050`，预览 APK `versionCode=10258`，高于已发布 preview.7 的 `10257`；Root 模块码沿用 `2050`。管理器 APK 与 Root 模块须从同一 Release 成套下载。
- 候选构建：候选准备 PR #178 合入 `main` 后，构建前重新确认 GitHub 远端 `main` 最新 SHA；以 `main` 为 ref 运行 `Preview Build`（`publish_release=false`），将该 SHA 的完整 40 位值写入 `approved_sha`，并核对它与该次 workflow 的 `GITHUB_SHA` 完全一致。候选资产与校验报告须来自同一 run；提交候选审批前再确认 `main` 仍以该 SHA 为 HEAD，否则以更新后的 `main` 重新构建。不得复用旧候选 run `48780813057`，也不得沿用 PR #176 的合并 SHA `9254215fd5ce151100e0cd2643b5be7703105631`（该 SHA 不含 preview.8 元数据）。
- 当前因测试结果冲突且根因未确认，尚无可审批的候选 payload；须先在最新 main 的 API 35 模拟器上重复完整白→浅灰→黑→custom 回归顺序，并保留几何证据。资产就绪后，负责人批准准确候选载荷前，不创建 tag 或公开 Release；审批前逐项核对资产字节数与 SHA-256（包括 `SHA256SUMS` 文件自身）、APK 签名和证书、`module.prop` / `version.json` 版本、ZIP 完整性、`candidate-validation.json` 与 `candidate-size-budget.json`；APK + 普通 Root ZIP 不超过 26 MiB。

---

## 历史归档

### v3.0.21-preview.7 已发布说明

`3.0.21` 预览线第七版（2026-12-09，APK `10257` / 模块 `2050`）：升级官方 sing-box 至 `v1.15.0-alpha.17` 并精简「高级设置」（PR #173 / #174）。已发布 Release 的资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上做稳定性与安全收尾，内核为 `v1.15.0-alpha.16`。已由 preview.7 取代；资产与 SHA-256 见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗与节点身份修复、流量按本地时区分日、扫码与 ZIP 导入修复。已由 preview.6 取代，Release 已按单预览策略清理（原链接现为 404）。

更早的预览（preview.4 及以前、`3.0.20` 线）只留索引，版本码与清理状态见[版本对照](./docs/current-version.zh-CN.md)与 [CHANGELOG](./CHANGELOG.md)。
