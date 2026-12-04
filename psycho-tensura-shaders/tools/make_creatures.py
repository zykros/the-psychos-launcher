#!/usr/bin/env python3
"""The creatures that cross the sky. Venice draws each one into tools/art/ (a still), then
turns that still into a two-second flying animation that ends as it began (a video beside it).
Sixteen frames of each video are cut out of their background and laid in
shaders/textures/creatures.png, which the sky plays. Needs ffmpeg.
Run from this folder:  python3 tools/make_creatures.py [names]

A drawing or video that is already there is left alone (pass its name to have it made
again), so running this twice costs nothing. A video costs about 10 cents. The key for api.venice.ai is saved on the project's cloud
environment and added to requests by the network; none appears here.

The creatures are our own: no character or creature of any show is named or copied.
Every one must face LEFT: the sky moves them head first. If a drawing comes out facing
right, add its name to FLIP. The order here is the order in the sheet, which sky code
(lib/creatures.glsl) knows by number.
"""
import base64, glob, json, os, subprocess, sys, tempfile, time, urllib.request
import numpy as np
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
# How each one moves, for the video.
MOVE = {
    'serpent_dragon': 'The long dragon swims through the air: its whole body ripples in slow travelling waves from head to tail, its mane and whiskers stream, its legs paddle gently.',
    'winged_dragon': 'The dragon flies with slow, powerful wing beats: both great wings sweep fully down below its body and rise back up, its neck and tail sway, its body lifts with each beat.',
    'phoenix': 'The firebird flies with graceful wing beats: both wings sweep fully down and back up, its long tail feathers ripple like ribbons, small flames flicker along its feathers.',
    'sky_whale': 'The whale swims slowly through the air: its tail fluke rises and falls, its long flippers sweep gently, its body undulates.',
    'pegasus': 'The winged horse gallops through the air: its legs gallop, both wings beat fully down and back up, its mane and tail stream.',
    'griffin': 'The griffin flies: both wings beat fully down below its body and back up, its legs paw the air, its tail swings.',
}
STAGE = (' It stays in the middle of the picture, seen exactly from the side, facing left, the same size throughout. The camera does not move. '
         'Flat cel-shaded anime animation. The background stays a perfectly flat plain solid magenta with nothing else in it.')
VIDEO_MODEL = 'wan-3-0-image-to-video'
CELL = (320, 224)      # one frame
GRID = (4, 4)          # frames across and down for one creature: sixteen
ACROSS = 2             # creatures across the sheet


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


def post(path, body):
    req = urllib.request.Request('https://api.venice.ai/api/v1' + path, data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            return r.headers.get('Content-Type', ''), r.read()
    except urllib.error.HTTPError as e:
        return 'error %d' % e.code, e.read()


def animate(name):
    """The still made to fly: a two-second video that begins and ends on the still, so it runs round."""
    path = ART + 'creature_' + name + '.mp4'
    if os.path.exists(path) and name not in sys.argv:
        return
    print('animating', name, flush=True)
    with open(ART + 'creature_' + name + '.png', 'rb') as f:
        still = 'data:image/png;base64,' + base64.b64encode(f.read()).decode()
    kind, data = post('/video/queue', {'model': VIDEO_MODEL, 'duration': '2s', 'resolution': '480p', 'aspect_ratio': 'adaptive', 'audio': False,
                                       'image_url': still, 'end_image_url': still, 'prompt': MOVE[name] + STAGE})
    if kind.startswith('error'):
        print('  refused:', kind, data[:300], flush=True)
        return
    queue = json.loads(data)['queue_id']
    for _ in range(120):
        time.sleep(10)
        kind, data = post('/video/retrieve', {'model': VIDEO_MODEL, 'queue_id': queue})
        if kind.startswith('video'):
            with open(path, 'wb') as f:
                f.write(data)
            return
        if kind.startswith('error'):
            print('  failed:', kind, data[:300], flush=True)
            return


def keyed(im):
    """A frame with its magenta background made see-through, and magenta taken off its edges."""
    a = np.asarray(im.convert('RGB')).astype(np.float32)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    pink = np.minimum(r, b) - g               # how magenta: high on the background, low on the creature
    alpha = np.clip((150 - pink) * 255 / 90, 0, 255)
    keep = 1 - np.clip((pink - 20) / 130.0, 0, 1)      # an edge pixel: pull red and blue down to the green
    r = g + (r - g) * keep
    b = g + (b - g) * keep
    return Image.fromarray(np.dstack([r, g, b, alpha]).astype(np.uint8), 'RGBA')


def frames(name):
    """Sixteen frames of the creature's video, evenly through it, cut out of the background."""
    count = GRID[0] * GRID[1]
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', ART + 'creature_' + name + '.mp4', tmp + '/f%03d.png'], check=True)
        files = sorted(glob.glob(tmp + '/f*.png'))
        return [keyed(Image.open(files[k * len(files) // count])) for k in range(count)]


def sheet():
    names = list(CREATURES)
    block = (CELL[0] * GRID[0], CELL[1] * GRID[1])
    out = Image.new('RGBA', (block[0] * ACROSS, block[1] * ((len(names) + ACROSS - 1) // ACROSS)), (0, 0, 0, 0))
    for i, name in enumerate(names):
        if not os.path.exists(ART + 'creature_' + name + '.mp4'):
            print('missing', name)
            continue
        cut = frames(name)
        if name in FLIP:
            cut = [f.transpose(Image.FLIP_LEFT_RIGHT) for f in cut]
        # One box for all its frames, so it does not jump about as it flies.
        boxes = [f.getchannel('A').point(lambda a: 255 if a > 40 else 0).getbbox() for f in cut]
        box = (min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes))
        w, h = box[2] - box[0], box[3] - box[1]
        scale = min((CELL[0] - 8) / w, (CELL[1] - 8) / h)
        size = (max(1, int(w * scale)), max(1, int(h * scale)))
        for k, f in enumerate(cut):
            f = f.crop(box).resize(size, Image.LANCZOS)
            x = (i % ACROSS) * block[0] + (k % GRID[0]) * CELL[0] + (CELL[0] - size[0]) // 2
            y = (i // ACROSS) * block[1] + (k // GRID[0]) * CELL[1] + (CELL[1] - size[1]) // 2
            out.paste(f, (x, y))
        print('%-16s fills %d x %d of its cell' % (name, size[0], size[1]))
    os.makedirs('shaders/textures', exist_ok=True)
    out.save('shaders/textures/creatures.png', optimize=True)


if __name__ == '__main__':
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    if '--sheet' not in sys.argv:
        for name, what in CREATURES.items():
            if not only or name in only:
                draw(name, what)
                animate(name)
    sheet()
