#!/usr/bin/env python3
"""Trains the on-device problem setters: small GPT-style models that write a MoonBoard problem
hold by hold (start holds, hand holds bottom to top, finish holds) for a grade and a rough number
of holds.

  python3 tools/train_setter.py --minutes 6

Only problems graded 5+ to 7A are used, and of those only the benchmarks and the problems that
more than 100 people have climbed (--repeats). There is one model for each board at each angle
it has benchmarks for (assets/setter_<board>_<angle>.bin) and one for our mixed home wall at each
angle (assets/setter_mix_<angle>.bin). So few problems (44 to 346 a model) can't teach a model
from nothing, so all of them first train one shared model, which is then trained on for each board
and angle by itself. Every hold goes in with what is known about it (assets/holds.tsv): where it
is, which way its arrow points, and how hard the problems that use it usually are.

The mixed wall has no benchmarks of its own. Its model learns from joins: the bottom of a
benchmark on one board and the top of one on the other, where the two meet within reach, with
some holds swapped for a like hold of the board's other hold set (same direction of pull, not
harder). The app's SetterModel.java reads the files.
"""
import argparse, gzip, math, os, random, struct, time
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', 'assets')
DATA = os.path.join(HERE, '..', 'data')
BOARDS = ['2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025']
HOME = ['2016', '2017', '2019', '2024']                    # the order of the mixed wall's holds
# Hold sets that are not on our home wall.
HOME_OFF = {'2024': {'Wooden Holds', 'Wooden Holds B', 'Wooden Holds C'}, '2017': {'Wooden Holds'}}
GRADES = ["5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A"]
MIX = len(BOARDS)                                          # the "board" of a mixed-wall problem
PAD, SEP_S, SEP_M, SEP_E, EOS = 0, 1, 2, 3, 4
BOARD0 = 5
ANGLE0 = BOARD0 + len(BOARDS) + 1      # 13: 40, 25
GRADE0 = ANGLE0 + 2                    # 15
LEN0 = GRADE0 + len(GRADES)            # 23: few holds, medium, many, any
POS0 = LEN0 + 4                        # 27
ROWS, COLS = 18, 11
NPOS = ROWS * COLS
VOCAB = POS0 + len(BOARDS) * NPOS
PREFIX = 5                             # board, angle, grade, length, SEP_S
T = 32
# The same, as the files have it: one board and one angle, then the grades, lengths and holds.
X_BOARD, X_ANGLE, X_GRADE0, X_LEN0, X_POS0 = 5, 6, 7, 15, 19


def pos_of(hold):
    return (ord(hold[0]) - 65) * ROWS + int(hold[1:]) - 1


def side_b(board):
    return board in ('2017', '2019')


def wall_xy(board, pos):
    """Where a hold is on the mixed wall, in holes: board B carries on from board A, and the second
    hold set of each board sits half a hole down and to the side."""
    c, r = pos // ROWS, pos % ROWS + 1
    x = (11 if side_b(board) else 0) + c + (-0.5 if board == '2016' else 0.5 if board == '2019' else 0)
    return x, r - (0.5 if board in ('2016', '2019') else 0)


def len_bucket(n):
    return 0 if n <= 6 else 1 if n <= 9 else 2


def load_holds():
    info = {}
    for line in open(os.path.join(ASSETS, 'holds.tsv')):
        b, h, arrow, sure, g40, g25 = line.rstrip('\n').split('\t')[:6]
        info[(b, pos_of(h))] = (int(arrow), int(g40) / 10, int(g25) / 10)
    return info


def on_home_wall():
    on = set()
    for b in HOME:
        for line in open(os.path.join(ASSETS, f'holdsets_{b}.txt')):
            h, _, name = line.rstrip('\n').split('\t')
            if name not in HOME_OFF.get(b, ()):
                on.add((b, pos_of(h)))
    return on


REPEATS = 100


def benchmarks():
    """
    The problems to learn from, graded 5+ to 7A: the benchmarks, and the others that more than
    REPEATS people have climbed. Each is (board, angle, grade, start, moves, end), holds as positions.
    """
    out = []
    for key in BOARDS:
        with gzip.open(os.path.join(ASSETS, f'problems_{key}.tsv.gz'), 'rt', encoding='utf-8') as f:
            next(f)
            for line in f:
                x = line.rstrip('\n').split('\t')
                if len(x) < 9 or x[1] not in GRADES or x[5] not in ('40', '25'):
                    continue
                if x[4] != '1' and not (x[3].isdigit() and int(x[3]) > REPEATS):
                    continue
                order = lambda hs: sorted({pos_of(h) for h in hs.split(',') if h}, key=lambda p: (p % ROWS, p // ROWS))
                S, M, E = order(x[6]), order(x[7]), order(x[8])
                n = len(S) + len(M) + len(E)
                if not S or not E or len(S) > 2 or len(E) > 2 or n < 3 or n > T - PREFIX - 4 or len(set(S + M + E)) != n:
                    continue
                out.append((key, int(x[5]), GRADES.index(x[1]), S, M, E))
    return out


def crux(pts):
    """The biggest move, in holes: going up, the furthest any hold is from the nearest hold below it."""
    p = sorted(pts, key=lambda q: (q[1], q[0]))
    worst = 0
    for i in range(1, len(p)):
        worst = max(worst, min((p[i][0] - p[j][0]) ** 2 + (p[i][1] - p[j][1]) ** 2 for j in range(i)))
    return math.sqrt(worst)


def joins(bench, info, angle, want, rnd):
    """Problems for the mixed wall, made from this angle's benchmarks: (grade, start, moves, end), holds as (board, pos)."""
    on = on_home_wall()
    A = [p for p in bench if p[1] == angle and p[0] in ('2016', '2024')]
    Bs = [p for p in bench if p[1] == angle and p[0] in ('2017', '2019')]
    partner = {'2024': '2016', '2016': '2024', '2017': '2019', '2019': '2017'}
    gi = 1 if angle == 40 else 2

    def swap(hold, start):
        """A like hold of the board's other hold set right next to this one, or the hold itself."""
        b, pos = hold
        if rnd.random() >= 0.3:
            return hold
        o = partner[b]
        x, y = wall_xy(b, pos)
        near = []
        for c in range(COLS):
            for r in range(1, ROWS + 1):
                q = c * ROWS + r - 1
                if (o, q) not in on or (start and r > 6):
                    continue
                qx, qy = wall_xy(o, q)
                if abs(qx - x) < 0.8 and abs(qy - y) < 0.8:
                    a0, a1 = info[(b, pos)][0], info[(o, q)][0]
                    turn = 0 if a0 < 0 or a1 < 0 else min((a0 - a1) % 360, (a1 - a0) % 360)
                    if turn <= 45 and info[(o, q)][gi] <= info[(b, pos)][gi] + 0.5:
                        near.append((o, q))
        return rnd.choice(near) if near else hold

    out, seen, tries = [], set(), 0
    while len(out) < want and tries < want * 400:
        tries += 1
        lo, hi = (rnd.choice(A), rnd.choice(Bs)) if rnd.random() < 0.5 else (rnd.choice(Bs), rnd.choice(A))
        split = rnd.randint(5, 13)
        S = [(lo[0], p) for p in lo[3]]
        M = [(lo[0], p) for p in lo[4] if p % ROWS + 1 <= split]
        top = [(hi[0], p) for p in hi[4] if p % ROWS + 1 > split]
        E = [(hi[0], p) for p in hi[5]]
        if not M or not top or not all(h in on for h in S + M + top + E):
            continue
        n = len(S) + len(M) + len(top) + len(E)
        if n < 5 or n > 16:
            continue
        S = [swap(h, True) for h in S]
        M = [swap(h, False) for h in M + top]
        allh = S + M + E
        leds = {(side_b(b), p) for b, p in allh}            # two hold sets of a board share its lights
        if len(leds) != n or crux([wall_xy(b, p) for b, p in allh]) > 4.6:
            continue
        key = tuple(sorted(allh))
        if key in seen:
            continue
        seen.add(key)
        up = lambda hs: sorted(hs, key=lambda h: (wall_xy(*h)[1], wall_xy(*h)[0]))
        out.append((max(lo[2], hi[2]), up(S), up(M), up(E)))
    return out


def sequence(board, angle, grade, S, M, E, tok):
    n = len(S) + len(M) + len(E)
    seq = [BOARD0 + board, ANGLE0 + (0 if angle == 40 else 1), GRADE0 + grade, LEN0 + len_bucket(n), SEP_S]
    return seq + [tok(h) for h in S] + [SEP_M] + [tok(h) for h in M] + [SEP_E] + [tok(h) for h in E] + [EOS]


class Block(nn.Module):
    def __init__(self, d, h, drop):
        super().__init__()
        self.h, self.drop = h, drop
        self.ln1 = nn.LayerNorm(d)
        self.qkv = nn.Linear(d, 3 * d)
        self.proj = nn.Linear(d, d)
        self.ln2 = nn.LayerNorm(d)
        self.fc = nn.Linear(d, 4 * d)
        self.fc2 = nn.Linear(4 * d, d)

    def forward(self, x, mask):
        B, L, D = x.shape
        q, k, v = self.qkv(self.ln1(x)).view(B, L, 3, self.h, D // self.h).permute(2, 0, 3, 1, 4)
        att = (q @ k.transpose(-1, -2)) / math.sqrt(D // self.h)
        att = att.masked_fill(mask[:L, :L], float('-inf')).softmax(-1)
        x = x + F.dropout(self.proj((att @ v).transpose(1, 2).reshape(B, L, D)), self.drop, self.training)
        return x + F.dropout(self.fc2(F.gelu(self.fc(self.ln2(x)), approximate='tanh')), self.drop, self.training)


class Setter(nn.Module):
    def __init__(self, feats, d=64, layers=2, heads=4, drop=0.1):
        super().__init__()
        self.d, self.heads, self.drop = d, heads, drop
        self.tok = nn.Embedding(VOCAB, d)
        self.feat = nn.Sequential(nn.Linear(feats.shape[1], d), nn.Tanh(), nn.Linear(d, d))
        self.pos = nn.Embedding(T, d)
        self.blocks = nn.ModuleList([Block(d, heads, drop) for _ in range(layers)])
        self.ln = nn.LayerNorm(d)
        self.register_buffer('feats', feats)
        self.register_buffer('ishold', (torch.arange(VOCAB) >= POS0).float()[:, None])
        self.register_buffer('mask', torch.triu(torch.ones(T, T, dtype=torch.bool), 1))
        for m in self.modules():
            if isinstance(m, (nn.Linear, nn.Embedding)):
                nn.init.normal_(m.weight, std=0.02)
            if isinstance(m, nn.Linear):
                nn.init.zeros_(m.bias)

    def table(self):
        """Every token's vector: its own, plus (for holds) one worked out from what is known of the hold."""
        return self.tok.weight + self.ishold * self.feat(self.feats)

    def forward(self, x):
        E = self.table()
        h = F.dropout(E[x] + self.pos.weight[:x.shape[1]], self.drop, self.training)
        for b in self.blocks:
            h = b(h, self.mask)
        return self.ln(h) @ E.t()


def hold_features(info):
    """For every token: nothing for the marks; for a hold, where it is on the wall, its arrow and its usual grades."""
    f = np.zeros((VOCAB, 5 + 16), np.float32)
    for b, key in enumerate(BOARDS):
        for pos in range(NPOS):
            arrow, g40, g25 = info.get((key, pos), (-1, 5.0, 3.0))
            x, y = wall_xy(key, pos) if key in HOME else (pos // ROWS, pos % ROWS + 1)
            v = [0, 0, 0] if arrow < 0 else [math.sin(math.radians(arrow)), math.cos(math.radians(arrow)), 1]
            v += [g40 / 5 - 1, g25 / 5 - 1]
            for k in (1, 2, 4, 8):
                v += [math.sin(x * math.pi * k / 22), math.cos(x * math.pi * k / 22),
                      math.sin(y * math.pi * k / 18), math.cos(y * math.pi * k / 18)]
            f[POS0 + b * NPOS + pos] = v
    return torch.tensor(f)


def export(model, path, ids, tests):
    """One model as the app reads it: only this board's tokens, renumbered (see X_ above)."""
    table = model.table().detach()[ids]

    def w(f, t):
        f.write(t.detach().float().cpu().numpy().astype('<f2').tobytes())
    with open(path, 'wb') as f:
        f.write(b'BLSET1\0\0')
        f.write(struct.pack('<6i', len(ids), model.d, len(model.blocks), model.heads, T, X_POS0))
        w(f, table)
        w(f, model.pos.weight)
        for b in model.blocks:
            for t in (b.ln1.weight, b.ln1.bias, b.qkv.weight, b.qkv.bias, b.proj.weight, b.proj.bias,
                      b.ln2.weight, b.ln2.bias, b.fc.weight, b.fc.bias, b.fc2.weight, b.fc2.bias):
                w(f, t)
        w(f, model.ln.weight)
        w(f, model.ln.bias)
    # Reference outputs, to check the Java code gives the same numbers.
    back = {int(t): i for i, t in enumerate(ids)}
    os.makedirs(DATA, exist_ok=True)
    with open(os.path.join(DATA, os.path.basename(path) + '.test'), 'w') as f:
        model.eval()
        with torch.no_grad():
            for seq in tests:
                lg = F.log_softmax(model(torch.tensor([seq]))[0][:, ids], -1)
                f.write(' '.join(str(back[t]) for t in seq) + '\n')
                for i in range(len(seq)):
                    top = lg[i].topk(5)
                    f.write(' '.join(f'{int(j)}:{float(v):.4f}' for v, j in zip(top.values, top.indices)) + '\n')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--minutes', type=float, default=6, help='for the shared model')
    ap.add_argument('--threads', type=int, default=6)
    ap.add_argument('--repeats', type=int, default=100, help='besides benchmarks: problems climbed by more people than this')
    ap.add_argument('--d', type=int, default=64)
    ap.add_argument('--layers', type=int, default=2)
    ap.add_argument('--joins', type=int, default=2500, help='mixed-wall problems to make for each angle')
    a = ap.parse_args()
    global REPEATS
    REPEATS = a.repeats
    torch.set_num_threads(a.threads)
    torch.manual_seed(1)
    rnd = random.Random(1)
    info = load_holds()
    bench = benchmarks()

    # Every group is one model in the end: (board index, angle) -> its sequences.
    groups = {}
    for key, angle, grade, S, M, E in bench:
        b = BOARDS.index(key)
        groups.setdefault((b, angle), []).append(sequence(b, angle, grade, S, M, E, lambda p: POS0 + b * NPOS + p))
    for angle in (40, 25):
        made = joins(bench, info, angle, a.joins, rnd)
        groups[(MIX, angle)] = [sequence(MIX, angle, g, S, M, E, lambda h: POS0 + BOARDS.index(h[0]) * NPOS + h[1])
                                for g, S, M, E in made]
    train, val = {}, {}
    for k, seqs in sorted(groups.items()):
        rnd.shuffle(seqs)
        nv = max(4, len(seqs) // 8)
        val[k], train[k] = seqs[:nv], seqs[nv:]
        print('mix' if k[0] == MIX else BOARDS[k[0]], k[1], len(seqs), 'problems', flush=True)

    def batch(items, drop):
        L = max(len(s) for s in items)
        x = torch.zeros(len(items), L, dtype=torch.long)
        for i, s in enumerate(items):
            x[i, :len(s)] = torch.tensor(s)
            if drop and rnd.random() < 0.3:
                x[i, 3] = LEN0 + 3            # "any number of holds"
        return x

    def loss_of(model, x):
        logits = model(x[:, :-1])
        tgt = x[:, 1:].clone()
        tgt[:, :PREFIX - 1] = PAD             # the conditions aren't predicted
        return F.cross_entropy(logits.reshape(-1, VOCAB), tgt.reshape(-1), ignore_index=PAD)

    def val_loss(model, k):
        model.eval()
        with torch.no_grad():
            return float(loss_of(model, batch(val[k], False)))

    model = Setter(hold_features(info), a.d, a.layers)
    print(sum(p.numel() for p in model.parameters()), 'parameters', flush=True)
    # The shared model: every group, the small ones drawn as often as the big ones' square root.
    keys = list(train)
    weight = [math.sqrt(len(train[k])) for k in keys]
    opt = torch.optim.AdamW(model.parameters(), lr=2e-3, weight_decay=0.1, betas=(0.9, 0.98))
    budget, t0, step, best = a.minutes * 60, time.time(), 0, 1e9
    shared = os.path.join(DATA, 'setter_shared.pt')
    os.makedirs(DATA, exist_ok=True)
    while time.time() - t0 < budget:
        frac = (time.time() - t0) / budget
        lr = 2e-3 * min(1, step / 100) * (0.05 + 0.95 * 0.5 * (1 + math.cos(math.pi * frac)))
        for g in opt.param_groups:
            g['lr'] = lr
        items = []
        for k in rnd.choices(keys, weight, k=96):
            items.append(rnd.choice(train[k]))
        model.train()
        loss = loss_of(model, batch(items, True))
        opt.zero_grad()
        loss.backward()
        nn.utils.clip_grad_norm_(model.parameters(), 1.0)
        opt.step()
        step += 1
        if step % 100 == 0:
            vl = sum(val_loss(model, k) * w for k, w in zip(keys, weight)) / sum(weight)
            if step % 500 == 0:
                print(f'step {step} {time.time() - t0:.0f}s train {float(loss):.3f} val {vl:.3f}', flush=True)
            if vl < best:
                best = vl
                torch.save(model.state_dict(), shared)
    print('shared model: best val', round(best, 3), flush=True)

    # Then each board and angle by itself, for as long as it keeps getting better on its held-out problems.
    for k in keys:
        model.load_state_dict(torch.load(shared))
        before = val_loss(model, k)
        opt = torch.optim.AdamW(model.parameters(), lr=3e-4, weight_decay=0.1)
        best, state, since = before, {n: t.clone() for n, t in model.state_dict().items()}, 0
        for s in range(600):
            model.train()
            loss = loss_of(model, batch(rnd.choices(train[k], k=min(64, len(train[k]))), True))
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            if s % 20 == 19:
                vl = val_loss(model, k)
                if vl < best - 1e-4:
                    best, state, since = vl, {n: t.clone() for n, t in model.state_dict().items()}, 0
                else:
                    since += 1
                    if since >= 4:
                        break
        model.load_state_dict(state)
        b, angle = k
        name = 'mix' if b == MIX else BOARDS[b]
        holds = []
        for hb in (HOME if b == MIX else [BOARDS[b]]):
            start = POS0 + BOARDS.index(hb) * NPOS
            holds += list(range(start, start + NPOS))
        ids = [PAD, SEP_S, SEP_M, SEP_E, EOS, BOARD0 + b, ANGLE0 + (0 if angle == 40 else 1)]
        ids += list(range(GRADE0, GRADE0 + len(GRADES))) + list(range(LEN0, LEN0 + 4)) + holds
        path = os.path.join(ASSETS, f'setter_{name}_{angle}.bin')
        export(model, path, torch.tensor(ids), val[k][:6])
        print(f'{name} {angle}: {len(train[k])} problems, held-out loss {before:.3f} shared -> {best:.3f} own, '
              f'{os.path.getsize(path) // 1024} KB', flush=True)


if __name__ == '__main__':
    main()
