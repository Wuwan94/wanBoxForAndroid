#!/bin/bash
# @author 雾晚
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_NDK_HOME:?NDK required for Android PIE}"
host=${NDK_HOST_TAG:-linux-x86_64}
compiler="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$host/bin/aarch64-linux-android31-clang"
mkdir -p build/arm64-v8a
# 复审 #2：构建前列出会让 Go VCS 戳记记为 vcs.modified=true 的工作区改动（只告警；
# 实际结果写入 package-manifest.json 的 build.binaries，由 bundle_manager.py 带入合一包）。
if dirty=$(git -C .. status --porcelain 2>/dev/null) && [ -n "$dirty" ]; then
  echo ">> WARNING: worktree not clean before wanboxctl build (vcs.modified=true):" >&2
  printf '%s\n' "$dirty" | head -n 50 >&2
fi
CGO_ENABLED=1 GOOS=android GOARCH=arm64 CC="$compiler" go build -buildmode=pie -trimpath -ldflags='-s -w' -o build/arm64-v8a/wanboxctl ./cmd/wanboxctl
# @author 雾晚: 显式渠道优先；未设置时保留 pack.py 的既有回退（预览线由
# GITHUB_WORKFLOW 判定），避免改动预览通道的行为。
channel_args=()
if [ -n "${WANBOX_BUILD_CHANNEL:-}" ]; then
  channel_args=(--channel "$WANBOX_BUILD_CHANNEL")
fi
python3 pack.py --abi arm64-v8a "${channel_args[@]}" --core ../app/executableSo/arm64-v8a/librootbox.so --cli build/arm64-v8a/wanboxctl --output build/wanbox-root-module-arm64-v8a.zip --overwrite
