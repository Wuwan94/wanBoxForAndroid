// SPDX-License-Identifier: GPL-3.0-or-later
package libcore

import "testing"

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
