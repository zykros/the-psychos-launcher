//go:build !windows

package main

const shortcutsSupported = false

func makeShortcuts(exe string) error { return nil }
