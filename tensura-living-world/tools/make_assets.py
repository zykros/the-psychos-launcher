#!/usr/bin/env python3
"""Makes every picture in the mod from the drawings in tools/art/ (which tools/make_art.py has Venice draw)
and writes the data files that go with them: models, names, drops, recipes, Tensura's EP files, and where
each kind of place may stand in the world. Run from the mod's folder: python3 tools/make_assets.py.
It needs no network: the drawings are kept in the repository. Never edit what it writes by hand."""
import json, os, random
from PIL import Image

R = 'src/main/resources/'
NS = 'living_world'
A = R + 'assets/%s/' % NS
D = R + 'data/%s/' % NS

def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write('\n')

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + ((c[3],) if len(c) > 3 else (255,))

# The model's layout is the ordinary body in a 128x128 grid (see client/DemonModel); every grid square gets
# 4x4 pixels, so a face that used to be 8 pixels across is now 32 (the "64x" look).
import colorsys
ART = 'tools/art/'
K = 4

def background_mask(im):
    """True where the picture is its flat background: whatever is joined to the corners and near their colour."""
    w, h = im.size
    px = im.load()
    corner = px[2, 2]
    seen = bytearray(w * h)
    stack = [(0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)]
    while stack:
        x, y = stack.pop()
        if x < 0 or y < 0 or x >= w or y >= h or seen[y * w + x]:
            continue
        c = px[x, y]
        if abs(c[0] - corner[0]) + abs(c[1] - corner[1]) + abs(c[2] - corner[2]) > 110:
            continue
        seen[y * w + x] = 1
        stack.extend(((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)))
    return seen

class View:
    """One drawing, measured: where the figure's top and feet are, and how wide it is across the arms."""
    def __init__(self, path):
        self.im = Image.open(path).convert('RGB')
        self.w, self.h = self.im.size
        self.bg = background_mask(self.im)
        rows = [y for y in range(self.h) if any(not self.bg[y * self.w + x] for x in range(0, self.w, 2))]
        self.top, self.bottom = rows[0], rows[-1] + 1
        tall = self.bottom - self.top
        lefts, rights = [], []
        for y in range(self.top + int(tall * 0.32), self.top + int(tall * 0.5)):   # across the upper arms
            xs = [x for x in range(self.w) if not self.bg[y * self.w + x]]
            lefts.append(xs[0]); rights.append(xs[-1] + 1)
        lefts.sort(); rights.sort()
        left, right = lefts[len(lefts) // 2], rights[len(rights) // 2]
        self.mid, self.u = (left + right) / 2, (right - left) / 16
        # The drawings are not all built alike (a big head here, long legs there), so find this one's own
        # shoulders and hands: down the middle of an arm, the longest unbroken stretch runs from one to the other.
        x, best, start = int(self.mid - 6.5 * self.u), (0, 0, 0), None
        for y in range(self.top, self.bottom + 1):
            solid = y < self.bottom and not self.bg[y * self.w + x]
            if solid and start is None:
                start = y
            if not solid and start is not None:
                best, start = max(best, (y - start, start, y)), None
        self.shoulder, self.hand = (best[1] - self.top) / tall, (best[2] - self.top) / tall

    def row(self, units):
        """The picture row for a height in the model's units: 0 the top of the head, 8 the shoulders, 20 the hands, 32 the soles."""
        tall = self.bottom - self.top
        marks = [(0, 0.0), (8, self.shoulder), (20, self.hand), (32, 1.0)]
        for (a, fa), (b, fb) in zip(marks, marks[1:]):
            if units <= b:
                return self.top + tall * (fa + (fb - fa) * (units - a) / (b - a))
        return self.bottom

    def cut(self, x0, y0, x1, y1, w, h):
        """The part of the figure from x0..x1 (in sixteenths of its width, from its middle) and y0..y1 (in
        thirty-seconds of its height), as w by h grid squares. Background that strays in takes the colour beside it."""
        box = (int(self.mid + x0 * self.u), int(self.row(y0)), int(self.mid + x1 * self.u), max(int(self.row(y0)) + 1, int(self.row(y1))))
        part = self.im.crop(box).copy()
        pw, ph = part.size
        px = part.load()
        for y in range(ph):
            last = None
            row = [None] * pw
            for x in range(pw):
                sx, sy = box[0] + x, box[1] + y
                solid = 0 <= sx < self.w and 0 <= sy < self.h and not self.bg[sy * self.w + sx]
                if solid:
                    last = px[x, y]
                row[x] = last
            nxt = None
            for x in range(pw - 1, -1, -1):
                sx, sy = box[0] + x, box[1] + y
                solid = 0 <= sx < self.w and 0 <= sy < self.h and not self.bg[sy * self.w + sx]
                if solid:
                    nxt = px[x, y]
                else:
                    px[x, y] = row[x] or nxt or (0, 0, 0)
        return part.resize((w * K, h * K), Image.BOX)

def average(im):
    return im.resize((1, 1), Image.BOX).getpixel((0, 0))

def speckled(colour, w, h, rnd, spread=0.12):
    im = Image.new('RGB', (w * K, h * K))
    for y in range(h * K):
        for x in range(w * K):
            im.putpixel((x, y), shade(colour, 1 + (rnd.random() - 0.5) * 2 * spread)[:3])
    return im

#          horns            where it glows: (hue from, hue to, least saturation, least brightness), and whether the chest glows too

def cut_out(name, size=64):
    im = Image.open(ART + name + '.png').convert('RGB')
    bg = background_mask(im)
    w, h = im.size
    out = im.convert('RGBA')
    px = out.load()
    xs, ys = [], []
    for y in range(h):
        for x in range(w):
            if bg[y * w + x]:
                px[x, y] = (0, 0, 0, 0)
            else:
                xs.append(x); ys.append(y)
    out = out.crop((min(xs), min(ys), max(xs) + 1, max(ys) + 1))
    side = max(out.size)
    square = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    square.paste(out, ((side - out.size[0]) // 2, (side - out.size[1]) // 2))
    small = square.resize((size, size), Image.LANCZOS)
    alpha = small.getchannel('A').point(lambda a: 255 if a > 110 else 0)   # a hard edge, as the game's own items have
    small.putalpha(alpha)
    return small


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



def skin(name, out=None, tint=None, pink=True):
    """Wraps a person's two drawings onto the game's own two-legged model, laid out in a 128x128 grid
    (see client/LivingWorldClient), 4 pixels to a grid square."""
    rnd = random.Random(name)
    front, back = View(ART + name + '_front.png'), View(ART + name + '_back.png')
    # Hair joined to a shoulder, or a cape down to the floor, fools the measuring in one view: trust the other.
    for a, b in ((front, back), (back, front)):
        if a.shoulder < 0.15 or a.shoulder > 0.4:
            a.shoulder = b.shoulder
        if a.hand > 0.75 or a.hand < 0.5:
            a.hand = b.hand
    img = Image.new('RGBA', (128 * K, 128 * K), (0, 0, 0, 0))
    def place(part, x, y):
        img.paste(part, (x * K, y * K))
    def side(a, b, x, y, w, h):   # a face no drawing shows: half from the edge of one neighbour, half from the other
        place(a.resize(((w // 2) * K, h * K), Image.BOX), x, y)
        place(b.resize(((w - w // 2) * K, h * K), Image.BOX), x + w // 2, y)
    place(front.cut(-4, 0, 4, 8, 8, 8), 8, 8)
    place(back.cut(-4, 0, 4, 8, 8, 8), 24, 8)
    side(back.cut(3, 0, 4, 8, 1, 8), front.cut(-4, 0, -3, 8, 1, 8), 0, 8, 8, 8)
    side(front.cut(3, 0, 4, 8, 1, 8), back.cut(-4, 0, -3, 8, 1, 8), 16, 8, 8, 8)
    crown = front.cut(-3, 1, 3, 2, 8, 1)   # (a little below the very top, where the background bleeds into the outline)
    place(crown.resize((8 * K, 8 * K), Image.BOX), 8, 0)
    place(speckled(average(front.cut(-2, 7, 2, 8, 4, 1)), 8, 8, rnd, 0.05), 16, 0)
    place(front.cut(-4, 8, 4, 20, 8, 12), 20, 20)
    place(back.cut(-4, 8, 4, 20, 8, 12), 32, 20)
    side(back.cut(3, 8, 4, 20, 1, 12), front.cut(-4, 8, -3, 20, 1, 12), 16, 20, 4, 12)
    side(front.cut(3, 8, 4, 20, 1, 12), back.cut(-4, 8, -3, 20, 1, 12), 28, 20, 4, 12)
    place(speckled(average(front.cut(-4, 8, 4, 9, 8, 1)), 8, 4, rnd, 0.06), 20, 16)
    place(speckled(average(front.cut(-4, 19, 4, 20, 8, 1)), 8, 4, rnd, 0.06), 28, 16)
    place(front.cut(-8, 8, -4, 20, 4, 12), 44, 20)
    place(back.cut(4, 8, 8, 20, 4, 12), 52, 20)
    side(back.cut(7, 8, 8, 20, 1, 12), front.cut(-8, 8, -7, 20, 1, 12), 40, 20, 4, 12)
    side(front.cut(-5, 8, -4, 20, 1, 12), back.cut(4, 8, 5, 20, 1, 12), 48, 20, 4, 12)
    place(speckled(average(front.cut(-8, 8, -4, 9, 4, 1)), 4, 4, rnd, 0.06), 44, 16)
    place(speckled(average(front.cut(-8, 19, -4, 20, 4, 1)), 4, 4, rnd, 0.06), 48, 16)
    place(front.cut(-4, 20, 0, 32, 4, 12), 4, 20)
    place(back.cut(0, 20, 4, 32, 4, 12), 12, 20)
    side(back.cut(3, 20, 4, 32, 1, 12), front.cut(-4, 20, -3, 32, 1, 12), 0, 20, 4, 12)
    side(front.cut(-1, 20, 0, 32, 1, 12), back.cut(0, 20, 1, 32, 1, 12), 8, 20, 4, 12)
    place(speckled(average(front.cut(-4, 20, 0, 21, 4, 1)), 4, 4, rnd, 0.06), 4, 16)
    place(speckled(average(front.cut(-4, 31, 0, 32, 4, 1)), 4, 4, rnd, 0.06), 8, 16)
    # Background colour that strayed in at an edge of the drawing (a strip on top of a head) takes the colour of the hair.
    bg, hair = front.im.getpixel((2, 2)), average(crown)
    green = bg[1] > 1.6 * max(bg[0], bg[2])   # (the legends were drawn on green)
    px = img.load()
    for y in range(40 * K):
        for x in range(64 * K):
            c = px[x, y]
            if c[3] and (abs(c[0] - bg[0]) + abs(c[1] - bg[1]) + abs(c[2] - bg[2]) < (150 if pink else 60) or (pink and c[1] < 40 and c[0] > 80 and c[2] > 50 and c[0] - c[1] > 70)
                         or (green and c[1] > 30 and c[1] > 1.6 * max(c[0], c[2]) + 8)):   # (or the same pink, or green, in shadow)
                px[x, y] = shade(hair, 1 + (rnd.random() - 0.5) * 0.1)[:3] + (255,)
    if tint:
        r, g, b, a = img.split()
        img = Image.merge('RGBA', (r.point(lambda v: int(v * tint[0])), g.point(lambda v: int(v * tint[1])), b.point(lambda v: int(v * tint[2])), a))
    save(img, A + 'textures/entity/%s.png' % (out or name))

FOLK = ['human_merchant', 'human_farmer', 'human_innkeeper', 'human_guard', 'human_swordsman', 'human_mage', 'human_clerk', 'guildmaster', 'goblin',
        'hobgoblin_guard', 'oni_warrior', 'oni_maiden', 'oni_general', 'orc_worker', 'lizardfolk', 'dwarf_smith', 'dwarf_guard', 'dwarf_king',
        'vale_knight', 'vale_noble', 'vale_king', 'paladin', 'priestess', 'pontiff', 'elf_warden', 'elf_mage', 'elf_lady', 'elf_emperor',
        'beast_warrior', 'beast_hunter', 'beast_trader', 'beast_king',
        'sword_saint', 'hero', 'sage', 'master_smith', 'sovereign']   # FolkEntity.Look (the last five are the legends of 1.4.0)
for name in FOLK:
    skin(name)
skin('orc_raider', 'orc_grunt')
skin('orc_raider', 'orc_brute', (0.8, 0.84, 0.92))   # the same drawing, darker and colder
skin('orc_shaman')
skin('orc_chief')
# The villains of the Labyrinth's halls (1.7.0): VillainEntity.Who.
VILLAINS = {'mirror': 'Seiran, the Mirror Lord', 'warlord': 'Kagemaru, the Undying Warlord', 'tyrant': 'Rakshar, the Calamity King', 'falcon': 'Aldric, the White Falcon', 'puppeteer': 'Dorvanne, the String King', 'chimera': 'Zerumel, the Chimera King', 'count': 'Vessian, the Golden Count', 'marshal': 'Yselle, the Frost Marshal', 'emperor': 'Xal, the Void Emperor', 'admiral': 'Morgath, the Black Tide', 'progenitor': 'Kieran, the Night Progenitor', 'prophet': 'Tenrai, the Rain Prophet'}
for name in VILLAINS:
    skin('villain_' + name)

# The wild creatures of 1.8.0 (WildEntity.Kind): models and pictures by tools/wild.py, from one description each.
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import wild
for name in ('wild_deathguard', 'wild_hollow_magus'):
    skin(name, pink=False)   # (a violet robe is not strayed background)
WILD_IDS = wild.build(A, lambda name: A + 'textures/entity/%s.png' % name)
# The wild creatures of 1.8.0 (WildEntity.Kind): name, (magicules, aura, soul), Tensura skills it is born with, what it leaves.
# Weak ones are about a goblin or a direwolf in Tensura's eyes, the strong ones a calamity: the EP is what Tensura then
# turns into health, attack and armour of its own, and what it pays out when one dies.
T = 'tensura:'
WILD = {
    'wisp': ('Grave Wisp', (600, 200, 40), ['magic_sense'], [('minecraft:bone_meal', 0, 2), ('minecraft:glowstone_dust', 0, 1)]),
    'bone_hound': ('Bone Hound', (900, 600, 60), ['sense_heat_source'], [('minecraft:bone', 1, 3)]),
    'thornling': ('Thornling', (700, 300, 50), ['poison'], [('minecraft:stick', 0, 2), ('minecraft:sweet_berries', 0, 2)]),
    'hex_crow': ('Hex Crow', (800, 400, 50), ['sense_soundwave'], [('minecraft:feather', 1, 3)]),
    'gloom_maw': ('Gloom Maw', (1800, 700, 90), ['corrosion'], [('minecraft:slime_ball', 0, 2), ('minecraft:rotten_flesh', 0, 2)]),
    'crawler': ('Thousand-Leg Crawler', (7000, 5000, 250), ['poison', 'paralysis'], [('minecraft:string', 1, 4), ('minecraft:spider_eye', 0, 2)]),
    'mask_widow': ('Mask Widow', (11000, 7000, 350), ['sticky_steel_thread', 'paralysis'], [('minecraft:string', 3, 7), ('minecraft:spider_eye', 1, 2)]),
    'gazer': ('Gazer', (17000, 5000, 400), ['magic_sense', 'paralysis'], [('minecraft:ender_pearl', 0, 1), ('minecraft:glowstone_dust', 1, 4)]),
    'mire_lantern': ('Mire Lantern', (9000, 6000, 300), ['sense_heat_source', 'self_regeneration'], [('minecraft:glowstone_dust', 2, 5), ('minecraft:cod', 1, 3)]),
    'stitched_brute': ('Stitched Brute', (10000, 15000, 450), ['strength', 'self_regeneration'], [('minecraft:rotten_flesh', 3, 7), ('minecraft:leather', 1, 3)]),
    'deathguard': ('Deathguard', (18000, 22000, 700), ['body_armor', 'strengthen_body', 'coercion'], [('minecraft:iron_ingot', 2, 6), ('minecraft:bone', 2, 5)]),
    'hollow_magus': ('Hollow Magus', (48000, 12000, 1200), ['magic_sense', 'chant_annulment', 'mana_manipulation'], [('minecraft:bone', 2, 5), ('minecraft:lapis_lazuli', 3, 8), ('minecraft:gold_ingot', 1, 4)]),
    'soul_stag': ('Soulreaver Stag', (55000, 35000, 1800), ['drain', 'shadow_motion', 'magic_sense'], [('minecraft:bone', 2, 4), ('minecraft:leather', 2, 4), ('minecraft:soul_lantern', 0, 1)]),
    'storm_roc': ('Storm Roc', (70000, 50000, 1500), ['lightning_manipulation', 'wind_manipulation'], [('minecraft:feather', 6, 14), ('minecraft:gold_nugget', 3, 9)]),
    'rime_drake': ('Rime Drake', (100000, 80000, 2200), ['ice_breath', 'scale_armor', 'sense_heat_source'], [('minecraft:blue_ice', 1, 3), ('minecraft:diamond', 1, 2)]),
    'dune_devourer': ('Dune Devourer', (110000, 110000, 2500), ['earth_manipulation', 'sense_soundwave', 'self_regeneration'], [('minecraft:sand', 8, 16), ('minecraft:gold_ingot', 3, 8), ('minecraft:diamond', 1, 2)]),
    'sorrow_colossus': ('Sorrow Colossus', (160000, 140000, 4000), ['mortal_fear', 'strengthen_body', 'self_regeneration'], [('minecraft:crying_obsidian', 2, 5), ('minecraft:diamond', 2, 4), ('minecraft:emerald', 3, 8)]),
}

def tile(name, size=64):
    return Image.open(ART + name + '.png').convert('RGBA').resize((size, size), Image.LANCZOS)

save(tile('guild_board'), A + 'textures/block/guild_board.png')
save(tile('war_drum_side'), A + 'textures/block/war_drum_side.png')
save(tile('war_drum_top'), A + 'textures/block/war_drum_top.png')
save(cut_out('guild_tag'), A + 'textures/item/guild_tag.png')
save(Image.open(ART + 'icon.png').convert('RGBA').resize((256, 256), Image.LANCZOS), A + 'icon.png')

# ---- models ----
put(A + 'models/block/guild_board.json', {'parent': 'minecraft:block/cube', 'textures': {
    'particle': NS + ':block/guild_board', 'north': NS + ':block/guild_board', 'south': NS + ':block/guild_board', 'east': NS + ':block/guild_board',
    'west': NS + ':block/guild_board', 'up': 'minecraft:block/spruce_planks', 'down': 'minecraft:block/spruce_planks'}})
put(A + 'models/block/war_drum.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': {
    'side': NS + ':block/war_drum_side', 'top': NS + ':block/war_drum_top', 'bottom': 'minecraft:block/spruce_planks'}})
for b in ('guild_board', 'war_drum'):
    put(A + 'blockstates/%s.json' % b, {'variants': {'': {'model': '%s:block/%s' % (NS, b)}}})
    put(A + 'models/item/%s.json' % b, {'parent': '%s:block/%s' % (NS, b)})
    put(D + 'loot_table/blocks/%s.json' % b, table('minecraft:block', (1, [entry(NS + ':' + b)])))
# ---- the Labyrinth's four stones (1.6.0), and its dimension ----
WAYS = {'labyrinth_gate': 'Labyrinth Gate', 'dungeon_door': 'Vault Door', 'labyrinth_descent': 'Way Down', 'labyrinth_return': 'Way Out'}
for name in WAYS:
    save(tile(name), A + 'textures/block/%s.png' % name)
    put(A + 'models/block/%s.json' % name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': '%s:block/%s' % (NS, name)}})
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': '%s:block/%s' % (NS, name)}}})
    put(A + 'models/item/%s.json' % name, {'parent': '%s:block/%s' % (NS, name)})
put(D + 'dimension_type/labyrinth.json', {'ambient_light': 0.12, 'bed_works': True, 'coordinate_scale': 1.0, 'effects': 'minecraft:the_end', 'fixed_time': 18000, 'has_ceiling': False,
                                         'has_raids': False, 'has_skylight': False, 'height': 256, 'infiniburn': '#minecraft:infiniburn_overworld', 'logical_height': 256, 'min_y': 0,
                                         'monster_spawn_block_light_limit': 0, 'monster_spawn_light_level': 0, 'natural': False, 'piglin_safe': True, 'respawn_anchor_works': False, 'ultrawarm': False})
put(D + 'dimension/labyrinth.json', {'type': NS + ':labyrinth', 'generator': {'type': 'minecraft:flat', 'settings': {'biome': 'minecraft:the_void', 'features': False, 'lakes': False, 'layers': []}}})
# Tensura's own format (as its labyrinth.json): the air down there is as thick with magicules as in Tensura's labyrinth.
put(D + 'level_magicule/labyrinth.json', {'modifiers': [{'mode': 'ADD', 'value': 29500.0}], 'regen_modifiers': [{'mode': 'MULTIPLY', 'value': 2.0}], 'world': NS + ':labyrinth'})
# ---- the roads' own blocks (1.2.0): every picture is a Venice drawing at 64 pixels ----
ROADS = {'trodden_road': 'Trodden Road', 'cobbled_road': 'Cobbled Road', 'flagstone_road': 'Flagstone Road', 'bridge_planks': 'Bridge Planks', 'bridge_rail': 'Bridge Rail',
         'road_post': 'Road Post', 'waylamp': 'Waylamp', 'milestone': 'Milestone'}
for name in ('trodden_road', 'cobbled_road', 'flagstone_road', 'bridge_planks', 'milestone', 'waylamp', 'road_post'):
    t = tile(name)
    if name == 'trodden_road':   # the drawing came out the colour of sand: earth is browner and duller
        from PIL import ImageEnhance
        t = ImageEnhance.Color(t).enhance(0.72)
        t = Image.merge('RGBA', [c.point(lambda v, k=k: int(v * k)) for c, k in zip(t.split(), (0.80, 0.74, 0.70, 1))])
    save(t, A + 'textures/block/%s.png' % name)
for name in ('trodden_road', 'cobbled_road', 'flagstone_road'):   # turned four ways by where it lies, so a road does not look stamped
    put(A + 'models/block/%s.json' % name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': '%s:block/%s' % (NS, name)}})
    put(A + 'blockstates/%s.json' % name, {'variants': {'': [{'model': '%s:block/%s' % (NS, name), 'y': y} for y in (0, 90, 180, 270)]}})
put(A + 'models/block/bridge_planks.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + ':block/bridge_planks'}})
put(A + 'blockstates/bridge_planks.json', {'variants': {'': {'model': NS + ':block/bridge_planks'}}})
for part in ('post', 'side', 'inventory'):
    put(A + 'models/block/bridge_rail_%s.json' % part, {'parent': 'minecraft:block/fence_' + part, 'textures': {'texture': NS + ':block/bridge_planks'}})
put(A + 'blockstates/bridge_rail.json', {'multipart': [{'apply': {'model': NS + ':block/bridge_rail_post'}}] + [
    {'when': {side: 'true'}, 'apply': {'model': NS + ':block/bridge_rail_side', 'y': y, 'uvlock': True}} for side, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))]})

def box(x0, y0, z0, x1, y1, z1, side, top):
    """A box of a model, its four sides showing one whole picture and its ends another."""
    faces = {f: {'texture': '#' + side, 'uv': [0, 0, 16, 16]} for f in ('north', 'south', 'east', 'west')}
    faces['up'] = {'texture': '#' + top, 'uv': [x0, z0, x1, z1]}
    faces['down'] = {'texture': '#' + top, 'uv': [x0, z0, x1, z1]}
    return {'from': [x0, y0, z0], 'to': [x1, y1, z1], 'faces': faces}

put(A + 'models/block/road_post.json', {'parent': 'minecraft:block/block', 'textures': {'particle': NS + ':block/road_post', 'side': NS + ':block/road_post'},
                                        'elements': [box(5, 0, 5, 11, 16, 11, 'side', 'side')]})
put(A + 'models/block/waylamp.json', {'parent': 'minecraft:block/block', 'textures': {'particle': NS + ':block/waylamp', 'lamp': NS + ':block/waylamp', 'wood': NS + ':block/road_post'},
                                      'elements': [box(5, 0, 5, 11, 2, 11, 'wood', 'wood'), box(3, 2, 3, 13, 12, 13, 'lamp', 'wood'), box(2, 12, 2, 14, 14, 14, 'wood', 'wood')]})
put(A + 'models/block/milestone.json', {'parent': 'minecraft:block/block', 'textures': {'particle': NS + ':block/milestone', 'stone': NS + ':block/milestone'},
                                        'elements': [box(2, 0, 2, 14, 16, 14, 'stone', 'stone')]})
for name in ('road_post', 'waylamp', 'milestone'):
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': '%s:block/%s' % (NS, name)}}})
for name in ROADS:
    put(A + 'models/item/%s.json' % name, {'parent': '%s:block/%s' % (NS, 'bridge_rail_inventory' if name == 'bridge_rail' else name)})
    put(D + 'loot_table/blocks/%s.json' % name, table('minecraft:block', (1, [entry(NS + ':' + name)])))
put(R + 'data/minecraft/tags/block/mineable/axe.json', {'replace': False, 'values': [NS + ':' + b for b in ('guild_board', 'war_drum', 'bridge_planks', 'bridge_rail', 'road_post', 'waylamp') + tuple('standard_' + n for n in ('federation', 'ironhold', 'brightmoor', 'valemont', 'solenne', 'evergrove', 'fangmarch'))]})
put(R + 'data/minecraft/tags/block/mineable/pickaxe.json', {'replace': False, 'values': [NS + ':' + b for b in ('cobbled_road', 'flagstone_road', 'milestone')]})
put(R + 'data/minecraft/tags/block/mineable/shovel.json', {'replace': False, 'values': [NS + ':trodden_road']})
put(R + 'data/minecraft/tags/block/wooden_fences.json', {'replace': False, 'values': [NS + ':bridge_rail']})
put(R + 'data/minecraft/tags/item/wooden_fences.json', {'replace': False, 'values': [NS + ':bridge_rail']})

# ---- the nations' standards (1.3.0): each cloth is a Venice drawing; a pole two blocks tall with the cloth hung from a crossbar ----
STANDARDS = {'federation': 'Standard of the Stormwood Federation', 'ironhold': 'Standard of Ironhold', 'brightmoor': 'Standard of Brightmoor', 'valemont': 'Standard of Valemont',
             'solenne': 'Standard of Solenne', 'evergrove': 'Standard of the Evergrove', 'fangmarch': 'Standard of Fangmarch'}
WOOL = {'federation': 'light_blue', 'ironhold': 'orange', 'brightmoor': 'lime', 'valemont': 'yellow', 'solenne': 'white', 'evergrove': 'cyan', 'fangmarch': 'red'}
for nation in STANDARDS:
    name = 'standard_' + nation
    save(tile(name, 128), A + 'textures/block/%s.png' % name)
    cloth = {'texture': '#cloth', 'uv': [1, 0, 15, 16]}
    put(A + 'models/block/%s.json' % name, {'parent': 'minecraft:block/block', 'textures': {'particle': NS + ':block/' + name, 'cloth': NS + ':block/' + name, 'wood': NS + ':block/road_post'},
        'elements': [box(7, 0, 8, 9, 32, 10, 'wood', 'wood'), box(1, 29, 7.5, 15, 30, 8.5, 'wood', 'wood'),
                     {'from': [1, 11, 7.6], 'to': [15, 29, 8.0], 'faces': {'north': dict(cloth), 'south': dict(cloth)}}],
        'display': {'gui': {'rotation': [0, 180, 0], 'translation': [0, -3.5, 0], 'scale': [0.5, 0.5, 0.5]},
                    'ground': {'translation': [0, 2, 0], 'scale': [0.3, 0.3, 0.3]}, 'fixed': {'translation': [0, -3, 0], 'scale': [0.5, 0.5, 0.5]},
                    'thirdperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 0, 1], 'scale': [0.4, 0.4, 0.4]},
                    'firstperson_righthand': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]}}})
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': '%s:block/%s' % (NS, name)}}})
    put(A + 'models/item/%s.json' % name, {'parent': '%s:block/%s' % (NS, name)})
    put(D + 'loot_table/blocks/%s.json' % name, table('minecraft:block', (1, [entry(NS + ':' + name)])))
    put(D + 'recipe/%s.json' % name, {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'ingredients': [{'item': NS + ':road_post'}, {'item': 'minecraft:%s_wool' % WOOL[nation]}],
                                      'result': {'id': NS + ':' + name, 'count': 1}})

def shapeless(name, count, *things):
    put(D + 'recipe/%s.json' % name, {'type': 'minecraft:crafting_shapeless', 'category': 'building', 'ingredients': [{'item': t} for t in things],
                                      'result': {'id': NS + ':' + name, 'count': count}})

shapeless('trodden_road', 4, 'minecraft:dirt', 'minecraft:dirt', 'minecraft:gravel', 'minecraft:gravel')
shapeless('cobbled_road', 4, 'minecraft:cobblestone', 'minecraft:cobblestone', 'minecraft:gravel', 'minecraft:gravel')
shapeless('flagstone_road', 4, 'minecraft:sandstone', 'minecraft:sandstone', 'minecraft:sand', 'minecraft:sand')
shapeless('bridge_planks', 4, 'minecraft:spruce_planks', 'minecraft:spruce_planks', 'minecraft:spruce_planks', 'minecraft:iron_nugget')
shapeless('bridge_rail', 3, NS + ':bridge_planks', 'minecraft:stick', 'minecraft:stick')
shapeless('road_post', 4, NS + ':bridge_planks', NS + ':bridge_planks')
shapeless('waylamp', 1, NS + ':road_post', 'minecraft:lantern')
put(D + 'recipe/milestone.json', {'type': 'minecraft:stonecutting', 'ingredient': {'item': 'minecraft:stone'}, 'result': {'id': NS + ':milestone', 'count': 1}})

put(A + 'models/item/guild_tag.json', {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':item/guild_tag'}})
EGGS = {'folk': 'Townsperson', 'soldier': 'Soldier', 'leader': 'Leader', 'orc_grunt': 'Horde Grunt', 'orc_brute': 'Horde Brute', 'orc_shaman': 'Horde Shaman', 'orc_chief': 'Horde Chief'}
for e in EGGS:
    put(A + 'models/item/%s_spawn_egg.json' % e, {'parent': 'minecraft:item/template_spawn_egg'})
put(D + 'recipe/guild_board.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['PPP', 'PBP', 'PPP'],
                                   'key': {'P': {'item': 'minecraft:paper'}, 'B': {'tag': 'minecraft:planks'}}, 'result': {'id': NS + ':guild_board', 'count': 1}})

# ---- names ----
SUB = {'quest_take': 'A notice is taken', 'quest_done': 'A job is paid', 'rank_up': 'A rank is earned', 'war_drum': 'War drum beats', 'orc_grunt': 'Orc grunts',
       'shield_up': 'Shield raised', 'shield_block': 'Blow turned aside', 'shield_break': 'Guard broken', 'hex_chant': 'Shaman chants', 'hex_strike': 'Hex strikes',
       'hex_mend': 'Shaman mends', 'spell_chant': 'Mage chants', 'spell_strike': 'Spell strikes', 'chief_windup': 'Chief draws back', 'chief_cleave': 'Chief cleaves',
       'chief_charge': 'Chief charges', 'chief_dazed': 'Chief reels', 'chief_roar': 'Chief roars',
       'war_horn': 'War horn sounds', 'siege_cheer': 'Soldiers cheer', 'siege_fall': 'A gate falls',
       'saint_flash': 'A blade flashes', 'saint_parry': 'A blow is parried', 'hero_radiance': 'Light bursts', 'sovereign_orb': 'Dark magic gathers',
       'sovereign_blink': 'Something moves unseen', 'legend_boon': 'A boon is given',
       'labyrinth_descend': 'Someone goes deeper', 'labyrinth_return': 'Someone returns', 'labyrinth_cleared': 'A seal grinds open', 'ult_mirror': 'A world of mirrors shatters', 'ult_warlord': 'Stars fall', 'ult_tyrant': 'A thousand blades cut', 'ult_falcon': 'The sun goes dark', 'ult_puppeteer': 'Threads pull tight', 'ult_chimera': 'A king hunts', 'ult_count': 'Time stops', 'ult_marshal': 'The world freezes', 'ult_emperor': 'A sun of ruin gathers', 'ult_admiral': 'The abyss opens', 'ult_progenitor': 'Thorns lash out', 'ult_prophet': 'Heaven and earth come undone'}   # Sounds.EFFECTS
VOICES = {'merchant': 'Merchant', 'farmer': 'Farmer', 'innkeeper': 'Innkeeper', 'guard': 'Guard', 'swordsman': 'Swordsman', 'mage': 'Mage', 'clerk': 'Guild clerk',
          'guildmaster': 'Guild master', 'goblin': 'Goblin', 'hobgoblin': 'Hobgoblin', 'oni_warrior': 'Warrior', 'oni_maiden': 'Maiden', 'oni_general': 'Lord commander',
          'orc_worker': 'Orc', 'lizardfolk': 'Lizardman', 'dwarf_smith': 'Dwarf', 'dwarf_guard': 'Dwarf guard', 'dwarf_king': 'Dwarf king', 'orc_chief': 'Horde chief',
          'vale_knight': 'Knight', 'vale_noble': 'Noble', 'vale_king': 'King', 'paladin': 'Paladin', 'priestess': 'Priestess', 'pontiff': 'Pontiff',
          'elf_warden': 'Elf warden', 'elf_mage': 'Elf sorcerer', 'elf_lady': 'Elf', 'elf_emperor': 'Elf emperor', 'beast_warrior': 'Beast warrior',
          'beast_hunter': 'Huntress', 'beast_trader': 'Beast trader', 'beast_king': 'Beast king',
          'sword_saint': 'The Sword Saint', 'hero': 'The Hero', 'sage': 'The Sage', 'master_smith': 'The Master Smith', 'sovereign': 'The Demon Sovereign', 'orc_lord': 'The Lord of the Horde'}
lang = {'itemGroup.living_world': 'Tensura: Living World', 'block.living_world.guild_board': 'Guild Notice Board', 'block.living_world.war_drum': 'Horde War Drum',
        'item.living_world.guild_tag': 'Guild Tag', 'entity.living_world.legend': 'Legend', 'entity.living_world.villain': 'Villain of the Labyrinth'}
VOICES.update({'villain_' + v: t for v, t in VILLAINS.items()})
for e, title in EGGS.items():
    lang['entity.living_world.' + e] = title
    lang['item.living_world.%s_spawn_egg' % e] = title + ' Spawn Egg'
for s, text in SUB.items():
    lang['subtitles.living_world.sfx.' + s] = text
for v, text in VOICES.items():
    lang['subtitles.living_world.voice.' + v] = text + ' speaks'
for name, title in list(ROADS.items()) + list(WAYS.items()):
    lang['block.living_world.' + name] = title
for nation, title in STANDARDS.items():
    lang['block.living_world.standard_' + nation] = title
MOMENT = {'idle': '%s stirs', 'hurt': '%s is hurt', 'death': '%s dies', 'skill': '%s strikes'}
for rid, (title, _, _, _) in WILD.items():
    lang['entity.living_world.' + rid] = title
    lang['item.living_world.%s_spawn_egg' % rid] = title + ' Spawn Egg'
    lang['subtitles.living_world.voice.wild_' + rid] = title + ' speaks'
    for moment, text in MOMENT.items():
        lang['subtitles.living_world.sfx.wild_%s_%s' % (rid, moment)] = text % title
put(A + 'lang/en_us.json', lang)

# ---- drops and chests (vanilla things only: a loot file that names a missing mod's item is thrown away whole;
# Tensura's coins and goods are handed out in code, by the guild and the shops) ----
drops = {
    'orc_grunt': [(1, [entry('minecraft:rotten_flesh', 0, 2)]), (1, [entry('minecraft:iron_nugget', 0, 3)]), (1, [entry('minecraft:leather', chance=0.25)])],
    'orc_brute': [(1, [entry('minecraft:rotten_flesh', 1, 2)]), (1, [entry('minecraft:iron_ingot', 0, 2)]), (1, [entry('minecraft:shield', chance=0.08)])],
    'orc_shaman': [(1, [entry('minecraft:bone', 1, 3)]), (1, [entry('minecraft:glowstone_dust', 0, 2)]), (1, [entry('minecraft:experience_bottle', chance=0.3)])],
    'orc_chief': [(1, [entry('minecraft:gold_ingot', 3, 7)]), (1, [entry('minecraft:iron_ingot', 4, 9)]), (1, [entry('minecraft:diamond', 1, 2)]),
                  (1, [entry('minecraft:emerald', 2, 5)])],
}
for rid, pools in drops.items():
    put(D + 'loot_table/entities/%s.json' % rid, table('minecraft:entity', *pools))
some = lambda lo, hi: {'type': 'minecraft:uniform', 'min': lo, 'max': hi}
put(D + 'loot_table/chests/war_camp.json', table('minecraft:chest', (some(5, 8), [
    entry('minecraft:iron_ingot', 2, 6, 10), entry('minecraft:gold_ingot', 1, 4, 8), entry('minecraft:bread', 2, 6, 10), entry('minecraft:wheat', 4, 12, 8),
    entry('minecraft:leather', 2, 5, 8), entry('minecraft:emerald', 1, 4, 6), entry('minecraft:arrow', 4, 12, 8), entry('minecraft:iron_sword', 1, 1, 4),
    entry('minecraft:saddle', 1, 1, 3), entry('minecraft:diamond', 1, 2, 2), entry('minecraft:golden_apple', 1, 1, 2)])))
put(D + 'loot_table/chests/wayside.json', table('minecraft:chest', (some(2, 4), [
    entry('minecraft:bread', 1, 4, 10), entry('minecraft:apple', 1, 3, 8), entry('minecraft:torch', 2, 8, 8), entry('minecraft:string', 1, 4, 6),
    entry('minecraft:map', 1, 1, 3), entry('minecraft:iron_nugget', 2, 8, 6), entry('minecraft:cooked_beef', 1, 3, 6)])))
put(D + 'loot_table/chests/keep.json', table('minecraft:chest', (some(4, 6), [
    entry('minecraft:emerald', 2, 6, 10), entry('minecraft:gold_ingot', 2, 5, 8), entry('minecraft:iron_ingot', 3, 8, 10), entry('minecraft:book', 1, 3, 6),
    entry('minecraft:diamond', 1, 2, 3), entry('minecraft:iron_chestplate', 1, 1, 3), entry('minecraft:name_tag', 1, 1, 3)])))
put(D + 'loot_table/chests/mine.json', table('minecraft:chest', (some(4, 6), [
    entry('minecraft:raw_iron', 3, 9, 10), entry('minecraft:raw_gold', 2, 6, 8), entry('minecraft:coal', 4, 12, 10), entry('minecraft:diamond', 1, 3, 4),
    entry('minecraft:iron_pickaxe', 1, 1, 5), entry('minecraft:rail', 4, 12, 6), entry('minecraft:tnt', 1, 3, 3), entry('minecraft:redstone', 3, 9, 6)])))

# ---- Tensura: how strong each raider is in its eyes (its own format, as its own mobs have), and its tags.
# Magicule + aura is the EP; it is set near health x 100, which is what the guild goes by where Tensura is absent.
EP = {'orc_grunt': (2400, 600, 60, []), 'orc_brute': (3500, 1500, 100, ['tensura:pain_resistance']),
      'orc_shaman': (2400, 300, 60, ['tensura:magic_sense']), 'orc_chief': (16000, 6000, 400, ['tensura:pain_resistance', 'tensura:magic_sense'])}
for rid, (magicule, aura, spirit, skills) in EP.items():
    put(D + 'entity_existence/%s.json' % rid, {'type': NS + ':' + rid, 'abilities': skills, 'max_aura': aura, 'max_magicule': magicule,
                                              'min_aura': aura, 'min_magicule': magicule, 'spiritualHealth': spirit})
# The townspeople too, so that Tensura (its skills that read EP, its "analysis") sees a guard as a guard and a king as a king.
# These match FolkEntity.power.
PEOPLE_EP = {'folk': (600, 200, 60, []), 'soldier': (4000, 2000, 150, []), 'leader': (150000, 100000, 1000, ['tensura:pain_resistance', 'tensura:magic_sense']),
             # A legend (1.4.0): half a million EP to begin with; Legends.java makes each one what it is from there.
             'legend': (300000, 200000, 4000, ['tensura:pain_resistance', 'tensura:magic_sense', 'tensura:thought_acceleration']),
             # A villain of the Labyrinth (1.7.0): 100,000 EP to begin with, times what its floor's depth makes it (Labyrinth.times).
             'villain': (60000, 40000, 2500, ['tensura:pain_resistance', 'tensura:magic_sense'])}
for rid, (magicule, aura, spirit, skills) in PEOPLE_EP.items():
    put(D + 'entity_existence/%s.json' % rid, {'type': NS + ':' + rid, 'abilities': skills, 'max_aura': aura, 'max_magicule': magicule,
                                              'min_aura': aura, 'min_magicule': magicule, 'spiritualHealth': spirit})
orcs = [{'id': NS + ':' + rid, 'required': False} for rid in EP]
# The people of the towns and the soldiers of the armies are people in Tensura's eyes: it counts them, as it counts its own
# knights and villagers, when it reckons the souls somebody has taken (its "human_like" tag, read in its DeathHandler).
put(R + 'data/tensura/tags/entity_type/human_like.json', {'replace': False, 'values': [{'id': NS + ':' + e, 'required': False} for e in ('folk', 'soldier', 'leader')]})
assert sorted(WILD) == sorted(WILD_IDS), 'tools/wild.py and WILD must name the same creatures'
for rid, (title, (magicule, aura, spirit), skills, loot) in WILD.items():
    put(D + 'entity_existence/%s.json' % rid, {'type': NS + ':' + rid, 'abilities': [T + k for k in skills], 'max_aura': aura, 'max_magicule': magicule,
                                              'min_aura': aura, 'min_magicule': magicule, 'spiritualHealth': spirit})
    put(D + 'loot_table/entities/%s.json' % rid, table('minecraft:entity', *[(1, [entry(item, lo, hi)]) for item, lo, hi in loot]))
    put(A + 'models/item/%s_spawn_egg.json' % rid, {'parent': 'minecraft:item/template_spawn_egg'})
wilds = [{'id': NS + ':' + rid, 'required': False} for rid in WILD]
for tag in ('monster', 'hostile_monster'):
    put(R + 'data/tensura/tags/entity_type/%s.json' % tag, {'replace': False, 'values': orcs + [{'id': NS + ':villain', 'required': False}] + wilds})
UNDEAD = ['wisp', 'bone_hound', 'deathguard', 'hollow_magus', 'soul_stag', 'stitched_brute']
for tag in ('undead', 'sensitive_to_smite'):
    put(R + 'data/minecraft/tags/entity_type/%s.json' % tag, {'replace': False, 'values': [NS + ':' + u for u in UNDEAD]})
put(R + 'data/minecraft/tags/entity_type/sensitive_to_bane_of_arthropods.json', {'replace': False, 'values': [NS + ':crawler', NS + ':mask_widow']})
put(R + 'data/minecraft/tags/entity_type/fall_damage_immune.json', {'replace': False, 'values': [NS + ':' + u for u in ('wisp', 'hex_crow', 'gazer', 'storm_roc')]})
put(R + 'data/minecraft/tags/entity_type/freeze_immune_entity_types.json', {'replace': False, 'values': [NS + ':rime_drake']})

# ---- where each kind of place may stand, and how far apart ----
# Distances are in chunks (16 blocks). The great places are rare and far from one another on purpose.
W = D + 'worldgen/'
# The game refuses most spots itself (water under a wall, ground too broken: about three in four of them), so the
# figures here are how far apart the spots it TRIES are; what stands in the world is a good deal rarer. Measured in
# the picture run, which logs how far away the nearest of each really is.
FOREST = ['minecraft:forest', 'minecraft:flower_forest', 'minecraft:birch_forest', 'minecraft:old_growth_birch_forest', 'minecraft:cherry_grove', 'minecraft:meadow',
          'minecraft:taiga', 'minecraft:old_growth_pine_taiga', 'minecraft:old_growth_spruce_taiga']
PLAIN = ['minecraft:plains', 'minecraft:sunflower_plains', 'minecraft:savanna', 'minecraft:snowy_plains', 'minecraft:meadow']
WILD = sorted(set(FOREST + PLAIN + ['minecraft:savanna_plateau', 'minecraft:badlands', 'minecraft:snowy_taiga', 'minecraft:dark_forest', 'minecraft:windswept_hills',
                                    'minecraft:windswept_forest', 'minecraft:windswept_savanna', 'minecraft:grove', 'minecraft:desert']))
OPEN = PLAIN + ['minecraft:savanna_plateau', 'minecraft:badlands', 'minecraft:desert', 'minecraft:windswept_hills', 'minecraft:windswept_savanna', 'minecraft:snowy_slopes']
HIGH = WILD + ['minecraft:stony_peaks', 'minecraft:jagged_peaks', 'minecraft:frozen_peaks', 'minecraft:snowy_slopes', 'minecraft:windswept_gravelly_hills', 'minecraft:wooded_badlands']
GRASS = ['minecraft:plains', 'minecraft:sunflower_plains', 'minecraft:meadow', 'minecraft:flower_forest', 'minecraft:birch_forest']          # Valemont: rich farmland
COLD = ['minecraft:snowy_plains', 'minecraft:snowy_taiga', 'minecraft:taiga', 'minecraft:meadow', 'minecraft:plains', 'minecraft:grove', 'minecraft:windswept_hills']   # Solenne: the cold north
DEEP = ['minecraft:dark_forest', 'minecraft:old_growth_birch_forest', 'minecraft:old_growth_pine_taiga', 'minecraft:old_growth_spruce_taiga', 'minecraft:jungle',
        'minecraft:sparse_jungle', 'minecraft:bamboo_jungle', 'minecraft:forest', 'minecraft:flower_forest', 'minecraft:birch_forest']   # the Evergrove: the oldest woods
DRY = ['minecraft:savanna', 'minecraft:savanna_plateau', 'minecraft:windswept_savanna', 'minecraft:badlands', 'minecraft:wooded_badlands', 'minecraft:desert',
       'minecraft:sparse_jungle']   # Fangmarch: the hot country
PLACES = (  # kind, name, biomes, spacing, separation, salt, keep clear of (set, chunks)
    ('capital', 'stormwood_capital', FOREST, 44, 22, 88120301, None),
    ('town', 'brightmoor_town', PLAIN, 40, 20, 88120302, ('stormwood_capital', 12)),
    ('hold', 'ironhold', HIGH, 36, 18, 88120303, None),
    # (Open country only: in a forest the trees grow straight through a camp.)
    ('camp', 'war_camp', OPEN, 18, 8, 88120304, ('brightmoor_town', 10)),
    ('wayside', 'wayside_camp', OPEN, 14, 6, 88120305, ('war_camp', 5)),
    # 1.1.0: the seats of four more nations. Each keeps well clear of the monsters' capital or of a town, so that no two great places crowd one another.
    ('citadel', 'valemont_citadel', GRASS, 48, 24, 88120306, ('brightmoor_town', 14)),
    ('cathedral', 'solenne_cathedral', COLD, 48, 24, 88120307, ('stormwood_capital', 16)),
    ('grove', 'evergrove', DEEP, 44, 22, 88120308, ('stormwood_capital', 12)),
    ('den', 'fangmarch_den', DRY, 44, 22, 88120309, ('brightmoor_town', 12)),
    # 1.6.0: the ways down. Gates are few; dungeon mouths are many.
    ('gate', 'labyrinth_gate', sorted(set(GRASS + FOREST + OPEN + COLD + DRY)), 36, 14, 88120310, ('brightmoor_town', 6)),
    ('dungeon', 'dungeon_ruin', sorted(set(GRASS + FOREST + OPEN + COLD + DRY + DEEP)), 22, 9, 88120311, ('labyrinth_gate', 6)),
)
for kind, name, biomes, spacing, separation, salt, clear in PLACES:
    put(D + 'tags/worldgen/biome/has_structure/%s.json' % name, {'values': biomes})
    put(W + 'structure/%s.json' % name, {'type': NS + ':coded', 'kind': kind, 'biomes': '#%s:has_structure/%s' % (NS, name), 'step': 'surface_structures',
                                         'terrain_adaptation': 'none' if kind == 'hold' else 'beard_thin',
                                         # No monsters appear by themselves inside a town's walls.
                                         'spawn_overrides': {} if kind == 'camp' else {'monster': {'bounding_box': 'full', 'spawns': []}}})
    placement = {'type': 'minecraft:random_spread', 'spacing': spacing, 'separation': separation, 'salt': salt}
    if clear:
        placement['exclusion_zone'] = {'other_set': NS + ':' + clear[0], 'chunk_count': clear[1]}
    put(W + 'structure_set/%s.json' % name, {'structures': [{'structure': NS + ':' + name, 'weight': 1}], 'placement': placement})
put(D + 'tags/worldgen/structure/settlements.json', {'values': [NS + ':stormwood_capital', NS + ':brightmoor_town', NS + ':ironhold', NS + ':valemont_citadel',
                                                              NS + ':solenne_cathedral', NS + ':evergrove', NS + ':fangmarch_den']})
print('assets written')
