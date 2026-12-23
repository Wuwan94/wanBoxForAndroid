#!/usr/bin/env python3
# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""WebUI 门禁证据：源/探针与真实普通模块 ZIP 分开产出、分开命名，再汇总。

子命令：
  probe       由四个固定源文件生成门禁探针 ZIP，跑 size_budget --webui-only；
              产出 webui-source-probe.{zip,json,md} 与 status.json（real_package=false）。
              探针不是实包，不能代替真实模块 ZIP 证据。
  module-zip  对真实普通模块 ZIP 跑 size_budget --webui-only；产出 module-zip-webui.{json,md}
              与 status.json（real_package=true）。ZIP 不存在时写「未测」及原因并以 1 退出：
              该子命令只在完整 app 作业中调用，完整运行缺实包不得标绿。
  summarize   读两份证据，输出事件、ref、head SHA、run 链接与各项 通过/失败/未测；
              完整运行（未设 skip_app=true）缺实包证据或任一失败即以 1 退出。
              skip_app=true 是明确跳过：实包记为「未测」，并注明这不是完整 CI。

退出码：0 通过；1 失败或必需证据未测；2 参数错误。
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import zipfile

SIZE_BUDGET = Path(__file__).with_name("size_budget.py")
WEBUI_FILES = ("index.html", "app.mjs", "controller.mjs", "style.css")
PROBE_KIND = "webui-source-probe"
MODULE_KIND = "module-zip-webui"
PROBE_ARTIFACT = "webui-source-probe-evidence"
MODULE_ARTIFACT = "module-zip-webui-evidence"
LABELS = {"pass": "通过", "fail": "失败", "untested": "未测"}


def write_status(out: Path, status: dict) -> None:
    (out / "status.json").write_text(json.dumps(status, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def run_budget(module: Path, source: str, json_out: Path) -> tuple[int, str]:
    completed = subprocess.run(
        [sys.executable, str(SIZE_BUDGET), "--module", str(module), "--webui-source", source,
         "--webui-only", "--json", str(json_out)],
        capture_output=True, text=True, check=False,
    )
    return completed.returncode, (completed.stdout + completed.stderr).strip()


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def probe(args) -> int:
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    archive = out / f"{PROBE_KIND}.zip"
    source = Path(args.webui_source)
    try:
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as output:
            for name in WEBUI_FILES:
                output.write(source / name, f"webroot/{name}")
        code, log = run_budget(archive, args.webui_source, out / f"{PROBE_KIND}.json")
    except OSError as error:
        code, log = 2, f"错误：无法生成探针：{error}"
    size_ok = code == 0
    node_ok = args.node_outcome == "success"
    status = "pass" if size_ok and node_ok else "fail"
    write_status(out, {
        "kind": PROBE_KIND,
        "real_package": False,
        "status": status,
        "node": args.node_outcome,
        "size_budget_exit": code,
    })
    (out / f"{PROBE_KIND}.md").write_text(
        "### WebUI 源文件 / 门禁探针证据（探针不是实包）\n\n"
        f"- Node 行为测试：{args.node_outcome}\n"
        f"- 源 + 探针 ZIP 1 MiB 与内容门禁：{'通过' if size_ok else f'失败（退出码 {code}）'}\n"
        f"- 结论：{LABELS[status]}\n\n```\n{log}\n```\n",
        encoding="utf-8",
    )
    print(log)
    return 0 if status == "pass" else 1


def module_zip(args) -> int:
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    module = Path(args.module)
    if not module.is_file():
        reason = f"真实普通模块 ZIP 未生成：{args.module} 不存在"
        write_status(out, {"kind": MODULE_KIND, "real_package": True, "status": "untested", "reason": reason})
        (out / f"{MODULE_KIND}.md").write_text(
            f"### 真实普通模块 ZIP WebUI 检查（--webui-only）\n\n- 结论：未测\n- 原因：{reason}\n",
            encoding="utf-8",
        )
        print(f"未测：{reason}", file=sys.stderr)
        return 1
    code, log = run_budget(module, args.webui_source, out / f"{MODULE_KIND}.json")
    status = "pass" if code == 0 else "fail"
    write_status(out, {
        "kind": MODULE_KIND,
        "real_package": True,
        "status": status,
        "module": module.name,
        "module_bytes": module.stat().st_size,
        "module_sha256": sha256(module),
        "size_budget_exit": code,
    })
    (out / f"{MODULE_KIND}.md").write_text(
        "### 真实普通模块 ZIP WebUI 检查（--webui-only）\n\n"
        f"- 文件：`{module.name}`，{module.stat().st_size} B，SHA-256 `{sha256(module)}`\n"
        f"- 结论：{LABELS[status]}\n\n```\n{log}\n```\n",
        encoding="utf-8",
    )
    print(log)
    return 0 if status == "pass" else 1


def read_status(directory: Path, kind: str) -> dict | None:
    path = directory / "status.json"
    try:
        status = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return None
    if not isinstance(status, dict) or status.get("kind") != kind or status.get("status") not in LABELS:
        return None
    if status.get("real_package") is not (kind == MODULE_KIND):
        return None
    return status


def summarize(args) -> int:
    evidence = Path(args.evidence_dir)
    full_run = args.skip_app != "true"
    probe_status = read_status(evidence / PROBE_ARTIFACT, PROBE_KIND)
    module_status = read_status(evidence / MODULE_ARTIFACT, MODULE_KIND)

    rows = []
    failed = False
    if probe_status is None:
        rows.append(("WebUI 源/探针 + Node 行为", "未测", f"缺少 {PROBE_ARTIFACT}（Root WebUI tests and size 作业结果 {args.webui_job}）"))
        failed = True
    else:
        rows.append(("WebUI 源/探针 + Node 行为", LABELS[probe_status["status"]],
                     f"探针非实包；Node 行为测试 {probe_status.get('node', '未知')}"))
        failed |= probe_status["status"] != "pass"

    if module_status is None or module_status["status"] == "untested":
        if not full_run:
            reason = "skip_app=true 明确跳过 libcore/app 作业，未构建真实模块 ZIP；这不是完整 CI"
        elif module_status is not None:
            reason = f"{module_status.get('reason', '原因未记录')}（app 作业结果 {args.app_job}）"
        else:
            reason = f"缺少 {MODULE_ARTIFACT}（app 作业结果 {args.app_job}），完整运行缺实包不得标绿"
        rows.append(("真实普通模块 ZIP（--webui-only）", "未测", reason))
        failed |= full_run
    else:
        detail = f"{module_status.get('module', '')} SHA-256 {module_status.get('module_sha256', '未记录')}"
        rows.append(("真实普通模块 ZIP（--webui-only）", LABELS[module_status["status"]], detail))
        failed |= module_status["status"] != "pass"

    lines = [
        "### WebUI 证据汇总",
        "",
        f"- 事件：`{args.event}`",
        f"- ref：`{args.ref}`",
        f"- head SHA：`{args.sha}`",
        f"- run：{args.run_url}",
        f"- 模式：{'完整运行' if full_run else 'skip_app=true（明确跳过，不是完整 CI）'}",
        f"- 作业：Root WebUI tests and size = {args.webui_job}；Build Android Debug APK = {args.app_job}",
        "",
        "| 项目 | 结果 | 说明 |",
        "| --- | --- | --- |",
        *[f"| {name} | {result} | {detail} |" for name, result, detail in rows],
        "",
        f"判定：{'FAIL' if failed else 'PASS'}",
        "",
    ]
    text = "\n".join(lines)
    with open(args.out, "a", encoding="utf-8") as handle:
        handle.write(text)
    print(text)
    return 1 if failed else 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("probe")
    p.add_argument("--webui-source", required=True)
    p.add_argument("--out", required=True)
    p.add_argument("--node-outcome", required=True, help="Node 行为测试步骤的 outcome")

    m = sub.add_parser("module-zip")
    m.add_argument("--module", required=True)
    m.add_argument("--webui-source", required=True)
    m.add_argument("--out", required=True)

    s = sub.add_parser("summarize")
    s.add_argument("--evidence-dir", required=True)
    s.add_argument("--out", required=True)
    for name in ("event", "ref", "sha", "run-url", "app-job", "webui-job"):
        s.add_argument(f"--{name}", required=True)
    s.add_argument("--skip-app", default="")

    args = parser.parse_args()
    return {"probe": probe, "module-zip": module_zip, "summarize": summarize}[args.command](args)


if __name__ == "__main__":
    sys.exit(main())
