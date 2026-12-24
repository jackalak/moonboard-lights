#!/usr/bin/env python3
"""Fits the weights Moves.grade uses, from moves.tsv (made by tools/DumpMoves.java: one line for every
benchmark and every problem with 10 or more repeats, with the features Moves.features works out).

  python3 tools/fit_grade.py moves.tsv

Prints the two arrays to paste into Moves.java, and how far off the fit is on problems it did not see.
"""
import sys, numpy as np
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
rng = np.random.RandomState(0)
for ang in ('40', '25'):
    R = [r for r in rows if r[1] == ang and int(r[2]) <= 9]            # up to 7B: the grades the setter works in, and a little over
    X = np.array([[float(v) for v in r[5:25]] for r in R]); X[:, 12:14] = 0   # what a move costs repeats the other features: left out
    y = np.array([float(r[2]) for r in R])
    wt = np.array([3.0 if r[3] == '1' else 1.0 for r in R])           # benchmarks count three times
    te = rng.rand(len(R)) < 0.15
    # Ridge: features that say nearly the same thing (how the holds are held, what a move costs)
    # share the weight between them instead of one going far up and the other far down.
    A, t, ww = X[~te], y[~te], wt[~te]
    sd = A.std(0); sd[0] = 0
    w = np.linalg.solve((A * ww[:, None]).T @ A + 0.05 * ww.sum() * np.diag(sd ** 2) + 1e-6 * np.eye(A.shape[1]), (A * ww[:, None]).T @ t)
    p = np.clip(X[te] @ w, 0, 18); d = p - y[te]
    b = np.array([r[3] == '1' for r in R])[te]
    print('// %s degrees: %d problems; on %d held out: %.2f grades off on average, %.0f%% within one, %.0f%% within two; benchmarks 5+ to 7A (%d): %.2f off'
          % (ang, len(R), te.sum(), abs(d).mean(), 100 * (abs(d) <= 1).mean(), 100 * (abs(d) <= 2).mean(), (b & (y[te] <= 7)).sum(), abs(d[b & (y[te] <= 7)]).mean()))
    for g in range(0, 8):
        m = y[te] == g
        if m.sum() >= 20: print('//    true %d: n=%4d, estimate on average %.2f' % (g, m.sum(), p[m].mean()))
    print('static float[] W%s = {%s};' % (ang, ', '.join('%.4ff' % v for v in w)))
