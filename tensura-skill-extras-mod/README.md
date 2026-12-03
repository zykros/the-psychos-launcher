# Tensura Skill Extras

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server. It adds to [Tensura: Reincarnated](https://modrinth.com/mod/tensura-reincarnated):

- a new race, the **Living Armor**, which other players can wear, with five evolutions and five skills of its own (below);
- two skills that **only slimes have**, the plain Slime and everything it evolves into (Metal Slime, Demon Slime, God Slime):

- **Energy Regeneration** is a switch. While it is on, 5% of your maximum Aura and 5% of your maximum Magicules come back every second (10% once the skill is mastered), on top of what Tensura gives everyone. So an empty slime is full again in about 20 seconds, however much it can hold. It costs nothing to keep on, and it starts switched on. It rests while you are holding an Aura Pressure.
- **Aura Pressure** is held. Put it in a skill slot and hold its key: an aura of blue fire with pink edges bursts out around you and a glowing ring on the ground shows how far it reaches. The longer you hold, the bigger it grows (3 blocks to 12 over 30 seconds) and the slower everything alive inside it moves, other players included, until after 15 seconds nothing inside can move or jump at all. It drinks your Aura every second: 10 at first, rising to 30 at full size, the same for every slime however much Aura they have. It ends when you let go or run dry, and then needs 10 seconds before it can be used again (5 once mastered). Whoever walks out of the ring, or is left behind when it ends, gets their speed back at once. ![the aura just unleashed, and at full size at night with Solas Shader](release/aura-preview.png)

A slime gets both skills by itself: within a few seconds of joining, or of becoming a slime. Anyone who is not a slime cannot keep them: a player who stops being a slime, or is handed one of these skills some other way, loses it within a few seconds.

## The Living Armor

A suit of armour with a soul and nobody inside. It is on Tensura's own race selection screen, beside Slime, Harpy and the rest (the last one in the list: step back twice from the first race). ![the Living Armor on the race selection screen](release/living-armor-preview.png)

On its own it is tough, heavy and slow, hard to knock back, with little Aura and a deep well of Magicules. It is born with Tensura's Body Armor. What it is for is being worn.

**Being worn.** Look at a player within 5 blocks and press Tensura's **race ability key**. They get a message with **[YES]** and **[NO]** to click, and 30 seconds to answer; nobody is ever worn on without saying yes. Once worn:

- You ride inside them: unseen, untouchable, seeing what they see, going where they go. **Sneak to step out** (or `/livingarmor leave`). The wearer can throw you off with **[Take off]** or `/livingarmor remove`.
- The wearer gets your form's bonuses and its downsides (table below).
- **You pay Magicules every second**, and get none back by yourself while worn. When you cannot pay, **your wearer pays instead, three times over**, and is told. When neither can, your skills switch off, and if even the wearing cannot be paid for you fall off. Nobody is hurt or emptied by it.
- **You share Aura**: every second your two pools are put together and dealt back out, so both of you are as full as each other.
- **You share blows**: part of every hit on the wearer lands on you instead. Beaten down to two hearts you **break**: you fall off and must rest a minute before you can be worn again.
- It ends if either of you dies, leaves, changes dimension, or you stop being a Living Armor.

**The forms.** Everyone starts as a Living Armor and then chooses a branch in Tensura's Evolution screen:

```
Living Armor ──┬── Guardian Armor ── Fortress Armor ──┐
               │                                      ├── Sovereign Armor
               └── Cursed Armor ──── Berserker Armor ─┘
```

| Form | The wearer gets | The price | Magicules a second | To evolve into it |
| --- | --- | --- | --- | --- |
| Living Armor | +6 armour, +4 health | 5% slower; you take 20% of every hit | 5 | the starting form |
| Guardian Armor | +10 armour, +4 toughness, +8 health, harder to knock back | 10% slower; you take 35% | 10 | 10,000 EP and 20 minutes worn |
| Fortress Armor | +16 armour, +8 toughness, +16 health, very hard to knock back, and **a blow that would kill them breaks you instead** | 20% slower, jumps 20% lower; you take 50% | 20 | 100,000 EP and 60 minutes worn |
| Cursed Armor | +3 attack, 10% faster attacks, +4 armour | the wearer has 4 less health; you take only 10% | 10 | 10,000 EP and 20 minutes worn |
| Berserker Armor | +7 attack, 20% faster attacks, 10% faster on foot, healed by 10% of the damage they deal | the wearer has 8 less health and burns 5 Aura a second; you take only 10% | 20 | 100,000 EP and 60 minutes worn |
| Sovereign Armor | the Fortress's defence and life-saving with the Cursed's attack, and no price in health | 10% slower; you take 30% | 40 | 1,000,000 EP, 180 minutes worn, and an awakening (true demon lord or true hero) |

"Minutes worn" is counted over the armour's whole life and carries through its evolutions.

**The skills.** Only a Living Armor has these, and it is not born with them: each is learnt along the way, within a few seconds of reaching its mark. Each is a switch in Tensura's skill screen. While it is on and you are worn it helps your wearer and costs Magicules every second, on top of the wearing; unworn it costs nothing. A mastered skill costs a quarter less. `/livingarmor progress` shows how far along you are.

| Skill | While on and worn | Magicules a second | Learnt by |
| --- | --- | --- | --- |
| Reinforce | the wearer has 4 more armour and 2 more toughness | 5 | reaching 2,000 EP |
| Mend | the wearer gets 1 health back every second | 10 | reaching 10,000 EP |
| Overdrive | the wearer is 15% faster on foot and attacks 15% faster | 15 | reaching 50,000 EP |
| Soul Bond | the wearer gets 2% of their maximum Aura back every second | 8 | being put on 10 times |
| Aegis | 15% of every hit on the wearer does not land at all | 12 | spending 30 minutes worn in all |

A wearing counts as "put on" once it has lasted a second. Somebody who stops being a Living Armor loses these skills within a few seconds.

To give the race by hand: `/tensura edit race <player> set tensura_skill_extras:living_armor true`.

## Installing

Unlike Psycho Tokens, **every player needs this mod**, not just the server, because Tensura lists its skills on each player's own game. The Psychos launcher's sync does that for you:

1. Put the jar from [`release/`](release/) in the pack's `mods` folder (the one you share).
2. Restart the server from the launcher's Server tab.
3. Players get it the next time they press Play.

On the first start with version 1.3.0 or newer, the mod adds the Living Armor to Tensura's race lists and says so in the server log.

It needs Tensura: Reincarnated and Fabric API, which the pack already has. It was written against Tensura 2.0.1.3 and ManasCore 4.0.0.2, the versions in Slimes Adventure 1.13.4. Its tests also pass with Tensura 2.0.1.5. Without Tensura installed it does nothing.

## Settings

`config/tensura_skill_extras.json` in the server folder is created the first time the server starts with the mod. Edit it and restart the server. A file made by version 1.0.0 is brought up to date by itself: it gets the slower pace, and the old cost and bonus settings are replaced by the ones below.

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
| `armorWearerPaysTimes` | How many times over the wearer pays when the armour is out of Magicules (3). |
| `livingArmor`, `guardianArmor`, `fortressArmor`, `cursedArmor`, `berserkerArmor`, `sovereignArmor` | One block of numbers for each form: what the wearer gets (`wearerArmor`, `wearerToughness`, `wearerHealth`, `wearerKnockbackResistance`, `wearerAttack`, and the percentages `wearerAttackSpeedPercent`, `wearerSpeedPercent`, `wearerJumpPercent`, `wearerLifestealPercent`; a minus is a downside), `savesWearersLife`, what it costs (`damageSharePercent`, `magiculeDrain`, `wearerAuraDrain`), the form's own body (`minAura`, `maxAura`, `minMagicule`, `maxMagicule`, `ownHealth`, `ownAttack`, `ownSpeed`, `ownKnockbackResistance`) and what evolving into it takes (`evolveEP`, `evolveWornMinutes`). |
| `reinforce`, `mend`, `overdrive`, `soulBond`, `aegis` | One block for each skill: `magiculeCost` a second, how it is learnt (`needEP`, `needTimesWorn`, `needWornMinutes`; 0 means not needed) and how much it does (`amount`, and `amount2` for the second number of Reinforce and Overdrive). |
| `armorAddedToRaceList` | Set by the mod once it has added the Living Armor to Tensura's race lists (`config/tensura/reincarnation_config`). To take the race off the selection screen, remove it from the lists there; the mod will not put it back. |

## Good to know

- While worn, a Living Armor is in the game's spectator mode with its view set to the wearer; that is what makes it unseen and untouchable. It is put back in the mode it was in when the wearing ends, and when it next joins if the server stopped without warning.
- A blow that kills the wearer outright is not shared (there is nothing left to give back), except by the forms that save a life.
- The body stats of a form are read when the server starts: after changing them in the settings, restart.

- Aura Pressure stops movement, not fighting: a monster held still can still hit whoever stands next to it.
- It weighs on everything alive except its user, spectators and armour stands. That includes the user's own pets and friends, and bosses.
- A mastered Aura Pressure costs a quarter less Aura.
- Because the cost is a plain number, a strong slime with a great deal of Aura can hold it for a very long time: a young slime with 400 Aura lasts about 35 seconds, a Metal Slime with 3000 a couple of minutes, a Demon Slime for hours. Raise `pressureCostStart` and `pressureCostFull` if that is too much.
- The aura is drawn as two pictures (a flame that always faces whoever looks at it, and a ring on the ground) plus a little coloured dust. Since 1.2.0 the flame is a five-second animation made with Venice AI from a description of the anime's aura (before that it was calculated). It shows under shader packs too (checked with Iris and Solas Shader): strongest at night, paler by day, where a faint pale band can show across it at the height of the horizon.
- Its user sees mostly the ring and a blue tint: the flame is for everyone else.
