# The Psychos

A small Minecraft launcher companion that keeps your friends' mods identical to yours.

You share the mods folder you play with. Friends paste one address into The Psychos and press **Sync & Play**: it downloads whatever changed, removes what you removed, installs the matching mod loader, and adds a ready-to-play profile to the official Minecraft Launcher. Next time you add or update a mod, they press Play again and get it.

It is one program with no installer and no dependencies. Running it opens its window in your browser.

## Two ways to start the game

- **Standalone** (when the build has a Microsoft app ID, see below): friends sign in with Microsoft inside The Psychos, and it downloads Minecraft, Java and the mod loader and starts the game itself. Nothing else needs to be installed.
- **Hand-off** (builds without an app ID): The Psychos prepares everything and adds a profile to the official Minecraft Launcher, where the game is started as usual.
  - **On Windows**, The Psychos downloads its own copy of Mojang's official launcher on first use and keeps it, with its own data, in the settings folder under `minecraft-launcher`. Friends do not need the Minecraft Launcher installed; they sign in once in that copy and press Play. Tick **Use the Minecraft Launcher already installed on this computer** in settings to use an installed launcher instead.
  - **On macOS and Linux**, it uses the installed Minecraft Launcher.

### Getting a Microsoft app ID

Signing players in requires an application ID registered with Microsoft and approved by Mojang. This is a one-time step for whoever publishes the launcher:

1. In the [Azure portal](https://portal.azure.com), open **App registrations → New registration**. Choose **Personal Microsoft accounts only**. No redirect URI is needed.
2. In the new app, open **Authentication** and set **Allow public client flows** to **Yes**.
3. Copy the **Application (client) ID**.
4. Ask Mojang to allow that ID to use the Minecraft API through their app review form (currently at https://aka.ms/mce-reviewappid). Until they approve it, sign-in fails at the last step with a message saying so.
5. Add the ID as a repository variable named `MS_CLIENT_ID` (GitHub: **Settings → Secrets and variables → Actions → Variables**). Release builds then include it. To try it before a release, paste it under **Good to know & settings → Microsoft app ID**.

The ID is not a secret. Sign-in uses Microsoft's device code flow: the player types a short code on microsoft.com, so no password ever passes through The Psychos. The resulting session is stored in `account.json` in the launcher's settings folder, readable only by that user. Players must own Minecraft: Java Edition.

## What it does and does not do

- Each pack gets its **own game folder** (`instances/<pack>` under the launcher's settings folder), so a friend's existing mods, worlds and settings are never touched.
- Mods that exist on Modrinth are downloaded from Modrinth's CDN; anything else comes straight from you. Every file is checked against a SHA-512 hash before it is kept.
- Supports Fabric, Quilt, Forge, NeoForge and vanilla. Fabric and Quilt are installed directly. Forge and NeoForge are installed by running their official installer, which needs Java (standalone mode downloads Mojang's own Java for this; hand-off mode uses the one the Minecraft Launcher already downloaded, when found).

## For the host (you)

1. Run The Psychos and open **Share my mods**.
2. Pick the launcher profile or installed version you play with. The loader and versions fill in.
3. Press **Check my mods** to see what will be shared, then choose one way to share:
   - **Share live from this computer**: friends always get what is in your folder right now, while The Psychos is open. On the same network the shown address works as-is. Over the internet, forward the port (default 25580) on your router, or use a tunnel/VPN such as Tailscale or playit.gg.
   - **Publish a copy to a website**: exports `pack.json` plus the mods that are not on Modrinth. Upload that folder anywhere that serves files (GitHub Pages works) and share its address. Export again after changing mods.

Besides `mods`, you can also share `config`, `resourcepacks` and `shaderpacks`. Nothing else in your game folder (worlds, screenshots, options, accounts) is ever readable through the share.

**Exact match** moves any extra mods a friend added into `mods-removed`. Without it, friends keep their own client-side extras (minimaps and so on) alongside yours.

## For friends

1. Run The Psychos, paste the address into **Add pack**.
2. Close the Minecraft Launcher, then press **Sync & Play**.
3. In the Minecraft Launcher, the profile named after the pack is selected. Press Play.

Opening The Psychos also syncs every pack you have added, so mods are current before you reach the Minecraft Launcher. If the host is not sharing at that moment, it says so and keeps the mods from the last sync.

Only add packs from people you trust. Mods are programs that run on your computer.

Unsigned downloads trigger a warning the first time: on Windows choose *More info → Run anyway*; on macOS right-click the file and choose *Open* (and run `chmod +x` on it first if needed).

## Updates

When opened, The Psychos checks this repository's GitHub releases and replaces itself with the newest version before the window appears. The download is checked against the release's `SHA256SUMS.txt` and test-run before it is swapped in; if anything fails, the current version keeps running. Set the environment variable `MODSYNC_NO_UPDATE=1` to turn this off.

To ship an update to everyone, push a tag one version higher than the last (for example `v0.6.0`). The release must be publicly downloadable, so the repository has to be public.

## Command line

```
thepsychos                     open the app in your browser
thepsychos share [flags]       share your mods (host)
thepsychos export [flags] DIR  write a static pack to upload to a web host
thepsychos play URL            sync a pack and open the Minecraft Launcher
thepsychos sync URL            sync only
```

Run `thepsychos help` for the flags. (`thepsychos` stands for whichever file you downloaded, for example `ThePsychos-windows.exe`.)

## Building

Needs Go 1.22 or newer, nothing else.

```
go test ./...
go build -o thepsychos .
```

The Go module and a few internal file names keep the working name `modsync`.

Pushing a tag named `v1.2.3` (three numbers), or publishing a GitHub release with such a tag, makes GitHub Actions build Windows, macOS and Linux binaries and attach them to a release.

Not affiliated with Mojang or Microsoft.
