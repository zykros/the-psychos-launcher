package main

import (
	"archive/zip"
	"bufio"
	"bytes"
	"context"
	"crypto/sha1"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"
)

func write(t *testing.T, p, content string) {
	t.Helper()
	if err := os.MkdirAll(filepath.Dir(p), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(p, []byte(content), 0o644); err != nil {
		t.Fatal(err)
	}
}

func read(t *testing.T, p string) string {
	t.Helper()
	b, err := os.ReadFile(p)
	if err != nil {
		t.Fatal(err)
	}
	return string(b)
}

func exists(p string) bool { _, err := os.Stat(p); return err == nil }

func TestValidPath(t *testing.T) {
	good := []string{"mods/a.jar", "config/sub/x.toml", "resourcepacks/p.zip", "mods/My Mod+1.jar"}
	bad := []string{"", "a.jar", "mods", "../mods/a.jar", "mods/../../x", "/mods/a.jar", "mods//a.jar",
		"saves/w/level.dat", "mods\\a.jar", "C:/mods/a.jar", "mods/./a.jar", "options.txt", "mods/a.jar.", "mods/..", "mods/a:b"}
	for _, p := range good {
		if !validPath(p) {
			t.Errorf("should accept %q", p)
		}
	}
	for _, p := range bad {
		if validPath(p) {
			t.Errorf("should reject %q", p)
		}
	}
}

func TestInspectVersion(t *testing.T) {
	cases := []struct{ id, json, loader, mc, lv string }{
		{"fabric-loader-0.16.9-1.21.1", `{"inheritsFrom":"1.21.1","libraries":[{"name":"org.ow2.asm:asm:9.7"},{"name":"net.fabricmc:fabric-loader:0.16.9"}]}`, "fabric", "1.21.1", "0.16.9"},
		{"quilt-loader-0.26.0-1.20.1", `{"inheritsFrom":"1.20.1","libraries":[{"name":"org.quiltmc:quilt-loader:0.26.0"},{"name":"net.fabricmc:fabric-loader:0.0.0"}]}`, "quilt", "1.20.1", "0.26.0"},
		{"1.20.1-forge-47.3.0", `{"inheritsFrom":"1.20.1","arguments":{"game":["--launchTarget","forgeclient","--fml.forgeVersion","47.3.0","--fml.mcVersion","1.20.1"]}}`, "forge", "1.20.1", "47.3.0"},
		{"neoforge-21.1.80", `{"inheritsFrom":"1.21.1","arguments":{"game":["--fml.neoForgeVersion","21.1.80","--fml.mcVersion","1.21.1"]}}`, "neoforge", "1.21.1", "21.1.80"},
		{"1.12.2-forge-14.23.5.2860", `{"inheritsFrom":"1.12.2","minecraftArguments":"--tweakClass x"}`, "forge", "1.12.2", "14.23.5.2860"},
		{"1.21.1", `{"id":"1.21.1","arguments":{"game":["--username",{"rules":[]}]}}`, "vanilla", "1.21.1", ""},
	}
	for _, c := range cases {
		v := inspectVersion([]byte(c.json), c.id)
		if v.Loader != c.loader || v.Minecraft != c.mc || v.LoaderVersion != c.lv {
			t.Errorf("%s: got %+v", c.id, v)
		}
	}
}

// End to end: host shares a folder, a client syncs, the host changes things,
// the client syncs again.
func TestShareAndSync(t *testing.T) {
	hostDir, inst := t.TempDir(), t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "alpha.jar"), "alpha v1")
	write(t, filepath.Join(hostDir, "mods", "beta mod+1.jar"), "beta")
	write(t, filepath.Join(hostDir, "mods", "notes.txt"), "not a mod")
	write(t, filepath.Join(hostDir, "mods", "old.jar.disabled"), "off")
	write(t, filepath.Join(hostDir, "config", "alpha.toml"), "x=1")
	write(t, filepath.Join(hostDir, "config", "example.json.disabled"), "{}")
	write(t, filepath.Join(hostDir, "saves", "world", "level.dat"), "secret")

	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Test", GameDir: hostDir, Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9",
		VersionID: "fabric-loader-0.16.9-1.21.1", Dirs: []string{"config", "saves"}}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	srv := httptest.NewServer(shareHandler(cfg, sc))
	defer srv.Close()

	sync := func() SyncResult {
		t.Helper()
		pack, base, err := fetchPack(srv.URL)
		if err != nil {
			t.Fatal(err)
		}
		res, err := syncInstance(pack, base, inst, Progress{})
		if err != nil {
			t.Fatal(err)
		}
		return res
	}

	res := sync()
	if res.Downloaded != 4 {
		t.Fatalf("first sync downloaded %d, want 4", res.Downloaded)
	}
	if !exists(filepath.Join(inst, "config", "example.json.disabled")) {
		t.Fatal("config files are shared whatever their name; only mods are limited to jars")
	}
	if read(t, filepath.Join(inst, "mods", "beta mod+1.jar")) != "beta" || read(t, filepath.Join(inst, "config", "alpha.toml")) != "x=1" {
		t.Fatal("files not synced")
	}
	for _, p := range []string{"mods/notes.txt", "mods/old.jar.disabled", "saves"} {
		if exists(filepath.Join(inst, p)) {
			t.Errorf("%s should not be synced", p)
		}
	}
	// Files outside the manifest are never served, even if they exist.
	for _, p := range []string{"/files/saves/world/level.dat", "/files/mods/notes.txt", "/files/..%2f..%2fetc/passwd"} {
		if r, err := http.Get(srv.URL + p); err != nil || r.StatusCode != 404 {
			t.Errorf("%s should be 404", p)
		}
	}

	if res := sync(); res.Downloaded != 0 || res.Unchanged != 4 {
		t.Fatalf("second sync should be a no-op, got %+v", res)
	}

	// Player adds their own mod and tweaks a config; host updates one mod,
	// drops another; a locally corrupted mod gets repaired.
	write(t, filepath.Join(inst, "mods", "minimap.jar"), "mine")
	write(t, filepath.Join(inst, "config", "alpha.toml"), "x=player")
	write(t, filepath.Join(hostDir, "mods", "alpha.jar"), "alpha v2!")
	os.Remove(filepath.Join(hostDir, "mods", "beta mod+1.jar"))
	write(t, filepath.Join(hostDir, "mods", "gamma.jar"), "gamma")
	res = sync()
	if res.Downloaded != 2 || res.Removed != 1 {
		t.Fatalf("update sync got %+v", res)
	}
	if read(t, filepath.Join(inst, "mods", "alpha.jar")) != "alpha v2!" || exists(filepath.Join(inst, "mods", "beta mod+1.jar")) {
		t.Fatal("update/removal not applied")
	}
	if !exists(filepath.Join(inst, "mods", "minimap.jar")) || read(t, filepath.Join(inst, "config", "alpha.toml")) != "x=player" {
		t.Fatal("player's own files should be kept")
	}
	write(t, filepath.Join(inst, "mods", "gamma.jar"), "gamm4")
	if res := sync(); res.Downloaded != 1 || read(t, filepath.Join(inst, "mods", "gamma.jar")) != "gamma" {
		t.Fatalf("corrupted mod not repaired: %+v", res)
	}

	// Repair fetches everything again, including configs the player changed,
	// and leaves the player's own extra mods alone.
	pk, bs, _ := fetchPack(srv.URL + "/pack.json")
	rres, err := syncInstanceOpt(pk, bs, inst, Progress{}, true)
	if err != nil || rres.Downloaded != len(pk.Files) || rres.Unchanged != 0 {
		t.Fatalf("repair: %+v %v", rres, err)
	}
	if read(t, filepath.Join(inst, "config", "alpha.toml")) == "x=player" || !exists(filepath.Join(inst, "mods", "minimap.jar")) {
		t.Fatal("repair should restore the host's config and keep the player's own mods")
	}

	// Strict packs move extra mods aside.
	cfg.Strict = true
	srv2 := httptest.NewServer(shareHandler(cfg, sc))
	defer srv2.Close()
	pack, base, _ := fetchPack(srv2.URL + "/pack.json")
	if _, err := syncInstance(pack, base, inst, Progress{}); err != nil {
		t.Fatal(err)
	}
	if exists(filepath.Join(inst, "mods", "minimap.jar")) || !exists(filepath.Join(inst, "mods-removed", "minimap.jar")) {
		t.Fatal("strict sync should move extra mods to mods-removed")
	}
}

func TestRejectsBadPacksAndTampering(t *testing.T) {
	inst := t.TempDir()
	body := "evil"
	mux := http.NewServeMux()
	var manifest string
	mux.HandleFunc("/pack.json", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte(manifest)) })
	mux.HandleFunc("/files/", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte(body)) })
	srv := httptest.NewServer(mux)
	defer srv.Close()

	h := strings.Repeat("ab", 64)
	for _, p := range []string{"../../evil.jar", "mods/../../evil.jar", "/tmp/evil.jar", "options.txt", "versions/x/x.json"} {
		b, _ := json.Marshal(Pack{Format: 1, ID: "x1", Files: []PackFile{{Path: p, Size: 4, SHA512: h}}})
		manifest = string(b)
		if _, _, err := fetchPack(srv.URL); err == nil {
			t.Errorf("pack with path %q should be rejected", p)
		}
	}
	for _, id := range []string{"", "../x", "a/b", ".hidden"} {
		b, _ := json.Marshal(Pack{Format: 1, ID: id})
		manifest = string(b)
		if _, _, err := fetchPack(srv.URL); err == nil {
			t.Errorf("pack id %q should be rejected", id)
		}
	}
	// Content that does not match the manifest hash is discarded.
	b, _ := json.Marshal(Pack{Format: 1, ID: "x1", Files: []PackFile{{Path: "mods/a.jar", Size: 4, SHA512: h}}})
	manifest = string(b)
	pack, base, err := fetchPack(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := syncInstance(pack, base, inst, Progress{}); err == nil {
		t.Fatal("hash mismatch should fail the sync")
	}
	if entries, _ := os.ReadDir(filepath.Join(inst, "mods")); len(entries) != 0 {
		t.Fatalf("nothing should be left behind, found %v", entries)
	}
}

func TestWriteProfilePreservesOthers(t *testing.T) {
	mc := t.TempDir()
	write(t, filepath.Join(mc, "launcher_profiles.json"),
		`{"profiles":{"abc":{"name":"Mine","lastVersionId":"1.20.1","custom":12345678901234567890}},"settings":{"keepLauncherOpen":true},"version":3}`)
	pack := &Pack{ID: "p1", Name: "Friends", VersionID: "fabric-loader-0.16.9-1.21.1"}
	for i := 0; i < 2; i++ {
		if err := writeProfile(mc, pack, "/games/p1", 6144, true); err != nil {
			t.Fatal(err)
		}
	}
	out := read(t, filepath.Join(mc, "launcher_profiles.json"))
	for _, want := range []string{`"Mine"`, `12345678901234567890`, `"keepLauncherOpen": true`, `"modsync-p1"`, `"gameDir": "/games/p1"`, `"lastVersionId": "fabric-loader-0.16.9-1.21.1"`, `"javaArgs": "-Xmx6144M -XX:+Unlock`} {
		if !strings.Contains(out, want) {
			t.Errorf("profiles file lost or lacks %s:\n%s", want, out)
		}
	}
	if exists(filepath.Join(mc, "launcher_profiles_microsoft_store.json")) {
		t.Error("should not create the store profile file when it did not exist")
	}
	if ps := readProfiles(mc); len(ps) != 1 || ps[0].Name != "Mine" {
		t.Errorf("readProfiles should list only the user's own profiles, got %+v", ps)
	}
}

func TestExport(t *testing.T) {
	hostDir, out := t.TempDir(), t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a")
	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{GameDir: hostDir, Loader: "vanilla", Minecraft: "1.21.1"}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	if _, n, err := exportPack(&cfg, sc, out, false); err != nil || n != 1 {
		t.Fatal(n, err)
	}
	srv := httptest.NewServer(http.FileServer(http.Dir(out)))
	defer srv.Close()
	inst := t.TempDir()
	pack, base, err := fetchPack(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	if res, err := syncInstance(pack, base, inst, Progress{}); err != nil || res.Downloaded != 1 {
		t.Fatal(res, err)
	}
}

func TestPortableLauncher(t *testing.T) {
	program := "MZ" + strings.Repeat("x", 600<<10)
	serve := program
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.Write([]byte(serve)) }))
	defer srv.Close()
	oldURL, oldSupported := portableLauncherURL, portableSupported
	portableLauncherURL, portableSupported = srv.URL, true
	defer func() { portableLauncherURL, portableSupported = oldURL, oldSupported }()

	// A web page in place of the program is refused and nothing is kept.
	dir := filepath.Join(t.TempDir(), "minecraft-launcher")
	serve = "<html>moved</html>"
	if _, err := ensurePortableLauncher(dir, Progress{}); err == nil || exists(portableExe(dir)) {
		t.Fatalf("a non-program download must be rejected, err=%v", err)
	}
	serve = program
	exe, err := ensurePortableLauncher(dir, Progress{})
	if err != nil || read(t, exe) != program {
		t.Fatal("launcher not downloaded:", err)
	}
	serve = "MZ changed" + strings.Repeat("y", 600<<10)
	if _, err := ensurePortableLauncher(dir, Progress{}); err != nil || read(t, exe) != program {
		t.Fatal("an existing launcher should be kept, not downloaded again")
	}

	// In portable mode a synced pack's profile and loader go into the
	// private launcher's data folder, never the player's own .minecraft.
	hostDir := t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a")
	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Port", GameDir: hostDir, Loader: "vanilla", Minecraft: "1.21.1"}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	share := httptest.NewServer(shareHandler(cfg, sc))
	defer share.Close()
	own := t.TempDir()
	a := &App{dir: t.TempDir(), scanner: sc}
	a.set.MinecraftDir = own
	jp, err := a.join(share.URL)
	if err != nil {
		t.Fatal(err)
	}
	if !a.portable() {
		t.Fatal("the portable launcher should always be used where supported")
	}
	if _, err := a.syncPack(jp.ID, true, false, Progress{}); err != nil {
		t.Fatal(err)
	}
	profiles := read(t, filepath.Join(portableData(a.portableDir()), "launcher_profiles.json"))
	if !strings.Contains(profiles, `"name": "Port"`) || !strings.Contains(profiles, `"lastVersionId": "1.21.1"`) {
		t.Fatalf("profile missing from the portable launcher:\n%s", profiles)
	}
	if entries, _ := os.ReadDir(own); len(entries) != 0 {
		t.Fatalf("the player's own launcher folder must stay untouched, found %v", entries)
	}
}

func TestEnsureJava(t *testing.T) {
	javaBin, lib := "#!java", "lib-bytes"
	sum := func(s string) string { h := sha1.Sum([]byte(s)); return hex.EncodeToString(h[:]) }
	exeRel := "bin/java"
	switch runtime.GOOS {
	case "windows":
		exeRel = "bin/java.exe"
	case "darwin":
		exeRel = "jre.bundle/Contents/Home/bin/java"
	}
	hits := 0
	mux := http.NewServeMux()
	srv := httptest.NewServer(mux)
	defer srv.Close()
	mux.HandleFunc("/versions", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"versions":[{"id":"1.21.1","url":"%s/1.21.1.json"},{"id":"1.0","url":"%s/1.0.json"}]}`, srv.URL, srv.URL)
	})
	mux.HandleFunc("/1.21.1.json", func(w http.ResponseWriter, r *http.Request) {
		w.Write([]byte(`{"javaVersion":{"component":"java-runtime-delta","majorVersion":21}}`))
	})
	mux.HandleFunc("/1.0.json", func(w http.ResponseWriter, r *http.Request) { w.Write([]byte(`{}`)) })
	mux.HandleFunc("/runtimes", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"plat":{"java-runtime-delta":[{"manifest":{"url":"%s/manifest","sha1":"m1"}}],"jre-legacy":[]}}`, srv.URL)
	})
	mux.HandleFunc("/manifest", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintf(w, `{"files":{"lib":{"type":"directory"},
			"%s":{"type":"file","executable":true,"downloads":{"raw":{"url":"%s/f/java","sha1":"%s"}}},
			"lib/rt.bin":{"type":"file","downloads":{"raw":{"url":"%s/f/lib","sha1":"%s"}}}}}`, exeRel, srv.URL, sum(javaBin), srv.URL, sum(lib))
	})
	mux.HandleFunc("/f/java", func(w http.ResponseWriter, r *http.Request) { hits++; w.Write([]byte(javaBin)) })
	mux.HandleFunc("/f/lib", func(w http.ResponseWriter, r *http.Request) { hits++; w.Write([]byte(lib)) })
	oldV, oldR, oldP := versionManifestURL, javaRuntimesURL, javaPlatform
	versionManifestURL, javaRuntimesURL, javaPlatform = srv.URL+"/versions", srv.URL+"/runtimes", "plat"
	defer func() { versionManifestURL, javaRuntimesURL, javaPlatform = oldV, oldR, oldP }()

	root := t.TempDir()
	exe, err := ensureJava(root, "1.21.1", Progress{})
	if err != nil {
		t.Fatal(err)
	}
	if read(t, exe) != javaBin || read(t, filepath.Join(root, "java-runtime-delta", "lib", "rt.bin")) != lib {
		t.Fatal("runtime files not downloaded")
	}
	if st, _ := os.Stat(exe); runtime.GOOS != "windows" && st.Mode()&0o100 == 0 {
		t.Error("java should be executable")
	}
	if _, err := ensureJava(root, "1.21.1", Progress{}); err != nil || hits != 2 {
		t.Fatalf("a complete runtime should not be downloaded again (hits=%d, err=%v)", hits, err)
	}
	if _, err := ensureJava(root, "1.0", Progress{}); err == nil {
		t.Error("a version with no Java for this platform should fail clearly")
	}
	if _, err := ensureJava(root, "9.9", Progress{}); err == nil {
		t.Error("an unknown Minecraft version should fail")
	}
}

func TestGameMemory(t *testing.T) {
	cases := map[int]int{ // installed MB (as computers report it) -> MB for Minecraft
		0: 0, 3000: 1280, 4000: 2048, 6100: 3072, 8100: 4096, 12200: 6144, 16300: 8192, 32600: 8192, 65000: 8192,
	}
	for total, want := range cases {
		if got := gameMemoryMB(total); got != want {
			t.Errorf("gameMemoryMB(%d) = %d, want %d", total, got, want)
		}
	}
	if physicalMemoryMB() < 512 {
		t.Errorf("could not read this computer's memory: %d MB", physicalMemoryMB())
	}

	// The amount follows the computer, but a player's own Java arguments
	// are left alone.
	mc := t.TempDir()
	pack := &Pack{ID: "m1", Name: "Mem", VersionID: "1.21.1"}
	profile := func() string { return read(t, filepath.Join(mc, "launcher_profiles.json")) }
	writeProfile(mc, pack, "/g", 4096, false)
	if !strings.Contains(profile(), "-Xmx4096M ") {
		t.Fatal("memory not set on a new profile")
	}
	writeProfile(mc, pack, "/g", 8192, false) // e.g. after a RAM upgrade
	if !strings.Contains(profile(), "-Xmx8192M ") {
		t.Fatal("memory not updated when the computer changed")
	}
	write(t, filepath.Join(mc, "launcher_profiles.json"), strings.Replace(profile(), javaArgsFor(8192), "-Xmx12G -Dmine=1", 1))
	writeProfile(mc, pack, "/g", 8192, true)
	if !strings.Contains(profile(), "-Xmx12G -Dmine=1") {
		t.Fatal("a player's own Java arguments must be kept")
	}
	// ...unless the amount is the player's own choice in The Psychos: then
	// only the amount changes and their other flags stay.
	if err := writeProfile(mc, pack, "/g", 6144, false, true); err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(profile(), "-Xmx6144M -Dmine=1") {
		t.Fatalf("a chosen amount should replace the old one: %s", profile())
	}
	writeProfile(mc, pack, "/g", 0, true) // memory unknown: nothing is added
	mc2 := t.TempDir()
	writeProfile(mc2, pack, "/g", 0, true)
	if strings.Contains(read(t, filepath.Join(mc2, "launcher_profiles.json")), "javaArgs") {
		t.Fatal("unknown memory should leave the launcher default")
	}
}

func TestServerList(t *testing.T) {
	path := filepath.Join(t.TempDir(), "servers.dat")
	// A new list is created when there is none.
	if err := upsertServerEntry(path, "The Psychos", "play.example.com"); err != nil {
		t.Fatal(err)
	}
	root, err := nbtDecode([]byte(read(t, path)))
	if err != nil {
		t.Fatal(err)
	}
	entries := root.Value.([]nbtTag)[0].Value.(nbtListValue).Items
	if len(entries) != 1 {
		t.Fatalf("want 1 server, got %d", len(entries))
	}

	// An existing list with every kind of value keeps all of it; our entry
	// goes first and a friend's own entries stay.
	existing := nbtTag{Type: nbtCompound, Value: []nbtTag{
		{nbtInt, "version", int32(3)},
		{nbtList, "servers", nbtListValue{Elem: nbtCompound, Items: []any{
			[]nbtTag{{nbtString, "name", "Friend's own"}, {nbtString, "ip", "10.0.0.9"}, {nbtByte, "acceptTextures", int8(1)},
				{nbtString, "icon", strings.Repeat("A", 70000)[:60000]}, {nbtLong, "seen", int64(1) << 40}, {nbtDouble, "d", 1.5},
				{nbtIntArray, "ia", []int32{1, -2}}, {nbtLongArray, "la", []int64{7}}, {nbtByteArray, "ba", []byte{1, 2, 3}},
				{nbtFloat, "f", float32(2.5)}, {nbtShort, "s", int16(-3)}},
		}}},
	}}
	before := nbtEncode(existing)
	again, err := nbtDecode(before)
	if err != nil || string(nbtEncode(again)) != string(before) {
		t.Fatalf("decode/encode must reproduce the file exactly: %v", err)
	}
	os.WriteFile(path, before, 0o644)
	if err := upsertServerEntry(path, "The Psychos", "play.example.com"); err != nil {
		t.Fatal(err)
	}
	root, _ = nbtDecode([]byte(read(t, path)))
	tags := root.Value.([]nbtTag)
	list := tags[1].Value.(nbtListValue).Items
	if tags[0].Value != int32(3) || len(list) != 2 || list[0].([]nbtTag)[0].Value != "The Psychos" || len(list[1].([]nbtTag)) != 11 {
		t.Fatalf("existing data was not preserved: %d entries", len(list))
	}
	// Same address again: the file is not rewritten. New address: updated in place.
	stamp := read(t, path)
	upsertServerEntry(path, "The Psychos", "play.example.com")
	if read(t, path) != stamp {
		t.Fatal("unchanged address should not rewrite the file")
	}
	upsertServerEntry(path, "The Psychos", "203.0.113.5:25570")
	root, _ = nbtDecode([]byte(read(t, path)))
	list = root.Value.([]nbtTag)[1].Value.(nbtListValue).Items
	if len(list) != 2 || list[0].([]nbtTag)[1].Value != "203.0.113.5:25570" {
		t.Fatal("address not updated in place")
	}
	// A file we do not understand is left exactly as it was.
	os.WriteFile(path, []byte("\x1f\x8bnot plain nbt"), 0o644)
	if err := upsertServerEntry(path, "X", "a.b"); err == nil || read(t, path) != "\x1f\x8bnot plain nbt" {
		t.Fatal("an unreadable server list must not be touched")
	}
	for _, bad := range []string{"has space", "a;b", "evil\n", strings.Repeat("a", 300)} {
		if validServerAddress(bad) {
			t.Errorf("address %q should be rejected", bad)
		}
	}
}

func TestServerModsAndMirror(t *testing.T) {
	jar := func(p, metaName, meta string) {
		t.Helper()
		os.MkdirAll(filepath.Dir(p), 0o755)
		f, _ := os.Create(p)
		zw := zip.NewWriter(f)
		if metaName != "" {
			w, _ := zw.Create(metaName)
			w.Write([]byte(meta))
		}
		w, _ := zw.Create("pad.txt")
		w.Write([]byte(p))
		zw.Close()
		f.Close()
	}
	game, srv := t.TempDir(), t.TempDir()
	jar(filepath.Join(game, "mods", "both.jar"), "fabric.mod.json", `{"id":"both","environment":"*"}`)
	jar(filepath.Join(game, "mods", "minimap.jar"), "fabric.mod.json", `{"id":"map","environment":"client"}`)
	jar(filepath.Join(game, "mods", "sloppy.jar"), "fabric.mod.json", "{\"id\":\"x\", \"description\":\"line\nbreak\", \"environment\": \"client\"}")
	jar(filepath.Join(game, "mods", "noinfo.jar"), "", "")
	jar(filepath.Join(game, "mods", "shader.jar"), "fabric.mod.json", `{"id":"shader"}`)
	write(t, filepath.Join(game, "config", "a.toml"), "host=1")

	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.scanner.ModrinthAPI = ""
	a.set.Host = HostConfig{ID: "p1", GameDir: game, Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9"}
	a.set.ServerMods = map[string]bool{"shader.jar": false, "minimap.jar": true} // the host's own choices win
	mods, files, err := a.serverMods()
	if err != nil {
		t.Fatal(err)
	}
	got := map[string]ServerMod{}
	for _, m := range mods {
		got[m.File] = m
	}
	if !got["both.jar"].Include || !got["noinfo.jar"].Include {
		t.Error("ordinary mods belong on the server")
	}
	if got["sloppy.jar"].Include || got["sloppy.jar"].Reason == "" || got["minimap.jar"].Auto {
		t.Errorf("client-only mods should be left off by default: %+v %+v", got["sloppy.jar"], got["minimap.jar"])
	}
	if !got["minimap.jar"].Include || got["shader.jar"].Include {
		t.Error("the host's overrides should win over the automatic choice")
	}

	write(t, filepath.Join(srv, "mods", "stale.jar"), "old")
	write(t, filepath.Join(srv, "world", "level.dat"), "world")
	copied, removed, err := mirrorToServer(game, srv, files, mods)
	if err != nil || copied != 4 || removed != 1 {
		t.Fatalf("mirror: copied=%d removed=%d err=%v", copied, removed, err)
	}
	for _, f := range []string{"mods/both.jar", "mods/noinfo.jar", "mods/minimap.jar", "config/a.toml", "world/level.dat"} {
		if !exists(filepath.Join(srv, f)) {
			t.Errorf("%s should be on the server", f)
		}
	}
	for _, f := range []string{"mods/sloppy.jar", "mods/shader.jar", "mods/stale.jar"} {
		if exists(filepath.Join(srv, f)) {
			t.Errorf("%s should not be on the server", f)
		}
	}
	// A config edited for the server is kept until the host's copy changes.
	write(t, filepath.Join(srv, "config", "a.toml"), "server=1")
	if c, _, _ := mirrorToServer(game, srv, files, mods); c != 0 || read(t, filepath.Join(srv, "config", "a.toml")) != "server=1" {
		t.Fatal("server-side config edits should survive")
	}
	write(t, filepath.Join(game, "config", "a.toml"), "host=2")
	mods, files, _ = a.serverMods()
	mirrorToServer(game, srv, files, mods)
	if read(t, filepath.Join(srv, "config", "a.toml")) != "host=2" {
		t.Fatal("a changed host config should reach the server")
	}

	// Starting needs the EULA and a Fabric pack.
	if err := a.startServer(); err == nil || !strings.Contains(err.Error(), "EULA") {
		t.Fatalf("starting without the EULA must be refused, got %v", err)
	}
	a.set.ServerEULA, a.set.Host.Loader = true, "forge"
	if err := a.startServer(); err == nil || !strings.Contains(err.Error(), "Fabric") {
		t.Fatalf("non-Fabric packs must be refused clearly, got %v", err)
	}
	if a.sharing != nil {
		t.Fatal("a server start that is refused must not start sharing")
	}
	if serverMemoryMB(16300) != 4096 || serverMemoryMB(8100) != 2048 || serverMemoryMB(65000) != 6144 || serverMemoryMB(0) != 2048 {
		t.Error("server memory defaults are off")
	}
}

// Drives the server process control with a stand-in "java" script: status
// changes, console output, typed commands and a clean stop.
func TestServerProcessControl(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("uses a shell script as the stand-in server")
	}
	dir := t.TempDir()
	fake := filepath.Join(dir, "java")
	script := "#!/bin/sh\necho \"args: $*\"\necho '[Server thread/INFO]: Done (3.21s)! For help, type \"help\"'\n" +
		"while read line; do echo \"got: $line\"; [ \"$line\" = stop ] && { echo 'Saving worlds'; exit 0; }; done\n"
	if err := os.WriteFile(fake, []byte(script), 0o755); err != nil {
		t.Fatal(err)
	}
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	waitFor := func(what string, ok func(status string, log string) bool) {
		t.Helper()
		for i := 0; i < 100; i++ {
			st, lines := a.server.snapshot()
			if ok(st, strings.Join(lines, "\n")) {
				return
			}
			time.Sleep(50 * time.Millisecond)
		}
		st, lines := a.server.snapshot()
		t.Fatalf("timed out waiting for %s (status %s):\n%s", what, st, strings.Join(lines, "\n"))
	}
	if err := a.serverCommand("list"); err == nil {
		t.Fatal("commands need a running server")
	}
	a.server.status = serverStarting
	if err := a.runServer(fake, "server.jar", dir, 4096); err != nil {
		t.Fatal(err)
	}
	waitFor("the server to report ready", func(st, log string) bool {
		return st == serverRunning && strings.Contains(log, "args: -Xmx4096M -Xms2048M -jar server.jar nogui")
	})
	if err := a.serverCommand("/op Steve"); err != nil {
		t.Fatal(err)
	}
	waitFor("the command to reach the server", func(_, log string) bool { return strings.Contains(log, "got: op Steve") })
	a.stopServer()
	waitFor("a clean stop", func(st, log string) bool {
		return st == serverStopped && strings.Contains(log, "Saving worlds") && strings.Contains(log, "Server stopped")
	})
	if err := a.serverCommand("list"); err == nil {
		t.Fatal("commands should be refused once stopped")
	}

	// Closing the launcher while the server runs saves and stops it first.
	a.server.status = serverStarting
	if err := a.runServer(fake, "server.jar", dir, 4096); err != nil {
		t.Fatal(err)
	}
	waitFor("the server to be ready again", func(st, _ string) bool { return st == serverRunning })
	a.shutdown()
	if st, lines := a.server.snapshot(); st != serverStopped || !strings.Contains(strings.Join(lines, "\n"), "Saving worlds") {
		t.Fatalf("shutdown must wait for the server to save and stop (status %s)", st)
	}
}

// The launcher quits when its window's connection goes away, but not while
// another window (or a reloaded page) is connected, and not for an outsider.
func TestWindowCloseQuits(t *testing.T) {
	old := windowGrace
	windowGrace = 150 * time.Millisecond
	defer func() { windowGrace = old }()
	a := &App{dir: t.TempDir(), scanner: NewScanner(), quit: make(chan struct{})}
	srv := httptest.NewServer(a.uiHandler("tok")) // httptest listens on 127.0.0.1, as the launcher does
	defer srv.Close()

	// connect opens a window's keep-alive stream and returns how to close it.
	connect := func(token string) (status int, closeWindow func()) {
		ctx, cancel := context.WithCancel(context.Background())
		req, _ := http.NewRequestWithContext(ctx, "GET", srv.URL+"/api/alive?t="+token, nil)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		return resp.StatusCode, func() { cancel(); resp.Body.Close() }
	}
	windows := func() int { a.mu.Lock(); defer a.mu.Unlock(); return a.windows }
	waitWindows := func(n int) {
		t.Helper()
		for i := 0; i < 100 && windows() != n; i++ {
			time.Sleep(10 * time.Millisecond)
		}
		if windows() != n {
			t.Fatalf("want %d connected windows, have %d", n, windows())
		}
	}
	quitWithin := func(d time.Duration) bool {
		select {
		case <-a.quit:
			return true
		case <-time.After(d):
			return false
		}
	}

	if status, closeIt := connect("wrong"); status != 403 {
		t.Fatalf("a stranger must be refused, got %d", status)
	} else {
		closeIt()
	}
	if quitWithin(400 * time.Millisecond) {
		t.Fatal("a refused connection must not affect the launcher")
	}

	// Reload: the old page's connection ends and a new one arrives at once.
	_, closeFirst := connect("tok")
	waitWindows(1)
	closeFirst()
	_, closeSecond := connect("tok")
	waitWindows(1)
	if quitWithin(500 * time.Millisecond) {
		t.Fatal("a reload must not quit the launcher")
	}

	// Two windows: closing one keeps it running, closing the last quits.
	_, closeThird := connect("tok")
	waitWindows(2)
	closeThird()
	waitWindows(1)
	if quitWithin(500 * time.Millisecond) {
		t.Fatal("the launcher must stay while a window is still open")
	}
	closeSecond()
	if !quitWithin(3 * time.Second) {
		t.Fatal("the launcher should quit once its last window is closed")
	}

	b := &App{dir: t.TempDir(), scanner: NewScanner()}
	if b.hosting() {
		t.Fatal("an idle launcher is not hosting")
	}
	b.sharing = &HostConfig{}
	if !b.hosting() {
		t.Fatal("sharing counts as hosting")
	}
}

func TestImportMrpack(t *testing.T) {
	files := map[string]string{"/a.jar": "mod a", "/b.jar": "mod b v1", "/srv.jar": "server only", "/b2.jar": "mod b v2"}
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if body, ok := files[r.URL.Path]; ok {
			w.Write([]byte(body))
			return
		}
		http.NotFound(w, r)
	}))
	defer srv.Close()
	oldAllow := mrpackAllowURL
	mrpackAllowURL = func(u string) bool { return strings.HasPrefix(u, srv.URL+"/") }
	defer func() { mrpackAllowURL = oldAllow }()
	if oldAllow("http://cdn.modrinth.com/x.jar") || oldAllow("https://evil.example/x.jar") || !oldAllow("https://cdn.modrinth.com/data/x.jar") {
		t.Fatal("only https downloads from the format's allowed sites may be used")
	}

	sum := func(s string) string { h := sha1.Sum([]byte(s)); return hex.EncodeToString(h[:]) }
	entry := func(path, urlPath, body, clientEnv string) map[string]any {
		e := map[string]any{"path": path, "hashes": map[string]string{"sha1": sum(body)}, "downloads": []string{"https://elsewhere.example/x", srv.URL + urlPath}}
		if clientEnv != "" {
			e["env"] = map[string]string{"client": clientEnv, "server": "required"}
		}
		return e
	}
	build := func(index map[string]any, extra map[string]string) string {
		p := filepath.Join(t.TempDir(), "pack.mrpack")
		f, _ := os.Create(p)
		zw := zip.NewWriter(f)
		if index != nil {
			w, _ := zw.Create("modrinth.index.json")
			json.NewEncoder(w).Encode(index)
		}
		for name, body := range extra {
			w, _ := zw.Create(name)
			w.Write([]byte(body))
		}
		zw.Close()
		f.Close()
		return p
	}
	index := func(version string, entries ...map[string]any) map[string]any {
		return map[string]any{"formatVersion": 1, "game": "minecraft", "versionId": version, "name": "Test Pack!",
			"dependencies": map[string]string{"minecraft": "1.21.1", "fabric-loader": "0.16.9"}, "files": entries}
	}

	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host.ID = "keepme"
	v1 := build(index("1.0", entry("mods/a.jar", "/a.jar", "mod a", ""), entry("mods/b.jar", "/b.jar", "mod b v1", "required"),
		entry("mods/srv.jar", "/srv.jar", "server only", "unsupported")),
		map[string]string{"overrides/config/x.toml": "base", "overrides/options.txt": "opts", "overrides/mods/bundled.jar": "bundled",
			"client-overrides/config/x.toml": "client wins", "server-overrides/config/s.toml": "server", "unrelated.txt": "x"})
	note, err := a.importMrpack(v1, Progress{})
	if err != nil {
		t.Fatal(err)
	}
	dir := filepath.Join(a.dir, "packs", "test-pack")
	for p, want := range map[string]string{"mods/a.jar": "mod a", "mods/b.jar": "mod b v1", "mods/bundled.jar": "bundled",
		"config/x.toml": "client wins", "options.txt": "opts"} {
		if read(t, filepath.Join(dir, p)) != want {
			t.Errorf("%s has the wrong content", p)
		}
	}
	for _, p := range []string{"mods/srv.jar", "config/s.toml", "unrelated.txt"} {
		if exists(filepath.Join(dir, p)) {
			t.Errorf("%s should not be installed on a player's computer", p)
		}
	}
	h := a.set.Host
	if h.ID != "keepme" || h.Name != "Test Pack!" || h.GameDir != dir || h.Loader != "fabric" || h.Minecraft != "1.21.1" ||
		h.LoaderVersion != "0.16.9" || !strings.Contains(strings.Join(h.Dirs, ","), "config") {
		t.Fatalf("the Share tab was not set up from the pack: %+v", h)
	}
	if !strings.Contains(note, "3 mods") {
		t.Errorf("unexpected summary: %s", note)
	}
	// It can be shared at once.
	if pack, err := buildPack(&h, a.scanner); err != nil || countMods(pack) != 3 {
		t.Fatalf("imported pack is not shareable: %v", err)
	}

	// A newer version of the same pack replaces mods it dropped or renamed.
	v2 := build(index("2.0", entry("mods/b-2.jar", "/b2.jar", "mod b v2", "")), nil)
	if _, err := a.importMrpack(v2, Progress{}); err != nil {
		t.Fatal(err)
	}
	if exists(filepath.Join(dir, "mods", "a.jar")) || exists(filepath.Join(dir, "mods", "b.jar")) || read(t, filepath.Join(dir, "mods", "b-2.jar")) != "mod b v2" {
		t.Error("updating should remove the old version's mods and add the new ones")
	}
	if !exists(filepath.Join(dir, "config", "x.toml")) {
		t.Error("the pack folder's other files should be left alone on update")
	}

	// Things that must be refused, leaving nothing behind outside the pack folder.
	outside := filepath.Join(a.dir, "escaped.txt")
	bad := map[string]string{
		"path escapes":       build(index("1", entry("../../escaped.txt", "/a.jar", "mod a", "")), nil),
		"override escapes":   build(index("1"), map[string]string{"overrides/../../escaped.txt": "x"}),
		"wrong content":      build(index("1", entry("mods/a.jar", "/a.jar", "not what is served", "")), nil),
		"not a modpack":      build(nil, map[string]string{"readme.txt": "hi"}),
		"other game":         build(map[string]any{"formatVersion": 1, "game": "other", "dependencies": map[string]string{"minecraft": "1.21.1"}}, nil),
		"disallowed website": build(index("1", map[string]any{"path": "mods/z.jar", "hashes": map[string]string{"sha1": sum("z")}, "downloads": []string{"https://evil.example/z.jar"}}), nil),
	}
	for what, p := range bad {
		if _, err := a.importMrpack(p, Progress{}); err == nil {
			t.Errorf("%s: import should fail", what)
		}
	}
	if exists(outside) || exists(filepath.Join(filepath.Dir(a.dir), "escaped.txt")) {
		t.Fatal("a pack wrote outside its folder")
	}
	notZip := filepath.Join(t.TempDir(), "x.mrpack")
	os.WriteFile(notZip, []byte("hello"), 0o644)
	if _, err := a.importMrpack(notZip, Progress{}); err == nil {
		t.Error("a file that is not a zip should be refused")
	}
}

// Joining by IP, share port and server port: the mods come from the share
// port and the server lands in the multiplayer list.
func TestJoinByAddress(t *testing.T) {
	hostDir := t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a")
	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Addr", GameDir: hostDir, Loader: "vanilla", Minecraft: "1.21.1"}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	share := httptest.NewServer(shareHandler(cfg, sc))
	defer share.Close()
	_, portText, _ := net.SplitHostPort(strings.TrimPrefix(share.URL, "http://"))
	port, _ := strconv.Atoi(portText)

	newFriend := func() *App {
		a := &App{dir: t.TempDir(), scanner: sc}
		a.set.MinecraftDir = t.TempDir()
		return a
	}
	serverEntry := func(a *App, id string) string {
		root, err := nbtDecode([]byte(read(t, filepath.Join(a.instanceDir(id), "servers.dat"))))
		if err != nil {
			t.Fatal(err)
		}
		var out []string
		for _, it := range root.Value.([]nbtTag)[0].Value.(nbtListValue).Items {
			entry := it.([]nbtTag)
			out = append(out, entry[0].Value.(string)+" -> "+entry[1].Value.(string))
		}
		return strings.Join(out, " | ")
	}

	a := newFriend()
	jp, err := a.joinAddress(" 127.0.0.1 ", port, 25565)
	if err != nil {
		t.Fatal(err)
	}
	if jp.Host != "127.0.0.1" || jp.ServerAddr != "127.0.0.1:25565" {
		t.Fatalf("unexpected join record: %+v", jp)
	}
	if _, err := a.syncPack(jp.ID, true, false, Progress{}); err != nil {
		t.Fatal(err)
	}
	if got := serverEntry(a, jp.ID); got != "Addr -> 127.0.0.1:25565" {
		t.Fatalf("server entry = %q", got)
	}
	if read(t, filepath.Join(a.instanceDir(jp.ID), "mods", "a.jar")) != "a" {
		t.Fatal("mods not synced")
	}

	// A different server port is spelled out; an empty one adds no server.
	b := newFriend()
	jp, _ = b.joinAddress("127.0.0.1", port, 25570)
	b.syncPack(jp.ID, true, false, Progress{})
	if got := serverEntry(b, jp.ID); got != "Addr -> 127.0.0.1:25570" {
		t.Fatalf("server entry = %q", got)
	}
	c := newFriend()
	jp, _ = c.joinAddress("127.0.0.1", port, 0)
	c.syncPack(jp.ID, true, false, Progress{})
	if exists(filepath.Join(c.instanceDir(jp.ID), "servers.dat")) {
		t.Fatal("no server port means no server entry")
	}

	// A pasted link or ip:port in the IP field still works.
	d := newFriend()
	if jp, err := d.joinAddress(share.URL+"/", 1, 25565); err != nil || jp.Host != "127.0.0.1" {
		t.Fatalf("pasted link: %+v, %v", jp, err)
	}
	if jp, err := d.joinAddress("127.0.0.1:"+portText, 1, 25565); err != nil || !strings.Contains(jp.URL, ":"+portText+"/") {
		t.Fatalf("ip:port: %+v, %v", jp, err)
	}

	// The host's launcher says where the server is (its public IP and port).
	// A player who joined over the local network keeps a local entry too.
	cfg.ServerAddress = "play.example.com"
	share2 := httptest.NewServer(shareHandler(cfg, sc))
	defer share2.Close()
	_, p2, _ := net.SplitHostPort(strings.TrimPrefix(share2.URL, "http://"))
	port2, _ := strconv.Atoi(p2)
	e := newFriend()
	jp, _ = e.joinAddress("127.0.0.1", port2, 25565)
	e.syncPack(jp.ID, true, false, Progress{})
	if got := serverEntry(e, jp.ID); got != "Addr -> play.example.com | Addr (local network) -> 127.0.0.1:25565" {
		t.Fatalf("server entries = %q", got)
	}
	for _, c := range []struct{ fromHost, joined, main, local string }{
		{"203.0.113.7:25565", "203.0.113.7:25565", "203.0.113.7:25565", ""},                      // joined by the public IP
		{"203.0.113.7:25570", "192.168.0.170:25570", "203.0.113.7:25570", "192.168.0.170:25570"}, // joined on the LAN
		{"203.0.113.7:25565", "198.51.100.9:25565", "203.0.113.7:25565", ""},                     // another public address
		{"", "192.168.0.170", "192.168.0.170:25565", ""},                                         // host sent nothing; old record without a port
		{"203.0.113.7:25565", "", "203.0.113.7:25565", ""},
		{"", "", "", ""},
	} {
		if m, l := serverEntries(c.fromHost, c.joined); m != c.main || l != c.local {
			t.Errorf("serverEntries(%q, %q) = %q, %q; want %q, %q", c.fromHost, c.joined, m, l, c.main, c.local)
		}
	}

	// The host advertises its public IP with the server's port once known.
	h := &App{dir: t.TempDir(), scanner: sc}
	h.set.Host = HostConfig{ID: "h1"}
	if h.advertisedServer() != "" {
		t.Error("nothing to advertise before the public IP is known")
	}
	h.publicIP = "203.0.113.7"
	if got := h.advertisedServer(); got != "203.0.113.7:25565" {
		t.Errorf("advertised %q", got)
	}
	write(t, filepath.Join(h.dir, "server", "h1", "server.properties"), "server-port=25570\n")
	if got := h.advertisedServer(); got != "203.0.113.7:25570" {
		t.Errorf("advertised %q after a port change", got)
	}
	h.set.Host.ServerAddress = "play.example.com"
	if got := h.advertisedServer(); got != "play.example.com" {
		t.Errorf("the override should win, got %q", got)
	}
	live := httptest.NewServer(shareHandler(cfg, sc, func() string { return "203.0.113.7:25570" }))
	defer live.Close()
	if pack, _, err := fetchPack(live.URL); err != nil || pack.ServerAddress != "203.0.113.7:25570" {
		t.Fatalf("the shared pack should carry the advertised address: %+v, %v", pack, err)
	}

	// Mistakes get a plain explanation.
	for _, c := range []struct {
		host        string
		share, game int
		want        string
	}{
		{"", port, 25565, "IP address"},
		{"bad host!", port, 25565, "IP address"},
		{"127.0.0.1", 0, 25565, "share port"},
		{"127.0.0.1", port, 70000, "server port"},
		{"127.0.0.1", 25565, 25565, "cannot be the same"},
		{"127.0.0.1", 1, 25565, "could not reach"},
	} {
		if _, err := newFriend().joinAddress(c.host, c.share, c.game); err == nil || !strings.Contains(err.Error(), c.want) {
			t.Errorf("join(%q, %d, %d): want an error mentioning %q, got %v", c.host, c.share, c.game, c.want, err)
		}
	}
	if serverPort("") != 25565 {
		t.Error("default server port should be 25565")
	}
	srvDir := t.TempDir()
	write(t, filepath.Join(srvDir, "server.properties"), "motd=hi\nserver-port=25570\n")
	if serverPort(srvDir) != 25570 {
		t.Error("server port should be read from server.properties")
	}
}

// Starting the launcher while another copy runs: the same version just
// shows its window; an older copy is told to quit so the new one takes over.
func TestSecondLaunch(t *testing.T) {
	run := func(theirVersion string) (handedOff bool, shown, quit int) {
		alive := true
		mux := http.NewServeMux()
		mux.HandleFunc("/api/state", func(w http.ResponseWriter, r *http.Request) {
			if !alive || r.Header.Get("X-Token") != "tok" {
				http.Error(w, "gone", 503)
				return
			}
			fmt.Fprintf(w, `{"version":%q}`, theirVersion)
		})
		mux.HandleFunc("/api/show", func(w http.ResponseWriter, r *http.Request) { shown++; w.Write([]byte("{}")) })
		mux.HandleFunc("/api/quit", func(w http.ResponseWriter, r *http.Request) { quit++; alive = false; w.Write([]byte("{}")) })
		srv := httptest.NewServer(mux)
		defer srv.Close()
		a := &App{dir: t.TempDir(), scanner: NewScanner()}
		a.writeRunning(runningInfo{URL: srv.URL, Token: "tok"})
		return a.showExisting(), shown, quit
	}
	if handed, shown, quit := run(version); !handed || shown != 1 || quit != 0 {
		t.Fatalf("same version: handed=%v shown=%d quit=%d", handed, shown, quit)
	}
	if handed, shown, quit := run("0.0.1"); handed || shown != 0 || quit != 1 {
		t.Fatalf("older copy should be told to quit: handed=%v shown=%d quit=%d", handed, shown, quit)
	}
	if handed, shown, quit := run("99.0.0"); !handed || shown != 1 || quit != 0 {
		t.Fatalf("a newer copy keeps running and shows its window: handed=%v shown=%d quit=%d", handed, shown, quit)
	}
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.writeRunning(runningInfo{URL: "http://127.0.0.1:9", Token: "x"})
	if a.showExisting() {
		t.Fatal("a stale record of a launcher that is gone must be ignored")
	}
}

func TestPublicIPLookup(t *testing.T) {
	reply := "203.0.113.7\n"
	hits := 0
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { hits++; w.Write([]byte(reply)) }))
	defer srv.Close()
	dead := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { http.Error(w, "down", 500) }))
	defer dead.Close()
	old := publicIPServices
	defer func() { publicIPServices = old }()

	publicIPServices = []string{dead.URL, srv.URL} // the second service is used when the first fails
	if ip := lookupPublicIP(); ip != "203.0.113.7" {
		t.Fatalf("lookup = %q", ip)
	}
	// Anything that is not a public IPv4 address is not shown to the host.
	for _, bad := range []string{"<html>blocked</html>", "192.168.1.20", "127.0.0.1", "0.0.0.0", "2001:db8::1", ""} {
		reply = bad
		if ip := lookupPublicIP(); ip != "" {
			t.Errorf("reply %q should be rejected, got %q", bad, ip)
		}
	}

	// Sharing triggers one lookup; a failed later lookup keeps the last address.
	reply = "203.0.113.7"
	publicIPServices = []string{srv.URL}
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.refreshPublicIP()
	before := hits
	a.refreshPublicIP() // too soon: no second request
	if a.publicIP != "203.0.113.7" || !a.publicIPChecked || hits != before {
		t.Fatalf("public IP %q checked=%v hits %d->%d", a.publicIP, a.publicIPChecked, before, hits)
	}
	a.publicIPAt = time.Now().Add(-time.Hour)
	reply = "nope"
	a.refreshPublicIP()
	if a.publicIP != "203.0.113.7" {
		t.Fatal("a failed refresh should keep the last known address")
	}
}

func TestServerProperties(t *testing.T) {
	dir := t.TempDir()
	// Before the first start the tab shows defaults named after the pack.
	p := readServerProps(dir, "Slimes Adventure")
	if p.Name != "Slimes Adventure" || p.Port != 25565 || p.MaxPlayers != 20 || p.Difficulty != "easy" || p.GameMode != "survival" || !p.PvP {
		t.Fatalf("defaults: %+v", p)
	}
	// A new file leaves server-ip empty and is otherwise minimal, so the
	// server fills in its own defaults for everything else.
	if err := writeServerProps(dir, p); err != nil {
		t.Fatal(err)
	}
	text := read(t, propsPath(dir))
	for _, want := range []string{"server-ip=\n", "allow-flight=true\n", "motd=Slimes Adventure\n", "server-port=25565\n", "max-players=20\n", "pvp=true\n"} {
		if !strings.Contains(text, want) {
			t.Errorf("new server.properties lacks %q:\n%s", want, text)
		}
	}

	// An existing file (as the server writes it) keeps every other line,
	// including ones the host changed by hand.
	write(t, propsPath(dir), "#Minecraft server properties\r\n#Sun Nov 29\r\nallow-flight=false\r\nmotd=A Minecraft Server\r\nview-distance=12\r\nserver-ip=\r\nserver-port=25565\r\nlevel-seed=my seed = 5\r\npvp=true\r\n")
	p = ServerProps{Name: "Café Ünïcode \\o/", Port: 25570, MaxPlayers: 8, Difficulty: "hard", GameMode: "creative", PvP: false}
	if err := p.validate(25580); err != nil {
		t.Fatal(err)
	}
	if err := writeServerProps(dir, p); err != nil {
		t.Fatal(err)
	}
	text = read(t, propsPath(dir))
	for _, want := range []string{"#Sun Nov 29\n", "allow-flight=false\n", "view-distance=12\n", "server-ip=\n", "level-seed=my seed = 5\n",
		"server-port=25570\n", "max-players=8\n", "difficulty=hard\n", "gamemode=creative\n", "pvp=false\n", `motd=Caf\u00e9 \u00dcn\u00efcode \\o/`} {
		if !strings.Contains(text, want) {
			t.Errorf("updated server.properties lacks %q:\n%s", want, text)
		}
	}
	if strings.Count(text, "server-port=") != 1 || strings.Count(text, "pvp=") != 1 || strings.Contains(text, "\r") {
		t.Errorf("settings should be replaced in place, once:\n%s", text)
	}
	if got := readServerProps(dir, "x"); got != p {
		t.Fatalf("read back %+v, want %+v", got, p)
	}
	if serverPort(dir) != 25570 {
		t.Error("the port shown to the host should follow the setting")
	}

	for _, bad := range []ServerProps{
		{Name: "", Port: 25565, MaxPlayers: 20, Difficulty: "easy", GameMode: "survival"},
		{Name: "x", Port: 80, MaxPlayers: 20, Difficulty: "easy", GameMode: "survival"},
		{Name: "x", Port: 25580, MaxPlayers: 20, Difficulty: "easy", GameMode: "survival"}, // the share port
		{Name: "x", Port: 25565, MaxPlayers: 0, Difficulty: "easy", GameMode: "survival"},
		{Name: "x", Port: 25565, MaxPlayers: 20, Difficulty: "brutal", GameMode: "survival"},
		{Name: "x", Port: 25565, MaxPlayers: 20, Difficulty: "easy", GameMode: "god"},
	} {
		if err := bad.validate(25580); err == nil {
			t.Errorf("%+v should be refused", bad)
		}
	}
	multi := ServerProps{Name: "two\nlines  here", Port: 25565, MaxPlayers: 20, Difficulty: "easy", GameMode: "survival"}
	if err := multi.validate(25580); err != nil || multi.Name != "two lines here" {
		t.Errorf("a name must be kept to one line: %q, %v", multi.Name, err)
	}
}

// A host that goes offline is reported as a failure, and sharing comes back
// after the launcher restarts.
func TestHostOfflineAndResume(t *testing.T) {
	hostDir := t.TempDir()
	write(t, filepath.Join(hostDir, "mods", "a.jar"), "a")
	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Off", GameDir: hostDir, Loader: "vanilla", Minecraft: "1.21.1"}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	share := httptest.NewServer(shareHandler(cfg, sc))
	_, portText, _ := net.SplitHostPort(strings.TrimPrefix(share.URL, "http://"))
	port, _ := strconv.Atoi(portText)

	friend := &App{dir: t.TempDir(), scanner: sc}
	friend.set.MinecraftDir = t.TempDir()
	jp, err := friend.joinAddress("127.0.0.1", port, 25565)
	if err != nil {
		t.Fatal(err)
	}
	id := jp.ID
	share.Close() // the host goes away before the first sync

	// Never synced: there is nothing to play with, and the message is plain.
	_, err = friend.play(id, true, false, Progress{})
	if err == nil || !strings.Contains(err.Error(), "127.0.0.1 on share port "+portText+" is not answering") || strings.Contains(err.Error(), "dial tcp") {
		t.Fatalf("want a plain offline message, got %v", err)
	}

	// Synced once, then offline: Play still fails, so nobody plays on
	// without knowing their mods were not checked.
	share2 := httptest.NewUnstartedServer(shareHandler(cfg, sc))
	l, lerr := net.Listen("tcp", "127.0.0.1:"+portText)
	if lerr != nil {
		t.Skip("port was taken again:", lerr)
	}
	share2.Listener = l
	share2.Start()
	if _, err := friend.syncPack(id, true, false, Progress{}); err != nil {
		t.Fatal(err)
	}
	share2.Close()
	for _, launch := range []bool{true, false} {
		note, err := friend.play(id, launch, false, Progress{})
		if err == nil || !strings.Contains(err.Error(), "nothing was synced") {
			t.Fatalf("play(launch=%v) with the host offline must fail: %q, %v", launch, note, err)
		}
	}

	// Sharing is remembered across restarts until stopped on purpose.
	oldServices := publicIPServices
	publicIPServices = nil // no outside lookups from a test
	defer func() { publicIPServices = oldServices }()
	home := t.TempDir()
	h := &App{dir: home, scanner: sc}
	cfg.Port = port
	if err := h.startShare(cfg); err != nil {
		t.Fatal(err)
	}
	h.shutdown() // the launcher closes (or restarts for an update)
	h2 := newAppAt(home)
	h2.resumeSharing()
	if h2.sharing == nil {
		t.Fatal("sharing should resume after a restart")
	}
	if _, _, err := fetchPack(fmt.Sprintf("http://127.0.0.1:%d", port)); err != nil {
		t.Fatalf("resumed share is not answering: %v", err)
	}
	h2.stopShare()
	h2.set.ShareOnStart = false
	h2.save()
	h3 := newAppAt(home)
	h3.resumeSharing()
	if h3.sharing != nil {
		h3.stopShare()
		t.Fatal("sharing stopped on purpose must stay stopped")
	}
}

func newAppAt(dir string) *App {
	a := &App{dir: dir, scanner: NewScanner()}
	a.scanner.ModrinthAPI = ""
	if data, err := os.ReadFile(filepath.Join(dir, "settings.json")); err == nil {
		json.Unmarshal(data, &a.set)
	}
	return a
}

// Resource packs and the shader the host has switched on are switched on for
// a friend too, once, without trampling the friend's own later choices.
func TestSharedLookIsApplied(t *testing.T) {
	host := t.TempDir()
	write(t, filepath.Join(host, "mods", "a.jar"), "a")
	write(t, filepath.Join(host, "resourcepacks", "Faithful 32x.zip"), "rp1")
	write(t, filepath.Join(host, "resourcepacks", "Unused.zip"), "rp2")
	write(t, filepath.Join(host, "resourcepacks", "FolderPack", "pack.mcmeta"), "{}")
	write(t, filepath.Join(host, "shaderpacks", "Complementary.zip"), "sh1")
	write(t, filepath.Join(host, "shaderpacks", "Other.zip"), "sh2")
	write(t, filepath.Join(host, "options.txt"), "version:3955\r\nresourcePacks:[\"vanilla\",\"fabric\",\"file/FolderPack\",\"file/Gone.zip\",\"file/Faithful 32x.zip\"]\r\nfov:0.0\r\n")
	write(t, filepath.Join(host, "config", "iris.properties"), "#Iris\nenableShaders=true\nshaderPack=Complementary.zip\n")

	if got := activeResourcePacks(host); strings.Join(got, "|") != "file/FolderPack|file/Faithful 32x.zip" {
		t.Fatalf("active resource packs = %v", got)
	}
	if name, on := activeShader(host); name != "Complementary.zip" || !on {
		t.Fatalf("active shader = %q, %v", name, on)
	}
	look := hostLook(host)
	if len(look["resourcePacks"].([]string)) != 3 || len(look["shaderPacks"].([]string)) != 2 {
		t.Fatalf("hostLook = %v", look)
	}

	sc := NewScanner()
	sc.ModrinthAPI = ""
	cfg := HostConfig{Name: "Look", GameDir: host, Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9",
		VersionID: "fabric-loader-0.16.9-1.21.1", Dirs: []string{"resourcepacks", "shaderpacks"}}
	if err := cfg.normalize(); err != nil {
		t.Fatal(err)
	}
	pack, err := buildPack(&cfg, sc)
	if err != nil || len(pack.ResourcePacks) != 2 || pack.ShaderPack != "Complementary.zip" || !pack.ShadersOn {
		t.Fatalf("pack look: %+v, %v", pack, err)
	}
	// Not sharing those folders means not sending the choice either.
	plain := cfg
	plain.Dirs = []string{"mods"}
	if p, _ := buildPack(&plain, sc); len(p.ResourcePacks) != 0 || p.ShaderPack != "" {
		t.Fatalf("unshared folders must not be advertised: %+v", p)
	}

	srv := httptest.NewServer(shareHandler(cfg, sc))
	defer srv.Close()
	inst := t.TempDir()
	sync := func() []string {
		t.Helper()
		p, base, err := fetchPack(srv.URL)
		if err != nil {
			t.Fatal(err)
		}
		if _, err := syncInstance(p, base, inst, Progress{}); err != nil {
			t.Fatal(err)
		}
		return applyLook(inst, p)
	}
	rp := func() string {
		v, _ := optionsLine(read(t, filepath.Join(inst, "options.txt")), "resourcePacks")
		return v
	}
	shader := func() string { return read(t, filepath.Join(inst, "config", "iris.properties")) }

	// A friend who has never started the game: files arrive and are switched on.
	did := sync()
	if rp() != `["vanilla","file/FolderPack","file/Faithful 32x.zip"]` {
		t.Fatalf("resource packs after first sync: %s", rp())
	}
	if !strings.Contains(shader(), "shaderPack=Complementary.zip\n") || !strings.Contains(shader(), "enableShaders=true\n") {
		t.Fatalf("shader config: %q", shader())
	}
	if len(did) != 2 {
		t.Errorf("the sync log should mention both: %v", did)
	}

	// The friend rearranges things; a sync with nothing new on the host
	// leaves their choices alone.
	write(t, filepath.Join(inst, "options.txt"), "version:3955\nresourcePacks:[\"vanilla\",\"fabric\",\"file/Mine.zip\",\"file/FolderPack\"]\nfov:0.5\n")
	write(t, filepath.Join(inst, "config", "iris.properties"), "enableShaders=false\nshaderPack=Complementary.zip\nother=1\n")
	if did := sync(); len(did) != 0 || rp() != `["vanilla","fabric","file/Mine.zip","file/FolderPack"]` || !strings.Contains(shader(), "enableShaders=false") {
		t.Fatalf("an unchanged host choice must not be re-applied: %v %s %q", did, rp(), shader())
	}

	// The host changes what is on: friends follow, keeping their own extras
	// and every other setting.
	write(t, filepath.Join(host, "options.txt"), "resourcePacks:[\"vanilla\",\"file/Unused.zip\"]\n")
	write(t, filepath.Join(host, "config", "iris.properties"), "enableShaders=true\nshaderPack=Other.zip\n")
	sync()
	if rp() != `["vanilla","fabric","file/Mine.zip","file/Unused.zip"]` {
		t.Fatalf("resource packs after the host changed theirs: %s", rp())
	}
	opts := read(t, filepath.Join(inst, "options.txt"))
	if !strings.Contains(opts, "fov:0.5\n") || !strings.Contains(opts, "version:3955\n") {
		t.Fatalf("other game options must be kept:\n%s", opts)
	}
	if !strings.Contains(shader(), "shaderPack=Other.zip\n") || !strings.Contains(shader(), "enableShaders=true\n") || !strings.Contains(shader(), "other=1\n") {
		t.Fatalf("shader config after the host changed theirs: %q", shader())
	}

	// Names that could reach outside the folders are refused in a pack.
	for _, bad := range []Pack{
		{Format: 1, ID: "x", ResourcePacks: []string{"file/../../evil"}},
		{Format: 1, ID: "x", ResourcePacks: []string{"vanilla"}},
		{Format: 1, ID: "x", ShaderPack: "../evil.zip"},
		{Format: 1, ID: "x", ShaderPack: "a/b.zip"},
	} {
		if bad.validate() == nil {
			t.Errorf("pack %+v should be rejected", bad)
		}
	}
}

// Starting the server starts sharing as well, and leaves an existing share alone.
func TestServerStartAlsoShares(t *testing.T) {
	oldServices, oldMeta := publicIPServices, fabricMeta
	publicIPServices = nil
	// No Fabric to download from: the server itself will not get far, which
	// is fine, since sharing is started before any of that.
	fabricMeta = "http://127.0.0.1:1"
	oldManifest, oldRuntimes := versionManifestURL, javaRuntimesURL
	versionManifestURL, javaRuntimesURL = "http://127.0.0.1:1/v", "http://127.0.0.1:1/r"
	defer func() {
		publicIPServices, fabricMeta, versionManifestURL, javaRuntimesURL = oldServices, oldMeta, oldManifest, oldRuntimes
	}()

	game := t.TempDir()
	write(t, filepath.Join(game, "mods", "a.jar"), "a")
	l, _ := net.Listen("tcp", "127.0.0.1:0") // find a free port for the share
	port := l.Addr().(*net.TCPAddr).Port
	l.Close()

	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.scanner.ModrinthAPI = ""
	a.set.ServerEULA = true
	a.set.Host = HostConfig{ID: "s1", Name: "Srv", GameDir: game, Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9", Port: port}
	if err := a.startServer(); err != nil {
		t.Fatal(err)
	}
	defer a.stopShare()
	if a.sharing == nil {
		t.Fatal("starting the server should start sharing")
	}
	if pack, _, err := fetchPack(fmt.Sprintf("http://127.0.0.1:%d", port)); err != nil || pack.Name != "Srv" {
		t.Fatalf("the share is not answering: %v", err)
	}
	// The server gives up here (nothing to download from); wait for that.
	for i := 0; i < 200; i++ {
		if st, _ := a.server.snapshot(); st == serverStopped {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	_, lines := a.server.snapshot()
	if log := strings.Join(lines, "\n"); !strings.Contains(log, fmt.Sprintf("Sharing your mods as well, on port %d", port)) {
		t.Fatalf("the console should say sharing was started:\n%s", log)
	}

	// Already sharing: a second start does not restart or disturb it.
	before := a.share
	a.startServer()
	for i := 0; i < 200; i++ {
		if st, _ := a.server.snapshot(); st == serverStopped {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	if a.share != before {
		t.Fatal("an existing share should be left running as it is")
	}
}

func TestWorldBackups(t *testing.T) {
	dir := t.TempDir()
	if _, err := zipWorld(dir, time.Now()); err == nil {
		t.Fatal("no world yet should be an error")
	}
	write(t, filepath.Join(dir, "server.properties"), "level-name=myworld\n")
	write(t, filepath.Join(dir, "myworld", "level.dat"), "level")
	write(t, filepath.Join(dir, "myworld", "region", "r.0.0.mca"), strings.Repeat("chunk", 1000))
	write(t, filepath.Join(dir, "myworld", "session.lock"), "locked")
	write(t, filepath.Join(dir, "world", "level.dat"), "not the world in use")

	base := time.Date(2026, 1, 2, 3, 4, 5, 0, time.Local)
	name, err := zipWorld(dir, base)
	if err != nil || name != "myworld-2026-01-02_03-04-05.zip" {
		t.Fatalf("backup: %q, %v", name, err)
	}
	zr, err := zip.OpenReader(filepath.Join(backupsDir(dir), name))
	if err != nil {
		t.Fatal(err)
	}
	var names []string
	for _, f := range zr.File {
		names = append(names, f.Name)
	}
	zr.Close()
	sort.Strings(names)
	if strings.Join(names, ",") != "myworld/level.dat,myworld/region/r.0.0.mca" {
		t.Fatalf("backup contents: %v", names)
	}

	// Only the newest three are kept. (File times are set by hand here,
	// since the test makes "hours" of backups in an instant.)
	os.Chtimes(filepath.Join(backupsDir(dir), name), base, base)
	for i := 1; i <= 4; i++ {
		n, err := zipWorld(dir, base.Add(time.Duration(i)*time.Hour))
		if err != nil {
			t.Fatal(err)
		}
		os.Chtimes(filepath.Join(backupsDir(dir), n), base.Add(time.Duration(i)*time.Hour), base.Add(time.Duration(i)*time.Hour))
	}
	list := listBackups(dir)
	if len(list) != 3 || list[0].Name != "myworld-2026-01-02_07-04-05.zip" || list[2].Name != "myworld-2026-01-02_05-04-05.zip" {
		t.Fatalf("kept backups: %+v", list)
	}
	if entries, _ := os.ReadDir(backupsDir(dir)); len(entries) != 3 {
		t.Fatalf("no leftovers expected in the backups folder, found %d files", len(entries))
	}
}

// A backup of a running server pauses its saving, waits for it to flush,
// and turns saving back on; automatic backups come due on the interval.
func TestBackupOfRunningServer(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("uses a shell script as the stand-in server")
	}
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host.ID = "b1"
	dir := a.serverDir()
	write(t, filepath.Join(dir, "world", "level.dat"), "level")
	fake := filepath.Join(t.TempDir(), "java")
	script := "#!/bin/sh\necho 'Done (1.00s)! For help, type \"help\"'\n" +
		"while read line; do echo \"got: $line\"; case \"$line\" in 'save-all flush') sleep 0.3; echo 'Saved the game';; stop) exit 0;; esac; done\n"
	os.WriteFile(fake, []byte(script), 0o755)

	if a.backupDue(time.Now().Add(48 * time.Hour)) {
		t.Fatal("no automatic backups while the server is stopped")
	}
	a.server.status = serverStarting
	if err := a.runServer(fake, "server.jar", dir, 2048); err != nil {
		t.Fatal(err)
	}
	defer a.shutdown()
	for i := 0; i < 100; i++ {
		if st, _ := a.server.snapshot(); st == serverRunning {
			break
		}
		time.Sleep(30 * time.Millisecond)
	}

	now := time.Now()
	if a.backupDue(now.Add(59*time.Minute)) || !a.backupDue(now.Add(61*time.Minute)) {
		t.Fatal("by default a backup comes due an hour after the server started")
	}
	a.set.ServerBackupMinutes = -1
	if a.backupDue(now.Add(48 * time.Hour)) {
		t.Fatal("automatic backups can be turned off")
	}
	a.set.ServerBackupMinutes = 15
	if a.backupDue(now.Add(14*time.Minute)) || !a.backupDue(now.Add(16*time.Minute)) {
		t.Fatal("the chosen interval should be used")
	}

	if err := a.backupNow(); err != nil {
		t.Fatal(err)
	}
	time.Sleep(200 * time.Millisecond) // let the stand-in echo the last command
	_, lines := a.server.snapshot()
	log := strings.Join(lines, "\n")
	off, flush, saved, done, on := strings.Index(log, "got: save-off"), strings.Index(log, "got: save-all flush"),
		strings.Index(log, "Saved the game"), strings.Index(log, "Backup saved: world-"), strings.Index(log, "got: save-on")
	if off < 0 || !(off < flush && flush < saved && saved < done && done < on) {
		t.Fatalf("saving should be paused, flushed, the backup made, then saving resumed:\n%s", log)
	}
	if len(listBackups(dir)) != 1 {
		t.Fatal("the backup file is missing")
	}
	// Having just made one, the next is a full interval away.
	if a.backupDue(time.Now().Add(14*time.Minute)) || !a.backupDue(time.Now().Add(16*time.Minute)) {
		t.Fatal("the interval should count from the newest backup")
	}
}

func TestRestoreBackup(t *testing.T) {
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host.ID = "r1"
	dir := a.serverDir()
	world := filepath.Join(dir, "world")
	write(t, filepath.Join(world, "level.dat"), "day 1")
	write(t, filepath.Join(world, "region", "r.0.0.mca"), "old chunks")
	write(t, filepath.Join(world, "session.lock"), "lock")
	name, err := zipWorld(dir, time.Now())
	if err != nil {
		t.Fatal(err)
	}
	// Time passes: the world changes after the backup.
	write(t, filepath.Join(world, "level.dat"), "day 50")
	write(t, filepath.Join(world, "region", "r.1.1.mca"), "new chunks")
	os.Remove(filepath.Join(world, "region", "r.0.0.mca"))

	// Not while the server runs.
	a.server.status = serverRunning
	if err := a.restoreBackup(name); err == nil || !strings.Contains(err.Error(), "stop the server") {
		t.Fatalf("restore with the server running must be refused, got %v", err)
	}
	a.server.status = serverStopped
	if err := a.restoreBackup("nope.zip"); err == nil {
		t.Fatal("an unknown backup must be refused")
	}
	if err := a.restoreBackup("../../etc/passwd"); err == nil {
		t.Fatal("a name outside the backups folder must be refused")
	}

	if err := a.restoreBackup(name); err != nil {
		t.Fatal(err)
	}
	if read(t, filepath.Join(world, "level.dat")) != "day 1" || read(t, filepath.Join(world, "region", "r.0.0.mca")) != "old chunks" {
		t.Fatal("the world was not put back to the backup")
	}
	if exists(filepath.Join(world, "region", "r.1.1.mca")) {
		t.Fatal("files newer than the backup should be gone from the restored world")
	}
	// What was replaced is kept, so the restore can be undone.
	aside := world + "-before-restore"
	if read(t, filepath.Join(aside, "level.dat")) != "day 50" || !exists(filepath.Join(aside, "region", "r.1.1.mca")) {
		t.Fatal("the replaced world should be kept as world-before-restore")
	}
	if exists(filepath.Join(dir, ".restore-tmp")) {
		t.Fatal("no temporary folder should be left behind")
	}
	_, lines := a.server.snapshot()
	if !strings.Contains(strings.Join(lines, "\n"), "Restored the world from "+name) {
		t.Errorf("the console should record the restore: %v", lines)
	}

	// A second restore replaces the kept copy rather than piling them up.
	write(t, filepath.Join(world, "level.dat"), "day 2")
	if err := a.restoreBackup(name); err != nil {
		t.Fatal(err)
	}
	if read(t, filepath.Join(aside, "level.dat")) != "day 2" {
		t.Fatal("the kept copy should be the world most recently replaced")
	}

	// A zip that is not one of ours, or that reaches outside, changes nothing.
	bad := func(file string, entries map[string]string) {
		t.Helper()
		f, _ := os.Create(filepath.Join(backupsDir(dir), file))
		zw := zip.NewWriter(f)
		for n, body := range entries {
			w, _ := zw.Create(n)
			w.Write([]byte(body))
		}
		zw.Close()
		f.Close()
		before := read(t, filepath.Join(world, "level.dat"))
		if err := a.restoreBackup(file); err == nil {
			t.Errorf("%s should be refused", file)
		}
		if read(t, filepath.Join(world, "level.dat")) != before || exists(filepath.Join(filepath.Dir(dir), "escaped.txt")) {
			t.Errorf("%s: a refused restore must leave the world alone and write nothing outside", file)
		}
	}
	bad("escape.zip", map[string]string{"world/../../escaped.txt": "x"})
	bad("two-tops.zip", map[string]string{"world/level.dat": "a", "other/level.dat": "b"})
	bad("flat.zip", map[string]string{"level.dat": "a"})
	bad("empty.zip", nil)
}

// fakeMinecraftServer answers the game's status query like a real server.
func fakeMinecraftServer(t *testing.T, reply string) (addr string, stop func()) {
	t.Helper()
	l, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	go func() {
		for {
			c, err := l.Accept()
			if err != nil {
				return
			}
			go func() {
				defer c.Close()
				c.SetDeadline(time.Now().Add(3 * time.Second))
				r := bufio.NewReader(c)
				n, err := readVarInt(r) // handshake
				if err != nil {
					return
				}
				hs := make([]byte, n)
				if _, err := io.ReadFull(r, hs); err != nil || hs[0] != 0x00 || hs[len(hs)-1] != 0x01 {
					return // not a status handshake
				}
				if n, _ := readVarInt(r); n != 1 { // status request
					return
				}
				if id, _ := r.ReadByte(); id != 0x00 {
					return
				}
				body := writeVarInt(nil, 0x00)
				body = writeVarInt(body, int32(len(reply)))
				body = append(body, reply...)
				c.Write(append(writeVarInt(nil, int32(len(body))), body...))
			}()
		}
	}()
	return l.Addr().String(), func() { l.Close() }
}

func TestServerStatus(t *testing.T) {
	iconPNG := base64.StdEncoding.EncodeToString(defaultServerIcon())
	reply := `{"version":{"name":"1.21.1","protocol":767},"players":{"max":20,"online":3,"sample":[{"name":"Steve","id":"x"},{"name":"§aAlex","id":"y"}]},` +
		`"description":{"text":"§6Psychos ","extra":[{"text":"SMP"},{"text":"\n  home of chaos","bold":true}]},"favicon":"data:image/png;base64,` + iconPNG + `"}`
	addr, stop := fakeMinecraftServer(t, reply)
	st, err := pingServer(addr, 2*time.Second)
	if err != nil {
		t.Fatal(err)
	}
	if !st.Online || st.Players != 3 || st.Max != 20 || strings.Join(st.Names, ",") != "Steve,Alex" || st.Motd != "Psychos SMP home of chaos" {
		t.Fatalf("status = %+v", st)
	}
	if st.Icon != "data:image/png;base64,"+iconPNG {
		t.Fatal("the server's icon should be passed through")
	}

	// A plain-text name, and an icon that is not a PNG data URL, which is dropped.
	addr2, stop2 := fakeMinecraftServer(t, `{"players":{"max":8,"online":0},"description":"Just text","favicon":"javascript:alert(1)"}`)
	defer stop2()
	if st, err := pingServer(addr2, 2*time.Second); err != nil || st.Motd != "Just text" || st.Icon != "" || st.Players != 0 || st.Names == nil {
		t.Fatalf("plain status = %+v, %v", st, err)
	}

	// Which addresses are tried, and in what order.
	if got := statusAddresses(JoinedPack{ServerMain: "203.0.113.7:25565", ServerAddr: "192.168.0.170:25565"}); strings.Join(got, " ") != "192.168.0.170:25565 203.0.113.7:25565" {
		t.Errorf("a LAN joiner should try the local address first: %v", got)
	}
	if got := statusAddresses(JoinedPack{ServerMain: "203.0.113.7:25565", ServerAddr: "203.0.113.7:25565"}); strings.Join(got, " ") != "203.0.113.7:25565" {
		t.Errorf("addresses = %v", got)
	}
	if got := statusAddresses(JoinedPack{}); len(got) != 0 {
		t.Errorf("no server port means nothing to ask: %v", got)
	}

	// The launcher's view: online via the second address, offline once it stops.
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Packs = []JoinedPack{{ID: "p1", Name: "P", ServerMain: addr, ServerAddr: "127.0.0.1:1"}, {ID: "p2", Name: "No server"}}
	a.refreshServerStatus()
	if st := a.statusCopy(); !st["p1"].Online || st["p1"].Players != 3 || st["p1"].Address != addr {
		t.Fatalf("launcher status = %+v", st)
	} else if _, has := st["p2"]; has {
		t.Fatal("a pack without a server should have no status")
	}
	stop()
	a.refreshServerStatus()
	if st := a.statusCopy()["p1"]; st.Online || st.Names == nil {
		t.Fatalf("a stopped server should read offline: %+v", st)
	}
	if _, err := pingServer("127.0.0.1:1", time.Second); err == nil {
		t.Fatal("nothing listening should be an error")
	}
}

func TestServerIcon(t *testing.T) {
	icon := defaultServerIcon()
	if err := checkServerIcon(icon); err != nil {
		t.Fatalf("the built-in icon must be valid: %v", err)
	}
	img, _ := png.Decode(bytes.NewReader(icon))
	px := func(x, y int) color.NRGBA { return color.NRGBAModel.Convert(img.At(x, y)).(color.NRGBA) }
	if px(0, 0).A != 0 || px(32, 2) != (color.NRGBA{182, 255, 60, 255}) || px(14, 18) != (color.NRGBA{14, 11, 20, 255}) {
		t.Fatalf("the built-in icon does not look like The Psychos face: corner %v, top %v, eye %v", px(0, 0), px(32, 2), px(14, 18))
	}
	big := image.NewNRGBA(image.Rect(0, 0, 128, 128))
	var buf bytes.Buffer
	png.Encode(&buf, big)
	if checkServerIcon(buf.Bytes()) == nil || checkServerIcon([]byte("not a png")) == nil || checkServerIcon(nil) == nil {
		t.Fatal("only a 64x64 PNG is a valid server icon")
	}
	dir := t.TempDir()
	if !bytes.Equal(serverIcon(dir), icon) || !bytes.Equal(serverIcon(""), icon) {
		t.Fatal("with no icon chosen the built-in one is used")
	}
	custom := image.NewNRGBA(image.Rect(0, 0, 64, 64))
	custom.SetNRGBA(1, 1, color.NRGBA{255, 0, 0, 255})
	buf.Reset()
	png.Encode(&buf, custom)
	os.WriteFile(serverIconPath(dir), buf.Bytes(), 0o644)
	if !bytes.Equal(serverIcon(dir), buf.Bytes()) {
		t.Fatal("the host's own icon should be used when there is one")
	}
}

func TestChatWatcher(t *testing.T) {
	w := &chatWatcher{}
	line := func(s string) string { return "[19:24:05] [Server thread/INFO]: " + s }
	cases := []struct {
		in, player, text string
		none             bool
	}{
		{in: line("Starting minecraft server version 1.21.1"), none: true},
		{in: line("Steve fell from a high place"), none: true}, // not online yet: not a death message
		{in: line("Steve[/203.0.113.9:51234] logged in with entity id 12 at (1.0, 64.0, 2.0)"), none: true},
		{in: line("Steve joined the game"), text: "**Steve** joined the game"},
		{in: line("<Steve> hello @everyone"), player: "Steve", text: "hello @everyone"},
		{in: line("[Not Secure] <Steve> second message"), player: "Steve", text: "second message"},
		{in: "[19:24:06] [Server thread/INFO] [minecraft/MinecraftServer]: <Steve> with a logger tag", player: "Steve", text: "with a logger tag"},
		{in: line("Steve has made the advancement [Stone Age]"), text: "**Steve** has made the advancement [Stone Age]"},
		{in: line("Steve was slain by Zombie"), text: "**Steve** was slain by Zombie"},
		{in: line("§cSteve§r fell from a high place"), text: "**Steve** fell from a high place"},
		{in: line("Steve lost connection: Disconnected"), none: true},
		{in: line("Steve moved too quickly! 12.0,0.0,3.0"), none: true},
		{in: line("Steve issued server command: /home"), none: true},
		{in: line("Saved the game"), none: true},
		{in: line("Alex was slain by Zombie"), none: true}, // Alex is not online
		{in: "[19:24:07] [Worker-Main-3/INFO]: Steve was mentioned by a worker thread", none: true},
		{in: "Steve joined the game", none: true}, // not a console line at all
		{in: line("Steve left the game"), text: "**Steve** left the game"},
		{in: line("Steve was slain by Zombie"), none: true}, // gone again
	}
	for _, c := range cases {
		e := w.parse(c.in)
		switch {
		case c.none && e != nil:
			t.Errorf("%q should be ignored, got %+v", c.in, *e)
		case !c.none && (e == nil || e.Player != c.player || e.Text != c.text):
			t.Errorf("%q -> %+v, want player %q text %q", c.in, e, c.player, c.text)
		}
	}
}

// Each kind of news goes to its own channel; without one it goes to the
// chat channel, except commands, which are never sent anywhere by default.
func TestDiscordChannels(t *testing.T) {
	hooks := map[string]string{"chat": "C", "deaths": "D"}
	for kind, want := range map[string]string{"chat": "C", "deaths": "D", "status": "C", "advancements": "C", "commands": "", "mods": ""} {
		if got := hookFor(hooks, kind); got != want {
			t.Errorf("%s goes to %q, want %q", kind, got, want)
		}
	}
	w := &chatWatcher{}
	kinds := map[string]string{}
	for _, msg := range []string{"Steve joined the game", "<Steve> hi", "Steve has made the advancement [Stone Age]", "Steve fell from a high place", "Steve left the game"} {
		if e := w.parse("[12:00:00] [Server thread/INFO]: " + msg); e != nil {
			kinds[msg] = e.Kind
		}
	}
	if kinds["Steve joined the game"] != "chat" || kinds["<Steve> hi"] != "chat" || kinds["Steve left the game"] != "chat" ||
		kinds["Steve has made the advancement [Stone Age]"] != "advancements" || kinds["Steve fell from a high place"] != "deaths" {
		t.Fatalf("kinds = %v", kinds)
	}

	// A pasted list is sorted by what each line says it is for.
	hook := func(n string) string {
		return "https://discord.com/api/webhooks/12345678901234567" + n + "/abcdefghijklmnopqrstuvwxyz0123456789"
	}
	found, unclear := sortHooks("1. Server Status: " + hook("1") + "\n2. Chats and logins / logouts: " + hook("2") + "\n3. All commands: " + hook("3") +
		"\n4. Achievements: " + hook("4") + "\n5. Deaths: " + hook("5") + "\n6. mc-mods: " + hook("9") + "\nSomething else: " + hook("6") + "\nDeaths: https://example.com/x\njust words")
	for kind, n := range map[string]string{"status": "1", "chat": "2", "commands": "3", "advancements": "4", "deaths": "5", "mods": "9"} {
		if found[kind] != hook(n) {
			t.Errorf("%s = %q", kind, found[kind])
		}
	}
	if len(found) != 6 || len(unclear) != 2 || strings.Contains(strings.Join(unclear, " "), "abcdefghij") {
		t.Fatalf("found %d, unclear %v", len(found), unclear)
	}

	// Settings from earlier versions carry over.
	home := t.TempDir()
	t.Setenv("MODSYNC_HOME", home)
	write(t, filepath.Join(home, "settings.json"), `{"discordWebhook":"`+hook("7")+`","commandWebhook":"`+hook("8")+`"}`)
	a := newApp()
	if a.set.Webhooks["chat"] != hook("7") || a.set.Webhooks["commands"] != hook("8") || a.set.DiscordWebhook != "" {
		t.Fatalf("migrated = %v", a.set.Webhooks)
	}
}

func TestDiscordRelay(t *testing.T) {
	var mu sync.Mutex
	var got []map[string]any
	slowDown := 1
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		defer mu.Unlock()
		if strings.HasSuffix(r.URL.Path, "/gone") {
			w.WriteHeader(404)
			return
		}
		if slowDown > 0 { // the first message is told to wait, once
			slowDown--
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(429)
			w.Write([]byte(`{"retry_after":0.05}`))
			return
		}
		var m map[string]any
		json.NewDecoder(r.Body).Decode(&m)
		got = append(got, m)
		w.WriteHeader(204)
	}))
	defer srv.Close()

	var d discordRelay
	d.send(srv.URL+"/hook", "Psychos SMP", gameEvent{Player: "Steve", Text: "hello @everyone"})
	d.send(srv.URL+"/hook", "Psychos SMP", gameEvent{Text: "**Steve** was slain by Zombie"})
	d.send(srv.URL+"/hook", "Psychos SMP", gameEvent{Text: "   "}) // nothing to say
	d.send("", "Psychos SMP", gameEvent{Text: "no webhook set"})   // nowhere to send
	for i := 0; i < 200; i++ {
		mu.Lock()
		n := len(got)
		mu.Unlock()
		if n == 2 {
			break
		}
		time.Sleep(20 * time.Millisecond)
	}
	mu.Lock()
	got = append([]map[string]any{}, got...) // a private copy; the stand-in keeps running
	mu.Unlock()
	if len(got) != 2 {
		t.Fatalf("want 2 messages delivered in the end, got %d", len(got))
	}
	if got[0]["username"] != "Steve" || got[0]["content"] != "hello @everyone" || got[1]["username"] != "Psychos SMP" {
		t.Fatalf("messages: %v", got)
	}
	for _, m := range got {
		am, _ := m["allowed_mentions"].(map[string]any)
		if parse, ok := am["parse"].([]any); !ok || len(parse) != 0 {
			t.Fatalf("game chat must not be able to ping anyone: %v", m)
		}
		if _, leaked := m["_webhook"]; leaked {
			t.Fatal("the webhook address must not be sent in the message")
		}
	}
	if _, err := postDiscord(srv.URL+"/gone", map[string]any{"content": "x"}); err == nil || !strings.Contains(err.Error(), "does not recognise") {
		t.Fatalf("a deleted webhook should be explained, got %v", err)
	}

	for _, ok := range []string{
		"https://discord.com/api/webhooks/123456789012345678/abcDEF_ghi-jklMNOPqrstuvwxyz0123456789",
		"https://discordapp.com/api/webhooks/123456789012345678/abcDEF_ghi-jklMNOPqrstuvwxyz0123456789",
	} {
		if !validDiscordWebhook(ok) {
			t.Errorf("%s should be accepted", ok)
		}
	}
	for _, bad := range []string{"", "https://example.com/api/webhooks/1/abc", "http://discord.com/api/webhooks/123456789012345678/abcDEF_ghi-jklMNOPqrstuvwxyz0123456789",
		"https://discord.com.evil.example/api/webhooks/123456789012345678/abcDEF_ghi-jklMNOPqrstuvwxyz0123456789", "https://discord.com/api/webhooks/123456789012345678/abc?wait=true"} {
		if validDiscordWebhook(bad) {
			t.Errorf("%q should be refused", bad)
		}
	}
	if h := discordHint("https://discord.com/api/webhooks/1/abcdefgh12345"); h != "…12345" {
		t.Errorf("hint = %q", h)
	}
}
