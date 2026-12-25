#!/usr/bin/env python3
"""Sliding-window fits of the grade, ONE HOLD SET AT A TIME (the holds of each set face their own
way, so nothing is pooled across boards), from the hold sequences tools/DumpSeq.java writes.

  python3 tools/fit_window.py seq.tsv [--holds out.tsv] [--net] [--only 2016]

Two fits for every board and angle, both scored on problems left out of the fit (the same ones
tools/fit_grade_net.py leaves out):

1. Hold by hold, with the side it is come to from. Every hold gets two numbers: what it adds to
   the grade whenever a hand takes it, and how much more (or less) it adds when the hand comes to
   it from the right than from the left ("from the right" = the other hand, and so the body, is
   a column or more to its right). --holds writes them out, with how many uses each rests on:
   that file is tools/hold_sides.tsv, which tools/hold_data.py reads.

2. A small convolutional net: a window of three holds slides along the climb in the order the
   hands take them (--net; needs PyTorch on the PC). Run with a window of one hold as well, the
   difference is what the neighbours of a hold tell.

The straight line of fit_grade.py and the net behind "Guess" are scored beside them.
"""
import sys, os, numpy as np

args = sys.argv[1:]
def opt(name, has_value=False):
    if name not in args: return None if has_value else False
    i = args.index(name); v = args[i + 1] if has_value else True
    del args[i:i + (2 if has_value else 1)]
    return v
HOLDS_OUT = opt('--holds', True); DO_NET = opt('--net'); ONLY = opt('--only', True)
SEQ = args[0]
HERE = os.path.dirname(os.path.abspath(__file__))

rows = [l.rstrip('\n').split('\t') for l in open(SEQ)]
NF = 20

def steps(field):
    out = []
    for s in field.split(';'):
        if not s: continue
        f = s.split('|')
        num = lambda v: float(v) if v != '' else None
        out.append(dict(hold=f[0], hand=int(f[1]), x=float(f[2]), y=float(f[3]), start=f[4] == '1', match=f[5] == '1', cross=f[6] == '1',
                        finish=f[7] == '1', grip=int(f[8]), bare=f[9] == '1', ox=num(f[10]), oy=num(f[11]), fx=num(f[12]), fy=num(f[13])))
    return out

# The very split fit_grade.py and fit_grade_net.py make, so the scores can be set side by side.
rng = np.random.RandomState(0)
test = {}
per_angle = {}
for ang in ('40', '25'):
    idx = [i for i, r in enumerate(rows) if r[1] == ang and int(r[2]) <= 9]
    te = rng.rand(len(idx)) < 0.15
    for i, t in zip(idx, te): test[i] = bool(t)
    per_angle[ang] = idx

def feats(idx):
    X = np.array([[float(v) for v in rows[i][5:5 + NF]] for i in idx], dtype=np.float64); X[:, 12:14] = 0
    return X

# The pooled straight line and the released net, on every row (for the columns "line" and "Guess net").
line_all, net_all = {}, {}
netfile = os.path.join(HERE, '..', 'assets', 'gradenet.txt')
netnums = {l.split()[0]: np.array([float(v) for v in l.split()[1:]]) for l in open(netfile)} if os.path.exists(netfile) else {}
for ang, idx in per_angle.items():
    X = feats(idx); y = np.array([float(rows[i][2]) for i in idx]); ww = np.array([3.0 if rows[i][3] == '1' else 1.0 for i in idx])
    te = np.array([test[i] for i in idx])
    A, t, w_ = X[~te], y[~te], ww[~te]
    sd = A.std(0); sd[0] = 0
    w = np.linalg.solve((A * w_[:, None]).T @ A + 0.05 * w_.sum() * np.diag(sd ** 2) + 1e-6 * np.eye(NF), (A * w_[:, None]).T @ t)
    line = np.clip(X @ w, 0, 18)
    for i, v in zip(idx, line): line_all[i] = v
    if ang in netnums:
        q = netnums[ang]; H = 24; p = 0
        def take(n):
            global p
            v = q[p:p + n]; p += n; return v
        mu = take(NF); sp = take(NF); W0 = take(H * NF).reshape(H, NF); b0 = take(H); W1 = take(H * H).reshape(H, H); b1 = take(H); W2 = take(H); b2 = take(1)
        h = np.maximum(0, ((X - mu) / sp) @ W0.T + b0); h = np.maximum(0, h @ W1.T + b1); raw = h @ W2 + b2[0]
        g = np.clip(np.clip(raw, line - 1.5, line + 1.5), 0, 18)
        for i, v in zip(idx, g): net_all[i] = v

def mae(p, y): return float(np.abs(p - y).mean()) if len(y) else float('nan')
def within(p, y): return 100.0 * float((np.abs(p - y) <= 1).mean()) if len(y) else float('nan')

def ridge(blocks, lams, y, w):
    """Weighted ridge; blocks = matrices side by side, each with its own penalty. An intercept is added."""
    X = np.hstack(blocks + [np.ones((len(y), 1))])
    pen = np.concatenate([np.full(b.shape[1], l) for b, l in zip(blocks, lams)] + [np.array([1e-9])])
    XtW = X.T * w
    return np.linalg.solve(XtW @ X + np.diag(pen) * w.sum(), XtW @ y)

def predict(blocks, beta):
    return np.clip(np.hstack(blocks + [np.ones((blocks[0].shape[0], 1))]) @ beta, 0, 18)

labels = {}
lab = os.path.join(HERE, '..', 'hold_labels.tsv')
if os.path.exists(lab):
    L = [l.rstrip('\n').split('\t') for l in open(lab)]
    hd = {n: k for k, n in enumerate(L[0])}
    for r in L[1:]:
        if len(r) > hd['from the right']: labels[(r[hd['board']], r[hd['hold']])] = (r[hd['arrow']], r[hd['from the left']], r[hd['from the right']])
RANK = {'down pull': 0, 'side pull': 1, 'undercling': 2, 'gaston': 3}

cells = sorted(set((r[0], r[1]) for i, r in enumerate(rows) if i in test))
hold_rows = []
print('Scores are grades off on average on the problems left out (and the share within one grade).')
print('%-9s %3s %6s %5s | %-12s %-12s | %-12s %-12s %-12s' % ('board', 'deg', 'fit on', 'left', 'pooled line', 'Guess net', "board's line", '+ each hold', '+ its side'))
summary = []
for board, ang in cells:
    if ONLY and board != ONLY: continue
    idx = [i for i in per_angle[ang] if rows[i][0] == board]
    if len(idx) < 600: continue
    y = np.array([float(rows[i][2]) for i in idx]); ww = np.array([3.0 if rows[i][3] == '1' else 1.0 for i in idx])
    te = np.array([test[i] for i in idx])
    S = [steps(rows[i][-2]) for i in idx]
    names = sorted(set(s['hold'] for q in S for s in q)); hi = {h: k for k, h in enumerate(names)}
    X = feats(idx); mu = X[~te].mean(0); sp = X[~te].std(0); sp[sp < 1e-6] = 1.0
    Xn = (X - mu) / sp
    U = np.zeros((len(idx), len(names))); V = np.zeros((len(idx), len(names)))
    nl = np.zeros(len(names)); nr = np.zeros(len(names))
    for k, q in enumerate(S):
        for s in q:
            j = hi[s['hold']]; U[k, j] += 1
            if s['start'] or s['match'] or s['ox'] is None: continue
            d = s['ox'] - s['x']
            if d >= 1: V[k, j] += 1; nr[j] += 1          # the other hand, and the body, to the right: come to from the right
            elif d <= -1: V[k, j] -= 1; nl[j] += 1
    # Penalties chosen on a part of the fitting problems set aside, never on the ones left out.
    tr = np.where(~te)[0]; r2 = np.random.RandomState(1); inner = r2.rand(len(tr)) < 0.15
    a, b = tr[~inner], tr[inner]
    best = None
    for lu in (0.0003, 0.001, 0.003, 0.01, 0.03):
        for lv in (0.0003, 0.001, 0.003, 0.01, 0.03, 0.1):
            be = ridge([Xn[a], U[a], V[a]], [0.01, lu, lv], y[a], ww[a])
            e = mae(predict([Xn[b], U[b], V[b]], be), y[b])
            if best is None or e < best[0]: best = (e, lu, lv)
    _, lu, lv = best
    b0 = ridge([Xn[tr]], [0.01], y[tr], ww[tr]); p0 = predict([Xn[te]], b0)
    b1 = ridge([Xn[tr], U[tr]], [0.01, lu], y[tr], ww[tr]); p1 = predict([Xn[te], U[te]], b1)
    b2 = ridge([Xn[tr], U[tr], V[tr]], [0.01, lu, lv], y[tr], ww[tr]); p2 = predict([Xn[te], U[te], V[te]], b2)
    yt = y[te]; ids = [i for i, t in zip(idx, te) if t]
    pl = np.array([line_all[i] for i in ids]); pn = np.array([net_all.get(i, np.nan) for i in ids])
    sc = lambda p: '%.3f (%2.0f%%)' % (mae(p, yt), within(p, yt))
    print('%-9s %3s %6d %5d | %-12s %-12s | %-12s %-12s %-12s' % (board, ang, len(tr), te.sum(), sc(pl), sc(pn), sc(p0), sc(p1), sc(p2)))
    summary.append((board, ang, len(tr), int(te.sum()), mae(pl, yt), mae(pn, yt), mae(p0, yt), mae(p1, yt), mae(p2, yt)))
    # Each hold's two numbers, from every problem of the board, and how sure: the fit again on 30 resamples.
    full = ridge([Xn, U, V], [0.01, lu, lv], y, ww)
    u = full[NF:NF + len(names)]; v = full[NF + len(names):NF + 2 * len(names)]
    bs = np.random.RandomState(2); vs = []
    for _ in range(30):
        k = bs.randint(0, len(idx), len(idx))
        f = ridge([Xn[k], U[k], V[k]], [0.01, lu, lv], y[k], ww[k]); vs.append(f[NF + len(names):NF + 2 * len(names)])
    se = np.std(np.array(vs), 0) + 1e-9
    agree = clear = flat_clear = flat = 0
    for j, h in enumerate(names):
        arrow, fl, fr = labels.get((board, h), ('', '', ''))
        rule = RANK.get(fr, 0) - RANK.get(fl, 0) if fl in RANK and fr in RANK else None
        z = v[j] / se[j]
        if rule is not None and min(nl[j], nr[j]) >= 30:
            if rule != 0 and abs(z) >= 2: clear += 1; agree += (np.sign(v[j]) == np.sign(rule))
            if rule == 0: flat += 1; flat_clear += abs(z) >= 2
        hold_rows.append((board, ang, h, arrow, fl, fr, int(U[:, j].sum()), int(nl[j]), int(nr[j]), u[j], 2 * v[j], 2 * se[j], z))
    print('          from the right against from the left: of the holds the arrow rule calls different from the two sides and the problems are clear about, the rule has the harder side right for %d of %d; of %d holds it calls the same from both sides, the problems see a clear difference at %d' % (agree, clear, flat, flat_clear))

if HOLDS_OUT:
    with open(HOLDS_OUT, 'w') as f:
        f.write('board\tangle\thold\tuses from the left\tuses from the right\tharder from the right by\tgive or take\tz\n')
        for r in hold_rows: f.write('%s\t%s\t%s\t%d\t%d\t%.3f\t%.3f\t%.1f\n' % (r[0], r[1], r[2], r[7], r[8], r[10], r[11], r[12]))
    print('wrote', HOLDS_OUT, len(hold_rows), 'rows')

if DO_NET:
    import torch, torch.nn as nn
    torch.set_num_threads(4)
    NUM = 10

    class Win(nn.Module):
        def __init__(self, nholds, kernel, use_line):
            super().__init__()
            self.emb = nn.Embedding(nholds + 1, 6, padding_idx=0)
            c = 24
            self.c1 = nn.Conv1d(6 + NUM, c, kernel, padding=kernel // 2); self.c2 = nn.Conv1d(c, c, kernel, padding=kernel // 2)
            self.use_line = use_line
            self.out = nn.Sequential(nn.Linear(2 * c + 1 + (NF if use_line else 0), 32), nn.ReLU(), nn.Linear(32, 1))
        def forward(self, hold, num, mask, glob):
            x = torch.cat([self.emb(hold), num], 2).transpose(1, 2)
            m = mask.unsqueeze(1)
            h = torch.relu(self.c1(x)) * m; h = torch.relu(self.c2(h)) * m
            n = mask.sum(1, keepdim=True)
            pooled = [h.sum(2) / n, (h - 1e4 * (1 - m)).max(2).values, n / 10.0]
            if self.use_line: pooled.append(glob)
            return self.out(torch.cat(pooled, 1)).squeeze(1)

    print()
    print('The window sliding along the climb (a small convolutional net for each board and angle), same problems left out:')
    print('(1 hold = each hold by itself; 3 holds = a window of three, the holds alone; + where = with where the hands are; + the 20 = with the 20 numbers Guess uses)')
    print('%-9s %3s | %-12s | %-14s %-14s %-14s %-14s' % ('board', 'deg', 'Guess net', '1 hold', '3 holds', '3 + where', '3 + the 20'))
    saved = []
    for board, ang in cells:
        if ONLY and board != ONLY: continue
        idx = [i for i in per_angle[ang] if rows[i][0] == board]
        if len(idx) < 600: continue
        y = np.array([float(rows[i][2]) for i in idx], dtype=np.float32); ww = np.array([3.0 if rows[i][3] == '1' else 1.0 for i in idx], dtype=np.float32)
        te = np.array([test[i] for i in idx])
        S = [steps(rows[i][-2]) for i in idx]
        names = sorted(set(s['hold'] for q in S for s in q)); hi = {h: k + 1 for k, h in enumerate(names)}
        Lmax = max(len(q) for q in S)
        Hd = np.zeros((len(idx), Lmax), dtype=np.int64); Nm = np.zeros((len(idx), Lmax, NUM), dtype=np.float32); Mk = np.zeros((len(idx), Lmax), dtype=np.float32)
        for k, q in enumerate(S):
            for t, s in enumerate(q):
                Hd[k, t] = hi[s['hold']]; Mk[k, t] = 1
                ox = s['ox'] if s['ox'] is not None else s['x']; oy = s['oy'] if s['oy'] is not None else s['y']
                fx = s['fx'] if s['fx'] is not None else s['x']; fy = s['fy'] if s['fy'] is not None else s['y']
                Nm[k, t] = [s['x'] / 10 - 0.5, s['y'] / 18 - 0.5, (ox - s['x']) / 4, (oy - s['y']) / 4, (fx - s['x']) / 4, (fy - s['y']) / 4,
                            s['hand'] - 0.5, float(s['start']), float(s['match']), float(s['finish'])]
        X = feats(idx); mu = X[~te].mean(0); sp = X[~te].std(0); sp[sp < 1e-6] = 1.0
        Gl = ((X - mu) / sp).astype(np.float32)
        tr = np.where(~te)[0]; r2 = np.random.RandomState(1); inner = r2.rand(len(tr)) < 0.15
        a, b = tr[~inner], tr[inner]; tt = np.where(te)[0]
        T = lambda v: torch.tensor(v)
        def run(kernel, use_line, geometry=True):
            torch.manual_seed(7)
            net = Win(len(names), kernel, use_line)
            num = Nm if geometry else Nm * np.array([0, 0, 0, 0, 0, 0, 0, 1, 1, 1], dtype=np.float32)
            opt_ = torch.optim.Adam(net.parameters(), 2e-3, weight_decay=1e-4)
            sched = torch.optim.lr_scheduler.StepLR(opt_, 10, 0.5)
            best, state = 1e9, None
            for ep in range(30):
                net.train(); perm = np.random.RandomState(ep).permutation(a)
                for i in range(0, len(perm), 128):
                    k = perm[i:i + 128]; opt_.zero_grad()
                    (nn.functional.smooth_l1_loss(net(T(Hd[k]), T(num[k]), T(Mk[k]), T(Gl[k])), T(y[k]), reduction='none') * T(ww[k])).mean().backward(); opt_.step()
                sched.step(); net.eval()
                with torch.no_grad(): e = float((net(T(Hd[b]), T(num[b]), T(Mk[b]), T(Gl[b])) - T(y[b])).abs().mean())
                if e < best: best, state = e, {k_: v_.clone() for k_, v_ in net.state_dict().items()}
            net.load_state_dict(state); net.eval()
            with torch.no_grad(): p = np.clip(net(T(Hd[tt]), T(num[tt]), T(Mk[tt]), T(Gl[tt])).numpy(), 0, 18)
            return p, net
        yt = y[tt]; ids = [idx[k] for k in tt]
        pn = np.array([net_all.get(i, np.nan) for i in ids])
        sc = lambda p: '%.3f (%2.0f%%)' % (mae(p, yt), within(p, yt))
        p1, _ = run(1, False, geometry=False); ph, _ = run(3, False, geometry=False); p3, net3 = run(3, False); p3l, net3l = run(3, True)
        print('%-9s %3s | %-12s | %-14s %-14s %-14s %-14s' % (board, ang, sc(pn), sc(p1), sc(ph), sc(p3), sc(p3l)), flush=True)
        saved.append((board, ang, mae(pn, yt), mae(p1, yt), mae(ph, yt), mae(p3, yt), mae(p3l, yt), int(te.sum())))
    if saved:
        n = sum(s[-1] for s in saved)
        for ang in ('40', '25'):
            ss = [s for s in saved if s[1] == ang]; m = sum(s[-1] for s in ss)
            if m: print('all boards at %s: Guess net %.3f | 1 hold %.3f | 3 holds %.3f | 3 + where %.3f | 3 + the 20 %.3f   (%d problems left out)' % (
                ang, *[sum(s[k] * s[-1] for s in ss) / m for k in (2, 3, 4, 5, 6)], m))
