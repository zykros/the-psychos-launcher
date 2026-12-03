package main

import (
	"bytes"
	"compress/gzip"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
)

// Starting the Nether over while keeping everything else. On a server the
// Nether is one folder inside the world ("DIM-1"); with that folder gone
// the game makes a fresh Nether, from the same seed, the next time someone
// goes there. The overworld, the End, mods' own dimensions and everyone's
// inventories are other files and are not touched.
//
// The old Nether is not deleted: it is moved beside the world as
// "nether-before-reset" (one copy, replaced by the next reset), so it can
// be put back by hand. Players who logged out in the Nether are moved to
// the world's spawn point, since where they stood no longer exists.

const netherKept = "nether-before-reset"

const netherDim = "minecraft:the_nether"

func gunzip(data []byte) ([]byte, error) {
	zr, err := gzip.NewReader(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	defer zr.Close()
	return io.ReadAll(io.LimitReader(zr, 256<<20))
}

func gzipped(data []byte) []byte {
	var b bytes.Buffer
	zw := gzip.NewWriter(&b)
	zw.Write(data)
	zw.Close()
	return b.Bytes()
}

func nbtChild(v any, name string) *nbtTag {
	tags, _ := v.([]nbtTag)
	for i := range tags {
		if tags[i].Name == name {
			return &tags[i]
		}
	}
	return nil
}

// worldSpawn reads the world's spawn point from level.dat.
func worldSpawn(world string) (x, y, z int32, err error) {
	bad := errors.New("the world's spawn point could not be read")
	raw, err := os.ReadFile(filepath.Join(world, "level.dat"))
	if err != nil {
		return 0, 0, 0, bad
	}
	plain, err := gunzip(raw)
	if err != nil {
		return 0, 0, 0, bad
	}
	root, err := nbtDecode(plain)
	if err != nil {
		return 0, 0, 0, bad
	}
	data := nbtChild(root.Value, "Data")
	if data == nil {
		return 0, 0, 0, bad
	}
	var out [3]int32
	for i, k := range []string{"SpawnX", "SpawnY", "SpawnZ"} {
		t := nbtChild(data.Value, k)
		if t == nil || t.Type != nbtInt {
			return 0, 0, 0, bad
		}
		out[i] = t.Value.(int32)
	}
	return out[0], out[1], out[2], nil
}

// playerOutOfNether rewrites one player's saved data so that a player who
// is in the Nether stands at the given overworld spot instead. It returns
// the new file, or nil for a player who is somewhere else. Everything but
// where they are stays exactly as it was.
func playerOutOfNether(raw []byte, x, y, z int32) ([]byte, error) {
	plain, err := gunzip(raw)
	if err != nil {
		return nil, err
	}
	root, err := nbtDecode(plain)
	if err != nil {
		return nil, err
	}
	dim := nbtChild(root.Value, "Dimension")
	if dim == nil || dim.Type != nbtString || dim.Value.(string) != netherDim {
		return nil, nil
	}
	// Only a file this code reads and writes back unchanged is safe to edit.
	if !bytes.Equal(nbtEncode(root), plain) {
		return nil, errors.New("the file has something in it this cannot rewrite safely")
	}
	pos := nbtChild(root.Value, "Pos")
	if pos == nil || pos.Type != nbtList {
		return nil, errors.New("the file does not say where the player is")
	}
	dim.Value = "minecraft:overworld"
	pos.Value = nbtListValue{Elem: nbtDouble, Items: []any{float64(x) + 0.5, float64(y), float64(z) + 0.5}}
	if m := nbtChild(root.Value, "Motion"); m != nil && m.Type == nbtList {
		m.Value = nbtListValue{Elem: nbtDouble, Items: []any{0.0, 0.0, 0.0}}
	}
	if f := nbtChild(root.Value, "FallDistance"); f != nil && f.Type == nbtFloat {
		f.Value = float32(0)
	}
	// Whatever they were riding stays behind with the old Nether.
	tags := root.Value.([]nbtTag)
	kept := tags[:0]
	for _, t := range tags {
		if t.Name != "RootVehicle" {
			kept = append(kept, t)
		}
	}
	root.Value = kept
	return gzipped(nbtEncode(root)), nil
}

// resetNetherFiles does the work on a stopped server's folder. moved is how
// many players were taken out of the Nether; stuck names the player files
// that are (or may be) still there.
func resetNetherFiles(serverDir string) (moved int, stuck []string, err error) {
	world := filepath.Join(serverDir, worldName(serverDir))
	nether := filepath.Join(world, "DIM-1")
	if st, serr := os.Lstat(nether); serr != nil || !st.IsDir() {
		return 0, nil, errors.New("there is no Nether to reset: nobody has been there yet on this server")
	}
	keep := filepath.Join(serverDir, netherKept)
	if err := os.RemoveAll(keep); err != nil {
		return 0, nil, fmt.Errorf("the Nether kept from the last reset could not be cleared away: %w", err)
	}
	if err := os.MkdirAll(keep, 0o755); err != nil {
		return 0, nil, err
	}
	if err := os.Rename(nether, filepath.Join(keep, "DIM-1")); err != nil {
		return 0, nil, fmt.Errorf("the Nether folder could not be moved (is something still using it?): %w", err)
	}

	x, y, z, spawnErr := worldSpawn(world)
	pdir := filepath.Join(world, "playerdata")
	entries, _ := os.ReadDir(pdir)
	for _, e := range entries {
		// .dat_old is the game's spare copy; it is only used if the main
		// file is broken, and is moved the same way.
		if !e.Type().IsRegular() || !(strings.HasSuffix(e.Name(), ".dat") || strings.HasSuffix(e.Name(), ".dat_old")) {
			continue
		}
		path := filepath.Join(pdir, e.Name())
		raw, rerr := os.ReadFile(path)
		if rerr != nil {
			continue
		}
		out, perr := playerOutOfNether(raw, x, y, z)
		if perr == nil && out == nil {
			continue // not in the Nether
		}
		main := strings.HasSuffix(e.Name(), ".dat")
		if perr == nil && spawnErr != nil {
			perr = spawnErr
		}
		if perr == nil {
			// The file as it was goes with the old Nether.
			if perr = os.MkdirAll(filepath.Join(keep, "playerdata"), 0o755); perr == nil {
				if perr = os.WriteFile(filepath.Join(keep, "playerdata", e.Name()), raw, 0o644); perr == nil {
					perr = writeFileAtomic(path, out)
				}
			}
		}
		switch {
		case perr != nil && main:
			stuck = append(stuck, strings.TrimSuffix(e.Name(), ".dat"))
		case perr == nil && main:
			moved++
		}
	}

	// Death points in the old Nether lead nowhere now.
	deathsMu.Lock()
	all, changed := readDeaths(serverDir), false
	for name, list := range all {
		kept := list[:0]
		for _, d := range list {
			if d.Dim != netherDim {
				kept = append(kept, d)
			}
		}
		if len(kept) != len(list) {
			all[name], changed = kept, true
		}
	}
	if changed {
		data, _ := json.MarshalIndent(all, "", " ")
		writeFileAtomic(deathsPath(serverDir), data)
	}
	deathsMu.Unlock()
	return moved, stuck, nil
}

// resetNether starts the Nether over. The server has to be stopped.
func (a *App) resetNether() (string, error) {
	dir := a.serverDir()
	if dir == "" {
		return "", errors.New("set up your pack on the Share tab first")
	}
	if status, _ := a.server.snapshot(); status != serverStopped {
		return "", errors.New("stop the server before resetting the Nether")
	}
	a.mu.Lock()
	if a.backupBusy {
		a.mu.Unlock()
		return "", errors.New("a backup is being made or restored; try again in a moment")
	}
	a.backupBusy = true
	a.mu.Unlock()
	moved, stuck, err := resetNetherFiles(dir)
	a.mu.Lock()
	a.backupBusy = false
	a.mu.Unlock()
	if err != nil {
		a.server.log("Nether reset failed: %v", err)
		return "", err
	}
	// Names for the players that could not be moved, where known.
	names := map[string]string{}
	if list, perr := a.players(); perr == nil {
		for _, p := range list.Players {
			names[p.UUID] = p.Name
		}
	}
	note := "The Nether has been reset. A fresh one is made the next time someone goes there. The old one is kept in the server folder as " + netherKept + "."
	if moved > 0 {
		note += fmt.Sprintf(" %s in the Nether and will be at the world spawn when they join.", map[bool]string{true: "1 player was", false: fmt.Sprint(moved, " players were")}[moved == 1])
	}
	if len(stuck) > 0 {
		for i, u := range stuck {
			if n := names[u]; n != "" {
				stuck[i] = n
			}
		}
		note += " Could not check or move " + strings.Join(stuck, ", ") + ": anyone of them who logged out in the Nether will appear in the new one at the same spot, possibly inside rock or lava, so teleport them from the Players view as soon as they join."
	}
	a.server.log("%s", note)
	return note, nil
}
