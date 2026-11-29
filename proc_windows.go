//go:build windows

package main

import (
	"os"
	"os/exec"
	"syscall"
)

// hideWindow keeps a console program we run (Java) from opening its own
// console window, since the launcher itself has none.
func hideWindow(cmd *exec.Cmd) {
	const createNoWindow = 0x08000000
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: createNoWindow}
}

// detach lets a program we start outlive us: no console of its own, and
// not in our process group.
func detach(cmd *exec.Cmd) {
	const createNoWindow, newProcessGroup = 0x08000000, 0x00000200
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: createNoWindow | newProcessGroup}
}

// The launcher is built as a windowed program, so double-clicking it shows
// no console. When it is started from a command prompt for one of its
// commands, attach to that prompt so the output is still visible.
func init() {
	if _, err := os.Stdout.Stat(); err == nil {
		return // output is already going somewhere (a pipe or a file)
	}
	const attachParentProcess = ^uintptr(0)
	if r, _, _ := syscall.NewLazyDLL("kernel32.dll").NewProc("AttachConsole").Call(attachParentProcess); r == 0 {
		return
	}
	if f, err := os.OpenFile("CONOUT$", os.O_WRONLY, 0); err == nil {
		os.Stdout, os.Stderr = f, f
	}
}
