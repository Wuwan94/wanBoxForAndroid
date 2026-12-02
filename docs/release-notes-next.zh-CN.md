# v3.0.20-preview.4 发行说明

**状态：已发布的稳定性预览版。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.20-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.20-preview.4)。本版内核仍为 `v1.15.0-alpha.13-reF1nd`，官方 sing-box 内核与 `SINGBOX_VERSION` 未改；主线内核升级见文末「下一预览口径」。

本版收录 `.3` 发布之后合入 `main` 的 [PR #126](https://github.com/Wuwan94/wanBoxForAndroid/pull/126)（合并提交 `c958c58e7eda3441889de649dc5839bc0e7a0c95`，节点卡片测试结果分列）与 [PR #124](https://github.com/Wuwan94/wanBoxForAndroid/pull/124)（合并提交 `87544626b4e3c0586919de2a823120d45be0c25e`，2026-11 借鉴项总对照，纯文档）。

### 【新功能：节点卡片把延迟、出口 IP、速度分开展示】

- 节点卡片上的测速结果不再挤成一行：延迟、出口 IP、下载 / 上传速度各占一项，一眼就能分清是延迟高还是线路慢。
- 出口 IP 只在「当前正在用的节点」上显示，直接取 App 本来就有的落地 IP 结果（60 秒缓存），不额外发请求、不加新的 IP 查询服务；其他节点和没连上时这一项直接省略。
- 切换节点或从后台回到主界面时会重新读一次，出口 IP 跟着换，不会把上一个节点的旧结果显示在新节点上。
- 补了 5 条展示层单测和主规范条目，锁住「非当前节点不显示出口 IP」这条边界。

### 【文档：2026-11 借鉴项总对照】

- 新增 [docs/borrow-review-2026-11.zh-CN.md](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/borrow-review-2026-11.zh-CN.md)，把这一轮参考 Husi / Throne / NekoBox 的 F1–F5 逐项结论、证据与落点 PR 记在一处：F1 安全面不可达（只记录证据）、F3 已等价关闭、F5 Shadowquic 只评估；F4 的落点 PR #123 仍未合入，顺延下一版。
- 本项只动文档，不改代码。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.20-preview.4` / `PRE_VERSION_CODE=2048`，由 `tools/version_code.py` 派生 APK `versionCode=10244`、Root 模块码 `2048`，高于已发布预览 `.3` 的 `10238 / 2047` 与正式版 `v3.0.19` 的 `10220 / 2044`。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到正式版 `v3.0.19` 时，APK 版本码更低，请先备份再卸载重装。
- **验证范围**：PR #126 在 head `ca5a4709` 的 `Verify Android Build` run [46152289768](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46152289768) 全绿，PR #124 在 head `82e23ac2` 的 run [46152339818](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46152339818) 全绿；两个合并提交（`8754462` / `c958c58`）本身没有单独的 Android 构建 run，本版二进制由升版 PR 的门禁与 `Preview Build` 覆盖。
- **未实机验收**：节点卡片在真机上的排版、双栈 IP / 长国家码与窄屏折行尚未实机验收；Root 真机矩阵也未执行，本版不宣称这些场景已通过。


### 【下一预览口径：`.4` 发布后已合入 `main`、尚未进入任何已发布版本】

以下改动在 `v3.0.20-preview.4`（tag `650185d7`）之后合入 `main`，不在本版已发布资产里，下一预览升版时再写成该版说明：

- **[PR #123](https://github.com/Wuwan94/wanBoxForAndroid/pull/123)**（合并提交 `b605ace1007ee5e8b1ffdaf7cc05c03bdbc26406`，F4）：手动批量导入（剪贴板、文件、扫码）逐项报告失败项——显示「成功 N 条，失败 M 条」并列出每条的序号、类型、节点名与原因；订阅更新路径的返回值不变。
- **[PR #138](https://github.com/Wuwan94/wanBoxForAndroid/pull/138)**（合并提交 `2a60d45a2070b014152f734fdd005d9ae0212f05`）：底部导航只显示图标、隐藏可见文字标签；四个菜单标题保留，继续作为无障碍描述。
- **[PR #139](https://github.com/Wuwan94/wanBoxForAndroid/pull/139)**（合并提交 `2b3c37154137f36fa1c8fe0bcf739d59ae870136`）：内核由 `v1.15.0-alpha.13-reF1nd` 升级为官方 sing-box `v1.15.0-alpha.16` 加仓库内可复核兼容补丁（`SINGBOX_VERSION=v1.15.0-alpha.16`，详见 `openspec/changes/upgrade-sing-box-alpha16/`）。
- **边界**：评审发现的移植遗留问题（默认 TLS / uTLS 路径的证书固定、旧配置 `domain_match_strategy` 兼容、Clash WireGuard `peers` 写法导入）另有修复 PR 跟进；Root 真机矩阵、真实 mTLS / 证书固定端到端联网、底部导航 TalkBack 均未真机实测。

---

## 历史归档

### v3.0.20-preview.3 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 3 版，收录 [PR #132](https://github.com/Wuwan94/wanBoxForAndroid/pull/132)（主界面底部导航自行处理系统底部 inset）；APK `versionCode=10238`、Root 模块码 `2047`。该版 Release 与 tag 已按单预览策略清理（原链接现为 404），说明保留在 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.20-preview.2 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 2 版，收录 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)；APK `versionCode=10232`、Root 模块码 `2046`。该版 Release 与 tag 已在 `.3` 发布后由清理门控删除（原链接现为 404），历史说明与资产快照只留在[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md) 与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.1 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。该版 Release 与 tag 已随 `.2` 发布清理（原链接现为 404）；历史说明见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，更早各版脉络见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
