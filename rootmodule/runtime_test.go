// @author 雾晚
package module

import (
	"bytes"
	"context"
	"encoding/binary"
	"encoding/json"
	"errors"
	"net"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"
)

func fixture(t *testing.T) (*Runtime, Snapshot) {
	t.Helper()
	dir := t.TempDir()
	mod := filepath.Join(dir, "module")
	if e := os.Mkdir(mod, 0700); e != nil {
		t.Fatal(e)
	}
	if e := os.WriteFile(filepath.Join(mod, "module.prop"), []byte("id=wanbox"), 0600); e != nil {
		t.Fatal(e)
	}
	r := New(filepath.Join(dir, "data"), mod)
	r.Validate = func(context.Context, string, string) error { return nil }
	return r, Snapshot{SchemaVersion: Version, Config: json.RawMessage(`{"inbounds":[{"type":"tun","interface_name":"tun0","auto_route":true}],"outbounds":[{"type":"direct","tag":"direct"}],"experimental":{"cache_file":{"enabled":true,"path":"cache.db"}}}`), Files: map[string][]byte{"assets/example.srs": {1, 2}}, ProfileID: 7, ProfileName: "fixture", AutoStart: true, ConfigProtocol: ConfigProtocolVersion}
}
func TestActualSnapshotRoundTripAndConflict(t *testing.T) {
	r, s := fixture(t)
	encoded, _ := json.Marshal(s)
	decoded, e := DecodeSnapshot(bytes.NewReader(encoded))
	if e != nil {
		t.Fatal(e)
	}
	out, e := r.Apply(context.Background(), decoded)
	if e != nil {
		t.Fatal(e)
	}
	if out.Revision == "" {
		t.Fatal("missing revision")
	}
	rev, got, e := r.Current()
	if e != nil || got.ProfileID != s.ProfileID || !bytes.Equal(got.Config, s.Config) {
		t.Fatal("round trip", e)
	}
	if _, e = r.Apply(context.Background(), s); e == nil || e.Error() != "revision_conflict" {
		t.Fatal("lost conflict", e)
	}
	s.ExpectedRevision = rev
	s.ProfileName = "changed"
	if _, e = r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	old, _, e := r.Current()
	if e != nil || old == rev {
		t.Fatal("no new generation")
	}
	if _, e = os.Stat(r.path("generations", rev, "snapshot.json")); e != nil {
		t.Fatal("rollback snapshot lost")
	}
}

func TestSnapshotValidatesAutoStopPolicy(t *testing.T) {
	_, s := fixture(t)
	s.Files["files/smart_auto_stop.json"] = []byte(`{"enabled":true,"rules":["2001:db8::1"],"appPackage":"io.test.app","userId":10}`)
	if err := CheckSnapshot(s); err != nil {
		t.Fatal(err)
	}
	s.Files["files/smart_auto_stop.json"] = []byte(`{"enabled":true,"rules":["gateway:host"],"appPackage":"io.test.app","userId":10}`)
	if err := CheckSnapshot(s); err == nil {
		t.Fatal("accepted invalid auto-stop rule")
	}
}
func TestValidationFailureLeavesCommittedSnapshotUntouched(t *testing.T) {
	r, s := fixture(t)
	out, e := r.Apply(context.Background(), s)
	if e != nil {
		t.Fatal(e)
	}
	r.Validate = func(context.Context, string, string) error { return errors.New("core_config_invalid") }
	s.ExpectedRevision = out.Revision
	s.Config = json.RawMessage(`{"broken":true}`)
	if _, e = r.Apply(context.Background(), s); e == nil {
		t.Fatal("accepted invalid core config")
	}
	rev, _, e := r.Current()
	if e != nil || rev != out.Revision {
		t.Fatal("overwrote last valid config")
	}
	dirs, _ := os.ReadDir(r.path("generations"))
	for _, d := range dirs {
		if strings.HasPrefix(d.Name(), ".stage-") {
			t.Fatal("stage leaked")
		}
	}
}
func TestConcurrentApplyOneWriterWins(t *testing.T) {
	r, s := fixture(t)
	var wg sync.WaitGroup
	var mu sync.Mutex
	success, conflict := 0, 0
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			_, e := r.Apply(context.Background(), s)
			mu.Lock()
			defer mu.Unlock()
			if e == nil {
				success++
			} else if e.Error() == "revision_conflict" {
				conflict++
			} else {
				t.Error(e)
			}
		}()
	}
	wg.Wait()
	if success != 1 || conflict != 7 {
		t.Fatal(success, conflict)
	}
}
func TestRejectTraversalAndUnsupportedInputs(t *testing.T) {
	_, base := fixture(t)
	for _, name := range []string{"../evil", "assets/../../evil", "/data/evil", "assets\\evil", "assets//evil", "assets/./evil", "runtime/ready"} {
		s := base
		s.Files = map[string][]byte{name: {1}}
		if CheckSnapshot(s) == nil {
			t.Errorf("accepted %q", name)
		}
	}
	for _, input := range []string{"{}", `{"schemaVersion":2}`, `{} {}`, `{"schemaVersion":1,"unknown":true}`} {
		if _, e := DecodeSnapshot(strings.NewReader(input)); e == nil {
			t.Error("accepted", input)
		}
	}
}
func TestFileLimitAndMissingOrAppResource(t *testing.T) {
	_, s := fixture(t)
	s.Files = map[string][]byte{}
	for i := 0; i <= MaxFiles; i++ {
		s.Files["assets/"+strings.Repeat("a", i+1)] = []byte{1}
	}
	if CheckSnapshot(s) == nil {
		t.Fatal("file limit ignored")
	}
	_, s = fixture(t)
	for _, p := range []string{"/data/user/0/private/key", "../files/missing", "../../secret"} {
		s.Config = json.RawMessage(`{"route":{"rule_set":[{"type":"local","path":"` + p + `"}]}}`)
		if CheckSnapshot(s) == nil {
			t.Error("accepted", p)
		}
	}
	s.Config = json.RawMessage(`{"dns":{"servers":[{"type":"https","path":"/dns-query"}]},"outbounds":[{"type":"vless","transport":{"type":"ws","path":"/socket"}}]}`)
	if e := CheckSnapshot(s); e != nil {
		t.Fatal("confused HTTP URL path with filesystem path", e)
	}
}

// 开机自启的回读契约：App 下发 autostart on/off 后 MUST 能从状态读回同一值，
// 且不得因模块停止运行而拒绝写入（boot.json 与快照都不依赖核心进程）。
func TestAutoStartReadBackReflectsBootSettings(t *testing.T) {
	r, s := fixture(t)
	if _, e := r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	// 从未写过 boot.json：回落到快照自带的 autoStart=true。
	state := r.Status()
	if state.AutoStart == nil || !*state.AutoStart {
		t.Fatalf("expected snapshot autoStart=true before any boot.json, got %v", state.AutoStart)
	}
	if state.AutoStartSource != AutoStartSourceSnapshot || state.AutoStartError != "" {
		t.Fatalf("expected snapshot source without error, got source=%q error=%q", state.AutoStartSource, state.AutoStartError)
	}
	// 模块处于 stopped 也必须能下发并回读。
	if e := r.SetAutoStart(false); e != nil {
		t.Fatal(e)
	}
	state = r.Status()
	if state.AutoStart == nil || *state.AutoStart {
		t.Fatalf("expected read-back false after autostart off, got %v", state.AutoStart)
	}
	if state.AutoStartSource != AutoStartSourceBoot {
		t.Fatalf("expected the boot.json overlay as the source, got %q", state.AutoStartSource)
	}
	if e := r.SetAutoStart(true); e != nil {
		t.Fatal(e)
	}
	state = r.Status()
	if state.AutoStart == nil || !*state.AutoStart {
		t.Fatalf("expected read-back true after autostart on, got %v", state.AutoStart)
	}
	// boot.json 丢失：回落到快照值，而不是报错或永远 false。
	if e := os.Remove(r.path("boot.json")); e != nil {
		t.Fatal(e)
	}
	state = r.Status()
	if state.AutoStart == nil || !*state.AutoStart || state.AutoStartSource != AutoStartSourceSnapshot {
		t.Fatalf("a missing boot.json must fall back to the snapshot flag, got %v source=%q", state.AutoStart, state.AutoStartSource)
	}
}

// 复审 P2 的复现用例：boot.json 损坏、快照为开启时，状态 MUST NOT 声称“已生效”，
// Boot MUST 保持安全行为（拒绝启动且不自启），两边的口径必须一致。
func TestCorruptBootSettingsReportedAsUnknownAndNeverBooted(t *testing.T) {
	r, s := fixture(t)
	if _, e := r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	if s.AutoStart != true {
		t.Fatal("fixture must start enabled so the fallback would be visible")
	}
	if e := os.WriteFile(r.path("boot.json"), []byte("{"), 0600); e != nil {
		t.Fatal(e)
	}

	state := r.Status()
	if state.AutoStart != nil {
		t.Fatalf("a corrupt boot.json must not report a value, got %v", *state.AutoStart)
	}
	if state.AutoStartError != BootSettingsInvalid {
		t.Fatalf("expected %s, got %q", BootSettingsInvalid, state.AutoStartError)
	}
	if state.AutoStartSource != "" {
		t.Fatalf("no source may be claimed for an unreadable setting, got %q", state.AutoStartSource)
	}

	// Boot 必须拒绝启动，并且给出与状态一致的错误码。
	r.Validate = func(context.Context, string, string) error { t.Fatal("booted with a corrupt setting"); return nil }
	if e := r.Boot(context.Background(), func() bool { return true }); e == nil || e.Error() != BootSettingsInvalid {
		t.Fatalf("expected %s from Boot, got %v", BootSettingsInvalid, e)
	}
	// 文件没有被偷偷改写或删除：损坏内容保留给用户/诊断，修复只由用户显式下发触发。
	if raw, e := os.ReadFile(r.path("boot.json")); e != nil || string(raw) != "{" {
		t.Fatalf("the corrupt file must be left untouched, got %q err=%v", raw, e)
	}
}

// 不同的损坏形态要分开归类：缺文件 / 空文件 / 字段无效是 invalid；
// 读不出来（这里用同名目录模拟权限或 I/O 错误）是 unreadable。
func TestBootSettingsDistinguishMissingInvalidAndUnreadable(t *testing.T) {
	cases := []struct {
		name    string
		prepare func(t *testing.T, r *Runtime)
		wantErr string
	}{
		{
			name:    "empty file",
			prepare: func(t *testing.T, r *Runtime) { t.Helper(); writeBoot(t, r, ``) },
			wantErr: BootSettingsInvalid,
		},
		{
			name:    "truncated json",
			prepare: func(t *testing.T, r *Runtime) { t.Helper(); writeBoot(t, r, `{"autoStart":`) },
			wantErr: BootSettingsInvalid,
		},
		{
			name:    "wrong field type",
			prepare: func(t *testing.T, r *Runtime) { t.Helper(); writeBoot(t, r, `{"autoStart":"on"}`) },
			wantErr: BootSettingsInvalid,
		},
		{
			name:    "missing field",
			prepare: func(t *testing.T, r *Runtime) { t.Helper(); writeBoot(t, r, `{}`) },
			wantErr: BootSettingsInvalid,
		},
		{
			name:    "null field",
			prepare: func(t *testing.T, r *Runtime) { t.Helper(); writeBoot(t, r, `{"autoStart":null}`) },
			wantErr: BootSettingsInvalid,
		},
		{
			name: "unreadable file",
			prepare: func(t *testing.T, r *Runtime) {
				t.Helper()
				if e := os.Mkdir(r.path("boot.json"), 0700); e != nil {
					t.Fatal(e)
				}
			},
			wantErr: BootSettingsUnreadable,
		},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			r, s := fixture(t)
			if _, e := r.Apply(context.Background(), s); e != nil {
				t.Fatal(e)
			}
			tc.prepare(t, r)
			state := r.Status()
			if state.AutoStart != nil || state.AutoStartError != tc.wantErr {
				t.Fatalf("want unknown + %s, got value=%v error=%q", tc.wantErr, state.AutoStart, state.AutoStartError)
			}
			r.Validate = func(context.Context, string, string) error { t.Fatal("booted with an unusable setting"); return nil }
			if e := r.Boot(context.Background(), func() bool { return true }); e == nil || e.Error() != tc.wantErr {
				t.Fatalf("Boot must refuse with %s, got %v", tc.wantErr, e)
			}
		})
	}
}

// 写入失败 / 结果未知时状态不得假装生效；用户显式下发是修复路径（重写覆盖项）。
func TestBootSettingsWriteFailureAndRepair(t *testing.T) {
	r, s := fixture(t)
	if _, e := r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	// 用同名目录让原子写入的 rename 失败：写入不成立，状态也不能变。
	if e := os.Mkdir(r.path("boot.json"), 0700); e != nil {
		t.Fatal(e)
	}
	if e := r.SetAutoStart(false); e == nil {
		t.Fatal("a failed write must be reported")
	}
	state := r.Status()
	if state.AutoStart != nil || state.AutoStartError != BootSettingsUnreadable {
		t.Fatalf("a failed write must leave an unknown setting, got value=%v error=%q", state.AutoStart, state.AutoStartError)
	}
	// 用户把障碍清掉后再下发一次：覆盖项被重写，状态回到可读值。
	if e := os.Remove(r.path("boot.json")); e != nil {
		t.Fatal(e)
	}
	if e := os.WriteFile(r.path("boot.json"), []byte("not json"), 0600); e != nil {
		t.Fatal(e)
	}
	if e := r.SetAutoStart(true); e != nil {
		t.Fatal(e)
	}
	state = r.Status()
	if state.AutoStart == nil || !*state.AutoStart || state.AutoStartError != "" || state.AutoStartSource != AutoStartSourceBoot {
		t.Fatalf("an explicit write must repair the overlay, got value=%v error=%q source=%q", state.AutoStart, state.AutoStartError, state.AutoStartSource)
	}
}

func writeBoot(t *testing.T, r *Runtime, content string) {
	t.Helper()
	if e := os.WriteFile(r.path("boot.json"), []byte(content), 0600); e != nil {
		t.Fatal(e)
	}
}

func TestPersistedAutoStartOptOutAndNoConfigBoot(t *testing.T) {
	r, s := fixture(t)
	if e := r.Boot(context.Background(), func() bool { return true }); e != nil {
		t.Fatal(e)
	}
	if _, e := r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	if e := r.SetAutoStart(false); e != nil {
		t.Fatal(e)
	}
	r.Validate = func(context.Context, string, string) error { t.Fatal("opted out but tried boot startup"); return nil }
	if e := r.Boot(context.Background(), func() bool { return true }); e != nil {
		t.Fatal(e)
	}
	if e := os.WriteFile(filepath.Join(r.ModuleDir, "disable"), nil, 0600); e != nil {
		t.Fatal(e)
	}
	if e := r.Start(context.Background()); e == nil {
		t.Fatal("started disabled module")
	}
}
func TestCancelledBootAndStaleConnectedState(t *testing.T) {
	r, _ := fixture(t)
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if r.Boot(ctx, func() bool { return false }) == nil {
		t.Fatal("ignored cancel")
	}
	if e := r.init(); e != nil {
		t.Fatal(e)
	}
	_ = jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "connected", Stats: json.RawMessage(`{"tx":999}`), Supervisor: ProcessIdentity{PID: 2147483647, Start: "invalid"}})
	state := r.Status()
	if state.Phase == "connected" || state.Stats != nil {
		t.Fatal("stale success")
	}
}
func TestPrivatePermissionsAndUpgradePersistence(t *testing.T) {
	r, s := fixture(t)
	if _, e := r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	before, _, _ := r.Current()
	upgraded := New(r.Root, r.ModuleDir)
	after, _, e := upgraded.Current()
	if e != nil || before != after {
		t.Fatal("update discarded data", e)
	}
	if e := r.Stop(context.Background()); e != nil {
		t.Fatal(e)
	}
	after, _, _ = r.Current()
	if before != after {
		t.Fatal("stop discarded user config")
	}
	info, e := os.Stat(r.Root)
	if e != nil {
		t.Fatal(e)
	}
	if info.Mode().Perm()&0077 != 0 && os.PathSeparator == '/' {
		t.Fatal("data not root private")
	}
}
func TestErrorResponseNeverExposesCoreCredentials(t *testing.T) {
	var out bytes.Buffer
	Response(&out, State{}, errors.New("token=fake-secret.example"))
	if strings.Contains(out.String(), "fake-secret") {
		t.Fatal("leaked secret")
	}
	if !strings.Contains(out.String(), "module_operation_failed") {
		t.Fatal("missing safe error")
	}
}

// @author 雾晚
func TestCancellationBeforeCommitAndRollbackCorruptPointer(t *testing.T) {
	r, s := fixture(t)
	first, e := r.Apply(context.Background(), s)
	if e != nil {
		t.Fatal(e)
	}
	s.ExpectedRevision = first.Revision
	s.ProfileName = "second"
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	if _, e = r.Apply(ctx, s); e == nil {
		t.Fatal("cancelled update committed")
	}
	rev, _ := r.CurrentRevision()
	if rev != first.Revision {
		t.Fatal("cancel discarded original")
	}
	if _, e = r.Apply(context.Background(), s); e != nil {
		t.Fatal(e)
	}
	if e = os.WriteFile(r.path("current"), []byte("corrupt"), 0600); e != nil {
		t.Fatal(e)
	}
	if e = r.Rollback(context.Background()); e != nil {
		t.Fatal(e)
	}
	rev, _, e = r.Current()
	if e != nil || rev != first.Revision {
		t.Fatal("rollback did not recover", e)
	}
}
func TestFailureStateAndBoundedRedactedEvents(t *testing.T) {
	r, _ := fixture(t)
	if e := r.init(); e != nil {
		t.Fatal(e)
	}
	_ = jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "failed", Error: "cgroup_move_failed", Stats: json.RawMessage(`{"tx":999}`)})
	state := r.Status()
	if state.Phase != "failed" || state.Error != "cgroup_move_failed" || state.Stats != nil {
		t.Fatal("lost actionable failure", state)
	}
	for i := 0; i < 45; i++ {
		r.recordEvent("config_applied")
	}
	r.recordEvent("password=fake-secret")
	events := r.Events()
	if len(events) != 40 {
		t.Fatal("unbounded events", len(events))
	}
	for _, event := range events {
		if event.Code != "config_applied" {
			t.Fatal("unsafe event")
		}
	}
}
func TestNonObjectConfigIsRejected(t *testing.T) {
	_, s := fixture(t)
	for _, config := range []string{"null", "[]", "true", "1"} {
		s.Config = json.RawMessage(config)
		if CheckSnapshot(s) == nil {
			t.Fatal("accepted", config)
		}
	}
}

func TestGeoAliasesRequirePortableBackingAssets(t *testing.T) {
	_, s := fixture(t)
	for _, alias := range []string{"geoip:cn", "geosite-cn", "geosite:cn@ads", "geoip-cn.srs"} {
		s.Config = json.RawMessage(`{"route":{"rule_set":[{"type":"local","path":"` + alias + `"}]}}`)
		if CheckSnapshot(s) == nil {
			t.Fatal("missing geo asset accepted")
		}
		s.Files = map[string][]byte{"assets/geoip.db": {1}, "assets/geosite.db": {1}}
		if e := CheckSnapshot(s); e != nil {
			t.Fatal("legacy geo alias rejected", alias, e)
		}
		s.Files = map[string][]byte{}
	}
	s.Config = json.RawMessage(`{"route":{"rule_set":[{"type":"local","path":"geoip:../../evil"}]}}`)
	if CheckSnapshot(s) == nil {
		t.Fatal("traversal geo alias accepted")
	}
}

func TestCacheAndLogResourcesRemainInsideSnapshot(t *testing.T) {
	_, s := fixture(t)
	for _, cfg := range []string{`{"experimental":{"cache_file":{"enabled":true,"path":"../../other.db"}}}`, `{"log":{"output":"/data/adb/other/file"}}`} {
		s.Config = json.RawMessage(cfg)
		if CheckSnapshot(s) == nil {
			t.Fatal("unsafe or missing resource accepted")
		}
	}
}

// @author 雾晚 (size-budget): yacd 已移除，external_ui 不再是必须落地的资源。
// 旧快照里残留的 external_ui 必须继续通过校验（升级不砸旧配置），
// 且不得因此放开其它 *_path 的资源存在性校验。
func TestLegacyExternalUIToleratedButNotRequired(t *testing.T) {
	_, s := fixture(t)
	s.Config = json.RawMessage(`{"experimental":{"clash_api":{"external_ui":"../files/yacd"}}}`)
	if e := CheckSnapshot(s); e != nil {
		t.Fatalf("legacy external_ui rejected after yacd removal: %v", e)
	}
	s.Config = json.RawMessage(`{"experimental":{"clash_api":{"external_ui":"../../escape"}}}`)
	if CheckSnapshot(s) == nil {
		t.Fatal("external_ui must not become a path-check bypass for other resources")
	}
}

func TestPluginBinaryAbiAndResourceContract(t *testing.T) {
	_, s := fixture(t)
	bin := make([]byte, 64)
	copy(bin, []byte{127, 'E', 'L', 'F', 2, 1})
	binary.LittleEndian.PutUint16(bin[18:20], 183)
	s.Files["plugins/mieru/core"] = bin
	s.Files["files/plugin.json"] = []byte(`{}`)
	s.Plugins = []Plugin{{Kind: "mieru", Binary: "plugins/mieru/core", Config: "files/plugin.json"}}
	if err := CheckSnapshot(s); err != nil {
		t.Fatal(err)
	}
	binary.LittleEndian.PutUint16(bin[18:20], 62)
	if CheckSnapshot(s) == nil {
		t.Fatal("accepted x86 helper in ARM64 module")
	}
	binary.LittleEndian.PutUint16(bin[18:20], 183)
	delete(s.Files, "files/plugin.json")
	if CheckSnapshot(s) == nil {
		t.Fatal("accepted missing helper config")
	}
}

func TestCleanupRequiredPreventsDuplicateStartAndExplicitStopRetries(t *testing.T) {
	r, _ := fixture(t)
	if err := r.init(); err != nil {
		t.Fatal(err)
	}
	if err := jsonWrite(r.path("runtime", "cleanup.json"), []ProcessIdentity{{PID: 999999, Start: "gone"}}); err != nil {
		t.Fatal(err)
	}
	if err := r.Start(context.Background()); err == nil || err.Error() != "cleanup_required" {
		t.Fatalf("start must fail closed: %v", err)
	}
	if err := r.Stop(context.Background()); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(r.path("runtime", "cleanup.json")); !os.IsNotExist(err) {
		t.Fatalf("confirmed cleanup must clear marker: %v", err)
	}
}

func TestResumeUsesFullObservationRegardlessOfPolicy(t *testing.T) {
	for _, policy := range []string{`{"enabled":false,"rules":[]}`, `{"enabled":true,"rules":["192.0.2.9"],"appPackage":"io.test.app","userId":10}`, `{broken`} {
		t.Run(policy, func(t *testing.T) {
			r, snapshot := fixture(t)
			if _, err := r.Apply(context.Background(), snapshot); err != nil {
				t.Fatal(err)
			}
			// Resolve the procfs PID even when procfs uses an outer PID namespace.
			pidText, err := os.Readlink("/proc/self")
			if err != nil {
				t.Fatal(err)
			}
			pid, err := strconv.Atoi(pidText)
			if err != nil {
				t.Fatal(err)
			}
			self, err := Identity(pid)
			if err != nil {
				t.Fatal(err)
			}
			const revision = "resume-test"
			if err := os.MkdirAll(r.path("generations", revision, "files"), 0700); err != nil {
				t.Fatal(err)
			}
			if err := AtomicWrite(r.path("generations", revision, "files", autoStopFile), []byte(policy), 0600); err != nil {
				t.Fatal(err)
			}
			if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "suspended", Supervisor: self, RunningRevision: revision}); err != nil {
				t.Fatal(err)
			}
			o := observation("192.0.2.9")
			o.Gateways = map[string][]net.IP{"wlan0": {net.ParseIP("192.0.2.1")}}
			calls := 0
			r.observeNetwork = func() NetworkObservation { calls++; return o }
			if err := r.Resume(context.Background()); err != nil {
				t.Fatal(err)
			}
			for _, marker := range []string{"resume", suppressionFile} {
				got, err := os.ReadFile(r.path("runtime", marker))
				if err != nil || string(got) != NetworkFingerprint(o) {
					t.Fatalf("%s: got %q, want %q: %v", marker, got, NetworkFingerprint(o), err)
				}
			}
			if calls != 1 {
				t.Fatalf("observation calls: %d", calls)
			}
		})
	}
}

func TestResumeTokenSurvivesMonitorForIPAndCIDR(t *testing.T) {
	previousReader := gatewayReader
	defaultGatewayCache.mu.Lock()
	previous := gatewayCache{
		refreshing: defaultGatewayCache.refreshing,
		fingerprint: defaultGatewayCache.fingerprint,
		updated: defaultGatewayCache.updated,
		gateways: defaultGatewayCache.gateways,
	}
	defaultGatewayCache.refreshing = nil
	defaultGatewayCache.fingerprint = ""
	defaultGatewayCache.updated = time.Time{}
	defaultGatewayCache.gateways = nil
	defaultGatewayCache.mu.Unlock()
	t.Cleanup(func() {
		gatewayReader = previousReader
		defaultGatewayCache.mu.Lock()
		defaultGatewayCache.refreshing = previous.refreshing
		defaultGatewayCache.fingerprint = previous.fingerprint
		defaultGatewayCache.updated = previous.updated
		defaultGatewayCache.gateways = previous.gateways
		defaultGatewayCache.mu.Unlock()
	})
	gateways := map[string][]net.IP{}
	for _, in := range interfacesOrEmpty() {
		gateways[in.Name] = []net.IP{net.ParseIP("192.0.2.1")}
	}
	gatewayReader = func() map[string][]net.IP { return gateways }
	o := ReadPhysicalObservation()
	var ip net.IP
	for _, addresses := range o.Interfaces {
		if len(addresses) > 0 {
			ip = addresses[0]
			break
		}
	}
	if ip == nil {
		t.Skip("no usable physical interface address")
	}
	prefix := "/128"
	if ip.To4() != nil {
		prefix = "/32"
	}
	for _, rule := range []string{ip.String(), ip.String() + prefix} {
		t.Run(rule, func(t *testing.T) {
			r, snapshot := fixture(t)
			if _, err := r.Apply(context.Background(), snapshot); err != nil {
				t.Fatal(err)
			}
			pidText, err := os.Readlink("/proc/self")
			if err != nil {
				t.Fatal(err)
			}
			pid, err := strconv.Atoi(pidText)
			if err != nil {
				t.Fatal(err)
			}
			self, err := Identity(pid)
			if err != nil {
				t.Fatal(err)
			}
			const revision = "resume-test"
			policy := SmartAutoStop{Enabled: true, Rules: []string{rule}}
			if err := os.MkdirAll(r.path("generations", revision, "files"), 0700); err != nil {
				t.Fatal(err)
			}
			if err := jsonWrite(r.path("generations", revision, "files", autoStopFile), policy); err != nil {
				t.Fatal(err)
			}
			if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "suspended", Supervisor: self, RunningRevision: revision}); err != nil {
				t.Fatal(err)
			}
			if err := r.Resume(context.Background()); err != nil {
				t.Fatal(err)
			}
			token := r.readSuppression()
			if token == "" || token != NetworkFingerprint(o) {
				t.Fatalf("resume token = %q, want %q", token, NetworkFingerprint(o))
			}
			suppressed := token
			decision := r.policyAutoStopDecision(policy, &suppressed)
			if decision.Suspend {
				t.Fatalf("manual resume must suppress %s: %+v", rule, decision)
			}
			if suppressed != token {
				t.Fatalf("monitor changed suppression token: got %q, want %q", suppressed, token)
			}
			stored, err := os.ReadFile(r.path("runtime", suppressionFile))
			if err != nil || string(stored) != token {
				t.Fatalf("monitor changed suppression file: got %q, want %q: %v", stored, token, err)
			}
		})
	}
}

func TestResumeMarkerOnlyWhileSuspendedAndStopClears(t *testing.T) {
	r, snapshot := fixture(t)
	if _, err := r.Apply(context.Background(), snapshot); err != nil {
		t.Fatal(err)
	}
	self, err := Identity(os.Getpid())
	if err != nil {
		t.Fatal(err)
	}
	for _, phase := range []string{"stopped", "starting", "failed"} {
		if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: phase, Supervisor: self}); err != nil {
			t.Fatal(err)
		}
		if err := r.Resume(context.Background()); err == nil || err.Error() != "module_not_suspended" {
			t.Fatalf("%s: %v", phase, err)
		}
		if _, err := os.Stat(r.path("runtime", "resume")); !os.IsNotExist(err) {
			t.Fatal("unexpected marker", err)
		}
	}
	if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "suspended", Supervisor: self}); err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 2; i++ {
		if err := r.Resume(context.Background()); err != nil {
			t.Fatal(err)
		}
	}
	b, err := os.ReadFile(r.path("runtime", "resume"))
	if err != nil || len(b) == 0 || len(b) > 128 {
		t.Fatalf("bounded marker: %q %v", b, err)
	}
	info, err := os.Stat(r.path("runtime", "resume"))
	if err != nil || info.Mode().Perm() != 0600 {
		t.Fatal("private marker", info, err)
	}
	if r.Status().Phase != "suspended" {
		t.Fatal("resume must not claim connected before core startup")
	}
	if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "stopped"}); err != nil {
		t.Fatal(err)
	}
	if err := r.Stop(context.Background()); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(r.path("runtime", "resume")); !os.IsNotExist(err) {
		t.Fatal("explicit stop retained marker", err)
	}
	if err := jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "connected", Supervisor: self, Core: self}); err != nil {
		t.Fatal(err)
	}
	if err := AtomicWrite(r.path("runtime", "ready"), []byte("ready"), 0600); err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 2; i++ {
		if err := r.Resume(context.Background()); err != nil {
			t.Fatal(err)
		}
	}
	if _, err := os.Stat(r.path("runtime", "resume")); !os.IsNotExist(err) {
		t.Fatal("connected resume wrote marker", err)
	}
	if r.Status().Core != self || r.Status().Phase != "connected" {
		t.Fatal("connected resume changed running core")
	}
}

func TestSupervisorStartupFailureBroadcastsFixedPhase(t *testing.T) {
	r, snapshot := fixture(t)
	snapshot.Files["files/"+autoStopFile] = []byte(`{"enabled":true,"rules":[],"appPackage":"io.test.app","userId":10}`)
	if _, err := r.Apply(context.Background(), snapshot); err != nil {
		t.Fatal(err)
	}
	r.independentCgroup = func() error { return errors.New("cgroup_move_failed") }
	previous := runAutoStopCommand
	defer func() { runAutoStopCommand = previous }()
	var phases []string
	runAutoStopCommand = func(args ...string) error { phases = append(phases, args[len(args)-1]); return nil }
	if err := r.Supervise(context.Background()); err == nil {
		t.Fatal("expected startup failure")
	}
	if err := r.DispatchAutoStopBroadcasts(context.Background()); err != nil {
		t.Fatal(err)
	}
	if strings.Join(phases, ",") != "failed" {
		t.Fatalf("startup failure broadcast: %v", phases)
	}
}

func TestStartupConfirmsOnlyCurrentRevisionSuspension(t *testing.T) {
	for _, tc := range []struct {
		phase, revision string
		want            bool
	}{
		{"suspended", "requested", true}, {"suspended", "stale", false},
		{"starting", "requested", false}, {"stopped", "requested", false},
		{"failed", "requested", false}, {"connected", "requested", true},
	} {
		if got := startupConfirmed(State{Phase: tc.phase, RunningRevision: tc.revision}, "requested"); got != tc.want {
			t.Errorf("phase=%s revision=%s: confirmed=%v", tc.phase, tc.revision, got)
		}
	}
}

func TestSupervisorFailureDoesNotWaitForBroadcast(t *testing.T) {
	r, snapshot := fixture(t)
	snapshot.Files["files/"+autoStopFile] = []byte(`{"enabled":true,"appPackage":"io.test.app","userId":10}`)
	if _, err := r.Apply(context.Background(), snapshot); err != nil {
		t.Fatal(err)
	}
	r.independentCgroup = func() error { return errors.New("cgroup_move_failed") }
	previous := runAutoStopCommand
	release := make(chan struct{})
	runAutoStopCommand = func(args ...string) error { <-release; return nil }
	defer func() { close(release); runAutoStopCommand = previous }()
	done := make(chan error, 1)
	go func() { done <- r.Supervise(context.Background()) }()
	select {
	case <-done:
	case <-time.After(200 * time.Millisecond):
		t.Error("broadcast blocked supervisor failure transition")
	}
}
