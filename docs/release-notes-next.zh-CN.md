# v3.0.20-preview.3 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.20-preview.2](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.20-preview.2)。官方 sing-box 内核与 `SINGBOX_VERSION` 未改。

本版收录 `.2` 发布之后合入 `main` 的 [PR #132](https://github.com/Wuwan94/wanBoxForAndroid/pull/132)（合并提交 `8ee8e586e2ef4965c86c26ba3583c213f673a3ed`），修复主界面底部导航与系统安全区的布局处理。

### 【修复：主界面底部导航适配系统安全区】

- 底部导航栏自行处理底部系统 inset，主内容根布局不再重复叠加底部 inset，避免导航栏附近布局被挤压或留出双倍空隙。
- 改用纵向布局结构划分页面内容与底栏，不再依赖底栏测量高度来同步内容的 bottom margin。
- 补充 Insets 计算与布局接线合同测试，并更新中文 OpenSpec 说明。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.20-preview.3` / `PRE_VERSION_CODE=2047`，由 `tools/version_code.py` 派生 APK `versionCode=10238`、Root 模块码 `2047`，高于已发布预览 `.2` 的 `10232 / 2046` 与正式版 `v3.0.19` 的 `10220 / 2044`。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到正式版 `v3.0.19` 时，APK 版本码更低，请先备份再卸载重装。
- **验证范围**：PR #132 的 `Verify Android Build` run [46374170033](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46374170033) 通过，但测试的是 PR head `f2432fcfc0bff4e41916b8d6344c77a56d84561f`，不是合并提交 `8ee8e586e2ef4965c86c26ba3583c213f673a3ed`；该合并提交没有单独的 Android 构建 run。PR 记录的本地验证包括 797 项 Android 单测、Debug APK 构建及 233 项 tools 测试。
- **未实机验收**：Android 14/15 手势导航、经典三键导航、横屏 display cutout 与 IME 场景尚未在真机或模拟器验收；本版不宣称这些场景已通过。Root 真机矩阵也未执行。

---

## 历史归档

### v3.0.20-preview.2 已发布说明

`3.0.20` 预览线第 2 版，收录 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)；APK `versionCode=10232`、Root 模块码 `2046`。完整说明见 [GitHub Release v3.0.20-preview.2](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.20-preview.2)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.20-preview.1 已发布说明

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)；更早各版脉络见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
