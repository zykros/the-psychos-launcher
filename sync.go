package main

import (
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
)

// Progress receives human-readable log lines and file counts during a sync.
type Progress struct {
	Log  func(string)
	Step func(done, total int)
}

func (p Progress) log(format string, a ...any) {
	if p.Log != nil {
		p.Log(fmt.Sprintf(format, a...))
	}
}

// normalizePackURL accepts either the pack.json address or its folder.
func normalizePackURL(raw string) (manifest, base string, err error) {
	raw = strings.TrimSpace(raw)
	if !strings.Contains(raw, "://") {
		raw = "http://" + raw
	}
	u, err := url.Parse(raw)
	if err != nil || u.Host == "" || (u.Scheme != "http" && u.Scheme != "https") {
		return "", "", errors.New("that does not look like a sharing address")
	}
	u.Fragment, u.RawQuery = "", ""
	if !strings.HasSuffix(u.Path, ".json") {
		u.Path = strings.TrimSuffix(u.Path, "/") + "/pack.json"
	}
	manifest = u.String()
	return manifest, manifest[:strings.LastIndex(manifest, "/")+1], nil
}

func fetchPack(rawURL string) (*Pack, string, error) {
	manifest, base, err := normalizePackURL(rawURL)
	if err != nil {
		return nil, "", err
	}
	resp, err := httpGet(manifest)
	if err != nil {
		return nil, "", fmt.Errorf("%w: %v", errUnreachable, err)
	}
	defer resp.Body.Close()
	var p Pack
	if err := json.NewDecoder(io.LimitReader(resp.Body, 32<<20)).Decode(&p); err != nil {
		return nil, "", errors.New("something answered there, but it is not " + appName + " sharing mods. Check the share port (usually 25580; 25565 is the Minecraft server)")
	}
	if err := p.validate(); err != nil {
		return nil, "", err
	}
	return &p, base, nil
}

// errUnreachable marks a pack whose host did not answer (offline, not broken).
var errUnreachable = errors.New("could not reach the pack")

type instanceState struct {
	Files map[string]string `json:"files"` // path -> sha512 modsync last installed
}

type SyncResult struct {
	Downloaded, Removed, Unchanged int
}

// syncInstance makes dir match the pack: downloads new and changed files,
// removes files the host dropped. Files the player added themselves are
// kept unless the pack is strict.
func syncInstance(pack *Pack, base, dir string, pr Progress) (SyncResult, error) {
	return syncInstanceOpt(pack, base, dir, pr, false)
}

// syncInstanceOpt is syncInstance with a repair option: when repair is set
// every file of the pack is fetched again, whatever is on disk, which also
// puts back the host's versions of configs the player changed.
func syncInstanceOpt(pack *Pack, base, dir string, pr Progress, repair bool) (SyncResult, error) {
	var res SyncResult
	if err := os.MkdirAll(filepath.Join(dir, "mods"), 0o755); err != nil {
		return res, err
	}
	statePath := filepath.Join(dir, ".modsync.json")
	state := instanceState{Files: map[string]string{}}
	if data, err := os.ReadFile(statePath); err == nil {
		json.Unmarshal(data, &state)
		if state.Files == nil {
			state.Files = map[string]string{}
		}
	}
	saveState := func() {
		data, _ := json.MarshalIndent(state, "", " ")
		writeFileAtomic(statePath, data)
	}

	want := map[string]bool{}
	var todo []PackFile
	for _, f := range pack.Files {
		want[f.Path] = true
		dst := filepath.Join(dir, filepath.FromSlash(f.Path))
		st, err := os.Stat(dst)
		need := err != nil
		if !need && strings.HasPrefix(f.Path, "mods/") {
			// Mods must match exactly, so check the real file.
			need = st.Size() != f.Size
			if !need {
				_, h, _, herr := hashFile(dst)
				need = herr != nil || h != f.SHA512
			}
		} else if !need {
			// Configs etc: only replace when the host's copy changed, so a
			// player's own tweaks survive until then.
			need = state.Files[f.Path] != f.SHA512
		}
		if need || repair {
			todo = append(todo, f)
		} else {
			state.Files[f.Path] = f.SHA512
			res.Unchanged++
		}
	}

	// Remove what the host no longer has (only files modsync installed).
	for p := range state.Files {
		if want[p] || !validPath(p) {
			continue
		}
		if !strings.HasPrefix(p, "config/") {
			if os.Remove(filepath.Join(dir, filepath.FromSlash(p))) == nil {
				pr.log("Removed %s", p)
				res.Removed++
			}
		}
		delete(state.Files, p)
	}
	if pack.Strict {
		entries, _ := os.ReadDir(filepath.Join(dir, "mods"))
		for _, e := range entries {
			rel := "mods/" + e.Name()
			if e.Type().IsRegular() && strings.HasSuffix(strings.ToLower(e.Name()), ".jar") && !want[rel] {
				os.MkdirAll(filepath.Join(dir, "mods-removed"), 0o755)
				if os.Rename(filepath.Join(dir, "mods", e.Name()), filepath.Join(dir, "mods-removed", e.Name())) == nil {
					pr.log("Moved extra mod %s to mods-removed", e.Name())
					res.Removed++
				}
			}
		}
	}

	total := len(todo)
	if pr.Step != nil {
		pr.Step(0, total)
	}
	var (
		mu       sync.Mutex
		wg       sync.WaitGroup
		firstErr error
		done     int
		jobs     = make(chan PackFile)
	)
	for w := 0; w < 4; w++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for f := range jobs {
				err := downloadFile(f, base, filepath.Join(dir, filepath.FromSlash(f.Path)))
				mu.Lock()
				if err != nil {
					if firstErr == nil {
						firstErr = fmt.Errorf("%s: %w", f.Path, err)
					}
				} else {
					state.Files[f.Path] = f.SHA512
					res.Downloaded++
					pr.log("Downloaded %s", f.Path)
				}
				done++
				if pr.Step != nil {
					pr.Step(done, total)
				}
				mu.Unlock()
			}
		}()
	}
	for _, f := range todo {
		jobs <- f
	}
	close(jobs)
	wg.Wait()
	saveState()
	return res, firstErr
}

// downloadFile fetches one file, from the Modrinth CDN when the pack points
// there and otherwise from the host, and only keeps it if the hash matches.
func downloadFile(f PackFile, base, dst string) error {
	var sources []string
	if trustedURL(f.URL) {
		sources = append(sources, f.URL)
	}
	segs := strings.Split(f.Path, "/")
	for i := range segs {
		segs[i] = url.PathEscape(segs[i])
	}
	sources = append(sources, base+"files/"+strings.Join(segs, "/"))
	if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
		return err
	}
	var lastErr error
	for _, src := range sources {
		lastErr = func() error {
			resp, err := httpGet(src)
			if err != nil {
				return err
			}
			defer resp.Body.Close()
			tmp := dst + ".modsync-part"
			out, err := os.Create(tmp)
			if err != nil {
				return err
			}
			h := sha512.New()
			n, err := io.Copy(io.MultiWriter(out, h), io.LimitReader(resp.Body, f.Size+1))
			if cerr := out.Close(); err == nil {
				err = cerr
			}
			if err == nil && (n != f.Size || hex.EncodeToString(h.Sum(nil)) != f.SHA512) {
				err = errors.New("downloaded file did not match the pack (corrupt or tampered)")
			}
			if err != nil {
				os.Remove(tmp)
				return err
			}
			return os.Rename(tmp, dst)
		}()
		if lastErr == nil {
			return nil
		}
	}
	return lastErr
}
