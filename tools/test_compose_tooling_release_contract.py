"""P2-1: Compose preview tooling must never reach release (or benchmark) builds.

`ui-tooling-preview` only carries the @Preview annotation for Android Studio.
It is a debug-only dependency; release must not package it. Because the
annotation class is only on the debug classpath, any @Preview / tooling import
must live in the debug source set, otherwise release compilation breaks.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
GRADLE = ROOT / 'app/build.gradle.kts'
TOOLING_ARTIFACTS = ('androidx.compose.ui:ui-tooling-preview', 'androidx.compose.ui:ui-tooling')
# Source sets compiled into release / benchmark (benchmark initWith release).
NON_DEBUG_SOURCE_SETS = ('main', 'release', 'benchmark', 'oss', 'preview')


def _dependency_lines(gradle_text: str, artifact: str):
    pattern = re.compile(r'^\s*(\w+)\(\s*"' + re.escape(artifact) + r'(?::[^"]*)?"\s*\)', re.M)
    return pattern.findall(gradle_text)


class ComposeToolingReleaseContractTest(unittest.TestCase):
    def test_compose_tooling_artifacts_are_debug_only(self):
        gradle = GRADLE.read_text()
        for artifact in TOOLING_ARTIFACTS:
            configurations = _dependency_lines(gradle, artifact)
            self.assertTrue(configurations, f'{artifact} declaration missing from app/build.gradle.kts')
            self.assertEqual(
                set(configurations), {'debugImplementation'},
                f'{artifact} must only be declared via debugImplementation, found {configurations}',
            )

    def test_non_debug_sources_do_not_reference_compose_tooling(self):
        offenders = []
        for source_set in NON_DEBUG_SOURCE_SETS:
            base = ROOT / 'app/src' / source_set
            if not base.is_dir():
                continue
            for path in list(base.rglob('*.kt')) + list(base.rglob('*.java')):
                text = path.read_text(encoding='utf-8')
                if 'androidx.compose.ui.tooling' in text or re.search(r'@Preview\b', text):
                    offenders.append(str(path.relative_to(ROOT)))
        self.assertEqual(offenders, [], 'Compose preview/tooling usage must live in app/src/debug only')

    def test_dependency_matcher_sees_non_debug_declarations(self):
        sample = (
            '    implementation("androidx.compose.ui:ui-tooling-preview")\n'
            '    debugImplementation("androidx.compose.ui:ui-tooling:1.0")\n'
        )
        self.assertEqual(_dependency_lines(sample, 'androidx.compose.ui:ui-tooling-preview'), ['implementation'])
        self.assertEqual(_dependency_lines(sample, 'androidx.compose.ui:ui-tooling'), ['debugImplementation'])


if __name__ == '__main__':
    unittest.main()
