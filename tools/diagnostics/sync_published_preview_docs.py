#!/usr/bin/env python3
# @author 雾晚
"""由已验证的预览发布证据生成「当前版本」文档回填补丁与报告。

用法（仓库根目录）：
  uv run tools/diagnostics/sync_published_preview_docs.py record ...   # 由 gh 原始输出整理发布证据
  uv run tools/diagnostics/sync_published_preview_docs.py sync --record R.json --patch P.diff --report R.md [--apply]
  uv run tools/diagnostics/sync_published_preview_docs.py published   # 打印文档当前记载的已发布预览

本工具只读本地文件与证据 JSON：不访问网络、不提交、不推送 main。证据未通过核验（未发布 / 草稿、
资产缺失或大小 / 摘要不符、tag 不指向批准 SHA、API 状态未知、已被更新候选超越）时不生成任何改动。
只改「当前区」受管片段；历史归档段落与真实历史版本号不改。同一证据再次运行不产生差异。
"""
from __future__ import annotations

import argparse
import difflib
import hashlib
import json
import re
import sys
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REPO_URL = "https://github.com/Wuwan94/wanBoxForAndroid"
PREVIEW_TAG = re.compile(r"v(\d+)\.(\d+)\.(\d+)-preview\.(\d+)")
SHA40 = re.compile(r"[0-9a-f]{40}")
SHA256_HEX = re.compile(r"[0-9a-f]{64}")
MODULE = "wanbox-root-module-arm64-v8a.zip"
BUNDLE = "wanbox-root-module-with-manager-arm64-v8a.zip"
SUMS = "SHA256SUMS"
SIZE_LIMIT = 27_262_976  # 26 MiB，与 tools/size_budget.py 的 LIMIT 一致
CST = timezone(timedelta(hours=8))


def preview_version(tag: str | None) -> tuple[int, ...] | None:
    match = PREVIEW_TAG.fullmatch(tag or "")
    return tuple(map(int, match.groups())) if match else None


def apk_name(tag: str) -> str:
    return f"wanBoxForAndroid-{tag[1:]}-arm64-v8a-release.apk"


def payload_names(tag: str) -> list[str]:
    return [apk_name(tag), MODULE, BUNDLE]


@dataclass(frozen=True)
class Verdict:
    """state: verified | not_published | tag_mismatch | asset_mismatch | superseded | unknown"""

    state: str
    reasons: tuple[str, ...] = ()
    warnings: tuple[str, ...] = ()

    @property
    def verified(self) -> bool:
        return self.state == "verified"


def _parse_sums(text: str) -> dict[str, str] | None:
    sums: dict[str, str] = {}
    for line in (text or "").splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  ([A-Za-z0-9._+-]+)", line)
        if not match or match[2] in sums:
            return None
        sums[match[2]] = match[1]
    return sums


def verify_publication(record: dict) -> Verdict:
    """核验一份发布证据；只有 verified 才能作为文档回填或旧预览清理的依据。"""
    tag = record.get("tag")
    if preview_version(tag) is None:
        return Verdict("unknown", (f"证据缺少合法预览 tag：{tag!r}",))
    if record.get("api_error"):
        return Verdict("unknown", (f"GitHub API 状态未知：{record['api_error']}",))
    run_id = record.get("run_id")
    if not isinstance(run_id, int) or run_id <= 0:
        return Verdict("unknown", (f"证据缺少发布 run 号：{run_id!r}",))

    release = record.get("release")
    if release is None:
        return Verdict("not_published", (f"{tag} 没有 Release（未发布）",))
    if release.get("tag_name") != tag:
        return Verdict("not_published", (f"Release tag {release.get('tag_name')!r} 不是 {tag}",))
    if release.get("draft"):
        return Verdict("not_published", (f"{tag} 仍是草稿",))
    if release.get("prerelease") is not True:
        return Verdict("not_published", (f"{tag} 不是 prerelease",))
    if not release.get("published_at"):
        return Verdict("not_published", (f"{tag} 没有 published_at",))

    approved = record.get("approved_sha") or ""
    if not SHA40.fullmatch(approved):
        return Verdict("tag_mismatch", (f"批准 SHA 不是 40 位小写十六进制：{approved!r}",))
    tag_commit = record.get("tag_commit")
    if tag_commit is None:
        return Verdict("unknown", (f"{tag} 的 tag 未能解析到提交",))
    if tag_commit != approved:
        return Verdict("tag_mismatch", (f"{tag} 指向 {tag_commit}，不是批准提交 {approved}",))

    reasons: list[str] = []
    expected = set(payload_names(tag)) | {SUMS}
    assets = release.get("assets") or []
    names = [a.get("name") for a in assets]
    if len(names) != len(set(names)):
        reasons.append("Release 资产名重复")
    if set(names) != expected:
        missing = sorted(expected - set(names))
        extra = sorted(set(names) - expected)
        reasons.append(f"Release 资产不是四件套：缺 {missing}，多 {extra}")
    readback = record.get("readback") or {}
    by_name = {a.get("name"): a for a in assets}
    for name in sorted(expected & set(by_name)):
        item = by_name[name]
        digest = str(item.get("digest") or "")
        if item.get("state") != "uploaded" or not isinstance(item.get("size"), int) or item["size"] <= 0:
            reasons.append(f"{name} 未完成上传或大小无效")
            continue
        if not digest.startswith("sha256:") or not SHA256_HEX.fullmatch(digest[7:]):
            reasons.append(f"{name} 缺少 Release asset SHA-256 摘要")
            continue
        got = readback.get(name)
        if not got:
            reasons.append(f"{name} 无法下载回读")
            continue
        if got.get("size") != item["size"]:
            reasons.append(f"{name} 回读大小 {got.get('size')} ≠ Release {item['size']}")
        if got.get("sha256") != digest[7:]:
            reasons.append(f"{name} 回读 SHA-256 与 Release 摘要不符")
    sums = _parse_sums(record.get("sha256sums") or "")
    if sums is None or set(sums) != set(payload_names(tag)):
        reasons.append("公开 SHA256SUMS 无效或不是三件载荷")
    else:
        sums_digest = hashlib.sha256((record.get("sha256sums") or "").encode("utf-8")).hexdigest()
        if (readback.get(SUMS) or {}).get("sha256") != sums_digest:
            reasons.append("SHA256SUMS 文本与回读文件不一致")
        for name, value in sums.items():
            if (readback.get(name) or {}).get("sha256") != value:
                reasons.append(f"{name} 与 SHA256SUMS 行不符")
    warnings: list[str] = []
    candidate = record.get("candidate")
    if candidate is None:
        warnings.append("候选产物清单未独立回读：只核对了 Release 摘要、公开 SHA256SUMS 与下载回读")
    else:
        for name in payload_names(tag):
            want = candidate.get(name) or {}
            got = readback.get(name) or {}
            if want.get("sha256") != got.get("sha256") or want.get("size") != got.get("size"):
                reasons.append(f"{name} 与候选产物的 SHA-256 / 大小不一致")
    prop = record.get("module_prop") or {}
    if prop.get("version") != tag[1:]:
        reasons.append(f"模块 module.prop version {prop.get('version')!r} 不是 {tag[1:]}")
    if not isinstance(prop.get("versionCode"), int) or not isinstance(record.get("apk_version_code"), int):
        reasons.append("缺少模块码或 APK versionCode")
    if reasons:
        return Verdict("asset_mismatch", tuple(reasons), tuple(warnings))

    listing = record.get("published_previews")
    if listing is None:
        return Verdict("unknown", ("缺少已发布预览列表，无法判断是否被更新候选超越",), tuple(warnings))
    newer = sorted(t for t in listing if (preview_version(t) or ()) > preview_version(tag))
    if newer:
        return Verdict("superseded", (f"{tag} 已被更新的已发布预览超越：{', '.join(newer)}",), tuple(warnings))
    return Verdict("verified", (), tuple(warnings))
