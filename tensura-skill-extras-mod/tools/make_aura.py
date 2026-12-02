#!/usr/bin/env python3
"""Draws the mod's pictures: the Aura Pressure flame (animated), the ring
it lays on the ground, the two skill icons and the mod's icon.

    python3 tools/make_aura.py

The flame is modelled on the aura in the anime: a tall egg of blue fire,
bright at its rim, with pink and violet tongues licking off its edge. It is
drawn from smooth noise that scrolls upward and wraps, so the animation
loops without a seam.
"""
import os
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "tensura_skill_extras")
SIZE = 256      # the flame is drawn at this many pixels square
FRAMES = 12     # and this many frames, two ticks each
rng = np.random.default_rng(7701)


def noise(size, feature, tall=1.0):
    """Smooth noise that wraps in both directions, values 0 to 1. Its blobs are
    "feature" pixels across and "tall" times as high as wide."""
    spectrum = np.fft.fft2(rng.standard_normal((size, size)))
    fy = np.fft.fftfreq(size)[:, None] * size * tall
    fx = np.fft.fftfreq(size)[None, :] * size
    spectrum *= np.exp(-(fx * fx + fy * fy) / (2.0 * (size / feature / 2.5) ** 2))
    field = np.real(np.fft.ifft2(spectrum))
    field -= field.min()
    return field / field.max()


def ramp(x, stops):
    """Colour (r, g, b, a) along a list of (position, colour) stops."""
    out = np.zeros(x.shape + (4,))
    positions = [s[0] for s in stops]
    for channel in range(4):
        out[..., channel] = np.interp(x, positions, [s[1][channel] for s in stops])
    return out


def flame():
    coarse, fine, wisps = noise(SIZE, 30, 2.6), noise(SIZE, 13, 3.0), noise(SIZE, 16, 4.0)
    ys, xs = np.mgrid[0:SIZE, 0:SIZE]
    u = (xs + 0.5) / SIZE * 2 - 1            # -1 left .. 1 right
    v = 1 - (ys + 0.5) / SIZE * 2            # -1 bottom .. 1 top
    # An egg: widest a little below the middle, drawn in to a point at the top.
    centre = -0.12
    vv = (v - centre) / np.where(v > centre, 0.97, 0.80)
    width = 0.74 * np.where(v > centre, np.sqrt(np.clip(1 - vv * vv, 0, 1)) ** 1.25, np.sqrt(np.clip(1 - vv * vv, 0, 1)))
    stops = [
        (0.00, (90, 150, 255, 40)),     # the heart of it: thin and pale, the user shows through
        (0.40, (40, 95, 245, 62)),      # deep blue
        (0.72, (45, 125, 255, 130)),
        (0.88, (110, 200, 255, 215)),   # the bright rim
        (0.94, (225, 245, 255, 245)),
        (0.975, (255, 110, 225, 235)),  # pink edge
        (1.04, (215, 60, 250, 170)),    # violet tongues
        (1.14, (120, 50, 255, 0)),
        (9.00, (120, 50, 255, 0)),
    ]
    frames = []
    for f in range(FRAMES):
        up = f * SIZE // FRAMES
        a = np.roll(coarse, -up, axis=0)             # rises once per loop
        b = np.roll(fine, -2 * up, axis=0)           # the small licks rise twice as fast
        w = np.roll(wisps, -up, axis=0)
        # Distance from the middle line as a share of the egg's width there; noise pushes the edge in and out,
        # more strongly towards the top, which is what makes tongues.
        lick = 0.10 + 0.26 * np.clip((v + 1) / 2, 0, 1) ** 1.5
        with np.errstate(divide="ignore", invalid="ignore"):
            d = np.abs(u) / np.maximum(width, 1e-4)
        d = np.where(width <= 1e-4, 9.0, d)
        # Ridged noise (bright along thin lines) gives sharp tongues instead of soft blobs.
        d = d + (a - 0.5) * 1.6 * lick - (1 - np.abs(2 * b - 1)) ** 3 * 0.9 * lick + 0.25 * lick
        rgba = ramp(np.clip(d, 0, 9), stops)
        # Streaks of brighter fire rising through the inside.
        inside = np.clip(1 - d, 0, 1)
        streak = (1 - np.abs(2 * w - 1)) ** 6 * np.clip(inside * 3, 0, 1)
        rgba[..., :3] += streak[..., None] * np.array([90, 110, 30])
        rgba[..., 3] += streak * 95
        # Fade the foot out so it does not end in a hard line on the ground.
        rgba[..., 3] *= np.clip((v + 1.0) / 0.10, 0, 1)
        frames.append(np.clip(rgba, 0, 255))
    strip = np.concatenate(frames, axis=0).astype(np.uint8)
    path = os.path.join(ASSETS, "textures", "item", "aura_flame.png")
    Image.fromarray(strip, "RGBA").save(path, optimize=True)
    with open(path + ".mcmeta", "w") as meta:
        meta.write('{ "animation": { "frametime": 2, "interpolate": true } }\n')
    return frames


def ring():
    size = 256
    ys, xs = np.mgrid[0:size, 0:size]
    u = (xs + 0.5) / size * 2 - 1
    v = (ys + 0.5) / size * 2 - 1
    r = np.sqrt(u * u + v * v)
    angle = np.arctan2(v, u)
    stops = [
        (0.00, (40, 90, 255, 0)),
        (0.55, (40, 100, 255, 22)),
        (0.86, (60, 140, 255, 80)),
        (0.93, (160, 220, 255, 235)),   # the line that marks the reach
        (0.955, (255, 130, 230, 230)),
        (0.99, (190, 70, 255, 0)),
        (9.00, (190, 70, 255, 0)),
    ]
    rgba = ramp(r, stops)
    # Faint spokes, like the light running across the ground in the anime.
    spokes = np.clip(np.cos(angle * 12) * 6 - 5, 0, 1) * np.clip((r - 0.15) * 2, 0, 1) * (r < 0.93)
    rgba[..., :3] += spokes[..., None] * 60
    rgba[..., 3] += spokes * 70
    Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), "RGBA").save(
        os.path.join(ASSETS, "textures", "item", "aura_ring.png"), optimize=True)


def icons(frame):
    """Skill icons are 32 pixels, like Tensura's own."""
    flame_small = Image.fromarray(frame.astype(np.uint8), "RGBA").resize((26, 30), Image.LANCZOS)
    icon = Image.new("RGBA", (32, 32), (14, 10, 40, 255))
    icon.alpha_composite(flame_small, (3, 1))
    px = icon.load()
    for y in range(32):                     # a small dark figure standing in it
        for x in range(32):
            body = abs(x - 15.5) < 2.2 and 17 <= y <= 27
            head = (x - 15.5) ** 2 + (y - 14.5) ** 2 < 6.5
            if body or head:
                px[x, y] = (12, 8, 30, 255)
    frame_edge(icon, (120, 200, 255, 255))
    icon.save(os.path.join(ASSETS, "textures", "skill", "intrinsic", "aura_pressure.png"))

    # Energy Regeneration: a blue slime drop with two arrows turning round it.
    regen = Image.new("RGBA", (32, 32), (10, 22, 40, 255))
    px = regen.load()
    for y in range(32):
        for x in range(32):
            dx, dy = x - 15.5, y - 16.5
            r = (dx * dx + dy * dy) ** 0.5
            if dx * dx / 49 + (dy - 1) ** 2 / 36 < 1 and dy > -6:        # the slime
                shade = 1 - (dy + 6) / 16
                px[x, y] = (int(70 + 60 * shade), int(170 + 60 * shade), 255, 255)
            elif 11.2 < r < 13.6:                                          # the turning ring, in two halves
                a = np.degrees(np.arctan2(dy, dx)) % 360
                if 20 < a < 160:
                    px[x, y] = (255, 205, 80, 255)       # aura: gold
                elif 200 < a < 340:
                    px[x, y] = (200, 110, 255, 255)      # magicules: violet
    for (x, y, c) in [(26, 22, (255, 205, 80, 255)), (27, 21, (255, 205, 80, 255)), (25, 23, (255, 205, 80, 255)), (27, 23, (255, 205, 80, 255)),
                      (5, 10, (200, 110, 255, 255)), (4, 11, (200, 110, 255, 255)), (6, 9, (200, 110, 255, 255)), (4, 9, (200, 110, 255, 255))]:
        px[x, y] = c
    px[12, 14] = px[13, 14] = px[12, 15] = (235, 250, 255, 255)           # a glint
    frame_edge(regen, (120, 200, 255, 255))
    regen.save(os.path.join(ASSETS, "textures", "skill", "intrinsic", "energy_regeneration.png"))

    big = Image.fromarray(frame.astype(np.uint8), "RGBA").resize((128, 128), Image.LANCZOS)
    mod = Image.new("RGBA", (128, 128), (14, 10, 40, 255))
    mod.alpha_composite(big)
    mod.save(os.path.join(ASSETS, "icon.png"))


def frame_edge(image, colour):
    px = image.load()
    for i in range(32):
        px[i, 0] = px[i, 31] = px[0, i] = px[31, i] = colour


if __name__ == "__main__":
    frames = flame()
    ring()
    icons(frames[0])
    print("pictures written")
