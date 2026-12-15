// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"net/http"
	"net/http/httptest"
	"net/url"
	"testing"
	"time"
)

func TestExitLookupRejectsNonProviderInputs(t *testing.T) {
	cs := &channelServer{token: "test-token"}
	for _, tc := range []struct {
		method, query, token string
		code                 int
	}{
		{"GET", "provider=ipify", "wrong", 403},
		{"POST", "provider=ipify", "test-token", 405},
		{"GET", "provider=ipify&provider=ipify", "test-token", 400},
		{"GET", "provider=ipify&url=https://fixture.invalid", "test-token", 400},
		{"GET", "provider=scamalytics&ip=127.0.0.1", "test-token", 400},
		{"GET", "provider=proxycheck&ip=192.168.4.2", "test-token", 400},
		{"GET", "provider=scamalytics&ip=2001%3Adb8%3A%3A1%2Ffoo", "test-token", 400},
		{"GET", "provider=ippure&ip=1.1.1.1", "test-token", 400},
	} {
		req := httptest.NewRequest(tc.method, "/v1/exit-lookup?"+tc.query, nil)
		req.Header.Set("X-Wanbox-Token", tc.token)
		w := httptest.NewRecorder()
		cs.serveExitLookup(w, req)
		if w.Code != tc.code || w.Body.Len() != 0 {
			t.Errorf("%s: got status=%d body=%q, want %d and no body", tc.query, w.Code, w.Body.String(), tc.code)
		}
	}
	u, bound, deadline, ok := exitProvider("provider=scamalytics&ip=2001%3Adb8%3A%3A1")
	if !ok || u != "https://scamalytics.com/ip/2001:db8::1" || bound != 256<<10 || deadline != 6500*time.Millisecond {
		t.Fatalf("wrong bounded provider %q %d %v %v", u, bound, deadline, ok)
	}
}

func TestExitLookupTransportUsesProxyAndRejectsRedirectsAndOversize(t *testing.T) {
	proxy := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Host != "fixture.invalid" || r.Header.Get("Proxy-Authorization") != "Basic dGVzdDp0ZXN0" {
			t.Error("unexpected proxy request")
		}
		switch r.URL.Path {
		case "/ok":
			_, _ = w.Write([]byte("ok"))
		case "/large":
			_, _ = w.Write([]byte("too large"))
		case "/redirect":
			http.Redirect(w, r, "http://fixture.invalid/must-not-follow", http.StatusFound)
		case "/stall":
			<-r.Context().Done()
		default:
			t.Error("unexpected outbound request")
			w.WriteHeader(503)
		}
	}))
	defer proxy.Close()
	proxyURL, err := url.Parse(proxy.URL)
	if err != nil {
		t.Fatal(err)
	}
	proxyURL.User = url.UserPassword("test", "test")
	const target = "http://fixture.invalid"
	data, err := fetchExitProvider(context.Background(), proxyURL, target+"/ok", 2, time.Second)
	if err != nil || string(data) != "ok" {
		t.Fatalf("expected proxy response: %q, %v", data, err)
	}
	for _, path := range []string{"/redirect", "/large", "/stall"} {
		if _, err := fetchExitProvider(context.Background(), proxyURL, target+path, 2, 75*time.Millisecond); err == nil {
			t.Errorf("unexpected success: %s", path)
		}
	}
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if _, err := fetchExitProvider(ctx, proxyURL, target+"/stall", 2, time.Second); err == nil {
		t.Fatal("cancelled query succeeded")
	}
}

func TestGeoLookupPublicLiteralAndMatchingReply(t *testing.T) {
	for _, ip := range []string{"9.9.9.9", "2620:fe::fe"} {
		target, limit, timeout, ok := exitProvider("provider=geojs&ip=" + url.QueryEscape(ip))
		if !ok || target != "https://get.geojs.io/v1/ip/geo/"+ip+".json" || limit != 64<<10 || timeout != 2800*time.Millisecond {
			t.Fatalf("unexpected GeoJS target or limits: %q %d %s %t", target, limit, timeout, ok)
		}
	}
	for _, ip := range []string{"", "localhost", "127.0.0.1", "100.127.1.2", "198.19.1.2", "192.0.2.1", "240.1.2.3", "fc00::1", "2001:db8::1", "::ffff:192.168.1.2", "2620:fe::fe%eth0", "9.9.9.9/other"} {
		if _, _, _, ok := exitProvider("provider=geojs&ip=" + url.QueryEscape(ip)); ok {
			t.Errorf("accepted %q", ip)
		}
	}
	for _, query := range []string{"provider=geojs", "provider=geojs&ip=9.9.9.9&ip=1.1.1.1", "provider=geojs&ip=9.9.9.9&url=https://fixture.invalid"} {
		if _, _, _, ok := exitProvider(query); ok {
			t.Errorf("accepted %q", query)
		}
	}
	if !geoReplyMatches([]byte(`{"ip":"2620:fe:0:0:0:0:0:fe"}`), "2620:fe::fe") {
		t.Error("equivalent IPv6 rejected")
	}
	for _, body := range []string{`{"ip":"1.1.1.1"}`, `{"city":"Test"}`, `{"ip":null}`, `not JSON`} {
		if geoReplyMatches([]byte(body), "9.9.9.9") {
			t.Errorf("accepted %s", body)
		}
	}
}
