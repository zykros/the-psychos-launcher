package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

// Before the game is started, the launcher can tell whether the pack's
// mods will load together. Every Fabric mod states in its fabric.mod.json
// which other mods it needs ("depends") and which it cannot run with
// ("breaks"), with version ranges; Fabric refuses to start when those are
// not met. Reading the same statements here means a missing library or a
// clash is reported on the Share tab, in plain words, instead of being
// found as a server that will not start.
//
// When in doubt this says nothing: a version or range it cannot read is
// assumed to be fine, so it never cries wolf, at the price of missing the
// odd real problem (which Fabric will still report).

type modInfo struct {
	ID       string
	Name     string
	Version  string
	File     string // the jar in the mods folder it came from
	Provides []string
	Depends  map[string]json.RawMessage
	Breaks   map[string]json.RawMessage
	Nested   bool // bundled inside another mod's jar
}

// ModProblem is one reason the pack will not start.
type ModProblem struct {
	File string `json:"file"`
	Text string `json:"text"`
}

// fabricJSON reads a fabric.mod.json leniently: mods are sloppy with it
// (raw line breaks inside strings, mostly).
func fabricJSON(data []byte) (*modInfo, []string) {
	var raw struct {
		ID       string                     `json:"id"`
		Name     string                     `json:"name"`
		Version  string                     `json:"version"`
		Provides []string                   `json:"provides"`
		Depends  map[string]json.RawMessage `json:"depends"`
		Breaks   map[string]json.RawMessage `json:"breaks"`
		Jars     []struct {
			File string `json:"file"`
		} `json:"jars"`
	}
	if json.Unmarshal(data, &raw) != nil {
		clean := bytes.Map(func(r rune) rune {
			if r == '\n' || r == '\r' || r == '\t' {
				return ' '
			}
			return r
		}, data)
		if json.Unmarshal(clean, &raw) != nil {
			return nil, nil
		}
	}
	if raw.ID == "" {
		return nil, nil
	}
	if raw.Name == "" {
		raw.Name = raw.ID
	}
	var jars []string
	for _, j := range raw.Jars {
		jars = append(jars, j.File)
	}
	return &modInfo{ID: raw.ID, Name: raw.Name, Version: raw.Version, Provides: raw.Provides, Depends: raw.Depends, Breaks: raw.Breaks}, jars
}

// modsInJar returns the mod in a jar and the mods bundled inside it.
func modsInZip(zr *zip.Reader, file string, depth int) []modInfo {
	read := func(name string, limit int64) []byte {
		for _, f := range zr.File {
			if f.Name == name && int64(f.UncompressedSize64) <= limit {
				rc, err := f.Open()
				if err != nil {
					return nil
				}
				defer rc.Close()
				data, _ := io.ReadAll(io.LimitReader(rc, limit))
				return data
			}
		}
		return nil
	}
	info, jars := fabricJSON(read("fabric.mod.json", 1<<20))
	if info == nil {
		return nil
	}
	info.File, info.Nested = file, depth > 0
	out := []modInfo{*info}
	if depth >= 3 {
		return out
	}
	for _, j := range jars {
		data := read(j, 64<<20)
		if data == nil {
			continue
		}
		if inner, err := zip.NewReader(bytes.NewReader(data), int64(len(data))); err == nil {
			out = append(out, modsInZip(inner, file, depth+1)...)
		}
	}
	return out
}

func modsInJar(path string) []modInfo {
	zr, err := zip.OpenReader(path)
	if err != nil {
		return nil
	}
	defer zr.Close()
	return modsInZip(&zr.Reader, filepath.Base(path), 0)
}

// ---- versions ----

// parsedVersion is the numeric part of a version ("1.21.1" -> 1, 21, 1)
// and whether it carries a pre-release tag ("-beta.3").
type parsedVersion struct {
	nums []int
	pre  string
	ok   bool
}

func parseModVersion(s string) parsedVersion {
	s = strings.TrimSpace(s)
	if i := strings.IndexByte(s, '+'); i >= 0 {
		s = s[:i]
	}
	var v parsedVersion
	if i := strings.IndexByte(s, '-'); i >= 0 {
		v.pre, s = s[i+1:], s[:i]
	}
	if s == "" {
		return v
	}
	for _, part := range strings.Split(s, ".") {
		n, err := strconv.Atoi(part)
		if err != nil || n < 0 {
			return parsedVersion{}
		}
		v.nums = append(v.nums, n)
	}
	v.ok = true
	return v
}

func cmpVersions(a, b parsedVersion) int {
	for i := 0; i < len(a.nums) || i < len(b.nums); i++ {
		x, y := 0, 0
		if i < len(a.nums) {
			x = a.nums[i]
		}
		if i < len(b.nums) {
			y = b.nums[i]
		}
		if x != y {
			if x < y {
				return -1
			}
			return 1
		}
	}
	switch { // a pre-release comes before the release itself
	case a.pre == b.pre:
		return 0
	case a.pre == "":
		return 1
	case b.pre == "":
		return -1
	case a.pre < b.pre:
		return -1
	}
	return 1
}

// termMatches tests one comparison such as ">=0.32.4". known is false when
// it could not be understood.
func termMatches(term string, have parsedVersion, haveRaw string) (match, known bool) {
	term = strings.TrimSpace(term)
	if term == "" || term == "*" {
		return true, true
	}
	op := "="
	for _, o := range []string{">=", "<=", ">", "<", "=", "~", "^"} {
		if strings.HasPrefix(term, o) {
			op, term = o, strings.TrimSpace(term[len(o):])
			break
		}
	}
	// "1.21.x" and "1.x": any version starting with those numbers.
	if lower := strings.ToLower(term); strings.HasSuffix(lower, ".x") || strings.HasSuffix(lower, ".*") {
		prefix := parseModVersion(term[:len(term)-2])
		if !prefix.ok || !have.ok || op != "=" {
			return false, false
		}
		for i, n := range prefix.nums {
			if i >= len(have.nums) || have.nums[i] != n {
				return false, true
			}
		}
		return true, true
	}
	want := parseModVersion(term)
	if op == "=" && term == haveRaw {
		return true, true
	}
	if !want.ok || !have.ok {
		return false, false
	}
	c := cmpVersions(have, want)
	bump := func(i int) parsedVersion { // the next version at position i: 1.2.3 -> 1.3.0
		up := parsedVersion{ok: true, nums: make([]int, len(want.nums))}
		copy(up.nums, want.nums)
		for len(up.nums) <= i {
			up.nums = append(up.nums, 0)
		}
		up.nums[i]++
		for k := i + 1; k < len(up.nums); k++ {
			up.nums[k] = 0
		}
		return up
	}
	switch op {
	case ">=":
		return c >= 0, true
	case "<=":
		return c <= 0, true
	case ">":
		return c > 0, true
	case "<":
		return c < 0, true
	case "~":
		return c >= 0 && cmpVersions(have, bump(1)) < 0, true
	case "^":
		return c >= 0 && cmpVersions(have, bump(0)) < 0, true
	}
	return c == 0, true
}

// rangeMatches tests a "depends"/"breaks" value: a range such as
// ">=0.6.10 <1.0.0" (all parts must hold), or a list of ranges (any one).
func rangeMatches(raw json.RawMessage, version string) (match, known bool) {
	var one string
	var many []string
	if json.Unmarshal(raw, &one) == nil {
		many = []string{one}
	} else if json.Unmarshal(raw, &many) != nil {
		return false, false
	}
	have := parseModVersion(version)
	for _, r := range many {
		all := true
		for _, term := range strings.Fields(r) {
			m, k := termMatches(term, have, version)
			if !k {
				return false, false
			}
			all = all && m
		}
		if all {
			return true, true
		}
	}
	return false, true
}

func rangeWords(raw json.RawMessage) string {
	var one string
	var many []string
	if json.Unmarshal(raw, &one) == nil {
		many = []string{one}
	} else {
		json.Unmarshal(raw, &many)
	}
	var parts []string
	for _, r := range many {
		if strings.TrimSpace(r) == "*" || strings.TrimSpace(r) == "" {
			return "any version"
		}
		w := r
		for _, p := range [][2]string{{">=", "at least "}, {"<=", "at most "}, {">", "newer than "}, {"<", "older than "}, {"~", "about "}, {"^", "compatible with "}} {
			w = strings.ReplaceAll(w, p[0], "\x00"+p[1])
		}
		w = strings.Join(strings.Fields(strings.ReplaceAll(w, "\x00", " ")), " ")
		// "at least 0.6.10 older than 1.0.0" reads better with "and"
		for _, k := range []string{" at least ", " at most ", " newer than ", " older than "} {
			w = strings.ReplaceAll(w, k, " and"+k)
		}
		parts = append(parts, strings.TrimPrefix(w, "and "))
	}
	return strings.Join(parts, ", or ")
}

// provided by the game and the loader rather than by a mod file
var builtinMods = map[string]bool{"minecraft": true, "java": true, "fabricloader": true, "fabric-loader": true, "quilt_loader": true}

// checkMods finds what would stop the given mods folder from loading.
func checkMods(modDir string) []ModProblem {
	files, _ := filepath.Glob(filepath.Join(modDir, "*.jar"))
	sort.Strings(files)
	var all []modInfo
	for _, f := range files {
		all = append(all, modsInJar(f)...)
	}
	have := map[string]modInfo{}
	note := func(id string, m modInfo) {
		// Of two copies, the top-level one or else the newest counts, as Fabric picks.
		if old, ok := have[id]; ok {
			if !old.Nested && m.Nested {
				return
			}
			if old.Nested == m.Nested && cmpVersions(parseModVersion(m.Version), parseModVersion(old.Version)) <= 0 {
				return
			}
		}
		have[id] = m
	}
	for _, m := range all {
		note(m.ID, m)
		for _, p := range m.Provides {
			note(p, m)
		}
	}
	out := []ModProblem{}
	seen := map[string]bool{}
	add := func(file, text string) {
		if !seen[text] {
			seen[text] = true
			out = append(out, ModProblem{File: file, Text: text})
		}
	}
	for _, m := range all {
		if have[m.ID].File != m.File || have[m.ID].Version != m.Version {
			continue // a bundled copy that lost to another: its needs do not apply
		}
		label := m.Name + " " + m.Version
		for id, r := range m.Depends {
			if builtinMods[id] {
				continue
			}
			got, ok := have[id]
			if !ok {
				add(m.File, fmt.Sprintf("%s needs the mod \"%s\" (%s), which is not in your pack. Add it with Add a mod.", label, id, rangeWords(r)))
				continue
			}
			if match, known := rangeMatches(r, got.Version); known && !match {
				add(m.File, fmt.Sprintf("%s needs %s %s, but your pack has %s (%s).", label, got.Name, rangeWords(r), got.Version, got.File))
			}
		}
		for id, r := range m.Breaks {
			got, ok := have[id]
			if !ok || builtinMods[id] {
				continue
			}
			if match, known := rangeMatches(r, got.Version); known && match {
				add(m.File, fmt.Sprintf("%s does not work with %s %s, and your pack has %s (%s).", label, got.Name, rangeWords(r), got.Version, got.File))
			}
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Text < out[j].Text })
	return out
}

type modCheckCache struct {
	key      string
	problems []ModProblem
}

// hostModProblems checks the host's pack, remembering the answer until the
// mods folder changes.
func (a *App) hostModProblems() []ModProblem {
	a.mu.Lock()
	c := a.set.Host
	a.mu.Unlock()
	if c.GameDir == "" || (c.Loader != "fabric" && c.Loader != "quilt") {
		return []ModProblem{}
	}
	dir := filepath.Join(c.GameDir, "mods")
	var key strings.Builder
	entries, _ := os.ReadDir(dir)
	for _, e := range entries {
		if info, err := e.Info(); err == nil {
			fmt.Fprintf(&key, "%s|%d|%d\n", e.Name(), info.Size(), info.ModTime().UnixNano())
		}
	}
	a.modLogMu.Lock() // also serves to run one check at a time
	defer a.modLogMu.Unlock()
	if a.modCheck.key == key.String() && a.modCheck.problems != nil {
		return a.modCheck.problems
	}
	a.modCheck = modCheckCache{key: key.String(), problems: checkMods(dir)}
	return a.modCheck.problems
}
