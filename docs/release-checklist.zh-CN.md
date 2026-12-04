# v3.0.19 正式版发布清单

本版 **v3.0.19 为正式版（非预览）**：正式线元数据由 `3.0.17 / 2035` 晋升为 `3.0.19 / 2044`（APK `versionCode=10220`、Root 模块码 `2044`），内容承接 `v3.0.17` 之后的全部预览（`v3.0.18-preview.1`–`.4`、`v3.0.19-preview.1`–`.4`）、两项 AnyTLS 导入修复（PR #115 / #116）与构建输入 GeoSite 固定版本前移（PR #121）。用户 2026-11-28 明确指令发正式版，本次按 `release.yml` **两阶段**流程执行：阶段一候选构建（`publish_release=false`）→ 核对 `SHA256SUMS` → 阶段二正式上架（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）。**Root 真机矩阵仍未执行**，不以自动化结果代替真机签核。

## 当前基线与不可变约束

- Android 12+ / minSdk 31 / arm64-v8a / targetSdk 35 / JDK 17 / Build Tools 35.0.1。
- Gradle 8.13 / AGP 8.11.1 / Kotlin 2.2.21 / KSP 2.2.21-2.0.4 / compileSdk 36 / Room 2.7.2。
- 内核：正式版 `v3.0.19` 为 `reF1nd/sing-box v1.15.0-alpha.13-reF1nd`；主线 `main` 自 PR #139（合并提交 `2b3c3715`）为官方 `v1.15.0-alpha.16` 加仓库内可复核兼容补丁（PR #142 / #143 收口移植遗留），已随预览 `v3.0.21-preview.1`（tag `51270065`）首次发布。targetSdk 阶段只评估，升级须另获确认。
- 模块拥有代理生命周期；管理器为瘦 APK，不引入多内核、不恢复 VPN、不重做 UI。
- 不删除或改名设置键、不改默认值；TLS 默认证书验证；日志不得含备份内容、节点凭据、订阅原文。
- 本版元数据：正式线 `3.0.19 / 2044`（APK `10220`、模块 `2044`）；当前源码预览线 `3.0.21-preview.5 / 2050`（已发布预览，派生 APK `10255`、模块 `2050`）；正式线 `SINGBOX_VERSION` 口径不变（主线内核另见上条）。
- 预览 `v3.0.19-preview.4`（`10219 / 2043`，tag `cfb1e25c`，现行资产源提交 `303aa996`）的 Release 与 tag 已按单预览策略清理（原链接现为 404），只保留在 CHANGELOG 与版本对照的历史记录中；已装该版的设备可由 `10219 → 10220` 覆盖升级到正式版。

## 版本规则（`nb4a.properties`）

| 字段 | 本版值 | 说明 |
|---|---|---|
| `VERSION_NAME` | `3.0.19` | tag 必须严格等于 `v$VERSION_NAME` → `v3.0.19` |
| `VERSION_CODE` | `2044` | APK `versionCode = 2044 × 5 = 10220`；Root 模块码 `2044` |
| `PRE_VERSION_NAME` | `3.0.21-preview.5` | 当前源码预览线，避免与正式版撞号；派生预览 APK `versionCode=10255` |
| `PRE_VERSION_CODE` | `2050` | 必须 `> VERSION_CODE`（`preview.yml` 硬断言）；模块码 `2050` |
| `SINGBOX_VERSION` | `v1.15.0-alpha.13-reF1nd`（正式版 `v3.0.19`） | 与 v3.0.14 一致。主线自 PR #139 起为 `v1.15.0-alpha.16`，已随 `v3.0.21-preview.1` 发布 |

`×5` 换算与渠道判定由 `tools/version_code.py` 统一实现，两条渠道不得各自用 shell 算术推断。升级方向硬门禁：APK `10220 > 10219`（`v3.0.19-preview.4`）、`> 10175`（`v3.0.17`）、`> 10130`（`v3.0.14`）、`> 10065`（`v3.0.11`）；模块 `2044 > 2043 / 2035 / 2026 / 2013`。

## 发布前门禁清单（G1–G13，沿用正式门禁基线）

| ID | 门禁 | 失败处理 |
|---|---|---|
| G1 | 4 个 `release.yml` 作业固定 `ubuntu-24.04`；Go `1.26.10`、JDK 17、NDK `25.0.8775105`；其余工作流同步固定 | 停止 |
| G2 | `libcore` 与 `rootmodule` 的 Go 测试（含 `-race`） | 停止 |
| G3 | `app:testOssDebugUnitTest`、`app:compileOssDebugAndroidTestKotlin`、`:core-domain:test`、Python 全量单测 | 停止 |
| G4 | tag == `v$VERSION_NAME`；tag 不存在；dispatch 的 `approved_sha` == `github.sha` | 停止 |
| G5 | `version_code.py --enforce`：APK `> 10065`、模块 `> 2013` | 停止 |
| G6 | `aapt`：包名 / `versionName=3.0.19` / `versionCode=10220` / `minSdk=31` / `targetSdk=35`；`verify_apk_abi.py --thin`；`lib/` 条目为 0 | 停止 |
| G7 | `apksigner`：v1 / v2 / v3 签名块全验（`Verified using vN scheme: true`）+ 证书 `80ecee…21f6`；**下载 v3.0.11 实际 APK 做跨版本包名 / 签名 / 版本码比对** | 停止 |
| G8 | 正式模块 `--channel formal`；`module.prop` 为 `3.0.19` / `2044`；ZIP 完整性 | 停止 |
| G9 | 普通模块 ZIP 与带管理器 ZIP 均通过 `python3 -m zipfile -t` | 停止 |
| G10 | 资产白名单恰为 `{APK, 普通模块 ZIP, 带管理器 ZIP, SHA256SUMS}` | 停止 |
| G11 | 上传前 `sha256sum --check`；发布后回读资产并比对大小 / SHA256 | 停止 |
| G12 | `verify_upgrade` 静态契约（同包名、同签名、版本码严格递增）；`publish needs: [build, verify_upgrade]` | 停止 |
| G13 | 发布后 Release 的 `prerelease=false`、资产数量 / 名称 / 大小 / digest 与本地一致；**正式版不得触发 prune** | 停止 |

CI 层**不执行**覆盖安装；`verify_upgrade` 只保留纯静态契约硬门禁，工作流输出明确标注「CI 层不执行覆盖安装，真机 D1–D10 未验证」。真机验证矩阵仍全部保持“未验证”，不得以 CI 模拟器结果或静态推断替代。

## 流程顺序（两阶段，不可跳步）

```
S1 从最新 main 建 chore/release-v3.0.19：升版 nb4a.properties、同步七份发布文档与检查器
S2 Verify Android Build 全绿 → --merge 合入 main，记录合并提交 SHA（APPROVED_SHA）
S3 阶段一（候选构建）：在 main 上触发 release.yml，tag=v3.0.19、publish_release=false、approved_sha=<合并提交 SHA>
   产出 release-candidate-assets 并取得 SHA256SUMS 文件自身哈希（expected_checksums_sha256）
S4 阶段二（正式上架）：二次触发 release.yml，tag=v3.0.19、publish_release=true，
   填入阶段一的 candidate_run_id 与 expected_checksums_sha256
S5 发布后回读 Release API：prerelease=false、四件套名称/大小/SHA256 吻合、
   tag / targetCommitish / APPROVED_SHA / APK 内 version-control-info 四处同源、
   v3.0.17、v3.0.14、v3.0.11 均完好保留；v3.0.19-preview.4 已按单预览策略清理
S6 收尾 PR：把候选/正式 run ID、实测字节与 SHA-256 回填到本清单与版本对照
```

> Release 正文由 CI 从 `RELEASE_NOTES.md` 复制生成；发布后若需勘误，只编辑 Release 正文（`PATCH /repos/{owner}/{repo}/releases/{id}`），不覆盖 tag、不重发同名 Release。

## 本次发布（v3.0.19）证据

- 前置：GeoSite 固定版本前移 PR #121（`buildScript/lib/geo-assets.lock.json`，`20261108011013` → `20261127135030`）的 `Verify Android Build` run `46136782961` 首跑红在已知三项模拟器 UiAutomation 抖动，`gh run rerun --failed` 后全绿；2026-11-28T11:46:40Z 合入 main，合并提交 `27925ae71bf125908358a9dad2e90d4fad6a3092`。
- 升版 PR #122：`Verify Android Build` run `46141511624` 首跑同样红在 `GroupDraftAbandonPersistenceTest` / `OutboundReferenceAlarmTest` / `SubscriptionGroupOwnershipTest`（`activeRootIsTarget=false`），重跑后 debug 与 release 两轮插桩全绿；2026-11-28T12:39:48Z 以 `--merge` 合入，合并提交 `40a493b04110c3b604add0d989484c5328107d1c`（即 `APPROVED_SHA`），分支已删除。本地另跑 tools 136 项、diagnostics 15 项、rootmodule 30 项、`test_geo_assets` 4 项、`check_current_version_docs`、`version_code --enforce`（`10220 / 2044 / upgrade feasible True`）、`--check-kotlin`、`--check-app-tag`、`git diff --check`，全部通过。
- 阶段一（候选）：`Release Build` run `46145795043`（`tag=v3.0.19`、`publish_release=false`、`approved_sha=40a493b`、ref=main）四作业全 success，`Publish Release` skipped。候选 `SHA256SUMS` 自身 SHA-256 `0d9a403d9344c7ceec18e903a1e86e78a7570e22617a81a73afa9689326fe0c0`（315 B）；APK `6384919` B、普通模块 `18333487` B、合一包 `23994309` B，APK + 模块 `24718406` B（23.57 MiB）< `27262976` B。
- 阶段二（正式）：`Release Build` run `46147428482` 带 `candidate_run_id=46145795043` 与 `expected_checksums_sha256=0d9a403d…6fe0c0`，四作业全 success，2026-11-28T13:25:53Z 上架。
- 发布后回读：`prerelease=false`、`draft=false`、`isLatest=true`、资产 4 个且名称/大小/digest 与候选逐项一致；tag / `targetCommitish` / APK 内 `version-control-info` / `APPROVED_SHA` 四处同为 `40a493b`；APK 内 `lib/` 条目为 0，`assets/sing-box/geosite.version.txt` 为 `20261127135030`（GeoSite 前移生效）、`geoip.version.txt` 为 `20261012`；模块 `module.prop` 为 `3.0.19` / `2044` 且含 4 个 `webroot/` 文件；`v3.0.17`、`v3.0.14`、`v3.0.11` 均保留，`v3.0.19-preview.4` 已按单预览策略清理（正式版不触发 prune）。真机矩阵仍未执行。

## 历史：v3.0.17 正式版发布证据

- PR #74（`fix/urltest-tier-failover-observations`）：`Verify Android Build` run `44465876305` 在 head `1553d0b2` 全绿，2026-11-19T06:07:25Z 以 `--merge` 合入，合并提交 `6a20a0ca7113decbe6155500dd9e70c79650bb5a`；远端分支已删除。
- 升版 PR #75：`Verify Android Build` run `44470604018`（head `b8a29c4`）全绿，2026-11-19T06:45:34Z 以 `--merge` 合入，合并提交 `d4e7c5d049d877660108ea11f7212a9f04824cd6`（即 `APPROVED_SHA`）。本地另跑 `tools` 125 项单测、`check_current_version_docs`、`version_code --enforce` / `--check-kotlin` / `--check-app-tag`、`check_core_gate`、`roo_check_repo_governance`、`git diff --check`，全部通过。
- 阶段一（候选，run `44474557410`，main @ `d4e7c5d0`）：`Native Build (LibCore)`、`Build OSS APK`、`Verify formal update contract`、`Prepare Release Candidate Assets (No Publish)` 全 success，`Publish Release` 按设计 skipped。候选 `SHA256SUMS` 文件自身 SHA-256 `c513a2c5ee823bec096e5b8413cefc6270c2c853c83d59c604d039065c66d1ca`。
- 阶段二（正式，run `44477065390`）：首次在 `Build OSS APK` 的「Run unit and Android tests」红于 plugins.gradle.org 解析 `org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21` / `kotlin-gradle-plugins-bom` 瞬时不可用，失败在发布断言之前，未创建任何 Release/tag；`gh run rerun --failed` 后四作业全绿，2026-11-19T07:24:49Z 发布。
- 发布后回读：`prerelease=false`、资产 4 个、名称/大小/digest 与 `SHA256SUMS` 一致；APK `6363231` B / `5e21c0bf…b76dba`、Root ZIP `18133473` B / `8e4d9d16…493ef4`、合一 ZIP `23776260` B / `2a7ea8b1…b50b29`、`SHA256SUMS` `315` B / `c513a2c5…066d1ca`；APK + 模块 `24496704` B（23.36 MiB）< `27262976` B。本地 `sha256sum -c` 三件 OK；APK manifest `versionCode=10175` / `versionName=3.0.17`，无 `lib/`；模块 `3.0.17 / 2035`；四处同源均为 `d4e7c5d0`；`v3.0.14`、`v3.0.11` 与 `v3.0.17-preview.4` 保留。

## 预览线现状（v3.0.21-preview.5，2026-12-05 发布）

`PRE_VERSION_NAME=3.0.21-preview.5`、`PRE_VERSION_CODE=2050`，派生 APK `10255` / 模块 `2050`；APK 严格高于已发布 `v3.0.21-preview.4` 的 `10249` 与正式版 `v3.0.19` 的 `10220`；预览序号合法范围本版起由 `1–4` 扩展为 `1–9`（`tools/version_code.py`、`buildSrc/Helpers.kt` 与 `UpdateRelease.kt` 三份复刻同步）；`VERSION_NAME` / `VERSION_CODE` / `SINGBOX_VERSION` 不动。按预览门禁（`preview.yml`）发布：升版提交即 `APPROVED_SHA` → 候选 run（`publish_release=false`）→ 发布 run（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）→ 文档回填 → `cleanup_preview=true` 先 dry-run 再清理 `v3.0.21-preview.3` 与 `v3.0.21-preview.4`。

- 内容：preview.4 之后合入 `main` 的六组复审修复——PR #160（订阅拉取入站安全加固：随机端口与高熵凭据、UID 白名单路由、两段哨兵预检、绝不回退直连）、#161（URLTest 看门狗按出站链归属 `ChainTracker`、换 IP 只清失效地址连接）、#162（preview.4 发布状态回填与 33 处死链清理）、#163（策略组切换 `persistMerged` 与目标身份、启动对账）、#164（流量统计本地时区分日、落盘有界与读取自愈）、#165（扫码门闩原子释放与 ZIP 导入报告先行展示）。
- 未验收边界：订阅哨兵预检真实路由、看门狗链归属、`persistMerged` 子进程合并、本地时区分日、扫码 picker 并发释放均未真机验收；Root 真机矩阵、真实 mTLS 联网仍未实测。
- 发布：升版提交 `aceb57c6600c739c3a990797691f0e1543b3f3b9` 即 `APPROVED_SHA`（升版途中两轮候选前置提交 `1d00de2d` / `7a8049f6` 的 Preview Build 分别红于序号范围测试与签名全验断言，均已修复，`aceb57c6` 为签名断言修复）；候选 run `47383205060`（`publish_release=false`）→ 发布 run `47388208207`（`publish_release=true`，`candidate_run_id=47383205060`），Sat 2026-12-05 1:33 AM CST (UTC+08:00) 上架；tag 与 `targetCommitish` 同为 `aceb57c6`。
- 资产回读（本地 `sha256sum -c` 三件 OK）：APK `6529134` B / `fbd9e89885dc16d04e135fd3efe32d66894694120932c9b5134842387043b4b6`、普通 Root ZIP `18767632` B / `ae9a807582507e110b927b144c6fcb6fb76b546c281969fab4243dc112521a6b`、合一 ZIP `24557531` B / `bba58a9abe9f42fb712b85d69e19f0513ae0bbbd31696cb7d89b1966547ed711`、`SHA256SUMS` `333` B / `7e436064968e18676f60dcff34e703e964b1cd09c4189722f7be6e8957f51b79`；APK + 普通模块 `25296766` B（24.13 MiB）< `27262976` B；APK `versionCode=10255` / `3.0.21-preview.5`。
- 清理：文档回填合入后，按 `cleanup_preview=true` 门控先 dry-run、再清理已被取代的 `v3.0.21-preview.3` 与 `v3.0.21-preview.4`；正式版 `v3.0.19` / `v3.0.17` / `v3.0.14` / `v3.0.11` 不受影响。

## 预览线历史（v3.0.21-preview.3，2026-12-03 发布，现由 `v3.0.21-preview.5` 取代）

`PRE_VERSION_NAME=3.0.21-preview.3`、`PRE_VERSION_CODE=2049`，派生 APK `10248` / 模块 `2049`；APK 严格高于已发布 `v3.0.21-preview.2` 的 `10247` 与正式版 `v3.0.19` 的 `10220`，模块码与 preview.1 / .2 同为 `2049`；`VERSION_NAME` / `VERSION_CODE` / `SINGBOX_VERSION` 不动。按预览门禁（`preview.yml`）发布：升版 PR 合并提交即 `APPROVED_SHA` → 候选 run（`publish_release=false`）→ 发布 run（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）→ 文档回填 → `cleanup_preview=true` 先 dry-run 再清理 `v3.0.21-preview.1` 与 `v3.0.21-preview.2`。

- 内容：preview.2 之后合入 `main` 的 PR #149（`d914bb21`，扫码相册选择器启动失败时释放单飞门闩 + `ScanImportGate` 17 条回归测试）、#150（`b0f47473`，ZIP 导入失败编号保持原始条目位置）；PR #147 正文更正（L2 / M2 范围说明，无代码改动）。
- PR 验证：#149 的 `Verify Android Build` run `47049441455` 前两次红在三项已知模拟器 UiAutomation 抖动（`GroupDraftAbandonPersistenceTest` / `OutboundReferenceAlarmTest` / `SubscriptionGroupOwnershipTest`，`activeRootIsTarget=false`；同签名此前见于文档分支 run `46404246342` 与 `fix/hide-bottom-nav-labels` run `46687283841`），重跑后全绿；#150 run `47051865720` 重跑后全绿；两 PR 依次以 merge commit 合入，合并前重查 mergeable 均为 clean。
- 未验收边界：相册选择器无法启动的设备场景、含订阅条目的 ZIP 导入报告未真机验收；Root 真机矩阵、真实 mTLS 联网仍未实测。
- 发布：升版 PR #151（`Verify Android Build` run `47061203212` 首跑全绿）合并提交 `7419d76c81d0cfecf99ff98b39b09f9b707f7db9` 即 `APPROVED_SHA`；候选 run `47066129358`（`publish_release=false`，Native Build / Build OSS APK / 冷启动测量全 success，`runtime_regression: not_verified`）→ 发布 run `47070117239`（`publish_release=true`，`candidate_run_id=47066129358`，`expected_checksums_sha256=04f38f38cb1e61d03cd7d74ed420ebd83750f40905739b92d724557823eed6a0`），Thu 2026-12-03 4:50 PM CST (UTC+08:00) 上架；tag 对象、`targetCommitish` 与 APK 内 `version-control-info` 同为 `7419d76c`。
- 资产回读（本地 `sha256sum -c` 三件 OK，Release asset digest 与候选逐项一致）：APK `6416171` B / `947039f149886b8f9e1330ee5962451650f0d36af32410a86eaadc7bd8183e6d`、普通 Root ZIP `18613501` B / `10f9b4bee369efc78529c3461edffe9913d593044f3edce82a4bf2dde68e5d28`、合一 ZIP `24293756` B / `3f2bb63839ed878f646f42fa6b324c027e1c834b8d8d39604913779a67122248`、`SHA256SUMS` `333` B / `04f38f38cb1e61d03cd7d74ed420ebd83750f40905739b92d724557823eed6a0`；APK + 普通模块 `25029672` B（23.87 MiB）< `27262976` B；APK `versionCode=10248` / `3.0.21-preview.3`、`lib/` 条目 0、证书与 `v3.0.19` 同源；模块 `module.prop` 为 `3.0.21-preview.3` / `2049` 且含 4 个 `webroot/` 文件。

## 预览线历史（v3.0.21-preview.2，2026-12-03 发布，现由 `v3.0.21-preview.3` 取代）

`PRE_VERSION_NAME=3.0.21-preview.2`、`PRE_VERSION_CODE=2049`，派生 APK `10247` / 模块 `2049`，严格高于已发布 `v3.0.21-preview.1` 的 `10246 / 2049` 与正式版 `v3.0.19` 的 `10220 / 2044`；`VERSION_NAME` / `VERSION_CODE` / `SINGBOX_VERSION` 不动。按预览门禁（`preview.yml`）发布：升版提交即 `APPROVED_SHA` → 候选 run（`publish_release=false`）→ 发布 run（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）→ 文档回填 → `cleanup_preview=true` 先 dry-run 再清理 `v3.0.21-preview.1`。

- 内容：preview.1 之后合入 `main` 的 PR #146（`bfeacda1`，N2 / N1 / N3 / M1）、#147（`0dcefb36`，L3 / L7 / L2 / M2）、#148（`5cbbc281`，L1 / L4 / L6 / L5），共十二项修复工作项。
- PR 验证：#146、#147 的 Verify 在 PR head 上全绿；#148 的 PR head `2469eb37` 由手动触发的 Verify run `46934724389` 全绿（该次推送 GitHub 未自动触发 PR 检查）；三 PR 依次以 merge commit 合入，合并前重查 mergeable 均为 clean。
- 未验收边界：多图批次（含订阅图）、导入后旋转、异常数据库下打开设置页、无订阅分组构造、删组历史清理均未真机验收；Root 真机矩阵、真实 mTLS 联网仍未实测。
- 发布：升版提交 `5384ca86` 的首次候选 `Preview Build` run `46947330834` 红在 `Build OSS APK` 的文档一致性单测（`CHANGELOG.md 缺少 v3.0.19（正式版）条目`：正式版条目被挤出 60 行检查窗口），修复提交 `201b39a8208140a65e977b42806f52bb0ca948ab` （检查窗口 60 → 90 行）即 `APPROVED_SHA`；候选 run `47025777702`（`publish_release=false`）→ 发布 run `47032295539`（`publish_release=true`，`candidate_run_id=47025777702`），Thu 2026-12-03 12:03 PM CST (UTC+08:00) 上架；tag 与 `targetCommitish` 同为 `201b39a8`。
- 资产回读（`preview-docs-backfill` 工件判定 `verified`，Release asset digest 与候选逐项一致）：APK `6415999` B / `557239d3b2be6eb4333d5069119ac5f4a2f93d2fd231ffb8cdee9e86ffcc9dc1`、普通 Root ZIP `18613525` B / `386daa8cdcc8434d12efd05f38df8a05ef8d52a74e7f9ce4eaab8e3d18d1a7a9`、合一 ZIP `24293091` B / `06746cd8f48fd638f114976b776356be1c76597df83f344d8cbfe33cb51565c2`、`SHA256SUMS` `333` B / `1e25ed98229c0d99ce0f1633d209b51cd93d1c2fcef107508e582b9224bfe2ee`；APK + 普通模块 `25029524` B（23.87 MiB）< `27262976` B；APK `versionCode=10247`；模块 `module.prop` 为 `3.0.21-preview.2` / `2049`。文档回填随 preview.3 升版 PR 合入（原工件未单独开 PR）。
- 清理：preview.3 发布并回填后，与 `v3.0.21-preview.1` 一并按 `cleanup_preview=true` 门控清理；正式版不受影响。

## 预览线历史（v3.0.21-preview.1，2026-12-02 发布，现由 `v3.0.21-preview.2` 取代）

`3.0.20` 预览线的序号 1–4 已用完（`APK = 元数据码 × 5 + N`，N 只能 1–4），下一预览进入 `3.0.21` 预览线：`PRE_VERSION_NAME=3.0.21-preview.1`、`PRE_VERSION_CODE=2049`，派生 APK `10246` / 模块 `2049`，严格高于已发布 `v3.0.20-preview.4` 的 `10244 / 2048` 与正式版 `v3.0.19` 的 `10220 / 2044`；`VERSION_NAME` / `VERSION_CODE` / `SINGBOX_VERSION` 不动。按预览门禁（`preview.yml`）发布：升版 PR 合并提交即 `APPROVED_SHA` → 候选 run（`publish_release=false`）→ 发布 run（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）→ 文档回填 → `cleanup_preview=true` 先 dry-run 再清理 `v3.0.20-preview.4`。

- 内容：`.4` 之后合入 `main` 的 PR #123（`b605ace1`）、#138（`2a60d45a`）、#139（`2b3c3715`，内核 alpha.16）、#140（`ad8d8658`）、#141（`10f2739b`）、#142（`098ce073`）、#143（`a500d9dc`）。本版是首个携带 `v1.15.0-alpha.16` 内核的发布。
- PR 验证：#142 run `46825847798`、#143 run `46833019662` 等均在 PR head 上全绿；#142、#141、#140 依次以 merge commit 合入，文件集互不相交、每次合并后重查 mergeable 均为 clean。
- 未验收边界：Root 真机矩阵、真实 mTLS / 证书固定端到端联网、`domain_match_strategy` 真实路由、WireGuard peers 真实连通、底部导航 TalkBack、HTTP/3 测速联网均未真机实测。
- 发布：升版 PR #144（`Verify Android Build` run `46838439152` 首跑全绿）合并提交 `512700652c6a6c5dd786dcc89ffdbd089b4d1c25` 即 `APPROVED_SHA`；候选 run `46844186500`（`publish_release=false`，Native Build / Build OSS APK / 冷启动测量全 success，`runtime_regression: not_verified`）→ 发布 run `46848489176`（`publish_release=true`，`candidate_run_id=46844186500`，`expected_checksums_sha256=4e2804afdb166fcb5063f03703a3a4ac39101fc145b01b22a8adc0babf4f9dc5`），Wed 2026-12-02 5:11 PM CST (UTC+08:00) 上架；tag 对象、`targetCommitish` 与 APK 内 `version-control-info` 同为 `51270065`。
- 资产回读（本地 `sha256sum -c` 三件 OK，Release asset digest 与候选逐项一致）：APK `6407695` B / `1c3edf4b08eb168a0a28872b707f5e21979e5c367a99810c4ebe05658e84c8d3`、普通 Root ZIP `18613494` B / `de7ac808ee27f4e2f1cfd2f22ce93c27a09eae44a9c6b3aabd799cc738947921`、合一 ZIP `24287961` B / `76f97615d264d0cde360d644ffa24f55e740bff58a2c4dc38745aa26386968f1`、`SHA256SUMS` `333` B / `4e2804afdb166fcb5063f03703a3a4ac39101fc145b01b22a8adc0babf4f9dc5`；APK + 普通模块 `25021189` B（23.86 MiB）< `27262976` B；APK `versionCode=10246` / `3.0.21-preview.1`、`lib/` 条目 0、证书与 `v3.0.19` 同源；模块 `module.prop` 为 `3.0.21-preview.1` / `2049` 且含 4 个 `webroot/` 文件。
- 清理：文档回填合入后，按 `cleanup_preview=true` 门控先 dry-run、再清理已被取代的 `v3.0.20-preview.4`；正式版 `v3.0.19` / `v3.0.17` / `v3.0.14` / `v3.0.11` 不受影响。

## 预览线历史（v3.0.20-preview.4，2026-12-01 发布，现由 `v3.0.21-preview.1` 取代）

正式版为 `v3.0.19`；预览线 `3.0.20-preview.4` 已按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）于 Tue 2026-12-01 2:05 PM CST (UTC+08:00) 发布：升版 PR #135 合并提交 `650185d72c40564a8fe2eb06844321d79759b418` 即 `APPROVED_SHA`，阶段一候选 run `46584561616` → 阶段二发布 run `46587691395`；tag 对象与 `targetCommitish` 同为 `650185d7`，APK 内 `version-control-info` 亦为同一提交。

- 内容：收录 `.3` 发布之后合入 `main` 的 PR #126（合并提交 `c958c58e7eda3441889de649dc5839bc0e7a0c95`）——节点卡片的测速结果把延迟 / 出口 IP / 速度分成三项（参考 Throne 1.4.5）；出口 IP 只在已连接的当前节点显示，取自现有落地 IP 缓存（`LandingIpManager`，60 秒，按节点 id），不新增请求，其余节点与未连接时留空；补 `ProfileExitIpItemTest` 5 条展示层单测与主规范 `android-application` 条目。另收 PR #124（合并提交 `87544626b4e3c0586919de2a823120d45be0c25e`）的 2026-11 借鉴项 F1–F5 总对照，纯文档；PR #123（F4）在本版发布时仍未合入，之后已于 2026-12-01 合入 `main`（合并提交 `b605ace1`），顺延下一预览。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.4`、`PRE_VERSION_CODE=2048`，派生 APK `10244` / 模块 `2048`，严格高于 preview.3 的 `10238 / 2047` 与正式版 `v3.0.19` 的 `10220 / 2044`。
- PR 验证：PR #126 在 head `ca5a47093129214d6b9f227b8eaca02f6f022d38` 的 `Verify Android Build` run `46152289768` 全绿，PR #124 在 head `82e23ac2ba48c189f36ee21574953ec3d7bbb452` 的 run `46152339818` 全绿；两个合并提交（`8754462` / `c958c58`）本身没有单独的 Android 构建 run。
- 未验收边界：节点卡片在真机上的排版、双栈 IP / 长国家码与窄屏折行尚未在真机或模拟器验收；Root 真机矩阵亦未执行。
- 资产回读（本地 `sha256sum -c` 三件 OK，Release asset digest 与候选逐项一致）：APK `6396915` B / `4e8eae62f043306eada155d86995daf48ae0e1bef3bc09bb57b085847ea52b2c`、普通 Root ZIP `18333498` B / `afb09edf3c7296c940cfed1c9d6ebc4c3c9d44491b87c9b1203fdd52aab1080d`、合一 ZIP `24000924` B / `1424f6ed772d6d62ef4d970a8046b288ef190bf56b8fd4cabdcdfd1c1dd1055c`、`SHA256SUMS` `333` B / `d9798526f4c11bd181306704ceac80c7ddcaae083add1d66a8be490743d8474a`；APK + 普通模块 `24730413` B（23.58 MiB）< `27262976` B；APK `versionCode=10244` / `3.0.20-preview.4`、`lib/` 条目 0、证书与 `v3.0.19` 同源；模块 `module.prop` 为 `3.0.20-preview.4` / `2048` 且含 4 个 `webroot/` 文件。
- 清理：文档回填合入后，按 `cleanup_preview=true` 门控先 dry-run、再清理已被 `.4` 取代的 `v3.0.20-preview.3`；正式版 `v3.0.19` / `v3.0.17` / `v3.0.14` / `v3.0.11` 不受影响。

## 预览线历史（v3.0.20-preview.3，2026-11-30 发布，现由 `.4` 取代）

正式版为 `v3.0.19`；预览线 `3.0.20-preview.3` 于 2026-11-30 按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）发布（`Preview Build` run `46402339017`，tag `8645a3c1`），现由 `v3.0.20-preview.4` 取代，其 Release 待 `.4` 回填后按 `cleanup_preview=true` 清理。

- 内容：收录 `.2` 发布之后合入 `main` 的 PR #132（合并提交 `8ee8e586e2ef4965c86c26ba3583c213f673a3ed`）——底部导航自行处理系统底部 inset、主内容根不再重复叠加，改用纵向布局区分页面内容与底栏，并补充 Insets / 布局接线合同测试。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.3`、`PRE_VERSION_CODE=2047`，派生 APK `10238` / 模块 `2047`，高于 preview.2 的 `10232 / 2046`；正式线 `3.0.19 / 2044` 不变。
- PR 验证：`Verify Android Build` run `46374170033` 成功，但它测试的是 PR head `f2432fcfc0bff4e41916b8d6344c77a56d84561f`，不是合并提交；PR 记录本地 797 项 Android 单测、Debug APK 构建与 233 项 tools 测试通过。合并提交没有单独的 Android build run。
- 未验收边界：Android 14/15 手势导航、经典三键导航、横屏 display cutout 与 IME 尚未在真机或模拟器验收；Root 真机矩阵亦未执行。
- 清理：待 `.4` 发布并文档回填后，以 `cleanup_preview=true` 先 dry-run、再删除本版 Release/tag；其取代的 `v3.0.20-preview.2` 已由清理门控删除（现为 404）。

## 预览线历史（v3.0.20-preview.2，2026-11-30 发布，Release 已按单预览策略清理）

正式版为 `v3.0.19`；预览线 `3.0.20-preview.2` 已发布，按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）发布。**清理流程已改**：发布 job 中的清理步骤只报告「延后」；待文档回填 PR 合入 `main` 后，再以 `cleanup_preview=true`（先 dry-run）手动触发清理 `v3.0.20-preview.1`。

- 内容：PR #128（合并提交 `1c63610bb8ffa0a948e988b932c591b0491ccf72`）——订阅组「上次更新」、订阅取消上抛与安全错误分类、Geo 资产整组切换、WebUI 证据门禁、发布后回填工具与门控清理、core 模块测试映射修正。PR #123 / #124 / #126 未合入。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.2`、`PRE_VERSION_CODE=2046`，派生 APK `10232` / 模块 `2046`，严格高于 preview.1 的 `10226 / 2045`。正式线 `3.0.19 / 2044` 不变。
- PR 门禁：PR #128 的 `Verify Android Build` run `46283281925` 首跑红在 2 例新增插桩的 R8 跨 APK 链接（`NoSuchMethodError`），修复提交 `535261d6` 后 run `46286649633` 全绿（release 插桩 85 例、真实模块 ZIP `--webui-only` 通过）；`Verify Core` run `46286649561` 通过。
- 未验证边界：Root 真机矩阵与 OpenSpec §3.2 真机任务未执行（`runtime_regression: not_verified`）。
- 发布：升版 PR #129（`Verify Android Build` run `46292544682` 全绿）合并提交 `4c0d93a60145bbd15a0eb9b7ce6f55abed12ffeb` 即 `APPROVED_SHA`；`Preview Build` run `46295535394` 五作业 success（旧预览门控清理按设计 skipped），Mon 2026-11-30 2:53 AM CST (UTC+08:00) 上架。tag 与 `targetCommitish` 同为 `4c0d93a6`；`preview-docs-backfill` 工件判定 `verified`，本地重跑 `sync_published_preview_docs.py` 生成的补丁与工件逐字节一致。
- 资产回读（本地 `sha256sum -c` 三件 OK）：APK `6396271` B / `0536cf4c…ad545cb9`、普通 Root ZIP `18333510` B / `4e768c6b…a775af63af`、合一 ZIP `24000503` B / `dd621c0c…73c993a1`、`SHA256SUMS` `333` B / `2ca613d1…b153d9a05`；APK + 普通模块 `24729781` B（23.58 MiB）< `27262976` B；模块 `module.prop` 为 `3.0.20-preview.2` / `2046`。
- 清理：本回填合入 `main` 后以 `cleanup_preview=true` 先 dry-run、再实删 `v3.0.20-preview.1` 的 Release/tag；正式版不受影响。

## 预览线历史：v3.0.20-preview.1（2026-11-28 发布，已由 v3.0.20-preview.2 取代）

正式版为 `v3.0.19`；预览线 `3.0.20-preview.1` 已按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）于 2026-11-28 发布，随后由 `v3.0.20-preview.2` 取代；其 Release/tag 待文档回填合入后以 `cleanup_preview=true` 手动清理，正式版 `v3.0.19`、`v3.0.17`、`v3.0.14`、`v3.0.11` 不受影响。

- 内容：preview.4（tag `cfb1e25c`）之后合入 `main` 的全部改动——PR #115 / #116（已同标签重发进 preview.4 现行资产）、PR #121 GeoSite 前移（合并提交 `27925ae7`），以及文档 PR #117 / #118 / #119 / #122 / #125。`v3.0.19`（tag `40a493b0`）之后没有代码或构建输入变更，候选二进制与正式版同源。PR #123（F4）、#124（借鉴总对照）、#126（F2）未合入，顺延 preview.2。
- 元数据：`PRE_VERSION_NAME=3.0.20-preview.1`、`PRE_VERSION_CODE=2045`，由 `tools/version_code.py` 派生 APK `10226` / 模块 `2045`，严格高于 `v3.0.19` 的 `10220 / 2044` 与 preview.4 的 `10219 / 2043`。正式线 `3.0.19 / 2044` 不变。
- PR 门禁：PR #121 的 `Verify Android Build` run `46136782961` 与 PR #122 的 run `46141511624` 首跑均红在三项已知模拟器 UiAutomation 抖动（`activeRootIsTarget=false`），重跑后全绿；PR #125 的 run `46149801063` 首跑全绿。
- 未验证边界：Root 真机矩阵与 OpenSpec §3.2 真机任务未执行（`runtime_regression: not_verified`）；真实 mTLS AnyTLS 服务端、OEM Google 联网兼容与 Android 14/15 手势实机未验证。

## 预览线现状（v3.0.19-preview.4，2026-11-27）

正式版 `v3.0.17` 仍是唯一正式版本；预览线 `v3.0.19-preview.4` 已按 `preview.yml` 发布，不走 `release.yml` 两阶段流程，也不执行深度真机矩阵。该版收录 preview.3 之后合入 main 的十二条改动（Root 静态 WebUI 与 KernelSU / APatch 桥接、AnyTLS 本地 mTLS 与诊断包脱敏、VLESS 标签与手动 XHTTP 入口、XHTTP 期限与 `stream-up` 排空、Xray 互通硬门禁、edge-to-edge 与预测性返回、`urltest` 门代次隔离、OEM Google 联网兼容），由升版 PR #113 发布。

- 发布溯源：`Preview Build` [run `45890957065`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/45890957065)（dispatch `publish_release=true`、`approved_sha=cfb1e25c`）于 2026-11-26T20:54:52Z 首发；首发时 tag 对象、Release `targetCommitish`、APK 内 `version-control-info.textproto` 与 `APPROVED_SHA` 四者同为 `cfb1e25c4b02f261dee17baa77a4fa4a1fa60565`（升版 PR #113 合并提交），四个作业全绿。之后两次同标签修复重发只替换资产、不移动 tag：PR #115（合并提交 `d4ae3418`）由 `Preview Build` run `45957528901` 出候选，`Replace Existing Preview Assets` prepare run `45959760577` / execute run `45959837985` 于 2026-11-27T07:38:44Z 替换；PR #116（合并提交 `303aa996`）由 run `45978054821` 出候选，prepare run `45980842300` / execute run `45980952801` 再次替换，Release API 的 `published_at` 随之更新为 2026-11-27T10:18:51Z。现行 APK 内 `version-control-info` 为 `303aa996567969ce0801ce5c7c30740f5404ae31`，tag 与 `targetCommitish` 仍为 `cfb1e25c`。升版 PR #113 的 `Verify Android Build` run `45886337239` 全绿（Build LibCore 12m36s、Build Android Debug APK 23m10s，后者首次跑在含 PR #111 + #112 的组合树上）；官方 sing-box 内核与 `SINGBOX_VERSION` 未改。
- 元数据：`PRE_VERSION_NAME=3.0.19-preview.4`、`PRE_VERSION_CODE=2043`，APK `versionCode=10219` / Root 模块码 `2043`。正式线 `3.0.17 / 2035` 不变。
- 资产回读（第二次重发后 GitHub Release API，本地 `sha256sum -c` 三件 OK）：

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.19-preview.4-arm64-v8a-release.apk` | 6382851 | `002407d904023fb6463c5b7e0561d534fdb8c675cf4f60917f944ff3c97b9f72` |
| `wanbox-root-module-arm64-v8a.zip` | 18333508 | `e88d46a3a193567283d59360924d9b5c150331770b994843927ed27c8053bc88` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 23991715 | `63d4da6012e2fb371512a852af1fa05f73c00a4061473be65084b85e9b8a66b6` |
| `SHA256SUMS` | 333 | `e203b0214089b509d1f17ec364d1e8c0e9e000a345ed2bc0911c4e8e3078df79` |

APK + 普通 Root 模块 `24716359` B（23.57 MiB），低于 26 MiB 上限 `27262976` B；合一 ZIP 为 22.88 MiB；APK 内 `lib/` 条目为 0、证书 SHA-256 `80ECEE1C42D861D59CDC460447335FC4BFDF80103D6225A17C1BDF83A33521F6` 与 `v3.0.17` 同源，模块 `module.prop` 为 `3.0.19-preview.4` / `2043` 且含 4 个 `webroot/` 文件，两个 ZIP 均通过 `python3 -m zipfile -t`。
- 清理：preview.4 发布后，上一预览 `v3.0.19-preview.3` 的 GitHub Release API 与 tag-ref API 均返回 404，已 prune；`v3.0.19-preview.2`、`v3.0.19-preview.1` 更早已清理。正式版 `v3.0.17`、`v3.0.14`、`v3.0.11` 保留。
- 互通与真机边界：12 项 Xray 互通矩阵在每次 PR 与预览/正式发布前真跑（12/12 PASS），但它是本机 loopback + 模拟器 CI，不代表真机与真实网络验证；Root 真机矩阵（Magisk / KernelSU / APatch）、KernelSU/APatch 里的真实 WebUI、真实 mTLS 服务端、OEM Google 联网兼容与 Android 14/15 手势实机表现均未实测。

## 历史归档：v3.0.19-preview.3 / preview.2 / preview.1（Release/tag 已清理）

上一版 `v3.0.19-preview.3` 于 2026-11-25T08:32:21Z 发布（`Preview Build` run `45573982693`，资产提交与 tag 同为 `7d193fe4`，APK `10213` / 模块 `2042`），包含 PR #96 的 XHTTP `stream-one` 客户端修复与 PR #98 的互通门禁；其 Release 与 tag-ref 已在 preview.4 发布后删除（现返回 404），历史资产快照保留在 [版本对照](current-version.zh-CN.md) 与 [CHANGELOG.md](../CHANGELOG.md)。

上一版 `v3.0.19-preview.2` 曾于 2026-11-24T15:55:00Z 发布（`Preview Build` run `45426378108`，资产提交 `9f4299e5`），包含 PR #94 的 VLESS XHTTP 服务端加固；其 Release 与 tag-ref 已在 preview.3 发布后删除（现返回 404），历史资产快照保留在 [版本对照](current-version.zh-CN.md) 与 [CHANGELOG.md](../CHANGELOG.md)。更早的 `v3.0.19-preview.1` 于 2026-11-24T07:17:56Z 发布（run `45338292530`），已随 preview.2 发布清理。

## 预览线现状（v3.0.18-preview.4，2026-11-23）

正式版 `v3.0.17` 仍是唯一正式版本；预览线 `3.0.18-preview.4` 已按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）发布。

- 内容：PR #84（合并提交 `00cfeed`）、PR #86（合并提交 `2add762`）、PR #87（合并提交 `f0f80b9`）三批复审修复——UDP 回包按来源校验与截止判定重写、门代次轮内变化仍删已 `rejected` 成员的 UDP 证据、导出/测速排除探测端点可测化、自启结果 `StateFlow` 可重放 + `AutoStartUiGate` 纯函数门 + `consume(id)` 呈现一次、锁粒度收窄与落库异常兑底、`UDPProbeUnobserved` 哨兵值与三条迟到回包用例。
- 元数据：`PRE_VERSION_NAME=3.0.18-preview.4`、`PRE_VERSION_CODE=2039`，派生 APK `10199` / 模块 `2039`，严格高于 preview.3 的 `10193 / 2038`。正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。
- PR 门禁：PR #84 run `44898283085`（head `c6c6f038`）、PR #86 run `45152559766`（head `d6426d10`）、PR #87 run `45165265102`（head `0c1cbba`）、升版 PR #88 run `45170090295`（head `a14713f`）全绿；PR #87 首跑 `45162179175` 红在测试方法返回非 Unit，已用 `runBlocking<Unit>` 修掉。
- 溯源：轻量 tag / `targetCommitish` / APK `version-control-info.textproto` / `APPROVED_SHA` 四者同为 `a8cec2fa6676ec0c9a5fb3b7186a9c84e3e44893`（升版 PR #88 合并提交）；`Preview Build` run `45175762344` 四作业全绿，2026-11-23T12:55:32Z 上架。
- 资产：APK `6381547` B / `2856c050…1424d5`，Root ZIP `18151369` B / `d5a549c3…f4705b`，合一 ZIP `23807498` B / `5bc8c2fb…b39239`，`SHA256SUMS` `333` B / `cd10c434…4f0115`；APK + 模块 `24532916` B（23.40 MiB）低于 26 MiB 门禁。发布后本地重下四件套复核：`sha256sum -c` 三件 OK，三个 ZIP/APK `testzip` 完整，APK `10199` / `3.0.18-preview.4`、无 `lib/`，模块 `2039`，合一包内 `manager.apk` 与外部 APK 逐字节相同。
- 清理：发布 run 在 12:55:40Z 删除了 `v3.0.18-preview.3` 的 Release/tag；正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 未动。
- 未验证边界：Root 真机矩阵同前未执行（`runtime_regression: not_verified`）；UDP 探测为本机可控回显端点，非真实代理服务端往返；真机 `boot.json` 权限与开机行为未验。

## 预览线现状（v3.0.18-preview.3，2026-11-21，Release/tag 已在 preview.4 发布后清理）

正式版 `v3.0.17` 仍是唯一正式版本；预览线 `3.0.18-preview.3` 已按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）发布。

- 内容：PR #83 收口 preview.2 复审四项——自管 UDP 回显端点（『设置 → 连接与核心 → UDP 回显端点』，默认留空即零流量，各层子组独立验证）、UDP-only 上层成员凭回显证据进候选、首次应用配置前回读自启设置、自启连点按最后一次选择落地。
- 元数据：`PRE_VERSION_NAME=3.0.18-preview.3`、`PRE_VERSION_CODE=2038`，派生 APK `10193` / 模块 `2038`，严格高于 preview.2 的 `10187 / 2037`。正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。
- 溯源：轻量 tag / `targetCommitish` / APK `version-control-info.textproto` / `APPROVED_SHA` 四者同为 `8881dd1c59481b3d23ab3766fb21e3b651fa1d65`（PR #83 合并提交）；PR 门禁 `Verify Android Build` run `44879210932`（head `dbdbf0b`）全绿；`Preview Build` run `44882104257` 四作业全绿，2026-11-21T08:13:01Z 上架。
- 资产：APK `6374839` B / `e7832733…893507`，Root ZIP `18149655` B / `1fbfc62a…bdc280`，合一 ZIP `23797772` B / `2fe93950…88c80d`，`SHA256SUMS` `333` B / `2a6b50f3…296343`；APK + 模块 `24524494` B（23.39 MiB）低于 26 MiB 门禁。发布后本地重下四件套复核：`sha256sum -c` 三件 OK，两个 ZIP 完整，APK `10193` / `3.0.18-preview.3`、无 `lib/`，模块 `2038`。
- 清理：发布 run 在 08:13:09Z 删除了 `v3.0.18-preview.2` 的 Release/tag；正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 未动。
- 发布后进制：`main` 另合入 PR #84（合并提交 `00cfeed`，`Verify Android Build` run `44898283085` 全绿）的两项复审修复，**不在本版二进制中**，随下一预览发布。
- 未验证边界：Root 真机矩阵同前未执行；UDP 探测为本机可控回显端点，非真实代理服务端往返；真机 `boot.json` 权限与开机行为未验。

## 预览线现状（v3.0.18-preview.2，2026-11-20，Release/tag 已在 preview.3 发布后清理）

正式版 `v3.0.17` 仍是唯一正式版本；预览线 `3.0.18-preview.2` 已按预览门禁（`preview.yml`，不走 `release.yml` 两阶段、不执行深度真机矩阵）发布。

- 内容：PR #80（`fix/urltest,app`）收口 preview.1 源码复审与代码复审六项——观测按（成员, 网络）分账、UDP 探测只认真实往返回显、降级即作废旧回切资格、组关闭停拨备用、开机自启「下发→回读→落库」闭环、`boot.json` 三态与 `Boot()` 同口径。
- 元数据：`PRE_VERSION_NAME=3.0.18-preview.2`、`PRE_VERSION_CODE=2037`，派生 APK `10187` / 模块 `2037`，严格高于 preview.1 的 `10181 / 2036`。正式线 `3.0.17 / 2035` 与 `SINGBOX_VERSION` 不变。
- 溯源：轻量 tag / `targetCommitish` / APK `version-control-info.textproto` / `APPROVED_SHA` 四者同为 `e7f1f9366316974d8318e8708dcaaa669bc896a0`（升版 PR #81 合并提交）；`Preview Build` run `44728368529` 四作业全绿，2026-11-20T11:51:54Z 上架。升版 PR 的 `Verify Android Build` run `44723295827` 首跑红在 plugins.gradle.org 瞬时不可用，重跑后全绿。
- 资产：APK `6371663` B / `2ecd6d93…b8666b`，Root ZIP `18149031` B / `b191ff89…07be3b`，合一 ZIP `23794995` B / `96055b46…072295`，`SHA256SUMS` `333` B / `b199faa8…10d5be`；APK + 模块 `24520694` B（23.38 MiB）低于 26 MiB 门禁。
- 清理：发布 run 在 11:52:04Z 删除了 `v3.0.18-preview.1` 的 Release/tag；正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 未动。本版自身的 Release/tag 已在 preview.3 发布后（2026-11-21T08:13:09Z）清理。
- 未验证边界：Root 真机矩阵同前未执行；UDP 探测为本机可控回显端点，非真实代理服务端往返；该版 UDP 探测默认 `skipped`、不产生流量，自管端点的入口在 preview.3 才落地（『设置 → 连接与核心 → UDP 回显端点』，默认留空即零流量）；真机 `boot.json` 权限与开机行为未验。

## 预览线现状（v3.0.18-preview.1，2026-11-19，Release/tag 已在 preview.2 发布后清理）

正式版 `v3.0.17` 发布后，预览线 `3.0.18-preview.1` 已按预览门禁发布，本条只记录发布事实与遗留；预览本身不走 `release.yml` 两阶段，也不执行深度真机矩阵。

- 内容：PR #77（`urltest` 层级状态按 TCP/UDP 拆分）与 PR #78（App UI 对齐模块功能：开机自启、重启核心、配置回滚、顶栏模块版本）。
- 溯源：轻量 tag / `targetCommitish` / APK `version-control-info.textproto` / `APPROVED_SHA` 四者同为 `0a30baaf939a97b1941210609ce377e00d386157`；`Preview Build` run `44516333684` 四作业全绿，2026-11-19T11:55:25Z 上架。
- 门禁缺口：`0a30baa` 是 `preview.yml` 的热修直推提交，没有单独的 `Verify Android Build` 记录；其代码树与已全绿的 `4a8ab9b`（run `44506930043`）相同。后续 CI 热修也走分支 + PR，以保留门禁记录。
- 资产：APK `6366243` B / `459e5bee…bdacd4d`，Root ZIP `18134172` B / `b53e8653…3b5f398f`，合一 ZIP `23778516` B / `8d219e33…e2b6be794`，`SHA256SUMS` `333` B / `5ac21d47…062234e5`；APK + 模块 `24500415` B（23.37 MiB）低于 26 MiB 门禁。
- 清理：发布 run 在 11:55:35Z 删除了 `v3.0.17-preview.4` 的 Release/tag；正式版 `v3.0.17` / `v3.0.14` / `v3.0.11` 未动。
- 遗留：Root 真机矩阵未执行；两个新 UI 入口无自动化覆盖；观测层仍按 tag 共享（仅 `currentTier`/`tierGate` 按网络隔离）。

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

全部保持“未验证”。本版未执行 Root 真机矩阵；发行说明如实标注未做真机回归。

## 发布停止条件（任一命中即停止，不发布）

1. 版本码、签名、包名任一与 v3.0.11 / v3.0.14 不兼容或为降级。
2. 正式 APK 不是瘦管理器（含任何 `lib/` 条目）或 `--thin` 校验未通过。
3. TLS 默认证书验证被破坏、`globalAllowInsecure` 可在未显式授权下生效、无效证书回归测试失败。
4. 构建环境未固定、Go / Kotlin / Android / Python 测试未通过、资产白名单 / 两个 ZIP 完整性 / SHA256 任一门禁失败。
5. tag 未指向获批 PR 合并后的确切提交，或 tag 已存在。
6. 阶段二缺少同一提交的成功候选 run 或 `SHA256SUMS` 文件哈希与候选不一致。
7. 发布后资产回读与本地 `SHA256SUMS` 不一致，或 `prerelease` 不为 `false`。

命中任一项时：保留已完成产物与证据，报告具体失败项与原因，**不删除旧版、不覆盖 tag、不强推**。

---

# 历史归档：v3.0.17 预览线（preview.1–.4）发布记录

> 以下为 3.0.17 预览线当年的分阶段验收与预览发布门禁记录，保留原始语境；不适用于本次正式发布，数值与 run ID 不得当作本轮结果。

## 阶段与验收

| 阶段 | 范围 | 验收与输出 |
|---|---|---|
| 1 文档一致性 | README、徽章、版本对照与本清单 | README 快照已更新：正式版 / 已发布预览分别标注；链接和工具链一致；不把历史证据当新结果 |
| 2 URLTest 回归 | 异步首轮 5 秒预算、全员不可用回退、取消不写失败结果、关闭停止探测 | 补测试并通过；节点选择读写仍共用同一把锁；真机结果单列待签核 |
| 3 更新器异常路径 | 断网、磁盘满、SHA256 不符、资产不全；普通及 with-manager 完整文件名匹配 | 可复现证据；临时文件及本次包清理、不弹安装、错误可读；校验后才由用户安装 |
| 4 P1 清尾 | baseline-prof.txt、>1000 节点 DiffUtil 与已定位主线程读取、图标、工具页；跨进程失效只设计 | 每项独立提交可回滚；基线与性能数据真实记录，不伪造设备结果，不实现设置缓存 |
| 5 内核与 targetSdk 评估 | 上游 / fork 新预览、TUN 栈 / stack 弃用、Android auto_redirect、targetSdk 36 行为影响 | 两份评估文档；不擅自升级，升级动作另等确认 |
| 6 版本与发布材料 | 顺延版本码；发行说明按更新 / 安装版本 / 自动化及边界三部分 | README、元数据和发行说明一致；无真机签核时保留“未做真机回归” |

## 预览发布前硬门槛（preview.4）

- [x] README 快照、版本对照与中文发行说明已对齐已发布 v3.0.17-preview.4；对应下载入口指向有效 Release。
- [x] `Verify Android Build` run `44372679147`（升版 PR #72 头 `b7b35de`）通过 instrumentation、迁移、manifest 与体积门禁；其 `Build LibCore` 作业同时跑通 `go test -race`、`go vet`、Python 工具 124 项与版本文档一致性检查。
- [x] `Preview Build` run `44378329740` 四个 job 全部成功并在 2026-11-18T19:38:07Z 发布；发布 job 断言 `APPROVED_SHA=906a6ea3`，tag、`targetCommitish`、APK 内 `version-control-info.textproto` 四处同源。
- [x] 四件套齐全且与公开 `SHA256SUMS` 一致：APK `6363791` B、Root ZIP `18131042` B、合一 ZIP `23774566` B、`SHA256SUMS` `333` B；APK + Root ZIP `24494833` B（23.36 MiB）低于 26 MiB。
- [x] 发布后按单预览策略清理 preview.3；稳定版 v3.0.14 与 v3.0.11 保留。
- [x] 未宣称跨版本备份互通或 Root 真机通过；preview.3 未执行 Root 真机矩阵。

任何一项发布前门禁失败都应停止发布，保留构件、日志和失败现场。
