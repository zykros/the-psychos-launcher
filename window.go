package main

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"time"
)

// The launcher's own window. The interface is a local web page; rather than
// opening it as a tab in the player's browser, it is shown by the Edge (or
// Chrome) engine already on the computer in "app" mode: a plain window with
// no tabs or address bar. Closing that window closes the launcher.

// findAppBrowser returns a Chromium-based browser that supports app windows,
// or "" when there is none (then the default browser is used instead).
func findAppBrowser() string {
	if p := os.Getenv("MODSYNC_BROWSER"); p != "" {
		return p
	}
	var candidates []string
	switch runtime.GOOS {
	case "windows":
		for _, rel := range []string{`Microsoft\Edge\Application\msedge.exe`, `Google\Chrome\Application\chrome.exe`} {
			for _, env := range []string{"ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA"} {
				if d := os.Getenv(env); d != "" {
					candidates = append(candidates, filepath.Join(d, rel))
				}
			}
		}
	case "darwin":
		candidates = []string{
			"/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
			"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
		}
	default:
		for _, name := range []string{"microsoft-edge", "google-chrome", "chromium", "chromium-browser"} {
			if p, err := exec.LookPath(name); err == nil {
				candidates = append(candidates, p)
			}
		}
	}
	for _, c := range candidates {
		if fileExists(c) {
			return c
		}
	}
	return ""
}

// openWindow shows the interface. It reports whether an app window was
// opened; if so, closed is called when the player closes it.
func (a *App) openWindow(url string, closed func()) bool {
	exe := findAppBrowser()
	if exe == "" {
		openBrowser(url)
		return false
	}
	// A profile folder of our own keeps this window separate from the
	// player's normal browser, and makes the process we start be the one
	// that lives exactly as long as the window.
	args := []string{"--app=" + url, "--user-data-dir=" + filepath.Join(a.dir, "window"),
		"--window-size=1000,900", "--no-first-run", "--no-default-browser-check", "--disable-background-mode"}
	args = append(args, strings.Fields(os.Getenv("MODSYNC_BROWSER_ARGS"))...)
	cmd := exec.Command(exe, args...)
	started := time.Now()
	if err := cmd.Start(); err != nil {
		openBrowser(url)
		return false
	}
	go func() {
		cmd.Wait()
		// An instant exit means it handed the page to a window that was
		// already open, not that the player closed anything.
		if time.Since(started) > 4*time.Second {
			closed()
		}
	}()
	return true
}

// ---- one launcher at a time ----

type runningInfo struct {
	URL   string `json:"url"`
	Token string `json:"token"`
}

func (a *App) runningPath() string { return filepath.Join(a.dir, "running.json") }

// showExisting asks a launcher that is already running to bring up its
// window, so starting The Psychos twice never leaves two copies fighting.
func (a *App) readRunning() (runningInfo, bool) {
	var info runningInfo
	data, err := os.ReadFile(a.runningPath())
	ok := err == nil && json.Unmarshal(data, &info) == nil && strings.HasPrefix(info.URL, "http://127.0.0.1:")
	return info, ok
}

func (a *App) showExisting() bool {
	info, ok := a.readRunning()
	if !ok {
		return false
	}
	client := &http.Client{Timeout: 3 * time.Second}
	call := func(method, path string, out any) bool {
		req, _ := http.NewRequest(method, info.URL+path, bytes.NewReader([]byte("{}")))
		req.Header.Set("X-Token", info.Token)
		resp, err := client.Do(req)
		if err != nil {
			return false
		}
		defer resp.Body.Close()
		if out != nil {
			json.NewDecoder(io.LimitReader(resp.Body, 8<<20)).Decode(out)
		}
		return resp.StatusCode == 200
	}
	var st struct {
		Version string `json:"version"`
	}
	if !call("GET", "/api/state", &st) {
		return false // stale file from a launcher that is gone
	}
	// An older launcher still running (perhaps left behind, with no window)
	// must not capture this start: ask it to quit and take over.
	theirs, okT := parseVersion(st.Version)
	ours, okO := parseVersion(version)
	if okT && okO && versionLess(theirs, ours) {
		call("POST", "/api/quit", nil)
		for i := 0; i < 80; i++ { // it may need a moment to stop a server cleanly
			time.Sleep(250 * time.Millisecond)
			if !call("GET", "/api/state", nil) {
				break
			}
		}
		return false
	}
	return call("POST", "/api/show", nil)
}

func (a *App) writeRunning(info runningInfo) {
	os.MkdirAll(a.dir, 0o755)
	data, _ := json.Marshal(info)
	os.WriteFile(a.runningPath(), data, 0o600)
}

// shutdown stops what the launcher is running before it exits: the
// Minecraft server gets time to save its world.
func (a *App) shutdown() {
	a.server.mu.Lock()
	done := a.server.done
	running := a.server.keeper != nil
	a.server.mu.Unlock()
	a.mu.Lock()
	handover := a.handover
	a.mu.Unlock()
	// When the launcher is only restarting into an update, the server is
	// left running for the new launcher to pick up.
	if running && !handover {
		a.stopServer()
		select {
		case <-done:
		case <-time.After(75 * time.Second):
		}
	}
	a.stopShare()
	// After an update the file already describes the build that took over.
	a.mu.Lock()
	own := a.windowURL
	a.mu.Unlock()
	if info, ok := a.readRunning(); !ok || info.URL+"/#"+info.Token == own {
		os.Remove(a.runningPath())
	}
}
