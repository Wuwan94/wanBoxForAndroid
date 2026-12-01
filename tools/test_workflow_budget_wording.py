# @author 雾晚
"""工作流注释里的体积预算口径必须与 tools/size_budget.py 的实际硬门禁一致（26 MiB）。"""
from __future__ import annotations

import importlib.util
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("size_budget", ROOT / "tools" / "size_budget.py")
size_budget = importlib.util.module_from_spec(spec)
spec.loader.exec_module(size_budget)


class WorkflowBudgetWordingTest(unittest.TestCase):
    def test_verify_android_comments_state_the_enforced_budget(self):
        self.assertEqual(26 * 1024 * 1024, size_budget.LIMIT)
        text = (ROOT / ".github" / "workflows" / "verify-android.yml").read_text(encoding="utf-8")
        comments = [line for line in text.splitlines() if line.lstrip().startswith("#")]
        budget_lines = [line for line in comments if re.search(r"\d+ MiB[^。]*预算", line)]
        self.assertTrue(budget_lines, "应有一行注释说明下载预算")
        for line in budget_lines:
            self.assertIn("26 MiB", line)
            self.assertNotRegex(line, r"\b25 MiB")


if __name__ == "__main__":
    unittest.main()
