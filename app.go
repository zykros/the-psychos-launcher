package main

import (
	"context"
	"crypto/rand"
	"crypto/subtle"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

//go:embed ui.html
var uiHTML []byte

// JoinedPack is a pack this computer follows.
type JoinedPack struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	URL       string `json:"url"`
	Minecraft string `json:"minecraft"`
	Loader    string `json:"loader"`
	Mods      int    `json:"mods"`
	LastSync  string `json:"lastSync,omitempty"`
}

type settings struct {
	MinecraftDir string `json:"minecraftDir"`
	MSClientID   string `json:"msClientId,omitempty"` // overrides the built-in Microsoft app ID
	MemoryMB     int    `json:"memoryMB,omitempty"`
	// UseInstalledLauncher opts out of the private Minecraft Launcher copy
	// on Windows and uses the one the player installed instead.
	UseInstalledLauncher bool         `json:"useInstalledLauncher,omitempty"`
	Host                 HostConfig   `json:"host"`
	Packs                []JoinedPack `json:"packs"`
}

type job struct {
	Title   string   `json:"title"`
	Running bool     `json:"running"`
	Log     []string `json:"log"`
	Done    int      `json:"done"`
	Total   int      `json:"total"`
	Error   string   `json:"error"`
	Note    string   `json:"note"`
}

// App is the state behind the local UI and the CLI.
type App struct {
	mu      sync.Mutex
	dir     string
	set     settings
	scanner *Scanner
	job     job
	share   *http.Server
	sharing *HostConfig

	login       *loginState
	loginCancel context.CancelFunc
	gameRunning bool
}

// loginState is a Microsoft sign-in in progress (or its failure).
type loginState struct {
	UserCode string `json:"userCode"`
	URL      string `json:"url"`
	Pending  bool   `json:"pending"`
	Error    string `json:"error"`
}

// clientID is the Microsoft app ID to sign in with. Having one switches the
// launcher to standalone mode: it signs in and starts Minecraft itself
// instead of handing over to the official launcher.
func (a *App) clientID() string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if id := strings.TrimSpace(a.set.MSClientID); id != "" {
		return id
	}
	return msClientID
}

// portable reports whether Play uses this app's private copy of the
// Minecraft Launcher (Windows, hand-off mode) rather than an installed one.
func (a *App) portable() bool {
	if !portableSupported || a.clientID() != "" {
		return false
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	return !a.set.UseInstalledLauncher
}

func (a *App) portableDir() string { return filepath.Join(a.dir, "minecraft-launcher") }

// gameRoot is where standalone mode keeps the game, libraries and Java.
func (a *App) gameRoot() string { return filepath.Join(a.dir, "game") }

func (a *App) memoryMB() int {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.set.MemoryMB >= 1024 {
		return a.set.MemoryMB
	}
	return 4096
}

func (a *App) startLogin() error {
	id := a.clientID()
	if id == "" {
		return errors.New("this build has no Microsoft app ID, so it cannot sign in")
	}
	a.mu.Lock()
	if a.login != nil && a.login.Pending {
		a.mu.Unlock()
		return nil
	}
	a.mu.Unlock()
	ctx, cancel := context.WithTimeout(context.Background(), 16*time.Minute)
	d, err := startDeviceLogin(ctx, id)
	if err != nil {
		cancel()
		return err
	}
	st := &loginState{UserCode: d.UserCode, URL: d.URL, Pending: true}
	a.mu.Lock()
	a.login, a.loginCancel = st, cancel
	a.mu.Unlock()
	go func() {
		defer cancel()
		var acc *Account
		ms, err := waitDeviceLogin(ctx, id, d)
		if err == nil {
			acc, err = minecraftLogin(ctx, ms)
		}
		if err == nil {
			err = saveAccount(a.dir, acc)
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		if a.login != st {
			return // cancelled or superseded
		}
		if err != nil {
			st.Pending, st.Error = false, err.Error()
			return
		}
		a.login = nil
	}()
	return nil
}

func (a *App) logout() {
	a.mu.Lock()
	if a.loginCancel != nil {
		a.loginCancel()
	}
	a.login = nil
	a.mu.Unlock()
	os.Remove(accountPath(a.dir))
}

func newApp() *App {
	a := &App{dir: appDir(), scanner: NewScanner()}
	if data, err := os.ReadFile(filepath.Join(a.dir, "settings.json")); err == nil {
		json.Unmarshal(data, &a.set)
	}
	if a.set.MinecraftDir == "" {
		a.set.MinecraftDir = defaultMinecraftDir()
	}
	return a
}

func (a *App) save() error {
	if err := os.MkdirAll(a.dir, 0o755); err != nil {
		return err
	}
	data, _ := json.MarshalIndent(a.set, "", " ")
	return writeFileAtomic(filepath.Join(a.dir, "settings.json"), data)
}

func (a *App) instanceDir(id string) string { return filepath.Join(a.dir, "instances", id) }

// join fetches a pack and remembers it.
func (a *App) join(rawURL string) (*JoinedPack, error) {
	pack, _, err := fetchPack(rawURL)
	if err != nil {
		return nil, err
	}
	manifest, _, _ := normalizePackURL(rawURL)
	a.mu.Lock()
	defer a.mu.Unlock()
	jp := a.remember(pack, manifest)
	return jp, a.save()
}

func (a *App) remember(pack *Pack, manifest string) *JoinedPack {
	for i := range a.set.Packs {
		if a.set.Packs[i].ID == pack.ID {
			p := &a.set.Packs[i]
			p.Name, p.URL, p.Minecraft, p.Loader, p.Mods = pack.Name, manifest, pack.Minecraft, pack.Loader, countMods(pack)
			return p
		}
	}
	a.set.Packs = append(a.set.Packs, JoinedPack{ID: pack.ID, Name: pack.Name, URL: manifest,
		Minecraft: pack.Minecraft, Loader: pack.Loader, Mods: countMods(pack)})
	return &a.set.Packs[len(a.set.Packs)-1]
}

func countMods(p *Pack) int {
	n := 0
	for _, f := range p.Files {
		if strings.HasPrefix(f.Path, "mods/") {
			n++
		}
	}
	return n
}

// syncPack brings one joined pack fully up to date: files, mod loader and
// launcher profile.
func (a *App) syncPack(id string, selectIt bool, pr Progress) (*Pack, error) {
	a.mu.Lock()
	var url string
	for _, p := range a.set.Packs {
		if p.ID == id {
			url = p.URL
		}
	}
	mcDir := a.set.MinecraftDir
	a.mu.Unlock()
	standalone := a.clientID() != ""
	if a.portable() {
		mcDir = portableData(a.portableDir())
	}
	if url == "" {
		return nil, errors.New("unknown pack")
	}
	pr.log("Checking %s", url)
	pack, base, err := fetchPack(url)
	if err != nil {
		return nil, err
	}
	if pack.ID != id {
		return nil, errors.New("that address now serves a different pack; remove it and add it again if you trust it")
	}
	dir := a.instanceDir(pack.ID)
	res, err := syncInstance(pack, base, dir, pr)
	if err != nil {
		return nil, err
	}
	pr.log("Mods in sync: %d downloaded, %d removed, %d already up to date", res.Downloaded, res.Removed, res.Unchanged)
	root, java := mcDir, ""
	if standalone {
		root = a.gameRoot()
	}
	// Forge-style installers need Java. Use one that is already around, or
	// download Mojang's own runtime for this game version.
	if (pack.Loader == "forge" || pack.Loader == "neoforge") && !versionInstalled(root, pack.VersionID) {
		if !standalone {
			java = findJava(mcDir)
		}
		if java == "" {
			spec, err := loadVersion(a.gameRoot(), pack.Minecraft)
			if err != nil {
				return nil, err
			}
			component := ""
			if spec.JavaVersion != nil {
				component = spec.JavaVersion.Component
			}
			if java, err = ensureJava(a.gameRoot(), component, pr); err != nil {
				return nil, err
			}
		}
	}
	if err := ensureLoader(root, pack, java, func(s string) { pr.log("%s", s) }); err != nil {
		return nil, err
	}
	if !standalone {
		if err := writeProfile(mcDir, pack, dir, selectIt); err != nil {
			return nil, err
		}
	}
	a.mu.Lock()
	jp := a.remember(pack, url)
	jp.LastSync = time.Now().Format(time.RFC3339)
	a.save()
	a.mu.Unlock()
	return pack, nil
}

// play syncs a joined pack and (optionally) opens the Minecraft Launcher.
func (a *App) play(id string, launch bool, pr Progress) (string, error) {
	if clientID := a.clientID(); clientID != "" {
		return a.playStandalone(id, clientID, launch, pr)
	}
	pack, err := a.syncPack(id, true, pr)
	if err != nil {
		return "", err
	}
	if a.portable() {
		if !launch {
			return "Synced.", nil
		}
		dir := a.portableDir()
		firstTime := !fileExists(portableExe(dir))
		if _, err := ensurePortableLauncher(dir, pr); err != nil {
			return "", err
		}
		if err := startPortableLauncher(dir); err != nil {
			return "", fmt.Errorf("could not open the Minecraft Launcher: %w", err)
		}
		pr.log("Opened the Minecraft Launcher")
		if firstTime {
			return "The Minecraft Launcher is opening. It sets itself up the first time; sign in with Microsoft there, then press Play.", nil
		}
		return "The Minecraft Launcher is opening. Press Play there.", nil
	}
	note := fmt.Sprintf("Ready. In the Minecraft Launcher pick the profile “%s” and press Play.", pack.Name)
	if launch {
		if err := launchOfficialLauncher(); err != nil {
			note = fmt.Sprintf("Synced. Open the Minecraft Launcher yourself, pick the profile “%s” and press Play.", pack.Name)
		} else {
			pr.log("Opened the Minecraft Launcher")
		}
	}
	return note, nil
}

// playStandalone syncs a pack, downloads the game if needed and starts
// Minecraft directly as the signed-in player.
func (a *App) playStandalone(id, clientID string, launch bool, pr Progress) (string, error) {
	var acc *Account
	if launch {
		a.mu.Lock()
		running := a.gameRunning
		a.mu.Unlock()
		if running {
			return "", errors.New("Minecraft is already running")
		}
		ctx, cancel := context.WithTimeout(context.Background(), 2*time.Minute)
		defer cancel()
		var err error
		if acc, err = freshAccount(ctx, a.dir, clientID); err != nil {
			if errors.Is(err, errSignInAgain) {
				os.Remove(accountPath(a.dir))
			}
			return "", err
		}
	}
	pack, err := a.syncPack(id, true, pr)
	if err != nil {
		return "", err
	}
	if !launch {
		return "Synced.", nil
	}
	root, dir := a.gameRoot(), a.instanceDir(pack.ID)
	plan, err := prepareGame(root, pack.VersionID, pr)
	if err != nil {
		return "", err
	}
	pr.log("Starting Minecraft %s as %s", pack.VersionID, acc.Name)
	cmdline := gameCommand(root, dir, plan, Player{Name: acc.Name, UUID: acc.UUID, Token: acc.AccessToken}, a.memoryMB())
	_, exited, err := startGame(cmdline, dir)
	if err != nil {
		return "", err
	}
	a.mu.Lock()
	a.gameRunning = true
	a.mu.Unlock()
	go func() {
		<-exited
		a.mu.Lock()
		a.gameRunning = false
		a.mu.Unlock()
	}()
	return "Minecraft is starting. Have fun, " + acc.Name + ".", nil
}

// autoSync brings every joined pack up to date, as done when the app opens.
// A host that is not sharing right now is reported, not treated as a failure.
func (a *App) autoSync(pr Progress) (string, error) {
	a.mu.Lock()
	packs := append([]JoinedPack{}, a.set.Packs...)
	a.mu.Unlock()
	var offline, failed []string
	synced := 0
	for _, p := range packs {
		pr.log("== %s ==", p.Name)
		_, err := a.syncPack(p.ID, false, pr)
		switch {
		case err == nil:
			synced++
		case errors.Is(err, errUnreachable):
			pr.log("Host is offline. Keeping the mods from the last sync.")
			offline = append(offline, p.Name)
		default:
			pr.log("Failed: %v", err)
			failed = append(failed, p.Name+": "+err.Error())
		}
	}
	if len(failed) > 0 {
		return "", errors.New(strings.Join(failed, "\n"))
	}
	note := "Everything is up to date."
	if len(offline) > 0 {
		note = fmt.Sprintf("Host offline for %s. Using the mods from the last sync.", strings.Join(offline, ", "))
		if synced > 0 {
			note = fmt.Sprintf("%d up to date. %s", synced, note)
		}
	}
	return note, nil
}

func (a *App) startShare(c HostConfig) error {
	if err := c.normalize(); err != nil {
		return err
	}
	a.stopShare()
	ln, err := net.Listen("tcp", fmt.Sprintf(":%d", c.Port))
	if err != nil {
		return fmt.Errorf("could not open port %d: %w", c.Port, err)
	}
	srv := &http.Server{Handler: shareHandler(c, a.scanner), ReadHeaderTimeout: 15 * time.Second}
	go srv.Serve(ln)
	a.mu.Lock()
	a.share, a.sharing, a.set.Host = srv, &c, c
	a.save()
	a.mu.Unlock()
	return nil
}

func (a *App) stopShare() {
	a.mu.Lock()
	srv := a.share
	a.share, a.sharing = nil, nil
	a.mu.Unlock()
	if srv != nil {
		ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		defer cancel()
		srv.Shutdown(ctx)
	}
}

// ---- local UI ----

func (a *App) startJob(title string, fn func(Progress) (string, error)) error {
	a.mu.Lock()
	if a.job.Running {
		a.mu.Unlock()
		return errors.New("something is already running")
	}
	a.job = job{Title: title, Running: true, Log: []string{}}
	a.mu.Unlock()
	pr := Progress{
		Log: func(s string) {
			a.mu.Lock()
			a.job.Log = append(a.job.Log, s)
			if len(a.job.Log) > 400 {
				a.job.Log = a.job.Log[len(a.job.Log)-400:]
			}
			a.mu.Unlock()
		},
		Step: func(d, t int) { a.mu.Lock(); a.job.Done, a.job.Total = d, t; a.mu.Unlock() },
	}
	go func() {
		note, err := fn(pr)
		a.mu.Lock()
		a.job.Running, a.job.Note = false, note
		if err != nil {
			a.job.Error = err.Error()
		}
		a.mu.Unlock()
	}()
	return nil
}

func (a *App) state() map[string]any {
	a.mu.Lock()
	defer a.mu.Unlock()
	mc := a.set.MinecraftDir
	host := a.set.Host
	if host.GameDir == "" {
		host.GameDir = mc
	}
	if host.Port == 0 {
		host.Port = 25580
	}
	urls := []string{}
	if a.sharing != nil {
		for _, ip := range lanAddresses() {
			urls = append(urls, fmt.Sprintf("http://%s:%d", ip, a.sharing.Port))
		}
	}
	packs := append([]JoinedPack{}, a.set.Packs...)
	sort.Slice(packs, func(i, j int) bool { return packs[i].Name < packs[j].Name })
	j := a.job
	j.Log = append([]string{}, j.Log...)
	_, mcErr := os.Stat(mc)
	standalone := strings.TrimSpace(a.set.MSClientID) != "" || msClientID != ""
	var account any
	if acc := loadAccount(a.dir); acc != nil && standalone {
		account = map[string]string{"name": acc.Name}
	}
	var login any
	if a.login != nil {
		login = *a.login
	}
	memory := a.set.MemoryMB
	if memory < 1024 {
		memory = 4096
	}
	return map[string]any{
		"standalone": standalone, "account": account, "login": login, "gameRunning": a.gameRunning,
		"portableAvailable": portableSupported && !standalone, "portable": portableSupported && !standalone && !a.set.UseInstalledLauncher,
		"useInstalledLauncher": a.set.UseInstalledLauncher,
		"memoryMB":             memory, "msClientId": a.set.MSClientID, "builtInClientId": msClientID != "",
		"version": version, "appName": appName, "minecraftDir": mc, "minecraftDirFound": mcErr == nil,
		"versions": append([]VersionInfo{}, listVersions(mc)...), "profiles": append([]LauncherProfile{}, readProfiles(mc)...),
		"host": host, "sharing": a.sharing != nil, "shareURLs": urls,
		"packs": packs, "job": j,
	}
}

func (a *App) uiHandler(token string) http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		w.Write(uiHTML)
	})
	api := func(path string, fn func(body map[string]any) (any, error)) {
		mux.HandleFunc("/api/"+path, func(w http.ResponseWriter, r *http.Request) {
			if subtle.ConstantTimeCompare([]byte(r.Header.Get("X-Token")), []byte(token)) != 1 {
				http.Error(w, "forbidden", 403)
				return
			}
			body := map[string]any{}
			if r.Method == "POST" {
				json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20)).Decode(&body)
			}
			out, err := fn(body)
			w.Header().Set("Content-Type", "application/json")
			if err != nil {
				w.WriteHeader(400)
				out = map[string]string{"error": err.Error()}
			}
			if out == nil {
				out = map[string]bool{"ok": true}
			}
			json.NewEncoder(w).Encode(out)
		})
	}
	str := func(b map[string]any, k string) string { s, _ := b[k].(string); return s }
	hostCfg := func(b map[string]any) (HostConfig, error) {
		var c HostConfig
		raw, _ := json.Marshal(b["host"])
		if err := json.Unmarshal(raw, &c); err != nil {
			return c, errors.New("bad request")
		}
		a.mu.Lock()
		c.ID = a.set.Host.ID // the id is stable so friends keep following the same pack
		a.mu.Unlock()
		err := c.normalize()
		if err == nil {
			a.mu.Lock()
			a.set.Host = c
			a.save()
			a.mu.Unlock()
		}
		return c, err
	}
	api("state", func(map[string]any) (any, error) { return a.state(), nil })
	api("minecraft-dir", func(b map[string]any) (any, error) {
		d := strings.TrimSpace(str(b, "dir"))
		if st, err := os.Stat(d); err != nil || !st.IsDir() {
			return nil, errors.New("that folder does not exist")
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		a.set.MinecraftDir = d
		return nil, a.save()
	})
	api("login", func(map[string]any) (any, error) { return nil, a.startLogin() })
	api("logout", func(map[string]any) (any, error) { a.logout(); return nil, nil })
	api("settings", func(b map[string]any) (any, error) {
		id := strings.TrimSpace(str(b, "msClientId"))
		if id != "" && !isSafeName(id) {
			return nil, errors.New("that does not look like a Microsoft app ID")
		}
		mem, _ := b["memoryMB"].(float64)
		if mem < 1024 || mem > 65536 {
			return nil, errors.New("memory must be between 1024 and 65536 MB")
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		a.set.MSClientID, a.set.MemoryMB = id, int(mem)
		a.set.UseInstalledLauncher, _ = b["useInstalledLauncher"].(bool)
		return nil, a.save()
	})
	api("join", func(b map[string]any) (any, error) { return a.join(str(b, "url")) })
	api("remove", func(b map[string]any) (any, error) {
		a.mu.Lock()
		defer a.mu.Unlock()
		keep := a.set.Packs[:0]
		for _, p := range a.set.Packs {
			if p.ID != str(b, "id") {
				keep = append(keep, p)
			}
		}
		a.set.Packs = keep
		return nil, a.save()
	})
	api("play", func(b map[string]any) (any, error) {
		id := str(b, "id")
		launch, _ := b["launch"].(bool)
		return nil, a.startJob("Syncing", func(pr Progress) (string, error) { return a.play(id, launch, pr) })
	})
	api("host/preview", func(b map[string]any) (any, error) {
		c, err := hostCfg(b)
		if err != nil {
			return nil, err
		}
		pack, err := buildPack(&c, a.scanner)
		if err != nil {
			return nil, err
		}
		var size int64
		cdn := 0
		for _, f := range pack.Files {
			size += f.Size
			if f.URL != "" {
				cdn++
			}
		}
		return map[string]any{"files": len(pack.Files), "mods": countMods(pack), "bytes": size, "onModrinth": cdn}, nil
	})
	api("host/share", func(b map[string]any) (any, error) {
		c, err := hostCfg(b)
		if err != nil {
			return nil, err
		}
		return nil, a.startShare(c)
	})
	api("host/stop", func(map[string]any) (any, error) { a.stopShare(); return nil, nil })
	api("host/export", func(b map[string]any) (any, error) {
		c, err := hostCfg(b)
		if err != nil {
			return nil, err
		}
		out := strings.TrimSpace(str(b, "dir"))
		if out == "" {
			return nil, errors.New("choose a folder to export into")
		}
		pack, copied, err := exportPack(&c, a.scanner, out, false)
		if err != nil {
			return nil, err
		}
		return map[string]any{"dir": out, "files": len(pack.Files), "copied": copied}, nil
	})
	// Reject requests that did not come to our own loopback address, which
	// blocks DNS-rebinding pages from talking to the local API.
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		h, _, _ := net.SplitHostPort(r.Host)
		if h != "127.0.0.1" && h != "localhost" {
			http.Error(w, "forbidden", 403)
			return
		}
		mux.ServeHTTP(w, r)
	})
}

func (a *App) runUI(open bool) error {
	b := make([]byte, 16)
	rand.Read(b)
	token := hex.EncodeToString(b)
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return err
	}
	url := fmt.Sprintf("http://%s/#%s", ln.Addr(), token)
	fmt.Println(appName + " is running. If your browser did not open, go to:")
	fmt.Println("  " + url)
	fmt.Println("Keep this window open while you use it; close it to quit.")
	if len(a.set.Packs) > 0 {
		a.startJob("Syncing", a.autoSync)
	}
	if open {
		openBrowser(url)
	}
	return http.Serve(ln, a.uiHandler(token))
}
