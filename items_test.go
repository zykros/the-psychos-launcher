package main

import (
	"archive/zip"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func writeZip(t *testing.T, path string, files map[string]string) {
	t.Helper()
	os.MkdirAll(filepath.Dir(path), 0o755)
	f, err := os.Create(path)
	if err != nil {
		t.Fatal(err)
	}
	zw := zip.NewWriter(f)
	for name, content := range files {
		w, _ := zw.Create(name)
		w.Write([]byte(content))
	}
	zw.Close()
	f.Close()
}

func TestGameItems(t *testing.T) {
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.MinecraftDir = t.TempDir()
	a.set.Host = HostConfig{ID: "p1", GameDir: t.TempDir(), Loader: "fabric", Minecraft: "1.21.1"}
	dir := a.serverDir()
	// The game: names for items and blocks, some of which are not things you can hold.
	writeZip(t, filepath.Join(a.launcherData(), "versions", "1.21.1", "1.21.1.jar"), map[string]string{
		"assets/minecraft/lang/en_us.json": `{"item.minecraft.diamond":"Diamond","item.minecraft.diamond_sword":"Diamond Sword","block.minecraft.stone":"Stone",
			"block.minecraft.water":"Water","item.minecraft.shield.red":"Red Shield","gui.done":"Done","item.minecraft.potion.effect.luck":"Potion of Luck"}`,
		"assets/minecraft/models/item/diamond.json": "{}", "assets/minecraft/models/item/stone.json": "{}", "assets/minecraft/models/item/diamond_sword.json": "{}",
	})
	writeZip(t, filepath.Join(dir, "mods", "backpacks.jar"), map[string]string{
		"assets/sophisticatedbackpacks/lang/en_us.json": `{"item.sophisticatedbackpacks.diamond_backpack":"Diamond Backpack","item.sophisticatedbackpacks.backpack":"Backpack"}`,
	})
	all, err := a.gameItems()
	if err != nil {
		t.Fatal(err)
	}
	ids := map[string]string{}
	for _, it := range all {
		ids[it.ID] = it.Name
	}
	if len(ids) != 5 || ids["minecraft:stone"] != "Stone" || ids["sophisticatedbackpacks:backpack"] != "Backpack" {
		t.Fatalf("items = %v", ids)
	}
	for _, not := range []string{"minecraft:water", "minecraft:shield.red", "minecraft:potion.effect.luck"} {
		if _, ok := ids[not]; ok {
			t.Fatalf("%s is not an item", not)
		}
	}
	got := searchItems(all, "diamond", 10)
	var order []string
	for _, it := range got {
		order = append(order, it.ID)
	}
	if strings.Join(order, " ") != "minecraft:diamond minecraft:diamond_sword sophisticatedbackpacks:diamond_backpack" {
		t.Fatalf("search order = %v", order)
	}
	if got := searchItems(all, "back dia", 10); len(got) != 1 || got[0].ID != "sophisticatedbackpacks:diamond_backpack" {
		t.Fatalf("two words: %v", got)
	}
	if len(searchItems(all, "sophisticatedbackpacks", 10)) != 2 || len(searchItems(all, "  ", 10)) != 0 {
		t.Fatal("search by mod name, and an empty search")
	}

	// The Psycho Token is offered when its mod is in the pack.
	writeZip(t, filepath.Join(dir, "mods", "psychotokens-1.1.0.jar"), map[string]string{"zavi/psychotokens/Tokens.class": "x", "zavi/psychotokens/Warp.class": "x", "fabric.mod.json": `{"id":"psychotokens"}`})
	all, err = a.gameItems()
	if err != nil {
		t.Fatal(err)
	}
	if got := searchItems(all, "psycho warp", 10); len(got) != 1 || got[0].ID != psychoWarpID {
		t.Fatalf("searching for the warp: %v", got)
	}
	if got := searchItems(all, "psycho token", 10); len(got) == 0 || got[0].ID != psychoTokenID || got[0].Name != "Psycho Token" {
		t.Fatalf("searching for the token: %v", got)
	}

	// From 1.3.0 the mod has two warps instead of one.
	os.Remove(filepath.Join(dir, "mods", "psychotokens-1.1.0.jar"))
	writeZip(t, filepath.Join(dir, "mods", "psychotokens-1.3.0.jar"), map[string]string{"zavi/psychotokens/Tokens.class": "x", "zavi/psychotokens/Warp.class": "x", "zavi/psychotokens/Deaths.class": "x", "fabric.mod.json": `{"id":"psychotokens"}`})
	if all, err = a.gameItems(); err != nil {
		t.Fatal(err)
	}
	if got := searchItems(all, "psycho death", 10); len(got) != 1 || got[0].ID != psychoDeathID {
		t.Fatalf("searching for Psycho Death: %v", got)
	}
	if got := searchItems(all, "psycho home", 10); len(got) != 1 || got[0].ID != psychoHomeID {
		t.Fatalf("searching for Psycho Home: %v", got)
	}
	if got := searchItems(all, "psycho warp", 10); len(got) != 0 {
		t.Fatalf("the old warp is still offered: %v", got)
	}
	if got := searchItems(all, "psycho portal", 10); len(got) != 0 {
		t.Fatalf("a mod before 1.5.0 has no Psycho Portal: %v", got)
	}

	// 1.5.0 added the portal and the summon.
	os.Remove(filepath.Join(dir, "mods", "psychotokens-1.3.0.jar"))
	writeZip(t, filepath.Join(dir, "mods", "psychotokens-1.5.0.jar"), map[string]string{"zavi/psychotokens/Tokens.class": "x", "zavi/psychotokens/Warp.class": "x", "zavi/psychotokens/Deaths.class": "x", "zavi/psychotokens/Portals.class": "x", "fabric.mod.json": `{"id":"psychotokens"}`})
	if all, err = a.gameItems(); err != nil {
		t.Fatal(err)
	}
	if got := searchItems(all, "psycho portal", 10); len(got) != 1 || got[0].ID != psychoPortalID {
		t.Fatalf("searching for Psycho Portal: %v", got)
	}
	if got := searchItems(all, "psycho summon", 10); len(got) != 1 || got[0].ID != psychoSummonID {
		t.Fatalf("searching for Psycho Summon: %v", got)
	}
	if got := searchItems(all, "psycho death", 10); len(got) != 1 {
		t.Fatalf("Psycho Death should still be offered: %v", got)
	}

	// 1.7.0 added the Psycho Death Note.
	if got := searchItems(all, "death note", 10); len(got) != 0 {
		t.Fatalf("a mod before 1.7.0 has no Psycho Death Note: %v", got)
	}
	os.Remove(filepath.Join(dir, "mods", "psychotokens-1.5.0.jar"))
	writeZip(t, filepath.Join(dir, "mods", "psychotokens-1.7.0.jar"), map[string]string{"zavi/psychotokens/Tokens.class": "x", "zavi/psychotokens/Warp.class": "x", "zavi/psychotokens/Deaths.class": "x", "zavi/psychotokens/Portals.class": "x", "zavi/psychotokens/DeathNote.class": "x", "fabric.mod.json": `{"id":"psychotokens"}`})
	if all, err = a.gameItems(); err != nil {
		t.Fatal(err)
	}
	if got := searchItems(all, "death note", 10); len(got) != 1 || got[0].ID != psychoNoteID {
		t.Fatalf("searching for the Psycho Death Note: %v", got)
	}
	if got := searchItems(all, "psycho death", 10); len(got) != 2 {
		t.Fatalf("Psycho Death and the Psycho Death Note should both be offered: %v", got)
	}

	// 1.11.0 added the pets and their capsule.
	if got := searchItems(all, "pet capsule", 10); len(got) != 0 {
		t.Fatalf("a mod before 1.11.0 has no Psycho Pet Capsule: %v", got)
	}
	os.Remove(filepath.Join(dir, "mods", "psychotokens-1.7.0.jar"))
	writeZip(t, filepath.Join(dir, "mods", "psychotokens-1.11.0.jar"), map[string]string{"zavi/psychotokens/Tokens.class": "x", "zavi/psychotokens/Warp.class": "x", "zavi/psychotokens/Deaths.class": "x", "zavi/psychotokens/Portals.class": "x", "zavi/psychotokens/DeathNote.class": "x", "zavi/psychotokens/pets/PetGacha.class": "x", "fabric.mod.json": `{"id":"psychotokens"}`})
	if all, err = a.gameItems(); err != nil {
		t.Fatal(err)
	}
	if got := searchItems(all, "pet capsule", 10); len(got) != 1 || got[0].ID != psychoCapsuleID {
		t.Fatalf("searching for the Psycho Pet Capsule: %v", got)
	}

	// Without the Minecraft Launcher's copy of the game, the server's own
	// download is read instead: a jar with the real server jar inside it.
	inner := filepath.Join(t.TempDir(), "inner.jar")
	writeZip(t, inner, map[string]string{"assets/minecraft/lang/en_us.json": `{"item.minecraft.emerald":"Emerald"}`})
	data, _ := os.ReadFile(inner)
	bundle := filepath.Join(t.TempDir(), "bundle.jar")
	writeZip(t, bundle, map[string]string{"META-INF/versions/1.21.1/server-1.21.1.jar": string(data)})
	if got := itemsInJar(bundle); len(got) != 1 || got[0].ID != "minecraft:emerald" {
		t.Fatalf("bundled server jar: %v", got)
	}

	// Nothing reaches the server unless it is a plain item id for someone online.
	for _, bad := range [][2]string{{"Zavi", "minecraft:diamond 64\nstop"}, {"Zavi", "diamond"}, {"Za vi", "minecraft:diamond"}} {
		if _, err := a.giveItem(bad[0], bad[1], 1); err == nil {
			t.Fatalf("%q should be refused", bad)
		}
	}
	if _, err := a.giveItem("Zavi", "minecraft:diamond", 0); err == nil {
		t.Fatal("an amount of 0 should be refused")
	}
	if _, err := a.giveItem("Zavi", "minecraft:diamond", 1); err == nil || !strings.Contains(err.Error(), "not running") {
		t.Fatalf("giving while stopped: %v", err)
	}
}

// With real files (opt-in): MODSYNC_ITEMS_JARS="a.jar b.jar" go test -run TestRealItems -v .
func TestRealItems(t *testing.T) {
	jars := strings.Fields(os.Getenv("MODSYNC_ITEMS_JARS"))
	if len(jars) == 0 {
		t.Skip("set MODSYNC_ITEMS_JARS to run")
	}
	var all []GameItem
	for _, j := range jars {
		items := itemsInJar(j)
		t.Logf("%s: %d items", filepath.Base(j), len(items))
		all = append(all, items...)
	}
	for _, q := range []string{"diamond", "backpack", "water", "katana", "tomato"} {
		var names []string
		for _, it := range searchItems(all, q, 6) {
			names = append(names, it.Name+" ("+it.ID+")")
		}
		t.Logf("%q -> %s", q, strings.Join(names, ", "))
	}
}
