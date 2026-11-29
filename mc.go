package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strings"
	"time"
)

// Overridable in tests.
var (
	fabricMeta    = "https://meta.fabricmc.net"
	quiltMeta     = "https://meta.quiltmc.org"
	forgeMaven    = "https://maven.minecraftforge.net"
	neoforgeMaven = "https://maven.neoforged.net/releases"
)

// defaultMinecraftDir is where the official launcher keeps its data.
func defaultMinecraftDir() string {
	home, _ := os.UserHomeDir()
	switch runtime.GOOS {
	case "windows":
		if a := os.Getenv("APPDATA"); a != "" {
			return filepath.Join(a, ".minecraft")
		}
		return filepath.Join(home, "AppData", "Roaming", ".minecraft")
	case "darwin":
		return filepath.Join(home, "Library", "Application Support", "minecraft")
	}
	return filepath.Join(home, ".minecraft")
}

// appDir holds modsync's own settings and the synced instances.
func appDir() string {
	if d := os.Getenv("MODSYNC_HOME"); d != "" {
		return d
	}
	c, err := os.UserConfigDir()
	if err != nil {
		home, _ := os.UserHomeDir()
		c = filepath.Join(home, ".config")
	}
	return filepath.Join(c, "ThePsychos")
}

// VersionInfo describes one entry under .minecraft/versions.
type VersionInfo struct {
	ID            string `json:"id"`
	Minecraft     string `json:"minecraft"`
	Loader        string `json:"loader"`
	LoaderVersion string `json:"loaderVersion"`
}

type versionJSON struct {
	ID           string `json:"id"`
	InheritsFrom string `json:"inheritsFrom"`
	Libraries    []struct {
		Name string `json:"name"`
	} `json:"libraries"`
	Arguments struct {
		Game []any `json:"game"`
	} `json:"arguments"`
	MinecraftArguments string `json:"minecraftArguments"`
}

var forgeIDRe = regexp.MustCompile(`^(\d[\w.]*)-forge-?(.+)$`)

// inspectVersion works out the loader and game version from a launcher
// version JSON (the format the official launcher and all loaders use).
func inspectVersion(data []byte, id string) VersionInfo {
	v := VersionInfo{ID: id, Loader: "vanilla", Minecraft: id}
	var j versionJSON
	if json.Unmarshal(data, &j) != nil {
		return v
	}
	if j.InheritsFrom != "" {
		v.Minecraft = j.InheritsFrom
	}
	args := strings.Fields(j.MinecraftArguments)
	for _, a := range j.Arguments.Game {
		if s, ok := a.(string); ok {
			args = append(args, s)
		}
	}
	arg := func(name string) string {
		for i := 0; i+1 < len(args); i++ {
			if args[i] == name {
				return args[i+1]
			}
		}
		return ""
	}
	lib := func(prefix string) string {
		for _, l := range j.Libraries {
			if strings.HasPrefix(l.Name, prefix) {
				return strings.TrimPrefix(l.Name, prefix)
			}
		}
		return ""
	}
	if mc := arg("--fml.mcVersion"); mc != "" {
		v.Minecraft = mc
	}
	switch {
	case arg("--fml.neoForgeVersion") != "":
		v.Loader, v.LoaderVersion = "neoforge", arg("--fml.neoForgeVersion")
	case arg("--fml.forgeVersion") != "":
		v.Loader, v.LoaderVersion = "forge", arg("--fml.forgeVersion")
	case lib("org.quiltmc:quilt-loader:") != "":
		v.Loader, v.LoaderVersion = "quilt", lib("org.quiltmc:quilt-loader:")
	case lib("net.fabricmc:fabric-loader:") != "":
		v.Loader, v.LoaderVersion = "fabric", lib("net.fabricmc:fabric-loader:")
	case strings.HasPrefix(id, "neoforge-"):
		v.Loader, v.LoaderVersion = "neoforge", strings.TrimPrefix(id, "neoforge-")
	default:
		if m := forgeIDRe.FindStringSubmatch(id); m != nil {
			v.Loader, v.Minecraft, v.LoaderVersion = "forge", m[1], m[2]
		}
	}
	return v
}

func listVersions(mcDir string) []VersionInfo {
	entries, _ := os.ReadDir(filepath.Join(mcDir, "versions"))
	var out []VersionInfo
	for _, e := range entries {
		if !e.IsDir() {
			continue
		}
		data, err := os.ReadFile(filepath.Join(mcDir, "versions", e.Name(), e.Name()+".json"))
		if err != nil {
			continue
		}
		out = append(out, inspectVersion(data, e.Name()))
	}
	// Modded versions first: they are what a host almost always wants.
	sort.SliceStable(out, func(i, j int) bool {
		if (out[i].Loader == "vanilla") != (out[j].Loader == "vanilla") {
			return out[j].Loader == "vanilla"
		}
		return out[i].ID > out[j].ID
	})
	return out
}

// ---- launcher profiles ----

var profileFiles = []string{"launcher_profiles.json", "launcher_profiles_microsoft_store.json"}

// LauncherProfile is the subset of a launcher profile modsync reads.
type LauncherProfile struct {
	Name      string `json:"name"`
	GameDir   string `json:"gameDir"`
	VersionID string `json:"versionId"`
}

func readProfiles(mcDir string) []LauncherProfile {
	var out []LauncherProfile
	seen := map[string]bool{}
	for _, name := range profileFiles {
		data, err := os.ReadFile(filepath.Join(mcDir, name))
		if err != nil {
			continue
		}
		var doc struct {
			Profiles map[string]struct {
				Name          string `json:"name"`
				Type          string `json:"type"`
				GameDir       string `json:"gameDir"`
				LastVersionID string `json:"lastVersionId"`
			} `json:"profiles"`
		}
		if json.Unmarshal(data, &doc) != nil {
			continue
		}
		for key, p := range doc.Profiles {
			if strings.HasPrefix(key, "modsync-") || seen[key] {
				continue
			}
			seen[key] = true
			n := p.Name
			if n == "" {
				n = map[string]string{"latest-release": "Latest release", "latest-snapshot": "Latest snapshot"}[p.Type]
			}
			if n == "" {
				n = p.LastVersionID
			}
			dir := p.GameDir
			if dir == "" {
				dir = mcDir
			}
			out = append(out, LauncherProfile{Name: n, GameDir: dir, VersionID: p.LastVersionID})
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Name < out[j].Name })
	return out
}

// writeProfile adds or updates modsync's profile for a pack in the official
// launcher, leaving every other profile and setting untouched. With
// selectIt the profile also becomes the launcher's pre-selected one;
// without it, a profile that is already correct is not rewritten at all.
// memoryMB, when above zero, sets how much memory the game gets, unless the
// player has put their own Java arguments on the profile.
var xmxRe = regexp.MustCompile(`-Xmx\S+`)

// writeProfile adds or refreshes the pack's profile in the Minecraft
// Launcher. memoryMB is how much memory to give the game (0 leaves the
// launcher's own setting). Java arguments the player changed by hand in the
// Minecraft Launcher are kept, unless memoryChosen says the amount is the
// player's own choice in The Psychos: then just the amount in them changes.
func writeProfile(mcDir string, pack *Pack, gameDir string, memoryMB int, selectIt bool, memoryChosen ...bool) error {
	wrote := false
	for i, name := range profileFiles {
		p := filepath.Join(mcDir, name)
		doc := map[string]any{}
		data, err := os.ReadFile(p)
		switch {
		case err == nil:
			dec := json.NewDecoder(bytes.NewReader(data))
			dec.UseNumber()
			if err := dec.Decode(&doc); err != nil {
				return fmt.Errorf("%s is not valid JSON, leaving it alone: %w", name, err)
			}
		case i > 0:
			continue // only create the primary file from scratch
		}
		profiles, _ := doc["profiles"].(map[string]any)
		if profiles == nil {
			profiles = map[string]any{}
			doc["profiles"] = profiles
		}
		key := "modsync-" + pack.ID
		now := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
		prof, _ := profiles[key].(map[string]any)
		if prof == nil {
			prof = map[string]any{"created": now, "icon": "Crafting_Table", "type": "custom"}
			profiles[key] = prof
		}
		oldArgs, _ := prof["javaArgs"].(string)
		newArgs := oldArgs
		if memoryMB > 0 && (oldArgs == "" || strings.HasSuffix(oldArgs, javaTuning)) {
			newArgs = javaArgsFor(memoryMB)
		} else if memoryMB > 0 && len(memoryChosen) > 0 && memoryChosen[0] {
			amount := fmt.Sprintf("-Xmx%dM", memoryMB)
			if xmxRe.MatchString(oldArgs) {
				newArgs = xmxRe.ReplaceAllLiteralString(oldArgs, amount)
			} else {
				newArgs = amount + " " + oldArgs
			}
		}
		if !selectIt && prof["name"] == pack.Name && prof["gameDir"] == gameDir && prof["lastVersionId"] == pack.VersionID && newArgs == oldArgs {
			wrote = true
			continue
		}
		if newArgs != "" {
			prof["javaArgs"] = newArgs
		}
		prof["name"] = pack.Name
		prof["gameDir"] = gameDir
		prof["lastVersionId"] = pack.VersionID
		if selectIt || prof["lastUsed"] == nil {
			prof["lastUsed"] = now // the most recently used profile is pre-selected
		}
		out, _ := json.MarshalIndent(doc, "", "  ")
		if err := os.MkdirAll(mcDir, 0o755); err != nil {
			return err
		}
		if err := writeFileAtomic(p, out); err != nil {
			return err
		}
		wrote = true
	}
	if !wrote {
		return errors.New("could not write a launcher profile")
	}
	return nil
}

func writeFileAtomic(p string, data []byte) error {
	tmp := p + ".modsync-tmp"
	if err := os.WriteFile(tmp, data, 0o644); err != nil {
		return err
	}
	if err := os.Rename(tmp, p); err != nil {
		os.Remove(tmp)
		return err
	}
	return nil
}

// ---- loader installation ----

func httpGet(url string) (*http.Response, error) {
	req, err := http.NewRequest("GET", url, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", userAgent)
	resp, err := (&http.Client{Timeout: 10 * time.Minute}).Do(req)
	if err != nil {
		return nil, err
	}
	if resp.StatusCode != 200 {
		resp.Body.Close()
		return nil, fmt.Errorf("GET %s: %s", url, resp.Status)
	}
	return resp, nil
}

func versionInstalled(mcDir, id string) bool {
	_, err := os.Stat(filepath.Join(mcDir, "versions", id, id+".json"))
	return err == nil
}

// ensureLoader makes sure pack.VersionID exists in the official launcher.
// It may adjust pack.VersionID to the id the loader's installer really uses.
// java, when set, is used to run Forge/NeoForge installers.
func ensureLoader(mcDir string, pack *Pack, java string, log func(string)) error {
	if pack.VersionID != "" && versionInstalled(mcDir, pack.VersionID) {
		return nil
	}
	switch pack.Loader {
	case "vanilla", "":
		// The launcher downloads vanilla versions by itself.
		pack.VersionID = pack.Minecraft
		return nil
	case "fabric", "quilt":
		base, pathFmt := fabricMeta, "/v2/versions/loader/%s/%s/profile/json"
		if pack.Loader == "quilt" {
			base, pathFmt = quiltMeta, "/v3/versions/loader/%s/%s/profile/json"
		}
		log(fmt.Sprintf("Installing %s loader %s for Minecraft %s", pack.Loader, pack.LoaderVersion, pack.Minecraft))
		resp, err := httpGet(base + fmt.Sprintf(pathFmt, pack.Minecraft, pack.LoaderVersion))
		if err != nil {
			return err
		}
		defer resp.Body.Close()
		data, err := io.ReadAll(io.LimitReader(resp.Body, 8<<20))
		if err != nil {
			return err
		}
		var j struct {
			ID string `json:"id"`
		}
		if json.Unmarshal(data, &j) != nil || !isSafeName(j.ID) {
			return errors.New("loader metadata was not a valid version profile")
		}
		dir := filepath.Join(mcDir, "versions", j.ID)
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return err
		}
		pack.VersionID = j.ID
		return writeFileAtomic(filepath.Join(dir, j.ID+".json"), data)
	case "forge", "neoforge":
		return installForge(mcDir, pack, java, log)
	}
	return fmt.Errorf("unknown mod loader %q", pack.Loader)
}

func installForge(mcDir string, pack *Pack, java string, log func(string)) error {
	var url, flag string
	v := pack.LoaderVersion
	if pack.Loader == "forge" {
		full := v
		if !strings.HasPrefix(v, pack.Minecraft+"-") {
			full = pack.Minecraft + "-" + v
		}
		url = fmt.Sprintf("%s/net/minecraftforge/forge/%s/forge-%s-installer.jar", forgeMaven, full, full)
		flag = "--installClient"
	} else {
		url = fmt.Sprintf("%s/net/neoforged/neoforge/%s/neoforge-%s-installer.jar", neoforgeMaven, v, v)
		flag = "--install-client"
	}
	manual := fmt.Sprintf("Install %s %s for Minecraft %s yourself (run its installer once), then press Play again.", pack.Loader, v, pack.Minecraft)
	if java == "" {
		java = findJava(mcDir)
	}
	if java == "" {
		return errors.New("no Java found to run the " + pack.Loader + " installer. " + manual)
	}
	log(fmt.Sprintf("Downloading the %s %s installer", pack.Loader, v))
	resp, err := httpGet(url)
	if err != nil {
		return fmt.Errorf("%w. %s", err, manual)
	}
	defer resp.Body.Close()
	tmp, err := os.CreateTemp("", "modsync-installer-*.jar")
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	_, err = io.Copy(tmp, resp.Body)
	tmp.Close()
	if err != nil {
		return err
	}
	// The installers refuse to run unless the launcher has been set up.
	if _, err := os.Stat(filepath.Join(mcDir, "launcher_profiles.json")); err != nil {
		os.MkdirAll(mcDir, 0o755)
		os.WriteFile(filepath.Join(mcDir, "launcher_profiles.json"), []byte(`{"profiles":{}}`), 0o644)
	}
	before := map[string]bool{}
	for _, vi := range listVersions(mcDir) {
		before[vi.ID] = true
	}
	log("Running the installer (this can take a few minutes)")
	cmd := exec.Command(java, "-jar", tmp.Name(), flag, mcDir)
	cmd.Dir = os.TempDir()
	hideWindow(cmd)
	out, err := cmd.CombinedOutput()
	if err != nil {
		tail := string(out)
		if len(tail) > 600 {
			tail = tail[len(tail)-600:]
		}
		return fmt.Errorf("the %s installer failed: %v\n%s\n%s", pack.Loader, err, tail, manual)
	}
	if versionInstalled(mcDir, pack.VersionID) {
		return nil
	}
	// The installer may name the version differently from the host's copy.
	for _, vi := range listVersions(mcDir) {
		if !before[vi.ID] && vi.Loader == pack.Loader {
			pack.VersionID = vi.ID
			return nil
		}
	}
	for _, vi := range listVersions(mcDir) {
		if vi.Loader == pack.Loader && vi.Minecraft == pack.Minecraft && strings.HasSuffix(vi.LoaderVersion, v) {
			pack.VersionID = vi.ID
			return nil
		}
	}
	return errors.New("the installer finished but the version did not appear. " + manual)
}

// findJava looks for a Java to run loader installers with: JAVA_HOME, PATH,
// then the runtimes the official launcher downloads for the game itself.
func findJava(mcDir string) string {
	exe := "java"
	if runtime.GOOS == "windows" {
		exe = "java.exe"
	}
	if h := os.Getenv("JAVA_HOME"); h != "" {
		if p := filepath.Join(h, "bin", exe); fileExists(p) {
			return p
		}
	}
	if p, err := exec.LookPath("java"); err == nil {
		return p
	}
	roots := []string{filepath.Join(mcDir, "runtime")}
	if runtime.GOOS == "windows" {
		for _, e := range []string{"ProgramFiles(x86)", "ProgramFiles"} {
			if d := os.Getenv(e); d != "" {
				roots = append(roots, filepath.Join(d, "Minecraft Launcher", "runtime"))
			}
		}
		if l := os.Getenv("LOCALAPPDATA"); l != "" {
			roots = append(roots, filepath.Join(l, "Packages", "Microsoft.4297127D64EC6_8wekyb3d8bbwe", "LocalCache", "Local", "runtime"))
		}
	}
	var found []string
	for _, r := range roots {
		for _, pat := range []string{"*/*/*/bin/", "*/*/*/jre.bundle/Contents/Home/bin/"} {
			m, _ := filepath.Glob(filepath.Join(r, filepath.FromSlash(pat)+exe))
			found = append(found, m...)
		}
	}
	if len(found) == 0 {
		return ""
	}
	sort.Strings(found) // the newest runtime component names sort last
	return found[len(found)-1]
}

func fileExists(p string) bool {
	st, err := os.Stat(p)
	return err == nil && st.Mode().IsRegular()
}

// launchOfficialLauncher starts the Minecraft Launcher, best effort.
func launchOfficialLauncher() error {
	var cmds [][]string
	switch runtime.GOOS {
	case "windows":
		for _, e := range []string{"ProgramFiles(x86)", "ProgramFiles"} {
			if d := os.Getenv(e); d != "" {
				if p := filepath.Join(d, "Minecraft Launcher", "MinecraftLauncher.exe"); fileExists(p) {
					cmds = append(cmds, []string{p})
				}
			}
		}
		cmds = append(cmds, []string{"explorer.exe", `shell:AppsFolder\Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft`})
	case "darwin":
		cmds = append(cmds, []string{"open", "-a", "Minecraft"})
	default:
		if p, err := exec.LookPath("minecraft-launcher"); err == nil {
			cmds = append(cmds, []string{p})
		}
		if p, err := exec.LookPath("flatpak"); err == nil {
			cmds = append(cmds, []string{p, "run", "com.mojang.Minecraft"})
		}
	}
	for _, c := range cmds {
		cmd := exec.Command(c[0], c[1:]...)
		if err := cmd.Start(); err == nil {
			go cmd.Wait()
			return nil
		}
	}
	return errors.New("could not find the Minecraft Launcher")
}

// openFolder shows a folder in the system's file manager.
func openFolder(dir string) {
	var cmd *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		cmd = exec.Command("explorer.exe", dir)
	case "darwin":
		cmd = exec.Command("open", dir)
	default:
		cmd = exec.Command("xdg-open", dir)
	}
	if cmd.Start() == nil {
		go cmd.Wait()
	}
}

func openBrowser(url string) {
	var cmd *exec.Cmd
	switch runtime.GOOS {
	case "windows":
		cmd = exec.Command("rundll32", "url.dll,FileProtocolHandler", url)
	case "darwin":
		cmd = exec.Command("open", url)
	default:
		cmd = exec.Command("xdg-open", url)
	}
	if cmd.Start() == nil {
		go cmd.Wait()
	}
}
