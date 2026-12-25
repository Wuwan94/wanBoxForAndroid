# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""wanBox 版本码的唯一判定规则。

正式线与预览线共用 `APK versionCode = 元数据版本码 × 5 + 预览序号`；正式版加 0，
预览版从 `-preview.N` 读取 N（1 到 9）。把规则做成纯函数，避免渠道漂移。

本文件是规则的唯一来源。Gradle 构建实际执行的是 buildSrc 中 Helpers.kt 的
Kotlin 复刻（构建期不能依赖 Python 解释器），`check_kotlin_rule` 与
`--check-kotlin` 负责校验复刻的乘数与预览序号范围同本规则一致：任一边改动
而另一边未同步时校验直接失败，不允许静默打出错误的 versionCode。
App 侧还有第三份复刻：更新检查解析 Release tag 用的 UpdateRelease.kt
`TAG_REGEX`。构建期向量校验管不到它，由 `check_app_tag_rule` 与
`--check-app-tag` 守卫其预览序号范围，锚点丢失同样判失败。

CLI:
    python3 tools/version_code.py --properties nb4a.properties --channel formal
    python3 tools/version_code.py --properties nb4a.properties --channel formal \
        --baseline-apk-code 10050 --baseline-module-code 2010 --enforce
    python3 tools/version_code.py --properties nb4a.properties --channel formal \
        --published-floor tools/published_version_floor.json
    python3 tools/version_code.py --check-kotlin
    python3 tools/version_code.py --check-app-tag
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Mapping

APK_MULTIPLIER = 5
MAX_ANDROID_VERSION_CODE = 2147483647
PREVIEW_SUFFIX = re.compile(r"-preview\.([1-9])$")
VALID_CODE = re.compile(r"^[1-9][0-9]{0,9}$")
VALID_CHANNELS = ("formal", "preview")


class VersionError(ValueError):
    """版本元数据不合法或升级方向不成立。"""


def parse_properties(text: str) -> dict[str, str]:
    """解析 .properties；拒绝重复键与没有等号的行。"""
    values: dict[str, str] = {}
    for lineno, raw in enumerate(text.splitlines(), 1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        key, sep, value = line.partition("=")
        if not sep:
            raise VersionError(f"第 {lineno} 行缺少 '=': {line!r}")
        key = key.strip()
        if not key:
            raise VersionError(f"第 {lineno} 行键为空")
        if key in values:
            raise VersionError(f"重复键: {key}")
        values[key] = value.strip()
    return values


def parse_code(raw: str | int, field: str = "code") -> int:
    """元数据版本码必须是正整数，且 ×5 后仍在 Android int 范围内。"""
    text = str(raw).strip()
    if not VALID_CODE.fullmatch(text):
        raise VersionError(f"{field} 必须是正整数且不以 0 开头: {text!r}")
    code = int(text)
    if code * APK_MULTIPLIER + 9 > MAX_ANDROID_VERSION_CODE:
        raise VersionError(f"{field} × {APK_MULTIPLIER} + 9 超出 Android versionCode 上限")
    return code


def apk_version_code(metadata_code: int, version_name: str = "") -> int:
    """元数据版本码和预览序号 → APK versionCode。"""
    code = parse_code(metadata_code)
    preview = PREVIEW_SUFFIX.search(version_name)
    if "-preview" in version_name and preview is None:
        raise VersionError("预览版本名必须以 -preview.1 到 -preview.9 结尾")
    result = code * APK_MULTIPLIER + (int(preview.group(1)) if preview else 0)
    if result > MAX_ANDROID_VERSION_CODE:
        raise VersionError("APK versionCode 超出 Android 上限")
    return result


def check_kotlin_rule(helpers_text: str) -> list[str]:
    """校验 buildSrc Helpers.kt 的 Kotlin 复刻与本规则一致，返回不一致原因。

    只锚定复刻的两个规则要素：预览序号范围与乘数。锚点找不到同样判失败——
    复刻被改名或改写时必须先更新这里的校验，而不是绕过校验继续出包。
    """
    reasons: list[str] = []
    suffix = re.search(r'Regex\("-preview\\\\\.\(\[(\d+)-(\d+)\]\)\$"\)', helpers_text)
    expected = re.search(r"\[(\d+)-(\d+)\]", PREVIEW_SUFFIX.pattern)
    if suffix is None or expected is None:
        reasons.append("无法在 Helpers.kt 中定位 PREVIEW_VERSION_SUFFIX 正则，Kotlin 复刻可能已改名或改写")
    elif suffix.groups() != expected.groups():
        reasons.append(
            f"Kotlin 预览序号范围 [{suffix.group(1)}-{suffix.group(2)}] "
            f"与规则 [{expected.group(1)}-{expected.group(2)}] 不一致"
        )
    function = helpers_text.find("fun apkVersionCode")
    multiplier = (
        re.search(r"return code \* (\d+)", helpers_text[function:]) if function >= 0 else None
    )
    if multiplier is None:
        reasons.append("无法在 Helpers.kt 中定位 apkVersionCode 的乘法公式，Kotlin 复刻可能已改名或改写")
    elif int(multiplier.group(1)) != APK_MULTIPLIER:
        reasons.append(
            f"Kotlin 乘数 {multiplier.group(1)} 与规则 APK_MULTIPLIER={APK_MULTIPLIER} 不一致"
        )
    return reasons


def check_app_tag_rule(update_release_text: str) -> list[str]:
    """校验 UpdateRelease.kt 的 TAG_REGEX 与本规则的预览序号范围一致。

    TAG_REGEX 是版本规则在 App 侧的第三份复刻（更新检查靠它解析 Release tag），
    与 Helpers.kt 一样只锚定预览序号范围这一规则要素。锚点找不到同样判失败——
    复刻被改名或改写时必须先更新这里的校验，而不是绕过校验继续发版。
    """
    reasons: list[str] = []
    anchor = re.search(r'TAG_REGEX\s*=\s*Regex\("([^"]*)"\)', update_release_text)
    if anchor is None:
        reasons.append("无法在 UpdateRelease.kt 中定位 TAG_REGEX，App 侧复刻可能已改名或改写")
        return reasons
    suffix = re.search(r"-preview\\\\\.\(\[(\d+)-(\d+)\]\)", anchor.group(1))
    expected = re.search(r"\[(\d+)-(\d+)\]", PREVIEW_SUFFIX.pattern)
    if suffix is None or expected is None:
        reasons.append("无法在 UpdateRelease.kt 的 TAG_REGEX 中定位预览序号范围，App 侧复刻可能已改写")
    elif suffix.groups() != expected.groups():
        reasons.append(
            f"UpdateRelease 预览序号范围 [{suffix.group(1)}-{suffix.group(2)}] "
            f"与规则 [{expected.group(1)}-{expected.group(2)}] 不一致"
        )
    return reasons


def resolve(properties: Mapping[str, str], channel: str) -> dict[str, object]:
    """按渠道给出 versionName / 元数据码 / APK 码 / 模块码。"""
    if channel not in VALID_CHANNELS:
        raise VersionError(f"未知渠道: {channel!r}（可选 formal / preview）")
    prefix = "" if channel == "formal" else "PRE_"
    name = properties.get(f"{prefix}VERSION_NAME", "").strip()
    raw_code = properties.get(f"{prefix}VERSION_CODE", "").strip()
    if not name:
        raise VersionError(f"缺少 {prefix}VERSION_NAME")
    if not raw_code:
        raise VersionError(f"缺少 {prefix}VERSION_CODE")
    code = parse_code(raw_code, f"{prefix}VERSION_CODE")
    return {
        "channel": channel,
        "version_name": name,
        "metadata_code": code,
        "apk_version_code": apk_version_code(code, name),
        "module_version_code": code,
    }


VERSION_JSON_NAME = "version.json"


def version_info(resolved: Mapping[str, object]) -> dict[str, object]:
    """Release 资产 version.json 的内容：App 更新检查用它比较已安装码与候选码。"""
    return {
        "schema_version": 1,
        "tag": f"v{resolved['version_name']}",
        "channel": resolved["channel"],
        "version_name": resolved["version_name"],
        "apk_version_code": int(resolved["apk_version_code"]),
        "module_version_code": int(resolved["module_version_code"]),
    }


def check_upgrade(
    formal_apk_code: int,
    formal_module_code: int,
    baseline_apk_code: int,
    baseline_module_code: int,
) -> dict[str, object]:
    """覆盖升级的静态前提：APK 与模块版本码都必须严格大于已安装基线。

    注意：这只证明 Android 不会因为降级拒绝安装，**不证明**数据保留、
    Root 模块状态或 TUN 重启正常；后者必须真机验证。
    """
    reasons: list[str] = []
    if formal_apk_code <= baseline_apk_code:
        reasons.append(
            f"APK versionCode {formal_apk_code} 未严格大于基线 {baseline_apk_code}"
        )
    if formal_module_code <= baseline_module_code:
        reasons.append(
            f"模块 versionCode {formal_module_code} 未严格大于基线 {baseline_module_code}"
        )
    return {"ok": not reasons, "reasons": reasons}


def load_published_floor(path: str | Path) -> dict[str, object]:
    """读取已发布版本码地板，返回两条线合并后的最高 APK 码与模块码。

    每一条已发布记录都按本规则复核：`apk_version_code` 必须等于
    `apk_version_code(module_version_code, version_name)`，手抄错一位就直接失败。
    """
    try:
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        published = data["published"]
        entries = [published[channel] for channel in VALID_CHANNELS]
    except (OSError, ValueError, KeyError, TypeError) as exc:
        raise VersionError(f"已发布版本码地板无法读取: {exc}") from exc
    for channel, entry in zip(VALID_CHANNELS, entries):
        name = str(entry.get("version_name", ""))
        if entry.get("tag") != f"v{name}":
            raise VersionError(f"地板 {channel} 的 tag 与 version_name 不一致")
        if (channel == "preview") != ("-preview" in name):
            raise VersionError(f"地板 {channel} 的版本名渠道不符: {name!r}")
        module = parse_code(entry.get("module_version_code", ""), f"地板 {channel} 模块码")
        if apk_version_code(module, name) != entry.get("apk_version_code"):
            raise VersionError(
                f"地板 {channel} 的 APK 码 {entry.get('apk_version_code')} 与规则 "
                f"{apk_version_code(module, name)} 不一致"
            )
    return {
        "apk_version_code": max(int(e["apk_version_code"]) for e in entries),
        "module_version_code": max(int(e["module_version_code"]) for e in entries),
        "published": {c: dict(e) for c, e in zip(VALID_CHANNELS, entries)},
    }


def check_published_floor(resolved: Mapping[str, object], floor: Mapping[str, object]) -> dict[str, object]:
    """候选 APK 码必须严格大于已发布最高 APK 码（正式线与预览线合并取最高）。

    模块码：正式与预览候选都必须严格大于已发布最高模块码（自 3.0.22-preview.9 /
    2053 起；此前预览线多个序号共用 PRE_VERSION_CODE，导致换核后模块码重复）。
    """
    reasons: list[str] = []
    apk = int(resolved["apk_version_code"])
    module = int(resolved["module_version_code"])
    floor_apk = int(floor["apk_version_code"])
    floor_module = int(floor["module_version_code"])
    if apk <= floor_apk:
        reasons.append(f"APK versionCode {apk} 未严格大于已发布最高码 {floor_apk}")
    # 两条线都要求模块码严格递增：preview.8 曾在换核（beta.5/Go 1.27.5）后仍复用
    # preview.6 的 2052，模块内容已变而版本码重复，无人察觉。自 2053 起预览线也不得复用。
    if module <= floor_module:
        reasons.append(
            f"模块 versionCode {module} 未严格大于已发布最高模块码 {floor_module}"
            "（模块内容每次发布都会变化，版本码不得复用）"
        )
    return {"ok": not reasons, "reasons": reasons, "floor_apk": floor_apk, "floor_module": floor_module}


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--properties", default="nb4a.properties")
    parser.add_argument("--channel", choices=VALID_CHANNELS, default="formal")
    parser.add_argument("--baseline-apk-code", type=int)
    parser.add_argument("--baseline-module-code", type=int)
    parser.add_argument(
        "--enforce", action="store_true", help="校验升级方向，失败时非零退出"
    )
    parser.add_argument(
        "--published-floor",
        metavar="FLOOR_JSON",
        help="已发布版本码地板（tools/published_version_floor.json）；候选不严格高于时非零退出",
    )
    parser.add_argument(
        "--version-json",
        metavar="OUT",
        help="把该渠道的 version.json（tag / APK 码 / 模块码）写到 OUT，供 Release 上传",
    )
    parser.add_argument("--json", action="store_true", help="只输出 JSON")
    parser.add_argument(
        "--check-kotlin",
        nargs="?",
        const="buildSrc/src/main/kotlin/Helpers.kt",
        metavar="HELPERS_KT",
        help="校验 buildSrc 的 Kotlin 版本码复刻与本规则一致，不一致时非零退出",
    )
    parser.add_argument(
        "--check-app-tag",
        nargs="?",
        const="app/src/main/java/io/nekohasekai/sagernet/utils/UpdateRelease.kt",
        metavar="UPDATE_RELEASE_KT",
        help="校验 UpdateRelease.kt 的 TAG_REGEX 预览序号范围与本规则一致，不一致时非零退出",
    )
    args = parser.parse_args(argv)

    # 两个漂移检查可同时给出：必须都执行，不能前一个通过就提前返回而跳过后一个。
    # 退出码取最严重者：读文件失败 2 > 规则不一致 1 > 通过 0。
    checks = []
    if args.check_kotlin is not None:
        checks.append((args.check_kotlin, check_kotlin_rule, "Kotlin apkVersionCode 与本规则一致"))
    if args.check_app_tag is not None:
        checks.append((args.check_app_tag, check_app_tag_rule, "UpdateRelease TAG_REGEX 与本规则一致"))
    if checks:
        status = 0
        for path, rule, ok_message in checks:
            try:
                text = Path(path).read_text(encoding="utf-8")
            except OSError as exc:
                print(f"version_code: {exc}", file=sys.stderr)
                status = max(status, 2)
                continue
            reasons = rule(text)
            if reasons:
                for reason in reasons:
                    print(f"version_code: {reason}", file=sys.stderr)
                status = max(status, 1)
            else:
                print(ok_message)
        return status

    try:
        text = Path(args.properties).read_text(encoding="utf-8")
        resolved = resolve(parse_properties(text), args.channel)
        if args.enforce:
            if args.baseline_apk_code is None or args.baseline_module_code is None:
                raise VersionError("--enforce 需要同时给出两个基线版本码")
            verdict = check_upgrade(
                int(resolved["apk_version_code"]),
                int(resolved["module_version_code"]),
                args.baseline_apk_code,
                args.baseline_module_code,
            )
            resolved["upgrade"] = verdict
        if args.version_json is not None:
            Path(args.version_json).write_text(
                json.dumps(version_info(resolved), ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
        if args.published_floor is not None:
            resolved["published_floor"] = check_published_floor(
                resolved, load_published_floor(args.published_floor)
            )
    except (OSError, VersionError) as exc:
        print(f"version_code: {exc}", file=sys.stderr)
        return 2

    if args.json:
        print(json.dumps(resolved, ensure_ascii=False, indent=2))
    else:
        print(f"channel              : {resolved['channel']}")
        print(f"versionName          : {resolved['version_name']}")
        print(f"metadata versionCode : {resolved['metadata_code']}")
        print(f"APK versionCode      : {resolved['apk_version_code']}")
        print(f"module versionCode   : {resolved['module_version_code']}")
        if "upgrade" in resolved:
            verdict = resolved["upgrade"]
            print(f"upgrade feasible     : {verdict['ok']}")
            for reason in verdict["reasons"]:
                print(f"  - {reason}")
        if "published_floor" in resolved:
            verdict = resolved["published_floor"]
            print(f"above published floor: {verdict['ok']} (APK > {verdict['floor_apk']})")
            for reason in verdict["reasons"]:
                print(f"  - {reason}")

    if args.enforce and not resolved["upgrade"]["ok"]:
        return 1
    if "published_floor" in resolved and not resolved["published_floor"]["ok"]:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
