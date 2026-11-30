package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"
)

// The Players part of the Server tab: who is online, who has played, and
// the things a host does about them (kick, ban, make operator, whitelist,
// reset). The list is read from the server's own files; kicking, banning
// and the like are typed into the running server's console, so the server
// itself keeps those files right.

var uuidRe = regexp.MustCompile(`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`)

// Player is one row of the list.
type Player struct {
	Name        string `json:"name"`
	UUID        string `json:"uuid,omitempty"`
	Online      bool   `json:"online"`
	Op          bool   `json:"op"`
	Banned      bool   `json:"banned"`
	Whitelisted bool   `json:"whitelisted"`
	HasData     bool   `json:"hasData"`            // has saved progress in the world
	LastSeen    string `json:"lastSeen,omitempty"` // when that progress was last saved
}

// PlayerList is what the Players panel shows.
type PlayerList struct {
	Players   []Player `json:"players"`
	Whitelist bool     `json:"whitelist"` // only whitelisted players may join
	Running   bool     `json:"running"`
}

// readNamed reads one of the server's player lists (ops.json and so on):
// a JSON array of entries with a name and a uuid.
func readNamed(path string) []struct{ Name, UUID string } {
	var raw []struct {
		Name string `json:"name"`
		UUID string `json:"uuid"`
	}
	data, err := os.ReadFile(path)
	if err != nil || json.Unmarshal(data, &raw) != nil {
		return nil
	}
	var out []struct{ Name, UUID string }
	for _, e := range raw {
		if playerNameRe.MatchString(e.Name) {
			out = append(out, struct{ Name, UUID string }{e.Name, strings.ToLower(e.UUID)})
		}
	}
	return out
}

// playerDataDirs are the folders of a world that hold one file per player,
// in the layouts different Minecraft versions use.
func playerDataDirs(world string) []string {
	return []string{
		filepath.Join(world, "playerdata"), filepath.Join(world, "stats"), filepath.Join(world, "advancements"),
		filepath.Join(world, "players", "data"), filepath.Join(world, "players", "stats"), filepath.Join(world, "players", "advancements"),
	}
}

// playerFiles lists the files holding one player's progress.
func playerFiles(world, uuid string) []string {
	var out []string
	if !uuidRe.MatchString(uuid) {
		return nil
	}
	// Every file named after the player: the game's own (.dat, .dat_old,
	// .json) and the ones mods keep beside them under the same name.
	for _, dir := range playerDataDirs(world) {
		entries, _ := os.ReadDir(dir)
		for _, e := range entries {
			if e.Type().IsRegular() && strings.HasPrefix(strings.ToLower(e.Name()), uuid) {
				out = append(out, filepath.Join(dir, e.Name()))
			}
		}
	}
	return out
}

func whitelistOn(serverDir string) bool {
	data, _ := os.ReadFile(propsPath(serverDir))
	for _, line := range strings.Split(string(data), "\n") {
		if v, ok := strings.CutPrefix(strings.TrimSpace(line), "white-list="); ok {
			return strings.TrimSpace(v) == "true"
		}
	}
	return false
}

// setServerProp changes one line of server.properties, keeping the rest.
func setServerProp(serverDir, key, val string) error {
	data, _ := os.ReadFile(propsPath(serverDir))
	lines := strings.Split(strings.TrimRight(strings.ReplaceAll(string(data), "\r\n", "\n"), "\n"), "\n")
	found := false
	for i, line := range lines {
		if k, _, ok := strings.Cut(line, "="); ok && strings.TrimSpace(k) == key {
			lines[i], found = key+"="+val, true
		}
	}
	if !found {
		lines = append(lines, key+"="+val)
	}
	if err := os.MkdirAll(serverDir, 0o755); err != nil {
		return err
	}
	return writeFileAtomic(propsPath(serverDir), []byte(strings.TrimLeft(strings.Join(lines, "\n"), "\n")+"\n"))
}

func (s *serverProc) onlineNames() map[string]bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	out := map[string]bool{}
	for n := range s.online {
		out[n] = true
	}
	return out
}

// listPlayers gathers everyone the server knows about.
func listPlayers(serverDir string, online map[string]bool) []Player {
	byName := map[string]*Player{}
	get := func(name, uuid string) *Player {
		p := byName[strings.ToLower(name)]
		if p == nil {
			p = &Player{Name: name}
			byName[strings.ToLower(name)] = p
		}
		if p.UUID == "" && uuidRe.MatchString(uuid) {
			p.UUID = uuid
		}
		return p
	}
	for _, e := range readNamed(filepath.Join(serverDir, "usercache.json")) {
		get(e.Name, e.UUID)
	}
	for _, e := range readNamed(filepath.Join(serverDir, "ops.json")) {
		get(e.Name, e.UUID).Op = true
	}
	for _, e := range readNamed(filepath.Join(serverDir, "banned-players.json")) {
		get(e.Name, e.UUID).Banned = true
	}
	for _, e := range readNamed(filepath.Join(serverDir, "whitelist.json")) {
		get(e.Name, e.UUID).Whitelisted = true
	}
	for name := range online {
		get(name, "").Online = true
	}
	world := filepath.Join(serverDir, worldName(serverDir))
	out := make([]Player, 0, len(byName))
	for _, p := range byName {
		var newest time.Time
		for _, f := range playerFiles(world, p.UUID) {
			if st, err := os.Stat(f); err == nil && st.ModTime().After(newest) {
				newest = st.ModTime()
			}
			p.HasData = true
		}
		if p.HasData {
			p.LastSeen = newest.Format(time.RFC3339)
		}
		out = append(out, *p)
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].Online != out[j].Online {
			return out[i].Online
		}
		return strings.ToLower(out[i].Name) < strings.ToLower(out[j].Name)
	})
	return out
}

func (a *App) players() (*PlayerList, error) {
	dir := a.serverDir()
	if dir == "" {
		return nil, errors.New("set up your pack on the Share tab first")
	}
	status, _ := a.server.snapshot()
	return &PlayerList{Players: listPlayers(dir, a.server.onlineNames()), Whitelist: whitelistOn(dir), Running: status == serverRunning}, nil
}

// playerAction does one thing to one player. Everything except "reset" is
// a console command, so it needs the server running.
func (a *App) playerAction(name, action string) (string, error) {
	if !playerNameRe.MatchString(name) {
		return "", errors.New("that is not a Minecraft player name (letters, numbers and _ only, up to 16)")
	}
	dir := a.serverDir()
	if dir == "" {
		return "", errors.New("set up your pack on the Share tab first")
	}
	if action == "reset" {
		return a.resetPlayer(dir, name)
	}
	commands := map[string][2]string{
		"kick":        {"kick %s Kicked by the host", "Kicked %s."},
		"ban":         {"ban %s Banned by the host", "Banned %s. They cannot join until you unban them."},
		"unban":       {"pardon %s", "Unbanned %s."},
		"op":          {"op %s", "%s is now an operator and can use every command."},
		"deop":        {"deop %s", "%s is no longer an operator."},
		"whitelist":   {"whitelist add %s", "Added %s to the whitelist."},
		"unwhitelist": {"whitelist remove %s", "Removed %s from the whitelist."},
	}
	c, ok := commands[action]
	if !ok {
		return "", errors.New("bad request")
	}
	if status, _ := a.server.snapshot(); status != serverRunning {
		return "", errors.New("start the server first: this is done by the running server")
	}
	if err := a.serverCommand(fmt.Sprintf(c[0], name)); err != nil {
		return "", err
	}
	time.Sleep(400 * time.Millisecond) // let the server write its lists before they are read again
	return fmt.Sprintf(c[1], name), nil
}

// teleport moves one online player to where another is.
func (a *App) teleport(who, to string) (string, error) {
	if !playerNameRe.MatchString(who) || !playerNameRe.MatchString(to) || who == to {
		return "", errors.New("choose two different players")
	}
	if status, _ := a.server.snapshot(); status != serverRunning {
		return "", errors.New("the server is not running")
	}
	online := a.server.onlineNames()
	for _, n := range []string{who, to} {
		if !online[n] {
			return "", fmt.Errorf("%s is not online", n)
		}
	}
	if err := a.serverCommand(fmt.Sprintf("tp %s %s", who, to)); err != nil {
		return "", err
	}
	return fmt.Sprintf("Teleported %s to %s.", who, to), nil
}

var (
	deathPosRe = regexp.MustCompile(`pos: \[I; (-?\d+), (-?\d+), (-?\d+)\]`)
	deathDimRe = regexp.MustCompile(`dimension: "([a-z0-9_.-]+:[a-z0-9_./-]+)"`)
)

// teleportToDeath sends an online player back to where they last died.
// The game remembers that place for each player; the server is asked for
// it and then told to move them there, in whichever dimension it was.
func (a *App) teleportToDeath(name string) (string, error) {
	if !playerNameRe.MatchString(name) {
		return "", errors.New("unknown player")
	}
	if status, _ := a.server.snapshot(); status != serverRunning {
		return "", errors.New("the server is not running")
	}
	if !a.server.onlineNames()[name] {
		return "", fmt.Errorf("%s is not online", name)
	}
	answer, err := a.ask("data get entity "+name+" LastDeathLocation", func(l string) bool {
		return strings.HasPrefix(l, name+" has the following entity data") || strings.HasPrefix(l, "Found no elements matching") || strings.HasPrefix(l, "No entity was found")
	})
	if err != nil {
		return "", err
	}
	pos, dim := deathPosRe.FindStringSubmatch(answer), deathDimRe.FindStringSubmatch(answer)
	if pos == nil || dim == nil {
		return "", fmt.Errorf("%s has not died on this server, so there is nowhere to go back to", name)
	}
	if err := a.serverCommand(fmt.Sprintf("execute in %s run tp %s %s %s %s", dim[1], name, pos[1], pos[2], pos[3])); err != nil {
		return "", err
	}
	where := strings.ReplaceAll(strings.TrimPrefix(dim[1], "minecraft:"), "_", " ")
	return fmt.Sprintf("Sent %s back to where they last died (%s %s %s in %s).", name, pos[1], pos[2], pos[3], where), nil
}

// resetPlayer removes a player's saved progress (inventory, position,
// statistics, advancements), so they start over the next time they join.
// Someone who is online is kicked first: the server saves a player as they
// leave, which would otherwise put the progress straight back.
func (a *App) resetPlayer(dir, name string) (string, error) {
	uuid := ""
	for _, p := range listPlayers(dir, nil) {
		if strings.EqualFold(p.Name, name) {
			uuid, name = p.UUID, p.Name
		}
	}
	if uuid == "" {
		return "", fmt.Errorf("%s has not played on this server, so there is nothing to reset", name)
	}
	if status, _ := a.server.snapshot(); status == serverStarting || status == serverStopping {
		return "", errors.New("wait for the server to finish starting or stopping")
	}
	if a.server.onlineNames()[name] {
		if err := a.serverCommand(fmt.Sprintf("kick %s Your progress is being reset by the host", name)); err != nil {
			return "", err
		}
		deadline := time.Now().Add(8 * time.Second)
		for a.server.onlineNames()[name] {
			if time.Now().After(deadline) {
				return "", fmt.Errorf("%s is still online; kick them and try again", name)
			}
			time.Sleep(200 * time.Millisecond)
		}
		time.Sleep(700 * time.Millisecond) // the save on leaving
	}
	files := playerFiles(filepath.Join(dir, worldName(dir)), uuid)
	if len(files) == 0 {
		return "", fmt.Errorf("%s has no saved progress to reset", name)
	}
	// Moved aside rather than deleted, so a reset can be undone by hand.
	world := filepath.Join(dir, worldName(dir))
	keep := filepath.Join(dir, "player-resets", name+"-"+time.Now().Format("2006-01-02_15.04.05"))
	for _, f := range files {
		rel, err := filepath.Rel(world, f)
		if err != nil {
			return "", err
		}
		dst := filepath.Join(keep, rel)
		if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
			return "", err
		}
		if err := os.Rename(f, dst); err != nil {
			return "", err
		}
	}
	return fmt.Sprintf("Reset %s: they start fresh the next time they join. Their old files were moved to player-resets in the server folder.", name), nil
}

// setWhitelist turns "only whitelisted players may join" on or off.
func (a *App) setWhitelist(on bool) error {
	dir := a.serverDir()
	if dir == "" {
		return errors.New("set up your pack on the Share tab first")
	}
	if status, _ := a.server.snapshot(); status == serverRunning {
		word := "off"
		if on {
			word = "on"
		}
		if err := a.serverCommand("whitelist " + word); err != nil {
			return err
		}
	} else if status != serverStopped {
		return errors.New("wait for the server to finish starting or stopping")
	}
	// Also in the settings file, so it holds at the next start. Enforcing
	// it means turning it on also removes players who are not on the list.
	if err := setServerProp(dir, "white-list", fmt.Sprint(on)); err != nil {
		return err
	}
	return setServerProp(dir, "enforce-whitelist", fmt.Sprint(on))
}
