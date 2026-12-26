<div align="center">
  <img src="docs/logo.png" alt="wanBox for Android" width="96" height="96" />

  <h1>wanBox for Android</h1>

  <p><strong>Root 设备上的系统级代理：界面归 App，代理归模块。</strong></p>

  <p>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22"><img src="https://img.shields.io/badge/Stable-v3.0.22-14B8A6?style=flat-square&labelColor=0F172A" alt="Stable v3.0.22" /></a>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9"><img src="https://img.shields.io/badge/Preview-v3.0.22--preview.9-F59E0B?style=flat-square&labelColor=0F172A" alt="Published preview v3.0.22-preview.9" /></a>
    <a href="https://www.gnu.org/licenses/gpl-3.0"><img src="https://img.shields.io/badge/License-GPL--3.0-64748B?style=flat-square&labelColor=0F172A" alt="GPL-3.0 License" /></a>
  </p>

  <p>
    <b><a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/latest">下载正式版</a></b> ·
    <a href="#下载">选包与安装</a> ·
    <a href="#它怎么工作">它怎么工作</a> ·
    <a href="#常见问题">常见问题</a> ·
    <a href="#english">English</a>
  </p>

  <p><sub>Android 12+ · arm64-v8a · Magisk / KernelSU / APatch</sub></p>
</div>

> **版本发布**：当前已发布正式版为 [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)，已发布预览版为 [v3.0.22-preview.9](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9)。上一正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)、[v3.0.17](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.17)、[v3.0.14](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.14) 与 [v3.0.11](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.11) 保留可回退。

Published releases: stable v3.0.22 and preview v3.0.22-preview.9.

---

## 为什么是 wanBox

| | |
|:--|:--|
| **不占 VPN 位** | 不走 `VpnService`，状态栏没有钥匙图标，也不跟其他 VPN 类应用抢位置。 |
| **管理器退了也不断** | sing-box、TUN 与策略路由由 Root 模块托管，App 被杀、被清后台都不影响连接。 |
| **失败就停，不偷偷直连** | 更新检查与测速只走本机 `127.0.0.1` 入口；切换节点先挂黑洞守卫，5 秒探测不过自动回滚。 |
| **轻** | 管理器 APK 约 6 MiB、不含原生核心；APK + 模块受 30 MiB 硬门禁约束。 |

wanBox 只提供客户端与模块，不内置、也不提供任何订阅或节点。

## 下载

所有安装包都在 [GitHub Releases](https://github.com/Wuwan94/wanBoxForAndroid/releases)：`latest` 是正式版，预览版单独一页。

| 渠道 | 正式版 | 尝鲜预览 |
|:--|:--|:--|
| 版本 | [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)（非 prerelease） | [v3.0.22-preview.9](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9)（prerelease） |
| 版本码 | APK `10275` · 模块码 `2055` | APK `10274` · 模块码 `2053` |
| 体积 | APK 6.37 MiB · 模块 19.71 MiB · 合一包 25.39 MiB | APK 6.37 MiB · 模块 19.70 MiB · 合一包 25.39 MiB |

**选哪个包**

- **合一包（推荐）** `wanbox-root-module-with-manager-arm64-v8a.zip`：模块 + 管理器，一次刷好。
- **只更新管理器** `wanBoxForAndroid-3.0.22-arm64-v8a.apk`（预览版文件名为 `wanBoxForAndroid-<版本>-arm64-v8a-release.apk`）：前提是已装同版模块。
- **只更新模块** `wanbox-root-module-arm64-v8a.zip`：内核与 `wanboxctl`。

**安装**

1. 从同一个 Release 页下载合一包，安装前可用页内 `SHA256SUMS` 校验。
2. 在 Magisk / KernelSU / APatch 里本地刷入，重启手机。
3. 打开管理器，导入订阅或节点配置，启动。

> ⚠️ **APK 与模块必须来自同一个 Release。** 管理器不含核心，启动前会校验模块的配套协议与模块码，不配套会直接提示「请从同一 Release 成套更新」。回退请成套换回正式版。

<!-- wanbox:published-preview-details:begin -->
<details>
<summary><strong>尝鲜预览 · v3.0.22-preview.9</strong>（与正式版并行发布，各自成套使用）</summary>
<br />

`Preview Build` [run `51769714766`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51769714766) 于 Fri 2026-12-25 6:21 PM CST (UTC+08:00) 发布本版；tag 与发布 job 的 `APPROVED_SHA` 同为 `0979268095548583206110d4d91ad1353976d1db`。本段由已验证的发布证据生成，逐项改动、边界与真机验证状态见 [PREVIEW_NOTES.md](PREVIEW_NOTES.md)。

| 资产 | 文件名 | 体积 |
|:--|:--|--:|
| 瘦身管理器 APK（`versionCode=10274`） | `wanBoxForAndroid-3.0.22-preview.9-arm64-v8a-release.apk` | 6.37 MiB |
| Root 模块 ZIP（模块码 `2053`） | `wanbox-root-module-arm64-v8a.zip` | 19.70 MiB |
| 模块 + 管理器合一 ZIP | `wanbox-root-module-with-manager-arm64-v8a.zip` | 25.39 MiB |

- 下载：[v3.0.22-preview.9 Release](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.9)
- 直链（合一包）：[wanbox-root-module-with-manager-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.9/wanbox-root-module-with-manager-arm64-v8a.zip)
- 直链（管理器 APK）：[wanBoxForAndroid-3.0.22-preview.9-arm64-v8a-release.apk](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.9/wanBoxForAndroid-3.0.22-preview.9-arm64-v8a-release.apk)
- 直链（Root 模块）：[wanbox-root-module-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.9/wanbox-root-module-arm64-v8a.zip)
- 直链（SHA-256 清单）：[SHA256SUMS](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.9/SHA256SUMS)
- 校验：同一 Release 页的 `SHA256SUMS`（APK 与两个模块包逐行对得上，安装前先 `sha256sum --check`）。
- 回退：换回正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19) 的 APK 与配套模块（模块码 `2044`）成套重装，不要跨 Release 混用。

四件套经发布证据核对（Release asset digest、公开 `SHA256SUMS` 与下载回读一致）：APK `6682118` B / `f6678402…a2cfbc04`、普通 Root ZIP `20657987` B / `de8b779f…9bb65fc7`、合一 ZIP `26618631` B / `8ca48eaf…06a4e141`、`SHA256SUMS` `412` B / `e237e5f5…701352a9`。APK + 普通模块合计 `27340105` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。

</details>
<!-- wanbox:published-preview-details:end -->

## 它怎么工作

```mermaid
flowchart LR
    APP["管理器 APK<br/>Material 3"] -->|只读状态 · token| BUS["127.0.0.1<br/>回环通道"]
    APP -->|变更 · su| CTL["wanboxctl"]
    BUS --> SUP["Root 模块<br/>supervisor"]
    CTL --> SUP
    SUP --> SB["sing-box"] --> TUN["TUN + auto_route"]
    SUP -.->|切换间隙| G["黑洞守卫"]
```

- **管理器**：Kotlin · Material 3，只经回环读状态，所有变更走 `wanboxctl`。
- **Root 模块**：负责启停、5 秒 Canary 看门狗、cgroup 内存限额与规则下发；退出和卸载时清净规则。
- **内核**：已发布预览 `v3.0.22-preview.9` 为官方 sing-box `v1.15.0-beta.6`（commit `ad93cbc1`，加仓库内兼容补丁 `sing-box-beta6-wanbox-compat.patch`）；上一预览 `v3.0.22-preview.8` 为 `v1.15.0-beta.5`；正式版 `v3.0.22` 同为官方 `v1.15.0-beta.6`，上一正式版 `v3.0.19` 为 `v1.15.0-alpha.13-reF1nd`。以对应 tag 下的 `nb4a.properties` 为准。

## 常见问题

<details>
<summary><strong>为什么没有 VPN 钥匙图标？</strong></summary>
<br />
wanBox 不走 <code>VpnService</code>：Root 模块在内核层建 TUN，由 sing-box 的 <code>auto_route</code> 接管路由，所以不占 VPN 位，也不会被系统当成普通 VPN 应用清掉。
</details>

<details>
<summary><strong>更新或测速提示「本地代理未就绪」？</strong></summary>
<br />
这是 Fail-Closed 在生效：这些请求只发往 <code>127.0.0.1</code>，代理没起来就直接失败、绝不直连。先用快捷磁贴或管理器启动服务即可。
</details>

<details>
<summary><strong>提示 App 与模块不配套？</strong></summary>
<br />
管理器和模块从同一个 Release 页成套下载重装即可。预览渠道从 <code>v3.0.22-preview.9</code> 起会校验配套协议版本与模块码，跨版本拼装会被明确拦下，而不是静默出错。
</details>

## 文档与反馈

| | |
|:--|:--|
| [技术文档中心](docs/README.md) | 架构、路由、界面规范与验收报告 |
| [版本对照](docs/current-version.zh-CN.md) | 各版本提交、版本码与资产 SHA-256 |
| [预览说明](PREVIEW_NOTES.md) · [更新日志](CHANGELOG.md) | 当前预览内容与逐版变更 |
| [发布清单](docs/release-checklist.zh-CN.md) | 门禁与两阶段发布流程 |
| [贡献指南](CONTRIBUTING.md) · [安全策略](SECURITY.md) | 参与开发与漏洞报告 |
| [Telegram @OwnBoxs](https://t.me/OwnBoxs) · [Issues](https://github.com/Wuwan94/wanBoxForAndroid/issues) | 交流与问题反馈 |

<a id="english"></a>
<details>
<summary><strong>English</strong></summary>

### wanBox for Android

A root-first proxy for Android: a thin Material 3 manager (~6 MiB, no native core) on top of a Magisk / KernelSU / APatch module that owns sing-box, the TUN interface and `auto_route` policy routing.

- **No `VpnService`:** no VPN key icon, and the connection survives the manager being killed.
- **Fail-Closed:** update checks and latency probes only go through `127.0.0.1`; a blackhole guard covers node switches and a failed 5-second canary rolls back.
- **Matched pairs only:** the manager checks the module's config protocol and version code; take the APK and the module from the same release.

Requirements: Android 12+ (API 31+), `arm64-v8a`, root via Magisk / KernelSU / APatch. Downloads are on [GitHub Releases](https://github.com/Wuwan94/wanBoxForAndroid/releases).

</details>

---

<div align="center">
  <sub>基于 <a href="LICENSE">GPL-3.0</a> 开源 · 不内置任何代理订阅</sub>
</div>
