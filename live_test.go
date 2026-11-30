package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
	"time"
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

// TestLiveDiscord sends a short scripted server session to a real Discord
// webhook, to prove the relay end to end. It only runs when asked:
//
//	MODSYNC_LIVE_DISCORD=https://discord.com/api/webhooks/... go test -run TestLiveDiscord -v .
//
// The address is a secret; it is read from the environment and never printed.
func TestLiveDiscord(t *testing.T) {
	hook := os.Getenv("MODSYNC_LIVE_DISCORD")
	if hook == "" {
		t.Skip("set MODSYNC_LIVE_DISCORD to run")
	}
	if !validDiscordWebhook(hook) {
		t.Fatal("MODSYNC_LIVE_DISCORD is not a Discord webhook address")
	}
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host = HostConfig{ID: "live", Name: "The Psychos"}
	a.set.Webhooks = map[string]string{"chat": hook}
	if _, err := postDiscord(hook, discordPayload(a.serverDisplayName("The Psychos"), gameEvent{Text: "✅ Test message from The Psychos launcher. What follows is a made-up sample of what a play session will look like here."})); err != nil {
		t.Fatalf("test message was not accepted: %v", err)
	}
	fake := filepath.Join(t.TempDir(), "java")
	script := `#!/bin/sh
say() { echo "[19:24:05] [Server thread/INFO]: $1"; sleep 0.2; }
say 'Done (12.34s)! For help, type "help"'
say 'Zavi joined the game'
say '<Zavi> testing the Discord link, ignore me'
say 'Zavi has made the advancement [Stone Age]'
say 'Zavi was slain by Zombie'
say 'Zavi left the game'
`
	os.WriteFile(fake, []byte(script), 0o755)
	a.server.status = serverStarting
	if err := a.runServer(fake, "server.jar", t.TempDir(), 2048); err != nil {
		t.Fatal(err)
	}
	for i := 0; i < 400; i++ { // until the server has ended and every message has gone out
		st, _ := a.server.snapshot()
		idle := true
		for _, k := range discordKinds {
			d := a.relayFor(k)
			d.mu.Lock()
			idle = idle && !d.running && len(d.queue) == 0
			d.mu.Unlock()
		}
		if st == serverStopped && idle {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	for _, k := range discordKinds {
		if e := a.relayFor(k).status(); e != "" {
			t.Fatalf("a message was not delivered: %s", e)
		}
	}
	t.Log("sent: test message, server online, join, chat, advancement, death, leave, server stopped")
}
