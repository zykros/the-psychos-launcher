#!/usr/bin/env python3
"""Makes the mod's pictures: the Aura Pressure flame (animated), the ring
it lays on the ground, the two skill icons and the mod's icon.

    python3 tools/make_aura.py

The flame is cut from a short video (see flame); the ring and the icons
are drawn here.
"""
import os
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "tensura_skill_extras")
SIZE = 256      # each frame of the flame is this many pixels square
FRAMES = 24     # and there are this many, four ticks each: a loop of about five seconds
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
    """The flame's frames, cut from tools/aura-source.mp4: a five-second video of the aura on black, made
    with Venice AI (a still from nano-banana-pro, animated by wan-3-0-image-to-video with the same picture
    as its first and last frame, so it loops). Black becomes see-through; needs ffmpeg."""
    import glob
    import subprocess
    import tempfile
    with tempfile.TemporaryDirectory() as folder:
        subprocess.run(["ffmpeg", "-v", "error", "-i", os.path.join(HERE, "aura-source.mp4"), os.path.join(folder, "%03d.png")], check=True)
        files = sorted(glob.glob(os.path.join(folder, "*.png")))[:-1]      # the last frame is the first again
        video = [np.asarray(Image.open(f).convert("RGB"), dtype=float) / 255.0 for f in files]
    # One box round the flame in every frame, so it does not jump about.
    lit = np.max(np.stack([v.max(axis=2) for v in video]), axis=0) > 0.10
    rows, cols = np.where(lit.any(axis=1))[0], np.where(lit.any(axis=0))[0]
    middle = (cols[0] + cols[-1]) / 2.0
    half = (cols[-1] - cols[0]) / 2.0 + 6
    left, right = int(round(middle - half)), int(round(middle + half))
    top, bottom = max(0, rows[0] - 6), min(lit.shape[0], rows[-1] + 3)
    print("flame is %.3f times as wide as tall (AuraVisual.FLAME_WIDTH / FLAME_HEIGHT)" % ((right - left) / (bottom - top)))
    frames = []
    for k in range(FRAMES):
        rgb = video[int(round(k * len(video) / FRAMES)) % len(video)][top:bottom, left:right]
        peak = rgb.max(axis=2)
        light = rgb @ np.array([0.35, 0.45, 0.20])
        # How solid: the bright rim and pink edge fully, the deep blue inside about half, black not at all.
        alpha = np.clip((light - 0.03) * 1.55, 0, 1)
        colour = rgb / np.maximum(peak, 0.05)[..., None]                    # the colour itself, as bright as it goes: how strong it is lives in alpha alone, or faint flames come out dark by day
        rgba = np.dstack([colour, alpha]) * 255
        image = Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), "RGBA").resize((SIZE, SIZE), Image.LANCZOS)
        frames.append(np.asarray(image, dtype=float))
    strip = np.concatenate(frames, axis=0).astype(np.uint8)
    strip[strip[..., 3] < 6] = 0                                            # clean, compressible emptiness
    path = os.path.join(ASSETS, "textures", "item", "aura_flame.png")
    Image.fromarray(strip, "RGBA").save(path, optimize=True)
    with open(path + ".mcmeta", "w") as meta:
        meta.write('{ "animation": { "frametime": 4, "interpolate": true } }\n')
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
    flame_small = Image.fromarray(frame.astype(np.uint8), "RGBA").resize((22, 30), Image.LANCZOS)
    icon = Image.new("RGBA", (32, 32), (14, 10, 40, 255))
    icon.alpha_composite(flame_small, (5, 1))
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

    big = Image.fromarray(frame.astype(np.uint8), "RGBA").resize((86, 120), Image.LANCZOS)
    mod = Image.new("RGBA", (128, 128), (14, 10, 40, 255))
    mod.alpha_composite(big, (21, 4))
    mod.save(os.path.join(ASSETS, "icon.png"))


def armor_icons():
    """The five Living Armor skills: a steel breastplate on dark blue, each with its own sign in its own colour."""
    signs = {
        "reinforce": ((255, 205, 80), ["..#..", ".###.", "#####", ".###.", "..#.."]),      # a rivet: more plate
        "mend": ((110, 230, 120), ["..#..", "..#..", "#####", "..#..", "..#.."]),          # a cross: healing
        "overdrive": ((255, 120, 70), ["...#.", "..##.", ".####", "..##.", ".#..."]),       # a bolt: speed
        "soul_bond": ((120, 200, 255), [".#.#.", "#####", "#####", ".###.", "..#.."]),     # a heart: shared aura
        "aegis": ((200, 130, 255), ["#####", "#...#", "#...#", ".#.#.", "..#.."]),         # a shield: blows turned
        # the arts, used with a key from inside the wearer
        "transfusion": ((255, 40, 40), ["..#..", ".###.", "#####", "#####", ".###."]),     # a drop of blood
        "empower": ((255, 205, 60), ["..#..", ".###.", "#.#.#", "..#..", "..#.."]),         # an arrow up: a harder blow
        "bulwark": ((70, 150, 255), ["#####", "#####", "#####", ".###.", "..#.."]),         # a full shield
        "aura_burst": ((190, 100, 255), ["#.#.#", ".###.", "#####", ".###.", "#.#.#"]),     # a burst
        "retribution": ((255, 130, 30), ["#...#", ".#.#.", "..#..", ".#.#.", "#...#"]),     # crossed: struck back
        "purge": ((240, 245, 255), ["..#..", "#.#.#", ".###.", "#.#.#", "..#.."]),          # a spark: made clean
    }
    for name, (colour, sign) in signs.items():
        icon = Image.new("RGBA", (32, 32), (14, 18, 40, 255))
        px = icon.load()
        for y in range(32):
            for x in range(32):
                dx = abs(x - 15.5)
                plate = 6 <= y <= 26 and dx < (11.5 if y < 12 else 11.5 - (y - 12) * 0.55)
                neck = y < 9 and dx < 3.5
                if plate and not neck:
                    shade = 150 + int(60 * (1 - y / 32)) - int(dx * 4)
                    px[x, y] = (shade, shade + 8, shade + 22, 255)
        for row, line in enumerate(sign):
            for col, mark in enumerate(line):
                if mark == "#":
                    for oy in range(2):
                        for ox in range(2):
                            px[11 + col * 2 + ox, 12 + row * 2 + oy] = colour + (255,)
        frame_edge(icon, (150, 170, 200, 255))
        icon.save(os.path.join(ASSETS, "textures", "skill", "intrinsic", "armor_" + name + ".png"))


def frame_edge(image, colour):
    px = image.load()
    for i in range(32):
        px[i, 0] = px[i, 31] = px[0, i] = px[31, i] = colour


if __name__ == "__main__":
    frames = flame()
    ring()
    icons(frames[0])
    armor_icons()
    print("pictures written")
