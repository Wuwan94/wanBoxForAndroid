# @author 雾晚
"""Behavior tests for rootmodule/package/uninstall.sh process & routing cleanup (F6/R13)."""
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SCRIPT = ROOT / 'package' / 'uninstall.sh'


class UninstallCleanupBehaviorTest(unittest.TestCase):
    def _execute(self, procs_fn, rules):
        with tempfile.TemporaryDirectory() as td:
            base = Path(td)
            moddir = base / 'modroot'
            (moddir / 'bin').mkdir(parents=True)
            target_script = moddir / 'uninstall.sh'
            shutil.copy2(SCRIPT, target_script)
            state = base / 'state'
            stub = base / 'stub'
            state.mkdir()
            stub.mkdir()
            procs = procs_fn(str(moddir))
            pgrep_files = {}
            for pid, comm, exe in procs:
                pgrep_files.setdefault(comm, []).append(str(pid))
                (state / f'exe_{pid}').write_text(exe + '\n')
            for comm, pids in pgrep_files.items():
                (state / f'pgrep_{comm}').write_text('\n'.join(pids) + '\n')
            (state / 'rules').write_text('\n'.join(rules) + '\n')
            (state / 'deleted_prefs').write_text('')
            (state / 'kills').write_text('')
            for name, body in {
                'pgrep': f'cat "{state}/pgrep_$2" 2>/dev/null || true',
                'readlink': f'p="${{1#/proc/}}"; p="${{p%/exe}}"; cat "{state}/exe_$p" 2>/dev/null || true',
                'sleep': 'exit 0',
                'ip': (
                    'if [ "$1" = "link" ]; then exit 1; fi\n'
                    f'if [ "$1" = "rule" ] && [ "$2" = "show" ]; then cat "{state}/rules"; exit 0; fi\n'
                    f'if [ "$1" = "rule" ] && [ "$2" = "del" ] && [ "$3" = "pref" ]; then\n'
                    f'  echo "$4" >> "{state}/deleted_prefs"\n'
                    '  if [ "$4" = "9001" ]; then echo "RTNETLINK answers: No such file or directory" >&2; exit 2; fi\n'
                    '  exit 0\n'
                    'fi\n'
                    'exit 0'
                ),
            }.items():
                p = stub / name
                p.write_text('#!/bin/sh\n' + body + '\n')
                p.chmod(0o755)
            env = dict(os.environ)
            env['PATH'] = str(stub) + ':' + env.get('PATH', '/usr/bin:/bin')
            # sh -c sets $0 to target_script so MODDIR=${0%/*} matches real execution,
            # while kill() is a shell function (overrides builtin kill, no real signal sent).
            cmd = f'kill() {{ echo "$@" >> "{state}/kills"; return 0; }}\n. "$0"\n'
            r = subprocess.run(['sh', '-c', cmd, str(target_script)], cwd=str(moddir),
                               env=env, capture_output=True, text=True, timeout=30)
            deleted = [int(x) for x in (state / 'deleted_prefs').read_text().split()]
            kills = []
            for line in (state / 'kills').read_text().splitlines():
                for tok in line.split():
                    if tok.isdigit():
                        kills.append(int(tok))
            return deleted, kills, r

    def test_deleted_binary_reclaimed_and_external_lookalikes_spared(self):
        def procs(m):
            mb = m + '/bin/'
            return [
                (100001, 'rootbox', mb + 'rootbox (deleted)'),
                (100002, 'rootbox', mb + 'rootbox'),
                (100003, 'rootbox', '/data/adb/other-module/rootbox'),
                (100004, 'rootbox', mb + 'rootbox-evil (deleted)'),
                (100005, 'rootbox', '/data/local/tmp/rootbox (deleted)'),
            ]
        _, kills, r = self._execute(procs, [])
        self.assertEqual(0, r.returncode, r.stderr)
        self.assertIn(100001, kills, 'deleted module rootbox binary must be reclaimed (F6/R13)')
        self.assertIn(100002, kills, 'running module rootbox binary must be reclaimed')
        self.assertNotIn(100003, kills, 'rootbox from a different module path must never be killed')
        self.assertNotIn(100004, kills, 'rootbox-evil must never be matched by prefix/suffix tricks')
        self.assertNotIn(100005, kills, 'rootbox from /data/local/tmp must not be killed by uninstall.sh')

    def test_only_pref_9000_and_9001_rules_removed_not_wanbox_named_tables(self):
        rules = [
            '0:\tfrom all lookup local',
            '9000:\tfrom all lookup 100',
            '9001:\tfrom all lookup 101',
            '12345:\tfrom all fwmark 0x123 lookup wanbox_backup',
            '22222:\tfrom all lookup main',
        ]
        deleted, _, r = self._execute(lambda m: [], rules)
        self.assertEqual(0, r.returncode, r.stderr)
        self.assertIn(9000, deleted)
        self.assertIn(9001, deleted)
        self.assertNotIn(12345, deleted, 'unrelated pref rule whose table name contains "wanbox" must not be deleted')
        self.assertNotIn(22222, deleted)
        self.assertNotIn(0, deleted)


if __name__ == '__main__':
    unittest.main()
