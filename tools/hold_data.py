#!/usr/bin/env python3
"""Makes assets/holds.tsv: for every hold of every board, which way its arrow points, how hard the
problems that use it usually are, whether it has room for two hands, and how hard it is to hold.
The app reads it as HoldInfo.

  python3 tools/hold_data.py          (needs numpy)

Columns: board, hold, arrow, how sure, usual grade x 10 at 40 degrees, at 25 degrees, room for two
hands (0 to 100), hard to hold x 10 at 40 degrees, at 25 degrees.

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
about 14 cm is half-way), moved by what climbers do: every problem that starts on this hold alone
(both hands on it) counts for it, and problems that give it a second start hold count a little
against.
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
        first = 1 / (1 + math.exp(-(length - 14) / 2.0))
        out[h] = (4 * first + sole[h]) / (4 + sole[h] + 0.05 * two[h])
    return out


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
    n = 0
    with open(os.path.join(ASSETS, 'holds.tsv'), 'w') as f:
        for b in BOARDS:
            holds = [line.split('\t')[0] for line in open(os.path.join(ASSETS, f'holdsets_{b}.txt'))]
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
                f.write(f'{b}\t{h}\t{a}\t{sure}\t{round(g40 * 10)}\t{round(g25 * 10)}\t{round(room[h] * 100)}'
                        f'\t{round(h40[i] * 10)}\t{round(h25[i] * 10)}\n')
                n += 1
    print(n, 'holds,', sum(1 for v in arrows.values() if v[0] >= 0), 'with an arrow')


if __name__ == '__main__':
    main()
