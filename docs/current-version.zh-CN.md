# 发布、源码与版本对照

核对日期：2026-12-31（v3.0.22 正式版保留；v3.0.23-preview.6 已发布回填；上一预览 v3.0.23-preview.5 与更早的 v3.0.23-preview.4 / v3.0.23-preview.3 已被取代、Release 仍在线（本次不运行清理门控）；v3.0.23-preview.2 / v3.0.23-preview.1 已由清理门控 run 52735348437 删除）。发布状态以 GitHub Release、tag 与实际下载资产为准，源码元数据本身不构成已发布证据。

| 对象 | 版本与状态 | 版本码 |
|---|---|---|
| 已发布正式版 | [v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)，非 prerelease（Latest）；升版 PR #236 合并提交 `059302e3`，`release.yml` 两阶段发布（候选 run `51909604008` → 正式 run `51912086923`），2026-12-26 15:15 CST 上架；tag / `targetCommitish` / APK 内 `version-control-info` / `APPROVED_SHA` 四处同为 `059302e3` | APK / Root 模块 `10275 / 2055` |
| 已发布预览版 | [v3.0.23-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.6)，prerelease，tag 与批准提交同为 `3a6294d928719f91f0e175b798f8884368be4b1c`；`Preview Build` run `52990709363` 于 Thu 2026-12-31 11:28 PM CST (UTC+08:00) 发布 | APK `versionCode=10311` / Root 模块码 `2061`；四件套字节与 SHA-256 见下文 |
| 上一正式版（回退目标） | [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)、[v3.0.17](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.17)、[v3.0.14](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.14)、[v3.0.11](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.11) 均保留 | `10220 / 2044`、`10175 / 2035`、`10130 / 2026`、`10065 / 2013` |
| 源码预览线 | `3.0.23-preview.6`（与已发布预览版为同一版本；下一候选升版时再改本行） | `PRE_VERSION_NAME=3.0.23-preview.6`、`PRE_VERSION_CODE=2061`；APK `versionCode=10311`、Root 模块码 `2061` |

内核：已发布预览 `v3.0.23-preview.6`、上一预览 `v3.0.23-preview.5`、更早的 `v3.0.23-preview.4` 与主线 `main` 为官方 `SINGBOX_VERSION=v1.15.0-beta.7`（pin `1914b704`，补丁 `sing-box-beta7-wanbox-compat.patch`，含 `ip_match_ptr` 与 `with_netbird`；preview.5 为死代码清理版、preview.6 为 UI 重设计版，均不换内核）；正式版 `v3.0.22` 为官方 `SINGBOX_VERSION=v1.15.0-beta.6`；更早的已发布预览 `v3.0.23-preview.3`（及已清理的 `v3.0.23-preview.2` / `v3.0.23-preview.1`）同样为官方 `SINGBOX_VERSION=v1.15.0-beta.6`（沿用 pin `ad93cbc1`）；上一正式版 `v3.0.19` 为 `SINGBOX_VERSION=v1.15.0-alpha.13-reF1nd`；上一已发布预览 `v3.0.22-preview.9` 为官方 `SINGBOX_VERSION=v1.15.0-beta.6`（commit `ad93cbc1`，PR #231，并收录 PR #230 的 preview.8 复审修复）；`v3.0.22-preview.8` 为 `SINGBOX_VERSION=v1.15.0-beta.5`（PR #223–#227 上游全量跟进：sing-box beta.5、TUN 新 Go 栈、schema 对齐与 Go 1.27.5，并收录 preview.7 剩余修复与 D1/D3/D4）；`v3.0.22-preview.6`、`v3.0.22-preview.5` 与 `v3.0.22-preview.4` 为 `SINGBOX_VERSION=v1.15.0-beta.4`（随 PR #201 内核升级合入）；`v3.0.22-preview.3` 与 `v3.0.22-preview.2` 为 `v1.15.0-beta.1`（随 PR #183 同步 sing-box beta.1 与协议兼容性合入）。preview.3 收录 PR #198 复审修复、不升级内核；preview.4 为内核升级版；preview.5 为前端大改版（PR #203 / #205 / #206）；preview.6 为精简清理（PR #209–#213），preview.7 为更新与修复（未发布，沿用 beta.4）。两条发布渠道各自成套安装，禁止跨版本混用。

<!-- wanbox:published-preview-status:begin -->
预览渠道当前指向已发布预览 [v3.0.23-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.6)（tag `3a6294d9`，`Preview Build` run `52990709363`，Thu 2026-12-31 11:28 PM CST (UTC+08:00) 发布）；上一已发布预览 `v3.0.23-preview.5` 已被取代，其说明与资产快照只留在下文历史区。取证时 `v3.0.23-preview.5` 的 Release 仍在，只在本回填生效后由发布流程的清理门控处理。源码预览线与之相同（`3.0.23-preview.6 / 2061`），逐项内容见 `PREVIEW_NOTES.md` 当前区段。
<!-- wanbox:published-preview-status:end -->

## v3.0.19 正式版四件套（发布回读）

来源：[GitHub Release v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)，`release.yml` 阶段一候选 run `46145795043`、阶段二正式 run `46147428482`；tag 为升版 PR #122 合并提交 `40a493b0`，回读 tag / `targetCommitish` / APK 内 `version-control-info` / 发布 job 的 `APPROVED_SHA` 四处一致。下表来自 Release asset digest，与候选清单逐项一致，本地 `sha256sum -c` 三件 OK。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.19-arm64-v8a.apk` | 6384919 | `0dc37e008dc518dca8319ada2b177a08d233dc60b176b325c1366bce979e867c` |
| `wanbox-root-module-arm64-v8a.zip` | 18333487 | `86f172679856378a8c3e9166b2618eeba3e00e35505f6078589b93c97d756aa5` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 23994309 | `ced46f5b8906fb7221b3f18d129939bce84c5f60bf77a174db7a28f12cd3d8f7` |
| `SHA256SUMS` | 315 | `0d9a403d9344c7ceec18e903a1e86e78a7570e22617a81a73afa9689326fe0c0` |

APK + 普通 Root 模块合计 23.57 MiB，低于 26 MiB 上限（余量 2.43 MiB）；APK `versionCode=10220` / `versionName=3.0.19`、无 `lib/` 条目，模块 `module.prop` 为 `3.0.19` / `2044`。

## v3.0.22 正式版四件套（发布回读）

来源：[GitHub Release v3.0.22](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.22)，`release.yml` 阶段一候选 run `51909604008`、阶段二正式 run `51912086923`；tag 为升版 PR #236 合并提交 `059302e3`，回读 tag / `targetCommitish` / APK 内 `version-control-info` / 发布 job 的 `APPROVED_SHA` 四处一致。下表来自 Release asset digest，与候选清单逐项一致，本地 `sha256sum -c` 四件 OK。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-arm64-v8a.apk` | 6684307 | `df662fdf5a9de0f2eb2eb0fcda2e7ad9057805833c4cea7c40ed8b0dfb160dcd` |
| `wanbox-root-module-arm64-v8a.zip` | 20663026 | `b00f185b956559d4ed6f4f6cb85fd121fa14448791b2f9198bda95456030ef7b` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26625676 | `fc22fc217cb23035200d2aebd8156198452247e7aa0df8ca7bdfd9de3e3c2c59` |
| `SHA256SUMS` | 394 | `e2527e8c56e8b0d752775f519240885528e728ad4f67a524a73c15046abf4e16` |

APK + 普通 Root 模块合计 `27347333` B（26.08 MiB），低于 30 MiB 上限 `31457280` B；APK `versionCode=10275` / `versionName=3.0.22`、无 `lib/` 条目，模块 `module.prop` 为 `3.0.22` / `2055`。构建来源：`package-manifest.json` 的 `build` 段记录内核 pin `ad93cbc1`、补丁 SHA-256 与源树哈希，二进制 `vcs.revision=059302e3`、`vcs.modified=false`。

<!-- wanbox:published-preview-assets:begin -->
## v3.0.23-preview.6 已发布预览四件套（发布证据回读）

来源：[GitHub Release v3.0.23-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.6)，`Preview Build` [run 52990709363](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52990709363) 于 Thu 2026-12-31 11:28 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `3a6294d928719f91f0e175b798f8884368be4b1c`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.6-arm64-v8a-release.apk` | 6493593 | `400f514950b9b749f5fdf16464790788855f5a449db412a0e207a4c07679be0f` |
| `wanbox-root-module-arm64-v8a.zip` | 22113790 | `7804ddc0efc7e26210c6aedcb931d559e677fcb5e28aec16c0e536ea1bf5fc07` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 27931759 | `e8a2b45f226bb11dddb9f6c78710bfe86ffe520108dd96f95f5e4c860e68f872` |
| `SHA256SUMS` | 412 | `264f86f292662f50495f0a98446b99935a90efd649cc9d1095d499a2b880bf70` |

APK `6493593` B / `400f5149…7679be0f`、普通 Root ZIP `22113790` B / `7804ddc0…1bf5fc07`、合一 ZIP `27931759` B / `e8a2b45f…0e68f872`、`SHA256SUMS` `412` B / `264f86f2…b880bf70`。APK + 普通模块合计 `28607383` B（27.28 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.6` / `2061`。
<!-- wanbox:published-preview-assets:end -->

### v3.0.23-preview.5 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.6 取代）

来源：[GitHub Release v3.0.23-preview.5](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.5)，`Preview Build` [run 52926823055](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52926823055) 于 Thu 2026-12-31 3:53 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `524311b190067a3cdb0b94b6940e80037236f0f6`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.5-arm64-v8a-release.apk` | 6458617 | `e1d1a215dc124c6cbff43fe4df1cb8108f96133df40e749e479da29e22fa8246` |
| `wanbox-root-module-arm64-v8a.zip` | 22113791 | `da6f40a845e0b76d67c0ac35c80f06690d8fb5f8d37654112e663c985aea724c` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 27913429 | `3725f27e552a1ecb9bb1bf142b353bba257e8385bdbd968190236dec0b945e2e` |
| `SHA256SUMS` | 412 | `b13e14d67b85f1b4100da491dca6fc32268e8cbc1df777999ab747c9e69b221f` |

APK `6458617` B / `e1d1a215…22fa8246`、普通 Root ZIP `22113791` B / `da6f40a8…5aea724c`、合一 ZIP `27913429` B / `3725f27e…0b945e2e`、`SHA256SUMS` `412` B / `b13e14d6…e69b221f`。APK + 普通模块合计 `28572408` B（27.25 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.5` / `2060`。

### v3.0.23-preview.4 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.5 取代）

来源：[GitHub Release v3.0.23-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.4)，`Preview Build` [run 52748046282](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52748046282) 于 Wed 2026-12-30 8:16 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `e6b23f21abd62ecbdc7f39394d41d23685cd6220`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.4-arm64-v8a-release.apk` | 6852410 | `e224f717013302e3b74e386367dff316284cb73dca79eca7d8d131e46352e4fe` |
| `wanbox-root-module-arm64-v8a.zip` | 22114833 | `8021f0751608f7029f8e067ca0c73d1bebe3784c0bfb4373845362465fff9997` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 28291445 | `6c4d8f320d2bfb6233ff6359289e56acc9aa4a231877ec152a891ed6593e8ec3` |
| `SHA256SUMS` | 412 | `78320c5e9acf7555be2e18ed72f0038c15acbe37a3f7a1a9f05668c18a2ca700` |

APK `6852410` B / `e224f717…6352e4fe`、普通 Root ZIP `22114833` B / `8021f075…5fff9997`、合一 ZIP `28291445` B / `6c4d8f32…593e8ec3`、`SHA256SUMS` `412` B / `78320c5e…8a2ca700`。APK + 普通模块合计 `28967243` B（27.63 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.4` / `2059`。

### v3.0.23-preview.3 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.4 取代）

来源：[GitHub Release v3.0.23-preview.3](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.23-preview.3)，`Preview Build` [run 52593242470](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52593242470) 于 Wed 2026-12-30 3:09 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `1aee11c207dcceda25dff4f5e34e2e69889e5182`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.3-arm64-v8a-release.apk` | 6850463 | `f1a4b749af65173f9b67afdeb90e21717598bb9e7e904b51ba6343e4fb9f2ce7` |
| `wanbox-root-module-arm64-v8a.zip` | 20663044 | `2488ff511017b23b10e762a4468f28e0fae265472c3a0a9fd50896e8222c9f56` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26832736 | `f383ca5f3670ba316fae059f8a102df94313862fb558934a1ba909f3e55fcae1` |
| `SHA256SUMS` | 412 | `c4c096e36073c8265a9367b83a697a408105002673200e623378b939215c0c2c` |

APK `6850463` B / `f1a4b749…fb9f2ce7`、普通 Root ZIP `20663044` B / `2488ff51…222c9f56`、合一 ZIP `26832736` B / `f383ca5f…e55fcae1`、`SHA256SUMS` `412` B / `c4c096e3…215c0c2c`。APK + 普通模块合计 `27513507` B（26.24 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.3` / `2058`。

### v3.0.23-preview.2 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.3 取代）

来源：GitHub Release `v3.0.23-preview.2`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 52353738260](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52353738260) 于 Tue 2026-12-29 2:03 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `61bda66feb4a715aaea5d5e681447c0479379f4f`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.2-arm64-v8a-release.apk` | 6846719 | `979dc8b53f5e359091d1f9d33ccde63d904ac9aa2fb1d7f90641230a2ed97fa1` |
| `wanbox-root-module-arm64-v8a.zip` | 20663041 | `085f3dbd69b0fa807b2c314abb722193a1d9b260d4ace52ecb4862d7b1f0906f` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26827500 | `d07218d9073e679e03a731309bee17048f034bdcfb7940f811fcddded7b1a2ae` |
| `SHA256SUMS` | 412 | `5fbe1821954926203d991776dc900fb83e55151affb45985c702aca8741d7c2a` |

APK `6846719` B / `979dc8b5…2ed97fa1`、普通 Root ZIP `20663041` B / `085f3dbd…b1f0906f`、合一 ZIP `26827500` B / `d07218d9…d7b1a2ae`、`SHA256SUMS` `412` B / `5fbe1821…741d7c2a`。APK + 普通模块合计 `27509760` B（26.24 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.2` / `2057`。

### v3.0.23-preview.1 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.2 取代）

来源：GitHub Release `v3.0.23-preview.1`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 52282740138](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/52282740138) 于 Mon 2026-12-28 7:11 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `640001273370770726668f300cb435eaf8996b4b`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.23-preview.1-arm64-v8a-release.apk` | 6819563 | `658c7fb725753a13fab9402304576d1ff8c434900fc94c061dc5949ae7e97663` |
| `wanbox-root-module-arm64-v8a.zip` | 20663034 | `f1494e2f18fa6aabe054608ad67fae05c565de7dd18873bad0ce72f795d025af` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26802845 | `f4bc5b03697da2c4a5d4859ca495307b038ade554a38791c966a8be900b9b2d6` |
| `SHA256SUMS` | 412 | `9b5c064ebea28b6d3aba10e3a5d5112c2adb8325278bf4a26a04d2cc8373f785` |

APK `6819563` B / `658c7fb7…e7e97663`、普通 Root ZIP `20663034` B / `f1494e2f…95d025af`、合一 ZIP `26802845` B / `f4bc5b03…00b9b2d6`、`SHA256SUMS` `412` B / `9b5c064e…8373f785`。APK + 普通模块合计 `27482597` B（26.21 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.23-preview.1` / `2056`。

### v3.0.22-preview.9 已发布预览四件套（发布证据回读）（历史，已由 v3.0.23-preview.1 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.9`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 51769714766](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51769714766) 于 Fri 2026-12-25 6:21 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `0979268095548583206110d4d91ad1353976d1db`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.9-arm64-v8a-release.apk` | 6682118 | `f6678402eb1f127a8753662f03575923877e5289ea5e2f5a74a20417a2cfbc04` |
| `wanbox-root-module-arm64-v8a.zip` | 20657987 | `de8b779fd9c522462bf0491f14de8f2a7579b099b36e60b353f780439bb65fc7` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26618631 | `8ca48eaf81ae74e73330f8f57f5e540cfd4c0f7a1ef5e7237696c66f06a4e141` |
| `SHA256SUMS` | 412 | `e237e5f592ecb57c3a54fa0856f4db17365a5e212def9f3847d04761701352a9` |

APK `6682118` B / `f6678402…a2cfbc04`、普通 Root ZIP `20657987` B / `de8b779f…9bb65fc7`、合一 ZIP `26618631` B / `8ca48eaf…06a4e141`、`SHA256SUMS` `412` B / `e237e5f5…701352a9`。APK + 普通模块合计 `27340105` B（26.07 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.9` / `2053`。

### v3.0.22-preview.8 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.9 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.8`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 51678016396](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51678016396) 于 Fri 2026-12-25 6:25 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `d37ff842b2fbae0f71f62d5ed434ff22d1b665d8`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.8-arm64-v8a-release.apk` | 6680843 | `5b1f41618c86dee49e99fe3c14477b897fe23210c55c16309b2513a4349cf370` |
| `wanbox-root-module-arm64-v8a.zip` | 20657387 | `fbd29bbdbb03dc6ea7e8d6e7b853e97b729897dd721d1228aac037c00fa7da52` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26618488 | `865ac0b060be0e209b6b446ffaf89867fcab76aa6c98727950d84ba913b80f81` |
| `SHA256SUMS` | 412 | `a3c4ddf3143ddbb65d36d22c930ac484375125b35c46e1f04df165cc6cdb4114` |

APK `6680843` B / `5b1f4161…349cf370`、普通 Root ZIP `20657387` B / `fbd29bbd…0fa7da52`、合一 ZIP `26618488` B / `865ac0b0…13b80f81`、`SHA256SUMS` `412` B / `a3c4ddf3…6cdb4114`。APK + 普通模块合计 `27338230` B（26.07 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.8` / `2052`。

### v3.0.22-preview.6 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.8 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.6`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 51054909384](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/51054909384) 于 Tue 2026-12-22 8:15 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `8dc83b2113f7f941713afb6632634f5a62594751`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.6-arm64-v8a-release.apk` | 6671765 | `67c285ef3df2e8f033e36e155154b4230dd47226f5e3234f7717b5c9dc42640b` |
| `wanbox-root-module-arm64-v8a.zip` | 20520039 | `c7888d0706609ec8887d1aba6a37824a13a40e792c727e0b0a1e42277ee27cc2` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26467984 | `f597a4543abf23c281c1d2e55befab0402d21eee1c8fc5c63b145d24243f880d` |
| `SHA256SUMS` | 412 | `521f869876b5d74a9d39c7fab3804107f6e774584ad87f2383d7d07d454f245e` |

APK `6671765` B / `67c285ef…dc42640b`、普通 Root ZIP `20520039` B / `c7888d07…7ee27cc2`、合一 ZIP `26467984` B / `f597a454…243f880d`、`SHA256SUMS` `412` B / `521f8698…454f245e`。APK + 普通模块合计 `27191804` B（25.93 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.6` / `2052`。

### v3.0.22-preview.5 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.6 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.5`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 50945890015](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50945890015) 于 Tue 2026-12-22 9:34 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `38cb307a7bd20df7e81173c2b4ea893033296719`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.5-arm64-v8a-release.apk` | 6818547 | `249f96a7e618f63926d3498e8d8aab8f414d32af2affb6d18dfc99922e584a42` |
| `wanbox-root-module-arm64-v8a.zip` | 20519984 | `3c55c2b4b02bae2856b29b65fc63edac685414e7355fc29013f2fda1e926a984` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26569309 | `6558e800b4e52438e930acd1b07b01a9296c4583bcb7cc65dc44826257de952d` |
| `SHA256SUMS` | 412 | `8ba6b38f506c9040414e058220d07722e130b85ee73294c8ac75bc32a9ff3a84` |

APK `6818547` B / `249f96a7…2e584a42`、普通 Root ZIP `20519984` B / `3c55c2b4…e926a984`、合一 ZIP `26569309` B / `6558e800…57de952d`、`SHA256SUMS` `412` B / `8ba6b38f…a9ff3a84`。APK + 普通模块合计 `27338531` B（26.07 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.5` / `2052`。

### v3.0.22-preview.4 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.5 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.4`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 50782643955](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50782643955) 于 Mon 2026-12-21 6:41 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `6eb019856320881fac8fd065b6c7499e47738ce3`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.4-arm64-v8a-release.apk` | 6777081 | `1018040683f7b35ddd1d3a6980e250965b38f1140180d22f852af9baed5ff939` |
| `wanbox-root-module-arm64-v8a.zip` | 20519971 | `874ab7a58d497cfce9a483133dbeac163178cf499938793224bc8cdbdfc7f7d0` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26544149 | `59a6c1a56cfdee6d15cef9620f6c0c69bf950776dcceb13ff0507e760ef7d523` |
| `SHA256SUMS` | 412 | `33e2e0289f401a4e1b248dc8a9d65f594c9098a6598ddb43cc5949d39080204c` |

APK `6777081` B / `10180406…ed5ff939`、普通 Root ZIP `20519971` B / `874ab7a5…dfc7f7d0`、合一 ZIP `26544149` B / `59a6c1a5…0ef7d523`、`SHA256SUMS` `412` B / `33e2e028…9080204c`。APK + 普通模块合计 `27297052` B（26.03 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.4` / `2052`。

### v3.0.22-preview.3 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.4 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.3`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 50735150781](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50735150781) 于 Mon 2026-12-21 1:26 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `408e2701ba94c2bfc33d6d3fcbea3e237c5836cb`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.3-arm64-v8a-release.apk` | 6777361 | `3ea610036d1c99a5409b5dc9b964993317a4f23f3880432299cfc7a5d0c7cb2c` |
| `wanbox-root-module-arm64-v8a.zip` | 20431362 | `33bcbb4ec469356ee3deacc911c480ba3ced838d676391bc1bbbf61cf477f0c5` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26457545 | `fbbac927f7ae653b367996e4beb32babd99e4ef6a36d48eebed108cda500f9e2` |
| `SHA256SUMS` | 412 | `bf6a9b9edf6b8d322986f738ca0518adfec7499bc414a2fe878c873f06582781` |

APK `6777361` B / `3ea61003…d0c7cb2c`、普通 Root ZIP `20431362` B / `33bcbb4e…f477f0c5`、合一 ZIP `26457545` B / `fbbac927…a500f9e2`、`SHA256SUMS` `412` B / `bf6a9b9e…06582781`。APK + 普通模块合计 `27208723` B（25.95 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.3` / `2052`。

### v3.0.22-preview.2 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.3 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.2`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 50495883389](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50495883389) 于 Sat 2026-12-19 9:57 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `31db75c268efe59c21f8c70e7842a242227decad`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.2-arm64-v8a-release.apk` | 6775475 | `3a33962d1da78f8ff4a15bf1c08e39bbe4ae3ce7e52414f5b506cd18a1597c53` |
| `wanbox-root-module-arm64-v8a.zip` | 20431423 | `8d27bd46532fa658f3a21b7539ea50b2032bae0d40476c1b9bca8b871814c8b9` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26455602 | `60684dc106b79b0546f764e2003915112e174acf1fef9c6362467cd3827744e5` |
| `SHA256SUMS` | 412 | `7ef729e5961a118374d5ec1360ba9d1810982e226cf7d5a78b6a69cd7afb59c0` |

APK `6775475` B / `3a33962d…a1597c53`、普通 Root ZIP `20431423` B / `8d27bd46…1814c8b9`、合一 ZIP `26455602` B / `60684dc1…827744e5`、`SHA256SUMS` `412` B / `7ef729e5…7afb59c0`。APK + 普通模块合计 `27206898` B（25.95 MiB），低于 30 MiB 上限 `31457280` B；模块 `module.prop` 为 `3.0.22-preview.2` / `2052`。

Release 另附机器可读 `version.json`（`178` B，SHA-256 `bf88866673b1d8247671c06a30b7b7dff2f08843931b2532fc84473838151d11`）；上表为发布证据回填器管理的核心四件套。

### v3.0.22-preview.1 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.2 取代，Release 已清理）

来源：GitHub Release `v3.0.22-preview.1`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 50035290994](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/50035290994) 于 Thu 2026-12-17 6:49 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `11fe639ed9582625f8ac46cefd55c7e90bec70e1`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.22-preview.1-arm64-v8a-release.apk` | 6774199 | `d707afed1d51cfe0f3c302b44a21043d49c036e45878a0cf53ddd3df6b09db13` |
| `wanbox-root-module-arm64-v8a.zip` | 20427173 | `7d77967df9adfd29685f5b7a4ee0326352d7153af02b2a340989b44ffddc6bfc` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26450648 | `49cd7178d4b6fd0f815698173ca77ada9e4bea2fef9eb11b1b7f8baac5087687` |
| `SHA256SUMS` | 412 | `6ac61a893eb36b33f06f2203026181077886cb3678445605f3fe9fc24eee105f` |

APK `6774199` B / `d707afed…6b09db13`、普通 Root ZIP `20427173` B / `7d77967d…fddc6bfc`、合一 ZIP `26450648` B / `49cd7178…c5087687`、`SHA256SUMS` `412` B / `6ac61a89…4eee105f`。APK + 普通模块合计 `27201372` B（25.94 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.22-preview.1` / `2052`。

### v3.0.21-preview.9 已发布预览四件套（发布证据回读）（历史，已由 v3.0.22-preview.1 取代）

来源：GitHub Release `v3.0.21-preview.9`（已由 v3.0.22-preview.1 取代，Release 与 tag 随本回填后的门控按单预览策略清理，原链接现为 404），`Preview Build` [run 49660645789](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/49660645789) 于 Wed 2026-12-16 6:13 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `92f7ffbdba0da8d9d6066df40d72a9c6cca4edad`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.21-preview.9-arm64-v8a-release.apk` | 6760429 | `9ecef794674cd027b1f420aeccaf5fbde1493fabc993f69bddea4eb13d38798f` |
| `wanbox-root-module-arm64-v8a.zip` | 20421950 | `ee1a6f8898640ac8ded3eb5eb8613f0ff604f15abda034a61db932955742a99a` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 26428861 | `47349e83abe3998ef55c5a7170700252425b6b5be8a554e14f96e98403aa33ac` |
| `SHA256SUMS` | 412 | `71ad30826bb901fbfc701352ad13234b01f2dce4bfd92c09106f6ef3ddec564f` |

APK `6760429` B / `9ecef794…3d38798f`、普通 Root ZIP `20421950` B / `ee1a6f88…5742a99a`、合一 ZIP `26428861` B / `47349e83…03aa33ac`、`SHA256SUMS` `412` B / `71ad3082…ddec564f`。APK + 普通模块合计 `27182379` B（25.92 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.21-preview.9` / `2050`。

### v3.0.21-preview.8 已发布预览四件套（发布证据回读）（历史，已由 v3.0.21-preview.9 取代，Release 已清理）

来源：GitHub Release `v3.0.21-preview.8`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 48994715109](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48994715109) 于 Sat 2026-12-12 11:59 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `d3630a649f8a2851adabdb7dfd5699387708bfbc`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.21-preview.8-arm64-v8a-release.apk` | 6616534 | `3d04ed4b39e8fb578223063bcefa131e23f0588c15a2cdc771ab0fdbd9416d53` |
| `wanbox-root-module-arm64-v8a.zip` | 18816798 | `03450f13216703a12fec939395c6adcc3888a6dc924d4aaa047aaa0b0d9f2e0a` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 24696722 | `3f47d62bd5c9632464a104fc2df4ad144f0b7242a387d08bba9df5ab66e703d0` |
| `SHA256SUMS` | 412 | `1e7df6dd7df9402e666a11758e05ba911e320538728169656e66e1091a1f962b` |

APK `6616534` B / `3d04ed4b…d9416d53`、普通 Root ZIP `18816798` B / `03450f13…0d9f2e0a`、合一 ZIP `24696722` B / `3f47d62b…66e703d0`、`SHA256SUMS` `412` B / `1e7df6dd…1a1f962b`。APK + 普通模块合计 `25433332` B（24.26 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.21-preview.8` / `2050`。

### v3.0.21-preview.7 已发布预览四件套（发布证据回读）（历史，已由 v3.0.21-preview.8 取代，Release 已清理）

来源：GitHub Release `v3.0.21-preview.7`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 48144063040](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/48144063040) 于 Wed 2026-12-09 3:36 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `a131dc8759f484321a8ea174551b57263f9f34fb`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.21-preview.7-arm64-v8a-release.apk` | 6615150 | `b7858376945b28bafc78d170d5149c8780346402b93848dc98f20b67a0e945a0` |
| `wanbox-root-module-arm64-v8a.zip` | 18816789 | `97805d521eeb796dc7119b71e08a4bf9301a7babdcb305b5c4c0522859ba293e` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 24694362 | `b98533f33ffa256585ddd1102dbc248a36bbfb01d595778798374ef55d8bab8b` |
| `SHA256SUMS` | 412 | `f53dbcc7132b6530ec243ce83b390b51fcec009ed574aa230ee0ed4689a1160d` |

APK `6615150` B / `b7858376…a0e945a0`、普通 Root ZIP `18816789` B / `97805d52…59ba293e`、合一 ZIP `24694362` B / `b98533f3…5d8bab8b`、`SHA256SUMS` `412` B / `f53dbcc7…89a1160d`。APK + 普通模块合计 `25431939` B（24.25 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.21-preview.7` / `2050`。

### v3.0.21-preview.6 已发布预览四件套（发布证据回读）（历史，已由 v3.0.21-preview.7 取代，Release 已清理）

来源：GitHub Release `v3.0.21-preview.6`（Release 与 tag 已按单预览策略清理，原链接现为 404）；`Preview Build` [run 47606700950](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47606700950) 于 Sun 2026-12-06 12:08 PM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `4446efdb6ce81320e440973496443ac8fcff85b7`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.21-preview.6-arm64-v8a-release.apk` | 6615082 | `1c30ab1a2aba440d6e2317fae964b0644f5cd588164c5bc64c9dc52beabffe09` |
| `wanbox-root-module-arm64-v8a.zip` | 18771314 | `2c8939048da979a9bf7b2f29717ff94d8fbe4be34a488e8ff15b8ad3e9d72f2e` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 24648500 | `00b2c4a1847aedff12bc56b7ab8b7b8cf929b15c5fc60d63f1472c35b5a602e4` |
| `SHA256SUMS` | 412 | `8098af75230ddd8b9876c89751ab284e4b3fe665fd1fcc100ff27e3909f457db` |

APK `6615082` B / `1c30ab1a…eabffe09`、普通 Root ZIP `18771314` B / `2c893904…e9d72f2e`、合一 ZIP `24648500` B / `00b2c4a1…b5a602e4`、`SHA256SUMS` `412` B / `8098af75…09f457db`。APK + 普通模块合计 `25386396` B（24.21 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.21-preview.6` / `2050`。

### v3.0.21-preview.5 已发布预览四件套（发布证据回读）（历史，已被 v3.0.21-preview.6 取代，Release 已清理）

来源：GitHub Release `v3.0.21-preview.5`（Release 与 tag 已按单预览策略清理，原链接现为 404），`Preview Build` [run 47388208207](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/47388208207) 于 Sat 2026-12-05 1:33 AM CST (UTC+08:00) 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `aceb57c6600c739c3a990797691f0e1543b3f3b9`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
| `wanBoxForAndroid-3.0.21-preview.5-arm64-v8a-release.apk` | 6529134 | `fbd9e89885dc16d04e135fd3efe32d66894694120932c9b5134842387043b4b6` |
| `wanbox-root-module-arm64-v8a.zip` | 18767632 | `ae9a807582507e110b927b144c6fcb6fb76b546c281969fab4243dc112521a6b` |
| `wanbox-root-module-with-manager-arm64-v8a.zip` | 24557531 | `bba58a9abe9f42fb712b85d69e19f0513ae0bbbd31696cb7d89b1966547ed711` |
| `SHA256SUMS` | 333 | `7e436064968e18676f60dcff34e703e964b1cd09c4189722f7be6e8957f51b79` |

APK `6529134` B / `fbd9e898…7043b4b6`、普通 Root ZIP `18767632` B / `ae9a8075…12521a6b`、合一 ZIP `24557531` B / `bba58a9a…547ed711`、`SHA256SUMS` `333` B / `7e436064…57f51b79`。APK + 普通模块合计 `25296766` B（24.12 MiB），低于 26 MiB 上限 `27262976` B；模块 `module.prop` 为 `3.0.21-preview.5` / `2050`。

## 历史归档

此前各版只留一行索引；Release 已被单预览策略清理的版本不再提供下载入口，完整资产与 SHA-256 快照见本文件 git 历史与对应 [CHANGELOG](../CHANGELOG.md) 条目。

- `v3.0.21-preview.4`（2026-12-04，APK `10249` / 模块 `2049`）：已由 preview.5 取代，Release 已清理（原链接现为 404）。
- `v3.0.21-preview.5`（2026-12-05，APK `10255` / 模块 `2050`）：已被 preview.6 取代，Release 已按单预览策略清理（原链接现为 404），发布资产与 SHA-256 快照保留在上方历史区。
- `v3.0.21-preview.3`（2026-12-03，APK `10248` / 模块 `2049`）：已由 preview.4 取代，Release 已清理（原链接现为 404）。
- `v3.0.21-preview.2`（2026-12-03，APK `10247` / 模块 `2049`）：Release 已清理（原链接现为 404）。
- `v3.0.21-preview.1`（2026-12-02，APK `10246` / 模块 `2049`）：首个 alpha.16 内核预览，Release 已清理（原链接现为 404）。
- `v3.0.20-preview.1`–`.4`（2026-11-28–12-01，APK `10226`–`10244`，模块 `2045`–`2048`）：Release 均已清理（原链接现为 404）。
- `v3.0.19-preview.1`–`.4`（2026-11 下旬，APK `10206`–`10219`，模块 `2040`–`2043`）：Release 均已清理（原链接现为 404）。
- `v3.0.18-preview.1`–`.4`（2026-11-21–11-24，APK `10193`–`10199`，模块 `2038`–`2039`）：Release 均已清理（原链接现为 404）。
- `v3.0.17` 及更早正式版（`v3.0.17` / `v3.0.14` / `v3.0.11`）：Release 与 tag 保留，资产快照见 git 历史。

## 资产与兼容信息

- 共同包名 `com.lit008834.pixel.wanboxforandroid`，签名证书 SHA-256 `80ecee1c42d861d59cdc460447335fc4bfdf80103d6225a17c1bdf83a33521f6`（与 v3.0.17 同源）。
- Android 12+（minSdk 31）、arm64-v8a、Root；瘦管理器与 Root 模块必须同版成套安装，下载通过同一 Release 的 `SHA256SUMS` 校验后才提示安装，不拼凑不同 Release 的文件。
- 历史机器可读记录见 [preview3-version-evidence.json](preview3-version-evidence.json)（对应 v3.0.11 正式版与 v3.0.11-preview.2，不是当前版本的核验结果）。

## 发布来源与边界

- 旧预览 Release/tag 由单预览清理门控（`tools/prune_prereleases.py`，以文档回填为前置）处理；其 workflow run、commit 与资产快照只作历史记录，不作为下载入口。
- 正式发布不触发清理，正式版 `v3.0.19` / `v3.0.17` / `v3.0.14` / `v3.0.11` 的 Release 与 tag 均保留。
- 任何自动化结果都不代替真机验证；Root 真机矩阵（Magisk / KernelSU / APatch）与真实 mTLS 端到端联网仍未实测。
