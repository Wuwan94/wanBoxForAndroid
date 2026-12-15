// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"net/http"
	"net/http/httptest"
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
