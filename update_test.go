package main

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
)

func TestVersionCompare(t *testing.T) {
	v := func(s string) [3]int { x, _ := parseVersion(s); return x }
	if !versionLess(v("0.2.0"), v("0.10.0")) || versionLess(v("1.0.0"), v("0.9.9")) || versionLess(v("1.2.3"), v("1.2.3")) {
		t.Fatal("version ordering is wrong")
	}
	for _, bad := range []string{"", "1.2", "1.2.x", "v1.2.3", "1.2.3.4", "-1.0.0"} {
		if _, ok := parseVersion(bad); ok {
			t.Errorf("%q should not parse", bad)
		}
	}
}

// Builds a real newer binary, publishes it from a fake release server, and
// checks the updater picks the right release, verifies it and swaps it in.
func TestSelfUpdate(t *testing.T) {
	if assetName() == "" {
		t.Skip("no release build for this platform")
	}
	dir := t.TempDir()
	build := func(ver string) []byte {
		out := filepath.Join(dir, "build-"+ver)
		cmd := exec.Command("go", "build", "-ldflags", "-X main.version="+ver, "-o", out, ".")
		if b, err := cmd.CombinedOutput(); err != nil {
			t.Fatalf("build: %v\n%s", err, b)
		}
		data, _ := os.ReadFile(out)
		return data
	}
	newBin := build("9.9.9")
	sum := sha256.Sum256(newBin)
	sums := hex.EncodeToString(sum[:]) + "  " + assetName() + "\n"

	mux := http.NewServeMux()
	srv := httptest.NewServer(mux)
	defer srv.Close()
	oldAPI, oldPrefix := releasesAPI, downloadPrefix
	releasesAPI, downloadPrefix = srv.URL+"/releases", srv.URL+"/dl/"
	defer func() { releasesAPI, downloadPrefix = oldAPI, oldPrefix }()

	type asset struct {
		Name string `json:"name"`
		URL  string `json:"browser_download_url"`
	}
	type rel struct {
		Tag        string  `json:"tag_name"`
		Draft      bool    `json:"draft"`
		Prerelease bool    `json:"prerelease"`
		Assets     []asset `json:"assets"`
	}
	full := func(tag string) []asset {
		return []asset{{assetName(), srv.URL + "/dl/" + tag + "/bin"}, {checksumsName, srv.URL + "/dl/" + tag + "/sums"}}
	}
	releases := []rel{
		{Tag: "v0.5.0", Assets: full("v0.5.0")},
		{Tag: "v9.9.9", Assets: full("v9.9.9")},
		{Tag: "v10.0.0", Prerelease: true, Assets: full("x")},
		{Tag: "v11.0.0", Draft: true, Assets: full("x")},
		{Tag: "other-v99.0.0", Assets: full("x")},
		{Tag: "v12.0.0", Assets: []asset{{assetName(), "https://evil.example/bin"}, {checksumsName, "https://evil.example/sums"}}},
		{Tag: "v13.0.0", Assets: []asset{{assetName(), srv.URL + "/dl/x/bin"}}}, // no checksums
	}
	mux.HandleFunc("/releases", func(w http.ResponseWriter, r *http.Request) { json.NewEncoder(w).Encode(releases) })
	served := newBin
	mux.HandleFunc("/dl/v9.9.9/bin", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Length", strconv.Itoa(len(served)))
		w.Write(served)
	})
	mux.HandleFunc("/dl/v9.9.9/sums", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte(sums)) })

	info, err := findUpdate(context.Background(), "0.2.0")
	if err != nil || info == nil || info.Version != "9.9.9" {
		t.Fatalf("findUpdate picked %+v, %v", info, err)
	}
	if up, _ := findUpdate(context.Background(), "9.9.9"); up != nil {
		t.Fatalf("no update expected when already current, got %+v", up)
	}

	exe := filepath.Join(dir, "launcher")
	os.WriteFile(exe, []byte("old build"), 0o755)

	// A tampered download is rejected and nothing is left behind.
	served = append([]byte{}, newBin...)
	served[len(served)/2] ^= 0xff
	if _, err := downloadUpdate(exe, info, nil); err == nil || !strings.Contains(err.Error(), "checksum") {
		t.Fatalf("tampered update should fail the checksum, got %v", err)
	}
	if b, _ := os.ReadFile(exe); string(b) != "old build" || exists(newBuildPath(exe)) {
		t.Fatal("a failed update must not touch the current build or leave a partial download")
	}

	served = newBin
	var lastDone, lastTotal int64
	calls := 0
	newPath, err := downloadUpdate(exe, info, func(done, total int64) { calls++; lastDone, lastTotal = done, total })
	if err != nil {
		t.Fatal(err)
	}
	if calls == 0 || lastDone != int64(len(newBin)) || lastTotal != int64(len(newBin)) {
		t.Fatalf("progress should reach the full size: %d calls, %d of %d", calls, lastDone, lastTotal)
	}
	if b, _ := os.ReadFile(exe); string(b) != "old build" {
		t.Fatal("downloading must not replace the running build yet")
	}
	if err := swapUpdate(exe, newPath); err != nil {
		t.Fatal(err)
	}
	out, err := exec.Command(exe, "version").Output()
	if err != nil || strings.TrimSpace(string(out)) != "9.9.9" {
		t.Fatalf("updated build reports %q, %v", out, err)
	}
	if b, _ := os.ReadFile(oldBuildPath(exe)); string(b) != "old build" || exists(newPath) {
		t.Fatal("the previous build should be moved aside (for the new one to delete) and the download consumed")
	}
	// An update that then cannot be started is undone: the previous build
	// goes back in place.
	if err := undoSwap(exe); err != nil {
		t.Fatal(err)
	}
	if b, _ := os.ReadFile(exe); string(b) != "old build" || exists(oldBuildPath(exe)) {
		t.Fatal("undoing an update should restore the previous build")
	}
	os.Remove(exe) // as if antivirus had deleted the new file and nothing was kept
	if err := undoSwap(exe); err == nil {
		t.Fatal("undo with nothing to restore should say so")
	}
	if newBuildPath(`C:\x\ThePsychos-windows.exe`) != `C:\x\ThePsychos-windows.new.exe` || newBuildPath("/x/launcher") != "/x/launcher.new" {
		t.Fatal("download file naming is off")
	}
}

func TestAutoSync(t *testing.T) {
	hostDir := t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a1")
	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Live", GameDir: hostDir, Loader: "vanilla", Minecraft: "1.21.1"}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	srv := httptest.NewServer(shareHandler(cfg, sc))

	mc := t.TempDir()
	a := &App{dir: t.TempDir(), scanner: sc}
	a.set.MinecraftDir = mc
	jp, err := a.join(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	id := jp.ID
	a.set.Packs = append(a.set.Packs, JoinedPack{ID: "gone", Name: "Gone", URL: "http://127.0.0.1:1/pack.json"})

	note, err := a.autoSync(Progress{})
	if err == nil || !strings.Contains(err.Error(), "Gone: ") || !strings.Contains(err.Error(), "may be out of date") || strings.Contains(err.Error(), "Live: ") {
		t.Fatalf("autoSync: %q, %v", note, err)
	}
	mod := filepath.Join(a.instanceDir(id), "mods", "a.jar")
	if read(t, mod) != "a1" {
		t.Fatal("pack not synced")
	}
	profiles := filepath.Join(mc, "launcher_profiles.json")
	before := read(t, profiles)

	// With only reachable hosts left, the startup sync succeeds again.
	a.set.Packs = a.set.Packs[:1]

	// Host changes a mod; reopening the app picks it up without touching an
	// already-correct launcher profile.
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a2!")
	if _, err := a.autoSync(Progress{}); err != nil {
		t.Fatal(err)
	}
	if read(t, mod) != "a2!" {
		t.Fatal("update not picked up")
	}
	if read(t, profiles) != before {
		t.Fatal("auto-sync should not rewrite an unchanged launcher profile")
	}

	// Host goes offline: the mods stay as they were, and it is reported as
	// a failure so nobody assumes they are current.
	srv.Close()
	note, err = a.autoSync(Progress{})
	if err == nil || !strings.Contains(err.Error(), "Live: ") || read(t, mod) != "a2!" {
		t.Fatalf("offline autoSync should fail and keep the mods: %q, %v", note, err)
	}
}
