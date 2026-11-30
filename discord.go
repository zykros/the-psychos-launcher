package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"
)

// Relaying the Minecraft server's chat and events to a Discord channel
// through a webhook the host sets on the Server tab. The launcher already
// reads the server's console, so no mod is needed: it recognises chat,
// joins, leaves, deaths and advancements in that output.

var discordWebhookRe = regexp.MustCompile(`^https://(?:canary\.|ptb\.)?discord(?:app)?\.com/api/webhooks/\d{5,25}/[A-Za-z0-9_-]{20,200}$`)

func validDiscordWebhook(u string) bool { return discordWebhookRe.MatchString(u) }

// discordHint is safe to show on screen: enough to recognise which webhook
// is saved, without revealing it.
func discordHint(u string) string {
	if len(u) < 8 {
		return ""
	}
	return "…" + u[len(u)-5:]
}

// discordKinds are the kinds of news, each of which can go to a Discord
// channel of its own. A kind with no channel set goes to the chat channel,
// so one webhook is enough to get everything except commands and the mod
// list, which are only ever sent to a channel chosen for them.
var discordKinds = []string{"status", "chat", "commands", "advancements", "deaths", "mods"}

func isDiscordKind(k string) bool {
	for _, x := range discordKinds {
		if x == k {
			return true
		}
	}
	return false
}

// hookFor picks the webhook a kind of news goes to.
func hookFor(hooks map[string]string, kind string) string {
	if h := hooks[kind]; h != "" || kind == "commands" || kind == "mods" {
		return h
	}
	return hooks["chat"]
}

// sortHooks reads a pasted list of webhook addresses, one a line with a
// word saying what it is for ("Deaths: https://..."), and says which kind
// each belongs to. Lines it cannot place are returned as they were.
func sortHooks(text string) (found map[string]string, unclear []string) {
	found = map[string]string{}
	words := []struct{ kind, re string }{
		{"mods", `\bmods?\b|mod ?list`}, {"commands", `command`}, {"advancements", `achiev|advanc`}, {"deaths", `death|die`},
		{"status", `status|online|offline|start|stop`}, {"chat", `chat|log ?in|log ?out|join|leave|message`},
	}
	urlRe := regexp.MustCompile(`https://\S+`)
	for _, line := range strings.Split(text, "\n") {
		u := urlRe.FindString(line)
		if u == "" {
			continue
		}
		u = strings.TrimRight(u, ".,;)>")
		label := strings.ToLower(strings.Replace(line, u, "", 1))
		kind := ""
		for _, w := range words {
			if regexp.MustCompile(w.re).MatchString(label) {
				kind = w.kind
				break
			}
		}
		if kind == "" || !validDiscordWebhook(u) || found[kind] != "" {
			unclear = append(unclear, strings.TrimSpace(strings.Replace(line, u, "(address)", 1)))
			continue
		}
		found[kind] = u
	}
	return found, unclear
}

// gameEvent is something worth telling Discord about.
type gameEvent struct {
	Player string // set for chat, shown as the message's author
	Text   string
	Kind   string // which Discord channel it belongs in (see discordKinds)
	Died   string // set for a death: who it was
	Cause  string // and how the console put it ("fell from a high place")
}

var (
	// "[12:34:56] [Server thread/INFO]: message", with whatever logger tag a mod loader adds.
	consoleLineRe = regexp.MustCompile(`^\[\d\d:\d\d:\d\d\] \[Server thread/INFO\](?: \[[^\]]*\]| \([^)]*\))?: (.*)$`)
	chatLineRe    = regexp.MustCompile(`^(?:\[Not Secure\] )?<([A-Za-z0-9_]{1,16})> (.*)$`)
	playerNameRe  = regexp.MustCompile(`^[A-Za-z0-9_]{1,16}$`)
)

// Console lines that begin with a player's name but are not news.
var notNews = []string{"lost connection", "moved too quickly", "moved wrongly", "issued server command", "logged in with entity id", "has the following entity data"}

// chatWatcher turns the server's console lines into events. It follows who
// is online, which is how it tells a death message ("Steve fell from a high
// place") from any other line that happens to start with a word.
type chatWatcher struct {
	online map[string]bool
}

func (w *chatWatcher) parse(line string) *gameEvent {
	m := consoleLineRe.FindStringSubmatch(line)
	if m == nil {
		return nil
	}
	msg := formatCodeRe.ReplaceAllString(m[1], "")
	if w.online == nil {
		w.online = map[string]bool{}
	}
	if c := chatLineRe.FindStringSubmatch(msg); c != nil {
		return &gameEvent{Kind: "chat", Player: c[1], Text: c[2]}
	}
	name, rest, ok := strings.Cut(msg, " ")
	if !ok || !playerNameRe.MatchString(name) {
		return nil
	}
	switch {
	case rest == "joined the game":
		w.online[name] = true
		return &gameEvent{Kind: "chat", Text: "**" + name + "** joined the game"}
	case rest == "left the game":
		delete(w.online, name)
		return &gameEvent{Kind: "chat", Text: "**" + name + "** left the game"}
	case !w.online[name]:
		return nil
	}
	for _, skip := range notNews {
		if strings.Contains(rest, skip) {
			return nil
		}
	}
	if strings.HasPrefix(rest, "has made the advancement ") || strings.HasPrefix(rest, "has completed the challenge ") || strings.HasPrefix(rest, "has reached the goal ") {
		return &gameEvent{Kind: "advancements", Text: "**" + name + "** " + rest}
	}
	return &gameEvent{Kind: "deaths", Text: "**" + name + "** " + rest, Died: name, Cause: rest} // what is left is a death message
}

// discordRelay posts events to a webhook, one at a time and in order.
type discordRelay struct {
	mu      sync.Mutex
	queue   []map[string]any
	running bool
	lastErr string
}

var discordClient = &http.Client{Timeout: 15 * time.Second}

// postDiscord sends one message. It returns how long to wait before trying
// again when Discord asks for that.
func postDiscord(webhook string, payload map[string]any) (retryAfter time.Duration, err error) {
	// Game chat must never be able to ping @everyone or anyone else.
	payload["allowed_mentions"] = map[string]any{"parse": []string{}}
	body, _ := json.Marshal(payload)
	req, _ := http.NewRequest("POST", webhook, bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("User-Agent", userAgent)
	resp, err := discordClient.Do(req)
	if err != nil {
		return 0, errors.New("could not reach Discord")
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(io.LimitReader(resp.Body, 64<<10))
	switch {
	case resp.StatusCode == 429:
		var r struct {
			RetryAfter float64 `json:"retry_after"`
		}
		json.Unmarshal(data, &r)
		wait := time.Duration(r.RetryAfter * float64(time.Second))
		if s, err := strconv.ParseFloat(resp.Header.Get("Retry-After"), 64); err == nil && wait == 0 {
			wait = time.Duration(s * float64(time.Second))
		}
		if wait <= 0 || wait > time.Minute {
			wait = 5 * time.Second
		}
		return wait, errors.New("Discord asked to slow down")
	case resp.StatusCode == 401 || resp.StatusCode == 403 || resp.StatusCode == 404:
		return 0, errors.New("Discord does not recognise that webhook; it may have been deleted. Create a new one and paste it in")
	case resp.StatusCode >= 300:
		return 0, fmt.Errorf("Discord refused the message (%d)", resp.StatusCode)
	}
	return 0, nil
}

func discordPayload(serverName string, e gameEvent) map[string]any {
	text := e.Text
	if r := []rune(text); len(r) > 1800 {
		text = string(r[:1800]) + "…"
	}
	name := serverName
	if e.Player != "" {
		name = e.Player
	}
	if r := []rune(name); len(r) > 80 {
		name = string(r[:80])
	}
	if strings.TrimSpace(name) == "" {
		name = "Minecraft"
	}
	return map[string]any{"content": text, "username": name}
}

// send queues an event for webhook; messages go out in the background.
func (d *discordRelay) send(webhook, serverName string, e gameEvent) {
	if webhook == "" || strings.TrimSpace(e.Text) == "" {
		return
	}
	d.mu.Lock()
	if len(d.queue) < 200 { // a chat flood drops messages rather than piling up
		p := discordPayload(serverName, e)
		p["_webhook"] = webhook
		d.queue = append(d.queue, p)
	}
	start := !d.running
	d.running = true
	d.mu.Unlock()
	if start {
		go d.drain()
	}
}

func (d *discordRelay) drain() {
	for {
		d.mu.Lock()
		if len(d.queue) == 0 {
			d.running = false
			d.mu.Unlock()
			return
		}
		p := d.queue[0]
		d.queue = d.queue[1:]
		d.mu.Unlock()
		webhook, _ := p["_webhook"].(string)
		delete(p, "_webhook")
		var err error
		for attempt := 0; attempt < 3; attempt++ {
			var wait time.Duration
			if wait, err = postDiscord(webhook, p); err == nil || wait == 0 {
				break
			}
			time.Sleep(wait)
		}
		d.mu.Lock()
		if err != nil {
			d.lastErr = err.Error()
		} else {
			d.lastErr = ""
		}
		d.mu.Unlock()
		time.Sleep(350 * time.Millisecond) // stay well inside Discord's limits
	}
}

func (d *discordRelay) status() string {
	d.mu.Lock()
	defer d.mu.Unlock()
	return d.lastErr
}
