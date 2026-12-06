# Tensura Skill Extras

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server. It adds to [Tensura: Reincarnated](https://modrinth.com/mod/tensura-reincarnated):

- turn-based **possession battles** (below);
- two skills that **only slimes have**, the plain Slime and everything it evolves into (Metal Slime, Demon Slime, God Slime):

- **Energy Regeneration** is a switch. While it is on, 5% of your maximum Aura and 5% of your maximum Magicules come back every second (10% once the skill is mastered), on top of what Tensura gives everyone. So an empty slime is full again in about 20 seconds, however much it can hold. It costs nothing to keep on, and it starts switched on. It rests while you are holding an Aura Pressure.
- **Aura Pressure** is held. Put it in a skill slot and hold its key: an aura of blue fire with pink edges bursts out around you and a glowing ring on the ground shows how far it reaches. The longer you hold, the bigger it grows (3 blocks to 12 over 30 seconds) and the slower everything alive inside it moves, other players included, until after 15 seconds nothing inside can move or jump at all. It drinks your Aura every second: 10 at first, rising to 30 at full size, the same for every slime however much Aura they have. It ends when you let go or run dry, and then needs 10 seconds before it can be used again (5 once mastered). Whoever walks out of the ring, or is left behind when it ends, gets their speed back at once. ![the aura just unleashed, and at full size at night with Solas Shader](release/aura-preview.png)

**Version 2.0.0: the Living Armor has left this mod.** It is now a mod of its own, rebuilt from nothing: [Psycho Tensura Living Armor](../psycho-tensura-living-armor/). The old race, its five evolutions, its skills, arts and combos are gone from here, and a player is not turned into the new race. What happens to someone who was an old Living Armor:

- they join as normal, are made a **human** within a few seconds and are told why in chat (the old armor skills are dropped by Tensura itself, with a harmless "Failed to load skill instance" line in the server log for each; that part was read in Tensura's code, not watched);
- to become something else, the new Living Armor included, they use Tensura's reset scroll, or an operator runs `/tensura edit race <player> set <race> true`;
- one who was saved while being worn (in spectator mode) is put back in their own game mode;
- the old race is taken off Tensura's race selection lists.

**Keep this mod in the pack while any such player might still come back.** Tensura throws a player out on joining, every time, if their saved race does not exist at all; this mod keeps the six old race names alive, empty, for exactly that reason.

A slime gets both skills by itself: within a few seconds of joining, or of becoming a slime. Anyone who is not a slime cannot keep them: a player who stops being a slime, or is handed one of these skills some other way, loses it within a few seconds.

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

It needs Tensura: Reincarnated and Fabric API, which the pack already has. It was written against Tensura 2.0.1.3 and ManasCore 4.0.0.2, the versions in Slimes Adventure 1.13.4. Its tests also pass with Tensura 2.0.1.5. Without Tensura installed it does nothing.

## Settings

`config/tensura_skill_extras.json` in the server folder is created the first time the server starts with the mod. Edit it and restart the server. An older version's file is brought up to date by itself. The old Living Armor settings in a file from before 2.0.0 are dropped the next time the server starts; everything else you set is kept.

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
| `possessionInstantBelow` | A mob with under this many times your EP is possessed at once (0.5). |
| `possessionBattleUpTo` | A mob with up to this many times your EP is fought for in a battle; stronger ones cannot be possessed (2). 0 switches all of this off and leaves Tensura's own rule. |
| `possessionTurnSeconds` | Time to choose a move before Guard is chosen for you (10). |
| `possessionLossPercent` | What losing a battle costs, as a percentage of greatest Magicules and spiritual health (20). |
| `possessionCooldownSeconds` | How long Possession is locked after a lost battle (60). |

## Good to know

- Aura Pressure stops movement, not fighting: a monster held still can still hit whoever stands next to it.
- It weighs on everything alive except its user, spectators and armour stands. That includes the user's own pets and friends, and bosses.
- A mastered Aura Pressure costs a quarter less Aura.
- Because the cost is a plain number, a strong slime with a great deal of Aura can hold it for a very long time: a young slime with 400 Aura lasts about 35 seconds, a Metal Slime with 3000 a couple of minutes, a Demon Slime for hours. Raise `pressureCostStart` and `pressureCostFull` if that is too much.
- The aura is drawn as two pictures (a flame that always faces whoever looks at it, and a ring on the ground) plus a little coloured dust. Since 1.2.0 the flame is a five-second animation made with Venice AI from a description of the anime's aura (before that it was calculated). It shows under shader packs too (checked with Iris and Solas Shader): strongest at night, paler by day, where a faint pale band can show across it at the height of the horizon.
- Its user sees mostly the ring and a blue tint: the flame is for everyone else.
