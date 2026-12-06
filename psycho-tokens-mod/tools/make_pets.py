#!/usr/bin/env python3
"""Has Venice draw the hundred Psycho Pets (tools/pets_roster.py) and cut each one out of its white
background, and writes what the mod needs: a 256-pixel picture and an item model for each, the
overrides that pick them, and pets.json. Run from psycho-tokens-mod/:

    python3 tools/make_pets.py            draw any that are missing, then build everything
    python3 tools/make_pets.py acornip    draw that one again (delete-and-redraw), then build

The big original drawings are kept in build/pets-raw/ (not in the repository: they are large and
can be drawn again). The key for api.venice.ai is saved on this project's cloud environment and
added to requests by the network, so none appears here."""
import base64, json, os, sys, time, urllib.request
from concurrent.futures import ThreadPoolExecutor
from PIL import Image

sys.path.insert(0, os.path.dirname(__file__))
from pets_roster import PETS

RAW = 'build/pets-raw/'
ASSETS = 'src/main/resources/assets/'
TEX = ASSETS + 'psychotokens/textures/item/pet/'   # the small picture: the pet in the world, and as an item
BIG = ASSETS + 'psychotokens/textures/gui/pet/'    # the large one: on the pet screen's cards
SMALL = 96
MODELS = ASSETS + 'psychotokens/models/item/pet/'
MODEL = os.environ.get('VENICE_MODEL', 'flux-2-pro')
SIZE = 256
FIRST_MODEL = 8001  # custom_model_data of the first pet; the rest follow in roster order
# The look: a hand-drawn sticker doodle, flat and simple. (The first set was drawn as glossy, shaded
# anime mascots; the owner asked for pets that look less like AI art.)
STYLE = ("A simple hand-drawn doodle of a cute original creature, like a Japanese messaging-app sticker drawn by an illustrator with a marker pen: "
         "thick, slightly wobbly dark brown outline of even width, flat solid pastel colours with no gradients, no shading and no glow, "
         "tiny simple black dot eyes set wide apart, a tiny simple mouth, two small pink blush ovals, chubby rounded simplified shape, very few details, "
         "full body, facing slightly left. Centred with space around it on a plain flat pure white background. No shadow, no sparkles, no text, no border, "
         "not a character from any existing game or cartoon. The creature: %s")
RARITY = {'C': 'common', 'R': 'rare', 'E': 'epic', 'L': 'legendary', 'M': 'mythic'}


def draw(pet):
    ident, what = pet[0], pet[5]
    path = RAW + ident + '.png'
    if os.path.exists(path) and ident not in sys.argv:
        return
    body = {'model': MODEL, 'prompt': STYLE % what, 'width': 1024, 'height': 1024, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(),
                                 headers={'Content-Type': 'application/json', 'Authorization': 'Bearer placeholder'})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=300) as r:
                image = json.load(r)['images'][0]
            os.makedirs(RAW, exist_ok=True)
            with open(path, 'wb') as f:
                f.write(base64.b64decode(image))
            print('drew', ident, flush=True)
            return
        except urllib.error.HTTPError as e:
            print('  refused:', ident, e.code, e.read()[:200], flush=True)
            if e.code in (401, 402):
                return
        except Exception as e:  # a dropped connection: try again
            print('  failed:', ident, e, flush=True)


CUT = 'build/pets-cut/'


def cut_out(ident):
    """The creature without its background. Venice does the cutting (it copes with white creatures on
    the white paper, which a simple "remove what is white" does not); the result is kept in
    build/pets-cut/ so it is only asked for once."""
    path = CUT + ident + '.png'
    if not os.path.exists(path) or ident in sys.argv:
        with open(RAW + ident + '.png', 'rb') as f:
            body = json.dumps({'image': base64.b64encode(f.read()).decode()}).encode()
        req = urllib.request.Request('https://api.venice.ai/api/v1/image/background-remove', data=body,
                                     headers={'Content-Type': 'application/json', 'Authorization': 'Bearer placeholder'})
        for attempt in range(8):
            try:
                with urllib.request.urlopen(req, timeout=300) as r:
                    data = r.read()
                break
            except urllib.error.HTTPError as e:
                if e.code != 429 or attempt == 7:  # 429: asked too fast; wait and ask again
                    raise
                time.sleep(4 + attempt * 4)
        os.makedirs(CUT, exist_ok=True)
        with open(path, 'wb') as f:
            f.write(data)
        print('cut out', ident, flush=True)
    return Image.open(path).convert('RGBA')


def whole(cut, raw):
    """Venice's cutting takes the white paper away, and with it the white insides of a white creature,
    leaving only its outline. So: whatever see-through part cannot be reached from the edge of the
    picture is inside the creature, and is put back as it was drawn."""
    from PIL import ImageDraw, ImageFilter
    raw = raw.convert('RGB').resize(cut.size)
    full = cut.size
    solid_full = cut.getchannel('A').point(lambda v: 255 if v >= 128 else 0)
    solid = solid_full.resize((full[0] // 2, full[1] // 2), Image.NEAREST)  # worked out at half size: plenty, and four times quicker
    # A marker outline can have small gaps; they are bridged first (the outline is thickened), or
    # the "inside" would leak out through them and count as outside.
    GAP = 11
    clear = solid.filter(ImageFilter.MaxFilter(GAP)).point(lambda v: 0 if v else 255)
    w, h = clear.size
    px = clear.load()
    for x in range(0, w, 3):
        for y in (0, h - 1):
            if px[x, y] == 255:
                ImageDraw.floodfill(clear, (x, y), 128)
    for y in range(0, h, 3):
        for x in (0, w - 1):
            if px[x, y] == 255:
                ImageDraw.floodfill(clear, (x, y), 128)
    inside = clear.point(lambda v: 0 if v == 128 else 255).filter(ImageFilter.MinFilter(GAP))  # back to its true edge
    from PIL import ImageChops
    alpha = ImageChops.lighter(inside.resize(full, Image.BILINEAR).point(lambda v: 255 if v >= 128 else 0), solid_full).filter(ImageFilter.GaussianBlur(1.2))
    out = raw.convert('RGBA')
    out.putalpha(alpha)
    return out


def sprite(ident):
    """The cut-out creature on a square of SIZE pixels: as big as fits, centred, standing on the bottom edge.
    (The pets stand a third of a block high, so in the world a small copy is used: a big picture drawn
    that small shimmers.)"""
    kept = 'build/pets-whole/' + ident + '.png'  # the finished cut-out is kept, so this is only worked out once
    if os.path.exists(kept) and ident not in sys.argv and os.path.getmtime(kept) >= os.path.getmtime(CUT + ident + '.png'):
        cut = Image.open(kept).convert('RGBA')
    else:
        cut = whole(cut_out(ident), Image.open(RAW + ident + '.png'))
        os.makedirs('build/pets-whole', exist_ok=True)
        cut.save(kept)
    box = cut.getchannel('A').point(lambda v: 255 if v > 40 else 0).getbbox()
    cut = cut.crop(box)
    room = SIZE - 12
    scale = min(room / cut.size[0], room / cut.size[1])
    cut = cut.resize((max(1, round(cut.size[0] * scale)), max(1, round(cut.size[1] * scale))), Image.LANCZOS)
    out = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    out.paste(cut, ((SIZE - cut.size[0]) // 2, SIZE - 6 - cut.size[1]), cut)
    return out


STICKER = ("%s A simple hand-drawn doodle like a Japanese messaging-app sticker drawn with a marker pen: thick, slightly wobbly dark brown outline of even width, "
           "flat solid pastel colours with no gradients and no shading, very few details. Centred on a plain flat pure white background, no shadow, no text.")
EXTRAS = {  # name: (what to draw, width, height) -- the capsule, and the pet screen's backdrop
    '_capsule': (STICKER % "A single capsule toy ball, like the ones from a Japanese capsule toy vending machine: a round plastic ball, the top half pale see-through blue with one white shine mark, the bottom half pink, a small yellow star on the seam between them.", 1024, 1024),
    '_capsule_open': (STICKER % "A capsule toy ball popped open into two halves, like the ones from a Japanese capsule toy vending machine: the pale blue see-through top half tilted up and away, the pink bottom half below, a few simple yellow stars popping out from between them, nothing inside.", 1024, 1024),
    '_banner': ("A wide anime background illustration for a cute pet capsule toy game menu: a dreamy pastel night sky in purple, pink and deep blue, soft glowing stars and sparkles, drifting bubbles and capsule toy balls floating like planets, gentle light rays from the top centre, a soft glowing empty stage of clouds in the lower middle. Kawaii Japanese anime style, soft painterly cel shading. No characters, no creatures, no text, no letters, no logo, no border.", 1280, 720),
}


def draw_extra(name):
    path = RAW + name + '.png'
    if os.path.exists(path) and name not in sys.argv:
        return
    prompt, w, h = EXTRAS[name]
    body = {'model': MODEL, 'prompt': prompt, 'width': w, 'height': h, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(),
                                 headers={'Content-Type': 'application/json', 'Authorization': 'Bearer placeholder'})
    with urllib.request.urlopen(req, timeout=300) as r:
        image = json.load(r)['images'][0]
    os.makedirs(RAW, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(base64.b64decode(image))
    print('drew', name, flush=True)


def emote(kind):
    """The little pictures that pop up over a pet: a heart, an exclamation mark, a sleepy Z, a note. Drawn here, not by Venice."""
    from PIL import ImageDraw
    big = 256
    im = Image.new('RGBA', (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    dark = (60, 40, 70, 255)
    if kind == 'heart':
        for grow, colour in ((14, dark), (0, (255, 105, 140, 255))):
            d.ellipse((38 - grow, 48 - grow, 132 + grow, 142 + grow), fill=colour)
            d.ellipse((124 - grow, 48 - grow, 218 + grow, 142 + grow), fill=colour)
            d.polygon([(34 - grow, 112), (222 + grow, 112), (128, 228 + grow)], fill=colour)
        d.ellipse((66, 70, 100, 100), fill=(255, 205, 220, 255))
    elif kind == 'alert':
        for grow, colour in ((14, dark), (0, (255, 214, 64, 255))):
            d.rounded_rectangle((100 - grow, 22 - grow, 156 + grow, 156 + grow), radius=26 + grow, fill=colour)
            d.ellipse((98 - grow, 180 - grow, 158 + grow, 240 + grow), fill=colour)
    elif kind == 'sleep':
        for grow, colour in ((12, dark), (0, (150, 200, 255, 255))):
            for x, y, size in ((40, 130, 96), (128, 40, 76)):
                w = 22 + grow
                d.line([(x, y), (x + size, y), (x, y + size), (x + size, y + size)], fill=colour, width=w, joint='curve')
    else:  # a musical note
        for grow, colour in ((12, dark), (0, (160, 235, 170, 255))):
            d.ellipse((50 - grow, 150 - grow, 130 + grow, 220 + grow), fill=colour)
            d.rectangle((108 - grow, 40 - grow, 130 + grow, 190), fill=colour)
            d.polygon([(108 - grow, 40 - grow), (200 + grow, 70 - grow), (200 + grow, 118 + grow), (130 + grow, 96 + grow), (108 - grow, 90)], fill=colour)
    return im.resize((64, 64), Image.LANCZOS)


def extras():
    for name in EXTRAS:
        draw_extra(name)
    gui = ASSETS + 'psychotokens/textures/gui/'
    os.makedirs(gui, exist_ok=True)
    os.makedirs(ASSETS + 'psychotokens/textures/item/', exist_ok=True)
    capsule = sprite('_capsule')
    capsule.save(ASSETS + 'psychotokens/textures/item/pet_capsule.png', optimize=True)
    sprite('_capsule_open').save(gui + 'capsule_open.png', optimize=True)
    Image.open(RAW + '_banner.png').convert('RGB').resize((640, 360), Image.LANCZOS).save(gui + 'gacha_banner.png', optimize=True)
    for kind in ('heart', 'alert', 'sleep', 'note'):
        emote(kind).save(gui + 'emote_%s.png' % kind, optimize=True)
    with open(MODELS + '../pet_capsule.json', 'w') as f:
        f.write('{\n  "parent": "psychotokens:item/pet_card",\n  "textures": { "pet": "psychotokens:item/pet_capsule" }\n}\n')


def build():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(BIG, exist_ok=True)
    os.makedirs(MODELS, exist_ok=True)
    table, overrides, missing = [], [], []
    for n, (ident, name, rarity, moves, voice, what) in enumerate(PETS):
        if not os.path.exists(RAW + ident + '.png'):
            if not os.path.exists(TEX + ident + '.png'):
                missing.append(ident)
        else:
            big = sprite(ident)
            big.save(BIG + ident + '.png', optimize=True)
            big.resize((SMALL, SMALL), Image.LANCZOS).save(TEX + ident + '.png', optimize=True)
        # A flat card, front and back, rather than the usual item shape: that shape is built pixel
        # by pixel and a picture this size would make it enormous.
        with open(MODELS + ident + '.json', 'w') as f:
            f.write('{\n  "parent": "psychotokens:item/pet_card",\n  "textures": { "pet": "psychotokens:item/pet/%s" }\n}\n' % ident)
        table.append({'id': ident, 'name': name, 'rarity': RARITY[rarity], 'moves': moves, 'voice': voice, 'model': FIRST_MODEL + n})
        overrides.append('    { "predicate": { "custom_model_data": %d }, "model": "psychotokens:item/pet/%s" }' % (FIRST_MODEL + n, ident))
    overrides.insert(0, '    { "predicate": { "custom_model_data": %d }, "model": "psychotokens:item/pet_capsule" }' % (FIRST_MODEL - 1))
    with open(ASSETS + 'psychotokens/models/item/pet_card.json', 'w') as f:
        f.write('''{
  "gui_light": "front",
  "textures": { "particle": "#pet" },
  "elements": [
    { "from": [0, 0, 8], "to": [16, 16, 8],
      "faces": { "south": { "uv": [0, 0, 16, 16], "texture": "#pet" }, "north": { "uv": [16, 0, 0, 16], "texture": "#pet" } } }
  ],
  "display": {
    "gui": { "scale": [1, 1, 1] },
    "fixed": { "rotation": [0, 180, 0], "scale": [1, 1, 1] },
    "ground": { "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5] },
    "thirdperson_righthand": { "translation": [0, 3, 1], "scale": [0.55, 0.55, 0.55] },
    "firstperson_righthand": { "rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68] }
  }
}
''')
    # Pets are shown as a slime ball carrying a number: a game without the mod draws a slime ball.
    with open(ASSETS + 'minecraft/models/item/slime_ball.json', 'w') as f:
        f.write('{\n  "parent": "minecraft:item/generated",\n  "textures": { "layer0": "minecraft:item/slime_ball" },\n  "overrides": [\n'
                + ',\n'.join(overrides) + '\n  ]\n}\n')
    os.makedirs('src/main/resources/data/psychotokens', exist_ok=True)
    with open('src/main/resources/data/psychotokens/pets.json', 'w') as f:
        json.dump(table, f, indent=1)
        f.write('\n')
    print(len(table), 'pets;', 'missing pictures: ' + ', '.join(missing) if missing else 'all drawn')


if __name__ == '__main__':
    with ThreadPoolExecutor(6) as pool:
        list(pool.map(draw, PETS))
    with ThreadPoolExecutor(2) as pool:
        list(pool.map(lambda pet: cut_out(pet[0]) if os.path.exists(RAW + pet[0] + '.png') else None, PETS))
    extras()
    build()
