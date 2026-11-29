//go:build windows

package main

import (
	"errors"
	"fmt"
	"path/filepath"
	"runtime"
	"syscall"
	"unsafe"
)

// Desktop and Start menu shortcuts, made with Windows' own shortcut
// interface (IShellLink) so they are ordinary .lnk files.

const shortcutsSupported = true

type guid struct {
	a    uint32
	b, c uint16
	d    [8]byte
}

var (
	clsidShellLink  = guid{0x00021401, 0, 0, [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
	iidShellLinkW   = guid{0x000214F9, 0, 0, [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
	iidPersistFile  = guid{0x0000010B, 0, 0, [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
	folderDesktop   = guid{0xB4BFCC3A, 0xDB2C, 0x424C, [8]byte{0xB0, 0x29, 0x7F, 0xE9, 0x9A, 0x87, 0xC6, 0x41}}
	folderStartMenu = guid{0xA77F5D77, 0x2E2B, 0x44C3, [8]byte{0xA6, 0xA2, 0xAB, 0xA6, 0x01, 0x05, 0x4A, 0x51}} // Start menu > Programs

	ole32   = syscall.NewLazyDLL("ole32.dll")
	shell32 = syscall.NewLazyDLL("shell32.dll")
)

// comObj is a COM object as Windows hands it out: a pointer to its table
// of methods.
type comObj struct{ methods *[32]uintptr }

// comCall calls method number n of a COM object.
func comCall(obj *comObj, n int, args ...uintptr) error {
	hr, _, _ := syscall.SyscallN(obj.methods[n], append([]uintptr{uintptr(unsafe.Pointer(obj))}, args...)...)
	if int32(hr) < 0 {
		return fmt.Errorf("Windows error 0x%08X", uint32(hr))
	}
	return nil
}

func knownFolder(id *guid) (string, error) {
	var p *uint16
	hr, _, _ := shell32.NewProc("SHGetKnownFolderPath").Call(uintptr(unsafe.Pointer(id)), 0, 0, uintptr(unsafe.Pointer(&p)))
	if int32(hr) < 0 || p == nil {
		return "", errors.New("could not find the folder")
	}
	defer ole32.NewProc("CoTaskMemFree").Call(uintptr(unsafe.Pointer(p)))
	return syscall.UTF16ToString(unsafe.Slice(p, 32768)), nil
}

func writeShortcut(lnk, exe string) error {
	var link, file *comObj
	const clsctxInprocServer = 1
	hr, _, _ := ole32.NewProc("CoCreateInstance").Call(uintptr(unsafe.Pointer(&clsidShellLink)), 0, clsctxInprocServer,
		uintptr(unsafe.Pointer(&iidShellLinkW)), uintptr(unsafe.Pointer(&link)))
	if int32(hr) < 0 || link == nil {
		return fmt.Errorf("Windows error 0x%08X", uint32(hr))
	}
	defer comCall(link, 2) // Release
	w := func(s string) uintptr {
		p, _ := syscall.UTF16PtrFromString(s)
		return uintptr(unsafe.Pointer(p))
	}
	// IShellLinkW methods, by their position in the interface.
	const setDescription, setWorkingDirectory, setIconLocation, setPath = 7, 9, 17, 20
	if err := comCall(link, setPath, w(exe)); err != nil {
		return err
	}
	comCall(link, setWorkingDirectory, w(filepath.Dir(exe)))
	comCall(link, setDescription, w(appName+" launcher"))
	comCall(link, setIconLocation, w(exe), 0)
	if err := comCall(link, 0, uintptr(unsafe.Pointer(&iidPersistFile)), uintptr(unsafe.Pointer(&file))); err != nil || file == nil { // QueryInterface
		return errors.New("Windows would not save the shortcut")
	}
	defer comCall(file, 2)
	const save = 6 // IPersistFile::Save
	return comCall(file, save, w(lnk), 1)
}

// makeShortcuts puts a shortcut to the launcher on the desktop and in the
// Start menu, replacing ones made earlier.
func makeShortcuts(exe string) error {
	done := make(chan error, 1)
	go func() {
		runtime.LockOSThread() // COM is set up per thread
		defer runtime.UnlockOSThread()
		const apartmentThreaded = 2
		if hr, _, _ := ole32.NewProc("CoInitializeEx").Call(0, apartmentThreaded); int32(hr) < 0 {
			done <- fmt.Errorf("Windows error 0x%08X", uint32(hr))
			return
		}
		defer ole32.NewProc("CoUninitialize").Call()
		var first error
		for _, id := range []*guid{&folderDesktop, &folderStartMenu} {
			dir, err := knownFolder(id)
			if err == nil {
				err = writeShortcut(filepath.Join(dir, appName+".lnk"), exe)
			}
			if err != nil && first == nil {
				first = err
			}
		}
		done <- first
	}()
	return <-done
}
