package main

import (
	"fmt"
	"os"
	"strconv"
	"strings"
)

// More of server.properties than the handful at the top of the Settings
// card: the switches and numbers hosts most often go looking for. Each is
// one line of the file; the server reads them when it starts.

// MoreProp describes one extra setting for the Settings card.
type MoreProp struct {
	Key   string `json:"key"`   // the line in server.properties
	Label string `json:"label"` // what the host sees
	Help  string `json:"help,omitempty"`
	Kind  string `json:"kind"` // "bool" or "int"
	Def   string `json:"def"`  // Minecraft's own default
	Min   int    `json:"min"`
	Max   int    `json:"max"`
	Unit  string `json:"unit,omitempty"`
	Value string `json:"value"` // what the file says now
}

var moreProps = []MoreProp{
	{Key: "allow-flight", Label: "Allow flying", Kind: "bool", Def: "false",
		Help: "Off, the server kicks anyone in the air for a few seconds (\"Flying is not enabled\"). Modded servers should have it on: jetpacks, wings, mounts and many mod abilities count as flying."},
	{Key: "hardcore", Label: "Hardcore", Kind: "bool", Def: "false",
		Help: "Players who die become spectators and cannot respawn."},
	{Key: "force-gamemode", Label: "Force the server's game mode", Kind: "bool", Def: "false",
		Help: "Players are put back into the server's game mode every time they join."},
	{Key: "enable-command-block", Label: "Command blocks work", Kind: "bool", Def: "false"},
	{Key: "allow-nether", Label: "The Nether exists", Kind: "bool", Def: "true",
		Help: "Off, Nether portals do nothing."},
	{Key: "spawn-monsters", Label: "Monsters spawn", Kind: "bool", Def: "true"},
	{Key: "spawn-animals", Label: "Animals spawn", Kind: "bool", Def: "true"},
	{Key: "spawn-npcs", Label: "Villagers spawn", Kind: "bool", Def: "true"},
	{Key: "view-distance", Label: "View distance", Kind: "int", Def: "10", Min: 3, Max: 32, Unit: "chunks",
		Help: "How far the server sends the world to players. Lower it if the server lags."},
	{Key: "simulation-distance", Label: "Simulation distance", Kind: "int", Def: "10", Min: 3, Max: 32, Unit: "chunks",
		Help: "How far from a player mobs move, crops grow and machines run."},
	{Key: "spawn-protection", Label: "Spawn protection", Kind: "int", Def: "16", Min: 0, Max: 64, Unit: "blocks",
		Help: "Only operators can build this close to the world spawn. 0 turns it off."},
	{Key: "player-idle-timeout", Label: "Kick idle players after", Kind: "int", Def: "0", Min: 0, Max: 1440, Unit: "minutes",
		Help: "0 never kicks anyone for standing still."},
}

// readMoreProps returns the extra settings with their current values.
func readMoreProps(serverDir string) []MoreProp {
	// A server that has not been set up yet gets flying allowed (see
	// writeServerProps), so that is what to show for it.
	now := map[string]string{"allow-flight": "true"}
	if data, err := os.ReadFile(propsPath(serverDir)); err == nil && serverDir != "" {
		delete(now, "allow-flight")
		for _, line := range strings.Split(string(data), "\n") {
			if k, v, ok := strings.Cut(strings.TrimSpace(line), "="); ok && !strings.HasPrefix(k, "#") {
				now[strings.TrimSpace(k)] = strings.TrimSpace(v)
			}
		}
	}
	out := make([]MoreProp, len(moreProps))
	for i, p := range moreProps {
		p.Value = p.Def
		if v, ok := now[p.Key]; ok && validMoreProp(p, v) == nil {
			p.Value = v
		}
		out[i] = p
	}
	return out
}

func validMoreProp(p MoreProp, v string) error {
	switch p.Kind {
	case "bool":
		if v != "true" && v != "false" {
			return fmt.Errorf("%s must be on or off", p.Label)
		}
	case "int":
		n, err := strconv.Atoi(v)
		if err != nil || n < p.Min || n > p.Max {
			return fmt.Errorf("%s must be a number from %d to %d", p.Label, p.Min, p.Max)
		}
	}
	return nil
}

// writeMoreProps saves the given extra settings, refusing anything that is
// not one of them or not a valid value.
func writeMoreProps(serverDir string, values map[string]string) error {
	for key, v := range values {
		var spec *MoreProp
		for i := range moreProps {
			if moreProps[i].Key == key {
				spec = &moreProps[i]
			}
		}
		if spec == nil {
			return fmt.Errorf("unknown setting %q", key)
		}
		if err := validMoreProp(*spec, v); err != nil {
			return err
		}
	}
	for _, p := range moreProps { // in a steady order
		if v, ok := values[p.Key]; ok {
			if err := setServerProp(serverDir, p.Key, v); err != nil {
				return err
			}
		}
	}
	return nil
}
