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
# version.json 从 preview.5 之后随 Release 上传；老 Release 没有它，所以按「出现即须入清单」处理。
VERSION_JSON = "version.json"
SIZE_LIMIT = 31_457_280  # 30 MiB，与 tools/size_budget.py 的 LIMIT 一致
CST = timezone(timedelta(hours=8))


def preview_version(tag: str | None) -> tuple[int, ...] | None:
    match = PREVIEW_TAG.fullmatch(tag or "")
    return tuple(map(int, match.groups())) if match else None


def apk_name(tag: str) -> str:
    return f"wanBoxForAndroid-{tag[1:]}-arm64-v8a-release.apk"


def payload_names(tag: str) -> list[str]:
    return [apk_name(tag), MODULE, BUNDLE]


def published_payload(tag: str, asset_names) -> list[str]:
    """Release 实际载荷：三件套，外加 Release 上出现的 version.json。"""
    return payload_names(tag) + ([VERSION_JSON] if VERSION_JSON in set(asset_names) else [])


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
    assets = release.get("assets") or []
    names = [a.get("name") for a in assets]
    payload = published_payload(tag, names)
    expected = set(payload) | {SUMS}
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
    if sums is None or set(sums) != set(payload):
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
        for name in payload:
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


# ---------------------------------------------------------------------------
# 文档回填
# ---------------------------------------------------------------------------

CHECKER_REL = "tools/diagnostics/check_current_version_docs.py"
README_REL = "README.md"
DOCS_README_REL = "docs/README.md"
CURRENT_REL = "docs/current-version.zh-CN.md"
CHANGELOG_REL = "CHANGELOG.md"
NOTES_RELS = ("PREVIEW_NOTES.md", "docs/release-notes-next.zh-CN.md")
PROPERTIES_REL = "nb4a.properties"
MANAGED_RELS = (README_REL, DOCS_README_REL, CURRENT_REL, CHANGELOG_REL, *NOTES_RELS, CHECKER_REL)
CHECKER_BLOCK = re.compile(r"(?ms)^# wanbox:published-preview:begin[^\n]*\n.*?^# wanbox:published-preview:end\n")
CANDIDATE_STATUS = "**状态：未发布的稳定性预览版候选。**"
PUBLISHED_STATUS = "**状态：已发布的稳定性预览版。**"
# 已发布后的整段状态（PR #246 / preview.3 回填口径）：不再保留候选段里的「候选稿 / 发布前不会创建」。
PUBLISHED_STATUS_PARAGRAPH = (
    PUBLISHED_STATUS + " 本说明已随发布证据更新，发布资产、签名与校验和以精确提交上的候选构建和 "
    "[GitHub Release {tag}]({url}) 回读为准。"
)
# CHANGELOG 候选句里表示「尚未发布」的句子；整句删除，其余事实句（版本名/码、内核）留作「内容」。
CANDIDATE_SENTENCE_MARKERS = ("尚未创建", "本候选", "未发布", "发布前", "候选稿")


class AnchorError(ValueError):
    """受管片段的锚点缺失或不唯一：宁可不改，也不猜位置。"""


@dataclass
class SyncResult:
    state: str  # verified | stale | anchor_error | 以及 Verdict 的失败状态
    verdict: Verdict
    changes: dict[str, tuple[str, str]] = field(default_factory=dict)
    notes: list[str] = field(default_factory=list)


@dataclass(frozen=True)
class Evidence:
    tag: str
    sha: str
    run_id: int
    published_local: str
    apk_code: int
    module_code: int
    sizes: dict
    digests: dict
    published_previews: tuple = ()

    @property
    def release_url(self) -> str:
        return f"{REPO_URL}/releases/tag/{self.tag}"

    @property
    def run_url(self) -> str:
        return f"{REPO_URL}/actions/runs/{self.run_id}"


def format_cst(stamp: str) -> str:
    moment = datetime.strptime(stamp.replace("Z", "+00:00")[:25], "%Y-%m-%dT%H:%M:%S%z").astimezone(CST)
    hour = moment.hour % 12 or 12
    half = "AM" if moment.hour < 12 else "PM"
    return f"{moment:%a %Y-%m-%d} {hour}:{moment:%M} {half} CST (UTC+08:00)"


def mib(size: int) -> str:
    return f"{size / 1048576:.2f}"


def short(digest: str) -> str:
    return f"{digest[:8]}…{digest[-8:]}"


def evidence_from(record: dict) -> Evidence:
    tag = record["tag"]
    readback = record["readback"]
    return Evidence(
        tag=tag,
        sha=record["approved_sha"],
        run_id=record["run_id"],
        published_local=format_cst(record["release"]["published_at"]),
        apk_code=record["apk_version_code"],
        module_code=record["module_prop"]["versionCode"],
        sizes={name: readback[name]["size"] for name in [*payload_names(tag), SUMS]},
        digests={name: readback[name]["sha256"] for name in [*payload_names(tag), SUMS]},
        published_previews=tuple(record.get("published_previews") or ()),
    )


def _one(pattern: str, text: str, label: str, flags: int = 0) -> re.Match:
    matches = list(re.finditer(pattern, text, flags))
    if len(matches) != 1:
        raise AnchorError(f"{label}：锚点应恰好 1 处，实际 {len(matches)} 处")
    return matches[0]


def _replace_one(pattern: str, text: str, repl: str, label: str, flags: int = 0) -> str:
    match = _one(pattern, text, label, flags)
    return text[: match.start()] + repl + text[match.end():]


def _block(text: str, name: str, label: str) -> tuple[int, int]:
    begin = f"<!-- wanbox:{name}:begin -->\n"
    end = f"<!-- wanbox:{name}:end -->\n"
    if text.count(begin) != 1 or text.count(end) != 1:
        raise AnchorError(f"{label}：缺少或重复受管标记 {name}")
    start = text.index(begin) + len(begin)
    stop = text.index(end)
    if stop < start:
        raise AnchorError(f"{label}：受管标记 {name} 顺序错误")
    return start, stop


def _set_block(text: str, name: str, body: str, label: str) -> str:
    start, stop = _block(text, name, label)
    return text[:start] + body.rstrip("\n") + "\n" + text[stop:]


def read_checker_state(text: str) -> dict[str, str]:
    block = _one(CHECKER_BLOCK.pattern, text, CHECKER_REL).group(0)
    values = dict(re.findall(r'(?m)^([A-Z_]+) = "([^"]*)"$', text))
    block_values = dict(re.findall(r'(?m)^([A-Z_]+) = "([^"]*)"$', block))
    for key in ("PUBLISHED_PREVIEW", "PUBLISHED_PREVIEW_COMMIT", "ARCHIVED_PREVIEW"):
        if key not in block_values:
            raise AnchorError(f"{CHECKER_REL}：受管块缺少 {key}")
    for key in ("STABLE_TAG", "STABLE_CODE"):
        if key not in values:
            raise AnchorError(f"{CHECKER_REL}：缺少 {key}")
    return {**values, **block_values}


def render_checker(text: str, ev: Evidence, archived: str) -> str:
    block = (
        "# wanbox:published-preview:begin — 由 tools/diagnostics/sync_published_preview_docs.py 依已验证发布证据生成，勿手改。\n"
        f"# {ev.tag} 已发布：Preview Build run {ev.run_id} 于 {ev.published_local} 上架；tag 与批准 SHA 同为\n"
        f"# {ev.sha}，四件套经 Release 摘要、公开 SHA256SUMS 与下载回读核对一致。\n"
        f'PUBLISHED_PREVIEW = "{ev.tag}"\n'
        f'PUBLISHED_PREVIEW_COMMIT = "{ev.sha}"\n'
        f"# 上一已发布预览 {archived} 已被取代：当前区不再指向它，说明与资产快照只留在历史区。\n"
        f'ARCHIVED_PREVIEW = "{archived}"\n'
        "# wanbox:published-preview:end\n"
    )
    return _replace_one(CHECKER_BLOCK.pattern, text, block, CHECKER_REL)


KERNEL_VERSION = re.compile(r"v\d+\.\d+\.\d+(?:-[0-9A-Za-z.\-]+)?")
PUBLISHED_KERNEL_LINE = re.compile(r'(?m)^PUBLISHED_SINGBOX_VERSION = "[^"\n]*"$')


def published_kernel(record: dict) -> str | None:
    """发布证据里的构建内核；缺失返回 None，格式非法抛 AnchorError（宁可不改，也不写入可疑值）。"""
    kernel = (record.get("module_build") or {}).get("singBoxVersion")
    if kernel is None:
        return None
    if not isinstance(kernel, str) or not KERNEL_VERSION.fullmatch(kernel):
        raise AnchorError(f"发布证据的构建内核格式非法：{kernel!r}")
    return kernel


def render_checker_kernel(text: str, kernel: str) -> str:
    """检查器 7b：源码预览线发布后，PUBLISHED_SINGBOX_VERSION 必须等于已发布构建的内核。"""
    return _replace_one(PUBLISHED_KERNEL_LINE.pattern, text, f'PUBLISHED_SINGBOX_VERSION = "{kernel}"', CHECKER_REL)


def _set_table_cell(text: str, header_needle: str, row_label: str, value: str, label: str) -> str:
    lines = text.split("\n")
    headers = [i for i, line in enumerate(lines) if line.startswith("|") and header_needle in line]
    if len(headers) != 1:
        raise AnchorError(f"{label}：找不到唯一的「{header_needle}」表头")
    hits = []
    index = headers[0] + 1
    while index < len(lines) and lines[index].startswith("|"):
        if lines[index].startswith(f"| {row_label} |"):
            hits.append(index)
        index += 1
    if len(hits) != 1:
        raise AnchorError(f"{label}：表格行「{row_label}」应恰好 1 行")
    cells = lines[hits[0]].split("|")
    if len(cells) != 5:
        raise AnchorError(f"{label}：表格行「{row_label}」列数不符")
    cells[3] = f" {value} "
    lines[hits[0]] = "|".join(cells)
    return "\n".join(lines)


def _payload_line(ev: Evidence) -> str:
    apk = apk_name(ev.tag)
    total = ev.sizes[apk] + ev.sizes[MODULE]
    verdict = "低于" if total <= SIZE_LIMIT else "超过"
    return (
        f"APK `{ev.sizes[apk]}` B / `{short(ev.digests[apk])}`、普通 Root ZIP `{ev.sizes[MODULE]}` B / "
        f"`{short(ev.digests[MODULE])}`、合一 ZIP `{ev.sizes[BUNDLE]}` B / `{short(ev.digests[BUNDLE])}`、"
        f"`SHA256SUMS` `{ev.sizes[SUMS]}` B / `{short(ev.digests[SUMS])}`。APK + 普通模块合计 `{total}` B"
        f"（{mib(total)} MiB），{verdict} 30 MiB 上限 `{SIZE_LIMIT}` B"
    )


def render_readme(text: str, ev: Evidence, stable_tag: str, stable_code: str) -> str:
    tag, url = ev.tag, ev.release_url
    apk = apk_name(tag)
    text = _replace_badge(text, ev)
    text = _replace_one(r"已发布预览版为 \[v[^\]]+\]\([^)]+\)", text, f"已发布预览版为 [{tag}]({url})",
                        f"{README_REL} 中文快照")
    match = _one(r"(?m)^(Published releases: stable \S+ and preview )v\S+?(\.)$", text, f"{README_REL} 英文快照")
    text = text[: match.start()] + f"{match.group(1)}{tag}{match.group(2)}" + text[match.end():]
    # PR #256 紧凑模板：版本列只放链接，版本码与正式版列同式，体积以合一包为主。
    for row, value in (
        ("版本", f"[{tag}]({url})"),
        ("版本码", f"APK `{ev.apk_code}` · 模块 `{ev.module_code}`"),
        ("体积", f"合一包 {mib(ev.sizes[BUNDLE])} MiB（APK {mib(ev.sizes[apk])} / 模块 {mib(ev.sizes[MODULE])}）"),
    ):
        text = _set_table_cell(text, "尝鲜预览", row, value, README_REL)
    download = f"{REPO_URL}/releases/download/{tag}"
    details = f"""<details>
<summary><strong>展开查看 · {tag} 下载直链与校验</strong></summary>
<br />

| 资产 | 文件名 | 体积 |
|:--|:--|--:|
| 合一包（推荐） | `{BUNDLE}` | {mib(ev.sizes[BUNDLE])} MiB |
| 管理器 APK（`{ev.apk_code}`） | `{apk}` | {mib(ev.sizes[apk])} MiB |
| Root 模块 ZIP（`{ev.module_code}`） | `{MODULE}` | {mib(ev.sizes[MODULE])} MiB |

- Release 页：[{tag}]({url})
- 直链（合一包）：[{BUNDLE}]({download}/{BUNDLE})
- 直链（管理器 APK）：[{apk}]({download}/{apk})
- 直链（Root 模块）：[{MODULE}]({download}/{MODULE})
- 直链（校验清单）：[SHA256SUMS]({download}/SHA256SUMS)
- 回退：成套换回正式版 [{stable_tag}]({REPO_URL}/releases/tag/{stable_tag})（模块码 `{stable_code}`）；如遇后台任务异常，清除应用数据或从备份恢复。

</details>
"""
    return _set_block(text, "published-preview-details", details, README_REL)


def _replace_badge(text: str, ev: Evidence) -> str:
    match = _one(
        r'(?m)^([ \t]*)<a href="[^"]*/releases/tag/v[^"]+"><img src="https://img\.shields\.io/badge/Preview-[^"]*" '
        r'alt="Published preview [^"]*" /></a>$',
        text,
        f"{README_REL} 预览徽章",
    )
    badge = ev.tag.replace("-", "--")
    line = (
        f'{match.group(1)}<a href="{ev.release_url}"><img src="https://img.shields.io/badge/Preview-{badge}-F59E0B'
        f'?style=flat-square&labelColor=0F172A" alt="Published preview {ev.tag}" /></a>'
    )
    return text[: match.start()] + line + text[match.end():]


def render_current(text: str, ev: Evidence, archived: str, source_tag: str, source_code: str) -> str:
    split = text.find("\n## ")
    if split < 0:
        raise AnchorError(f"{CURRENT_REL}：缺少二级标题，无法界定当前区")
    head, rest = text[: split + 1], text[split + 1:]
    head = _replace_one(
        r"(?m)^\| 已发布预览版 \|.*$",
        head,
        f"| 已发布预览版 | [{ev.tag}]({ev.release_url})，prerelease，tag 与批准提交同为 `{ev.sha}`；`Preview Build` "
        f"run `{ev.run_id}` 于 {ev.published_local} 发布 | APK `versionCode={ev.apk_code}` / Root 模块码 "
        f"`{ev.module_code}`；四件套字节与 SHA-256 见下文 |",
        f"{CURRENT_REL} 已发布预览行",
    )
    same = source_tag == ev.tag
    if same:
        head = _replace_one(
            r"(?m)^\| 源码预览线 \|.*$",
            head,
            f"| 源码预览线 | `{ev.tag[1:]}`（与已发布预览版为同一版本；下一候选升版时再改本行） | "
            f"`PRE_VERSION_NAME={ev.tag[1:]}`、`PRE_VERSION_CODE={source_code}`；APK `versionCode={ev.apk_code}`、"
            f"Root 模块码 `{ev.module_code}` |",
            f"{CURRENT_REL} 源码预览线行",
        )
    status = (
        f"预览渠道当前指向已发布预览 [{ev.tag}]({ev.release_url})（tag `{ev.sha[:8]}`，`Preview Build` run "
        f"`{ev.run_id}`，{ev.published_local} 发布）；上一已发布预览 `{archived}` 已被取代，其说明与资产快照只留在下文历史区。"
        + (
            f"取证时 GitHub 已发布预览中已无 `{archived}`。"
            if archived not in ev.published_previews
            else f"取证时 `{archived}` 的 Release 仍在，只在本回填生效后由发布流程的清理门控处理。"
        )
        + (
            f"源码预览线与之相同（`{ev.tag[1:]} / {source_code}`），逐项内容见 `PREVIEW_NOTES.md` 当前区段。"
            if same
            else f"源码预览线 `{source_tag[1:]}` 是另一未发布候选，见上表。"
        )
    )
    head = _set_block(head, "published-preview-status", status, CURRENT_REL)
    text = head + rest
    start, stop = _block(text, "published-preview-assets", CURRENT_REL)
    inner = text[start:stop]
    old_heading = _one(r"(?m)^## (v\S+) .*$", inner, f"{CURRENT_REL} 已发布预览四件套标题")
    old_tag = old_heading.group(1)
    apk = apk_name(ev.tag)
    rows = "\n".join(f"| `{name}` | {ev.sizes[name]} | `{ev.digests[name]}` |" for name in [apk, MODULE, BUNDLE, SUMS])
    body = f"""## {ev.tag} 已发布预览四件套（发布证据回读）

来源：[GitHub Release {ev.tag}]({ev.release_url})，`Preview Build` [run {ev.run_id}]({ev.run_url}) 于 {ev.published_local} 发布；tag 与发布 job 的 `APPROVED_SHA` 同为 `{ev.sha}`。下表字节数与 SHA-256 由 `tools/diagnostics/sync_published_preview_docs.py` 从已验证的发布证据生成：Release asset digest、公开 `SHA256SUMS` 与下载回读三方一致。

| 文件 | 字节数 | SHA-256 |
|---|---:|---|
{rows}

{_payload_line(ev)}；模块 `module.prop` 为 `{ev.tag[1:]}` / `{ev.module_code}`。
"""
    moved = ""
    if old_tag != ev.tag:
        lines = inner.rstrip("\n").split("\n")
        lines[0] = "#" + lines[0] + f"（历史，已由 {ev.tag} 取代）"
        moved = "\n".join(lines) + "\n\n"
    text = text[:start] + body + text[stop:]
    end_marker = "<!-- wanbox:published-preview-assets:end -->\n"
    at = text.index(end_marker) + len(end_marker)
    if moved:
        text = text[:at] + "\n" + moved.rstrip("\n") + "\n" + text[at:]
    return text


def render_docs_readme(text: str, ev: Evidence, archived: str) -> str:
    """同步文档中心导航里的已发布预览标签，避免只改其他当前区后导航仍指向旧版。"""
    text = _replace_one(
        r"已发布预览（`[^`]+`，上一预览 `[^`]+`(?: 已清理)?）",
        text,
        f"已发布预览（`{ev.tag}`，上一预览 `{archived}`）",
        f"{DOCS_README_REL} 已发布预览导航",
    )
    text = _replace_one(
        r"当前为已发布的 `v[^`]+`",
        text,
        f"当前为已发布的 `{ev.tag}`",
        f"{DOCS_README_REL} 当前预览说明状态",
    )
    return text


def render_changelog(text: str, ev: Evidence) -> str:
    heading = _one(rf"(?m)^### {re.escape(ev.tag)}（[^）\n]*）$", text, f"{CHANGELOG_REL} {ev.tag} 条目")
    new_heading = f"### {ev.tag}（已发布预览）"
    entry_end = text.find("\n### ", heading.end())
    entry_end = len(text) if entry_end < 0 else entry_end + 1
    entry = text[heading.end(): entry_end]
    name = f"published-preview-changelog:{ev.tag}"
    begin, end = f"<!-- wanbox:{name}:begin -->\n", f"<!-- wanbox:{name}:end -->\n"
    if begin in entry:
        entry = entry[: entry.index(begin)] + entry[entry.index(end) + len(end):]
    entry = _published_candidate_line(entry)
    bullet = (
        f"- 发布：[GitHub Release {ev.tag}]({ev.release_url}) 由 `Preview Build` [run `{ev.run_id}`]({ev.run_url}) 于 "
        f"{ev.published_local} 发布；tag 与 `APPROVED_SHA` 同为 `{ev.sha}`。四件套：{_payload_line(ev)}。\n"
    )
    entry = "\n\n" + begin + bullet + end + entry.lstrip("\n")
    return text[: heading.start()] + new_heading + entry + text[entry_end:]


def _published_candidate_line(entry: str) -> str:
    """条目里第一行 `- 候选未发布：…`：删掉表示未发布的句子；剩下事实句时改写为 `- 内容：`，否则整行删除。"""
    match = re.search(r"(?m)^- 候选未发布：([^\n]*)\n?", entry)
    if not match:
        return entry
    sentences = re.findall(r"[^。]+。?", match.group(1))
    kept = "".join(x for x in sentences if x.strip() and not any(m in x for m in CANDIDATE_SENTENCE_MARKERS)).strip()
    line = f"- 内容：{kept}\n" if kept else ""
    return entry[: match.start()] + line + entry[match.end():]


def render_notes(text: str, tag: str) -> tuple[str, str | None]:
    head = f"# {tag} 发行说明（候选）\n\n"
    if text.startswith(head + CANDIDATE_STATUS):
        # 整个状态段（到下一个空行）换成已发布模板，避免留下「候选稿 / 发布前不会创建 tag 或 Release」。
        body = text[len(head):]
        end = body.find("\n\n")
        rest = body[end:] if end >= 0 else "\n"
        status = PUBLISHED_STATUS_PARAGRAPH.format(tag=tag, url=f"{REPO_URL}/releases/tag/{tag}")
        return f"# {tag} 发行说明\n\n{status}" + rest, None
    if text.startswith(f"# {tag} 发行说明\n"):
        return text, None
    return text, "当前区段不是该版本的候选说明，未改"


def _properties(text: str) -> dict[str, str]:
    values = {}
    for raw in text.splitlines():
        line = raw.strip()
        if line and not line.startswith("#") and "=" in line:
            key, _, value = line.partition("=")
            values[key.strip()] = value.strip()
    return values


def plan_sync(root: Path, record: dict) -> SyncResult:
    """在 root 上计算回填改动（不写盘）。只有 verified 证据才会产生改动。"""
    verdict = verify_publication(record)
    if not verdict.verified:
        return SyncResult(verdict.state, verdict, {}, [f"证据未通过核验（{verdict.state}），不生成回填"])
    try:
        texts = {rel: (root / rel).read_text(encoding="utf-8") for rel in MANAGED_RELS}
        props = _properties((root / PROPERTIES_REL).read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError) as exc:
        return SyncResult("anchor_error", verdict, {}, [f"读取文档失败：{exc}"])
    ev = evidence_from(record)
    notes: list[str] = list(verdict.warnings)
    try:
        state = read_checker_state(texts[CHECKER_REL])
        current = state["PUBLISHED_PREVIEW"]
        if (preview_version(current) or ()) > preview_version(ev.tag):
            return SyncResult("stale", verdict, {}, [f"文档已记载更新的已发布预览 {current}，拒绝回退到 {ev.tag}"])
        archived = state["ARCHIVED_PREVIEW"] if current == ev.tag else current
        source_tag = "v" + props.get("PRE_VERSION_NAME", "")
        new = dict(texts)
        new[CHECKER_REL] = render_checker(texts[CHECKER_REL], ev, archived)
        kernel = published_kernel(record)
        if kernel is None:
            notes.append("发布证据未记录构建内核（模块 package-manifest.json build.singBoxVersion），"
                         "PUBLISHED_SINGBOX_VERSION 保持不变；换内核的版本须人工核对检查器 7b")
        else:
            new[CHECKER_REL] = render_checker_kernel(new[CHECKER_REL], kernel)
        new[README_REL] = render_readme(texts[README_REL], ev, state["STABLE_TAG"], state["STABLE_CODE"])
        new[DOCS_README_REL] = render_docs_readme(texts[DOCS_README_REL], ev, archived)
        new[CURRENT_REL] = render_current(
            texts[CURRENT_REL], ev, archived, source_tag, props.get("PRE_VERSION_CODE", "")
        )
        new[CHANGELOG_REL] = render_changelog(texts[CHANGELOG_REL], ev)
        for rel in NOTES_RELS:
            new[rel], note = render_notes(texts[rel], ev.tag)
            if note:
                notes.append(f"{rel}：{note}")
    except AnchorError as exc:
        return SyncResult("anchor_error", verdict, {}, [str(exc)])
    changes = {rel: (texts[rel], new[rel]) for rel in MANAGED_RELS if new[rel] != texts[rel]}
    return SyncResult("verified", verdict, changes, notes)


def load_checker(root: Path):
    import importlib.util

    path = root / CHECKER_REL
    spec = importlib.util.spec_from_file_location(f"wanbox_docs_checker_{abs(hash(str(path)))}", path)
    if not spec or not spec.loader:
        raise ImportError(path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def docs_backfilled(root: Path, tag: str, commit: str) -> tuple[bool, str]:
    """清理门控用：root 上的当前版本文档是否已对齐到 tag / commit 且一致性检查通过。"""
    try:
        checker = load_checker(root)
    except (OSError, ImportError, SyntaxError) as exc:
        return False, f"无法加载文档检查器：{exc}"
    if checker.PUBLISHED_PREVIEW != tag:
        return False, f"文档记载的已发布预览为 {checker.PUBLISHED_PREVIEW}，尚未回填 {tag}"
    if checker.PUBLISHED_PREVIEW_COMMIT != commit:
        return False, f"文档记载的已发布预览提交为 {checker.PUBLISHED_PREVIEW_COMMIT}，不是 {commit}"
    errors = checker.failures(root)
    if errors:
        return False, "文档一致性检查未通过：" + "；".join(errors)
    return True, "文档回填已生效"


def unified_patch(changes: dict[str, tuple[str, str]]) -> str:
    chunks = []
    for rel in sorted(changes):
        old, new = changes[rel]
        chunks.extend(difflib.unified_diff(
            old.splitlines(keepends=True), new.splitlines(keepends=True), f"a/{rel}", f"b/{rel}"
        ))
    return "".join(chunks)


def report_markdown(result: SyncResult, record: dict) -> str:
    lines = [
        f"# 预览发布文档回填报告：{record.get('tag')}",
        "",
        f"- 证据核验：`{result.verdict.state}`；回填结果：`{result.state}`",
        f"- 批准 SHA：`{record.get('approved_sha')}`；发布 run：`{record.get('run_id')}`",
        f"- 改动文件：{', '.join(f'`{rel}`' for rel in sorted(result.changes)) or '无（已一致或未生成）'}",
        "- 本工具不提交、不推送 main；补丁需经 PR 审查后合入。",
    ]
    for title, items in (("未通过原因", result.verdict.reasons), ("说明与警告", result.notes)):
        if items:
            lines += ["", f"## {title}", "", *[f"- {item}" for item in items]]
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------------------
# 证据整理（工作流里由 gh 输出的原始文件构造；本函数本身不访问网络）
# ---------------------------------------------------------------------------


def _file_facts(path: Path) -> dict:
    data = path.read_bytes()
    return {"size": len(data), "sha256": hashlib.sha256(data).hexdigest()}


def _module_build(module_path: Path) -> dict:
    """模块包 package-manifest.json 里与回填相关的构建事实；读不到时返回空字典（不猜）。"""
    import zipfile

    try:
        with zipfile.ZipFile(module_path) as archive:
            manifest = json.loads(archive.read("package-manifest.json").decode("utf-8"))
    except (KeyError, zipfile.BadZipFile, UnicodeDecodeError, ValueError):
        return {}
    kernel = (manifest.get("build") or {}).get("singBoxVersion") if isinstance(manifest, dict) else None
    return {"singBoxVersion": kernel} if isinstance(kernel, str) and kernel else {}


def build_record(
    *, tag: str, approved_sha: str, run_id: int, release_json: dict | None, releases_pages: list | None,
    tag_commit: str | None, download_dir: Path, candidate_dir: Path | None, apk_version_code: int | None,
    api_error: str | None = None,
) -> dict:
    import zipfile

    release = None
    if release_json and release_json.get("tag_name"):
        release = {key: release_json.get(key) for key in
                   ("tag_name", "name", "draft", "prerelease", "published_at", "html_url")}
        release["assets"] = [
            {key: item.get(key) for key in ("name", "size", "state", "digest")}
            for item in release_json.get("assets") or []
        ]
    previews = None
    if releases_pages is not None:
        flat = [item for page in releases_pages for item in (page if isinstance(page, list) else [page])]
        previews = sorted(
            item["tag_name"] for item in flat
            if item.get("prerelease") and not item.get("draft") and item.get("published_at")
            and preview_version(item.get("tag_name"))
        )
    readback = {}
    for name in [*payload_names(tag), VERSION_JSON, SUMS]:
        path = download_dir / name
        if path.is_file():
            readback[name] = _file_facts(path)
    sums_path = download_dir / SUMS
    module_prop: dict = {}
    module_path = download_dir / MODULE
    if module_path.is_file():
        try:
            with zipfile.ZipFile(module_path) as archive:
                values = _properties(archive.read("module.prop").decode("utf-8"))
            module_prop = {"version": values.get("version"),
                           "versionCode": int(values["versionCode"]) if values.get("versionCode", "").isdigit() else None}
        except (KeyError, zipfile.BadZipFile, UnicodeDecodeError):
            module_prop = {}
    module_build = _module_build(module_path) if module_path.is_file() else {}
    candidate = None
    if candidate_dir is not None:
        candidate = {name: _file_facts(candidate_dir / name)
                     for name in [*payload_names(tag), VERSION_JSON] if (candidate_dir / name).is_file()}
    return {
        "schema": 1,
        "repo": "Wuwan94/wanBoxForAndroid",
        "tag": tag,
        "approved_sha": approved_sha,
        "run_id": run_id,
        "api_error": api_error,
        "release": release,
        "tag_commit": tag_commit,
        "published_previews": previews,
        "readback": readback,
        "sha256sums": sums_path.read_text(encoding="utf-8") if sums_path.is_file() else "",
        "module_prop": module_prop,
        # 构建内核取自模块包 package-manifest.json 的 build 段（构建时写入，与 rootbox 实际链接的 sing-box 一致）。
        "module_build": module_build,
        "apk_version_code": apk_version_code,
        "candidate": candidate,
    }


def _load_json(path: str | None):
    if not path:
        return None
    return json.loads(Path(path).read_text(encoding="utf-8"))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    rec = sub.add_parser("record", help="由 gh 原始输出整理发布证据 JSON")
    rec.add_argument("--tag", required=True)
    rec.add_argument("--approved-sha", required=True)
    rec.add_argument("--run-id", required=True, type=int)
    rec.add_argument("--release-json", help="gh api releases/tags/<tag> 的输出；缺省视为未发布")
    rec.add_argument("--releases-json", help="gh api --paginate --slurp releases 的输出")
    rec.add_argument("--tag-commit", help="tag 剥离后的提交 SHA")
    rec.add_argument("--download-dir", required=True, type=Path)
    rec.add_argument("--candidate-dir", type=Path)
    rec.add_argument("--apk-version-code", type=int)
    rec.add_argument("--api-error")
    rec.add_argument("--out", required=True, type=Path)

    syn = sub.add_parser("sync", help="核验证据并生成文档回填补丁 / 报告")
    syn.add_argument("--root", type=Path, default=ROOT)
    syn.add_argument("--record", required=True, type=Path)
    syn.add_argument("--patch", type=Path)
    syn.add_argument("--report", type=Path)
    syn.add_argument("--apply", action="store_true", help="把回填写入 --root 工作树（不提交、不推送）")

    pub = sub.add_parser("published", help="打印文档当前记载的已发布预览 tag 与提交")
    pub.add_argument("--root", type=Path, default=ROOT)

    args = parser.parse_args(argv)
    if args.command == "record":
        record = build_record(
            tag=args.tag, approved_sha=args.approved_sha, run_id=args.run_id,
            release_json=_load_json(args.release_json), releases_pages=_load_json(args.releases_json),
            tag_commit=args.tag_commit, download_dir=args.download_dir, candidate_dir=args.candidate_dir,
            apk_version_code=args.apk_version_code, api_error=args.api_error,
        )
        args.out.write_text(json.dumps(record, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"发布证据：{args.out}（核验：{verify_publication(record).state}）")
        return 0
    if args.command == "published":
        state = read_checker_state((args.root / CHECKER_REL).read_text(encoding="utf-8"))
        print(f"{state['PUBLISHED_PREVIEW']} {state['PUBLISHED_PREVIEW_COMMIT']}")
        return 0

    record = json.loads(args.record.read_text(encoding="utf-8"))
    result = plan_sync(args.root, record)
    patch = unified_patch(result.changes)
    if args.patch:
        args.patch.write_text(patch, encoding="utf-8")
    report = report_markdown(result, record)
    if args.report:
        args.report.write_text(report, encoding="utf-8")
    print(report, end="")
    if result.state != "verified":
        return 1
    if args.apply:
        for rel, (_, new) in result.changes.items():
            (args.root / rel).write_text(new, encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
