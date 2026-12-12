from __future__ import annotations

import hashlib
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

VALIDATOR = Path(__file__).with_name("preview8_debug_report_validator.py")
TEST_CLASS = "io.nekohasekai.sagernet.NodeToolbarPopupLayoutTest"
METHOD_WHITE = "nodePopupsKeepFirstRowBelowToolbarForWhiteThemeOnly"
METHOD_CUSTOM = "nodePopupsKeepFirstRowBelowToolbarWithCustomThemeFirst"
METHOD_CUSTOM_INIT_ONLY = "nodePopupsAfterCustomThemeInitializationOnly"
SCENES = (
    "more-search-collapsed",
    "plus-submenu",
    "node-card-popup",
    "more-search-expanded",
)
OVERLAP_MESSAGE = (
    "First popup row 'Update current subscription' overlaps the Toolbar: "
    "row=Rect(1, 2 - 3, 4) toolbar=Rect(0, 0 - 10, 2)"
)


class Preview8ReportValidatorTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory(prefix="preview8-report-validator-")
        self.root = Path(self.temp.name)
        self.invocation_id = "ci-run-1-attempt-1-test"
        self.junit_dir = self.root / "junit"
        self.junit_dir.mkdir()
        self.additional_dir = self.root / "additional"
        self.scenario_dir = self.additional_dir / "connected" / "node-toolbar-popups"
        self.scenario_dir.mkdir(parents=True)
        self.html_report = self.root / "NodeToolbarPopupLayoutTest.html"

    def tearDown(self) -> None:
        self.temp.cleanup()

    def write_reports(self, method: str, *, passed: bool, junit_cases: int = 1,
                      junit_failure: str = "", junit_error: str = "",
                      html_passed: bool | None = None) -> None:
        if html_passed is None:
            html_passed = passed
        failures = 1 if not passed and not junit_error else 0
        errors = 1 if junit_error else 0
        failure_xml = "" if passed else f"<failure>{junit_failure}</failure>"
        if junit_error:
            failure_xml = f"<error>{junit_error}</error>"
        cases = [
            f'<testcase name="{method}" classname="{TEST_CLASS}">{failure_xml}</testcase>'
        ]
        for index in range(junit_cases - 1):
            cases.append(f'<testcase name="extra{index}" classname="{TEST_CLASS}"/>')
        xml = (
            f'<testsuite name="{TEST_CLASS}" tests="{junit_cases}" failures="{failures}" '
            f'errors="{errors}" skipped="0">{"".join(cases)}</testsuite>'
        )
        (self.junit_dir / "TEST-emulator.xml").write_text(xml, encoding="utf-8")
        html_failures = 0 if html_passed else 1
        html_class = "success" if html_passed else "failures"
        html_status = "passed (1s)" if html_passed else "failed (1s)"
        html = (
            '<html><body><div id="tests"><div class="counter">1</div><p>tests</p></div>'
            f'<div id="failures"><div class="counter">{html_failures}</div><p>failures</p></div>'
            '<div id="skipped"><div class="counter">0</div><p>skipped</p></div>'
            '<table><tr><td>Test</td><td>emulator</td></tr>'
            f'<tr><td>{method}</td><td class="{html_class}">{html_status}</td></tr>'
            '</table></body></html>'
        )
        self.html_report.write_text(html, encoding="utf-8")

    def write_screenshot_metadata(self, name: str, *, captured_at: int = 1500) -> None:
        digest = hashlib.sha256(b"mock-webp").hexdigest()
        (self.scenario_dir / f"{name}.capture.txt").write_text(
            f"invocationId={self.invocation_id}\nsourceMethod=android.app.UiAutomation.takeScreenshot\n"
            f"captureStartedAtEpochMillis={captured_at - 10}\ncapturedAtEpochMillis={captured_at}\n"
            f"captureFinishedAtEpochMillis={captured_at + 10}\ncaptureStatus=success\nsha256={digest}\n",
            encoding="utf-8",
        )

    def write_success_outputs(self, themes: tuple[str, ...]) -> None:
        for theme in themes:
            for scene in SCENES:
                name = f"{theme}-{scene}"
                (self.scenario_dir / f"{name}.webp").write_bytes(b"mock-webp")
                self.write_screenshot_metadata(name)
                (self.scenario_dir / f"{name}.bounds.txt").write_text(
                    f"invocationId={self.invocation_id}\ngeometryCapturedAtEpochMillis=1490\n"
                    "screenshotCapturedAtEpochMillis=1500\n"
                    "api=35 locale=en-US\nfirstRowTopMinusToolbarBottom=19px\n",
                    encoding="utf-8",
                )

    def write_failure_outputs(self, name: str, message: str, *, captured: int = 1500,
                              failure_type: str = "java.lang.AssertionError",
                              negative_bounds: bool = False) -> None:
        (self.scenario_dir / f"{name}.webp").write_bytes(b"mock-webp")
        self.write_screenshot_metadata(name, captured_at=1400)
        if negative_bounds:
            (self.scenario_dir / f"{name}.bounds.txt").write_text(
                f"invocationId={self.invocation_id}\ngeometryCapturedAtEpochMillis=1390\n"
                "screenshotCapturedAtEpochMillis=1400\n"
                "api=35 locale=en-US\nfirstRowTopMinusToolbarBottom=-5px\n",
                encoding="utf-8",
            )
        (self.scenario_dir / f"{name}.failure.txt").write_text(
            f"invocationId={self.invocation_id}\nscreenshotName={name}\ncapturedAtEpochMillis={captured}\n"
            f"failureType={failure_type}\nfailureMessage={message}\n",
            encoding="utf-8",
        )

    def run_validator(self, *, case: str, method: str, exit_code: int,
                      expected: str, start: int = 1000, finish: int = 2000) -> tuple[int, dict[str, str], str]:
        command = [
            sys.executable, str(VALIDATOR),
            "--case-name", case,
            "--test-method", method,
            "--test-exit", str(exit_code),
            "--expected-outcome", expected,
            "--invocation-id", self.invocation_id,
            "--test-started-at-epoch-ms", str(start),
            "--test-finished-at-epoch-ms", str(finish),
            "--junit-dir", str(self.junit_dir),
            "--html-report", str(self.html_report),
            "--additional-output-dir", str(self.additional_dir),
        ]
        result = subprocess.run(command, capture_output=True, text=True, check=False)
        fields = dict(
            line.split("=", 1)
            for line in result.stdout.splitlines()
            if "=" in line
        )
        return result.returncode, fields, result.stderr

    def test_custom_first_success_requires_all_sixteen_screenshots_and_bounds(self) -> None:
        self.write_reports(METHOD_CUSTOM, passed=True)
        self.write_success_outputs(("custom", "white", "light-gray", "black"))
        status, fields, stderr = self.run_validator(
            case="debug-custom-first", method=METHOD_CUSTOM, exit_code=0,
            expected="custom_first_pass",
        )
        self.assertEqual((status, stderr), (0, ""))
        self.assertEqual(fields["expected_screenshots_found"], "16")
        self.assertEqual(fields["expected_bounds_found"], "16")
        self.assertEqual(fields["junit_actual_result"], "passed")
        self.assertEqual(fields["html_actual_result"], "passed")

    def test_custom_initialization_only_requires_white_screenshots_and_bounds(self) -> None:
        self.write_reports(METHOD_CUSTOM_INIT_ONLY, passed=True)
        self.write_success_outputs(("white",))
        status, fields, stderr = self.run_validator(
            case="debug-custom-init-only", method=METHOD_CUSTOM_INIT_ONLY, exit_code=0,
            expected="custom_init_only_pass",
        )
        self.assertEqual((status, stderr), (0, ""))
        self.assertEqual(fields["expected_screenshots_found"], "4")
        self.assertEqual(fields["expected_bounds_found"], "4")
        self.assertEqual(fields["junit_actual_result"], "passed")

    def test_white_overlap_requires_exact_target_scene_sidecar_and_negative_bounds(self) -> None:
        self.write_reports(
            METHOD_WHITE, passed=False,
            junit_failure=f"java.lang.AssertionError: {OVERLAP_MESSAGE}",
        )
        self.write_failure_outputs(
            "white-more-search-collapsed", OVERLAP_MESSAGE, negative_bounds=True,
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertEqual((status, stderr), (0, ""))
        self.assertEqual(fields["expected_white_overlap_evidence"], "1")
        self.assertEqual(fields["junit_exact_overlap_assertion"], "1")
        self.assertEqual(fields["failure_marker_found"], "1")
        self.assertEqual(fields["failure_screenshot_found"], "1")
        self.assertEqual(fields["expected_bounds_found"], "1")

    def test_same_assertion_in_later_white_scene_is_not_target_overlap(self) -> None:
        self.write_reports(
            METHOD_WHITE, passed=False,
            junit_failure=f"java.lang.AssertionError: {OVERLAP_MESSAGE}",
        )
        self.write_failure_outputs("white-plus-submenu", OVERLAP_MESSAGE, negative_bounds=True)
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertEqual((status, stderr), (0, ""))
        self.assertEqual(fields["expected_white_overlap_evidence"], "0")

    def test_junit_html_and_gradle_exit_must_agree(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("Gradle exit=1", stderr)

    def test_unexpected_extra_testcase_is_rejected(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True, junit_cases=2)
        self.write_success_outputs(("white",))
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("exactly one testcase", stderr)

    def test_successful_white_run_requires_each_screenshot_and_bounds(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        (self.scenario_dir / "white-plus-submenu.bounds.txt").unlink()
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["expected_screenshots_found"], "4")
        self.assertEqual(fields["expected_bounds_found"], "3")
        self.assertIn("white-plus-submenu.bounds.txt", stderr)

    def test_failure_sidecar_must_be_inside_current_invocation(self) -> None:
        self.write_reports(
            METHOD_WHITE, passed=False,
            junit_failure="java.lang.AssertionError: window was not found",
        )
        self.write_failure_outputs("white-more-search-collapsed", "window was not found", captured=900)
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("timestamp is outside", stderr)

    def test_success_screenshot_metadata_must_match_current_invocation(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        metadata = self.scenario_dir / "white-more-search-collapsed.capture.txt"
        metadata.write_text("invocationId=previous-run\ncapturedAtEpochMillis=1500\n", encoding="utf-8")
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("another invocation", stderr)

    def test_screenshot_sha256_must_match_the_webp_file(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        metadata = self.scenario_dir / "white-more-search-collapsed.capture.txt"
        metadata.write_text(
            metadata.read_text(encoding="utf-8").replace(hashlib.sha256(b"mock-webp").hexdigest(), "0" * 64),
            encoding="utf-8",
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("SHA-256 does not match", stderr)

    def test_screenshot_capture_method_must_be_the_ui_automation_source(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        metadata = self.scenario_dir / "white-more-search-collapsed.capture.txt"
        metadata.write_text(
            metadata.read_text(encoding="utf-8").replace(
                "android.app.UiAutomation.takeScreenshot", "unknown.capture.source",
            ),
            encoding="utf-8",
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("capture source", stderr)

    def test_screenshot_capture_interval_must_fit_the_test_invocation(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True)
        self.write_success_outputs(("white",))
        metadata = self.scenario_dir / "white-more-search-collapsed.capture.txt"
        metadata.write_text(
            metadata.read_text(encoding="utf-8").replace(
                "captureFinishedAtEpochMillis=1510", "captureFinishedAtEpochMillis=2001",
            ),
            encoding="utf-8",
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("outside the current instrumentation invocation", stderr)

    def test_overlap_bounds_must_match_current_screenshot_and_invocation(self) -> None:
        self.write_reports(
            METHOD_WHITE, passed=False,
            junit_failure=f"java.lang.AssertionError: {OVERLAP_MESSAGE}",
        )
        self.write_failure_outputs(
            "white-more-search-collapsed", OVERLAP_MESSAGE, negative_bounds=True,
        )
        bounds = self.scenario_dir / "white-more-search-collapsed.bounds.txt"
        bounds.write_text(
            bounds.read_text(encoding="utf-8").replace(self.invocation_id, "previous-run"),
            encoding="utf-8",
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("not time-associated", stderr)

    def test_junit_error_is_counted_but_never_accepted_as_expected_assertion(self) -> None:
        self.write_reports(
            METHOD_WHITE, passed=False,
            junit_error=f"java.lang.AssertionError: {OVERLAP_MESSAGE}",
        )
        self.write_failure_outputs(
            "white-more-search-collapsed", OVERLAP_MESSAGE, negative_bounds=True,
        )
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=1,
            expected="white_overlap_assertion",
        )
        self.assertEqual((status, stderr), (0, ""))
        self.assertEqual(fields["junit_failure_count"], "1")
        self.assertEqual(fields["junit_error_count"], "1")
        self.assertEqual(fields["junit_exact_overlap_assertion"], "0")
        self.assertEqual(fields["expected_white_overlap_evidence"], "0")

    def test_html_failure_cannot_be_reported_as_junit_success(self) -> None:
        self.write_reports(METHOD_WHITE, passed=True, html_passed=False)
        self.write_success_outputs(("white",))
        status, fields, stderr = self.run_validator(
            case="debug-white-only", method=METHOD_WHITE, exit_code=0,
            expected="white_overlap_assertion",
        )
        self.assertNotEqual(status, 0)
        self.assertEqual(fields["report_validation_failure"], "1")
        self.assertIn("Gradle exit=0", stderr)


if __name__ == "__main__":
    unittest.main()
