package main

import (
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestPhoneNet(t *testing.T) {
	for host, want := range map[string]bool{
		"192.168.1.20": true, "10.0.0.5": true, "172.16.9.1": true, "127.0.0.1": true, "100.64.0.1": true, "100.127.255.254": true,
		"::1": true, "fe80::1%eth0": true, "fd00::5": true,
		"8.8.8.8": false, "100.128.0.1": false, "100.63.255.255": false, "172.32.0.1": false, "203.0.113.9": false, "2001:db8::1": false,
		"example.com": false, "": false, "192.168.1.20.evil.example": false,
	} {
		if got := phoneNet(host); got != want {
			t.Errorf("phoneNet(%q) = %v, want %v", host, got, want)
		}
	}
}

// The phone page gets the Server tab and nothing else, only with its code,
// and only from and to private addresses.
func TestPhoneHandler(t *testing.T) {
	a := newAppAt(t.TempDir())
	h := a.phoneHandler("phone-code")
	ask := func(method, path, code, from, host string) (int, string) {
		r := httptest.NewRequest(method, path, strings.NewReader("{}"))
		r.RemoteAddr, r.Host = from, host
		if code != "" {
			r.Header.Set("X-Token", code)
		}
		w := httptest.NewRecorder()
		h.ServeHTTP(w, r)
		body, _ := io.ReadAll(w.Body)
		return w.Code, string(body)
	}
	const home, here = "192.168.1.77:50000", "192.168.1.20:25590"

	if code, body := ask("GET", "/", "", home, here); code != 200 || !strings.Contains(body, "<html data-phone") {
		t.Fatalf("the page: %d", code)
	}
	if code, body := ask("GET", "/api/state", "phone-code", home, here); code != 200 || !strings.Contains(body, `"server"`) {
		t.Fatalf("state: %d %s", code, body)
	}
	if code, _ := ask("GET", "/api/server/players", "phone-code", "100.101.1.2:4000", "100.99.3.4:25590"); code == 403 {
		t.Fatal("a Tailscale phone was refused the players list")
	}
	// Without the code, or with a wrong one.
	for _, code := range []string{"", "wrong", "phone-cod"} {
		if got, _ := ask("GET", "/api/state", code, home, here); got != 403 {
			t.Errorf("code %q: %d", code, got)
		}
	}
	// From the internet, or asked for by a name or a public address.
	for _, c := range [][2]string{{"8.8.8.8:999", here}, {home, "203.0.113.5:25590"}, {home, "evil.example:25590"}, {home, "evil.example"}} {
		if got, _ := ask("GET", "/api/state", "phone-code", c[0], c[1]); got != 403 {
			t.Errorf("from %s to %s: %d", c[0], c[1], got)
		}
		if got, _ := ask("GET", "/", "", c[0], c[1]); got != 403 {
			t.Errorf("page from %s to %s: %d", c[0], c[1], got)
		}
	}
	// Everything that is not the Server tab, even with the code.
	for _, path := range []string{"/api/quit", "/api/alive?t=phone-code", "/api/update/restart", "/api/update/check", "/api/show", "/api/join", "/api/play", "/api/remove", "/api/open",
		"/api/host/share", "/api/host/mod-add", "/api/host/mod-remove", "/api/host/import", "/api/host/export", "/api/host/open", "/api/memory", "/api/shortcuts",
		"/api/phone", "/api/phone/set", "/api/phone/new-code", "/api/server/open", "/api/server/open-backups", "/api/server/../quit", "/api//quit", "/x"} {
		if got, _ := ask("POST", path, "phone-code", home, here); got != 403 {
			t.Errorf("%s: %d, want 403", path, got)
		}
	}
}

// Switching phone access on opens the page on the network; off closes it;
// a new code shuts the old one out.
func TestPhoneOnOff(t *testing.T) {
	old := phoneAddresses
	phoneAddresses = func() []string { return []string{"192.168.1.20", "100.99.3.4"} }
	t.Cleanup(func() { phoneAddresses = old })
	a := newAppAt(t.TempDir())
	t.Cleanup(func() { a.mu.Lock(); a.stopPhone(); a.mu.Unlock() })
	if info := a.phoneInfo(); info["on"] != false || len(info["links"].([]map[string]any)) != 0 {
		t.Fatalf("at first: %+v", info)
	}
	a.mu.Lock()
	a.set.PhoneOn = true
	a.startPhone()
	problem := a.phoneErr
	a.mu.Unlock()
	if problem != "" {
		t.Skip("the phone port is in use on this machine: " + problem)
	}
	info := a.phoneInfo()
	links := info["links"].([]map[string]any)
	if len(links) != 2 || links[0]["tailscale"] != false || links[1]["tailscale"] != true {
		t.Fatalf("links: %+v", links)
	}
	url := links[0]["url"].(string)
	code := url[strings.Index(url, "#")+1:]
	if len(code) != 32 || !strings.HasPrefix(url, "http://192.168.1.20:25590/#") || !strings.HasPrefix(links[0]["qr"].(string), "<svg") {
		t.Fatalf("link: %s", url)
	}
	get := func(code string) int {
		r, _ := http.NewRequest("GET", "http://127.0.0.1:25590/api/state", nil)
		r.Header.Set("X-Token", code)
		resp, err := http.DefaultClient.Do(r)
		if err != nil {
			return 0
		}
		resp.Body.Close()
		return resp.StatusCode
	}
	if get(code) != 200 || get("nope") != 403 {
		t.Fatal("the page did not answer its own code only")
	}
	// The window is closed: the launcher stays for the phone.
	a.quit = make(chan struct{})
	a.mu.Lock()
	phone := a.phoneLn != nil
	a.mu.Unlock()
	if !phone {
		t.Fatal("not listening")
	}
	a.mu.Lock()
	a.set.PhoneCode = newPhoneCode()
	a.startPhone()
	fresh := a.set.PhoneCode
	a.mu.Unlock()
	if get(code) != 403 || get(fresh) != 200 {
		t.Fatal("the old code still works after a new one was made")
	}
	a.mu.Lock()
	a.set.PhoneOn = false
	a.startPhone()
	a.mu.Unlock()
	if get(fresh) != 0 {
		t.Fatal("still reachable after being switched off")
	}
}

func TestQR(t *testing.T) {
	for n, size := range map[int]int{1: 21, 14: 21, 15: 25, 26: 25, 42: 29, 62: 33, 84: 37, 106: 41} {
		m, err := qrMatrix(strings.Repeat("u", n))
		if err != nil || len(m) != size {
			t.Fatalf("%d bytes: size %d, %v", n, len(m), err)
		}
		// The three finders' centres are dark, the timing line alternates,
		// and the one module that is always dark is.
		if !m[3][3] || !m[3][size-4] || !m[size-4][3] || m[6][8] != true || m[6][9] != false || !m[size-8][8] {
			t.Fatalf("%d bytes: the fixed parts are wrong", n)
		}
	}
	if _, err := qrMatrix(strings.Repeat("u", 107)); err == nil {
		t.Fatal("too long a text was accepted")
	}
	// Reed-Solomon check words for a known message (the QR standard's own
	// worked example, version 1-M "01234567").
	got := qrCheck([]byte{0x10, 0x20, 0x0c, 0x56, 0x61, 0x80, 0xec, 0x11, 0xec, 0x11, 0xec, 0x11, 0xec, 0x11, 0xec, 0x11}, 10)
	want := []byte{0xa5, 0x24, 0xd4, 0xc1, 0xed, 0x36, 0xc7, 0x87, 0x2c, 0x55}
	if string(got) != string(want) {
		t.Fatalf("check words = %x, want %x", got, want)
	}
}
