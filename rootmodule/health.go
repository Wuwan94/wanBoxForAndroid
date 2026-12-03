// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

// Phase 2 stability: data-plane health checks, network-change validation,
// optional same-group failover and disconnect-reason classification.
//
// Everything here is bounded: fixed probe cadence, capped retries, capped
// rebuild/failover budgets. Nothing restarts forever, nothing switches nodes
// unless the user enabled it in the manager (default is notify-only).

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"os"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

// healthCheckFile is staged via the snapshot Files channel (files/), like
// profile_tags.json, so older modules keep accepting newer snapshots.
const healthCheckFile = "health_check.json"

const (
	HealthModeOff    = "off"
	HealthModeNotify = "notify" // default: only report, never switch
	HealthModeAuto   = "auto"   // opt-in: switch to the fastest node of the same group
)

// HealthCheck is the manager-controlled policy. Missing file = notify-only defaults.
type HealthCheck struct {
	Mode            string `json:"mode"`
	IntervalSeconds int    `json:"intervalSeconds"`
	Threshold       int    `json:"threshold"`
	URL             string `json:"url"`
}

// Consecutive-failure ("连击") thresholds for the failover trigger. The
// monitor counts consecutive data-plane probe failures against the current
// node; only when the streak reaches the threshold does it declare the
// node unhealthy and — in HealthModeAuto only — attempt one failover. A
// single timeout never switches: transient loss must not thrash the
// selector, and one success resets the streak to zero. The manager may
// override the threshold via health_check.json, clamped to
// [failoverThresholdMin, failoverThresholdMax] by normalize.
const (
	failoverThresholdDefault = 3
	failoverThresholdMin     = 2
	failoverThresholdMax     = 10
)

func defaultHealthCheck() HealthCheck {
	return HealthCheck{Mode: HealthModeNotify, IntervalSeconds: 300, Threshold: failoverThresholdDefault, URL: "https://www.gstatic.com/generate_204"}
}

// normalize clamps every field into a safe range; unknown modes fall back to notify.
func (h HealthCheck) normalize() HealthCheck {
	d := defaultHealthCheck()
	switch h.Mode {
	case HealthModeOff, HealthModeNotify, HealthModeAuto:
	default:
		h.Mode = d.Mode
	}
	if h.IntervalSeconds < 60 || h.IntervalSeconds > 3600 {
		h.IntervalSeconds = d.IntervalSeconds
	}
	if h.Threshold < failoverThresholdMin || h.Threshold > failoverThresholdMax {
		h.Threshold = d.Threshold
	}
	if u, e := url.Parse(h.URL); e != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" || len(h.URL) > 512 {
		h.URL = d.URL
	}
	return h
}

func (r *Runtime) loadHealthCheck(rev string) HealthCheck {
	var h HealthCheck
	if readJSON(r.path("generations", rev, "files", healthCheckFile), &h, 16<<10) != nil {
		return defaultHealthCheck()
	}
	return h.normalize()
}

// Disconnect / reconnect reason classes. These are the only codes the manager
// needs to understand to explain "why did it drop".
const (
	ReasonCoreExit      = "disconnect_core_exit"
	ReasonNetworkChange = "disconnect_network_change"
	ReasonNodeFail      = "disconnect_node_fail"
	ReasonTunFail       = "disconnect_tun_fail"
	ReasonUnknown       = "disconnect_unknown"
)

// errNetworkRebuild asks the supervisor loop to rebuild the generation (TUN)
// after a network change failed validation. It never consumes crash budget.
var errNetworkRebuild = errors.New("network_rebuild")

// classifyExit maps a generation exit error to a reason class.
// startup_timeout means the core never reported ready (TUN/inbound setup) within
// the startup window, so it is classified as a TUN failure (best available signal).
func classifyExit(err error) string {
	if err == nil {
		return ""
	}
	switch err.Error() {
	case "core_exited", "core_killed_after_timeout", "plugin_exited", "plugin_start_failed", "plugin_identity_failed":
		return ReasonCoreExit
	case "startup_timeout", "core_start_failed", "core_identity_failed":
		return ReasonTunFail
	case errNetworkRebuild.Error():
		return ReasonNetworkChange
	default:
		return ReasonUnknown
	}
}

// exitCode returns a safe lowercase event suffix for an exit error.
func exitCode(err error) string {
	if err == nil {
		return "none"
	}
	code := err.Error()
	if !eventCode.MatchString(code) || strings.Contains(code, ":") {
		return "unknown"
	}
	return code
}

// maxCoreAttempts / maxRetryBackoff bound the supervisor watchdog.
const maxCoreAttempts = 5
const maxRetryBackoff = 30 * time.Second

// networkFingerprint summarizes the physical uplinks (name + global addresses).
// Tunnels, loopback and down interfaces are ignored, so our own TUN never
// counts as a network change.
func networkFingerprint() string {
	ifaces, e := net.Interfaces()
	if e != nil {
		return ""
	}
	temporary := temporaryUplinkAddresses()
	var addresses []uplinkAddress
	for _, iface := range ifaces {
		if iface.Flags&net.FlagUp == 0 || iface.Flags&net.FlagLoopback != 0 || ignoredInterface(iface.Name) {
			continue
		}
		addrs, e := iface.Addrs()
		if e != nil {
			continue
		}
		for _, a := range addrs {
			ipnet, ok := a.(*net.IPNet)
			if !ok || !ipnet.IP.IsGlobalUnicast() || ipnet.IP.IsLinkLocalUnicast() {
				continue
			}
			ip, ok := netip.AddrFromSlice(ipnet.IP)
			bits, _ := ipnet.Mask.Size()
			if ok {
				addresses = append(addresses, uplinkAddress{name: iface.Name, prefix: netip.PrefixFrom(ip.Unmap(), bits), temporary: temporary[uplinkAddressKey{index: iface.Index, ip: ip}]})
			}
		}
	}
	return uplinkAddressFingerprint(addresses)
}

type uplinkAddressKey struct {
	index int
	ip    netip.Addr
}

type uplinkAddress struct {
	name      string
	prefix    netip.Prefix
	temporary bool
}

func uplinkAddressFingerprint(addresses []uplinkAddress) string {
	keys := make(map[string]struct{}, len(addresses))
	for _, addr := range addresses {
		ip := addr.prefix.Addr()
		if !ip.IsValid() {
			continue
		}
		value := ip.String()
		if ip.Is6() && addr.temporary && addr.prefix.IsValid() {
			value = addr.prefix.Masked().String()
		}
		keys[addr.name+"="+value] = struct{}{}
	}
	parts := make([]string, 0, len(keys))
	for key := range keys {
		parts = append(parts, key)
	}
	if len(parts) == 0 {
		return ""
	}
	sort.Strings(parts)
	sum := sha256.Sum256([]byte(strings.Join(parts, ",")))
	return hex.EncodeToString(sum[:8])
}

func ignoredInterface(name string) bool {
	for _, prefix := range []string{"tun", "wanbox", "dummy", "lo", "ifb", "sit", "ip6tnl", "ip_vti", "p2p"} {
		if strings.HasPrefix(name, prefix) {
			return true
		}
	}
	return false
}

// clashClient talks to the running generation's Clash API on loopback only.
type clashClient struct {
	base   string
	secret string
	client *http.Client
}

func (r *Runtime) clashClientFor(rev string) (*clashClient, error) {
	var cfg struct {
		Experimental struct {
			ClashAPI *struct {
				ExternalController string `json:"external_controller"`
				Secret             string `json:"secret"`
			} `json:"clash_api"`
		} `json:"experimental"`
	}
	if !revisionName.MatchString(rev) {
		return nil, errors.New("module_not_running")
	}
	if e := readJSON(r.path("generations", rev, "run", "config.json"), &cfg, MaxConfigBytes); e != nil {
		return nil, errors.New("clash_api_disabled")
	}
	api := cfg.Experimental.ClashAPI
	if api == nil || api.ExternalController == "" {
		return nil, errors.New("clash_api_disabled")
	}
	_, port, e := net.SplitHostPort(api.ExternalController)
	if e != nil || port == "" {
		return nil, errors.New("clash_api_disabled")
	}
	return &clashClient{
		base:   "http://127.0.0.1:" + port,
		secret: api.Secret,
		client: &http.Client{
			Timeout:   8 * time.Second,
			Transport: &http.Transport{Proxy: nil, MaxIdleConns: 1, IdleConnTimeout: 5 * time.Second, DisableCompression: true},
			CheckRedirect: func(*http.Request, []*http.Request) error {
				return errors.New("redirect_forbidden")
			},
		},
	}, nil
}

func (c *clashClient) call(ctx context.Context, method, path string, body []byte) (int, []byte, error) {
	var reader io.Reader
	if body != nil {
		reader = bytes.NewReader(body)
	}
	req, e := http.NewRequestWithContext(ctx, method, c.base+path, reader)
	if e != nil {
		return 0, nil, e
	}
	if c.secret != "" {
		req.Header.Set("Authorization", "Bearer "+c.secret)
	}
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, e := c.client.Do(req)
	if e != nil {
		return 0, nil, e
	}
	defer resp.Body.Close()
	data, e := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	return resp.StatusCode, data, e
}

// The pinned core's DELETE /connections resets DNS and stateful outbound
// transports after closing stale sessions. The supervisor and TUN stay alive.
func (c *clashClient) resetNetworkPools(ctx context.Context) bool {
	if c == nil || c.secret == "" {
		return false
	}
	reset, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()
	code, _, err := c.call(reset, http.MethodDelete, "/connections", nil)
	return err == nil && code == http.StatusNoContent
}

// delay measures one outbound through the core (Clash API /proxies/<name>/delay).
func (c *clashClient) delay(ctx context.Context, name, testURL string, timeout time.Duration) (int, bool) {
	q := url.Values{}
	q.Set("url", testURL)
	q.Set("timeout", strconv.FormatInt(timeout.Milliseconds(), 10))
	code, data, e := c.call(ctx, http.MethodGet, "/proxies/"+url.PathEscape(name)+"/delay?"+q.Encode(), nil)
	if e != nil || code != http.StatusOK {
		return 0, false
	}
	var out struct {
		Delay int `json:"delay"`
	}
	if json.Unmarshal(data, &out) != nil || out.Delay <= 0 {
		return 0, false
	}
	return out.Delay, true
}

func (c *clashClient) selector(ctx context.Context) (now string, all []string, err error) {
	code, data, e := c.call(ctx, http.MethodGet, "/proxies/"+clashProxySelector, nil)
	if e != nil || code != http.StatusOK {
		return "", nil, errors.New("node_select_failed")
	}
	var sel struct {
		Type string   `json:"type"`
		Now  string   `json:"now"`
		All  []string `json:"all"`
	}
	if json.Unmarshal(data, &sel) != nil || !strings.EqualFold(sel.Type, "selector") {
		return "", nil, errors.New("node_select_unsupported")
	}
	return sel.Now, sel.All, nil
}

// maxFailoverCandidates bounds how many members one failover round probes.
const maxFailoverCandidates = 24

func failoverCandidates(now string, all []string) []string {
	var candidates []string
	for _, tag := range all {
		if tag != now && tag != "" && tag != "direct" && tag != "block" {
			candidates = append(candidates, tag)
		}
		if len(candidates) >= maxFailoverCandidates {
			break
		}
	}
	return candidates
}

func (c *clashClient) bestCandidate(ctx context.Context, now string, all []string, testURL string) (string, bool) {
	return c.fastestHealthy(ctx, failoverCandidates(now, all), testURL)
}

func (c *clashClient) bestWakeCandidate(ctx context.Context, now string, all []string, testURL string) (string, bool) {
	candidates := failoverCandidates(now, all)
	head := min(3, len(candidates))
	if tag, ok := c.fastestHealthy(ctx, candidates[:head], testURL); ok || ctx.Err() != nil {
		return tag, ok
	}
	return c.fastestHealthy(ctx, candidates[head:], testURL)
}

// fastestHealthy probes the supplied batch in parallel and returns the quickest healthy tag.
func (c *clashClient) fastestHealthy(ctx context.Context, candidates []string, testURL string) (string, bool) {
	type result struct {
		tag   string
		delay int
	}
	results := make(chan result, len(candidates))
	sem := make(chan struct{}, 4)
	var wg sync.WaitGroup
	for _, tag := range candidates {
		wg.Add(1)
		go func(tag string) {
			defer wg.Done()
			sem <- struct{}{}
			defer func() { <-sem }()
			if d, ok := c.delay(ctx, tag, testURL, 5*time.Second); ok {
				results <- result{tag, d}
			}
		}(tag)
	}
	wg.Wait()
	close(results)
	best := result{}
	for res := range results {
		if best.tag == "" || res.delay < best.delay {
			best = res
		}
	}
	return best.tag, best.tag != ""
}

// profileForTag maps a selector tag back to the manager profile id.
func (r *Runtime) profileForTag(rev, tag string) (int64, ProfileTag, bool) {
	var tags map[string]ProfileTag
	if readJSON(r.path("generations", rev, "files", profileTagFile), &tags, 1<<20) != nil {
		return 0, ProfileTag{}, false
	}
	for id, pt := range tags {
		if pt.Tag == tag {
			n, e := strconv.ParseInt(id, 10, 64)
			if e == nil && n > 0 {
				return n, pt, true
			}
		}
	}
	return 0, ProfileTag{}, false
}

// Failover performs one manual "switch to the fastest node in this group"
// (the one-tap action offered by notify mode). It reuses SelectNode so the
// switch is confirmed by read-back exactly like a user selection.
func (r *Runtime) Failover(ctx context.Context) error {
	st := r.Status()
	if st.Phase != "connected" || st.RunningRevision == "" {
		return errors.New("module_not_running")
	}
	rev := st.RunningRevision
	c, e := r.clashClientFor(rev)
	if e != nil {
		return e
	}
	hc := r.loadHealthCheck(rev)
	now, all, e := c.selector(ctx)
	if e != nil {
		return e
	}
	tag, ok := c.bestCandidate(ctx, now, all, hc.URL)
	if !ok {
		r.recordEvent("node_failover_no_candidate")
		return errors.New("node_failover_no_candidate")
	}
	id, _, ok := r.profileForTag(rev, tag)
	if !ok {
		return errors.New("node_tag_not_found")
	}
	if e := r.SelectNode(ctx, id); e != nil {
		return e
	}
	r.recordEvent("node_failover_manual")
	return nil
}

// monitor runs alongside a connected generation. It returns errNetworkRebuild
// when a network change could not be validated after bounded retries and the
// rebuild budget allows it; otherwise it runs until ctx is done.
type monitorDeps struct {
	fingerprint  func() networkDecision
	resetNetwork func(context.Context) bool
	probe        func(ctx context.Context) bool
	failover     func(ctx context.Context, wake bool) bool
	record       func(code string)
	setHealth    func(health string)
	now          func() time.Time
	tick         time.Duration
	resumed      func(time.Time) bool
	retryDelays  []time.Duration
}

// rebuildBudget allows at most 2 TUN rebuilds per 10 minutes (shared across generations).
type budget struct {
	mu     sync.Mutex
	window time.Duration
	max    int
	hits   []time.Time
}

func (b *budget) allow(now time.Time) bool {
	b.mu.Lock()
	defer b.mu.Unlock()
	kept := b.hits[:0]
	for _, t := range b.hits {
		if now.Sub(t) < b.window {
			kept = append(kept, t)
		}
	}
	b.hits = kept
	if len(b.hits) >= b.max {
		return false
	}
	b.hits = append(b.hits, now)
	return true
}

var rebuildBudget = &budget{window: 10 * time.Minute, max: 2}
var failoverBudget = &budget{window: time.Hour, max: 3}

func runMonitor(ctx context.Context, hc HealthCheck, d monitorDeps) error {
	last := d.fingerprint()
	uplinkUnavailable := last.Fingerprint == ""
	if last.Suspend {
		return errAutoStop
	}
	interval := time.Duration(hc.IntervalSeconds) * time.Second
	nextHealth := d.now().Add(interval)
	failures := 0
	degraded := false
	t := time.NewTicker(d.tick)
	defer t.Stop()
	wait := func(delay time.Duration) bool {
		select {
		case <-ctx.Done():
			return false
		case <-time.After(delay):
			return true
		}
	}
	for {
		select {
		case <-ctx.Done():
			return nil
		case <-t.C:
		}
		if fp := d.fingerprint(); fp.Suspend {
			return errAutoStop
		} else if fp.Fingerprint == "" {
			// No usable address yet; do not probe a stale route or consume a rebuild.
			uplinkUnavailable = true
			continue
		} else if uplinkUnavailable || fp.Fingerprint != last.Fingerprint {
			uplinkUnavailable = false
			addressChanged := last.Fingerprint != "" && fp.Fingerprint != last.Fingerprint
			last = fp
			d.record("network_changed")
			if addressChanged && d.resetNetwork != nil {
				if d.resetNetwork(ctx) {
					d.record("network_pools_reset")
				} else if ctx.Err() == nil {
					d.record("network_pools_reset_failed")
				}
			}
			validated := false
			for _, delay := range d.retryDelays {
				if !wait(delay) {
					return nil
				}
				if d.probe(ctx) {
					validated = true
					break
				}
			}
			if validated {
				d.record("network_validated")
				if degraded {
					degraded = false
					failures = 0
					d.setHealth("ok")
				}
			} else {
				d.record(ReasonNetworkChange)
				if rebuildBudget.allow(d.now()) {
					d.record("tun_rebuild")
					return errNetworkRebuild
				}
				d.record("tun_rebuild_limited")
				d.setHealth("degraded")
				degraded = true
			}
			nextHealth = d.now().Add(interval)
			continue
		}
		if hc.Mode == HealthModeOff {
			continue
		}
		resume := d.resumed != nil && d.resumed(d.now())
		due := !d.now().Before(nextHealth)
		if !due && !resume {
			continue
		}
		if due {
			nextHealth = d.now().Add(interval)
		}
		healthy := d.probe(ctx)
		if resume && !healthy && ctx.Err() == nil {
			// An early failure may be a transient stall during wake-up.
			healthy = d.probe(ctx)
		}
		if ctx.Err() != nil {
			return nil
		}
		if healthy {
			if degraded {
				d.record("node_recovered")
				d.setHealth("ok")
			}
			failures = 0
			degraded = false
			continue
		}
		if due {
			failures++
		}
		// Wake confirmation is independent of the periodic failure streak.
		if degraded || (!resume && failures < hc.Threshold) {
			continue
		}
		degraded = true
		d.record("node_unhealthy")
		d.record(ReasonNodeFail)
		d.setHealth("degraded")
		// Auto failover contract: the switch is issued only through the
		// loopback Clash API selector (see monitorGeneration's failover:
		// selector read + best same-group candidate + SelectNode with
		// read-back confirmation). It never rebuilds the TUN and never
		// restarts the core — errNetworkRebuild is reserved for network
		// changes that fail validation. A failed or budget-denied attempt
		// latches `degraded`, so the monitor does not keep switching
		// blindly; it retries only after the node recovers and a fresh
		// failure streak builds up (Fail-Closed: stay on the known node
		// rather than thrash the selector).
		if hc.Mode == HealthModeAuto {
			if failoverBudget.allow(d.now()) && d.failover(ctx, resume) {
				d.record("node_failover")
				failures = 0
				degraded = false
				d.setHealth("ok")
			} else {
				d.record("node_failover_skipped")
			}
		}
	}
}

// monitorGeneration wires runMonitor to the live generation and supervisor state.
func (r *Runtime) monitorGeneration(ctx context.Context, rev string, s *State, mu *sync.Mutex, persist func(), suppressed *string) error {
	// B6（N3）：统一按网络规则表；旧 F1 文件不存在新表时回退迁移。
	// 规则文件非法时不能静默变空表（fail-open）：记录限频事件，便于用户与
	// 诊断包发现“规则没有生效”，而不是让按网络规则悄悄失效。
	policy, policyErr := readUnifiedPolicy(r.path("generations", rev, "files"))
	if policyErr != nil {
		policy = NetworkPolicy{}
		r.recordEventLimited("network_policy_invalid", 5*time.Minute)
	}
	hc := r.loadHealthCheck(rev)
	c, e := r.clashClientFor(rev)
	if e != nil {
		// No Clash API: network changes are still logged, data-plane probes are impossible.
		c = nil
	}
	probe := func(ctx context.Context) bool {
		if c == nil {
			return true
		}
		pctx, cancel := context.WithTimeout(ctx, 8*time.Second)
		defer cancel()
		_, ok := c.delay(pctx, clashProxySelector, hc.URL, 5*time.Second)
		return ok
	}
	failover := func(ctx context.Context, wake bool) bool {
		if c == nil {
			return false
		}
		fctx, cancel := context.WithTimeout(ctx, 45*time.Second)
		defer cancel()
		now, all, e := c.selector(fctx)
		if e != nil {
			return false
		}
		pick := c.bestCandidate
		if wake {
			pick = c.bestWakeCandidate
		}
		tag, ok := pick(fctx, now, all, hc.URL)
		if !ok {
			return false
		}
		id, pt, ok := r.profileForTag(rev, tag)
		if !ok || r.SelectNode(fctx, id) != nil {
			return false
		}
		mu.Lock()
		s.ProfileID = id
		if pt.Name != "" {
			s.ProfileName = pt.Name
		}
		persist()
		mu.Unlock()
		return true
	}
	// B6（N3）：direct 动作在 monitor 层应用。裁决每 tick 重新评估，但模式
	// 切换只在动作变化时执行一次；离开 direct 网络时用 AlignClashMode 恢复
	// 默认模式；API 失败走有界退避重试（15s → 1min → 5min 封顶），不再一次
	// 失败就永久锁存——瞬时失败不能让用户在要求直连的网络上一直走代理。
	// 失败事件走 recordEventLimited（5 分钟窗口内只记一次），不退化成刷屏。
	// 指纹未知时保持当前状态，只在转为未知时记录一次；开机首次评估未知时
	// 校准一次默认模式（与上游“开机未知时校准默认模式”一致）。
	lastAction := ""
	var directRetry directModeRetry
	unknownRecorded := false
	calibrated := false
	applyNetworkAction := func(d networkDecision) networkDecision {
		if !d.Known {
			if !unknownRecorded {
				unknownRecorded = true
				r.recordEvent("network_unknown")
			}
			if !calibrated {
				calibrated = true
				mu.Lock()
				core := s.Core
				mu.Unlock()
				if err := r.AlignClashMode(ctx, rev, core); err == nil {
					r.recordEvent("network_calibrate_default")
				}
			}
			return d
		}
		unknownRecorded = false
		if d.Action != "direct" {
			directRetry.reset()
		}
		if d.Action == "direct" && lastAction != "direct" {
			// 同一网络指纹下失败后按有界退避重试：15s → 1min → 5min，之后
			// 保持 5 分钟一次的慢速重试；事件在 5 分钟窗口内只记一次。
			if !directRetry.allow(time.Now()) {
				return d
			}
			mu.Lock()
			core := s.Core
			mu.Unlock()
			if err := r.SetRuntimeMode(ctx, rev, core, "direct"); err != nil {
				directRetry.failed(time.Now())
				r.recordEventLimited("network_direct_failed", 5*time.Minute)
			} else {
				directRetry.reset()
				lastAction = "direct"
				r.recordEvent("network_direct")
			}
		} else if lastAction == "direct" && d.Action != "direct" {
			mu.Lock()
			core := s.Core
			mu.Unlock()
			if err := r.AlignClashMode(ctx, rev, core); err != nil {
				r.recordEvent("network_direct_restore_failed")
			} else {
				lastAction = d.Action
				r.recordEvent("network_direct_restored")
			}
		} else {
			lastAction = d.Action
		}
		return d
	}
	var resume resumeDetector
	_, displayPowerErr := os.Stat("/system/bin/dumpsys")
	displayPowerAvailable := displayPowerErr == nil
	if c != nil && hc.Mode != HealthModeOff {
		resume.pollWake(ctx, time.Now(), displayPowerAvailable)
	}
	var resetNetwork func(context.Context) bool
	if c != nil && c.secret != "" {
		resetNetwork = c.resetNetworkPools
	}
	return runMonitor(ctx, hc, monitorDeps{
		fingerprint: func() networkDecision {
			return applyNetworkAction(r.monitorUnifiedNetworkDecision(policy, suppressed))
		},
		resetNetwork: resetNetwork,
		probe:        probe,
		failover:     failover,
		record:       r.recordEvent,
		setHealth: func(health string) {
			mu.Lock()
			if s.Health != health {
				s.Health = health
				persist()
			}
			mu.Unlock()
		},
		now:         time.Now,
		resumed:     func(now time.Time) bool { return c != nil && resume.pollWake(ctx, now, displayPowerAvailable) },
		tick:        5 * time.Second,
		retryDelays: []time.Duration{3 * time.Second, 5 * time.Second, 10 * time.Second},
	})
}
