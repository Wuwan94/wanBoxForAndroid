# 兼容性与回滚

| 上游范围 | 端点树变化与处理 |
| --- | --- |
| `option/`、`dns/` | 无直接变化；保留 wanBox 的兼容补丁。 |
| `adapter/` | `TailscaleEndpoint` 新增 `Reauthenticate`；保留 alpha.17 实现与 daemon RPC。 |
| `common/` | 证书文件管理、UDP 监听、TLS 服务端及分片有变化；由编译和实际加载验证兼容性。 |
| `route/` | `NewRuleSetUpdater` 新增 `logger` 参数；采用已迁移的上游调用点，保留域名匹配策略扩展。 |
| `protocol/` | TUN、TProxy、Tailscale 有变化；保留 `stack="system"` 与既有三参数平台接入。本次不移除弃用字段。 |
| `transport/` | 变更 HTTP/2 客户端包装。两端都没有 `transport/v2rayxhttp` 或 `common/xray`，不改 wanBox 的 XHTTP 移植。 |
| `experimental/` | boxdd 与 libbox 有变化；弃用注册表没有新增项。 |

计划于 1.16.0 移除：`inline-acme-options`、`legacy-rule-set-download-detour`、`dns-rule-rule-set-ip-cidr-accept-empty`、`legacy-dns-address-filter`、`legacy-dns-rule-strategy`、`independent-dns-cache`、`store-rdrc`、`implicit-default-http-client`。计划于 1.17.0 移除：`tun-stack`、`legacy-route-options-fallback-delay`；升 1.17.0 前另做 `stack` 字段移除及真机验证。

两端均已迁移至同一 `sing-anytls` 版本，`client_certificate` / `client_key` 的应用导入链路本次不改。两端上游 `quic-go` 与 uTLS 声明不变；`sing`、`sing-openconnect`、`sing-quic`、`sing-tun`、Tailscale、fswatch、purego 有变化。是否链接进 Android 由最终产物确认，不凭模块依赖表判断。

原兼容补丁提供 eBPF、provider/loadbalance、旧 Snell、TLS pin、自定义域名匹配、UDP GSO 等能力；整体不能直接应用。501 个路径中，机械筛查发现 497 个可重放、4 个需手动适配或重新生成。继续用 `get_source.sh` 的官方 tag/pin 校验、白名单与 `git apply --check`，不引入第三方内核。

- `daemon/started_service.go`：保留原有 loadbalance URL 测试、连接域名、eBPF 诊断不可用响应，合入 alpha.17 的重认证。官方旧/新 API 版本为 4/5，旧 wanBox 为 6，合并契约使用 7。沿用独立 RPC 名和消息字段号，不修改原 RPC 线协议；`GetAPIVersion` 读取服务端声明，应用树没有按版本号限定的调用点。
- `daemon/started_service.proto`：保留两个 RPC，从合并的定义重新生成 `.pb.go` 和 `_grpc.pb.go`，不用旧生成文件覆盖上游接口。
- `go.mod`：重放后核对依赖选择；`go.sum` 由新依赖图重建。
- XHTTP 审计使用历史可追溯参考提交 `997ca3c3a5d0fe7c8f580cd17c1df8b9458f95bc`；此参考不能作为原 `origin/xhttp` 身份的证明，也不用于构建内核。

回滚：撤销本次提交，同时还原版本 pin、补丁及选择它的路径，恢复 alpha.16；不要混用两版 pin 和补丁。合并后用 revert PR。
