package main

import (
	"bufio"
	"bytes"
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

// The Minecraft server does not run inside the launcher. A small helper,
// the "keeper" (this same program started as "thepsychos keeper"), runs it
// and stays up for exactly as long as the server does. The launcher talks
// to the keeper over a local connection: it reads the console from it and
// sends it commands.
//
// That is what lets the launcher update itself, or be restarted, without
// stopping the server: the keeper and the server carry on, and the new
// launcher connects to them again.
//
// The keeper is deliberately tiny and does nothing clever, because during
// an update it is still the previous version while the launcher is new.
// Its protocol must therefore stay as it is.

// keeperSpec is what the launcher asks a keeper to run.
type keeperSpec struct {
	Java     string `json:"java"`
	Jar      string `json:"jar"`
	Dir      string `json:"dir"`
	MemoryMB int    `json:"memoryMB"`
}

// keeperInfo is how a launcher finds a running keeper (keeper.json in the
// server folder).
type keeperInfo struct {
	Port  int    `json:"port"`
	Token string `json:"token"`
	PID   int    `json:"pid"`
}

func keeperInfoPath(serverDir string) string { return filepath.Join(serverDir, "keeper.json") }

// keeperReply is the answer to "what has the console said since line N".
type keeperReply struct {
	Next    int      `json:"next"`    // ask for lines after this next time
	Lines   []string `json:"lines"`   // console lines, oldest first
	Running bool     `json:"running"` // false once the server has exited
	Ready   bool     `json:"ready"`   // the server has finished starting
	ReadyAt string   `json:"readyAt,omitempty"`
	Exit    string   `json:"exit,omitempty"` // how the server ended, if not cleanly
}

const keeperKeepLines = 4000

type keeper struct {
	mu      sync.Mutex
	lines   []string
	first   int // number of the line in lines[0]
	running bool
	ready   bool
	readyAt time.Time
	exit    string
	told    bool // a launcher has been told that the server exited
	stdin   io.WriteCloser
	cmd     *exec.Cmd
}

func (k *keeper) add(line string) {
	k.mu.Lock()
	k.lines = append(k.lines, line)
	if len(k.lines) > keeperKeepLines {
		drop := len(k.lines) - keeperKeepLines
		k.lines, k.first = k.lines[drop:], k.first+drop
	}
	if !k.ready && serverReady.MatchString(line) {
		k.ready, k.readyAt = true, time.Now()
	}
	k.mu.Unlock()
}

func (k *keeper) reply(after int) keeperReply {
	k.mu.Lock()
	defer k.mu.Unlock()
	from := after + 1 - k.first
	if from < 0 {
		from = 0
	}
	if from > len(k.lines) {
		from = len(k.lines)
	}
	r := keeperReply{Next: k.first + len(k.lines) - 1, Lines: append([]string{}, k.lines[from:]...), Running: k.running, Ready: k.ready, Exit: k.exit}
	if k.ready {
		r.ReadyAt = k.readyAt.Format(time.RFC3339)
	}
	if !k.running {
		k.told = true
	}
	return r
}

// runKeeper is the keeper itself: "thepsychos keeper", with what to run in
// the MODSYNC_KEEPER environment variable.
func runKeeper() error {
	var spec keeperSpec
	if err := json.Unmarshal([]byte(os.Getenv("MODSYNC_KEEPER")), &spec); err != nil || spec.Java == "" || spec.Dir == "" {
		return errors.New("the keeper is started by the launcher, not by hand")
	}
	k := &keeper{running: true}
	cmd := exec.Command(spec.Java, fmt.Sprintf("-Xmx%dM", spec.MemoryMB), fmt.Sprintf("-Xms%dM", spec.MemoryMB/2), "-jar", spec.Jar, "nogui")
	cmd.Dir = spec.Dir
	stdin, err := cmd.StdinPipe()
	if err != nil {
		return err
	}
	pr, pw := io.Pipe()
	cmd.Stdout, cmd.Stderr = pw, pw
	hideWindow(cmd)

	b := make([]byte, 16)
	rand.Read(b)
	token := hex.EncodeToString(b)
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return err
	}
	infoPath := keeperInfoPath(spec.Dir)
	defer os.Remove(infoPath)

	if err := cmd.Start(); err != nil {
		k.add(fmt.Sprintf("Could not start Java: %v", err))
		k.running, k.exit = false, "could not start"
	} else {
		k.cmd, k.stdin = cmd, stdin
		go func() {
			sc := bufio.NewScanner(pr)
			sc.Buffer(make([]byte, 64<<10), 1<<20)
			for sc.Scan() {
				k.add(sc.Text())
			}
		}()
		go func() {
			err := cmd.Wait()
			pw.Close()
			time.Sleep(200 * time.Millisecond) // the last lines
			k.mu.Lock()
			k.running = false
			if err != nil {
				k.exit = err.Error()
			}
			k.mu.Unlock()
		}()
	}

	mux := http.NewServeMux()
	guard := func(fn http.HandlerFunc) http.HandlerFunc {
		return func(w http.ResponseWriter, r *http.Request) {
			if subtle.ConstantTimeCompare([]byte(r.Header.Get("X-Token")), []byte(token)) != 1 {
				http.Error(w, "forbidden", 403)
				return
			}
			fn(w, r)
		}
	}
	// Lines after a given number. With wait=1 the answer is held back for a
	// while if there is nothing new, so the launcher need not ask in a rush.
	mux.HandleFunc("/lines", guard(func(w http.ResponseWriter, r *http.Request) {
		after, _ := strconv.Atoi(r.URL.Query().Get("after"))
		if r.URL.Query().Get("after") == "" {
			after = -1
		}
		deadline := time.Now().Add(10 * time.Second)
		for r.URL.Query().Get("wait") == "1" && time.Now().Before(deadline) && r.Context().Err() == nil {
			k.mu.Lock()
			news := k.first+len(k.lines)-1 > after || !k.running
			k.mu.Unlock()
			if news {
				break
			}
			time.Sleep(100 * time.Millisecond)
		}
		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(k.reply(after))
	}))
	mux.HandleFunc("/command", guard(func(w http.ResponseWriter, r *http.Request) {
		line, _ := io.ReadAll(io.LimitReader(r.Body, 4096))
		text := strings.TrimSpace(string(line))
		k.mu.Lock()
		in, running := k.stdin, k.running
		k.mu.Unlock()
		if text == "" || strings.ContainsAny(text, "\r\n") || in == nil || !running {
			http.Error(w, "the server is not running", 409)
			return
		}
		if _, err := io.WriteString(in, text+"\n"); err != nil {
			http.Error(w, err.Error(), 500)
		}
	}))
	mux.HandleFunc("/kill", guard(func(w http.ResponseWriter, r *http.Request) {
		if k.cmd != nil && k.cmd.Process != nil {
			k.cmd.Process.Kill()
		}
	}))
	go http.Serve(ln, mux)

	info, _ := json.Marshal(keeperInfo{Port: ln.Addr().(*net.TCPAddr).Port, Token: token, PID: os.Getpid()})
	if err := writeFileAtomic(infoPath, info); err != nil {
		if k.cmd != nil && k.cmd.Process != nil {
			k.cmd.Process.Kill()
		}
		return err
	}

	// Stay for as long as the server runs, then long enough for a launcher
	// to hear that it has ended.
	for {
		time.Sleep(250 * time.Millisecond)
		k.mu.Lock()
		running := k.running
		k.mu.Unlock()
		if !running {
			break
		}
	}
	for i := 0; i < 60; i++ {
		k.mu.Lock()
		told := k.told
		k.mu.Unlock()
		if told {
			time.Sleep(300 * time.Millisecond)
			break
		}
		time.Sleep(250 * time.Millisecond)
	}
	return nil
}

// keeperClient is the launcher's end of the connection.
type keeperClient struct {
	base, token string
}

var keeperHTTP = &http.Client{Timeout: 25 * time.Second}

func (c *keeperClient) do(method, path string, body []byte) ([]byte, error) {
	req, err := http.NewRequest(method, c.base+path, bytes.NewReader(body))
	if err != nil {
		return nil, err
	}
	req.Header.Set("X-Token", c.token)
	resp, err := keeperHTTP.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(io.LimitReader(resp.Body, 16<<20))
	if resp.StatusCode != 200 {
		return nil, errors.New(strings.TrimSpace(string(data)))
	}
	return data, nil
}

func (c *keeperClient) lines(after int, wait bool) (*keeperReply, error) {
	q := url.Values{"after": {strconv.Itoa(after)}}
	if wait {
		q.Set("wait", "1")
	}
	data, err := c.do("GET", "/lines?"+q.Encode(), nil)
	if err != nil {
		return nil, err
	}
	var r keeperReply
	if err := json.Unmarshal(data, &r); err != nil {
		return nil, err
	}
	return &r, nil
}

func (c *keeperClient) command(line string) error {
	_, err := c.do("POST", "/command", []byte(line))
	return err
}

// findKeeper returns the keeper running the server in serverDir, if one
// is; a note left behind by one that is gone is cleared away.
func findKeeper(serverDir string) (*keeperClient, *keeperReply) {
	data, err := os.ReadFile(keeperInfoPath(serverDir))
	if err != nil {
		return nil, nil
	}
	var info keeperInfo
	if json.Unmarshal(data, &info) != nil || info.Port <= 0 || info.Token == "" {
		os.Remove(keeperInfoPath(serverDir))
		return nil, nil
	}
	c := &keeperClient{base: fmt.Sprintf("http://127.0.0.1:%d", info.Port), token: info.Token}
	r, err := c.lines(-1, false)
	if err != nil {
		os.Remove(keeperInfoPath(serverDir))
		return nil, nil
	}
	return c, r
}

// startKeeper starts a keeper for the given server and waits for it to be
// reachable.
func startKeeper(spec keeperSpec) (*keeperClient, error) {
	exe, err := os.Executable()
	if err != nil {
		return nil, err
	}
	os.Remove(keeperInfoPath(spec.Dir))
	env, _ := json.Marshal(spec)
	cmd := exec.Command(exe, "keeper")
	cmd.Dir = spec.Dir
	cmd.Env = append(os.Environ(), "MODSYNC_KEEPER="+string(env))
	detach(cmd)
	if err := cmd.Start(); err != nil {
		return nil, fmt.Errorf("could not start the server helper: %w", err)
	}
	exited := make(chan struct{})
	go func() { cmd.Wait(); close(exited) }()
	for i := 0; i < 100; i++ {
		if fileExists(keeperInfoPath(spec.Dir)) {
			if c, _ := findKeeper(spec.Dir); c != nil {
				return c, nil
			}
		}
		select {
		case <-exited:
			return nil, errors.New("the server helper stopped straight away (antivirus software sometimes blocks it)")
		case <-time.After(100 * time.Millisecond):
		}
	}
	cmd.Process.Kill()
	return nil, errors.New("the server helper did not start")
}
