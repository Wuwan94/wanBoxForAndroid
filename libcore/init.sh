#!/bin/bash
set -euo pipefail

rm -rf .build 2>/dev/null || true

if [ -z "${GOPATH:-}" ]; then
    GOPATH=$(go env GOPATH)
fi

# Install gomobile (verify an existing binary's embedded VCS revision before reuse)
GOMOBILE_PIN=17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f
GOMOBILE_BIN="$GOPATH/bin/gomobile-matsuri"
GOMOBILE_REV=""
if [ -x "$GOMOBILE_BIN" ]; then
    GOMOBILE_REV="$(go version -m "$GOMOBILE_BIN" 2>/dev/null | grep -o 'vcs\.revision=[0-9a-f]*' | head -1 | cut -d= -f2 || true)"
fi
if [ ! -x "$GOMOBILE_BIN" ] || [ "$GOMOBILE_REV" != "$GOMOBILE_PIN" ]; then
    rm -f "$GOMOBILE_BIN" "$GOPATH/bin/gobind-matsuri"
    git clone https://github.com/MatsuriDayo/gomobile.git
    pushd gomobile
    git checkout --detach "$GOMOBILE_PIN"
    # Go 1.27 removed the gotypesalias GODEBUG setting pinned by this gomobile branch.
    sed -i '/gotypesalias/d' go.mod
    pushd cmd
    pushd gomobile
    go install -v
    popd
    pushd gobind
    go install -v
    popd
    popd
    popd
    rm -rf gomobile
    mv "$GOPATH/bin/gomobile" "$GOPATH/bin/gomobile-matsuri"
    mv "$GOPATH/bin/gobind" "$GOPATH/bin/gobind-matsuri"
fi

GOBIND=gobind-matsuri gomobile-matsuri init
