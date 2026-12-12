#!/usr/bin/env bash
set -uo pipefail
case_name=${1:?Usage: $0 debug-white-only|debug-custom-init-only|debug-custom-first}
case "$case_name" in
  debug-white-only)
    test_method=nodePopupsKeepFirstRowBelowToolbarForWhiteThemeOnly
    expected_outcome=white_control_pass
    ;;
  debug-custom-init-only)
    test_method=nodePopupsAfterCustomThemeInitializationOnly
    expected_outcome=custom_init_only_pass
    ;;
  debug-custom-first)
    test_method=nodePopupsKeepFirstRowBelowToolbarWithCustomThemeFirst
    expected_outcome=custom_first_pass
    ;;
  *)
    echo "Unknown popup diagnostic case: $case_name" >&2
    exit 2
    ;;
esac

invocation_id="${GITHUB_RUN_ID:-local}-${GITHUB_RUN_ATTEMPT:-0}-${case_name}-$(date +%s%N)-$$"
output_dir="${PREVIEW8_DIAGNOSTIC_OUTPUT_DIR:-popup-debug-diagnostic/${case_name}}"
case "$output_dir" in
  popup-debug-diagnostic/*) ;;
  *) echo "Diagnostic output directory must be under popup-debug-diagnostic/: $output_dir" >&2; exit 2 ;;
esac
output_leaf=${output_dir#popup-debug-diagnostic/}
case "$output_leaf" in
  ''|.|..|*/*) echo "Diagnostic output directory must be one case subdirectory: $output_dir" >&2; exit 2 ;;
esac
if [ -L popup-debug-diagnostic ]; then
  echo "Diagnostic output root must not be a symlink" >&2
  exit 2
fi
rm -rf -- "$output_dir"
mkdir -p "$output_dir"
environment_capture_failure=0
adb_unavailable=0
artifact_copy_failure=0
test_artifacts_found=0
logcat_clear_status=not_run
capture_phase=after_instrumentation
gradle_task_started_at_epoch_ms=not_run
gradle_task_finished_at_epoch_ms=not_run
test_started_at_epoch_ms=not_run
test_finished_at_epoch_ms=not_run
capture_command() {
  local evidence_file="$1"
  local label="$2"
  local command_status=0
  local command_started_at_epoch_ms
  local command_finished_at_epoch_ms
  local command_text
  shift 2
  printf -v command_text '%q ' "$@"
  command_text=${command_text% }
  command_started_at_epoch_ms=$(date +%s%3N)
  if "$@" > "$output_dir/environment/$evidence_file" 2>&1; then
    :
  else
    command_status=$?
    environment_capture_failure=1
  fi
  command_finished_at_epoch_ms=$(date +%s%3N)
  printf '%s_exit=%s\n%s_started_at_epoch_ms=%s\n%s_finished_at_epoch_ms=%s\n%s_command_text=%s\n' \
    "$label" "$command_status" "$label" "$command_started_at_epoch_ms" \
    "$label" "$command_finished_at_epoch_ms" "$label" "$command_text" \
    >> "$output_dir/environment/capture-status.txt"
}

capture_status_value() {
  local key="$1"
  awk -F= -v wanted="$key" '$1 == wanted { sub(/^[^=]*=/, ""); print; exit }' \
    "$output_dir/environment/capture-status.txt"
}

write_capture_metadata() {
  local artifact="$1"
  local source_label="$2"
  local pull_label="${3:-}"
  local evidence_path="$output_dir/environment/$artifact"
  local metadata_path="$evidence_path.capture.txt"
  local sha256=missing
  if [ -f "$evidence_path" ]; then sha256=$(sha256sum "$evidence_path" | awk '{ print $1 }'); fi
  {
    printf 'invocation_id=%s\ncapture_phase=%s\nartifact=%s\nsource_command=%s\n' \
      "$invocation_id" "$capture_phase" "$artifact" "$source_label"
    printf 'source_started_at_epoch_ms=%s\nsource_finished_at_epoch_ms=%s\nsource_exit=%s\n' \
      "$(capture_status_value "${source_label}_started_at_epoch_ms")" \
      "$(capture_status_value "${source_label}_finished_at_epoch_ms")" \
      "$(capture_status_value "${source_label}_exit")"
    printf 'source_command_text=%s\n' "$(capture_status_value "${source_label}_command_text")"
    if [ -n "$pull_label" ]; then
      printf 'pull_command=%s\npull_started_at_epoch_ms=%s\npull_finished_at_epoch_ms=%s\npull_exit=%s\n' \
        "$pull_label" "$(capture_status_value "${pull_label}_started_at_epoch_ms")" \
        "$(capture_status_value "${pull_label}_finished_at_epoch_ms")" \
        "$(capture_status_value "${pull_label}_exit")"
      printf 'pull_command_text=%s\n' "$(capture_status_value "${pull_label}_command_text")"
    else
      printf 'pull_command=none\npull_started_at_epoch_ms=not_applicable\npull_finished_at_epoch_ms=not_applicable\npull_exit=not_applicable\npull_command_text=not_applicable\n'
    fi
    printf 'sha256=%s\nmetadata_written_at_epoch_ms=%s\n' "$sha256" "$(date +%s%3N)"
  } > "$metadata_path"
}

validate_command_output_manifests() {
  python3 - "$output_dir/environment" "$invocation_id" "$capture_phase" \
    > "$output_dir/environment/command-output-validation.txt" \
    2> "$output_dir/environment/command-output-validation.log" <<'PY'
import hashlib
from pathlib import Path
import sys

environment = Path(sys.argv[1])
expected_id, expected_phase = sys.argv[2:]
status = {}
for line in (environment / "capture-status.txt").read_text(encoding="utf-8", errors="replace").splitlines():
    key, separator, value = line.partition("=")
    if separator:
        status[key] = value

def fail(message):
    raise SystemExit(message)

def number(values, key):
    value = values.get(key, "")
    if not value.isdigit():
        fail(f"Missing or invalid command timestamp: {key}")
    return int(value)

if status.get("invocation_id") != expected_id or status.get("capture_phase") != expected_phase:
    fail("Command-output status does not identify the current invocation and phase")
capture_started = number(status, "capture_started_at_epoch_ms")
capture_finished = number(status, "capture_finished_at_epoch_ms")
if capture_finished < capture_started:
    fail("Command-output capture window is reversed")

commands = (
    ("logcat.txt", "logcat"),
    ("window-windows.txt", "window_dump"),
    ("activity-activities.txt", "activity_dump"),
    ("screencap.txt", "screen_capture"),
    ("screencap-pull.txt", "screen_pull"),
    ("uiautomator-dump.txt", "hierarchy_dump"),
    ("uiautomator-pull.txt", "hierarchy_pull"),
)
for filename, label in commands:
    evidence = environment / filename
    metadata_path = Path(str(evidence) + ".capture.txt")
    if not evidence.is_file() or not metadata_path.is_file():
        fail(f"Missing command output or metadata: {filename}")
    metadata = {}
    for line in metadata_path.read_text(encoding="utf-8", errors="replace").splitlines():
        key, separator, value = line.partition("=")
        if separator:
            metadata[key] = value
    if (metadata.get("invocation_id") != expected_id or
            metadata.get("capture_phase") != expected_phase or
            metadata.get("artifact") != filename or
            metadata.get("source_command") != label):
        fail(f"Command-output metadata has the wrong invocation, phase, artifact, or command: {filename}")
    started = number(status, f"{label}_started_at_epoch_ms")
    finished = number(status, f"{label}_finished_at_epoch_ms")
    command_text = status.get(f"{label}_command_text", "")
    if status.get(f"{label}_exit") != "0":
        fail(f"Device command failed for output: {filename}")
    if not command_text or started < capture_started or finished < started or finished > capture_finished:
        fail(f"Device command time or command text is invalid: {filename}")
    if (metadata.get("source_started_at_epoch_ms") != str(started) or
            metadata.get("source_finished_at_epoch_ms") != str(finished) or
            metadata.get("source_exit") != "0" or
            metadata.get("source_command_text") != command_text or
            metadata.get("pull_command") != "none"):
        fail(f"Device command metadata does not match its status record: {filename}")
    written = number(metadata, "metadata_written_at_epoch_ms")
    if written < finished or written > capture_finished:
        fail(f"Command-output metadata timestamp is outside capture: {filename}")
    actual_hash = hashlib.sha256(evidence.read_bytes()).hexdigest()
    if metadata.get("sha256") != actual_hash:
        fail(f"Command-output SHA-256 does not match: {filename}")

print(f"Validated {len(commands)} device command outputs")
PY
}

capture_environment() {
  mkdir -p "$output_dir/environment"
  capture_started_at_epoch_ms=$(date +%s%3N)
  if ! command -v adb >/dev/null 2>&1; then
    adb_unavailable=1
    environment_capture_failure=1
    capture_finished_at_epoch_ms=$(date +%s%3N)
    printf 'invocation_id=%s\nadb_unavailable=true\ncapture_phase=%s\ncapture_started_at_epoch_ms=%s\ncapture_finished_at_epoch_ms=%s\nenvironment_capture_failure=1\n' \
      "$invocation_id" "$capture_phase" "$capture_started_at_epoch_ms" "$capture_finished_at_epoch_ms" > "$output_dir/environment/capture-status.txt"
    return 0
  fi
  printf 'invocation_id=%s\nadb_unavailable=false\ncapture_phase=%s\ncapture_started_at_epoch_ms=%s\n' \
    "$invocation_id" "$capture_phase" "$capture_started_at_epoch_ms" > "$output_dir/environment/capture-status.txt"
  capture_command logcat.txt logcat adb logcat -d -v epoch
  capture_command window-windows.txt window_dump adb shell dumpsys window windows
  capture_command activity-activities.txt activity_dump adb shell dumpsys activity activities
  capture_command screencap.txt screen_capture adb shell screencap -p /sdcard/popup-diagnostic-screen.png
  capture_command screencap-pull.txt screen_pull adb pull /sdcard/popup-diagnostic-screen.png "$output_dir/environment/screen.png"
  capture_command uiautomator-dump.txt hierarchy_dump timeout 20 adb shell uiautomator dump /sdcard/popup-diagnostic-window.xml
  capture_command uiautomator-pull.txt hierarchy_pull adb pull /sdcard/popup-diagnostic-window.xml "$output_dir/environment/window-hierarchy.xml"
  write_capture_metadata logcat.txt logcat || environment_capture_failure=1
  write_capture_metadata window-windows.txt window_dump || environment_capture_failure=1
  write_capture_metadata activity-activities.txt activity_dump || environment_capture_failure=1
  write_capture_metadata screencap.txt screen_capture || environment_capture_failure=1
  write_capture_metadata screencap-pull.txt screen_pull || environment_capture_failure=1
  write_capture_metadata uiautomator-dump.txt hierarchy_dump || environment_capture_failure=1
  write_capture_metadata uiautomator-pull.txt hierarchy_pull || environment_capture_failure=1
  write_capture_metadata screen.png screen_capture screen_pull || environment_capture_failure=1
  write_capture_metadata window-hierarchy.xml hierarchy_dump hierarchy_pull || environment_capture_failure=1
  for evidence in logcat.txt window-windows.txt activity-activities.txt window-hierarchy.xml screen.png; do
    if [ ! -s "$output_dir/environment/$evidence" ]; then environment_capture_failure=1; fi
  done
  capture_finished_at_epoch_ms=$(date +%s%3N)
  printf 'capture_finished_at_epoch_ms=%s\n' "$capture_finished_at_epoch_ms" \
    >> "$output_dir/environment/capture-status.txt"
  if ! validate_command_output_manifests; then environment_capture_failure=1; fi
  printf 'environment_capture_failure=%s\n' "$environment_capture_failure" \
    >> "$output_dir/environment/capture-status.txt"
}
trap capture_environment EXIT

./gradlew app:clean --stacktrace 2>&1 | tee "$output_dir/clean.log"
clean_status=${PIPESTATUS[0]}
if [ "$clean_status" -ne 0 ]; then
  capture_phase=pretest_build_failure
  capture_environment
  trap - EXIT
  evidence_collection_failure=1
  printf 'case=%s\ntest_method=%s\ninvocation_id=%s\nclean_exit=%s\npretest_build_failure=1\ntest_exit=not_run\nadb_unavailable=%s\nevidence_collection_failure=%s\nenvironment_capture_failure=%s\nresult=evidence_collection_failure\n' \
    "$case_name" "$test_method" "$invocation_id" "$clean_status" "$adb_unavailable" \
    "$evidence_collection_failure" "$environment_capture_failure" | tee "$output_dir/result.txt"
  exit 1
fi
if adb logcat -c > "$output_dir/logcat-clear.log" 2>&1; then
  logcat_clear_status=0
else
  logcat_clear_status=$?
  capture_phase=logcat_clear_failure
  capture_environment
  trap - EXIT
  printf 'case=%s\ntest_method=%s\ninvocation_id=%s\nclean_exit=%s\nlogcat_clear_exit=%s\ntest_exit=not_run\nexpected_outcome=%s\nevidence_collection_failure=1\nenvironment_capture_failure=%s\nresult=logcat_reset_failure\n' \
    "$case_name" "$test_method" "$invocation_id" "$clean_status" "$logcat_clear_status" \
    "$expected_outcome" "$environment_capture_failure" | tee "$output_dir/result.txt"
  exit 1
fi
gradle_task_started_at_epoch_ms=$(date +%s%3N)
./gradlew app:connectedOssDebugAndroidTest \
  -PwanboxInternalTestAbi=x86_64 \
  "-Pandroid.testInstrumentationRunnerArguments.class=io.nekohasekai.sagernet.NodeToolbarPopupLayoutTest#${test_method}" \
  "-Pandroid.testInstrumentationRunnerArguments.preview8DebugInvocationId=${invocation_id}" \
  --stacktrace 2>&1 | tee "$output_dir/gradle.log"
test_status=${PIPESTATUS[0]}
gradle_task_finished_at_epoch_ms=$(date +%s%3N)
capture_environment
trap - EXIT
instrumentation_window_found=0
test_started_at_epoch_ms=0
test_finished_at_epoch_ms=0
if [ -s "$output_dir/environment/logcat.txt" ]; then
  if python3 - "$invocation_id" "$test_method" "$output_dir/environment/logcat.txt" \
    > "$output_dir/environment/instrumentation-window.txt" \
    2> "$output_dir/environment/instrumentation-window-validation.log" <<'PY'
import re
import sys

invocation_id, expected_method, logcat_path = sys.argv[1:]
marker = re.compile(
    r"^\s*(\d+(?:\.\d+)?)\s+.*Preview8PopupDiag:\s*"
    r"PREVIEW8_DIAG_(START|END)\s+invocationId=(\S+)\s+method=(\S+)"
)
events = {"START": [], "END": []}
with open(logcat_path, encoding="utf-8", errors="replace") as logcat:
    for line in logcat:
        match = marker.search(line)
        if not match or match.group(3) != invocation_id:
            continue
        if match.group(4) != expected_method:
            raise SystemExit("Instrumentation marker method did not match the focused test")
        events[match.group(2)].append(float(match.group(1)))
if len(events["START"]) != 1 or len(events["END"]) != 1:
    raise SystemExit("Expected exactly one start and end marker for the current invocation")
started, finished = events["START"][0], events["END"][0]
if finished < started:
    raise SystemExit("Instrumentation end marker precedes its start marker")
print(int(started * 1000), int(finished * 1000))
PY
  then
    read -r test_started_at_epoch_ms test_finished_at_epoch_ms \
      < "$output_dir/environment/instrumentation-window.txt"
    instrumentation_window_found=1
  else
    environment_capture_failure=1
  fi
else
  environment_capture_failure=1
fi
additional_output_found=0
android_test_results_found=0
android_test_reports_found=0
if [ -d app/build/outputs/connected_android_test_additional_output ]; then
  additional_output_found=1
  test_artifacts_found=$((test_artifacts_found + 1))
  if ! cp -a app/build/outputs/connected_android_test_additional_output "$output_dir/"; then artifact_copy_failure=1; fi
else
  artifact_copy_failure=1
fi
if [ -d app/build/outputs/androidTest-results ]; then
  android_test_results_found=1
  test_artifacts_found=$((test_artifacts_found + 1))
  if ! cp -a app/build/outputs/androidTest-results "$output_dir/"; then artifact_copy_failure=1; fi
else
  artifact_copy_failure=1
fi
if [ -d app/build/reports/androidTests ]; then
  android_test_reports_found=1
  test_artifacts_found=$((test_artifacts_found + 1))
  if ! cp -a app/build/reports/androidTests "$output_dir/"; then artifact_copy_failure=1; fi
else
  artifact_copy_failure=1
fi
junit_method_found=0
junit_actual_result=invalid
junit_total_cases=0
junit_failure_count=0
junit_error_count=0
junit_exact_overlap_assertion=0
html_report_found=0
html_actual_result=invalid
screenshot_found=0
geometry_found=0
expected_screenshots_found=0
expected_bounds_found=0
screenshot_metadata_found=0
expected_screenshot_count=0
expected_bounds_count=0
expected_screenshot_metadata_count=0
failure_marker_found=0
failure_screenshot_found=0
expected_white_overlap_evidence=0
report_validation_failure=0
mapfile -d '' html_reports < <(find "$output_dir/androidTests" -type f \
  -name 'io.nekohasekai.sagernet.NodeToolbarPopupLayoutTest.html' -print0 2>/dev/null)
html_report=''
if [ "${#html_reports[@]}" -eq 1 ]; then html_report=${html_reports[0]}; fi
if [ -n "$html_report" ] && [ -d "$output_dir/androidTest-results" ]; then
  if ! python3 tools/preview8_debug_report_validator.py \
    --case-name "$case_name" --test-method "$test_method" --test-exit "$test_status" \
    --expected-outcome "$expected_outcome" --invocation-id "$invocation_id" \
    --test-started-at-epoch-ms "$test_started_at_epoch_ms" \
    --test-finished-at-epoch-ms "$test_finished_at_epoch_ms" \
    --junit-dir "$output_dir/androidTest-results" --html-report "$html_report" \
    --additional-output-dir "$output_dir/connected_android_test_additional_output" \
    > "$output_dir/report-validation.txt" 2> "$output_dir/report-validation.log"; then
    report_validation_failure=1
    artifact_copy_failure=1
  fi
  while IFS='=' read -r key value; do
    case "$key" in
      junit_method_found) junit_method_found=$value ;;
      junit_actual_result) junit_actual_result=$value ;;
      junit_total_cases) junit_total_cases=$value ;;
      junit_failure_count) junit_failure_count=$value ;;
      junit_error_count) junit_error_count=$value ;;
      junit_exact_overlap_assertion) junit_exact_overlap_assertion=$value ;;
      html_report_found) html_report_found=$value ;;
      html_actual_result) html_actual_result=$value ;;
      screenshot_found) screenshot_found=$value ;;
      geometry_found) geometry_found=$value ;;
      expected_screenshots_found) expected_screenshots_found=$value ;;
      expected_bounds_found) expected_bounds_found=$value ;;
      screenshot_metadata_found) screenshot_metadata_found=$value ;;
      expected_screenshot_count) expected_screenshot_count=$value ;;
      expected_bounds_count) expected_bounds_count=$value ;;
      expected_screenshot_metadata_count) expected_screenshot_metadata_count=$value ;;
      failure_marker_found) failure_marker_found=$value ;;
      failure_screenshot_found) failure_screenshot_found=$value ;;
      expected_white_overlap_evidence) expected_white_overlap_evidence=$value ;;
      report_validation_failure) report_validation_failure=$value ;;
    esac
  done < "$output_dir/report-validation.txt"
  if [ "$report_validation_failure" -eq 1 ]; then artifact_copy_failure=1; fi
else
  report_validation_failure=1
  artifact_copy_failure=1
  printf 'Expected exactly one HTML report and an Android test-results directory.\n' \
    > "$output_dir/report-validation.log"
fi

capture_is_current=0
capture_status_file="$output_dir/environment/capture-status.txt"
capture_invocation_id=$(awk -F= '$1 == "invocation_id" { print $2; exit }' "$capture_status_file" 2>/dev/null)
capture_phase_recorded=$(awk -F= '$1 == "capture_phase" { print $2; exit }' "$capture_status_file" 2>/dev/null)
capture_started_recorded=$(awk -F= '$1 == "capture_started_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
capture_finished_recorded=$(awk -F= '$1 == "capture_finished_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
window_dump_started_recorded=$(awk -F= '$1 == "window_dump_started_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
window_dump_finished_recorded=$(awk -F= '$1 == "window_dump_finished_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
activity_dump_started_recorded=$(awk -F= '$1 == "activity_dump_started_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
activity_dump_finished_recorded=$(awk -F= '$1 == "activity_dump_finished_at_epoch_ms" { print $2; exit }' "$capture_status_file" 2>/dev/null)
logcat_capture_exit=$(awk -F= '$1 == "logcat_exit" { print $2; exit }' "$capture_status_file" 2>/dev/null)
logcat_test_window_found=0
logcat_timestamped_lines=0
if [ "$instrumentation_window_found" -eq 1 ] && [ "$logcat_clear_status" -eq 0 ] && \
  [ "$logcat_capture_exit" = 0 ] && \
  [ -s "$output_dir/environment/logcat.txt" ]; then
  if logcat_timestamped_lines=$(python3 - "$test_started_at_epoch_ms" "$test_finished_at_epoch_ms" \
    "$output_dir/environment/logcat.txt" "$output_dir/environment/logcat-test-window.txt" <<'PY'
import re
import sys

start_ms, end_ms = map(int, sys.argv[1:3])
source, destination = sys.argv[3:5]
selected = []
for line in open(source, encoding="utf-8", errors="replace"):
    match = re.match(r"^\s*(\d+(?:\.\d+)?)\s+", line)
    if match and start_ms <= float(match.group(1)) * 1000 <= end_ms:
        selected.append(line)
with open(destination, "w", encoding="utf-8") as output:
    output.writelines(selected)
print(len(selected))
PY
  ); then
    if [ "$logcat_timestamped_lines" -gt 0 ]; then logcat_test_window_found=1; fi
  fi
fi
if [ "$logcat_test_window_found" -ne 1 ]; then environment_capture_failure=1; fi

capture_artifact_validation=0
if python3 - "$capture_status_file" "$output_dir/environment" "$invocation_id" \
  "$capture_phase_recorded" "$gradle_task_finished_at_epoch_ms" \
  > "$output_dir/environment/capture-artifact-validation.txt" \
  2> "$output_dir/environment/capture-artifact-validation.log" <<'PY'
import hashlib
from pathlib import Path
import sys

status_path, environment_path, expected_id, expected_phase, gradle_finished_text = sys.argv[1:]
environment = Path(environment_path)
status = {}
with open(status_path, encoding="utf-8", errors="replace") as source:
    for line in source:
        key, separator, value = line.rstrip("\n").partition("=")
        if separator:
            status[key] = value

def fail(message):
    raise SystemExit(message)

def number(values, key):
    value = values.get(key, "")
    if not value.isdigit():
        fail(f"Missing or invalid timestamp: {key}")
    return int(value)

if status.get("invocation_id") != expected_id or expected_phase != "after_instrumentation":
    fail("Capture status does not identify this post-instrumentation invocation")
gradle_finished = int(gradle_finished_text)
capture_started = number(status, "capture_started_at_epoch_ms")
capture_finished = number(status, "capture_finished_at_epoch_ms")
if capture_started < gradle_finished or capture_started - gradle_finished > 10000:
    fail("Environment capture did not begin promptly after the Gradle instrumentation task")
if capture_finished < capture_started:
    fail("Environment capture end precedes its start")

artifacts = (
    ("logcat.txt", "logcat", None, 10000),
    ("window-windows.txt", "window_dump", None, 10000),
    ("activity-activities.txt", "activity_dump", None, 10000),
    ("screen.png", "screen_capture", "screen_pull", 15000),
    ("window-hierarchy.xml", "hierarchy_dump", "hierarchy_pull", 30000),
)
for filename, source_label, pull_label, max_delay in artifacts:
    evidence = environment / filename
    metadata_path = Path(str(evidence) + ".capture.txt")
    if not evidence.is_file() or evidence.stat().st_size == 0 or not metadata_path.is_file():
        fail(f"Missing evidence or capture metadata: {filename}")
    metadata = {}
    with open(metadata_path, encoding="utf-8", errors="replace") as source:
        for line in source:
            key, separator, value = line.rstrip("\n").partition("=")
            if separator:
                metadata[key] = value
    if metadata.get("invocation_id") != expected_id or metadata.get("capture_phase") != expected_phase:
        fail(f"Capture metadata is not tied to the current invocation: {filename}")
    if metadata.get("artifact") != filename or metadata.get("source_command") != source_label:
        fail(f"Capture source metadata does not match the artifact: {filename}")
    source_started = number(status, f"{source_label}_started_at_epoch_ms")
    source_finished = number(status, f"{source_label}_finished_at_epoch_ms")
    if status.get(f"{source_label}_exit") != "0":
        fail(f"Source command failed for {filename}")
    if (source_started < gradle_finished or source_started - gradle_finished > max_delay or
            source_finished < source_started or source_finished > capture_finished):
        fail(f"Source command time is outside the current capture window: {filename}")
    for suffix, value in (("started_at_epoch_ms", source_started), ("finished_at_epoch_ms", source_finished)):
        if metadata.get(f"source_{suffix}") != str(value):
            fail(f"Source command timestamp metadata does not match capture status: {filename}")
    if (metadata.get("source_exit") != "0" or
            metadata.get("source_command_text") != status.get(f"{source_label}_command_text")):
        fail(f"Capture metadata reports a failed source command: {filename}")

    last_command_finished = source_finished
    if pull_label:
        pull_started = number(status, f"{pull_label}_started_at_epoch_ms")
        pull_finished = number(status, f"{pull_label}_finished_at_epoch_ms")
        if status.get(f"{pull_label}_exit") != "0":
            fail(f"Pull command failed for {filename}")
        if pull_started < source_finished or pull_finished < pull_started or pull_finished > capture_finished:
            fail(f"Pull command is not ordered after the source capture: {filename}")
        if (metadata.get("pull_command") != pull_label or
                metadata.get("pull_started_at_epoch_ms") != str(pull_started) or
                metadata.get("pull_finished_at_epoch_ms") != str(pull_finished) or
                metadata.get("pull_exit") != "0" or
                metadata.get("pull_command_text") != status.get(f"{pull_label}_command_text")):
            fail(f"Pull command metadata does not match capture status: {filename}")
        last_command_finished = pull_finished
    elif metadata.get("pull_command") != "none":
        fail(f"Unexpected pull command metadata for {filename}")

    metadata_written = number(metadata, "metadata_written_at_epoch_ms")
    if metadata_written < last_command_finished or metadata_written > capture_finished:
        fail(f"Capture metadata was not written after its evidence commands: {filename}")
    actual_hash = hashlib.sha256(evidence.read_bytes()).hexdigest()
    if metadata.get("sha256") != actual_hash:
        fail(f"Capture metadata hash does not match the evidence: {filename}")

print(f"Validated {len(artifacts)} current-run evidence files")
PY
then
  capture_artifact_validation=1
else
  environment_capture_failure=1
fi

if [ "$capture_invocation_id" = "$invocation_id" ] && \
  [ "$capture_phase_recorded" = after_instrumentation ] && \
  [ "$instrumentation_window_found" -eq 1 ] && \
  [ "$logcat_test_window_found" -eq 1 ] && \
  [ "$capture_artifact_validation" -eq 1 ]; then
  capture_is_current=1
else
  environment_capture_failure=1
fi

overlap_failure=0
if grep -Eiq 'First popup row .* overlaps the Toolbar: row=' "$output_dir/gradle.log"; then
  overlap_failure=1
fi
system_dialog_failure=0
system_dialog_pattern="Pixel Launcher.*(isn.t|not) responding|System UI.*(isn.t|not) responding|Android System.*(isn.t|not) responding|ANR in (com\.google\.android\.apps\.nexuslauncher|com\.android\.systemui|android)([:/ ]|$)|am_anr.*(com\.google\.android\.apps\.nexuslauncher|com\.android\.systemui|system_server)"
if grep -R -Eiq \
    --include='window-hierarchy.xml' --include='window-windows.txt' --include='activity-activities.txt' \
    "$system_dialog_pattern" "$output_dir/environment" || \
  { [ "$logcat_test_window_found" -eq 1 ] && \
    grep -Eiq "$system_dialog_pattern" "$output_dir/environment/logcat-test-window.txt"; } || \
  grep -Eiq "$system_dialog_pattern" "$output_dir/gradle.log"; then
  system_dialog_failure=1
fi
application_installation_failure=0
application_install_pattern="INSTALL_FAILED_[A-Z_]+|INSTALL_PARSE_FAILED_[A-Z_]+|Failed to install .*\.apk|Error while installing APK"
if grep -Eiq "$application_install_pattern" "$output_dir/gradle.log"; then
  application_installation_failure=1
fi
application_runtime_failure=0
application_id_pattern='com\.lit008834\.pixel\.wanboxforandroid\.debug'
application_runtime_pattern="ANR in ${application_id_pattern}([:/ ]|$)|am_anr.*${application_id_pattern}|Process: ${application_id_pattern}([[:space:]]|$)|FATAL EXCEPTION.*${application_id_pattern}"
if grep -R -Eiq \
    --include='window-hierarchy.xml' --include='activity-activities.txt' \
    "$application_runtime_pattern" "$output_dir/environment" || \
  { [ "$logcat_test_window_found" -eq 1 ] && \
    grep -Eiq "$application_runtime_pattern" "$output_dir/environment/logcat-test-window.txt"; } || \
  grep -Eiq "$application_runtime_pattern" "$output_dir/gradle.log"; then
  application_runtime_failure=1
fi
unknown_runtime_failure=0
unknown_runtime_pattern="ANR in |am_anr|Input dispatching timed out|android:id/aerr|Application Not Responding|FATAL EXCEPTION"
if grep -R -Eiq \
    --include='window-hierarchy.xml' --include='activity-activities.txt' \
    "$unknown_runtime_pattern" "$output_dir/environment" || \
  { [ "$logcat_test_window_found" -eq 1 ] && \
    grep -Eiq "$unknown_runtime_pattern" "$output_dir/environment/logcat-test-window.txt"; } || \
  grep -Eiq "$unknown_runtime_pattern" "$output_dir/gradle.log"; then
  unknown_runtime_failure=1
fi
device_failure=0
device_pattern="device offline|no devices/emulators found|no connected devices|failed to connect to.*(device|emulator)|error: device .* not found"
if [ "$adb_unavailable" -eq 1 ] || grep -Eiq "$device_pattern" "$output_dir/gradle.log" || \
  { [ "$logcat_test_window_found" -eq 1 ] && \
    grep -Eiq "$device_pattern" "$output_dir/environment/logcat-test-window.txt"; }; then
  device_failure=1
fi
window_discovery_failure=0
if grep -Eiq 'Popup row .* was not found in a non-host application window' "$output_dir/gradle.log"; then
  window_discovery_failure=1
fi
evidence_collection_failure=0
if [ "$environment_capture_failure" -eq 1 ] || [ "$artifact_copy_failure" -eq 1 ] || \
  [ "$report_validation_failure" -eq 1 ] || [ "$capture_is_current" -ne 1 ] || \
  [ "$logcat_test_window_found" -ne 1 ]; then
  evidence_collection_failure=1
fi

result=unclassified_failure
if [ "$evidence_collection_failure" -eq 1 ]; then
  result=evidence_collection_failure
elif [ "$system_dialog_failure" -eq 1 ] || [ "$device_failure" -eq 1 ]; then
  result=environment_failure
elif [ "$application_installation_failure" -eq 1 ]; then
  result=application_installation_failure
elif [ "$application_runtime_failure" -eq 1 ]; then
  result=application_runtime_failure
elif [ "$unknown_runtime_failure" -eq 1 ]; then
  result=unclassified_runtime_failure
elif [ "$window_discovery_failure" -eq 1 ]; then
  result=application_window_discovery_failure
elif [ "$expected_outcome" = white_control_pass ]; then
  if [ "$test_status" -eq 0 ]; then
    result=white_control_passed
  else
    result=white_control_failed
  fi
elif [ "$expected_outcome" = custom_init_only_pass ]; then
  if [ "$test_status" -eq 0 ]; then
    result=custom_init_only_passed
  else
    result=custom_init_only_failed
  fi
elif [ "$expected_outcome" = custom_first_pass ]; then
  if [ "$test_status" -eq 0 ]; then
    result=custom_first_passed
  else
    result=custom_first_failed
  fi
else
  result=unexpected_expected_outcome
fi
{
  printf 'case=%s\ntest_method=%s\ninvocation_id=%s\nclean_exit=%s\nlogcat_clear_exit=%s\ntest_exit=%s\n' \
    "$case_name" "$test_method" "$invocation_id" "$clean_status" "$logcat_clear_status" "$test_status"
  printf 'gradle_task_started_at_epoch_ms=%s\ngradle_task_finished_at_epoch_ms=%s\n' \
    "$gradle_task_started_at_epoch_ms" "$gradle_task_finished_at_epoch_ms"
  printf 'test_started_at_epoch_ms=%s\ntest_finished_at_epoch_ms=%s\ninstrumentation_window_found=%s\nexpected_outcome=%s\n' \
    "$test_started_at_epoch_ms" "$test_finished_at_epoch_ms" "$instrumentation_window_found" "$expected_outcome"
  printf 'capture_invocation_id=%s\ncapture_phase=%s\ncapture_started_at_epoch_ms=%s\ncapture_finished_at_epoch_ms=%s\n' \
    "$capture_invocation_id" "$capture_phase_recorded" "$capture_started_recorded" "$capture_finished_recorded"
  printf 'window_dump_started_at_epoch_ms=%s\nwindow_dump_finished_at_epoch_ms=%s\n' \
    "$window_dump_started_recorded" "$window_dump_finished_recorded"
  printf 'activity_dump_started_at_epoch_ms=%s\nactivity_dump_finished_at_epoch_ms=%s\ncapture_artifact_validation=%s\ncapture_is_current=%s\n' \
    "$activity_dump_started_recorded" "$activity_dump_finished_recorded" "$capture_artifact_validation" "$capture_is_current"
  printf 'overlap_assertion_seen=%s\nexpected_white_overlap_evidence=%s\njunit_exact_overlap_assertion=%s\n' \
    "$overlap_failure" "$expected_white_overlap_evidence" "$junit_exact_overlap_assertion"
  printf 'system_dialog_failure=%s\napplication_installation_failure=%s\napplication_runtime_failure=%s\n' \
    "$system_dialog_failure" "$application_installation_failure" "$application_runtime_failure"
  printf 'unknown_runtime_failure=%s\ndevice_failure=%s\nwindow_discovery_failure=%s\nadb_unavailable=%s\n' \
    "$unknown_runtime_failure" "$device_failure" "$window_discovery_failure" "$adb_unavailable"
  printf 'test_artifact_directories_found=%s\nadditional_output_found=%s\nandroid_test_results_found=%s\nandroid_test_reports_found=%s\n' \
    "$test_artifacts_found" "$additional_output_found" "$android_test_results_found" "$android_test_reports_found"
  printf 'junit_method_found=%s\njunit_actual_result=%s\njunit_total_cases=%s\njunit_failure_count=%s\njunit_error_count=%s\n' \
    "$junit_method_found" "$junit_actual_result" "$junit_total_cases" "$junit_failure_count" "$junit_error_count"
  printf 'html_report_found=%s\nhtml_actual_result=%s\nscreenshot_found=%s\ngeometry_found=%s\n' \
    "$html_report_found" "$html_actual_result" "$screenshot_found" "$geometry_found"
  printf 'expected_screenshots_found=%s\nexpected_screenshot_count=%s\nscreenshot_metadata_found=%s\nexpected_screenshot_metadata_count=%s\nexpected_bounds_found=%s\nexpected_bounds_count=%s\n' \
    "$expected_screenshots_found" "$expected_screenshot_count" "$screenshot_metadata_found" \
    "$expected_screenshot_metadata_count" "$expected_bounds_found" "$expected_bounds_count"
  printf 'failure_marker_found=%s\nfailure_screenshot_found=%s\nreport_validation_failure=%s\n' \
    "$failure_marker_found" "$failure_screenshot_found" "$report_validation_failure"
  printf 'logcat_timestamped_lines=%s\nlogcat_test_window_found=%s\nartifact_copy_failure=%s\nenvironment_capture_failure=%s\n' \
    "$logcat_timestamped_lines" "$logcat_test_window_found" "$artifact_copy_failure" "$environment_capture_failure"
  printf 'evidence_collection_failure=%s\nresult=%s\n' "$evidence_collection_failure" "$result"
} | tee "$output_dir/result.txt"

case "$result" in
  white_control_passed|custom_init_only_passed|custom_first_passed) exit 0 ;;
  *) echo "Diagnostic did not produce its expected result: $result" >&2; exit 1 ;;
esac
