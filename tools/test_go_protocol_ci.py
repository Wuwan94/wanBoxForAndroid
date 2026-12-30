"""@author 雾晚: 三条构建流水线必须编译并测试 libcore 全部协议包（preview.9 复审 CI 项）。"""

import re
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS = ("verify-android.yml", "preview.yml", "release.yml")
# vless/reality_compat_test.go 只在 with_utls 下编译；与发行构建保持同一组标签。
# CI 测试标签必须逐字等于 libcore/build.sh 的默认 CORE_TAGS（发布构建口径），
# 否则 ebpf/netbird 等 enabled 分支只在发布包里存在、单测却走 stub。
RELEASE_CORE_TAGS = re.search(
    r'CORE_TAGS="\$\{WANBOX_CORE_TAGS:-([^}]*)\}"', (ROOT / "libcore/build.sh").read_text()
).group(1)
TAGS = f"-tags={RELEASE_CORE_TAGS}"


def go_test_commands(file_name):
    text = (ROOT / ".github/workflows" / file_name).read_text()
    return [line.strip() for line in text.splitlines() if "cd libcore && go test " in line]


class GoProtocolCI(unittest.TestCase):
    def test_every_workflow_tests_all_protocol_packages_with_release_tags(self):
        for file_name in WORKFLOWS:
            with self.subTest(workflow=file_name):
                commands = go_test_commands(file_name)
                self.assertTrue(
                    any(TAGS in line and "./internal/..." in line and "./protocol/...)" in line for line in commands),
                    commands,
                )

    def test_every_tagged_go_test_uses_release_core_tags(self):
        self.assertNotIn("with_gvisor", RELEASE_CORE_TAGS)
        for file_name in WORKFLOWS:
            with self.subTest(workflow=file_name):
                tagged = [line for line in go_test_commands(file_name) if "-tags=" in line]
                self.assertTrue(tagged, file_name)
                for line in tagged:
                    self.assertIn(TAGS + " ", line)

    def test_every_workflow_runs_autoselect_under_race(self):
        for file_name in WORKFLOWS:
            with self.subTest(workflow=file_name):
                commands = go_test_commands(file_name)
                self.assertTrue(any("-race" in line and "./protocol/autoselect" in line for line in commands), commands)


if __name__ == "__main__":
    unittest.main()
