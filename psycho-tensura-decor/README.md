# Psycho Tensura Decor

A Fabric mod for Minecraft 1.21.1 with blocks to **build and furnish a village**, in the look of the cosy
monster-nation town of a Tensura pack, with natural, weathered surfaces: log cabins, tiled and thatched roofs, timbered plaster, paper screens,
lanterns, signs, tables, benches you can really sit on, planters, a fountain.

It adds blocks, so **every player needs the jar**, as well as the server. It needs Fabric API and nothing else;
it works with or without Tensura.

Download: `release/psycho-tensura-decor-1.2.0.jar`
(<https://github.com/zykros/the-psychos-launcher/raw/main/psycho-tensura-decor/release/psycho-tensura-decor-1.2.0.jar>)

![A cabin built with the mod](release/cabin.png)

![Inside it](release/inside.png)

## How to get the blocks

- **Creative:** they have their own tab, "Psycho Tensura Decor".
- **Survival:** make a **Carpenter's Bench** (two sticks over four planks, any wood):

  ```
  stick  stick
  plank  plank
  plank  plank
  ```

  Put it down and use it. It works like a stonecutter: put a material in, pick what to make of it.
  (A vanilla stonecutter offers the same choices.)

| Put in | You can make |
| --- | --- |
| Any planks | Cabin planks and dark cabin planks (with stairs, slabs and railings), cabin log wall, wooden shingles (stairs, slabs), crate, keg, chest of drawers, scroll shelf, table, low table, bench, stump stool, chair, three signposts, three wall signs, barrel planters, window flower box, sword rack |
| Any log | Cabin log wall |
| Cobblestone and other stone | Flagstone, river stone, village bricks (each with stairs and slabs; the last two with walls), hearth, chimney, fountain |
| Clay, calcite or white terracotta | Plaster, and four kinds of timbered plaster (also made from plaster) |
| Any terracotta | Blue and red roof tiles (stairs, slabs) |
| Hay bale | Thatch (stairs, slabs), tatami, tatami mats |
| Any wool | Floor cushions, striped awnings, door curtain |
| Any leaves | Hedge, flowering hedge |
| Lantern | Paper lantern, red festival lantern, street lamp |
| Amethyst block or glowstone | Magic crystal lamp |
| Glass | Cabin windows |
| Paper | Shoji screens |
| Iron or copper ingot | Wind chime |
| Slime block | Slime statue |

## What some of them do

- **Cabin window:** right-click to swing it open or shut. The glass is real glass: you can see through it.
- **Shoji screen:** right-click to slide it aside and walk through; click again to shut it. It slides towards the
  side of the block you pointed at when you put it down. Screens (or windows) stacked on top of each other open
  and shut together, so two screens make one sliding door.
- **Bench, stump stool, chair, floor cushions:** right-click to sit. Sneak to get up. One player a seat.
- **Paper lantern, festival lantern, crystal lamp:** stand on a block or hang under one, like the game's own
  lantern, and give full light. They glow with a slow flicker.
- **Wind chime:** rings now and then by itself (more often in rain), and when you click it.
- **Fountain:** its water moves, splashes and trickles.
- **Chimney:** smokes. **Hearth:** burns, crackles and gives light (it does not set anything on fire).
- **Slime statue:** glows a little, and squishes when you poke it.
- **Wall signs, flower box, sword rack:** fix to the side of the block you click.
- **Door curtain (noren):** you walk straight through it.
- **Signs:** the writing is made-up runes; there are three (inn, smithy, shop).

## What was and was not tried

Tried here, on a test server and in a real game client run off-screen: every block is registered with its item,
name, drop, model and pictures; every block can be made; shapes turn with the block; sitting (one to a seat, and
the seat goes when the bench is broken); windows and screens opening, a tall screen as one door; lights; a cabin and yard built of the blocks and photographed by day,
by night and from inside.

Not tried: the mod in the real pack beside its 125 other mods; the Carpenter's Bench window opened by a real
player's hand (it is the game's own stonecutter window, and the recipes behind it were checked); the look under
shaders or a resource pack; the sounds, which nobody here can hear (they were made by ElevenLabs from written
descriptions).

## Versions

- **1.2.0**: windows open, shoji screens slide, and window glass is see-through, at the owner's request. Windows and
  screens are no longer panes that join round corners: each is a flat panel facing the way you put it down.
  **Windows and screens already placed in a world may end up facing north and shut**; break and replace any that
  now sit sideways in their wall.

- **1.1.0**: a natural look instead of a drawn one, at the owner's request. Every surface was redrawn as a real,
  weathered material (uneven boards, mossy stone, chipped roof tiles, hand-trowelled plaster). A wall of one block
  no longer repeats the same picture: the game picks among four versions of it by where the block stands. Timbers
  are hand-hewn, with no edge quite straight. Tables, benches, chairs, stools and planters are built of mismatched
  boards, logs of different thickness and uneven bushes. Nothing about how the blocks work changed, and worlds
  built with 1.0.0 keep everything.
- **1.0.0**: the first version.

## Where the art and sounds come from

The surfaces were drawn by Venice AI from written descriptions (`tools/make_art.py`), then cut to 64 pixels a
block and built into models by `tools/make_assets.py`, which also draws the simpler pictures itself (windows,
screens, runes, timbers, the slime). The sounds were made by ElevenLabs (`tools/make_sounds.py`).
