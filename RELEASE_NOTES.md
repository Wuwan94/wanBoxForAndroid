# wanBox 3.0.22 正式版

作者：雾晚

> **发布状态**：本文对应 tag `v3.0.22`，正文由流水线在发布时写入 Release 页，资产清单与第 1 节一致。
> **本版重点**：把 `v3.0.19` 之后一个月的全部预览成果收进正式版 —— 内核从 `reF1nd v1.15.0-alpha.13` 换成官方 sing-box `v1.15.0-beta.6`，TUN 迁到 sing-box 1.15 新 Go 协议栈；同步 OwnBox 五个专题（AmneziaWG、路由匹配与拓扑、出口诊断、工具箱、关于页）；前端整体改版、设置按 8 个分区重排；策略组统计接通、防假死与大流量防断流；订阅拉取入站加固；APK 与 Root 模块第一次做**成套校验**，诊断包改为原子导出，安装包写入可复核的构建来源。包名与签名不变，可在 `v3.0.19` 与已发布预览 `v3.0.22-preview.9` 上直接覆盖安装。

## 1. 版本与产物

| 项 | 值 |
|---|---|
| `versionName` | `3.0.22` |
| APK `versionCode` | **10275**（元数据 `VERSION_CODE=2055` × 5） |
| Root 模块 `versionCode` | **2055** |
| 包名 | `com.lit008834.pixel.wanboxforandroid` |
| 签名 | v1 + v2 + v3，RSA 3072，证书 SHA-256 `80ecee1c42d861d59cdc460447335fc4bfdf80103d6225a17c1bdf83a33521f6`（与此前版本相同） |
| `minSdk` / `targetSdk` | 31（Android 12） / 35 |
| ABI | 仅 `arm64-v8a` |
| 内核 | 官方 sing-box `v1.15.0-beta.6`（pin `ad93cbc1c4088f025dcc57842f66e76cb8c29085`）+ 仓库内兼容补丁 `sing-box-beta6-wanbox-compat.patch` |
| 管理器形态 | **瘦管理器**：APK 不含任何 `lib/` 原生库，核心只随 Root 模块分发 |

本发布页提供 5 个资产，必须**成套使用**：

```
wanBoxForAndroid-3.0.22-arm64-v8a.apk                 管理器
wanbox-root-module-arm64-v8a.zip                      Root 模块（内核 + wanboxctl）
wanbox-root-module-with-manager-arm64-v8a.zip          模块 + 管理器合一变体
SHA256SUMS                                            上述四项（含 version.json）的校验和
version.json                                          版本码元数据（App 更新检查用）
```

**APK 与模块的对应关系**：本版起管理器在启动 / 重载前校验 Root 模块的配套协议（`configProtocol=2`）与模块码，Root 模块也校验管理器提交的快照与安装包 `package-manifest.json`；**不配套会直接阻止启动**并提示「请从同一 Release 成套更新 APK 和 Root 模块」。请从**同一个 Release 页面**安装模块码 `2055` 的 Root 模块，下载后先执行 `sha256sum --check SHA256SUMS`。

本次正式发布不执行 `prune_prereleases.py`，不删除、不覆盖任何既有 Release 与 tag：`v3.0.19`、`v3.0.17`、`v3.0.14`、`v3.0.11` 四个正式版与预览版 `v3.0.22-preview.9` 均保留。

## 2. 运行环境要求

- **Android 12 及以上（API 31+）**，`arm64-v8a` 设备。
- **必须 Root**：Magisk / KernelSU / APatch 之一，且允许安装并启用本 Root 模块。
- **不提供普通 VPN 模式**，不申请 VPN 权限；代理由模块的独立 TUN 承载。
- TLS 证书验证默认开启，本版未改动。

## 3. 本版更新

本版收录 `v3.0.20-preview.1`–`.4`、`v3.0.21-preview.1`–`.9`、`v3.0.22-preview.1`–`.9`（preview.7 从未发布），以及 preview.9 之后合入的复审修复 PR #235。旧预览的 Release 已按单预览策略清理，下面按主题写全，逐版明细见 `CHANGELOG.md`。

### 3.1 内核：换成官方 sing-box 1.15 beta，TUN 走新 Go 栈

- **官方内核**：从 `reF1nd v1.15.0-alpha.13` 换为官方 sing-box，并一路跟进 `alpha.16`（PR #139）→ `alpha.17`（PR #173）→ `beta.1`（PR #183）→ `beta.4`（PR #201）→ `beta.5`（PR #222–#227）→ `beta.6`（PR #231）。官方 tag 之上叠加仓库内兼容补丁，补丁在每次升级时于干净源码上重建。
- **TUN 新 Go 协议栈**：生成配置省略已弃用的 `stack` 字段，由 sing-box 1.15 内置 Go 栈接管 TUN（PR #223）；配置 schema 与管理器生成侧对齐 beta.5 / beta.6（PR #224），接口 / API 与协议契约复核（PR #225），Go 工具链升到 1.27.5（PR #226）。
- **兼容性修复**：默认 TLS / uTLS 证书固定恢复、`domain_match_strategy` 兼容（PR #142），`with_quic` 独立构建修复（PR #143），TLS fragment 统一写成字符串 `fragment:"segment"`。

### 3.2 OwnBox 五专题同步

- **AmneziaWG** 适配（PR #184）。
- **路由匹配与策略组 / 节点拓扑**（PR #185）：thin Root 构建下策略组统计经 `/v1/route-trace` 的 `group-snapshot` / `group-check` / `group-pin` 接通（PR #191），测速与 group-check 长请求不再占短请求槽位，短请求遇 429 最多按 `Retry-After` 重试一次（PR #194 / #198）。
- **出口诊断、局域网设备与隐私加固**（PR #186）：日志与错误原因统一脱敏。
- **工具箱诊断、测速与关于页**（PR #187）：关于页头像安全加载。
- **规则集**：无法识别的条目跳过并本地化提示，`local:` 仅允许 `rulesets/` 目录（fail-closed），新增 `local-ip:` / `local-domain:` 前缀。

### 3.3 稳定性：策略组不假死、大流量不断流

- 策略组切换状态串台与落地 IP 旧出口修复（PR #155）；策略组防假死、8 秒首包看门狗与大流量防断流六项（PR #156）。
- 看门狗改挂真实出站链，修换 IP 误断连；节点身份改为磁盘合并，热切换失败给出明确提示（PR #160–#165）。
- 订阅事务内重算与并发保护、偏好设置事务提交后再发布、SQLite 连接池死锁修复、Root 模块守护规则残留清理（preview.7 / .8 修复批次，PR #216–#220）。
- 偏好事务 `endTransaction()` 抛异常时只执行回滚回调，原始异常不被吞（PR #230）。

### 3.4 订阅与导入

- 订阅拉取入站安全加固：随机端口、高熵凭据、UID 白名单、拉取前对端预检（PR #160–#165）；订阅更新默认仅走代理（PR #157）。
- 手动批量导入逐项报告失败（PR #123）；WireGuard `peers` 导入误判、截断链接计入失败、多图扫码计数修复（PR #141）；扫码相册选择器单飞门闩不再卡死、ZIP 导入报告编号恢复原始位置（PR #149 / #150）。
- 订阅组「上次更新」结果、刷新取消上抛与安全错误分类，移除 17 处打印完整节点链接的调试日志（PR #128）。

### 3.5 界面：整体改版

- 设计系统底座（PR #203）、设置页 IA 重组为 8 个分区并新增首页（PR #205）、主页面视觉升级、设置搜索、i18n 与无障碍（PR #206）。
- 节点卡片把延迟、出口 IP、速度分成三项（PR #126）；底部导航只显示图标并自行处理系统 inset（PR #132 / #138）；节点页「更多」菜单不再遮挡 Toolbar（PR #176 / #180）；「高级设置」拆入各设置页（PR #174）。
- 实时流量图表与三维度统计（PR #157），流量按设备本地时区分日。

### 3.6 APK ↔ Root 模块成套保护与诊断导出

- **成套校验**：配套协议版本 `configProtocol=2` 与 `moduleVersionCode` 写入 `package-manifest.json`、模块状态与管理器快照；旧基线 / 回滚 / 草稿缺字段时补 2，只接受整数 2，其他一律 fail-closed；RESUME 也先过协议校验（PR #230 / #235）。管理器显示的模块版本如实反映当前连接的模块，可升可降（PR #235）。
- **诊断包导出**：Android 公共存储是 FUSE，拒绝硬链接；改为目标目录内临时文件写完 `fsync` 后 `renameat2(RENAME_NOREPLACE)` 原子落位，不支持时回退 `O_EXCL` 独占创建，绝不覆盖已有文件（PR #230）。目录 `fsync` / `chmod` 遇 FUSE 的 `EINVAL` / `ENOTSUP` / `ENOSYS` 视为成功，真 I/O 错误返回 `diagnostics_dir_sync_failed`；导出失败给出稳定错误码与脱敏原因（≤512 字），补中英文案（PR #235）。

### 3.7 构建与发布可追溯

- `package-manifest.json` 新增 `build` 段：内核 tag 与 pin、兼容补丁 SHA-256、打补丁后源树哈希、各二进制的 Go 工具链与 `vcs.revision` / `vcs.modified`；`bundle_manager.py` 与模块安装校验读取核对（PR #235）。sing-box 依赖必须用本地 `replace`（官方 tag 需叠加补丁），以补丁与源树哈希复核来源。
- CI 临时文件加入 `.gitignore`，避免二进制被记为 `vcs.modified`（PR #235）。
- Release APK 改为 v1 + v2 + v3 三重签名（PR #154）；Release 新增 `version.json` 资产（预览渠道）；体积硬门禁由 26 MiB 调整为 30 MiB（PR #196）；GeoSite 固定版本 `20261216034132`。
- 精简清理：删除零引用资源、死代码、旧草稿与两个未使用依赖（PR #209–#213）。

### 3.8 本次未做事项及原因

- **Root 真机矩阵未执行**：自动化与模拟器结果不代表真机签核，见第 6 节。
- beta.6 收紧了 WebSocket Origin 校验，WebUI / Clash API 连接待真机实测；新 Go TUN 栈吞吐与长稳、`auto_redirect`、分应用 UID 未做真机性能测量。
- 体积：APK + 普通模块约 26 MiB 量级，低于 30 MiB 硬门禁，但未达成 ≤26 MiB 目标。
- D2（N1 行为定义）仍缺目标行为说明；AndroidX / SDK 大版本升级不在本版范围。

## 4. 升级、备份迁移与回滚

### 4.1 升级

1. 在旧版管理器「设置 → 备份与恢复」导出配置备份，复制到设备外部存储或电脑。
2. 下载本页 APK、两个模块 ZIP 与 `SHA256SUMS`，逐项 `sha256sum --check`。
3. 直接覆盖安装本页 APK（包名与签名不变，版本码 `10275` 高于 `v3.0.22-preview.9` 的 `10274`、`v3.0.19` 的 `10220`、`v3.0.17` 的 `10175` 与更早正式版）。
4. 安装 / 更新本页 Root 模块（码 `2055`）并重启生效。**旧模块配本版 APK 会被成套校验阻断，属预期。**
5. 打开管理器，确认连接后状态为「已连接」。

从 `v3.0.19` 或任一 3.0.20 / 3.0.21 / 3.0.22 预览升上来都是一路覆盖，中间版本不用逐个装。设置键与默认值未删改；由于未做真机双向导入验证，跨版本来回切换前请先保留备份。

### 4.2 回滚

1. 卸载 3.0.22 管理器（版本号降低必须卸载，会清除应用数据；`adb install -d` 只在可调试系统上对 release 包生效）。
2. 安装 `v3.0.19` 发布页的 APK 与对应 Root 模块（码 `2044`），APK 与模块必须同一 Release。
3. 导入 4.1 第 1 步的备份。

## 5. 校验和

发布页 `SHA256SUMS` 由构建流水线生成；下载后请执行：

```sh
sha256sum --check SHA256SUMS
```

四件套实测字节数与 SHA-256 以本页资产与 `SHA256SUMS` 为准，发布后回填到仓库的 `docs/current-version.zh-CN.md`。

## 6. 真机验证状态

全部保持「未验证」：Root（Magisk / KernelSU / APatch）安装、启停、禁用、卸载后路由清理；覆盖安装数据保留、TUN 建立 / 重建 / 关闭；看门狗与故障转移；成套校验在真机的升级 / 降级路径；诊断包在真机公共 Download 目录导出。本版不以 CI 与模拟器结果代替真机签核。
