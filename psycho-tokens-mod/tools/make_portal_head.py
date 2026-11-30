#!/usr/bin/env python3
"""Draws the Psycho Portal's open-mouthed head: the purple Psycho face with
its mouth wide open on a turning abyss. Writes the animated texture (one
frame under another, with its .mcmeta) into the mod's resources.

Run from psycho-tokens-mod/:  python3 tools/make_portal_head.py
"""
import math
import random
from PIL import Image

SIZE, FRAMES = 64, 24          # pixels a side; frames in one turn of the abyss
K = SIZE // 16                 # the face is drawn on a 16-pixel grid, like the other items
OUT = "src/main/resources/assets/psychotokens/textures/item/psycho_portal_open"

RIM, SKIN, DARK, TOOTH = (146, 52, 190, 255), (206, 101, 255, 255), (17, 11, 20, 255), (255, 250, 240, 255)
FACE = [
    "..AAAAAAAAAAAA..",
    ".ABBBBBBBBBBBBA.",
    "ABBBBBBBBBBBBBBA",
    "ABBCCCBBBBCBCBBA",
    "ABBCCCBBBBBCBBBA",
    "ABBCCCBBBBCBCBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    "ABBBBBBBBBBBBBBA",
    ".ABBBBBBBBBBBBA.",
    "..AAAAAAAAAAAA..",
]
COLOURS = {"A": RIM, "B": SKIN, "C": DARK}

# The mouth, in 64-pixel coordinates: wide, and tall enough to walk into.
X0, X1, Y0, Y1 = 2 * K + 2, 14 * K - 3, 7 * K + 1, 15 * K - 2
CX, CY = (X0 + X1) / 2, (Y0 + Y1) / 2
TOOTH_W, TOOTH_H = 6, 5

random.seed(7701)
STARS = [(random.randint(X0 + 3, X1 - 3), random.randint(Y0 + 6, Y1 - 6), random.randrange(FRAMES)) for _ in range(14)]


def in_mouth(x, y):
    """Inside the rounded mouth opening."""
    if not (X0 <= x <= X1 and Y0 <= y <= Y1):
        return False
    corner = 5
    for cx, cy in ((X0 + corner, Y0 + corner), (X1 - corner, Y0 + corner), (X0 + corner, Y1 - corner), (X1 - corner, Y1 - corner)):
        if (x < X0 + corner or x > X1 - corner) and (y < Y0 + corner or y > Y1 - corner):
            if abs(x - cx) <= corner and abs(y - cy) <= corner and (x - cx) ** 2 + (y - cy) ** 2 > corner ** 2 + 2:
                return False
    return True


def tooth(x, y):
    """Jagged teeth along the top and bottom of the mouth."""
    along = (x - X0 - 2) % TOOTH_W
    reach = TOOTH_H - abs(along - TOOTH_W / 2 + 0.5) * 2 * TOOTH_H / TOOTH_W
    return y - Y0 < reach or Y1 - y < reach


def abyss(x, y, frame):
    """A slow whirl of purple falling into black, with a few stars."""
    dx, dy = (x - CX) / ((X1 - X0) / 2), (y - CY) / ((Y1 - Y0) / 2)
    r = math.hypot(dx, dy)
    turn = 2 * math.pi * frame / FRAMES
    arms = 0.5 + 0.5 * math.sin(3 * math.atan2(dy, dx) - 7 * math.log(r + 0.12) + turn)
    glow = max(0.0, min(1.0, (r - 0.12) * 1.25)) * (0.25 + 0.75 * arms ** 2)
    red, green, blue = 150 * glow, 40 * glow, 235 * glow
    if arms > 0.93 and r > 0.3:  # the bright edge of each arm
        red, green, blue = 235, 150, 255
    for sx, sy, when in STARS:
        if (sx, sy) == (x, y) and (frame - when) % FRAMES < 5:
            red, green, blue = 255, 255, 255
    return (int(red), int(green), int(blue), 255)


def frame_image(frame):
    im = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    px = im.load()
    for y in range(SIZE):
        for x in range(SIZE):
            cell = FACE[y // K][x // K]
            if cell == ".":
                continue
            colour = COLOURS[cell]
            if in_mouth(x, y):
                edge = not all(in_mouth(x + ox, y + oy) for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
                colour = DARK if edge else TOOTH if tooth(x, y) else abyss(x, y, frame)
            px[x, y] = colour
    return im


strip = Image.new("RGBA", (SIZE, SIZE * FRAMES), (0, 0, 0, 0))
for f in range(FRAMES):
    strip.paste(frame_image(f), (0, f * SIZE))
strip.save(OUT + ".png")
with open(OUT + ".png.mcmeta", "w") as meta:
    meta.write('{\n  "animation": { "frametime": 2 }\n}\n')
print("wrote", OUT + ".png", strip.size)
