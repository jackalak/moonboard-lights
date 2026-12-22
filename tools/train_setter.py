#!/usr/bin/env python3
"""Trains the on-device problem setter: a small GPT-style model that writes a MoonBoard problem
hold by hold (start holds, hand holds bottom to top, finish holds), given the board, the grade,
the angle, how popular the problem should be and roughly how many holds it should use.

  python3 tools/train_setter.py --minutes 40 --out assets/setter.bin

Training data: assets/problems_<board>.tsv.gz. The app's SetterModel.java reads setter.bin.
"""
import argparse, gzip, math, os, random, struct, time
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F

HERE = os.path.dirname(os.path.abspath(__file__))
ASSETS = os.path.join(HERE, '..', 'assets')
BOARDS = ['2010', '2016', '2017', '2019', '2024', 'mini2020', 'mini2025']
GRADES = ["5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+", "7B", "7B+", "7C", "7C+", "8A", "8A+",
          "8B", "8B+", "8C", "8C+"]
PAD, SEP_S, SEP_M, SEP_E, EOS = 0, 1, 2, 3, 4
BOARD0 = 5
GRADE0 = BOARD0 + len(BOARDS)          # 12
ANGLE0 = GRADE0 + len(GRADES)          # 31: 40, 25, other
QUAL0 = ANGLE0 + 3                     # 34: no repeats, 1-4, 5-29, 30+, benchmark
LEN0 = QUAL0 + 5                       # 39: few holds, medium, many, any
POS0 = LEN0 + 4                        # 43
ROWS, COLS = 18, 11
VOCAB = POS0 + len(BOARDS) * ROWS * COLS
PREFIX = 5
T = 32


def beside(path):
    """Where the working files go: data/ rather than assets/, or they'd end up in the app."""
    if os.path.dirname(os.path.abspath(path)) != os.path.abspath(ASSETS):
        return path
    folder = os.path.join(os.path.dirname(os.path.abspath(ASSETS)), 'data')
    os.makedirs(folder, exist_ok=True)
    return os.path.join(folder, os.path.basename(path))


def pos_token(b, hold):
    c = ord(hold[0]) - 65
    r = int(hold[1:])
    return POS0 + b * ROWS * COLS + c * ROWS + (r - 1)


def len_bucket(n):
    return 0 if n <= 6 else 1 if n <= 9 else 2


def load():
    seqs = []
    for b, key in enumerate(BOARDS):
        n = 0
        with gzip.open(os.path.join(ASSETS, f'problems_{key}.tsv.gz'), 'rt', encoding='utf-8') as f:
            next(f)
            for line in f:
                x = line.rstrip('\n').split('\t')
                if len(x) < 9 or x[1] not in GRADES:
                    continue
                order = lambda hs: sorted([h for h in hs.split(',') if h], key=lambda h: (int(h[1:]), h[0]))
                S, M, E = order(x[6]), order(x[7]), order(x[8])
                nh = len(S) + len(M) + len(E)
                if not S or not E or len(S) > 2 or len(E) > 2 or nh < 3 or nh > T - PREFIX - 4:
                    continue
                if len(set(S + M + E)) != nh:
                    continue
                rep, bench = int(x[3] or 0), x[4] == '1'
                q = 4 if bench else 0 if rep == 0 else 1 if rep < 5 else 2 if rep < 30 else 3
                a = 0 if x[5] == '40' else 1 if x[5] == '25' else 2
                seq = [BOARD0 + b, GRADE0 + GRADES.index(x[1]), ANGLE0 + a, QUAL0 + q, LEN0 + len_bucket(nh), SEP_S]
                seq += [pos_token(b, h) for h in S] + [SEP_M] + [pos_token(b, h) for h in M] + [SEP_E]
                seq += [pos_token(b, h) for h in E] + [EOS]
                seqs.append(seq)
                n += 1
        print(key, n, flush=True)
    return seqs


class Block(nn.Module):
    def __init__(self, d, h):
        super().__init__()
        self.h = h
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
        x = x + self.proj((att @ v).transpose(1, 2).reshape(B, L, D))
        return x + self.fc2(F.gelu(self.fc(self.ln2(x)), approximate='tanh'))


class Setter(nn.Module):
    def __init__(self, d=128, layers=3, heads=4):
        super().__init__()
        self.d, self.heads = d, heads
        self.tok = nn.Embedding(VOCAB, d)
        self.col = nn.Embedding(COLS + 1, d)      # 0 = not a hold
        self.row = nn.Embedding(ROWS + 1, d)
        self.pos = nn.Embedding(T, d)
        self.blocks = nn.ModuleList([Block(d, heads) for _ in range(layers)])
        self.ln = nn.LayerNorm(d)
        ids = torch.arange(VOCAB)
        p = (ids - POS0).clamp(min=0) % (ROWS * COLS)
        self.register_buffer('colid', torch.where(ids >= POS0, p // ROWS + 1, torch.zeros_like(ids)))
        self.register_buffer('rowid', torch.where(ids >= POS0, p % ROWS + 1, torch.zeros_like(ids)))
        self.register_buffer('mask', torch.triu(torch.ones(T, T, dtype=torch.bool), 1))
        for m in self.modules():
            if isinstance(m, (nn.Linear, nn.Embedding)):
                nn.init.normal_(m.weight, std=0.02)
            if isinstance(m, nn.Linear):
                nn.init.zeros_(m.bias)

    def table(self):
        """Every token's vector: its own, plus (for holds) a shared column and row vector."""
        return self.tok.weight + self.col(self.colid) + self.row(self.rowid)

    def forward(self, x):
        E = self.table()
        h = E[x] + self.pos.weight[:x.shape[1]]
        for b in self.blocks:
            h = b(h, self.mask)
        return self.ln(h) @ E.t()


def export(model, path, tests):
    def w(f, t):
        f.write(t.detach().float().cpu().numpy().astype('<f2').tobytes())
    with open(path, 'wb') as f:
        f.write(b'BLSET1\0\0')
        f.write(struct.pack('<6i', VOCAB, model.d, len(model.blocks), model.heads, T, POS0))
        w(f, model.table())
        w(f, model.pos.weight)
        for b in model.blocks:
            for t in (b.ln1.weight, b.ln1.bias, b.qkv.weight, b.qkv.bias, b.proj.weight, b.proj.bias,
                      b.ln2.weight, b.ln2.bias, b.fc.weight, b.fc.bias, b.fc2.weight, b.fc2.bias):
                w(f, t)
        w(f, model.ln.weight)
        w(f, model.ln.bias)
    # Reference outputs, to check the Java code gives the same numbers.
    with open(beside(path) + '.test', 'w') as f:
        model.eval()
        with torch.no_grad():
            for seq in tests:
                lg = F.log_softmax(model(torch.tensor([seq])), -1)[0]
                f.write(' '.join(map(str, seq)) + '\n')
                for i in range(len(seq)):
                    top = lg[i].topk(5)
                    f.write(' '.join(f'{int(j)}:{float(v):.4f}' for v, j in zip(top.values, top.indices)) + '\n')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--minutes', type=float, default=40)
    ap.add_argument('--out', default=os.path.join(ASSETS, 'setter.bin'))
    ap.add_argument('--threads', type=int, default=6)
    ap.add_argument('--d', type=int, default=128)
    ap.add_argument('--layers', type=int, default=3)
    ap.add_argument('--batch', type=int, default=384)
    a = ap.parse_args()
    torch.set_num_threads(a.threads)
    torch.manual_seed(1)
    random.seed(1)
    seqs = load()
    random.shuffle(seqs)
    nval = max(2000, len(seqs) // 40)
    val, train = seqs[:nval], seqs[nval:]
    print(len(train), 'train', len(val), 'val', 'vocab', VOCAB, flush=True)

    def batch(items, drop):
        L = max(len(s) for s in items)
        x = torch.zeros(len(items), L, dtype=torch.long)
        for i, s in enumerate(items):
            x[i, :len(s)] = torch.tensor(s)
            if drop and random.random() < 0.3:
                x[i, 4] = LEN0 + 3            # "any number of holds"
        return x

    def loss_of(model, x):
        logits = model(x[:, :-1])
        tgt = x[:, 1:].clone()
        tgt[:, :PREFIX - 1] = PAD             # the conditions aren't predicted
        return F.cross_entropy(logits.reshape(-1, VOCAB), tgt.reshape(-1), ignore_index=PAD)

    model = Setter(a.d, a.layers)
    print(sum(p.numel() for p in model.parameters()), 'parameters', flush=True)
    opt = torch.optim.AdamW(model.parameters(), lr=2e-3, weight_decay=0.05, betas=(0.9, 0.98))
    budget = a.minutes * 60
    t0 = time.time()
    step, done = 0, False
    best = 1e9
    while not done:
        # Batches of similar length waste less on padding.
        chunks = [train[i:i + a.batch * 50] for i in range(0, len(train), a.batch * 50)]
        random.shuffle(train)
        batches = []
        for ch in chunks:
            ch = sorted(ch, key=len)
            batches += [ch[i:i + a.batch] for i in range(0, len(ch), a.batch)]
        random.shuffle(batches)
        for items in batches:
            frac = (time.time() - t0) / budget
            if frac >= 1:
                done = True
                break
            lr = 2e-3 * min(1, step / 200) * (0.05 + 0.95 * 0.5 * (1 + math.cos(math.pi * frac)))
            for g in opt.param_groups:
                g['lr'] = lr
            model.train()
            loss = loss_of(model, batch(items, True))
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            step += 1
            if step % 200 == 0:
                model.eval()
                with torch.no_grad():
                    vl = sum(float(loss_of(model, batch(val[i:i + 1000], False))) for i in range(0, len(val), 1000))
                    vl /= math.ceil(len(val) / 1000)
                print(f'step {step} {time.time() - t0:.0f}s lr {lr:.5f} train {float(loss):.3f} val {vl:.3f}', flush=True)
                if vl < best:
                    best = vl
                    torch.save(model.state_dict(), beside(a.out) + '.pt')
    model.load_state_dict(torch.load(beside(a.out) + '.pt'))
    export(model, a.out, val[:20])
    print('saved', a.out, os.path.getsize(a.out) // 1024, 'KB, best val', best, flush=True)


if __name__ == '__main__':
    main()
