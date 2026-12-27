# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""离线守卫：仓库文档里的相对 Markdown 链接必须指向存在的路径。"""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LINK = re.compile(r"\]\(([^)\s]+)\)")
FENCE = re.compile(r"```.*?```", re.S)


def markdown_files():
    files = [ROOT / "README.md", ROOT / "CONTRIBUTING.md", ROOT / "SECURITY.md"]
    files += sorted((ROOT / "docs").rglob("*.md"))
    files += sorted((ROOT / ".github").rglob("*.md"))
    return [p for p in files if p.is_file()]


def missing_targets():
    missing = []
    for path in markdown_files():
        text = FENCE.sub("", path.read_text(encoding="utf-8"))
        for match in LINK.finditer(text):
            target = match.group(1).strip("<>")
            if target.startswith(("http://", "https://", "mailto:", "#")):
                continue
            local = target.split("#", 1)[0].split("?", 1)[0]
            if local and not (path.parent / local).resolve().exists():
                missing.append((path.relative_to(ROOT).as_posix(), target))
    return missing


class MarkdownLocalLinksTest(unittest.TestCase):
    def test_relative_links_exist(self):
        self.assertEqual([], missing_targets())
