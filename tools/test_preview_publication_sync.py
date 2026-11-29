# @author 雾晚
"""预览发布证据 → 文档回填补丁的离线回归测试（fixture 驱动，不访问网络）。

公共接口（测试缝）：
- ``verify_publication(record)``：判断一份发布证据是否可作为回填依据；
- ``plan_sync(root, record)``：在仓库树上生成可审查的文档变更，不写盘；
- 命令行 ``sync``：输出补丁/报告，``--apply`` 时才写入工作树；同一证据二次运行无差异。
"""
from __future__ import annotations

import copy
import importlib.util
import json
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


APK = "wanBoxForAndroid-9.9.1-preview.2-arm64-v8a-release.apk"
MODULE = "wanbox-root-module-arm64-v8a.zip"


class VerifyPublicationTest(unittest.TestCase):
    def test_verified_fixture_is_accepted(self):
        verdict = sync.verify_publication(base_record())
        self.assertEqual("verified", verdict.state, verdict.reasons)
        self.assertEqual((), verdict.reasons)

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


if __name__ == "__main__":
    unittest.main()
