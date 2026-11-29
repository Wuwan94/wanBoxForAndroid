## 设计要点

### 布局

```
.geo-assets/
  .lock                       写端 flock；读端不取锁
  current                     唯一指针："current <id>\nprevious <id>\n"
  staging/<随机>/             私有暂存，指针永不指向
  generations/<id>/           rename 进来后不可变（文件 0444、内层目录 0555）
    manifest.json             {generation, pins, files:{名称: sha256}}
    assets/sing-box/          APK 的 assets/sing-box/ 原样内容（5 个文件）
```

### 发布顺序（写端持锁）

1. 校验 pins（精确 release URL、64 位小写摘要、无 latest）。
2. 若 `generations/<id>` 已存在且整代校验通过 → 复用（重跑幂等、不下载）；存在但校验失败 → 一次 rename 移入 staging 待清理后重建。
3. 下载两个输入到内存，逐一比对 pin 的 SHA-256；任何失败立即抛出，未写任何文件。
4. 在 `staging/<随机>` 写满 5 个文件 + manifest，逐个 `fsync`，再 `fsync` 目录；从磁盘重读整代校验。
5. `os.rename(staging/<随机>, generations/<id>)`（同文件系统、单次），`fsync(generations/)`。
6. 写临时指针并 `fsync`，`os.replace(临时, current)`——**唯一的切换点**，`fsync(.geo-assets/)`。
7. 经消费路径 `resolve_current()` 复核；失败则把指针换回上一代并抛出。
8. 清理：所有 staging 条目、临时指针，以及既非 current 也非 previous 的代际。
9. 成功后才移除旧扁平目录中的 5 个已知文件。

### 为什么不是“循环 os.replace”

循环替换 N 个文件有 N 个可见中间态；本设计里读者可见的状态只由一个指针文件决定，指针前后各指向一个完整且已校验的代际。

### 读端

Gradle 配置阶段读一次 `current` 的首行，正则 `[0-9a-f]{24}` 校验后把 `generations/<id>/assets` 加入 `sourceSets.main.assets`；整次构建（含 AGP 资产合并）只用这一路径。上一代保留到下一次切换，因此一次切换不会打断已解析旧代的构建；若构建期间发生两次以上切换，最老的代际可能被清理——由写端 `flock` 与 CI 中“先准备、后构建”的顺序约束，不并发构建同一工作树。

### 不覆盖

断电耐久性（未测）、跨文件系统的 store（不支持；store 固定在仓库内）、Windows（`fcntl` 不可用，构建链本就是 Linux）。
