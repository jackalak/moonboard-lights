#!/usr/bin/env python3
"""The hold list as a spreadsheet with a picture of every hold, and back again.

  python3 tools/hold_sheet.py make <cache-dir> [hold_labels.xlsx]
      hold_labels.tsv -> a spreadsheet for Google Sheets, Excel or LibreOffice: a tab per board, a
      row per hold, its picture the way it sits on the wall, and lists to choose the words from.
      <cache-dir> holds the hold-set pictures, as for tools/build_assets.py.

  python3 tools/hold_sheet.py back <the edited file.xlsx> [--look]
      the edited spreadsheet -> hold_labels.tsv. Says what changed; with --look it writes nothing.
      Then: python3 tools/hold_data.py, and build the app.

Needs openpyxl.
"""
import io
import os
import sys
from concurrent.futures import ProcessPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import hold_data as hd

SIGNS = {'N': '↑', 'NE': '↗', 'E': '→', 'SE': '↘', 'S': '↓', 'SW': '↙', 'W': '←', 'NW': '↖'}
ARROWS = [f'{SIGNS[d]} {d}' for d in hd.DIRS] + ['?']
CHOICES = {'arrow': ARROWS, 'from the left': hd.GRIPS + ['?'], 'from the right': hd.GRIPS + ['?'],
           'two hands': hd.ROOM_WORDS, 'how good': hd.GOOD_WORDS}
YOURS = ['arrow', 'from the left', 'from the right', 'harder from', 'two hands', 'how good', 'note']
COLUMNS = ['board', 'hold', 'picture'] + YOURS + ['hold set', 'no. in set', 'arrow from']
WIDTHS = [10, 7, 9, 9, 13, 14, 13, 11, 11, 46, 22, 11, 12]
BOARDS = ['2016', '2017', '2019', '2024', 'mini2020', 'mini2025', '2010']
SHOWN = 56                                                  # how high a picture is in the sheet, in screen pixels
PX = 120                                                    # pixels a hold in the stored pictures (the source has about 50)
BEHIND = (186, 196, 207)


# ---------------------------------------------------------------- the pictures

def cut_set(job):
    """Every hold of one hold set cut out by itself: {hold: (jpeg, its width in pixels)}."""
    cache, board, name, holds = job
    argv, sys.argv = sys.argv, ['build_assets', cache]
    import build_assets as b
    sys.argv = argv
    import numpy as np
    from PIL import Image
    from scipy import ndimage
    b.CELL = PX
    folder, rows = b.BOARDS[board][1:]
    fname = next(f for sid, (n, f) in b.SETS.items() if n == name
                 and os.path.exists(os.path.join(cache, 'sets', f'{folder}__{f}.png')))
    im = np.asarray(b.picture(folder, fname, rows)).copy()
    part, _ = ndimage.label(im[..., 3] > 158)               # (a shadow is never this dark)
    size = np.bincount(part.ravel())
    part[np.isin(part, np.where(size < 60)[0])] = 0
    near = ndimage.distance_transform_edt(part == 0, return_distances=False, return_indices=True)
    owner = part[near[0], near[1]]                          # the shadow belongs to the nearest hold
    at = {h: ((ord(h[0]) - 64) * PX, (rows + 1 - int(h[1:])) * PX) for h in holds}
    whose = {h: owner[y, x] for h, (x, y) in at.items()}
    out = {}
    for h, (x, y) in at.items():
        mine = owner == whose[h]
        shared = [o for o in holds if o != h and whose[o] == whose[h]]
        if shared:                                          # two holds that touch: each keeps the part nearest to it
            yy, xx = np.mgrid[0:im.shape[0], 0:im.shape[1]]
            d = np.hypot(xx - x, yy - y)
            for o in shared:
                mine &= d <= np.hypot(xx - at[o][0], yy - at[o][1])
        ys, xs = np.nonzero(mine & (part > 0))
        x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
        half = int(max(0.42 * PX, 0.56 * max(x1 - x0, y1 - y0)))
        cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
        one = im.copy()
        one[..., 3] = np.where(mine, one[..., 3], 0)
        pic = Image.new('RGBA', (2 * half, 2 * half), BEHIND + (255,))
        pic.alpha_composite(Image.fromarray(one, 'RGBA').crop((cx - half, cy - half, cx + half, cy + half)))
        buf = io.BytesIO()
        pic.convert('RGB').save(buf, 'JPEG', quality=94, subsampling=0)
        out[h] = (buf.getvalue(), 2 * half, len(shared), float(np.hypot(cx - x, cy - y)) / PX)
    return board, out


# ---------------------------------------------------------------- making the sheet

def make(cache, path):
    from openpyxl import Workbook
    from openpyxl.drawing.image import Image as Picture
    from openpyxl.drawing.spreadsheet_drawing import AnchorMarker, TwoCellAnchor
    from openpyxl.formatting.rule import FormulaRule
    from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
    from openpyxl.utils import get_column_letter as letter
    from openpyxl.worksheet.datavalidation import DataValidation

    rows, _ = hd.read_labels()
    jobs = {}
    for r in rows:
        jobs.setdefault((r['board'], r['hold set']), []).append(r['hold'].upper())
    pictures, touching = {}, []
    with ProcessPoolExecutor(4) as pool:
        for board, got in pool.map(cut_set, [(cache, b, s, h) for (b, s), h in jobs.items()]):
            for h, x in got.items():
                pictures[(board, h)] = x
                if x[2]:
                    touching.append(f'{board} {h}')

    font, bold = Font(name='Arial', size=10), Font(name='Arial', size=10, bold=True)
    grey = Font(name='Arial', size=10, color='6B7280')
    head = Font(name='Arial', size=10, bold=True, color='FFFFFF')
    line = Border(bottom=Side(style='thin', color='D9DDE3'))
    middle = Alignment(horizontal='center', vertical='center', wrap_text=True)
    left = Alignment(horizontal='left', vertical='center', wrap_text=True)
    wb = Workbook()
    guide(wb.active, bold, font, left)
    for board in BOARDS:
        ws = wb.create_sheet(board)
        mine = [r for r in rows if r['board'] == board]
        for c, (name, wide) in enumerate(zip(COLUMNS, WIDTHS), 1):
            cell = ws.cell(1, c, name)
            cell.font, cell.alignment = head, middle
            cell.fill = PatternFill('solid', fgColor='1F4E79' if name in YOURS else '5B6470')
            ws.column_dimensions[letter(c)].width = wide
        ws.row_dimensions[1].height = 30
        pic_col = COLUMNS.index('picture')
        for n, r in enumerate(mine, 2):
            ws.row_dimensions[n].height = (SHOWN + 4) * 0.75
            for c, name in enumerate(COLUMNS, 1):
                v = r.get(name, '')
                if name == 'arrow':
                    v = f'{SIGNS[v]} {v}' if v in SIGNS else v
                elif name == 'no. in set' and v.isdigit():
                    v = int(v)
                cell = ws.cell(n, c, v or None)
                cell.font = bold if name == 'hold' else font if name in YOURS else grey
                cell.alignment = left if name in ('note', 'hold set') else middle
                cell.border = line
            pic = Picture(io.BytesIO(pictures[(board, r['hold'].upper())][0]))
            emu = 9525
            pic.anchor = TwoCellAnchor(editAs='twoCell', _from=AnchorMarker(pic_col, 5 * emu, n - 1, 2 * emu),
                                       to=AnchorMarker(pic_col, (5 + SHOWN) * emu, n - 1, (2 + SHOWN) * emu))
            ws.add_image(pic)
        last = len(mine) + 1
        for name, words in CHOICES.items():
            c = letter(COLUMNS.index(name) + 1)
            dv = DataValidation(type='list', formula1='"' + ','.join(words) + '"', allow_blank=True, showErrorMessage=True,
                                errorTitle='Not one of the words', error='Please choose one of: ' + ', '.join(words))
            dv.add(f'{c}2:{c}{last}')
            ws.add_data_validation(dv)
        a = letter(COLUMNS.index('arrow') + 1)
        ws.conditional_formatting.add(f'{a}2:{letter(COLUMNS.index("from the right") + 1)}{last}', FormulaRule(
            formula=[f'${a}2="?"'], fill=PatternFill('solid', bgColor='FFE699')))
        ws.freeze_panes = 'D2'
        ws.auto_filter.ref = f'A1:{letter(len(COLUMNS))}{last}'
        ws.sheet_view.zoomScale = 100
        ws.page_setup.orientation, ws.page_setup.fitToWidth, ws.page_setup.fitToHeight = 'landscape', 1, 0
        ws.sheet_properties.pageSetUpPr.fitToPage = True
        ws.print_title_rows = '1:1'
    wb.active = 1
    for ws in wb.worksheets:
        ws.sheet_view.tabSelected = ws.title == BOARDS[0]
    wb.save(path)
    print(path, round(os.path.getsize(path) / 1e6, 1), 'MB,', len(rows), 'holds,', len(pictures), 'pictures')
    if touching:
        print('holds that touch in the picture and were cut apart:', ', '.join(touching))
    return pictures


def guide(ws, bold, font, left):
    ws.title = 'Guide'
    lines = [
        ('How to use this list', None),
        ('What to change', 'The columns with a blue heading. Click a cell and choose from the list. The grey ones only say which hold it is.'),
        ('Picture', 'The hold as it sits on the wall. Zoom the sheet in to see it large (Google Sheets: the 100% box; Excel and LibreOffice: Ctrl and the mouse wheel).'),
        ('Arrow', 'Where the arrow moulded into the hold points on the wall; ↑ N is straight up. ? (yellow) = not known yet.'),
        ('From the left, from the right', 'How you hold it when you come to it from that side. If you only change the arrow, these two follow by themselves.'),
        ('Harder from', 'left 0.5 = half a grade harder when you come from the left. right 0.3 works the same way. neither = the same from both sides. Empty = not known.'),
        ('Two hands', 'yes, tight or no: is there room for both hands.'),
        ('How good', 'easy = a jug, medium, hard = small or slippery.'),
        ('Note', 'Anything you like.'),
        ('Filter, but do not sort', 'The filter buttons are safe. After sorting, the pictures can stay behind and end up beside the wrong hold (Google Sheets).'),
        ('Example', '2024, C5: arrow ↗ NE, from the left side pull, from the right gaston, harder from right 0.3, two hands no, how good medium.'),
        ('When you are done', 'Google Sheets: File, Download, Microsoft Excel (.xlsx). Excel or LibreOffice: just save. Then the file goes back into the app with tools/hold_sheet.py back.'),
    ]
    from openpyxl.styles import Font
    for n, (a, b) in enumerate(lines, 1):
        ws.cell(n, 1, a).font = Font(name='Arial', size=14, bold=True) if b is None else bold
        ws.cell(n, 2, b).font = font
        for c in (1, 2):
            ws.cell(n, c).alignment = left
        ws.row_dimensions[n].height = 24 if b is None else 34
    ws.column_dimensions['A'].width, ws.column_dimensions['B'].width = 30, 100
    ws.sheet_view.showGridLines = False


# ---------------------------------------------------------------- and back

def text(v):
    if v is None:
        return ''
    if isinstance(v, float) and v == int(v):
        v = int(v)
    return ' '.join(str(v).split())


def back(path, look):
    from openpyxl import load_workbook
    rows, by = hd.read_labels()
    changes, odd, seen = [], [], set()
    for ws in load_workbook(path, read_only=True, data_only=True).worksheets:
        names = None
        for line in ws.iter_rows(values_only=True):
            cells = [text(v) for v in line]
            if names is None:
                low = [c.lower() for c in cells]
                if 'board' not in low or 'hold' not in low or 'arrow' not in low:
                    break                                   # the guide, or a tab of your own
                names = low
                continue
            new = dict(zip(names, cells))
            key = (new['board'], new['hold'].upper())
            if not key[0] and not key[1]:
                continue
            if key not in by or key in seen:
                odd.append(f'{ws.title}: {key[0]} {key[1]} ' + ('is there twice, the second one is left out' if key in seen else 'is not a hold of the list'))
                continue
            seen.add(key)
            row, was = by[key], dict(by[key])
            if 'arrow' in new:
                d = new['arrow'].upper().split()
                d = d[-1] if d else ''
                d = next((k for k, s in SIGNS.items() if s == d), d)
                if d in hd.DIRS or d in ('', '?'):
                    row['arrow'] = d or '?'
                else:
                    odd.append(f'{key[0]} {key[1]}: arrow "{new["arrow"]}" is not known, left as it was')
            for k in YOURS[1:]:
                if k not in new:
                    continue
                v = new[k]
                if k in CHOICES and v not in ('', '?'):
                    w = hd.word(v, [x for x in CHOICES[k] if x != '?'])
                    if w is None:
                        odd.append(f'{key[0]} {key[1]}: {k} "{v}" is not known, left as it was')
                        continue
                    v = w
                elif k == 'harder from':
                    try:
                        hd.side_numbers(v, None)
                    except (ValueError, IndexError):
                        odd.append(f'{key[0]} {key[1]}: harder from "{v}" is not known, left as it was')
                        continue
                row[k] = v
            if row['arrow'] != was['arrow']:
                row['arrow from'] = 'you'
                # The two "from" words follow the new arrow, unless they were changed as well.
                if row['arrow'] in hd.RULE:
                    for k, g in zip(('from the left', 'from the right'), hd.RULE[row['arrow']]):
                        if row[k] == was[k]:
                            row[k] = hd.GRIPS[g]
            for k in hd.HEADER:
                if row[k] != was[k]:
                    changes.append(f'{key[0]} {key[1]}: {k} "{was[k]}" -> "{row[k]}"')
    missing = [f'{b} {h}' for b, h in by if (b, h) not in seen]
    print(len(seen), 'holds read,', len(changes), 'cells changed' + (' (nothing written)' if look else ''))
    for c in changes[:400]:
        print(' ', c)
    if odd:
        print('Please look at these:')
        for o in odd:
            print(' ', o)
    if missing:
        print(len(missing), 'holds of the list are not in the file; they stay as they are:', ', '.join(missing[:12]))
    if changes and not look:
        hd.write_labels(rows)
        print('hold_labels.tsv written. Next: python3 tools/hold_data.py, then build the app.')
    return changes, odd


if __name__ == '__main__':
    if len(sys.argv) > 2 and sys.argv[1] == 'make':
        make(sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else os.path.join(HERE, '..', 'hold_labels.xlsx'))
    elif len(sys.argv) > 2 and sys.argv[1] == 'back':
        back(sys.argv[2], '--look' in sys.argv)
    else:
        print(__doc__)
