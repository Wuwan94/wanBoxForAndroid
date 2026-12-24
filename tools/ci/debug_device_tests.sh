#!/usr/bin/env bash
# @author 雾晚: fork-safe debug emulator verification with bounded steps.
set -euo pipefail
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT_DIR"
export CONNECTED_MODE_TAG="debug"
source "$ROOT_DIR/tools/ci/lib/connected_common.sh"

ci_prepare_emulator

# Normal full suite takes ~5 min; 12 min bound + 25 min step timeout gives ample margin.
run_bounded "${WANBOX_DEBUG_CONNECTED_TIMEOUT_SEC:-720}" "connectedOssDebugAndroidTest" -- \
  env WANBOX_INTERNAL_TEST=1 ./gradlew --no-daemon app:connectedOssDebugAndroidTest -PwanboxInternalTestAbi=x86_64

ci_phase "assert-debug-screenshots"
test "$(find app/build/outputs/connected_android_test_additional_output/ossDebugAndroidTest -name '*.png' | wc -l)" -ge 72

run_bounded "${WANBOX_PROBE_TIMEOUT_SEC:-300}" "verify-external-control" -- \
  bash tools/diagnostics/verify_external_control.sh

ci_phase "archive-audit-thin"
mkdir -p audit-thin
cp -a app/build/reports/androidTests audit-thin/reports
cp -a app/build/outputs/androidTest-results audit-thin/results

run_bounded "${WANBOX_JNI_CONNECTED_TIMEOUT_SEC:-420}" "connectedOssDebugAndroidTest-jni" -- \
  env WANBOX_INTERNAL_TEST=1 ./gradlew --no-daemon app:connectedOssDebugAndroidTest -PwanboxInternalTestAbi=x86_64 -PwanboxThin=false -Pandroid.testInstrumentationRunnerArguments.class=io.nekohasekai.sagernet.RouteRuleCompatibilityTest#realPinnedCoreChecksActionsAndRejectsRe2AndSchemaErrorsWithoutStartingService,io.nekohasekai.sagernet.InputMethodDirectConfigTest
