package main

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
)

func TestModListChannel(t *testing.T) {
	if k := modKey("lithium-fabric-mc1.21.1-0.13.0.jar"); k != "lithium-fabric" || k != modKey("lithium-fabric-0.15.4+mc1.21.1.jar") {
		t.Fatalf("two versions of a mod should share a key: %q", k)
	}
	if modKey("sodium-fabric-0.8.13+mc1.21.1.jar") == modKey("sodium-extra-fabric-0.6.jar") || modKey("YungsApi-1.21.1-Fabric-5.1.8.jar") != "yungsapi" {
		t.Fatal("different mods must not share a key")
	}
	c := diffMods([]string{"a-1.0.jar", "b-1.0.jar", "c-1.0.jar"}, []string{"a-1.0.jar", "b-2.0.jar", "d-1.0.jar"})
	if fmt.Sprint(c.Added) != "[d-1.0.jar]" || fmt.Sprint(c.Removed) != "[c-1.0.jar]" || fmt.Sprint(c.Updated) != "[[b-1.0.jar b-2.0.jar]]" {
		t.Fatalf("diff = %+v", c)
	}

	var mu sync.Mutex
	var got []string
	discord := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var m struct{ Content string }
		json.NewDecoder(r.Body).Decode(&m)
		mu.Lock()
		got = append(got, m.Content)
		mu.Unlock()
		w.WriteHeader(204)
	}))
	defer discord.Close()
	take := func(n int) string {
		t.Helper()
		waitFor(t, fmt.Sprintf("%d messages", n), func() bool { mu.Lock(); defer mu.Unlock(); return len(got) >= n })
		mu.Lock()
		defer mu.Unlock()
		all := strings.Join(got, "\n")
		if len(got) != n {
			t.Fatalf("got %d messages, want %d:\n%s", len(got), n, all)
		}
		got = nil
		return all
	}

	game := t.TempDir()
	a := &App{dir: t.TempDir(), scanner: NewScanner()}
	a.set.Host = HostConfig{ID: "p1", Name: "The Psychos", GameDir: game, Loader: "fabric", Minecraft: "1.21.1"}
	for _, f := range []string{"sodium-0.5.jar", "lithium-0.13.jar", "oldgrave-1.jar"} {
		write(t, filepath.Join(game, "mods", f), "x")
	}
	a.postModChanges() // no channel yet: nothing happens, nothing is remembered
	if exists(a.modsPostedPath()) {
		t.Fatal("nothing should be recorded without a channel")
	}

	a.set.Webhooks = map[string]string{"mods": discord.URL, "chat": discord.URL + "/chat"}
	a.postModChanges()
	first := take(1)
	if !strings.Contains(first, "3 mods") || !strings.Contains(first, "lithium-0.13.jar\noldgrave-1.jar\nsodium-0.5.jar") {
		t.Fatalf("the first post should be the whole list:\n%s", first)
	}
	a.postModChanges() // nothing changed: silence
	mu.Lock()
	if len(got) != 0 {
		t.Fatalf("posted with no change: %v", got)
	}
	mu.Unlock()

	os.Remove(filepath.Join(game, "mods", "oldgrave-1.jar"))
	os.Remove(filepath.Join(game, "mods", "lithium-0.13.jar"))
	write(t, filepath.Join(game, "mods", "lithium-0.15.jar"), "x")
	write(t, filepath.Join(game, "mods", "universal-graves-3.4.jar"), "x")
	a.job.Running = true
	a.postModChanges() // in the middle of a change: wait
	a.job.Running = false
	a.postModChanges()
	change := take(1)
	for _, want := range []string{"1 added, 1 removed, 1 updated. Now 3 mods", "+ universal-graves-3.4.jar", "- oldgrave-1.jar", "- lithium-0.13.jar\n+ lithium-0.15.jar   (updated)", "```diff"} {
		if !strings.Contains(change, want) {
			t.Fatalf("missing %q in:\n%s", want, change)
		}
	}
	if strings.Contains(change, "sodium-0.5.jar") {
		t.Fatalf("a change should not repeat the whole list:\n%s", change)
	}
	// The whole list again only when asked for.
	if err := a.postModList(); err != nil {
		t.Fatal(err)
	}
	if full := take(1); !strings.Contains(full, "mod list: 3 mods") || !strings.Contains(full, "lithium-0.15.jar\nsodium-0.5.jar\nuniversal-graves-3.4.jar") {
		t.Fatalf("full list:\n%s", full)
	}

	// A long list is split into messages Discord accepts, losing nothing.
	var many []string
	for i := 0; i < 300; i++ {
		many = append(many, fmt.Sprintf("some-fairly-long-mod-name-number-%03d-fabric-1.21.1.jar", i))
	}
	msgs := modMessages("P", ModChange{}, many, true)
	joined := strings.Join(msgs, "\n")
	for _, m := range msgs {
		if len(m) > 1900 {
			t.Fatalf("a message of %d characters is too long for Discord", len(m))
		}
	}
	if len(msgs) < 5 || strings.Count(joined, ".jar") != 300 {
		t.Fatalf("%d messages holding %d mods", len(msgs), strings.Count(joined, ".jar"))
	}

	// The mods folder vanishing (a drive unplugged) is not "everything removed".
	os.Rename(filepath.Join(game, "mods"), filepath.Join(game, "mods-away"))
	a.postModChanges()
	mu.Lock()
	if len(got) != 0 {
		t.Fatalf("posted when the folder was missing: %v", got)
	}
	mu.Unlock()
}

// With a real pack (opt-in): MODSYNC_CHECK_DIR=/path/to/mods go test -run TestRealModCheck -v .
func TestRealModCheck(t *testing.T) {
	dir := os.Getenv("MODSYNC_CHECK_DIR")
	if dir == "" {
		t.Skip("set MODSYNC_CHECK_DIR to run")
	}
	problems := checkMods(dir)
	t.Logf("%d problems", len(problems))
	for _, p := range problems {
		t.Logf("  %s", p.Text)
	}
}

// A kind of news that is switched off, or Discord switched off as a whole,
// sends nothing; the webhook stays saved and works again when switched on.
func TestDiscordSwitches(t *testing.T) {
	a := &App{}
	a.set.Webhooks = map[string]string{"chat": "C", "deaths": "D", "mods": "M"}
	want := func(kind, hook string) {
		t.Helper()
		if got := a.liveHook(kind); got != hook {
			t.Errorf("%s goes to %q, want %q", kind, got, hook)
		}
	}
	want("chat", "C")
	want("status", "C") // no channel of its own: the chat channel
	a.set.WebhooksOff = map[string]bool{"chat": true, "deaths": true}
	want("chat", "")
	want("deaths", "")
	want("status", "C") // its own switch is still on
	want("mods", "M")
	a.set.WebhooksOff = map[string]bool{"status": true}
	want("status", "")
	want("chat", "C")
	a.set.WebhooksOff, a.set.DiscordOff = nil, true
	for _, k := range discordKinds {
		want(k, "")
	}
	if a.set.Webhooks["deaths"] != "D" {
		t.Error("switching off forgot a webhook")
	}
}
