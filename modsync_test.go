package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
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
	if res.Downloaded != 3 {
		t.Fatalf("first sync downloaded %d, want 3", res.Downloaded)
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

	if res := sync(); res.Downloaded != 0 || res.Unchanged != 3 {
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
		if err := writeProfile(mc, pack, "/games/p1", true); err != nil {
			t.Fatal(err)
		}
	}
	out := read(t, filepath.Join(mc, "launcher_profiles.json"))
	for _, want := range []string{`"Mine"`, `12345678901234567890`, `"keepLauncherOpen": true`, `"modsync-p1"`, `"gameDir": "/games/p1"`, `"lastVersionId": "fabric-loader-0.16.9-1.21.1"`} {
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

func TestMavenPathAndRules(t *testing.T) {
	cases := map[string]string{
		"net.fabricmc:fabric-loader:0.16.9":        "net/fabricmc/fabric-loader/0.16.9/fabric-loader-0.16.9.jar",
		"org.lwjgl:lwjgl:3.3.3:natives-linux":      "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar",
		"net.minecraft:client:1.20.1:mappings@txt": "net/minecraft/client/1.20.1/client-1.20.1-mappings.txt",
	}
	for in, want := range cases {
		if got, err := mavenPath(in); err != nil || got != want {
			t.Errorf("mavenPath(%q) = %q, %v", in, got, err)
		}
	}
	for _, bad := range []string{"a:b", "..:x:1", "a:../../x:1", "a:b:c:d:e", "a:b:1/../../2"} {
		if p, err := mavenPath(bad); err == nil {
			t.Errorf("mavenPath(%q) should fail, got %q", bad, p)
		}
	}
	var rules []rule
	json.Unmarshal([]byte(`[{"action":"allow"},{"action":"disallow","os":{"name":"`+osName()+`"}}]`), &rules)
	if rulesAllow(rules) {
		t.Error("a disallow rule for this OS should win")
	}
	json.Unmarshal([]byte(`[{"action":"allow","os":{"name":"not-this-os"}}]`), &rules)
	if rulesAllow(rules) {
		t.Error("an allow rule for another OS should not apply")
	}
	json.Unmarshal([]byte(`[{"action":"allow","features":{"is_demo_user":true}}]`), &rules)
	if rulesAllow(rules) {
		t.Error("feature-gated entries are never enabled")
	}
	args := expandArgs([]json.RawMessage{json.RawMessage(`"--a"`),
		json.RawMessage(`{"rules":[{"action":"allow","features":{"is_demo_user":true}}],"value":"--demo"}`),
		json.RawMessage(`{"rules":[{"action":"allow","os":{"name":"` + osName() + `"}}],"value":["--b","--c"]}`)})
	if strings.Join(args, " ") != "--a --b --c" {
		t.Errorf("expandArgs = %v", args)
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
		t.Fatal("portable mode should be the default where supported")
	}
	if _, err := a.syncPack(jp.ID, true, Progress{}); err != nil {
		t.Fatal(err)
	}
	profiles := read(t, filepath.Join(portableData(a.portableDir()), "launcher_profiles.json"))
	if !strings.Contains(profiles, `"name": "Port"`) || !strings.Contains(profiles, `"lastVersionId": "1.21.1"`) {
		t.Fatalf("profile missing from the portable launcher:\n%s", profiles)
	}
	if entries, _ := os.ReadDir(own); len(entries) != 0 {
		t.Fatalf("the player's own launcher folder must stay untouched, found %v", entries)
	}

	// Opting out, or having a Microsoft app ID, turns portable mode off.
	a.set.UseInstalledLauncher = true
	if a.portable() {
		t.Fatal("opt-out should disable portable mode")
	}
	a.set.UseInstalledLauncher, a.set.MSClientID = false, "some-app-id"
	if a.portable() {
		t.Fatal("standalone mode should take precedence over portable mode")
	}
}
