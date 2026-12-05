# v3.0.21-preview.5 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.4)。

本版收录 `v3.0.21-preview.4` 之后合入 `main` 的 [PR #160](https://github.com/Wuwan94/wanBoxForAndroid/pull/160)、[#161](https://github.com/Wuwan94/wanBoxForAndroid/pull/161)、[#162](https://github.com/Wuwan94/wanBoxForAndroid/pull/162)、[#163](https://github.com/Wuwan94/wanBoxForAndroid/pull/163)、[#164](https://github.com/Wuwan94/wanBoxForAndroid/pull/164) 与 [#165](https://github.com/Wuwan94/wanBoxForAndroid/pull/165)，即 3.0.21 复审的六组修复。内核不变（`SINGBOX_VERSION=v1.15.0-alpha.16`）。

### 【订阅：拉取入站安全加固】

- [PR #160](https://github.com/Wuwan94/wanBoxForAndroid/pull/160)（合并提交 `080d10f0a43cb3bdfc283d76545a866e2ee8d28b`）：订阅拉取入站端口改为 20000–60000 随机空闲端口，用户名 / 密码改为至少 128 / 256 位熵的密码学随机值，凭据只落在管理器私有文件，不进日志、诊断包、备份与导出配置；拉取路由按 UID 白名单收口（管理器 UID + 哨兵地址走 `direct`、管理器 UID 走选中代理、其余一律 `reject`）；拉取前做两段哨兵预检（不带凭据必须 407、带本代凭据必须不回 407），任一不成立即判对端不可信并中止，绝不回退直连。

### 【稳定性：看门狗归属与换 IP 清理修复】

- [PR #161](https://github.com/Wuwan94/wanBoxForAndroid/pull/161)（合并提交 `6d4801e65b3efe8a9512f696dff0c3aba7695a15`）：URLTest 组看门狗与单节点覆盖原挂在组拨号路径上，alpha.16 的 Router 解析到叶子后直接拨号导致覆盖永不生效；新增 `ChainTracker` 按 Router 已填好的 `metadata.OutboundChain`（含组 + 叶子）在连接接缝处重新挂看门狗，零内核改动；恢复门槛统一、快路径可卸载；按实际出站链归属，避免跨组切换时把旧组看门狗算到新链上；换 IP 时只关闭失效本地地址的连接与远程 DNS，存活连接保留，`liveLocalAddrs` 只统计 Up 网卡（此条修内核清理逻辑，兼容补丁已重新生成并重跑验证）。

### 【文档：preview.4 发布状态回填与死链清理】

- [PR #162](https://github.com/Wuwan94/wanBoxForAndroid/pull/162)（合并提交 `3df7faa2d7dcc5b79f89aa7a0d1fc721aa13f5f8`）：preview.4 已发布但文档仍写「候选，未发布」——走 GitHub API 资产端点下载四件套并三方核验（本地 `sha256sum -c`、Release asset digest、公开 `SHA256SUMS` 一致）后回填为已发布状态，发布文档与链接全部指向 preview.4；补 preview.3 历史归档并加 checker 规则防止再漏；全仓重扫修正 33 处指向已删除 Release 的死链；签名描述更正（`minSdk=31` 下 v1 无安装兼容性收益等）并收紧门禁。

### 【策略组：切换身份与磁盘状态合并修复】

- [PR #163](https://github.com/Wuwan94/wanBoxForAndroid/pull/163)（合并提交 `f32c52de6992622d0373b51fe57f7af8df25d11f`）：`wanboxctl node select` 子进程在 supervisor 之外持文件锁改磁盘 `ProfileID`，之后任何 `persist()` 都会用内存旧值覆盖回旧节点——新增 `persistMerged`，同一把锁内「读-合并-写」，节点身份以磁盘为准、其余取内存，文件缺失或损坏时退化为直接写内存态（含持锁自死锁回归测试）；热切换失败后的重建撞上出站引用警告时确认路径拿不到目标，`OutboundReferenceWarning` 新增 `targetProfileId`，确认后按目标重建，取消时明确提示「节点切换未生效，你仍停留在当前节点」；启动时对账模块实际节点与 `selectedProxy`（以模块确认值为准）、过渡态点选节点不再静默拒绝、`module_busy` / `node_switch_not_confirmed` 补中英文案。另含发布前置修复：`proguard-release-tests.pro` 的 keep 规则同步 C1 新增参数后的构造器签名，修复 release androidTest 下测试 APK 与主 APK 的 `NoSuchMethodError`。

### 【流量统计：历史边界与时区修复】

- [PR #164](https://github.com/Wuwan94/wanBoxForAndroid/pull/164)（合并提交 `9087dfd0dc6ceed0a3a01f06cd7bffc9e2ad3872`）：Go 在 GOOS=android 上 `time.Local` 恒为 UTC，模块按 UTC 分日——东八区 00:30 的流量被算进前一天；现读 `persist.sys.timezone` 按设备本地时区分日，嵌入 `time/tzdata` 兜底，读不到或解析失败退回 UTC 不猜偏移；写入侧无界、读取侧硬编码 16 KiB 导致多应用场景 `input_too_large` 永久停记，改为写入侧保留前 32 名其余合并「其他」、读取上限由同一组常量推导、读取失败改名 `.corrupt` 留档后从空开始；`seen` 集合只增不减且有 512 上限导致长会话漏计短连接，改为首见即计入、每轮移除已关闭连接；「按节点归属」扣除直连字节（总量不变），`subtractFloor` 防采样错位下溢；纯空白节点名归一化不进概览不落盘，息屏时连接列表拉取 10 秒 → 60 秒。

### 【导入：扫码门闩与 ZIP 报告修复】

- [PR #165](https://github.com/Wuwan94/wanBoxForAndroid/pull/165)（合并提交 `460b61916620afdb8c00fc198d09315217e44a27`）：ZIP 里有订阅条目时失败报告与「已添加 N 个」被吞掉——新增 `ImportOutcomeReport.plan()`，报告先展示、关闭后再跳转，无失败时保持「干净导入不打扰」；base64 编码的单个订阅链接不再被静默吞掉（占编号、可跳转），Clash 整体解析失败不再与逐条失败撞出两个 `#1`；扫码门闩四处修正——释放改为 `AtomicReference.compareAndSet`、`onPickerResult` 批次检查避免选择器返回后叠第二个报告框并给出用户提示、旋转屏幕用 `onSaveInstanceState` 保持门闩状态避免重复导入、删除生产无人调用的 `multi=true` 扫码路径并收敛三份重复 try/catch。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.21-preview.5` / `PRE_VERSION_CODE=2050`，由 `tools/version_code.py` 派生 APK `versionCode=10255`、Root 模块码 `2050`；APK 高于已发布预览 `v3.0.21-preview.4` 的 `10249` 与正式版 `v3.0.19` 的 `10220`，可直接覆盖升级；模块码高于 preview.1–.4 的 `2049`。预览序号合法范围由 `preview.1–.4` 扩展为 `preview.1–.9`（`tools/version_code.py`、`buildSrc/Helpers.kt` 与更新器 `UpdateRelease.kt` 三份复刻同步，固定向量与规则测试更新）。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到 `v3.0.19` 或更早预览时 APK 版本码更低，请先备份再卸载重装。回退本次合入内容可 `git revert` 对应合并提交（#160 `080d10f0`、#161 `6d4801e6`、#162 `3df7faa2`、#163 `f32c52de`、#164 `9087dfd0`、#165 `460b6191`），升版提交回退后须重新走候选构建流程。
- **最低 Root 模块版本**：本版 APK 不再把 Clash 控制端口写死为 9090，而是持久化一个空闲端口，并在每次携带控制密钥的请求前用 `wanboxctl clash endpoint` 由 root 确认监听者归属。旧模块不认识该命令（返回 `arguments_invalid`），APK 会明确提示「请更新模块」。因此 APK 必须搭配本版或更新的 Root 模块（模块码 ≥ 2050）；只升级 APK 而保留旧模块时，策略组页、延迟测试、模式切换与局域网共享的设备列表会按 Fail-Closed 不可用，不会把控制密钥发给未经校验的监听者。
- **验证范围**：六 PR 的 `Verify Android Build`（含 Root Go / Kotlin 单测与 release androidTest）在各自 head 上均全绿（#160 run `47334952478`、#161 run `47324009685`、#162 run `47324016616`、#163 run `47363671521`、#164 run `47324026720`、#165 run `47339362812`）；本地 Python / Go / Kotlin 定向测试通过。#163 首次 instrumented 轮次暴露 proguard keep 签名问题（已修，见上）；#165 前三轮失败为模拟器 UI 抖动（flaky），重跑全绿。本版二进制由升版提交门禁与 `Preview Build` 覆盖。
- **未实机验收**：本机未完成 Root 真机验证；订阅拉取哨兵预检真实路由、URLTest 看门狗链归属、`persistMerged` 子进程合并、本地时区分日、扫码 picker 并发释放等场景均未真机验收；Root 真机矩阵（Magisk / KernelSU / APatch）与真实 mTLS 端到端联网仍未实测，本版不宣称这些场景已通过。
---

## 历史归档

### v3.0.21-preview.4 已发布说明

`3.0.21` 预览线第四版（`Preview Build` run `47284219346`，tag `65c5b238`，APK `10249` / 模块 `2049`）：收录 [PR #154](https://github.com/Wuwan94/wanBoxForAndroid/pull/154)、[#155](https://github.com/Wuwan94/wanBoxForAndroid/pull/155)、[#156](https://github.com/Wuwan94/wanBoxForAndroid/pull/156) 与 [#157](https://github.com/Wuwan94/wanBoxForAndroid/pull/157)，即基于 OwnBox `v26.12.1` 的上游对标移植——Release APK v1+v2+v3 三重签名；策略组切换状态串台与落地 IP 旧出口修复；防假死、8 秒首包看门狗与大流量防断流六项稳定性；订阅更新默认仅代理与实时流量图表 / 三维度统计。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.21-preview.3 已发布说明

`3.0.21` 预览线第三版（`Preview Build` run `47070117239`，tag `7419d76c`，APK `10248` / 模块 `2049`）：收录 [PR #149](https://github.com/Wuwan94/wanBoxForAndroid/pull/149) 与 [#150](https://github.com/Wuwan94/wanBoxForAndroid/pull/150)，即 preview.2 复审的两项 P2 修复——扫码页相册选择器无法启动时单飞门闩不再永久卡住（门闩抽成 `ScanImportGate` 并补 17 条回归测试）；ZIP 导入报告里排在被跳过订阅条目之后的失败编号恢复为来源原始位置。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.21-preview.2 已发布说明

`3.0.21` 预览线第二版（`Preview Build` run `47032295539`，tag `201b39a8`，APK `10247` / 模块 `2049`）：收录 [PR #146](https://github.com/Wuwan94/wanBoxForAndroid/pull/146)、[#147](https://github.com/Wuwan94/wanBoxForAndroid/pull/147) 与 [#148](https://github.com/Wuwan94/wanBoxForAndroid/pull/148) 共十二项修复工作项（N1–N3、M1–M2、L1–L7）。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.21-preview.1 已发布说明

`3.0.21` 预览线首版（`Preview Build` run `46848489176`，tag `51270065`，APK `10246` / 模块 `2049`）：首个携带官方 sing-box `v1.15.0-alpha.16` 内核（加仓库内兼容补丁）的发布，收录 [PR #123](https://github.com/Wuwan94/wanBoxForAndroid/pull/123)、[#138](https://github.com/Wuwan94/wanBoxForAndroid/pull/138)、[#139](https://github.com/Wuwan94/wanBoxForAndroid/pull/139)、[#140](https://github.com/Wuwan94/wanBoxForAndroid/pull/140)、[#141](https://github.com/Wuwan94/wanBoxForAndroid/pull/141)、[#142](https://github.com/Wuwan94/wanBoxForAndroid/pull/142) 与 [#143](https://github.com/Wuwan94/wanBoxForAndroid/pull/143)。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.4 已发布说明

`3.0.20` 预览线第 4 版（`Preview Build` run `46587691395`，tag `650185d7`，APK `10244` / 模块 `2048`），内核仍为 `v1.15.0-alpha.13-reF1nd`：节点卡片把延迟、出口 IP、速度分开展示（[PR #126](https://github.com/Wuwan94/wanBoxForAndroid/pull/126)，出口 IP 只在已连接的当前节点显示，取自现有 60 秒落地 IP 缓存），另收 [PR #124](https://github.com/Wuwan94/wanBoxForAndroid/pull/124) 的 2026-11 借鉴项总对照（纯文档）。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.3 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 3 版，收录 [PR #132](https://github.com/Wuwan94/wanBoxForAndroid/pull/132)（主界面底部导航自行处理系统底部 inset）；APK `versionCode=10238`、Root 模块码 `2047`。该版 Release 与 tag 已按单预览策略清理（原链接现为 404），说明保留在 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.20-preview.2 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 2 版，收录 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)；APK `versionCode=10232`、Root 模块码 `2046`。该版 Release 与 tag 已在 `.3` 发布后由清理门控删除（原链接现为 404），历史说明与资产快照只留在[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md) 与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.1 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。该版 Release 与 tag 已随 `.2` 发布清理（原链接现为 404）；历史说明见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，更早各版脉络见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
