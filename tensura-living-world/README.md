# Tensura: Living World

A Fabric mod for Minecraft 1.21.1 that puts nations, towns, people, a guild and a war into the Overworld, built to sit on top of **Tensura: Reincarnated**. It also runs without Tensura (it then deals in emeralds and ordinary goods).

**Every player needs this jar** (it adds creatures, blocks and an item).

This is **milestone 2** (version 1.1.0: four more nations with their seats) of a much larger design. What is in it is listed first; what is planned and not yet built is at the end, so nobody goes looking for something that is not there.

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
| `guardsSpare` | Tensura's peaceful folk | creatures guards never attack |

## What was tested, and what was not

**Tested on a test server (9 automatic tests, all passing):** every kind of person and raider exists with its picture, voice and files; EP and race are read through Tensura's names (against a stand-in with the same names); standing moves, echoes to friends and enemies, and survives a restart; a world saved by 1.0.0 (five nations) loads into 1.1.0 (eight) with nothing lost; each race's welcome; every nation's shops have goods; guild work is taken, done, paid, and rank stops without proof; the brute's shield; a camp falling with its chief and ending with its drum; all nine places raised and their people, heads, watch, shops, boards, chests, bells, stair and fires counted, with nobody standing in a wall.

**Run with the real Tensura (2.0.1.3) on a test server:** the mod started beside it, and its start-up check found every Tensura name it uses: **all 62 items, 27 creatures, EP and races**. That check runs on every server start and writes one line to the log beginning `Tensura check:`; if a Tensura update ever renames something, that line says what is missing. Also seen there: Tensura gives our people EP from the mod's files (as read back from Tensura: a townsperson 800, a soldier 6,000, a head of a nation 250,000, the Horde's raiders 2,700 to 22,000), so killing them feeds Tensura's own growth rules; and Tensura's own goblins, dwarves, unicorn, pegasus, cattledeer and hover lizards really took their places in the capital, Ironhold, Evergrove and the den.

**Seen in a real game, in pictures** (an ordinary new world, no other mods): the game itself placed all nine kinds of place, the four new ones each with its full count of people; each from above and from the ground (the citadel's keep, throne, drill yard and houses; the cathedral's front, nave, hospice and stall; Evergrove's tree, platform, pool, school and bowyer; the den's gate, ring, hall and pens); every kind of person and raider in a line.

**Not seen or not tried:**

- Anything **moving**: people going about their day, guards and raiders fighting, the chief's cleave and charge. The rules are tested; whether a fight feels fair is yours to say.
- **A real player** trading, using a notice board, or being judged. The tests use a stand-in player.
- **World generation beside Tensura** (which changes the Overworld's biomes through TerraBlender) **or the rest of the pack.** The places are tied to the game's own biomes; in a biome another mod adds, they will not appear. Whether they still turn up often enough in your world is unknown.
- The picture run counted 23 of a town's 26 people and 14 of Ironhold's 17. The tests count all of them, so I believe the rest were in parts of the place the game had not loaded yet, but I did not prove it.
- Ordinary trees grow on the capital's lawns, and a place on a slope is cut into the hillside on one side. Both are how the game beds a building into its ground.
- **The voices by ear.** Every line was read back by a machine and matched; I cannot hear how they sound.
- Shaders and resource packs.
- **The prices of Tensura's goods are my guesses.** I know what the items are, not what they are worth to a player in your pack. Tell me what is too cheap or too dear.
- **Tensura's animals inside the new places, over time.** They were seen arriving, not living there: whether a pegasus stays in its paddock or a hover lizard in its pen for days is untried.
- The citadel in the picture world stood on a hill, and the ground outside its south wall rose nearly as high as the wall.

## Roadmap: what the design asks for that is not built yet

In the order I would build it. Say which matters most. (Done so far: 1.0.0 the first three nations, the guild and the Horde; 1.1.0 Valemont, Solenne, Evergrove and Fangmarch.)

1. **Roads** between places, with caravans, patrols and encounters that really travel them.
2. **War that is fought**: armies that march, sieges, towns that change hands, refugees. Today nations only move in standing and in the news, and only the Horde holds ground.
3. **Legendary characters**: rare, persistent, one of each in a world. Under our own names unless you say otherwise.
4. **Monster ecology**: territories for Tensura's own monsters with a leader whose death changes the territory, and evolution over time.
5. **A fuller guild**: escort, delivery and rescue work, parties of adventurers you can meet in the field and hire, exams for a rank.
6. **Economy**: prices that move with supply, regional scarcity, caravans that can be robbed.
7. **Training and unarmed combat** tied to Tensura's skills.
8. **Dungeons, and the hundred-floor labyrinth** (the design itself says: later).
9. **Smaller settlements** (hamlets, farms, watchtowers, shrines) and bigger capitals.

## Building it

From this folder: `gradle runGametest build --no-daemon -q`. Art is drawn by `tools/make_art.py` (Venice), sounds by `tools/make_sounds.py` (ElevenLabs), and `tools/make_assets.py` turns the drawings into the game's pictures and writes every data file. To release: bump `mod_version` in `gradle.properties` and run `./release.sh`.
