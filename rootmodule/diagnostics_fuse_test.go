// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"errors"
	"os"
	"path/filepath"
	"strings"
	"syscall"
	"testing"
)

// 复审 #9：Android FUSE（/storage/emulated/0）上目录 fsync 可能返回 EINVAL/ENOTSUP，
// chmod 可能返回 EPERM/ENOTSUP。文件已完整落位（内容在落位前已 fsync）时，不得因为
// 这些「平台不支持」的错误报失败——否则用户重试只会撞上 diagnostics_target_exists。

func withDirSync(t *testing.T, err error) {
	t.Helper()
	prev := diagnosticsSyncDirFunc
	diagnosticsSyncDirFunc = func(string) error { return err }
	t.Cleanup(func() { diagnosticsSyncDirFunc = prev })
}

func withChmod(t *testing.T, err error) {
	t.Helper()
	prev := diagnosticsChmodFunc
	diagnosticsChmodFunc = func(string, os.FileMode) error { return err }
	t.Cleanup(func() { diagnosticsChmodFunc = prev })
}

func TestWriteDiagnosticsArchiveUnsupportedDirSyncIsNotAFailure(t *testing.T) {
	for _, errno := range []error{syscall.EINVAL, syscall.ENOTSUP, syscall.EOPNOTSUPP, syscall.ENOSYS} {
		t.Run(errno.Error(), func(t *testing.T) {
			withUnsupportedRename(t, syscall.EINVAL)
			withDirSync(t, errno)
			dir := t.TempDir()
			dest := filepath.Join(dir, "wanbox-diagnostics-fuse.tar.gz")
			if err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}}); err != nil {
				t.Fatalf("published archive reported as failure: %v", err)
			}
			assertTarHasEntry(t, dest, "a.txt", "hello")
			assertNoDiagnosticsTemp(t, dir)
		})
	}
}

func TestWriteDiagnosticsArchiveRealDirSyncFailureSaysFileWasPublished(t *testing.T) {
	withDirSync(t, syscall.EIO)
	dir := t.TempDir()
	dest := filepath.Join(dir, "wanbox-diagnostics-eio.tar.gz")
	err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}})
	if err == nil || !strings.HasPrefix(err.Error(), "diagnostics_dir_sync_failed") || !errors.Is(err, syscall.EIO) {
		t.Fatalf("expected diagnostics_dir_sync_failed wrapping EIO, got %v", err)
	}
	// 文件已在位且完整：不得被删除，也不得被说成「没导出」。
	assertTarHasEntry(t, dest, "a.txt", "hello")
}

func TestWriteDiagnosticsArchiveUnsupportedChmodStillPublishes(t *testing.T) {
	for _, errno := range []error{syscall.EPERM, syscall.EINVAL, syscall.ENOTSUP, syscall.ENOSYS} {
		t.Run(errno.Error(), func(t *testing.T) {
			withChmod(t, errno)
			dir := t.TempDir()
			dest := filepath.Join(dir, "wanbox-diagnostics-chmod.tar.gz")
			if err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}}); err != nil {
				t.Fatalf("FUSE chmod refusal blocked export: %v", err)
			}
			assertTarHasEntry(t, dest, "a.txt", "hello")
		})
	}
}

func TestWriteDiagnosticsArchiveRealChmodFailureLeavesNoTarget(t *testing.T) {
	withChmod(t, syscall.EIO)
	dir := t.TempDir()
	dest := filepath.Join(dir, "wanbox-diagnostics-chmod-eio.tar.gz")
	if err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}}); !errors.Is(err, syscall.EIO) {
		t.Fatalf("expected EIO, got %v", err)
	}
	if _, err := os.Lstat(dest); !os.IsNotExist(err) {
		t.Fatalf("target must not exist after pre-publish failure: %v", err)
	}
	assertNoDiagnosticsTemp(t, dir)
}
