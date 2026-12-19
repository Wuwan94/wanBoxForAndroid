import contextlib
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile


SCRIPT = Path(__file__).with_name("size_budget.py")
SPEC = importlib.util.spec_from_file_location("size_budget", SCRIPT)
size_budget = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(size_budget)


class SizeBudgetLabelTest(unittest.TestCase):
    def test_default_limit_is_reported_as_30_mib(self):
        with tempfile.TemporaryDirectory() as temp:
            module = Path(temp) / "module.zip"
            apk = Path(temp) / "app.apk"
            module.write_bytes(b"module")
            apk.write_bytes(b"apk")
            output = io.StringIO()
            args = [
                "size_budget.py",
                "--module", str(module),
                "--apk", str(apk),
                "--enforce-limit",
            ]
            with patch("sys.argv", args), contextlib.redirect_stdout(output):
                result = size_budget.main()

        self.assertEqual(0, result)
        self.assertEqual(31_457_280, size_budget.LIMIT)
        self.assertIn("(30 MiB)", output.getvalue())
        self.assertNotIn("(26 MiB)", output.getvalue())


class SizeBudgetWebUITest(unittest.TestCase):
    files = (
        "index.html",
        "app.mjs",
        "controller.mjs",
        "style.css",
    )

    def run_budget(self, source: Path, module_zip: Path, apk: Path, json_out: Path | None = None) -> int:
        args = [
            "size_budget.py",
            "--module", str(module_zip),
            "--apk", str(apk),
            "--webui-source", str(source),
            "--enforce-limit",
        ]
        if json_out is not None:
            args.extend(["--json", str(json_out)])
        with patch("sys.argv", args), contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            return size_budget.main()

    def setup_payloads(self, temp: Path, source_bytes: int = 1, packaged_bytes: int = 1):
        source = temp / "webroot"
        source.mkdir()
        for name in self.files:
            (source / name).write_bytes(b"x")
        (source / "index.html").write_bytes(b"x" * source_bytes)
        module_zip = temp / "module.zip"
        with zipfile.ZipFile(module_zip, "w", compression=zipfile.ZIP_DEFLATED) as archive:
            for name in self.files:
                data = b"x" * (packaged_bytes if name == "index.html" else 1)
                archive.writestr(f"webroot/{name}", data)
        apk = temp / "app.apk"
        apk.write_bytes(b"apk")
        return source, module_zip, apk

    def test_source_webui_over_one_mib_fails(self):
        with tempfile.TemporaryDirectory() as temp:
            source, module_zip, apk = self.setup_payloads(Path(temp), source_bytes=(1 << 20) + 1)
            result = self.run_budget(source, module_zip, apk)
        self.assertEqual(1, result)

    def test_packaged_webui_over_one_mib_fails(self):
        with tempfile.TemporaryDirectory() as temp:
            source, module_zip, apk = self.setup_payloads(Path(temp), packaged_bytes=(1 << 20) + 1)
            result = self.run_budget(source, module_zip, apk)
        self.assertEqual(1, result)

    def test_json_report_includes_source_and_packaged_webui_bytes(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source, module_zip, apk = self.setup_payloads(root)
            report = root / "budget.json"
            result = self.run_budget(source, module_zip, apk, report)
            payload = json.loads(report.read_text())
        self.assertEqual(0, result)
        self.assertEqual(4, payload["source_webui"])
        self.assertEqual(4, payload["package_webui_uncompressed"])
        self.assertEqual(1 << 20, payload["webui_limit"])

    def test_webui_only_gate_runs_without_apk_or_download_total(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source, module_zip, _apk = self.setup_payloads(root)
            report = root / "webui-budget.json"
            args = [
                "size_budget.py",
                "--module", str(module_zip),
                "--webui-source", str(source),
                "--webui-only",
                "--json", str(report),
            ]
            with patch("sys.argv", args), contextlib.redirect_stdout(io.StringIO()):
                result = size_budget.main()
            payload = json.loads(report.read_text())

        self.assertEqual(0, result)
        self.assertEqual(4, payload["source_webui"])
        self.assertEqual(4, payload["package_webui_uncompressed"])
        self.assertNotIn("total", payload)



WEBUI_FILES = ("index.html", "app.mjs", "controller.mjs", "style.css")


def write_source(root: Path, payload: dict[str, bytes] | None = None) -> Path:
    source = root / "webroot"
    source.mkdir()
    payload = payload or {name: f"<{name}>".encode() for name in WEBUI_FILES}
    for name, data in payload.items():
        (source / name).write_bytes(data)
    return source


def write_module(path: Path, webui: dict[str, bytes], extra: dict[str, bytes] | None = None) -> Path:
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("module.prop", b"id=wanbox\n")
        for name, data in webui.items():
            archive.writestr(f"webroot/{name}", data)
        for name, data in (extra or {}).items():
            archive.writestr(name, data)
    return path


def run_cli(*argv: str) -> tuple[int, str, str]:
    out, err = io.StringIO(), io.StringIO()
    with patch("sys.argv", ["size_budget.py", *argv]), contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
        try:
            code = size_budget.main()
        except SystemExit as exit_:
            code = exit_.code
    return code, out.getvalue(), err.getvalue()


class SizeBudgetWebUIEvidenceTest(unittest.TestCase):
    """真实模块 ZIP 与源 WebUI 的文件集、内容、边界与合一包核对。"""

    def setUp(self):
        self._temp = tempfile.TemporaryDirectory()
        self.root = Path(self._temp.name)
        self.payload = {name: f"<{name}> v1".encode() for name in WEBUI_FILES}
        self.source = write_source(self.root, self.payload)

    def tearDown(self):
        self._temp.cleanup()

    def webui_only(self, module: Path, json_out: Path | None = None):
        args = ["--module", str(module), "--webui-source", str(self.source), "--webui-only"]
        if json_out is not None:
            args += ["--json", str(json_out)]
        return run_cli(*args)

    def test_missing_module_zip_is_an_input_error(self):
        code, _out, err = self.webui_only(self.root / "absent.zip")
        self.assertEqual(2, code)
        self.assertIn("absent.zip", err)

    def test_invalid_zip_is_an_input_error_not_a_pass(self):
        broken = self.root / "broken.zip"
        broken.write_bytes(b"PK\x03\x04 definitely not a zip")
        code, _out, err = self.webui_only(broken)
        self.assertEqual(2, code)
        self.assertIn("WebUI", err)

    def test_zip_missing_one_webui_file_is_rejected(self):
        partial = dict(self.payload)
        partial.pop("style.css")
        module = write_module(self.root / "m.zip", partial)
        code, _out, err = self.webui_only(module)
        self.assertEqual(2, code)
        self.assertIn("style.css", err)

    def test_zip_with_extra_webui_file_is_rejected(self):
        module = write_module(self.root / "m.zip", self.payload, {"webroot/evil.js": b"x"})
        code, _out, err = self.webui_only(module)
        self.assertEqual(2, code)
        self.assertIn("evil.js", err)

    def test_source_missing_file_is_rejected(self):
        (self.source / "app.mjs").unlink()
        module = write_module(self.root / "m.zip", self.payload)
        code, _out, err = self.webui_only(module)
        self.assertEqual(2, code)
        self.assertIn("app.mjs", err)

    def test_exactly_one_mib_passes_and_one_byte_more_fails(self):
        boundary = dict(self.payload)
        others = sum(len(boundary[name]) for name in WEBUI_FILES if name != "index.html")
        boundary["index.html"] = b"a" * ((1 << 20) - others)
        (self.source / "index.html").write_bytes(boundary["index.html"])
        module = write_module(self.root / "edge.zip", boundary)
        report = self.root / "edge.json"
        code, _out, _err = self.webui_only(module, report)
        self.assertEqual(0, code)
        self.assertEqual(1 << 20, json.loads(report.read_text())["package_webui_uncompressed"])

        boundary["index.html"] += b"a"
        (self.source / "index.html").write_bytes(boundary["index.html"])
        module = write_module(self.root / "over.zip", boundary)
        code, _out, err = self.webui_only(module)
        self.assertEqual(1, code)
        self.assertIn("1 MiB", err)

    def test_same_size_but_different_content_is_rejected(self):
        tampered = dict(self.payload)
        original = tampered["controller.mjs"]
        tampered["controller.mjs"] = original[:-1] + (b"X" if original[-1:] != b"X" else b"Y")
        self.assertEqual(len(original), len(tampered["controller.mjs"]))
        module = write_module(self.root / "same-size.zip", tampered)
        report = self.root / "same-size.json"
        code, _out, err = self.webui_only(module, report)
        self.assertEqual(1, code)
        self.assertIn("controller.mjs", err)
        self.assertFalse(json.loads(report.read_text())["webui_content_match"])

    def test_matching_content_is_recorded_per_file(self):
        module = write_module(self.root / "ok.zip", self.payload)
        report = self.root / "ok.json"
        code, _out, _err = self.webui_only(module, report)
        payload = json.loads(report.read_text())
        self.assertEqual(0, code)
        self.assertTrue(payload["webui_content_match"])
        self.assertEqual(sorted(WEBUI_FILES), sorted(payload["webui_files"]))
        expected = "sha256:" + hashlib.sha256(b"<index.html> v1").hexdigest()
        self.assertEqual(expected, "sha256:" + payload["webui_files"]["index.html"]["sha256"])


class SizeBudgetDownloadTotalTest(unittest.TestCase):
    """普通模块 ZIP + APK 严格 <= 31,457,280 B；合一包不替代总量口径。"""

    def setUp(self):
        self._temp = tempfile.TemporaryDirectory()
        self.root = Path(self._temp.name)
        self.payload = {name: f"<{name}>".encode() for name in WEBUI_FILES}
        self.source = write_source(self.root, self.payload)
        self.module = write_module(self.root / "module.zip", self.payload)

    def tearDown(self):
        self._temp.cleanup()

    def apk_of_total(self, total: int) -> Path:
        apk = self.root / "app.apk"
        size = total - self.module.stat().st_size
        with zipfile.ZipFile(apk, "w", zipfile.ZIP_STORED) as archive:
            archive.writestr("AndroidManifest.xml", b"m")
        padding = size - apk.stat().st_size
        self.assertGreaterEqual(padding, 0)
        with apk.open("ab") as handle:
            handle.truncate(apk.stat().st_size + padding)
        self.assertEqual(size, apk.stat().st_size)
        return apk

    def test_total_equal_to_30_mib_passes(self):
        apk = self.apk_of_total(31_457_280)
        code, out, _err = run_cli("--module", str(self.module), "--apk", str(apk), "--enforce-limit")
        self.assertEqual(0, code)
        self.assertIn("31457280", out)
        self.assertIn("(30 MiB)", out)

    def test_total_one_byte_over_30_mib_fails(self):
        apk = self.apk_of_total(31_457_281)
        code, _out, err = run_cli("--module", str(self.module), "--apk", str(apk), "--enforce-limit")
        self.assertEqual(1, code)
        self.assertIn("31457281", err)

    def make_bundle(self, apk: Path, webui: dict[str, bytes] | None = None, manager: bytes | None = None) -> Path:
        bundle = self.root / "with-manager.zip"
        with zipfile.ZipFile(bundle, "w", zipfile.ZIP_DEFLATED) as archive:
            archive.writestr("module.prop", b"id=wanbox\n")
            for name, data in (webui or self.payload).items():
                archive.writestr(f"webroot/{name}", data)
            archive.writestr("manager.apk", apk.read_bytes() if manager is None else manager)
        return bundle

    def run_with_bundle(self, apk: Path, bundle: Path, json_out: Path):
        return run_cli(
            "--module", str(self.module), "--apk", str(apk), "--bundle", str(bundle),
            "--webui-source", str(self.source), "--enforce-limit", "--json", str(json_out),
        )

    def test_bundle_with_same_webui_and_embedded_apk_passes_and_total_uses_plain_module(self):
        apk = self.apk_of_total(1_000_000)
        bundle = self.make_bundle(apk)
        report = self.root / "r.json"
        code, _out, _err = self.run_with_bundle(apk, bundle, report)
        payload = json.loads(report.read_text())
        self.assertEqual(0, code)
        self.assertEqual(1_000_000, payload["total"])
        self.assertTrue(payload["bundle_webui_match"])
        self.assertTrue(payload["bundle_apk_match"])

    def test_bundle_embedding_a_different_apk_fails(self):
        apk = self.apk_of_total(1_000_000)
        bundle = self.make_bundle(apk, manager=b"another apk")
        code, _out, err = self.run_with_bundle(apk, bundle, self.root / "r.json")
        self.assertEqual(1, code)
        self.assertIn("manager.apk", err)

    def test_bundle_with_stale_webui_fails(self):
        apk = self.apk_of_total(1_000_000)
        stale = dict(self.payload)
        stale["app.mjs"] = b"<app.mjs-old>"
        bundle = self.make_bundle(apk, webui=stale)
        code, _out, err = self.run_with_bundle(apk, bundle, self.root / "r.json")
        self.assertEqual(1, code)
        self.assertIn("app.mjs", err)

    def test_bundle_requires_webui_source(self):
        apk = self.apk_of_total(1_000_000)
        bundle = self.make_bundle(apk)
        code, _out, _err = run_cli("--module", str(self.module), "--apk", str(apk), "--bundle", str(bundle))
        self.assertEqual(2, code)


if __name__ == "__main__":
    unittest.main()
