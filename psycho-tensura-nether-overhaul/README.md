# Psycho Tensura Nether Overhaul

A Fabric mod for Minecraft 1.21.1, made for The Psychos server. It turns the Nether into a land of demons for a pack built around Tensura: Reincarnated. The designs are our own, in the spirit of the story the pack is built on: masked jesters for the lesser demons, human-looking demon lords for the great ones, seven Primordials named for their colours, and a slime-born lord with long blue hair over them all. None is a named character from it.

**Players need this mod installed too** (unlike Psycho Tokens): a game cannot draw a mob it has never heard of. It needs Fabric API. Tensura is not required; without it the demons still work, they just have no EP.

![the demons](release/demons-preview.png)

## The Infernal Capital (1.3.0)

The Nether has a kingdom in it: a walled town of the monsters who chose trade over war, built in a great hall cut out of the rock. Four lamp-lit streets meet at a fountain of lava. There is a smithy with an open forge, a two-storey alchemist's, a row of three shops with serving hatches and awnings, houses (some of two storeys), a garden of soulbloom, and a keep with a throne that stands empty. Every building is a proper one, and since 1.7.0 in the style of the story's monster capital: a stone footing, walls of white plaster in a dark timber frame, real doors and windows, and a pitched roof lacquered red or teal. **No monster spawns inside its walls.** Find one with `/locate structure psycho_nether:infernal_capital` (they are rare).

![the Infernal Capital](release/capital-preview.png)

Eight **citizens** live there: an ogre smith, goblin merchants and lizardman alchemists. They fight nobody and the demons leave them be. Right-click one to trade; they take **Demon Horns** as money (a merchant will also sell you horns for gold), and their shelves refill once a game day:

Since 1.5.0 the shops deal in **Tensura's own goods** (prices in Demon Horns):

| Citizen | Sells |
| --- | --- |
| Smith | Low Magisteel 4, High Magisteel 10, Mithril 16, Pure Magisteel 22, Adamantite 30, Hihi'Irokane 48 (an ingot each), a Demon Core 32; Abyss Bricks for gold |
| Merchant | Low, Medium and High Quality Magic Crystals 3 / 8 / 20, Cooked Spear Toro Meat, Magic Stones; Demon Lanterns and Soulbloom for gold; a horn for 3 gold |
| Alchemist | Low Potion 3, High Potion 8, Full Potion 20, Low Arcane Potion 4, High Arcane Potion 10, Aura Crystals, a Totem of Undying 20 |

On a server without Tensura each of those shelves holds an ordinary thing instead (iron, diamonds, the game's own potions and so on).

### Guards (1.4.0)

Eight **Capital Guards** (armoured hobgoblins) stand watch: two at each of the three gates and two at the keep's door. They leave players alone, fight any demon or other monster that comes near, keep to their posts and slowly mend. Strike one and it will strike back. They are tough (100 health, heavy armour) but not unbeatable: a Greater Demon or worse can bring one down.

### The quest board (1.4.0)

By the fountain stands a **Quest Board**. Right-click it to take a bounty; hunt what it names (your count shows above the hotbar); right-click any quest board again to be paid. The bounties run in order, and each player has their own place in the list, kept with the world:

| # | Bounty | Task | Reward (with Tensura) |
| --- | --- | --- | --- |
| 1 | Pest Control | Cull 10 Imps | 8 Demon Horns, 4 Low Potions |
| 2 | Things in the Dark | Banish 6 Shades | 12 horns, 4 Low Quality Magic Crystals |
| 3 | The Jesters' Court | Slay 10 Lesser Demons | 16 horns, 6 Low Magisteel, 2 High Potions |
| 4 | Big Game | Slay 5 Greater Demons | 20 horns, 4 High Magisteel, 2 Medium Quality Magic Crystals |
| 5 | The Tower's Master | Slay an Arch Demon | a Demon Core, 4 Mithril, a Daemon Essence |
| 6 | The Altar's Keeper | Slay an Abyss Knight | a Totem of Undying, 3 Pure Magisteel, a Full Potion |
| 7 | A Colour Falls | Defeat any Primordial | 4 Adamantite, 2 High Quality Magic Crystals, 2 Daemon Essence |
| 8 | The Lord of the Nether | Defeat the Abyssal Primordial | 4 Hihi'Irokane, 3 Full Potions, 4 Daemon Essence |
| 9 | Dragonslayer | Slay the Abyss Dragon | 8 Hihi'Irokane, 2 Dragon Essence, 64 horns |
| 10 | The Long Hunt | Slay 8 Greater Demons | 24 horns, 2 High Magisteel, 2 High Potions; can be taken again and again |

Without Tensura the rewards are ordinary ones (gold, diamonds, netherite, nether stars). The kills themselves also give Tensura EP by Tensura's own rules, as every demon has EP.

Each also pays experience, more the further down the list. A kill counts for whoever struck the last blow or last hurt the demon. Only a kill made after the bounty was taken counts.

## The Abyss Dragon (1.3.0)

The strongest thing in the Nether, stronger than its lord: 1,000 health and 3,000,000 Tensura EP. It circles over its **Dragon's Roost** (a pillar of black rock with a nest of gold, two treasure chests and a dragon egg on top; `/locate structure psycho_nether:dragon_roost`). When a player comes within about 56 blocks it dives on them, or hangs in the air and breathes a stream of Black Flame. It speaks, and it grows with your EP like the demons. Left alone it heals. It drops Primordial Sigils, nether stars, netherite, Demon Cores and diamond blocks.

![the Abyss Dragon over its roost](release/dragon-preview.png)

## The beasts (1.15.0)

Three new creatures, each made after a picture the owner sent. ![the Calamity Dragon standing, roaring, flying and breathing; Hellfangs; Sky Reavers](release/beasts.png)

### Their looks and movement (1.16.0)

Since 1.16.0 the three beasts are painted from drawings instead of patterns made in code. For each one, Venice drew its hide as a seamless skin, its head square-on from the side and from the front, and a whole wing from above; the mod fits those onto the model: the hide over every part, the two head drawings onto the boxes of the head, and the wing drawing onto the wing, whose outline is now the drawing's own ragged outline instead of a rectangle. What glows in the dark (the dragon's cracks and eyes, the wolf's eyes, the reaver's eyes and trails) is picked out of the same drawings.

They are still built of boxes, as everything in the game is, but of more of them, and they move more:

- **Calamity Dragon**: four horns, brow ridges, a crest, cheek frills that flare as its jaws open, fangs that lock together, plated shoulders, haunches, clawed feet, wing claws, spines down its neck and a blade on its tail. It breathes, its mane and spines bristle when it is angry, its tail ripples, it leans into its turns in the air, its wing tips trail and fold on the upstroke. Its bite now draws back, lunges and snaps shut; its tail winds up and whips across; it sinks on its legs as it lands and pushes off as it rises; it throws its head about as it roars.
- **Hellfang** (reshaped in 1.16.1, because 1.16.0's looked more like a sheep than a wolf: its mane was one great white block, its legs were stubs and its tail stood straight up): a deep chest and a tucked waist, long legs that bend at the knee and the hock, a neck that carries its head up and forward, a collar of white mane lying back in locks that lift as its hackles rise, a ruff under its chest, cheek fur, ears that turn and flatten, a longer curved horn, claws, and a tail in two lengths that hangs when it is calm and streams out when it runs. It trots, and at speed gallops with its whole back. Its crouch sinks down with the tail lashing, its leap stretches out and gathers in, it sits back to howl, and it paws the ground before it throws its horn up.
- **Sky Reaver**: a body in two lengths that swims through the air, fins under its chest, a second back fin, a shark's upright tail fin, wing claws, and two trails of light streaming back from its eyes. It beats for a while and then glides, banks into its turns, noses up and down as it climbs and falls, and snaps its head forward with each bolt it spits.

No ready-made 3D model was used: an image maker cannot make one, so the shapes are still made by hand in the mod. Seen in the picture client (the picture above). Not seen: any of it in motion (the pictures are stills), with shaders, or beside the pack's other mods.

### The Calamity Dragon

A black dragon the size of a house, veined with blue light, with a white mane and pale blue wings. It sleeps in its **lair**: a wide bowl of black rock under a dome of open air, burning blue in places, ringed by eight claws of obsidian, with three treasure chests. Lairs are the rarest thing in the mod (about one every 1,100 blocks; `/locate structure psycho_nether:calamity_lair`).

It is the strongest thing in the mod by a long way:

| | Health | Damage |
| --- | --- | --- |
| The End's dragon | 200 | 10 |
| Abyss Dragon | 1,000 | 24 |
| **Calamity Dragon** | 1,024, and every blow against it counts for half (a quarter beside Tensura): about 2,000 to 4,000 | 40, and more for its big attacks |

No single blow, however strong, takes more than 6% of its health, so nothing kills it in one hit. Like the demons it also grows with the Tensura power of whoever fights it, cannot be poisoned, withered, slowed or weakened, and mends when left alone.

It fights on the ground and in the air by turns, and each attack shows itself before it lands:

- **Roar**: when it wakes, and again at two thirds and one third of its health. Everyone near is slowed and weakened for five seconds and those close are thrown back. After each it comes on harder; in the last third it is faster and hits a quarter harder.
- **Bite**: a lunge at whatever is in front of its jaws.
- **Tail sweep**: a blue ring on the ground shows its reach, then the tail goes all the way round. Jump and it passes under you.
- **Wing gale**: it beats its wings and drives everyone in front of it back, then breathes after them.
- **Blue flame**: a stream of blue fire, from the air or the ground. Where it lands the ground burns blue for a few seconds (light and heat only: no blocks are set alight).
- **Crash**: a wide blue circle appears on the ground, and nearly two seconds later the dragon drops onto it. It lands there and fights on foot.
- **Starfall**: blue fire falls like stars; each marks where it will land a second and a half before.
- **Beam** (once it is below two thirds health): a thin line shows where it is aiming while it gathers, the line holds still for half a second, then the beam fires and swings slowly after you. It cannot turn as fast as you can run.

It turns slowly on the ground, so it can be got behind (where the tail is). It passes through rock as it flies, because the Nether is too cramped for something this size to fly otherwise, and it breaks no blocks. It drops Primordial Sigils, Nether Stars, netherite, demonite, Demon Cores, diamond blocks and horns.

### The Hellfang

A great horned wolf, slate blue with a white mane and bound forelegs, that hunts in packs of two to four all over the Nether. 60 health; its bite slows you.

- **Pounce**: it drops onto its forelegs for a moment, then leaps. Being hit knocks you back and slows you badly.
- **Shadow step**: it sinks into smoke and comes out behind you.
- **Thunder horn**: its horn crackles, a ring marks where you were standing, and lightning falls there. Keep moving.
- **Howl**: every Hellfang near is faster and stronger for ten seconds and goes for the same prey.

### The Sky Reaver

A winged beast as big as a Wither, with a shark's jaws and white burning eyes, gliding through the Nether's open caverns. They are common: more so than ghasts. 120 health.

- **Volley**: three bolts of blue flame, one after another.
- **Swoop**: it draws back with a scream, then goes straight through where you stood, rolling over as it does.
- **Screech**: a ring of force round it that hurts, slows and throws back whoever is close.

None of the three harms a demon, and the demons do not harm them.

## The Inferno Tyrant (1.17.0)

A lord of flame **seven blocks tall**: bronze skin, a golden mask-crown with a violet gem, two long black horns, a mane of living fire that flickers (and flares up when it is angry), a long tail. 600 health, heavy armour, cannot be knocked back or burnt. It is a rare meeting anywhere in the Nether, has a boss bar, and has a spawn egg.

It walks you down and punches (its fists set you alight), and between blows:

- **Flame Pillar**: three rings of sparks appear under you one after another; each bursts into a pillar of fire most of a second later and leaves the ground burning. Keep moving.
- **Fire Wave**: it draws back, then a wall of fire five blocks wide runs along the ground the way it faced. Step aside.
- **Meteor Rain**: it lifts its arms and burning stones fall, each on a ring shown first.
- **Inferno**: it curls up gathering fire for over a second (a ring shows how far it will reach), then a ring of flame runs out along the ground to 13 blocks. Jump it, or be out of reach.
- **Blazing Charge**: it shows a line of fire, then charges along it, leaving the ground burning.
- **Rage**: once, at half health, it roars (which throws you back but does not hurt), and from then on attacks nearly twice as often.

Its fire is light and damage only: it never sets a block alight. It speaks five lines in Japanese. It drops a Demon Core or two, Demon Horns, blaze rods, magma cream, netherite scrap and a little demonite.

**Tensura**: it has 1,500,000 EP for Tensura to pay out on the kill, and it grows with the strongest player within 64 blocks, like the demons (taking less damage and hitting harder).

## The Moonmask Jester (1.18.0)

A roaming **mini boss**: a lean demon over three blocks tall in black spiked armour, behind a white smiling mask with a crescent moon on its brow, with **six more arms on its back**. It turns up now and then anywhere in the Nether, alone. 400 health, heavy armour, hard to knock back, cannot be burnt, a purple boss bar, a spawn egg. It whispers when it is near, greets you with a villain's laugh, and laughs and taunts you in Japanese through the fight (six lines).

It comes in two forms, half and half:

**The Phantom** (six long glowing ghostly arms) fights **from far off** (up to 44 blocks) and never comes close:

- **Dark Orbs**: five orbs thrown one after another at where you are. They weaken you.
- **Ghost Hands**: three rings appear under you; hands burst out of each most of a second later and hold you fast (heavy slowness). It does not need to see you for this one.
- **Orb Storm**: two fans of nine orbs. Get behind something.
- **Blink**: get within seven blocks and it laughs and is suddenly 14 to 20 blocks away.

**The Armed** (six armoured arms with an axe, a hammer, a sword and a shield, and a spiked tail) comes to you:

- **Cleave**: the axe drawn back for half a second, then swept across everything in front of it.
- **Hammer**: a ring on the ground where it will fall; out of the ring in under a second, or be thrown in the air.
- **Thrown Sword**: fast and straight, up to 40 blocks. This is its long reach.
- **Tail Sweep**: it crouches (a ring shows the reach), then its tail goes all the way round and throws you back.
- **Shield**: for two seconds it takes a fifth of the damage.

It drops a Demon Core, Demon Horns, diamonds, ender pearls and a little demonite.

**Tensura**: 800,000 EP paid on the kill, and it grows with the strongest player within 64 blocks (takes less, hits harder), like the demons.

## The Abyss Oozes (1.17.0)

Hunched figures of dark running sludge with slanted yellow-green eyes, each standing out of its own puddle. They are the **commonest thing in the Nether** now, wandering in groups of two to five, in three kinds:

| Kind | Size | Health | Speed | What it does |
| --- | --- | --- | --- | --- |
| **Darting Ooze** (about half of them) | small | 24 | fast | Lunges at you; melts into its puddle and comes up behind you (a dark ring shows where) |
| **Abyss Ooze** | man-sized | 50 | middling | Spits a glob of sludge that slows you; can sink and resurface too |
| **Hulking Ooze** (about one in seven) | huge | 140 | slow | Spits three globs at once; hauls its arms up for a second and slams the ground (jump, or get out of the ring); **falls apart into two Darting Oozes** when killed |

Their touch slows you. They drop slime balls and now and then a Demon Horn. Beside Tensura each gives EP on the kill and grows with the players near, like everything else here.

## The demons

From weakest to strongest (left to right in the picture). The lesser ranks are masked jesters; the great demons look human.

The drawings they are made from, in an anime style since 1.2.0 (by Venice; `tools/art/`): ![the drawings](release/demons-drawings.png)

| Demon | Kind | Health | Tensura EP | Skills |
| --- | --- | --- | --- | --- |
| Imp | mini mob | 10 | 1,500 | Black Flame |
| Shade | mob | 24 | 4,000 | Shadow Motion |
| Lesser Demon | mob | 40 | 9,000 | Black Flame |
| Greater Demon | mob | 90 | 60,000 | Black Flame, Black Lightning, Shadow Motion |
| Abyss Knight | mini boss | 220 | 150,000 | Gravity slam, crushing aura |
| Arch Demon | mini boss | 300 | 250,000 | Black Flame volleys, Black Lightning, Shadow Motion, summons imps, crushing aura, heals |
| Violet Primordial | boss | 480 | 600,000 | Shadow Motion, summons, Hellfire, **Soul Siphon**, later Void Collapse |
| Verdant Primordial | boss | 520 | 650,000 | Black Flame, summons, **Miasma Bloom**, later Soul Siphon |
| Azure Primordial | boss | 520 | 700,000 | Black Lightning, Shadow Motion, summons, **Ice Prison**, later Wheel of Judgment |
| Amber Primordial | boss | 560 | 800,000 | Black Flame, gravity slam, Abyss Cannon, **Meteor Shower**, later Crimson Flash |
| Pearl Primordial | boss | 580 | 900,000 | Black Flame, Black Lightning, Hellfire, **Wheel of Judgment**, later Ice Prison |
| Onyx Primordial | boss | 600 | 1,000,000 | Black Flame, Shadow Motion, Abyss Cannon, **Void Collapse**, later Meteor Shower |
| Crimson Primordial | boss | 680 | 1,200,000 | Black Flame, Black Lightning, Shadow Motion, gravity slam, Abyss Cannon, **Crimson Flash**, later Meteor Shower |
| Abyssal Primordial, the demon lord of the Nether | boss | 800 | 1,500,000 | Everything, three stages |

![the great demons at night](release/great-demons-preview.png)

The skills are this mod's own, and each can be dodged:

- **Black Flame**: a bolt of dark fire that burns and withers. It passes through other demons.
- **Black Lightning**: the ground is ringed for a second, then struck. Step off the ring.
- **Shadow Motion**: the demon vanishes and reappears behind you.
- **Gravity slam**: it leaps, and everything within 6 blocks of where it lands is thrown into the air.
- **Summon**: lesser demons answer (never more than about ten around).
- **Abyss Cannon** (some Primordials and the lord): a line of light shows where it is aiming for a second and a half, then it fires down the line. Get out of the line.
- **Hellfire** (some Primordials and the lord, in their later stages): a ring of fire runs out along the ground. Jump it. ![Hellfire](release/hellfire-preview.png)
- **Crushing aura** (mini bosses and the boss): see below.

### The seven colours' own skills (1.12.0)

Each of the seven Primordials has a skill of its own (in bold in the table), and borrows another colour's once it drops under two thirds of its health ("later"). Each has a Japanese line for both. All seven can be dodged:

- **Soul Siphon** (Violet): a thread of light ties it to you. After a second the thread turns red and drinks: you are hurt and the demon is healed, every half second for three seconds. Get more than 12 blocks away or put a wall between you, and it snaps.
- **Miasma Bloom** (Verdant): three green rings are drawn on the ground; a second later each bursts into a cloud of poison that hangs there for six seconds. Stay out of the green.
- **Ice Prison** (Azure): a ring of frost appears 13 blocks out and closes in on the demon. Whoever it passes is hurt, slowed and frozen. Jump it as it comes.
- **Meteor Shower** (Amber): six stars fall, one every half second, each on a gold ring that shows where for a second before it lands.
- **Wheel of Judgment** (Pearl): four beams of light lie along the ground from the demon like spokes, 12 blocks long, and after a second begin to turn. Walk round ahead of a spoke, jump it, or be further out than it reaches.
- **Void Collapse** (Onyx): a black star opens where you stood and drags everything within 11 blocks towards it for three seconds, then collapses and crushes whatever is within 4 blocks. Run outwards.
- **Crimson Flash** (Crimson): a red line shows where it will go; half a second later it is at the other end and everything on the line is cut. Three times in a row. Step off the line.

The lord of the Nether has none of these seven: it keeps its own eight.

Every Primordial and the lord stop holding back at two thirds and at one third of their health: they cannot be hurt for two seconds and throw everyone back.

## Voices and sounds (1.1.0)

**Since 1.15.0 the voices are acted, not read.** Every line (the demons', the Abyss Dragon's, the citizens' and the guards') was recorded again at the voice's most expressive setting, with stronger directions: the cold ones are now icy and contemptuous rather than flat, the commanders shout, the tricksters laugh. Only the calm voice that announces the demonite achievements was left as it was, since it is meant to be even. The three beasts have ten sounds of their own (roars, howls, the beam, wings, calls).

The demons speak, in Japanese. Each has a line when it first sees a player, and calls out the name of a skill as it uses it: Black Flame, Black Lightning, Shadow Motion, Abyss Cannon, Hellflare. The lord also speaks when it stops holding back and when it falls. There are 64 lines in 19 voices (the dragon has two, the capital's people five). The great demons always speak, and what they said is shown above the hotbar with its meaning; the lesser ones speak only now and then. Subtitles (in the game's accessibility settings) show every line in English. The skills have their own sounds too (8 of them). Voices are on the game's **Voice/Speech** volume slider.

The voices are ElevenLabs' stock voices, made by `tools/make_sounds.py`. No real person's or actor's voice is imitated. Each line was checked by having it transcribed back; a few skill names are spelled in kana in the script because the voice misread their kanji.

## Tied to Tensura

- **EP and skills**: every demon has Tensura existence points and Tensura skills (Black Flame, Black Lightning, Shadow Motion, Haki and so on), in Tensura's own files, so Tensura gives EP for killing one by its own rules, exactly as for its own monsters.
- **Demons grow with you**: once a second each demon looks at the players within 48 blocks. If the strongest has more EP than the demon, then for every doubling past the demon's own EP it gains half its health again and hits a quarter harder, up to 8 times. (Since 1.3.0 \"more health\" means it takes that many times less damage: the game does not allow anything more than 1,024 health, which had been quietly cutting the growth short.) It never shrinks mid-fight, and is itself again after half a minute alone.
- **Crushing aura**: a mini boss or boss weighs on players within 18 blocks who are far weaker than it. Under a tenth of its EP: darkness, slowness and weakness. Under half: slowed and weakened. Stronger than that: nothing. (Without Tensura: slowness only.)
- **Magicules**: the three new biomes are thick with them (Aura Hollows most of all).
- The demons are in Tensura's `daemons` and `monster` groups, and the bosses in its groups that refuse fear, charm, mind control and possession.

## The seven castles (1.12.0, no two alike since 1.13.0)

Each of the seven Primordials has castles of its own in the Nether, built of its colour's stone, and waits in the throne hall. ![twelve castles, a yard and a throne hall](release/castles.png)

| Castle | Built of | Its courtyard |
| --- | --- | --- |
| Violet | the mod's dark abyss brick and amethyst | a garden of aura crystals |
| Verdant | deepslate gone green with moss | an overgrown garden under great fungi |
| Azure | dark sea-stone and ice | a floor of ice, pillars of spirit crystal |
| Amber | red sandstone and honeycomb | pools of lava |
| Pearl | white quartz | a colonnade of white pillars |
| Onyx | obsidian and black slate | braziers of soul fire, columns of basalt |
| Crimson | blood-red brick | a moat of lava bridged by the path, braziers |

**Every castle has:**

- **A curtain wall** two blocks thick with battlements, lamps set into it and a walk along the top, and **a tower at each corner** with a pointed roof. The two towers by the gate are nests (a spawner each); the two behind the keep hold a chest each.
- **A gatehouse**: two turrets and a roofed passage, with a lamp-lit path from it to the keep's door.
- **The courtyard**, kept in its colour's way, with demons standing in it.
- **The keep**: the **throne hall** (two rows of pillars, a carpet, the throne on its dais), where the Primordial stands with two Greater Demons at the door. A ladder in the corner behind the throne climbs to the rooms above; the highest is the **treasury**, with three treasure chests.

**Each castle rolls for itself (1.13.0):**

| What | How it varies |
| --- | --- |
| Size | 37, 41, 45 or 49 blocks square |
| Facing | the gate can be on any of the four sides |
| Corner towers | 5 or 7 blocks wide, and each of the four its own height |
| Side towers | some castles have a tower in the middle of the east wall, the west, or both |
| Gate and keep | in the middle, or set off to one side by up to ten blocks |
| The keep | 13 to 21 blocks wide, 12 to 19 deep, a hall 7 to 10 high, with one or two storeys over it |
| The keep's crown | one great spire, a pair of spires, or a turret on each corner |
| Chapel | about one castle in three: a small chapel in the yard with an altar and an offering chest |
| Barracks | about one in three: a nest inside and two more demons at its door |
| Dungeon | half of them: down a ladder in the far corner of the throne hall to cells behind chains, with two nests and a treasure chest |
| Garrison | 2 to 6 demons in the yard |
| Ruin | one castle in five is a ruin: its walls crumbling from the top down, two breaches in the curtain wall, towers without roofs. Its master is still at home. |

That comes to several thousand different castles of each colour. What a colour's castle is built of, and how it keeps its yard, stay the same, so a castle's colour can be told from a distance.

The Primordial of a castle is there from the start and never wanders off; it drops its Primordial Sigil like any other. So there are two ways to a sigil: a Demon Core at the altar (a random colour), or going to a castle of the colour you want.

To find one: `/locate structure psycho_nether:castle_violet` (or `castle_verdant`, `castle_azure`, `castle_amber`, `castle_pearl`, `castle_onyx`, `castle_crimson`). There is about one of each colour every 900 blocks or so of Nether. A castle hollows out the room it needs, so it can be found sunk into solid rock as well as standing in a cavern. Castles only appear in parts of the Nether nobody has visited yet. **A castle from 1.12.0 that was found but not yet fully walked round may finish itself with a 1.13.0 castle's other half**: rare, and only in a world where 1.12.0 was used to explore new Nether.

## The seven factions (1.14.0)

Every demon in a castle serves that castle's colour, and so does every demon its spawners breed and every demon a colour calls to its side in a fight. A follower is called by its colour ("Crimson Shade", "Azure Lesser Demon"), is washed in it, sheds dust of it, and fights its colour's way. ![four ranks: unsworn on the left, then one column for each colour](release/factions.png)

| Faction | Its followers' blows | Their build |
| --- | --- | --- |
| Violet | wither you for 4 seconds and heal the demon a little | |
| Verdant | poison you for 5 seconds | |
| Azure | slow you for 3 seconds and frost you over | 4 more armour |
| Amber | throw you back hard | a quarter more damage |
| Pearl | weaken you for 5 seconds | 8 more armour |
| Onyx | darken your sight for 3.5 seconds | a fifth faster |
| Crimson | set you alight for 4 seconds | 15% faster, a tenth more damage |

Demons met in the open Nether, in towers and in the Sanctum serve nobody and are as they were. The Primordials themselves are the heads of their factions, not followers, and are unchanged; the lord serves no colour. For those who run a server: `/summon psycho_nether:shade ~ ~ ~ {Faction:7}` makes a follower by hand (1 Violet, 2 Verdant, 3 Azure, 4 Amber, 5 Pearl, 6 Onyx, 7 Crimson).

Castles that were already in your world before 1.14.0 keep the unsworn demons they have.

## The land

Three new Nether biomes:

- **Abyssal Wastes**: black rock, spires burning at the tip, ash, a blood-dark haze. ![Abyssal Wastes](release/abyssal-wastes-preview.png)
- **Aura Hollows**: caverns lit violet by aura crystals, the air full of drifting motes. ![Aura Hollows](release/aura-hollows-preview.png)
- **Boneyard of the Fallen**: soul soil and the rib cages of giants. ![Boneyard](release/boneyard-preview.png)

Since 1.6.0 the land is fitted to a tall Nether (it was tried with the **Amplified Nether** mod installed, which the owner uses; it works the same without it):

- **The ground of each biome is its own**: abyss stone and blackstone across the Abyssal Wastes, abyss stone veined with crying obsidian and crystal in the Aura Hollows, soul soil, soul sand and bone in the Boneyard. No more bare netherrack with patches on it.
- **Twice as much of everything that grows**, since it is spread over the whole height.
- **Aura crystals hang from cavern roofs** on chains as well as growing from the floor, and **lava falls** pour from high ceilings.
- **Floating islands** hang in the open air of the big caverns, in every Nether biome: abyss stone with crystals and soulbloom on top and chains trailing below. About one in four carries a chest under a lantern, and one in four a nest of demons.
- **Buildings stand at any height**, not only near the lava sea. A **Demon Tower** has five floors or, in a tall cavern, up to ten (more nests and chests on the way up). A **Dragon's Roost** is a spire as tall as its cavern allows (16 to 44 blocks), with room left above for the dragon.
- **Waystations**: small walled yards, far more common than a capital, each with a shop and its merchant, an alchemist, a quest board, a fire and two guards at the gate. No monster spawns inside. (`/locate structure psycho_nether:waystation`.) Capitals are a little more common than before, too.

A few demons and the odd aura crystal also turn up in every other Nether biome. Since 1.2.0 an **Arch Demon** now and then walks the three biomes by itself (rare; it carries a Demon Core like the ones on the towers, and unlike those it may wander off).

New blocks (1.2.0), all found in the land and the buildings:

| Block | Where | What |
| --- | --- | --- |
| Abyss Stone | patches in the Abyssal Wastes and Aura Hollows | Dark violet rock; needs a pickaxe |
| Abyss Bricks, Abyss Tiles | the walls and floors of towers and sanctums | Building blocks |
| Demon Lantern | set into the floors of towers and sanctums | As bright as glowstone |
| Soulbloom | Aura Hollows and the Boneyard | A glowing flower |
| Emberthorn | Abyssal Wastes and the Boneyard | A bramble that burns whoever walks through it (demons excepted) |
| Demonite Ore | very rare (1.9.1): one or two blocks in about one chunk in ten, buried in the rock of any Nether biome, never showing in a cave wall | Dark crimson crystals in the rock. As hard as ancient debris and as proof against explosions; needs a **diamond pickaxe** or better. Gives one **Demonite** (Fortune can give more) and a good deal of experience; a silk-touch tool takes the ore itself. Merchants and smiths in the capital give 8 Demon Horns for one. |
| Aura Moss (1.8.0) | the floor of the Aura Hollows, the tops of floating islands | A softly glowing magenta moss |
| Ember Stone (1.8.0) | the floor of the Abyssal Wastes | Black rock with glowing ember cracks; safe to walk on |
| Grave Soil (1.8.0) | the floor of the Boneyard | Pale ash and bone |
| Spirit Crystal (1.8.0) | one crystal cluster in four, and dotted through the Aura Hollows | A bright cyan crystal, nearly as bright as glowstone |
| Abyss Grass (1.8.0) | all three biomes | Tufts of violet grass |

![inside a tower](release/tower-inside-preview.png)

**The whole Nether repainted** (1.7.0), at four times the game's detail, in the look of the anime the pack is built on: clean, cel-painted, violet and indigo rock lit by glowing cyan, with lacquered red and teal wood. 44 of the Nether's own block pictures are replaced: netherrack and its ores, all the nether brick and blackstone blocks (plain, cracked, chiseled, polished, gilded), basalt, soul sand and soil, both fungus forests (their moss, trunks, caps, planks and shroomlight), ancient debris, crying obsidian, glowstone (cyan magic-ore crystals), magma, and **lava itself**, which is now a brighter golden lava with painted swirls that still flows and still burns. Stairs, slabs, walls and fences made of those blocks change with them. They are simply part of the mod; a resource pack you add yourself still goes on top. ![the repainted blocks](release/nether-textures.png)

**Sounds** (1.7.0): each of the three biomes has its own air (a low rumble and embers in the Wastes, a shimmering hum in the Hollows, a moaning wind in the Boneyard). The capital's people speak, in Japanese: a shopkeeper greets you when you come to trade, a guard calls a challenge when it turns on a monster and has a word for a player who comes close. The quest board has its own sounds for taking a bounty and being paid.

Two buildings, found all over the Nether (`/locate structure psycho_nether:demon_tower` and `psycho_nether:abyssal_sanctum`):

- **Demon Tower**: a round keep of black brick, five floors joined by a winding stair, spawners and chests on the way up, and an **Arch Demon** on the roof. It drops a **Demon Core**. ![a Demon Tower](release/tower-preview.png)
- **Abyssal Sanctum**: nine halls buried under the Nether's floor, reached down a ladder from a small gate. Demon nests, a hall of lava, a library, a vault, and in the middle the **Demon Altar**, guarded by an **Abyss Knight**. ![the altar hall](release/sanctum-preview.png)

The quest: climb a tower, kill the Arch Demon, take its **Demon Core** down into a sanctum, and right-click the altar with it. One of the seven Primordials answers (which one is chance). It drops a **Primordial Sigil**; offer that at an altar, and the lord of the Nether comes.

## Items

| Item | From | What |
| --- | --- | --- |
| Demon Horn | most demons | Eat it for 30 seconds of Strength |
| Demon Core | Arch Demon (always), rare in chests | Offered at a Demon Altar, calls one of the seven Primordials |
| Primordial Sigil | each of the seven Primordials | Offered at a Demon Altar, calls the Abyssal Primordial |
| Primordial Heart | the Abyssal Primordial | Eat it for 10 minutes of Strength II, Resistance II and fire resistance, and 2 minutes of Regeneration II |
| Abyssal Blade | the Abyssal Primordial | A netherite-strength sword whose every blow carries Black Flame (fire and wither) |
| Aura Crystal | the biomes, chests | A glowing block |

Each demon also has a spawn egg, in the creative tab "Psycho Nether".

## Demonite gear (1.9.0)

Demonite is the rarest thing in the Nether's rock, and what is made of it is among the strongest gear there is. ![demonite gear](release/demonite-gear.png)

A sword, pickaxe, axe, shovel and hoe, and a helmet, chestplate, leggings and boots. They are made in the crafting table in the game's usual shapes, with Demonite where diamonds would go and **blaze rods** for handles. A full set of armour takes 24 Demonite and the five tools 11, which at one or two ore in every tenth chunk is a very long dig. All of it is fireproof, can be enchanted, and is mended with Demonite on an anvil.

How strong it is depends on whether the server has Tensura, because Tensura's metals are far beyond the game's own:

| | Netherite | Tensura's hihi'irokane | **Demonite beside Tensura** | Demonite without Tensura |
| --- | --- | --- | --- | --- |
| Tool uses | 2,031 | 3,600 | **4,000** | 2,600 |
| Mining speed | 9 | 27 | **28** | 10 |
| Extra damage | 4 | 76 | **48, growing to 96** | 5 |
| Armour, full set | 20 | not read | **24, growing to 48** | 24 |
| Armour toughness, each piece | 3 | 7.5 | **5, growing to 10** | 4 |

The game does not count more than 30 armour unless another mod raises that limit, so a grown full set goes over the top.

### It grows with you, and feeds on you (1.11.0)

Beside Tensura, demonite gear is alive with its wearer's power.

**It grows.** Up to 50,000 EP it is its ordinary self. Past that, a demonite weapon's damage and demonite armour's protection and toughness gain a fifth for every doubling of your EP, up to twice as much:

| Your EP | Strength | Sword's extra damage | Full set's armour |
| --- | --- | --- | --- |
| up to 50,000 | ×1 | 48 | 24 |
| 100,000 | ×1.2 | 58 | 29 |
| 200,000 | ×1.4 | 67 | 34 |
| 400,000 | ×1.6 | 77 (hihi'irokane's level) | 38 |
| 800,000 | ×1.8 | 86 | 43 |
| 1,600,000 and over | ×2 | 96 | 48 |

That is why it starts lower than it did in 1.9.0 (48 damage, where it was 80): it now ends higher. Mining speed and the number of uses do not grow.

**It drinks your magicules.** Every second, each piece of demonite armour you wear takes 3 magicules and a demonite tool in your hand takes 2; every blow struck with one takes 20 and every block mined 5. The every-second cost grows with the gear: a full suit and a sword cost 14 a second at ordinary strength and 28 at full.

**Starved, it goes dormant.** If you have not the magicules to pay, the gear takes what is left and falls to **half** its ordinary strength until you have magicules again. A line above the hotbar tells you when it goes dormant and when its strength changes. Gear lying in your pack costs nothing; nor does anything in creative mode.

Without Tensura there is no EP and there are no magicules, so the gear neither grows nor drinks.

### Demonite achievements (1.10.0)

Six achievements, in the game's own achievements screen under their own tab. Each is earned by having the thing in your inventory, and each is announced to you alone by a calm voice, in Japanese, in the manner of the notices the story's world gives its people; what it said, and what it means, shows above the hotbar.

| Achievement | Earned by | The voice says |
| --- | --- | --- |
| Demon Stone | Finding demonite | "Notice. Demonite has been acquired." |
| Forged in the Abyss | Making any demonite tool | "Notice. A demonite tool has been acquired." |
| Edge of the Abyss | Making the demonite sword | "Notice. The demonite sword has been acquired." |
| Demon Plate | Making any piece of demonite armour | "Notice. Demonite armour has been acquired." |
| Master of the Demon Ore (a challenge) | Having all four pieces of armour | "Notice. The full suit of demonite is complete. The title 'Master of the Demon Ore' has been acquired." |
| Nothing Left to Dig For (a challenge) | Having all nine pieces of gear | "Notice. Every piece of demonite gear has been acquired. ...Congratulations." |

## Settings

`config/psycho_nether.json` in the server folder:

| Setting | Meaning |
| --- | --- |
| `growWithPower` | Whether demons grow with players' EP. |
| `healthPerDoubling`, `damagePerDoubling` | What a demon gains for every doubling of EP past its own. `0.5` and `0.25` to start with. |
| `most` | The most times its ordinary health or damage a demon can reach. `8` to start with. |
| `fearAura` | Whether mini bosses and the boss weigh on weaker players. |
| `gearScaling` | Whether demonite gear grows with its wearer's EP (and can go dormant). |
| `gearDrain` | Whether demonite gear takes magicules. Off, it grows for free. |
| `gearDrainPerPiece`, `gearDrainHeld` | Magicules a second for each piece of armour worn, and for a tool in hand. `3` and `2` to start with. |
| `gearDrainPerHit`, `gearDrainPerBlock` | Magicules for each blow struck and each block mined with a demonite tool. `20` and `5` to start with. |

## Good to know

- New biomes and buildings only appear in parts of the Nether nobody has visited yet.
- Psycho Tokens: the demons count as monsters, so they drop tokens at the usual chance. To make the bosses always drop, add `psycho_nether:arch_demon`, `psycho_nether:abyss_knight`, `psycho_nether:abyssal_primordial` and the seven `psycho_nether:primordial_...` ids to `bossMobs` in Psycho Tokens' settings.
- Not tested with Tensura itself, with TerraBlender (which Tensura brings and which also places biomes), or with other Nether mods. If the three biomes do not appear in your pack, the demons, towers and sanctums still do.

## Building and testing

The pictures are at four times the game's usual detail ("64x"): each demon was drawn from the front and the back, and those drawings are wrapped onto its model. `python3 tools/make_art.py` has Venice draw them into `tools/art/` and `python3 tools/make_sounds.py` has ElevenLabs make the voices and sounds (each only makes what is missing, and needs that service's key in the cloud environment); `python3 tools/make_assets.py` then builds every picture and data file from them, with no network. `gradle runGametest build` runs the tests on a headless server (every demon, every skill, the altar, growing with EP, and both buildings raised in a real Nether). `./release.sh` builds, tests and puts the jar in `release/`. `xvfb-run -a gradle runClientShot` starts a real game off-screen and saves pictures of the demons (`SHOT=land` for the biomes and buildings); it needs a world copied to `build/clientshot/saves/shot` first.
