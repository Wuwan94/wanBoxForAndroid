# @author 雾晚
"""工作流注释里的体积预算口径必须与 tools/size_budget.py 的实际硬门禁一致（30 MiB）。"""
from __future__ import annotations

import importlib.util
import re
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("size_budget", ROOT / "tools" / "size_budget.py")
size_budget = importlib.util.module_from_spec(spec)
spec.loader.exec_module(size_budget)


class WorkflowBudgetWordingTest(unittest.TestCase):
    def test_verify_android_comments_state_the_enforced_budget(self):
        self.assertEqual(30 * 1024 * 1024, size_budget.LIMIT)
        text = (ROOT / ".github" / "workflows" / "verify-android.yml").read_text(encoding="utf-8")
        comments = [line for line in text.splitlines() if line.lstrip().startswith("#")]
        budget_lines = [line for line in comments if re.search(r"\d+ MiB[^。]*预算", line)]
        self.assertTrue(budget_lines, "应有一行注释说明下载预算")
        for line in budget_lines:
            self.assertIn("30 MiB", line)
            self.assertNotRegex(line, r"\b(?:25|26) MiB")

    def test_sync_tool_limit_matches_budget(self):
        path = ROOT / "tools" / "diagnostics" / "sync_published_preview_docs.py"
        spec = importlib.util.spec_from_file_location("sync_published_preview_docs", path)
        sync_tool = importlib.util.module_from_spec(spec)
        assert spec.loader is not None
        sys.modules[spec.name] = sync_tool
        try:
            spec.loader.exec_module(sync_tool)
        finally:
            sys.modules.pop(spec.name, None)
        self.assertEqual(size_budget.LIMIT, sync_tool.SIZE_LIMIT)


if __name__ == "__main__":
    unittest.main()
