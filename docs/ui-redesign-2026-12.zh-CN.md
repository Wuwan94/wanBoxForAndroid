# 2026-12 前端大改（设计系统 / 设置 IA / 页面打磨）

@author 雾晚

本文记录 2026-12-21 完成的三个阶段前端改造：**设计系统底座 → 设置页 IA 重组 → 主页面视觉升级 + 设置搜索 + 国际化收尾**。三个阶段各自一个可独立验收的 PR，按 Phase 1 → 2 → 3 叠放（Phase 2 / Phase 3 的 base 是上一阶段分支，上一阶段合并后即可改为 `main`）。

## 范围与不做项

- 只改 UI 层：布局、样式、颜色、图标、文案、设置页结构、设置页本地搜索。
- 未改：业务逻辑、65 个 preference key 集合、DataStore、ConfigBuilder、协议与订阅解析、Root 模块、版本号（`nb4a.properties` 未动）、签名与发布流程；未新增任何依赖。
- 工作词 §10 的四项未拍板事项一律未做：主题预设收敛、底栏文字标签、恢复 WebUI 入口、改变默认主题。
- 底栏保持 `unlabeled`、4 栏、`ic_minimal_home/layers/subscription/settings` 与现有高度结构，仅统一选中态（Phase 1 已完成）。

## Phase 1：设计系统底座

分支 `ui/redesign-phase1-tokens`（base `6eb0198`），PR #203，32 文件 +640/−286。

| 内容 | 落地 |
|---|---|
| 语义色 | `wb_success` / `wb_warning` / `wb_error`（随日夜解析） |
| 字体层级 | `TextAppearance.WanBox.{Display,Title,Section,RowTitle,RowSummary,Body,Caption,Numeric}`，旧 `TextAppearance.WanBox.Minimal.*` 保留兼容 |
| 卡片 | `Widget.WanBox.Card`（0dp 高度 / 1dp 描边 / 16dp 圆角），`Widget.WanBox.Minimal.{Card,DashboardCard,GroupedCard}` 为等价别名 |
| 按钮 | `Widget.WanBox.Button.{Primary,Tonal,Outlined,Secondary,Text,Action}`，最小高度 48dp、`textAllCaps=false`、12dp 圆角 |
| Preference | `ThemeOverlay.WanBox.Preference`、`preference_wanbox_row{,_inner}.xml` / `dropdown` / `category`，30 个 preference 补线性图标并按语义着色 |
| 页面 | 14 个布局仅做视觉刷新（about / backup / dashboard / group / group_item / network / profile / profile_list / settings_home 等） |

设置行卡片采用**降级方案**：每个分组内每一行是一张 16dp 圆角 + 1dp 描边卡片（行间距 8dp、页边距 16dp），而不是单卡片 `ItemDecoration`——本机无模拟器，无法验证裁剪与点击态，PR 描述中已说明。

## Phase 2：设置页 IA 重组

分支 `ui/redesign-phase2-settings-ia`（base = Phase 1 分支），PR #205，18 文件 +1778/−662。

- 设置首页改为 4 张带标题卡片 + 底部版本号，17 个 `settings_*` id 顺序由 `SettingsHierarchyContractTest` 锁定。
- `SettingsSections.kt` 重写为 8 个 section / 65 个 key 唯一归属（10+0+8+20+9+5+9+4），`applySection` 的 order 规范化为 `orderBase = groupIndex*1000`（标题 `orderBase`，叶子 `orderBase+10+keyIndex`）；core 页 3 组动态行使用 10000 / 20000 / 30000。
- 三处缺陷修复：`NetworkRulesActivity` 注册进 Manifest 并自带 `MaterialToolbar`；删除 `DocsFragment` 中过时的 YACD / Clash API 整节；`speedTest*` 去掉 `requiresCore`。
- 中英各新增 51 条字符串。

## Phase 3：主页面视觉升级、设置搜索、i18n 收尾、无障碍与文档

分支 `ui/redesign-phase3-pages-polish`（base = Phase 2 分支）。

### P3.1 主页面逐页视觉刷新

- `layout_route_item.xml`、`layout_apps_item.xml` 换用 `Widget.WanBox.Card`，文字改 `TextAppearance.WanBox.RowTitle` / `RowSummary`，路由错误行改语义色 `wb_error`。
- `layout_apps.xml`、`layout_custom_icon.xml`、`layout_docs.xml`、`activity_lan_sharing.xml`、`activity_strategy_stats.xml` 的卡片与按钮统一到 WanBox 样式；自定义图标页 3 个按钮改 `Widget.WanBox.Ui.PrimaryButton` / `SecondaryButton`。
- `layout_logcat.xml`：裸 `TextView` 改为卡片 + 等宽字体 + 12sp，id 与滚动行为不变。
- `activity_node_select_dialog.xml`：关闭按钮触控目标 30dp → 48dp。
- 未改任何 id、点击回调与业务逻辑。

### P3.2 设置页本地搜索

- 新增纯 Kotlin `SettingsSearchIndex`（仅依赖 `R`）：16 个首页行 + 65 个偏好项 + 6 个 core 动作，大小写不敏感子串匹配 key / keywords / 标题 / 摘要 / 分组标题，标题命中优先排序；`KEYWORDS` 提供中英别名（约 89 个 key）。
- `layout_settings_home.xml` 顶部新增搜索框（`home_search_input`，**不使用 `settings_` 前缀**以避开 17 个 id 顺序契约）+ 结果列表 `home_search_results` + 空态 `home_search_empty`。
- `SettingsFragment` 新增 `ARG_SCROLL_KEY` 与 `forSection(section, scrollToKey)`；`SettingsPreferenceFragment` 新增 `scrollToPreferenceKey()`：递归展开 `ExpandablePreferenceCategory` 祖先 → `PreferenceGroupAdapter.getPreferenceAdapterPosition` → `scrollToPosition` → 短暂高亮（1200ms 后还原）。
- 新增 `SettingsSearchIndexTest`（JVM，9 个测试）：条目数量与 id 唯一、65 条与 XML 的 title/summary/owner 逐条比对、首页 16 个 id 比对、中英命中、key 大小写不敏感、别名、无结果/空查询、路径面包屑、标题命中优先。

### P3.3 文案与国际化收尾

- `values/minimal.xml` 的 40 个纯中文 `minimal_*` 字符串迁出：英文进 `values/strings.xml`，中文原文进 `values-zh-rCN/strings.xml`；该文件现在只保留 style。
- 默认 `values/strings.xml` 中 21 条中文值改英文并在 zh 补中文（`service_state_*`、`tab_*`、`node_*`、`per_app_proxy*`）。默认目录现仅剩 7 条双语 `docs_*_keywords`（搜索关键词，故意保留）与 `arrays.xml` 的语言名（按惯例保留原文）。
- Kotlin 界面硬编码文案资源化：`DashboardFragment`（订阅更新结果、连接测试错误码）、`GroupFragment`（更新结果与提示）、`NetworkFragment`（DNS / Fake-IP 诊断）、`ConfigurationFragment`（去重确认、搜索/导出/二维码提示）、`AssetsActivity`（更新 Toast）、`OwnBoxWidgets`（小组件文案）。
- 布局硬编码文案资源化：`layout_docs.xml` 搜索 hint、`activity_lan_sharing.xml`（主机名/端口标签、复制按钮、教程卡）、`item_doc_card.xml`（三个分区标题）、`widget_proxy_4x2.xml`。
- 契约测试同步：`BottomNavigationLabelContractTest` 改为默认英文 + 新增 `values-zh-rCN` 中文期望；`UiCleanupContractTest` 改为断言 `R.string.dns_trace_not_leak_proof` 引用 + 两语言仍保留「不代表无 DNS 泄漏 / does not prove there is no DNS leak」语义；`MinimalUiTest` 的「更新选中 (0)」断言改用 `context.getString(R.string.minimal_update_selected, 0)`。

### P3.4 无障碍 / 触控目标 / 空态

- 设置分组标题 `accessibilityHeading=true`、行最小高度 56dp、摘要最多 2 行（Phase 1 已落地，本轮复核未改）。
- 本轮把局域网共享 4 个复制按钮、策略统计 3 个按钮、节点选择弹窗关闭按钮的触控目标统一到 48dp。
- 新增文档搜索空态（`docs_search_empty` + `docs_search_empty` 视图，随查询切换可见性），与设置搜索空态风格一致。

### P3.5 文档同步

- 新增本文，并从 [README.md](./README.md) §3 链接。
- [ui-redesign/README.zh-CN.md](./ui-redesign/README.zh-CN.md) 标注为历史版本（描述的是 v3.0.8 浅灰简洁 UI）。

## 验证

本地（Windows，JDK 21，无 NDK / 模拟器）实际跑过的命令与结果：

```powershell
./gradlew app:testOssDebugUnitTest app:testPreviewDebugUnitTest app:compileOssDebugAndroidTestKotlin -Pkotlin.incremental=false --continue
```

- `app:testOssDebugUnitTest`：1195 tests completed, 3 failed, 1 skipped
- `app:testPreviewDebugUnitTest`：1195 tests completed, 3 failed, 1 skipped
- `app:compileOssDebugAndroidTestKotlin`：通过（无编译错误）
- `git diff --check`：无空白错误

3 个失败为 Windows 路径语义的既有失败，与 Phase 2 基线完全一致（`RuleSetCatalogResolveTest.localPathsMustStayInsideRuleSetDirectories`、`RuleSetCatalogResolveTest.explicitLocalTypePrefixesStillFailClosed`、`RemoteRuleSetDetourTest.localRuleSetsHaveNoDetour`）；Phase 3 新增的 9 个搜索测试与同步修改的契约测试全部通过。

> `app:testOssDebugUnitTest` / `app:testPreviewDebugUnitTest` 在 Windows 上必须带 `-Pkotlin.incremental=false`，否则增量编译缓存会报大量假错误。

## 已知边界与偏离项

- **仪器测试与截图未本地验证**：本机无 NDK / 模拟器，`GlassUiTest`（72 张 PNG）、`MinimalUiTest` 截图与 1×/1.3×/2× 字体走查需在设备上补做；本轮只保证 JVM 单测与 androidTest 编译通过。
- **`DocsFragment` 教程正文仍为中文**（约 339 行）：正文是中文教程内容，全量资源化需要整篇英文翻译，本轮只迁移了其 UI chrome（搜索框 hint 与空态），按偏离项记录。
- **设置行卡片为降级方案**（每行一张卡片），未采用单卡片 `ItemDecoration`。
- 默认目录保留 7 条双语 `docs_*_keywords` 与 `arrays.xml` 的语言名原文，属有意保留。
