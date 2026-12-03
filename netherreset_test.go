package main

import (
	"os"
	"path/filepath"
	"testing"
)

func testPlayerNBT(dim string) nbtTag {
	return nbtTag{Type: nbtCompound, Value: []nbtTag{
		{nbtString, "Dimension", dim},
		{nbtList, "Pos", nbtListValue{Elem: nbtDouble, Items: []any{12.5, 40.0, -7.25}}},
		{nbtList, "Motion", nbtListValue{Elem: nbtDouble, Items: []any{0.1, -3.0, 0.0}}},
		{nbtFloat, "FallDistance", float32(22)},
		{nbtCompound, "RootVehicle", []nbtTag{{nbtString, "id", "minecraft:strider"}}},
		{nbtList, "Inventory", nbtListValue{Elem: nbtCompound, Items: []any{
			[]nbtTag{{nbtString, "id", "minecraft:diamond"}, {nbtInt, "count", int32(64)}, {nbtByte, "Slot", int8(3)}},
		}}},
		{nbtLong, "UUIDMost", int64(-42)},
		{nbtShort, "Fire", int16(-20)},
		{nbtByteArray, "bytes", []byte{1, 2, 3}},
		{nbtIntArray, "UUID", []int32{1, -2, 3, 4}},
		{nbtLongArray, "longs", []int64{1 << 60, -1}},
		{nbtList, "empty", nbtListValue{Elem: nbtEnd}},
		{nbtString, "modded:näme", "ünïcode"},
	}}
}

func TestResetNether(t *testing.T) {
	dir := t.TempDir()
	world := filepath.Join(dir, "world")
	write := func(rel string, data []byte) {
		p := filepath.Join(world, filepath.FromSlash(rel))
		os.MkdirAll(filepath.Dir(p), 0o755)
		if err := os.WriteFile(p, data, 0o644); err != nil {
			t.Fatal(err)
		}
	}
	if _, _, err := resetNetherFiles(dir); err == nil {
		t.Fatal("reset a Nether that does not exist")
	}
	level := nbtTag{Type: nbtCompound, Value: []nbtTag{{nbtCompound, "Data", []nbtTag{
		{nbtInt, "SpawnX", int32(100)}, {nbtInt, "SpawnY", int32(70)}, {nbtInt, "SpawnZ", int32(-8)}}}}}
	write("level.dat", gzipped(nbtEncode(level)))
	write("DIM-1/region/r.0.0.mca", []byte("nether"))
	write("DIM-1/data/raids.dat", []byte("x"))
	write("DIM1/region/r.0.0.mca", []byte("end"))
	write("region/r.0.0.mca", []byte("overworld"))
	write("dimensions/tensura/hell/region/r.0.0.mca", []byte("modded"))
	inNether, inOver := gzipped(nbtEncode(testPlayerNBT(netherDim))), gzipped(nbtEncode(testPlayerNBT("minecraft:overworld")))
	write("playerdata/aaaa.dat", inNether)
	write("playerdata/aaaa.dat_old", inNether)
	write("playerdata/bbbb.dat", inOver)
	write("playerdata/cccc.dat", []byte("not a player file"))
	os.WriteFile(deathsPath(dir), []byte(`{"Zavi":[{"at":"1","x":"1","y":"2","z":"3","dim":"minecraft:the_nether"},{"at":"2","x":"1","y":"2","z":"3","dim":"minecraft:overworld"}]}`), 0o644)
	os.MkdirAll(filepath.Join(dir, netherKept, "DIM-1"), 0o755) // from an earlier reset
	os.WriteFile(filepath.Join(dir, netherKept, "DIM-1", "stale"), nil, 0o644)

	moved, stuck, err := resetNetherFiles(dir)
	// cccc cannot be read, so nobody knows where that player is: it is reported.
	if err != nil || moved != 1 || len(stuck) != 1 || stuck[0] != "cccc" {
		t.Fatalf("moved %d, stuck %v, err %v", moved, stuck, err)
	}
	if _, err := os.Stat(filepath.Join(world, "DIM-1")); err == nil {
		t.Error("the Nether is still there")
	}
	for _, kept := range []string{"DIM1/region/r.0.0.mca", "region/r.0.0.mca", "dimensions/tensura/hell/region/r.0.0.mca", "level.dat"} {
		if !fileExists(filepath.Join(world, filepath.FromSlash(kept))) {
			t.Errorf("%s is gone", kept)
		}
	}
	if !fileExists(filepath.Join(dir, netherKept, "DIM-1", "region", "r.0.0.mca")) || fileExists(filepath.Join(dir, netherKept, "DIM-1", "stale")) {
		t.Error("the old Nether was not kept (or the one before it was)")
	}
	if b, _ := os.ReadFile(filepath.Join(dir, netherKept, "playerdata", "aaaa.dat")); string(b) != string(inNether) {
		t.Error("the player's file from before was not kept")
	}
	if b, _ := os.ReadFile(filepath.Join(world, "playerdata", "bbbb.dat")); string(b) != string(inOver) {
		t.Error("a player outside the Nether was changed")
	}

	// The moved player: at the spawn point, everything else as it was.
	for _, f := range []string{"aaaa.dat", "aaaa.dat_old"} {
		raw, _ := os.ReadFile(filepath.Join(world, "playerdata", f))
		plain, err := gunzip(raw)
		if err != nil {
			t.Fatal(err)
		}
		got, err := nbtDecode(plain)
		if err != nil {
			t.Fatal(err)
		}
		want := testPlayerNBT("minecraft:overworld")
		tags := want.Value.([]nbtTag)
		tags[1].Value = nbtListValue{Elem: nbtDouble, Items: []any{100.5, 70.0, -7.5}}
		tags[2].Value = nbtListValue{Elem: nbtDouble, Items: []any{0.0, 0.0, 0.0}}
		tags[3].Value = float32(0)
		want.Value = append(tags[:4:4], tags[5:]...) // no vehicle
		if string(nbtEncode(got)) != string(nbtEncode(want)) {
			t.Errorf("%s: got %+v", f, got)
		}
	}
	if d := readDeaths(dir)["Zavi"]; len(d) != 1 || d[0].Dim != "minecraft:overworld" {
		t.Errorf("death points: %+v", d)
	}

	// Without a readable spawn point the player cannot be moved, and is named.
	write("DIM-1/region/r.0.0.mca", []byte("nether again"))
	write("playerdata/aaaa.dat", inNether)
	os.Remove(filepath.Join(world, "level.dat"))
	moved, stuck, err = resetNetherFiles(dir)
	if err != nil || moved != 0 || len(stuck) != 2 || stuck[0] != "aaaa" {
		t.Fatalf("moved %d, stuck %v, err %v", moved, stuck, err)
	}
	if b, _ := os.ReadFile(filepath.Join(world, "playerdata", "aaaa.dat")); string(b) != string(inNether) {
		t.Error("a player who could not be moved was changed")
	}
}
