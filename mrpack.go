package main

import (
	"archive/zip"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strings"
)

// Importing a Modrinth modpack file (.mrpack). The file is a zip holding
// modrinth.index.json (the mods to download and the versions to run them
// with) plus "overrides" folders of ready-made config and extra files.
// Importing installs it all into a pack folder of the launcher's own and
// points the Share tab at it, so the host can play and share straight away.

type mrIndex struct {
	FormatVersion int               `json:"formatVersion"`
	Game          string            `json:"game"`
	VersionID     string            `json:"versionId"`
	Name          string            `json:"name"`
	Files         []mrFile          `json:"files"`
	Dependencies  map[string]string `json:"dependencies"`
}

type mrFile struct {
	Path      string            `json:"path"`
	Hashes    map[string]string `json:"hashes"`
	Downloads []string          `json:"downloads"`
	Env       *struct {
		Client string `json:"client"`
	} `json:"env"`
}

// The hosts the .mrpack format allows mods to be downloaded from.
var mrpackHosts = map[string]bool{"cdn.modrinth.com": true, "github.com": true, "raw.githubusercontent.com": true, "gitlab.com": true}

// mrpackAllowURL is replaced in tests, which serve files from a local server.
var mrpackAllowURL = func(raw string) bool {
	u, err := url.Parse(raw)
	return err == nil && u.Scheme == "https" && mrpackHosts[u.Hostname()]
}

var sha1Re = regexp.MustCompile(`^[0-9a-f]{40}$`)

func slugify(name string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(name) {
		switch {
		case r >= 'a' && r <= 'z' || r >= '0' && r <= '9':
			b.WriteRune(r)
		case b.Len() > 0 && !strings.HasSuffix(b.String(), "-"):
			b.WriteByte('-')
		}
	}
	s := strings.Trim(b.String(), "-")
	if len(s) > 48 {
		s = strings.Trim(s[:48], "-")
	}
	if s == "" {
		s = "pack"
	}
	return s
}

// importMrpack installs the pack at path and makes it the host's pack.
func (a *App) importMrpack(path string, pr Progress) (string, error) {
	zr, err := zip.OpenReader(path)
	if err != nil {
		return "", errors.New("that file is not a .mrpack (it could not be opened as one)")
	}
	defer zr.Close()
	var idx mrIndex
	found := false
	for _, f := range zr.File {
		if f.Name == "modrinth.index.json" {
			rc, err := f.Open()
			if err != nil {
				return "", err
			}
			err = json.NewDecoder(io.LimitReader(rc, 32<<20)).Decode(&idx)
			rc.Close()
			if err != nil {
				return "", errors.New("the pack's index could not be read")
			}
			found = true
		}
	}
	if !found || idx.FormatVersion != 1 || idx.Game != "minecraft" {
		return "", errors.New("that file is not a Minecraft .mrpack this launcher understands")
	}
	mc := idx.Dependencies["minecraft"]
	loader, loaderVersion := "vanilla", ""
	for key, name := range map[string]string{"fabric-loader": "fabric", "quilt-loader": "quilt", "forge": "forge", "neoforge": "neoforge"} {
		if v := idx.Dependencies[key]; v != "" {
			loader, loaderVersion = name, v
		}
	}
	if !isSafeName(mc) || (loaderVersion != "" && !isSafeName(loaderVersion)) {
		return "", errors.New("the pack does not say which Minecraft version it is for")
	}
	name := strings.TrimSpace(idx.Name)
	if name == "" {
		name = "Imported pack"
	}
	if len(name) > 60 {
		name = name[:60]
	}
	dir := filepath.Join(a.dir, "packs", slugify(name))
	pr.log("Installing %s (%s %s) into %s", name, loader, mc, dir)

	// Work out every download before touching the disk.
	var tasks []dlTask
	wanted := map[string]bool{}
	for _, f := range idx.Files {
		if f.Env != nil && f.Env.Client == "unsupported" {
			continue // server-only file
		}
		if !safeRel(f.Path) || !sha1Re.MatchString(f.Hashes["sha1"]) {
			return "", fmt.Errorf("the pack lists a file it should not: %q", f.Path)
		}
		src := ""
		for _, d := range f.Downloads {
			if mrpackAllowURL(d) {
				src = d
				break
			}
		}
		if src == "" {
			return "", fmt.Errorf("the pack wants %s from a download site the format does not allow", f.Path)
		}
		wanted[f.Path] = true
		tasks = append(tasks, dlTask{URL: src, Dst: filepath.Join(dir, filepath.FromSlash(f.Path)), SHA1: f.Hashes["sha1"]})
	}
	if err := os.MkdirAll(filepath.Join(dir, "mods"), 0o755); err != nil {
		return "", err
	}

	// Updating an already imported pack: drop what the new version no longer has.
	statePath := filepath.Join(dir, ".psychos-pack.json")
	var old struct{ Files []string }
	if data, err := os.ReadFile(statePath); err == nil {
		json.Unmarshal(data, &old)
	}
	removed := 0
	for _, p := range old.Files {
		if !wanted[p] && safeRel(p) && os.Remove(filepath.Join(dir, filepath.FromSlash(p))) == nil {
			removed++
		}
	}

	pr.log("Downloading %d mods and files", len(tasks))
	if err := fetchAll(tasks, pr); err != nil {
		return "", fmt.Errorf("download failed: %w", err)
	}

	// The pack's own files: "overrides" first, then the client-specific ones on top.
	extracted := 0
	var budget int64 = 4 << 30 // refuse absurdly large archives
	for _, prefix := range []string{"overrides/", "client-overrides/"} {
		for _, f := range zr.File {
			rel, ok := strings.CutPrefix(f.Name, prefix)
			if !ok || rel == "" || f.FileInfo().IsDir() {
				continue
			}
			if !safeRel(rel) {
				return "", fmt.Errorf("the pack contains a file path it should not: %q", f.Name)
			}
			dst := filepath.Join(dir, filepath.FromSlash(rel))
			if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
				return "", err
			}
			rc, err := f.Open()
			if err != nil {
				return "", err
			}
			out, err := os.Create(dst)
			var n int64
			if err == nil {
				n, err = io.Copy(out, io.LimitReader(rc, budget+1))
				if cerr := out.Close(); err == nil {
					err = cerr
				}
			}
			rc.Close()
			if budget -= n; err == nil && budget < 0 {
				err = errors.New("the pack is unreasonably large")
			}
			if err != nil {
				return "", err
			}
			extracted++
		}
	}
	files := make([]string, 0, len(wanted))
	for p := range wanted {
		files = append(files, p)
	}
	state, _ := json.Marshal(map[string]any{"name": name, "version": idx.VersionID, "files": files})
	writeFileAtomic(statePath, state)

	// Make it the pack the Share and Server tabs work with. The pack's own
	// config always travels with it; resource and shader packs when present.
	dirs := []string{"config"}
	for _, d := range []string{"resourcepacks", "shaderpacks"} {
		if entries, _ := os.ReadDir(filepath.Join(dir, d)); len(entries) > 0 {
			dirs = append(dirs, d)
		}
	}
	a.mu.Lock()
	c := a.set.Host
	c.Name, c.GameDir, c.VersionID = name, dir, ""
	c.Minecraft, c.Loader, c.LoaderVersion, c.Dirs = mc, loader, loaderVersion, dirs
	a.mu.Unlock()
	if err := c.normalize(); err != nil {
		return "", err
	}
	a.mu.Lock()
	a.set.Host = c
	err = a.save()
	live := a.sharing != nil
	a.mu.Unlock()
	if err != nil {
		return "", err
	}
	if live {
		a.startShare(c) // friends already following get the new pack on their next sync
	}
	mods := 0
	if entries, err := os.ReadDir(filepath.Join(dir, "mods")); err == nil {
		for _, e := range entries {
			if strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
				mods++
			}
		}
	}
	pr.log("Installed: %d mods, %d pack files copied, %d old files removed", mods, extracted, removed)
	version := ""
	if idx.VersionID != "" {
		version = " " + idx.VersionID
	}
	return fmt.Sprintf("%s%s is ready: %d mods for Minecraft %s (%s). Press Play to try it, or Start sharing for your friends.", name, version, mods, mc, loader), nil
}
