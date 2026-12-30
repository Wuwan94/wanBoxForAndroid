# @author 雾晚
"""预览发布证据 → 文档回填补丁的离线回归测试（fixture 驱动，不访问网络）。

公共接口（测试缝）：
- ``verify_publication(record)``：判断一份发布证据是否可作为回填依据；
- ``plan_sync(root, record)``：在仓库树上生成可审查的文档变更，不写盘；
- 命令行 ``sync``：输出补丁/报告，``--apply`` 时才写入工作树；同一证据二次运行无差异。
"""
from __future__ import annotations

import copy
import hashlib
import importlib.util
import json
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOL = ROOT / "tools" / "diagnostics" / "sync_published_preview_docs.py"
FIXTURE = ROOT / "tools" / "fixtures" / "preview-publication" / "verified-record.json"

spec = importlib.util.spec_from_file_location("sync_published_preview_docs", TOOL)
assert spec and spec.loader
sync = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = sync
spec.loader.exec_module(sync)


def base_record() -> dict:
    return json.loads(FIXTURE.read_text(encoding="utf-8"))


def asset(record: dict, name: str) -> dict:
    return next(a for a in record["release"]["assets"] if a["name"] == name)


def retag(record: dict, tag: str, listing: list[str]) -> dict:
    """把基准证据改写成另一 tag 的完整一致证据（模拟并发的另一候选）。"""
    record = copy.deepcopy(record)
    old_apk = sync.apk_name(record["tag"])
    new_apk = sync.apk_name(tag)
    record["tag"] = tag
    record["release"]["tag_name"] = tag
    record["release"]["html_url"] = record["release"]["html_url"].rsplit("/", 1)[0] + "/" + tag
    for item in record["release"]["assets"]:
        if item["name"] == old_apk:
            item["name"] = new_apk
    for key in ("readback", "candidate"):
        record[key][new_apk] = record[key].pop(old_apk)
    record["sha256sums"] = record["sha256sums"].replace(old_apk, new_apk)
    sums_bytes = record["sha256sums"].encode("utf-8")
    digest = hashlib.sha256(sums_bytes).hexdigest()
    record["readback"]["SHA256SUMS"] = {"size": len(sums_bytes), "sha256": digest}
    sums_asset = asset(record, "SHA256SUMS")
    sums_asset.update(size=len(sums_bytes), digest="sha256:" + digest)
    record["module_prop"]["version"] = tag[1:]
    record["published_previews"] = listing
    return record


APK = "wanBoxForAndroid-9.9.1-preview.2-arm64-v8a-release.apk"
MODULE = "wanbox-root-module-arm64-v8a.zip"


class VerifyPublicationTest(unittest.TestCase):
    def test_verified_fixture_is_accepted(self):
        verdict = sync.verify_publication(base_record())
        self.assertEqual("verified", verdict.state, verdict.reasons)
        self.assertEqual((), verdict.reasons)

    def _with_version_json(self, in_sums=True) -> dict:
        record = copy.deepcopy(base_record())
        body = b'{"tag": "v9.9.1-preview.2", "apk_version_code": 9902}'
        digest = hashlib.sha256(body).hexdigest()
        record["release"]["assets"].append(
            {"name": "version.json", "size": len(body), "state": "uploaded", "digest": "sha256:" + digest})
        record["readback"]["version.json"] = {"size": len(body), "sha256": digest}
        if record.get("candidate") is not None:
            record["candidate"]["version.json"] = {"size": len(body), "sha256": digest}
        if in_sums:
            record["sha256sums"] += f"{digest}  version.json\n"
        sums_bytes = record["sha256sums"].encode("utf-8")
        sums_digest = hashlib.sha256(sums_bytes).hexdigest()
        record["readback"]["SHA256SUMS"] = {"size": len(sums_bytes), "sha256": sums_digest}
        asset(record, "SHA256SUMS").update(size=len(sums_bytes), digest="sha256:" + sums_digest)
        return record

    def test_release_with_listed_version_json_is_verified(self):
        verdict = sync.verify_publication(self._with_version_json())
        self.assertEqual("verified", verdict.state, verdict.reasons)

    def test_version_json_missing_from_sums_is_rejected(self):
        verdict = sync.verify_publication(self._with_version_json(in_sums=False))
        self.assertEqual("asset_mismatch", verdict.state)

    def test_unpublished_or_draft_release_is_not_a_basis(self):
        missing = base_record()
        missing["release"] = None
        draft = base_record()
        draft["release"]["draft"] = True
        no_date = base_record()
        no_date["release"]["published_at"] = None
        stable = base_record()
        stable["release"]["prerelease"] = False
        for record in (missing, draft, no_date, stable):
            self.assertEqual("not_published", sync.verify_publication(record).state)

    def test_wrong_tag_commit_is_rejected(self):
        record = base_record()
        record["tag_commit"] = "b" * 40
        verdict = sync.verify_publication(record)
        self.assertEqual("tag_mismatch", verdict.state)
        self.assertTrue(any("b" * 40 in r for r in verdict.reasons), verdict.reasons)

    def test_missing_unreadable_or_mismatched_assets_are_rejected(self):
        missing = base_record()
        missing["release"]["assets"] = [a for a in missing["release"]["assets"] if a["name"] != MODULE]
        unreadable = base_record()
        del unreadable["readback"][APK]
        size = base_record()
        asset(size, APK)["size"] += 1
        digest = base_record()
        asset(digest, MODULE)["digest"] = "sha256:" + "0" * 64
        sums = base_record()
        sums["sha256sums"] = sums["sha256sums"].replace(sums["readback"][APK]["sha256"], "1" * 64)
        candidate = base_record()
        candidate["candidate"][APK]["sha256"] = "2" * 64
        candidate_size = base_record()
        candidate_size["candidate"][MODULE]["size"] -= 1
        not_uploaded = base_record()
        asset(not_uploaded, MODULE)["state"] = "starter"
        module_prop = base_record()
        module_prop["module_prop"]["version"] = "9.9.1-preview.1"
        for label, record in {
            "missing": missing, "unreadable": unreadable, "size": size, "digest": digest,
            "sums": sums, "candidate": candidate, "candidate_size": candidate_size,
            "not_uploaded": not_uploaded, "module_prop": module_prop,
        }.items():
            with self.subTest(label):
                self.assertEqual("asset_mismatch", sync.verify_publication(record).state)

    def test_transient_api_failure_is_unknown_not_failure_or_success(self):
        record = base_record()
        record["api_error"] = "HTTP 502 from releases/tags"
        self.assertEqual("unknown", sync.verify_publication(record).state)
        no_tag = base_record()
        no_tag["tag_commit"] = None
        self.assertEqual("unknown", sync.verify_publication(no_tag).state)

    def test_newer_published_preview_supersedes_record(self):
        record = base_record()
        record["published_previews"].append("v9.9.1-preview.3")
        verdict = sync.verify_publication(record)
        self.assertEqual("superseded", verdict.state)
        self.assertTrue(any("v9.9.1-preview.3" in r for r in verdict.reasons))

    def test_missing_candidate_manifest_is_a_warning_not_silence(self):
        record = base_record()
        record["candidate"] = None
        verdict = sync.verify_publication(record)
        self.assertEqual("verified", verdict.state)
        self.assertTrue(verdict.warnings)


CHECKER_REL = "tools/diagnostics/check_current_version_docs.py"
CHANGELOG_REL_FOR_TEST = "CHANGELOG.md"
TREE_FILES = (
    "README.md", "docs/README.md", "docs/current-version.zh-CN.md", "docs/release-checklist.zh-CN.md", "PREVIEW_NOTES.md",
    "docs/release-notes-next.zh-CN.md", "CHANGELOG.md", "nb4a.properties", CHECKER_REL,
    "tools/published_version_floor.json",
)


def load_checker(root: Path):
    spec = importlib.util.spec_from_file_location(f"checker_{id(root)}_{len(str(root))}", root / CHECKER_REL)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


# PR #255 升版 PR 的真实候选写法（preview.3 回填时工具在这两处留下了矛盾句）。
CANDIDATE_STATUS_LINE = (
    "**状态：未发布的稳定性预览版候选。** 本说明是 `{tag}` 的候选稿，发布资产、签名与校验和以精确提交上的"
    "候选构建和发布回读为准；发布前不会创建 tag 或 Release。"
)
CANDIDATE_CHANGELOG_LINE = (
    "- 候选未发布：`{tag}` 的 tag 与 GitHub Release 均尚未创建。`PRE_VERSION_NAME={tag}` / "
    "`PRE_VERSION_CODE={code}`，内核不变。本候选需在合入后的精确 `main` SHA 上先运行 `Preview Build`"
    "（`publish_release=false`），核对候选资产后再发布。"
)
CANDIDATE_WORDS = ("候选稿", "发布前不会创建", "尚未创建", "本候选", "候选未发布")


def make_candidate_tree(tag: str = "v9.9.1-preview.2", code: int = 9902) -> tuple[Path, tempfile.TemporaryDirectory]:
    """复制真实文档，再模拟一次「升版 PR」：源码预览线前移到未发布候选 tag。"""
    tmp = tempfile.TemporaryDirectory(prefix="wanbox-sync-")
    root = Path(tmp.name)
    for rel in TREE_FILES:
        (root / rel).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / rel, root / rel)
    checker_path = root / CHECKER_REL
    text = checker_path.read_text(encoding="utf-8")
    published = re.search(r'^PUBLISHED_PREVIEW = "([^"]+)"$', text, re.M)[1]
    text = re.sub(r'^SOURCE_PREVIEW = "[^"]+"$', f'SOURCE_PREVIEW = "{tag}"', text, flags=re.M)
    text = re.sub(r'^SOURCE_PREVIEW_CODE = "[^"]+"$', f'SOURCE_PREVIEW_CODE = "{code}"', text, flags=re.M)
    checker_path.write_text(text, encoding="utf-8")
    props = root / "nb4a.properties"
    # 合成候选沿用已发布内核：基础 fixture 证据不带构建内核（module_build），回填保持
    # PUBLISHED_SINGBOX_VERSION 不变；主线内核领先已发布内核时（如主线 beta.7、已发布 beta.6），
    # 候选换内核后发布的回填由 PublishedKernelBackfillTest 覆盖（证据带内核，常量随之前移）。
    published_kernel = re.search(r'^PUBLISHED_SINGBOX_VERSION = "([^"]+)"$', text, re.M)[1]
    props_text = re.sub(r"(?m)^PRE_VERSION_NAME=.*$", f"PRE_VERSION_NAME={tag[1:]}", props.read_text(encoding="utf-8"))
    props_text = re.sub(r"(?m)^PRE_VERSION_CODE=.*$", f"PRE_VERSION_CODE={code}", props_text)
    props_text = re.sub(r"(?m)^SINGBOX_VERSION=.*$", f"SINGBOX_VERSION={published_kernel}", props_text)
    props.write_text(props_text, encoding="utf-8")
    # 发行说明当前区段必须写明构建内核（check_current_version_docs 7b）。
    kernel = re.search(r"(?m)^SINGBOX_VERSION=(.*)$", props.read_text(encoding="utf-8"))[1].strip()
    for rel in ("PREVIEW_NOTES.md", "docs/release-notes-next.zh-CN.md"):
        path = root / rel
        old = path.read_text(encoding="utf-8")
        # 与真实升版 PR 的候选模板同形：状态段一整句（含「候选稿」「发布前不会创建 tag 或 Release」），
        # 内核写在独立 bullet 里。
        path.write_text(
            f"# {tag} 发行说明（候选）\n\n"
            f"{CANDIDATE_STATUS_LINE.format(tag=tag)}\n\n"
            f"- 构建内核：官方 sing-box `{kernel}`（合成候选，仅供测试）。\n"
            f"- 内容：合成候选内容条目。\n\n"
            f"---\n\n## 历史归档\n\n### {published} 已发布说明\n\n" + old,
            encoding="utf-8",
        )
    changelog = root / "CHANGELOG.md"
    text = changelog.read_text(encoding="utf-8")
    anchor = "## wanBox 3.0.x 发布记录\n\n"
    changelog.write_text(text.replace(
        anchor, anchor + f"### {tag}（预览候选，未发布）\n\n{CANDIDATE_CHANGELOG_LINE.format(tag=tag, code=code)}\n"
        f"- 内容：合成候选内容条目。\n- 验证边界：合成边界条目。\n\n", 1), encoding="utf-8")
    current = root / "docs/current-version.zh-CN.md"
    current.write_text(re.sub(
        r"(?m)^\| 源码预览线 \|.*$",
        f"| 源码预览线 | `{tag[1:]}`（**未发布候选**，尚无 tag/Release） | `PRE_VERSION_NAME={tag[1:]}`、`PRE_VERSION_CODE={code}` |",
        current.read_text(encoding="utf-8")), encoding="utf-8")
    checklist = root / "docs/release-checklist.zh-CN.md"
    lines = checklist.read_text(encoding="utf-8").splitlines()
    summary_index = next(i for i, line in enumerate(lines) if line.startswith("- 本版元数据："))
    lines[summary_index] = f"- 本版元数据：当前源码预览线 `{tag[1:]} / {code}`。"
    for label, value in (("PRE_VERSION_NAME", tag[1:]), ("PRE_VERSION_CODE", str(code))):
        row_index = next(i for i, line in enumerate(lines) if line.startswith(f"| `{label}` |"))
        lines[row_index] = f"| `{label}` | `{value}` | 当前源码预览线 |"
    checklist.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return root, tmp


def snapshot(root: Path) -> dict[str, str]:
    return {rel: (root / rel).read_text(encoding="utf-8") for rel in TREE_FILES}


def apply(root: Path, record: dict):
    result = sync.plan_sync(root, record)
    for rel, (_, new) in result.changes.items():
        (root / rel).write_text(new, encoding="utf-8")
    return result


class PlanSyncTest(unittest.TestCase):
    def setUp(self):
        self.root, self._tmp = make_candidate_tree()
        self.addCleanup(self._tmp.cleanup)
        self.before = snapshot(self.root)
        self.old = load_checker(self.root).PUBLISHED_PREVIEW
        self.record = base_record()

    def test_verified_record_backfills_badge_snapshot_table_and_checker(self):
        result = apply(self.root, self.record)
        self.assertEqual("verified", result.verdict.state)
        tag = self.record["tag"]
        readme = (self.root / "README.md").read_text(encoding="utf-8")
        self.assertIn("img.shields.io/badge/Preview-v9.9.1--preview.2-", readme)
        self.assertIn(f"已发布预览版为 [{tag}](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/{tag})", readme)
        self.assertIn(f"preview {tag}.", readme)
        self.assertIn(f"<summary><strong>展开查看 · {tag} 下载直链与校验</strong></summary>", readme)
        self.assertNotIn(f"releases/tag/{self.old}", readme)
        self.assertNotIn(f"releases/download/{self.old}/", readme)
        checker = load_checker(self.root)
        self.assertEqual(tag, checker.PUBLISHED_PREVIEW)
        self.assertEqual("a" * 40, checker.PUBLISHED_PREVIEW_COMMIT)
        self.assertEqual(self.old, checker.ARCHIVED_PREVIEW)
        current = (self.root / "docs/current-version.zh-CN.md").read_text(encoding="utf-8")
        head = current.split("\n## ", 1)[0]
        self.assertIn(f"| 已发布预览版 | [{tag}]", head)
        self.assertNotIn("未发布候选", head)
        self.assertNotIn(f"releases/tag/{self.old}", head)
        self.assertIn(f"## {tag} 已发布预览四件套", current)
        self.assertIn(f"### {self.old} 已发布预览四件套", current)
        self.assertEqual([], checker.failures(self.root))

    def test_history_archive_is_not_rewritten(self):
        apply(self.root, self.record)
        for rel, old in self.before.items():
            marker = old.find("历史归档")
            if marker < 0 or rel == CHECKER_REL:
                continue
            new = (self.root / rel).read_text(encoding="utf-8")
            history = old[marker:]
            with self.subTest(rel):
                self.assertTrue(new.endswith(history), f"{rel} 的历史归档被改写")
        old_current = self.before["docs/current-version.zh-CN.md"]
        old_block = old_current.split("<!-- wanbox:published-preview-assets:begin -->\n", 1)[1].split(
            "<!-- wanbox:published-preview-assets:end -->", 1)[0]
        new_current = (self.root / "docs/current-version.zh-CN.md").read_text(encoding="utf-8")
        for line in old_block.splitlines()[1:]:
            self.assertIn(line, new_current)

    def test_notes_and_changelog_drop_only_the_candidate_marks(self):
        apply(self.root, self.record)
        tag = self.record["tag"]
        url = f"https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/{tag}"
        for rel in ("PREVIEW_NOTES.md", "docs/release-notes-next.zh-CN.md"):
            text = (self.root / rel).read_text(encoding="utf-8")
            expected = (
                f"# {tag} 发行说明\n\n**状态：已发布的稳定性预览版。** 本说明已随发布证据更新，发布资产、签名与校验和以"
                f"精确提交上的候选构建和 [GitHub Release {tag}]({url}) 回读为准。\n\n- 构建内核："
            )
            self.assertTrue(text.startswith(expected), text[:300])
            self.assertIn("- 内容：合成候选内容条目。", text)
        changelog = (self.root / "CHANGELOG.md").read_text(encoding="utf-8")
        self.assertIn(f"### {tag}（已发布预览）", changelog)
        self.assertNotIn(f"### {tag}（预览候选，未发布）", changelog)
        self.assertIn(f"run `{self.record['run_id']}`", changelog)
        entry = changelog.split(f"### {tag}（已发布预览）", 1)[1].split("\n### ", 1)[0]
        # 候选句里的事实（版本名/码、内核）留下，未发布语义的句子删掉；后续真实条目原样保留。
        self.assertIn(f"- 内容：`PRE_VERSION_NAME={tag}` / `PRE_VERSION_CODE=9902`，内核不变。", entry)
        self.assertIn("- 内容：合成候选内容条目。\n- 验证边界：合成边界条目。", entry)
        for word in CANDIDATE_WORDS:
            self.assertNotIn(word, entry)

    def test_published_patch_has_no_candidate_wording_in_added_lines(self):
        result = sync.plan_sync(self.root, self.record)
        added = [line for line in sync.unified_patch(result.changes).splitlines()
                 if line.startswith("+") and not line.startswith("+++")]
        for word in CANDIDATE_WORDS:
            with self.subTest(word=word):
                self.assertEqual([], [line for line in added if word in line])

    def test_changelog_candidate_line_without_facts_is_removed(self):
        text = ("## wanBox 3.0.x 发布记录\n\n### v9.9.1-preview.2（预览候选，未发布）\n\n"
                "- 候选未发布：`v9.9.1-preview.2` 的 tag 与 GitHub Release 均尚未创建。本候选需先跑候选构建。\n"
                "- 内容：收录合成 PR。\n\n### v9.9.1-preview.1（已发布预览）\n\n- 候选未发布：历史条目不动。\n")
        out = sync.render_changelog(text, sync.evidence_from(self.record))
        entry = out.split("### v9.9.1-preview.2（已发布预览）", 1)[1].split("\n### ", 1)[0]
        self.assertNotIn("候选未发布", entry)
        self.assertNotIn("尚未创建", entry)
        self.assertNotIn("- 内容：\n", entry)
        self.assertIn("- 内容：收录合成 PR。", entry)
        self.assertIn("### v9.9.1-preview.1（已发布预览）\n\n- 候选未发布：历史条目不动。", out)

    def test_old_short_candidate_line_keeps_its_content(self):
        text = ("## wanBox 3.0.x 发布记录\n\n### v9.9.1-preview.2（预览候选，未发布）\n\n"
                "- 候选未发布：合成预览线第二版，收录 PR #1。\n")
        out = sync.render_changelog(text, sync.evidence_from(self.record))
        self.assertIn("- 内容：合成预览线第二版，收录 PR #1。", out)

    def test_readme_matches_compact_template_and_drops_old_tag(self):
        apply(self.root, self.record)
        tag, url = self.record["tag"], f"https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/{self.record['tag']}"
        readme = (self.root / "README.md").read_text(encoding="utf-8")
        # 旧预览 tag 不得残留在 README 任何位置（独立单包说明、内核行等手写处也算）。
        self.assertNotIn(self.old, readme)
        rows = {line.split("|")[1].strip(): line.split("|")[3].strip()
                for line in readme.splitlines() if line.startswith("| ") and line.count("|") == 4}
        self.assertEqual(f"[{tag}]({url})", rows["版本"])
        self.assertRegex(rows["版本码"], r"^APK `\d+` · 模块 `\d+`$")
        self.assertRegex(rows["体积"], r"^合一包 \d+\.\d\d MiB（APK \d+\.\d\d / 模块 \d+\.\d\d）$")
        details = readme.split("<!-- wanbox:published-preview-details:begin -->", 1)[1].split(
            "<!-- wanbox:published-preview-details:end -->", 1)[0]
        self.assertIn(f"<summary><strong>展开查看 · {tag} 下载直链与校验</strong></summary>", details)
        self.assertIn("| 合一包（推荐） | `wanbox-root-module-with-manager-arm64-v8a.zip` |", details)
        self.assertIn(f"- Release 页：[{tag}]({url})", details)
        self.assertIn("- 直链（校验清单）：[SHA256SUMS](", details)

    def test_second_run_with_same_record_has_no_diff(self):
        apply(self.root, self.record)
        once = snapshot(self.root)
        again = sync.plan_sync(self.root, self.record)
        self.assertEqual("verified", again.verdict.state)
        self.assertEqual({}, again.changes)
        self.assertEqual(once, snapshot(self.root))

    def test_unverified_records_change_nothing(self):
        cases = {}
        draft = base_record(); draft["release"]["draft"] = True; cases["draft"] = draft
        bad_sha = base_record(); bad_sha["tag_commit"] = "c" * 40; cases["tag"] = bad_sha
        api = base_record(); api["api_error"] = "HTTP 503"; cases["api"] = api
        asset_missing = base_record(); asset_missing["readback"].pop(MODULE); cases["asset"] = asset_missing
        newer = base_record(); newer["published_previews"].append("v9.9.2-preview.1"); cases["superseded"] = newer
        for label, record in cases.items():
            with self.subTest(label):
                result = sync.plan_sync(self.root, record)
                self.assertNotEqual("verified", result.verdict.state)
                self.assertEqual({}, result.changes)
                self.assertTrue(result.verdict.reasons)
        self.assertEqual(self.before, snapshot(self.root))

    def test_concurrent_candidates_never_move_docs_backwards(self):
        newer = base_record()
        # 较旧候选在较新者发布前取证：它自身是一份完整、已验证的证据。
        older = retag(base_record(), "v9.9.1-preview.1", ["v9.9.1-preview.1"])
        self.assertEqual("verified", sync.verify_publication(older).state)
        apply(self.root, newer)
        settled = snapshot(self.root)
        result = sync.plan_sync(self.root, older)
        self.assertEqual("stale", result.state)
        self.assertEqual({}, result.changes)
        self.assertEqual(settled, snapshot(self.root))

    def test_concurrent_candidates_in_either_order_settle_on_newest(self):
        older = retag(base_record(), "v9.9.1-preview.1", ["v9.9.1-preview.1"])
        changelog = self.root / "CHANGELOG.md"
        changelog.write_text(changelog.read_text(encoding="utf-8").replace(
            "### v9.9.1-preview.2（预览候选，未发布）",
            "### v9.9.1-preview.2（预览候选，未发布）\n\n- 候选未发布：合成。\n\n### v9.9.1-preview.1（预览候选，未发布）", 1),
            encoding="utf-8")
        self.assertEqual({CHANGELOG_REL_FOR_TEST, "README.md", "docs/README.md", "docs/current-version.zh-CN.md", CHECKER_REL},
                         set(apply(self.root, older).changes))
        apply(self.root, base_record())
        settled = snapshot(self.root)
        self.assertEqual("v9.9.1-preview.2", load_checker(self.root).PUBLISHED_PREVIEW)
        self.assertEqual("v9.9.1-preview.1", load_checker(self.root).ARCHIVED_PREVIEW)
        self.assertEqual({}, sync.plan_sync(self.root, base_record()).changes)
        self.assertEqual({}, sync.plan_sync(self.root, older).changes)
        self.assertEqual(settled, snapshot(self.root))

    def test_status_paragraph_reports_old_preview_presence_from_evidence(self):
        gone = base_record()
        result = sync.plan_sync(self.root, gone)
        status = result.changes["docs/current-version.zh-CN.md"][1]
        self.assertIn(f"取证时 GitHub 已发布预览中已无 `{self.old}`", status)
        still = base_record()
        still["published_previews"].append(self.old)
        status = sync.plan_sync(self.root, still).changes["docs/current-version.zh-CN.md"][1]
        self.assertIn(f"取证时 `{self.old}` 的 Release 仍在", status)

    def test_docs_backfilled_gate(self):
        self.assertFalse(sync.docs_backfilled(self.root, self.record["tag"], "a" * 40)[0])
        apply(self.root, self.record)
        self.assertTrue(sync.docs_backfilled(self.root, self.record["tag"], "a" * 40)[0])
        self.assertFalse(sync.docs_backfilled(self.root, self.record["tag"], "b" * 40)[0])
        self.assertFalse(sync.docs_backfilled(self.root, "v9.9.1-preview.3", "a" * 40)[0])


class CliTest(unittest.TestCase):
    def test_patch_report_apply_and_idempotent_rerun(self):
        root, tmp = make_candidate_tree()
        self.addCleanup(tmp.cleanup)
        out = Path(tmp.name) / "out"
        out.mkdir()
        record_path = out / "record.json"
        record_path.write_text(json.dumps(base_record(), ensure_ascii=False), encoding="utf-8")
        before = snapshot(root)
        cmd = [sys.executable, str(TOOL), "sync", "--root", str(root), "--record", str(record_path),
               "--patch", str(out / "p.diff"), "--report", str(out / "r.md")]
        first = subprocess.run(cmd, capture_output=True, text=True)
        self.assertEqual(0, first.returncode, first.stderr)
        self.assertEqual(before, snapshot(root), "未加 --apply 时不得改工作树")
        patch = (out / "p.diff").read_text(encoding="utf-8")
        self.assertIn("+++ b/README.md", patch)
        self.assertIn("verified", (out / "r.md").read_text(encoding="utf-8"))
        applied = subprocess.run(cmd + ["--apply"], capture_output=True, text=True)
        self.assertEqual(0, applied.returncode, applied.stderr)
        rerun = subprocess.run(cmd, capture_output=True, text=True)
        self.assertEqual(0, rerun.returncode, rerun.stderr)
        self.assertEqual("", (out / "p.diff").read_text(encoding="utf-8"))

    def test_unverified_record_exits_nonzero_without_patch(self):
        root, tmp = make_candidate_tree()
        self.addCleanup(tmp.cleanup)
        record = base_record()
        record["release"]["draft"] = True
        path = Path(tmp.name) / "record.json"
        path.write_text(json.dumps(record), encoding="utf-8")
        patch = Path(tmp.name) / "p.diff"
        result = subprocess.run([sys.executable, str(TOOL), "sync", "--root", str(root), "--record", str(path),
                                 "--patch", str(patch), "--report", str(Path(tmp.name) / "r.md"), "--apply"],
                                capture_output=True, text=True)
        self.assertNotEqual(0, result.returncode)
        self.assertEqual("", patch.read_text(encoding="utf-8"))


class CheckerOnSyncedTreeTest(unittest.TestCase):
    """回填后的当前区：旧预览链接与候选字样必须被一致性检查拦下。"""

    def setUp(self):
        self.root, tmp = make_candidate_tree()
        self.addCleanup(tmp.cleanup)
        self.old = load_checker(self.root).PUBLISHED_PREVIEW
        apply(self.root, base_record())
        self.checker = load_checker(self.root)
        self.assertEqual([], self.checker.failures(self.root))

    def edit(self, rel: str, old: str, new: str):
        path = self.root / rel
        text = path.read_text(encoding="utf-8")
        self.assertIn(old, text)
        path.write_text(text.replace(old, new, 1), encoding="utf-8")

    def test_superseded_preview_link_left_in_readme_is_flagged(self):
        self.edit("README.md", "<!-- wanbox:published-preview-details:end -->",
                  f"[旧预览](https://github.com/Wuwan94/wanBoxForAndroid/releases/tag/{self.old})\n"
                  "<!-- wanbox:published-preview-details:end -->")
        errors = self.checker.failures(self.root)
        self.assertTrue(any("README.md" in e and self.old in e for e in errors), errors)

    def test_superseded_preview_link_in_current_zone_is_flagged(self):
        self.edit("docs/current-version.zh-CN.md", "<!-- wanbox:published-preview-status:end -->",
                  f"见 [旧预览](https://github.com/Wuwan94/wanBoxForAndroid/releases/download/{self.old}/SHA256SUMS)。\n"
                  "<!-- wanbox:published-preview-status:end -->")
        errors = self.checker.failures(self.root)
        self.assertTrue(any("current-version" in e and self.old in e for e in errors), errors)

    def test_candidate_wording_anywhere_in_current_zone_is_flagged(self):
        # 当前区不止前 14 行：状态段落落在表格之后，同样不得残留「未发布候选」。
        self.edit("docs/current-version.zh-CN.md", "<!-- wanbox:published-preview-status:end -->",
                  "本版仍是未发布候选。\n<!-- wanbox:published-preview-status:end -->")
        errors = self.checker.failures(self.root)
        self.assertTrue(any("未发布候选" in e for e in errors), errors)


NEXT_KERNEL = "v9.9.9-beta.1"


def upgrade_candidate_kernel(root: Path, kernel: str = NEXT_KERNEL) -> str:
    """在合成候选树上模拟「候选换内核」：nb4a.properties 与各当前区都写明新内核（与真实升级 PR 同形）。"""
    props = root / "nb4a.properties"
    text = props.read_text(encoding="utf-8")
    old = re.search(r"(?m)^SINGBOX_VERSION=(.*)$", text)[1].strip()
    props.write_text(re.sub(r"(?m)^SINGBOX_VERSION=.*$", f"SINGBOX_VERSION={kernel}", text), encoding="utf-8")
    for rel in ("PREVIEW_NOTES.md", "docs/release-notes-next.zh-CN.md"):
        path = root / rel
        path.write_text(path.read_text(encoding="utf-8").replace(
            f"官方 sing-box `{old}`（合成候选", f"官方 sing-box `{kernel}`（合成候选", 1), encoding="utf-8")
    readme = root / "README.md"
    lines = readme.read_text(encoding="utf-8").splitlines(keepends=True)
    at = next(i for i, line in enumerate(lines) if line.startswith("Published releases:"))
    lines.insert(at + 1, f"\n主线 / 下一预览内核：官方 sing-box `{kernel}`。\n")
    readme.write_text("".join(lines), encoding="utf-8")
    current = root / "docs/current-version.zh-CN.md"
    current.write_text(current.read_text(encoding="utf-8").replace(
        "<!-- wanbox:published-preview-status:begin -->",
        f"主线 / 下一预览内核：`SINGBOX_VERSION={kernel}`（合成候选）。\n\n<!-- wanbox:published-preview-status:begin -->", 1),
        encoding="utf-8")
    checklist = root / "docs/release-checklist.zh-CN.md"
    checklist.write_text(re.sub(r"(?m)^(- 本版元数据：.*)$", rf"\1 候选内核 `{kernel}`。",
                                checklist.read_text(encoding="utf-8"), count=1), encoding="utf-8")
    return old


class PublishedKernelBackfillTest(unittest.TestCase):
    """发布证据记录构建内核：回填必须把 PUBLISHED_SINGBOX_VERSION 前移到该内核（检查器 7b）。

    真实场景：preview.4 候选把内核从 beta.6 升到 beta.7；发布后 SOURCE == PUBLISHED，检查器 7b 要求
    nb4a.properties 的构建内核等于 PUBLISHED_SINGBOX_VERSION。回填工具若不改该常量，回填补丁必然红。
    """

    def setUp(self):
        self.root, tmp = make_candidate_tree()
        self.addCleanup(tmp.cleanup)
        self.old_kernel = upgrade_candidate_kernel(self.root)
        kernel_errors = [e for e in load_checker(self.root).failures(self.root) if "内核" in e]
        self.assertEqual([], kernel_errors, "换内核的合成候选本身内核口径应一致")
        self.record = base_record()
        self.record["module_build"] = {"singBoxVersion": NEXT_KERNEL}

    def test_record_kernel_moves_published_kernel_constant(self):
        result = apply(self.root, self.record)
        self.assertEqual("verified", result.state, result.notes)
        checker = load_checker(self.root)
        self.assertEqual(NEXT_KERNEL, checker.PUBLISHED_SINGBOX_VERSION)
        self.assertEqual([], checker.failures(self.root))

    def test_second_run_is_idempotent(self):
        apply(self.root, self.record)
        self.assertEqual({}, sync.plan_sync(self.root, self.record).changes)

    def test_record_without_kernel_keeps_constant_and_says_so(self):
        del self.record["module_build"]
        result = apply(self.root, self.record)
        self.assertEqual("verified", result.state)
        self.assertEqual(self.old_kernel, load_checker(self.root).PUBLISHED_SINGBOX_VERSION)
        self.assertTrue(any("PUBLISHED_SINGBOX_VERSION" in note for note in result.notes), result.notes)

    def test_malformed_kernel_is_rejected_not_written(self):
        self.record["module_build"] = {"singBoxVersion": 'v1"; import os #'}
        result = sync.plan_sync(self.root, self.record)
        self.assertNotEqual("verified", result.state)
        self.assertEqual({}, result.changes)


class BuildRecordKernelTest(unittest.TestCase):
    def test_kernel_is_read_from_module_package_manifest(self):
        import zipfile

        with tempfile.TemporaryDirectory() as tmp:
            download = Path(tmp)
            manifest = {"schemaVersion": 1, "build": {"singBoxVersion": NEXT_KERNEL}}
            with zipfile.ZipFile(download / MODULE, "w") as archive:
                archive.writestr("module.prop", "version=9.9.1-preview.2\nversionCode=9902\n")
                archive.writestr("package-manifest.json", json.dumps(manifest))
            record = sync.build_record(
                tag="v9.9.1-preview.2", approved_sha="a" * 40, run_id=1, release_json=None, releases_pages=None,
                tag_commit=None, download_dir=download, candidate_dir=None, apk_version_code=None,
            )
        self.assertEqual({"singBoxVersion": NEXT_KERNEL}, record["module_build"])

    def test_module_without_manifest_records_no_kernel(self):
        import zipfile

        with tempfile.TemporaryDirectory() as tmp:
            download = Path(tmp)
            with zipfile.ZipFile(download / MODULE, "w") as archive:
                archive.writestr("module.prop", "version=9.9.1-preview.2\nversionCode=9902\n")
            record = sync.build_record(
                tag="v9.9.1-preview.2", approved_sha="a" * 40, run_id=1, release_json=None, releases_pages=None,
                tag_commit=None, download_dir=download, candidate_dir=None, apk_version_code=None,
            )
        self.assertEqual({}, record["module_build"])


if __name__ == "__main__":
    unittest.main()
