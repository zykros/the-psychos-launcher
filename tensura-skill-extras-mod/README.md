# Tensura Skill Extras

A small Fabric mod for Minecraft 1.21.1, made for The Psychos server. It adds two skills to [Tensura: Reincarnated](https://modrinth.com/mod/tensura-reincarnated) that **only slimes have**: the plain Slime and everything it evolves into (Metal Slime, Demon Slime, God Slime).

- **Energy Regeneration** is a switch. While it is on, 5% of your maximum Aura and 5% of your maximum Magicules come back every second (10% once the skill is mastered), on top of what Tensura gives everyone. So an empty slime is full again in about 20 seconds, however much it can hold. It costs nothing to keep on, and it starts switched on. It rests while you are holding an Aura Pressure.
- **Aura Pressure** is held. Put it in a skill slot and hold its key: an aura of blue fire with pink edges bursts out around you and a glowing ring on the ground shows how far it reaches. The longer you hold, the bigger it grows (3 blocks to 12 over 30 seconds) and the slower everything alive inside it moves, other players included, until after 15 seconds nothing inside can move or jump at all. It drinks your Aura every second: 10 at first, rising to 30 at full size, the same for every slime however much Aura they have. It ends when you let go or run dry, and then needs 10 seconds before it can be used again (5 once mastered). Whoever walks out of the ring, or is left behind when it ends, gets their speed back at once. ![the aura just unleashed, and at full size at night with Solas Shader](release/aura-preview.png)

A slime gets both skills by itself: within a few seconds of joining, or of becoming a slime. Anyone who is not a slime cannot keep them: a player who stops being a slime, or is handed one of these skills some other way, loses it within a few seconds.

## Installing

Unlike Psycho Tokens, **every player needs this mod**, not just the server, because Tensura lists its skills on each player's own game. The Psychos launcher's sync does that for you:

1. Put the jar from [`release/`](release/) in the pack's `mods` folder (the one you share).
2. Restart the server from the launcher's Server tab.
3. Players get it the next time they press Play.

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

## Good to know

- Aura Pressure stops movement, not fighting: a monster held still can still hit whoever stands next to it.
- It weighs on everything alive except its user, spectators and armour stands. That includes the user's own pets and friends, and bosses.
- A mastered Aura Pressure costs a quarter less Aura.
- Because the cost is a plain number, a strong slime with a great deal of Aura can hold it for a very long time: a young slime with 400 Aura lasts about 35 seconds, a Metal Slime with 3000 a couple of minutes, a Demon Slime for hours. Raise `pressureCostStart` and `pressureCostFull` if that is too much.
- The aura is drawn as two pictures (a flame that always faces whoever looks at it, and a ring on the ground) plus a little coloured dust. Since 1.2.0 the flame is a five-second animation made with Venice AI from a description of the anime's aura (before that it was calculated). It shows under shader packs too (checked with Iris and Solas Shader): strongest at night, paler by day, where a faint pale band can show across it at the height of the horizon.
- Its user sees mostly the ring and a blue tint: the flame is for everyone else.
