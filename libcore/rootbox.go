// @author 雾晚
package libcore

import (
	"context"
	"encoding/json"
	"fmt"
	"libcore/protocol/urltest"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"sync/atomic"
	"syscall"
	"time"

	box "github.com/sagernet/sing-box"
	"github.com/sagernet/sing-box/adapter"
	"github.com/sagernet/sing-box/option"
	"github.com/sagernet/sing/service"
)

// rootSingleCarrier unwraps only singleton selectors; non-singleton policy groups keep their own health watchdogs.
//
// Deprecated（B2）：生产已改用 urltest.ChainTracker 按 metadata.OutboundChain
// 的实际叶子归属，本函数不再被 RunRootBox 调用。保留仅为兼容既有测试与
// 排查对照；它无法覆盖「手选多成员 selector」与「单成员组路由目标是 proxy」
// 两种真实模块配置形态，这正是 B2 的根因。
func rootSingleCarrier(outbound adapter.Outbound, lookup func(string) (adapter.Outbound, bool)) adapter.Outbound {
	if group, ok := outbound.(adapter.OutboundGroup); ok {
		members := group.All()
		if len(members) != 1 {
			return nil
		}
		var found bool
		outbound, found = lookup(members[0])
		if !found {
			return nil
		}
		if _, nested := outbound.(adapter.OutboundGroup); nested {
			return nil
		}
	}
	if outbound == nil {
		return nil
	}
	switch outbound.Type() {
	case "direct", "block", "dns", "selector", "urltest", "loadbalance":
		return nil
	}
	return outbound
}

// RunRootBox is owned by the module supervisor, never by an Android App PID.
// @author 雾晚
func RunRootBox(configPath, assetsPath, pidPath, readyPath, stopPath string, supervisorPID int) (result error) {
	if os.Geteuid() != 0 {
		return fmt.Errorf("Root TUN requires UID 0")
	}
	if err := os.Chdir(filepath.Dir(configPath)); err != nil {
		return err
	}
	SetMemoryProfile(os.Getenv("WANBOX_PERFORMANCE") == "true")
	if supervisorPID <= 1 {
		return fmt.Errorf("invalid supervisor PID")
	}
	if err := os.WriteFile(pidPath, []byte(fmt.Sprint(os.Getpid())), 0600); err != nil {
		return err
	}
	defer os.Remove(pidPath)
	externalAssetsPath = filepath.Clean(assetsPath) + string(os.PathSeparator)
	resourcePaths = append(resourcePaths, externalAssetsPath)
	if pem, err := os.ReadFile(filepath.Join(assetsPath, "ca.pem")); err == nil {
		updateRootCACerts(pem)
	}

	ctx, cancel := signal.NotifyContext(context.Background(), syscall.SIGTERM, syscall.SIGINT)
	defer cancel()
	// @author 雾晚: reuse the existing watchdog; no new polling thread or API port.
	type rootSampleSource struct {
		box           *BoxInstance
		proxy, direct []string
	}
	var telemetry atomic.Pointer[rootSampleSource]
	watchdogDone := make(chan struct{})
	defer func() { cancel(); <-watchdogDone }()
	go func() {
		defer close(watchdogDone)
		var totals rootTrafficTotals
		var cpu rootCPUSampler
		lastSample := time.Now()
		ticker := time.NewTicker(time.Second)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				if _, err := os.Stat(stopPath); err == nil {
					cancel()
					return
				}
				if core := telemetry.Load(); core != nil {
					elapsed := time.Since(lastSample).Seconds()
					lastSample = time.Now()
					if elapsed > 0 {
						sample := totals.sample(core.box.CurrentOutboundTag(), core.proxy, core.direct, elapsed, core.box.QueryStats)
						var usage syscall.Rusage
						if syscall.Getrusage(syscall.RUSAGE_SELF, &usage) == nil {
							used := time.Duration(usage.Utime.Nano()) + time.Duration(usage.Stime.Nano())
							sample.ProcessCPUPercent = cpu.sample(time.Now(), used)
						}
						payload, _ := json.Marshal(sample)
						fmt.Println("WANBOX_STATS:" + string(payload))
					}
				}
				if telemetry.Load() == nil {
					lastSample = time.Now()
				}
				if syscall.Kill(supervisorPID, 0) == syscall.ESRCH {
					cancel()
					return
				}
			}
		}
	}()
	ipv6Policy := newRootDirectIPv6Policy()
	outboundRegistry := &sniffOverrideOutboundRegistry{Registry: rootOutboundRegistry(ipv6Policy)}
	ctx = box.Context(ctx,
		nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(), outboundRegistry, nekoboxAndroidEndpointRegistry(),
		&rootDirectDNSRegistry{DNSTransportRegistry: nekoboxAndroidDNSTransportRegistry(nil), policy: ipv6Policy}, nekoboxAndroidServiceRegistry(),
		nekoboxAndroidCertificateProviderRegistry(),
	)
	ctx = service.ContextWithDefaultRegistry(ctx)
	config, err := os.ReadFile(configPath)
	if err != nil {
		return err
	}
	var options option.Options
	if err = options.UnmarshalJSONContext(ctx, config); err != nil {
		return fmt.Errorf("decode root configuration: %w", err)
	}
	if options.Route != nil {
		if err = validateRootGeoResources(options.Route.RuleSet, assetsPath); err != nil {
			return err
		}
		if err = prepareLocalGeoRuleSets(options.Route.RuleSet); err != nil {
			return err
		}
		if err = prepareRemoteRuleSets(options.Route.RuleSet); err != nil {
			return err
		}
	}
	ipv6Policy.loadOptions(&options)
	outboundRegistry.enabled = configHasSniffRule(&options)
	instance, err := box.New(box.Options{Options: options, Context: ctx})
	if err != nil {
		return err
	}
	// @author 雾晚: join the reader before closing stats/router resources.
	defer func() { cancel(); <-watchdogDone; result = rootCloseResult(result, instance.Close) }()
	stats := &BoxInstance{Box: instance}
	proxyTags, directTags := rootTrafficTags(options.Outbounds, options.Endpoints)
	stats.SetV2rayStats(strings.Join(append(append([]string{}, proxyTags...), directTags...), "\n"))
	// B1/B2：按 metadata.OutboundChain 归属挂首包看门狗。alpha.16 的 Router
	// 把组解析到叶子成员后直接拨号，不经过组的 DialContext，因此必须在这里
	// 接管真实路由流量；单节点场景也按链上的实际叶子判定，不再依赖
	// 「selector 单成员解包 + tag 相等」。
	var probe struct {
		URL string `json:"url"`
	}
	if data, err := os.ReadFile(filepath.Join(filepath.Dir(configPath), "files", "health_check.json")); err == nil {
		_ = json.Unmarshal(data, &probe)
	}
	instance.Router().AppendTracker(urltest.NewChainTracker(ctx,
		urltest.NewSingleCarrierTracker(ctx, nil, probe.URL, func() {
			if dns := service.FromContext[adapter.DNSRouter](ctx); dns != nil {
				dns.ResetNetwork()
			}
		}),
	))

	defer ipv6Policy.monitor(instance.Network(), service.FromContext[adapter.DNSRouter](ctx))()
	if err = instance.Start(); err != nil {
		return err
	}
	// AWG 桥由 rootbox 进程托管：映射入站监听之后再启动本地转发，
	// prepare 桥同步等握手（主连接 12 秒），与上游「先起映射再起桥」顺序一致。
	amneziaWG, err := startRootAmneziaWGFromConfig(configPath, nil)
	if err != nil {
		return err
	}
	defer amneziaWG.Close()
	traceInbound := "tun"
	for _, inbound := range options.Inbounds {
		if inbound.Tag == "tun-in" {
			traceInbound = inbound.Type
			break
		}
	}
	var traceTags []string
	if options.Route != nil {
		for _, item := range options.Route.RuleSet {
			traceTags = append(traceTags, item.Tag...)
		}
	}
	stopTrace, traceErr := startRootTraceSocket(ctx, filepath.Join(filepath.Dir(readyPath), "route-trace.sock"), func(requestCtx context.Context, input rootTraceInput) (rootTraceResult, error) {
		switch input.Mode {
		case "rulesets":
			return rootRulesetLookup(input, "tun-in", traceInbound, traceTags, instance.Router())
		case "dns-a", "dns-aaaa", "dns-cname", "dns-mx", "dns-ns", "dns-txt", "dns-soa":
			return rootToolDNS(requestCtx, input, "tun-in", traceInbound, service.FromContext[adapter.DNSRouter](ctx))
		case "group-snapshot", "group-check", "group-pin":
			return rootStrategyGroup(requestCtx, input, stats)
		case "core-info":
			return rootTraceResult{Outcome: "core-info", Records: strings.Split(VersionBox(), "\n")}, nil
		case "speed-direct", "speed-default", "speed-upload-direct", "speed-upload-default":
			outbound := instance.Outbound().Default()
			if strings.HasSuffix(input.Mode, "-direct") {
				var exists bool
				outbound, exists = instance.Outbound().Outbound("direct")
				if !exists || outbound.Type() != "direct" {
					return rootTraceResult{}, fmt.Errorf("direct outbound unavailable")
				}
			}
			if input.Network != "tcp" || (input.Target != "h1" && input.Target != "auto") {
				return rootTraceResult{}, fmt.Errorf("invalid speed parameters")
			}
			return rootToolSpeed(requestCtx, outbound, int(input.Port), input.Target == "h1", strings.HasPrefix(input.Mode, "speed-upload-"))
		case "speed-tool":
			params, err := parseRootSpeedToolParams(input.Target)
			if err != nil || input.Network != "tcp" {
				return rootTraceResult{}, fmt.Errorf("invalid speed-tool parameters")
			}
			outbound := instance.Outbound().Default()
			if params.Direct {
				var exists bool
				outbound, exists = instance.Outbound().Outbound("direct")
				if !exists || outbound.Type() != "direct" {
					return rootTraceResult{}, fmt.Errorf("direct outbound unavailable")
				}
			}
			return rootToolSpeedExtended(requestCtx, outbound, int(input.Port), params, service.FromContext[adapter.DNSRouter](ctx))
		case "trace", "":
			var tag string
			if outbound := instance.Outbound().Default(); outbound != nil {
				tag = outbound.Tag()
			}
			return traceRootRules(input, "tun-in", traceInbound, instance.Router().Rules(), tag)
		default:
			return rootTraceResult{}, fmt.Errorf("unsupported diagnostic")
		}
	})
	if traceErr == nil {
		defer stopTrace()
	}
	if err = amneziaWG.awaitPrepare(ctx, 12*time.Second); err != nil {
		return err
	}
	if err = os.WriteFile(readyPath, []byte("ready"), 0600); err != nil {
		return err
	}
	defer os.Remove(readyPath)
	telemetry.Store(&rootSampleSource{stats, proxyTags, directTags})
	<-ctx.Done()
	return nil
}

// CheckRootConfig constructs and closes the real pinned core without Start:
// validate schema, outbounds, rules and resources without establishing TUN.
// @author 雾晚
func CheckRootConfig(configPath, assetsPath string) error {
	if os.Geteuid() != 0 {
		return fmt.Errorf("root required")
	}
	if err := os.Chdir(filepath.Dir(configPath)); err != nil {
		return err
	}
	externalAssetsPath = filepath.Clean(assetsPath) + string(os.PathSeparator)
	resourcePaths = append(resourcePaths, externalAssetsPath)
	ipv6Policy := newRootDirectIPv6Policy()
	outboundRegistry := &sniffOverrideOutboundRegistry{Registry: rootOutboundRegistry(ipv6Policy)}
	dnsRegistry := &rootDirectDNSRegistry{DNSTransportRegistry: nekoboxAndroidDNSTransportRegistry(nil), policy: ipv6Policy}
	ctx := box.Context(context.Background(), nekoboxAndroidInboundRegistry(), nekoboxAndroidProviderRegistry(), outboundRegistry, nekoboxAndroidEndpointRegistry(), dnsRegistry, nekoboxAndroidServiceRegistry(), nekoboxAndroidCertificateProviderRegistry())
	ctx = service.ContextWithDefaultRegistry(ctx)
	raw, err := os.ReadFile(configPath)
	if err != nil {
		return err
	}
	var options option.Options
	if err = options.UnmarshalJSONContext(ctx, raw); err != nil {
		return err
	}
	if options.Route != nil {
		if err = validateRootGeoResources(options.Route.RuleSet, assetsPath); err != nil {
			return err
		}
		if err = prepareLocalGeoRuleSets(options.Route.RuleSet); err != nil {
			return err
		}
		if err = prepareRemoteRuleSets(options.Route.RuleSet); err != nil {
			return err
		}
	}
	ipv6Policy.loadOptions(&options)
	outboundRegistry.enabled = configHasSniffRule(&options)
	// --check 只构造不启动：边车存在时校验结构（端口/口令/桥配置 JSON），
	// 不真正建隧道；桥配置语义错误在正式启动时由桥 Start 报错。
	if _, verr := loadRootAmneziaWGAdapters(configPath); verr != nil {
		return verr
	}
	instance, err := box.New(box.Options{Options: options, Context: ctx})
	if err != nil {
		return err
	}
	return instance.Close()
}

// @author 雾晚: strict resource checks only for standalone module snapshots.
func validateRootGeoResources(rules []option.RuleSet, assetsPath string) error {
	// Module snapshots must not silently turn missing/corrupt geo assets
	// into empty rules. Keep the legacy converter for other App cores.
	for _, rule := range rules {
		if rule.Type != "local" {
			continue
		}
		code, isIP, legacy, ok := parseGeoRuleSetPath(rule.LocalOptions.Path)
		if !ok {
			continue
		}
		name := geositeDat
		if isIP {
			name = geoipDat
		}
		if !legacy {
			// B3/O6：官方 .srs 只有真实填充过才算有效；0 规则占位落到下面的 db 加载校验，
			// 不得只凭文件存在就放行。
			if isPopulatedSRSFile(filepath.Join(assetsPath, name[:len(name)-3]+"-"+code+".srs")) {
				continue
			}
		}
		var assetErr error
		if isIP {
			_, assetErr = loadGeoIPRules(filepath.Join(assetsPath, name), code)
		} else {
			_, assetErr = loadGeoSiteRules(filepath.Join(assetsPath, name), code)
		}
		if assetErr != nil {
			return fmt.Errorf("invalid module geo resource")
		}
	}

	return nil
}

// SpeedTestParams 是 rootbox --speed-test 的参数（JSON 文件传入）。
type SpeedTestParams struct {
	ProfileKey            string `json:"profileKey"`
	Mode                  string `json:"mode"`
	TimeoutMs             int32  `json:"timeoutMs"`
	ServerListURL         string `json:"serverListURL"`
	FallbackServerListURL string `json:"fallbackServerListURL"`
	SimpleDownloadURL     string `json:"simpleDownloadURL"`
}

// rootNodeTestPaths keeps the private file layout separate from the historical
// base for relative outbound resources. Only the URL/speed test entrypoints
// recognize the layout created by rootmodule.newNodeTestSession.
func rootNodeTestPaths(configPath string) (workDir, privateSidecar string) {
	dir := filepath.Dir(configPath)
	if filepath.Base(configPath) == "config.json" && strings.HasPrefix(filepath.Base(dir), ".node-test-") {
		return filepath.Dir(dir), filepath.Join(dir, "files", "amneziawg.json")
	}
	return dir, ""
}

func startRootNodeTestAmneziaWG(configPath, privateSidecar string, prepareOverride *bool) (*rootAmneziaWGSession, error) {
	if privateSidecar == "" {
		return startRootAmneziaWGFromConfig(configPath, prepareOverride)
	}
	// A missing or invalid session sidecar must never fall back to the module's
	// live sidecar. Ordinary sessions explicitly carry an empty JSON array.
	adapters, err := readRootAmneziaWGSidecar(privateSidecar)
	if err != nil {
		return nil, fmt.Errorf("amneziawg test sidecar: %w", err)
	}
	if len(adapters) == 0 {
		return nil, nil
	}
	return startRootAmneziaWGSession(adapters, prepareOverride)
}

// RunRootURLTest 只起一个短生命周期测试 box（不注册 PlatformLogWriter，
// 不建 cache.db 与 Clash API，不经过受管入站），用配置的默认出站做一次
// URL 探测。测试会话不修改正式服务状态、当前选择或 Worker。
// @author 雾晚
func RunRootURLTest(configPath, assetsPath, link string, timeoutMs int) (int32, error) {
	if os.Geteuid() != 0 {
		return 0, fmt.Errorf("root required")
	}
	return runRootURLTest(configPath, assetsPath, link, timeoutMs)
}

func runRootURLTest(configPath, assetsPath, link string, timeoutMs int) (int32, error) {
	if timeoutMs < 1000 || timeoutMs > 60000 {
		return 0, fmt.Errorf("invalid url-test timeout")
	}
	if link == "" {
		return 0, fmt.Errorf("empty url-test link")
	}
	if parsed, err := url.Parse(link); err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		return 0, fmt.Errorf("invalid url-test link")
	}
	// 恢复调用方的工作目录；私有会话仍以模块根目录解析相对资源。
	if wd, err := os.Getwd(); err == nil {
		defer os.Chdir(wd)
	}
	configPath, err := filepath.Abs(configPath)
	if err != nil {
		return 0, err
	}
	workDir, privateSidecar := rootNodeTestPaths(configPath)
	if err := os.Chdir(workDir); err != nil {
		return 0, err
	}
	externalAssetsPath = filepath.Clean(assetsPath) + string(os.PathSeparator)
	resourcePaths = append(resourcePaths, externalAssetsPath)
	config, err := os.ReadFile(configPath)
	if err != nil {
		return 0, err
	}
	instance, err := NewTestSingBoxInstance(string(config), nil)
	if err != nil {
		return 0, err
	}
	defer instance.Close()
	if err := instance.Start(); err != nil {
		return 0, err
	}
	amneziaWG, err := startRootNodeTestAmneziaWG(configPath, privateSidecar, nil)
	if err != nil {
		return 0, err
	}
	defer amneziaWG.Close()
	awaitTimeout := time.Duration(timeoutMs) * time.Millisecond
	if awaitTimeout < 8*time.Second {
		awaitTimeout = 8 * time.Second
	}
	if awaitTimeout > 10*time.Second {
		awaitTimeout = 10 * time.Second
	}
	if err := amneziaWG.awaitPrepare(context.Background(), awaitTimeout); err != nil {
		return 0, err
	}
	session := NewURLTestSession()
	defer session.Cancel()
	return session.Test(instance, link, int32(timeoutMs))
}

// RunRootSpeedTest 与 RunRootURLTest 同为短生命周期测试会话，
// 区别是跑一次完整速度测试并返回最终结果（不流式输出进度）。
// @author 雾晚
func RunRootSpeedTest(configPath, assetsPath string, params SpeedTestParams) (*SpeedTestResult, error) {
	if os.Geteuid() != 0 {
		return nil, fmt.Errorf("root required")
	}
	return runRootSpeedTest(configPath, assetsPath, params)
}

func runRootSpeedTest(configPath, assetsPath string, params SpeedTestParams) (*SpeedTestResult, error) {
	// 同 runRootURLTest：保留旧的相对资源基准，退出时恢复。
	if wd, err := os.Getwd(); err == nil {
		defer os.Chdir(wd)
	}
	configPath, err := filepath.Abs(configPath)
	if err != nil {
		return nil, err
	}
	workDir, privateSidecar := rootNodeTestPaths(configPath)
	if err := os.Chdir(workDir); err != nil {
		return nil, err
	}
	externalAssetsPath = filepath.Clean(assetsPath) + string(os.PathSeparator)
	resourcePaths = append(resourcePaths, externalAssetsPath)
	config, err := os.ReadFile(configPath)
	if err != nil {
		return nil, err
	}
	session, err := NewSpeedTestSession(params.ProfileKey, string(config), nil,
		params.Mode, params.TimeoutMs, params.ServerListURL, params.FallbackServerListURL, params.SimpleDownloadURL)
	if err != nil {
		return nil, err
	}
	// AWG 桥必须在测速 box 拨号前监听；prepare=false 惰性建隧道，
	// 首个 SOCKS 连接触发握手（测速会话自带 box 起停，外部无法轮询握手）。
	lazyPrepare := false
	amneziaWG, err := startRootNodeTestAmneziaWG(configPath, privateSidecar, &lazyPrepare)
	if err != nil {
		session.Close()
		return nil, err
	}
	defer amneziaWG.Close()
	defer session.Close()
	if err := session.Start(); err != nil {
		return nil, err
	}
	// 会话自身超时界定测试时长；这里只加 120 秒收尾余量，避免无限等待。
	timeout := time.Duration(params.TimeoutMs) * time.Millisecond
	if timeout <= 0 {
		timeout = time.Duration(DefaultSpeedTestTimeoutMs) * time.Millisecond
	}
	deadline := time.Now().Add(timeout + 120*time.Second)
	for {
		result := session.GetResult()
		if result.Done {
			return result, nil
		}
		if time.Now().After(deadline) {
			session.Cancel()
			return nil, fmt.Errorf("speed-test timeout")
		}
		time.Sleep(200 * time.Millisecond)
	}
}
