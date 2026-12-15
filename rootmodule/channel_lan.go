// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"encoding/json"
	"net/http"
	"net/netip"
	"net/url"
	"regexp"
	"strconv"
	"time"
)

// Only the generated mixed inbound's local clients are exposed. Do not relay
// controller responses (process metadata, routing, secrets) or caller paths.
type lanConnection struct {
	ID       string `json:"id"`
	Upload   int64  `json:"upload"`
	Download int64  `json:"download"`
	Metadata struct {
		Type        string          `json:"type"`
		Source      string          `json:"sourceIP"`
		Host        string          `json:"host,omitempty"`
		Destination string          `json:"destinationIP,omitempty"`
		Port        json.RawMessage `json:"destinationPort,omitempty"`
	} `json:"metadata"`
}

var lanConnectionID = regexp.MustCompile(`^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$`)

func lanPeer(raw string) netip.Addr {
	ip, err := netip.ParseAddr(raw)
	if err != nil || ip.Zone() != "" {
		return netip.Addr{}
	}
	ip = ip.Unmap()
	if ip.IsPrivate() || ip.IsLinkLocalUnicast() {
		return ip
	}
	return netip.Addr{}
}

func lanConnections(data []byte) ([]lanConnection, error) {
	var snapshot struct {
		Connections *[]lanConnection `json:"connections"`
	}
	if err := json.Unmarshal(data, &snapshot); err != nil {
		return nil, err
	}
	rows := make([]lanConnection, 0)
	if snapshot.Connections == nil {
		return rows, nil
	}
	for _, row := range *snapshot.Connections {
		ip := lanPeer(row.Metadata.Source)
		if row.Metadata.Type != "mixed/mixed-in" || !ip.IsValid() || !lanConnectionID.MatchString(row.ID) {
			continue
		}
		row.Metadata.Source = ip.String()
		rows = append(rows, row)
	}
	return rows, nil
}

func (cs *channelServer) serveLanConnections(w http.ResponseWriter, req *http.Request) {
	if !cs.authorized(req) {
		w.WriteHeader(http.StatusForbidden)
		return
	}
	var peer netip.Addr
	switch req.Method {
	case http.MethodGet:
		if req.URL.RawQuery != "" {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
	case http.MethodDelete:
		query, parseErr := url.ParseQuery(req.URL.RawQuery)
		if parseErr == nil && len(query) == 1 && len(query["peer"]) == 1 {
			peer = lanPeer(query.Get("peer"))
		}
		if !peer.IsValid() {
			w.WriteHeader(http.StatusBadRequest)
			return
		}
	default:
		w.Header().Set("Allow", "GET, DELETE")
		w.WriteHeader(http.StatusMethodNotAllowed)
		return
	}
	st, err := cs.runtime.ClashEndpoint()
	if err != nil {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	client, err := cs.runtime.clashClientFor(st.RunningRevision)
	if err != nil || client.secret == "" || st.ClashAPI == nil ||
		client.base != "http://127.0.0.1:"+strconv.Itoa(st.ClashAPI.Port) {
		w.WriteHeader(http.StatusServiceUnavailable)
		return
	}
	defer client.client.CloseIdleConnections()
	ctx, cancel := context.WithTimeout(req.Context(), 1500*time.Millisecond)
	defer cancel()
	code, data, err := client.call(ctx, http.MethodGet, "/connections", nil)
	if err != nil || code != http.StatusOK {
		w.WriteHeader(http.StatusBadGateway)
		return
	}
	rows, err := lanConnections(data)
	if err != nil {
		w.WriteHeader(http.StatusBadGateway)
		return
	}
	w.Header().Set("Cache-Control", "no-store")
	w.Header().Set("Content-Type", "application/json")
	if req.Method == http.MethodGet {
		_ = json.NewEncoder(w).Encode(map[string]any{"connections": rows})
		return
	}
	requested, closed := closeLANPeer(rows, peer, func(id string) bool {
		current := cs.runtime.Status()
		if current.Phase != "connected" || current.RunningRevision != st.RunningRevision || current.Core != st.Core || !SameProcess(st.Core) || ctx.Err() != nil {
			return false
		}
		code, _, err := client.call(ctx, http.MethodDelete, "/connections/"+id, nil)
		return err == nil && code == http.StatusNoContent
	})
	_ = json.NewEncoder(w).Encode(map[string]int{"requested": requested, "closed": closed})
}

func closeLANPeer(rows []lanConnection, peer netip.Addr, closeOne func(string) bool) (requested, closed int) {
	if !peer.IsValid() {
		return 0, 0
	}
	for _, row := range rows {
		if row.Metadata.Source != peer.String() {
			continue
		}
		requested++
		if closeOne(row.ID) {
			closed++
		}
	}
	return
}
