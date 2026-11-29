package main

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"time"
)

// Self-update: on startup the launcher looks at this project's GitHub
// releases and replaces itself when a newer one exists. Overridable in tests.
var (
	releasesAPI    = "https://api.github.com/repos/zykros/the-psychos-launcher/releases?per_page=30"
	downloadPrefix = "https://github.com/zykros/the-psychos-launcher/releases/download/"
)

const (
	releaseTagPrefix = "v"
	checksumsName    = "SHA256SUMS.txt"
)

// assetName is the release file built for this operating system.
func assetName() string {
	switch runtime.GOOS + "/" + runtime.GOARCH {
	case "windows/amd64":
		return "ThePsychos-windows.exe"
	case "darwin/arm64":
		return "ThePsychos-mac-apple-silicon"
	case "darwin/amd64":
		return "ThePsychos-mac-intel"
	case "linux/amd64":
		return "ThePsychos-linux"
	}
	return ""
}

func parseVersion(s string) (v [3]int, ok bool) {
	parts := strings.Split(s, ".")
	if len(parts) != 3 {
		return v, false
	}
	for i, p := range parts {
		n, err := strconv.Atoi(p)
		if err != nil || n < 0 {
			return v, false
		}
		v[i] = n
	}
	return v, true
}

func versionLess(a, b [3]int) bool {
	for i := range a {
		if a[i] != b[i] {
			return a[i] < b[i]
		}
	}
	return false
}

type updateInfo struct {
	Version, BinaryURL, ChecksumsURL string
}

// findUpdate returns the newest published release that is newer than
// current and has a build for this platform, or nil.
func findUpdate(ctx context.Context, current string) (*updateInfo, error) {
	cur, ok := parseVersion(current)
	name := assetName()
	if !ok || name == "" {
		return nil, nil
	}
	req, _ := http.NewRequestWithContext(ctx, "GET", releasesAPI, nil)
	req.Header.Set("User-Agent", userAgent)
	req.Header.Set("Accept", "application/vnd.github+json")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return nil, fmt.Errorf("update check: %s", resp.Status)
	}
	var releases []struct {
		Tag        string `json:"tag_name"`
		Draft      bool   `json:"draft"`
		Prerelease bool   `json:"prerelease"`
		Assets     []struct {
			Name string `json:"name"`
			URL  string `json:"browser_download_url"`
		} `json:"assets"`
	}
	if err := json.NewDecoder(io.LimitReader(resp.Body, 8<<20)).Decode(&releases); err != nil {
		return nil, err
	}
	var best *updateInfo
	bestV := cur
	for _, r := range releases {
		v, ok := parseVersion(strings.TrimPrefix(r.Tag, releaseTagPrefix))
		if r.Draft || r.Prerelease || !strings.HasPrefix(r.Tag, releaseTagPrefix) || !ok || !versionLess(bestV, v) {
			continue
		}
		info := &updateInfo{Version: strings.TrimPrefix(r.Tag, releaseTagPrefix)}
		for _, a := range r.Assets {
			if !strings.HasPrefix(a.URL, downloadPrefix) {
				continue
			}
			switch a.Name {
			case name:
				info.BinaryURL = a.URL
			case checksumsName:
				info.ChecksumsURL = a.URL
			}
		}
		if info.BinaryURL != "" && info.ChecksumsURL != "" {
			best, bestV = info, v
		}
	}
	return best, nil
}

// applyUpdate downloads the new build, checks it against the release's
// checksum list, confirms it runs, then swaps it in for exe.
func applyUpdate(exe string, info *updateInfo) error {
	resp, err := httpGet(info.ChecksumsURL)
	if err != nil {
		return err
	}
	sums, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	resp.Body.Close()
	if err != nil {
		return err
	}
	want := ""
	for _, line := range strings.Split(string(sums), "\n") {
		f := strings.Fields(line)
		if len(f) == 2 && strings.TrimPrefix(f[1], "*") == assetName() {
			want = strings.ToLower(f[0])
		}
	}
	if len(want) != 64 {
		return errors.New("release has no checksum for this platform")
	}

	newPath := exe + ".new"
	if runtime.GOOS == "windows" {
		newPath = strings.TrimSuffix(exe, ".exe") + ".new.exe"
	}
	defer os.Remove(newPath)
	resp, err = httpGet(info.BinaryURL)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	out, err := os.OpenFile(newPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return err
	}
	h := sha256.New()
	_, err = io.Copy(io.MultiWriter(out, h), io.LimitReader(resp.Body, 200<<20))
	if cerr := out.Close(); err == nil {
		err = cerr
	}
	if err != nil {
		return err
	}
	if hex.EncodeToString(h.Sum(nil)) != want {
		return errors.New("downloaded update did not match its checksum")
	}
	// Make sure the new build actually starts before trusting it.
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	got, err := exec.CommandContext(ctx, newPath, "version").Output()
	if err != nil || strings.TrimSpace(string(got)) != info.Version {
		return errors.New("downloaded update did not run correctly")
	}
	// A running program can be renamed (even on Windows) but not overwritten.
	old := exe + ".old"
	os.Remove(old)
	if err := os.Rename(exe, old); err != nil {
		return err
	}
	if err := os.Rename(newPath, exe); err != nil {
		os.Rename(old, exe)
		return err
	}
	return nil
}

// selfUpdate checks for a newer release and, if one installs cleanly, runs
// it in place of this process. It returns true when the new build ran (and
// has since exited). Any problem leaves the current build running.
func selfUpdate(args []string) bool {
	exe, err := os.Executable()
	if err != nil {
		return false
	}
	if real, err := filepath.EvalSymlinks(exe); err == nil {
		exe = real
	}
	os.Remove(exe + ".old") // left over from a previous update
	if os.Getenv("MODSYNC_NO_UPDATE") != "" {
		return false
	}
	ctx, cancel := context.WithTimeout(context.Background(), 6*time.Second)
	info, err := findUpdate(ctx, version)
	cancel()
	if err != nil || info == nil {
		return false
	}
	fmt.Printf("Updating %s from %s to %s...\n", appName, version, info.Version)
	if err := applyUpdate(exe, info); err != nil {
		fmt.Println("Update skipped:", err)
		return false
	}
	cmd := exec.Command(exe, args...)
	cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
	cmd.Env = append(os.Environ(), "MODSYNC_NO_UPDATE=1") // one update per launch
	if err := cmd.Start(); err != nil {
		fmt.Println("Updated. Close and reopen", appName, "to use the new version.")
		return false
	}
	cmd.Wait()
	return true
}
