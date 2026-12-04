"""Keep the release APK's three explicitly requested signature schemes."""
import re
import unittest
from pathlib import Path

HELPERS = Path(__file__).resolve().parents[1] / 'buildSrc/src/main/kotlin/Helpers.kt'
RELEASE_BLOCK = re.compile(r'(?ms)^\s*create\("release"\) \{(.*?)^\s*\}')
SCHEMES = ('V1', 'V2', 'V3')


def strip_comments(block: str) -> str:
    """去掉块注释与行尾 // 注释，避免注释里的赋值被当成真实配置。"""
    without_block = re.sub(r'/\*.*?\*/', '', block, flags=re.S)
    return re.sub(r'//[^\n]*', '', without_block)


def final_assignments(block: str) -> dict[str, str]:
    """返回每个 enableVxSigning 的「最后一次」赋值；同块先 true 后 false 时以末值为准。"""
    found: dict[str, str] = {}
    for scheme, value in re.findall(
        r'(?m)^\s*enable(V[123])Signing\s*=\s*(true|false)\s*$', strip_comments(block)
    ):
        found[scheme] = value
    return found


class ReleaseSigningTest(unittest.TestCase):
    def test_release_keystore_enables_v1_v2_and_v3(self):
        match = RELEASE_BLOCK.search(HELPERS.read_text(encoding='utf-8'))
        self.assertIsNotNone(match, 'Missing release signing config')
        assignments = final_assignments(match.group(1))
        for scheme in SCHEMES:
            with self.subTest(scheme=scheme):
                self.assertEqual(
                    'true', assignments.get(scheme),
                    f'enable{scheme}Signing must be explicitly enabled',
                )

    def test_later_false_assignment_overrides_earlier_true(self):
        block = """
            enableV1Signing = true
            enableV2Signing = true
            enableV2Signing = false
            enableV3Signing = true
        """
        self.assertEqual(
            {'V1': 'true', 'V2': 'false', 'V3': 'true'}, final_assignments(block)
        )

    def test_commented_out_assignments_are_ignored(self):
        block = """
            enableV1Signing = true
            // enableV2Signing = true
            /* enableV3Signing = true */
            enableV2Signing = false
        """
        assignments = final_assignments(block)
        self.assertEqual('false', assignments['V2'])
        self.assertNotIn('V3', assignments)

    def test_trailing_line_comment_does_not_hide_a_true_assignment(self):
        block = """
            enableV1Signing = true // keep v1 for older installers
            enableV2Signing = true
            enableV3Signing = true // v3 for rotation
        """
        self.assertEqual(
            {'V1': 'true', 'V2': 'true', 'V3': 'true'}, final_assignments(block)
        )

    def test_missing_scheme_is_reported(self):
        block = """
            enableV1Signing = true
            enableV2Signing = true
        """
        self.assertNotIn('V3', final_assignments(block))
