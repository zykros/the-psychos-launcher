#!/usr/bin/env python3
"""Has Venice draw the surfaces the decor is made of into tools/art/. make_assets.py then cuts them down and
builds every block's picture and model from them. Run from the mod's folder: python3 tools/make_art.py

A drawing that is already there is left alone (delete it, or pass its name, to have it drawn again), so this
costs nothing to run twice. It needs a Venice key: in this project's cloud environment one is saved for
api.venice.ai and added to requests by the network, so none appears here."""
import base64, json, os, sys, urllib.request

ART = 'tools/art/'
MODEL = os.environ.get('VENICE_MODEL', 'gpt-image-2')
TILE = ('A seamless tileable square texture for a block in a video game, photographed flat straight on, filling the whole picture edge to edge. '
        'Realistic and natural, like a high-quality realistic texture pack: real materials with fine detail, weathered, worn and hand-made, '
        'irregular and uneven, nothing perfectly straight or evenly spaced, no two parts alike, subtle natural colour variation, muted earthy colours. '
        'Not a cartoon, not anime, no outlines, no cel shading. Soft even daylight, no perspective, no cast shadow, no text, no border, no vignette. '
        'The surface: %s')
TILES = {
    'cabin_planks': 'old warm brown wall planks laid horizontally, four boards of slightly different widths and tones, rough sawn grain, knots, small splits, worn edges, a few old nail heads',
    'dark_planks': 'old dark stained oak planks laid horizontally, four boards of slightly different widths and tones, deep grain, knots, scuffs and worn paler patches',
    'log_side': 'the wall of an old log cabin: four rough hand-hewn horizontal logs of slightly different thickness, weathered brown bark and bare patches, cracks, knots, a little moss, dark clay chinking in the uneven gaps',
    'log_end': 'the sawn end of one big old log filling the picture: weathered tan wood with uneven tree rings, radial drying cracks, an off-centre heart, rough bark around it, the corners dark bark',
    'shingles': 'an old roof of hand-split cedar shingles in four uneven rows, shingles of different widths and lengths, weathered grey-brown, some darker, some cracked, a little moss',
    'blue_roof_tiles': 'an old roof of glazed slate-blue clay roof tiles in four rows, tiles slightly uneven and chipped, weathered, some darker or duller, traces of lichen',
    'red_roof_tiles': 'an old roof of terracotta clay roof tiles in four rows, tiles slightly uneven and chipped, weathered brick-red and orange-brown, some darker, traces of lichen',
    'thatch': 'an old thatched roof of weathered straw and reed in three ragged layers, uneven hanging ends, golden-brown with greyer and darker strands',
    'plaster': 'an old hand-trowelled lime plaster wall, warm off-white, uneven trowel marks, faint stains, hairline cracks, slightly dirty lower down',
    'flagstone': 'an old village path of irregular flat sandstone flags of many sizes and warm grey-beige tones, worn smooth, chipped edges, earth and moss and small weeds in the uneven gaps',
    'river_stone': 'an old dry-laid wall of rounded river stones of many sizes, greys and browns, some mossy, rough mortar and earth between them',
    'tatami': 'a woven rush tatami mat, fine weave of pale straw-green rush running in one direction, slightly faded and worn in places',
    'cloth_blue': 'hand-dyed indigo cotton cloth, coarse visible weave, slightly faded and uneven in colour, a few soft creases',
    'cloth_red': 'hand-dyed madder-red cotton cloth, coarse visible weave, slightly faded and uneven in colour, a few soft creases',
    'paper_lantern': 'the side of a lit paper lantern: handmade cream paper with visible fibres glowing warm from inside, thin uneven horizontal bamboo ribs, a slightly brighter middle',
    'red_lantern': 'the side of a lit red paper festival lantern: handmade red paper glowing warm from inside, thin uneven dark horizontal ribs, a slightly brighter middle',
    'crystal': 'raw pale blue quartz crystal, uneven natural facets, internal cracks and cloudy inclusions, softly glowing from within',
    'leaves': 'a dense clipped garden hedge seen from the side: many small natural leaves in different greens, some yellowing, twigs and dark gaps between them',
    'flowers': 'a dense flowering garden hedge seen from the side: small natural green leaves with scattered small pink and white blossoms, unevenly spread, some buds, twigs and dark gaps',
    'water': 'clear shallow pond water seen from above over pale stones, soft natural ripples and light caustics, blue-green',
    'fire': 'a fireplace seen from the front: real orange and yellow flames rising unevenly from glowing logs and embers at the bottom, against soot-blackened rough stone',
    'crate': 'the side of an old wooden shipping crate: rough pale boards of uneven width inside a frame of darker wood with one diagonal brace, nail heads, scuffs, stains',
    'keg_side': 'the side of an old oak barrel: vertical staves of slightly different widths and tones, held by two rusty dark iron hoops with rivets, stains',
    'keg_top': 'the round lid of an old oak barrel seen from above filling the picture: worn boards inside a round rusty iron-banded rim, a bung hole off-centre, the corners dark',
    'drawer': 'the front of an old wooden chest of drawers: two wide drawers of worn reddish wood with visible grain, each with a hand-forged dark iron handle and iron corner plates, in a dark wood frame, scuffed',
    'scroll_shelf': 'the front of an old wooden bookshelf with two shelves untidily filled with worn leather books of different sizes, some leaning, and rolled parchment scrolls',
    'stone_bricks': 'an old wall of hand-cut pale limestone blocks of slightly different sizes in a running bond, chipped corners, uneven weathered mortar, faint stains',
    'cabin_window': 'one old square cottage window filling the picture: a weathered wooden frame around four panes of old wavy dark blue-grey glass with faint reflections of sky, the glazing bars slightly uneven',
    'shoji': 'a Japanese shoji screen panel filling the picture: handmade white paper with visible fibres behind a lattice of thin dark wooden bars in a three by three grid, a dark wooden frame at the edges, softly lit from behind',
    'soil': 'dark damp garden soil seen from above with small clods, roots and tiny pebbles',
    'brass': 'old tarnished hammered brass sheet, uneven warm gold with darker patina and fine scratches',
    'iron': 'old hand-forged dark iron plate, hammer marks, slight rust at places, fine scratches',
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
