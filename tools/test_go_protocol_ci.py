"""@author 雾晚: 三条构建流水线必须编译并测试 libcore 全部协议包（preview.9 复审 CI 项）。"""

import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORKFLOWS = ("verify-android.yml", "preview.yml", "release.yml")
# vless/reality_compat_test.go 只在 with_utls 下编译；与发行构建保持同一组标签。
TAGS = "-tags=with_clash_api,with_gvisor,with_quic,with_wireguard,with_utls"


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

    def test_every_workflow_runs_autoselect_under_race(self):
        for file_name in WORKFLOWS:
            with self.subTest(workflow=file_name):
                commands = go_test_commands(file_name)
                self.assertTrue(any("-race" in line and "./protocol/autoselect" in line for line in commands), commands)


if __name__ == "__main__":
    unittest.main()
