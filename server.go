package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

// Running a Minecraft multiplayer server for the host's own pack. The
// server lives in its own folder (world, settings, logs), gets the pack's
// mods minus the client-only ones, and runs on Mojang's Java.

const (
	serverStopped  = "stopped"
	serverStarting = "starting"
	serverRunning  = "running"
	serverStopping = "stopping"
)

type serverProc struct {
	mu     sync.Mutex
	status string
	lines  []string
	keeper *keeperClient // the helper process running the server, while there is one
	done   chan struct{}

	online  map[string]bool // players in the game right now
	waiting []chan string   // each receives the console lines as they arrive
	started time.Time       // when the server last came up
	saves   int             // how many times it has reported saving the world

	hushHelp   int             // above zero while the launcher reads the server's command list, which stays out of the console
	reloads    []ReloadCommand // the server's reload commands, as found for the run that began at reloadsFor
	reloadsFor time.Time
}

func (s *serverProc) log(format string, a ...any) {
	line := fmt.Sprintf(format, a...)
	s.mu.Lock()
	s.lines = append(s.lines, line)
	if len(s.lines) > 600 {
		s.lines = s.lines[len(s.lines)-600:]
	}
	s.mu.Unlock()
}

func (s *serverProc) snapshot() (string, []string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	st := s.status
	if st == "" {
		st = serverStopped
	}
	return st, append([]string{}, s.lines...)
}

// serverMemoryMB is the default memory for the server: a quarter of the
// computer's RAM (the host usually plays on the same machine), 2 to 6 GB.
func serverMemoryMB(totalMB int) int {
	mb := (totalMB/4 + 256) / 512 * 512
	if mb < 2048 {
		mb = 2048
	}
	if mb > 6144 {
		mb = 6144
	}
	return mb
}

// ---- which mods go on the server ----

// ServerMod is one of the host's mods and whether the server gets it.
type ServerMod struct {
	File    string `json:"file"`
	Include bool   `json:"include"`
	Auto    bool   `json:"auto"`   // what The Psychos would choose by itself
	Reason  string `json:"reason"` // why it is left out, or a hint that it might need to be
}

// modEnvironment reads a Fabric mod's own declaration of where it runs:
// "client", "server", or "*" for both (also when it cannot be read).
func modEnvironment(jar string) string {
	zr, err := zip.OpenReader(jar)
	if err != nil {
		return "*"
	}
	defer zr.Close()
	for _, f := range zr.File {
		if f.Name != "fabric.mod.json" && f.Name != "quilt.mod.json" {
			continue
		}
		rc, err := f.Open()
		if err != nil {
			return "*"
		}
		data, _ := io.ReadAll(io.LimitReader(rc, 4<<20))
		rc.Close()
		var meta struct {
			Environment string `json:"environment"`
		}
		// Some mods ship slightly invalid JSON; fall back to a plain search.
		if json.Unmarshal(data, &meta) != nil {
			if m := regexp.MustCompile(`"environment"\s*:\s*"(\w+|\*)"`).FindSubmatch(data); m != nil {
				meta.Environment = string(m[1])
			}
		}
		if meta.Environment == "client" || meta.Environment == "server" {
			return meta.Environment
		}
		return "*"
	}
	return "*"
}

// modrinthServerSides asks Modrinth, for jars it knows, whether the project
// works on servers. It returns sha1 -> "required" | "optional" | "unsupported".
func modrinthServerSides(api string, sha1s []string) map[string]string {
	out := map[string]string{}
	if api == "" || len(sha1s) == 0 {
		return out
	}
	client := &http.Client{Timeout: 30 * time.Second}
	do := func(req *http.Request, v any) bool {
		req.Header.Set("User-Agent", userAgent)
		resp, err := client.Do(req)
		if err != nil {
			return false
		}
		defer resp.Body.Close()
		return resp.StatusCode == 200 && json.NewDecoder(io.LimitReader(resp.Body, 64<<20)).Decode(v) == nil
	}
	body, _ := json.Marshal(map[string]any{"hashes": sha1s, "algorithm": "sha1"})
	req, _ := http.NewRequest("POST", api+"/v2/version_files", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	var versions map[string]struct {
		ProjectID string `json:"project_id"`
	}
	if !do(req, &versions) {
		return out
	}
	var ids []string
	seen := map[string]bool{}
	for _, v := range versions {
		if v.ProjectID != "" && !seen[v.ProjectID] {
			seen[v.ProjectID] = true
			ids = append(ids, v.ProjectID)
		}
	}
	sides := map[string]string{}
	for len(ids) > 0 {
		n := min(len(ids), 100)
		q, _ := json.Marshal(ids[:n])
		ids = ids[n:]
		req, _ := http.NewRequest("GET", api+"/v2/projects", nil)
		req.URL.RawQuery = "ids=" + strings.ReplaceAll(string(q), `"`, "%22")
		var projects []struct {
			ID         string `json:"id"`
			ServerSide string `json:"server_side"`
		}
		if do(req, &projects) {
			for _, p := range projects {
				sides[p.ID] = p.ServerSide
			}
		}
	}
	for h, v := range versions {
		if s := sides[v.ProjectID]; s != "" {
			out[h] = s
		}
	}
	return out
}

// serverMods lists the host's mods with the decision for each.
func (a *App) serverMods() ([]ServerMod, []PackFile, error) {
	a.mu.Lock()
	c := a.set.Host
	overrides := map[string]bool{}
	for k, v := range a.set.ServerMods {
		overrides[k] = v
	}
	a.mu.Unlock()
	if c.GameDir == "" {
		return nil, nil, errors.New("set up your pack on the Share tab first")
	}
	files, err := a.scanner.Scan(c.GameDir, []string{"mods", "config"})
	if err != nil {
		return nil, nil, err
	}
	var hashes []string
	for _, f := range files {
		if strings.HasPrefix(f.Path, "mods/") {
			hashes = append(hashes, f.SHA1)
		}
	}
	a.mu.Lock()
	if a.serverSides == nil {
		a.serverSides = map[string]string{}
	}
	var unknown []string
	for _, h := range hashes {
		if _, ok := a.serverSides[h]; !ok {
			unknown = append(unknown, h)
		}
	}
	a.mu.Unlock()
	if len(unknown) > 0 {
		got := modrinthServerSides(a.scanner.ModrinthAPI, unknown)
		a.mu.Lock()
		for _, h := range unknown {
			a.serverSides[h] = got[h] // "" remembers that Modrinth had no answer
		}
		a.mu.Unlock()
	}
	var mods []ServerMod
	for _, f := range files {
		if !strings.HasPrefix(f.Path, "mods/") {
			continue
		}
		m := ServerMod{File: strings.TrimPrefix(f.Path, "mods/"), Auto: true}
		a.mu.Lock()
		side := a.serverSides[f.SHA1]
		a.mu.Unlock()
		switch {
		case modEnvironment(filepath.Join(c.GameDir, filepath.FromSlash(f.Path))) == "client":
			m.Auto, m.Reason = false, "client-only (says so itself)"
		case side == "unsupported":
			// Modrinth's label is only a hint: it is often set on library
			// mods that other mods need on the server, so the mod stays on.
			m.Reason = "Modrinth lists it as client-only"
		}
		m.Include = m.Auto
		if v, ok := overrides[m.File]; ok {
			m.Include = v
		}
		mods = append(mods, m)
	}
	sort.Slice(mods, func(i, j int) bool { return strings.ToLower(mods[i].File) < strings.ToLower(mods[j].File) })
	return mods, files, nil
}

// mirrorToServer copies the chosen mods and the pack's config into the
// server folder. mods/ is fully managed (extra jars are removed); a config
// file is only replaced when the host's copy changed since the last copy,
// so edits made for the server survive.
func mirrorToServer(gameDir, serverDir string, files []PackFile, mods []ServerMod) (copied, removed int, err error) {
	statePath := filepath.Join(serverDir, ".psychos-sync.json")
	state := map[string]string{}
	if data, err := os.ReadFile(statePath); err == nil {
		json.Unmarshal(data, &state)
	}
	include := map[string]bool{}
	for _, m := range mods {
		include["mods/"+m.File] = m.Include
	}
	wantMods := map[string]bool{}
	for _, f := range files {
		isMod := strings.HasPrefix(f.Path, "mods/")
		if isMod && !include[f.Path] {
			continue
		}
		dst := filepath.Join(serverDir, filepath.FromSlash(f.Path))
		need := !fileExists(dst)
		if isMod {
			wantMods[filepath.Base(dst)] = true
			if !need {
				_, h, _, herr := hashFile(dst)
				need = herr != nil || h != f.SHA512
			}
		} else if !need {
			need = state[f.Path] != f.SHA512
		}
		if need {
			if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
				return copied, removed, err
			}
			if err := copyFile(filepath.Join(gameDir, filepath.FromSlash(f.Path)), dst); err != nil {
				return copied, removed, err
			}
			copied++
		}
		state[f.Path] = f.SHA512
	}
	entries, _ := os.ReadDir(filepath.Join(serverDir, "mods"))
	for _, e := range entries {
		if e.Type().IsRegular() && strings.HasSuffix(strings.ToLower(e.Name()), ".jar") && !wantMods[e.Name()] {
			if os.Remove(filepath.Join(serverDir, "mods", e.Name())) == nil {
				removed++
			}
		}
	}
	data, _ := json.Marshal(state)
	return copied, removed, writeFileAtomic(statePath, data)
}

// ensureFabricServerJar downloads Fabric's server launcher for the pack's
// versions. On first run that launcher fetches the Minecraft server itself.
func ensureFabricServerJar(dir, mc, loader string) (string, error) {
	if !isSafeName(mc) || !isSafeName(loader) {
		return "", errors.New("bad Minecraft or loader version")
	}
	name := fmt.Sprintf("fabric-server-mc.%s-loader.%s.jar", mc, loader)
	dst := filepath.Join(dir, name)
	if fileExists(dst) {
		return name, nil
	}
	var installers []struct {
		Version string `json:"version"`
		Stable  bool   `json:"stable"`
	}
	if err := fetchJSON(fabricMeta+"/v2/versions/installer", &installers); err != nil {
		return "", fmt.Errorf("could not reach Fabric: %w", err)
	}
	installer := ""
	for _, i := range installers {
		if i.Stable && isSafeName(i.Version) {
			installer = i.Version
			break
		}
	}
	if installer == "" {
		return "", errors.New("Fabric lists no stable installer")
	}
	resp, err := httpGet(fabricMeta + fmt.Sprintf("/v2/versions/loader/%s/%s/%s/server/jar", mc, loader, installer))
	if err != nil {
		return "", fmt.Errorf("Fabric has no server for Minecraft %s with loader %s: %w", mc, loader, err)
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 50<<20))
	if err != nil {
		return "", err
	}
	if !bytes.HasPrefix(data, []byte("PK")) {
		return "", errors.New("the Fabric server download was not a jar")
	}
	return name, writeFileAtomic(dst, data)
}

func (a *App) serverDir() string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.set.Host.ID == "" {
		return ""
	}
	return filepath.Join(a.dir, "server", a.set.Host.ID)
}

// startServer prepares and launches the server in the background; progress
// and the server's own output go to the server console.
func (a *App) startServer() error {
	a.mu.Lock()
	c := a.set.Host
	eula := a.set.ServerEULA
	memory := a.set.ServerMemoryMB
	a.mu.Unlock()
	if c.GameDir == "" || c.ID == "" {
		return errors.New("set up your pack on the Share tab first")
	}
	if c.Loader != "fabric" {
		return fmt.Errorf("the server feature supports Fabric packs only for now (this pack is %s)", c.Loader)
	}
	if !eula {
		return errors.New("you need to agree to the Minecraft EULA first")
	}
	if memory < 1024 {
		memory = serverMemoryMB(physicalMemoryMB())
	}
	s := &a.server
	s.mu.Lock()
	if s.status != "" && s.status != serverStopped {
		s.mu.Unlock()
		return errors.New("the server is already running")
	}
	s.mu.Unlock()
	if a.reattachServer() {
		return nil // it was running all along, out of this launcher's sight
	}
	s.mu.Lock()
	s.status, s.lines = serverStarting, nil
	s.mu.Unlock()
	dir := a.serverDir()

	// A server is no use to friends whose mods cannot sync, so starting it
	// starts sharing too. A problem there is reported but does not hold the
	// server back.
	a.mu.Lock()
	sharing := a.sharing != nil
	a.mu.Unlock()
	if !sharing {
		if err := a.startShare(c); err != nil {
			s.log("Sharing could not be started (%v). Friends will not be able to sync until it is, from the Share tab.", err)
		} else {
			s.log("Sharing your mods as well, on port %d", c.normalizedPort())
		}
	}

	fail := func(err error) {
		s.log("Could not start: %v", err)
		s.mu.Lock()
		s.status = serverStopped
		s.mu.Unlock()
	}
	go func() {
		pr := Progress{Log: func(line string) { s.log("%s", line) }}
		if err := os.MkdirAll(dir, 0o755); err != nil {
			fail(err)
			return
		}
		s.log("Preparing the %s server (Minecraft %s, Fabric %s)", c.Name, c.Minecraft, c.LoaderVersion)
		java, err := ensureJava(a.javaRoot(), c.Minecraft, pr)
		if err != nil {
			fail(err)
			return
		}
		jar, err := ensureFabricServerJar(dir, c.Minecraft, c.LoaderVersion)
		if err != nil {
			fail(err)
			return
		}
		mods, files, err := a.serverMods()
		if err != nil {
			fail(err)
			return
		}
		copied, removed, err := mirrorToServer(c.GameDir, dir, files, mods)
		if err != nil {
			fail(err)
			return
		}
		on := 0
		for _, m := range mods {
			if m.Include {
				on++
			}
		}
		s.log("Mods on the server: %d of %d (%d files copied, %d removed)", on, len(mods), copied, removed)
		if problems := checkMods(filepath.Join(dir, "mods")); len(problems) > 0 {
			s.log("WARNING: the server will probably not start, because some mods do not fit together:")
			for _, p := range problems {
				s.log("  - %s", p.Text)
			}
			s.log("Fix these on the Share tab (Your mods), then start the server again.")
		}
		// A server with no icon of its own gets The Psychos one.
		if !fileExists(serverIconPath(dir)) {
			writeFileAtomic(serverIconPath(dir), defaultServerIcon())
		}
		// A first start gets a ready-made server.properties; later starts
		// keep whatever the host has set since.
		if !fileExists(propsPath(dir)) {
			if err := writeServerProps(dir, defaultServerProps(c.Name)); err != nil {
				fail(err)
				return
			}
		}
		eulaText := "# Agreed to by the server owner in The Psychos launcher (https://aka.ms/MinecraftEULA)\neula=true\n"
		if err := os.WriteFile(filepath.Join(dir, "eula.txt"), []byte(eulaText), 0o644); err != nil {
			fail(err)
			return
		}
		s.log("Starting the server with %.1f GB of memory", float64(memory)/1024)
		if err := a.runServer(java, jar, dir, memory); err != nil {
			fail(err)
		}
	}()
	return nil
}

var serverReady = regexp.MustCompile(`Done \([\d.,]+s\)!`)

// runServer starts the server (in its keeper) and follows it until it exits.
func (a *App) runServer(java, jar, dir string, memoryMB int) error {
	k, err := startKeeper(keeperSpec{Java: java, Jar: jar, Dir: dir, MemoryMB: memoryMB})
	if err != nil {
		return err
	}
	a.followServer(k, -1, false)
	return nil
}

// reattachServer connects to a server that is already running: one that a
// previous launcher started and left running when it updated itself (or
// crashed). It reports whether there was one.
func (a *App) reattachServer() bool {
	dir := a.serverDir()
	if dir == "" {
		return false
	}
	k, r := findKeeper(dir)
	if k == nil || !r.Running {
		return false
	}
	s := &a.server
	// Show the recent console, without treating old lines as news.
	tail := r.Lines
	if len(tail) > 500 {
		tail = tail[len(tail)-500:]
	}
	s.mu.Lock()
	s.lines = append([]string{"Connected again to the running server."}, tail...)
	s.status = serverStarting
	if r.Ready {
		s.status = serverRunning
		s.started, _ = time.Parse(time.RFC3339, r.ReadyAt)
	}
	s.mu.Unlock()
	a.followServer(k, r.Next, r.Ready)
	if r.Ready {
		k.command("list") // its answer says who is online
	}
	return true
}

// "Steve issued server command: /give Steve minecraft:diamond 64"
// (That line is written by Paper and Spigot servers only.)
var issuedCommandRe = regexp.MustCompile(`^([A-Za-z0-9_]{1,16}) issued server command: (.+)$`)

// "[Steve: Set own game mode to Creative Mode]"
// A vanilla, Fabric or Forge server does not log what an operator typed,
// only what the command did, in this form (while the logAdminCommands
// game rule is on, as it is unless someone turned it off).
var commandResultRe = regexp.MustCompile(`^\[([A-Za-z0-9_]{1,16}): (.+)\]$`)

var listReplyRe = regexp.MustCompile(`^There are \d+ of a max(?: of)? \d+ players online: ?(.*)$`)

// followServer reads the server's console from its keeper until the
// server exits. after is the last line already seen.
func (a *App) followServer(k *keeperClient, after int, ready bool) {
	s := &a.server
	done := make(chan struct{})
	s.mu.Lock()
	s.keeper, s.done = k, done
	s.mu.Unlock()
	go func() {
		watcher := &chatWatcher{}
		setOnline := func() {
			s.mu.Lock()
			s.online = map[string]bool{}
			for n := range watcher.online {
				s.online[n] = true
			}
			s.mu.Unlock()
		}
		exit, failures := "", 0
		for {
			r, err := k.lines(after, true)
			if err != nil {
				// The keeper only goes away when the server has.
				if failures++; failures >= 5 {
					exit = "lost contact with it"
					break
				}
				time.Sleep(time.Second)
				continue
			}
			failures = 0
			after = r.Next
			for _, line := range r.Lines {
				s.mu.Lock()
				hush := s.hushHelp > 0
				s.mu.Unlock()
				if m := consoleLineRe.FindStringSubmatch(line); !hush || m == nil || !strings.HasPrefix(m[1], "/") {
					s.log("%s", line)
				}
				s.mu.Lock()
				for _, ch := range s.waiting {
					select {
					case ch <- line:
					default:
					}
				}
				s.mu.Unlock()
				if e := watcher.parse(line); e != nil {
					a.toDiscord(*e)
					setOnline()
					if e.Died != "" {
						go a.recordDeath(e.Died, e.Cause) // asks the server where
					}
				}
				if m := consoleLineRe.FindStringSubmatch(line); m != nil {
					if l := listReplyRe.FindStringSubmatch(m[1]); l != nil {
						watcher.online = map[string]bool{}
						for _, n := range strings.Split(l[1], ",") {
							if n = strings.TrimSpace(n); playerNameRe.MatchString(n) {
								watcher.online[n] = true
							}
						}
						setOnline()
					}
				}
				if !ready && serverReady.MatchString(line) {
					ready = true
					s.mu.Lock()
					first := s.status == serverStarting
					if first {
						s.status, s.started = serverRunning, time.Now()
					}
					s.mu.Unlock()
					if first {
						a.toDiscord(gameEvent{Kind: "status", Text: "🟢 The server is online"})
					}
				}
				if m := consoleLineRe.FindStringSubmatch(line); m != nil {
					msg := formatCodeRe.ReplaceAllString(m[1], "")
					if c := issuedCommandRe.FindStringSubmatch(msg); c != nil {
						a.logCommand(c[1], c[2])
					} else if c := commandResultRe.FindStringSubmatch(msg); c != nil && s.onlineNames()[c[1]] {
						// Only a player who is online: the console's own
						// results ("[Server: ...]") and a mod's bracketed
						// log lines are not somebody's command.
						a.logCommandResult(c[1], c[2])
					}
				}
				if strings.Contains(line, "Saved the game") {
					s.mu.Lock()
					s.saves++
					s.mu.Unlock()
				}
			}
			if !r.Running {
				exit = r.Exit
				break
			}
		}
		if exit != "" {
			s.log("Server stopped (%s)", exit)
		} else {
			s.log("Server stopped")
		}
		s.mu.Lock()
		wasUp := s.status == serverRunning || s.status == serverStopping
		s.status, s.keeper, s.online = serverStopped, nil, nil
		s.mu.Unlock()
		if wasUp {
			a.toDiscord(gameEvent{Kind: "status", Text: "🔴 The server has stopped"})
		}
		close(done)
	}()
}

// ask types a command into the console and returns the first line of the
// server's answer for which pick returns true, waiting a few seconds.
func (a *App) ask(command string, quiet bool, pick func(line string) bool) (string, error) {
	s := &a.server
	ch := make(chan string, 64)
	s.mu.Lock()
	s.waiting = append(s.waiting, ch)
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		for i, c := range s.waiting {
			if c == ch {
				s.waiting = append(s.waiting[:i], s.waiting[i+1:]...)
				break
			}
		}
		s.mu.Unlock()
	}()
	send := a.serverCommand
	if quiet {
		send = a.serverCommandQuiet
	}
	if err := send(command); err != nil {
		return "", err
	}
	timeout := time.After(6 * time.Second)
	for {
		select {
		case line := <-ch:
			if m := consoleLineRe.FindStringSubmatch(line); m != nil && pick(m[1]) {
				return m[1], nil
			}
		case <-timeout:
			return "", errors.New("the server did not answer")
		}
	}
}

// serverCommand types a line into the server console (for example "op
// Steve") on the host's behalf, and notes it in the command log.
func (a *App) serverCommand(line string) error {
	err := a.serverCommandQuiet(line)
	if err == nil {
		a.logCommand("The host (from the launcher)", strings.TrimSpace(strings.TrimPrefix(strings.TrimSpace(line), "/")))
	}
	return err
}

// serverCommandQuiet is serverCommand for the launcher's own housekeeping
// (saving before a backup, asking where someone died), which is not
// something anyone "used" and stays out of the command log.
func (a *App) serverCommandQuiet(line string) error {
	line = strings.TrimSpace(strings.TrimPrefix(strings.TrimSpace(line), "/"))
	if line == "" || strings.ContainsAny(line, "\r\n") {
		return errors.New("type a command first")
	}
	s := &a.server
	s.mu.Lock()
	k := s.keeper
	s.mu.Unlock()
	if k == nil {
		return errors.New("the server is not running")
	}
	s.log("> %s", line)
	return k.command(line)
}

// stopServer asks the server to save and stop, and ends it if it does not.
func (a *App) stopServer() {
	s := &a.server
	s.mu.Lock()
	k, done := s.keeper, s.done
	if k == nil {
		s.mu.Unlock()
		return
	}
	s.status = serverStopping
	s.mu.Unlock()
	k.command("stop")
	go func() {
		select {
		case <-done:
		case <-time.After(60 * time.Second):
			s.log("The server did not stop in time; ending it")
			k.do("POST", "/kill", nil)
		}
	}()
}

// serverPort is the port the host's Minecraft server listens on: the one in
// its server.properties, or Minecraft's default.
func serverPort(serverDir string) int {
	if data, err := os.ReadFile(filepath.Join(serverDir, "server.properties")); err == nil && serverDir != "" {
		for _, line := range strings.Split(string(data), "\n") {
			if v, ok := strings.CutPrefix(strings.TrimSpace(line), "server-port="); ok {
				if n, err := strconv.Atoi(strings.TrimSpace(v)); err == nil && n > 0 && n < 65536 {
					return n
				}
			}
		}
	}
	return 25565
}

var serverAddressRe = regexp.MustCompile(`^[A-Za-z0-9.\-\[\]:]{1,255}$`)

func validServerAddress(s string) bool { return s == "" || serverAddressRe.MatchString(s) }
