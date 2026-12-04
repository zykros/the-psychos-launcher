#!/usr/bin/env python3
"""Makes the people's voices (a few words of Japanese, spoken by ElevenLabs' stock voices) and the sounds of
the guild, the war camps and the fighting, and writes sounds.json. Run from the mod's folder:
python3 tools/make_sounds.py

A sound that is already in the mod is left alone, so running this again costs nothing; delete a file (or pass
--force) to have it made afresh. It needs an ElevenLabs key: in this project's cloud environment one is saved
for api.elevenlabs.io and added to requests by the network, so none appears here. No real person's voice is
imitated: only the stock voices named below are used. The lines are our own, not quotations.

The tables must match Sounds.java (a test checks every file is there). `--check` has every voice line
transcribed back and prints what was heard beside what was meant."""
import json, os, subprocess, sys, tempfile, urllib.request

OUT = 'src/main/resources/assets/living_world/'
MODEL = 'eleven_v3'   # understands [tags] for how a line is said
VOICES = {  # voice (FolkEntity.Look) -> a stock ElevenLabs voice
    'merchant': 'TX3LPaxmHKxFdv7VOQHJ',     # Liam: energetic
    'farmer': 'hpp4J3VqNfWAUOO0d1Us',       # Bella: bright, warm
    'innkeeper': 'iP95p4xoKVk53GoZ742B',    # Chris: down-to-earth
    'guard': 'onwK4e9ZLuTAKqWW03F9',        # Daniel: steady
    'swordsman': 'bIHbv24MWmeRgasZH58o',    # Will: young optimist
    'mage': 'FGY2WhTYpPnrIDTdsKH5',         # Laura: quirky
    'clerk': 'cgSgspJ2msm6clMCkdW9',        # Jessica: playful, bright
    'guildmaster': 'pqHfZKP75CvOlQylNhV4',  # Bill: old, wise
    'goblin': 'N2lVS1w4EtoT3dr4eOWO',       # Callum: husky
    'hobgoblin': 'SOYHLrjzK2X1ezoPC6cr',    # Harry: fierce
    'oni_warrior': 'IKne3meq5aSn9XLyUdCD',  # Charlie: deep, confident
    'oni_maiden': 'pFZP5JQG7iQjIQuC4Bku',   # Lily: velvety
    'oni_general': 'cjVigY5qzO86Huf0OWal',  # Eric: smooth
    'orc_worker': 'nPczCjzI2devNBz1zQrb',   # Brian: deep, comforting
    'lizardfolk': 'CwhRBWXzGAHq8TQ4Fs17',   # Roger: resonant
    'dwarf_smith': 'JBFqnCBsd6RMkjVDRZzb',  # George: warm
    'dwarf_guard': 'pNInz6obpgDQGcFmaJgB',  # Adam: firm
    'dwarf_king': 'nPczCjzI2devNBz1zQrb',   # Brian: deep, resonant
    'orc_chief': 'pNInz6obpgDQGcFmaJgB',    # Adam: dominant
    'vale_knight': 'onwK4e9ZLuTAKqWW03F9',  # Daniel: steady
    'vale_noble': 'TX3LPaxmHKxFdv7VOQHJ',   # Liam
    'vale_king': 'pNInz6obpgDQGcFmaJgB',    # Adam: dominant
    'paladin': 'IKne3meq5aSn9XLyUdCD',      # Charlie: deep, confident
    'priestess': 'pFZP5JQG7iQjIQuC4Bku',    # Lily: velvety
    'pontiff': 'pqHfZKP75CvOlQylNhV4',      # Bill: old, wise
    'elf_warden': 'CwhRBWXzGAHq8TQ4Fs17',   # Roger: resonant
    'elf_mage': 'cjVigY5qzO86Huf0OWal',     # Eric: smooth
    'elf_lady': 'hpp4J3VqNfWAUOO0d1Us',     # Bella: bright, warm
    'elf_emperor': 'JBFqnCBsd6RMkjVDRZzb',  # George: warm
    'beast_warrior': 'SOYHLrjzK2X1ezoPC6cr',  # Harry: fierce
    'beast_hunter': 'FGY2WhTYpPnrIDTdsKH5',   # Laura: quirky
    'beast_trader': 'N2lVS1w4EtoT3dr4eOWO',   # Callum: husky
    'beast_king': 'nPczCjzI2devNBz1zQrb',     # Brian: deep, resonant
}
# voice -> {moment: (what is said, with [how], and what it means)}. Mostly kana: the voice misreads some kanji.
LINES = {
    'merchant': {'greet': ('[cheerful] いらっしゃい！いい品がそろってるよ！', 'Welcome! I have fine goods!')},
    'farmer': {'greet': ('[warm] あら、こんにちは。いいお天気ですね。', 'Oh, hello. Lovely weather, is it not?')},
    'innkeeper': {'greet': ('[hearty] よく来たな！まあ、すわってくれ。', 'Good to see you! Come, sit down.')},
    'guard': {'greet': ('[firm] とまれ。……よし、とおっていいぞ。', 'Halt. ...Very well, you may pass.'),
              'alert': ('[shouting] てきしゅうだ！かまえろ！', 'We are attacked! Stand ready!')},
    'swordsman': {'greet': ('[bright] よう！あんたも冒険者か？', 'Hey! Are you an adventurer too?'),
                  'alert': ('[excited, shouting] いくぞ！おれにまかせろ！', 'Here we go! Leave it to me!')},
    'mage': {'greet': ('[curious] あら、あなた……おもしろい魔力ね。', 'Oh, you... what interesting magic you have.'),
             'alert': ('[sharp] さがって！まほうでいくわ！', 'Stand back! I will use magic!')},
    'clerk': {'greet': ('[bright, friendly] ギルドへようこそ！ごようけんは？', 'Welcome to the guild! How may I help?')},
    'guildmaster': {'greet': ('[gruff] ……ふん。うでに、おぼえはあるか？', '...Hm. Can you handle yourself?'),
                    'alert': ('[roaring] ギルドをなめるなよ！', 'Do not take the guild lightly!')},
    'goblin': {'greet': ('[excited] おお！おきゃくさんだ！ようこそ！', 'Oh! A visitor! Welcome!')},
    'hobgoblin': {'greet': ('[proud] ここは、まものの国だ。あらそいは、ごはっとだぞ。', 'This is the monsters\' nation. Fighting is forbidden here.'),
                  'alert': ('[shouting] くせもの！ここは、とおさん！', 'Intruder! You shall not pass!')},
    'oni_warrior': {'greet': ('[cool] ……なにか、ようか？', '...Did you want something?'),
                    'alert': ('[fierce] きる！', 'I will cut you down!')},
    'oni_maiden': {'greet': ('[gentle] ようこそ、おいでくださいました。', 'You are most welcome here.')},
    'oni_general': {'greet': ('[calm, noble] たびのものか。この国のおきてを、まもるなら、かんげいしよう。', 'A traveller? Keep this nation\'s laws and you are welcome.'),
                    'alert': ('[cold fury] この国に、きばをむくか。……おろかな。', 'You bare your fangs at this nation? ...Fool.')},
    'orc_worker': {'greet': ('[slow, kind] やあ。きょうも、いいしごとをしよう。', 'Hello. Let us do good work today.')},
    'lizardfolk': {'greet': ('[formal] われらのほこりにかけて、きゃくじんをまもろう。', 'On our pride, we shall protect our guests.'),
                   'alert': ('[shouting] やりをかまえよ！', 'Ready your spears!')},
    'dwarf_smith': {'greet': ('[gruff, friendly] おう！いい鉄があるぜ。みていきな。', 'Oi! I have good iron. Have a look.')},
    'dwarf_guard': {'greet': ('[stern] ここからさきは、ドワーフの王国だ。', 'Beyond here is the kingdom of the dwarves.'),
                    'alert': ('[shouting] もんをまもれ！', 'Hold the gate!')},
    'dwarf_king': {'greet': ('[deep, regal] よくぞまいった。……そなたの、うつわを、みせてもらおう。', 'You have come far. ...Let me see what you are made of.'),
                   'alert': ('[thunderous] わがたみに、てをだすか！', 'You raise your hand against my people!')},
    'vale_knight': {'greet': ('[haughty] ここは、おうのしろだ。みぶんを、わきまえろ。', 'This is the king\'s castle. Know your place.'),
                    'alert': ('[shouting] おうこくの、てきだ！うちとれ！', 'An enemy of the kingdom! Strike him down!')},
    'vale_noble': {'greet': ('[smug] ふん。かねは、もっているのだろうな？', 'Hmph. You do have money, I trust?')},
    'vale_king': {'greet': ('[arrogant, booming] ひざまずけ。おうの、まえであるぞ。', 'Kneel. You are before the king.'),
                  'alert': ('[furious, shouting] ぶれいもの！えいへい、こやつをきれ！', 'Insolence! Guards, cut this one down!')},
    'paladin': {'greet': ('[solemn] ひかりの、みちびきが、あらんことを。', 'May the light guide you.'),
                'alert': ('[righteous fury, shouting] やみのものよ、きえされ！', 'Thing of darkness, begone!')},
    'priestess': {'greet': ('[gentle, soft] おけがは、ありませんか？いのりましょう。', 'Are you hurt? Let us pray.')},
    'pontiff': {'greet': ('[old, slow, serene] まよえるこよ。ひかりは、すべてを、みている。', 'Lost child. The light sees all.'),
                'alert': ('[cold, commanding] さばきの、ときだ。', 'It is the hour of judgement.')},
    'elf_warden': {'greet': ('[cool, wary] もりを、きずつけるな。それだけだ。', 'Do not harm the forest. That is all.'),
                   'alert': ('[sharp, shouting] しんにゅうしゃだ！ゆみを、かまえろ！', 'Intruder! Ready your bows!')},
    'elf_mage': {'greet': ('[aloof, amused] ほう……おもしろい、まりょくだな。', 'Oh...? What interesting magic.'),
                 'alert': ('[cold] おろかな。ちりとなれ。', 'Fool. Be dust.')},
    'elf_lady': {'greet': ('[graceful, warm] ようこそ、とこしえのもりへ。', 'Welcome to the everlasting forest.')},
    'elf_emperor': {'greet': ('[ancient, calm, distant] せんねん、いきた。……おまえは、なにを、みせてくれる？', 'I have lived a thousand years. ...What will you show me?'),
                    'alert': ('[quiet menace] もりが、いかっている。', 'The forest is angry.')},
    'beast_warrior': {'greet': ('[loud, hearty] おう！つよそうだな！てあわせするか？', 'Oh! You look strong! Care for a bout?'),
                      'alert': ('[roaring] かかってこい！', 'Come at me!')},
    'beast_hunter': {'greet': ('[playful] ふふ、いいにおい。えものは、とれた？', 'Heh, you smell good. Catch anything?'),
                     'alert': ('[fierce, shouting] みつけた！ぜったいに、にがすな！', 'Found you! Do not let it get away!')},
    'beast_trader': {'greet': ('[sly, cheerful] へいへい、いらっしゃい！やすくしとくよ！', 'Hey hey, welcome! I will give you a good price!')},
    'beast_king': {'greet': ('[booming, laughing] がっはっは！よくきた！つよいやつは、だいかんげいだ！', 'Gahaha! Welcome! The strong are always welcome here!'),
                   'alert': ('[savage roar] おれさまに、きばをむくか！おもしろい！', 'You bare your fangs at me? Good!')},
    'orc_chief': {'charge': ('[roaring] ふみつぶせえ！', 'Trample them!'),
                  'frenzy': ('[screaming with rage] くらえ！すべて、くらいつくせ！', 'Devour! Devour it all!'),
                  'death': ('[dying, gasping] はらが……へった……', 'So... hungry...')},
}
EFFECTS = {  # name: (what it is, seconds)
    'quest_take': ('a sheet of paper torn off a wooden notice board, a pin dropping', 1.0),
    'quest_done': ('a small bag of coins dropped on a wooden counter, bright and satisfying', 1.2),
    'rank_up': ('a short triumphant fantasy fanfare jingle, bells and a bright chime, game level-up', 2.5),
    'war_drum': ('a huge tribal war drum struck three times, slow, deep, echoing across a valley', 3.0),
    'orc_grunt': ('a big beast-man snorts and growls, boar-like, short', 1.0),
    'shield_up': ('a heavy wooden shield slammed into the ground, a brace of iron', 0.8),
    'shield_block': ('a sword blow clanging off a heavy iron-bound wooden shield', 0.7),
    'shield_break': ('a shield guard smashed open by an axe, wood cracking, a pained grunt', 1.0),
    'hex_chant': ('a sinister tribal shaman chanting low, rattling bones, dark magic gathering', 1.5),
    'hex_strike': ('a burst of sickly green magic erupting from the ground, a sharp whoosh and crackle', 1.0),
    'hex_mend': ('a wet bubbling dark healing spell, a low hum rising', 1.2),
    'spell_chant': ('a bright magical charge-up, shimmering tones rising in pitch', 1.2),
    'spell_strike': ('a magic blast hitting the ground, a bright crack and a sparkling burst', 1.0),
    'chief_windup': ('a huge heavy iron weapon dragged back and raised, metal scraping, a deep menacing growl', 1.0),
    'chief_cleave': ('an enormous blade swung through the air in a wide arc, a heavy whoosh and an impact', 1.0),
    'chief_charge': ('a giant armoured beast charging, heavy thundering footsteps and a snarl', 1.2),
    'chief_dazed': ('a huge armoured warrior crashing into a wall and groaning, stunned', 1.5),
    'chief_roar': ('a monstrous warlord roaring in rage, a terrifying long boar-like bellow that echoes', 2.5),
}

# 1.3.0: what soldiers shout in a battle of the war, and what those driven from a fallen place say on the road.
for _who, _line in {
    'guard': ('[shouting, brave] ひるむな！まえへ！', 'Do not falter! Forward!'),
    'hobgoblin': ('[fierce shout] もりの ために！たたかえ！', 'For the forest! Fight!'),
    'dwarf_guard': ('[gruff roar] おのを かまえろ！おしかえせ！', 'Axes up! Push them back!'),
    'vale_knight': ('[proud, shouting] おうの なに かけて！とつげき！', "In the king's name! Charge!"),
    'paladin': ('[zealous shout] ひかりは われらと ともに！', 'The light is with us!'),
    'elf_warden': ('[cold, sharp] ゆみを ひけ。ひとりも とおすな。', 'Draw your bows. Let none pass.'),
    'beast_warrior': ('[roaring] ちからを みせろ！かみくだけ！', 'Show your strength! Tear them apart!'),
}.items():
    LINES[_who]['war'] = _line
for _who, _line in {
    'merchant': ('[weary, shaken] なにもかも うしなった…たべものを わけて くれないか。', 'I have lost everything... could you spare some food?'),
    'goblin': ('[frightened, small voice] こわかった…いえが もえちゃった…', 'It was so scary... our house burned down...'),
    'dwarf_smith': ('[bitter, gruff] わしの かじばが…やつらに とられた。', 'My forge... they took it.'),
    'vale_noble': ('[shaken, proud] この わたしが、あるいて にげる とは…', 'That I should have to flee on foot...'),
    'priestess': ('[gentle, sad] どうか、この ひとたちに パンを。', 'Please, bread for these people.'),
    'elf_lady': ('[quiet grief] もりが…もえて いました。', 'The forest... it was burning.'),
    'beast_trader': ('[tired, flat] いくさに まけた。それだけだ。はらが へった。', 'We lost. That is all. I am hungry.'),
}.items():
    LINES[_who]['flee'] = _line
EFFECTS.update({
    'war_horn': ('a deep war horn blown twice across a valley, long, ominous, echoing', 3.5),
    'siege_cheer': ('a crowd of soldiers cheering in victory on a castle wall, swords beaten on shields', 3.0),
    'siege_fall': ('a great wooden castle gate crashing down, one heavy bell toll, distant shouting', 3.5),
})

# ---- the wild creatures of 1.8.0 (WildEntity.Kind). Six of them have words; all have an idle, hurt, death and skill sound. ----
VOICES.update({
    'wild_deathguard': 'pNInz6obpgDQGcFmaJgB',       # Adam: dominant
    'wild_hollow_magus': 'pqHfZKP75CvOlQylNhV4',     # Bill: old, wise
    'wild_gloom_maw': 'N2lVS1w4EtoT3dr4eOWO',        # Callum: husky
    'wild_mask_widow': 'pFZP5JQG7iQjIQuC4Bku',       # Lily: velvety
    'wild_sorrow_colossus': 'nPczCjzI2devNBz1zQrb',  # Brian: deep
    'wild_stitched_brute': 'CwhRBWXzGAHq8TQ4Fs17',   # Roger: resonant
})
LINES.update({
    'wild_deathguard': {'alert': ('[low guttural growl] いのちを… よこせ。', 'Your life... give it to me.'),
                        'skill': ('[roaring] したがえ！', 'Obey!'),
                        'death': ('[fading, weary] やっと… ねむれる…', 'At last... I can sleep...')},
    'wild_hollow_magus': {'alert': ('[cold, amused] ほう… いきものか。めずらしい。', 'Oh... a living thing. How rare.'),
                          'skill': ('[commanding] やみに、のまれよ。', 'Be swallowed by the dark.'),
                          'death': ('[disbelieving] ばかな… わたしの えいえんが…', 'Impossible... my eternity...')},
    'wild_gloom_maw': {'alert': ('[creepy childish giggle] ねえ… あそぼう？ あそぼうよ。', 'Hey... play with me? Let us play.'),
                       'skill': ('[sing-song, gleeful] いただきまーす。', 'Time to eat.'),
                       'death': ('[whimpering] いたい… いたいよ…', 'It hurts... it hurts...')},
    'wild_mask_widow': {'alert': ('[whispering sweetly] きれいな かおね。わたしに、ちょうだい。', 'What a pretty face. Give it to me.'),
                        'skill': ('[soft laugh] うごかないで。すぐ すむわ。', 'Hold still. It will be over soon.'),
                        'death': ('[shrieking] わたしの かおが！', 'My face!')},
    'wild_sorrow_colossus': {'alert': ('[sobbing, very deep and slow] かなしい… かなしい…', 'So sad... so sad...'),
                             'skill': ('[wailing] みんな… ないて。', 'Everyone... weep.'),
                             'death': ('[long relieved sigh] ああ… しずかだ…', 'Ah... it is quiet...')},
    'wild_stitched_brute': {'alert': ('[slow, dull, heavy] おまえ… こわす。', 'You... break.'),
                            'skill': ('[bellowing] つぶれろ！', 'Be crushed!'),
                            'death': ('[confused, fading] あれ… ばらばらだ…', 'Huh... I am in pieces...')},
})
WILD = {  # kind: (idle, hurt, death, skill)
    'wisp': ('a small ghostly whisper and a soft crackle of spirit flame', 'a short thin ghostly shriek', 'a small flame snuffed out with a fading ghostly sigh', 'a quick fizzing magic bolt of cold fire being thrown'),
    'bone_hound': ('a dry rattling growl of a skeletal dog, bones clicking', 'a hollow bony yelp', 'a skeletal dog collapsing into a clattering heap of bones', 'an eerie hollow wolf howl echoing as if from inside a skull'),
    'thornling': ('a small plant creature rustling its leaves and chittering', 'a squeaky plant creature squeal with leaves tearing', 'a plant creature wilting with a wet crunch and falling leaves', 'a sharp spit of thorns, several quick woody darts'),
    'hex_crow': ('a harsh crow caw with an unnatural echoing second voice', 'a startled distorted crow squawk', 'a crow shrieking and a burst of feathers', 'three ominous echoing caws, a dark magic hum beneath'),
    'gloom_maw': ('wet gurgling breathing and lips smacking of a small fat monster', 'a wet squelching monster squeal', 'a fat blob monster bursting with a wet pop and deflating', 'a long wet tongue lashing out like a whip with a slurp'),
    'deathguard': ('heavy armour creaking and a deep hollow undead breath', 'a heavy blow clanging on thick plate armour with a low undead grunt', 'a huge suit of armour collapsing to the ground in pieces, a last hollow groan', 'a massive iron shield slammed into the ground with a deep boom'),
    'hollow_magus': ('bones softly clattering and a cold magical hum', 'dry bones cracking with a hiss of escaping magic', 'a skeleton crumbling to dust with a fading magical whine', 'dark magic charging up and firing with a deep whoosh'),
    'stitched_brute': ('slow heavy wet breathing of a huge lumbering creature', 'a dull thud on dead flesh with a low moan', 'a huge body tearing apart at its seams and thudding down in pieces', 'two giant fists slamming the ground with an earth-shaking thud'),
    'crawler': ('many insect legs skittering quickly over stone with a low chitter', 'a giant insect hissing screech', 'a giant centipede shrieking and curling up with shell cracking', 'a giant insect bursting out of the earth with a shower of soil'),
    'gazer': ('a low wet pulsing hum and a slimy blink of a huge eye', 'a wet squelch and a warbling alien cry', 'a huge eyeball bursting wetly with a descending alien wail', 'an eerie rising magical beam charging and firing with a piercing hum'),
    'mask_widow': ('a giant spider tapping its legs softly and a faint womanly hum', 'a sharp hiss and porcelain being chipped', 'a giant spider screeching and a porcelain mask shattering', 'sticky spider silk shot out with a wet whip crack'),
    'mire_lantern': ('a deep swampy croaking gurgle and bubbling water', 'a deep wet bellow of a swamp beast', 'a big swamp beast groaning and sinking into mud with bubbles', 'huge jaws snapping shut with a wet crunch'),
    'soul_stag': ('a ghostly stag snorting with an echoing spectral shimmer', 'a ghostly animal cry echoing', 'a spectral beast dissolving with a long fading ethereal cry', 'ghostly hooves charging at speed with a rising spectral wail'),
    'sorrow_colossus': ('a giant weeping with slow deep distant sobs', 'a deep stone-like groan of a giant in pain', 'a stone giant falling slowly to its knees and crashing down, a last deep sigh', 'a giant hand slamming down with a thunderous crash and falling rubble'),
    'rime_drake': ('a dragon breathing slowly with a low rumbling growl and crackling frost', 'a pained dragon roar', 'a dragon giving a long dying roar and crashing down with shattering ice', 'a dragon breathing a roaring blast of freezing wind and ice shards'),
    'dune_devourer': ('deep rumbling of something enormous moving under sand', 'a colossal worm bellowing, deep and wet', 'a giant worm giving a long deep death bellow and thudding into sand', 'a giant worm erupting out of the sand with a roar and a rain of grit'),
    'storm_roc': ('a giant bird of prey screeching far above with distant thunder', 'a giant bird shrieking in pain', 'a giant bird falling with a last screech and a thunderclap', 'a sharp lightning strike crack with a giant eagle scream'),
}
SECONDS = (2.0, 0.8, 2.2, 1.8)
for _kind, _prompts in WILD.items():
    for _moment, _prompt, _secs in zip(('idle', 'hurt', 'death', 'skill'), _prompts, SECONDS):
        EFFECTS['wild_%s_%s' % (_kind, _moment)] = (_prompt, _secs)

def post(url, body):
    req = urllib.request.Request(url, data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=180) as r:
        return r.read()

def to_ogg(mp3, path):
    """Minecraft wants Ogg Vorbis, and one channel so the sound comes from where the speaker stands."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.mp3') as f:
        f.write(mp3); f.flush()
        subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', f.name, '-af',
                        'silenceremove=start_periods=1:start_threshold=-45dB,loudnorm=I=-16:TP=-1.5', '-ac', '1', '-ar', '44100',
                        '-c:a', 'libvorbis', '-q:a', '4', path], check=True)

def heard(path):
    """What ElevenLabs' speech-to-text makes of a finished line."""
    boundary = 'xxLINExx'
    data = open(path, 'rb').read()
    body = b''.join([('--%s\r\nContent-Disposition: form-data; name="model_id"\r\n\r\nscribe_v1\r\n' % boundary).encode(),
                     ('--%s\r\nContent-Disposition: form-data; name="language_code"\r\n\r\nja\r\n' % boundary).encode(),
                     ('--%s\r\nContent-Disposition: form-data; name="file"; filename="a.ogg"\r\nContent-Type: audio/ogg\r\n\r\n' % boundary).encode(),
                     data, ('\r\n--%s--\r\n' % boundary).encode()])
    req = urllib.request.Request('https://api.elevenlabs.io/v1/speech-to-text', data=body, headers={'Content-Type': 'multipart/form-data; boundary=' + boundary})
    with urllib.request.urlopen(req, timeout=180) as r:
        return json.load(r).get('text', '')

# 1.4.0: the legends (see Legends.java). Each greets, gives warning, and speaks when it grants its boon; the two who duel also speak when they win.
VOICES.update({
    'sword_saint': 'Xb7hH8MSUJpSbSDYk0k2',   # Alice: clear, composed
    'hero': 'bIHbv24MWmeRgasZH58o',          # Will: young optimist
    'sage': 'XrExE9yKIg1WjnnlVkGX',          # Matilda: warm
    'master_smith': 'JBFqnCBsd6RMkjVDRZzb',  # George: warm, rough
    'sovereign': 'nPczCjzI2devNBz1zQrb',     # Brian: deep, resonant
    'orc_lord': 'pNInz6obpgDQGcFmaJgB',      # Adam: dominant
})
LINES.update({
    'sword_saint': {'greet': ('[calm, quiet] たびの ものか。みちは ながい。あせるな。', 'A traveller? The road is long. Do not hurry.'),
                    'alert': ('[calm, focused] かまえなさい。いちど だけ みせる。', 'Take your stance. I will show you once.'),
                    'boon': ('[warm, pleased] みごと。その いちげき、わすれるな。', 'Well struck. Do not forget that blow.'),
                    'win': ('[gentle] まだ はやい。うでを みがいて、また おいで。', 'Not yet. Hone your arm and come again.')},
    'hero': {'greet': ('[bright, friendly] やあ。この みちは ぼくが まもる。あんしんして。', 'Hello. I keep this road safe. Rest easy.'),
             'alert': ('[shouting, brave] ひかりよ、ぼくに ちからを！', 'Light, lend me your strength!'),
             'boon': ('[warm] きみは つよい。いっしょに たたかえて よかった。', 'You are strong. I am glad we fought together.')},
    'sage': {'greet': ('[old woman, kindly] おや、おきゃくさんかい。おちゃでも のんで おいき。', 'Oh, a visitor? Stay and have some tea.'),
             'alert': ('[old woman, stern] もりを あらす ものは、ゆるさないよ。', 'I do not forgive those who harm the forest.'),
             'boon': ('[old woman, kindly] よく もって きたね。ちえを ひとつ、さずけよう。', 'You brought them. Let me give you a piece of wisdom.')},
    'master_smith': {'greet': ('[gruff, loud] なんだ、ひやかしか。うでの ある やつにしか うたんぞ。', 'What, just looking? I forge only for those with skill.'),
                     'alert': ('[angry shout] おれの かじばで あばれるな！', 'No brawling in my forge!'),
                     'boon': ('[proud] できたぞ。おれの さいこう けっさくだ。だいじに つかえ。', 'It is done. My finest work. Use it well.')},
    'sovereign': {'greet': ('[low, amused] ほう。われの まえに たつか。おもしろい。', 'Oh? You stand before me. Interesting.'),
                  'alert': ('[cold, menacing] ひれふせ。われの まえだ。', 'Bow down. You are before me.'),
                  'boon': ('[dark laughter] ふははは。きに いった。ちからを くれて やろう。', 'Hahaha. You please me. I shall grant you power.'),
                  'win': ('[bored, cold] つまらん。でなおして こい。', 'Dull. Come back when you are more.')},
    'orc_lord': {'alert': ('[monstrous roar] くわせろ！すべて、くわせろ！', 'Feed me! Feed me everything!'),
                 'death': ('[dying, fading] まだ……たりない……', 'Still... not enough...')},
})
EFFECTS.update({
    'saint_flash': ('a katana drawn in a single lightning-fast cut, a sharp steel ring and a rush of wind', 1.0),
    'saint_parry': ('a sword blow turned aside by a blade, one clean bright clang', 0.6),
    'hero_radiance': ('a burst of holy light, a bright choir-like chime swelling and bursting, heroic', 1.8),
    'sovereign_orb': ('dark magic gathering with a low ominous hum, then a heavy imploding burst', 1.8),
    'sovereign_blink': ('a short dark teleport, a sucking whoosh and a soft thump', 0.7),
    'legend_boon': ('a gentle magical blessing bestowed, soft rising chimes and a warm shimmer', 2.2),
    # The Labyrinth (1.6.0).
    'labyrinth_descend': ('stepping through a magic portal down into a deep stone dungeon: a low whoosh falling in pitch, then a heavy stone echo', 2.0),
    'labyrinth_return': ('a warm magical teleport upward into daylight: a bright rising shimmer and a soft chime', 1.8),
    'labyrinth_cleared': ('a great stone seal grinding open in a vast hall, followed by a deep triumphant gong', 3.0),
})

# 1.7.0: the villains of the Labyrinth's halls (VillainEntity.Who). Each says seven things: on seeing a challenger (enter), with each of
# its three moves (m1 to m3, in the order of its moves in Who), at half health (half), when a challenger falls (win), and dying (death).
# Our own people and our own lines, none a quotation. Move names are in kana, which the voice reads reliably.
VOICES.update({
    'villain_mirror': 'cjVigY5qzO86Huf0OWal',      # Eric: smooth
    'villain_warlord': 'nPczCjzI2devNBz1zQrb',     # Brian: deep, resonant
    'villain_tyrant': 'SOYHLrjzK2X1ezoPC6cr',      # Harry: fierce
    'villain_falcon': 'bIHbv24MWmeRgasZH58o',      # Will: young
    'villain_puppeteer': 'N2lVS1w4EtoT3dr4eOWO',   # Callum: husky
    'villain_chimera': 'CwhRBWXzGAHq8TQ4Fs17',     # Roger: resonant
    'villain_count': 'IKne3meq5aSn9XLyUdCD',       # Charlie: deep, confident
    'villain_marshal': 'pFZP5JQG7iQjIQuC4Bku',     # Lily: velvety
    'villain_emperor': 'TX3LPaxmHKxFdv7VOQHJ',     # Liam
    'villain_admiral': 'pNInz6obpgDQGcFmaJgB',     # Adam: dominant
    'villain_progenitor': 'JBFqnCBsd6RMkjVDRZzb',  # George
    'villain_prophet': 'onwK4e9ZLuTAKqWW03F9',     # Daniel: steady
})
LINES.update({
    'villain_mirror': {'enter': ('[calm, amused] ようこそ。きみが みている ものは、ほんとうに わたしかな？', 'Welcome. Is what you see truly me?'),
                       'm1': ('[soft, mocking] かがみよ、うつせ。ミラージュ。', 'Mirror, reflect. Mirage.'),
                       'm2': ('[whispering close] うしろだよ。', 'Behind you.'),
                       'm3': ('[sharp] きれ。げっこう。', 'Cut. Moonlight.'),
                       'ult': ('[low, triumphant] せかいよ、われろ。きょうめん ほうかい。', 'World, shatter. Mirror collapse.'),
                       'half': ('[low, pleased] ほう……ここまで くるとは。すこし、ほんきを だそう。', 'Oh... to come this far. Let me be a little serious.'),
                       'win': ('[gentle, cruel] さいしょから、きみは わたしの てのひらの うえだ。', 'From the start you were in the palm of my hand.'),
                       'death': ('[dying, quiet laugh] ふふ……これも……まぼろし、だと いいが……', 'Heh... I only wish this too were an illusion...')},
    'villain_warlord': {'enter': ('[deep, eager] やっと きたか。おどれ、わかぞう。おれを たのしませろ。', 'At last. Dance, youngster. Entertain me.'),
                        'm1': ('[roaring] そらよ、おちろ！てんがい りゅうせい！', 'Sky, fall! Heaven-lid meteors!'),
                        'm2': ('[shouting] もえつきろ！ごうか！', 'Burn to nothing! Hellfire!'),
                        'm3': ('[deep, commanding] ひざを つけ。いますぐだ。', 'On your knees. Now.'),
                       'ult': ('[roaring] これが おれの ぜんりょくだ！そうせい らっか！', 'This is my full strength! Twin stars, fall!'),
                        'half': ('[laughing loudly] ははははは！いいぞ！ちが さわぐ！', 'Hahahaha! Good! My blood stirs!'),
                        'win': ('[disappointed] その ていどか。つまらん。', 'Is that all? How dull.'),
                        'death': ('[dying, content] みごとだ……これが……たたかい、か……', 'Well done... so this... is a battle...')},
    'villain_tyrant': {'enter': ('[arrogant, sneering] ずが たかいぞ、こぞう。だれの まえだと おもっている。', 'Your head is too high, brat. Whom do you think you stand before?'),
                       'm1': ('[cruel, relishing] きざめ。あみめ。', 'Carve. Lattice.'),
                       'm2': ('[sharp shout] まっぷたつだ！', 'In two!'),
                       'm3': ('[shouting] やきつくせ。ほむらの や！', 'Scorch it all. Arrow of flame!'),
                       'ult': ('[cruel, slow] ひらけ。せんじんの おり。', 'Open. Cage of a thousand blades.'),
                       'half': ('[wild laughter] くははは！いたい、いたいぞ！もっとだ！', 'Kahaha! It hurts, it hurts! More!'),
                       'win': ('[mocking] よわい。よわすぎる。あくびが でる。', 'Weak. Far too weak. I yawn.'),
                       'death': ('[dying, grinning] くく……わるく……ない……', 'Heh heh... not... bad...')},
    'villain_falcon': {'enter': ('[serene, cold] きみも、わたしの ゆめの いしずえに なって くれるのか。', 'Will you too become a foundation stone of my dream?'),
                       'm1': ('[quiet] おそい。', 'Too slow.'),
                       'm2': ('[clear shout] はくよくの いっせん！', 'White-wing flash!'),
                       'm3': ('[solemn] ささげよ。しょくの とき。', 'Offer it up. The hour of eclipse.'),
                       'ult': ('[solemn, cold] ひかりよ、きえろ。かいき にっしょく。', 'Light, be gone. Total eclipse.'),
                       'half': ('[cold, steady] ゆめの ためなら、わたしは なんでも すてる。', 'For my dream I will cast away anything.'),
                       'win': ('[soft, distant] ありがとう。きみの ことは、わすれないよ。', 'Thank you. I will not forget you.'),
                       'death': ('[dying, wistful] ゆめが……とおい……', 'My dream... is far away...')},
    'villain_puppeteer': {'enter': ('[gleeful, laughing] フフフフ！あたらしい おもちゃが きたぜ！', 'Fufufufu! A new toy has arrived!'),
                          'm1': ('[shouting, gleeful] からめとれ！いとの おり！', 'Entangle them! Cage of strings!'),
                          'm2': ('[taunting] こっちへ こい！あやつり いと！', 'Come here! Puppet strings!'),
                          'm3': ('[shouting] つらぬけ！たまいと！', 'Pierce! Bullet strings!'),
                       'ult': ('[gleeful, shouting] にげばは ねえぞ！いとの かんごく！', 'Nowhere to run! Prison of threads!'),
                          'half': ('[angry, snarling] この おれに きずを……！ゆるさねえ！', 'You wounded me...! Unforgivable!'),
                          'win': ('[laughing] フフフ！よわい やつは、しにかたも えらべねえ！', 'Fufufu! The weak cannot even choose how they die!'),
                          'death': ('[dying, bitter laugh] フフ……いとが……きれた、か……', 'Fufu... the strings... have snapped...')},
    'villain_chimera': {'enter': ('[cold, curious] にんげん。おまえは、えさか。それとも、てきか。', 'Human. Are you food? Or an enemy?'),
                        'm1': ('[flat, sudden] みえて いない のか。', 'Can you not see me?'),
                        'm2': ('[commanding] さがれ。', 'Back.'),
                        'm3': ('[shouting] うけて みろ。おうの ひかり！', 'Try to take it. The king\'s light!'),
                       'ult': ('[cold, eager] おうの かりだ。にげて みろ。', 'The king hunts. Try to run.'),
                        'half': ('[surprised, intrigued] おもしろい。なを きこう、にんげん。', 'Interesting. Tell me your name, human.'),
                        'win': ('[flat] やはり、くいもの だったか。', 'So you were food after all.'),
                        'death': ('[dying, calm] そうか……これが……まける、と いう ことか……', 'I see... so this... is what it is to lose...')},
    'villain_count': {'enter': ('[haughty, theatrical] ほう、むかって くるのか。にげずに、この わたしに。', 'Oh? You approach me? Instead of running away?'),
                      'm1': ('[shouting, triumphant] せかいよ、いきを とめろ！', 'World, hold your breath!'),
                      'm2': ('[shouting fast] おそい、おそい、おそい！', 'Slow, slow, slow!'),
                      'm3': ('[hungry, relishing] その いのち、のみほして やろう！', 'I shall drink that life of yours dry!'),
                       'ult': ('[shouting, exultant] ときは わたしの ものだ！えいえんの いっしゅん！', 'Time is mine! The eternal instant!'),
                      'half': ('[furious, shouting] きさま……！この わたしの かおに……！', 'You...! My face...!'),
                      'win': ('[laughing loudly] ふははは！さいこうに いい きぶんだ！', 'Fuhahaha! I have never felt better!'),
                      'death': ('[dying, disbelieving] ば、ばかな……この わたしが……！', 'I-impossible... I, of all people...!')},
    'villain_marshal': {'enter': ('[woman, cold, amused] あらあら。こおりに なりに きたの？かわいい こね。', 'Oh my. Have you come to become ice? What a sweet child.'),
                        'm1': ('[woman, commanding shout] こおりつけ！ひょうけつじん！', 'Freeze over! Ice field!'),
                        'm2': ('[woman, shouting] ふりそそげ。つらら の あめ！', 'Pour down. Rain of icicles!'),
                        'm3': ('[woman, sharp] きりさけ。', 'Cut them apart.'),
                       'ult': ('[woman, cold, commanding] すべて、とまりなさい。とうけつ せかい。', 'Everything, be still. Frozen world.'),
                        'half': ('[woman, delighted] ふふ。いたいわ。ぞくぞく する。', 'Fufu. That hurts. It thrills me.'),
                        'win': ('[woman, cold] よわい ものは、しぬ。それだけよ。', 'The weak die. That is all.'),
                        'death': ('[woman, dying, soft] つめたい……のは……わたし、ね……', 'The cold one... is me... isn\'t it...')},
    'villain_emperor': {'enter': ('[polite, sinister] おや おや。むしけらが まよいこんだ ようですね。', 'My, my. It seems an insect has wandered in.'),
                        'm1': ('[polite, cold] きえて ください。ほろびの ひかり。', 'Please vanish. Light of ruin.'),
                        'm2': ('[amused] よけられますか？ほっほっほ。', 'Can you dodge these? Ho ho ho.'),
                        'm3': ('[shouting] ほしごと、ふきとびなさい！', 'Be blown away, star and all!'),
                       'ult': ('[furious, shouting] この ほしごと、きえなさい！はめつの たいよう！', 'Vanish, with this whole star! Sun of ruin!'),
                        'half': ('[furious, screaming] よくも……よくも この わたしに、きずを！', 'How dare you... how dare you wound me!'),
                        'win': ('[polite, pleased] ほっほっほ。きれいな はなび でしたよ。', 'Ho ho ho. What lovely fireworks that was.'),
                        'death': ('[dying, enraged] この……わたしが……むしけら、ごときに……！', 'I... to the likes of... an insect...!')},
    'villain_admiral': {'enter': ('[booming laugh] ゼハハハ！よく きたな！ゆめを みる やつは すきだぜ！', 'Zehahaha! Good of you to come! I like a dreamer!'),
                        'm1': ('[roaring] やみに のまれろ！くろうず！', 'Be swallowed by the dark! Black vortex!'),
                        'm2': ('[roaring] ゆれろ！だいち！', 'Shake! O earth!'),
                        'm3': ('[greedy] ぜんぶ よこせ！', 'Give me all of it!'),
                       'ult': ('[roaring, laughing] ぜんぶ のみこんで やる！しんえんの うず！', 'I will swallow it all! Vortex of the abyss!'),
                        'half': ('[pained, yelling] いてえ！いてえじゃねえか、ちくしょう！', 'That hurts! That hurts, damn it!'),
                        'win': ('[booming laugh] ゼハハハ！うんが なかったな！', 'Zehahaha! You were out of luck!'),
                        'death': ('[dying, laughing weakly] ゼハハ……おれの じだいは、これから だったのに……', 'Zeha, ha... my age... was only beginning...')},
    'villain_progenitor': {'enter': ('[cold, quiet contempt] めざわりだ。わたしの よるを、けがすな。', 'You offend my eyes. Do not soil my night.'),
                           'm1': ('[cold] さけ。いばらの むち。', 'Tear. Whip of thorns.'),
                           'm2': ('[whispering] そこに いたのか。', 'So that is where you were.'),
                           'm3': ('[commanding] ちを ささげろ。', 'Offer up your blood.'),
                       'ult': ('[cold fury] ひざまずけ。せんぼんの いばら。', 'Kneel. A thousand thorns.'),
                           'half': ('[seething] しつこい。じつに しつこい。はきけが する。', 'Persistent. Truly persistent. You sicken me.'),
                           'win': ('[cold] わたしは まちがえない。すべて、わたしが ただしい。', 'I do not err. In all things, I am right.'),
                           'death': ('[dying, desperate] いやだ……わたしは……えいえんに……', 'No... I was... to be eternal...')},
    'villain_prophet': {'enter': ('[solemn, flat] くるしみを わかちあえ。それが、へいわへの みちだ。', 'Share in suffering. That is the road to peace.'),
                        'm1': ('[solemn shout] はじけ。てんの はどう。', 'Repel. Heaven\'s wave.'),
                        'm2': ('[solemn shout] こい。ばんしょうの ひきて。', 'Come. The pull of all things.'),
                        'm3': ('[solemn] なけ。かみの あめ。', 'Weep. Rain of a god.'),
                       'ult': ('[solemn, rising] かみの さばきを うけよ。てんち ほうかい。', 'Receive a god\'s judgement. Heaven and earth undone.'),
                        'half': ('[calm, heavy] おまえにも、まもる ものが あるのか。', 'So you too have something to protect.'),
                        'win': ('[solemn] これで、おまえも わかった だろう。', 'Now you too understand.'),
                        'death': ('[dying, at peace] おまえを……しんじて、みよう……', 'I will try... believing in you...')},
})

# The villains' great skills: one sound each.
EFFECTS.update({
    'ult_mirror': ('a huge pane of glass cracking slowly then shattering into a thousand ringing shards, eerie reversed reverb', 3.0),
    'ult_warlord': ('two enormous meteors screaming down from the sky one after the other, deep rumbling roar, fiery whoosh', 3.5),
    'ult_tyrant': ('a dark shrine bell tolls once, then a storm of countless sword slashes cutting the air, sinister', 3.5),
    'ult_falcon': ('an ominous choir swell as the sun goes dark, deep sub bass drone, a distant scream of wind', 3.5),
    'ult_puppeteer': ('hundreds of taut steel wires whipping out and pulling tight, metallic zings and a rising creak', 3.0),
    'ult_chimera': ('an insect king shrieks, then rapid whooshing dashes and heavy claw impacts', 2.5),
    'ult_count': ('a great clock ticking loudly then stopping dead, a deep reversed whoosh and total muffled silence', 3.0),
    'ult_marshal': ('a howling blizzard freezing everything solid, ice cracking and crystallising fast, cold wind', 3.5),
    'ult_emperor': ('a gigantic ball of energy charging with a rising electric whine, then a planet-shaking boom', 3.5),
    'ult_admiral': ('a monstrous whirlpool of darkness sucking everything in, deep gurgling roar, then the earth cracking open', 3.5),
    'ult_progenitor': ('dozens of barbed whips lashing outward at once, wet fleshy cracks, a low demonic growl', 3.0),
    'ult_prophet': ('a colossal shockwave blast, a breath of silence, then gravity crushing everything inward with a deep boom', 3.5),
})

def main():
    force = '--force' in sys.argv
    only = [a for a in sys.argv[1:] if not a.startswith('-')]
    table = {}
    for who, lines in LINES.items():
        for moment, (text, meaning) in lines.items():
            name = 'voice/%s/%s' % (who, moment)
            path = OUT + 'sounds/' + name + '.ogg'
            if force or name in only or not os.path.exists(path):
                print('voice', name, flush=True)
                to_ogg(post('https://api.elevenlabs.io/v1/text-to-speech/%s?output_format=mp3_44100_128' % VOICES[who],
                            {'text': text, 'model_id': MODEL, 'language_code': 'ja', 'voice_settings': {'stability': 0.0}}), path)
            if '--check' in sys.argv and (not only or name in only):
                print('%-28s meant: %s\n%-28s heard: %s' % (name, text, '', heard(path)), flush=True)
            # One subtitle per speaker, whatever the moment.
            table[name.replace('/', '.')] = {'subtitle': 'subtitles.living_world.voice.' + who, 'sounds': ['living_world:' + name]}
    for effect, (prompt, seconds) in EFFECTS.items():
        name = 'sfx/' + effect
        path = OUT + 'sounds/' + name + '.ogg'
        if force or name in only or not os.path.exists(path):
            print('effect', name, flush=True)
            to_ogg(post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': seconds, 'prompt_influence': 0.5}), path)
        table[name.replace('/', '.')] = {'subtitle': 'subtitles.living_world.' + name.replace('/', '.'), 'sounds': ['living_world:' + name]}
    with open(OUT + 'sounds.json', 'w') as f:
        json.dump(table, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print(len(table), 'sounds')

if __name__ == '__main__':
    main()
