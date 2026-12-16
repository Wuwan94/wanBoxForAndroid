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
	cs := &channelServer{runtime: New(t.TempDir(), t.TempDir()), token: token, traceSlot: make(chan struct{}, 1)}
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
