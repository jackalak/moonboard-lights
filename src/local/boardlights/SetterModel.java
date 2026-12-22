package local.boardlights;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The problem-setting model: a small GPT-style network (trained by tools/train_setter.py on the
 * problem lists) that writes a problem one hold at a time. Plain Java, no libraries, so it runs
 * on any device; one step costs a few million multiplications.
 *
 * Use: reset(), then step(token) for each token so far; each step returns scores for the
 * candidate next tokens you ask about.
 */
public final class SetterModel {
    public final int vocab, d, layers, heads, maxLen, pos0;
    private final float[] emb;        // [vocab][d], also the output layer
    private final float[] posEmb;     // [maxLen][d]
    private final float[][] ln1w, ln1b, qkvW, qkvB, projW, projB, ln2w, ln2b, fcW, fcB, fc2W, fc2B;
    private final float[] lnW, lnB;

    // Decoding state: what each earlier token left behind in each layer.
    private final float[][] keys, values;   // [layer][maxLen * d]
    private int t;
    private final float[] x, a, q3, att, mlp, out, score;

    public SetterModel(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw, 1 << 16));
        byte[] magic = new byte[8];
        in.readFully(magic);
        if (magic[0] != 'B' || magic[1] != 'L' || magic[2] != 'S' || magic[5] != '1') {
            throw new IOException("Not a setter model");
        }
        vocab = readInt(in);
        d = readInt(in);
        layers = readInt(in);
        heads = readInt(in);
        maxLen = readInt(in);
        pos0 = readInt(in);
        if (vocab <= 0 || vocab > 100000 || d <= 0 || d > 1024 || layers <= 0 || layers > 16
                || heads <= 0 || d % heads != 0 || maxLen <= 0 || maxLen > 512) {
            throw new IOException("Bad setter model header");
        }
        emb = read(in, vocab * d);
        posEmb = read(in, maxLen * d);
        ln1w = new float[layers][]; ln1b = new float[layers][];
        qkvW = new float[layers][]; qkvB = new float[layers][];
        projW = new float[layers][]; projB = new float[layers][];
        ln2w = new float[layers][]; ln2b = new float[layers][];
        fcW = new float[layers][]; fcB = new float[layers][];
        fc2W = new float[layers][]; fc2B = new float[layers][];
        for (int l = 0; l < layers; l++) {
            ln1w[l] = read(in, d); ln1b[l] = read(in, d);
            qkvW[l] = read(in, 3 * d * d); qkvB[l] = read(in, 3 * d);
            projW[l] = read(in, d * d); projB[l] = read(in, d);
            ln2w[l] = read(in, d); ln2b[l] = read(in, d);
            fcW[l] = read(in, 4 * d * d); fcB[l] = read(in, 4 * d);
            fc2W[l] = read(in, 4 * d * d); fc2B[l] = read(in, d);
        }
        lnW = read(in, d);
        lnB = read(in, d);
        keys = new float[layers][maxLen * d];
        values = new float[layers][maxLen * d];
        x = new float[d];
        a = new float[d];
        q3 = new float[3 * d];
        att = new float[maxLen];
        mlp = new float[4 * d];
        out = new float[d];
        score = new float[d];
    }

    /** Another decoder with the same weights (not copied), so several threads can each run one. */
    public SetterModel(SetterModel m) {
        vocab = m.vocab;
        d = m.d;
        layers = m.layers;
        heads = m.heads;
        maxLen = m.maxLen;
        pos0 = m.pos0;
        emb = m.emb;
        posEmb = m.posEmb;
        ln1w = m.ln1w; ln1b = m.ln1b;
        qkvW = m.qkvW; qkvB = m.qkvB;
        projW = m.projW; projB = m.projB;
        ln2w = m.ln2w; ln2b = m.ln2b;
        fcW = m.fcW; fcB = m.fcB;
        fc2W = m.fc2W; fc2B = m.fc2B;
        lnW = m.lnW;
        lnB = m.lnB;
        keys = new float[layers][maxLen * d];
        values = new float[layers][maxLen * d];
        x = new float[d];
        a = new float[d];
        q3 = new float[3 * d];
        att = new float[maxLen];
        mlp = new float[4 * d];
        out = new float[d];
        score = new float[d];
    }

    private static int readInt(DataInputStream in) throws IOException {
        return Integer.reverseBytes(in.readInt());
    }

    /** Little-endian 16-bit floats. */
    private static float[] read(DataInputStream in, int n) throws IOException {
        byte[] b = new byte[n * 2];
        in.readFully(b);
        float[] f = new float[n];
        for (int i = 0; i < n; i++) {
            int h = (b[2 * i] & 0xff) | ((b[2 * i + 1] & 0xff) << 8);
            int sign = h >>> 15, exp = (h >>> 10) & 0x1f, man = h & 0x3ff;
            float v;
            if (exp == 0) v = man * (1f / (1 << 24));
            else if (exp == 31) v = man == 0 ? Float.POSITIVE_INFINITY : Float.NaN;
            else v = (float) ((1 + man / 1024.0) * Math.pow(2, exp - 15));
            f[i] = sign == 0 ? v : -v;
        }
        return f;
    }

    public void reset() {
        t = 0;
    }

    public int length() {
        return t;
    }

    private static void layerNorm(float[] in, float[] w, float[] b, float[] outv, int n) {
        float mean = 0;
        for (int i = 0; i < n; i++) mean += in[i];
        mean /= n;
        float var = 0;
        for (int i = 0; i < n; i++) {
            float c = in[i] - mean;
            var += c * c;
        }
        float inv = (float) (1.0 / Math.sqrt(var / n + 1e-5));
        for (int i = 0; i < n; i++) outv[i] = (in[i] - mean) * inv * w[i] + b[i];
    }

    /** outv[r] = W[r] . in + b[r], W stored row by row as [rows][cols]. */
    private static void linear(float[] w, float[] b, float[] in, float[] outv, int rows, int cols) {
        for (int r = 0, o = 0; r < rows; r++, o += cols) {
            // Four sums side by side: the processor can overlap them, one long sum it can't.
            float s0 = b[r], s1 = 0, s2 = 0, s3 = 0;
            int c = 0;
            for (; c + 3 < cols; c += 4) {
                int i = o + c;
                s0 += w[i] * in[c];
                s1 += w[i + 1] * in[c + 1];
                s2 += w[i + 2] * in[c + 2];
                s3 += w[i + 3] * in[c + 3];
            }
            for (; c < cols; c++) s0 += w[o + c] * in[c];
            outv[r] = s0 + s1 + s2 + s3;
        }
    }

    /** Feed the next token. Afterwards scores() gives what may follow it. */
    public void step(int token) {
        if (t >= maxLen) throw new IllegalStateException("Sequence too long");
        if (token < 0 || token >= vocab) throw new IllegalArgumentException("Bad token " + token);
        final int dh = d / heads;
        final float scale = (float) (1.0 / Math.sqrt(dh));
        for (int i = 0; i < d; i++) x[i] = emb[token * d + i] + posEmb[t * d + i];
        for (int l = 0; l < layers; l++) {
            layerNorm(x, ln1w[l], ln1b[l], a, d);
            linear(qkvW[l], qkvB[l], a, q3, 3 * d, d);
            float[] ks = keys[l], vs = values[l];
            System.arraycopy(q3, d, ks, t * d, d);
            System.arraycopy(q3, 2 * d, vs, t * d, d);
            for (int h = 0; h < heads; h++) {
                int off = h * dh;
                float max = Float.NEGATIVE_INFINITY;
                for (int s = 0; s <= t; s++) {
                    float dot = 0;
                    int ko = s * d + off;
                    for (int i = 0; i < dh; i++) dot += q3[off + i] * ks[ko + i];
                    att[s] = dot * scale;
                    if (att[s] > max) max = att[s];
                }
                float sum = 0;
                for (int s = 0; s <= t; s++) {
                    att[s] = (float) Math.exp(att[s] - max);
                    sum += att[s];
                }
                for (int i = 0; i < dh; i++) a[off + i] = 0;
                for (int s = 0; s <= t; s++) {
                    float p = att[s] / sum;
                    int vo = s * d + off;
                    for (int i = 0; i < dh; i++) a[off + i] += p * vs[vo + i];
                }
            }
            linear(projW[l], projB[l], a, out, d, d);
            for (int i = 0; i < d; i++) x[i] += out[i];
            layerNorm(x, ln2w[l], ln2b[l], a, d);
            linear(fcW[l], fcB[l], a, mlp, 4 * d, d);
            for (int i = 0; i < 4 * d; i++) {
                float v = mlp[i];
                // GELU, tanh form (the same one the training uses)
                mlp[i] = (float) (0.5 * v * (1 + Math.tanh(0.7978845608028654 * (v + 0.044715 * v * v * v))));
            }
            linear(fc2W[l], fc2B[l], mlp, out, d, 4 * d);
            for (int i = 0; i < d; i++) x[i] += out[i];
        }
        layerNorm(x, lnW, lnB, score, d);
        t++;
    }

    /** Raw score of one token coming next (after the last step). */
    public float score(int token) {
        float s = 0;
        int o = token * d;
        for (int i = 0; i < d; i++) s += score[i] * emb[o + i];
        return s;
    }
}
