package main

import "fmt"

// The Minecraft Launcher gives every profile 2 GB, which is too little for
// most modpacks. The Psychos sets the amount itself from how much memory
// the computer has.

// gameMemoryMB picks how much memory Minecraft gets on a computer with
// totalMB of physical RAM: about half, never under 2 GB, and never over
// 8 GB (larger heaps make Java's pauses worse without helping the game).
// It returns 0 when the total is unknown, leaving the launcher's default.
func gameMemoryMB(totalMB int) int {
	if totalMB <= 0 {
		return 0
	}
	mb := (totalMB/2 + 256) / 512 * 512 // nearest half GB; "16 GB" reports as ~15.9
	if mb < 2048 {
		mb = 2048
	}
	if mb > 8192 {
		mb = 8192
	}
	// On very small machines keep at least 1.5 GB for Windows itself.
	if mb > totalMB-1536 && totalMB-1536 >= 1024 {
		mb = (totalMB - 1536) / 256 * 256
	}
	return mb
}

// The launcher's own default tuning flags, kept so only the amount changes.
const javaTuning = " -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M"

func javaArgsFor(memoryMB int) string { return fmt.Sprintf("-Xmx%dM", memoryMB) + javaTuning }
