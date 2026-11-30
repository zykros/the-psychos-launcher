package main

import (
	"archive/zip"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func cfgFieldNamed(t *testing.T, s *cfgScan, name string) (int, cfgField) {
	t.Helper()
	for i, f := range s.fields {
		if strings.Join(f.Path, ".") == name {
			return i, f
		}
	}
	t.Fatalf("no field %q among %d", name, len(s.fields))
	return 0, cfgField{}
}

const sampleJSON5 = `// Settings for the example mod
{
  // How many tokens a kill is worth
  "killReward": 3,
  "enabled": true, // master switch
  /* The shop's
   * title */
  'title': "Psycho \"Shop\"",
  nested: {
    ratio: 0.5,
    list: [1, 2, {"deep": true}],
    "empty": null,
  },
}
`

func TestScanJSONConfig(t *testing.T) {
	s, err := scanJSONConfig(sampleJSON5)
	if err != nil {
		t.Fatal(err)
	}
	if len(s.fields) != 4 || s.lists != 1 {
		t.Fatalf("got %d fields and %d lists: %+v", len(s.fields), s.lists, s.fields)
	}
	_, f := cfgFieldNamed(t, s, "killReward")
	if f.Kind != "number" || f.Value != "3" || !f.Whole || f.Help != "How many tokens a kill is worth" {
		t.Errorf("killReward: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "enabled")
	if f.Kind != "bool" || f.Value != "true" || f.Help != "master switch" {
		t.Errorf("enabled: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "title")
	if f.Kind != "string" || f.Value != `Psycho "Shop"` || f.Help != "The shop's\ntitle" {
		t.Errorf("title: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "nested.ratio")
	if f.Kind != "number" || f.Whole {
		t.Errorf("ratio: %+v", f)
	}
	for _, bad := range []string{`{"a": 1`, `{"a" 1}`, `{"a": "x}`, `{"a": 1} extra`, `{"a": 1 "b": 2}`, `{/* open`} {
		if _, err := scanJSONConfig(bad); err == nil {
			t.Errorf("%q was accepted", bad)
		}
	}
}

func TestApplyConfigChangesKeepsEverythingElse(t *testing.T) {
	s, _ := scanJSONConfig(sampleJSON5)
	kill, _ := cfgFieldNamed(t, s, "killReward")
	on, _ := cfgFieldNamed(t, s, "enabled")
	title, _ := cfgFieldNamed(t, s, "title")
	out, err := applyConfigChanges("json", sampleJSON5, map[int]string{kill: "12", on: "false", title: `New "name" é`})
	if err != nil {
		t.Fatal(err)
	}
	want := strings.NewReplacer(`"killReward": 3`, `"killReward": 12`, `"enabled": true`, `"enabled": false`,
		`"Psycho \"Shop\""`, `"New \"name\" é"`).Replace(sampleJSON5)
	if out != want {
		t.Errorf("got:\n%s\nwant:\n%s", out, want)
	}
	for _, c := range []map[int]string{{kill: "1.5"}, {kill: "many"}, {on: "yes"}, {title: "a\nb"}, {99: "1"}} {
		if _, err := applyConfigChanges("json", sampleJSON5, c); err == nil {
			t.Errorf("change %v was accepted", c)
		}
	}
}

const sampleTOML = `# Top comment

[general]
	#Chance of a drop
	#Range: 0.0 ~ 1.0
	dropChance = 0.25
	maxStack = 64 # per slot
	#Allowed Values: EASY, NORMAL, HARD
	mode = "NORMAL"
	name = 'literal # not a comment'
	blocked = ["minecraft:stone",
		"minecraft:dirt"] # two lines
	when = 1979-05-27

[general.sub]
	"quoted key" = true

[[shop]]
	price = 1
[[shop]]
	price = 2
`

func TestScanTOMLConfig(t *testing.T) {
	s, err := scanTOMLConfig(sampleTOML)
	if err != nil {
		t.Fatal(err)
	}
	if len(s.fields) != 7 || s.lists != 2 {
		t.Fatalf("got %d fields and %d lists: %+v", len(s.fields), s.lists, s.fields)
	}
	_, f := cfgFieldNamed(t, s, "general.dropChance")
	if f.Kind != "number" || f.Whole || f.Help != "Chance of a drop\nRange: 0.0 ~ 1.0" {
		t.Errorf("dropChance: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "general.maxStack")
	if f.Value != "64" || !f.Whole {
		t.Errorf("maxStack: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "general.mode")
	if f.Value != "NORMAL" || len(f.Options) != 3 {
		t.Errorf("mode: %+v", f)
	}
	_, f = cfgFieldNamed(t, s, "general.name")
	if f.Value != "literal # not a comment" {
		t.Errorf("name: %+v", f)
	}
	cfgFieldNamed(t, s, "general.sub.quoted key")
	cfgFieldNamed(t, s, "shop 2.price")

	stack, _ := cfgFieldNamed(t, s, "general.maxStack")
	mode, _ := cfgFieldNamed(t, s, "general.mode")
	name, _ := cfgFieldNamed(t, s, "general.name")
	out, err := applyConfigChanges("toml", sampleTOML, map[int]string{stack: "16", mode: "HARD", name: `say "hi"`})
	if err != nil {
		t.Fatal(err)
	}
	want := strings.NewReplacer("maxStack = 64 # per slot", "maxStack = 16 # per slot", `"NORMAL"`, `"HARD"`,
		`'literal # not a comment'`, `"say \"hi\""`).Replace(sampleTOML)
	if out != want {
		t.Errorf("got:\n%s\nwant:\n%s", out, want)
	}
	if _, err := applyConfigChanges("toml", sampleTOML, map[int]string{mode: "IMPOSSIBLE"}); err == nil {
		t.Error("a value outside the allowed ones was accepted")
	}
	if _, err := scanTOMLConfig("a = [1,\n2"); err == nil {
		t.Error("an unclosed list was accepted")
	}
}

func TestScanPropsConfig(t *testing.T) {
	src := "# Speed of things\r\nspeed=4\r\nname = Hello there \r\n\r\nflag=false\r\nlong=a\\\r\n  b\r\nempty=\r\n"
	s, err := scanPropsConfig(src)
	if err != nil {
		t.Fatal(err)
	}
	if len(s.fields) != 4 {
		t.Fatalf("fields: %+v", s.fields)
	}
	speed, f := cfgFieldNamed(t, s, "speed")
	if f.Kind != "number" || f.Help != "Speed of things" {
		t.Errorf("speed: %+v", f)
	}
	name, f := cfgFieldNamed(t, s, "name")
	if f.Value != "Hello there" {
		t.Errorf("name: %+v", f)
	}
	empty, _ := cfgFieldNamed(t, s, "empty")
	out, err := applyConfigChanges("props", src, map[int]string{speed: "9", name: "Bye", empty: "now set"})
	if err != nil {
		t.Fatal(err)
	}
	want := "# Speed of things\r\nspeed=9\r\nname = Bye \r\n\r\nflag=false\r\nlong=a\\\r\n  b\r\nempty=now set\r\n"
	if out != want {
		t.Errorf("got %q\nwant %q", out, want)
	}
}

func writeTestJar(t *testing.T, path, id, name string) {
	t.Helper()
	f, err := os.Create(path)
	if err != nil {
		t.Fatal(err)
	}
	zw := zip.NewWriter(f)
	w, _ := zw.Create("fabric.mod.json")
	w.Write([]byte(`{"schemaVersion":1,"id":"` + id + `","name":"` + name + `","version":"1.0.0"}`))
	zw.Close()
	f.Close()
}

func TestModConfigFiles(t *testing.T) {
	dir := t.TempDir()
	write := func(rel, text string) {
		p := filepath.Join(dir, filepath.FromSlash(rel))
		os.MkdirAll(filepath.Dir(p), 0o755)
		if err := os.WriteFile(p, []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
	}
	os.MkdirAll(filepath.Join(dir, "mods"), 0o755)
	writeTestJar(t, filepath.Join(dir, "mods", "psychotokens-1.2.1.jar"), "psychotokens", "Psycho Tokens")
	writeTestJar(t, filepath.Join(dir, "mods", "sb.jar"), "sophisticatedbackpacks", "Sophisticated Backpacks")
	writeTestJar(t, filepath.Join(dir, "mods", "core.jar"), "sophisticatedcore", "Sophisticated Core")
	write("config/psychotokens.json", "{\r\n  \"killReward\": 3\r\n}\r\n")
	write("config/sophisticatedbackpacks-server.toml", "[a]\n\tb = 1\n")
	write("config/sophisticatedcore/common.toml", "x = true\n")
	write("config/mystery.yaml", "a: 1\n")
	write("config/picture.png", "not text")
	write("config/.hidden.json", "{}")
	write("server.properties", "secret=1\n")
	write("outside.json", `{"a": 1}`)

	groups, err := listModConfigs(dir)
	if err != nil {
		t.Fatal(err)
	}
	var got []string
	for _, g := range groups {
		for _, f := range g.Files {
			got = append(got, g.Mod+": "+f.Path)
		}
	}
	want := []string{"Psycho Tokens: psychotokens.json", "Sophisticated Backpacks: sophisticatedbackpacks-server.toml",
		"Sophisticated Core: sophisticatedcore/common.toml", ": mystery.yaml"}
	if strings.Join(got, "|") != strings.Join(want, "|") {
		t.Fatalf("groups:\n%s\nwant:\n%s", strings.Join(got, "\n"), strings.Join(want, "\n"))
	}

	// Nothing outside config/ can be reached.
	for _, bad := range []string{"../server.properties", "../outside.json", "..\\outside.json", "/etc/passwd", "a/../../outside.json",
		"picture.png", ".hidden.json", "", "psychotokens.json/", "C:/x.json", "missing.json", "sophisticatedcore"} {
		if _, err := readConfig(dir, bad); err == nil {
			t.Errorf("read of %q was allowed", bad)
		}
		text := "{}"
		if err := saveConfig(dir, bad, "", &text, nil); err == nil {
			t.Errorf("save to %q was allowed", bad)
		}
	}
	if err := os.Symlink(filepath.Join(dir, "outside.json"), filepath.Join(dir, "config", "link.json")); err == nil {
		if _, err := readConfig(dir, "link.json"); err == nil {
			t.Error("a link out of the config folder was followed")
		}
	}

	v, err := readConfig(dir, "psychotokens.json")
	if err != nil {
		t.Fatal(err)
	}
	if len(v.Fields) != 1 || v.CanUndo || strings.Contains(v.Text, "\r") {
		t.Fatalf("view: %+v", v)
	}
	if err := saveConfig(dir, "psychotokens.json", "stale", nil, map[int]string{0: "5"}); err == nil {
		t.Fatal("a save against old content was allowed")
	}
	if err := saveConfig(dir, "psychotokens.json", v.Rev, nil, map[int]string{0: "5"}); err != nil {
		t.Fatal(err)
	}
	data, _ := os.ReadFile(filepath.Join(dir, "config", "psychotokens.json"))
	if string(data) != "{\r\n  \"killReward\": 5\r\n}\r\n" {
		t.Fatalf("after save: %q", data)
	}
	v, _ = readConfig(dir, "psychotokens.json")
	if !v.CanUndo {
		t.Fatal("no undo after a save")
	}
	// Text that breaks the file is refused; good text keeps the line endings.
	broken := "{\n  \"killReward\": \n}\n"
	if err := saveConfig(dir, "psychotokens.json", v.Rev, &broken, nil); err == nil {
		t.Fatal("broken JSON was saved")
	}
	good := "{\n  \"killReward\": 8\n}\n"
	if err := saveConfig(dir, "psychotokens.json", v.Rev, &good, nil); err != nil {
		t.Fatal(err)
	}
	data, _ = os.ReadFile(filepath.Join(dir, "config", "psychotokens.json"))
	if string(data) != "{\r\n  \"killReward\": 8\r\n}\r\n" {
		t.Fatalf("after text save: %q", data)
	}
	if err := undoConfig(dir, "psychotokens.json"); err != nil {
		t.Fatal(err)
	}
	data, _ = os.ReadFile(filepath.Join(dir, "config", "psychotokens.json"))
	if string(data) != "{\r\n  \"killReward\": 5\r\n}\r\n" {
		t.Fatalf("after undo: %q", data)
	}
	if err := undoConfig(dir, "mystery.yaml"); err == nil {
		t.Error("undo with nothing to undo succeeded")
	}
}
