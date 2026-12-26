package local.boardlights;

/**
 * The cheer when a send is logged, all made here (no recording), in two kinds: people clapping,
 * with a few whistles, or a chime running up a chord with hands clapping under it. There are no
 * voices in it: a voice made by a machine sounds like nobody you would want to cheer you.
 *
 * Clapping is short bursts of noise, and what makes it a room of people is that no two clap
 * alike: each has their own pace, their own pair of hands (cupped hands sound lower, flat ones
 * higher) and is never quite in time with anybody. A whistle through the fingers is one clear
 * tone that slides up and drops off. All of it is kept well below full loudness: a small speaker
 * has room for it. No Android in here.
 */
final class Cheer {
    static final int RATE = 44100;

    /** The kinds, as Set up names them. */
    static final String[] KINDS = {"Clapping and whistles", "A chime"};
    static final int CLAPS = 0, CHIME = 1;

    /** How loud the loudest moment is, against full: about the same as the music's. */
    private static final float PEAK = 0.6f;

    /** How long the clapping lasts. */
    private static final float SECONDS = 2.1f;

    private Cheer() {
    }

    // The room: what comes back off the walls, as (seconds later, how loud), from the other side.
    private static final float[] ROOM = {0.013f, 0.22f, 0.019f, 0.2f, 0.029f, 0.16f, 0.037f, 0.13f, 0.047f, 0.1f, 0.061f, 0.08f};

    private static int seed = 20261225;

    private static float rnd() {
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed * (1f / 2147483648f);
    }

    /** 0..1 */
    private static float rnd01() {
        return rnd() * 0.5f + 0.5f;
    }

    /** One resonance: a band of what goes in, around hz. */
    private static final class Band {
        private float ic1, ic2, a1, a2, a3, k;

        void tune(float hz, float width) {
            float w = (float) Math.tan(Math.PI * Math.min(hz, 9000) / RATE);
            k = width / hz;
            a1 = 1 / (1 + w * (w + k));
            a2 = w * a1;
            a3 = w * a2;
        }

        float run(float x) {
            float v3 = x - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
            ic1 = 2 * v1 - ic1;
            ic2 = 2 * v2 - ic2;
            return v1 * k;
        }
    }

    /** How much of a step a one-pole filter takes each sample, for a corner at hz. */
    private static float pole(float hz) {
        return (float) (1 - Math.exp(-2 * Math.PI * hz / RATE));
    }

    /** People clapping: each at their own pace and with their own pair of hands, never quite in time with anybody. */
    private static void applause(float[] left, float[] right, int n, int people, float from, float until) {
        for (int p = 0; p < people; p++) {
            float pace = 0.19f + 0.11f * rnd01();          // from clap to clap: three to five a second
            float loud = 0.35f + 0.65f * rnd01();
            float fall = (float) Math.exp(-1.0 / ((0.007f + 0.011f * rnd01()) * RATE));
            float pan = 0.95f * rnd(), gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            Band band = new Band();
            band.tune(950 + 1700 * rnd01(), 650 + 500 * rnd01());      // cupped hands sound lower, flat ones higher
            float when = from + 0.4f * rnd01(), stop = until - 0.35f * rnd01();
            while (when < stop) {
                float l = loud * (0.8f + 0.2f * rnd01()) * Math.min(1, (when - from + 0.03f) / 0.25f) * Math.min(1, (until - when) / 0.45f);
                int at = (int) (when * RATE), rise = RATE / 1500;
                float env = 1;
                for (int i = 0; i < RATE / 10 && at + i < n && env > 0.001f; i++) {
                    float s = band.run(rnd()) * env * l * Math.min(1, i / (float) rise);
                    left[at + i] += s * gl;
                    right[at + i] += s * gr;
                    env *= fall;
                }
                when += pace * (0.9f + 0.2f * rnd01());
            }
        }
    }

    /** A whistle through the fingers: one clear tone that slides up, holds and drops off, with a little air in it. */
    private static void whistle(float[] left, float[] right, int n, float when, float from, float to, float len, float pan) {
        float gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
        Band air = new Band();
        double p = 0;
        float flutter = 6.28f * rnd01();
        int at = (int) (when * RATE), length = (int) (len * RATE);
        for (int i = 0; i < length && at + i < n; i++) {
            float u = i / (float) length, up = Math.min(1, u / 0.35f);
            float hz = from + (to - from) * (up * up * (3 - 2 * up) - 0.08f * Math.max(0, (u - 0.8f) / 0.2f));
            if ((i & 31) == 0) air.tune(hz, 500);
            p += hz / RATE;
            float env = Math.min(1, u / 0.06f) * Math.min(1, (1 - u) / 0.12f);
            float tone = (float) Math.sin(2 * Math.PI * p) * (0.9f + 0.1f * (float) Math.sin(2 * Math.PI * 27 * i / RATE + flutter));
            float s = (tone + air.run(rnd()) * 0.5f) * env;
            left[at + i] += s * gl;
            right[at + i] += s * gr;
        }
    }

    /** Adds a part to the whole, as loud against the others as asked: measured where it sounds. */
    private static void add(float[] left, float[] right, float[] pl, float[] pr, float level) {
        double sum = 0;
        int heard = 0;
        for (int i = 0; i < pl.length; i++) {
            if (Math.abs(pl[i]) > 1e-7f || Math.abs(pr[i]) > 1e-7f) {
                sum += pl[i] * pl[i] + pr[i] * pr[i];
                heard++;
            }
        }
        if (heard > 0 && sum > 0) {
            float g = level / (float) Math.sqrt(sum / (2.0 * heard));
            for (int i = 0; i < pl.length; i++) {
                left[i] += pl[i] * g;
                right[i] += pr[i] * g;
            }
        }
        java.util.Arrays.fill(pl, 0);
        java.util.Arrays.fill(pr, 0);
    }

    /** Hands clapping, under the rest: short bursts of noise, each at its own pitch and place. */
    private static void claps(float[] left, float[] right, int n, int count, float level, float from) {
        for (int c = 0; c < count; c++) {
            float when = from + (1.6f - from) * rnd01();
            float loud = (0.4f + 0.6f * rnd01()) * Math.min(1, (when - from + 0.05f) / 0.2f) * Math.max(0, 1 - (when - 0.6f) / 1.1f);
            Band band = new Band();
            band.tune(900 + 1300 * rnd01(), 700);
            float pan = rnd(), gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            float env = 1, fall = (float) Math.exp(-1.0 / ((0.010f + 0.012f * rnd01()) * RATE));
            int at = (int) (when * RATE), rise = RATE / 700;
            for (int i = 0; i < RATE / 8 && at + i < n; i++) {
                float s = band.run(rnd()) * env * loud * level * Math.min(1, i / (float) rise);
                left[at + i] += s * gl;
                right[at + i] += s * gr;
                env *= fall;
            }
        }
    }

    /** A chime running up the chord and ringing on: plain tones, each with a little of its octave in it. */
    private static void chime(float[] left, float[] right, int n) {
        final float[] hz = {440f, 554.37f, 659.26f, 880f, 1108.73f, 1318.51f};
        final float[] when = {0f, 0.09f, 0.18f, 0.27f, 0.38f, 0.38f};
        for (int k = 0; k < hz.length; k++) {
            int at = (int) (when[k] * RATE);
            float pan = -0.5f + k * 0.2f, gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            float ring = k >= 4 ? 0.5f : 0.34f, loud = k == 5 ? 0.3f : 0.5f;
            double p = 0;
            for (int i = 0; at + i < n; i++) {
                float t = i / (float) RATE;
                float env = Math.min(1, t / 0.004f) * (float) Math.exp(-t / ring);
                if (env < 0.0005f && t > 0.1f) break;
                p += hz[k] / RATE;
                double a = 2 * Math.PI * p;
                float s = (float) (Math.sin(a) + 0.3 * Math.sin(2 * a) * Math.exp(-t / 0.15) + 0.1 * Math.sin(3 * a) * Math.exp(-t / 0.08))
                        * env * loud;
                left[at + i] += s * gl;
                right[at + i] += s * gr;
            }
        }
    }

    /** The whole cheer of that kind: left and right in turn. */
    static synchronized short[] render(int kind) {
        // (The numbers the two kinds have always been made from: the clapping is the one that was chosen by ear.)
        seed = 20261225 + 7919 * (kind == CHIME ? 2 : 1);
        final int n = (int) ((kind == CHIME ? 1.75f : SECONDS) * RATE);
        float[] left = new float[n], right = new float[n];
        if (kind == CHIME) {
            chime(left, right, n);
            claps(left, right, n, 30, 0.55f, 0.35f);
        } else {
            // Each part is made by itself and then set against the others by how loud it is.
            float[] l = new float[n], r = new float[n];
            applause(l, r, n, 24, 0.03f, SECONDS - 0.05f);
            add(left, right, l, r, 1f);
            whistle(l, r, n, 0.3f, 2000, 2950, 0.45f, -0.5f);
            add(left, right, l, r, 0.22f);
            whistle(l, r, n, 0.85f, 2350, 3250, 0.32f, 0.6f);
            add(left, right, l, r, 0.18f);
            whistle(l, r, n, 1.3f, 1900, 2700, 0.36f, 0.1f);
            add(left, right, l, r, 0.14f);
        }

        // The room: a little of each side comes back from the other, a few times, soon after.
        float[] dl = left.clone(), dr = right.clone();
        for (int r = 0; r < ROOM.length; r += 2) {
            int d = (int) (ROOM[r] * RATE);
            float g = ROOM[r + 1];
            for (int i = d; i < n; i++) {
                left[i] += dr[i - d] * g;
                right[i] += dl[i - d] * g;
            }
        }

        // The very top and the very bottom taken off: neither belongs to a voice, and a small
        // speaker only rattles with them.
        float top = pole(7000), low = pole(120);
        float tl = 0, tr = 0, ll = 0, lr = 0;
        for (int i = 0; i < n; i++) {
            tl += top * (left[i] - tl);
            tr += top * (right[i] - tr);
            ll += low * (tl - ll);
            lr += low * (tr - lr);
            left[i] = tl - ll;
            right[i] = tr - lr;
        }

        // Its loudest moment at PEAK, the start and the end faded.
        float peak = 0.001f;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.max(Math.abs(left[i]), Math.abs(right[i])));
        float gain = PEAK / peak;
        short[] out = new short[2 * n];
        int in = RATE / 300, fade = RATE / 12;
        for (int i = 0; i < n; i++) {
            float f = i < in ? i / (float) in : i > n - fade ? (n - i) / (float) fade : 1;
            out[2 * i] = (short) (left[i] * gain * f * 32767);
            out[2 * i + 1] = (short) (right[i] * gain * f * 32767);
        }
        return out;
    }
}
