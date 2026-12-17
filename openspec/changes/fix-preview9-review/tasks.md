## 1. CI 补全 Go 协议包测试

- [x] 1.1 三条流水线 `go test` 覆盖 `./internal/... ./protocol/...`，autoselect 跑 `-race`；`tools/test_go_protocol_ci.py` 锁定约束；amneziawg bridge_test 实测不依赖 `with_wireguard`。

## 2. thin Root 收口与接通、稳定性与安全修复

- [x] 2.1 先写失败测试（P1-2/3/4/5、P2-2/3/5/6），确认红灯后实现。
- [x] 2.2 P1-2 方案 A、P1-3 方案 B、P1-4、P1-5、P2-1、P2-2、P2-3、P2-5、P2-6 实现并转绿。
- [x] 2.3 本地门禁：`:app:testPreviewDebugUnitTest`、libcore（含 `./protocol/...`）与 rootmodule Go 测试、`check_current_version_docs.py`、tools 单测。

## 3. CI 验证

- [ ] 3.1 PR 上 `verify-android` 全绿，体积门禁（APK + 普通 Root 模块 ≤ 27,262,976 B）通过；回传 run 链接与体积数字。
- [ ] 3.2 真机：thin Root 已连接时策略统计页显示成员并可检测/锁定；拓扑按钮提示不支持；关于页头像正常显示。
- [ ] 3.3 合并后将本变更 delta 合入主规范并归档（不在本 PR 内）。
