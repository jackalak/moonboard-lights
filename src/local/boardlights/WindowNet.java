package local.boardlights;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The window nets behind "Guess" (since 4.17), fitted on the PC by tools/fit_window_nets.py and
 * read from assets/windownets.txt. A window of three holds slides along the climb in the order
 * the hands take them; the 20 numbers of the old Guess go in beside it.
 *
 * Two kinds, the same arithmetic:
 *
 *   a board's own   fitted on that board's problems alone, at one angle. Every hold has six
 *                   numbers of its own. Used for a climb on a single board.
 *
 *   all boards      fitted on the four full boards and both angles together, for the mixed wall.
 *                   No hold has numbers of its own here: a hold goes in as what its own set's
 *                   labels and problems say of it, in words every set shares (how it is held from
 *                   the side the hand comes from, what its measured side adds, its room, how hard
 *                   it is, its usual grade). Of the ways tried it is the one that lost least on
 *                   climbs whose holds it had never seen together. There are three, fitted from
 *                   different starts: their mean is the answer, and where they are far apart
 *                   there is none.
 *
 * Where there is no answer (a jug of our own in the climb, a board outside the four, the nets
 * not read) the caller keeps the old Guess. Whatever comes out is still held within a grade and
 * a half of the straight line (Maker.guess).
 */
public final class WindowNet {
    private WindowNet() { }

    /** Numbers on where the hands are at a step, and on the hold in the shared words. */
    static final int NUM = 10, DESC = 11;
    static final String[] FULL = {"2016", "2017", "2019", "2024"};
    /** The three nets of all boards further apart than this: no answer. On the real problems left out, 1 in 100 is. */
    static final float APART = 1.0f;

    private static final class Net {
        int e, c, h, nglob, nbias, nd, in;
        final HashMap<String, Integer> index = new HashMap<>();
        float[] mu, sp, w;
        int c1w, c1b, c2w, c2b, l1w, l1b, l2w, l2b, bw;

        /** Where each part starts in w; false if w is not the size the header says. */
        boolean place(int nholds) {
            in = e + NUM + nd;
            int at = (nholds + 1) * e;
            c1w = at; at += c * in * 3;
            c1b = at; at += c;
            c2w = at; at += c * c * 3;
            c2b = at; at += c;
            l1w = at; at += h * (2 * c + 1 + nglob);
            l1b = at; at += h;
            l2w = at; at += h;
            l2b = at; at += 1;
            bw = at; at += nbias;
            return w != null && w.length == at && mu != null && sp != null && mu.length >= 20 && sp.length >= 20;
        }
    }

    private static volatile Map<String, List<Net>> nets = new HashMap<>();
    private static volatile Set<String> old = new HashSet<>();

    public static boolean loaded() {
        return !nets.isEmpty();
    }

    /** How many nets there are under a name such as "2016/40" or "all/0". */
    static int count(String key) {
        List<Net> l = nets.get(key);
        return l == null ? 0 : l.size();
    }

    private static float[] floats(String[] p) {
        float[] v = new float[p.length - 1];
        for (int i = 1; i < p.length; i++) v[i - 1] = Float.parseFloat(p[i]);
        return v;
    }

    /** Reads the nets. A net that does not add up is left out; the rest are kept. */
    public static void load(InputStream in) throws IOException {
        Map<String, List<Net>> got = new HashMap<>();
        Set<String> keep = new HashSet<>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        Net m = null;
        String key = null;
        int nholds = 0;
        for (String line; (line = r.readLine()) != null; ) {
            String[] p = line.trim().split(" ");
            try {
                if (p[0].equals("old") && p.length == 3) {
                    keep.add(p[1] + "/" + p[2]);
                } else if (p[0].equals("net") && p.length == 10) {
                    m = new Net();
                    key = p[1] + "/" + p[2];
                    m.e = Integer.parseInt(p[3]);
                    m.c = Integer.parseInt(p[4]);
                    m.h = Integer.parseInt(p[5]);
                    m.nglob = Integer.parseInt(p[6]);
                    m.nbias = Integer.parseInt(p[7]);
                    nholds = Integer.parseInt(p[8]);
                    m.nd = Integer.parseInt(p[9]);
                    if (m.nd != 0 && m.nd != DESC) m = null;
                } else if (m == null) {
                    continue;
                } else if (p[0].equals("holds")) {
                    for (int i = 1; i < p.length; i++) if (!p[i].isEmpty()) m.index.put(p[i], m.index.size() + 1);
                } else if (p[0].equals("mu")) {
                    m.mu = floats(p);
                } else if (p[0].equals("sp")) {
                    m.sp = floats(p);
                } else if (p[0].equals("w")) {
                    m.w = floats(p);
                    if (m.index.size() == nholds && m.place(nholds) && m.nbias <= FULL.length && (m.nglob == 20 || m.nglob == 21)) {
                        List<Net> l = got.get(key);
                        if (l == null) got.put(key, l = new ArrayList<>());
                        l.add(m);
                    }
                    m = null;
                }
            } catch (NumberFormatException e) {
                m = null;
            }
        }
        nets = got;
        old = keep;
    }

    private static float[][] conv(float[] w, int ww, int wb, float[][] x, int in, int out) {
        int n = x.length;
        float[][] y = new float[n][out];
        for (int t = 0; t < n; t++) {
            for (int o = 0; o < out; o++) {
                float s = w[wb + o];
                int at = ww + o * in * 3;
                for (int k = 0; k < 3; k++) {
                    int u = t + k - 1;
                    if (u < 0 || u >= n) continue;      // past either end of the climb: nothing
                    float[] xu = x[u];
                    for (int i = 0; i < in; i++) s += w[at + i * 3 + k] * xu[i];
                }
                y[t][o] = s > 0 ? s : 0;
            }
        }
        return y;
    }

    private static float run(Net m, int[] tok, float[][] step, float[] glob, float[] share) {
        int n = tok.length, c = m.c;
        float[][] x = new float[n][m.in];
        for (int t = 0; t < n; t++) {
            System.arraycopy(m.w, tok[t] * m.e, x[t], 0, m.e);
            System.arraycopy(step[t], 0, x[t], m.e, NUM + m.nd);
        }
        float[][] b = conv(m.w, m.c2w, m.c2b, conv(m.w, m.c1w, m.c1b, x, m.in, c), c, c);
        int width = 2 * c + 1 + m.nglob;
        float[] f = new float[width];
        for (int o = 0; o < c; o++) {
            float sum = 0, max = -Float.MAX_VALUE;
            for (int t = 0; t < n; t++) {
                sum += b[t][o];
                if (b[t][o] > max) max = b[t][o];
            }
            f[o] = sum / n;
            f[c + o] = max;
        }
        f[2 * c] = n / 10f;
        System.arraycopy(glob, 0, f, 2 * c + 1, m.nglob);
        float out = m.w[m.l2b];
        for (int o = 0; o < m.h; o++) {
            float s = m.w[m.l1b + o];
            int at = m.l1w + o * width;
            for (int i = 0; i < width; i++) s += m.w[at + i] * f[i];
            if (s > 0) out += m.w[m.l2w + o] * s;
        }
        for (int k = 0; k < m.nbias; k++) out += m.w[m.bw + k] * share[k];
        return out;
    }

    private static String setOf(String id) {
        return id.substring(0, id.indexOf(':'));
    }

    /** The row of the hold on its own board, from the end of its id ("2016:C8" is row 8). */
    private static int rowOf(String id) {
        int i = id.length();
        while (i > 0 && Character.isDigit(id.charAt(i - 1))) i--;
        try {
            return Integer.parseInt(id.substring(i));
        } catch (NumberFormatException e) {
            return 9;
        }
    }

    private static int full(String set) {
        for (int k = 0; k < FULL.length; k++) if (FULL[k].equals(set)) return k;
        return -1;
    }

    /**
     * What each net under the name makes of the climb, before any clamp; null where there is no
     * such net, or (a board's own net) a hold of the climb is not one of its holds.
     * ids: for every hold of the climb, its set and its name on its own board, "2016:C8".
     */
    static float[] raws(String key, Moves.Beta b, List<Moves.Hold> all, Map<Moves.Hold, String> ids, int angle) {
        List<Net> use = nets.get(key);
        if (use == null || use.isEmpty() || b == null || b.steps.isEmpty()) return null;
        int n = b.steps.size();
        float[] f = Moves.features(b, all);
        if (f.length < 20) return null;
        float a25 = angle == 25 ? 1 : 0;
        float[][] step = new float[n][NUM + DESC];
        float[] share = new float[FULL.length];
        String[] id = new String[n];
        for (int t = 0; t < n; t++) {
            Moves.Step st = b.steps.get(t);
            id[t] = ids.get(st.to);
            if (id[t] == null || id[t].indexOf(':') < 0) return null;
            float x = st.to.x, y = st.to.y;
            float ox = st.other == null ? x : st.other.x, oy = st.other == null ? y : st.other.y;
            float fx = st.from == null ? x : st.from.x, fy = st.from == null ? y : st.from.y;
            float[] s = step[t];
            s[0] = rowOf(id[t]) / 18f - 0.5f;
            s[1] = (ox - x) / 4;
            s[2] = (oy - y) / 4;
            s[3] = (fx - x) / 4;
            s[4] = (fy - y) / 4;
            s[5] = st.hand - 0.5f;
            s[6] = st.start ? 1 : 0;
            s[7] = st.match ? 1 : 0;
            s[8] = st.finish ? 1 : 0;
            s[9] = a25;
            float side = st.side();
            boolean known = !Float.isNaN(side);
            s[10] = st.grip == Moves.DOWN ? 1 : 0;
            s[11] = st.grip == Moves.SIDE ? 1 : 0;
            s[12] = st.grip == Moves.GASTON ? 1 : 0;
            s[13] = st.grip == Moves.UNDER ? 1 : 0;
            s[14] = st.bare ? 1 : 0;
            s[15] = st.cross ? 1 : 0;
            s[16] = st.to.room;
            s[17] = st.to.hard / 4;
            s[18] = (st.to.grade - 4.5f) / 2;
            s[19] = known ? side : 0;
            s[20] = known ? 1 : 0;
            int k = full(setOf(id[t]));
            if (k >= 0) share[k] += 1f / n;
        }
        float[] out = new float[use.size()];
        for (int q = 0; q < out.length; q++) {
            Net m = use.get(q);
            int[] tok = new int[n];
            if (!m.index.isEmpty()) {
                for (int t = 0; t < n; t++) {
                    Integer i = m.index.get(id[t]);
                    if (i == null) return null;
                    tok[t] = i;
                }
            }
            float[] glob = new float[m.nglob];
            for (int i = 0; i < 20; i++) glob[i] = i == 12 || i == 13 ? 0 : (f[i] - m.mu[i]) / m.sp[i];
            if (m.nglob > 20) glob[20] = a25;
            out[q] = run(m, tok, step, glob, share);
        }
        return out;
    }

    /**
     * The nets' grade for the climb (0 = 5+), before the clamp to the straight line; NaN where
     * they have none and the old Guess should stay.
     * ids: every hold's set and name, "2016:C8"; a jug of our own as "2016:*C8".
     */
    public static float guess(Moves.Beta b, List<Moves.Hold> all, Map<Moves.Hold, String> ids, int angle) {
        if (nets.isEmpty() || b == null || b.steps.isEmpty()) return Float.NaN;
        String one = null;
        boolean several = false, four = true;
        for (Moves.Step st : b.steps) {
            String id = ids.get(st.to);
            if (id == null || id.indexOf(':') < 0 || id.indexOf('*') >= 0) return Float.NaN;     // a jug of our own, or a hold nobody told us of
            String set = setOf(id);
            if (full(set) < 0) four = false;
            if (one == null) one = set;
            else if (!one.equals(set)) several = true;
        }
        if (one == null) return Float.NaN;
        if (!several) {
            String key = one + "/" + angle;
            if (old.contains(key)) return Float.NaN;
            float[] r = raws(key, b, all, ids, angle);
            if (r != null && r.length > 0) {
                float s = 0;
                for (float v : r) s += v;
                return s / r.length;
            }
        }
        if (!four) return Float.NaN;
        float[] r = raws("all/0", b, all, ids, angle);
        if (r == null || r.length == 0) return Float.NaN;
        float s = 0, lo = r[0], hi = r[0];
        for (float v : r) {
            s += v;
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return hi - lo > APART ? Float.NaN : s / r.length;
    }
}
