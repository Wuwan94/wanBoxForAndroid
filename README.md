<div align="center">
  <img src="docs/logo.png" alt="wanBox for Android" width="96" height="96" />

  <h1>wanBox for Android</h1>

  <p><strong>不占 VPN 位的 Root 系统级代理 · 界面归 App，代理归模块。</strong></p>

  <p>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22"><img src="https://img.shields.io/badge/Stable-v3.0.22-14B8A6?style=flat-square&labelColor=0F172A" alt="Stable v3.0.22" /></a>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3"><img src="https://img.shields.io/badge/Preview-v3.0.23--preview.3-F59E0B?style=flat-square&labelColor=0F172A" alt="Published preview v3.0.23-preview.3" /></a>
    <a href="https://www.gnu.org/licenses/gpl-3.0"><img src="https://img.shields.io/badge/License-GPL--3.0-64748B?style=flat-square&labelColor=0F172A" alt="GPL-3.0 License" /></a>
  </p>

  <p>
    <b><a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/latest">下载正式版</a></b> ·
    <a href="#下载与安装">下载与安装</a> ·
    <a href="#工作原理">工作原理</a> ·
    <a href="#常见问题">常见问题</a> ·
    <a href="#english">English</a>
  </p>

  <p><sub>Android 12+ · arm64-v8a · Magisk / KernelSU / APatch · 官方 sing-box v1.15.0-beta.6</sub></p>
</div>

> **当前版本**：当前已发布正式版为 [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)，已发布预览版为 [v3.0.23-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3)（回退可选旧正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)，最后一个旧协议栈版本）。

Published releases: stable v3.0.22 and preview v3.0.23-preview.3.

---

## 核心特性

| 特性 | 说明 |
|:--|:--|
| **不占 VPN 位** | 不走 `VpnService`，状态栏没有钥匙图标，也不与其他 VPN 应用冲突。 |
| **杀后台不断流** | 核心与路由由 Root 模块托管，管理器被系统清理后代理照常运行。 |
| **失败就停，不偷直连** | 测速与更新检查只走本机 `127.0.0.1`；切节点时挂黑洞守卫，5 秒探测失败自动回滚。 |
| **轻巧成套** | 管理器 APK 约 6.5 MiB（不含核心），与模块一起严格控制在 30 MiB 预算内。 |

> wanBox 只提供客户端与 Root 模块，不内置也不提供任何节点或订阅。

## 下载与安装

前往 [GitHub Releases](https://github.com/Wuwan94/wanBoxForAndroid/releases) 下载，建议优先选 **合一包**：

| 渠道 | 正式版 | 尝鲜预览 |
|:--|:--|:--|
| 版本 | [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22) | [v3.0.23-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3)（prerelease） |
| 版本码 | APK `10275` · 模块 `2055` | APK `10293` · 模块码 `2058` |
| 体积 | 合一包 25.39 MiB（APK 6.37 / 模块 19.71） | APK 6.53 MiB · 模块 19.71 MiB · 合一包 25.59 MiB |
| 推荐人群 | 日常主力稳定使用 | 尝鲜新修复与依赖更新 |

**3 步上手**

1. 在同一个 Release 页下载 **`wanbox-root-module-with-manager-arm64-v8a.zip`**（安装前可用同页 `SHA256SUMS` 校验）。
2. 打开 Magisk / KernelSU / APatch 本地刷入并重启。
3. 打开管理器，导入订阅或节点后直接启动。

只更新单包时：已装同版模块可用独立 APK（正式版 `wanBoxForAndroid-3.0.22-arm64-v8a.apk`，预览版 `wanBoxForAndroid-3.0.23-preview.2-arm64-v8a-release.apk`）；仅更新内核与 `wanboxctl` 可用独立模块 ZIP。**APK 与模块必须来自同一 Release，禁止跨版本混装。**

<!-- wanbox:published-preview-details:begin -->
<details>
<summary><strong>尝鲜预览 · v3.0.23-preview.3</strong>（与正式版并行发布，各自成套使用）</summary>
<br />

`Preview Build` [run `52593242470`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52593242470) 于 Wed 2026-12-30 3:09 AM CST (UTC+08:00) 发布本版；tag 与发布 job 的 `APPROVED_SHA` 同为 `1aee11c207dcceda25dff4f5e34e2e69889e5182`。本段由已验证的发布证据生成，逐项改动、边界与真机验证状态见 [PREVIEW_NOTES.md](PREVIEW_NOTES.md)。

| 资产 | 文件名 | 体积 |
|:--|:--|--:|
| 瘦身管理器 APK（`versionCode=10293`） | `wanBoxForAndroid-3.0.23-preview.3-arm64-v8a-release.apk` | 6.53 MiB |
| Root 模块 ZIP（模块码 `2058`） | `wanbox-root-module-arm64-v8a.zip` | 19.71 MiB |
| 模块 + 管理器合一 ZIP | `wanbox-root-module-with-manager-arm64-v8a.zip` | 25.59 MiB |

- 下载：[v3.0.23-preview.3 Release](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3)
- 直链（合一包）：[wanbox-root-module-with-manager-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.23-preview.3/wanbox-root-module-with-manager-arm64-v8a.zip)
- 直链（管理器 APK）：[wanBoxForAndroid-3.0.23-preview.3-arm64-v8a-release.apk](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.23-preview.3/wanBoxForAndroid-3.0.23-preview.3-arm64-v8a-release.apk)
- 直链（Root 模块）：[wanbox-root-module-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.23-preview.3/wanbox-root-module-arm64-v8a.zip)
- 直链（SHA-256 清单）：[SHA256SUMS](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.23-preview.3/SHA256SUMS)
- 校验：同一 Release 页的 `SHA256SUMS`（APK 与两个模块包逐行对得上，安装前先 `sha256sum --check`）。
- 回退：换回正式版 [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22) 的 APK 与配套模块（模块码 `2055`）成套重装，不要跨 Release 混用。

四件套经发布证据核对（Release asset digest、公开 `SHA256SUMS` 与下载回读一致）：APK `6850463` B / `f1a4b749…fb9f2ce7`、普通 Root ZIP `20663044` B / `2488ff51…222c9f56`、合一 ZIP `26832736` B / `f383ca5f…e55fcae1`、`SHA256SUMS` `412` B / `c4c096e3…215c0c2c`。APK + 普通模块合计 `27513507` B（26.24 MiB），低于 30 MiB 上限 `31457280` B。

</details>
<!-- wanbox:published-preview-details:end -->

## 工作原理

```mermaid
flowchart LR
    APP["管理器 APK<br/>Material 3"] -->|只读状态 · token| BUS["127.0.0.1<br/>回环通道"]
    APP -->|变更 · su| CTL["wanboxctl"]
    BUS --> SUP["Root 模块<br/>supervisor"]
    CTL --> SUP
    SUP --> SB["sing-box"] --> TUN["TUN + auto_route"]
    SUP -.->|切换间隙| G["黑洞守卫"]
```

- **管理器**：Kotlin + Material 3，只读状态走回环通道，配置变更走 `wanboxctl`。
- **Root 模块**：负责核心启停、5 秒探测看门狗、cgroup 限额与路由清理，卸载不留残规则。
- **内核**：正式版 `v3.0.22` 与预览版 `v3.0.23-preview.2` 均为官方 sing-box **`v1.15.0-beta.6`**（加仓库兼容补丁）；旧正式版 `v3.0.19` 为 `v1.15.0-alpha.13-reF1nd`。

## 常见问题

<details>
<summary><strong>为什么状态栏没有 VPN 钥匙图标？</strong></summary>
<br />
wanBox 不使用 <code>VpnService</code>，而是在内核层通过 Root 模块创建 TUN 并由 sing-box 接管路由，因此不占 VPN 位，也不会被系统当成普通 VPN 杀掉。
</details>

<details>
<summary><strong>测速或更新提示「本地代理未就绪」？</strong></summary>
<br />
这是防直连保护在生效：相关请求只走本机 <code>127.0.0.1</code>，代理未启动时直接报错，绝不偷偷直连。先启动服务即可。
</details>

<details>
<summary><strong>提示 App 与模块不配套？</strong></summary>
<br />
管理器会校验模块的协议版本与模块码。请从同一个 Release 页重新下载 APK 与模块成套安装，不要跨版本混用。
</details>

<details>
<summary><strong>升级到预览版后想退回正式版怎么办？</strong></summary>
<br />
从目标正式版 Release 成套下载 APK 与模块重装即可；注意预览版涉及 WorkManager 与 AnyTLS 数据格式升级，回退后如出现异常请清数据或从备份恢复。若需要退回旧协议栈，选正式版 <code>v3.0.19</code>。
</details>

## 文档与反馈

| 入口 | 内容 |
|:--|:--|
| [技术文档中心](docs/README.md) | 架构、路由、界面规范与验收记录 |
| [版本对照](docs/current-version.zh-CN.md) | 各版本提交、版本码与资产校验 |
| [预览说明](PREVIEW_NOTES.md) · [更新日志](CHANGELOG.md) | 当前预览与逐版变更 |
| [发布清单](docs/release-checklist.zh-CN.md) | 构建门禁与发布流程 |
| [贡献指南](CONTRIBUTING.md) · [安全策略](SECURITY.md) | 参与开发与漏洞反馈 |
| [Telegram @OwnBoxs](https://t.me/OwnBoxs) · [Issues](https://github.com/Wuwan94/wanBoxForAndroid/issues) | 交流与问题反馈 |

<a id="english"></a>
<details>
<summary><strong>English</strong></summary>

### wanBox for Android

A root-first proxy for Android: a lightweight Material 3 manager (~6.5 MiB, no bundled core) paired with a Magisk / KernelSU / APatch module that owns sing-box, TUN, and `auto_route`.

- **No `VpnService`:** no VPN key icon, and proxy traffic survives manager kills.
- **Fail-Closed:** updates and probes go strictly through `127.0.0.1`; node switches are protected by a blackhole guard and a 5-second rollback canary.
- **Matched pairs only:** the app verifies module protocol and version code—always install APK and module from the same release.

Requirements: Android 12+ (API 31+), `arm64-v8a`, Magisk / KernelSU / APatch. Downloads: [GitHub Releases](https://github.com/Wuwan94/wanBoxForAndroid/releases).

</details>

---

<div align="center">
  <sub>基于 <a href="LICENSE">GPL-3.0</a> 开源 · 不内置任何代理订阅</sub>
</div>
