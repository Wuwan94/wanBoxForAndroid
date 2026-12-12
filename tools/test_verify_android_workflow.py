# @author 雾晚
# SPDX-License-Identifier: GPL-3.0-or-later
"""离线评估 verify-android.yml 的 if/needs：各类事件下 WebUI 证据是否真的会跑、会分开、不会被冒充。

不派发 workflow；真实派发步骤见 openspec/changes/verify-android-webui-evidence/tasks.md。
"""
from fnmatch import fnmatch
import importlib.util
import sys
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
WORKFLOW_PATH = ROOT / ".github/workflows/verify-android.yml"
PREVIEW_PATH = ROOT / ".github/workflows/preview.yml"
SPEC = importlib.util.spec_from_file_location("workflow_conditions", Path(__file__).with_name("workflow_conditions.py"))
wc = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
sys.modules.setdefault("workflow_conditions", wc)
SPEC.loader.exec_module(wc)

SAME_REPO = "Wuwan94/wanBoxForAndroid"
FORK = "someone-else/wanBoxForAndroid"

WEBUI_JOB = "webui-budget"
SUMMARY_JOB = "webui-evidence"
NODE_STEP = "Run WebUI behavior tests"
PROBE_STEP = "Check WebUI source and isolated probe (not a real package)"
PROBE_UPLOAD = "Upload WebUI source probe evidence"
BUILD_APP = "Build app"
EMULATOR = "Validate database migrations and external control (debug)"
BUILD_MODULE = "Build Magisk module"
MODULE_STEP = "Check actual plain module ZIP WebUI (--webui-only)"
MODULE_UPLOAD = "Upload actual module ZIP WebUI evidence"
SIGNED_STEP = "Build and test signed release variants"
MEASURE = "Measure download budget"
SUMMARY_STEP = "Summarize WebUI source probe and actual module ZIP evidence"
POPUP_JOB = "popup-debug-diagnostic"
POPUP_RECORD = "Record popup diagnostic step outcomes"
POPUP_UPLOAD = "Upload popup Debug order diagnostic evidence"
POPUP_DIAGNOSTIC_REF = "refs/heads/fix/preview8-popup-diagnostic-20261212"


def load():
    return wc.load_yaml(WORKFLOW_PATH.read_text(encoding="utf-8"))


def steps_of(workflow, job_id):
    return {step.get("name") or step.get("uses"): step for step in workflow["jobs"][job_id]["steps"]}


class ExpressionSemanticsTest(unittest.TestCase):
    """评估器本身按 GitHub 文档语义取值（期望值是手算的字面量）。"""

    def eval(self, expr, context, **functions):
        base = {"always": lambda: True, "success": lambda: True, "failure": lambda: False, "cancelled": lambda: False}
        base.update(functions)
        return wc.truthy(wc.evaluate(expr, context, base))

    def test_missing_input_is_not_equal_to_true_string(self):
        self.assertTrue(self.eval("${{ github.event.inputs.skip_app != 'true' }}", {"github": {"event": {}}}))

    def test_string_true_input_skips(self):
        ctx = {"github": {"event": {"inputs": {"skip_app": "true"}}}}
        self.assertFalse(self.eval("${{ github.event.inputs.skip_app != 'true' }}", ctx))

    def test_boolean_input_compares_against_boolean_literal(self):
        self.assertFalse(self.eval("inputs.closeout_evidence == true", {"inputs": {"closeout_evidence": False}}))
        self.assertTrue(self.eval("inputs.closeout_evidence == true", {"inputs": {"closeout_evidence": True}}))

    def test_precedence_and_status_function_detection(self):
        ctx = {"github": {"event_name": "pull_request"}}
        self.assertTrue(self.eval("${{ always() && (github.event_name == 'workflow_dispatch' || github.event_name == 'PULL_REQUEST') }}", ctx))
        self.assertTrue(wc.has_status_function("${{ always() && x }}"))
        self.assertFalse(wc.has_status_function("${{ github.event_name == 'pull_request' }}"))


class ParserCrossCheckTest(unittest.TestCase):
    def test_subset_parser_matches_pyyaml_when_available(self):
        try:
            import yaml  # noqa: PLC0415
        except ImportError:
            # CI 运行器可能没有 PyYAML；此时只断言子集解析器拿到了全部作业。
            self.assertIn(WEBUI_JOB, load()["jobs"])
            return
        reference = yaml.safe_load(WORKFLOW_PATH.read_text(encoding="utf-8"))
        ours = load()
        self.assertEqual(reference["jobs"], ours["jobs"])
        self.assertEqual(reference["permissions"], ours["permissions"])


class WorkflowScenarioTest(unittest.TestCase):
    def setUp(self):
        self.workflow = load()

    def run_scenario(self, event, **kwargs):
        return wc.simulate(self.workflow, wc.Scenario(event=event, **kwargs))

    def assert_webui_evidence_runs(self, result):
        webui = result[WEBUI_JOB]
        self.assertEqual("success", webui.result)
        for step in (NODE_STEP, PROBE_STEP, PROBE_UPLOAD):
            self.assertEqual("success", webui.steps[step], step)
        self.assertNotEqual("skipped", result[SUMMARY_JOB].result)
        self.assertEqual("success", result[SUMMARY_JOB].steps[SUMMARY_STEP])

    def test_same_repo_pr_runs_probe_real_zip_and_signed_steps(self):
        result = self.run_scenario("pull_request", head_repo=SAME_REPO)
        self.assert_webui_evidence_runs(result)
        app = result["app"]
        self.assertEqual("success", app.steps[MODULE_STEP])
        self.assertEqual("success", app.steps[MODULE_UPLOAD])
        self.assertEqual("success", app.steps[SIGNED_STEP])
        self.assertEqual("success", app.steps[MEASURE])

    def test_fork_pr_runs_webui_evidence_without_signed_steps_or_secrets(self):
        result = self.run_scenario("pull_request", head_repo=FORK)
        self.assert_webui_evidence_runs(result)
        app = result["app"]
        self.assertEqual("success", app.steps[MODULE_STEP])
        self.assertEqual("skipped", app.steps[SIGNED_STEP])
        self.assertEqual("skipped", app.steps[MEASURE])
        for job_id in (WEBUI_JOB, SUMMARY_JOB):
            self.assertNotIn("secrets.", repr(self.workflow["jobs"][job_id]))
        app_steps = steps_of(self.workflow, "app")
        for name in (BUILD_MODULE, MODULE_STEP, MODULE_UPLOAD):
            self.assertNotIn("secrets.", repr(app_steps[name]))

    def test_fork_keeps_read_only_permissions(self):
        self.assertEqual({"contents": "read"}, self.workflow["permissions"])
        for job_id, job in self.workflow["jobs"].items():
            permissions = job.get("permissions") or {}
            if isinstance(permissions, str):
                self.assertIn(permissions, ("read-all", "{}"), job_id)
            else:
                self.assertNotIn("write", permissions.values(), job_id)
        self.assertNotIn("pull_request_target", WORKFLOW_PATH.read_text(encoding="utf-8"))

    def test_main_dispatch_runs_full_webui_evidence(self):
        result = self.run_scenario("workflow_dispatch", ref="refs/heads/main")
        self.assert_webui_evidence_runs(result)
        self.assertEqual("success", result["app"].steps[MODULE_STEP])
        self.assertEqual("success", result["app"].steps[SIGNED_STEP])

    def test_branch_dispatch_runs_the_same_steps_as_main_dispatch(self):
        main = self.run_scenario("workflow_dispatch", ref="refs/heads/main")
        branch = self.run_scenario("workflow_dispatch", ref="refs/heads/wip/v3.0.20-p2-b")
        self.assertEqual({j: (r.result, r.steps) for j, r in main.items()},
                         {j: (r.result, r.steps) for j, r in branch.items()})
        self.assert_webui_evidence_runs(branch)

    def test_summary_records_event_ref_head_sha_and_run_link(self):
        run = steps_of(self.workflow, SUMMARY_JOB)[SUMMARY_STEP]
        text = repr(run)
        for needle in ("github.event_name", "github.ref", "github.event.pull_request.head.sha", "github.sha",
                       "github.run_id", "needs.app.result", "needs.webui-budget.result", "skip_app"):
            self.assertIn(needle, text)
        self.assertFalse(run.get("continue-on-error"))

    def test_skip_app_runs_probe_but_marks_real_zip_untested(self):
        result = self.run_scenario("workflow_dispatch", inputs={"skip_app": True})
        self.assertEqual("skipped", result["libcore"].result)
        self.assertEqual("skipped", result["app"].result)
        self.assert_webui_evidence_runs(result)

    def test_missing_apk_still_checks_the_real_module_zip(self):
        result = self.run_scenario("pull_request", head_repo=SAME_REPO, failing_steps={("app", BUILD_APP)})
        app = result["app"]
        self.assertEqual("failure", app.result)
        self.assertEqual("success", app.steps[BUILD_MODULE])
        self.assertEqual("success", app.steps[MODULE_STEP])
        self.assertEqual("success", app.steps[MODULE_UPLOAD])
        self.assert_webui_evidence_runs(result)

    def test_emulator_failure_with_module_built_still_checks_real_zip(self):
        for event, kwargs in (("pull_request", {"head_repo": FORK}), ("workflow_dispatch", {})):
            with self.subTest(event=event, **kwargs):
                result = self.run_scenario(event, failing_steps={("app", EMULATOR)}, **kwargs)
                app = result["app"]
                self.assertEqual("failure", app.steps[EMULATOR])
                self.assertEqual("success", app.steps[BUILD_MODULE])
                self.assertEqual("success", app.steps[MODULE_STEP])
                self.assertEqual("success", app.steps[MODULE_UPLOAD])
                self.assert_webui_evidence_runs(result)

    def test_module_not_generated_still_records_untested_evidence(self):
        result = self.run_scenario("workflow_dispatch",
                                   failing_steps={("app", BUILD_MODULE), ("app", MODULE_STEP)})
        app = result["app"]
        self.assertEqual("failure", app.result)
        self.assertEqual("failure", app.steps[MODULE_STEP])
        self.assertEqual("success", app.steps[MODULE_UPLOAD])
        self.assert_webui_evidence_runs(result)

    def test_libcore_failure_skips_app_but_summary_still_reports(self):
        result = self.run_scenario("pull_request", head_repo=SAME_REPO,
                                   failing_steps={("libcore", "Build native core")})
        self.assertEqual("failure", result["libcore"].result)
        self.assertEqual("skipped", result["app"].result)
        self.assert_webui_evidence_runs(result)

    def test_libcore_failure_still_runs_popup_diagnostic_summary_and_upload(self):
        result = self.run_scenario(
            "workflow_dispatch",
            ref=POPUP_DIAGNOSTIC_REF,
            inputs={"skip_app": True},
            failing_steps={("libcore", "Build native core")},
        )
        popup = result[POPUP_JOB]
        self.assertNotEqual("skipped", popup.result)
        self.assertEqual("skipped", popup.steps["actions/checkout@v5"])
        self.assertEqual("success", popup.steps[POPUP_RECORD])
        self.assertEqual("success", popup.steps[POPUP_UPLOAD])
        workflow = self.workflow["jobs"][POPUP_JOB]
        self.assertIn("always()", workflow["if"])
        self.assertEqual("libcore", workflow["needs"])
        record = steps_of(self.workflow, POPUP_JOB)[POPUP_RECORD]
        self.assertIn("LIBCORE_OUTCOME", record.get("env", {}))
        self.assertIn("evidence_collection_failure", record["run"])

    def test_sdk_preparation_failure_records_unrun_test_as_evidence_failure(self):
        result = self.run_scenario(
            "workflow_dispatch",
            ref=POPUP_DIAGNOSTIC_REF,
            inputs={"skip_app": True},
            failing_steps={(POPUP_JOB, "Prepare SDK and emulator")},
        )
        popup = result[POPUP_JOB]
        self.assertEqual("failure", popup.steps["Prepare SDK and emulator"])
        self.assertEqual("success", popup.steps[POPUP_RECORD])
        self.assertEqual("success", popup.steps[POPUP_UPLOAD])
        record = steps_of(self.workflow, POPUP_JOB)[POPUP_RECORD]
        self.assertIn("PREPARE_SDK_OUTCOME", record.get("env", {}))
        self.assertIn('pretest_failure="android_sdk_${PREPARE_SDK_OUTCOME}"', record["run"])
        self.assertIn("test_exit=not_run", record["run"])

    def test_webui_job_does_not_depend_on_libcore_or_app(self):
        self.assertFalse(self.workflow["jobs"][WEBUI_JOB].get("needs"))
        needs = self.workflow["jobs"][SUMMARY_JOB]["needs"]
        self.assertEqual({WEBUI_JOB, "app"}, set([needs] if isinstance(needs, str) else needs))


class EvidenceNamingTest(unittest.TestCase):
    def setUp(self):
        self.workflow = load()

    def test_probe_and_real_zip_have_distinct_commands_reports_and_artifacts(self):
        webui = steps_of(self.workflow, WEBUI_JOB)
        app = steps_of(self.workflow, "app")
        self.assertIn("tools/webui_evidence.py probe", webui[PROBE_STEP]["run"])
        self.assertIn("steps.node.outcome", repr(webui[PROBE_STEP]))
        self.assertIn("tools/webui_evidence.py module-zip", app[MODULE_STEP]["run"])
        self.assertIn("rootmodule/build/wanbox-root-module-arm64-v8a.zip", app[MODULE_STEP]["run"])
        self.assertEqual("webui-source-probe-evidence", webui[PROBE_UPLOAD]["with"]["name"])
        self.assertEqual("module-zip-webui-evidence", app[MODULE_UPLOAD]["with"]["name"])
        self.assertNotEqual(webui[PROBE_UPLOAD]["with"]["path"], app[MODULE_UPLOAD]["with"]["path"])
        self.assertEqual("error", webui[PROBE_UPLOAD]["with"]["if-no-files-found"])
        self.assertEqual("error", app[MODULE_UPLOAD]["with"]["if-no-files-found"])
        pattern = steps_of(self.workflow, SUMMARY_JOB)["Download WebUI evidence artifacts"]["with"]["pattern"]
        self.assertTrue(fnmatch("webui-source-probe-evidence", pattern))
        self.assertTrue(fnmatch("module-zip-webui-evidence", pattern))
        self.assertFalse(fnmatch("closeout-emulator-evidence", pattern))

    def test_node_results_are_kept_as_evidence(self):
        node = steps_of(self.workflow, WEBUI_JOB)[NODE_STEP]
        self.assertEqual("node", node.get("id"))
        self.assertIn("rootmodule/test_webui.mjs", node["run"])
        self.assertIn("--test-reporter-destination=webui-source-probe/", node["run"])

    def test_total_budget_and_source_hard_gate_are_kept(self):
        measure = steps_of(self.workflow, "app")[MEASURE]["run"]
        for needle in ("--apk", "--enforce-limit", "--baseline docs/rebuild/size-baseline.json",
                       "--webui-source rootmodule/package/webroot"):
            self.assertIn(needle, measure)

    def test_preview_candidate_checks_combined_package_against_plain_module_and_apk(self):
        preview = PREVIEW_PATH.read_text(encoding="utf-8")
        line = next(l for l in preview.splitlines() if "tools/size_budget.py" in l)
        self.assertIn("--module module-artifacts/wanbox-root-module-arm64-v8a.zip", line)
        self.assertIn("--bundle module-artifacts/wanbox-root-module-with-manager-arm64-v8a.zip", line)
        self.assertIn("--enforce-limit", line)


if __name__ == "__main__":
    unittest.main()
