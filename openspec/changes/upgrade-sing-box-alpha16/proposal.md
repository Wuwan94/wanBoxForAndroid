# 升级 sing-box 到官方 v1.15.0-alpha.16

把 libcore 内嵌内核从 `reF1nd/sing-box v1.15.0-alpha.13-reF1nd` 升级到
`SagerNet/sing-box v1.15.0-alpha.16`（commit `21ce047e1941eddc15f3bb99e77f99f3163a1f05`）。
官方 Tag 先校验 remote 与 commit，再应用仓库内兼容补丁，保留 eBPF、provider、
loadbalance、Snell legacy、DomainMatchStrategy、TLS pin、GSO 与 XHTTP 相关能力。
不改应用版本发布号、不创建 Release/Tag、不上传构件。

## 影响

- `nb4a.properties` / `buildScript/lib/core/get_source.sh` / CI Go 版本
- `libcore/go.mod` 与自动生成的 `go.sum`
- 官方 alpha.16 兼容补丁：`buildScript/lib/core/patches/`
- Juicity 兼容模块：`third_party/sing-juicity/`
- `openspec/specs/libcore-integration/spec.md`
