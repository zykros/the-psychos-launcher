package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

// TestLiveLaunch downloads a real Minecraft + Fabric install from Mojang and
// starts it, to prove the classpath and arguments are right. It is slow and
// needs the network and a display, so it only runs when asked:
//
//	MODSYNC_LIVE_DIR=/some/cache/dir go test -run TestLiveLaunch -v .
//
// It uses a placeholder player, which is enough to reach the game's startup
// log; real sign-in is exercised by TestAuthChain against fake services.
func TestLiveLaunch(t *testing.T) {
	root := os.Getenv("MODSYNC_LIVE_DIR")
	if root == "" {
		t.Skip("set MODSYNC_LIVE_DIR to run")
	}
	pr := Progress{Log: func(s string) { t.Log(s) }}
	pack := &Pack{ID: "live", Loader: "fabric", Minecraft: "1.21.1", LoaderVersion: "0.16.9", VersionID: "fabric-loader-0.16.9-1.21.1"}
	if v := os.Getenv("MODSYNC_LIVE_VANILLA"); v != "" {
		pack = &Pack{ID: "live", Loader: "vanilla", Minecraft: v}
	}
	if err := ensureLoader(root, pack, "", func(s string) { t.Log(s) }); err != nil {
		t.Fatal(err)
	}
	start := time.Now()
	plan, err := prepareGame(root, pack.VersionID, pr)
	if err != nil {
		t.Fatal(err)
	}
	t.Logf("prepared in %s: java=%s, %d classpath entries", time.Since(start).Round(time.Second), plan.Java, len(plan.Classpath))
	instance := filepath.Join(root, "instance")
	os.MkdirAll(filepath.Join(instance, "mods"), 0o755)
	cmdline := gameCommand(root, instance, plan, Player{Name: "Tester", UUID: "00000000000000000000000000000000", Token: "0"}, 2048)
	for _, a := range cmdline {
		if strings.Contains(a, "${") && !strings.Contains(a, "${resolution") && !strings.Contains(a, "${quickPlay") {
			t.Errorf("unreplaced placeholder in argument %q", a)
		}
	}
	cmd, exited, err := startGame(cmdline, instance)
	if cmd != nil {
		defer cmd.Process.Kill()
	}
	logPath := filepath.Join(instance, "logs", "launcher-output.log")
	deadline := time.After(90 * time.Second)
	for {
		out := tailFile(logPath, 1<<20)
		if strings.Contains(out, "Setting user: Tester") {
			t.Logf("game reached startup:\n%s", tailFile(logPath, 1800))
			return
		}
		select {
		case <-exited:
			t.Fatalf("game exited before startup (start err: %v):\n%s", err, tailFile(logPath, 4000))
		case <-deadline:
			t.Fatalf("game did not reach startup in time:\n%s", tailFile(logPath, 4000))
		case <-time.After(time.Second):
		}
	}
}
