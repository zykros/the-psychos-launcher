//go:build !windows

package main

import (
	"os"
	"os/exec"
	"strconv"
	"strings"
)

// physicalMemoryMB returns the installed RAM, or 0 if it cannot be read.
func physicalMemoryMB() int {
	if data, err := os.ReadFile("/proc/meminfo"); err == nil { // Linux
		for _, line := range strings.Split(string(data), "\n") {
			if f := strings.Fields(line); len(f) >= 2 && f[0] == "MemTotal:" {
				kb, _ := strconv.Atoi(f[1])
				return kb >> 10
			}
		}
	}
	if out, err := exec.Command("sysctl", "-n", "hw.memsize").Output(); err == nil { // macOS
		b, _ := strconv.ParseInt(strings.TrimSpace(string(out)), 10, 64)
		return int(b >> 20)
	}
	return 0
}
