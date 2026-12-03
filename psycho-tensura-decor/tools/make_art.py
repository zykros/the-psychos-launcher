#!/usr/bin/env python3
"""Has Venice draw the surfaces the decor is made of into tools/art/. make_assets.py then cuts them down and
builds every block's picture and model from them. Run from the mod's folder: python3 tools/make_art.py

A drawing that is already there is left alone (delete it, or pass its name, to have it drawn again), so this
costs nothing to run twice. It needs a Venice key: in this project's cloud environment one is saved for
api.venice.ai and added to requests by the network, so none appears here."""
import base64, json, os, sys, urllib.request

ART = 'tools/art/'
MODEL = os.environ.get('VENICE_MODEL', 'gpt-image-2')
TILE = ('A seamless tileable square game block texture, viewed flat straight on, filling the whole picture edge to edge, '
        'in the style of a bright cosy Japanese isekai fantasy anime village: clean cel shading, flat warm colours with soft gradients, '
        'simple bold readable shapes with soft dark outlines, hand-painted, cheerful, not gritty, not photorealistic, '
        'even lighting, no perspective, no shadow, no text, no border, no vignette. The surface: %s')
TILES = {
    'cabin_planks': 'warm honey-brown wooden wall planks, four wide horizontal boards with soft grain lines and a few small knots',
    'dark_planks': 'dark chocolate-brown wooden planks, four wide horizontal boards with soft grain lines',
    'log_side': 'the wall of a log cabin: four thick round horizontal logs stacked one on another, warm brown bark with soft highlights along the top of each log and dark gaps between them',
    'log_end': 'the cut end of one big round log filling the picture: pale tan wood with concentric tree rings and a ring of brown bark around it, the corners filled with dark brown bark',
    'shingles': 'a roof of overlapping warm brown wooden shingles in four neat staggered rows, each shingle with a rounded lower edge',
    'blue_roof_tiles': 'a roof of overlapping glazed deep-blue ceramic roof tiles in four neat staggered rows with rounded lower edges and soft highlights',
    'red_roof_tiles': 'a roof of overlapping glazed vermilion-red ceramic roof tiles in four neat staggered rows with rounded lower edges and soft highlights',
    'thatch': 'a golden straw thatched roof, layered bundles of straw hanging downward in three rows',
    'plaster': 'a smooth cream-white plastered wall with very faint soft brush marks, almost plain',
    'flagstone': 'a village path of flat irregular pale beige and grey paving stones fitted closely together with thin dark gaps and a little green moss',
    'river_stone': 'a wall of rounded smooth grey river cobblestones of different sizes set in dark mortar',
    'tatami': 'a woven tatami straw mat, fine even weave of pale yellow-green rush running in one direction',
    'cloth_blue': 'plain indigo-blue woven cotton cloth with a subtle soft weave',
    'cloth_red': 'plain warm crimson-red woven cotton cloth with a subtle soft weave',
    'paper_lantern': 'the side of a glowing paper lantern: warm cream-yellow paper with thin horizontal bamboo ribs, softly lit from inside',
    'red_lantern': 'the side of a glowing paper festival lantern: warm red paper with thin horizontal dark ribs, softly lit from inside',
    'crystal': 'pale sky-blue magic crystal, large simple facets with bright white highlights, softly glowing',
    'leaves': 'a dense round garden bush seen from the side: many small rounded bright green leaves in soft clumps, light green highlights, dark green between them',
    'flowers': 'a dense round flowering garden bush: small rounded bright green leaves with many little pink and white five-petal flowers',
    'water': 'clear shallow turquoise water seen from above with a few simple white cel-drawn ripple lines and soft lighter patches',
    'fire': 'a hearth fire seen from the front: bright orange and yellow cartoon flames rising from the bottom edge against dark sooty brown stone',
    'crate': 'the side of a wooden storage crate: pale wood boards inside a square frame of darker wood with one diagonal brace',
    'keg_side': 'the side of a wooden barrel: vertical warm brown staves held by two horizontal dark iron hoops',
    'keg_top': 'the round lid of a wooden barrel seen from above filling the picture: boards inside a round iron-banded rim, the corners dark',
    'drawer': 'the front of a wooden chest of drawers: two wide drawers of warm reddish wood, each with a dark iron handle and iron corner fittings, in a dark wood frame',
    'scroll_shelf': 'the front of a wooden bookshelf with two shelves full of colourful books and rolled paper scrolls',
    'stone_bricks': 'neat pale warm-grey stone bricks in a running bond with thin darker mortar lines',
}
ICON = ('The square logo of a video game mod about decorating a fantasy village, drawn in a bright cosy Japanese anime style with clean cel shading: %s. '
        'Centred, filling the picture, no text, no border.')

def draw(name, prompt, width, height):
    path = ART + name + '.png'
    if os.path.exists(path) and name not in sys.argv:
        return
    print('drawing', name, flush=True)
    body = {'model': MODEL, 'prompt': prompt, 'width': width, 'height': height, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            image = json.load(r)['images'][0]
    except urllib.error.HTTPError as e:
        print('  refused:', e.code, e.read()[:300], flush=True)
        return
    os.makedirs(ART, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(base64.b64decode(image))
    from PIL import Image   # kept at a quarter of the size: plenty for a 64-pixel block, and small enough to keep in the repository
    im = Image.open(path).convert('RGB')
    im.resize((im.size[0] // 4, im.size[1] // 4), Image.LANCZOS).save(path, optimize=True)

if __name__ == '__main__':
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    for name, what in TILES.items():
        if not only or name in only:
            draw(name, TILE % what, 1024, 1024)
    if not only or 'icon' in only:
        draw('icon', ICON % 'a cosy log cabin with a blue tiled roof and a glowing paper lantern, a small round blue slime sitting on a log bench in front of it', 1024, 1024)
