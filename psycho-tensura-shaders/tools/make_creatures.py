#!/usr/bin/env python3
"""The creatures that cross the sky: has Venice draw each one into tools/art/, then cuts
them out of their background and lays them side by side in shaders/textures/creatures.png,
which the sky reads. Run from this folder:  python3 tools/make_creatures.py [names]

A drawing that is already there is left alone (pass its name to have it drawn again), so
running this twice costs nothing. The key for api.venice.ai is saved on the project's cloud
environment and added to requests by the network; none appears here.

The creatures are our own: no character or creature of any show is named or copied.
Every one must face LEFT with its wings raised: the sky moves them head first, and flaps
them by squeezing the part of the picture above the body. If a drawing comes out facing
right, add its name to FLIP. The order here is the order in the sheet, which sky code
(lib/creatures.glsl) knows by number.
"""
import base64, json, os, sys, urllib.request
from PIL import Image

ART = 'tools/art/'
MODEL = os.environ.get('VENICE_MODEL', 'gpt-image-2')
STYLE = ('%s Seen exactly from the side in full profile, facing left, flying level through the air, the whole creature in the picture with space around it. '
         'A Japanese fantasy anime illustration with clean line art and flat cel shading in two or three tones, bright clear colours. '
         'On a perfectly plain flat solid magenta background, colour #FF00FF, with nothing else: no ground, no sky, no clouds, no shadow, no text, no border.')
CREATURES = {
    'serpent_dragon': 'A long slender eastern dragon with no wings, its snake-like body stretched out horizontally in one gentle wave from head on the left to tail on the right, pale jade green scales, a cream belly, a flowing white mane, two long whiskers, small antlers, four short legs tucked in.',
    'winged_dragon': 'A mighty western dragon with dark indigo scales and a paler belly, two huge bat-like wings raised straight up high above its back, long neck stretched forward, long tail trailing straight behind, legs tucked under.',
    'phoenix': 'A phoenix, a great firebird with glowing orange, gold and crimson feathers, two broad wings raised straight up high above its back, a crest on its head, and several long ribbon-like tail feathers trailing straight behind it.',
    'sky_whale': 'A gentle giant flying whale with a deep blue back and a pale cream belly with grooves, long flippers like wings, small glowing teal markings along its side, a broad tail on the right, small barnacle-like crystals on its back.',
    'pegasus': 'A white winged horse, a pegasus, galloping through the air, two great white feathered wings raised straight up high above its back, a flowing pale blue mane and tail.',
    'griffin': 'A griffin with the head, wings and front talons of a golden eagle and the tawny body and hind legs of a lion, two great brown feathered wings raised straight up high above its back, tufted tail trailing behind.',
}
FLIP = set()
CELL = (512, 256)


def draw(name, what):
    path = ART + 'creature_' + name + '.png'
    if os.path.exists(path) and name not in sys.argv:
        return
    print('drawing', name, flush=True)
    body = {'model': MODEL, 'prompt': STYLE % what, 'width': 1536, 'height': 1024, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(req, timeout=400) as r:
            image = json.load(r)['images'][0]
    except urllib.error.HTTPError as e:
        print('  refused:', e.code, e.read()[:300], flush=True)
        return
    os.makedirs(ART, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(base64.b64decode(image))
    im = Image.open(path).convert('RGB')
    im.resize((im.size[0] // 2, im.size[1] // 2), Image.LANCZOS).save(path, optimize=True)


def keyed(im):
    """The drawing with its magenta background made see-through, and magenta taken off its edges."""
    im = im.convert('RGBA')
    px = im.load()
    for y in range(im.size[1]):
        for x in range(im.size[0]):
            r, g, b, _ = px[x, y]
            pink = min(r, b) - g              # how magenta: high on the background, low on the creature
            a = max(0, min(255, int((150 - pink) * 255 / 90)))
            if pink > 20:                     # an edge pixel: pull red and blue down to the green
                keep = 1 - min(1.0, (pink - 20) / 130.0)
                r = int(g + (r - g) * keep)
                b = int(g + (b - g) * keep)
            px[x, y] = (r, g, b, a)
    return im


def sheet():
    names = list(CREATURES)
    out = Image.new('RGBA', (CELL[0] * 2, CELL[1] * ((len(names) + 1) // 2)), (0, 0, 0, 0))
    for i, name in enumerate(names):
        path = ART + 'creature_' + name + '.png'
        if not os.path.exists(path):
            print('missing', name)
            continue
        im = keyed(Image.open(path))
        if name in FLIP:
            im = im.transpose(Image.FLIP_LEFT_RIGHT)
        box = im.getchannel('A').point(lambda a: 255 if a > 40 else 0).getbbox()
        im = im.crop(box)
        scale = min((CELL[0] - 16) / im.size[0], (CELL[1] - 16) / im.size[1])
        im = im.resize((max(1, int(im.size[0] * scale)), max(1, int(im.size[1] * scale))), Image.LANCZOS)
        # Stood on the bottom of its cell, so the sky knows where the body is and where the wings begin.
        x = (i % 2) * CELL[0] + (CELL[0] - im.size[0]) // 2
        y = (i // 2) * CELL[1] + (CELL[1] - 8 - im.size[1])
        out.paste(im, (x, y))
        print('%-16s fills %d x %d of its cell' % (name, im.size[0], im.size[1]))
    os.makedirs('shaders/textures', exist_ok=True)
    out.save('shaders/textures/creatures.png', optimize=True)


if __name__ == '__main__':
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    if '--sheet' not in sys.argv:
        for name, what in CREATURES.items():
            if not only or name in only:
                draw(name, what)
    sheet()
