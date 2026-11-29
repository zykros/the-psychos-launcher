package main

import (
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"time"
)

// Forge and NeoForge are installed by running their official installer,
// which needs Java before the game has ever been started. When no Java is
// found on the computer, this downloads the same Java runtime Mojang ships
// for the pack's Minecraft version.

// Overridable in tests.
var (
	versionManifestURL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
	javaRuntimesURL    = "https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"
	javaPlatform       = map[string]string{
		"windows/amd64": "windows-x64", "windows/arm64": "windows-arm64", "windows/386": "windows-x86",
		"darwin/amd64": "mac-os", "darwin/arm64": "mac-os-arm64", "linux/amd64": "linux", "linux/386": "linux-i386",
	}[runtime.GOOS+"/"+runtime.GOARCH]
)

// safeRel guards every path taken from downloaded metadata.
func safeRel(p string) bool {
	if p == "" || strings.HasPrefix(p, "/") || strings.ContainsAny(p, "\\:\x00") {
		return false
	}
	for _, s := range strings.Split(p, "/") {
		if s == "" || s == "." || s == ".." {
			return false
		}
	}
	return true
}

func sha1File(p string) string {
	f, err := os.Open(p)
	if err != nil {
		return ""
	}
	defer f.Close()
	h := sha1.New()
	io.Copy(h, f)
	return hex.EncodeToString(h.Sum(nil))
}

type dlTask struct {
	URL, Dst, SHA1 string
	Exec           bool
}

// fetch downloads one file unless a copy with the right hash is already there.
func (t dlTask) fetch() error {
	if fileExists(t.Dst) && sha1File(t.Dst) == t.SHA1 {
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(t.Dst), 0o755); err != nil {
		return err
	}
	var lastErr error
	for attempt := 0; attempt < 3; attempt++ {
		lastErr = func() error {
			resp, err := httpGet(t.URL)
			if err != nil {
				return err
			}
			defer resp.Body.Close()
			tmp := t.Dst + ".part"
			mode := os.FileMode(0o644)
			if t.Exec {
				mode = 0o755
			}
			out, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, mode)
			if err != nil {
				return err
			}
			h := sha1.New()
			_, err = io.Copy(io.MultiWriter(out, h), resp.Body)
			if cerr := out.Close(); err == nil {
				err = cerr
			}
			if err == nil && hex.EncodeToString(h.Sum(nil)) != t.SHA1 {
				err = errors.New("download was corrupt")
			}
			if err != nil {
				os.Remove(tmp)
				return err
			}
			return os.Rename(tmp, t.Dst)
		}()
		if lastErr == nil {
			return nil
		}
		time.Sleep(time.Duration(attempt+1) * 500 * time.Millisecond)
	}
	return fmt.Errorf("%s: %w", filepath.Base(t.Dst), lastErr)
}

func fetchAll(tasks []dlTask, pr Progress) error {
	var (
		mu       sync.Mutex
		wg       sync.WaitGroup
		firstErr error
		done     int
		ch       = make(chan dlTask)
	)
	if pr.Step != nil {
		pr.Step(0, len(tasks))
	}
	for w := 0; w < 12; w++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for t := range ch {
				err := t.fetch()
				mu.Lock()
				if err != nil && firstErr == nil {
					firstErr = err
				}
				done++
				if pr.Step != nil && (done%20 == 0 || done == len(tasks)) {
					pr.Step(done, len(tasks))
				}
				mu.Unlock()
			}
		}()
	}
	for _, t := range tasks {
		ch <- t
	}
	close(ch)
	wg.Wait()
	return firstErr
}

func fetchJSON(url string, out any) error {
	resp, err := httpGet(url)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	return json.NewDecoder(io.LimitReader(resp.Body, 64<<20)).Decode(out)
}

// javaComponentFor asks Mojang which Java runtime a Minecraft version uses
// (for example "java-runtime-delta" for Java 21).
func javaComponentFor(mc string) (string, error) {
	var man struct {
		Versions []struct{ ID, URL string }
	}
	if err := fetchJSON(versionManifestURL, &man); err != nil {
		return "", fmt.Errorf("could not get the Minecraft version list: %w", err)
	}
	for _, v := range man.Versions {
		if v.ID != mc {
			continue
		}
		var spec struct {
			JavaVersion *struct{ Component string }
		}
		if err := fetchJSON(v.URL, &spec); err != nil {
			return "", err
		}
		if spec.JavaVersion == nil || spec.JavaVersion.Component == "" {
			return "jre-legacy", nil
		}
		return spec.JavaVersion.Component, nil
	}
	return "", fmt.Errorf("Minecraft %s does not exist", mc)
}

// ensureJava downloads Mojang's Java runtime for a Minecraft version into
// root (once) and returns the path of its java program.
func ensureJava(root, mc string, pr Progress) (string, error) {
	component, err := javaComponentFor(mc)
	if err != nil {
		return "", err
	}
	if !isSafeName(component) {
		return "", errors.New("bad Java runtime name")
	}
	dir := filepath.Join(root, component)
	exe := filepath.Join(dir, "bin", "java")
	switch runtime.GOOS {
	case "windows":
		exe = filepath.Join(dir, "bin", "java.exe")
	case "darwin":
		exe = filepath.Join(dir, "jre.bundle", "Contents", "Home", "bin", "java")
	}
	var all map[string]map[string][]struct {
		Manifest struct{ URL, SHA1 string }
	}
	if err := fetchJSON(javaRuntimesURL, &all); err != nil {
		return "", fmt.Errorf("could not get the Java runtime list: %w", err)
	}
	entries := all[javaPlatform][component]
	if len(entries) == 0 {
		return "", fmt.Errorf("Mojang has no Java (%s) for this kind of computer", component)
	}
	marker := filepath.Join(dir, ".complete")
	if got, _ := os.ReadFile(marker); string(got) == entries[0].Manifest.SHA1 && fileExists(exe) {
		return exe, nil
	}
	pr.log("Downloading Java (%s)", component)
	var man struct {
		Files map[string]struct {
			Type       string
			Executable bool
			Target     string
			Downloads  struct {
				Raw *struct{ URL, SHA1 string }
			}
		}
	}
	if err := fetchJSON(entries[0].Manifest.URL, &man); err != nil {
		return "", err
	}
	var tasks []dlTask
	var links [][2]string
	for rel, f := range man.Files {
		if !safeRel(rel) {
			return "", fmt.Errorf("Java runtime contains a bad path %q", rel)
		}
		dst := filepath.Join(dir, filepath.FromSlash(rel))
		switch f.Type {
		case "directory":
			os.MkdirAll(dst, 0o755)
		case "link":
			links = append(links, [2]string{dst, f.Target})
		case "file":
			if f.Downloads.Raw == nil {
				return "", errors.New("Java runtime manifest is incomplete")
			}
			tasks = append(tasks, dlTask{URL: f.Downloads.Raw.URL, Dst: dst, SHA1: f.Downloads.Raw.SHA1, Exec: f.Executable})
		}
	}
	if err := fetchAll(tasks, pr); err != nil {
		return "", fmt.Errorf("Java download failed: %w", err)
	}
	for _, t := range tasks {
		if t.Exec {
			os.Chmod(t.Dst, 0o755)
		}
	}
	for _, l := range links {
		os.MkdirAll(filepath.Dir(l[0]), 0o755)
		os.Remove(l[0])
		os.Symlink(l[1], l[0]) // only meaningful on macOS/Linux
	}
	if !fileExists(exe) {
		return "", errors.New("Java runtime downloaded but its java program is missing")
	}
	return exe, os.WriteFile(marker, []byte(entries[0].Manifest.SHA1), 0o644)
}
