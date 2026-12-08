# 验收

- [x] 核对官方两端 tag 与源码差异，确认历史分叉和兼容补丁冲突。
- [ ] 核对 alpha.17 源码脚本、兼容补丁、依赖与文档。
- [ ] 使用真实 `ConfigBuilder`（TUN、DNS、AnyTLS、XHTTP）、mTLS 订阅导入及 Android 启动回归；记录警告原文。
- [ ] 本地跑 libcore 全测试、Android 双变体单测、现有设备回归；按实际运行记录通过数。
- [ ] 实测前后 AAR、各 ABI rootbox、APK、模块 ZIP；验证固件版本注入与链接依赖，APK + 普通模块 ZIP 不超过 26 MiB。
- [ ] Muse 独立复审、用户审批，再推送并跟进 PR CI；不打 tag、不发版。
