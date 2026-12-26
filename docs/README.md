# wanBoxForAndroid 文档中心

本目录是 wanBox for Android 的工程文档索引。常用入口：[项目主页](../README.md) · [版本对照](./current-version.zh-CN.md) · [当前预览说明](./release-notes-next.zh-CN.md) · [更新日志](../CHANGELOG.md)。

## 版本发布

| 文档 | 内容 |
|:--|:--|
| [current-version.zh-CN.md](./current-version.zh-CN.md) | 发布、源码与版本对照：正式版（`v3.0.22`，上一正式版 `v3.0.19`）与已发布预览（`v3.0.22-preview.9`，上一预览 `v3.0.22-preview.8`）的提交、版本码、四件套 SHA-256 与 `version.json`。 |
| [release-notes-next.zh-CN.md](./release-notes-next.zh-CN.md) | 当前预览发行说明，与根目录 [PREVIEW_NOTES.md](../PREVIEW_NOTES.md) 同源；当前为已发布的 `v3.0.22-preview.9`，历史归档见 [版本对照](./current-version.zh-CN.md) 与 [CHANGELOG](../CHANGELOG.md)。 |
| [release-checklist.zh-CN.md](./release-checklist.zh-CN.md) | 分阶段发布清单：G1–G13 门禁、候选构建 → 核对 → 上架两阶段流程、Fail-Closed 与 30 MiB 体积门禁。 |
| [project-positioning.zh-CN.md](./project-positioning.zh-CN.md) | 项目定位与工程原则：独立分支路线、瘦管理器与 Root 模块承载核心。 |
| [release-evidence/](./release-evidence/) | 发布证据快照（机器可读的 tag、提交、资产字节与 SHA-256）。 |

## 架构与路由

- [b-route-design.md](./b-route-design.md)：B 路由体系设计（多链路出站与规则判定）。
- [app-outbound-routing.zh-CN.md](./app-outbound-routing.zh-CN.md)：基于 UID / 包名的应用级出站分流。
- [route-rule-settings.zh-CN.md](./route-rule-settings.zh-CN.md)：路由规则与偏好设置的数据存储和即时生效链路。
- [input-method-route.zh-CN.md](./input-method-route.zh-CN.md)：输入法等系统服务的出站路由特例。
- [foreground-routing-fixes.zh-CN.md](./foreground-routing-fixes.zh-CN.md)：前台应用聚焦与网络切换期间的路由迁移修复。
- [root-runtime-optimization.zh-CN.md](./root-runtime-optimization.zh-CN.md)：Root 守护进程代次管理、优雅启停与性能调优。
- [settings-cross-process-invalidation-design.zh-CN.md](./settings-cross-process-invalidation-design.zh-CN.md)：跨进程配置失效机制（文件锁与原子状态机）。
- [runtime-efficiency-sync.zh-CN.md](./runtime-efficiency-sync.zh-CN.md)：运行时代次同步开销与内存优化。
- [iteration-modules.zh-CN.md](./iteration-modules.zh-CN.md)：原生 View、路由解耦与后台长任务性能。
- [connected-latency.md](./connected-latency.md)：长连接与活动链路的真实延迟探测。
- [arm64-background-rtt.zh-CN.md](./arm64-background-rtt.zh-CN.md)：ARM64 后台 RTT 往返时延测量。
- [urltest-lifecycle-fix.zh-CN.md](./urltest-lifecycle-fix.zh-CN.md)：URLTest 测速生命周期泄漏修复与超时熔断。
- [anytls-mtls.zh-CN.md](./anytls-mtls.zh-CN.md)：AnyTLS 客户端证书 / 私钥配置与分享链接脱敏。
- [sing-box-1.15-assessment.zh-CN.md](./sing-box-1.15-assessment.zh-CN.md)：上游 sing-box 1.15 新特性与 TUN 协议演进评估。
- [testing/xhttp-xray-interop.md](./testing/xhttp-xray-interop.md)：XHTTP 与官方 Xray 的 loopback 互通记录。
- [testing/xhttp-hardening-regression.md](./testing/xhttp-hardening-regression.md)：XHTTP 入站请求级回归证据。

## 界面与交互

- [ui-redesign-2026-12.zh-CN.md](./ui-redesign-2026-12.zh-CN.md)：2026-12 前端大改（设计系统 Token、设置页 8 分区、设置搜索、i18n 与无障碍），当前界面以此为准。
- [ui-redesign/](./ui-redesign/README.zh-CN.md)：早期界面重构记录（v3.0.8 起，历史）。
- [liquid-glass.zh-CN.md](./liquid-glass.zh-CN.md)：Liquid Glass 视觉规范。
- [ui-consistency.zh-CN.md](./ui-consistency.zh-CN.md)：原生控件行为一致性设计。
- [compact-cards-and-icon-picker.zh-CN.md](./compact-cards-and-icon-picker.zh-CN.md)：紧凑型节点卡片与图标选择器。
- [performance-lifecycle-settings.zh-CN.md](./performance-lifecycle-settings.zh-CN.md)：高频设置项的监听防抖与界面流畅度。
- [vless-xhttp-manual-create.zh-CN.md](./vless-xhttp-manual-create.zh-CN.md)：手动新增 VLESS + XHTTP 节点。
- [vless-protocol-display-labels.zh-CN.md](./vless-protocol-display-labels.zh-CN.md)：VLESS+XHTTP / VLESS·Reality 的展示标签与验证边界。

## 验收、体积与安全审计

- [reports/v3.0.20-preview.2-candidate.zh-CN.md](./reports/v3.0.20-preview.2-candidate.zh-CN.md)：preview.2 候选变更与验收报告（发布证据回填、回填幂等与清理门控设计）。
- [reports/v3.0.13-preview.4-evolution.zh-CN.md](./reports/v3.0.13-preview.4-evolution.zh-CN.md)：preview.4 演进与验收总报告。
- [reports/v3.0.13-preview.3-stability.zh-CN.md](./reports/v3.0.13-preview.3-stability.zh-CN.md)：preview.3 稳定性审查报告。
- [preview3-validation.zh-CN.md](./preview3-validation.zh-CN.md)：preview.3 自动化单测与静态分析数据。
- [preview12-efficiency.zh-CN.md](./preview12-efficiency.zh-CN.md) / [preview13-routing-stability.zh-CN.md](./preview13-routing-stability.zh-CN.md)：早期预览专项实测。
- [apk-size-report-20261028.md](./apk-size-report-20261028.md)：内核符号裁剪依据（`.gopclntab` 与 Deflate-9 实测）。
- [size-report-final.md](./size-report-final.md)：双产物体积核算（报告按当时 25 MiB 核算；现行门禁为 30 MiB / 31,457,280 B，以 `tools/size_budget.py` 为准）。
- [audit-security-lifecycle.md](./audit-security-lifecycle.md)：Manifest 导出组件白名单与生命周期安全。
- [ghsa-q6pm-rh93-9hr5-audit.zh-CN.md](./ghsa-q6pm-rh93-9hr5-audit.zh-CN.md)：GHSA-q6pm-rh93-9hr5 同类面排查（备份导入、插件执行、订阅与分享链接）。
- [portable-backup-and-batch-test.zh-CN.md](./portable-backup-and-batch-test.zh-CN.md)：便携式备份跨版本互通与批量测试方案。
- [upstream-network-review.zh-CN.md](./upstream-network-review.zh-CN.md)：上游网络栈修复与 wanBox 集成点审查。
- [upstream-sync-2026-11.zh-CN.md](./upstream-sync-2026-11.zh-CN.md)：NetProxy-Magisk v8.7.0→v8.7.2 与 OwnBoxForAndroid v26.11.24.6-preview 同步评估。
- [borrow-review-2026-11.zh-CN.md](./borrow-review-2026-11.zh-CN.md)：2026-11 借鉴项 F1–F5 总对照（Husi / Throne / NekoBox）。
- [reference-stability-review.zh-CN.md](./reference-stability-review.zh-CN.md) / [alpha10-integration-audit.zh-CN.md](./alpha10-integration-audit.zh-CN.md)：第三方内核引用稳定性审查。
- [target-sdk-36-assessment.zh-CN.md](./target-sdk-36-assessment.zh-CN.md) / [toolchain-followup.zh-CN.md](./toolchain-followup.zh-CN.md)：Target SDK 36 与构建工具链演进跟踪。
- [ownbox-v26.12.12-pr5.zh-CN.md](./ownbox-v26.12.12-pr5.zh-CN.md)：OwnBox v26.12.12 PR-5 工具箱与关于页说明。

## 配置、重建与体积基线

- [config/](./config/README.zh-CN.md)：经 CI 校验的核心运行配置示例（`local-proxy.json`、`tun-fakeip.json` 等）。
- [config/README.zh-CN.md](./config/README.zh-CN.md)：配置示例说明、组探测时限与策略组拨号行为边界。
- [rebuild/](./rebuild/)：重建与体积基线（[BASELINE-AUDIT.md](./rebuild/BASELINE-AUDIT.md)、[DEDUP-FEASIBILITY.md](./rebuild/DEDUP-FEASIBILITY.md)、[FULL-REBUILD-DELTA.md](./rebuild/FULL-REBUILD-DELTA.md)、`size-baseline.json`）。

## 历史归档

以下文档仅作历史背景，不代表当前实现。

- [APP_ID_MIGRATION.md](./APP_ID_MIGRATION.md)：应用包名迁移记录。
- [RELEASE_3.0.3.zh-CN.md](./RELEASE_3.0.3.zh-CN.md)：v3.0.3 历史发布说明。
- [installer-data-recovery.zh-CN.md](./installer-data-recovery.zh-CN.md)：旧版安装器数据恢复与迁移方案。
- [selective-ownbox-2.9.9.zh-CN.md](./selective-ownbox-2.9.9.zh-CN.md)：OwnBox 2.9.9 差异化特性归档。
- [preview3-version-evidence.json](./preview3-version-evidence.json)：早期自动化测试的机器可读证据基线。

## 社区与治理

- [CONTRIBUTING.md](../CONTRIBUTING.md)：贡献指南（架构红线、30 MiB 体积门禁、本地单测与提交约定）。
- [SECURITY.md](../SECURITY.md)：安全策略、威胁模型与私密漏洞报告。
- [PULL_REQUEST_TEMPLATE.md](../.github/PULL_REQUEST_TEMPLATE.md)：PR 审查模板与自查清单。
