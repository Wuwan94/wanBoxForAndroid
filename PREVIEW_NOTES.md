# v3.0.23-preview.6 发行说明

**状态：已发布的稳定性预览版。** 本说明已随发布证据更新，发布资产、签名与校验和以精确提交上的候选构建和 [GitHub Release v3.0.23-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.6) 回读为准。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.6` / `PRE_VERSION_CODE=2061`，派生 APK `versionCode=10311`、Root 模块码 `2061`；严格高于已发布预览 `v3.0.23-preview.5`（APK `10305` / 模块 `2060`）与正式版 `v3.0.22`（APK `10275` / 模块 `2055`），满足 `tools/version_code.py --published-floor` 的 APK 与模块码双严格递增。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.7`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `1914b7044e237153661c19205a4f9f9fc525354d`，补丁 `sing-box-beta7-wanbox-compat.patch`），与 `v3.0.23-preview.5` 相同，本版不换内核；`with_netbird` 与 tor 均保留。
- 本版性质：管理器 UI 全面重设计（[PR #276](https://github.com/Wuwan94/wanBoxForAndroid/pull/276)，「清晰、克制、有技术感的网络控制台」），继续使用 View + Material Components，不引入 Compose、不新增依赖。
- 导航：底栏改为 5 栏带标签——概览／节点／订阅／规则／设置；屏宽 ≥600dp 时改为左侧导航轨；深链、快捷开关与通知入口保留。
- 概览：状态带（形状 + 颜色 + 文字 + 原因，覆盖未授权／未安装／不配套／失联／异常／降级／暂停／连接中／停止中／已连接／未连接）+ 56dp 全宽主操作（防重复提交）+ 当前节点与模式 + 运行条 + 连接检查；读不到的数据显示「—」与原因，不伪造流量或延迟。
- 节点：默认单列密集行（只改未设置过的默认值）；切换节点显示「正在切换…」，以模块确认为准，失败时提示「切换失败 · 已保留原节点」；测速显示「上次测速 N ms」，超过 30 分钟或时间未知标「已过期」。
- 订阅：行内显示上次更新结果（更新中／失败保留现有节点／部分失败）；订阅链接摘要默认掩码。
- 规则：页头显示规则数、已启用数、匹配顺序与生效时机；优先级序号；本地搜索（过滤中禁止拖拽与滑删）。规则类型、顺序与匹配语义不变。
- 设置与诊断：入口与顺序原样保留，顶部新增诊断分层卡（Root／模块协议与版本／服务／配置，读不到即「未知」）。
- 危险操作确认：`DangerConfirm` 统一文案——标题写对象、正文写后果、范围与能否撤销，确认按钮使用具体动词；修正「重置规则」误显「清空分组」。输入法避让与首个错误字段聚焦。
- 数据库：Room 11→12，`ProxyEntity` 新增可空列 `lastTestedAt`（显式幂等迁移，无破坏性回退）；不进入 Kryo／备份，不参与测速缓存指纹。**无降级迁移**：回退到 preview.5 及更早版本前请先导出备份并清除数据后再安装旧版。
- 缺陷修复：主题切换重建 Activity 后，节点分组页可能停在两页之间、菜单按钮被推出屏幕（`ViewPager2` 内部动画与 `setCurrentItem` 竞争）；现关闭分组页内部条目动画并在空闲时贴齐。
- 发布流程：预览发布及文档回填核验完成后，旧预览 Release 与 tag 只经仓库单独的清理门控处理；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：本版不换内核、模块配置协议不变；回退时请成套安装目标版本的 APK 与模块，不要跨版本混用，并注意上方数据库不可降级的说明。
- 验证边界：Root 真机、平板、TalkBack 与性能均未验证；截图仅来自 CI 模拟器（非 Root、假模块状态）；Kotlin/JVM 与插桩测试以 CI 为准。

---

## 历史归档

### v3.0.23-preview.5 已发布说明

`v3.0.23-preview.5`（2026-12-31 15:53 CST 发布，tag `524311b1`，APK `10305` / 模块 `2060`）：死代码清理预览，内核不变（官方 sing-box `v1.15.0-beta.7`）——体积账本与 CI 测试标签对齐（PR #267）、App 侧与核心侧零引用代码删除（PR #270 / #271）、删除未接线的 `ChainDisplayHelper`（PR #272）、移除 Compose 试点（PR #273），以及 preview.4 回填 PR #266。资产 APK 6,458,617 B + 普通 Root 模块 22,113,791 B = 28,572,408 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.23-preview.4 已发布说明

`v3.0.23-preview.4`（2026-12-30 20:16 CST 发布，tag `e6b23f21`，APK `10299` / 模块 `2059`）：内核由 `v1.15.0-beta.6` 升级到官方 sing-box `v1.15.0-beta.7`（PR #260），接入 DNS 规则项 `ip_match_ptr`（PR #261）与 NetBird endpoint / DNS transport（PR #262，`with_netbird`，仅 `setup_key`），Root 主路径 DNS 凭据失败提示（PR #258），geo 资产钉版升到 `20261230035147`（PR #263），以及回填与工具修正 PR #257 / #259 / #264。资产 APK 6,852,410 B + 普通 Root 模块 22,114,833 B = 28,967,243 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.23-preview.3 已发布说明

`v3.0.23-preview.3`（2026-12-30 03:09 CST 发布，tag `1aee11c2`，APK `10293` / 模块 `2058`）：preview.2 复审修复 PR #254（DNS 地址含 userinfo 时失败关闭并脱敏提示、旧明文 HTTP DNS 回退提示按槽位观察与 HMAC 指纹去重、「更多」子菜单在输入法收起前不再同步打开、弹窗测试共享截止时间）；内核官方 `v1.15.0-beta.6`。资产 APK 6,850,463 B + 普通 Root 模块 20,663,044 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.23-preview.2 已发布说明

`v3.0.23-preview.2`（2026-12-29 02:03 CST 发布，tag `61bda66f`，APK `10287` / 模块 `2057`）：preview.1 复审修复 PR #247/#248/#249（ui-tooling-preview 仅 debug、明文 DNS 回退提示去重与 userinfo 端口误判、降级旧模块版本码滞留、TUN 回退提示不变量契约）与依赖对齐/升级 PR #250/#251（coroutines 1.9.0、core-ktx 1.19.0、fragment 1.9.2、appcompat 1.8.0、navigation 2.9.8、preference 1.2.1、work 2.12.0）；内核官方 `v1.15.0-beta.6`。资产 APK 6,846,719 B + 普通 Root 模块 20,663,041 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.23-preview.1 已发布说明

`v3.0.23-preview.1`（2026-12-28 19:11 CST 发布，tag `64000127`，APK `10281` / 模块 `2056`）：正式版 `v3.0.22` 之后的首个预览，收录 v3.0.22 复审修复 PR #238–#241（libcore 初始化目录栈与 UI 测试稳定性、AnyTLS `client_metadata` 导入/持久化/生成、文档链接与回退提示、旧明文 HTTP DNS 安全回退与 LAN link-local 路由）以及 PR #242（MTU ComposeView 最小试点）、PR #243（Gradle 9.6.1 / AGP 9.5.3 / Kotlin 2.5.0 / Compose BOM 2026.12.00）；内核官方 `v1.15.0-beta.6`。资产 APK 6,819,563 B + 普通 Root 模块 20,663,034 B，低于 30 MiB 硬门禁。Root 真机未测。

### v3.0.22-preview.9 已发布说明

`v3.0.22-preview.9`（2026-12-25 18:21 CST 发布，tag `09792680`，APK `10274` / 模块 `2053`）：针对 preview.8 复审结论的修复预览（PR #230）——诊断包导出改用 `renameat2(RENAME_NOREPLACE)` 原子落位（不支持时 `O_EXCL` 回退），修复公共 Download 目录导出失败；APK ↔ Root 模块成套校验（`configProtocol=2` + `moduleVersionCode`），不配套 fail-closed；偏好事务 `endTransaction()` 异常时只回滚一次；应用内回退目标改为正式版 `v3.0.19`。内核由 `v1.15.0-beta.5` 升到官方 `v1.15.0-beta.6`（PR #231，pin `ad93cbc1`，兼容补丁重建为 `sing-box-beta6-wanbox-compat.patch`）。资产 APK 6,682,118 B + 普通 Root 模块 20,657,987 B = 27,340,105 B（26.07 MiB）：低于 30 MiB 硬门禁，**未达成** ≤26 MiB 目标。其后的复审修复 PR #235（`configProtocol` 缺省补 2、构建可追溯 `build` 段、诊断导出稳定错误码、目录 fsync 兼容 FUSE 等）未单独发预览，直接进入正式版 `v3.0.22`。Root 真机未测。


### v3.0.22-preview.8 已发布说明

`v3.0.22-preview.8`（2026-12-25 发布，tag `d37ff842`，APK `10268` / 模块 `2052`）：sing-box 上游全量跟进到 `v1.15.0-beta.5`（PR #221–#227），TUN 迁移到 sing-box 1.15 新 Go 协议栈（生成配置省略 `stack`），schema 对齐 beta.5、Go 1.27.5，并收录 preview.7 剩余修复（PR #219）与 D1/D3/D4 拍板项（PR #220）。资产 APK 6,680,843 B + 普通 Root 模块 20,657,387 B = 27,338,230 B（26.07 MiB）：低于 30 MiB 硬门禁，但**未达成** ≤26 MiB 目标。复审发现其模块码沿用 preview.6 的 `2052`、诊断包导出在公共 Download 目录失败等问题，由 v3.0.22-preview.9 候选修复。

### v3.0.22-preview.6 已发布说明

`v3.0.22-preview.6`（2026-12-22 发布，APK `10266` / 模块 `2052`）：精简清理（PR #209–#213），删除零引用资源、死代码、旧草稿与两个未使用依赖；内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.5 已发布说明

`v3.0.22-preview.5`（2026-12-22 发布，APK `10265` / 模块 `2052`）：前端大改版（PR #203 / #205 / #206），sing-box 内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.4 已发布说明

`v3.0.22-preview.4`（2026-12-21 发布，APK `10264` / 模块 `2052`）：sing-box 内核升级到 `v1.15.0-beta.4`（PR #201）。

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](docs/current-version.zh-CN.md)与[CHANGELOG](CHANGELOG.md)。
