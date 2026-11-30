package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

// Minecraft itself only remembers where each player died last. The
// launcher keeps a short history: when the console reports a death, it asks
// the server where that was and writes it down, so the Players view can
// offer any of a player's recent death points to go back to.

const deathsKept = 10

// DeathPoint is one place a player died.
type DeathPoint struct {
	At    string `json:"at"`
	X     string `json:"x"`
	Y     string `json:"y"`
	Z     string `json:"z"`
	Dim   string `json:"dim"`   // e.g. minecraft:the_nether
	Cause string `json:"cause"` // e.g. "fell from a high place"
}

var deathsMu sync.Mutex

func deathsPath(serverDir string) string { return filepath.Join(serverDir, "psychos-deaths.json") }

// readDeaths returns every player's recorded death points, newest first.
func readDeaths(serverDir string) map[string][]DeathPoint {
	out := map[string][]DeathPoint{}
	if data, err := os.ReadFile(deathsPath(serverDir)); err == nil {
		json.Unmarshal(data, &out)
	}
	return out
}

// deathLocation asks the running server where a player last died.
func (a *App) deathLocation(name string) (x, y, z, dim string, err error) {
	answer, err := a.ask("data get entity "+name+" LastDeathLocation", true, func(l string) bool {
		return strings.HasPrefix(l, name+" has the following entity data") || strings.HasPrefix(l, "Found no elements matching") || strings.HasPrefix(l, "No entity was found")
	})
	if err != nil {
		return "", "", "", "", err
	}
	pos, d := deathPosRe.FindStringSubmatch(answer), deathDimRe.FindStringSubmatch(answer)
	if pos == nil || d == nil {
		return "", "", "", "", fmt.Errorf("%s has not died on this server, so there is nowhere to go back to", name)
	}
	return pos[1], pos[2], pos[3], d[1], nil
}

// recordDeath notes where a player has just died.
func (a *App) recordDeath(name, cause string) {
	dir := a.serverDir()
	if dir == "" || !playerNameRe.MatchString(name) {
		return
	}
	x, y, z, dim, err := a.deathLocation(name)
	if err != nil {
		return
	}
	deathsMu.Lock()
	defer deathsMu.Unlock()
	all := readDeaths(dir)
	list := all[name]
	// The console line may not have been a death after all (anything a mod
	// prints that starts with a player's name looks like one): the place
	// the game remembers is then unchanged, and nothing is added.
	if len(list) > 0 && list[0].X == x && list[0].Y == y && list[0].Z == z && list[0].Dim == dim {
		return
	}
	if len(cause) > 120 {
		cause = cause[:120]
	}
	list = append([]DeathPoint{{At: time.Now().Format(time.RFC3339), X: x, Y: y, Z: z, Dim: dim, Cause: cause}}, list...)
	if len(list) > deathsKept {
		list = list[:deathsKept]
	}
	all[name] = list
	data, _ := json.MarshalIndent(all, "", " ")
	writeFileAtomic(deathsPath(dir), data)
}

func dimensionName(dim string) string {
	return strings.ReplaceAll(strings.TrimPrefix(dim, "minecraft:"), "_", " ")
}

// teleportToDeath sends an online player back to a place they died: the
// recorded death point from the given time, or with no time the one the
// game itself remembers (their latest).
func (a *App) teleportToDeath(name, at string) (string, error) {
	if !playerNameRe.MatchString(name) {
		return "", errors.New("unknown player")
	}
	if status, _ := a.server.snapshot(); status != serverRunning {
		return "", errors.New("the server is not running")
	}
	if !a.server.onlineNames()[name] {
		return "", fmt.Errorf("%s is not online", name)
	}
	var x, y, z, dim string
	if at == "" {
		var err error
		if x, y, z, dim, err = a.deathLocation(name); err != nil {
			return "", err
		}
	} else {
		for _, d := range readDeaths(a.serverDir())[name] {
			if d.At == at {
				x, y, z, dim = d.X, d.Y, d.Z, d.Dim
			}
		}
		// What goes into the command comes from our own file; make sure it
		// is still only numbers and a dimension name.
		if !deathPosRe.MatchString(fmt.Sprintf("pos: [I; %s, %s, %s]", x, y, z)) || !deathDimRe.MatchString(fmt.Sprintf("dimension: %q", dim)) {
			return "", errors.New("that death point is no longer recorded")
		}
	}
	if err := a.serverCommand(fmt.Sprintf("execute in %s run tp %s %s %s %s", dim, name, x, y, z)); err != nil {
		return "", err
	}
	return fmt.Sprintf("Sent %s back to where they died (%s %s %s in %s).", name, x, y, z, dimensionName(dim)), nil
}
