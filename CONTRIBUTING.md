# wanBox for Android 贡献指南 / Contributing Guidelines

感谢你对 **wanBox for Android** 的关注与支持！

wanBox 是一套面向已 Root 设备的系统级 Android 代理管理器与核心套件。为了确保所有用户在获得极致轻量（30 MiB 总包硬门禁下的瘦身管理器）与高性能网络体验的同时，**绝对不发生真实 IP 泄漏、内存膨胀或系统服务崩溃**，本项目实行高度严格的“证据驱动”与“Fail-Closed（故障阻断）”工程规范。

在提交 Pull Request (PR) 或 Issue 前，请仔细阅读以下准则。

---

## 🧭 一、核心架构原则（不可动红线）

1. **瘦身管理器（Thin Manager）原则**：
   - 管理器 APK 坚决不捆绑 Go 核心（零 JNI、无 `libgojni.so` 常驻内存）。
   - APK 与 Root 模块合计必须低于 `tools/size_budget.py` 的 30 MiB（31,457,280 B）硬门禁，并保持瘦身管理器优先，严禁为了少量便利引入臃肿的三方库。
   - 所有 UI 组件坚守 Material 3 原生标准与协程异步化，严禁阻塞主线程。

2. **原生 Root 模块承载原则**：
   - 核心守护进程（sing-box）与系统级 TUN 路由/iptables 规则完全由 Magisk / KernelSU / APatch 模块持有。
   - 绝不依赖 Android 系统传统的 `VpnService`（避免额外的 VPN 线程损耗与被系统单边杀后台）。

3. **Fail-Closed（故障阻断）安全红线**：
   - **绝不回退直连**：更新器与延迟探测若检测到本地核心不可达，必须坚决报错中断，严禁静默回退到直连，防止在代理故障时泄露用户的真实 IP。
   - 本地控制通信仅绑定回环地址：Clash 控制面使用回环动态端口（`clashApiControllerPort`，不再固定 9090）；外发请求逐通道制定重定向策略——订阅/更新仅允许 HTTPS→HTTPS 跳转并禁用跨协议降级，控制面、订阅预检与探测通道禁用重定向。
   - **订阅拉取专用入站**（A1）：订阅更新走一条仅供管理器使用的本地入站，端口与凭据每代随机生成——端口在 `20000–60000` 内取空闲端口（不再是固定 `7910`），用户名至少 128 位熵、密码至少 256 位熵的密码学随机值；凭据只落在管理器私有文件，不进日志、诊断包、备份与导出配置。路由按 UID 白名单收口：管理器 UID + 哨兵地址走 `direct`，管理器 UID 走选中代理，其余一律 `reject`。拉取前做两段哨兵预检（不带凭据必须 407、带本代凭据必须不回 407），任一不成立即判对端不可信并中止，**绝不回退直连**。改动这条入站时必须同步 `SubscriptionFetchEndpointTest` / `SubscriptionFetchPreflightTest` / `SubscriptionRouteTest` 与 `libcore/sub_fetch_inbound_test.go`。

4. **单证书与成套配对**：
   - 管理器与 Root 模块必须由同一官方 Release 流水线使用同一私钥签发。
   - 瘦管理器与模块严格成套使用，严禁跨版本混用。

5. **30 MiB 总包体积预算**：
   - 双产物（瘦 APK + 完整 Root 模块 ZIP）必须严格受控在 30 MiB（31,457,280 字节，`tools/size_budget.py` 的 `LIMIT`）绝对预算之内。

---

## 🛠️ 二、本地开发与验证

本项目内置了完整的离线单测与文档一致性检查工具（位于 `tools/` 目录）。任何修改在推送到 GitHub 前，**必须确保本地测试全绿通过**。

### 1. 运行自动化单元测试
```bash
python3 -m unittest discover -s tools -p "test_*.py"
```
离线单测覆盖版本号计算规则、发布清单校验、资产哈希检查与安全门禁；测试数量以当前运行输出为准。所有测试必须 100% 通过（`OK`）。

### 2. 检查版本快照与文档一致性
```bash
python3 tools/check_current_version_docs.py
```
该检查验证 README、版本对照表、发布清单与发行说明之间的一致性，防止元数据在发布期发生隐性漂移。

### 3. 构建 APK 前先生成 `libcore.aar`（不要提交二进制）
`app/build.gradle.kts` 以 `implementation(files("libs/libcore.aar"))` 编译期依赖 Go 核心的 AAR；仓库**不提交** `libcore.aar` 与 `librootbox.so`（`.gitignore` 忽略 `/app/libs/`，`libcore/.gitignore` 忽略 `*.aar`/`*.jar`，`app/executableSo/.gitignore` 忽略 `*.so`）。新克隆或新工作树里没有它们，Gradle 会因缺 `app/libs/libcore.aar` 失败，必须先在本地生成：

1. 准备工具链（版本以 `.github/workflows/release.yml` 的 `env` 为准）：Go `1.27.5`、JDK 17、Android SDK（`ANDROID_HOME`）、NDK `25.0.8775105`（`buildScript/init/env_ndk.sh` 依次查找 `$ANDROID_HOME/ndk/25.0.8775105`、`$ANDROID_NDK_HOME`、`$NDK`、`$ANDROID_HOME/ndk-bundle`），并能访问 GitHub。
2. 在仓库根目录执行：
   ```bash
   ./run lib core
   ```
   它依次执行 `buildScript/lib/core/init.sh`（`get_source.sh` 按 `nb4a.properties` 的 `SINGBOX_VERSION` 把官方 sing-box 克隆/校正到仓库**同级**目录 `../sing-box-netproxy` 并打补丁；`libcore/init.sh` 安装 `gomobile-matsuri`/`gobind-matsuri` 到 `$GOPATH/bin` 并 `gomobile init`）和 `buildScript/lib/core/build.sh`（进入 `libcore/` 执行 `./build.sh`）。产物：`libcore/libcore.aar`，并复制到 `app/libs/libcore.aar`；Root 可执行文件 `app/executableSo/<abi>/librootbox.so`。CI（`release.yml` 的 `Native Build` 步骤）用的就是同一条命令。
   - 仅本地加速时可选：`WANBOX_BIND_TARGET=android/arm64`（gomobile 只编 arm64）、`WANBOX_ROOTBOX_ABIS=arm64-v8a`（rootbox 只编 arm64）；`WANBOX_CORE_TAGS` 可覆盖构建标签，默认值见 `libcore/build.sh`。发布构建不要设这些变量。
3. 自检产物（与 CI `Verify LibCore AAR` 步骤相同）：
   ```bash
   test -s app/libs/libcore.aar
   unzip -p app/libs/libcore.aar classes.jar > /tmp/libcore-classes.jar
   unzip -l /tmp/libcore-classes.jar | grep -q 'libcore/Libcore.class'
   unzip -l /tmp/libcore-classes.jar | grep -q 'go/Seq.class'
   ```
4. 再运行 Gradle（`local.properties` 写好 `sdk.dir` / `ndk.dir`，CI 同样如此），例如：
   ```bash
   ./gradlew app:testOssDebugUnitTest
   ./gradlew app:assembleOssRelease -PwanboxThin=true
   ```

`libcore.aar`、`librootbox.so` 等生成物一律不进提交；若 `git status` 里出现它们，说明忽略规则被改动，应修正而不是提交。

---

## 🌿 三、分支与提交规范

### 1. 分支命名
- 特性分支：`feat/your-feature-name`
- 缺陷修复：`fix/issue-description`
- 文档重构：`docs/topic-name`
- 性能优化：`perf/optimization-target`

### 2. 提交信息规范 (Conventional Commits)
提交信息应当清晰、精炼，遵循业界标准：
- `feat(scope): 简要说明新增特性`
- `fix(scope): 简要说明修复的问题`
- `docs(scope): 简要说明文档更新`
- `perf(scope): 简要说明性能改进`
- `refactor(scope): 代码重构（不改变外部行为）`

对于关键修复，建议在提交信息正文中注明：
- **并存：是/否**（是否可与旧版平滑并存）
- **回退策略**（若发生意外，如何干净回滚）

---

## 📋 四、Pull Request 流程

1. **Fork 并检出分支**：从最新的 `main` 分支拉取代码。
2. **编写代码与单测**：遵循既有 Kotlin / Shell / Python 编码风格，若涉及核心逻辑变动，须补全对应测试用例。
3. **本地离线验证**：运行 `tools/` 下的单测与核对脚本。
4. **提交 PR 并填写 Checklist**：仓库配置了 PR 模板，请逐项确认体积守卫、Fail-Closed 原则与测试结果。
5. **CI 自动化验证**：GitHub Actions 将自动执行编译、签名验证与冷启动基准测试。
