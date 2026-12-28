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
  for _ in 1 2 3; do
    [ "$(timeout 15 adb shell settings get global hide_error_dialogs 2>/dev/null | tr -d '\r' || true)" = "1" ] && break
    timeout 15 adb shell settings put global hide_error_dialogs 1 || true
    sleep 1
  done
  timeout 15 adb shell am force-stop com.google.android.googlesdksetup || true
  timeout 15 adb shell pm disable-user --user 0 com.google.android.googlesdksetup || true

  ci_phase "disable-animations"
  for scale in window_animation_scale transition_animation_scale animator_duration_scale; do
    timeout 15 adb shell settings put global "$scale" 0 || true
  done

  ci_phase "settle-home"
  ci_settle_home_window
}

# Taps the center of the first accessible node matching [pattern] in the dump;
# returns 0 when a matching bounds rectangle was parsed and tapped.
ci_tap_dump_bounds() {
  local dump="$1" pattern="$2" bounds x1 y1 x2 y2
  bounds=$(timeout 15 adb shell cat "$dump" 2>/dev/null | tr -d '\r' | \
    grep -Eo "$pattern" | head -1 || true)
  [ -n "$bounds" ] || return 1
  read -r x1 y1 x2 y2 <<< "$(printf '%s' "$bounds" | sed -E \
    's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')"
  case "${x1:-}${y1:-}${x2:-}${y2:-}" in *[!0-9]*|"") return 1 ;; esac
  timeout 15 adb shell input tap "$(( (x1 + x2) / 2 ))" "$(( (y1 + y2) / 2 ))" || true
}

# Dismisses a system "Application Not Responding" dialog left by an input timeout
# during boot (the emulator runner unlocks the device before the launcher has a
# focused window). The dialog owns system focus and makes every UI accessibility
# test fail with activeRootIsTarget=false, so it must be gone before tests start.
ci_dismiss_anr_dialog() {
  local package="$1" dump=/sdcard/wanbox_anr_window.xml
  timeout 20 adb shell uiautomator dump "$dump" >/dev/null 2>&1 || true
  ci_tap_dump_bounds "$dump" 'resource-id="android:id/aerr_wait"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' || \
    ci_tap_dump_bounds "$dump" 'text="Wait"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' || \
    ci_tap_dump_bounds "$dump" 'resource-id="android:id/button2"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' || \
    ci_tap_dump_bounds "$dump" 'resource-id="android:id/button1"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' || true
  timeout 15 adb shell rm -f "$dump" || true
  sleep 1
  if timeout 15 adb shell dumpsys window displays 2>/dev/null | tr -d '\r' | grep -q 'Application Not Responding'; then
    # Fallback: kill the unresponsive process and return home to drop the dialog.
    [ -n "$package" ] && timeout 15 adb shell am force-stop "$package" || true
    timeout 15 adb shell input keyevent KEYCODE_HOME || true
  fi
}

# Waits (bounded) until the launcher owns focus after boot and dismisses any ANR
# dialog that appeared while the system was starting up.
ci_settle_home_window() {
  local deadline=$(( $(date +%s) + 90 )) focus package
  while [ "$(date +%s)" -lt "$deadline" ]; do
    focus=$(timeout 15 adb shell dumpsys window displays 2>/dev/null | tr -d '\r' | grep -m1 'mCurrentFocus=' || true)
    if printf '%s' "$focus" | grep -q 'Application Not Responding'; then
      package=$(printf '%s' "$focus" | sed -nE 's/.*Application Not Responding: ([A-Za-z0-9._]+).*/\1/p')
      echo "[CI-ANR] $(date -u +%Y-%m-%dT%H:%M:%SZ) dismissing: ${focus}"
      ci_dismiss_anr_dialog "$package"
      continue
    fi
    if printf '%s' "$focus" | grep -q 'nexuslauncher\|Launcher\|launcher'; then
      # Let the launcher draw its first frame before instrumentation steals focus.
      sleep 3
      return 0
    fi
    sleep 1
  done
  echo "[CI-WARN] $(date -u +%Y-%m-%dT%H:%M:%SZ) home window not focused within 90s; continuing"
  return 0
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
