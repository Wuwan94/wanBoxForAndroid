# v3.0.22-preview.8 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 尚无 tag/Release。正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.6)。preview.7 升版草案未发布；本候选随后完成 sing-box beta.5 上游跟进，不包含 PR #219/#220 的剩余修复，也不包含 D1/D2/D3/D5 决策变更。

本版是一次上游内核全面跟进：sing-box 由 `v1.15.0-beta.4` 升级到 `v1.15.0-beta.5`（pin `ec013e24c229f04e61fe99d8e93d50af51798e98`），重建仓库兼容补丁并适配 libcore；TUN 迁移到 sing-box 1.15 新 Go 协议栈；配置 schema 与管理器生成侧对齐 beta.5；Go 工具链升到 1.27.5。纯 Root 架构、包名与签名不变。

### 升级前先看

- **APK 与 Root 模块必须成套安装，不要和 preview.6 混用。** APK `versionCode=10268`（高于 preview.6 的 `10266`），Root 模块码保持 `2052`，请从同一个 Release 页成套下载。
- 设置键、节点与订阅数据保持兼容，不需要重新配置；旧备份中的 TUN 实现选择（gVisor/System/Mixed）统一迁移为固定 sing-tun Go 栈。
- 如需回退：成套安装 preview.6（APK `versionCode=10266` / 模块 `2052`）或正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)（APK `10220` / 模块 `2044`），不要跨版本拼装 APK 与模块。

### 这一版改了什么

- **内核与兼容补丁**：删除 beta.4 兼容补丁，新增 `sing-box-beta5-wanbox-compat.patch`（372 文件，+41,914 / -1,268，SHA-256 `31dcfb55e17bef98ace932efdd05dad52caf5c0c8a3cf1a7df6c5c28e9afccfd`）；在干净 beta.5 上 `git apply --check` 通过。`libcore` 迁移 `OutboundReference` / `BindReference`，更新 sing 系列依赖并移除旧 tailscale/wireguard 间接依赖。
- **TUN 新栈**：`ConfigBuilder` 生成配置省略已弃用的 `stack` 字段，固定使用 sing-tun 自研 Go 协议栈；原有 `auto_route`、`auto_redirect`、`strict_route`、分应用 UID 规则与 `mtu=9000` 保留；移除 beta.5 不再使用的旧 `stack`/`gso` 字段输出。未做真机性能测量，不宣称性能优于旧栈。
- **配置 schema**：按 beta.5 `option/` 差异逐项核对；`OutboundReference` 兼容现有字符串 tag 输出；TUN/`WireGuardPeer`/DNS 规则等类型字段同步 beta.5 并清理已移除旧字段；新增 schema 对齐与真实核心对象引用规则用例（合法对象放行、空对象拒绝）。
- **接口与协议**：`rootmodule`/`libcore` 的 channel、route-trace、group-check、external control 契约复核无变化；上游新增 MASQUE/IKEv2/SSTP 等协议本版不接入（缺少 UI/凭据存储/互通测试，后续独立立项）。
- **工具链**：CI 与 `libcore/go.mod` 的 Go 版本由 `1.27.4` 升到 `1.27.5`；Gradle/AGP/Kotlin/SDK 与 AndroidX 依赖升级留待单独 PR，不改 APK 体积基线。
- **文档**：补充阶段 1–6 上游跟进记录、TUN 评估、schema 兼容矩阵、版本三件套与发行说明。

### 已做的验证

- 本地（Go 1.27.5）：sing-box 全标签构建、干净 beta.5 补丁 `git apply --check`、`libcore` build / test / `-race` 定向包、`tools` 288 项 Python 单测、`rootmodule` 30 项 Python 单测与版本文档一致性检查通过。
- 阶段 2 PR #222 的 `Verify Android Build` run `51575607743` 全绿；阶段 3–7 各 PR 合并前须以最终 CI 全绿为准。
- **未做** Root 真机全量验收、未做新 TUN 栈真机吞吐/稳定性对比；preview.8 候选产物尚未构建，需阶段 PR 合并后由主人批准在精确 `main` 提交上 dispatch `Preview Build` 并核对版本码、签名、SHA-256 与体积。

### 已知限制

- Root 真机验收未完成，CI 的构建/单测/模拟器结果不代表真机签核。
- TUN 新 Go 栈未做真机长稳与性能测量；如遇异常按上文成套回退。
- D1（LAN 旁路语义）、D2（N1 行为定义）、D3（test_pack token 加固）、D5（正式版阻断闸门）仍待主人拍板，本版未改其行为；D4 仅完成 TUN 新栈迁移，不含新 TUN 高级功能。
- 上游新增协议（MASQUE/IKEv2/SSTP 等）与 AndroidX/SDK 大版本升级不在本版范围。

### 下载与校验

- 资产包含管理器 APK、Root 模块、带管理器的合一包、`SHA256SUMS` 与 `version.json`，安装前用 `SHA256SUMS` 校验；体积硬门禁 30 MiB（31,457,280 B），目标继续维持 APK + 普通 Root 模块 ≤26 MiB。
- 回退：换回 preview.6（APK `10266` / 模块 `2052`）或正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)（APK `10220` / 模块 `2044`）的成套文件重装，不要跨版本混用。

---

## 历史归档

### v3.0.22-preview.6 已发布说明

`v3.0.22-preview.6`（2026-12-22 发布，APK `10266` / 模块 `2052`）：精简清理（PR #209–#213），删除零引用资源、死代码、旧草稿与两个未使用依赖；内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.5 已发布说明

`v3.0.22-preview.5`（2026-12-22 发布，APK `10265` / 模块 `2052`）：前端大改版（PR #203 / #205 / #206），sing-box 内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.4 已发布说明

`v3.0.22-preview.4`（2026-12-21 发布，APK `10264` / 模块 `2052`）：sing-box 内核升级到 `v1.15.0-beta.4`（PR #201）。

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](docs/current-version.zh-CN.md)与[CHANGELOG](CHANGELOG.md)。
