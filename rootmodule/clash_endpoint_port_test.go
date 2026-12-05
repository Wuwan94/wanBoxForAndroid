// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"encoding/json"
	"net/http"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
)

func TestReadClashModeTargetAcceptsNonDefaultLoopbackPort(t *testing.T) {
	rev := strings.Repeat("a", 64)
	r := setupTestRuntime(t, rev, `{"experimental":{"clash_api":{"external_controller":"127.0.0.1:41234","secret":"sec","default_mode":"rule"}}}`)
	target, err := r.readClashModeTarget(rev)
	if err != nil {
		t.Fatalf("non-default loopback port rejected: %v", err)
	}
	if target.Endpoint != "http://127.0.0.1:41234" {
		t.Fatalf("endpoint = %q, want http://127.0.0.1:41234", target.Endpoint)
	}
	if target.Secret != "sec" || target.Mode != "rule" {
		t.Fatalf("target = %+v", target)
	}
}

func TestReadClashModeTargetRejectsBadControllers(t *testing.T) {
	rev := strings.Repeat("b", 64)
	cases := []string{
		"0.0.0.0:9090",
		"localhost:9090",
		"127.0.0.1:0",
		"127.0.0.1:65536",
		"127.0.0.1:09090",
		"127.0.0.1",
		"[::1]:9090",
		"",
	}
	for _, controller := range cases {
		cfg := `{"experimental":{"clash_api":{"external_controller":"` + controller + `","secret":"sec","default_mode":"rule"}}}`
		r := setupTestRuntime(t, rev, cfg)
		if _, err := r.readClashModeTarget(rev); err == nil {
			t.Fatalf("controller %q accepted", controller)
		}
	}
}

// anyLoopbackRewriter maps every 127.0.0.1:<port> request to a local httptest
// server, so the test observes the port the production code actually chose.
type anyLoopbackRewriter struct {
	targetHost string
	rt         http.RoundTripper
}

func (a *anyLoopbackRewriter) RoundTrip(req *http.Request) (*http.Response, error) {
	if strings.HasPrefix(req.URL.Host, "127.0.0.1:") {
		clone := req.Clone(req.Context())
		u := *req.URL
		u.Host = a.targetHost
		clone.URL = &u
		if a.rt != nil {
			return a.rt.RoundTrip(clone)
		}
		return http.DefaultTransport.RoundTrip(clone)
	}
	if a.rt != nil {
		return a.rt.RoundTrip(req)
	}
	return http.DefaultTransport.RoundTrip(req)
}

func TestAlignClashModeUsesConfiguredPortWithoutRestart(t *testing.T) {
	rev := strings.Repeat("c", 64)
	var patchCalls, getCalls int32
	serverMode := "rule"
	ts := newIPv4ModeTestServer(t, http.HandlerFunc(func(w http.ResponseWriter, req *http.Request) {
		if req.Header.Get("Authorization") != "Bearer port-secret" {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		switch req.Method {
		case http.MethodPatch:
			atomic.AddInt32(&patchCalls, 1)
			var body map[string]string
			if err := json.NewDecoder(req.Body).Decode(&body); err != nil {
				w.WriteHeader(http.StatusBadRequest)
				return
			}
			serverMode = body["mode"]
			w.WriteHeader(http.StatusNoContent)
		case http.MethodGet:
			atomic.AddInt32(&getCalls, 1)
			_ = json.NewEncoder(w).Encode(map[string]string{"mode": serverMode})
		default:
			w.WriteHeader(http.StatusMethodNotAllowed)
		}
	}))
	defer ts.Close()
	u, _ := url.Parse(ts.URL)
	client := &http.Client{Transport: &anyLoopbackRewriter{targetHost: u.Host, rt: ts.Client().Transport}}

	r := setupTestRuntime(t, rev, `{"experimental":{"clash_api":{"external_controller":"127.0.0.1:41234","secret":"port-secret","default_mode":"direct"}}}`)
	before, err := r.CurrentRevision()
	if err != nil {
		t.Fatalf("current revision: %v", err)
	}
	guard := func() error { return nil }
	if err := r.alignClashModeInternal(context.Background(), rev, client, guard); err != nil {
		t.Fatalf("align on configured port failed: %v", err)
	}
	if atomic.LoadInt32(&patchCalls) != 1 || atomic.LoadInt32(&getCalls) != 1 {
		t.Fatalf("calls patch=%d get=%d, want 1/1", patchCalls, getCalls)
	}
	if serverMode != "direct" {
		t.Fatalf("server mode = %q, want direct", serverMode)
	}
	// No config apply / restart: the current generation and its files are untouched.
	if after, err := r.CurrentRevision(); err != nil || after != before {
		t.Fatalf("revision changed %q -> %q", before, after)
	}
}
