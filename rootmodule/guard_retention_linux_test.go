//go:build linux

// @author 雾晚
package module

import (
	"context"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"
)

// kernelGuardFake models pref-9001 blackhole rules in the kernel so tests run the
// real routeGuard/drainGuardRules logic without root or mutating host networking.
type kernelGuardFake struct {
	mu    sync.Mutex
	count int
}

func installKernelGuardFake(t *testing.T, initial int) *kernelGuardFake {
	t.Helper()
	f := &kernelGuardFake{count: initial}
	oldRun := guardRun
	guardRun = func(_ context.Context, args ...string) (string, error) {
		f.mu.Lock()
		defer f.mu.Unlock()
		joined := strings.Join(args, " ")
		switch joined {
		case "rule add pref 9001 blackhole":
			f.count++
			return "", nil
		case "rule del pref 9001":
			if f.count == 0 {
				return "RTNETLINK answers: No such file or directory", errors.New("exit status 2")
			}
			f.count--
			return "", nil
		case "rule show", "rule list":
			var b strings.Builder
			b.WriteString("0:\tfrom all lookup local\n")
			for i := 0; i < f.count; i++ {
				b.WriteString("9001:\tfrom all blackhole\n")
			}
			b.WriteString("32766:\tfrom all lookup main\n")
			return b.String(), nil
		}
		return "unexpected ip args: " + joined, errors.New("exit status 1")
	}
	t.Cleanup(func() { guardRun = oldRun })
	return f
}

func (f *kernelGuardFake) rules() int {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.count
}

func statusGuardRetained(t *testing.T, r *Runtime) bool {
	t.Helper()
	b, err := json.Marshal(r.Status())
	if err != nil {
		t.Fatal(err)
	}
	var m map[string]any
	if err := json.Unmarshal(b, &m); err != nil {
		t.Fatal(err)
	}
	v, _ := m["guardRetained"].(bool)
	return v
}

func installStartableBinaries(t *testing.T, r *Runtime) {
	t.Helper()
	bin := filepath.Join(r.ModuleDir, "bin")
	if err := os.MkdirAll(bin, 0700); err != nil {
		t.Fatal(err)
	}
	cli := moduleTestCLI(t, r, "")
	core := `#!/bin/sh
if grep -q 'fail_start' "$1"; then exit 1; fi
trap 'rm -f "$4" "$3"; exit 0' TERM INT
echo $$ > "$3"
echo ready > "$4"
while [ ! -e "$5" ]; do sleep 0.1; done
rm -f "$4" "$3"
`
	for name, body := range map[string]string{"wanboxctl": cli, "rootbox": core} {
		fp := filepath.Join(bin, name)
		_ = os.Remove(fp)
		if err := os.WriteFile(fp, []byte(body), 0700); err != nil {
			t.Fatal(err)
		}
		if err := os.Chmod(fp, 0700); err != nil {
			t.Fatal(err)
		}
	}
}

func TestR1RollbackRemoveFailureThenNormalStartDrains9001(t *testing.T) {
	r, target, _ := hotFixture(t, false)
	// Exercise the production routeGuard path backed by the fake kernel table.
	r.installRouteGuard = nil
	kern := installKernelGuardFake(t, 0)
	locked := filepath.Join(target, "locked")
	t.Cleanup(func() { _ = os.Chmod(locked, 0755) })
	lockedMade := false
	r.installStart = func(context.Context) error {
		// Make os.RemoveAll(target) inside rollback fail deterministically.
		if err := os.Mkdir(locked, 0755); err != nil {
			return err
		}
		if err := os.WriteFile(filepath.Join(locked, "keep"), []byte("x"), 0600); err != nil {
			return err
		}
		if err := os.Chmod(locked, 0555); err != nil {
			return err
		}
		lockedMade = true
		return errors.New("new_core_start_failed")
	}
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()
	err := r.Activate(ctx, target)
	if err == nil || err.Error() != "install_rollback_failed" {
		t.Fatalf("Activate error = %v, want install_rollback_failed (lockedMade=%v)", err, lockedMade)
	}
	// Fail-closed: rollback failed, guard is still blackholing pref 9001.
	if kern.rules() == 0 {
		t.Fatal("guard must stay up while rollback failed, rules = 0")
	}
	if !statusGuardRetained(t, r) {
		t.Fatal("guardRetained must be true after rollback internal failure leaves guard on")
	}

	// User recovers and performs a normal Start: retained guard must be drained.
	if err := os.Chmod(locked, 0755); err != nil {
		t.Fatal(err)
	}
	_ = os.RemoveAll(locked)
	installStartableBinaries(t, r)
	t.Cleanup(func() { _ = r.Stop(context.Background()) })
	if err := r.Start(ctx); err != nil {
		t.Fatalf("normal Start after recovery failed: %v", err)
	}
	if kern.rules() != 0 {
		t.Fatalf("pref 9001 still present after normal Start: %d", kern.rules())
	}
	if _, e := os.Stat(r.path("runtime", guardRetainedMarker)); !os.IsNotExist(e) {
		t.Fatalf("retained guard marker survived normal Start: %v", e)
	}
	if statusGuardRetained(t, r) {
		t.Fatal("guardRetained still true after drain")
	}
}

func TestR1RollbackCleanupStopFailureRetainsGuardAndDrainsOnStop(t *testing.T) {
	r, target, _ := hotFixture(t, false)
	r.installRouteGuard = nil
	kern := installKernelGuardFake(t, 0)
	calls := 0
	r.installStop = func(context.Context) error {
		calls++
		if calls == 2 {
			return errors.New("rollback_cleanup_stop_failed")
		}
		return nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	err := r.Activate(ctx, target)
	if err == nil || err.Error() != "install_rollback_cleanup_failed" {
		t.Fatalf("Activate error = %v, want install_rollback_cleanup_failed", err)
	}
	if kern.rules() == 0 {
		t.Fatal("guard must stay on after failed rollback cleanup")
	}
	if !statusGuardRetained(t, r) {
		t.Fatal("guardRetained must be true after rollback cleanup failure")
	}
	if err := r.Stop(ctx); err != nil {
		t.Fatalf("normal Stop failed: %v", err)
	}
	if kern.rules() != 0 || statusGuardRetained(t, r) {
		t.Fatalf("normal Stop did not drain guard: rules=%d retained=%v", kern.rules(), statusGuardRetained(t, r))
	}
}

func TestR1MarkerWriteFailureFallsBackAndDrains(t *testing.T) {
	r, target, _ := hotFixture(t, true)
	r.installRouteGuard = nil
	kern := installKernelGuardFake(t, 0)
	primary := r.path("runtime", guardRetainedMarker)
	// A non-empty directory at the primary marker path makes AtomicWrite's
	// final os.Rename fail deterministically (even after init() chmods runtime 0700).
	if err := os.MkdirAll(primary, 0700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(primary, "blocker"), []byte("x"), 0600); err != nil {
		t.Fatal(err)
	}
	r.installStart = func(context.Context) error { return errors.New("start_failed") }
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	err := r.Activate(ctx, target)
	if err == nil || err.Error() != "install_rollback_start_failed" {
		t.Fatalf("Activate error = %v, want install_rollback_start_failed", err)
	}
	if info, e := os.Stat(primary); e != nil || !info.IsDir() {
		t.Fatalf("test precondition broken: primary marker path changed: %v %v", info, e)
	}
	if !statusGuardRetained(t, r) {
		t.Fatal("guardRetained must stay true via fallback when primary marker write fails")
	}
	if err := os.RemoveAll(primary); err != nil {
		t.Fatal(err)
	}
	if err := r.Stop(ctx); err != nil {
		t.Fatalf("normal Stop failed: %v", err)
	}
	if kern.rules() != 0 || statusGuardRetained(t, r) {
		t.Fatalf("normal Stop did not drain guard after marker failure: rules=%d retained=%v", kern.rules(), statusGuardRetained(t, r))
	}
	if _, e := os.Stat(filepath.Join(r.Root, "guard-retained.fallback")); !os.IsNotExist(e) {
		t.Fatalf("fallback marker not removed after drain: %v", e)
	}
}

func TestR1ApplyRestartRollbackSuccessDrainRetainedGuard(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	defer cancel()

	t.Run("Apply", func(t *testing.T) {
		r, s := fixture(t)
		if _, err := r.Apply(ctx, s); err != nil {
			t.Fatal(err)
		}
		kern := installKernelGuardFake(t, 1)
		if err := os.MkdirAll(r.path("runtime"), 0700); err != nil {
			t.Fatal(err)
		}
		if err := AtomicWrite(r.path("runtime", guardRetainedMarker), []byte("1"), 0600); err != nil {
			t.Fatal(err)
		}
		s.ProfileName = "applied-after-retain"
		s.ExpectedRevision = mustCurrentRev(t, r)
		if _, err := r.Apply(ctx, s); err != nil {
			t.Fatalf("Apply failed: %v", err)
		}
		if kern.rules() != 0 || statusGuardRetained(t, r) {
			t.Fatalf("Apply success left guard: rules=%d retained=%v", kern.rules(), statusGuardRetained(t, r))
		}
	})

	t.Run("Restart", func(t *testing.T) {
		r, s := fixture(t)
		if _, err := r.Apply(ctx, s); err != nil {
			t.Fatal(err)
		}
		installStartableBinaries(t, r)
		t.Cleanup(func() { _ = r.Stop(context.Background()) })
		kern := installKernelGuardFake(t, 1)
		if err := os.MkdirAll(r.path("runtime"), 0700); err != nil {
			t.Fatal(err)
		}
		if err := AtomicWrite(r.path("runtime", guardRetainedMarker), []byte("1"), 0600); err != nil {
			t.Fatal(err)
		}
		if err := r.Restart(ctx); err != nil {
			t.Fatalf("Restart failed: %v", err)
		}
		if kern.rules() != 0 || statusGuardRetained(t, r) {
			t.Fatalf("Restart success left guard: rules=%d retained=%v", kern.rules(), statusGuardRetained(t, r))
		}
	})

	t.Run("Rollback", func(t *testing.T) {
		r, s := fixture(t)
		first, err := r.Apply(ctx, s)
		if err != nil {
			t.Fatal(err)
		}
		s.ExpectedRevision = first.Revision
		s.ProfileName = "second-rev"
		if _, err := r.Apply(ctx, s); err != nil {
			t.Fatal(err)
		}
		kern := installKernelGuardFake(t, 1)
		if err := AtomicWrite(r.path("runtime", guardRetainedMarker), []byte("1"), 0600); err != nil {
			t.Fatal(err)
		}
		if err := r.Rollback(ctx); err != nil {
			t.Fatalf("Rollback failed: %v", err)
		}
		if kern.rules() != 0 || statusGuardRetained(t, r) {
			t.Fatalf("Rollback success left guard: rules=%d retained=%v", kern.rules(), statusGuardRetained(t, r))
		}
	})
}

func mustCurrentRev(t *testing.T, r *Runtime) string {
	t.Helper()
	rev, err := r.CurrentRevision()
	if err != nil {
		t.Fatal(err)
	}
	return rev
}

func TestR1NoMarkerKernelResidueSweptOnStop(t *testing.T) {
	r, _ := fixture(t)
	kern := installKernelGuardFake(t, 2)
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	if err := r.Stop(ctx); err != nil {
		t.Fatalf("Stop failed: %v", err)
	}
	if kern.rules() != 0 {
		t.Fatalf("leftover 9001 rules without markers not swept on Stop: %d", kern.rules())
	}
}
