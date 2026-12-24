#!/bin/bash
# @author 雾晚: single source for SINGBOX_VERSION extraction + tag validation (keeps leading 'v').
# Usage: bash singbox_version.sh <path-to-nb4a.properties>
set -euo pipefail

PROP_FILE="${1:-nb4a.properties}"
if [ ! -f "$PROP_FILE" ]; then
  echo ">> ERROR: nb4a.properties not found at $PROP_FILE" >&2
  exit 1
fi
SINGBOX_VERSION_LINES=$(grep -c '^SINGBOX_VERSION=' "$PROP_FILE" || true)
if [ "$SINGBOX_VERSION_LINES" -ne 1 ]; then
  echo ">> ERROR: expected exactly one SINGBOX_VERSION in $PROP_FILE, found $SINGBOX_VERSION_LINES" >&2
  exit 1
fi
SINGBOX_VERSION=$(grep '^SINGBOX_VERSION=' "$PROP_FILE" | cut -d'=' -f2 | tr -d '\r[:space:]')
if ! printf '%s' "$SINGBOX_VERSION" | grep -qE '^v[0-9]+\.[0-9]+\.[0-9]+([-.][0-9A-Za-z.-]+)?$'; then
  echo ">> ERROR: invalid SINGBOX_VERSION tag (must keep v prefix): $SINGBOX_VERSION" >&2
  exit 1
fi
printf '%s\n' "$SINGBOX_VERSION"
