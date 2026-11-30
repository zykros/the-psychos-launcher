package main

import (
	"archive/zip"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

// World backups for the Minecraft server. A backup is a zip of the world
// folder kept in the server folder's "backups"; only the newest few are
// kept. While the server is running it is told to finish writing first, so
// the copy is of a consistent world.

const (
	keepBackups          = 3
	defaultBackupMinutes = 60
)

// Backup describes one saved backup for the Server tab.
type Backup struct {
	Name string    `json:"name"`
	Size int64     `json:"size"`
	Time time.Time `json:"time"`
}

// worldName is the server's world folder ("level-name" in server.properties).
func worldName(serverDir string) string {
	if data, err := os.ReadFile(propsPath(serverDir)); err == nil {
		for _, line := range strings.Split(string(data), "\n") {
			if v, ok := strings.CutPrefix(strings.TrimSpace(line), "level-name="); ok {
				if v = strings.TrimSpace(v); isSafeName(v) {
					return v
				}
			}
		}
	}
	return "world"
}

func backupsDir(serverDir string) string { return filepath.Join(serverDir, "backups") }

// listBackups returns the backups in serverDir, newest first.
func listBackups(serverDir string) []Backup {
	out := []Backup{}
	entries, _ := os.ReadDir(backupsDir(serverDir))
	for _, e := range entries {
		if info, err := e.Info(); err == nil && e.Type().IsRegular() && strings.HasSuffix(e.Name(), ".zip") {
			out = append(out, Backup{Name: e.Name(), Size: info.Size(), Time: info.ModTime()})
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Time.After(out[j].Time) })
	return out
}

// zipWorld writes the world folder into a new backup zip and removes all
// but the newest keepBackups. It returns the backup's file name.
func zipWorld(serverDir string, now time.Time) (string, error) {
	world := worldName(serverDir)
	src := filepath.Join(serverDir, world)
	if st, err := os.Stat(src); err != nil || !st.IsDir() {
		return "", errors.New("there is no world to back up yet; start the server once first")
	}
	dir := backupsDir(serverDir)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return "", err
	}
	name := fmt.Sprintf("%s-%s.zip", world, now.Format("2006-01-02_15-04-05"))
	tmp := filepath.Join(dir, name+".part")
	out, err := os.Create(tmp)
	if err != nil {
		return "", err
	}
	zw := zip.NewWriter(out)
	err = filepath.WalkDir(src, func(p string, e fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		// session.lock is held open by a running server and is not part of the world.
		if !e.Type().IsRegular() || e.Name() == "session.lock" {
			return nil
		}
		rel, _ := filepath.Rel(serverDir, p)
		info, err := e.Info()
		if err != nil {
			return err
		}
		hdr, err := zip.FileInfoHeader(info)
		if err != nil {
			return err
		}
		hdr.Name, hdr.Method = filepath.ToSlash(rel), zip.Deflate
		w, err := zw.CreateHeader(hdr)
		if err != nil {
			return err
		}
		in, err := os.Open(p)
		if err != nil {
			return err
		}
		defer in.Close()
		_, err = io.Copy(w, in)
		return err
	})
	if cerr := zw.Close(); err == nil {
		err = cerr
	}
	if cerr := out.Close(); err == nil {
		err = cerr
	}
	if err != nil {
		os.Remove(tmp)
		return "", fmt.Errorf("backup failed: %w", err)
	}
	if err := os.Rename(tmp, filepath.Join(dir, name)); err != nil {
		os.Remove(tmp)
		return "", err
	}
	for i, b := range listBackups(serverDir) {
		if i >= keepBackups {
			os.Remove(filepath.Join(dir, b.Name))
		}
	}
	return name, nil
}

// backupNow makes a backup, pausing the running server's own saving around
// it. It reports to the server console.
func (a *App) backupNow() error {
	dir := a.serverDir()
	if dir == "" {
		return errors.New("set up your pack on the Share tab first")
	}
	a.mu.Lock()
	if a.backupBusy {
		a.mu.Unlock()
		return errors.New("a backup is already being made")
	}
	a.backupBusy, a.backupError = true, ""
	a.mu.Unlock()
	finish := func(err error) error {
		a.mu.Lock()
		a.backupBusy, a.lastBackupTry = false, time.Now()
		if err != nil {
			a.backupError = err.Error()
		}
		a.mu.Unlock()
		return err
	}

	s := &a.server
	status, _ := s.snapshot()
	live := status == serverRunning
	if live {
		// Stop the server writing to the world, have it flush what it holds,
		// and wait for it to say so.
		s.mu.Lock()
		before := s.saves
		s.mu.Unlock()
		a.serverCommandQuiet("save-off")
		a.serverCommandQuiet("save-all flush")
		for i := 0; i < 360; i++ {
			s.mu.Lock()
			done := s.saves > before || s.keeper == nil
			s.mu.Unlock()
			if done {
				break
			}
			time.Sleep(250 * time.Millisecond)
		}
		defer a.serverCommandQuiet("save-on")
	}
	name, err := zipWorld(dir, time.Now())
	if err != nil {
		s.log("Backup failed: %v", err)
		return finish(err)
	}
	s.log("Backup saved: %s", name)
	return finish(nil)
}

// backupEvery is how often automatic backups are made; 0 means never.
func (a *App) backupEvery() time.Duration {
	a.mu.Lock()
	defer a.mu.Unlock()
	switch m := a.set.ServerBackupMinutes; {
	case m < 0:
		return 0
	case m == 0:
		return defaultBackupMinutes * time.Minute
	default:
		return time.Duration(m) * time.Minute
	}
}

// backupDue reports whether an automatic backup should be made now: the
// server has been running, and the newest backup (or the last attempt, or
// the server's start) is older than the chosen interval.
func (a *App) backupDue(now time.Time) bool {
	every := a.backupEvery()
	status, _ := a.server.snapshot()
	dir := a.serverDir()
	if every == 0 || status != serverRunning || dir == "" {
		return false
	}
	a.server.mu.Lock()
	last := a.server.started
	a.server.mu.Unlock()
	a.mu.Lock()
	if a.lastBackupTry.After(last) {
		last = a.lastBackupTry
	}
	a.mu.Unlock()
	if b := listBackups(dir); len(b) > 0 && b[0].Time.After(last) {
		last = b[0].Time
	}
	return now.Sub(last) >= every
}

// watchBackups makes the automatic backups while the launcher is open.
func (a *App) watchBackups() {
	for {
		time.Sleep(30 * time.Second)
		if a.backupDue(time.Now()) {
			a.backupNow()
		}
	}
}

// restoreBackup puts the world back to how it was in the named backup. The
// server must be stopped. The world being replaced is not thrown away: it
// is kept next to it as "<world>-before-restore" (one copy, replaced by the
// next restore), so a restore can itself be undone by hand.
func (a *App) restoreBackup(name string) error {
	dir := a.serverDir()
	if dir == "" {
		return errors.New("set up your pack on the Share tab first")
	}
	if status, _ := a.server.snapshot(); status != serverStopped {
		return errors.New("stop the server before restoring a backup")
	}
	known := false
	for _, b := range listBackups(dir) {
		known = known || b.Name == name
	}
	if !known {
		return errors.New("that backup is no longer there")
	}
	a.mu.Lock()
	if a.backupBusy {
		a.mu.Unlock()
		return errors.New("a backup is being made or restored; try again in a moment")
	}
	a.backupBusy, a.backupError = true, ""
	a.mu.Unlock()
	err := restoreWorld(dir, name)
	a.mu.Lock()
	a.backupBusy = false
	if err != nil {
		a.backupError = err.Error()
	}
	a.mu.Unlock()
	if err != nil {
		a.server.log("Restore failed: %v", err)
		return err
	}
	a.server.log("Restored the world from %s. The world it replaced is kept as %s-before-restore.", name, worldName(dir))
	return nil
}

// restoreWorld unpacks a backup beside the world and then swaps the two, so
// a backup that turns out to be unreadable never costs the current world.
func restoreWorld(serverDir, name string) error {
	zr, err := zip.OpenReader(filepath.Join(backupsDir(serverDir), name))
	if err != nil {
		return fmt.Errorf("that backup could not be opened: %w", err)
	}
	defer zr.Close()
	tmp := filepath.Join(serverDir, ".restore-tmp")
	os.RemoveAll(tmp)
	defer os.RemoveAll(tmp)

	// A backup holds one folder: the world, under the name it had then.
	top := ""
	var budget int64 = 64 << 30
	for _, f := range zr.File {
		if f.FileInfo().IsDir() {
			continue
		}
		first, _, ok := strings.Cut(f.Name, "/")
		if !ok || !safeRel(f.Name) || !isSafeName(first) || (top != "" && first != top) {
			return errors.New("that file is not a world backup made by The Psychos")
		}
		top = first
		dst := filepath.Join(tmp, filepath.FromSlash(f.Name))
		if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
			return err
		}
		in, err := f.Open()
		if err != nil {
			return fmt.Errorf("the backup is damaged: %w", err)
		}
		out, err := os.Create(dst)
		var n int64
		if err == nil {
			n, err = io.Copy(out, io.LimitReader(in, budget+1))
			if cerr := out.Close(); err == nil {
				err = cerr
			}
		}
		in.Close()
		if budget -= n; err == nil && budget < 0 {
			err = errors.New("the backup is unreasonably large")
		}
		if err != nil {
			return fmt.Errorf("the backup could not be unpacked: %w", err)
		}
		os.Chtimes(dst, f.Modified, f.Modified)
	}
	if top == "" {
		return errors.New("that backup is empty")
	}

	world := filepath.Join(serverDir, worldName(serverDir))
	aside := world + "-before-restore"
	if _, err := os.Stat(world); err == nil {
		if err := os.RemoveAll(aside); err != nil {
			return err
		}
		if err := os.Rename(world, aside); err != nil {
			return fmt.Errorf("the current world could not be moved aside (is something still using it?): %w", err)
		}
	}
	if err := os.Rename(filepath.Join(tmp, top), world); err != nil {
		os.Rename(aside, world) // put the current world back
		return err
	}
	return nil
}
