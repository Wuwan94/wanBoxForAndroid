# preview.3 内核与 TUN 迁移评估

核对日期：2026-11-08（Asia/Shanghai）。只评估，不升级内核、不更改默认配置。

## 版本与结论

- 本仓库固定 `v1.15.0-alpha.13-reF1nd`，源码提交 `17397d022647b73378705e1f91ff031dddaaec21`。
- 本次通过 GitHub releases API 核对 SagerNet/sing-box：最新 1.15 预览仍为 `v1.15.0-alpha.13`（2026-10-24）；另有稳定 1.14.4，并非 1.15 稳定版。reF1nd/sing-box tags 中仍为同一 alpha.13-reF1nd 提交，未发现 alpha.13 之后的新 1.15 预览。
- 结论：preview.3 沿用固定 fork。不要因上游有较低版本号的稳定版便降级，也不把 alpha 宣称稳定。固定提交不会自动获得未来上游修复；每次发行重新核对。

## 新栈与 stack 弃用

官方 1.15 日志/迁移说明：sing-tun 自研 TCP/IP 栈通过移除 `stack` 启用；旧字段于 1.15 弃用，计划 1.17 移除。官方性能描述不是 wanBox 的测量结果。

源码核对：`ConfigBuilder.kt` 当前 `TUN_STACK="system"`，生成配置显式写入此值；`docs/config/tun-fakeip.json` 示例仍写 `mixed`。因此现有配置没有迁移到省略字段的新栈，不能称已经使用新栈；文档示例也不是实际生成配置的依据。现有构建标签默认不含 gVisor，不应随手将运行默认改成 mixed 或重新加大内核。

未来单独迁移需要：审计 fork 的新栈代码与构建标签，生成配置省略字段后通过 sing-box check，覆盖 TCP/UDP/DNS/IPv6、分应用 UID、Root 启停清理、网络切换、URLTest 首连及全员失效；同条件测量 CPU/内存/耗电/吞吐后再决定。旧备份保留原值与键，明确转换策略，不删设置。当前版本不做此迁移。

## Android auto_redirect

官方 1.15-alpha.1 已宣布 Android 经图形客户端 root service 或 root shell 完整支持 auto_redirect。wanBox 是 Root 模块拥有生命周期，不是普通 VPN 客户端。

源码核对：`ConfigBuilder.kt` 对 Root TUN 已生成 `auto_redirect=true`（非 Root 不写），并非本轮新增；静态示例中 false 不能据此推断运行默认关闭。此评估不改变这一既有行为。上游支持不等于 wanBox 的 Magisk/KernelSU/APatch 矩阵已通过；尚未做真机回归。需核对设备路由/防火墙能力、UID排除及清理流程，不能与现有重定向规则叠加后未经验证就称可用。

## 来源与边界

- https://github.com/SagerNet/sing-box/releases
- https://github.com/reF1nd/sing-box/tags
- https://sing-box.sagernet.org/changelog/
- https://sing-box.sagernet.org/migration/

本次结论由版本列表、固定提交和配置源码核对得到；不代表实际网络/Root 设备测试。没有启用 MASQUE、Tailcat、多内核或 VPN 回退。


## preview.7 复核（2026-12-23）

- 当前仓库固定 `v1.15.0-beta.4`；上游已出现 `v1.15.0-beta.5`（`ec013e24c229f04e61fe99d8e93d50af51798e98`），但现有 379 文件兼容补丁在 beta.5 上 `git apply --check` 有 16 处失败（dialer/httpclient/tls/option/tailscale 等），本轮不盲目升级，保留 beta.4。
- 结论仍为「保留 `system` 并写明 1.17 迁移期限」：裁剪内核未验证省略 `stack` 后的新栈初始化，也缺少真机 TCP/UDP/DNS/IPv6、分应用 UID、Root 启停清理、网络切换、URLTest 与性能对比；待主人确认并完成验证后再迁移。
- `DataStore.tunImplementation` 未被读取的迁移代码已删除；DocsFragment 改称固定 sing-tun（system 栈），不再把 system 栈描述为 1.15 新栈。

## beta.5 阶段 3 复核与迁移（2026-12-24）

- **结论**：迁移到 sing-box 1.15 新 Go TUN 栈，生成配置不再写已弃用的 `stack` 字段；Root / 非 Root TUN 路径不变。
- **上游语义差异**：beta.5 的 `tun.NewStack` 在 `stack == ""`（或 `"go"`）时选择 `NewGo` 自研 Go 协议栈；`gVisor` 依赖已移除（`with_gvisor` 不再参与构建），旧 `stack="gvisor"/"mixed"` 在未编译 gVisor 时回退到默认栈。旧 `stack="system"` 仍可被上游接受但会触发弃用报告，计划 1.17 移除。`auto_redirect` 在栈创建前独立校验（要求 `auto_route` 且仅 Linux），不依赖旧 system 栈；`mtu=9000` 小于 `49152`，上游自动启用 GSO；`strict_route`、UID 过滤与 `auto_route` 字段语义保持不变。`auto_redirect_tproxy_mark` 已在 beta.5 删除，wanBox 生成侧未使用该字段。
- **迁移策略**：wanBox 不持久化内核 JSON，连接/导出时由 `ConfigBuilder` 从设置重新生成，因此不存在旧配置文件改写；生成侧省略 `stack` 即等价迁移到新栈。Throne 桌面备份中的旧 `vpn_impl`（system/gvisor/mixed）继续映射为固定的 `SING_TUN` 实现值，不保留旧栈选择；无法识别的值不写入实现字段，也不会触发静默直连。`docs/config/tun-fakeip.json` 模板同步移除 `stack: "mixed"`。
- **fail-closed 复核**：核心不可达报错、黑洞守护、订阅专用入站、回环绑定不依赖 TUN 栈选择；`ConfigBuilderLoadBalanceTest` 断言生成配置与序列化结果均不含 `stack`，`RootModuleContractTest` 继续锁定 Root TUN 的 `auto_redirect` 生成。CI 的 libcore/app 测试与 `sing-box check` 作为本阶段验收。未做真机性能测量，不宣称新栈性能优于旧栈；回退方式为装回 preview.7 成套包。
