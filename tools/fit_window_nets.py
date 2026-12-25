#!/usr/bin/env python3
"""The window nets the app grades with (since 4.17): the small convolutional net tried in
tools/fit_window.py, fitted and written out for the app (src/local/boardlights/WindowNet.java).

  python3 tools/fit_window_nets.py seq.tsv --out assets/windownets.txt [--check check.tsv]
  python3 tools/fit_window_nets.py seq.tsv --tests [--only 2,3,4]
  (--use own | kind | both: which net of all boards is written and tested; kind is what the app has)

seq.tsv comes from tools/DumpSeq.java (problems repeated 10 times or more, and the benchmarks).
Needs PyTorch on the PC; nothing here runs on the phone. tools/WinCheck.java holds the Java of
the app against the check file this writes.

Two kinds of net, built the same way: a window of three holds slides along the climb in the
order the hands take them, and the 20 numbers of the old Guess go in beside it.

  one board   A net for each board and angle, fitted on that board's problems alone. Every hold
              has six numbers of its own. This is what grades a problem on a single board.

  all         One net for the four full boards and both angles: what grades a problem on the mixed
              wall. Tried three ways:
                own    every hold of every set has six numbers of its own, and the sets share only
                       the part that reads the window and the read-out;
                kind   no hold has numbers of its own: a hold goes in as what its own set's labels
                       and problems say of it, in words every set shares (how it is held from the
                       side the hand comes from, what its measured side adds, its room, how hard it
                       is to hold, the usual grade of its problems);
                both   the two together.
              On problems left out, "own" and "both" are a shade better than "kind" (0.63 against
              0.65 grades off at 40 degrees). On climbs whose holds were never seen together
              (test 3) "kind" is the best and "own" the worst, and that is the mixed wall's case,
              so the app has "kind". Three are fitted from different starts: the app takes their
              mean, and where the three are far apart it does not use them.

--tests asks how far the net of all boards can be trusted where nobody ever logged a grade:
  1. each board by itself, against that board's own net (the main run prints it);
  2. a board it never saw: fitted on three boards and scored on the fourth as it stands (with
     "own", the fourth board's hold numbers are fitted first, everything shared frozen);
  3. holds never seen together: on one board, a net fitted only on problems that stay inside one
     group of hold sets, scored on problems that mix the groups, against a net fitted on as many
     problems that do mix them;
  4. an angle never seen for a set: fitted without a board's 25 degree problems, scored on them.
"""
import sys, os, time, numpy as np, torch, torch.nn as nn

args = sys.argv[1:]
def opt(name, has_value=False):
    if name not in args: return None if has_value else False
    i = args.index(name); v = args[i + 1] if has_value else True
    del args[i:i + (2 if has_value else 1)]
    return v
OUT = opt('--out', True); CHECK = opt('--check', True); TESTS = opt('--tests'); ONLY = opt('--only', True)
THREADS = int(opt('--threads', True) or 3); EPOCHS = int(opt('--epochs', True) or 30); USE = opt('--use', True) or 'kind'
SEQ = args[0]
HERE = os.path.dirname(os.path.abspath(__file__))
torch.set_num_threads(THREADS)

NF, NUM, ND, E, C, H = 20, 10, 11, 6, 24, 32
FULL = ['2016', '2017', '2019', '2024']
SEEDS = (7, 8, 9)

rows = [l.rstrip('\n').split('\t') for l in open(SEQ)]
N = len(rows)
board = np.array([r[0] for r in rows]); a25 = np.array([r[1] == '25' for r in rows])
y = np.array([float(r[2]) for r in rows], dtype=np.float32)
wt = np.array([3.0 if r[3] == '1' else 1.0 for r in rows], dtype=np.float32)
X = np.array([[float(v) for v in r[5:5 + NF]] for r in rows], dtype=np.float64); X[:, 12:14] = 0
line = np.array([float(r[-3]) for r in rows])            # the app's own straight line (Moves.grade)

# The very split fit_grade.py, fit_grade_net.py and fit_window.py make, so the scores can be set side by side.
rng = np.random.RandomState(0); test = np.zeros(N, bool); use = np.zeros(N, bool)
for ang in ('40', '25'):
    idx = np.array([i for i, r in enumerate(rows) if r[1] == ang and int(r[2]) <= 9])
    test[idx] = rng.rand(len(idx)) < 0.15; use[idx] = True
# A part of the rest is set aside to choose with (when to stop, which net to keep); never the problems left out.
val = (np.random.RandomState(1).rand(N) < 0.15) & use & ~test
train = use & ~test & ~val

# "Guess" as the app has had it: the net on the 20 numbers, never more than a grade and a half from the line.
def clamp(p, i): return np.clip(np.clip(p, line[i] - 1.5, line[i] + 1.5), 0, 18)
guess = np.full(N, np.nan)
netfile = os.path.join(HERE, '..', 'assets', 'gradenet.txt')
if os.path.exists(netfile):
    for l in open(netfile):
        q = np.array([float(v) for v in l.split()[1:]]); i = np.where(a25 == (l.split()[0] == '25'))[0]; Hn = 24
        mu, sp, W0, b0, W1, b1, W2, b2 = np.split(q, np.cumsum([NF, NF, Hn * NF, Hn, Hn * Hn, Hn, Hn]))
        h = np.maximum(0, ((X[i] - mu) / sp) @ W0.reshape(Hn, NF).T + b0); h = np.maximum(0, h @ W1.reshape(Hn, Hn).T + b1)
        guess[i] = clamp(h @ W2 + b2[0], i)

# Every step of every climb: which hold (each hold of each board has a number of its own), and
# ten numbers on where the hands are. Where the hold is across the board is left out: the hold's
# own numbers know it, and on the mixed wall the boards stand side by side.
keys = {}
Lmax = max(len(r[-2].split(';')) for r in rows)
Hd = np.zeros((N, Lmax), dtype=np.int64); Nm = np.zeros((N, Lmax, NUM), dtype=np.float32); Mk = np.zeros((N, Lmax), dtype=np.float32)
# The hold as the hand finds it, in words every set shares (no hold has a number of its own here): how it is held
# coming from this side (down pull, side pull, gaston, undercling), no foot under a gaston, a cross of the hands,
# its room for two hands, how hard it is to hold, the usual grade of its problems, and what its measured side adds.
Ds = np.zeros((N, Lmax, ND), dtype=np.float32)
names_of = []
for i, r in enumerate(rows):
    got = []
    for t, s in enumerate(r[-2].split(';')):
        f = s.split('|'); x, yy = float(f[2]), float(f[3])
        ox = float(f[10]) if f[10] != '' else x; oy = float(f[11]) if f[11] != '' else yy
        fx = float(f[12]) if f[12] != '' else x; fy = float(f[13]) if f[13] != '' else yy
        Hd[i, t] = keys.setdefault(r[0] + ':' + f[0], len(keys) + 1); Mk[i, t] = 1; got.append(f[0])
        Nm[i, t] = [yy / 18 - 0.5, (ox - x) / 4, (oy - yy) / 4, (fx - x) / 4, (fy - yy) / 4, int(f[1]) - 0.5,
                    f[4] == '1', f[5] == '1', f[7] == '1', a25[i]]
        g = int(f[8])
        Ds[i, t] = [g == 0, g == 1, g == 2, g == 3, f[9] == '1', f[6] == '1', float(f[14]), float(f[15]) / 4, (float(f[16]) - 4.5) / 2,
                    float(f[17]) if f[17] != '' else 0.0, f[17] != '']
    names_of.append(got)
key_of = {v: k for k, v in keys.items()}
Sh = np.zeros((N, len(FULL)), dtype=np.float32)
for k, b in enumerate(FULL): Sh[board == b, k] = 1

class Win(nn.Module):
    def __init__(self, nholds, nglob, nbias, nd=0):
        super().__init__()
        self.emb = nn.Embedding(nholds + 1, E, padding_idx=0); self.nd = nd
        self.c1 = nn.Conv1d(E + NUM + nd, C, 3, padding=1); self.c2 = nn.Conv1d(C, C, 3, padding=1)
        self.out = nn.Sequential(nn.Linear(2 * C + 1 + nglob, H), nn.ReLU(), nn.Linear(H, 1))
        # How each board's grades sit against the others': added at the very end, by the share of
        # the climb's holds that are of each set, so a climb on two sets gets what lies between.
        self.bias = nn.Linear(nbias, 1, bias=False) if nbias else None
        if self.bias is not None: nn.init.zeros_(self.bias.weight)
    def forward(self, hold, num, desc, mask, glob, share):
        x = torch.cat([self.emb(hold), num] + ([desc] if self.nd else []), 2).transpose(1, 2)
        m = mask.unsqueeze(1)
        h = torch.relu(self.c1(x)) * m; h = torch.relu(self.c2(h)) * m
        n = mask.sum(1, keepdim=True)
        v = self.out(torch.cat([h.sum(2) / n, (h - 1e4 * (1 - m)).max(2).values, n / 10.0, glob], 1)).squeeze(1)
        return v + self.bias(share).squeeze(1) if self.bias is not None else v

class Data:
    def __init__(self, idx, remap, mu, sp, every, kind='own'):
        L = int(Mk[idx].sum(1).max())
        self.hold = torch.tensor(remap[Hd[idx, :L]]); self.num = torch.tensor(Nm[idx, :L]); self.mask = torch.tensor(Mk[idx, :L])
        self.desc = torch.tensor(Ds[idx, :L])
        if kind in ('plain', 'kind'): self.hold = torch.zeros_like(self.hold)     # no hold has a number of its own
        if kind == 'plain': self.num = torch.zeros_like(self.num)                 # the 20 numbers alone
        g = ((X[idx] - mu) / sp).astype(np.float32)
        if every: g = np.hstack([g, a25[idx, None].astype(np.float32)])
        self.glob = torch.tensor(g); self.share = torch.tensor(Sh[idx]); self.y = torch.tensor(y[idx]); self.w = torch.tensor(wt[idx]); self.n = len(idx)
    def batch(self, k):
        L = int(self.mask[k].sum(1).max())
        return self.hold[k, :L], self.num[k, :L], self.desc[k, :L], self.mask[k, :L], self.glob[k], self.share[k]

def predict(net, d):
    net.eval(); out = []
    with torch.no_grad():
        for i in range(0, d.n, 4096): out.append(net(*d.batch(torch.arange(i, min(d.n, i + 4096)))).numpy())
    return np.concatenate(out) if out else np.zeros(0, dtype=np.float32)

def fit(tr, va, remap, nholds, mu, sp, every, seed=7, epochs=None, batch=128, start=None, only=None, after=None, kind='own'):
    """One net. every = the net of all boards (the angle goes in, and the boards' offsets come out at the end).
    kind: 'own' = every hold has numbers of its own; 'kind' = the holds only as the words every set shares;
    'both' = the two together; 'plain' = no holds at all, the 20 numbers alone (what the old Guess is)."""
    epochs = epochs or EPOCHS
    torch.manual_seed(seed)
    net = Win(nholds if kind in ('own', 'both') else 0, NF + (1 if every else 0), len(FULL) if every else 0, ND if kind in ('kind', 'both') else 0)
    if start is not None: net.load_state_dict(start)
    if only is not None:
        for name_, p_ in net.named_parameters(): p_.requires_grad = name_ in only
    A, B = Data(tr, remap, mu, sp, every, kind), Data(va, remap, mu, sp, every, kind)
    o = torch.optim.Adam([p for p in net.parameters() if p.requires_grad], 2e-3, weight_decay=1e-4)
    sched = torch.optim.lr_scheduler.StepLR(o, max(1, epochs // 3), 0.5)
    best, state = 1e9, None; r = np.random.RandomState(seed)
    for ep in range(epochs):
        net.train(); perm = torch.tensor(r.permutation(A.n))
        for i in range(0, A.n, batch):
            k = perm[i:i + batch]; o.zero_grad()
            (nn.functional.smooth_l1_loss(net(*A.batch(k)), A.y[k], reduction='none') * A.w[k]).mean().backward(); o.step()
            if after is not None: after(net)
        sched.step()
        e = float(np.abs(predict(net, B) - B.y.numpy()).mean()) if B.n else 0.0
        if e < best: best, state = e, {k_: v_.clone() for k_, v_ in net.state_dict().items()}
    net.load_state_dict(state); net.eval()
    return net

def table(ids):
    """Hold numbers of a net: 1.. for the holds in ids (the numbers used in Hd), 0 for every other."""
    ids = np.array(sorted(ids)); remap = np.zeros(len(keys) + 1, dtype=np.int64); remap[ids] = np.arange(1, len(ids) + 1)
    return remap, [key_of[i] for i in ids]

def seen(idx):
    u = np.unique(Hd[idx]); return u[u > 0]

def stats(sel):
    mu = X[sel].mean(0); sp = X[sel].std(0); sp[sp < 1e-6] = 1.0
    return mu, sp

def mae(p, i): return float(np.abs(p - y[i]).mean()) if len(i) else float('nan')
def within(p, i): return 100.0 * float((np.abs(p - y[i]) <= 1).mean()) if len(i) else float('nan')
def sc(p, i): return '%.3f (%2.0f%%)' % (mae(p, i), within(p, i))
def cell(b, ang): return use & (board == b) & (a25 == (ang == 25))
every_rows = use & np.isin(board, FULL)

def write(f, name, angle, net, names, mu, sp):
    nglob = net.out[0].in_features - 2 * C - 1; nbias = net.bias.in_features if net.bias is not None else 0
    f.write('net %s %d %d %d %d %d %d %d %d\n' % (name, angle, E, C, H, nglob, nbias, len(names), net.nd))
    f.write('holds ' + ' '.join(names) + '\n')
    f.write('mu ' + ' '.join('%.6g' % v for v in mu) + '\n'); f.write('sp ' + ' '.join('%.6g' % v for v in sp) + '\n')
    parts = [net.emb.weight, net.c1.weight, net.c1.bias, net.c2.weight, net.c2.bias, net.out[0].weight, net.out[0].bias, net.out[2].weight, net.out[2].bias]
    if net.bias is not None: parts.append(net.bias.weight)
    f.write('w ' + ' '.join('%.6g' % v for p in parts for v in p.detach().numpy().ravel()) + '\n')

def fit_every(tr, va, sel_stats, seed, kind='own', **kw):
    remap, names = table(seen(tr)); mu, sp = stats(sel_stats)
    if kind in ('plain', 'kind'): names = []
    return fit(tr, va, remap, len(names), mu, sp, True, seed=seed, batch=256, kind=kind, **kw), remap, names, mu, sp

if not TESTS:
    t0 = time.time()
    own = {}          # (board, angle) -> the net, its hold names, mu, sp, and what it says of every problem of the cell
    print('Each board\'s own net. Scores: grades off on average on the problems left out (and the share within one grade).', flush=True)
    for b in sorted(set(board)):
        for ang in (40, 25):
            c = cell(b, ang)
            if c.sum() < 600: continue
            tr, va = np.where(c & train)[0], np.where(c & val)[0]
            remap, names = table(seen(tr)); mu, sp = stats(c & ~test)
            net = fit(tr, va, remap, len(names), mu, sp, False)
            i = np.where(c)[0]; p = predict(net, Data(i, remap, mu, sp, False))
            pred = np.full(N, np.nan); pred[i] = p
            own[(b, ang)] = (net, names, mu, sp, pred)
            print('  %-9s %2d fitted (%d problems, %d holds, %.0f s so far)' % (b, ang, len(tr), len(names), time.time() - t0), flush=True)
    tr, va = np.where(every_rows & train)[0], np.where(every_rows & val)[0]
    i_all = np.where(every_rows)[0]
    nets_of, mean_of = {}, {}
    for kind in ('own', 'kind', 'both'):
        nets_of[kind] = [fit_every(tr, va, every_rows & ~test, s, kind) for s in SEEDS]
        Pk = np.full((len(SEEDS), N), np.nan)
        for k, (net, remap, names, mu, sp) in enumerate(nets_of[kind]): Pk[k, i_all] = predict(net, Data(i_all, remap, mu, sp, True, kind))
        mean_of[kind] = (Pk, Pk.mean(0), Pk.max(0) - Pk.min(0))
        print('  all boards, %s, 3 starts fitted (%d problems, %.0f s so far)' % (kind, len(tr), time.time() - t0), flush=True)
    alls = nets_of[USE]; P, mean, spread = mean_of[USE]

    print()
    print('As the app shows a grade (never more than a grade and a half from its straight line), on the problems left out:')
    print('(all boards, three ways: "own numbers" = every hold of every set has numbers of its own; "shared words" = the holds only in words')
    print(' every set shares; "both" = the two together. Each is the mean of 3 starts.)')
    print('%-9s %3s %6s %5s | %-12s %-12s | %-12s | %-12s %-12s %-12s | %s' % ('board', 'deg', 'fit on', 'left', 'line', 'old Guess', 'own net', 'own numbers', 'shared words', 'both', 'kept for the board (chosen on the part set aside)'))
    keep = {}; tot = {}
    for (b, ang), (net, names, mu, sp, pred) in sorted(own.items()):
        c = cell(b, ang); te = np.where(c & test)[0]; va = np.where(c & val)[0]
        v_own, v_old = mae(clamp(pred[va], va), va), mae(guess[va], va)
        v_all = mae(clamp(mean[va], va), va) if b in FULL else 9.0
        keep[(b, ang)] = 'own net' if v_own < v_old else 'net of all boards' if v_all < v_old else 'old Guess'
        cols = [sc(np.clip(line[te], 0, 18), te), sc(guess[te], te), sc(clamp(pred[te], te), te)]
        cols += [sc(clamp(mean_of[k_][1][te], te), te) for k_ in ('own', 'kind', 'both')] if b in FULL else ['', '', '']
        print('%-9s %3d %6d %5d | %-12s %-12s | %-12s | %-12s %-12s %-12s | %s (set aside: own %.3f, old Guess %.3f%s)' % (
            b, ang, (c & train).sum(), len(te), *cols, keep[(b, ang)], v_own, v_old, ', net of all boards %.3f' % v_all if b in FULL else ''))
        app = clamp(pred[te], te) if keep[(b, ang)] == 'own net' else clamp(mean[te], te) if keep[(b, ang)] == 'net of all boards' else guess[te]
        for name, p in (('line', np.clip(line[te], 0, 18)), ('old', guess[te]), ('own', clamp(pred[te], te)), ('app', app)):
            tot.setdefault((ang, name), []).append((mae(p, te), len(te)))
        if b in FULL:
            for k_ in ('own', 'kind', 'both'): tot.setdefault((ang, 'all ' + k_), []).append((mae(clamp(mean_of[k_][1][te], te), te), len(te)))
            tot.setdefault((ang, 'old4'), []).append((mae(guess[te], te), len(te))); tot.setdefault((ang, 'own4'), []).append((mae(clamp(pred[te], te), te), len(te)))
    avg = lambda k: sum(a * n for a, n in tot[k]) / sum(n for a, n in tot[k]) if k in tot else float('nan')
    for ang in (40, 25):
        print('every board at %d: line %.3f | old Guess %.3f | own nets %.3f | what the app will use on a single board %.3f' % (ang, avg((ang, 'line')), avg((ang, 'old')), avg((ang, 'own')), avg((ang, 'app'))))
        print('the four full boards at %d: old Guess %.3f | own nets %.3f | all boards: own numbers %.3f, shared words %.3f, both %.3f' % (
            ang, avg((ang, 'old4')), avg((ang, 'own4')), avg((ang, 'all own')), avg((ang, 'all kind')), avg((ang, 'all both'))))
    # Where the three disagree: how often, and how good the mean is there.
    te = np.where(every_rows & test)[0]
    print('\nThe three nets of all boards (%s) against each other, on the problems left out (largest less smallest of the three):' % USE)
    print('  half of the problems under %.2f, 90 in 100 under %.2f, 99 in 100 under %.2f' % tuple(np.percentile(spread[te], [50, 90, 99])))
    for lo, hi in ((0, 0.25), (0.25, 0.5), (0.5, 0.75), (0.75, 1.0), (1.0, 9)):
        k = te[(spread[te] >= lo) & (spread[te] < hi)]
        if len(k): print('  apart by %.2f to %.2f: %5d problems, the mean is off by %.3f, the old Guess by %.3f, the line by %.3f' % (lo, hi, len(k), mae(clamp(mean[k], k), k), mae(guess[k], k), mae(np.clip(line[k], 0, 18), k)))
    if OUT:
        with open(OUT, 'w') as f:
            for (b, ang), (net, names, mu, sp, pred) in sorted(own.items()):
                if keep[(b, ang)] == 'own net': write(f, b, ang, net, names, mu, sp)
                elif keep[(b, ang)] == 'old Guess': f.write('old %s %d\n' % (b, ang))        # this board at this angle stays with the old Guess
            for net, remap, names, mu, sp in alls: write(f, 'all', 0, net, names, mu, sp)
        print('wrote', OUT, os.path.getsize(OUT), 'bytes:', ', '.join('%s/%d %s' % (k[0], k[1], keep[k]) for k in sorted(own)), '; all boards (%s) x %d' % (USE, len(alls)))
    if CHECK:
        # What the PC says of some problems, for the same nets in Java to be held against (the nets' own numbers, before any clamp).
        r3 = np.random.RandomState(3)
        with open(CHECK, 'w') as f:
            for (b, ang), (net, names, mu, sp, pred) in sorted(own.items()):
                if keep[(b, ang)] != 'own net': continue
                for i in r3.choice(np.where(cell(b, ang) & test)[0], 60, replace=False): f.write('%d\t%s\t%d\t%.5f\n' % (i, b, ang, pred[i]))
            for i in r3.choice(te, 400, replace=False): f.write('%d\tall\t%d\t%s\n' % (i, 25 if a25[i] else 40, '\t'.join('%.5f' % P[k, i] for k in range(len(SEEDS)))))
        print('wrote', CHECK)
    print('%.0f s' % (time.time() - t0))
    sys.exit(0)

# ---------------------------------------------------------------------------------------------
want = set((ONLY or '2,3,4').split(','))
t0 = time.time()

def score_every(net, remap, mu, sp, i, kind='own'):
    return clamp(predict(net, Data(i, remap, mu, sp, True, kind)), i)

if '2' in want or '4' in want:
    tr, va = np.where(every_rows & train)[0], np.where(every_rows & val)[0]
    base, bremap, bnames, bmu, bsp = fit_every(tr, va, every_rows & ~test, 7, USE)
    print('(the net of all boards, one start, fitted on everything: %.0f s)' % (time.time() - t0), flush=True)

if '2' in want:
    print('\nTest 2. A board the net of all boards (%s) never saw. Fitted on three boards, scored on the fourth' % USE)
    print('as it stands.' if USE == 'kind' else 'after only its hold numbers (and its offset) are fitted, with everything the boards share frozen.')
    print('%-6s %3s %5s | %-12s %-12s | %-14s %-14s' % ('board', 'deg', 'left', 'line', 'old Guess', 'never saw', 'saw'))
    print('%-6s %3s %5s | %-12s %-12s | %-14s %-14s' % ('', '', '', '', '', 'the board', 'the board'))
    for b in FULL:
        others = every_rows & (board != b)
        net0, remap0, names0, mu, sp = fit_every(np.where(others & train)[0], np.where(others & val)[0], every_rows & ~test, 7, USE)
        if USE == 'kind':
            # No hold has numbers of its own: the fourth board is graded as it stands, never seen at all.
            for ang in (40, 25):
                te = np.where(cell(b, ang) & test)[0]
                if len(te) < 100: continue
                print('%-6s %3d %5d | %-12s %-12s | %-14s %-14s' % (b, ang, len(te), sc(np.clip(line[te], 0, 18), te), sc(guess[te], te),
                    sc(score_every(net0, remap0, mu, sp, te, USE), te), sc(score_every(base, bremap, bmu, bsp, te, USE), te)), flush=True)
            continue
        tr, va = np.where(every_rows & (board == b) & train)[0], np.where(every_rows & (board == b) & val)[0]
        remap, names = table(set(seen(np.where(others & train)[0])) | set(seen(tr)))
        new = Win(len(names), NF + 1, len(FULL)); sd = new.state_dict(); old = net0.state_dict()
        for k_ in sd:
            if k_ not in ('emb.weight',): sd[k_] = old[k_].clone()
        w = torch.zeros_like(sd['emb.weight']); mine = np.zeros(len(names) + 1, bool)
        for j, nm in enumerate(names):
            if nm in names0: w[j + 1] = old['emb.weight'][names0.index(nm) + 1]
            else: mine[j + 1] = True; w[j + 1] = 0.1 * torch.randn(E, generator=torch.Generator().manual_seed(j))
        sd['emb.weight'] = w
        frozen_emb = w.clone(); frozen_bias = sd['bias.weight'].clone(); mine_t = torch.tensor(mine); kb = FULL.index(b)
        def after(net):
            with torch.no_grad():
                net.emb.weight[~mine_t] = frozen_emb[~mine_t]
                keepb = net.bias.weight[0, kb].clone(); net.bias.weight.copy_(frozen_bias); net.bias.weight[0, kb] = keepb
        net1 = fit(tr, va, remap, len(names), mu, sp, True, seed=7, batch=128, start=sd, only=('emb.weight', 'bias.weight'), after=after)
        for ang in (40, 25):
            te = np.where(cell(b, ang) & test)[0]
            if len(te) < 100: continue
            print('%-6s %3d %5d | %-12s %-12s | %-14s %-14s' % (b, ang, len(te), sc(np.clip(line[te], 0, 18), te), sc(guess[te], te),
                sc(score_every(net1, remap, mu, sp, te), te), sc(score_every(base, bremap, bmu, bsp, te), te)), flush=True)
    print('(%.0f s)' % (time.time() - t0), flush=True)

if '4' in want:
    print('\nTest 4. An angle never seen for a set. Fitted without the board\'s 25 degree problems (its holds are known')
    print('from 40 degrees only, as 2016\'s nearly are), then scored on its 25 degree problems left out.')
    print('%-6s %5s | %-12s %-12s | %-18s %-14s' % ('board', 'left', 'line', 'old Guess', 'never saw it at 25', 'saw it at 25'))
    for b in FULL:
        te = np.where(cell(b, 25) & test)[0]
        if len(te) < 100: continue
        sel = every_rows & ~((board == b) & a25)
        net, remap, names, mu, sp = fit_every(np.where(sel & train)[0], np.where(sel & val)[0], every_rows & ~test, 7, USE)
        print('%-6s %5d | %-12s %-12s | %-18s %-14s' % (b, len(te), sc(np.clip(line[te], 0, 18), te), sc(guess[te], te),
            sc(score_every(net, remap, mu, sp, te, USE), te), sc(score_every(base, bremap, bmu, bsp, te, USE), te)), flush=True)
    print('(%.0f s)' % (time.time() - t0), flush=True)

if '3' in want:
    # Which hold set every hold belongs to (hold_labels.tsv).
    L = [l.rstrip('\n').split('\t') for l in open(os.path.join(HERE, '..', 'hold_labels.tsv'), encoding='utf-8-sig')]
    hd = {n: k for k, n in enumerate(L[0])}
    hs = {(r[hd['board']], r[hd['hold']]): r[hd['hold set']] for r in L[1:] if len(r) > hd['hold set']}
    print('\nTest 3. Holds never seen together. One board at 40 degrees, its hold sets in two groups (the other sets go with either).')
    print('"Apart" is fitted only on problems that stay inside one group; "together" on as many problems that use both groups.')
    print('Both are scored on problems left out that use both groups, and on ones that stay inside one. Mean of 3 starts.')
    tot3 = {}
    for b, g1, g2 in (('2016', {'Hold Set A'}, {'Hold Set B'}), ('2017', {'Hold Set C'}, {'Hold Set A', 'Hold Set B'}), ('2019', {'Hold Set A'}, {'Hold Set B'})):
        c = cell(b, 40); i = np.where(c)[0]
        in1 = np.array([any(hs.get((b, h)) in g1 for h in names_of[k]) for k in i]); in2 = np.array([any(hs.get((b, h)) in g2 for h in names_of[k]) for k in i])
        mixed = np.zeros(N, bool); mixed[i[in1 & in2]] = True; pure = c & ~mixed
        ptr, pva = np.where(pure & train)[0], np.where(pure & val)[0]
        r4 = np.random.RandomState(4)
        mtr_all, mva_all = np.where(mixed & train)[0], np.where(mixed & val)[0]
        if len(ptr) < 800 or len(mtr_all) < len(ptr): continue
        mtr, mva = r4.choice(mtr_all, len(ptr), replace=False), r4.choice(mva_all, min(len(mva_all), len(pva)), replace=False)
        te_m, te_p = np.where(mixed & test)[0], np.where(pure & test)[0]
        mu, sp = stats(c & ~test)
        res = {}; keepp = {}
        KINDS = (('own', 'own numbers'), ('kind', 'shared words'), ('both', 'both'), ('plain', 'the 20 alone'))
        for name, tr_, va_ in (('apart', ptr, pva), ('together', mtr, mva)):
            for kind, _ in KINDS:
                pm, pp = [], []
                for s_ in SEEDS:
                    remap, names = table(seen(tr_)); net = fit(tr_, va_, remap, len(names), mu, sp, False, seed=s_, kind=kind)
                    pm.append(predict(net, Data(te_m, remap, mu, sp, False, kind))); pp.append(predict(net, Data(te_p, remap, mu, sp, False, kind)))
                keepp[(name, kind)] = (np.mean(pm, 0), np.mean(pp, 0))
        gs = ' | '.join('+'.join(sorted(x.replace('Hold Set ', '') for x in g)) for g in (g1, g2))
        ln = np.clip(line[te_m], 0, 18)
        print('%-6s %-10s fit on %d of each kind; left out: %d that mix the groups (line %.3f), %d that stay in one (line %.3f)' % (
            b, gs, len(ptr), len(te_m), mae(ln, te_m), len(te_p), mae(np.clip(line[te_p], 0, 18), te_p)))
        for kind, word in KINDS:
            a, t_ = keepp[('apart', kind)], keepp[('together', kind)]
            print('   %-13s on the ones that mix: apart %.3f (grades %+.3f against the true ones), together %.3f | on the ones in one: apart %.3f, together %.3f' % (
                word, mae(clamp(a[0], te_m), te_m), float((a[0] - y[te_m]).mean()), mae(clamp(t_[0], te_m), te_m), mae(clamp(a[1], te_p), te_p), mae(clamp(t_[1], te_p), te_p)), flush=True)
            tot3.setdefault(kind, []).append((mae(clamp(a[0], te_m), te_m), mae(clamp(t_[0], te_m), te_m), len(te_m)))
    for kind, v in tot3.items():
        n_ = sum(x[2] for x in v)
        print('   over the three boards, %-6s: apart %.3f, together %.3f' % (kind, sum(x[0] * x[2] for x in v) / n_, sum(x[1] * x[2] for x in v) / n_))
    print('(%.0f s)' % (time.time() - t0), flush=True)
