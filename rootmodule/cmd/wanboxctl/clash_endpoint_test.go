// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package main

import (
	"path/filepath"
	"testing"
	module "wanbox/module"
)

func TestClashEndpointCommandRequiresRootAndFailsClosedWhenDown(t *testing.T) {
	r := module.New(filepath.Join(t.TempDir(), "data"), t.TempDir())
	if _, err := readClashEndpoint(r, 2000); err == nil || err.Error() != "root_required" {
		t.Fatal("non-root clash endpoint accepted:", err)
	}
	state, err := readClashEndpoint(r, 0)
	if err == nil || err.Error() != "module_not_running" || state.ClashAPI != nil {
		t.Fatal("stopped module did not fail closed:", state.ClashAPI, err)
	}
}
