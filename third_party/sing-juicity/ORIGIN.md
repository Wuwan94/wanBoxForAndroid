# sing-juicity 本地兼容副本

- 来源：`https://github.com/exclavenetwork/sing-juicity`
- 上游版本：`v0.3.1`
- 本地修改：
  - `client.go`：`qtls.Dial` 补齐 alpha.16 新增的 `quic.PacketCodec` 参数（传 `nil`）。
  - `service.go`：`qtls.Listen` 补齐 alpha.16 新增的 `qtls.ListenOptions{}` 参数。
- 目的：在不降级 sing-box 目标版本的前提下保留 Juicity outbound。
- 该目录只包含源码与许可证，不含二进制或凭据。
