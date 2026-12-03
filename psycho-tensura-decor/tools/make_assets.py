#!/usr/bin/env python3
"""Makes everything in the mod that is not Java: every block's picture and model, its name, its drop, its
recipe and its tags, from the drawings in tools/art/ (which tools/make_art.py has Venice draw) and from the
lists below. It also writes the list of blocks that the mod itself reads when the game starts
(psycho_decor_blocks.json), so a block is added HERE and nowhere else.

Run from the mod's folder: python3 tools/make_assets.py. It needs no network."""
import json, os, random, re, shutil
from PIL import Image, ImageDraw, ImageEnhance

R = 'src/main/resources/'
A = R + 'assets/psycho_decor/'
D = R + 'data/psycho_decor/'
MC = R + 'data/minecraft/'
ART = 'tools/art/'
TEMPLATES = 'tools/templates/'   # the game's own block state files for stairs, fences and so on, copied from its jar
NS = 'psycho_decor'
S = 64   # pixels a block face

def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=1, ensure_ascii=False)
        f.write('\n')

def save(img, name):
    path = A + 'textures/block/%s.png' % name
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)

def strip(frames, name, frametime, interpolate=False):
    """An animated picture: its frames one under another, and the small file that says how fast to play them."""
    out = Image.new('RGBA', (S, S * len(frames)))
    for i, frame in enumerate(frames):
        out.paste(frame, (0, i * S))
    save(out, name)
    put(A + 'textures/block/%s.png.mcmeta' % name, {'animation': {'frametime': frametime, 'interpolate': interpolate}})

for folder in (A + 'textures/block', A + 'models', A + 'blockstates', D, MC):
    shutil.rmtree(folder, ignore_errors=True)

# ---------------------------------------------------------------------------------------------- pictures

def tile(name):
    return Image.open(ART + name + '.png').convert('RGBA').resize((S, S), Image.LANCZOS)

def bright(im, k):
    return ImageEnhance.Brightness(im.convert('RGB')).enhance(k).convert('RGBA')

def flat(colour, seed, spread=10):
    rnd = random.Random(seed)
    im = Image.new('RGBA', (S, S))
    for y in range(S):
        for x in range(S):
            k = rnd.randint(-spread, spread)
            im.putpixel((x, y), tuple(max(0, min(255, c + k)) for c in colour) + (255,))
    return im

def scrolled(im, dx, dy):
    out = Image.new('RGBA', (S, S))
    for ox in (dx % S - S, dx % S):
        for oy in (dy % S - S, dy % S):
            out.paste(im, (ox, oy))
    return out

DRAWN = ('cabin_planks', 'dark_planks', 'log_side', 'log_end', 'shingles', 'blue_roof_tiles', 'red_roof_tiles', 'thatch', 'plaster',
         'flagstone', 'river_stone', 'tatami', 'cloth_blue', 'cloth_red', 'leaves', 'flowers', 'crate', 'keg_side', 'keg_top', 'drawer',
         'scroll_shelf', 'stone_bricks', 'cabin_window', 'shoji', 'soil', 'brass', 'iron')
def evened(im):
    """Takes the slow drift of light and dark out of a drawing (a wall darker towards the bottom, a glow in the middle), which
    would show as a band across every block of a wall, and leaves its detail alone."""
    from PIL import ImageFilter, ImageChops, ImageStat
    rgb = im.convert('RGB')
    big = Image.new('RGB', (S * 3, S * 3))
    for x in range(3):
        for y in range(3):
            big.paste(rgb, (x * S, y * S))
    drift = big.filter(ImageFilter.GaussianBlur(14)).crop((S, S, 2 * S, 2 * S))
    mean = tuple(int(v) for v in ImageStat.Stat(rgb).mean)
    out = ImageChops.add(ImageChops.subtract(rgb, drift, 1, 128), Image.new('RGB', (S, S), mean), 1, -128)
    return out.convert('RGBA')

EVEN = ('plaster', 'cloth_blue', 'cloth_red', 'tatami', 'soil', 'brass', 'iron', 'leaves', 'flowers', 'thatch', 'flagstone', 'river_stone', 'stone_bricks', 'cabin_planks', 'dark_planks')
T = {name: (evened(tile(name)) if name in EVEN else tile(name)) for name in DRAWN}
def glazed(im):
    """The window drawing with its four panes made into glass you can see through: the frame and glazing bars stay solid,
    the dark glass turns clear, and the pale reflections on it stay as a sheen."""
    out = im.copy()
    px = out.load()
    for y in range(S):
        for x in range(S):
            r, g, b, _ = px[x, y]
            lum = (r * 3 + g * 6 + b) // 10
            inside = 8 < x < 56 and 8 < y < 56
            if inside and (lum < 135 or b > r + 6):
                px[x, y] = (r, g, b, max(70, min(215, 60 + (lum - 55) * 3 // 2)))
    return out
T['cabin_window'] = glazed(T['cabin_window'])
for name, im in T.items():
    save(im, name)

# Lit things breathe a little: the same drawing a touch brighter and dimmer, blended by the game.
for name, ks in (('paper_lantern', (1.0, 1.07, 0.96, 1.04, 0.98, 1.08)), ('red_lantern', (1.0, 1.07, 0.96, 1.04, 0.98, 1.08)),
                 ('crystal', (0.9, 1.0, 1.12, 1.2, 1.12, 1.0))):
    strip([bright(tile(name), k) for k in ks], name, 6, True)
water = evened(tile('water'))
strip([scrolled(water, i * 4, i * 2) for i in range(16)], 'water', 3, True)   # 16 steps of 4 and 2 pixels: back where it began
fire = tile('fire')
strip([bright(f, k) for f, k in ((fire, 1.0), (fire.transpose(Image.FLIP_LEFT_RIGHT), 1.1), (fire, 0.92), (fire.transpose(Image.FLIP_LEFT_RIGHT), 1.0))], 'fire', 4, True)

save(bright(T['dark_planks'], 0.45), 'scabbard')   # dark lacquer

# The same surface slid sideways, so that a wall of one block is not the same picture over and over: boards and courses
# still line up, and where two blocks meet looks like the end of one board and the start of the next.
SLID = {}
def slid(name, steps=4, down=False):
    SLID[name] = steps
    for i in range(1, steps):
        save(scrolled(T[name], i * S // steps + (5 if i % 2 else -3), (i * S // steps) if down else 0), '%s_%d' % (name, i))
for name in ('cabin_planks', 'dark_planks', 'log_side', 'shingles', 'blue_roof_tiles', 'red_roof_tiles', 'thatch', 'stone_bricks', 'tatami'):
    slid(name)
for name in ('plaster', 'leaves', 'flowers'):
    slid(name, down=True)

def wobble(rnd, n, most=0.9):
    """n numbers that drift a little, for an edge that was cut by hand and not with a ruler."""
    out, v = [], 0.0
    for _ in range(n):
        v = max(-most, min(most, v + rnd.uniform(-0.25, 0.25)))
        out.append(v)
    return out

def beams(seed, *lines):
    """Old plaster in a frame of dark timber, with more timbers across it. The timbers are hand-hewn: no edge is quite
    straight, no two are the same width, and the plaster is grubby where it meets them."""
    rnd = random.Random(seed)
    from PIL import ImageFilter
    mask = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(mask)
    w = wobble(rnd, S, 0.8)
    for i in range(S):   # half a beam at each edge (two blocks make a whole one); only its inner edge wanders
        d.line((i, 0, i, 3 + w[i]), fill=255); d.line((i, S - 4 - w[(i + 20) % S], i, S), fill=255)
        d.line((0, i, 3 + w[(i + 40) % S], i), fill=255); d.line((S - 4 - w[(i + 9) % S], i, S, i), fill=255)
    for (x0, y0, x1, y1) in lines:
        width = rnd.uniform(6.5, 9.5)
        wa, wb = wobble(rnd, S + 1), wobble(rnd, S + 1)
        for i in range(S + 1):
            t = i / S
            x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t
            d.line((x, y - width / 2 + wa[i], x, y + width / 2 + wb[i]), fill=255, width=2)
    im = T['plaster'].copy()
    grime = mask.filter(ImageFilter.GaussianBlur(2.5)).point(lambda v: min(110, v))   # dirt gathered against the wood
    im.paste(Image.new('RGBA', (S, S), (70, 56, 40, 255)), (0, 0), grime)
    wood = scrolled(T['dark_planks'], rnd.randint(0, S), rnd.randint(0, S))
    shade = mask.filter(ImageFilter.GaussianBlur(1.2))
    im.paste(wood, (0, 0), mask)
    im.paste(Image.new('RGBA', (S, S), (20, 12, 8, 255)), (0, 0), Image.eval(Image.composite(Image.eval(shade, lambda v: 255 - v), Image.new('L', (S, S), 0), mask), lambda v: v // 2))
    return im

save(beams(1), 'timber_plaster')
save(beams(2, (0, 0, S, S), (0, S, S, 0)), 'timber_plaster_cross')
save(beams(3, (0, S, S, 0)), 'timber_plaster_slash')
save(beams(4, (0, 0, S, S)), 'timber_plaster_backslash')

def slime(face):
    """Jelly: a soft body lit from above, mottled, with light caught inside it."""
    rnd = random.Random(7)
    from PIL import ImageFilter
    im = Image.new('RGBA', (S, S))
    for y in range(S):
        for x in range(S):
            k = 1.05 - y / S * 0.45 + rnd.uniform(-0.05, 0.05)
            im.putpixel((x, y), (max(0, min(255, int(86 * k + 14))), max(0, min(255, int(172 * k + 12))), max(0, min(255, int(226 * k + 10))), 255))
    spots = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(spots)
    for _ in range(9):
        x, y, r = rnd.randint(0, S), rnd.randint(0, S), rnd.randint(3, 9)
        d.ellipse((x - r, y - r // 2, x + r, y + r // 2), fill=rnd.randint(40, 110))
    d.ellipse((10, 5, 24, 12), fill=230)   # the gloss, near the top and off to one side
    im.paste(Image.new('RGBA', (S, S), (214, 240, 255, 255)), (0, 0), spots.filter(ImageFilter.GaussianBlur(2)))
    if face:   # two calm eyes, where the front of the statue's body is on this picture; not quite a pair
        d = ImageDraw.Draw(im)
        d.ellipse((19, 42, 24, 53), fill=(22, 36, 70, 255)); d.ellipse((39, 43, 45, 53), fill=(22, 36, 70, 255))
        d.point((21, 44), fill=(235, 245, 255, 255)); d.point((41, 45), fill=(235, 245, 255, 255))
    return im
save(slime(False), 'slime')
save(slime(True), 'slime_face')

def stripes(cloth, name):
    """Painted stripes, faded, their edges not quite straight; the cloth's own weave shows through the paint."""
    rnd = random.Random(len(name))
    im = T[cloth].copy()
    mask = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(mask)
    for x in range(0, S, 16):
        wa, wb = wobble(rnd, S, 0.6), wobble(rnd, S, 0.6)
        for y in range(S):
            d.line((x + wa[y], y, x + 7 + wb[y], y), fill=rnd.randint(190, 235))
    cream = Image.merge('RGBA', [T[cloth].convert('L').point(lambda v, c=c: max(0, min(255, c + (v - 110) // 3))) for c in (236, 226, 204)] + [Image.new('L', (S, S), 255)])
    im.paste(cream, (0, 0), mask)
    save(im, name)
stripes('cloth_red', 'awning_red')
stripes('cloth_blue', 'awning_blue')

def noren():
    from PIL import ImageFilter
    im = T['cloth_blue'].copy()
    mask = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(mask)
    d.ellipse((21, 13, 42, 35), outline=215, width=3)   # a crest painted by hand
    d.arc((25, 17, 38, 31), 200, 330, fill=180, width=2)
    d.line((0, S - 5, S, S - 6), fill=200, width=2)
    im.paste(Image.new('RGBA', (S, S), (236, 226, 204, 255)), (0, 0), mask.filter(ImageFilter.GaussianBlur(0.6)))
    return im
save(noren(), 'noren')

def runes(seed, name):
    """A sign board with writing nobody can read: brush strokes made up from a seed, in the board's part of the picture
    (see BOARD). The board is weathered, darker at its edges, and the ink has faded unevenly."""
    rnd = random.Random(seed)
    from PIL import ImageFilter
    im = scrolled(T['cabin_planks'], rnd.randint(0, S), rnd.randint(0, S))
    edge = Image.new('L', (S, S), 0)
    ImageDraw.Draw(edge).rectangle((8, 16, 55, 47), outline=150, width=2)
    im.paste(Image.new('RGBA', (S, S), (40, 26, 16, 255)), (0, 0), edge.filter(ImageFilter.GaussianBlur(1.2)))
    ink = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(ink)
    x = 12.0
    while x < 48:
        wide = rnd.uniform(4, 7)
        top = 22 + rnd.uniform(-2, 2)
        for _ in range(rnd.randint(2, 4)):   # each glyph: a few strokes, thick where the brush came down
            a = (x + rnd.uniform(0, wide), top + rnd.uniform(0, 17))
            b = (x + rnd.uniform(0, wide), top + rnd.uniform(0, 17))
            d.line((a, b), fill=rnd.randint(170, 240), width=rnd.choice((1, 2, 2, 3)))
        x += wide + rnd.uniform(1.5, 3)
    im.paste(Image.new('RGBA', (S, S), (34, 20, 14, 255)), (0, 0), ink.filter(ImageFilter.GaussianBlur(0.5)))
    save(im, name)
SIGNS = {'inn': 11, 'smithy': 23, 'shop': 37}
for sign, seed in SIGNS.items():
    runes(seed, 'rune_' + sign)

icon = Image.open(ART + 'icon.png').convert('RGBA').resize((256, 256), Image.LANCZOS)
os.makedirs(A, exist_ok=True)
icon.save(A + 'icon.png')

# ------------------------------------------------------------------------------------------------ blocks

WOOD = {'tag': 'minecraft:planks'}
LOGS = {'tag': 'minecraft:logs'}
STONE = {'tag': 'minecraft:stone_crafting_materials'}
CLAY = [{'item': 'minecraft:clay'}, {'item': 'minecraft:calcite'}, {'item': 'minecraft:white_terracotta'}]
TERRACOTTA = {'tag': 'minecraft:terracotta'}
HAY = {'item': 'minecraft:hay_block'}
LEAVES = {'tag': 'minecraft:leaves'}
WOOL = {'tag': 'minecraft:wool'}
LANTERN = {'item': 'minecraft:lantern'}

BLOCKS = []     # what the mod reads: {name, kind, material, ...}
SHAPES = {}     # name: the boxes a player bumps into
NAMES = {}
RECIPES = []    # (block, ingredient, how many)
TAGS = {}       # tag: [blocks]
BOARD = [2, 4, 14, 12]   # the part of a rune picture that is the board (in sixteenths, from the top left)

def tag(name, block):
    TAGS.setdefault(name, []).append(NS + ':' + block)

TOOL = {'wood': 'axe', 'stone': 'pickaxe', 'plant': 'hoe', 'cloth': None, 'paper': 'axe', 'glass': None, 'lamp': 'pickaxe', 'slime': None}

def block(name, kind, material, made_of=None, count=1, title=None, **more):
    BLOCKS.append(dict(name=name, kind=kind, material=material, **more))
    NAMES['block.%s.%s' % (NS, name)] = title or ' '.join(w.capitalize() for w in name.split('_'))
    if TOOL[material]:
        tag('mineable/' + TOOL[material], name)
    if made_of:
        RECIPES.append((name, made_of, count))
    drop = {'type': 'minecraft:item', 'name': NS + ':' + name}
    if kind == 'slab':
        drop['functions'] = [{'function': 'minecraft:set_count', 'count': 2, 'add': False, 'conditions': [
            {'condition': 'minecraft:block_state_property', 'block': NS + ':' + name, 'properties': {'type': 'double'}}]}]
    put(D + 'loot_table/blocks/%s.json' % name, {'type': 'minecraft:block', 'pools': [
        {'rolls': 1, 'entries': [drop], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})

def state(name, obj):
    put(A + 'blockstates/%s.json' % name, obj)

def model(name, parent, textures=None, **more):
    obj = {'parent': parent}
    if textures:
        obj['textures'] = {k: NS + ':block/' + v for k, v in textures.items()}
    obj.update(more)
    put(A + 'models/block/%s.json' % name, obj)

def item(name, parent=None, flat_texture=None):
    if flat_texture:
        put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':block/' + flat_texture}})
    else:
        put(A + 'models/item/%s.json' % name, {'parent': NS + ':block/' + (parent or name)})

def borrowed(name, vanilla):
    """The game's own block state file for one of its blocks, pointed at our models instead."""
    with open(TEMPLATES + vanilla + '.json') as f:
        text = f.read()
    state(name, json.loads(re.sub(r'minecraft:block/' + vanilla, NS + ':block/' + name, text)))

def cube(name, material, made_of, count=1, texture=None, **more):
    block(name, 'cube', material, made_of, count, **more)
    texture = texture or name
    model(name, 'minecraft:block/cube_all', {'all': texture})
    looks = [{'model': NS + ':block/' + name}]
    for i in range(1, SLID.get(texture, 1)):   # the same block with its picture slid along: the game picks one by where the block stands
        model('%s_%d' % (name, i), 'minecraft:block/cube_all', {'all': '%s_%d' % (texture, i)})
        looks.append({'model': '%s:block/%s_%d' % (NS, name, i)})
    state(name, {'variants': {'': looks if len(looks) > 1 else looks[0]}})
    item(name)

def family(name, material, made_of, count=1, stairs=True, wall=False, fence=False, title=None):
    """A building block with its stairs and slab (and a wall or fence), all showing the same picture."""
    cube(name, material, made_of, count, title=title)
    base = title or NAMES['block.%s.%s' % (NS, name)]
    single = base[:-1] if base.endswith('s') and not base.endswith('ss') else base
    look = {'bottom': name, 'top': name, 'side': name}
    own = {'item': NS + ':' + name}
    if stairs:
        n = name + '_stairs'
        block(n, 'stairs', material, made_of, count, title=single + ' Stairs', base=name)
        RECIPES.append((n, own, 1))
        model(n, 'minecraft:block/stairs', look); model(n + '_inner', 'minecraft:block/inner_stairs', look); model(n + '_outer', 'minecraft:block/outer_stairs', look)
        borrowed(n, 'oak_stairs'); item(n); tag('stairs', n)
        n = name + '_slab'
        block(n, 'slab', material, made_of, count * 2, title=single + ' Slab')
        RECIPES.append((n, own, 2))
        model(n, 'minecraft:block/slab', look); model(n + '_top', 'minecraft:block/slab_top', look)
        state(n, {'variants': {'type=bottom': {'model': NS + ':block/' + n}, 'type=top': {'model': NS + ':block/' + n + '_top'}, 'type=double': {'model': NS + ':block/' + name}}})
        item(n); tag('slabs', n)
    if wall:
        n = name + '_wall'
        block(n, 'wall', material, made_of, count, title=single + ' Wall')
        RECIPES.append((n, own, 1))
        model(n + '_post', 'minecraft:block/template_wall_post', {'wall': name}); model(n + '_side', 'minecraft:block/template_wall_side', {'wall': name})
        model(n + '_side_tall', 'minecraft:block/template_wall_side_tall', {'wall': name}); model(n + '_inventory', 'minecraft:block/wall_inventory', {'wall': name})
        borrowed(n, 'cobblestone_wall'); item(n, n + '_inventory'); tag('walls', n)
    if fence:
        n = name + '_fence'
        block(n, 'fence', material, made_of, count, title=single + ' Railing')
        RECIPES.append((n, own, 1))
        model(n + '_post', 'minecraft:block/fence_post', {'texture': name}); model(n + '_side', 'minecraft:block/fence_side', {'texture': name})
        model(n + '_inventory', 'minecraft:block/fence_inventory', {'texture': name})
        borrowed(n, 'oak_fence'); item(n, n + '_inventory'); tag('fences', n); tag('wooden_fences', n)

DIRS = ('north', 'south', 'west', 'east', 'up', 'down')

def boxes(name, parts, particle):
    """A model built of plain boxes. Each part is (x0, y0, z0, x1, y1, z1, look) in sixteenths of a block, the front to the north
    (z = 0). A look is one picture for every face, or a dict naming faces ('up', 'north', ..., 'side' for the four round it, 'all');
    a face's picture may be (picture, quarter turns) or (picture, turns, [the part of the picture to show]). Left alone, a face
    shows the part of its picture that lies where the face is, so neighbouring boxes run on from one another."""
    textures, elements = {'particle': particle}, []
    for part in parts:
        x0, y0, z0, x1, y1, z1, look = part[:7]
        faces = {}
        for d in DIRS:
            if isinstance(look, dict):
                t = look.get(d) or (look.get('side') if d not in ('up', 'down') else None) or look.get('all')
            else:
                t = look
            if t is None:
                continue
            turns, uv = 0, None
            if isinstance(t, tuple):
                t, turns, uv = (t + (None,))[:3]
            textures[t] = t
            face = {'texture': '#' + t}
            if turns:
                face['rotation'] = turns * 90
            if uv:
                face['uv'] = uv
            faces[d] = face
        element = {'from': [x0, y0, z0], 'to': [x1, y1, z1], 'faces': faces}
        if len(part) > 7:
            element['rotation'] = part[7]
        elements.append(element)
    model(name, 'minecraft:block/block', textures, elements=elements)

def facing_state(name):
    state(name, {'variants': {'facing=%s' % d: ({'model': NS + ':block/' + name, 'y': y} if y else {'model': NS + ':block/' + name})
                              for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})

def furniture(name, material, made_of, count, parts, particle, shape=None, title=None, **more):
    """A block with a shape of its own that faces the way it was put down. What a player bumps into is the model's own boxes,
    unless `shape` gives others."""
    block(name, 'decor', material, made_of, count, title=title, **more)
    boxes(name, parts, particle)
    SHAPES[name] = [list(p[:6]) for p in (shape if shape is not None else parts)]
    facing_state(name)
    item(name)

def legs(x0, z0, x1, z1, top, width, look):
    return [(x, 0, z, x + width, top, z + width, look) for x in (x0, x1 - width) for z in (z0, z1 - width)]

P, DK = 'cabin_planks', 'dark_planks'

# Walls, floors and roofs.
family('cabin_planks', 'wood', WOOD, fence=True)
family('dark_planks', 'wood', WOOD, fence=True, title='Dark Cabin Planks')
block('cabin_logs', 'pillar', 'wood', LOGS, title='Cabin Log Wall')
model('cabin_logs', 'minecraft:block/cube_column', {'end': 'log_end', 'side': 'log_side'})
# Unlike the game's logs, the picture on the side shows logs lying flat, which is what a cabin wall is built of. Laid on its
# side the block shows the cut ends at the two ends of the wall, and its logs still lie flat.
boxes('cabin_logs_horizontal', [(0, 0, 0, 16, 16, 16, {'north': 'log_end', 'south': 'log_end', 'up': ('log_side', 1), 'down': ('log_side', 1), 'all': 'log_side'})], 'log_side')
for i in range(1, SLID['log_side']):
    model('cabin_logs_%d' % i, 'minecraft:block/cube_column', {'end': 'log_end', 'side': 'log_side_%d' % i})
state('cabin_logs', {'variants': {'axis=y': [{'model': NS + ':block/cabin_logs' + ('_%d' % i if i else '')} for i in range(SLID['log_side'])],
                                  'axis=z': {'model': NS + ':block/cabin_logs_horizontal'},
                                  'axis=x': {'model': NS + ':block/cabin_logs_horizontal', 'y': 90}}})
item('cabin_logs')
RECIPES.append(('cabin_logs', WOOD, 1))
family('shingles', 'wood', WOOD, title='Wooden Shingles')
family('blue_roof_tiles', 'stone', TERRACOTTA)
family('red_roof_tiles', 'stone', TERRACOTTA)
family('thatch', 'plant', HAY, 4)
cube('plaster', 'stone', CLAY)
for kind, title in (('', 'Timbered Plaster'), ('_cross', 'Timbered Plaster (Cross)'), ('_slash', 'Timbered Plaster (Rising Brace)'), ('_backslash', 'Timbered Plaster (Falling Brace)')):
    cube('timber_plaster' + kind, 'stone', CLAY, title=title)
    RECIPES.append(('timber_plaster' + kind, {'item': NS + ':plaster'}, 1))
family('flagstone', 'stone', STONE)
family('river_stone', 'stone', STONE, wall=True)
family('stone_bricks', 'stone', STONE, wall=True, title='Village Bricks')
cube('tatami', 'plant', HAY, 4)
block('tatami_mat', 'carpet', 'plant', HAY, 12)
RECIPES.append(('tatami_mat', {'item': NS + ':tatami'}, 3))
model('tatami_mat', 'minecraft:block/carpet', {'wool': 'tatami'})
state('tatami_mat', {'variants': {'': {'model': NS + ':block/tatami_mat'}}}); item('tatami_mat')
cube('hedge', 'plant', LEAVES, texture='leaves')
cube('flower_hedge', 'plant', LEAVES, texture='flowers', title='Flowering Hedge')

# Windows and screens that open. Each is a thin panel across the middle of its block, facing the way it was put down.
def opening(name, material, made_of, count, closed, opened, opens, particle, title=None):
    """`opens` is 'swing' (the same open model whichever side) or 'slide' (the panel slides to the side it is hinged on: the
    open model is drawn sliding to the right, and mirrored for the left)."""
    block(name, 'decor', material, made_of, count, title=title, opens=opens)
    boxes(name, closed, particle); boxes(name + '_open', opened, particle)
    SHAPES[name] = [list(p[:6]) for p in closed]; SHAPES[name + '_open'] = [list(p[:6]) for p in opened]
    variants = {}
    if opens == 'slide':
        boxes(name + '_open_left', [(16 - p[3], p[1], p[2], 16 - p[0], p[4], p[5]) + tuple(p[6:]) for p in opened], particle)
    for d, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        turn = {'y': y} if y else {}
        variants['facing=%s,open=false' % d] = dict(model=NS + ':block/' + name, **turn)
        if opens == 'slide':
            variants['facing=%s,hinge=right,open=true' % d] = dict(model=NS + ':block/' + name + '_open', **turn)
            variants['facing=%s,hinge=left,open=true' % d] = dict(model=NS + ':block/' + name + '_open_left', **turn)
        else:
            variants['facing=%s,open=true' % d] = dict(model=NS + ':block/' + name + '_open', **turn)
    state(name, {'variants': variants})
    item(name, flat_texture=name)

WHOLE = [0, 0, 16, 16]
W = 'cabin_window'
# Shut, a window is one sheet. Open, its frame stays and its two halves stand out from it like casements swung wide.
opening(W, 'glass', {'tag': 'c:glass_blocks'}, 2,
        [(0, 0, 7, 16, 16, 9, {'north': W, 'south': W, 'all': 'cabin_planks'})],
        [(0, 14, 7, 16, 16, 9, {'north': W, 'south': W, 'all': 'cabin_planks'}), (0, 0, 7, 16, 2, 9, {'north': W, 'south': W, 'all': 'cabin_planks'}),
         (0, 2, 7, 2, 14, 9, {'north': W, 'south': W, 'all': 'cabin_planks'}), (14, 2, 7, 16, 14, 9, {'north': W, 'south': W, 'all': 'cabin_planks'}),
         (2, 2, 1, 2.7, 14, 7.2, {'west': (W, 0, [2, 2, 8.2, 14]), 'east': (W, 0, [8.2, 2, 2, 14]), 'all': 'cabin_planks'}),
         (13.3, 2, 1, 14, 14, 7.2, {'east': (W, 0, [8.2, 2, 14, 14]), 'west': (W, 0, [14, 2, 8.2, 14]), 'all': 'cabin_planks'})],
        'swing', 'cabin_planks')
RECIPES.append((W, {'item': 'minecraft:glass'}, 2))
# A shoji slides aside into the block next to it, just behind where that block's own screen would be.
SH = {'north': ('shoji', 0, WHOLE), 'south': ('shoji', 0, WHOLE), 'all': 'dark_planks'}
opening('shoji', 'paper', {'item': 'minecraft:paper'}, 2, [(0, 0, 7.5, 16, 16, 8.5, SH)], [(13, 0, 8.6, 29, 16, 9.6, SH)], 'slide', 'dark_planks', title='Shoji Screen')

# Whole blocks with a front.
def fronted(name, material, made_of, front, rest, top=None, title=None, **more):
    block(name, 'decor', material, made_of, title=title, **more)
    model(name, 'minecraft:block/orientable', {'front': front, 'side': rest, 'top': top or rest})
    SHAPES[name] = [[0, 0, 0, 16, 16, 16]]
    facing_state(name); item(name)
cube('crate', 'wood', WOOD)
block('keg', 'pillar', 'wood', WOOD)
model('keg', 'minecraft:block/cube_column', {'end': 'keg_top', 'side': 'keg_side'})
model('keg_horizontal', 'minecraft:block/cube_column_horizontal', {'end': 'keg_top', 'side': 'keg_side'})
borrowed('keg', 'oak_log'); item('keg')
fronted('tansu', 'wood', WOOD, 'drawer', DK, title='Tansu Chest of Drawers')
fronted('scroll_shelf', 'wood', WOOD, 'scroll_shelf', P)
fronted('hearth', 'stone', STONE, 'fire', 'stone_bricks', light=13, effect='fire')

# Tables and seats.
# Nothing here is quite square: boards differ in length and thickness, legs are logs of different girth, a stump has roots.
LOG = {'side': ('log_side', 1), 'up': 'log_end', 'down': 'log_end'}
furniture('log_table', 'wood', WOOD, 1,
          [(0, 12, 0.5, 15.5, 14.5, 5.5, P), (0.5, 12, 5.5, 16, 15, 10.5, P), (0, 12, 10.5, 15, 14.5, 15.5, P),
           (1, 0, 1.5, 4, 12, 4.5, LOG), (12.5, 0, 1, 15, 12, 3.5, LOG), (1.5, 0, 12, 4, 12, 14.5, LOG), (12, 0, 11.5, 15, 12, 14.5, LOG),
           (4, 4.5, 2.2, 12.5, 6, 3.4, DK), (2.2, 8, 4.5, 3.4, 9.5, 12, DK)], P,
          shape=[(0, 12, 0, 16, 15, 16), (1, 0, 1, 4, 12, 4.5), (12, 0, 1, 15, 12, 4), (1, 0, 12, 4, 12, 15), (12, 0, 11.5, 15, 12, 15)])
furniture('low_table', 'wood', WOOD, 1,
          [(1, 6, 1.5, 15, 8, 8, DK), (0.5, 6.2, 8, 14.5, 8, 14.5, DK), (2, 0, 2.5, 4, 6, 4.5, DK), (12, 0, 2, 14, 6, 4, DK), (2.5, 0, 12, 4.5, 6.2, 14, DK), (11.5, 0, 12, 13.5, 6.2, 14, DK)], DK,
          shape=[(0.5, 6, 1.5, 15, 8, 14.5), (2, 0, 2, 4.5, 6, 4.5), (12, 0, 2, 14, 6, 4), (2.5, 0, 12, 4.5, 6, 14), (11.5, 0, 12, 13.5, 6, 14)])
furniture('log_bench', 'wood', WOOD, 1,
          [(0, 6.5, 3.5, 16, 9, 8, P), (0.5, 6, 8, 15.5, 8.6, 12.5, P), (1, 0, 5, 4.5, 6.5, 11.5, LOG), (11.5, 0, 4.5, 15, 6, 11, LOG)], P,
          shape=[(0, 6, 3.5, 16, 9, 12.5), (1, 0, 5, 4.5, 6, 11.5), (11.5, 0, 4.5, 15, 6, 11)], seat=9)
furniture('stool', 'wood', WOOD, 1,
          [(4, 0, 4.5, 12, 8, 12.5, LOG), (2.8, 0, 6, 4, 3, 9, LOG), (12, 0, 8, 13.2, 2, 11, LOG), (6.5, 0, 12.5, 9.5, 2.5, 13.5, LOG), (7, 0, 3.4, 10, 1.5, 4.5, LOG)], 'log_end',
          shape=[(4, 0, 4.5, 12, 8, 12.5)], seat=8, title='Stump Stool')
furniture('chair', 'wood', WOOD, 1,
          [(3, 7, 3, 13, 8.6, 8, P), (3.2, 7.2, 8, 13, 9, 13, P), (3, 0, 3.2, 5, 7, 5.2, DK), (11.2, 0, 3, 13, 7, 4.8, DK),
           (3, 0, 11, 5, 19.5, 13, DK), (11, 0, 11.2, 13, 18.6, 13, DK), (5, 15, 11.8, 11, 18, 12.8, P), (5, 10.6, 11.6, 11, 12.8, 12.6, P), (4.6, 3, 3.8, 5.4, 4.2, 11.2, DK)], P,
          shape=[(3, 0, 3, 13, 9, 13), (3, 9, 11, 13, 19, 13)], seat=9, title='Cabin Chair')
for colour in ('blue', 'red'):
    furniture('cushion_' + colour, 'cloth', WOOL, 2, [(2, 0, 2.5, 14, 2.6, 14, 'cloth_' + colour), (3, 2.6, 3, 13.5, 4, 13, 'cloth_' + colour), (4.5, 3.6, 5, 11, 4.3, 11.5, 'cloth_' + colour)],
              'cloth_' + colour, shape=[(2, 0, 2.5, 14, 4, 14)], seat=4, title=colour.capitalize() + ' Floor Cushion')

# Signs.
for sign in SIGNS:
    face = ('rune_' + sign, 0, BOARD)
    board = {'north': face, 'south': face, 'all': P}
    furniture(sign + '_signpost', 'wood', WOOD, 1, [(13, 0, 7, 15, 16, 9, DK), (12.4, 0, 6.5, 15.5, 2.5, 9.6, DK), (12.7, 7, 6.8, 15.2, 8.5, 9.3, DK), (-0.5, 13.5, 7.5, 13, 15, 8.5, DK), (0.5, 5, 7.5, 12.5, 13, 8.5, board),
                                                   (2, 13, 7.75, 3, 13.5, 8.25, 'iron'), (10, 13, 7.75, 11, 13.5, 8.25, 'iron')], DK,
              shape=[(13, 0, 7, 15, 16, 9), (0, 5, 7, 13, 15, 9)])
    furniture(sign + '_sign', 'wood', WOOD, 1, [(2, 4, 15, 14, 12, 16, {'north': face, 'all': P})], P, wall=True, solid=False)

# Light.
def lantern(name, material, made_of, standing, hanging, particle, title=None):
    block(name, 'lantern', material, made_of, title=title, light=15)
    boxes(name, standing, particle); boxes(name + '_hanging', hanging, particle)
    SHAPES[name] = [list(p[:6]) for p in standing]; SHAPES[name + '_hanging'] = [list(p[:6]) for p in hanging]
    state(name, {'variants': {'hanging=false': {'model': NS + ':block/' + name}, 'hanging=true': {'model': NS + ':block/' + name + '_hanging'}}})
    item(name)
for name, paper, title in (('paper_lantern', 'paper_lantern', None), ('red_lantern', 'red_lantern', 'Red Festival Lantern')):
    lantern(name, 'paper', LANTERN,
            [(6, 0, 6, 10, 1, 10, DK), (4, 1, 4, 12, 10, 12, paper), (6, 10, 6, 10, 11, 10, DK), (7, 11, 7, 9, 12, 9, 'iron')],
            [(6, 3, 6, 10, 4, 10, DK), (4, 4, 4, 12, 13, 12, paper), (6, 13, 6, 10, 14, 10, DK), (7.5, 14, 7.5, 8.5, 16, 8.5, 'iron')], paper, title)
lantern('crystal_lamp', 'lamp', {'item': 'minecraft:amethyst_block'},
        [(5, 0, 5, 11, 2, 11, 'stone_bricks'), (6, 2, 6, 10, 10, 10, 'crystal'), (7, 10, 7, 9, 13, 9, 'crystal')],
        [(5, 14, 5, 11, 16, 11, DK), (6, 6, 6, 10, 14, 10, 'crystal'), (7, 3, 7, 9, 6, 9, 'crystal')], 'crystal', 'Magic Crystal Lamp')
RECIPES.append(('crystal_lamp', {'item': 'minecraft:glowstone'}, 1))
furniture('street_lamp', 'wood', LANTERN, 1, [(6, 0, 6, 10, 1, 10, DK), (7, 1, 7, 9, 9, 9, DK), (4, 9, 4, 12, 15, 12, 'paper_lantern'), (3, 15, 3, 13, 16, 13, DK)], DK, light=15)

# Garden and yard.
for name, bush, title in (('barrel_planter', 'leaves', 'Barrel Planter'), ('flower_planter', 'flowers', 'Flowering Barrel Planter')):
    furniture(name, 'wood', WOOD, 1, [(3, 0, 3, 13, 8, 13, {'side': 'keg_side', 'up': 'soil', 'down': 'keg_top'}), (2.5, 8, 2, 13.5, 13.5, 13, bush), (4, 13.5, 4.5, 11, 15.8, 11.5, bush), (1, 9.5, 6, 2.5, 12.5, 11.5, bush), (5, 9, 13, 12.5, 12, 14.8, bush), (13.5, 10, 4, 15, 13, 9, bush)], 'keg_side', shape=[(3, 0, 3, 13, 8, 13), (2, 8, 2, 14, 15, 14)], title=title)
furniture('flower_box', 'wood', WOOD, 1, [(1, 1, 11, 15, 6, 16, {'up': 'soil', 'all': P}), (1.5, 6, 11.5, 8, 10, 15.5, 'flowers'), (8, 6, 12, 14.5, 9, 15.5, 'flowers'), (4, 10, 12.5, 7, 11.5, 15, 'flowers'), (10, 9, 12.5, 13, 10.5, 15, 'flowers'), (0.5, 4, 10.6, 3, 6.8, 11.4, 'flowers')], P, wall=True, title='Window Flower Box')
RS = 'river_stone'
furniture('fountain', 'stone', STONE, 1, [(0, 0, 0, 16, 2, 16, RS), (0, 2, 0, 16, 7, 2, RS), (0, 2, 14, 16, 7, 16, RS), (0, 2, 2, 2, 7, 14, RS), (14, 2, 2, 16, 7, 14, RS),
                                         (2, 2, 2, 14, 6, 14, {'up': 'water'}), (6.5, 2, 6.5, 9.5, 12, 9.5, 'stone_bricks'), (5, 12, 5, 11, 14, 11, 'stone_bricks'),
                                         (6, 14, 6, 10, 14.5, 10, {'up': 'water', 'side': 'water'})], RS,
          shape=[(0, 0, 0, 16, 7, 16), (6.5, 7, 6.5, 9.5, 12, 9.5), (5, 12, 5, 11, 14.5, 11)], effect='fountain')
furniture('chimney', 'stone', STONE, 1, [(3, 0, 3, 13, 14, 13, 'stone_bricks'), (2, 14, 2.5, 8, 16, 14, 'stone_bricks'), (8, 13.6, 2, 14, 15.6, 13.5, 'stone_bricks'), (2.4, 5, 2.4, 6, 8, 13.6, 'river_stone')], 'stone_bricks',
          shape=[(3, 0, 3, 13, 14, 13), (2, 14, 2, 14, 16, 14)], effect='smoke')
furniture('slime_statue', 'slime', {'item': 'minecraft:slime_block'}, 1,
          [(2.5, 0, 2.5, 13.5, 6, 13.5, {'north': 'slime_face', 'all': 'slime'}), (3.5, 6, 3.5, 12.5, 8.5, 12.5, 'slime'), (5, 8.5, 5, 11, 10, 11, 'slime')], 'slime',
          light=6, effect='slime', title='Slime Statue')
BR = 'brass'
furniture('wind_chime', 'lamp', {'item': 'minecraft:iron_ingot'}, 2,
          [(7.5, 14, 7.5, 8.5, 16, 8.5, 'iron'), (5, 13, 5, 11, 14, 11, DK), (5.5, 5, 7.5, 6.5, 13, 8.5, BR), (9.5, 6, 7.5, 10.5, 13, 8.5, BR),
           (7.5, 4, 5.5, 8.5, 13, 6.5, BR), (7.5, 7, 9.5, 8.5, 13, 10.5, BR), (7, 0, 7.9, 9, 5, 8.1, 'cloth_red')], BR,
          shape=[(5, 4, 5, 11, 16, 11)], solid=False, effect='chime')
RECIPES.append(('wind_chime', {'item': 'minecraft:copper_ingot'}, 2))

# Cloth.
for colour in ('red', 'blue'):
    stripe = 'awning_' + colour
    # One sloping sheet (the game turns a box by 22.5 degrees at most) with a fringe along its low front edge.
    furniture(stripe, 'cloth', WOOL, 2, [(0, 11, -1, 16, 12, 17, stripe, {'origin': [8, 11.5, 8], 'axis': 'x', 'angle': 22.5, 'rescale': False}),
                                         (0, 5.5, 0, 16, 8, 0.5, stripe)], stripe,
              shape=[(0, 8, 0, 16, 11, 8), (0, 11, 8, 16, 15, 16)], title=colour.capitalize() + ' Striped Awning')
furniture('noren', 'cloth', WOOL, 2, [(0, 14, 7.5, 16, 15, 8.5, DK), (0.5, 5, 7.9, 5.2, 14, 8.1, 'noren'), (5.6, 5, 7.9, 10.4, 14, 8.1, 'noren'), (10.8, 5, 7.9, 15.5, 14, 8.1, 'noren')],
          'cloth_blue', shape=[(0, 5, 7, 16, 15, 9)], solid=False, title='Noren Door Curtain')
furniture('weapon_rack', 'wood', WOOD, 1,
          [(1, 3, 15, 15, 13, 16, DK), (3, 9, 13, 4, 10, 15, BR), (12, 9, 13, 13, 10, 15, BR), (3, 5, 13, 4, 6, 15, BR), (12, 5, 13, 13, 6, 15, BR),
           (5, 10, 13.5, 15, 11, 14.5, 'scabbard'), (1, 10, 13.5, 4.5, 11, 14.5, 'cloth_blue'), (4.5, 9.5, 13.25, 5, 11.5, 14.75, BR),
           (5, 6, 13.5, 15, 7, 14.5, 'scabbard'), (1, 6, 13.5, 4.5, 7, 14.5, 'cloth_red'), (4.5, 5.5, 13.25, 5, 7.5, 14.75, BR)], DK,
          shape=[(1, 3, 13, 15, 13, 16)], wall=True, solid=False, title='Sword Rack')

# Where it is all made.
furniture('carpenter_bench', 'wood', None, 1,
          [(0, 12, 0, 16, 16, 16, P), (1, 4, 1, 15, 5, 15, DK)] + legs(0, 0, 16, 16, 12, 3, DK) + [(3, 16, 5, 6, 18, 8, DK), (6, 16.5, 6, 12, 17.5, 7, P)], P,
          shape=[(0, 0, 0, 16, 16, 16)], effect='bench', title="Carpenter's Bench")
put(D + 'recipe/carpenter_bench.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': ['SS', 'PP', 'PP'],
                                        'key': {'S': {'item': 'minecraft:stick'}, 'P': WOOD}, 'result': {'id': NS + ':carpenter_bench', 'count': 1}})

# ------------------------------------------------------------------------------------ the files that follow

seen = {}
for name, made_of, count in RECIPES:
    seen[name] = seen.get(name, 0) + 1
    suffix = '' if seen[name] == 1 else '_%d' % seen[name]
    put(D + 'recipe/%s%s.json' % (name, suffix), {'type': 'minecraft:stonecutting', 'ingredient': made_of, 'result': {'id': NS + ':' + name, 'count': count}})
for name, blocks in TAGS.items():
    put(MC + 'tags/block/%s.json' % name, {'replace': False, 'values': blocks})
    if '/' not in name:
        put(MC + 'tags/item/%s.json' % name, {'replace': False, 'values': blocks})
NAMES['itemGroup.' + NS] = 'Psycho Tensura Decor'
NAMES['container.%s.carpenter_bench' % NS] = "Carpenter's Bench"
for sound, words in (('slide', 'Screen slides'), ('chime', 'Wind chime rings'), ('slime', 'Slime statue squishes'), ('fountain', 'Fountain trickles'), ('sit', 'Someone sits down')):
    NAMES['subtitles.%s.%s' % (NS, sound)] = words
put(A + 'lang/en_us.json', NAMES)
put(R + 'psycho_decor_blocks.json', {'blocks': BLOCKS, 'shapes': SHAPES})
print(len(BLOCKS), 'blocks,', sum(seen.values()), 'recipes')
