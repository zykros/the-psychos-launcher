//go:build windows

package main

import (
	"os/exec"
	"syscall"
)

// hideWindow keeps a console program we run from opening its own window.
func hideWindow(cmd *exec.Cmd) {
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
}
