// The Psychos launcher (internally "modsync") keeps friends' Minecraft mods identical to the host's.
package main

import (
	"flag"
	"fmt"
	"os"
	"os/signal"
	"strings"
)

// version is replaced at release build time with the release tag's version.
var version = "0.23.1"

// appName is the name shown to people; internal identifiers stay "modsync".
const appName = "The Psychos"

const usage = ` - keep your friends' Minecraft mods in sync with yours

  thepsychos                     open the app in your browser
  thepsychos share [flags]       share your mods (host)
  thepsychos export [flags] DIR  write a static pack to upload to a web host
  thepsychos play URL            sync a pack and open the Minecraft Launcher
  thepsychos sync URL            sync only

Flags for share/export:
  -dir PATH       game folder containing mods/ (default: your .minecraft)
  -version ID     launcher version you play with, e.g. fabric-loader-0.16.9-1.21.1
  -name NAME      pack name shown to friends
  -with LIST      extra folders to share: config,resourcepacks,shaderpacks
  -strict         friends' extra mods are moved out of the way
  -port N         port to share on (default 25580)

Opening the app syncs your packs and updates it to the newest release.
Set MODSYNC_NO_UPDATE=1 to stop it updating by itself.
`

func main() {
	if err := run(os.Args[1:]); err != nil {
		fmt.Fprintln(os.Stderr, "error:", err)
		os.Exit(1)
	}
}

func run(args []string) error {
	if len(args) == 1 && args[0] == "keeper" {
		return runKeeper() // before anything else: it must not touch the launcher's own files
	}
	a := newApp()
	if len(args) == 0 {
		return a.runUI(true)
	}
	cliProgress := Progress{Log: func(s string) { fmt.Println(s) }}
	switch args[0] {
	case "ui":
		return a.runUI(false)
	case "share", "export":
		fs := flag.NewFlagSet(args[0], flag.ContinueOnError)
		c := a.set.Host
		if c.GameDir == "" {
			c.GameDir = a.set.MinecraftDir
		}
		fs.StringVar(&c.GameDir, "dir", c.GameDir, "")
		ver := fs.String("version", c.VersionID, "")
		fs.StringVar(&c.Name, "name", c.Name, "")
		with := fs.String("with", strings.Join(c.Dirs, ","), "")
		fs.BoolVar(&c.Strict, "strict", c.Strict, "")
		fs.IntVar(&c.Port, "port", c.Port, "")
		if err := fs.Parse(args[1:]); err != nil {
			return err
		}
		c.Dirs = strings.Split(*with, ",")
		if *ver != c.VersionID || c.Loader == "" {
			found := false
			for _, v := range listVersions(a.set.MinecraftDir) {
				if v.ID == *ver {
					c.VersionID, c.Minecraft, c.Loader, c.LoaderVersion = v.ID, v.Minecraft, v.Loader, v.LoaderVersion
					found = true
				}
			}
			if !found {
				return fmt.Errorf("version %q is not installed in %s (use -version with one of the folders in versions/)", *ver, a.set.MinecraftDir)
			}
		}
		if args[0] == "export" {
			if fs.NArg() != 1 {
				return fmt.Errorf("usage: thepsychos export [flags] DIR")
			}
			if err := c.normalize(); err != nil {
				return err
			}
			a.set.Host = c
			a.save()
			pack, copied, err := exportPack(&c, a.scanner, fs.Arg(0), false)
			if err != nil {
				return err
			}
			fmt.Printf("Exported %q: %d files, %d copied (the rest download from Modrinth).\nUpload the contents of %s and share the address of that folder.\n",
				pack.Name, len(pack.Files), copied, fs.Arg(0))
			return nil
		}
		if err := a.startShare(c); err != nil {
			return err
		}
		fmt.Printf("Sharing %q from %s\n", a.sharing.Name, a.sharing.GameDir)
		for _, ip := range lanAddresses() {
			fmt.Printf("  http://%s:%d\n", ip, a.sharing.Port)
		}
		fmt.Println("Press Ctrl+C to stop.")
		ch := make(chan os.Signal, 1)
		signal.Notify(ch, os.Interrupt)
		<-ch
		a.stopShare()
		return nil
	case "play", "sync":
		if len(args) != 2 {
			return fmt.Errorf("usage: thepsychos %s URL", args[0])
		}
		jp, err := a.join(args[1])
		if err != nil {
			return err
		}
		note, err := a.play(jp.ID, args[0] == "play", false, cliProgress)
		if err != nil {
			return err
		}
		fmt.Println(note)
		return nil
	case "version", "-v", "--version":
		fmt.Println(version)
		return nil
	}
	fmt.Print(appName + " " + version + usage)
	return nil
}
