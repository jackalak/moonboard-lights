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
            HIJAZ = {0, 1, 4, 5, 7, 8, 10}, LYDIAN = {0, 2, 4, 6, 7, 9, 11};

    /** The wave a voice starts from. */
    static final int SAW = 0, SQUARE = 1, SUPER = 2, SUB = 3, REESE = 4, FM = 5, SOFT = 6, PULSE = 7, TRI = 8, SINE = 9,
            COWBELL = 10, EPIANO = 11, NOISE = 12;
    /** The fourth drum. */
    static final int RIM = 0, TOM = 1, CONGA = 2, BELL = 3, SHAKER = 4, METAL = 5, SNAP = 6, BLIP = 7;
    /** What the held and the short chords are made of. */
    static final int SAWS = 0, KEYS = 1, ORGAN = 2, PULSES = 3;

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
        float duty = 0.25f;         // PULSE: the part of a turn the wave is up
        double ratio = 3.5, index = 0.28;   // FM: the second wave's pitch against the first, and how far it bends it
        float drive;                // 0: clean; more: pushed that hard into a soft limit
        float attack;               // seconds a note takes to come in; 0: at once
        float release;              // seconds a note rings on after its time; 0: it stops
        float room;                 // how much of it goes to the reverb
        int chip;                   // more than 0: the note runs through its chord, this many notes a step

        Tone duty(float part) {
            duty = part;
            return this;
        }

        Tone fm(double ratio, double index) {
            this.ratio = ratio;
            this.index = index;
            return this;
        }

        Tone drive(float d) {
            drive = d;
            return this;
        }

        Tone attack(float seconds) {
            attack = seconds;
            return this;
        }

        Tone release(float seconds) {
            release = seconds;
            return this;
        }

        Tone room(float amount) {
            room = amount;
            return this;
        }

        Tone chip(int notes) {
            chip = notes;
            return this;
        }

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

    private static final String PARTS = "kchrbalpsg";

    /**
     * A track. Patterns are bars of 16 steps, bars joined by "|", in up to two variants.
     * Drums: x a hit, - a soft one, o (hats) an open one, . nothing; in the hats and the clap
     * or snare 2 to 6 is that many quick hits in the one step.
     * Notes: 0-9 scale steps up from the bar's chord (bass, arpeggio) or from the tonic (lead),
     * a-g steps down, - holds the note, . nothing.
     */
    static final class Song {
        final String name;
        final int bpm, tonic;
        final int[] scale, chords;
        String[][] kick, clap, hat, perc, bass, arp, lead, stab, stutter;
        String accent, fill = "..........x..x.x";
        Tone bassTone, arpTone, leadTone;
        int percKind = RIM;
        boolean snare;
        float kickHz = 48, kickLen = 0.21f, kickDrive = 2.0f;
        float swing, duck = 0.6f;
        int echoSteps = 3;
        float echoMix = 0.32f, echoBack = 0.42f;
        float padGain = 1, padCut = 1500, stabCut = 2400, stabLen = 0.16f;
        // What the albums added. As set here, a track sounds as it did without them.
        float kickClick = 0.45f, snareHz = 175, snareLen = 0.07f;
        float kickGain = 1, clapGain = 1, hatGain = 1, percGain = 1, bassGain = 1, gain = 1, stabGain = 1.5f;
        int chordWave = SAWS, chordOctave;
        boolean seventh;
        float padSpeed = 1;
        float room, roomSeconds = 1.6f, roomDamp = 0.4f, roomSize = 1, drumRoom, padRoom;
        float echoTone = 0.45f;
        float wow, crackle, lowpass;
        int hold = 1;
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

        /** The kick's click, and the snare's pitch and length. */
        Song kit(float click, float snareHz, float snareSeconds) {
            kickClick = click;
            this.snareHz = snareHz;
            snareLen = snareSeconds;
            return this;
        }

        Song levels(float kick, float clap, float hat, float perc, float bass) {
            kickGain = kick;
            clapGain = clap;
            hatGain = hat;
            percGain = perc;
            bassGain = bass;
            return this;
        }

        /** What the chords are made of, whether they have a fourth note, how many octaves up, and how slowly held ones come and go (1: as ever). */
        Song chords(int wave, boolean seventh, int octave, float speed) {
            chordWave = wave;
            this.seventh = seventh;
            chordOctave = octave;
            padSpeed = speed;
            return this;
        }

        /** A room: how much of it is heard, the seconds it rings, how fast its highs die (0..1), its size (1: a hall). */
        Song room(float mix, float seconds, float damp, float size) {
            room = mix;
            roomSeconds = seconds;
            roomDamp = damp;
            roomSize = size;
            return this;
        }

        /** How much of the clap or snare and the fourth drum, and of the chords, goes to the room. */
        Song sends(float drums, float chords) {
            drumRoom = drums;
            padRoom = chords;
            return this;
        }

        /** An old tape or record: the pitch drifts (0.003 is plenty), it crackles (0..1), and the highs above lowpass Hz are gone (0: all there). */
        Song tape(float wow, float crackle, float lowpass) {
            this.wow = wow;
            this.crackle = crackle;
            this.lowpass = lowpass;
            return this;
        }

        /** An old computer: every sample stays for this many. */
        Song hold(int samples) {
            hold = Math.max(1, samples);
            return this;
        }

        Song gain(float g) {
            gain = g;
            return this;
        }

        /** How loud the short chords are (1.5 as ever). */
        Song stabGain(float g) {
            stabGain = g;
            return this;
        }

        Song echoTone(float t) {
            echoTone = t;
            return this;
        }

        /** Steps that repeat the step before them: 2 to 8, cut in that many pieces. Plays where the plan has g. */
        Song stutter(String... v) {
            stutter = bars(v);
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
         * h hats, r the fourth drum, b bass, a arpeggio, l lead, p held chords, s short chords, g
         * the stutter; a capital plays the part's second variant. ^ builds up (a rising noise and a drum roll),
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
        float hz = 48, drive = 2.0f, aMul = mul(0.21f), clickGain = 0.45f;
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
                float s = soft(sin(phase) * amp * drive) + noise.next() * click * clickGain;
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
        float snareHz = 175, snareMul = SNARE;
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
                    phase += (snareHz + 90 * tone) / RATE;
                    if (phase >= 1) phase -= 1;
                    s = (x - hp) * env * 0.9f + sin(phase) * tone * 0.7f;
                    env *= snareMul;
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
                case METAL: eMul = mul(0.11f); break;
                case SNAP: eMul = mul(0.018f); break;
                case BLIP: eMul = mul(0.022f); break;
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
                    case METAL: {
                        // Struck iron: one tone bending another that does not fit it, and a splash.
                        p2 += 811.0 / RATE;
                        if (p2 >= 1) p2 -= 1;
                        double q = p1 + 293.0 / RATE + 1;
                        p1 = q - (int) q;
                        q = p1 + 0.55 * sin(p2) + 1;
                        q -= (int) q;
                        float x = noise.next();
                        lp += 0.3f * (x - lp);
                        s = sin(q) * 0.8f + (x - lp) * drop * 0.9f;
                        break;
                    }
                    case SNAP: {
                        float x = noise.next();
                        lp += 0.28f * (x - lp);
                        p1 += 1900.0 / RATE;
                        if (p1 >= 1) p1 -= 1;
                        s = lp * 1.5f + sin(p1) * drop * 0.5f;
                        break;
                    }
                    case BLIP:
                        p1 += (1320 + 1300 * drop) / RATE;
                        if (p1 >= 1) p1 -= 1;
                        s = p1 < 0.5 ? 0.45f : -0.45f;
                        break;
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
        float bend = 1;                 // the tape's drift
        private double p0, p1, p2, pm, lfo;
        private float hz, to, fenv, level, amp, accent = 1, ic1, ic2;
        private int gate, age;
        private boolean on;
        private final float[] chipHz = new float[3];
        private int chipEvery, chipClock, chipAt;
        private final Noise noise = new Noise(555);

        /** The note that has just begun runs through these three pitches, each for so many samples. */
        void chip(float a, float b, float c, int samplesEach) {
            chipHz[0] = a;
            chipHz[1] = b;
            chipHz[2] = c;
            chipEvery = Math.max(64, samplesEach);
            chipClock = 0;
            chipAt = 0;
        }

        void note(float f, int gateSamples, boolean slide, float acc) {
            chipEvery = 0;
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
        void add(float[] out, float[] send, float[] rev, int n, float[] duck, float sweep, float gain) {
            if (!on || t == null) return;
            final float atk = t.attack > 0 ? 1 - mul(t.attack) : 0.012f, rel = t.release > 0 ? mul(t.release) : 0.9982f;
            final float drive = t.drive, room = t.room;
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
                    if (chipEvery > 0 && (chipClock += 16) >= chipEvery) {
                        chipClock = 0;
                        chipAt = (chipAt + 1) % 3;
                        hz = to = chipHz[chipAt];
                    }
                    hz += (to - hz) * gl;
                    float f = hz;
                    if (bend != 1) f *= bend;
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
                        pm += inc * t.ratio;
                        if (pm >= 1) pm -= (int) pm;
                        double q = p0 + t.index * fenv * accent * sin(pm) + 1;
                        q -= (int) q;
                        s = sin(q) * 0.9f;
                        break;
                    }
                    case SOFT:
                        pm += inc * 3;
                        if (pm >= 1) pm -= 1;
                        s = sin(p0) * 0.5f + sin(pm) * 0.08f;
                        break;
                    case PULSE: {
                        double q = p0 + t.duty;
                        if (q >= 1) q -= 1;
                        s = (saw(p0, inc) - saw(q, inc)) * 0.5f;
                        break;
                    }
                    case TRI: {
                        float x = (float) p0;
                        s = (x < 0.5f ? 4 * x - 1 : 3 - 4 * x) * 0.9f;
                        break;
                    }
                    case SINE:
                        s = sin(p0) * 0.9f;
                        break;
                    case COWBELL:
                        // Two square waves that do not quite fit, as in the old drum machines.
                        p1 += inc * 1.4814;
                        if (p1 >= 1) p1 -= 1;
                        s = ((p0 < 0.5 ? 0.5f : -0.5f) + (p1 < 0.5 ? 0.5f : -0.5f)) * 0.8f;
                        break;
                    case EPIANO: {
                        // A struck tine: a sine that bends itself, most as the note starts, and a ping high above it.
                        double q = p0 + (0.1 + 0.34 * fenv) * accent * sin(p0) + 1;
                        q -= (int) q;
                        s = sin(q) * 0.85f;
                        if (inc < 0.03) {
                            p2 += inc * 14;
                            if (p2 >= 1) p2 -= (int) p2;
                            s += sin(p2) * 0.08f * fenv * fenv;
                        }
                        break;
                    }
                    case NOISE:
                        s = noise.next() * 0.9f;
                        break;
                    default:
                        s = saw(p0, inc) * 0.8f;
                }
                float v3 = s - ic2, v1 = a1 * ic1 + a2 * v3, v2 = ic2 + a2 * ic1 + a3 * v3;
                ic1 = 2 * v1 - ic1;
                ic2 = 2 * v2 - ic2;
                if (gate > 0) {
                    gate--;
                    amp += (level - amp) * atk;
                    level *= dMul;
                } else {
                    amp *= rel;
                }
                age++;
                float y = drive > 0 ? soft(v2 * drive) * 0.8f : v2;
                float o = y * amp * g0 * (0.75f + 0.25f * accent) * duck[i];
                out[i] += o;
                send[i] += o * echo;
                if (room != 0) rev[i] += o * room;
            }
            if (gate == 0 && amp < 0.0005f) {
                on = false;
                ic1 = ic2 = 0;
            }
        }
    }

    /** Three or four notes at once, each two waves a little apart: held (a pad) or short (a stab). */
    private static final class Chord {
        int wave;
        float speed = 1, bend = 1;
        private int count = 3;
        private final double[] ph = new double[8];
        private final float[] hz = new float[4];
        private float amp, target, fenv, l1, l2, r1, r2;
        private float aMul = 1;
        private boolean on;
        private double lfo;

        void tones(float[] f, int n) {
            for (int i = 0; i < n; i++) hz[i] = f[i];
            count = n;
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

        void add(float[] left, float[] right, float[] send, float[] rev, int n, float[] duck, float cut, float sweep, float gain,
                float echo, float room) {
            if (!on) return;
            final float up = 0.0004f * speed, down = 0.00012f * speed;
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
                for (int v = 0; v < count; v++) {
                    double inc = hz[v] * bend / RATE, i1 = inc * 1.004, i2 = inc * 0.996;
                    double p = ph[2 * v] + i1;
                    if (p >= 1) p -= 1;
                    ph[2 * v] = p;
                    double q = ph[2 * v + 1] + i2;
                    if (q >= 1) q -= 1;
                    ph[2 * v + 1] = q;
                    switch (wave) {
                        case KEYS: {
                            // Electric piano: each sine bends itself, most as it is struck.
                            double m = 0.08 + 0.32 * fenv;
                            double x = p + m * sin(p) + 1;
                            l += sin(x - (int) x) * 1.25f;
                            x = q + m * sin(q) + 1;
                            r += sin(x - (int) x) * 1.25f;
                            break;
                        }
                        case ORGAN: {
                            double x = p + p;
                            if (x >= 1) x -= 1;
                            l += sin(p) + 0.3f * sin(x);
                            x = q + q;
                            if (x >= 1) x -= 1;
                            r += sin(q) + 0.3f * sin(x);
                            break;
                        }
                        case PULSES:
                            l += p < 0.5 ? 0.55f : -0.55f;
                            r += q < 0.5 ? 0.55f : -0.55f;
                            break;
                        default:
                            l += saw(p, i1);
                            r += saw(q, i2);
                    }
                }
                l1 += a * (l - l1);
                l2 += a * (l1 - l2);
                r1 += a * (r - r1);
                r2 += a * (r1 - r2);
                if (held) amp += (target - amp) * (target > amp ? up : down);
                else {
                    amp *= aMul;
                    fenv *= fMul;
                }
                float g = amp * gain * duck[i] * 0.2f;
                float ol = (l2 * 0.8f + r2 * 0.2f) * g, or = (r2 * 0.8f + l2 * 0.2f) * g;
                left[i] += ol;
                right[i] += or;
                send[i] += (ol + or) * 0.5f * echo;
                if (room != 0) rev[i] += (ol + or) * 0.5f * room;
            }
            if (amp < 0.0004f && target == 0) on = false;
        }
    }

    /** A room: four echoes of different lengths that feed each other, so a sound rings on in it. */
    private static final class Room {
        private final float[][] d = new float[4][];
        private final int[] at = new int[4];
        private final float[] g = new float[4], lp = new float[4];
        private final float[] ap1 = new float[149], ap2 = new float[211];
        private int a1, a2;
        private final float keep;

        Room(float seconds, float damp, float size) {
            int[] len = {1553, 1871, 2141, 2473};
            for (int i = 0; i < 4; i++) {
                int n = Math.max(64, (int) (len[i] * size));
                d[i] = new float[n];
                g[i] = (float) Math.pow(10, -3.0 * n / (RATE * Math.max(0.1f, seconds)));
            }
            keep = 1 - Math.max(0, Math.min(0.95f, damp));
        }

        void add(float[] in, float[] left, float[] right, int n, float mix) {
            final float[] d0 = d[0], d1 = d[1], d2 = d[2], d3 = d[3];
            for (int i = 0; i < n; i++) {
                // Two short loops first smear a hit, so it does not come back as separate echoes.
                float x = in[i] + 1e-9f;
                float b = ap1[a1], v = x - 0.6f * b;
                ap1[a1] = v;
                if (++a1 == ap1.length) a1 = 0;
                x = b + 0.6f * v;
                b = ap2[a2];
                v = x - 0.6f * b;
                ap2[a2] = v;
                if (++a2 == ap2.length) a2 = 0;
                x = b + 0.6f * v;
                float o0 = d0[at[0]], o1 = d1[at[1]], o2 = d2[at[2]], o3 = d3[at[3]];
                float half = (o0 + o1 + o2 + o3) * 0.5f;
                lp[0] += keep * ((o0 - half) * g[0] - lp[0]);
                lp[1] += keep * ((o1 - half) * g[1] - lp[1]);
                lp[2] += keep * ((o2 - half) * g[2] - lp[2]);
                lp[3] += keep * ((o3 - half) * g[3] - lp[3]);
                d0[at[0]] = x + lp[0];
                d1[at[1]] = x + lp[1];
                d2[at[2]] = lp[2] - x;
                d3[at[3]] = lp[3] - x;
                if (++at[0] == d0.length) at[0] = 0;
                if (++at[1] == d1.length) at[1] = 0;
                if (++at[2] == d2.length) at[2] = 0;
                if (++at[3] == d3.length) at[3] = 0;
                left[i] += (o0 + o2) * mix;
                right[i] += (o1 + o3) * mix;
            }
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
        // What the albums added.
        private final float[] rev;
        private final Room room;
        private final Noise vinyl = new Noise(1977);
        private final int[] rollLeft = new int[2], rollEvery = new int[2], rollNext = new int[2];
        private final float[] rollVel = new float[2];
        private final float[] histL, histR, nowL, nowR;
        private int histLen, inStep, stut;
        private double wowPhase, flutterPhase;
        private float pop, popLp, hissLp, lpL1, lpL2, lpR1, lpR2, heldL, heldR;
        private int holdAt;
        private boolean popRight;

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
            rev = new float[max];
            room = s.room > 0 ? new Room(s.roomSeconds, s.roomDamp, s.roomSize) : null;
            boolean stutters = s.stutter != null;
            histL = new float[stutters ? max : 0];
            histR = new float[stutters ? max : 0];
            nowL = new float[stutters ? max : 0];
            nowR = new float[stutters ? max : 0];
            kick.clickGain = s.kickClick;
            clap.snareHz = s.snareHz;
            clap.snareMul = mul(s.snareLen);
            chord.wave = s.chordWave;
            chord.speed = s.padSpeed;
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
                midi = root + semis(chordStep + off) - semis(chordStep) + 12 * t.octave;
            } else if (onChord && semis(chordStep) > 6) {
                // A chord high above the tonic is played from below it instead.
                midi -= 12;
            }
            int holds = 0;
            while (holds < 32 && at(pat, c, part, bar, step + holds + 1) == '-') holds++;
            boolean hard = part == 'b' && s.accent != null && s.accent.charAt(step) == 'x';
            v.note(hz(midi), (int) ((holds + t.gate) * stepLen), v.sounding(), hard ? 1.45f : 1);
            if (t.chip > 0) {
                // The note and the two above it in its chord, one after the other.
                int from = (onChord ? chordStep : 0) + off;
                v.chip(hz(midi), hz(midi + semis(from + 2) - semis(from)), hz(midi + semis(from + 4) - semis(from)),
                        (int) (stepLen / t.chip));
            }
        }

        /** More hits inside the step that has just begun: 0 the hats, 1 the clap or snare. */
        private void roll(int which, int hits, float vel) {
            double len = stepLen * (step % 2 == 0 ? 1 + s.swing : 1 - s.swing);
            rollLeft[which] = hits - 1;
            rollEvery[which] = Math.max(1, (int) (len / hits));
            rollNext[which] = rollEvery[which];
            rollVel[which] = vel;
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
            stut = 0;
            if (s.stutter != null && plays(c, 'g')) {
                char x = at(s.stutter, c, 'g', bar, step);
                if (x >= '2' && x <= '8') stut = x - '0';
            }
            if (s.clap != null && plays(c, 'c')) {
                char x = at(s.clap, c, 'c', bar, step);
                if (x == 'x') clap.hit(1);
                else if (x >= '2' && x <= '6') {
                    clap.hit(0.8f);
                    roll(1, x - '0', 0.6f);
                }
                else if (x == '-') clap.hit(0.45f);
                else if (!c.build && bar % 8 == 7 && s.fill.charAt(step) == 'x') clap.hit(0.6f);
            }
            if (s.hat != null && plays(c, 'h')) {
                char x = at(s.hat, c, 'h', bar, step);
                float human = 0.9f + 0.1f * noise.next();
                if (x == 'x') hat.hit(human, false);
                else if (x >= '2' && x <= '6') {
                    hat.hit(human, false);
                    roll(0, x - '0', 0.7f * human);
                }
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
                int base = s.tonic + 24 + 12 * s.chordOctave, notes = s.seventh ? 4 : 3;
                float[] f = new float[notes];
                for (int i = 0; i < notes; i++) f[i] = hz(base + Math.floorMod(semis(chordStep + 2 * i), 12));
                if (pad) {
                    if (step == 0) chord.tones(f, notes);
                    chord.hold(true);
                    stabs = false;
                } else if (at(s.stab, c, 's', bar, step) == 'x') {
                    chord.tones(f, notes);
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
            final float loud = 1.4f * s.gain;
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
                        if (nowL.length > 0) {
                            // The step that has just ended is what a stutter repeats.
                            if (stut == 0 || histLen == 0) {
                                System.arraycopy(nowL, 0, histL, 0, inStep);
                                System.arraycopy(nowR, 0, histR, 0, inStep);
                                histLen = inStep;
                            }
                            inStep = 0;
                        }
                    }
                }
                int n = Math.min(left, frames - made);
                for (int r = 0; r < 2; r++) {
                    while (rollLeft[r] > 0 && rollNext[r] <= 0) {
                        if (r == 0) hat.hit(rollVel[r], false);
                        else clap.hit(rollVel[r]);
                        rollLeft[r]--;
                        rollNext[r] += rollEvery[r];
                    }
                    if (rollLeft[r] > 0 && rollNext[r] < n) n = rollNext[r];
                }
                mix(n);
                for (int r = 0; r < 2; r++) if (rollLeft[r] > 0) rollNext[r] -= n;
                if (nowL.length > 0 && !over) stutter(n);
                if (s.crackle > 0 || s.lowpass > 0 || s.hold > 1) master(n);
                // The last two bars fade, and the ring-out after them.
                for (int i = 0; i < n; i++, done++) {
                    float fade = 1;
                    long toEnd = total - done;
                    if (toEnd < 32 * stepLen) fade = Math.max(0, (float) (toEnd / (32 * stepLen)) * 0.75f + 0.25f);
                    if (toEnd < 0) fade = Math.max(0, 0.25f * (1 + (float) (toEnd / (16 * stepLen))));
                    out[2 * (made + i)] = (short) (soft(bufL[i] * fade * loud) * 30000);
                    out[2 * (made + i) + 1] = (short) (soft(bufR[i] * fade * loud) * 30000);
                }
                made += n;
                left -= n;
            }
            return true;
        }

        /** A stutter step plays the step before it again, cut short and repeated; any other step is kept for that. */
        private void stutter(int n) {
            int piece = stut > 0 ? histLen / stut : 0;
            if (piece < 256) {
                if (inStep + n <= nowL.length) {
                    System.arraycopy(bufL, 0, nowL, inStep, n);
                    System.arraycopy(bufR, 0, nowR, inStep, n);
                }
            } else {
                for (int i = 0; i < n; i++) {
                    int at = (inStep + i) % piece;
                    float w = Math.min(1, Math.min(at, piece - 1 - at) / 48f);
                    bufL[i] = histL[at] * w;
                    bufR[i] = histR[at] * w;
                }
            }
            inStep += n;
        }

        /** The old record, the missing highs and the old computer. */
        private void master(int n) {
            if (s.crackle > 0) {
                for (int i = 0; i < n; i++) {
                    float x = vinyl.next();
                    if (x > -0.00016f && x < 0.00016f) {
                        pop = 0.25f + 0.75f * Math.abs(vinyl.next());
                        popRight = !popRight;
                    }
                    popLp += 0.35f * (pop - popLp);
                    hissLp += 0.3f * (x - hissLp);
                    float click = (pop - popLp) * 0.085f * s.crackle, hiss = hissLp * 0.006f * s.crackle;
                    pop *= 0.55f;
                    bufL[i] += hiss + (popRight ? click * 0.4f : click);
                    bufR[i] += hiss + (popRight ? click : click * 0.4f);
                }
            }
            if (s.lowpass > 0) {
                final float a = 1 - (float) Math.exp(-2 * Math.PI * s.lowpass / RATE);
                for (int i = 0; i < n; i++) {
                    lpL1 += a * (bufL[i] - lpL1);
                    lpL2 += a * (lpL1 - lpL2);
                    lpR1 += a * (bufR[i] - lpR1);
                    lpR2 += a * (lpR1 - lpR2);
                    bufL[i] = lpL2;
                    bufR[i] = lpR2;
                }
            }
            if (s.hold > 1) {
                for (int i = 0; i < n; i++) {
                    if (holdAt == 0) {
                        heldL = bufL[i];
                        heldR = bufR[i];
                    }
                    if (++holdAt >= s.hold) holdAt = 0;
                    bufL[i] = heldL;
                    bufR[i] = heldR;
                }
            }
        }

        private void mix(int n) {
            for (int i = 0; i < n; i++) {
                bufL[i] = bufR[i] = mono[i] = send[i] = 0;
                duck[i] = 1 - s.duck * duckEnv;
                duckEnv *= duckMul;
            }
            if (room != null) for (int i = 0; i < n; i++) rev[i] = 0;
            if (s.wow > 0) {
                // A tape that does not run evenly: a slow drift and a quick shiver.
                wowPhase += n * 0.47 / RATE;
                wowPhase -= (int) wowPhase;
                flutterPhase += n * 5.3 / RATE;
                flutterPhase -= (int) flutterPhase;
                float bend = 1 + s.wow * (sin(wowPhase) + 0.12f * sin(flutterPhase));
                bass.bend = arp.bend = lead.bend = chord.bend = bend;
            }
            final float kickGain = 0.5f * s.kickGain, clapGain = 0.5f * s.clapGain;
            // In the middle: kick, bass, clap.
            kick.add(mono, n);
            for (int i = 0; i < n; i++) mono[i] *= kickGain;
            float[] tmp = send;                 // not used yet: borrowed, then cleared
            clap.add(tmp, n);
            roll.add(tmp, n);
            for (int i = 0; i < n; i++) {
                mono[i] += tmp[i] * clapGain;
                if (room != null) rev[i] += tmp[i] * clapGain * s.drumRoom;
                tmp[i] = 0;
            }
            bass.add(mono, tmp, tmp, n, duck, sweep, 0.42f * s.bassGain);
            for (int i = 0; i < n; i++) {
                bufL[i] = bufR[i] = mono[i];
                mono[i] = 0;
                tmp[i] = 0;
            }
            // Hats a little to the right, the fourth drum a little to the left.
            final float hatL = 0.38f * s.hatGain, hatR = 0.55f * s.hatGain, percL = 0.34f * s.percGain, percR = 0.22f * s.percGain;
            hat.add(mono, n);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * hatL;
                bufR[i] += mono[i] * hatR;
                mono[i] = 0;
            }
            perc.add(mono, n);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * percL;
                bufR[i] += mono[i] * percR;
                if (room != null) rev[i] += mono[i] * percL * s.drumRoom;
                mono[i] = 0;
            }
            arp.add(mono, send, rev, n, duck, sweep, 0.55f);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i] * 0.8f;
                bufR[i] += mono[i] * 1.0f;
                mono[i] = 0;
            }
            lead.add(mono, send, rev, n, duck, sweep, 0.55f);
            for (int i = 0; i < n; i++) {
                bufL[i] += mono[i];
                bufR[i] += mono[i] * 0.85f;
                mono[i] = 0;
            }
            chord.add(bufL, bufR, send, rev, n, duck, stabs ? s.stabCut : s.padCut, sweep, stabs ? s.stabGain : s.padGain, stabs ? 0.5f : 0.15f,
                    s.padRoom);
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
                echoLp += s.echoTone * (send[i] + r * s.echoBack - echoLp);
                echoL[echoAt] = echoLp;
                echoR[echoAt] = l;
                if (++echoAt == len) echoAt = 0;
                bufL[i] += l * s.echoMix;
                bufR[i] += r * s.echoMix;
            }
            if (room != null) room.add(rev, bufL, bufR, n, s.room);
        }
    }
}
