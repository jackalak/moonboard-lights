package local.boardlights;

/**
 * The cheer when a send is logged: a few voices shouting "hoo-RAY!", hands clapping and a
 * whistle, all made here (no recording). The voices are a buzz through three moving resonances,
 * which is how a mouth shapes a vowel: "oo", a short "r", then "ay". No Android in here.
 */
final class Cheer {
    static final int RATE = 44100;

    private Cheer() {
    }

    // The shout, as points in time (seconds): the three resonances of the mouth (Hz), how loud,
    // the pitch against the voice's own, and how much of it is breath.
    private static final float[] T = {0.00f, 0.05f, 0.20f, 0.27f, 0.36f, 0.50f, 0.85f, 1.15f};
    private static final float[] F1 = {320, 320, 330, 430, 560, 580, 400, 350};
    private static final float[] F2 = {800, 800, 820, 1150, 1850, 1950, 2200, 2250};
    private static final float[] F3 = {2300, 2300, 2300, 1600, 2500, 2650, 2900, 2950};
    private static final float[] AMP = {0, 0.55f, 0.6f, 0.45f, 0.95f, 1, 0.8f, 0};
    private static final float[] PITCH = {0.95f, 1, 1.05f, 1.1f, 1.4f, 1.55f, 1.45f, 1.2f};
    private static final float[] BREATH = {1, 0.3f, 0.08f, 0.08f, 0.08f, 0.06f, 0.06f, 0.1f};

    private static float at(float[] v, float t) {
        if (t <= T[0]) return v[0];
        for (int i = 1; i < T.length; i++) {
            if (t < T[i]) return v[i - 1] + (v[i] - v[i - 1]) * (t - T[i - 1]) / (T[i] - T[i - 1]);
        }
        return v[v.length - 1];
    }

    private static int seed = 20261224;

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

    /** The whole cheer: left and right in turn. */
    static synchronized short[] render() {
        seed = 20261224;
        final int n = (int) (1.75f * RATE);
        float[] left = new float[n], right = new float[n];

        // The voices: low to high, each a little early or late, each its own length.
        final float[] voices = {118, 135, 155, 185, 215, 250, 290};
        for (int v = 0; v < voices.length; v++) {
            float f0 = voices[v] * (1 + 0.03f * rnd());
            float mouth = 1 + 0.17f * v / (voices.length - 1);       // a smaller head rings higher
            int start = (int) (rnd01() * 0.07f * RATE);
            float slow = 0.92f + 0.16f * rnd01();
            float pan = -0.8f + 1.6f * v / (voices.length - 1);
            if (v % 2 == 1) pan = -pan * 0.7f;
            float gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            Band b1 = new Band(), b2 = new Band(), b3 = new Band();
            double phase = rnd01(), vib = rnd01();
            float drift = 0, amp = 0, breath = 0, hz = f0;
            for (int i = 0; start + i < n; i++) {
                float t = i / (float) RATE / slow;
                if (t > T[T.length - 1]) break;
                if ((i & 15) == 0) {
                    b1.tune(at(F1, t) * mouth, 90);
                    b2.tune(at(F2, t) * mouth, 120);
                    b3.tune(at(F3, t) * mouth, 170);
                    amp = at(AMP, t);
                    breath = at(BREATH, t);
                    drift += 0.02f * (rnd() - drift);
                    vib += 16 * 5.8 / RATE;
                    if (vib >= 1) vib -= 1;
                    // The pitch wavers more as the shout goes on.
                    hz = f0 * at(PITCH, t) * (1 + drift * 0.5f + 0.02f * Math.min(1, t) * (float) Math.sin(2 * Math.PI * vib));
                }
                double inc = hz / RATE;
                phase += inc;
                if (phase >= 1) phase -= 1;
                // The buzz of the throat: a saw, its step taken out.
                float saw = (float) (2 * phase - 1);
                if (phase < inc) {
                    double x = phase / inc;
                    saw -= (float) (x + x - x * x - 1);
                } else if (phase > 1 - inc) {
                    double x = (phase - 1) / inc;
                    saw -= (float) (x * x + x + x + 1);
                }
                float in = saw * (1 - breath) + rnd() * breath * 1.5f;
                float s = (b1.run(in) - b2.run(in) * 0.9f + b3.run(in) * 0.6f) * amp;
                left[start + i] += s * gl;
                right[start + i] += s * gr;
            }
        }

        // Hands clapping: many short bursts of noise, each at its own pitch and place.
        for (int c = 0; c < 46; c++) {
            float when = 0.12f + 1.4f * rnd01();
            float loud = (0.35f + 0.65f * rnd01()) * Math.min(1, when / 0.25f) * Math.max(0, 1 - (when - 0.5f) / 1.15f);
            Band band = new Band();
            band.tune(1000 + 1700 * rnd01(), 900);
            float pan = rnd(), gl = (float) Math.sqrt(0.5 * (1 - pan)), gr = (float) Math.sqrt(0.5 * (1 + pan));
            float env = 1, fall = (float) Math.exp(-1.0 / ((0.007f + 0.008f * rnd01()) * RATE));
            int at = (int) (when * RATE);
            for (int i = 0; i < RATE / 10 && at + i < n; i++) {
                float s = band.run(rnd()) * env * loud * 1.6f;
                left[at + i] += s * gl;
                right[at + i] += s * gr;
                env *= fall;
            }
        }

        // One whistle through the fingers, up and a little back.
        double wp = 0;
        for (int i = (int) (0.28f * RATE); i < (int) (0.8f * RATE); i++) {
            float t = (i / (float) RATE - 0.28f) / 0.52f;
            float hz = t < 0.6f ? 1500 + 1100 * (t / 0.6f) : 2600 - 500 * ((t - 0.6f) / 0.4f);
            hz *= 1 + 0.012f * (float) Math.sin(2 * Math.PI * 7 * t);
            wp += hz / RATE;
            float env = (float) Math.sin(Math.PI * t);
            float s = (float) Math.sin(2 * Math.PI * wp) * env * env * 0.05f;
            left[i] += s * 0.6f;
            right[i] += s;
        }

        // As loud as it goes without clipping, the very end faded.
        float peak = 0.001f;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.max(Math.abs(left[i]), Math.abs(right[i])));
        float gain = 0.88f / peak;
        short[] out = new short[2 * n];
        int fade = RATE / 20;
        for (int i = 0; i < n; i++) {
            float f = i > n - fade ? (n - i) / (float) fade : 1;
            out[2 * i] = (short) (left[i] * gain * f * 32767);
            out[2 * i + 1] = (short) (right[i] * gain * f * 32767);
        }
        return out;
    }
}
