#!/usr/bin/env python3
"""Has ElevenLabs make the mod's sounds (the pets' voices, the gacha, the Psychos' cackle and
giggles) and writes sounds.json. Run from psycho-tokens-mod/: python3 tools/make_sounds.py
(needs ffmpeg). A sound that is already there is left alone; name one to have it made again.
The key for api.elevenlabs.io is saved on this project's cloud environment and added by the network."""
import json, os, subprocess, sys, tempfile, urllib.request
from concurrent.futures import ThreadPoolExecutor

OUT = 'src/main/resources/assets/psychotokens/'
CUTE = 'A tiny cute cartoon creature, like a small animal mascot in a Japanese anime game: '
SOUNDS = {  # event: [(file, seconds, what to make)]
    # the pets: six voices, each happy and worried
    'pet.squeak.happy': [('pet_squeak_happy1', 1, CUTE + 'one short happy high squeak, like a delighted hamster'), ('pet_squeak_happy2', 1, CUTE + 'two quick happy squeaks, rising, joyful')],
    'pet.squeak.alert': [('pet_squeak_alert1', 1, CUTE + 'a short startled worried squeak, a warning')],
    'pet.chirp.happy': [('pet_chirp_happy1', 1, CUTE + 'a short bright happy chirp-chirp like a baby bird'), ('pet_chirp_happy2', 1, CUTE + 'one cheerful trilling tweet')],
    'pet.chirp.alert': [('pet_chirp_alert1', 1, CUTE + 'a short sharp alarmed chirp, repeated twice quickly, a warning')],
    'pet.mew.happy': [('pet_mew_happy1', 1, CUTE + 'a tiny sweet kitten mew, happy, soft'), ('pet_mew_happy2', 2, CUTE + 'a little kitten trill and a short purr')],
    'pet.mew.alert': [('pet_mew_alert1', 1, CUTE + 'a worried little kitten mew, urgent, a warning')],
    'pet.bubble.happy': [('pet_bubble_happy1', 1, CUTE + 'a happy bubbly blub-blub sound, like a cheerful bubble popping twice'), ('pet_bubble_happy2', 1, CUTE + 'a soft wobbly jelly boing with a tiny giggle')],
    'pet.bubble.alert': [('pet_bubble_alert1', 1, CUTE + 'a quick nervous burble of bubbles, rising in pitch, a warning')],
    'pet.chime.happy': [('pet_chime_happy1', 1, 'A tiny magical creature voice made of small glass bells: three quick bright happy tinkling notes going up'), ('pet_chime_happy2', 1, 'A soft sparkly magical twinkle, like a tiny fairy laughing in bell tones')],
    'pet.chime.alert': [('pet_chime_alert1', 1, 'Small glass bells ringing two quick urgent notes, a gentle magical warning')],
    'pet.yip.happy': [('pet_yip_happy1', 1, CUTE + 'one small happy puppy yip'), ('pet_yip_happy2', 1, CUTE + 'two excited tiny puppy yips and a pant')],
    'pet.yip.alert': [('pet_yip_alert1', 1, CUTE + 'a small puppy giving two short warning barks, high pitched, worried')],
    'pet.pickup': [('pet_pickup1', 1, 'A soft cute cartoon pop, like a small item being scooped into a pouch, one short pluck'), ('pet_pickup2', 1, 'A tiny cartoon gulp-pop sound, short and soft')],
    'pet.summon': [('pet_summon1', 1, 'A short sparkly magical poof with a rising twinkle, cute cartoon, a small creature appearing')],
    'pet.storage': [('pet_storage1', 1, 'A soft cloth pouch being opened with a tiny zip and a gentle sparkle, short, cute')],
    # the gacha screen
    'gacha.open': [('gacha_open1', 2, 'A bright cheerful arcade jingle for opening a capsule toy machine: a short rising sparkle of chimes, cute Japanese game menu sound')],
    'gacha.click': [('gacha_click1', 1, 'A soft satisfying cute user-interface button click with a tiny chime, video game menu')],
    'gacha.shake': [('gacha_shake1', 2, 'A plastic toy capsule rattling and shaking with something inside, getting faster, like a capsule toy machine about to open')],
    'gacha.common': [('gacha_common1', 1, 'A capsule toy popping open with a soft pop and a small pleasant chime, cute video game reward')],
    'gacha.rare': [('gacha_rare1', 2, 'A capsule popping open followed by a bright sparkling rising chime arpeggio, an exciting video game reward for a rare prize')],
    'gacha.epic': [('gacha_epic1', 2, 'A capsule bursting open with a shimmering magical whoosh and a triumphant short fanfare of bells and strings, a video game reward for an epic prize')],
    'gacha.legendary': [('gacha_legendary1', 3, 'A dramatic golden burst of light sound, a rising choir and a grand triumphant orchestral fanfare with sparkling chimes, a video game jackpot for a legendary prize')],
    'gacha.card': [('gacha_card1', 1, 'A light quick card flip whoosh with a soft sparkle, video game user interface')],
    # the Psychos (invasions, the Death Note, the portal)
    'psycho.cackle': [('psycho_cackle1', 3, 'A big deep mischievous cartoon monster cackle echoing as a magic portal opens with a whoosh, playful and spooky, not scary, anime villain mascot'),
                      ('psycho_cackle2', 3, 'A low gleeful cartoon gremlin laugh, heh heh heh, echoing, with a deep magical hum, playful and spooky')],
    'psycho.giggle': [('psycho_giggle1', 1, 'A tiny high-pitched mischievous cartoon gremlin giggle, hee hee, cute and cheeky'),
                      ('psycho_giggle2', 1, 'A tiny squeaky cartoon imp snicker, quick and playful'),
                      ('psycho_giggle3', 1, 'A small cute cartoon creature babbling happily in gibberish for a moment, high pitched, cheeky'),
                      ('psycho_giggle4', 1, 'A tiny cartoon imp going "nyeh heh heh", high and squeaky, mischievous')],
}


def make(job):
    name, seconds, prompt = job
    path = OUT + 'sounds/%s.ogg' % name
    if os.path.exists(path) and name not in sys.argv:
        return
    body = json.dumps({'text': prompt, 'duration_seconds': seconds, 'prompt_influence': 0.5}).encode()
    req = urllib.request.Request('https://api.elevenlabs.io/v1/sound-generation', data=body, headers={'Content-Type': 'application/json', 'xi-api-key': 'placeholder'})
    try:
        with urllib.request.urlopen(req, timeout=180) as r:
            mp3 = r.read()
    except urllib.error.HTTPError as e:
        print('  refused:', name, e.code, e.read()[:200], flush=True)
        return
    os.makedirs(OUT + 'sounds', exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.mp3') as f:  # Minecraft wants Ogg Vorbis, one channel so it comes from a place
        f.write(mp3)
        f.flush()
        subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', f.name, '-af',
                        'silenceremove=start_periods=1:start_threshold=-45dB,loudnorm=I=-18:TP=-1.5', '-ac', '1', '-ar', '44100',
                        '-c:a', 'libvorbis', '-q:a', '4', path], check=True)
    print('made', name, flush=True)


if __name__ == '__main__':
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(make, [job for files in SOUNDS.values() for job in files]))
    table = {event: {'sounds': ['psychotokens:' + name for name, _, _ in files if os.path.exists(OUT + 'sounds/%s.ogg' % name)]} for event, files in SOUNDS.items()}
    with open(OUT + 'sounds.json', 'w') as f:
        json.dump(table, f, indent=1)
        f.write('\n')
    print(len(table), 'sound events,', sum(len(v['sounds']) for v in table.values()), 'files')
