#!/usr/bin/env python3
"""Paints what each form of the Living Armor looks like when worn.

    python3 tools/make_armor.py            # paint from the materials in tools/armor-art
    python3 tools/make_armor.py --draw     # first draw any material that is missing (Venice AI)

Each form has a seamless picture of its plate (tools/armor-art/<form>.png,
drawn by Venice AI: the cloud environment adds the saved key to requests to
api.venice.ai). This script lays that plate over every face of the game's
own armour shape (a sheet 64 by 32 squares, painted here at four times the
size), then paints the trim, the seams, the visor and the form's crest on
top, and a second picture of only what glows: the seams, the eyes and the
crest. The game draws the first as armour and the second as its light
(client/LivingArmorLayer). It also paints each form's sheen and each art's
aura: faint see-through streaks, already in their colour.

Two sheets a form: _1 (helmet, breastplate, arms, boots) and _2 (leggings).
"""
import base64
import json
import os
import sys
import urllib.request

from PIL import Image, ImageChops, ImageDraw, ImageEnhance, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
ART = os.path.join(HERE, "armor-art")
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "tensura_skill_extras", "textures", "models", "living_armor")
K = 4   # pixels a square

# name: (what Venice is asked for, trim colour, glow colour, crest, how dark the seams are)
FORMS = {
    "living_armor": ("plain weathered grey steel plate armour, hammered, a few rivets and scratches", (70, 78, 92), (150, 200, 255), "ring", 0.55),
    "guardian_armor": ("polished blue steel plate armour with silver edging, clean, noble, knightly", (200, 210, 225), (120, 190, 255), "shield", 0.6),
    "fortress_armor": ("thick dark iron slab armour with gold inlay bands and heavy rivets, fortress-like, massive", (212, 168, 60), (255, 205, 90), "tower", 0.45),
    "cursed_armor": ("black obsidian-like metal armour cracked with glowing red veins, sinister", (40, 12, 16), (255, 40, 40), "eye", 0.4),
    "berserker_armor": ("crimson battle-scarred scale armour, jagged overlapping plates, dark red and black, savage", (30, 10, 12), (255, 90, 30), "claw", 0.45),
    "sovereign_armor": ("white enamel armour with gold filigree and thin lines of violet light, regal, immaculate", (225, 185, 80), (190, 120, 255), "crown", 0.7),
}

PROMPT = ("Seamless tileable texture, flat top-down view, evenly lit, no perspective, no shadows cast, no objects, fills the whole image: "
          "the surface of {what}. Fantasy anime game texture, crisp, detailed.")


def draw(name):
    """Asks Venice for one material and keeps it at 256 pixels."""
    body = {"model": os.environ.get("VENICE_MODEL", "seedream-v5-pro"), "prompt": PROMPT.format(what=FORMS[name][0]),
            "aspect_ratio": "1:1", "resolution": "1K", "format": "png", "hide_watermark": True}
    request = urllib.request.Request("https://api.venice.ai/api/v1/image/generate", data=json.dumps(body).encode(),
                                     headers={"Content-Type": "application/json", "Authorization": "Bearer placeholder"})
    with urllib.request.urlopen(request, timeout=300) as answer:
        image = json.load(answer)["images"][0]
    path = os.path.join(ART, name + ".png")
    with open(path, "wb") as out:
        out.write(base64.b64decode(image))
    Image.open(path).convert("RGB").resize((256, 256), Image.LANCZOS).save(path, optimize=True)
    print("drew", name)


# The faces of each part of the armour shape, in squares: (x, y, width, height), and which face it is.
HEAD = [(8, 0, 8, 8, "top"), (16, 0, 8, 8, "bottom"), (0, 8, 8, 8, "side"), (8, 8, 8, 8, "front"), (16, 8, 8, 8, "side"), (24, 8, 8, 8, "back")]
BODY = [(20, 16, 8, 4, "top"), (28, 16, 8, 4, "bottom"), (16, 20, 4, 12, "side"), (20, 20, 8, 12, "front"), (28, 20, 4, 12, "side"), (32, 20, 8, 12, "back")]
ARM = [(44, 16, 4, 4, "top"), (48, 16, 4, 4, "bottom"), (40, 20, 4, 12, "side"), (44, 20, 4, 12, "front"), (48, 20, 4, 12, "side"), (52, 20, 4, 12, "back")]
LEG = [(4, 16, 4, 4, "top"), (8, 16, 4, 4, "bottom"), (0, 20, 4, 12, "side"), (4, 20, 4, 12, "front"), (8, 20, 4, 12, "side"), (12, 20, 4, 12, "back")]


def plate(material, w, h, ox, oy, shade):
    """A piece of the material w by h pixels, taken from (ox, oy), made lighter or darker."""
    size = material.size[0]
    piece = Image.new("RGB", (w, h))
    for y in range(0, h, size):
        for x in range(0, w, size):
            piece.paste(material, (x, y))
    piece = Image.new("RGB", (w, h))
    for y in range(h):
        for x in range(w):
            piece.putpixel((x, y), material.getpixel(((ox + x) % size, (oy + y) % size)))
    return ImageEnhance.Brightness(piece).enhance(shade)


def crest(d, g, kind, box, trim, glow):
    """The form's sign on the middle of the breastplate: on the armour sheet (d) and the glow sheet (g)."""
    x0, y0, x1, y1 = box
    cx, cy = (x0 + x1) // 2, y0 + (y1 - y0) * 2 // 5
    r = (x1 - x0) // 4
    if kind == "ring":
        d.ellipse((cx - r, cy - r, cx + r, cy + r), outline=trim, width=2)
        g.ellipse((cx - r + 3, cy - r + 3, cx + r - 3, cy + r - 3), fill=glow)
    elif kind == "shield":
        shape = [(cx - r, cy - r), (cx + r, cy - r), (cx + r, cy + r // 3), (cx, cy + r + 4), (cx - r, cy + r // 3)]
        d.polygon(shape, fill=trim)
        inner = [(cx - r + 3, cy - r + 3), (cx + r - 3, cy - r + 3), (cx + r - 3, cy + r // 3 - 1), (cx, cy + r), (cx - r + 3, cy + r // 3 - 1)]
        d.polygon(inner, fill=(40, 80, 150))
        g.line((cx, cy - r + 4, cx, cy + r - 2), fill=glow, width=2)
        g.line((cx - r + 4, cy - 1, cx + r - 4, cy - 1), fill=glow, width=2)
    elif kind == "tower":
        d.rectangle((cx - r, cy - r + 3, cx + r, cy + r + 3), fill=trim)
        for i in (-1, 0, 1):
            d.rectangle((cx + i * r - 2, cy - r - 2, cx + i * r + 2, cy - r + 3), fill=trim)
        d.rectangle((cx - 2, cy + 1, cx + 2, cy + r + 3), fill=(20, 18, 16))
        g.rectangle((cx - 2, cy + 1, cx + 2, cy + r + 3), fill=glow)
    elif kind == "eye":
        d.polygon([(cx - r - 2, cy), (cx, cy - r + 1), (cx + r + 2, cy), (cx, cy + r - 1)], fill=(10, 4, 6))
        for sheet in (d, g):
            sheet.polygon([(cx - r + 2, cy), (cx, cy - r + 4), (cx + r - 2, cy), (cx, cy + r - 4)], fill=glow)
        d.rectangle((cx - 1, cy - r + 4, cx + 1, cy + r - 4), fill=(10, 4, 6))
    elif kind == "claw":
        for i in (-1, 0, 1):
            for sheet, colour in ((d, (15, 5, 6)), (g, glow)):
                sheet.line((cx + i * (r - 1) - 3, cy - r - 2, cx + i * (r - 1) + 3, cy + r + 4), fill=colour if sheet is g else colour, width=3 if sheet is d else 1)
            d.line((cx + i * (r - 1) - 3, cy - r - 2, cx + i * (r - 1) + 3, cy + r + 4), fill=glow, width=1)
    elif kind == "crown":
        base = cy + r // 2
        points = [(cx - r - 1, base), (cx - r - 1, cy - r + 2), (cx - r // 2, cy - 1), (cx, cy - r - 2), (cx + r // 2, cy - 1), (cx + r + 1, cy - r + 2), (cx + r + 1, base)]
        d.polygon(points, fill=trim)
        for px in (cx - r - 1, cx, cx + r + 1):
            for sheet in (d, g):
                sheet.ellipse((px - 2, cy - r - 4 + (4 if px != cx else 0), px + 2, cy - r + (4 if px != cx else 0)), fill=glow)
        g.line((cx - r, base + 3, cx + r, base + 3), fill=glow, width=1)


def sheet(name, leggings):
    what, trim, glow, kind, seam = FORMS[name]
    material = Image.open(os.path.join(ART, name + ".png")).convert("RGB").resize((64, 64), Image.LANCZOS)
    armour = Image.new("RGBA", (64 * K, 32 * K), (0, 0, 0, 0))
    light = Image.new("RGBA", (64 * K, 32 * K), (0, 0, 0, 0))
    d, g = ImageDraw.Draw(armour), ImageDraw.Draw(light)
    dark = tuple(int(c * seam) for c in trim) if sum(trim) > 300 else (12, 10, 12)
    parts = [("body", BODY), ("leg", LEG)] if leggings else [("head", HEAD), ("body", BODY), ("arm", ARM), ("leg", LEG)]
    for part, faces in parts:
        for i, (fx, fy, fw, fh, face) in enumerate(faces):
            x0, y0, x1, y1 = fx * K, fy * K, (fx + fw) * K, (fy + fh) * K
            shade = {"top": 1.15, "bottom": 0.6, "side": 0.85, "front": 1.0, "back": 0.9}[face]
            armour.paste(plate(material, x1 - x0, y1 - y0, fx * 7 + i * 13, fy * 5, shade), (x0, y0))
            d.rectangle((x0, y0, x1 - 1, y1 - 1), outline=dark)                       # the edge of every plate
            if face in ("front", "back", "side") and fh >= 12:
                if part == "body" and not leggings:
                    d.line((x0, y0 + 2, x1 - 1, y0 + 2), fill=trim, width=2)          # collar
                    d.line((x0, y1 - 4 * K, x1 - 1, y1 - 4 * K), fill=dark)           # where breastplate meets belt
                    d.line((x0, y1 - 3, x1 - 1, y1 - 3), fill=trim, width=2)
                    g.line((x0 + 2, y1 - 4 * K + 1, x1 - 3, y1 - 4 * K + 1), fill=glow)
                    if face == 'front':
                        g.rectangle((x0 + 2, y0 + 5, x1 - 3, y1 - 4 * K - 2), outline=glow)   # light along the breastplate's edge
                    else:
                        g.line((x0 + 2, y0 + 5, x1 - 3, y0 + 5), fill=glow)
                elif part == "arm":
                    d.rectangle((x0, y0, x1 - 1, y0 + 4 * K), outline=trim)           # pauldron
                    d.line((x0, y0 + 4 * K + 1, x1 - 1, y0 + 4 * K + 1), fill=dark)
                    d.line((x0, y1 - 3 * K, x1 - 1, y1 - 3 * K), fill=trim)           # gauntlet cuff
                    g.line((x0 + 2, y1 - 3 * K + 1, x1 - 3, y1 - 3 * K + 1), fill=glow)
                    g.line((x0 + 2, y0 + 4 * K + 2, x1 - 3, y0 + 4 * K + 2), fill=glow)
                elif part == "leg":
                    if leggings:
                        d.line((x0, y0 + 6 * K, x1 - 1, y0 + 6 * K), fill=trim, width=2)   # knee
                        g.line((x0 + 2, y0 + 6 * K + 2, x1 - 3, y0 + 6 * K + 2), fill=glow)
                    else:
                        armour.paste((0, 0, 0, 0), (x0, y0, x1, y0 + 7 * K))               # boots: only the foot of the leg
                        light.paste((0, 0, 0, 0), (x0, y0, x1, y0 + 7 * K))
                        d.line((x0, y0 + 7 * K, x1 - 1, y0 + 7 * K), fill=trim, width=2)
                        g.line((x0 + 2, y0 + 7 * K + 2, x1 - 3, y0 + 7 * K + 2), fill=glow)
                        d.line((x0, y1 - 2, x1 - 1, y1 - 2), fill=dark, width=2)
            if part == "head":
                if face == "front":
                    d.rectangle((x0 + 3, y0 + 13, x1 - 4, y0 + 20), fill=(8, 8, 12))       # the visor: nobody inside
                    for ex in (x0 + 8, x1 - 13):
                        for s in (d, g):
                            s.rectangle((ex, y0 + 15, ex + 4, y0 + 18), fill=glow)         # two lights for eyes
                    d.line((x0 + (x1 - x0) // 2, y0 + 20, x0 + (x1 - x0) // 2, y1 - 2), fill=dark)
                    d.line((x0 + 1, y0 + 2, x1 - 2, y0 + 2), fill=trim, width=2)
                elif face == "top":
                    d.line((x0 + (x1 - x0) // 2, y0 + 1, x0 + (x1 - x0) // 2, y1 - 2), fill=trim, width=3)   # the crest of the helm
                    g.line((x0 + (x1 - x0) // 2, y0 + 4, x0 + (x1 - x0) // 2, y1 - 5), fill=glow)
                else:
                    d.line((x0 + 1, y0 + 2, x1 - 2, y0 + 2), fill=trim, width=2)
                    d.line((x0 + 1, y0 + 16, x1 - 2, y0 + 16), fill=dark)
                    g.line((x0 + 2, y0 + 17, x1 - 3, y0 + 17), fill=glow)                  # and round the helm
            if part == "body" and face == "front" and not leggings:
                crest(d, g, kind, (x0, y0, x1, y1 - 4 * K), trim, glow)
    if name in ("cursed_armor", "sovereign_armor", "berserker_armor"):
        # What already glows in the material itself (the red veins, the violet lines) glows in the game too.
        px, lx = armour.load(), light.load()
        for y in range(armour.size[1]):
            for x in range(armour.size[0]):
                r, gg, b, a = px[x, y]
                if a and ((name != "sovereign_armor" and r > 170 and gg < 110 and b < 110) or (name == "sovereign_armor" and b > 170 and r > 120 and gg < 150)):
                    lx[x, y] = (r, gg, b, 255)
    return armour, light


# The colour of each art's aura (ArmorLink.COLOURS).
ARTS = {"red": (255, 30, 30), "gold": (255, 205, 50), "blue": (60, 140, 255), "violet": (180, 80, 255), "orange": (255, 130, 20), "white": (225, 240, 255)}


def wisps(rgb, strongest, seed, count, base=0):
    """A 64 by 64 picture of soft upright streaks of one colour that joins up with itself on every side.
    Nowhere is it more solid than 'strongest' (of 255), and nowhere less than 'base'."""
    import random
    rnd = random.Random(seed)
    big = Image.new("L", (192, 192), 0)
    d = ImageDraw.Draw(big)
    for _ in range(count):
        x, y, w, h = rnd.randrange(64), rnd.randrange(64), rnd.randrange(2, 5), rnd.randrange(10, 26)
        for ox in (0, 64, 128):
            for oy in (0, 64, 128):
                d.ellipse((ox + x - w, oy + y - h, ox + x + w, oy + y + h), fill=rnd.randrange(150, 256))
    alpha = big.filter(ImageFilter.GaussianBlur(2.5)).crop((64, 64, 128, 128))
    alpha = alpha.point(lambda a: min(strongest, base + a * (strongest - base) // 255))
    out = Image.new("RGBA", (64, 64), rgb + (0,))
    out.putalpha(alpha)
    return out


def main():
    os.makedirs(OUT, exist_ok=True)
    if "--draw" in sys.argv:
        for name in FORMS:
            if not os.path.exists(os.path.join(ART, name + ".png")):
                draw(name)
    for name in FORMS:
        for layer, leggings in ((1, False), (2, True)):
            armour, light = sheet(name, leggings)
            armour.save(os.path.join(OUT, "%s_%d.png" % (name, layer)), optimize=True)
            light.save(os.path.join(OUT, "%s_glow_%d.png" % (name, layer)), optimize=True)
    # The sheen of each form and the aura of each art. Their colour and their
    # faintness are in the pictures themselves, so that a game which draws
    # them without the layer's own tint or fading still shows a faint
    # coloured light, never a filled shape.
    for name, form in FORMS.items():
        wisps(form[2], 60, 7, 14).save(os.path.join(OUT, "sheen_%s.png" % name), optimize=True)
    for colour, rgb in ARTS.items():
        flame = wisps(rgb, 135, 11, 20, base=8)
        for n in range(4):
            ImageChops.offset(flame, 0, -16 * n).save(os.path.join(OUT, "aura_%s_%d.png" % (colour, n)), optimize=True)
    print("armour painted:", ", ".join(FORMS))


if __name__ == "__main__":
    main()
