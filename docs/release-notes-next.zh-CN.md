# v3.0.21-preview.6 发行说明

**状态：已发布的稳定性预览版。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；本版在 preview.5 之上只做稳定性与安全收尾，没有新功能，已发布资产仍使用 `SINGBOX_VERSION=v1.15.0-alpha.16`。

- **下一预览版的内核升级（尚未发布）**：主线升级至官方 sing-box `v1.15.0-alpha.17`（`fcb5e9cd`），并迁移仓库内的 wanBox 兼容补丁。

- **配置与备份更抗损坏数据**：读到被截断、长度异常或被改过的配置与备份时直接失败，不再越界读取，也不会留下半截数据；正常备份与恢复不受影响。
- **图标包解压更安全**：异常压缩包（条目超大或条目过多）在写盘前就被拦下，不会把图标库写坏。
- **Clash 控制接口更可靠**：管理器自己挑一个空闲的本机端口并记住；发控制密钥前先确认监听者就是正在跑的核心，旧模块或来路不明的监听者一律不发，并直接提示升级模块。
- **提示不再丢、卡顿更少**：配置构建的提示改在应用级作用域发出，切页或转屏后该看到的还在；数据库读写移出主线程，偏好变更回到主线程并隔离异常。
- **更新提示更准**：更新检查改读 `version.json`，候选版本不高于已安装版本时不再误报。

上一版 preview.5 的订阅拉取安全、看门狗链归属、节点状态合并、流量分日统计与扫码/导入修复，本版全部包含。

### 升级与配套

- 版本码 `3.0.21-preview.6 / 2050`：APK `versionCode=10256`，高于已发布 preview.5 的 `10255`；模块码沿用 `2050`，与 preview.5 同模块协议，可成套直升。
- 最低 Root 模块码 `2050`：管理器与模块须取自同一 Release 成套安装，旧模块会收到升级提示、不发控制密钥。
- 验证边界：`Verify Android Build` 与 `tools` 单测全绿；未做 Root 真机验证，Root 真机矩阵与真实 mTLS 端到端联网仍未实测。
- 逐项技术细节见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

---

## 历史归档

### v3.0.21-preview.5 已发布说明

`3.0.21` 预览线第五版（2026-12-05，APK `10255` / 模块 `2050`）：订阅拉取安全加固、看门狗改挂真实出站链、节点身份磁盘合并、流量按本地时区分日、扫码与 ZIP 导入修复。已被 preview.6 取代，Release 已按单预览策略清理（原链接现为 404），资产快照见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

更早的预览（preview.4 及以前、`3.0.20` 线）只留一句索引，版本码与清理状态见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)历史区与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
