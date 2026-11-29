package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
)

// TestLiveServer prepares a real Fabric server from a real pack folder and
// starts it, to prove the Java download, server download and mod selection
// work together. It is slow and needs the network, so it only runs when asked:
//
//	MODSYNC_LIVE_PACK=/path/to/pack MODSYNC_LIVE_DIR=/scratch go test -run TestLiveServer -v .
//
// The Minecraft EULA is deliberately not accepted here, so the server loads
// its mods and then stops with Mojang's "agree to the EULA" message.
func TestLiveServer(t *testing.T) {
	pack, work := os.Getenv("MODSYNC_LIVE_PACK"), os.Getenv("MODSYNC_LIVE_DIR")
	if pack == "" || work == "" {
		t.Skip("set MODSYNC_LIVE_PACK and MODSYNC_LIVE_DIR to run")
	}
	mc, loader := "1.21.1", "0.19.5"
	if v := os.Getenv("MODSYNC_LIVE_VERSIONS"); v != "" {
		p := strings.Split(v, "/")
		mc, loader = p[0], p[1]
	}
	a := &App{dir: work, scanner: NewScanner()}
	a.set.Host = HostConfig{ID: "live", Name: "Live", GameDir: pack, Loader: "fabric", Minecraft: mc, LoaderVersion: loader}
	dir := a.serverDir()
	os.MkdirAll(dir, 0o755)
	pr := Progress{Log: func(s string) { t.Log(s) }}

	if data, err := os.ReadFile(filepath.Join(pack, "servers.dat")); err == nil {
		tag, err := nbtDecode(data)
		if err != nil || string(nbtEncode(tag)) != string(data) {
			t.Errorf("the pack's real servers.dat did not survive a read/write round trip: %v", err)
		} else {
			t.Logf("servers.dat round trip ok (%d bytes)", len(data))
		}
	}
	java, err := ensureJava(a.javaRoot(), mc, pr)
	if err != nil {
		t.Fatal(err)
	}
	jar, err := ensureFabricServerJar(dir, mc, loader)
	if err != nil {
		t.Fatal(err)
	}
	mods, files, err := a.serverMods()
	if err != nil {
		t.Fatal(err)
	}
	on := 0
	for _, m := range mods {
		if m.Include {
			on++
		}
		if m.Reason != "" {
			t.Logf("on server=%-5v %-50s %s", m.Include, m.File, m.Reason)
		}
	}
	copied, removed, err := mirrorToServer(pack, dir, files, mods)
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("%d of %d mods on the server; %d files copied, %d removed", on, len(mods), copied, removed)
	os.Remove(filepath.Join(dir, "eula.txt"))

	cmd := exec.Command(java, "-Xmx3G", "-jar", jar, "nogui")
	cmd.Dir = dir
	out, err := cmd.CombinedOutput()
	text := string(out)
	if len(text) > 6000 {
		text = text[:2500] + "\n...\n" + text[len(text)-3500:]
	}
	t.Logf("server exit: %v\n%s", err, text)
	if !strings.Contains(string(out), "EULA") {
		t.Fatal("the server did not reach Mojang's EULA check")
	}
}
