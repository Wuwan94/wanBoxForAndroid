//go:build windows

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import "syscall"

// Windows 无 renameat2；返回 ENOSYS 让调用方走 O_EXCL 独占创建回退。
func renameNoReplaceSyscall(string, string) error { return syscall.ENOSYS }
