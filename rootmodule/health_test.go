// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"errors"
	"net/netip"
	"os"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func TestClassifyExitReasons(t *testing.T) {
	cases := map[string]string{
		"core_exited":               ReasonCoreExit,
		"core_killed_after_timeout": ReasonCoreExit,
		"plugin_exited":             ReasonCoreExit,
		"startup_timeout":           ReasonTunFail,
		"core_start_failed":         ReasonTunFail,
		"network_rebuild":           ReasonNetworkChange,
		"something_else":            ReasonUnknown,
	}
	for code, want := range cases {
		if got := classifyExit(errors.New(code)); got != want {
			t.Fatalf("%s => %s, want %s", code, got, want)
		}
	}
	if classifyExit(nil) != "" {
		t.Fatal("nil error must not be classified")
	}
	if exitCode(errors.New("password=leak")) != "unknown" || exitCode(errors.New("core_exited")) != "core_exited" {
		t.Fatal("exit code must be a fixed safe code")
	}
}

func TestRetryBackoffIsCappedExponential(t *testing.T) {
	want := []time.Duration{time.Second, 2 * time.Second, 4 * time.Second, 8 * time.Second, 16 * time.Second, 30 * time.Second, 30 * time.Second}
	for i, w := range want {
		if got := retryBackoff(i); got != w {
			t.Fatalf("attempt %d backoff %v want %v", i, got, w)
		}
	}
	if retryBackoff(99) != maxRetryBackoff {
		t.Fatal("backoff not capped")
	}
	if maxCoreAttempts < 2 || maxCoreAttempts > 8 {
		t.Fatal("watchdog attempts must stay bounded")
	}
}

func TestEventCodeAcceptsNumericSuffixOnly(t *testing.T) {
	r, _ := fixture(t)
	if e := r.init(); e != nil {
		t.Fatal(e)
	}
	r.recordEvent("node_hot_switch_ms:420")
	r.recordEvent("node_hot_switch_ms:abc")
	r.recordEvent("password=1:2")
	r.recordEvent("x:1:2")
	events := r.Events()
	if len(events) != 1 || events[0].Code != "node_hot_switch_ms:420" {
		t.Fatal("unexpected events", events)
	}
}

func TestHealthCheckNormalize(t *testing.T) {
	h := HealthCheck{Mode: "rm -rf", IntervalSeconds: 1, Threshold: 99, URL: "file:///etc/passwd"}.normalize()
	d := defaultHealthCheck()
	if h != d {
		t.Fatal("unsafe health config not normalized", h)
	}
	if d.Mode != HealthModeNotify {
		t.Fatal("default must be notify-only")
	}
	ok := HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 120, Threshold: 4, URL: "https://cp.cloudflare.com/"}.normalize()
	if ok.Mode != HealthModeAuto || ok.IntervalSeconds != 120 || ok.Threshold != 4 {
		t.Fatal("valid config altered", ok)
	}
	r, _ := fixture(t)
	if got := r.loadHealthCheck("missing"); got != d {
		t.Fatal("missing file must use defaults")
	}
}

type fakeMonitor struct {
	mu        sync.Mutex
	fp        string
	probeOK   bool
	failoverO bool
	events    []string
	health    string
	failovers int
	clock     time.Time
}

func (f *fakeMonitor) deps() monitorDeps {
	return monitorDeps{
		fingerprint: func() networkDecision { f.mu.Lock(); defer f.mu.Unlock(); return networkDecision{Fingerprint: f.fp} },
		probe:       func(context.Context) bool { f.mu.Lock(); defer f.mu.Unlock(); return f.probeOK },
		failover: func(context.Context, bool) bool {
			f.mu.Lock()
			defer f.mu.Unlock()
			f.failovers++
			return f.failoverO
		},
		record:    func(c string) { f.mu.Lock(); f.events = append(f.events, c); f.mu.Unlock() },
		setHealth: func(h string) { f.mu.Lock(); f.health = h; f.mu.Unlock() },
		now: func() time.Time {
			f.mu.Lock()
			defer f.mu.Unlock()
			f.clock = f.clock.Add(time.Hour) // every check is "due"
			return f.clock
		},
		tick:        time.Millisecond,
		retryDelays: []time.Duration{time.Millisecond, time.Millisecond},
	}
}

func (f *fakeMonitor) has(code string) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	for _, e := range f.events {
		if e == code {
			return true
		}
	}
	return false
}

func waitFor(t *testing.T, cond func() bool) {
	t.Helper()
	deadline := time.Now().Add(2 * time.Second)
	for time.Now().Before(deadline) {
		if cond() {
			return
		}
		time.Sleep(2 * time.Millisecond)
	}
	t.Fatal("condition not reached")
}

// TestRecordEventLimitedDedupesBurst 覆盖非法网络规则事件的限频：同一 code
// 在窗口内只落一条，避免每个 health tick 刷满 events.json。
func TestRecordEventLimitedDedupesBurst(t *testing.T) {
	r, _ := fixture(t)
	if err := os.MkdirAll(r.Root, 0700); err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 5; i++ {
		r.recordEventLimited("network_policy_invalid", time.Hour)
	}
	count := 0
	for _, event := range r.Events() {
		if event.Code == "network_policy_invalid" {
			count++
		}
	}
	if count != 1 {
		t.Fatalf("expected one rate-limited network_policy_invalid event, got %d", count)
	}
}

func TestMonitorNotifyModeNeverSwitches(t *testing.T) {
	f := &fakeMonitor{fp: "a", probeOK: false, clock: time.Unix(0, 0)}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- runMonitor(ctx, HealthCheck{Mode: HealthModeNotify, IntervalSeconds: 60, Threshold: 3}, f.deps())
	}()
	waitFor(t, func() bool { return f.has("node_unhealthy") })
	cancel()
	<-done
	if f.failovers != 0 || f.health != "degraded" || !f.has(ReasonNodeFail) {
		t.Fatal("notify mode must only report", f.events, f.failovers, f.health)
	}
}

func TestMonitorAutoModeFailsOverWithinBudget(t *testing.T) {
	failoverBudget = &budget{window: time.Hour, max: 3}
	f := &fakeMonitor{fp: "a", probeOK: false, failoverO: true, clock: time.Unix(0, 0)}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- runMonitor(ctx, HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 60, Threshold: 2}, f.deps())
	}()
	waitFor(t, func() bool { return f.has("node_failover") })
	cancel()
	<-done
	if f.failovers == 0 {
		t.Fatal("auto mode did not fail over")
	}
}

func TestMonitorOffModeSkipsHealthProbe(t *testing.T) {
	f := &fakeMonitor{fp: "a", probeOK: false, clock: time.Unix(0, 0)}
	ctx, cancel := context.WithTimeout(context.Background(), 50*time.Millisecond)
	defer cancel()
	_ = runMonitor(ctx, HealthCheck{Mode: HealthModeOff, IntervalSeconds: 60, Threshold: 2}, f.deps())
	if f.has("node_unhealthy") {
		t.Fatal("off mode must not judge node health")
	}
}

func TestMonitorNetworkChangeValidatedOrRebuilt(t *testing.T) {
	// Validated: probe OK after the change.
	f := &fakeMonitor{fp: "a", probeOK: true, clock: time.Unix(0, 0)}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- runMonitor(ctx, HealthCheck{Mode: HealthModeOff, IntervalSeconds: 60, Threshold: 3}, f.deps())
	}()
	time.Sleep(5 * time.Millisecond)
	f.mu.Lock()
	f.fp = "b"
	f.mu.Unlock()
	waitFor(t, func() bool { return f.has("network_validated") })
	cancel()
	<-done

	// Not validated: bounded retries, then a rebuild request (budgeted).
	rebuildBudget = &budget{window: 10 * time.Minute, max: 2}
	g := &fakeMonitor{fp: "a", probeOK: false, clock: time.Unix(0, 0)}
	ctx2, cancel2 := context.WithCancel(context.Background())
	defer cancel2()
	done2 := make(chan error, 1)
	go func() {
		done2 <- runMonitor(ctx2, HealthCheck{Mode: HealthModeOff, IntervalSeconds: 60, Threshold: 3}, g.deps())
	}()
	time.Sleep(5 * time.Millisecond)
	g.mu.Lock()
	g.fp = "c"
	g.mu.Unlock()
	select {
	case err := <-done2:
		if !errors.Is(err, errNetworkRebuild) || !g.has(ReasonNetworkChange) || !g.has("tun_rebuild") {
			t.Fatal("expected rebuild request", err, g.events)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("monitor did not request rebuild")
	}
}

func TestFailoverThresholdBounds(t *testing.T) {
	if defaultHealthCheck().Threshold != failoverThresholdDefault {
		t.Fatal("default threshold must come from failoverThresholdDefault")
	}
	for _, tc := range []struct{ in, want int }{
		{0, failoverThresholdDefault},
		{failoverThresholdMin - 1, failoverThresholdDefault},
		{failoverThresholdMin, failoverThresholdMin},
		{failoverThresholdMax, failoverThresholdMax},
		{failoverThresholdMax + 1, failoverThresholdDefault},
	} {
		h := HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 120, Threshold: tc.in, URL: "https://cp.cloudflare.com/"}.normalize()
		if h.Threshold != tc.want {
			t.Fatalf("threshold %d normalized to %d, want %d", tc.in, h.Threshold, tc.want)
		}
	}
}

// The failover trigger counts a consecutive streak: an interleaved
// success resets it, and the switch fires only when the streak reaches
// the threshold (here 3). The 6th probe — the third consecutive failure —
// is held at a gate so the "not yet" state is observed deterministically.
func TestMonitorAutoModeRequiresConsecutiveStreak(t *testing.T) {
	failoverBudget = &budget{window: time.Hour, max: 3}
	script := []bool{false, false, true, false, false, false}
	var probes, failovers int32
	release := make(chan struct{})
	var mu sync.Mutex
	clock := time.Unix(0, 0)
	deps := monitorDeps{
		fingerprint: func() networkDecision { return networkDecision{Fingerprint: "a"} },
		probe: func(context.Context) bool {
			n := int(atomic.AddInt32(&probes, 1))
			if n == 6 {
				<-release
			}
			if n <= len(script) {
				return script[n-1]
			}
			return true
		},
		failover:    func(context.Context, bool) bool { atomic.AddInt32(&failovers, 1); return true },
		record:      func(string) {},
		setHealth:   func(string) {},
		now:         func() time.Time { mu.Lock(); defer mu.Unlock(); clock = clock.Add(time.Hour); return clock },
		tick:        time.Millisecond,
		retryDelays: []time.Duration{time.Millisecond},
	}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- runMonitor(ctx, HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 60, Threshold: 3}, deps)
	}()
	waitFor(t, func() bool { return atomic.LoadInt32(&probes) >= 6 })
	if n := atomic.LoadInt32(&failovers); n != 0 {
		t.Fatal("failover fired before a full consecutive streak, count =", n)
	}
	close(release)
	waitFor(t, func() bool { return atomic.LoadInt32(&failovers) == 1 })
	cancel()
	<-done
}

// A failed failover must latch the degraded state: exactly one switch
// attempt per outage, no blind repeated switching while the node stays
// down (Fail-Closed), until a recovery resets the streak.
func TestMonitorAutoModeFailoverFailureLatchesDegraded(t *testing.T) {
	failoverBudget = &budget{window: time.Hour, max: 3}
	f := &fakeMonitor{fp: "a", probeOK: false, failoverO: false, clock: time.Unix(0, 0)}
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- runMonitor(ctx, HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 60, Threshold: 2}, f.deps())
	}()
	waitFor(t, func() bool { return f.has("node_failover_skipped") })
	// Let many more probe cycles run against the still-dead node.
	time.Sleep(50 * time.Millisecond)
	cancel()
	<-done
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.failovers != 1 {
		t.Fatal("failover attempts =", f.failovers)
	}
	if f.health != "degraded" {
		t.Fatal("health must stay degraded after a failed failover:", f.health)
	}
}

func TestBudgetLimitsRebuilds(t *testing.T) {
	b := &budget{window: 10 * time.Minute, max: 2}
	now := time.Unix(1000, 0)
	if !b.allow(now) || !b.allow(now.Add(time.Minute)) || b.allow(now.Add(2*time.Minute)) {
		t.Fatal("budget exceeded")
	}
	if !b.allow(now.Add(11 * time.Minute)) {
		t.Fatal("budget window does not slide")
	}
}

func TestFailoverRequiresRunningCore(t *testing.T) {
	r, _ := fixture(t)
	if e := r.init(); e != nil {
		t.Fatal(e)
	}
	if err := r.Failover(context.Background()); err == nil || err.Error() != "module_not_running" {
		t.Fatal("failover without a running core", err)
	}
}

func TestIgnoredInterfaces(t *testing.T) {
	for _, name := range []string{"tun0", "wanbox0", "lo", "dummy0"} {
		if !ignoredInterface(name) {
			t.Fatal(name)
		}
	}
	for _, name := range []string{"wlan0", "rmnet_data0", "eth0"} {
		if ignoredInterface(name) {
			t.Fatal(name)
		}
	}
	_ = networkFingerprint()
}

func TestUplinkFingerprintSeparatesRoamingFromIPv6PrivacyRotation(t *testing.T) {
	snapshot := func(v4, stable, temp string, temporary bool) string {
		return uplinkAddressFingerprint([]uplinkAddress{
			{name: "rmnet0", prefix: netip.MustParsePrefix(v4)},
			{name: "rmnet0", prefix: netip.MustParsePrefix(stable)},
			{name: "rmnet0", prefix: netip.MustParsePrefix(temp), temporary: temporary},
			{name: "rmnet0", prefix: netip.MustParsePrefix(temp), temporary: temporary},
		})
	}
	base := snapshot("192.0.2.1/24", "2001:db8:1::1/64", "2001:db8:1::33/64", true)
	for _, tc := range []struct {
		name, v4, stable, temp string
		temporary, same        bool
	}{
		{"temporary rotation", "192.0.2.1/24", "2001:db8:1::1/64", "2001:db8:1::44/64", true, true},
		{"IPv4 change", "192.0.2.2/24", "2001:db8:1::1/64", "2001:db8:1::44/64", true, false},
		{"stable IPv6 change", "192.0.2.1/24", "2001:db8:1::2/64", "2001:db8:1::44/64", true, false},
		{"temporary prefix change", "192.0.2.1/24", "2001:db8:1::1/64", "2001:db8:2::44/64", true, false},
		{"flag unknown", "192.0.2.1/24", "2001:db8:1::1/64", "2001:db8:1::44/64", false, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			if same := snapshot(tc.v4, tc.stable, tc.temp, tc.temporary) == base; same != tc.same {
				t.Fatalf("same fingerprint = %v, want %v", same, tc.same)
			}
		})
	}
}

func TestMonitorValidatesRecoveredUplinkEvenWhenAddressUnchanged(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	var calls int
	var validated bool
	err := runMonitor(ctx, HealthCheck{Mode: HealthModeOff, IntervalSeconds: 60}, monitorDeps{
		fingerprint: func() networkDecision {
			calls++
			switch calls {
			case 2:
				return networkDecision{}
			case 4:
				cancel()
			}
			return networkDecision{Fingerprint: "uplink-a"}
		},
		probe: func(context.Context) bool { return true },
		record: func(event string) {
			if event == "network_validated" {
				validated = true
			}
		},
		setHealth: func(string) {}, now: time.Now, tick: time.Millisecond, retryDelays: []time.Duration{0},
	})
	if err != nil || !validated {
		t.Fatalf("same-address reconnection was not revalidated: %v", err)
	}
}

// A clean resume probe at t=20s must not consume the regular t=60s check.
func TestMonitorResumeProbeKeepsScheduledHealthCheck(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	start := time.Unix(100, 0)
	var elapsed time.Duration
	var probes []time.Duration
	_ = runMonitor(ctx, HealthCheck{Mode: HealthModeNotify, IntervalSeconds: 60, Threshold: 3}, monitorDeps{
		fingerprint: func() networkDecision { return networkDecision{Fingerprint: "same"} },
		probe: func(context.Context) bool {
			probes = append(probes, elapsed)
			if len(probes) == 2 {
				cancel()
			}
			return true
		},
		record: func(string) {}, setHealth: func(string) {},
		now:  func() time.Time { return start.Add(elapsed) },
		tick: time.Millisecond,
		resumed: func(time.Time) bool {
			elapsed += 10 * time.Second
			return elapsed == 20*time.Second
		},
	})
	if len(probes) != 2 || probes[0] != 20*time.Second || probes[1] != time.Minute {
		t.Fatalf("health checks at %v, want [20s 1m]", probes)
	}
}

func TestMonitorConfirmedResumeOutageFailsOverWithoutWaitingForCadence(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 100*time.Millisecond)
	defer cancel()
	previousBudget := failoverBudget
	failoverBudget = &budget{window: time.Hour, max: 3}
	t.Cleanup(func() { failoverBudget = previousBudget })
	start := time.Unix(1000, 0)
	var elapsed time.Duration
	probes, switches := 0, 0
	_ = runMonitor(ctx, HealthCheck{Mode: HealthModeAuto, IntervalSeconds: 60, Threshold: 3}, monitorDeps{
		fingerprint: func() networkDecision { return networkDecision{Fingerprint: "same"} },
		probe:       func(context.Context) bool { probes++; return false },
		failover: func(context.Context, bool) bool {
			switches++
			if elapsed != 10*time.Second {
				t.Errorf("failover at %v, want 10s", elapsed)
			}
			cancel()
			return true
		},
		record: func(string) {}, setHealth: func(string) {},
		now: func() time.Time { return start.Add(elapsed) }, tick: time.Millisecond,
		resumed: func(time.Time) bool { elapsed += 10 * time.Second; return elapsed == 10*time.Second },
	})
	if switches != 1 || probes != 2 {
		t.Fatalf("got %d switches after %d probes, want 1 after 2", switches, probes)
	}
}
