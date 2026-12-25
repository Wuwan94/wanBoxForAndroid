// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"strings"
	"syscall"
	"testing"

	module "wanbox/module"
)

// 复审 #6：诊断导出失败时，wanboxctl 必须给出可映射的稳定错误码，并把底层原因
// （脱敏后）放进 detail，而不是把 "diagnostics_publish_failed: …" 或含空格的
// PathError 一律折叠成 module_operation_failed。
func runExportWithError(t *testing.T, exportErr error) (string, string) {
	t.Helper()
	oldValidate, oldExport := validateDiagnosticsDestinationFunc, exportDiagnosticsFunc
	t.Cleanup(func() { validateDiagnosticsDestinationFunc, exportDiagnosticsFunc = oldValidate, oldExport })
	validateDiagnosticsDestinationFunc = func(string) error { return nil }
	exportDiagnosticsFunc = func(*module.Runtime, module.DiagnosticsRequest) ([]string, error) { return nil, exportErr }
	var stdout bytes.Buffer
	stdin := strings.NewReader(`{"destination":"/storage/emulated/0/Download/wanbox-diagnostics-x.tar.gz"}`)
	if code := runDiagnosticsExportCommand(newCLITestRuntime(t), 0, stdin, &stdout); code != 1 {
		t.Fatalf("exit code = %d, stdout = %q", code, stdout.String())
	}
	var result struct {
		Error  string `json:"error"`
		Detail string `json:"detail"`
	}
	if err := json.Unmarshal(stdout.Bytes(), &result); err != nil {
		t.Fatalf("stdout = %q: %v", stdout.String(), err)
	}
	return result.Error, result.Detail
}

func TestDiagnosticsExportPublishFailureKeepsCodeAndDetail(t *testing.T) {
	pathErr := &fs.PathError{Op: "open", Path: "/storage/emulated/0/Download/wanbox-diagnostics-x.tar.gz", Err: syscall.EACCES}
	code, detail := runExportWithError(t, fmt.Errorf("diagnostics_publish_failed: rename: %v; exclusive create: %w", syscall.EINVAL, pathErr))
	if code != "diagnostics_publish_failed" {
		t.Fatalf("code = %q", code)
	}
	if !strings.Contains(detail, "permission denied") || !strings.Contains(detail, "invalid argument") {
		t.Fatalf("detail lost the underlying cause: %q", detail)
	}
}

func TestDiagnosticsExportPlainPathErrorGetsExportCodeAndDetail(t *testing.T) {
	code, detail := runExportWithError(t, &fs.PathError{Op: "write", Path: "/data/adb/wanbox/tmp diag", Err: syscall.ENOSPC})
	if code != "diagnostics_export_failed" {
		t.Fatalf("code = %q", code)
	}
	if !strings.Contains(detail, "no space left on device") {
		t.Fatalf("detail = %q", detail)
	}
}

func TestDiagnosticsExportStableTokenHasNoDetailAndDetailIsBounded(t *testing.T) {
	if code, detail := runExportWithError(t, errors.New("diagnostics_target_exists")); code != "diagnostics_target_exists" || detail != "" {
		t.Fatalf("code = %q detail = %q", code, detail)
	}
	_, detail := runExportWithError(t, errors.New("disk failure\n"+strings.Repeat("x", 4096)))
	if len(detail) > 512 || strings.ContainsAny(detail, "\n\r\x00") {
		t.Fatalf("detail not bounded/sanitized: %d bytes %q", len(detail), detail[:40])
	}
}

// 复审 #9：目录同步失败（文件已落位）以独立稳定码返回，App 据此提示「已写入」。
func TestDiagnosticsExportDirSyncFailureKeepsDedicatedCode(t *testing.T) {
	code, detail := runExportWithError(t, fmt.Errorf("diagnostics_dir_sync_failed: %w", syscall.EIO))
	if code != "diagnostics_dir_sync_failed" || !strings.Contains(detail, "input/output error") {
		t.Fatalf("code = %q detail = %q", code, detail)
	}
}
