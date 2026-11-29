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

// Self-update: the launcher looks at this project's GitHub releases and,
// when a newer one exists, downloads it, swaps it in and restarts into it.
// Overridable in tests.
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

// currentExe is the program file this launcher is running from.
func currentExe() (string, error) {
	exe, err := os.Executable()
	if err != nil {
		return "", err
	}
	if real, err := filepath.EvalSymlinks(exe); err == nil {
		exe = real
	}
	return exe, nil
}

func newBuildPath(exe string) string {
	if strings.HasSuffix(strings.ToLower(exe), ".exe") {
		return exe[:len(exe)-4] + ".new.exe"
	}
	return exe + ".new"
}

func oldBuildPath(exe string) string { return exe + ".old" }

// downloadUpdate fetches the new build next to exe, checks it against the
// release's checksum list and confirms it runs. progress is called as bytes
// arrive (total is 0 when the size is unknown).
func downloadUpdate(exe string, info *updateInfo, progress func(done, total int64)) (string, error) {
	resp, err := httpGet(info.ChecksumsURL)
	if err != nil {
		return "", err
	}
	sums, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	resp.Body.Close()
	if err != nil {
		return "", err
	}
	want := ""
	for _, line := range strings.Split(string(sums), "\n") {
		f := strings.Fields(line)
		if len(f) == 2 && strings.TrimPrefix(f[1], "*") == assetName() {
			want = strings.ToLower(f[0])
		}
	}
	if len(want) != 64 {
		return "", errors.New("release has no checksum for this platform")
	}

	newPath := newBuildPath(exe)
	resp, err = httpGet(info.BinaryURL)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	out, err := os.OpenFile(newPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o755)
	if err != nil {
		return "", err
	}
	h := sha256.New()
	total := resp.ContentLength
	if total < 0 {
		total = 0 // size not announced
	}
	var done int64
	buf := make([]byte, 128<<10)
	for err == nil && done <= 200<<20 {
		n, rerr := resp.Body.Read(buf)
		if n > 0 {
			h.Write(buf[:n])
			if _, werr := out.Write(buf[:n]); werr != nil {
				err = werr
			}
			done += int64(n)
			if progress != nil {
				progress(done, total)
			}
		}
		if rerr == io.EOF {
			break
		}
		if rerr != nil {
			err = rerr
		}
	}
	if cerr := out.Close(); err == nil {
		err = cerr
	}
	if err == nil && hex.EncodeToString(h.Sum(nil)) != want {
		err = errors.New("downloaded update did not match its checksum")
	}
	if err == nil {
		// Make sure the new build actually starts before trusting it.
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		got, rerr := exec.CommandContext(ctx, newPath, "version").Output()
		cancel()
		if rerr != nil || strings.TrimSpace(string(got)) != info.Version {
			err = errors.New("downloaded update did not run correctly")
		}
	}
	if err != nil {
		os.Remove(newPath)
		return "", err
	}
	return newPath, nil
}

// swapUpdate puts the downloaded build in place of the running one. A
// running program cannot be deleted or overwritten on Windows, but it can be
// renamed, so the old build is moved aside; the new build deletes it as soon
// as this one has exited.
func swapUpdate(exe, newPath string) error {
	old := oldBuildPath(exe)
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

// undoSwap puts the previous build back after an update that could not be
// started, for instance because antivirus software removed or blocked the
// new file. Without this the launcher would be left with no program at all.
func undoSwap(exe string) error {
	old := oldBuildPath(exe)
	if !fileExists(old) {
		return errors.New("the previous version is no longer there")
	}
	os.Remove(exe)
	return os.Rename(old, exe)
}

// removeOldBuild deletes the build this one replaced, retrying while the
// previous launcher is still on its way out.
func removeOldBuild() {
	exe, err := currentExe()
	if err != nil {
		return
	}
	os.Remove(newBuildPath(exe)) // a download that was interrupted
	old := oldBuildPath(exe)
	for i := 0; i < 240; i++ {
		if err := os.Remove(old); err == nil || os.IsNotExist(err) {
			return
		}
		time.Sleep(500 * time.Millisecond)
	}
}

// updateState is what the window shows at the bottom of the page.
type updateState struct {
	Status     string `json:"status"` // "", checking, current, available, downloading, ready, restarting, error
	Latest     string `json:"latest,omitempty"`
	Done       int64  `json:"done"`
	Total      int64  `json:"total"`
	Error      string `json:"error,omitempty"`
	RestartURL string `json:"restartUrl,omitempty"` // where the window should go once the new build is up
}

func (a *App) setUpdate(fn func(u *updateState)) {
	a.mu.Lock()
	fn(&a.update)
	a.mu.Unlock()
}

// checkForUpdate looks for a newer release. With install it also downloads
// it and, unless something is being hosted, restarts into it; otherwise the
// update waits (status "ready") until the player chooses to restart.
func (a *App) checkForUpdate(install bool) {
	a.mu.Lock()
	if a.updateBusy {
		a.mu.Unlock()
		return
	}
	a.updateBusy = true
	ready := a.update.Status == "ready" && a.updateFile != ""
	a.mu.Unlock()
	defer func() {
		a.mu.Lock()
		a.updateBusy = false
		a.mu.Unlock()
	}()
	if ready { // already downloaded; nothing to look up again
		return
	}

	a.setUpdate(func(u *updateState) { *u = updateState{Status: "checking"} })
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	info, err := findUpdate(ctx, version)
	cancel()
	if err != nil {
		a.setUpdate(func(u *updateState) {
			*u = updateState{Status: "error", Error: "Could not check for updates: " + err.Error()}
		})
		return
	}
	if info == nil {
		a.setUpdate(func(u *updateState) { *u = updateState{Status: "current"} })
		return
	}
	if !install {
		a.setUpdate(func(u *updateState) { *u = updateState{Status: "available", Latest: info.Version} })
		return
	}
	exe, err := currentExe()
	if err == nil {
		a.setUpdate(func(u *updateState) { *u = updateState{Status: "downloading", Latest: info.Version} })
		var newPath string
		newPath, err = downloadUpdate(exe, info, func(done, total int64) {
			a.setUpdate(func(u *updateState) { u.Done, u.Total = done, total })
		})
		if err == nil {
			a.mu.Lock()
			a.updateFile = newPath
			a.update = updateState{Status: "ready", Latest: info.Version}
			a.mu.Unlock()
		}
	}
	if err != nil {
		a.setUpdate(func(u *updateState) {
			*u = updateState{Status: "error", Latest: info.Version, Error: "Update failed: " + err.Error()}
		})
		return
	}
	// Restart once nothing is in the way. A sync that is just finishing is
	// worth waiting for; sharing or a running server is the player's call,
	// so then the update stays ready with a Restart button.
	for i := 0; i < 180; i++ {
		status, _ := a.server.snapshot()
		a.mu.Lock()
		hosting, syncing := a.sharing != nil || status != serverStopped, a.job.Running
		a.mu.Unlock()
		if hosting {
			return
		}
		if !syncing {
			a.restartIntoUpdate()
			return
		}
		time.Sleep(time.Second)
	}
}

// restartIntoUpdate swaps in the downloaded build, starts it, hands the
// window over to it and quits this one.
func (a *App) restartIntoUpdate() {
	a.mu.Lock()
	newPath, latest := a.updateFile, a.update.Latest
	hasWindow := a.windows > 0
	ownURL := a.windowURL
	if newPath == "" || a.update.Status != "ready" {
		a.mu.Unlock()
		return
	}
	a.update = updateState{Status: "restarting", Latest: latest}
	a.updateFile = ""
	a.mu.Unlock()
	fail := func(err error) {
		a.setUpdate(func(u *updateState) {
			*u = updateState{Status: "error", Latest: latest, Error: "Update failed: " + err.Error()}
		})
	}
	// Whatever is being hosted comes back by itself in the new build. The
	// Minecraft server cannot be handed from one launcher to the next, so
	// it is saved and stopped here and started again there; sharing is
	// stopped here so that the new build finds its port free.
	hadServer, hadShare := a.pauseHosting(latest)
	resume := func() {
		if hadServer {
			a.startServer() // brings sharing back too
		} else if hadShare {
			a.resumeSharing()
		}
	}
	exe, err := currentExe()
	if err == nil {
		err = swapUpdate(exe, newPath)
	}
	if err != nil {
		fail(err)
		resume()
		return
	}
	// The new build takes over this window when there is one, and opens its
	// own otherwise.
	mode := "window"
	if hasWindow {
		mode = "takeover"
	}
	// If the new build cannot be started or never comes up, go back to the
	// previous one rather than leave a launcher that will not open.
	keepOld := func(why string) {
		msg := why + ", so the previous version was kept. Antivirus software sometimes blocks a freshly downloaded program; if this repeats, allow The Psychos in it"
		if err := undoSwap(exe); err != nil {
			msg = why + ", and the previous version could not be put back (" + err.Error() + "). Download The Psychos again"
		}
		fail(errors.New(msg))
		resume()
	}
	cmd := exec.Command(exe)
	cmd.Env = append(os.Environ(), "MODSYNC_RESTART="+mode)
	if hadServer {
		cmd.Env = append(cmd.Env, "MODSYNC_RESUME_SERVER=1")
	}
	if err := cmd.Start(); err != nil {
		keepOld("the new version could not be started")
		return
	}
	exited := make(chan struct{})
	go func() { cmd.Wait(); close(exited) }()
	// The new build announces itself by rewriting running.json.
	next := ""
	for i := 0; i < 80 && next == ""; i++ {
		time.Sleep(250 * time.Millisecond)
		if info, ok := a.readRunning(); ok && info.URL+"/#"+info.Token != ownURL {
			next = info.URL + "/#" + info.Token
		}
	}
	if next == "" {
		cmd.Process.Kill()
		select { // the file cannot be replaced while it is still running
		case <-exited:
		case <-time.After(5 * time.Second):
		}
		keepOld("the new version did not start")
		return
	}
	a.setUpdate(func(u *updateState) { u.RestartURL = next })
	// The window moving over to the new build ends this one; quit regardless
	// after a moment in case there was no window to move.
	time.Sleep(10 * time.Second)
	a.requestQuit()
}

// pauseHosting stops the Minecraft server (telling players why) and the
// share ahead of an update, without forgetting that they were on. It
// reports what was running.
func (a *App) pauseHosting(latest string) (hadServer, hadShare bool) {
	a.mu.Lock()
	hadShare = a.sharing != nil
	a.mu.Unlock()
	a.server.mu.Lock()
	done, status := a.server.done, a.server.status
	hadServer = a.server.cmd != nil && (status == serverRunning || status == serverStarting)
	a.server.mu.Unlock()
	if hadServer {
		if status == serverRunning {
			a.serverCommand("say The server is restarting for a launcher update. It will be back in about a minute.")
			time.Sleep(3 * time.Second) // long enough to be read
		}
		a.stopServer()
		select {
		case <-done:
		case <-time.After(75 * time.Second):
		}
	}
	a.stopShare() // ShareOnStart stays set, so the new build shares again
	return hadServer, hadShare
}

// watchForUpdates keeps the launcher current by itself: it checks at startup
// and every few hours while left open, installing what it finds.
func (a *App) watchForUpdates() {
	if os.Getenv("MODSYNC_NO_UPDATE") != "" {
		return
	}
	for {
		a.mu.Lock()
		idle := a.update.Status == "" || a.update.Status == "current" || a.update.Status == "error"
		a.mu.Unlock()
		if idle {
			a.checkForUpdate(true)
		}
		time.Sleep(3 * time.Hour)
	}
}
