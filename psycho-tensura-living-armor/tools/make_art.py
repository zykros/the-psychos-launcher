#!/usr/bin/env python3
"""Draws the mod's icon and the skills' pictures for Tensura's skill screen.

    python3 tools/make_art.py            # draw the ones that are missing
    python3 tools/make_art.py armorer    # draw these again

Drawn by Venice AI (the cloud environment adds the saved key to requests
to api.venice.ai). Each drawing is kept at 256 pixels in tools/art/ and
put into the mod at 64 (the icon at 256). A drawing takes a minute or
two: start several of these side by side with different names.
No character, place or logo of any show is asked for or wanted.
"""
import base64
import json
import os
import sys
import urllib.request

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ART = os.path.join(HERE, "art")
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "psycho_living_armor")

STYLE = ("Square fantasy role-playing game skill icon, anime style, bold clean shapes, strong silhouette, glowing magical energy, "
         "dark violet-black background with a thin ornate metal border, centred emblem, no text, no letters, no watermark: ")

ICONS = {
    "icon": "an empty suit of dark steel plate armor seen from the chest up, nobody inside, pale blue spirit light glowing from the open visor and between the plates",
    "armor_vessel": "an empty steel breastplate with a small blue spirit flame burning inside its hollow chest",
    "symbiotic_possession": "a ghostly blue spirit wrapping itself around a human silhouette as plates of armor close over them",
    "armor_animation": "a pile of armor pieces rising from the ground and assembling into a standing knight, violet magic threads lifting them",
    "legion_command": "a gauntleted hand pointing forward with three small armored knight silhouettes marching behind it, golden command light",
    "emergency_recall": "armored knights being pulled back along streaks of red light toward a glowing circle",
    "sovereigns_domain": "a wide glowing violet magic circle on the ground seen from above with a crowned empty helmet at its centre",
    "armorer": "a glowing golden hammer over an anvil with a floating armor gauntlet being forged, sparks of spirit light",
    "hephaestus": "a blazing divine forge, a huge golden hammer wreathed in orange fire above an anvil, rows of armor silhouettes in the fire glow",
    "aegis": "a great radiant shield of pale blue and white light with a guardian's empty helmet embossed on it, protective aura",
}


def draw(name):
    body = {"model": os.environ.get("VENICE_MODEL", "seedream-v5-pro"), "prompt": STYLE + ICONS[name], "aspect_ratio": "1:1", "resolution": "1K", "format": "png",
            "hide_watermark": True}
    request = urllib.request.Request("https://api.venice.ai/api/v1/image/generate", data=json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json", "Authorization": "Bearer placeholder"})
    with urllib.request.urlopen(request, timeout=600) as answer:
        image = json.load(answer)["images"][0]
    path = os.path.join(ART, name + ".png")
    with open(path, "wb") as out:
        out.write(base64.b64decode(image))
    Image.open(path).convert("RGB").resize((256, 256), Image.LANCZOS).save(path, optimize=True)
    print("drew", name, flush=True)


def place(name):
    picture = Image.open(os.path.join(ART, name + ".png")).convert("RGBA")
    if name == "icon":
        picture.save(os.path.join(ASSETS, "icon.png"), optimize=True)
    else:
        os.makedirs(os.path.join(ASSETS, "textures", "skill"), exist_ok=True)
        picture.resize((64, 64), Image.LANCZOS).save(os.path.join(ASSETS, "textures", "skill", name + ".png"), optimize=True)


if __name__ == "__main__":
    os.makedirs(ART, exist_ok=True)
    asked = [a for a in sys.argv[1:] if a in ICONS]
    only = "--only" in sys.argv
    for name in ICONS:
        if only and name not in asked:
            continue
        if name in asked or not os.path.exists(os.path.join(ART, name + ".png")):
            draw(name)
        place(name)
