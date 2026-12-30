# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""Behavioral regression tests for R2, F7, F37, F25, F38 small-item fixes."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest
import zipfile
import yaml

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'rootmodule'))
import build_provenance  # noqa: E402


def fixture_build():
    """复审 #2：bundle_manager 要求 build 段与仓库权威值（nb4a.properties / get_source.sh / 补丁 / go.mod）一致。"""
    return {'singBoxVersion': build_provenance.singbox_version(), 'singBoxPinnedCommit': build_provenance.pinned_commit(),
            'compatPatch': build_provenance.compat_patch(),
            'singBoxSource': {'replace': build_provenance.singbox_replace(), 'treeSha256': None, 'head': None},
            'binaries': {'bin/rootbox': {'available': False}, 'bin/wanboxctl': {'available': False}}}


def make_valid_module_zip(path: Path, extra_payload: bytes = b'v1'):
    entries = {
        'module.prop': b'id=wanbox\nname=wanBox\nversion=1\nversionCode=1\n',
        'service.sh': b'#!/system/bin/sh\n',
        'customize.sh': b'#!/system/bin/sh\n',
        'installer-options.sh': b'#!/system/bin/sh\n',
        'uninstall.sh': b'#!/system/bin/sh\n',
        'README.md': extra_payload,
        'example.snapshot.json': b'{}',
        'LICENSE': b'license',
        'LIBCORE-LICENSE': b'license',
        'bin/rootbox': b'core',
        'bin/wanboxctl': b'cli',
        'webroot/index.html': b'<html/>',
        'webroot/app.mjs': b'//',
        'webroot/controller.mjs': b'//',
        'webroot/style.css': b'',
    }
    manifest = {
        'schemaVersion': 1,
        'withManager': False,
        'moduleVersionCode': 1,
        'configProtocol': 2,
        'files': {k: {'size': len(v), 'sha256': hashlib.sha256(v).hexdigest()} for k, v in entries.items()},
        'build': fixture_build(),
    }
    with zipfile.ZipFile(path, 'w') as z:
        for k, v in entries.items():
            z.writestr(k, v)
        z.writestr('package-manifest.json', json.dumps(manifest))


def make_apks_zip_source(path: Path):
    with zipfile.ZipFile(path, 'w') as z:
        z.writestr('AndroidManifest.xml', b'manifest')


class R2OverwriteTest(unittest.TestCase):
    def test_size_verify_passes_overwrite_to_bundle_manager(self):
        text = (ROOT / 'buildScript/size-verify.sh').read_text()
        idx = text.index('python3 rootmodule/bundle_manager.py')
        snippet = text[idx:idx + 300]
        self.assertIn('--overwrite', snippet, 'size-verify.sh bundle_manager call missing --overwrite')

    def test_size_verify_matches_current_b_route_ledger(self):
        text = (ROOT / 'buildScript/size-verify.sh').read_text()
        self.assertNotIn('--tags-matrix', text, 'gVisor 已移除，过期的 tags 对照分支不应保留')
        self.assertNotIn('CORE_TAGS_OVERRIDE', text, 'rootmodule/build.sh 不读取该变量')
        self.assertNotIn('26.00 MiB', text)
        self.assertIn('budget 30 MiB = 31,457,280 B', text)
        # rootmodule/build.sh 在仓库里是 100644，./build.sh 必然 Permission denied。
        self.assertIn('( cd rootmodule && bash build.sh )', text)
        self.assertNotIn('cd rootmodule && ./build.sh', text)
        self.assertIn('--b-route', text)

    def test_bundle_manager_overwrite_succeeds_on_second_run_and_updates_apk(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            mod = tmp / 'mod.zip'
            apk1, apk2 = tmp / 'a1.zip', tmp / 'a2.zip'
            make_valid_module_zip(mod)
            make_apks_zip_source(apk1)
            with zipfile.ZipFile(apk2, 'w') as z:
                z.writestr('AndroidManifest.xml', b'manifest-v2')
                z.writestr('assets/marker', b'v2')
            out = tmp / 'bundle.zip'
            script = ROOT / 'rootmodule/bundle_manager.py'
            base = [sys.executable, str(script), '--source', str(mod), '--output', str(out)]
            r1 = subprocess.run(base + ['--apk', str(apk1), '--overwrite'], capture_output=True, text=True)
            self.assertEqual(0, r1.returncode, r1.stderr)
            r2 = subprocess.run(base + ['--apk', str(apk2), '--overwrite'], capture_output=True, text=True)
            self.assertEqual(0, r2.returncode, f'second run must succeed with --overwrite: {r2.stderr}')
            with zipfile.ZipFile(out) as z:
                self.assertIn(b'assets/marker', z.read('manager.apk'), 'second run must overwrite bundle with second APK')


class F7GuardsTest(unittest.TestCase):
    def run_env_ndk(self, env_extra, unset_vars):
        script = 'set -u; unset ' + ' '.join(unset_vars) + '; export HOME="$TEST_HOME"; source buildScript/init/env_ndk.sh && printf "NDK=%s" "$ANDROID_NDK_HOME"'
        env = dict(os.environ)
        env.pop('ANDROID_HOME', None)
        env.pop('ANDROID_NDK_HOME', None)
        env.pop('NDK', None)
        env.update(env_extra)
        return subprocess.run(['bash', '-c', script], cwd=ROOT, env=env, capture_output=True, text=True)

    def make_fake_ndk(self, tmp, name):
        d = Path(tmp) / name
        d.mkdir(parents=True)
        (d / 'source.properties').write_text('Pkg.Revision = 25.0.8775105\n')
        return str(d)

    def test_env_ndk_unset_android_home_falls_back_under_set_u(self):
        with tempfile.TemporaryDirectory() as tmp:
            home = Path(tmp) / 'home'
            home.mkdir()
            ndk = self.make_fake_ndk(tmp, 'env-ndk')
            r2 = self.run_env_ndk({'TEST_HOME': str(home), 'ANDROID_NDK_HOME': ndk}, ['ANDROID_HOME', 'NDK'])
            self.assertEqual(0, r2.returncode, r2.stderr)
            self.assertIn(f'NDK={ndk}', r2.stdout)
            # Keep NDK exported (do not unset it) so $NDK fallback is exercised too.
            script = 'set -u; unset ANDROID_HOME ANDROID_NDK_HOME; export HOME="$1"; source buildScript/init/env_ndk.sh && printf "NDK=%s" "$ANDROID_NDK_HOME"'
            env = dict(os.environ)
            env['NDK'] = ndk
            r3 = subprocess.run(['bash', '-c', script, '_', str(home)], cwd=ROOT, env=env, capture_output=True, text=True)
            self.assertEqual(0, r3.returncode, f'$NDK fallback failed under set -u: {r3.stderr}')
            self.assertIn(f'NDK={ndk}', r3.stdout)

    def test_env_ndk_fallback_priority_order(self):
        with tempfile.TemporaryDirectory() as tmp:
            sdk = Path(tmp) / 'sdk'
            p1 = self.make_fake_ndk(sdk / 'ndk', '25.0.8775105')
            p2 = self.make_fake_ndk(tmp, 'env-ndk-home')
            p3 = self.make_fake_ndk(tmp, 'ndk-var')
            r = self.run_env_ndk({'TEST_HOME': tmp, 'ANDROID_HOME': str(sdk), 'ANDROID_NDK_HOME': p2, 'NDK': p3}, [])
            self.assertEqual(0, r.returncode, r.stderr)
            self.assertIn(f'NDK={p1}', r.stdout)

    def test_validate_abis_rejects_any_invalid_token_even_when_mixed_with_valid(self):
        script = ROOT / 'buildScript/init/validate_abis.sh'
        self.assertTrue(script.exists(), 'validate_abis.sh missing')
        for val, ok in [('arm64-v8a', True), ('armeabi-v7a arm64-v8a x86 x86_64', True),
                        ('arm64-v8a bogus-abi', False), ('bogus arm64-v8a', False), ('', False),
                        ('arm64-v8a;id', False)]:
            r = subprocess.run(['bash', '-c', f'ROOTBOX_ABIS="$1"; source "{script}"', '_', val],
                               capture_output=True, text=True)
            if ok:
                self.assertEqual(0, r.returncode, f'{val!r} should be valid: {r.stderr}')
            else:
                self.assertNotEqual(0, r.returncode, f'{val!r} must be rejected')
        build_sh = (ROOT / 'libcore/build.sh').read_text()
        self.assertIn('validate_abis.sh', build_sh)

    def test_libcore_build_script_fails_fast_on_mixed_invalid_abi_without_network_or_ndk(self):
        env = dict(os.environ)
        env['WANBOX_ROOTBOX_ABIS'] = 'arm64-v8a bogus-abi'
        r = subprocess.run(['bash', 'build.sh'], cwd=ROOT / 'libcore', env=env,
                           capture_output=True, text=True, timeout=15)
        self.assertNotEqual(0, r.returncode)
        self.assertIn('invalid ABI', r.stderr, f'must fail at ABI precheck before NDK/go mod tidy: {r.stderr}')


class F37SharedVersionTest(unittest.TestCase):
    def test_singbox_version_shared_validator(self):
        script = ROOT / 'buildScript/lib/core/singbox_version.sh'
        self.assertTrue(script.exists(), 'singbox_version.sh missing')
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / 'nb4a.properties'
            for content, ok, expected in [
                ('SINGBOX_VERSION=v1.13.1\n', True, 'v1.13.1'),
                ('SINGBOX_VERSION=1.13.1\n', False, ''),
                ('SINGBOX_VERSION=v1.13.1\nSINGBOX_VERSION=v1.13.2\n', False, ''),
                ('FOO=bar\n', False, ''),
                ('SINGBOX_VERSION=\n', False, ''),
            ]:
                f.write_text(content)
                r = subprocess.run(['bash', str(script), str(f)], capture_output=True, text=True)
                if ok:
                    self.assertEqual(0, r.returncode, r.stderr)
                    self.assertEqual(expected, r.stdout.strip())
                else:
                    self.assertNotEqual(0, r.returncode, f'must reject {content!r}')
        for rel in ('libcore/build.sh', 'buildScript/lib/core/get_source.sh'):
            self.assertIn('singbox_version.sh', (ROOT / rel).read_text(), f'{rel} must use shared validator')


class F25VerifyVersionCliTest(unittest.TestCase):
    def test_zero_files_mismatch_and_valid_zip(self):
        script = ROOT / 'rootmodule/verify_version.py'
        zero = subprocess.run([sys.executable, str(script)], capture_output=True, text=True)
        self.assertNotEqual(0, zero.returncode, 'verify_version.py with zero files must not exit 0')

        sys.path.insert(0, str(ROOT / 'rootmodule'))
        try:
            import pack  # noqa: E402
            channel = pack.resolve_channel(explicit='preview')
            expected = pack.module_properties(
                (ROOT / 'rootmodule/package/module.prop').read_bytes(),
                (ROOT / 'nb4a.properties').read_text(encoding='utf-8'),
                channel=channel,
            )
        finally:
            sys.path.pop(0)

        with tempfile.TemporaryDirectory() as tmp:
            good = Path(tmp) / 'good.zip'
            bad = Path(tmp) / 'bad.zip'
            with zipfile.ZipFile(good, 'w') as z:
                z.writestr('module.prop', expected)
            with zipfile.ZipFile(bad, 'w') as z:
                z.writestr('module.prop', expected.replace(b'versionCode=', b'x_versionCode='))
            r_bad = subprocess.run([sys.executable, str(script), '--channel', 'preview', str(bad)],
                                   capture_output=True, text=True)
            self.assertNotEqual(0, r_bad.returncode)
            r_good = subprocess.run([sys.executable, str(script), '--channel', 'preview', str(good)],
                                   capture_output=True, text=True)
            self.assertEqual(0, r_good.returncode, r_good.stderr)


class F38WorkflowConsistencyTest(unittest.TestCase):
    def test_actions_pinned_to_single_commit_sha_across_workflows(self):
        by_action = {}
        for f in sorted((ROOT / '.github').rglob('*.yml')) + sorted((ROOT / '.github').rglob('*.yaml')):
            text = f.read_text()
            for line_no, line in enumerate(text.splitlines(), 1):
                m = re.search(r'\buses:\s*([^\s#]+)@([^\s#]+)', line)
                if not m:
                    continue
                action, ref = m.group(1), m.group(2)
                if action.startswith('.') or action.startswith('docker://'):
                    continue
                self.assertRegex(ref, r'^[0-9a-f]{40}$', f'{f}:{line_no} unpinned {action}@{ref}')
                by_action.setdefault(action, set()).add(ref)
        for action, refs in by_action.items():
            self.assertEqual(1, len(refs), f'{action} pinned to multiple SHAs: {sorted(refs)}')

    def run_step_script(self, job, step_name, stubs, env_extra):
        wf = yaml.safe_load((ROOT / '.github/workflows/verify-android.yml').read_text())
        step = next(s for s in wf['jobs'][job]['steps'] if s.get('name') == step_name)
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            summary = tmp / 'summary.md'
            summary.write_text('')
            stub_dir = tmp / 'bin'
            stub_dir.mkdir()
            for name, body in stubs.items():
                p = stub_dir / name
                p.write_text('#!/usr/bin/env bash\n' + body)
                p.chmod(0o755)
            env = dict(os.environ)
            env['PATH'] = str(stub_dir) + ':' + env.get('PATH', '')
            env['GITHUB_STEP_SUMMARY'] = str(summary)
            env.update(env_extra)
            r = subprocess.run(['bash', '-c', step['run']], cwd=tmp, env=env, capture_output=True, text=True, timeout=30)
            return r, summary.read_text()

    def test_breakdown_informational_failure_annotated_in_summary_without_failing_step(self):
        r, summary = self.run_step_script(
            'app', 'Break down download payload',
            stubs={'ls': 'echo fake.apk\nexit 0\n', 'python3': 'echo "simulated breakdown failure" >&2\nexit 7\n'},
            env_extra={},
        )
        self.assertEqual(0, r.returncode, f'informational step must not fail CI: {r.stderr}')
        self.assertIn('信息性', summary)
        self.assertRegex(summary, r'失败.*7|7.*失败', f'summary must annotate failure with exit code: {summary}')

    def test_repack_lab_informational_failure_annotated_in_summary(self):
        stub_py = 'cat >/dev/null\nexit 5\n'
        r, summary = self.run_step_script(
            'lab', 'Repack lab variants and report',
            stubs={'python3': stub_py},
            env_extra={},
        )
        self.assertEqual(0, r.returncode, f'informational lab step must not fail CI: {r.stderr}')
        self.assertIn('信息性', summary)
        self.assertRegex(summary, r'失败.*5|5.*失败', f'summary must annotate failure code 5: {summary}')


class F34PrePushCheckTest(unittest.TestCase):
    def load_module(self, root):
        import importlib.util
        spec = importlib.util.spec_from_file_location('pre_push_check_under_test', ROOT / 'tools' / 'pre-push-check.py')
        mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(mod)
        mod.ROOT = root
        mod.SRC = root / 'app' / 'src' / 'main'
        mod.TEST = root / 'app' / 'src' / 'test'
        mod.ANDROID_TEST = root / 'app' / 'src' / 'androidTest'
        return mod

    def test_missing_required_files_are_reported_as_errors(self):
        with tempfile.TemporaryDirectory() as td:
            mod = self.load_module(Path(td))
            mod.check_function_signatures()
            mod.check_xml_keys()
            self.assertTrue(mod.errors, 'missing required files must populate errors, not pass silently')
            self.assertTrue(any('缺失' in e for e in mod.errors), mod.errors)

    def test_unreadable_required_files_are_reported_as_errors(self):
        if os.geteuid() == 0:
            self.skipTest('root bypasses file mode permissions')
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            ctrl = root / 'app' / 'src' / 'main' / 'java' / 'io' / 'nekohasekai' / 'sagernet' / 'bg' / 'ServiceCommandController.kt'
            ctrl.parent.mkdir(parents=True)
            ctrl.write_text('fun requestMode() {}\n')
            os.chmod(ctrl, 0o000)
            try:
                mod = self.load_module(root)
                mod.check_function_signatures()
                self.assertTrue(any('读取失败' in e for e in mod.errors), f'OSError read failure must be recorded: {mod.errors}')
            finally:
                os.chmod(ctrl, 0o755)


class F36GateFailureMessageTest(unittest.TestCase):
    def test_gate_failures_carry_specific_message_and_script_line_under_optimize(self):
        import subprocess
        import sys
        import tempfile
        import zipfile

        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            bad_manifest = tmp / "AndroidManifest.xml"
            bad_manifest.write_text(
                '<manifest xmlns:android="http://schemas.android.com/apk/res/android">'
                '<application><activity android:name="evil.Activity" android:exported="true"/>'
                '</application></manifest>',
                encoding="utf-8",
            )
            bad_zip = tmp / "bad.apk"
            with zipfile.ZipFile(bad_zip, "w") as zf:
                zf.writestr("lib/x86_64/libx.so", b"x")
            runner = tmp / "run_gates.py"
            runner.write_text(
                "import importlib.util\n"
                "def load(n, p):\n"
                "    s = importlib.util.spec_from_file_location(n, p)\n"
                "    m = importlib.util.module_from_spec(s)\n"
                "    s.loader.exec_module(m)\n"
                "    return m\n"
                f"s = load('sec', r'{ROOT / 'tools' / 'check_android_security.py'}')\n"
                f"a = load('abi', r'{ROOT / 'tools' / 'verify_apk_abi.py'}')\n"
                "import sys\n"
                "mode = sys.argv[1]\n"
                f"if mode == 'sec':\n    s.check_exported(r'{bad_manifest}')\n"
                f"else:\n    a.verify(r'{bad_zip}')\n",
                encoding="utf-8",
            )
            for mode, script, msg in (
                ("sec", "check_android_security.py", "unauthorized exported component"),
                ("abi", "verify_apk_abi.py", "unexpected public ABI"),
            ):
                proc = subprocess.run([sys.executable, "-O", str(runner), mode], capture_output=True, text=True)
                self.assertNotEqual(proc.returncode, 0)
                self.assertIn("AssertionError", proc.stderr)
                self.assertIn(msg, proc.stderr)
                self.assertIn(f"{script}:", proc.stderr)
                self.assertNotIn("AssertionError: None", proc.stderr)

        sec_src = (ROOT / "tools" / "check_android_security.py").read_text(encoding="utf-8")
        self.assertNotIn("'assertion failed')", sec_src)


if __name__ == '__main__':
    unittest.main()
