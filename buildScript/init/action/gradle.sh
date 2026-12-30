#!/bin/bash
# Prepare script for Actions Gradle build
set -e

# Install the pinned compile platform explicitly; do not rely on the runner image.
# @author 雾晚
SDKMANAGER="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/cmdline-tools/latest/bin/sdkmanager"
if [ ! -x "$SDKMANAGER" ]; then
    SDKMANAGER=$(command -v sdkmanager || true)
fi
if [ ! -x "$SDKMANAGER" ]; then
    echo "Android sdkmanager not found; set ANDROID_HOME or add it to PATH." >&2
    exit 1
fi
yes | "$SDKMANAGER" "platforms;android-37.1" "build-tools;37.0.0"

#### Download assets
bash buildScript/lib/assets.sh
