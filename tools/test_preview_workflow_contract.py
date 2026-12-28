# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""Offline contract tests for preview candidate reuse and publish-only dispatches."""
import importlib.util
import hashlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW_PATH = ROOT / ".github/workflows/preview.yml"
SPEC = importlib.util.spec_from_file_location("workflow_conditions", Path(__file__).with_name("workflow_conditions.py"))
wc = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
sys.modules.setdefault("workflow_conditions", wc)
SPEC.loader.exec_module(wc)


def load_workflow():
    return wc.load_yaml(WORKFLOW_PATH.read_text(encoding="utf-8"))


def named_steps(job):
    return {step.get("name") or step.get("uses"): step for step in job.get("steps", [])}


class PreviewWorkflowCandidateReuseTests(unittest.TestCase):
    def setUp(self):
        self.workflow = load_workflow()
        self.jobs = self.workflow["jobs"]

    def test_dispatch_inputs_include_candidate_run_and_confirmed_manifest_hash(self):
        inputs = self.workflow["on"]["workflow_dispatch"]["inputs"]
        self.assertEqual("string", inputs["candidate_run_id"]["type"])
        self.assertIn("发布", inputs["candidate_run_id"]["description"])
        self.assertEqual("string", inputs["expected_checksums_sha256"]["type"])
        self.assertIn("SHA256SUMS", inputs["expected_checksums_sha256"]["description"])
        self.assertEqual("", inputs["expected_checksums_sha256"]["default"])

    def test_candidate_dispatch_builds_and_publish_dispatch_does_not_rebuild(self):
        candidate = wc.simulate(self.workflow, wc.Scenario(
            event="workflow_dispatch",
            ref="refs/heads/main",
            inputs={"publish_release": False, "cleanup_preview": False},
        ))
        self.assertEqual("success", candidate["libcore"].result)
        self.assertEqual("success", candidate["build"].result)
        self.assertEqual("success", candidate["benchmark"].result)
        self.assertEqual("skipped", candidate["publish"].result)

        publication = wc.simulate(self.workflow, wc.Scenario(
            event="workflow_dispatch",
            ref="refs/heads/main",
            inputs={"publish_release": True, "cleanup_preview": False},
        ))
        for build_job in ("libcore", "build", "benchmark"):
            self.assertEqual("skipped", publication[build_job].result, build_job)
        self.assertEqual("success", publication["publish"].result)
        self.assertEqual("skipped", publication["cleanup"].result)

    def test_candidate_dispatch_requires_exact_approved_sha_on_main(self):
        steps = named_steps(self.jobs["libcore"])
        step = steps["Verify approved main SHA for candidate build"]
        self.assertEqual(
            "github.event_name == 'workflow_dispatch' && inputs.cleanup_preview != true && inputs.publish_release != true",
            step["if"],
        )
        self.assertIn('[[ "$APPROVED_SHA" =~ ^[0-9a-f]{40}$ ]]', step["run"])
        self.assertIn('test "$GITHUB_REF" = refs/heads/main', step["run"])
        self.assertIn('test "$GITHUB_SHA" = "$APPROVED_SHA"', step["run"])

    def test_publish_job_is_independent_of_build_jobs_and_checks_exact_candidate_run(self):
        publish = self.jobs["publish"]
        self.assertNotIn("needs", publish, "publish-only dispatch must not depend on or rerun build jobs")
        self.assertIn("inputs.cleanup_preview != true", publish["if"])
        steps = named_steps(publish)
        validation_step = steps["Validate prior candidate run provenance"]
        self.assertEqual("${{ inputs.candidate_run_id }}", validation_step["env"]["CANDIDATE_RUN_ID"])
        validation = validation_step["run"]
        for required in (
            'candidate.get("head_sha") != approved_sha',
            'candidate.get("head_branch") != "main"',
            'candidate.get("event") != "workflow_dispatch"',
            'candidate.get("status") != "completed"',
            'candidate.get("conclusion") != "success"',
            'candidate.get("created_at", "") >= current.get("created_at", "")',
            'item.get("name") == "preview-candidate"',
            '"Native Build (LibCore)"',
            '"Build OSS APK"',
            '"Candidate cold-start measurement (emulator only)"',
            'conclusions.get(name) != "success" for name in required',
            'conclusions.get("Publish Preview Release") != "skipped"',
        ):
            self.assertIn(required, validation)

    def test_publish_downloads_pinned_artifact_and_checks_user_confirmed_hash(self):
        publish = self.jobs["publish"]
        steps = named_steps(publish)
        download = steps["Download the previously reviewed candidate from the exact candidate run"]
        self.assertRegex(download["uses"], r"^actions/download-artifact@[0-9a-f]{40}$")
        self.assertEqual("preview-candidate", download["with"]["name"])
        self.assertEqual("${{ inputs.candidate_run_id }}", download["with"]["run-id"])
        self.assertEqual("${{ github.token }}", download["with"]["github-token"])

        verification = steps["Verify candidate provenance and confirmed manifest"]["run"]
        self.assertIn('[[ "$EXPECTED_CHECKSUMS_SHA256" =~ ^[0-9a-f]{64}$ ]]', verification)
        self.assertIn('actual=$(sha256sum candidate/SHA256SUMS | awk \'{print $1}\')', verification)
        self.assertIn('test "$actual" = "$EXPECTED_CHECKSUMS_SHA256"', verification)
        self.assertIn('sha256sum --check SHA256SUMS', verification)
        self.assertIn('--run-id "$CANDIDATE_RUN_ID"', verification)
        self.assertNotIn('--run-id "$GITHUB_RUN_ID"', verification)

    def test_missing_or_mismatched_review_inputs_fail_closed(self):
        steps = named_steps(self.jobs["publish"])
        approved_step = steps["Verify exact reviewed main SHA"]["run"]
        base_env = dict(os.environ, GITHUB_EVENT_NAME="workflow_dispatch", GITHUB_REF="refs/heads/main")
        approved_sha = "a" * 40
        valid = subprocess.run(
            ["bash", "-c", approved_step], capture_output=True, text=True,
            env=dict(base_env, APPROVED_SHA=approved_sha, GITHUB_SHA=approved_sha),
        )
        self.assertEqual(0, valid.returncode, valid.stderr)
        missing_sha = subprocess.run(
            ["bash", "-c", approved_step], capture_output=True, text=True,
            env=dict(base_env, APPROVED_SHA="", GITHUB_SHA=approved_sha),
        )
        self.assertNotEqual(0, missing_sha.returncode)

        candidate_run_check = steps["Validate prior candidate run provenance"]["run"]
        missing_run = subprocess.run(
            ["bash", "-c", candidate_run_check], capture_output=True, text=True,
            env=dict(os.environ, GITHUB_REPOSITORY="fixture/repo", GH_TOKEN="unused",
                     CANDIDATE_RUN_ID="", APPROVED_SHA=approved_sha, CURRENT_RUN_ID="123"),
        )
        self.assertNotEqual(0, missing_run.returncode)
        self.assertIn("numeric successful candidate run ID", missing_run.stderr)

        manifest_check = steps["Verify candidate provenance and confirmed manifest"]["run"]
        missing_hash = subprocess.run(
            ["bash", "-c", manifest_check], capture_output=True, text=True,
            env=dict(os.environ, EXPECTED_CHECKSUMS_SHA256=""),
        )
        self.assertNotEqual(0, missing_hash.returncode)
        self.assertIn("lowercase SHA-256 digest", missing_hash.stdout)

        with tempfile.TemporaryDirectory() as temporary:
            candidate = Path(temporary) / "candidate"
            candidate.mkdir()
            (candidate / "SHA256SUMS").write_text("fixture manifest\n", encoding="ascii")
            mismatch = subprocess.run(
                ["bash", "-c", manifest_check], cwd=temporary,
                capture_output=True, text=True,
                env=dict(os.environ, EXPECTED_CHECKSUMS_SHA256=hashlib.sha256(b"other manifest").hexdigest()),
            )
            self.assertNotEqual(0, mismatch.returncode)
            self.assertIn("candidate manifest differs", mismatch.stdout)


if __name__ == "__main__":
    unittest.main()
