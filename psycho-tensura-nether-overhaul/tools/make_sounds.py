#!/usr/bin/env python3
"""Makes the demons' voices (Japanese, spoken by ElevenLabs' stock voices) and the sounds of their skills,
and writes sounds.json. Run from the mod's folder: python3 tools/make_sounds.py

A sound that is already in the mod is left alone, so running this again costs nothing; delete a file (or pass
--force) to have it made afresh. It needs an ElevenLabs key: in this project's cloud environment one is saved
for api.elevenlabs.io and added to requests by the network, so none appears here. No real person's voice is
imitated: only the stock voices named below are used.

The table of lines is also read by make_assets.py (for the subtitles) and must match Sounds.java."""
import json, os, subprocess, sys, tempfile, urllib.request

OUT = 'src/main/resources/assets/psycho_nether/'
MODEL = 'eleven_v3'   # understands [tags] for how a line is said
VOICES = {  # rank id -> a stock ElevenLabs voice
    'imp': 'cgSgspJ2msm6clMCkdW9',                 # Jessica: playful, bright
    'shade': 'pFZP5JQG7iQjIQuC4Bku',               # Lily: velvety
    'lesser_demon': 'N2lVS1w4EtoT3dr4eOWO',        # Callum: husky trickster
    'greater_demon': 'nPczCjzI2devNBz1zQrb',       # Brian: deep, resonant
    'abyss_knight': 'SOYHLrjzK2X1ezoPC6cr',        # Harry: fierce warrior
    'arch_demon': 'pNInz6obpgDQGcFmaJgB',          # Adam: dominant, firm
    'abyssal_primordial': 'SAz9YHcvj6GT2YYXdXww',  # River: relaxed, neutral
    'primordial_violet': 'XrExE9yKIg1WjnnlVkGX',   # Matilda
    'primordial_verdant': 'Xb7hH8MSUJpSbSDYk0k2',  # Alice
    'primordial_azure': 'EXAVITQu4vr4xnSDxMaL',    # Sarah
    'primordial_amber': 'FGY2WhTYpPnrIDTdsKH5',    # Laura: sassy
    'primordial_pearl': 'hpp4J3VqNfWAUOO0d1Us',    # Bella
    'primordial_onyx': 'JBFqnCBsd6RMkjVDRZzb',     # George: warm, captivating
    'primordial_crimson': 'IKne3meq5aSn9XLyUdCD',  # Charlie: deep, confident
    'abyss_dragon': 'pqHfZKP75CvOlQylNhV4',        # Bill: old, wise
    'citizen_smith': 'iP95p4xoKVk53GoZ742B',       # Chris: down-to-earth
    'citizen_merchant': 'TX3LPaxmHKxFdv7VOQHJ',    # Liam: energetic
    'citizen_alchemist': 'cjVigY5qzO86Huf0OWal',   # Eric: smooth
    'guard': 'onwK4e9ZLuTAKqWW03F9',               # Daniel: steady
    'inferno_tyrant': 'nPczCjzI2devNBz1zQrb',      # Brian: deep, resonant
    'moon_jester': 'N2lVS1w4EtoT3dr4eOWO',         # Callum: husky trickster
    'world_voice': 'Xb7hH8MSUJpSbSDYk0k2',         # Alice: clear, even (the voice that announces achievements)
}
# rank id -> {moment: (what is said, with [how], and what it means)}
# A few words are written in kana on purpose: the voice read their kanji wrongly (checked by having the
# finished lines transcribed back with ElevenLabs' speech-to-text).
LINES = {
    'imp': {
        'arrive': ('[giggles] みーつけた！あそぼ、あそぼ！', 'Found you! Play with me!'),
        'flame': ('[shouting playfully] えいっ！こくえん、だよ！', 'Take that! It is Black Flame!'),
    },
    'shade': {
        'arrive': ('[eerie whisper, drawn out, hungry] ……かげは、どこにでもいる。', '...Shadows are everywhere.'),
        'shadow': ('[eerie whisper, drawn out, hungry] かげ移動……後ろだよ。', 'Shadow Motion... behind you.'),
    },
    'lesser_demon': {
        'arrive': ('[laughs] さあさあ、道化の時間だ！', 'Come, come! It is the jester\'s hour!'),
        'flame': ('[shouting, fierce, full of emotion] もえろ！こくえん！', 'Burn! Black Flame!'),
    },
    'greater_demon': {
        'arrive': ('[deep, menacing] 人間か……久しぶりのごちそうだ。', 'A human... a feast, after so long.'),
        'flame': ('[shouting, fierce, full of emotion] もえつきろ！こくえん！', 'Burn away! Black Flame!'),
        'lightning': ('[shouting, fierce, full of emotion] おちろ！こくらい！', 'Fall! Black Lightning!'),
        'shadow': ('[amused, laughing lightly, taunting] 遅い。', 'Too slow.'),
    },
    'abyss_knight': {
        'arrive': ('[stern, forceful, shouting] この先は通さん。祭壇は、我が守る。', 'None shall pass. I guard the altar.'),
        'slam': ('[roaring, furious, at the top of the voice] くだけろ！重力崩壊！', 'Shatter! Gravity Collapse!'),
    },
    'arch_demon': {
        'arrive': ('[arrogant] ほう……我が塔を登りきったか。褒めてやろう。', 'Oh? You climbed my tower. I commend you.'),
        'flame': ('[shouting, fierce, full of emotion] 灰になれ！黒炎！', 'Turn to ash! Black Flame!'),
        'lightning': ('[shouting, fierce, full of emotion] さばきだ！こくらい！', 'Judgment! Black Lightning!'),
        'shadow': ('[mocking, sneering, laughing] どこを見ている？', 'Where are you looking?'),
        'summon': ('[commanding, shouting, full of authority] 来い、我が眷属ども！', 'Come, my kin!'),
    },
    'abyssal_primordial': {
        'arrive': ('[amused, theatrical, savoring every word] ようこそ、俺の魔界へ。[chuckles] 少しは楽しませてくれよ？', 'Welcome to my Nether. Do entertain me a little.'),
        'flame': ('[intense, dramatic, relishing] もえろ。こくえん。', 'Burn. Black Flame.'),
        'lightning': ('[icy, sharp, contemptuous] 落ちろ。こくらい。', 'Fall. Black Lightning.'),
        'shadow': ('[amused, laughing lightly, taunting] こっちだよ。', 'Over here.'),
        'slam': ('[shouting, fierce, full of emotion] つぶれろ！', 'Be crushed!'),
        'summon': ('[commanding, shouting, full of authority] 出てこい、みんな。', 'Come out, everyone.'),
        'cannon': ('[rising intensity, shouting] けしとべ……しんえん砲！', 'Be erased... Abyss Cannon!'),
        'hellfire': ('[shouting, fierce, full of emotion] 全部燃やす！ヘルフレア！', 'I will burn it all! Hellflare!'),
        'phase2': ('[laughs] やるじゃないか。じゃあ、少し本気を出そう。', 'Not bad. Then I shall get a little serious.'),
        'phase3': ('[furious, shouting] ここからが本番だ！魔王覇気、解放！', 'Now it truly begins! Demon Lord\'s Haki, release!'),
        'death': ('[weakly, amused] はは……お前、強いな。', 'Haha... you are strong.'),
    },
    'primordial_violet': {
        'arrive': ('[playful, sweet] あら、新しいおもちゃ？[giggles] 壊れないでね。', 'Oh, a new toy? Try not to break.'),
        'shadow': ('[teasing] かげ移動。つかまえた！', 'Shadow Motion. Caught you!'),
        'summon': ('[cheerful] みんな、あそんであげて！', 'Everyone, go and play with them!'),
        'hellfire': ('[gleeful, shouting] ぜんぶ燃えちゃえ！ヘルフレア！', 'Let it all burn! Hellflare!'),
        'siphon': ('[playful, sweet] そのたましい、ちょうだい？ソウルドレイン！', 'Give me that soul? Soul Siphon!'),
        'void': ('[gleeful, shouting] ぜんぶ、すいこんじゃえ！ブラックホール！', 'Swallow it all up! Void Collapse!'),
    },
    'primordial_verdant': {
        'arrive': ('[sweetly polite, with chilling menace] お客様ですか。……お掃除の時間ですね。', 'A guest? ...Then it is time to clean up.'),
        'flame': ('[intense, dramatic, relishing] 失礼いたします。こくえん。', 'Pardon me. Black Flame.'),
        'summon': ('[commanding, shouting, full of authority] 皆さん、お出迎えを。', 'Everyone, receive our guest.'),
        'miasma': ('[sweetly polite, with chilling menace] おそうじ、いたします。どくの、はな。', 'Allow me to clean. Miasma Bloom.'),
        'siphon': ('[chilling, relishing, drawn out] いのちを、いただきます。ソウルドレイン。', 'I shall take your life. Soul Siphon.'),
    },
    'primordial_azure': {
        'arrive': ('[icy, contemptuous, dramatic] 侵入者を確認。排除します。', 'Intruder confirmed. Removing.'),
        'lightning': ('[icy, sharp, contemptuous] 落ちなさい。こくらい。', 'Fall. Black Lightning.'),
        'shadow': ('[sharp, taunting] かげ移動。後ろです。', 'Shadow Motion. Behind you.'),
        'summon': ('[commanding, shouting, full of authority] きなさい。', 'Come.'),
        'frost': ('[icy, contemptuous, dramatic] とうけつ、します。アイスプリズン。', 'Freezing. Ice Prison.'),
        'wheel': ('[icy, sharp, contemptuous] さばきを、しっこうします。ジャッジメント。', 'Executing judgment. Wheel of Judgment.'),
    },
    'primordial_amber': {
        'arrive': ('[excited, laughing] やっと来たか！思いっきりやろうぜ！', 'You finally came! Let us go all out!'),
        'flame': ('[shouting, fierce, full of emotion] くらえ！こくえん！', 'Take this! Black Flame!'),
        'slam': ('[roaring, furious, at the top of the voice] ぶっとべ！', 'Go flying!'),
        'cannon': ('[shouting with glee] ぜんぶ吹き飛べ！しんえん砲！', 'Blow it all away! Abyss Cannon!'),
        'meteor': ('[shouting with glee] ふってこい！メテオシャワー！', 'Come raining down! Meteor Shower!'),
        'rush': ('[roaring, furious, at the top of the voice] いくぜ！クリムゾンフラッシュ！', 'Here I come! Crimson Flash!'),
    },
    'primordial_pearl': {
        'arrive': ('[haughty, imperious, dramatic] ごきげんよう。……ひざまずきなさい。', 'Good day. ...Kneel.'),
        'flame': ('[intense, dramatic, relishing] もえなさい。こくえん。', 'Burn. Black Flame.'),
        'lightning': ('[stern, forceful, shouting] さばきを。こくらい。', 'Judgment. Black Lightning.'),
        'hellfire': ('[commanding, shouting] はいになりなさい！ヘルフレア！', 'Become ash! Hellflare!'),
        'wheel': ('[commanding, stern] ひざまずきなさい。ジャッジメント！', 'Kneel. Wheel of Judgment!'),
        'frost': ('[icy, furious, commanding] こおりなさい。アイスプリズン。', 'Freeze. Ice Prison.'),
    },
    'primordial_onyx': {
        'arrive': ('[smooth, chuckling] ふふふ……これはこれは。歓迎いたしますよ。', 'Well, well... You are most welcome.'),
        'flame': ('[silky, sinister, delighted] もえていただきましょう。こくえん。', 'Do burn for me. Black Flame.'),
        'shadow': ('[amused, laughing lightly, taunting] かげ移動。こちらですよ。', 'Shadow Motion. Over here.'),
        'cannon': ('[rising intensity, shouting] 終わりです。しんえん砲！', 'This is the end. Abyss Cannon!'),
        'void': ('[smooth, chuckling] ふふふ……のまれなさい。ブラックホール。', 'Be swallowed. Void Collapse.'),
        'meteor': ('[rising intensity, shouting] ほしよ、おちなさい。メテオシャワー！', 'Stars, fall. Meteor Shower!'),
    },
    'primordial_crimson': {
        'arrive': ('[arrogant, amused] へえ……ここまで来たか。退屈させるなよ？', 'Oh? You made it this far. Do not bore me.'),
        'flame': ('[shouting, fierce, full of emotion] もえつきろ！こくえん！', 'Burn away! Black Flame!'),
        'lightning': ('[shouting, fierce, full of emotion] 落ちろ！こくらい！', 'Fall! Black Lightning!'),
        'shadow': ('[mocking, sneering, laughing] おそいぞ。', 'Too slow.'),
        'slam': ('[roaring, furious, at the top of the voice] つぶれろ！', 'Be crushed!'),
        'cannon': ('[shouting, fierce, full of emotion] 消えろ！しんえん砲！', 'Vanish! Abyss Cannon!'),
        'rush': ('[arrogant, shouting] みきれるか？クリムゾンフラッシュ！', 'Can you follow this? Crimson Flash!'),
        'meteor': ('[shouting, fierce, full of emotion] ふりそそげ！メテオシャワー！', 'Rain down! Meteor Shower!'),
    },
    'abyss_dragon': {
        'arrive': ('[booming, laughing] はっはっはっは！わが巣に来るとは、いい度胸だ！', 'Ha ha ha ha! To come to my roost: you have nerve!'),
        'breath': ('[roaring, furious, at the top of the voice] はいとなれ！', 'Become ash!'),
    },
    # The people of the capital: a greeting when you come to trade, and the guards' challenge to a monster.
    'citizen_smith': {
        'greet': ('[hearty, friendly] らっしゃい！いいもの、そろってるぜ！', 'Welcome! I have good things in stock!'),
    },
    'citizen_merchant': {
        'greet': ('[cheerful, bright] いらっしゃいませ！どうぞ、見ていってください！', 'Welcome! Please, have a look around!'),
    },
    'citizen_alchemist': {
        'greet': ('[warm, gentle, smiling] ようこそ。おくすりを、おさがしですか？', 'Welcome. Are you looking for medicine?'),
    },
    'guard': {
        'alert': ('[stern, shouting] とまれ！ここからさきは、とおさん！', 'Halt! You shall not pass!'),
        'greet': ('[firm, proud, welcoming] ようこそ、みやこへ。もめごとは、なしで頼む。', 'Welcome to the capital. No trouble, please.'),
    },
    # The Inferno Tyrant: a proud lord of flame who enjoys a fight.
    'inferno_tyrant': {
        'arrive': ('[booming, arrogant, laughing] はっはっは！よくきたな、にんげん！もえつきるがいい！', 'Ha ha ha! So you have come, human! Burn away to nothing!'),
        'pillar': ('[shouting, fierce] ほのおよ、たて！フレイムピラー！', 'Flames, rise! Flame Pillar!'),
        'nova': ('[roaring, at the top of the voice] すべて、やきつくせ！インフェルノ！', 'Burn it all! Inferno!'),
        'rage': ('[furious, snarling, delighted] おもしろい……ほんきで、いくぞ！', 'Interesting... now I fight in earnest!'),
        'death': ('[weak, breathless, amused] みごとだ……つよき、ものよ。', 'Well done... strong one.'),
    },
    'moon_jester': {
        'arrive': ('[low sinister chuckle building into unhinged villainous laughter] くくく……あーっはっはっは！みーつけた。', 'Heh heh heh... ah ha ha ha! Found you.'),
        'laugh': ('[shrill, creepy, mocking cackle] ひーっひっひっひっひ！', '(a cackle)'),
        'taunt': ('[sing-song, mocking, sweetly polite] にげても、むだですよ？', 'Running is no use, you know?'),
        'grasp': ('[gleeful, theatrical] さあ、おどりましょう！', 'Now, let us dance!'),
        'storm': ('[ecstatic, shouting, laughing] もっと、もっと！たのしませてください！', 'More, more! Entertain me!'),
        'death': ('[breathless, still giggling weakly] ああ……たのしかった……くくく。', 'Ah... that was fun... heh heh.'),
    },
    # The demonite achievements, announced to the player who earns one: calm and even, as a notice is read out.
    'world_voice': {
        'demonite': ('[calm, even, announcing] こく。デモナイトを、かくとく、しました。', 'Notice. Demonite has been acquired.'),
        'tool': ('[calm, even, announcing] こく。デモナイトの、どうぐを、かくとく、しました。', 'Notice. A demonite tool has been acquired.'),
        'sword': ('[calm, even, announcing] こく。デモナイトの、つるぎを、かくとく、しました。', 'Notice. The demonite sword has been acquired.'),
        'armour': ('[calm, even, announcing] こく。デモナイトの、ぼうぐを、かくとく、しました。', 'Notice. Demonite armour has been acquired.'),
        'full_set': ('[calm, even, announcing] こく。デモナイトの、よろいが、すべて、そろいました。しょうごう、まこうの、あるじを、かくとく、しました。',
                     'Notice. The full suit of demonite is complete. The title "Master of the Demon Ore" has been acquired.'),
        'everything': ('[calm, even, announcing, then warm] こく。すべての、デモナイトそうびを、かくとく、しました。……おめでとうございます。',
                       'Notice. Every piece of demonite gear has been acquired. ...Congratulations.'),
    },
}
# The sounds of the skills themselves: name -> (what to make, seconds, what the subtitle says)
EFFECTS = {
    'flame_cast': ('A bolt of dark magical fire is hurled: a sharp whoosh with a deep crackling roar, fantasy game spell cast', 1.2, 'Black Flame is thrown'),
    'flame_hit': ('A dark fireball bursts on impact: a short heavy thud and a sizzle of hissing embers', 1.0, 'Black Flame bursts'),
    'lightning': ('A huge crack of dark thunder striking the ground right here, deep distorted bass boom, then crackling electricity', 2.0, 'Black Lightning strikes'),
    'cannon_charge': ('An ominous energy weapon charging up: a rising hum and whine building in pitch and intensity, dark magic', 2.0, 'The Abyss Cannon takes aim'),
    'cannon_fire': ('A colossal dark energy beam fires: a deafening blast and a deep sustained roar that fades, anime attack', 2.5, 'The Abyss Cannon fires'),
    'hellfire': ('A ring of fire sweeps outward across the ground: a roaring wave of flames rushing past with a low rumble', 2.5, 'Hellfire spreads'),
    'slam': ('A giant lands with a ground-shattering impact: a deep boom, cracking stone and falling rubble', 1.8, 'The ground is shattered'),
    'dragon_roar': ('A colossal dragon roars: a deep earth-shaking bellow rising to a fierce screech, huge beast, echoing cavern', 3.0, 'The Abyss Dragon roars'),
    'quest_take': ('A paper notice is torn from a board, then a short bright magical chime, game interface sound', 1.2, 'A bounty is taken'),
    'quest_done': ('A short triumphant fantasy fanfare with sparkling chimes, quest complete jingle, bright and happy', 2.5, 'A bounty is paid'),
    'siphon': ('A dark magical tether draining life force: a low pulsing hum with a wet heartbeat throb and a rising eerie whisper, fantasy game spell', 3.0, 'A soul is siphoned'),
    'miasma': ('Clouds of poison gas burst up from the ground: a deep bubbling hiss and a toxic gassy whoosh, fantasy game spell', 2.0, 'Miasma blooms'),
    'frost': ('A ring of ice closes in: sharp crackling frost racing across the ground, glassy freezing creaks and a cold wind, fantasy ice spell', 3.0, 'Ice closes in'),
    'meteor': ('A meteor shower called down: a rising fiery whistle of falling stars from high above with a deep ominous rumble, anime attack', 2.5, 'Stars begin to fall'),
    'wheel': ('Holy beams of light sweeping round: a bright sustained choir-like hum with a slow turning whoosh and a shimmering ring, fantasy light spell', 3.5, 'The Wheel of Judgment turns'),
    'void': ('A black hole opens and pulls everything in: a deep sucking roar dropping in pitch, a swelling bass drone, dark magic', 3.0, 'The void pulls'),
    'rush': ('A lightning-fast sword dash: a sharp slicing whoosh with a metallic ring and a burst of flame, anime slash', 1.0, 'A crimson flash'),
    'calamity_roar': ('A titanic ancient dragon roars with fury: a thunderous earth-shaking bellow that rises into a piercing metallic shriek, colossal monster, vast echoing cavern', 4.0, 'The Calamity Dragon roars'),
    'calamity_breath': ('A dragon breathes a torrent of blue fire: a huge sustained jet-like roar of flames with a searing hiss and crackle, monster fire breath', 5.0, 'Blue flame pours down'),
    'calamity_gale': ('Enormous leathery wings beating hard: deep heavy whooshing wing flaps and a howling gale of wind, giant dragon', 3.0, 'Great wings beat up a gale'),
    'calamity_charge': ('A colossal energy attack charging: a deep rising hum and crackling electricity building to an unbearable whine, anime ultimate attack charge', 2.5, 'The Calamity Dragon gathers its breath'),
    'calamity_beam': ('A gigantic energy beam fires and sustains: an overwhelming blast followed by a continuous roaring laser of plasma and fire, anime ultimate attack', 3.0, 'A beam of blue fire'),
    'tyrant_roar': ('A giant demon lord of fire roars: a huge deep booming humanoid battle roar with crackling flames flaring up around it, echoing cavern', 3.0, 'The Inferno Tyrant roars'),
    'tyrant_flame': ('A great burst of fire erupts upward with a deep whoosh and a roar of flames, like a flamethrower pillar igniting', 2.0, 'Flames erupt'),
    'ooze_gurgle': ('A thick slime monster gurgles and bubbles wetly, a low moaning glug of viscous sludge, close up', 1.5, 'An ooze gurgles'),
    'ooze_spit': ('A wet sticky glob of slime is spat out and splatters, a thick squelching splat', 1.0, 'An ooze spits'),
    'ooze_slam': ('A huge mass of heavy slime slams down on stone with a deep wet thud and a splash of sludge', 1.5, 'An ooze slams down'),
    'jester_whisper': ('Creepy unsettling whispering voices and a faint distorted music box, eerie horror ambience, a presence nearby', 3.0, 'Something whispers'),
    'jester_grasp': ('A ghostly spectral hand reaches and snatches: an eerie rising ethereal whoosh ending in a sharp magical snap', 1.5, 'Ghostly hands grasp'),
    'jester_orb': ('A dark magic orb is hurled: a warbling eerie hum that swells and a bright sinister zap', 1.2, 'Dark magic flies'),
    'tyrant_nova': ('A massive fiery explosion: a deep boom, then a rushing wall of flame spreading outward and crackling away', 3.0, 'An inferno bursts'),
    'hellfang_howl': ('A huge demonic wolf howls: a long deep chilling howl with a dark growling undertone, monster wolf, echoing cavern', 3.0, 'A Hellfang howls'),
    'hellfang_growl': ('A large monstrous wolf snarls and growls viciously, deep and guttural, close up', 1.5, 'A Hellfang snarls'),
    'reaver_call': ('A giant flying sea-monster calls in the distance: a deep eerie whale-like moan with a rasping edge, echoing cavern', 3.0, 'A Sky Reaver calls'),
    'reaver_screech': ('A huge winged monster screeches as it attacks: a piercing raspy shriek with a deep roar under it', 1.8, 'A Sky Reaver screeches'),
    'reaver_spit': ('A monster spits a ball of fire: a wet guttural hack followed by a sharp fiery whoosh', 1.0, 'A Sky Reaver spits fire'),
    'summon': ('A dark summoning portal opens: eerie reversed whispers and a swelling otherworldly swirl ending in a low thump', 2.2, 'Demons are summoned'),
}

# The air of each of the three biomes: a long sound that the game plays round and round while you are there.
AMBIENCE = {
    'abyssal_wastes': 'Dark fantasy underworld ambience: a low distant rumble, slow bubbling lava far away, a dry wind over black rock, faint crackle of embers, no music, seamless loop',
    'aura_hollows': 'Mystical crystal cavern ambience: a soft shimmering magical hum, gentle glassy chimes far off, slow airy drones, water dripping in a vast cave, no music, seamless loop',
    'fallen_boneyard': 'Haunted graveyard cavern ambience: a cold hollow wind moaning softly through giant bones, faint distant ghostly whispers, occasional soft rattle, no music, seamless loop',
}

def post(url, body):
    req = urllib.request.Request(url, data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=180) as r:
        return r.read()

def to_ogg(mp3, path):
    """Minecraft wants Ogg Vorbis, and one channel so the sound comes from where the demon stands."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.mp3') as f:
        f.write(mp3); f.flush()
        subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', f.name, '-af',
                        'silenceremove=start_periods=1:start_threshold=-45dB,loudnorm=I=-16:TP=-1.5', '-ac', '1', '-ar', '44100',
                        '-c:a', 'libvorbis', '-q:a', '4', path], check=True)

def main():
    force = '--force' in sys.argv
    again = '--voices' in sys.argv   # say every line afresh (all but the announcer's), leaving the other sounds alone
    table = {}
    for rank, lines in LINES.items():
        for moment, (text, meaning) in lines.items():
            name = 'voice/%s/%s' % (rank, moment)
            path = OUT + 'sounds/' + name + '.ogg'
            if force or (again and rank != 'world_voice') or not os.path.exists(path):
                print('voice', name)
                to_ogg(post('https://api.elevenlabs.io/v1/text-to-speech/%s?output_format=mp3_44100_128' % VOICES[rank],
                            dict({'text': text, 'model_id': MODEL, 'language_code': 'ja'},
                                 # Everyone but the announcer is played with as much feeling as the voice will give (0 is the model's most expressive setting).
                                 **({} if rank == 'world_voice' else {'voice_settings': {'stability': 0.0}}))), path)
            table[name.replace('/', '.')] = {'subtitle': 'subtitles.psycho_nether.' + name.replace('/', '.'), 'sounds': ['psycho_nether:' + name]}
    for effect, (prompt, seconds, _) in EFFECTS.items():
        name = 'sfx/' + effect
        path = OUT + 'sounds/' + name + '.ogg'
        if force or not os.path.exists(path):
            print('effect', name)
            to_ogg(post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': seconds, 'prompt_influence': 0.5}), path)
        table[name.replace('/', '.')] = {'subtitle': 'subtitles.psycho_nether.' + name.replace('/', '.'), 'sounds': ['psycho_nether:' + name]}
    for biome, prompt in AMBIENCE.items():
        name = 'ambient/' + biome
        path = OUT + 'sounds/' + name + '.ogg'
        if force or not os.path.exists(path):
            print('ambience', name)
            try:
                mp3 = post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': 20, 'prompt_influence': 0.4, 'loop': True})
            except Exception:
                mp3 = post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': 20, 'prompt_influence': 0.4})
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with tempfile.NamedTemporaryFile(suffix='.mp3') as f:   # (quieter than a voice, and not trimmed: it must join end to end)
                f.write(mp3); f.flush()
                subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', f.name, '-af', 'loudnorm=I=-24:TP=-3', '-ac', '2', '-ar', '44100',
                                '-c:a', 'libvorbis', '-q:a', '4', path], check=True)
        table['ambient.' + biome] = {'sounds': [{'name': 'psycho_nether:' + name, 'stream': True}]}
    with open(OUT + 'sounds.json', 'w') as f:
        json.dump(table, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(len(table), 'sounds')

if __name__ == '__main__':
    main()
