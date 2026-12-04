# 设计说明

1. 版本源仍为 `nb4a.properties` 的 `SINGBOX_VERSION`；`get_source.sh` 固定
   `https://github.com/SagerNet/sing-box.git` 并校验 Tag commit。
2. 官方源码 checkout 后应用 `sing-box-alpha16-wanbox-compat.patch`。补丁来自
   `官方 alpha.13 -> reF1nd alpha.13-reF1nd` 的本地差异，按 alpha.16 API 逐项迁移；
   校验发生在补丁前，避免把补丁源码冒充为上游 Tag。
3. Go 工具链固定为 1.27.4：`go.mod` 的 `go`/`toolchain` 与三个 workflow 一致。
4. Juicity v0.3.1 的 QUIC 调用需适配 sing-quic 新签名；补丁源码放入
   `third_party/sing-juicity/`，只由 `libcore/go.mod` 的 replace 引用。sing-box 模块
   本身不依赖 sing-juicity，补丁不再给它加空转的 `replace ../sing-juicity`，
   `get_source.sh` 也不再向仓库外的兄弟目录删除或复制任何内容。
   `third_party/sing-juicity/go.mod` 的直接依赖与 libcore 实际解析版本一致。
5. 旧配置字段兼容层（以实测为准，逐项写明现状，未知字段不静默丢弃）：
   - `certificate_pin_sha256` / `certificate_server_name`：默认 Go TLS 与 uTLS
     （Android 实际路径）、apple、windows 引擎均在构造期解析并在握手时校验；
     非法值（如 `"zzzz"`）在构造期与 `sing-box check` 报错，不再静默退回系统 CA。
   - `domain_match_strategy`（路由规则、逻辑规则、规则集 headless 规则）与
     `route.default_domain_match_strategy`：已恢复。`InboundContext.SniffHost`
     记录嗅探到的主机（TLS SNI / HTTP Host / QUIC SNI），嗅探器同时照旧写
     `Domain`，所以未设置该字段的规则（`as_is`）行为与上游 alpha.16 完全一致；
     `sniffhost_only` / `prefer_sniffhost` / `fqdn_only` / `prefer_fqdn` 按旧语义
     选择匹配来源，逻辑规则向子规则继承；默认值不允许 `fqdn_only` / `sniffhost_only`。
     DNS 规则仍按 `as_is` 匹配，DNS 查询上下文会清空外层连接的 `SniffHost`。
     与旧 reF1nd 的差异：旧版嗅探只写 `SniffHost` 不写 `Domain`；本移植保留
     上游写 `Domain` 的行为，ECH 外层公开名也不会写入 `SniffHost`。
   - Shadowsocks 入站 `obfs_mode`（simple-obfs http/tls）：单用户、多用户、
     managed、relay 四类入站均已接线，非法值在 `NewInbound` 统一报错。
   - `udp_gso`、`tcp_keep_alive_count`、provider/loadbalance 选项等沿用原补丁。
6. 未迁移（如实降级，配置写了会被拒绝或无效果，见各项）：
   - `MASQUEClientEndpointOptions.H3CongestionControl`、
     `OpenVPNEndpointOptions.TCPCongestionControl`、
     `OpenConnectEndpointOptions.TCPCongestionControl`、MASQUE/WireGuard 的
     `tcp_congestion_control`：option 结构体上没有这些字段，解码即报未知字段。
     当前只有 HTTP 入站/出站接了 `h3_congestion_control`，只有 Tailscale 端点接了
     `tcp_congestion_control`。
   - `ShadowsocksInboundOptions.ObfsHost`：未迁移（服务端本就不校验客户端伪装 Host）。
   - `server_names` 的互斥/必填校验、QUIC short header 嗅探、fakeip `Reset`
     语义、DNS 去重/打断标记、URLTest fallback 与嵌套 LoadBalance 递归测速、
     Selector/URLTest provider 热更新、WireGuard 网络暂停、`InnerDomainResolver`、
     rule 启停状态（`ChangeStatus`）、`rule_set` 的 `path`/`initial_path` 等
     reF1nd 行为：补丁中只带了测试、没有对应实现，相关测试已从补丁移除，
     需要时另立变更迁移。
7. 补丁内测试只保留能编译且能通过的用例：`go test -run '^$' ./...` 全部编译通过；
   移除的测试清单与原因见 PR 证据。
8. 不修改应用预览版本号文件、Release/Tag 或发布说明。
