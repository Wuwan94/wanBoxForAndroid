// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"bufio"
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

// P1-10: the manager sends the Clash API secret to 127.0.0.1:<port>. Before it
// does, root confirms the running core actually owns that loopback listener, so
// another local process that grabbed the port (core not running yet, core
// crashed, port squatted) never receives the secret. The check is read-only and
// Fail-Closed: any doubt is clash_listener_unverified and no endpoint is
// returned.

const tcpListenState = "0A"

// loopbackV4Hex is 127.0.0.1 as /proc/net/tcp prints it on little-endian
// kernels (arm64/x86 Android): the raw __be32 printed with %08X.
const loopbackV4Hex = "0100007F"

// verifyLoopbackListener succeeds only when every LISTEN socket bound to
// 127.0.0.1:port in the core's network namespace (<procRoot>/<pid>/net/tcp)
// is held by an fd of that same process (<procRoot>/<pid>/fd/* ->
// socket:[inode]), and there is at least one such socket. Wildcard binds,
// non-listening sockets and other ports are ignored; a second, foreign
// listener sharing the port (SO_REUSEPORT) fails the check.
func verifyLoopbackListener(procRoot string, pid, port int) error {
	return verifyOwnedV4Listener(procRoot, pid, port, false)
}

// The mixed inbound may bind wildcard when LAN sharing is enabled. Require
// ownership of both wildcard and loopback matches in that mode.
func verifyOwnedV4Listener(procRoot string, pid, port int, wildcard bool) error {
	unverified := errors.New("clash_listener_unverified")
	if pid <= 1 || port <= 0 || port > 65535 {
		return unverified
	}
	base := filepath.Join(procRoot, strconv.Itoa(pid))
	wantLoopback := fmt.Sprintf("%s:%04X", loopbackV4Hex, port)
	wantWildcard := fmt.Sprintf("00000000:%04X", port)
	hasExpected := false
	f, e := os.Open(filepath.Join(base, "net", "tcp"))
	if e != nil {
		return unverified
	}
	defer f.Close()
	inodes := map[string]struct{}{}
	scanner := bufio.NewScanner(f)
	first := true
	for scanner.Scan() {
		if first { // header line
			first = false
			continue
		}
		fields := strings.Fields(scanner.Text())
		if len(fields) < 10 {
			continue
		}
		if !strings.EqualFold(fields[3], tcpListenState) {
			continue
		}
		isLoopback := strings.EqualFold(fields[1], wantLoopback)
		isWildcard := strings.EqualFold(fields[1], wantWildcard)
		if !isLoopback && !isWildcard {
			continue
		}
		// Require the configured bind address and verify every loopback or
		// wildcard listener on this port, since either can receive a request
		// sent to 127.0.0.1 when SO_REUSEPORT is in use.
		hasExpected = hasExpected || (wildcard && isWildcard) || (!wildcard && isLoopback)
		inode := fields[9]
		if inode == "" || inode == "0" || strings.Trim(inode, "0123456789") != "" {
			return unverified
		}
		inodes[inode] = struct{}{}
	}
	if scanner.Err() != nil || !hasExpected {
		return unverified
	}
	entries, e := os.ReadDir(filepath.Join(base, "fd"))
	if e != nil {
		return unverified
	}
	owned := map[string]struct{}{}
	for _, entry := range entries {
		target, e := os.Readlink(filepath.Join(base, "fd", entry.Name()))
		if e != nil || !strings.HasPrefix(target, "socket:[") || !strings.HasSuffix(target, "]") {
			continue
		}
		owned[strings.TrimSuffix(strings.TrimPrefix(target, "socket:["), "]")] = struct{}{}
	}
	for inode := range inodes {
		if _, ok := owned[inode]; !ok {
			return unverified
		}
	}
	return nil
}

// ClashEndpoint backs the read-only `clash endpoint` CLI command: it returns
// the running generation's loopback controller port only when the module is
// connected, the recorded core is still the same live process, the config's
// controller is bound to 127.0.0.1, and root verified that the core owns the
// listener. The response never includes the secret.
func (r *Runtime) ClashEndpoint() (State, error) {
	st := r.Status()
	if st.Phase != "connected" || st.RunningRevision == "" ||
		strings.ContainsAny(st.RunningRevision, `/\`) || strings.Contains(st.RunningRevision, "..") {
		return st, errors.New("module_not_running")
	}
	if !SameProcess(st.Core) {
		return st, errors.New("module_not_running")
	}
	var cfg struct {
		Experimental struct {
			ClashAPI *struct {
				ExternalController string `json:"external_controller"`
			} `json:"clash_api"`
		} `json:"experimental"`
	}
	if e := readJSON(r.path("generations", st.RunningRevision, "run", "config.json"), &cfg, MaxConfigBytes); e != nil {
		return st, errors.New("clash_api_disabled")
	}
	api := cfg.Experimental.ClashAPI
	if api == nil || api.ExternalController == "" {
		return st, errors.New("clash_api_disabled")
	}
	host, rawPort, e := net.SplitHostPort(api.ExternalController)
	port, pe := strconv.Atoi(rawPort)
	if e != nil || pe != nil || host != "127.0.0.1" || strconv.Itoa(port) != rawPort {
		return st, errors.New("clash_listener_unverified")
	}
	if e := verifyLoopbackListener("/proc", st.Core.PID, port); e != nil {
		return st, e
	}
	// Re-check identity after the scan: a core that exited (and whose pid was
	// reused) during the check must not be reported as verified.
	if !SameProcess(st.Core) {
		return st, errors.New("module_not_running")
	}
	st.ClashAPI = &ClashAPIEndpoint{Port: port, Verified: true}
	return st, nil
}
