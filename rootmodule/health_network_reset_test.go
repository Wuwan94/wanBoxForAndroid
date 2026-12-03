// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"net/http"
	"net/http/httptest"
	"reflect"
	"testing"
	"time"
)

func TestMonitorResetsNetworkPoolsBeforeProbingChangedUplink(t *testing.T) {
	var calls []string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodDelete || r.URL.Path != "/connections" || r.Header.Get("Authorization") != "Bearer test-secret" {
			t.Errorf("unexpected control request: %s %s", r.Method, r.URL.Path)
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		w.WriteHeader(http.StatusNoContent)
	}))
	defer server.Close()
	client := &clashClient{base: server.URL, secret: "test-secret", client: server.Client()}
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	fingerprints := []string{"wifi-old", "", "wifi-old", "wifi-new"}
	index := 0
	if err := runMonitor(ctx, HealthCheck{Mode: HealthModeNotify, IntervalSeconds: 60}, monitorDeps{
		fingerprint: func() networkDecision {
			if index == len(fingerprints) {
				cancel()
				return networkDecision{Fingerprint: fingerprints[index-1]}
			}
			fp := fingerprints[index]
			index++
			return networkDecision{Fingerprint: fp}
		},
		resetNetwork: func(ctx context.Context) bool {
			calls = append(calls, "reset")
			return client.resetNetworkPools(ctx)
		},
		probe: func(context.Context) bool { calls = append(calls, "probe"); return true },
		record: func(code string) {
			if code == "network_pools_reset_failed" {
				t.Error("expected connection-pool reset success")
			}
		},
		setHealth: func(string) {},
		now:       time.Now, tick: time.Millisecond, retryDelays: []time.Duration{0},
	}); err != nil {
		t.Fatal(err)
	}
	if want := []string{"probe", "reset", "probe"}; !reflect.DeepEqual(calls, want) {
		t.Fatalf("calls: %v, want %v", calls, want)
	}
}
