package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"sync"
)

// Giving items from the Players view needs a list of what exists, mods
// included. Every mod (and the game itself) carries its English names in a
// language file, keyed by item id; the launcher reads those to build a
// searchable list, so the host can type "diamond" rather than know an id.

// GameItem is something that can be given.
type GameItem struct {
	ID   string `json:"id"`   // e.g. minecraft:diamond
	Name string `json:"name"` // e.g. Diamond
}

var (
	itemKeyRe = regexp.MustCompile(`^(item|block)\.([a-z0-9_-]+)\.([a-z0-9_/-]+)$`)
	itemIDRe  = regexp.MustCompile(`^[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,128}$`)
	langFile  = regexp.MustCompile(`^assets/([a-z0-9_.-]+)/lang/en_us\.json$`)
)

// itemsInJar reads the items a jar names. A name only counts when the jar
// also has an item model for it: water and fire, say, are named blocks
// that cannot be held, and mods name things that are not items at all. A
// jar with no models, such as the server's own, is taken at its word.
func itemsInJar(path string) []GameItem {
	zr, err := zip.OpenReader(path)
	if err != nil {
		return nil
	}
	defer zr.Close()
	out := itemsInZip(&zr.Reader)
	if len(out) > 0 {
		return out
	}
	// Mojang's server download is a jar holding the real server jar.
	for _, f := range zr.File {
		if !bundledServerRe.MatchString(f.Name) || f.UncompressedSize64 > 200<<20 {
			continue
		}
		rc, err := f.Open()
		if err != nil {
			continue
		}
		data, err := io.ReadAll(io.LimitReader(rc, 200<<20))
		rc.Close()
		if err != nil {
			continue
		}
		if inner, err := zip.NewReader(bytes.NewReader(data), int64(len(data))); err == nil {
			return itemsInZip(inner)
		}
	}
	return nil
}

var bundledServerRe = regexp.MustCompile(`^META-INF/versions/[^/]+/server-[^/]+\.jar$`)

// psychoTokenID stands for the Psycho Token in the item list. The token
// is not an item of its own kind (it is a marked gold nugget, which is how
// the Psycho Tokens mod works without anything on players' computers), so
// it is given with that mod's own command rather than with "give".
const (
	psychoTokenID = "psychotokens:psycho_token"
	psychoWarpID  = "psychotokens:psycho_warp" // the single warp of Psycho Tokens before 1.3.0
	psychoDeathID = "psychotokens:psycho_death"
	psychoHomeID  = "psychotokens:psycho_home"
	// Added by Psycho Tokens 1.5.0.
	psychoPortalID = "psychotokens:psycho_portal"
	psychoSummonID = "psychotokens:psycho_summon"
	// Added by Psycho Tokens 1.7.0.
	psychoNoteID = "psychotokens:psycho_death_note"
	// Added by Psycho Tokens 1.11.0: one pull of the pet gacha.
	psychoCapsuleID = "psychotokens:psycho_pet_capsule"
)

// psychoWarpGive maps each warp to the mod command that gives it.
var psychoWarpGive = map[string]string{psychoWarpID: "givewarp", psychoDeathID: "givedeath", psychoHomeID: "givehome",
	psychoPortalID: "giveportal", psychoSummonID: "givesummon", psychoNoteID: "givenote", psychoCapsuleID: "givecapsule"}

func itemsInZip(zr *zip.Reader) []GameItem {
	for _, f := range zr.File {
		if f.Name == "zavi/psychotokens/Tokens.class" {
			out := []GameItem{{ID: psychoTokenID, Name: "Psycho Token"}}
			// 1.3.0 split the Psycho Warp into two; Deaths.class came with that.
			has := map[string]bool{}
			for _, g := range zr.File {
				has[g.Name] = true
			}
			switch {
			case has["zavi/psychotokens/Deaths.class"]:
				out = append(out, GameItem{ID: psychoDeathID, Name: "Psycho Death"}, GameItem{ID: psychoHomeID, Name: "Psycho Home"})
				if has["zavi/psychotokens/Portals.class"] {
					out = append(out, GameItem{ID: psychoPortalID, Name: "Psycho Portal"}, GameItem{ID: psychoSummonID, Name: "Psycho Summon"})
				}
				if has["zavi/psychotokens/DeathNote.class"] {
					out = append(out, GameItem{ID: psychoNoteID, Name: "Psycho Death Note"})
				}
				if has["zavi/psychotokens/pets/PetGacha.class"] {
					out = append(out, GameItem{ID: psychoCapsuleID, Name: "Psycho Pet Capsule"})
				}
			case has["zavi/psychotokens/Warp.class"]:
				out = append(out, GameItem{ID: psychoWarpID, Name: "Psycho Warp"})
			}
			return out
		}
	}
	models := map[string]bool{}
	var langs []*zip.File
	for _, f := range zr.File {
		if langFile.MatchString(f.Name) {
			langs = append(langs, f)
			continue
		}
		// assets/<ns>/models/item/<name>.json, or assets/<ns>/items/<name>.json in newer versions
		parts := strings.SplitN(f.Name, "/", 4)
		if len(parts) == 4 && parts[0] == "assets" && strings.HasSuffix(parts[3], ".json") {
			rest := strings.TrimSuffix(parts[3], ".json")
			if name, ok := strings.CutPrefix(rest, "item/"); ok && parts[2] == "models" {
				models[parts[1]+":"+name] = true
			} else if parts[2] == "items" {
				models[parts[1]+":"+rest] = true
			}
		}
	}
	var out []GameItem
	for _, f := range langs {
		if f.UncompressedSize64 > 8<<20 {
			continue
		}
		rc, err := f.Open()
		if err != nil {
			continue
		}
		data, _ := io.ReadAll(io.LimitReader(rc, 8<<20))
		rc.Close()
		var names map[string]any
		if json.Unmarshal(data, &names) != nil {
			continue
		}
		for key, v := range names {
			name, _ := v.(string)
			m := itemKeyRe.FindStringSubmatch(key)
			if m == nil || name == "" || len(name) > 80 {
				continue
			}
			id := m[2] + ":" + m[3]
			if len(models) > 0 && !models[id] {
				continue
			}
			out = append(out, GameItem{ID: id, Name: name})
		}
	}
	return out
}

type itemCache struct {
	mu    sync.Mutex
	key   string
	items []GameItem
}

// gameItems lists every item of the host's server: the game's own and each
// mod's. The result is kept until the mods change.
func (a *App) gameItems() ([]GameItem, error) {
	dir := a.serverDir()
	a.mu.Lock()
	c := a.set.Host
	a.mu.Unlock()
	if dir == "" {
		return nil, errors.New("set up your pack on the Share tab first")
	}
	var jars []string
	// The game itself: the client's jar from the Minecraft Launcher (which
	// also has the models), or else the server's own.
	client := filepath.Join(a.launcherData(), "versions", c.Minecraft, c.Minecraft+".jar")
	if fileExists(client) {
		jars = append(jars, client)
	} else {
		for _, pattern := range []string{filepath.Join(dir, "versions", "*", "server-*.jar"), filepath.Join(dir, ".fabric", "server", "*.jar"), filepath.Join(dir, "server.jar")} {
			if found, _ := filepath.Glob(pattern); len(found) > 0 {
				jars = append(jars, found[0])
				break
			}
		}
	}
	modDir := filepath.Join(dir, "mods")
	if entries, _ := os.ReadDir(modDir); len(entries) == 0 {
		modDir = filepath.Join(c.GameDir, "mods") // server not started yet
	}
	mods, _ := filepath.Glob(filepath.Join(modDir, "*.jar"))
	sort.Strings(mods)
	jars = append(jars, mods...)
	var key strings.Builder
	for _, j := range jars {
		if st, err := os.Stat(j); err == nil {
			fmt.Fprintf(&key, "%s|%d|%d\n", j, st.Size(), st.ModTime().UnixNano())
		}
	}
	a.items.mu.Lock()
	defer a.items.mu.Unlock()
	if a.items.key == key.String() && a.items.items != nil {
		return a.items.items, nil
	}
	seen := map[string]bool{}
	var all []GameItem
	for _, j := range jars {
		for _, it := range itemsInJar(j) {
			if !seen[it.ID] && itemIDRe.MatchString(it.ID) {
				seen[it.ID] = true
				all = append(all, it)
			}
		}
	}
	sort.Slice(all, func(i, k int) bool { return strings.ToLower(all[i].Name) < strings.ToLower(all[k].Name) })
	a.items.key, a.items.items = key.String(), all
	return all, nil
}

// searchItems finds items by name or id: names that start with the words
// typed come first, then names containing them, then ids.
func searchItems(all []GameItem, query string, limit int) []GameItem {
	words := strings.Fields(strings.ToLower(query))
	if len(words) == 0 {
		return []GameItem{}
	}
	type hit struct {
		item GameItem
		rank int
	}
	var hits []hit
	q := strings.Join(words, " ")
	for _, it := range all {
		name, id := strings.ToLower(it.Name), strings.ToLower(it.ID)
		ok := true
		for _, w := range words {
			if !strings.Contains(name, w) && !strings.Contains(id, w) {
				ok = false
				break
			}
		}
		if !ok {
			continue
		}
		rank := 3
		switch {
		case name == q:
			rank = 0
		case strings.HasPrefix(name, q):
			rank = 1
		case strings.Contains(name, q):
			rank = 2
		}
		if strings.HasPrefix(id, "minecraft:") {
			rank = rank*2 - 1 // the game's own before a mod's of the same standing
		} else {
			rank = rank * 2
		}
		hits = append(hits, hit{it, rank})
	}
	sort.SliceStable(hits, func(i, k int) bool {
		if hits[i].rank != hits[k].rank {
			return hits[i].rank < hits[k].rank
		}
		return len(hits[i].item.Name) < len(hits[k].item.Name)
	})
	out := []GameItem{}
	for i := 0; i < len(hits) && i < limit; i++ {
		out = append(out, hits[i].item)
	}
	return out
}

// giveItem gives an online player some of an item.
func (a *App) giveItem(name, item string, count int) (string, error) {
	if !playerNameRe.MatchString(name) {
		return "", errors.New("unknown player")
	}
	if !itemIDRe.MatchString(item) {
		return "", errors.New("choose an item from the list")
	}
	if count < 1 || count > 6400 {
		return "", errors.New("the amount can be 1 to 6400")
	}
	if status, _ := a.server.snapshot(); status != serverRunning {
		return "", errors.New("the server is not running")
	}
	if !a.server.onlineNames()[name] {
		return "", fmt.Errorf("%s is not online", name)
	}
	command := fmt.Sprintf("give %s %s %d", name, item, count)
	if item == psychoTokenID {
		if count > 640 {
			return "", errors.New("up to 640 Psycho Tokens at a time")
		}
		command = fmt.Sprintf("psychotokens give %s %d", name, count)
	}
	if give := psychoWarpGive[item]; give != "" {
		if item == psychoNoteID && count > 16 {
			return "", errors.New("up to 16 Psycho Death Notes at a time")
		}
		if count > 64 {
			return "", errors.New("up to 64 of these at a time")
		}
		command = fmt.Sprintf("psychotokens %s %s %d", give, name, count)
	}
	answer, err := a.ask(command, false, func(l string) bool {
		return strings.HasPrefix(l, "Gave ") || strings.Contains(l, "Unknown item") || strings.Contains(l, "No player was found") ||
			strings.Contains(l, "Can't give more than") || strings.Contains(l, "Incorrect argument") || strings.Contains(l, "<--[HERE]")
	})
	if err != nil {
		// Sent, but the server said nothing we recognise.
		return fmt.Sprintf("Sent: %s. The server console shows the result.", command), nil
	}
	if !strings.HasPrefix(answer, "Gave ") {
		return "", fmt.Errorf("the server refused: %s", answer)
	}
	return answer + ".", nil
}
