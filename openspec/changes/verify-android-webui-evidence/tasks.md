## 1. WebUI 门禁证据：实现与离线验证

- [x] 1.1 红测：`tools/test_size_budget.py` 增补文件缺失/多出、坏 ZIP、1 MiB 边界/超界、同大小异内容、合一包 WebUI 与内嵌 APK、普通 ZIP + APK = 27,262,976 / +1 边界；确认在基线实现下失败。
- [x] 1.2 `tools/size_budget.py`：逐文件 SHA-256 比对、缺/多项报错、`--bundle`；保留 `--webui-source` 1 MiB 硬判与回归基线；重跑转绿。
- [x] 1.3 红测 `tools/test_webui_evidence.py` → 实现 `tools/webui_evidence.py`（probe / module-zip / summarize）。
- [x] 1.4 红测 `tools/test_verify_android_workflow.py`（离线解析并评估 if/needs：同仓 PR、fork PR、main 派发、分支派发、`skip_app=true`、APK 缺失、模拟器失败但模块生成、模块未生成、libcore 失败）→ 修改 `verify-android.yml` 与 `preview.yml` 候选体积行。
- [x] 1.5 本地静态校验：`node --test rootmodule/test_webui.mjs`、`python3 -m unittest discover -s tools -p 'test_*.py'`、actionlint、`git diff --check`、仓库治理检查。

## 2. CI 验证（需单独授权，未执行）

- [ ] 2.1 推送功能分支并开 PR：`Verify Android Build` 中 `Root WebUI tests and size`、`Build Android Debug APK`、`WebUI evidence summary` 均运行；回传 run 链接、head SHA，以及 `webui-source-probe-evidence` 与 `module-zip-webui-evidence` 两个 artifact 的 `status.json`。
- [ ] 2.2 在 main（合并后）与该功能分支各手动派发一次（`skip_app=false`）：两次都应出现上述三个作业与两份证据；汇总的 ref/head SHA 分别对应派发分支，不得以 PR CI 代替。
- [ ] 2.3 手动派发 `skip_app=true`：仅 WebUI 作业与汇总运行，真实 ZIP 记「未测（skip_app=true，不是完整 CI）」。
- [ ] 2.4 若任一 run 失败，先以同一 SHA、同参数复跑一次；仍失败再看日志修正，不放宽断言。
- [ ] 2.5 下一次 Preview 候选（`preview.yml`）运行时回传 `candidate-size-budget.json` 中 `bundle_webui_match` / `bundle_apk_match`。
- [ ] 2.6 归档：将本变更 delta 合入 `openspec/specs/root-module-webui/spec.md`。
