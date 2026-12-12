#!/usr/bin/env python3
"""Fail-closed validation for the temporary popup Debug diagnostic artifacts."""

from __future__ import annotations

import argparse
import hashlib
from html.parser import HTMLParser
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

THEMES_BY_CASE = {
    "debug-white-only": ("white",),
    "debug-custom-init-only": ("white",),
    "debug-custom-first": ("custom", "white", "light-gray", "black"),
}
SCENES = (
    "more-search-collapsed",
    "plus-submenu",
    "node-card-popup",
    "more-search-expanded",
)
EXPECTED_ASSERTION_PREFIX = "First popup row 'Update current subscription' overlaps the Toolbar: row="
MAX_EVIDENCE_ASSOCIATION_MS = 30_000


class ReportHTMLParser(HTMLParser):
    """Read Gradle's class report summary counters and per-test status row."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.counters: dict[str, int] = {}
        self.counter_id: str | None = None
        self.counter_text = ""
        self.reading_counter = False
        self.in_row = False
        self.current_cell: dict[str, str] | None = None
        self.current_row: list[dict[str, str]] = []
        self.rows: list[list[dict[str, str]]] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        values = dict(attrs)
        if tag == "div":
            if values.get("id") in {"tests", "failures", "skipped"}:
                self.counter_id = values["id"]
            if "counter" in (values.get("class") or "").split() and self.counter_id:
                self.reading_counter = True
                self.counter_text = ""
        elif tag == "tr":
            self.in_row = True
            self.current_row = []
        elif tag == "td" and self.in_row:
            self.current_cell = {"class": values.get("class") or "", "text": ""}

    def handle_data(self, data: str) -> None:
        if self.reading_counter:
            self.counter_text += data
        if self.current_cell is not None:
            self.current_cell["text"] += data

    def handle_endtag(self, tag: str) -> None:
        if tag == "td" and self.current_cell is not None:
            self.current_cell["text"] = self.current_cell["text"].strip()
            self.current_row.append(self.current_cell)
            self.current_cell = None
        elif tag == "tr" and self.in_row:
            self.rows.append(self.current_row)
            self.current_row = []
            self.in_row = False
        elif tag == "div":
            if self.reading_counter and self.counter_id:
                value = self.counter_text.strip()
                if value.isdigit():
                    self.counters[self.counter_id] = int(value)
                self.reading_counter = False
            elif self.counter_id:
                self.counter_id = None


def key_value_file(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            values[key] = value
    return values


def screenshot_capture_time(
    output: Path,
    screenshot_name: str,
    *,
    invocation_id: str,
    started_at_epoch_ms: int,
    finished_at_epoch_ms: int,
) -> int:
    metadata_paths = list(output.rglob(f"{screenshot_name}.capture.txt"))
    if len(metadata_paths) != 1:
        raise ValueError(f"expected exactly one screenshot metadata file: {screenshot_name}.capture.txt")
    screenshot_paths = list(output.rglob(f"{screenshot_name}.webp"))
    if len(screenshot_paths) != 1 or metadata_paths[0].parent != screenshot_paths[0].parent:
        raise ValueError(f"screenshot metadata does not identify one matching image: {screenshot_name}.webp")
    metadata = key_value_file(metadata_paths[0])
    if metadata.get("invocationId") != invocation_id:
        raise ValueError(f"screenshot belongs to another invocation: {screenshot_name}.capture.txt")
    if metadata.get("sourceMethod") != "android.app.UiAutomation.takeScreenshot":
        raise ValueError(f"screenshot capture source is missing or unexpected: {screenshot_name}")
    if metadata.get("captureStatus") != "success":
        raise ValueError(f"screenshot capture did not complete successfully: {screenshot_name}")
    try:
        capture_started = int(metadata["captureStartedAtEpochMillis"])
        captured_at = int(metadata["capturedAtEpochMillis"])
        capture_finished = int(metadata["captureFinishedAtEpochMillis"])
    except (KeyError, ValueError) as error:
        raise ValueError(f"screenshot capture interval metadata is incomplete: {screenshot_name}") from error
    if not (
        started_at_epoch_ms <= capture_started <= captured_at <= capture_finished <= finished_at_epoch_ms
    ):
        raise ValueError(f"screenshot capture interval is outside the current instrumentation invocation: {screenshot_name}")
    actual_hash = hashlib.sha256(screenshot_paths[0].read_bytes()).hexdigest()
    if metadata.get("sha256") != actual_hash:
        raise ValueError(f"screenshot SHA-256 does not match the image: {screenshot_name}")
    return captured_at


def validate_bounds_association(
    path: Path,
    *,
    invocation_id: str,
    started_at_epoch_ms: int,
    finished_at_epoch_ms: int,
    screenshot_captured_at_epoch_ms: int,
) -> bool:
    values = key_value_file(path)
    if values.get("invocationId") != invocation_id:
        return False
    try:
        geometry_captured_at = int(values["geometryCapturedAtEpochMillis"])
        screenshot_captured_at = int(values["screenshotCapturedAtEpochMillis"])
    except (KeyError, ValueError):
        return False
    if screenshot_captured_at != screenshot_captured_at_epoch_ms:
        return False
    if not started_at_epoch_ms <= geometry_captured_at <= finished_at_epoch_ms:
        return False
    return (
        geometry_captured_at <= screenshot_captured_at
        and screenshot_captured_at - geometry_captured_at <= MAX_EVIDENCE_ASSOCIATION_MS
    )


def bounds_gap(path: Path) -> int | None:
    if not path.is_file() or path.stat().st_size == 0:
        return None
    text = path.read_text(encoding="utf-8", errors="replace")
    api = re.search(r"(?:^|\s)api=(\d+)(?:\s|$)", text)
    gap = re.search(r"firstRowTopMinusToolbarBottom=(-?\d+)px", text)
    if not api or api.group(1) != "35" or not gap:
        return None
    return int(gap.group(1))


def valid_bounds(path: Path, *, expected_overlap: bool = False) -> bool:
    value = bounds_gap(path)
    if value is None:
        return False
    return value < 0 if expected_overlap else value >= 0


def parse_junit(xml_paths: list[Path], test_method: str) -> tuple[str, ET.Element | None, str, int, int]:
    if not xml_paths:
        raise ValueError("no JUnit XML files found")
    cases: list[ET.Element] = []
    for path in xml_paths:
        root = ET.parse(path).getroot()
        if root.tag != "testsuite":
            raise ValueError(f"unexpected JUnit root element in {path.name}: {root.tag}")
        suite_cases = root.findall("testcase")
        counts = {
            "tests": len(suite_cases),
            "failures": sum(len(case.findall("failure")) for case in suite_cases),
            "errors": sum(len(case.findall("error")) for case in suite_cases),
            "skipped": sum(len(case.findall("skipped")) for case in suite_cases),
        }
        for key, actual in counts.items():
            reported = root.get(key)
            if reported is not None and int(reported) != actual:
                raise ValueError(f"JUnit {path.name} {key}={reported}, testcase elements={actual}")
        cases.extend(suite_cases)

    targets = [case for case in cases if case.get("name") == test_method]
    if len(targets) != 1:
        raise ValueError(f"expected exactly one testcase named {test_method}; found {len(targets)}")
    if len(cases) != 1:
        raise ValueError(f"expected exactly one testcase in the focused invocation; found {len(cases)}")
    target = targets[0]
    if target.get("classname") != "io.nekohasekai.sagernet.NodeToolbarPopupLayoutTest":
        raise ValueError(f"unexpected target testcase class: {target.get('classname')}")

    failed_cases = [case for case in cases if case.findall("failure") or case.findall("error")]
    skipped = sum(len(case.findall("skipped")) for case in cases)
    target_failures = target.findall("failure")
    target_errors = target.findall("error")
    if skipped:
        raise ValueError(f"focused target testcase was skipped ({skipped} skipped)")
    if not failed_cases:
        return "passed", target, "", 0, 0
    if len(failed_cases) != 1 or failed_cases[0] is not target:
        raise ValueError("JUnit contains a failure outside the single target testcase")
    if len(target_failures) + len(target_errors) != 1:
        raise ValueError("target testcase must contain exactly one failure or error")
    failure = (target_failures or target_errors)[0]
    raw = (failure.text or "").strip()
    first_line = raw.splitlines()[0].strip() if raw else ""
    return "failed", target, first_line, len(target_failures) + len(target_errors), len(target_errors)


def parse_html(path: Path, test_method: str) -> tuple[str, ReportHTMLParser]:
    parser = ReportHTMLParser()
    parser.feed(path.read_text(encoding="utf-8", errors="replace"))
    matches = [row for row in parser.rows if len(row) >= 2 and row[0]["text"] == test_method]
    if len(matches) != 1:
        raise ValueError(f"expected exactly one HTML row for {test_method}; found {len(matches)}")
    if parser.counters.get("tests") != 1 or parser.counters.get("skipped") != 0:
        raise ValueError(f"unexpected HTML test/skip counters: {parser.counters}")
    status_class = matches[0][1]["class"].split()
    status_text = matches[0][1]["text"].lower()
    if "success" in status_class and status_text.startswith("passed"):
        result = "passed"
        if parser.counters.get("failures") != 0:
            raise ValueError(f"HTML row says passed but summary counters disagree: {parser.counters}")
    elif "failures" in status_class and status_text.startswith("failed"):
        result = "failed"
        if parser.counters.get("failures") != 1:
            raise ValueError(f"HTML row says failed but summary counters disagree: {parser.counters}")
    else:
        raise ValueError(f"unrecognized HTML test status: class={status_class}, text={status_text!r}")
    return result, parser


def run(args: argparse.Namespace) -> dict[str, str]:
    output = Path(args.additional_output_dir)
    themes = THEMES_BY_CASE[args.case_name]
    expected_names = [f"{theme}-{scene}" for theme in themes for scene in SCENES]
    primary_name = f"{themes[0]}-more-search-collapsed"
    screenshots = {name: list(output.rglob(f"{name}.webp")) for name in expected_names}
    bounds = {name: list(output.rglob(f"{name}.bounds.txt")) for name in expected_names}
    screenshot_count = sum(len(paths) == 1 and paths[0].is_file() and paths[0].stat().st_size > 0
                           for paths in screenshots.values())
    bounds_file_count = sum(len(paths) == 1 and paths[0].is_file() and paths[0].stat().st_size > 0
                            for paths in bounds.values())
    geometry_count = sum(len(paths) == 1 and bounds_gap(paths[0]) is not None for paths in bounds.values())
    primary_screenshot_found = int(
        len(screenshots[primary_name]) == 1
        and screenshots[primary_name][0].is_file()
        and screenshots[primary_name][0].stat().st_size > 0
    )

    result: dict[str, str] = {
        "junit_method_found": "0",
        "junit_actual_result": "invalid",
        "junit_total_cases": "0",
        "junit_failure_count": "0",
        "junit_error_count": "0",
        "junit_exact_overlap_assertion": "0",
        "html_report_found": "0",
        "html_actual_result": "invalid",
        "screenshot_found": str(primary_screenshot_found),
        "screenshot_metadata_found": "0",
        "expected_screenshot_metadata_count": str(len(expected_names)),
        "geometry_found": str(int(geometry_count > 0)),
        "expected_screenshots_found": str(screenshot_count),
        "expected_bounds_found": str(bounds_file_count),
        "expected_screenshot_count": str(len(expected_names)),
        "expected_bounds_count": str(len(expected_names)),
        "failure_marker_found": "0",
        "failure_screenshot_found": "0",
        "expected_white_overlap_evidence": "0",
        "report_validation_failure": "0",
    }
    args.validation_values = result

    xml_paths = sorted(Path(args.junit_dir).rglob("TEST-*.xml"))
    junit_result, target, junit_first_line, junit_failure_count, junit_error_count = parse_junit(
        xml_paths, args.test_method
    )
    result.update({
        "junit_method_found": "1",
        "junit_actual_result": junit_result,
        "junit_total_cases": "1",
        "junit_failure_count": str(junit_failure_count),
        "junit_error_count": str(junit_error_count),
        "junit_exact_overlap_assertion": str(int(
            junit_result == "failed"
            and junit_failure_count == 1
            and junit_error_count == 0
            and junit_first_line.startswith("java.lang.AssertionError: " + EXPECTED_ASSERTION_PREFIX)
            and " toolbar=Rect(" in junit_first_line
        )),
    })

    html_result, _ = parse_html(Path(args.html_report), args.test_method)
    result.update({"html_report_found": "1", "html_actual_result": html_result})

    status_result = "passed" if args.test_exit == 0 else "failed"
    if junit_result != status_result or html_result != status_result:
        raise ValueError(
            f"Gradle exit={args.test_exit} but JUnit={junit_result} and HTML={html_result}"
        )

    marker_paths = sorted(output.rglob("*.failure.txt"))
    if args.test_exit == 0:
        if marker_paths:
            raise ValueError(f"successful invocation contains failure sidecars: {[p.name for p in marker_paths]}")
        for name in expected_names:
            if len(screenshots[name]) != 1 or not screenshots[name][0].is_file() or screenshots[name][0].stat().st_size == 0:
                raise ValueError(f"missing or duplicate expected screenshot: {name}.webp")
            screenshot_time = screenshot_capture_time(
                output,
                name,
                invocation_id=args.invocation_id,
                started_at_epoch_ms=args.test_started_at_epoch_ms,
                finished_at_epoch_ms=args.test_finished_at_epoch_ms,
            )
            result["screenshot_metadata_found"] = str(int(result["screenshot_metadata_found"]) + 1)
            if len(bounds[name]) != 1 or not valid_bounds(bounds[name][0]):
                raise ValueError(f"missing, duplicate, or invalid expected bounds: {name}.bounds.txt")
            if not validate_bounds_association(
                bounds[name][0],
                invocation_id=args.invocation_id,
                started_at_epoch_ms=args.test_started_at_epoch_ms,
                finished_at_epoch_ms=args.test_finished_at_epoch_ms,
                screenshot_captured_at_epoch_ms=screenshot_time,
            ):
                raise ValueError(f"bounds are not time-associated with this invocation's screenshot: {name}")
    else:
        if len(marker_paths) != 1:
            raise ValueError(f"failed invocation must have exactly one failure sidecar; found {len(marker_paths)}")
        marker = marker_paths[0]
        marker_values = key_value_file(marker)
        screenshot_name = marker_values.get("screenshotName", "")
        valid_scene = screenshot_name in expected_names and marker.name == f"{screenshot_name}.failure.txt"
        if not valid_scene:
            raise ValueError(f"failure sidecar does not identify an expected scene: {marker.name}")
        screenshot_matches = list(output.rglob(f"{screenshot_name}.webp"))
        if len(screenshot_matches) != 1 or not screenshot_matches[0].is_file() or screenshot_matches[0].stat().st_size == 0:
            raise ValueError(f"failure sidecar has no unique, non-empty matching screenshot: {screenshot_name}.webp")
        if marker_values.get("invocationId") != args.invocation_id:
            raise ValueError("failure sidecar belongs to another instrumentation invocation")
        captured = int(marker_values.get("capturedAtEpochMillis", "0"))
        if not args.test_started_at_epoch_ms <= captured <= args.test_finished_at_epoch_ms:
            raise ValueError("failure sidecar timestamp is outside the current instrumentation invocation")
        screenshot_time = screenshot_capture_time(
            output,
            screenshot_name,
            invocation_id=args.invocation_id,
            started_at_epoch_ms=args.test_started_at_epoch_ms,
            finished_at_epoch_ms=args.test_finished_at_epoch_ms,
        )
        if captured < screenshot_time or captured - screenshot_time > MAX_EVIDENCE_ASSOCIATION_MS:
            raise ValueError("failure sidecar is not time-associated with its screenshot")
        result["screenshot_metadata_found"] = "1"
        result.update({"failure_marker_found": "1", "failure_screenshot_found": "1"})
        if args.expected_outcome == "white_overlap_assertion" and screenshot_name == "white-more-search-collapsed":
            message = marker_values.get("failureMessage", "")
            bounds_matches = list(output.rglob("white-more-search-collapsed.bounds.txt"))
            if result["junit_exact_overlap_assertion"] == "1":
                exact_sidecar = (
                    marker_values.get("failureType") == "java.lang.AssertionError"
                    and message.startswith(EXPECTED_ASSERTION_PREFIX)
                    and " toolbar=Rect(" in message
                    and junit_first_line == f"java.lang.AssertionError: {message}"
                )
                if not exact_sidecar or len(bounds_matches) != 1 or not valid_bounds(
                    bounds_matches[0], expected_overlap=True
                ):
                    raise ValueError("exact white overlap assertion is missing its matching sidecar or negative bounds")
                if not validate_bounds_association(
                    bounds_matches[0],
                    invocation_id=args.invocation_id,
                    started_at_epoch_ms=args.test_started_at_epoch_ms,
                    finished_at_epoch_ms=args.test_finished_at_epoch_ms,
                    screenshot_captured_at_epoch_ms=screenshot_time,
                ):
                    raise ValueError("negative bounds are not time-associated with this invocation's screenshot")
                result["expected_white_overlap_evidence"] = "1"

    return result


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--case-name", required=True, choices=tuple(THEMES_BY_CASE))
    parser.add_argument("--test-method", required=True)
    parser.add_argument("--test-exit", required=True, type=int)
    parser.add_argument("--expected-outcome", required=True)
    parser.add_argument("--invocation-id", required=True)
    parser.add_argument("--test-started-at-epoch-ms", required=True, type=int)
    parser.add_argument("--test-finished-at-epoch-ms", required=True, type=int)
    parser.add_argument("--junit-dir", required=True)
    parser.add_argument("--html-report", required=True)
    parser.add_argument("--additional-output-dir", required=True)
    args = parser.parse_args()
    try:
        values = run(args)
    except (OSError, ET.ParseError, ValueError) as error:
        print(f"report_validator_error={error}", file=sys.stderr)
        for key, value in getattr(args, "validation_values", {}).items():
            print(f"{key}={value}")
        print("report_validation_failure=1")
        return 1
    for key, value in values.items():
        print(f"{key}={value}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
