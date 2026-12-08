# v3.0.21-preview.7 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.6)。

本版收录 `v3.0.21-preview.6` 之后合入 `main` 的 [PR #173](https://github.com/Wuwan94/wanBoxForAndroid/pull/173) 与 [#174](https://github.com/Wuwan94/wanBoxForAndroid/pull/174)：官方 sing-box 内核升级至 `v1.15.0-alpha.17`，并精简「高级设置」。

### 【内核：官方 sing-box 升级至 v1.15.0-alpha.17】

- [PR #173](https://github.com/Wuwan94/wanBoxForAndroid/pull/173)（合并提交 `91e0d88e0a9f152ad8b905554f03ae20f088c09a`）：内核继续使用 SagerNet 官方仓库，pin 从 `21ce047e` 升至 `fcb5e9cd`；沿用官方校验与兼容补丁机制，把 alpha.16 聚合补丁重建为 alpha.17 版本，仍保留 eBPF、provider/loadbalance、旧 Snell、TLS pin、域名策略、UDP GSO 等兼容路径；TUN 保留 `stack="system"`，不提前移除该字段；Tailscale endpoint 新增 `Reauthenticate`，与新版 daemon RPC 契约一起保留；服务 API 版本为 7。
- 产物：候选 OSS Release 无签名 APK 与模块 ZIP 实测合计 25,328,880 B（24.16 MiB），低于 26 MiB 上限，余量 1,934,096 B。
- 已知边界：Linux 主机上两版独立 `rootbox --url-test` 均在 `interfaceMonitor.Start` 报空指针（alpha.16 对照日志 `A1304483`），是升级前已存在的问题，本版未引入；独立修复不纳入本次候选。

### 【设置：精简高级设置，拆入各设置页】

- [PR #174](https://github.com/Wuwan94/wanBoxForAndroid/pull/174)（合并提交 `55471a494eae396923a297da49038eeeea643bff`）：设置首页不再有「高级设置」这一行；65 个保留项各自归入连接与核心、DNS 设置、网络设置、外观等页面，保留项的键名、默认值与底层行为不变，老备份里的旧设置不丢失、不变义。
- 删除 `performancePriorityMode` 的 UI 与 Android 消费者；旧备份导入时忽略该键，Root 模块侧字段与缺省行为不动。
- 测速三键（`speedTestMode`、`speedTestTimeoutMs`、`simpleDownloadURL`）继续保留存储与 Root 消费路径；正式版保持隐藏，诊断版在网络页尾可见，避免旧用户测速行为变化。
- 验证：JVM 双变体 OSS Debug 与 Preview Debug 各 1046 项通过；`tools` 单测 294 项（293 通过、1 跳过）；androidTest 仅编译通过，未上真机运行。

### 升级与配套

- 版本码 `3.0.21-preview.7 / 2050`：APK `versionCode=10257`，高于已发布 preview.6 的 `10256`；模块码沿用 `2050`，与 preview.6 同模块协议，可成套直升。
- 成套安装：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到 `v3.0.19` 或更早预览时 APK 版本码更低，请先备份再卸载重装。
- 验证范围：PR #173 与 #174 在各自 head 上的 `Verify Android Build` 全绿（#174 run `48055803496` attempt 2）；本版二进制由升版提交门禁与 `Preview Build` 覆盖。
- 未实机验收：Muse 尚未复审；真机点击/落盘、配置快照逐字节对比、旧备份真机恢复、截图、Root 真机矩阵与真实 mTLS 端到端联网仍未实测，本版不宣称这些场景已通过。
- 逐项技术细节见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

---

## 历史归档

### v3.0.21-preview.6 已发布说明

`3.0.21` 预览线第六版（2026-12-06，APK `10256` / 模块 `2050`）：在 preview.5 之上只做稳定性与安全收尾——配置与备份抗损坏读取、图标包解压限额、Clash 控制接口可靠性、提示与线程处理、更新提示改读 `version.json`，内核不变（`SINGBOX_VERSION=v1.15.0-alpha.16`）。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗改挂真实出站链、节点身份磁盘合并、流量按本地时区分日、扫码与 ZIP 导入修复。已被 preview.6 取代，Release 已按单预览策略清理（原链接现为 404），资产快照见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

更早的预览（preview.4 及以前、`3.0.20` 线）只留一句索引，版本码与清理状态见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)历史区与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
