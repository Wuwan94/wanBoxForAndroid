#!/bin/bash
set -e

source "buildScript/init/env.sh"
ENV_NB4A=1
REPO_ROOT=$(pwd)

####

# nb4a.properties 是整个项目唯一的 sing-box 版本源。
SINGBOX_VERSION_LINES=$(grep -c '^SINGBOX_VERSION=' nb4a.properties || true)
if [ "$SINGBOX_VERSION_LINES" -ne 1 ]; then
  echo ">> ERROR: expected exactly one SINGBOX_VERSION in nb4a.properties, found $SINGBOX_VERSION_LINES" >&2
  exit 1
fi
SINGBOX_VERSION=$(grep '^SINGBOX_VERSION=' nb4a.properties | cut -d'=' -f2 | tr -d '\r[:space:]')
if ! printf '%s' "$SINGBOX_VERSION" | grep -qE '^v[0-9]+\.[0-9]+\.[0-9]+([-.][0-9A-Za-z.-]+)?$'; then
  echo ">> ERROR: invalid SINGBOX_VERSION tag: $SINGBOX_VERSION" >&2
  exit 1
fi
echo ">> Using official SagerNet sing-box $SINGBOX_VERSION"

SING_BOX_REPO="https://github.com/SagerNet/sing-box.git"

pushd ..

if [ ! -d "sing-box-netproxy" ]; then
  git clone --depth 1 --branch "$SINGBOX_VERSION" "$SING_BOX_REPO" sing-box-netproxy
else
  pushd sing-box-netproxy
  # 校正到固定的官方仓库，避免旧 remote 绕过版本校验。
  git remote set-url origin "$SING_BOX_REPO"
  # 强制刷新目标 tag；若上游 tag 被移动，本地不能继续使用陈旧 tag。
  git fetch --force --depth 1 origin "+refs/tags/$SINGBOX_VERSION:refs/tags/$SINGBOX_VERSION" || \
    git fetch --force origin "+refs/tags/$SINGBOX_VERSION:refs/tags/$SINGBOX_VERSION"
  git checkout --detach --force "$SINGBOX_VERSION"
  popd
fi

pushd sing-box-netproxy
EXPECTED_COMMIT=$(git rev-parse "$SINGBOX_VERSION^{commit}")
PINNED_COMMIT="21ce047e1941eddc15f3bb99e77f99f3163a1f05"
if [ "$EXPECTED_COMMIT" != "$PINNED_COMMIT" ]; then
  echo ">> ERROR: $SINGBOX_VERSION resolves to $EXPECTED_COMMIT, expected pinned commit $PINNED_COMMIT" >&2
  exit 1
fi
ACTUAL_COMMIT=$(git rev-parse HEAD)
ACTUAL_ORIGIN=$(git remote get-url origin)
if [ "$ACTUAL_ORIGIN" != "$SING_BOX_REPO" ]; then
  echo ">> ERROR: sing-box origin mismatch: $ACTUAL_ORIGIN" >&2
  exit 1
fi
if [ "$ACTUAL_COMMIT" != "$EXPECTED_COMMIT" ]; then
  echo ">> ERROR: sing-box HEAD $ACTUAL_COMMIT does not match $SINGBOX_VERSION ($EXPECTED_COMMIT)" >&2
  exit 1
fi
echo ">> Verified official sing-box $SINGBOX_VERSION at $ACTUAL_COMMIT"
# 官方 Tag 校验通过后，再应用项目内保存的兼容性补丁；补丁来源可复核，
# 不会把 fork 冒充成上游 Tag。
git apply --whitespace=nowarn "$REPO_ROOT/buildScript/lib/core/patches/sing-box-alpha16-wanbox-compat.patch"
rm -rf ../sing-juicity
mkdir -p ../sing-juicity
tar -C "$REPO_ROOT/third_party/sing-juicity" --exclude=.git -cf - . | tar -C ../sing-juicity -xf -
echo ">> Applied wanBox compatibility patch and vendored patched juicity"
popd

popd
