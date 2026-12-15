// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"strconv"
	"time"
)

// The caller chooses a public diagnostic provider, never a URL or proxy.
func exitProvider(rawQuery string) (target string, limit int, timeout time.Duration, ok bool) {
	q, err := url.ParseQuery(rawQuery)
	if err != nil || len(q["provider"]) != 1 {
		return
	}
	provider := q.Get("provider")
	limit, timeout = 64<<10, 2800*time.Millisecond
	switch provider {
	case "ipwhois":
		target = "https://ipwho.is/"
	case "ipsb":
		target = "https://api.ip.sb/geoip"
	case "cloudflare":
		target = "https://cloudflare.com/cdn-cgi/trace"
	case "ipify":
		target = "https://api.ipify.org?format=json"
	case "ippure":
		target, timeout = "https://my.ippure.com/v1/info", 6500*time.Millisecond
	case "geojs":
		ip, valid := geoLookupAddress(q.Get("ip"))
		if len(q) != 2 || len(q["ip"]) != 1 || !valid {
			return "", 0, 0, false
		}
		return "https://get.geojs.io/v1/ip/geo/" + ip.String() + ".json", limit, timeout, true
	case "scamalytics", "proxycheck":
		if len(q) != 2 || len(q["ip"]) != 1 {
			return "", 0, 0, false
		}
		ip, err := netip.ParseAddr(q.Get("ip"))
		if err != nil || ip.Zone() != "" || !ip.Unmap().IsGlobalUnicast() || ip.Unmap().IsPrivate() {
			return "", 0, 0, false
		}
		addr := url.PathEscape(q.Get("ip"))
		if provider == "scamalytics" {
			target, limit = "https://scamalytics.com/ip/"+addr, 256<<10
		} else {
			target = "https://proxycheck.io/v2/" + addr + "?vpn=1&risk=1"
		}
		return target, limit, 6500 * time.Millisecond, true
	default:
		return
	}
	return target, limit, timeout, len(q) == 1
}

// Keep private, documentation, benchmark and shared carrier addresses local.
var geoNonPublic = []netip.Prefix{
	netip.MustParsePrefix("0.0.0.0/8"), netip.MustParsePrefix("100.64.0.0/10"),
	netip.MustParsePrefix("192.0.0.0/24"), netip.MustParsePrefix("192.0.2.0/24"),
	netip.MustParsePrefix("198.18.0.0/15"), netip.MustParsePrefix("198.51.100.0/24"),
	netip.MustParsePrefix("203.0.113.0/24"), netip.MustParsePrefix("240.0.0.0/4"),
	netip.MustParsePrefix("2001::/23"), netip.MustParsePrefix("2001:db8::/32"),
	netip.MustParsePrefix("2002::/16"), netip.MustParsePrefix("3fff::/20"),
}
var geoGlobalV6 = netip.MustParsePrefix("2000::/3")

func geoLookupAddress(raw string) (netip.Addr, bool) {
	ip, err := netip.ParseAddr(raw)
	if err != nil || ip.Zone() != "" {
		return netip.Addr{}, false
	}
	ip = ip.Unmap()
	if !ip.IsGlobalUnicast() || ip.IsPrivate() || (ip.Is6() && !geoGlobalV6.Contains(ip)) {
		return netip.Addr{}, false
	}
	for _, prefix := range geoNonPublic {
		if prefix.Contains(ip) {
			return netip.Addr{}, false
		}
	}
	return ip, true
}

func geoReplyMatches(body []byte, requested string) bool {
	var reply struct {
		IP string `json:"ip"`
	}
	if json.Unmarshal(body, &reply) != nil {
		return false
	}
	got, ok := geoLookupAddress(reply.IP)
	want, valid := geoLookupAddress(requested)
	return ok && valid && got == want
}

func (r *Runtime) exitProxy(st State) (*url.URL, error) {
	unavailable := errors.New("exit_proxy_unavailable")
	if st.Phase != "connected" || !revisionName.MatchString(st.RunningRevision) || !SameProcess(st.Core) {
		return nil, unavailable
	}
	var cfg struct {
		Inbounds []struct {
			Type   string `json:"type"`
			Tag    string `json:"tag"`
			Listen string `json:"listen"`
			Port   int    `json:"listen_port"`
			Users  []struct {
				Username string
				Password string
			} `json:"users"`
		} `json:"inbounds"`
	}
	if readJSON(r.path("generations", st.RunningRevision, "run", "config.json"), &cfg, MaxConfigBytes) != nil {
		return nil, unavailable
	}
	var proxy *url.URL
	for _, in := range cfg.Inbounds {
		if in.Tag != "mixed-in" {
			continue
		}
		if proxy != nil || in.Type != "mixed" || (in.Listen != "127.0.0.1" && in.Listen != "0.0.0.0") || len(in.Users) > 1 {
			return nil, unavailable
		}
		if err := verifyOwnedV4Listener("/proc", st.Core.PID, in.Port, in.Listen == "0.0.0.0"); err != nil {
			return nil, unavailable
		}
		proxy = &url.URL{Scheme: "http", Host: net.JoinHostPort("127.0.0.1", strconv.Itoa(in.Port))}
		if len(in.Users) == 1 {
			proxy.User = url.UserPassword(in.Users[0].Username, in.Users[0].Password)
		}
	}
	if proxy == nil || !r.exitStillCurrent(st) {
		return nil, unavailable
	}
	return proxy, nil
}

func (r *Runtime) exitStillCurrent(st State) bool {
	current := r.Status()
	return current.Phase == "connected" && current.RunningRevision == st.RunningRevision && current.Core == st.Core && SameProcess(st.Core)
}

func (cs *channelServer) serveExitLookup(w http.ResponseWriter, req *http.Request) {
	if !cs.authorized(req) {
		w.WriteHeader(http.StatusForbidden)
		return
	}
	if req.Method != http.MethodGet {
		w.Header().Set("Allow", http.MethodGet)
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	target, limit, timeout, ok := exitProvider(req.URL.RawQuery)
	if !ok {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	select {
	case cs.exitSlots <- struct{}{}:
		defer func() { <-cs.exitSlots }()
	default:
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	st := cs.runtime.Status()
	proxy, err := cs.runtime.exitProxy(st)
	if err != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	body, err := fetchExitProvider(req.Context(), proxy, target, limit, timeout)
	if err != nil || !cs.runtime.exitStillCurrent(st) ||
		(req.URL.Query().Get("provider") == "geojs" && !geoReplyMatches(body, req.URL.Query().Get("ip"))) {
		w.WriteHeader(http.StatusBadGateway)
		return
	}
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Content-Type", "text/plain; charset=utf-8")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	_, _ = w.Write(body)
}

func fetchExitProvider(ctx context.Context, proxy *url.URL, target string, limit int, timeout time.Duration) ([]byte, error) {
	transport := &http.Transport{Proxy: http.ProxyURL(proxy), DisableKeepAlives: true}
	defer transport.CloseIdleConnections()
	client := &http.Client{Transport: transport, Timeout: timeout, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, target, nil)
	if err != nil {
		return nil, err
	}
	request.Header.Set("User-Agent", "Mozilla/5.0")
	response, err := client.Do(request)
	if err != nil {
		return nil, err
	}
	defer response.Body.Close()
	if response.StatusCode < 200 || response.StatusCode >= 300 {
		return nil, errors.New("exit_provider_rejected")
	}
	body, err := io.ReadAll(io.LimitReader(response.Body, int64(limit)+1))
	if err != nil {
		return nil, err
	}
	if len(body) > limit {
		return nil, errors.New("exit_provider_response_too_large")
	}
	return body, nil
}
