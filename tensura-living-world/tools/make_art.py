#!/usr/bin/env python3
"""Has Venice draw each of the world's people from the front and from the back, and the mod's few items and
blocks, into tools/art/. make_assets.py then wraps those drawings onto the models. Run from the mod's folder:
python3 tools/make_art.py [names]

A drawing that is already there is left alone (delete it, or pass its name, to have it drawn again). It needs a
Venice key: in this project's cloud environment one is saved for api.venice.ai and added to requests by the
network, so none appears here.

The designs are our own. They take their spirit from the story the pack is built around (a nation of monsters
in a great forest, a kingdom of dwarves under a mountain, a small kingdom of merchants and adventurers) but
none is a named character from it, and the prompts name none."""
import base64, json, os, sys, urllib.request

ART = 'tools/art/'
MODEL = os.environ.get('VENICE_MODEL', 'gpt-image-2')
BODY = ('A character sheet for a 3D block-figure toy made of plain rectangular boxes, like a Minecraft player skin: a cube head, '
        'a box torso, two straight box arms hanging straight down at the sides touching the torso, two straight box legs together. '
        'Strictly flat orthographic %s view, perfectly symmetrical stance, full figure from the top of the head to the soles, '
        'filling the height of the picture, centred. Drawn in a Japanese anime style, not realistic: flat cel-shaded colours with '
        'one tone of shadow, clean dark outlines, a simple anime face with large expressive anime eyes, bright saturated colours, '
        'bold readable shapes, no gritty texture, no realistic anatomy or muscle detail. Empty hands, no weapons, no bags held. '
        'No perspective, no shadow, no floor, no text, no border. Background: one flat solid %s colour. The character: %s')
PEOPLE = {  # name: (background, what they are)
    # The free kingdom of merchants and adventurers.
    'human_merchant': ('green', 'a cheerful travelling merchant, a man with short brown hair and a trimmed beard, a mustard-yellow tunic under a deep blue sleeveless coat with brass buttons, a leather belt with pouches, brown trousers, sturdy brown boots'),
    'human_farmer': ('green', 'a kind farm woman with a long auburn braid, a cream blouse with rolled sleeves, a moss-green apron dress, a straw-coloured headscarf, brown shoes'),
    'human_innkeeper': ('green', 'a stout jolly innkeeper, a bald man with a big brown moustache, a white shirt with rolled sleeves, a wine-red waistcoat, a long white apron, dark trousers, black shoes'),
    'human_guard': ('green', 'a town guard of a small trade kingdom: an open-faced steel kettle helmet, a calm young face, a chainmail shirt under a sky-blue tabard with a white border, leather gloves, grey trousers, brown boots'),
    'human_swordsman': ('green', 'a young adventurer swordsman with messy blond hair and a confident grin, a red scarf, a brown leather cuirass over a white shirt, steel shoulder guard on one shoulder, fingerless gloves, dark trousers, leather boots'),
    'human_mage': ('green', 'a young adventurer mage, a woman with long wavy violet hair and bright green eyes, a wide pointed dark blue witch hat with a gold band, a dark blue short robe with gold trim over a white blouse, a brown belt with a small book charm, black stockings, brown boots'),
    'human_clerk': ('green', 'a friendly adventurer guild receptionist, a woman with chestnut hair in a neat bun and a bright smile, a white blouse with a green ribbon tie, a dark green fitted vest with gold buttons, a long dark green skirt, brown shoes'),
    'guildmaster': ('green', 'a grizzled veteran guild master, a broad man with grey swept-back hair, a scar over one eye and a short grey beard, a long dark brown leather coat with a fur collar worn over a steel breastplate, heavy gloves, dark trousers, tall boots'),
    # The monsters' federation in the great forest.
    'goblin': ('magenta', 'a small friendly goblin villager: green skin, large pointed ears, big bright yellow eyes, a wide smile, a cream cloth tunic with a brown rope belt, brown shorts, bare green feet'),
    'hobgoblin_guard': ('magenta', 'a proud hobgoblin soldier of a monster nation: green skin, pointed ears, short dark hair with a red headband, a determined face, a dark blue Japanese-style gi jacket with white edging under light lamellar chest armour laced with red cord, dark blue hakama trousers, straw sandals with white socks'),
    'oni_warrior': ('green', 'a handsome ogre-kin samurai of a monster nation: light tan skin, two short black horns on the forehead, wild crimson-red hair, sharp red eyes, a black kimono jacket with a red flame pattern at the hem worn over a white under-robe, a wide red sash belt, black hakama trousers, sandals'),
    'oni_maiden': ('green', 'a graceful ogre-kin shrine maiden of a monster nation: fair skin, two small white horns on the forehead, long straight pale pink hair tied low, gentle pink eyes, a white kimono top with wide sleeves, a bright red hakama skirt, a red ribbon, white socks and sandals'),
    'oni_general': ('green', 'the lord commander of a monster nation, a tall ogre-kin noble: fair skin, two long black horns on the forehead, long straight silver-white hair, cool golden eyes, a long white haori coat with a dark blue storm-cloud pattern over a dark indigo kimono, a gold cord belt, black hakama trousers, black boots'),
    'orc_worker': ('magenta', 'a gentle burly orc builder of a monster nation: grey-green skin, a broad boar-like nose, two small tusks, kind small eyes, a yellow cloth headband, a sleeveless tan work vest, a wide brown belt with tool loops, dark green baggy trousers, heavy boots'),
    'lizardfolk': ('magenta', 'a lizardman warrior of a monster nation: teal-blue scaled skin, a short reptile snout, calm yellow eyes, a small head crest, a bronze chest plate over a blue cloth wrap, a blue loincloth with a gold border, bronze bracers, bare clawed feet'),
    # The dwarves' kingdom under the mountain.
    'dwarf_smith': ('green', 'a stocky dwarf master blacksmith: a huge braided ginger beard with brass rings, bushy eyebrows, a soot-stained cream shirt with rolled sleeves, a thick dark leather apron, heavy leather gloves, brown trousers, iron-capped boots'),
    'dwarf_guard': ('green', 'a stocky dwarf soldier of a mountain kingdom: a long braided black beard, an open-faced steel helmet with brass trim, heavy steel plate armour with brass rivets over a dark red gambeson, steel gauntlets, steel greaves and boots'),
    'dwarf_king': ('green', 'the heroic king of the dwarves, taller and broader than other dwarves: a stern noble face, a short neat black beard and slicked-back black hair, a simple gold crown, polished steel plate armour with gold edging, a long deep-red royal cape with white fur at the shoulders, steel boots'),
    # Valemont: a rich and warlike kingdom of men.
    'vale_knight': ('green', 'a proud knight of a rich warlike kingdom: an open-faced polished steel helmet with a tall crimson plume, a stern young face with a thin scar, full polished steel plate armour with gold edging, a crimson surcoat with a gold rampant stag emblem, a gold belt, steel gauntlets and steel boots'),
    'vale_noble': ('green', 'a haughty wealthy nobleman: slicked dark hair, a thin curled moustache and a smug smile, a crimson velvet doublet with rich gold embroidery, a white lace collar, a short black half-cape over one shoulder, a jewelled gold chain, black breeches, white stockings, buckled black shoes'),
    'vale_king': ('green', 'a proud greedy king of men, broad and heavy: a curled blond beard, small sharp eyes, a tall gold crown set with rubies, a long crimson royal robe trimmed with white spotted ermine fur worn over a gilded gold breastplate, many gold rings, a jewelled belt, gold-buckled boots'),
    # Solenne: the holy empire.
    'paladin': ('green', 'a holy knight of a church empire: short blond hair, stern clear blue eyes, a thin gold circlet with small wings at the temples, gleaming white plate armour with gold edging, a gold radiant sun emblem on the chest, a long white cloak with a sky-blue lining, white gauntlets and boots'),
    'priestess': ('green', 'a gentle young priestess healer of a church empire: short honey-blonde hair under a white veil with a gold band, kind grey eyes, long white robes with sky-blue trim, a gold radiant sun pendant, a sky-blue sash, white slippers'),
    'pontiff': ('green', 'the aged solemn pontiff of a holy empire, a tall thin old man: a very long white beard, deep-set calm eyes, a tall white and gold mitre hat with a radiant sun, layered white vestments covered in gold sun embroidery, a long gold stole to the knees, a wide sky-blue sash, gold slippers'),
    # Evergrove: the elven dynasty of sorcerers.
    'elf_warden': ('magenta', 'an elf forest warden: very long pointed ears, long straight golden hair tied back, calm green eyes, a leaf-green hooded short cloak with a silver leaf brooch, a fitted silver scale-mail vest over a dark green tunic, brown leather bracers, dark green trousers, tall soft brown boots'),
    'elf_mage': ('magenta', 'an elf court sorcerer: very long pointed ears, very long straight silver hair, narrow violet eyes, a thin silver circlet with a blue gem, a long deep teal robe embroidered with silver stars and moons, wide sleeves with a silver lining, a silver sash, pointed teal shoes'),
    'elf_lady': ('magenta', 'an elegant elf townswoman: very long pointed ears, long wavy pale gold hair with small white flowers in it, gentle blue eyes, a flowing pale green dress with long sleeves, a gold leaf-chain belt, a white shawl, soft green shoes'),
    'elf_emperor': ('magenta', 'the ancient emperor of an elven dynasty, tall and slender and ageless: very long pointed ears, floor-length straight white hair, pale golden eyes, a tall silver crown shaped like branching antlers set with emeralds, majestic layered robes of deep forest green and silver with a high collar, a long silver-white mantle, silver shoes'),
    # Fangmarch: the beast kingdom.
    'beast_warrior': ('green', 'a lion-kin beastman warrior of a beast kingdom: tan skin, round lion ears, a huge shaggy golden mane of hair, fierce amber eyes, small fangs and whisker marks on the cheeks, a red cloth chest wrap with a brown leather harness, a tawny fur mantle on the shoulders, bronze clawed gauntlets, a red sash, baggy tan trousers, wrapped bare feet'),
    'beast_hunter': ('green', 'a wolf-kin beastwoman huntress of a beast kingdom: light brown skin, tall grey wolf ears, long wild silver-grey hair, sharp yellow eyes, two blue face-paint stripes on each cheek, a dark hide vest with grey fur trim, a necklace of fangs, leather arm wraps, dark brown hide trousers, fur-trimmed boots'),
    'beast_trader': ('green', 'a sly cheerful fox-kin beastman merchant of a beast kingdom: fair skin, big orange fox ears with white tips, short orange hair, narrow smiling eyes, a loose purple and gold patterned desert robe, many bead necklaces, a wide yellow sash stuffed with pouches, baggy white trousers, curled-toe sandals'),
    'beast_king': ('green', 'the mighty king of a beast kingdom, a huge white-tiger-kin beastman: broad and tall, round white tiger ears, long white hair with black stripes, burning golden eyes, black stripe marks on the cheeks, fangs in a confident grin, a black open war coat with gold edging, a white tiger-fur mantle over the shoulders, heavy gold arm rings, a necklace of big claws, a red waist sash, black trousers, gold-plated boots'),
    # The Horde.
    'orc_raider': ('magenta', 'a savage starving orc raider: dull olive-brown skin, a boar-like snout, two big yellowed tusks, glowing hungry yellow eyes, a rusty iron pot helmet, ragged brown hide armour with bone toggles, a rope belt with a skull, torn dark trousers, wrapped feet'),
    'orc_shaman': ('magenta', 'a hunched orc shaman: dull olive-brown skin, a boar-like snout, small tusks, glowing sickly green eyes, a headdress of feathers and small bones, a ragged dark purple hooded robe with green rune marks, a necklace of teeth, wrapped feet'),
    'orc_chief': ('magenta', 'a huge orc warlord: dark grey-green skin, a boar-like snout, two enormous curved tusks, burning yellow eyes, a black iron crown-helmet with horns, heavy black iron plate armour with spikes on the shoulders, a tattered blood-red cloak at the shoulders, a belt of skulls, iron boots'),
    # The legends of 1.4.0: one of each in a world. Our own people, with our own names (see Legends.java).
    'sword_saint': ('green', 'a legendary wandering sword master, a lean weathered woman of sixty with a calm lined face and half-closed grey eyes: long iron-grey hair tied in a high tail with a red cord, a faded indigo travelling robe crossed at the chest with frayed hems, a wide dark grey sash, white bandage wraps on both forearms, a round straw travelling hat hanging on her back by its cord, grey baggy trousers bound at the shins, straw sandals'),
    'hero': ('green', 'a legendary young hero champion of the people, a man with short tousled auburn hair, bright determined sky-blue eyes and a warm smile: shining white plate armour with gold edging and a gold rising-sun crest on the chest, a long sky-blue cape with a white lining, a white scarf at the neck, white and gold gauntlets, white armoured boots'),
    'sage': ('magenta', 'a legendary ancient elf sage, a tiny bent very old elf woman with a kind wrinkled face and round gold spectacles: very long pointed ears, a white braid reaching the ground, a wreath of green leaves and small red berries on her head, layered moss-green and brown robes patched and embroidered with gold leaves, a thick brown knitted shawl, many small pouches and bottles on her belt, soft brown slippers'),
    'master_smith': ('green', 'a legendary dwarf master smith, a huge broad dwarf with a fierce proud face: a wild soot-black beard braided with glowing orange ember beads, a bald head with brass goggles pushed up on the forehead, bare muscular right arm, the whole left arm a heavy bronze and steel mechanical gauntlet, a thick dark leather apron branded with glowing gold runes over a bare chest, a wide belt hung with hammers, dark trousers, heavy iron boots'),
    'sovereign': ('green', 'a legendary demon sovereign who walks by night, tall and slender and elegant with a cold amused smile: chalk-white skin, glowing crimson eyes, very long straight black hair, two long curved crimson horns sweeping back from the temples, a long black high-collared coat lined with deep violet and edged with silver thread, silver chains across the chest, a violet sash, black gloves, tall black boots'),
    # The villains of the Labyrinth's halls (1.7.0). Our own designs and names: familiar kinds of anime villain, none a character from any story.
    'villain_mirror': ('green', 'a calm treacherous scholar-swordsman villain with a faint knowing smile: long straight silver hair tied in a low tail, round thin gold spectacles, narrow grey eyes, a long deep indigo high-collared coat with silver mirror-shard ornaments on the shoulders, a pale grey robe beneath, a silver sash, indigo trousers, black boots'),
    'villain_warlord': ('green', 'a legendary undying warlord villain: short cropped white hair, a deep scar across the nose, fierce golden eyes, a confident smirk, heavy dark blue plate armour with gold edging and a gold dragon crest on the chest, a tattered grey cape, gold gauntlets, dark blue armoured boots'),
    'villain_tyrant': ('green', 'an arrogant ancient king of calamity villain with a wide cruel grin: bronze skin, long black hair in a high topknot, burning orange eyes, sharp teeth, a loose red and gold robe worn open at the chest, heavy gold arm rings and a gold collar, a black sash, red trousers, gold sandals'),
    'villain_falcon': ('magenta', 'a beautiful cold fallen knight-commander villain: short neat black hair, serene pale blue eyes, a thin silver circlet, gleaming white plate armour with sky-blue enamel and a single feathered pauldron on one shoulder, a long sky-blue cape, white gauntlets, silver boots'),
    'villain_puppeteer': ('magenta', 'a tall grinning flamboyant puppet-master villain: slicked-back dark green hair, a round red monocle over one eye, a huge toothy grin, a purple harlequin tailcoat with diamond patches and gold buttons, a white ruffled cravat, white gloves with silver rings on every finger, black and purple diamond trousers, pointed purple shoes'),
    'villain_chimera': ('magenta', 'a king of chimera insects villain, a lean humanoid insect: smooth jade-green carapace skin with pale cream chest and thigh plates, a rounded helmet-like head with a short crest, cold violet eyes with slit pupils, no nose, a thin mouth, segmented forearms, clawed three-toed feet'),
    'villain_count': ('green', 'an immortal vampire count villain striking a haughty look: swept-up golden hair, pale skin, glowing amber eyes, fangs in a mocking smile, a high-collared black tailcoat with rich gold embroidery over a deep red waistcoat, a gold neck cloth, black trousers, tall gold-trimmed boots'),
    'villain_marshal': ('green', 'a ruthless ice-wielding woman general villain with a cold smile: short black bob hair, crimson eyes, a dark navy military greatcoat with a white fur collar and ice-crystal epaulettes, silver buttons, a silver belt, navy trousers tucked into tall black boots, white gloves'),
    'villain_emperor': ('green', 'a small sleek alien emperor of the void villain: smooth obsidian-black skin, glowing gold crystal plates on the forehead, chest, forearms and knees, a crown of five short gold horns, thin glowing cyan eyes, a thin smirk, a short high-collared crimson cape, clawed hands and feet, no hair'),
    'villain_admiral': ('green', 'a huge laughing pirate lord of the deep villain: a broad heavy body, a bald head with a black eyepatch, a big braided red beard with gold rings, a gap-toothed grin, a long sea-green captain coat with brass buttons and barnacles on the shoulders worn open over a striped shirt, a heavy iron anchor-chain belt, brown trousers, heavy black boots'),
    'villain_progenitor': ('green', 'an elegant pale progenitor of night demons villain: short wavy black hair, pale white skin, plum-red eyes with slit pupils, a cold thin smile, a dark wine-red three-piece suit with a black shirt and a silver tie pin, black gloves, a short black shoulder cape, polished black shoes'),
    'villain_prophet': ('green', 'a solemn self-proclaimed god of sorrow villain: long white hair tied back, a grey cloth blindfold over the eyes, a calm blank face, layered grey-blue monk robes with a pattern of falling raindrops, a string of large dark prayer beads around the neck, a rope belt, bare feet in straw sandals'),
}
# The wild creatures of 1.8.0 (WildEntity.Kind). Our own designs: familiar kinds of anime monster (the walking dead of a
# tomb kingdom, curses born of ill feeling, great beasts), none a creature or character from any story.
MONSTER = ('A character sheet for a 3D block-figure toy made of plain rectangular boxes, like a Minecraft player skin: a cube head, '
           'a box torso, two straight box arms hanging straight down at the sides touching the torso, two straight box legs together. '
           'Strictly flat orthographic %s view, perfectly symmetrical stance, full figure from the top of the head to the soles, '
           'filling the height of the picture, centred. Drawn in a dark Japanese fantasy anime style, not realistic: flat cel-shaded colours with '
           'one tone of shadow, clean dark outlines, bold readable shapes, menacing. Empty hands, no weapons, no shield, nothing held. '
           'No perspective, no shadow, no floor, no text, no border. Background: one flat solid %s colour. The monster: %s')
WILD_BODIES = {
    'wild_deathguard': ('green', 'a towering undead knight: a skull face with burning red eye sockets inside a black open-faced great helm, heavy jagged black plate armour '
                                 'edged in dull crimson, veined with glowing red cracks, a tattered dark red tabard, spiked pauldrons flat against the shoulders, armoured gauntlets and sabatons'),
    'wild_hollow_magus': ('green', 'an undead skeleton sorcerer: a bare skull with cold blue flames in the eye sockets, a tall tarnished gold crown, a deep violet hooded robe '
                                   'with gold embroidery and a high collar, a gold chain with a blue gem on the chest, skeletal hands, the robe reaching the feet'),
}
HIDE = ('A seamless tileable square texture of a fantasy monster\'s skin, viewed flat straight on, filling the whole picture edge to edge with nothing else, '
        'in a Japanese anime style: clean cel shading, flat colours with one tone of shadow, dark outlines round each scale, plate or tuft, bold readable shapes, '
        'even lighting, no perspective, no eyes, no face, no text, no border, no vignette. The surface: %s')
HIDES = {
    'wild_bone': 'old ivory bone with fine dark cracks and a few darker stains',
    'wild_sinew': 'dark dried red-brown sinew and rotten muscle fibre stretched in strands over black',
    'wild_soulfire': 'swirling ghostly blue and cyan spirit flame, bright cyan-white cores, on deep blue',
    'wild_bark': 'dark green thorny vine bark, woven stems with small sharp pale thorns',
    'wild_petal': 'fleshy crimson flower petal with darker veins and a pale yellow edge',
    'wild_crow': 'glossy black bird feathers overlapping in rows with a faint violet sheen',
    'wild_gloom': 'lumpy wet violet-purple monster flesh: many rounded bulges each with a dark outline, darker plum blotches, small pale lilac warts and a few glossy highlights',
    'wild_stitched': 'patchwork of pale grey-green and sickly pink dead skin sewn together with thick black stitches',
    'wild_chitin': 'glossy segmented centipede shell plates, black with dark red bands and orange edges',
    'wild_eyeflesh': 'slimy green-teal monster hide with purple veins and small round bumps',
    'wild_widow': 'short bristly black spider hair with scattered blood-red hourglass markings',
    'wild_stag': 'spectral midnight-blue fur thinning to show pale ribs of bone, wisps of cyan glow between',
    'wild_ash': 'ashen grey cracked stone-like giant skin with thin black streaks running downward like tears',
    'wild_rime': 'overlapping ice-blue dragon scales, each with a white frosted edge',
    'wild_rime_belly': 'broad pale cream-white dragon belly plates in horizontal bands with frost at the seams',
    'wild_sand': 'thick ringed sand-coloured worm hide, tan and ochre leathery ridges with darker creases',
    'wild_roc': 'storm-grey and slate-blue large bird feathers overlapping in rows, a few tipped with gold',
    'wild_iron': 'battered black iron plate with rivets, scratches and dull crimson enamel edging',
    'wild_wax': 'pale yellow dripping candle wax over a black iron lantern cage, glowing warm orange through the gaps',
    'wild_moss': 'shaggy dark green swamp moss and weed hanging in strands over wet brown hide',
}
FACE = ('The face of a fantasy anime monster seen exactly from the front, flat orthographic view, symmetrical, cropped tight so the face fills the whole square picture, '
        'drawn in a Japanese anime style: flat cel-shaded colours, clean dark outlines, bold shapes. No body, no neck, no text, no border. '
        'Whatever is not the face is one flat solid magenta colour. The face: %s')
FACES = {
    'wild_wisp_face': 'a small old ivory human skull with cold blue flame burning in the eye sockets and behind the teeth',
    'wild_thornling_face': 'a carnivorous flower bud: a round dark green bulb split by a wide jagged mouth of pale thorns for teeth, two small angry yellow eyes above it',
    'wild_gloom_face': 'a squat violet-purple curse creature: one enormous grinning mouth of blunt human-like teeth across the whole width, and seven mismatched staring eyes scattered above it',
    'wild_brute_face': 'a lumpy stitched-together dead giant: grey-green and pink skin patches sewn with black thread, one large bulging yellow eye and one small sewn-shut eye, a crooked mouth of broken teeth',
    'wild_gazer_face': 'one single gigantic bloodshot eyeball filling the picture: a glowing amber iris with a vertical slit pupil, surrounded by slimy green-teal eyelid flesh',
    'wild_widow_face': 'a smooth white porcelain theatre mask of a calm smiling woman with narrow black eye slits, thin red painted lips and two red dots on the brow, framed by black bristly spider hair, eight small red eyes above the mask',
    'wild_colossus_face': 'a cracked pale stone mourning mask with hollow black weeping eye holes that run with black tears, and a long downturned mouth slit, set in ashen grey stone-like skin',
    'wild_devourer_face': 'the round open mouth of a giant sand worm seen from the front: rings of long curved ivory teeth pointing inward round a dark red throat, sand-coloured lips',
    'wild_lantern_face': 'a wide flat swamp anglerfish head: a huge underbite full of long needle teeth, two tiny white blind eyes, dark mossy green-brown skin',
    'wild_hound_face': 'the skull of a wolf from the front: old ivory bone, long snout, bared fangs, cold blue flame in the eye sockets, shreds of dark red sinew',
}
WING = ('One single outstretched wing of a fantasy anime creature seen flat from directly above, laid out horizontally: the shoulder joint at the left edge of the picture, '
        'the wing tip at the right edge, the leading edge along the top; the wing fills the whole width. Japanese anime style: flat cel-shaded colours, clean dark outlines. '
        'Only the wing: no body, no text. Background: one flat solid magenta colour. The wing: %s')
WINGS = {
    'wild_crow_wing': 'a glossy black crow wing with long ragged flight feathers and a faint violet sheen',
    'wild_roc_wing': 'the vast wing of a storm bird: storm-grey and slate-blue feathers, long primary feathers tipped with gold, small arcs of lightning along the leading edge',
    'wild_drake_wing': 'a frost dragon wing: ice-blue finger bones with pale translucent blue-white membrane between them, frost along the edges',
}

ICON = ('A single video game inventory item icon in clean bold pixel-art style, viewed straight on, centred, filling most of the picture, '
        'thick dark outline, no text, no border, no shadow. Background: one flat solid green colour. The item: %s')
ITEMS = {
    'guild_tag': 'an adventurer guild identification tag: a small rectangular bronze metal plate on a short neck chain, embossed with a simple crossed sword and staff emblem',
    'icon': 'a round emblem: a cute smiling blue slime sitting in front of a small Japanese-style castle town under a rising sun, bright anime colours',
}
TILE = ('A seamless tileable square game block texture, viewed flat straight on, filling the whole picture edge to edge, '
        'in the style of the painted backgrounds of a bright Japanese isekai fantasy anime: clean cel shading, flat colours with soft gradients, '
        'simple readable shapes, not gritty, not photorealistic, even lighting, no perspective, no text, no border, no vignette. The surface: %s')
BLOCKS = {
    'guild_board': 'a wooden adventurer guild quest board: warm oak planks in a sturdy darker frame, with many cream paper quest notices pinned to it in neat rows, some with red wax seals and small monster sketches',
    'war_drum_side': 'the side of a crude orc war drum: dark wood staves bound with rusty iron bands and rope, with bone toggles and a red painted tusk mark',
    'war_drum_top': 'the top of a crude orc war drum seen from above: a round stretched tan hide skin laced to a dark wooden rim with rope, a red painted boar skull mark in the middle',
    # The roads of 1.2.0.
    'trodden_road': 'a hard-packed earth road seen from directly above: warm tan-brown trampled dirt, smooth and flat, with a few faint darker wheel ruts and small pale pebbles pressed into it, evenly spread, no grass',
    'cobbled_road': 'an old cobbled road seen from directly above: rounded grey and warm beige river cobbles of different sizes set close together in dark earth, worn smooth, a little moss in a few joints',
    'flagstone_road': 'a desert road seen from directly above: large irregular pale sandstone flagstones fitted together with thin sand-filled joints, sun-bleached cream and honey colours, lightly worn',
    'bridge_planks': 'the deck of a wooden bridge seen from directly above: four broad weathered dark brown planks running left to right, with visible grain, a few knots, and a row of small dark iron nail heads near each end',
    'milestone': 'the face of a carved grey stone road marker: a smooth weathered granite slab with a simple border groove, a carved compass star in the middle and a short carved arrow under it, a little lichen at the bottom',
    'waylamp': 'one side panel of a roadside lantern: a warm glowing amber paper pane with a soft bright centre, held in a dark iron frame with a cross bar, the whole panel filling the picture',
    # The labyrinth of 1.6.0.
    'labyrinth_gate': 'the face of an ancient magical gate stone: dark blue-grey carved stone with a large glowing cyan spiral maze emblem in the middle, ringed by small glowing runes, thin gold inlay lines in the corners, mysterious and inviting',
    'labyrinth_descent': 'a magical stairway seal seen from directly above: dark stone tiles with a glowing violet and blue swirling portal circle in the middle, concentric rings of light and a small downward-pointing arrow rune, sparks of light',
    'labyrinth_return': 'a magical return stone: pale cream carved stone with a glowing warm golden sun emblem in the middle and a small upward-pointing arrow rune, soft golden light in the grooves, calm and safe looking',
    'dungeon_door': 'the face of an ancient sealed vault door: heavy weathered grey-green stone slabs bound with corroded bronze bands, a round bronze lock plate in the middle with a faint glowing green keyhole rune, moss in the cracks',
    'road_post': 'dark stained timber: the side of a squared wooden post, vertical wood grain in deep brown, with two thin black iron bands across it',
}

# The standards of 1.3.0: the cloth each nation flies over a place it holds. Emblems of our own.
CLOTH = ('A flat heraldic war banner cloth for a fantasy anime kingdom, seen straight on, the cloth filling the whole square picture edge to edge with no pole and no background, '
         'clean cel shading, bold simple shapes, a thin gold embroidered border along all four edges, slight woven fabric texture, even lighting, no text, no letters. The banner: %s')
STANDARDS = {
    'standard_federation': 'sky blue cloth with one large emblem in the middle: a white swirling storm cloud above a dark green tree',
    'standard_ironhold': 'burnt bronze-orange cloth with one large emblem in the middle: a black hammer crossed over a black anvil under a small mountain peak',
    'standard_brightmoor': 'fresh green cloth with one large emblem in the middle: a golden sun rising over two rolling hills',
    'standard_valemont': 'rich golden-yellow cloth with one large emblem in the middle: a crimson castle tower between two crimson upright swords',
    'standard_solenne': 'white cloth with one large emblem in the middle: a radiant golden sun disc with long straight rays and a small white flame at its centre',
    'standard_evergrove': 'deep teal-green cloth with one large emblem in the middle: a tall silver tree with spreading branches and a crescent moon above it',
    'standard_fangmarch': 'dark orange cloth with one large emblem in the middle: a black beast paw print with three long claw slashes across it',
}

def draw(name, prompt, width, height):
    path = ART + name + '.png'
    if os.path.exists(path) and name not in sys.argv:
        return
    print('drawing', name, flush=True)
    body = {'model': MODEL, 'prompt': prompt, 'width': width, 'height': height, 'format': 'png', 'hide_watermark': True, 'safe_mode': True}
    req = urllib.request.Request('https://api.venice.ai/api/v1/image/generate', data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(req, timeout=400) as r:
            image = json.load(r)['images'][0]
    except urllib.error.HTTPError as e:
        print('  refused:', name, e.code, e.read()[:300], flush=True)
        return
    except Exception as e:
        print('  failed:', name, e, flush=True)
        return
    os.makedirs(ART, exist_ok=True)
    with open(path, 'wb') as f:
        f.write(base64.b64decode(image))
    from PIL import Image   # kept at half size: plenty for wrapping onto a model, and small enough to keep in the repository
    im = Image.open(path).convert('RGB')
    im.resize((im.size[0] // 2, im.size[1] // 2), Image.LANCZOS).save(path, optimize=True)

if __name__ == '__main__':
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    jobs = []
    for name, (back, what) in PEOPLE.items():
        for view in ('front', 'back'):
            if not only or name in only or name + '_' + view in only:
                jobs.append((name + '_' + view, BODY % (view, back, what + ('. Seen from behind: the back of the head and hair, the back of the clothes.' if view == 'back' else '')), 1024, 1536))
    for name, (back, what) in WILD_BODIES.items():
        for view in ('front', 'back'):
            if not only or name in only or name + '_' + view in only:
                jobs.append((name + '_' + view, MONSTER % (view, back, what + ('. Seen from behind: the back of the head, the back of the armour or robe.' if view == 'back' else '')), 1024, 1536))
    for table, prompt, w, h in ((HIDES, HIDE, 1024, 1024), (FACES, FACE, 1024, 1024), (WINGS, WING, 1536, 1024)):
        for name, what in table.items():
            if not only or name in only:
                jobs.append((name, prompt % what, w, h))
    for name, what in ITEMS.items():
        if not only or name in only:
            jobs.append((name, ICON % what, 1024, 1024))
    for name, what in BLOCKS.items():
        if not only or name in only:
            jobs.append((name, TILE % what, 1024, 1024))
    for name, what in STANDARDS.items():
        if not only or name in only:
            jobs.append((name, CLOTH % what, 1024, 1024))
    from concurrent.futures import ThreadPoolExecutor   # a drawing takes Venice about two minutes: several at once
    with ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda j: draw(*j), jobs))
