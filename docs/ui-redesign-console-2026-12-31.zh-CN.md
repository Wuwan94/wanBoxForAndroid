# 2026-12-31 管理器 UI 全面重设计：基线、映射、设计方案与批次记录

@author 雾晚

本文是「wanBox Android 管理器 UI 全面重设计」工作词的落地记录：先给出**真实基线**与**新旧页面／功能映射**，再给出**设计令牌、线框、状态机**与**技术栈决定**，最后按批次记录完成范围、测试证据与未验证项。与 [2026-12 前端大改](./ui-redesign-2026-12.zh-CN.md)（token、卡片统一、设置 8 分区与搜索）不同，本次改的是**页面布局、导航与交互层级**。

## 0. 证据口径

| 标注 | 含义 |
|:--|:--|
| **代码现状** | 从源码读出的结构、调用链与状态来源（本文默认口径）。 |
| **模拟器截图** | CI `Verify Android` 在 Android 15 x86_64 模拟器（pixel_7_pro，非 Root、无真实模块，插桩测试注入假模块状态）上由 `MinimalUiTest` / `GlassUiTest` 产出的截图。它们是真实运行的 APK 画面，但**不是 Root 真机**，也不代表模块真实运行。 |
| **未验证** | 没有设备或条件验证的项目，单独列出，不以设计稿或模拟器结果冒充。 |

## 1. 基线（2026-12-31 18:1x CST 核对）

- 远端 `main` = `139be4e712b7db31336b1e62a0705a742fa8b880`（#275 preview.5 回填合并）。本分支 `ui/redesign-console-20261231` 从它切出，工作区干净，未覆盖任何他人改动。
- 最新 Release：`v3.0.23-preview.5`（prerelease，tag/target `524311b1`）；工作词中的 `524311b1` 仅作历史参考，本次以 `139be4e7` 为基线（两者之间只有文档回填）。
- 依赖：Material Components `1.12.0`、AppCompat/Fragment/Navigation 既有版本，**无 Compose**（#273 已移除，`tools/test_compose_tooling_release_contract.py` 锁定不存在）。
- 「改造前」模拟器截图：取自 #275 的 CI run `52927197565` 产物 `audit-test-reports`（`ossReleaseAndroidTest/.../minimal-ui/01-dashboard.webp … 04-settings.webp`），对应提交 `d1bda5f2`（与 `139be4e7` 代码树一致，只差合并提交）。

## 2. 现状盘点（代码现状 + 模拟器截图）

### 2.1 外壳与导航

- `MainActivity` + `layout_main.xml`：`fragment_holder` + 底部 `BottomNavigationView`（**4 栏、unlabeled**：首页／节点／订阅／设置，`bottom_nav_menu.xml`）。
- 其它目的地通过 `displayFragmentWithId` 进入：`nav_route`（规则）、`nav_tools`、`nav_logcat`、`nav_docs`、`nav_about`；它们在设置首页有行入口，底栏高亮回落到「设置」。
- 返回：首页 → `moveTaskToBack`；节点／订阅／设置 → 首页；其余（规则、工具、日志、文档、关于）→ 设置。
- 深链与入口：`TileNavigation`（快捷开关长按 → 节点页／自定义图标）、`sn://subscription`、`clash://`、分享链接 `ACTION_VIEW`、剪贴板导入提示、出站引用确认弹窗（`OutboundReferenceWarningDialog`）、安装器数据恢复弹窗。

### 2.2 页面与功能入口清单

| 页面 | 代码 | 现有功能（需保留） |
|:--|:--|:--|
| 首页 | `DashboardFragment` / `layout_dashboard.xml` | 吉祥物 + 164dp 圆形连接按钮（4 态色）；状态文字／说明；降级时「切换备用节点」；当前节点卡（点击去节点页）；策略组横幅（去策略统计）；路由模式三段（规则／全局／直连，写 `dashboardMode` 并 reload）；连接测试、落地 IP（可刷新、底部面板）、「更新订阅」（全部订阅）；运行卡：上下行速率、累计、在线时长、连接数、内存；顶栏副标题模块版本码。 |
| 节点 | `ConfigurationFragment`（4640 行）/ `layout_group_list.xml` | 分组标签（含「全部」）、搜索、添加（20+ 协议、扫码、剪贴板、文件）、更多菜单（订阅更新、导出、清流量、去重、URL 测试、组测速、清结果、删不可用、隐藏不可用、排序、显示设置）、单/双/多列、节点卡（名称、协议、延迟、选中、编辑、分享、删除）。 |
| 订阅 | `GroupFragment` / `layout_group.xml` | 摘要、全部更新、更新选中、列表（勾选、名称、用户信息、状态、流量、单项更新、更多：分享、导出、停用、清空、删除）、空态；新建分组、策略组入口。 |
| 规则 | `RouteFragment`（从设置进入） | 规则列表、启停、拖动排序、新建、重置、预设、资源管理。 |
| 设置 | `SettingsFragment` / `layout_settings_home.xml` | 搜索；连接（连接与代理、分应用、路由、核心与模块）、网络与规则（DNS、网络、安全、测试）、外观、系统（备份、工具、文档、流量统计、日志、维护、关于）；8 个偏好分区。 |
| 诊断 | 设置 → 核心与模块 / 日志 / 维护、`DiagnosticsExport` | 模块状态、健康检查、诊断导出、日志。 |
| 其它 | `ToolsFragment`、`LogcatFragment`、`DocsFragment`、`AboutFragment`、各 `*SettingsActivity`、`GroupEditorActivity`、`PolicyGroupsActivity`、`StrategyStatsActivity`、`LanSharingActivity`、`ScannerActivity`、`AppManagerActivity` 等 | 全部保留，入口不减。 |

### 2.3 状态来源（首页）

- 服务状态：`SagerConnection` 回调 → `MainActivity.changeState` → `TelemetrySession.serviceState`（`BaseService.State`：Idle/Connecting/Connected/Suspended/Stopping/Stopped）。
- 模块健康：`cbSpeedUpdate` → `TelemetrySession.lastHealth`（`modulePhase`、`moduleHealth`、`moduleError`、`moduleLastReason`、`commFailures`）。读失败时 `commFailures` 递增，`>= RootTunService.FAILURES_BEFORE_UNKNOWN (3)` 视为失联。
- 速率／流量：`lastSpeedStats`，仅已连接时有效；`vmRSSBytes<=0`、`connectionCountOrNull()==null`、`uptimeSeconds<0` 一律显示「—」（`RuntimeTelemetryContractTest` 锁定）。
- 配套：`RootModuleBundle`（configProtocol=2、模块码 ≥ APK 所属 Release），不配套 fail-closed（`module_bundle_mismatch`）。

### 2.4 改造前截图（模拟器，#275 CI）

首页是吉祥物 + 大圆按钮占据首屏上半部，当前节点与模式需要下滑；底栏无文字标签；规则只能从设置二级进入。

## 3. 参考与采纳（仅借鉴思路，未复制代码、图片或图标）

| 参考 | 实际看到的做法（来源） | wanBox 采纳／不采纳 |
|:--|:--|:--|
| sing-box for Android | `DashboardScreen.kt` 按「服务是否运行」决定卡片可用性（Profiles 卡始终可用，其余卡只有运行且有数据才显示）；卡片可成对半宽排布（[源码](https://github.com/SagerNet/sing-box-for-android/blob/dev/app/src/main/java/io/nekohasekai/sfa/compose/screen/dashboard/DashboardScreen.kt)）。 | **采纳**：概览按真实状态决定区块的可用性与占位（不可用显示「—」与原因，而非伪造值）。**不采纳**：VPN 授权流程、Compose 实现与可自定义卡片顺序（wanBox 是 Root 模块 + 瘦管理器）。 |
| NekoBox for Android（仓库已 archived） | `ConfigurationFragment.kt` 用 `TabLayout` + `ViewPager2` 按分组分页；行内集中名称、协议（按协议着色）、延迟／错误与编辑／分享／删除；分组少于 2 个时隐藏标签栏（[源码](https://github.com/MatsuriDayo/NekoBoxForAndroid/blob/main/app/src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt)）。 | **采纳**：行内「名称 → 协议 → 延迟」的信息层次、分组少时收起分组条。**不采纳**：每种协议一个颜色（违背「颜色只给数据/状态」）、`114514` 等占位排序值。 |
| Clash Meta for Android | `ProxyDesign.kt` 分组标签 + 每页独立「测速中」状态，测速进行时隐藏测速按钮并显示进度（[源码](https://github.com/MetaCubeX/ClashMetaForAndroid/blob/main/design/src/main/java/com/github/kr328/clash/design/ProxyDesign.kt)）。 | **采纳**：测速进行中用进度替换按钮、禁止重复提交（节点批次）。**不采纳**：其内核与配置模型。 |

## 4. 技术栈决定：继续 View / Material 1.12，不重新引入 Compose

| 维度 | View / Material（现状） | 按需引入 Compose |
|:--|:--|:--|
| 依赖 | 已有，零新增 | Compose BOM + compiler 插件 + activity-compose；#242 试点实测 |
| 体积 | 0 | #273 移除试点实测 release APK **−391,383 B**（≈382 KB）；重新引入至少付出同量级 |
| 迁移 | 逐页改 XML + Fragment，ID 与契约测试可沿用 | 需要 `ComposeView` 互操作层；现有大量源码契约测试与 `MinimalUiTest`／`GlassUiTest` 以 View 为对象，需重写 |
| 项目决定 | — | 用户 2026-12-31 同意移除 Compose 试点；`tools/test_compose_tooling_release_contract.py` 锁定 |

结论：**继续 View + Material Components 1.12**（含 `NavigationRailView`、`MaterialButtonToggleGroup`、`ChipGroup`），不改 Compose 契约。APK+模块体积门禁 31,457,280 B 不变。

## 5. 设计方向与令牌

方向：**清晰、克制、有技术感的网络控制台**——颜色只给状态与数据，界面骨架保持中性；一个页面一个实心主操作；数字用等宽字体（`@font/jetbrains_mono`）；状态同时用**颜色 + 形状 + 文字**表达（色盲与灰度可读）。不使用渐变、玻璃拟态、装饰性图表或吉祥物占首屏。

### 5.1 颜色（`values/colors_console.xml` + `values-night/colors_console.xml`）

固定语义色，不随「外观主题色」预设变化（状态语义必须稳定）；主题色只用于选中导航等少量强调。

| 令牌 | 浅色 | 深色 | 用途 |
|:--|:--|:--|:--|
| `wb_status_running` | `#1E6B45` | `#7CD8A6` | 运行中文字／图形 |
| `wb_status_busy` | `#7A5200` | `#F0C674` | 启动中／停止中 |
| `wb_status_stopped` | `#5B5F66` | `#B9BDC4` | 已停止／未知 |
| `wb_status_error` | `#A8221B` | `#FF9C92` | 异常、失联、不配套 |
| `wb_status_*_container` | 对应浅底 | 对应深底 | 状态带背景 |
| `wb_action_primary` / `_on` | `#1C1D1F` / `#FFFFFF` | `#ECEDEF` / `#141516` | 「连接」等唯一实心主操作 |
| `wb_action_neutral` / `_on` | `#E9EAEC` / `#1C1D1F` | `#2C2D30` / `#ECEDEF` | 「断开」、忙碌态 |
| `wb_action_error` / `_on` | `#A8221B` / `#FFFFFF` | `#FF9C92` / `#3A0703` | 「重试」 |

对比度由 JVM 测试 `ConsoleTokenContrastTest` 逐对计算（WCAG 2.x 公式）：状态文字对浅底 `#FFFFFF`/`#FFF8F5`/状态浅底、深底 `#000000`/`#1B1514`/`#231C1B`/状态深底均 ≥ 4.5:1；按钮文字对按钮底 ≥ 4.5:1。

### 5.2 尺寸、排版、形状

| 令牌 | 值 | 说明 |
|:--|:--|:--|
| 间距 | 4 / 8 / 12 / 16 / 24 dp（沿用 `space_*`） | 页边 16dp |
| 触控 | ≥ 48dp（`ui_touch_target`）；主操作 56dp | 导航项、行、按钮 |
| 圆角 | 卡片 16dp、控件 12dp、状态点 = 圆 | 与既有 `corner_*` 一致，不再新增第三档 |
| 字阶 | 12 / 14 / 16 / 22 sp | Caption、Body、Section、状态标题；数字等宽 |
| 边线 | 1dp `minimal_line` | 不叠加阴影 |
| 动效 | 状态切换 150ms 淡入；主操作按压 0.97 回弹 | 系统关闭动画时跟随（`ANIMATOR_DURATION_SCALE`） |

### 5.3 状态形状

| 状态 | 形状 | 文字 |
|:--|:--|:--|
| 运行中 | 实心圆 | 已连接 + 时长 |
| 启动中／停止中 | 半实心圆 + 环形进度 | 连接中…／停止中… |
| 已停止／暂停 | 空心圆 | 未连接／已暂停 |
| 异常／失联／不配套／未授权／未安装 | 三角感叹号 | 具体原因 + 可执行建议 |

## 6. 新旧页面与功能映射

| 旧 | 新 | 说明 |
|:--|:--|:--|
| 底栏 4 栏无标签（首页／节点／订阅／设置） | 底栏 **5 栏带标签**：概览／节点／订阅／规则／设置；宽度 ≥ 600dp 改为左侧 `NavigationRailView` | 规则从设置二级提升为一级；单手可达；文字标签提升可发现性与读屏。 |
| 设置首页「路由」行 → `RouteFragment` | 仍保留该行，点按切到「规则」栏 | 入口不减，返回语义统一。 |
| 工具／日志／文档／关于（设置下） | 不变，仍在设置下，返回到设置 | 低频高级功能。 |
| 首页吉祥物 + 164dp 圆按钮 | **状态带**（形状+文字+原因）+ **56dp 全宽主操作** | 首屏同时看到状态、主操作、当前节点与模式；吉祥物 4 个矢量与 `mascot_*` 颜色随之删除（仅首页使用）。 |
| 首页「当前节点」卡 + 策略组横幅 | 「当前节点」区（名称、分组·协议·「上次测速 N ms / 上次测速失败」）+ 横幅 + 路由模式（三段等宽） | 旧首页把上次测速的 `N ms` 直接当节点信息显示，现明确标注为历史值。 |
| 首页「连接检查」卡 | 保留（连接测试、落地 IP、更新订阅） | 行为不变。 |
| 首页运行卡 | 「运行」分隔条：速率／累计 + 时长·连接·内存 | 未知值显示「—」。 |
| 节点页标签 + 双列卡片（默认） | 分组条（保留）+ **默认单列密集平铺行**（无描边、1dp 分隔线、贴边）；多列卡片仍可在「显示设置」选择 | 只改未设置过的默认值（`groupLayoutMode` 默认 1→0），用户已选的列数不变；搜索、排序、筛选、编辑、测速、多选批量、长名称全文保留。 |
| 节点点按即标成「已选择」（乐观） | **「切换中…（尚未确认）」**（忙碌形状）→ 模块确认后才变选中；未确认／失败显示 **「切换失败 · 已保留原节点」**（三角形状），原节点保持选中 | 数据来自 `ProfileSelection` 串行通道的 `onSettled`，见 §8.1。 |
| 节点行「28 ms」「0 ms」 | **「上次测速 28 ms」「上次测速失败：原因」**；`ping=0` 不再显示「0 ms」 | 数据库存测速结果与时间戳 `lastTestedAt`（Room 11→12，见批次 6b），一律标为历史值。 |
| 订阅页：名称 + 节点数·更新时间 | 同一行再加**上次更新结果**：更新中／「上次更新失败：原因 · 已保留现有 N 个节点」／「部分失败：N 个节点未更新（原因）」；成功不加行 | 数据来自已持久化的 `SubscriptionUpdateHistory`（只有时间、计数与分类码，不含 URL／凭据／异常原文），随列表 reload 一次读出；整体失败时更新器不提交节点（`GroupUpdater` 未改动）。 |
| 分组设置「订阅链接」摘要显示原文 | 摘要**默认掩码**为 `协议://主机/•••`（去掉用户信息、路径、查询、片段）；点开编辑框仍为原文 | 分享、复制、删除的授权与确认语义不变。 |
| 规则页：顶部文档提示卡 + 规则卡 | 页头改为**规则数 · 已启用**、「自上而下匹配，先命中先生效」、**生效时机**（已连接自动重载，未连接下次连接生效），原文档提示与点按打开文档保留；每行加等宽**优先级 #N**，停用行降为 60% 不透明；顶栏新增**本地搜索**（名称／匹配内容／出站） | 搜索只过滤显示，过滤中**禁止拖拽与滑动删除**（避免在部分列表上改写全局顺序）；规则类型、顺序、匹配语义与 `SagerNet.restartService()` 生效路径不变。 |
| 设置首页：搜索 + 4 组入口；诊断散在「核心与模块／日志／维护」 | 搜索与 4 组 17 个入口**原样保留**（`SettingsHierarchyContractTest` 锁定顺序）；顶部新增**诊断分层卡**：Root／模块协议与版本／服务／配置各一行（形状 + 文字 + 颜色），读不到即「未知（模块尚未上报）」；点按进入「核心与模块」（健康检查、诊断导出所在） | 与概览同源：`TelemetrySession` 服务状态 + 模块健康上报 + `RootModuleClient.moduleVersionFlow`；错误只渲染模块稳定码（`RootModuleErrors.message`），不显示原文；页面可见时每 2s 纯内存重绘，不触发模块调用。 |

## 7. 线框（文字版，非实机截图）

```text
概览（窄屏）                         节点（批次 3 目标）
┌──────────────────────────────┐    ┌──────────────────────────────┐
│ wanBox            模块 2060  │    │ 节点   [搜索] [+] [⋮]         │
├──────────────────────────────┤    │ (全部)(订阅A)(订阅B) …  ← 分组条│
│ ● 已连接            01:12:09 │    │ ● 日本 01   SS   28ms(上次)  ⋮ │
│ 模块运行正常                  │    │ ○ 香港 02   VLESS 失败       ⋮ │
│ [        断开连接         ]  │    │ ○ 台湾 03   Trojan  —        ⋮ │
├──────────────────────────────┤    │ …（单行密集，可多选）          │
│ 当前节点                      │    └──────────────────────────────┘
│ 日本 01                     › │
│ 订阅 A · Shadowsocks · 上次 28ms│   订阅（批次 4 目标）
│ [规则][全局][直连]            │    ┌──────────────────────────────┐
├──────────────────────────────┤    │ 订阅 A        10 分钟前更新 ⟳ │
│ 运行                          │    │ 12 节点 · 剩余 8.1 GB · 到期 … │
│ ↑ 1.2 MB/s │ ↓ 8.4 MB/s      │    │ 订阅 B   更新失败（保留旧数据）│
│ 时长 · 连接 · 内存            │    └──────────────────────────────┘
├──────────────────────────────┤
│ 连接检查  HTTPS 132ms         │
│ [连接测试] [更新订阅]          │
├──────────────────────────────┤
│ 概览  节点  订阅  规则  设置   │ ← 带标签底栏；≥600dp 为左侧导航轨
└──────────────────────────────┘
```

## 8. 概览状态机（模块确认为准）

纯函数 `OverviewStatus.resolve(input)`（`ui/OverviewStatus.kt`，JVM 测试 `OverviewStatusTest`）把**服务状态 + 模块健康 + 模块错误码**归约为一个展示状态与一个主操作，`DashboardFragment` 只负责渲染：

| 条件（优先级自上而下） | 展示 | 主操作 |
|:--|:--|:--|
| `commFailures ≥ 3` | 模块失联（error） | 重试启动（若服务仍在运行则为断开） |
| 错误码 `root_required` | 未授权 Root（error） | 重试 |
| 错误码 `module_disabled_or_missing` | 模块未安装或已停用（error） | 重试 |
| 错误码 `module_bundle_mismatch` / `module_protocol_mismatch` / `package_*` | 版本不配套（error） | 重试（提示成套更新） |
| 阶段 `failed`/`cleanup_required` 且服务未运行 | 异常（error，显示脱敏原因） | 重试 |
| Connected 且 `moduleHealth=degraded` | 降级（error，显示「切换备用节点」） | 断开 |
| Suspended | 已暂停（stopped） | 恢复 |
| Connecting | 连接中（busy） | 禁用 |
| Stopping | 停止中（busy） | 禁用 |
| Connected | 已连接（running） | 断开 |
| Idle / Stopped | 未连接（stopped） | 连接 |

- 「恢复」：`commFailures` 回到 0 且模块重新上报后，下一个 1s 渲染周期自动回到真实状态，无需用户操作。
- 防重复提交：`PrimaryActionGuard` 在点按后 5s 内或状态未变化前忽略重复点按；**状态一变化立即解锁**，5s 后也解锁，避免无法恢复的假忙碌（`PrimaryActionGuardTest`）。

### 8.1 节点切换状态（批次 3）

`ProfileSelection`（串行、CONFLATED 通道）新增只读 `pendingId` 与 `onSettled(id, ok)`：**只有最新意图**结束时回调，被更新点按取代的请求不发布结果。`SagerNet.profileSwitchState: StateFlow<ProfileSwitchState>` 在 `onRequest` 发 `Switching(target)`，在 `onSettled` 用纯函数 `NodeRowState.settle(target, ok, DataStore.selectedProxy)` 归约：`ok` 且已持久化为目标 → `Idle`；否则 `Failed(target, kept)`。节点行用 `NodeRowState.mark(...)` 渲染：

| 条件 | 标记 | 形状／文字 |
|:--|:--|:--|
| 切换意图目标 = 本行 | SWITCHING | 忙碌形状 + 「正在切换…（尚未确认）」 |
| 失败目标 = 本行且本行不是已确认选择 | SWITCH_FAILED | 三角形状 + 「切换失败 · 已保留原节点」 |
| 已确认选择 且 模块运行中且 currentProfile=本行 | ACTIVE | 勾选 + 读屏「已连接」 |
| 已确认选择 | SELECTED | 勾选 + 读屏「已选择」 |

多选模式仍按勾选集合渲染；TV 上「再次点按当前节点 = 启停」不变。JVM 测试：`NodeRowStateTest`、`ProfileSelectionTest.onlyLatestIntentSettlesAndReportsModuleOutcome`。

## 9. 批次与完成范围

| 批次 | 内容 | 状态 |
|:--|:--|:--|
| 0 | 本文：基线、盘点、映射、参考、技术栈决定、令牌、线框、状态机 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 1 | 令牌（`colors_console.xml`、状态形状图标）+ 外壳导航（5 栏带标签、≥600dp 导航轨、`MainNavigation` 映射与返回语义） | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 2 | 概览重排（状态带 + 全宽主操作 + 当前节点/模式 + 运行条 + 连接检查）、`OverviewStatus` / `PrimaryActionGuard`、渲染预览测试 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 3 | 节点：默认单列密集行 + 切换中／失败保留原节点 + 「上次测速」标注；分组条、搜索、排序、筛选、编辑、测速、多选沿用 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 4 | 订阅：行内上次更新结果（更新中／失败保留旧节点／部分失败）、订阅链接摘要掩码；新增 `SubscriptionRowStatus`／`SubscriptionLinkMask` 纯函数与 JVM 测试，MinimalUiTest 注入失败记录并断言 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 5 | 规则：页头摘要与生效时机、优先级序号、本地搜索（过滤中禁改顺序）；`RuleListView` 纯函数与 JVM 测试，MinimalUiTest 断言页头与 #1 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 6 | 设置首页诊断分层卡（`DiagnosticsSummary` 纯函数 + `DiagnosticsCardBinder`，JVM 测试 5 例）；设置分组与入口不变 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 6b | 节点测速时间戳 `lastTestedAt`（Room 11→12 显式幂等迁移，`schemas/12.json`；已授权的唯一数据层改动）：节点行／概览区分「上次测速」与「已过期」（>30 分钟或时间未知）；不进 Kryo／备份、不参与 `UrlTestCache` 指纹；JVM + 插桩 `MigrationTestHelper` 11→12 测试 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 7 | 弹窗与表单：`DangerConfirm` 统一危险操作（标题写对象、正文写后果与能否撤销、确认按钮为具体动词并着错误色），修「重置规则」误用「清空分组」文案；`GroupEditorActivity`／`StunActivity` 输入法避让（`resolveBottomAvoidance`）；校验失败聚焦首个错误字段。草稿与进程重建沿用既有机制（`onSaveInstanceState`／`profileCacheStore`），本批未改 | 已合入 PR #276（v3.0.23-preview.6 已发布） |
| 收尾 | CI 修复：弹窗关闭竞态（等待弹窗窗口移除）、`OverviewRenderTest` 仅调试通道、11→12 JVM 测试按 Room 2.7 可空列口径；**产品缺陷**：主题切换重建 Activity 后分组 `ViewPager2` 停在两页之间（约 448px，当前页菜单按钮被推出屏幕）——关闭分组页内部 `RecyclerView` 条目动画，并在滚动空闲与每次重载后 `realignGroupPager()` 贴齐当前页 | 已合入 PR #276（v3.0.23-preview.6 已发布） |

验证结果（CI run、体积）见对应草稿 PR 正文；本文不复写会过期的数值。

## 10. 未验证与边界

- **未验证（明确）**：Root 真机上的启动、切换、回滚、管理器被杀后恢复、保留数据升级与回退；平板／折叠屏真机上的导航轨；TalkBack 实机朗读。
- 模拟器截图来自非 Root 环境与插桩假模块状态，只证明布局渲染与交互接线，不证明模块行为。
- 启动前就失败的错误（例如完全没有 Root 时 `SagerNet.reportModuleError` 走 Toast）目前**不会**持久进入概览状态带；概览只依据模块健康上报中的错误码。是否增加「最近一次启动失败」的持久来源需要跨进程状态，留待后续批次单独决定。
