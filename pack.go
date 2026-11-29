package main

import (
	"bytes"
	"crypto/rand"
	"crypto/sha1"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"net/http"
	"os"
	"path"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

var userAgent = "modsync/" + version

// Folders a pack is allowed to touch inside a game directory. "mods" is
// always shared; the rest are opt-in on the host side.
var syncableDirs = []string{"mods", "config", "resourcepacks", "shaderpacks"}

// Pack is the manifest a host publishes and a client syncs against.
type Pack struct {
	Format        int    `json:"format"`
	ID            string `json:"id"`
	Name          string `json:"name"`
	Minecraft     string `json:"minecraft"`
	Loader        string `json:"loader"` // fabric | quilt | forge | neoforge | vanilla
	LoaderVersion string `json:"loaderVersion,omitempty"`
	VersionID     string `json:"versionId"` // id under .minecraft/versions
	Strict        bool   `json:"strict"`    // remove mods the host does not have
	// ServerAddress, when set, is added to friends' multiplayer list.
	ServerAddress string `json:"serverAddress,omitempty"`
	// What the host has switched on in their own game, for friends' games
	// to match: resource packs (as "file/<name>", in the game's order) and
	// the selected shader pack.
	ResourcePacks []string   `json:"resourcePacks,omitempty"`
	ShaderPack    string     `json:"shaderPack,omitempty"`
	ShadersOn     bool       `json:"shadersOn,omitempty"`
	Files         []PackFile `json:"files"`
}

type PackFile struct {
	Path   string `json:"path"` // forward slashes, relative to the game dir
	Size   int64  `json:"size"`
	SHA512 string `json:"sha512"`
	SHA1   string `json:"sha1"`
	URL    string `json:"url,omitempty"` // public download (Modrinth CDN) when known
}

// validPath rejects anything that could escape the game directory or land
// outside the folders a pack may manage.
func validPath(p string) bool {
	if p == "" || strings.ContainsAny(p, "\\:\x00") || path.IsAbs(p) || path.Clean(p) != p {
		return false
	}
	parts := strings.Split(p, "/")
	if len(parts) < 2 {
		return false
	}
	for _, s := range parts {
		if s == "" || s == "." || s == ".." || strings.HasSuffix(s, ".") || strings.HasSuffix(s, " ") {
			return false
		}
	}
	for _, d := range syncableDirs {
		if parts[0] == d {
			return true
		}
	}
	return false
}

func (p *Pack) validate() error {
	if p.Format != 1 {
		return fmt.Errorf("unsupported pack format %d (update "+appName+"?)", p.Format)
	}
	if p.ID == "" || !isSafeName(p.ID) {
		return errors.New("pack has a missing or invalid id")
	}
	if p.VersionID != "" && !isSafeName(p.VersionID) {
		return errors.New("pack has an invalid version id")
	}
	if !validServerAddress(p.ServerAddress) {
		return errors.New("pack has an invalid server address")
	}
	if len(p.ResourcePacks) > 100 || (p.ShaderPack != "" && !shaderNameRe.MatchString(p.ShaderPack)) {
		return errors.New("pack has invalid resource pack or shader settings")
	}
	for _, e := range p.ResourcePacks {
		if !resourcePackEntryRe.MatchString(e) {
			return errors.New("pack has invalid resource pack or shader settings")
		}
	}
	seen := map[string]bool{}
	for _, f := range p.Files {
		if !validPath(f.Path) {
			return fmt.Errorf("pack contains a disallowed path: %q", f.Path)
		}
		k := strings.ToLower(f.Path)
		if seen[k] {
			return fmt.Errorf("pack lists %q twice", f.Path)
		}
		seen[k] = true
		if len(f.SHA512) != 128 || f.Size < 0 {
			return fmt.Errorf("pack entry %q has no valid hash", f.Path)
		}
	}
	return nil
}

func isSafeName(s string) bool {
	if s == "" || len(s) > 120 || strings.HasPrefix(s, ".") {
		return false
	}
	for _, r := range s {
		ok := r >= 'a' && r <= 'z' || r >= 'A' && r <= 'Z' || r >= '0' && r <= '9' || strings.ContainsRune("._-+ ", r)
		if !ok {
			return false
		}
	}
	return true
}

func randomID() string {
	b := make([]byte, 6)
	rand.Read(b)
	return hex.EncodeToString(b)
}

func hashFile(p string) (s1, s512 string, size int64, err error) {
	f, err := os.Open(p)
	if err != nil {
		return
	}
	defer f.Close()
	h1, h512 := sha1.New(), sha512.New()
	size, err = io.Copy(io.MultiWriter(h1, h512), f)
	return hex.EncodeToString(h1.Sum(nil)), hex.EncodeToString(h512.Sum(nil)), size, err
}

// ---- host-side scanning ----

type cacheEntry struct {
	Size    int64  `json:"size"`
	ModTime int64  `json:"mtime"`
	SHA1    string `json:"sha1"`
	SHA512  string `json:"sha512"`
	URL     string `json:"url,omitempty"`
	Looked  bool   `json:"looked,omitempty"` // Modrinth lookup done this run
}

// Scanner turns a game directory into a Pack, caching hashes and Modrinth
// lookups so repeated scans of an unchanged folder are cheap.
type Scanner struct {
	mu          sync.Mutex
	cache       map[string]*cacheEntry // key: absolute file path
	ModrinthAPI string                 // empty disables lookups
}

func NewScanner() *Scanner {
	return &Scanner{cache: map[string]*cacheEntry{}, ModrinthAPI: "https://api.modrinth.com"}
}

func skipFile(name string) bool {
	l := strings.ToLower(name)
	return strings.HasPrefix(name, ".") || strings.HasSuffix(l, ".tmp") || strings.HasSuffix(l, ".part") || l == "desktop.ini" || l == "thumbs.db"
}

// Scan lists every shareable file under the chosen dirs of gameDir.
func (s *Scanner) Scan(gameDir string, dirs []string) ([]PackFile, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	var files []PackFile
	for _, d := range dirs {
		root := filepath.Join(gameDir, d)
		err := filepath.WalkDir(root, func(p string, e fs.DirEntry, err error) error {
			if err != nil {
				if errors.Is(err, fs.ErrNotExist) && p == root {
					return fs.SkipAll
				}
				return err
			}
			if p != root && skipFile(e.Name()) {
				if e.IsDir() {
					return fs.SkipDir
				}
				return nil
			}
			if !e.Type().IsRegular() { // directories, symlinks, devices
				return nil
			}
			// Only jars from mods/: stray files there are never loaded anyway.
			if d == "mods" && !strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
				return nil
			}
			rel, _ := filepath.Rel(gameDir, p)
			rel = filepath.ToSlash(rel)
			if !validPath(rel) {
				return nil
			}
			info, err := e.Info()
			if err != nil {
				return err
			}
			c := s.cache[p]
			if c == nil || c.Size != info.Size() || c.ModTime != info.ModTime().UnixNano() {
				s1, s512, size, err := hashFile(p)
				if err != nil {
					return err
				}
				c = &cacheEntry{Size: size, ModTime: info.ModTime().UnixNano(), SHA1: s1, SHA512: s512}
				s.cache[p] = c
			}
			files = append(files, PackFile{Path: rel, Size: c.Size, SHA1: c.SHA1, SHA512: c.SHA512, URL: c.URL})
			return nil
		})
		if err != nil {
			return nil, err
		}
	}
	sort.Slice(files, func(i, j int) bool { return files[i].Path < files[j].Path })
	s.resolveModrinth(gameDir, files)
	return files, nil
}

// resolveModrinth asks Modrinth which jars it hosts so clients can download
// them from its CDN instead of from the host. Failures just leave URL empty.
func (s *Scanner) resolveModrinth(gameDir string, files []PackFile) {
	if s.ModrinthAPI == "" {
		return
	}
	var hashes []string
	for _, f := range files {
		c := s.cache[filepath.Join(gameDir, filepath.FromSlash(f.Path))]
		if c != nil && !c.Looked && strings.HasSuffix(f.Path, ".jar") {
			hashes = append(hashes, f.SHA1)
		}
	}
	if len(hashes) == 0 {
		return
	}
	body, _ := json.Marshal(map[string]any{"hashes": hashes, "algorithm": "sha1"})
	req, _ := http.NewRequest("POST", s.ModrinthAPI+"/v2/version_files", bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("User-Agent", userAgent)
	resp, err := (&http.Client{Timeout: 30 * time.Second}).Do(req)
	if err != nil {
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode != 200 {
		return
	}
	var out map[string]struct {
		Files []struct {
			Hashes map[string]string `json:"hashes"`
			URL    string            `json:"url"`
		} `json:"files"`
	}
	if json.NewDecoder(io.LimitReader(resp.Body, 64<<20)).Decode(&out) != nil {
		return
	}
	for i := range files {
		c := s.cache[filepath.Join(gameDir, filepath.FromSlash(files[i].Path))]
		if c == nil || c.Looked {
			continue
		}
		c.Looked = true
		for _, vf := range out[files[i].SHA1].Files {
			// Only trust an entry whose strong hash matches our file exactly.
			if strings.EqualFold(vf.Hashes["sha512"], files[i].SHA512) && trustedURL(vf.URL) {
				c.URL = vf.URL
				files[i].URL = vf.URL
			}
		}
	}
}

// trustedURL limits third-party downloads to the Modrinth CDN.
func trustedURL(u string) bool {
	return strings.HasPrefix(u, "https://cdn.modrinth.com/")
}
