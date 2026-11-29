package main

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

// The Minecraft server keeps its settings in server.properties. The Server
// tab edits the handful most hosts care about and leaves every other line
// (and anything the host changed by hand) exactly as it is.

// ServerProps are the settings offered on the Server tab.
type ServerProps struct {
	Name       string `json:"name"`       // "motd": the name shown in the multiplayer list
	Port       int    `json:"port"`       // "server-port"
	MaxPlayers int    `json:"maxPlayers"` // "max-players"
	Difficulty string `json:"difficulty"` // peaceful | easy | normal | hard
	GameMode   string `json:"gameMode"`   // survival | creative | adventure
	PvP        bool   `json:"pvp"`
}

func defaultServerProps(packName string) ServerProps {
	if packName == "" {
		packName = "A Minecraft Server"
	}
	return ServerProps{Name: packName, Port: 25565, MaxPlayers: 20, Difficulty: "easy", GameMode: "survival", PvP: true}
}

func oneOf(v string, allowed ...string) bool {
	for _, a := range allowed {
		if v == a {
			return true
		}
	}
	return false
}

func (p *ServerProps) validate(sharePort int) error {
	p.Name = strings.Join(strings.Fields(p.Name), " ") // no line breaks or runs of spaces
	switch {
	case p.Name == "" || len([]rune(p.Name)) > 59:
		return errors.New("the server name must be 1 to 59 characters")
	case p.Port < 1024 || p.Port > 65535:
		return errors.New("the server port must be between 1024 and 65535 (25565 is the usual one)")
	case p.Port == sharePort:
		return fmt.Errorf("port %d is your share port; the server needs a different one (25565 is the usual one)", sharePort)
	case p.MaxPlayers < 1 || p.MaxPlayers > 1000:
		return errors.New("max players must be between 1 and 1000")
	case !oneOf(p.Difficulty, "peaceful", "easy", "normal", "hard"):
		return errors.New("difficulty must be peaceful, easy, normal or hard")
	case !oneOf(p.GameMode, "survival", "creative", "adventure"):
		return errors.New("game mode must be survival, creative or adventure")
	}
	return nil
}

// Java .properties files spell non-ASCII characters and backslashes as escapes.
func propEscape(s string) string {
	var b strings.Builder
	for _, r := range s {
		switch {
		case r == '\\':
			b.WriteString(`\\`)
		case r < 0x20 || r > 0x7e:
			if r > 0xffff {
				r = '?'
			}
			fmt.Fprintf(&b, `\u%04x`, r)
		default:
			b.WriteRune(r)
		}
	}
	return b.String()
}

func propUnescape(s string) string {
	var b strings.Builder
	for i := 0; i < len(s); i++ {
		if s[i] != '\\' || i+1 >= len(s) {
			b.WriteByte(s[i])
			continue
		}
		i++
		if s[i] == 'u' && i+4 < len(s) {
			if n, err := strconv.ParseUint(s[i+1:i+5], 16, 32); err == nil {
				b.WriteRune(rune(n))
				i += 4
				continue
			}
		}
		b.WriteByte(s[i])
	}
	return b.String()
}

func propsPath(serverDir string) string { return filepath.Join(serverDir, "server.properties") }

// readServerProps returns the settings in serverDir's server.properties,
// with defaults for anything missing (or for a server not started yet).
func readServerProps(serverDir, packName string) ServerProps {
	p := defaultServerProps(packName)
	data, err := os.ReadFile(propsPath(serverDir))
	if err != nil || serverDir == "" {
		return p
	}
	for _, line := range strings.Split(string(data), "\n") {
		key, val, ok := strings.Cut(strings.TrimSpace(line), "=")
		if !ok || strings.HasPrefix(key, "#") {
			continue
		}
		val = strings.TrimSpace(val)
		switch strings.TrimSpace(key) {
		case "motd":
			if val != "" {
				p.Name = propUnescape(val)
			}
		case "server-port":
			if n, err := strconv.Atoi(val); err == nil && n > 0 && n < 65536 {
				p.Port = n
			}
		case "max-players":
			if n, err := strconv.Atoi(val); err == nil && n > 0 {
				p.MaxPlayers = n
			}
		case "difficulty":
			if oneOf(val, "peaceful", "easy", "normal", "hard") {
				p.Difficulty = val
			}
		case "gamemode":
			if oneOf(val, "survival", "creative", "adventure") {
				p.GameMode = val
			}
		case "pvp":
			p.PvP = val != "false"
		}
	}
	return p
}

// writeServerProps saves the tab's settings into server.properties, keeping
// every other line. A new file also gets the two settings a modded server
// should start with; the server fills in all remaining defaults itself.
func writeServerProps(serverDir string, p ServerProps) error {
	if err := os.MkdirAll(serverDir, 0o755); err != nil {
		return err
	}
	want := [][2]string{
		{"motd", propEscape(p.Name)}, {"server-port", strconv.Itoa(p.Port)}, {"max-players", strconv.Itoa(p.MaxPlayers)},
		{"difficulty", p.Difficulty}, {"gamemode", p.GameMode}, {"pvp", strconv.FormatBool(p.PvP)},
	}
	var lines []string
	data, err := os.ReadFile(propsPath(serverDir))
	if err == nil {
		lines = strings.Split(strings.TrimRight(strings.ReplaceAll(string(data), "\r\n", "\n"), "\n"), "\n")
	} else {
		lines = []string{
			"# Minecraft server settings, created by The Psychos launcher.",
			"# server-ip is meant to be empty: the server then accepts connections on any of this computer's addresses.",
			"server-ip=",
			// Mods add ways of moving the vanilla server mistakes for cheating.
			"allow-flight=true",
		}
	}
	done := map[string]bool{}
	for i, line := range lines {
		key, _, ok := strings.Cut(line, "=")
		key = strings.TrimSpace(key)
		if !ok || strings.HasPrefix(key, "#") {
			continue
		}
		for _, kv := range want {
			if kv[0] == key {
				lines[i] = kv[0] + "=" + kv[1]
				done[key] = true
			}
		}
	}
	for _, kv := range want {
		if !done[kv[0]] {
			lines = append(lines, kv[0]+"="+kv[1])
		}
	}
	return writeFileAtomic(propsPath(serverDir), []byte(strings.Join(lines, "\n")+"\n"))
}
