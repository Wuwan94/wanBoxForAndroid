// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"os"
	"path/filepath"
	"syscall"
	"testing"
)

// 复审 #4：O_EXCL 已创建目标后若 out.Stat() 失败，旧实现的 defer 因 statErr!=nil
// 不删除目标，留下空文件，下次导出得到 diagnostics_target_exists。
func TestExclusiveCopyFileRemovesOwnTargetWhenStatFails(t *testing.T) {
	dir := t.TempDir()
	src := filepath.Join(dir, ".diagnostics-src")
	if err := os.WriteFile(src, []byte("archive"), 0600); err != nil {
		t.Fatal(err)
	}
	dest := filepath.Join(dir, "wanbox-diagnostics-x.tar.gz")
	prev := diagnosticsFileStatFunc
	diagnosticsFileStatFunc = func(*os.File) (os.FileInfo, error) { return nil, syscall.EIO }
	if err := exclusiveCopyFile(src, dest); err == nil {
		t.Fatal("expected stat failure")
	}
	diagnosticsFileStatFunc = prev
	if _, err := os.Lstat(dest); !os.IsNotExist(err) {
		t.Fatalf("empty target left behind after stat failure: %v", err)
	}
	// 重试不应撞上 diagnostics_target_exists。
	if err := publishDiagnosticsNoReplace(src, dest); err != nil {
		t.Fatalf("retry after stat failure: %v", err)
	}
	if b, err := os.ReadFile(dest); err != nil || string(b) != "archive" {
		t.Fatalf("published content = %q, %v", b, err)
	}
}

// 他人已有的同名文件永远不被删除。
func TestExclusiveCopyFileNeverRemovesForeignTarget(t *testing.T) {
	dir := t.TempDir()
	src := filepath.Join(dir, ".diagnostics-src")
	_ = os.WriteFile(src, []byte("archive"), 0600)
	dest := filepath.Join(dir, "wanbox-diagnostics-x.tar.gz")
	if err := os.WriteFile(dest, []byte("theirs"), 0644); err != nil {
		t.Fatal(err)
	}
	if err := exclusiveCopyFile(src, dest); !os.IsExist(err) {
		t.Fatalf("err = %v", err)
	}
	if b, _ := os.ReadFile(dest); string(b) != "theirs" {
		t.Fatalf("foreign target modified: %q", b)
	}
}
