# v3.0.20-preview.2 发行说明

**状态：已发布的稳定性预览版。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；官方 sing-box 内核与 `SINGBOX_VERSION` 未改。

本版是 `3.0.20` 预览线的第 2 版：在 `v3.0.19` 正式版的基础上，带上 `v3.0.20-preview.1` 的 GeoSite 规则库前移，以及这次新收的 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)（合并提交 `1c63610b`）。

### 【本版更新】

1. **每个订阅组都能看到「上次更新」结果** —— 分组设置页新增「上次更新」区块，写清更新时间、结果（成功 / 部分成功 / 失败）以及已更新、失败、跳过的节点数，点开还能看最多 10 条原因。手动刷新、后台定时刷新和补跑都会记录，每组只留最新一次，从没刷新过显示「未更新」；取消刷新不会覆盖上一次结果，早发起、晚返回的请求也盖不掉新结果。只存数字和原因类别，订阅链接、参数、凭据和完整异常都不落盘，也不进便携备份。
2. **订阅刷新取消就真停，报错不再带链接** —— 手动刷新、后台定时刷新和补跑在取消时会向上传递并立刻停下，不再被当成「服务不可用」继续跑或误记成一次失败。报错收成固定几类（超时、连不上、TLS 错误、不是 HTTPS、没有节点、未知），界面和日志都不再带原始地址或异常原文；同时删掉了 17 处会把整条节点链接（含凭据）写进调试日志的代码。
3. **Geo 规则数据改成整组切换** —— GeoIP、GeoSite 和来源记录现在当作一个不可变的整体，全部校验通过才一次换过去。更新失败不会再留下半新半旧的规则，旧的那组在切换完成前一直能用；打包时只读一次当前组，固定版本与 SHA-256 校验照旧，不接受 latest 地址。
4. **发布与测试门禁补齐（不改 App 行为）** —— 修正 `settings.gradle.kts` 的 core 模块目录映射，`:core-domain:test` 以前在 CI 里一直空跑，现在 30 个用例真的执行；Root WebUI 检查改为对着真实模块 ZIP 跑，缺实包直接判红；旧预览清理加了门控（确认已发布、tag 等于批准提交、四件套一致、文档回填已生效才允许删）；另加一组「操作 / 导出事件」交错的生命周期测试。

本版不含、继续顺延：手动批量导入逐项报告（PR #123）、借鉴项 F1–F5 总对照（PR #124）、节点卡片延迟 / 出口 IP / 速度分列（PR #126），以及依赖 #126 的刷新滞后优化。Shadowquic 只做评估，不加协议。

### 【升级与边界】

- **版本码**：APK `versionCode=10232`、Root 模块码 `2046`（源码预览线 `PRE_VERSION_NAME=3.0.20-preview.2`、`PRE_VERSION_CODE=2046`，由 `tools/version_code.py` 派生），严格高于 `v3.0.20-preview.1`（`10226 / 2045`）与 `v3.0.19`（`10220 / 2044`），同包名同签名，可直接覆盖安装。
- **成套安装**：管理器 APK 与 Root 模块必须取自同一个 Release，不要跨版本混用；推荐刷「模块 + 管理器」合一包。
- **回退**：换回正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19) 的 APK 与配套模块（模块码 `2044`）成套重装；版本码更低，请先导出备份再卸载重装。
- **验证范围**：PR #128 的 `Verify Android Build` run `46286649633`（head `535261d6`）全绿，含 debug 与 release 模拟器插桩和真实普通模块 ZIP 的 WebUI 专项；`Verify Core` run `46286649561` 通过。发布由 `Preview Build` run `46295535394` 完成，tag 与发布 job 的 `APPROVED_SHA` 同为 `4c0d93a60145bbd15a0eb9b7ce6f55abed12ffeb`。
- **未实测**：Root 真机矩阵（Magisk / KernelSU / APatch）、KernelSU / APatch 里真实打开网页控制台、真实 mTLS AnyTLS 服务端握手、部分 OEM 的 Google 联网兼容，以及「上次更新」区块在大字号和 Android 14 / 15 手势下的实机表现。自动化不代替真机验证，本版仍是预览，不晋升正式版。

### 四件套（GitHub Release API 回读）

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.20-preview.2-arm64-v8a-release.apk` | 6396271 | `0536cf4c426db07a076e1f70b8d6f75bc367000dabe0122ad45b23daad545cb9` |
| `wanbox-root-module-arm64-v8a.zip` | 18333510 | `4e768c6be3c55d0406acc6f2cf996d2ade78fc14f09f6c18392d64a775af63af` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 24000503 | `dd621c0c04624e2e83db7c03a4a51f0014311e3cee13a55081311b3273c993a1` |
| `SHA256SUMS` | 333 | `2ca613d15e33f7b963c9d8905d793e475d90d9fe5accbcc7ffe1d17b153d9a05` |

APK + 普通 Root 模块合计 `24729781` B（23.58 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.20-preview.2` / `2046`。

---

## 历史归档

### v3.0.20-preview.1 已发布说明

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，2026-11-28 发布，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。资产与 SHA-256 见[版本对照](./current-version.zh-CN.md)，逐个 PR 的脉络见 [CHANGELOG.md](../CHANGELOG.md)；更早各版的已发布说明同样只保留在这两处，不在本文件重复堆叠。
