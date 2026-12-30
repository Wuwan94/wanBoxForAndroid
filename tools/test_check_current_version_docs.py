# @author 雾晚
"""当前版本文档一致性检查的离线回归测试。

`test_current_tree_passes_check` 校验仓库当前发布状态；其余用例证明检查器能识别
人为注入的漂移，而不是永远返回通过。
"""
from __future__ import annotations

import importlib.util
import json
import re
import shutil
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHECKER_PATH = ROOT / "tools" / "diagnostics" / "check_current_version_docs.py"

spec = importlib.util.spec_from_file_location("check_current_version_docs", CHECKER_PATH)
assert spec and spec.loader
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)


def make_tree() -> tuple[Path, tempfile.TemporaryDirectory]:
    tmp = tempfile.TemporaryDirectory(prefix="wanbox-doc-check-")
    root = Path(tmp.name)
    for rel in checker.FILES.values():
        source = ROOT / rel
        target = root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target)
    return root, tmp


class CheckerEntryPointTest(unittest.TestCase):
    """tools/check_current_version_docs.py 是文档与 CI 引用的入口，不能是符号链接
    （core.symlinks=false 的检出或 Windows 下会变成一行路径文本）。"""

    ENTRY = ROOT / "tools" / "check_current_version_docs.py"

    def test_entry_is_a_regular_file(self):
        self.assertFalse(self.ENTRY.is_symlink(), "入口必须是真实文件或 shim，不能是符号链接")
        self.assertTrue(self.ENTRY.is_file())

    def test_entry_runs_from_any_cwd(self):
        import subprocess
        import sys
        with tempfile.TemporaryDirectory() as tmp:
            result = subprocess.run(
                [sys.executable, str(self.ENTRY)], cwd=tmp, capture_output=True, text=True
            )
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)


class CurrentVersionDocsTest(unittest.TestCase):
    def test_current_tree_passes_check(self):
        """仓库当前状态必须与「正式 / 已发布预览」快照一致。"""
        self.assertEqual([], checker.failures(ROOT))

    def test_checker_flags_readme_drift(self):
        root, tmp = make_tree()
        try:
            readme = root / checker.FILES["readme"]
            text = readme.read_text(encoding="utf-8")
            text = text.replace(
                f"已发布预览版为 [{checker.PUBLISHED_PREVIEW}]",
                "已发布预览版为 [v3.0.13-preview.1]",
            )
            readme.write_text(text, encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("README.md" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_stale_version_metadata(self):
        root, tmp = make_tree()
        try:
            props = root / checker.FILES["properties"]
            props.write_text(
                props.read_text(encoding="utf-8").replace(
                    f"PRE_VERSION_NAME={checker.SOURCE_PREVIEW[1:]}", "PRE_VERSION_NAME=3.0.13-preview.1"
                ),
                encoding="utf-8",
            )
            errors = checker.failures(root)
            self.assertTrue(any("PRE_VERSION_NAME" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_release_commit_written_as_current_main(self):
        root, tmp = make_tree()
        try:
            current = root / checker.FILES["current"]
            current.write_text(
                current.read_text(encoding="utf-8").replace(
                    "| 源码预览线 |", "| 当前源码基线 |"
                ),
                encoding="utf-8",
            )
            errors = checker.failures(root)
            self.assertTrue(any("当前源码基线" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_previous_stable_tag(self):
        root, tmp = make_tree()
        try:
            readme = root / checker.FILES["readme"]
            readme.write_text(
                readme.read_text(encoding="utf-8").replace(
                    f"已发布正式版为 [{checker.STABLE_TAG}]",
                    "已发布正式版为 [v3.0.14]",
                    1,
                ),
                encoding="utf-8",
            )
            errors = checker.failures(root)
            self.assertTrue(any("v3.0.14" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_preview_status_mismatch(self):
        root, tmp = make_tree()
        try:
            notes = root / checker.FILES["notes"]
            text = notes.read_text(encoding="utf-8")
            if checker.SOURCE_PREVIEW == checker.PUBLISHED_PREVIEW:
                source_status = "状态：已发布的稳定性预览版"
                wrong_status = "状态：未发布的稳定性预览版候选"
            else:
                source_status = "状态：未发布的稳定性预览版候选"
                wrong_status = "状态：已发布的稳定性预览版"
            self.assertIn(source_status, text)
            notes.write_text(text.replace(source_status, wrong_status, 1), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("PREVIEW_NOTES.md" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_stale_release_checklist_preview_metadata(self):
        root, tmp = make_tree()
        try:
            checklist = root / checker.FILES["checklist"]
            lines = checklist.read_text(encoding="utf-8").splitlines()
            summary_index = next(i for i, line in enumerate(lines) if line.startswith("- 本版元数据："))
            lines[summary_index] = (
                f"- 本版元数据：当前源码预览线 `{checker.SOURCE_PREVIEW[1:]} / "
                f"{checker.SOURCE_PREVIEW_CODE}`。"
            )
            for label, value in (
                ("PRE_VERSION_NAME", checker.SOURCE_PREVIEW[1:]),
                ("PRE_VERSION_CODE", checker.SOURCE_PREVIEW_CODE),
            ):
                row_index = next(i for i, line in enumerate(lines) if line.startswith(f"| `{label}` |"))
                lines[row_index] = f"| `{label}` | `{value}` | 当前源码预览线 |"
            stale = "`3.0.20-preview.2 / 2046`"
            lines[summary_index] = lines[summary_index].replace(
                f"`{checker.SOURCE_PREVIEW[1:]} / {checker.SOURCE_PREVIEW_CODE}`", stale
            )
            for label, value in (("PRE_VERSION_NAME", "3.0.20-preview.2"), ("PRE_VERSION_CODE", "2046")):
                row_index = next(i for i, line in enumerate(lines) if line.startswith(f"| `{label}` |"))
                lines[row_index] = f"| `{label}` | `{value}` | 当前源码预览线 |"
            checklist.write_text("\n".join(lines) + "\n", encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("release-checklist.zh-CN.md" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_published_status_claim_for_unpublished_candidate(self):
        root, tmp = make_tree()
        try:
            current = root / checker.FILES["current"]
            text = current.read_text(encoding="utf-8")
            start_marker = "<!-- wanbox:published-preview-status:begin -->\n"
            end_marker = "<!-- wanbox:published-preview-status:end -->"
            start = text.index(start_marker) + len(start_marker)
            end = text.index(end_marker, start)
            text = (
                text[:start]
                + "源码预览线与之相同（`3.0.20-preview.2 / 2046`），逐项内容见 `PREVIEW_NOTES.md` 当前区段。\n"
                + text[end:]
            )
            current.write_text(text, encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("docs/current-version.zh-CN.md" in e and "状态" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_release_kernel_written_as_mainline_kernel(self):
        """已发布版本段落必须写已发布内核，不能把主线新内核记到已发版本头上。"""
        root, tmp = make_tree()
        try:
            current = root / checker.FILES["current"]
            text = current.read_text(encoding="utf-8")
            released = f"SINGBOX_VERSION={checker.PUBLISHED_SINGBOX_VERSION}"
            self.assertIn(released, text)
            current.write_text(text.replace(released, "SINGBOX_VERSION=v1.15.0-alpha.99"), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(
                any("docs/current-version.zh-CN.md" in e and "SINGBOX_VERSION" in e for e in errors), errors
            )
        finally:
            tmp.cleanup()

    def test_checker_flags_readme_without_published_kernel(self):
        root, tmp = make_tree()
        try:
            readme = root / checker.FILES["readme"]
            text = readme.read_text(encoding="utf-8")
            self.assertIn(checker.PUBLISHED_SINGBOX_VERSION, text)
            readme.write_text(text.replace(checker.PUBLISHED_SINGBOX_VERSION, "v1.15.0-alpha.99"), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("README.md" in e and "内核" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_checklist_missing_mainline_kernel(self):
        """主线内核已领先已发布版本时，发布清单基线必须点名主线内核。"""
        props = checker.parse_properties((ROOT / checker.FILES["properties"]).read_text(encoding="utf-8"))
        mainline = props.get("SINGBOX_VERSION")
        if not mainline or mainline == checker.PUBLISHED_SINGBOX_VERSION:
            self.skipTest("主线内核与已发布内核相同，无需主线内核口径")
        root, tmp = make_tree()
        try:
            checklist = root / checker.FILES["checklist"]
            text = checklist.read_text(encoding="utf-8")
            head = "\n".join(text.splitlines()[:26])
            self.assertIn(mainline, head)
            checklist.write_text(text.replace(mainline, "v1.15.0-alpha.99"), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(
                any("release-checklist.zh-CN.md" in e and mainline in e for e in errors), errors
            )
        finally:
            tmp.cleanup()

    def test_checker_is_offline(self):
        source = CHECKER_PATH.read_text()
        for forbidden in ("urllib", "requests.", "http.client", "socket.", "urlopen"):
            self.assertNotIn(forbidden, source)

    def test_checker_flags_cleaned_release_link_even_with_404_note(self):
        root, tmp = make_tree()
        try:
            changelog = root / checker.FILES["changelog"]
            text = changelog.read_text(encoding="utf-8")
            text += (
                "\n历史归档：GitHub Release "
                "[v3.0.21-preview.6](https://github.com/Wuwan94/wanBoxForAndroid/"
                f"releases/tag/v3.0.21-preview.6)（{checker.CLEANED_NOTE}）\n"
            )
            changelog.write_text(text, encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(
                any("CHANGELOG.md" in error and "v3.0.21-preview.6" in error for error in errors),
                errors,
            )
        finally:
            tmp.cleanup()

    # 复审 #3：preview.1–preview.9 的 Release 与 tag 均已删除（API 404），不得再被当作仍存续。
    def test_deleted_previews_are_tombstoned_not_retained(self):
        for number in range(1, 10):
            tag = f"v3.0.22-preview.{number}"
            self.assertNotIn(tag, checker.RETAINED_RELEASE_TAGS)
            self.assertIn(tag, checker.CLEANED_RELEASE_TAGS)
        # 上一预览在清理门控执行前仍可链接；列入墓碑后必须退出存续集合。
        if checker.ARCHIVED_PREVIEW in checker.CLEANED_RELEASE_TAGS:
            self.assertNotIn(checker.ARCHIVED_PREVIEW, checker.RETAINED_RELEASE_TAGS)
            self.assertNotIn(checker.ARCHIVED_PREVIEW, checker.live_release_tags())
        else:
            self.assertIn(checker.ARCHIVED_PREVIEW, checker.live_release_tags())

    def test_checker_flags_link_to_deleted_preview8(self):
        root, tmp = make_tree()
        try:
            readme = root / checker.FILES["readme"]
            readme.write_text(readme.read_text(encoding="utf-8") + (
                "\n上一预览 [v3.0.22-preview.8](https://github.com/Wuwan94/wanBoxForAndroid/"
                "releases/tag/v3.0.22-preview.8)\n"), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("README.md" in e and "v3.0.22-preview.8" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    def test_checker_flags_floor_referencing_deleted_release(self):
        root, tmp = make_tree()
        try:
            floor = root / checker.FILES["floor"]
            data = json.loads(floor.read_text(encoding="utf-8"))
            data["published"]["preview"].update(tag="v3.0.22-preview.8", version_name="3.0.22-preview.8",
                                                commit="d37ff842b2fbae0f71f62d5ed434ff22d1b665d8")
            floor.write_text(json.dumps(data), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("published_version_floor.json" in e for e in errors), errors)
        finally:
            tmp.cleanup()

    # 复审 #3：内核版本一致性——nb4a.properties、PREVIEW_NOTES.md、发行说明与
    # PUBLISHED_SINGBOX_VERSION 必须一致，防止「检查器通过但版本写错」。
    def test_checker_flags_release_notes_kernel_drift(self):
        for key in ("notes", "next"):
            with self.subTest(key=key):
                root, tmp = make_tree()
                try:
                    path = root / checker.FILES[key]
                    text = path.read_text(encoding="utf-8")
                    marker = text.find(checker.HISTORY_MARKER)
                    head, tail = text[:marker], text[marker:]
                    # 7b 断言的是 nb4a.properties 的构建内核（主线内核可能领先已发布内核）。
                    built = checker.parse_properties(
                        (root / checker.FILES["properties"]).read_text(encoding="utf-8"))["SINGBOX_VERSION"]
                    head = head.replace(built, "v1.15.0-beta.5")
                    path.write_text(head + tail, encoding="utf-8")
                    errors = checker.failures(root)
                    self.assertTrue(any(checker.FILES[key] in e and "内核" in e for e in errors), errors)
                finally:
                    tmp.cleanup()

    def test_checker_flags_properties_kernel_differing_from_published_source_preview(self):
        root, tmp = make_tree()
        try:
            props = root / checker.FILES["properties"]
            props.write_text(re.sub(r"(?m)^SINGBOX_VERSION=.*$", "SINGBOX_VERSION=v1.15.0-beta.5",
                                    props.read_text(encoding="utf-8")), encoding="utf-8")
            errors = checker.failures(root)
            self.assertTrue(any("nb4a.properties" in e and "内核" in e for e in errors), errors)
        finally:
            tmp.cleanup()


if __name__ == "__main__":
    unittest.main()
