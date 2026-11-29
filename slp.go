package main

import (
	"bufio"
	"encoding/binary"
	"encoding/json"
	"errors"
	"io"
	"net"
	"regexp"
	"strconv"
	"strings"
	"time"
)

// Asking a Minecraft server how it is doing, the same way the game's
// multiplayer list does ("Server List Ping"): is it up, who is playing, and
// what name and icon it shows.

// ServerStatus is what the Play tab shows for a joined pack's server.
type ServerStatus struct {
	Online  bool     `json:"online"`
	Players int      `json:"players"`
	Max     int      `json:"max"`
	Names   []string `json:"names"`             // who is playing, when the server says
	Motd    string   `json:"motd,omitempty"`    // the server's own name line
	Icon    string   `json:"icon,omitempty"`    // a data: URL of its 64x64 icon
	Address string   `json:"address,omitempty"` // the address that answered
}

func writeVarInt(buf []byte, v int32) []byte {
	u := uint32(v)
	for {
		b := byte(u & 0x7f)
		u >>= 7
		if u != 0 {
			buf = append(buf, b|0x80)
		} else {
			return append(buf, b)
		}
	}
}

func readVarInt(r io.ByteReader) (int32, error) {
	var out uint32
	for shift := uint(0); shift < 35; shift += 7 {
		b, err := r.ReadByte()
		if err != nil {
			return 0, err
		}
		out |= uint32(b&0x7f) << shift
		if b&0x80 == 0 {
			return int32(out), nil
		}
	}
	return 0, errors.New("malformed number from server")
}

var (
	formatCodeRe = regexp.MustCompile(`§.`)
	iconDataRe   = regexp.MustCompile(`^data:image/png;base64,[A-Za-z0-9+/=\s]+$`)
)

// chatText flattens the game's text format (a string, or nested objects with
// "text" and "extra") into plain text.
func chatText(raw json.RawMessage) string {
	var s string
	if json.Unmarshal(raw, &s) == nil {
		return s
	}
	var list []json.RawMessage
	if json.Unmarshal(raw, &list) == nil {
		var b strings.Builder
		for _, item := range list {
			b.WriteString(chatText(item))
		}
		return b.String()
	}
	var obj struct {
		Text  string          `json:"text"`
		Extra json.RawMessage `json:"extra"`
	}
	if json.Unmarshal(raw, &obj) != nil {
		return ""
	}
	if len(obj.Extra) > 0 {
		return obj.Text + chatText(obj.Extra)
	}
	return obj.Text
}

// pingServer asks the Minecraft server at addr ("host" or "host:port") for
// its status.
func pingServer(addr string, timeout time.Duration) (*ServerStatus, error) {
	host, portText, err := net.SplitHostPort(addr)
	if err != nil {
		host, portText = addr, "25565"
	}
	port, err := strconv.Atoi(portText)
	if err != nil || port < 1 || port > 65535 {
		return nil, errors.New("bad server address")
	}
	conn, err := net.DialTimeout("tcp", net.JoinHostPort(host, portText), timeout)
	if err != nil {
		return nil, err
	}
	defer conn.Close()
	conn.SetDeadline(time.Now().Add(timeout))

	// Handshake (asking for status), then the status request itself.
	body := writeVarInt(nil, 0x00)
	body = writeVarInt(body, 767) // any protocol version does for a status query
	body = writeVarInt(body, int32(len(host)))
	body = append(body, host...)
	body = binary.BigEndian.AppendUint16(body, uint16(port))
	body = writeVarInt(body, 1)
	packet := append(writeVarInt(nil, int32(len(body))), body...)
	packet = append(packet, 0x01, 0x00)
	if _, err := conn.Write(packet); err != nil {
		return nil, err
	}

	r := bufio.NewReader(conn)
	if _, err := readVarInt(r); err != nil { // packet length
		return nil, err
	}
	if id, err := readVarInt(r); err != nil || id != 0 {
		return nil, errors.New("unexpected reply from server")
	}
	n, err := readVarInt(r)
	if err != nil || n <= 0 || n > 1<<20 {
		return nil, errors.New("unexpected reply from server")
	}
	data := make([]byte, n)
	if _, err := io.ReadFull(r, data); err != nil {
		return nil, err
	}
	var reply struct {
		Description json.RawMessage `json:"description"`
		Players     struct {
			Online int `json:"online"`
			Max    int `json:"max"`
			Sample []struct {
				Name string `json:"name"`
			} `json:"sample"`
		} `json:"players"`
		Favicon string `json:"favicon"`
	}
	if err := json.Unmarshal(data, &reply); err != nil {
		return nil, errors.New("unexpected reply from server")
	}
	st := &ServerStatus{Online: true, Players: reply.Players.Online, Max: reply.Players.Max, Names: []string{}, Address: addr}
	for _, p := range reply.Players.Sample {
		if name := strings.TrimSpace(formatCodeRe.ReplaceAllString(p.Name, "")); name != "" && len(name) <= 40 && len(st.Names) < 20 {
			st.Names = append(st.Names, name)
		}
	}
	motd := strings.Join(strings.Fields(formatCodeRe.ReplaceAllString(chatText(reply.Description), "")), " ")
	if len([]rune(motd)) > 80 {
		motd = string([]rune(motd)[:80])
	}
	st.Motd = motd
	if len(reply.Favicon) <= 60000 && iconDataRe.MatchString(reply.Favicon) {
		st.Icon = strings.Join(strings.Fields(reply.Favicon), "")
	}
	return st, nil
}

// pingFirst tries the addresses in order and returns the first answer.
func pingFirst(addrs []string, timeout time.Duration) *ServerStatus {
	for _, a := range addrs {
		if st, err := pingServer(a, timeout); err == nil {
			return st
		}
	}
	return &ServerStatus{Names: []string{}}
}
