# @author 雾晚
import importlib.util
import json
import pathlib
import tempfile
import unittest
from unittest.mock import patch

HERE = pathlib.Path(__file__).parent


def load(name):
    spec = importlib.util.spec_from_file_location(name, HERE / f'{name}.py')
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


class Preview7LowFixesTest(unittest.TestCase):
    def test_f33_clean_subscription_updates_every_duplicate_rule(self):
        clean_subscription = load('clean_subscription')
        # 同名但不同服务器：第二个节点改名为「A (2)」，两条引用 A 的规则都必须改指它。
        cleaned = clean_subscription.clean({
            'proxies': [
                {'name': 'A', 'type': 'ss', 'server': 'a', 'server_port': 1, 'cipher': 'aes-128-gcm', 'password': 'x'},
                {'name': 'A', 'type': 'ss', 'server': 'b', 'server_port': 2, 'cipher': 'aes-128-gcm', 'password': 'y'},
            ],
            'rules': ['DOMAIN,a.example,A', 'DOMAIN,b.example,A'],
        })
        self.assertEqual([n['name'] for n in cleaned['proxies']], ['A', 'A (2)'])
        self.assertEqual(cleaned['rules'], ['DOMAIN,a.example,A (2)', 'DOMAIN,b.example,A (2)'])

    def test_f35_read_status_ignores_non_dict_json(self):
        webui = load('webui_evidence')
        with tempfile.TemporaryDirectory() as temp:
            pathlib.Path(temp, 'status.json').write_text('[1, 2]')
            self.assertIsNone(webui.read_status(pathlib.Path(temp), webui.PROBE_KIND))

    def test_f36_explicit_failures_survive_python_optimize(self):
        abi = load('verify_apk_abi')
        with self.assertRaises(AssertionError):
            abi.check(False, 'gate')
        security = load('check_android_security')
        with self.assertRaises(AssertionError):
            security.check(False, 'gate')

    def test_f32_geo_decompress_is_bounded_and_symlink_delete_refused(self):
        geo = load('prepare_geo_assets')
        import lzma
        payload = b'a' * 100000
        packed = lzma.compress(payload)
        self.assertEqual(geo._decompress_xz_bounded(packed, len(payload)), payload)
        with self.assertRaises(geo.GeoAssetsError):
            geo._decompress_xz_bounded(packed, 10)
        with tempfile.TemporaryDirectory() as temp:
            target = pathlib.Path(temp) / 'target'
            target.write_text('keep')
            link = pathlib.Path(temp) / 'link'
            link.symlink_to(target)
            with self.assertRaises(geo.GeoAssetsError):
                geo._remove_tree(link)
            self.assertTrue(target.exists())

    def test_f32_remove_tree_does_not_chmod_symlinked_subdirectory_target(self):
        import os, stat
        geo = load('prepare_geo_assets')
        with tempfile.TemporaryDirectory() as temp:
            base = pathlib.Path(temp)
            outside = base / 'outside'
            outside.mkdir()
            os.chmod(outside, 0o700)
            stage = base / 'stage'
            inner = stage / 'inner'
            inner.mkdir(parents=True)
            (inner / 'link').symlink_to(outside, target_is_directory=True)
            geo._remove_tree(stage)
            self.assertFalse(stage.exists(), 'stage dir should be removed')
            mode = stat.S_IMODE(os.stat(outside).st_mode)
            self.assertEqual(0o700, mode, f'chmod must not follow inner symlink and widen external target (got {oct(mode)})')
            self.assertTrue(outside.exists(), 'external target must not be deleted')

    def _preview(self, rid, tag, published_at):
        return {'id': rid, 'tag_name': tag, 'prerelease': True, 'draft': False, 'published_at': published_at}

    def test_f8_fixture_control_without_newer_preview_is_still_a_valid_candidate(self):
        prune = load('prune_prereleases')
        keep = self._preview(3, 'v3.0.11-preview.3', '2026-12-01T00:03:00Z')
        old = self._preview(1, 'v3.0.11-preview.1', '2026-12-01T00:01:00Z')
        # Control proves the fixture passes prerelease/published_at filtering and is
        # a genuine older-preview candidate when no newer preview has appeared.
        self.assertEqual([old], prune.prune_candidates([old, keep], keep))

    def test_f8_delete_rechecks_older_candidate_against_live_previews(self):
        prune = load('prune_prereleases')
        keep = self._preview(3, 'v3.0.11-preview.3', '2026-12-01T00:03:00Z')
        old = self._preview(1, 'v3.0.11-preview.1', '2026-12-01T00:01:00Z')
        newer = self._preview(4, 'v3.0.11-preview.4', '2026-12-01T00:04:00Z')
        # A newer preview appeared after planning: deletion must stop at the
        # 'newer preview exists' guard, before any tag lookup or DELETE call.
        responses = [json.dumps(old), json.dumps([[old, keep, newer]])]
        with patch.object(prune, 'gh', side_effect=lambda *a: responses.pop(0)), \
                patch.object(prune.subprocess, 'run') as run:
            with self.assertRaises(ValueError) as ctx:
                prune.delete_old_preview(old, 'Wuwan94/wanBoxForAndroid', keep)
            self.assertIn('newer preview', str(ctx.exception))
            run.assert_not_called()
        self.assertEqual(0, len(responses), 'must stop before fetching tag ref or issuing DELETE')


if __name__ == '__main__':
    unittest.main()
