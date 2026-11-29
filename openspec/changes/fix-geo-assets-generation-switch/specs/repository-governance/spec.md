## ADDED Requirements

### Requirement: Geo 资产整组切换

构建前准备的 GeoIP、GeoSite 与 `geo-provenance.json` MUST 作为一个不可变代际发布：三者只有在全部按锁文件 `buildScript/lib/geo-assets.lock.json` 的固定版本、精确 release URL 与完整 SHA-256 校验通过并写入同一文件系统内的暂存目录、且从磁盘整代复核通过后，才 MAY 通过单次指针替换对消费者可见。准备脚本 MUST NOT 使用 `latest` URL 或任何未校验回退，MUST NOT 以逐个文件替换的方式更新消费者可见目录。消费者（Gradle 打包、保留项检查）MUST 只解析一次代际指针并在整次使用中固定该代际。上一代 MUST 保留到切换并复核完成之后，无引用暂存 MAY 随后清理。文档 MUST 区分原子可见性与断电耐久性，未测的耐久性 MUST NOT 被宣称。

#### Scenario: 完整成功后整组切换

- **GIVEN** 两个输入的下载内容与锁文件摘要一致
- **WHEN** 运行准备脚本
- **THEN** 新代际包含 5 个打包文件与 manifest，指针指向它
- **AND** 上一代仍完整可读，暂存目录为空

#### Scenario: 任一失败不移动指针

- **GIVEN** 已有一代被指针引用
- **WHEN** 新一轮准备遇到缺文件、坏摘要、写入或权限错误，或在切换前中断
- **THEN** 指针仍指向旧代，消费者读到完整旧代
- **AND** 不尝试其他下载源

#### Scenario: 无旧代时失败不发布半套

- **GIVEN** 尚无任何已发布代际
- **WHEN** 准备过程中任一库校验失败
- **THEN** 不存在指针与代际目录，消费者解析时明确报错

#### Scenario: 并发打包读到整旧或整新

- **GIVEN** 打包进程在准备脚本反复切换代际的同时解析指针并读取文件
- **WHEN** 打包进程读完一代的全部文件
- **THEN** provenance、两个库与版本文件同属一代，从不混搭

#### Scenario: 重跑幂等

- **GIVEN** 当前代际已由同一锁文件发布并校验通过
- **WHEN** 再次运行准备脚本
- **THEN** 不重新下载，代际内容与指针字节不变

#### Scenario: 打包产物与锁文件一致

- **GIVEN** 一个构建出的 APK/ZIP
- **WHEN** 运行 `check_keep_features.py --apk`
- **THEN** `assets/sing-box/` 恰为 5 个文件，provenance 等于锁文件，每个库解压后的 SHA-256 与版本文件均与 pin 一致，否则失败
