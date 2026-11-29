package main

import (
	"archive/zip"
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"sync"
	"time"
)

// Installing and starting Minecraft without the official launcher. The game
// root uses the same layout as .minecraft (versions/, libraries/, assets/)
// so mod loader installers work against it unchanged.

// Overridable in tests.
var (
	versionManifestURL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
	javaRuntimesURL    = "https://piston-meta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json"
	assetObjectsURL    = "https://resources.download.minecraft.net"
	librariesURL       = "https://libraries.minecraft.net/"
)

type rule struct {
	Action string
	OS     *struct{ Name, Arch string }
	// Features gate optional launcher behaviour (demo mode, custom window
	// size, quick play). This launcher offers none of them.
	Features map[string]bool
}

type download struct {
	Path, URL, SHA1 string
	Size            int64
}

type library struct {
	Name      string
	URL       string // maven repository base, used by Fabric/Quilt/Forge
	SHA1      string
	Rules     []rule
	Natives   map[string]string
	Downloads *struct {
		Artifact    *download
		Classifiers map[string]*download
	}
}

type versionSpec struct {
	ID, InheritsFrom, MainClass, Type, Assets string
	MinecraftArguments                        string
	Arguments                                 *struct{ Game, JVM []json.RawMessage }
	AssetIndex                                *struct{ ID, URL, SHA1 string }
	Downloads                                 map[string]*download
	JavaVersion                               *struct{ Component string }
	Libraries                                 []library
	Logging                                   *struct {
		Client *struct {
			Argument string
			File     *struct{ ID, URL, SHA1 string }
		}
	}
}

func osName() string {
	switch runtime.GOOS {
	case "windows":
		return "windows"
	case "darwin":
		return "osx"
	}
	return "linux"
}

func rulesAllow(rules []rule) bool {
	if len(rules) == 0 {
		return true
	}
	allowed := false
	for _, r := range rules {
		match := len(r.Features) == 0
		if r.OS != nil {
			if r.OS.Name != "" && r.OS.Name != osName() {
				match = false
			}
			if r.OS.Arch != "" && (r.OS.Arch == "x86") != (runtime.GOARCH == "386") {
				match = false
			}
		}
		if match {
			allowed = r.Action == "allow"
		}
	}
	return allowed
}

// mavenPath turns "group:artifact:version[:classifier][@ext]" into the
// repository-relative path of that file.
func mavenPath(name string) (string, error) {
	ext := "jar"
	if i := strings.LastIndex(name, "@"); i >= 0 {
		name, ext = name[:i], name[i+1:]
	}
	p := strings.Split(name, ":")
	if len(p) < 3 || len(p) > 4 {
		return "", fmt.Errorf("bad library name %q", name)
	}
	file := p[1] + "-" + p[2]
	if len(p) == 4 {
		file += "-" + p[3]
	}
	rel := strings.ReplaceAll(p[0], ".", "/") + "/" + p[1] + "/" + p[2] + "/" + file + "." + ext
	if !safeRel(rel) {
		return "", fmt.Errorf("bad library name %q", name)
	}
	return rel, nil
}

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

func libKey(name string) string {
	if i := strings.LastIndex(name, "@"); i >= 0 {
		name = name[:i]
	}
	p := strings.Split(name, ":")
	if len(p) < 3 {
		return name
	}
	if len(p) > 3 {
		return p[0] + ":" + p[1] + ":" + p[3]
	}
	return p[0] + ":" + p[1]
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
	Size           int64 // when >0 and no rehash is wanted, an existing file of this size is trusted
	Exec           bool
}

// fetch downloads one file unless a good copy is already there.
func (t dlTask) fetch(rehash bool) error {
	if st, err := os.Stat(t.Dst); err == nil && st.Mode().IsRegular() {
		switch {
		case t.SHA1 == "":
			return nil
		case !rehash && t.Size > 0 && st.Size() == t.Size:
			return nil
		case sha1File(t.Dst) == t.SHA1:
			return nil
		}
	}
	if t.URL == "" {
		return fmt.Errorf("%s is missing and has no download address", filepath.Base(t.Dst))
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
			if err == nil && t.SHA1 != "" && hex.EncodeToString(h.Sum(nil)) != t.SHA1 {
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

func fetchAll(tasks []dlTask, rehash bool, pr Progress) error {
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
				err := t.fetch(rehash)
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

// ensureVanillaJSON makes sure versions/<mc>/<mc>.json exists, fetching it
// from Mojang when it does not.
func ensureVanillaJSON(root, mc string) error {
	if !isSafeName(mc) {
		return fmt.Errorf("bad Minecraft version %q", mc)
	}
	dst := filepath.Join(root, "versions", mc, mc+".json")
	if fileExists(dst) {
		return nil
	}
	var man struct {
		Versions []struct{ ID, URL, SHA1 string }
	}
	if err := fetchJSON(versionManifestURL, &man); err != nil {
		return fmt.Errorf("could not get the Minecraft version list: %w", err)
	}
	for _, v := range man.Versions {
		if v.ID == mc {
			return dlTask{URL: v.URL, Dst: dst, SHA1: v.SHA1}.fetch(true)
		}
	}
	return fmt.Errorf("Minecraft %s does not exist", mc)
}

// loadVersion reads a version and everything it inherits from, merged the
// way the official launcher merges them (child settings win).
func loadVersion(root, id string) (*versionSpec, error) {
	var chain []*versionSpec
	for cur, depth := id, 0; cur != ""; depth++ {
		if depth > 5 || !isSafeName(cur) {
			return nil, fmt.Errorf("version %s has a broken parent chain", id)
		}
		p := filepath.Join(root, "versions", cur, cur+".json")
		if !fileExists(p) {
			if err := ensureVanillaJSON(root, cur); err != nil {
				return nil, err
			}
		}
		data, err := os.ReadFile(p)
		if err != nil {
			return nil, err
		}
		var v versionSpec
		if err := json.Unmarshal(data, &v); err != nil {
			return nil, fmt.Errorf("version %s is unreadable: %w", cur, err)
		}
		chain = append(chain, &v)
		cur = v.InheritsFrom
	}
	out := chain[len(chain)-1] // the vanilla base
	for i := len(chain) - 2; i >= 0; i-- {
		c := chain[i]
		childKeys := map[string]bool{}
		for _, l := range c.Libraries {
			childKeys[libKey(l.Name)] = true
		}
		libs := append([]library{}, c.Libraries...)
		for _, l := range out.Libraries {
			if !childKeys[libKey(l.Name)] {
				libs = append(libs, l)
			}
		}
		out.Libraries = libs
		if c.MainClass != "" {
			out.MainClass = c.MainClass
		}
		if c.Type != "" {
			out.Type = c.Type
		}
		if c.MinecraftArguments != "" {
			out.MinecraftArguments = c.MinecraftArguments
		}
		if c.Arguments != nil {
			if out.Arguments == nil {
				out.Arguments = c.Arguments
			} else {
				out.Arguments.Game = append(out.Arguments.Game, c.Arguments.Game...)
				out.Arguments.JVM = append(out.Arguments.JVM, c.Arguments.JVM...)
			}
		}
		if c.JavaVersion != nil {
			out.JavaVersion = c.JavaVersion
		}
		if c.Logging != nil {
			out.Logging = c.Logging
		}
	}
	out.InheritsFrom = chain[len(chain)-1].ID // remember the vanilla base id
	out.ID = id
	return out, nil
}

// ensureJava downloads Mojang's own Java runtime for a version and returns
// the path of its java executable.
func ensureJava(root, component string, pr Progress) (string, error) {
	if component == "" {
		component = "jre-legacy"
	}
	if !isSafeName(component) {
		return "", errors.New("bad Java runtime name")
	}
	platform := map[string]string{
		"windows/amd64": "windows-x64", "windows/arm64": "windows-arm64", "windows/386": "windows-x86",
		"darwin/amd64": "mac-os", "darwin/arm64": "mac-os-arm64", "linux/amd64": "linux", "linux/386": "linux-i386",
	}[runtime.GOOS+"/"+runtime.GOARCH]
	dir := filepath.Join(root, "runtime", component)
	exe := filepath.Join(dir, "bin", "java")
	switch runtime.GOOS {
	case "windows":
		exe = filepath.Join(dir, "bin", "javaw.exe")
	case "darwin":
		exe = filepath.Join(dir, "jre.bundle", "Contents", "Home", "bin", "java")
	}
	var all map[string]map[string][]struct {
		Manifest struct{ URL, SHA1 string }
	}
	entries := all[platform][component] // empty until the list is fetched
	if platform != "" {
		if err := fetchJSON(javaRuntimesURL, &all); err != nil {
			if fileExists(exe) && fileExists(filepath.Join(dir, ".complete")) {
				return exe, nil // offline, but already installed
			}
			return "", fmt.Errorf("could not get the Java runtime list: %w", err)
		}
		entries = all[platform][component]
	}
	if len(entries) == 0 {
		if sys := findJava(root); sys != "" {
			return sys, nil
		}
		return "", fmt.Errorf("Mojang has no Java (%s) for this kind of computer, and none is installed", component)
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
			Downloads  struct{ Raw *download }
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
			tasks = append(tasks, dlTask{URL: f.Downloads.Raw.URL, Dst: dst, SHA1: f.Downloads.Raw.SHA1, Size: f.Downloads.Raw.Size, Exec: f.Executable})
		}
	}
	if err := fetchAll(tasks, false, pr); err != nil {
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

// launchPlan is everything needed to start an installed version.
type launchPlan struct {
	Java       string
	Spec       *versionSpec
	Classpath  []string
	Natives    string
	LogConfig  string
	GameAssets string
}

// prepareGame downloads whatever is missing for version id (game, libraries,
// assets, Java) and returns how to start it.
func prepareGame(root, id string, pr Progress) (*launchPlan, error) {
	spec, err := loadVersion(root, id)
	if err != nil {
		return nil, err
	}
	plan := &launchPlan{Spec: spec, Natives: filepath.Join(root, "versions", id, "natives")}
	component := ""
	if spec.JavaVersion != nil {
		component = spec.JavaVersion.Component
	}
	if plan.Java, err = ensureJava(root, component, pr); err != nil {
		return nil, err
	}

	// Libraries.
	var tasks []dlTask
	var nativeJars []string
	libDir := filepath.Join(root, "libraries")
	for _, l := range spec.Libraries {
		if !rulesAllow(l.Rules) {
			continue
		}
		var art *download
		if l.Downloads != nil {
			art = l.Downloads.Artifact
		}
		switch {
		case art != nil:
			rel := art.Path
			if rel == "" {
				if rel, err = mavenPath(l.Name); err != nil {
					return nil, err
				}
			}
			if !safeRel(rel) {
				return nil, fmt.Errorf("library %s has a bad path", l.Name)
			}
			dst := filepath.Join(libDir, filepath.FromSlash(rel))
			tasks = append(tasks, dlTask{URL: art.URL, Dst: dst, SHA1: art.SHA1})
			plan.Classpath = append(plan.Classpath, dst)
		case l.Downloads == nil || len(l.Natives) == 0:
			// Maven-style entry: name plus (optionally) a repository.
			rel, err := mavenPath(l.Name)
			if err != nil {
				return nil, err
			}
			base := l.URL
			if base == "" {
				base = librariesURL
			}
			if !strings.HasSuffix(base, "/") {
				base += "/"
			}
			dst := filepath.Join(libDir, filepath.FromSlash(rel))
			tasks = append(tasks, dlTask{URL: base + rel, Dst: dst, SHA1: l.SHA1})
			plan.Classpath = append(plan.Classpath, dst)
		}
		// Old-style natives: a separate jar per OS that must be unpacked.
		if cls := l.Natives[osName()]; cls != "" && l.Downloads != nil {
			bits := "64"
			if runtime.GOARCH == "386" {
				bits = "32"
			}
			if n := l.Downloads.Classifiers[strings.ReplaceAll(cls, "${arch}", bits)]; n != nil && safeRel(n.Path) {
				dst := filepath.Join(libDir, filepath.FromSlash(n.Path))
				tasks = append(tasks, dlTask{URL: n.URL, Dst: dst, SHA1: n.SHA1})
				nativeJars = append(nativeJars, dst)
			}
		}
	}

	// The game itself. Like the official launcher, a modded version gets
	// its own copy named after it (Forge relies on that file name).
	client := spec.Downloads["client"]
	if client == nil {
		return nil, fmt.Errorf("version %s has no game download", id)
	}
	baseJar := filepath.Join(root, "versions", spec.InheritsFrom, spec.InheritsFrom+".jar")
	tasks = append(tasks, dlTask{URL: client.URL, Dst: baseJar, SHA1: client.SHA1})

	if lc := spec.Logging; lc != nil && lc.Client != nil && lc.Client.File != nil && isSafeName(lc.Client.File.ID) {
		plan.LogConfig = filepath.Join(root, "assets", "log_configs", lc.Client.File.ID)
		tasks = append(tasks, dlTask{URL: lc.Client.File.URL, Dst: plan.LogConfig, SHA1: lc.Client.File.SHA1})
	}
	pr.log("Checking game files for %s", id)
	if err := fetchAll(tasks, true, pr); err != nil {
		return nil, fmt.Errorf("game download failed: %w", err)
	}
	jar := filepath.Join(root, "versions", id, id+".jar")
	if jar != baseJar {
		if a, _ := os.Stat(jar); a == nil || a.Size() != client.Size {
			if err := copyFile(baseJar, jar); err != nil {
				return nil, err
			}
		}
	}
	plan.Classpath = append(plan.Classpath, jar)

	os.RemoveAll(plan.Natives)
	os.MkdirAll(plan.Natives, 0o755)
	for _, nj := range nativeJars {
		if err := unzipNatives(nj, plan.Natives); err != nil {
			return nil, err
		}
	}

	// Assets (sounds, textures, languages).
	if spec.AssetIndex == nil || !isSafeName(spec.AssetIndex.ID) {
		return nil, fmt.Errorf("version %s has no asset index", id)
	}
	idxPath := filepath.Join(root, "assets", "indexes", spec.AssetIndex.ID+".json")
	if err := (dlTask{URL: spec.AssetIndex.URL, Dst: idxPath, SHA1: spec.AssetIndex.SHA1}).fetch(true); err != nil {
		return nil, err
	}
	var idx struct {
		Objects map[string]struct {
			Hash string
			Size int64
		}
		Virtual        bool
		MapToResources bool `json:"map_to_resources"`
	}
	data, err := os.ReadFile(idxPath)
	if err != nil || json.Unmarshal(data, &idx) != nil {
		return nil, errors.New("asset index is unreadable")
	}
	hashRe := regexp.MustCompile(`^[0-9a-f]{40}$`)
	tasks = tasks[:0]
	seen := map[string]bool{}
	for _, o := range idx.Objects {
		if !hashRe.MatchString(o.Hash) {
			return nil, errors.New("asset index contains a bad entry")
		}
		if seen[o.Hash] {
			continue
		}
		seen[o.Hash] = true
		tasks = append(tasks, dlTask{URL: assetObjectsURL + "/" + o.Hash[:2] + "/" + o.Hash,
			Dst: filepath.Join(root, "assets", "objects", o.Hash[:2], o.Hash), SHA1: o.Hash, Size: o.Size})
	}
	pr.log("Checking %d game assets", len(tasks))
	if err := fetchAll(tasks, false, pr); err != nil {
		return nil, fmt.Errorf("asset download failed: %w", err)
	}
	plan.GameAssets = filepath.Join(root, "assets")
	if idx.Virtual || idx.MapToResources {
		// Very old versions read assets by their plain file names.
		plan.GameAssets = filepath.Join(root, "assets", "virtual", spec.AssetIndex.ID)
		for name, o := range idx.Objects {
			dst := filepath.Join(plan.GameAssets, filepath.FromSlash(name))
			if !safeRel(name) || fileExists(dst) {
				continue
			}
			os.MkdirAll(filepath.Dir(dst), 0o755)
			copyFile(filepath.Join(root, "assets", "objects", o.Hash[:2], o.Hash), dst)
		}
	}
	return plan, nil
}

func unzipNatives(jar, dst string) error {
	zr, err := zip.OpenReader(jar)
	if err != nil {
		return err
	}
	defer zr.Close()
	for _, f := range zr.File {
		name := filepath.Base(f.Name) // natives are flat; never trust archive paths
		if f.FileInfo().IsDir() || strings.HasPrefix(f.Name, "META-INF/") || name == "." || name == ".." {
			continue
		}
		in, err := f.Open()
		if err != nil {
			return err
		}
		out, err := os.Create(filepath.Join(dst, name))
		if err == nil {
			_, err = io.Copy(out, io.LimitReader(in, 256<<20))
			out.Close()
		}
		in.Close()
		if err != nil {
			return err
		}
	}
	return nil
}

// expandArgs flattens a modern argument list, dropping entries whose rules
// do not apply here.
func expandArgs(raw []json.RawMessage) []string {
	var out []string
	for _, r := range raw {
		var s string
		if json.Unmarshal(r, &s) == nil {
			out = append(out, s)
			continue
		}
		var cond struct {
			Rules []rule
			Value json.RawMessage
		}
		if json.Unmarshal(r, &cond) != nil || !rulesAllow(cond.Rules) {
			continue
		}
		var many []string
		if json.Unmarshal(cond.Value, &s) == nil {
			out = append(out, s)
		} else if json.Unmarshal(cond.Value, &many) == nil {
			out = append(out, many...)
		}
	}
	return out
}

// Player is who the game runs as.
type Player struct {
	Name, UUID, Token string
}

// gameCommand builds the full java command line for a prepared version.
func gameCommand(root, instance string, plan *launchPlan, who Player, memoryMB int) []string {
	spec := plan.Spec
	sep := string(os.PathListSeparator)
	vars := map[string]string{
		"auth_player_name": who.Name, "auth_uuid": who.UUID, "auth_access_token": who.Token, "auth_session": who.Token,
		"auth_xuid": "", "clientid": "", "user_type": "msa", "user_properties": "{}",
		"version_name": spec.ID, "version_type": spec.Type, "game_directory": instance,
		"assets_root": filepath.Join(root, "assets"), "game_assets": plan.GameAssets, "assets_index_name": spec.AssetIndex.ID,
		"natives_directory": plan.Natives, "library_directory": filepath.Join(root, "libraries"),
		"classpath": strings.Join(plan.Classpath, sep), "classpath_separator": sep,
		"launcher_name": "ThePsychos", "launcher_version": version,
	}
	sub := func(s string) string {
		for k, v := range vars {
			s = strings.ReplaceAll(s, "${"+k+"}", v)
		}
		return s
	}
	var jvm, game []string
	if spec.Arguments != nil && len(spec.Arguments.JVM) > 0 {
		jvm = expandArgs(spec.Arguments.JVM)
	} else {
		jvm = []string{"-Djava.library.path=${natives_directory}", "-cp", "${classpath}"}
		if runtime.GOOS == "darwin" {
			jvm = append([]string{"-XstartOnFirstThread"}, jvm...)
		}
	}
	if spec.Arguments != nil {
		game = expandArgs(spec.Arguments.Game)
	}
	if spec.MinecraftArguments != "" && len(game) == 0 {
		game = strings.Fields(spec.MinecraftArguments)
	}
	args := []string{fmt.Sprintf("-Xmx%dM", memoryMB), "-Xms512M"}
	if plan.LogConfig != "" {
		args = append(args, strings.ReplaceAll(spec.Logging.Client.Argument, "${path}", plan.LogConfig))
	}
	for _, a := range jvm {
		args = append(args, sub(a))
	}
	args = append(args, spec.MainClass)
	for _, a := range game {
		args = append(args, sub(a))
	}
	return append([]string{plan.Java}, args...)
}

// startGame runs the game and returns once it has stayed up for a few
// seconds; exited is closed when the game ends.
func startGame(cmdline []string, instance string) (cmd *exec.Cmd, exited chan struct{}, err error) {
	if err := os.MkdirAll(filepath.Join(instance, "logs"), 0o755); err != nil {
		return nil, nil, err
	}
	logPath := filepath.Join(instance, "logs", "launcher-output.log")
	logFile, err := os.Create(logPath)
	if err != nil {
		return nil, nil, err
	}
	cmd = exec.Command(cmdline[0], cmdline[1:]...)
	cmd.Dir = instance
	cmd.Stdout, cmd.Stderr = logFile, logFile
	if err := cmd.Start(); err != nil {
		logFile.Close()
		return nil, nil, fmt.Errorf("could not start Java: %w", err)
	}
	exited = make(chan struct{})
	var waitErr error
	go func() {
		waitErr = cmd.Wait()
		logFile.Close()
		close(exited)
	}()
	select {
	case <-exited:
		if waitErr != nil {
			return cmd, exited, fmt.Errorf("Minecraft closed right after starting (%v). Last output:\n%s\nFull log: %s", waitErr, tailFile(logPath, 1500), logPath)
		}
	case <-time.After(12 * time.Second):
	}
	return cmd, exited, nil
}

func tailFile(p string, n int) string {
	data, _ := os.ReadFile(p)
	if len(data) > n {
		data = data[len(data)-n:]
	}
	return strings.TrimSpace(string(data))
}
