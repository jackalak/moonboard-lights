#!/usr/bin/env python3
"""The plywood boards and the logo on them.   python3 tools/build_wood.py

  assets/wood.webp       a board of 11 x 18 holds, three sheets of plywood high, drawn from numbers
                         (no photo): wavy grain as on a peeled log, fibres, pores and a few knots
  assets/wood_logo.webp  the Real World Climbing logo, cut out of art/rwc-logo-original.jpg, as paint
                         that lets the grain through
  art/rwc-logo.png       the logo cut out, for tools/icon.py
"""
import os
import numpy as np
from PIL import Image
from scipy import ndimage

TOP = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
CELL = 96
PAINT = 0.50        # how much the logo covers the grain: worn paint, so red holds and red lights stand out on red letters
W, H = 11 * CELL, 18 * CELL


def noise(rng, h, w, sy, sx):
    """Smooth noise, mean 0, spread 1: sy and sx are how far it runs down and across."""
    p = int(max(4, 3 * max(sy / 8, 1))), int(max(4, 3 * max(sx / 8, 1)))
    fy, fx = max(1, int(sy / 4)), max(1, int(sx / 4))
    small = rng.standard_normal((h // fy + 2 * p[0] + 4, w // fx + 2 * p[1] + 4))
    small = ndimage.gaussian_filter(small, (sy / fy, sx / fx), mode='wrap')
    big = ndimage.zoom(small, (fy, fx), order=3 if max(fy, fx) > 1 else 0)
    y, x = (big.shape[0] - h) // 2, (big.shape[1] - w) // 2
    big = big[y:y + h, x:x + w]
    return (big - big.mean()) / big.std()


def sheet(rng, h, w):
    """One sheet of plywood, 0 = light wood, 1 = dark line, and its fibres."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    # The rings of the log, cut nearly along them: wide wavy lines that close into long islands.
    log = 0.010 * y + 1.55 * noise(rng, h, w, 85, 430) + 0.42 * noise(rng, h, w, 26, 170) + 0.09 * noise(rng, h, w, 7, 46)
    for _ in range(int(rng.integers(1, 3))):                # a knot pushes the lines round it
        cy, cx, r = rng.uniform(0.15, 0.85) * h, rng.uniform(0.1, 0.9) * w, rng.uniform(11, 17)
        d = np.hypot((y - cy), (x - cx) / 2.1)
        log += 2.4 * np.exp(-(d / (r * 1.7)) ** 2)
    phase = log * 2.6 % 1.0
    ring = np.where(phase < 0.80, (phase / 0.80) ** 2.6, 1 - (phase - 0.80) / 0.20)
    ring = ndimage.gaussian_filter(ring, 0.8) * (0.62 + 0.24 * noise(rng, h, w, 60, 220)).clip(0.15, 1.1)
    fibre = 0.6 * noise(rng, h, w, 0.7, 34) + 0.45 * noise(rng, h, w, 1.5, 90)
    grain = ndimage.gaussian_filter(rng.standard_normal((h, w)), (0.45, 1.6))
    grain /= grain.std()
    pores = ndimage.gaussian_filter((rng.random((h, w)) < 0.0022).astype(np.float32), (0.5, 5.5))
    pores = (pores / pores.max()).clip(0, 1) * (0.5 + 0.5 * ring)
    return ring, fibre, grain, pores


def wood():
    rng = np.random.default_rng(20261226)
    light, dark = np.array([232, 207, 162], np.float32), np.array([188, 143, 90], np.float32)
    out = np.zeros((H, W, 3), np.float32)
    n = 3
    for i in range(n):                                      # three sheets, 4 feet each
        y0, y1 = H * i // n, H * (i + 1) // n
        ring, fibre, grain, pores = sheet(rng, y1 - y0, W)
        c = light + (dark - light) * (0.80 * ring)[..., None]
        c = c * (1 + 0.026 * fibre + 0.030 * grain - 0.30 * pores)[..., None]
        c = c * (1 + 0.020 * noise(rng, y1 - y0, W, 150, 300))[..., None]
        c = c * np.array([[1.0, 1.0, 1.0], [0.975, 0.965, 0.95], [1.012, 1.0, 0.985]][i], np.float32)
        out[y0:y1] = c
    for i in range(1, n):                                   # the seams
        y = H * i // n
        for dy, k in ((-2, 0.90), (-1, 0.52), (0, 0.40), (1, 0.72), (2, 1.05)):
            out[y + dy] *= k
    Image.fromarray(out.round().clip(0, 255).astype(np.uint8)).save(os.path.join(TOP, 'assets', 'wood.webp'), 'WEBP', quality=82, method=6)


def cut_logo():
    """The logo without its black background; the climber's dark trousers and hair stay."""
    im = np.asarray(Image.open(os.path.join(TOP, 'art', 'rwc-logo-original.jpg')).convert('RGB')).astype(np.float32)
    black = im.max(2) < 17
    part, n = ndimage.label(black)
    size = np.bincount(part.ravel())
    edge = set(np.unique(np.concatenate([part[0], part[-1], part[:, 0], part[:, -1]]))) - {0}
    off = np.isin(part, [i for i in range(1, n + 1) if i in edge or size[i] > 45])
    alpha = ndimage.gaussian_filter((~ndimage.binary_dilation(off, iterations=1)).astype(np.float32), 0.7)
    alpha = np.clip((alpha - 0.5) * 1.8 + 0.5, 0, 1)
    solid = ndimage.binary_erosion(~off, iterations=2)
    near = ndimage.distance_transform_edt(~solid, return_distances=False, return_indices=True)
    rgb = np.where(solid[..., None], im, im[near[0], near[1]])   # no black rim
    keep, m = ndimage.label(alpha > 0.5)
    big = np.bincount(keep.ravel()); big[0] = 0
    alpha *= ndimage.binary_dilation(np.isin(keep, np.where(big > 400)[0]), iterations=2)
    out = Image.fromarray(np.dstack([rgb, alpha * 255]).round().clip(0, 255).astype(np.uint8), 'RGBA')
    out = out.crop(out.getchannel('A').getbbox())
    out.save(os.path.join(TOP, 'art', 'rwc-logo.png'), optimize=True)
    a = np.asarray(out).copy()
    a[..., 3] = (a[..., 3] * PAINT).astype(np.uint8)
    Image.fromarray(a, 'RGBA').save(os.path.join(TOP, 'assets', 'wood_logo.webp'), 'WEBP', quality=90, method=6)
    print('logo', out.size)


if __name__ == '__main__':
    import sys
    if 'logo' not in sys.argv[1:]:
        wood()
    cut_logo()
