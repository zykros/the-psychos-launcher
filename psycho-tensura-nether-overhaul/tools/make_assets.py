#!/usr/bin/env python3
"""Makes every picture in the mod from the drawings in tools/art/ (which tools/make_art.py has Venice draw)
and writes the small data files that go with them (models, names, drops, Tensura's EP files). Run from the
mod's folder: python3 tools/make_assets.py. It needs no network: the drawings are kept in the repository."""
import json, os, random
from PIL import Image, ImageDraw

R = 'src/main/resources/'
A = R + 'assets/psycho_nether/'
D = R + 'data/psycho_nether/'
NS = 'psycho_nether'

def put(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2, ensure_ascii=False)
        f.write('\n')

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + ((c[3],) if len(c) > 3 else (255,))

def noisy(img, box, base, rnd, spread=0.16, alpha=255):
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            k = 1 + (rnd.random() - 0.5) * 2 * spread - 0.18 * (y - y0) / max(1, y1 - y0)
            img.putpixel((x, y), shade(base, k)[:3] + (alpha,))

# ---- demon skins ----
# Each demon was drawn from the front and from the back (tools/make_art.py, in tools/art/). Here those two
# drawings are cut up and wrapped onto the model's boxes: the head's face from the top quarter of the front
# view, the chest from the middle, and so on; the sides, which no drawing shows, are stretched from the edges.
# The model's layout is the ordinary body in a 128x128 grid (see client/DemonModel); every grid square gets
# 4x4 pixels, so a face that used to be 8 pixels across is now 32 (the "64x" look).
import colorsys
ART = 'tools/art/'
K = 4

def background_mask(im):
    """True where the picture is its flat background: whatever is joined to the corners and near their colour."""
    w, h = im.size
    px = im.load()
    corner = px[2, 2]
    seen = bytearray(w * h)
    stack = [(0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)]
    while stack:
        x, y = stack.pop()
        if x < 0 or y < 0 or x >= w or y >= h or seen[y * w + x]:
            continue
        c = px[x, y]
        if abs(c[0] - corner[0]) + abs(c[1] - corner[1]) + abs(c[2] - corner[2]) > 110:
            continue
        seen[y * w + x] = 1
        stack.extend(((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)))
    return seen

class View:
    """One drawing, measured: where the figure's top and feet are, and how wide it is across the arms."""
    def __init__(self, path):
        self.im = Image.open(path).convert('RGB')
        self.w, self.h = self.im.size
        self.bg = background_mask(self.im)
        rows = [y for y in range(self.h) if any(not self.bg[y * self.w + x] for x in range(0, self.w, 2))]
        self.top, self.bottom = rows[0], rows[-1] + 1
        tall = self.bottom - self.top
        lefts, rights = [], []
        for y in range(self.top + int(tall * 0.32), self.top + int(tall * 0.5)):   # across the upper arms
            xs = [x for x in range(self.w) if not self.bg[y * self.w + x]]
            lefts.append(xs[0]); rights.append(xs[-1] + 1)
        lefts.sort(); rights.sort()
        left, right = lefts[len(lefts) // 2], rights[len(rights) // 2]
        self.mid, self.u = (left + right) / 2, (right - left) / 16
        # The drawings are not all built alike (a big head here, long legs there), so find this one's own
        # shoulders and hands: down the middle of an arm, the longest unbroken stretch runs from one to the other.
        x, best, start = int(self.mid - 6.5 * self.u), (0, 0, 0), None
        for y in range(self.top, self.bottom + 1):
            solid = y < self.bottom and not self.bg[y * self.w + x]
            if solid and start is None:
                start = y
            if not solid and start is not None:
                best, start = max(best, (y - start, start, y)), None
        self.shoulder, self.hand = (best[1] - self.top) / tall, (best[2] - self.top) / tall

    def row(self, units):
        """The picture row for a height in the model's units: 0 the top of the head, 8 the shoulders, 20 the hands, 32 the soles."""
        tall = self.bottom - self.top
        marks = [(0, 0.0), (8, self.shoulder), (20, self.hand), (32, 1.0)]
        for (a, fa), (b, fb) in zip(marks, marks[1:]):
            if units <= b:
                return self.top + tall * (fa + (fb - fa) * (units - a) / (b - a))
        return self.bottom

    def cut(self, x0, y0, x1, y1, w, h):
        """The part of the figure from x0..x1 (in sixteenths of its width, from its middle) and y0..y1 (in
        thirty-seconds of its height), as w by h grid squares. Background that strays in takes the colour beside it."""
        box = (int(self.mid + x0 * self.u), int(self.row(y0)), int(self.mid + x1 * self.u), max(int(self.row(y0)) + 1, int(self.row(y1))))
        part = self.im.crop(box).copy()
        pw, ph = part.size
        px = part.load()
        for y in range(ph):
            last = None
            row = [None] * pw
            for x in range(pw):
                sx, sy = box[0] + x, box[1] + y
                solid = 0 <= sx < self.w and 0 <= sy < self.h and not self.bg[sy * self.w + sx]
                if solid:
                    last = px[x, y]
                row[x] = last
            nxt = None
            for x in range(pw - 1, -1, -1):
                sx, sy = box[0] + x, box[1] + y
                solid = 0 <= sx < self.w and 0 <= sy < self.h and not self.bg[sy * self.w + sx]
                if solid:
                    nxt = px[x, y]
                else:
                    px[x, y] = row[x] or nxt or (0, 0, 0)
        return part.resize((w * K, h * K), Image.BOX)

def average(im):
    return im.resize((1, 1), Image.BOX).getpixel((0, 0))

def speckled(colour, w, h, rnd, spread=0.12):
    im = Image.new('RGB', (w * K, h * K))
    for y in range(h * K):
        for x in range(w * K):
            im.putpixel((x, y), shade(colour, 1 + (rnd.random() - 0.5) * 2 * spread)[:3])
    return im

#          horns            where it glows: (hue from, hue to, least saturation, least brightness), and whether the chest glows too
LOOK = {
    'imp':                ((150, 30, 30),   (30, 70, 0.5, 0.8), False),
    'shade':              ((240, 240, 232), (240, 300, 0.3, 0.6), False),
    'lesser_demon':       ((240, 240, 232), (30, 70, 0.5, 0.8), False),
    'greater_demon':      ((226, 214, 190), (0, 45, 0.6, 0.8), False),
    'abyss_knight':       ((150, 150, 170), (340, 20, 0.6, 0.7), True),
    'arch_demon':         ((222, 172, 40),  (340, 20, 0.6, 0.75), False),
    'abyssal_primordial': ((120, 96, 190),  (0, 360, 0.0, 0.92), False),   # no eyes to see: its grin glows
    'primordial_violet':  ((40, 30, 50),    (35, 65, 0.5, 0.8), False),
    'primordial_verdant': ((40, 30, 50),    (90, 160, 0.5, 0.7), False),
    'primordial_azure':   ((40, 30, 50),    (150, 200, 0.4, 0.7), False),
    'primordial_amber':   ((40, 30, 50),    (180, 230, 0.4, 0.8), False),
    'primordial_pearl':   ((40, 30, 50),    (340, 15, 0.6, 0.7), False),
    'primordial_onyx':    ((40, 30, 50),    (0, 50, 0.6, 0.8), False),
    'primordial_crimson': ((40, 30, 50),    (30, 60, 0.5, 0.85), False),
}

def glows(c, rule):
    lo, hi, sat, val = rule
    h, s, v = colorsys.rgb_to_hsv(c[0] / 255, c[1] / 255, c[2] / 255)
    h *= 360
    hue = lo <= h <= hi if lo <= hi else (h >= lo or h <= hi)
    return hue and s >= sat and v >= val and (sat > 0 or s < 0.2)

def skin(name):
    horn, rule, chest = LOOK[name]
    rnd = random.Random(name)
    front, back = View(ART + name + '_front.png'), View(ART + name + '_back.png')
    # Hair joined to a shoulder, or a cape down to the floor, fools the measuring in one view: trust the other.
    for a, b in ((front, back), (back, front)):
        if a.shoulder < 0.15 or a.shoulder > 0.4:
            a.shoulder = b.shoulder
        if a.hand > 0.75 or a.hand < 0.5:
            a.hand = b.hand
    img = Image.new('RGBA', (128 * K, 128 * K), (0, 0, 0, 0))
    def place(part, x, y):
        img.paste(part, (x * K, y * K))
    def side(a, b, x, y, w, h):   # a face no drawing shows: half from the edge of one neighbour, half from the other
        place(a.resize(((w // 2) * K, h * K), Image.BOX), x, y)
        place(b.resize(((w - w // 2) * K, h * K), Image.BOX), x + w // 2, y)
    # Head.
    face = front.cut(-4, 0, 4, 8, 8, 8)
    place(face, 8, 8)
    place(back.cut(-4, 0, 4, 8, 8, 8), 24, 8)
    side(back.cut(3, 0, 4, 8, 1, 8), front.cut(-4, 0, -3, 8, 1, 8), 0, 8, 8, 8)
    side(front.cut(3, 0, 4, 8, 1, 8), back.cut(-4, 0, -3, 8, 1, 8), 16, 8, 8, 8)
    crown = front.cut(-4, 0, 4, 1, 8, 1)
    place(crown.resize((8 * K, 8 * K), Image.BOX), 8, 0)
    place(speckled(average(front.cut(-2, 7, 2, 8, 4, 1)), 8, 8, rnd, 0.05), 16, 0)
    # Body.
    place(front.cut(-4, 8, 4, 20, 8, 12), 20, 20)
    place(back.cut(-4, 8, 4, 20, 8, 12), 32, 20)
    side(back.cut(3, 8, 4, 20, 1, 12), front.cut(-4, 8, -3, 20, 1, 12), 16, 20, 4, 12)
    side(front.cut(3, 8, 4, 20, 1, 12), back.cut(-4, 8, -3, 20, 1, 12), 28, 20, 4, 12)
    place(speckled(average(front.cut(-4, 8, 4, 9, 8, 1)), 8, 4, rnd, 0.06), 20, 16)
    place(speckled(average(front.cut(-4, 19, 4, 20, 8, 1)), 8, 4, rnd, 0.06), 28, 16)
    # An arm (the other is its mirror image): the one on the left of the front view.
    place(front.cut(-8, 8, -4, 20, 4, 12), 44, 20)
    place(back.cut(4, 8, 8, 20, 4, 12), 52, 20)
    side(back.cut(7, 8, 8, 20, 1, 12), front.cut(-8, 8, -7, 20, 1, 12), 40, 20, 4, 12)
    side(front.cut(-5, 8, -4, 20, 1, 12), back.cut(4, 8, 5, 20, 1, 12), 48, 20, 4, 12)
    place(speckled(average(front.cut(-8, 8, -4, 9, 4, 1)), 4, 4, rnd, 0.06), 44, 16)
    place(speckled(average(front.cut(-8, 19, -4, 20, 4, 1)), 4, 4, rnd, 0.06), 48, 16)
    # A leg, likewise.
    place(front.cut(-4, 20, 0, 32, 4, 12), 4, 20)
    place(back.cut(0, 20, 4, 32, 4, 12), 12, 20)
    side(back.cut(3, 20, 4, 32, 1, 12), front.cut(-4, 20, -3, 32, 1, 12), 0, 20, 4, 12)
    side(front.cut(-1, 20, 0, 32, 1, 12), back.cut(0, 20, 1, 32, 1, 12), 8, 20, 4, 12)
    place(speckled(average(front.cut(-4, 20, 0, 21, 4, 1)), 4, 4, rnd, 0.06), 4, 16)
    place(speckled(average(front.cut(-4, 31, 0, 32, 4, 1)), 4, 4, rnd, 0.06), 8, 16)
    # The extra parts: horns, tufts of hair, the ruff (taken from the collar in the drawing), the cape (the whole back view).
    hair = average(crown)
    for y in range(32 * K, 39 * K):
        for x in range(0, 8 * K):
            img.putpixel((x, y), shade(horn, 1.25 - 0.09 * (y / K - 32) + (rnd.random() - 0.5) * 0.1)[:3] + (255,))
    place(speckled(hair, 24, 8, rnd, 0.14), 8, 32)
    collar = front.cut(-5, 8, 5, 10, 10, 2)
    place(collar.resize((48 * K, 14 * K), Image.BOX), 0, 64)
    place(back.cut(-5, 8, 5, 26, 28, 22).resize((28 * K, 22 * K), Image.BOX), 0, 88)
    place(speckled(shade(hair, 0.6)[:3], 30, 17, rnd), 0, 40)    # wings and tail are not shown on any rank now, but keep their place filled
    place(speckled(shade(hair, 0.5)[:3], 24, 12, rnd), 32, 32)
    if name == 'shade':                                          # a shade is half there
        img.putalpha(Image.eval(img.getchannel('A'), lambda a: a * 190 // 255))
    # What glows in the dark: the eyes (found by their colour, in the middle of the face), and for some the chest.
    lit = Image.new('RGBA', img.size, (0, 0, 0, 0))
    areas = [(9 * K, 9 * K + K // 2, 15 * K, 15 * K + K // 2)] + ([(21 * K, 21 * K, 27 * K, 30 * K)] if chest else [])
    for x0, y0, x1, y1 in areas:
        for y in range(y0, y1):
            for x in range(x0, x1):
                c = img.getpixel((x, y))
                if glows(c, rule):
                    lit.putpixel((x, y), c[:3] + (255,))
    save(img, A + 'textures/entity/%s.png' % name); save(lit, A + 'textures/entity/%s_glow.png' % name)

for name in LOOK:
    skin(name)
# The citizens are wrapped the same way (their eyes do not glow).
for job in ('smith', 'merchant', 'alchemist', 'guard'):
    LOOK['citizen_' + job] = ((40, 30, 50), (0, 0, 2.0, 2.0), False)
    skin('citizen_' + job)
    del LOOK['citizen_' + job]
    os.remove(A + 'textures/entity/citizen_%s_glow.png' % job)

def dragon_hide():
    """The Abyss Dragon is not a person's shape, so no drawing can be wrapped onto it: its hide is painted here.
    Black-crimson scales, violet wing membranes with bones, a paler belly, burning eyes."""
    k = 4
    rnd = random.Random('dragon')
    img = Image.new('RGBA', (128 * k, 128 * k), (0, 0, 0, 0))
    def region(x0, y0, x1, y1, colour, scales=True):
        for y in range(y0 * k, y1 * k):
            for x in range(x0 * k, x1 * k):
                row = y // 6
                edge = (y % 6 == 0) or ((x + (3 if row % 2 else 0)) % 6 == 0)
                kk = (0.55 if edge and scales else 1.0) * (0.9 + rnd.random() * 0.2)
                img.putpixel((x, y), shade(colour, kk)[:3] + (255,))
    hide, belly, wing, bone = (58, 12, 22), (120, 40, 44), (70, 20, 96), (222, 214, 200)
    region(0, 0, 72, 34, hide); region(0, 40, 32, 56, hide); region(40, 40, 76, 55, hide); region(80, 40, 112, 51, belly)
    region(0, 60, 40, 80, hide); region(44, 60, 80, 78, hide); region(80, 0, 96, 13, hide); region(100, 0, 108, 8, bone, False)
    region(0, 90, 96, 109, wing, False)
    d = ImageDraw.Draw(img)
    for face in (18, 66):   # the bones of each side of a wing, fanning from the shoulder
        for end in ((29, 0), (29, 9), (22, 17), (12, 17)):
            d.line([(face * k, 91 * k), ((face + end[0]) * k, (91 + end[1]) * k)], fill=bone + (255,), width=3)
    for x0 in (51, 55):     # eyes, on the front of the head
        d.rectangle([x0 * k, 51 * k, (x0 + 2) * k - 1, 52 * k + 1], fill=(255, 190, 60, 255))
    save(img, A + 'textures/entity/abyss_dragon.png')

dragon_hide()

# ---- the beasts (1.15.0): the Calamity Dragon, the Hellfang and the Sky Reaver. None is a person's shape, so all three are painted here. ----
def faces(u, v, w, h, d):
    """Where each side of a model's box lies on its picture (in the model's own units)."""
    return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h), 'front': (u + d, v + d, w, h),
            'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}

class Hide:
    """A beast's picture and the picture of what glows on it, painted side by side."""
    def __init__(self, w, h, k, seed):
        self.k, self.rnd = k, random.Random(seed)
        self.img = Image.new('RGBA', (w * k, h * k), (0, 0, 0, 0)); self.lit = Image.new('RGBA', (w * k, h * k), (0, 0, 0, 255))
    def fur(self, box, colour, spread=0.14, streak=0.0, glow=0.0):
        x0, y0, w, h = box; k = self.k
        for x in range(int(x0 * k), int((x0 + w) * k)):
            run = 1.0 + (self.rnd.random() - 0.5) * streak
            for y in range(int(y0 * k), int((y0 + h) * k)):
                c = shade(colour, run * (1 - spread / 2 + self.rnd.random() * spread))[:3]
                self.img.putpixel((x, y), c + (255,))
                if glow:
                    self.lit.putpixel((x, y), shade(c, glow)[:3] + (255,))
    def cells(self, box, dark, line, size=9, glow=0.0, thin=1.3):
        """Scales like cracked stone: dark plates with a net of light between them."""
        x0, y0, w, h = box; k = self.k
        X0, Y0, X1, Y1 = int(x0 * k), int(y0 * k), int((x0 + w) * k), int((y0 + h) * k)
        pts = {}
        def pt(gx, gy):
            if (gx, gy) not in pts:
                r = random.Random(hash((gx, gy, 77)))
                pts[(gx, gy)] = ((gx + 0.15 + r.random() * 0.7) * size, (gy + 0.15 + r.random() * 0.7) * size, 0.75 + r.random() * 0.5)
            return pts[(gx, gy)]
        for y in range(Y0, Y1):
            for x in range(X0, X1):
                gx, gy = x // size, y // size
                best = second = 1e9; tone = 1.0
                for ax in (gx - 1, gx, gx + 1):
                    for ay in (gy - 1, gy, gy + 1):
                        px, py, t = pt(ax, ay)
                        dd = ((px - x) ** 2 + (py - y) ** 2) ** 0.5
                        if dd < best:
                            second, best, tone = best, dd, t
                        elif dd < second:
                            second = dd
                edge = second - best
                if edge < thin:
                    c = line
                    if glow:
                        self.lit.putpixel((x, y), shade(line, glow)[:3] + (255,))
                else:
                    c = shade(dark, tone * (0.8 if edge < thin * 2 else 1.0) * (0.92 + self.rnd.random() * 0.16))
                self.img.putpixel((x, y), tuple(c[:3]) + (255,))
    def px(self, box, colour, glow=0.0):
        x0, y0, w, h = box; k = self.k
        ImageDraw.Draw(self.img).rectangle([int(x0 * k), int(y0 * k), int((x0 + w) * k) - 1, int((y0 + h) * k) - 1], fill=tuple(colour) + (255,))
        if glow:
            ImageDraw.Draw(self.lit).rectangle([int(x0 * k), int(y0 * k), int((x0 + w) * k) - 1, int((y0 + h) * k) - 1], fill=shade(colour, glow)[:3] + (255,))
    def teeth(self, box, down=True):
        """A row of fangs along the top or the bottom edge of a side."""
        x0, y0, w, h = box; k = self.k; d = ImageDraw.Draw(self.img)
        n = max(2, int(w * k // 6))
        for i in range(n):
            xa = x0 * k + i * (w * k) / n; xb = xa + (w * k) / n; mid = (xa + xb) / 2; tall = min(h * k * 0.6, 7)
            if down:
                d.polygon([(xa + 1, y0 * k), (xb - 1, y0 * k), (mid, y0 * k + tall)], fill=(240, 244, 250, 255))
            else:
                d.polygon([(xa + 1, (y0 + h) * k - 1), (xb - 1, (y0 + h) * k - 1), (mid, (y0 + h) * k - 1 - tall)], fill=(240, 244, 250, 255))
    def membrane(self, top, bottom, colour, bone, fingers):
        """A wing's skin, seen from above and from below: finger bones fanning across it and a ragged trailing edge."""
        k = self.k
        for (x0, y0, w, h) in (top, bottom):
            self.fur((x0, y0, w, h), colour, 0.12, 0.25)
            d = ImageDraw.Draw(self.img)
            for f in fingers:
                d.line([(x0 * k, y0 * k + 2), ((x0 + w * f[0]) * k, (y0 + h * f[1]) * k)], fill=tuple(bone) + (255,), width=max(2, k))
            n = max(3, int(w // 5))
            for i in range(n):   # bites out of the trailing edge
                cx = (x0 + (i + 0.5) * w / n) * k; r = w * k / n * 0.46
                d.ellipse([cx - r, (y0 + h) * k - r * 0.9, cx + r, (y0 + h) * k + r * 0.9], fill=(0, 0, 0, 0))
    def save(self, name):
        save(self.img, A + 'textures/entity/%s.png' % name); save(self.lit, A + 'textures/entity/%s_glow.png' % name)

def calamity_hide():
    """Black plates netted with blue light, a paler belly, white mane, pale blue wings: after the picture the owner sent."""
    H = Hide(256, 256, 2, 'calamity')
    dark, line, belly, belly_line = (14, 17, 40), (58, 92, 186), (58, 84, 160), (120, 160, 235)
    H.cells((0, 0, 256, 150), dark, line, 13, 0.55, 0.8)
    H.cells(faces(0, 0, 14, 12, 28)['bottom'], belly, belly_line, 9, 0.3)
    H.cells(faces(0, 40, 16, 14, 12)['bottom'], belly, belly_line, 9, 0.3)
    for n, (u, v, w) in enumerate(((0, 106, 8), (48, 106, 6), (92, 106, 4), (132, 106, 3))):
        H.cells(faces(u, v, w, w, 14)['bottom'], belly, belly_line, 9, 0.3)
    H.cells(faces(0, 66, 8, 8, 10)['bottom'], belly, belly_line, 9, 0.3)
    H.cells(faces(40, 66, 7, 7, 10)['bottom'], belly, belly_line, 9, 0.3)
    H.fur((50, 86, 14, 15), (236, 240, 250), 0.1, 0.35)          # the mane
    H.fur((66, 86, 12, 10), (10, 13, 32), 0.2)                   # spines
    for i in range(22):                                          # horns: dark at the root, pale at the tip
        t = i / 21.0
        H.px((148 + i, 66, 1, 11), tuple(int(a + (b - a) * t) for a, b in zip((24, 28, 56), (205, 220, 248))))
    head, snout, jaw = faces(80, 66, 9, 7, 8), faces(116, 66, 6, 4, 8), faces(0, 86, 6, 2, 15)
    for side, x in ((head['right'], head['right'][0] + 5), (head['left'], head['left'][0] + 1)):
        H.px((x - 0.5, side[1] + 1.5, 3, 2), (10, 12, 28))
        H.px((x, side[1] + 2, 2, 1), (215, 245, 255), 1.0)        # eyes
    H.px(jaw['top'], (40, 120, 255), 0.9)                        # the fire in its throat
    H.px(snout['bottom'], (40, 120, 255), 0.9)
    for side in (snout['right'], snout['left']):
        H.teeth((side[0], side[1] + side[3] - 1.5, side[2], 1.5), down=False)
    for side in (jaw['right'], jaw['left']):
        H.teeth((side[0], side[1], side[2], 2), down=True)
    wing, bone = (118, 150, 222), (16, 20, 48)
    H.fur((0, 150, 256, 106), bone, 0.2)                         # arms of the wings, and the edges of their skin
    inner, outer = faces(0, 160, 22, 1, 24), faces(0, 190, 30, 1, 26)
    H.membrane(inner['top'], inner['bottom'], wing, bone, ((0.5, 1.0), (1.0, 0.75)))
    H.membrane(outer['top'], outer['bottom'], wing, bone, ((0.35, 1.0), (0.75, 1.0), (1.0, 0.6)))
    H.save('calamity_dragon')

def hellfang_hide():
    """Slate-blue fur, a white mane and muzzle, yellow eyes, one golden horn, green bindings on its legs."""
    H = Hide(128, 64, 4, 'hellfang')
    slate, white, navy = (64, 68, 110), (238, 240, 248), (40, 44, 86)
    H.fur((0, 0, 128, 64), slate, 0.16, 0.12)
    H.fur(faces(0, 0, 8, 8, 16)['bottom'], (150, 154, 185), 0.12, 0.3)
    H.fur((48, 0, 42, 21), white, 0.08, 0.1)                      # the mane
    head = faces(0, 24, 7, 7, 6)
    H.fur(head['top'], navy, 0.14, 0.2)
    for name in ('right', 'left', 'front'):
        x0, y0, w, h = head[name]
        H.fur((x0, y0, w, 3), navy, 0.14, 0.2); H.fur((x0, y0 + 3, w, h - 3), white, 0.08, 0.2)
    fx, fy = head['front'][0], head['front'][1]
    for ex in (fx + 1, fx + 5):
        H.px((ex, fy + 2, 1, 1), (255, 214, 40), 1.0); H.px((ex + 0.35, fy + 2.2, 0.3, 0.7), (10, 10, 10))
    H.fur((26, 24, 16, 7), (226, 229, 240), 0.08)                 # muzzle
    nose = faces(26, 24, 4, 3, 4)['front']
    H.px((nose[0] + 1, nose[1], 2, 1), (20, 20, 30))
    for side in (faces(26, 24, 4, 3, 4)['right'], faces(26, 24, 4, 3, 4)['left']):
        H.teeth((side[0], side[1] + 2, side[2], 1), down=False)
    H.fur((44, 24, 6, 4), navy, 0.14)                             # ears
    for i in range(6):                                            # horn: banded gold
        H.px((52, 24 + i, 4, 1), (222, 180, 78) if i % 2 == 0 else (176, 132, 50), 0.35)
    wrap = faces(72, 24, 3, 4, 3)
    H.fur((72, 24, 12, 7), (122, 160, 98), 0.1)                   # the bindings
    for name in ('right', 'left', 'front', 'back'):
        x0, y0, w, h = wrap[name]
        for band in (1, 2):
            H.px((x0, y0 + band - 0.1, w, 0.2), (84, 116, 66))
        H.fur((x0, y0 + 3, w, 1), (232, 234, 242), 0.08)          # paws
    H.fur(wrap['bottom'], (232, 234, 242), 0.08)
    H.fur((30, 40, 16, 8), white, 0.08, 0.3)                      # the tip of the tail
    H.fur((50, 40, 16, 5), (226, 229, 240), 0.08)                 # jaw
    H.px(faces(50, 40, 4, 1, 4)['top'], (150, 40, 50))
    H.save('hellfang')

def reaver_hide():
    """Deep navy above and pale below, like a shark; white burning eyes with a trail behind them; teal wings."""
    H = Hide(128, 128, 4, 'reaver')
    navy, pale, line = (26, 36, 92), (150, 176, 218), (44, 62, 132)
    H.cells((0, 0, 128, 80), navy, line, 14)
    body = faces(0, 0, 10, 8, 22)
    H.fur(body['bottom'], pale, 0.1, 0.2)
    for name in ('right', 'left'):
        x0, y0, w, h = body[name]
        H.fur((x0, y0 + h - 2.5, w, 2.5), pale, 0.1, 0.2)
    head, jaw = faces(0, 30, 11, 7, 9), faces(40, 30, 10, 2, 8)
    for name, front in (('right', True), ('left', False)):
        x0, y0, w, h = head[name]
        ex = x0 + w - 4 if front else x0 + 1
        H.px((x0, y0 + 2.2, w, 0.6), (120, 200, 255), 0.6)        # the trail its eye leaves
        H.px((ex, y0 + 1.5, 3, 2), (240, 250, 255), 1.0)          # the eye
        H.teeth((x0, y0 + h - 1.5, w, 1.5), down=False)
    H.teeth((head['front'][0], head['front'][1] + 5.5, 11, 1.5), down=False)
    H.fur((40, 30, 36, 10), pale, 0.1)
    H.px(jaw['top'], (120, 24, 40))
    for name in ('right', 'left', 'front'):
        x0, y0, w, h = jaw[name]
        H.teeth((x0, y0, w, 2), down=True)
    H.fur((60, 48, 36, 7), (36, 96, 140), 0.12)                   # the fluke
    H.fur((0, 64, 18, 13), (16, 22, 60), 0.15)                    # the back fin
    teal, bone = (44, 112, 156), (14, 20, 54)
    H.fur((0, 80, 128, 48), bone, 0.2)
    inner, outer = faces(0, 80, 20, 1, 14), faces(0, 96, 16, 1, 12)
    H.membrane(inner['top'], inner['bottom'], teal, bone, ((0.5, 1.0), (1.0, 0.8)))
    H.membrane(outer['top'], outer['bottom'], teal, bone, ((0.4, 1.0), (0.85, 1.0)))
    H.save('sky_reaver')

calamity_hide(); hellfang_hide(); reaver_hide()

# ---- items: each a drawing on a flat background, cut out and brought down to 64 pixels ----
def cut_out(name, size=64):
    im = Image.open(ART + name + '.png').convert('RGB')
    bg = background_mask(im)
    w, h = im.size
    out = im.convert('RGBA')
    px = out.load()
    xs, ys = [], []
    for y in range(h):
        for x in range(w):
            if bg[y * w + x]:
                px[x, y] = (0, 0, 0, 0)
            else:
                xs.append(x); ys.append(y)
    out = out.crop((min(xs), min(ys), max(xs) + 1, max(ys) + 1))
    side = max(out.size)
    square = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    square.paste(out, ((side - out.size[0]) // 2, (side - out.size[1]) // 2))
    small = square.resize((size, size), Image.LANCZOS)
    alpha = small.getchannel('A').point(lambda a: 255 if a > 110 else 0)   # a hard edge, as the game's own items have
    small.putalpha(alpha)
    return small

TOOLS = ('demonite_sword', 'demonite_pickaxe', 'demonite_axe', 'demonite_shovel', 'demonite_hoe')
ARMOUR = ('demonite_helmet', 'demonite_chestplate', 'demonite_leggings', 'demonite_boots')
for name in TOOLS + ARMOUR:
    save(cut_out(name), A + 'textures/item/%s.png' % name)

def armour_layer(legs):
    """What demonite armour looks like when worn: the game's own armour layout (a body 64 squares by 32), painted as
    plates of dark crimson crystal with glowing seams. Drawn at four times the size."""
    k = 4
    rnd = random.Random('armour' + str(legs))
    img = Image.new('RGBA', (64 * k, 32 * k), (0, 0, 0, 0))
    plate, dark, glow, metal = (150, 18, 30), (70, 6, 14), (255, 70, 70), (34, 30, 38)
    boxes = [(0, 16, 16, 32), (16, 16, 40, 32)] if legs else [(0, 0, 32, 16), (16, 16, 40, 32), (40, 16, 56, 32), (0, 16, 16, 32)]
    for x0, y0, x1, y1 in boxes:
        for y in range(y0 * k, y1 * k):
            for x in range(x0 * k, x1 * k):
                seam = (x + y // 3) % (6 * k) < 2 or y % (5 * k) < 2
                edge = y - y0 * k < 3 or y1 * k - y <= 3
                c = metal if edge else glow if seam and rnd.random() < 0.5 else dark if seam else shade(plate, 0.8 + rnd.random() * 0.4)[:3]
                img.putpixel((x, y), tuple(c) + (255,))
    return img

save(armour_layer(False), A + 'textures/models/armor/demonite_layer_1.png')
save(armour_layer(True), A + 'textures/models/armor/demonite_layer_2.png')

for name in ('demonite', 'demon_horn', 'demon_core', 'primordial_sigil', 'primordial_heart', 'abyssal_blade'):
    save(cut_out(name), A + 'textures/item/%s.png' % name)

# ---- blocks: drawings of the surface, brought down to 64 pixels ----
def tile(name):
    return Image.open(ART + name + '.png').convert('RGBA').resize((64, 64), Image.LANCZOS)

save(tile('demon_altar_side'), A + 'textures/block/demon_altar_side.png')
save(tile('demon_altar_top'), A + 'textures/block/demon_altar_top.png')
save(Image.eval(tile('demon_altar_side').convert('RGB'), lambda v: v * 2 // 3).convert('RGBA'), A + 'textures/block/demon_altar_bottom.png')
save(tile('aura_crystal'), A + 'textures/block/aura_crystal.png')
STONES = ('abyss_stone', 'abyss_bricks', 'abyss_tiles', 'demon_lantern', 'quest_board', 'plaster', 'demonite_ore', 'aura_moss', 'ember_stone', 'grave_soil', 'spirit_crystal')
PLANTS = ('soulbloom', 'emberthorn', 'abyss_grass')
for name in STONES:
    save(tile(name), A + 'textures/block/%s.png' % name)

def plant(name):
    """A plant drawing, cut out and stood on the bottom edge of its square."""
    im = cut_out(name, 256)
    box = im.getbbox()
    grown = im.crop(box)
    scale = min(64 / grown.size[0], 64 / grown.size[1])
    grown = grown.resize((max(1, int(grown.size[0] * scale)), max(1, int(grown.size[1] * scale))), Image.LANCZOS)
    out = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
    out.paste(grown, ((64 - grown.size[0]) // 2, 64 - grown.size[1]))
    out.putalpha(out.getchannel('A').point(lambda a: 255 if a > 110 else 0))
    return out

for name in PLANTS:
    save(plant(name), A + 'textures/block/%s.png' % name)

# The Nether's own blocks repainted. They go in with the mod's own pictures (under the game's name for each), so they are
# simply there for everyone who has the mod; a resource pack a player adds on top still wins. (Until 1.6.1 they were a
# separate pack inside the mod that was meant to switch itself on, and never did.)
import glob
MC = R + 'assets/minecraft/textures/block/'
for path in sorted(glob.glob(ART + 'vanilla_*.png')):
    name = os.path.basename(path)[len('vanilla_'):-4]
    if name not in ('magma', 'lava'):
        save(tile('vanilla_' + name), MC + name + '.png')

def strip(frames, path, frametime, interpolate=False):
    """An animated block picture: its frames one under another, and the small file that tells the game how fast to play them."""
    w, h = frames[0].size
    out = Image.new('RGBA', (w, h * len(frames)))
    for i, frame in enumerate(frames):
        out.paste(frame, (0, i * h))
    save(out, path)
    put(path + '.mcmeta', {'animation': {'frametime': frametime, 'interpolate': interpolate}})

def scrolled(im, dx, dy):
    w, h = im.size
    out = Image.new('RGBA', (w, h))
    for ox in (dx % w - w, dx % w):
        for oy in (dy % h - h, dy % h):
            out.paste(im, (ox, oy))
    return out

if os.path.exists(ART + 'vanilla_lava.png'):
    # Lava: one drawing, made to move by sliding it (and brightening it in a slow wave), so that the last frame runs into the first.
    lava = tile('vanilla_lava')
    def glow(im, k):
        return Image.eval(im.convert('RGB'), lambda v: min(255, int(v * k))).convert('RGBA')
    import math
    still = [glow(scrolled(lava, i * 4, i * 2 * 2), 1.0 + 0.08 * math.sin(i / 16 * 2 * math.pi)) for i in range(16)]
    strip(still, MC + 'lava_still.png', 3, True)
    big = Image.new('RGBA', (128, 128))
    for ox in (0, 64):
        for oy in (0, 64):
            big.paste(lava, (ox, oy))
    strip([scrolled(big, 0, i * 8) for i in range(16)], MC + 'lava_flow.png', 2)
if os.path.exists(ART + 'vanilla_magma.png'):
    magma = tile('vanilla_magma').convert('RGB')
    strip([Image.eval(magma, lambda v, k=k: min(255, int(v * k))).convert('RGBA') for k in (0.9, 1.05, 1.2, 1.05)], MC + 'magma.png', 10, True)

# ---- the mod's icon: the demon lord's face ----
lord = View(ART + 'abyssal_primordial_front.png')
save(lord.cut(-5, 0, 5, 10, 32, 32).resize((128, 128), Image.NEAREST), A + 'icon.png')

# ---- models, block states, names ----
RANKS = [('imp', 'Imp'), ('shade', 'Shade'), ('lesser_demon', 'Lesser Demon'), ('greater_demon', 'Greater Demon'),
         ('abyss_knight', 'Abyss Knight'), ('arch_demon', 'Arch Demon'),
         ('primordial_violet', 'Violet Primordial'), ('primordial_verdant', 'Verdant Primordial'), ('primordial_azure', 'Azure Primordial'),
         ('primordial_amber', 'Amber Primordial'), ('primordial_pearl', 'Pearl Primordial'), ('primordial_onyx', 'Onyx Primordial'),
         ('primordial_crimson', 'Crimson Primordial'), ('abyssal_primordial', 'Abyssal Primordial')]
for name in ('demonite', 'demon_horn', 'demon_core', 'primordial_sigil', 'primordial_heart'):
    put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':item/' + name}})
put(A + 'models/item/abyssal_blade.json', {'parent': 'minecraft:item/handheld', 'textures': {'layer0': NS + ':item/abyssal_blade'}})
for name in TOOLS:
    put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/handheld', 'textures': {'layer0': NS + ':item/' + name}})
for name in ARMOUR:
    put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':item/' + name}})
# How demonite gear is made: the game's own shapes, with demonite where diamonds would go.
SHAPES = {'sword': ['#', '#', '/'], 'pickaxe': ['###', ' / ', ' / '], 'axe': ['##', '#/', ' /'], 'shovel': ['#', '/', '/'], 'hoe': ['##', ' /', ' /'],
          'helmet': ['###', '# #'], 'chestplate': ['# #', '###', '###'], 'leggings': ['###', '# #', '# #'], 'boots': ['# #', '# #']}
for kind, pattern in SHAPES.items():
    key = {'#': {'item': NS + ':demonite'}}
    if any('/' in row for row in pattern):
        key['/'] = {'item': 'minecraft:blaze_rod'}
    put(D + 'recipe/demonite_%s.json' % kind, {'type': 'minecraft:crafting_shaped', 'category': 'equipment', 'pattern': pattern, 'key': key,
                                              'result': {'id': NS + ':demonite_' + kind, 'count': 1}})
# The demonite achievements. Nothing in the game can complete one by itself ("impossible"): Achievements.java grants them,
# which is how it knows when to have them announced.
ACHIEVE = [  # name, picture, kind, title, what it says, what it comes after
    ('demonite', 'demonite', 'task', 'Demon Stone', 'Find demonite, the rarest thing in the Nether\'s rock', None),
    ('tool', 'demonite_pickaxe', 'task', 'Forged in the Abyss', 'Make a tool of demonite', 'demonite'),
    ('sword', 'demonite_sword', 'goal', 'Edge of the Abyss', 'Make the demonite sword', 'tool'),
    ('armour', 'demonite_chestplate', 'task', 'Demon Plate', 'Make a piece of demonite armour', 'demonite'),
    ('full_set', 'demonite_helmet', 'challenge', 'Master of the Demon Ore', 'Have a full suit of demonite armour', 'armour'),
    ('everything', 'demonite_ore', 'challenge', 'Nothing Left to Dig For', 'Have every tool and every piece of armour of demonite', 'full_set'),
]
ACHIEVE_NAMES = {}
for name, icon, frame, title, text, after in ACHIEVE:
    ACHIEVE_NAMES['advancements.psycho_nether.demonite.%s.title' % name] = title
    ACHIEVE_NAMES['advancements.psycho_nether.demonite.%s.description' % name] = text
    entry = {'display': {'icon': {'id': NS + ':' + icon}, 'title': {'translate': 'advancements.psycho_nether.demonite.%s.title' % name},
                         'description': {'translate': 'advancements.psycho_nether.demonite.%s.description' % name},
                         'frame': frame, 'show_toast': True, 'announce_to_chat': True, 'hidden': False},
             'criteria': {'earned': {'trigger': 'minecraft:impossible'}}}
    if after:
        entry['parent'] = NS + ':demonite/' + after
    else:
        entry['display']['background'] = NS + ':textures/block/abyss_bricks.png'
    put(D + 'advancement/demonite/%s.json' % name, entry)
# So that they can be enchanted like any other gear.
for tag, kind in (('swords', 'sword'), ('pickaxes', 'pickaxe'), ('axes', 'axe'), ('shovels', 'shovel'), ('hoes', 'hoe'),
                  ('head_armor', 'helmet'), ('chest_armor', 'chestplate'), ('leg_armor', 'leggings'), ('foot_armor', 'boots')):
    put(R + 'data/minecraft/tags/item/%s.json' % tag, {'replace': False, 'values': [NS + ':demonite_' + kind]})
for rid in [r for r, _ in RANKS] + ['citizen', 'guard', 'abyss_dragon', 'calamity_dragon', 'hellfang', 'sky_reaver']:
    put(A + 'models/item/%s_spawn_egg.json' % rid, {'parent': 'minecraft:item/template_spawn_egg'})
put(A + 'models/block/aura_crystal.json', {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + ':block/aura_crystal'}})
put(A + 'models/block/demon_altar.json', {'parent': 'minecraft:block/cube_bottom_top', 'textures': {
    'top': NS + ':block/demon_altar_top', 'side': NS + ':block/demon_altar_side', 'bottom': NS + ':block/demon_altar_bottom'}})
for name in STONES:
    put(A + 'models/block/%s.json' % name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': NS + ':block/' + name}})
for name in PLANTS:
    put(A + 'models/block/%s.json' % name, {'parent': 'minecraft:block/cross', 'render_type': 'minecraft:cutout', 'textures': {'cross': NS + ':block/' + name}})
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': NS + ':block/' + name}}})
    put(A + 'models/item/%s.json' % name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': NS + ':block/' + name}})
for name in ('aura_crystal', 'demon_altar') + STONES:
    put(A + 'blockstates/%s.json' % name, {'variants': {'': {'model': NS + ':block/' + name}}})
    put(A + 'models/item/%s.json' % name, {'parent': NS + ':block/' + name})

lang = {'itemGroup.psycho_nether': 'Psycho Nether',
        'item.psycho_nether.demon_horn': 'Demon Horn', 'item.psycho_nether.demon_core': 'Demon Core',
        'item.psycho_nether.primordial_heart': 'Primordial Heart', 'item.psycho_nether.primordial_sigil': 'Primordial Sigil', 'item.psycho_nether.abyssal_blade': 'Abyssal Blade',
        'block.psycho_nether.abyss_stone': 'Abyss Stone', 'block.psycho_nether.abyss_bricks': 'Abyss Bricks', 'block.psycho_nether.abyss_tiles': 'Abyss Tiles',
        'block.psycho_nether.demon_lantern': 'Demon Lantern', 'block.psycho_nether.soulbloom': 'Soulbloom', 'block.psycho_nether.emberthorn': 'Emberthorn',
        'block.psycho_nether.demon_altar': 'Demon Altar', 'block.psycho_nether.aura_crystal': 'Aura Crystal',
        'biome.psycho_nether.abyssal_wastes': 'Abyssal Wastes', 'biome.psycho_nether.aura_hollows': 'Aura Hollows',
        'biome.psycho_nether.fallen_boneyard': 'Boneyard of the Fallen'}
lang.update({'entity.psycho_nether.guard': 'Capital Guard', 'item.psycho_nether.guard_spawn_egg': 'Capital Guard Spawn Egg', 'block.psycho_nether.quest_board': 'Quest Board', 'block.psycho_nether.plaster': 'Timbered Plaster', 'block.psycho_nether.demonite_ore': 'Demonite Ore', 'item.psycho_nether.demonite': 'Demonite', 'item.psycho_nether.demonite_sword': 'Demonite Sword', 'item.psycho_nether.demonite_pickaxe': 'Demonite Pickaxe',
        'item.psycho_nether.demonite_axe': 'Demonite Axe', 'item.psycho_nether.demonite_shovel': 'Demonite Shovel', 'item.psycho_nether.demonite_hoe': 'Demonite Hoe',
        'item.psycho_nether.demonite_helmet': 'Demonite Helmet', 'item.psycho_nether.demonite_chestplate': 'Demonite Chestplate',
        'item.psycho_nether.demonite_leggings': 'Demonite Leggings', 'item.psycho_nether.demonite_boots': 'Demonite Boots', 'block.psycho_nether.aura_moss': 'Aura Moss',
        'block.psycho_nether.ember_stone': 'Ember Stone', 'block.psycho_nether.grave_soil': 'Grave Soil', 'block.psycho_nether.spirit_crystal': 'Spirit Crystal',
        'block.psycho_nether.abyss_grass': 'Abyss Grass',
             'entity.psycho_nether.citizen': 'Citizen of the Capital', 'item.psycho_nether.citizen_spawn_egg': 'Citizen Spawn Egg',
             'entity.psycho_nether.abyss_dragon': 'Abyss Dragon', 'item.psycho_nether.abyss_dragon_spawn_egg': 'Abyss Dragon Spawn Egg',
             'entity.psycho_nether.calamity_dragon': 'Calamity Dragon', 'item.psycho_nether.calamity_dragon_spawn_egg': 'Calamity Dragon Spawn Egg',
             'entity.psycho_nether.hellfang': 'Hellfang', 'item.psycho_nether.hellfang_spawn_egg': 'Hellfang Spawn Egg',
             'entity.psycho_nether.sky_reaver': 'Sky Reaver', 'item.psycho_nether.sky_reaver_spawn_egg': 'Sky Reaver Spawn Egg'})
for rid, title in RANKS:
    lang['entity.psycho_nether.' + rid] = title
    lang['item.psycho_nether.%s_spawn_egg' % rid] = title + ' Spawn Egg'
# What the demons say (make_sounds.py has the lines): shown as subtitles, and above the hotbar for the great demons.
import sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_sounds
TITLES = dict(RANKS + [('abyss_dragon', 'Abyss Dragon'), ('citizen_smith', 'Smith'), ('citizen_merchant', 'Merchant'), ('citizen_alchemist', 'Alchemist'), ('guard', 'Capital Guard'), ('world_voice', 'A voice')])
for biome in make_sounds.AMBIENCE:
    lang['subtitles.psycho_nether.ambient.' + biome] = 'The air of the Nether'
for rid, lines in make_sounds.LINES.items():
    for moment, (japanese, meaning) in lines.items():
        key = 'subtitles.psycho_nether.voice.%s.%s' % (rid, moment)
        lang[key] = '%s: "%s"' % (TITLES[rid], meaning)
        lang[key + '.said'] = '\u300c%s\u300d %s' % (japanese.split('] ')[-1] if japanese.count('[') == 1 else ''.join(part.split('] ')[-1] for part in japanese.split('[') if part), meaning)
for effect, (_, _, subtitle) in make_sounds.EFFECTS.items():
    lang['subtitles.psycho_nether.sfx.' + effect] = subtitle
# A follower of one of the seven colours is named after it: "Crimson Shade".
lang['faction.psycho_nether.follower'] = '%s %s'
for colour in ('violet', 'verdant', 'azure', 'amber', 'pearl', 'onyx', 'crimson'):
    lang['faction.psycho_nether.' + colour] = colour.capitalize()
lang.update(ACHIEVE_NAMES)
put(A + 'lang/en_us.json', lang)

# ---- drops ----
def entry(item, lo=1, hi=1, weight=None, chance=None):
    e = {'type': 'minecraft:item', 'name': item}
    if (lo, hi) != (1, 1):
        e['functions'] = [{'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': lo, 'max': hi}}]
    if weight:
        e['weight'] = weight
    if chance is not None:
        e['conditions'] = [{'condition': 'minecraft:random_chance', 'chance': chance}]
    return e

def table(kind, *pools):
    return {'type': kind, 'pools': [{'rolls': p[0], 'entries': p[1]} for p in pools]}

H, C = NS + ':demon_horn', NS + ':demon_core'
drops = {
    'imp': [(1, [entry(H, chance=0.25)])],
    'shade': [(1, [entry(H, chance=0.3)]), (1, [entry('minecraft:ender_pearl', chance=0.2)])],
    'lesser_demon': [(1, [entry(H, 0, 2)]), (1, [entry('minecraft:blaze_powder', 0, 2)])],
    'greater_demon': [(1, [entry(H, 1, 3)]), (1, [entry('minecraft:gold_ingot', 1, 4)]), (1, [entry('minecraft:netherite_scrap', chance=0.1)])],
    'abyss_knight': [(1, [entry(H, 2, 4)]), (1, [entry('minecraft:diamond', 2, 5)]), (1, [entry('minecraft:netherite_scrap', 1, 2)])],
    'arch_demon': [(1, [entry(C)]), (1, [entry(H, 2, 5)]), (1, [entry('minecraft:netherite_scrap', 1, 2)]), (1, [entry('minecraft:gold_block', 1, 3)])],
    'abyssal_primordial': [(1, [entry(NS + ':primordial_heart')]), (1, [entry(NS + ':abyssal_blade')]), (1, [entry('minecraft:nether_star')]),
                           (1, [entry('minecraft:netherite_ingot', 2, 4)]), (1, [entry(C, 1, 2)]), (1, [entry(H, 6, 12)])],
}
for rid, _ in RANKS[6:13]:   # each of the seven colours: its sigil, and treasure
    drops[rid] = [(1, [entry(NS + ':primordial_sigil')]), (1, [entry('minecraft:netherite_ingot', 1, 2)]), (1, [entry('minecraft:diamond', 3, 8)]), (1, [entry(C, 0, 1)]), (1, [entry(H, 4, 8)])]
drops['abyss_dragon'] = [(1, [entry(NS + ':primordial_sigil', 1, 2)]), (1, [entry('minecraft:nether_star', 1, 2)]), (1, [entry('minecraft:netherite_ingot', 4, 8)]),
                         (1, [entry(C, 2, 4)]), (1, [entry('minecraft:diamond_block', 2, 5)]), (1, [entry(H, 8, 16)])]
drops['calamity_dragon'] = [(1, [entry(NS + ':primordial_sigil', 2, 3)]), (1, [entry('minecraft:nether_star', 3, 5)]), (1, [entry('minecraft:netherite_ingot', 8, 16)]),
                            (1, [entry(NS + ':demonite', 6, 12)]), (1, [entry(C, 4, 8)]), (1, [entry('minecraft:diamond_block', 6, 10)]), (1, [entry(H, 16, 32)])]
drops['hellfang'] = [(1, [entry('minecraft:bone', 1, 3)]), (1, [entry('minecraft:leather', 0, 2)]), (1, [entry(H, 0, 1)])]
drops['sky_reaver'] = [(1, [entry('minecraft:phantom_membrane', 1, 3)]), (1, [entry(H, 1, 2)]), (1, [entry('minecraft:prismarine_crystals', 0, 3)])]
for rid, pools in drops.items():
    put(D + 'loot_table/entities/%s.json' % rid, table('minecraft:entity', *pools))
put(D + 'loot_table/blocks/aura_crystal.json', table('minecraft:block', (1, [entry(NS + ':aura_crystal')])))
for name in STONES + PLANTS:
    if name == 'demonite_ore':   # the ore gives demonite (more with Fortune), or itself to a silk-touch tool
        silk = {'condition': 'minecraft:match_tool', 'predicate': {'predicates': {'minecraft:enchantments': [{'enchantments': 'minecraft:silk_touch', 'levels': {'min': 1}}]}}}
        put(D + 'loot_table/blocks/demonite_ore.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:alternatives', 'children': [
            {'type': 'minecraft:item', 'name': NS + ':demonite_ore', 'conditions': [silk]},
            {'type': 'minecraft:item', 'name': NS + ':demonite', 'functions': [
                {'function': 'minecraft:apply_bonus', 'enchantment': 'minecraft:fortune', 'formula': 'minecraft:ore_drops'},
                {'function': 'minecraft:explosion_decay'}]}]}]}]})
        continue
    put(D + 'loot_table/blocks/%s.json' % name, table('minecraft:block', (1, [entry(NS + ':' + name)])))
put(R + 'data/minecraft/tags/block/mineable/pickaxe.json', {'replace': False, 'values': [NS + ':aura_crystal'] + [NS + ':' + n for n in STONES if n not in ('aura_moss', 'grave_soil')]})
put(R + 'data/minecraft/tags/block/mineable/shovel.json', {'replace': False, 'values': [NS + ':grave_soil']})
put(R + 'data/minecraft/tags/block/mineable/hoe.json', {'replace': False, 'values': [NS + ':aura_moss']})
put(R + 'data/minecraft/tags/block/needs_diamond_tool.json', {'replace': False, 'values': [NS + ':demonite_ore']})
common = [entry('minecraft:gold_ingot', 1, 5, 10), entry('minecraft:gold_nugget', 4, 16, 10), entry('minecraft:quartz', 3, 9, 8), entry(H, 1, 3, 10),
          entry('minecraft:blaze_rod', 1, 3, 6), entry('minecraft:ender_pearl', 1, 3, 5), entry('minecraft:obsidian', 2, 6, 6),
          entry('minecraft:crying_obsidian', 1, 4, 5), entry('minecraft:golden_apple', 1, 1, 3), entry('minecraft:diamond', 1, 3, 4),
          entry(NS + ':aura_crystal', 1, 4, 6), entry('minecraft:experience_bottle', 2, 6, 5)]
rare = [entry('minecraft:netherite_scrap', 1, 2, 8), entry('minecraft:diamond', 2, 6, 10), entry('minecraft:enchanted_golden_apple', 1, 1, 2),
        entry('minecraft:ancient_debris', 1, 2, 6), entry('minecraft:gold_block', 1, 3, 8), entry(C, 1, 1, 2), entry('minecraft:netherite_upgrade_smithing_template', 1, 1, 3),
        entry('minecraft:totem_of_undying', 1, 1, 2)]
put(D + 'loot_table/chests/demon_tower.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 4, 'max': 7}, common), (1, [dict(e, weight=e.get('weight', 1)) for e in rare[:5]] + [{'type': 'minecraft:empty', 'weight': 30}])))
put(D + 'loot_table/chests/sanctum.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 5, 'max': 8}, common), (1, rare[:5] + [{'type': 'minecraft:empty', 'weight': 15}])))
put(D + 'loot_table/chests/sanctum_treasure.json', table('minecraft:chest', ({'type': 'minecraft:uniform', 'min': 4, 'max': 6}, common), ({'type': 'minecraft:uniform', 'min': 3, 'max': 5}, rare)))

# ---- Tensura: EP and skills for every demon, and its tags ----
# (Tensura's own format, read from tensura-fabric 2.0.1.5; the skill ids are Tensura's.)
SENSE, RES = 'tensura:magic_sense', 'tensura:magic_resistance'
EP = {  # magicule, aura, spiritual health, skills. Magicule + aura is the EP in Rank.java.
    'imp': (1300, 200, 40, [SENSE]),
    'shade': (3600, 400, 80, [SENSE, 'tensura:shadow_motion', 'tensura:darkness_attack_resistance']),
    'lesser_demon': (8000, 1000, 200, [SENSE, RES, 'tensura:black_flame']),
    'greater_demon': (52000, 8000, 400, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion']),
    'abyss_knight': (60000, 90000, 1500, [SENSE, 'tensura:gravity_manipulation', 'tensura:haki', 'tensura:physical_attack_resistance', 'tensura:pain_resistance']),
    'arch_demon': (200000, 50000, 2000, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion', 'tensura:summon_daemon', 'tensura:haki']),
    'abyssal_primordial': (1200000, 300000, 4000, [SENSE, RES, 'tensura:black_flame', 'tensura:black_lightning', 'tensura:shadow_motion', 'tensura:gravity_manipulation',
                                                   'tensura:demon_lord_haki', 'tensura:hellfire', 'tensura:darkness_cannon', 'tensura:thought_acceleration']),
}
DARK = [SENSE, RES, 'tensura:demon_lord_haki', 'tensura:thought_acceleration']
SKILL = {'F': 'tensura:black_flame', 'L': 'tensura:black_lightning', 'S': 'tensura:shadow_motion', 'G': 'tensura:gravity_manipulation',
         'M': 'tensura:summon_daemon', 'C': 'tensura:darkness_cannon', 'H': 'tensura:hellfire'}
for rid, total, has in (('primordial_violet', 600000, 'SMH'), ('primordial_verdant', 650000, 'FM'), ('primordial_azure', 700000, 'LSM'), ('primordial_amber', 800000, 'FGC'),
                        ('primordial_pearl', 900000, 'FLH'), ('primordial_onyx', 1000000, 'FSC'), ('primordial_crimson', 1200000, 'FLSGC')):
    EP[rid] = (total * 4 // 5, total // 5, 3500, DARK + [SKILL[c] for c in has])
EP['abyss_dragon'] = (2400000, 600000, 6000, DARK + ['tensura:black_flame', 'tensura:gravity_flight', 'tensura:ultraspeed_regeneration', 'tensura:flame_attack_nullification'])
EP['calamity_dragon'] = (9600000, 2400000, 12000, DARK + ['tensura:gravity_flight', 'tensura:ultraspeed_regeneration', 'tensura:flame_attack_nullification'])
EP['hellfang'] = (24000, 6000, 300, [])
EP['sky_reaver'] = (96000, 24000, 900, ['tensura:gravity_flight'])
for rid, (magicule, aura, spirit, skills) in EP.items():
    put(D + 'entity_existence/%s.json' % rid, {'type': NS + ':' + rid, 'abilities': skills, 'max_aura': aura, 'max_magicule': magicule,
                                              'min_aura': aura, 'min_magicule': magicule, 'spiritualHealth': spirit})
every = [{'id': NS + ':' + rid, 'required': False} for rid, _ in RANKS]
bosses = every[4:] + [{'id': NS + ':abyss_dragon', 'required': False}, {'id': NS + ':calamity_dragon', 'required': False}]
every = every + [{'id': NS + ':hellfang', 'required': False}, {'id': NS + ':sky_reaver', 'required': False}]
for tag, who in (('daemons', every), ('monster', every), ('hostile_monster', every), ('no_fear', bosses), ('no_charm', bosses),
                 ('no_mind_control', bosses), ('no_possession', bosses), ('no_forced_warp', bosses)):
    put(R + 'data/tensura/tags/entity_type/%s.json' % tag, {'replace': False, 'values': who})
# ---- the land: biomes, what grows in them, and where the buildings go ----
W = D + 'worldgen/'
def placed(name, feature, count, rarity=None):
    steps = ([{'type': 'minecraft:rarity_filter', 'chance': rarity}] if rarity else []) + [
        {'type': 'minecraft:count', 'count': count}, {'type': 'minecraft:in_square'},
        {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform', 'min_inclusive': {'above_bottom': 10}, 'max_inclusive': {'below_top': 10}}},
        {'type': 'minecraft:biome'}]
    put(W + 'placed_feature/%s.json' % name, {'feature': feature, 'placement': steps})

def blobs(name, block, lo, hi):
    put(W + 'configured_feature/%s.json' % name, {'type': 'minecraft:netherrack_replace_blobs', 'config': {
        'radius': {'type': 'minecraft:uniform', 'min_inclusive': lo, 'max_inclusive': hi},
        'state': {'Name': block}, 'target': {'Name': 'minecraft:netherrack'}}})

for own in ('aura_crystals', 'abyss_spire', 'bone_ribs', 'floating_island', 'lava_fall', 'ground_cover'):
    put(W + 'configured_feature/%s.json' % own, {'type': NS + ':' + own, 'config': {}})
blobs('obsidian_blobs', 'minecraft:crying_obsidian', 1, 3)
blobs('soul_blobs', 'minecraft:soul_soil', 3, 7)
blobs('bone_blobs', 'minecraft:bone_block', 1, 3)
blobs('abyss_blobs', NS + ':abyss_stone', 3, 7)
for flower in PLANTS:
    put(W + 'configured_feature/%s_patch.json' % flower, {'type': 'minecraft:random_patch', 'config': {'tries': 24, 'xz_spread': 6, 'y_spread': 3, 'feature': {
        'feature': {'type': 'minecraft:simple_block', 'config': {'to_place': {'type': 'minecraft:simple_state_provider', 'state': {'Name': NS + ':' + flower}}}},
        'placement': [{'type': 'minecraft:block_predicate_filter', 'predicate': {'type': 'minecraft:all_of', 'predicates': [
            {'type': 'minecraft:matching_blocks', 'blocks': 'minecraft:air'}, {'type': 'minecraft:would_survive', 'state': {'Name': NS + ':' + flower}}]}}]}}})
    placed(flower + '_patch', NS + ':' + flower + '_patch', 16)
placed('abyss_blobs', NS + ':abyss_blobs', 30)
# Demonite ore: veins in netherrack and in abyss stone, through the whole height of every Nether biome.
put(W + 'configured_feature/ore_demonite.json', {'type': 'minecraft:ore', 'config': {'size': 2, 'discard_chance_on_air_exposure': 1.0, 'targets': [
    {'target': {'predicate_type': 'minecraft:block_match', 'block': 'minecraft:netherrack'}, 'state': {'Name': NS + ':demonite_ore'}},
    {'target': {'predicate_type': 'minecraft:block_match', 'block': NS + ':abyss_stone'}, 'state': {'Name': NS + ':demonite_ore'}}]}})
# Very rare (1.9.1, now that the strongest gear is made of it): one or two blocks in about one chunk in ten, over the whole
# height, and never where it would show in a cave wall. It has to be dug for.
placed('ore_demonite', NS + ':ore_demonite', 1, rarity=10)
placed('obsidian_blobs', NS + ':obsidian_blobs', 24)
placed('soul_blobs', NS + ':soul_blobs', 50)
placed('bone_blobs', NS + ':bone_blobs', 16)
placed('aura_crystals', NS + ':aura_crystals', 28)
placed('aura_crystals_few', NS + ':aura_crystals', 5)
placed('aura_crystals_rare', NS + ':aura_crystals', 1, rarity=2)
placed('abyss_spires', NS + ':abyss_spire', 16)
placed('bone_ribs', NS + ':bone_ribs', 10)
# (The numbers above were doubled in 1.6.0: they are spread over the whole height of the Nether, and the owner's is twice as tall.)
placed('lava_falls', NS + ':lava_fall', 6)
# An island in about one chunk in four, in the open upper air.
put(W + 'placed_feature/floating_islands.json', {'feature': NS + ':floating_island', 'placement': [
    {'type': 'minecraft:rarity_filter', 'chance': 4}, {'type': 'minecraft:in_square'},
    {'type': 'minecraft:height_range', 'height': {'type': 'minecraft:uniform', 'min_inclusive': {'above_bottom': 48}, 'max_inclusive': {'below_top': 24}}},
    {'type': 'minecraft:biome'}]})
# The ground itself: once for each chunk, over the whole of it (the feature looks at every column itself).
put(W + 'placed_feature/ground_cover.json', {'feature': NS + ':ground_cover', 'placement': []})
# Our own features always in this order, after the game's (the game insists every biome agrees on the order).
ORDER = ['ground_cover', 'abyss_blobs', 'abyss_grass_patch', 'obsidian_blobs', 'soul_blobs', 'bone_blobs', 'aura_crystals', 'aura_crystals_few', 'aura_crystals_rare', 'abyss_spires', 'bone_ribs',
         'soulbloom_patch', 'emberthorn_patch', 'lava_falls', 'floating_islands']

def mob(kind, weight, lo, hi):
    return {'type': kind, 'weight': weight, 'minCount': lo, 'maxCount': hi}

def biome(name, fog, particle, chance, sound, step2, step4, decoration, own, monsters):
    V = 'minecraft:'
    features = [[], [], [V + f for f in step2], [], [V + f for f in step4], [], [],
                [V + f for f in decoration] + [NS + ':' + f for f in ORDER if f in own], [], [V + 'spring_lava']]
    put(W + 'biome/%s.json' % name, {
        'has_precipitation': False, 'temperature': 2.0, 'downfall': 0.0,
        'effects': {'fog_color': fog, 'sky_color': 7254527, 'water_color': 4159204, 'water_fog_color': 329011,
                    'particle': {'options': {'type': particle}, 'probability': chance},
                    'ambient_sound': NS + ':ambient.' + name if os.path.exists(A + 'sounds/ambient/%s.ogg' % name) else 'minecraft:ambient.%s.loop' % sound,
                    'mood_sound': {'sound': 'minecraft:ambient.%s.mood' % sound, 'tick_delay': 6000, 'block_search_extent': 8, 'offset': 2.0},
                    'additions_sound': {'sound': 'minecraft:ambient.%s.additions' % sound, 'tick_chance': 0.0111},
                    'music': {'sound': 'minecraft:music.nether.%s' % sound, 'min_delay': 12000, 'max_delay': 24000, 'replace_current_music': False}},
        'carvers': {'air': 'minecraft:nether_cave'}, 'features': features, 'spawn_costs': {},
        'spawners': {'monster': monsters, 'creature': [mob('minecraft:strider', 60, 1, 2)], 'ambient': [], 'axolotls': [], 'misc': [],
                     'underground_water_creature': [], 'water_ambient': [], 'water_creature': []}})

WASTES = ['spring_open', 'patch_fire', 'patch_soul_fire', 'glowstone_extra', 'glowstone', 'ore_magma', 'spring_closed', 'ore_gravel_nether',
          'ore_blackstone', 'ore_gold_nether', 'ore_quartz_nether', 'ore_ancient_debris_large', 'ore_debris_small']
SSV = ['spring_open', 'patch_fire', 'patch_soul_fire', 'glowstone_extra', 'glowstone', 'patch_crimson_roots', 'ore_magma', 'spring_closed', 'ore_soul_sand',
       'ore_gravel_nether', 'ore_blackstone', 'ore_gold_nether', 'ore_quartz_nether', 'ore_ancient_debris_large', 'ore_debris_small']
def d(rid, w, lo, hi):
    return mob(NS + ':' + rid, w, lo, hi)
# Abyssal Wastes: black rock, spires and ash under a blood-dark haze.
biome('abyssal_wastes', 0x24040a, 'minecraft:ash', 0.06, 'basalt_deltas', [], ['large_basalt_columns'], ['basalt_blobs', 'blackstone_blobs'] + WASTES,
      ['ground_cover', 'abyss_grass_patch', 'obsidian_blobs', 'aura_crystals_few', 'abyss_spires', 'emberthorn_patch', 'lava_falls', 'floating_islands'],
      [d('arch_demon', 2, 1, 1), d('lesser_demon', 60, 1, 2), d('imp', 50, 2, 4), d('shade', 20, 1, 1), d('greater_demon', 15, 1, 1), mob('minecraft:ghast', 10, 1, 1), mob('minecraft:magma_cube', 10, 1, 2)])
# Aura Hollows: caverns lit violet by aura crystals, the air full of drifting motes.
biome('aura_hollows', 0x2c0a4a, 'minecraft:reverse_portal', 0.02, 'warped_forest', [], [], WASTES,
      ['ground_cover', 'abyss_grass_patch', 'obsidian_blobs', 'aura_crystals', 'soulbloom_patch', 'lava_falls', 'floating_islands'],
      [d('arch_demon', 2, 1, 1), d('shade', 60, 1, 2), d('imp', 40, 2, 4), d('greater_demon', 20, 1, 1), d('lesser_demon', 20, 1, 2), mob('minecraft:enderman', 5, 1, 1)])
# Boneyard of the Fallen: soul soil and the rib cages of giants.
biome('fallen_boneyard', 0x101c22, 'minecraft:ash', 0.02, 'soul_sand_valley', ['basalt_pillar'], [], SSV,
      ['ground_cover', 'abyss_grass_patch', 'bone_blobs', 'aura_crystals_few', 'bone_ribs', 'soulbloom_patch', 'emberthorn_patch', 'lava_falls', 'floating_islands'],
      [d('arch_demon', 1, 1, 1), d('lesser_demon', 50, 1, 2), d('shade', 40, 1, 1), d('imp', 30, 2, 4), mob('minecraft:skeleton', 20, 2, 4), mob('minecraft:ghast', 10, 1, 1), d('greater_demon', 8, 1, 1)])
ours = [NS + ':abyssal_wastes', NS + ':aura_hollows', NS + ':fallen_boneyard']
put(R + 'data/minecraft/tags/worldgen/biome/is_nether.json', {'replace': False, 'values': ours})

for kind, name, step, spacing, separation, salt in (('tower', 'demon_tower', 'surface_structures', 20, 9, 77012301), ('sanctum', 'abyssal_sanctum', 'underground_decoration', 30, 12, 77012302),
                                                    ('capital', 'infernal_capital', 'surface_structures', 32, 14, 77012303), ('roost', 'dragon_roost', 'surface_structures', 40, 18, 77012304),
                                                    ('waystation', 'waystation', 'surface_structures', 14, 6, 77012305),
                                                    # The Calamity Dragon's lair: rarer than anything else here, about one every 1,100 blocks.
                                                    ('lair', 'calamity_lair', 'surface_structures', 72, 30, 77012320)) + tuple(
        # A castle for each of the seven colours, each rarer than a tower: about one of each colour every 900 blocks or so.
        ('castle_' + c, 'castle_' + c, 'surface_structures', 56, 24, 77012310 + i)
        for i, c in enumerate(('violet', 'verdant', 'azure', 'amber', 'pearl', 'onyx', 'crimson'))):
    put(D + 'tags/worldgen/biome/has_structure/%s.json' % name, {'values': ['#minecraft:is_nether']})
    put(W + 'structure/%s.json' % name, {'type': NS + ':coded', 'kind': kind, 'biomes': '#%s:has_structure/%s' % (NS, name),
                                         'step': step, 'terrain_adaptation': 'none',
                                         # No monster spawns inside the capital's walls.
                                         'spawn_overrides': {'monster': {'bounding_box': 'full', 'spawns': []}} if kind in ('capital', 'waystation') else {}})
    put(W + 'structure_set/%s.json' % name, {'structures': [{'structure': NS + ':' + name, 'weight': 1}],
                                             'placement': {'type': 'minecraft:random_spread', 'spacing': spacing, 'separation': separation, 'salt': salt}})

# Tensura: the three biomes are thick with magicules (its own format, as for its own biomes).
for name, more, back in (('abyssal_wastes', 20000.0, 100.0), ('aura_hollows', 40000.0, 200.0), ('fallen_boneyard', 15000.0, 100.0)):
    put(D + 'biome_magicule/%s.json' % name, {'biome': NS + ':' + name, 'modifiers': [{'mode': 'ADD', 'value': more}], 'priority': 1,
                                             'regen_modifiers': [{'mode': 'ADD', 'value': back}]})
print('assets written')
