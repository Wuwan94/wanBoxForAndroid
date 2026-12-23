#!/bin/bash
set -euo pipefail

rm -rf .build 2>/dev/null || true

if [ -z "${GOPATH:-}" ]; then
    GOPATH=$(go env GOPATH)
fi

# Install gomobile
if [ ! -f "$GOPATH/bin/gomobile-matsuri" ]; then
    git clone https://github.com/MatsuriDayo/gomobile.git
    pushd gomobile
    git checkout --detach 17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f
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
    rm -rf gomobile
    mv "$GOPATH/bin/gomobile" "$GOPATH/bin/gomobile-matsuri"
    mv "$GOPATH/bin/gobind" "$GOPATH/bin/gobind-matsuri"
fi

GOBIND=gobind-matsuri gomobile-matsuri init
