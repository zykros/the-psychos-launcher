package main

import (
	"archive/zip"
	"bytes"
	"encoding/json"
	"path/filepath"
	"strings"
	"testing"
)

func TestVersionRanges(t *testing.T) {
	for _, c := range []struct {
		rng, version string
		want         bool
	}{
		{`">=0.6.10 <1.0.0"`, "0.6.10", true}, {`">=0.6.10 <1.0.0"`, "1.0.0", false}, {`">=0.6.10 <1.0.0"`, "0.6.9", false},
		{`"<0.32.4"`, "0.31.6", true}, {`"<0.32.4"`, "0.32.4", false}, {`"<0.32.4"`, "0.34.1", false},
		{`"*"`, "anything at all", true}, {`"1.21.x"`, "1.21.1", true}, {`"1.21.x"`, "1.20.4", false},
		{`"~1.21.1"`, "1.21.4", true}, {`"~1.21.1"`, "1.22", false}, {`"^2.1.0"`, "2.9.0", true}, {`"^2.1.0"`, "3.0.0", false},
		{`[">=1.0.0 <2.0.0", ">=3.0.0"]`, "3.5", true}, {`[">=1.0.0 <2.0.0", ">=3.0.0"]`, "2.5", false},
		{`">=1.2.0"`, "1.2.0-beta.3", false}, {`">=19.50"`, "19.76.1.484", true}, {`"=5.1.8"`, "5.1.8+1.21.1", true},
	} {
		got, known := rangeMatches(json.RawMessage(c.rng), c.version)
		if !known || got != c.want {
			t.Errorf("%s against %s: got %v (understood %v), want %v", c.rng, c.version, got, known, c.want)
		}
	}
	// What cannot be read is not judged.
	for _, c := range [][2]string{{`">=1.0"`, "${version}"}, {`">=abc"`, "1.0"}, {`{"odd":1}`, "1.0"}} {
		if _, known := rangeMatches(json.RawMessage(c[0]), c[1]); known {
			t.Errorf("%s against %s should be left alone", c[0], c[1])
		}
	}
}

func TestCheckMods(t *testing.T) {
	dir := t.TempDir()
	mod := func(file, json string, more map[string]string) {
		files := map[string]string{"fabric.mod.json": json}
		for k, v := range more {
			files[k] = v
		}
		writeZip(t, filepath.Join(dir, file), files)
	}
	// A library bundled inside another mod counts as present.
	var inner bytes.Buffer
	zw := zip.NewWriter(&inner)
	w, _ := zw.Create("fabric.mod.json")
	w.Write([]byte(`{"id":"bundledlib","version":"2.0.0","provides":["oldlibname"]}`))
	zw.Close()
	mod("api.jar", `{"id":"fabric-api","name":"Fabric API","version":"0.116.0","jars":[{"file":"META-INF/jars/lib.jar"}]}`, map[string]string{"META-INF/jars/lib.jar": inner.String()})
	mod("fine.jar", `{"id":"fine","name":"Fine Mod","version":"1.0.0","depends":{"minecraft":"~1.21.1","java":">=21","fabricloader":">=0.16","fabric-api":"*","bundledlib":">=2.0.0","oldlibname":"*"},"breaks":{"notinstalled":"*","opac":">=1.0.0"}}`, nil)
	mod("opac.jar", `{"id":"opac","name":"Open Parties and Claims","version":"0.31.6"}`, nil)
	mod("odd.jar", "{\"id\":\"odd\",\"version\":\"${version}\",\"description\":\"line\nbreak\",\"depends\":{\"opac\":\">=nonsense\"}}", nil)
	if got := checkMods(dir); len(got) != 0 {
		t.Fatalf("a pack that fits together was faulted: %+v", got)
	}

	mod("minimap.jar", `{"id":"xaerominimap","name":"Xaero's Minimap","version":"26.6.0","breaks":{"opac":"<0.32.4"}}`, nil)
	mod("jei.jar", `{"id":"jei","name":"Just Enough Items","version":"19.76.1.484","depends":{"mezz_config":">=0.6.10 <1.0.0","fabric-api":">=0.200.0"}}`, nil)
	got := checkMods(dir)
	var text []string
	for _, p := range got {
		text = append(text, p.Text)
	}
	all := strings.Join(text, "\n")
	for _, want := range []string{
		`Just Enough Items 19.76.1.484 needs the mod "mezz_config" (at least 0.6.10 and older than 1.0.0), which is not in your pack`,
		`Just Enough Items 19.76.1.484 needs Fabric API at least 0.200.0, but your pack has 0.116.0 (api.jar)`,
		`Xaero's Minimap 26.6.0 does not work with Open Parties and Claims older than 0.32.4, and your pack has 0.31.6 (opac.jar)`,
	} {
		if !strings.Contains(all, want) {
			t.Errorf("missing: %s\ngot:\n%s", want, all)
		}
	}
	if len(got) != 3 {
		t.Fatalf("%d problems:\n%s", len(got), all)
	}
}
