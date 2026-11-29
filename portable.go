package main

import (
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
)

// Portable Minecraft Launcher (Windows): instead of relying on a launcher
// the player installed, keep a private copy of Mojang's official standalone
// launcher with its own data folder. It needs no installer, and because the
// data folder holds only this app's profiles, nothing else can interfere.

// Overridable in tests.
var (
	portableLauncherURL = "https://launcher.mojang.com/download/Minecraft.exe"
	portableSupported   = runtime.GOOS == "windows"
)

func portableExe(dir string) string { return filepath.Join(dir, "Minecraft.exe") }

// portableData is the launcher's data folder (its own ".minecraft").
func portableData(dir string) string { return filepath.Join(dir, ".minecraft") }

func looksLikeWindowsProgram(p string) bool {
	f, err := os.Open(p)
	if err != nil {
		return false
	}
	defer f.Close()
	head := make([]byte, 2)
	st, _ := f.Stat()
	_, err = io.ReadFull(f, head)
	return err == nil && string(head) == "MZ" && st.Size() > 500<<10
}

// ensurePortableLauncher downloads Mojang's launcher on first use.
func ensurePortableLauncher(dir string, pr Progress) (string, error) {
	exe := portableExe(dir)
	if looksLikeWindowsProgram(exe) {
		return exe, nil
	}
	pr.log("Downloading the Minecraft Launcher from Mojang")
	if err := os.MkdirAll(portableData(dir), 0o755); err != nil {
		return "", err
	}
	resp, err := httpGet(portableLauncherURL)
	if err != nil {
		return "", fmt.Errorf("could not download the Minecraft Launcher: %w", err)
	}
	defer resp.Body.Close()
	tmp := exe + ".part"
	out, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return "", err
	}
	_, err = io.Copy(out, io.LimitReader(resp.Body, 200<<20))
	if cerr := out.Close(); err == nil {
		err = cerr
	}
	if err == nil && !looksLikeWindowsProgram(tmp) {
		err = errors.New("the Minecraft Launcher download was not a program (Mojang may have moved it)")
	}
	if err != nil {
		os.Remove(tmp)
		return "", err
	}
	return exe, os.Rename(tmp, exe)
}

// startPortableLauncher opens the private launcher on its own data folder.
func startPortableLauncher(dir string) error {
	cmd := exec.Command(portableExe(dir), "--workDir", portableData(dir))
	cmd.Dir = dir
	if err := cmd.Start(); err != nil {
		return err
	}
	go cmd.Wait()
	return nil
}
