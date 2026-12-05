"""Geo 资产整组切换契约测试：临时目录 + 假下载，不联网。

公共接缝：prepare()（发布一代）、resolve_current()（消费者只解析一次代际位置）、
verify_packaged_zip()（核对打包产物里的 provenance / 每库摘要 / 锁文件一致）。
"""
import hashlib
import json
import lzma
import os
from pathlib import Path
import tempfile
import unittest

import prepare_geo_assets as geo
from prepare_geo_assets import prepare, validate_pins, resolve_current, ROOT


def pins_for(tag):
    """两套互不相同的 pin（tag 决定内容），用于区分“旧代”和“新代”。"""
    pins = {}
    for name in ('geoip', 'geosite'):
        version = {'a': '20260101', 'b': '20260202'}[tag]
        pins[name] = dict(
            version=version,
            url=f'https://github.com/SagerNet/sing-{name}/releases/download/{version}/{name}.db',
            sha256=hashlib.sha256(f'{name}-{tag}'.encode()).hexdigest())
    return pins


def fake_download(tag, calls=None):
    def download(url):
        if calls is not None:
            calls.append(url)
        name = url.rsplit('/', 1)[-1].split('.')[0]
        return f'{name}-{tag}'.encode()
    return download


def read_consumer_view(store):
    """模拟打包端：只解析一次指针，然后从这一代读取全部文件。"""
    assets = resolve_current(store)
    base = assets / 'sing-box'
    return {
        'provenance': json.loads((base / 'geo-provenance.json').read_text()),
        'geoip': lzma.decompress((base / 'geoip.db.xz').read_bytes()),
        'geosite': lzma.decompress((base / 'geosite.db.xz').read_bytes()),
        'geoip_version': (base / 'geoip.version.txt').read_text(),
        'geosite_version': (base / 'geosite.version.txt').read_text(),
    }


def assert_whole_set(test, view, tag):
    pins = pins_for(tag)
    test.assertEqual(pins, view['provenance'])
    test.assertEqual(f'geoip-{tag}'.encode(), view['geoip'])
    test.assertEqual(f'geosite-{tag}'.encode(), view['geosite'])
    test.assertEqual(pins['geoip']['version'], view['geoip_version'])
    test.assertEqual(pins['geosite']['version'], view['geosite_version'])


class StoreCase(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.store = self.root / 'store'

    def tearDown(self):
        for path, dirs, _ in os.walk(self.root):
            for d in dirs:
                os.chmod(os.path.join(path, d), 0o755)
        self._tmp.cleanup()

    def generations(self):
        g = self.store / 'generations'
        return sorted(p.name for p in g.iterdir()) if g.exists() else []

    def staging(self):
        s = self.store / 'staging'
        return sorted(p.name for p in s.iterdir()) if s.exists() else []


class PublishTest(StoreCase):
    def test_complete_success_publishes_one_immutable_generation_behind_pointer(self):
        calls = []
        gen = prepare(pins_for('a'), self.store, fake_download('a', calls), legacy_dir=None)
        self.assertEqual(sorted(p['url'] for p in pins_for('a').values()), sorted(calls))
        assert_whole_set(self, read_consumer_view(self.store), 'a')
        self.assertEqual(resolve_current(self.store), gen / 'assets')
        self.assertEqual([gen.name], self.generations())
        self.assertEqual([], self.staging())
        # 代际内容与 lock 一一对应：同一 lock 永远得到同一代际 id
        self.assertEqual(geo.generation_id(pins_for('a')), gen.name)
        self.assertNotEqual(geo.generation_id(pins_for('a')), geo.generation_id(pins_for('b')))

    def test_rerun_with_same_lock_is_idempotent_and_does_not_download(self):
        gen = prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)
        before = {p.name: p.read_bytes() for p in (gen / 'assets/sing-box').iterdir()}
        pointer = (self.store / 'current').read_bytes()

        def must_not_download(url):
            raise AssertionError('verified generation must be reused')
        again = prepare(pins_for('a'), self.store, must_not_download, legacy_dir=None)
        self.assertEqual(gen, again)
        self.assertEqual(before, {p.name: p.read_bytes() for p in (gen / 'assets/sing-box').iterdir()})
        self.assertEqual(pointer, (self.store / 'current').read_bytes())
        self.assertEqual([gen.name], self.generations())
        self.assertEqual([], self.staging())

    def test_switch_keeps_previous_generation_readable_and_prunes_older(self):
        ga = prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)
        gb = prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        assert_whole_set(self, read_consumer_view(self.store), 'b')
        # 上一代仍完整可读：切换前已解析到旧代的打包进程不被打断
        self.assertEqual(pins_for('a'), json.loads((ga / 'assets/sing-box/geo-provenance.json').read_text()))
        self.assertEqual(sorted([ga.name, gb.name]), self.generations())
        # 第三次切换后，既不是当前也不是上一代的代际才被清理
        pins_c = pins_for('a')
        for pin in pins_c.values():
            pin['version'] = '20260303'
            pin['url'] = pin['url'].replace('20260101', '20260303')
        gc = prepare(pins_c, self.store, fake_download('a'), legacy_dir=None)
        self.assertEqual(sorted([gb.name, gc.name]), self.generations())

    def test_legacy_flat_output_is_removed_only_after_successful_switch(self):
        legacy = self.root / 'legacy-sing-box'
        legacy.mkdir()
        (legacy / 'geoip.db.xz').write_bytes(b'old')
        with self.assertRaises(AssertionError):
            prepare(pins_for('a'), self.store, lambda _: b'wrong', legacy_dir=legacy)
        self.assertEqual(b'old', (legacy / 'geoip.db.xz').read_bytes())
        prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=legacy)
        self.assertFalse(legacy.exists())


class FailureTest(StoreCase):
    def publish_old(self):
        return prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)

    def assert_old_untouched(self, old):
        assert_whole_set(self, read_consumer_view(self.store), 'a')
        self.assertEqual(resolve_current(self.store), old / 'assets')
        self.assertEqual([old.name], self.generations())

    def test_corrupt_or_empty_download_keeps_old_generation(self):
        old = self.publish_old()
        for bad in (b'', b'wrong'):
            with self.assertRaises(AssertionError):
                prepare(pins_for('b'), self.store, lambda _: bad, legacy_dir=None)
            self.assert_old_untouched(old)
            self.assertEqual([], self.staging())

    def test_missing_upstream_file_keeps_old_generation_and_never_tries_latest(self):
        old = self.publish_old()
        calls = []

        def geosite_missing(url):
            calls.append(url)
            if 'geosite' in url:
                raise OSError('HTTP 404')
            return b'geoip-b'
        with self.assertRaises(OSError):
            prepare(pins_for('b'), self.store, geosite_missing, legacy_dir=None)
        self.assert_old_untouched(old)
        self.assertTrue(all('/latest/' not in u for u in calls), calls)
        self.assertTrue(set(calls) <= {p['url'] for p in pins_for('b').values()})

    def test_write_error_while_staging_keeps_old_generation(self):
        old = self.publish_old()
        real = geo._write_durable
        seen = []

        def flaky(path, data):
            seen.append(path)
            if len(seen) == 2:
                raise OSError(28, 'No space left on device')
            return real(path, data)
        geo._write_durable = flaky
        try:
            with self.assertRaises(OSError):
                prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        finally:
            geo._write_durable = real
        self.assert_old_untouched(old)
        prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        assert_whole_set(self, read_consumer_view(self.store), 'b')
        self.assertEqual([], self.staging())

    # root 绕过目录权限位，chmod 0555 拦不住写入，PermissionError 永远不会发生；
    # 在 root 下显式 skip，而不是报假失败或假通过。
    @unittest.skipIf(hasattr(os, 'geteuid') and os.geteuid() == 0,
                     'root 不受目录权限位约束，无法用 chmod 模拟 PermissionError')
    def test_permission_denied_on_store_keeps_old_generation(self):
        old = self.publish_old()
        os.chmod(self.store / 'staging', 0o555)
        os.chmod(self.store / 'generations', 0o555)
        try:
            with self.assertRaises(PermissionError):
                prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        finally:
            os.chmod(self.store / 'staging', 0o755)
            os.chmod(self.store / 'generations', 0o755)
        self.assert_old_untouched(old)

    def test_interruption_before_switch_leaves_old_visible_and_rerun_recovers(self):
        old = self.publish_old()

        class Crash(BaseException):
            pass

        def crash():
            raise Crash()
        with self.assertRaises(Crash):
            prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None, _before_switch=crash)
        assert_whole_set(self, read_consumer_view(self.store), 'a')
        self.assertEqual(resolve_current(self.store), old / 'assets')
        # 重跑：已完整校验过的新代被复用，切换后旧代保留、无引用暂存被清理
        gb = prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        assert_whole_set(self, read_consumer_view(self.store), 'b')
        self.assertIn(old.name, self.generations())
        self.assertIn(gb.name, self.generations())
        self.assertEqual([], self.staging())

    def test_pointer_replace_failure_keeps_old_pointer(self):
        old = self.publish_old()
        real = os.replace

        def refuse(*a, **k):
            raise OSError(5, 'I/O error')
        os.replace = refuse
        try:
            with self.assertRaises(OSError):
                prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        finally:
            os.replace = real
        assert_whole_set(self, read_consumer_view(self.store), 'a')
        self.assertEqual(resolve_current(self.store), old / 'assets')

    def test_failure_without_previous_generation_publishes_nothing(self):
        def geosite_bad(url):
            return b'geoip-a' if 'geoip' in url else b'tampered'
        with self.assertRaises(AssertionError):
            prepare(pins_for('a'), self.store, geosite_bad, legacy_dir=None)
        self.assertFalse((self.store / 'current').exists())
        self.assertEqual([], self.generations())
        self.assertEqual([], self.staging())
        with self.assertRaises(geo.GeoAssetsError):
            resolve_current(self.store)

    def test_corrupt_pointer_is_rejected_by_consumer_and_repaired_by_rerun(self):
        self.publish_old()
        (self.store / 'current').write_text('current ../../etc\n')
        with self.assertRaises(geo.GeoAssetsError):
            resolve_current(self.store)
        prepare(pins_for('b'), self.store, fake_download('b'), legacy_dir=None)
        assert_whole_set(self, read_consumer_view(self.store), 'b')

    def test_tampered_published_generation_is_rejected_by_consumer(self):
        gen = self.publish_old()
        os.chmod(gen / 'assets/sing-box', 0o755)
        target = gen / 'assets/sing-box/geosite.db.xz'
        os.chmod(target, 0o644)
        target.write_bytes(lzma.compress(b'tampered'))
        with self.assertRaises(geo.GeoAssetsError):
            resolve_current(self.store)
        # 重跑会识别损坏的同 id 代际并重建，而不是复用
        prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)
        assert_whole_set(self, read_consumer_view(self.store), 'a')

    def test_missing_file_in_published_generation_is_rejected(self):
        gen = self.publish_old()
        os.chmod(gen / 'assets/sing-box', 0o755)
        (gen / 'assets/sing-box/geoip.version.txt').unlink()
        with self.assertRaises(geo.GeoAssetsError):
            resolve_current(self.store)


class ConcurrencyTest(StoreCase):
    def test_concurrent_packagers_see_whole_old_or_whole_new_set(self):
        import threading
        prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)
        stop = threading.Event()
        seen, errors = [], []

        def packager():
            while not stop.is_set():
                try:
                    view = read_consumer_view(self.store)
                    tags = {view['geoip'][-1:], view['geosite'][-1:]}
                    self.assertEqual(1, len(tags), view)
                    tag = tags.pop().decode()
                    assert_whole_set(self, view, tag)
                    seen.append(tag)
                except BaseException as exc:  # noqa: BLE001 - 汇总到主线程断言
                    errors.append(exc)
                    stop.set()

        readers = [threading.Thread(target=packager) for _ in range(3)]
        for r in readers:
            r.start()
        try:
            for i in range(20):
                tag = 'b' if i % 2 == 0 else 'a'
                prepare(pins_for(tag), self.store, fake_download(tag), legacy_dir=None)
        finally:
            stop.set()
            for r in readers:
                r.join()
        self.assertEqual([], errors)
        self.assertTrue(seen)

    def test_concurrent_writers_are_serialised(self):
        import threading
        errors = []

        def writer(tag):
            try:
                prepare(pins_for(tag), self.store, fake_download(tag), legacy_dir=None)
            except BaseException as exc:  # noqa: BLE001
                errors.append(exc)
        threads = [threading.Thread(target=writer, args=(t,)) for t in 'abab']
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        self.assertEqual([], errors)
        view = read_consumer_view(self.store)
        assert_whole_set(self, view, view['geoip'][-1:].decode())
        self.assertEqual([], self.staging())


class PackagedZipTest(StoreCase):
    def build_zip(self, mutate=None):
        import zipfile
        gen = prepare(pins_for('a'), self.store, fake_download('a'), legacy_dir=None)
        apk = self.root / 'fake.apk'
        with zipfile.ZipFile(apk, 'w') as zf:
            zf.writestr('classes.dex', b'dex')
            for f in sorted((gen / 'assets/sing-box').iterdir()):
                data = f.read_bytes()
                if mutate:
                    data = mutate(f.name, data)
                if data is not None:
                    zf.writestr(f'assets/sing-box/{f.name}', data)
        return apk

    def test_zip_matches_lock_provenance_and_per_library_digest(self):
        apk = self.build_zip()
        geo.verify_packaged_zip(apk, pins_for('a'))

    def test_zip_rejects_mismatches(self):
        cases = {
            'provenance differs from lock': lambda n, d: (json.dumps(pins_for('b')).encode() if n == 'geo-provenance.json' else d),
            'library digest differs': lambda n, d: (lzma.compress(b'x') if n == 'geosite.db.xz' else d),
            'version differs': lambda n, d: (b'20991231' if n == 'geoip.version.txt' else d),
            'library missing': lambda n, d: (None if n == 'geoip.db.xz' else d),
            'provenance missing': lambda n, d: (None if n == 'geo-provenance.json' else d),
        }
        for label, mutate in cases.items():
            with self.subTest(label):
                apk = self.build_zip(mutate)
                with self.assertRaises(geo.GeoAssetsError):
                    geo.verify_packaged_zip(apk, pins_for('a'))
        # 与锁文件不一致（APK 是旧锁打的包）同样拒绝
        apk = self.build_zip()
        with self.assertRaises(geo.GeoAssetsError):
            geo.verify_packaged_zip(apk, pins_for('b'))


class PinTest(unittest.TestCase):
    def test_invalid_or_latest_pin_rejected_before_download(self):
        for field, value in [('version', 'latest'), ('sha256', ''), ('url', 'https://example.invalid/db'),
                             ('url', 'https://github.com/SagerNet/sing-geoip/releases/latest/download/geoip.db')]:
            pins = pins_for('a')
            pins['geoip'][field] = value
            with self.assertRaises(AssertionError):
                validate_pins(pins)

    def test_repository_pins_are_valid(self):
        validate_pins(json.loads((ROOT / 'buildScript/lib/geo-assets.lock.json').read_text()))


class PackagingContractTest(unittest.TestCase):
    """打包端（Gradle）只解析一次代际位置：用读代码证明，不跑 Gradle。"""

    def test_gradle_reads_pointer_once_and_uses_resolved_generation_as_asset_dir(self):
        import re
        gradle = (ROOT / 'app/build.gradle.kts').read_text()
        self.assertEqual(1, gradle.count('".geo-assets/current"'), 'pointer must be read exactly once')
        self.assertIn('geoAssetsGeneration?.let { assets.srcDir(it) }', gradle)
        self.assertNotIn('assets/sing-box', gradle)
        # Kotlin 端的指针解析规则必须接受 Python 写出的指针、拒绝异常 id
        regex = re.search(r'Regex\("([^"]+)"\)', gradle[gradle.index('geoAssetsGeneration'):]).group(1)
        self.assertTrue(re.fullmatch(regex.replace('\\\\', '\\'), geo.generation_id(pins_for('a'))))
        self.assertFalse(re.fullmatch(regex.replace('\\\\', '\\'), '../escape'))
        self.assertEqual(f'current {geo.generation_id(pins_for("a"))}',
                         geo.format_pointer(geo.generation_id(pins_for('a')), None).splitlines()[0])

    def test_default_store_is_outside_default_assets_and_ignored(self):
        self.assertEqual(ROOT / '.geo-assets', geo.STORE)
        self.assertIn('/.geo-assets/', (ROOT / '.gitignore').read_text().splitlines())
        self.assertEqual('python3 tools/prepare_geo_assets.py',
                         (ROOT / 'buildScript/lib/assets.sh').read_text().strip().splitlines()[-1])

    def test_keep_features_resolves_generation_instead_of_flat_path(self):
        text = (ROOT / 'tools/check_keep_features.py').read_text()
        self.assertFalse('app/src/main/assets/sing-box/' in text, 'flat legacy path still consumed')
        self.assertIn('resolve_current(', text)
        self.assertIn('verify_packaged_zip(', text)


if __name__ == '__main__':
    unittest.main()
