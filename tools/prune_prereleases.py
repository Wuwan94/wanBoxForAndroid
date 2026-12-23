#!/usr/bin/env python3
"""Prune older published preview releases and their tags after verifying the new preview.
The preview channel keeps only the newest prerelease: every older preview
release and orphaned preview tag is deleted, with no per-tag exception.
Stable releases and stable tags are preserved. Uses the job's gh authentication.

@author 雾晚: cleanup is gated, in order: the release is published -> its tag peels to
the approved SHA -> the four assets are readable and match the run's candidate in
SHA-256 and size -> the repository docs already record this preview (backfill merged)
-> only then may older previews go. Any failure or unknown state keeps everything
(exit 1); a missing docs backfill defers (exit 0). Reruns recompute the plan, so a
partially finished cleanup resumes idempotently. --dry-run never deletes.
"""
import argparse
import hashlib
import importlib.util
import json
import pathlib
import re
import subprocess
import sys
import tempfile
from dataclasses import dataclass, field

MODULES = {'wanbox-root-module-arm64-v8a.zip', 'wanbox-root-module-with-manager-arm64-v8a.zip'}
# version.json（候选 APK / 模块版本码）从本次修复起随 Release 上传；已发布的老预览没有它，
# 因此白名单里它是可选项，但只要出现就必须写进 SHA256SUMS。
VERSION_JSON = 'version.json'
PREVIEW_TAG = re.compile(r'v[0-9]+\.[0-9]+\.[0-9]+-preview\.[1-9]')  # 与 tools/version_code.py 预览序号 1..9 一致


def preview_version(tag):
    match = PREVIEW_TAG.fullmatch(tag)
    if not match:
        return None
    major, minor, patch, preview = re.fullmatch(
        r'v([0-9]+)\.([0-9]+)\.([0-9]+)-preview\.([0-9]+)', tag
    ).groups()
    return tuple(map(int, (major, minor, patch, preview)))


def validate_assets(release, directory):
    if release.get('draft') or not release.get('prerelease') or not release.get('published_at'):
        raise ValueError('new release is not a published prerelease')
    assets = release['assets']
    names = [a['name'] for a in assets]
    apks = [n for n in names if n.endswith('.apk')]
    if len(names) != len(set(names)) or len(apks) != 1:
        raise ValueError('expected one unique public APK')
    expected = MODULES | {'SHA256SUMS', apks[0]} | ({VERSION_JSON} & set(names))
    if set(names) != expected or any(a.get('state') != 'uploaded' or a.get('size', 0) <= 0 for a in assets):
        raise ValueError('release assets incomplete')
    checksums = {}
    for line in (directory / 'SHA256SUMS').read_text().splitlines():
        match = re.fullmatch(r'([0-9a-f]{64})  ([A-Za-z0-9._+-]+)', line)
        if not match or match[2] in checksums:
            raise ValueError('invalid checksum manifest')
        checksums[match[2]] = match[1]
    if set(checksums) != expected - {'SHA256SUMS'}:
        raise ValueError('incomplete checksum manifest')
    for asset in assets:
        path = directory / asset['name']
        if path.stat().st_size != asset['size']:
            raise ValueError('downloaded asset size mismatch')
        if asset['name'] in checksums and hashlib.sha256(path.read_bytes()).hexdigest() != checksums[asset['name']]:
            raise ValueError('downloaded asset checksum mismatch')


def prune_candidates(releases, keep):
    current = [r for r in releases if r['id'] == keep['id']]
    if len(current) != 1 or current[0]['tag_name'] != keep['tag_name']:
        raise ValueError('new release absent from complete listing')
    keep_version = preview_version(keep['tag_name'])
    previews = [r for r in releases if r.get('prerelease') and not r.get('draft')
                and r.get('published_at') and preview_version(r.get('tag_name', '')) is not None]
    if any(preview_version(r['tag_name']) > keep_version for r in previews):
        raise ValueError('newer preview exists; refusing stale cleanup')
    return [r for r in previews if r['id'] != keep['id']
            and preview_version(r['tag_name']) < keep_version]


def gh(*args):
    return subprocess.check_output(['gh', *args], text=True, timeout=60)


def require_deleted(endpoint):
    result = subprocess.run(['gh', 'api', endpoint], text=True, capture_output=True, timeout=60)
    if result.returncode == 0:
        raise ValueError(f'resource still exists after deletion: {endpoint}')
    if 'HTTP 404' not in result.stderr and 'HTTP 404' not in result.stdout:
        raise ValueError(f'could not verify deletion: {endpoint}: {result.stderr.strip()}')


def orphan_preview_tags(tags, keep_tag, releases):
    keep_version = preview_version(keep_tag)
    release_tags = {r.get('tag_name') for r in releases}
    return sorted(tag for tag in set(tags)
                  if preview_version(tag) is not None
                  and preview_version(tag) < keep_version
                  and tag not in release_tags)


def release_exists(repo, tag):
    endpoint = f'repos/{repo}/releases/tags/{tag}'
    result = subprocess.run(['gh', 'api', endpoint], text=True, capture_output=True, timeout=60)
    if result.returncode == 0:
        return True
    if 'HTTP 404' in result.stderr or 'HTTP 404' in result.stdout:
        return False
    raise ValueError(f'could not check release for {tag}: {result.stderr.strip()}')


def live_releases(repo):
    pages = json.loads(gh('api', '--paginate', '--slurp', f'repos/{repo}/releases?per_page=100'))
    return [release for page in pages for release in page]


def list_tag_names(repo):
    pages = json.loads(gh('api', '--paginate', '--slurp',
                          f'repos/{repo}/git/matching-refs/tags/?per_page=100'))
    names = []
    for page in pages:
        for item in page:
            ref = item.get('ref', '')
            if ref.startswith('refs/tags/'):
                names.append(ref[len('refs/tags/'):])
    return names


def delete_orphan_preview_tag(tag, repo, keep_tag):
    if preview_version(tag) is None or preview_version(tag) >= preview_version(keep_tag):
        raise ValueError('refusing to delete a non-old preview tag')
    if release_exists(repo, tag):
        print(f'Preserved preview tag with an existing release: {tag}')
        return False
    base = f'repos/{repo}'
    ref = json.loads(gh('api', f'{base}/git/ref/tags/{tag}'))
    if ref.get('ref') != f'refs/tags/{tag}':
        raise ValueError('tag reference mismatch; stopping')
    gh('api', '--method', 'DELETE', f'{base}/git/refs/tags/{tag}')
    require_deleted(f'{base}/git/ref/tags/{tag}')
    print(f'Deleted orphaned older preview tag: {tag}')
    return True


def delete_old_preview(release, repo, keep=None):
    tag = release['tag_name']
    if not PREVIEW_TAG.fullmatch(tag):
        raise ValueError('refusing to delete a non-preview tag')
    base = f'repos/{repo}'
    live = json.loads(gh('api', f"{base}/releases/{release['id']}"))
    if live.get('prerelease') is not True or live.get('draft') or live.get('tag_name') != tag:
        raise ValueError('release changed before deletion; stopping')
    if keep is not None:
        # Re-list immediately before the irreversible delete: the target must
        # still be an older preview and keep must still be the newest preview.
        candidates = prune_candidates(live_releases(repo), keep)
        if live.get('id') == keep.get('id') or not any(
                r.get('id') == live.get('id') and r.get('tag_name') == tag for r in candidates):
            raise ValueError('release is no longer an older preview before deletion; stopping')
    ref = json.loads(gh('api', f'{base}/git/ref/tags/{tag}'))
    if ref.get('ref') != f'refs/tags/{tag}':
        raise ValueError('tag reference mismatch; stopping')
    gh('api', '--method', 'DELETE', f"{base}/releases/{live['id']}")
    require_deleted(f"{base}/releases/{live['id']}")
    gh('api', '--method', 'DELETE', f'{base}/git/refs/tags/{tag}')
    require_deleted(f'{base}/git/ref/tags/{tag}')
    print(f"Deleted older prerelease and tag: {tag} ({live['id']})")



class ApiError(RuntimeError):
    """GitHub state could not be read; treated as unknown, never as success."""


@dataclass
class CleanupPlan:
    status: str  # ready | deferred_docs | blocked
    reasons: list = field(default_factory=list)
    releases: list = field(default_factory=list)
    tags: list = field(default_factory=list)

    def as_json(self):
        return {'status': self.status, 'reasons': self.reasons,
                'releases': [r.get('tag_name') for r in self.releases], 'tags': self.tags}


def load_docs_sync():
    path = pathlib.Path(__file__).resolve().parent / 'diagnostics' / 'sync_published_preview_docs.py'
    spec = importlib.util.spec_from_file_location('sync_published_preview_docs', path)
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault(spec.name, module)
    spec.loader.exec_module(module)
    return module


def verify_candidate(directory, candidate_dir, names):
    for name in names:
        published = pathlib.Path(directory) / name
        candidate = pathlib.Path(candidate_dir) / name
        if not candidate.is_file():
            raise ValueError(f'candidate asset missing: {name}')
        if candidate.stat().st_size != published.stat().st_size:
            raise ValueError(f'candidate size differs from published asset: {name}')
        if hashlib.sha256(candidate.read_bytes()).hexdigest() != hashlib.sha256(published.read_bytes()).hexdigest():
            raise ValueError(f'candidate SHA-256 differs from published asset: {name}')


def plan_cleanup(api, *, keep_tag, approved_sha, candidate_dir, docs_root):
    """Compute what may be deleted; performs no deletion itself."""
    if not PREVIEW_TAG.fullmatch(keep_tag or ''):
        return CleanupPlan('blocked', ['not an explicit preview tag'])
    if not re.fullmatch(r'[0-9a-f]{40}', approved_sha or ''):
        return CleanupPlan('blocked', ['approved SHA must be 40 lowercase hex characters'])
    try:
        keep = api.release_by_tag(keep_tag)
        if keep is None:
            return CleanupPlan('blocked', [f'{keep_tag} has no published release'])
        commit = api.tag_commit(keep_tag)
        if commit is None:
            return CleanupPlan('blocked', [f'{keep_tag} tag could not be resolved; state unknown'])
        if commit != approved_sha:
            return CleanupPlan('blocked', [f'{keep_tag} points to {commit}, not approved {approved_sha}'])
        with tempfile.TemporaryDirectory() as temporary:
            api.download_release(keep_tag, temporary)
            validate_assets(keep, pathlib.Path(temporary))
            payload = [a['name'] for a in keep['assets'] if a['name'] != 'SHA256SUMS']
            verify_candidate(temporary, candidate_dir, payload)
        releases = api.list_releases()
        candidates = prune_candidates(releases, keep)
        backfilled, reason = load_docs_sync().docs_backfilled(pathlib.Path(docs_root), keep_tag, approved_sha)
        if not backfilled:
            return CleanupPlan('deferred_docs', [reason])
        orphans = orphan_preview_tags(api.list_tags(), keep_tag, releases)
    except ValueError as exc:
        return CleanupPlan('blocked', [str(exc)])
    except (ApiError, subprocess.CalledProcessError, OSError, KeyError, json.JSONDecodeError) as exc:
        return CleanupPlan('blocked', [f'GitHub state unknown: {exc}'])
    return CleanupPlan('ready', [], candidates, orphans)


def run_cleanup(plan, deleter, *, dry_run):
    """Delete only a ready plan; dry-run and any other status delete nothing."""
    if plan.status != 'ready' or dry_run:
        return []
    done = []
    for release in plan.releases:
        deleter.release(release)
        done.append(release['tag_name'])
    for tag in plan.tags:
        deleter.tag(tag)
        done.append(tag)
    return done


class GhApi:
    def __init__(self, repo):
        self.repo = repo

    def _api(self, endpoint):
        result = subprocess.run(['gh', 'api', endpoint], text=True, capture_output=True, timeout=60)
        if result.returncode == 0:
            return json.loads(result.stdout)
        if 'HTTP 404' in result.stderr or 'HTTP 404' in result.stdout:
            return None
        raise ApiError(f'{endpoint}: {result.stderr.strip()}')

    def release_by_tag(self, tag):
        return self._api(f'repos/{self.repo}/releases/tags/{tag}')

    def tag_commit(self, tag):
        ref = self._api(f'repos/{self.repo}/git/ref/tags/{tag}')
        if ref is None:
            return None
        target = ref.get('object') or {}
        if target.get('type') == 'tag':
            target = (self._api(f"repos/{self.repo}/git/tags/{target.get('sha')}") or {}).get('object') or {}
        return target.get('sha') if target.get('type') == 'commit' else None

    def download_release(self, tag, directory):
        gh('release', 'download', tag, '--repo', self.repo, '--dir', str(directory))

    def list_releases(self):
        return live_releases(self.repo)

    def list_tags(self):
        return list_tag_names(self.repo)


class GhDeleter:
    def __init__(self, repo, keep):
        self.repo = repo
        self.keep = keep

    def release(self, release):
        live = json.loads(gh('api', f"repos/{self.repo}/releases/{release['id']}"))
        if live.get('prerelease') is not True or live.get('draft') or live['id'] == self.keep['id']:
            raise ValueError('release changed before deletion; stopping')
        delete_old_preview(live, self.repo, self.keep)

    def tag(self, tag):
        delete_orphan_preview_tag(tag, self.repo, self.keep['tag_name'])

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', required=True)
    parser.add_argument('--keep-tag', required=True)
    parser.add_argument('--approved-sha', required=True, help='exact 40-hex commit the preview was approved at')
    parser.add_argument('--candidate-dir', required=True, help='the run candidate directory the assets must match')
    parser.add_argument('--docs-root', required=True, help='checkout whose docs must already record keep-tag')
    parser.add_argument('--dry-run', action='store_true', help='report the plan, delete nothing')
    parser.add_argument('--report', help='write the cleanup plan as JSON')
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+', args.repo):
        raise ValueError('invalid repository')
    api = GhApi(args.repo)
    plan = plan_cleanup(api, keep_tag=args.keep_tag, approved_sha=args.approved_sha,
                        candidate_dir=args.candidate_dir, docs_root=args.docs_root)
    if args.report:
        pathlib.Path(args.report).write_text(json.dumps(dict(plan.as_json(), dry_run=args.dry_run), indent=2) + '\n')
    print(json.dumps(dict(plan.as_json(), dry_run=args.dry_run), ensure_ascii=False))
    if plan.status == 'blocked':
        print('Cleanup blocked; older previews retained. Fix the cause and rerun.')
        return 1
    if plan.status == 'deferred_docs':
        print('Docs backfill not yet in effect; older previews retained. Rerun cleanup after it merges.')
        return 0
    keep = api.release_by_tag(args.keep_tag)
    done = run_cleanup(plan, GhDeleter(args.repo, keep), dry_run=args.dry_run)
    if args.dry_run:
        print('Dry run: nothing deleted.')
    print(f"Verified and retained preview {args.keep_tag}; removed {done or 'nothing'}; stable releases and tags untouched")
    return 0

if __name__ == '__main__':
    sys.exit(main())
