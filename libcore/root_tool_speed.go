// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import (
	"bytes"
	"context"
	"crypto/tls"
	"errors"
	"io"
	"net"
	"net/http"
	"sync"
	"time"

	"github.com/sagernet/sing-box/adapter"
	M "github.com/sagernet/sing/common/metadata"
)

// A bounded Cloudflare download on the selected live Root outbound. No
// arbitrary URLs, redirects, retries, background tests or direct fallback.
func rootToolSpeed(ctx context.Context, outbound adapter.Outbound, threads int, http1, upload bool) (rootTraceResult, error) {
	if outbound == nil || (threads != 1 && threads != 4) {
		return rootTraceResult{}, errors.New("speed outbound unavailable")
	}
	ctx, cancel := context.WithTimeout(ctx, 7*time.Second)
	defer cancel()
	tr := &http.Transport{
		ForceAttemptHTTP2: !http1, DisableCompression: true, MaxConnsPerHost: threads + 1,
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			return outbound.DialContext(ctx, network, M.ParseSocksaddr(address))
		},
	}
	if http1 {
		tr.TLSNextProto = map[string]func(string, *tls.Conn) http.RoundTripper{}
	}
	defer tr.CloseIdleConnections()
	client := &http.Client{Transport: tr, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	const host = "https://speed.cloudflare.com"
	probe := func(ctx context.Context) int64 {
		q, err := http.NewRequestWithContext(ctx, http.MethodGet, host+"/__down?bytes=0", nil)
		if err != nil {
			return 0
		}
		q.Header.Set("Cache-Control", "no-store")
		t := time.Now()
		r, err := client.Do(q)
		if err != nil {
			return 0
		}
		defer r.Body.Close()
		if r.StatusCode != http.StatusOK {
			return 0
		}
		return max(1, time.Since(t).Milliseconds())
	}
	idleCtx, idleCancel := context.WithTimeout(ctx, 900*time.Millisecond)
	latency := probe(idleCtx)
	idleCancel()
	const bytesPerWorker = 2 * 1024 * 1024
	const uploadBytesPerWorker = 512 * 1024
	var uploadBody []byte
	if upload {
		uploadBody = make([]byte, uploadBytesPerWorker)
	}
	type transfer struct {
		count int64
		proto string
	}
	parts := make(chan transfer, threads)
	var wg sync.WaitGroup
	loadCtx, loadCancel := context.WithCancel(ctx)
	loaded := make(chan int64, 1)
	go func() {
		timer := time.NewTimer(200 * time.Millisecond)
		defer timer.Stop()
		select {
		case <-loadCtx.Done():
			loaded <- 0
		case <-timer.C:
			loaded <- probe(loadCtx)
		}
	}()
	start := time.Now()
	for range threads {
		wg.Go(func() {
			var body io.Reader
			method, endpoint := http.MethodGet, host+"/__down?bytes=2097152"
			if upload {
				method, endpoint, body = http.MethodPost, host+"/__up", bytes.NewReader(uploadBody)
			}
			q, err := http.NewRequestWithContext(ctx, method, endpoint, body)
			if err != nil {
				return
			}
			q.Header.Set("Cache-Control", "no-store")
			r, err := client.Do(q)
			if err != nil {
				return
			}
			defer r.Body.Close()
			if r.StatusCode < 200 || r.StatusCode >= 300 {
				return
			}
			if upload {
				parts <- transfer{uploadBytesPerWorker, r.Proto}
				return
			}
			if r.StatusCode != http.StatusOK {
				return
			}
			n, err := io.Copy(io.Discard, io.LimitReader(r.Body, bytesPerWorker))
			if err != nil || n != bytesPerWorker {
				return
			}
			parts <- transfer{n, r.Proto}
		})
	}
	wg.Wait()
	elapsed := time.Since(start)
	loadCancel()
	loadedLatency := <-loaded
	close(parts)
	result := rootTraceResult{Target: "Cloudflare", Outcome: "speed", Steps: []rootTraceStep{}, Outbound: boundedDiagnosticText(outbound.Tag(), 96), LatencyMs: latency, LoadedLatencyMs: loadedLatency}
	for p := range parts {
		result.Bytes += p.count
		if result.Protocol == "" {
			result.Protocol = p.proto
		} else if result.Protocol != p.proto {
			result.Protocol = "mixed"
		}
	}
	expected := int64(threads) * bytesPerWorker
	if upload {
		expected = int64(threads) * uploadBytesPerWorker
		result.Outcome = "speed-upload"
	}
	if result.Bytes != expected {
		return rootTraceResult{}, errors.New("speed transfer incomplete")
	}
	result.BitsPerSecond = calculateSpeedTestRate(result.Bytes, elapsed)
	return result, nil
}
