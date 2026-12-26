#!/usr/bin/env python3
"""The app's icon and Google Play's pictures, from the Real World Climbing logo.

  res/                        the icon Android draws (the logo on black, as on the channel)
  play/icon-512.png           the icon in the store
  play/feature-1024x500.png   the wide picture at the top of the store page
  web/*.png                   the icons of the browser version

Needs art/rwc-logo.png and assets/wood.webp (tools/build_wood.py).   python3 tools/icon.py
"""
import glob
import os
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

TOP = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
LOGO = Image.open(os.path.join(TOP, 'art', 'rwc-logo.png')).convert('RGBA')


def save(im, name, **kw):
    p = os.path.join(TOP, name)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p, **kw)


def write(name, text):
    p = os.path.join(TOP, 'res', name)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'w') as f:
        f.write('<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/icon.py -->\n' + text)


def circle():
    """The smallest circle round the logo: its middle and radius, in the logo's pixels."""
    a = np.asarray(LOGO.getchannel('A')) > 128
    y, x = np.nonzero(a & ~(np.roll(a, 1, 0) & np.roll(a, -1, 0) & np.roll(a, 1, 1) & np.roll(a, -1, 1)))
    c = np.array([x.mean(), y.mean()])
    for i in range(1, 20000):                               # step towards the farthest point, less and less
        d = np.hypot(x - c[0], y - c[1])
        k = int(d.argmax())
        c += (np.array([x[k], y[k]]) - c) / (i + 1)
    return c[0], c[1], float(np.hypot(x - c[0], y - c[1]).max())


def placed(size, radius):
    """The logo in the middle of a square, just inside a circle of this radius."""
    cx, cy, r = circle()
    k = radius / r
    small = LOGO.resize((round(LOGO.width * k), round(LOGO.height * k)), Image.LANCZOS)
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    im.alpha_composite(small, (round(size / 2 - cx * k), round(size / 2 - cy * k)))
    return im


def android():
    # An icon is 108 units wide, a phone shows a circle of 72 of them: the logo fills 68.
    for name, px in (('xhdpi', 216), ('xxhdpi', 324), ('xxxhdpi', 432)):
        im = placed(px, px * 34 / 108)
        save(im, f'res/mipmap-{name}/ic_front.png', optimize=True)
        white = Image.new('RGBA', im.size, (255, 255, 255, 0))
        white.putalpha(im.getchannel('A'))
        save(white, f'res/mipmap-{name}/ic_mono.png', optimize=True)
    write('drawable/ic_back.xml', '<shape xmlns:android="http://schemas.android.com/apk/res/android"><solid android:color="#000000" /></shape>\n')
    write('mipmap-anydpi/ic_launcher.xml', '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
          '    <background android:drawable="@drawable/ic_back" />\n    <foreground android:drawable="@mipmap/ic_front" />\n'
          '    <monochrome android:drawable="@mipmap/ic_mono" />\n</adaptive-icon>\n')


def store():
    im = Image.new('RGBA', (512, 512), (0, 0, 0, 255))
    im.alpha_composite(placed(512, 248))
    save(im.convert('RGB'), 'play/icon-512.png', optimize=True)

    w, h = 1024, 500
    im = Image.open(os.path.join(TOP, 'assets', 'wood.webp')).convert('RGBA').crop((16, 590, 16 + w, 590 + h))
    for f in sorted(glob.glob(os.path.join(TOP, 'assets', 'holds_2024_*.webp'))):
        im.alpha_composite(Image.open(f).convert('RGBA').crop((64, 638, 64 + w, 638 + h)))
    shade = Image.new('L', (w, 1))
    for x in range(w):                                      # dark on the left, for the words, the holds showing on the right
        shade.putpixel((x, 0), int(np.interp(x, (0, 560, 900, 1023), (238, 226, 60, 30))))
    im.alpha_composite(Image.merge('RGBA', [Image.new('L', (w, h), v) for v in (12, 11, 10)] + [shade.resize((w, h))]))
    k = 440 / LOGO.height
    logo = LOGO.resize((round(LOGO.width * k), 440), Image.LANCZOS)
    im.alpha_composite(logo, (36, 30))
    d = ImageDraw.Draw(im)
    font = '/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf'
    d.text((372, 168), 'Board Lights', font=ImageFont.truetype(font % '-Bold', 66), fill='#FFFFFF')
    d.text((376, 262), 'Light up your climbing wall', font=ImageFont.truetype(font % '', 31), fill='#E9DDC6')
    save(im.convert('RGB'), 'play/feature-1024x500.png', optimize=True)


def web():
    # The large one is cut to a circle by some phones: the logo stays in the middle four fifths.
    for name, px, r in (('icon-192', 192, 92), ('icon-512', 512, 204), ('apple-touch-icon', 180, 84)):
        im = Image.new('RGBA', (px, px), (0, 0, 0, 255))
        im.alpha_composite(placed(px, r))
        save(im.convert('RGB'), f'web/{name}.png', optimize=True)


if __name__ == '__main__':
    android()
    web()
    store()
