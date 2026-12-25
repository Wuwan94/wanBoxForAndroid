# @author 雾晚
"""APK ↔ Root 模块配套元数据：package-manifest.json 必须带 moduleVersionCode 与 configProtocol。"""
import hashlib
import json
import pathlib
import re
import tempfile
import unittest
import zipfile

import build_provenance
from bundle_manager import bundle
from pack import CONFIG_PROTOCOL_VERSION, manifest, module_version_code

ROOT = pathlib.Path(__file__).resolve().parent.parent


def entries(code=2053):
    files = {name: b'x' for name in ('service.sh', 'customize.sh', 'installer-options.sh', 'uninstall.sh', 'README.md',
             'example.snapshot.json', 'LICENSE', 'LIBCORE-LICENSE', 'bin/rootbox', 'bin/wanboxctl',
             'webroot/index.html', 'webroot/app.mjs', 'webroot/controller.mjs', 'webroot/style.css')}
    files['module.prop'] = f'id=wanbox\nversion=x\nversionCode={code}\n'.encode()
    return files


class ManifestBundleFieldsTest(unittest.TestCase):
    def test_manifest_carries_module_code_and_protocol(self):
        m = json.loads(manifest(entries(2053), False))
        self.assertEqual(2053, m['moduleVersionCode'])
        self.assertEqual(CONFIG_PROTOCOL_VERSION, m['configProtocol'])
        self.assertEqual(1, m['schemaVersion'])  # 外形不变：旧模块热更新仍能读取

    def test_manifest_fails_closed_without_version_code(self):
        with self.assertRaises(ValueError):
            manifest({'module.prop': b'id=wanbox\nversion=x\n'}, False)
        with self.assertRaises(ValueError):
            module_version_code(b'id=wanbox\nversionCode=0\n')

    def test_protocol_constant_matches_go_and_kotlin(self):
        go = re.search(r'const ConfigProtocolVersion = (\d+)', (ROOT / 'rootmodule/runtime.go').read_text(encoding='utf-8'))
        kt = re.search(r'const val CONFIG_PROTOCOL = (\d+)', (ROOT / 'app/src/main/java/io/nekohasekai/sagernet/bg/RootModuleBundle.kt').read_text(encoding='utf-8'))
        self.assertEqual(CONFIG_PROTOCOL_VERSION, int(go.group(1)))
        self.assertEqual(CONFIG_PROTOCOL_VERSION, int(kt.group(1)))

    def test_example_snapshot_carries_protocol(self):
        data = json.loads((ROOT / 'rootmodule/package/example.snapshot.json').read_text(encoding='utf-8'))
        self.assertEqual(CONFIG_PROTOCOL_VERSION, data['configProtocol'])


def fixture_build():
    """仓库权威值的构建来源夹具（二进制为测试桩，没有 Go buildinfo）。"""
    return {'singBoxVersion': build_provenance.singbox_version(), 'singBoxPinnedCommit': build_provenance.pinned_commit(),
            'compatPatch': build_provenance.compat_patch(),
            'singBoxSource': {'replace': build_provenance.singbox_replace(), 'treeSha256': None, 'head': None},
            'binaries': {'bin/rootbox': {'available': False}, 'bin/wanboxctl': {'available': False}}}


class BundleManagerFailClosedTest(unittest.TestCase):
    def _module(self, path, mutate):
        files = entries(2053)
        m = json.loads(manifest(files, False, fixture_build()))
        mutate(m)
        with zipfile.ZipFile(path, 'w') as z:
            for k, v in files.items():
                z.writestr(k, v)
            z.writestr('package-manifest.json', json.dumps(m))

    def _apk(self, path):
        with zipfile.ZipFile(path, 'w') as z:
            z.writestr('AndroidManifest.xml', b'm')

    def _run(self, mutate):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = pathlib.Path(tmp)
            self._module(tmp / 'm.zip', mutate)
            self._apk(tmp / 'a.apk')
            bundle(tmp / 'm.zip', tmp / 'a.apk', tmp / 'out.zip')
            with zipfile.ZipFile(tmp / 'out.zip') as z:
                return json.loads(z.read('package-manifest.json'))

    def test_matching_metadata_is_preserved_in_combined_package(self):
        out = self._run(lambda m: None)
        self.assertEqual(2053, out['moduleVersionCode'])
        self.assertTrue(out['withManager'])

    def test_legacy_or_mismatched_manifest_is_rejected(self):
        for name, mutate in {
            'missing protocol': lambda m: m.pop('configProtocol'),
            'missing code': lambda m: m.pop('moduleVersionCode'),
            'protocol differs': lambda m: m.update(configProtocol=CONFIG_PROTOCOL_VERSION + 1),
            'code differs': lambda m: m.update(moduleVersionCode=2052),
        }.items():
            with self.subTest(name), self.assertRaisesRegex(ValueError, 'module bundle metadata'):
                self._run(mutate)


class VersionMetadataConsistencyTest(unittest.TestCase):
    def test_preview_module_code_above_published_and_matches_properties(self):
        props = dict(line.split('=', 1) for line in (ROOT / 'nb4a.properties').read_text(encoding='utf-8').splitlines()
                     if '=' in line and not line.startswith('#'))
        floor = json.loads((ROOT / 'tools/published_version_floor.json').read_text(encoding='utf-8'))
        published = floor['published']['preview']
        if props['PRE_VERSION_NAME'] == published['version_name']:
            # 源码预览线就是最近已发布预览（发布回填后、下一次升版前）：模块码必须与之相同。
            self.assertEqual(int(props['PRE_VERSION_CODE']), published['module_version_code'])
        else:
            # 未发布候选：模块码必须严格高于已发布预览，杜绝内容已变而模块码重复。
            self.assertGreater(int(props['PRE_VERSION_CODE']), published['module_version_code'])


if __name__ == '__main__':
    unittest.main()
