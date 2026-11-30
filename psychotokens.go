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

// Psycho Tokens is not on Modrinth: its jar is published in this repository.
// psycho-tokens-mod/release/latest.json names the newest jar there, and
// "Check for updates" in the Share tab offers it like any other update.

// psychoTokensFeed is where latest.json and the jars are published.
// (A variable so tests can point it at a stand-in.)
var psychoTokensFeed = "https://raw.githubusercontent.com/zykros/the-psychos-launcher/main/psycho-tokens-mod/release/"

const psychoTokensModID = "psychotokens"

var psychoTokensFileRe = regexp.MustCompile(`^psychotokens-[0-9][0-9A-Za-z.+-]{0,40}\.jar$`)

// psychoTokensSourceOK accepts only jars from the Psycho Tokens feed.
func psychoTokensSourceOK(u string) bool {
	rest, ok := strings.CutPrefix(u, psychoTokensFeed)
	return ok && psychoTokensFileRe.MatchString(rest)
}

type psychoTokensRelease struct {
	Version   string `json:"version"`
	File      string `json:"file"`
	SHA512    string `json:"sha512"`
	Size      int64  `json:"size"`
	Minecraft string `json:"minecraft"`
}

// psychoTokensInPack finds the Psycho Tokens jar in the pack's mods folder
// and its version, or "" when the pack does not have it.
func psychoTokensInPack(gameDir string) (file, version string) {
	entries, _ := os.ReadDir(filepath.Join(gameDir, "mods"))
	for _, e := range entries {
		if e.IsDir() || !strings.HasSuffix(strings.ToLower(e.Name()), ".jar") {
			continue
		}
		for _, m := range modsInJar(filepath.Join(gameDir, "mods", e.Name())) {
			if m.ID == psychoTokensModID && !m.Nested {
				return e.Name(), m.Version
			}
		}
	}
	return "", ""
}

// psychoTokensUpdate returns the newer Psycho Tokens for the pack, nil when
// the pack does not have the mod or already has the newest one. It fails
// when the pack has the mod and the feed cannot be read, so a missed update
// is never mistaken for "up to date".
func psychoTokensUpdate(c HostConfig) (*ModUpdate, error) {
	file, have := psychoTokensInPack(c.GameDir)
	if file == "" {
		return nil, nil
	}
	resp, err := httpGet(psychoTokensFeed + "latest.json")
	if err != nil {
		return nil, errors.New("could not check for a new Psycho Tokens (GitHub could not be reached)")
	}
	defer resp.Body.Close()
	var rel psychoTokensRelease
	if err := json.NewDecoder(io.LimitReader(resp.Body, 64<<10)).Decode(&rel); err != nil {
		return nil, fmt.Errorf("could not check for a new Psycho Tokens: %w", err)
	}
	if !psychoTokensFileRe.MatchString(rel.File) || len(rel.SHA512) != 128 {
		return nil, errors.New("could not check for a new Psycho Tokens: the published details are not valid")
	}
	if rel.Minecraft != "" && rel.Minecraft != c.Minecraft {
		return nil, nil // made for another Minecraft version
	}
	newer, cur := parseModVersion(rel.Version), parseModVersion(have)
	if !newer.ok || (cur.ok && cmpVersions(newer, cur) <= 0) {
		return nil, nil
	}
	return &ModUpdate{File: file, From: have, To: rel.Version, NewFile: rel.File, Size: rel.Size,
		url: psychoTokensFeed + rel.File, sha512: strings.ToLower(rel.SHA512)}, nil
}
