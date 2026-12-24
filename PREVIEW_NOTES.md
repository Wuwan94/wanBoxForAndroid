# v3.0.22-preview.8 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 尚无 tag/Release。正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.22-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.6)。preview.7 升版草案未发布；本候选完成 sing-box beta.5 上游全量跟进（PR #223–#227），并收录 PR #219 的剩余修复与 PR #220 的 D1/D3/D4 拍板项。

本版是一次上游内核全面跟进，并带上 preview.7 的剩余修复：sing-box 由 `v1.15.0-beta.4` 升级到 `v1.15.0-beta.5`（pin `ec013e24c229f04e61fe99d8e93d50af51798e98`），重建仓库兼容补丁并适配 libcore；TUN 迁移到 sing-box 1.15 新 Go 协议栈；配置 schema 与管理器生成侧对齐 beta.5；同时修好 Root 模块、订阅、偏好设置、数据库与 CI 的若干稳定性问题。Go 工具链升到 1.27.5。纯 Root 架构、包名与签名不变。

### 升级前先看

- **APK 与 Root 模块必须成套安装，不要和 preview.6 混用。** APK `versionCode=10268`（高于 preview.6 的 `10266`），Root 模块码保持 `2052`，请从同一个 Release 页成套下载。
- 设置键、节点与订阅数据保持兼容，不需要重新配置；旧备份中的 TUN 实现选择（gVisor/System/Mixed）统一迁移为固定 sing-tun Go 栈。
- 如需回退：成套安装 preview.6（APK `versionCode=10266` / 模块 `2052`）或正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)（APK `10220` / 模块 `2044`），不要跨版本拼装 APK 与模块。

### 这一版改了什么

- **内核与兼容补丁**：sing-box 升级到 `v1.15.0-beta.5`，删除 beta.4 兼容补丁并重建 `sing-box-beta5-wanbox-compat.patch`（372 文件，在干净 beta.5 上 `git apply --check` 通过）；libcore 迁移 `OutboundReference` / `BindReference`，更新 sing 系列依赖并移除旧 tailscale/wireguard 间接依赖。上游新增的 MASQUE / IKEv2 / SSTP 等协议本版不接入。
- **TUN 新协议栈**：生成配置不再写已弃用的 `stack` 字段，固定使用 sing-box 1.15 的 sing-tun 自研 Go 协议栈；原有的 `auto_route`、`auto_redirect`、`strict_route`、分应用 UID 规则与 `mtu=9000` 保留。未做真机性能测量，不宣称性能优于旧栈。
- **配置与管理器对齐**：按 beta.5 的字段差异逐项核对并同步 TUN、WireGuardPeer、DNS 规则等类型字段，清理已移除的旧字段；补充 schema 对齐与真实核心对象引用规则用例（合法对象放行、空对象拒绝）。Go 工具链由 1.27.4 升到 1.27.5；Gradle/AGP/Kotlin/SDK 与 AndroidX 升级留待单独 PR。
- **preview.7 剩余修复（PR #219 / #220）**：Root 模块守护规则在回滚与生命周期路径的残留清理与自愈；订阅更新在事务内重算并保护并发设置；偏好设置事务内缓存改为提交后发布、回滚即失效；修复后台同步与事务写偏好之间的数据库死锁；诊断包落盘不覆盖、通道令牌清理与卸载回收加固；CI 连接测试防挂起并留存日志证据，模拟器启动清理残留 ANR 弹窗。
- **文案与文档**：设置页与内置文档明确区分「绕过局域网（入口旁路）」与「内核路由直连局域网」；`test_pack.py` 删除守卫改用结构化 shell token 解析；补充 beta.5 上游跟进记录、TUN 评估与 schema 兼容矩阵。

### 已做的验证

- 本地（Go 1.27.5）：sing-box 全标签构建、干净 beta.5 补丁 `git apply --check`、`libcore` build / test / `-race` 定向包、`tools` 308 项 Python 单测、`rootmodule` 33 项 Python 单测与版本文档一致性检查通过。
- 阶段 3–7 各 PR 合并前均以其 `Verify Android Build` 最终 CI 全绿为准，合并记录见 GitHub。
- **未做** Root 真机全量验收、未做新 TUN 栈真机吞吐/稳定性对比；preview.8 候选产物在阶段 PR 合并后于精确 `main` 提交上构建，发布前核对版本码、签名、SHA-256 与体积。

### 已知限制

- Root 真机验收未完成，CI 的构建/单测/模拟器结果不代表真机签核。
- TUN 新 Go 栈未做真机长稳与性能测量；如遇异常按上文成套回退。
- D2（N1 行为定义）仍缺目标行为说明，本版未改其行为；D5 本轮不转正式版、不新增阻断式 CI 闸门。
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
