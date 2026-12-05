import copy
import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('prune', Path(__file__).with_name('prune_prereleases.py'))
prune = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prune)


def release(id, prerelease=True, draft=False, published='2026-10-22T00:00:00Z'):
    return dict(id=id, prerelease=prerelease, draft=draft, published_at=published, tag_name=f'v3.0.10-preview.{id}')


class PruneTests(unittest.TestCase):
    def test_selects_only_old_published_prereleases(self):
        old, keep = release(1), release(2)
        alpha = release(5)
        alpha['tag_name'] = 'v3.0.11-alpha.2'
        self.assertEqual(prune.prune_candidates([release(3, False), release(4, draft=True), alpha, old, keep], keep), [old])
    def test_stale_run_and_missing_release_fail(self):
        with self.assertRaises(ValueError): prune.prune_candidates([release(1), release(2)], release(1))
        with self.assertRaises(ValueError): prune.prune_candidates([release(2)], release(1))

    def test_cleanup_selects_every_older_preview(self):
        old_one, old_two, keep = release(1), release(2), release(3)
        old_one['tag_name'] = 'v3.0.11-preview.1'
        old_two['tag_name'] = 'v3.0.11-preview.2'
        keep['tag_name'] = 'v3.0.11-preview.3'
        releases = [old_one, old_two, keep]
        self.assertEqual(prune.prune_candidates(releases, keep), [old_one, old_two])
        self.assertEqual(
            prune.orphan_preview_tags(
                ['v3.0.11-preview.1', 'v3.0.11-preview.2', 'v3.0.11-preview.3'],
                'v3.0.11-preview.3', []),
            ['v3.0.11-preview.1', 'v3.0.11-preview.2'],
        )

    def test_old_preview_release_and_tag_deleted_only_after_live_checks(self):
        old = release(1)
        responses = [
            '{"id": 1, "tag_name": "v3.0.10-preview.1", "prerelease": true, "draft": false}',
            '{"ref": "refs/tags/v3.0.10-preview.1"}',
        ]
        calls = []
        def fake_gh(*args):
            calls.append(args)
            if '--method' in args:
                return ''
            return responses.pop(0)
        def fake_run(args, **kwargs):
            calls.append(tuple(args))
            return type('Result', (), {'returncode': 1, 'stdout': '', 'stderr': 'HTTP 404'})()
        with patch.object(prune, 'gh', side_effect=fake_gh), patch.object(prune.subprocess, 'run', side_effect=fake_run):
            prune.delete_old_preview(old, 'Wuwan94/wanBoxForAndroid')
        self.assertIn(('api', '--method', 'DELETE', 'repos/Wuwan94/wanBoxForAndroid/releases/1'), calls)
        self.assertIn(('api', '--method', 'DELETE', 'repos/Wuwan94/wanBoxForAndroid/git/refs/tags/v3.0.10-preview.1'), calls)
        self.assertLess(calls.index(('api', '--method', 'DELETE', 'repos/Wuwan94/wanBoxForAndroid/releases/1')),
                        calls.index(('api', '--method', 'DELETE', 'repos/Wuwan94/wanBoxForAndroid/git/refs/tags/v3.0.10-preview.1')))

    def test_refuses_non_preview_tag_deletion(self):
        stable = release(1)
        stable['tag_name'] = 'v3.0.11'
        with patch.object(prune, 'gh') as call:
            with self.assertRaises(ValueError): prune.delete_old_preview(stable, 'Wuwan94/wanBoxForAndroid')
            call.assert_not_called()
    def test_orphan_candidates_remove_only_older_preview_tags(self):
        draft = release(8, draft=True)
        draft['tag_name'] = 'v3.0.11-preview.8'
        tags = [
            'v3.0.10-preview.4', 'v3.0.10-preview.7', 'v3.0.10-preview.9',
            'v3.0.10-preview.24', 'v3.0.11-preview.2', 'v3.0.11-preview.8', 'v3.0.11-alpha.1',
            'v3.0.11-beta.1', 'v3.0.11',
        ]
        self.assertEqual(
            prune.orphan_preview_tags(tags, 'v3.0.11-preview.1', [draft]),
            ['v3.0.10-preview.4', 'v3.0.10-preview.7', 'v3.0.10-preview.9'],
        )

    def test_preview_tag_matches_rule_range_1_to_9(self):
        # 与 tools/version_code.py 的预览序号规则一致：只认 preview.1..9。
        for tag in ['v3.0.21-preview.1', 'v3.0.21-preview.9']:
            self.assertIsNotNone(prune.preview_version(tag), tag)
        for tag in ['v3.0.21-preview.0', 'v3.0.21-preview.10', 'v3.0.10-preview.24']:
            self.assertIsNone(prune.preview_version(tag), tag)

    def test_orphan_tag_deletion_checks_release_and_reference(self):
        calls = []
        def fake_run(args, **kwargs):
            calls.append(tuple(args))
            return type('Result', (), {'returncode': 1, 'stdout': '', 'stderr': 'HTTP 404'})()
        def fake_gh(*args):
            calls.append(args)
            if args[-1].endswith('/git/ref/tags/v3.0.10-preview.4'):
                return '{"ref": "refs/tags/v3.0.10-preview.4"}'
            return ''
        with patch.object(prune.subprocess, 'run', side_effect=fake_run), patch.object(prune, 'gh', side_effect=fake_gh):
            self.assertTrue(prune.delete_orphan_preview_tag(
                'v3.0.10-preview.4', 'Wuwan94/wanBoxForAndroid', 'v3.0.11-preview.1'))
        self.assertIn(('gh', 'api', 'repos/Wuwan94/wanBoxForAndroid/releases/tags/v3.0.10-preview.4'), calls)
        self.assertIn(('api', '--method', 'DELETE', 'repos/Wuwan94/wanBoxForAndroid/git/refs/tags/v3.0.10-preview.4'), calls)

    def test_orphan_tag_with_any_release_is_preserved(self):
        with patch.object(prune, 'release_exists', return_value=True), patch.object(prune, 'gh') as call:
            self.assertFalse(prune.delete_orphan_preview_tag(
                'v3.0.10-preview.4', 'Wuwan94/wanBoxForAndroid', 'v3.0.11-preview.1'))
            call.assert_not_called()

    def test_refuses_newer_or_non_preview_orphan_tag(self):
        with patch.object(prune, 'gh') as call:
            for tag in ['v3.0.11-preview.2', 'v3.0.11-alpha.1', 'v3.0.11']:
                with self.assertRaises(ValueError):
                    prune.delete_orphan_preview_tag(tag, 'Wuwan94/wanBoxForAndroid', 'v3.0.11-preview.1')
            call.assert_not_called()

    def test_assets_checksum_and_publication_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            payloads = prune.MODULES | {'manager.apk'}
            for name in payloads: (root / name).write_bytes(b'payload')
            sums = ''.join(f'{hashlib.sha256(b"payload").hexdigest()}  {name}\n' for name in sorted(payloads))
            (root / 'SHA256SUMS').write_text(sums)
            keep = release(2)
            keep['assets'] = [dict(name=n, size=(root / n).stat().st_size, state='uploaded') for n in payloads | {'SHA256SUMS'}]
            prune.validate_assets(keep, root)
            for key, val in [('draft', True), ('prerelease', False), ('published_at', None)]:
                with self.assertRaises(ValueError): prune.validate_assets(dict(keep, **{key: val}), root)
            (root / 'manager.apk').write_bytes(b'changed')
            with self.assertRaises(ValueError): prune.validate_assets(keep, root)
    def _release_dir(self, root, payloads, listed):
        for name in payloads: (root / name).write_bytes(b'payload')
        sums = ''.join(f'{hashlib.sha256(b"payload").hexdigest()}  {name}\n' for name in sorted(listed))
        (root / 'SHA256SUMS').write_text(sums)
        keep = release(2)
        keep['assets'] = [dict(name=n, size=(root / n).stat().st_size, state='uploaded') for n in payloads | {'SHA256SUMS'}]
        return keep

    def test_version_json_is_whitelisted_when_listed_in_checksums(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            payloads = prune.MODULES | {'manager.apk', 'version.json'}
            prune.validate_assets(self._release_dir(root, payloads, payloads), root)

    def test_version_json_missing_from_checksums_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            payloads = prune.MODULES | {'manager.apk', 'version.json'}
            keep = self._release_dir(root, payloads, payloads - {'version.json'})
            with self.assertRaises(ValueError): prune.validate_assets(keep, root)

    def test_unknown_extra_asset_is_still_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            payloads = prune.MODULES | {'manager.apk', 'notes.txt'}
            with self.assertRaises(ValueError): prune.validate_assets(self._release_dir(root, payloads, payloads), root)

    def test_incomplete_assets_fail(self):
        keep = release(1); keep['assets'] = []
        with self.assertRaises(ValueError): prune.validate_assets(keep, Path('/unused'))

class WorkflowRetentionTests(unittest.TestCase):
    def test_cleanup_runs_only_after_publishing_and_uses_shared_serialization(self):
        workflows = Path(__file__).resolve().parents[1] / '.github/workflows'
        for name in ['preview.yml', 'release.yml']:
            text = (workflows / name).read_text()
            self.assertIn('group: wanbox-release-publication', text)
            self.assertIn('cancel-in-progress: false', text)
            self.assertLess(text.index('uses: softprops/action-gh-release@v2'), text.index('run: python3 tools/prune_prereleases.py'))
        preview = (workflows / 'preview.yml').read_text()
        self.assertIn('name: wanBox ${{ env.PREVIEW_TAG }} — 稳定性预览', preview)
        self.assertIn("if: github.event_name == 'workflow_dispatch' && inputs.publish_release == true", preview)
        self.assertIn('default: false', preview)
        self.assertIn('approved_sha:', preview)
        self.assertIn('test "$GITHUB_REF" = refs/heads/main', preview)
        self.assertIn('test "$GITHUB_SHA" = "$APPROVED_SHA"', preview)
        self.assertIn('name: preview-candidate', preview)
        self.assertIn('tools/verify_preview_candidate_artifact.py', preview)
        self.assertIn('candidate/SHA256SUMS', preview)
        self.assertIn('run: python3 tools/prune_prereleases.py --repo "$GITHUB_REPOSITORY" --keep-tag "$PREVIEW_TAG"'
                      ' --approved-sha "$APPROVED_SHA" --candidate-dir candidate --docs-root .', preview)
        self.assertNotIn('--only-tag', preview)
        self.assertNotIn('--only-tag', (workflows / 'release.yml').read_text())
        candidate_step = preview.split('name: Validate unpublished candidate assets', 1)[1].split(
            '- uses: actions/upload-artifact@v4', 1)[0]
        self.assertIn("python3 - <<'PY'", candidate_step)
        self.assertRegex(candidate_step, r"(?m)^[ \t]+PY\s*$")
        self.assertNotIn('sha256sum *.apk *.zip > SHA256SUMS', preview)
        self.assertLess(preview.index('name: Validate unpublished candidate assets'), preview.index('\n  publish:'))
        formal = (workflows / 'release.yml').read_text()
        after = formal.split('- name: Verify published preview and retain only newest prerelease')[1]
        self.assertIn('if: contains(', after)

    def test_preview_cleanup_is_gated_after_tag_assets_and_docs_backfill(self):
        workflows = Path(__file__).resolve().parents[1] / '.github/workflows'
        preview = (workflows / 'preview.yml').read_text()
        publish = preview.split('\n  publish:', 1)[1].split('\n  cleanup:', 1)[0]
        order = [
            'uses: softprops/action-gh-release@v2',
            'name: Verify published tag and release before cleanup',
            'name: Prepare reviewable docs backfill (no push)',
            'run: python3 tools/prune_prereleases.py',
        ]
        positions = [publish.index(step) for step in order]
        self.assertEqual(sorted(positions), positions)
        backfill = publish.split('name: Prepare reviewable docs backfill (no push)', 1)[1].split('- name:', 1)[0]
        self.assertIn('sync_published_preview_docs.py record', backfill)
        self.assertIn('sync_published_preview_docs.py sync', backfill)
        self.assertNotIn('--apply', backfill)
        self.assertIn('name: preview-docs-backfill', publish)
        for forbidden in ('git push', 'git commit', 'gh pr create', 'gh pr merge'):
            self.assertNotIn(forbidden, preview)
        # 独立的清理入口：只在显式勾选时运行，默认 dry-run，且仍走同一门控。
        cleanup = preview.split('\n  cleanup:', 1)[1]
        self.assertIn("inputs.cleanup_preview == true && inputs.publish_release != true", cleanup)
        self.assertIn('test "$GITHUB_REF" = refs/heads/main', cleanup)
        self.assertIn('run-id: ${{ inputs.candidate_run_id }}', cleanup)
        self.assertIn('--docs-root .', cleanup)
        self.assertIn('--approved-sha "$APPROVED_SHA"', cleanup)
        self.assertIn('args+=(--dry-run)', cleanup)
        inputs = preview.split('workflow_dispatch:', 1)[1].split('concurrency:', 1)[0]
        dry_default = inputs.split('cleanup_dry_run:', 1)[1].split('candidate_run_id:', 1)[0]
        self.assertIn('default: true', dry_default)
        self.assertIn("if: github.event_name != 'workflow_dispatch' || (inputs.cleanup_preview != true && inputs.publish_release != true)",
                      preview.split('\n  libcore:', 1)[1].split('steps:', 1)[0])
        formal = (workflows / 'release.yml').read_text()
        self.assertIn('--docs-root .', formal.split('- name: Verify published preview and retain only newest prerelease')[1])


# ---------------------------------------------------------------------------
# 清理门控：发布 → tag/批准 SHA → 四件套与候选一致 → 文档回填已生效 → 才清理（只做 dry-run / 假删除器）
# ---------------------------------------------------------------------------
_sync_tests_spec = importlib.util.spec_from_file_location(
    'sync_tests', Path(__file__).with_name('test_preview_publication_sync.py'))
sync_tests = importlib.util.module_from_spec(_sync_tests_spec)
_sync_tests_spec.loader.exec_module(sync_tests)

KEEP = 'v9.9.1-preview.2'
SHA = 'a' * 40
KEEP_APK = f'wanBoxForAndroid-{KEEP[1:]}-arm64-v8a-release.apk'


def payloads():
    files = {KEEP_APK: b'apk' * 300, 'wanbox-root-module-arm64-v8a.zip': b'mod' * 500,
             'wanbox-root-module-with-manager-arm64-v8a.zip': b'all' * 700}
    files['SHA256SUMS'] = ''.join(
        f'{hashlib.sha256(v).hexdigest()}  {k}\n' for k, v in sorted(files.items())).encode()
    return files


class FakeGitHub:
    """离线假 GitHub：Release 列表、tag 与资产下载全部来自内存 fixture。"""

    def __init__(self):
        self.files = payloads()
        keep = release(20)
        keep.update(tag_name=KEEP, html_url=f'https://example.invalid/{KEEP}',
                    assets=[dict(name=n, size=len(b), state='uploaded') for n, b in self.files.items()])
        old = release(19); old['tag_name'] = 'v9.9.1-preview.1'
        stable = release(18, prerelease=False); stable['tag_name'] = 'v9.9.0'
        draft = release(21, draft=True); draft['tag_name'] = 'v9.9.1-preview.3'
        self.releases = [keep, old, stable, draft]
        self.tags = ['v9.9.1-preview.2', 'v9.9.1-preview.1', 'v9.9.1-preview.3', 'v9.9.0-preview.4',
                     'v9.9.0', 'v9.9.1-alpha.1', 'nightly']
        self.commits = {KEEP: SHA}
        self.fail = set()

    def _maybe_fail(self, name):
        if name in self.fail:
            raise prune.ApiError(f'HTTP 502 ({name})')

    def release_by_tag(self, tag):
        self._maybe_fail('release_by_tag')
        return copy.deepcopy(next((r for r in self.releases if r['tag_name'] == tag), None))

    def tag_commit(self, tag):
        self._maybe_fail('tag_commit')
        return self.commits.get(tag)

    def download_release(self, tag, directory):
        self._maybe_fail('download_release')
        for name, data in self.files.items():
            (Path(directory) / name).write_bytes(data)

    def list_releases(self):
        self._maybe_fail('list_releases')
        return copy.deepcopy(self.releases)

    def list_tags(self):
        self._maybe_fail('list_tags')
        return list(self.tags)


class RecordingDeleter:
    def __init__(self, world=None):
        self.calls = []
        self.world = world

    def release(self, item):
        self.calls.append(('release', item['tag_name']))
        if self.world:
            self.world.releases = [r for r in self.world.releases if r['id'] != item['id']]
            self.world.tags = [t for t in self.world.tags if t != item['tag_name']]

    def tag(self, name):
        self.calls.append(('tag', name))
        if self.world:
            self.world.tags = [t for t in self.world.tags if t != name]


class CleanupGateTests(unittest.TestCase):
    def setUp(self):
        self.world = FakeGitHub()
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.candidate = Path(tmp.name) / 'candidate'
        self.candidate.mkdir()
        for name, data in self.world.files.items():
            (self.candidate / name).write_bytes(data)
        self.docs, docs_tmp = sync_tests.make_candidate_tree()
        self.addCleanup(docs_tmp.cleanup)

    def backfill_docs(self):
        sync_tests.apply(self.docs, sync_tests.base_record())

    def plan(self):
        return prune.plan_cleanup(self.world, keep_tag=KEEP, approved_sha=SHA,
                                  candidate_dir=self.candidate, docs_root=self.docs)

    def run_gate(self, dry_run):
        deleter = RecordingDeleter(self.world)
        plan = self.plan()
        prune.run_cleanup(plan, deleter, dry_run=dry_run)
        return plan, deleter

    def test_ready_only_after_docs_backfill_and_dry_run_deletes_nothing(self):
        self.backfill_docs()
        plan, deleter = self.run_gate(dry_run=True)
        self.assertEqual('ready', plan.status, plan.reasons)
        self.assertEqual(['v9.9.1-preview.1'], [r['tag_name'] for r in plan.releases])
        self.assertEqual(['v9.9.0-preview.4'], plan.tags)
        self.assertEqual([], deleter.calls)

    def test_stable_draft_alpha_and_unrelated_tags_are_never_planned(self):
        self.backfill_docs()
        plan = self.plan()
        planned = {r['tag_name'] for r in plan.releases} | set(plan.tags)
        for untouched in ('v9.9.0', 'v9.9.1-preview.3', 'v9.9.1-alpha.1', 'nightly', KEEP):
            self.assertNotIn(untouched, planned)

    def test_docs_not_backfilled_defers_and_keeps_old_preview(self):
        plan, deleter = self.run_gate(dry_run=False)
        self.assertEqual('deferred_docs', plan.status)
        self.assertTrue(any('尚未回填' in r for r in plan.reasons), plan.reasons)
        self.assertEqual([], deleter.calls)

    def test_every_failure_or_unknown_state_blocks_without_deleting(self):
        self.backfill_docs()
        cases = {
            'unpublished': lambda w: setattr(w, 'releases', [r for r in w.releases if r['tag_name'] != KEEP]),
            'draft': lambda w: w.releases[0].update(draft=True),
            'tag_sha': lambda w: w.commits.update({KEEP: 'b' * 40}),
            'asset_size': lambda w: w.files.update({KEEP_APK: b'apk' * 301}),
            'asset_missing': lambda w: w.releases[0].update(assets=w.releases[0]['assets'][:-1]),
            'api_unknown': lambda w: w.fail.add('list_releases'),
            'tag_unknown': lambda w: w.fail.add('tag_commit'),
            'superseded': lambda w: w.releases.append(dict(release(22), tag_name='v9.9.1-preview.4')),
        }
        for label, mutate in cases.items():
            with self.subTest(label):
                self.world = FakeGitHub()
                mutate(self.world)
                plan, deleter = self.run_gate(dry_run=False)
                self.assertEqual('blocked', plan.status)
                self.assertTrue(plan.reasons)
                self.assertEqual([], deleter.calls)

    def test_candidate_mismatch_blocks(self):
        self.backfill_docs()
        (self.candidate / KEEP_APK).write_bytes(b'different')
        plan, deleter = self.run_gate(dry_run=False)
        self.assertEqual('blocked', plan.status)
        self.assertEqual([], deleter.calls)

    def test_rerun_after_partial_cleanup_is_idempotent(self):
        self.backfill_docs()
        # 模拟上次运行只删掉了 Release、没删孤立 tag 就中断：续跑只处理剩余项。
        self.world.releases = [r for r in self.world.releases if r['tag_name'] != 'v9.9.1-preview.1']
        plan, _ = self.run_gate(dry_run=True)
        self.assertEqual('ready', plan.status)
        self.assertEqual([], plan.releases)
        self.assertEqual(['v9.9.0-preview.4', 'v9.9.1-preview.1'], plan.tags)
        # 全部清完后再跑：仍为 ready 且无事可做。
        self.world.tags = [t for t in self.world.tags if t not in plan.tags]
        again, deleter = self.run_gate(dry_run=True)
        self.assertEqual(('ready', [], []), (again.status, again.releases, again.tags))
        self.assertEqual([], deleter.calls)
