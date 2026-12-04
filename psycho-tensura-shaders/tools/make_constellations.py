#!/usr/bin/env python3
"""Writes shaders/lib/constellations.glsl: the star pictures of the night sky.

Each is a few strokes in a square from -1 to 1 (x to the right, y up). Every
corner of a stroke is a star; the strokes are faint lines between them. They are
our own drawings of things anime fans will know the feel of (a slime, a great
blade, a straw hat ...), never a show's logo or a character. Four of them are
in the sky each night, chosen by the day.

Run after changing a drawing:  python3 tools/make_constellations.py [preview.png]
"""
import math
import os
import sys


def arc(cx, cy, rx, ry, a0, a1, n):
    return [(cx + rx * math.cos(math.radians(a0 + (a1 - a0) * i / (n - 1))),
             cy + ry * math.sin(math.radians(a0 + (a1 - a0) * i / (n - 1)))) for i in range(n)]


def spiral(turns, n, r0=0.08, r1=0.95, start=90):
    out = []
    for i in range(n):
        t = i / (n - 1)
        a = math.radians(start - t * turns * 360)
        r = r0 + (r1 - r0) * t
        out.append((r * math.cos(a), r * math.sin(a)))
    return out


SHAPES = {
    # A slime: a soft dome on a flat base, two bright eyes.
    'slime': [arc(0, -0.45, 0.95, 1.15, 0, 180, 9) + [(-0.95, -0.45), (-0.6, -0.7), (0.6, -0.7), (0.95, -0.45)],
              [(-0.35, 0.05), (-0.33, 0.2)], [(0.35, 0.05), (0.33, 0.2)]],
    # A whirl, like a leaf caught in the wind.
    'whirl': [spiral(2.1, 15) + [(0.62, 0.92)]],
    # A four-pointed throwing star.
    'throwing_star': [[(0, 1), (0.22, 0.22), (1, 0), (0.22, -0.22), (0, -1), (-0.22, -0.22), (-1, 0), (-0.22, 0.22), (0, 1)],
                      arc(0, 0, 0.1, 0.1, 0, 360, 5)],
    # A great cleaving blade, as tall as its bearer.
    'great_blade': [[(-0.85, -0.95), (-0.55, -0.62)], [(-0.72, -0.48), (-0.40, -0.78)],
                    [(-0.55, -0.62), (-0.30, -0.10), (0.15, 0.55), (0.80, 0.98), (0.62, 0.30), (0.25, -0.25), (-0.40, -0.70)]],
    # A swallowtail butterfly.
    'butterfly': [[(0, 0.35), (0, -0.45)],
                  [(0, 0.1), (0.45, 0.85), (0.95, 0.7), (0.75, 0.1), (0, -0.05), (0.55, -0.35), (0.5, -0.95), (0.15, -0.5), (0, -0.2)],
                  [(0, 0.1), (-0.45, 0.85), (-0.95, 0.7), (-0.75, 0.1), (0, -0.05), (-0.55, -0.35), (-0.5, -0.95), (-0.15, -0.5), (0, -0.2)],
                  [(0, 0.35), (0.2, 0.7)], [(0, 0.35), (-0.2, 0.7)]],
    # A straw hat with a band.
    'straw_hat': [arc(0, -0.15, 0.55, 0.75, 0, 180, 7), arc(0, -0.15, 1.0, 0.28, 0, 360, 13),
                  [(-0.52, 0.02), (0, -0.06), (0.52, 0.02)]],
    # A long dragon coiling through seven stars.
    'dragon': [[(-0.95, 0.55), (-0.7, 0.8), (-0.35, 0.6), (-0.3, 0.2), (-0.6, -0.1), (-0.5, -0.5), (-0.1, -0.6), (0.2, -0.3), (0.15, 0.15),
                (0.45, 0.5), (0.8, 0.35), (0.9, -0.1), (0.65, -0.55), (0.9, -0.9)],
               [(-0.95, 0.55), (-0.8, 0.4)], [(-0.7, 0.8), (-0.85, 0.95)]],
    # A curved sword with its guard.
    'katana': [[(-0.9, -0.9), (-0.55, -0.55)], [(-0.68, -0.42), (-0.42, -0.68)],
               [(-0.55, -0.55), (-0.1, -0.15), (0.35, 0.3), (0.7, 0.72), (0.9, 1.0)]],
    # A circle of power with a triangle inside.
    'circle': [arc(0, 0, 0.95, 0.95, 90, 450, 13), [(0, 0.95), (0.82, -0.47), (-0.82, -0.47), (0, 0.95)],
               arc(0, -0.05, 0.3, 0.3, 90, 450, 7)],
    # A pair of spread wings.
    'wings': [[(0, -0.3), (0.3, 0.3), (0.7, 0.75), (0.98, 0.8), (0.9, 0.35), (0.72, 0.0), (0.45, -0.3), (0.2, -0.5), (0, -0.3)],
              [(0, -0.3), (-0.3, 0.3), (-0.7, 0.75), (-0.98, 0.8), (-0.9, 0.35), (-0.72, 0.0), (-0.45, -0.3), (-0.2, -0.5), (0, -0.3)],
              [(0.3, 0.3), (0.72, 0.0)], [(-0.3, 0.3), (-0.72, 0.0)]],
    # An apple with a leaf.
    'apple': [[(0, 0.45), (0.4, 0.62), (0.82, 0.35), (0.85, -0.2), (0.5, -0.8), (0, -0.68), (-0.5, -0.8), (-0.85, -0.2), (-0.82, 0.35),
               (-0.4, 0.62), (0, 0.45)], [(0, 0.45), (0.05, 0.8), (0.4, 0.98), (0.3, 0.75), (0.05, 0.8)]],
    # A crescent moon holding a star.
    'crescent': [arc(-0.1, 0, 0.9, 0.9, 50, 310, 10) + arc(0.25, 0, 0.62, 0.72, 290, 70, 7)[0:],
                 [(0.55, 0.3), (0.62, 0.08), (0.85, 0.05), (0.67, -0.1), (0.72, -0.33), (0.55, -0.18), (0.38, -0.33), (0.43, -0.1),
                  (0.25, 0.05), (0.48, 0.08), (0.55, 0.3)]],
}

points = []
starts = []
for name, strokes in SHAPES.items():
    starts.append(len(points))
    for stroke in strokes:
        points += [(x, y, 1.0) for x, y in stroke[:-1]] + [(stroke[-1][0], stroke[-1][1], 0.0)]
starts.append(len(points))
longest = max(b - a for a, b in zip(starts, starts[1:]))

here = os.path.dirname(os.path.abspath(__file__))
with open(os.path.join(here, '..', 'shaders', 'lib', 'constellations.glsl'), 'w') as out:
    out.write('// Written by tools/make_constellations.py: do not edit by hand.\n')
    out.write('// Each entry is a star: x, y, and 1 if a line runs on from it to the next.\n')
    out.write('// In order: %s.\n' % ', '.join(SHAPES))
    out.write('const int CONSTELLATIONS_COUNT = %d;\n' % len(SHAPES))
    out.write('const int CONSTELLATION_LONGEST = %d;\n' % longest)
    out.write('const int CONSTELLATION_START[%d] = int[%d](%s);\n' % (len(starts), len(starts), ', '.join(map(str, starts))))
    out.write('const vec3 CONSTELLATION_STARS[%d] = vec3[%d](\n' % (len(points), len(points)))
    out.write(',\n'.join('    vec3(%.3f, %.3f, %.1f)' % p for p in points))
    out.write('\n);\n')
print('%d star pictures, %d stars, the longest %d' % (len(SHAPES), len(points), longest))

if len(sys.argv) > 1:
    from PIL import Image, ImageDraw
    size = 220
    sheet = Image.new('RGB', (size * 6, size * 2), (8, 12, 32))
    draw = ImageDraw.Draw(sheet)
    for i, (name, strokes) in enumerate(SHAPES.items()):
        ox, oy = (i % 6) * size + size / 2, (i // 6) * size + size / 2
        for stroke in strokes:
            pts = [(ox + x * size * 0.42, oy - y * size * 0.42) for x, y in stroke]
            draw.line(pts, fill=(90, 120, 190), width=1)
            for x, y in pts:
                draw.ellipse((x - 2, y - 2, x + 2, y + 2), fill=(255, 255, 255))
        draw.text((ox - size / 2 + 6, oy - size / 2 + 4), name, fill=(150, 150, 150))
    sheet.save(sys.argv[1])
