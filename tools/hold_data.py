#!/usr/bin/env python3
"""Makes assets/holds.tsv: for every hold of every board, which way its arrow points, how hard the
problems that use it usually are, whether it has room for two hands, and how hard it is to hold.
The app reads it as HoldInfo.

  python3 tools/hold_data.py          (needs numpy)

Columns: board, hold, arrow, how sure, usual grade x 10 at 40 degrees, at 25 degrees, room for two
hands (0 to 100), hard to hold x 10 at 40 degrees, at 25 degrees, how the hold is held coming from
the left, and coming from the right (0 down pull, 1 side pull, 2 gaston, 3 undercling, -1 not known).

It also keeps hold_labels.tsv (in the project's top folder): one row for every hold, in words, for
people to read and to correct. This script fills in the rows that are missing from what it works
out, and never changes a row that is there. What the file says then wins over what is worked out:

  arrow            N NE E SE S SW W NW (the way the hold's arrow points on the wall), or ?
  from the left    down pull, side pull, gaston or undercling: how the hold is held when you come
  from the right   to it from that side. Left empty, they follow from the arrow (see RULE below).
  two hands        yes, tight or no: can both hands be on it
  how good         easy (a jug), medium, or hard (small or slippery)

A hold whose "two hands" or "how good" differs from what the numbers say gets the middle value of
the word in the file (ROOM_AT, HARD_AT).

Arrows come from tools/hold_arrows.tsv: from MoonBoard's hold setup lists ("file": all of 2016,
2017, 2019 and 2024, and most of the Mini 2020) and by matching hold pictures where there is no
list ("matched": the 2010 board and the Mini 2025).

The usual grade of a hold is the average grade of the problems with 5 or more repeats that use it,
at 40 and at 25 degrees, pulled toward the board's average where a hold is seldom used. Where a
board has few problems at 25 degrees, a hold's 25 degree grade leans on its 40 degree grade less
the usual difference.

Hard to hold is not the hold's size. For each board and angle, every problem with 5 or more
repeats (and every benchmark) says "my grade is the average of what my holds add, and a bit for
how many holds I have", and what each hold adds is worked out for all holds together (a ridge
fit). So a good hold that turns up in hard problems only because it sits among bad holds is not
blamed for them, and a small hold that is easy to hang is not called hard. The number is in
grades above (+) or below (-) the board's middle hold. The top row is left at 0: every problem
ends there, so the fit cannot tell those holds from the rest of the problem.

Room for two hands: a first guess from the hold's length in the pictures (tools/hold_sizes.tsv;
about 15 cm is half-way: two hands side by side with all their fingers take about 16), moved by
what climbers do: every problem that starts on this hold alone (both hands on it) counts for it,
and problems that give it a second start hold count a little against. Up to 4.14 half-way was
14 cm and a start counted twice as much: on the wall, holds came out as fine for a match that
take two fingers of each hand. A start is from the ground, with time to arrange the fingers; a
match in the middle of a problem is not.
"""
import gzip, math, os, collections
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', 'assets')
BOARDS = ['2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025']
GRADES = ["5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+", "7B", "7B+", "7C", "7C+", "8A", "8A+",
          "8B", "8B+", "8C", "8C+"]
K = 20


def problems(board):
    """(angle, grade, holds, start holds) of every benchmark and every problem with 5 or more repeats."""
    out = []
    with gzip.open(os.path.join(ASSETS, f'problems_{board}.tsv.gz'), 'rt', encoding='utf-8') as f:
        for line in f:
            x = line.rstrip('\n').split('\t')
            if len(x) < 9 or x[1] not in GRADES or not x[3].isdigit() or x[5] not in ('40', '25'):
                continue
            if int(x[3]) < 5 and x[4] != '1':
                continue
            out.append((int(x[5]), GRADES.index(x[1]), {h for part in x[6:9] for h in part.split(',') if h},
                        [h for h in x[6].split(',') if h]))
    return out


def usual_grades(board, probs, holds):
    tot = {40: collections.defaultdict(float), 25: collections.defaultdict(float)}
    cnt = {40: collections.defaultdict(float), 25: collections.defaultdict(float)}
    allg = {40: [], 25: []}
    for a, g, hs, _ in probs:
        allg[a].append(g)
        for h in hs:
            tot[a][h] += g
            cnt[a][h] += 1
    mean40 = sum(allg[40]) / len(allg[40]) if allg[40] else 5.0
    mean25 = sum(allg[25]) / len(allg[25]) if len(allg[25]) >= 200 else mean40 - 2.2
    out = {}
    for h in holds:
        g40 = (tot[40][h] + K * mean40) / (cnt[40][h] + K)
        prior = g40 - (mean40 - mean25)
        g25 = (tot[25][h] + K * prior) / (cnt[25][h] + K)
        out[h] = (g40, max(0.0, g25))
    return out


def hard_to_hold(probs, holds, angle, lean=None, lam=1.0):
    """What each hold adds to a problem's grade, less the middle hold's; None with too few problems."""
    idx = {h: i for i, h in enumerate(holds)}
    pr = [(g, [idx[h] for h in hs if h in idx]) for a, g, hs, _ in probs if a == angle]
    pr = [p for p in pr if p[1]]
    if len(pr) < 300:
        return None
    n = len(holds)
    y = np.array([g for g, _ in pr], float)
    X = np.zeros((len(pr), n + 2))
    for i, (_, hs) in enumerate(pr):
        X[i, hs] = 1.0 / len(hs)
        X[i, n] = 1
        X[i, n + 1] = len(hs)
    prior = np.zeros(n + 2) if lean is None else np.concatenate([lean, [0, 0]])
    pen = np.eye(n + 2) * lam * len(pr) / 10000.0
    pen[n, n] = pen[n + 1, n + 1] = 0
    w = prior + np.linalg.solve(X.T @ X + pen, X.T @ (y - X @ prior))
    d = w[:n]
    last = max(int(h[1:]) for h in holds)
    top = np.array([int(h[1:]) == last for h in holds])
    d = d - np.median(d[~top])
    d[top] = 0
    return np.clip(d, -9, 9)


def room_for_two(board, probs, holds, sizes):
    sole, two = collections.Counter(), collections.Counter()
    for _, _, _, S in probs:
        if len(S) == 1:
            sole[S[0]] += 1
        else:
            for h in S:
                two[h] += 1
    out = {}
    for h in holds:
        length = sizes.get((board, h), (0, 13.0, 0))[1]
        first = 1 / (1 + math.exp(-(length - 15) / 1.75))
        out[h] = (4 * first + 0.5 * sole[h]) / (4 + 0.5 * sole[h] + 0.05 * two[h])
    return out


# ---------------------------------------------------------------- the labels people can edit

LABELS = os.path.join(HERE, '..', 'hold_labels.tsv')
HEADER = ['board', 'hold', 'hold set', 'no. in set', 'arrow', 'from the left', 'from the right', 'two hands',
          'how good', 'arrow from', 'note']
DIRS = ['N', 'NE', 'E', 'SE', 'S', 'SW', 'W', 'NW']
GRIPS = ['down pull', 'side pull', 'gaston', 'undercling']
# The arrow is moulded into the hold and points at its best edge, so the hold is pulled the other
# way. Arrow up: pulled straight down. Arrow up and to the right, or to the right: pulled to the
# left, a side pull with the body on its left (coming from the left) and a gaston coming from the
# right. Arrow down: an undercling. Arrow down and to one side: an undercling from the good side,
# and as bad as a gaston from the other.
RULE = {'N': (0, 0), 'NE': (1, 2), 'E': (1, 2), 'SE': (3, 2), 'S': (3, 3), 'SW': (2, 3), 'W': (2, 1), 'NW': (2, 1)}
ROOM_WORDS = ['no', 'tight', 'yes']
ROOM_AT = {'no': 0.10, 'tight': 0.45, 'yes': 0.90}
GOOD_WORDS = ['easy', 'medium', 'hard']
HARD_AT = {'easy': -3.0, 'medium': 0.0, 'hard': 2.5}
SOURCE = {2: 'setup list', 1: 'picture', 0: 'unknown'}


def room_word(room):
    return 'yes' if room >= 0.60 else 'tight' if room >= 0.30 else 'no'


def good_word(hard40):
    return 'easy' if hard40 <= -1.2 else 'hard' if hard40 >= 1.0 else 'medium'


def read_labels():
    """(board, hold) -> the row as a dict; and the rows in the file's order."""
    rows, by = [], {}
    if not os.path.exists(LABELS):
        return rows, by
    with open(LABELS, encoding='utf-8') as f:
        for n, line in enumerate(f):
            cells = [c.strip() for c in line.rstrip('\n').rstrip('\r').split('\t')]
            if n == 0 and cells[:2] == HEADER[:2]:
                continue
            if len(cells) < 2 or not cells[0]:
                continue
            cells += [''] * (len(HEADER) - len(cells))
            row = dict(zip(HEADER, cells[:len(HEADER)]))
            rows.append(row)
            by[(row['board'], row['hold'].upper())] = row
    return rows, by


def write_labels(rows):
    def place(r):
        # The four big boards first, then the Minis, then the old 2010 board.
        order = [x for x in BOARDS if x != '2010'] + ['2010']
        b = order.index(r['board']) if r['board'] in order else 99
        h = r['hold']
        return b, int(h[1:]) if h[1:].isdigit() else 99, h[:1]
    with open(LABELS, 'w', encoding='utf-8') as f:
        f.write('\t'.join(HEADER) + '\n')
        for r in sorted(rows, key=place):           # board by board, from the bottom row up, A to K
            f.write('\t'.join(r[k] for k in HEADER) + '\n')


def word(cell, words):
    """The word of the list the cell means (any case, "sidepull" or "side" for "side pull"), or None."""
    c = cell.lower().replace('-', ' ').replace('_', ' ').strip()
    for w in words:
        if c == w.lower() or c.replace(' ', '') == w.lower().replace(' ', '') or (c and w.lower().startswith(c) and len(c) >= 3):
            return w
    return None


def main():
    arrows = {}
    path = os.path.join(HERE, 'hold_arrows.tsv')
    if os.path.exists(path):
        for line in open(path):
            b, h, a, sure = line.rstrip('\n').split('\t')[:4]
            arrows[(b, h)] = (int(a), int(sure))
    sizes = {}
    path = os.path.join(HERE, 'hold_sizes.tsv')
    if os.path.exists(path):
        for line in open(path):
            b, h, area, length, width = line.rstrip('\n').split('\t')
            sizes[(b, h)] = (float(area), float(length), float(width))
    names = {}
    path = os.path.join(HERE, 'hold_arrows.tsv')
    if os.path.exists(path):
        for line in open(path):
            x = line.rstrip('\n').split('\t')
            if len(x) >= 6:
                names[(x[0], x[1])] = x[5]
    label_rows, labels = read_labels()
    added = changed = 0
    odd = []
    n = 0
    with open(os.path.join(ASSETS, 'holds.tsv'), 'w') as f:
        for b in BOARDS:
            lines = [line.rstrip('\n').split('\t') for line in open(os.path.join(ASSETS, f'holdsets_{b}.txt'))]
            holds = [x[0] for x in lines]
            set_name = {x[0]: (x[2] if len(x) > 2 else '') for x in lines}
            last_row = max(int(h[1:]) for h in holds)
            probs = problems(b)
            usual = usual_grades(b, probs, holds)
            room = room_for_two(b, probs, holds, sizes)
            h40 = hard_to_hold(probs, holds, 40)
            if h40 is None:
                h40 = np.zeros(len(holds))
            # With few problems at 25 degrees, a hold is as hard as at 40 unless they say otherwise.
            h25 = hard_to_hold(probs, holds, 25, lean=0.8 * h40, lam=3.0)
            if h25 is None:
                h25 = 0.8 * h40
            for i, h in enumerate(holds):
                a, sure = arrows.get((b, h), (-1, 0))
                g40, g25 = usual[h]
                rm, d40, d25 = room[h], float(h40[i]), float(h25[i])
                row = labels.get((b, h))
                if row is None:
                    # A hold the file doesn't have yet: its row, from what was worked out.
                    d = DIRS[(a // 45) % 8] if a >= 0 else '?'
                    note = ''
                    if int(h[1:]) == last_row:
                        note = 'top row: "how good" is a guess (every problem ends here)'
                    elif b == '2010':
                        note = 'too few problems on this board to tell how good it is'
                    row = {'board': b, 'hold': h, 'hold set': set_name.get(h, ''), 'no. in set': names.get((b, h), ''),
                           'arrow': d, 'from the left': GRIPS[RULE[d][0]] if d in RULE else '?',
                           'from the right': GRIPS[RULE[d][1]] if d in RULE else '?',
                           'two hands': room_word(rm), 'how good': good_word(d40), 'arrow from': SOURCE.get(sure, 'unknown'),
                           'note': note}
                    label_rows.append(row)
                    labels[(b, h)] = row
                    added += 1
                # What the file says wins.
                d = row['arrow'].upper()
                if d in DIRS:
                    if a != DIRS.index(d) * 45:
                        a, sure, changed = DIRS.index(d) * 45, 2, changed + 1
                elif d not in ('', '?'):
                    odd.append(f'{b} {h}: arrow "{row["arrow"]}"')
                elif a >= 0 and d == '?':
                    a, sure, changed = -1, 0, changed + 1
                rule = RULE.get(DIRS[(a // 45) % 8]) if a >= 0 else None
                grip = []
                for k, key in enumerate(('from the left', 'from the right')):
                    w = word(row[key], GRIPS)
                    if w is None and row[key] not in ('', '?'):
                        odd.append(f'{b} {h}: {key} "{row[key]}"')
                    g = GRIPS.index(w) if w is not None else rule[k] if rule else -1
                    if rule and g != rule[k]:
                        changed += 1
                    grip.append(g)
                w = word(row['two hands'], ROOM_WORDS)
                if w is None and row['two hands']:
                    odd.append(f'{b} {h}: two hands "{row["two hands"]}"')
                if w is not None and w != room_word(rm):
                    rm, changed = ROOM_AT[w], changed + 1
                w = word(row['how good'], GOOD_WORDS)
                if w is None and row['how good']:
                    odd.append(f'{b} {h}: how good "{row["how good"]}"')
                if w is not None and w != good_word(d40):
                    d40, d25, changed = HARD_AT[w], 0.8 * HARD_AT[w], changed + 1
                f.write(f'{b}\t{h}\t{a}\t{sure}\t{round(g40 * 10)}\t{round(g25 * 10)}\t{round(rm * 100)}'
                        f'\t{round(d40 * 10)}\t{round(d25 * 10)}\t{grip[0]}\t{grip[1]}\n')
                n += 1
    if added:
        write_labels(label_rows)
    print(n, 'holds,', sum(1 for v in arrows.values() if v[0] >= 0), 'with an arrow on file;',
          added, 'rows added to hold_labels.tsv;', changed, 'cells of it differ from what was worked out')
    for o in odd:
        print('  not understood, left as worked out:', o)


if __name__ == '__main__':
    main()
