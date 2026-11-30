package main

import (
	"path/filepath"
	"strings"
	"testing"
)

func TestPlayers(t *testing.T) {
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host = HostConfig{ID: "p1", GameDir: t.TempDir(), Loader: "fabric", Minecraft: "1.21.1"}
	dir := a.serverDir()
	steve, alex := "11111111-1111-1111-1111-111111111111", "22222222-2222-2222-2222-222222222222"
	write(t, filepath.Join(dir, "server.properties"), "level-name=myworld\nmotd=hi\n")
	write(t, filepath.Join(dir, "usercache.json"), `[{"name":"Steve","uuid":"`+steve+`"},{"name":"Alex","uuid":"`+alex+`"},{"name":"bad name!","uuid":"x"}]`)
	write(t, filepath.Join(dir, "ops.json"), `[{"name":"Steve","uuid":"`+steve+`","level":4}]`)
	write(t, filepath.Join(dir, "banned-players.json"), `[{"name":"Griefer","uuid":"33333333-3333-3333-3333-333333333333"}]`)
	write(t, filepath.Join(dir, "whitelist.json"), `[{"name":"Alex","uuid":"`+alex+`"}]`)
	for _, f := range []string{"playerdata/" + steve + ".dat", "playerdata/" + steve + ".dat_old", "stats/" + steve + ".json", "advancements/" + steve + ".json", "playerdata/" + steve + ".cosarmor", "playerdata/" + alex + ".dat"} {
		write(t, filepath.Join(dir, "myworld", f), "x")
	}

	a.server.online = map[string]bool{"Alex": true}
	list, err := a.players()
	if err != nil {
		t.Fatal(err)
	}
	got := map[string]Player{}
	for _, p := range list.Players {
		got[p.Name] = p
	}
	if len(got) != 3 || list.Players[0].Name != "Alex" || !got["Alex"].Online || !got["Alex"].Whitelisted || !got["Steve"].Op || !got["Steve"].HasData ||
		!got["Griefer"].Banned || got["Griefer"].HasData || list.Running || list.Whitelist {
		t.Fatalf("players = %+v", list)
	}
	a.server.online = nil

	// Commands need the running server; a bad name never reaches it.
	if _, err := a.playerAction("Steve", "kick"); err == nil || !strings.Contains(err.Error(), "start the server") {
		t.Fatalf("kick while stopped: %v", err)
	}
	if _, err := a.playerAction("Steve\nstop", "op"); err == nil {
		t.Fatal("a bad name should be refused")
	}

	if _, err := a.teleport("Steve", "Alex"); err == nil || !strings.Contains(err.Error(), "not running") {
		t.Fatalf("teleport while stopped: %v", err)
	}
	if _, err := a.teleport("Steve", "Steve"); err == nil {
		t.Fatal("a player cannot be teleported to themselves")
	}

	// Reset removes only that player's files.
	if _, err := a.playerAction("steve", "reset"); err != nil {
		t.Fatal(err)
	}
	if left, _ := filepath.Glob(filepath.Join(dir, "myworld", "*", steve+"*")); len(left) != 0 {
		t.Fatalf("left %v", left)
	}
	if kept, _ := filepath.Glob(filepath.Join(dir, "player-resets", "Steve-*", "*", steve+"*")); len(kept) != 5 {
		t.Fatalf("the old files should be kept aside: %v", kept)
	}
	if !exists(filepath.Join(dir, "myworld", "playerdata", alex+".dat")) {
		t.Fatal("another player's progress was deleted")
	}
	if _, err := a.playerAction("Steve", "reset"); err == nil {
		t.Fatal("nothing left to reset")
	}
	if _, err := a.playerAction("Nobody", "reset"); err == nil {
		t.Fatal("unknown player")
	}

	if err := a.setWhitelist(true); err != nil {
		t.Fatal(err)
	}
	props := read(t, filepath.Join(dir, "server.properties"))
	if !whitelistOn(dir) || !strings.Contains(props, "enforce-whitelist=true") || !strings.Contains(props, "motd=hi") || worldName(dir) != "myworld" {
		t.Fatalf("properties:\n%s", props)
	}
	a.setWhitelist(false)
	if whitelistOn(dir) {
		t.Fatal("whitelist should be off")
	}
}

func TestMoreProps(t *testing.T) {
	dir := t.TempDir()
	get := func(key string) string {
		for _, p := range readMoreProps(dir) {
			if p.Key == key {
				return p.Value
			}
		}
		return "?"
	}
	// Before the server exists, the values it will start with are shown.
	if get("allow-flight") != "true" || get("view-distance") != "10" || get("hardcore") != "false" {
		t.Fatal("defaults for a new server")
	}
	write(t, filepath.Join(dir, "server.properties"), "motd=hi\nallow-flight=false\nview-distance=banana\n#spawn-npcs=false\n")
	if get("allow-flight") != "false" || get("view-distance") != "10" || get("spawn-npcs") != "true" {
		t.Fatal("values from the file, with nonsense ignored")
	}
	if err := writeMoreProps(dir, map[string]string{"allow-flight": "true", "view-distance": "8", "spawn-protection": "0"}); err != nil {
		t.Fatal(err)
	}
	props := read(t, filepath.Join(dir, "server.properties"))
	if get("allow-flight") != "true" || get("view-distance") != "8" || get("spawn-protection") != "0" || !strings.Contains(props, "motd=hi") || strings.Count(props, "allow-flight=") != 1 {
		t.Fatalf("after saving:\n%s", props)
	}
	for _, bad := range []map[string]string{{"view-distance": "99"}, {"allow-flight": "yes"}, {"online-mode": "false"}, {"view-distance": "8\nop-permission-level=4"}} {
		if writeMoreProps(dir, bad) == nil {
			t.Fatalf("%v should be refused", bad)
		}
	}
	if read(t, filepath.Join(dir, "server.properties")) != props {
		t.Fatal("a refused save changed the file")
	}
}
