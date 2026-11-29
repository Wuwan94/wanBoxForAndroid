# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""WebUI 源/探针证据与真实普通模块 ZIP 证据：分开命名、未测显式、完整运行缺实包不标绿。"""
import contextlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile


SCRIPT = Path(__file__).with_name("webui_evidence.py")
SPEC = importlib.util.spec_from_file_location("webui_evidence", SCRIPT)
webui_evidence = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(webui_evidence)

WEBUI_FILES = ("index.html", "app.mjs", "controller.mjs", "style.css")


def run(*argv: str) -> tuple[int, str]:
    out = io.StringIO()
    with patch("sys.argv", ["webui_evidence.py", *argv]), contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
        try:
            code = webui_evidence.main()
        except SystemExit as exit_:
            code = exit_.code
    return code, out.getvalue()


class Fixture(unittest.TestCase):
    def setUp(self):
        self._temp = tempfile.TemporaryDirectory()
        self.root = Path(self._temp.name)
        self.source = self.root / "webroot"
        self.source.mkdir()
        for name in WEBUI_FILES:
            (self.source / name).write_bytes(f"<{name}>".encode())

    def tearDown(self):
        self._temp.cleanup()

    def module(self, override: dict[str, bytes] | None = None) -> Path:
        path = self.root / "wanbox-root-module-arm64-v8a.zip"
        with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("module.prop", b"id=wanbox\n")
            archive.writestr("bin/rootbox", b"\x7fELF")
            for name in WEBUI_FILES:
                archive.writestr(f"webroot/{name}", (override or {}).get(name, f"<{name}>".encode()))
        return path

    def status(self, directory: Path) -> dict:
        return json.loads((directory / "status.json").read_text(encoding="utf-8"))


class ProbeEvidenceTest(Fixture):
    def test_probe_writes_its_own_names_and_marks_itself_not_a_real_package(self):
        out = self.root / "webui-source-probe"
        code, _ = run("probe", "--webui-source", str(self.source), "--out", str(out), "--node-outcome", "success")
        self.assertEqual(0, code)
        self.assertTrue((out / "webui-source-probe.json").is_file())
        self.assertTrue((out / "webui-source-probe.md").is_file())
        self.assertFalse(any("module-zip" in p.name for p in out.iterdir()))
        status = self.status(out)
        self.assertEqual("webui-source-probe", status["kind"])
        self.assertEqual("pass", status["status"])
        self.assertFalse(status["real_package"])
        self.assertIn("探针", (out / "webui-source-probe.md").read_text(encoding="utf-8"))

    def test_probe_fails_when_node_behaviour_tests_failed(self):
        out = self.root / "probe"
        code, _ = run("probe", "--webui-source", str(self.source), "--out", str(out), "--node-outcome", "failure")
        self.assertEqual(1, code)
        status = self.status(out)
        self.assertEqual("fail", status["status"])
        self.assertEqual("failure", status["node"])

    def test_probe_keeps_one_mib_hard_gate_on_source(self):
        (self.source / "style.css").write_bytes(b"a" * ((1 << 20) + 1))
        out = self.root / "probe"
        code, _ = run("probe", "--webui-source", str(self.source), "--out", str(out), "--node-outcome", "success")
        self.assertEqual(1, code)
        self.assertEqual("fail", self.status(out)["status"])


class ModuleZipEvidenceTest(Fixture):
    def test_real_module_zip_passes_with_separate_names(self):
        out = self.root / "module-zip-webui"
        code, _ = run("module-zip", "--module", str(self.module()), "--webui-source", str(self.source), "--out", str(out))
        self.assertEqual(0, code)
        self.assertTrue((out / "module-zip-webui.json").is_file())
        self.assertTrue((out / "module-zip-webui.md").is_file())
        self.assertFalse(any("probe" in p.name for p in out.iterdir()))
        status = self.status(out)
        self.assertEqual("module-zip-webui", status["kind"])
        self.assertTrue(status["real_package"])
        self.assertEqual("pass", status["status"])
        self.assertEqual(64, len(status["module_sha256"]))

    def test_real_module_zip_with_drifted_content_fails(self):
        out = self.root / "module-zip-webui"
        code, _ = run("module-zip", "--module", str(self.module({"app.mjs": b"<app.mjX>"})),
                      "--webui-source", str(self.source), "--out", str(out))
        self.assertEqual(1, code)
        self.assertEqual("fail", self.status(out)["status"])

    def test_missing_module_zip_is_recorded_as_untested_with_reason_and_fails(self):
        out = self.root / "module-zip-webui"
        missing = self.root / "rootmodule/build/wanbox-root-module-arm64-v8a.zip"
        code, _ = run("module-zip", "--module", str(missing), "--webui-source", str(self.source), "--out", str(out))
        self.assertEqual(1, code)
        status = self.status(out)
        self.assertEqual("untested", status["status"])
        self.assertIn("未生成", status["reason"])
        self.assertIn("未测", (out / "module-zip-webui.md").read_text(encoding="utf-8"))


class SummaryTest(Fixture):
    def evidence(self, probe: str | None = "pass", module: str | None = "pass") -> Path:
        directory = self.root / "webui-evidence"
        directory.mkdir(exist_ok=True)
        if probe is not None:
            target = directory / "webui-source-probe-evidence"
            target.mkdir()
            (target / "status.json").write_text(json.dumps(
                {"kind": "webui-source-probe", "status": probe, "real_package": False, "node": "success"}))
        if module is not None:
            target = directory / "module-zip-webui-evidence"
            target.mkdir()
            (target / "status.json").write_text(json.dumps(
                {"kind": "module-zip-webui", "status": module, "real_package": True, "reason": "fixture"}))
        return directory

    def summarize(self, directory: Path, *, event="pull_request", skip_app="", app="success", webui="success"):
        out = self.root / "summary.md"
        code, _ = run(
            "summarize", "--evidence-dir", str(directory), "--out", str(out),
            "--event", event, "--ref", "refs/heads/feature", "--sha", "a" * 40,
            "--run-url", "https://github.com/o/r/actions/runs/1",
            "--skip-app", skip_app, "--app-job", app, "--webui-job", webui,
        )
        return code, out.read_text(encoding="utf-8")

    def test_full_run_with_both_evidences_passing_is_green_and_lists_context(self):
        code, text = self.summarize(self.evidence())
        self.assertEqual(0, code)
        for needle in ("pull_request", "refs/heads/feature", "a" * 40, "actions/runs/1", "源/探针", "真实普通模块 ZIP"):
            self.assertIn(needle, text)

    def test_full_run_without_real_zip_evidence_is_untested_and_not_green(self):
        code, text = self.summarize(self.evidence(module=None), app="skipped")
        self.assertEqual(1, code)
        self.assertIn("未测", text)
        self.assertIn("skipped", text)

    def test_full_run_where_module_was_not_generated_is_not_green(self):
        code, text = self.summarize(self.evidence(module="untested"), app="failure")
        self.assertEqual(1, code)
        self.assertIn("未测", text)

    def test_probe_pass_never_substitutes_for_real_zip(self):
        directory = self.evidence(module=None)
        # 即便有人把探针证据放进实包目录，也不能被当作实包证据。
        fake = directory / "module-zip-webui-evidence"
        fake.mkdir()
        (fake / "status.json").write_text(json.dumps(
            {"kind": "webui-source-probe", "status": "pass", "real_package": False}))
        code, text = self.summarize(directory)
        self.assertEqual(1, code)
        self.assertIn("未测", text)

    def test_skip_app_is_explicit_skip_not_full_ci(self):
        code, text = self.summarize(self.evidence(module=None), event="workflow_dispatch", skip_app="true", app="skipped")
        self.assertEqual(0, code)
        self.assertIn("未测", text)
        self.assertIn("skip_app=true", text)
        self.assertIn("不是完整 CI", text)

    def test_probe_failure_is_red_even_when_real_zip_passes(self):
        code, _text = self.summarize(self.evidence(probe="fail"))
        self.assertEqual(1, code)

    def test_missing_probe_evidence_is_red(self):
        code, text = self.summarize(self.evidence(probe=None), webui="failure")
        self.assertEqual(1, code)
        self.assertIn("未测", text)

    def test_real_zip_failure_is_red(self):
        code, text = self.summarize(self.evidence(module="fail"))
        self.assertEqual(1, code)
        self.assertIn("失败", text)


if __name__ == "__main__":
    unittest.main()
