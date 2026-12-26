// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// 复审 #2：安装校验读取 package-manifest.json 的 build 段（pack.py 写入的构建来源）。
// 存在时必须格式完整（内核版本、40 位 pin、64 位补丁 SHA-256、sing-box 替换来源），
// 畸形一律 package_build_metadata_invalid；不存在时仍接受（旧打包器产物与热更新兼容窗口）。
func writeManifestBuild(t *testing.T, r *Runtime, build any) {
	t.Helper()
	path := filepath.Join(r.ModuleDir, "package-manifest.json")
	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	var m map[string]any
	if err = json.Unmarshal(raw, &m); err != nil {
		t.Fatal(err)
	}
	if build == nil {
		delete(m, "build")
	} else {
		m["build"] = build
	}
	if err = jsonWrite(path, m); err != nil {
		t.Fatal(err)
	}
}

func validBuild() map[string]any {
	return map[string]any{
		"singBoxVersion":      "v1.15.0-beta.6",
		"singBoxPinnedCommit": "ad93cbc1c4088f025dcc57842f66e76cb8c29085",
		"compatPatch":         map[string]any{"name": "sing-box-beta6-wanbox-compat.patch", "sha256": strings.Repeat("a", 64)},
		"singBoxSource":       map[string]any{"replace": "../../sing-box-netproxy", "treeSha256": strings.Repeat("b", 64), "head": nil},
		"binaries": map[string]any{
			"bin/rootbox":   map[string]any{"available": true, "go": "go1.27.5", "vcsRevision": strings.Repeat("c", 40), "vcsModified": false},
			"bin/wanboxctl": map[string]any{"available": false},
		},
	}
}

func TestPackageManifestRejectsMalformedBuildProvenance(t *testing.T) {
	for name, mutate := range map[string]func(map[string]any){
		"short pin":      func(b map[string]any) { b["singBoxPinnedCommit"] = "ad93cbc1" },
		"bad version":    func(b map[string]any) { b["singBoxVersion"] = "latest" },
		"bad patch hash": func(b map[string]any) { b["compatPatch"] = map[string]any{"name": "x.patch", "sha256": "zz"} },
		"missing patch":  func(b map[string]any) { delete(b, "compatPatch") },
		"no replace":     func(b map[string]any) { b["singBoxSource"] = map[string]any{"replace": ""} },
		"bad tree hash": func(b map[string]any) {
			b["singBoxSource"] = map[string]any{"replace": "../../sing-box-netproxy", "treeSha256": "nope"}
		},
		"missing binary": func(b map[string]any) { delete(b["binaries"].(map[string]any), "bin/wanboxctl") },
	} {
		t.Run(name, func(t *testing.T) {
			r, _ := fixture(t)
			packageFixture(t, r)
			build := validBuild()
			mutate(build)
			writeManifestBuild(t, r, build)
			if _, err := packageManifest(r.ModuleDir); err == nil || err.Error() != "package_build_metadata_invalid" {
				t.Fatalf("malformed build provenance accepted: %v", err)
			}
		})
	}
}

func TestPackageManifestReadsValidBuildProvenanceAndToleratesLegacyAbsence(t *testing.T) {
	r, _ := fixture(t)
	packageFixture(t, r)
	writeManifestBuild(t, r, validBuild())
	m, err := packageManifest(r.ModuleDir)
	if err != nil {
		t.Fatal(err)
	}
	if m.Build == nil || m.Build.SingBoxVersion != "v1.15.0-beta.6" || m.Build.CompatPatch.SHA256 != strings.Repeat("a", 64) {
		t.Fatalf("build provenance not read: %+v", m.Build)
	}
	writeManifestBuild(t, r, nil)
	if _, err = packageManifest(r.ModuleDir); err != nil {
		t.Fatalf("legacy package without build provenance must remain installable: %v", err)
	}
}
