## Why

`tools/prepare_geo_assets.py` 已经做到“两个输入都按固定 pin 的完整 SHA-256 校验通过才写入”，但写入方式是在 `app/src/main/assets/sing-box/` 上对暂存文件逐个 `Path.replace()`。逐个替换不是整组原子：任何一次替换失败（磁盘满、权限、进程被杀）都会留下新旧混搭的一组。基线 `81d9367` 上用假下载复现：第 3 次替换注入 `ENOSPC` 后，目录里是旧 `geoip.db.xz`/`geosite.db.xz`/`geoip.version.txt` 配新 `geo-provenance.json`/`geosite.version.txt`（证据见 `evidence/C.md`）。同时 Gradle 打包期间直接读这个扁平目录，若与准备脚本并发，也可能读到半新半旧。这是 Geo 更新失败污染旧资产的风险，属于本候选 P1。

## What Changes

- GeoIP、GeoSite 与 `geo-provenance.json` 组织为一个**不可变代际**：`.geo-assets/generations/<id>/assets/sing-box/*`，`<id>` = 锁文件规范 JSON 的 SHA-256 前 24 位；每代带 `manifest.json`（每个文件的 SHA-256 与 pins）。
- 暂存目录 `.geo-assets/staging/` 与发布目录同在 `.geo-assets/` 下（同一文件系统）。完整写入并从磁盘重新整代校验后，用**一次目录 rename** 放入 `generations/`，再用**一次 `os.replace`** 替换单个指针文件 `.geo-assets/current` 完成切换；指针同时记录上一代 id。
- 消费者只解析一次指针：`app/build.gradle.kts` 在配置阶段读一次 `current`，把该代 `assets/` 目录加入 main 资产源，整次构建固定使用；`tools/check_keep_features.py` 通过 `resolve_current()` 一次解析并整代校验。
- 保留上一代直至下一次切换；切换并经消费路径复核后，才清理无引用的暂存与更老的代际。写端用 `fcntl.flock` 串行化。
- 失败（缺文件、坏摘要、写入/权限错误、切换前中断、无旧代）均不移动指针；无旧代时不发布任何半套。重跑同一锁文件幂等且不重新下载；同 id 代际若被篡改则移出并重建。
- 新增 `verify_packaged_zip()`：核对 APK/ZIP 内 `assets/sing-box/` 恰为 5 个文件，provenance 与锁文件一致、每个库解压后的 SHA-256 与 pin 一致、版本文件一致；`check_keep_features.py --apk` 改用它。
- 保留现有完整 SHA-256 与 pin 校验、禁止 `latest` URL 的规则；校验改为显式抛 `GeoAssetsError`（`AssertionError` 子类），不再依赖可被 `python -O` 去掉的 `assert`。
- 旧扁平目录 `app/src/main/assets/sing-box/` 仅在新代切换成功后移除其中 5 个已知文件，避免与新资产源在 Gradle 合并时重复。

## Capabilities

### Modified Capabilities

- `repository-governance`：新增“Geo 资产整组切换”要求。

## Impact

- 构建链：`tools/prepare_geo_assets.py`、`app/build.gradle.kts`（只读一次指针）、`tools/check_keep_features.py`、`.gitignore`（忽略 `/.geo-assets/`）。`buildScript/lib/assets.sh`、`buildScript/init/action/gradle.sh` 与各 workflow 调用方式不变。
- 不涉及 libcore、Root 模块 ZIP（模块包不含 Geo 库）、App 运行时代码、版本号、签名、内核 pin 与 F-Droid。APK 内 `assets/sing-box/` 的 5 个文件名与内容不变。
- `prepare_geo_assets.py` 沿用其在 `tools/` 的既有位置，不借本变更调整工具布局。
- 原子性范围：同一文件系统内 rename/replace 对并发读者的原子可见性。实现对文件、目录与指针调用了 `fsync`，但**断电/崩溃耐久性未测**，取决于文件系统；崩溃后重跑脚本即可（幂等并整代复核）。
