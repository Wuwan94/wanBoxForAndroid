# v3.0.23-preview.1 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 本区段为占位，不构成已发布说明：`v3.0.23-preview.1` 的 tag 与 Release 均未创建。它是正式版 [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22) 升版时设的下一条预览线占位（`PRE_VERSION_NAME=3.0.23-preview.1` / `PRE_VERSION_CODE=2056`，派生 APK `versionCode=10281`、Root 模块码 `2056`），因为 `3.0.22` 的预览序号已用到 `.9`，且预览线版本码必须高于正式线 `2055`。

- 构建内核：官方 sing-box `v1.15.0-beta.6`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`），与正式版 `v3.0.22` 相同。
- 内容：截至本次升版，`main` 上没有超出正式版 `v3.0.22` 的改动；后续合入的修复在这里逐项补写，发布前改为已发布说明。
- 当前可用：正式版 [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)（APK `10275` / 模块 `2055`）与已发布预览 [v3.0.22-preview.9](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9)（APK `10274` / 模块 `2053`），两者各自成套安装。

---

## 历史归档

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
