// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"context"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"errors"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strconv"
	"strings"
	"time"
)

type PackageFile struct {
	Size   int64  `json:"size"`
	SHA256 string `json:"sha256"`
}
type PackageManifest struct {
	SchemaVersion int  `json:"schemaVersion"`
	WithManager   bool `json:"withManager"`
	// ModuleVersionCode 必须等于包内 module.prop 的 versionCode；ConfigProtocol 必须等于
	// 本模块的 ConfigProtocolVersion。缺字段（旧打包器产物）一律 fail-closed。
	ModuleVersionCode int                    `json:"moduleVersionCode"`
	ConfigProtocol    int                    `json:"configProtocol"`
	Files             map[string]PackageFile `json:"files"`
	// Build 是 pack.py 写入的构建来源（复审 #2，见 rootmodule/build_provenance.py）：内核 tag 与 pin、
	// 兼容补丁 SHA-256、sing-box 本地替换来源与源树哈希、各二进制的 Go 工具链与 VCS 信息。
	// 存在时必须格式完整；缺失时接受（旧打包器产物 / 热更新兼容窗口），由发布侧 bundle_manager.py 强制。
	Build *PackageBuild `json:"build,omitempty"`
}

type PackageBuild struct {
	SingBoxVersion      string `json:"singBoxVersion"`
	SingBoxPinnedCommit string `json:"singBoxPinnedCommit"`
	CompatPatch         struct {
		Name   string `json:"name"`
		SHA256 string `json:"sha256"`
	} `json:"compatPatch"`
	SingBoxSource struct {
		Replace    string  `json:"replace"`
		TreeSHA256 *string `json:"treeSha256"`
		Head       *string `json:"head"`
	} `json:"singBoxSource"`
	Binaries map[string]PackageBinaryBuild `json:"binaries"`
}

type PackageBinaryBuild struct {
	Available   bool   `json:"available"`
	Go          string `json:"go,omitempty"`
	VCSRevision string `json:"vcsRevision,omitempty"`
	VCSModified *bool  `json:"vcsModified,omitempty"`
	SingBoxDep  string `json:"singBoxDep,omitempty"`
}

var (
	buildKernelVersion = regexp.MustCompile(`^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$`)
	buildCommit        = regexp.MustCompile(`^[0-9a-f]{40}$`)
	buildPatchName     = regexp.MustCompile(`^[A-Za-z0-9._-]{1,128}\.patch$`)
)

func (b *PackageBuild) valid() bool {
	if !buildKernelVersion.MatchString(b.SingBoxVersion) || !buildCommit.MatchString(b.SingBoxPinnedCommit) ||
		!buildPatchName.MatchString(b.CompatPatch.Name) || !revisionName.MatchString(b.CompatPatch.SHA256) ||
		b.SingBoxSource.Replace == "" || len(b.SingBoxSource.Replace) > 256 {
		return false
	}
	if t := b.SingBoxSource.TreeSHA256; t != nil && !revisionName.MatchString(*t) {
		return false
	}
	if len(b.Binaries) != 2 {
		return false
	}
	for _, name := range []string{"bin/rootbox", "bin/wanboxctl"} {
		bin, ok := b.Binaries[name]
		if !ok || (bin.Available && (bin.Go == "" || len(bin.Go) > 64)) {
			return false
		}
	}
	return true
}

var packageFiles = map[string]bool{
	"module.prop": true, "customize.sh": true, "installer-options.sh": true, "service.sh": true, "uninstall.sh": true,
	"README.md": true, "example.snapshot.json": true, "LICENSE": true, "LIBCORE-LICENSE": true,
	"bin/rootbox": true, "bin/wanboxctl": true, "manager.apk": true,
	"webroot/index.html": true, "webroot/app.mjs": true, "webroot/controller.mjs": true, "webroot/style.css": true,
}
var packageWebUIFiles = []string{"webroot/index.html", "webroot/app.mjs", "webroot/controller.mjs", "webroot/style.css"}

func packageManifest(dir string) (PackageManifest, error) {
	var m PackageManifest
	if e := readJSON(filepath.Join(dir, "package-manifest.json"), &m, 64<<10); e != nil || m.SchemaVersion != 1 || len(m.Files) > len(packageFiles) {
		return m, errors.New("package_manifest_invalid")
	}
	for _, name := range []string{"module.prop", "service.sh", "uninstall.sh", "bin/rootbox", "bin/wanboxctl", "LICENSE", "LIBCORE-LICENSE"} {
		if _, ok := m.Files[name]; !ok {
			return m, errors.New("package_file_missing")
		}
	}
	webUIFiles := 0
	for _, name := range packageWebUIFiles {
		if _, ok := m.Files[name]; ok {
			webUIFiles++
		}
	}
	if webUIFiles != 0 && webUIFiles != len(packageWebUIFiles) {
		return m, errors.New("package_webui_incomplete")
	}
	if m.ConfigProtocol == 0 || m.ModuleVersionCode <= 0 {
		return m, errors.New("package_bundle_metadata_missing")
	}
	if m.ConfigProtocol != ConfigProtocolVersion {
		return m, errors.New("module_bundle_mismatch")
	}
	if code, ok := moduleVersionCode(dir); !ok || code != m.ModuleVersionCode {
		return m, errors.New("package_version_mismatch")
	}
	if m.Build != nil && !m.Build.valid() {
		return m, errors.New("package_build_metadata_invalid")
	}
	_, hasAPK := m.Files["manager.apk"]
	if hasAPK != m.WithManager {
		return m, errors.New("package_manifest_invalid")
	}
	var total int64
	for name, file := range m.Files {
		if !packageFiles[name] || file.Size <= 0 || file.Size > 128<<20 || !revisionName.MatchString(file.SHA256) {
			return m, errors.New("package_manifest_invalid")
		}
		total += file.Size
		if total > 256<<20 {
			return m, errors.New("package_too_large")
		}
	}
	return m, nil
}
func verifyPackageFile(dir, name string, want PackageFile, destination string) error {
	for parent := filepath.Dir(filepath.Join(dir, name)); parent != filepath.Clean(dir); parent = filepath.Dir(parent) {
		info, e := os.Lstat(parent)
		if e != nil || !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
			return errors.New("unsafe_directory")
		}
	}
	path := filepath.Join(dir, name)
	info, e := os.Lstat(path)
	if e != nil || !info.Mode().IsRegular() || info.Size() != want.Size {
		return errors.New("package_file_invalid")
	}
	input, e := os.Open(path)
	if e != nil {
		return e
	}
	defer input.Close()
	hash := sha256.New()
	var output *os.File
	writer := io.Writer(hash)
	if destination != "" {
		if e = privateDirectory(filepath.Dir(destination)); e != nil {
			return e
		}
		mode := os.FileMode(0600)
		if strings.HasPrefix(name, "bin/") || strings.HasSuffix(name, ".sh") {
			mode = 0700
		} else if strings.HasPrefix(name, "webroot/") {
			mode = 0644
			if e = os.Chmod(filepath.Dir(destination), 0755); e != nil {
				return e
			}
		}
		output, e = os.OpenFile(destination, os.O_CREATE|os.O_EXCL|os.O_WRONLY, mode)
		if e != nil {
			return e
		}
		defer output.Close()
		writer = io.MultiWriter(hash, output)
	}
	count, e := io.Copy(writer, io.LimitReader(input, want.Size+1))
	if e != nil || count != want.Size || hex.EncodeToString(hash.Sum(nil)) != want.SHA256 {
		return errors.New("package_checksum_failed")
	}
	if output != nil {
		return output.Sync()
	}
	return nil
}
func checkPackageELF(path string) error {
	f, e := os.Open(path)
	if e != nil {
		return e
	}
	defer f.Close()
	header := make([]byte, 64)
	if _, e = io.ReadFull(f, header); e != nil || string(header[:6]) != "\x7fELF\x02\x01" || binary.LittleEndian.Uint16(header[16:18]) != 3 || binary.LittleEndian.Uint16(header[18:20]) != 183 {
		return errors.New("package_abi_invalid")
	}
	return nil
}

// Activate copies a verified manager staging package and atomically switches code.
// Persistent snapshots are untouched; an active core is drained and restarted.
// Target is supplied ONLY by the fixed CLI installer branch, never App input.
// @author 雾晚
func (r *Runtime) Activate(ctx context.Context, target string) error {
	return r.activate(ctx, target, false)
}

func (r *Runtime) activate(ctx context.Context, target string, managerFinished bool) error {
	return r.activateMode(ctx, target, managerFinished, "preserve")
}

func (r *Runtime) activateMode(ctx context.Context, target string, managerFinished bool, mode string) error {
	if !validInstallMode(mode) {
		return errors.New("arguments_invalid")
	}
	err := r.withInstallLock(mode, func(pending *InstallDataSelection) error {
		if pending != nil {
			mode = pending.Mode
		}
		if filepath.Clean(target) == filepath.Clean(r.ModuleDir) {
			return errors.New("install_requires_staging")
		}
		manifest, e := packageManifest(r.ModuleDir)
		if e != nil {
			return e
		}
		choice, e := r.readInstallChoice()
		if e != nil {
			return e
		}
		if choice != nil && choice.Mode != mode {
			return errors.New("install_choice_changed")
		}
		parent := filepath.Dir(target)
		// Do not chmod the manager's global modules directory.
		info, e := os.Lstat(parent)
		if e != nil || !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
			return errors.New("unsafe_directory")
		}
		if info, e := os.Lstat(target); e == nil {
			if !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
				return errors.New("unsafe_directory")
			}
		} else if !os.IsNotExist(e) {
			return e
		}
		stage, e := os.MkdirTemp(parent, ".wanbox-install-")
		if e != nil {
			return e
		}
		defer os.RemoveAll(stage)
		hasWebUI := false
		for name, file := range manifest.Files {
			if strings.HasPrefix(name, "webroot/") {
				hasWebUI = true
			}
			// Magisk removes these two install-only files after customize returns.
			// ScheduleInstall verified them beforehand. Runtime binaries/config are
			// always required and hash checked; no general missing-file fallback.
			if managerFinished && (name == "customize.sh" || name == "README.md") {
				if _, err := os.Lstat(filepath.Join(r.ModuleDir, name)); os.IsNotExist(err) {
					delete(manifest.Files, name)
					continue
				}
			}
			if e = verifyPackageFile(r.ModuleDir, name, file, filepath.Join(stage, name)); e != nil {
				return e
			}
		}
		if hasWebUI {
			if e = os.Chmod(stage, 0755); e != nil {
				return e
			}
		}
		if e = jsonWrite(filepath.Join(stage, "package-manifest.json"), manifest); e != nil {
			return e
		}
		prop, e := os.ReadFile(filepath.Join(stage, "module.prop"))
		if e != nil || !strings.Contains("\n"+string(prop), "\nid=wanbox\n") {
			return errors.New("package_identity_invalid")
		}
		for _, name := range []string{"rootbox", "wanboxctl"} {
			if e = checkPackageELF(filepath.Join(stage, "bin", name)); e != nil {
				return e
			}
		}
		for _, dir := range []string{filepath.Join(stage, "bin"), stage} {
			if e = syncDir(dir); e != nil {
				return e
			}
		}
		old := New(r.Root, target)
		_, snapshot, e := old.Current()
		if e != nil {
			return e
		}
		if snapshot.SchemaVersion != 0 && mode == "preserve" {
			check := New(r.Root, stage)
			// Recreate a private validation generation: do not modify a running one's resources.
			if r.installValidate != nil {
				check.Validate = r.installValidate
			}
			if _, e = check.Stage(ctx, snapshot); e != nil {
				return e
			}
		}
		if e = ctx.Err(); e != nil {
			return e
		}
		if _, e = os.Stat(filepath.Join(target, "remove")); e == nil {
			return errors.New("module_removing")
		}
		disabled := false
		if _, e = os.Stat(filepath.Join(target, "disable")); e == nil {
			disabled = true
			if e = AtomicWrite(filepath.Join(stage, "disable"), nil, 0600); e != nil {
				return e
			}
		}
		wasRunning := SameProcess(old.Status().Supervisor) || SameProcess(old.Status().Core)
		if r.installRunning != nil {
			wasRunning = r.installRunning()
		}
		start := old.start
		if r.installStart != nil {
			start = r.installStart
		}
		stop := old.stop
		if r.installStop != nil {
			stop = r.installStop
		}
		// Transient fail-closed guard (v3.0.15): cover the switch gap with a
		// blackhole rule before the old core stops, so no packet can leak onto
		// the physical route while neither core owns the TUN. Released only
		// once a core (new, or the rolled-back old one) is running again; if
		// rollback cannot restart anything the guard stays on (fail-closed).
		needGuard := wasRunning && !disabled && mode == "preserve"
		guardOn := false
		releaseGuard := func() {
			if !guardOn {
				return
			}
			guardOn = false
			if e := r.routeGuard(context.Background(), false); e != nil {
				r.recordEvent("module_hot_update_guard_release_failed")
				r.retainRouteGuard()
			} else {
				_ = os.Remove(r.path("runtime", guardRetainedMarker))
				_ = os.Remove(r.path(guardRetainedFallbackMarker))
			}
		}
		if needGuard {
			// Fail-closed: a guard that cannot be installed aborts the
			// switch before the old core stops (CONTRIBUTING §1.3).
			if e := r.routeGuard(ctx, true); e != nil {
				return errors.New("hot_update_guard_failed")
			}
			guardOn = true
		}
		backup, e := os.MkdirTemp(parent, ".wanbox-previous-")
		if e != nil {
			releaseGuard()
			return e
		}
		if e = os.Remove(backup); e != nil {
			releaseGuard()
			return e
		}
		if e = stop(ctx); e != nil {
			// The old core may not have stopped cleanly: keep the blackhole
			// guard on so a failed switch never leaks onto the physical route.
			r.retainRouteGuard()
			return e
		}
		hadOld := false
		if _, e = os.Stat(target); e == nil {
			if e = os.Rename(target, backup); e != nil {
				if wasRunning {
					if start(context.Background()) != nil {
						r.retainRouteGuard()
						return errors.New("module_replace_restart_failed")
					}
				}
				releaseGuard()
				return errors.New("module_replace_failed")
			}
			hadOld = true
		}
		retainIfGuardOn := func() {
			if guardOn {
				r.retainRouteGuard()
			}
		}
		rollback := func() error {
			if e = stop(context.Background()); e != nil {
				retainIfGuardOn()
				return errors.New("install_rollback_cleanup_failed")
			}
			if e = os.RemoveAll(target); e != nil {
				retainIfGuardOn()
				return errors.New("install_rollback_failed")
			}
			if hadOld {
				if e = os.Rename(backup, target); e != nil {
					retainIfGuardOn()
					return errors.New("install_rollback_failed")
				}
			}
			if wasRunning && hadOld {
				if e = start(context.Background()); e != nil {
					// Nothing is running: keep the blackhole guard on so the
					// device stays fail-closed instead of leaking direct.
					retainIfGuardOn()
					return errors.New("install_rollback_start_failed")
				}
			}
			releaseGuard()
			return errors.New("module_update_failed_rolled_back")
		}
		if e = os.Rename(stage, target); e != nil {
			if hadOld {
				if restore := os.Rename(backup, target); restore != nil {
					retainIfGuardOn()
					return errors.New("install_rollback_failed")
				}
			}
			if wasRunning && hadOld {
				if start(context.Background()) != nil {
					r.retainRouteGuard()
					return errors.New("module_replace_restart_failed")
				}
			}
			releaseGuard()
			return errors.New("module_replace_failed")
		}
		if e = syncDir(parent); e != nil {
			return rollback()
		}
		if mode != "preserve" {
			if pending != nil {
				e = r.queueInstallSelectionID(pending.Mode, pending.ID)
			} else if choice != nil {
				e = r.queueInstallSelectionID(mode, choice.ID)
			} else {
				e = r.queueInstallSelection(mode)
			}
			if e != nil {
				return rollback()
			}
		}
		if wasRunning && !disabled && mode == "preserve" {
			if e = start(ctx); e != nil {
				return rollback()
			}
			// Canary window (v3.0.15): the backup still exists here. If the
			// new core dies or its controller never answers within the
			// window, roll back instead of committing a broken update.
			if hadOld && !r.runCanary(ctx, target) {
				r.recordEvent("module_update_canary_failed_rolled_back")
				return rollback()
			}
			releaseGuard()
			// Broadcast only on a live commit: the new core started and
			// passed its canary, so the App may jump its version display.
			if code, ok := moduleVersionCode(target); ok {
				r.recordEvent("module_hot_update_committed:" + strconv.Itoa(code))
			}
		}
		if hadOld {
			// The switch is committed: the installed code IS the update,
			// so drop the manager's pending-update flag unconditionally.
			clearUpdateMarker(target)
			if e = os.RemoveAll(backup); e != nil {
				// The new module is already running; retaining the private old-code
				// directory is safer than reporting a failed update or deleting data.
				r.recordEvent("module_backup_retained")
			}
		}
		r.recordEvent("module_updated")
		return nil
	})
	if err != nil {
		return err
	}
	r.scheduleGoogleFirewallRepair(target, 0)
	return nil
}

// InstallManager uses Android's public package shell command with an APK stream;
// a separate optional step never rolls back a successfully activated module.
// @author 雾晚
func (r *Runtime) InstallManager(ctx context.Context) error {
	m, e := packageManifest(r.ModuleDir)
	if e != nil {
		return e
	}
	if !m.WithManager {
		return errors.New("manager_apk_missing")
	}
	file := m.Files["manager.apk"]
	if e = verifyPackageFile(r.ModuleDir, "manager.apk", file, ""); e != nil {
		return e
	}
	f, e := os.Open(filepath.Join(r.ModuleDir, "manager.apk"))
	if e != nil {
		return e
	}
	defer f.Close()
	ctx, cancel := context.WithTimeout(ctx, 2*time.Minute)
	defer cancel()
	cmd := exec.CommandContext(ctx, "/system/bin/cmd", "package", "install", "-r", "-S", strconv.FormatInt(file.Size, 10))
	cmd.Stdin = f
	cmd.Stdout = io.Discard
	cmd.Stderr = io.Discard
	if e = cmd.Run(); e != nil {
		return errors.New("manager_apk_install_failed")
	}
	return nil
}
