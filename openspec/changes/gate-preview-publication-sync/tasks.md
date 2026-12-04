## 1. 发布证据核验与文档回填补丁

- [x] 1.1 以合成 fixture 先写失败测试：未发布 / 草稿 / 非 prerelease、tag SHA 错、资产缺失 / 未上传 / 大小或摘要不符 / SHA256SUMS 不符 / 候选不符 / module.prop 不符、API 未知、被更新预览超越。
- [x] 1.2 实现 `verify_publication` 与 `plan_sync`，只改当前区受管片段；补二次运行无差异、并发两候选不回退、历史归档不变、CLI 不加 `--apply` 不写盘等测试。
- [x] 1.3 一致性检查器当前区按首个二级标题界定，并拦截已被取代预览的残留链接。
- [x] 1.4 本地：`uv run python -m unittest discover -s tools -p 'test_*.py'`、`python3 tools/check_current_version_docs.py`、`git diff --check`。

## 2. 旧预览清理门控

- [x] 2.1 先写失败测试（假 GitHub fixture，全部 dry-run 或记录型删除器）：文档未回填延后、任一失败 / 未知 / 被超越保留、候选不符保留、稳定版与无关 tag 不入计划、部分完成后重跑幂等。
- [x] 2.2 实现 `plan_cleanup` / `run_cleanup` 与 CLI 门控参数；`preview.yml` 生成回填工件并新增 `cleanup_preview` 入口，`release.yml` 同步参数；工作流顺序由文本契约测试锁住。
- [ ] 2.3 CI 验证（待授权）：在 PR 上由 `Verify Android Build` 跑 `tools/` 单测；`Preview Build` 的发布 / 清理路径只在获准发布时验证——期望发布 job 产出 `preview-docs-backfill` 工件且清理步骤报告 `deferred_docs`，回填合入后以 `cleanup_preview=true`（先保持 dry-run）回传 `preview-cleanup-plan` 工件。

## 3. 当前状态回填

- [x] 3.1 以 GitHub API 匿名只读与资产下载回读整理 `v3.0.20-preview.1` 证据，用工具生成并应用回填；二次运行补丁为空。
- [x] 3.2 `verify-android.yml` 注释改为 26 MiB，并加注释口径测试。
- [ ] 3.3 真机：不适用（本变更不改变 APK / 模块行为）。
