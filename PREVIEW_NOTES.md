# v3.0.21-preview.1 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.20-preview.4](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.20-preview.4)。

**本版起内核改为官方 sing-box `v1.15.0-alpha.16` 加仓库内可复核兼容补丁**（`SINGBOX_VERSION=v1.15.0-alpha.16`，此前已发布版本均为 `v1.15.0-alpha.13-reF1nd`）。`3.0.20` 预览线的 4 个序号已用完，本版起进入 `3.0.21` 预览线。本版收录 `v3.0.20-preview.4`（tag `650185d7`）之后合入 `main` 的 [PR #123](https://github.com/Wuwan94/wanBoxForAndroid/pull/123)、[#138](https://github.com/Wuwan94/wanBoxForAndroid/pull/138)、[#139](https://github.com/Wuwan94/wanBoxForAndroid/pull/139)、[#140](https://github.com/Wuwan94/wanBoxForAndroid/pull/140)、[#141](https://github.com/Wuwan94/wanBoxForAndroid/pull/141)、[#142](https://github.com/Wuwan94/wanBoxForAndroid/pull/142) 与 [#143](https://github.com/Wuwan94/wanBoxForAndroid/pull/143)。

### 【内核：升级到官方 sing-box alpha.16】

- [PR #139](https://github.com/Wuwan94/wanBoxForAndroid/pull/139)（合并提交 `2b3c37154137f36fa1c8fe0bcf739d59ae870136`）：内核由 `v1.15.0-alpha.13-reF1nd` 换成官方 `v1.15.0-alpha.16`，wanBox 需要的兼容改动以补丁形式放在仓库里（`buildScript/lib/core/patches/`），构建时先校验官方 Tag 再打补丁，来源可复核。详见 `openspec/changes/upgrade-sing-box-alpha16/`。
- [PR #142](https://github.com/Wuwan94/wanBoxForAndroid/pull/142)（合并提交 `098ce0735607e3282c9a49339d2cbcfcda82d533`）：补上移植遗留问题——
  - 默认 TLS 与 uTLS 路径恢复证书固定（`certificate_pin_sha256` / `certificate_server_name`）；填错的 pin（如非十六进制）现在在检查配置时直接报错，不再静默退回系统 CA。
  - 旧配置里的规则级 `domain_match_strategy` 与 `route.default_domain_match_strategy` 恢复兼容，不再因「unknown field」整份配置加载失败。
  - 清理补丁中编译不过的测试，构建脚本不再往仓库外的兄弟目录写文件；Shadowsocks obfs 接线、HTTP/3 超时回退修正。
- [PR #143](https://github.com/Wuwan94/wanBoxForAndroid/pull/143)（合并提交 `a500d9dc195bcb9cd93357c1a4e8fa77d064fe77`）：修正补丁里测速模块调用了 alpha.16 不存在的 `qtls.ConfigWithGSO`，使带 `with_quic` 标签独立编译 `sing-box` 不再失败（与上游 alpha.16 写法一致；Android 管理器与模块本身不引用该测速模块，行为不变）。

### 【批量导入：逐项报告失败，WireGuard peers 不再误判】

- [PR #123](https://github.com/Wuwan94/wanBoxForAndroid/pull/123)（合并提交 `b605ace1007ee5e8b1ffdaf7cc05c03bdbc26406`）：手动批量导入（剪贴板、文件、扫码）会显示「成功 N 条，失败 M 条」，并列出每条失败的序号、类型、节点名与原因；订阅更新路径不变。
- [PR #141](https://github.com/Wuwan94/wanBoxForAndroid/pull/141)（合并提交 `10f2739b191b68935d0041f709f4d6cc9ed9c74f`）：
  - Clash 配置里把 `server` / `port` 写在 `peers` 里的 WireGuard 节点，不再被误判为「缺少服务器」而丢弃。
  - 被截断的链接（如 `vmess:` 后缺 `//`）计入失败项，不再悄悄跳过；失败原因只显示固定文案，不再回显可能含密码的原始输入。
  - 多图扫码的图片序号与失败计数统一。

### 【界面与文档】

- [PR #138](https://github.com/Wuwan94/wanBoxForAndroid/pull/138)（合并提交 `2a60d45a2070b014152f734fdd005d9ae0212f05`）：底部导航只显示图标、隐藏文字标签；四个菜单标题保留作无障碍描述。
- [PR #140](https://github.com/Wuwan94/wanBoxForAndroid/pull/140)（合并提交 `ad8d8658a1da7a820e2f921b6f88cca696f68991`）：删掉底部导航在只显示图标后已失效的文字样式配置；文档里已发布版本与主线的内核口径分开写清。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.21-preview.1` / `PRE_VERSION_CODE=2049`，由 `tools/version_code.py` 派生 APK `versionCode=10246`、Root 模块码 `2049`，高于已发布预览 `v3.0.20-preview.4` 的 `10244 / 2048` 与正式版 `v3.0.19` 的 `10220 / 2044`，可直接覆盖升级。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；本版内核换代，回退到 `v3.0.19` 或 `v3.0.20-preview.4` 时 APK 版本码更低，请先备份再卸载重装。
- **验证范围**：各 PR 的 `Verify Android Build` 均在 PR head 上全绿（#142 run [46825847798](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46825847798)、#143 run [46833019662](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46833019662) 等）；本版二进制由升版 PR 的门禁与 `Preview Build` 覆盖。
- **未实机验收**：Root 真机矩阵（Magisk / KernelSU / APatch）、真实 mTLS / 证书固定端到端联网、旧配置 `domain_match_strategy` 的真实路由效果（仅单测与配置检查）、WireGuard peers 导入后的真实连通、底部导航 TalkBack、HTTP/3 测速联网均未在真机上实测，本版不宣称这些场景已通过。

---

## 历史归档

### v3.0.20-preview.4 已发布说明

`3.0.20` 预览线第 4 版（`Preview Build` run `46587691395`，tag `650185d7`，APK `10244` / 模块 `2048`），内核仍为 `v1.15.0-alpha.13-reF1nd`：节点卡片把延迟、出口 IP、速度分开展示（[PR #126](https://github.com/Wuwan94/wanBoxForAndroid/pull/126)，出口 IP 只在已连接的当前节点显示，取自现有 60 秒落地 IP 缓存），另收 [PR #124](https://github.com/Wuwan94/wanBoxForAndroid/pull/124) 的 2026-11 借鉴项总对照（纯文档）。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.3 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 3 版，收录 [PR #132](https://github.com/Wuwan94/wanBoxForAndroid/pull/132)（主界面底部导航自行处理系统底部 inset）；APK `versionCode=10238`、Root 模块码 `2047`。该版 Release 与 tag 已按单预览策略清理（原链接现为 404），说明保留在 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.20-preview.2 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 2 版，收录 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)；APK `versionCode=10232`、Root 模块码 `2046`。该版 Release 与 tag 已在 `.3` 发布后由清理门控删除（原链接现为 404），历史说明与资产快照只留在[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md) 与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.1 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。该版 Release 与 tag 已随 `.2` 发布清理（原链接现为 404）；历史说明见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，更早各版脉络见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
