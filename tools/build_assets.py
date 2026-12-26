#!/usr/bin/env python3
"""Builds the board data the app ships with, from the open Boardsesh project
(https://github.com/boardsesh/boardsesh, Apache-2.0) and its public problem snapshots.

  python3 tools/build_assets.py <cache-dir>

<cache-dir>/sets/<folder>__<file>.png   per hold-set pictures (650 px wide, transparent)
<cache-dir>/snap/m<layout>.db           problem snapshots (sqlite)
<cache-dir>/cellsets.ts                 which hold set owns each grid position

Writes into assets/:
  holds_<board>_<set>.webp   one transparent picture per hold set, on a common frame, so the
                             app can show any combination of sets by stacking them
  holdsets_<board>.txt       grid position -> hold set
  problems_<board>.tsv.gz    problems (only for --problems boards; the others are kept)
"""
import gzip, os, re, sqlite3, sys
import numpy as np
from PIL import Image
from scipy import ndimage
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sharp

CACHE = sys.argv[1]
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'assets')
CELL = 96          # pixels per hold in the app pictures (the source has about 50)
COLS = 'ABCDEFGHIJK'

# board key -> (layout id, picture folder, rows)
BOARDS = {
    '2010': (1, 'moonboard2010', 18),
    '2016': (2, 'moonboard2016', 18),
    '2024': (3, 'moonboard2024', 18),
    '2017': (4, 'moonboardmasters2017', 18),
    '2019': (5, 'moonboardmasters2019', 18),
    'mini2020': (6, 'minimoonboard2020', 12),
    'mini2025': (7, 'minimoonboard2025', 12),
}
SETS = {  # set id -> (name, picture file)
    1: ('Original School Holds', 'originalschoolholds'),
    2: ('Hold Set A', 'holdseta'), 3: ('Hold Set B', 'holdsetb'), 4: ('Original School Holds', 'originalschoolholds'),
    5: ('Hold Set D', 'holdsetd'), 6: ('Hold Set E', 'holdsete'), 7: ('Hold Set F', 'holdsetf'),
    8: ('Wooden Holds', 'woodenholds'), 9: ('Wooden Holds B', 'woodenholdsb'), 10: ('Wooden Holds C', 'woodenholdsc'),
    11: ('Hold Set A', 'holdseta'), 12: ('Hold Set B', 'holdsetb'), 13: ('Hold Set C', 'holdsetc'),
    14: ('Original School Holds', 'originalschoolholds'), 16: ('Wooden Holds', 'woodenholds'),
    17: ('Hold Set A', 'holdseta'), 18: ('Hold Set B', 'holdsetb'), 19: ('Original School Holds', 'originalschoolholds'),
    21: ('Wooden Holds', 'woodenholds'), 22: ('Wooden Holds B', 'woodenholdsb'), 23: ('Wooden Holds C', 'woodenholdsc'),
    24: ('Original School Holds', 'originalschoolholds'), 25: ('Wooden Holds', 'woodenholds'),
    26: ('Wooden Holds B', 'woodenholdsb'), 27: ('Wooden Holds C', 'woodenholdsc'),
    28: ('Hold Set F', 'holdsetf'), 29: ('Original School Holds', 'originalschoolholds'),
    30: ('Wooden Holds B', 'woodenholdsb'), 31: ('Wooden Holds C', 'woodenholdsc'),
}
# Where the hold grid sits in the source pictures, as fractions of the picture (left, right, top, bottom).
GRID = {18: (0.1, 0.05, 0.06, 0.04), 12: (0.1047, 0.0508, 0.0793, 0.0571)}
FONT = {13: "5+", 14: "5+", 15: "5+", 16: "6A", 17: "6A+", 18: "6B", 19: "6B+", 20: "6C", 21: "6C+", 22: "7A",
        23: "7A+", 24: "7B", 25: "7B+", 26: "7C", 27: "7C+", 28: "8A", 29: "8A+", 30: "8B", 31: "8B+", 32: "8C", 33: "8C+"}


def cell_sets():
    src = open(os.path.join(CACHE, 'cellsets.ts')).read()
    t = {}
    for m in re.finditer(r'\n  (\d+): \{([^}]*)\}', src):
        t[int(m.group(1))] = {int(a): int(b) for a, b in re.findall(r'(\d+): (\d+)', m.group(2))}
    return t


def hold_name(hid, rows):
    r, c = (hid - 1) // 11 + 1, (hid - 1) % 11
    return f"{COLS[c]}{r}" if 1 <= r <= rows else None


def bolts(cover, rows):
    """Colours and coverage of what shows through the small holes in the holds: the bolt in the
    middle of each hold, and its screws. (The big holes of the ring-shaped holds stay open.)"""
    h, w = cover.shape
    holes, n = ndimage.label(cover < 0.5)
    rgb, a = np.zeros((h, w, 3), np.float32), np.zeros((h, w), np.float32)
    yy, xx = np.mgrid[0:h, 0:w]
    sizes = np.bincount(holes.ravel())
    for i, box in enumerate(ndimage.find_objects(holes), 1):
        if box is None or not 2 < sizes[i] < 0.03 * CELL * CELL:
            continue
        cy, cx = (box[0].start + box[0].stop) / 2, (box[1].start + box[1].stop) / 2
        r = max(box[0].stop - box[0].start, box[1].stop - box[1].start) / 2 + CELL * 0.02
        s = (slice(max(0, int(cy - r - 2)), int(cy + r + 3)), slice(max(0, int(cx - r - 2)), int(cx + r + 3)))
        d = np.hypot(yy[s] + 0.5 - cy, xx[s] + 0.5 - cx)
        middle = np.hypot(cx / CELL - round(cx / CELL), cy / CELL - round(cy / CELL)) < 0.12 and r > CELL * 0.06
        shade = np.full(d.shape, 60.0)
        if middle:                                         # a steel bolt head with its socket
            rim = 168 - 40 * (yy[s] + 0.5 - cy) / r
            shade = np.interp(d / r, (0, 0.38, 0.55, 0.62), (34, 34, 96, 0)) + rim * np.interp(d / r, (0.55, 0.62), (0, 1))
        rgb[s] = np.where((d < r)[..., None], np.dstack([shade, shade, shade + (4 if middle else 0)]), rgb[s])
        a[s] = np.maximum(a[s], np.clip(r - d + 0.5, 0, 1))
    return rgb, a


def picture(folder, fname, rows):
    """One hold set, moved onto the app's frame: half a hold of margin round an 11 x rows grid."""
    im = Image.open(os.path.join(CACHE, 'sets', f'{folder}__{fname}.png')).convert('RGBA')
    W, H = im.size
    lm, rm, tm, bm = GRID[rows]
    cw, ch = W * (1 - lm - rm) / 11, H * (1 - tm - bm) / rows
    size = ((11 + 1) * CELL, (rows + 1) * CELL)
    box = [2 * v for v in (W * lm - 0.5 * cw, H * tm - 0.5 * ch, W * lm + 11.5 * cw, H * tm + (rows + 0.5) * ch)]
    big, over = sharp.twice(im)

    def frame(a):
        return np.asarray(Image.fromarray(a, 'F').resize(size, Image.LANCZOS, box=box))
    rgb = np.dstack([frame(big[..., i].copy()) for i in range(3)])
    cover = frame(over).clip(0, 1)
    b_rgb, b_a = bolts(cover, rows)
    full = cover + b_a * (1 - cover)
    rgb = (rgb * cover[..., None] + b_rgb * (b_a * (1 - cover))[..., None]) / np.maximum(full, 1e-4)[..., None]
    return sharp.to_image(rgb, full, sharp.shadow(full, CELL))


def main():
    tables = cell_sets()
    total = 0
    for key, (layout, folder, rows) in BOARDS.items():
        t = tables[layout]
        with open(os.path.join(OUT, f'holdsets_{key}.txt'), 'w') as f:
            for hid, sid in sorted(t.items()):
                f.write(f"{hold_name(hid, rows)}\t{sid}\t{SETS[sid][0]}\n")
        for sid in sorted(set(t.values())):
            p = os.path.join(OUT, f'holds_{key}_{sid}.webp')
            picture(folder, SETS[sid][1], rows).save(p, 'WEBP', quality=90, method=6)
            total += os.path.getsize(p)
    print('pictures', total // 1024, 'KB')

    for key in sys.argv[2:]:
        layout, folder, rows = BOARDS[key]
        c = sqlite3.connect(os.path.join(CACHE, 'snap', f'm{layout}.db'))
        q = f"""select b.name,b.setter_username,b.frames,b.created_at,s.angle,s.display_difficulty,
                       s.benchmark_difficulty,s.ascensionist_count,s.quality_average
                from board_climbs b join board_climb_stats s on s.climb_uuid=b.uuid
                where b.layout_id={layout} and b.is_listed=1 and coalesce(b.is_draft,0)=0
                  and coalesce(b.is_hidden,0)=0 and coalesce(b.retired_by_reset,0)=0
                  and s.display_difficulty is not null"""
        out, seen = [], set()
        for name, setter, frames, created, angle, diff, bench, asc, qa in c.execute(q):
            S, M, E, ok = [], [], [], True
            for p, r in re.findall(r'p(\d+)r(\d+)', frames or ''):
                h = hold_name(int(p), rows)
                if h is None:
                    ok = False
                    break
                {"42": S, "43": M, "44": E}.get(r, M).append(h)
            if not ok or not S or not E:
                continue
            k = (name, angle, tuple(S), tuple(M), tuple(E))
            if k in seen:
                continue
            seen.add(k)
            g = FONT.get(int(round(bench if bench is not None else diff)), "?")
            clean = lambda s: re.sub(r'[\t\r\n]+', ' ', (s or '')).strip()
            out.append([clean(name) or "Unnamed", g, clean(setter), int(asc or 0), 1 if bench is not None else 0,
                        angle or 0, ",".join(S), ",".join(M), ",".join(E), (created or "")[:10],
                        f"{qa:.1f}" if qa else ""])
        out.sort(key=lambda r: (-r[4], -r[3]))
        with gzip.open(os.path.join(OUT, f'problems_{key}.tsv.gz'), 'wt', encoding='utf-8') as f:
            f.write("name\tgrade\tsetter\trepeats\tbenchmark\tangle\tstart\tmoves\tend\tdate\tstars\n")
            for r in out:
                f.write("\t".join(map(str, r)) + "\n")
        print(key, len(out), 'problems')


if __name__ == '__main__':
    main()
