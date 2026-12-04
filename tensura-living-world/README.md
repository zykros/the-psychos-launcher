# Tensura: Living World

A Fabric mod for Minecraft 1.21.1 that puts nations, towns, people, a guild and a war into the Overworld, built to sit on top of **Tensura: Reincarnated**. It also runs without Tensura (it then deals in emeralds and ordinary goods).

**Every player needs this jar** (it adds creatures, blocks and an item).

This is **milestone 9** (version 1.8.0: seventeen wild creatures for the Overworld, from a grave wisp to a weeping giant, each with skills, sounds and its own strength in Tensura's eyes; 1.7.0 was the twelve voiced villains of the Labyrinth's halls) of a much larger design. What is in it is listed first; what is planned and not yet built is at the end, so nobody goes looking for something that is not there.

## What Tensura already has, and what this adds

Tensura was read first (tensura-fabric 2.0.1.3 and ManasCore 4.0.0.2, the versions in the pack). It already has goblins, orcs, lizardmen, dwarves, direwolves, many monsters, their villages and nests, a labyrinth, coins, magisteel and potions. None of that is made again here.

What it does not have is a world for them to belong to: cities, nations that deal with one another, a reputation that follows a player, an adventurers' guild, and an enemy that holds ground. That is what this mod adds, and it uses Tensura's own things wherever it can:

- **Money** is Tensura's bronze, silver and gold coins.
- **Shops** sell Tensura's goods: magisteel and mithril from the dwarves, katanas, kunai, monster-leather armour and magic stones in the monsters' capital, potions from healers.
- **Guild hunts** name Tensura's creatures (horned rabbits, direwolves, giant ants, black spiders, armoursaurus, blade tigers, the tempest serpent, the orc lord, charybdis...). A hunt is only posted for a creature the server really has.
- **Strength** is measured in Tensura's EP: a guild rank needs proof of a slain foe of so much EP.
- **A player's race** is asked from Tensura: a slime, goblin or ogre is a monster to the kingdoms of men and kin to the monsters' federation.
- **Tensura's own goblins and dwarves** are settled in the capital and under the mountain.
- The orc raiders have Tensura EP files, so killing them gives EP by Tensura's own rules.

Tensura is asked by name at the moment something is wanted, never built against, so a Tensura update that renames something makes that one thing fall back (and logs one warning) instead of breaking the server.

## The nations

Our own names, in the spirit of the story the pack is built around; no character or place of that story is named.

| Nation | What it is | Where |
| --- | --- | --- |
| **Stormwood Federation** | a nation of monsters: goblins, hobgoblins, ogre-kin, orcs, lizardmen | a walled capital in forests and cherry groves |
| **Kingdom of Ironhold** | the dwarves | a gate on a mountain, a great hall far below |
| **Kingdom of Brightmoor** | merchants and adventurers; home of the guild | walled towns on plains |
| **Kingdom of Valemont** | rich, warlike, no friend to monsters | a grey stone citadel on plains and meadows |
| **Holy Empire of Solenne** | the church of light: paladins, priestesses, pilgrims; it holds monsters to be an abomination | a white cathedral in cold country (snowy plains, taiga, groves) and on plains and meadows |
| **Evergrove Dynasty** | the elves: old, aloof, the best mages and archers | a village round a giant tree, in forests and jungle |
| **Beast Kingdom of Fangmarch** | beastfolk who respect strength and little else | a palisaded den round a fighting ring, in savanna and badlands |
| **the Orc Horde** | starving raiders | war camps |

The nations have standings with one another that **move by themselves**: each game day there is a chance of a trade pact, an incident at a border, a good or bad harvest. Nations that trust each other mostly grow closer; those that do not mostly quarrel. News goes round in chat. `/guild nations` shows how everything stands.

**How each nation receives you depends on your Tensura race** (with no Tensura, everybody starts as a stranger):

| You are | Stormwood | Ironhold | Brightmoor | Valemont | Solenne | Evergrove | Fangmarch |
| --- | --- | --- | --- | --- | --- | --- | --- |
| a human | 0 | 0 | +5 | +5 | +10 | 0 | 0 |
| a dwarf | 0 | +15 | +5 | +5 | 0 | 0 | 0 |
| an elf | 0 | 0 | +5 | +5 | 0 | +15 | 0 |
| beastfolk | +10 | 0 | 0 | -15 | -20 | 0 | +15 |
| any other monster (slime, goblin, orc, lizardman, ogre...) | +15 | 0 | -5 | -30 | -35 | -5 | +5 |
| undead or daemon-kind (wight, ghoul, vampire, daemon...) | +15 | 0 | -5 | -30 | **-45** | -5 | +5 |

Shops close below -15 and guards attack below -40, so **a monster is turned away from Valemont's and Solenne's shops from the start, and Solenne's paladins attack an undead or daemon player on sight.** That last part can be switched off (`churchHuntsUnholy`). Standing is earned back the usual way: guild work, broken war camps, and above all not being seen doing harm.

## The places

All are rare and far apart, never in water, and only on ground level enough to build on. In the one ordinary world they were looked for in, the nearest of each from the world's start was: the capital 540 blocks away, Ironhold 1,270, a war camp 610, a wayside camp 460, and **a town 3,100**. Towns want a broad level plain with no water, which is rarer than I expected; if they prove too hard to find, say so and I will loosen it.

![The places](release/places.png)

- **The Stormwood capital** (in forest). White plaster walls and dark tile roofs under cherry trees; four gates under red beams; a watchtower at each corner; a square with a slime statue; a council hall with the lord commander on a dais; a warriors' hall and training yard; a smithy; a house of study; a row of three shops; an eating house; an inn; a guest house; a public bath; goblin houses; orc fields. 25 people, plus three of Tensura's goblins.
- **A town of Brightmoor** (on plains). Stone walls and corner towers, timbered houses with brick roofs, a market square with a well and three stalls, a three-floor keep, an inn with beds upstairs, a smithy, fields, and **the Adventurers' Guild hall** with its counter, notice boards and guild master. 26 people.
- **Ironhold** (on mountains and hills). On the surface only a dark gatehouse with fires on its corners. Inside, a broad stair goes 24 blocks down to a sealed hall 45 wide and 44 long: pillars, lamps, a river of molten light under glass down each side, three forges, a market under copper awnings, eight homes cut into the walls, a mine working with ore still in the rock, and the king on a dais of gold. 17 people, plus three of Tensura's dwarves.
- **The citadel of Valemont** (plains and meadows). A curtain wall eight high with battlements and four corner towers, one gate with its portcullis drawn up, a paved square with a gilded pillar, a keep with the king on a golden dais, a barracks and drill yard, stables with two horses, two nobles' houses, a smithy and a tavern. 17 people. Its smith sells Tensura's iron long sword, great sword, low magisteel long sword and war bow; its merchant buys magic stones and monster leather.
- **The cathedral of Solenne** (cold country). A white nave twelve high with a round window of coloured glass, pews, an altar, two bell towers, a hospice with two healers, the paladins' house and yard, a pilgrims' hostel, a silversmith and a stall. 17 people. This is where Tensura's **silver** is dealt in (ingots, swords, helmet, chestplate, silver apples), and the healer sells its **revival elixir** for two gold coins.
- **Evergrove** (forests of every kind, old-growth and dark forest above all, and jungle). A tree twenty-two blocks high with a stair winding round its trunk to a railed platform where the emperor holds court; a two-floor school of sorcery; a bowyer's with targets; a lodge; a moon pool lit from below; a paddock that keeps **Tensura's unicorn and pegasus**. 16 people. Sells Tensura's bows, invisible arrows, magic staffs, arcane potions, magic crystals, elemental shards and unbound tomes.
- **The den of Fangmarch** (savanna, badlands, wooded badlands, desert edges). A ring of sharpened logs, a gate of bone, a sunken sand ring where two warriors spar, the king's hall with a seat of bone and fur, hide tents, a cook fire, and pens that keep **Tensura's cattledeer and hover lizards**. 16 people. Sells Tensura's spears, beast horn spear, blade tiger steak, cattledeer meat and milk, monster saddle and monster leather armour; buys beast horns, tiger tails and bat wings.

![The four new seats](release/nations.png)

- **A war camp of the Horde** (in open country: plains, savanna, badlands, taiga and the like; never near a town, and never within 400 blocks of the world's start). A ring of sharpened logs with one way in, hide tents, fires, trophies, the chief's tent with the camp's loot, and the **war drum** in the middle.
- **A wayside camp** (in open country). A fire and two tents. Who is there differs: a merchant and guard, a party of adventurers, or people who have left somewhere in a hurry.

Monsters do not appear by themselves inside a town's walls.

## The roads (new in 1.2.0)

![The roads](release/roads.png)

**Roads now join the nations' places, and people travel them.**

- **How a road comes to be.** When a player first comes near a place, the world notices it, looks for the nearest places of the other kinds (as `/locate` does, without building them; this takes about fifteen seconds and may cause a few short hitches, once per place), and joins it to the nearest three within 2,400 blocks. A way that is mostly sea, or crosses deep ocean, gets no road. The log says which roads were made and which were refused.
- **How it is laid.** Gate to gate, bending a little as a real road does, going round a place's wall rather than through it. It follows the ground as it is. It is laid a chunk at a time, when that chunk is loaded, **in worlds you already have as well as new ones**. Trees in its way are felled and boughs over it cut back. **Only natural ground is paved**: a column with anything built on it is left alone, so a road will not go through your house (it will stop at one side and start again at the other).
- **What it is made of**: the mod's own blocks, drawn for it at 64 pixels: **trodden road** across country, **cobbled road** by a gate and over rock, **flagstone road** on sand, and over water a bridge of **bridge planks** with **bridge rails** on **road posts**. A **waylamp** stands every 64 blocks, a **milestone** every 320 (with a sign giving the distance and direction to both ends), and a signpost by each gate says where each road goes. All eight blocks can be crafted and built with.
- **Walking on a road is about a fifth faster** than on the ground beside it, for players and everybody else.
- `/guild roads` lists the roads out of the nearest known place, who is on them, and which are dangerous. Townspeople will tell you about their roads too.

**Who is on the road.** Every minute, on a road with nobody on it, somebody may set out:

- **A caravan**: a merchant of that nation, two guards and a beast of burden on a lead (a donkey; the dwarves load a mule; Fangmarch drives Tensura's cattledeer where Tensura is installed). The merchant **trades on the road**, so a nation's Tensura goods come to you. When it arrives, both nations grow a little richer and sometimes a little friendlier.
- **A patrol**: three soldiers who ride to the middle of the road and home again. A patrolled road is half as dangerous.
- **Pilgrims**, on roads to the cathedral of Solenne, and **parties of adventurers**, on roads to and from Brightmoor.
- **Enemies send patrols, never caravans.** If two nations fall out (and they do, by themselves), trade between them stops.

They travel **whether or not anyone is watching**: a party nobody is near is just a place along its road, moving a few blocks a second. When you come within about 70 blocks it becomes real people walking the road; when you leave, they go back to being a place on it.

**Danger.** A road that passes within 300 blocks of a living war camp of the Horde is dangerous: each minute a caravan or pilgrims on it have a one in ten chance of being waylaid (one in a hundred on other roads). If nobody is near, half the time the party is simply lost: the nation is poorer, the camp is stronger, and the news says which camp is blamed. **If you are near, the raiders really come** (or beasts: Tensura's giant ants or spiders where it is installed). Kill some of them and, if the party's leader lives, that nation thanks you (+5 standing), pays you in coin, and the guild adds 2 points if you are a member. **Breaking the war camp makes the road safe.**

## War (new in 1.3.0)

![An army on the road, a siege at a citadel's gate, the fight, and the victor's standard by the gate](release/war.png)

**How a war starts.** Nations already hostile to one another fall out a little further now and then (`warTension`). When two nations' standing with one another sinks to -70 (`warBelow`), they are at war, and the news says so. It ends in a truce after 12 game days (`warDays`), or sooner if one side is spent. An operator can start or stop one: `/guild war declare <nation> <nation>` and `/guild war end <nation> <nation>`. Anybody can type `/guild war` to read who is at war, who holds what, and what is under siege.

**Armies.** Each day of a war either side may muster an army at a place it holds and march it **along the roads** (up to four roads on) to the nearest place its enemy holds. It is a real party on the road, like a caravan: go near and you meet a captain and soldiers on the march. Two nations with no road between them fight in the field instead, and you only hear of it.

**Sieges.** An army that arrives lays siege. Each place has a garrison (10 to 18). While nobody is near, a few fall on each side every few minutes, and the army gives up after 3 days (`siegeDays`). **If you go there, it is fought in front of you**: up to five attackers and four defenders at a time before the south gate, with more stepping up as they fall. You can take a side. Kill attackers and, if the siege is lifted, the defending nation thanks you (+10 standing, coin, two of Tensura's full potions, your magicules and aura made whole, 3 guild points). Kill defenders and the attacker thanks you when the place falls. Each kill also costs you a little standing with the nation you are killing.

**Places change hands** (`placesChangeHands`). When the garrison is gone the place falls: its guards become the victor's, its lord goes into exile, the victor's **standard** is planted by the gate (seven new blocks, one a nation, which you can also craft from wool and a stick), its shops still serve, and travellers from it now count as the victor's. If the place is retaken, the lord comes home.

**Refugees.** When a place falls, a band of its townsfolk takes the road away from the victor. Give one of them food and their nation remembers it (+3 standing, once a band).

### What the war takes from Tensura

Beside Tensura, soldiers are not just people with swords:

- **EP.** Every soldier has the EP Tensura gives it from this mod's files (6,000; a head of a nation 250,000). An army's captain is four soldiers' worth: 24,000 EP, 16,000 magicules, 8,000 aura. `/guild war` gives each army's strength in EP.
- **Skills.** Each nation trains its soldiers in Tensura's own skills, which Tensura then lists as theirs: the Federation self-regeneration and strengthen body; Ironhold strength and body armor; Brightmoor magic sense and danger sense; Valemont strength and strengthen body; Solenne magic sense and magic jamming; the Evergrove magic sense, chant annulment and mana manipulation; Fangmarch strength, self-regeneration and danger sense. Heads of nations also know coercion and thought acceleration. **Tensura itself does nothing with a skill a creature merely knows** (I checked: a soldier's attack and armour did not change), so this mod gives each one its meaning in a fight: strength +2 damage; strengthen body +3 armour and body armor +5; self-regeneration heals in the fight; danger sense turns a tenth of every blow; a paladin's magic jamming makes enemy sorcerers near him pay double; an elf's mana manipulation halves the price of her spells and chant annulment makes them come sooner.
- **Magicules.** A sorcerer's spell costs 300 magicules, taken first from the land's magicules (Tensura's own, per area) and then from her own. One who has run dry stops casting until she has rested. Nobody is ever taken to their last magicule.
- **Aura.** A soldier puts 150 aura behind a blow every five seconds or so, for half as much damage again. At rest, magicules and aura come back.
- **Healers** of a nation that trusts you now also give back a little of your magicules and aura.
- Our people are in Tensura's `human_like` list, so Tensura counts their deaths as it does other people's.

Without Tensura the war is fought all the same, with none of the above.

## The Labyrinth and the dungeons (new in 1.6.0)

![A floor of the maze, a warden in its hall, its hoard, a gate shrine, a ruin, and a vault](release/labyrinth.png)

**What Tensura already has, and what this adds.** Tensura has a labyrinth dimension, but it is an entrance: one built area, a gatekeeper and a portal, with no floors behind it. This mod adds the floors, in a dimension of its own, built of **Tensura's own labyrinth bricks** and peopled with **Tensura's own creatures** (plain stone bricks and the plain game's monsters when Tensura is not there). Tensura's labyrinth is left exactly as it is.

**The Labyrinth: a hundred floors.**

- You go in at a **Labyrinth Gate**: a small white shrine with a glowing blue stone, found here and there in the Overworld. Right-click the stone and it offers the floors you may start from.
- Every floor is a closed maze of stone corridors, a different maze each floor, bigger the deeper you go. Somewhere in it is a **descent stone** (right-click: down one floor). Next to where you arrive is a **return stone** (right-click: back out, to where you came in). Dead ends hold chests.
- **Every tenth floor is a warden's hall**: one big room, held since 1.7.0 by one of the twelve villains below (three on floor 100), and the way on is sealed until it is dead. Its death leaves a hoard chest in the middle of the hall, and **everyone who was in the hall may from then on start from the next floor** (kill the tenth floor's warden: start at 11). So the Labyrinth is climbed over many visits, ten floors at a time.
- **Nothing in it grows with you.** A floor's creatures are as strong as the floor is deep, for everybody. Floor 1 is giant bats, ants and black spiders, and the mazes get worse from there.
- **Dying down there does not kill you** (`labyrinthSparesLives`): you are thrown out where you came in, alive, with a quarter of your health, keeping your things. Turn the setting off for a Labyrinth that kills.
- Walls cannot be mined. A floor nobody has visited for 3 game days (`labyrinthResetDays`) is built afresh, creatures, chests and all, the next time somebody arrives.
- The air is thick with magicules (Tensura's own setting for a place, the same numbers as its labyrinth).
- The news tells of each warden's first death and of anyone going deeper than anyone before. A guild member earns guild points for a warden.

**Dungeons.** Mossy ruins in the Overworld, more common than gates, each with a dark glowing door. Behind each door is a **vault** of its own: three levels, the third a hall with a keeper and a hoard. How hard a vault is depends on which ruin it is (the door tells you as you go through: "as hard as floor 24"), not on who walks in.

`/labyrinth` tells you how deep you have been and where you may start. `/labyrinth enter <floor>` does the same as the gate's stone (you must stand at a gate). For whoever runs the server: `/labyrinth enter <1-100>` works anywhere, and `/labyrinth leave` takes you out.

**One thing you will see once:** because the mod adds a dimension, a single-player world that already exists shows the game's own warning the first time it is opened with this version ("Worlds using Experimental Settings are not supported"). Choose "I know what I'm doing!". A server does not ask. (Tensura adds dimensions too, so the pack's worlds have very likely been through this already.)

## The wild creatures (new in 1.8.0)

![The seventeen wild creatures](release/wild.png)

Seventeen new creatures live in the Overworld, small to enormous, weak to very strong. They are the mod's own: familiar *kinds* of anime monster (the walking dead of a tomb kingdom, curses born of ill feeling, great beasts) under our own names and looks. None is a creature or character from any show.

**Weak** (anywhere, from the first night):

| Creature | What it is | Skills | EP beside Tensura |
| --- | --- | --- | --- |
| **Grave Wisp** | a floating skull in blue flame, the size of a lantern | throws a bolt of cold fire; blinks to another spot | 800 |
| **Bone Hound** | a skeletal wolf, in packs of 2 to 4 | pounces; howls, which makes its pack faster and stronger | 1,500 |
| **Thornling** | a walking man-eating flower (by day) | spits poison thorns; roots you to the spot | 1,000 |
| **Hex Crow** | a three-eyed crow (by day) | dives; caws a curse that weakens you | 1,200 |
| **Gloom Maw** | a squat grinning thing with too many eyes; it talks | lashes its tongue and drags you in; spits | 2,500 |

**Middling** (from 300 blocks out from where the world began):

| Creature | What it is | Skills | EP |
| --- | --- | --- | --- |
| **Thousand-Leg Crawler** | a centipede four blocks long | burrows and comes up under you; spits poison | 12,000 |
| **Mire Lantern** | a swamp angler with a glowing lure | its light pulls you in; sweeps its tail | 15,000 |
| **Mask Widow** | a giant spider with a white mask for a face; it talks | webs the ground; pounces; its gaze stops whoever looks at it | 18,000 |
| **Gazer** | a floating eye with eye-stalks | a long beam; the stopping gaze; bolts | 22,000 |
| **Stitched Brute** | a sewn-together giant; it talks | slams the ground; charges | 25,000 |
| **Deathguard** | an undead knight with a tower shield; it talks | shield bash; raises two Bone Hounds; slam | 40,000 |

**Strong** (from 800 blocks out; rare):

| Creature | What it is | Skills | EP |
| --- | --- | --- | --- |
| **Hollow Magus** | a crowned skeleton sorcerer; it talks | fireball that bursts; raises Grave Wisps; three rings of withering; blinks | 60,000 |
| **Soulreaver Stag** | a spectral stag with antlers of flame | charges; drains life through a tether you can break by running; rings | 90,000 |
| **Storm Roc** | a giant bird (by day, mountains) | dives; calls three lightning strikes; gusts that throw you | 120,000 |
| **Rime Drake** | a frost dragon (cold lands) | a fan of freezing breath; tail sweep; pounce | 180,000 |
| **Dune Devourer** | a sand worm (deserts, badlands) | burrows and erupts under you; inhales and drags you in; slam | 220,000 |
| **Sorrow Colossus** | a weeping giant six blocks tall; it talks | slams; rains five blows round you; three rings | 300,000 |

How they work:

- **Every skill is drawn before it lands**: a ring or line of coloured dust on the ground, or a bolt you can see coming. Step out of the mark and it misses. The gaze only catches someone looking at the creature: look away.
- **Fixed strength.** Nothing here grows with the player. A weak one is weak for everybody.
- **Where they live**: each kind has its own lands (the drake in snow, the worm in desert, the lantern in swamp, the widow in dark forest, and so on). The undead and the curses come out in the dark; the beasts and the plant by day. None appears within about 100 blocks of a town, and none on Peaceful.
- **Six of them speak**, in Japanese (a few words when they see you, when they use a skill, when they die). All have their own idle, hurt, death and skill sounds.
- **Town guards fight them**, as they fight any monster.
- **Spawn eggs** for all seventeen are in the mod's creative tab.

### What the wild creatures take from Tensura

- **EP**, from the table above (each kind has its own `entity_existence` file), so Tensura pays out EP for the kill by its own rules and its skills that read EP see a wisp as a wisp and a colossus as a calamity.
- **Tensura skills** each is born knowing (poison, paralysis, sticky steel thread, drain, ice breath, lightning manipulation and so on, all Tensura's own common, extra and intrinsic skills).
- **Magicules.** Beside Tensura a creature pays for each skill out of its own magicules (20, 150 or 800 by strength) and gets a little back over time; one that has run dry can only bite.
- **Soul damage.** The Hollow Magus, the Soulreaver Stag and the Sorrow Colossus strike the soul as well as the body, by Tensura's own method.
- **Drops**: plain things always (bones, feathers, string, a diamond or two from the great ones), and sometimes one of Tensura's goods: magic stones and magic crystals of three qualities, monster leather, sticky thread, elemental shards, low magisteel. Without Tensura that drop is a bone, an emerald or a diamond.
- They are in Tensura's `monster` and `hostile_monster` lists.

## The villains of the halls (new in 1.7.0)

![The twelve villains, and two of their great skills marked on the floor](release/villains.png)

Every tenth floor's hall, and every vault's last hall, is now held by a **villain** instead of a big monster. There are twelve. **Which one you meet is drawn afresh each time a hall is built**, so the tenth floor is not the same fight twice; the hundredth floor has three different ones at once.

**They are our own.** You sent lists of famous anime villains. These are the same *kinds* of villain (the smiling traitor with illusions, the warlord who drops stars, the puppet-master, the vampire who stops time, the galactic emperor and so on) under our own names, faces and lines, because the mod is public and those characters belong to other people. Anyone who knows the shows will see who each one tips its hat to.

| Villain | Its three moves | Its great skill | Strikes the soul |
| --- | --- | --- | --- |
| **Seiran, the Mirror Lord** | illusions of himself, a step behind you, a long cut | **Shattered Mirror World**: the dark falls and he strikes from seven sides, one of them real | yes |
| **Kagemaru, the Undying Warlord** | a rain of meteors, a fan of fire, a blast that throws you | **Twin Falling Stars**: one great star where you stand, a second where you ran to | |
| **Rakshar, the Calamity King** | a lattice of cuts, a long cut, a ray of flame | **Cage of a Thousand Blades**: five seconds of cuts across the whole floor round him | |
| **Aldric, the White Falcon** | a step behind you, a long cut, a circle that drinks life | **Total Eclipse**: everything dies but the ground at his feet, and then that too | yes |
| **Dorvanne, the String King** | a star of strings, a pull, string bullets | **Prison of Threads**: a ring of strings closes on you; stay inside it, then get out | |
| **Zerumel, the Chimera King** | a pounce behind you, a blast, bolts of light | **The King's Hunt**: four pounces, each on where you are now | |
| **Vessian, the Golden Count** | stops time for whoever he can see, knives, drinks life | **The Eternal Instant**: time stops, knives fly all round, a weight falls | yes |
| **Yselle, the Frost Marshal** | rings of frost, falling ice, a long cut | **Frozen World**: the whole hall slows, ice falls everywhere, cold comes out in rings | |
| **Xal, the Void Emperor** | a death ray, bolts, a bombardment | **Sun of Ruin**: one vast slow blast, then three rays | |
| **Morgath, the Black Tide** | a pull, a quake, a circle that drinks life | **Vortex of the Abyss**: a long hard pull, the ground breaking under and round him | |
| **Kieran, the Night Progenitor** | a star of thorn whips, a step behind you, drinks life | **A Thousand Thorns**: whips in every direction, three times | yes |
| **Tenrai, the Rain Prophet** | a push, a pull, a rain from the sky | **Heaven and Earth Undone**: thrown away, dragged back, crushed | yes |

- **Everything is drawn on the floor before it lands**, in the villain's own colour: a circle, a ring or a line. Step out of it and it misses. The one exception is stopped time, which you escape by putting a pillar between you and the Count.
- **Fully voiced, in Japanese.** Each villain speaks when it first sees you, shouts each move's name, announces its great skill, speaks at half health, has the last word if you fall, and has dying words: 96 lines, each villain with its own voice. Each great skill has its own sound.
- **The great skill** comes when the villain is at half health, and about every 25 seconds after.
- **They are strong.** A villain's health and blows come from how deep its floor is. On top of that it shrugs off part of every blow (more the deeper it is), and **no single blow takes more than 8% of its health**, so nobody ends one in three hits whatever they are carrying.
- **Nobody tricks them.** A villain that has not moved while you are out of its reach, that cannot see you for five seconds, that you have climbed above or walled off, comes out of the air beside you. It takes no harm from walls, falls or drowning. If everybody leaves, it is whole again ten seconds later.

### What the villains take from Tensura

- **EP by depth.** Tensura gives a villain 100,000 EP to begin with (its own data file), and the mod multiplies that by its floor: **525,000 on the tenth floor, 1,650,000 on the hundredth**. Tensura then raises its health and blows from that EP by its own rules, as it does for everything.
- **They rise to meet you** (`villainsMatchChallengers`, on). If the strongest challenger in the hall has more EP than the villain, the villain becomes harder to hurt and hits harder: about 4 times at ten times its EP, up to 10 times. A challenger below its EP changes nothing: its floor's depth is always the least it is. **This is the one thing in the mod that looks at who is fighting**; you asked for it, and the setting turns it off.
- **Five of them strike the soul.** Their blows also take Tensura's spiritual health, through Tensura's own soul damage, so its immunities, resistances and enchantment against it all count: each blow takes 6% of what soul you have left, and never less than the blow itself.
- **Each knows three Tensura skills** that fit it, each move costs it magicules, and the life-drinking circle drinks your magicules too.
- **Killing one** is a kill by Tensura's rules, so the EP and whatever else Tensura gives for it is yours.

## Monster territories (new in 1.5.0)

![A spider brood's den, its leader, and a wolf pack](release/territories.png)

Stretches of wild land now **belong to a pack of Tensura's own monsters and its leader**. Nothing new is invented: the packs are Tensura's creatures (with the plain game's nearest animal on a server without Tensura).

| Pack | The pack | Its leader | Country |
| --- | --- | --- | --- |
| Spider Brood | Black Spiders | a Knight Spider, the Broodmother | forests |
| Direwolf Pack | Direwolves | a Direwolf, the Alpha | taiga, snow, forests, plains |
| Ant Colony | Giant Ants | a Giant Ant, the Queen | deserts, savanna, plains |
| Blade Tiger Pride | Blade Tigers | a Blade Tiger, the Pridelord | jungle, savanna, mountains |
| Serpent Nest | Evil Centipedes | a Tempest Serpent, the Coil | swamps |
| Armoursaurus Herd | Armoursauruses | an Armoursaurus, the Old Bull | mountains, deserts, badlands |

**Where.** The world is cut into squares of 384 blocks, and about four in ten hold one territory (`territoryChance`). Which squares is fixed by the world's seed, so a world always has them in the same places. None lies within 300 blocks of the world's start, 220 of a town, or 160 of an orc war camp, or on water. A territory comes into being when somebody first walks near it. When you step onto one, a line above your hotbar says whose ground it is. `/guild territories` lists the ones found within 2,000 blocks, with distance and direction.

**What is there.** A small den in the middle (trampled earth and old bones; only wild ground is changed), the pack wandering its ground, and the leader: named, visibly bigger, with more health and a harder blow. The pack stays on its ground: one that strays is called home.

**It grows with time, not with you.** A territory is Young, Great or Ancient. Left alone for 8 game days (`territoryGrowDays`) it grows a stage:

| | Pack | Ground (radius) | Leader's size | Leader's health | Leader's blow | Beside Tensura: magicules and aura |
| --- | --- | --- | --- | --- | --- | --- |
| Young | 4 | 40 | +20% | 2 times | +2 | 2 times its kind's |
| Great | 6 | 52 | +40% | 3 times | +5 | 4 times |
| Ancient | 9 | 64 | +65% | 4.5 times | +9 | 8 times |

Because Tensura pays EP by what a creature has, an ancient leader is worth far more to kill. An ancient pack near a town also costs that nation a little trade now and then, and the news tells when a pack has grown ancient.

**Kill the leader and the land changes.** Half the pack scatters at once, the ground is leaderless, and the news tells who did it. The killer gets Tensura's magic crystals and magic stones (more from an older leader; amethyst, diamonds and emeralds without Tensura), and the nearest nation within 900 blocks thinks better of them. After 6 game days (`territoryReturnDays`) the ground is taken again: by a young leader of the same kind, or, if a Great or Ancient pack of another kind lives within 900 blocks, half the time by that neighbour, so one kind can spread over a region if nobody stops it.

For whoever runs the server: `/guild territories make <spiders|wolves|ants|tigers|serpents|lizards> [0-2]` puts a territory of that kind and age where you stand, to try it.

## Legends (new in 1.4.0)

![The six legends](release/legends.png)

Six people of whom there is **exactly one each in a world**. They are never created twice, they remember every player they have met, and **they do not die**: beaten, a legend withdraws and is not seen for 10 game days (`legendsReturnDays`; the Horde's lord twice that). They are our own characters under our own names, not the story's.

Each gives **one gift, once per player**: a real Tensura skill (the first of its three that you do not have yet), gold coins, and your health, magicules and aura filled up. Without Tensura the gift is an enchanted golden apple and the coins' vanilla stand-in.

| Who | Where | What you must do | Gift (Tensura skill) |
| --- | --- | --- | --- |
| **Ishara of the Still Blade**, the Sword Saint | wanders the roads from place to place | sneak and right-click to ask for a lesson, then land 12 blows on her. She parries, dashes through you with a cut whose path is shown on the ground first, and never takes a pupil below one heart: lose and you may try again | Heavy Slash, Aura Sword or Danger Sense |
| **Caldris the Dawnward**, the Hero | wanders; goes to a place under siege if there is one and wears the besiegers down | fight beside him: kill 5 raiders or monsters within 24 blocks of him | Battlewill, Strengthen Body or Self-Regeneration |
| **Mother Yewen**, Sage of the Evergrove | lives in the Evergrove's great tree | bring her 3 of Tensura's medium magic crystals (amethyst shards without Tensura). If the Evergrove does not dislike you she also gives you tea once a day, which heals and restores magicules and aura | Sage, Thought Acceleration or Mana Manipulation |
| **Durgan Emberhand**, Master Smith | lives in Ironhold | nothing: he sells. Bring Tensura's metal and gold coins and he forges an enchanted katana or chestplate named after him (pure magisteel, adamantite, hihi'irokane), one of each a day | his work, not a skill |
| **Vhalreth the Pale Sovereign**, the Demon Sovereign | wanders | sneak and right-click to challenge, then wound him by 150 health. **This fight can kill you.** He marks three rings on the ground that burst a moment later, steps behind you, and his presence slows you and drains your aura | Haki, Coercion or Magic Sense |
| **Gorzhul the Maw**, Lord of the Horde | at the Horde's strongest war camp, by the drum | kill him. The whole Horde is weakened, every camp loses strength, every nation thinks better of everyone who was there | Steel Strength, Strength or Self-Regeneration |

A legend is in the world as a body only while a player is near; otherwise it is a line in the world's memory that moves from place to place along the roads. `/guild legends` lists the ones you have met or heard a rumour of (the others show as "???"). Operators have `/guild legends where` (where each is now) and `/guild legends call <saint|hero|sage|smith|sovereign|orc_lord>` (brings one to you).

**What they take from Tensura.** Each has a multiple of the mod's own EP file for legends (read back beside the real Tensura: Sword Saint and Smith 500,000 EP, Hero and Sage 1,000,000, Sovereign 2,000,000, the Horde's lord 440,000), knows real Tensura skills, and pays for its feats from its own aura and magicules. **Nothing about them changes with the player's strength.**

## The people

Thirty-two kinds (fourteen new in 1.1.0: Valemont's knight, noble and king; Solenne's paladin, priestess and pontiff; Evergrove's warden, mage, lady and emperor; Fangmarch's warrior, hunter, trader and king), each with its own look (drawn by Venice, wrapped onto the game's own body shape), its own name, and a few words of spoken Japanese (ElevenLabs stock voices) when greeted.

![The fourteen newcomers](release/newcomers.png)

- **They keep a day.** At their work in the morning and afternoon, in the square of an evening, at home at night. Rain sends them indoors.
- **They talk about the world as it is**: the nearest war camp and which way it lies, the latest news, what their nation thinks of its neighbours, and what they make of you.
- **They judge you by what you are and what you have been seen to do.** Each nation keeps its own standing for each player, from Outlaw to Honoured. It starts from your Tensura race. It rises with honest trade (slowly, and only so far), guild work and broken war camps; it falls for striking people and far more for killing them, **but only if somebody of that nation saw it**. A deed for one nation is heard of by its friends and its enemies.
- **Standing has consequences.** Shopkeepers will not serve the unwelcome, give better prices to the trusted, and guards attack outlaws on sight.
- **Guards and adventurers fight** the Horde and monsters near them, call each other to help, and spare Tensura's peaceful folk. Mages cast a spell that marks the ground a second before it lands. Healers mend the wounded.
- **The heads of the nations** (the lord commander, the dwarf king, the guild master, Valemont's king, the pontiff, the elf emperor, the beast king) cannot be cut down by default: brought to the brink they withdraw, and it costs 40 standing. A setting lets them die.

## The Adventurers' Guild

Right-click a **guild notice board** (in the guild hall, in both squares, or craft one: a plank ringed with eight paper).

- Join, and you are given a **Guild Tag** (right-click it to see your rank and work).
- A board shows the day's notices. Take one at a time; come back to **any** board to be paid in coin, experience and guild points.
- **Work comes from the world as it is.** Hunts for creatures this server has; gathering for the healers and the forge; and, when a war camp really stands within reach, a notice to break it, which comes down if somebody else gets there first.
- **Other adventurers take work too.** Some notices are already marked taken. Each day a party may march on a war camp: half the time they break it, half the time they do not come back and the camp grows.
- **Ranks: F, E, D, C, B, A, Special A, S, Special S.** A rank needs guild points *and* proof: the strongest foe you have slain, in EP. Points alone make nobody an A rank. You may take work up to one rank above your own.

Commands, for those who prefer them: `/guild`, `/guild join`, `/guild take <number>`, `/guild abandon`, `/guild nations`.

## The Orc Horde

Four kinds of raider, each fought differently. **None grows with the player**: a chief has the strength of a chief, whoever comes.

- **Grunt**: comes straight on. Runs when nearly dead, unless a chief is watching.
- **Brute**: raises a shield that turns every blow from the front. Get behind it, or use an axe, and its guard breaks and it reels, taking half as much again.
- **Shaman**: keeps back, marks the ground and strikes it a second later (step off the mark), and mends the others. Kill it first.
- **Chief** (a boss, with a bar): a wide cleave after a clear wind-up (step back); a charge in a straight line (step aside and it is left dazed and open); at half health it roars the camp into a frenzy.

**A camp lives by its chief and its drum.** While the chief lives, the drum calls more raiders, up to the camp's strength, and a camp left alone grows stronger by the day. Kill the chief and the rest lose heart and run; the kingdoms thank you. But while the drum stands, a new chief rises after 20 days. Break the drum too and the camp is gone for good.

## Settings

`config/living_world.json`, written on first start.

| Setting | Default | What it does |
| --- | --- | --- |
| `leadersCanDie` | false | whether the heads of nations can be killed for good |
| `campReturnDays` | 20 | days before a broken camp with its drum raises a new chief (0: never) |
| `campMostRaiders` | 12 | the most raiders a camp keeps |
| `rivalPartyChance` | 0.15 | the chance, each day, that other adventurers take a notice or march on a camp |
| `worldEventChance` | 0.35 | the chance, each day, of something between two nations |
| `tellNews` | true | whether news is told in chat |
| `roamingRaiderWeight` | 5 | how common raiders are in the wild at night (0: none) |
| `outlawBelow` | -40 | at this standing, guards attack on sight |
| `noTradeBelow` | -15 | below this standing, shops will not serve |
| `rankPoints` | 10, 30, 70, 150, 300, 600, 1200, 2500 | points for each rank after F |
| `rankFoe` | 0, 1000, 3000, 6000, 10000, 100000, 400000, 1000000 | the EP of the foe each rank wants slain |
| `churchHuntsUnholy` | true | whether Solenne treats undead and daemon-kind players as outlaws from the start |
| `roads` | true | whether roads are laid and travelled at all |
| `roadReach` | 2400 | how far apart two places may be and still get a road |
| `roadsPerPlace` | 3 | how many roads a place builds to its nearest neighbours |
| `roadLamps` | true | whether roads have waylamps |
| `mostTravellers` | 12 | the most parties on all roads at once (0: none) |
| `ambushChance` | 0.1 | each minute, the chance a caravan near a war camp is waylaid |
| `wars` | true | whether nations go to war at all |
| `warBelow` | -70 | two nations whose standing with one another sinks to this go to war |
| `warTension` | 0.15 | each day, the chance that two hostile nations fall out further (0: wars only from chance events) |
| `warDays` | 12 | days before a war ends in a truce |
| `siegeDays` | 3 | days before an army nobody is watching gives up a siege |
| `placesChangeHands` | true | whether a place whose garrison is gone is taken (off: the army just goes home) |
| `legends` | true | whether the six legends exist |
| `legendsReturnDays` | 10 | game days a beaten legend stays away (0: beaten once, gone for ever) |
| `territories` | true | whether there are monster territories |
| `territoryChance` | 0.4 | the share of the world's 384-block squares that hold one |
| `territoryGrowDays` | 8 | game days a pack left alone takes to grow a stage (0: never) |
| `territoryReturnDays` | 6 | game days a leaderless ground waits for a new leader |
| `labyrinthResetDays` | 3 | game days a floor nobody visits waits before it is built afresh (0: never) |
| `labyrinthSparesLives` | true | dying in the Labyrinth or a vault throws you out alive instead of killing you |
| `wildCreatures` | 1.0 | how many of the wild creatures of 1.8.0 appear (0.5: half as many; 0: none) |
| `wildMidFrom` | 300 | how far from where the world began (blocks) the middling wild creatures start to appear |
| `wildStrongFrom` | 800 | the same for the strong ones |
| `villainsMatchChallengers` | true | beside Tensura, a villain rises to meet a challenger with more EP than it has |
| `guardsSpare` | Tensura's peaceful folk | creatures guards never attack |

## What was tested, and what was not

**Tested on a test server (19 automatic tests, all passing).** New in 1.8.0, the wild creatures: all seventeen have their model, picture, glow picture, four sounds, Tensura EP file and drops (and three spoken lines each for the six that speak); **every skill of every creature was run against an iron golem** and was seen to be cast and marked first; the Gazer's stare, the Devourer's burrowing, soul strikes and the magicule price of a skill were each checked.

**The wild creatures beside the real Tensura (2.0.1.3):** the start-up check found everything ("all 72 items, 27 creatures, 6 labyrinth blocks, EP, races, magicules, aura and skills found"). Tensura gave each creature the EP its file names (from about 800 for a Grave Wisp to about 300,000 for the Sorrow Colossus), each learnt its Tensura skills, and a skill really took magicules from the creature that used it.

**Seen in pictures for 1.8.0** (a real game, without Tensura): each of the seventeen from the front, the side and above (`release/wild.png`), and two skills marked on the ground. **A night in an ordinary forest 1,500 blocks out: bone hounds, hex crows, a thornling and grave wisps appeared by themselves**, 4 to 7 of them among about 65 of the game's own monsters.

**All 18 spoken lines were transcribed back** by a machine and say what they were meant to (two were reworded until they did).

**Not seen or not tried (1.8.0):**

- **Nobody has fought one.** How strong each is, how often each uses a skill, and whether the big ones are fair, are guesses.
- **How many appear.** One night in one forest was watched; they were few beside the game's own monsters. The strong ones (from 800 blocks out), deserts, snow, swamps and the sea shore were not watched at all. The `wildCreatures` setting turns the number up or down.
- **Moving.** Seen standing in stills only. Their movement (legs, wings, tails, jaws) is done in code, because Venice draws pictures and cannot make a 3D animation; I have never seen it play.
- **Soul strikes and a real fight beside Tensura**: the pieces were each seen working; a whole fight with a player was not. Tensura did not change their health or attack in the one look I had; it may over a longer time.
- **I cannot hear.** The 68 sounds and 18 lines exist and the lines say the right words; whether they sound good is yours to say.
- **Looks**: they are built of boxes like the game's own creatures. The Stitched Brute and the Sorrow Colossus stand a little crooked; say so if any looks off and I will reshape it.

**Earlier.** New in 1.7.0, the villains: all twelve have their picture, their eight spoken lines and their great skill's sound; **every move of every villain, and every great skill, was run against an enemy standing still**: each lands, none lands without warning, none hurts another villain standing beside; a villain speaks when first struck, at half health and dying; one blow of 100,000 takes 8% of its health and no more; walls and falls do not hurt it; left unable to reach its enemy it goes to them; how far it rises for a given EP; the Count's blows reach the soul and the Warlord's do not; a hall's villain is the one drawn for it, changes from one building to the next, and all twelve turn up; floor 100 has three different ones.

**The villains beside the real Tensura (2.0.1.3):** the tenth floor's villain had EP 525,000 and the hundredth's three 1,650,000 each; a villain learnt all three of its Tensura skills; **a real soul strike of 120 took a soul of 1,000 down to 880**, by Tensura's own method.

**Seen in pictures for 1.7.0:** all twelve standing in a hall, and two great skills (the Prison of Threads, the Thousand Thorns) marked on the floor round an iron golem.

**All 96 voice lines were transcribed back** by a machine and say what they were meant to (ten were reworded and said again until they did).

**Not seen or not tried (1.7.0):**

- **Nobody has fought one.** The tests show that every move lands on something that does not move; whether each can fairly be dodged by somebody who does, whether twelve marks at once can be read, and whether a villain is a great fight or a wall, only you can say. **Every number is a guess**, and after "make them strong" they err on the hard side: tell me which are too much.
- **The scaling against a real high-EP player.** The rule is tested; a real player's EP being read in a real fight is not (a test player is not in the player list). How strong Tensura itself makes a villain of 1,650,000 EP on top of the mod's numbers was read (health 1,155) but not fought.
- **Soul damage on a real player**: seen on one of our own people beside the real Tensura, never on a player, and I do not know what a player sees or how fast their soul comes back.
- **I cannot hear.** The lines say the right words; whether they *sound* villainous, and whether the sounds of the great skills are any good, is yours to say. Laughs in particular come out differently every time.
- **Villains moving**: seen standing and casting in stills only. The one pose they have for casting is simple.
- **The illusions** are solid-looking copies that vanish at a touch; they are not see-through.
- **Stopped time** makes you unable to move for two seconds. Some players hate that; say so and it goes.
- One test (the hundredth floor's three) failed once in about eight runs and passed every other time; I could not find why, and suspect the test's own timing rather than the game.

**Earlier.** New in 1.6.0, the Labyrinth: a hundred floors, every tenth a warden's hall; who may start where; a floor's walls and roof are closed and there is a walkable way from where you arrive to the way down; chests are filled; creatures are stronger by depth and by nothing else; a floor is built afresh and the old floor's creatures are not let back; a warden's death opens the hall and leaves its hoard; three wardens on floor 100; a vault's three levels; all of it saved and read back; a gate shrine and a ruin raised with their stones in place.

**The Labyrinth beside the real Tensura (2.0.1.3):** the start-up check now also finds Tensura's **6 labyrinth blocks**. Floors 1, 35, 10 and 100 were built: the walls were Tensura's labyrinth bricks; floor 1 held its black spiders, giant ants and giant bats, floor 35 its armoursaurus, evil centipedes and knight spiders; the tenth floor's warden was a Knight Spider (EP 52,479, health 338); floor 100's three were a Greater Daemon (EP 1,046,974), an Orc Disaster (EP 4,010,754, health 9,684) and a Tempest Serpent.

**Seen in pictures for 1.6.0** (a real game, without Tensura): the real dimension was entered; floors 1, 25 and 35; the tenth floor's warden, killed, its hoard chest, and the right to start at 11 given; leaving; a gate shrine; a ruin; through a ruin's door into its vault.

**Not seen or not tried (1.6.0):**

- **Nobody has walked the Labyrinth as a real player.** Every number is a guess: how many creatures a floor holds (floor 25 had 50, which may be far too many in corridors three blocks wide), how strong they and the wardens are, what the chests give. Tell me how the first ten floors feel and I will set them.
- **The stones were not clicked by a real hand.** The pictures and tests call what the click calls; the gate's list of floors in chat was not seen.
- **Explosions and Tensura's skills can still break walls.** Mining is refused; a blast or a skill that destroys blocks is not. A floor is built afresh after three unvisited days, so the damage does not last.
- **Being thrown out alive beside Tensura.** Tensura has its own handling of death (and its revival items); how the two meet was not tried. If a player really dies down there with Tensura installed, tell me.
- **A bed works down there**, so a player can set their spawn inside a floor. Not prevented.
- **Logging out inside and coming back** is handled (you stay on your floor); it was seen only by accident in the picture runs.
- **Finding a gate or a ruin by walking.** Both were raised by hand; the game placing them by itself was not watched, nor how common they are.
- **Tensura's creatures in corridors.** Whether an Orc Disaster or a Tempest Serpent fits and fights sensibly in a hall 33 blocks wide and 9 high was not watched.
- The three new sounds were made but I cannot hear them.

**Earlier.** New in 1.5.0, territories: where they lie is the same every time for the same world and about four squares in ten; each kind of country gets its pack and water gets none; the pack and its leader appear, the leader named, bigger and stronger by its territory's age; put away and brought back they are the same number with the leader's wounds kept; a dead pack member stays dead; the leader's death by a player leaves the ground leaderless with half the pack and is told in the news; a young leader rises after the set days and not before; a pack grows to Great and Ancient and no further; a strong neighbour sometimes takes an empty ground; all of it survives a restart and an older save loads. From 1.4.0, the legends: there is never a second one of any; a wanderer leaves a place, travels a road unseen and arrives; one appears when a player comes near and keeps its wounds when it is put away and brought back; the Sword Saint's lesson counts blows and ends with the gift; a gift is given once only; a beaten legend withdraws and returns after the set days; the Hero counts kills made beside him; the Sage takes exactly three crystals; the Smith has his four trades; the Sovereign's bursting rings hurt his enemy and spare a bystander; the fall of the Horde's lord weakens every camp and raises standing; all of it survives a restart. From 1.3.0: a war is declared at the set standing and ends in a truce; an army finds its way along the roads to the nearest enemy place, marches unseen and lays siege; an unwatched siege wears both sides down and can be given up; a place that falls changes holder, garrison and guards, exiles its lord, gets the victor's standard, and sends refugees down a road away from the victor; a retaken place gets its lord back; all of it survives a restart, and a save from before 1.3.0 loads. At the gate: the soldiers really stand there and fight one another, deaths count, a player who helps is thanked and paid. With a stand-in for Tensura: spells are paid from the land and then the caster, nobody is drained to nothing, a dry sorcerer does not cast, rest restores, training teaches each nation's skills without costing magicules, each skill does what the list above says, a blow with aura costs 150. From 1.2.0: a road is worked out the same every time, starts and ends at the gates, goes round the places it joins and has no gaps; it is laid in the mod's blocks, cobbled by a gate and earth beyond; a block somebody placed in its way is left alone, a tree is felled, water gets a railed bridge; lamps, a milestone and a signpost with the right words; places, roads and travellers survive a restart; a place is joined only to what lies within reach; a place the game generated is noticed by someone near it. Travellers: an unwatched caravan arrives after a fitting time and both nations grow richer; a patrol turns at the middle and comes home; enemies send only patrols; a lost caravan weakens its nation and strengthens the camp; a caravan in the flesh is a merchant with goods, two guards and a donkey on a lead; raiders come for the merchant; a player who kills them is thanked, paid and noted by the guild; **the caravan really walks its stretch of road and arrives**; a traveller left over from before a restart is removed. Older tests cover the people, standing, guild, camps, the nine places and the eight nations.

**Run with the real Tensura (2.0.1.3) on a test server:** the mod started beside it, and its start-up check found every Tensura name it uses: **all 68 items, 27 creatures, EP, races, magicules, aura and skills**. For 1.4.0, beside the real Tensura: all six legends were stood up, every skill they are meant to know was really learnt (read back from Tensura's list), and all fifteen gift skills were really taught to a stand-in player. Two things learnt there: Tensura will not teach a skill to someone with too few magicules, so the mod lends the pupil magicules for the moment of learning and puts back exactly what they had (checked: 50 before, 50 after); and **Tensura itself makes a creature hit harder and take more the more EP it has**, so beside Tensura the legends are far stronger than without it (the Sovereign's attack read 115 instead of 40, his health 1,150 instead of 1,000). For 1.3.0, also beside the real Tensura: every nation's soldiers really learnt their skills (read back from Tensura's own list), kept their 4,000 magicules and 2,000 aura, a captain had 24,000 EP, a sorcerer's magicules were really spent, drawn from the land and restored, the skills changed attack and armour as listed, and Tensura counted our people as human-like. I also learnt there that Tensura gives every creature all of its resistance skills by itself, and that learning a skill costs the learner magicules (the mod puts those back). That check runs on every server start and writes one line to the log beginning `Tensura check:`. Also seen there: Tensura gives our people EP from the mod's files (as read back: a townsperson 800, a soldier 6,000, a head of a nation 250,000, the Horde's raiders 2,700 to 22,000); Tensura's goblins, dwarves, unicorn, pegasus, cattledeer and hover lizards took their places in the capital, Ironhold, Evergrove and the den; **a Fangmarch caravan led a Tensura cattledeer on its lead, and five of Tensura's giant ants came at it.**

**Seen in a real game, in pictures** (an ordinary new world, no other mods): the game placed all nine kinds of place. For 1.2.0: standing by a citadel, the world noticed it, surveyed for 14 seconds and laid three roads (to a capital 333 blocks off, a town 416 and Ironhold 626); the signposts by the gate, the cobbles by the wall, the trodden road across fields and through birch forest, a bridge with joined rails and a lamp over a bay, a caravan of Valemont walking the road (in two runs it moved 11 and 3 blocks in 5 seconds), and raiders running at it. When I followed the road to the capital, the capital was surveyed in its turn and built two more roads.

**Seen in pictures for 1.3.0:** an army of Brightmoor on a road through a forest; fourteen of them before Valemont's citadel with its defenders in the gate; the citadel fallen and held by Brightmoor with its standard by the gate. The refugees set out (the log counted five on the road) but my camera was pointed the wrong way, so there is no picture of them.

**Territories beside the real Tensura (2.0.1.3):** an Ancient pack of each of the six kinds was stood up on a test server. Every one came out as Tensura's creatures, and the leaders really had about eight times their kind's EP: the Knight Spider Broodmother 75,544 EP (a Black Spider has 6,324) with 432 health and a blow of 34; the Direwolf Alpha 31,456 EP; the Ant Queen 37,896; the Blade Tiger Pridelord 96,512 with 486 health; the Tempest Serpent 78,392; the Armoursaurus Old Bull 42,544. (Tensura rolls each creature's EP a little differently every time, so a second run gave slightly different numbers. Tensura's direwolves also come in sizes of Tensura's own choosing: in the second run the Alpha came out a larger kind, with 346 health and a blow of 32.)

**Seen in pictures for 1.5.0** (without Tensura, so with the plain game's spiders and wolves): a den, an Ancient brood with its outsized leader, a Young wolf pack.

**Not seen or not tried (1.5.0):**

- **Nobody has walked into a territory as a real player.** Whether nine Black Spiders and a Knight Spider with 432 health is a good fight or a wall, whether packs are too common at four squares in ten, and whether the rewards are right: yours to say. All of these are settings or one number each.
- **How Tensura's creatures behave as a pack.** I placed them and measured them. I did not watch them for long: whether Tensura's direwolves, ants and tigers attack players on sight, fight each other, or fight the town guards who pass is not known. Tensura may also tame or evolve some of them by its own rules.
- **The pack staying home.** A stray is walked back and, past 48 blocks out, put back in the middle; that was not watched over time.
- **Discovery in a real world.** The rule for where territories lie is tested; a player finding one by walking was not (the pictures used the operator command).
- **Territories in a world that already has builds.** A territory can come into being on land a player built on, if it is 220 blocks from any of the mod's towns. The den only changes wild ground, but the monsters will be there. `/guild territories` shows where they are; say if you want a way to remove one.
- The den is small and plain (earth and bones). The first picture spot I tried turned out to be a cave mouth, so a den can end up at the bottom of a hole.

**Seen in pictures for 1.4.0:** the six legends side by side (made to stand still for it: left alone, the Hero and the Sword Saint went straight for the Horde's lord, as they should), and the Sovereign's marked rings under an iron golem.

**Not seen or not tried (1.4.0):**

- **Nobody has met or fought a legend as a real player.** The lesson, the duel and the Horde's lord were run by the test with a stand-in. Whether 12 blows on the Sword Saint is too easy, whether the Sovereign is fair to dodge, whether the Horde's lord with 660 health is a slog: yours to say. Beside Tensura they hit much harder (see above), and a duel with the Sovereign there may be beyond anyone who is not far along.
- **A gift given to a real player's Tensura.** The skills were taught to a stand-in player on the server; the skill appearing in a real player's skill screen was not seen.
- **How often you run into one.** Wanderers move every few days along the roads between places somebody has visited; in a world with few known places they will be hard to find. `/guild legends where` is there for that.
- Where exactly the Sage and the Smith stand inside their halls (beside their nation's head) was not photographed.
- **The Smith's prices and enchantments** are guesses, and enchantments on Tensura's katanas and armour were not tried beside the real Tensura.
- **The voices and sounds by ear.** The 19 new lines were read back by a machine; one was misheard, reworded and then matched.

**Not seen or not tried (1.3.0):**

- **A war from start to finish in a real world.** Each step is tested; a whole war over many game days, with its pace, was never watched. How often wars break out, how long sieges last and who wins are my guesses. Too much war or too little: tell me, or change `warTension` and `warDays`.
- **A real player in a siege.** The fight was photographed, not fought. Whether five against four feels like a battle, and whether the rewards are too much, is yours to say.
- **A real war beside the real Tensura.** Soldiers were stood up beside it and measured; a siege was not fought there. In particular the aura blow and self-regeneration were not watched in a real fight beside it.
- **What else Tensura does with `human_like`.** I know it counts such deaths; if it does something unwanted with our townsfolk, say so and I will take them out.
- The banners on a taken citadel's walls keep the old nation's colour; only the standard by the gate is the victor's.
- In the siege picture a stray raider chief from a nearby war camp walked into the battle. That is the world being lively, but it shows a camp close to a place can meddle in a siege.
- **The new voices and horns by ear.** The 14 new lines were read back by a machine and matched.

**Not seen or not tried (earlier versions):**

- Anything **moving**: people going about their day, guards and raiders fighting, the chief's cleave and charge. The rules are tested; whether a fight feels fair is yours to say.
- **A real player** trading, using a notice board, or being judged. The tests use a stand-in player.
- **World generation beside Tensura** (which changes the Overworld's biomes through TerraBlender) **or the rest of the pack.** The places are tied to the game's own biomes; in a biome another mod adds, they will not appear. Whether they still turn up often enough in your world is unknown.
- The picture run counted 23 of a town's 26 people and 14 of Ironhold's 17. The tests count all of them, so I believe the rest were in parts of the place the game had not loaded yet, but I did not prove it.
- Ordinary trees grow on the capital's lawns, and a place on a slope is cut into the hillside on one side. Both are how the game beds a building into its ground.
- **The voices by ear.** Every line was read back by a machine and matched; I cannot hear how they sound.
- Shaders and resource packs.
- **A long journey.** A caravan was watched for a few seconds, not for a whole road. If its leader makes no headway for 15 seconds (a cliff, a hole) the party is moved 12 blocks on, which should get it past most things; how often that happens on mountains is unknown. A road goes straight up whatever slope lies in its way: on steep ground it will be a staircase of single blocks, and on a cliff it will simply have a cliff in it.
- **A real player** meeting travellers, trading with a caravan, or fighting off an ambush. The fight's outcome was tested with a stand-in player.
- **How busy the roads feel.** The numbers (one party a road, a one in four chance each minute) are my guess.
- **The hitch while a place is surveyed** was not measured on a big modded server. Each of the six looks took under a second here.
- **A war camp can stand right beside another place** (in the picture world one was 60 blocks from the citadel's wall), which makes every road out of that place dangerous until the camp is broken. That may be more than you want; say so and I will keep camps further off.
- I cannot hear, so nothing new was added for the ear in this version.
- **The prices of Tensura's goods are my guesses.** I know what the items are, not what they are worth to a player in your pack. Tell me what is too cheap or too dear.
- **Tensura's animals inside the new places, over time.** They were seen arriving, not living there: whether a pegasus stays in its paddock or a hover lizard in its pen for days is untried.
- The citadel in the picture world stood on a hill, and the ground outside its south wall rose nearly as high as the wall.

## Roadmap: what the design asks for that is not built yet

In the order I would build it. Say which matters most. (Done so far: 1.0.0 the first three nations, the guild and the Horde; 1.1.0 Valemont, Solenne, Evergrove and Fangmarch; 1.2.0 roads and travellers; 1.3.0 war; 1.4.0 legends; 1.5.0 monster territories; 1.6.0 the Labyrinth and dungeons; 1.7.0 the villains of its halls; 1.8.0 the wild creatures.)

1. **A fuller guild**: escort, delivery and rescue work, parties of adventurers you can meet in the field and hire, exams for a rank.
2. **Economy**: prices that move with supply, regional scarcity, caravans that can be robbed.
3. **Training and unarmed combat** tied to Tensura's skills.
4. **Smaller settlements** (hamlets, farms, watchtowers, shrines) and bigger capitals.

Also offered, not built: **more to the Labyrinth** (traps, keys and locked doors, floors with a theme of their own such as flooded or burning, a guild board of Labyrinth work), and **each nation's buildings in blocks of its own** (the places are still built of the game's blocks; the roads are the first thing made of ours). Caravans that can be robbed, and escort work for the guild, belong to the economy and guild items above.

## Building it

From this folder: `gradle runGametest build --no-daemon -q`. Art is drawn by `tools/make_art.py` (Venice), sounds by `tools/make_sounds.py` (ElevenLabs), and `tools/make_assets.py` turns the drawings into the game's pictures and writes every data file. To release: bump `mod_version` in `gradle.properties` and run `./release.sh`.
