# v3.0.22-preview.9 发行说明

**状态：已发布的稳定性预览版。** [v3.0.22-preview.9](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9) 于 2026-12-25 18:21 CST 发布（tag `09792680`，APK `10274` / 模块 `2053`）；上一已发布预览为 `v3.0.22-preview.8`（Release 已清理，原链接现为 404），正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)。`v3.0.22-preview.7` 从未发布，不是回退目标。

本版是针对 `v3.0.22-preview.8` 复审结论的修复预览，不做大范围重构；内核由 `v1.15.0-beta.5` 升到官方 `v1.15.0-beta.6`（pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`，兼容补丁重建为 `sing-box-beta6-wanbox-compat.patch`，option schema 与 libbox 绑定无字段变化；beta.6 收紧 WebSocket Origin 校验，WebUI / Clash API 连接待真机实测），TUN 仍走 sing-box 1.15 新 Go 协议栈（生成配置省略 `stack`），纯 Root 架构、包名与签名不变。

### 升级前先看

- **APK 与 Root 模块必须成套安装。** APK `versionCode=10274`，Root 模块码由 `2052` 提升到 `2053`（不再与 preview.6/preview.8 共用）。本版起 App 启动/重载前校验模块的配套协议版本与模块码，Root 模块也校验 App 提交的快照与安装包 `package-manifest.json`；不配套时**明确阻止启动**并提示「请从同一 Release 成套更新 APK 和 Root 模块」，而不是只显示版本号。旧版 Root 模块（不报配套字段）配本版 APK 会被阻断，属预期。
- 如需回退：成套安装正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)（APK `10220` / 模块 `2044`），不要跨版本拼装 APK 与模块。

### 这一版改了什么

- **内核升级到官方 sing-box `v1.15.0-beta.6`（[#231](https://github.com/Wuwan94/wanBoxForAndroid/pull/231)）**：pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`；兼容补丁在干净 beta.6 上重建为 `sing-box-beta6-wanbox-compat.patch`（372 文件，顶层目录白名单不变）；libcore 仅间接依赖 `sing-tailscale` 对齐；option schema 与 libbox 绑定无字段变化，Kotlin 侧无需迁移；`get_source.sh` 复用源码目录时先 `git clean`，修复二次拉取补丁报 already exists。beta.6 收紧了 WebSocket Origin 校验，WebUI / Clash API 连接待真机实测。
- **诊断包导出（高）**：Android `/storage/emulated/0` 为 FUSE 模拟存储，拒绝 `link(2)`；旧实现用硬链接落位且先删占位文件，导致导出失败、目标为空。改为目标目录内临时文件写完并 `fsync` 后 `renameat2(RENAME_NOREPLACE)` 原子落位；文件系统不支持该标志时回退为 `O_CREATE|O_EXCL` 独占创建并完整复制、`fsync`。既有文件绝不覆盖，失败只清理自己创建的临时文件与目标，错误原因上报给 App。
- **回退文案与文档（中）**：应用内 TUN 说明的回退目标由不存在的 preview.7 改为正式版 `v3.0.19`；`docs/preview7-decision-proposals.zh-CN.md` 标注 D4「固定 stack=system」已被最终实现（省略 `stack`、走 sing-box 1.15 新 Go 栈）取代。
- **模块版本码与配套保护（中）**：Root 模块码升到 `2053`；新增 APK ↔ 模块配套协议版本（`configProtocol=2`），写入 `package-manifest.json`（连同 `moduleVersionCode`）、模块状态与 App 快照，缺字段一律 fail-closed；`tools/version_code.py` 改为预览线模块码也必须严格高于已发布最高模块码，杜绝内容已变而版本码重复；已发布版本码地板回填到 preview.8（`10268 / 2052`）。
- **偏好事务（中低）**：`db.endTransaction()` 抛异常（提交失败、实际已回滚）时不再执行提交回调，只执行回滚回调；`scope.end()` 只调用一次，原始数据库异常不被吞掉。
- **构建说明（低）**：`libcore/build.sh` 删除「可用 with_gvisor 恢复 gVisor」的过时注释（自 beta.5 起已移除 gVisor 依赖与该构建标签）。

### 已做的验证

- 本地：`rootmodule` 的 `go test -race ./...`、`go vet ./...`、`node --test rootmodule/test_webui.mjs`、`rootmodule` Python 单测、`tools` Python 单测与版本文档一致性检查通过。
- Gradle 双变体单测、APK/模块构建、模拟器与体积门禁以本 PR 的 `Verify Android Build` CI 为准；本地环境无 JDK/Android SDK，未在本地执行。
- **未做**：Root 真机验收；新 Go TUN 栈吞吐与长稳、`auto_redirect`、分应用 UID、热更新与守卫回收、诊断包在真机公共 Download 目录的导出均待实测。

### 已知限制

- 体积：preview.8 实测 APK + 普通 Root 模块 27,338,230 B（26.07 MiB），低于 30 MiB 硬门禁，但**未达成** ≤26 MiB 目标；本版未做削减，以 CI 体积门禁实测为准。
- 构建可追溯性：preview.8 与本版（preview.9）已发布的 `rootbox` / `wanboxctl` 经 `go version -m` 核对均为 `vcs.modified=true`，sing-box 依赖记录为本地替换路径 `../../sing-box-netproxy (devel)`，不能据 revision 元数据宣称二进制逐字节对应干净 tag。根因已在干净 worktree 复现：CI 在 Go 构建前于仓库根写入未被忽略的 `golang_status` / `libcore_status` / `root-module-tests.jsonl`。`main` 上的后续修复（未发布，下一预览生效）：这些临时文件加入 `.gitignore`，构建前打印工作区改动；`package-manifest.json` 新增 `build` 段，写明内核 tag 与 pin（`ad93cbc1c4088f025dcc57842f66e76cb8c29085`）、兼容补丁 SHA-256、sing-box 替换来源与打补丁后源树哈希、各二进制的 Go 工具链与 `vcs.revision` / `vcs.modified`，由 `bundle_manager.py` 按仓库权威值核对、模块安装校验读取格式。sing-box 的本地 `replace` 必须保留：官方 tag 需叠加仓库内兼容补丁，未发布为可引用的 Go module，补丁来源以补丁哈希与源树哈希复核。
- D2（N1 行为定义）仍缺目标行为说明；上游新增协议与 AndroidX/SDK 大版本升级不在本版范围。

### 下载与校验

- 资产包含管理器 APK、Root 模块、带管理器的合一包、`SHA256SUMS` 与 `version.json`，安装前用 `SHA256SUMS` 校验；体积硬门禁 30 MiB（31,457,280 B），26 MiB 为目标值而非已满足的承诺。

---

## 历史归档

### v3.0.22-preview.8 已发布说明

`v3.0.22-preview.8`（2026-12-25 发布，tag `d37ff842`，APK `10268` / 模块 `2052`）：sing-box 上游全量跟进到 `v1.15.0-beta.5`（PR #221–#227），TUN 迁移到 sing-box 1.15 新 Go 协议栈（生成配置省略 `stack`），schema 对齐 beta.5、Go 1.27.5，并收录 preview.7 剩余修复（PR #219）与 D1/D3/D4 拍板项（PR #220）。资产 APK 6,680,843 B + 普通 Root 模块 20,657,387 B = 27,338,230 B（26.07 MiB）：低于 30 MiB 硬门禁，但**未达成** ≤26 MiB 目标。复审发现其模块码沿用 preview.6 的 `2052`、诊断包导出在公共 Download 目录失败等问题，由 v3.0.22-preview.9 候选修复。

### v3.0.22-preview.6 已发布说明

`v3.0.22-preview.6`（2026-12-22 发布，APK `10266` / 模块 `2052`）：精简清理（PR #209–#213），删除零引用资源、死代码、旧草稿与两个未使用依赖；内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.5 已发布说明

`v3.0.22-preview.5`（2026-12-22 发布，APK `10265` / 模块 `2052`）：前端大改版（PR #203 / #205 / #206），sing-box 内核沿用 `v1.15.0-beta.4`。

### v3.0.22-preview.4 已发布说明

`v3.0.22-preview.4`（2026-12-21 发布，APK `10264` / 模块 `2052`）：sing-box 内核升级到 `v1.15.0-beta.4`（PR #201）。

更早版本的说明、版本状态与资产 SHA-256 快照见[版本对照](docs/current-version.zh-CN.md)与[CHANGELOG](CHANGELOG.md)。
