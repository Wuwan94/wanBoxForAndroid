#!/usr/bin/env bash
# @author 雾晚: shared anti-hang helpers for connected test steps (sourced by bash wrappers).
# android-emulator-runner runs each YAML script line via `sh -c` separately, so all
# multi-line logic lives in these repo scripts instead of inline workflow `if ... fi`.

CONNECTED_LAST_PHASE="init"
CONNECTED_MODE_TAG="${CONNECTED_MODE_TAG:-device}"

ci_phase() {
  CONNECTED_LAST_PHASE="$1"
  echo "[CI-PHASE] $(date -u +%Y-%m-%dT%H:%M:%SZ) tag=${CONNECTED_MODE_TAG} phase=${CONNECTED_LAST_PHASE}"
}

ci_dump_emulator_evidence() {
  set +e
  mkdir -p emulator-logs
  timeout 30 adb logcat -d -v threadtime -b all > "emulator-logs/logcat-${CONNECTED_MODE_TAG}.txt" 2>/dev/null
  timeout 15 adb shell dumpsys window displays > "emulator-logs/dumpsys-window-${CONNECTED_MODE_TAG}.txt" 2>&1
  timeout 15 adb shell dumpsys activity top > "emulator-logs/dumpsys-top-${CONNECTED_MODE_TAG}.txt" 2>&1
  timeout 15 adb shell ps -A > "emulator-logs/ps-${CONNECTED_MODE_TAG}.txt" 2>&1
  {
    echo "tag=${CONNECTED_MODE_TAG}"
    echo "exit_code=${CI_EXIT_CODE:-0}"
    echo "last_phase=${CONNECTED_LAST_PHASE}"
    date -u +%Y-%m-%dT%H:%M:%SZ
  } > "emulator-logs/status-${CONNECTED_MODE_TAG}.txt"
}

ci_on_exit() {
  CI_EXIT_CODE=$?
  set +e
  trap - EXIT
  echo "[CI-PHASE] $(date -u +%Y-%m-%dT%H:%M:%SZ) tag=${CONNECTED_MODE_TAG} exit_code=${CI_EXIT_CODE} last_phase=${CONNECTED_LAST_PHASE}"
  ci_dump_emulator_evidence
  exit "$CI_EXIT_CODE"
}

ci_prepare_emulator() {
  set -euo pipefail
  mkdir -p emulator-logs
  trap ci_on_exit EXIT
  trap 'exit 143' TERM
  trap 'exit 130' INT

  ci_phase "wait-for-device"
  timeout 60 adb wait-for-device

  ci_phase "anr-cleanup"
  timeout 15 adb shell settings put global hide_error_dialogs 1 || true
  timeout 15 adb shell am force-stop com.google.android.googlesdksetup || true
  timeout 15 adb shell pm disable-user --user 0 com.google.android.googlesdksetup || true
}

# run_bounded <seconds> <label> -- <command...>
# Kills the whole process group / child with TERM then KILL after 30s grace so a
# hanging Gradle test task or adb probe is broken in minutes, not hours.
run_bounded() {
  local limit="$1"
  local label="$2"
  shift 2
  if [ "${1:-}" = "--" ]; then shift; fi
  ci_phase "$label"
  echo "[CI-RUN] $(date -u +%Y-%m-%dT%H:%M:%SZ) limit=${limit}s label=${label} cmd=$*"
  set +e
  timeout -k 30s "$limit" "$@"
  local rc=$?
  set -e
  if [ "$rc" -eq 124 ] || [ "$rc" -eq 137 ]; then
    echo "::error::TIMEOUT after ${limit}s at phase=${CONNECTED_LAST_PHASE} label=${label} (rc=${rc})" >&2
    echo "::error::Command that hung: $*" >&2
    timeout 20 adb logcat -d -t 200 -v threadtime 2>/dev/null | tail -120 || true
    return 1
  fi
  if [ "$rc" -ne 0 ]; then
    echo "::error::FAILED rc=${rc} at phase=${CONNECTED_LAST_PHASE} label=${label}" >&2
  fi
  return "$rc"
}
