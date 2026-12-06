package main

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"regexp"
	"strings"
)

// The owner's own mods are not on Modrinth: their jars are published in this
// repository. <folder>/release/latest.json names the newest jar there, and
// "Check for updates" in the Share tab offers it like any other update.

// ownModsBase is where the mods' folders are published.
// (A variable so tests can point it at a stand-in.)
var ownModsBase = "https://raw.githubusercontent.com/zykros/the-psychos-launcher/main/"

// ownMod is one of the mods published in this repository.
type ownMod struct {
	Name   string         // as shown in messages
	ID     string         // the mod id in its fabric.mod.json
	Folder string         // its folder in the repository
	fileRe *regexp.Regexp // the only jar names accepted from its feed
}

func newOwnMod(name, id, folder, jarPrefix string) ownMod {
	return ownMod{name, id, folder, regexp.MustCompile(`^` + regexp.QuoteMeta(jarPrefix) + `-[0-9][0-9A-Za-z.+-]{0,40}\.jar$`)}
}

var ownMods = []ownMod{
	newOwnMod("Psycho Tokens", "psychotokens", "psycho-tokens-mod", "psychotokens"),
	newOwnMod("Psycho Tensura Nether Overhaul", "psycho_nether", "psycho-tensura-nether-overhaul", "psycho-tensura-nether-overhaul"),
	newOwnMod("Tensura Skill Extras", "tensura_skill_extras", "tensura-skill-extras-mod", "tensura-skill-extras"),
	newOwnMod("Psycho Tensura Decor", "psycho_decor", "psycho-tensura-decor", "psycho-tensura-decor"),
	newOwnMod("Tensura: Living World", "living_world", "tensura-living-world", "tensura-living-world"),
	newOwnMod("Psycho Tensura Living Armor", "psycho_living_armor", "psycho-tensura-living-armor", "psycho-tensura-living-armor"),
}

// feed is where the mod's latest.json and jars are published.
func (m ownMod) feed() string { return ownModsBase + m.Folder + "/release/" }

// ownModSourceOK accepts only jars from one of the mods' own feeds.
func ownModSourceOK(u string) bool {
	for _, m := range ownMods {
		if rest, ok := strings.CutPrefix(u, m.feed()); ok && m.fileRe.MatchString(rest) {
			return true
		}
	}
	return false
}

type ownModRelease struct {
	Version   string `json:"version"`
	File      string `json:"file"`
	SHA512    string `json:"sha512"`
	Size      int64  `json:"size"`
	Minecraft string `json:"minecraft"`
}

type packJar struct{ file, version string }

// ownModsInPack finds, by mod id, the jars in the pack's mods folder that
// are one of the owner's own mods.
func ownModsInPack(gameDir string) map[string]packJar {
	found := map[string]packJar{}
	entries, _ := os.ReadDir(filepath.Join(gameDir, "mods"))
	for _, e := range entries {
		if e.IsDir() || !strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
			continue
		}
		for _, m := range modsInJar(filepath.Join(gameDir, "mods", e.Name())) {
			if m.Nested {
				continue
			}
			for _, own := range ownMods {
				if _, dup := found[own.ID]; m.ID == own.ID && !dup {
					found[own.ID] = packJar{e.Name(), m.Version}
				}
			}
		}
	}
	return found
}

// ownModUpdates returns the newer version of each of the owner's own mods
// that the pack has. A mod the pack does not have is not asked about. It
// fails when the pack has a mod and its feed cannot be read, so a missed
// update is never mistaken for "up to date".
func ownModUpdates(c HostConfig) ([]ModUpdate, error) {
	inPack := ownModsInPack(c.GameDir)
	var out []ModUpdate
	for _, m := range ownMods {
		have, ok := inPack[m.ID]
		if !ok {
			continue
		}
		up, err := m.update(c, have)
		if err != nil {
			return nil, err
		}
		if up != nil {
			out = append(out, *up)
		}
	}
	return out, nil
}

func (m ownMod) update(c HostConfig, have packJar) (*ModUpdate, error) {
	resp, err := httpGet(m.feed() + "latest.json")
	if err != nil {
		return nil, fmt.Errorf("could not check for a new %s (GitHub could not be reached)", m.Name)
	}
	defer resp.Body.Close()
	var rel ownModRelease
	if err := json.NewDecoder(io.LimitReader(resp.Body, 64<<10)).Decode(&rel); err != nil {
		return nil, fmt.Errorf("could not check for a new %s: %w", m.Name, err)
	}
	if !m.fileRe.MatchString(rel.File) || len(rel.SHA512) != 128 {
		return nil, errors.New("could not check for a new " + m.Name + ": the published details are not valid")
	}
	if rel.Minecraft != "" && rel.Minecraft != c.Minecraft {
		return nil, nil // made for another Minecraft version
	}
	newer, cur := parseModVersion(rel.Version), parseModVersion(have.version)
	if !newer.ok || (cur.ok && cmpVersions(newer, cur) <= 0) {
		return nil, nil
	}
	return &ModUpdate{File: have.file, From: have.version, To: rel.Version, NewFile: rel.File, Size: rel.Size,
		url: m.feed() + rel.File, sha512: strings.ToLower(rel.SHA512)}, nil
}
