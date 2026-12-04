# Psycho Tensura Shaders

An anime-look shader pack for Minecraft 1.21.1 with Iris, made for The Psychos' server. It turns the game into a painted scene: ink outlines, light in clean bands, big white clouds on a deep blue sky, clear turquoise water, a soft glow over everything, and a night sky full of stars.

Since 1.1.0 it has two styles, chosen in the pack's options under Look → Style. **Soft** (the default) is gentle and natural, close to Solas Shader: smooth light, soft shadows, a pale sky and hazy distance. **Anime** is the painted look described below, with ink outlines and banded light. The night sky and its creatures are the same in both.

![Solas on the left, the Soft style on the right](release/near-solas.jpg)

![The pack by day, with a sky whale, at sunset, at night, over water and in the Nether](release/look.jpg)

Solas Shader (left) and this pack (right), the same spot at the same time:

![Solas beside this pack](release/beside-solas.jpg)

## What it does

- **Ink outlines** round blocks, creatures and the hand, fading with distance and going lightly on leaves and grass.
- **Cel shading**: sunlight falls in bands with a crisp shadow edge; shade is tinted blue-violet, torchlight is warm.
- **A painted sky**: flat-toned cumulus clouds in three tones, pink and orange at sunset, grey in rain.
- **A night sky full of stars**: four layers of twinkling stars, a pink and blue river of stars, shooting stars, a large moon with its phases.
- **Star pictures**: four constellations each night, a different four every night, out of twelve: a slime, a whirl, a throwing star, a great blade, a butterfly, a straw hat, a dragon coiling through stars, a curved sword, a magic circle, a pair of wings, an apple, a crescent holding a star. They are our own drawings that anime fans will know the feel of; no show's logo or character is copied.
- **Creatures in the sky**: now and then a serpent dragon, a winged dragon, a phoenix, a sky whale, a pegasus or a griffin crosses the sky. They are LARGE and pass in front of the clouds. Each is a real flying animation (wings beating down and up, legs, tail and body moving; `release/creatures.gif` shows the six), and it rises, sinks and tips its nose as it goes; sometimes one or two smaller ones follow behind. They are pictures in the sky only: nothing can reach, hit or be hurt by them. They always move, even where the sun stands still. Each player's game picks its own, so two players do not see the same one. How often they come and how big they are can be set in the pack's options (Sky).
- **Water**: clear in the shallows, deep blue further out, a white foam line at the shore, sparkles on the sun's path, the sky and the land mirrored in it.
- **Glow**: lava, lanterns, torches, glowstone and glowing eyes bleed light; a dreamy haze softens bright scenes; shafts of sunlight.
- **Plants and leaves sway** in the wind, more in rain.
- **The Nether and the End** have their own light.

Everything can be switched off or tuned in Options → Video Settings → Shader Packs → Shader Pack Settings (four ready-made levels: Low, Medium, High, Ultra).

## Installing

1. Download `PsychoTensuraShaders-1.2.1.zip` from `release/`.
2. Put the zip, as it is, in the game folder's `shaderpacks` folder. For the whole server: put it in the shared pack's `shaderpacks` folder and The Psychos launcher gives it to every player on their next Play.
3. In the game: Options → Video Settings → Shader Packs, pick it, Apply. Each player picks it once.

It needs Iris (the pack already has it). Players without it are not affected.

## What has and has not been tried

Tried, in a real game here (Iris 1.8.8, Sodium 0.6.13, Minecraft 1.21.1), by taking pictures: day, sunset, night, rain, water, lights, creatures, the hand, the Nether, the End, and the released zip itself.

Not tried, and the owner's to say:

- **Speed.** This environment has no graphics card, so how fast the pack runs is unknown. It should be lighter than a realistic pack, but nobody has measured it. If it is slow: choose Low or Medium, or lower Shadow sharpness.
- **Movement.** Only still pictures were seen, some of them seconds apart: the creatures were seen at different points of their wing beat and of their way across the sky, but nothing was watched running. Swaying plants, moving water and twinkling were never watched.
- **Other mods and resource packs.** None of the server's 125 mods was in the test game. Blocks of the owner's own mods are listed for glow and sway by name (`shaders/block.properties`), unchecked.
- **Other graphics cards.** Shader packs sometimes fail on one maker's cards and not another's; only one (software) renderer was tried.
- Known: a few sparks over Nether lava still draw dark; a wing beat squeezes the picture rather than truly flapping.

## For whoever works on it

- `shaders/program/*.glsl` is the real code; `shaders/lib/` what they share. The many small `.vsh`/`.fsh` files (and `world-1`, `world1`) are written by `tools/make_programs.py`: never edit them.
- `tools/make_constellations.py` writes the star pictures; `tools/make_creatures.py` has Venice draw the creatures and builds `shaders/textures/creatures.png`.
- `shot/` is a small game with Iris that photographs the pack by a script (`shot/shoot.sh`, see `Shot.java`); it reloads the pack whenever `shot/run/script.txt` changes.
- To release: change `version=` in `shaders/pack.properties`, run `./release.sh`, update this file, commit and push.

## Versions

- **1.2.0**: the sky creatures are animated: Venice turned each drawing into a short flying loop, and the sky plays its frames, instead of squeezing one still picture. They bob, tilt, and sometimes fly in twos or threes, and no longer stand still when a server's day does not move. Also: a beam (beacon, Psycho Token) is laid over the sky behind it and is never darker than it; in the Soft style creatures get a thin soft shadow round them ("Creature edges") and firmer shading, so a phantom the colour of the dusk does not melt into it; far water no longer mirrors the bright horizon as a white band.
- **1.2.1**: fixes a mistake of 1.2.0: creatures that a mod draws in the see-through way (Tensura's Beast Gnome and many others) came out pale, washed over with the sky's colour, as if half-transparent. They are solid and their own colour again, and are lit like other creatures. Seen with the real Tensura in the test game.

- **1.1.0**: a new **Style** setting (options, Look). **Soft** is now the default and is tuned to sit close to Solas: smooth light, soft shadows, a pale periwinkle sky that melts into a milky horizon, soft cotton clouds, pink hazy sunsets, a darker night, no ink lines. **Anime** is the look of 1.0: ink outlines, banded light, deep blue sky, painted clouds. Stars, constellations and the sky creatures are in both. `release/near-solas.jpg` shows Solas (left) beside the Soft style (right). It was matched by eye from pictures of the same scenes; none of Solas's code is used.

- **1.0.1**: clouds redone after the owner's picture of them (no more stripes near the horizon, no thin threads, crisp puffy edges instead of blur); the flying creatures are about three times larger, fly in front of the clouds, and have a size setting; the glow round very bright things (such as the Psycho Token's beam) is narrower, so a beam no longer turns into a wide pale column.
- **1.0.0**: the first version.
