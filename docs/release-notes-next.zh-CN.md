# v3.0.21-preview.3 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.2](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.2)。

本版收录 `v3.0.21-preview.2` 之后合入 `main` 的 [PR #149](https://github.com/Wuwan94/wanBoxForAndroid/pull/149) 与 [#150](https://github.com/Wuwan94/wanBoxForAndroid/pull/150)，即 preview.2 复审的两项 P2 修复。内核不变（`SINGBOX_VERSION=v1.15.0-alpha.16`）。

### 【扫码：相册按钮不再卡死】

- [PR #149](https://github.com/Wuwan94/wanBoxForAndroid/pull/149)（合并提交 `d914bb21212483e7a89e1e5813adbd73160b82c9`）：
  - 扫码页的相册选择器无法启动时（设备没有文件选择器，或系统拒绝），之前单飞门闩已置位却永远等不到回调，本次扫码页里相册按钮再也点不开；现在启动失败会立即释放门闩，按钮可再次使用。
  - 门闩逻辑原样抽成独立的 `ScanImportGate`，扫码页实际调用它；补 17 条回归测试，覆盖快速重复触发、选择器打开期间的扫码、成功 / 失败 / 取消三种结束路径与选择器取消。另加固：已取消、仍在收尾的旧导入不会再放开新导入的门闩（生产中不可达，无用户可见变化）。

### 【ZIP 导入：失败编号指回原始位置】

- [PR #150](https://github.com/Wuwan94/wanBoxForAndroid/pull/150)（合并提交 `b0f47473460c4fa55804026355a79dd536c637fd`）：ZIP 导入报告的 `#N` 是条目在压缩包中的原始位置；之前被跳过的订阅条目不占编号，排在它之后的失败编号会整体前移（例：第 1 项是订阅、第 2 项解析失败，报告写成 `#1`）。现在订阅条目照样占位，报告指向 `#2`；单个条目内含订阅行时同样占位。行格式、失败原因、来源标注、订阅跳转与创建的节点均不变；非 ZIP 导入编号不变。

### 【说明更正】

- [PR #147](https://github.com/Wuwan94/wanBoxForAndroid/pull/147) 的正文已于 2026-12-03 更正：合并内容除 L3 / L7 外还包含 L2（删组历史清理 + 晚写保护 + 孤儿记录清扫）与 M2（订阅 HTTP 失败分类），二者属该批次获准范围并已随 preview.2 发布；本仓库发布文档原本即按「L3 / L7 / L2 / M2」记录。只改说明，本版没有对应代码改动。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.21-preview.3` / `PRE_VERSION_CODE=2049`，由 `tools/version_code.py` 派生 APK `versionCode=10248`、Root 模块码 `2049`；APK 高于已发布预览 `v3.0.21-preview.2` 的 `10247` 与正式版 `v3.0.19` 的 `10220`，可直接覆盖升级；模块码与 preview.1 / .2 相同。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到 `v3.0.19` 或更早预览时 APK 版本码更低，请先备份再卸载重装。
- **验证范围**：#149、#150 的 `Verify Android Build` 在各自 PR head 上全绿（#149 前两次红在三项已知模拟器 UiAutomation 抖动，重跑后全绿）；本版二进制由升版提交的门禁与 `Preview Build` 覆盖。
- **未实机验收**：相册选择器无法启动的设备场景、含订阅条目的 ZIP 导入报告均未真机验收；Root 真机矩阵（Magisk / KernelSU / APatch）与真实 mTLS 端到端联网仍未实测，本版不宣称这些场景已通过。

---

## 历史归档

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
