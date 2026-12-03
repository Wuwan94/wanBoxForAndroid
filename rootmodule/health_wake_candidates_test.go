// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
)

func TestWakeCandidateOnlyLooksPastHeadWhenHeadFails(t *testing.T) {
	for _, headAvailable := range []bool{true, false} {
		t.Run(fmt.Sprintf("head available=%v", headAvailable), func(t *testing.T) {
			var mu sync.Mutex
			var seenTail bool
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				tag := strings.TrimSuffix(strings.TrimPrefix(r.URL.Path, "/proxies/"), "/delay")
				switch tag {
				case "tail":
					mu.Lock()
					seenTail = true
					mu.Unlock()
					fmt.Fprint(w, `{"delay":1}`)
				case "backup-1":
					if headAvailable {
						fmt.Fprint(w, `{"delay":90}`)
						return
					}
					http.Error(w, "unavailable", http.StatusGatewayTimeout)
				default:
					http.Error(w, "unavailable", http.StatusGatewayTimeout)
				}
			}))
			defer server.Close()
			c := &clashClient{base: server.URL, client: server.Client()}
			tag, ok := c.bestWakeCandidate(context.Background(), "current", []string{"direct", "backup-1", "current", "backup-2", "backup-3", "tail"}, "https://example.test/")
			want := "backup-1"
			if !headAvailable {
				want = "tail"
			}
			mu.Lock()
			tailProbed := seenTail
			mu.Unlock()
			if !ok || tag != want || tailProbed == headAvailable {
				t.Fatalf("candidate %q, ok=%v, tail probed=%v; want %q, true, %v", tag, ok, tailProbed, want, !headAvailable)
			}
		})
	}
}
