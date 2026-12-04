# 任务：修复主界面底部导航安全区

## 1. 实现

- [x] 1.1 先添加主界面 Insets/布局接线合同测试，并在修复前观察到失败
- [x] 1.2 让 `ThemedActivity` 保持默认根安全区行为，同时允许 `MainActivity` 关闭根底部 inset
- [x] 1.3 根容器保留顶部/横向安全区，主界面底栏只额外接收底部安全区，避免横屏左右 padding 重复
- [x] 1.4 以纵向布局结构划分内容区和底栏，移除底栏高度监听与 `fragment_holder` bottomMargin 同步
- [x] 1.5 检查相关 BottomSheet/Dialog；保留已正确适配的 landing-IP BottomSheet 与标准浮动弹窗
- [x] 1.6 更新中文 OpenSpec 提案、设计、spec delta 与任务记录

## 2. 验证与 PR

- [x] 2.1 `EdgeToEdgePaddingTest` 与 `EdgeToEdgeWiringContractTest` 定向测试通过；新增合同测试在修复前失败、修复后通过
- [x] 2.2 完整 Kotlin 单测、Android debug 构建、仓库 Python 单测、版本文档一致性检查和 `git diff --check` 均通过
- [ ] 2.3 推送独立分支并触发仓库 Android CI，确认必需检查通过
- [ ] 2.4 在 Android 14/15 上实测手势导航和经典三键导航，并覆盖横屏缺口与 IME；当前尚未完成设备验收
- [ ] 2.5 本地与 CI 必需检查通过、协调者独立复审后创建独立 App PR；不合并、不创建 Release/Tag、不发布

## 本地验证记录

- TDD RED：定向 Gradle 测试确认新增 `mainBottomNavigationOwnsBottomInsetsAndHasStructuralSpace` 合同失败；修复前 `EdgeToEdgeWiringContractTest` 为 8 项、其中新增 1 项失败。针对横向双重 padding 风险增加的约束也先失败再修复。
- TDD GREEN：`EdgeToEdgePaddingTest` 与 `EdgeToEdgeWiringContractTest` 定向测试通过，Android Kotlin/Java 编译任务通过。
- 完整 Gradle 验证：`ANDROID_HOME=/home/ubuntu/Android/Sdk ./gradlew :app:testOssDebugUnitTest :app:assembleOssDebug` 通过；单测 797 项，0 failures/errors/skipped。Debug APK 生成成功。
- CONTRIBUTING.md 本地门禁：`python3 -m unittest discover -s tools -p 'test_*.py'` 通过（233 项）；`python3 tools/check_current_version_docs.py` 通过（离线）；`git diff --check` 通过。
- 沙箱使用 `/home/ubuntu/Android/Sdk`；为本地 Gradle 测试临时链接现有工作区的 `app/libs/libcore.aar`（SHA-256 与 `libcore/libcore.aar` 相同，且被 `.gitignore` 忽略），不修改 `local.properties` 或 `nb4a.properties`。
- 设备验收限制：没有已连接 Android/Root 真机；仅找到 API 35 AVD 配置文件，但当前环境没有可用的 `adb`/`emulator` 可执行文件，且缺少 `/dev/kvm`，无法运行模拟器。纯函数与源码合同测试不代表 Android 14/15 上手势/三键导航、横屏缺口或 IME 已通过。
- Android CI 与 PR 尚未启动；当前未提交，等待协调者独立复审后再推送分支。
