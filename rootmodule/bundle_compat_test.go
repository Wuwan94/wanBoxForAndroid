package module

import (
	"bytes"
	"encoding/json"
	"os"
	"path/filepath"
	"testing"
)

func TestDecodeSnapshotBundleProtocol(t *testing.T) {
	_, s := fixture(t)
	for name, tc := range map[string]struct {
		protocol int
		wantErr  string
	}{
		"match":         {ConfigProtocolVersion, ""},
		"missing (old)": {0, "module_bundle_mismatch"},
		"newer app":     {ConfigProtocolVersion + 1, "module_bundle_mismatch"},
	} {
		t.Run(name, func(t *testing.T) {
			s.ConfigProtocol = tc.protocol
			raw, _ := json.Marshal(s)
			if tc.protocol == 0 {
				var m map[string]any
				_ = json.Unmarshal(raw, &m)
				delete(m, "configProtocol")
				raw, _ = json.Marshal(m)
			}
			_, err := DecodeSnapshot(bytes.NewReader(raw))
			got := ""
			if err != nil {
				got = err.Error()
			}
			if got != tc.wantErr {
				t.Fatalf("want %q, got %q", tc.wantErr, got)
			}
		})
	}
}

func TestStatusReportsModuleVersionAndProtocol(t *testing.T) {
	r, _ := fixture(t)
	if e := os.WriteFile(filepath.Join(r.ModuleDir, "module.prop"), []byte("id=wanbox\nversionCode=2053\n"), 0600); e != nil {
		t.Fatal(e)
	}
	s := r.Status()
	if s.ModuleVersionCode != 2053 || s.ConfigProtocol != ConfigProtocolVersion {
		t.Fatalf("status bundle fields: code=%d protocol=%d", s.ModuleVersionCode, s.ConfigProtocol)
	}
}

func TestPackageManifestBundleMetadataFailClosed(t *testing.T) {
	cases := map[string]struct {
		mutate  func(*PackageManifest)
		wantErr string
	}{
		"ok":               {func(*PackageManifest) {}, ""},
		"missing protocol": {func(m *PackageManifest) { m.ConfigProtocol = 0 }, "package_bundle_metadata_missing"},
		"missing code":     {func(m *PackageManifest) { m.ModuleVersionCode = 0 }, "package_bundle_metadata_missing"},
		"protocol differs": {func(m *PackageManifest) { m.ConfigProtocol = ConfigProtocolVersion + 1 }, "module_bundle_mismatch"},
		"code differs":     {func(m *PackageManifest) { m.ModuleVersionCode = 2052 }, "package_version_mismatch"},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			r, _ := fixture(t)
			packageFixture(t, r)
			path := filepath.Join(r.ModuleDir, "package-manifest.json")
			var m PackageManifest
			if e := readJSON(path, &m, 64<<10); e != nil {
				t.Fatal(e)
			}
			tc.mutate(&m)
			if e := jsonWrite(path, m); e != nil {
				t.Fatal(e)
			}
			_, err := packageManifest(r.ModuleDir)
			got := ""
			if err != nil {
				got = err.Error()
			}
			if got != tc.wantErr {
				t.Fatalf("want %q, got %q", tc.wantErr, got)
			}
		})
	}
}
