## Why

`v3.0.20-preview.1` 已于 Sat 2026-11-28 11:54 PM CST (UTC+08:00) 公开发布（tag 与批准提交同为 `81d9367`），但 README 徽章、`docs/current-version.zh-CN.md` 与 `check_current_version_docs.py` 的 `PUBLISHED_PREVIEW` 仍停在已被清理的 `v3.0.19-preview.4`。离线一致性检查照常通过，因为它只比对仓库文本、不核验公开状态；发布后的文档回填全靠人工，旧预览清理又在同一发布 job 内直接执行，文档是否已对齐不在门控里。

## What Changes

- 新增 `tools/diagnostics/sync_published_preview_docs.py`：把 Release / tag / 四件套回读 / 候选清单整理成发布证据，核验（未发布或草稿、资产缺失或大小 / 摘要不符、tag 不指向批准 SHA、API 状态未知、被更新预览超越）后才生成可审查的统一补丁与报告；只改当前区受管片段（徽章、中英文快照、下载表预览列、版本表两行与状态段、预览四件套块、CHANGELOG 本版条目、发行说明候选抬头、检查器受管常量），历史归档不改；同一证据二次运行无差异；不提交、不推送 main。
- `tools/prune_prereleases.py` 改为显式门控：发布 → tag 剥离后等于批准 SHA → 四件套可读且与候选 SHA-256 / 尺寸一致 → 文档回填已生效（`docs_backfilled`）→ 才清理；失败、状态未知或被超越一律保留（退出码 1），文档未回填则延后（退出码 0）；`--dry-run` 只报告计划；重跑会重新计算计划，可幂等续跑。稳定版、草稿、alpha/beta 与无关 tag 不入计划。
- `.github/workflows/preview.yml`：发布 job 在核对 tag 后生成 `preview-docs-backfill` 工件（证据、补丁、报告），清理步骤带上门控参数（发布当次必然延后）；新增手动 `cleanup_preview` 入口（默认 `cleanup_dry_run=true`，要求 main 上文档已记载该预览、批准 SHA 与文档一致，并下载发布 run 的 `preview-candidate` 工件复核）。`release.yml` 的旧预览清理步骤同步传入门控参数。
- 一致性检查器：当前区改为「首个二级标题之前」而非固定 14 行；拦截当前区残留的已被取代预览 Release / 下载链接。
- 用该工具对真实状态生成并应用 `v3.0.20-preview.1` 的回填；证据存于 `docs/release-evidence/v3.0.20-preview.1.json`。
- `verify-android.yml` 中一行注释由不实的「25 MiB」改为实际的 26 MiB（27,262,976 B），只动注释。

## Capabilities

### Modified Capabilities
- `repository-governance`：增补预览发布后的文档回填与旧预览清理门控契约。

## Impact

- 只涉及开发工具（`tools/`、`tools/diagnostics/`）、GitHub Actions 工作流与文档；不涉及 libcore、Android 代码、构建链版本或 `nb4a.properties`。
- 本变更本身不触发任何发布、推送或远端清理；工作流改动需另行授权后才会在 GitHub 上运行。
