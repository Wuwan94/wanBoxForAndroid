//go:build linux

package module

import (
	"context"
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

// Exercise the public URL/speed entry points with separate Runtime instances,
// as independent wanboxctl invocations would. Files are read only after both
// rootbox processes have started, so completion order is deterministic.
func TestNodeTestConcurrentSessionsAreIsolated(t *testing.T) {
	for _, pair := range []struct {
		name       string
		awgA, awgB bool
	}{
		{"awg_plain", true, false}, {"plain_awg", false, true}, {"awg_awg", true, true},
	} {
		for _, first := range []string{"a", "b"} {
			t.Run(pair.name+"/finish_"+first, func(t *testing.T) {
				r, _ := fixture(t)
				other := *r
				gate := t.TempDir()
				t.Setenv("WANBOX_SESSION_GATE", gate)
				global := filepath.Join(r.ModuleDir, "files", "amneziawg.json")
				if err := os.MkdirAll(filepath.Dir(global), 0700); err != nil {
					t.Fatal(err)
				}
				sentinel := `[{"port":12340,"password":"main-only","config":"{}"}]`
				if err := os.WriteFile(global, []byte(sentinel), 0600); err != nil {
					t.Fatal(err)
				}
				installStubRootbox(t, r, `#!/bin/sh
case "$(cat "$2")" in *session_a*) id=a;; *session_b*) id=b;; *) exit 31;; esac
printf '%s' "$2" > "$WANBOX_SESSION_GATE/path-$id"
touch "$WANBOX_SESSION_GATE/ready-$id"
while [ ! -f "$WANBOX_SESSION_GATE/release-$id" ]; do sleep 0.01; done
cmp "$WANBOX_SESSION_GATE/expected-$id" "$(dirname "$2")/files/amneziawg.json" || exit 32
if [ "$1" = "--url-test" ]; then echo '{"delayMs":42}'; else echo '{"Stage":"complete","Done":true}'; fi
`)
				ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
				defer cancel()
				defer func() {
					for _, id := range []string{"a", "b"} {
						_ = os.WriteFile(filepath.Join(gate, "release-"+id), nil, 0600)
					}
				}()
				makeSidecar := func(enabled bool, port int) string {
					if !enabled {
						return ""
					}
					raw, _ := json.Marshal([]map[string]any{{"port": port, "password": "synthetic-only", "config": "{}"}})
					return string(raw)
				}
				sideA, sideB := makeSidecar(pair.awgA, 12345), makeSidecar(pair.awgB, 12346)
				for id, raw := range map[string]string{"a": sideA, "b": sideB} {
					if raw == "" {
						raw = "[]"
					}
					if err := os.WriteFile(filepath.Join(gate, "expected-"+id), []byte(raw), 0600); err != nil {
						t.Fatal(err)
					}
				}
				results := map[string]chan error{"a": make(chan error, 1), "b": make(chan error, 1)}
				go func() {
					_, err := r.NodeURLTest(ctx, 7, `{"test":"session_a"}`, "http://127.0.0.1/", 1000, sideA)
					results["a"] <- err
				}()
				waitSessionFile(t, ctx, filepath.Join(gate, "ready-a"))
				go func() {
					_, err := other.NodeSpeedTest(ctx, 8, `{"test":"session_b"}`, SpeedTestParams{Mode: SpeedTestModeSimpleDownload, TimeoutMs: 1000}, sideB)
					results["b"] <- err
				}()
				waitSessionFile(t, ctx, filepath.Join(gate, "ready-b"))
				paths := map[string]string{}
				for _, id := range []string{"a", "b"} {
					raw, err := os.ReadFile(filepath.Join(gate, "path-"+id))
					if err != nil {
						t.Fatal(err)
					}
					paths[id] = string(raw)
					for _, check := range []struct {
						path string
						mode os.FileMode
					}{
						{filepath.Dir(paths[id]), 0700},
						{paths[id], 0600},
						{filepath.Join(filepath.Dir(paths[id]), "files"), 0700},
						{filepath.Join(filepath.Dir(paths[id]), "files", "amneziawg.json"), 0600},
					} {
						info, err := os.Stat(check.path)
						if err != nil {
							t.Fatal(err)
						}
						if info.Mode().Perm() != check.mode {
							t.Errorf("unsafe permissions: %s = %v", check.path, info.Mode().Perm())
						}
					}
					if id == "b" {
						info, err := os.Stat(filepath.Join(filepath.Dir(paths[id]), "params.json"))
						if err != nil {
							t.Fatal(err)
						}
						if info.Mode().Perm() != 0600 {
							t.Error("unsafe speed params permissions")
						}
					}
				}
				// Release both even on an assertion failure, so test processes do not leak.
				if filepath.Dir(paths["a"]) == filepath.Dir(paths["b"]) {
					t.Error("concurrent sessions share a directory")
				}
				second := "b"
				if first == "b" {
					second = "a"
				}
				for _, id := range []string{first, second} {
					if err := os.WriteFile(filepath.Join(gate, "release-"+id), nil, 0600); err != nil {
						t.Fatal(err)
					}
					select {
					case err := <-results[id]:
						if err != nil {
							t.Errorf("session %s: %v", id, err)
						}
					case <-ctx.Done():
						t.Fatal(ctx.Err())
					}
					if _, err := os.Stat(filepath.Dir(paths[id])); !os.IsNotExist(err) {
						t.Errorf("session %s directory not removed: %v", id, err)
					}
					if id == first {
						if _, err := os.Stat(paths[second]); err != nil {
							t.Errorf("cleanup removed live sibling config: %v", err)
						}
					}
				}
				raw, err := os.ReadFile(global)
				if err != nil || string(raw) != sentinel {
					t.Errorf("formal/shared sidecar changed: %q, %v", raw, err)
				}
				assertNoNodeTestSessions(t, r)
			})
		}
	}
}

func waitSessionFile(t *testing.T, ctx context.Context, path string) {
	t.Helper()
	ticker := time.NewTicker(time.Millisecond)
	defer ticker.Stop()
	for {
		if _, err := os.Stat(path); err == nil {
			return
		}
		select {
		case <-ctx.Done():
			t.Fatal("rootbox gate: ", ctx.Err())
		case <-ticker.C:
		}
	}
}

func assertNoNodeTestSessions(t *testing.T, r *Runtime) {
	t.Helper()
	entries, err := os.ReadDir(r.ModuleDir)
	if err != nil {
		t.Fatal(err)
	}
	for _, entry := range entries {
		if strings.HasPrefix(entry.Name(), ".node-test-") {
			t.Errorf("session material leaked: %s", entry.Name())
		}
	}
}

func TestNodeTestSessionsCleanUpOnFailureAndCancel(t *testing.T) {
	for _, mode := range []string{"url", "speed"} {
		for _, outcome := range []string{"failure", "garbage", "cancel"} {
			t.Run(mode+"/"+outcome, func(t *testing.T) {
				r, _ := fixture(t)
				gate := t.TempDir()
				t.Setenv("WANBOX_SESSION_READY", filepath.Join(gate, "ready"))
				script := failingRootboxScript
				if outcome == "garbage" {
					script = garbageRootboxScript
				}
				if outcome == "cancel" {
					script = `#!/bin/sh
touch "$WANBOX_SESSION_READY"
exec sleep 30
`
				}
				installStubRootbox(t, r, script)
				ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
				defer cancel()
				done := make(chan error, 1)
				go func() {
					awg := `[{"port":12345,"password":"synthetic-only","config":"{}"}]`
					if mode == "url" {
						_, err := r.NodeURLTest(ctx, 7, `{}`, "http://127.0.0.1/", 1000, awg)
						done <- err
					} else {
						_, err := r.NodeSpeedTest(ctx, 7, `{}`, SpeedTestParams{Mode: SpeedTestModeSimpleDownload, TimeoutMs: 1000}, awg)
						done <- err
					}
				}()
				if outcome == "cancel" {
					waitSessionFile(t, ctx, filepath.Join(gate, "ready"))
					cancel()
				}
				select {
				case err := <-done:
					if err == nil {
						t.Fatal("expected failure")
					}
				case <-time.After(6 * time.Second):
					t.Fatal("session did not return")
				}
				assertNoNodeTestSessions(t, r)
			})
		}
	}
}

func TestNodeTestRejectsInvalidSidecarWithoutTouchingOtherSessions(t *testing.T) {
	for _, mode := range []string{"url", "speed"} {
		for _, raw := range []string{"broken", "null", "[]", "{}", `[{"port":0,"password":"synthetic-only","config":"{}"}]`, `[{"port":12345,"password":"","config":"{}"}]`, `[{"port":12345,"password":"synthetic-only","config":"broken"}]`} {
			t.Run(mode+"/"+raw, func(t *testing.T) {
				r, _ := fixture(t)
				global := filepath.Join(r.ModuleDir, "files", "amneziawg.json")
				if err := os.MkdirAll(filepath.Dir(global), 0700); err != nil {
					t.Fatal(err)
				}
				if err := os.WriteFile(global, []byte("sentinel"), 0600); err != nil {
					t.Fatal(err)
				}
				var err error
				if mode == "url" {
					_, err = r.NodeURLTest(context.Background(), 7, `{}`, "http://127.0.0.1/", 1000, raw)
				} else {
					_, err = r.NodeSpeedTest(context.Background(), 7, `{}`, SpeedTestParams{Mode: SpeedTestModeSimpleDownload, TimeoutMs: 1000}, raw)
				}
				if err == nil || err.Error() != "node_test_invalid_amneziawg" {
					t.Fatalf("unexpected error: %v", err)
				}
				data, err := os.ReadFile(global)
				if err != nil || string(data) != "sentinel" {
					t.Errorf("unrelated sidecar changed: %q %v", data, err)
				}
				assertNoNodeTestSessions(t, r)
			})
		}
	}
}
