// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestRouteTraceChannelGuards(t *testing.T) {
	const token = "0123456789abcdef0123456789abcdef"
	cs := &channelServer{runtime: New(t.TempDir(), t.TempDir()), token: token, traceSlot: make(chan struct{}, 1), groupCheckSlot: make(chan struct{}, 1)}
	for _, tc := range []struct {
		method, query, token string
		status               int
	}{
		{"GET", "target=example.org&network=tcp&port=443", "wrong", http.StatusForbidden},
		{"POST", "target=example.org&network=tcp&port=443", token, http.StatusMethodNotAllowed},
		{"GET", "target=example.org&network=tcp&port=443&mode=other", token, http.StatusBadRequest},
		{"GET", "target=example.org&network=tcp&port=443&port=80", token, http.StatusBadRequest},
		{"GET", "target=example.org&network=tcp&port=443&mode=rulesets", token, http.StatusServiceUnavailable},
		// preview.9 P1-2：策略组端点走同一 token/单槽守卫；member 只允许 group-pin 携带。
		{"GET", "target=proxy&network=tcp&port=1&mode=group-snapshot", token, http.StatusServiceUnavailable},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-check", token, http.StatusServiceUnavailable},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-pin&member=node-a", token, http.StatusServiceUnavailable},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-pin&member=", token, http.StatusServiceUnavailable},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-snapshot&member=node-a", token, http.StatusBadRequest},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-pin&member=a&member=b", token, http.StatusBadRequest},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-pin&member=" + strings.Repeat("m", 256), token, http.StatusBadRequest},
		{"GET", "target=proxy&network=tcp&port=1&mode=group-snapshot", "wrong", http.StatusForbidden},
	} {
		req := httptest.NewRequest(tc.method, "/v1/route-trace?"+tc.query, nil)
		req.Header.Set("X-Wanbox-Token", tc.token)
		w := httptest.NewRecorder()
		cs.serveRouteTrace(w, req)
		if w.Code != tc.status {
			t.Errorf("%s %s: got %d want %d", tc.method, tc.query, w.Code, tc.status)
		}
	}
}

// preview.1 复审 P2-2：group-check（最长 62s）与短查询分槽，互不阻塞。
// 本地无存活 exit 时通过槽位检查的请求在 exitStillCurrent 处返回 503，
// 以此证明它没有被对方槽位挡成 429（真机存活时即 200）。
func TestRouteTraceGroupCheckSlotIsSeparate(t *testing.T) {
	const token = "0123456789abcdef0123456789abcdef"
	newServer := func() *channelServer {
		return &channelServer{
			runtime:        New(t.TempDir(), t.TempDir()),
			token:          token,
			traceSlot:      make(chan struct{}, 1),
			groupCheckSlot: make(chan struct{}, 1),
		}
	}
	do := func(cs *channelServer, mode string) (int, string) {
		req := httptest.NewRequest(http.MethodGet,
			"/v1/route-trace?target=proxy&network=tcp&port=1&mode="+mode, nil)
		req.Header.Set("X-Wanbox-Token", token)
		w := httptest.NewRecorder()
		cs.serveRouteTrace(w, req)
		return w.Code, w.Header().Get("Retry-After")
	}

	cs := newServer()
	cs.groupCheckSlot <- struct{}{} // 预占长检测槽
	if code, retry := do(cs, "group-check"); code != http.StatusTooManyRequests || retry != "1" {
		t.Errorf("group-check with occupied groupCheckSlot: got %d Retry-After %q, want 429/1", code, retry)
	}
	if code, _ := do(cs, "group-snapshot"); code == http.StatusTooManyRequests {
		t.Errorf("group-snapshot blocked by group-check slot: got 429, want it to enter (503 without live exit)")
	}

	cs = newServer()
	cs.traceSlot <- struct{}{} // 预占短查询槽
	if code, retry := do(cs, "group-snapshot"); code != http.StatusTooManyRequests || retry != "1" {
		t.Errorf("group-snapshot with occupied traceSlot: got %d Retry-After %q, want 429/1", code, retry)
	}
	if code, _ := do(cs, "group-check"); code == http.StatusTooManyRequests {
		t.Errorf("group-check blocked by trace slot: got 429, want it to enter (503 without live exit)")
	}
}
