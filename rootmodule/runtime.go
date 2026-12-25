// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strings"
	"time"
)

const Version = 1

// ConfigProtocolVersion 是 APK ↔ Root 模块的配套协议版本：同一 Release 的 APK
// 与模块必须相同。App 提交的快照、模块状态与 package-manifest.json 都携带它；
// 缺失或不一致一律 fail-closed（module_bundle_mismatch），提示成套更新。
// 只有快照/状态/命令契约变化时才 +1；与 schemaVersion（JSON 外形）分开演进。
const ConfigProtocolVersion = 2
const MaxSnapshotBytes = 192 << 20
const MaxConfigBytes = 8 << 20
const MaxFiles = 512

var safeName = regexp.MustCompile(`^[a-zA-Z0-9][a-zA-Z0-9._/-]{0,180}$`)
var revisionName = regexp.MustCompile(`^[a-f0-9]{64}$`)

// Snapshot is the portable App -> module contract. Files are JSON base64 bytes,
// never App paths. Only fixed plugin kinds can become executable helpers.
type Snapshot struct {
	SchemaVersion       int               `json:"schemaVersion"`
	ExpectedRevision    string            `json:"expectedRevision"`
	Config              json.RawMessage   `json:"config"`
	Files               map[string][]byte `json:"files"`
	Plugins             []Plugin          `json:"plugins"`
	PerformancePriority bool              `json:"performancePriority"`
	AutoStart           bool              `json:"autoStart"`
	ProfileID           int64             `json:"profileId"`
	ProfileName         string            `json:"profileName"`
	// ConfigProtocol 必须等于 ConfigProtocolVersion；旧 App 不带该字段（0）即视为不配套。
	ConfigProtocol int `json:"configProtocol"`
}
type Plugin struct {
	Kind        string `json:"kind"`
	Binary      string `json:"binary"`
	Config      string `json:"config"`
	Certificate string `json:"certificate,omitempty"`
}
type ProcessIdentity struct {
	PID        int    `json:"pid"`
	Start      string `json:"start"`
	Executable string `json:"executable"`
}
type State struct {
	SchemaVersion int `json:"schemaVersion"`
	// ModuleVersionCode / ConfigProtocol 由 Status() 每次现读 module.prop 与常量填充，
	// 供 App 启动前做配套校验；旧模块不返回这两个字段。
	ModuleVersionCode int                   `json:"moduleVersionCode,omitempty"`
	ConfigProtocol    int                   `json:"configProtocol,omitempty"`
	Phase             string                `json:"phase"`
	Revision          string                `json:"revision"`
	RunningRevision   string                `json:"runningRevision"`
	ProfileID         int64                 `json:"profileId"`
	ProfileName       string                `json:"profileName"`
	Supervisor        ProcessIdentity       `json:"supervisor"`
	Core              ProcessIdentity       `json:"core"`
	Error             string                `json:"error,omitempty"`
	Stats             json.RawMessage       `json:"stats,omitempty"`
	Telemetry         *Telemetry            `json:"telemetry,omitempty"`
	Events            []Event               `json:"events,omitempty"`
	InstallData       *InstallDataSelection `json:"installData,omitempty"`
	// ProfileTags is populated only by the read-only `node tags` CLI response.
	// It is copied from the active generation and never contains controller secrets.
	ProfileTags map[string]string `json:"profileTags,omitempty"`
	// Channel is populated only by the read-only `channel` CLI response
	// (channel.go): the supervisor's loopback long-poll endpoint. It is read
	// from channel.json at request time and never persisted into state.json.
	Channel *ChannelEndpoint `json:"channel,omitempty"`
	// ClashAPI is populated only by the read-only `clash endpoint` CLI response
	// (clash_listener.go): the running generation's loopback controller port,
	// after root checked that its listener belongs to the running core. It never
	// carries the controller secret and is never persisted into state.json.
	ClashAPI *ClashAPIEndpoint `json:"clashApi,omitempty"`
	// AutoStart is the boot setting this module will actually honour on the next
	// boot: boot.json when present and readable, otherwise the snapshot's own flag.
	// The App MUST read it back after `autostart on/off` instead of treating the
	// command's exit code as proof of effect. Only populated by Status(); older
	// managers ignore it. @author 雾晚
	//
	// AutoStart 为 nil 表示“无法确定”：boot.json 损坏或读不出来，模块本次开机会
	// 拒绝自启（Boot 返回 AutoStartError）。此时 MUST NOT 拿快照值冒充生效值——
	// 那是“看起来开着、开机却不会启动”的假象。
	AutoStart *bool `json:"autoStart,omitempty"`
	// AutoStartSource 说明上面那个值的证据来源："boot"（boot.json 覆盖项）或
	// "snapshot"（没有覆盖项，回落快照）。AutoStart 为 nil 时为空。
	AutoStartSource string `json:"autoStartSource,omitempty"`
	// AutoStartError 非空表示自启设置不可确定：boot_settings_invalid（格式损坏或
	// 字段无效） / boot_settings_unreadable（权限或 I/O 错误） / current_invalid
	// （当前配置读不出来）。App MUST 把它作为“待处理”提示给用户，而不是显示开关状态。
	AutoStartError string `json:"autoStartError,omitempty"`
	// @author 雾晚 (phase 2): data-plane health ("ok" / "degraded"), last core exit
	// reason and its class. Optional fields: older managers ignore them.
	Health     string `json:"health,omitempty"`
	LastExit   string `json:"lastExit,omitempty"`
	LastReason string `json:"lastReason,omitempty"`
	LastExitAt int64  `json:"lastExitAt,omitempty"`
	RetryCount int    `json:"retryCount,omitempty"`
	// GuardRetained reflects whether a failed hot update left a pref-9001 blackhole
	// marker (local marker files only, never shelling out ip(8) in Status()).
	GuardRetained bool `json:"guardRetained"`
}
type Event struct {
	Time int64  `json:"time"`
	Code string `json:"code"`
}

// ChannelEndpoint locates the supervisor's loopback long-poll channel
// (channel.go). The token is a per-supervisor random secret shared only via
// the 0600 channel.json file and the `channel` CLI response to root.
type ChannelEndpoint struct {
	Port  int    `json:"port"`
	Token string `json:"token"`
}

// ClashAPIEndpoint is the root-verified loopback Clash controller of the
// running generation. Verified is only ever true: an unverified listener is an
// error response with no endpoint at all (Fail-Closed).
type ClashAPIEndpoint struct {
	Port     int  `json:"port"`
	Verified bool `json:"verified"`
}

// @author 雾晚：模块端遥测字段，可选。
// 由 Status() 在 Core 进程身份校验通过后填充。
// 未知时为 nil/0，Kotlin 端显示"—"，不伪造数据。
type Telemetry struct {
	// VmRSSBytes: 核心进程 VmRSS（字节），从 /proc/<pid>/status 读取
	VmRSSBytes int64 `json:"vmRssBytes,omitempty"`
	// UptimeSeconds: 核心进程运行时长（秒），从 ready marker 计算
	UptimeSeconds int64 `json:"uptimeSeconds,omitempty"`
	// TxBytes/RxBytes: 累计上传/下载字节，nil 表示未知（不用 0 冒充）
	TxBytes *int64 `json:"txBytes,omitempty"`
	RxBytes *int64 `json:"rxBytes,omitempty"`
	// ConnectionCount: 活动连接数，nil 表示未知
	ConnectionCount *int `json:"connectionCount,omitempty"`
}

func (r *Runtime) Events() []Event {
	var events []Event
	_ = readJSON(r.path("events.json"), &events, 64<<10)
	return events
}

// eventCode accepts a fixed lowercase code with an optional numeric suffix
// (e.g. node_hot_switch_ms:420). Anything else (user data, secrets) is dropped.
var eventCode = regexp.MustCompile(`^[a-z_]{1,80}(:[0-9]{1,12})?$`)

func (r *Runtime) recordEvent(code string) {
	if !eventCode.MatchString(code) {
		return
	}
	events := r.Events()
	events = append(events, Event{time.Now().Unix(), code})
	if len(events) > 40 {
		events = events[len(events)-40:]
	}
	_ = jsonWrite(r.path("events.json"), events)
}

// recordEventLimited 记录限频事件：同一 code 在 minInterval 内只记一次。
// 用于持续存在的坏状态（如网络规则文件非法），避免每个 health tick 刷屏，
// 又不至于完全静默。事件时间只有秒级，因此窗口按秒比较。
func (r *Runtime) recordEventLimited(code string, minInterval time.Duration) {
	if !eventCode.MatchString(code) {
		return
	}
	now := time.Now()
	events := r.Events()
	for i := len(events) - 1; i >= 0; i-- {
		if events[i].Code != code {
			continue
		}
		if now.Sub(time.Unix(events[i].Time, 0)) < minInterval {
			return
		}
		break
	}
	r.recordEvent(code)
}

type Runtime struct {
	Root      string
	ModuleDir string
	// Validate must perform the pinned core's real check, without starting TUN.
	Validate func(context.Context, string, string) error
	// Unexported test seams; CLI input can never replace these lifecycle operations.
	installValidate   func(context.Context, string, string) error
	installStart      func(context.Context) error
	installStop       func(context.Context) error
	installRunning    func() bool
	independentCgroup func() error
	observeNetwork    func() NetworkObservation
	autoStopCommand   func(...string) error
	// changes fans supervisor state writes out to loopback long-poll
	// waiters (channel.go). Initialized in New; nil for Runtime values built
	// as bare literals, where notify/wait degrade to no-op/deadline-only.
	changes *changeNotifier
	// Hot-update seams (v3.0.15): route guard, canary health probe and its
	// timing. Zero values select the production defaults in hot_update.go.
	installRouteGuard          func(context.Context, bool) error
	installCanaryCheck         func(context.Context) bool
	installCanaryWindow        time.Duration
	installCanaryPoll          time.Duration
	launchGoogleFirewallRepair func(moduleDir string, delay time.Duration) error
}

func New(root, moduleDir string) *Runtime {
	r := &Runtime{Root: root, ModuleDir: moduleDir, independentCgroup: IndependentCgroup, changes: newChangeNotifier(), launchGoogleFirewallRepair: launchGoogleFirewallRepairProcess}
	r.Validate = func(ctx context.Context, config, assets string) error {
		ctx, cancel := context.WithTimeout(ctx, 30*time.Second)
		defer cancel()
		// Core errors may contain credentials: never forward raw stderr to the App/log.
		cmd := exec.CommandContext(ctx, filepath.Join(moduleDir, "bin", "rootbox"), "--check", config, assets)
		cmd.Stdout = io.Discard
		cmd.Stderr = io.Discard
		if err := cmd.Run(); err != nil {
			return errors.New("core_config_invalid")
		}
		return nil
	}
	return r
}
func (r *Runtime) path(parts ...string) string {
	return filepath.Join(append([]string{r.Root}, parts...)...)
}
func AtomicWrite(path string, data []byte, mode os.FileMode) error {
	f, err := os.CreateTemp(filepath.Dir(path), ".commit-")
	if err != nil {
		return err
	}
	tmp := f.Name()
	defer os.Remove(tmp)
	if err = f.Chmod(mode); err == nil {
		_, err = f.Write(data)
	}
	if err == nil {
		err = f.Sync()
	}
	closeErr := f.Close()
	if err == nil {
		err = closeErr
	}
	if err != nil {
		return err
	}
	if err = os.Rename(tmp, path); err != nil {
		return err
	}
	return syncDir(filepath.Dir(path))
}
func jsonWrite(path string, v any) error {
	b, err := json.Marshal(v)
	if err != nil {
		return err
	}
	return AtomicWrite(path, b, 0600)
}
func readJSON(path string, v any, limit int64) error {
	f, e := os.Open(path)
	if e != nil {
		return e
	}
	defer f.Close()
	b, e := io.ReadAll(io.LimitReader(f, limit+1))
	if e != nil {
		return e
	}
	if int64(len(b)) > limit {
		return errors.New("input_too_large")
	}
	return json.Unmarshal(b, v)
}
func DecodeSnapshot(in io.Reader) (Snapshot, error) {
	var s Snapshot
	b, e := io.ReadAll(io.LimitReader(in, MaxSnapshotBytes+1))
	if e != nil {
		return s, e
	}
	if len(b) > MaxSnapshotBytes {
		return s, errors.New("snapshot_too_large")
	}
	d := json.NewDecoder(bytes.NewReader(b))
	d.DisallowUnknownFields()
	if e = d.Decode(&s); e != nil {
		return s, errors.New("snapshot_invalid")
	}
	var extra any
	if d.Decode(&extra) != io.EOF {
		return s, errors.New("trailing_input")
	}
	// 配套校验只针对 App 新提交的快照：磁盘上已生效的旧代次快照（开机自启）不受影响。
	if s.ConfigProtocol != ConfigProtocolVersion {
		return s, errors.New("module_bundle_mismatch")
	}
	if e = CheckSnapshot(s); e != nil {
		return s, e
	}
	return s, nil
}
func CheckSnapshot(s Snapshot) error {
	if s.SchemaVersion != Version || !json.Valid(s.Config) || len(s.Config) > MaxConfigBytes || s.ProfileID <= 0 || len(s.ProfileName) > 512 {
		return errors.New("snapshot_invalid")
	}
	if s.ExpectedRevision != "" && !revisionName.MatchString(s.ExpectedRevision) {
		return errors.New("revision_invalid")
	}
	if len(s.Files) > MaxFiles || len(s.Plugins) > 32 {
		return errors.New("too_many_files")
	}
	if b, ok := s.Files["files/"+autoStopFile]; ok {
		if _, err := CheckSmartAutoStop(b); err != nil {
			return err
		}
	}
	// B6（N3/N4）：统一按网络规则表与共享接管配置随快照校验。
	if b, ok := s.Files["files/"+networkRulesFile]; ok {
		if _, err := CheckNetworkPolicy(b); err != nil {
			return err
		}
	}
	if b, ok := s.Files["files/"+sharedInterceptionFile]; ok {
		if _, err := CheckSharedConfig(b); err != nil {
			return err
		}
	}
	var size int
	for name, data := range s.Files {
		if !safeRelative(name) || !(strings.HasPrefix(name, "assets/") || strings.HasPrefix(name, "files/") || strings.HasPrefix(name, "plugins/")) {
			return errors.New("unsafe_path")
		}
		if len(data) > 64<<20 {
			return errors.New("file_too_large")
		}
		size += len(data)
		if size > 128<<20 {
			return errors.New("files_too_large")
		}
	}
	for _, p := range s.Plugins {
		switch p.Kind {
		case "trojan-go", "mieru", "naive", "hysteria":
		default:
			return errors.New("plugin_unsupported")
		}
		bin, ok := s.Files[p.Binary]
		if !ok || !strings.HasPrefix(p.Binary, "plugins/") || len(bin) < 64 || !bytes.Equal(bin[:6], []byte{127, 'E', 'L', 'F', 2, 1}) || binary.LittleEndian.Uint16(bin[18:20]) != 183 {
			return errors.New("plugin_invalid")
		}
		if _, ok = s.Files[p.Config]; !ok || !strings.HasPrefix(p.Config, "files/") {
			return errors.New("plugin_config_missing")
		}
		if p.Certificate != "" {
			if _, ok = s.Files[p.Certificate]; !ok || !strings.HasPrefix(p.Certificate, "files/") {
				return errors.New("plugin_cert_missing")
			}
		}
	}
	// No App directory may remain in a runtime snapshot, including custom JSON.
	var config any
	if json.Unmarshal(s.Config, &config) != nil {
		return errors.New("config_invalid")
	}
	if _, ok := config.(map[string]any); !ok {
		return errors.New("config_invalid")
	}
	if err := checkRuntimePaths(config, s.Files); err != nil {
		return err
	}
	return nil
}
func safeRelative(s string) bool {
	return safeName.MatchString(s) && !strings.Contains(s, "\\") && !filepath.IsAbs(s) && filepath.ToSlash(filepath.Clean(s)) == s && !strings.Contains(s, "../")
}
func checkRuntimePaths(v any, files map[string][]byte) error { return checkPaths(v, files, "") }
func checkPaths(v any, files map[string][]byte, parent string) error {
	switch x := v.(type) {
	case map[string]any:
		for k, v := range x {
			if text, ok := v.(string); ok {
				if strings.Contains(text, "/data/user/") || strings.Contains(text, "/data/data/") || strings.Contains(text, "/storage/emulated/") {
					return errors.New("app_path_not_portable")
				}
				// @author 雾晚 (size-budget): external_ui 只做**安全性**校验，不再要求资源存在。
				// yacd 已从 APK 移除，配置也不再生效它；旧快照里残留的
				// external_ui="../files/yacd" 必须依然能通过校验，否则升级后旧快照
				// 会被 config_resource_missing 挡住。缺失时 Clash API 只是返回 404，
				// 不影响代理与遥测。但穿越路径仍必须拒绝，否则 web UI 的 base path
				// 会变成读任意目录的入口。
				filePath := strings.HasSuffix(k, "_path") || k == "external_ui" ||
					(k == "path" && (x["type"] == "local" || parent == "cache_file")) || (k == "output" && parent == "log")
				if filePath {
					if k == "external_ui" {
						if text != "" {
							name := strings.TrimPrefix(text, "../")
							if !strings.HasPrefix(text, "../") || !safeRelative(name) {
								return errors.New("unsafe_config_path")
							}
						}
						continue
					}
					// Existing wanBox geo aliases are interpreted by libcore, not
					// filesystem traversal. Require their portable backing asset.
					if k == "path" && x["type"] == "local" {
						if geo := regexp.MustCompile(`^(geoip|geosite)[:-]([a-zA-Z0-9_@!-]+)(?:\.srs)?$`).FindStringSubmatch(text); geo != nil {
							_, db := files["assets/"+geo[1]+".db"]
							_, binary := files["assets/"+geo[1]+"-"+strings.TrimSuffix(geo[2], ".srs")+".srs"]
							if !db && !binary {
								return errors.New("config_resource_missing")
							}
							continue
						}
					}
					// Paths are relative to generation/run; writable cache has one fixed location.
					if text != "" && text != "cache.db" && !(parent == "log" && (text == "stdout" || text == "stderr")) {
						name := strings.TrimPrefix(text, "../")
						if !strings.HasPrefix(text, "../") || !safeRelative(name) {
							return errors.New("unsafe_config_path")
						}
						if _, exists := files[name]; !exists {
							return errors.New("config_resource_missing")
						}
					}
				}
			}
			if e := checkPaths(v, files, k); e != nil {
				return e
			}
		}
	case []any:
		for _, v := range x {
			if e := checkPaths(v, files, parent); e != nil {
				return e
			}
		}
	}
	return nil
}
func (r *Runtime) init() error {
	if e := privateDirectory(r.Root); e != nil {
		return e
	}
	for _, d := range []string{"generations", "runtime"} {
		if e := privateDirectory(r.path(d)); e != nil {
			return e
		}
	}
	return nil
}
func privateDirectory(p string) error {
	if info, e := os.Lstat(p); e == nil && (!info.IsDir() || info.Mode()&os.ModeSymlink != 0) {
		return errors.New("unsafe_directory")
	}
	if e := os.MkdirAll(p, 0700); e != nil {
		return e
	}
	return os.Chmod(p, 0700)
}
func (r *Runtime) Current() (string, Snapshot, error) {
	var s Snapshot
	rev, e := r.CurrentRevision()
	if e != nil || rev == "" {
		return rev, s, e
	}
	e = readJSON(r.path("generations", rev, "snapshot.json"), &s, MaxSnapshotBytes)
	if e == nil {
		e = CheckSnapshot(s)
	}
	return rev, s, e
}
func (r *Runtime) CurrentRevision() (string, error) {
	f, e := os.Open(r.path("current"))
	if os.IsNotExist(e) {
		return "", nil
	}
	if e != nil {
		return "", e
	}
	defer f.Close()
	b, e := io.ReadAll(io.LimitReader(f, 256))
	if e != nil {
		return "", e
	}
	rev := strings.TrimSpace(string(b))
	if !revisionName.MatchString(rev) {
		return "", errors.New("current_invalid")
	}
	return rev, nil
}
func (r *Runtime) Stage(ctx context.Context, s Snapshot) (string, error) {
	if e := CheckSnapshot(s); e != nil {
		return "", e
	}
	if e := r.init(); e != nil {
		return "", e
	}
	encoded, e := json.Marshal(s)
	if e != nil {
		return "", e
	}
	hash := sha256.Sum256(encoded)
	rev := hex.EncodeToString(hash[:])
	dir, e := os.MkdirTemp(r.path("generations"), ".stage-")
	if e != nil {
		return "", e
	}
	defer os.RemoveAll(dir)
	for _, d := range []string{"run", "assets", "files", "plugins"} {
		if e = privateDirectory(filepath.Join(dir, d)); e != nil {
			return "", e
		}
	}
	for name, b := range s.Files {
		p := filepath.Join(dir, filepath.FromSlash(name))
		if e = privateDirectory(filepath.Dir(p)); e != nil {
			return "", e
		}
		mode := os.FileMode(0600)
		if strings.HasPrefix(name, "plugins/") {
			mode = 0700
		}
		if e = AtomicWrite(p, b, mode); e != nil {
			return "", e
		}
	}
	if e = AtomicWrite(filepath.Join(dir, "run", "config.json"), s.Config, 0600); e != nil {
		return "", e
	}
	if e = r.Validate(ctx, filepath.Join(dir, "run", "config.json"), filepath.Join(dir, "assets")); e != nil {
		return "", e
	}
	if e = jsonWrite(filepath.Join(dir, "snapshot.json"), s); e != nil {
		return "", e
	}
	dst := r.path("generations", rev)
	if _, e = os.Stat(dst); e == nil {
		return rev, nil
	}
	if e = os.Rename(dir, dst); e != nil {
		return "", e
	}
	if e = syncDir(r.path("generations")); e != nil {
		return "", e
	}
	return rev, nil
}

// @author 雾晚：从 /proc/<pid>/status 安全读取 VmRSS（字节）。
// PID 身份已由 SameProcess 校验，读取前后核对代次。
// 使用可注入的解析器，便于测试溢出与非法值。
var vmRSSParser = parseVmRSSFromText

func readVmRSS(pid int) int64 {
	data, err := os.ReadFile(fmt.Sprintf("/proc/%d/status", pid))
	if err != nil {
		return 0
	}
	return vmRSSParser(string(data))
}

// @author 雾晚：从 status 文本解析 VmRSS，处理溢出与非法值。
func parseVmRSSFromText(text string) int64 {
	for _, line := range strings.Split(text, "\n") {
		if strings.HasPrefix(line, "VmRSS:") {
			fields := strings.Fields(line)
			if len(fields) >= 2 {
				var kb int64
				if _, err := fmt.Sscanf(fields[1], "%d", &kb); err != nil {
					return 0
				}
				if kb < 0 {
					return 0
				}
				// 溢出检查：kb * 1024 不得超过 MaxInt64
				if kb > (1<<63-1)/1024 {
					return 0
				}
				return kb * 1024
			}
		}
	}
	return 0
}

// @author 雾晚：从 ready marker 文件时间计算核心就绪时长（秒）。
// Start 是 /proc/<pid>/stat 的启动 ticks（非 RFC3339），不硬猜 HZ。
// 使用 runtime/ready 文件的修改时间作为可说明的就绪起点，
// 读取前后验证 SameProcess 与 revision 一致，防止 PID 复用。
func (r *Runtime) coreReadyDuration(core ProcessIdentity, revision string) int64 {
	if !SameProcess(core) {
		return 0
	}
	fi, err := os.Stat(r.path("runtime", "ready"))
	if err != nil {
		return 0
	}
	// 读取后再次验证，防止竞态
	if !SameProcess(core) {
		return 0
	}
	if rev, _ := r.CurrentRevision(); rev != revision {
		return 0
	}
	d := time.Since(fi.ModTime())
	if d < 0 {
		return 0
	}
	return int64(d.Seconds())
}

// @author 雾晚：从运行中配置读取 Clash API 端点与 secret。
// 真实路径：generations/<runningRevision>/run/config.json
// 绑定 revision，有上限流式读取，禁止先全量再检查。端口不再写死 9090：
// 只接受 127.0.0.1:<1..65535>，否则本轮统计按不可用处理（不发送 secret）。
func (r *Runtime) clashAPIEndpoint(revision string) (string, string) {
	if revision == "" || !revisionName.MatchString(revision) {
		return "", ""
	}
	path := r.path("generations", revision, "run", "config.json")
	f, err := os.Open(path)
	if err != nil {
		return "", ""
	}
	defer f.Close()
	// 有上限读取：MaxConfigBytes+1，超限明确拒绝
	limited := io.LimitReader(f, MaxConfigBytes+1)
	data, err := io.ReadAll(limited)
	if err != nil || len(data) > MaxConfigBytes {
		return "", ""
	}
	var config struct {
		Experimental struct {
			ClashAPI *struct {
				ExternalController *string `json:"external_controller"`
				Secret             *string `json:"secret"`
			} `json:"clash_api"`
		} `json:"experimental"`
	}
	if err := json.Unmarshal(data, &config); err != nil {
		return "", ""
	}
	api := config.Experimental.ClashAPI
	if api == nil || api.ExternalController == nil || api.Secret == nil || *api.Secret == "" {
		return "", ""
	}
	endpoint, err := parseLoopbackController(*api.ExternalController)
	if err != nil {
		return "", ""
	}
	return endpoint, *api.Secret
}

// @author 雾晚：共享受限 loopback 客户端，避免每轮新建遗留 idle socket。
// 禁用环境代理，禁重定向。调用方负责 ctx 超时。
var loopbackClient = &http.Client{
	Transport: &http.Transport{
		Proxy:              nil, // 禁用环境代理，仅 loopback
		MaxIdleConns:       2,
		IdleConnTimeout:    10 * time.Second,
		DisableCompression: true,
	},
	CheckRedirect: func(req *http.Request, via []*http.Request) error {
		return errors.New("redirect_forbidden")
	},
}

// @author 雾晚：通过受限 loopback API 获取连接数与累计流量。
// 仅访问配置声明的 127.0.0.1:<port>，复用受限客户端，总 ctx 超时 5s，
// 响应读 max+1 明确拒绝超限。请求后由调用方验证代次。
func (r *Runtime) queryClashStats(revision string, core ProcessIdentity) (tx, rx *int64, connCount *int) {
	endpoint, secret := r.clashAPIEndpoint(revision)
	if secret == "" {
		return nil, nil, nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, "GET", endpoint+"/connections", nil)
	if err != nil {
		return nil, nil, nil
	}
	req.Header.Set("Authorization", "Bearer "+secret)
	// @author 雾晚：复用受限客户端，避免每轮遗留 idle socket
	resp, err := loopbackClient.Do(req)
	if err != nil {
		return nil, nil, nil
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return nil, nil, nil
	}
	// 读 max+1 (256KB+1)，超限明确拒绝
	const maxResp = 262144
	limited := io.LimitReader(resp.Body, maxResp+1)
	data, err := io.ReadAll(limited)
	if err != nil || len(data) > maxResp {
		return nil, nil, nil
	}
	var result struct {
		UploadTotal   *int64            `json:"uploadTotal"`
		DownloadTotal *int64            `json:"downloadTotal"`
		Connections   []json.RawMessage `json:"connections"`
	}
	if err := json.Unmarshal(data, &result); err != nil {
		return nil, nil, nil
	}
	if result.UploadTotal != nil && *result.UploadTotal < 0 {
		result.UploadTotal = nil
	}
	if result.DownloadTotal != nil && *result.DownloadTotal < 0 {
		result.DownloadTotal = nil
	}
	var count *int
	if result.Connections != nil {
		c := len(result.Connections)
		count = &c
	}
	return result.UploadTotal, result.DownloadTotal, count
}

// Per-connection counters identify the app from Clash metadata. The first
// poll establishes baselines; the recorder counts only later deltas, so bytes
// transferred before polling starts are not attributed to an app.
func (r *Runtime) queryClashConnections(ctx context.Context, revision string) []connectionSample {
	endpoint, secret := r.clashAPIEndpoint(revision)
	if secret == "" || ctx == nil {
		return nil
	}
	ctx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, "GET", endpoint+"/connections", nil)
	if err != nil {
		return nil
	}
	req.Header.Set("Authorization", "Bearer "+secret)
	resp, err := loopbackClient.Do(req)
	if err != nil {
		return nil
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return nil
	}
	const maxResp = 1 << 20
	data, err := io.ReadAll(io.LimitReader(resp.Body, maxResp+1))
	if err != nil || len(data) > maxResp {
		return nil
	}
	var result struct {
		Connections []struct {
			ID       string `json:"id"`
			Upload   int64  `json:"upload"`
			Download int64  `json:"download"`
			Metadata struct {
				ProcessPath string `json:"processPath"`
				Process     string `json:"process"`
			} `json:"metadata"`
		} `json:"connections"`
	}
	if json.Unmarshal(data, &result) != nil {
		return nil
	}
	samples := make([]connectionSample, 0, len(result.Connections))
	for _, conn := range result.Connections {
		if conn.Upload < 0 || conn.Download < 0 || len(samples) >= 512 {
			continue
		}
		app := strings.TrimSpace(conn.Metadata.ProcessPath)
		if app == "" {
			app = strings.TrimSpace(conn.Metadata.Process)
		}
		samples = append(samples, connectionSample{id: conn.ID, app: app, tx: uint64(conn.Upload), rx: uint64(conn.Download)})
	}
	return samples
}

// @author 雾晚：填充本地遥测数据（无 HTTP）。
// Runtime.Status() 必须保持快速本地检查，不访问网络。
// Tx/Rx/connectionCount 由专用 dashboard 命令在 CLI 层显式获取，
// 不经过 Status()，避免守护循环/持锁逻辑被网络等待阻塞。
func (r *Runtime) fillTelemetry(s *State) {
	if !SameProcess(s.Core) {
		s.Telemetry = nil
		return
	}
	revision := s.RunningRevision
	t := &Telemetry{}
	// VmRSS：读取后再次验证身份
	t.VmRSSBytes = readVmRSS(s.Core.PID)
	if !SameProcess(s.Core) {
		s.Telemetry = nil
		return
	}
	// 运行时长：ready marker 时间，需验证 revision 一致
	t.UptimeSeconds = r.coreReadyDuration(s.Core, revision)
	// Tx/Rx/connectionCount: nil（未知），由 dashboard 命令单独采集
	// Status() 永不发起 HTTP，保持快速
	if t.VmRSSBytes > 0 || t.UptimeSeconds > 0 {
		s.Telemetry = t
	} else {
		s.Telemetry = nil
	}
}

// @author 雾晚：可注入的 Dashboard 状态采集，用于测试。
// readStatus: 读取状态；collect: 采集遥测；sameProc: 进程身份校验。
// 生产代码传入真实实现，测试传入模拟。
func dashboardStateInternal(
	readStatus func() State,
	collect func(snap State) *Telemetry,
	sameProc func(ProcessIdentity) bool,
) State {
	before := readStatus()
	if before.Phase != "connected" || !sameProc(before.Core) {
		return before
	}
	// 以 before 采集
	t := collect(before)

	// 无条件回读，严格验证
	after := readStatus()
	if after.Phase != before.Phase {
		after.Telemetry = nil
		after.Stats = nil
		return after
	}
	if after.Core.PID != before.Core.PID || after.Core.Start != before.Core.Start || after.Core.Executable != before.Core.Executable {
		after.Telemetry = nil
		after.Stats = nil
		return after
	}
	if after.RunningRevision != before.RunningRevision {
		after.Telemetry = nil
		after.Stats = nil
		return after
	}
	// ProfileID：热切换节点同 PID/revision 也必须识别
	if after.ProfileID != before.ProfileID {
		after.Telemetry = nil
		after.Stats = nil
		return after
	}
	if !sameProc(after.Core) {
		after.Telemetry = nil
		after.Stats = nil
		return after
	}
	// 一致：把采集赋给 after
	if t != nil {
		after.Telemetry = t
	}
	return after
}

// @author 雾晚：返回绑定同一快照的完整 Dashboard 状态。
// 生产代码调用可注入版本，传入真实实现。
func (r *Runtime) DashboardState() State {
	return dashboardStateInternal(
		r.Status,
		func(snap State) *Telemetry {
			t := &Telemetry{}
			t.VmRSSBytes = readVmRSS(snap.Core.PID)
			t.UptimeSeconds = r.coreReadyDuration(snap.Core, snap.RunningRevision)
			tx, rx, connCount := r.queryClashStats(snap.RunningRevision, snap.Core)
			t.TxBytes = tx
			t.RxBytes = rx
			t.ConnectionCount = connCount
			if t.VmRSSBytes <= 0 && t.UptimeSeconds <= 0 && tx == nil && rx == nil && connCount == nil {
				return nil
			}
			return t
		},
		SameProcess,
	)
}

// @author 雾晚：DashboardTelemetry 仅为兼容保留，调用完整 DashboardState。
// 不另读自己的快照，避免代次混合。
func (r *Runtime) DashboardTelemetry() *Telemetry {
	s := r.DashboardState()
	return s.Telemetry
}

func (r *Runtime) Status() State {
	s := State{SchemaVersion: Version, Phase: "stopped"}
	_ = readJSON(r.path("state.json"), &s, 1<<20)
	s.ConfigProtocol = ConfigProtocolVersion
	s.ModuleVersionCode = 0
	if code, ok := moduleVersionCode(r.ModuleDir); ok {
		s.ModuleVersionCode = code
	}
	// 每次状态读取都重算实际生效的自启设置：state.json 里的旧值不得冒充当前值。
	// 无法确定时（配置损坏/不可读）MUST 报未知 + 错误码，不能退回快照值假装生效。
	autoStart, autoStartSource, autoStartErr := r.EffectiveAutoStart()
	if autoStartErr != nil {
		s.AutoStart = nil
		s.AutoStartSource = ""
		s.AutoStartError = autoStartErr.Error()
	} else {
		s.AutoStart = &autoStart
		s.AutoStartSource = autoStartSource
		s.AutoStartError = ""
	}
	rev, err := r.CurrentRevision()
	if err != nil {
		s.Error = "current_invalid"
	}
	s.Revision = rev
	if !r.Enabled() {
		s.Phase = "disabled"
	}
	if !SameProcess(s.Supervisor) {
		// Do not show stale connected/failed status as this process's success.
		if SameProcess(s.Core) {
			s.Phase = "cleanup_required"
			s.Error = "supervisor_missing"
		} else if s.Phase != "disabled" && s.Phase != "failed" {
			s.Phase = "stopped"
		}
	} else if s.Phase == "suspended" {
		s.Stats = nil
		s.Telemetry = nil
		s.Health = ""
	} else if s.Phase == "connected" {
		if !SameProcess(s.Core) {
			s.Phase = "failed"
			s.Error = "core_exited"
		} else if _, e := os.Stat(r.path("runtime", "ready")); e != nil {
			s.Phase = "starting"
		}
	}
	if s.Phase != "connected" {
		s.Stats = nil
		s.Telemetry = nil
		s.Health = ""
	} else {
		// @author 雾晚：已连接时填充遥测，进程身份已校验
		r.fillTelemetry(&s)
	}
	selection, selectionError := r.installSelection()
	s.GuardRetained = r.hasRetainedGuardMarker()
	s.InstallData = selection
	if selectionError != nil {
		s.Error = "install_data_selection_invalid"
	} else if selection != nil {
		s.Error = "install_data_update_pending"
	}
	return s
}
func (r *Runtime) Enabled() bool {
	if _, e := os.Stat(filepath.Join(r.ModuleDir, "module.prop")); e != nil {
		return false
	}
	for _, flag := range []string{"disable", "remove"} {
		if _, e := os.Stat(filepath.Join(r.ModuleDir, flag)); e == nil {
			return false
		}
	}
	return true
}
func (r *Runtime) withLock(fn func() error) error {
	return r.withDataLock(func() error {
		if _, e := os.Lstat(r.path("install-data.json")); e == nil {
			return errors.New("install_data_update_pending")
		} else if !os.IsNotExist(e) {
			return e
		}
		if _, e := os.Lstat(r.path("data-reset.json")); e == nil {
			return errors.New("data_update_pending")
		} else if !os.IsNotExist(e) {
			return e
		}
		return fn()
	})
}
func (r *Runtime) withDataLock(fn func() error) error {
	if e := r.init(); e != nil {
		return e
	}
	unlock, e := fileLock(r.path("control.lock"))
	if e != nil {
		return e
	}
	defer unlock()
	return fn()
}
func (r *Runtime) Apply(ctx context.Context, s Snapshot) (State, error) {
	var out State
	e := r.withLock(func() error {
		old, current, e := r.Current()
		if e != nil {
			return e
		}
		if s.ExpectedRevision != old {
			return errors.New("revision_conflict")
		}
		if e = ctx.Err(); e != nil {
			return e
		}
		if e = CheckSnapshot(s); e != nil {
			return e
		}
		// ExpectedRevision guards concurrency; it is not configuration content.
		// Compare bytes directly rather than marshal two potentially large snapshots.
		if old != "" && identicalSnapshotContent(current, s) {
			if e = ctx.Err(); e != nil {
				return e
			}
			out = r.Status()
			return nil
		}
		rev, e := r.Stage(ctx, s)
		if e != nil {
			return e
		}
		if e = ctx.Err(); e != nil {
			return e
		}
		if old != "" {
			if e = AtomicWrite(r.path("previous"), []byte(old), 0600); e != nil {
				return e
			}
		}
		active := SameProcess(r.Status().Supervisor)
		if active {
			if e = r.stop(ctx); e != nil {
				return e
			}
		}
		if e = AtomicWrite(r.path("current"), []byte(rev), 0600); e != nil {
			if active {
				_ = r.start(context.Background())
			}
			return e
		}
		if active {
			if e = r.start(ctx); e != nil {
				// Cleanup uncertainty requires explicit recovery; automatic stop would
				// acknowledge the failure and permit an unsafe rollback restart.
				if isCleanupStateError(e.Error()) {
					return errors.New(e.Error())
				}
				if isCleanupStateError(r.Status().Error) {
					return errors.New(r.Status().Error)
				}
				// Fully tear down a rejected generation before restoring the last working one.
				if clean := r.stop(context.Background()); clean != nil {
					return errors.New("rollback_cleanup_failed")
				}
				if old != "" {
					if err := AtomicWrite(r.path("current"), []byte(old), 0600); err != nil {
						return err
					}
					if err := r.start(context.Background()); err != nil {
						return errors.New("rollback_start_failed")
					}
				}
				return errors.New("new_core_failed_rolled_back")
			}
		}
		if e = r.releaseRetainedRouteGuard(ctx); e != nil {
			return e
		}
		out = r.Status()
		r.recordEvent("config_applied")
		r.pruneGenerations()
		return nil
	})
	return out, e
}
func (r *Runtime) Start(ctx context.Context) error {
	return r.withLock(func() error {
		if e := r.start(ctx); e != nil {
			return e
		}
		return r.releaseRetainedRouteGuard(ctx)
	})
}
func (r *Runtime) Stop(ctx context.Context) error {
	return r.withLock(func() error {
		if e := r.stop(ctx); e != nil {
			return e
		}
		return r.releaseRetainedRouteGuard(ctx)
	})
}
func (r *Runtime) Resume(ctx context.Context) error {
	return r.withLock(func() error {
		s := r.Status()
		if !SameProcess(s.Supervisor) {
			if s.Phase == "connected" {
				return nil
			}
			return errors.New("module_not_suspended")
		}
		if s.Phase != "suspended" {
			if s.Phase == "connected" {
				return nil
			}
			return errors.New("module_not_suspended")
		}
		fp := NetworkFingerprint(r.physicalObservation())
		if len(fp) > 128 {
			return errors.New("network_fingerprint_invalid")
		}
		if err := AtomicWrite(r.path("runtime", suppressionFile), []byte(fp), 0600); err != nil {
			return err
		}
		return AtomicWrite(r.path("runtime", "resume"), []byte(fp), 0600)
	})
}
func (r *Runtime) start(ctx context.Context) error {
	if _, err := os.Lstat(r.path("runtime", "cleanup.json")); !os.IsNotExist(err) {
		return errors.New("cleanup_required")
	}
	if _, e := os.Lstat(r.path("install-data.json")); e == nil {
		return errors.New("install_data_update_pending")
	} else if !os.IsNotExist(e) {
		return e
	}
	if e := ctx.Err(); e != nil {
		return e
	}
	if !r.Enabled() {
		return errors.New("module_disabled_or_missing")
	}
	s := r.Status()
	if SameProcess(s.Supervisor) {
		if s.Phase == "connected" {
			return nil
		}
		return errors.New("module_busy")
	}
	if SameProcess(s.Core) {
		return errors.New("cleanup_required")
	}
	if isCleanupStateError(s.Error) {
		return errors.New(s.Error)
	}
	rev, _, e := r.Current()
	if e != nil {
		return e
	}
	if rev == "" {
		return errors.New("config_missing")
	}
	if e = r.Validate(ctx, r.path("generations", rev, "run", "config.json"), r.path("generations", rev, "assets")); e != nil {
		return e
	}
	_ = os.Remove(r.path("runtime", "stop"))
	_ = os.Remove(r.path("runtime", "ready"))
	if e = jsonWrite(r.path("state.json"), State{SchemaVersion: Version, Phase: "starting", RunningRevision: rev}); e != nil {
		return e
	}
	cmd := exec.Command(filepath.Join(r.ModuleDir, "bin", "wanboxctl"), "__internal", "supervise")
	detach(cmd)
	cmd.Stdin = nil
	cmd.Stdout = io.Discard
	cmd.Stderr = io.Discard
	if e = cmd.Start(); e != nil {
		return errors.New("supervisor_start_failed")
	}
	// Reap without tying the new session's lifetime to this short CLI invocation.
	go cmd.Wait()
	until := time.NewTimer(270 * time.Second)
	defer until.Stop()
	ticker := time.NewTicker(200 * time.Millisecond)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-until.C:
			return errors.New("startup_timeout")
		case <-ticker.C:
			state := r.Status()
			if startupConfirmed(state, rev) {
				if state.Phase == "connected" {
					r.recordEvent("core_started")
				}
				return nil
			}
			if state.RunningRevision == rev && state.Phase == "failed" && !SameProcess(state.Supervisor) {
				// Preserve the supervisor's safe diagnostic instead of making a
				// cgroup/Root-profile restriction look like a protocol failure.
				if regexp.MustCompile(`^[a-z_]{1,80}$`).MatchString(state.Error) && state.Error != "" {
					return errors.New(state.Error)
				}
				return errors.New("core_start_failed")
			}
		}
	}
}
func (r *Runtime) stop(ctx context.Context) error {
	_ = os.Remove(r.path("runtime", "resume"))
	s := r.Status()

	if !SameProcess(s.Supervisor) && !SameProcess(s.Core) {
		return r.finishStop(ctx, s)
	}
	if e := AtomicWrite(r.path("runtime", "stop"), []byte("stop"), 0600); e != nil {
		return e
	}
	// The identity is rechecked at signal delivery: never kill a reused PID.
	if SameProcess(s.Supervisor) {
		if e := terminate(s.Supervisor); e != nil {
			return e
		}
	}
	if !SameProcess(s.Supervisor) && SameProcess(s.Core) {
		if e := terminate(s.Core); e != nil {
			return e
		}
	}
	timer := time.NewTimer(25 * time.Second)
	defer timer.Stop()
	tick := time.NewTicker(100 * time.Millisecond)
	defer tick.Stop()
	for {
		if !SameProcess(s.Supervisor) && !SameProcess(s.Core) {
			_ = os.Remove(r.path("runtime", "ready"))
			r.recordEvent("core_stopped")
			return r.finishStop(ctx, r.Status())
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-timer.C:
			return errors.New("cleanup_timeout_no_restart")
		case <-tick.C:
		}
	}
}
func (r *Runtime) Restart(ctx context.Context) error {
	return r.withLock(func() error {
		if e := r.stop(ctx); e != nil {
			return e
		}
		if e := r.start(ctx); e != nil {
			return e
		}
		return r.releaseRetainedRouteGuard(ctx)
	})
}

// Rollback restores the separately retained validated generation, including
// recovery from a corrupt current pointer; it never deletes App/database data.
// @author 雾晚
func (r *Runtime) Rollback(ctx context.Context) error {
	return r.withLock(func() error {
		raw, e := os.ReadFile(r.path("previous"))
		if e != nil {
			return errors.New("rollback_missing")
		}
		previous := strings.TrimSpace(string(raw))
		if !revisionName.MatchString(previous) {
			return errors.New("rollback_invalid")
		}
		var snapshot Snapshot
		if e = readJSON(r.path("generations", previous, "snapshot.json"), &snapshot, MaxSnapshotBytes); e != nil {
			return errors.New("rollback_invalid")
		}
		if e = CheckSnapshot(snapshot); e != nil {
			return e
		}
		if e = r.Validate(ctx, r.path("generations", previous, "run", "config.json"), r.path("generations", previous, "assets")); e != nil {
			return e
		}
		active := SameProcess(r.Status().Supervisor) || SameProcess(r.Status().Core)
		if active {
			if e = r.stop(ctx); e != nil {
				return e
			}
		}
		if e = AtomicWrite(r.path("current"), []byte(previous), 0600); e != nil {
			return e
		}
		if active {
			if e = r.start(ctx); e != nil {
				return e
			}
		}
		if e = r.releaseRetainedRouteGuard(ctx); e != nil {
			return e
		}
		r.recordEvent("config_rolled_back")
		return nil
	})
}
func (r *Runtime) SetAutoStart(enabled bool) error {
	return r.withLock(func() error {
		// 用户显式下发的值就是新的覆盖项：原子写入，进程中断不会留下半个文件。
		// 若之前的 boot.json 已损坏，这一步同时就是修复路径（该文件只存这一个布尔，
		// 没有可恢复信息会被丢弃）；日志里留一条事件，便于回看“配置被重写”。
		if _, _, e := r.EffectiveAutoStart(); e != nil &&
			(e.Error() == BootSettingsInvalid || e.Error() == BootSettingsUnreadable) {
			r.recordEvent("boot_settings_rewritten")
		}
		return jsonWrite(r.path("boot.json"), struct {
			AutoStart bool `json:"autoStart"`
		}{enabled})
	})
}

// 开机自启设置的证据来源与稳定错误码。@author 雾晚
const (
	// AutoStartSourceBoot：boot.json 覆盖项存在且可解析，模块按它自启。
	AutoStartSourceBoot = "boot"
	// AutoStartSourceSnapshot：没有覆盖项，模块按最近一次快照的 autoStart 自启。
	AutoStartSourceSnapshot = "snapshot"

	// BootSettingsInvalid：boot.json 格式损坏、字段无效或缺少字段。
	BootSettingsInvalid = "boot_settings_invalid"
	// BootSettingsUnreadable：boot.json 存在但读不出来（权限、I/O、是目录）。
	BootSettingsUnreadable = "boot_settings_unreadable"
)

// bootSettingsLimit 是 boot.json 的读取上限：一个布尔文档不该超过 4 KiB。
const bootSettingsLimit = 4096

// EffectiveAutoStart 返回持久化的开机自启设置及来源（没有 generation 时不会启动核心）。
// 错误非空时设置无法确定（配置损坏/不可读/当前配置损坏），调用方 MUST
// 如实报未知，不得退回快照值冒充生效值。
func (r *Runtime) EffectiveAutoStart() (bool, string, error) {
	_, snapshot, err := r.Current()
	if err != nil {
		return false, "", errors.New("current_invalid")
	}
	return r.bootSettingsFor(snapshot)
}

// bootSettingsFor 是 EffectiveAutoStart 的快照版本（Boot 已经读过快照，避免二次读取）。
// 三种情况必须分开，不能一律当成开或关：
//   - boot.json 不存在：没有覆盖项，回落到快照值（source=snapshot）；
//   - 存在但格式损坏 / 缺字段 / 字段类型不对：boot_settings_invalid；
//   - 存在但读不出来（权限、I/O、是个目录）：boot_settings_unreadable。
func (r *Runtime) bootSettingsFor(snapshot Snapshot) (value bool, source string, err error) {
	var document struct {
		AutoStart *bool `json:"autoStart"`
	}
	readErr := readJSON(r.path("boot.json"), &document, bootSettingsLimit)
	switch {
	case readErr == nil && document.AutoStart != nil:
		return *document.AutoStart, AutoStartSourceBoot, nil
	case readErr == nil:
		// 合法 JSON 却没有 autoStart 字段：字段无效，不能当成 false。
		return false, "", errors.New(BootSettingsInvalid)
	case os.IsNotExist(readErr):
		return snapshot.AutoStart, AutoStartSourceSnapshot, nil
	case isCorruptBootSettings(readErr):
		return false, "", errors.New(BootSettingsInvalid)
	default:
		return false, "", errors.New(BootSettingsUnreadable)
	}
}

// isCorruptBootSettings 区分“内容坏了”与“读不出来”：前者是格式/字段问题，
// 后者是权限或 I/O 问题，两者的处理与提示不同。
func isCorruptBootSettings(err error) bool {
	var syntaxErr *json.SyntaxError
	var typeErr *json.UnmarshalTypeError
	return errors.As(err, &syntaxErr) || errors.As(err, &typeErr) ||
		errors.Is(err, io.ErrUnexpectedEOF) || err.Error() == "input_too_large"
}
func (r *Runtime) Boot(ctx context.Context, bootReady func() bool) error {
	timer := time.NewTimer(3 * time.Minute)
	defer timer.Stop()
	ticker := time.NewTicker(2 * time.Second)
	defer ticker.Stop()
	for !bootReady() {
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-timer.C:
			return errors.New("boot_timeout")
		case <-ticker.C:
		}
	}
	r.scheduleGoogleFirewallRepair(r.ModuleDir, time.Minute)
	if e := r.consumeBootInstallChoice(); e != nil {
		return e
	}
	return r.withLock(func() error {
		if !r.Enabled() {
			return nil
		}
		_, snapshot, e := r.Current()
		if e != nil {
			return e
		}
		if snapshot.SchemaVersion == 0 {
			return nil
		}
		autoStart, _, settingsErr := r.bootSettingsFor(snapshot)
		if settingsErr != nil {
			// 配置损坏/读不出来：fail-closed。不猜测、不自启、不覆盖用户文件；
			// 错误码会回到 App，状态查询同时报未知，两边口径一致。
			return settingsErr
		}
		if !autoStart {
			return nil
		}
		return r.start(ctx)
	})
}

// Errors are stable codes; never serialize raw core/plugin stderr or configurations.
func Response(w io.Writer, state State, err error) {
	payload := struct {
		SchemaVersion int    `json:"schemaVersion"`
		OK            bool   `json:"ok"`
		State         State  `json:"state"`
		Error         string `json:"error,omitempty"`
	}{Version, err == nil, state, ""}
	if err != nil {
		payload.Error = err.Error()
		if !regexp.MustCompile(`^[a-z_]{1,80}$`).MatchString(payload.Error) {
			payload.Error = "module_operation_failed"
		}
	}
	_ = json.NewEncoder(w).Encode(payload)
}

// CommandResponse renders the exact bytes the wanboxctl CLI prints for a
// read-only command: dashboard binds the full dashboard snapshot, logs adds
// the event tail to the plain status, everything else is the plain status.
// The CLI's final render and the loopback channel (channel.go) both go
// through here so their bytes can never drift apart.
func (r *Runtime) CommandResponse(command string, err error) []byte {
	var state State
	if command == "dashboard" {
		state = r.DashboardState()
	} else {
		state = r.Status()
	}
	if command == "logs" {
		state.Events = r.Events()
	}
	var buf bytes.Buffer
	Response(&buf, state, err)
	return buf.Bytes()
}
func (r *Runtime) ValidateSnapshot(ctx context.Context, s Snapshot) error {
	return r.withLock(func() error {
		_, e := r.Stage(ctx, s)
		if e == nil {
			r.pruneGenerations()
		}
		return e
	})
}

// @author 雾晚: retain current/previous/running snapshots; never delete active resources.
func (r *Runtime) pruneGenerations() {
	current, e := r.CurrentRevision()
	if e != nil {
		return
	}
	state := r.Status()
	keep := map[string]bool{current: true, state.RunningRevision: true}
	previous, e := os.ReadFile(r.path("previous"))
	if e == nil {
		keep[strings.TrimSpace(string(previous))] = true
	}
	entries, e := os.ReadDir(r.path("generations"))
	if e != nil {
		return
	}
	for _, entry := range entries {
		if entry.IsDir() && revisionName.MatchString(entry.Name()) && !keep[entry.Name()] {
			_ = os.RemoveAll(r.path("generations", entry.Name()))
		}
	}
}
func isCleanupStateError(code string) bool {
	return code == "cleanup_required" || code == "cleanup_unrecoverable"
}

func (r *Runtime) String() string { return fmt.Sprintf("wanbox module protocol %d", Version) }

// Retry only identities retained by our generation; never enumerate or signal
// unrelated processes. The private record also blocks a duplicate start.
func (r *Runtime) finishStop(ctx context.Context, s State) error {
	var helpers []ProcessIdentity
	err := readJSON(r.path("runtime", "cleanup.json"), &helpers, 64<<10)
	if err != nil && !os.IsNotExist(err) {
		return errors.New("cleanup_required")
	}
	if err == nil {
		for _, helper := range helpers {
			_ = terminate(helper)
		}
		deadline := time.Now().Add(4 * time.Second)
		for {
			alive := false
			for _, helper := range helpers {
				if SameProcess(helper) {
					alive = true
					_ = forceTerminate(helper)
				}
			}
			if !alive {
				break
			}
			if time.Now().After(deadline) {
				return errors.New("cleanup_required")
			}
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-time.After(50 * time.Millisecond):
			}
		}
		if err := os.Remove(r.path("runtime", "cleanup.json")); err != nil {
			return errors.New("cleanup_required")
		}
	}
	if s.Error == "cleanup_required" {
		s.Phase, s.Error = "stopped", ""
		s.Core, s.Supervisor = ProcessIdentity{}, ProcessIdentity{}
		return jsonWrite(r.path("state.json"), s)
	}
	return nil
}

// startupConfirmed accepts suspension only for this requested generation.
func startupConfirmed(state State, revision string) bool {
	return state.RunningRevision == revision && (state.Phase == "connected" || state.Phase == "suspended")
}
