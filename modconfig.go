package main

import (
	"archive/zip"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode/utf8"
)

// Mod settings on the Server tab. Mods keep their settings as files in the
// server's config folder; this finds them, files each under the mod it
// belongs to, and lets the host change them without leaving the launcher.
//
// A file in a format understood here (JSON with or without comments, TOML,
// .properties) is offered as a form: a switch, number or text box for every
// plain value. A change made in the form replaces only that value's
// characters in the file, so comments, order and layout stay exactly as the
// mod wrote them. Everything else (lists, other formats) is edited as text.
//
// Only files inside the server's own config folder can be read or written,
// and the version before the last save is kept so it can be undone.

const (
	cfgMaxSize   = 384 << 10 // larger files are not offered for editing
	cfgMaxFiles  = 4000
	cfgMaxFields = 800
	cfgMaxDepth  = 8
	cfgUndoDir   = ".psychos-config-undo"
)

// cfgFormats says how each kind of file is read: "json", "toml" and "props"
// get a form, "text" is edited as text only.
var cfgFormats = map[string]string{
	".json": "json", ".json5": "json", ".jsonc": "json",
	".toml": "toml", ".properties": "props",
	".cfg": "text", ".conf": "text", ".yaml": "text", ".yml": "text",
	".ini": "text", ".txt": "text", ".snbt": "text", ".hjson": "text",
}

// ConfigFile is one settings file, named by its path inside config/.
type ConfigFile struct {
	Path string `json:"path"`
	Size int64  `json:"size"`
}

// ConfigGroup is the settings files of one mod. Mod is empty for the files
// that could not be matched to a mod.
type ConfigGroup struct {
	Mod   string       `json:"mod"`
	Files []ConfigFile `json:"files"`
}

// cfgField is one value the form can change.
type cfgField struct {
	Path    []string `json:"path"`
	Kind    string   `json:"kind"` // bool | number | string
	Value   string   `json:"value"`
	Help    string   `json:"help,omitempty"`
	Options []string `json:"options,omitempty"`
	Whole   bool     `json:"whole,omitempty"` // a number written without a decimal point

	start, end int // where the value is in the file
}

// cfgScan is what a file's form is built from.
type cfgScan struct {
	fields []cfgField
	lists  int  // lists and other values that can only be changed as text
	more   bool // the file has more values than the form shows
}

func (s *cfgScan) add(f cfgField) int {
	if len(s.fields) >= cfgMaxFields {
		s.more = true
		return -1
	}
	if len(f.Help) > 600 {
		f.Help = f.Help[:600] + "…"
	}
	s.fields = append(s.fields, f)
	return len(s.fields) - 1
}

var cfgNumberRe = regexp.MustCompile(`^-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?$`)

func cfgIsWhole(num string) bool { return !strings.ContainsAny(num, ".eE") }

func cfgJoin(a, b string) string {
	if a == "" {
		return b
	}
	if b == "" {
		return a
	}
	return a + "\n" + b
}

func cfgLine(s string, i int) int { return 1 + strings.Count(s[:min(i, len(s))], "\n") }

// ---- JSON, with or without comments ----

type cfgJSON struct {
	s   string
	i   int
	out *cfgScan
}

func (p *cfgJSON) fail(msg string) error {
	return fmt.Errorf("line %d: %s", cfgLine(p.s, p.i), msg)
}

// skip moves past blanks and comments. same is the comment text that began
// on the line the scanner was on, lead what came on later lines.
func (p *cfgJSON) skip() (same, lead string, err error) {
	newline := false
	add := func(c string) {
		if c = strings.TrimSpace(c); c == "" {
			return
		}
		if newline {
			lead = cfgJoin(lead, c)
		} else {
			same = cfgJoin(same, c)
		}
	}
	for p.i < len(p.s) {
		rest := p.s[p.i:]
		switch {
		case rest[0] == '\n':
			newline = true
			p.i++
		case rest[0] == ' ' || rest[0] == '\t' || rest[0] == '\r':
			p.i++
		case strings.HasPrefix(rest, "//"):
			end := strings.IndexByte(rest, '\n')
			if end < 0 {
				end = len(rest)
			}
			add(rest[2:end])
			p.i += end
		case strings.HasPrefix(rest, "/*"):
			end := strings.Index(rest[2:], "*/")
			if end < 0 {
				return same, lead, p.fail("a /* comment is never closed")
			}
			var lines []string
			for _, l := range strings.Split(rest[2:2+end], "\n") {
				if l = strings.TrimSpace(strings.TrimLeft(strings.TrimSpace(l), "*")); l != "" {
					lines = append(lines, l)
				}
			}
			add(strings.Join(lines, "\n"))
			if strings.Contains(rest[:end+4], "\n") {
				newline = true
			}
			p.i += end + 4
		default:
			return same, lead, nil
		}
	}
	return same, lead, nil
}

func (p *cfgJSON) str() (token string, err error) {
	q, start := p.s[p.i], p.i
	for p.i++; p.i < len(p.s); p.i++ {
		switch p.s[p.i] {
		case '\\':
			p.i++
		case '\n':
			return "", p.fail("a piece of text is missing its closing quote")
		case q:
			p.i++
			return p.s[start:p.i], nil
		}
	}
	return "", p.fail("a piece of text is missing its closing quote")
}

func cfgBare(c byte) bool {
	return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || strings.IndexByte("+-._$", c) >= 0
}

func (p *cfgJSON) bare() string {
	start := p.i
	for p.i < len(p.s) && cfgBare(p.s[p.i]) {
		p.i++
	}
	return p.s[start:p.i]
}

func cfgUnquoteJSON(token string) (string, bool) {
	if token[0] == '\'' {
		inner := token[1 : len(token)-1]
		return inner, !strings.ContainsAny(inner, "\\")
	}
	var v string
	return v, json.Unmarshal([]byte(token), &v) == nil
}

// value reads one value and returns the index of the field it became, or -1.
func (p *cfgJSON) value(path []string, inList bool, depth int) (int, error) {
	if p.i >= len(p.s) {
		return -1, p.fail("the file ends too early")
	}
	if depth > 64 {
		return -1, p.fail("nested too deeply")
	}
	switch c := p.s[p.i]; {
	case c == '{':
		return -1, p.object(path, inList, depth)
	case c == '[':
		if !inList {
			p.out.lists++
		}
		p.i++
		for {
			if _, _, err := p.skip(); err != nil {
				return -1, err
			}
			if p.i < len(p.s) && p.s[p.i] == ']' {
				p.i++
				return -1, nil
			}
			if _, err := p.value(path, true, depth+1); err != nil {
				return -1, err
			}
			if _, _, err := p.skip(); err != nil {
				return -1, err
			}
			switch {
			case p.i < len(p.s) && p.s[p.i] == ',':
				p.i++
			case p.i < len(p.s) && p.s[p.i] == ']':
			default:
				return -1, p.fail("expected , or ] in a list")
			}
		}
	case c == '"' || c == '\'':
		start := p.i
		token, err := p.str()
		if err != nil || inList {
			return -1, err
		}
		v, ok := cfgUnquoteJSON(token)
		if !ok || strings.ContainsAny(v, "\r\n") {
			p.out.lists++
			return -1, nil
		}
		return p.out.add(cfgField{Path: path, Kind: "string", Value: v, start: start, end: p.i}), nil
	default:
		start := p.i
		w := p.bare()
		switch {
		case w == "":
			return -1, p.fail(fmt.Sprintf("unexpected %q", string(c)))
		case inList:
		case w == "true" || w == "false":
			return p.out.add(cfgField{Path: path, Kind: "bool", Value: w, start: start, end: p.i}), nil
		case cfgNumberRe.MatchString(w):
			return p.out.add(cfgField{Path: path, Kind: "number", Value: w, Whole: cfgIsWhole(w), start: start, end: p.i}), nil
		}
		return -1, nil
	}
}

func (p *cfgJSON) object(path []string, inList bool, depth int) error {
	p.i++ // {
	lead, prev := "", -1
	attach := func(same string) {
		if prev >= 0 && same != "" && p.out.fields[prev].Help == "" {
			p.out.fields[prev].Help = same
		}
	}
	for {
		same, l, err := p.skip()
		if err != nil {
			return err
		}
		attach(same)
		lead = cfgJoin(lead, l)
		if p.i >= len(p.s) {
			return p.fail("a { is never closed")
		}
		if p.s[p.i] == '}' {
			p.i++
			return nil
		}
		var key string
		if c := p.s[p.i]; c == '"' || c == '\'' {
			token, err := p.str()
			if err != nil {
				return err
			}
			if k, ok := cfgUnquoteJSON(token); ok {
				key = k
			} else {
				key = token[1 : len(token)-1]
			}
		} else if key = p.bare(); key == "" {
			return p.fail(fmt.Sprintf("unexpected %q where a setting's name should be", string(c)))
		}
		if _, _, err := p.skip(); err != nil {
			return err
		}
		if p.i >= len(p.s) || p.s[p.i] != ':' {
			return p.fail("expected : after " + strconv.Quote(key))
		}
		p.i++
		if _, _, err := p.skip(); err != nil {
			return err
		}
		prev, err = p.value(append(path[:len(path):len(path)], key), inList, depth+1)
		if err != nil {
			return err
		}
		if prev >= 0 {
			p.out.fields[prev].Help = lead
		}
		same, lead, err = p.skip()
		if err != nil {
			return err
		}
		attach(same)
		switch {
		case p.i < len(p.s) && p.s[p.i] == ',':
			p.i++
		case p.i < len(p.s) && p.s[p.i] == '}':
		default:
			return p.fail("expected , or } after " + strconv.Quote(key))
		}
	}
}

func scanJSONConfig(s string) (*cfgScan, error) {
	p := &cfgJSON{s: s, out: &cfgScan{}}
	if _, _, err := p.skip(); err != nil {
		return nil, err
	}
	if _, err := p.value(nil, false, 0); err != nil {
		return nil, err
	}
	if _, _, err := p.skip(); err != nil {
		return nil, err
	}
	if p.i < len(p.s) {
		return nil, p.fail("there is something after the end of the settings")
	}
	return p.out, nil
}

// ---- TOML ----

// cfgTOMLKey splits a (possibly dotted, possibly quoted) name into its parts.
func cfgTOMLKey(s string) []string {
	var parts []string
	var cur strings.Builder
	var quote byte
	for i := 0; i < len(s); i++ {
		c := s[i]
		switch {
		case quote != 0:
			if c == quote {
				quote = 0
			} else {
				cur.WriteByte(c)
			}
		case c == '"' || c == '\'':
			quote = c
		case c == '.':
			parts = append(parts, strings.TrimSpace(cur.String()))
			cur.Reset()
		default:
			cur.WriteByte(c)
		}
	}
	return append(parts, strings.TrimSpace(cur.String()))
}

// cfgTOMLSkip moves from an opening [ or { to just past its partner, over
// any number of lines.
func cfgTOMLSkip(s string, i int) (int, error) {
	start, depth := i, 0
	for i < len(s) {
		rest := s[i:]
		switch {
		case strings.HasPrefix(rest, `"""`) || strings.HasPrefix(rest, `'''`):
			end := strings.Index(rest[3:], rest[:3])
			if end < 0 {
				return i, fmt.Errorf("line %d: a block of text is never closed", cfgLine(s, i))
			}
			i += end + 6
		case rest[0] == '"' || rest[0] == '\'':
			j := 1
			for j < len(rest) && rest[j] != rest[0] && rest[j] != '\n' {
				if rest[j] == '\\' && rest[0] == '"' {
					j++
				}
				j++
			}
			i += j + 1
		case rest[0] == '#':
			end := strings.IndexByte(rest, '\n')
			if end < 0 {
				end = len(rest)
			}
			i += end
		case rest[0] == '[' || rest[0] == '{':
			depth++
			i++
		case rest[0] == ']' || rest[0] == '}':
			depth--
			i++
			if depth == 0 {
				return i, nil
			}
		default:
			i++
		}
	}
	return i, fmt.Errorf("line %d: a list is never closed", cfgLine(s, start))
}

var cfgAllowedRe = regexp.MustCompile(`(?im)^\s*allowed values:\s*(.+)$`)

func scanTOMLConfig(s string) (*cfgScan, error) {
	out := &cfgScan{}
	var table []string
	counts := map[string]int{}
	comment := ""
	for i := 0; i < len(s); {
		eol := strings.IndexByte(s[i:], '\n')
		if eol < 0 {
			eol = len(s)
		} else {
			eol += i
		}
		line := s[i:eol]
		trimmed := strings.TrimSpace(line)
		next := min(eol+1, len(s))
		switch {
		case trimmed == "":
			comment = ""
		case trimmed[0] == '#':
			comment = cfgJoin(comment, strings.TrimSpace(strings.TrimLeft(trimmed, "#")))
		case strings.HasPrefix(trimmed, "[["):
			name, _, ok := strings.Cut(trimmed[2:], "]]")
			if !ok {
				return nil, fmt.Errorf("line %d: a [[section]] name is not closed", cfgLine(s, i))
			}
			name = strings.TrimSpace(name)
			counts[name]++
			table = cfgTOMLKey(name)
			table[len(table)-1] += " " + strconv.Itoa(counts[name])
			comment = ""
		case trimmed[0] == '[':
			name, _, ok := strings.Cut(trimmed[1:], "]")
			if !ok {
				return nil, fmt.Errorf("line %d: a [section] name is not closed", cfgLine(s, i))
			}
			table = cfgTOMLKey(strings.TrimSpace(name))
			comment = ""
		default:
			eq := -1
			var quote byte
			for j := 0; j < len(line) && eq < 0; j++ {
				switch c := line[j]; {
				case quote != 0:
					if c == quote {
						quote = 0
					}
				case c == '"' || c == '\'':
					quote = c
				case c == '=':
					eq = j
				}
			}
			if eq < 0 {
				return nil, fmt.Errorf("line %d: expected a name, then =, then a value", cfgLine(s, i))
			}
			path := append(append([]string{}, table...), cfgTOMLKey(strings.TrimSpace(line[:eq]))...)
			v := i + eq + 1
			for v < eol && (s[v] == ' ' || s[v] == '\t') {
				v++
			}
			f := cfgField{Path: path, Help: comment, start: v}
			comment = ""
			rest := s[v:eol]
			switch {
			case rest == "" || rest == "\r":
				return nil, fmt.Errorf("line %d: %s has no value", cfgLine(s, i), path[len(path)-1])
			case strings.HasPrefix(rest, `"""`) || strings.HasPrefix(rest, `'''`):
				end := strings.Index(s[v+3:], rest[:3])
				if end < 0 {
					return nil, fmt.Errorf("line %d: a block of text is never closed", cfgLine(s, i))
				}
				out.lists++
				if nl := strings.IndexByte(s[v+3+end:], '\n'); nl >= 0 {
					next = v + 3 + end + nl + 1
				} else {
					next = len(s)
				}
			case rest[0] == '[' || rest[0] == '{':
				end, err := cfgTOMLSkip(s, v)
				if err != nil {
					return nil, err
				}
				out.lists++
				if nl := strings.IndexByte(s[end:], '\n'); nl >= 0 {
					next = end + nl + 1
				} else {
					next = len(s)
				}
			case rest[0] == '"':
				j := 1
				for j < len(rest) && rest[j] != '"' {
					if rest[j] == '\\' {
						j++
					}
					j++
				}
				if j >= len(rest) {
					return nil, fmt.Errorf("line %d: a piece of text is missing its closing quote", cfgLine(s, i))
				}
				if val, err := strconv.Unquote(rest[:j+1]); err == nil && !strings.ContainsAny(val, "\r\n") {
					f.Kind, f.Value, f.end = "string", val, v+j+1
				}
			case rest[0] == '\'':
				j := strings.IndexByte(rest[1:], '\'')
				if j < 0 {
					return nil, fmt.Errorf("line %d: a piece of text is missing its closing quote", cfgLine(s, i))
				}
				f.Kind, f.Value, f.end = "string", rest[1:1+j], v+j+2
			default:
				w := rest
				if h := strings.IndexByte(w, '#'); h >= 0 {
					w = w[:h]
				}
				w = strings.TrimRight(w, " \t\r")
				switch {
				case w == "true" || w == "false":
					f.Kind, f.Value, f.end = "bool", w, v+len(w)
				case cfgNumberRe.MatchString(w):
					f.Kind, f.Value, f.end, f.Whole = "number", w, v+len(w), cfgIsWhole(w)
				}
			}
			if f.Kind == "" {
				if next == min(eol+1, len(s)) && !(rest[0] == '[' || rest[0] == '{') && !strings.HasPrefix(rest, `"""`) && !strings.HasPrefix(rest, `'''`) {
					out.lists++ // a date or another value the form has no box for
				}
			} else {
				// Forge-style files list the choices in the comment above.
				if m := cfgAllowedRe.FindStringSubmatch(f.Help); m != nil && f.Kind == "string" {
					var opts []string
					for _, o := range strings.Split(m[1], ",") {
						if o = strings.TrimSpace(o); o != "" {
							opts = append(opts, o)
						}
					}
					ok := false
					for _, o := range opts {
						ok = ok || o == f.Value
					}
					if ok && len(opts) <= 60 {
						f.Options = opts
					}
				}
				out.add(f)
			}
		}
		i = next
		if eol >= len(s) && next >= len(s) {
			break
		}
	}
	return out, nil
}

// ---- .properties ----

func scanPropsConfig(s string) (*cfgScan, error) {
	out := &cfgScan{}
	comment, continued := "", false
	for i := 0; i < len(s); {
		eol := strings.IndexByte(s[i:], '\n')
		if eol < 0 {
			eol = len(s)
		} else {
			eol += i
		}
		line := strings.TrimRight(s[i:eol], "\r")
		trimmed := strings.TrimSpace(line)
		wasContinued := continued
		continued = strings.HasSuffix(line, `\`) && !strings.HasSuffix(line, `\\`)
		switch {
		case wasContinued:
		case trimmed == "":
			comment = ""
		case trimmed[0] == '#' || trimmed[0] == '!':
			comment = cfgJoin(comment, strings.TrimSpace(strings.TrimLeft(trimmed, "#!")))
		default:
			eq := strings.IndexByte(line, '=')
			if eq < 0 || continued {
				if eq >= 0 {
					out.lists++
				}
				comment = ""
				break
			}
			v := eq + 1
			for v < len(line) && (line[v] == ' ' || line[v] == '\t') {
				v++
			}
			val := strings.TrimRight(line[v:], " \t")
			f := cfgField{Path: []string{strings.TrimSpace(line[:eq])}, Kind: "string", Value: val, Help: comment, start: i + v, end: i + v + len(val)}
			switch {
			case val == "true" || val == "false":
				f.Kind = "bool"
			case cfgNumberRe.MatchString(val):
				f.Kind, f.Whole = "number", cfgIsWhole(val)
			}
			out.add(f)
			comment = ""
		}
		if eol >= len(s) {
			break
		}
		i = eol + 1
	}
	return out, nil
}

func scanConfig(format, text string) (*cfgScan, error) {
	switch format {
	case "json":
		return scanJSONConfig(text)
	case "toml":
		return scanTOMLConfig(text)
	case "props":
		return scanPropsConfig(text)
	}
	return nil, errors.New("this kind of file is edited as text")
}

// ---- changing values ----

// cfgEncode spells a new value the way the file's format wants it.
func cfgEncode(format string, f cfgField, v string) (string, error) {
	name := f.Path[len(f.Path)-1]
	switch f.Kind {
	case "bool":
		if v != "true" && v != "false" {
			return "", fmt.Errorf("%s must be on or off", name)
		}
		return v, nil
	case "number":
		v = strings.TrimSpace(v)
		if !cfgNumberRe.MatchString(v) || len(v) > 40 {
			return "", fmt.Errorf("%s must be a number", name)
		}
		if f.Whole && !cfgIsWhole(v) {
			return "", fmt.Errorf("%s is a whole number in this file, so it cannot have a decimal point (to change that, edit the file as text)", name)
		}
		return v, nil
	}
	if !utf8.ValidString(v) || strings.ContainsAny(v, "\r\n\x00") {
		return "", fmt.Errorf("%s cannot contain a line break", name)
	}
	if len(f.Options) > 0 && !oneOf(v, f.Options...) {
		return "", fmt.Errorf("%s must be one of: %s", name, strings.Join(f.Options, ", "))
	}
	switch format {
	case "json":
		var b strings.Builder
		enc := json.NewEncoder(&b)
		enc.SetEscapeHTML(false)
		if err := enc.Encode(v); err != nil {
			return "", err
		}
		return strings.TrimRight(b.String(), "\n"), nil
	case "toml":
		var b strings.Builder
		b.WriteByte('"')
		for _, r := range v {
			switch {
			case r == '"' || r == '\\':
				b.WriteByte('\\')
				b.WriteRune(r)
			case r == '\t':
				b.WriteString(`\t`)
			case r < 0x20 || r == 0x7f:
				fmt.Fprintf(&b, `\u%04x`, r)
			default:
				b.WriteRune(r)
			}
		}
		b.WriteByte('"')
		return b.String(), nil
	}
	// .properties: as typed. A trailing backslash would join the next line.
	if strings.HasSuffix(v, `\`) || v != strings.TrimSpace(v) {
		return "", fmt.Errorf("%s cannot start or end with a space or end with a backslash here (edit the file as text for that)", name)
	}
	return v, nil
}

// applyConfigChanges returns text with the given fields (by index) set to
// new values. Nothing else in the text changes.
func applyConfigChanges(format, text string, changes map[int]string) (string, error) {
	scan, err := scanConfig(format, text)
	if err != nil {
		return "", err
	}
	type edit struct {
		start, end int
		with       string
	}
	var edits []edit
	for i, v := range changes {
		if i < 0 || i >= len(scan.fields) {
			return "", errors.New("the file's settings are not what this window shows any more; close it and open the file again")
		}
		f := scan.fields[i]
		enc, err := cfgEncode(format, f, v)
		if err != nil {
			return "", err
		}
		edits = append(edits, edit{f.start, f.end, enc})
	}
	sort.Slice(edits, func(i, j int) bool { return edits[i].start > edits[j].start })
	for _, e := range edits {
		text = text[:e.start] + e.with + text[e.end:]
	}
	after, err := scanConfig(format, text)
	if err != nil || len(after.fields) != len(scan.fields) {
		return "", errors.New("that change would break the file, so nothing was saved")
	}
	return text, nil
}

// checkConfigText refuses text that would break a file that was fine before.
func checkConfigText(format, before, after string) error {
	if !utf8.ValidString(after) || strings.ContainsRune(after, 0) {
		return errors.New("that is not plain text")
	}
	if format != "json" {
		if format == "toml" {
			if _, err := scanTOMLConfig(before); err == nil {
				if _, err := scanTOMLConfig(after); err != nil {
					return fmt.Errorf("not saved, the file would no longer be readable: %w", err)
				}
			}
		}
		return nil
	}
	if json.Valid([]byte(before)) {
		var v any
		if err := json.Unmarshal([]byte(after), &v); err != nil {
			var se *json.SyntaxError
			if errors.As(err, &se) {
				return fmt.Errorf("not saved, the file would no longer be readable: line %d: %s", cfgLine(after, int(se.Offset)), se.Error())
			}
			return fmt.Errorf("not saved, the file would no longer be readable: %w", err)
		}
		return nil
	}
	if _, err := scanJSONConfig(before); err == nil {
		if _, err := scanJSONConfig(after); err != nil {
			return fmt.Errorf("not saved, the file would no longer be readable: %w", err)
		}
	}
	return nil
}

// ---- files ----

func cfgBadSegment(seg string) bool {
	if seg == "" || seg == "." || seg == ".." || strings.HasPrefix(seg, ".") || strings.HasSuffix(seg, ".") || strings.HasSuffix(seg, " ") {
		return true
	}
	for _, r := range seg {
		if r < 0x20 || r == 0x7f || strings.ContainsRune(`\/:*?"<>|`, r) {
			return true
		}
	}
	return false
}

// resolveConfig turns a path inside the server's config folder into the
// real file, refusing anything that is not a settings file in there.
func resolveConfig(serverDir, rel string) (abs, format string, err error) {
	bad := errors.New("that is not a settings file in the server's config folder")
	if serverDir == "" {
		return "", "", errors.New("set up your pack on the Share tab first")
	}
	if rel == "" || len(rel) > 300 {
		return "", "", bad
	}
	segs := strings.Split(rel, "/")
	if len(segs) > cfgMaxDepth {
		return "", "", bad
	}
	for _, seg := range segs {
		if cfgBadSegment(seg) {
			return "", "", bad
		}
	}
	format = cfgFormats[strings.ToLower(filepath.Ext(rel))]
	if format == "" {
		return "", "", bad
	}
	root, err := filepath.EvalSymlinks(filepath.Join(serverDir, "config"))
	if err != nil {
		return "", "", bad
	}
	abs = filepath.Join(root, filepath.FromSlash(rel))
	real, err := filepath.EvalSymlinks(abs)
	if err != nil || !strings.EqualFold(real, abs) { // a link could lead anywhere
		return "", "", bad
	}
	if st, err := os.Lstat(abs); err != nil || !st.Mode().IsRegular() {
		return "", "", bad
	}
	return abs, format, nil
}

func cfgUndoPath(serverDir, rel string) string {
	return filepath.Join(serverDir, cfgUndoDir, filepath.FromSlash(rel))
}

var cfgMu sync.Mutex // one change to a settings file at a time

const cfgBOM = "\xef\xbb\xbf"

// ConfigView is a settings file as the page shows it.
type ConfigView struct {
	Path    string     `json:"path"`
	Format  string     `json:"format"`
	Text    string     `json:"text"`
	Rev     string     `json:"rev"` // identifies this exact content
	Fields  []cfgField `json:"fields"`
	Lists   int        `json:"lists"`
	More    bool       `json:"more"`
	FormErr string     `json:"formError,omitempty"`
	CanUndo bool       `json:"canUndo"`
}

func cfgRev(data []byte) string {
	h := sha256.Sum256(data)
	return hex.EncodeToString(h[:12])
}

func cfgReadFile(abs string) ([]byte, error) {
	st, err := os.Stat(abs)
	if err != nil {
		return nil, errors.New("that file is not there any more")
	}
	if st.Size() > cfgMaxSize {
		return nil, fmt.Errorf("this file is too large to edit here (%d KB); open the server folder to edit it", st.Size()>>10)
	}
	data, err := os.ReadFile(abs)
	if err != nil {
		return nil, err
	}
	if !utf8.Valid(data) || strings.ContainsRune(string(data), 0) {
		return nil, errors.New("this file is not plain text, so it cannot be edited here")
	}
	return data, nil
}

// readConfig returns a settings file and, where its format allows, the
// values for the form.
func readConfig(serverDir, rel string) (*ConfigView, error) {
	abs, format, err := resolveConfig(serverDir, rel)
	if err != nil {
		return nil, err
	}
	data, err := cfgReadFile(abs)
	if err != nil {
		return nil, err
	}
	body := strings.TrimPrefix(string(data), cfgBOM)
	v := &ConfigView{Path: rel, Format: format, Text: strings.ReplaceAll(body, "\r\n", "\n"), Rev: cfgRev(data),
		Fields: []cfgField{}, CanUndo: fileExists(cfgUndoPath(serverDir, rel))}
	if format != "text" {
		if scan, err := scanConfig(format, body); err != nil {
			v.FormErr = err.Error()
		} else {
			v.Fields, v.Lists, v.More = append(v.Fields, scan.fields...), scan.lists, scan.more
		}
	}
	return v, nil
}

// saveConfig writes a settings file: either new text, or changes to single
// values. rev must be the content the page was showing, so that a file the
// server rewrote in the meantime is not overwritten blindly.
func saveConfig(serverDir, rel, rev string, text *string, changes map[int]string) error {
	cfgMu.Lock()
	defer cfgMu.Unlock()
	abs, format, err := resolveConfig(serverDir, rel)
	if err != nil {
		return err
	}
	data, err := cfgReadFile(abs)
	if err != nil {
		return err
	}
	if cfgRev(data) != rev {
		return errors.New("the file changed since you opened it (the server or a mod wrote to it), so nothing was saved; close this and open the file again")
	}
	old := string(data)
	bom := ""
	if strings.HasPrefix(old, cfgBOM) {
		bom, old = cfgBOM, old[len(cfgBOM):]
	}
	var out string
	if text != nil {
		out = strings.ReplaceAll(*text, "\r\n", "\n")
		if err := checkConfigText(format, strings.ReplaceAll(old, "\r\n", "\n"), out); err != nil {
			return err
		}
		if strings.Contains(old, "\r\n") {
			out = strings.ReplaceAll(out, "\n", "\r\n") // keep the file's Windows line endings
		}
	} else {
		if format == "text" {
			return errors.New("this kind of file is edited as text")
		}
		if out, err = applyConfigChanges(format, old, changes); err != nil {
			return err
		}
	}
	if len(out) > cfgMaxSize {
		return errors.New("that is too large to save here")
	}
	if out == old {
		return nil
	}
	undo := cfgUndoPath(serverDir, rel)
	if err := os.MkdirAll(filepath.Dir(undo), 0o755); err != nil {
		return err
	}
	if err := writeFileAtomic(undo, data); err != nil {
		return err
	}
	return writeFileAtomic(abs, []byte(bom+out))
}

// undoConfig swaps a settings file with the version from before its last
// save (so undoing twice brings the change back).
func undoConfig(serverDir, rel string) error {
	cfgMu.Lock()
	defer cfgMu.Unlock()
	abs, _, err := resolveConfig(serverDir, rel)
	if err != nil {
		return err
	}
	undo := cfgUndoPath(serverDir, rel)
	before, err := os.ReadFile(undo)
	if err != nil {
		return errors.New("there is no earlier version of this file to go back to")
	}
	now, err := os.ReadFile(abs)
	if err != nil {
		return err
	}
	if err := writeFileAtomic(abs, before); err != nil {
		return err
	}
	return writeFileAtomic(undo, now)
}

// ---- which mod a file belongs to ----

type cfgJar struct {
	size     int64
	mod      time.Time
	id, name string
}

var cfgJars = struct {
	sync.Mutex
	m map[string]cfgJar
}{m: map[string]cfgJar{}}

// cfgModOfJar reads a jar's own mod id and name (not the mods bundled in
// it), remembering the answer until the jar changes.
func cfgModOfJar(path string) (id, name string) {
	st, err := os.Stat(path)
	if err != nil {
		return "", ""
	}
	cfgJars.Lock()
	c, ok := cfgJars.m[path]
	cfgJars.Unlock()
	if ok && c.size == st.Size() && c.mod.Equal(st.ModTime()) {
		return c.id, c.name
	}
	c = cfgJar{size: st.Size(), mod: st.ModTime()}
	if zr, err := zip.OpenReader(path); err == nil {
		for _, f := range zr.File {
			if f.Name != "fabric.mod.json" || f.UncompressedSize64 > 1<<20 {
				continue
			}
			if rc, err := f.Open(); err == nil {
				data, _ := io.ReadAll(io.LimitReader(rc, 1<<20))
				rc.Close()
				if info, _ := fabricJSON(data); info != nil {
					c.id, c.name = info.ID, info.Name
				}
			}
		}
		zr.Close()
	}
	cfgJars.Lock()
	cfgJars.m[path] = c
	cfgJars.Unlock()
	return c.id, c.name
}

func cfgNorm(s string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(s) {
		if r >= 'a' && r <= 'z' || r >= '0' && r <= '9' {
			b.WriteRune(r)
		}
	}
	return b.String()
}

type cfgMod struct{ name, id, normID, normName string }

// cfgOwner picks the mod a file most likely belongs to, from the first part
// of its path: "sophisticatedbackpacks-server.toml" and "create/…" belong
// to the mods of those names. It returns -1 when nothing fits.
func cfgOwner(rel string, mods []cfgMod) int {
	first, _, isDir := strings.Cut(rel, "/")
	if !isDir {
		first = strings.TrimSuffix(first, filepath.Ext(first))
	}
	key := cfgNorm(first)
	if key == "" {
		return -1
	}
	best, bestScore := -1, 0
	for i, m := range mods {
		for _, cand := range []string{m.normID, m.normName} {
			score := 0
			switch {
			case cand == "":
			case cand == key:
				score = 1000
			case len(cand) >= 4 && strings.HasPrefix(key, cand):
				score = 100 + len(cand)
			case len(key) >= 4 && strings.HasPrefix(cand, key):
				score = len(key)
			}
			if score > bestScore {
				best, bestScore = i, score
			}
		}
	}
	return best
}

// listModConfigs returns the settings files in the server's config folder,
// grouped by mod, the unmatched ones last.
func listModConfigs(serverDir string) ([]ConfigGroup, error) {
	if serverDir == "" {
		return nil, errors.New("set up your pack on the Share tab first")
	}
	var mods []cfgMod
	jars, _ := os.ReadDir(filepath.Join(serverDir, "mods"))
	for _, e := range jars {
		if !e.Type().IsRegular() || !strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
			continue
		}
		if id, name := cfgModOfJar(filepath.Join(serverDir, "mods", e.Name())); id != "" {
			mods = append(mods, cfgMod{name: name, id: id, normID: cfgNorm(id), normName: cfgNorm(name)})
		}
	}
	sort.Slice(mods, func(i, j int) bool { return mods[i].id < mods[j].id })

	var files []ConfigFile
	var walk func(dir, rel string, depth int)
	walk = func(dir, rel string, depth int) {
		entries, _ := os.ReadDir(dir)
		for _, e := range entries {
			if len(files) >= cfgMaxFiles || cfgBadSegment(e.Name()) {
				continue
			}
			p := e.Name()
			if rel != "" {
				p = rel + "/" + p
			}
			switch {
			case e.IsDir():
				if depth < cfgMaxDepth-1 {
					walk(filepath.Join(dir, e.Name()), p, depth+1)
				}
			case e.Type().IsRegular() && cfgFormats[strings.ToLower(filepath.Ext(p))] != "" && len(p) <= 300:
				if info, err := e.Info(); err == nil && info.Size() <= cfgMaxSize {
					files = append(files, ConfigFile{Path: p, Size: info.Size()})
				}
			}
		}
	}
	walk(filepath.Join(serverDir, "config"), "", 0)

	byMod := map[int][]ConfigFile{}
	for _, f := range files {
		o := cfgOwner(f.Path, mods)
		byMod[o] = append(byMod[o], f)
	}
	groups := []ConfigGroup{}
	for i, m := range mods {
		if fs := byMod[i]; len(fs) > 0 {
			groups = append(groups, ConfigGroup{Mod: m.name, Files: fs})
		}
	}
	sort.SliceStable(groups, func(i, j int) bool { return strings.ToLower(groups[i].Mod) < strings.ToLower(groups[j].Mod) })
	if fs := byMod[-1]; len(fs) > 0 {
		groups = append(groups, ConfigGroup{Mod: "", Files: fs})
	}
	return groups, nil
}
