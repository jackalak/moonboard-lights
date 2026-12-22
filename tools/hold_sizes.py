#!/usr/bin/env python3
"""Measures every hold in the app's hold-set pictures and writes tools/hold_sizes.tsv:
board, hold, area in cm2, length in cm (its longest side), width in cm (across that).

  python3 tools/hold_sizes.py          (needs numpy, scipy and Pillow)

The pictures are drawn 56 pixels to a hole, and the holes are 20 cm apart. tools/hold_data.py uses
the sizes for a first guess at which holds have room for two hands.
"""
import os, numpy as np
from PIL import Image
from scipy import ndimage

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', 'assets')
ROWS = {'2010': 18, '2016': 18, '2017': 18, '2019': 18, '2024': 18, 'mini2020': 12, 'mini2025': 12}
CELL, CM = 56, 20.0 / 56


def main():
    n = 0
    with open(os.path.join(HERE, 'hold_sizes.tsv'), 'w') as out:
        for board, rows in ROWS.items():
            pics = {}
            for line in open(os.path.join(ASSETS, f'holdsets_{board}.txt')):
                name, sid, _ = line.rstrip('\n').split('\t')
                f = os.path.join(ASSETS, f'holds_{board}_{sid}.webp')
                if f not in pics:
                    lab, _n = ndimage.label(np.asarray(Image.open(f).convert('RGBA'))[..., 3] > 128)
                    pics[f] = lab
                lab = pics[f]
                cx, cy = (ord(name[0]) - 64) * CELL, (rows - int(name[1:]) + 1) * CELL
                win = lab[max(0, cy - 24):cy + 24, max(0, cx - 24):cx + 24]
                best = None
                for i in np.unique(win[win > 0]):
                    ys, xs = np.nonzero(lab == i)
                    d = (ys.mean() - cy) ** 2 + (xs.mean() - cx) ** 2
                    if best is None or d < best[0]:
                        best = (d, ys, xs)
                if best is None or best[0] > 30 ** 2:
                    continue
                _, ys, xs = best
                # The longest side and the one across it: the spread along the two main directions.
                pts = np.stack([xs - xs.mean(), ys - ys.mean()], 1).astype(float)
                if len(pts) < 5:
                    continue
                _w, v = np.linalg.eigh(np.cov(pts.T))
                along, across = pts @ v[:, 1], pts @ v[:, 0]
                out.write('%s\t%s\t%.1f\t%.1f\t%.1f\n' % (board, name, len(ys) * CM * CM,
                                                        (along.max() - along.min() + 1) * CM, (across.max() - across.min() + 1) * CM))
                n += 1
    print(n, 'holds measured')


if __name__ == '__main__':
    main()
