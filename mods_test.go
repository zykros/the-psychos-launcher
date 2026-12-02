package main

import (
	"crypto/sha1"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

// fakeModrinth stands in for Modrinth: it knows a few projects, each with
// versions, and serves their files.
type fakeModrinth struct {
	t        *testing.T
	srv      *httptest.Server
	files    map[string]string      // file name -> content
	versions map[string][]mrVersion // project -> versions
	corrupt  map[string]bool        // file names served with the wrong content
	hidden   map[string]bool        // projects that search does not show
}

func newFakeModrinth(t *testing.T) *fakeModrinth {
	f := &fakeModrinth{t: t, files: map[string]string{}, versions: map[string][]mrVersion{}, corrupt: map[string]bool{}, hidden: map[string]bool{}}
	mux := http.NewServeMux()
	byHash := func() map[string]mrVersion {
		out := map[string]mrVersion{}
		for _, vs := range f.versions {
			for _, v := range vs {
				out[v.Files[0].Hashes["sha1"]] = v
			}
		}
		return out
	}
	hashesOf := func(r *http.Request) []string {
		var body struct {
			Hashes []string `json:"hashes"`
		}
		json.NewDecoder(r.Body).Decode(&body)
		return body.Hashes
	}
	mux.HandleFunc("/v2/version_files", func(w http.ResponseWriter, r *http.Request) {
		known, out := byHash(), map[string]mrVersion{}
		for _, h := range hashesOf(r) {
			if v, ok := known[h]; ok {
				out[h] = v
			}
		}
		json.NewEncoder(w).Encode(out)
	})
	mux.HandleFunc("/v2/version_files/update", func(w http.ResponseWriter, r *http.Request) {
		known, out := byHash(), map[string]mrVersion{}
		for _, h := range hashesOf(r) {
			if v, ok := known[h]; ok {
				vs := f.versions[v.ProjectID]
				out[h] = vs[len(vs)-1] // the newest
			}
		}
		json.NewEncoder(w).Encode(out)
	})
	mux.HandleFunc("/v2/search", func(w http.ResponseWriter, r *http.Request) {
		if !strings.Contains(r.URL.Query().Get("facets"), "versions:1.21.1") || !strings.Contains(r.URL.Query().Get("facets"), "categories:fabric") {
			t.Errorf("search did not ask for the pack's version and loader: %s", r.URL.RawQuery)
		}
		type hit struct {
			ProjectID string `json:"project_id"`
			Title     string `json:"title"`
			IconURL   string `json:"icon_url"`
		}
		var hits []hit
		for id := range f.versions {
			if strings.Contains(id, r.URL.Query().Get("query")) && !f.hidden[id] {
				hits = append(hits, hit{id, strings.ToUpper(id), "http://evil.example/icon.png"})
			}
		}
		json.NewEncoder(w).Encode(map[string]any{"hits": hits})
	})
	mux.HandleFunc("/v2/project/", func(w http.ResponseWriter, r *http.Request) {
		id := strings.TrimPrefix(r.URL.Path, "/v2/project/")
		if v := strings.TrimSuffix(id, "/version"); v != id {
			json.NewEncoder(w).Encode(f.versions[v])
			return
		}
		// One project by name, as for a mod hidden from search.
		if len(f.versions[id]) == 0 && !f.hidden[id] {
			http.NotFound(w, r)
			return
		}
		loaders := []string{"fabric"}
		if id == "forgeonly" {
			loaders = []string{"forge"}
		}
		json.NewEncoder(w).Encode(map[string]any{"id": id, "title": strings.ToUpper(id), "project_type": "mod",
			"loaders": loaders, "game_versions": []string{"1.20.1", "1.21.1"}, "icon_url": "http://evil.example/icon.png"})
	})
	mux.HandleFunc("/dl/", func(w http.ResponseWriter, r *http.Request) {
		name := strings.TrimPrefix(r.URL.Path, "/dl/")
		if f.corrupt[name] {
			io.WriteString(w, "not what was promised")
			return
		}
		io.WriteString(w, f.files[name])
	})
	f.srv = httptest.NewServer(mux)
	t.Cleanup(f.srv.Close)
	old := modSourceOK
	modSourceOK = func(u string) bool { return strings.HasPrefix(u, f.srv.URL+"/dl/") }
	t.Cleanup(func() { modSourceOK = old })
	return f
}

// add registers a version of a project; later calls are newer versions.
func (f *fakeModrinth) add(project, number, file, content string, requires ...string) {
	s1, s5 := sha1.Sum([]byte(content)), sha512.Sum512([]byte(content))
	v := mrVersion{ID: project + "-" + number, ProjectID: project, VersionNumber: number, VersionType: "release",
		Published: time.Date(2025, 1, 1+len(f.versions[project]), 0, 0, 0, 0, time.UTC),
		Files: []mrFileInfo{{URL: f.srv.URL + "/dl/" + file, Filename: file, Primary: true, Size: int64(len(content)),
			Hashes: map[string]string{"sha1": hex.EncodeToString(s1[:]), "sha512": hex.EncodeToString(s5[:])}}}}
	for _, r := range requires {
		v.Dependencies = append(v.Dependencies, struct {
			ProjectID string `json:"project_id"`
			VersionID string `json:"version_id"`
			Type      string `json:"dependency_type"`
		}{ProjectID: r, Type: "required"})
	}
	f.files[file] = content
	f.versions[project] = append(f.versions[project], v)
}

func hostApp(t *testing.T, f *fakeModrinth) (*App, string) {
	game := t.TempDir()
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.scanner.ModrinthAPI = f.srv.URL
	a.set.Host = HostConfig{ID: "p1", Name: "P", GameDir: game, Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9"}
	return a, game
}

func TestModUpdates(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("sodium", "1.0", "sodium-1.0.jar", "sodium one")
	f.add("sodium", "1.1", "sodium-1.1.jar", "sodium one point one")
	f.add("lithium", "2.0", "lithium-2.0.jar", "lithium two")
	a, game := hostApp(t, f)
	write(t, filepath.Join(game, "mods", "sodium-1.0.jar"), "sodium one")
	write(t, filepath.Join(game, "mods", "lithium-2.0.jar"), "lithium two")
	write(t, filepath.Join(game, "mods", "my-own.jar"), "not on modrinth")

	if _, err := a.applyModUpdates(nil, Progress{}); err == nil {
		t.Fatal("updating before checking should be refused")
	}
	ups, err := a.modUpdates()
	if err != nil {
		t.Fatal(err)
	}
	if len(ups) != 1 || ups[0].File != "sodium-1.0.jar" || ups[0].From != "1.0" || ups[0].To != "1.1" || ups[0].NewFile != "sodium-1.1.jar" {
		t.Fatalf("updates = %+v", ups)
	}

	// A download that does not match its hash must leave the old mod alone.
	f.corrupt["sodium-1.1.jar"] = true
	if _, err := a.applyModUpdates(nil, Progress{}); err == nil || !strings.Contains(err.Error(), "did not match") {
		t.Fatalf("corrupt download: %v", err)
	}
	if !exists(filepath.Join(game, "mods", "sodium-1.0.jar")) || exists(filepath.Join(game, "mods", "sodium-1.1.jar")) {
		t.Fatal("a failed update changed the mods folder")
	}
	if left, _ := filepath.Glob(filepath.Join(game, "mods", "*.part")); len(left) != 0 {
		t.Fatalf("left behind %v", left)
	}

	f.corrupt["sodium-1.1.jar"] = false
	done, err := a.applyModUpdates([]string{"sodium-1.0.jar"}, Progress{})
	if err != nil || len(done) != 1 {
		t.Fatalf("update: %v %v", done, err)
	}
	if exists(filepath.Join(game, "mods", "sodium-1.0.jar")) || read(t, filepath.Join(game, "mods", "sodium-1.1.jar")) != "sodium one point one" {
		t.Fatal("the mod was not replaced by its newer version")
	}
	if !exists(filepath.Join(game, "mods", "my-own.jar")) || !exists(filepath.Join(game, "mods", "lithium-2.0.jar")) {
		t.Fatal("other mods were touched")
	}
	if ups, err := a.modUpdates(); err != nil || len(ups) != 0 {
		t.Fatalf("after updating: %+v %v", ups, err)
	}

	// The update can be undone: the old version comes back, the new one goes.
	if n := len(readModUndo(game).Pairs); n != 1 {
		t.Fatalf("undo record has %d entries", n)
	}
	if n, err := a.undoModUpdate(); err != nil || n != 1 {
		t.Fatalf("undo: %d %v", n, err)
	}
	if read(t, filepath.Join(game, "mods", "sodium-1.0.jar")) != "sodium one" || exists(filepath.Join(game, "mods", "sodium-1.1.jar")) || exists(filepath.Join(game, modUndoDir)) {
		t.Fatal("undo did not put the previous version back")
	}
	if _, err := a.undoModUpdate(); err == nil {
		t.Fatal("nothing left to undo")
	}
}

func TestAddMod(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("fabric-api", "0.100", "fabric-api-0.100.jar", "api")
	f.add("cloth", "15", "cloth-15.jar", "cloth")
	f.add("minimap", "3.0", "minimap-3.0.jar", "map", "fabric-api", "cloth")
	a, game := hostApp(t, f)
	write(t, filepath.Join(game, "mods", "fabric-api-0.100.jar"), "api") // already there

	hits, err := a.searchMods("m")
	if err != nil {
		t.Fatal(err)
	}
	seen := map[string]ModHit{}
	for _, h := range hits {
		seen[h.ID] = h
	}
	if len(seen) != 1 || seen["minimap"].Title != "MINIMAP" || seen["minimap"].Installed || seen["minimap"].Icon != "" {
		t.Fatalf("search = %+v", hits)
	}
	if hits, _ := a.searchMods("fabric"); len(hits) != 1 || !hits[0].Installed {
		t.Fatalf("an installed mod should be marked: %+v", hits)
	}

	added, err := a.addMod("minimap", Progress{})
	if err != nil {
		t.Fatal(err)
	}
	if strings.Join(added, ",") != "minimap-3.0.jar,cloth-15.jar" {
		t.Fatalf("added = %v", added)
	}
	if read(t, filepath.Join(game, "mods", "cloth-15.jar")) != "cloth" || read(t, filepath.Join(game, "mods", "minimap-3.0.jar")) != "map" {
		t.Fatal("files not written")
	}
	if _, err := a.addMod("minimap", Progress{}); err == nil || !strings.Contains(err.Error(), "already") {
		t.Fatalf("adding twice: %v", err)
	}
	if _, err := a.addMod("../etc", Progress{}); err == nil {
		t.Fatal("a bad id should be refused")
	}

	// Removing a mod moves it out of the pack without deleting it.
	if list, err := a.installedMods(); err != nil || len(list) != 3 || list[0].File != "cloth-15.jar" {
		t.Fatalf("installed = %+v %v", list, err)
	}
	if err := a.removeMod("cloth-15.jar"); err != nil {
		t.Fatal(err)
	}
	if exists(filepath.Join(game, "mods", "cloth-15.jar")) || !exists(filepath.Join(game, "mods-removed", "cloth-15.jar")) {
		t.Fatal("the removed mod should be in mods-removed")
	}
	if a.removeMod("../settings.json") == nil || a.removeMod("cloth-15.jar") == nil {
		t.Fatal("bad or missing names should be refused")
	}

	// A mod whose requirement has no fitting version adds nothing at all.
	f.add("needy", "1", "needy-1.jar", "needy", "ghost")
	if _, err := a.addMod("needy", Progress{}); err == nil {
		t.Fatal("expected an error")
	}
	if exists(filepath.Join(game, "mods", "needy-1.jar")) {
		t.Fatal("a mod was added without what it requires")
	}
}

func TestCrashReport(t *testing.T) {
	dir := t.TempDir()
	if crashInfo(dir) != nil {
		t.Fatal("no report expected")
	}
	old := filepath.Join(dir, "crash-reports", "crash-2025-01-01_10.00.00-client.txt")
	write(t, old, "old")
	os.Chtimes(old, time.Now().Add(-time.Hour), time.Now().Add(-time.Hour))
	var trace []string
	for i := 0; i < 30; i++ {
		trace = append(trace, "\tat net.example.Thing.method"+string(rune('a'+i%26))+"(Thing.java:1)")
	}
	write(t, filepath.Join(dir, "crash-reports", "crash-2025-01-02_10.00.00-client.txt"),
		"---- Minecraft Crash Report ----\r\n// Oops.\r\n\r\nTime: 2025-01-02\r\nDescription: Rendering screen\r\n\r\njava.lang.NullPointerException: boom\r\n"+
			strings.Join(trace, "\r\n")+"\r\n\r\nA detailed walkthrough of the error follows:\r\n-- Head --\r\nsecret detail\r\n\tSuspected Mods: \r\n\t\tBadMod (badmod), Version: 1.0\r\n\r\n-- System Details --\r\n")
	rep, err := readCrash(dir)
	if err != nil {
		t.Fatal(err)
	}
	if rep.File != "crash-2025-01-02_10.00.00-client.txt" {
		t.Fatalf("picked %s", rep.File)
	}
	s := rep.Summary
	if !strings.HasPrefix(s, "Description: Rendering screen") || !strings.Contains(s, "NullPointerException: boom") ||
		strings.Contains(s, "secret detail") || strings.Count(s, "\tat ") != 12 || !strings.Contains(s, "BadMod (badmod)") {
		t.Fatalf("summary:\n%s", s)
	}
	if !strings.Contains(rep.Text, "secret detail") {
		t.Fatal("the full text should be whole")
	}
}

// A pack whose mods were updated can be put back to its own versions
// without the pack file, from what Modrinth knows.
func TestRestorePackVersions(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("sodium", "1.0", "sodium-1.0.jar", "sodium one")
	f.add("sodium", "1.1", "sodium-1.1.jar", "sodium one point one")
	f.add("lithium", "2.0", "lithium-2.0.jar", "lithium two")
	a, game := hostApp(t, f)
	write(t, filepath.Join(game, ".psychos-pack.json"), `{"Files":["mods/sodium-1.0.jar","mods/lithium-2.0.jar","config/x.toml"]}`)
	write(t, filepath.Join(game, "mods", "sodium-1.1.jar"), "sodium one point one") // updated since
	write(t, filepath.Join(game, "mods", "lithium-2.0.jar"), "lithium two")
	write(t, filepath.Join(game, "mods", "my-own.jar"), "mine")
	if got := packOriginals(game); len(got) != 1 || got[0] != "sodium-1.0.jar" {
		t.Fatalf("changed = %v", got)
	}
	n, err := a.restorePackVersions(Progress{})
	if err != nil || n != 1 {
		t.Fatalf("restore: %d %v", n, err)
	}
	if read(t, filepath.Join(game, "mods", "sodium-1.0.jar")) != "sodium one" || exists(filepath.Join(game, "mods", "sodium-1.1.jar")) ||
		!exists(filepath.Join(game, "mods-replaced", "sodium-1.1.jar")) || !exists(filepath.Join(game, "mods", "my-own.jar")) {
		t.Fatal("the pack's version was not put back cleanly")
	}
	if len(packOriginals(game)) != 0 {
		t.Fatal("nothing should be left to restore")
	}
	if _, err := a.restorePackVersions(Progress{}); err == nil {
		t.Fatal("a second restore has nothing to do")
	}
}

// A newer version that needs a mod the old one did not brings it along.
func TestUpdateBringsNewRequirements(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("config-lib", "1", "config-lib-1.jar", "lib")
	f.add("jei", "19.51", "jei-19.51.jar", "jei old")
	f.add("jei", "19.76", "jei-19.76.jar", "jei new", "config-lib")
	a, game := hostApp(t, f)
	write(t, filepath.Join(game, "mods", "jei-19.51.jar"), "jei old")
	if _, err := a.modUpdates(); err != nil {
		t.Fatal(err)
	}
	var log []string
	if _, err := a.applyModUpdates(nil, Progress{Log: func(s string) { log = append(log, s) }}); err != nil {
		t.Fatal(err)
	}
	if read(t, filepath.Join(game, "mods", "config-lib-1.jar")) != "lib" || !exists(filepath.Join(game, "mods", "jei-19.76.jar")) {
		t.Fatalf("the newly required mod was not added:\n%s", strings.Join(log, "\n"))
	}
	if !strings.Contains(strings.Join(log, "\n"), "Added config-lib-1.jar, which jei-19.76.jar now needs") {
		t.Fatalf("log:\n%s", strings.Join(log, "\n"))
	}
}

// Installing a pack again sets aside other versions of the pack's own mods
// (the way back after an update that broke things), and nothing else.
func TestSetAsideOtherVersions(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("sodium", "1.0", "sodium-1.0.jar", "sodium one")
	f.add("sodium", "1.1", "sodium-1.1.jar", "sodium one point one")
	f.add("cloth", "15", "cloth-15.jar", "cloth")
	a, game := hostApp(t, f)
	write(t, filepath.Join(game, "mods", "sodium-1.0.jar"), "sodium one")           // the pack's version
	write(t, filepath.Join(game, "mods", "sodium-1.1.jar"), "sodium one point one") // left by an update
	write(t, filepath.Join(game, "mods", "cloth-15.jar"), "cloth")                  // added by the player
	write(t, filepath.Join(game, "mods", "my-own.jar"), "mine")
	wanted := map[string]bool{"mods/sodium-1.0.jar": true}
	tasks := []dlTask{{URL: "https://cdn.modrinth.com/data/sodium/versions/abc/sodium-1.0.jar", Dst: filepath.Join(game, "mods", "sodium-1.0.jar")}}
	if n := a.setAsideOtherVersions(game, wanted, tasks); n != 1 {
		t.Fatalf("moved %d", n)
	}
	if exists(filepath.Join(game, "mods", "sodium-1.1.jar")) || !exists(filepath.Join(game, "mods-replaced", "sodium-1.1.jar")) {
		t.Fatal("the other version should have been set aside")
	}
	for _, keep := range []string{"sodium-1.0.jar", "cloth-15.jar", "my-own.jar"} {
		if !exists(filepath.Join(game, "mods", keep)) {
			t.Fatalf("%s should have been left alone", keep)
		}
	}
}

// A mod its author hid from search can still be found by its Modrinth
// address or exact name, and a mod that has moved on to a long run of betas
// is added at its newest beta, not at the release it left behind.
func TestAddHiddenModAndBetaLine(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("dragons", "1.1", "dragons-1.1.jar", "old dragons")
	f.add("dragons", "2.0-beta.1", "dragons-2.0-beta.1.jar", "new dragons")
	f.add("minimap", "3.0", "minimap-3.0.jar", "map")
	f.add("minimap", "3.1-beta", "minimap-3.1-beta.jar", "map beta")
	f.add("bridge", "1", "bridge-1.jar", "bridge", "dragons")
	f.add("forgeonly", "1", "forgeonly-1.jar", "forge")
	f.hidden["dragons"], f.hidden["forgeonly"] = true, true
	beta := func(project string, after time.Duration) {
		vs := f.versions[project]
		vs[1].VersionType, vs[1].Published = "beta", vs[0].Published.Add(after)
	}
	beta("dragons", 200*24*time.Hour)
	beta("minimap", 10*24*time.Hour)
	a, game := hostApp(t, f)

	if hits, err := a.searchMods("drag"); err != nil || len(hits) != 0 {
		t.Fatalf("a hidden mod should not turn up in a plain search: %+v %v", hits, err)
	}
	for _, q := range []string{"dragons", "https://modrinth.com/mod/dragons", "modrinth.com/mod/dragons/version/2.0-beta.1", "https://modrinth.com/mod/dragons?x=1"} {
		hits, err := a.searchMods(q)
		if err != nil || len(hits) != 1 || hits[0].ID != "dragons" || hits[0].Title != "DRAGONS" || hits[0].Installed || hits[0].Icon != "" {
			t.Fatalf("searchMods(%q) = %+v %v", q, hits, err)
		}
	}
	// A name search already shows is not listed twice.
	if hits, err := a.searchMods("minimap"); err != nil || len(hits) != 1 {
		t.Fatalf("minimap = %+v %v", hits, err)
	}
	if _, err := a.searchMods("https://modrinth.com/mod/forgeonly"); err == nil || !strings.Contains(err.Error(), "no version for fabric 1.21.1") {
		t.Fatalf("a mod for another loader: %v", err)
	}
	if _, err := a.searchMods("https://modrinth.com/mod/nothing-here"); err == nil {
		t.Fatal("an address of no mod should say so")
	}
	if hits, err := a.searchMods("https://evil.example/mod/dragons"); err != nil || len(hits) != 0 {
		t.Fatalf("only Modrinth addresses are looked up: %+v %v", hits, err)
	}
	// "and" where the mod's name has none still finds it.
	if hits, err := a.searchMods("the bridge and"); err != nil || len(hits) != 1 || hits[0].ID != "bridge" {
		t.Fatalf("small words should be dropped when nothing is found: %+v %v", hits, err)
	}

	// The add-on brings the mod it needs, at the beta its line has moved to.
	added, err := a.addMod("bridge", Progress{})
	if err != nil || strings.Join(added, ",") != "bridge-1.jar,dragons-2.0-beta.1.jar" {
		t.Fatalf("added = %v %v", added, err)
	}
	if read(t, filepath.Join(game, "mods", "dragons-2.0-beta.1.jar")) != "new dragons" {
		t.Fatal("the beta was not written")
	}
	if hits, _ := a.searchMods("dragons"); len(hits) != 1 || !hits[0].Installed {
		t.Fatalf("once added it should be marked: %+v", hits)
	}
	// A beta only days ahead of a release does not win.
	if added, err := a.addMod("minimap", Progress{}); err != nil || strings.Join(added, ",") != "minimap-3.0.jar" {
		t.Fatalf("added = %v %v", added, err)
	}
}

// A well-known mod that Modrinth hides from search is found by its everyday
// name, however that is spelled, and listed with what search did find.
func TestSearchFindsUnlistedModByEverydayName(t *testing.T) {
	f := newFakeModrinth(t)
	f.add("iceandfire-ce", "2.0", "iceandfire-2.0.jar", "dragons")
	f.add("tensura-iceandfire-compat", "1", "compat-1.jar", "compat")
	f.hidden["iceandfire-ce"] = true
	a, _ := hostApp(t, f)

	for _, q := range []string{"ice and fire", "Ice & Fire", "iceandfire", "Ice and Fire: Dragons"} {
		hits, err := a.searchMods(q)
		if err != nil || len(hits) == 0 || hits[0].ID != "iceandfire-ce" {
			t.Fatalf("searchMods(%q) = %+v %v", q, hits, err)
		}
	}
	// Named after something else, it comes after what search found.
	hits, err := a.searchMods("tensura-iceandfire")
	if err != nil || len(hits) != 2 || hits[0].ID != "tensura-iceandfire-compat" || hits[1].ID != "iceandfire-ce" {
		t.Fatalf("an add-on search = %+v %v", hits, err)
	}
	if hits, err := a.searchMods("tensura"); err != nil || len(hits) != 1 || hits[0].ID != "tensura-iceandfire-compat" {
		t.Fatalf("an unrelated search = %+v %v", hits, err)
	}
}
