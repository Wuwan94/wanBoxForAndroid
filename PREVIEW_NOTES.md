# v3.0.21-preview.8 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 候选资产尚未构建。正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.7](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.7)。

本版聚焦节点页「更多」菜单与顶部 Toolbar 的布局稳定性，不升级 sing-box 内核。

### 节点页：「更多」菜单不再覆盖 Toolbar

- 节点页常规浏览模式中，若软键盘仍显示时点击「更多」，应用先收起键盘，等待 IME inset 与窗口布局稳定后，再分派原有菜单动作。
- 保留原菜单项、子菜单分派和交互；改动仅作用于节点页常规浏览菜单，不修改共享 Toolbar，也不依赖固定像素偏移。
- API 35 回归覆盖白、浅灰、黑、自定义主题，验证 SearchView 展开/收起时的弹窗位置；逐主题保存菜单几何与截图，并检查初始布局及延迟后的菜单首行均位于 Toolbar 下方。

---

## 历史归档

### v3.0.21-preview.7 已发布说明

`3.0.21` 预览线第七版（2026-12-09，APK `10257` / 模块 `2050`）：升级官方 sing-box 至 `v1.15.0-alpha.17` 并精简「高级设置」（PR #173 / #174）。已发布 Release 的资产、SHA-256 与下载量记录见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上做稳定性与安全收尾，内核为 `v1.15.0-alpha.16`。已由 preview.7 取代；资产与 SHA-256 见[版本对照](./docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗与节点身份修复、流量按本地时区分日、扫码与 ZIP 导入修复。已由 preview.6 取代，Release 已按单预览策略清理（原链接现为 404）。

更早的预览（preview.4 及以前、`3.0.20` 线）只留索引，版本码与清理状态见[版本对照](./docs/current-version.zh-CN.md)与 [CHANGELOG](./CHANGELOG.md)。
