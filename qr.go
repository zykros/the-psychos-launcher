package main

import (
	"errors"
	"fmt"
	"strings"
)

// A small QR code maker, for the address a phone scans to open the Server
// tab. Byte mode, error correction level M, versions 1 to 6 (up to 106
// bytes), which is plenty for one address.

// qrBlocks is, per version, the number of blocks, the data codewords in
// each, and the error correction codewords per block (level M).
var qrBlocks = [7][3]int{{}, {1, 16, 10}, {1, 28, 16}, {1, 44, 26}, {2, 32, 18}, {2, 43, 24}, {4, 27, 16}}

var qrExp, qrLog = func() (exp [512]byte, log [256]byte) {
	x := 1
	for i := 0; i < 255; i++ {
		exp[i], log[x] = byte(x), byte(i)
		if x <<= 1; x&0x100 != 0 {
			x ^= 0x11d
		}
	}
	copy(exp[255:], exp[:255])
	return
}()

func qrMul(a, b byte) byte {
	if a == 0 || b == 0 {
		return 0
	}
	return qrExp[int(qrLog[a])+int(qrLog[b])]
}

// qrCheck returns the n error correction codewords for data.
func qrCheck(data []byte, n int) []byte {
	gen := make([]byte, n) // the generator polynomial, without its leading 1
	gen[n-1] = 1
	root := byte(1)
	for i := 0; i < n; i++ {
		for j := 0; j < n; j++ {
			gen[j] = qrMul(gen[j], root)
			if j+1 < n {
				gen[j] ^= gen[j+1]
			}
		}
		root = qrMul(root, 2)
	}
	rem := make([]byte, n)
	for _, b := range data {
		f := b ^ rem[0]
		copy(rem, rem[1:])
		rem[n-1] = 0
		for j := range rem {
			rem[j] ^= qrMul(gen[j], f)
		}
	}
	return rem
}

// qrMatrix returns the code for text as rows of modules, true for dark.
func qrMatrix(text string) ([][]bool, error) {
	ver := 0
	for v := 1; v <= 6; v++ {
		if len(text) <= qrBlocks[v][0]*qrBlocks[v][1]-2 {
			ver = v
			break
		}
	}
	if ver == 0 {
		return nil, errors.New("too long for a QR code")
	}
	blocks, per, ecc := qrBlocks[ver][0], qrBlocks[ver][1], qrBlocks[ver][2]

	// The data: mode, length, the bytes, then padding.
	var bits []bool
	put := func(v, n int) {
		for i := n - 1; i >= 0; i-- {
			bits = append(bits, v>>i&1 == 1)
		}
	}
	put(4, 4)
	put(len(text), 8)
	for i := 0; i < len(text); i++ {
		put(int(text[i]), 8)
	}
	total := blocks * per * 8
	for i := 0; i < 4 && len(bits) < total; i++ {
		bits = append(bits, false)
	}
	for len(bits)%8 != 0 {
		bits = append(bits, false)
	}
	for pad := 0xec; len(bits) < total; pad ^= 0xec ^ 0x11 {
		put(pad, 8)
	}
	data := make([]byte, blocks*per)
	for i, b := range bits {
		if b {
			data[i/8] |= 0x80 >> (i % 8)
		}
	}
	// Blocks are interleaved: first every block's data, then its checks.
	var words []byte
	checks := make([][]byte, blocks)
	for b := range checks {
		checks[b] = qrCheck(data[b*per:(b+1)*per], ecc)
	}
	for i := 0; i < per; i++ {
		for b := 0; b < blocks; b++ {
			words = append(words, data[b*per+i])
		}
	}
	for i := 0; i < ecc; i++ {
		for b := 0; b < blocks; b++ {
			words = append(words, checks[b][i])
		}
	}

	size := 17 + 4*ver
	fixed := make([][]bool, size) // modules that are not data
	base := make([][]bool, size)
	for i := range base {
		fixed[i], base[i] = make([]bool, size), make([]bool, size)
	}
	set := func(x, y int, dark bool) {
		if x >= 0 && y >= 0 && x < size && y < size {
			base[y][x], fixed[y][x] = dark, true
		}
	}
	abs := func(v int) int {
		if v < 0 {
			return -v
		}
		return v
	}
	for _, c := range [][2]int{{3, 3}, {size - 4, 3}, {3, size - 4}} { // finders and their margins
		for dy := -4; dy <= 4; dy++ {
			for dx := -4; dx <= 4; dx++ {
				d := max(abs(dx), abs(dy))
				set(c[0]+dx, c[1]+dy, d != 2 && d != 4)
			}
		}
	}
	for i := 8; i < size-8; i++ { // timing
		set(i, 6, i%2 == 0)
		set(6, i, i%2 == 0)
	}
	if ver >= 2 { // the one alignment pattern
		for dy := -2; dy <= 2; dy++ {
			for dx := -2; dx <= 2; dx++ {
				set(size-7+dx, size-7+dy, max(abs(dx), abs(dy)) != 1)
			}
		}
	}
	format := func(m [][]bool, mask int) {
		v := mask // level M is 00
		rem := v
		for i := 0; i < 10; i++ {
			rem = rem<<1 ^ (rem>>9)*0x537
		}
		f := (v<<10 | rem) ^ 0x5412
		bit := func(i int) bool { return f>>i&1 == 1 }
		for i := 0; i <= 5; i++ {
			m[i][8] = bit(i)
		}
		m[7][8], m[8][8], m[8][7] = bit(6), bit(7), bit(8)
		for i := 9; i < 15; i++ {
			m[8][14-i] = bit(i)
		}
		for i := 0; i < 8; i++ {
			m[8][size-1-i] = bit(i)
		}
		for i := 8; i < 15; i++ {
			m[size-15+i][8] = bit(i)
		}
		m[size-8][8] = true
	}
	for i := 0; i < 9; i++ { // keep the format's places free of data
		if i != 6 { // (that one is the timing line's)
			set(8, i, false)
			set(i, 8, false)
		}
		if i < 8 {
			set(size-1-i, 8, false)
			set(8, size-1-i, false)
		}
	}
	// The data snakes up and down in pairs of columns from the right.
	n := 0
	for right := size - 1; right >= 1; right -= 2 {
		if right == 6 {
			right = 5
		}
		for v := 0; v < size; v++ {
			for j := 0; j < 2; j++ {
				x, y := right-j, v
				if (right+1)&2 == 0 {
					y = size - 1 - v
				}
				if fixed[y][x] {
					continue
				}
				if n < len(words)*8 {
					base[y][x] = words[n/8]>>(7-n%8)&1 == 1
				}
				n++
			}
		}
	}

	var best [][]bool
	bestScore := -1
	for mask := 0; mask < 8; mask++ {
		m := make([][]bool, size)
		for y := range m {
			m[y] = append([]bool{}, base[y]...)
			for x := range m[y] {
				if fixed[y][x] {
					continue
				}
				var flip bool
				switch mask {
				case 0:
					flip = (x+y)%2 == 0
				case 1:
					flip = y%2 == 0
				case 2:
					flip = x%3 == 0
				case 3:
					flip = (x+y)%3 == 0
				case 4:
					flip = (x/3+y/2)%2 == 0
				case 5:
					flip = x*y%2+x*y%3 == 0
				case 6:
					flip = (x*y%2+x*y%3)%2 == 0
				case 7:
					flip = ((x+y)%2+x*y%3)%2 == 0
				}
				m[y][x] = m[y][x] != flip
			}
		}
		format(m, mask)
		if s := qrPenalty(m); bestScore < 0 || s < bestScore {
			best, bestScore = m, s
		}
	}
	return best, nil
}

// qrPenalty scores how hard a code is to read; lower is better.
func qrPenalty(m [][]bool) int {
	size, score, dark := len(m), 0, 0
	line := func(get func(i int) bool) {
		run := 1
		for i := 1; i <= size; i++ {
			if i < size && get(i) == get(i-1) {
				run++
				continue
			}
			if run >= 5 {
				score += run - 2
			}
			run = 1
		}
		for i := 0; i+11 <= size; i++ { // something that looks like a finder
			pat := [11]bool{true, false, true, true, true, false, true, false, false, false, false}
			fwd, back := true, true
			for k := 0; k < 11; k++ {
				fwd = fwd && get(i+k) == pat[k]
				back = back && get(i+k) == pat[10-k]
			}
			if fwd || back {
				score += 40
			}
		}
	}
	for a := 0; a < size; a++ {
		line(func(i int) bool { return m[a][i] })
		line(func(i int) bool { return m[i][a] })
		for b := 0; b < size; b++ {
			if m[a][b] {
				dark++
			}
			if a+1 < size && b+1 < size && m[a][b] == m[a][b+1] && m[a][b] == m[a+1][b] && m[a][b] == m[a+1][b+1] {
				score += 3
			}
		}
	}
	off := dark*100/(size*size) - 50
	if off < 0 {
		off = -off
	}
	return score + off/5*10
}

// qrSVG draws the code for text as a picture, with the white margin a
// camera needs round it.
func qrSVG(text string) (string, error) {
	m, err := qrMatrix(text)
	if err != nil {
		return "", err
	}
	n := len(m) + 8
	var b strings.Builder
	fmt.Fprintf(&b, `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 %d %d" shape-rendering="crispEdges"><rect width="%d" height="%d" fill="#fff"/><path fill="#000" d="`, n, n, n, n)
	for y, row := range m {
		for x, dark := range row {
			if dark {
				fmt.Fprintf(&b, "M%d %dh1v1h-1z", x+4, y+4)
			}
		}
	}
	b.WriteString(`"/></svg>`)
	return b.String(), nil
}
