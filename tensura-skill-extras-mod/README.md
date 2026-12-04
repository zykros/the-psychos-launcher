# Tensura Skill Extras

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server. It adds to [Tensura: Reincarnated](https://modrinth.com/mod/tensura-reincarnated):

- a new race, the **Living Armor**, which other players can wear, with five evolutions and five skills of its own (below);
- two skills that **only slimes have**, the plain Slime and everything it evolves into (Metal Slime, Demon Slime, God Slime):

- **Energy Regeneration** is a switch. While it is on, 5% of your maximum Aura and 5% of your maximum Magicules come back every second (10% once the skill is mastered), on top of what Tensura gives everyone. So an empty slime is full again in about 20 seconds, however much it can hold. It costs nothing to keep on, and it starts switched on. It rests while you are holding an Aura Pressure.
- **Aura Pressure** is held. Put it in a skill slot and hold its key: an aura of blue fire with pink edges bursts out around you and a glowing ring on the ground shows how far it reaches. The longer you hold, the bigger it grows (3 blocks to 12 over 30 seconds) and the slower everything alive inside it moves, other players included, until after 15 seconds nothing inside can move or jump at all. It drinks your Aura every second: 10 at first, rising to 30 at full size, the same for every slime however much Aura they have. It ends when you let go or run dry, and then needs 10 seconds before it can be used again (5 once mastered). Whoever walks out of the ring, or is left behind when it ends, gets their speed back at once. ![the aura just unleashed, and at full size at night with Solas Shader](release/aura-preview.png)

A slime gets both skills by itself: within a few seconds of joining, or of becoming a slime. Anyone who is not a slime cannot keep them: a player who stops being a slime, or is handed one of these skills some other way, loses it within a few seconds.

## The Living Armor

A suit of armour with a soul and nobody inside. It is on Tensura's own race selection screen, beside Slime, Harpy and the rest (the last one in the list: step back twice from the first race). ![the Living Armor on the race selection screen](release/living-armor-preview.png)

On its own it is tough, heavy and slow, hard to knock back, with armour of its own, little Aura and a deep well of Magicules. It is born with Tensura's Body Armor. What it is for is being worn.

**Being worn.** Look at a player within 5 blocks and press Tensura's **race ability key**. They get a message with **[YES]** and **[NO]** to click, and 30 seconds to answer; nobody is ever worn on without saying yes. Once worn:

- You ride inside them: unseen, untouchable, seeing what they see, going where they go. **Sneak to step out** (or `/livingarmor leave`). The wearer can throw you off with **[Take off]** or `/livingarmor remove`.
- **The wearer wears you, and everyone sees it**: your form's armour is drawn over them, its eyes and seams faintly alight and slowly breathing. ![the six forms on a wearer, and the red aura of a Blood Transfusion; the lower row is under Solas Shader](release/living-armor-forms.png)
- **What the wearer gets is a share of your own body**: so much of your armour, toughness, health, attack and footing. A stronger armour (better gear, Tensura's buffs, a higher form) gives more. Each form's shares and downsides are in the table below.
- **You pay Magicules every second**, a share of your maximum, and get none back by yourself while worn. When you cannot pay, **your wearer pays instead, three times over**, and is told. When neither can, your skills switch off, and if even the wearing cannot be paid for you fall off. Nobody is hurt or emptied by it. Unworn, you get half a percent of your maximum back every second.
- **You share Aura**: every second your two pools are put together and dealt back out, so both of you are as full as each other.
- **You share blows, and take them harder**: part of every hit on the wearer is taken off it and lands on you instead, half as hard again. Beaten down to two hearts you **break**: you fall off and must rest a minute before you can be worn again.
- It ends if either of you dies, leaves, changes dimension, or you stop being a Living Armor.

**The forms.** Everyone starts as a Living Armor and then chooses a branch in Tensura's Evolution screen:

```
Living Armor ──┬── Guardian Armor ── Fortress Armor ──┐
               │                                      ├── Sovereign Armor
               └── Cursed Armor ──── Berserker Armor ─┘
```

| Form | Its own body | The wearer gets, of that body | The price | Magicules a second | To evolve into it |
| --- | --- | --- | --- | --- | --- |
| Living Armor | 30 health, 12 armour | 50% of its armour and toughness, 15% of its health | 5% slower; you take 20% of every hit | 0.3% | the starting form |
| Guardian Armor | 40 health, 20 armour, 8 toughness | 50% of armour and toughness, 20% of health, 40% of footing | 10% slower; you take 35% | 0.3% | 10,000 EP and 20 minutes worn |
| Fortress Armor | 80 health, 26 armour, 12 toughness | 60% of armour, 65% of toughness, 20% of health, 75% of footing, and **a blow that would kill them breaks you instead** | 20% slower, jumps 20% lower; you take 50% | 0.4% | 100,000 EP and 60 minutes worn |
| Cursed Armor | 30 health, 10 armour, 6 attack | 40% of armour, 50% of attack, 10% faster attacks | the wearer has a fifth less health; you take only 10% | 0.3% | 10,000 EP and 20 minutes worn |
| Berserker Armor | 50 health, 12 armour, 10 attack | 35% of armour, 70% of attack, 20% faster attacks, 10% faster on foot, healed by 10% of the damage they deal | the wearer has two fifths less health and burns 0.5% of their Aura a second; you take only 10% | 0.4% | 100,000 EP and 60 minutes worn |
| Sovereign Armor | 140 health, 30 armour, 12 toughness, 8 attack | 55% of armour, 65% of toughness, 12% of health, 40% of attack, 75% of footing, 10% faster attacks, and its life-saving | 10% slower; you take 30% | 0.5% | 1,000,000 EP, 180 minutes worn, and an awakening (true demon lord or true hero) |

"Magicules a second" is a share of the armour's own maximum. Whatever share of a hit you take, you take it half as hard again. "Minutes worn" is counted over the armour's whole life and carries through its evolutions.

**The arts: skills you use from inside your wearer.** Put one in a skill slot in Tensura's skill screen and press that slot's key while worn (unworn, it only tells you it needs a wearer). Each lights your armour in its own colour for everyone to see, has its own sound, costs a share of your maximum Magicules (your wearer pays three times over if you cannot), and then must wait.

| Art | What it does | Colour | Magicules | Wait | Learnt by |
| --- | --- | --- | --- | --- | --- |
| **Blood Transfusion** (hold) | every second you give up 5% of your own health and your wearer is healed by it; it stops when they are whole or you are nearly broken | red | 0.1% a second | 5 s | being worn once |
| **Empower** | your wearer's next blow within 6 seconds does extra damage: three times your own attack, and throws its target back. It is theirs to land | gold | 2% | 12 s | 5,000 EP |
| **Bulwark** | for 5 seconds you take every hit for your wearer | blue | 4% | 30 s | 15 minutes worn |
| **Aura Burst** | everything within 6 blocks of your wearer, but their own side, is thrown back, hurt (1.5 times your attack) and slowed for 3 seconds | violet | 4% | 20 s | 20,000 EP |
| **Retribution** | for 6 seconds whoever strikes your wearer takes 30% of the blow back | orange | 3% | 25 s | taking 500 damage for your wearers |
| **Purge** | your wearer's harmful effects and flames are stripped away, and for 4 seconds they are 30% faster | white | 3% | 30 s | being put on 25 times |

**Combos.** Use the second within 5 seconds of the first and both of you see "Combo!":

- **Bulwark, then Aura Burst: Fortress Nova.** The burst reaches twice as far and holds still everything it hits for two seconds.
- **Retribution, then Bulwark: Iron Maiden.** While the Bulwark lasts, twice as much of each blow is thrown back, and the Retribution lasts as long as it.
- **Empower, landed by your wearer, then Blood Transfusion: Vampiric Edge.** For four seconds the transfusion heals your wearer and costs you no health. It only opens if your wearer really lands the empowered blow.

**The support skills.** Five switches in Tensura's skill screen. While one is on and you are worn it helps your wearer and costs a share of your Magicules every second, on top of the wearing; unworn it costs nothing. They are learnt along the way too.

| Skill | While on and worn | Magicules a second | Learnt by |
| --- | --- | --- | --- |
| Reinforce | the wearer gets a further 30% of your armour and toughness | 0.1% | reaching 2,000 EP |
| Mend | the wearer gets back 3% of your maximum health every second | 0.2% | reaching 10,000 EP |
| Overdrive | the wearer is 15% faster on foot and attacks 15% faster | 0.3% | reaching 50,000 EP |
| Soul Bond | the wearer gets 2% of their maximum Aura back every second | 0.15% | being put on 10 times |
| Aegis | 15% of every hit on the wearer does not land at all | 0.25% | spending 30 minutes worn in all |

A mastered skill or art costs a quarter less. A wearing counts as "put on" once it has lasted a second. `/livingarmor progress` shows how far along you are. Somebody who stops being a Living Armor loses all of these within a few seconds.

To give the race by hand: `/tensura edit race <player> set tensura_skill_extras:living_armor true`.

## Possession battles

For the daemon races' **Possession** (and the Possession magic). In Tensura itself a mob can only be possessed when it is nearly dead or has under a quarter of your EP, which in practice means the ordinary game's mobs. With this mod, what happens when you press Possession at a mob depends on its EP against yours:

| The mob's EP | What happens |
| --- | --- |
| under half of yours | possessed at once, as before |
| from half up to twice yours | **a battle of wills**, in turns |
| over twice yours, or a boss | cannot be possessed |

It works on Tensura's mobs and on any other mod's mobs that Tensura gives EP to. Bosses are whatever Tensura and the mods themselves mark as bosses or as not possessable. Spirits and daemons still cannot be possessed (Tensura: they have no body to take), and possessing another player or going back to your own body follow Tensura's own rules.

![The battle screen](release/possession-battle.png)

**The battle.** You and the mob each have a Will of 100. The mob stands still and nothing from outside can hurt either of you. Each turn you pick one of four moves, then the mob strikes back. You have 10 seconds to pick, or Guard is picked for you.

- **Soul Strike**: wears the mob's Will down.
- **Drain**: a smaller blow that gives half of it back to your Will.
- **Guard**: halves the mob's next blow.
- **Possess**: the attempt. The button shows its chance. It grows as the mob's Will falls and is lower the more EP the mob has against yours. A mob with no Will left cannot resist.

**Music** (1.6.0). A battle has its own theme: it starts when the battle screen opens, takes the place of the game's own music, loops for as long as the battle lasts and stops when it ends. A win ends on a short fanfare. Only the player in the battle hears it, and its loudness is the game's **Music** slider (Options, Music & Sounds), so with music turned off there is none. The theme and the fanfare were made for this mod with ElevenLabs' music maker.

A mob you hurt first starts with that much less Will (at half health, half its Will), so beating it down before you try still helps. An equal mob is an even fight; one with twice your EP hits hard and resists hard.

**Winning** possesses the mob exactly as Tensura's Possession does. **Losing** (your Will runs out, or you give up with Esc pressed twice) throws you back, costs 20% of your greatest magicules and spiritual health (never your last), turns the mob on you, and Possession cannot be used for 60 seconds. If the mob dies or you are parted, the battle just stops at no cost.

Good to know: Tensura writes "Ability activation failed." in chat as the battle begins (that is its own message for a possession that did not happen yet), and being out of your body drains magicules the whole time, as always in Tensura, so a long battle is costly.

## Installing

Unlike Psycho Tokens, **every player needs this mod**, not just the server, because Tensura lists its skills on each player's own game. The Psychos launcher's sync does that for you:

1. Put the jar from [`release/`](release/) in the pack's `mods` folder (the one you share).
2. Restart the server from the launcher's Server tab.
3. Players get it the next time they press Play.

On the first start with version 1.3.0 or newer, the mod adds the Living Armor to Tensura's race lists and says so in the server log.

It needs Tensura: Reincarnated and Fabric API, which the pack already has. It was written against Tensura 2.0.1.3 and ManasCore 4.0.0.2, the versions in Slimes Adventure 1.13.4. Its tests also pass with Tensura 2.0.1.5. Without Tensura installed it does nothing.

## Settings

Version 1.4.1 fixes the worn armour showing as a plain white figure in some games (seen with shader and speed-up mods): its light is now drawn the ordinary way a glowing mob's is. Nothing else changed.

`config/tensura_skill_extras.json` in the server folder is created the first time the server starts with the mod. Edit it and restart the server. An older version's file is brought up to date by itself. Version 1.4.0 made everything the Living Armor gives and costs a percentage, so a 1.3.0 file's forms and skills, which were plain numbers, are replaced by the new ones below (anything else you set is kept).

| Setting | Meaning |
| --- | --- |
| `auraRegenPercent` | With Energy Regeneration on, this percentage of the slime's maximum Aura comes back every second. |
| `magiculeRegenPercent` | The same for Magicules. |
| `masteredRegenMultiplier` | Both percentages are multiplied by this once the skill is mastered. |
| `pressureStartRadius` | How far Aura Pressure reaches the moment it is unleashed, in blocks. |
| `pressureMaxRadius` | How far it reaches at full size (64 at most). |
| `pressureGrowSeconds` | How long the key must be held for it to reach full size. |
| `pressureStopSeconds` | How long the key must be held before everything inside stands still. |
| `pressureCostStart` | How much Aura it costs each second when just unleashed. A plain number, not a share of the user's Aura. |
| `pressureCostFull` | How much it costs each second at full size. |
| `pressureCooldownSeconds` | The wait before it can be used again. |
| `pressureCooldownSecondsMastered` | The same once the skill is mastered. |
| `armorRange` | How near a Living Armor must be to the player it asks to wear it, in blocks. |
| `armorRequestSeconds` | How long that player has to answer. |
| `armorBreakHealth` | The armour breaks when the blows it takes for its wearer leave it at this much health or less (4 is two hearts). |
| `armorBreakCooldownSeconds` | How long a broken armour must rest. |
| `armorHitMultiplier` | A worn armour takes its share of each hit this many times over (1.5: half as hard again). |
| `armorWearerPaysTimes` | How many times over the wearer pays when the armour is out of Magicules (3). |
| `armorRestPercent` | An armour that is not worn gets this percentage of its maximum Magicules back every second (0.5). |
| `armorComboSeconds` | How soon the second art must follow the first for a combo (5). |
| `possessionInstantBelow` | A mob with under this many times your EP is possessed at once (0.5). |
| `possessionBattleUpTo` | A mob with up to this many times your EP is fought for in a battle; stronger ones cannot be possessed (2). 0 switches all of this off and leaves Tensura's own rule. |
| `possessionTurnSeconds` | Time to choose a move before Guard is chosen for you (10). |
| `possessionLossPercent` | What losing a battle costs, as a percentage of greatest Magicules and spiritual health (20). |
| `possessionCooldownSeconds` | How long Possession is locked after a lost battle (60). |
| `livingArmor`, `guardianArmor`, `fortressArmor`, `cursedArmor`, `berserkerArmor`, `sovereignArmor` | One block for each form. What the wearer gets, as percentages of the armour's own body: `armorPercent`, `toughnessPercent`, `healthPercent`, `attackPercent`, `knockbackPercent`. What wearing does to the wearer's own numbers (a minus is a downside): `wearerHealthPercent`, `wearerAttackSpeedPercent`, `wearerSpeedPercent`, `wearerJumpPercent`, `wearerLifestealPercent`, `savesWearersLife`. What it costs: `damageSharePercent`, `magiculeDrainPercent` (of the armour's maximum, a second), `wearerAuraDrainPercent`. The form's own body: `minAura`, `maxAura`, `minMagicule`, `maxMagicule`, `ownHealth`, `ownArmor`, `ownToughness`, `ownAttack`, `ownSpeed`, `ownKnockbackResistance`. What evolving into it takes: `evolveEP`, `evolveWornMinutes`. |
| `reinforce`, `mend`, `overdrive`, `soulBond`, `aegis` | One block for each support skill: `magiculeCostPercent` a second, how it is learnt (`needEP`, `needTimesWorn`, `needWornMinutes`; 0 means not needed) and how much it does (`amount`, and `amount2` for the second number of Reinforce and Overdrive). |
| `transfusion`, `empower`, `bulwark`, `auraBurst`, `retribution`, `purge` | One block for each art: `magiculeCostPercent` a use (a second, for Blood Transfusion), `cooldownSeconds`, how it is learnt (`needEP`, `needTimesWorn`, `needWornMinutes`, `needDamageTaken`), and what it does (`amount`, `amount2`, `seconds`: in the order the table above gives them). |
| `armorAddedToRaceList` | Set by the mod once it has added the Living Armor to Tensura's race lists (`config/tensura/reincarnation_config`). To take the race off the selection screen, remove it from the lists there; the mod will not put it back. |

## Good to know

- While worn, a Living Armor is in the game's spectator mode with its view set to the wearer; that is what makes it unseen and untouchable. It is put back in the mode it was in when the wearing ends, and when it next joins if the server stopped without warning.
- A blow that kills the wearer outright is not shared (there is nothing left to give back), except by the forms that save a life.
- The wearer does not see the armour on themselves in first person (the game does not draw your own body), and the armour player sees it only in third person (F5). Everyone else sees it.
- Aura Burst and a Fortress Nova spare the wearer's own team (the game's teams); other players near are hit.
- The body stats of a form are read when the server starts: after changing them in the settings, restart.

- Aura Pressure stops movement, not fighting: a monster held still can still hit whoever stands next to it.
- It weighs on everything alive except its user, spectators and armour stands. That includes the user's own pets and friends, and bosses.
- A mastered Aura Pressure costs a quarter less Aura.
- Because the cost is a plain number, a strong slime with a great deal of Aura can hold it for a very long time: a young slime with 400 Aura lasts about 35 seconds, a Metal Slime with 3000 a couple of minutes, a Demon Slime for hours. Raise `pressureCostStart` and `pressureCostFull` if that is too much.
- The aura is drawn as two pictures (a flame that always faces whoever looks at it, and a ring on the ground) plus a little coloured dust. Since 1.2.0 the flame is a five-second animation made with Venice AI from a description of the anime's aura (before that it was calculated). It shows under shader packs too (checked with Iris and Solas Shader): strongest at night, paler by day, where a faint pale band can show across it at the height of the horizon.
- Its user sees mostly the ring and a blue tint: the flame is for everyone else.
