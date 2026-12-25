package local.boardlights;

/**
 * The cheer when a send is logged, all made here (no recording), in three kinds to choose from:
 * voices shouting "hoo-RAY!" on the notes of one chord, a bigger and breathier crowd, or a chime
 * running up a chord. Hands clap under each. A voice is the buzz of a throat, with its top taken
 * off and some breath in it, through three moving resonances, which is how a mouth shapes a
 * vowel: "oo", a short "r", then "ay". All of it is kept well below full loudness: a small
 * speaker has room for it. No Android in here.
 */
final class Cheer {
    static final int RATE = 44100;

    /** The kinds, as Set up names them. */
    static final String[] KINDS = {"Voices in harmony", "A crowd", "A chime"};
    static final int VOICES = 0, CROWD = 1, CHIME = 2;

    /** How loud the loudest moment is, against full: about the same as the music's. */
    private static final float PEAK = 0.6f;

    private Cheer() {
    }

    // The shout, as points in time (seconds): the three resonances of the mouth (Hz), how loud,
    // the pitch against the voice's own, and how much of it is breath.
    private static final float[] T = {0.00f, 0.05f, 0.20f, 0.27f, 0.36f, 0.50f, 0.85f, 1.15f};
    private static final float[] F1 = {320, 320, 330, 430, 560, 580, 400, 350};
    private static final float[] F2 = {800, 800, 820, 1150, 1850, 1950, 2200, 2250};
    private static final float[] F3 = {2300, 2300, 2300, 1600, 2500, 2650, 2900, 2950};
    private static final float[] AMP = {0, 0.55f, 0.6f, 0.45f, 0.95f, 1, 0.8f, 0};
    private static final float[] PITCH = {0.97f, 1, 1.02f, 1.08f, 1.4f, 1.5f, 1.45f, 1.25f};
    private static final float[] BREATH = {1, 0.45f, 0.2f, 0.2f, 0.18f, 0.16f, 0.18f, 0.3f};

    // The voices, low to high: the notes of one chord (A, E, A, C sharp, E).
    private static final float[] NOTES = {110, 110, 110, 165, 165, 165, 220, 220, 220, 220, 220, 275, 275, 275, 275, 330, 330, 330};

    // The room: what comes back off the walls, as (seconds later, how loud), from the other side.
    private static final float[] ROOM = {0.013f, 0.22f, 0.019f, 0.2f, 0.029f, 0.16f, 0.037f, 0.13f, 0.047f, 0.1f, 0.061f, 0.08f};

    private static float at(float[] v, float t) {
        if (t <= T[0]) return v[0];
        for (int i = 1; i < T.length; i++) {
            if (t < T[i]) return v[i - 1] + (v[i] - v[i - 1]) * (t - T[i - 1]) / (T[i] - T[i - 1]);
        }
        return v[v.length - 1];
    }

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

    /**
     * The voices. Each comes in a little early or late, at its own speed, and no two of its cycles
     * are quite alike: that is what makes many voices a crowd and not one machine.
     * off: how far off its note a voice may be, in semitones; late: how late it may come in, in
     * seconds; airy: how much more breath than usual; wide: how much wider the mouth's resonances.
     */
    private static void voices(float[] left, float[] right, int n, float[] notes, float off, float late, float airy, float wide) {
        for (int v = 0; v < notes.length; v++) {
            float f0 = notes[v] * (float) Math.pow(2, off * rnd() / 12);
            float mouth = 1 + 0.15f * Math.min(1, Math.max(0, (notes[v] - 110) / 220)) + 0.03f * rnd();   // a smaller head rings higher
            int start = (int) (rnd01() * late * RATE);
            float slow = 0.92f + 0.2f * rnd01();
            float lift = 0.96f + 0.08f * rnd01();       // how far this one goes up on the "ray"
            float loud = 0.7f + 0.3f * rnd01();
            float air = (0.9f + 0.4f * rnd01()) * airy;    // how much breath is in this voice
            float tilt = pole(1000 + 500 * rnd01());    // how bright its buzz is
            float vibHz = 4.8f + 1.6f * rnd01();
            float pan = 0.85f * rnd();
            float gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            Band b1 = new Band(), b2 = new Band(), b3 = new Band();
            double phase = rnd01(), vib = rnd01();
            float drift = 0, amp = 0, breath = 0, hz = f0, soft = 0, cycle = 1, shimmer = 1;
            for (int i = 0; start + i < n; i++) {
                float t = i / (float) RATE / slow;
                if (t > T[T.length - 1]) break;
                if ((i & 15) == 0) {
                    b1.tune(at(F1, t) * mouth, 120 * wide);
                    b2.tune(at(F2, t) * mouth, 160 * wide);
                    b3.tune(at(F3, t) * mouth, 240 * wide);
                    amp = at(AMP, t) * loud;
                    breath = Math.min(t < 0.05f ? 1 : 0.8f, at(BREATH, t) * air);
                    drift += 0.02f * (rnd() - drift);
                    vib += 16 * vibHz / RATE;
                    if (vib >= 1) vib -= 1;
                    // The pitch wavers more as the shout goes on.
                    hz = f0 * (1 + (at(PITCH, t) - 1) * lift)
                            * (1 + drift * 0.4f + 0.018f * Math.min(1, t) * (float) Math.sin(2 * Math.PI * vib));
                }
                double inc = hz * cycle / RATE;
                phase += inc;
                if (phase >= 1) {
                    phase -= 1;
                    cycle = 1 + 0.012f * rnd();
                    shimmer = 1 + 0.08f * rnd();
                }
                // The buzz of the throat: a saw, its step taken out, then its top taken off.
                float saw = (float) (2 * phase - 1);
                if (phase < inc) {
                    double x = phase / inc;
                    saw -= (float) (x + x - x * x - 1);
                } else if (phase > 1 - inc) {
                    double x = (phase - 1) / inc;
                    saw -= (float) (x * x + x + x + 1);
                }
                soft += tilt * (saw - soft);
                float in = soft * shimmer * (1 - breath) + rnd() * breath * 5;
                float s = (b1.run(in) - b2.run(in) * 0.75f + b3.run(in) * 0.35f + soft * 0.05f) * amp;
                left[start + i] += s * gl;
                right[start + i] += s * gr;
            }
        }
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
        seed = 20261225 + 7919 * kind;
        final int n = (int) (1.75f * RATE);
        float[] left = new float[n], right = new float[n];
        if (kind == CHIME) {
            chime(left, right, n);
            claps(left, right, n, 30, 0.55f, 0.35f);
        } else if (kind == CROWD) {
            // More people, no two on the same note, more breath than tone: a roar with the word in it.
            float[] notes = new float[26];
            for (int v = 0; v < notes.length; v++) notes[v] = 100 * (float) Math.pow(3.4, rnd01());
            voices(left, right, n, notes, 1, 0.16f, 3.3f, 1.8f);
            claps(left, right, n, 46, 1.2f, 0.15f);
        } else {
            voices(left, right, n, NOTES, 0.3f, 0.11f, 1, 1);
            claps(left, right, n, 40, 0.9f, 0.15f);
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
