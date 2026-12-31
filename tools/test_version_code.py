# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""tools/version_code.py 的规则单测（G5）。

覆盖《02-版本与升级方案》第 2 节的 7 类用例：两条渠道换算、覆盖升级
可行性、同版本拒绝、降级拒绝、模块版本方向、非法值。
"""
import json
import tempfile
import unittest
from pathlib import Path

from version_code import (
    APK_MULTIPLIER,
    VersionError,
    apk_version_code,
    check_app_tag_rule,
    check_kotlin_rule,
    check_published_floor,
    check_upgrade,
    load_published_floor,
    main,
    parse_code,
    parse_properties,
    resolve,
)


BASE = """
# comment
PACKAGE_NAME=com.lit008834.pixel.wanboxforandroid
VERSION_NAME=3.0.10
VERSION_CODE=2011
PRE_VERSION_NAME=3.0.10-preview.3
PRE_VERSION_CODE=2012
"""


class VersionCodeRuleTest(unittest.TestCase):
    def test_1_formal_channel_conversion(self):
        r = resolve(parse_properties(BASE), "formal")
        self.assertEqual("3.0.10", r["version_name"])
        self.assertEqual(2011, r["metadata_code"])
        self.assertEqual(10055, r["apk_version_code"])
        self.assertEqual(2011, r["module_version_code"])

    def test_2_preview_channel_conversion(self):
        r = resolve(parse_properties(BASE), "preview")
        self.assertEqual("3.0.10-preview.3", r["version_name"])
        self.assertEqual(2012, r["metadata_code"])
        self.assertEqual(10063, r["apk_version_code"])
        self.assertEqual(2012, r["module_version_code"])

    def test_3_upgrade_from_preview32_is_feasible(self):
        verdict = check_upgrade(10055, 2011, 10050, 2010)
        self.assertTrue(verdict["ok"], verdict["reasons"])
        self.assertEqual([], verdict["reasons"])

    def test_4_equal_version_is_rejected(self):
        verdict = check_upgrade(10050, 2010, 10050, 2010)
        self.assertFalse(verdict["ok"])
        self.assertEqual(2, len(verdict["reasons"]))

    def test_5_downgrade_is_rejected(self):
        verdict = check_upgrade(1810, 362, 10050, 2010)
        self.assertFalse(verdict["ok"])
        self.assertTrue(any("APK versionCode" in x for x in verdict["reasons"]))
        self.assertTrue(any("模块 versionCode" in x for x in verdict["reasons"]))

    def test_6_module_version_must_not_regress(self):
        # APK 递增但模块仍是旧值，必须整体判失败
        verdict = check_upgrade(10055, 2010, 10050, 2010)
        self.assertFalse(verdict["ok"])
        self.assertTrue(any("模块 versionCode" in x for x in verdict["reasons"]))

    def test_7_invalid_values_are_rejected(self):
        for bad in ("", "abc", "-1", "0", "02011", "4294967296", 3.5):
            with self.subTest(bad=bad):
                with self.assertRaises(VersionError):
                    parse_code(bad)
        with self.assertRaises(VersionError):
            parse_properties("VERSION_NAME=3.0.10\nVERSION_NAME=3.0.9\n")
        with self.assertRaises(VersionError):
            resolve(parse_properties(BASE), "nightly")

    def test_multiplier_is_the_single_rule(self):
        self.assertEqual(5, APK_MULTIPLIER)
        self.assertEqual(10055, apk_version_code(2011, "3.0.10"))
        self.assertEqual(10063, apk_version_code(2012, "3.0.10-preview.3"))
        self.assertEqual(1810, apk_version_code(362))

    def test_formal_upgrade_stays_above_published_preview(self):
        props = parse_properties("""
VERSION_NAME=3.0.11
VERSION_CODE=2015
PRE_VERSION_NAME=3.0.11-preview.1
PRE_VERSION_CODE=2015
""")
        formal = resolve(props, "formal")
        preview = resolve(props, "preview")
        self.assertEqual(10075, formal["apk_version_code"])
        self.assertEqual(10076, preview["apk_version_code"])
        self.assertGreater(formal["apk_version_code"], 10070)
        self.assertGreater(preview["apk_version_code"], 10070)
        props["PRE_VERSION_NAME"] = "3.0.11-preview.2"
        preview_two = resolve(props, "preview")
        self.assertEqual(10077, preview_two["apk_version_code"])

    def test_invalid_preview_suffix_is_rejected(self):
        with self.assertRaises(VersionError):
            apk_version_code(2015, "3.0.11-preview.10")

    def test_current_channels_advance_verified_release_baselines(self):
        root = Path(__file__).resolve().parents[1]
        properties = parse_properties((root / "nb4a.properties").read_text(encoding="utf-8"))
        evidence = json.loads(
            (root / "docs/preview3-version-evidence.json").read_text(encoding="utf-8")
        )
        for channel in ("formal", "preview"):
            with self.subTest(channel=channel):
                candidate = resolve(properties, channel)
                baseline = evidence["baselines"][channel]
                verdict = check_upgrade(
                    candidate["apk_version_code"],
                    candidate["module_version_code"],
                    baseline["apk_version_code"],
                    baseline["module_version_code"],
                )
                self.assertTrue(verdict["ok"], verdict["reasons"])

    def test_formal_channel_also_advances_verified_preview(self):
        root = Path(__file__).resolve().parents[1]
        formal = resolve(
            parse_properties((root / "nb4a.properties").read_text(encoding="utf-8")), "formal"
        )
        baseline = json.loads(
            (root / "docs/preview3-version-evidence.json").read_text(encoding="utf-8")
        )["baselines"]["preview"]
        verdict = check_upgrade(
            formal["apk_version_code"],
            formal["module_version_code"],
            baseline["apk_version_code"],
            baseline["module_version_code"],
        )
        self.assertTrue(verdict["ok"], verdict["reasons"])


class KotlinRuleConsistencyTest(unittest.TestCase):
    """构建实际执行的 Helpers.kt 复刻必须与规则一致，漂移要在 CI 直接失败。"""

    HELPERS = (
        Path(__file__).resolve().parents[1]
        / "buildSrc/src/main/kotlin/Helpers.kt"
    )

    def test_repo_helpers_match_the_rule(self):
        helpers = self.HELPERS.read_text(encoding="utf-8")
        self.assertEqual([], check_kotlin_rule(helpers))

    def test_multiplier_drift_is_reported(self):
        text = (
            r'private val PREVIEW_VERSION_SUFFIX = Regex("-preview\\.([1-4])$")'
            "\nfun apkVersionCode(code: Int, versionName: String): Int {\n"
            "    return code * 6 + 0\n}\n"
        )
        reasons = check_kotlin_rule(text)
        self.assertTrue(any("乘数" in reason for reason in reasons), reasons)

    def test_suffix_range_drift_is_reported(self):
        text = (
            r'private val PREVIEW_VERSION_SUFFIX = Regex("-preview\\.([0-9])$")'
            "\nfun apkVersionCode(code: Int, versionName: String): Int {\n"
            "    return code * 5 + 0\n}\n"
        )
        reasons = check_kotlin_rule(text)
        self.assertTrue(any("预览序号范围" in reason for reason in reasons), reasons)

    def test_missing_kotlin_rule_is_reported(self):
        self.assertEqual(2, len(check_kotlin_rule("fun unrelated() = 1")))

    def test_cli_check_kotlin_exit_codes(self):
        self.assertEqual(0, main(["--check-kotlin", str(self.HELPERS)]))
        with tempfile.TemporaryDirectory() as tmp:
            drifted = Path(tmp) / "Helpers.kt"
            drifted.write_text(
                self.HELPERS.read_text(encoding="utf-8").replace("code * 5", "code * 6"),
                encoding="utf-8",
            )
            self.assertEqual(1, main(["--check-kotlin", str(drifted)]))


class AppTagRuleConsistencyTest(unittest.TestCase):
    """App 侧第三份复刻 UpdateRelease.TAG_REGEX 必须与规则一致，漂移要在 CI 直接失败。"""

    UPDATE_RELEASE = (
        Path(__file__).resolve().parents[1]
        / "app/src/main/java/io/nekohasekai/sagernet/utils/UpdateRelease.kt"
    )

    def test_repo_update_release_matches_the_rule(self):
        text = self.UPDATE_RELEASE.read_text(encoding="utf-8")
        self.assertEqual([], check_app_tag_rule(text))

    def test_app_tag_range_drift_is_reported(self):
        text = (
            r'private val TAG_REGEX = Regex("^v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})'
            r'(?:-preview\\.([0-9]))?$")'
        )
        reasons = check_app_tag_rule(text)
        self.assertTrue(any("预览序号范围" in reason for reason in reasons), reasons)

    def test_missing_app_tag_rule_is_reported(self):
        self.assertEqual(1, len(check_app_tag_rule("object Unrelated {}")))

    def test_cli_check_app_tag_exit_codes(self):
        self.assertEqual(0, main(["--check-app-tag", str(self.UPDATE_RELEASE)]))
        with tempfile.TemporaryDirectory() as tmp:
            drifted = Path(tmp) / "UpdateRelease.kt"
            drifted.write_text(
                self.UPDATE_RELEASE.read_text(encoding="utf-8").replace("([1-9])", "([0-9])"),
                encoding="utf-8",
            )
            self.assertEqual(1, main(["--check-app-tag", str(drifted)]))


class CombinedChecksTest(unittest.TestCase):
    """--check-kotlin 与 --check-app-tag 同时给出时两个检查都必须执行，退出码取汇总。"""

    ROOT = Path(__file__).resolve().parents[1]
    HELPERS = ROOT / "buildSrc/src/main/kotlin/Helpers.kt"
    UPDATE_RELEASE = ROOT / "app/src/main/java/io/nekohasekai/sagernet/utils/UpdateRelease.kt"

    def test_bad_update_release_with_both_switches_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            drifted = Path(tmp) / "UpdateRelease.kt"
            drifted.write_text(
                self.UPDATE_RELEASE.read_text(encoding="utf-8").replace("([1-9])", "([0-9])"),
                encoding="utf-8",
            )
            self.assertEqual(
                1,
                main(["--check-kotlin", str(self.HELPERS), "--check-app-tag", str(drifted)]),
            )

    def test_bad_helpers_with_both_switches_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            drifted = Path(tmp) / "Helpers.kt"
            drifted.write_text(
                self.HELPERS.read_text(encoding="utf-8").replace("code * 5", "code * 6"),
                encoding="utf-8",
            )
            self.assertEqual(
                1,
                main(["--check-kotlin", str(drifted), "--check-app-tag", str(self.UPDATE_RELEASE)]),
            )

    def test_missing_file_wins_over_success(self):
        self.assertEqual(
            2,
            main(["--check-kotlin", str(self.HELPERS), "--check-app-tag", "/nonexistent/UpdateRelease.kt"]),
        )

    def test_both_good_files_pass(self):
        self.assertEqual(
            0,
            main(["--check-kotlin", str(self.HELPERS), "--check-app-tag", str(self.UPDATE_RELEASE)]),
        )

    def test_default_paths_with_both_switches_pass(self):
        import os
        cwd = os.getcwd()
        os.chdir(self.ROOT)
        try:
            self.assertEqual(0, main(["--check-kotlin", "--check-app-tag"]))
        finally:
            os.chdir(cwd)


class PublishedFloorTest(unittest.TestCase):
    """候选版本码必须严格大于已发布的最高 APK 码（正式与预览两条线合并取最高）。

    地板数值来自 GitHub Release 页实测：v3.0.22 = 10275 / 2055，
    v3.0.23-preview.6 = 10311 / 2061（preview.6 的 APK 码为 2061 × 5 + 6）。
    """

    ROOT = Path(__file__).resolve().parents[1]
    FLOOR = ROOT / "tools/published_version_floor.json"

    def _props(self, formal_code, pre_code=2053, pre_name="3.0.22-preview.3", formal_name="3.0.21"):
        return parse_properties(
            f"VERSION_NAME={formal_name}\nVERSION_CODE={formal_code}\n"
            f"PRE_VERSION_NAME={pre_name}\nPRE_VERSION_CODE={pre_code}\n"
        )

    def _cli(self, props_text, channel):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "nb4a.properties"
            path.write_text(props_text, encoding="utf-8")
            return main([
                "--properties", str(path), "--channel", channel,
                "--published-floor", str(self.FLOOR),
            ])

    def test_floor_file_records_published_releases(self):
        floor = json.loads(self.FLOOR.read_text(encoding="utf-8"))
        published = floor["published"]
        self.assertEqual("v3.0.22", published["formal"]["tag"])
        self.assertEqual(10275, published["formal"]["apk_version_code"])
        self.assertEqual(2055, published["formal"]["module_version_code"])
        self.assertEqual("v3.0.23-preview.6", published["preview"]["tag"])
        self.assertEqual("3a6294d928719f91f0e175b798f8884368be4b1c", published["preview"]["commit"])
        self.assertEqual(10311, published["preview"]["apk_version_code"])
        self.assertEqual(2061, published["preview"]["module_version_code"])

    def test_loaded_floor_is_highest_published(self):
        floor = load_published_floor(self.FLOOR)
        self.assertEqual(10311, floor["apk_version_code"])
        self.assertEqual(2061, floor["module_version_code"])

    def test_floor_entry_inconsistent_with_rule_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            bad = Path(tmp) / "floor.json"
            data = json.loads(self.FLOOR.read_text(encoding="utf-8"))
            data["published"]["preview"]["apk_version_code"] = 10254
            bad.write_text(json.dumps(data), encoding="utf-8")
            with self.assertRaises(VersionError):
                load_published_floor(bad)

    def test_formal_2052_is_rejected(self):
        formal = resolve(self._props(2052), "formal")
        self.assertEqual(10260, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2055_is_rejected_after_release(self):
        # 地板为 v3.0.22（10275 / 2055）：同一版本码不得再次作为候选。
        formal = resolve(self._props(2055), "formal")
        self.assertEqual(10275, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2056_is_rejected_after_preview_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2056 的 APK 10280 与模块码 2056 都不达标。
        formal = resolve(self._props(2056), "formal")
        self.assertEqual(10280, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2057_is_rejected_after_preview2_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2057 的 APK 10285 与模块码 2057 都不达标。
        formal = resolve(self._props(2057), "formal")
        self.assertEqual(10285, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2058_is_rejected_after_preview3_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2058 的 APK 10290 < 10311，且模块码 2058 不大于 2061。
        formal = resolve(self._props(2058), "formal")
        self.assertEqual(10290, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2059_is_rejected_after_preview4_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2059 的 APK 10295 < 10311，且模块码 2059 不大于 2061。
        formal = resolve(self._props(2059), "formal")
        self.assertEqual(10295, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2060_is_rejected_after_preview5_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2060 的 APK 10300 < 10311，且模块码 2060 不大于 2061。
        formal = resolve(self._props(2060), "formal")
        self.assertEqual(10300, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2061_is_rejected_after_preview6_release(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2061 的 APK 10305 < 10311，且模块码 2061 不大于 2061。
        formal = resolve(self._props(2061), "formal")
        self.assertEqual(10305, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2062_is_rejected_apk_below_floor(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：2062 的 APK 10310 < 10311，模块码虽大于 2061 仍不达标。
        formal = resolve(self._props(2062), "formal")
        self.assertEqual(10310, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"], verdict)

    def test_formal_2063_passes(self):
        # 地板为 v3.0.23-preview.6（10311 / 2061）：正式候选须 APK > 10311 且模块码 > 2061。
        formal = resolve(self._props(2063), "formal")
        self.assertEqual(10315, formal["apk_version_code"])
        verdict = check_published_floor(formal, load_published_floor(self.FLOOR))
        self.assertTrue(verdict["ok"], verdict["reasons"])

    def test_cli_formal_2061_and_2062_exit_1_and_2063_exits_0(self):
        base = "VERSION_NAME=3.0.21\nPRE_VERSION_NAME=3.0.23-preview.6\nPRE_VERSION_CODE=2061\n"
        self.assertEqual(1, self._cli(base + "VERSION_CODE=2061\n", "formal"))
        self.assertEqual(1, self._cli(base + "VERSION_CODE=2062\n", "formal"))
        self.assertEqual(0, self._cli(base + "VERSION_CODE=2063\n", "formal"))

    def test_cli_preview_equal_to_published_preview_is_rejected(self):
        # 当前已发布 preview.6（2061 × 5 + 6 = 10311）不能再次作为候选；下一候选 preview.7 / 2062 放行。
        same = "VERSION_NAME=3.0.22\nVERSION_CODE=2055\nPRE_VERSION_NAME=3.0.23-preview.6\nPRE_VERSION_CODE=2061\n"
        self.assertEqual(1, self._cli(same, "preview"))
        nxt = "VERSION_NAME=3.0.22\nVERSION_CODE=2055\nPRE_VERSION_NAME=3.0.23-preview.7\nPRE_VERSION_CODE=2062\n"
        self.assertEqual(0, self._cli(nxt, "preview"))

    def test_preview_reusing_published_module_code_is_rejected(self):
        # 回归：preview.8 换核后仍复用 2052；即使 APK 码更高，模块码相同也必须失败。
        reused = "VERSION_NAME=3.0.19\nVERSION_CODE=2044\nPRE_VERSION_NAME=3.0.22-preview.9\nPRE_VERSION_CODE=2052\n"
        self.assertEqual(1, self._cli(reused, "preview"))
        verdict = check_published_floor(resolve(self._props(2044, pre_code=2052, pre_name="3.0.22-preview.9"), "preview"),
                                        load_published_floor(self.FLOOR))
        self.assertFalse(verdict["ok"])
        self.assertTrue(any("未严格大于已发布最高模块码" in r for r in verdict["reasons"]), verdict)

    def test_preview_candidate_stays_above_formal_candidate(self):
        props = self._props(2053, pre_code=2053, pre_name="3.0.22-preview.1")
        formal = resolve(props, "formal")
        preview = resolve(props, "preview")
        self.assertGreater(formal["apk_version_code"], 10257)
        self.assertGreater(preview["apk_version_code"], formal["apk_version_code"])

    def test_workflows_read_the_floor_file_not_literals(self):
        release = (self.ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        preview = (self.ROOT / ".github/workflows/preview.yml").read_text(encoding="utf-8")
        for name, text in (("release.yml", release), ("preview.yml", preview)):
            with self.subTest(workflow=name):
                self.assertIn("--published-floor tools/published_version_floor.json", text)
        self.assertNotIn("--baseline-apk-code 10065", preview)
        self.assertNotIn("--baseline-apk-code 10077", preview)
        self.assertNotIn('--baseline-apk-code "${{ env.WANBOX_BASELINE_VERSION_CODE }}"', release)
        self.assertNotIn("> 2013", release)


class StaleValueTest(unittest.TestCase):
    """发布入口与注释里的陈旧值必须跟随当前规则与已发布状态。"""

    ROOT = Path(__file__).resolve().parents[1]

    def test_release_default_tag_is_latest_published_formal(self):
        import re
        floor = json.loads((self.ROOT / "tools/published_version_floor.json").read_text(encoding="utf-8"))
        release = (self.ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        default = re.search(r'tag:\n(?:\s+[a-z]+:.*\n)*?\s+default: "([^"]+)"', release)
        self.assertIsNotNone(default)
        self.assertEqual(floor["published"]["formal"]["tag"], default.group(1))

    def test_helpers_comment_describes_preview_range_1_to_9(self):
        helpers = (self.ROOT / "buildSrc/src/main/kotlin/Helpers.kt").read_text(encoding="utf-8")
        self.assertNotIn("×5 + 4", helpers)
        self.assertIn("+ 预览序号 1..9", helpers)


class VersionJsonTest(unittest.TestCase):
    """Release 资产 version.json：App 更新检查据此比较已安装码与候选码。"""

    def test_version_json_for_each_channel(self):
        text = (
            "VERSION_NAME=3.0.21\nVERSION_CODE=2052\n"
            "PRE_VERSION_NAME=3.0.22-preview.1\nPRE_VERSION_CODE=2053\n"
        )
        expected = {
            "formal": {
                "schema_version": 1, "tag": "v3.0.21", "channel": "formal",
                "version_name": "3.0.21", "apk_version_code": 10260, "module_version_code": 2052,
            },
            "preview": {
                "schema_version": 1, "tag": "v3.0.22-preview.1", "channel": "preview",
                "version_name": "3.0.22-preview.1", "apk_version_code": 10266, "module_version_code": 2053,
            },
        }
        with tempfile.TemporaryDirectory() as tmp:
            props = Path(tmp) / "nb4a.properties"
            props.write_text(text, encoding="utf-8")
            for channel, want in expected.items():
                with self.subTest(channel=channel):
                    out = Path(tmp) / f"{channel}.json"
                    self.assertEqual(0, main([
                        "--properties", str(props), "--channel", channel, "--version-json", str(out),
                    ]))
                    self.assertEqual(want, json.loads(out.read_text(encoding="utf-8")))


class VersionJsonWorkflowTest(unittest.TestCase):
    """两条发布流程都必须生成、校验并上传 version.json，且让它进入 SHA256SUMS。"""

    ROOT = Path(__file__).resolve().parents[1]

    def test_release_workflow_uploads_version_json_in_checksums(self):
        release = (self.ROOT / ".github/workflows/release.yml").read_text(encoding="utf-8")
        self.assertIn("--channel formal --version-json apks/version.json", release)
        self.assertIn("'version.json',", release)
        self.assertIn("sha256sum *.apk *.zip version.json > SHA256SUMS", release)
        self.assertNotIn("assert len(actual) == 3", release)

    def test_preview_workflow_generates_and_publishes_version_json(self):
        preview = (self.ROOT / ".github/workflows/preview.yml").read_text(encoding="utf-8")
        generate = preview.index("--channel preview --version-json candidate/version.json")
        validate = preview.index("python3 tools/verify_preview_candidate.py")
        self.assertLess(generate, validate, "version.json 必须在候选校验（生成 SHA256SUMS）之前写入")
        self.assertIn("            candidate/version.json\n", preview)


class SharedVectorTest(unittest.TestCase):
    """Python 规则与 Gradle 实际执行的 Kotlin 复刻共用 tools/version_code_vectors.txt。

    Kotlin 侧在每次 Gradle 配置时用同一份向量校验 apkVersionCode 的真实返回值
    （Helpers.kt verifyVersionCodeRule），这里校验 Python 侧，并锁住 Kotlin 侧确实调用了它。
    """

    ROOT = Path(__file__).resolve().parents[1]
    VECTORS = ROOT / "tools/version_code_vectors.txt"

    def _vectors(self):
        rows = []
        for raw in self.VECTORS.read_text(encoding="utf-8").splitlines():
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            code, name, expected = (part.strip() for part in line.split("|"))
            rows.append((int(code), name, expected))
        return rows

    def test_python_rule_matches_every_vector(self):
        rows = self._vectors()
        self.assertGreaterEqual(len(rows), 10)
        for code, name, expected in rows:
            with self.subTest(code=code, name=name):
                if expected == "reject":
                    with self.assertRaises(VersionError):
                        apk_version_code(code, name)
                else:
                    self.assertEqual(int(expected), apk_version_code(code, name))

    def test_vectors_cover_required_boundaries(self):
        rows = self._vectors()
        names = {name for _, name, _ in rows}
        # 预览序号确实参与计算：同一元数据码的 preview.1 与 preview.4 结果不同。
        same_code = {name: exp for code, name, exp in rows if code == 2020 and exp != "reject"}
        self.assertEqual(3, int(same_code["3.0.12-preview.4"]) - int(same_code["3.0.12-preview.1"]))
        for bad in ("3.0.12-preview.0", "3.0.12-preview.10", "3.0.12-preview", "3.0.12-preview.4-rc"):
            self.assertIn(bad, names)
        self.assertTrue(any(code <= 0 and exp == "reject" for code, _, exp in rows))
        # 溢出边界：最大可用元数据码通过，再加一被拒绝。
        self.assertIn((429496727, "3.0.12-preview.9", "2147483644"), rows)
        self.assertIn((429496728, "3.0.12-preview.4", "reject"), rows)
        self.assertTrue(any("preview" not in name and exp != "reject" for _, name, exp in rows))

    def test_gradle_verifies_kotlin_behaviour_against_vectors(self):
        helpers = (self.ROOT / "buildSrc/src/main/kotlin/Helpers.kt").read_text(encoding="utf-8")
        self.assertIn('rootProject.file("tools/version_code_vectors.txt")', helpers)
        metadata = helpers[helpers.index("fun Project.requireMetadata()"):]
        self.assertIn("verifyVersionCodeRule()", metadata[: metadata.index("return metadata")])


if __name__ == "__main__":
    unittest.main()
