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
         'scroll_shelf', 'stone_bricks')
T = {name: tile(name) for name in DRAWN}
for name, im in T.items():
    save(im, name)

# Lit things breathe a little: the same drawing a touch brighter and dimmer, blended by the game.
for name, ks in (('paper_lantern', (1.0, 1.07, 0.96, 1.04, 0.98, 1.08)), ('red_lantern', (1.0, 1.07, 0.96, 1.04, 0.98, 1.08)),
                 ('crystal', (0.9, 1.0, 1.12, 1.2, 1.12, 1.0))):
    strip([bright(tile(name), k) for k in ks], name, 6, True)
water = tile('water')
strip([scrolled(water, i * 4, i * 2) for i in range(16)], 'water', 3, True)   # 16 steps of 4 and 2 pixels: back where it began
fire = tile('fire')
strip([bright(f, k) for f, k in ((fire, 1.0), (fire.transpose(Image.FLIP_LEFT_RIGHT), 1.1), (fire, 0.92), (fire.transpose(Image.FLIP_LEFT_RIGHT), 1.0))], 'fire', 4, True)

save(flat((196, 160, 84), 1, 14), 'brass')
save(flat((62, 60, 66), 2, 8), 'iron')
save(flat((40, 34, 44), 3, 5), 'scabbard')
save(flat((84, 58, 40), 4, 16), 'soil')

def beams(*lines):
    """Cream plaster in a frame of dark timber, with more timbers across it."""
    im = T['plaster'].copy()
    wood = T['dark_planks']
    mask = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(mask)
    for box in ((0, 0, S, 4), (0, S - 4, S, S), (0, 0, 4, S), (S - 4, 0, S, S)):   # half a beam at each edge: two blocks make a whole one
        d.rectangle((box[0], box[1], box[2] - 1, box[3] - 1), fill=255)
    for line in lines:
        d.line(line, fill=255, width=8)
    edge = Image.new('RGBA', (S, S), (40, 26, 18, 255))
    from PIL import ImageFilter
    grown = mask.filter(ImageFilter.MaxFilter(3))
    im.paste(edge, (0, 0), grown)   # a thin dark line round each timber, as in a cel drawing
    im.paste(wood, (0, 0), mask)
    return im

save(beams(), 'timber_plaster')
save(beams((0, 0, S, S), (0, S, S, 0)), 'timber_plaster_cross')
save(beams((0, S, S, 0)), 'timber_plaster_slash')
save(beams((0, 0, S, S)), 'timber_plaster_backslash')

def shoji():
    im = flat((250, 244, 226), 5, 3)
    d = ImageDraw.Draw(im)
    wood = (92, 62, 40, 255)
    for i in range(0, S + 1, 16):
        d.rectangle((i - 1, 0, i, S), fill=wood)
        d.rectangle((0, i - 1, S, i), fill=wood)
    d.rectangle((0, 0, S - 1, 3), fill=wood); d.rectangle((0, S - 4, S - 1, S - 1), fill=wood)
    d.rectangle((0, 0, 3, S - 1), fill=wood); d.rectangle((S - 4, 0, S - 1, S - 1), fill=wood)
    return im
save(shoji(), 'shoji')

def window():
    """A cabin window as in the owner's picture: deep blue panes in a wooden frame with an arched top bar."""
    im = Image.new('RGBA', (S, S))
    for y in range(S):
        for x in range(S):
            k = (x + (S - y)) / (2 * S)
            im.putpixel((x, y), (int(36 + 40 * k), int(58 + 60 * k), int(112 + 70 * k), 255))
    d = ImageDraw.Draw(im)
    d.polygon(((10, 34), (22, 10), (30, 10), (18, 34)), fill=(120, 160, 214, 255))   # the glint across the glass
    d.polygon(((40, 54), (50, 34), (54, 34), (44, 54)), fill=(96, 136, 196, 255))
    frame = Image.new('L', (S, S), 0)
    f = ImageDraw.Draw(frame)
    f.rectangle((0, 0, S - 1, 5), fill=255); f.rectangle((0, S - 6, S - 1, S - 1), fill=255)
    f.rectangle((0, 0, 5, S - 1), fill=255); f.rectangle((S - 6, 0, S - 1, S - 1), fill=255)
    f.rectangle((30, 0, 33, S - 1), fill=255); f.rectangle((0, 30, S - 1, 33), fill=255)
    from PIL import ImageFilter
    im.paste(Image.new('RGBA', (S, S), (30, 20, 16, 255)), (0, 0), frame.filter(ImageFilter.MaxFilter(3)))
    im.paste(T['cabin_planks'], (0, 0), frame)
    return im
save(window(), 'cabin_window')

def slime(face):
    im = Image.new('RGBA', (S, S))
    for y in range(S):
        for x in range(S):
            k = 1 - y / S * 0.35
            im.putpixel((x, y), (int(104 * k + 20), int(196 * k + 10), int(250 * k), 255))
    d = ImageDraw.Draw(im)
    d.ellipse((12, 6, 22, 12), fill=(214, 240, 255, 255))   # the gloss, near the top
    if face:   # two calm eyes, where the front of the statue's body is on this picture
        for x in (19, 39):
            d.rectangle((x, 42, x + 5, 53), fill=(24, 40, 80, 255))
            d.rectangle((x + 1, 43, x + 2, 45), fill=(255, 255, 255, 255))
    return im
save(slime(False), 'slime')
save(slime(True), 'slime_face')

def stripes(cloth, name):
    im = T[cloth].copy()
    cream = flat((246, 238, 220), 6, 4)
    mask = Image.new('L', (S, S), 0)
    d = ImageDraw.Draw(mask)
    for x in range(0, S, 16):
        d.rectangle((x, 0, x + 7, S), fill=255)
    im.paste(cream, (0, 0), mask)
    save(im, name)
stripes('cloth_red', 'awning_red')
stripes('cloth_blue', 'awning_blue')

def noren():
    im = T['cloth_blue'].copy()
    d = ImageDraw.Draw(im)
    d.ellipse((22, 14, 42, 34), outline=(246, 238, 220, 255), width=3)   # a plain crest
    d.rectangle((0, S - 6, S, S - 4), fill=(246, 238, 220, 255))
    return im
save(noren(), 'noren')

def runes(seed, name):
    """A sign board with writing nobody can read: strokes made up from a seed, in the board's part of the picture (see BOARD)."""
    rnd = random.Random(seed)
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    board = bright(T['cabin_planks'], 1.12).crop((8, 16, 56, 48))
    im.paste(board, (8, 16))
    d = ImageDraw.Draw(im)
    d.rectangle((8, 16, 55, 47), outline=(58, 36, 22, 255), width=2)
    ink = (58, 32, 20, 255)
    for i in range(5):
        x, y = 13 + i * 8, 24
        for _ in range(rnd.randint(2, 4)):   # each glyph: a few strokes inside a 6 by 16 cell
            a = (x + rnd.randint(0, 5), y + rnd.randint(0, 15))
            b = (x + rnd.randint(0, 5), y + rnd.randint(0, 15))
            d.line((a, b), fill=ink, width=2)
    im.paste(T['cabin_planks'], (0, 0), Image.eval(im.getchannel('A'), lambda a: 255 - a))   # the rest: plain wood, for the board's edges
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
    model(name, 'minecraft:block/cube_all', {'all': texture or name})
    state(name, {'variants': {'': {'model': NS + ':block/' + name}}})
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

def pane(name, material, made_of, count, edge):
    block(name, 'pane', material, made_of, count)
    look = {'pane': name, 'edge': edge}
    for part in ('post', 'side', 'side_alt', 'noside', 'noside_alt'):
        model('%s_%s' % (name, part), 'minecraft:block/template_glass_pane_' + part, look)
    borrowed(name, 'glass_pane')
    item(name, flat_texture=name)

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
state('cabin_logs', {'variants': {'axis=y': {'model': NS + ':block/cabin_logs'},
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
pane('shoji', 'paper', {'item': 'minecraft:paper'}, 2, 'dark_planks')
NAMES['block.%s.shoji' % NS] = 'Shoji Screen'
pane('cabin_window', 'glass', {'tag': 'c:glass_blocks'}, 2, 'cabin_planks')
RECIPES.append(('cabin_window', {'item': 'minecraft:glass'}, 2))
cube('hedge', 'plant', LEAVES, texture='leaves')
cube('flower_hedge', 'plant', LEAVES, texture='flowers', title='Flowering Hedge')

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
furniture('log_table', 'wood', WOOD, 1, [(0, 12, 0, 16, 15, 16, P)] + legs(1, 1, 15, 15, 12, 3, DK), P)
furniture('low_table', 'wood', WOOD, 1, [(1, 6, 1, 15, 8, 15, DK)] + legs(2, 2, 14, 14, 6, 2, DK), DK)
END = {'north': 'log_end', 'south': 'log_end', 'all': ('log_side', 0)}
furniture('log_bench', 'wood', WOOD, 1, [(0, 6, 4, 16, 9, 12, P), (1, 0, 5, 4, 6, 11, DK), (12, 0, 5, 15, 6, 11, DK)], P, seat=9)
furniture('stool', 'wood', WOOD, 1, [(4, 0, 4, 12, 8, 12, {'side': ('log_side', 1), 'up': 'log_end', 'down': 'log_end'})], 'log_end', seat=8, title='Stump Stool')
furniture('chair', 'wood', WOOD, 1, [(3, 7, 3, 13, 9, 13, P)] + legs(3, 3, 13, 13, 7, 2, DK) +
          [(3, 9, 12, 5, 19, 13, DK), (11, 9, 12, 13, 19, 13, DK), (5, 15, 12, 11, 18, 13, P), (5, 11, 12, 11, 13, 13, P)], P,
          shape=[(3, 0, 3, 13, 9, 13), (3, 9, 12, 13, 19, 13)], seat=9, title='Cabin Chair')
for colour in ('blue', 'red'):
    furniture('cushion_' + colour, 'cloth', WOOL, 2, [(2, 0, 2, 14, 3, 14, 'cloth_' + colour), (3, 3, 3, 13, 4, 13, 'cloth_' + colour)], 'cloth_' + colour,
              seat=4, title=colour.capitalize() + ' Floor Cushion')

# Signs.
for sign in SIGNS:
    face = ('rune_' + sign, 0, BOARD)
    board = {'north': face, 'south': face, 'all': P}
    furniture(sign + '_signpost', 'wood', WOOD, 1, [(13, 0, 7, 15, 16, 9, DK), (0, 13.5, 7.5, 13, 15, 8.5, DK), (0.5, 5, 7.5, 12.5, 13, 8.5, board),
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
    furniture(name, 'wood', WOOD, 1, [(3, 0, 3, 13, 8, 13, {'side': 'keg_side', 'up': 'soil', 'down': 'keg_top'}), (2, 8, 2, 14, 15, 14, bush)], 'keg_side', title=title)
furniture('flower_box', 'wood', WOOD, 1, [(1, 1, 11, 15, 6, 16, {'up': 'soil', 'all': P}), (1.5, 6, 11.5, 14.5, 10, 15.5, 'flowers')], P, wall=True, title='Window Flower Box')
RS = 'river_stone'
furniture('fountain', 'stone', STONE, 1, [(0, 0, 0, 16, 2, 16, RS), (0, 2, 0, 16, 7, 2, RS), (0, 2, 14, 16, 7, 16, RS), (0, 2, 2, 2, 7, 14, RS), (14, 2, 2, 16, 7, 14, RS),
                                         (2, 2, 2, 14, 6, 14, {'up': 'water'}), (6.5, 2, 6.5, 9.5, 12, 9.5, 'stone_bricks'), (5, 12, 5, 11, 14, 11, 'stone_bricks'),
                                         (6, 14, 6, 10, 14.5, 10, {'up': 'water', 'side': 'water'})], RS,
          shape=[(0, 0, 0, 16, 7, 16), (6.5, 7, 6.5, 9.5, 12, 9.5), (5, 12, 5, 11, 14.5, 11)], effect='fountain')
furniture('chimney', 'stone', STONE, 1, [(3, 0, 3, 13, 14, 13, 'stone_bricks'), (2, 14, 2, 14, 16, 14, 'stone_bricks')], 'stone_bricks', effect='smoke')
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
for sound, words in (('chime', 'Wind chime rings'), ('slime', 'Slime statue squishes'), ('fountain', 'Fountain trickles'), ('sit', 'Someone sits down')):
    NAMES['subtitles.%s.%s' % (NS, sound)] = words
put(A + 'lang/en_us.json', NAMES)
put(R + 'psycho_decor_blocks.json', {'blocks': BLOCKS, 'shapes': SHAPES})
print(len(BLOCKS), 'blocks,', sum(seen.values()), 'recipes')
