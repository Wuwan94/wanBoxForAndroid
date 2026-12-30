import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
# 与发布构建同一组标签：取 libcore/build.sh 默认 CORE_TAGS。
TAGS = "-tags=" + re.search(
    r'CORE_TAGS="\$\{WANBOX_CORE_TAGS:-([^}]*)\}"', (ROOT / "libcore/build.sh").read_text()
).group(1)


class XHTTPInboundCI(unittest.TestCase):
    def test_all_builds_run_transport_and_tagged_root_race_tests(self):
        for file_name in ("verify-android.yml", "preview.yml", "release.yml"):
            with self.subTest(workflow=file_name):
                text = (ROOT / ".github/workflows" / file_name).read_text()
                commands = [line for line in text.splitlines() if "cd libcore && go test " in line]
                pkg = "./protocol/vless/xhttp"
                # `./protocol/...` 覆盖 xhttp 在内的全部协议包（preview.9 复审 CI 项）。
                self.assertTrue(any((pkg in line or "./protocol/...)" in line) and "-race" not in line for line in commands))
                self.assertTrue(any(pkg in line and "-race" in line for line in commands))
                self.assertTrue(any(f"-race {TAGS} .)" in line for line in commands))

    def test_pr_gate_checks_example_through_both_registries(self):
        workflow = (ROOT / ".github/workflows/verify-android.yml").read_text()
        self.assertIn("python3 tools/check_xhttp_inbound_example.py", workflow)
        self.assertIn('sing-box check -c "$xhttp_example"', workflow)
        self.assertIn("TestVLESSXHTTPInboundExample", (ROOT / "libcore/vless_xhttp_inbound_test.go").read_text())
