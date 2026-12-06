#!/usr/bin/env python3
"""Makes the mod's sounds.

    python3 tools/make_sounds.py           # make the ones that are missing
    python3 tools/make_sounds.py raise     # make these again

They are made by ElevenLabs' sound generator (the cloud environment adds
the saved key to requests to api.elevenlabs.io) and turned into the game's
format with ffmpeg: one channel, so the game can place them in the world.
It also writes sounds.json. The names must match Sounds.NAMES in the mod
(a test checks that every file is there).
"""
import json
import os
import subprocess
import sys
import tempfile
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "psycho_living_armor")
OUT = os.path.join(ASSETS, "sounds")

# name: (what to ask for, seconds, the words shown to players who have subtitles on)
SOUNDS = {
    "raise": ("empty plate armor pieces rattling and assembling themselves into a standing knight, then a low ghostly hum as a spirit enters it, dark fantasy", 2.0, "Armor rises"),
    "dissolve": ("a suit of metal armor collapsing into pieces with a ghostly exhale as a spirit leaves it, fading whisper", 1.6, "Armor falls apart"),
    "possess": ("metal armor plates snapping shut around a body one after another, followed by a soft warm magical resonance", 1.5, "Armor is worn"),
    "release": ("armor plates unlatching and lifting away with a soft ghostly sigh, short", 1.2, "Armor steps out"),
    "barrier": ("a glassy magical barrier snapping into place with a bright shimmering tone, short", 1.2, "Barrier rises"),
    "guard": ("a heavy shield brace, metal locking with a deep resonant ring, short", 1.0, "Armor braces"),
    "command": ("a short commanding ghostly tone, a low spectral horn pulse with a faint metallic ring, very short", 0.8, "Order given"),
    "recall": ("a sharp reverse whoosh of spirits being pulled back quickly, ending in a metallic clank, short", 1.2, "Armor recalled"),
    "rite": ("a piece of enchanted metal dissolving into sparkling magical energy that is drawn inward, dark ritual chime, short", 1.8, "Armor is offered"),
    "forge": ("a hammer striking hot metal on an anvil twice with a magical shimmer after, short", 1.2, "Armor is worked"),
    "imbue": ("magical energy pouring into metal, a rising humming charge that settles into a steady glow, short", 1.5, "Armor is imbued"),
    "perception": ("a clear sonar-like magical ping spreading outward with several faint echoes, short", 1.4, "Senses spread"),
    "absolute_guard": ("a colossal divine shield slamming down, a deep bell-like metallic boom with a bright holy overtone", 2.0, "Absolute Guard"),
    "sanctuary": ("a warm holy sanctuary field unfolding, soft choir pad swelling with gentle chimes, calm and protective", 2.5, "Sanctuary unfolds"),
    "intervention": ("a sudden heroic metallic impact as a guardian blocks a killing blow, loud clang with a bright burst of light energy", 1.6, "Guardian intervenes"),
    "domain": ("a vast dark magical domain expanding across the ground, deep rumbling boom with a ring of resonant energy spreading outward, ominous and regal", 3.0, "Domain rises"),
    "domain_fall": ("a large magical field collapsing and shattering like distant glass, with a descending low tone", 2.0, "Domain falls"),
    "ascend": ("a majestic ascension, rising orchestral swell with shimmering bells and a final resonant chord, short fanfare of awakening power", 3.5, "Ultimate Skill awakens"),
    "evolve": ("a spirit evolving, rising whoosh of energy into a bright resonant metallic chime, triumphant, short", 2.2, "Spirit evolves"),
}


def make(name):
    prompt, seconds, _ = SOUNDS[name]
    body = {"text": prompt, "duration_seconds": seconds, "prompt_influence": 0.5}
    request = urllib.request.Request("https://api.elevenlabs.io/v1/sound-generation", data=json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json", "xi-api-key": "placeholder"})
    with urllib.request.urlopen(request, timeout=300) as answer:
        sound = answer.read()
    with tempfile.NamedTemporaryFile(suffix=".mp3", delete=False) as raw:
        raw.write(sound)
    try:
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", raw.name, "-af", "loudnorm=I=-16:TP=-1.5", "-ac", "1", "-ar", "44100",
                        "-c:a", "libvorbis", "-q:a", "4", os.path.join(OUT, name + ".ogg")], check=True)
    finally:
        os.unlink(raw.name)
    print("made", name)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for name in SOUNDS:
        if name in sys.argv[1:] or not os.path.exists(os.path.join(OUT, name + ".ogg")):
            make(name)
    listing = {name: {"subtitle": "subtitles.psycho_living_armor." + name, "sounds": ["psycho_living_armor:" + name]} for name in SOUNDS}
    with open(os.path.join(ASSETS, "sounds.json"), "w") as out:
        json.dump(listing, out, indent=2)
        out.write("\n")
    # the subtitles go into the names file
    names = os.path.join(ASSETS, "lang", "en_us.json")
    with open(names) as f:
        words = json.load(f)
    for name, (_, _, subtitle) in SOUNDS.items():
        words["subtitles.psycho_living_armor." + name] = subtitle
    with open(names, "w") as out:
        json.dump(words, out, indent=2, ensure_ascii=False)
        out.write("\n")
