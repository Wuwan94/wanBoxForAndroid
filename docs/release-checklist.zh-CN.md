# v3.0.22 正式版发布清单

> 本文为 v3.0.22 正式版发布时的历史清单；当前版本以 `docs/current-version.zh-CN.md` 为准。

本版 **v3.0.22 为正式版（非预览）**：正式线元数据由 `3.0.19 / 2044` 晋升为 `3.0.22 / 2055`（APK `versionCode=10275`、Root 模块码 `2055`），内容承接 `v3.0.19` 之后的全部预览（`v3.0.20-preview.1`–`.4`、`v3.0.21-preview.1`–`.9`、`v3.0.22-preview.1`–`.9`，preview.7 从未发布）与 preview.9 之后合入的复审修复 PR #235。按 `release.yml` **两阶段**流程发布：阶段一候选构建（`publish_release=false`）→ 核对 `SHA256SUMS` → 阶段二正式上架（`publish_release=true`，带 `candidate_run_id` 与 `expected_checksums_sha256`）。**Root 真机矩阵仍未执行**，不以自动化结果代替真机签核。

## 当前基线与不可变约束

- Android 12+ / minSdk 31 / arm64-v8a / targetSdk 35 / JDK 17 / Build Tools 37.0.0；Gradle 9.6.1 / AGP 9.5.3 / Kotlin 2.5.0 / KSP 2.3.16 / compileSdk 37.1（API 37 QPR1）/ Compose BOM 2026.12.00 / Room 2.7.2；Go 1.27.5。
- 内核：已发布预览 `v3.0.23-preview.6`、上一预览 `v3.0.23-preview.5` / `v3.0.23-preview.4` 与主线 `main` 为官方 sing-box `v1.15.0-beta.7`（commit `1914b7044e237153661c19205a4f9f9fc525354d`，补丁 `sing-box-beta7-wanbox-compat.patch`）；正式版 `v3.0.22` 与更早的预览 `v3.0.23-preview.3` 为官方 `v1.15.0-beta.6`（commit `ad93cbc1c4088f025dcc57842f66e76cb8c29085`，补丁 `sing-box-beta6-wanbox-compat.patch`）；上一正式版 `v3.0.19` 为 `reF1nd/sing-box v1.15.0-alpha.13-reF1nd`。TUN 走 sing-box 1.15 新 Go 协议栈（生成配置省略 `stack`）。
- 模块拥有代理生命周期；管理器为瘦 APK，不引入多内核、不恢复 VPN。不删除或改名设置键、不改默认值；TLS 默认证书验证；日志不得含备份内容、节点凭据、订阅原文。APK 与 Root 模块成套校验（`configProtocol=2` + 模块码），不配套即阻断。
- 本版元数据：正式线 `3.0.22 / 2055`（APK `10275`、模块 `2055`，严格高于已发布预览 `3.0.22-preview.9 / 2053` 的 APK `10274`）；源码预览线当前为 `3.0.23-preview.6 / 2061`（APK `10311`、模块 `2061`，已发布，见 `docs/current-version.zh-CN.md`）；已发布预览 `v3.0.22-preview.9` 保留。

## 版本规则（`nb4a.properties`）

| 字段 | 本版值 | 说明 |
|---|---|---|
| `VERSION_NAME` | `3.0.22` | tag 必须严格等于 `v$VERSION_NAME` → `v3.0.22` |
| `VERSION_CODE` | `2055` | APK `versionCode = 2055 × 5 = 10275`；Root 模块码 `2055`（`2054 × 5 = 10270` 低于 preview.9 的 `10274`，不可用） |
| `PRE_VERSION_NAME` | `3.0.23-preview.6` | 已发布预览（2026-12-31 发布，tag `3a6294d9`）；派生 APK `versionCode=2061 × 5 + 6 = 10311` |
| `PRE_VERSION_CODE` | `2061` | 必须 `> VERSION_CODE`（`preview.yml` 硬断言）；模块码 `2061`，且必须严格高于已发布最高模块码 `2060`（`version_code.py --published-floor`） |
| `SINGBOX_VERSION` | `v1.15.0-beta.7` | 已发布预览 `v3.0.23-preview.6`、上一预览 `v3.0.23-preview.5` / `v3.0.23-preview.4` 与主线内核；正式版 `v3.0.22` 与更早的预览 `v3.0.23-preview.3`（及已清理的 preview.2 / preview.1）为 `v1.15.0-beta.6`；上一正式版 `v3.0.19` 为 `v1.15.0-alpha.13-reF1nd` |

`×5` 换算与渠道判定由 `tools/version_code.py` 统一实现，两条渠道不得各自用 shell 算术推断。升级方向硬门禁：APK `10275` 高于 `v3.0.22-preview.9`（`10274`）、`v3.0.19`（`10220`）、`v3.0.17`（`10175`）、`v3.0.14`（`10130`）、`v3.0.11`（`10065`）；模块 `2055` 高于 `2053 / 2044 / 2035 / 2026 / 2013`。

## 发布前门禁清单（G1–G13）

| ID | 门禁 | 失败处理 |
|---|---|---|
| G1 | 4 个 `release.yml` 作业固定 `ubuntu-24.04`；Go 版本统一取 workflow 的 `WANBOX_GO_VERSION`（当前 `1.27.5`）、JDK 17、NDK `25.0.8775105`；其余工作流同步固定 | 停止 |
| G2 | `libcore` 与 `rootmodule` 的 Go 测试（含 `-race`） | 停止 |
| G3 | `app:testOssDebugUnitTest`、`app:compileOssDebugAndroidTestKotlin`、`:core-domain:test`、Python 全量单测 | 停止 |
| G4 | tag == `v$VERSION_NAME`；tag 不存在；dispatch 的 `approved_sha` == `github.sha` | 停止 |
| G5 | `version_code.py --enforce`：APK `> 10065`、模块 `> 2013` | 停止 |
| G6 | `aapt`：包名 / `versionName=3.0.22` / `versionCode=10275` / `minSdk=31` / `targetSdk=35`；`verify_apk_abi.py --thin`；`lib/` 条目为 0 | 停止 |
| G7 | `apksigner`：v1 / v2 / v3 签名块全验（`Verified using vN scheme: true`，校验起点固定 `--min-sdk-version 23`；minSdk 31 下不带该参数会把 v1 / v2 判为不适用）+ 证书 `80ecee…21f6`；**下载 v3.0.11 实际 APK 做跨版本包名 / 签名 / 版本码比对** | 停止 |
| G8 | 正式模块 `--channel formal`；`module.prop` 为 `3.0.22` / `2055`；ZIP 完整性 | 停止 |
| G9 | 普通模块 ZIP 与带管理器 ZIP 均通过 `python3 -m zipfile -t` | 停止 |
| G10 | 资产白名单恰为 `{APK, 普通模块 ZIP, 带管理器 ZIP, SHA256SUMS}` | 停止 |
| G11 | 上传前 `sha256sum --check`；发布后回读资产并比对大小 / SHA256 | 停止 |
| G12 | `verify_upgrade` 静态契约（同包名、同签名、版本码严格递增）；`publish needs: [build, verify_upgrade]` | 停止 |
| G13 | 发布后 Release 的 `prerelease=false`、资产数量 / 名称 / 大小 / digest 与本地一致；**正式版不得触发 prune** | 停止 |

CI 层**不执行**覆盖安装；`verify_upgrade` 只保留纯静态契约硬门禁，工作流输出明确标注「CI 层不执行覆盖安装，真机 D1–D10 未验证」。

## 流程顺序（两阶段，不可跳步）

```
S1 从最新 main 建 chore/release-v3.0.22：升版 nb4a.properties、同步七份发布文档与检查器
S2 Verify Android Build 全绿 → --merge 合入 main，记录合并提交 SHA（APPROVED_SHA）
S3 阶段一（候选构建）：release.yml，tag=v3.0.22、publish_release=false、approved_sha=<合并提交 SHA>，
   产出候选资产并取得 SHA256SUMS 文件自身哈希（expected_checksums_sha256）
S4 阶段二（正式上架）：release.yml，publish_release=true，填阶段一的 candidate_run_id 与 expected_checksums_sha256
S5 发布后回读：prerelease=false、四件套吻合、tag / targetCommitish / APPROVED_SHA / APK 内
   version-control-info 四处同源、旧正式版保留
S6 收尾 PR：把 run ID、实测字节与 SHA-256 回填到本清单与版本对照
```

> Release 正文由 CI 从 `RELEASE_NOTES.md` 复制生成；发布后若需勘误，只编辑 Release 正文（`PATCH /repos/{owner}/{repo}/releases/{id}`），不覆盖 tag、不重发同名 Release。

## 本次发布（v3.0.22）证据

- 升版 PR #236 合并提交 `059302e3`（即 `APPROVED_SHA`）；阶段一候选 run `51909604008`（`SHA256SUMS` 自身 SHA-256 `e2527e8c…abf4e16`，394 B），阶段二正式 run `51912086923` 于 2026-12-26 15:15 CST 上架。
- 四件套：APK `6684307` B / `df662fdf…b160dcd`、普通 Root ZIP `20663026` B / `b00f185b…030ef7b`、合一 ZIP `26625676` B / `fc22fc21…3e3c2c59`、`SHA256SUMS` `394` B；APK + 普通模块 `27347333` B（26.08 MiB）< 30 MiB。`module.prop` 为 `3.0.22` / `2055`，二进制 `vcs.modified=false`。
- 预期回读：`prerelease=false`、Latest 指向 `v3.0.22`；`v3.0.19` / `v3.0.17` / `v3.0.14` / `v3.0.11` 与预览 `v3.0.22-preview.9` 均保留（正式版不触发 prune）。

## 上一正式版（v3.0.19）发布证据

- 升版 PR #122 合并提交 `40a493b0`（即 `APPROVED_SHA`），`Verify Android Build` 首跑红在已知三项模拟器 UiAutomation 抖动，重跑后 debug 与 release 两轮插桩全绿。
- 阶段一候选 run `46145795043` 四作业全 success（`Publish Release` skipped）；候选 `SHA256SUMS` 自身 SHA-256 `0d9a403d…6fe0c0`（315 B），APK `6384919` B + 模块 `18333487` B = 23.57 MiB < 26 MiB。
- 阶段二 run `46147428482`（带 `candidate_run_id` 与 `expected_checksums_sha256`），2026-11-28T13:25:53Z 上架；回读 `prerelease=false`、四处同源 `40a493b`、`v3.0.17 / v3.0.14 / v3.0.11` 保留。真机矩阵仍未执行。

## 已发布预览（v3.0.22-preview.9）

- 来源：已合入 `main` 的 preview.8 复审修复 [#230](https://github.com/Wuwan94/wanBoxForAndroid/pull/230)（诊断包原子落位、APK↔模块成套校验 `configProtocol=2`、偏好事务回滚、回退文案）与内核升级 [#231](https://github.com/Wuwan94/wanBoxForAndroid/pull/231)（官方 `v1.15.0-beta.6`，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`）。
- 版本：`PRE_VERSION_NAME=3.0.22-preview.9` / `PRE_VERSION_CODE=2053`，APK `versionCode=10274`，Root 模块码 `2053`；内核 `v1.15.0-beta.6`，APK 与模块必须成套。
- 发布：合并提交 `0979268095548583206110d4d91ad1353976d1db`；候选 run `51765304760`（`SHA256SUMS` 自身 SHA-256 `e237e5f5…701352a9`）→ [Preview Build run `51769714766`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51769714766) 于 2026-12-25 18:21 CST 发布，tag 与批准提交同为该 SHA。发布 job 的「文档回填补丁」步骤因 CHANGELOG 缺 preview.9 条目锚点报错（Release 已上架、资产完整），本回填 PR 补上条目后用同一发布证据本地重跑 `sync_published_preview_docs.py` 生成；同 run 的两次重跑因 tag 已存在被门控拒绝，未产生副作用。
- 资产：APK `6682118` B、普通 Root ZIP `20657987` B、合一 ZIP `26618631` B；APK + 普通模块 `27340105` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。

## 上一已发布预览（v3.0.22-preview.8）

- 来源：已合入 `main` 的 sing-box beta.5 上游全量跟进 [#223](https://github.com/Wuwan94/wanBoxForAndroid/pull/223)（阶段 3 TUN 迁移新 Go 栈）、[#224](https://github.com/Wuwan94/wanBoxForAndroid/pull/224)（阶段 4 配置 schema 对齐）、[#225](https://github.com/Wuwan94/wanBoxForAndroid/pull/225)（阶段 5 接口/API 与协议）、[#226](https://github.com/Wuwan94/wanBoxForAndroid/pull/226)（阶段 6 Go 1.27.5）、[#227](https://github.com/Wuwan94/wanBoxForAndroid/pull/227)（阶段 7 preview.8 候选与发行说明），以及 preview.7 剩余修复 #219 与 D1/D3/D4 拍板项 #220（已含于 #227）。内核 `v1.15.0-beta.5`。
- 版本：`PRE_VERSION_NAME=3.0.22-preview.8` / `PRE_VERSION_CODE=2052`，APK `versionCode=10268`（高于 preview.6 的 `10266`），Root 模块码 `2052`；内核 `v1.15.0-beta.5`，APK 与模块必须成套，不要跨版本混用。
- 发布：合并提交 `d37ff842b2fbae0f71f62d5ed434ff22d1b665d8`；候选 run `51672920114` → [Preview Build run `51678016396`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51678016396) 于 2026-12-25 06:25 CST 发布，tag 与批准提交同为该 SHA；回填 PR 合入后由清理门控删除 preview.6。Root 真机尚未验收，不以自动化结果代替真机签核。
- 候选构建：本候选版本/文档变更合入 `main` 后取得精确 `main` SHA，再运行 `Preview Build`（`publish_release=false`、`approved_sha=<完整 40 位 main SHA>`）；workflow 要求 `GITHUB_REF=refs/heads/main` 且 `approved_sha == github.sha`。发布时带 `publish_release=true`、`candidate_run_id` 与 `expected_checksums_sha256`。
- 资产核验与审批：核对 APK、普通 Root ZIP、带管理器 ZIP、`SHA256SUMS` 与 `version.json` 的大小 / SHA-256、签名与版本信息，以及 APK + 普通 Root ZIP 的 30 MiB（`31457280` B）门禁。

## 已发布预览线（v3.0.22-preview.5）

- 来源：已合入 `main` 的三连前端改版：[PR #203](https://github.com/Wuwan94/wanBoxForAndroid/pull/203)（合并提交 `c2e183f466ad6db63bf89255ecc124f474a378f6`，设计系统底座）、[PR #205](https://github.com/Wuwan94/wanBoxForAndroid/pull/205)（合并提交 `f12d9c745861167c234d558efab69f65efc1e624`，设置页 IA 重组 / 8 分区 / 新首页 / 折叠分组 / 三处缺陷修复）与 [PR #206](https://github.com/Wuwan94/wanBoxForAndroid/pull/206)（合并提交 `d04842f3e1940f124764495169dca373e3b4e268`，主页面视觉升级、设置搜索、i18n 与无障碍）。不升级内核，仍为 `v1.15.0-beta.4`；preview.4 已发布（tag `6eb019856320881fac8fd065b6c7499e47738ce3`，Preview Build run `50782643955`），其回填 [PR #204](https://github.com/Wuwan94/wanBoxForAndroid/pull/204) 已合入。
- 版本：`PRE_VERSION_NAME=3.0.22-preview.5` / `PRE_VERSION_CODE=2052`，APK `versionCode=10265`（高于已发布 preview.4 的 `10264`），Root 模块码 `2052`（与 preview.4 同码，模块与内核未改动）；APK 与模块必须成套，不要跨版本混用。
- 验证：PR #203 / #205 / #206 的 `Verify Android Build` 均全绿后合并；升版 PR #207 在第 5 次运行全绿（前 4 次里 3 次仅挂已知偶发模拟器用例 `NodeToolbarPopupLayoutTest`，1 次为 runner 系统镜像解包失败）。Root 真机尚未验收，不以自动化结果代替真机签核。
- 发布：升版 [PR #207](https://github.com/Wuwan94/wanBoxForAndroid/pull/207) 合并提交 `38cb307a7bd20df7e81173c2b4ea893033296719`；候选 run `50941596736` → [Preview Build run `50945890015`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50945890015) 于 2026-12-22 09:34 CST 发布，tag 与批准提交同为该 SHA。
- 发布资产回读：APK `6818547` B、普通 Root ZIP `20519984` B、合一 ZIP `26569309` B、`SHA256SUMS` `412` B、`version.json` `178` B；APK + 普通模块 `27338531` B（26.07 MiB），低于 30 MiB（`31457280` B）。资产与 SHA-256 见[版本对照](./current-version.zh-CN.md)。

## 上一已发布预览线（v3.0.22-preview.4，已由 preview.5 取代）

- 来源：已合入 `main` 的 [PR #201](https://github.com/Wuwan94/wanBoxForAndroid/pull/201)（合并提交 `dd3b34d82c5d653f8c428efbf30658e3039badef`）：sing-box 内核由官方 `v1.15.0-beta.1` 升级到 `v1.15.0-beta.4`（pin commit `cabe4b2386ce26fac20e9309bc1e59d45e84170d`），兼容补丁重建并适配 beta.2～beta.4 接口与配置变更。preview.3 已发布（tag `408e2701ba94c2bfc33d6d3fcbea3e237c5836cb`，Preview Build run `50735150781`，2026-12-21 发布），回填随本候选一并合入。
- 版本：`PRE_VERSION_NAME=3.0.22-preview.4` / `PRE_VERSION_CODE=2052`，APK `versionCode=10264`（高于已发布 preview.3 的 `10263`），Root 模块码 `2052`（与 preview.3 同码但内容已更新，含新内核）；APK 与模块必须成套，不要跨版本混用。
- 验证：PR #201 与升版 PR #202 已合入 `main`；Root 真机尚未验收，不以自动化结果代替真机签核。
- 发布：升版 [PR #202](https://github.com/Wuwan94/wanBoxForAndroid/pull/202) 合并提交 `6eb019856320881fac8fd065b6c7499e47738ce3`；候选 run `50774605446` → [Preview Build run `50782643955`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50782643955) 于 2026-12-21 18:41 CST 发布，tag 与批准提交同为该 SHA。
- 发布资产回读：APK `6777081` B、普通 Root ZIP `20519971` B、合一 ZIP `26544149` B、`SHA256SUMS` `412` B、`version.json` `178` B；APK + 普通模块 `27297052` B（26.03 MiB），低于 30 MiB（`31457280` B）。资产与 SHA-256 见[版本对照](./current-version.zh-CN.md)。

## 上一已发布预览线（v3.0.22-preview.3，已由 preview.4 取代）

- 内容：收录 preview.2 复审 P2-1～P2-4 稳定性修复，详见 [PR #198](https://github.com/Wuwan94/wanBoxForAndroid/pull/198) 及 preview.3 发行说明（`v3.0.22-preview.3` Release 已清理，原链接现为 404）；内核为 `v1.15.0-beta.1`。
- 版本与发布：APK `versionCode=10263` / Root 模块码 `2052`；tag 与批准提交同为 `408e2701ba94c2bfc33d6d3fcbea3e237c5836cb`，由 [Preview Build run `50735150781`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50735150781) 于 2026-12-21 发布。
- 发布资产回读：APK `6777361` B、普通 Root ZIP `20431362` B、合一 ZIP `26457545` B、`SHA256SUMS` `412` B、`version.json` `178` B；APK + 普通模块 `27208723` B（25.95 MiB），低于 30 MiB（`31457280` B）。资产与 SHA-256 见[版本对照](./current-version.zh-CN.md)。

## 上一已发布预览线（v3.0.22-preview.2，已由 preview.3 取代）

- 来源：preview.9 发布后合入 `main` 的复审修复 [PR #191](https://github.com/Wuwan94/wanBoxForAndroid/pull/191)（合并提交 `ed6599cc74b404bfa7c5fb553beac46cb172ca42`）：CI 补测协议包、thin Root 策略组统计接通（P1-2 方案 A）、拓扑探测明示不支持（P1-3 方案 B）、自动择优编辑项（P1-4）、关于页头像安全加载（P1-5）、P2-1/2/3/5/6 与 GeoSite 固定版本 `20261216034132`。内核仍为 `v1.15.0-beta.1`。
- 版本：`PRE_VERSION_NAME=3.0.22-preview.1` / `PRE_VERSION_CODE=2052`，APK `versionCode=10261`（严格高于 preview.9 的 `10259`），Root 模块码 `2052`（高于 `2050`）；新 APK 依赖本版模块的 route-trace 策略组模式，不得跨版本拼装 APK 与模块。
- 验证：PR #191 合入前 CI run `49881890858` 全绿，体积门禁合计 `26954386` B；真实设备验证仍待完成，Root 真机未测。
- 发布：升版 [PR #192](https://github.com/Wuwan94/wanBoxForAndroid/pull/192) 合并提交 `11fe639ed9582625f8ac46cefd55c7e90bec70e1`（CI run `50021653520`）；候选 run `50029962371` → [Preview Build run `50035290994`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50035290994) 发布，tag 与批准提交同为该 SHA。
- 发布资产回读：APK `6774199` B、普通 Root ZIP `20427173` B、合一 ZIP `26450648` B；APK + 普通模块 `27201372` B（25.94 MiB），低于 26 MiB（余 `61604` B）。签名证书 SHA-256 `80ecee1c42d861d59cdc460447335fc4bfdf80103d6225a17c1bdf83a33521f6`；`module.prop` 为 `3.0.22-preview.1` / `2052`。发布校验值见[版本对照](./current-version.zh-CN.md)。

## 历史预览线（v3.0.21-preview.9，已由 v3.0.22-preview.1 取代）

- 来源：preview.8 发布后合入 `main` 的 OwnBox v26.12.12 五专题同步：[PR #183](https://github.com/Wuwan94/wanBoxForAndroid/pull/183)（合并提交 `403faac28240b353a1a75372a68420969940f1b9`，同步 sing-box beta.1 与协议兼容性）、[PR #184](https://github.com/Wuwan94/wanBoxForAndroid/pull/184)（合并提交 `71b0ae4e58f04c079a27afa07f793347b2426473`，AmneziaWG 适配）、[PR #185](https://github.com/Wuwan94/wanBoxForAndroid/pull/185)（合并提交 `14f9d1e2f5e9db2ba2d3ffc8fbdd73708cd7e838`，路由匹配与策略组/节点拓扑）、[PR #186](https://github.com/Wuwan94/wanBoxForAndroid/pull/186)（合并提交 `fe605b7015957c8fa0054d9333a2796f0f0a5499`，出口诊断、局域网设备与隐私加固）、[PR #187](https://github.com/Wuwan94/wanBoxForAndroid/pull/187)（合并提交 `87e41b52ab10edf1f530a312c00a75472c19e811`，工具箱诊断、测速与关于页）。
- 版本：`PRE_VERSION_NAME=3.0.21-preview.9` / `PRE_VERSION_CODE=2050`，APK `versionCode=10259`（严格高于 preview.8 的 `10258`），Root 模块码 `2050`；不得跨版本拼装 APK 与模块。
- 验证：PR #186、#187 合入前 CI 分别为 run `49624294098` 与 `49633339951` 全绿；真实设备验证仍待完成，Root 真机未测，CI 模拟器结果不代表真机验证。
- 发布：v3.0.21-preview.9 已由 [Preview Build run `49660645789`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/49660645789) 发布（候选 run `49651239152`），tag 和批准提交均为 `92f7ffbdba0da8d9d6066df40d72a9c6cca4edad`。
- 发布资产回读：APK `6760429` B、普通 Root ZIP `20421950` B、合一 ZIP `26428861` B；APK + 普通模块 `27182379` B（25.92 MiB），低于 26 MiB。发布校验值见[版本对照](./current-version.zh-CN.md)。候选构件与 Root 真机验证不计作本次回填已核验项目。

## 上一已发布预览线（v3.0.21-preview.8，已由 preview.9 取代）

- 来源：preview.7 之后，节点页菜单先后由 [PR #176](https://github.com/Wuwan94/wanBoxForAndroid/pull/176)、[PR #179](https://github.com/Wuwan94/wanBoxForAndroid/pull/179) 调整 popup theme 与锚点；[PR #180](https://github.com/Wuwan94/wanBoxForAndroid/pull/180) 已 squash 合入，提交 `6aa11ea79a6f31dadbc01b3207ef410a09f1da5f`。该修复在 Toolbar 菜单回调中拦截 More，收起 IME、等待窗口几何稳定，再分派原菜单动作；保留原菜单项和子菜单行为，不升级 sing-box 内核。
- 版本：`PRE_VERSION_NAME=3.0.21-preview.8` / `PRE_VERSION_CODE=2050`，APK `versionCode=10258`（严格高于 preview.7 的 `10257`），Root 模块码 `2050`；不得跨版本拼装 APK 与模块。
- PR 验证：首版 More 拦截的 [run `48965945779`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48965945779) 在浅灰主题复现菜单与 Toolbar 重叠；改为 Toolbar 回调拦截后的 [run `48968421350`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48968421350) 通过（4 项成功、2 项可选检查跳过），包含 API 35 connected AndroidTest。该 PR run 是修复验证，不计入最终 main SHA 上要求的三轮独立验证。
- 发布：v3.0.21-preview.8 已由 [Preview Build run `48994715109`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48994715109) 发布，tag 和批准提交均为 `d3630a649f8a2851adabdb7dfd5699387708bfbc`。
- 发布资产回读：APK `6616534` B、普通 Root ZIP `18816798` B、合一 ZIP `24696722` B；APK + 普通模块 `25433332` B，低于 26 MiB。发布校验值见[版本对照](./current-version.zh-CN.md)。候选构件与 Root 真机验证不计作本次回填已核验项目。
- 清理：2026-12-16 按单预览策略清理 `v3.0.21-preview.8`、`v3.0.21-preview.7`、`v3.0.21-preview.6` 的 Release 与 tag（原链接现为 404），线上预览渠道只留 `v3.0.21-preview.9`；资产回读快照保留在本清单与版本对照。

## 上一已发布预览线（v3.0.21-preview.7，已由 preview.8 取代）

- 内容：preview.6 之后合入 `main` 的 PR #173（官方 sing-box 升级至 `v1.15.0-alpha.17`）与 PR #174（精简「高级设置」并拆入各设置页）。
- 发布：tag `v3.0.21-preview.7` 与 `APPROVED_SHA` 同为 `a131dc8759f484321a8ea174551b57263f9f34fb`；候选 run `48131267495`，发布 run `48144063040`，于 2026-12-09 上架。
- 资产回读：APK `6615150` B、普通 Root ZIP `18816789` B、合一 ZIP `24694362` B、`SHA256SUMS` `412` B、`version.json` `178` B；APK + 普通模块 `25431939` B（24.25 MiB）< 26 MiB；APK `versionCode=10257`、模块 `3.0.21-preview.7 / 2050`。校验和与发布资产一致。
- 清理：`v3.0.21-preview.7` 的 Release 与 tag 已于 2026-12-16 按单预览策略清理（原链接现为 404）。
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
