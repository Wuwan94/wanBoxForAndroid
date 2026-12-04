# v3.0.21-preview.4 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.3)。

本版收录 `v3.0.21-preview.3` 之后合入 `main` 的 [PR #154](https://github.com/Wuwan94/wanBoxForAndroid/pull/154)、[#155](https://github.com/Wuwan94/wanBoxForAndroid/pull/155)、[#156](https://github.com/Wuwan94/wanBoxForAndroid/pull/156) 与 [#157](https://github.com/Wuwan94/wanBoxForAndroid/pull/157)，即基于 OwnBox `v26.12.1` 的上游对标移植。内核不变（`SINGBOX_VERSION=v1.15.0-alpha.16`）。

### 【签名：Release APK v1+v2+v3 三重签名】

- [PR #154](https://github.com/Wuwan94/wanBoxForAndroid/pull/154)（合并提交 `73cc30a2a032bcec6f1c872e91dbae84b513ec05`）：`release` 签名配置显式启用 v1、v2、v3 三重签名；补静态断言防止回退成仅 v2 签名。本项目 `minSdk=31`，v2 / v3 已覆盖全部支持的系统，v1 对本项目支持的设备没有安装兼容性收益，保留它只使 APK 增大约 91 KB；是否保留 v1 由仓库维护者决定。签名块由 `tools/verify_preview_candidate.py` 对成品 APK 断言 v1/v2/v3 三块均存在且为 true、证书唯一且与发布证据一致（该断言自本次复审起加入）；此前 PR #154 的 CI 只在 `3.0.19` 命名的包上跑过 `apksigner`，未对本预览 APK 实测。

### 【策略组：切换状态串台与落地 IP 旧出口修复】

- [PR #155](https://github.com/Wuwan94/wanBoxForAndroid/pull/155)（合并提交 `4ba642a8b1a34cc744c51b679d9b34d71555c542`）：切换策略组时按当前实际选中的策略组同步读取实时状态与承载节点，不再沿用启动时的首个策略组标识；切换承载节点或手动刷新落地 IP 时同步清理旧落地 IP 缓存、重置退避状态并隔离复用的旧长连接，点击新卡片但后台切换未完成前拦截抢跑查询；热切换未生效时回退重建连接；切回普通单节点时隐藏策略组状态横幅。Android 侧与 Root 模块侧均已补齐对应回归测试。

### 【稳定性：防假死、8 秒首包看门狗与大流量防断流】

- [PR #156](https://github.com/Wuwan94/wanBoxForAndroid/pull/156)（合并提交 `3990e71cd1609050bcf4d070504d89d0d638daa0`）：统一跟踪「发出请求但无响应」的假死连接，请求超 8 秒无回包也未断开时触发后台探活，真挂则切走并重置远程 DNS 解析连接池、目标站慢则不误切（普通单节点同样覆盖）；亮屏唤醒与偶发告警只验活、不抢跑换线，当前节点健康时不提前按延迟对比切走、不打乱检查间隔；持续大流量期间感知双向流量，不因并发取消慢连接、短暂未收首包或长耗时上传误判假死，定时巡检撞上大流量且节点健康时暂缓纯延迟优选切换；正在使用的节点偶发探测超时先复测确认，切走后须经冷静期并连续通过 2 次稳定探测才允许切回（备用节点挂掉时零等待应急切回）；识别同网卡换 IP 并平滑重置连接池，识别 5G 同前缀临时隐私 IPv6 轮换不触发多余重置与重测；息屏超过 30 秒亮屏或退出深度休眠时带 30 秒防抖，先快速复检当前节点与前几个常用备用节点，头部全不通再兜底全组。

### 【体验：订阅更新仅代理与实时流量统计】

- [PR #157](https://github.com/Wuwan94/wanBoxForAndroid/pull/157)（合并提交 `324984e375591b855a2abe7a8d6b7ecd11d886c3`）：订阅更新连接方式默认「仅通过代理」，直连（含代理失败回退直连）须用户主动选择，并在设置中明确提示真实 IP 暴露风险；无需开启仪表板即可查看代理/直连实时上下行网速曲线（`1m / 2m / 5m / 10m` 窗口、平滑曲线、单线显隐、节点切换标记）及 CPU / 核心内存 / 活跃连接数；下方提供「本次会话 / 今日 / 近 7 天 / 近 30 天 / 累计」概览与按日期、按节点、按应用的明细，跨会话总量落盘保留。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.21-preview.4` / `PRE_VERSION_CODE=2049`，由 `tools/version_code.py` 派生 APK `versionCode=10249`、Root 模块码 `2049`；APK 高于已发布预览 `v3.0.21-preview.3` 的 `10248` 与正式版 `v3.0.19` 的 `10220`，可直接覆盖升级；模块码与 preview.1 / .2 / .3 相同。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到 `v3.0.19` 或更早预览时 APK 版本码更低，请先备份再卸载重装。回退本次合入内容可 `git revert` 对应合并提交（#154 `73cc30a2`、#155 `4ba642a8`、#156 `3990e71c`、#157 `324984e3`），升版提交回退后须重新走候选构建流程。
- **验证范围**：四 PR 的 `Verify Android Build` 与 `Verify Core` 在各自 head 上均全绿（#154 Android run `47151337158`、Core run `47151474400`；#155 Android run `47157438907`、Core run `47162826016`；#156 Android run `47179348825`、Core run `47183515098`；#157 Android run `47186501830`、Core run `47186600679`）；本地 Python、Root Go、WebUI 与 Kotlin/JUnit 定向测试均通过。本版二进制由升版提交门禁与 `Preview Build` 覆盖。
- **未实机验收**：本机未完成 Root 真机验证；策略组热切换、首包看门狗切走、订阅仅代理真实路由、流量统计落盘等场景均未真机验收；Root 真机矩阵（Magisk / KernelSU / APatch）与真实 mTLS 端到端联网仍未实测，本版不宣称这些场景已通过。

---

## 历史归档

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
