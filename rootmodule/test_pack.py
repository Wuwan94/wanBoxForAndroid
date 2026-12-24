# @author 雾晚
import pathlib
import posixpath
import re
import shlex
import struct
import tempfile
import unittest
import subprocess
import sys
import zipfile
import json
import hashlib
import shutil
from bundle_manager import bundle
from pack import check_elf, module_properties, collect_package_files
from verify_version import verify

DATA_ROOT = '/data/adb/wanbox'
_SHELL_KEYWORDS = {'if', 'then', 'else', 'elif', 'do', 'while', 'until', '!', 'time', '{', '}'}
_REDIRECT_RE = re.compile(r'^\d*[<>]')
_REDIRECT_ONLY_RE = re.compile(r'^\d*[<>]{1,2}$')
_ASSIGN_RE = re.compile(r'^[A-Za-z_][A-Za-z0-9_]*=')


def _split_shell_commands(text):
    """Split shell text on unquoted operators/newlines, returning (command, offset) pairs.

    Never executes shell code. Comments are ignored; command substitutions and
    arithmetic expansions stay attached to their outer command so they can be
    inspected recursively.
    """
    commands = []
    buf = []
    start = None
    i = 0
    n = len(text)
    quote = None
    backtick = False

    def flush():
        nonlocal buf, start
        segment = ''.join(buf).strip()
        if segment:
            commands.append((segment, start if start is not None else 0))
        buf = []
        start = None

    while i < n:
        c = text[i]
        if quote == "'":
            if start is None:
                start = i
            buf.append(c)
            if c == "'":
                quote = None
            i += 1
            continue
        if quote == '"':
            if start is None:
                start = i
            buf.append(c)
            if c == '\\' and i + 1 < n:
                buf.append(text[i + 1])
                i += 2
                continue
            if c == '"':
                quote = None
            i += 1
            continue
        if c == '\\':
            if i + 1 < n and text[i + 1] == '\n':
                i += 2
                continue
            if start is None:
                start = i
            buf.append(c)
            if i + 1 < n:
                buf.append(text[i + 1])
                i += 2
            else:
                i += 1
            continue
        if c in ("'", '"'):
            quote = c
            if start is None:
                start = i
            buf.append(c)
            i += 1
            continue
        if c == '`':
            backtick = not backtick
            if start is None:
                start = i
            buf.append(c)
            i += 1
            continue
        if backtick:
            if start is None:
                start = i
            buf.append(c)
            i += 1
            continue
        if c == '#':
            prev = text[i - 1] if i else '\n'
            if prev.isspace() or prev in ';|&()':
                while i < n and text[i] != '\n':
                    i += 1
                continue
        if c == '$' and i + 1 < n and text[i + 1] == '(':
            if start is None:
                start = i
            depth = 0
            j = i + 1
            while j < n:
                ch = text[j]
                if ch == '(':
                    depth += 1
                elif ch == ')':
                    depth -= 1
                    if depth == 0:
                        j += 1
                        break
                j += 1
            buf.append(text[i:j])
            i = j
            continue
        if c in '\n\r;|&()':
            flush()
            i += 1
            continue
        if not c.isspace() and start is None:
            start = i
        buf.append(c)
        i += 1
    flush()
    return commands


def _command_substitutions(text):
    """Return bodies of $(...) and `...` outside single quotes (comments skipped)."""
    bodies = []
    i = 0
    n = len(text)
    quote = None
    while i < n:
        c = text[i]
        if quote == "'":
            if c == "'":
                quote = None
            i += 1
            continue
        if c == '\\' and quote != '"':
            i += 2
            continue
        if quote == '"':
            if c == '\\':
                i += 2
                continue
            if c == '"':
                quote = None
                i += 1
                continue
        if quote is None and c == '#':
            prev = text[i - 1] if i else '\n'
            if prev.isspace() or prev in ';|&()':
                while i < n and text[i] != '\n':
                    i += 1
                continue
        if c == "'" and quote is None:
            quote = "'"
            i += 1
            continue
        if c == '"' and quote is None:
            quote = '"'
            i += 1
            continue
        if c == '`':
            j = i + 1
            body = []
            while j < n:
                if text[j] == '\\' and j + 1 < n:
                    body.append(text[j + 1])
                    j += 2
                    continue
                if text[j] == '`':
                    break
                body.append(text[j])
                j += 1
            bodies.append(''.join(body))
            i = j + 1
            continue
        if c == '$' and i + 1 < n and text[i + 1] == '(':
            arithmetic = text.startswith('$((', i)
            depth = 0
            j = i + 1
            body = []
            while j < n:
                ch = text[j]
                if ch == '(':
                    depth += 1
                    if depth > 1:
                        body.append(ch)
                elif ch == ')':
                    depth -= 1
                    if depth == 0:
                        break
                    body.append(ch)
                else:
                    body.append(ch)
                j += 1
            if not arithmetic:
                bodies.append(''.join(body))
            i = j + 1
            continue
        i += 1
    return bodies


def _tokenize_command(command):
    lex = shlex.shlex(command, posix=True)
    lex.whitespace_split = True
    lex.commenters = ''
    return list(lex)


def _command_words(command):
    tokens = _tokenize_command(command)
    words = []
    skip_next = False
    for token in tokens:
        if skip_next:
            skip_next = False
            continue
        if _REDIRECT_ONLY_RE.match(token):
            skip_next = True
            continue
        if _REDIRECT_RE.match(token):
            continue
        words.append(token)
    while words and words[0] in _SHELL_KEYWORDS:
        words.pop(0)
    while words and _ASSIGN_RE.match(words[0]):
        words.pop(0)
    while words and posixpath.basename(words[0]) in ('command', 'exec', 'env'):
        words.pop(0)
        while words and (words[0].startswith('-') or _ASSIGN_RE.match(words[0])):
            words.pop(0)
    if words and posixpath.basename(words[0]) in ('busybox', 'toybox') and len(words) > 1:
        words = words[1:]
    return words


def _is_dangerous_operand(operand):
    norm = posixpath.normpath(operand)
    if operand.startswith('/'):
        if norm == '/':
            return True, norm
        return (norm == DATA_ROOT or DATA_ROOT.startswith(norm.rstrip('/') + '/')), norm
    if '..' in pathlib.PurePosixPath(operand).parts:
        resolved = posixpath.normpath(posixpath.join(DATA_ROOT, operand))
        if resolved == '/':
            return True, resolved
        return (resolved == DATA_ROOT or DATA_ROOT.startswith(resolved.rstrip('/') + '/')), resolved
    return False, norm


def _analyze_delete_command(command, script_name, offset, nested, wipes):
    words = _command_words(command)
    if not words:
        return
    cmd = posixpath.basename(words[0])
    if cmd == 'eval':
        raise ValueError(f'{script_name}: 禁止 eval（{command!r}）')
    if cmd in ('sh', 'bash', 'dash', 'ash', 'mksh', 'zsh') and '-c' in words[1:]:
        raise ValueError(f'{script_name}: 禁止 shell -c 内联删除（{command!r}）')
    if cmd != 'rm':
        return
    if re.search(r'\$\(|`|\$\{|\$[A-Za-z_]', command):
        raise ValueError(f'{script_name}: rm 禁止命令替换或变量展开（{command!r}）')
    recursive = False
    force = False
    operands = []
    options_done = False
    for token in words[1:]:
        if not options_done and token == '--':
            options_done = True
            continue
        if not options_done and token.startswith('--'):
            if token == '--recursive':
                recursive = True
            elif token == '--force':
                force = True
            continue
        if not options_done and token.startswith('-') and len(token) > 1:
            flags = token[1:]
            if any(ch in flags for ch in 'rR'):
                recursive = True
            if 'f' in flags:
                force = True
            continue
        operands.append(token)
    for operand in operands:
        dangerous, norm = _is_dangerous_operand(operand)
        if not dangerous:
            continue
        if norm != DATA_ROOT or not recursive or not force:
            raise ValueError(f'{script_name}: 禁止 rm 访问数据根或上级目录（{command!r}）')
        if nested or script_name != 'uninstall.sh':
            raise ValueError(f'{script_name}: 仅 uninstall.sh 可在清理标志判定后删除数据根（{command!r}）')
        wipes.append((script_name, offset, command))


def _scan_shell_text(text, script_name, base_offset, nested, wipes):
    for command, offset in _split_shell_commands(text):
        _analyze_delete_command(command, script_name, base_offset + offset, nested, wipes)
        for body in _command_substitutions(command):
            _scan_shell_text(body, script_name, base_offset + offset, True, wipes)


def validate_script_deletions(scripts):
    """Structured shell-token delete guard; raises ValueError on forbidden deletes."""
    wipes = []
    for name in sorted(scripts):
        _scan_shell_text(scripts[name], name, 0, False, wipes)
    if len(wipes) != 1:
        raise ValueError(f'数据根删除仅允许在 uninstall.sh 的 .purge_user_data 判定后出现一次，实际 {len(wipes)} 次')
    name, offset, _ = wipes[0]
    if name != 'uninstall.sh':
        raise ValueError(f'数据根删除仅允许位于 uninstall.sh，实际 {name}')
    uninstall = scripts['uninstall.sh']
    flag = re.search(r'\[\s+-f\s+["\']?/data/adb/wanbox/\.purge_user_data["\']?\s+\]', uninstall[:offset])
    if not flag:
        raise ValueError('uninstall.sh 的数据根删除必须锚定在 [ -f /data/adb/wanbox/.purge_user_data ] 判定之后')

class PackageTest(unittest.TestCase):
    def test_preview_metadata_replaces_stale_template_and_rejects_invalid_input(self):
        template = b'id=wanbox\r\nversion=old\r\nversionCode=1\r\nauthor=fixture\r\n'
        props = 'PRE_VERSION_NAME=3.0.7-preview.99\nPRE_VERSION_CODE=999\n'
        result = module_properties(template, props)
        self.assertEqual(b'id=wanbox\nversion=3.0.7-preview.99\nversionCode=999\nauthor=fixture\n', result)
        for invalid in [props.replace('999', '0'), props.replace('999', '2147483648'),
                        props.replace('3.0.7-preview.99', '../bad'), props + 'PRE_VERSION_CODE=2\n', '']:
            with self.assertRaises(ValueError): module_properties(template, invalid)
        with self.assertRaises(ValueError): module_properties(b'version=old\n', props)
    def test_abi_and_pie_are_checked(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = pathlib.Path(tmp) / 'core'
            data = bytearray(64)
            data[:6] = b'\x7fELF\x02\x01'
            struct.pack_into('<HH', data, 16, 3, 183)
            path.write_bytes(data)
            self.assertEqual(bytes(data), check_elf(path, 'arm64-v8a'))
            struct.pack_into('<H', data, 18, 62)
            path.write_bytes(data)
            with self.assertRaises(ValueError): check_elf(path, 'arm64-v8a')
            data[:4] = b'nope'; path.write_bytes(data)
            with self.assertRaises(ValueError): check_elf(path, 'arm64-v8a')

    def test_scripts_are_module_owned_and_do_not_flush_other_routes(self):
        source = pathlib.Path(__file__).parent / 'package'
        service = (source / 'service.sh').read_text()
        self.assertIn('__internal boot', service)
        self.assertNotIn('/data/adb/service.d', service)
        for file in source.glob('*.sh'):
            text = file.read_text()
            self.assertNotIn('iptables -F', text)
            self.assertNotIn('ip rule flush', text)
        # v3.0.15: uninstall.sh may wipe the data root ONLY behind the
        # explicit .purge_user_data flag (user data is otherwise preserved).
        scripts = {f.name: f.read_text(encoding='utf-8') for f in source.glob('*.sh')}
        validate_script_deletions(scripts)
        self.assertIn('ARCH" = arm64', (source / 'customize.sh').read_text())
        installer = (source / 'customize.sh').read_text()
        self.assertIn('__internal schedule-install "$$"', installer)
        self.assertNotIn('__internal activate', installer)
        self.assertIn('install-manager', installer)
        self.assertIn('"$WANBOX_DATA_MODE"', installer)
        self.assertIn('"$WANBOX_APK_MODE" = install', installer)
        self.assertIn('wanbox_install_options || abort', installer)

    def test_actual_packager_preserves_scripts_licenses_and_non_applied_example(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = pathlib.Path(tmp)
            data = bytearray(64)
            data[:6] = b'\x7fELF\x02\x01'
            struct.pack_into('<HH', data, 16, 3, 183)
            core, cli, output = tmp / 'core', tmp / 'cli', tmp / 'out.zip'
            core.write_bytes(data + b'core_config_invalid'); cli.write_bytes(data)
            subprocess.run([sys.executable, str(pathlib.Path(__file__).with_name('pack.py')),
                '--abi', 'arm64-v8a', '--core', str(core), '--cli', str(cli), '--output', str(output)], check=True)
            verify(output)
            with zipfile.ZipFile(output) as z:
                self.assertIsNone(z.testzip())
                for name in ('LICENSE', 'LIBCORE-LICENSE', 'README.md', 'installer-options.sh', 'example.snapshot.json',
                             'bin/rootbox', 'bin/wanboxctl', 'webroot/index.html', 'webroot/app.mjs',
                             'webroot/controller.mjs', 'webroot/style.css'):
                    self.assertIn(name, z.namelist())
                for name in ('service.sh', 'customize.sh', 'uninstall.sh'):
                    self.assertNotIn(b'\r', z.read(name))
                    self.assertNotIn(b'example.snapshot.json', z.read(name))
                m = json.loads(z.read('package-manifest.json'))
                self.assertFalse(m['withManager'])
                for name, spec in m['files'].items():
                    data = z.read(name)
                    self.assertEqual({'size': len(data), 'sha256': hashlib.sha256(data).hexdigest()}, spec)
            apk, with_apk = tmp / 'manager.apk', tmp / 'with-manager.zip'
            with zipfile.ZipFile(apk, 'w') as z:
                z.writestr('AndroidManifest.xml', b'fixture')
                z.writestr('lib/arm64-v8a/libfixture.so', data)
            bundle(output, apk, with_apk)
            verify(with_apk)
            with zipfile.ZipFile(with_apk) as z:
                self.assertTrue(json.loads(z.read('package-manifest.json'))['withManager'])
                self.assertEqual(apk.read_bytes(), z.read('manager.apk'))
            with zipfile.ZipFile(output, 'a') as z: z.writestr('../escape', b'x')
            with self.assertRaises(ValueError): bundle(output, apk, with_apk)

    def test_webroot_files_are_collected_recursively_and_unknown_files_are_rejected(self):
        source = pathlib.Path(__file__).parent / 'package'
        files = collect_package_files(source)
        expected = {'webroot/index.html', 'webroot/app.mjs', 'webroot/controller.mjs', 'webroot/style.css'}
        self.assertEqual(expected, {name for name in files if name.startswith('webroot/')})

        with tempfile.TemporaryDirectory() as tmp:
            copied = pathlib.Path(tmp) / 'package'
            shutil.copytree(source, copied)
            (copied / 'webroot' / 'unexpected.js').write_text('not allowlisted', encoding='utf-8')
            with self.assertRaises(ValueError):
                collect_package_files(copied)

    def test_initial_install_sets_every_webui_asset_readable(self):
        customize = (pathlib.Path(__file__).parent / 'package' / 'customize.sh').read_text()
        for name in ('index.html', 'app.mjs', 'controller.mjs', 'style.css'):
            with self.subTest(name=name):
                self.assertIn(f'set_perm "$MODPATH/webroot/{name}" 0 0 0644', customize)

    def test_structured_delete_guard_rejects_variants_and_allows_whitelist(self):
        valid_uninstall = (
            '#!/system/bin/sh\n'
            'if [ -f "/data/adb/wanbox/.purge_user_data" ]; then\n'
            '  rm -rf /data/adb/wanbox 2>/dev/null\n'
            'fi\n'
        )
        base = {
            'customize.sh': '#!/system/bin/sh\ntrue\n',
            'service.sh': '#!/system/bin/sh\ntrue\n',
            'uninstall.sh': valid_uninstall,
        }
        variants = [
            'rm -rf /data/adb/wanbox',
            'rm   -rf   /data/adb/wanbox',
            'rm -r -f /data/adb/wanbox',
            'rm -fr /data/adb/wanbox',
            'rm --recursive --force /data/adb/wanbox',
            'rm -rf -- /data/adb/wanbox',
            'rm -rf "/data/adb/wanbox"',
            "rm -rf '/data/adb/wanbox/'",
            'rm -rf /data/adb/wanbox/.',
            'rm -rf /data/adb/wanbox/run/..',
            'rm -rf /data/adb/wanbox/..',
            'rm -rf /data/adb',
            'rm -rf /data',
            'rm -rf /',
            'rm /data/adb/wanbox -rf',
            'rm -rf $(echo /data/adb/wanbox)',
            'rm -rf `echo /data/adb/wanbox`',
            'ROOT=/data/adb/wanbox; rm -rf "$ROOT"',
            'ROOT=/data/adb/wanbox; rm -rf ${ROOT}',
            "eval 'rm -rf /data/adb/wanbox'",
            'true; rm -rf /data/adb/wanbox',
            'x=$(rm -rf /data/adb/wanbox)',
            "sh -c 'rm -rf /data/adb/wanbox'",
            'busybox rm -rf /data/adb/wanbox',
            "'rm' -rf /data/adb/wanbox",
            '(rm -rf /data/adb/wanbox)',
            '{ rm -rf /data/adb/wanbox; }',
        ]
        for variant in variants:
            with self.subTest(script='service.sh', variant=variant):
                scripts = dict(base)
                scripts['service.sh'] = '#!/system/bin/sh\n' + variant + '\n'
                with self.assertRaises(ValueError):
                    validate_script_deletions(scripts)
        bad_uninstalls = [
            '#!/system/bin/sh\nrm -rf /data/adb/wanbox\nif [ -f "/data/adb/wanbox/.purge_user_data" ]; then true; fi\n',
            '#!/system/bin/sh\nif [ -e "/data/adb/wanbox/.purge_user_data" ]; then rm -rf /data/adb/wanbox; fi\n',
            '#!/system/bin/sh\nif [ -f "/data/adb/wanbox/.purge_user_data" ]; then rm -rf /data/adb/wanbox; rm -rf /data/adb/wanbox; fi\n',
            '#!/system/bin/sh\nif [ -f "/data/adb/wanbox/.purge_user_data" ]; then rm -rf /data/adb; fi\n',
            '#!/system/bin/sh\nif [ -f "/data/adb/wanbox/.purge_user_data" ]; then x=$(rm -rf /data/adb/wanbox); fi\n',
        ]
        for uninstall in bad_uninstalls:
            with self.subTest(script='uninstall.sh', uninstall=uninstall):
                scripts = dict(base)
                scripts['uninstall.sh'] = uninstall
                with self.assertRaises(ValueError):
                    validate_script_deletions(scripts)
        whitelist = dict(base)
        whitelist['service.sh'] = (
            '#!/system/bin/sh\n'
            '# rm -rf /data/adb/wanbox\n'
            'echo "rm -rf /data/adb/wanbox"\n'
            'rm -rf /data/adb/wanbox/run/* 2>/dev/null\n'
            'rm -rf /data/local/tmp/.wanbox-* 2>/dev/null\n'
            'rm -rf /data/adb/wanbox/config\n'
            'rm -rf /data/adb/wanbox2\n'
        )
        validate_script_deletions(whitelist)


if __name__ == '__main__': unittest.main()
