#!/usr/bin/env python3
"""Makes the mod's sounds: one for each of the Living Armor's arts, one for
a combo and one for an empowered blow landing.

    python3 tools/make_sounds.py           # make the ones that are missing
    python3 tools/make_sounds.py combo     # make these again

They are made by ElevenLabs' sound generator (the cloud environment adds
the saved key to requests to api.elevenlabs.io) and turned into the game's
format with ffmpeg: one channel, so the game can place them in the world.
The names must match Sounds.NAMES in the mod and sounds.json beside the
sounds folder.
"""
import json
import os
import subprocess
import sys
import tempfile
import urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "tensura_skill_extras", "sounds", "armor")

# name: (what to ask for, seconds)
SOUNDS = {
    "transfusion": ("a deep wet heartbeat pulse with a low magical hum, blood flowing, dark fantasy spell, short", 1.5),
    "empower": ("a rising bright metallic power-up charge, energy gathering into a blade, anime sword skill, short", 1.2),
    "bulwark": ("a heavy iron shield slamming into place with a deep resonant clang and a magical barrier hum, short", 1.4),
    "aura_burst": ("a sudden explosive shockwave of magical energy bursting outward, deep whoosh and boom, anime aura release", 1.6),
    "retribution": ("sharp metal spikes snapping out with a menacing crackling energy, short aggressive magical sting", 1.2),
    "purge": ("a clean bright chime sweep, purifying holy magic washing away, sparkling, short", 1.4),
    "combo": ("a triumphant powerful anime combo impact, layered metallic hit with a rising magical flourish, short", 1.5),
    "duel_strike": ("a sharp ghostly spirit slash with a dark magical whoosh and impact, anime soul attack, very short", 0.9),
    "duel_drain": ("an eerie draining suction of spirit energy being pulled away, dark magical siphon, short", 1.2),
    "duel_guard": ("a soft resonant magical barrier forming, a glassy shimmering shield tone, short", 1.0),
    "duel_fail": ("a spell fizzling out and being repelled, a dull magical thud and dissipating hiss, short", 1.0),
    "empower_hit": ("a massive heavy sword impact with a burst of energy, crunchy anime critical hit, very short", 0.9),
}


def make(name):
    prompt, seconds = SOUNDS[name]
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
