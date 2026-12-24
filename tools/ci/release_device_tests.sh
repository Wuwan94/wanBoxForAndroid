#!/usr/bin/env bash
# @author 雾晚: trusted release emulator verification with bounded steps.
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"
export CONNECTED_MODE_TAG="release"
source "$ROOT_DIR/tools/ci/lib/connected_common.sh"

ci_prepare_emulator

run_bounded "${WANBOX_RELEASE_CONNECTED_TIMEOUT_SEC:-720}" "connectedOssReleaseAndroidTest" -- \
  env WANBOX_INTERNAL_TEST=1 ./gradlew --no-daemon app:connectedOssReleaseAndroidTest -PwanboxInternalTestAbi=x86_64 -PwanboxReleaseTests

ci_phase "assert-release-screenshots"
test "$(find app/build/outputs/connected_android_test_additional_output/ossReleaseAndroidTest -name '*.png' | wc -l)" -eq 72

run_bounded "${WANBOX_PROBE_TIMEOUT_SEC:-300}" "verify-launcher-shortcuts" -- \
  bash tools/diagnostics/verify_launcher_shortcuts.sh
