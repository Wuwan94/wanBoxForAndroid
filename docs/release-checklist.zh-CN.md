# v3.0.19 正式版发布清单

本版 **v3.0.19 为正式版（非预览）**：正式线元数据由 `3.0.17 / 2035` 晋升为 `3.0.19 / 2044`（APK `versionCode=10220`、Root 模块码 `2044`），内容承接 `v3.0.17` 之后的全部预览与两项 AnyTLS 导入修复（PR #115 / #116）。按 `release.yml` **两阶段**流程发布：阶段一候选构建（`publish_release=false`）→ 核对 `SHA256SUMS` → 阶段二正式上架（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）。**Root 真机矩阵仍未执行**，不以自动化结果代替真机签核。

## 当前基线与不可变约束

- Android 12+ / minSdk 31 / arm64-v8a / targetSdk 35 / JDK 17 / Build Tools 35.0.1；Gradle 8.13 / AGP 8.11.1 / Kotlin 2.2.21 / KSP 2.2.21-2.0.4 / compileSdk 36 / Room 2.7.2。
- 内核：正式版 `v3.0.19` 为 `reF1nd/sing-box v1.15.0-alpha.13-reF1nd`；已发布预览 `v3.0.21-preview.7` 与主线 `main` 均为官方 `v1.15.0-alpha.17`（`fcb5e9cd`）加仓库内可复核兼容补丁。
- 模块拥有代理生命周期；管理器为瘦 APK，不引入多内核、不恢复 VPN、不重做 UI。不删除或改名设置键、不改默认值；TLS 默认证书验证；日志不得含备份内容、节点凭据、订阅原文。
- 本版元数据：正式线 `3.0.19 / 2044`（APK `10220`、模块 `2044`）；最近已发布预览 `3.0.21-preview.7 / 2050`（APK `10257`、模块 `2050`）；当前源码预览线 `3.0.21-preview.8 / 2050`（未发布候选，派生 APK `10258`、模块 `2050`）；正式线 `SINGBOX_VERSION` 口径不变。

## 版本规则（`nb4a.properties`）

| 字段 | 本版值 | 说明 |
|---|---|---|
| `VERSION_NAME` | `3.0.19` | tag 必须严格等于 `v$VERSION_NAME` → `v3.0.19` |
| `VERSION_CODE` | `2044` | APK `versionCode = 2044 × 5 = 10220`；Root 模块码 `2044` |
| `PRE_VERSION_NAME` | `3.0.21-preview.8` | 未发布候选源码线；派生预览 APK `versionCode=10258` |
| `PRE_VERSION_CODE` | `2050` | 必须 `> VERSION_CODE`（`preview.yml` 硬断言）；模块码 `2050` |
| `SINGBOX_VERSION` | `v1.15.0-alpha.13-reF1nd`（正式版 `v3.0.19`） | 与 v3.0.14 一致；主线与已发布预览均为 `v1.15.0-alpha.17` |

`×5` 换算与渠道判定由 `tools/version_code.py` 统一实现，两条渠道不得各自用 shell 算术推断。升级方向硬门禁：APK `10220` 高于 `v3.0.17`（`10175`）、`v3.0.14`（`10130`）、`v3.0.11`（`10065`）；模块 `2044` 高于 `2035 / 2026 / 2013`。

## 发布前门禁清单（G1–G13）

| ID | 门禁 | 失败处理 |
|---|---|---|
| G1 | 4 个 `release.yml` 作业固定 `ubuntu-24.04`；Go `1.26.10`、JDK 17、NDK `25.0.8775105`；其余工作流同步固定 | 停止 |
| G2 | `libcore` 与 `rootmodule` 的 Go 测试（含 `-race`） | 停止 |
| G3 | `app:testOssDebugUnitTest`、`app:compileOssDebugAndroidTestKotlin`、`:core-domain:test`、Python 全量单测 | 停止 |
| G4 | tag == `v$VERSION_NAME`；tag 不存在；dispatch 的 `approved_sha` == `github.sha` | 停止 |
| G5 | `version_code.py --enforce`：APK `> 10065`、模块 `> 2013` | 停止 |
| G6 | `aapt`：包名 / `versionName=3.0.19` / `versionCode=10220` / `minSdk=31` / `targetSdk=35`；`verify_apk_abi.py --thin`；`lib/` 条目为 0 | 停止 |
| G7 | `apksigner`：v1 / v2 / v3 签名块全验（`Verified using vN scheme: true`，校验起点固定 `--min-sdk-version 23`；minSdk 31 下不带该参数会把 v1 / v2 判为不适用）+ 证书 `80ecee…21f6`；**下载 v3.0.11 实际 APK 做跨版本包名 / 签名 / 版本码比对** | 停止 |
| G8 | 正式模块 `--channel formal`；`module.prop` 为 `3.0.19` / `2044`；ZIP 完整性 | 停止 |
| G9 | 普通模块 ZIP 与带管理器 ZIP 均通过 `python3 -m zipfile -t` | 停止 |
| G10 | 资产白名单恰为 `{APK, 普通模块 ZIP, 带管理器 ZIP, SHA256SUMS}` | 停止 |
| G11 | 上传前 `sha256sum --check`；发布后回读资产并比对大小 / SHA256 | 停止 |
| G12 | `verify_upgrade` 静态契约（同包名、同签名、版本码严格递增）；`publish needs: [build, verify_upgrade]` | 停止 |
| G13 | 发布后 Release 的 `prerelease=false`、资产数量 / 名称 / 大小 / digest 与本地一致；**正式版不得触发 prune** | 停止 |

CI 层**不执行**覆盖安装；`verify_upgrade` 只保留纯静态契约硬门禁，工作流输出明确标注「CI 层不执行覆盖安装，真机 D1–D10 未验证」。

## 流程顺序（两阶段，不可跳步）

```
S1 从最新 main 建 chore/release-v3.0.19：升版 nb4a.properties、同步七份发布文档与检查器
S2 Verify Android Build 全绿 → --merge 合入 main，记录合并提交 SHA（APPROVED_SHA）
S3 阶段一（候选构建）：release.yml，tag=v3.0.19、publish_release=false、approved_sha=<合并提交 SHA>，
   产出候选资产并取得 SHA256SUMS 文件自身哈希（expected_checksums_sha256）
S4 阶段二（正式上架）：release.yml，publish_release=true，填阶段一的 candidate_run_id 与 expected_checksums_sha256
S5 发布后回读：prerelease=false、四件套吻合、tag / targetCommitish / APPROVED_SHA / APK 内
   version-control-info 四处同源、旧正式版保留
S6 收尾 PR：把 run ID、实测字节与 SHA-256 回填到本清单与版本对照
```

> Release 正文由 CI 从 `RELEASE_NOTES.md` 复制生成；发布后若需勘误，只编辑 Release 正文（`PATCH /repos/{owner}/{repo}/releases/{id}`），不覆盖 tag、不重发同名 Release。

## 本次发布（v3.0.19）证据

- 升版 PR #122 合并提交 `40a493b0`（即 `APPROVED_SHA`），`Verify Android Build` 首跑红在已知三项模拟器 UiAutomation 抖动，重跑后 debug 与 release 两轮插桩全绿。
- 阶段一候选 run `46145795043` 四作业全 success（`Publish Release` skipped）；候选 `SHA256SUMS` 自身 SHA-256 `0d9a403d…6fe0c0`（315 B），APK `6384919` B + 模块 `18333487` B = 23.57 MiB < 26 MiB。
- 阶段二 run `46147428482`（带 `candidate_run_id` 与 `expected_checksums_sha256`），2026-11-28T13:25:53Z 上架；回读 `prerelease=false`、四处同源 `40a493b`、`v3.0.17 / v3.0.14 / v3.0.11` 保留。真机矩阵仍未执行。

## 当前源码预览候选（v3.0.21-preview.8）

- 来源：preview.7 之后，[PR #176](https://github.com/Wuwan94/wanBoxForAndroid/pull/176) 与后续 [PR #179](https://github.com/Wuwan94/wanBoxForAndroid/pull/179) 调整了节点页菜单 popup theme 与锚点设置；PR #179 合并提交 `5564ee2ba94a12a823132c07d55496b3122ea592` 在 AppCompat 设置之外补齐平台层 `android:overlapAnchor=false`。源码变更仅涉及节点页常规浏览菜单，不升级 sing-box 内核、不改共享 Toolbar 或菜单项；实际效果仍待验证。
- 版本：`PRE_VERSION_NAME=3.0.21-preview.8` / `PRE_VERSION_CODE=2050`，APK `versionCode=10258`（严格高于 preview.7 的 `10257`），Root 模块码 `2050`；不得跨版本拼装 APK 与模块。
- 验证：较早的 PR #178 head `8fe701a0bb4a3378ec2633a121f7dc9487bf6506` 的 [run `48786628290`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48786628290) 失败；PR #179 head `38d67e6f876278db2604abb3145733323e646466` 的 [run `48814694294`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48814694294) 通过（4 项成功、2 项按条件跳过），Release 插桩 JUnit 90 项、0 失败/0 错误/2 跳过，custom + 展开搜索首行 y=387、Toolbar 底边 y=368（净空 19px），两项 overlap 属性关闭且 0–300 ms 几何稳定。
- run `48824486503` attempt 1 在白→浅灰→黑→custom 的 custom + 展开搜索场景失败（首行 y=190、Toolbar 底 y=368）；同一 run 的 [attempt 2](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48824486503/attempts/2) 重跑后通过。
- 新的 PR #178 head `d6724c770c9cdfee2c894c96b09a1ac4513cac69` 的 [run `48949198501`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48949198501) 又在该回归方法中失败：白主题通过后，浅灰主题展开搜索首行 y=190、Toolbar 底 y=368；overlap 两属性与实际 overlap 均 false，但 `aboveAnchor=true`，几何稳定错误至 300 ms。后续诊断 [run `48944203214`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48944203214) 的 4 个 custom-first 样本通过，却未覆盖此顺序。根因未确认；须在最新 main 的 API 35 fresh emulator 上将完整主题顺序回归独立运行至少 3 次，并保存各主题的几何快照后再评估候选门禁。真机验证与真实 mTLS 端到端联网仍未完成。
- 候选构建：候选准备变更合入 `main` 后，构建前重新确认 GitHub 远端 `main` 最新 SHA；以 `main` 为 ref 运行 `Preview Build`（`publish_release=false`），把该 SHA 的完整 40 位值填入 `approved_sha`，并核对与该次 workflow 的 `GITHUB_SHA` 完全一致。候选资产与校验报告必须来自同一 run；提交候选审批前再次确认 `main` 仍以该 SHA 为 HEAD，否则用更新后的 `main` 重新构建。不得复用旧候选 run `48780813057`，也不得沿用 PR #176 的合并 SHA `9254215fd5ce151100e0cd2643b5be7703105631`（其不含 preview.8 元数据）。
- 资产核验：从同一候选 run 取得 APK、普通 Root ZIP、合一 ZIP、`version.json`、`SHA256SUMS`、`candidate-validation.json` 与 `candidate-size-budget.json`。逐项核对资产字节数与 SHA-256（含 `SHA256SUMS` 文件自身）、`sha256sum --check`、APK `apksigner verify --verbose --print-certs` 签名/证书、`module.prop` / `version.json` 版本及 ZIP 完整性；APK + 普通 Root ZIP 不超过 `27,262,976` B（26 MiB）。
- 审批门禁：弹窗结果不一致、根因未确认，尚无可审批候选，未构建 preview.8 产物。候选构建前，须在最新 `main` 的 API 35 fresh emulator 上，将现有完整白→浅灰→黑→custom 顺序回归独立运行至少 3 次并保存逐主题几何快照；若复现失败，先追查主题切换/窗口状态，再评估候选门禁。负责人审阅并批准准确候选载荷前，不创建 tag 或公开 Release。

## 已发布预览线（v3.0.21-preview.7）

- 内容：preview.6 之后合入 `main` 的 PR #173（官方 sing-box 升级至 `v1.15.0-alpha.17`）与 PR #174（精简「高级设置」并拆入各设置页）。
- 发布：tag `v3.0.21-preview.7` 与 `APPROVED_SHA` 同为 `a131dc8759f484321a8ea174551b57263f9f34fb`；候选 run `48131267495`，发布 run `48144063040`，于 2026-12-09 上架。
- 资产回读：APK `6615150` B、普通 Root ZIP `18816789` B、合一 ZIP `24694362` B、`SHA256SUMS` `412` B、`version.json` `178` B；APK + 普通模块 `25431939` B（24.25 MiB）< 26 MiB；APK `versionCode=10257`、模块 `3.0.21-preview.7 / 2050`。校验和与发布资产一致。
- 未验收边界：Root 真机矩阵、真实 mTLS 联网、订阅预检真实路由、看门狗链归属、本地时区分日、扫码并发释放均未真机验收。

## 更早的历史预览线（v3.0.21-preview.5，已被 preview.6 取代）

- 内容：preview.4 之后合入 `main` 的六组修复（PR #160–#165）——订阅拉取入站安全加固、看门狗改挂连接接缝、节点身份磁盘合并、流量本地时区分日、扫码与 ZIP 导入报告修复。
- 发布：升版提交 `1d00de2` + 门禁修复 `aceb57c6`（`apksigner` 显式 `--min-sdk-version 23`）即 `APPROVED_SHA`；候选 run `47383205060`（`publish_release=false`，三作业全 success）→ 发布 run `47388208207`，Sat 2026-12-05 1:33 AM CST (UTC+08:00) 上架；tag 与 APK 内 `version-control-info` 同为 `aceb57c6`。
- 资产回读（`sha256sum -c` 三件 OK，asset digest 与候选一致）：APK `6529134` B、普通 Root ZIP `18767632` B、合一 ZIP `24557531` B、`SHA256SUMS` `333` B；APK + 普通模块 `25296766` B（24.12 MiB）< 26 MiB；APK `versionCode=10255`、模块 `3.0.21-preview.5 / 2050`。
- 文档回填 PR #167 合入后执行清理门控（先 dry-run 再实跑，run `47405522835`），`v3.0.21-preview.3` 与 `v3.0.21-preview.4` 的 Release 与 tag 已删除，预览渠道只留 `v3.0.21-preview.5`；该 Release 随后在 preview.6 回填后被清理门控删除（原链接现为 404）。
- 未验收边界：Root 真机矩阵、真实 mTLS 联网、订阅预检真实路由、看门狗链归属、本地时区分日、扫码并发释放均未真机验收。

## 真机待签核矩阵（不能用模拟器代替）

| 维度 | 最低覆盖 | 待验证内容 |
|---|---|---|
| Root | Magisk / KernelSU / APatch 各至少 1 台 | 安装、启停、禁用、卸载后路由与规则清理，无残留断网 |
| 系统 | Android 12 与主流高版本各至少 1 台 | 覆盖安装数据保留、TUN 建立 / 重建 / 关闭 |
| 稳定性 | 杀核心、节点全失效、网络频繁切换 | 看门狗最多 5 次，退避 1/2/4/8/16 秒；五类断线原因落盘，不无限重启 |
| 启动测速 | 冷启动首连、单节点及批量 | URLTest 5 秒总预算，超时 1–60 秒生效，取消不污染结果 |
| 分层调度 | 层级故障转移与回切 | 同层失败后向低层容灾、`currentTier` 下移、连续 3 轮新成功且 60 秒无失败才回切 |
| 更新 | 正常、断网、校验失败 | 校验通过才提示安装；失败清理，旧版仍可用 |
| 数据 | 新旧版本双向备份导入 | 设置键、节点、订阅完整；BalancerBean v5→v7 记录升级与降级导出 |

全部保持“未验证”。发行说明如实标注未做真机回归。

## 发布停止条件（任一命中即停止，不发布）

1. 版本码、签名、包名任一与 v3.0.11 / v3.0.14 不兼容或为降级。
2. 正式 APK 不是瘦管理器（含任何 `lib/` 条目）或 `--thin` 校验未通过。
3. TLS 默认证书验证被破坏、`globalAllowInsecure` 可在未显式授权下生效、无效证书回归测试失败。
4. 构建环境未固定、Go / Kotlin / Android / Python 测试未通过、资产白名单 / 两个 ZIP 完整性 / SHA256 任一门禁失败。
5. tag 未指向获批 PR 合并后的确切提交，或 tag 已存在。
6. 阶段二缺少同一提交的成功候选 run 或 `SHA256SUMS` 文件哈希与候选不一致。
7. 发布后资产回读与本地 `SHA256SUMS` 不一致，或 `prerelease` 不为 `false`。

命中任一项时：保留已完成产物与证据，报告具体失败项与原因，**不删除旧版、不覆盖 tag、不强推**。
