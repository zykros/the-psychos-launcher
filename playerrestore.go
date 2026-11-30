package main

import (
	"archive/zip"
	"errors"
	"fmt"
	"io"
	"os"
	"path"
	"path/filepath"
	"strings"
	"time"
)

// Restoring one player from a backup: their saved progress (inventory,
// position, statistics, advancements) is taken out of a world backup and
// put back, without rolling back the world for everyone else.

// PlayerBackup is a backup that has a given player's progress in it.
type PlayerBackup struct {
	Name  string `json:"name"`  // the backup file
	Taken string `json:"taken"` // when the backup was made
	Saved string `json:"saved"` // when the player's progress in it was last saved
}

// playerEntries picks one player's files out of a world backup.
func playerEntries(zr *zip.Reader, world, uuid string) []*zip.File {
	if !uuidRe.MatchString(uuid) {
		return nil
	}
	dirs := map[string]bool{}
	for _, d := range []string{"playerdata", "stats", "advancements", "players/data", "players/stats", "players/advancements"} {
		dirs[world+"/"+d] = true
	}
	var out []*zip.File
	for _, f := range zr.File {
		if dirs[path.Dir(f.Name)] && strings.HasPrefix(strings.ToLower(path.Base(f.Name)), uuid) && !f.FileInfo().IsDir() {
			out = append(out, f)
		}
	}
	return out
}

func (a *App) knownPlayer(dir, name string) (string, string, error) {
	if !playerNameRe.MatchString(name) {
		return "", "", errors.New("unknown player")
	}
	for _, p := range listPlayers(dir, nil) {
		if strings.EqualFold(p.Name, name) && p.UUID != "" {
			return p.Name, p.UUID, nil
		}
	}
	return "", "", fmt.Errorf("%s has not played on this server", name)
}

// playerBackups lists the backups that hold a player's progress.
func (a *App) playerBackups(name string) ([]PlayerBackup, error) {
	dir := a.serverDir()
	if dir == "" {
		return nil, errors.New("set up your pack on the Share tab first")
	}
	_, uuid, err := a.knownPlayer(dir, name)
	if err != nil {
		return nil, err
	}
	out := []PlayerBackup{}
	for _, b := range listBackups(dir) {
		zr, err := zip.OpenReader(filepath.Join(backupsDir(dir), b.Name))
		if err != nil {
			continue
		}
		var newest time.Time
		for _, f := range playerEntries(&zr.Reader, worldName(dir), uuid) {
			if f.Modified.After(newest) {
				newest = f.Modified
			}
		}
		zr.Close()
		if !newest.IsZero() {
			out = append(out, PlayerBackup{Name: b.Name, Taken: b.Time.Format(time.RFC3339), Saved: newest.Format(time.RFC3339)})
		}
	}
	return out, nil
}

// takeOffline makes sure a player is not in the game, kicking them if
// they are and waiting for the server to save them as they leave.
func (a *App) takeOffline(name, why string) error {
	if status, _ := a.server.snapshot(); status == serverStarting || status == serverStopping {
		return errors.New("wait for the server to finish starting or stopping")
	}
	if !a.server.onlineNames()[name] {
		return nil
	}
	if err := a.serverCommand(fmt.Sprintf("kick %s %s", name, why)); err != nil {
		return err
	}
	deadline := time.Now().Add(8 * time.Second)
	for a.server.onlineNames()[name] {
		if time.Now().After(deadline) {
			return fmt.Errorf("%s is still online; kick them and try again", name)
		}
		time.Sleep(200 * time.Millisecond)
	}
	time.Sleep(700 * time.Millisecond) // the save on leaving
	return nil
}

// setAsidePlayer moves a player's current files into player-resets, so
// that whatever replaces them can be undone by hand.
func setAsidePlayer(dir, name, uuid, tag string) error {
	world := filepath.Join(dir, worldName(dir))
	keep := filepath.Join(dir, "player-resets", name+"-"+time.Now().Format("2006-01-02_15.04.05")+tag)
	for _, f := range playerFiles(world, uuid) {
		rel, err := filepath.Rel(world, f)
		if err != nil {
			return err
		}
		dst := filepath.Join(keep, rel)
		if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
			return err
		}
		if err := os.Rename(f, dst); err != nil {
			return err
		}
	}
	return nil
}

// restorePlayer puts a player's progress back as it was in a backup.
func (a *App) restorePlayer(name, backup string) (string, error) {
	dir := a.serverDir()
	if dir == "" {
		return "", errors.New("set up your pack on the Share tab first")
	}
	name, uuid, err := a.knownPlayer(dir, name)
	if err != nil {
		return "", err
	}
	known := false
	for _, b := range listBackups(dir) {
		known = known || b.Name == backup
	}
	if !known || !isSafeName(backup) {
		return "", errors.New("that backup is no longer there")
	}
	zr, err := zip.OpenReader(filepath.Join(backupsDir(dir), backup))
	if err != nil {
		return "", fmt.Errorf("could not open the backup: %w", err)
	}
	defer zr.Close()
	world := worldName(dir)
	entries := playerEntries(&zr.Reader, world, uuid)
	if len(entries) == 0 {
		return "", fmt.Errorf("%s is not in that backup", name)
	}
	if err := a.takeOffline(name, "Your progress is being restored from a backup by the host"); err != nil {
		return "", err
	}
	if err := setAsidePlayer(dir, name, uuid, "-before-restore"); err != nil {
		return "", err
	}
	for _, f := range entries {
		// Only ever into the world's own player folders, under the name it had.
		dst := filepath.Join(dir, world, filepath.FromSlash(strings.TrimPrefix(f.Name, world+"/")))
		if err := os.MkdirAll(filepath.Dir(dst), 0o755); err != nil {
			return "", err
		}
		rc, err := f.Open()
		if err != nil {
			return "", err
		}
		out, err := os.Create(dst)
		if err == nil {
			_, err = io.Copy(out, io.LimitReader(rc, 256<<20))
			if cerr := out.Close(); err == nil {
				err = cerr
			}
		}
		rc.Close()
		if err != nil {
			return "", fmt.Errorf("could not restore %s: %w", path.Base(f.Name), err)
		}
		os.Chtimes(dst, f.Modified, f.Modified)
	}
	return fmt.Sprintf("Restored %s from %s. They have that progress the next time they join; what they had just now is in player-resets in the server folder.", name, backup), nil
}

// restartServer stops the server and starts it again, telling players
// first. Sharing is left as it is.
func (a *App) restartServer() error {
	s := &a.server
	s.mu.Lock()
	status, done := s.status, s.done
	s.mu.Unlock()
	if status != serverRunning {
		return errors.New("the server is not running")
	}
	go func() {
		a.serverCommandQuiet("say The server is restarting in 10 seconds. It will be back in about a minute.")
		a.logCommand("The host (from the launcher)", "restart")
		time.Sleep(10 * time.Second)
		a.stopServer()
		select {
		case <-done:
		case <-time.After(90 * time.Second):
			s.log("The server did not stop, so it was not started again")
			return
		}
		if err := a.startServer(); err != nil {
			s.log("Could not start the server again: %v", err)
		}
	}()
	return nil
}
