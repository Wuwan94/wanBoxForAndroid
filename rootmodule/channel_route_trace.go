// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"encoding/json"
	"io"
	"net"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

func (cs *channelServer) serveRouteTrace(w http.ResponseWriter, req *http.Request) {
	if !cs.authorized(req) {
		w.WriteHeader(http.StatusForbidden)
		return
	}
	if req.Method != http.MethodGet {
		w.Header().Set("Allow", http.MethodGet)
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	if len(req.URL.RawQuery) > 1200 {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	query, err := url.ParseQuery(req.URL.RawQuery)
	if err != nil || (len(query) != 3 && (len(query) != 4 || len(query["mode"]) != 1)) || len(query["target"]) != 1 || len(query["network"]) != 1 || len(query["port"]) != 1 {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	target, network := strings.TrimSpace(query.Get("target")), query.Get("network")
	mode := query.Get("mode")
	switch mode {
	case "", "trace", "rulesets", "dns-a", "dns-aaaa", "dns-cname", "dns-mx", "dns-ns", "dns-txt", "dns-soa", "speed-direct", "speed-default", "speed-upload-direct", "speed-upload-default", "core-info", "speed-tool":
	default:
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	port, err := strconv.ParseUint(query.Get("port"), 10, 16)
	if err != nil || port == 0 || target == "" || len(target) > 255 || (network != "tcp" && network != "udp") {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	select {
	case cs.traceSlot <- struct{}{}:
		defer func() { <-cs.traceSlot }()
	default:
		w.WriteHeader(http.StatusTooManyRequests)
		return
	}
	st := cs.runtime.Status()
	if !cs.runtime.exitStillCurrent(st) {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	budget := 2 * time.Second
	if mode == "speed-tool" {
		budget = 25 * time.Second
	} else if strings.HasPrefix(mode, "speed-") {
		budget = 8 * time.Second
	}
	ctx, cancel := context.WithTimeout(req.Context(), budget)
	defer cancel()
	c, err := (&net.Dialer{}).DialContext(ctx, "unix", cs.runtime.path("runtime", "route-trace.sock"))
	if err != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	defer c.Close()
	deadline, _ := ctx.Deadline()
	_ = c.SetDeadline(deadline)
	stop := context.AfterFunc(ctx, func() { _ = c.Close() })
	defer stop()
	payload := struct {
		Target  string `json:"target"`
		Network string `json:"network"`
		Port    uint64 `json:"port"`
		Mode    string `json:"mode"`
	}{target, network, port, mode}
	if json.NewEncoder(c).Encode(payload) != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	const limit = 256 << 10
	result, err := io.ReadAll(io.LimitReader(c, limit+1))
	if err != nil || len(result) > limit || !json.Valid(result) || !cs.runtime.exitStillCurrent(st) {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	_, _ = w.Write(result)
}
