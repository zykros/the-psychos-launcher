package main

import (
	"bytes"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
)

// fakePsychoFeed stands in for the Psycho Tokens release folder on GitHub.
type fakePsychoFeed struct {
	srv      *httptest.Server
	latest   psychoTokensRelease
	jar      []byte
	corrupt  bool
	down     bool
	requests atomic.Int32
}

func psychoJar(t *testing.T, path, version string) []byte {
	t.Helper()
	writeZip(t, path, map[string]string{"fabric.mod.json": `{"schemaVersion":1,"id":"psychotokens","version":"` + version + `","environment":"*"}`})
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return data
}

func newFakePsychoFeed(t *testing.T, version string) *fakePsychoFeed {
	f := &fakePsychoFeed{}
	f.jar = psychoJar(t, filepath.Join(t.TempDir(), "new.jar"), version)
	sum := sha512.Sum512(f.jar)
	f.latest = psychoTokensRelease{Version: version, File: "psychotokens-" + version + ".jar", SHA512: hex.EncodeToString(sum[:]), Size: int64(len(f.jar)), Minecraft: "1.21.1"}
	f.srv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		f.requests.Add(1)
		switch {
		case f.down:
			http.Error(w, "down", http.StatusBadGateway)
		case r.URL.Path == "/release/latest.json":
			json.NewEncoder(w).Encode(f.latest)
		case r.URL.Path == "/release/"+f.latest.File && f.corrupt:
			w.Write([]byte("not the jar"))
		case r.URL.Path == "/release/"+f.latest.File:
			w.Write(f.jar)
		default:
			http.NotFound(w, r)
		}
	}))
	t.Cleanup(f.srv.Close)
	old := psychoTokensFeed
	psychoTokensFeed = f.srv.URL + "/release/"
	t.Cleanup(func() { psychoTokensFeed = old })
	return f
}

func TestPsychoTokensUpdate(t *testing.T) {
	mr := newFakeModrinth(t)
	mr.add("sodium", "1.0", "sodium-1.0.jar", "sodium one")
	feed := newFakePsychoFeed(t, "1.2.1")
	a, game := hostApp(t, mr)
	write(t, filepath.Join(game, "mods", "sodium-1.0.jar"), "sodium one")

	// A pack without the mod is not offered it, and GitHub is not asked.
	if ups, err := a.modUpdates(); err != nil || len(ups) != 0 || feed.requests.Load() != 0 {
		t.Fatalf("without the mod: %+v %v (%d requests)", ups, err, feed.requests.Load())
	}

	oldJar := filepath.Join(game, "mods", "psychotokens-1.2.0.jar")
	oldData := psychoJar(t, oldJar, "1.2.0")

	// GitHub cannot be reached: the check fails instead of saying "up to date".
	feed.down = true
	if _, err := a.modUpdates(); err == nil || !strings.Contains(err.Error(), "Psycho Tokens") {
		t.Fatalf("feed down: %v", err)
	}
	feed.down = false

	ups, err := a.modUpdates()
	if err != nil {
		t.Fatal(err)
	}
	if len(ups) != 1 || ups[0].File != "psychotokens-1.2.0.jar" || ups[0].From != "1.2.0" || ups[0].To != "1.2.1" || ups[0].NewFile != "psychotokens-1.2.1.jar" {
		t.Fatalf("updates = %+v", ups)
	}

	// A download that does not match leaves the old jar alone.
	feed.corrupt = true
	if _, err := a.applyModUpdates(nil, Progress{}); err == nil || !strings.Contains(err.Error(), "did not match") {
		t.Fatalf("corrupt download: %v", err)
	}
	if !exists(oldJar) || exists(filepath.Join(game, "mods", "psychotokens-1.2.1.jar")) {
		t.Fatal("a failed update changed the mods folder")
	}
	feed.corrupt = false

	if done, err := a.applyModUpdates([]string{"psychotokens-1.2.0.jar"}, Progress{}); err != nil || len(done) != 1 {
		t.Fatalf("update: %v %v", done, err)
	}
	if got, _ := os.ReadFile(filepath.Join(game, "mods", "psychotokens-1.2.1.jar")); !bytes.Equal(got, feed.jar) || exists(oldJar) {
		t.Fatal("the old jar was not replaced by the new one")
	}
	if ups, err := a.modUpdates(); err != nil || len(ups) != 0 {
		t.Fatalf("after updating: %+v %v", ups, err)
	}

	// Undo puts the old jar back.
	if _, err := a.undoModUpdate(); err != nil {
		t.Fatal(err)
	}
	if got, _ := os.ReadFile(oldJar); !bytes.Equal(got, oldData) || exists(filepath.Join(game, "mods", "psychotokens-1.2.1.jar")) {
		t.Fatal("undo did not bring the old jar back")
	}

	// A version made for another Minecraft, an older version, or a file name
	// that is not a Psycho Tokens jar is never offered.
	for name, change := range map[string]func(*psychoTokensRelease){
		"other minecraft": func(r *psychoTokensRelease) { r.Minecraft = "1.21.4" },
		"older":           func(r *psychoTokensRelease) { r.Version = "1.1.0" },
		"same":            func(r *psychoTokensRelease) { r.Version = "1.2.0" },
	} {
		saved := feed.latest
		change(&feed.latest)
		if ups, err := a.modUpdates(); err != nil || len(ups) != 0 {
			t.Errorf("%s: %+v %v", name, ups, err)
		}
		feed.latest = saved
	}
	for _, bad := range []string{"../evil.jar", "other-1.0.jar", "psychotokens-1.3.0.jar/../../x.jar"} {
		saved := feed.latest
		feed.latest.File = bad
		if _, err := a.modUpdates(); err == nil {
			t.Errorf("file %q was accepted", bad)
		}
		feed.latest = saved
	}
	if psychoTokensSourceOK("https://cdn.example.com/psychotokens-1.2.1.jar") || psychoTokensSourceOK(psychoTokensFeed+"x/psychotokens-1.2.1.jar") {
		t.Error("downloads from elsewhere are accepted")
	}
}
