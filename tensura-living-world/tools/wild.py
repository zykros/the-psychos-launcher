"""The wild creatures of 1.8.0: their models and their pictures, from one description each.

make_assets.py runs build(). A creature is a tree of parts, each a few boxes, written here once: build() writes it
as assets/living_world/wild/<id>.json, which the game reads to build the model (client/WildModel), and paints the
picture that goes with it from the Venice drawings in tools/art/ (wild_*.png: seamless skins, faces, wings).
So a box and its paint cannot drift apart: move a box here and its picture moves with it.

Boxes are written the easy way round: x across, h up from the ground, z from the front (negative) to the back,
all in sixteenths of a block before the creature's scale. A box is (x, h, z, width, height, depth) of its lowest
corner. A part's pivot is where it turns."""
import colorsys, json, math, os, random
from PIL import Image, ImageDraw

ART = 'tools/art/'
GLOWING = {'wild_soulfire', 'wild_wax'}          # skins that shine in the dark
GLOW_ART = {'wild_wisp_face', 'wild_hound_face', 'wild_gazer_face', 'wild_lantern_face'}   # faces whose bright parts shine
_cache = {}

def swatch(name):
    if name not in _cache:
        path = ART + name + '.png'
        _cache[name] = Image.open(path).convert('RGB') if os.path.exists(path) else None
    return _cache[name]

def keyed(name):
    """A drawing made on magenta, with the magenta made clear: whatever is magenta and joined to the picture's edge
    (so a pink tongue inside a mouth stays), and the drawing cut close."""
    key = 'k:' + name
    if key not in _cache:
        path = ART + name + '.png'
        if not os.path.exists(path):
            _cache[key] = None
        else:
            im = Image.open(path).convert('RGBA')
            px = im.load()
            w, h = im.size
            def pink(c):
                r, g, b = c[0], c[1], c[2]
                return r - g > 55 and b - g > 30 and r > 100 and b > 60 and g < 120
            seen = bytearray(w * h)
            stack = [(x, y) for x in range(w) for y in (0, h - 1)] + [(x, y) for y in range(h) for x in (0, w - 1)]
            while stack:
                x, y = stack.pop()
                if x < 0 or y < 0 or x >= w or y >= h or seen[y * w + x] or not pink(px[x, y]):
                    continue
                seen[y * w + x] = 1
                stack.extend(((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)))
            xs, ys = [], []
            for y in range(h):
                for x in range(w):
                    if seen[y * w + x]:
                        px[x, y] = (0, 0, 0, 0)
                    else:
                        near = any(0 <= x + i < w and 0 <= y + j < h and seen[(y + j) * w + x + i] for i, j in ((2, 0), (-2, 0), (0, 2), (0, -2)))
                        if near:   # the fringe between drawing and background: darkened into an outline
                            r, g, b, _ = px[x, y]
                            px[x, y] = (r // 4, g // 4, b // 4, 255)
                        xs.append(x); ys.append(y)
            _cache[key] = im.crop((min(xs), min(ys), max(xs) + 1, max(ys) + 1)) if xs else im
    return _cache[key]

class Model:
    def __init__(self, id, tex, k, scale, grain=16, shadow=0.5, base=None):
        self.id, self.tex, self.k, self.scale, self.grain, self.shadow = id, tex, k, scale, grain, shadow
        self.parts, self.order = {}, []
        self.shelf_x, self.shelf_y, self.shelf_h = 0, 0, 0
        self.base = base      # a picture already laid out (a two-legged skin): boxes with uv= use it as it is
        self.left = base[1] if base else 0   # extra boxes are packed to the right of this many units
        self.shelf_x = self.left
        self.rnd = random.Random(id)

    def part(self, name, parent, pivot, rot=(0, 0, 0), anim=()):
        self.parts[name] = {'name': name, 'parent': parent, 'pivot': pivot, 'rot': rot, 'anim': list(anim), 'boxes': []}
        self.order.append(name)
        return name

    def box(self, part, x, h, z, w, hh, d, paint=None, grow=0, faces=None, art=None, eyes=None, uv=None, mirror=False, bottom=None, top=None, glow=False):
        fw, fh = 2 * d + 2 * w, d + hh
        cw, ch = math.ceil(fw), math.ceil(fh)
        if uv is None:
            if self.shelf_x + cw > self.tex[0]:
                self.shelf_x, self.shelf_y, self.shelf_h = self.left, self.shelf_y + self.shelf_h, 0
            uv = (self.shelf_x, self.shelf_y)
            self.shelf_x += cw
            self.shelf_h = max(self.shelf_h, ch)
            assert self.shelf_y + ch <= self.tex[1], '%s: picture too small for %s' % (self.id, part)
        else:
            paint = None
        self.parts[part]['boxes'].append({'x': x, 'h': h, 'z': z, 'w': w, 'hh': hh, 'd': d, 'paint': paint, 'grow': grow, 'faces': faces, 'art': art or {},
                                         'eyes': eyes, 'uv': uv, 'mirror': mirror, 'bottom': bottom, 'top': top, 'glow': glow})

    # ---- the file the game reads ----
    def json(self, glow):
        out = []
        for name in self.order:
            p = self.parts[name]
            px, ph, pz = p['pivot']
            if p['parent']:
                qx, qh, qz = self.parts[p['parent']]['pivot']
                pivot = [px - qx, qh - ph, pz - qz]
            else:
                pivot = [px, 24 - ph, pz]
            boxes = []
            for b in p['boxes']:
                e = {'uv': list(b['uv']), 'at': [b['x'] - px, ph - b['h'] - b['hh'], b['z'] - pz], 'size': [b['w'], b['hh'], b['d']]}
                if b['grow']:
                    e['grow'] = b['grow']
                if b['faces']:
                    e['faces'] = b['faces']
                if b['mirror']:
                    e['mirror'] = True
                boxes.append(e)
            e = {'name': name, 'pivot': pivot, 'boxes': boxes}
            if p['parent']:
                e['parent'] = p['parent']
            if any(p['rot']):
                e['rot'] = list(p['rot'])
            if p['anim']:
                e['anim'] = p['anim']
            out.append(e)
        return {'tex': list(self.tex), 'scale': self.scale, 'shadow': self.shadow, 'glow': glow, 'parts': out}

    # ---- the picture ----
    def fill(self, img, glow, rect, paint, shine, seed):
        """One face: a skin tiled over it (never the same piece twice), or a flat colour, with a dark edge like a drawn outline."""
        x, y, w, h = rect
        K = self.k
        pw, ph = max(1, round(w * K)), max(1, round(h * K))
        if isinstance(paint, int):
            face = Image.new('RGB', (pw, ph), ((paint >> 16) & 255, (paint >> 8) & 255, paint & 255))
        else:
            sw = swatch(paint)
            if sw is None:
                face = Image.new('RGB', (pw, ph), (150, 60, 150))
            else:
                side = max(8, int(self.grain * K))
                tile = sw.resize((side, side), Image.LANCZOS)
                r = random.Random(seed)
                ox, oy = r.randrange(side), r.randrange(side)
                face = Image.new('RGB', (pw, ph))
                for ty in range(-1, ph // side + 2):
                    for tx in range(-1, pw // side + 2):
                        face.paste(tile, (tx * side - ox, ty * side - oy))
        edge = max(1, K // 4)
        if pw > 4 * edge and ph > 4 * edge and not shine:
            d = ImageDraw.Draw(face, 'RGBA')
            for i in range(edge):
                d.rectangle((i, i, pw - 1 - i, ph - 1 - i), outline=(0, 0, 0, 70))
        img.paste(face, (round(x * K), round(y * K)))
        if shine:
            glow.paste(face, (round(x * K), round(y * K)))

    def stick(self, img, glow, rect, spec):
        """A drawing (or a part of one) laid over a face."""
        name, crop = spec[0], spec[1] if len(spec) > 1 else (0, 0, 1, 1)
        flip = spec[2] if len(spec) > 2 else ''
        art = keyed(name)
        if art is None:
            return
        x, y, w, h = rect
        K = self.k
        pw, ph = max(1, round(w * K)), max(1, round(h * K))
        aw, ah = art.size
        piece = art.crop((int(crop[0] * aw), int(crop[1] * ah), int(crop[2] * aw), int(crop[3] * ah))).resize((pw, ph), Image.LANCZOS)
        if 'x' in flip:
            piece = piece.transpose(Image.FLIP_LEFT_RIGHT)
        if 'y' in flip:
            piece = piece.transpose(Image.FLIP_TOP_BOTTOM)
        if 'c' in flip:     # a cut-out (a wing): what is not the drawing is clear, not skin
            clear = Image.new('RGBA', (pw, ph), (0, 0, 0, 0))
            img.paste(clear, (round(x * K), round(y * K)))
        img.paste(piece, (round(x * K), round(y * K)), piece)
        if name in GLOW_ART:
            lit = Image.new('RGBA', (pw, ph), (0, 0, 0, 0))
            src, dst = piece.load(), lit.load()
            for j in range(ph):
                for i in range(pw):
                    r, g, b, a = src[i, j]
                    hh, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
                    if a > 128 and s > 0.5 and v > 0.72 and (hh > 0.45 or hh < 0.17):
                        dst[i, j] = (r, g, b, 255)
            glow.paste(lit, (round(x * K), round(y * K)), lit)

    def eye(self, img, glow, rect, fx, fy, size, colour, slit=True):
        x, y, w, h = rect
        K = self.k
        cx, cy, r = (x + w * fx) * K, (y + h * fy) * K, size * K / 2
        c = ((colour >> 16) & 255, (colour >> 8) & 255, colour & 255)
        for target, rim in ((img, True), (glow, False)):
            d = ImageDraw.Draw(target)
            if rim:
                d.ellipse((cx - r * 1.35, cy - r * 1.1, cx + r * 1.35, cy + r * 1.1), fill=(10, 8, 14, 255))
            d.ellipse((cx - r * 1.1, cy - r * 0.8, cx + r * 1.1, cy + r * 0.8), fill=c + (255,))
            if slit:
                d.ellipse((cx - r * 0.22, cy - r * 0.75, cx + r * 0.22, cy + r * 0.75), fill=(10, 8, 14, 255) if rim else c + (255,))
            d.ellipse((cx - r * 0.75, cy - r * 0.6, cx - r * 0.3, cy - r * 0.2), fill=(255, 255, 255, 255))

    def paint(self):
        K = self.k
        if self.base:
            img = Image.open(self.base[0]).convert('RGBA')
            assert img.size == (self.tex[0] * K, self.tex[1] * K), img.size
        else:
            img = Image.new('RGBA', (self.tex[0] * K, self.tex[1] * K), (0, 0, 0, 0))
        glow = Image.new('RGBA', img.size, (0, 0, 0, 0))
        n = 0
        for name in self.order:
            for b in self.parts[name]['boxes']:
                n += 1
                if b['paint'] is None:
                    continue
                u, v = b['uv']
                w, hh, d = b['w'], b['hh'], b['d']
                rects = {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, hh), 'front': (u + d, v + d, w, hh),
                         'left': (u + d + w, v + d, d, hh), 'back': (u + d + w + d, v + d, w, hh)}
                shine = b['glow'] or b['paint'] in GLOWING
                for face, rect in rects.items():
                    if rect[2] <= 0 or rect[3] <= 0:
                        continue
                    paint = b['bottom'] if face == 'bottom' and b['bottom'] is not None else b['top'] if face == 'top' and b['top'] is not None else b['paint']
                    self.fill(img, glow, rect, paint, shine, '%s/%d/%s' % (self.id, n, face))
                    if face in b['art']:
                        self.stick(img, glow, rect, b['art'][face])
                if b['eyes']:
                    where, fx, fy, size, colour = b['eyes'][:5]
                    slit = len(b['eyes']) < 6 or b['eyes'][5]
                    if where == 'sides':   # the front of a side face is the edge beside the front face
                        self.eye(img, glow, rects['right'], 1 - fx, fy, size, colour, slit)
                        self.eye(img, glow, rects['left'], fx, fy, size, colour, slit)
                    else:
                        self.eye(img, glow, rects['front'], 0.5 - fx, fy, size, colour, slit)
                        self.eye(img, glow, rects['front'], 0.5 + fx, fy, size, colour, slit)
        return img, glow

# ---- how parts move (client/WildModel reads these) ----
def limb(ch, amp, phase=0.0, speed=0.6662):
    return {'ch': ch, 'src': 'limb', 'amp': amp, 'phase': phase, 'speed': speed}

def idle(ch, amp, speed=0.1, phase=0.0):
    return {'ch': ch, 'src': 'age', 'amp': amp, 'phase': phase, 'speed': speed}

def on(src, ch, amp):
    """src: cast (while it readies a skill), rush, swing (as it bites), yaw and pitch (where it looks)."""
    return {'ch': ch, 'src': src, 'amp': amp}

LOOK = [on('yaw', 'yaw', 1.0), on('pitch', 'pitch', 1.0)]
PI = math.pi

def legs4(m, paint, x, zf, zb, w, h, parent=None, bottom=None):
    """Four legs that step in a trot."""
    for name, lx, lz, phase in (('leg_fr', -x, zf, 0), ('leg_fl', x, zf, PI), ('leg_br', -x, zb, PI), ('leg_bl', x, zb, 0)):
        m.part(name, parent, (lx, h, lz), anim=[limb('pitch', 1.0, phase)])
        m.box(name, lx - w / 2, 0, lz - w / 2, w, h, w, paint, bottom=bottom)

def chain(m, name, parent, start, count, size, step, paint, sway=0.12, taper=0.0, speed=0.15, bottom=None, ch='yaw'):
    """A tail: boxes one behind the other, each turning a little on the one before."""
    x, h, z = start
    w, hh, d = size
    last = parent
    for i in range(count):
        part = '%s%d' % (name, i)
        m.part(part, last, (x, h + hh / 2, z), anim=[idle(ch, sway, speed, -i * 0.7), limb(ch, sway * 0.6, -i * 0.7)])
        m.box(part, x - w / 2, h, z, w, hh, d, paint, bottom=bottom)
        last = part
        z += step
        w, hh = max(1, w - taper), max(1, hh - taper)
        h += taper / 2
    return last

def biped(m):
    """The game's own two-legged body, laid out as its skins are."""
    m.part('body', None, (0, 24, 0))
    m.box('body', -4, 12, -2, 8, 12, 4, uv=(16, 16))
    m.part('head', None, (0, 24, 0), anim=LOOK)
    m.box('head', -4, 24, -4, 8, 8, 8, uv=(0, 0))
    m.part('right_arm', None, (-5, 22, 0), anim=[limb('pitch', 0.8, PI), idle('roll', 0.04, 0.07)])
    m.box('right_arm', -8, 12, -2, 4, 12, 4, uv=(40, 16))
    m.part('left_arm', None, (5, 22, 0), anim=[limb('pitch', 0.8, 0), idle('roll', -0.04, 0.07)])
    m.box('left_arm', 4, 12, -2, 4, 12, 4, uv=(40, 16), mirror=True)
    m.part('right_leg', None, (-1.9, 12, 0), anim=[limb('pitch', 1.1, 0)])
    m.box('right_leg', -3.9, 0, -2, 4, 12, 4, uv=(0, 16))
    m.part('left_leg', None, (1.9, 12, 0), anim=[limb('pitch', 1.1, PI)])
    m.box('left_leg', -0.1, 0, -2, 4, 12, 4, uv=(0, 16), mirror=True)

BONE, FIRE = 'wild_bone', 'wild_soulfire'

def wisp():
    m = Model('wisp', (64, 32), 8, 1.0, grain=12, shadow=0.2)
    m.part('skull', None, (0, 5, 0), anim=LOOK + [idle('y', 0.8, 0.12)])
    m.box('skull', -3, 2, -3, 6, 6, 6, BONE, art={'front': ('wild_wisp_face',)})
    m.part('jaw', 'skull', (0, 2.5, 1), anim=[idle('pitch', 0.08, 0.2), on('cast', 'pitch', 0.6)])
    m.box('jaw', -2.5, 1, -3, 5, 1.5, 4, BONE)
    for i, (x, h, z, s) in enumerate(((-1.5, 8, -1.5, 3), (-2, 3, 3, 4), (-1, 4, 7, 2), (-4.5, 6, -1, 1.5), (3, 7, 0, 1.5))):
        p = m.part('flame%d' % i, 'skull', (x + s / 2, h + s / 2, z + s / 2), anim=[idle('y', 0.9, 0.25, i * 1.3), idle('yaw', 0.5, 0.2, i)])
        m.box(p, x, h, z, s, s, s, FIRE)
    return m

def bone_hound():
    m = Model('bone_hound', (64, 64), 8, 1.0, grain=14, shadow=0.45)
    m.part('body', None, (0, 9, 0), anim=[limb('y', 0.4, 0, 1.33)])
    m.box('body', -3, 7, -7, 6, 5, 8, BONE, bottom='wild_sinew')
    m.box('body', -2.5, 7.5, 1, 5, 4, 6, 'wild_sinew', top=BONE)
    m.box('body', -1, 12, -6, 2, 2, 9, FIRE)
    m.part('head', 'body', (0, 11, -7), anim=LOOK)
    m.box('head', -2.5, 9.5, -12, 5, 5, 5, BONE, eyes=('sides', 0.35, 0.4, 1.6, 0x66d8ff))
    m.box('head', -1.5, 10, -15, 3, 2.5, 3, BONE)
    m.box('head', -2.5, 14.5, -9, 1, 2, 1, 'wild_sinew')
    m.box('head', 1.5, 14.5, -9, 1, 2, 1, 'wild_sinew')
    m.part('jaw', 'head', (0, 10, -10), anim=[on('cast', 'pitch', 0.7), on('swing', 'pitch', 0.6)])
    m.box('jaw', -1.5, 9, -15, 3, 1, 5, BONE)
    legs4(m, BONE, 2, -5.5, 5.5, 1.5, 7, 'body')
    chain(m, 'tail', 'body', (0, 10, 7), 3, (2, 2, 3), 3, BONE, sway=0.25, taper=0.4)
    return m

def thornling():
    m = Model('thornling', (64, 64), 8, 1.0, grain=12, shadow=0.4)
    m.part('bulb', None, (0, 4, 0), anim=[idle('y', 0.3, 0.15), limb('roll', 0.15, 0, 1.33)])
    m.box('bulb', -4, 3, -4, 8, 7, 8, 'wild_bark', art={'front': ('wild_thornling_face',)})
    m.box('bulb', -2, 10, -2, 4, 3, 4, 'wild_petal')
    for i, (dx, dz) in enumerate(((0, -1), (1, 0), (0, 1), (-1, 0))):
        p = m.part('petal%d' % i, 'bulb', (dx * 3, 10, dz * 3), rot=(dz * -0.5, 0, dx * -0.5), anim=[idle('pitch' if dz else 'roll', 0.12, 0.12, i), on('cast', 'pitch' if dz else 'roll', (dz or dx) * 0.5)])
        m.box(p, dx * 5 - 2.5, 9.5, dz * 5 - 2.5, 5, 1, 5, 'wild_petal')
    for i, (lx, lz) in enumerate(((-3, -3), (3, -3), (-3, 3), (3, 3))):
        p = m.part('root%d' % i, None, (lx, 3, lz), anim=[limb('pitch', 1.2, PI * ((i + i // 2) % 2))])
        m.box(p, lx - 1, 0, lz - 1, 2, 3, 2, 'wild_bark')
    for side in (-1, 1):
        p = m.part('vine%d' % side, 'bulb', (side * 4, 7, 0), anim=[idle('roll', 0.3, 0.14, side), on('cast', 'yaw', side * 1.2), on('swing', 'yaw', side * 1.0)])
        m.box(p, side * 4 if side > 0 else -10, 6.2, -0.75, 6, 1.5, 1.5, 'wild_bark')
        m.box(p, 9.5 if side > 0 else -12, 5.7, -1.25, 2.5, 2.5, 2.5, 'wild_petal')
    return m

def hex_crow():
    m = Model('hex_crow', (64, 64), 8, 1.0, grain=10, shadow=0.3)
    m.part('body', None, (0, 5, 0), anim=[idle('y', 0.5, 0.3)])
    m.box('body', -2, 3, -3.5, 4, 4, 7, 'wild_crow')
    m.box('body', -2, 5, 3.5, 4, 0, 5, 'wild_crow', faces=['down'])
    m.box('body', -1.5, 1, -0.5, 1, 2, 1, 0x3a3020)
    m.box('body', 0.5, 1, -0.5, 1, 2, 1, 0x3a3020)
    m.part('head', 'body', (0, 7, -3.5), anim=LOOK)
    m.box('head', -2, 6, -7, 4, 4, 4, 'wild_crow', eyes=('sides', 0.45, 0.45, 1.3, 0xc070ff))
    m.box('head', -1, 6.5, -10, 2, 2, 3, 0x2a2430)
    m.box('head', -0.5, 8.6, -7.05, 1, 1, 0.1, 0xc070ff, glow=True)
    for side in (-1, 1):
        p = m.part('wing%d' % side, 'body', (side * 2, 6.5, 0), anim=[idle('roll', side * 0.9, 0.9), on('rush', 'roll', side * -0.5)])
        m.box(p, 2 if side > 0 else -12, 6.5, -3.5, 10, 0, 7, 'wild_crow', faces=['down'], art={'top': ('wild_crow_wing', (0, 0, 1, 1), 'c' + ('' if side > 0 else 'x'))})
    return m

def gloom_maw():
    m = Model('gloom_maw', (64, 64), 8, 1.0, grain=20, shadow=0.6)
    m.part('body', None, (0, 6, 0), anim=[limb('y', 1.2, 0, 1.33), idle('y', 0.25, 0.1)])
    m.box('body', -6, 6, -6, 12, 7, 12, 'wild_gloom', art={'front': ('wild_gloom_face', (0, 0, 1, 0.62))})
    m.box('body', -2, 13, -2, 3, 1.5, 3, 'wild_gloom')
    m.box('body', 2, 12.5, 1, 2, 1.5, 2, 'wild_gloom')
    m.part('jaw', 'body', (0, 6, 6), anim=[idle('pitch', 0.06, 0.1), on('cast', 'pitch', 0.55), on('swing', 'pitch', 0.5)])
    m.box('jaw', -6, 2, -6, 12, 4, 12, 'wild_gloom', top=0x5a1030, art={'front': ('wild_gloom_face', (0, 0.62, 1, 1))})
    for side in (-1, 1):
        p = m.part('foot%d' % side, None, (side * 3.5, 2, 0), anim=[limb('pitch', 0.9, 0 if side > 0 else PI)])
        m.box(p, side * 3.5 - 1.5, 0, -3, 3, 2, 5, 'wild_gloom')
        p = m.part('arm%d' % side, 'body', (side * 6, 8, -1), anim=[idle('roll', side * 0.2, 0.2), on('cast', 'pitch', -1.4)])
        m.box(p, side * 6 - (0 if side > 0 else 2), 4, -2, 2, 4.5, 2, 'wild_gloom')
    return m

def crawler():
    m = Model('crawler', (128, 64), 8, 1.0, grain=10, shadow=0.7)
    m.part('seg0', None, (0, 4, -16), anim=[limb('yaw', 0.1)])
    m.box('seg0', -4, 1.5, -22, 8, 5, 6, 'wild_chitin', eyes=('sides', 0.3, 0.4, 1.6, 0xffa030))
    for side in (-1, 1):
        p = m.part('jaw%d' % side, 'seg0', (side * 2.5, 3, -22), anim=[idle('yaw', side * 0.2, 0.3), on('cast', 'yaw', side * 0.7), on('swing', 'yaw', side * -0.4)])
        m.box(p, side * 2.5 - 0.75, 2.2, -26, 1.5, 1.5, 4, 0xe8b060)
        p = m.part('feeler%d' % side, 'seg0', (side * 2, 6.5, -21), rot=(0.7, side * -0.4, 0), anim=[idle('pitch', 0.15, 0.22, side)])
        m.box(p, side * 2 - 0.5, 6, -28, 1, 1, 7, 0x2a2020)
    last = 'seg0'
    for i in range(1, 8):
        z = -16 + (i - 1) * 6
        t = 0.5 * max(0, i - 4)
        p = m.part('seg%d' % i, last, (0, 4, z), anim=[idle('yaw', 0.1, 0.16, -i * 0.8), limb('yaw', 0.16, -i * 0.8)])
        m.box(p, -4 + t, 1.5, z, 8 - 2 * t, 5 - t * 0.6, 6, 'wild_chitin')
        for side in (-1, 1):
            l = m.part('leg%d_%d' % (i, side), p, (side * (4 - t), 3, z + 3), rot=(0, 0, side * 0.45), anim=[limb('yaw', side * 0.6, -i * 1.1, 1.2), idle('roll', side * 0.05, 0.3, i)])
            m.box(l, (4 - t) if side > 0 else -(4 - t) - 5, 2.5, z + 2.4, 5, 1, 1.2, 0xc86a20)
        last = p
    return m

def mask_widow():
    m = Model('mask_widow', (128, 64), 8, 1.0, grain=14, shadow=0.9)
    m.part('thorax', None, (0, 8, 0), anim=[idle('y', 0.25, 0.1)])
    m.box('thorax', -4, 6, -5, 8, 5, 8, 'wild_widow')
    m.part('abdomen', 'thorax', (0, 9, 3), rot=(-0.25, 0, 0), anim=[idle('pitch', 0.05, 0.1)])
    m.box('abdomen', -6, 5, 3, 12, 9, 13, 'wild_widow')
    m.part('head', 'thorax', (0, 9, -5), anim=LOOK)
    m.box('head', -3.5, 5.5, -10, 7, 7, 5, 'wild_widow', art={'front': ('wild_widow_face',)})
    for side in (-1, 1):
        f = m.part('fang%d' % side, 'head', (side * 1.5, 6, -10), anim=[on('cast', 'pitch', -0.5), on('swing', 'pitch', -0.6)])
        m.box(f, side * 1.5 - 0.5, 3.5, -10.5, 1, 2.5, 1, 0xf0e8d8)
        for i in range(4):
            z = -4 + i * 2.3
            up = m.part('leg%d_%d' % (i, side), 'thorax', (side * 4, 8, z), rot=(0, side * (1.5 - i) * 0.38, side * -0.7),
                        anim=[limb('yaw', side * 0.5, i * PI / 2 + (0 if side > 0 else PI), 1.2), limb('roll', 0.25, i * PI / 2 + (0 if side > 0 else PI) + PI / 2, 1.2)])
            m.box(up, 4 if side > 0 else -13, 7.3, z - 0.7, 9, 1.5, 1.5, 'wild_widow')
            low = m.part('shin%d_%d' % (i, side), up, (side * 13, 8, z), rot=(0, 0, side * 1.55))
            m.box(low, 13 if side > 0 else -26, 7.4, z - 0.6, 13, 1.2, 1.2, 0x18141c)
    return m

def gazer():
    m = Model('gazer', (128, 64), 8, 1.0, grain=20, shadow=0.7)
    m.part('orb', None, (0, 12, 0), anim=LOOK + [idle('y', 1.0, 0.08)])
    m.box('orb', -7, 5, -7, 14, 14, 14, 'wild_eyeflesh', art={'front': ('wild_gazer_face',)})
    spots = ((-5, -2, -0.5), (5, -2, 0.5), (-2.5, 3, -0.25), (2.5, 3, 0.25), (0, -4, 0))
    for i, (x, z, lean) in enumerate(spots):
        s = m.part('stalk%d' % i, 'orb', (x, 19, z), rot=(z * 0.08, 0, lean), anim=[idle('roll', 0.18, 0.13, i * 1.7), idle('pitch', 0.15, 0.11, i), on('cast', 'pitch', -0.5)])
        m.box(s, x - 0.75, 19, z - 0.75, 1.5, 6, 1.5, 'wild_eyeflesh')
        m.box(s, x - 1.5, 25, z - 1.5, 3, 3, 3, 0xf0ead8, eyes=('front', 0, 0.5, 1.6, 0xffb020, False))
    for i, (x, z) in enumerate(((-4, -3), (4, -3), (-4, 4), (4, 4), (0, 0))):
        last = 'orb'
        for j in range(3):
            t = m.part('arm%d_%d' % (i, j), last, (x, 5 - j * 4.5, z), anim=[idle('pitch', 0.22, 0.12, i + j * 0.9), idle('roll', 0.18, 0.1, i * 2 + j)])
            m.box(t, x - 1 + j * 0.25, 0.5 - j * 4.5, z - 1 + j * 0.25, 2 - j * 0.5, 4.5, 2 - j * 0.5, 'wild_eyeflesh')
            last = t
    return m

def mire_lantern():
    m = Model('mire_lantern', (128, 64), 8, 1.5, grain=18, shadow=1.0)
    m.part('body', None, (0, 5, 0), anim=[limb('roll', 0.06, 0, 0.66), idle('y', 0.2, 0.08)])
    m.box('body', -7, 3.5, -7, 14, 7, 14, 'wild_moss', bottom=0x8a8060, art={'front': ('wild_lantern_face', (0, 0, 1, 0.6))})
    m.box('body', -1, 10.5, -3, 2, 2, 9, 0x2a4a30)
    m.part('jaw', 'body', (0, 3.5, 6), anim=[idle('pitch', 0.05, 0.09), on('cast', 'pitch', 0.6), on('swing', 'pitch', 0.6)])
    m.box('jaw', -7.5, 0.5, -8.5, 15, 3, 14.5, 'wild_moss', top=0x4a1420, bottom=0x8a8060, art={'front': ('wild_lantern_face', (0, 0.6, 1, 1))})
    m.part('stalk', 'body', (0, 10.5, -4), rot=(-0.7, 0, 0), anim=[idle('pitch', 0.1, 0.09), idle('roll', 0.15, 0.07)])
    m.box('stalk', -0.5, 10.5, -4.5, 1, 7, 1, 0x2a4a30)
    m.part('lamp', 'stalk', (0, 17.5, -4), anim=[idle('roll', 0.3, 0.12), idle('pitch', 0.3, 0.1, 1)])
    m.box('lamp', -1.5, 15, -5.5, 3, 3, 3, 'wild_wax')
    for i, (lx, lz) in enumerate(((-7, -4), (7, -4), (-7, 5), (7, 5))):
        p = m.part('leg%d' % i, None, (lx, 3.5, lz), anim=[limb('pitch', 0.9, PI * ((i + i // 2) % 2))])
        m.box(p, lx - 1.5, 0, lz - 2, 3, 3.5, 4, 'wild_moss')
    chain(m, 'tail', 'body', (0, 4, 7), 3, (5, 4, 5), 5, 'wild_moss', sway=0.25, taper=1.2, speed=0.1)
    return m

def stitched_brute():
    m = Model('stitched_brute', (128, 128), 8, 1.5, grain=20, shadow=0.9)
    S = 'wild_stitched'
    for side in (-1, 1):
        p = m.part('leg%d' % side, None, (side * 3.5, 10, 0), anim=[limb('pitch', 0.9, 0 if side > 0 else PI)])
        m.box(p, side * 3.5 - 2.5, 0, -2.5, 5, 10, 5, S)
    m.part('torso', None, (0, 10, 0), rot=(0.08, 0, 0), anim=[idle('pitch', 0.02, 0.06), on('cast', 'pitch', -0.3)])
    m.box('torso', -7, 10, -4, 14, 12, 8, S)
    m.box('torso', 3, 21, -3, 6, 4, 6, S)
    m.part('head', 'torso', (-1, 22, -1), anim=LOOK)
    m.box('head', -4, 22, -4.5, 6, 6, 6, S, art={'front': ('wild_brute_face',)})
    for side in (-1, 1):
        p = m.part('arm%d' % side, 'torso', (side * 9.5, 20, 0), anim=[limb('pitch', 0.7, PI if side > 0 else 0), idle('roll', side * -0.04, 0.06), on('cast', 'pitch', -2.7), on('swing', 'pitch', -1.6)])
        m.box(p, side * 9.5 - 2.5, 6, -2.5, 5, 16, 5, S)
        m.box(p, side * 9.5 - 3.5, 1, -3.5, 7, 6, 7, S)
    return m

def deathguard(skin):
    m = Model('deathguard', (128, 128), 4, 1.45, grain=24, shadow=0.7, base=(skin, 64))
    biped(m)
    m.parts['right_arm']['anim'] += [on('cast', 'pitch', -2.0), on('swing', 'pitch', -1.4)]
    m.parts['right_arm']['rot'] = (-0.25, 0, 0)
    m.parts['left_arm']['anim'] = [limb('pitch', 0.2, 0), on('cast', 'pitch', -0.5)]
    I, STEEL = 'wild_iron', 0x8f93a3
    m.box('left_arm', 2.5, 5, -4.5, 9, 20, 1.5, I)                 # the tower shield, held before it
    m.box('left_arm', 6, 13, -5, 2, 5, 0.5, 0xb01c1c, glow=True)
    m.box('right_arm', -6.4, 11, -4, 0.8, 1.2, 6, 0x2a2428)        # hilt
    m.box('right_arm', -8.5, 10.4, -5, 5, 2.4, 1, I)               # guard
    m.box('right_arm', -6.4, 9.8, -23, 0.8, 3.6, 18, STEEL)        # the blade
    m.box('right_arm', -6.5, 11.2, -22, 1, 0.8, 16, 0xc02020, glow=True)
    for side in (-1, 1):
        m.box('head', side * 4 - (1 if side > 0 else 0), 30, -1, 1, 4, 2, I)   # horns of the helm
    m.box('right_arm', -9, 23.5, -1, 2, 3, 2, I)
    m.box('left_arm', 7, 23.5, -1, 2, 3, 2, I)
    return m

def hollow_magus(skin):
    m = Model('hollow_magus', (128, 128), 4, 1.1, grain=24, shadow=0.5, base=(skin, 64))
    biped(m)
    m.parts['left_arm']['anim'] += [on('cast', 'pitch', -2.2)]
    m.parts['right_arm']['anim'] = [limb('pitch', 0.2, PI), on('cast', 'pitch', -0.6)]
    m.parts['right_arm']['rot'] = (-0.5, 0, 0)
    m.parts['body']['anim'] = [idle('y', 0.5, 0.08)]
    m.parts['head']['anim'] += [idle('y', 0.5, 0.08)]
    m.box('right_arm', -6.5, 2, -4.5, 1, 30, 1, 'wild_bone')         # the staff
    m.box('right_arm', -7.5, 32, -5.5, 3, 3, 3, FIRE)
    m.part('orb', 'left_arm', (6, 12, -4), anim=[idle('y', 0.8, 0.15), idle('yaw', 3.1, 0.05)])
    m.box('orb', 4.5, 10.5, -5.5, 3, 3, 3, FIRE)
    for i, x in enumerate((-4, -1.5, 1, 3)):
        m.box('head', x, 32, -4, 1, 2 + (i % 2), 1, 0xc8a030)        # the crown's points
        m.box('head', x, 32, 3, 1, 2 + ((i + 1) % 2), 1, 0xc8a030)
    return m

def soul_stag():
    m = Model('soul_stag', (128, 64), 8, 1.4, grain=18, shadow=0.8)
    S = 'wild_stag'
    m.part('body', None, (0, 15, 0), anim=[limb('y', 0.4, 0, 1.33)])
    m.box('body', -4, 11, -8, 8, 8, 16, S)
    m.box('body', -1, 19, -7, 2, 2, 13, FIRE)
    m.part('neck', 'body', (0, 17, -7), rot=(0.55, 0, 0), anim=[on('pitch', 'pitch', 0.4), on('rush', 'pitch', 0.7), on('cast', 'pitch', -0.3)])
    m.box('neck', -2, 16, -9, 4, 9, 4, S)
    m.box('neck', -0.5, 17, -5, 1, 8, 2, FIRE)
    m.part('head', 'neck', (0, 25, -7), rot=(-0.3, 0, 0), anim=[on('yaw', 'yaw', 0.8)])
    m.box('head', -2.5, 23, -10, 5, 5, 5, S, eyes=('sides', 0.4, 0.4, 1.5, 0x60f0ff))
    m.box('head', -1.5, 23, -14, 3, 3.5, 4, BONE)
    for side in (-1, 1):
        a = m.part('antler%d' % side, 'head', (side * 2, 28, -7), rot=(0, 0, side * 0.45), anim=[idle('roll', side * 0.03, 0.1)])
        m.box(a, side * 2 - 0.5, 28, -7.5, 1, 8, 1, FIRE)
        m.box(a, side * 2 + (0.5 if side > 0 else -3.5), 31, -7.5, 3, 1, 1, FIRE)
        m.box(a, side * 2 + (2.5 if side > 0 else -3.5), 32, -7.5, 1, 3, 1, FIRE)
        m.box(a, side * 2 - 0.5, 33, -10.5, 1, 1, 3, FIRE)
        m.box(a, side * 2 - 0.5, 34, -10.5, 1, 3, 1, FIRE)
    legs4(m, S, 3, -6.5, 6.5, 2, 11, 'body', bottom=0x101828)
    chain(m, 'tail', 'body', (0, 16, 8), 2, (2, 2, 3), 3, FIRE, sway=0.3)
    return m

def storm_roc():
    m = Model('storm_roc', (128, 96), 8, 2.4, grain=14, shadow=1.2)
    R = 'wild_roc'
    m.part('body', None, (0, 6, 0), anim=[idle('y', 0.8, 0.22)])
    m.box('body', -3, 3.5, -6, 6, 6, 12, R)
    m.box('body', -5, 7, 6, 10, 0, 9, R, faces=['down'])
    for side in (-1, 1):
        m.box('body', side * 2 - 0.75, 0, -1, 1.5, 3, 1.5, 0xd8a020)
        m.box('body', side * 2 - 1.25, 0, -3, 2.5, 1, 3, 0xd8a020)
    m.part('head', 'body', (0, 9, -6), anim=LOOK + [on('cast', 'pitch', -0.5)])
    m.box('head', -2.5, 8, -11, 5, 5, 6, R, eyes=('sides', 0.4, 0.4, 1.6, 0xffe040))
    m.box('head', -1, 8.5, -15, 2, 2.5, 4, 0xe0a820)
    m.box('head', -1, 7.5, -15, 2, 1, 1.5, 0xe0a820)
    m.box('head', -0.5, 13, -9, 1, 2, 5, 0xffe060, glow=True)
    for side in (-1, 1):
        a = m.part('wing%d' % side, 'body', (side * 3.5, 9, -1), anim=[idle('roll', side * 0.55, 0.22), on('rush', 'roll', side * -0.5)])
        m.box(a, 3.5 if side > 0 else -15.5, 9, -6, 12, 0, 12, R, faces=['down'], art={'top': ('wild_roc_wing', (0, 0, 0.5, 1), 'c' + ('' if side > 0 else 'x'))})
        b = m.part('tip%d' % side, a, (side * 15.5, 9, -1), anim=[idle('roll', side * 0.7, 0.22, -0.9)])
        m.box(b, 15.5 if side > 0 else -27.5, 9, -6, 12, 0, 12, R, faces=['down'], art={'top': ('wild_roc_wing', (0.5, 0, 1, 1), 'c' + ('' if side > 0 else 'x'))})
    return m

def rime_drake():
    m = Model('rime_drake', (128, 128), 8, 2.0, grain=10, shadow=1.3)
    R, B, ICE = 'wild_rime', 'wild_rime_belly', 0xe8f8ff
    m.part('body', None, (0, 10, 0), anim=[limb('y', 0.3, 0, 1.33), idle('y', 0.15, 0.07)])
    m.box('body', -5, 6, -9, 10, 9, 18, R, bottom=B)
    for i in range(5):
        m.box('body', -0.5, 15, -8 + i * 3.6, 1, 2, 2, ICE)
    m.part('neck', 'body', (0, 12, -8), rot=(-0.45, 0, 0), anim=[on('pitch', 'pitch', 0.3), on('yaw', 'yaw', 0.4), on('cast', 'pitch', -0.35)])
    m.box('neck', -2.5, 9.5, -16, 5, 6, 9, R, bottom=B)
    m.part('head', 'neck', (0, 13, -16), rot=(0.45, 0, 0), anim=[on('yaw', 'yaw', 0.6), on('pitch', 'pitch', 0.7)])
    m.box('head', -3, 10.5, -22, 6, 5.5, 7, R, eyes=('sides', 0.4, 0.4, 1.7, 0x60e8ff))
    m.box('head', -2, 11.5, -27, 4, 3.5, 5, R)
    for side in (-1, 1):
        h = m.part('horn%d' % side, 'head', (side * 2, 15.5, -16.5), rot=(0.5, 0, 0))
        m.box(h, side * 2 - 0.5, 15, -17, 1, 1, 6, ICE)
    m.part('jaw', 'head', (0, 11.5, -17), anim=[idle('pitch', 0.04, 0.08), on('cast', 'pitch', 0.6), on('swing', 'pitch', 0.5)])
    m.box('jaw', -2, 10, -27, 4, 1.5, 10, B)
    legs4(m, R, 5.5, -6, 6.5, 4, 7, 'body', bottom=ICE)
    chain(m, 'tail', 'body', (0, 8, 9), 5, (6, 5, 6), 6, R, sway=0.14, taper=1.0, speed=0.08, bottom=B)
    for side in (-1, 1):
        w = m.part('wing%d' % side, 'body', (side * 4, 15, -4), rot=(0, 0, side * -0.5), anim=[idle('roll', side * 0.12, 0.08), on('cast', 'roll', side * -0.4), on('rush', 'roll', side * 0.3)])
        m.box(w, 4 if side > 0 else -20, 15, -8, 16, 0, 13, R, faces=['down'], art={'top': ('wild_drake_wing', (0, 0, 1, 1), 'c' + ('' if side > 0 else 'x'))})
    return m

def dune_devourer():
    m = Model('dune_devourer', (256, 128), 4, 2.2, grain=22, shadow=1.3)
    S, TOOTH = 'wild_sand', 0xeee6cc
    m.part('seg0', None, (0, 6, -14), rot=(-0.4, 0, 0), anim=[idle('pitch', 0.05, 0.08), on('cast', 'pitch', -0.3), on('yaw', 'yaw', 0.5)])
    m.box('seg0', -6, 0, -22, 12, 12, 8, S, art={'front': ('wild_devourer_face',)})
    m.box('seg0', -6.5, -0.5, -17, 13, 13, 2, S)
    for i, (dx, dh) in enumerate(((-1, 1), (1, 1), (-1, -1), (1, -1))):   # four tusks round the mouth, which open as it strikes
        f = m.part('tusk%d' % i, 'seg0', (dx * 5, 6 + dh * 5, -22), rot=(dh * -0.25, dx * -0.25, 0),
                   anim=[idle('pitch', dh * -0.06, 0.12, i), on('cast', 'pitch', dh * -0.6), on('cast', 'yaw', dx * -0.6), on('swing', 'pitch', dh * 0.3)])
        m.box(f, dx * 5 - 1, 6 + dh * 5 - 1, -29, 2, 2, 7, TOOTH)
    last = 'seg0'
    for i in range(1, 8):
        z = -14 + (i - 1) * 7
        t = max(0, i - 3) * 1.1
        p = m.part('seg%d' % i, last, (0, 6, z), rot=((0.25, 0, 0) if i == 1 else (0.15, 0, 0) if i == 2 else (0, 0, 0)),
                   anim=[idle('yaw', 0.09, 0.09, -i * 0.8), limb('yaw', 0.12, -i * 0.8), idle('pitch', 0.03, 0.11, -i)])
        m.box(p, -6 + t, 0, z, 12 - 2 * t, 12 - 1.5 * t, 5, S)
        m.box(p, -5.3 + t, 0.5, z + 5, 10.6 - 2 * t, 11 - 1.5 * t, 2, S)
        last = p
    return m

def sorrow_colossus():
    m = Model('sorrow_colossus', (128, 128), 8, 3.0, grain=22, shadow=1.4)
    A = 'wild_ash'
    for side in (-1, 1):
        p = m.part('leg%d' % side, None, (side * 3.5, 12, 0), anim=[limb('pitch', 0.7, 0 if side > 0 else PI, 0.5)])
        m.box(p, side * 3.5 - 2.5, 0, -2.5, 5, 12, 5, A)
    m.part('torso', None, (0, 12, 0), rot=(0.12, 0, 0), anim=[idle('pitch', 0.025, 0.04), idle('roll', 0.02, 0.03)])
    m.box('torso', -7, 12, -4, 14, 14, 8, A)
    for i in range(4):
        m.box('torso', -1, 14 + i * 3.2, 4, 2, 2, 3 - i * 0.4, 0x1a1a22)
    m.part('head', 'torso', (0, 26, -1), rot=(0.3, 0, 0), anim=[on('yaw', 'yaw', 0.7), on('pitch', 'pitch', 0.5), idle('roll', 0.06, 0.05)])
    m.box('head', -3.5, 26, -4.5, 7, 8, 7, A, art={'front': ('wild_colossus_face',)})
    for side in (-1, 1):
        p = m.part('arm%d' % side, 'torso', (side * 9, 24.5, 0), anim=[limb('pitch', 0.5, PI if side > 0 else 0, 0.5), idle('roll', side * -0.03, 0.05), on('cast', 'pitch', -2.8), on('swing', 'pitch', -1.4)])
        m.box(p, side * 9 - 2, 5, -2, 4, 21, 4, A)
        m.box(p, side * 9 - 2.5, 1, -2.5, 5, 5, 5, A)
        q = m.part('hand%d' % side, 'torso', (side * 7.5, 18, -3), rot=(-1.0, side * 0.3, 0), anim=[idle('pitch', 0.2, 0.07, side), on('cast', 'pitch', -0.8)])
        m.box(q, side * 7.5 - 1.5, 7, -4.5, 3, 11, 3, A)
    return m

def build(assets, skin_of):
    """Writes every creature's model file and its two pictures. skin_of(name) is where a two-legged skin was written."""
    made = []
    for make in (wisp, bone_hound, thornling, hex_crow, gloom_maw, crawler, mask_widow, gazer, mire_lantern, stitched_brute, soul_stag, storm_roc, rime_drake, dune_devourer, sorrow_colossus):
        made.append(make())
    made.append(deathguard(skin_of('wild_deathguard')))
    made.append(hollow_magus(skin_of('wild_hollow_magus')))
    for m in made:
        img, glow = m.paint()
        lit = glow.getbbox() is not None
        os.makedirs(assets + 'textures/entity/wild', exist_ok=True)
        img.save(assets + 'textures/entity/wild/%s.png' % m.id)
        if lit:
            glow.save(assets + 'textures/entity/wild/%s_glow.png' % m.id)
        os.makedirs(assets + 'wild', exist_ok=True)
        with open(assets + 'wild/%s.json' % m.id, 'w') as f:
            json.dump(m.json(lit), f, separators=(',', ':'))
            f.write('\n')
    return [m.id for m in made]
