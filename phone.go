package main

import (
	"bytes"
	"crypto/rand"
	"encoding/hex"
	"fmt"
	"net"
	"net/http"
	"strings"
)

// Phone access: the Server tab, opened in a phone's browser.
//
// A second listener serves the same page and the same /api/server/...
// endpoints as the window does, with a code of its own. It is reachable
// from the home network and from Tailscale, never from the internet at
// large: a request is refused unless both the device asking and the address
// it asked for are private ones. The connection is plain http; Tailscale
// encrypts its own traffic, the home network is trusted as it is for the
// mod sharing.

// phonePort is the port the phone page is served on.
const phonePort = 25590

// tailscaleNet is the range Tailscale gives its devices.
var tailscaleNet = &net.IPNet{IP: net.IPv4(100, 64, 0, 0), Mask: net.CIDRMask(10, 32)}

// phoneNet reports whether an address is one a phone may use: this
// computer, the home network, or Tailscale.
func phoneNet(host string) bool {
	if i := strings.IndexByte(host, '%'); i >= 0 {
		host = host[:i] // an IPv6 zone
	}
	ip := net.ParseIP(host)
	return ip != nil && (ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || tailscaleNet.Contains(ip))
}

// phoneMay reports whether the phone page may ask for a path. It gets the
// Server tab: the page, the state it draws from, and the server endpoints.
// Not the ones that open a folder on the computer's own screen, and nothing
// of Play, Share, updates or the window's lifetime.
func phoneMay(path string) bool {
	if strings.Contains(path, "..") || strings.Contains(path, "//") {
		return false
	}
	switch path {
	case "/", "/favicon.ico", "/api/state":
		return true
	case "/api/server/open", "/api/server/open-backups":
		return false
	}
	return strings.HasPrefix(path, "/api/server/")
}

// phonePage is the interface with a mark on it that tells its script it is
// on a phone.
var phonePage = bytes.Replace(uiHTML, []byte("<html"), []byte("<html data-phone"), 1)

func (a *App) phoneHandler(token string) http.Handler {
	mux := a.uiMux(token)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		from, _, _ := net.SplitHostPort(r.RemoteAddr)
		to, _, err := net.SplitHostPort(r.Host)
		if err != nil {
			to = r.Host
		}
		// The address asked for must be a private one too: a web page
		// elsewhere cannot then point a name of its own at this computer.
		if !phoneNet(from) || !phoneNet(strings.Trim(to, "[]")) || !phoneMay(r.URL.Path) {
			http.Error(w, "forbidden", 403)
			return
		}
		if r.URL.Path == "/" {
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			w.Header().Set("Cache-Control", "no-store")
			w.Write(phonePage)
			return
		}
		mux.ServeHTTP(w, r)
	})
}

func newPhoneCode() string {
	b := make([]byte, 16)
	rand.Read(b)
	return hex.EncodeToString(b)
}

// startPhone opens the phone page if it is switched on. Call with a.mu held.
func (a *App) startPhone() {
	a.stopPhone()
	if !a.set.PhoneOn {
		return
	}
	if a.set.PhoneCode == "" {
		a.set.PhoneCode = newPhoneCode()
		a.save()
	}
	ln, err := net.Listen("tcp", fmt.Sprintf(":%d", phonePort))
	if err != nil {
		a.phoneErr = fmt.Sprintf("could not open port %d for the phone page (is something else using it?)", phonePort)
		return
	}
	a.phoneLn = ln
	go http.Serve(ln, a.phoneHandler(a.set.PhoneCode))
}

// stopPhone closes the phone page. Call with a.mu held.
func (a *App) stopPhone() {
	a.phoneErr = ""
	if a.phoneLn != nil {
		a.phoneLn.Close()
		a.phoneLn = nil
	}
}

// phoneAddresses lists this computer's addresses a phone could use.
var phoneAddresses = func() []string {
	var out []string
	addrs, _ := net.InterfaceAddrs()
	for _, addr := range addrs {
		if n, ok := addr.(*net.IPNet); ok && n.IP.To4() != nil && !n.IP.IsLoopback() && !n.IP.IsLinkLocalUnicast() && phoneNet(n.IP.String()) {
			out = append(out, n.IP.String())
		}
	}
	return out
}

// phoneInfo is what the Phone view shows: whether it is on, and a link and
// its QR code for each way in.
func (a *App) phoneInfo() map[string]any {
	a.mu.Lock()
	on, code, problem, listening := a.set.PhoneOn, a.set.PhoneCode, a.phoneErr, a.phoneLn != nil
	a.mu.Unlock()
	links := []map[string]any{}
	if on && listening {
		for _, ip := range phoneAddresses() {
			url := fmt.Sprintf("http://%s:%d/#%s", ip, phonePort, code)
			qr, err := qrSVG(url)
			if err != nil {
				continue
			}
			links = append(links, map[string]any{"url": url, "qr": qr, "tailscale": tailscaleNet.Contains(net.ParseIP(ip))})
		}
	}
	return map[string]any{"on": on, "error": problem, "port": phonePort, "links": links}
}
