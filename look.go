package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"regexp"
	"strings"
)

// Resource packs and shader packs are only files until they are switched on
// in the game's settings. So that sharing them "just works", the host's
// launcher reads which ones the host has switched on, sends that along with
// the pack, and friends' launchers switch the same ones on.
//
//   - Resource packs: the resourcePacks line of options.txt.
//   - Shaders: shaderPack / enableShaders in the config file of Iris
//     (Fabric, Quilt) or Oculus (Forge, NeoForge).

var (
	resourcePackEntryRe = regexp.MustCompile(`^file/[^/\\:*?"<>|]{1,200}$`)
	shaderNameRe        = regexp.MustCompile(`^[^/\\:*?"<>|]{1,200}$`)
)

// optionsLine returns the value of key in a Minecraft options.txt.
func optionsLine(data, key string) (string, bool) {
	for _, line := range strings.Split(data, "\n") {
		if v, ok := strings.CutPrefix(strings.TrimRight(line, "\r"), key+":"); ok {
			return v, true
		}
	}
	return "", false
}

func setOptionsLine(data, key, value string) string {
	lines := strings.Split(strings.TrimRight(strings.ReplaceAll(data, "\r\n", "\n"), "\n"), "\n")
	if len(lines) == 1 && lines[0] == "" {
		lines = nil
	}
	for i, line := range lines {
		if strings.HasPrefix(line, key+":") {
			lines[i] = key + ":" + value
			return strings.Join(lines, "\n") + "\n"
		}
	}
	return strings.Join(append(lines, key+":"+value), "\n") + "\n"
}

// activeResourcePacks lists, in the game's order, the resource packs from
// the resourcepacks folder that are switched on in gameDir.
func activeResourcePacks(gameDir string) []string {
	data, err := os.ReadFile(filepath.Join(gameDir, "options.txt"))
	if err != nil {
		return nil
	}
	raw, ok := optionsLine(string(data), "resourcePacks")
	var entries []string
	if !ok || json.Unmarshal([]byte(raw), &entries) != nil {
		return nil
	}
	var out []string
	for _, e := range entries {
		if !resourcePackEntryRe.MatchString(e) {
			continue // built-in packs such as "vanilla" are not files to share
		}
		if _, err := os.Stat(filepath.Join(gameDir, "resourcepacks", strings.TrimPrefix(e, "file/"))); err == nil {
			out = append(out, e)
		}
	}
	return out
}

// shaderConfigNames are the files shader mods keep their choice in.
var shaderConfigNames = []string{"iris.properties", "oculus.properties"}

func propsValue(data, key string) (string, bool) {
	for _, line := range strings.Split(data, "\n") {
		k, v, ok := strings.Cut(strings.TrimSpace(line), "=")
		if ok && strings.TrimSpace(k) == key {
			return strings.TrimSpace(v), true
		}
	}
	return "", false
}

// activeShader returns the shader pack selected in gameDir and whether
// shaders are switched on. An empty name means none is selected.
func activeShader(gameDir string) (name string, on bool) {
	for _, f := range shaderConfigNames {
		data, err := os.ReadFile(filepath.Join(gameDir, "config", f))
		if err != nil {
			continue
		}
		name, _ = propsValue(string(data), "shaderPack")
		enabled, has := propsValue(string(data), "enableShaders")
		if name == "" || !shaderNameRe.MatchString(name) {
			return "", false
		}
		if _, err := os.Stat(filepath.Join(gameDir, "shaderpacks", name)); err != nil {
			return "", false
		}
		return name, !has || enabled == "true"
	}
	return "", false
}

type lookState struct {
	ResourcePacks []string `json:"resourcePacks"`
	Shader        string   `json:"shader"`
	ShadersOn     bool     `json:"shadersOn"`
	Applied       bool     `json:"applied"`
}

func sameStrings(a, b []string) bool {
	if len(a) != len(b) {
		return false
	}
	for i := range a {
		if a[i] != b[i] {
			return false
		}
	}
	return true
}

// applyLook switches on, in a friend's game folder, the resource packs and
// shader the host has on. It only acts when the host's choice has changed
// since it was last applied, so a friend who then turns something off is not
// overruled on every sync. It reports what it did, for the sync log.
func applyLook(dir string, pack *Pack) []string {
	statePath := filepath.Join(dir, ".modsync-look.json")
	var last lookState
	if data, err := os.ReadFile(statePath); err == nil {
		json.Unmarshal(data, &last)
	}
	var did []string

	// Resource packs.
	if !last.Applied || !sameStrings(last.ResourcePacks, pack.ResourcePacks) {
		optPath := filepath.Join(dir, "options.txt")
		data, _ := os.ReadFile(optPath)
		var current []string
		if raw, ok := optionsLine(string(data), "resourcePacks"); ok {
			json.Unmarshal([]byte(raw), &current)
		}
		if current == nil {
			current = []string{"vanilla"} // what a fresh game starts with
		}
		wasOurs := map[string]bool{}
		for _, e := range last.ResourcePacks {
			wasOurs[e] = true
		}
		var next []string
		for _, e := range current {
			if !wasOurs[e] { // keep the game's own packs and the friend's own choices
				next = append(next, e)
			}
		}
		added := 0
		for _, e := range pack.ResourcePacks {
			present := false
			for _, n := range next {
				present = present || n == e
			}
			if _, err := os.Stat(filepath.Join(dir, "resourcepacks", strings.TrimPrefix(e, "file/"))); err == nil && !present {
				next = append(next, e) // later in the list means higher priority, as in the game
				added++
			}
		}
		if !sameStrings(current, next) || (len(data) == 0 && added > 0) {
			value, _ := json.Marshal(next)
			if os.MkdirAll(dir, 0o755) == nil && writeFileAtomic(optPath, []byte(setOptionsLine(string(data), "resourcePacks", string(value)))) == nil && added > 0 {
				did = append(did, "Switched on the host's resource packs")
			}
		}
	}

	// Shader.
	if !last.Applied || last.Shader != pack.ShaderPack || last.ShadersOn != pack.ShadersOn {
		if pack.ShaderPack != "" {
			if _, err := os.Stat(filepath.Join(dir, "shaderpacks", pack.ShaderPack)); err == nil {
				file := "iris.properties"
				if pack.Loader == "forge" || pack.Loader == "neoforge" {
					file = "oculus.properties"
				}
				for _, f := range shaderConfigNames {
					if fileExists(filepath.Join(dir, "config", f)) {
						file = f
					}
				}
				p := filepath.Join(dir, "config", file)
				data, _ := os.ReadFile(p)
				text := setPropsLine(setPropsLine(string(data), "shaderPack", pack.ShaderPack), "enableShaders", map[bool]string{true: "true", false: "false"}[pack.ShadersOn])
				if os.MkdirAll(filepath.Dir(p), 0o755) == nil && writeFileAtomic(p, []byte(text)) == nil && pack.ShadersOn {
					did = append(did, "Selected the host's shader: "+pack.ShaderPack)
				}
			}
		}
	}

	next := lookState{ResourcePacks: pack.ResourcePacks, Shader: pack.ShaderPack, ShadersOn: pack.ShadersOn, Applied: true}
	if data, err := json.Marshal(next); err == nil {
		writeFileAtomic(statePath, data)
	}
	return did
}

func setPropsLine(data, key, value string) string {
	lines := strings.Split(strings.TrimRight(strings.ReplaceAll(data, "\r\n", "\n"), "\n"), "\n")
	if len(lines) == 1 && lines[0] == "" {
		lines = nil
	}
	for i, line := range lines {
		if k, _, ok := strings.Cut(line, "="); ok && strings.TrimSpace(k) == key {
			lines[i] = key + "=" + value
			return strings.Join(lines, "\n") + "\n"
		}
	}
	return strings.Join(append(lines, key+"="+value), "\n") + "\n"
}

// hostLook describes the host's resource packs and shaders for the Share
// tab: what is in each folder, and what is switched on in the game.
func hostLook(gameDir string) map[string]any {
	list := func(sub string) []string {
		out := []string{}
		entries, _ := os.ReadDir(filepath.Join(gameDir, sub))
		for _, e := range entries {
			if !strings.HasPrefix(e.Name(), ".") && (e.IsDir() || strings.HasSuffix(strings.ToLower(e.Name()), ".zip")) {
				out = append(out, e.Name())
			}
		}
		return out
	}
	active := []string{}
	for _, e := range activeResourcePacks(gameDir) {
		active = append(active, strings.TrimPrefix(e, "file/"))
	}
	shader, on := activeShader(gameDir)
	return map[string]any{
		"resourcePacks": list("resourcepacks"), "activeResourcePacks": active,
		"shaderPacks": list("shaderpacks"), "activeShader": shader, "shadersOn": on,
	}
}
