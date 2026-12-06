#!/usr/bin/env python3
"""Paints the pictures that are made by sums rather than drawn: the spirit
inside an animated armor, and (further down, as they are added) the
overlays and icons. Run from the mod's folder; change this, never its
output."""
import math, os, random
from PIL import Image

OUT = 'src/main/resources/assets/psycho_living_armor/textures'


def spirit(name, core, eye, seed):
    """A player-shaped skin that is nearly nothing: a faint drifting glow
    with two bright eyes, so an armor reads as empty and inhabited."""
    r = random.Random(seed)
    img = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    px = img.load()
    for y in range(64):
        for x in range(64):
            wisp = 0.5 + 0.5 * math.sin(x * 0.9 + math.sin(y * 0.7) * 2.0) * math.cos(y * 0.6 + x * 0.2)
            a = int(26 + 46 * wisp + r.randint(0, 14))
            k = 0.55 + 0.45 * wisp
            px[x, y] = (int(core[0] * k), int(core[1] * k), int(core[2] * k), a)
    # the face is the front of the head: x 8..15, y 8..15
    for (ex, ey) in ((9, 11), (10, 11), (13, 11), (14, 11)):
        px[ex, ey] = eye + (255,)
    for (ex, ey) in ((9, 12), (10, 12), (13, 12), (14, 12), (9, 10), (14, 10)):
        px[ex, ey] = (eye[0], eye[1], eye[2], 150)
    # a brighter knot where a heart would be: front of the body, x 20..27, y 20..31
    for y in range(21, 27):
        for x in range(22, 26):
            d = math.hypot(x - 23.5, y - 23.5)
            a = max(0, int(230 - d * 70))
            px[x, y] = (min(255, core[0] + 60), min(255, core[1] + 60), min(255, core[2] + 60), max(px[x, y][3], a))
    os.makedirs(f'{OUT}/entity', exist_ok=True)
    img.save(f'{OUT}/entity/{name}.png')


def shell(name, core, edge, seed):
    """The armor seen on a wearer, in the game's 64x32 armor layout: every
    plate a faint wash with a bright rim, and a few runes."""
    r = random.Random(seed)
    img = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    px = img.load()
    # (x, y, w, h) of every face of the head, body, arm and leg boxes
    faces = []
    def box(u, v, w, h, d):
        faces.extend([(u + d, v, w, d), (u + d + w, v, w, d), (u, v + d, d, h), (u + d, v + d, w, h), (u + d + w, v + d, d, h), (u + d + w + d, v + d, w, h)])
    box(0, 0, 8, 8, 8)
    box(16, 16, 8, 12, 4)
    box(40, 16, 4, 12, 4)
    box(0, 16, 4, 12, 4)
    for (fx, fy, fw, fh) in faces:
        for y in range(fy, fy + fh):
            for x in range(fx, fx + fw):
                rim = x in (fx, fx + fw - 1) or y in (fy, fy + fh - 1)
                wisp = 0.5 + 0.5 * math.sin(x * 1.1 + y * 0.7 + seed)
                if rim:
                    px[x, y] = edge + (120,)
                else:
                    k = 0.6 + 0.4 * wisp
                    px[x, y] = (int(core[0] * k), int(core[1] * k), int(core[2] * k), int(22 + 30 * wisp))
        # a rune or two on the bigger plates
        if fw >= 8 and fh >= 8:
            for _ in range(3):
                x, y = r.randint(fx + 2, fx + fw - 3), r.randint(fy + 2, fy + fh - 3)
                for (dx, dy) in ((0, 0), (0, 1), (1, 0), (0, -1)):
                    px[x + dx, y + dy] = edge + (200,)
    # the eyes: front of the head, x 8..15, y 8..15
    for ex in (9, 10, 13, 14):
        px[ex, 11] = (255, 255, 255, 255)
    img.save(f'{OUT}/entity/{name}.png')


# one for each stage of the owner: the spirit's colour tells whose legion it is of
SPIRITS = {
    'spirit_living': ((120, 170, 255), (200, 230, 255)),
    'spirit_enchanted': ((110, 220, 235), (210, 255, 255)),
    'spirit_dread': ((170, 100, 255), (235, 200, 255)),
    'spirit_lord': ((255, 190, 90), (255, 240, 190)),
    'spirit_sovereign': ((255, 235, 170), (255, 255, 235)),
    'spirit_abyssal': ((255, 70, 90), (255, 190, 170)),
    'spirit_celestial': ((255, 250, 220), (190, 235, 255)),
}

if __name__ == '__main__':
    for i, (name, (core, eye)) in enumerate(SPIRITS.items()):
        spirit(name, core, eye, 7 + i)
        shell(name.replace('spirit_', 'worn_'), core, eye, 3 + i)
    shell('worn_construct', (150, 160, 190), (215, 225, 245), 11)
    print('painted', len(SPIRITS), 'spirits and', len(SPIRITS) + 1, 'shells')
