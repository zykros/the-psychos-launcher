package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

func TestReloadCommandsIn(t *testing.T) {
	got := reloadCommandsIn([]string{
		"/advancement (grant|revoke)",
		"/graves (gui|reload|player)",
		"/psychotokens [give|reload|shop]",
		"/styledchat reload",
		"/lp (reloadconfig|user|group)",
		"/both (reloadconfig|reload)",
		"/needsfile reload <file>",
		"/optional reload [<what>]",
		"/whitelist (add|list|off|on|reload|remove)",
		"/reload",
		"/say <message>",
		"/odd (reload;stop|x)",
		"not a command reload",
	})
	want := "both reload, graves reload, lp reloadconfig, optional reload, psychotokens reload, styledchat reload"
	if strings.Join(got, ", ") != want {
		t.Errorf("got  %s\nwant %s", strings.Join(got, ", "), want)
	}
	mods := []cfgMod{
		{name: "Universal Graves", normID: "universalgraves", normName: "universalgraves"},
		{name: "Psycho Tokens", normID: "psychotokens", normName: "psychotokens"},
		{name: "LuckPerms", normID: "luckperms", normName: "luckperms"},
	}
	for root, mod := range map[string]string{"graves": "Universal Graves", "psychotokens": "Psycho Tokens", "lp": "", "styledchat": ""} {
		if got := reloadOwner(root, mods); got != mod {
			t.Errorf("%s belongs to %q, want %q", root, got, mod)
		}
	}
}

// Against the stand-in server: the commands are found, the long answer to
// "help" stays out of the console, and only a found command can be run.
func TestReloadAgainstServer(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("the stand-in server is a shell script")
	}
	home, game := t.TempDir(), t.TempDir()
	java := filepath.Join(t.TempDir(), "java")
	if err := os.WriteFile(java, []byte(fakeJava), 0o755); err != nil {
		t.Fatal(err)
	}
	a := &App{dir: home, scanner: NewScanner()}
	a.set.Host = HostConfig{ID: "p1", GameDir: game, Loader: "fabric", Minecraft: "1.21.1"}
	dir := a.serverDir()
	os.MkdirAll(filepath.Join(dir, "mods"), 0o755)
	writeTestJar(t, filepath.Join(dir, "mods", "graves.jar"), "universal-graves", "Universal Graves")
	if _, err := a.reloadCommands(); err == nil {
		t.Fatal("found reload commands on a stopped server")
	}
	a.server.status = serverStarting
	if err := a.runServer(java, "server.jar", dir, 1024); err != nil {
		t.Fatal(err)
	}
	defer a.stopServer()
	waitFor(t, "the server to come up", func() bool { s, _ := a.server.snapshot(); return s == serverRunning })

	cmds, err := a.reloadCommands()
	if err != nil {
		t.Fatal(err)
	}
	if len(cmds) != 1 || cmds[0].Command != "graves reload" || cmds[0].Mod != "Universal Graves" {
		t.Fatalf("commands: %+v", cmds)
	}
	_, lines := a.server.snapshot()
	if console := strings.Join(lines, "\n"); strings.Contains(console, "/advancement") || strings.Contains(console, "/graves (gui") || strings.Contains(console, "> help") {
		t.Errorf("the command list reached the console:\n%s", console)
	}
	if _, err := a.reloadMod("stop"); err == nil {
		t.Error("a command that is not a reload was run")
	}
	if _, err := a.reloadMod("whitelist reload"); err == nil {
		t.Error("a vanilla command was run")
	}
	note, err := a.reloadMod("graves reload")
	if err != nil || !strings.Contains(note, "Reloaded the graves config") {
		t.Errorf("reload: %q, %v", note, err)
	}
}
