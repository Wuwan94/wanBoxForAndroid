"""Fetch immutable geo inputs, verify their pinned SHA-256 and publish them as one generation.
No latest alias, runtime release discovery or unverified fallback is permitted.

Store layout (default ``<repo>/.geo-assets``, gitignored; staging and publish live in the same
directory tree, hence the same filesystem, so every rename below is a same-filesystem rename)::

    .geo-assets/
      .lock                      writer lock (fcntl.flock); readers never take it
      current                    the ONE pointer: "current <id>\\nprevious <id>\\n"
      staging/<random>/          private, never referenced by the pointer
      generations/<id>/          immutable once renamed in; <id> = sha256(canonical lock)[:24]
        manifest.json            sha256 of every packaged file + the pins
        assets/sing-box/         exactly what the APK ships under assets/sing-box/
          geoip.db.xz geosite.db.xz geoip.version.txt geosite.version.txt geo-provenance.json

Publishing a new set: download and verify both inputs in memory -> write a full generation into
staging (each file fsynced) -> re-verify it from disk -> rename the staging directory into
generations/ (one rename) -> replace the pointer with one ``os.replace`` (the only switch).
GeoIP, GeoSite and provenance therefore become visible together or not at all.
Consumers (Gradle, check_keep_features) read the pointer exactly once and then use that
generation directory for the whole build. The previous generation is kept until a later switch,
so a build that resolved it before the switch keeps reading a complete set.

Atomic visibility vs. durability: on POSIX ``rename``/``os.replace`` within one filesystem is
atomic for concurrent readers. Files, staging directory, generations directory and pointer are
fsynced before/after the switch, but crash/power-loss durability is NOT tested here and depends on
the filesystem; after a crash, rerun this script (it is idempotent and re-verifies everything).
"""
import contextlib
import hashlib
import io
import json
import lzma
import os
from pathlib import Path
import re
import secrets
import shutil
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
STORE = ROOT / '.geo-assets'
LEGACY_OUTPUT = ROOT / 'app/src/main/assets/sing-box'
LOCK_FILE = ROOT / 'buildScript/lib/geo-assets.lock.json'
NAMES = ('geoip', 'geosite')
PACKAGED_FILES = ('geoip.db.xz', 'geosite.db.xz', 'geoip.version.txt', 'geosite.version.txt',
                  'geo-provenance.json')
ASSET_SUBDIR = Path('assets') / 'sing-box'
ID_PATTERN = re.compile(r'[0-9a-f]{24}')
MAX_INPUT = 64 * 1024 * 1024


class GeoAssetsError(AssertionError):
    """Raised explicitly (never via ``assert``) so the checks survive ``python -O``."""


def _require(condition, message):
    if not condition:
        raise GeoAssetsError(message)


def validate_pins(pins):
    _require(isinstance(pins, dict) and set(pins) == set(NAMES), 'expected exactly geoip and geosite')
    for name, pin in pins.items():
        _require(re.fullmatch(r'[0-9]+', str(pin.get('version', ''))), 'pin must be an explicit upstream release')
        _require(re.fullmatch(r'[0-9a-f]{64}', str(pin.get('sha256', ''))), 'invalid digest')
        expected = f"https://github.com/SagerNet/sing-{name}/releases/download/{pin['version']}/{name}.db"
        _require(pin.get('url') == expected, 'pin source must match its exact release and asset')


def fetch(url):
    with urllib.request.urlopen(url, timeout=120) as response:
        # Strictly bounded downloads, no insecure TLS context.
        data = response.read(MAX_INPUT + 1)
    _require(len(data) <= MAX_INPUT, 'oversized geo input')
    return data


def _canonical(pins):
    return json.dumps(pins, sort_keys=True, separators=(',', ':')).encode()


def generation_id(pins):
    """Content address of one lock: the same lock always maps to the same generation."""
    return hashlib.sha256(_canonical(pins)).hexdigest()[:24]


def _sha256(data):
    return hashlib.sha256(data).hexdigest()


def _provenance(pins):
    return (json.dumps(pins, ensure_ascii=False, indent=2) + '\n').encode()


def _decompress_xz_bounded(data, limit=MAX_INPUT):
    """Stream-decompress xz with a hard output cap (never materialize unbounded input)."""
    out = bytearray()
    with lzma.LZMAFile(io.BytesIO(data), 'rb') as stream:
        while True:
            chunk = stream.read(min(65536, limit + 1 - len(out)))
            if not chunk:
                break
            out.extend(chunk)
            _require(len(out) <= limit, 'oversized geo asset')
    return bytes(out)


def _packaged_contents(pins, verified):
    files = {}
    for name in NAMES:
        files[f'{name}.db.xz'] = lzma.compress(verified[name], preset=9)
        files[f'{name}.version.txt'] = pins[name]['version'].encode()
    files['geo-provenance.json'] = _provenance(pins)
    return files


def _check_packaged(files, pins, where):
    """Shared check for a generation on disk and for the copy inside an APK/ZIP."""
    _require(set(files) == set(PACKAGED_FILES),
             f'{where}: expected exactly {sorted(PACKAGED_FILES)}, got {sorted(files)}')
    try:
        provenance = json.loads(files['geo-provenance.json'])
    except ValueError as exc:
        raise GeoAssetsError(f'{where}: unreadable geo-provenance.json') from exc
    _require(provenance == pins, f'{where}: geo-provenance.json differs from the lock file')
    for name in NAMES:
        try:
            raw = _decompress_xz_bounded(files[f'{name}.db.xz'], MAX_INPUT)
        except (lzma.LZMAError, EOFError) as exc:
            raise GeoAssetsError(f'{where}: {name}.db.xz is not valid xz') from exc
        _require(raw and _sha256(raw) == pins[name]['sha256'], f'{where}: {name} SHA-256 differs from the lock')
        _require(files[f'{name}.version.txt'].decode(errors='replace') == pins[name]['version'],
                 f'{where}: {name}.version.txt differs from the lock')


def verify_generation(gen_dir, pins=None):
    """Fully verify one generation directory; returns its pins. ``pins`` defaults to its manifest."""
    gen_dir = Path(gen_dir)
    try:
        manifest = json.loads((gen_dir / 'manifest.json').read_bytes())
        asset_dir = gen_dir / ASSET_SUBDIR
        files = {p.name: p.read_bytes() for p in asset_dir.iterdir()}
    except (OSError, ValueError) as exc:
        raise GeoAssetsError(f'{gen_dir.name}: incomplete or unreadable generation') from exc
    expected_pins = manifest.get('pins') if pins is None else pins
    validate_pins(expected_pins)
    _require(manifest.get('pins') == expected_pins, f'{gen_dir.name}: manifest pins differ from the lock')
    _require(manifest.get('generation') == generation_id(expected_pins),
             f'{gen_dir.name}: manifest generation id does not match its pins')
    # A staged directory has a random name; once published its name must be the content address.
    _require(gen_dir.parent.name == 'staging' or gen_dir.name == manifest['generation'],
             f'{gen_dir.name}: directory name does not match its generation id')
    _require(manifest.get('files') == {n: _sha256(d) for n, d in files.items()},
             f'{gen_dir.name}: file digests differ from manifest')
    _check_packaged(files, expected_pins, gen_dir.name)
    return expected_pins


def verify_packaged_zip(zip_path, pins, prefix='assets/sing-box/'):
    """Check that a built APK/ZIP carries exactly the locked GeoIP/GeoSite/provenance set."""
    import zipfile
    with zipfile.ZipFile(zip_path) as zf:
        files = {n[len(prefix):]: zf.read(n) for n in zf.namelist()
                 if n.startswith(prefix) and n != prefix and '/' not in n[len(prefix):]}
    validate_pins(pins)
    _check_packaged(files, pins, str(zip_path))


def format_pointer(current, previous):
    return f'current {current}\n' + (f'previous {previous}\n' if previous else '')


def read_pointer(store):
    """One read of the pointer file. Returns (current, previous) or (None, None)."""
    try:
        text = (Path(store) / 'current').read_text()
    except FileNotFoundError:
        return None, None
    fields = dict(line.split(' ', 1) for line in text.splitlines() if ' ' in line)
    current, previous = fields.get('current'), fields.get('previous')
    _require(current and ID_PATTERN.fullmatch(current), 'corrupt geo pointer')
    if previous is not None:
        _require(ID_PATTERN.fullmatch(previous), 'corrupt geo pointer')
    return current, previous


def resolve_current(store=STORE):
    """Resolve the pointer ONCE and return that generation's asset root (``.../assets``).

    Every file of the returned directory belongs to the same verified generation, no matter how
    many switches happen afterwards (the previous generation is retained across one switch)."""
    current, _ = read_pointer(store)
    _require(current, 'no published geo generation; run buildScript/lib/assets.sh')
    gen = Path(store) / 'generations' / current
    verify_generation(gen)
    return gen / 'assets'


def _fsync_dir(path):
    fd = os.open(path, os.O_RDONLY)
    try:
        os.fsync(fd)
    finally:
        os.close(fd)


def _write_durable(path, data):
    with open(path, 'xb') as f:
        f.write(data)
        f.flush()
        os.fsync(f.fileno())


@contextlib.contextmanager
def _writer_lock(store):
    import fcntl
    with open(Path(store) / '.lock', 'a+b') as f:
        fcntl.flock(f.fileno(), fcntl.LOCK_EX)
        try:
            yield
        finally:
            fcntl.flock(f.fileno(), fcntl.LOCK_UN)


def _remove_tree(path):
    _require(not Path(path).is_symlink(), 'refusing to delete symlink')
    for p, dirs, _ in os.walk(path, followlinks=False):
        # Never chmod a symlinked subdirectory: os.walk lists it in dirs without
        # descending, and chmod would otherwise follow the link outside our tree.
        dirs[:] = [d for d in dirs if not os.path.islink(os.path.join(p, d))]
        for d in dirs:
            with contextlib.suppress(OSError):
                os.chmod(os.path.join(p, d), 0o755)
    with contextlib.suppress(OSError):
        if not os.path.islink(path):
            os.chmod(path, 0o755)
    shutil.rmtree(path, ignore_errors=True)


def _stage(store, pins, verified):
    stage = Path(store) / 'staging' / secrets.token_hex(8)
    stage.mkdir()
    try:
        asset_dir = stage / ASSET_SUBDIR
        asset_dir.mkdir(parents=True)
        files = _packaged_contents(pins, verified)
        for name in PACKAGED_FILES:
            _write_durable(asset_dir / name, files[name])
        manifest = {'generation': generation_id(pins), 'pins': pins,
                    'files': {n: _sha256(d) for n, d in files.items()}}
        _write_durable(stage / 'manifest.json', (json.dumps(manifest, indent=2, sort_keys=True) + '\n').encode())
        for d in (asset_dir, asset_dir.parent, stage):
            _fsync_dir(d)
        verify_generation(stage, pins)  # re-read from disk: the full check happens before publish
        # Immutable from here on: drop write bits so the generation is not edited in place.
        # The top directory keeps its write bit because Linux needs it to rename a directory
        # into another parent (staging/ -> generations/, or out again when found damaged).
        for p in (asset_dir, asset_dir.parent, stage):
            for f in p.iterdir():
                if f.is_file():
                    os.chmod(f, 0o444)
        for p in (asset_dir, asset_dir.parent):
            os.chmod(p, 0o555)
        return stage
    except BaseException:
        _remove_tree(stage)
        raise


def _switch_pointer(store, current, previous):
    store = Path(store)
    tmp = store / f'.current.{secrets.token_hex(8)}.tmp'
    try:
        _write_durable(tmp, format_pointer(current, previous).encode())
        os.replace(tmp, store / 'current')  # the single atomic switch
    except BaseException:
        with contextlib.suppress(OSError):
            tmp.unlink()
        raise
    _fsync_dir(store)


def _prune(store, keep):
    store = Path(store)
    for entry in (store / 'staging').iterdir():
        _remove_tree(entry)  # writer lock held: no other writer can own a staging dir
    for entry in (store / 'generations').iterdir():
        if entry.name not in keep:
            _remove_tree(entry)
    for entry in store.glob('.current.*.tmp'):
        with contextlib.suppress(OSError):
            entry.unlink()


def _retire_legacy(legacy_dir):
    """The old flat output would duplicate assets/sing-box/* in the Gradle merge; remove our files."""
    legacy_dir = Path(legacy_dir)
    _require(not legacy_dir.is_symlink(), 'refusing to delete symlink')
    if not legacy_dir.is_dir():
        return
    for name in PACKAGED_FILES:
        target = legacy_dir / name
        _require(not target.is_symlink(), 'refusing to delete symlink')
        with contextlib.suppress(FileNotFoundError):
            target.unlink()
    with contextlib.suppress(OSError):
        legacy_dir.rmdir()


def prepare(pins, store=STORE, download=fetch, *, legacy_dir=LEGACY_OUTPUT, _before_switch=None):
    """Publish ``pins`` as the current generation; returns the generation directory."""
    validate_pins(pins)
    store = Path(store)
    for d in (store, store / 'staging', store / 'generations'):
        d.mkdir(parents=True, exist_ok=True)
    gen_id = generation_id(pins)
    target = store / 'generations' / gen_id
    with _writer_lock(store):
        try:
            current, previous = read_pointer(store)
        except GeoAssetsError:
            # os.replace never leaves a torn pointer, so this is outside tampering; consumers
            # already refuse it. Republish from verified inputs instead of trusting its ids.
            print('warning: ignoring corrupt geo pointer; republishing')
            current = previous = None
        reuse = False
        if target.exists():
            try:
                verify_generation(target, pins)
                reuse = True
            except GeoAssetsError:
                # Same id but damaged: move it out of generations/ (one rename) and rebuild.
                os.rename(target, store / 'staging' / f'damaged-{gen_id}-{secrets.token_hex(4)}')
        if not reuse:
            # Verify both inputs before anything is written; no fallback source is ever tried.
            verified = {}
            for name in NAMES:
                data = download(pins[name]['url'])
                _require(data and _sha256(data) == pins[name]['sha256'],
                         f'{name}: SHA-256 mismatch; refusing to package')
                verified[name] = data
            stage = _stage(store, pins, verified)
            os.rename(stage, target)  # same filesystem; target must not exist
            _fsync_dir(store / 'generations')
        if _before_switch:
            _before_switch()
        if current != gen_id:
            _switch_pointer(store, gen_id, current)
            previous = current
        # Post-switch verification through the consumer path; roll back the pointer on failure.
        try:
            _require(resolve_current(store) == target / 'assets', 'pointer does not name the new generation')
        except BaseException:
            if previous and previous != gen_id:
                _switch_pointer(store, previous, None)
            raise
        _prune(store, {gen_id, previous})
        if legacy_dir is not None:
            _retire_legacy(legacy_dir)
    report = json.dumps(pins, ensure_ascii=False, indent=2)
    print(report)
    print(f'geo generation {gen_id} is current ({target})')
    summary = os.environ.get('GITHUB_STEP_SUMMARY')
    if summary:
        with open(summary, 'a', encoding='utf-8') as f:
            f.write('\n### Verified GeoIP / GeoSite inputs\n\n```json\n' + report + '\n```\n'
                    f'\nGeneration `{gen_id}` published with one atomic pointer switch.\n')
    return target


if __name__ == '__main__':
    prepare(json.loads(LOCK_FILE.read_text()))
