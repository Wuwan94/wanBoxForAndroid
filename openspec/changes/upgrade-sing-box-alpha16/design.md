# 设计说明

1. 版本源仍为 `nb4a.properties` 的 `SINGBOX_VERSION`；`get_source.sh` 固定
   `https://github.com/SagerNet/sing-box.git` 并校验 Tag commit。
2. 官方源码 checkout 后应用 `sing-box-alpha16-wanbox-compat.patch`。补丁来自
   `官方 alpha.13 -> reF1nd alpha.13-reF1nd` 的本地差异，按 alpha.16 API 逐项迁移；
   校验发生在补丁前，避免把补丁源码冒充为上游 Tag。
3. Go 工具链固定为 1.27.4：`go.mod` 的 `go`/`toolchain` 与三个 workflow 一致。
4. Juicity v0.3.1 的 QUIC 调用需适配 sing-quic 新签名；补丁源码放入
   `third_party/sing-juicity/`，由 `libcore/go.mod` replace 引用，CI 脚本同步复制到
   同级 `sing-juicity` 供 sing-box 独立命令使用。
5. 旧配置字段通过 option 兼容层保留：`server_names`、`reject_unknown_sni`、
   `domain_match_strategy`、`certificate_pin_sha256`、`udp_gso`、`tcp_keep_alive_count`、
   provider/loadbalance 选项等；未知字段不静默丢弃。
6. 不修改应用预览版本号文件、Release/Tag 或发布说明。
