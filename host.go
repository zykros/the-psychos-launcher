package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

// HostConfig is what the person sharing their mods chooses.
type HostConfig struct {
	ID            string   `json:"id"`
	Name          string   `json:"name"`
	GameDir       string   `json:"gameDir"`
	VersionID     string   `json:"versionId"`
	Minecraft     string   `json:"minecraft"`
	Loader        string   `json:"loader"`
	LoaderVersion string   `json:"loaderVersion"`
	Dirs          []string `json:"dirs"`
	Strict        bool     `json:"strict"`
	Port          int      `json:"port"`
	ServerAddress string   `json:"serverAddress,omitempty"` // Minecraft server friends should join
}

// normalizedPort is the share port, with the default when none is set.
func (c HostConfig) normalizedPort() int {
	if c.Port == 0 {
		return 25580
	}
	return c.Port
}

func (c *HostConfig) normalize() error {
	if c.ID == "" {
		c.ID = randomID()
	}
	c.Name = strings.TrimSpace(c.Name)
	if c.Name == "" {
		c.Name = "My mods"
	}
	if c.Port == 0 {
		c.Port = 25580
	}
	if st, err := os.Stat(c.GameDir); err != nil || !st.IsDir() {
		return fmt.Errorf("game folder not found: %s", c.GameDir)
	}
	dirs := []string{"mods"}
	for _, d := range c.Dirs {
		for _, ok := range syncableDirs[1:] {
			if d == ok {
				dirs = append(dirs, d)
			}
		}
	}
	c.Dirs = dirs
	switch c.Loader {
	case "fabric", "quilt", "forge", "neoforge":
		if c.Minecraft == "" || c.LoaderVersion == "" {
			return errors.New("pick the Minecraft version and loader version you play with")
		}
	case "vanilla":
		if c.Minecraft == "" {
			return errors.New("pick the Minecraft version you play with")
		}
	default:
		return errors.New("pick the mod loader you play with")
	}
	if c.VersionID != "" && !isSafeName(c.VersionID) {
		return errors.New("invalid version id")
	}
	return nil
}

func buildPack(c *HostConfig, s *Scanner) (*Pack, error) {
	files, err := s.Scan(c.GameDir, c.Dirs)
	if err != nil {
		return nil, err
	}
	if files == nil {
		files = []PackFile{}
	}
	pack := &Pack{Format: 1, ID: c.ID, Name: c.Name, Minecraft: c.Minecraft, Loader: c.Loader,
		LoaderVersion: c.LoaderVersion, VersionID: c.VersionID, Strict: c.Strict, ServerAddress: c.ServerAddress, Files: files}
	// Friends get switched on whatever the host has switched on, for the
	// kinds of pack that are being shared.
	for _, d := range c.Dirs {
		switch d {
		case "resourcepacks":
			pack.ResourcePacks = activeResourcePacks(c.GameDir)
		case "shaderpacks":
			pack.ShaderPack, pack.ShadersOn = activeShader(c.GameDir)
		}
	}
	return pack, nil
}

// shareHandler serves a live view of the host's folders: the manifest is
// rebuilt on every request, so friends always get what the host has now.
// serverAddr, when given, supplies the Minecraft server address to put in
// the pack at that moment (it can change while sharing, as the public IP is
// found or the server port is edited).
func shareHandler(c HostConfig, s *Scanner, serverAddr ...func() string) http.Handler {
	mux := http.NewServeMux()
	var mu sync.Mutex
	allowed := map[string]bool{}
	mux.HandleFunc("/pack.json", func(w http.ResponseWriter, r *http.Request) {
		pack, err := buildPack(&c, s)
		if err == nil && len(serverAddr) > 0 {
			if addr := serverAddr[0](); validServerAddress(addr) {
				pack.ServerAddress = addr
			}
		}
		if err != nil {
			http.Error(w, "could not read the mods folder", 500)
			return
		}
		mu.Lock()
		allowed = map[string]bool{}
		for _, f := range pack.Files {
			allowed[f.Path] = true
		}
		mu.Unlock()
		w.Header().Set("Content-Type", "application/json")
		w.Header().Set("Cache-Control", "no-store")
		json.NewEncoder(w).Encode(pack)
	})
	mux.HandleFunc("/files/", func(w http.ResponseWriter, r *http.Request) {
		rel := strings.TrimPrefix(r.URL.Path, "/files/")
		mu.Lock()
		ok := allowed[rel]
		mu.Unlock()
		// Only files listed in the manifest are ever served.
		if !ok || !validPath(rel) {
			http.NotFound(w, r)
			return
		}
		p := filepath.Join(c.GameDir, filepath.FromSlash(rel))
		if st, err := os.Lstat(p); err != nil || !st.Mode().IsRegular() {
			http.NotFound(w, r)
			return
		}
		http.ServeFile(w, r, p)
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		fmt.Fprintf(w, "%s is sharing %q here. In %s, enter this computer's IP and this port as the share port, then press Join.\n", appName, c.Name, appName)
	})
	return mux
}

// exportPack writes a static copy (pack.json + files/) that can be uploaded
// to any web host. Files Modrinth already hosts are not copied unless all.
func exportPack(c *HostConfig, s *Scanner, outDir string, all bool) (*Pack, int, error) {
	pack, err := buildPack(c, s)
	if err != nil {
		return nil, 0, err
	}
	if err := os.MkdirAll(outDir, 0o755); err != nil {
		return nil, 0, err
	}
	os.RemoveAll(filepath.Join(outDir, "files"))
	copied := 0
	for _, f := range pack.Files {
		if f.URL != "" && !all {
			continue
		}
		dst := filepath.Join(outDir, "files", filepath.FromSlash(f.Path))
		if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
			return nil, 0, err
		}
		if err := copyFile(filepath.Join(c.GameDir, filepath.FromSlash(f.Path)), dst); err != nil {
			return nil, 0, err
		}
		copied++
	}
	data, _ := json.MarshalIndent(pack, "", " ")
	return pack, copied, writeFileAtomic(filepath.Join(outDir, "pack.json"), data)
}

func copyFile(src, dst string) error {
	in, err := os.Open(src)
	if err != nil {
		return err
	}
	defer in.Close()
	out, err := os.Create(dst)
	if err != nil {
		return err
	}
	if _, err := io.Copy(out, in); err != nil {
		out.Close()
		return err
	}
	return out.Close()
}

// Services that reply with the caller's public IP address as plain text.
// Asked only while sharing, so the host can be shown the address friends on
// other networks need. Overridable in tests.
var publicIPServices = []string{"https://api.ipify.org", "https://checkip.amazonaws.com"}

// lookupPublicIP returns this computer's public IPv4 address, or "" when it
// cannot be found out.
func lookupPublicIP() string {
	client := &http.Client{Timeout: 6 * time.Second}
	for _, u := range publicIPServices {
		req, _ := http.NewRequest("GET", u, nil)
		req.Header.Set("User-Agent", userAgent)
		resp, err := client.Do(req)
		if err != nil {
			continue
		}
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 256))
		resp.Body.Close()
		ip := net.ParseIP(strings.TrimSpace(string(body)))
		if resp.StatusCode == 200 && ip != nil && ip.To4() != nil && !ip.IsPrivate() && !ip.IsLoopback() && !ip.IsUnspecified() {
			return ip.String()
		}
	}
	return ""
}

// lanAddresses lists this machine's non-loopback IPv4 addresses.
func lanAddresses() []string {
	var out []string
	addrs, _ := net.InterfaceAddrs()
	for _, a := range addrs {
		if n, ok := a.(*net.IPNet); ok && !n.IP.IsLoopback() && n.IP.To4() != nil && !n.IP.IsLinkLocalUnicast() {
			out = append(out, n.IP.String())
		}
	}
	return out
}
