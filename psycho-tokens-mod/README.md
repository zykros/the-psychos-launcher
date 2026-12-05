# Psycho Tokens

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server.

- **Psycho Tokens** are a rare drop: a hostile mob killed by a player has a small chance (2% by default) of dropping one. A kill counts as a player's if they struck the last blow or were the last player to hurt it (the same rule the game uses for experience). "Hostile mob" means the game's monsters, monsters other mods add, and every mob named in `alsoDropFrom` (all of Tensura to start with, whose mobs the game does not see as monsters, and Ice and Fire's sea serpent, death worm and cockatrice). A mob that belongs to somebody never drops one. Bosses (wither, ender dragon, warden, elder guardian, the ones named in `bossMobs`: Ice and Fire's fire, ice and lightning dragons, hydra and gorgon to start with) always drop several.
- **Using a token** (right-click with it in your hand) opens the **Psycho Shop**, a chest-style window. Click an item to buy it with tokens. Opening the shop does not use the token up.
- **A token on the ground gets a rainbow beam**: a thin, tall line of rainbow light with a soft glow, colours side by side and climbing, fading out at the top. It starts just above the token, so the token stays in view. There is also a glowing outline you can see through walls. It goes when the token is picked up. It shows under shader packs too (checked with Iris and Solas Shader, which the picture is from). ![the beam by day and by night, with Solas Shader](release/beam-preview.png)
- **Psycho Death** (1 token in the shop) warps you to any of your saved death points. Right-click it to see them, newest first, and click one to go. You land on safe ground beside the spot, facing it, not on top of it. If the server has Universal Graves, you land beside your actual grave (which is not always exactly where you died), and the list says "Your grave is still there" for deaths whose grave has not been collected. You cannot be hurt for 5 seconds after arriving, so you can collect your things safely. One is used up per trip. ![Psycho Death](release/death-preview.png)
- **Psycho Home** (1 token in the shop) warps you back to your home: your saved spawn, the bed you last slept in or your respawn anchor. Right-click it and you go at once. One is used up per trip. ![Psycho Home](release/home-preview.png)
- **Psycho Summon** (5 tokens) asks every other player online to join you. Right-click it and the request goes out at once; each player gets a message with **[YES]** and **[NO]** to click in chat (or `/psychotokens yes` and `/psychotokens no`) and 60 seconds to answer. Whoever says yes is brought to the spot where you used it and cannot be hurt for 5 seconds. Nobody is moved without saying yes. ![Psycho Summon](release/summon-preview.png)
- **Psycho Portal** (10 tokens) opens a portal between where you stand and your home (your saved spawn), as soon as you right-click it. A giant Psycho head appears at both ends, with a sign counting down. A moment later its mouth opens wide on a turning abyss. Anyone can walk into either mouth to come out at the other, as often as they like, for 5 minutes; then it closes. ![Psycho Portal](release/portal-preview.png) ![a portal by day, and at night with Solas Shader](release/portal-scene-preview.png)
- **Psycho Death Note** (3 tokens) is a joke on whoever buys it. It is a real book: right-click to open it and write. Its description promises what the one in the story does: write a name and that person dies. What happens instead, the moment anything is written in it and the book is closed, happens to the writer: thirty tiny Psychos swarm in and pin them to the spot, then a giant one swoops down, opens its mouth and eats them. Everyone is told in chat who wrote what. One time in ten (`deathNoteKillChance`), if the name written is that of a player who is online, the note does what it says instead: the Psychos come for that player, and the writer is left alone. The writer dies a normal death (their things go to their grave, and a death point is saved, so a Psycho Death gets them back). ![the note](release/death-note-preview.png) ![what happens](release/death-note-scene-preview.png)
- **Psycho invasions** happen by themselves, to each player about every half hour (at a random time: anything from 15 to 45 minutes). A big Psycho head pops up in front of the player with a deep cackle and opens its mouth; ten little Psychos hop out giggling, wander about around the player for 3 to 10 seconds, then hop back in. The head shuts and vanishes, leaving 1 to 5 Psycho Tokens where it stood. Nothing is hurt or changed, and a player who walks away gets no tokens. Operators can start one with `/psychotokens invade`. ![an invasion](release/invasion-preview.png)
- **Bosses of Mass Destruction, tied to Tensura** (1.9.0). If the pack has both mods, the four bosses (Lich, Obsidilith, Gauntlet, Void Blossom) join Tensura's world in three ways. Each always drops Psycho Tokens, like the wither. Each has Tensura existence points (EP) and a few Tensura skills, so killing one gives EP by Tensura's own rules, exactly as killing one of Tensura's monsters does: Lich 40,000, Void Blossom 50,000, Gauntlet 80,000, Obsidilith 100,000 (for comparison, Tensura rates the ender dragon at 25,000 and its Orc Disaster at about 250,000). And each grows with whoever fights it: once a second the boss looks at the players within 48 blocks, takes the strongest one's EP, and for every doubling of it past 10,000 gains half its health again and hits a quarter harder, up to 8 times. So a player with 40,000 EP meets a boss with twice the health; with 1,000,000 EP, about 4.3 times the health and 2.7 times the damage. A message in chat says when it grows. It never shrinks while anybody is still there; after half a minute with nobody near it is its ordinary self again. Without Tensura on the server none of this does anything.
- **The Nether, tied to Tensura** (1.10.0). With Tensura on the server, the Nether is thick with magicules (30,000 more in every chunk, coming back one and a half times as fast; Tensura's own Labyrinth has 29,500 more and its Hell 100,000). The mobs of the Eternal Nether mod, if the pack has it, have Tensura EP and skills like the game's own Nether mobs do: Wex 2,500, Warped Enderman up to 3,800, Wraither 5,000, Corpor 5,500, Piglin Hunter 5,200, Wither Skeleton Knight 6,000 (Tensura rates a plain wither skeleton at 3,100). The wither grows with the EP of whoever fights it, like the Bosses of Mass Destruction. And a monster killed in the Nether has twice the usual chance of dropping a token (4%).
- **Psycho Pets**: a hundred tiny hand-drawn creatures to collect from a gacha, one of them the flat cat. ![the hundred pets](release/pets-preview.png)
  - **The gacha.** A Psycho Pet Capsule costs 5 tokens in the shop (ten for 50). Right-click one, or run `/psychotokens pets`, to open the pet screen: one pull is 5 tokens or a capsule, ten pulls are 50 and always include a Rare or better. The capsule shakes, bursts, and each pet arrives on a card. Fifty pets are Common, thirty Rare, fifteen Epic, four Legendary and one, the flat cat Petanko, Mythic. ![the pet screen](release/pet-gacha-preview.png)
  - **The pet grave** (1.12.0). Dying costs you your pet storage until you fetch it. When you die, your pet stays behind, asleep, beside your grave (Universal Graves' grave if the server has that mod, else the place you died), with a small sign saying whose it is. From that moment the pet storage is locked: it cannot be opened, no pet follows you, nothing is fetched, and you cannot pick another pet. Go back (a Psycho Death lands you right there) and click your pet: it wakes, follows you again and the storage opens. Nothing is ever taken out of the storage for this, nothing drops and nothing despawns; it survives restarts; nobody else can take your pet or open your storage. If you die again first, the pet stays at the first grave. If the place cannot be reached (the void, deep lava), only an operator can bring it back, with `/psychotokens pets recall <player>`. Pulling the gacha still works while it waits. Chat tells you where the pet is when you die, when you respawn and when you join. ![a pet waiting at its owner's grave](release/pet-grave-preview.png)
  - **One pet at a time.** Pick it on the screen's Collection page. It is about half a block tall, keeps at your side, potters about, gets the zoomies, and dozes off if you stand still long enough. Each kind moves its own way (hopping, waddling, rolling, floating, wriggling; the flat cat ripples like a sheet).
  - **It cannot be hurt** and gets in nothing's way: it is a picture in the world, not a mob.
  - **It fetches.** Things lying within a few blocks of you are carried into the pet storage (not what you have only just thrown down). Turn this off with the Fetch button.
  - **It warns you.** When a monster comes near it jumps, calls out and tells you what it has seen.
  - **Pet storage.** All your pets share one storage, opened by right-clicking your pet (sneak and right-click for the pet screen). It starts at 9 slots. Pulling a pet you already have grows it by 9 slots a level, each level needing more than the last (1, then 2, then 3 duplicates...; rarer pets count for more), up to 270 slots.
  - Left-click a pet, yours or anyone's, to pat it.
- It runs entirely on the server. Players do not need the mod installed: the token is an ordinary item with a name, a glow and a hidden mark, and the shop is a standard chest window. The beam is the one thing that looks better with the mod: a player's game that has it draws the smooth beam in the picture, and anyone without it is sent a thin line of coloured dust instead.
- Players who do have the mod (The Psychos launcher's sync gives it to everyone) see the token with its own picture, the Psychos face: ![the token](release/token-preview.png). Without the mod it looks like a glowing gold nugget and works the same.

The ready-made file is in [`release/`](release/). Put it in the pack's `mods` folder and restart the server. It needs Fabric API, which the pack already has.

**Updating:** in The Psychos launcher (0.26.0 or newer), Share → Check for updates lists a new Psycho Tokens version alongside the Modrinth updates. Press Update, then restart the server from the Server tab; players get the new version the next time they press Play.

## Settings

`config/psychotokens.json` in the server folder is created the first time the server starts with the mod. Edit it and run `/psychotokens reload` (or restart the server). When a new version of the mod adds a setting, it is written into your file with its usual value the next time the file is read; nothing you set is changed.

| Setting | Meaning |
| --- | --- |
| `dropChance` | Chance from 0 to 1 that a monster killed by a player drops a token. `0.02` is 2%. |
| `dropChanceIn` | A different chance in particular dimensions, by id. Starts as `"minecraft:the_nether": 0.04`, twice the usual. Remove the line to give the Nether the usual chance. |
| `bossTokens` | Tokens a boss drops, every time. |
| `alsoDropFrom` | Mobs that count as monsters although the game does not file them that way: a whole mod (`"tensura"`) or one kind (`"tensura:goblin"`). Starts as Tensura plus Ice and Fire's sea serpent, death worm and cockatrice (its other monsters already count). |
| `bossMobs` | Extra bosses by kind, such as `"tensura:orc_disaster"`: each always drops `bossTokens`. Starts as Ice and Fire's three dragons (`iceandfire:fire_dragon`, `ice_dragon`, `lightning_dragon`), `iceandfire:hydra` and `iceandfire:gorgon`, and the four bosses of Bosses of Mass Destruction; a tamed dragon never counts. |
| `scaledBosses` | Bosses that grow with the Tensura power of the players fighting them: a whole mod (`"bosses_of_mass_destruction"`) or one kind (`"minecraft:wither"`); it starts as those two. Empty (`[]`) turns the growing off. |
| `bossScalingStartEP` | A player at or under this EP meets those bosses as they ordinarily are. `10000` to start with. |
| `bossScalingHealth`, `bossScalingDamage` | What a boss gains for every doubling of EP past that: `0.5` is half its health again, `0.25` a quarter more damage. |
| `bossScalingMost` | The most times its ordinary health or damage a boss can reach. `8` to start with. |
| `deathNoteKillChance` | Chance from 0 to 1 that a Psycho Death Note really works on the player named (who must be online) instead of eating the writer. `0.1` is one in ten; `0` is never. |
| `invasionEveryMinutes` | About how many minutes pass between a player's Psycho invasions (each gap is from half to one and a half times this). `30` to start with; `0` turns them off. |
| `invasionMinis` | How many little Psychos come, 1 to 24. `10` to start with. |
| `invasionTokensMin`, `invasionTokensMax` | The tokens left behind are a random number between these. `1` and `5` to start with; both `0` for none. |
| `gachaPrice` | What one pull of the pet gacha costs in tokens (`5`). |
| `petChanceRare`, `petChanceEpic`, `petChanceLegendary`, `petChanceMythic` | The chance of each kind of pet from a pull (`0.23`, `0.06`, `0.009`, `0.001`); the rest is Common. |
| `petsFetchItems`, `petsWarnOfMonsters` | Whether pets fetch things lying about, and call out about monsters (both `true`). |
| `petGraves` | Whether a player's pet stays behind at their grave when they die, with the pet storage locked until they go back and click it (`true`). Set it to `false` and pet storage is safe from dying again. |
| `announceDrops` | Tell the player in chat when a token drops for them. |
| `deathPointsKept` | How many death points are saved for each player, 1 to 9 (5 to start with). |
| `shopTitle` | The title of the shop window. |
| `shop` | What is for sale, in order: `item` (an item id from the game or any mod, such as `minecraft:diamond`, or `psychotokens:psycho_death`, `psycho_home`, `psycho_summon`, `psycho_portal`, `psycho_death_note` and `psycho_pet_capsule` for the mod's own items), `count` (how many you get) and `price` (in tokens). Up to 45 offers; an item the server does not have is skipped. |

## Commands

| Command | Who | What |
| --- | --- | --- |
| `/psychotokens balance` | everyone | How many tokens you are carrying |
| `/psychotokens shop` | anyone holding a token (operators always) | Opens the shop |
| `/psychotokens give <player> <amount>` | operators | Gives tokens |
| `/psychotokens givedeath <player> <amount>` | operators | Gives Psycho Death |
| `/psychotokens givehome <player> <amount>` | operators | Gives Psycho Home |
| `/psychotokens givesummon <player> <amount>` | operators | Gives Psycho Summon |
| `/psychotokens giveportal <player> <amount>` | operators | Gives Psycho Portal |
| `/psychotokens givenote <player> <amount>` | operators | Gives Psycho Death Notes (blank ones) |
| `/psychotokens yes`, `/psychotokens no` | everyone | Answers a summon |
| `/psychotokens reload` | operators | Re-reads the settings file |
| `/psychotokens pets` | everyone | Opens the pet screen (gacha and collection). Without the mod installed: `pets pull`, `pets pull ten`, `pets choose <pet>`, `pets away`, `pets storage` do the same by hand |
| `/psychotokens givecapsule <player> <amount>` | operators | Gives Psycho Pet Capsules |
| `/psychotokens pets recall <player>` | operators | Brings a player's pet back from their grave and unlocks their pet storage, for when the place cannot be reached |
| `/psychotokens invade [player]` | operators | Starts a Psycho invasion now, for you or the player named |
| `/psychotokens debug` | operators | Turns on a line in your chat for every mob that dies near you, saying why it did or did not drop a token. Run it again to turn it off. |

## Good to know

- Psycho Home, Psycho Summon and Psycho Portal have nothing to choose, so a right-click uses them straight away, with no window. Only Psycho Death opens one, to pick the death point. After using one there is a wait of a second or two before another can be used, so holding the button down does not burn through a stack.
- A death point is saved each time you die, in whichever dimension, and kept through restarts. If you last died before version 1.3.0, the one place the game itself remembers is offered.
- Psycho Home only works while your bed or respawn anchor is still there and not blocked. If it is not, nothing happens and the warp is kept. It does not use up a respawn anchor's charge.
- A Psycho Portal needs a home to lead to, and you cannot open one while standing at home or while you already have one open; in each case nothing is used up. It does not outlast a server restart. The heads are not blocks, so nothing in the world is changed.
- Updating to 1.5.0 puts Psycho Summon (5 tokens) and Psycho Portal (10) in the shop, once, after the warps already there. Your own prices and offers are left alone.
- There is no warping to other players any more (removed in 1.3.0). A Psycho Warp bought before 1.3.0 still works, as a Psycho Death.
- Updating to 1.3.0 puts Psycho Death and Psycho Home in the shop for 1 token each, once, in place of the Psycho Warp. Offers you add to the settings file yourself are left alone.

- Updating to 1.9.0 adds the four bosses of Bosses of Mass Destruction to `bossMobs`, once. The EP and skills those bosses have are in files inside the mod, not in the settings; ask for different numbers and a new version will carry them.
- Updating to 1.10.0 adds the wither to `scaledBosses`, once. Take it off the list if you want the wither left as it is.
- A grown boss's extra damage covers what the game says the boss itself did: its blows, its projectiles and its explosions. The odd attack that names no attacker hits as it always did.

- Tokens are carried, not banked: they sit in your inventory and drop on death like any other item.
- A token is a gold nugget underneath and the warps are echo shards, but neither can be crafted away: no recipe works while one of them is among the ingredients (so nine tokens do not make a gold ingot, and warps do not make a recovery compass). Plain nuggets and shards craft as usual.
- The picture is attached to the gold nugget's model, so a resource pack that replaces that model would put the nugget look back on the token.
- Anyone who can use `/give` with item data could make tokens; that is operators only.

## Building and testing

`gradle build` makes the jar in `build/libs`. `python3 tools/make_pets.py` has Venice draw the pets (the list is `tools/pets_roster.py`) and builds their pictures, models and `pets.json`; `python3 tools/make_sounds.py` has ElevenLabs make the sounds. `python3 tools/make_portal_head.py` redraws the portal head's animated picture. `./release.sh` builds and tests it, then puts it in `release/` along with `latest.json`, which the launcher reads to offer the update. `xvfb-run -a gradle runClientShot` starts a real game off-screen and saves pictures of the beam in `build/clientshot/screenshots` (see `src/clienttest`; it needs a world copied to `build/clientshot/saves/shot` first). `gradle runGametest` starts a headless test server and runs the tests in `src/gametest`: a simulated player earning tokens from kills, buying from the shop, and trying every kind of click to take items without paying or to push items into the shop.
