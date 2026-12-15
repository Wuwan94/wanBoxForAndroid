package module

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestLANChannelRestrictedRequests(t *testing.T) {
	cs := &channelServer{token: "test-token"} // rejected requests must not touch runtime
	for _, tt := range []struct {
		method, query, token string
		want                 int
	}{
		{http.MethodGet, "", "", 403},
		{http.MethodDelete, "?peer=192.168.1.7", "wrong", 403},
		{http.MethodPost, "", "test-token", 405},
		{http.MethodGet, "?path=/connections", "test-token", 400},
		{http.MethodDelete, "", "test-token", 400},
		{http.MethodDelete, "?peer=127.0.0.1", "test-token", 400},
		{http.MethodDelete, "?peer=8.8.8.8", "test-token", 400},
		{http.MethodDelete, "?peer=192.168.1.7&peer=192.168.1.8", "test-token", 400},
		{http.MethodDelete, "?peer=192.168.1.7&path=/connections", "test-token", 400},
		{http.MethodDelete, "?peer=192.168.1.7&x=%XX", "test-token", 400},
	} {
		req := httptest.NewRequest(tt.method, "/v1/lan-connections"+tt.query, nil)
		req.Header.Set("X-Wanbox-Token", tt.token)
		w := httptest.NewRecorder()
		cs.serveLanConnections(w, req)
		if w.Code != tt.want || w.Body.Len() != 0 {
			t.Errorf("%s %s: got %d, want %d", tt.method, tt.query, w.Code, tt.want)
		}
	}
}

func TestLANConnectionsExposeOnlySharedPeers(t *testing.T) {
	const id = "451a6d2c-765e-4c53-807f-f6b1591f3942"
	data := `{"connections":[
 {"id":"` + id + `","metadata":{"type":"mixed/mixed-in","sourceIP":"::ffff:192.168.1.7","processPath":"test-private","destinationPort":"443"}},
 {"id":"` + id + `","metadata":{"type":"tun/tun-in","sourceIP":"192.168.1.8"}},
 {"id":"` + id + `","metadata":{"type":"mixed/mixed-in","sourceIP":"127.0.0.1"}},
 {"id":"../connections","metadata":{"type":"mixed/mixed-in","sourceIP":"192.168.1.9"}}
 ]}`
	rows, err := lanConnections([]byte(data))
	if err != nil || len(rows) != 1 || rows[0].Metadata.Source != "192.168.1.7" {
		t.Fatalf("bad rows: %v %v", rows, err)
	}
	out, err := json.Marshal(rows)
	if err != nil || strings.Contains(string(out), "test-private") {
		t.Fatal("controller-only metadata escaped")
	}
}

func TestCloseLANPeerDoesNotTouchOtherClients(t *testing.T) {
	var rows [3]lanConnection
	rows[0].ID, rows[0].Metadata.Source = "one", "192.168.1.7"
	rows[1].ID, rows[1].Metadata.Source = "two", "192.168.1.8"
	rows[2].ID, rows[2].Metadata.Source = "three", "192.168.1.7"
	var touched []string
	requested, closed := closeLANPeer(rows[:], lanPeer("192.168.1.7"), func(id string) bool {
		touched = append(touched, id)
		return id == "one"
	})
	if requested != 2 || closed != 1 || strings.Join(touched, ",") != "one,three" {
		t.Fatalf("wrong scope or partial result: %v, %d/%d", touched, closed, requested)
	}
}
