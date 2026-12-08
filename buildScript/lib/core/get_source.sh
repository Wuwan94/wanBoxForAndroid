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
PINNED_COMMIT="fcb5e9cd7eff1c0db45843c2e446783df2f7683e"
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
# sing-juicity 只由 libcore/go.mod 的 replace 引用仓库内 third_party/sing-juicity；
# sing-box 模块本身不依赖它，因此这里不再向仓库外的兄弟目录写入任何内容。
PATCH_FILE="$REPO_ROOT/buildScript/lib/core/patches/sing-box-alpha17-wanbox-compat.patch"
# 审计闭环：应用前先验证可应用性，并输出补丁校验和与变更统计，保证大补丁可复核。
git apply --check "$PATCH_FILE"
echo ">> wanBox compat patch sha256: $(sha256sum "$PATCH_FILE" | awk '{print $1}')"
git apply --stat "$PATCH_FILE"
# 路径白名单：补丁只能触及已确认目录；历史豁免目录与根文件单列（待补丁拆分时收敛），
# 出现任何新的顶层路径直接失败，避免无关变更混入。
ALLOWED_PATCH_DIRS="common option route protocol transport adapter provider dns experimental include constant cmd test schema"
EXEMPT_PATCH_DIRS="service daemon .github docs"
EXEMPT_PATCH_ROOT_FILES="box.go box_provider_test.go go.mod go.sum README.md .gitignore http_client_test.go http_client_provider_test.go http_client_clash_api_test.go mkdocs.yml"
PATCH_TOPS=$(git apply --numstat "$PATCH_FILE" | awk '{print $3}' | while IFS= read -r patch_path; do
  case "$patch_path" in
    */*) echo "${patch_path%%/*}" ;;
    *) echo "ROOT:$patch_path" ;;
  esac
done | sort -u)
for patch_top in $PATCH_TOPS; do
  case "$patch_top" in
    ROOT:*)
      root_name="${patch_top#ROOT:}"
      case " $EXEMPT_PATCH_ROOT_FILES " in
        *" $root_name "*) ;;
        *) echo ">> ERROR: compat patch touches unreviewed root file: $root_name" >&2; exit 1 ;;
      esac
      ;;
    *)
      case " $ALLOWED_PATCH_DIRS $EXEMPT_PATCH_DIRS " in
        *" $patch_top "*) ;;
        *) echo ">> ERROR: compat patch touches unreviewed top-level path: $patch_top" >&2; exit 1 ;;
      esac
      ;;
  esac
done
echo ">> wanBox compat patch audit passed (paths within allowlist/exemptions)"
git apply --whitespace=nowarn "$PATCH_FILE"
echo ">> Applied wanBox compatibility patch"
popd

popd
