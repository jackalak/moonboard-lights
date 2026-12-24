#!/usr/bin/env python3
"""Fits the small net Moves.gradeNet uses for the editor's "Guess", from the same moves.tsv as
tools/fit_grade.py (made by tools/DumpMoves.java), and says how it does against the straight
line of fit_grade.py on the same problems left out of both fits.

  python3 tools/fit_grade_net.py moves.tsv [out.txt]

The net: the 20 numbers of Moves.features (each less its mean, over its spread) -> 24 -> 24 -> 1.
out.txt gets, for 40 and for 25 degrees, one line of numbers: means, spreads, then the weights
layer by layer (see Moves.Net). Needs PyTorch on the PC only; the app reads the numbers.
"""
import sys, numpy as np, torch, torch.nn as nn
torch.set_num_threads(4)
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[1])]
H = 24
lines = []
for ang in ('40', '25'):
    rng = np.random.RandomState(0) if ang == '40' else rng      # the very split fit_grade.py makes
    R = [r for r in rows if r[1] == ang and int(r[2]) <= 9]
    X = np.array([[float(v) for v in r[5:25]] for r in R], dtype=np.float64); X[:, 12:14] = 0
    y = np.array([float(r[2]) for r in R]); wt = np.array([3.0 if r[3] == '1' else 1.0 for r in R])
    te = rng.rand(len(R)) < 0.15
    A, t, ww = X[~te], y[~te], wt[~te]
    sd = A.std(0); sd[0] = 0
    w = np.linalg.solve((A * ww[:, None]).T @ A + 0.05 * ww.sum() * np.diag(sd ** 2) + 1e-6 * np.eye(A.shape[1]), (A * ww[:, None]).T @ t)
    line = np.clip(X[te] @ w, 0, 18)
    mu = A.mean(0); sp = A.std(0); sp[sp < 1e-6] = 1.0; mu[0] = 0; sp[0] = 1
    Xn = torch.tensor((A - mu) / sp, dtype=torch.float32); Yn = torch.tensor(t, dtype=torch.float32); Wn = torch.tensor(ww, dtype=torch.float32)
    Xt = torch.tensor((X[te] - mu) / sp, dtype=torch.float32)
    torch.manual_seed(7)
    net = nn.Sequential(nn.Linear(20, H), nn.ReLU(), nn.Linear(H, H), nn.ReLU(), nn.Linear(H, 1))
    opt = torch.optim.Adam(net.parameters(), 2e-3, weight_decay=3e-5)
    sched = torch.optim.lr_scheduler.StepLR(opt, 12, 0.4)
    for ep in range(36):
        perm = torch.randperm(len(Yn))
        for i in range(0, len(Yn), 128):
            idx = perm[i:i + 128]; opt.zero_grad()
            (nn.functional.smooth_l1_loss(net(Xn[idx]).squeeze(1), Yn[idx], reduction='none') * Wn[idx]).mean().backward(); opt.step()
        sched.step()
    with torch.no_grad(): raw = net(Xt).squeeze(1).numpy().astype(np.float64)
    # Never far from the line: a net can go anywhere on a kind of problem it has not seen.
    p = np.clip(np.clip(raw, line - 1.5, line + 1.5), 0, 18)
    b = np.array([r[3] == '1' for r in R])[te]; yt = y[te]
    def say(name, q):
        d = q - yt; e = (b & (yt <= 7))
        print('%s deg  %-22s %.3f grades off on average, %.1f%% within one, %.1f%% within two, exact (rounded) %.1f%%; benchmarks 5+ to 7A (%d): %.3f off; bias %+.2f'
              % (ang, name, abs(d).mean(), 100 * (abs(d) <= 1).mean(), 100 * (abs(d) <= 2).mean(), 100 * (np.round(q) == yt).mean(), e.sum(), abs(d[e]).mean(), d.mean()))
    print('%s degrees: %d problems, %d held out' % (ang, len(R), te.sum()))
    say('straight line:', line); say('net:', np.clip(raw, 0, 18)); say('net, kept near line:', p)
    for g in range(0, 10):
        m = yt == g
        if m.sum() >= 20: print('      true %d: n=%5d  line %.2f  net %.2f' % (g, m.sum(), line[m].mean(), p[m].mean()))
    for board in sorted(set(r[0] for r in R)):
        m = np.array([r[0] == board for r in R])[te]
        if m.sum() >= 30: print('      %-9s n=%5d  line %.3f off  net %.3f off' % (board, m.sum(), abs(line[m] - yt[m]).mean(), abs(p[m] - yt[m]).mean()))
    sdict = net.state_dict()
    nums = list(mu) + list(sp)
    for k in ('0.weight', '0.bias', '2.weight', '2.bias', '4.weight', '4.bias'): nums += list(sdict[k].numpy().astype(np.float64).ravel())
    lines.append(ang + ' ' + ' '.join('%.6g' % v for v in nums))
if len(sys.argv) > 2:
    open(sys.argv[2], 'w').write('\n'.join(lines) + '\n'); print('wrote', sys.argv[2], [len(l.split()) - 1 for l in lines], 'numbers')
