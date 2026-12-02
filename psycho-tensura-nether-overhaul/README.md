# Psycho Tensura Nether Overhaul

A Fabric mod for Minecraft 1.21.1, made for The Psychos server. It turns the Nether into a land of demons for a pack built around Tensura: Reincarnated. The designs are our own, in the spirit of the story the pack is built on, not copies of its characters.

**Players need this mod installed too** (unlike Psycho Tokens): a game cannot draw a mob it has never heard of. It needs Fabric API. Tensura is not required; without it the demons still work, they just have no EP.

![the demons](release/demons-preview.png)

## The demons

From weakest to strongest (left to right in the picture). The lesser ranks are masked jesters; the great demons look human.

| Demon | Kind | Health | Tensura EP | Skills |
| --- | --- | --- | --- | --- |
| Imp | mini mob | 10 | 1,500 | Black Flame |
| Shade | mob | 24 | 4,000 | Shadow Motion |
| Lesser Demon | mob | 40 | 9,000 | Black Flame |
| Greater Demon | mob | 90 | 60,000 | Black Flame, Black Lightning, Shadow Motion |
| Abyss Knight | mini boss | 220 | 150,000 | Gravity slam, crushing aura |
| Arch Demon | mini boss | 300 | 250,000 | Black Flame volleys, Black Lightning, Shadow Motion, summons imps, crushing aura, heals |
| Abyssal Primordial | boss | 800 | 1,500,000 | Everything above, plus the Abyss Cannon and Hellfire; three stages |

![the great demons at night](release/great-demons-preview.png)

The skills are this mod's own, and each can be dodged:

- **Black Flame**: a bolt of dark fire that burns and withers. It passes through other demons.
- **Black Lightning**: the ground is ringed for a second, then struck. Step off the ring.
- **Shadow Motion**: the demon vanishes and reappears behind you.
- **Gravity slam**: it leaps, and everything within 6 blocks of where it lands is thrown into the air.
- **Summon**: lesser demons answer (never more than about ten around).
- **Abyss Cannon** (Primordial): a line of light shows where it is aiming for a second and a half, then it fires down the line. Get out of the line.
- **Hellfire** (Primordial, last stage): a ring of fire runs out along the ground. Jump it. ![Hellfire](release/hellfire-preview.png)
- **Crushing aura** (mini bosses and the boss): see below.

The Primordial stops holding back at two thirds and at one third of its health: it cannot be hurt for two seconds, throws everyone back and calls more demons.

## Tied to Tensura

- **EP and skills**: every demon has Tensura existence points and Tensura skills (Black Flame, Black Lightning, Shadow Motion, Haki and so on), in Tensura's own files, so Tensura gives EP for killing one by its own rules, exactly as for its own monsters.
- **Demons grow with you**: once a second each demon looks at the players within 48 blocks. If the strongest has more EP than the demon, then for every doubling past the demon's own EP it gains half its health again and hits a quarter harder, up to 8 times. It never shrinks mid-fight, and is itself again after half a minute alone.
- **Crushing aura**: a mini boss or boss weighs on players within 18 blocks who are far weaker than it. Under a tenth of its EP: darkness, slowness and weakness. Under half: slowed and weakened. Stronger than that: nothing. (Without Tensura: slowness only.)
- **Magicules**: the three new biomes are thick with them (Aura Hollows most of all).
- The demons are in Tensura's `daemons` and `monster` groups, and the bosses in its groups that refuse fear, charm, mind control and possession.

## The land

Three new Nether biomes:

- **Abyssal Wastes**: black rock, spires burning at the tip, ash, a blood-dark haze. ![Abyssal Wastes](release/abyssal-wastes-preview.png)
- **Aura Hollows**: caverns lit violet by aura crystals, the air full of drifting motes. ![Aura Hollows](release/aura-hollows-preview.png)
- **Boneyard of the Fallen**: soul soil and the rib cages of giants. ![Boneyard](release/boneyard-preview.png)

A few demons and the odd aura crystal also turn up in every other Nether biome.

Two buildings, found all over the Nether (`/locate structure psycho_nether:demon_tower` and `psycho_nether:abyssal_sanctum`):

- **Demon Tower**: a round keep of black brick, five floors joined by a winding stair, spawners and chests on the way up, and an **Arch Demon** on the roof. It drops a **Demon Core**. ![a Demon Tower](release/tower-preview.png)
- **Abyssal Sanctum**: nine halls buried under the Nether's floor, reached down a ladder from a small gate. Demon nests, a hall of lava, a library, a vault, and in the middle the **Demon Altar**, guarded by an **Abyss Knight**. ![the altar hall](release/sanctum-preview.png)

The quest: climb a tower, kill the Arch Demon, take its Demon Core down into a sanctum, and right-click the altar with it. The Abyssal Primordial answers.

## Items

| Item | From | What |
| --- | --- | --- |
| Demon Horn | most demons | Eat it for 30 seconds of Strength |
| Demon Core | Arch Demon (always), rare in chests | Offered at a Demon Altar, calls the Primordial |
| Primordial Heart | the Primordial | Eat it for 10 minutes of Strength II, Resistance II and fire resistance, and 2 minutes of Regeneration II |
| Abyssal Blade | the Primordial | A netherite-strength sword whose every blow carries Black Flame (fire and wither) |
| Aura Crystal | the biomes, chests | A glowing block |

Each demon also has a spawn egg, in the creative tab "Psycho Nether".

## Settings

`config/psycho_nether.json` in the server folder:

| Setting | Meaning |
| --- | --- |
| `growWithPower` | Whether demons grow with players' EP. |
| `healthPerDoubling`, `damagePerDoubling` | What a demon gains for every doubling of EP past its own. `0.5` and `0.25` to start with. |
| `most` | The most times its ordinary health or damage a demon can reach. `8` to start with. |
| `fearAura` | Whether mini bosses and the boss weigh on weaker players. |

## Good to know

- New biomes and buildings only appear in parts of the Nether nobody has visited yet.
- Psycho Tokens: the demons count as monsters, so they drop tokens at the usual chance. To make the bosses always drop, add `psycho_nether:arch_demon`, `psycho_nether:abyss_knight` and `psycho_nether:abyssal_primordial` to `bossMobs` in Psycho Tokens' settings.
- Not tested with Tensura itself, with TerraBlender (which Tensura brings and which also places biomes), or with other Nether mods. If the three biomes do not appear in your pack, the demons, towers and sanctums still do.

## Building and testing

`python3 tools/make_assets.py` redraws every picture and rewrites the data files. `gradle runGametest build` runs the tests on a headless server (every demon, every skill, the altar, growing with EP, and both buildings raised in a real Nether). `./release.sh` builds, tests and puts the jar in `release/`. `xvfb-run -a gradle runClientShot` starts a real game off-screen and saves pictures of the demons (`SHOT=land` for the biomes and buildings); it needs a world copied to `build/clientshot/saves/shot` first.
