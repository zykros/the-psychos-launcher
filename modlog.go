package main

import (
	"crypto/sha1"
	"encoding/hex"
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

// The mod list channel: a Discord channel that gets the pack's mod list
// when it is first set (and again whenever the host asks), and after that
// a note of what was added, removed or updated each time the mods change. The launcher compares the mods folder with what it
// last posted, so changes made by hand in the folder are reported as well
// as the ones made from the Share tab.

// modsPosted is what was last told to Discord, for one pack.
type modsPosted struct {
	Hook  string   `json:"hook"`  // a fingerprint of the channel it went to, not the address
	Files []string `json:"files"` // the mod files at that time
}

func (a *App) modsPostedPath() string { return filepath.Join(a.dir, "mods-posted.json") }

func hookFingerprint(hook string) string {
	sum := sha1.Sum([]byte(hook))
	return hex.EncodeToString(sum[:8])
}

func listModFiles(gameDir string) []string {
	out := []string{}
	entries, _ := os.ReadDir(filepath.Join(gameDir, "mods"))
	for _, e := range entries {
		if e.Type().IsRegular() && modFileRe.MatchString(e.Name()) {
			out = append(out, e.Name())
		}
	}
	sort.Slice(out, func(i, j int) bool { return strings.ToLower(out[i]) < strings.ToLower(out[j]) })
	return out
}

var modVersionStart = regexp.MustCompile(`[-_+ .]?(?:mc|v)?\d`)

// modKey is a mod file's name without its version, so that two versions of
// one mod can be recognised as an update rather than a removal and an
// addition: "sodium-fabric-0.8.13+mc1.21.1.jar" -> "sodium-fabric".
func modKey(file string) string {
	name := strings.ToLower(strings.TrimSuffix(file, ".jar"))
	if loc := modVersionStart.FindStringIndex(name); loc != nil && loc[0] > 0 {
		name = name[:loc[0]]
	}
	return strings.TrimRight(name, "-_+ .")
}

// ModChange is the difference between two mod lists.
type ModChange struct {
	Added, Removed []string
	Updated        [][2]string // from, to
}

func (c ModChange) empty() bool { return len(c.Added)+len(c.Removed)+len(c.Updated) == 0 }

func diffMods(before, after []string) ModChange {
	was, is := map[string]bool{}, map[string]bool{}
	for _, f := range before {
		was[f] = true
	}
	for _, f := range after {
		is[f] = true
	}
	var c ModChange
	gone := map[string][]string{} // by mod, the files that went
	for _, f := range before {
		if !is[f] {
			gone[modKey(f)] = append(gone[modKey(f)], f)
		}
	}
	for _, f := range after {
		if was[f] {
			continue
		}
		if old := gone[modKey(f)]; len(old) > 0 {
			c.Updated = append(c.Updated, [2]string{old[0], f})
			gone[modKey(f)] = old[1:]
		} else {
			c.Added = append(c.Added, f)
		}
	}
	for _, f := range before {
		for _, g := range gone[modKey(f)] {
			if g == f {
				c.Removed = append(c.Removed, f)
			}
		}
	}
	return c
}

// modMessages words what to post as Discord messages, split to fit
// Discord's size limit: the whole list (the first time, or when the host
// asks for it), or otherwise just what changed.
func modMessages(packName string, c ModChange, files []string, full bool) []string {
	var out []string
	clean := func(s string) string { return strings.ReplaceAll(s, "`", "'") }
	if full {
		names := make([]string, len(files))
		for i, f := range files {
			names[i] = clean(f)
		}
		return chunk(fmt.Sprintf("📦 **%s** mod list: %d mods.", packName, len(files)), "", names)
	}
	{
		lines := []string{}
		for _, f := range c.Added {
			lines = append(lines, "+ "+clean(f))
		}
		for _, f := range c.Removed {
			lines = append(lines, "- "+clean(f))
		}
		for _, u := range c.Updated {
			lines = append(lines, "- "+clean(u[0]), "+ "+clean(u[1])+"   (updated)")
		}
		head := fmt.Sprintf("🔧 **%s** mods changed: %d added, %d removed, %d updated. Now %d mods.",
			packName, len(c.Added), len(c.Removed), len(c.Updated), len(files))
		out = append(out, chunk(head, "diff", lines)...)
	}
	return out
}

// postModList posts the whole mod list to the mod list channel now,
// because the host asked for it.
func (a *App) postModList() error {
	a.mu.Lock()
	c, hook := a.set.Host, a.set.Webhooks["mods"]
	a.mu.Unlock()
	if hook == "" {
		return errors.New("save a webhook address for the mod list first")
	}
	if c.GameDir == "" {
		return errors.New("set up your pack on the Share tab first")
	}
	a.postModChanges() // anything not yet reported goes first
	name := c.Name
	if name == "" {
		name = "The pack"
	}
	for _, msg := range modMessages(name, ModChange{}, listModFiles(c.GameDir), true) {
		a.toDiscord(gameEvent{Kind: "mods", Text: msg})
	}
	return nil
}

// chunk puts lines into code blocks of a size Discord accepts, the first
// one under head.
func chunk(head, lang string, lines []string) []string {
	const limit = 1700
	var out []string
	cur := []string{}
	size := len(head)
	flush := func() {
		if len(cur) == 0 && head == "" {
			return
		}
		msg := head
		if len(cur) > 0 {
			if msg != "" {
				msg += "\n"
			}
			msg += "```" + lang + "\n" + strings.Join(cur, "\n") + "\n```"
		}
		out = append(out, msg)
		head, cur, size = "", []string{}, 0
	}
	for _, l := range lines {
		if size+len(l)+1 > limit && len(cur) > 0 {
			flush()
		}
		cur = append(cur, l)
		size += len(l) + 1
	}
	flush()
	return out
}

// postModChanges tells the mod list channel about any change since the
// last time, and remembers what it posted. With no channel set, or while
// mods are in the middle of being changed, it does nothing.
func (a *App) postModChanges() {
	a.mu.Lock()
	c, hook, busy := a.set.Host, a.set.Webhooks["mods"], a.job.Running
	a.mu.Unlock()
	if hook == "" || busy || c.GameDir == "" || c.ID == "" {
		return
	}
	if _, err := os.Stat(filepath.Join(c.GameDir, "mods")); err != nil {
		return // the folder is not there (a drive unplugged, say): not "every mod removed"
	}
	a.modLogMu.Lock()
	defer a.modLogMu.Unlock()
	files := listModFiles(c.GameDir)
	all := map[string]modsPosted{}
	if data, err := os.ReadFile(a.modsPostedPath()); err == nil {
		json.Unmarshal(data, &all)
	}
	last, known := all[c.ID]
	first := !known || last.Hook != hookFingerprint(hook)
	change := diffMods(last.Files, files)
	if !first && change.empty() {
		return
	}
	name := c.Name
	if name == "" {
		name = "The pack"
	}
	for _, msg := range modMessages(name, change, files, first) {
		a.toDiscord(gameEvent{Kind: "mods", Text: msg})
	}
	all[c.ID] = modsPosted{Hook: hookFingerprint(hook), Files: files}
	data, _ := json.MarshalIndent(all, "", " ")
	writeFileAtomic(a.modsPostedPath(), data)
}

// watchMods keeps the mod list channel up to date while the launcher runs.
func (a *App) watchMods() {
	for {
		a.postModChanges()
		time.Sleep(20 * time.Second)
	}
}
