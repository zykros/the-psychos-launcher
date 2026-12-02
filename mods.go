package main

import (
	"bytes"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"time"
)

// Managing the host's own pack from the Share tab: finding newer versions
// of its mods on Modrinth (and of Psycho Tokens, see psychotokens.go), and adding mods (with what they require) by
// searching Modrinth. Everything is looked up for the pack's own Minecraft
// version and mod loader.

var modFileRe = regexp.MustCompile(`^[^/\\:*?"<>|]{1,180}\.jar$`)

// modSourceOK says where mods may be downloaded from: the Modrinth CDN.
// (A variable so tests can point it at a stand-in.)
var modSourceOK = trustedURL

// modLoaders lists the loader names to ask Modrinth for. Quilt runs Fabric mods too.
func modLoaders(loader string) []string {
	if loader == "quilt" {
		return []string{"quilt", "fabric"}
	}
	return []string{loader}
}

type mrFileInfo struct {
	URL      string            `json:"url"`
	Filename string            `json:"filename"`
	Primary  bool              `json:"primary"`
	Size     int64             `json:"size"`
	Hashes   map[string]string `json:"hashes"`
}

type mrVersion struct {
	ID            string       `json:"id"`
	ProjectID     string       `json:"project_id"`
	Name          string       `json:"name"`
	VersionNumber string       `json:"version_number"`
	VersionType   string       `json:"version_type"`
	Published     time.Time    `json:"date_published"`
	Files         []mrFileInfo `json:"files"`
	Dependencies  []struct {
		ProjectID string `json:"project_id"`
		VersionID string `json:"version_id"`
		Type      string `json:"dependency_type"`
	} `json:"dependencies"`
}

func (v *mrVersion) file() *mrFileInfo {
	for i := range v.Files {
		if v.Files[i].Primary {
			return &v.Files[i]
		}
	}
	if len(v.Files) > 0 {
		return &v.Files[0]
	}
	return nil
}

func (a *App) modrinth(method, path string, body, out any) error {
	api := a.scanner.ModrinthAPI
	if api == "" {
		return errors.New("Modrinth lookups are switched off")
	}
	var rd io.Reader
	if body != nil {
		data, _ := json.Marshal(body)
		rd = bytes.NewReader(data)
	}
	req, err := http.NewRequest(method, api+path, rd)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", userAgent)
	if body != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	resp, err := (&http.Client{Timeout: 30 * time.Second}).Do(req)
	if err != nil {
		return errors.New("could not reach Modrinth")
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return fmt.Errorf("Modrinth answered %s", resp.Status)
	}
	return json.NewDecoder(io.LimitReader(resp.Body, 64<<20)).Decode(out)
}

// hostMods returns the host's pack settings and its mod files by SHA-1.
func (a *App) hostMods() (HostConfig, map[string]PackFile, error) {
	a.mu.Lock()
	c := a.set.Host
	a.mu.Unlock()
	if c.GameDir == "" || c.Loader == "" || c.Minecraft == "" {
		return c, nil, errors.New("set up your pack first (pick what you play, or import a .mrpack)")
	}
	if c.Loader == "vanilla" {
		return c, nil, errors.New("this pack has no mod loader, so it cannot use mods")
	}
	files, err := a.scanner.Scan(c.GameDir, []string{"mods"})
	if err != nil {
		return c, nil, err
	}
	bySHA1 := map[string]PackFile{}
	for _, f := range files {
		bySHA1[f.SHA1] = f
	}
	return c, bySHA1, nil
}

func sha1List(m map[string]PackFile) []string {
	out := make([]string, 0, len(m))
	for h := range m {
		out = append(out, h)
	}
	sort.Strings(out)
	return out
}

// ModUpdate is a newer version of one of the host's mods.
type ModUpdate struct {
	File    string `json:"file"`    // the jar in the pack now
	From    string `json:"from"`    // its version
	To      string `json:"to"`      // the newer version
	NewFile string `json:"newFile"` // the jar that would replace it
	Size    int64  `json:"size"`

	url, sha512 string
	requires    []string // Modrinth projects the newer version needs
}

// modUpdates asks Modrinth which of the pack's mods have a newer version for
// the pack's Minecraft version and loader.
func (a *App) modUpdates() ([]ModUpdate, error) {
	c, mods, err := a.hostMods()
	if err != nil {
		return nil, err
	}
	hashes := sha1List(mods)
	out := []ModUpdate{}
	if len(hashes) == 0 {
		return out, nil
	}
	var current, latest map[string]mrVersion
	if err := a.modrinth("POST", "/v2/version_files", map[string]any{"hashes": hashes, "algorithm": "sha1"}, &current); err != nil {
		return nil, err
	}
	if err := a.modrinth("POST", "/v2/version_files/update", map[string]any{
		"hashes": hashes, "algorithm": "sha1", "loaders": modLoaders(c.Loader), "game_versions": []string{c.Minecraft}}, &latest); err != nil {
		return nil, err
	}
	for h, newer := range latest {
		cur, ok := current[h]
		f := newer.file()
		if !ok || f == nil || newer.ID == cur.ID || !newer.Published.After(cur.Published) {
			continue
		}
		if !modSourceOK(f.URL) || !modFileRe.MatchString(f.Filename) || len(f.Hashes["sha512"]) != 128 {
			continue
		}
		up := ModUpdate{File: strings.TrimPrefix(mods[h].Path, "mods/"), From: cur.VersionNumber, To: newer.VersionNumber,
			NewFile: f.Filename, Size: f.Size, url: f.URL, sha512: f.Hashes["sha512"]}
		for _, d := range newer.Dependencies {
			if d.Type == "required" && projectIDRe.MatchString(d.ProjectID) {
				up.requires = append(up.requires, d.ProjectID)
			}
		}
		out = append(out, up)
	}
	pt, err := psychoTokensUpdate(c)
	if err != nil {
		return nil, err
	}
	if pt != nil {
		out = append(out, *pt)
	}
	sort.Slice(out, func(i, j int) bool { return strings.ToLower(out[i].File) < strings.ToLower(out[j].File) })
	a.mu.Lock()
	a.modUpdateCache = out
	a.mu.Unlock()
	return out, nil
}

// downloadMod fetches a mod jar into the pack's mods folder, keeping it only
// if it matches the hash published for it.
func downloadMod(gameDir, name, src, wantSHA512 string) error {
	if !(modSourceOK(src) || psychoTokensSourceOK(src)) || !modFileRe.MatchString(name) {
		return fmt.Errorf("%s is not something this can safely download", name)
	}
	dir := filepath.Join(gameDir, "mods")
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	resp, err := httpGet(src)
	if err != nil {
		return fmt.Errorf("could not download %s: %w", name, err)
	}
	defer resp.Body.Close()
	tmp := filepath.Join(dir, name+".part")
	out, err := os.Create(tmp)
	if err != nil {
		return err
	}
	h := sha512.New()
	_, err = io.Copy(io.MultiWriter(out, h), io.LimitReader(resp.Body, 512<<20))
	if cerr := out.Close(); err == nil {
		err = cerr
	}
	if err == nil && hex.EncodeToString(h.Sum(nil)) != wantSHA512 {
		err = fmt.Errorf("%s did not match what was published (corrupt download)", name)
	}
	if err != nil {
		os.Remove(tmp)
		return err
	}
	return os.Rename(tmp, filepath.Join(dir, name))
}

// applyModUpdates replaces the named mods (all found updates when files is
// empty) with their newer versions. It returns what it updated.
func (a *App) applyModUpdates(files []string, pr Progress) ([]string, error) {
	a.mu.Lock()
	known := append([]ModUpdate{}, a.modUpdateCache...)
	gameDir := a.set.Host.GameDir
	a.mu.Unlock()
	want := map[string]bool{}
	for _, f := range files {
		want[f] = true
	}
	var done []string
	var todo []ModUpdate
	// The versions being replaced are kept, so the update can be undone if
	// the new ones turn out not to work together. One update back is kept.
	undoDir := filepath.Join(gameDir, modUndoDir)
	os.RemoveAll(undoDir)
	var undo modUndo
	defer func() {
		if len(undo.Pairs) > 0 {
			data, _ := json.MarshalIndent(undo, "", " ")
			writeFileAtomic(filepath.Join(undoDir, "undo.json"), data)
		}
	}()
	for _, u := range known {
		if len(files) == 0 || want[u.File] {
			todo = append(todo, u)
		}
	}
	if len(todo) == 0 {
		return nil, errors.New("check for updates first")
	}
	if pr.Step != nil {
		pr.Step(0, len(todo))
	}
	for i, u := range todo {
		old := filepath.Join(gameDir, "mods", u.File)
		if !modFileRe.MatchString(u.File) || !fileExists(old) {
			continue // changed since the check
		}
		// Keep the old version first; a mod replaced by a file of the same
		// name would otherwise be overwritten.
		if err := os.MkdirAll(undoDir, 0o755); err != nil {
			return done, err
		}
		if err := copyFile(old, filepath.Join(undoDir, u.File)); err != nil {
			return done, err
		}
		if err := downloadMod(gameDir, u.NewFile, u.url, u.sha512); err != nil {
			return done, err
		}
		if u.NewFile != u.File {
			os.Remove(old)
		}
		undo.Pairs = append(undo.Pairs, [2]string{u.File, u.NewFile})
		pr.log("Updated %s: %s → %s", u.File, u.From, u.To)
		done = append(done, u.NewFile)
		if pr.Step != nil {
			pr.Step(i+1, len(todo))
		}
	}
	a.mu.Lock()
	a.modUpdateCache = nil
	a.mu.Unlock()
	// A newer version can need a mod the old one did not (a library its
	// author has since split out). Bring those in, as adding the mod would.
	needed := map[string]string{} // project -> the update that needs it
	for _, u := range todo {
		for _, dep := range u.requires {
			needed[dep] = u.NewFile
		}
	}
	if len(needed) > 0 {
		if _, mods, err := a.hostMods(); err == nil {
			if installed, err := a.installedProjects(mods); err == nil {
				for dep, by := range needed {
					if installed[dep] != "" {
						continue
					}
					added, err := a.addMod(dep, Progress{})
					if err != nil {
						pr.log("%s now needs another mod that could not be added (%v). Add it yourself or undo the update.", by, err)
						continue
					}
					for _, f := range added {
						pr.log("Added %s, which %s now needs", f, by)
						installed[dep] = f
					}
					if _, mods, err = a.hostMods(); err == nil { // what it brought with it
						installed, _ = a.installedProjects(mods)
					}
				}
			}
		}
	}
	return done, nil
}

const modUndoDir = "mods-before-update"

// modUndo records the last mod update: pairs of the file that was replaced
// (kept in mods-before-update) and the file that replaced it.
type modUndo struct {
	Pairs [][2]string `json:"pairs"`
}

func readModUndo(gameDir string) modUndo {
	var u modUndo
	if gameDir == "" {
		return u
	}
	if data, err := os.ReadFile(filepath.Join(gameDir, modUndoDir, "undo.json")); err == nil {
		json.Unmarshal(data, &u)
	}
	return u
}

// undoModUpdate puts back the versions the last update replaced.
func (a *App) undoModUpdate() (int, error) {
	a.mu.Lock()
	gameDir := a.set.Host.GameDir
	a.mu.Unlock()
	u := readModUndo(gameDir)
	if len(u.Pairs) == 0 {
		return 0, errors.New("there is no mod update to undo")
	}
	undoDir := filepath.Join(gameDir, modUndoDir)
	n := 0
	for _, p := range u.Pairs {
		old, new := p[0], p[1]
		if !modFileRe.MatchString(old) || !modFileRe.MatchString(new) || !fileExists(filepath.Join(undoDir, old)) {
			continue
		}
		if new != old {
			os.Remove(filepath.Join(gameDir, "mods", new))
		}
		if err := copyFile(filepath.Join(undoDir, old), filepath.Join(gameDir, "mods", old)); err != nil {
			return n, err
		}
		n++
	}
	os.RemoveAll(undoDir)
	a.mu.Lock()
	a.modUpdateCache = nil
	a.mu.Unlock()
	return n, nil
}

// ModHit is one Modrinth search result.
type ModHit struct {
	ID          string `json:"id"`
	Title       string `json:"title"`
	Description string `json:"description"`
	Downloads   int64  `json:"downloads"`
	Icon        string `json:"icon"`
	Installed   bool   `json:"installed"`
}

// installedProjects maps the Modrinth project of each mod in the pack to its file.
func (a *App) installedProjects(mods map[string]PackFile) (map[string]string, error) {
	out := map[string]string{}
	hashes := sha1List(mods)
	if len(hashes) == 0 {
		return out, nil
	}
	var current map[string]mrVersion
	if err := a.modrinth("POST", "/v2/version_files", map[string]any{"hashes": hashes, "algorithm": "sha1"}, &current); err != nil {
		return nil, err
	}
	for h, v := range current {
		out[v.ProjectID] = strings.TrimPrefix(mods[h].Path, "mods/")
	}
	return out, nil
}

// modLinkRe picks the project out of a Modrinth address such as
// https://modrinth.com/mod/sodium (with or without a version after it).
var modLinkRe = regexp.MustCompile(`^(?:https?://)?(?:www\.)?modrinth\.com/(?:mod|plugin|datapack|project)/([A-Za-z0-9_-]{1,64})(?:[/?#].*)?$`)

// modByName looks one project up by its Modrinth name or id and says whether
// it fits the pack. Search cannot find a project its author has hidden from
// search ("unlisted"), though it can still be downloaded; this can.
func (a *App) modByName(name string, c HostConfig) (*ModHit, error) {
	var p struct {
		ID          string   `json:"id"`
		Title       string   `json:"title"`
		Description string   `json:"description"`
		Downloads   int64    `json:"downloads"`
		IconURL     string   `json:"icon_url"`
		Type        string   `json:"project_type"`
		Loaders     []string `json:"loaders"`
		Games       []string `json:"game_versions"`
	}
	if err := a.modrinth("GET", "/v2/project/"+name, nil, &p); err != nil {
		return nil, err
	}
	if !projectIDRe.MatchString(p.ID) {
		return nil, errors.New("Modrinth has no mod by that name")
	}
	has := func(list []string, want ...string) bool {
		for _, l := range list {
			for _, w := range want {
				if l == w {
					return true
				}
			}
		}
		return false
	}
	if p.Type != "mod" || !has(p.Loaders, modLoaders(c.Loader)...) || !has(p.Games, c.Minecraft) {
		return nil, fmt.Errorf("%s has no version for %s %s", p.Title, c.Loader, c.Minecraft)
	}
	hit := &ModHit{ID: p.ID, Title: p.Title, Description: p.Description, Downloads: p.Downloads}
	if trustedURL(p.IconURL) {
		hit.Icon = p.IconURL
	}
	return hit, nil
}

// searchMods looks for mods on Modrinth that fit the pack. A Modrinth address
// or a mod's exact Modrinth name finds that one mod directly.
func (a *App) searchMods(query string) ([]ModHit, error) {
	query = strings.TrimSpace(query)
	if query == "" {
		return []ModHit{}, nil
	}
	c, mods, err := a.hostMods()
	if err != nil {
		return nil, err
	}
	installed, err := a.installedProjects(mods)
	if err != nil {
		return nil, err
	}
	if m := modLinkRe.FindStringSubmatch(query); m != nil {
		hit, err := a.modByName(m[1], c)
		if err != nil {
			return nil, err
		}
		_, hit.Installed = installed[hit.ID]
		return []ModHit{*hit}, nil
	}
	var loaderFacet []string
	for _, l := range modLoaders(c.Loader) {
		loaderFacet = append(loaderFacet, "categories:"+l)
	}
	facets, _ := json.Marshal([][]string{{"project_type:mod"}, loaderFacet, {"versions:" + c.Minecraft}})
	out := []ModHit{}
	search := func(query string) error {
		var res struct {
			Hits []struct {
				ProjectID   string `json:"project_id"`
				Title       string `json:"title"`
				Description string `json:"description"`
				Downloads   int64  `json:"downloads"`
				IconURL     string `json:"icon_url"`
			} `json:"hits"`
		}
		q := url.Values{"query": {query}, "limit": {"12"}, "index": {"relevance"}, "facets": {string(facets)}}
		if err := a.modrinth("GET", "/v2/search?"+q.Encode(), nil, &res); err != nil {
			return err
		}
		for _, h := range res.Hits {
			hit := ModHit{ID: h.ProjectID, Title: h.Title, Description: h.Description, Downloads: h.Downloads}
			if trustedURL(h.IconURL) {
				hit.Icon = h.IconURL
			}
			_, hit.Installed = installed[h.ProjectID]
			out = append(out, hit)
		}
		return nil
	}
	if err := search(query); err != nil {
		return nil, err
	}
	// Modrinth wants every word to match, so "and" in place of a mod's "&"
	// finds nothing: try again without the small words.
	if plain := withoutSmallWords(query); len(out) == 0 && plain != "" && plain != query {
		if err := search(plain); err != nil {
			return nil, err
		}
	}
	// A well-known mod that search never shows is added to the list.
	squashed := squash(query)
	for _, u := range unlistedMods {
		if !strings.Contains(squashed, u.words) {
			continue
		}
		hit, err := a.modByName(u.project, c)
		if err != nil {
			continue
		}
		found := false
		for _, h := range out {
			found = found || h.ID == hit.ID
		}
		if found {
			continue
		}
		_, hit.Installed = installed[hit.ID]
		if strings.HasPrefix(squashed, u.words) {
			out = append([]ModHit{*hit}, out...)
		} else {
			out = append(out, *hit)
		}
	}
	// One word may be a mod's exact Modrinth name: put that mod first if
	// search did not find it.
	if projectIDRe.MatchString(query) {
		if hit, err := a.modByName(query, c); err == nil {
			found := false
			for _, h := range out {
				found = found || h.ID == hit.ID
			}
			if !found {
				_, hit.Installed = installed[hit.ID]
				out = append([]ModHit{*hit}, out...)
			}
		}
	}
	return out, nil
}

var projectIDRe = regexp.MustCompile(`^[A-Za-z0-9_-]{1,64}$`)

// unlistedMods are mods people look for by name that Modrinth's search never
// shows, because their authors marked them "unlisted": the words to spot in
// what was typed (as squash leaves them) and the mod's Modrinth name.
var unlistedMods = []struct{ words, project string }{
	{"iceandfire", "iceandfire-ce"},
}

// squash reduces what was typed to its letters and digits, lower case, with
// "&" read as "and": "Ice & Fire" and "ice and fire" both give "iceandfire".
func squash(s string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(strings.ReplaceAll(s, "&", "and")) {
		if (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9') {
			b.WriteRune(r)
		}
	}
	return b.String()
}

// withoutSmallWords drops the words of a search that a mod's name often
// spells another way or leaves out.
func withoutSmallWords(query string) string {
	var keep []string
	for _, w := range strings.Fields(query) {
		switch strings.ToLower(w) {
		case "and", "&", "the", "of", "for", "a", "an", "mod":
		default:
			keep = append(keep, w)
		}
	}
	return strings.Join(keep, " ")
}

// leftBehind is how much newer a beta must be than the newest full release
// before the release is taken to be abandoned.
const leftBehind = 90 * 24 * time.Hour

// bestVersion picks the newest version of a project for the pack, preferring
// full releases over betas and alphas. A release that its mod has plainly
// moved on from (betas kept coming for months after it) loses to the newest
// beta: add-ons are built against what the mod is now.
func (a *App) bestVersion(project string, c HostConfig) (*mrVersion, error) {
	loaders, _ := json.Marshal(modLoaders(c.Loader))
	games, _ := json.Marshal([]string{c.Minecraft})
	var versions []mrVersion
	q := url.Values{"loaders": {string(loaders)}, "game_versions": {string(games)}}
	if err := a.modrinth("GET", "/v2/project/"+project+"/version?"+q.Encode(), nil, &versions); err != nil {
		return nil, err
	}
	var best, beta *mrVersion
	for i := range versions {
		v := &versions[i]
		if v.file() == nil {
			continue
		}
		if best == nil || (v.VersionType == "release" && best.VersionType != "release") ||
			(v.VersionType == best.VersionType && v.Published.After(best.Published)) {
			best = v
		}
		if v.VersionType == "beta" && (beta == nil || v.Published.After(beta.Published)) {
			beta = v
		}
	}
	if best == nil {
		return nil, fmt.Errorf("it has no version for %s %s", c.Loader, c.Minecraft)
	}
	if beta != nil && best.VersionType == "release" && beta.Published.Sub(best.Published) > leftBehind {
		best = beta
	}
	return best, nil
}

// addMod downloads a Modrinth mod into the pack, along with every mod it
// requires that the pack does not already have. It returns the files added.
func (a *App) addMod(project string, pr Progress) ([]string, error) {
	if !projectIDRe.MatchString(project) {
		return nil, errors.New("unknown mod")
	}
	c, mods, err := a.hostMods()
	if err != nil {
		return nil, err
	}
	installed, err := a.installedProjects(mods)
	if err != nil {
		return nil, err
	}
	if f, ok := installed[project]; ok {
		return nil, fmt.Errorf("that mod is already in your pack (%s)", f)
	}
	// Work out everything needed before downloading anything.
	var plan []*mrVersion
	planned := map[string]bool{}
	var resolve func(id string, depth int) error
	resolve = func(id string, depth int) error {
		if planned[id] || installed[id] != "" {
			return nil
		}
		if depth > 5 || len(plan) >= 25 {
			return errors.New("this mod needs an unusually long chain of other mods; add it by hand")
		}
		planned[id] = true
		v, err := a.bestVersion(id, c)
		if err != nil {
			if depth == 0 {
				return err
			}
			return fmt.Errorf("a mod it requires (%s) is not available: %w", id, err)
		}
		plan = append(plan, v)
		for _, d := range v.Dependencies {
			if d.Type != "required" {
				continue
			}
			dep := d.ProjectID
			if dep == "" && projectIDRe.MatchString(d.VersionID) {
				var dv mrVersion
				if err := a.modrinth("GET", "/v2/version/"+d.VersionID, nil, &dv); err != nil {
					return err
				}
				dep = dv.ProjectID
			}
			if !projectIDRe.MatchString(dep) {
				continue
			}
			if err := resolve(dep, depth+1); err != nil {
				return err
			}
		}
		return nil
	}
	if err := resolve(project, 0); err != nil {
		return nil, err
	}
	var added []string
	if pr.Step != nil {
		pr.Step(0, len(plan))
	}
	for i, v := range plan {
		f := v.file()
		if len(f.Hashes["sha512"]) != 128 {
			return added, fmt.Errorf("%s cannot be verified, so it was not added", f.Filename)
		}
		if err := downloadMod(c.GameDir, f.Filename, f.URL, f.Hashes["sha512"]); err != nil {
			return added, err
		}
		what := "Added"
		if i > 0 {
			what = "Added (required)"
		}
		pr.log("%s %s %s", what, f.Filename, v.VersionNumber)
		added = append(added, f.Filename)
		if pr.Step != nil {
			pr.Step(i+1, len(plan))
		}
	}
	return added, nil
}

// packOriginals lists the mod files an installed pack came with that are no
// longer in its mods folder: what an update replaced.
func packOriginals(gameDir string) (missing []string) {
	if gameDir == "" {
		return nil
	}
	var st struct{ Files []string }
	data, err := os.ReadFile(filepath.Join(gameDir, ".psychos-pack.json"))
	if err != nil || json.Unmarshal(data, &st) != nil {
		return nil
	}
	for _, p := range st.Files {
		name, ok := strings.CutPrefix(p, "mods/")
		if ok && modFileRe.MatchString(name) && !fileExists(filepath.Join(gameDir, "mods", name)) {
			missing = append(missing, name)
		}
	}
	return missing
}

// restorePackVersions returns an installed pack's mods to the versions the
// pack came with, undoing updates made since. For each mod now in the
// folder that is not one of the pack's files, it looks on Modrinth for the
// version of the same mod whose file the pack listed, downloads that and
// sets the current one aside in mods-replaced.
func (a *App) restorePackVersions(pr Progress) (int, error) {
	c, mods, err := a.hostMods()
	if err != nil {
		return 0, err
	}
	want := map[string]bool{}
	for _, name := range packOriginals(c.GameDir) {
		want[name] = true
	}
	if len(want) == 0 {
		return 0, errors.New("your mods are already the versions the pack came with")
	}
	var current map[string]mrVersion
	if err := a.modrinth("POST", "/v2/version_files", map[string]any{"hashes": sha1List(mods), "algorithm": "sha1"}, &current); err != nil {
		return 0, err
	}
	total, done, restored := len(want), 0, 0
	if pr.Step != nil {
		pr.Step(0, total)
	}
	for h, cur := range current {
		if len(want) == 0 {
			break
		}
		now := strings.TrimPrefix(mods[h].Path, "mods/")
		if !projectIDRe.MatchString(cur.ProjectID) || !modFileRe.MatchString(now) {
			continue
		}
		var versions []mrVersion
		if err := a.modrinth("GET", "/v2/project/"+cur.ProjectID+"/version", nil, &versions); err != nil {
			return restored, err
		}
		for _, v := range versions {
			f := v.file()
			if f == nil || !want[f.Filename] || v.ID == cur.ID || len(f.Hashes["sha512"]) != 128 {
				continue
			}
			if err := downloadMod(c.GameDir, f.Filename, f.URL, f.Hashes["sha512"]); err != nil {
				return restored, err
			}
			os.MkdirAll(filepath.Join(c.GameDir, "mods-replaced"), 0o755)
			os.Rename(filepath.Join(c.GameDir, "mods", now), filepath.Join(c.GameDir, "mods-replaced", now))
			pr.log("Restored %s (was %s)", f.Filename, now)
			delete(want, f.Filename)
			restored++
			done++
			if pr.Step != nil {
				pr.Step(done, total)
			}
			break
		}
	}
	if pr.Step != nil {
		pr.Step(total, total)
	}
	a.mu.Lock()
	a.modUpdateCache = nil
	a.mu.Unlock()
	if restored == 0 {
		return 0, errors.New("could not find the pack's versions on Modrinth; install the pack's .mrpack again instead (step 1)")
	}
	for name := range want {
		pr.log("Not found on Modrinth: %s", name)
	}
	return restored, nil
}

// InstalledMod is one jar in the host's mods folder.
type InstalledMod struct {
	File string `json:"file"`
	Size int64  `json:"size"`
}

func (a *App) installedMods() ([]InstalledMod, error) {
	a.mu.Lock()
	gameDir := a.set.Host.GameDir
	a.mu.Unlock()
	if gameDir == "" {
		return nil, errors.New("set up your pack first (pick what you play, or import a .mrpack)")
	}
	out := []InstalledMod{}
	entries, _ := os.ReadDir(filepath.Join(gameDir, "mods"))
	for _, e := range entries {
		if !e.Type().IsRegular() || !modFileRe.MatchString(e.Name()) {
			continue
		}
		if info, err := e.Info(); err == nil {
			out = append(out, InstalledMod{File: e.Name(), Size: info.Size()})
		}
	}
	sort.Slice(out, func(i, j int) bool { return strings.ToLower(out[i].File) < strings.ToLower(out[j].File) })
	return out, nil
}

// removeMod takes a mod out of the pack. The file is moved to mods-removed
// in the pack folder rather than deleted, so it can be put back by hand.
func (a *App) removeMod(file string) error {
	a.mu.Lock()
	gameDir := a.set.Host.GameDir
	a.mu.Unlock()
	if gameDir == "" || !modFileRe.MatchString(file) {
		return errors.New("unknown mod")
	}
	src := filepath.Join(gameDir, "mods", file)
	if !fileExists(src) {
		return errors.New("that mod is no longer in your pack")
	}
	if err := os.MkdirAll(filepath.Join(gameDir, "mods-removed"), 0o755); err != nil {
		return err
	}
	dst := filepath.Join(gameDir, "mods-removed", file)
	os.Remove(dst)
	if err := os.Rename(src, dst); err != nil {
		return err
	}
	a.mu.Lock()
	a.modUpdateCache = nil
	a.mu.Unlock()
	return nil
}
