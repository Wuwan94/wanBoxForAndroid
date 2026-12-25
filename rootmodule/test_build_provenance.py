# @author 雾晚
"""复审 #2：构建可追溯性。

preview.9 的 rootbox / wanboxctl 用 `go version -m` 看到 `vcs.modified=true`，sing-box 依赖为本地
替换路径 `../../sing-box-netproxy (devel)`，而 package-manifest.json 里没有源树或补丁哈希，无法凭
revision 宣称二进制对应干净 tag。这里锁定：
  * CI 在构建前写入仓库根的临时文件必须被 git 忽略（否则 Go 把工作区记为 modified）；
  * package-manifest.json 的 build 段写明内核版本、pin、兼容补丁 SHA-256、sing-box 替换来源与
    源树哈希、各二进制的 Go 工具链与 VCS 信息；
  * bundle_manager.py 合一打包前按仓库内的权威值核对 build 段，缺失或不符一律 fail-closed。
"""
import hashlib
import json
import pathlib
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

import build_provenance
from bundle_manager import bundle

ROOT = pathlib.Path(__file__).resolve().parent.parent
HERE = pathlib.Path(__file__).resolve().parent


def fake_elf(path, extra=b''):
    data = bytearray(64)
    data[:6] = b'\x7fELF\x02\x01'
    struct.pack_into('<HH', data, 16, 3, 183)
    path.write_bytes(bytes(data) + extra)


def properties():
    return dict(line.split('=', 1) for line in (ROOT / 'nb4a.properties').read_text(encoding='utf-8').splitlines()
                if '=' in line and not line.startswith('#'))


class CiScratchFilesTest(unittest.TestCase):
    def test_ci_scratch_files_written_before_go_builds_are_ignored(self):
        # preview.yml / release.yml 在 Native Build 前写 golang_status、libcore_status，
        # 在 rootmodule/build.sh 前 tee root-module-tests.jsonl；未忽略的未跟踪文件会让
        # Go 的 VCS 戳记 vcs.modified=true（已在干净 worktree 复现）。
        # libcore/init.sh 留下的 gomobile 克隆目录同理（PR #235 首轮 CI 构建前告警实测）。
        names = ['golang_status', 'libcore_status', 'root-module-tests.jsonl', 'libcore/gomobile/']
        result = subprocess.run(['git', '-C', str(ROOT), 'check-ignore', '--no-index', *names],
                                capture_output=True, text=True)
        self.assertEqual(sorted(names), sorted(result.stdout.split()), result.stderr)


class GoBuildInfoParseTest(unittest.TestCase):
    def test_parses_real_preview9_rootbox_buildinfo(self):
        text = (HERE / 'testdata/go-version-m-rootbox-preview9.txt').read_text(encoding='utf-8')
        info = build_provenance.parse_go_version_m(text)
        self.assertEqual('go1.27.5', info['go'])
        self.assertEqual('0979268095548583206110d4d91ad1353976d1db', info['vcsRevision'])
        self.assertIs(True, info['vcsModified'])
        self.assertEqual('github.com/sagernet/sing-box v0.0.0 => ../../sing-box-netproxy (devel)', info['singBoxDep'])

    def test_non_go_binary_is_recorded_as_unavailable(self):
        self.assertEqual({'available': False}, build_provenance.parse_go_version_m(''))


class SourceTreeHashTest(unittest.TestCase):
    def test_tree_hash_is_deterministic_and_content_sensitive(self):
        with tempfile.TemporaryDirectory() as tmp:
            repo = pathlib.Path(tmp)
            subprocess.run(['git', 'init', '-q', str(repo)], check=True)
            (repo / 'a.go').write_text('package a\n')
            (repo / 'sub').mkdir()
            (repo / 'sub/b.go').write_text('package b\n')
            first = build_provenance.source_tree_sha256(repo)
            self.assertEqual(first, build_provenance.source_tree_sha256(repo))
            self.assertRegex(first, r'^[0-9a-f]{64}$')
            (repo / 'sub/b.go').write_text('package b // patched\n')
            self.assertNotEqual(first, build_provenance.source_tree_sha256(repo))


class PackManifestBuildTest(unittest.TestCase):
    def _pack(self, tmp):
        core, cli, output = tmp / 'core', tmp / 'cli', tmp / 'out.zip'
        fake_elf(core, b'core_config_invalid')
        fake_elf(cli)
        subprocess.run([sys.executable, str(HERE / 'pack.py'), '--abi', 'arm64-v8a', '--core', str(core),
                        '--cli', str(cli), '--output', str(output)], check=True, capture_output=True)
        with zipfile.ZipFile(output) as z:
            return output, json.loads(z.read('package-manifest.json'))

    def test_manifest_records_kernel_pin_patch_and_source(self):
        with tempfile.TemporaryDirectory() as tmp:
            _, m = self._pack(pathlib.Path(tmp))
        build = m['build']
        self.assertEqual(properties()['SINGBOX_VERSION'], build['singBoxVersion'])
        get_source = (ROOT / 'buildScript/lib/core/get_source.sh').read_text(encoding='utf-8')
        self.assertIn(f'PINNED_COMMIT="{build["singBoxPinnedCommit"]}"', get_source)
        patch = ROOT / 'buildScript/lib/core/patches' / build['compatPatch']['name']
        self.assertEqual(hashlib.sha256(patch.read_bytes()).hexdigest(), build['compatPatch']['sha256'])
        self.assertEqual('../../sing-box-netproxy', build['singBoxSource']['replace'])
        self.assertIn('treeSha256', build['singBoxSource'])
        self.assertEqual({'bin/rootbox', 'bin/wanboxctl'}, set(build['binaries']))
        self.assertEqual(1, m['schemaVersion'])  # 外形不变：旧模块读取忽略新增字段

    def test_bundle_manager_preserves_verified_build_and_rejects_drift(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = pathlib.Path(tmp)
            output, m = self._pack(tmp)
            apk = tmp / 'manager.apk'
            with zipfile.ZipFile(apk, 'w') as z:
                z.writestr('AndroidManifest.xml', b'fixture')
            combined = tmp / 'combined.zip'
            bundle(output, apk, combined)
            with zipfile.ZipFile(combined) as z:
                self.assertEqual(m['build'], json.loads(z.read('package-manifest.json'))['build'])
            for name, mutate in {
                'missing build': lambda b: None,
                'patch hash drift': lambda b: {**b, 'compatPatch': {**b['compatPatch'], 'sha256': '0' * 64}},
                'kernel drift': lambda b: {**b, 'singBoxVersion': 'v1.15.0-beta.5'},
                'pin drift': lambda b: {**b, 'singBoxPinnedCommit': 'e' * 40},
            }.items():
                with self.subTest(name):
                    drifted = tmp / f'{name}.zip'
                    with zipfile.ZipFile(output) as src, zipfile.ZipFile(drifted, 'w') as dst:
                        for info in src.infolist():
                            data = src.read(info)
                            if info.filename == 'package-manifest.json':
                                mm = json.loads(data)
                                new = mutate(mm['build'])
                                if new is None:
                                    mm.pop('build')
                                else:
                                    mm['build'] = new
                                data = json.dumps(mm).encode()
                            dst.writestr(info.filename, data)
                    with self.assertRaisesRegex(ValueError, 'build provenance'):
                        bundle(drifted, apk, tmp / 'out.zip')


if __name__ == '__main__':
    unittest.main()
