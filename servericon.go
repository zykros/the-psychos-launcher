package main

import (
	"bytes"
	"errors"
	"image"
	"image/color"
	"image/png"
	"os"
	"path/filepath"
)

// The icon a Minecraft server shows in the multiplayer list: a 64x64 PNG
// named server-icon.png in the server folder.

func serverIconPath(serverDir string) string { return filepath.Join(serverDir, "server-icon.png") }

// defaultServerIcon draws The Psychos face (the launcher's own icon) at
// 64x64, for servers whose host has not chosen an icon.
func defaultServerIcon() []byte {
	const size, cell, radius = 64, 4, 12
	lime, ink := color.NRGBA{182, 255, 60, 255}, color.NRGBA{14, 11, 20, 255}
	img := image.NewNRGBA(image.Rect(0, 0, size, size))
	inCorner := func(x, y int) bool {
		// Outside the rounded corner if beyond the quarter circle.
		cx, cy := x, y
		if x >= size-radius {
			cx = size - 1 - x
		}
		if y >= size-radius {
			cy = size - 1 - y
		}
		if cx >= radius || cy >= radius {
			return false
		}
		dx, dy := radius-cx, radius-cy
		return dx*dx+dy*dy > radius*radius
	}
	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			if !inCorner(x, y) {
				img.SetNRGBA(x, y, lime)
			}
		}
	}
	dark := [][2]int{{10, 4}, {12, 4}, {11, 5}, {10, 6}, {12, 6}} // the crossed eye
	for x := 3; x <= 5; x++ {
		for y := 4; y <= 6; y++ {
			dark = append(dark, [2]int{x, y}) // the square eye
		}
	}
	for x := 3; x <= 12; x++ { // the zigzag grin
		y := 11
		if x%2 == 1 {
			y = 10
		}
		dark = append(dark, [2]int{x, y})
	}
	for _, p := range dark {
		for dy := 0; dy < cell; dy++ {
			for dx := 0; dx < cell; dx++ {
				img.SetNRGBA(p[0]*cell+dx, p[1]*cell+dy, ink)
			}
		}
	}
	var buf bytes.Buffer
	png.Encode(&buf, img)
	return buf.Bytes()
}

// checkServerIcon makes sure data is what the game accepts: a PNG of
// exactly 64x64 pixels.
func checkServerIcon(data []byte) error {
	if len(data) > 256<<10 {
		return errors.New("that image is too large for a server icon")
	}
	cfg, err := png.DecodeConfig(bytes.NewReader(data))
	if err != nil {
		return errors.New("the icon must be a PNG image")
	}
	if cfg.Width != 64 || cfg.Height != 64 {
		return errors.New("the icon must be exactly 64 by 64 pixels")
	}
	if _, err := png.Decode(bytes.NewReader(data)); err != nil {
		return errors.New("that PNG could not be read")
	}
	return nil
}

// serverIcon returns the server's current icon: the host's own, or the
// default one when none has been set.
func serverIcon(serverDir string) []byte {
	if data, err := os.ReadFile(serverIconPath(serverDir)); err == nil && serverDir != "" && checkServerIcon(data) == nil {
		return data
	}
	return defaultServerIcon()
}
