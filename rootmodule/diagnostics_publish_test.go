package module

import (
	"archive/tar"
	"compress/gzip"
	"errors"
	"io"
	"os"
	"path/filepath"
	"syscall"
	"testing"
)

// 模拟 Android FUSE（/storage/emulated/0）：不支持 RENAME_NOREPLACE，且拒绝 link(2)。
// 旧实现用 os.Link 落位，在此环境下导出失败并留下空目标；新实现必须走独占创建回退成功。
func withUnsupportedRename(t *testing.T, errno error) {
	t.Helper()
	prev := renameNoReplaceFunc
	renameNoReplaceFunc = func(string, string) error { return errno }
	t.Cleanup(func() { renameNoReplaceFunc = prev })
}

func assertNoDiagnosticsTemp(t *testing.T, dir string) {
	t.Helper()
	if leftovers, _ := filepath.Glob(filepath.Join(dir, ".diagnostics-*")); len(leftovers) != 0 {
		t.Fatalf("temporary diagnostics files leaked: %v", leftovers)
	}
}

func TestWriteDiagnosticsArchiveFallsBackWhenRenameNoReplaceUnsupported(t *testing.T) {
	for _, errno := range []error{syscall.EINVAL, syscall.ENOSYS, syscall.EPERM, syscall.EACCES, syscall.EOPNOTSUPP} {
		t.Run(errno.Error(), func(t *testing.T) {
			withUnsupportedRename(t, errno)
			dir := t.TempDir()
			dest := filepath.Join(dir, "wanbox-diagnostics-fuse.tar.gz")
			if err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}}); err != nil {
				t.Fatalf("export must succeed via exclusive-create fallback, got %v", err)
			}
			assertTarHasEntry(t, dest, "a.txt", "hello")
			assertNoDiagnosticsTemp(t, dir)
		})
	}
}

func TestWriteDiagnosticsArchiveFallbackNeverOverwritesExisting(t *testing.T) {
	withUnsupportedRename(t, syscall.EINVAL)
	dir := t.TempDir()
	dest := filepath.Join(dir, "wanbox-diagnostics-keep.tar.gz")
	if err := os.WriteFile(dest, []byte("foreign"), 0600); err != nil {
		t.Fatal(err)
	}
	err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}})
	if err == nil || err.Error() != "diagnostics_target_exists" {
		t.Fatalf("expected diagnostics_target_exists, got %v", err)
	}
	if got, _ := os.ReadFile(dest); string(got) != "foreign" {
		t.Fatalf("existing file clobbered: %q", got)
	}
	assertNoDiagnosticsTemp(t, dir)
}

func TestWriteDiagnosticsArchiveFallbackFailureCleansUpAndReportsError(t *testing.T) {
	withUnsupportedRename(t, syscall.EPERM)
	prev := exclusiveCopyFunc
	exclusiveCopyFunc = func(string, string) error { return syscall.EIO }
	t.Cleanup(func() { exclusiveCopyFunc = prev })
	dir := t.TempDir()
	dest := filepath.Join(dir, "wanbox-diagnostics-fail.tar.gz")
	err := writeDiagnosticsArchive(dest, []diagnosticsEntry{{name: "a.txt", content: []byte("hello")}})
	if err == nil {
		t.Fatal("publish failure must be reported, not swallowed as success")
	}
	if !errors.Is(err, syscall.EIO) {
		t.Fatalf("original cause lost: %v", err)
	}
	if _, statErr := os.Lstat(dest); !os.IsNotExist(statErr) {
		t.Fatalf("half-written dest left behind: %v", statErr)
	}
	assertNoDiagnosticsTemp(t, dir)
}

func TestExclusiveCopyFileRemovesOwnTargetOnCopyFailure(t *testing.T) {
	dir := t.TempDir()
	src := filepath.Join(dir, "srcdir") // 目录：io.Copy 读取时报 EISDIR
	if err := os.Mkdir(src, 0700); err != nil {
		t.Fatal(err)
	}
	dest := filepath.Join(dir, "wanbox-diagnostics-x.tar.gz")
	if err := exclusiveCopyFile(src, dest); err == nil {
		t.Fatal("expected copy failure")
	}
	if _, statErr := os.Lstat(dest); !os.IsNotExist(statErr) {
		t.Fatalf("own half-written dest not cleaned: %v", statErr)
	}
}

func TestExportDiagnosticsSucceedsOnLinkHostileDirectory(t *testing.T) {
	withUnsupportedRename(t, syscall.EPERM)
	r, root, _ := diagnosticsFixture(t)
	dest := filepath.Join(root, "wanbox-diagnostics-fuse.tar.gz")
	if _, err := r.ExportDiagnostics(diagnosticsRequest(dest)); err != nil {
		t.Fatalf("export on link-hostile dir failed: %v", err)
	}
	assertTarHasEntry(t, dest, "README.txt", "")
	assertNoDiagnosticsTemp(t, root)
}

// 真实内核路径：本机文件系统支持 RENAME_NOREPLACE 时，目标存在必须 EEXIST 不覆盖。
func TestRenameNoReplaceSyscallRefusesExisting(t *testing.T) {
	dir := t.TempDir()
	src := filepath.Join(dir, "src")
	dest := filepath.Join(dir, "dest")
	_ = os.WriteFile(src, []byte("new"), 0600)
	_ = os.WriteFile(dest, []byte("old"), 0600)
	err := renameNoReplaceSyscall(src, dest)
	if err == nil {
		t.Fatal("renameat2(RENAME_NOREPLACE) overwrote existing file")
	}
	if errors.Is(err, syscall.EINVAL) || errors.Is(err, syscall.ENOSYS) {
		t.Skipf("host fs/kernel lacks RENAME_NOREPLACE: %v", err)
	}
	if !errors.Is(err, os.ErrExist) {
		t.Fatalf("expected EEXIST, got %v", err)
	}
	if got, _ := os.ReadFile(dest); string(got) != "old" {
		t.Fatalf("dest changed: %q", got)
	}
}

func assertTarHasEntry(t *testing.T, path, name, wantBody string) {
	t.Helper()
	f, err := os.Open(path)
	if err != nil {
		t.Fatal(err)
	}
	defer f.Close()
	gz, err := gzip.NewReader(f)
	if err != nil {
		t.Fatalf("not gzip: %v", err)
	}
	tr := tar.NewReader(gz)
	for {
		hdr, err := tr.Next()
		if err == io.EOF {
			t.Fatalf("entry %s not found", name)
		}
		if err != nil {
			t.Fatal(err)
		}
		if hdr.Name == name {
			body, _ := io.ReadAll(tr)
			if wantBody != "" && string(body) != wantBody {
				t.Fatalf("entry %s body %q", name, body)
			}
			return
		}
	}
}
