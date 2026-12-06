# Psycho Tensura Living Armor

A Fabric mod for Minecraft 1.21.1, made for The Psychos server. It adds a playable race to [Tensura: Reincarnated](https://modrinth.com/mod/tensura-reincarnated): the **Living Armor**, a spirit with no flesh whose worn armor is its body. It can be worn by a willing player, raises spare suits of armor into soldiers, commands them as a legion, and grows through five stages into one of two awakened forms, with a Unique Skill and a choice of two Ultimate Skills.

It needs Tensura: Reincarnated (written against 2.0.1.3), ManasCore, Architectury and Fabric API, which the pack has. **Every player needs the jar**, as well as the server.

![Constructs, the raising and legion screens, the empty suit, a bare spirit, the orders wheel and the final choice](release/preview.png)

This mod replaces the Living Armor that used to be inside Tensura Skill Extras (removed there in 2.0.0). Nothing is carried over: it is a new race under a new name, and the old arts and combos are gone.

## Becoming one

The Living Armor is on Tensura's race selection screen (the mod adds it to Tensura's race lists the first time the server starts, and says so in the log). By hand: `/tensura edit race <player> set psycho_living_armor:living_armor true`.

A new Living Armor is given a suit of chainmail to live in.

## Your armor is your body (Armor Vessel)

- The armor you wear protects you as usual, and your spirit adds a share on top (10% at first, 30% and more later).
- Every missing piece makes blows land 10% harder. A nearly broken piece counts half.
- With **no armor at all** your core is exposed: blows land up to twice as hard, and at the first two stages your spiritual health seeps away (never to death by itself; you get two minutes' grace after dying). From Arcane Armor Lord on you can roam as a light, quick bare spirit instead.
- A young spirit is slowed by heavy armor; from Arcane Armor Lord on it is not.
- Other players see you as a suit of armor with nobody inside, and a faint spirit where a piece is missing.
- You are a spiritual lifeform to Tensura (no blood, and its own resistances by stage).

## The stages

| Stage | EP to evolve | Constructs / command | Orders reach | Takes of a wearer's blows | Also needed |
| --- | --- | --- | --- | --- | --- |
| Living Armor | start | 1 / 2 | 16 blocks | 15% | |
| Enchanted Armor | 20,000 | 3 / 6 | 24 | 20% | 400 damage dealt yourself, 40 taken for others, 5 for raising and commanding |
| Dread Armor | 140,000 | 6 / 15 | 32 | 25% | 5 strong foes felled, 60 kills by your constructs, the Rite of Steel (4 enchanted armor pieces given up) |
| Arcane Armor Lord | 400,000 | 12 / 32 | 48 | 30% | 250 kills by your constructs, 1,500 damage taken in a wearer's place |
| Sovereign Armor | 800,000 | 24 / 72 | 64 | 35% | 3 bosses, 3 veteran constructs |
| Abyssal Armor Sovereign | Tensura's True Demon Lord awakening | 24 / 84 | 72 | 35% | |
| Celestial Armor Sovereign | Tensura's True Hero awakening | 24 / 76 | 72 | 45% | |

Evolving is done on Tensura's own evolution screen. `/livingarmor progress` shows where you stand on everything that is not EP, and `/livingarmor offer` gives up the enchanted armor piece in your hand for the Rite of Steel (the piece is destroyed).

The awakened form follows Tensura's own awakening: a Sovereign Armor that becomes a True Demon Lord is **Abyssal** (harder blows, constructs that harm the soul, a Domain that slows foes), one that becomes a True Hero is **Celestial** (takes more for others, sturdier constructs, a Domain that mends allies, and it cleanses its wearer's ailments).

## Being worn (Symbiotic Possession)

Look at a player and press **K** (or use the skill). They are asked in chat and must click **[YES]**. Then:

- you ride inside them (the game's spectator view, turned freely with your own mouse) and see a small panel with their health, yours, and your arts;
- you take your stage's share of every blow on them **before it lands**, paid from your own health and magicules, and add a little protection of your own (capped at 30%);
- from Enchanted Armor on, the enchantments of the armor you wear are lent to them;
- keys 1 to 5 while worn: **Barrier**, **Give** (magicules to the wearer), **Guard** (take 80% for 4 seconds), **Warn** (says how many foes are near and where), **Leave**. Sneaking also steps out.

It ends when either of you leaves or dies, when you run out of magicules, when you are nearly broken (you then rest 30 seconds), when the wearer changes dimension, or when an operator runs `/livingarmor dispel <player>`. The wearer takes you off with `/livingarmor off`. One armor per wearer.

While worn you may use Tensura skills of the kinds listed in the settings (`skillTypesWhileWorn`: intrinsic, common and extra by default; unique and ultimate skills are off unless you add them).

## Constructs (Armor Animation)

Press **H**: pick a helmet, chestplate, leggings and boots from your pack, and if you like a weapon and an off-hand item. The screen shows what the construct would be (health, armor, attack, EP, what it costs to raise and to keep, and how much of your command it takes) before you confirm. **The equipment is consumed**: it becomes the construct, and is destroyed with it if it falls. It never drops.

- A construct's strength comes from the real numbers of its pieces: their armor, toughness, damage, enchantments, wear, and Tensura gear's own power. Iron is weak, enchanted netherite is strong, and stronger ones take more of your command.
- Killing a construct gives nobody EP or souls, and Tensura's naming cannot be used on them (rename them on the legion screen).
- Constructs cost magicules to raise and a little every second to keep. One that is starved weakens and then goes dormant.
- They are your allies to Tensura and never attack you or your team. They are only ever set on another player by your own order, where the server allows players to fight, and not at all if the `mayAttackPlayers` setting is switched off.
- When you log out they go dormant after a minute; they are kept by the server, not by the chunk, so they are not lost when the area unloads.

### Orders

**`** (the key under Esc), held, opens the orders wheel; **J** opens the legion screen, where constructs are selected (also several at once, or by squad), named, rested and woken, released, and taken to the Workshop. Every order also has a key of its own you can bind.

Follow, Hold, Guard, Assist, Flee, Recall; stances Attack, Defend, Passive; Focus on what you point at; Front and Rear; Attach to the ally you point at (they are asked, and wear the construct as you would be worn) and Detach. Orders only reach as far as your stage's range.

From **Dread Armor**: roles (Guardian, Vanguard, Duelist, Marksman, Spellbound Armor, Sentinel; Legion Commander at Sovereign), formations (Escort, Circle, Skirmish, Shield Wall, Wedge, Battle Line), and **Emergency Recall**, which pulls every construct in hearing to your side for magicules. A Legion Commander leads up to six others near it: they hear your orders through it and move faster.

Constructs earn standing by fighting (veterans see further).

### The Workshop

From the legion screen (Forge): repair a construct's pieces with matching materials and magicules, mend its body, swap a piece for a better one from your pack (the old piece is destroyed), give it its role, and refill its magicules. Not within 10 seconds of a fight.

## Skills

Race skills, learnt by stage: Armor Vessel, Symbiotic Possession, Armor Animation, Command, Emergency Recall (Dread), Sovereign's Domain (Sovereign).

**Sovereign's Domain**: a ring on the ground reaching 24 blocks out from where you stand, for up to a minute. Inside it your constructs share their foes, move faster and are refilled, your Guardians and Sentinels stand firmer, and every foe inside is shown to you. It costs 10% of your magicules to raise and more each second, and falls if you leave it, run dry, or lose a tenth of your spiritual health to one blow. `/livingarmor domain end` lets it fall.

**Armorer** (Unique Skill): learnt by an Enchanted Armor or later that has done 8 repairs or replacements and 25 raisings and construct kills. By hand: Analyze Equipment, Spiritual Imbuement, Spiritual Repair. Always at work: Armor Manipulation (orders reach further, a lighter vessel), Shared Armament (a wearer gets more of your enchantments), Tactical Network (constructs share their foes), Parallel Command (one more construct and more command).

**The Ultimate Skill**: Tensura itself has no Ultimate Skills in this version; these two are this mod's own. An awakened Living Armor that has **mastered Armorer** is told so, and `/livingarmor ascend` opens the choice. It is made once and cannot be taken back (the button must be pressed twice).

- **Hephaestus**, Lord of the Divine Forge: strong constructs are kept for less, raising and repairs cost less, more command and reach, more dormant constructs woken quickly and cheaply, and Shared Perception (see what your constructs fight).
- **Aegis**, Lord of Eternal Protection: Absolute Guard (for a few seconds almost nothing reaches the one you guard), Spiritual Sanctuary (a field where your side takes less and mends), you take more of your wearer's blows for less, the magicules you give go half as far again, a killing blow on your wearer is taken whole (rarely, at great cost), and constructs your allies wear take more for them.

## Commands

| Command | What |
| --- | --- |
| `/livingarmor yes`, `/livingarmor no` | Answer an offer to be worn (the chat buttons run these). |
| `/livingarmor off` | Take off the armor you wear. |
| `/livingarmor progress` | Your progress towards the next stage and Armorer. |
| `/livingarmor offer` | Rite of Steel: give up the enchanted armor piece in your hand. |
| `/livingarmor ascend` | Choose your Ultimate Skill, when it is open to you. |
| `/livingarmor domain end` | Let your domain fall. |
| `/livingarmor dispel <player>` | Operators: end any wearing that player is part of. |

## Settings

`config/psycho_living_armor.json` in the server folder, made on the first start. Every number in this page is in it: each stage's body, limits and costs (`stages`), what evolving asks (`evolving`), the roles (`roles`), being worn (`worn`), constructs (`legion`), the Workshop (`forge`), `armorer`, `paths`, `ultimate`, `domain`, `commander`, and the vessel's rules at the end. Edit and restart the server. **All of them are first guesses that no real game has tried.**

## What is not in it

Read against the design this mod was built from, these are **not built**:

- armor parts floating apart at the late stages, and marks on the ground showing a formation's places;
- your own arm in first person still shows your skin, not empty armor (others see you rightly);
- a resistance to disease (Tensura has none; its abnormal-condition resistance is given instead);
- constructs cannot be named with Tensura's naming (on purpose: it would be a way to farm EP);
- any Tensura skill at all while worn: only the kinds allowed in the settings.

Anything else in the design that this page does not describe should be taken as not built.

## What was and was not tried

Tried: 27 automatic tests on a test server **with the real Tensura 2.0.1.3 loaded** (the race and its stages, the vessel's rules, raising from exactly the named items and refusing forged requests, strength by equipment, death destroying the equipment, limits, every order, targeting, saving and restarting, dormancy, the arithmetic of taking blows, every way a wearing ends, repairs, the evolutions' needs, Armorer, both awakened paths, both Ultimate Skills, the domain, the commander, and 24 constructs at once: the mod's own work was 0.03 thousandths of a second a tick). The screens, the empty suit, a wearing, a domain and the final choice were seen in a real game window, single-player, also at a small window size. It also ran beside Tensura Skill Extras 2.0.0.

**Never tried**: two real players (the YES/NO buttons between two people, the wearer's and the armor's view at the same moment), a real dedicated server, the pack's other mods, armor from mods other than Tensura, Sodium and Iris with the empty-suit drawing, shader packs, and whether any number is fair. The 19 sounds were made by ElevenLabs and have not been heard by anyone.

## Installing

1. Put the jar from [`release/`](release/) in the pack's `mods` folder (the one you share).
2. Restart the server from the launcher's Server tab.
3. Players get it the next time they press Play.

The Psychos launcher (0.35.0 and newer) offers this mod's later versions under Share → Check for updates, once the pack has it.
