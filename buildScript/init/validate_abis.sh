#!/bin/bash
# @author 雾晚: validate every token of ROOTBOX_ABIS; mixing one invalid ABI fails the build.
set -euo pipefail

_abis="${ROOTBOX_ABIS:-}"
if [ -z "$_abis" ]; then
  echo ">> ERROR: ROOTBOX_ABIS is empty" >&2
  exit 1
fi
for _abi in $_abis; do
  case "$_abi" in
    armeabi-v7a|arm64-v8a|x86|x86_64) ;;
    *)
      echo ">> ERROR: invalid ABI '$_abi' in ROOTBOX_ABIS='$_abis' (allowed: armeabi-v7a arm64-v8a x86 x86_64)" >&2
      exit 1
      ;;
  esac
done
