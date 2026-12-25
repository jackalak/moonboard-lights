package local.boardlights;

import java.util.ArrayList;
import java.util.List;

/**
 * The start screen's music: a small synthesizer that plays a Song (the tracks are in Songs.java)
 * as it goes. Drums, a bass, an arpeggio, a lead, chords and an echo. Nothing of Android is used
 * in here, so every track can be rendered and measured on the PC.
 */
final class Synth {
    static final int RATE = 44100;

    static final int[] MINOR = {0, 2, 3, 5, 7, 8, 10}, DORIAN = {0, 2, 3, 5, 7, 9, 10}, PHRYGIAN = {0, 1, 3, 5, 7, 8, 10},
            HARMONIC = {0, 2, 3, 5, 7, 8, 11}, MIXO = {0, 2, 4, 5, 7, 9, 10}, MAJOR = {0, 2, 4, 5, 7, 9, 11},
            HIJAZ = {0, 1, 4, 5, 7, 8, 10};

    /** The wave a voice starts from. */
    static final int SAW = 0, SQUARE = 1, SUPER = 2, SUB = 3, REESE = 4, FM = 5, SOFT = 6;
    /** The fourth drum. */
    static final int RIM = 0, TOM = 1, CONGA = 2, BELL = 3, SHAKER = 4;

    private Synth() {
    }

    // ------------------------------------------------------------------ what a track is made of

    /** How one voice sounds. */
    static final class Tone {
        int wave, octave;           // octaves above the track's lowest tonic
        float cut, env, res;        // filter: Hz at rest, Hz its envelope adds, resonance 0..1
        float fall;                 // seconds the filter envelope takes to fall
        float decay;                // seconds a held note takes to die away; 0: it holds
        float gate;                 // how much of a step a note lasts
        float glide;                // seconds to slide to a note that follows straight on; 0: none
        float detune = 0.006f;
        float gain = 1;
        float echo;                 // how much of it goes to the echo
        float vibrato;              // depth, as a part of the pitch

        Tone glide(float seconds) {
            glide = seconds;
            return this;
        }

        Tone echo(float amount) {
            echo = amount;
            return this;
        }

        Tone gain(float g) {
            gain = g;
            return this;
        }

        Tone detune(float d) {
            detune = d;
            return this;
        }

        Tone vibrato(float depth) {
            vibrato = depth;
            return this;
        }
    }

    static Tone tone(int wave, int octave, float cut, float env, float res, float fall, float decay, float gate) {
        Tone t = new Tone();
        t.wave = wave;
        t.octave = octave;
        t.cut = cut;
        t.env = env;
        t.res = res;
        t.fall = fall;
        t.decay = decay;
        t.gate = gate;
        return t;
    }

    /** One stretch of a track: how many bars, which parts play, and what happens over it. */
    static final class Sec {
        int bars, on, alt;
        boolean build, crash, open, gap;
    }

    private static final String PARTS = "kchrbalps";

    /**
     * A track. Patterns are bars of 16 steps, bars joined by "|", in up to two variants.
     * Drums: x a hit, - a soft one, o (hats) an open one, . nothing.
     * Notes: 0-9 scale steps up from the bar's chord (bass, arpeggio) or from the tonic (lead),
     * a-g steps down, - holds the note, . nothing.
     */
    static final class Song {
        final String name;
        final int bpm, tonic;
        final int[] scale, chords;
        String[][] kick, clap, hat, perc, bass, arp, lead, stab;
        String accent, fill = "..........x..x.x";
        Tone bassTone, arpTone, leadTone;
        int percKind = RIM;
        boolean snare;
        float kickHz = 48, kickLen = 0.21f, kickDrive = 2.0f;
        float swing, duck = 0.6f;
        int echoSteps = 3;
        float echoMix = 0.32f, echoBack = 0.42f;
        float padGain = 1, padCut = 1500, stabCut = 2400, stabLen = 0.16f;
        final List<Sec> plan = new ArrayList<>();

        /** @param chords the chord of each bar: 1 the tonic's, 6 the sixth degree's ... */
        Song(String name, int bpm, int tonic, int[] scale, String chords) {
            this.name = name;
            this.bpm = bpm;
            this.tonic = tonic;
            this.scale = scale;
            String[] c = chords.trim().split("\\s+");
            this.chords = new int[c.length];
            for (int i = 0; i < c.length; i++) this.chords[i] = Integer.parseInt(c[i]) - 1;
        }

        private static String[][] bars(String... v) {
            String[][] out = new String[2][];
            for (int i = 0; i < 2; i++) {
                out[i] = (v.length > i ? v[i] : v[0]).split("\\|");
                for (String b : out[i]) {
                    if (b.length() != 16) throw new IllegalArgumentException("\"" + b + "\" is " + b.length() + " steps, not 16");
                }
            }
            return out;
        }

        Song kick(String... v) {
            kick = bars(v);
            return this;
        }

        Song kickSound(float hz, float seconds, float drive) {
            kickHz = hz;
            kickLen = seconds;
            kickDrive = drive;
            return this;
        }

        Song clap(String... v) {
            clap = bars(v);
            return this;
        }

        Song snare(String... v) {
            snare = true;
            clap = bars(v);
            return this;
        }

        Song hat(String... v) {
            hat = bars(v);
            return this;
        }

        Song perc(int kind, String... v) {
            percKind = kind;
            perc = bars(v);
            return this;
        }

        Song bass(Tone t, String... v) {
            bassTone = t;
            bass = bars(v);
            return this;
        }

        /** The bass notes that are hit harder: x on their steps. */
        Song accent(String steps) {
            accent = steps;
            return this;
        }

        Song arp(Tone t, String... v) {
            arpTone = t;
            arp = bars(v);
            return this;
        }

        Song lead(Tone t, String... v) {
            leadTone = t;
            lead = bars(v);
            return this;
        }

        Song pad(float gain, float cut) {
            padGain = gain;
            padCut = cut;
            return this;
        }

        /** Short chords on the steps marked x. */
        Song stab(float cut, float seconds, String... v) {
            stabCut = cut;
            stabLen = seconds;
            stab = bars(v);
            return this;
        }

        Song fill(String steps) {
            fill = steps;
            return this;
        }

        Song feel(float swing, float duck) {
            this.swing = swing;
            this.duck = duck;
            return this;
        }

        Song echo(int steps, float mix, float back) {
            echoSteps = steps;
            echoMix = mix;
            echoBack = back;
            return this;
        }

        /**
         * The order of things: "8:kh 16:khcb! ...", bars and the parts that play. k kick, c clap,
         * h hats, r the fourth drum, b bass, a arpeggio, l lead, p held chords, s short chords; a
         * capital plays the part's second variant. ^ builds up (a rising noise and a drum roll),
         * ! starts with a crash, &lt; opens the filters over the stretch, _ leaves the kick and
         * the bass out of its last bar.
         */
        Song plan(String text) {
            for (String part : text.trim().split("\\s+")) {
                int colon = part.indexOf(':');
                Sec c = new Sec();
                c.bars = Integer.parseInt(part.substring(0, colon));
                for (char x : part.substring(colon + 1).toCharArray()) {
                    int i = PARTS.indexOf(Character.toLowerCase(x));
                    if (i >= 0) {
                        c.on |= 1 << i;
                        if (Character.isUpperCase(x)) c.alt |= 1 << i;
                    } else if (x == '^') c.build = true;
                    else if (x == '!') c.crash = true;
                    else if (x == '<') c.open = true;
                    else if (x == '_') c.gap = true;
                    else throw new IllegalArgumentException("'" + x + "' in the plan of " + name);
                }
                plan.add(c);
            }
            return this;
        }

        int bars() {
            int n = 0;
            for (Sec c : plan) n += c.bars;
            return n;
        }

        /** Seconds, with the bar the last sounds ring out in. */
        float seconds() {
            return (bars() + 1) * 240f / bpm;
        }
    }

    // ------------------------------------------------------------------ the voices

    private static final float[] SIN = new float[4098];

    static {
        for (int i = 0; i < SIN.length; i++) SIN[i] = (float) Math.sin(2 * Math.PI * i / 4096);
    }

    /** @param turn 0..1 */
    private static float sin(double turn) {
        float x = (float) turn * 4096;
        int i = (int) x;
        return SIN[i] + (SIN[i + 1] - SIN[i]) * (x - i);
    }

    /** Takes the step out of a saw, so it doesn't whistle. */
    private static float blep(double t, double dt) {
        if (t < dt) {
            t /= dt;
            return (float) (t + t - t * t - 1);
        }
        if (t > 1 - dt) {
            t = (t - 1) / dt;
            return (float) (t * t + t + t + 1);
        }
        return 0;
    }

    private static float saw(double p, double dt) {
        return (float) (2 * p - 1) - blep(p, dt);
    }

    private static float soft(float x) {
        if (x > 3) x = 3;
        else if (x < -3) x = -3;
        float x2 = x * x;
        return x * (27 + x2) / (27 + 9 * x2);
    }

    private static float mul(float seconds) {
        return (float) Math.exp(-1.0 / (seconds * RATE));
    }

    private static final class Noise {
        private int seed;

        Noise(int seed) {
            this.seed = seed | 1;
        }

        float next() {
            seed ^= seed << 13;
            seed ^= seed >>> 17;
            seed ^= seed << 5;
            return seed * (1f / 2147483648f);
        }
    }

    private static final class Kick {
        float hz = 48, drive = 2.0f, aMul = mul(0.21f);
        private final float p1Mul = mul(0.007f), p2Mul = mul(0.05f), cMul = mul(0.003f);
        private double phase;
        private float p1, p2, amp, click, vel;
        private boolean on;
        private final Noise noise = new Noise(7);

        void hit(float v) {
            on = true;
            phase = 0;
            p1 = p2 = 1;
            amp = 1;
            click = 1;
            vel = v;
        }

        void add(float[] out, int n) {
            if (!on) return;
            for (int i = 0; i < n; i++) {
                phase += hz * (1 + 5 * p1 + 1.1f * p2) / RATE;
                if (phase >= 1) phase -= 1;
                float s = soft(sin(phase) * amp * drive) + noise.next() * click * 0.45f;
                out[i] += s * vel;
                p1 *= p1Mul;
                p2 *= p2Mul;
                amp *= aMul;
                click *= cMul;
            }
            if (amp < 0.0008f) on = false;
        }
    }

    /** A clap (three quick bursts of noise and a tail) or a snare (noise and a short tone). */
    private static final class Clap {
        boolean snare;
        private final Noise noise = new Noise(99);
        private int age = -1;
        private float env, vel, tone, ic1, ic2, hp;
        private double phase;
        private static final float BURST = mul(0.0035f), TAIL = mul(0.085f), SNARE = mul(0.07f), TONE = mul(0.05f);
        private static final int GAP = RATE / 95;

        void hit(float v) {
            age = 0;
            env = 1;
            vel = v;
            tone = 1;
            phase = 0;
        }

        void add(float[] out, int n) {
            if (age < 0) return;
            // A band of noise around 1.3 kHz.
            final float g = 0.0929f, k = 0.7f, a1 = 1 / (1 + g * (g + k)), a2 = g * a1, a3 = g * a2;
            for (int i = 0; i < n; i++, age++) {
                float x = noise.next();
                float s;
                if (snare) {
                    hp += 0.35f * (x - hp);
                    phase += (175 + 90 * tone) / RATE;
                    if (phase >= 1) phase -= 1;
                    s = (x - hp) * env * 0.9f + sin(phase) * tone * 0.7f;
                    env *= SNARE;
                    tone *= TONE;
                } else {
                    float v3 = x - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
                    ic1 = 2 * v1 - ic1;
                    ic2 = 2 * v2 - ic2;
                    s = v1 * env * 1.6f;
                    if (age < 3 * GAP) {
                        env *= BURST;
                        if (age % GAP == GAP - 1) env = 1;
                    } else {
                        env *= TAIL;
                    }
                }
                out[i] += s * vel;
            }
            if (age > 3 * GAP && env < 0.001f) age = -1;
        }
    }

    private static final class Hat {
        private final Noise noise = new Noise(4242);
        private float env, vel, mul = 1, lp1, lp2;
        private static final float SHUT = mul(0.022f), OPEN = mul(0.16f);

        void hit(float v, boolean open) {
            env = 1;
            vel = v;
            mul = open ? OPEN : SHUT;
        }

        void add(float[] out, int n) {
            if (env < 0.001f) return;
            for (int i = 0; i < n; i++) {
                float x = noise.next();
                lp1 += 0.62f * (x - lp1);
                x -= lp1;
                lp2 += 0.62f * (x - lp2);
                out[i] += (x - lp2) * env * vel;
                env *= mul;
            }
        }
    }

    /** The fourth drum: a rim click, a tom, a conga, a bell or a shaker. */
    private static final class Perc {
        int kind;
        private final Noise noise = new Noise(31337);
        private double p1, p2;
        private float env, vel, drop, lp;
        private int age;

        void hit(float v) {
            env = 1;
            vel = v;
            drop = 1;
            age = 0;
            p1 = p2 = 0;
        }

        void add(float[] out, int n) {
            if (env < 0.001f) return;
            float eMul, dMul = mul(0.03f);
            switch (kind) {
                case TOM: eMul = mul(0.13f); break;
                case CONGA: eMul = mul(0.07f); break;
                case BELL: eMul = mul(0.09f); break;
                case SHAKER: eMul = mul(0.03f); break;
                default: eMul = mul(0.012f);
            }
            for (int i = 0; i < n; i++, age++) {
                float s;
                switch (kind) {
                    case TOM:
                        p1 += (95 + 70 * drop) / RATE;
                        if (p1 >= 1) p1 -= 1;
                        s = sin(p1) * 1.2f;
                        break;
                    case CONGA:
                        p1 += (255 + 110 * drop) / RATE;
                        if (p1 >= 1) p1 -= 1;
                        s = sin(p1);
                        break;
                    case BELL:
                        p1 += 545.0 / RATE;
                        p2 += 815.0 / RATE;
                        if (p1 >= 1) p1 -= 1;
                        if (p2 >= 1) p2 -= 1;
                        s = ((p1 < 0.5 ? 0.5f : -0.5f) + (p2 < 0.5 ? 0.5f : -0.5f)) * 0.9f;
                        lp += 0.4f * (s - lp);
                        s = lp;
                        break;
                    case SHAKER: {
                        float x = noise.next();
                        lp += 0.5f * (x - lp);
                        // It swells in: a shake, not a tick.
                        s = (x - lp) * Math.min(1, age / 260f) * 1.8f;
                        break;
                    }
                    default:
                        p1 += 1720.0 / RATE;
                        p2 += 890.0 / RATE;
                        if (p1 >= 1) p1 -= 1;
                        if (p2 >= 1) p2 -= 1;
                        s = sin(p1) * 0.6f + sin(p2) * 0.5f;
                }
                out[i] += s * env * vel;
                env *= eMul;
                drop *= dMul;
            }
        }
    }

    /** One note at a time through a filter: the bass, the arpeggio and the lead. */
    private static final class Mono {
        Tone t;
        private double p0, p1, p2, pm, lfo;
        private float hz, to, fenv, level, amp, accent = 1, ic1, ic2;
        private int gate, age;
        private boolean on;

        void note(float f, int gateSamples, boolean slide, float acc) {
            to = f;
            if (!(slide && on && gate > 0 && t.glide > 0)) {
                hz = f;
                fenv = 1;
                level = 1;
                age = 0;
            } else {
                fenv = Math.max(fenv, 0.5f);
            }
            accent = acc;
            gate = gateSamples;
            on = true;
        }

        boolean sounding() {
            return on && gate > 0;
        }

        /** @param sweep how far the filter is open, 0..1 and a little over */
        void add(float[] out, float[] send, int n, float[] duck, float sweep, float gain) {
            if (!on || t == null) return;
            final float fMul = (float) Math.exp(-16.0 / (t.fall * RATE));
            final float dMul = t.decay > 0 ? mul(t.decay) : 1;
            final float gl = t.glide > 0 ? 1 - (float) Math.exp(-16.0 / (t.glide * RATE)) : 1;
            final float k = Math.max(0.12f, 2 - 1.94f * t.res);
            final int wave = t.wave;
            final float g0 = gain * t.gain, echo = t.echo;
            float a1 = 0, a2 = 0, a3 = 0;
            double inc = hz / RATE, inc1 = inc, inc2 = inc;
            for (int i = 0; i < n; i++) {
                if ((i & 15) == 0) {
                    float c = t.cut * sweep + t.env * fenv * accent * (0.4f + 0.6f * sweep);
                    if (c > 11000) c = 11000;
                    else if (c < 50) c = 50;
                    float w = (float) Math.PI * c / RATE, w2 = w * w;
                    float g = w * (1 + w2 * (1f / 3 + w2 * 2f / 15));
                    a1 = 1 / (1 + g * (g + k));
                    a2 = g * a1;
                    a3 = g * a2;
                    fenv *= fMul;
                    hz += (to - hz) * gl;
                    float f = hz;
                    if (t.vibrato > 0 && age > RATE / 6) {
                        lfo += 16 * 5.5 / RATE;
                        if (lfo >= 1) lfo -= 1;
                        f *= 1 + t.vibrato * sin(lfo);
                    }
                    inc = f / RATE;
                    inc1 = inc * (1 + t.detune);
                    inc2 = inc * (1 - t.detune);
                }
                float s;
                p0 += inc;
                if (p0 >= 1) p0 -= 1;
                switch (wave) {
                    case SQUARE: {
                        double q = p0 + 0.5;
                        if (q >= 1) q -= 1;
                        s = (saw(p0, inc) - saw(q, inc)) * 0.5f;
                        break;
                    }
                    case SUPER:
                        p1 += inc1;
                        if (p1 >= 1) p1 -= 1;
                        p2 += inc2;
                        if (p2 >= 1) p2 -= 1;
                        s = (saw(p0, inc) + saw(p1, inc1) + saw(p2, inc2)) * 0.45f;
                        break;
                    case SUB:
                        s = saw(p0, inc) * 0.5f + sin(p0) * 0.7f;
                        break;
                    case REESE:
                        p1 += inc1;
                        if (p1 >= 1) p1 -= 1;
                        p2 += inc2;
                        if (p2 >= 1) p2 -= 1;
                        s = (saw(p1, inc1) + saw(p2, inc2)) * 0.55f;
                        break;
                    case FM: {
                        pm += inc * 3.5;
                        if (pm >= 1) pm -= 1;
                        double q = p0 + 0.28 * fenv * accent * sin(pm) + 1;
                        q -= (int) q;
                        s = sin(q) * 0.9f;
                        break;
                    }
                    case SOFT:
                        pm += inc * 3;
                        if (pm >= 1) pm -= 1;
                        s = sin(p0) * 0.5f + sin(pm) * 0.08f;
                        break;
                    default:
                        s = saw(p0, inc) * 0.8f;
                }
                float v3 = s - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
                ic1 = 2 * v1 - ic1;
                ic2 = 2 * v2 - ic2;
                if (gate > 0) {
                    gate--;
                    amp += (level - amp) * 0.012f;
                    level *= dMul;
                } else {
                    amp *= 0.9982f;
                }
                age++;
                float o = v2 * amp * g0 * (0.75f + 0.25f * accent) * duck[i];
                out[i] += o;
                send[i] += o * echo;
            }
            if (gate == 0 && amp < 0.0005f) {
                on = false;
                ic1 = ic2 = 0;
            }
        }
    }

    /** Three notes at once, each two saws a little apart: held (a pad) or short (a stab). */
    private static final class Chord {
        private final double[] ph = new double[6];
        private final float[] hz = new float[3];
        private float amp, target, fenv, l1, l2, r1, r2;
        private float aMul = 1;
        private boolean on;
        private double lfo;

        void tones(float a, float b, float c) {
            hz[0] = a;
            hz[1] = b;
            hz[2] = c;
        }

        void hold(boolean held) {
            target = held ? 1 : 0;
            aMul = 1;
            if (held) on = true;
        }

        void hit(float seconds) {
            target = 0;
            amp = 1;
            fenv = 1;
            aMul = mul(seconds);
            on = true;
        }

        void add(float[] left, float[] right, float[] send, int n, float[] duck, float cut, float sweep, float gain, float echo) {
            if (!on) return;
            final boolean held = target > 0 || aMul == 1;
            final float fMul = mul(0.09f);
            float a = 0;
            for (int i = 0; i < n; i++) {
                if ((i & 31) == 0) {
                    lfo += 32 * 0.13 / RATE;
                    if (lfo >= 1) lfo -= 1;
                    float c = held ? cut * sweep * (0.8f + 0.2f * sin(lfo)) : cut * sweep * (0.35f + 0.65f * fenv);
                    a = 1 - (float) Math.exp(-2 * Math.PI * Math.min(c, 9000) / RATE);
                }
                float l = 0, r = 0;
                for (int v = 0; v < 3; v++) {
                    double inc = hz[v] / RATE, i1 = inc * 1.004, i2 = inc * 0.996;
                    double p = ph[2 * v] + i1;
                    if (p >= 1) p -= 1;
                    ph[2 * v] = p;
                    l += saw(p, i1);
                    p = ph[2 * v + 1] + i2;
                    if (p >= 1) p -= 1;
                    ph[2 * v + 1] = p;
                    r += saw(p, i2);
                }
                l1 += a * (l - l1);
                l2 += a * (l1 - l2);
                r1 += a * (r - r1);
                r2 += a * (r1 - r2);
                if (held) amp += (target - amp) * (target > amp ? 0.0004f : 0.00012f);
                else {
                    amp *= aMul;
                    fenv *= fMul;
                }
                float g = amp * gain * duck[i] * 0.2f;
                float ol = (l2 * 0.8f + r2 * 0.2f) * g, or = (r2 * 0.8f + l2 * 0.2f) * g;
                left[i] += ol;
                right[i] += or;
                send[i] += (ol + or) * 0.5f * echo;
            }
            if (amp < 0.0004f && target == 0) on = false;
        }
    }

    // ------------------------------------------------------------------ playing a track

    /** Plays one track from its start: ask it for sound until it says it is over. */
    static final class Player {
        final Song s;
        private final double stepLen;
        private double clock;               // where the next step starts, in samples
        private long done;                  // samples made
        private int sec, bar, step = -1, left;
        private boolean over;
        private int tail;
        private final float[] bufL, bufR, mono, send, duck;
        private final Kick kick = new Kick();
        private final Clap clap = new Clap(), roll = new Clap();
        private final Hat hat = new Hat();
        private final Perc perc = new Perc();
        private final Mono bass = new Mono(), arp = new Mono(), lead = new Mono();
        private final Chord chord = new Chord();
        private final Noise noise = new Noise(2026);
        private final float[] echoL, echoR;
        private int echoAt;
        private float echoLp;
        private float duckEnv;
        private final float duckMul;
        private float sweep = 1, riser, riserTo, crash, rc1, rc2, crashLp;
        private boolean stabs;
        private int solo = -1;
        private final long total;

        Player(Song song) {
            s = song;
            stepLen = RATE * 60.0 / s.bpm / 4;
            int max = (int) (stepLen * 1.4) + 8;
            bufL = new float[max];
            bufR = new float[max];
            mono = new float[max];
            send = new float[max];
            duck = new float[max];
            int echo = (int) Math.round(stepLen * s.echoSteps);
            echoL = new float[echo];
            echoR = new float[echo];
            kick.hz = s.kickHz;
            kick.aMul = mul(s.kickLen);
            kick.drive = s.kickDrive;
            clap.snare = s.snare;
            roll.snare = true;
            perc.kind = s.percKind;
            bass.t = s.bassTone;
            arp.t = s.arpTone;
            lead.t = s.leadTone;
            duckMul = mul(0.1f * 128f / s.bpm);
            total = (long) (s.bars() * 16 * stepLen);
            tail = (int) (16 * stepLen);
        }

        /** For measuring on the PC: only this part sounds (a letter of the plan, or 'f' for the effects). */
        void solo(char part) {
            solo = part == 'f' ? 100 : PARTS.indexOf(part);
        }

        private boolean plays(Sec c, char part) {
            int i = PARTS.indexOf(part);
            return (c.on & 1 << i) != 0 && (solo < 0 || solo == i);
        }

        private static char at(String[][] pat, Sec c, char part, int bar, int step) {
            String[] v = pat[(c.alt & 1 << PARTS.indexOf(part)) != 0 ? 1 : 0];
            int i = bar * 16 + step;
            return v[i / 16 % v.length].charAt(i % 16);
        }

        private int semis(int steps) {
            return 12 * Math.floorDiv(steps, 7) + s.scale[Math.floorMod(steps, 7)];
        }

        private static float hz(int midi) {
            return (float) (440 * Math.pow(2, (midi - 69) / 12.0));
        }

        private void play(Mono v, String[][] pat, Tone t, Sec c, char part, int chordStep, boolean onChord) {
            if (pat == null || t == null || !plays(c, part)) return;
            char x = at(pat, c, part, bar, step);
            if (x == '.' || x == '-') return;
            int off = x <= '9' ? x - '0' : -(x - 'a' + 1);
            int midi = s.tonic + 12 * t.octave + semis((onChord ? chordStep : 0) + off);
            if (part == 'b') {
                // The bass: the chord's root between 55 and 110 Hz whatever the key. Lower is
                // lost on a small speaker, and it takes the room of everything else.
                int root = s.tonic + semis(chordStep);
                while (root < 33) root += 12;
                while (root >= 45) root -= 12;
                midi = root + semis(chordStep + off) - semis(chordStep);
            } else if (onChord && semis(chordStep) > 6) {
                // A chord high above the tonic is played from below it instead.
                midi -= 12;
            }
            int holds = 0;
            while (holds < 32 && at(pat, c, part, bar, step + holds + 1) == '-') holds++;
            boolean hard = part == 'b' && s.accent != null && s.accent.charAt(step) == 'x';
            v.note(hz(midi), (int) ((holds + t.gate) * stepLen), v.sounding(), hard ? 1.45f : 1);
        }

        private void trigger() {
            Sec c = s.plan.get(sec);
            int chordStep = s.chords[bar % s.chords.length];
            float through = (bar * 16 + step) / (c.bars * 16f);
            boolean lastBar = bar == c.bars - 1, gap = c.gap && lastBar;
            sweep = c.open || c.build ? 0.28f + 0.72f * through : 1;
            if (solo < 0 || solo == 100) {
                riserTo = c.build ? through * through : 0;
                if (c.crash && bar == 0 && step == 0) crash = 1;
                if (c.build) {
                    int fromEnd = c.bars - 1 - bar;
                    if (fromEnd == 0) roll.hit(0.3f + 0.6f * step / 16f);
                    else if (fromEnd == 1 && step % 2 == 0) roll.hit(0.22f + 0.2f * step / 16f);
                    else if (fromEnd < 4 && step % 4 == 0) roll.hit(0.2f);
                }
            }
            if (s.kick != null && plays(c, 'k') && !gap) {
                char x = at(s.kick, c, 'k', bar, step);
                if (x == 'x') {
                    kick.hit(1);
                    duckEnv = 1;
                } else if (x == '-') {
                    kick.hit(0.6f);
                    duckEnv = 0.6f;
                }
            }
            if (s.clap != null && plays(c, 'c')) {
                char x = at(s.clap, c, 'c', bar, step);
                if (x == 'x') clap.hit(1);
                else if (x == '-') clap.hit(0.45f);
                else if (!c.build && bar % 8 == 7 && s.fill.charAt(step) == 'x') clap.hit(0.6f);
            }
            if (s.hat != null && plays(c, 'h')) {
                char x = at(s.hat, c, 'h', bar, step);
                float human = 0.9f + 0.1f * noise.next();
                if (x == 'x') hat.hit(human, false);
                else if (x == '-') hat.hit(0.42f * human, false);
                else if (x == 'o') hat.hit(0.85f, true);
            }
            if (s.perc != null && plays(c, 'r')) {
                char x = at(s.perc, c, 'r', bar, step);
                if (x == 'x') perc.hit(1);
                else if (x == '-') perc.hit(0.45f);
            }
            if (!gap) play(bass, s.bass, s.bassTone, c, 'b', chordStep, true);
            play(arp, s.arp, s.arpTone, c, 'a', chordStep, true);
            play(lead, s.lead, s.leadTone, c, 'l', 0, false);
            // The chord of the bar, its notes kept within one octave so they move little.
            boolean pad = plays(c, 'p'), stab = s.stab != null && plays(c, 's');
            if (pad || stab) {
                int base = s.tonic + 24;
                float[] f = new float[3];
                for (int i = 0; i < 3; i++) f[i] = hz(base + Math.floorMod(semis(chordStep + 2 * i), 12));
                if (pad) {
                    if (step == 0) chord.tones(f[0], f[1], f[2]);
                    chord.hold(true);
                    stabs = false;
                } else if (at(s.stab, c, 's', bar, step) == 'x') {
                    chord.tones(f[0], f[1], f[2]);
                    chord.hit(s.stabLen);
                    stabs = true;
                }
            } else if (!stabs) {
                chord.hold(false);
            }
        }

        private void next() {
            if (++step == 16) {
                step = 0;
                if (++bar == s.plan.get(sec).bars) {
                    bar = 0;
                    if (++sec == s.plan.size()) {
                        over = true;
                        chord.hold(false);
                        riserTo = 0;
                        return;
                    }
                }
            }
            trigger();
        }

        /**
         * The next frames, left and right in turn.
         * @return false once the track is over; what is left of out is then silence
         */
        boolean render(short[] out, int frames) {
            int made = 0;
            while (made < frames) {
                if (left == 0) {
                    if (!over) next();
                    if (over) {
                        if (tail <= 0) {
                            for (int i = made * 2; i < frames * 2; i++) out[i] = 0;
                            return false;
                        }
                        left = Math.min(tail, bufL.length);
                        tail -= left;
                    } else {
                        // Every other step comes late: the swing.
                        clock += stepLen * (step % 2 == 0 ? 1 + s.swing : 1 - s.swing);
                        left = (int) (Math.round(clock) - done);
                    }
                }
                int n = Math.min(left, frames - made);
                mix(n);
                // The last two bars fade, and the ring-out after them.
                for (int i = 0; i < n; i++, done++) {
                    float fade = 1;
                    long toEnd = total - done;
                    if (toEnd < 32 * stepLen) fade = Math.max(0, (float) (toEnd / (32 * stepLen)) * 0.75f + 0.25f);
                    if (toEnd < 0) fade = Math.max(0, 0.25f * (1 + (float) (toEnd / (16 * stepLen))));
                    out[2 * (made + i)] = (short) (soft(bufL[i] * fade * 1.4f) * 30000);
                    out[2 * (made + i) + 1] = (short) (soft(bufR[i] * fade * 1.4f) * 30000);
                }
                made += n;
                left -= n;
            }
            return true;
        }

        private void mix(int n) {
            for (int i = 0; i < n; i++) {
                bufL[i] = bufR[i] = mono[i] = send[i] = 0;
                duck[i] = 1 - s.duck * duckEnv;
                duckEnv *= duckMul;
            }
            // In the middle: kick, bass, clap.
            kick.add(mono, n);
            for (int i = 0; i < n; i++) mono[i] *= 0.5f;
            float[] tmp = send;                 // not used yet: borrowed, then cleared
            clap.add(tmp, n);
            roll.add(tmp, n);
            for (int i = 0; i < n; i++) {
                mono[i] += tmp[i] * 0.5f;
                tmp[i] = 0;
            }
            bass.add(mono, tmp, n, duck, sweep, 0.42f);
            for (int i = 0; i < n; i++) {
                bufL[i] = bufR[i] = mono[i];
                mono[i] = 0;
                tmp[i] = 0;
            }
            // Hats a little to the right, the fourth drum a little to the left.
            hat.add(mono, n);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * 0.38f;
                bufR[i] += mono[i] * 0.55f;
                mono[i] = 0;
            }
            perc.add(mono, n);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * 0.34f;
                bufR[i] += mono[i] * 0.22f;
                mono[i] = 0;
            }
            arp.add(mono, send, n, duck, sweep, 0.55f);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * 0.8f;
                bufR[i] += mono[i] * 1.0f;
                mono[i] = 0;
            }
            lead.add(mono, send, n, duck, sweep, 0.55f);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i];
                bufR[i] += mono[i] * 0.85f;
                mono[i] = 0;
            }
            chord.add(bufL, bufR, send, n, duck, stabs ? s.stabCut : s.padCut, sweep, stabs ? 1.5f : s.padGain, stabs ? 0.5f : 0.15f);
            // The rising noise of a build-up and the crash after it.
            if (riser > 0.0005f || riserTo > 0 || crash > 0.0005f) {
                final float cMul = mul(0.55f);
                float c = 500 + 7000 * riser;
                float w = (float) Math.PI * c / RATE, g = w * (1 + w * w / 3), k = 0.5f;
                float a1 = 1 / (1 + g * (g + k)), a2 = g * a1, a3 = g * a2;
                for (int i = 0; i < n; i++) {
                    riser += (riserTo - riser) * 0.0002f;
                    float x = noise.next();
                    float v3 = x - rc2, v1 = a1 * rc1 + a2 * v3, v2 = rc2 + a2 * rc1 + a3 * v3;
                    rc1 = 2 * v1 - rc1;
                    rc2 = 2 * v2 - rc2;
                    crashLp += 0.45f * (x - crashLp);
                    float y = v1 * riser * 0.2f + (x - crashLp) * crash * 0.22f;
                    bufL[i] += y;
                    bufR[i] += y;
                    crash *= cMul;
                }
            }
            // The echo goes from side to side.
            final int len = echoL.length;
            for (int i = 0; i < n; i++) {
                float l = echoL[echoAt], r = echoR[echoAt];
                echoLp += 0.45f * (send[i] + r * s.echoBack - echoLp);
                echoL[echoAt] = echoLp;
                echoR[echoAt] = l;
                if (++echoAt == len) echoAt = 0;
                bufL[i] += l * s.echoMix;
                bufR[i] += r * s.echoMix;
            }
        }
    }
}
