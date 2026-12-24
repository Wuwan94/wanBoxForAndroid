# 纯 Root 模块化实施记录

作者：雾晚。本文记录 Root 模块实现及独立迭代；当前 PR 的合入与发布状态以用户明确授权及仓库记录为准。

## 基线与原因

- wanBox 基线：`1ea09c6aef379cecac09c7237cc088e9bffa44bb`，本地分支 `feat/root-module-runtime`。
- 核心：官方 SagerNet/sing-box `v1.15.0-beta.5`，commit `ec013e24c229f04e61fe99d8e93d50af51798e98`（唯一版本源为 `nb4a.properties` 的 `SINGBOX_VERSION`）；eBPF 入站等差异由 `buildScript/lib/core/patches/sing-box-beta5-wanbox-compat.patch` 兼容补丁提供。
- 旧 RootTunService 持有 su 子进程、App 私有配置以及 App PID；独立执行文件仍依赖 App 生命周期。旧代码还保留 VPN 授权与失败回退。
- 参考 [NetProxy lifecycle](https://github.com/Fanju6/NetProxy-Magisk/blob/27c909d9f0982355b7f3a6c767ecccfc9e56770a/src/native/netproxy/internal/module/lifecycle.go)、[配置事务](https://github.com/Fanju6/NetProxy-Magisk/blob/27c909d9f0982355b7f3a6c767ecccfc9e56770a/src/native/netproxy/internal/module/config_transaction.go)、[启动脚本](https://github.com/Fanju6/NetProxy-Magisk/blob/27c909d9f0982355b7f3a6c767ecccfc9e56770a/src/module/service.sh)。仅借鉴模块启动、监督器、事务模式，未复制实现。
- 安装约定依据 [Magisk 模块指南](https://topjohnwu.github.io/Magisk/guides.html)、[KernelSU 模块指南](https://kernelsu.org/guide/module.html)。实际管理器安装兼容仍待设备验证。

## 进程与数据流

```mermaid
flowchart LR
  Manager[Root 管理器 service.sh] --> Boot[wanboxctl boot]
  Boot --> Supervisor[独立 supervisor]
  Supervisor --> Core[rootbox / sing-box]
  Supervisor --> Helpers[必要外部协议辅助进程]
  UI[原有 Android 管理界面] --> SU[su / 固定 CLI]
  SU --> Transaction[配置验证与原子提交]
  Transaction --> Data[私有持久快照]
  Data --> Supervisor
  SU --> Status[身份核对后的实时状态]
  Status --> UI
```

模块代码在 `/data/adb/modules/wanbox`；持久数据在 `/data/adb/wanbox`。监督器不是 App 子服务；在 Android 上通过现有 cgroup mount 信息把自身迁到 init 的 cgroup，失败即拒绝运行。此机制是否避开各管理器/厂商的 force-stop/freezer 必须实测，不保证所有设备兼容。

App 的 RootTunService 仅在绑定时观察模块。页面隐藏后解绑并停止观察，不停止核心。模块拥有 TUN、原生网络监听、有限重启和资源释放。App 的订阅更新、节点编辑及单独节点测速仍属于管理任务；它们按需持有物理网络监听，不充当后台 watchdog。

## 配置契约与回滚

`schemaVersion=1`，配置对象、Base64 资源、固定辅助协议清单、用户自启/性能偏好、节点显示信息及 `expectedRevision` 构成快照。现有 Room、备份格式、订阅、路由顺序不改；从现有数据库生成快照而非搬迁/清空数据库。历史 VPN/proxy 模式值按产品要求归一化为 Root，不保留 VPN 后备能力。

1. 解析和大小/路径校验：编码最多 192 MiB、配置 8 MiB、资源总量 128 MiB、单文件 64 MiB、512 文件、32 辅助进程；禁绝 App 绝对路径/路径穿越。
2. 私有 staging 完整写入配置、Geo/SRS/CA、YACD 和所需插件资源，真正调用固定核心 `--check`（30 秒上限）。Geo 别名兼容旧规则；缺失/损坏资源不得静默成为空规则。
3. revision 冲突先拒绝；当前核心保持运行直到校验成功。保存 previous，再停止、原子提交 current、启动新核心。启动失败完整停止新核心后恢复上一版；清理失败不再启动。
4. 手工 `config rollback` 可恢复 previous；`config validate` 不接管流量。首次没有有效快照时 boot 不启动。

验证配置不等于节点可连。远程规则集仍沿用现有下载/初始处理能力，不把离线 schema 校验说成完整网络验证。自定义配置若依赖无法快照化的外部文件将明确拒绝，不能继续依赖 App 存储。

每次核心生命周期最多 4 次启动，退避 1/2/4 秒；预算耗尽需手动重试。身份使用 PID、启动时间、可执行路径；旧 PID 不作当前成功。辅助进程可在身份验证后有限升级 SIGKILL；核心保留 SIGTERM 清理路径，清理超时拒绝重启。状态没有 ready/有效进程时不展示旧统计。

## UI 与产品边界

保留主题、布局、导航、桌面图标、节点/规则卡片、磁贴、快捷方式。原连接按钮改为提交配置/启动模块，停止只控制模块；App 打开从 CLI 查询实际状态。VPN Service/授权 Activity/回退及可用模式选项已移除，共享 Root TUN 地址、路由、DNS 配置仍保留。

原“自动连接”值不擅自改变：App 成功控制模块后同步自启开关，模块 boot 尊重持久 opt-out。App-only WakeLock/唤醒后重置等无效入口已删除，保留历史键值用于备份兼容；不虚构 native WakeLock。App 不再拥有代理前台通知；模块状态由原管理界面显示。Widget 在 App 绑定或显式动作后更新，关闭 App 时不会增加常驻轮询，其显示可能滞后，点击动作仍查询真实模块状态。

## Root 模块静态 WebUI

模块包在 `webroot/` 下携带本地 `index.html`、`app.mjs`、`controller.mjs` 和 `style.css`。页面采用严格 CSP，不请求网络；只在管理器注入 KernelSU WebUI API 时调用 `kernelsu.exec`，并固定到 `/data/adb/modules/wanbox/bin/wanboxctl` 的 `status`、`dashboard`、`logs`、`start`、`stop`、`restart` 子命令。页面不接受命令或路径参数，不透传 shell stderr，操作期间锁定按钮并把错误折叠为稳定中文提示。

页面展示模块状态、健康、配置名、修订、重试次数及最多 40 条状态事件。成功响应必须包含正整数 `schemaVersion`、`ok: true`、对象 `state` 和非空字符串 `state.phase`；缺失或畸形时显示稳定错误。事件导出只含最近 40 条事件的时间与事件码，不保留原始事件的额外字段，不读取或导出原始日志、诊断归档或私有文件。

运行时边界：KernelSU 原生 WebUI API 是目标接口；APatch 仅在提供兼容 KernelSU WebUI API 时可用，仍须真机验证。Magisk 本身不提供原生 WebUI，其他第三方运行时不因页面存在而视为受支持。接口不可用时页面只显示不支持提示，不尝试任意 shell、网络或 HTTP 写接口；用户仍可使用现有 Android Root 管理界面。

首次安装的 `customize.sh` 会保持模块目录可遍历（0755）、普通文件默认私有（0600），再只将四个 WebUI 文件设为 0644；热更新安装也只对模块根目录、`webroot/` 和静态资源设置管理器所需的可读权限。模块其他脚本、二进制及数据权限策略不变。`pack.py`、合包与 Go 安装 manifest 均使用固定资源白名单；部分 WebUI 资源集会被拒绝。

每个 PR（包括 fork PR）都会运行独立 WebUI job：执行 Node 行为测试，并用固定四项资源生成仅用于体积检查的 `webroot/` ZIP 探针；即使 `libcore` 或 Android app 构建失败也会单独检查源与探针 ZIP 均不超过 1 MiB。若完整模块 ZIP 已构建，Android job 也检查真实 ZIP；Preview 同样检查实际模块 ZIP。下载总量仍独立检查模块 ZIP + APK 合计不超过 31,457,280 字节；此本地任务未以占位 APK 代替真实合计结论。若管理器不支持 API，直接不用此页面并继续用 App；撤回代码可单独 revert 本功能 PR 并重新生成模块包，不改变持久配置 schema 或用户数据。以上不替代 Root 管理器、SELinux 与设备权限真机验收。

## 清理与设备验收门槛

启动/停止、禁用（监督器最多 10 秒发现）、升级及卸载只清理本模块识别的进程，通过 sing-tun Close 释放路由；不全局 flush 防火墙。卸载模块/App 均保留私有恢复快照；其中包含凭据，不能上传。升级先停止旧核心，清理失败即拒绝升级。

**不能据此宣称 SIGKILL/内核崩溃后的网络恢复已完成。** 现有 TUN 名称及核心 auto-redirect 规则命名仍须与其他 Root 模块做冲突验证；安装前停用其他接管 TUN 的模块，不自动清理他人的路由。模块管理器强制卸载/内核断电也可能跳过优雅清理。

| 验收环境/操作 | 当前状态 |
|---|---|
| Magisk 安装、启用、升级/卸载与重启自启 | 无在线 Root 设备，未执行 |
| KernelSU 相同流程、SELinux 与 cgroup 脱离 | 未执行 |
| KernelSU / APatch WebUI API、页面资源权限与操作反馈 | 未执行；本地只验证固定命令与安装权限 contract |
| 关闭/强停/卸载 App 后真实代理继续、重开状态一致 | 未执行 |
| Wi-Fi/蜂窝、断网恢复、IPv4/IPv6/DNS/UDP、Doze | 未执行 |
| Linux 真实子进程/取消/回滚 fixture 与 race | 首次 Actions Native Build 已通过；后续热更新版本以本次 Actions 结果为准 |
| Android 仪器测试与 UI 前后截图 | 仅编译，未执行 |

设备验收：先备份并连接同一虚构/测试节点，记录 `status` 的 supervisor/core PID 与 revision；依次关闭页面、force-stop 管理 App、重开、更新配置、提交损坏配置、重启、自启关闭、禁用/启用、升级、卸载。每步验证代理实际通路、私有数据保留、进程数、`ip rule`/路由/防火墙前后差异。执行两种管理器并覆盖上述网络矩阵后才可发布支持结论。

## 本地验证命令

```text
go -C rootmodule test -count=1 -v ./...
go -C rootmodule vet ./...
node --test rootmodule/test_webui.mjs
python -m unittest discover -s rootmodule -p "test_*.py"
python -m unittest discover -s tools -p test_size_budget.py
(cd libcore && go test ./internal/...)
go -C ../sing-box-netproxy run ./cmd/sing-box check -c docs/config/local-proxy.json
go -C ../sing-box-netproxy run ./cmd/sing-box check -c docs/config/tun-fakeip.json
gradlew.bat --offline --no-daemon :app:testPreviewDebugUnitTest :app:assemblePreviewDebug :app:compilePreviewDebugAndroidTestKotlin
gradlew.bat --offline --no-daemon :app:lintPreviewDebug
git diff --check
```

配置校验实际应传绝对配置文件路径。Android Go CLI/rootbox 使用 NDK Android31 ARM64 编译为 PIE，fresh core 含 `rootmodule` build tag；主线四 ABI 构建能力保留。构建 Android 管理 APK 的既有 AAR 不是手工修改对象，新的独立核心由源码编译并放在 ZIP。

本地 Debug APK 不使用正式版发布签名，不能声称可覆盖已安装正式版；需使用原发布流程与原签名验证升级，不能让用户卸载丢数据。仅递增预览版版本号，包名/签名策略不变。产物清单、校验和和实际结果记录在交付目录，生成文件不提交。

## 免手机重启更新与三种数据方式

`install.go` 校验固定文件白名单、SHA256/大小、ARM64 PIE、模块 ID，并用新核心重新校验当前快照。待旧进程清理后，在模块目录同一文件系统 rename 切换代码；若正在连接则重启核心，失败尝试回滚。管理器 staging 必须与活动目录不同；SELinux、管理器挂载及断电原子性仍是设备验收项。手机无需重启不等于连接无中断。

`pack.py` 生成不带 APK包及 manifest；`bundle_manager.py` 在 CI 已验证原签名/包名/版本/ABI 后加入同一公开 APK，生成带管理 APK包。仅后者执行 Android package shell 安装，失败不回滚模块，也不删除旧 App 数据。

数据方式现改为安装器选择：音量上循环、音量下确认，默认保留全部；全新安装或仅保留节点/订阅需再次确认。带 APK 包另可选择安装/覆盖更新或跳过，不带 APK 包不操作管理 App。已删除 App 的「模块更新数据」按钮。详情见 [安装器选项](install-options.zh-CN.md)。安装器保存带包指纹和令牌的已确认意图，配套新版 App 首次打开时用 PortableBackup 导出全部数据，再通过 `data prepare` 停止并归档模块配置，Room 事务写入完整空计划或保留节点/分组计划，最后 `data finish` 和令牌确认。路由/其他偏好不保留；不改 Room schema，不 root 操作 App SQLite，不执行 pm clear、不删除内置资源和备份。

App AtomicFile 日志和模块固定路径日志持久化步骤。中断时 App 从备份重复同一计划，模块完成剩余 rename；未完成时 CLI 的连接、配置提交、升级受阻。热更新和标准开机共用请求令牌，完成记录防止同一暂存包在重启后再次重置数据。两个存储域不伪称同一 SQLite 原子事务；恢复机制提供可重入完成及完整备份。模块 `data rollback` 只用于未完成事务的管理员恢复，使用前应先恢复对应 App 完整备份。归档保留敏感凭据且不自动删除，可用 Root 文件管理器复制 App 私有备份，再用已有工具页导入入口恢复。

新增测试覆盖代码切换/损坏拒绝/新核心不兼容/启动失败回滚、禁用和卸载标志、数据准备重入/连接阻断/归档恢复。启动失败测试用注入的生命周期故障，不能替代 Android Root 真机。Android 节点保留与清空使用真实序列化/Room 的仪器测试另行编译，执行结果以设备/CI 记录为准。

## preview.9 安装时序修复

详见 [NetProxy 安装对照](install-reference.zh-CN.md)。preview.9 等待管理器收尾后再热切换，并处理管理器删除安装期文件；该修复不属于 preview.8 的行为。


## Google 联网兼容（PR-C：Root 模块）

该兼容是 Root 模块中的一次性、尽力修复，不依赖 App 常驻或核心自启：系统 `sys.boot_completed=1` 后安排 1 分钟延迟检查；模块热激活成功后，在安装锁释放且新目录已生效时立即检查。启动固定的 Root-only `wanboxctl __internal google-firewall` 子进程失败不会阻断模块启动或更新；子进程会再次确认模块仍启用，检查设置有总超时，可取消。

支持范围严格白名单：RedMagic、努比亚和中兴仅在专用 `zte_fw_gms` 链中，删除 UID 精确匹配 Google Play 服务/商店、且末端动作为 DROP 或 REJECT 的过滤规则；OnePlus/OPPO 仅限识别到 ColorOS 16、当前用户为 0、厂商限制设置满足门禁并且 pin 中的 BPF 程序 tag、关联 map ID、类型和 4 字节键值结构全部与已知布局一致。ColorOS 仅删除目标 UID 对应且值为 `1` 的拒绝条目，保留 BPF 程序与 map。包 UID 必须从 Android 包管理器读取；与非白名单应用共享的 UID 会整体跳过。

未知品牌/ROM、未识别规则、共享 UID、未知 BPF 布局或任一策略门禁不匹配时都不修改。iptables 与 ip6tables 都先完成读取，任一读取失败则两族都不删除；ColorOS 会先检查全部已存在的目标 pin 和程序/map 结构，全部通过后才处理 UID。每次实际删除规则或 map 条目前都会再次核对模块启用/卸载标记。不会清空防火墙链、触碰通用输出/共享/DNS 规则，也不会 flush BPF map；不收集、持久化或发送 HWID。此 PR 不增加 App 开关或状态 UI，Root WUI/诊断呈现另属 PR-D。

回退：撤销 PR-C 并安装回原模块版本即可停用后续兼容逻辑；已删除的精确厂商拦截项不会由代码回滚自动重建。若需恢复厂商拦截行为，应通过厂商网络限制设置重新应用，或重启后核对规则；不要手动 flush 共享链或 BPF map。当前仍需在目标 Root 设备验证实际 OEM 行为，CI 编译/单测通过不等于真机兼容。上游行为对照固定在 [NetProxy 提交 `0c29f0c`](https://github.com/Fanju6/NetProxy-Magisk/commit/0c29f0c56bdbf76f40ec3c5541840e2f3bb5507e)，详细验收要求见 [`openspec/specs/root-module-runtime/spec.md`](../openspec/specs/root-module-runtime/spec.md)。
