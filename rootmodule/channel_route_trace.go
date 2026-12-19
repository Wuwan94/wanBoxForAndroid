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

func isLongRouteTraceMode(mode string) bool {
	return mode == "group-check" || mode == "speed-tool" || strings.HasPrefix(mode, "speed-")
}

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
	// preview.9 P1-2：group-pin 额外携带一个 member（目标成员 tag，空串 = 解除锁定）。
	_, hasMember := query["member"]
	expected := 3
	if _, hasMode := query["mode"]; hasMode {
		expected++
	}
	if hasMember {
		expected++
	}
	if err != nil || len(query) != expected || len(query["mode"]) > 1 || len(query["member"]) > 1 || len(query["target"]) != 1 || len(query["network"]) != 1 || len(query["port"]) != 1 {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	target, network := strings.TrimSpace(query.Get("target")), query.Get("network")
	mode, member := query.Get("mode"), query.Get("member")
	switch mode {
	case "", "trace", "rulesets", "dns-a", "dns-aaaa", "dns-cname", "dns-mx", "dns-ns", "dns-txt", "dns-soa", "speed-direct", "speed-default", "speed-upload-direct", "speed-upload-default", "core-info", "speed-tool", "group-snapshot", "group-check", "group-pin":
	default:
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	if hasMember && (mode != "group-pin" || len(member) > 255) {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	port, err := strconv.ParseUint(query.Get("port"), 10, 16)
	if err != nil || port == 0 || target == "" || len(target) > 255 || (network != "tcp" && network != "udp") {
		w.WriteHeader(http.StatusBadRequest)
		return
	}
	// preview.2 复审 P2-1：group-check 与测速模式使用独立长请求槽，
	// 避免长检测/测速占满 traceSlot 后挡住统计页与关于页短查询。
	slot := cs.traceSlot
	if isLongRouteTraceMode(mode) {
		slot = cs.groupCheckSlot
	}
	select {
	case slot <- struct{}{}:
		defer func() { <-slot }()
	default:
		w.Header().Set("Retry-After", "1")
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
	} else if mode == "group-check" {
		// 与 libcore manualCheckTimeout 的 60 秒上限对齐，再留 2 秒回写余量。
		budget = 62 * time.Second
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
		Member  string `json:"member,omitempty"`
	}{target, network, port, mode, member}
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
