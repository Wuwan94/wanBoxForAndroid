# 任务：WebUI 生命周期共享忙态验证（切片 D · WebUI）

## 1. 双向交错测试与最小修正

- [x] 1.1 在 `rootmodule/test_webui.mjs` 增加可编排 bridge stub、可控时钟（MockTimers `setTimeout`/`Date`）与独立按钮句柄；覆盖 perform→导出、导出→启停两个方向 × 成功/非零退出/同步回调成功/同步回调失败/抛错/60 秒超时，以及导出内容与“bridge 缺少 exec”禁用。
- [x] 1.2 在基线实现上运行，观察是否发现缺口：27/27 通过，未发现缺口，故不修改 WebUI 实现（不为覆盖率重写状态机）。
- [x] 1.3 用 7 个人工变异（导出/perform 不检查 busy、导出用独立忙标志、不删除回调、去掉超时、导出不释放 busy、无桥接仍启用）验证测试灵敏度：每个变异至少 2 个用例失败；变异后已还原，`app.mjs` 与基线逐字节一致。
- [x] 1.4 本地静态校验：`node --test rootmodule/test_webui.mjs`、`git diff --check`。WebUI 四个分发文件未改动，1 MiB 体积预算不受影响。

## 2. CI 验证

- [ ] 2.1 `verify-android.yml` 的 `Run WebUI behavior tests` 与 Root 作业中的 `node --test rootmodule/test_webui.mjs` 通过；回传 run 链接与 runner Node 版本（`Date` mock 需 Node ≥ 20.11）。本地未推送，待单独授权。
- [ ] 2.2 真机：KernelSU/APatch WebUI 启停/状态/导出，进行中连点其他按钮不重入；无设备时填“未测”。

## TDD 记录

- 新增 14 个用例在实现前编写并运行，基线实现即绿（27/27）。“红灯”证据来自变异测试：如导出不检查 busy 时，`perform 进行中点导出（success）` 断言 bridge 调用应为 `[start]`，实际为 `[start, logs]`。
