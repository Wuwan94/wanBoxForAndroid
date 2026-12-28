"""Declared dependency versions must not fall back below what release actually resolves.

P3-6: Gradle picks the highest requested version, so an old literal in build.gradle.kts
silently becomes a lower bound that nobody ships (core-ktx 1.9.0 was really 1.19.0,
coroutines 1.6.4 was really 1.9.0). These floors keep the declarations honest: lowering a
literal below the floor, or letting the coroutines artifacts drift apart, fails here.
Raise a floor when the declaration is deliberately raised; never lower it to make this pass.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
BUILD_FILES = (
    'app/build.gradle.kts',
    'core/contracts/build.gradle.kts',
    'core/domain/build.gradle.kts',
    'core/testing/build.gradle.kts',
)

# group:artifact -> minimum declared version (release runtime resolution as of P3-6,
# plus the AndroidX upgrade aligned to activity 1.13 / lifecycle 2.10 / core 1.19).
FLOORS = {
    'androidx.appcompat:appcompat': '1.8.0',
    'androidx.core:core-ktx': '1.19.0',
    'androidx.fragment:fragment-ktx': '1.9.2',
    'androidx.navigation:navigation-fragment-ktx': '2.9.8',
    'androidx.navigation:navigation-ui-ktx': '2.9.8',
    'androidx.preference:preference-ktx': '1.2.1',
    'androidx.work:work-multiprocess': '2.12.0',
    'androidx.work:work-runtime-ktx': '2.12.0',
    'androidx.profileinstaller:profileinstaller': '1.4.0',
    'org.jetbrains.kotlinx:kotlinx-coroutines-android': '1.9.0',
    'org.jetbrains.kotlinx:kotlinx-coroutines-core': '1.9.0',
    'org.jetbrains.kotlinx:kotlinx-coroutines-test': '1.9.0',
}

DECL = re.compile(r'^\s*(\w+)\(\s*"([\w.\-]+):([\w.\-]+):([^"]+)"\s*\)', re.M)


def version_key(version):
    return tuple(int(part) for part in re.match(r'[\d.]+', version).group(0).strip('.').split('.'))


def declarations():
    """[(file, configuration, 'group:artifact', version)] for every literal coordinate."""
    found = []
    for rel in BUILD_FILES:
        text = (ROOT / rel).read_text()
        for conf, group, artifact, version in DECL.findall(text):
            found.append((rel, conf, f'{group}:{artifact}', version))
    return found


class DependencyFloorContractTest(unittest.TestCase):
    def test_parser_sees_the_dependency_blocks(self):
        coords = {coord for _, _, coord, _ in declarations()}
        for coord in FLOORS:
            self.assertIn(coord, coords, f'{coord} is no longer declared; update FLOORS deliberately')

    def test_declared_versions_are_not_below_resolved_floor(self):
        for rel, conf, coord, version in declarations():
            floor = FLOORS.get(coord)
            if floor is None:
                continue
            with self.subTest(file=rel, coord=coord):
                self.assertGreaterEqual(
                    version_key(version), version_key(floor),
                    f'{rel}: {conf}("{coord}:{version}") is below the resolved floor {floor}',
                )

    def test_coroutines_artifacts_share_one_version_across_modules(self):
        versions = {
            (rel, coord): version
            for rel, _, coord, version in declarations()
            if coord.startswith('org.jetbrains.kotlinx:kotlinx-coroutines-')
        }
        self.assertGreaterEqual(len(versions), 4, versions)
        self.assertEqual(len(set(versions.values())), 1, f'coroutines versions drifted: {versions}')

    def test_artifacts_released_together_share_one_version(self):
        # navigation-* and work-* ship as one release train; mixing versions is unsupported.
        for group in ('androidx.navigation', 'androidx.work'):
            versions = {coord: version for _, _, coord, version in declarations() if coord.startswith(group + ':')}
            with self.subTest(group=group):
                self.assertGreaterEqual(len(versions), 2, versions)
                self.assertEqual(len(set(versions.values())), 1, f'{group} versions drifted: {versions}')

    def test_compose_artifacts_stay_governed_by_the_bom(self):
        gradle = (ROOT / 'app/build.gradle.kts').read_text()
        self.assertRegex(gradle, r'platform\("androidx\.compose:compose-bom:[^"]+"\)')
        pinned = [coord for _, _, coord, _ in declarations() if coord.startswith('androidx.compose.')]
        self.assertEqual(pinned, [], 'Compose artifacts must take their version from compose-bom')


if __name__ == '__main__':
    unittest.main()
