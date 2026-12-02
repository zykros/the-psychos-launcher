# The Psychos: working notes

Notes for whoever (or whichever Claude session) works on this repository next. Four separate projects live here:

- **The launcher** (repository root): a Windows program, written in Go.
- **Psycho Tokens** (`psycho-tokens-mod/`): a Fabric mod for Minecraft 1.21.1, written in Java.
- **Psycho Tensura Nether Overhaul** (`psycho-tensura-nether-overhaul/`): a second Fabric mod for 1.21.1, with its own section below.
- **Tensura Skill Extras** (`tensura-skill-extras-mod/`): a Fabric add-on for Tensura: Reincarnated, with skills only slimes have. See its section below.

They are independent. The mod works with any launcher version. The links: the launcher's Give dialog knows the mod's special items (see `items.go`), and Share → "Check for updates" offers a newer Psycho Tokens jar by reading `psycho-tokens-mod/release/latest.json` on GitHub (see `psychotokens.go`).

The owner is Zavi (GitHub `zykros`). They are not a programmer: explain things in plain words, say what was and was not tested, and give download links.

## Standing instructions from the owner

- **Publish every change** without asking: after any change to the launcher, release a new version (steps below). A new mod version is committed with its built jar.
- **Windows only.** No Linux or Mac builds of the launcher.
- **Never hardcode or commit secrets.** Discord webhook addresses are pasted by the owner into fields in the app. Do not put one in code, tests, commits or logs, even if it appears in the chat.
- **Never accept the Minecraft EULA** on the owner's behalf, including in tests. (The mod's tests run on a game-test server, which does not need it.)
- Branding: the app is "The Psychos"; the footer says "Created by: Zavi".
- A sync or Play must **fail loudly** when the host cannot be reached, never carry on with stale mods.
- No model or assistant names in commits or code.

## The launcher

A single Go program (module `modsync`, standard library only) that serves a local web page (`ui.html`, embedded) in an Edge/Chrome app window. Three tabs: **Play** (join a host, sync mods, start the official Minecraft Launcher), **Share** (host shares mods; manage, update, check them), **Server** (runs a Fabric server; players, backups, settings, Discord).

Where things are:

| File | What |
| --- | --- |
| `main.go` | Version (`var version`), command line |
| `app.go` | Settings, state for the page, every `/api/...` endpoint |
| `ui.html` | The whole interface |
| `sync.go`, `pack.go`, `host.go` | Pack manifest, sharing, syncing |
| `mods.go`, `modcheck.go`, `modlog.go` | Update/add/remove/restore mods; compatibility check; Discord mod list |
| `psychotokens.go` | Offers new Psycho Tokens versions in the Share tab's update check |
| `modconfig.go` | Server tab → Mod settings: lists the server's `config` files by mod, edits them as a form or as text |
| `modreload.go` | Mod settings → Reload: finds the running server's `<command> reload` commands from its answer to `help`, and runs them |
| `server.go`, `keeper.go` | The Minecraft server and the helper process that keeps it alive through launcher updates |
| `players.go`, `playerrestore.go`, `deaths.go`, `items.go` | Players view: actions, restore from backup, death points, give |
| `backup.go`, `props.go`, `moreprops.go` | World backups, `server.properties` |
| `discord.go` | Webhooks, one per kind of news |
| `update.go`, `window.go` | Self-update, window lifetime |
| `tools/make_icon.py` | Icon and Windows version details |

Things that are easy to get wrong:

- The server runs in a **keeper** process (`thepsychos keeper`), not in the launcher. During an update the keeper is still the old version, so **its small HTTP protocol must not change**.
- The Psycho Token, the mod's four warps (Psycho Death, Home, Summon, Portal) and the Psycho Death Note are not real item ids. The Give dialog gives them with `psychotokens give` / `givedeath` / `givehome` / `givesummon` / `giveportal` / `givenote` (and `givewarp` for a pack still on a mod before 1.3.0). Which ones it offers depends on the classes in the pack's jar (`itemsInZip`).
- A share and the mod list only ever include `mods`, `config`, `resourcepacks`, `shaderpacks`. Nothing else in a game folder may become readable.
- Anything typed into the server console from user input must be validated first (player names, item ids, numbers).
- Add a mod: Modrinth's search does not show a project its author marked "unlisted" (IceAndFire Community Edition, `iceandfire-ce`, is one), so the search box also takes a Modrinth address or exact name (`modByName`). Since 0.28.1 a search that names Ice and Fire lists it anyway (`unlistedMods`; add other well-known unlisted mods there), and a search that finds nothing is tried again without small words such as "and" (Modrinth needs every word to match, so "ice and fire" missed "Ice & Fire"). `bestVersion` prefers a full release, except one its mod left behind: when the newest beta is over 90 days newer, the beta is added (add-ons such as Tensura Compat: Ice & Fire are built against the beta line and crash on the old release).
- Discord has its own view on the Server tab. Each kind of news has a switch (`WebhooksOff`) and there is one for all of Discord (`DiscordOff`); everything automatic must ask `liveHook`, never `Webhooks` directly, so a switched-off kind sends nothing while its address stays saved. Send test and Post full list are the host's own request and use the saved address.
- Reload buttons run only commands found in the server's own `help` answer, and only their reload option (`reloadCommands`, `reloadMod`); never a command name sent by the page. The `help` answer is kept out of the console view (`hushHelp`). The `help` line format (`/graves (gui|reload)`) is written from memory of Minecraft's output and tested against the stand-in only, never a real server.
- Mod settings only ever reads and writes files inside the server folder's `config` (`resolveConfig`). The form changes a value by replacing just its characters in the file, never by rewriting the file, so comments and layout survive; keep it that way.

### Checks before every commit

```
gofmt -l *.go          # must print nothing
go vet ./...
GOOS=windows go vet ./...
go test -count=1 ./... # must end in "ok": read the output, do not pipe it through tail in a && chain
```

Then drive the changed screen in a real browser (Playwright is installed): build to a scratch folder, run `MODSYNC_NO_UPDATE=1 MODSYNC_HOME=<scratch dir> <binary> ui`, open the printed address, check for page errors and that nothing overflows at 375px wide.

A stand-in Minecraft server for tests is the shell script `fakeJava` in `keeper_test.go`; start a keeper with it to try Server and Players screens.

### Releasing the launcher

Tag pushes are refused from cloud sessions, so the workflow is started by hand:

1. Bump `var version` in `main.go`.
2. `python3 tools/make_icon.py --version X.Y.Z`
3. Run the checks above, commit, `git push -u origin main`.
4. `gh api -X POST repos/zykros/the-psychos-launcher/actions/workflows/release.yml/dispatches -f ref=main -f 'inputs[version]=X.Y.Z'`
5. About two minutes later, confirm with `gh api repos/zykros/the-psychos-launcher/releases/tags/vX.Y.Z`.
6. Give the owner the link: `https://github.com/zykros/the-psychos-launcher/releases/download/vX.Y.Z/ThePsychos-windows.exe`

The workflow runs the tests itself and will not publish if they fail.

### What has never been run for real

Everything is developed on Linux with stand-ins. Not yet confirmed on Windows or a real server unless the owner has said so: desktop/Start menu shortcuts, the server surviving a launcher update, teleport/give/death points/restart against a real Minecraft server, Forge and NeoForge packs, Mod settings against the files real mods write (only hand-made samples were tried), finding and running mods' reload commands on a real server. Say so when touching these.

## Psycho Tokens (the mod)

See `psycho-tokens-mod/README.md` for what it does and its settings.

Design decisions:

- **Everything works from the server alone.** The token is a gold nugget and the warps (Psycho Death, Home, Summon, Portal; `Warp.Kind`) are echo shards, each with a hidden mark (`custom_data`), a name and a glint. That is deliberate: players need nothing installed.
- **Pictures are optional extras.** The jar carries textures and overrides the two vanilla item models, selected by `custom_model_data` 7701 (token), 7702 (Psycho Death), 7703 (Psycho Home), 7704 (Psycho Portal, also the giant head with its mouth shut), 7705 (Psycho Summon), 7706 (the giant head with its mouth open) and 7707 (the Psycho Death Note, on the book and quill and the written book). Players who have the jar (the launcher's sync gives it to everyone) see them.
- Shops and menus are chest windows whose slots cannot be taken from (`MenuHandler`). Only Psycho Death opens one (to pick a death point). Psycho Home, Summon and Portal act on the right-click itself, with no confirm window, at the owner's request (`PsychoTokens.useWarp`); a short item cooldown keeps a held button from using several.
- A Psycho Portal (`Portals`) is a pair of display entities per end (a giant item display of the Psycho head and a text display counting down), set up through NBT because their setters are private. The head starts with the item's own closed-mouth picture (7704), switches to the open mouth with its animated abyss (7706, drawn by `tools/make_portal_head.py`, 64 pixels and 24 frames) after a second, and shuts again for the last second. Its chin rests on the ground so the mouth is at walking height. Players within `REACH` of an end are moved to the other; someone who has just arrived is not sent back until they step away. Portals live in memory only: a head left by a restart carries the tag `psychotokens_portal` and is removed when it loads.
- A Psycho Death lands the player beside its target, never on it (`Graves.beside`: solid ground within two blocks, facing the target; the spot itself only if there is no ground). The target is the player's Universal Graves grave nearest the death point when that mod is on the server, else the death point. Universal Graves is asked by reflection (`Graves.graveNear`; names read from universal-graves 3.4.4: `eu.pb4.graves.grave.GraveManager.INSTANCE.getByUuid(UUID)`, `Grave.isRemoved()`, `Grave.getLocation()` with `world()` and `blockPos()`), so there is no dependency on it. That is tested against a stand-in with the same names (`FakeGraveManager` in the tests), never against the real mod; if a Universal Graves update renames those, the warp quietly falls back to the death point and logs one warning.
- The Psycho Death Note (`DeathNote`) is a troll item the owner asked for: a marked book and quill (so the game's own book screen does the writing; signing it turns it into a written book, which still counts), model 7707. Every 5 ticks each player's inventory is checked for a note with writing in it; the writer is then pinned (slowness plus being put back on the spot), thirty small item displays close in, a giant head comes in from the front, opens its mouth and the writer is killed with `kill()` (which gets past creative mode and the warp's safe time). Since 1.7.1, at the owner's request, it really works with the chance in the `deathNoteKillChance` setting (0.1): if the name written is an online player's, the same scene falls on that player instead and the writer is spared (`DeathNote.victim`). Its item description states the anime's rule ("the human whose name is written in this note shall die"); that mismatch is the joke the owner asked for, and the README and the chat message when it goes off say plainly what it really does. Timings are the constants at the top of the class. See it with `SHOT=note` on the picture client, which writes the name through the real book packet; **copy a fresh world into `build/clientshot/saves/shot` first**, because the player ends that run dead.
- Psycho invasions (`Invasions`, 1.8.0, the owner's idea): once a second each online player's next-visit time is checked (`invasionEveryMinutes`, default 30, each gap 0.5 to 1.5 times that; 0 is off). A visit stands the big head in front of the player (on ground if there is any), opens its mouth, sends out `invasionMinis` small item displays that hop to random spots around the player's current position (following the ground with `ground()`), and after a random 3 to 10 seconds sends them home in a line; the head then shuts, vanishes and drops `invasionTokensMin`..`invasionTokensMax` tokens (none if the player went more than 28 blocks away). It must stay harmless: no damage, no effects, no blocks. The owner asked for "psycho sounds": with no sound files to hand, they are the vanilla witch played at pitch 0.5 (the big one's cackle) and about 1.8 to 2.0 (the minis' giggles), in the NEUTRAL sound category; if the owner sends real recordings, add them as sound events in the jar (players have it) and keep these as the fallback. `/psychotokens invade [player]` starts one. See it with `SHOT=invasion` on the picture client (fresh world first). `SHOT=timer` starts nothing by hand: put `{"invasionEveryMinutes": 0.2}` in `build/clientshot/config/psychotokens.json` and it photographs every two seconds while invasions come by themselves (checked once: two came, about 16 seconds apart); delete that file afterwards.
- Game tests share one `PsychoTokens.config()` and run side by side, so a test that needs particular numbers must pass them in (as `Invasions.start(player, stay, minis, tokens)` does) rather than set the shared settings and hope; and it must count only its own display entities (other tests' Psychos wander into range).
- A Psycho Summon (`Summons`) only ever moves a player who answered yes (chat buttons run `/psychotokens yes` / `no`).
- The beam over a dropped token is drawn by the player's game when it has the mod (`client/BeamRenderer`, a thin rainbow column in the beacon-beam render layer, styled after a MapleStory rare-drop beam at the owner's request). A game with the mod registers a receiver for `BeamPayload`, which is how the server knows not to send that player the fallback: a thin line of dust particles (`Beams.draw`). Use only dust in the fallback: the owner's pack draws end rod, wax and firework particles enormous, which buried the item. The beam must start above the token, never over it. Its core is drawn solid (the non-translucent beacon layer): shader packs discard see-through geometry that has only sky behind it, which made an all-translucent beam vanish under the owner's Solas Shader.
- Tokens and warps cannot be used as recipe ingredients (`NoCrafting` and the two mixins). A mixin that targets an overloaded method must name it with its full descriptor: by name alone it passes the game tests but only one overload is hooked in the released jar. Check `psychotokens-refmap.json` inside the jar after adding one.
- Token drops (`PsychoTokens.onDeath`): the kill is credited to the damage's attacker, else to the mob's "prime adversary" (the last player to hurt it, as vanilla does for XP); a monster is anything that is a `Monster`, in the monster spawn group, or a mob of a mod listed in the `alsoDropFrom` setting (default `tensura`); a tamed mob never counts. The owner's pack is built around Tensura: Reincarnated (Modrinth `tensura-reincarnated`, entity ids `tensura:...`), whose mobs extend `TameableEntity` and are spread over the monster, creature and misc spawn groups, which is why none dropped tokens before 1.5.4. The `bossMobs` setting names extra always-drop bosses by id. Running the real Tensura jar on the test server was refused when that was written, so that rule is tested with vanilla stand-ins only (it has since worked: see Tensura Skill Extras below for how). `/psychotokens debug` tells an operator why each nearby death did or did not drop; ask the owner to use it before guessing at a drop problem on their modded server.
- Bosses of Mass Destruction tied to Tensura (1.9.0, the owner's request; ids read from BOMD 1.10.2-1.21.1 and tensura-fabric 2.0.1.5, **neither mod has ever been run here**). Three parts. Drops: the four bosses are in `bossMobs` (configVersion 9). Rewards: Tensura reads `data/<any namespace>/entity_existence/*.json` (its own data registry; it ships such files for vanilla mobs under `data/minecraft`), so the jar carries one per boss in `data/psychotokens/entity_existence/` giving EP and a few skills, and Tensura's own rules then hand out EP on the kill. The field names were copied from Tensura's files; a server without Tensura ignores the folder. Scaling (`BossScaling`, `Tensura`): mobs named in `scaledBosses` are watched from when they load; once a second the strongest nearby player's EP (asked by reflection: `TensuraStorages.getExistenceFrom(LivingEntity).getEP()`, tested against `FakeTensuraStorages`) sets a health modifier (`psychotokens:boss_scaling`, saved with the mob) and a damage factor that `LivingEntityMixin` applies to hits whose attacker is that boss. It only grows while players are near and resets after 30 seconds alone. If Tensura renames those, EP reads as 0, nothing grows, and one warning is logged.
- The Nether overhaul (1.10.0, the owner's request). The owner was advised to add Eternal Nether (best fit: it adds mobs and structures to fight), Amplified Nether, Cinderscapes, Nether Depths Upgrade and YUNG's Better Nether Fortresses, and told to skip Incendium (alpha) and BetterNether (one old beta); **none of them has been run here, nor checked against each other or the pack**. The mod's part: `data/psychotokens/level_magicule/nether.json` (Tensura's own format, as its `hell.json`) thickens the Nether's magicules; `entity_existence/eternalnether_*.json` gives Eternal Nether's eight mobs EP modelled on Tensura's numbers for the vanilla mob each resembles (ids read from EternalNether v21.1.3); `dropChanceIn` (a map of dimension id to chance) doubles the token chance in the Nether; configVersion 10 adds `minecraft:wither` to `scaledBosses`. Nether Depths Upgrade's lava fish were left without EP on purpose.
- In game tests, only the test's own 8x8 area is reliably loaded. Anything that needs a ticking chunk (a portal head appearing) must be inside it, or the test passes or fails by where the grid happened to land.
- Settings live in `config/psychotokens.json`. A setting added by a newer version is written into an existing file on the next read (`Config.rewritten`), so the owner can see it; `configVersion` lets a new version change the shop in an existing file once (version 3, mod 1.2.2, cleared it down to the warp alone; version 4, mod 1.3.0, swapped the warp for Psycho Death and Psycho Home at 1 token each; version 5, mod 1.5.0, added Psycho Summon for 5 and Psycho Portal for 10; version 6, mod 1.6.0, added Ice and Fire's three dragons to `bossMobs` and its sea serpent, death worm and cockatrice to `alsoDropFrom`; version 7, mod 1.6.1, added its hydra and gorgon to `bossMobs`; version 9, mod 1.9.0, added Bosses of Mass Destruction's four bosses to `bossMobs`; all at the owner's request). The Ice and Fire ids were read from the IceAndFire Community Edition 2.0-beta.15 jar (mod id `iceandfire`); that mod has never been run here, so the drops are tested with vanilla stand-ins only. Its amphithere, hippogryph, hippocampus and pixie are left out on purpose (not hostile). Version 8 (mod 1.7.0) put the Psycho Death Note on sale for 3.

Build and test (from `psycho-tokens-mod/`):

```
gradle runGametest build --no-daemon -q
```

That starts a headless game-test server and runs `src/gametest` with a simulated player. Read `build/gametest-report.xml` for failure messages. A simulated player cannot be hurt and is not in the server's player list, so test rules through their events rather than through health.

To release a mod version: bump `mod_version` in `gradle.properties`, run `./release.sh` (builds, runs the game tests, puts the jar in `release/` and writes `release/latest.json`), update the README, commit and push to `main`. The jar and `latest.json` must land in the same push.

How it reaches everyone: the owner opens Share → Check for updates in the launcher, which lists the new Psycho Tokens next to Modrinth updates; Update swaps the jar in the pack (Undo works). Restarting the server from the Server tab copies it to the server; players get it on their next Play. The direct link still works for doing it by hand: `https://github.com/zykros/the-psychos-launcher/raw/main/psycho-tokens-mod/release/psychotokens-X.Y.Z.jar`. Launchers before 0.26.0 do not offer it.

Seeing it for real: a game client does run here, off-screen with software drawing. `src/clienttest` (not shipped) opens a world, drops a token and saves pictures:

```
mkdir -p build/clientshot/saves && cp -r build/gametest/world build/clientshot/saves/shot && rm -f build/clientshot/saves/shot/session.lock
printf 'onboardAccessibility:false\ntutorialStep:none\npauseOnLostFocus:false\nrenderDistance:8\nmaxFps:30\n' > build/clientshot/options.txt
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x800x24" gradle runClientShot --no-daemon -q
```

Pictures land in `build/clientshot/screenshots` (about two minutes). It also opens a Psycho Portal and photographs the giant head. Extend `Shot.java` to look at other things (menus, item pictures). Delete `build/clientshot/screenshots` before a run, or old pictures can be mistaken for new ones. To see it under shaders, add `-Pshaders` (adds Sodium and Iris to that run only), put a shader pack zip in `build/clientshot/shaderpacks/` and name it in `build/clientshot/config/iris.properties` (`shaderPack=<file name>` and `enableShaders=true`). The owner plays with Solas Shader (Modrinth `solas-shader`). Remove `iris.properties` again for plain pictures. Check any change to how the beam is drawn both ways. None of the owner's resource packs or other mods are in these runs, so their eyes are still needed for those.

Known rough edges the owner has been told about: piglins may pick up dropped tokens.

Warping to players was removed in 1.3.0 at the owner's request (it annoyed players); do not bring it back unasked. Death points are saved per player in the world's `data/psychotokens_deaths.dat` (`Deaths`).

## Psycho Tensura Nether Overhaul (the second mod)

`psycho-tensura-nether-overhaul/` (mod id `psycho_nether`, package `zavi.psychonether`), made in 1.0.0 at the owner's request as a mod of its own, separate from Psycho Tokens. See its README for what is in it. Same build, test, picture and release commands as Psycho Tokens, run from its folder.

- **Players must have it** (it adds entity types, blocks and items). That is the opposite of Psycho Tokens' rule, and the owner agreed to it.
- One class, `DemonEntity`, is every demon; `Rank` holds what differs (size, strength, EP, skills). The EP in `Rank` must match `data/psycho_nether/entity_existence/*.json`, which `tools/make_assets.py` writes. That script draws every picture and writes almost every data file (models, names, drops, biomes, structures, Tensura files): change it and run it, do not edit its output by hand.
- 1.1.0 (the owner's requests): art by Venice, voices and sounds by ElevenLabs, and the seven colour Primordials. Keys for `api.venice.ai` and `api.elevenlabs.io` are saved as network secrets on the `minecraft-launcher` environment (added to requests by the network; nothing to put in code). `tools/make_art.py` draws each demon front and back into `tools/art/` (kept in the repository at half size); `make_assets.py` cuts those up and wraps them onto the model at 4 pixels per model unit (`View`: it finds each drawing's own shoulders and hands, because the drawings are not built alike). `tools/make_sounds.py` makes 57 Japanese lines and 8 skill sounds; its table must match `Sounds.java` (a test checks every file exists). Both scripts only make what is missing, so re-running costs nothing. **Check new lines by transcribing them back** (ElevenLabs speech-to-text, as was done): the voice misreads some kanji, which is why skill names are in kana in the script. Only ElevenLabs' stock voices are used; never imitate a real actor's voice.
- The seven Primordials (`Rank.COLOURS`: Violet, Verdant, Azure, Amber, Pearl, Onyx, Crimson) are bosses between the Arch Demon and the lord. A Demon Core at the altar calls one at random; each drops a Primordial Sigil, which calls the lord (`Rank.PRIMORDIAL`, the Abyssal Primordial). A rank's skills are the letters in its `skills` string.
- 1.2.0 (the owner asked for \"less realistic, more anime\", custom blocks, a Nether texture pack and a Nether full of life): every demon front was redrawn in an anime style (`BODY` in `make_art.py`). **Venice ran out of credit mid-run** (HTTP 402): seven back views (greater demon, knight, arch, the lord, amber, pearl, crimson) are still the older, less anime drawings, and only `vanilla_netherrack` of the eight Hellscape textures exists. When the owner has topped up, delete those seven `tools/art/*_back.png` and run `make_art.py`, then `make_assets.py`. New blocks: abyss stone, bricks, tiles, demon lantern, and two plants (`HellPlant`: soulbloom, and emberthorn which burns non-demons). Hellscape is a built-in resource pack (`resourcepacks/hellscape`, registered in the client, on by default); whether it really switches itself on in a player's game was not confirmed in the picture run. An Arch Demon is a rare natural spawn in the three biomes; a mini boss or boss only stays for ever when it was placed on purpose (`rooted`, set in `initialize` for every spawn reason but natural).\n- 1.3.0 ("a Nether overhaul into a Tensura-anime slime demon lord kingdom"): the Infernal Capital (`Worldgen.Capital`: a 61-block walled town built in code, monster spawns switched off inside by the structure file's `spawn_overrides`), its citizens (`CitizenEntity`, a `MerchantEntity` with three trades who take Demon Horns), the Abyss Dragon (`DragonEntity`, a `FlyingEntity` moved by hand in `mobTick`: circle, dive, breathe; model in `client/DragonModel`, hide painted by `dragon_hide()` in `make_assets.py` because a drawing cannot be wrapped onto a shape that is not a person's) and its roost (`Worldgen.Roost`). The seven back views and the Hellscape textures cut short in 1.2.0 were finished once the owner topped Venice up. **A grown demon or dragon now takes proportionally less damage instead of gaining health**: the game caps max health at 1024, which had been silently cutting growth short. Psycho Tokens' `BossScaling` still raises max health and has the same cap; it has not been changed.
- 1.3.1: the owner wanted "full buildings like a well established village" instead of the market's open stalls. `Capital.house` now builds a real house (brick ground floor, timber posts, door, windows, a pitched stair roof, optionally a timber upper storey with a ladder) and `Capital.shop` a shop with a serving hatch; only the keep keeps the flat-roofed shell (`hall`).
- Ideas the owner raised that are **not built**: more of a living kingdom (guards, quests, several towns), more kinds of dragon.
- Looks, from pictures the owner sent: the lesser ranks (imp, shade, lesser, greater) are masked jesters with a ruff and a striped suit; the great demons (knight, arch) look human, with wild hair, a coat and a cape; the Primordial, "the demon lord of the Nether", has long blue hair over its eyes, a wide white grin and a fur collar, and no horns or wings. The owner asked for the anime's demon lords and Primordials, with its hero as the Nether's lord; what was made is a homage (the same archetypes, colours and feel) under our own names, and the owner was told so: the mod is published, and the characters are not ours. Keep it that way: **no character's name in the mod, the prompts or the voice lines**. One model (`client/DemonModel`) shows and hides parts by rank.
- Skills are plain code in `DemonEntity` (timers, particles, damage); Black Flame bolts are points moved by `Bolts`, not entities. Every skill must stay dodgeable and must never hurt another demon.
- Tensura is tied in by data (EP and skills per demon, magicules per biome, its entity tags) and by asking EP by reflection (`Tensura`, same names as Psycho Tokens uses). Demons grow from their own EP upwards (`DemonEntity.see`); do not also list them in Psycho Tokens' `scaledBosses`, or they would grow twice.
- The Demon Tower and Abyssal Sanctum are built block by block in code (`Worldgen.Tower`, `Worldgen.Sanctum`, one structure type `psycho_nether:coded`), so there are no structure files to edit. The test raises both with `/place` in the test server's real Nether and checks the stair, ladder, spawners, chests, altar and bosses.
- The three biomes are added with Fabric's `NetherBiomes`. A picture run found all three within a few hundred blocks of the Nether's origin. **Never run with Tensura, TerraBlender (which Tensura requires and which also places Nether biomes), Amplified Nether or any other mod**: whether the biomes still appear beside them is unknown, and the owner has been told.
- In a biome file, the game's features keep the order the game's own biomes list them in, and ours come after in the fixed order `ORDER` in `make_assets.py`; a different order in two biomes makes the game refuse to start a world.
- The launcher does not offer this mod's updates yet (`psychotokens.go` knows only Psycho Tokens); its `release/latest.json` is written ready for that. Until then the owner gets the jar by its link: `https://github.com/zykros/the-psychos-launcher/raw/main/psycho-tensura-nether-overhaul/release/psycho-tensura-nether-overhaul-X.Y.Z.jar`.

## Tensura Skill Extras (the add-on)

See `tensura-skill-extras-mod/README.md` for what it does and its settings. Two skills, both `INTRINSIC` and for slimes only: **Energy Regeneration** (a toggle: a percentage of maximum aura and magicules back every second) and **Aura Pressure** (held: an aura that grows and slows everything alive inside it to a stop, paid for in aura).

Unlike Psycho Tokens, **every player needs this jar**: Tensura's skill registry is synced to clients, and the aura's two pictures are real items of the mod.

- Written against Tensura 2.0.1.3 and ManasCore 4.0.0.2 (what Slimes Adventure 1.13.4 has). `build.gradle` downloads those jars from Modrinth into `libs/` (ignored by git) to compile against; nothing of theirs is shipped. The same jar's tests also pass with Tensura 2.0.1.5 swapped into the test server. Tensura's source is not public: to read it, decompile the jar (Vineflower from Maven Central does it).
- **Mojang's names, not Yarn's**, in this project: Yarn's names clash with some of Tensura's methods and Loom refuses to remap it.
- **The skills are registered from the `client` and `server` entrypoints (`LateStart`), never from `main`.** Tensura's `Skill` class reads its settings into a static field the moment it is first touched; touching it before Tensura's own start leaves that field null for good and breaks every Tensura skill. Mods start in no promised order (in a development run this mod starts first). `TensuraHook.init` also refuses to register if Tensura's settings are not loaded.
- Everything that names a Tensura class is in the `tensura` package and is only loaded when Tensura is installed. `Pressure` (the slowing: temporary speed, flying-speed and jump modifiers renewed each tick, dropped two ticks after they stop being renewed) and `AuraVisual` (two item displays, the flame with `billboard: vertical`, plus dust) are plain Minecraft and are tested without it.
- Slimes only (`SlimeOnly`): a race's skills are hardcoded inside each Tensura race class, so every 3 seconds each player is checked instead. A `SlimeRace` (all slime evolutions extend it) lacking a skill is given it the way `TensuraRace.learnIntrinsicSkills` does; anyone else holding one loses it.
- Numbers the owner chose (1.1.0, after trying 1.0.0): Aura Pressure grows over 30 seconds and stops things at 15 (10 and 8 were "too fast"), and its cost is a **plain number, not a percentage** (10 a second growing to 30); Energy Regeneration is **a percentage** (5% of maximum a second, added by `EnergyRegenerationSkill.second` from a once-a-second server tick, since Tensura only ticks a skill every 5 seconds). Do not turn either back. Two consequences the owner has been told: a plain cost means a slime with a lot of aura can hold the pressure almost for ever, and Energy Regeneration rests while its owner holds an Aura Pressure (my addition: otherwise 5% a second would repay the cost of anyone above 600 aura). Tensura's own aura regeneration is a flat 10 a second.
- `Config.configVersion` (2 since 1.1.0): a file without it is from 1.0.0 and has its pace settings dropped once so the new defaults apply. 1.0.0 put a modifier named `tensura_skill_extras:energy_regeneration` on Tensura's two regeneration-multiplier attributes; `second` removes any still on a player.
- The pictures are made by `tools/make_aura.py` (needs ffmpeg). Since 1.2.0 the flame is cut from `tools/aura-source.mp4`, made with Venice AI at the owner's request (the environment has saved keys for `api.venice.ai` and `api.elevenlabs.io`; send any placeholder in the header, the proxy puts the real key in): a still from `nano-banana-pro` on pure black, then `wan-3-0-image-to-video` (5 seconds, 480p, no audio, about $0.33) with that still as both `image_url` and `end_image_url`, which is what makes it loop. Black is turned into transparency by brightness; colours are kept at full brightness with strength in alpha only, or faint flames come out dark by day. `AuraVisual.FLAME_WIDTH / FLAME_HEIGHT` must match the ratio the script prints. Venice's API description is at `https://api.venice.ai/api/v1/swagger.yaml`; `/video/quote` prices a video before it is made.

Build and test (from `tensura-skill-extras-mod/`): `gradle runGametest build --no-daemon -q --max-workers=1`. Maven Central answers 429 through this environment's proxy when Gradle downloads many files at once: `--max-workers=1` and simply running it again get through.

**The real Tensura does run here**, on the game-test server and in the picture client. Put these in `build/gametest/mods` (and `build/clientshot/mods`): `libs/tensura.jar`, `libs/manascore.jar`, `libs/architectury.jar`, and from Modrinth GeckoLib, SmartBrainLib and TerraBlender for Fabric 1.21.1 (the pack's `modrinth.index.json` has the first two's addresses). Fabric Loader must be 0.17 or newer for GeckoLib (`loader_version` is the pack's 0.19.5). `TensuraTests` then run for real; without Tensura they pass having tested nothing, so **look for "are registered, for slimes only" in the log** before trusting them. A `FakePlayer` is not ticked, so the tests call the skill's `onHeld` themselves; the full path (slot, `startHoldSkill` as the key packet does, the server ticking it, aura draining and regenerating, release) is run by `SHOT=tensura` on the picture client, which logs a `[shot]` line a second. Pictures: as for Psycho Tokens (`runClientShot`, `-Pshaders` with Solas), with `Shot.java` here.

Not yet confirmed by the owner on their server: the skills in the real pack with its other Tensura add-ons, the skill screen and key binding by a real player's hand, a second player joining a server, and the look with their resource packs.

To release: bump `mod_version`, run `./release.sh`, update the README, commit and push to `main`. The launcher does not offer this mod's updates (it only knows Psycho Tokens): give the owner the direct link, `https://github.com/zykros/the-psychos-launcher/raw/main/tensura-skill-extras-mod/release/tensura-skill-extras-X.Y.Z.jar`.

## The cloud environment

Sessions for this repository should use the environment named **minecraft-launcher**. It allows the hosts the work needs: Modrinth, Fabric and Mojang download servers, and Discord. The mod build also needs the Gradle plugin portal and Maven Central, which the environment's package-manager access covers.

The owner's pack is "Slimes Adventure" 1.13.4 (Fabric 1.21.1, about 125 mods), with a few of their own additions such as Universal Graves and Controlling.
