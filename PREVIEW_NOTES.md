# v3.0.21-preview.2 发行说明（候选）

**状态：未发布的稳定性预览版候选。** 正式版为 [v3.0.19](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.19)；最近已发布预览为 [v3.0.21-preview.1](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/v3.0.21-preview.1)。

本版收录 `v3.0.21-preview.1` 之后合入 `main` 的 [PR #146](https://github.com/Wuwan94/wanBoxForAndroid/pull/146)、[#147](https://github.com/Wuwan94/wanBoxForAndroid/pull/147) 与 [#148](https://github.com/Wuwan94/wanBoxForAndroid/pull/148)，即修复工作项十二项（N1–N3、M1–M2、L1–L7）。内核不变（`SINGBOX_VERSION=v1.15.0-alpha.16`）。

### 【扫码与导入：批次互不干扰，失败逐项可查】

- [PR #146](https://github.com/Wuwan94/wanBoxForAndroid/pull/146)（合并提交 `bfeacda1844ba57cd8d9bd6cf1df6c86d1c0380d`）：
  - 多图批量扫码改用批次内状态并加单飞门闩：批处理期间重复打开相册不再让两个批次互相覆盖、丢节点或计数错乱；批次里混入订阅二维码时，记为该图导入失败并继续处理其余图片，不再整批跳去订阅导入（N1）。
  - 主界面剪贴板导入改用生命周期协程，替代全局作用域，退出页面后不再有后台任务残留（N3）。
  - 内核源码获取脚本加固：补丁应用前先做 `--check` 并校验 SHA-256 与路径白名单，含伪造路径的补丁会被拒绝（N2）。
- [PR #148](https://github.com/Wuwan94/wanBoxForAndroid/pull/148)（合并提交 `5cbbc281e3329607bc56005a255af9440311af35`）：
  - 配置导入逻辑从巨型界面类中抽成独立协调器，逐条隔离处理：一批链接里单条失败不影响其余；ZIP 压缩包里混有订阅条目时收集为订阅项，不再让整个压缩包导入失败（L5 里程碑范围；旧的全局导入助手已标记废弃）。
  - 链接解析收敛：候选节点统一显式初始化默认值，移除一层空壳转换代码，解析结果与失败口径不变（L4）。

### 【订阅更新：调度重构，失败原因细分】

- [PR #147](https://github.com/Wuwan94/wanBoxForAndroid/pull/147)（合并提交 `0dcefb369bde7719fc96cb60feb766bfb65ed969`）：
  - 订阅自动更新调度重构：「有效订阅」的计算收敛为一处共享逻辑，调度与手动检查共用；空值不再强行解包；没有有效订阅时取消周期更新任务（L3）。
  - 订阅更新历史的读写改为 IO 事务接口（L7）；删除分组时其更新历史一并清理，历史写入前校验分组仍存在，残留的孤儿记录在调度重构时自动清扫（L2）。
  - 订阅拉取失败原因细分：认证失败（401 / 403）、不存在（404）、限流（429）、服务器错误（5xx）、其他客户端错误与响应过大分别记录和显示（中英双语）；错误信息不包含订阅地址（M2）。
- [PR #146](https://github.com/Wuwan94/wanBoxForAndroid/pull/146)：分组设置页读取「上次更新」改到 IO 线程并加保护：数据库异常时显示为未更新、不再崩溃，日志只记分组号与异常类型（M1）。

### 【偏好存储与其他】

- [PR #148](https://github.com/Wuwan94/wanBoxForAndroid/pull/148)：偏好存储增加内存读缓存，高频读取不再每次查库（L6 一阶段）；写入保持同步落库——分组编辑器的回滚与草稿恢复依赖「写完即可按库回读」的顺序语义，直写数据库的恢复路径（草稿放弃、备份恢复）返回前会同步对齐缓存。日志模式（TRUNCATE）与主线程查询开关留待后续阶段评估，本版不动。
- [PR #148](https://github.com/Wuwan94/wanBoxForAndroid/pull/148)：移除落地 IP 查询里一条失效的明文 HTTP 回退路径，落地 IP 检测少一个明文请求面（L1）。

### 【升级与边界】

- **版本码**：`PRE_VERSION_NAME=3.0.21-preview.2` / `PRE_VERSION_CODE=2049`，由 `tools/version_code.py` 派生 APK `versionCode=10247`、Root 模块码 `2049`，高于已发布预览 `v3.0.21-preview.1` 的 `10246 / 2049` 与正式版 `v3.0.19` 的 `10220 / 2044`，可直接覆盖升级。
- **成套安装与回退**：管理器 APK 与 Root 模块须取自同一 Release 成套安装；回退到 `v3.0.19` 或更早预览时 APK 版本码更低，请先备份再卸载重装。
- **验证范围**：#146、#147 的 `Verify Android Build` 均在 PR head 上全绿；#148 的 PR head `2469eb37` 由手动触发的 Verify run [`46934724389`](https://github.com/Wuwan94/wanBoxForAndroid/actions/runs/46934724389) 全绿（该次推送 GitHub 未自动触发 PR 检查）；本版二进制由升版提交的门禁与 `Preview Build` 覆盖。
- **未实机验收**：多图批次（含订阅图）、导入后旋转、异常数据库下打开分组设置页、无订阅分组构造、删组后历史清理均未真机验收；Root 真机矩阵（Magisk / KernelSU / APatch）与真实 mTLS 端到端联网仍未实测，本版不宣称这些场景已通过。

---

## 历史归档

### v3.0.21-preview.1 已发布说明

`3.0.21` 预览线首版（`Preview Build` run `46848489176`，tag `51270065`，APK `10246` / 模块 `2049`）：首个携带官方 sing-box `v1.15.0-alpha.16` 内核（加仓库内兼容补丁）的发布，收录 [PR #123](https://github.com/Wuwan94/wanBoxForAndroid/pull/123)、[#138](https://github.com/Wuwan94/wanBoxForAndroid/pull/138)、[#139](https://github.com/Wuwan94/wanBoxForAndroid/pull/139)、[#140](https://github.com/Wuwan94/wanBoxForAndroid/pull/140)、[#141](https://github.com/Wuwan94/wanBoxForAndroid/pull/141)、[#142](https://github.com/Wuwan94/wanBoxForAndroid/pull/142) 与 [#143](https://github.com/Wuwan94/wanBoxForAndroid/pull/143)。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.4 已发布说明

`3.0.20` 预览线第 4 版（`Preview Build` run `46587691395`，tag `650185d7`，APK `10244` / 模块 `2048`），内核仍为 `v1.15.0-alpha.13-reF1nd`：节点卡片把延迟、出口 IP、速度分开展示（[PR #126](https://github.com/Wuwan94/wanBoxForAndroid/pull/126)，出口 IP 只在已连接的当前节点显示，取自现有 60 秒落地 IP 缓存），另收 [PR #124](https://github.com/Wuwan94/wanBoxForAndroid/pull/124) 的 2026-11 借鉴项总对照（纯文档）。资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，逐版明细见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.3 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 3 版，收录 [PR #132](https://github.com/Wuwan94/wanBoxForAndroid/pull/132)（主界面底部导航自行处理系统底部 inset）；APK `versionCode=10238`、Root 模块码 `2047`。该版 Release 与 tag 已按单预览策略清理（原链接现为 404），说明保留在 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)，资产与 SHA-256 见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)。

### v3.0.20-preview.2 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线第 2 版，收录 [PR #128](https://github.com/Wuwan94/wanBoxForAndroid/pull/128)；APK `versionCode=10232`、Root 模块码 `2046`。该版 Release 与 tag 已在 `.3` 发布后由清理门控删除（原链接现为 404），历史说明与资产快照只留在[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md) 与 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。

### v3.0.20-preview.1 已发布说明（Release 已按单预览策略清理）

`3.0.20` 预览线首版（`Preview Build` run `46160374652`，tag `81d93670`，APK `10226` / 模块 `2045`）：把内置 GeoSite 规则库前移到 `20261127135030`（PR #121），其余内容与 `v3.0.19` 正式版同源、没有代码改动。该版 Release 与 tag 已随 `.2` 发布清理（原链接现为 404）；历史说明见[版本对照](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/docs/current-version.zh-CN.md)，更早各版脉络见 [CHANGELOG](https://github.com/Wuwan94/wanBoxForAndroid/blob/main/CHANGELOG.md)。
