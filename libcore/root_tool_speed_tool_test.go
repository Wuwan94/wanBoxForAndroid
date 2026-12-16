// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"errors"
	"net/http"
	"testing"
)

func TestParseRootSpeedToolParamsWhitelist(t *testing.T) {
	for _, raw := range []string{
		`{"provider":"cloudflare"}`,
		`{"provider":"apple","proto":"h3","direct":true}`,
		`{"provider":"ookla","city":"Tokyo","proto":"h1","upload":true}`,
	} {
		if _, err := parseRootSpeedToolParams(raw); err != nil {
			t.Fatalf("rejected %s: %v", raw, err)
		}
	}
	for _, raw := range []string{
		`{"provider":"evil"}`,
		`{"provider":"ookla","proto":"h9"}`,
		`{"provider":"ookla","city":"a&b=1"}`,
		`not-json`,
	} {
		if _, err := parseRootSpeedToolParams(raw); err == nil {
			t.Fatalf("accepted %s", raw)
		}
	}
}

func TestParseRootAppleEndpoint(t *testing.T) {
	if c, colo := parseRootAppleEndpoint("usnyc1-apple.example"); c != "US" || colo != "NYC" {
		t.Fatalf("got %q %q", c, colo)
	}
	if c, colo := parseRootAppleEndpoint("ab"); c != "" || colo != "" {
		t.Fatalf("short host got %q %q", c, colo)
	}
}

func TestRootSpeedToolMedian(t *testing.T) {
	if got := rootSpeedToolMedianMs([]int64{30, 10, 20}); got != 20 {
		t.Fatalf("median=%d", got)
	}
	if got := rootSpeedToolMedianMs(nil); got != 0 {
		t.Fatalf("empty median=%d", got)
	}
	if rpm := int(60000 / rootSpeedToolMedianMs([]int64{200})); rpm != 300 {
		t.Fatalf("rpm=%d", rpm)
	}
}

// closeRecordingTransport 模拟 http3.Transport：实现 io.Closer 与 CloseIdleConnections。
type closeRecordingTransport struct {
	closed, idleClosed int
}

func (c *closeRecordingTransport) RoundTrip(*http.Request) (*http.Response, error) {
	return nil, errors.New("unreachable")
}
func (c *closeRecordingTransport) Close() error          { c.closed++; return nil }
func (c *closeRecordingTransport) CloseIdleConnections() { c.idleClosed++ }

// preview.9 复审 P2-5：HTTP/3 探活失败回退 h2 时必须显式关闭 h3 Transport。
func TestRootSpeedToolH3FallbackClosesTransport(t *testing.T) {
	h3 := &closeRecordingTransport{}
	h2 := &closeRecordingTransport{}
	client, proto := rootSpeedToolPreferReachable(&http.Client{Transport: h3}, "h3", false, func() (*http.Client, string) {
		return &http.Client{Transport: h2}, "h2"
	})
	if proto != "h2" || client.Transport != h2 {
		t.Fatalf("expected h2 fallback, got %s", proto)
	}
	if h3.closed != 1 {
		t.Fatalf("h3 transport must be closed exactly once on fallback, closed=%d", h3.closed)
	}

	kept := &closeRecordingTransport{}
	client, proto = rootSpeedToolPreferReachable(&http.Client{Transport: kept}, "h3", true, func() (*http.Client, string) {
		t.Fatal("reachable h3 must not build a fallback")
		return nil, ""
	})
	if proto != "h3" || client.Transport != kept || kept.closed != 0 {
		t.Fatalf("reachable h3 must be kept open: proto=%s closed=%d", proto, kept.closed)
	}
}

func TestRootSpeedToolReleaseClosesClosableTransports(t *testing.T) {
	h3 := &closeRecordingTransport{}
	rootSpeedToolRelease(&http.Client{Transport: h3})
	if h3.closed != 1 {
		t.Fatalf("closable transport must be closed on release, closed=%d", h3.closed)
	}
	rootSpeedToolRelease(nil)
	rootSpeedToolRelease(&http.Client{Transport: &http.Transport{}})
}
