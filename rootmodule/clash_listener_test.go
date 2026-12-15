//go:build linux || android

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"fmt"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"
)

// fakeProc builds <root>/<pid>/net/tcp and <root>/<pid>/fd/<n> -> socket:[inode].
func fakeProc(t *testing.T, tcp string, fds map[int][]string) string {
	t.Helper()
	root := t.TempDir()
	for pid, links := range fds {
		base := filepath.Join(root, fmt.Sprint(pid))
		if e := os.MkdirAll(filepath.Join(base, "fd"), 0700); e != nil {
			t.Fatal(e)
		}
		if e := os.MkdirAll(filepath.Join(base, "net"), 0700); e != nil {
			t.Fatal(e)
		}
		if e := os.WriteFile(filepath.Join(base, "net", "tcp"), []byte(tcp), 0600); e != nil {
			t.Fatal(e)
		}
		for i, target := range links {
			if e := os.Symlink(target, filepath.Join(base, "fd", fmt.Sprint(i+3))); e != nil {
				t.Fatal(e)
			}
		}
	}
	return root
}

const tcpHeader = "  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n"

func tcpLine(local string, state string, inode string) string {
	return "   0: " + local + " 00000000:0000 " + state + " 00000000:00000000 00:00000000 00000000     0        0 " + inode + " 1 0000000000000000 100 0 0 10 0\n"
}

func TestClashListenerOwnedByCoreOnly(t *testing.T) {
	// 127.0.0.1:9090 -> 0100007F:2382 (little-endian address, big-endian port).
	tcp := tcpHeader + tcpLine("0100007F:2382", "0A", "4242")
	root := fakeProc(t, tcp, map[int][]string{
		100: {"/dev/null", "socket:[4242]"},
		200: {"socket:[1]"},
	})
	if e := verifyLoopbackListener(root, 100, 9090); e != nil {
		t.Fatal("core-owned listener rejected:", e)
	}
	if e := verifyLoopbackListener(root, 200, 9090); e == nil || e.Error() != "clash_listener_unverified" {
		t.Fatal("foreign listener accepted:", e)
	}
	if e := verifyLoopbackListener(root, 100, 9091); e == nil || e.Error() != "clash_listener_unverified" {
		t.Fatal("missing listener accepted:", e)
	}
}

func TestClashListenerIgnoresNonListenAndWildcard(t *testing.T) {
	tcp := tcpHeader +
		tcpLine("0100007F:2382", "01", "4242") + // ESTABLISHED, not a listener
		tcpLine("00000000:2382", "0A", "4343") // 0.0.0.0:9090
	root := fakeProc(t, tcp, map[int][]string{100: {"socket:[4242]", "socket:[4343]"}})
	if e := verifyLoopbackListener(root, 100, 9090); e == nil {
		t.Fatal("non-listen / wildcard socket accepted as the loopback controller")
	}
}

func TestClashListenerRejectsSharedPort(t *testing.T) {
	// Two loopback listeners on the port (SO_REUSEPORT): one is not the core's.
	tcp := tcpHeader + tcpLine("0100007F:2382", "0A", "4242") + tcpLine("0100007F:2382", "0A", "5555")
	root := fakeProc(t, tcp, map[int][]string{100: {"socket:[4242]"}})
	if e := verifyLoopbackListener(root, 100, 9090); e == nil {
		t.Fatal("port shared with a foreign listener accepted")
	}
}

func TestClashListenerRealProc(t *testing.T) {
	ln, e := net.Listen("tcp", "127.0.0.1:0")
	if e != nil {
		t.Fatal(e)
	}
	defer ln.Close()
	port := ln.Addr().(*net.TCPAddr).Port
	if e := verifyLoopbackListener("/proc", os.Getpid(), port); e != nil {
		t.Fatal("own listener not verified through /proc:", e)
	}
	child := exec.Command("sleep", "30")
	if e := child.Start(); e != nil {
		t.Skip("cannot start helper process:", e)
	}
	defer func() { _ = child.Process.Kill(); _ = child.Wait() }()
	if e := verifyLoopbackListener("/proc", child.Process.Pid, port); e == nil {
		t.Fatal("listener verified against a process that does not own it")
	}
}

func TestClashEndpointVerifiedForRunningCore(t *testing.T) {
	r, _ := fixture(t)
	fake := &fakeClash{selector: "proxy", now: "node-a", secret: "s3cret"}
	stageSelectNode(t, r, fake, map[string]ProfileTag{"1": {Tag: "node-a"}}, true)
	st, err := r.ClashEndpoint()
	if err != nil {
		t.Fatal("running core's own listener rejected:", err)
	}
	if st.ClashAPI == nil || st.ClashAPI.Port <= 0 || !st.ClashAPI.Verified {
		t.Fatal("verified endpoint missing:", st.ClashAPI)
	}
}

func TestClashEndpointFailsClosedWhenListenerNotCore(t *testing.T) {
	r, _ := fixture(t)
	fake := &fakeClash{selector: "proxy", now: "node-a", secret: "s3cret"}
	rev := stageSelectNode(t, r, fake, map[string]ProfileTag{"1": {Tag: "node-a"}}, true)
	// The "core" is now a live process that does not own the controller port:
	// the listener on that port belongs to someone else (this test process).
	child := exec.Command("sleep", "30")
	if e := child.Start(); e != nil {
		t.Skip("cannot start helper process:", e)
	}
	defer func() { _ = child.Process.Kill(); _ = child.Wait() }()
	var coreID ProcessIdentity
	for i := 0; i < 50; i++ {
		id, e := Identity(child.Process.Pid)
		if e == nil && filepath.Base(id.Executable) == "sleep" {
			coreID = id
			break
		}
		time.Sleep(20 * time.Millisecond)
	}
	if coreID.PID == 0 {
		t.Skip("helper identity unavailable")
	}
	self, _ := Identity(os.Getpid())
	st := State{SchemaVersion: Version, Phase: "connected", Revision: rev, RunningRevision: rev,
		ProfileID: 1, ProfileName: "a", Supervisor: self, Core: coreID}
	if e := jsonWrite(r.path("state.json"), st); e != nil {
		t.Fatal(e)
	}
	got, err := r.ClashEndpoint()
	if err == nil || err.Error() != "clash_listener_unverified" {
		t.Fatal("foreign listener must fail closed:", err)
	}
	if got.ClashAPI != nil {
		t.Fatal("unverified endpoint leaked:", got.ClashAPI)
	}
}

func TestClashEndpointRequiresRunningCore(t *testing.T) {
	r, _ := fixture(t)
	if _, err := r.ClashEndpoint(); err == nil || err.Error() != "module_not_running" {
		t.Fatal("stopped module must fail closed:", err)
	}
}

func TestExitLookupListenerAllowsOnlyCoreOwnedWildcard(t *testing.T) {
	wildcard := tcpLine("00000000:2382", "0A", "4242")
	loopback := tcpLine("0100007F:2382", "0A", "5555")
	fds := map[int][]string{100: {"socket:[4242]"}}
	if err := verifyOwnedV4Listener(fakeProc(t, tcpHeader+wildcard, fds), 100, 9090, true); err != nil {
		t.Fatal("core wildcard failure", err)
	}
	if err := verifyOwnedV4Listener(fakeProc(t, tcpHeader+wildcard+loopback, fds), 100, 9090, true); err == nil {
		t.Fatal("foreign loopback listener accepted")
	}
	if err := verifyOwnedV4Listener(fakeProc(t, tcpHeader+loopback, map[int][]string{100: {"socket:[5555]"}}), 100, 9090, true); err == nil {
		t.Fatal("loopback listener accepted without configured wildcard listener")
	}
	if err := verifyOwnedV4Listener(fakeProc(t, tcpHeader+wildcard+loopback, map[int][]string{100: {"socket:[4242]", "socket:[5555]"}}), 100, 9090, true); err != nil {
		t.Fatal("all core-owned listeners rejected", err)
	}
}
