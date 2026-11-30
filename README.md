# The Psychos

A small Minecraft launcher companion that keeps your friends' mods identical to yours.

You share the mods folder you play with. Friends enter your IP in The Psychos, press **Join**, then **Play**: it downloads whatever changed, removes what you removed, installs the matching mod loader, and adds a ready-to-play profile to the official Minecraft Launcher. Next time you add or update a mod, they press Play again and get it.

It is one Windows program with no installer and no dependencies. It opens in its own window (using the Edge engine that comes with Windows); closing the window closes the launcher. If neither Edge nor Chrome is installed, it opens in your default browser instead, and the **Quit** link at the bottom closes it.

## What it does and does not do

- It **does not replace the Minecraft Launcher or handle your Microsoft login**. It prepares everything and hands over to Mojang's official launcher, where friends sign in with their own account and the game starts as usual. Everyone needs to own Minecraft: Java Edition.
- The Psychos downloads its own copy of Mojang's official launcher on first use and keeps it, with its own data, in the settings folder under `minecraft-launcher`. Friends do not need the Minecraft Launcher installed; they sign in once in that copy and press Play. It is always used, even if another Minecraft Launcher is installed, and is kept separate from it.
- **Memory is set automatically.** Each friend's profile gets about half of that computer's RAM, between 2 GB and 8 GB, instead of the Minecraft Launcher's 2 GB default. Java arguments someone sets on the profile by hand are left alone.
- Each pack gets its **own game folder** (`instances/<pack>` under the launcher's settings folder), so a friend's existing mods, worlds and settings are never touched.
- Mods that exist on Modrinth are downloaded from Modrinth's CDN; anything else comes straight from you. Every file is checked against a SHA-512 hash before it is kept.
- Supports Fabric, Quilt, Forge, NeoForge and vanilla. Fabric and Quilt are installed directly. Forge and NeoForge are installed by running their official installer, which needs Java. If none is found on the computer, The Psychos downloads Mojang's own Java for that Minecraft version. Nobody has to install Java themselves.

## For the host (you)

**Quickest start:** on the **Share** tab, press **Choose .mrpack file** and pick a Modrinth modpack file. The Psychos downloads its mods, unpacks its config into a pack folder of its own (`packs/<name>` in the settings folder), and fills in the loader and versions. **Play my pack** then opens the Minecraft Launcher for you, and **Start sharing** gives your friends the same pack. Importing a newer version of the same pack updates it in place.

To share a folder you already play from instead:

1. Run The Psychos and open **Share my mods**.
2. Pick the launcher profile or installed version you play with. The loader and versions fill in.
3. Press **Check my mods** to see what will be shared, then choose one way to share:
   - **Share live from this computer**: friends always get what is in your folder right now, while The Psychos is open. It shows the three things to give your friends: your **IP**, the **Share port** (25580) and the **Server port** (25565). The IP shown is your public one, which is what friends on other networks need; it is looked up from a public "what is my IP" service when you start sharing. For it to work from outside, forward both ports on your router to your computer (or use a tunnel/VPN such as Tailscale or playit.gg). Friends on your own network use the local address shown underneath.
   - **Publish a copy to a website**: exports `pack.json` plus the mods that are not on Modrinth. Upload that folder anywhere that serves files (GitHub Pages works) and share its address. Export again after changing mods.

Besides `mods`, you can also share `config`, `resourcepacks` and `shaderpacks`. Nothing else in your game folder (worlds, screenshots, options, accounts) is ever readable through the share.

**Resource packs and shaders** each have their own box on the Share tab, with a folder button that opens the right folder (creating it if needed). Put the `.zip` files there and tick **Share with friends**. Friends then get the files, and whatever you have switched on in your own game is switched on in theirs: the resource packs enabled under Options → Resource Packs, and the shader selected in Iris (or Oculus on Forge). That happens when your choice changes; a friend who later turns something off keeps it off until you change yours again. The folder button next to **Pick what you play** opens the pack folder itself.

**Your mods** (step 2 on the Share tab) keeps the pack current without leaving the launcher:

- **Check for updates** asks Modrinth which of your mods have a newer version for your Minecraft version and loader, and lists them. **Update** replaces one, **Update all** replaces every one. Mods that are not from Modrinth are left alone.
- **Add a mod** searches Modrinth for mods that fit your pack. **Add** downloads the newest release into your `mods` folder, together with any mods it requires that you do not have yet.

**Will it start?** Every Fabric mod states which other mods it needs and which it cannot run with. The launcher reads those statements across your whole pack and, when they are not met, shows a red box in step 2 saying so in plain words, for example "Xaero's Minimap 26.6.0 does not work with Open Parties and Claims older than 0.32.4, and your pack has 0.31.6". It checks when you open the Share tab and after every change to the mods, and the server console repeats the warning when you start the server. An update whose newer version needs a mod the old one did not also brings that mod in by itself. The check stays quiet about anything it cannot read, so an empty box is a good sign but not a guarantee.

A modpack is tested with the exact versions it came with, and newer versions of its mods do not always work together, so update one at a time where you can. Two ways back if an update breaks the game:

- **Undo last update** (beside *Check for updates*) puts back the versions the most recent update replaced. They are kept in `mods-before-update` in the pack folder until the next update.
- **Restore the pack's versions** appears in step 2 whenever mods of an installed pack are not the versions it came with. One press looks each of them up on Modrinth, downloads the pack's version and moves the newer file to `mods-replaced`. No pack file needed.
- **Install the pack's `.mrpack` again** (step 1) to return every mod of the pack to the version the pack was made with. Other versions of those mods are moved to `mods-replaced`; mods you added yourself stay.

**Remove a mod** (also in step 2) lists the pack's mods; type part of a name to find one. The file is moved to `mods-removed` in the pack folder rather than deleted.

Every download is checked against the hash Modrinth lists for it, and only Modrinth's own download server is used. While you are sharing, friends get the change on their next sync; a running server needs a restart to pick it up.

**Exact match** moves any extra mods a friend added into `mods-removed`. Without it, friends keep their own client-side extras (minimaps and so on) alongside yours.

## Discord

The **Discord** box under Settings on the Server tab sends the server's news to Discord, each kind to a channel of its own:

| Kind | What is posted |
| --- | --- |
| Server status | The server coming online and stopping |
| Chat, joins and leaves | What players say, and who joins or leaves |
| All commands | Every command used, with who used it and exactly what they typed |
| Achievements | Advancements, goals and challenges players complete |
| Deaths | Who died and how |
| Mod list | What was added (+), removed (−) or updated at every change; the full list once, and on request |

For each channel, make a webhook in Discord (channel settings → Integrations → Webhooks → New Webhook → Copy Webhook URL), paste it into the matching box and press **Save**, then **Send test**. **Paste several at once** takes a list with one address per line and what it is for (`Deaths: https://…`).

A kind left empty goes to the Chat channel, so a single webhook there still gets status, achievements and deaths. Commands and the mod list are the exceptions: they are only sent if they have a channel of their own. The command log covers what players and operators type in the game and what you send from the launcher (the console box, and Players actions such as kick, teleport and give); the launcher's own housekeeping, such as saving before a backup, is left out.

The **Mod list** channel gets the whole list once, when you first set it. After that it gets a post each time the pack's mods change, saying only what was added, removed or updated. **Post full list** on that row posts the whole list again whenever you want a fresh copy. Changes made on the Share tab (add, update, remove, restore, installing a pack) are noticed within moments, and files changed by hand in the `mods` folder within about 20 seconds, while the launcher is open.

No mod is needed: the launcher reads this from the server's console. It is one-way (game to Discord). The addresses are stored on your computer and never shown again in the window; treat them like passwords, since anyone who has one can post to that channel. Game chat cannot ping `@everyone` or anyone else.

## Server status on the Play tab

Each joined pack shows whether its Minecraft server is online, how many are playing and who, and the server's own icon, checked every few seconds while the launcher is open. It asks the server the same way the game's multiplayer list does.

## Running a Minecraft server

The **Server** tab starts a multiplayer server for the pack you set up on the Share tab (Fabric packs only for now).

- **Start server** also starts sharing your mods if you are not sharing already, so friends can sync and then join.
- **Start server** downloads Fabric's server and Mojang's Java if needed, copies your pack's mods and config into a separate server folder, and runs it. The console shows the server's output and takes commands such as `op YourName`.
- You must tick the **Minecraft EULA** box once; Mojang requires that from whoever runs a server.
- **Mods on the server** lists your mods. Those that declare themselves client-only are left off automatically; untick any other mod the server crashes on.
- Friends' launchers add your server to their multiplayer list: your public IP and server port, sent along with the pack while you are sharing. Someone who joined over your local network also gets a "(local network)" entry with the address they joined by. **Server address override** is only for a server that lives at a different address.
- **Server icon**: choose any picture and it is cropped square and shrunk to the 64×64 the game uses; without one, the server shows The Psychos icon. It appears in the multiplayer list and on friends' Play tab.
- **Settings** covers the server name, port, max players, difficulty, game mode and PvP. They are saved into `server.properties`, which the launcher creates before the first start; every other line in that file is left alone. `server-ip` there is meant to stay empty.
- The world, `server.properties` and logs live in the server folder (**Open server folder**), separate from your own game. Friends outside your network need the server port forwarded, or a tunnel.
- **Stop server** saves and stops the server, and stops sharing with it. (Closing The Psychos does the same.)
- **World backups**: while the server runs, the world is backed up automatically (every hour by default; the interval can be changed or turned off), and **Back up now** makes one on demand. Each backup is a zip in the server folder's `backups`; the newest 3 are kept. The running server is told to finish saving first, so a backup is a consistent copy. **Restore** next to a backup puts the world back to it: the server has to be stopped, and the world being replaced is kept beside it as `<world>-before-restore` (one copy) in case you change your mind.

**More settings** in the Settings card holds further switches from `server.properties`: allow flying (keep it on for modded servers, or players using jetpacks, wings or mounts get kicked for "flying"), hardcore, forcing the game mode, command blocks, the Nether, whether monsters, animals and villagers spawn, view and simulation distance, spawn protection, and kicking idle players. They are saved with the same **Save** button and take effect at the next server start.

**Restart server** (beside Stop, while the server runs) warns players in chat, waits ten seconds, then stops the server and starts it again. Sharing stays on throughout.

## Players

The Server tab has a **Players** view beside the server's own settings. It lists everyone the server knows: who is online now, who has played, and who is an operator, whitelisted or banned.

- **Kick**, **Ban / Unban**, **Make / Remove operator** and **Whitelist / Un-whitelist** are typed into the running server for you, so the server has to be running. The box below the list does the same for someone who has not joined yet.
- **Teleport…** appears on the row of anyone who is online. It lists the places that player died recently (up to 10: how long ago, the dimension and coordinates, and how they died) so you can send them back to any of them, for instance to get dropped items. The spot may still be dangerous. The launcher records a death point when it sees the death in the server console, so only deaths from this version on are listed; for a player with none recorded it offers the one place the game itself remembers. With two or more people in the game the menu also sends that player to another, or brings another to them.
- **Give item** on the row of anyone online opens a search over every item in the game and in your pack's mods (by name, such as "diamond backpack", or by id). Pick one, set how many, and it is given straight to that player.
- **Restore from backup** puts one player's progress back as it was in a world backup, without rolling the world back for everyone else. It lists the backups that player is in, by how long ago their progress was saved. What they have now is moved to `player-resets` first, and someone who is online is kicked while it happens.
- **Reset character** removes one player's saved progress on this server (inventory, ender chest, position, experience, statistics, advancements, and files mods keep under the player's name), so they start over the next time they join. This is the fix when a player's data is corrupted and they cannot join. It works with the server stopped too; a player who is online is kicked first. What they built stays. The old files are moved to `player-resets` in the server folder rather than deleted.
- **Only whitelisted players can join** switches the whitelist on or off. Turned on while the server runs, it also removes anyone online who is not on the list, so whitelist your friends and yourself first.

## For friends

1. Run The Psychos. On the Play tab enter the host's **IP**, leave **Share port** (25580) and **Server port** (25565) alone unless the host said otherwise, and press **Join**.
2. Press **Play**. The Minecraft Launcher opens with the pack ready.
3. Sign in there the first time, then press Play.

Opening The Psychos also syncs everything you have joined, so mods are current before you reach the Minecraft Launcher. If the host cannot be reached, that sync and **Play** both fail with a message saying so, rather than quietly carrying on with mods that may be out of date. The files from the last sync are left in place.

**Memory for Minecraft** on the Play tab sets how many GB the game gets, for every pack, from the next time you press Play. Left empty it is automatic: about half the computer's RAM, between 2 and 8 GB. More than a pack needs does not help and can make the game stutter.

The small buttons beside **Play** sync without starting the game, **repair** the pack, open its folder, and leave it. Repair downloads every mod and config of the pack again from the host. Use it when the game misbehaves after you changed something; it puts the pack's config files back to the host's, and keeps your worlds, your own extra mods and your game options.

If Minecraft crashed in the last week, the pack shows **crashed … · what happened?**. That opens the part of the newest crash report that usually names the cause, with a button to copy the whole report for whoever is helping you.

The first time it runs, The Psychos puts a shortcut on your desktop and in the Start menu. Delete them if you do not want them; **Add desktop shortcut** at the bottom of the window makes them again. They point at wherever the program is, so make them again if you move it.

Only join people you trust. Mods are programs that run on your computer.

The download is unsigned, so Windows shows a warning the first time: choose *More info → Run anyway*.

## Updates

The Psychos checks this repository's GitHub releases when it opens and every few hours after that. The bottom of the window shows the result, with a **Check for updates** link to look right away.

- When it finds a newer version, it downloads it (a small progress bar shows at the bottom), restarts itself into the new version in the same window, and deletes the old program file.
- If you are sharing or running the Minecraft server at that moment, it does not restart on its own: the bottom of the window shows **Restart to update**, and you choose when.
- Restarting to update does not stop the Minecraft server. The server runs in a small helper process of its own (a second "The Psychos" entry in Task Manager while a server is up), which carries on while the launcher restarts; the new version connects to it again, console and player list included. Nobody is disconnected. Sharing pauses for a few seconds and comes back by itself.
- The same goes if the launcher itself crashes or is ended: the server keeps running, and opening The Psychos again picks it up. Quitting normally, or pressing **Stop server**, still saves and stops it.
- The download is checked against the release's `SHA256SUMS.txt` and test-run before it is used; if anything fails, the current version keeps running.
- If the new version cannot be started after the swap (antivirus software sometimes blocks a freshly downloaded program), the previous version is put back.
- Set the environment variable `MODSYNC_NO_UPDATE=1` to stop it updating by itself (the link still works).

To ship an update to everyone, run the **Release** workflow with a version one higher than the last. The release must be publicly downloadable, so the repository has to be public.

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

`tools/make_icon.py` draws the icon (`icon.ico`) and packs it, together with the name, author and version Windows shows under Properties → Details, into `rsrc_windows_amd64.syso` for the Windows build. Run it again after changing the design; the release workflow runs it with `--version` to stamp each release.

The Go module and a few internal file names keep the working name `modsync`.

Running the **Release** workflow from the Actions tab with a version such as `1.2.3` (or pushing a tag named `v1.2.3`) makes GitHub Actions build the Windows program and attach it to a release.

Not affiliated with Mojang or Microsoft.
