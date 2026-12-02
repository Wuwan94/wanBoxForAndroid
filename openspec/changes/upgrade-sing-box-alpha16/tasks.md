# 任务清单

- [x] 固定官方 Tag 与 commit，核对 release/签名凭据
- [x] 分类 alpha.15→alpha.16 的 101 commits / 300 files
- [x] 从最新 origin/main 建独立分支
- [x] 生成并验证兼容性补丁可干净应用
- [x] Go 1.27.4 工具链与 CI 版本对齐
- [x] libcore 受影响包 Go test / vet / build
- [x] XHTTP 与 URLTest/LoadBalance 回归
- [x] 独立 Standards / Spec review 并修复阻断项
- [x] CI Android Debug 单测与 Release 编译（PR #139 的 Verify Android Build run 46714900447 通过）
- [ ] 四 ABI 产物（CI 只核对 arm64-v8a 瘦包，未覆盖四 ABI）
- [ ] 真机/模拟器 Root 与 TUN 验证
- [x] PR 必需 CI 全绿后合并（PR #139 已合并，main = 2b3c3715）

## alpha.16 P1 收尾

- [x] 默认 Go TLS 与 uTLS 恢复 `certificate_pin_sha256` / `certificate_server_name`
- [x] 恢复 `domain_match_strategy` 与 `route.default_domain_match_strategy`
- [x] 补丁测试 `go test -run '^$' ./...` 全部可编译，失败用例修复或按未迁移移除
- [x] Shadowsocks 多用户 / managed 入站接通 `obfs_mode`
- [x] HTTP/3 尝试受限时回退 TCP（`TestHTTP3TimeoutFallsBackWithRemainingDeadline`）
- [x] `get_source.sh` 不再写仓库外 `../sing-juicity`；清理 sing-juicity 旧依赖
- [ ] 真实 mTLS / 证书固定端到端联网验证
