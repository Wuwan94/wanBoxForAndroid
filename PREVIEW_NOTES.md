# v3.0.23-preview.1 发行说明

**状态：已发布的稳定性预览版。** 本说明已随发布证据更新，发布资产、签名与校验和以精确提交上的候选构建和 [GitHub Release v3.0.23-preview.1](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.1) 回读为准。

- 版本：`PRE_VERSION_NAME=3.0.23-preview.1` / `PRE_VERSION_CODE=2056`，派生 APK `versionCode=10281`、Root 模块码 `2056`；严格高于正式版 `v3.0.22`（APK `10275` / 模块 `2055`）与上一预览 `v3.0.22-preview.9`（APK `10274` / 模块 `2053`，已清理）。APK 与 Root 模块必须使用同一套本版文件。
- 构建内核：官方 sing-box `v1.15.0-beta.6`（`nb4a.properties` 的 `SINGBOX_VERSION`，pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`），与正式版 `v3.0.22` 相同。
- 内容：收录 [PR #238](https://github.com/Wuwan94/wanBoxForAndroid/pull/238)（`libcore/init.sh` 补齐 `popd` 配对后再清理克隆目录，稳定模拟器动画与 UI 测试偶发超时）、[PR #239](https://github.com/Wuwan94/wanBoxForAndroid/pull/239)（AnyTLS 导入与生成支持 `client_metadata`，覆盖 Clash / sing-box JSON 导入、Kryo 持久化与 outbound 生成，兼容旧 v2 数据）、[PR #240](https://github.com/Wuwan94/wanBoxForAndroid/pull/240)（修复文档相对死链、正式版五资产口径、`cleanup_unrecoverable` 专用文案与动态版本号回退提示）、[PR #241](https://github.com/Wuwan94/wanBoxForAndroid/pull/241)（旧带端口明文 HTTP DNS 按角色回退默认 DoH，LAN 直连补回 `169.254.0.0/16` 与 `fe80::/10`，`moduleVersionFlow` 不再从历史事件回退旧码）。
- 基线：正式版 `v3.0.22` 之后合入的 [PR #242](https://github.com/Wuwan94/wanBoxForAndroid/pull/242)（MTU 设置 ComposeView 最小试点）与 [PR #243](https://github.com/Wuwan94/wanBoxForAndroid/pull/243)（工具链升级到 Gradle 9.6.1、AGP 9.5.3、Kotlin 2.5.0 与 Compose BOM 2026.12.00）同样包含在本版中。
- 发布流程：预览发布及文档回填核验完成后，已按仓库门控清理旧预览 `v3.0.22-preview.9` 的 Release 与 tag（原链接现为 404）；正式版 Release 与 tag 不受影响。
- 资产：Release 提供 5 个资产：瘦身管理器 APK、普通 Root 模块 ZIP、模块 + 管理器合一 ZIP、`version.json` 与 `SHA256SUMS`；安装前请核对校验和与版本码。
- 兼容与回退：AnyTLS 节点会以 Kryo v3 格式写入；回退到不识别 v3 的旧版可能无法正确读取这些节点，需要删除后重新导入订阅或从备份恢复。回退到正式版 `v3.0.22` 时请成套安装该版 APK 与模块。
- 验证边界：Root 真机矩阵尚未执行；要求 `mihomo` client metadata 的真实 AnyTLS 服务端握手、Root 模块实际加载含 `client_metadata` 的配置、新工具链与 Compose 试点的真机表现，以及 WebUI / TUN 生命周期与升级数据保留均待真机验证。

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
