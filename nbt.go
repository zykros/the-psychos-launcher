package main

import (
	"bufio"
	"bytes"
	"encoding/binary"
	"errors"
	"io"
	"math"
	"os"
)

// A small reader/writer for Minecraft's NBT format, enough to add one entry
// to servers.dat (the multiplayer server list) without disturbing whatever
// else is in the file.

const (
	nbtEnd = iota
	nbtByte
	nbtShort
	nbtInt
	nbtLong
	nbtFloat
	nbtDouble
	nbtByteArray
	nbtString
	nbtList
	nbtCompound
	nbtIntArray
	nbtLongArray
)

type nbtTag struct {
	Type  byte
	Name  string
	Value any
}

type nbtListValue struct {
	Elem  byte
	Items []any
}

type nbtReader struct {
	r     *bufio.Reader
	depth int
}

func (d *nbtReader) read(v any) error { return binary.Read(d.r, binary.BigEndian, v) }

func (d *nbtReader) str() (string, error) {
	var n uint16
	if err := d.read(&n); err != nil {
		return "", err
	}
	b := make([]byte, n)
	_, err := io.ReadFull(d.r, b)
	return string(b), err
}

func (d *nbtReader) length() (int, error) {
	var n int32
	if err := d.read(&n); err != nil {
		return 0, err
	}
	if n < 0 || n > 1<<22 {
		return 0, errors.New("nbt: unreasonable length")
	}
	return int(n), nil
}

func (d *nbtReader) payload(t byte) (any, error) {
	if d.depth++; d.depth > 64 {
		return nil, errors.New("nbt: nested too deeply")
	}
	defer func() { d.depth-- }()
	switch t {
	case nbtByte:
		var v int8
		err := d.read(&v)
		return v, err
	case nbtShort:
		var v int16
		err := d.read(&v)
		return v, err
	case nbtInt:
		var v int32
		err := d.read(&v)
		return v, err
	case nbtLong:
		var v int64
		err := d.read(&v)
		return v, err
	case nbtFloat:
		var v uint32
		err := d.read(&v)
		return math.Float32frombits(v), err
	case nbtDouble:
		var v uint64
		err := d.read(&v)
		return math.Float64frombits(v), err
	case nbtByteArray:
		n, err := d.length()
		if err != nil {
			return nil, err
		}
		b := make([]byte, n)
		_, err = io.ReadFull(d.r, b)
		return b, err
	case nbtString:
		return d.str()
	case nbtList:
		elem, err := d.r.ReadByte()
		if err != nil {
			return nil, err
		}
		n, err := d.length()
		if err != nil {
			return nil, err
		}
		l := nbtListValue{Elem: elem}
		for i := 0; i < n; i++ {
			v, err := d.payload(elem)
			if err != nil {
				return nil, err
			}
			l.Items = append(l.Items, v)
		}
		return l, nil
	case nbtCompound:
		var tags []nbtTag
		for {
			tt, err := d.r.ReadByte()
			if err != nil {
				return nil, err
			}
			if tt == nbtEnd {
				return tags, nil
			}
			name, err := d.str()
			if err != nil {
				return nil, err
			}
			v, err := d.payload(tt)
			if err != nil {
				return nil, err
			}
			tags = append(tags, nbtTag{tt, name, v})
		}
	case nbtIntArray:
		n, err := d.length()
		if err != nil {
			return nil, err
		}
		v := make([]int32, n)
		return v, d.read(v)
	case nbtLongArray:
		n, err := d.length()
		if err != nil {
			return nil, err
		}
		v := make([]int64, n)
		return v, d.read(v)
	}
	return nil, errors.New("nbt: unknown tag type")
}

func nbtDecode(data []byte) (nbtTag, error) {
	d := &nbtReader{r: bufio.NewReader(bytes.NewReader(data))}
	t, err := d.r.ReadByte()
	if err != nil || t != nbtCompound {
		return nbtTag{}, errors.New("nbt: not an uncompressed compound")
	}
	name, err := d.str()
	if err != nil {
		return nbtTag{}, err
	}
	v, err := d.payload(t)
	return nbtTag{t, name, v}, err
}

func nbtWriteString(w *bytes.Buffer, s string) {
	binary.Write(w, binary.BigEndian, uint16(len(s)))
	w.WriteString(s)
}

func nbtWritePayload(w *bytes.Buffer, t byte, v any) {
	be := func(x any) { binary.Write(w, binary.BigEndian, x) }
	switch t {
	case nbtFloat:
		be(math.Float32bits(v.(float32)))
	case nbtDouble:
		be(math.Float64bits(v.(float64)))
	case nbtByteArray:
		be(int32(len(v.([]byte))))
		w.Write(v.([]byte))
	case nbtString:
		nbtWriteString(w, v.(string))
	case nbtList:
		l := v.(nbtListValue)
		w.WriteByte(l.Elem)
		be(int32(len(l.Items)))
		for _, it := range l.Items {
			nbtWritePayload(w, l.Elem, it)
		}
	case nbtCompound:
		for _, tag := range v.([]nbtTag) {
			w.WriteByte(tag.Type)
			nbtWriteString(w, tag.Name)
			nbtWritePayload(w, tag.Type, tag.Value)
		}
		w.WriteByte(nbtEnd)
	case nbtIntArray:
		be(int32(len(v.([]int32))))
		be(v)
	case nbtLongArray:
		be(int32(len(v.([]int64))))
		be(v)
	default: // fixed-size numbers
		be(v)
	}
}

func nbtEncode(root nbtTag) []byte {
	var w bytes.Buffer
	w.WriteByte(root.Type)
	nbtWriteString(&w, root.Name)
	nbtWritePayload(&w, root.Type, root.Value)
	return w.Bytes()
}

// upsertServerEntry makes sure the multiplayer list at path has an entry
// called name pointing at addr. Other entries and fields are preserved.
func upsertServerEntry(path, name, addr string) error {
	root := nbtTag{Type: nbtCompound, Value: []nbtTag{}}
	data, err := os.ReadFile(path)
	if err == nil {
		if root, err = nbtDecode(data); err != nil {
			return err // unfamiliar file: leave it alone
		}
	} else if !os.IsNotExist(err) {
		return err
	}
	tags := root.Value.([]nbtTag)
	idx := -1
	for i, t := range tags {
		if t.Name == "servers" && t.Type == nbtList {
			idx = i
		}
	}
	if idx < 0 {
		tags = append(tags, nbtTag{nbtList, "servers", nbtListValue{Elem: nbtCompound}})
		idx = len(tags) - 1
	}
	list := tags[idx].Value.(nbtListValue)
	if len(list.Items) > 0 && list.Elem != nbtCompound {
		return errors.New("nbt: unexpected server list")
	}
	list.Elem = nbtCompound
	found := false
	for i, it := range list.Items {
		entry := it.([]nbtTag)
		isOurs := false
		for _, f := range entry {
			if f.Name == "name" && f.Type == nbtString && f.Value == name {
				isOurs = true
			}
		}
		if !isOurs {
			continue
		}
		found = true
		hasIP := false
		for j, f := range entry {
			if f.Name == "ip" && f.Type == nbtString {
				hasIP = true
				if f.Value == addr {
					return nil // already right: do not touch the file
				}
				entry[j].Value = addr
			}
		}
		if !hasIP {
			entry = append(entry, nbtTag{nbtString, "ip", addr})
		}
		list.Items[i] = entry
	}
	if !found {
		// First in the list, so friends see it at the top.
		list.Items = append([]any{[]nbtTag{{nbtString, "name", name}, {nbtString, "ip", addr}}}, list.Items...)
	}
	tags[idx].Value = list
	root.Value = tags
	return writeFileAtomic(path, nbtEncode(root))
}
