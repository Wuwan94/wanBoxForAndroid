# 升级官方 sing-box 至 v1.15.0-alpha.17

采用官方 SagerNet tag `v1.15.0-alpha.17`（`fcb5e9cd7eff1c0db45843c2e446783df2f7683e`），并将本仓库的 alpha.16 兼容补丁移植到新基线。两个 tag 已分叉，用端点源码树比对，不把升级视为线性提交区间。

只改内核 pin、必要兼容性和版本文档。保留 TUN `stack="system"`、默认 `CORE_TAGS`、应用版本、包名、签名、数据库结构及已有测试。此改动不发版、不打 tag；已发布 preview.6 仍是 alpha.16。
