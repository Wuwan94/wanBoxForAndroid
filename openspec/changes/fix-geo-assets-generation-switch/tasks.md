## 1. Geo 资产代际与一次切换（本批次）

- [x] 1.1 红测：基线 `81d9367` 上用假下载与注入写错误复现逐个 `Path.replace()` 留下新旧混搭；新契约测试（`tools/test_geo_assets.py`）在基线上因缺 `resolve_current` 等接口失败。
- [x] 1.2 `tools/prepare_geo_assets.py` 改为不可变代际 + 同文件系统暂存 + 单次目录 rename + 单次指针 `os.replace`；保留完整 SHA-256 与 pin；写端 flock；保留上一代、切换复核后清理；校验改为显式异常。
- [x] 1.3 消费方：`app/build.gradle.kts` 只读一次指针并加入该代 `assets/`；`tools/check_keep_features.py` 改用 `resolve_current()` 与 `verify_packaged_zip()`；`.gitignore` 忽略 `/.geo-assets/`。
- [x] 1.4 本地：`uv run python -m unittest discover -s tools -p 'test_*.py'`、`git diff --check`；真实下载锁文件两项到临时代际仓并对假 APK 跑 `verify_packaged_zip`。
- [ ] 1.5 CI 验证（未执行，需单独授权推送）：`verify-android.yml` 的构建 job 在 `./run init action gradle` 后构建 APK，`check_keep_features.py --apk public-apks/*arm64-v8a*.apk` 通过；回传 run 链接、head SHA 与该步日志中的代际 id 及“瘦 APK 校验通过”。本地按约束未跑 Gradle，`app/build.gradle.kts` 改动仅经读代码契约测试证明。

## 2. 规范同步

- [ ] 2.1 CI 通过并合入后，把本变更 delta 合入 `openspec/specs/repository-governance/spec.md` 并归档。
