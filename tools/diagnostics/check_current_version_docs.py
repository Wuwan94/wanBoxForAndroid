#!/usr/bin/env python3
# @author 雾晚
"""离线核对「当前发布状态」文档，防止 README / 版本对照 / 发布清单 / 发行说明漂移。

本检查只读仓库内的文本文件，不访问 GitHub、不依赖 Release API、不解析网络响应。
历史归档段落按标记跳过：历史 SHA、测试数量与旧版数值保留原始语境，不做全局改名。
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# v3.0.22 正式版：正式线元数据由 3.0.19 / 2044 晋升为 3.0.22 / 2055（APK 10275，严格高于
# 已发布预览 v3.0.22-preview.9 的 10274），按 release.yml 两阶段发布；v3.0.19（10220 / 2044）
# 转为回退目标，与 v3.0.17 / .14 / .11 一并保留在 Releases 中。
STABLE_TAG = "v3.0.22"
STABLE_CODE = "2055"
STABLE_APK_CODE = "10275"
# 当前已发布预览 v3.0.23-preview.6（2026-12-31 核对）与上一预览 v3.0.23-preview.5 / .4 内核为官方 v1.15.0-beta.7（pin 1914b704，含 ip_match_ptr 与 with_netbird）；
# 更早的预览 v3.0.23-preview.3 及 .2 / .1 / v3.0.22-preview.9 为官方 v1.15.0-beta.6（pin ad93cbc1）；正式版 v3.0.22 仍为 beta.6；
# preview.9 / preview.8 分别为 beta.6 / beta.5；preview.5 沿用 preview.4 随 PR #201 升级的官方 beta.4；
# preview.3 与 preview.2 为 beta.1；已发布正式版 v3.0.19 仍为 alpha.13-reF1nd，文档当前区需明确区分。
# 本常量只记已发布内核：发布回填时由 tools/diagnostics/sync_published_preview_docs.py 依发布证据（模块包
# package-manifest.json 的 build.singBoxVersion）改写，不在升版或换内核 PR 里手改。
PUBLISHED_SINGBOX_VERSION = "v1.15.0-beta.7"
# wanbox:published-preview:begin — 由 tools/diagnostics/sync_published_preview_docs.py 依已验证发布证据生成，勿手改。
# v3.0.23-preview.6 已发布：Preview Build run 52990709363 于 Thu 2026-12-31 11:28 PM CST (UTC+08:00) 上架；tag 与批准 SHA 同为
# 3a6294d928719f91f0e175b798f8884368be4b1c，四件套经 Release 摘要、公开 SHA256SUMS 与下载回读核对一致。
PUBLISHED_PREVIEW = "v3.0.23-preview.6"
PUBLISHED_PREVIEW_COMMIT = "3a6294d928719f91f0e175b798f8884368be4b1c"
# 上一已发布预览 v3.0.23-preview.5 已被取代：当前区不再指向它，说明与资产快照只留在历史区。
ARCHIVED_PREVIEW = "v3.0.23-preview.5"
# wanbox:published-preview:end
# 源码预览线（nb4a.properties 的 PRE_VERSION_NAME / PRE_VERSION_CODE），由升版 PR 维护：与 PUBLISHED_PREVIEW
# 相同表示该预览已发布；不同表示未发布候选，发行说明当前区段必须明确标为「未发布候选」。
# v3.0.22 正式版升版时，预览线改为下一条线的未发布占位（PRE_VERSION_CODE 必须高于正式线 2055）。
# v3.0.23-preview.6：模块码严格高于 preview.5 的 2060，故为 2061（APK 2061 × 5 + 6 = 10311）；2026-12-31 已发布，
# 源码预览线与 PUBLISHED_PREVIEW 相同。preview 序号上限为 9，本行还可用到 preview.9。
SOURCE_PREVIEW = "v3.0.23-preview.6"
SOURCE_PREVIEW_CODE = "2061"
HISTORY_MARKER = "历史归档"

# F3：指向已清理 Release 的死链必须改成纯文字并注明「原链接现为 404」，
# 否则读者点进去是 404。
#
# 允许链接的集合必须从本模块自身的发布常量推导，不能写死完整白名单：
# 合成候选树（如 tools/test_preview_publication_sync.py 的 v9.9.1-preview.2）
# 会改写 PUBLISHED_PREVIEW / ARCHIVED_PREVIEW，写死的白名单必然把它们误判为死链。
# 2026-12-31 核对 GitHub 线上 Release：正式版 v3.0.11 / .14 / .17 / .19 / .22 保留；当前预览
# v3.0.23-preview.6 已发布；上一预览 v3.0.23-preview.5 与更早的 v3.0.23-preview.4 / .3 均仍在线上（维护者决定保留，
# 本次不运行清理门控），列入仍存续集合；
# v3.0.23-preview.2 / .1 已由清理门控 run 52735348437 删除（Release 与 tag 均 404），移入墓碑集合；
# v3.0.22-preview.9 及更早旧预览此前已清理。
#
# 这份集合显式列全「已核实存在」的 tag，不随 PUBLISHED_PREVIEW / ARCHIVED_PREVIEW
# 被测试改写而丢失。原因：回填工具会把合成候选树的 ARCHIVED_PREVIEW 改写成
# v9.9.1-preview.2 那类虚构 tag，而文档历史区仍可能链着真实存在的正式版 tag；
# 只从被改写的常量推导会把真实存在的链接误判为死链。
RETAINED_RELEASE_TAGS = frozenset({
    "v3.0.11", "v3.0.14", "v3.0.17", "v3.0.19",
    # 2026-12-31 经 GitHub API 核对 preview.3、preview.4 与 preview.5 的 Release 仍为 200：v3.0.23-preview.6 回填
    # 合入后三者继续保留（未批准清理），删除后才移入墓碑集合。preview.5 虽是当前 ARCHIVED_PREVIEW，仍需显式列出：
    # 合成候选树会把 ARCHIVED_PREVIEW 改写成虚构 tag，历史区里真实的 preview.5 / .4 / .3 链接不能因此被判死链。
    "v3.0.23-preview.3", "v3.0.23-preview.4", "v3.0.23-preview.5",
})
# 单预览清理门控已删除的旧版本。保留为显式墓碑，避免 ARCHIVED_PREVIEW 在发布流程
# 尚未执行或合成测试改写时被误当作当前仍存续的 Release。
CLEANED_RELEASE_TAGS = frozenset({
    "v3.0.21-preview.3", "v3.0.21-preview.4",
    "v3.0.21-preview.5", "v3.0.21-preview.6",
    "v3.0.21-preview.7", "v3.0.21-preview.8",
    # 2026-12-17：v3.0.22-preview.1 发布回填合入后，由清理门控删除 preview.9 的 Release 与 tag。
    "v3.0.21-preview.9",
    # 2026-12-26 经 GitHub API 核对：v3.0.22-preview.1–preview.8 的 Release 与 tag 均为 404
    # （preview.7 从未发布）。
    "v3.0.22-preview.1", "v3.0.22-preview.2", "v3.0.22-preview.3", "v3.0.22-preview.4",
    "v3.0.22-preview.5", "v3.0.22-preview.6", "v3.0.22-preview.7", "v3.0.22-preview.8",
    # 2026-12-28：v3.0.23-preview.1 发布回填（PR #245）合入后，清理门控 run 52296454866 删除
    # preview.9 的 Release 与 tag；线上预览只剩 v3.0.23-preview.1。
    "v3.0.22-preview.9",
    # 2026-12-30：v3.0.23-preview.3 回填（PR #257）合入后，清理门控 dry-run run 52735020626 → 实删 run
    # 52735348437 删除 preview.2 与 preview.1 的 Release 与 tag（API 核对均 404）；preview.3 保留。
    "v3.0.23-preview.1", "v3.0.23-preview.2",
})
RELEASE_LINK = re.compile(r"releases/(?:tag|download)/(v[0-9][0-9A-Za-z.\-]*)")
CLEANED_NOTE = "原链接现为 404"
# 其他仓库（lit008834-pixel 等历史来源）不受本规则约束。
OWN_REPO = "Wuwan94/wanBoxForAndroid"


def previous_published_preview(tag: str) -> str | None:
    """同一预览线的上一版 tag；不是预览或已是首版时返回 None。

    此编号推导不代表上一版 Release 仍存续；是否允许链接由已核实存续的 Release 白名单决定。
    """
    match = re.fullmatch(r"v(\d+)\.(\d+)\.(\d+)-preview\.(\d+)", tag)
    if not match:
        return None
    major, minor, patch, number = map(int, match.groups())
    if number <= 1:
        return None
    return f"v{major}.{minor}.{patch}-preview.{number - 1}"


def live_release_tags() -> frozenset[str]:
    """当前仍存在、允许被链接的 Release。

    刻意不包含未发布的 SOURCE_PREVIEW。ARCHIVED_PREVIEW 只有在尚未进入已核实的
    清理墓碑时才暂时允许链接；单预览策略清理完成后，必须将其记入 CLEANED_RELEASE_TAGS。
    历史区仍记录版本事实，但指向已清理 Release 的 Markdown 链接必须报错。

    RETAINED_RELEASE_TAGS 显式包含其他已核实仍存在的旧版 tag，因此即使合成候选树
    改写了 PUBLISHED_PREVIEW / ARCHIVED_PREVIEW（如 v9.9.1-preview.2），这些仍存续的
    历史链接也不会被误判为死链。
    """
    tags = set(RETAINED_RELEASE_TAGS) | {STABLE_TAG, PUBLISHED_PREVIEW}
    if ARCHIVED_PREVIEW not in CLEANED_RELEASE_TAGS:
        tags.add(ARCHIVED_PREVIEW)
    return frozenset(tags)

FILES = {
    "readme": "README.md",
    "current": "docs/current-version.zh-CN.md",
    "checklist": "docs/release-checklist.zh-CN.md",
    "notes": "PREVIEW_NOTES.md",
    "next": "docs/release-notes-next.zh-CN.md",
    "changelog": "CHANGELOG.md",
    "properties": "nb4a.properties",
    "floor": "tools/published_version_floor.json",
}


def read(root: Path, key: str) -> str:
    path = root / FILES[key]
    if not path.is_file():
        raise FileNotFoundError(f"缺少文件: {path}")
    return path.read_text(encoding="utf-8")


def current_section(text: str) -> str:
    """取「当前状态」区段；历史归档之后的内容不参与本轮断言。"""
    marker = text.find(HISTORY_MARKER)
    return text[:marker] if marker >= 0 else text


def parse_properties(text: str) -> dict[str, str]:
    values: dict[str, str] = {}
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        values[key.strip()] = value.strip()
    return values


def failures(root: Path = ROOT) -> list[str]:
    """返回所有不一致点；空列表表示当前文档快照一致。"""
    errors: list[str] = []
    try:
        readme = read(root, "readme")
        current = current_section(read(root, "current"))
        checklist = current_section(read(root, "checklist"))
        notes = read(root, "notes")
        next_notes = read(root, "next")
        changelog = read(root, "changelog")
        props = parse_properties(read(root, "properties"))
        floor = json.loads(read(root, "floor"))
    except (FileNotFoundError, UnicodeDecodeError, ValueError) as exc:
        return [f"读取当前版本文档失败: {exc}"]

    # 1. 源码元数据：正式线为 3.0.19 / 2044；源码预览线可与最近已发布预览相同（PRE > FORMAL）。
    if props.get("VERSION_NAME") != STABLE_TAG[1:]:
        errors.append(f"nb4a.properties: VERSION_NAME 应为 {STABLE_TAG[1:]}，实际 {props.get('VERSION_NAME')!r}")
    if props.get("VERSION_CODE") != STABLE_CODE:
        errors.append(f"nb4a.properties: VERSION_CODE 应为 {STABLE_CODE}（正式线），实际 {props.get('VERSION_CODE')!r}")
    if props.get("PRE_VERSION_NAME") != SOURCE_PREVIEW[1:]:
        errors.append(f"nb4a.properties: PRE_VERSION_NAME 应为 {SOURCE_PREVIEW[1:]}，实际 {props.get('PRE_VERSION_NAME')!r}")
    if props.get("PRE_VERSION_CODE") != SOURCE_PREVIEW_CODE:
        errors.append(f"nb4a.properties: PRE_VERSION_CODE 应为 {SOURCE_PREVIEW_CODE}，实际 {props.get('PRE_VERSION_CODE')!r}")

    # 2. README 中英版本快照与徽章：正式版 + 最近已发布预览，不留未发布候选徽章。
    head = "\n".join(readme.splitlines()[:45])
    if STABLE_TAG not in head:
        errors.append(f"README.md 当前版本快照缺少已发布正式版 {STABLE_TAG}")
    if f"releases/tag/{STABLE_TAG}" not in head:
        errors.append(f"README.md 正式版徽章/link 未指向 {STABLE_TAG}")
    if f"已发布正式版为 [{STABLE_TAG}]" not in head:
        errors.append(f"README.md 中文快照未把 {STABLE_TAG} 标为已发布正式版")
    if "已发布正式版为 [v3.0.14]" in head:
        errors.append("README.md 仍把 v3.0.14 写成当前已发布正式版")
    if PUBLISHED_PREVIEW not in head or f"releases/tag/{PUBLISHED_PREVIEW}" not in head:
        errors.append(f"README.md 预览徽章/link 未指向已发布的 {PUBLISHED_PREVIEW}")
    if f"已发布预览版为 [{PUBLISHED_PREVIEW}]" not in head:
        errors.append(f"README.md 中文快照未把 {PUBLISHED_PREVIEW} 标为已发布预览")
    if re.search(r'Next-[^"]*unreleased', head):
        errors.append("README.md 仍保留未发布候选徽章")
    en = [line for line in head.splitlines() if line.startswith("Published releases:")]
    if not en or not all(t in en[0] for t in (STABLE_TAG, PUBLISHED_PREVIEW)):
        errors.append("README.md 英文快照未同时列出正式版与已发布预览")
    if en and "unreleased candidate" in en[0]:
        errors.append("README.md 英文快照仍把本版写成未发布候选")
    for token, label in (
        (f"wanBoxForAndroid-{STABLE_TAG[1:]}-arm64-v8a.apk", "正式版 APK 文件名"),
        (STABLE_APK_CODE, "正式版 APK versionCode"),
        (STABLE_CODE, "正式版模块码"),
    ):
        if token not in readme:
            errors.append(f"README.md 下载表缺少{label} {token}")

    # 3. 版本对照：两行发布状态、已发布预览精确提交及当前源码预览线；发布与源码预览可相同。
    # 当前区为首个二级标题之前的全部内容（表格 + 状态段落），不再按固定行数截取。
    table = current.split("\n## ", 1)[0]
    for label in ("已发布正式版", "已发布预览版"):
        if label not in table:
            errors.append(f"docs/current-version.zh-CN.md 表格缺少「{label}」行")
    if STABLE_TAG not in table or STABLE_APK_CODE not in table or STABLE_CODE not in table:
        errors.append(
            f"docs/current-version.zh-CN.md 正式版行缺少 {STABLE_TAG}、APK {STABLE_APK_CODE} 或模块码 {STABLE_CODE}"
        )
    if PUBLISHED_PREVIEW not in table or PUBLISHED_PREVIEW_COMMIT not in table:
        errors.append(f"docs/current-version.zh-CN.md 已发布预览行缺少 {PUBLISHED_PREVIEW} 或其精确提交")
    if SOURCE_PREVIEW == PUBLISHED_PREVIEW:
        if "未发布候选" in table or "未发布的稳定性预览版候选" in table:
            errors.append("docs/current-version.zh-CN.md 当前表格仍标有未发布候选")
    else:
        if SOURCE_PREVIEW[1:] not in table or SOURCE_PREVIEW_CODE not in table:
            errors.append(
                f"docs/current-version.zh-CN.md 候选行缺少 {SOURCE_PREVIEW} 或其版本码 {SOURCE_PREVIEW_CODE}"
            )
        if "未发布候选" not in table:
            errors.append("docs/current-version.zh-CN.md 源码预览线未明确标为未发布候选")

    status_match = re.search(
        r"(?ms)^<!-- wanbox:published-preview-status:begin -->\n(.*?)\n<!-- wanbox:published-preview-status:end -->",
        current,
    )
    if not status_match:
        errors.append("docs/current-version.zh-CN.md 缺少受管的已发布预览状态段")
    else:
        status = status_match.group(1)
        if PUBLISHED_PREVIEW not in status:
            errors.append(f"docs/current-version.zh-CN.md 状态段缺少最近已发布预览 {PUBLISHED_PREVIEW}")
        if SOURCE_PREVIEW == PUBLISHED_PREVIEW:
            if "源码预览线与之相同" not in status or SOURCE_PREVIEW[1:] not in status or SOURCE_PREVIEW_CODE not in status:
                errors.append("docs/current-version.zh-CN.md 状态段未正确说明源码线与已发布预览相同")
            if "未发布候选" in status:
                errors.append("docs/current-version.zh-CN.md 状态段仍把已发布源码预览写成未发布候选")
        else:
            if "源码预览线与之相同" in status:
                errors.append("docs/current-version.zh-CN.md 状态段错误地声称源码预览线与已发布预览相同")
            if "未发布候选" not in status or SOURCE_PREVIEW[1:] not in status or SOURCE_PREVIEW_CODE not in status:
                errors.append(
                    f"docs/current-version.zh-CN.md 状态段未明确区分未发布源码候选 {SOURCE_PREVIEW[1:]} / {SOURCE_PREVIEW_CODE}"
                )

        if "当前源码基线" in table:
            errors.append(
                "docs/current-version.zh-CN.md 仍把发布 tag 提交写成「当前源码基线」；"
            "发布后的文档同步会移动 main HEAD，只能记为固定发布基线"
        )

    # 3b. 已被取代的预览不得在当前区留下 Release / 下载链接（历史归档段落除外）。
    stale_link = re.compile(rf"releases/(?:tag|download)/{re.escape(ARCHIVED_PREVIEW)}(?![0-9])")
    if stale_link.search(readme):
        errors.append(f"README.md 仍链接已被取代的预览 {ARCHIVED_PREVIEW}")
    if stale_link.search(table):
        errors.append(f"docs/current-version.zh-CN.md 当前区仍链接已被取代的预览 {ARCHIVED_PREVIEW}")

    # 4. 发布清单：标题与首段指向本次正式版与两阶段流程。
    if not checklist.lstrip().startswith(f"# {STABLE_TAG} 正式版"):
        errors.append(f"docs/release-checklist.zh-CN.md 标题未对齐当前正式版 {STABLE_TAG}")
    lead = "\n".join(checklist.splitlines()[:6])
    if "正式版" not in lead:
        errors.append("docs/release-checklist.zh-CN.md 首段未声明正式版")
    if "两阶段" not in lead:
        errors.append("docs/release-checklist.zh-CN.md 首段未声明两阶段发布流程")
    if "未发布候选" in lead:
        errors.append("docs/release-checklist.zh-CN.md 首段仍写「未发布候选」")
    checklist_head = "\n".join(checklist.splitlines()[:26])
    if SOURCE_PREVIEW[1:] not in checklist_head or SOURCE_PREVIEW_CODE not in checklist_head:
        errors.append(
            f"docs/release-checklist.zh-CN.md 当前元数据未对齐源码预览 {SOURCE_PREVIEW[1:]} / {SOURCE_PREVIEW_CODE}"
        )
    for key, expected in (("PRE_VERSION_NAME", SOURCE_PREVIEW[1:]), ("PRE_VERSION_CODE", SOURCE_PREVIEW_CODE)):
        row = next((line for line in checklist_head.splitlines() if line.startswith(f"| `{key}` |")), None)
        cells = row.split("|") if row else []
        actual = cells[2].strip().strip("`") if len(cells) >= 3 else None
        if actual != expected:
            errors.append(
                f"docs/release-checklist.zh-CN.md {key} 应为 {expected}，实际 {actual!r}"
            )

    # 5. 发行说明：当前区段跟随源码预览并如实标记发布状态；归档预览保留。
    for name, text in (("PREVIEW_NOTES.md", notes), ("docs/release-notes-next.zh-CN.md", next_notes)):
        section = current_section(text)
        title = section.splitlines()[0] if section.splitlines() else ""
        if not title.startswith(f"# {SOURCE_PREVIEW}"):
            errors.append(f"{name} 标题未对齐源码预览 {SOURCE_PREVIEW}")
        if "稳定性预览版" not in section:
            errors.append(f"{name} 当前区段未声明「稳定性预览版」")
        if SOURCE_PREVIEW == PUBLISHED_PREVIEW and (
            "未发布的稳定性预览版候选" in section or title.endswith("（候选）")
        ):
            errors.append(f"{name} 当前区段仍把已发布版本写成「未发布候选」")
        if SOURCE_PREVIEW != PUBLISHED_PREVIEW and "未发布的稳定性预览版候选" not in section:
            errors.append(f"{name} 当前源码候选必须明确标为「未发布候选」")
        if "已发布说明" not in text or ARCHIVED_PREVIEW not in text:
            errors.append(f"{name} 缺少 {ARCHIVED_PREVIEW} 已发布说明的历史归档段落")

    # 6. CHANGELOG：正式版本版、最近已发布预览与归档预览分别记账。
    # 早期用 40 / 60 / 90 行窗口截取「最近记录区」，每发一版都会在顶部插条，窗口被迫一再加宽
    # （preview.2 升版后正式版条目到第 56 行；preview.4 发布同步越过 60；放宽到 90 后，preview.5
    # 回填又把正式版条目推到第 86 行，合成候选树再插一条就越过窗口）。改为按
    # `## wanBox 3.0.x 发布记录` 整段判定：断言语义不变（正式版、已发布预览、归档预览都必须在
    # 当前大版本的记录区内），但不再随预览条目累积而失效。段落缺失时退化为整篇文本，由下方断言报错。
    section = re.search(r"^## wanBox 3\.0\.x 发布记录\s*$(.*?)(?=^## |\Z)", changelog, re.MULTILINE | re.DOTALL)
    changelog_head = section.group(1) if section else changelog
    if f"### {STABLE_TAG}（正式版）" not in changelog_head:
        errors.append(f"CHANGELOG.md 缺少 {STABLE_TAG}（正式版）条目")
    if PUBLISHED_PREVIEW not in changelog_head:
        errors.append(f"CHANGELOG.md 缺少已发布的 {PUBLISHED_PREVIEW} 记录")
    if ARCHIVED_PREVIEW not in changelog_head:
        errors.append(f"CHANGELOG.md 缺少归档预览 {ARCHIVED_PREVIEW} 记录")
    if "（未发布候选，未发布）" in changelog_head:
        errors.append("CHANGELOG.md 仍把本版标题写成未发布候选")

    # 7. 内核口径：已发布版本写已发布内核；主线内核领先时，当前区还须点名主线 / 下一预览内核。
    mainline_core = props.get("SINGBOX_VERSION")
    if f"SINGBOX_VERSION={PUBLISHED_SINGBOX_VERSION}" not in table:
        errors.append(
            f"docs/current-version.zh-CN.md 当前区未写明已发布版本的 SINGBOX_VERSION={PUBLISHED_SINGBOX_VERSION}"
        )
    core_targets = (
        ("README.md", readme),
        ("docs/current-version.zh-CN.md", table),
        ("docs/release-checklist.zh-CN.md", checklist_head),
    )
    # 发行说明的内核口径另由 7b 断言（必须写明 nb4a.properties 的构建内核）。
    for name, text in core_targets:
        if PUBLISHED_SINGBOX_VERSION not in text:
            errors.append(f"{name} 当前区未写明已发布版本内核 {PUBLISHED_SINGBOX_VERSION}")
        if mainline_core and mainline_core != PUBLISHED_SINGBOX_VERSION and mainline_core not in text:
            errors.append(f"{name} 当前区未标注主线 / 下一预览内核 {mainline_core}")

    # 7b. 复审 #3：内核版本一致性。nb4a.properties 的 SINGBOX_VERSION 是构建实际使用的内核：
    #   · 源码预览线已发布（SOURCE == PUBLISHED）时，它必须等于 PUBLISHED_SINGBOX_VERSION；
    #   · 两份发行说明（驱动 GitHub Release 正文）的当前区段必须写明该内核。
    # 防止「说明写 beta.6、二进制还是 beta.5」或检查器常量与构建漂移而检查仍通过。
    if not mainline_core:
        errors.append("nb4a.properties 缺少 SINGBOX_VERSION（内核版本）")
    else:
        if SOURCE_PREVIEW == PUBLISHED_PREVIEW and mainline_core != PUBLISHED_SINGBOX_VERSION:
            errors.append(
                f"nb4a.properties 内核 SINGBOX_VERSION={mainline_core} 与已发布预览 {PUBLISHED_PREVIEW} 的内核 "
                f"{PUBLISHED_SINGBOX_VERSION} 不一致（源码预览线与已发布预览相同时必须一致）"
            )
        for name, text in (("PREVIEW_NOTES.md", notes), ("docs/release-notes-next.zh-CN.md", next_notes)):
            if mainline_core not in current_section(text):
                errors.append(f"{name} 当前区段未写明构建内核 {mainline_core}（nb4a.properties SINGBOX_VERSION）")

    # 7c. 复审 #3：已发布版本码地板只能引用仍存续的 Release；预览条目跟随最近已发布预览。
    try:
        floor_preview = floor["published"]["preview"]
        floor_formal = floor["published"]["formal"]
    except (KeyError, TypeError):
        errors.append("tools/published_version_floor.json 缺少 published.formal / published.preview")
    else:
        # 只要求引用仍存续的 Release：发布回填（文档）与地板回填可分步合入，
        # 被取代但尚未清理的 ARCHIVED_PREVIEW 仍属存续集合。
        live = live_release_tags()
        for label, entry in (("formal", floor_formal), ("preview", floor_preview)):
            if entry.get("tag") not in live:
                errors.append(
                    f"tools/published_version_floor.json {label} 引用已不存在的 Release {entry.get('tag')}"
                )
        if floor_preview.get("tag") == PUBLISHED_PREVIEW and floor_preview.get("commit") != PUBLISHED_PREVIEW_COMMIT:
            errors.append(
                f"tools/published_version_floor.json preview {PUBLISHED_PREVIEW} 的 commit 应为 {PUBLISHED_PREVIEW_COMMIT}"
            )

    # 5b. F3：只允许链接到当前仍存在的 Release；其他版本只能纯文字。
    allowed_tags = live_release_tags()
    for name, text in (
        ("README.md", readme),
        ("docs/current-version.zh-CN.md", read(root, "current")),
        ("docs/release-checklist.zh-CN.md", read(root, "checklist")),
        ("PREVIEW_NOTES.md", notes),
        ("docs/release-notes-next.zh-CN.md", next_notes),
        ("CHANGELOG.md", changelog),
    ):
        for lineno, line in enumerate(text.splitlines(), 1):
            if OWN_REPO not in line:
                continue
            for tag in RELEASE_LINK.findall(line):
                if tag in allowed_tags:
                    continue
                errors.append(
                    f"{name}:{lineno} 链接到已不存在的 Release {tag}；"
                    f"历史区只能纯文字并注明「{CLEANED_NOTE}」"
                )

    # 5c. F2：升版时历史区必须补上「上一已发布预览」的归档段落。
    # #158 升版到 preview.4 时漏了 preview.3 的归档，本规则让同类遗漏在检查阶段就失败。
    # 锚点必须区分两种状态，不能只锚 PUBLISHED_PREVIEW 或只锚 SOURCE_PREVIEW：
    #   · 源码线领先于已发布预览（存在未发布候选）→ 当前区讲的是候选，
    #     历史区必须归档「最近已发布预览」PUBLISHED_PREVIEW。#158 漏的正是这一段。
    #   · 源码线已发布（SOURCE == PUBLISHED）→ 当前区就是已发布版，
    #     历史区必须归档刚被取代的 ARCHIVED_PREVIEW。
    # 只锚 previous_published_preview(SOURCE_PREVIEW) 会在合成候选树上要求归档
    # 一个从未存在过的版本；只锚 ARCHIVED_PREVIEW 则抓不到 #158 那次遗漏。
    if SOURCE_PREVIEW != PUBLISHED_PREVIEW:
        required_archive = PUBLISHED_PREVIEW
    else:
        required_archive = ARCHIVED_PREVIEW
    for name, text in (("PREVIEW_NOTES.md", notes), ("docs/release-notes-next.zh-CN.md", next_notes)):
        history = text[text.find(HISTORY_MARKER):] if HISTORY_MARKER in text else ""
        if f"{required_archive} 已发布说明" not in history:
            errors.append(
                f"{name} 历史归档区缺少上一已发布预览 {required_archive} 的归档段落"
            )

    return errors


def main() -> int:
    errors = failures()
    if errors:
        print("当前版本文档一致性检查失败：")
        for item in errors:
            print(f"  - {item}")
        return 1
    print("当前版本文档一致性检查通过（离线，未访问网络）")
    return 0


if __name__ == "__main__":
    sys.exit(main())
