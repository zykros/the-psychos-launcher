#!/usr/bin/env python3
"""Has Venice draw each demon from the front and from the back, and the items and blocks, into tools/art/.
make_assets.py then wraps those drawings onto the models. Run from the mod's folder: python3 tools/make_art.py

A drawing that is already there is left alone (delete it, or pass its name, to have it drawn again), so this
costs nothing to run twice. It needs a Venice key: in this project's cloud environment one is saved for
api.venice.ai and added to requests by the network, so none appears here.

The designs are our own. They take their spirit from the story the pack is built around (masked jesters for
the lesser demons, human-looking demon lords for the great ones, a slime-born lord with long blue hair for the
Nether's master) but none is a named character from it, and the prompts name none."""
import base64, json, os, sys, urllib.request

ART = 'tools/art/'
MODEL = os.environ.get('VENICE_MODEL', 'gpt-image-2')
BODY = ('A character sheet for a 3D block-figure toy made of plain rectangular boxes, like a Minecraft player skin: a cube head, '
        'a box torso, two straight box arms hanging straight down at the sides touching the torso, two straight box legs together. '
        'Strictly flat orthographic %s view, perfectly symmetrical stance, full figure from the top of the head to the soles, '
        'filling the height of the picture, centred. Drawn in a Japanese anime style, not realistic: flat cel-shaded colours with '
        'one tone of shadow, clean dark outlines, a simple cute-cool anime face with large expressive anime eyes, bright saturated colours, '
        'bold readable shapes, no gritty texture, no realistic anatomy or muscle detail. '
        'No perspective, no shadow, no floor, no text, no border. Background: one flat solid %s colour. The character: %s')
DEMONS = {  # name: (background, what it is)
    'imp': ('green', 'a small mischievous imp dressed as a child jester: a white porcelain mask with a red nose, rosy cheek marks and glowing yellow eye slits, '
            'magenta hair in two pigtails, two thin red horns, a fluffy sky-blue ruff collar, a pink-and-pale-pink vertically striped clown suit, white gloves, purple shoes'),
    'shade': ('green', 'a shadow demon jester: a white mask with narrow glowing violet eye slits and violet tear marks, black hair, a grey-violet ruff collar, '
              'a very dark indigo suit with dim purple vertical stripes, a violet sash, white gloves, black shoes'),
    'lesser_demon': ('green', 'a lanky jester demon: a white smiling mask with a red nose and glowing yellow eyes, wild red hair, a cream fur collar, '
                     'a lavender-and-white vertically striped suit, a red sash at the waist, white gloves, dark red shoes'),
    'greater_demon': ('magenta', 'a huge heavy clown demon: a white skull-like mask with tusks and one great glowing orange eye, messy moss-green hair, two short bone horns, '
                      'a thick grey fur collar, a broad tan-and-olive striped robe with a green belt and gold buckle, white gloves, dark boots'),
    'abyss_knight': ('green', 'a demon lord knight: a stern pale face with glowing red eyes, long straight black hair, blackened steel plate armour with silver edges '
                     'and a glowing red sigil on the breastplate, dark gauntlets, a deep crimson cape seen at the shoulders, armoured boots'),
    'arch_demon': ('green', 'a proud primal demon noble: a handsome pale face with glowing red eyes and a smirk, a wild mane of long crimson-red hair, two golden horns, '
                   'a bare muscular chest, an open black long coat with a dark fur collar and gold trim, a wide tan cloth sash at the waist, black trousers, black boots'),
    'abyssal_primordial': ('green', 'the slime-born demon lord of the underworld: a slender youth whose very long straight light-blue hair hangs down over the eyes hiding them completely '
                           'and falls past the shoulders, under the hair only a wide white toothy grin, a dark navy long coat with a tall upturned collar, '
                           'pale violet fur trim at the collar, the cuffs and the boot tops, a small golden pendant, dark trousers, tall dark boots'),
    # The Inferno Tyrant (1.17.0): its horns, its mane of flame and its tail are parts of the model, so the drawing has none.
    'inferno_tyrant': ('green', 'a towering lord of flame, lean and muscular with dark bronze-brown skin: a golden mask-crown covering the brow and nose with one large violet eye-shaped gem '
                       'set in the middle of the forehead, narrow glowing eyes with black markings under them, long pointed ears, straight red hair hanging close behind the neck, '
                       'a bare muscular chest and stomach, forearms and hands covered in segmented brown armour plates like a lobster shell with golden bracelets at the wrists, '
                       'a wide golden belt hung with large white fang ornaments, a crimson-magenta cloth sash at the hips, black baggy trousers with one white stripe down the outside of each leg, '
                       'golden anklets, bare feet. No horns, no tail and no flames in this drawing'),
    # The Moonmask Jester (1.18.0): its six ghostly arms are parts of the model, so the drawing has only its own two.
    'moon_jester': ('green', 'a lean, sinister masked jester demon: wild spiky silver-white hair swept back, long pointed ears, a smooth white mask covering the whole face with narrow closed smiling eye slits, '
                    'a wide thin sly smile and a pale golden crescent moon on the forehead, lean reddish-brown skin showing at the upper arms and neck, a close-fitting dark charcoal bodysuit with pale grey armour plates over the chest and stomach, '
                    'one small violet gem at the breastbone, big black spiked shoulder guards curving upward, black spiked gauntlets with long claws, black armoured legs with spikes at the knees, black clawed boots. No wings, no tail and no extra arms'),
    # The seven Primordials, one for each colour.
    'primordial_violet': ('magenta', 'the violet primordial demon, a small mischievous girl: lilac-purple hair with one side ponytail tied with a black ribbon, glowing golden eyes, '
                          'a mint-green sleeveless dress with a pale yellow bow at the collar, black frilled gloves, black shoes'),
    'primordial_verdant': ('magenta', 'the verdant primordial demon, a calm maid: long wavy bright green hair, glowing green eyes, a wine-red long maid dress with a white apron, '
                           'white frilled shoulders and cuffs, a white frilled headband, black shoes'),
    'primordial_azure': ('green', 'the azure primordial demon, a stern maid: neat shoulder-length deep blue hair, cold glowing teal eyes, a wine-red long maid dress with a white apron, '
                         'white frilled shoulders and cuffs, a white frilled headband, black shoes'),
    'primordial_amber': ('green', 'the amber primordial demon, a brash officer with a wide grin: shoulder-length golden blond hair, bright glowing blue eyes, '
                         'a black military greatcoat with gold epaulettes and gold trim worn open over a white shirt and a dark red striped necktie, a black skirt, tall black boots'),
    'primordial_pearl': ('green', 'the pearl primordial demon, an elegant cold lady: very long straight silver-white hair, glowing crimson eyes, '
                         'an ivory evening gown with a pale yellow shawl over the shoulders, long white gloves'),
    'primordial_onyx': ('green', 'the onyx primordial demon, a devilish butler with a sly smile: a pale face with glowing golden-red eyes, neat swept black hair, '
                        'a black tailcoat over a grey waistcoat and a grey cravat, white gloves, black trousers, polished black shoes'),
    'primordial_crimson': ('green', 'the crimson primordial demon, the oldest and proudest: a handsome pale face with glowing golden eyes and a confident smirk, '
                           'a wild spiky mane of long crimson-red hair, a bare chest under an open dark teal-blue long coat with a tall collar, a necklace of fangs, '
                           'black gloves, a crimson sash at the waist, black trousers, black boots'),
    # The people of the Infernal Capital: monsters who would rather trade than fight.
    'citizen_smith': ('green', 'a friendly ogre blacksmith of a monster nation: red skin, one short white horn on the forehead, tied-back black hair, a kind confident smile, '
                      'a sleeveless dark tunic, a brown leather smith apron, leather bracers, dark trousers, sturdy boots'),
    'citizen_merchant': ('magenta', 'a cheerful goblin merchant of a monster nation: green skin, large pointed ears, big bright eyes, a wide friendly smile, '
                         'a purple travelling coat with gold buttons, a cream scarf, a leather satchel strap across the chest, brown trousers, brown boots'),
    'citizen_alchemist': ('green', 'a calm lizardman alchemist of a monster nation: blue-green scaled skin, a short snout, gentle yellow eyes, small round spectacles, '
                          'a long white-and-violet scholar robe with a high collar, a belt of small potion vials, sandals'),
    'citizen_guard': ('green', 'a stern hobgoblin town guard of a monster nation: green skin, a strong jaw with two small tusks, sharp serious eyes, '
                      'a dark steel helmet with a violet plume, dark steel breastplate and pauldrons over a violet tabard, steel gauntlets, dark trousers, steel-capped boots'),
}
ICON = ('A single video game inventory item icon in clean bold pixel-art style, viewed straight on, centred, filling most of the picture, '
        'thick dark outline, no text, no border, no shadow. Background: one flat solid green colour. The item: %s')
ITEMS = {
    'demonite': 'a demonite shard: one jagged dark crimson-red crystal shard with a glowing red heart and a black base',
    # 1.9.0: gear of demonite.
    'demonite_sword': 'a sword pointing up to the top right corner, its blade made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, a black crossguard with a red gem, a dark wrapped grip',
    'demonite_pickaxe': 'a pickaxe with its handle running from the bottom left corner to the top right, its head made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, a dark wooden handle',
    'demonite_axe': 'a battle axe with its handle running from the bottom left corner to the top right, its single broad blade made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, a dark wooden handle',
    'demonite_shovel': 'a shovel with its handle running from the bottom left corner to the top right, its blade made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, a dark wooden handle',
    'demonite_hoe': 'a farming hoe with its handle running from the bottom left corner to the top right, its small blade made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, a dark wooden handle',
    'demonite_helmet': 'a horned knight helmet seen from the front, made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, with a dark visor slit glowing red',
    'demonite_chestplate': 'a breastplate with pauldrons seen from the front, made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings, with a glowing red gem in the centre of the chest',
    'demonite_leggings': 'a pair of armoured leg guards with a belt seen from the front, made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings',
    'demonite_boots': 'a pair of armoured boots seen from the front, made of jagged dark crimson-red demon crystal with glowing red veins and black metal fittings',
    'demon_horn': 'a single curved demon horn, bone-white at the sharp tip shading to dark crimson at the broken base',
    'demon_core': 'a demon core: a dark crimson crystal orb with a glowing red-orange heart inside and thin black cracks, faint red aura',
    'primordial_heart': 'a primordial heart: a dark violet anatomical-style crystal heart with glowing light-blue veins and a soft blue-violet aura',
    'primordial_sigil': 'a primordial sigil: a seven-pointed star medallion of black metal, each point set with a small gem of a different colour (red, blue, green, black, white, yellow, violet), glowing faintly',
    'abyssal_blade': 'a long demonic sword pointing up to the top right corner, a jagged black blade with a glowing violet edge, a gold crossguard, a dark red wrapped grip',
}
TILE = ('A seamless tileable square game block texture, viewed flat straight on, filling the whole picture edge to edge, '
        'in the style of the painted backgrounds of a bright Japanese isekai fantasy anime: clean cel shading, flat colours with soft gradients, '
        'simple readable shapes, a gentle luminous magical glow, not gritty, not photorealistic, '
        'even lighting, no perspective, no text, no border, no vignette. The surface: %s')
ROCK = 'deep indigo-violet cavern rock in soft rounded cel-painted chunks with a few thin glowing cyan veins'
BLOCKS = {
    'aura_crystal': 'dense faceted violet-purple crystal, bright magenta highlights on the facets, deep indigo in the cracks, glowing',
    'demon_altar_top': 'black stone slab carved with a glowing violet summoning circle of runes and a red gem at the exact centre, symmetrical',
    'demon_altar_side': 'black stone brickwork with one horizontal band of glowing violet runes across the middle',
    # Blocks of the mod's own.
    'abyss_stone': 'rough natural rock of very dark violet-black stone with faint glowing purple veins',
    'abyss_bricks': 'neat large bricks of dark violet-black stone with thin lighter mortar lines, a few bricks faintly glowing purple at the edges',
    'abyss_tiles': 'polished square floor tiles of dark violet stone, four tiles in a two by two grid with thin gold inlay lines between them',
    # 1.8.0: more blocks of the mod's own, for the land itself.
    'demonite_ore': ROCK + ', set with several jagged dark crimson-red crystals with glowing red hearts, like shards of demon stone',
    'aura_moss': 'a thick carpet of softly glowing violet-magenta moss with tiny bright pink motes of light, soft and even',
    'ember_stone': 'dark charcoal-black rock in rounded cel-painted chunks with thin glowing orange ember cracks and a few bright sparks',
    'grave_soil': 'pale ashen grey-lavender soil scattered with small white bone fragments and tiny skull shapes',
    'spirit_crystal': 'dense faceted bright cyan-blue crystal with white highlights on the facets and deep blue in the cracks, glowing',
    'plaster': 'a wall panel of a traditional Japanese-style town house: clean white plaster, framed at the top and bottom edges by a dark timber beam, with one thin dark timber post down the middle',
    'quest_board': 'a wooden town notice board: dark crimson wood planks in a sturdy frame, with several cream paper notices pinned to it, one with a red wax seal and one with a small skull sketch',
    'demon_lantern': 'a glowing lantern block face: a black iron cage frame around a bright warm violet-pink flame light, symmetrical',
}
# The Nether's own blocks, repainted (the optional "Hellscape" look that comes with the mod).
VANILLA = {
    'netherrack': 'deep indigo-violet cavern rock in soft rounded cel-painted chunks, a few thin veins of softly glowing cyan magic energy, tiny cyan sparkles',
    'nether_bricks': 'neat dark navy-violet castle bricks with thin softly glowing cyan mortar lines, clean and regular',
    'soul_sand': 'pale lavender-grey sand with faint translucent slime-blue wisps and soft round ghostly faces pressed into it',
    'soul_soil': 'smooth dusky lavender-grey soil with faint pale blue wisps drifting through it',
    'blackstone': 'smooth black stone in rounded cel-painted slabs with small glowing cyan magic-ore flecks',
    'basalt_side': 'dark slate-blue columnar rock with vertical ridges and a faint violet sheen',
    'magma': 'black crust broken by bright glowing orange-yellow lava cracks',
    'glowstone': 'a tight cluster of brightly glowing cyan-blue magic ore crystals with white highlights, luminous',
    # 1.7.0: the rest of the Nether. (ROCK is the look netherrack was given.)
    'nether_quartz_ore': ROCK + ', set with several chunky white-blue quartz crystals',
    'nether_gold_ore': ROCK + ', set with several bright gold nuggets that gleam',
    'ancient_debris_side': 'ancient relic metal in dark bronze-brown horizontal layers with thin glowing teal seams between the layers',
    'ancient_debris_top': 'ancient relic metal in dark bronze-brown with one glowing teal spiral in the centre',
    'crimson_nylium': 'a lush carpet of bright crimson-magenta moss with tiny pink spores, soft and even',
    'crimson_nylium_side': ROCK + ', with bright crimson-magenta moss covering the top quarter and hanging down in short drips',
    'warped_nylium': 'a lush carpet of bright teal-turquoise moss with tiny pale cyan spores, soft and even',
    'warped_nylium_side': ROCK + ', with bright teal-turquoise moss covering the top quarter and hanging down in short drips',
    'nether_wart_block': 'bulbous glossy crimson fungus caps packed together, with pink highlights',
    'warped_wart_block': 'bulbous glossy teal fungus caps packed together, with pale cyan highlights',
    'shroomlight': 'a glowing lantern mushroom surface: soft warm golden-orange cells with bright yellow centres, luminous',
    'crimson_stem': 'the bark of a giant fungus trunk, dark maroon, with vertical grooves and thin glowing magenta veins running up it',
    'crimson_stem_top': 'the cut end of a giant fungus trunk: concentric rings in pink and maroon with a dark maroon rim',
    'warped_stem': 'the bark of a giant fungus trunk, dark blue-green, with vertical grooves and thin glowing cyan veins running up it',
    'warped_stem_top': 'the cut end of a giant fungus trunk: concentric rings in teal and pale cyan with a dark blue-green rim',
    'crimson_planks': 'four horizontal wooden planks lacquered deep vermilion red, with thin dark seams between them, clean and glossy like a shrine',
    'warped_planks': 'four horizontal wooden planks lacquered deep teal-blue, with thin dark seams between them, clean and glossy like a shrine roof',
    'stripped_crimson_stem': 'a smooth dark reddish-brown timber beam with fine vertical wood grain',
    'stripped_crimson_stem_top': 'the cut end of a dark reddish-brown timber beam: neat concentric rings',
    'stripped_warped_stem': 'a smooth dark blue-grey timber beam with fine vertical wood grain',
    'stripped_warped_stem_top': 'the cut end of a dark blue-grey timber beam: neat concentric rings',
    'basalt_top': 'the top of a slate-blue rock column: a rounded hexagonal pattern of column ends',
    'polished_basalt_side': 'polished slate-blue stone with smooth vertical fluting and a soft violet sheen',
    'polished_basalt_top': 'polished slate-blue stone with one neat concentric circle pattern',
    'blackstone_top': 'smooth black stone in rounded cel-painted slabs with small glowing cyan magic-ore flecks, seen from above',
    'polished_blackstone': 'one smooth polished black stone slab with a thin bevelled edge and a faint cyan reflection',
    'polished_blackstone_bricks': 'neat black stone bricks with thin softly glowing violet mortar lines, clean and regular',
    'cracked_polished_blackstone_bricks': 'neat black stone bricks with thin softly glowing violet mortar lines, several bricks cracked with cyan light in the cracks',
    'chiseled_polished_blackstone': 'a black stone block carved with one glowing violet demon-crest sigil in a square frame, symmetrical',
    'gilded_blackstone': 'black stone slabs threaded with bright gold veins and gold nuggets',
    'crying_obsidian': 'glossy deep-purple obsidian with glowing bright violet tears running down it',
    'red_nether_bricks': 'neat deep crimson castle bricks with thin softly glowing pink mortar lines, clean and regular',
    'cracked_nether_bricks': 'neat dark navy-violet castle bricks with thin softly glowing cyan mortar lines, several bricks cracked',
    'chiseled_nether_bricks': 'a dark navy-violet stone block carved with one glowing cyan rune in a square frame, symmetrical',
    'lava': 'the surface of molten lava: bright golden-orange with swirling lighter yellow currents and a few darker orange eddies, glowing, bold cel-painted swirls',
}
PLANT = ('A single small fantasy plant for a video game, drawn in a clean anime cel-shaded style, viewed straight on from the side, '
         'centred, growing up from the bottom edge, thick dark outline, no pot, no ground, no text. Background: one flat solid green colour. The plant: %s')
PLANTS = {
    'soulbloom': 'a soulbloom: a slender dark stem with two curled black leaves and one large open flower of glowing teal-white petals with a bright cyan centre',
    'abyss_grass': 'a tuft of abyss grass: a small clump of slender curling violet-purple grass blades with glowing pink tips',
    'emberthorn': 'an emberthorn: a twisting thorny black bramble with small glowing orange-red buds like embers',
}

# The three beasts are painted in code onto box models; these give that paint real detail: seamless skins,
# heads seen square-on from the side and the front, and whole wings seen from above. make_assets.py lays them
# onto each box (see Hide there).
SKIN = ('A seamless tileable square texture of a the hide of a fantasy monster, viewed flat straight on, filling the whole picture edge to edge, '
        'richly detailed hand-painted anime fantasy game art, crisp, even lighting, no perspective, no text, no border, no vignette. The hide: %s')
HEAD = ('A strictly flat orthographic %s view of only the head of a fantasy monster, cut off cleanly at the back of the skull with no neck or body, '
        'centred and filling most of the picture, richly detailed hand-painted anime fantasy game art with clean dark outlines, even lighting, '
        'no perspective, no shadow, no floor, no text, no border. Background: one flat solid magenta colour. The head: %s')
WING = ('One single outstretched monster wing alone, with no body, seen flat from directly above like a technical drawing, lying horizontally: '
        'the shoulder joint at the top left corner of the picture, the arm bone running straight along the top edge to the wingtip at the top right, '
        'long finger bones fanning from the arm down to a ragged scalloped trailing edge along the bottom, the skin stretched between them, '
        'filling the whole picture. Richly detailed hand-painted anime fantasy game art, even lighting, no perspective, no shadow, no text. '
        'Background: one flat solid magenta colour. The wing: %s')
FLAME = ('One single great plume of wild hair made of living flame, alone, with no head and no body: a broad mane of blazing red and orange fire rising and spreading '
         'upwards and outwards from a narrow root at the bottom middle of the picture into many curling tongues of flame, bright yellow-orange at the root and deep red at the tips, '
         'filling the picture. Bold anime fantasy art, flat cel-shaded colours with clean shapes, no outlines darker than deep red, no smoke, no text. '
         'Background: one flat solid pure blue colour. %s')
BEASTS = {  # name: (kind, view, what)
    'tyrant_mane': (FLAME, None, ''),
    'ooze_skin': (SKIN, None, 'thick glossy dripping dark slime, charcoal black and deep slate purple-grey, with long vertical runs, drips and swirls of melting sludge, pale lilac-grey wet highlights along the ridges, no eyes and no faces'),
    'calamity_plates': (SKIN, None, 'overlapping jagged black dragon scales and armour plates, nearly black with a faint navy sheen, with thin cracks of bright glowing electric-blue light running between the plates like cooling lava but blue'),
    'calamity_belly': (SKIN, None, 'broad horizontal dark slate-blue belly plates of a dragon, like the underside of a snake, with a soft blue glow in the seams between them'),
    'calamity_side': (HEAD, 'side profile, facing left,', 'a fearsome black dragon with its long jaws closed: black plated scales cracked with glowing electric-blue veins, a long narrow snout, a ridged brow, one narrow glowing white-blue eye with no pupil, rows of pale fangs showing along the closed lips, blue light glowing in the nostril. No horns and no frills on this head'),
    'calamity_front': (HEAD, 'head-on front', 'a fearsome black dragon looking straight at the viewer with its jaws closed, perfectly symmetrical: black plated scales cracked with glowing electric-blue veins, a ridged brow, two narrow glowing white-blue eyes with no pupils, two nostrils glowing blue, pale fangs along the closed lips. No horns and no frills on this head'),
    'calamity_wing': (WING, None, 'a huge black dragon wing: black scaled arm and finger bones cracked with glowing blue, the skin between them a pale icy blue veined with brighter glowing blue, torn at the edge'),
    'hellfang_fur': (SKIN, None, 'thick shaggy slate-blue wolf fur, all the tufts lying downwards, with darker navy shadows between the tufts and a few lighter tips'),
    'hellfang_mane': (SKIN, None, 'long thick snow-white wolf mane fur, all the tufts lying downwards, with soft pale blue-grey shadows between the tufts'),
    'hellfang_side': (HEAD, 'side profile, facing left,', 'a demonic wolf with its mouth closed and snarling: dark navy-blue fur on the brow and the top of the head, white fur on the cheeks, muzzle and chin, one fierce glowing yellow eye, a black nose, white fangs showing along the lips. No ears and no horn on this head'),
    'hellfang_front': (HEAD, 'head-on front', 'a demonic wolf looking straight at the viewer, snarling with its mouth closed, perfectly symmetrical: dark navy-blue fur on the brow and the top of the head, white fur on the cheeks, muzzle and chin, two fierce glowing yellow eyes, a black nose, white fangs showing. No ears and no horn on this head'),
    'reaver_skin': (SKIN, None, 'the smooth deep navy-blue hide of a great shark, with fine darker dapples, a few pale scars and scratches, and faint rows of small rough scales'),
    'reaver_belly': (SKIN, None, 'the pale blue-grey underbelly of a great shark, smooth with soft horizontal folds and faint darker flecks'),
    'reaver_side': (HEAD, 'side profile, facing left,', 'a monstrous flying shark with a blunt heavy snout and its jaws closed: deep navy-blue hide above, pale blue-grey below, one white burning eye with no pupil trailing a wisp of pale blue light backwards, gill slits behind the jaw, a row of jagged white teeth showing along the closed mouth'),
    'reaver_front': (HEAD, 'head-on front', 'a monstrous flying shark looking straight at the viewer, perfectly symmetrical, jaws closed: a blunt heavy snout, deep navy-blue hide above, pale blue-grey below, two white burning eyes with no pupils set wide apart, a wide mouth with a row of jagged white teeth showing'),
    'reaver_wing': (WING, None, 'a broad wing of a flying sea monster, like a manta ray crossed with a bat: dark navy arm and finger bones, the skin between them deep teal with lighter teal veins'),
}

def draw(name, prompt, width, height):
    path = ART + name + '.png'
    if os.path.exists(path) and name not in sys.argv:
        return
    print('drawing', name)
    body = {'model': MODEL, 'prompt': prompt, 'width': width, 'height': height, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            image = json.load(r)['images'][0]
    except urllib.error.HTTPError as e:
        print('  refused:', e.code, e.read()[:300])
        return
    os.makedirs(ART, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(base64.b64decode(image))
    from PIL import Image   # kept at half size: plenty for wrapping onto a model, and small enough to keep in the repository
    im = Image.open(path).convert('RGB')
    im.resize((im.size[0] // 2, im.size[1] // 2), Image.LANCZOS).save(path, optimize=True)

if __name__ == '__main__':
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    for name, (back, what) in DEMONS.items():
        for view in ('front', 'back'):
            if not only or name in only or name + '_' + view in only:
                draw(name + '_' + view, BODY % (view, back, what + ('. Seen from behind: the back of the head and hair, the back of the clothes.' if view == 'back' else '')), 1024, 1536)
    for name, what in ITEMS.items():
        if not only or name in only:
            draw(name, ICON % what, 1024, 1024)
    for name, what in BLOCKS.items():
        if not only or name in only:
            draw(name, TILE % what, 1024, 1024)
    for name, what in VANILLA.items():
        if not only or name in only or 'vanilla' in only:
            draw('vanilla_' + name, TILE % what, 1024, 1024)
    for name, what in PLANTS.items():
        if not only or name in only:
            draw(name, PLANT % what, 1024, 1024)
    for name, (kind, view, what) in BEASTS.items():
        if not only or name in only:
            draw(name, kind % ((view, what) if view else what), 1536 if kind is WING else 1024, 1024)
