"""Enlarging the hold pictures without blurring them.

The hold-set pictures are 650 pixels wide, about 50 pixels a hold: that is all the detail there is
(the MoonBoard app shows the same pictures, only enlarged). Drawn straight onto a phone they are
enlarged by the phone, which smears every edge. Here they are enlarged once, carefully: the result,
made small again, has to give the original back; and the edge of every hold is drawn anew at the
new size, so it is as sharp as the screen.
"""
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage


def _resize(a, size, how=Image.LANCZOS):
    if a.ndim == 2:
        return np.asarray(Image.fromarray(a.astype(np.float32), 'F').resize(size, how))
    return np.dstack([_resize(a[..., i], size, how) for i in range(a.shape[2])])


def _smooth(x, lo, hi):
    t = np.clip((x - lo) / (hi - lo), 0, 1)
    return t * t * (3 - 2 * t)


def twice(im, rounds=10):
    """RGBA picture -> (colours, coverage) at twice the size, floats 0..255 and 0..1."""
    a = np.asarray(im.convert('RGBA')).astype(np.float32)
    h, w = a.shape[:2]
    big = (w * 2, h * 2)
    alpha = a[..., 3] / 255.0
    # The colours run on past the edge of every hold, so nothing dark or light creeps in from outside.
    inside = alpha > 0.85
    if not inside.any():
        return np.zeros((h * 2, w * 2, 3), np.float32), np.zeros((h * 2, w * 2), np.float32)
    near = ndimage.distance_transform_edt(~inside, return_distances=False, return_indices=True)
    rgb = a[..., :3][near[0], near[1]]
    up = _resize(rgb, big)
    for _ in range(rounds):                         # what it gives when made small again must be the original
        up = up + _resize(rgb - _resize(up, (w, h), Image.BOX), big, Image.BICUBIC)
    # Not more than the neighbourhood holds: no bright or dark rims from the sharpening.
    lo = np.dstack([ndimage.minimum_filter(rgb[..., i], 3) for i in range(3)])
    hi = np.dstack([ndimage.maximum_filter(rgb[..., i], 3) for i in range(3)])
    up = np.clip(up, _resize(lo, big, Image.BILINEAR) - 6, _resize(hi, big, Image.BILINEAR) + 6)
    soft = np.dstack([ndimage.gaussian_filter(up[..., i], 2.4) for i in range(3)])
    up = np.clip(up + 0.35 * (up - soft), 0, 255)
    cover = _smooth(ndimage.gaussian_filter(_resize(alpha, big, Image.BICUBIC), 0.6), 0.28, 0.72)
    return up.astype(np.float32), cover.astype(np.float32)


def shadow(cover, cell):
    """What the holds throw on the board: a thin dark line close by and a softer shade below."""
    close = ndimage.gaussian_filter(cover, cell * 0.012) * 0.55
    below = ndimage.gaussian_filter(ndimage.shift(cover, (cell * 0.05, cell * 0.018), order=1), cell * 0.035) * 0.5
    return np.clip(np.maximum(close, below), 0, 1)


def to_image(rgb, cover, shade):
    """Colours and coverage over a black shade, as an RGBA picture."""
    out = cover + shade * (1 - cover)
    with np.errstate(divide='ignore', invalid='ignore'):
        c = np.where(out[..., None] > 0, rgb * cover[..., None] / np.maximum(out[..., None], 1e-4), 0)
    return Image.fromarray(np.dstack([c, out * 255]).round().clip(0, 255).astype(np.uint8), 'RGBA')
