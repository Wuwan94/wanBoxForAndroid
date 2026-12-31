"""Compose 试点已移除（用户 2026-12-31 确认）：管理器不再携带任何 Compose 依赖、插件或源码。

原契约（P2-1）只要求 Compose 预览工具（ui-tooling / ui-tooling-preview）不进入
release/benchmark。试点移除后收紧为「仓库内无 Compose」：重新引入 Compose 是一次
需要单独决策的体积/依赖变更（7 条依赖声明 + 编译器插件 + native .so 排除），
因此这里让它显式失败，而不是悄悄回来。MTU 帮助对话框回退为普通 TextView
（app/src/test/.../MtuHelpLayoutTest.kt 锁定）。
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
GRADLE_FILES = (
    ROOT / 'build.gradle.kts',
    ROOT / 'settings.gradle.kts',
    ROOT / 'app/build.gradle.kts',
    ROOT / 'benchmark/build.gradle.kts',
    ROOT / 'buildSrc/build.gradle.kts',
)
COMPOSE_GRADLE_PATTERNS = (
    re.compile(r'"androidx\.compose[.:]'),
    re.compile(r'org\.jetbrains\.kotlin\.plugin\.compose'),
    re.compile(r'^\s*compose\s*=\s*true\b', re.M),
    re.compile(r'libandroidx\.graphics\.path\.so'),
)
COMPOSE_SOURCE_PATTERN = re.compile(r'\bandroidx\.compose\.|@Composable\b|@Preview\b')


def _gradle_offenders(text: str):
    return [p.pattern for p in COMPOSE_GRADLE_PATTERNS if p.search(text)]


class NoComposeContractTest(unittest.TestCase):
    def test_gradle_declares_no_compose_plugin_dependency_or_so_exclude(self):
        offenders = {}
        for path in GRADLE_FILES:
            if not path.is_file():
                continue
            hits = _gradle_offenders(path.read_text(encoding='utf-8'))
            if hits:
                offenders[str(path.relative_to(ROOT))] = hits
        self.assertEqual(offenders, {}, 'Compose was removed; re-adding it needs its own decision')

    def test_app_sources_do_not_use_compose(self):
        offenders = []
        for path in sorted((ROOT / 'app/src').rglob('*')):
            if path.suffix not in ('.kt', '.java', '.xml') or not path.is_file():
                continue
            if COMPOSE_SOURCE_PATTERN.search(path.read_text(encoding='utf-8', errors='replace')):
                offenders.append(str(path.relative_to(ROOT)))
        self.assertEqual(offenders, [], 'Compose usage found in app/src')

    def test_matchers_detect_compose_declarations(self):
        sample = (
            'plugins {\n    id("org.jetbrains.kotlin.plugin.compose")\n}\n'
            '    buildFeatures {\n        compose = true\n    }\n'
            '    implementation(platform("androidx.compose:compose-bom:2026.12.00"))\n'
            '    debugImplementation("androidx.compose.ui:ui-tooling")\n'
            '            excludes += "**/libandroidx.graphics.path.so"\n'
        )
        self.assertEqual(len(_gradle_offenders(sample)), len(COMPOSE_GRADLE_PATTERNS))
        self.assertEqual(_gradle_offenders('    implementation("androidx.activity:activity-ktx:1.13.0")\n'), [])
        self.assertTrue(COMPOSE_SOURCE_PATTERN.search('import androidx.compose.ui.platform.ComposeView'))
        self.assertIsNone(COMPOSE_SOURCE_PATTERN.search('fun customDialogInitialValueDecomposesStoredMinutes()'))


if __name__ == '__main__':
    unittest.main()
