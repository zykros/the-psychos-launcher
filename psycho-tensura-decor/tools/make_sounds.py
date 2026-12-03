#!/usr/bin/env python3
"""Has ElevenLabs make the mod's few sounds, and writes sounds.json. Run from the mod's folder:
python3 tools/make_sounds.py (needs ffmpeg). A sound that is already there is left alone (--force makes all again).
The key for api.elevenlabs.io is saved on this project's cloud environment and added by the network."""
import json, os, subprocess, sys, tempfile, urllib.request

OUT = 'src/main/resources/assets/psycho_decor/'
SOUNDS = {  # event: [(file, seconds, what to make)]
    'chime': [('chime1', 3, 'A small brass wind chime stirred once by a gentle breeze: a few soft bright metallic tinkles ringing out, calm, no other sound'),
              ('chime2', 3, 'A small glass and brass Japanese wind chime ringing gently twice in a light breeze, delicate high tinkle, calm, no other sound'),
              ('chime3', 4, 'A wind chime of thin brass tubes brushing together softly in a breeze, five gentle notes fading out, no other sound')],
    'slime': [('slime1', 1, 'A cute soft rubbery cartoon slime squish and bounce, one short wet boing'),
              ('slime2', 1, 'A cute jelly wobble, one short soft squelchy boing, cartoon')],
    'fountain': [('fountain1', 4, 'A small stone garden fountain: a thin stream of water trickling steadily into a shallow basin, gentle, close, no other sound'),
                 ('fountain2', 4, 'Water trickling and bubbling softly in a small stone garden fountain, gentle, close, no other sound')],
    'slide': [('slide1', 1, 'A light wooden Japanese sliding paper door sliding along its wooden track once, a soft dry wooden rumble ending in a gentle knock')],
    'sit': [('sit1', 1, 'Someone sitting down on a wooden bench: one soft cloth rustle and a quiet wooden creak')],
}

def post(url, body):
    req = urllib.request.Request(url, data=json.dumps(body).encode(), headers={'Content-Type': 'application/json'})
    with urllib.request.urlopen(req, timeout=180) as r:
        return r.read()

def to_ogg(mp3, path):
    """Minecraft wants Ogg Vorbis, and one channel so the sound comes from where the block stands."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.mp3') as f:
        f.write(mp3); f.flush()
        subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', f.name, '-af',
                        'silenceremove=start_periods=1:start_threshold=-45dB,loudnorm=I=-18:TP=-1.5', '-ac', '1', '-ar', '44100',
                        '-c:a', 'libvorbis', '-q:a', '4', path], check=True)

def main():
    table = {}
    for event, files in SOUNDS.items():
        for name, seconds, prompt in files:
            path = OUT + 'sounds/%s.ogg' % name
            if not os.path.exists(path) or '--force' in sys.argv:
                print('making', name, flush=True)
                to_ogg(post('https://api.elevenlabs.io/v1/sound-generation', {'text': prompt, 'duration_seconds': seconds, 'prompt_influence': 0.5}), path)
        table[event] = {'subtitle': 'subtitles.psycho_decor.' + event, 'sounds': ['psycho_decor:' + name for name, _, _ in files]}
    with open(OUT + 'sounds.json', 'w') as f:
        json.dump(table, f, indent=2)
        f.write('\n')
    print(len(table), 'sounds')

if __name__ == '__main__':
    main()
