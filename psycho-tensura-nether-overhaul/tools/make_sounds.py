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
        'arrive': ('[whispers] ……影は、どこにでもいる。', '...Shadows are everywhere.'),
        'shadow': ('[whispers] かげ移動……後ろだよ。', 'Shadow Motion... behind you.'),
    },
    'lesser_demon': {
        'arrive': ('[laughs] さあさあ、道化の時間だ！', 'Come, come! It is the jester\'s hour!'),
        'flame': ('[shouting] 燃えろ！黒炎！', 'Burn! Black Flame!'),
    },
    'greater_demon': {
        'arrive': ('[deep, menacing] 人間か……久しぶりのごちそうだ。', 'A human... a feast, after so long.'),
        'flame': ('[shouting] 燃え尽きろ！こくえん！', 'Burn away! Black Flame!'),
        'lightning': ('[shouting] 落ちろ！黒雷！', 'Fall! Black Lightning!'),
        'shadow': ('[amused] 遅い。', 'Too slow.'),
    },
    'abyss_knight': {
        'arrive': ('[stern] この先は通さん。祭壇は、我が守る。', 'None shall pass. I guard the altar.'),
        'slam': ('[roaring] くだけろ！重力崩壊！', 'Shatter! Gravity Collapse!'),
    },
    'arch_demon': {
        'arrive': ('[arrogant] ほう……我が塔を登りきったか。褒めてやろう。', 'Oh? You climbed my tower. I commend you.'),
        'flame': ('[shouting] 灰になれ！黒炎！', 'Turn to ash! Black Flame!'),
        'lightning': ('[shouting] さばきだ！こくらい！', 'Judgment! Black Lightning!'),
        'shadow': ('[mocking] どこを見ている？', 'Where are you looking?'),
        'summon': ('[commanding] 来い、我が眷属ども！', 'Come, my kin!'),
    },
    'abyssal_primordial': {
        'arrive': ('[calm, amused] ようこそ、俺の魔界へ。[chuckles] 少しは楽しませてくれよ？', 'Welcome to my Nether. Do entertain me a little.'),
        'flame': ('[calm] もえろ。こくえん。', 'Burn. Black Flame.'),
        'lightning': ('[cold] 落ちろ。こくらい。', 'Fall. Black Lightning.'),
        'shadow': ('[amused] こっちだよ。', 'Over here.'),
        'slam': ('[shouting] つぶれろ！', 'Be crushed!'),
        'summon': ('[commanding] 出てこい、みんな。', 'Come out, everyone.'),
        'cannon': ('[rising intensity, shouting] 消し飛べ……しんえん砲！', 'Be erased... Abyss Cannon!'),
        'hellfire': ('[shouting] 全部燃やす！ヘルフレア！', 'I will burn it all! Hellflare!'),
        'phase2': ('[laughs] やるじゃないか。じゃあ、少し本気を出そう。', 'Not bad. Then I shall get a little serious.'),
        'phase3': ('[furious, shouting] ここからが本番だ！魔王覇気、解放！', 'Now it truly begins! Demon Lord\'s Haki, release!'),
        'death': ('[weakly, amused] はは……お前、強いな。', 'Haha... you are strong.'),
    },
    'primordial_violet': {
        'arrive': ('[playful, sweet] あら、新しいおもちゃ？[giggles] 壊れないでね。', 'Oh, a new toy? Try not to break.'),
        'shadow': ('[teasing] かげ移動。つかまえた！', 'Shadow Motion. Caught you!'),
        'summon': ('[cheerful] みんな、あそんであげて！', 'Everyone, go and play with them!'),
        'hellfire': ('[gleeful, shouting] ぜんぶ燃えちゃえ！ヘルフレア！', 'Let it all burn! Hellflare!'),
    },
    'primordial_verdant': {
        'arrive': ('[polite, cold] お客様ですか。……お掃除の時間ですね。', 'A guest? ...Then it is time to clean up.'),
        'flame': ('[calm] 失礼いたします。こくえん。', 'Pardon me. Black Flame.'),
        'summon': ('[commanding] 皆さん、お出迎えを。', 'Everyone, receive our guest.'),
    },
    'primordial_azure': {
        'arrive': ('[flat, cold] 侵入者を確認。排除します。', 'Intruder confirmed. Removing.'),
        'lightning': ('[cold] 落ちなさい。こくらい。', 'Fall. Black Lightning.'),
        'shadow': ('[flat] かげ移動。後ろです。', 'Shadow Motion. Behind you.'),
        'summon': ('[commanding] きなさい。', 'Come.'),
    },
    'primordial_amber': {
        'arrive': ('[excited, laughing] やっと来たか！思いっきりやろうぜ！', 'You finally came! Let us go all out!'),
        'flame': ('[shouting] くらえ！こくえん！', 'Take this! Black Flame!'),
        'slam': ('[roaring] ぶっとべ！', 'Go flying!'),
        'cannon': ('[shouting with glee] ぜんぶ吹き飛べ！しんえん砲！', 'Blow it all away! Abyss Cannon!'),
    },
    'primordial_pearl': {
        'arrive': ('[elegant, cold] ごきげんよう。……ひざまずきなさい。', 'Good day. ...Kneel.'),
        'flame': ('[calm] もえなさい。こくえん。', 'Burn. Black Flame.'),
        'lightning': ('[stern] さばきを。こくらい。', 'Judgment. Black Lightning.'),
        'hellfire': ('[commanding, shouting] はいになりなさい！ヘルフレア！', 'Become ash! Hellflare!'),
    },
    'primordial_onyx': {
        'arrive': ('[smooth, chuckling] ふふふ……これはこれは。歓迎いたしますよ。', 'Well, well... You are most welcome.'),
        'flame': ('[smooth] もえていただきましょう。こくえん。', 'Do burn for me. Black Flame.'),
        'shadow': ('[amused] かげ移動。こちらですよ。', 'Shadow Motion. Over here.'),
        'cannon': ('[rising intensity, shouting] 終わりです。しんえん砲！', 'This is the end. Abyss Cannon!'),
    },
    'primordial_crimson': {
        'arrive': ('[arrogant, amused] へえ……ここまで来たか。退屈させるなよ？', 'Oh? You made it this far. Do not bore me.'),
        'flame': ('[shouting] もえつきろ！こくえん！', 'Burn away! Black Flame!'),
        'lightning': ('[shouting] 落ちろ！こくらい！', 'Fall! Black Lightning!'),
        'shadow': ('[mocking] おそいぞ。', 'Too slow.'),
        'slam': ('[roaring] つぶれろ！', 'Be crushed!'),
        'cannon': ('[shouting] 消えろ！しんえん砲！', 'Vanish! Abyss Cannon!'),
    },
    'abyss_dragon': {
        'arrive': ('[booming, laughing] はっはっはっは！わが巣に来るとは、いい度胸だ！', 'Ha ha ha ha! To come to my roost: you have nerve!'),
        'breath': ('[roaring] はいとなれ！', 'Become ash!'),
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
    'summon': ('A dark summoning portal opens: eerie reversed whispers and a swelling otherworldly swirl ending in a low thump', 2.2, 'Demons are summoned'),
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
    table = {}
    for rank, lines in LINES.items():
        for moment, (text, meaning) in lines.items():
            name = 'voice/%s/%s' % (rank, moment)
            path = OUT + 'sounds/' + name + '.ogg'
            if force or not os.path.exists(path):
                print('voice', name)
                to_ogg(post('https://api.elevenlabs.io/v1/text-to-speech/%s?output_format=mp3_44100_128' % VOICES[rank],
                            {'text': text, 'model_id': MODEL, 'language_code': 'ja'}), path)
            table[name.replace('/', '.')] = {'subtitle': 'subtitles.psycho_nether.' + name.replace('/', '.'), 'sounds': ['psycho_nether:' + name]}
    for effect, (prompt, seconds, _) in EFFECTS.items():
        name = 'sfx/' + effect
        path = OUT + 'sounds/' + name + '.ogg'
        if force or not os.path.exists(path):
            print('effect', name)
            to_ogg(post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': seconds, 'prompt_influence': 0.5}), path)
        table[name.replace('/', '.')] = {'subtitle': 'subtitles.psycho_nether.' + name.replace('/', '.'), 'sounds': ['psycho_nether:' + name]}
    with open(OUT + 'sounds.json', 'w') as f:
        json.dump(table, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(len(table), 'sounds')

if __name__ == '__main__':
    main()
