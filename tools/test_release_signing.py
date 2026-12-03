"""Keep the release APK's three explicitly requested signature schemes."""
import re
import unittest
from pathlib import Path


class ReleaseSigningTest(unittest.TestCase):
    def test_release_keystore_enables_v1_v2_and_v3(self):
        helpers = Path(__file__).resolve().parents[1] / 'buildSrc/src/main/kotlin/Helpers.kt'
        release = re.search(r'(?ms)^\s*create\("release"\) \{(.*?)^\s*\}', helpers.read_text())
        self.assertIsNotNone(release, 'Missing release signing config')
        for scheme in ('V1', 'V2', 'V3'):
            with self.subTest(scheme=scheme):
                self.assertRegex(release.group(1), rf'(?m)^\s*enable{scheme}Signing\s*=\s*true\s*$')
