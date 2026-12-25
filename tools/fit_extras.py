#!/usr/bin/env python3
"""What the real problems say about the awkward moves Moves.feel adds for by hand (4.15).

  python3 tools/fit_extras.py moves.tsv

moves.tsv is made by tools/DumpMoves.java: after the 20 numbers of Moves.features come the 7 of
Moves.extras (hard crosses, gastons taken with the other hand on a gaston, gastons, holes over
three on moves to a gaston, squeeze of matches in the middle, holes over three on moves to a side
pull, and to a hold pulled straight down), then the grade Moves.grade gives.

For each angle it fits what is left of the true grade, once the fitted line of fit_grade.py has had
its say, on those 7 numbers, and prints the weights beside the ones set by hand. It changes nothing:
the hand-set weights stay, because the real problems hold few of these moves and where the body is
for a move is a guess (the same reason a bare gaston was set by hand in 4.5).
"""
import sys, re, os, numpy as np
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'local', 'boardlights', 'Moves.java')).read()
names = ['hard crosses', 'two gastons at once', 'gastons', 'holes to a gaston', 'match squeeze', 'holes to a side pull', 'holes to a down pull', 'measured sides (grades)']
for ang in ('40', '25'):
    w = np.array([0.5 if 'BARE_GRADE' in v else float(v.strip().rstrip('f')) for v in re.search(r'W%s = \{([^}]*)\}' % ang, src, re.S).group(1).split(',')])
    R = [r for r in rows if r[1] == ang and int(r[2]) <= 9]
    F = np.array([[float(v) for v in r[5:25]] for r in R]); F[:, 12:14] = 0
    E = np.array([[float(v) for v in r[25:25 + len(names)]] for r in R])
    y = np.array([float(r[2]) for r in R])
    res = y - F @ w
    A = np.hstack([np.ones((len(R), 1)), E])
    lam = 0.02 * len(R) * np.diag([0] + list(E.std(0) ** 2 + 1e-9))
    c = np.linalg.solve(A.T @ A + lam, A.T @ res)
    print('%s degrees, %d problems; the line alone is off by %.2f grades on average' % (ang, len(R), abs(res).mean()))
    for i, n in enumerate(names):
        print('   %-22s in %4.1f%% of problems, on average %.2f a problem; the problems say %+.2f a grade each' % (n, 100 * (E[:, i] > 0).mean(), E[:, i].mean(), c[i + 1]))
    easy = y <= 3
    for i in (0, 1, 4):
        has = E[:, i] > 0
        if (has & easy).sum() >= 20:
            print('   up to 6B: with %-20s true grade less the line %+.2f (%d problems); without, %+.2f' % (
                names[i], res[has & easy].mean(), (has & easy).sum(), res[~has & easy].mean()))
