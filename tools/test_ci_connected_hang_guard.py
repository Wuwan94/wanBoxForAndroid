# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""Behavioral and static regression tests for CI emulator anti-hang guards."""
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

ROOT = Path(__file__).resolve().parents[1]
COMMON = str(ROOT / 'tools/ci/lib/connected_common.sh')
WORKFLOW = ROOT / '.github/workflows/verify-android.yml'


class ConnectedCommonBehaviorTest(unittest.TestCase):
    def test_run_bounded_kills_hanging_command_in_seconds_and_names_phase(self):
        script = f'''
source "{COMMON}"
ci_phase before_sleep
run_bounded 1 hung_probe -- bash -c 'sleep 30'
'''
        start = time.monotonic()
        proc = subprocess.run(['bash', '-c', script], capture_output=True, text=True, timeout=20)
        elapsed = time.monotonic() - start
        self.assertNotEqual(0, proc.returncode, proc.stdout + proc.stderr)
        self.assertLess(elapsed, 10, f"timeout guard took too long: {elapsed:.1f}s")
        self.assertIn('TIMEOUT after 1s at phase=hung_probe label=hung_probe', proc.stderr)
        self.assertIn('Command that hung:', proc.stderr)
        self.assertIn('phase=hung_probe', proc.stdout)

    def test_exit_trap_preserves_exit_code_and_writes_status_without_live_emulator(self):
        with tempfile.TemporaryDirectory() as tmp:
            script = f'''
source "{COMMON}"
export CONNECTED_MODE_TAG=unit
trap ci_on_exit EXIT
ci_phase unit_checkpoint
exit 7
'''
            proc = subprocess.run(['bash', '-c', script], cwd=tmp, capture_output=True, text=True, timeout=60)
            self.assertEqual(7, proc.returncode, proc.stdout + proc.stderr)
            status = (Path(tmp) / 'emulator-logs' / 'status-unit.txt').read_text()
            self.assertIn('exit_code=7', status)
            self.assertIn('last_phase=unit_checkpoint', status)


class WorkflowAntiHangStaticTest(unittest.TestCase):
    def test_steps_14_16_have_timeout_boot_timeout_and_always_log_artifact(self):
        text = WORKFLOW.read_text()
        import yaml
        wf = yaml.safe_load(text)
        steps = wf['jobs']['app']['steps']
        by_name = {s['name']: s for s in steps if 'name' in s}
        d = by_name['Validate database migrations and external control (debug)']
        r = by_name['Validate release database migrations']
        self.assertEqual(25, d['timeout-minutes'])
        self.assertEqual(25, r['timeout-minutes'])
        self.assertEqual(600, int(d['with']['emulator-boot-timeout']))
        self.assertEqual(600, int(r['with']['emulator-boot-timeout']))
        self.assertEqual('bash tools/ci/debug_device_tests.sh', d['with']['script'])
        self.assertEqual('bash tools/ci/release_device_tests.sh', r['with']['script'])
        u = by_name['Upload emulator and logcat evidence']
        self.assertIn('always()', u['if'])
        self.assertEqual('emulator-logcat-evidence', u['with']['name'])
        self.assertIn('emulator-logs', u['with']['path'])


if __name__ == '__main__':
    unittest.main()
