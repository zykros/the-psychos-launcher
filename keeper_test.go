package main

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"testing"
	"time"
)

// The keeper is this program started again, so in tests the test binary
// plays that part.
func TestMain(m *testing.M) {
	if len(os.Args) == 2 && os.Args[1] == "keeper" {
		if err := runKeeper(); err != nil {
			os.Exit(1)
		}
		os.Exit(0)
	}
	os.Exit(m.Run())
}

const fakeJava = `#!/bin/sh
echo "[12:00:00] [Server thread/INFO]: Starting minecraft server"
echo '[12:00:01] [Server thread/INFO]: Done (1.234s)! For help, type "help"'
echo "[12:00:02] [Server thread/INFO]: Zavi joined the game"
while read line; do
  case "$line" in
    stop) echo "[12:00:09] [Server thread/INFO]: Stopping the server"; exit 0;;
    "data get entity Zavi LastDeathLocation") echo '[12:00:05] [Server thread/INFO]: Zavi has the following entity data: {pos: [I; 12, 64, -30], dimension: "minecraft:the_nether"}';;
    "data get entity Alex_99 LastDeathLocation") echo "[12:00:05] [Server thread/INFO]: Found no elements matching LastDeathLocation";;
    "give Zavi minecraft:diamond 16") echo "[12:00:07] [Server thread/INFO]: Gave 16 [Diamond] to Zavi";;
    "give Zavi minecraft:nothing 1") echo "[12:00:07] [Server thread/INFO]: Unknown item 'minecraft:nothing'";;
    playercmd) echo "[12:00:08] [Server thread/INFO]: Zavi issued server command: /gamemode creative";;
    opcmd) echo "[12:00:09] [Server thread/INFO]: [Zavi: Set the time to 1000]"; echo "[12:00:09] [Server thread/INFO]: [Server: Saved the game]"; echo "[12:00:09] [Server thread/INFO]: [Nobody: Gave 1 [Diamond] to Nobody]";;
    "psychotokens givewarp Zavi 2") echo "[12:00:07] [Server thread/INFO]: Gave 2 Psycho Warps to Zavi";;
    "psychotokens givedeath Zavi 3") echo "[12:00:07] [Server thread/INFO]: Gave 3 Psycho Death to Zavi";;
    "psychotokens givehome Zavi 1") echo "[12:00:07] [Server thread/INFO]: Gave 1 Psycho Home to Zavi";;
    "psychotokens giveportal Zavi 1") echo "[12:00:07] [Server thread/INFO]: Gave 1 Psycho Portal to Zavi";;
    "psychotokens givesummon Zavi 2") echo "[12:00:07] [Server thread/INFO]: Gave 2 Psycho Summon to Zavi";;
    "psychotokens givenote Zavi 1") echo "[12:00:07] [Server thread/INFO]: Gave 1 Psycho Death Note to Zavi";;
    "psychotokens givecapsule Zavi 10") echo "[12:00:07] [Server thread/INFO]: Gave 10 Psycho Pet Capsule to Zavi";;
    "psychotokens give Zavi 5") echo "[12:00:07] [Server thread/INFO]: Gave 5 Psycho Tokens to Zavi";;
    die) echo "[12:00:06] [Server thread/INFO]: Zavi fell from a high place";;
    help) echo "[12:00:10] [Server thread/INFO]: /advancement (grant|revoke)"; echo "[12:00:10] [Server thread/INFO]: /graves (gui|reload|player)"; echo "[12:00:10] [Server thread/INFO]: /help [<command>]"; echo "[12:00:10] [Server thread/INFO]: /whitelist (add|list|off|on|reload|remove)";;
    "help help") echo "[12:00:10] [Server thread/INFO]: /help <command>";;
    "graves reload") echo "[12:00:11] [Server thread/INFO]: Reloaded the graves config";;
    list) echo "[12:00:03] [Server thread/INFO]: There are 2 of a max of 20 players online: Zavi, Alex_99";;
    *) echo "[12:00:04] [Server thread/INFO]: got $line";;
  esac
done
`

func waitFor(t *testing.T, what string, ok func() bool) {
	t.Helper()
	for i := 0; i < 150; i++ {
		if ok() {
			return
		}
		time.Sleep(100 * time.Millisecond)
	}
	t.Fatalf("timed out waiting for %s", what)
}

// A server keeps running when the launcher that started it goes away, and
// the next launcher picks it up where it was.
func TestServerOutlivesLauncher(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("uses a shell script as the server")
	}
	home, game := t.TempDir(), t.TempDir()
	java := filepath.Join(t.TempDir(), "java")
	if err := os.WriteFile(java, []byte(fakeJava), 0o755); err != nil {
		t.Fatal(err)
	}
	newLauncher := func() *App {
		a := &App{dir: home, scanner: NewScanner()}
		a.set.Host = HostConfig{ID: "p1", GameDir: game, Loader: "fabric", Minecraft: "1.21.1"}
		return a
	}
	status := func(a *App) string { s, _ := a.server.snapshot(); return s }
	console := func(a *App) string { _, l := a.server.snapshot(); return strings.Join(l, "\n") }

	first := newLauncher()
	dir := first.serverDir()
	os.MkdirAll(dir, 0o755)
	if first.reattachServer() {
		t.Fatal("nothing is running yet")
	}
	first.server.status = serverStarting // as startServer does
	if err := first.runServer(java, "server.jar", dir, 1024); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "the server to come up", func() bool { return status(first) == serverRunning })
	waitFor(t, "the player to be seen", func() bool { return first.server.onlineNames()["Zavi"] })
	if err := first.serverCommand("say hello"); err != nil {
		t.Fatal(err)
	}
	waitFor(t, "the command to arrive", func() bool { return strings.Contains(console(first), "got say hello") })

	// The first launcher goes away for an update: it must leave the server be.
	first.handover = true
	first.shutdown()
	if _, r := findKeeper(dir); r == nil || !r.Running {
		t.Fatal("the server was stopped by the launcher leaving")
	}

	second := newLauncher()
	// Every command used goes to the command log channel.
	var logMu sync.Mutex
	var logged []string
	discord := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct{ Content string }
		json.NewDecoder(r.Body).Decode(&m)
		logMu.Lock()
		logged = append(logged, m.Content)
		logMu.Unlock()
		w.WriteHeader(204)
	}))
	defer discord.Close()
	second.set.Webhooks = map[string]string{"commands": discord.URL}
	if !second.reattachServer() {
		t.Fatal("the new launcher did not find the running server")
	}
	if status(second) != serverRunning || !strings.Contains(console(second), "got say hello") {
		t.Fatalf("after reconnecting: %s\n%s", status(second), console(second))
	}
	// Who is online is asked afresh, so someone who joined in between is known.
	waitFor(t, "the player list", func() bool { n := second.server.onlineNames(); return n["Zavi"] && n["Alex_99"] })
	if note, err := second.teleport("Zavi", "Alex_99"); err != nil || note != "Teleported Zavi to Alex_99." {
		t.Fatalf("teleport: %q %v", note, err)
	}
	waitFor(t, "the teleport to arrive", func() bool { return strings.Contains(console(second), "got tp Zavi Alex_99") })
	if note, err := second.teleportToDeath("Zavi", ""); err != nil || !strings.Contains(note, "12 64 -30 in the nether") {
		t.Fatalf("back to death: %q %v", note, err)
	}
	waitFor(t, "the death teleport to arrive", func() bool {
		return strings.Contains(console(second), "got execute in minecraft:the_nether run tp Zavi 12 64 -30")
	})
	if _, err := second.teleportToDeath("Alex_99", ""); err == nil || !strings.Contains(err.Error(), "has not died") {
		t.Fatalf("a player who never died: %v", err)
	}

	if note, err := second.giveItem("Zavi", "minecraft:diamond", 16); err != nil || note != "Gave 16 [Diamond] to Zavi." {
		t.Fatalf("give: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoTokenID, 5); err != nil || note != "Gave 5 Psycho Tokens to Zavi." {
		t.Fatalf("giving tokens: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoWarpID, 2); err != nil || note != "Gave 2 Psycho Warps to Zavi." {
		t.Fatalf("giving warps: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoDeathID, 3); err != nil || note != "Gave 3 Psycho Death to Zavi." {
		t.Fatalf("giving Psycho Death: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoHomeID, 1); err != nil || note != "Gave 1 Psycho Home to Zavi." {
		t.Fatalf("giving Psycho Home: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoPortalID, 1); err != nil || note != "Gave 1 Psycho Portal to Zavi." {
		t.Fatalf("giving Psycho Portal: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoSummonID, 2); err != nil || note != "Gave 2 Psycho Summon to Zavi." {
		t.Fatalf("giving Psycho Summon: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoNoteID, 1); err != nil || note != "Gave 1 Psycho Death Note to Zavi." {
		t.Fatalf("giving the Psycho Death Note: %q %v", note, err)
	}
	if note, err := second.giveItem("Zavi", psychoCapsuleID, 10); err != nil || note != "Gave 10 Psycho Pet Capsule to Zavi." {
		t.Fatalf("giving Psycho Pet Capsules: %q %v", note, err)
	}
	if _, err := second.giveItem("Zavi", psychoNoteID, 17); err == nil {
		t.Fatal("more than 16 Death Notes was accepted")
	}
	if _, err := second.giveItem("Zavi", psychoHomeID, 65); err == nil {
		t.Fatal("more than a stack of warps was accepted")
	}
	if _, err := second.giveItem("Zavi", "minecraft:nothing", 1); err == nil || !strings.Contains(err.Error(), "Unknown item") {
		t.Fatalf("an item the server does not know: %v", err)
	}
	if _, err := second.giveItem("Nobody", "minecraft:diamond", 1); err == nil {
		t.Fatal("giving to someone who is not online should be refused")
	}

	// A death seen in the console is written down with where it happened,
	// and can be picked later. The same place is not recorded twice.
	deathsOf := func() []DeathPoint { return readDeaths(dir)["Zavi"] }
	second.serverCommand("die")
	waitFor(t, "the death to be recorded", func() bool { return len(deathsOf()) == 1 })
	d := deathsOf()[0]
	if d.X != "12" || d.Dim != "minecraft:the_nether" || d.Cause != "fell from a high place" {
		t.Fatalf("recorded %+v", d)
	}
	second.serverCommand("die")
	time.Sleep(700 * time.Millisecond)
	if len(deathsOf()) != 1 {
		t.Fatal("the same death point was recorded twice")
	}
	if list, _ := second.players(); len(list.Players) == 0 || len(list.Players[0].Deaths)+len(list.Players[1].Deaths) != 1 {
		t.Fatalf("the player list should carry the death point: %+v", list.Players)
	}
	if note, err := second.teleportToDeath("Zavi", d.At); err != nil || !strings.Contains(note, "12 64 -30") {
		t.Fatalf("back to a recorded death: %q %v", note, err)
	}
	if _, err := second.teleportToDeath("Zavi", "2001-01-01T00:00:00Z"); err == nil {
		t.Fatal("an unknown death point should be refused")
	}
	if _, err := second.teleport("Zavi", "Nobody"); err == nil {
		t.Fatal("teleporting to someone who is not online should be refused")
	}
	if err := second.startServer(); err == nil {
		t.Fatal("starting a second server over the running one should be refused")
	}

	// The command log: what a player typed, and what the host sent from the
	// launcher, but not the launcher's own questions to the server.
	second.serverCommandQuiet("playercmd")
	second.serverCommandQuiet("opcmd") // what a Fabric server logs for an operator's command
	want := []string{"**Zavi** used `/gamemode creative`", "**Zavi** used a command: `Set the time to 1000`", "**The host (from the launcher)** used `/give Zavi minecraft:diamond 16`", "**The host (from the launcher)** used `/tp Zavi Alex_99`"}
	waitFor(t, "the command log", func() bool {
		logMu.Lock()
		defer logMu.Unlock()
		all := strings.Join(logged, "\n")
		for _, w := range want {
			if !strings.Contains(all, w) {
				return false
			}
		}
		return true
	})
	logMu.Lock()
	for _, l := range logged {
		if strings.Contains(l, "data get") || strings.Contains(l, "playercmd") || strings.Contains(l, "opcmd") || strings.Contains(l, "Saved the game") || strings.Contains(l, "Nobody") || strings.Contains(l, "`/list`") {
			t.Errorf("the launcher's own housekeeping was logged: %s", l)
		}
	}
	logMu.Unlock()

	// An ordinary quit still stops the server.
	second.shutdown()
	if status(second) != serverStopped || !strings.Contains(console(second), "Stopping the server") {
		t.Fatalf("after quitting: %s\n%s", status(second), console(second))
	}
	waitFor(t, "the helper to finish", func() bool { return !exists(keeperInfoPath(dir)) })
	if err := second.serverCommand("list"); err == nil {
		t.Fatal("commands should fail once the server has stopped")
	}
}
