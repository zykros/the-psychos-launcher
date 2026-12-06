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
	latest   ownModRelease
	jar      []byte
	corrupt  bool
	down     bool
	requests atomic.Int32
	others   map[string]fakeOwnRelease // by repository folder
}

type fakeOwnRelease struct {
	latest ownModRelease
	jar    []byte
}

func ownJar(t *testing.T, path, id, version string) []byte {
	t.Helper()
	writeZip(t, path, map[string]string{"fabric.mod.json": `{"schemaVersion":1,"id":"` + id + `","version":"` + version + `","environment":"*"}`})
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return data
}

// publish puts a release of another of the owner's mods on the stand-in.
func (f *fakePsychoFeed) publish(t *testing.T, folder, id, file, version string) []byte {
	jar := ownJar(t, filepath.Join(t.TempDir(), "new.jar"), id, version)
	sum := sha512.Sum512(jar)
	if f.others == nil {
		f.others = map[string]fakeOwnRelease{}
	}
	f.others[folder] = fakeOwnRelease{ownModRelease{Version: version, File: file, SHA512: hex.EncodeToString(sum[:]), Size: int64(len(jar)), Minecraft: "1.21.1"}, jar}
	return jar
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
	f.latest = ownModRelease{Version: version, File: "psychotokens-" + version + ".jar", SHA512: hex.EncodeToString(sum[:]), Size: int64(len(f.jar)), Minecraft: "1.21.1"}
	f.srv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		f.requests.Add(1)
		switch {
		case f.down:
			http.Error(w, "down", http.StatusBadGateway)
		case strings.HasSuffix(r.URL.Path, "/release/latest.json") && r.URL.Path != "/psycho-tokens-mod/release/latest.json":
			if o, ok := f.others[strings.TrimSuffix(strings.TrimPrefix(r.URL.Path, "/"), "/release/latest.json")]; ok {
				json.NewEncoder(w).Encode(o.latest)
			} else {
				http.NotFound(w, r)
			}
		case r.URL.Path == "/psycho-tokens-mod/release/latest.json":
			json.NewEncoder(w).Encode(f.latest)
		case r.URL.Path == "/psycho-tokens-mod/release/"+f.latest.File && f.corrupt:
			w.Write([]byte("not the jar"))
		case r.URL.Path == "/psycho-tokens-mod/release/"+f.latest.File:
			w.Write(f.jar)
		default:
			for folder, o := range f.others {
				if r.URL.Path == "/"+folder+"/release/"+o.latest.File {
					w.Write(o.jar)
					return
				}
			}
			http.NotFound(w, r)
		}
	}))
	t.Cleanup(f.srv.Close)
	old := ownModsBase
	ownModsBase = f.srv.URL + "/"
	t.Cleanup(func() { ownModsBase = old })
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
	for name, change := range map[string]func(*ownModRelease){
		"other minecraft": func(r *ownModRelease) { r.Minecraft = "1.21.4" },
		"older":           func(r *ownModRelease) { r.Version = "1.1.0" },
		"same":            func(r *ownModRelease) { r.Version = "1.2.0" },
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
	if ownModSourceOK("https://cdn.example.com/psychotokens-1.2.1.jar") || ownModSourceOK(ownMods[0].feed()+"x/psychotokens-1.2.1.jar") ||
		ownModSourceOK(ownMods[0].feed()+"psycho-tensura-decor-1.0.0.jar") || !ownModSourceOK(ownMods[0].feed()+"psychotokens-1.2.1.jar") {
		t.Error("downloads from elsewhere are accepted")
	}
}

// Every one of the owner's own mods that the pack has is offered its newer
// version, each from its own folder, and several can be updated together.
func TestOwnModsUpdate(t *testing.T) {
	mr := newFakeModrinth(t)
	feed := newFakePsychoFeed(t, "1.2.1")
	a, game := hostApp(t, mr)
	type row struct{ folder, id, prefix, have, next string }
	rows := []row{
		{"psycho-tensura-nether-overhaul", "psycho_nether", "psycho-tensura-nether-overhaul", "1.17.0", "1.18.0"},
		{"tensura-skill-extras-mod", "tensura_skill_extras", "tensura-skill-extras", "1.1.0", "1.2.0"},
		{"psycho-tensura-decor", "psycho_decor", "psycho-tensura-decor", "1.2.0", "1.2.0"}, // already the newest
		{"tensura-living-world", "living_world", "tensura-living-world", "1.0.0", "1.0.0"}, // likewise
		{"psycho-tensura-living-armor", "psycho_living_armor", "psycho-tensura-living-armor", "1.0.0", "1.0.0"},
	}
	jars := map[string][]byte{}
	for _, r := range rows {
		jars[r.id] = feed.publish(t, r.folder, r.id, r.prefix+"-"+r.next+".jar", r.next)
		ownJar(t, filepath.Join(game, "mods", r.prefix+"-"+r.have+".jar"), r.id, r.have)
	}
	if len(ownMods) != len(rows)+1 {
		t.Fatalf("this test knows %d of the %d mods", len(rows)+1, len(ownMods))
	}
	for _, m := range ownMods {
		if _, err := os.Stat(filepath.Join(m.Folder, "release", "latest.json")); err != nil {
			t.Errorf("%s: no %s/release/latest.json in the repository", m.Name, m.Folder)
		}
	}

	ups, err := a.modUpdates()
	if err != nil {
		t.Fatal(err)
	}
	if len(ups) != 2 || ups[0].NewFile != "psycho-tensura-nether-overhaul-1.18.0.jar" || ups[0].From != "1.17.0" ||
		ups[1].NewFile != "tensura-skill-extras-1.2.0.jar" || ups[1].From != "1.1.0" {
		t.Fatalf("updates = %+v", ups)
	}
	if done, err := a.applyModUpdates(nil, Progress{}); err != nil || len(done) != 2 {
		t.Fatalf("update: %v %v", done, err)
	}
	for _, r := range rows[:2] {
		if got, _ := os.ReadFile(filepath.Join(game, "mods", r.prefix+"-"+r.next+".jar")); !bytes.Equal(got, jars[r.id]) || exists(filepath.Join(game, "mods", r.prefix+"-"+r.have+".jar")) {
			t.Errorf("%s was not replaced by its new jar", r.id)
		}
	}
	if ups, err := a.modUpdates(); err != nil || len(ups) != 0 {
		t.Fatalf("after updating: %+v %v", ups, err)
	}

	// One mod's feed naming another mod's jar is refused, and says which mod.
	o := feed.others["tensura-skill-extras-mod"]
	o.latest.Version, o.latest.File = "9.0.0", "psychotokens-9.0.0.jar"
	feed.others["tensura-skill-extras-mod"] = o
	if _, err := a.modUpdates(); err == nil || !strings.Contains(err.Error(), "Tensura Skill Extras") {
		t.Fatalf("a wrong file name: %v", err)
	}
}
