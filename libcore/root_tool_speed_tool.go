// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"context"
	"crypto/tls"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"
	"unicode"

	"github.com/sagernet/quic-go"
	"github.com/sagernet/quic-go/http3"
	"github.com/sagernet/sing-box/adapter"
	M "github.com/sagernet/sing/common/metadata"
)

// PR-5 extended speed test, adapted from OwnBox toolbox_speedtest.go to the
// Root-only one-shot channel: Cloudflare / Apple CDN / Ookla selection,
// optional city search for Ookla, HTTP/1.1, HTTP/2 or HTTP/3 (with fallback),
// duration-bounded sampled download+upload phases, loaded-latency median RPM.
// No arbitrary URLs, redirects, retries beyond the bounded phase loop, history
// persistence on the Root side, or direct fallback are introduced here.

const (
	rootSpeedToolDownloadCap = 25_000_000
	rootSpeedToolUploadCap   = 10_000_000
	rootSpeedToolDownloadDur = 6 * time.Second
	rootSpeedToolUploadDur   = 5 * time.Second
)

type rootSpeedToolParams struct {
	Provider string `json:"provider"`
	City     string `json:"city,omitempty"`
	Proto    string `json:"proto,omitempty"`
	Direct   bool   `json:"direct,omitempty"`
	Upload   bool   `json:"upload,omitempty"`
}

type rootSpeedToolTarget struct {
	latencyURL  string
	downloadURL string
	uploadURL   string
	server      string
	city        string
	colo        string
	country     string
}

func parseRootSpeedToolParams(raw string) (rootSpeedToolParams, error) {
	var p rootSpeedToolParams
	if err := json.Unmarshal([]byte(raw), &p); err != nil {
		return p, errors.New("invalid speed-tool parameters")
	}
	switch p.Provider {
	case "cloudflare", "apple", "ookla":
	default:
		return p, errors.New("invalid speed-tool provider")
	}
	p.Proto = strings.ToLower(strings.TrimSpace(p.Proto))
	switch p.Proto {
	case "", "auto", "h1", "h2", "h3":
	default:
		return p, errors.New("invalid speed-tool protocol")
	}
	p.City = strings.TrimSpace(p.City)
	if len([]rune(p.City)) > 60 {
		return p, errors.New("invalid speed-tool city")
	}
	for _, r := range p.City {
		if unicode.IsControl(r) || strings.ContainsRune("&?#%/@\\", r) {
			return p, errors.New("invalid speed-tool city")
		}
	}
	return p, nil
}

func parseRootAppleEndpoint(host string) (string, string) {
	label, _, _ := strings.Cut(host, "-")
	if len(label) < 5 {
		return "", ""
	}
	for _, r := range label[:5] {
		if r < 'a' || r > 'z' {
			return "", ""
		}
	}
	return strings.ToUpper(label[:2]), strings.ToUpper(label[2:5])
}

func rootSpeedToolMedianMs(values []int64) int64 {
	if len(values) == 0 {
		return 0
	}
	sorted := append([]int64(nil), values...)
	sort.Slice(sorted, func(i, j int) bool { return sorted[i] < sorted[j] })
	return sorted[len(sorted)/2]
}

func rootSpeedToolHTTPClient(outbound adapter.Outbound, proto string, threads int) (*http.Client, string) {
	return rootSpeedToolHTTPClientWithRouter(outbound, proto, threads, nil)
}

func rootSpeedToolHTTPClientWithRouter(outbound adapter.Outbound, proto string, threads int, router adapter.DNSRouter) (*http.Client, string) {
	if proto == "h3" {
		tr := &http3.Transport{
			TLSClientConfig: &tls.Config{MinVersion: tls.VersionTLS12},
			QUICConfig: &quic.Config{
				MaxIdleTimeout:     10 * time.Second,
				MaxIncomingStreams: -1,
			},
			Dial: func(ctx context.Context, addr string, tlsCfg *tls.Config, cfg *quic.Config) (*quic.Conn, error) {
				host, portStr, err := net.SplitHostPort(addr)
				if err != nil {
					return nil, err
				}
				port, err := strconv.ParseUint(portStr, 10, 16)
				if err != nil {
					return nil, err
				}
				var ipAddr netip.Addr
				if router != nil {
					addrs, err := router.Lookup(ctx, host, adapter.DNSQueryOptions{})
					if err != nil || len(addrs) == 0 {
						return nil, errors.New("resolve failed for h3")
					}
					ipAddr = addrs[0]
				} else {
					addrs, err := net.DefaultResolver.LookupIPAddr(ctx, host)
					if err != nil || len(addrs) == 0 {
						return nil, errors.New("resolve failed for h3")
					}
					var ok bool
					ipAddr, ok = netip.AddrFromSlice(addrs[0].IP)
					if !ok {
						return nil, errors.New("resolve failed for h3")
					}
				}
				target := netip.AddrPortFrom(ipAddr.Unmap(), uint16(port))
				pc, err := outbound.ListenPacket(ctx, M.SocksaddrFromNetIP(target))
				if err != nil {
					return nil, err
				}
				qTr := &quic.Transport{Conn: pc}
				qConn, qErr := qTr.Dial(ctx, net.UDPAddrFromAddrPort(target), tlsCfg, cfg)
				if qErr != nil {
					_ = qTr.Close()
					_ = pc.Close()
					return nil, qErr
				}
				go func() {
					<-qConn.Context().Done()
					_ = qTr.Close()
					_ = pc.Close()
				}()
				return qConn, nil
			},
		}
		return &http.Client{Transport: tr, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}, "h3"
	}
	tr := &http.Transport{
		ForceAttemptHTTP2:  proto != "h1",
		DisableCompression: true,
		MaxConnsPerHost:    threads + 2,
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			return outbound.DialContext(ctx, network, M.ParseSocksaddr(address))
		},
	}
	if proto == "h1" {
		tr.TLSNextProto = map[string]func(string, *tls.Conn) http.RoundTripper{}
	}
	return &http.Client{Transport: tr, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}, proto
}

// rootSpeedToolPreferReachable 保留可达的首选客户端；不可达时先显式关闭其 Transport
// （http3.Transport 持有 QUIC 连接与 UDP socket，只 CloseIdleConnections 不会释放），再换回退客户端。
// @author 雾晚: preview.9 复审 P2-5。
func rootSpeedToolPreferReachable(primary *http.Client, primaryProto string, reachable bool, fallback func() (*http.Client, string)) (*http.Client, string) {
	if reachable {
		return primary, primaryProto
	}
	rootSpeedToolRelease(primary)
	return fallback()
}

// rootSpeedToolRelease 释放客户端持有的连接：能 Close 的 Transport（http3）直接 Close，否则关闭空闲连接。
func rootSpeedToolRelease(client *http.Client) {
	if client == nil || client.Transport == nil {
		return
	}
	if closer, ok := client.Transport.(io.Closer); ok {
		_ = closer.Close()
		return
	}
	if tr, ok := client.Transport.(interface{ CloseIdleConnections() }); ok {
		tr.CloseIdleConnections()
	}
}

func rootSpeedToolProbe(ctx context.Context, client *http.Client, rawURL string) int64 {
	ctx, cancel := context.WithTimeout(ctx, 2*time.Second)
	defer cancel()
	q, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
	if err != nil {
		return 0
	}
	q.Header.Set("Cache-Control", "no-store")
	start := time.Now()
	r, err := client.Do(q)
	if err != nil {
		return 0
	}
	defer r.Body.Close()
	_, _ = io.Copy(io.Discard, io.LimitReader(r.Body, 4096))
	if r.StatusCode >= 400 {
		return 0
	}
	return max(1, time.Since(start).Milliseconds())
}

type rootSpeedToolOoklaServer struct {
	Host     string   `json:"host"`
	Name     string   `json:"name"`
	Cc       string   `json:"cc"`
	Sponsor  string   `json:"sponsor"`
	Distance *float64 `json:"distance,omitempty"`
}

func rootSpeedToolBaseURL(host string) string {
	trimmed := strings.TrimSpace(host)
	if strings.HasPrefix(trimmed, "http://") || strings.HasPrefix(trimmed, "https://") {
		return strings.TrimRight(trimmed, "/")
	}
	return "https://" + strings.TrimRight(trimmed, "/")
}

func rootSpeedToolResolve(ctx context.Context, client *http.Client, p rootSpeedToolParams) (rootSpeedToolTarget, error) {
	switch p.Provider {
	case "apple":
		q, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://mensura.cdn-apple.com/api/v1/gm/config", nil)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		r, err := client.Do(q)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		body, _ := io.ReadAll(io.LimitReader(r.Body, 64*1024))
		_ = r.Body.Close()
		var cfg struct {
			TestEndpoint string `json:"test_endpoint"`
			Urls         struct {
				Small  string `json:"small_https_download_url"`
				Large  string `json:"large_https_download_url"`
				Upload string `json:"https_upload_url"`
			} `json:"urls"`
		}
		if r.StatusCode != http.StatusOK || json.Unmarshal(body, &cfg) != nil || cfg.Urls.Large == "" || cfg.Urls.Upload == "" {
			return rootSpeedToolTarget{}, errors.New("apple endpoint unavailable")
		}
		latURL := cfg.Urls.Small
		if latURL == "" {
			latURL = cfg.Urls.Large
		}
		country, colo := parseRootAppleEndpoint(cfg.TestEndpoint)
		return rootSpeedToolTarget{
			latencyURL: latURL, downloadURL: cfg.Urls.Large, uploadURL: cfg.Urls.Upload,
			server: boundedDiagnosticText(cfg.TestEndpoint, 96), city: "", colo: colo, country: country,
		}, nil
	case "ookla":
		listURL := "https://www.speedtest.net/api/js/servers?engine=js&limit=10&https_functional=true"
		if p.City != "" {
			listURL += "&search=" + url.QueryEscape(p.City)
		}
		q, err := http.NewRequestWithContext(ctx, http.MethodGet, listURL, nil)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		r, err := client.Do(q)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		body, _ := io.ReadAll(io.LimitReader(r.Body, 256*1024))
		_ = r.Body.Close()
		if r.StatusCode != http.StatusOK {
			return rootSpeedToolTarget{}, errors.New("ookla servers unavailable")
		}
		var servers []rootSpeedToolOoklaServer
		if json.Unmarshal(body, &servers) != nil {
			return rootSpeedToolTarget{}, errors.New("ookla servers unavailable")
		}
		best := rootSpeedToolTarget{}
		bestMs := int64(0)
		probed := 0
		for _, s := range servers {
			if strings.TrimSpace(s.Host) == "" {
				continue
			}
			base := rootSpeedToolBaseURL(s.Host)
			if probed >= 5 {
				if bestMs == 0 {
					best = rootSpeedToolTarget{
						latencyURL:  base + "/latency.txt",
						downloadURL: base + "/download?size=" + strconv.Itoa(rootSpeedToolDownloadCap),
						uploadURL:   base + "/upload",
						server:      boundedDiagnosticText(s.Host, 96),
						city:        boundedDiagnosticText(s.Name, 64),
						country:     strings.ToUpper(s.Cc),
					}
				}
				break
			}
			probed++
			ms := rootSpeedToolProbe(ctx, client, base+"/latency.txt")
			if ms > 0 && (bestMs == 0 || ms < bestMs) {
				bestMs = ms
				best = rootSpeedToolTarget{
					latencyURL:  base + "/latency.txt",
					downloadURL: base + "/download?size=" + strconv.Itoa(rootSpeedToolDownloadCap),
					uploadURL:   base + "/upload",
					server:      boundedDiagnosticText(s.Host, 96),
					city:        boundedDiagnosticText(s.Name, 64),
					country:     strings.ToUpper(s.Cc),
				}
			}
		}
		if best.latencyURL == "" {
			return rootSpeedToolTarget{}, errors.New("ookla server unavailable")
		}
		return best, nil
	default: // cloudflare
		q, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://speed.cloudflare.com/cdn-cgi/trace", nil)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		r, err := client.Do(q)
		if err != nil {
			return rootSpeedToolTarget{}, err
		}
		body, _ := io.ReadAll(io.LimitReader(r.Body, 8192))
		_ = r.Body.Close()
		if r.StatusCode != http.StatusOK {
			return rootSpeedToolTarget{}, errors.New("cloudflare trace unavailable")
		}
		trace := map[string]string{}
		for _, line := range strings.Split(string(body), "\n") {
			if k, v, ok := strings.Cut(line, "="); ok {
				trace[strings.TrimSpace(k)] = strings.TrimSpace(v)
			}
		}
		colo := strings.ToUpper(trace["colo"])
		country := cloudflareColoCountry[colo]
		if country == "" {
			country = strings.ToUpper(trace["loc"])
		}
		return rootSpeedToolTarget{
			latencyURL:  "https://speed.cloudflare.com/__down?bytes=0",
			downloadURL: "https://speed.cloudflare.com/__down?bytes=" + strconv.Itoa(rootSpeedToolDownloadCap),
			uploadURL:   "https://speed.cloudflare.com/__up",
			server:      "speed.cloudflare.com", colo: colo, country: country,
		}, nil
	}
}

type rootSpeedRepeatReader struct {
	data []byte
}

func (r *rootSpeedRepeatReader) Read(p []byte) (int, error) {
	if len(r.data) == 0 {
		return 0, io.EOF
	}
	n := copy(p, r.data)
	return n, nil
}

type rootSpeedCountingWriter struct{ total *atomic.Int64 }

func (w rootSpeedCountingWriter) Write(p []byte) (int, error) {
	w.total.Add(int64(len(p)))
	return len(p), nil
}

type rootSpeedCountingReader struct {
	r     io.Reader
	total *atomic.Int64
}

func (c rootSpeedCountingReader) Read(p []byte) (int, error) {
	n, err := c.r.Read(p)
	if n > 0 {
		c.total.Add(int64(n))
	}
	return n, err
}

func rootToolSpeedExtended(ctx context.Context, outbound adapter.Outbound, threads int, p rootSpeedToolParams, router adapter.DNSRouter) (rootTraceResult, error) {
	if outbound == nil || (threads != 1 && threads != 4 && threads != 8) {
		return rootTraceResult{}, errors.New("speed outbound unavailable")
	}
	ctx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()

	resolveProto := p.Proto
	if resolveProto == "h3" || resolveProto == "" || resolveProto == "auto" {
		resolveProto = "h2"
	}
	resolveClient, _ := rootSpeedToolHTTPClient(outbound, resolveProto, threads)
	target, err := rootSpeedToolResolve(ctx, resolveClient, p)
	if err != nil {
		return rootTraceResult{}, err
	}

	loadClient, actualProto := rootSpeedToolHTTPClientWithRouter(outbound, p.Proto, threads, router)
	if p.Proto == "h3" {
		// HTTP/3 not reachable through this outbound: close the QUIC transport and fall back to HTTP/2.
		reachable := rootSpeedToolProbe(ctx, loadClient, target.latencyURL) != 0
		loadClient, actualProto = rootSpeedToolPreferReachable(loadClient, actualProto, reachable, func() (*http.Client, string) {
			return rootSpeedToolHTTPClient(outbound, "h2", threads)
		})
	}
	probeClient, _ := rootSpeedToolHTTPClient(outbound, "h2", threads)
	if p.Proto == "h1" {
		probeClient, _ = rootSpeedToolHTTPClient(outbound, "h1", threads)
	}
	defer func() {
		rootSpeedToolRelease(loadClient)
		rootSpeedToolRelease(probeClient)
	}()

	idleCtx, idleCancel := context.WithTimeout(ctx, 2*time.Second)
	idle := rootSpeedToolProbe(idleCtx, loadClient, target.latencyURL)
	idleCancel()

	runPhase := func(upload bool) (int64, time.Duration, []float64, []int64, string) {
		capBytes := int64(rootSpeedToolDownloadCap)
		dur := rootSpeedToolDownloadDur
		if upload {
			capBytes = rootSpeedToolUploadCap
			dur = rootSpeedToolUploadDur
		}
		phaseCtx, phaseCancel := context.WithTimeout(ctx, dur)
		defer phaseCancel()
		var total atomic.Int64
		var mu sync.Mutex
		samples := []float64{}
		loaded := []int64{}
		protoSeen := ""
		var protoOnce sync.Once
		var wg sync.WaitGroup
		stop := make(chan struct{})
		var sampler sync.WaitGroup
		sampler.Add(1)
		go func() {
			defer sampler.Done()
			ticker := time.NewTicker(700 * time.Millisecond)
			defer ticker.Stop()
			for {
				select {
				case <-stop:
					return
				case <-ticker.C:
					if ms := rootSpeedToolProbe(phaseCtx, probeClient, target.latencyURL); ms > 0 {
						mu.Lock()
						loaded = append(loaded, ms)
						mu.Unlock()
					}
				}
			}
		}()
		start := time.Now()
		sampleDone := make(chan struct{})
		go func() {
			defer close(sampleDone)
			lastBytes := int64(0)
			lastTime := start
			ticker := time.NewTicker(200 * time.Millisecond)
			defer ticker.Stop()
			for {
				select {
				case <-phaseCtx.Done():
					return
				case now := <-ticker.C:
					cur := total.Load()
					elapsed := now.Sub(lastTime).Seconds()
					if elapsed > 0 {
						mbps := float64(cur-lastBytes) * 8 / elapsed / 1_000_000
						mu.Lock()
						samples = append(samples, mbps)
						mu.Unlock()
					}
					lastBytes = cur
					lastTime = now
				}
			}
		}()
		uploadChunk := make([]byte, 256*1024)
		for i := range uploadChunk {
			uploadChunk[i] = byte(i % 251)
		}
		for range threads {
			wg.Add(1)
			go func() {
				defer wg.Done()
				buf := make([]byte, 32*1024)
				for phaseCtx.Err() == nil {
					remaining := capBytes - total.Load()
					if remaining <= 0 {
						return
					}
					var body io.Reader
					var req *http.Request
					var err error
					chunk := remaining
					if chunk > 2*1024*1024 {
						chunk = 2 * 1024 * 1024
					}
					if upload {
						body = rootSpeedCountingReader{r: io.LimitReader(&rootSpeedRepeatReader{data: uploadChunk}, chunk), total: &total}
						req, err = http.NewRequestWithContext(phaseCtx, http.MethodPost, target.uploadURL, body)
						if err != nil {
							return
						}
						req.ContentLength = chunk
					} else {
						req, err = http.NewRequestWithContext(phaseCtx, http.MethodGet, target.downloadURL, nil)
						if err != nil {
							return
						}
					}
					req.Header.Set("Cache-Control", "no-store")
					r, err := loadClient.Do(req)
					if err != nil {
						return
					}
					protoOnce.Do(func() { protoSeen = r.Proto })
					if upload {
						_, _ = io.CopyBuffer(io.Discard, io.LimitReader(r.Body, chunk), buf)
						// CountingReader already credited request bytes; the copy above
						// only drains the response. Re-credit guard: upload total is
						// measured by the request reader, so reset response copy effect
						// is nil because Discard writer is not counting.
						_ = r.Body.Close()
					} else {
						copied, _ := io.CopyBuffer(rootSpeedCountingWriter{total: &total}, io.LimitReader(r.Body, chunk), buf)
						_ = r.Body.Close()
						if copied == 0 {
							return
						}
					}
					if total.Load() >= capBytes {
						return
					}
				}
			}()
		}
		wg.Wait()
		elapsed := time.Since(start)
		phaseCancel()
		close(stop)
		sampler.Wait()
		<-sampleDone
		return total.Load(), elapsed, samples, loaded, protoSeen
	}

	// NOTE on upload counting: rootSpeedCountingReader credits bytes as the
	// transport reads the request body. If the server closes early the credit
	// can overstate delivered bytes; the phase is duration-bounded and requires
	// at least 1 MiB credited before reporting a rate.

	result := rootTraceResult{
		Target:    boundedDiagnosticText(target.server, 96),
		Outcome:   "speed-tool",
		Steps:     []rootTraceStep{},
		Outbound:  boundedDiagnosticText(outbound.Tag(), 96),
		LatencyMs: idle,
		Provider:  p.Provider,
		Server:    boundedDiagnosticText(target.server, 96),
		City:      boundedDiagnosticText(target.city, 64),
		Colo:      boundedDiagnosticText(target.colo, 32),
		Country:   boundedDiagnosticText(target.country, 32),
	}
	allLoaded := []int64{}
	if p.Upload {
		b, elapsed, samples, loaded, proto := runPhase(true)
		allLoaded = append(allLoaded, loaded...)
		result.Samples = samples
		result.UploadBps = calculateSpeedTestRate(b, elapsed)
		result.Bytes = b
		result.BitsPerSecond = result.UploadBps
		result.Outcome = "speed-tool-upload"
		_ = proto
		if b < 1024*1024 {
			return rootTraceResult{}, errors.New("speed upload incomplete")
		}
	} else {
		b, elapsed, samples, loaded, proto := runPhase(false)
		allLoaded = append(allLoaded, loaded...)
		result.Samples = samples
		result.DownloadBps = calculateSpeedTestRate(b, elapsed)
		result.Bytes = b
		result.BitsPerSecond = result.DownloadBps
		_ = proto
		if b < 1024*1024 {
			return rootTraceResult{}, errors.New("speed download incomplete")
		}
		// Upload phase for a full result (download+upload) unless caller
		// asked for a download-only quick pass via Upload=false semantics:
		// here Upload=false means full test, Upload=true means upload-only.
		ub, uElapsed, _, uLoaded, _ := runPhase(true)
		allLoaded = append(allLoaded, uLoaded...)
		if ub >= 1024*1024 {
			result.UploadBps = calculateSpeedTestRate(ub, uElapsed)
			result.Bytes = b + ub
		}
	}
	if med := rootSpeedToolMedianMs(allLoaded); med > 0 {
		result.LoadedLatencyMs = med
		result.Rpm = int(60000 / med)
	}
	result.Protocol = actualProto
	if result.Protocol == "" || result.Protocol == "auto" {
		result.Protocol = "h2"
	}
	return result, nil
}
