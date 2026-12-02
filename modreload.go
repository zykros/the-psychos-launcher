package main

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"
)

// Some mods can read their settings again while the server runs, through a
// command of their own such as "graves reload". Which mods can is not
// written down anywhere, so the launcher asks the running server: "help"
// lists every command with its first-level options, and a command that has
// a reload option is offered on the Mod settings view. That way a change to
// a mod's settings can take effect without restarting the server.
//
// Only commands found this way can be run from the page, and only with
// their reload option.

// ReloadCommand is a command that makes a mod read its settings again.
type ReloadCommand struct {
	Command string `json:"command"` // e.g. "graves reload"
	Mod     string `json:"mod"`     // the mod it most likely belongs to, or ""
}

var (
	helpLineRe    = regexp.MustCompile(`^/([a-z0-9_.:-]{1,40}) (.+)$`)
	reloadChildRe = regexp.MustCompile(`^[A-Za-z0-9_-]{1,24}$`)
)

// vanillaReloads are Minecraft's own commands with a reload option; they
// have nothing to do with mod settings.
var vanillaReloads = map[string]bool{"whitelist": true}

func isReloadWord(w string) bool {
	if !reloadChildRe.MatchString(w) {
		return false
	}
	w = strings.NewReplacer("-", "", "_", "").Replace(strings.ToLower(w))
	return w == "reload" || w == "reloadconfig" || w == "reloadconfigs" || w == "configreload"
}

// reloadCommandsIn picks the commands with a reload option out of the
// server's answer to "help". Its lines look like "/graves (gui|reload)",
// "/psychotokens [give|reload|shop]" or "/styledchat reload".
func reloadCommandsIn(lines []string) []string {
	seen := map[string]bool{}
	var out []string
	for _, line := range lines {
		m := helpLineRe.FindStringSubmatch(line)
		if m == nil || vanillaReloads[m[1]] {
			continue
		}
		rest, child := m[2], ""
		if rest[0] == '(' || rest[0] == '[' {
			end := strings.IndexAny(rest, ")]")
			if end < 0 {
				continue
			}
			for _, w := range strings.Split(rest[1:end], "|") {
				if isReloadWord(w) && (child == "" || strings.EqualFold(w, "reload")) {
					child = w
				}
			}
		} else if w, after, _ := strings.Cut(rest, " "); isReloadWord(w) && (after == "" || after[0] == '[') {
			child = w // nothing more is needed after it
		}
		if cmd := m[1] + " " + child; child != "" && !seen[cmd] {
			seen[cmd] = true
			out = append(out, cmd)
		}
	}
	sort.Strings(out)
	return out
}

// reloadOwner names the mod a command most likely belongs to: "graves" is
// Universal Graves, "psychotokens" is Psycho Tokens.
func reloadOwner(root string, mods []cfgMod) string {
	key := cfgNorm(root)
	best, bestScore := "", 0
	for _, m := range mods {
		for _, cand := range []string{m.normID, m.normName} {
			score := 0
			switch {
			case cand == "" || key == "":
			case cand == key:
				score = 1000
			case len(key) >= 4 && strings.Contains(cand, key):
				score = 100 + len(key)
			case len(cand) >= 4 && strings.Contains(key, cand):
				score = len(cand)
			}
			if score > bestScore {
				best, bestScore = m.name, score
			}
		}
	}
	return best
}

func serverModList(serverDir string) []cfgMod {
	var mods []cfgMod
	jars, _ := os.ReadDir(filepath.Join(serverDir, "mods"))
	for _, e := range jars {
		if !e.Type().IsRegular() || !strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
			continue
		}
		if id, name := cfgModOfJar(filepath.Join(serverDir, "mods", e.Name())); id != "" {
			mods = append(mods, cfgMod{name: name, id: id, normID: cfgNorm(id), normName: cfgNorm(name)})
		}
	}
	sort.Slice(mods, func(i, j int) bool { return mods[i].id < mods[j].id })
	return mods
}

// listen gives a channel that receives the console's lines until stop is called.
func (s *serverProc) listen(size int) (ch chan string, stop func()) {
	ch = make(chan string, size)
	s.mu.Lock()
	s.waiting = append(s.waiting, ch)
	s.mu.Unlock()
	return ch, func() {
		s.mu.Lock()
		for i, c := range s.waiting {
			if c == ch {
				s.waiting = append(s.waiting[:i], s.waiting[i+1:]...)
				break
			}
		}
		s.mu.Unlock()
	}
}

// reloadCommands returns the reload commands of the running server. The
// server is asked once each time it starts; its long answer is kept out of
// the console view.
func (a *App) reloadCommands() ([]ReloadCommand, error) {
	s := &a.server
	s.mu.Lock()
	k, started, running := s.keeper, s.started, s.status == serverRunning
	if running && s.reloadsFor.Equal(started) && s.reloads != nil {
		out := append([]ReloadCommand{}, s.reloads...)
		s.mu.Unlock()
		return out, nil
	}
	s.mu.Unlock()
	if !running || k == nil {
		return nil, errors.New("the server is not running")
	}
	a.reloadMu.Lock()
	defer a.reloadMu.Unlock()
	s.mu.Lock()
	if s.reloadsFor.Equal(started) && s.reloads != nil { // another request has just asked
		out := append([]ReloadCommand{}, s.reloads...)
		s.mu.Unlock()
		return out, nil
	}
	s.mu.Unlock()
	ch, stop := s.listen(8192)
	defer stop()
	s.mu.Lock()
	s.hushHelp++
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		s.hushHelp--
		s.mu.Unlock()
	}()
	// "help help" answers with one known line, which marks the end of the list.
	if err := k.command("help"); err != nil {
		return nil, err
	}
	if err := k.command("help help"); err != nil {
		return nil, err
	}
	var lines []string
	deadline, idle := time.After(8*time.Second), time.NewTimer(8*time.Second)
	defer idle.Stop()
collect:
	for {
		select {
		case line := <-ch:
			m := consoleLineRe.FindStringSubmatch(line)
			if m == nil || !strings.HasPrefix(m[1], "/") {
				continue
			}
			if m[1] == "/help <command>" {
				break collect
			}
			lines = append(lines, m[1])
			idle.Reset(2 * time.Second)
		case <-idle.C:
			break collect
		case <-deadline:
			break collect
		}
	}
	if len(lines) == 0 {
		return nil, errors.New("the server did not list its commands")
	}
	mods := serverModList(a.serverDir())
	out := []ReloadCommand{}
	for _, cmd := range reloadCommandsIn(lines) {
		root, _, _ := strings.Cut(cmd, " ")
		out = append(out, ReloadCommand{Command: cmd, Mod: reloadOwner(root, mods)})
	}
	s.mu.Lock()
	s.reloads, s.reloadsFor = out, started
	s.mu.Unlock()
	return append([]ReloadCommand{}, out...), nil
}

// reloadMod runs one of the server's reload commands and returns what the
// server said.
func (a *App) reloadMod(command string) (string, error) {
	known, err := a.reloadCommands()
	if err != nil {
		return "", err
	}
	ok := false
	for _, c := range known {
		ok = ok || c.Command == command
	}
	if !ok {
		return "", errors.New("that is not one of this server's reload commands")
	}
	ch, stop := a.server.listen(256)
	defer stop()
	if err := a.serverCommand(command); err != nil {
		return "", err
	}
	var said []string
	wait := time.After(4 * time.Second)
	for len(said) < 3 {
		select {
		case line := <-ch:
			// The server's own answer comes from its main thread, at any level.
			if _, msg, found := strings.Cut(line, "]: "); found && strings.Contains(line, "[Server thread/") {
				if len(said) == 0 {
					wait = time.After(500 * time.Millisecond) // anything else it says comes right behind
				}
				if len(msg) > 200 {
					msg = msg[:200] + "…"
				}
				said = append(said, msg)
			}
			continue
		case <-wait:
		}
		break
	}
	if len(said) == 0 {
		return fmt.Sprintf("Sent \"%s\". The server gave no answer; look at the console on the Server view.", command), nil
	}
	return fmt.Sprintf("Sent \"%s\". The server said: %s", command, strings.Join(said, " / ")), nil
}
