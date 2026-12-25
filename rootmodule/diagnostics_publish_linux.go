//go:build linux || android

// @author 雾晚
// SPDX-License-Identifier: GPL-3.0-or-later
package module

import (
	"runtime"
	"syscall"
	"unsafe"
)

// renameat2 系统调用号：标准库 syscall 只在部分架构导出 SYS_RENAMEAT2
// （amd64 缺失），这里按架构内置；未知架构返回 ENOSYS，由调用方走独占创建回退。
func renameat2Number() uintptr {
	switch runtime.GOARCH {
	case "arm64", "riscv64", "loong64":
		return 276
	case "amd64":
		return 316
	case "arm":
		return 382
	case "386":
		return 353
	default:
		return 0
	}
}

const (
	atFDCWD         = -100
	renameNoReplace = 0x1 // RENAME_NOREPLACE
)

// renameNoReplaceSyscall 以 renameat2(RENAME_NOREPLACE) 原子落位：目标已存在时
// 返回 EEXIST，绝不覆盖。FUSE/旧内核不支持该标志时返回 EINVAL/ENOSYS 等。
func renameNoReplaceSyscall(oldpath, newpath string) error {
	nr := renameat2Number()
	if nr == 0 {
		return syscall.ENOSYS
	}
	oldp, err := syscall.BytePtrFromString(oldpath)
	if err != nil {
		return err
	}
	newp, err := syscall.BytePtrFromString(newpath)
	if err != nil {
		return err
	}
	fd := atFDCWD
	_, _, errno := syscall.Syscall6(nr,
		uintptr(fd), uintptr(unsafe.Pointer(oldp)),
		uintptr(fd), uintptr(unsafe.Pointer(newp)),
		renameNoReplace, 0)
	if errno != 0 {
		return errno
	}
	return nil
}
