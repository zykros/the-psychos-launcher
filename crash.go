package main

import (
	"os"
	"path/filepath"
	"strings"
	"time"
)

// When Minecraft crashes it leaves a report in the pack's crash-reports
// folder. The launcher finds the newest one so a player can read what went
// wrong, and copy it to whoever is helping, without hunting for the file.

// CrashInfo says a pack has a crash report, and when it is from.
type CrashInfo struct {
	File string `json:"file"`
	At   string `json:"at"`
}

// CrashReport is the report itself: the part worth reading, and all of it.
type CrashReport struct {
	CrashInfo
	Summary string `json:"summary"`
	Text    string `json:"text"`
}

const crashMaxBytes = 400 << 10

// latestCrash finds the newest crash report in a game folder: Minecraft's
// own (crash-reports/*.txt) or Java's (hs_err_pid*.log).
func latestCrash(gameDir string) (path string, at time.Time) {
	consider := func(p string) {
		if st, err := os.Stat(p); err == nil && st.Mode().IsRegular() && st.ModTime().After(at) {
			path, at = p, st.ModTime()
		}
	}
	for _, pattern := range []string{filepath.Join(gameDir, "crash-reports", "*.txt"), filepath.Join(gameDir, "hs_err_pid*.log")} {
		found, _ := filepath.Glob(pattern)
		for _, p := range found {
			consider(p)
		}
	}
	return path, at
}

func crashInfo(gameDir string) *CrashInfo {
	p, at := latestCrash(gameDir)
	if p == "" {
		return nil
	}
	return &CrashInfo{File: filepath.Base(p), At: at.Format(time.RFC3339)}
}

// crashSummary picks out what a person needs from a crash report: what
// happened, the error with the start of its trace, and the mods Minecraft
// itself suspects.
func crashSummary(text string) string {
	lines := strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n")
	var out []string
	start := -1
	for i, l := range lines {
		if strings.HasPrefix(l, "Description:") {
			start = i
			break
		}
	}
	if start < 0 {
		// Not a Minecraft report (a Java crash log, say): show its start.
		for _, l := range lines {
			if len(out) >= 25 {
				break
			}
			out = append(out, l)
		}
		return strings.TrimSpace(strings.Join(out, "\n"))
	}
	trace := 0
	for _, l := range lines[start:] {
		if strings.HasPrefix(l, "A detailed walkthrough") || strings.HasPrefix(l, "-- ") {
			break
		}
		if strings.HasPrefix(strings.TrimSpace(l), "at ") {
			trace++
			if trace > 12 {
				continue // the top of the trace is where the cause is
			}
		}
		out = append(out, l)
	}
	var suspects []string
	for i, l := range lines {
		t := strings.TrimSpace(l)
		if !strings.HasPrefix(t, "Suspected Mod") {
			continue
		}
		suspects = append(suspects, t)
		for _, more := range lines[i+1:] {
			m := strings.TrimSpace(more)
			if m == "" || strings.Contains(m, ": ") && !strings.Contains(m, "(") || len(suspects) > 8 {
				break
			}
			suspects = append(suspects, "  "+m)
		}
		break
	}
	s := strings.TrimSpace(strings.Join(out, "\n"))
	if len(suspects) > 0 && !strings.Contains(strings.Join(suspects, " "), "NONE") && !strings.Contains(strings.Join(suspects, " "), "None") {
		s += "\n\n" + strings.Join(suspects, "\n")
	}
	return s
}

func readCrash(gameDir string) (*CrashReport, error) {
	p, at := latestCrash(gameDir)
	if p == "" {
		return nil, os.ErrNotExist
	}
	f, err := os.Open(p)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	buf := make([]byte, crashMaxBytes)
	n, _ := f.Read(buf)
	for n < len(buf) {
		m, err := f.Read(buf[n:])
		n += m
		if err != nil {
			break
		}
	}
	text := strings.ToValidUTF8(string(buf[:n]), "?")
	return &CrashReport{CrashInfo: CrashInfo{File: filepath.Base(p), At: at.Format(time.RFC3339)}, Summary: crashSummary(text), Text: text}, nil
}
