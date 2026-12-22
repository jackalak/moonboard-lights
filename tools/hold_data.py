#!/usr/bin/env python3
"""Makes assets/holds.tsv: for every hold of every board, which way its arrow points and how hard
the problems that use it usually are. The app reads it as HoldInfo.

  python3 tools/hold_data.py

Arrows come from tools/hold_arrows.tsv (see the README: from the hold setup lists where there
is one, and by matching hold pictures where there isn't). The usual grade of a hold is
the average grade of the problems with 5 or more repeats that use it, at 40 and at 25 degrees,
pulled toward the board's average where a hold is seldom used. Where a board has few problems at
25 degrees, a hold's 25 degree grade leans on its 40 degree grade less the usual difference.
"""
import gzip, os, collections

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', 'assets')
BOARDS = ['2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025']
GRADES = ["5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+", "7B", "7B+", "7C", "7C+", "8A", "8A+",
          "8B", "8B+", "8C", "8C+"]
K = 20


def usual_grades(board):
    tot = {40: collections.defaultdict(float), 25: collections.defaultdict(float)}
    cnt = {40: collections.defaultdict(float), 25: collections.defaultdict(float)}
    allg = {40: [], 25: []}
    with gzip.open(os.path.join(ASSETS, f'problems_{board}.tsv.gz'), 'rt', encoding='utf-8') as f:
        for line in f:
            x = line.rstrip('\n').split('\t')
            if len(x) < 9 or x[1] not in GRADES or not x[3].isdigit() or x[5] not in ('40', '25'):
                continue
            if int(x[3]) < 5 and x[4] != '1':
                continue
            a, g = int(x[5]), GRADES.index(x[1])
            allg[a].append(g)
            for h in {h for part in x[6:9] for h in part.split(',') if h}:
                tot[a][h] += g
                cnt[a][h] += 1
    mean40 = sum(allg[40]) / len(allg[40]) if allg[40] else 5.0
    mean25 = sum(allg[25]) / len(allg[25]) if len(allg[25]) >= 200 else mean40 - 2.2
    out = {}
    holds = [line.split('\t')[0] for line in open(os.path.join(ASSETS, f'holdsets_{board}.txt'))]
    for h in holds:
        g40 = (tot[40][h] + K * mean40) / (cnt[40][h] + K)
        prior = g40 - (mean40 - mean25)
        g25 = (tot[25][h] + K * prior) / (cnt[25][h] + K)
        out[h] = (g40, max(0.0, g25))
    return out


def main():
    arrows = {}
    path = os.path.join(HERE, 'hold_arrows.tsv')
    if os.path.exists(path):
        for line in open(path):
            b, h, a, sure = line.rstrip('\n').split('\t')[:4]
            arrows[(b, h)] = (int(a), int(sure))
    n = 0
    with open(os.path.join(ASSETS, 'holds.tsv'), 'w') as f:
        for b in BOARDS:
            for h, (g40, g25) in usual_grades(b).items():
                a, sure = arrows.get((b, h), (-1, 0))
                f.write(f'{b}\t{h}\t{a}\t{sure}\t{round(g40 * 10)}\t{round(g25 * 10)}\n')
                n += 1
    print(n, 'holds,', sum(1 for v in arrows.values() if v[0] >= 0), 'with an arrow')


if __name__ == '__main__':
    main()
