<div align="center">
  <img src="docs/logo.png" alt="wanBox for Android" width="112" height="112" />

  <h1>wanBox for Android</h1>

  <p><strong>面向已 Root 设备的系统级代理管理器</strong></p>
  <p><sub>瘦管理器 APK · Root 守护模块 · sing-box 原生内核 · 内核态 TUN 透明路由 · 不走 VPN 框架</sub></p>

  <p>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19"><img src="https://img.shields.io/badge/Stable-v3.0.19-14B8A6?style=flat-square&labelColor=0F172A" alt="Stable v3.0.19" /></a>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.8"><img src="https://img.shields.io/badge/Preview-v3.0.22--preview.8-F59E0B?style=flat-square&labelColor=0F172A" alt="Published preview v3.0.22-preview.8" /></a>
    <a href="https://github.com/Wuwan94/wanBoxForAndroid/stargazers"><img src="https://img.shields.io/github/stars/Wuwan94/wanBoxForAndroid?style=flat-square&labelColor=0F172A&color=14B8A6" alt="GitHub stars" /></a>
    <a href="https://www.gnu.org/licenses/gpl-3.0"><img src="https://img.shields.io/badge/License-GPL--3.0-64748B?style=flat-square&labelColor=0F172A" alt="GPL-3.0 License" /></a>
  </p>

  <p>
    <b><a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/latest">下载最新版</a></b> ·
    <a href="#核心特性">核心特性</a> ·
    <a href="#架构速览">架构速览</a> ·
    <a href="#下载与安装">下载与安装</a> ·
    <a href="#常见问题">常见问题</a>
  </p>

  <p><sub>Android 12+ (API 31+) · arm64-v8a · Magisk / KernelSU / APatch · 开源</sub></p>
</div>

> **版本发布**：当前已发布正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)，已发布预览版为 [v3.0.22-preview.8](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.8)。上一正式版 [v3.0.17](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.17)、[v3.0.14](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.14) 与 [v3.0.11](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.11) 保留可回退。

Published releases: stable v3.0.19 and preview v3.0.22-preview.8.

---

## 项目简介

wanBox 把「界面」和「代理本体」拆开：管理器只是一个约 6 MiB 的 Material 3 界面，APK 里没有原生核心；代理由 Root 模块承载，sing-box 进程、TUN 接口与策略路由的生命周期都归它管。

所以它不申请 VPN 权限，状态栏没有 VPN 钥匙图标，管理器退出或被系统回收也不掉线。wanBox 只提供客户端与模块工具，不内置、也不提供任何代理订阅或节点。

## 核心特性

- **🧩 瘦管理器**：约 6 MiB，界面进程里没有 JNI 常驻内存；应用图标走原生缓存，滚动不重复解码。
- **🛡️ Root 系统级承载**：不走 `VpnService`，没有 VPN 钥匙图标，也没有前台服务保活焦虑，管理器退出也不掉线。
- **🚧 Fail-Closed，绝不静默直连**：更新检查与测速只走 `127.0.0.1` 本地入口，代理没起来就直接失败并如实提示。
- **⚡ 5 秒 Canary + 黑洞守卫**：切换前挂瞬态黑洞，切换后观察 5 秒，探测不过自动回滚；退出与卸载净空规则。
- **📡 4 秒状态通道**：只读回环通道带 token 鉴权、状态快照缓存 4 秒，界面刷新不再频繁 fork `su`。
- **🧮 内存与体积门禁**：守护进程驻入专属 cgroup 并限制内存上限；APK + 模块双产物 30 MiB 硬门禁（31,457,280 B），单测随 CI 全量把关。

## 架构速览

一个管理器、一个守护模块、一颗内核，三者只靠一条回环总线通话。

```mermaid
flowchart TB
    subgraph APP["管理器 APK · Material 3"]
        UI["界面 / 快捷磁贴"]
    end
    subgraph BUS["127.0.0.1 回环总线"]
        CH["只读状态通道<br/>32 字符 token"]
        CTL["wanboxctl<br/>su 桥 · 变更"]
    end
    subgraph MOD["Root 守护模块 · Magisk / KernelSU / APatch"]
        SUP["supervisor<br/>启停 · Canary · cgroup"]
    end
    subgraph DATA["数据平面"]
        SB["sing-box 内核"]
        TUN["TUN·auto_route<br/>pref 9000"]
        G["黑洞守卫<br/>pref 9001"]
    end
    UI --> CH --> SUP
    UI --> CTL --> SUP
    SUP --> SB --> TUN
    SUP -.->|切换间隙| G
```

| 层 | 组成 | 职责 |
|:--|:--|:--|
| 管理器 | Kotlin · Material 3，APK 无原生库 | 只经回环读状态；所有变更走 `wanboxctl` |
| 守护模块 | Magisk / KernelSU / APatch 脚本 + supervisor | 启停、Canary 看门狗、cgroup 治理、规则下发 |
| 数据平面 | sing-box（已发布预览 `v1.15.0-beta.5`；源码主线 / preview.9 候选已升至 `v1.15.0-beta.6`；正式版 `v3.0.19` 为 `v1.15.0-alpha.13-reF1nd`） | TUN + `auto_route` 策略路由，按分应用规则出站 |

内核版本以对应 tag 下的 `nb4a.properties` 为准：已发布预览 `v3.0.22-preview.8` 为 `v1.15.0-beta.5`，上一已发布预览 `v3.0.22-preview.6` 为 `v1.15.0-beta.4`，正式版 `v3.0.19` 为 `v1.15.0-alpha.13-reF1nd`；源码主线 / preview.9 候选内核已升至官方 `v1.15.0-beta.6`（commit `ad93cbc1`，补丁 `sing-box-beta6-wanbox-compat.patch`，尚未发布）。

## 运行要求

Android 12+（API 31+）、`arm64-v8a`，以及 Magisk / KernelSU / APatch 之一；不需要 VPN 权限，也不需要常驻管理器进程。

## 下载与安装

安装包统一在 [GitHub Releases](https://github.com/Wuwan94/wanBoxForAndroid/releases) 发布：`latest` 指向正式版，预览版是列表里单独一页。

| 渠道 | 正式版 | 尝鲜预览 |
|:--|:--|:--|
| 版本 | [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)（非 prerelease） | [v3.0.22-preview.8](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.8)（prerelease） |
| 版本码 | APK `10220` · 模块码 `2044` | APK `10268` · 模块码 `2052` |
| 体积 | APK 6.09 MiB · 模块 17.48 MiB · 合一包 22.88 MiB | APK 6.37 MiB · 模块 19.70 MiB · 合一包 25.39 MiB |

**怎么选包**：

| 资产 | 用途 |
|:--|:--|
| **合一包 · 推荐** | `wanbox-root-module-with-manager-arm64-v8a.zip` —— 模块 + 管理器，刷入即用 |
| 管理器 APK | `wanBoxForAndroid-3.0.19-arm64-v8a.apk` —— 只更新管理器（需已装同版模块） |
| Root 模块 | `wanbox-root-module-arm64-v8a.zip` —— 只更新内核与 `wanboxctl` |

**安装**：下载同版合一包（或按需只下 APK / 模块 ZIP），在 Magisk / KernelSU / APatch 里本地刷入后重启手机；开机后打开管理器，导入订阅或节点配置即可。

> ⚠️ **成套同版**：管理器 APK 内不含核心，必须与同一个 Release 页里的 Root 模块成套安装或更新，**严禁跨版本混用**。校验和在各 Release 页的 `SHA256SUMS`；双产物体积硬门禁为 30 MiB（31,457,280 B）。

<!-- wanbox:published-preview-details:begin -->
<details>
<summary><strong>尝鲜预览 · v3.0.22-preview.8</strong>（与正式版并行发布，各自成套使用）</summary>
<br />

`Preview Build` [run `51678016396`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51678016396) 于 Fri 2026-12-25 6:25 AM CST (UTC+08:00) 发布本版；tag 与发布 job 的 `APPROVED_SHA` 同为 `d37ff842b2fbae0f71f62d5ed434ff22d1b665d8`。本段由已验证的发布证据生成，逐项改动、边界与真机验证状态见 [PREVIEW_NOTES.md](PREVIEW_NOTES.md)。

| 资产 | 文件名 | 体积 |
|:--|:--|--:|
| 瘦身管理器 APK（`versionCode=10268`） | `wanBoxForAndroid-3.0.22-preview.8-arm64-v8a-release.apk` | 6.37 MiB |
| Root 模块 ZIP（模块码 `2052`） | `wanbox-root-module-arm64-v8a.zip` | 19.70 MiB |
| 模块 + 管理器合一 ZIP | `wanbox-root-module-with-manager-arm64-v8a.zip` | 25.39 MiB |

- 下载：[v3.0.22-preview.8 Release](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22-preview.8)
- 直链（合一包）：[wanbox-root-module-with-manager-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.8/wanbox-root-module-with-manager-arm64-v8a.zip)
- 直链（管理器 APK）：[wanBoxForAndroid-3.0.22-preview.8-arm64-v8a-release.apk](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.8/wanBoxForAndroid-3.0.22-preview.8-arm64-v8a-release.apk)
- 直链（Root 模块）：[wanbox-root-module-arm64-v8a.zip](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.8/wanbox-root-module-arm64-v8a.zip)
- 直链（SHA-256 清单）：[SHA256SUMS](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/v3.0.22-preview.8/SHA256SUMS)
- 校验：同一 Release 页的 `SHA256SUMS`（APK 与两个模块包逐行对得上，安装前先 `sha256sum --check`）。
- 回退：换回正式版 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19) 的 APK 与配套模块（模块码 `2044`）成套重装，不要跨 Release 混用。

四件套经发布证据核对（Release asset digest、公开 `SHA256SUMS` 与下载回读一致）：APK `6680843` B / `5b1f4161…349cf370`、普通 Root ZIP `20657387` B / `fbd29bbd…0fa7da52`、合一 ZIP `26618488` B / `865ac0b0…13b80f81`、`SHA256SUMS` `412` B / `a3c4ddf3…6cdb4114`。APK + 普通模块合计 `27338230` B（26.07 MiB），低于 30 MiB 上限 `31457280` B。

</details>
<!-- wanbox:published-preview-details:end -->

## 常见问题

<details>
<summary><strong>为什么状态栏没有 Android 系统的 VPN 钥匙图标？</strong></summary>
<br />
wanBox 不走 <code>VpnService</code>：Root 模块在 Linux 内核层建立 TUN 接口，由 sing-box 的 <code>auto_route</code> 接管策略路由——更省电，也不会因为系统清理普通 VPN 应用而掉线。
</details>

<details>
<summary><strong>为什么更新或测速时提示本地代理未就绪？</strong></summary>
<br />
这是 <b>Fail-Closed</b> 在生效：更新检查与测速只向 <code>127.0.0.1</code> 发请求，代理没起来就直接失败，绝不静默直连。先用快捷磁贴或管理器把核心服务启动即可。
</details>

<details>
<summary><strong>瘦管理器 APK 和 Root 模块 ZIP 的匹配原则是什么？</strong></summary>
<br />
严格执行<b>「成套同版」</b>：管理器不含核心二进制，配置生成规范、协议结构与版本戳检查都与同版模块绑定，务必从同一个 Release 页成套下载，不要跨版本混用。预览渠道还会校验控制端口：管理器自己挑一个空闲的本机端口，模块必须同版（模块码不低于 <code>2050</code>）才认；旧模块会明确提示升级，不会静默失效。
</details>

## 项目文档

| 文档 | 内容 |
|:--|:--|
| [技术文档中心](docs/README.md) | 架构、路由、界面规范与验收报告导航 |
| [版本发布对照](docs/current-version.zh-CN.md) | 正式版与已发布预览的提交、版本码与资产 SHA-256 |
| [预览说明](PREVIEW_NOTES.md) · [更新日志](CHANGELOG.md) | 当前预览内容与逐版变更 |
| [分阶段发布清单](docs/release-checklist.zh-CN.md) | G1–G13 门禁与两阶段发布流程 |
| [贡献指南](CONTRIBUTING.md) · [安全策略](SECURITY.md) | 参与开发、威胁模型与漏洞报告 |

## 社区与反馈

| 渠道 | 地址 |
|:--|:--|
| Telegram 频道 | [@OwnBoxs](https://t.me/OwnBoxs) |
| 问题反馈 | [GitHub Issues](https://github.com/Wuwan94/wanBoxForAndroid/issues) |

---

<div align="center">
  <p><strong>wanBox · Clean, robust, root-powered proxy for Android.</strong></p>
  <p><sub>基于 <a href="LICENSE">GPL-3.0</a> 开源 · 不内置任何代理订阅</sub></p>
</div>

<details>
  <summary><strong>English</strong> — Show the English overview</summary>

  <div align="center">
    <h3>wanBox for Android</h3>
    <p><strong>A root-first proxy manager: a thin Material 3 app on top of a root module that owns the core.</strong></p>
    <p>
      <a href="https://github.com/Wuwan94/wanBoxForAndroid/releases/latest">Download</a> ·
      <a href="https://github.com/Wuwan94/wanBoxForAndroid/issues">Issues</a> ·
      <a href="https://t.me/OwnBoxs">Telegram</a>
    </p>
  </div>

  ### Highlights

  - **Thin manager:** a ~6 MiB APK with no native core inside, so no JNI residency and no LMK collateral kill.
  - **Root-owned data plane:** the Magisk / KernelSU / APatch module holds the sing-box process, the TUN interface and `auto_route` policy routing — no `VpnService`, no VPN key icon, and the connection survives the manager being killed.
  - **Fail-Closed by default:** update checks and latency probes go strictly through `127.0.0.1`; nothing silently falls back to a direct connection.
  - **5-second canary:** a transient blackhole covers the switch gap, and a failed post-switch probe rolls back automatically.
  - **Gated by CI:** a 30 MiB budget covers the APK plus the module ZIP, enforced with the Python, Go and Android test suites.

  ### Requirements

  Android 12+ (API 31+), `arm64-v8a`, and Magisk / KernelSU / APatch. The manager APK and the root module ZIP must come from the same release; mixing versions is not supported.

  Licensed under [GPL-3.0](LICENSE). wanBox ships no proxy subscription or nodes of any kind.
</details>
