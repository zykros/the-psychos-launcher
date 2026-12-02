#!/usr/bin/env python3
"""Draws every picture in the mod and writes the small data files that go
with them (models, names, drops, Tensura's EP files). Run from the mod's
folder: python3 tools/make_assets.py. Nothing here is copied from the game
or from anybody's art: it is all painted by the code below."""
import json, os, random
from PIL import Image, ImageDraw

R = 'src/main/resources/'
A = R + 'assets/psycho_nether/'
D = R + 'data/psycho_nether/'
NS = 'psycho_nether'

def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + ((c[3],) if len(c) > 3 else (255,))

def noisy(img, box, base, rnd, spread=0.16, alpha=255):
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            k = 1 + (rnd.random() - 0.5) * 2 * spread - 0.18 * (y - y0) / max(1, y1 - y0)
            img.putpixel((x, y), shade(base, k)[:3] + (alpha,))

# ---- demon skins ----
# Two looks. The lesser ranks are masked jesters: a white mask, a ruff, a striped suit. The great demons look
# human: a pale face, wild hair, a long coat and a cape, eyes and a sigil that glow. The picture is 128x128:
# the ordinary body layout in the top left (the "hat" layer is the hair), then horns (0,32), hair spikes (8,32),
# tail (32,32), wings (0,40), ruff (0,64) and cape (0,88).
JESTERS = {  # suit, stripe, hair, ruff, mask marks, eyes
    'imp':           ((226, 120, 170), (250, 200, 225), (150, 40, 110),  (150, 215, 245), (230, 60, 60),  (255, 210, 80)),
    'shade':         ((40, 30, 70),    (96, 70, 150),   (20, 16, 34),    (120, 100, 170), (150, 90, 255), (190, 120, 255)),
    'lesser_demon':  ((120, 100, 200), (230, 225, 250), (200, 60, 40),   (238, 222, 170), (220, 40, 60),  (255, 230, 90)),
    'greater_demon': ((214, 160, 100), (120, 150, 80),  (90, 120, 60),   (150, 160, 190), (230, 120, 40), (255, 90, 60)),
}
NOBLES = {  # skin, hair, coat, trim, cape, glow
    'abyss_knight':       ((205, 196, 200), (40, 40, 52),    (52, 54, 66),  (150, 150, 170), (110, 14, 22),  (235, 40, 40)),
    'arch_demon':         ((232, 208, 196), (190, 24, 40),   (22, 18, 24),  (214, 170, 50),  (120, 12, 26),  (255, 60, 80)),
    'abyssal_primordial': ((214, 214, 236), (70, 150, 235),  (26, 22, 58),  (120, 96, 190),  (18, 14, 44),   (170, 210, 255)),
}
HEAD = [(8, 0, 24, 8), (0, 8, 32, 16)]
BODY = [(20, 16, 36, 20), (16, 20, 40, 32)]
ARM = [(44, 16, 52, 20), (40, 20, 56, 32)]
LEG = [(4, 16, 12, 20), (0, 20, 16, 32)]

def stripes(img, boxes, a, b, rnd, alpha=255):
    for x0, y0, x1, y1 in boxes:
        for y in range(y0, y1):
            for x in range(x0, x1):
                k = 0.92 + rnd.random() * 0.16 - 0.15 * (y - y0) / max(1, y1 - y0)
                img.putpixel((x, y), shade(a if (x // 2) % 2 == 0 else b, k)[:3] + (alpha,))

def hair(img, colour, rnd, fringe):
    # The hat layer: top, back and sides full, the front only a fringe so the face shows.
    for box in [(40, 0, 48, 8), (32, 8, 40, 16), (48, 8, 64, 16)]:
        noisy(img, box, colour, rnd, 0.2)
    for x in range(40, 48):
        for y in range(8, 8 + fringe + (1 if x % 3 == 0 else 0)):
            img.putpixel((x, y), shade(colour, 0.9 + rnd.random() * 0.25))
    noisy(img, (8, 32, 32, 40), colour, rnd, 0.25)   # the spikes

def extras(img, lit, name, horn, wing, glow, rnd, alpha=255):
    for y in range(32, 39):
        for x in range(0, 8):
            img.putpixel((x, y), shade(horn, 1.25 - 0.09 * (y - 32) + (rnd.random() - 0.5) * 0.1)[:3] + (255,))
    noisy(img, (0, 40, 30, 57), wing, rnd, 0.12, alpha=alpha)
    d, dl = ImageDraw.Draw(img), ImageDraw.Draw(lit)
    for face, corner in ((1, 0), (16, 13)):
        for end in ((13, 0), (13, 7), (10, 15), (4, 15)):
            ex = face + (end[0] if corner == 0 else 13 - end[0])
            d.line([(face + corner, 41), (ex, 41 + end[1])], fill=shade(horn, 0.8)[:3] + (255,))
            dl.point((ex, 41 + end[1]), fill=glow + (255,))
    noisy(img, (32, 32, 56, 44), shade(wing, 0.8)[:3], rnd, alpha=alpha)

def jester(name, c):
    suit, stripe, hair_c, ruff, mark, eyes = c
    rnd = random.Random(name)
    alpha = 185 if name == 'shade' else 255
    img = Image.new('RGBA', (128, 128), (0, 0, 0, 0)); lit = Image.new('RGBA', (128, 128), (0, 0, 0, 0))
    for box in HEAD:
        noisy(img, box, hair_c, rnd, alpha=alpha)
    noisy(img, (8, 8, 16, 16), (244, 242, 236), rnd, 0.03)          # the mask
    for x, y in [(9, 11), (10, 11), (13, 11), (14, 11)]:             # eye slits
        img.putpixel((x, y), eyes + (255,)); lit.putpixel((x, y), eyes + (255,))
    for p in [(9, 10), (14, 10)]:
        img.putpixel(p, (30, 26, 30, 255))
    if name == 'greater_demon':                                      # a skull mask: one great eye, tusks
        for p in [(11, 9), (12, 9), (11, 10), (12, 10)]:
            img.putpixel(p, eyes + (255,)); lit.putpixel(p, eyes + (255,))
        for p in [(9, 15), (14, 15)]:
            img.putpixel(p, (255, 255, 255, 255))
    for p in [(11, 13), (12, 13)]:
        img.putpixel(p, mark + (255,))                               # a red nose
    for p in ([(9, 13), (14, 13)] if name != 'shade' else [(9, 12), (9, 13), (14, 12), (14, 13)]):
        img.putpixel(p, shade(mark, 1.2)[:3] + (255,))               # marks on the cheeks
    for x in range(10, 14):
        img.putpixel((x, 14), (40, 20, 24, 255))                     # a painted grin
    img.putpixel((9, 14) if name != 'greater_demon' else (10, 15), (40, 20, 24, 255)); img.putpixel((14, 14) if name != 'greater_demon' else (13, 15), (40, 20, 24, 255))
    stripes(img, BODY + ARM + LEG, suit, stripe, rnd, alpha)
    for box in [(40, 29, 56, 32)]:
        noisy(img, box, (240, 238, 232), rnd, 0.04)                  # white gloves
    for box in [(0, 30, 16, 32)]:
        noisy(img, box, shade(hair_c, 0.7)[:3], rnd)                 # shoes
    for x in range(16, 40):
        img.putpixel((x, 27), shade(mark, 0.9)[:3] + (255,))         # a sash
    for p in [(23, 22), (24, 22), (23, 25), (24, 25)]:
        img.putpixel(p, eyes + (255,)); lit.putpixel(p, eyes + (255,))   # buttons that glow
    hair(img, hair_c, rnd, 1)
    extras(img, lit, name, (120, 30, 24) if name == 'imp' else (240, 240, 232), shade(suit, 0.5)[:3], eyes, rnd, alpha)
    for y in range(64, 78):                                          # the ruff: fluffy, lighter at the edge
        for x in range(0, 48):
            img.putpixel((x, y), shade(ruff, 0.85 + rnd.random() * 0.3))
    save(img, A + 'textures/entity/%s.png' % name); save(lit, A + 'textures/entity/%s_glow.png' % name)

def noble(name, c):
    skin, hair_c, coat, trim, cape, glow = c
    rnd = random.Random(name)
    img = Image.new('RGBA', (128, 128), (0, 0, 0, 0)); lit = Image.new('RGBA', (128, 128), (0, 0, 0, 0))
    def light(p, colour=None):
        img.putpixel(p, (colour or glow) + (255,)); lit.putpixel(p, (colour or glow) + (255,))
    for box in HEAD:
        noisy(img, box, hair_c, rnd)
    noisy(img, (8, 8, 16, 16), skin, rnd, 0.04)
    noisy(img, (16, 0, 24, 8), skin, rnd, 0.04)
    for p in [(9, 11), (10, 11), (13, 11), (14, 11)]:
        light(p)
    for p in [(9, 10), (10, 10), (13, 10), (14, 10)]:
        img.putpixel(p, shade(hair_c, 0.6))                          # brows
    for x in range(10, 14):
        img.putpixel((x, 14), shade(skin, 0.55))
    img.putpixel((13, 13), shade(skin, 0.55))                        # a smirk
    for box in BODY + ARM + LEG:
        noisy(img, box, coat, rnd, 0.14)
    for y in range(20, 32):                                          # the coat's open front and its trim
        img.putpixel((23, y), trim + (255,)); img.putpixel((24, y), trim + (255,))
    for x in range(16, 40):
        img.putpixel((x, 20), trim + (255,)); img.putpixel((x, 28), shade(trim, 0.7))
    for x in range(40, 56):
        img.putpixel((x, 28), trim + (255,))
    for box in [(40, 29, 56, 32)]:
        noisy(img, box, skin, rnd, 0.04)                             # hands
    for box in [(0, 28, 16, 32)]:
        noisy(img, box, shade(coat, 0.5)[:3], rnd)                   # boots
    if name == 'abyss_knight':                                       # a breastplate and pauldrons over the coat
        for box in [(20, 21, 28, 27), (40, 20, 56, 23), (44, 16, 52, 20)]:
            noisy(img, box, trim, rnd, 0.08)
        for p in [(21, 22), (26, 22), (22, 23), (25, 23), (23, 24), (24, 24)]:
            light(p)
    elif name == 'arch_demon':                                       # a diamond sigil
        for p in [(21, 23), (22, 22), (22, 24), (25, 22), (25, 24), (26, 23), (23, 21), (24, 21), (23, 25), (24, 25)]:
            light(p)
    else:                                                            # the demon lord: a pendant, and light in the seams of the coat
        for p in [(22, 22), (25, 22), (23, 23), (24, 23), (23, 24), (24, 24), (23, 25), (24, 25)]:
            light(p)
        for y in range(21, 31, 3):
            for x in (42, 50, 2, 10):
                light((x, y))
    hair(img, hair_c, rnd, 2)
    extras(img, lit, name, trim, cape, glow, rnd)
    if name == 'abyssal_primordial':
        # Long hair falling over the eyes, and under it nothing but a wide white grin.
        for x in range(40, 48):
            for y in range(8, 13):
                img.putpixel((x, y), shade(hair_c, 0.8 + rnd.random() * 0.3))
        for x in range(8, 16):
            for y in range(8, 13):
                img.putpixel((x, y), shade(hair_c, 0.7)); lit.putpixel((x, y), (0, 0, 0, 0))
        for x in range(9, 15):
            img.putpixel((x, 13), (255, 255, 255, 255)); lit.putpixel((x, 13), (235, 240, 255, 255))
            img.putpixel((x, 14), (255, 255, 255, 255) if x % 2 else (40, 30, 70, 255))
        img.putpixel((8, 12), (255, 255, 255, 255)); img.putpixel((15, 12), (255, 255, 255, 255))
        for y in range(64, 78):                                      # a collar of fur
            for x in range(0, 48):
                img.putpixel((x, y), shade((150, 120, 220), 0.8 + rnd.random() * 0.4))
        for box in [(40, 26, 56, 29), (0, 24, 16, 27)]:              # fur at the cuffs and the tops of the boots
            noisy(img, box, (150, 120, 220), rnd, 0.25)
    for y in range(88, 110):                                         # the cape: darker in the folds, a bright hem
        for x in range(0, 28):
            k = (0.75 if x % 4 == 0 else 1.0) + rnd.random() * 0.12 - 0.01 * (y - 88)
            img.putpixel((x, y), shade(cape, k))
    for x in range(0, 28):
        img.putpixel((x, 108), trim + (255,))
    if name == 'abyssal_primordial':                                 # its hair runs all the way down its back, over the coat
        for y in range(89, 104):
            for x in range(18, 26):
                img.putpixel((x, y), shade(hair_c, 0.75 + rnd.random() * 0.3))
    save(img, A + 'textures/entity/%s.png' % name); save(lit, A + 'textures/entity/%s_glow.png' % name)

for name, c in JESTERS.items():
    jester(name, c)
for name, c in NOBLES.items():
    noble(name, c)

# ---- items ----
def item_horn():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for i, (x, y, w) in enumerate([(3, 13, 4), (4, 12, 4), (5, 11, 4), (6, 9, 3), (7, 8, 3), (8, 6, 3), (9, 5, 2), (10, 3, 2), (11, 2, 1)]):
        for dx in range(w):
            for dy in range(2 if i < 8 else 1):
                img.putpixel((x + dx, y - dy), shade((214, 196, 160), 0.6 + 0.07 * i + 0.08 * dx))
    for p in [(3, 13), (4, 13), (5, 13), (6, 13)]:
        img.putpixel(p, (96, 24, 24, 255))
    return img

def orb(core, rim, spark):
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if r < 6.2:
                k = 1.5 - r / 5 + (0.25 if (x < 7 and y < 7) else 0)
                img.putpixel((x, y), shade(core, max(0.35, k)))
            elif r < 7.2:
                img.putpixel((x, y), rim + (255,))
    for p in spark:
        img.putpixel(p, (255, 255, 255, 255))
    return img

def item_heart():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    shape = ["..xxx..xxx..", ".xxxxxxxxxxx", "xxxxxxxxxxxx", "xxxxxxxxxxxx", "xxxxxxxxxxxx", ".xxxxxxxxxx.", "..xxxxxxxx..", "...xxxxxx...", "....xxxx....", ".....xx....."]
    for y, row in enumerate(shape):
        for x, c in enumerate(row):
            if c == 'x':
                edge = x == 0 or x == len(row) - 1 or y == 0 or y == len(shape) - 1 or row[x - 1] == '.' or (x + 1 < len(row) and row[x + 1] == '.')
                vein = (x * 3 + y * 5) % 7 == 0
                col = (20, 10, 40) if edge else (200, 130, 255) if vein else shade((70, 24, 130), 1.3 - y * 0.07)[:3]
                img.putpixel((x + 2, y + 3), col + (255,))
    return img

def item_blade():
    img = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    for i in range(11):   # the blade, from tip (top right) down
        x, y = 14 - i, 1 + i
        img.putpixel((x, y), (18, 12, 30, 255))
        if x - 1 >= 0:
            img.putpixel((x - 1, y), (150, 80, 235, 255) if i % 3 else (220, 180, 255, 255))
        if y + 1 < 16:
            img.putpixel((x, y + 1), (60, 30, 110, 255))
    for p in [(2, 10), (3, 11), (4, 12), (5, 13), (3, 10), (5, 12)]:
        img.putpixel(p, (212, 164, 40, 255))
    for p in [(2, 13), (1, 14)]:
        img.putpixel(p, (60, 20, 24, 255))
    img.putpixel((0, 15), (232, 30, 44, 255))
    return img

save(item_horn(), A + 'textures/item/demon_horn.png')
save(orb((150, 20, 40), (40, 6, 12), [(5, 5), (6, 4)]), A + 'textures/item/demon_core.png')
save(item_heart(), A + 'textures/item/primordial_heart.png')
save(item_blade(), A + 'textures/item/abyssal_blade.png')

# ---- blocks ----
def bricks(rnd, glow_row=None):
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            mortar = y % 4 == 3 or (x + (4 if (y // 4) % 2 else 0)) % 8 == 7
            c = (14, 11, 18) if mortar else shade((44, 36, 56), 0.85 + rnd.random() * 0.3)[:3]
            img.putpixel((x, y), c + (255,))
    if glow_row is not None:
        for x in range(16):
            img.putpixel((x, glow_row), (190, 90, 255, 255) if x % 4 else (240, 200, 255, 255))
    return img

def altar_top(rnd):
    img = bricks(rnd)
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if 5.2 < r < 6.4 or (r < 5 and (x == y or x + y == 15 or x in (7, 8) or y in (7, 8)) and r > 1.5):
                img.putpixel((x, y), (200, 100, 255, 255))
            elif r <= 1.5:
                img.putpixel((x, y), (232, 30, 44, 255))
    return img

def crystal(rnd):
    img = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            facet = ((x * 2 + y) // 5 + (x - y * 2) // 7) % 3
            c = shade((150, 60, 230), (0.65, 0.95, 1.3)[facet] + rnd.random() * 0.12)[:3]
            img.putpixel((x, y), c + (255,))
    for p in [(3, 3), (4, 2), (11, 9), (12, 8), (7, 13)]:
        img.putpixel(p, (250, 235, 255, 255))
    return img

rnd = random.Random('blocks')
save(bricks(rnd, 8), A + 'textures/block/demon_altar_side.png')
save(altar_top(rnd), A + 'textures/block/demon_altar_top.png')
save(bricks(rnd), A + 'textures/block/demon_altar_bottom.png')
save(crystal(rnd), A + 'textures/block/aura_crystal.png')

# ---- the mod's icon: a demon's face ----
icon = Image.new('RGBA', (32, 32), (10, 6, 18, 255))
di = ImageDraw.Draw(icon)
di.polygon([(8, 10), (4, 1), (12, 8)], fill=(236, 226, 255)); di.polygon([(23, 10), (27, 1), (19, 8)], fill=(236, 226, 255))
di.rectangle([8, 8, 23, 26], fill=(40, 16, 78))
di.rectangle([10, 14, 13, 15], fill=(190, 120, 255)); di.rectangle([18, 14, 21, 15], fill=(190, 120, 255))
di.rectangle([12, 21, 19, 21], fill=(4, 3, 9)); di.point([(12, 22), (19, 22)], fill=(240, 240, 230))
save(icon.resize((128, 128), Image.NEAREST), A + 'icon.png')

# ---- models, block states, names ----
RANKS = [('imp', 'Imp'), ('shade', 'Shade'), ('lesser_demon', 'Lesser Demon'), ('greater_demon', 'Greater Demon'),
         ('abyss_knight', 'Abyss Knight'), ('arch_demon', 'Arch Demon'), ('abyssal_primordial', 'Abyssal Primordial')]
for name in ('demon_horn', 'demon_core', 'primordial_heart'):
    put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':item/' + name}})
put(A + 'models/item/abyssal_blade.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': NS + ':item/abyssal_blade'}})
for rid, _ in RANKS:
    put(A + 'models/item/%s_spawn_egg.json' % rid, {'parent': 'minecraft:item/template_spawn_egg'})
put(A + 'models/block/aura_crystal.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + ':block/aura_crystal'}})
put(A + 'models/block/demon_altar.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': {
    'top': NS + ':block/demon_altar_top', 'side': NS + ':block/demon_altar_side', 'bottom': NS + ':block/demon_altar_bottom'}})
for name in ('aura_crystal', 'demon_altar'):
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': NS + ':block/' + name}}})
    put(A + 'models/item/%s.json' % name, {'parent': NS + ':block/' + name})

lang = {'itemGroup.psycho_nether': 'Psycho Nether',
        'item.psycho_nether.demon_horn': 'Demon Horn', 'item.psycho_nether.demon_core': 'Demon Core',
        'item.psycho_nether.primordial_heart': 'Primordial Heart', 'item.psycho_nether.abyssal_blade': 'Abyssal Blade',
        'block.psycho_nether.demon_altar': 'Demon Altar', 'block.psycho_nether.aura_crystal': 'Aura Crystal',
        'biome.psycho_nether.abyssal_wastes': 'Abyssal Wastes', 'biome.psycho_nether.aura_hollows': 'Aura Hollows',
        'biome.psycho_nether.fallen_boneyard': 'Boneyard of the Fallen'}
for rid, title in RANKS:
    lang['entity.psycho_nether.' + rid] = title
    lang['item.psycho_nether.%s_spawn_egg' % rid] = title + ' Spawn Egg'
put(A + 'lang/en_us.json', lang)

# ---- drops ----
def entry(item, lo=1, hi=1, weight=None, chance=None):
    e = {'type': 'minecraft:item', 'name': item}
    if (lo, hi) != (1, 1):
        e['functions'] = [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': lo, 'max': hi}}]
    if weight:
        e['weight'] = weight
    if chance is not None:
        e['conditions'] = [{'condition': 'minecraft:random_chance', 'chance': chance}]
    return e

def table(kind, *pools):
    return {'type': kind, 'pools': [{'rolls': p[0], 'entries': p[1]} for p in pools]}

H, C = NS + ':demon_horn', NS + ':demon_core'
drops = {
    'imp': [(1, [entry(H, chance=0.25)])],
    'shade': [(1, [entry(H, chance=0.3)]), (1, [entry('minecraft:ender_pearl', chance=0.2)])],
    'lesser_demon': [(1, [entry(H, 0, 2)]), (1, [entry('minecraft:blaze_powder', 0, 2)])],
    'greater_demon': [(1, [entry(H, 1, 3)]), (1, [entry('minecraft:gold_ingot', 1, 4)]), (1, [entry('minecraft:netherite_scrap', chance=0.1)])],
    'abyss_knight': [(1, [entry(H, 2, 4)]), (1, [entry('minecraft:diamond', 2, 5)]), (1, [entry('minecraft:netherite_scrap', 1, 2)])],
    'arch_demon': [(1, [entry(C)]), (1, [entry(H, 2, 5)]), (1, [entry('minecraft:netherite_scrap', 1, 2)]), (1, [entry('minecraft:gold_block', 1, 3)])],
    'abyssal_primordial': [(1, [entry(NS + ':primordial_heart')]), (1, [entry(NS + ':abyssal_blade')]), (1, [entry('minecraft:nether_star')]),
                           (1, [entry('minecraft:netherite_ingot', 2, 4)]), (1, [entry(C, 1, 2)]), (1, [entry(H, 6, 12)])],
}
for rid, pools in drops.items():
    put(D + 'loot_table/entities/%s.json' % rid, table('minecraft:entity', *pools))
put(D + 'loot_table/blocks/aura_crystal.json', table('minecraft:block', (1, [entry(NS + ':aura_crystal')])))
put(R + 'data/minecraft/tags/block/mineable/pickaxe.json', {'replace': False, 'values': [NS + ':aura_crystal']})
common = [entry('minecraft:gold_ingot', 1, 5, 10), entry('minecraft:gold_nugget', 4, 16, 10), entry('minecraft:quartz', 3, 9, 8), entry(H, 1, 3, 10),
          entry('minecraft:blaze_rod', 1, 3, 6), entry('minecraft:ender_pearl', 1, 3, 5), entry('minecraft:obsidian', 2, 6, 6),
          entry('minecraft:crying_obsidian', 1, 4, 5), entry('minecraft:golden_apple', 1, 1, 3), entry('minecraft:diamond', 1, 3, 4),
          entry(NS + ':aura_crystal', 1, 4, 6), entry('minecraft:experience_bottle', 2, 6, 5)]
rare = [entry('minecraft:netherite_scrap', 1, 2, 8), entry('minecraft:diamond', 2, 6, 10), entry('minecraft:enchanted_golden_apple', 1, 1, 2),
        entry('minecraft:ancient_debris', 1, 2, 6), entry('minecraft:gold_block', 1, 3, 8), entry(C, 1, 1, 2), entry('minecraft:netherite_upgrade_smithing_template', 1, 1, 3),
        entry('minecraft:totem_of_undying', 1, 1, 2)]
put(D + 'loot_table/chests/demon_tower.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 4, 'max': 7}, common), (1, [dict(e, weight=e.get('weight', 1)) for e in rare[:5]] + [{'type': 'minecraft:empty', 'weight': 30}])))
put(D + 'loot_table/chests/sanctum.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 5, 'max': 8}, common), (1, rare[:5] + [{'type': 'minecraft:empty', 'weight': 15}])))
put(D + 'loot_table/chests/sanctum_treasure.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 4, 'max': 6}, common), ({'type': 'minecraft:uniform', 'min': 3, 'max': 5}, rare)))

# ---- Tensura: EP and skills for every demon, and its tags ----
# (Tensura's own format, read from tensura-fabric 2.0.1.5; the skill ids are Tensura's.)
SENSE, RES = 'tensura:magic_sense', 'tensura:magic_resistance'
EP = {  # magicule, aura, spiritual health, skills. Magicule + aura is the EP in Rank.java.
    'imp': (1300, 200, 40, [SENSE]),
    'shade': (3600, 400, 80, [SENSE, 'tensura:shadow_motion', 'tensura:darkness_attack_resistance']),
    'lesser_demon': (8000, 1000, 200, [SENSE, RES, 'tensura:black_flame']),
    'greater_demon': (52000, 8000, 400, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion']),
    'abyss_knight': (60000, 90000, 1500, [SENSE, 'tensura:gravity_manipulation', 'tensura:haki', 'tensura:physical_attack_resistance', 'tensura:pain_resistance']),
    'arch_demon': (200000, 50000, 2000, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion', 'tensura:summon_daemon', 'tensura:haki']),
    'abyssal_primordial': (1200000, 300000, 4000, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion', 'tensura:gravity_manipulation',
                                                   'tensura:demon_lord_haki', 'tensura:hellfire', 'tensura:darkness_cannon', 'tensura:thought_acceleration']),
}
for rid, (magicule, aura, spirit, skills) in EP.items():
    put(D + 'entity_existence/%s.json' % rid, {'type': NS + ':' + rid, 'abilities': skills, 'max_aura': aura, 'max_magicule': magicule,
                                              'min_aura': aura, 'min_magicule': magicule, 'spiritualHealth': spirit})
every = [{'id': NS + ':' + rid, 'required': False} for rid, _ in RANKS]
bosses = every[4:]
for tag, who in (('daemons', every), ('monster', every), ('hostile_monster', every), ('no_fear', bosses), ('no_charm', bosses),
                 ('no_mind_control', bosses), ('no_possession', bosses), ('no_forced_warp', bosses)):
    put(R + 'data/tensura/tags/entity_type/%s.json' % tag, {'replace': False, 'values': who})
# ---- the land: biomes, what grows in them, and where the buildings go ----
W = D + 'worldgen/'
def placed(name, feature, count, rarity=None):
    steps = ([{'type': 'minecraft:rarity_filter', 'chance': rarity}] if rarity else []) + [
        {'type': 'minecraft:count', 'count': count}, {'type': 'minecraft:in_square'},
        {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform', 'min_inclusive': {'above_bottom': 10}, 'max_inclusive': {'below_top': 10}}},
        {'type': 'minecraft:biome'}]
    put(W + 'placed_feature/%s.json' % name, {'feature': feature, 'placement': steps})

def blobs(name, block, lo, hi):
    put(W + 'configured_feature/%s.json' % name, {'type': 'minecraft:netherrack_replace_blobs', 'config': {
        'radius': {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi},
        'state': {'Name': block}, 'target': {'Name': 'minecraft:netherrack'}}})

for own in ('aura_crystals', 'abyss_spire', 'bone_ribs'):
    put(W + 'configured_feature/%s.json' % own, {'type': NS + ':' + own, 'config': {}})
blobs('obsidian_blobs', 'minecraft:crying_obsidian', 1, 3)
blobs('soul_blobs', 'minecraft:soul_soil', 3, 7)
blobs('bone_blobs', 'minecraft:bone_block', 1, 3)
placed('obsidian_blobs', NS + ':obsidian_blobs', 12)
placed('soul_blobs', NS + ':soul_blobs', 30)
placed('bone_blobs', NS + ':bone_blobs', 8)
placed('aura_crystals', NS + ':aura_crystals', 14)
placed('aura_crystals_few', NS + ':aura_crystals', 2)
placed('aura_crystals_rare', NS + ':aura_crystals', 1, rarity=3)
placed('abyss_spires', NS + ':abyss_spire', 8)
placed('bone_ribs', NS + ':bone_ribs', 5)
# Our own features always in this order, after the game's (the game insists every biome agrees on the order).
ORDER = ['obsidian_blobs', 'soul_blobs', 'bone_blobs', 'aura_crystals', 'aura_crystals_few', 'aura_crystals_rare', 'abyss_spires', 'bone_ribs']

def mob(kind, weight, lo, hi):
    return {'type': kind, 'weight': weight, 'minCount': lo, 'maxCount': hi}

def biome(name, fog, particle, chance, sound, step2, step4, decoration, own, monsters):
    V = 'minecraft:'
    features = [[], [], [V + f for f in step2], [], [V + f for f in step4], [], [],
                [V + f for f in decoration] + [NS + ':' + f for f in ORDER if f in own], [], [V + 'spring_lava']]
    put(W + 'biome/%s.json' % name, {
        'has_precipitation': False, 'temperature': 2.0, 'downfall': 0.0,
        'effects': {'fog_color': fog, 'sky_color': 7254527, 'water_color': 4159204, 'water_fog_color': 329011,
                    'particle': {'options': {'type': particle}, 'probability': chance},
                    'ambient_sound': 'minecraft:ambient.%s.loop' % sound,
                    'mood_sound': {'sound': 'minecraft:ambient.%s.mood' % sound, 'tick_delay': 6000, 'block_search_extent': 8, 'offset': 2.0},
                    'additions_sound': {'sound': 'minecraft:ambient.%s.additions' % sound, 'tick_chance': 0.0111},
                    'music': {'sound': 'minecraft:music.nether.%s' % sound, 'min_delay': 12000, 'max_delay': 24000, 'replace_current_music': False}},
        'carvers': {'air': 'minecraft:nether_cave'}, 'features': features, 'spawn_costs': {},
        'spawners': {'monster': monsters, 'creature': [mob('minecraft:strider', 60, 1, 2)], 'ambient': [], 'axolotls': [], 'misc': [],
                     'underground_water_creature': [], 'water_ambient': [], 'water_creature': []}})

WASTES = ['spring_open', 'patch_fire', 'patch_soul_fire', 'glowstone_extra', 'glowstone', 'ore_magma', 'spring_closed', 'ore_gravel_nether',
          'ore_blackstone', 'ore_gold_nether', 'ore_quartz_nether', 'ore_ancient_debris_large', 'ore_debris_small']
SSV = ['spring_open', 'patch_fire', 'patch_soul_fire', 'glowstone_extra', 'glowstone', 'patch_crimson_roots', 'ore_magma', 'spring_closed', 'ore_soul_sand',
       'ore_gravel_nether', 'ore_blackstone', 'ore_gold_nether', 'ore_quartz_nether', 'ore_ancient_debris_large', 'ore_debris_small']
def d(rid, w, lo, hi):
    return mob(NS + ':' + rid, w, lo, hi)
# Abyssal Wastes: black rock, spires and ash under a blood-dark haze.
biome('abyssal_wastes', 0x24040a, 'minecraft:ash', 0.06, 'basalt_deltas', [], ['large_basalt_columns'], ['basalt_blobs', 'blackstone_blobs'] + WASTES,
      ['obsidian_blobs', 'aura_crystals_few', 'abyss_spires'],
      [d('lesser_demon', 60, 1, 2), d('imp', 50, 2, 4), d('shade', 20, 1, 1), d('greater_demon', 15, 1, 1), mob('minecraft:ghast', 10, 1, 1), mob('minecraft:magma_cube', 10, 1, 2)])
# Aura Hollows: caverns lit violet by aura crystals, the air full of drifting motes.
biome('aura_hollows', 0x2c0a4a, 'minecraft:reverse_portal', 0.02, 'warped_forest', [], [], WASTES,
      ['obsidian_blobs', 'aura_crystals'],
      [d('shade', 60, 1, 2), d('imp', 40, 2, 4), d('greater_demon', 20, 1, 1), d('lesser_demon', 20, 1, 2), mob('minecraft:enderman', 5, 1, 1)])
# Boneyard of the Fallen: soul soil and the rib cages of giants.
biome('fallen_boneyard', 0x101c22, 'minecraft:ash', 0.02, 'soul_sand_valley', ['basalt_pillar'], [], SSV,
      ['soul_blobs', 'bone_blobs', 'aura_crystals_few', 'bone_ribs'],
      [d('lesser_demon', 50, 1, 2), d('shade', 40, 1, 1), d('imp', 30, 2, 4), mob('minecraft:skeleton', 20, 2, 4), mob('minecraft:ghast', 10, 1, 1), d('greater_demon', 8, 1, 1)])
ours = [NS + ':abyssal_wastes', NS + ':aura_hollows', NS + ':fallen_boneyard']
put(R + 'data/minecraft/tags/worldgen/biome/is_nether.json', {'replace': False, 'values': ours})

for kind, name, step, spacing, separation, salt in (('tower', 'demon_tower', 'surface_structures', 20, 9, 77012301), ('sanctum', 'abyssal_sanctum', 'underground_decoration', 30, 12, 77012302)):
    put(D + 'tags/worldgen/biome/has_structure/%s.json' % name, {'values': ['#minecraft:is_nether']})
    put(W + 'structure/%s.json' % name, {'type': NS + ':coded', 'kind': kind, 'biomes': '#%s:has_structure/%s' % (NS, name),
                                         'step': step, 'spawn_overrides': {}, 'terrain_adaptation': 'none'})
    put(W + 'structure_set/%s.json' % name, {'structures': [{'structure': NS + ':' + name, 'weight': 1}],
                                             'placement': {'type': 'minecraft:random_spread', 'spacing': spacing, 'separation': separation, 'salt': salt}})

# Tensura: the three biomes are thick with magicules (its own format, as for its own biomes).
for name, more, back in (('abyssal_wastes', 20000.0, 100.0), ('aura_hollows', 40000.0, 200.0), ('fallen_boneyard', 15000.0, 100.0)):
    put(D + 'biome_magicule/%s.json' % name, {'biome': NS + ':' + name, 'modifiers': [{'mode': 'ADD', 'value': more}], 'priority': 1,
                                             'regen_modifiers': [{'mode': 'ADD', 'value': back}]})
print('assets written')
