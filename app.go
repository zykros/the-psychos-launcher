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
	"io"
	"net"
	"net/http"
	neturl "net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

//go:embed ui.html
var uiHTML []byte

// The same icon the .exe carries, served so the app window shows it too.
//
//go:embed icon.ico
var iconICO []byte

// JoinedPack is a pack this computer follows.
type JoinedPack struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	URL       string `json:"url"`
	Minecraft string `json:"minecraft"`
	Loader    string `json:"loader"`
	Mods      int    `json:"mods"`
	LastSync  string `json:"lastSync,omitempty"`
	// What the player typed when joining: the host's address, and where the
	// host's Minecraft server is (address and server port), if anywhere.
	Host       string `json:"host,omitempty"`
	ServerAddr string `json:"serverAddr,omitempty"`
	// ServerMain is the server address the host's launcher last sent (its
	// public IP and port); the Play tab asks it for the server's status.
	ServerMain string `json:"serverMain,omitempty"`
}

type settings struct {
	MinecraftDir string `json:"minecraftDir"`
	// ShareOnStart remembers that the host was sharing, so sharing comes
	// back by itself after the launcher restarts (for an update, say).
	ShareOnStart bool       `json:"shareOnStart,omitempty"`
	Host         HostConfig `json:"host"`
	// Minecraft server run by the host.
	ServerEULA     bool `json:"serverEula,omitempty"`     // the host agreed to the Minecraft EULA
	ServerMemoryMB int  `json:"serverMemoryMB,omitempty"` // 0 = choose from the computer's RAM
	// Webhooks are the Discord channels the server's news is sent to, by
	// kind (see discordKinds). They are secrets: a webhook address lets
	// anyone post to its channel.
	Webhooks map[string]string `json:"webhooks,omitempty"`
	// Kinds of news switched off for now (their webhooks stay saved), and
	// the switch for Discord as a whole.
	WebhooksOff map[string]bool `json:"webhooksOff,omitempty"`
	DiscordOff  bool            `json:"discordOff,omitempty"`
	// Phone access: the Server tab served to the home network and
	// Tailscale. PhoneCode is the secret in the link the phone opens.
	PhoneOn   bool   `json:"phoneOn,omitempty"`
	PhoneCode string `json:"phoneCode,omitempty"`
	// The two addresses earlier versions stored; moved into Webhooks on load.
	DiscordWebhook string `json:"discordWebhook,omitempty"`
	CommandWebhook string `json:"commandWebhook,omitempty"`
	// ServerBackupMinutes is how often the world is backed up while the
	// server runs: 0 = the default (hourly), negative = never.
	ServerBackupMinutes int             `json:"serverBackupMinutes,omitempty"`
	ServerMods          map[string]bool `json:"serverMods,omitempty"` // the host's own include/exclude choices
	// GameMemoryMB is how much memory Minecraft gets when started from the
	// Play tab: 0 = choose from the computer's RAM.
	GameMemoryMB int `json:"gameMemoryMB,omitempty"`
	// ShortcutsMade is set once the desktop and Start menu shortcuts have
	// been made, so deleting one does not bring it back.
	ShortcutsMade bool         `json:"shortcutsMade,omitempty"`
	Packs         []JoinedPack `json:"packs"`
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
	mu       sync.Mutex
	reloadMu sync.Mutex // one reading of the server's command list at a time
	dir      string
	set      settings
	scanner  *Scanner
	job      job
	share    *http.Server
	shareLn  net.Listener
	sharing  *HostConfig

	publicIP        string // this computer's public address, looked up while sharing
	publicIPAt      time.Time
	publicIPBusy    bool
	publicIPChecked bool

	quit       chan struct{} // closed when the launcher should exit
	quitting   bool
	windowURL  string
	update     updateState
	updateBusy bool
	updateFile string // a downloaded build waiting for a restart

	phoneLn  net.Listener // the phone page, while it is on
	phoneErr string       // why it could not be opened

	windows   int  // windows currently connected
	hadWindow bool // a window has connected at least once
	started   time.Time

	serverStatus   map[string]*ServerStatus // per joined pack, for the Play tab
	items          itemCache                // what can be given to players
	handover       bool                     // restarting into an update: leave the server running
	modUpdateCache []ModUpdate              // from the last "check for updates"
	relays         map[string]*discordRelay // one queue per Discord channel
	modLogMu       sync.Mutex               // one mod list post at a time
	modCheck       modCheckCache            // whether the pack\'s mods will load together

	backupBusy    bool
	backupError   string
	lastBackupTry time.Time

	server      serverProc
	serverSides map[string]string // Modrinth's server-side answer per mod hash
}

// portable reports whether Play uses this app's private copy of the
// Minecraft Launcher. That is always the case on Windows; other systems
// have no standalone launcher download and use the installed one.
func (a *App) portable() bool { return portableSupported }

func (a *App) portableDir() string { return filepath.Join(a.dir, "minecraft-launcher") }

// javaRoot is where Java for mod loader installers is kept when the
// computer has none.
func (a *App) javaRoot() string { return filepath.Join(a.dir, "java") }

func newApp() *App {
	a := &App{dir: appDir(), scanner: NewScanner()}
	if data, err := os.ReadFile(filepath.Join(a.dir, "settings.json")); err == nil {
		json.Unmarshal(data, &a.set)
	}
	if a.set.MinecraftDir == "" {
		a.set.MinecraftDir = defaultMinecraftDir()
	}
	// Earlier versions had one webhook for everything and one for commands.
	if a.set.DiscordWebhook != "" || a.set.CommandWebhook != "" {
		if a.set.Webhooks["chat"] == "" && a.set.DiscordWebhook != "" {
			a.setHook("chat", a.set.DiscordWebhook)
		}
		if a.set.Webhooks["commands"] == "" && a.set.CommandWebhook != "" {
			a.setHook("commands", a.set.CommandWebhook)
		}
		a.set.DiscordWebhook, a.set.CommandWebhook = "", ""
	}
	return a
}

// setHook stores (or with "" forgets) the webhook for a kind of news.
// The caller holds a.mu.
func (a *App) setHook(kind, hook string) {
	if a.set.Webhooks == nil {
		a.set.Webhooks = map[string]string{}
	}
	if hook == "" {
		delete(a.set.Webhooks, kind)
	} else {
		a.set.Webhooks[kind] = hook
	}
}

func (a *App) save() error {
	if err := os.MkdirAll(a.dir, 0o755); err != nil {
		return err
	}
	data, _ := json.MarshalIndent(a.set, "", " ")
	return writeFileAtomic(filepath.Join(a.dir, "settings.json"), data)
}

func (a *App) instanceDir(id string) string { return filepath.Join(a.dir, "instances", id) }

// join fetches a pack by its sharing address and remembers it.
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

// serverEntries decides which server addresses a player gets: the main one
// (from the host if it sent one, else the address the player joined with),
// and a local-network one when the player joined through a private address
// that differs from the main one.
func serverEntries(fromHost, joinedWith string) (main, local string) {
	// Records from before the port was always written lack it.
	if joinedWith != "" && !strings.Contains(joinedWith, ":") {
		joinedWith += ":25565"
	}
	if fromHost == "" {
		return joinedWith, ""
	}
	host, _, err := net.SplitHostPort(joinedWith)
	if err != nil || joinedWith == fromHost {
		return fromHost, ""
	}
	if ip := net.ParseIP(host); ip != nil && (ip.IsPrivate() || ip.IsLoopback() || ip.IsLinkLocalUnicast()) {
		return fromHost, joinedWith
	}
	return fromHost, ""
}

var hostNameRe = regexp.MustCompile(`^[A-Za-z0-9]([A-Za-z0-9.\-]{0,251}[A-Za-z0-9])?$`)

// joinAddress joins the friend at host: mods are synced from sharePort, and
// their Minecraft server (serverPort, 0 for none) goes in the multiplayer
// list. A pasted link or "ip:port" in the host field is understood too.
func (a *App) joinAddress(host string, sharePort, serverPort int) (*JoinedPack, error) {
	host = strings.TrimSpace(host)
	if i := strings.Index(host, "://"); i >= 0 {
		host = host[i+3:]
	}
	host, _, _ = strings.Cut(host, "/")
	if h, p, err := net.SplitHostPort(host); err == nil { // "ip:port" typed into the IP field
		host = h
		if n, err := strconv.Atoi(p); err == nil {
			sharePort = n
		}
	}
	host = strings.Trim(host, "[]")
	isIPv6 := strings.Contains(host, ":") && net.ParseIP(host) != nil
	if !isIPv6 && !hostNameRe.MatchString(host) {
		return nil, errors.New("enter your friend's IP address, for example 203.0.113.5")
	}
	if sharePort < 1 || sharePort > 65535 {
		return nil, errors.New("the share port must be a number between 1 and 65535 (usually 25580)")
	}
	if serverPort < 0 || serverPort > 65535 {
		return nil, errors.New("the server port must be a number between 1 and 65535 (usually 25565), or empty")
	}
	if serverPort == sharePort {
		return nil, errors.New("the share port and the server port are different things and cannot be the same number")
	}
	pack, _, err := fetchPack("http://" + net.JoinHostPort(host, strconv.Itoa(sharePort)))
	if errors.Is(err, errUnreachable) {
		return nil, fmt.Errorf("could not reach %s on share port %d. Check the IP and port, and that your friend has pressed Start sharing", host, sharePort)
	}
	if err != nil {
		return nil, err
	}
	manifest, _, _ := normalizePackURL("http://" + net.JoinHostPort(host, strconv.Itoa(sharePort)))
	serverAddr := ""
	if serverPort != 0 {
		serverAddr = net.JoinHostPort(host, strconv.Itoa(serverPort)) // the port is always spelled out
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	jp := a.remember(pack, manifest)
	jp.Host, jp.ServerAddr = host, serverAddr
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
func (a *App) syncPack(id string, selectIt, repair bool, pr Progress) (*Pack, error) {
	a.mu.Lock()
	var url, friendServer string
	for _, p := range a.set.Packs {
		if p.ID == id {
			url, friendServer = p.URL, p.ServerAddr
		}
	}
	a.mu.Unlock()
	if url == "" {
		return nil, errors.New("unknown pack")
	}
	pr.log("Checking %s", url)
	pack, base, err := fetchPack(url)
	if errors.Is(err, errUnreachable) {
		// Say it in plain words; the technical reason goes to the details log.
		pr.log("%v", err)
		where := url
		if u, perr := neturl.Parse(url); perr == nil {
			where = u.Hostname() + " on share port " + u.Port()
		}
		return nil, fmt.Errorf("%w: %s is not answering, so nothing was synced. The host may not be sharing right now (their launcher has to be open with sharing started), or their port is not reachable from here", errUnreachable, where)
	}
	if err != nil {
		return nil, err
	}
	if pack.ID != id {
		return nil, errors.New("that address now serves a different pack; remove it and add it again if you trust it")
	}
	dir := a.instanceDir(pack.ID)
	res, err := syncInstanceOpt(pack, base, dir, pr, repair)
	if err != nil {
		return nil, err
	}
	pr.log("Mods in sync: %d downloaded, %d removed, %d already up to date", res.Downloaded, res.Removed, res.Unchanged)
	for _, line := range applyLook(dir, pack) {
		pr.log("%s", line)
	}
	if err := a.prepareLauncher(pack, dir, selectIt, pr); err != nil {
		return nil, err
	}
	// Put the host's Minecraft server in this pack's multiplayer list. The
	// host's launcher says where it is (its public IP and server port). A
	// player who joined over the local network also gets an entry for the
	// address they joined with, because many routers cannot reach their own
	// public IP from inside.
	main, local := serverEntries(pack.ServerAddress, friendServer)
	serversFile := filepath.Join(dir, "servers.dat")
	for _, e := range [][2]string{{pack.Name + " (local network)", local}, {pack.Name, main}} {
		if e[1] == "" {
			continue
		}
		if err := upsertServerEntry(serversFile, e[0], e[1]); err != nil {
			pr.log("Could not add the server to the multiplayer list: %v", err)
		}
	}
	a.mu.Lock()
	jp := a.remember(pack, url)
	jp.ServerMain = pack.ServerAddress
	jp.LastSync = time.Now().Format(time.RFC3339)
	a.save()
	a.mu.Unlock()
	return pack, nil
}

// launcherData is the Minecraft Launcher data folder Play works with: the
// private launcher's on Windows, the installed launcher's elsewhere.
func (a *App) launcherData() string {
	if a.portable() {
		return portableData(a.portableDir())
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.set.MinecraftDir
}

// prepareLauncher gets the Minecraft Launcher ready to start a pack from
// gameDir: the mod loader installed, and a profile with the right version,
// folder and memory. It may adjust pack.VersionID to the installed id.
func (a *App) prepareLauncher(pack *Pack, gameDir string, selectIt bool, pr Progress) error {
	mcDir := a.launcherData()
	// Forge-style installers need Java. Use one that is already around, or
	// download Mojang's own runtime for this game version.
	java := ""
	if (pack.Loader == "forge" || pack.Loader == "neoforge") && !versionInstalled(mcDir, pack.VersionID) {
		if java = findJava(mcDir); java == "" {
			var err error
			if java, err = ensureJava(a.javaRoot(), pack.Minecraft, pr); err != nil {
				return err
			}
		}
	}
	if err := ensureLoader(mcDir, pack, java, func(s string) { pr.log("%s", s) }); err != nil {
		return err
	}
	total := physicalMemoryMB()
	memory := gameMemoryMB(total)
	a.mu.Lock()
	chosen := a.set.GameMemoryMB > 0
	if chosen {
		memory = a.set.GameMemoryMB // the player's own choice on the Play tab
	}
	a.mu.Unlock()
	if memory > 0 {
		pr.log("Giving Minecraft %.1f GB of memory (this computer has %.0f GB)", float64(memory)/1024, float64(total)/1024)
	}
	return writeProfile(mcDir, pack, gameDir, memory, selectIt, chosen)
}

// play syncs a joined pack and (optionally) opens the Minecraft Launcher.
func (a *App) play(id string, launch, repair bool, pr Progress) (string, error) {
	pack, err := a.syncPack(id, true, repair, pr)
	// A host that cannot be reached is a failure, not something to play
	// past: starting anyway would hide that the mods were not checked and
	// may no longer match the host's.
	if err != nil {
		return "", err
	}
	if repair {
		return "Repaired: every file of this pack was downloaded again.", nil
	}
	if !launch {
		return "Synced.", nil
	}
	return a.openLauncher(pack.Name, pr)
}

// playHost starts the host's own pack: the folder set up on the Share tab,
// with no syncing involved.
func (a *App) playHost(pr Progress) (string, error) {
	a.mu.Lock()
	c := a.set.Host
	a.mu.Unlock()
	if c.GameDir == "" {
		return "", errors.New("set up your pack first")
	}
	if err := c.normalize(); err != nil {
		return "", err
	}
	// A separate profile from any pack the host has also joined as a friend.
	pack := &Pack{ID: c.ID + "-host", Name: c.Name, Minecraft: c.Minecraft, Loader: c.Loader,
		LoaderVersion: c.LoaderVersion, VersionID: c.VersionID}
	if err := a.prepareLauncher(pack, c.GameDir, true, pr); err != nil {
		return "", err
	}
	return a.openLauncher(pack.Name, pr)
}

// openLauncher opens the Minecraft Launcher with packName's profile selected.
func (a *App) openLauncher(packName string, pr Progress) (string, error) {
	if a.portable() {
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
	if err := launchOfficialLauncher(); err != nil {
		return fmt.Sprintf("Ready. Open the Minecraft Launcher yourself, pick the profile “%s” and press Play.", packName), nil
	}
	pr.log("Opened the Minecraft Launcher")
	return fmt.Sprintf("Ready. In the Minecraft Launcher pick the profile “%s” and press Play.", packName), nil
}

// autoSync brings every joined pack up to date, as done when the app opens.
// A host that is not sharing right now is reported as a failure, so nobody
// plays on without knowing their mods were not checked.
func (a *App) autoSync(pr Progress) (string, error) {
	a.mu.Lock()
	packs := append([]JoinedPack{}, a.set.Packs...)
	a.mu.Unlock()
	var failed []string
	for _, p := range packs {
		pr.log("== %s ==", p.Name)
		if _, err := a.syncPack(p.ID, false, false, pr); err != nil {
			pr.log("Failed: %v", err)
			msg := err.Error()
			if errors.Is(err, errUnreachable) {
				msg += ". Your mods were not checked and may be out of date"
			}
			failed = append(failed, p.Name+": "+msg)
		}
	}
	if len(failed) > 0 {
		return "", errors.New(strings.Join(failed, "\n"))
	}
	return "Everything is up to date.", nil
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
	srv := &http.Server{Handler: shareHandler(c, a.scanner, a.advertisedServer), ReadHeaderTimeout: 15 * time.Second}
	go srv.Serve(ln)
	a.mu.Lock()
	a.share, a.shareLn, a.sharing, a.set.Host = srv, ln, &c, c
	a.set.ShareOnStart = true
	a.save()
	a.mu.Unlock()
	go a.refreshPublicIP()
	return nil
}

// advertisedServer is the Minecraft server address sent to friends with the
// pack: the host's own override if set, otherwise this computer's public IP
// with the server's port. Empty while the public IP is not known; friends'
// launchers then fall back to the IP they joined with.
func (a *App) advertisedServer() string {
	a.mu.Lock()
	override, ip, id := a.set.Host.ServerAddress, a.publicIP, a.set.Host.ID
	a.mu.Unlock()
	if override != "" {
		return override
	}
	if ip == "" || id == "" {
		return ""
	}
	return net.JoinHostPort(ip, strconv.Itoa(serverPort(filepath.Join(a.dir, "server", id))))
}

// resumeSharing starts sharing again if the host was sharing when the
// launcher last closed. Without this, every restart (including the ones
// updates cause) would silently leave friends unable to sync.
func (a *App) resumeSharing() {
	a.mu.Lock()
	c, want := a.set.Host, a.set.ShareOnStart
	a.mu.Unlock()
	if !want || c.GameDir == "" {
		return
	}
	if err := a.startShare(c); err != nil {
		fmt.Println("Could not resume sharing:", err)
	}
}

// serverDisplayName is the name Discord messages about the server carry:
// the server name from its settings, or the pack's name.
func (a *App) serverDisplayName(fallback string) string {
	if dir := a.serverDir(); dir != "" {
		return readServerProps(dir, fallback).Name
	}
	return defaultServerProps(fallback).Name
}

// logCommand reports a command someone used to the host's command log
// channel on Discord, if they set one.
func (a *App) logCommand(who, command string) {
	command = strings.ReplaceAll(command, "`", "'") // keep it inside the code formatting
	if !strings.HasPrefix(command, "/") {
		command = "/" + command
	}
	a.toDiscord(gameEvent{Kind: "commands", Text: "**" + who + "** used `" + command + "`"})
}

// logCommandResult notes what an operator's command did, which is all a
// Fabric server says about it.
func (a *App) logCommandResult(who, result string) {
	result = strings.ReplaceAll(result, "`", "'")
	a.toDiscord(gameEvent{Kind: "commands", Text: "**" + who + "** used a command: `" + result + "`"})
}

// relayFor returns the queue for one kind of news; each Discord channel
// has its own, so a burst in one does not hold up another.
func (a *App) relayFor(kind string) *discordRelay {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.relays == nil {
		a.relays = map[string]*discordRelay{}
	}
	if a.relays[kind] == nil {
		a.relays[kind] = &discordRelay{}
	}
	return a.relays[kind]
}

// liveHook is the webhook a kind of news goes to right now: none while
// that kind, or Discord as a whole, is switched off. Call with a.mu held.
func (a *App) liveHook(kind string) string {
	if a.set.DiscordOff || a.set.WebhooksOff[kind] {
		return ""
	}
	return hookFor(a.set.Webhooks, kind)
}

// toDiscord relays one event to the Discord channel the host chose for
// that kind of news, if any.
func (a *App) toDiscord(e gameEvent) {
	if e.Kind == "" {
		e.Kind = "chat"
	}
	a.mu.Lock()
	hook, name := a.liveHook(e.Kind), a.set.Host.Name
	a.mu.Unlock()
	if hook == "" {
		return
	}
	a.relayFor(e.Kind).send(hook, a.serverDisplayName(name), e)
}

// statusAddresses lists where a joined pack's Minecraft server might answer,
// most likely first: the address the player joined by when that is on the
// local network (many routers cannot reach their own public IP from inside),
// then the one the host's launcher sent.
func statusAddresses(p JoinedPack) []string {
	main, local := serverEntries(p.ServerMain, p.ServerAddr)
	var out []string
	for _, a := range []string{local, main} {
		if a != "" {
			out = append(out, a)
		}
	}
	return out
}

func (a *App) statusCopy() map[string]ServerStatus {
	out := map[string]ServerStatus{}
	for id, st := range a.serverStatus {
		out[id] = *st
	}
	return out
}

// refreshServerStatus asks each joined pack's server how it is doing.
func (a *App) refreshServerStatus() {
	a.mu.Lock()
	packs := append([]JoinedPack{}, a.set.Packs...)
	a.mu.Unlock()
	results := make([]*ServerStatus, len(packs))
	var wg sync.WaitGroup
	for i, p := range packs {
		addrs := statusAddresses(p)
		if len(addrs) == 0 {
			continue // joined without a server port
		}
		wg.Add(1)
		go func() {
			defer wg.Done()
			results[i] = pingFirst(addrs, 3*time.Second)
		}()
	}
	wg.Wait()
	next := map[string]*ServerStatus{}
	for i, p := range packs {
		if results[i] != nil {
			next[p.ID] = results[i]
		}
	}
	a.mu.Lock()
	a.serverStatus = next
	a.mu.Unlock()
}

// watchServers keeps the Play tab's server status fresh while a window is
// open to show it.
func (a *App) watchServers() {
	time.Sleep(2 * time.Second)
	for {
		a.mu.Lock()
		watching := a.windows > 0
		a.mu.Unlock()
		if watching {
			a.refreshServerStatus()
		}
		time.Sleep(15 * time.Second)
	}
}

// backupMinutesShown turns the stored setting into what the tab shows:
// minutes, or 0 for "off".
func backupMinutesShown(stored int) int {
	switch {
	case stored < 0:
		return 0
	case stored == 0:
		return defaultBackupMinutes
	}
	return stored
}

// refreshPublicIP finds the address friends on other networks need, and
// keeps the last known one if a later lookup fails.
func (a *App) refreshPublicIP() {
	a.mu.Lock()
	if a.publicIPBusy || time.Since(a.publicIPAt) < 10*time.Minute {
		a.mu.Unlock()
		return
	}
	a.publicIPBusy = true
	a.mu.Unlock()
	ip := lookupPublicIP()
	a.mu.Lock()
	a.publicIPBusy, a.publicIPAt, a.publicIPChecked = false, time.Now(), true
	if ip != "" {
		a.publicIP = ip
	}
	a.mu.Unlock()
}

func (a *App) stopShare() {
	a.mu.Lock()
	srv, ln := a.share, a.shareLn
	a.share, a.shareLn, a.sharing = nil, nil, nil
	a.mu.Unlock()
	if ln != nil {
		// Closed directly as well: a server stopped before it has begun
		// serving does not yet know about its listener and would leave the
		// port taken.
		ln.Close()
	}
	if srv != nil {
		ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		defer cancel()
		srv.Shutdown(ctx)
	}
}

// ---- local UI ----

// crashDir is the game folder to look in for a pack's crash reports.
func (a *App) crashDir(id string) string {
	a.mu.Lock()
	defer a.mu.Unlock()
	if id == "host" {
		return a.set.Host.GameDir
	}
	for _, p := range a.set.Packs {
		if p.ID == id {
			return a.instanceDir(id)
		}
	}
	return ""
}

func plural(n int, word string) string {
	if n == 1 {
		return "1 " + word
	}
	return fmt.Sprintf("%d %ss", n, word)
}

// modsChangedNote ends a note about changed mods with who gets them when.
func (a *App) modsChangedNote(note string) string {
	a.mu.Lock()
	sharing := a.sharing != nil
	a.mu.Unlock()
	srv, _ := a.server.snapshot()
	if sharing {
		note += " Friends get the change on their next sync."
	}
	if srv != "stopped" && srv != "" {
		note += " Restart your server so it uses the same mods."
	}
	return note
}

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
		a.postModChanges() // a job may have changed the mods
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
			urls = append(urls, ip)
		}
	}
	if a.sharing != nil && !a.publicIPBusy && time.Since(a.publicIPAt) > 10*time.Minute {
		go a.refreshPublicIP() // an IP can change during a long session
	}
	packs := append([]JoinedPack{}, a.set.Packs...)
	sort.Slice(packs, func(i, j int) bool { return packs[i].Name < packs[j].Name })
	j := a.job
	j.Log = append([]string{}, j.Log...)
	_, mcErr := os.Stat(mc)
	srvStatus, srvLog := a.server.snapshot()
	total := physicalMemoryMB()
	srvDir := ""
	if a.set.Host.ID != "" {
		srvDir = filepath.Join(a.dir, "server", a.set.Host.ID)
	}
	hooks := map[string]any{}
	for _, k := range discordKinds {
		h, lastErr := a.set.Webhooks[k], ""
		if r := a.relays[k]; r != nil {
			lastErr = r.status()
		}
		hooks[k] = map[string]any{"set": h != "", "hint": discordHint(h), "error": lastErr, "on": !a.set.WebhooksOff[k]}
	}
	server := map[string]any{
		"status": srvStatus, "log": srvLog, "online": len(a.server.onlineNames()), "eula": a.set.ServerEULA, "dir": srvDir, "port": serverPort(srvDir),
		"props":   readServerProps(srvDir, a.set.Host.Name),
		"more":    readMoreProps(srvDir),
		"backups": listBackups(srvDir), "backupBusy": a.backupBusy, "backupError": a.backupError,
		"hooks":         hooks,
		"discordOn":     !a.set.DiscordOff,
		"backupMinutes": backupMinutesShown(a.set.ServerBackupMinutes), "keepBackups": keepBackups,
		"memoryMB": a.set.ServerMemoryMB, "autoMemoryMB": serverMemoryMB(total), "computerMB": total,
		"address": a.set.Host.ServerAddress, "configured": a.set.Host.GameDir != "" && a.set.Host.Loader != "",
		"pack": fmt.Sprintf("%s (%s %s)", a.set.Host.Name, a.set.Host.Loader, a.set.Host.Minecraft), "fabric": a.set.Host.Loader == "fabric",
	}
	crashes := map[string]*CrashInfo{}
	for _, p := range packs {
		if c := crashInfo(a.instanceDir(p.ID)); c != nil {
			crashes[p.ID] = c
		}
	}
	if a.set.Host.GameDir != "" && a.set.Host.Loader != "" {
		if c := crashInfo(a.set.Host.GameDir); c != nil {
			crashes["host"] = c
		}
	}
	return map[string]any{
		"crashes":      crashes,
		"gameMemoryMB": a.set.GameMemoryMB, "autoGameMemoryMB": gameMemoryMB(total), "computerMB": total,
		"modUndo":      len(readModUndo(a.set.Host.GameDir).Pairs),
		"packChanged":  len(packOriginals(a.set.Host.GameDir)),
		"shortcuts":    shortcutsSupported,
		"hostLook":     hostLook(host.GameDir),
		"serverStatus": a.statusCopy(),
		"update":       a.update,
		"server":       server,
		"portable":     portableSupported,
		"version":      version, "appName": appName, "minecraftDir": mc, "minecraftDirFound": mcErr == nil,
		"versions": append([]VersionInfo{}, listVersions(mc)...), "profiles": append([]LauncherProfile{}, readProfiles(mc)...),
		"host": host, "sharing": a.sharing != nil, "shareIPs": urls,
		"publicIP": a.publicIP, "publicIPChecked": a.publicIPChecked,
		"packs": packs, "job": j,
	}
}

func (a *App) uiHandler(token string) http.Handler {
	mux := a.uiMux(token)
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

// uiMux is the page and every endpoint behind it, for whoever holds token:
// the window, or (through phoneHandler, which lets only part of it through)
// a phone.
func (a *App) uiMux(token string) *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("/favicon.ico", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/x-icon")
		w.Header().Set("Cache-Control", "max-age=86400")
		w.Write(iconICO)
	})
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
	// The window keeps this connection open for as long as it exists. When
	// the window is closed the connection drops, whatever the browser is
	// doing, and that is how the launcher knows to quit. (The token is in
	// the address because browsers cannot add headers to such a stream.)
	mux.HandleFunc("/api/alive", func(w http.ResponseWriter, r *http.Request) {
		fl, ok := w.(http.Flusher)
		if !ok || subtle.ConstantTimeCompare([]byte(r.URL.Query().Get("t")), []byte(token)) != 1 {
			http.Error(w, "forbidden", 403)
			return
		}
		w.Header().Set("Content-Type", "text/event-stream")
		w.Header().Set("Cache-Control", "no-store")
		fmt.Fprint(w, ": connected\n\n")
		fl.Flush()
		a.windowOpened()
		defer a.windowClosed()
		tick := time.NewTicker(20 * time.Second)
		defer tick.Stop()
		for {
			select {
			case <-r.Context().Done():
				return
			case <-tick.C:
				// A periodic line makes a vanished window show up as a failed write.
				if _, err := fmt.Fprint(w, ": still here\n\n"); err != nil {
					return
				}
				fl.Flush()
			}
		}
	})
	str := func(b map[string]any, k string) string { s, _ := b[k].(string); return s }
	hostCfg := func(b map[string]any) (HostConfig, error) {
		var c HostConfig
		raw, _ := json.Marshal(b["host"])
		if err := json.Unmarshal(raw, &c); err != nil {
			return c, errors.New("bad request")
		}
		a.mu.Lock()
		c.ID = a.set.Host.ID // the id is stable so friends keep following the same pack
		c.ServerAddress = a.set.Host.ServerAddress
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
	api("update/check", func(map[string]any) (any, error) { go a.checkForUpdate(true); return nil, nil })
	api("update/restart", func(map[string]any) (any, error) { go a.restartIntoUpdate(); return nil, nil })
	api("show", func(map[string]any) (any, error) { a.showWindow(); return nil, nil })
	api("quit", func(map[string]any) (any, error) {
		go func() { time.Sleep(300 * time.Millisecond); a.requestQuit() }() // let the reply go out first
		return nil, nil
	})
	api("server/start", func(b map[string]any) (any, error) {
		if agreed, _ := b["eula"].(bool); agreed {
			a.mu.Lock()
			a.set.ServerEULA = true
			a.save()
			a.mu.Unlock()
		}
		return nil, a.startServer()
	})
	// Stopping the server is "done for now": sharing stops with it, and
	// stays off until started again.
	api("server/stop", func(map[string]any) (any, error) {
		a.stopServer()
		a.stopShare()
		a.mu.Lock()
		defer a.mu.Unlock()
		a.set.ShareOnStart = false
		return nil, a.save()
	})
	api("server/backup", func(map[string]any) (any, error) {
		if dir := a.serverDir(); dir == "" {
			return nil, errors.New("set up your pack on the Share tab first")
		} else if st, err := os.Stat(filepath.Join(dir, worldName(dir))); err != nil || !st.IsDir() {
			return nil, errors.New("there is no world to back up yet; start the server once first")
		}
		a.mu.Lock()
		busy := a.backupBusy
		a.mu.Unlock()
		if busy {
			return nil, errors.New("a backup is already being made")
		}
		go a.backupNow()
		return nil, nil
	})
	// The server's icon: shown here, and by the game in the multiplayer list.
	mux.HandleFunc("/api/server/icon", func(w http.ResponseWriter, r *http.Request) {
		reply := func(status int, msg string) {
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(status)
			json.NewEncoder(w).Encode(map[string]string{"error": msg})
		}
		dir := a.serverDir()
		switch r.Method {
		case "GET": // an <img> cannot send headers, so the token is in the address
			if subtle.ConstantTimeCompare([]byte(r.URL.Query().Get("t")), []byte(token)) != 1 {
				reply(403, "forbidden")
				return
			}
			w.Header().Set("Content-Type", "image/png")
			w.Header().Set("Cache-Control", "no-store")
			w.Write(serverIcon(dir))
		case "POST":
			if subtle.ConstantTimeCompare([]byte(r.Header.Get("X-Token")), []byte(token)) != 1 {
				reply(403, "forbidden")
				return
			}
			if dir == "" {
				reply(400, "set up your pack on the Share tab first")
				return
			}
			data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, 300<<10))
			if err == nil {
				err = checkServerIcon(data)
			}
			if err == nil {
				err = os.MkdirAll(dir, 0o755)
			}
			if err == nil {
				err = writeFileAtomic(serverIconPath(dir), data)
			}
			if err != nil {
				reply(400, err.Error())
				return
			}
			w.Header().Set("Content-Type", "application/json")
			w.Write([]byte(`{"ok":true}`))
		default:
			reply(405, "method not allowed")
		}
	})
	api("server/icon-reset", func(map[string]any) (any, error) {
		dir := a.serverDir()
		if dir == "" {
			return nil, errors.New("set up your pack on the Share tab first")
		}
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return nil, err
		}
		return nil, writeFileAtomic(serverIconPath(dir), defaultServerIcon())
	})
	// Discord webhooks are saved but never sent back to the page.
	api("server/discord", func(b map[string]any) (any, error) {
		hook, kind := strings.TrimSpace(str(b, "webhook")), str(b, "kind")
		if !isDiscordKind(kind) {
			return nil, errors.New("bad request")
		}
		if hook != "" && !validDiscordWebhook(hook) {
			return nil, errors.New("that is not a Discord webhook address. In Discord: channel settings → Integrations → Webhooks → New Webhook → Copy Webhook URL")
		}
		a.mu.Lock()
		a.setHook(kind, hook)
		err := a.save()
		a.mu.Unlock()
		if kind == "mods" && hook != "" {
			go a.postModChanges() // the list as it is now
		}
		return nil, err
	})
	// Switching a kind of news (or, with no kind, all of Discord) off and
	// on again. The webhooks stay saved either way.
	api("server/discord-toggle", func(b map[string]any) (any, error) {
		kind := str(b, "kind")
		on, _ := b["on"].(bool)
		if kind != "" && !isDiscordKind(kind) {
			return nil, errors.New("bad request")
		}
		a.mu.Lock()
		if kind == "" {
			a.set.DiscordOff = !on
		} else if on {
			delete(a.set.WebhooksOff, kind)
		} else {
			if a.set.WebhooksOff == nil {
				a.set.WebhooksOff = map[string]bool{}
			}
			a.set.WebhooksOff[kind] = true
		}
		err := a.save()
		a.mu.Unlock()
		if on && (kind == "" || kind == "mods") {
			go a.postModChanges() // whatever changed while it was off
		}
		return nil, err
	})
	// Several at once, from a pasted list such as "Deaths: https://...".
	api("server/discord-list", func(b map[string]any) (any, error) {
		found, unclear := sortHooks(str(b, "text"))
		if len(found) == 0 {
			return nil, errors.New("no webhook addresses were recognised. Put each on its own line with what it is for, for example: Deaths: https://discord.com/api/webhooks/...")
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		var saved []string
		for _, k := range discordKinds {
			if found[k] != "" {
				a.setHook(k, found[k])
				saved = append(saved, k)
			}
		}
		go func() { time.Sleep(200 * time.Millisecond); a.postModChanges() }()
		return map[string]any{"saved": saved, "unclear": unclear}, a.save()
	})
	api("server/discord-modlist", func(map[string]any) (any, error) { return nil, a.postModList() })
	api("server/discord-test", func(b map[string]any) (any, error) {
		kind := str(b, "kind")
		what := map[string]string{
			"status":       "When your Minecraft server comes online or stops, it will say so here.",
			"chat":         "Chat, and players joining and leaving, will appear here.",
			"commands":     "Every command used on your Minecraft server will be listed here.",
			"advancements": "Advancements players make will appear here.",
			"deaths":       "Deaths will be reported here.",
			"mods":         "The pack's mod list will be kept here, with what was added, removed or updated at every change.",
		}[kind]
		a.mu.Lock()
		hook, name := a.set.Webhooks[kind], a.set.Host.Name
		a.mu.Unlock()
		if hook == "" || what == "" {
			return nil, errors.New("save a webhook address first")
		}
		_, err := postDiscord(hook, discordPayload(a.serverDisplayName(name), gameEvent{Text: "✅ Test message from " + appName + ". " + what}))
		return nil, err
	})
	api("server/restore", func(b map[string]any) (any, error) { return nil, a.restoreBackup(str(b, "name")) })
	api("server/reset-nether", func(map[string]any) (any, error) {
		note, err := a.resetNether()
		if err != nil {
			return nil, err
		}
		return map[string]string{"note": note}, nil
	})
	api("server/backup-every", func(b map[string]any) (any, error) {
		every, _ := b["minutes"].(float64)
		a.mu.Lock()
		defer a.mu.Unlock()
		switch {
		case every <= 0:
			a.set.ServerBackupMinutes = -1 // off
		case every < 5 || every > 24*60:
			return nil, errors.New("automatic backups can be every 5 minutes to every 24 hours, or off")
		default:
			a.set.ServerBackupMinutes = int(every)
		}
		return nil, a.save()
	})
	api("server/open-backups", func(map[string]any) (any, error) {
		dir := a.serverDir()
		if dir == "" {
			return nil, errors.New("there is no server folder yet")
		}
		if err := os.MkdirAll(backupsDir(dir), 0o755); err != nil {
			return nil, err
		}
		openFolder(backupsDir(dir))
		return nil, nil
	})
	api("server/players", func(map[string]any) (any, error) { return a.players() })
	api("server/player", func(b map[string]any) (any, error) {
		var note string
		var err error
		if str(b, "action") == "tp" {
			note, err = a.teleport(str(b, "name"), str(b, "to"))
		} else if str(b, "action") == "tp-death" {
			note, err = a.teleportToDeath(str(b, "name"), str(b, "at"))
		} else {
			note, err = a.playerAction(str(b, "name"), str(b, "action"))
		}
		if err != nil {
			return nil, err
		}
		return map[string]string{"note": note}, nil
	})
	api("server/items", func(b map[string]any) (any, error) {
		all, err := a.gameItems()
		if err != nil {
			return nil, err
		}
		return map[string]any{"total": len(all), "items": searchItems(all, str(b, "query"), 40)}, nil
	})
	api("server/give", func(b map[string]any) (any, error) {
		count, _ := b["count"].(float64)
		note, err := a.giveItem(str(b, "name"), str(b, "item"), int(count))
		if err != nil {
			return nil, err
		}
		return map[string]string{"note": note}, nil
	})
	api("server/player-backups", func(b map[string]any) (any, error) { return a.playerBackups(str(b, "name")) })
	api("server/player-restore", func(b map[string]any) (any, error) {
		note, err := a.restorePlayer(str(b, "name"), str(b, "backup"))
		if err != nil {
			return nil, err
		}
		return map[string]string{"note": note}, nil
	})
	api("server/restart", func(map[string]any) (any, error) { return nil, a.restartServer() })
	api("server/whitelist", func(b map[string]any) (any, error) {
		on, _ := b["on"].(bool)
		return nil, a.setWhitelist(on)
	})
	api("server/command", func(b map[string]any) (any, error) { return nil, a.serverCommand(str(b, "command")) })
	api("server/mods", func(map[string]any) (any, error) {
		mods, _, err := a.serverMods()
		if mods == nil {
			mods = []ServerMod{}
		}
		return mods, err
	})
	api("server/mod", func(b map[string]any) (any, error) {
		file := str(b, "file")
		include, _ := b["include"].(bool)
		auto, _ := b["auto"].(bool)
		if file == "" || strings.ContainsAny(file, `/\`) {
			return nil, errors.New("bad mod name")
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		if a.set.ServerMods == nil {
			a.set.ServerMods = map[string]bool{}
		}
		if include == auto {
			delete(a.set.ServerMods, file) // back to the automatic choice
		} else {
			a.set.ServerMods[file] = include
		}
		return nil, a.save()
	})
	// Mod settings: the files in the server's config folder (see modconfig.go).
	api("server/configs", func(map[string]any) (any, error) { return listModConfigs(a.serverDir()) })
	api("server/config-file", func(b map[string]any) (any, error) { return readConfig(a.serverDir(), str(b, "path")) })
	api("server/config-save", func(b map[string]any) (any, error) {
		dir, path := a.serverDir(), str(b, "path")
		var err error
		if text, ok := b["text"].(string); ok {
			err = saveConfig(dir, path, str(b, "rev"), &text, nil)
		} else {
			raw, _ := b["changes"].(map[string]any)
			changes := map[int]string{}
			for k, v := range raw {
				i, cerr := strconv.Atoi(k)
				s, ok := v.(string)
				if cerr != nil || !ok {
					return nil, errors.New("bad request")
				}
				changes[i] = s
			}
			if len(changes) == 0 {
				return nil, errors.New("nothing was changed")
			}
			err = saveConfig(dir, path, str(b, "rev"), nil, changes)
		}
		if err != nil {
			return nil, err
		}
		return readConfig(dir, path)
	})
	api("server/config-undo", func(b map[string]any) (any, error) {
		dir, path := a.serverDir(), str(b, "path")
		if err := undoConfig(dir, path); err != nil {
			return nil, err
		}
		return readConfig(dir, path)
	})
	// Mods that can read their settings again without a restart (see modreload.go).
	api("server/reloads", func(map[string]any) (any, error) {
		if status, _ := a.server.snapshot(); status != serverRunning {
			return map[string]any{"running": false, "commands": []ReloadCommand{}}, nil
		}
		cmds, err := a.reloadCommands()
		if err != nil {
			return nil, err
		}
		return map[string]any{"running": true, "commands": cmds}, nil
	})
	api("server/mod-reload", func(b map[string]any) (any, error) {
		note, err := a.reloadMod(str(b, "command"))
		if err != nil {
			return nil, err
		}
		return map[string]string{"note": note}, nil
	})
	api("server/settings", func(b map[string]any) (any, error) {
		addr := strings.TrimSpace(str(b, "address"))
		if !validServerAddress(addr) {
			return nil, errors.New("that does not look like a server address (for example play.example.com or 203.0.113.5:25565)")
		}
		mem, _ := b["memoryMB"].(float64)
		if mem != 0 && (mem < 1024 || mem > 65536) {
			return nil, errors.New("memory must be between 1 and 64 GB, or empty for automatic")
		}
		// The game settings live in the server's own server.properties.
		if raw, ok := b["props"]; ok {
			var p ServerProps
			data, _ := json.Marshal(raw)
			if json.Unmarshal(data, &p) != nil {
				return nil, errors.New("bad request")
			}
			a.mu.Lock()
			sharePort := a.set.Host.Port
			a.mu.Unlock()
			if sharePort == 0 {
				sharePort = 25580
			}
			if err := p.validate(sharePort); err != nil {
				return nil, err
			}
			dir := a.serverDir()
			if dir == "" {
				return nil, errors.New("set up your pack on the Share tab first")
			}
			if err := writeServerProps(dir, p); err != nil {
				return nil, err
			}
		}
		if raw, ok := b["more"].(map[string]any); ok && len(raw) > 0 {
			dir := a.serverDir()
			if dir == "" {
				return nil, errors.New("set up your pack on the Share tab first")
			}
			values := map[string]string{}
			for k, v := range raw {
				values[k] = fmt.Sprint(v)
			}
			if err := writeMoreProps(dir, values); err != nil {
				return nil, err
			}
		}
		a.mu.Lock()
		a.set.Host.ServerAddress, a.set.ServerMemoryMB = addr, int(mem)
		err := a.save()
		var live *HostConfig
		if a.sharing != nil {
			c := *a.sharing
			c.ServerAddress = addr
			live = &c
		}
		a.mu.Unlock()
		if err == nil && live != nil {
			err = a.startShare(*live) // friends get the new address on their next sync
		}
		return nil, err
	})
	api("server/open", func(map[string]any) (any, error) {
		dir := a.serverDir()
		if dir == "" {
			return nil, errors.New("there is no server folder yet")
		}
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return nil, err
		}
		openFolder(dir)
		return nil, nil
	})
	api("join", func(b map[string]any) (any, error) {
		if u := str(b, "url"); u != "" {
			return a.join(u)
		}
		num := func(k string) int { f, _ := b[k].(float64); return int(f) }
		return a.joinAddress(str(b, "host"), num("sharePort"), num("serverPort"))
	})
	api("open", func(b map[string]any) (any, error) {
		id := str(b, "id")
		a.mu.Lock()
		known := false
		for _, p := range a.set.Packs {
			known = known || p.ID == id
		}
		a.mu.Unlock()
		if !known {
			return nil, errors.New("unknown pack")
		}
		dir := a.instanceDir(id)
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return nil, err
		}
		openFolder(dir)
		return nil, nil
	})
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
		repair, _ := b["repair"].(bool)
		title := "Syncing"
		if repair {
			title, launch = "Repairing", false
		}
		return nil, a.startJob(title, func(pr Progress) (string, error) { return a.play(id, launch, repair, pr) })
	})
	// The newest crash report of a joined pack, or of the host's own ("host").
	api("crash", func(b map[string]any) (any, error) {
		dir := a.crashDir(str(b, "id"))
		if dir == "" {
			return nil, errors.New("unknown pack")
		}
		if open, _ := b["open"].(bool); open {
			if p, _ := latestCrash(dir); p != "" {
				openFolder(filepath.Dir(p))
			}
			return nil, nil
		}
		rep, err := readCrash(dir)
		if err != nil {
			return nil, errors.New("there is no crash report for this pack")
		}
		return rep, nil
	})
	api("memory", func(b map[string]any) (any, error) {
		mb, _ := b["memoryMB"].(float64)
		total := physicalMemoryMB()
		switch {
		case mb == 0: // automatic
		case mb < 1024 || mb > 65536:
			return nil, errors.New("memory must be between 1 and 64 GB, or empty for automatic")
		case total > 0 && int(mb) > total-1024:
			return nil, fmt.Errorf("this computer has %.0f GB in all; leave at least 1 GB for Windows", float64(total)/1024)
		}
		a.mu.Lock()
		defer a.mu.Unlock()
		a.set.GameMemoryMB = int(mb)
		return nil, a.save()
	})
	api("shortcuts", func(map[string]any) (any, error) {
		if !shortcutsSupported {
			return nil, errors.New("shortcuts are only made on Windows")
		}
		exe, err := os.Executable()
		if err != nil {
			return nil, err
		}
		if err := makeShortcuts(exe); err != nil {
			return nil, fmt.Errorf("could not make the shortcuts: %w", err)
		}
		return nil, nil
	})
	// Managing the host's mods from the Share tab.
	api("host/mod-updates", func(b map[string]any) (any, error) {
		if _, err := hostCfg(b); err != nil {
			return nil, err
		}
		return a.modUpdates()
	})
	api("host/mod-update", func(b map[string]any) (any, error) {
		var files []string
		raw, _ := b["files"].([]any)
		for _, f := range raw {
			if s, ok := f.(string); ok {
				files = append(files, s)
			}
		}
		return nil, a.startJob("Updating mods", func(pr Progress) (string, error) {
			done, err := a.applyModUpdates(files, pr)
			if err != nil {
				return "", err
			}
			note := fmt.Sprintf("Updated %s.", plural(len(done), "mod"))
			if n := len(a.hostModProblems()); n > 0 {
				note += fmt.Sprintf(" But %s now stop the game from starting: see the warning under Your mods, or press Undo last update.", plural(n, "problem"))
			}
			return a.modsChangedNote(note), nil
		})
	})
	api("host/mod-undo", func(map[string]any) (any, error) {
		n, err := a.undoModUpdate()
		if err != nil {
			return nil, err
		}
		go a.postModChanges()
		return map[string]string{"note": a.modsChangedNote(fmt.Sprintf("Put back the previous version of %s.", plural(n, "mod")))}, nil
	})
	api("host/mod-restore", func(map[string]any) (any, error) {
		return nil, a.startJob("Restoring the pack's versions", func(pr Progress) (string, error) {
			n, err := a.restorePackVersions(pr)
			if err != nil {
				return "", err
			}
			note := fmt.Sprintf("Restored %s to the version the pack came with. The newer ones are in mods-replaced.", plural(n, "mod"))
			if left := len(packOriginals(a.set.Host.GameDir)); left > 0 {
				note += fmt.Sprintf(" %s could not be found; installing the pack's .mrpack again (step 1) brings those back.", plural(left, "mod"))
			}
			return a.modsChangedNote(note), nil
		})
	})
	api("host/mods", func(map[string]any) (any, error) { return a.installedMods() })
	api("host/mod-remove", func(b map[string]any) (any, error) {
		a.mu.Lock()
		busy := a.job.Running
		a.mu.Unlock()
		if busy {
			return nil, errors.New("wait for the current task to finish")
		}
		file := str(b, "file")
		if err := a.removeMod(file); err != nil {
			return nil, err
		}
		go a.postModChanges()
		return map[string]string{"note": a.modsChangedNote("Removed " + file + " (it is in mods-removed in your pack folder).")}, nil
	})
	api("host/mod-check", func(map[string]any) (any, error) { return a.hostModProblems(), nil })
	api("host/mod-search", func(b map[string]any) (any, error) {
		if _, err := hostCfg(b); err != nil {
			return nil, err
		}
		return a.searchMods(str(b, "query"))
	})
	api("host/mod-add", func(b map[string]any) (any, error) {
		if _, err := hostCfg(b); err != nil {
			return nil, err
		}
		id := str(b, "id")
		return nil, a.startJob("Adding mod", func(pr Progress) (string, error) {
			added, err := a.addMod(id, pr)
			if err != nil {
				return "", err
			}
			note := "Added " + added[0]
			if len(added) > 1 {
				note += fmt.Sprintf(" and %s it requires", plural(len(added)-1, "mod"))
			}
			return a.modsChangedNote(note + "."), nil
		})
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
	// Open the host's pack folder, or its resource pack / shader pack folder
	// (created if it is not there yet, so there is somewhere to put files).
	api("host/open", func(b map[string]any) (any, error) {
		dir := strings.TrimSpace(str(b, "dir"))
		if st, err := os.Stat(dir); dir == "" || err != nil || !st.IsDir() {
			return nil, errors.New("choose your game folder first (under More options), or import a .mrpack")
		}
		switch what := str(b, "what"); what {
		case "pack":
		case "resourcepacks", "shaderpacks":
			dir = filepath.Join(dir, what)
			if err := os.MkdirAll(dir, 0o755); err != nil {
				return nil, err
			}
		default:
			return nil, errors.New("bad request")
		}
		openFolder(dir)
		return nil, nil
	})
	api("host/play", func(map[string]any) (any, error) { return nil, a.startJob("Starting", a.playHost) })
	// A .mrpack upload arrives as the raw file, not JSON.
	mux.HandleFunc("/api/host/import", func(w http.ResponseWriter, r *http.Request) {
		reply := func(status int, msg string) {
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(status)
			json.NewEncoder(w).Encode(map[string]string{"error": msg})
		}
		if r.Method != "POST" || subtle.ConstantTimeCompare([]byte(r.Header.Get("X-Token")), []byte(token)) != 1 {
			reply(403, "forbidden")
			return
		}
		os.MkdirAll(a.dir, 0o755)
		tmp, err := os.CreateTemp(a.dir, "import-*.mrpack")
		if err != nil {
			reply(400, err.Error())
			return
		}
		_, err = io.Copy(tmp, http.MaxBytesReader(w, r.Body, 2<<30))
		tmp.Close()
		if err == nil {
			err = a.startJob("Installing pack", func(pr Progress) (string, error) {
				defer os.Remove(tmp.Name())
				return a.importMrpack(tmp.Name(), pr)
			})
		}
		if err != nil {
			os.Remove(tmp.Name())
			reply(400, err.Error())
			return
		}
		w.Header().Set("Content-Type", "application/json")
		w.Write([]byte(`{"ok":true}`))
	})
	api("host/stop", func(map[string]any) (any, error) {
		a.stopShare()
		a.mu.Lock()
		defer a.mu.Unlock()
		a.set.ShareOnStart = false // stopped on purpose: stay stopped next time
		return nil, a.save()
	})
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
	// Phone access is set up from the window only (phoneMay keeps a phone
	// away from these).
	api("phone", func(map[string]any) (any, error) { return a.phoneInfo(), nil })
	api("phone/set", func(b map[string]any) (any, error) {
		on, _ := b["on"].(bool)
		a.mu.Lock()
		a.set.PhoneOn = on
		err := a.save()
		a.startPhone()
		a.mu.Unlock()
		return a.phoneInfo(), err
	})
	// A new code: every phone that had the old one is shut out.
	api("phone/new-code", func(map[string]any) (any, error) {
		a.mu.Lock()
		a.set.PhoneCode = newPhoneCode()
		err := a.save()
		a.startPhone()
		a.mu.Unlock()
		return a.phoneInfo(), err
	})
	return mux
}

func (a *App) runUI(open bool) error {
	// Set when a launcher that has just updated itself starts this build:
	// "takeover" means its window will move over to us, "window" that we
	// should open our own.
	restart := os.Getenv("MODSYNC_RESTART")
	os.Unsetenv("MODSYNC_RESTART")
	if open && restart == "" && a.showExisting() {
		return nil // already running: its window has been brought up
	}
	go removeOldBuild()
	b := make([]byte, 16)
	rand.Read(b)
	token := hex.EncodeToString(b)
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return err
	}
	base := "http://" + ln.Addr().String()
	url := base + "/#" + token
	a.mu.Lock()
	a.quit = make(chan struct{})
	a.windowURL = url
	a.started = time.Now()
	a.mu.Unlock()
	a.writeRunning(runningInfo{URL: base, Token: token})
	fmt.Println(appName + " is running at:")
	fmt.Println("  " + url)
	a.resumeSharing()
	// A server left running by the launcher this one replaces (an update)
	// is picked up again. A launcher from before servers could do that
	// stopped its server and asks for it to be started again instead.
	resumeServer := os.Getenv("MODSYNC_RESUME_SERVER") != ""
	os.Unsetenv("MODSYNC_RESUME_SERVER")
	if !a.reattachServer() && resumeServer {
		go func() {
			if err := a.startServer(); err != nil {
				a.server.log("Could not start the server again after the update: %v", err)
			}
		}()
	}
	go http.Serve(ln, a.uiHandler(token))
	a.mu.Lock()
	a.startPhone()
	a.mu.Unlock()
	if open {
		if restart != "takeover" {
			a.showWindow()
		}
		go a.watchWindow()
	}
	go a.firstRunShortcuts()
	go a.watchMods()
	go a.watchForUpdates()
	go a.watchBackups()
	go a.watchServers()
	<-a.quit
	a.shutdown()
	return nil
}

// firstRunShortcuts makes the desktop and Start menu shortcuts the first
// time a released build runs. Only once: a shortcut the player deleted
// stays deleted.
func (a *App) firstRunShortcuts() {
	a.mu.Lock()
	made := a.set.ShortcutsMade
	a.mu.Unlock()
	if made || !shortcutsSupported || os.Getenv("MODSYNC_HOME") != "" {
		return
	}
	exe, err := os.Executable()
	if err != nil {
		return
	}
	makeShortcuts(exe) // best effort; the footer link can make them again
	a.mu.Lock()
	a.set.ShortcutsMade = true
	a.save()
	a.mu.Unlock()
}

// showWindow opens the interface; when its app window is closed, the
// launcher quits.
func (a *App) showWindow() {
	a.mu.Lock()
	url := a.windowURL
	a.mu.Unlock()
	a.openWindow(url, a.requestQuit)
}

// windowGrace is how long the launcher waits after its last window goes
// away before quitting, so a reload (or a second window) carries on.
var windowGrace = 4 * time.Second

func (a *App) windowOpened() {
	a.mu.Lock()
	a.windows++
	a.hadWindow = true
	a.mu.Unlock()
}

func (a *App) windowClosed() {
	a.mu.Lock()
	a.windows--
	last := a.windows == 0
	a.mu.Unlock()
	if !last {
		return
	}
	go func() {
		time.Sleep(windowGrace)
		a.mu.Lock()
		gone := a.windows == 0
		phone := a.phoneLn != nil
		a.mu.Unlock()
		// With phone access on the launcher stays, unseen, so the phone
		// still has something to talk to; opening The Psychos again
		// brings its window back.
		if gone && !phone {
			a.requestQuit()
		}
	}()
}

// hosting reports whether closing now would cut something off: sharing
// mods, a running Minecraft server, or a sync in progress.
func (a *App) hosting() bool {
	status, _ := a.server.snapshot()
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.sharing != nil || status != serverStopped || a.job.Running
}

// watchWindow is the safety net for a window that never appeared at all
// (no browser could be started): with nothing being hosted, the launcher
// quits after a few minutes rather than lingering unseen.
func (a *App) watchWindow() {
	for {
		time.Sleep(15 * time.Second)
		a.mu.Lock()
		had := a.hadWindow
		a.mu.Unlock()
		if had {
			return // from here on the open connection decides
		}
		a.mu.Lock()
		phone := a.phoneLn != nil
		a.mu.Unlock()
		if time.Since(a.started) > 3*time.Minute && !a.hosting() && !phone {
			a.requestQuit()
			return
		}
	}
}

func (a *App) requestQuit() {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.quit != nil && !a.quitting {
		a.quitting = true
		close(a.quit)
	}
}
