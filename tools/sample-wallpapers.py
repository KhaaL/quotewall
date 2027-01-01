"""Draws the sample wallpapers in examples/wallpapers. Needs Pillow and NumPy.

Usage: python3 tools/sample-wallpapers.py
"""
import pathlib

import numpy as np
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parent.parent / "examples" / "wallpapers"

# name, width, height, sky top, sky bottom, ridge far, ridge near, seed
SCENES = [
    ("ridge-dawn", 1440, 2560, (38, 52, 92), (246, 178, 132), (150, 120, 140), (24, 28, 48), 3),
    ("fjord-noon", 2560, 1440, (70, 140, 190), (226, 240, 240), (140, 180, 190), (20, 62, 70), 8),
    ("dune-dusk", 1600, 2400, (60, 30, 70), (240, 120, 80), (190, 90, 80), (50, 22, 40), 15),
    ("mist-forest", 2400, 1600, (180, 200, 196), (232, 238, 232), (150, 176, 168), (22, 46, 40), 21),
    ("night-hills", 1440, 1440, (6, 10, 28), (40, 60, 110), (36, 48, 90), (4, 8, 18), 33),
]


def ridge(rng, width, rough):
    x = np.linspace(0, 1, width)
    line = np.zeros(width)
    for octave in range(1, 8):
        k = 2**octave
        line += np.sin(x * k * 2.1 + rng.uniform(0, 6.28)) * rng.uniform(0.4, 1) / k**rough
    return line / np.abs(line).max()


def save(name, img):
    picture = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
    picture.save(OUT / f"{name}.jpg", quality=86, optimize=True)
    picture.thumbnail((500, 500), Image.LANCZOS)
    picture.save(OUT / f"{name}-thumb.jpg", quality=82, optimize=True)


def blend(top, bottom, t):
    return np.array(top, float) * (1 - t) + np.array(bottom, float) * t


def land(img, rng, base, height, color, rough=1.1):
    """Fills everything below a ridge line."""
    h, w, _ = img.shape
    edge = base + ridge(rng, w, rough) * height
    cover = np.clip(np.arange(h)[:, None] - edge[None, :], 0, 1)[:, :, None]
    return img * (1 - cover) + np.array(color, float) * cover


def glow(x, y, cx, cy, size):
    return np.exp(-((x - cx) ** 2 + (y - cy) ** 2) / (2 * size**2))[:, :, None]


def disc(x, y, cx, cy, r, soft=1.5):
    return np.clip((r - np.hypot(x - cx, y - cy)) / soft + 0.5, 0, 1)[:, :, None]


def stars(img, rng, count, lowest):
    h, w, _ = img.shape
    for _ in range(count):
        x, y, r = rng.integers(3, w - 3), rng.integers(3, int(h * lowest)), rng.uniform(0.5, 1.5)
        yy, xx = np.mgrid[y - 3 : y + 4, x - 3 : x + 4]
        light = np.exp(-((xx - x) ** 2 + (yy - y) ** 2) / (2 * r**2))[:, :, None]
        img[y - 3 : y + 4, x - 3 : x + 4] += light * rng.uniform(60, 190)
    return img


def northern_lights(rng, x, y, w, h):
    t = y[:, :, None] / h
    img = stars(blend((5, 9, 30), (22, 52, 72), np.clip(t / 0.75, 0, 1)) * np.ones((h, w, 1)), rng, 420, 0.7)
    for base, color, power in [(0.52, (70, 230, 160), 0.8), (0.40, (60, 190, 190), 0.55), (0.30, (140, 90, 210), 0.45)]:
        line = h * base + ridge(rng, w, 1.5) * h * 0.08
        rays = 0.72 + 0.28 * ridge(rng, w, 0.35)
        up = (line[None, :] - y) / h
        light = np.where(up > 0, np.exp(-np.abs(up) / 0.13), np.exp(-np.abs(up) / 0.014)) * rays[None, :]
        img += light[:, :, None] * np.array(color) * power
    img = land(img, rng, h * 0.77, h * 0.05, (12, 28, 42))
    return land(img, rng, h * 0.87, h * 0.035, (5, 12, 22))


def sun_over_sea(rng, x, y, w, h):
    line = h * 0.6
    t = np.clip(y[:, :, None] / line, 0, 1)
    sky = blend((58, 74, 122), (250, 176, 128), t**1.5)
    cx, cy = w * 0.5, h * 0.52
    sky = sky + glow(x, y, cx, cy, w * 0.34) * np.array([70, 42, 10])
    sun = disc(x, y, cx, cy, w * 0.105, 2)
    sky = sky * (1 - sun) + np.array([255, 236, 196.0]) * sun
    d = np.clip((y - line) / (h - line), 0, 1)
    sea = blend((214, 138, 118), (26, 38, 72), d[:, :, None] ** 0.55)
    # Waves are long and close together near the horizon.
    depth = 1 / (d + 0.035)
    wave = sum(np.sin(depth * k + x / w * f * (1 + d * 2) + p) for k, f, p in [(9, 9, 0.3), (17, -14, 2.1), (31, 23, 4.0), (47, -37, 1.2)]) / 4
    sea = sea + wave[:, :, None] * 13
    path = np.exp(-(((x - cx) / (w * (0.06 + 0.16 * d))) ** 2)) * np.clip(wave * 2.2 + 0.25, 0, 1) * (1 - 0.65 * d)
    sea = sea + path[:, :, None] * np.array([150, 120, 84.0])
    return np.where((y < line)[:, :, None], sky, sea)


def paper_waves(rng, x, y, w, h):
    colors = [(250, 236, 214), (246, 206, 168), (236, 158, 128), (206, 108, 108), (142, 74, 102), (84, 52, 90), (44, 36, 68)]
    img = np.ones((h, w, 1)) * np.array(colors[0], float)
    xs = np.arange(w) / w
    for i, color in enumerate(colors[1:]):
        edge = h * (0.25 + 0.125 * i) + h * 0.045 * np.sin(xs * (4.2 + 0.5 * i) + i * 1.9) + h * 0.018 * np.sin(xs * 9 + i * 2.7)
        below = y - edge[None, :]
        # The sheet above throws a shadow upwards, like stacked paper lit from below.
        shade = np.where(below < 0, np.exp(below / (h * 0.014)), 0)[:, :, None]
        img *= 1 - 0.24 * shade
        cover = np.clip(below, 0, 1)[:, :, None]
        img = img * (1 - cover) + np.array(color, float) * cover
    return img


def moon_over_lake(rng, x, y, w, h):
    line = int(h * 0.62)
    img = stars(blend((8, 14, 38), (72, 92, 140), np.clip(y[:, :, None] / line, 0, 1) ** 1.3), rng, 260, 0.5)
    cx, cy = w * 0.64, h * 0.24
    img += glow(x, y, cx, cy, w * 0.2) * np.array([52, 56, 66.0])
    moon = disc(x, y, cx, cy, w * 0.085, 2)
    img = img * (1 - moon) + np.array([240, 238, 224.0]) * moon
    img = land(img, rng, h * 0.53, h * 0.05, (48, 64, 104))
    img = land(img, rng, h * 0.585, h * 0.03, (22, 32, 62))
    # The lake is the picture above it, upside down, moved sideways by ripples.
    rows = np.arange(line, h)
    d = (rows - line) / (h - line)
    back = np.clip(line - 1 - ((rows - line) * 1.6).astype(int), 0, line - 1)
    lake = img[back]
    push = (np.sin(1 / (d + 0.05) * 22) * (2 + 16 * d)).astype(int)
    lake = np.stack([np.roll(row, p, axis=0) for row, p in zip(lake, push)])
    img[line:] = lake * (0.78 - 0.3 * d[:, None, None]) + np.array([8, 14, 30]) * 0.5
    return img


def city_lights(rng, x, y, w, h):
    img = blend((14, 16, 40), (64, 34, 66), y[:, :, None] / h) * np.ones((h, w, 1))
    colors = [(255, 176, 92), (255, 120, 104), (250, 214, 150), (120, 150, 240), (196, 110, 200), (90, 196, 200)]
    for i in range(64):
        r = w * rng.uniform(0.03, 0.12)
        cx, cy = rng.uniform(0, w), h * np.clip(rng.normal(0.66, 0.17), 0.12, 1.02)
        ring = disc(x, y, cx, cy, r, 5) * (0.72 + 0.28 * np.clip(np.hypot(x - cx, y - cy) / r, 0, 1)[:, :, None] ** 6)
        light = ring * np.array(colors[rng.integers(len(colors))]) / 255 * rng.uniform(0.1, 0.42)
        # Overlapping lights add up without burning out.
        img = 255 - (255 - img) * (1 - light)
    return img


PICTURES = [
    ("northern-lights", northern_lights, 41), ("sun-over-sea", sun_over_sea, 52), ("paper-waves", paper_waves, 63),
    ("moon-over-lake", moon_over_lake, 74), ("city-lights", city_lights, 85),
]

for name, w, h, top, bottom, far, near, seed in SCENES:
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, h)[:, None, None]
    sky = np.clip(t / 0.7, 0, 1) ** 1.2
    img = (np.array(top) * (1 - sky) + np.array(bottom) * sky) * np.ones((h, w, 1))
    rows = np.arange(h)[:, None]
    layers = 6
    for i in range(layers):
        f = i / (layers - 1)
        base = h * (0.52 + 0.4 * f)
        edge = base + ridge(rng, w, 0.9 + 0.3 * (1 - f)) * h * (0.05 + 0.03 * f)
        cover = np.clip(rows - edge[None, :], 0, 1)[:, :, None]
        depth = np.clip((rows - edge[None, :]) / (h * 0.3), 0, 1)[:, :, None]
        color = np.array(far) * (1 - f) + np.array(near) * f
        haze = color * (1 - 0.25 * depth * (1 - f)) + np.array(bottom) * 0.25 * depth * (1 - f)
        img = img * (1 - cover) + haze * cover
    img += rng.normal(0, 2.0, (h, w, 1))
    save(name, img)

for name, draw, seed in PICTURES:
    rng = np.random.default_rng(seed)
    w, h = 1440, 2560
    y, x = np.mgrid[0:h, 0:w].astype(float)
    img = draw(rng, x, y, w, h)
    save(name, img + rng.normal(0, 2.0, (h, w, 1)))
