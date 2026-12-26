package local.boardlights;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The climbing coaches: twelve cartoon figures that stand on the screen, cheer in speech
 * bubbles, and climb a problem's beta on the board, hands and feet on the holds.
 *
 * They are fan cartoons of well-known climbers, drawn here from a few numbers (height, weight,
 * build, hair, clothes): no picture files. The climbers have nothing to do with this app, and
 * the lines in the bubbles are jokes written for it, not things they said for it.
 *
 * Plain Java, no Android: the figure is drawn through Pen, so a computer can draw every coach
 * and every stance into a picture file and check them (as the music is checked through Synth).
 *
 * Lengths are centimetres, y grows downwards. On the board one hole is 20 cm, so a coach is as
 * tall against the holds as the climber would be: that is what makes a tall one fold up between
 * holds that are close, and a short one cut the feet loose where the next foothold is out of
 * reach.
 */
final class Coach {
    // Hair
    static final int SHORT = 0, SHAGGY = 1, CURLY = 2, SHAVED = 3, DREADS = 4, PONYTAIL = 5, BRAID = 6, HOOD = 7;
    // Tops
    static final int BARE = 0, TEE = 1, TANK = 2, HOODIE = 3;
    // Bottoms
    static final int SHORTS = 0, TROUSERS = 1, TIGHTS = 2;
    // Extras
    static final int STUBBLE = 1, BEARD = 2, BEANIE = 4, GLASSES = 8, TATTOOS = 16, MASK = 32, STRIPE = 64, SHADES = 128;

    /** One hole of the board, in centimetres. */
    static final float HOLE = 20f;

    final String name;
    final boolean woman;
    /** Height, weight, how muscular (1 thin to 5 very), and arm span over height (cm). */
    final int cm, kg, muscle, ape;
    String about = "";
    int skin, hairStyle, hair, extras;
    int topStyle, top, bottomStyle, bottom, shoe, accent;
    String[][] own = new String[0][];

    // The body, in cm.
    final float shin, thigh, leg, headRx, headRy, shoulder, hip, upperArm, foreArm, arm, ankle;
    float neck, back;
    final float wArm, wFore, wThigh, wCalf, chest, waist, hips;

    private Coach(String name, boolean woman, int cm, int kg, int muscle, int ape) {
        this.name = name;
        this.woman = woman;
        this.cm = cm;
        this.kg = kg;
        this.muscle = muscle;
        this.ape = ape;
        float h = cm;
        ankle = 0.03f * h;
        shin = 0.245f * h;
        thigh = 0.245f * h;
        leg = shin + thigh;
        back = 0.288f * h;
        neck = 0.021f * h;
        // A little bigger than life, as in a cartoon: the face and the hair are what tell them apart.
        headRy = 0.086f * h;
        headRx = 0.071f * h;
        shoulder = (woman ? 0.2f : 0.215f) * h;
        hip = (woman ? 0.115f : 0.1f) * h;
        // From the shoulder to where the fingers close on a hold.
        arm = (h + ape - shoulder) / 2f - 0.03f * h;
        upperArm = arm * 0.48f;
        foreArm = arm * 0.52f;
        float bmi = kg / (h / 100f) / (h / 100f);
        // More than life here too: thin is drawn thinner and strong is drawn stronger.
        float b = (float) Math.pow(bmi / 21f, 0.85), m = 1 + 0.2f * (muscle - 3);
        wArm = 0.05f * h * b * m;
        wFore = 0.043f * h * b * m;
        wThigh = 0.092f * h * b * (1 + 0.04f * (muscle - 3));
        wCalf = 0.062f * h * b;
        chest = (woman ? 0.168f : 0.185f) * h * b * (1 + 0.08f * (muscle - 3));
        waist = (woman ? 0.132f : 0.15f) * h * b;
        hips = (woman ? 0.172f : 0.158f) * h * b;
    }

    private Coach looks(int skin, int hairStyle, int hair, int extras) {
        this.skin = skin;
        this.hairStyle = hairStyle;
        this.hair = hair;
        this.extras = extras;
        return this;
    }

    private Coach wears(int topStyle, int top, int bottomStyle, int bottom, int shoe, int accent) {
        this.topStyle = topStyle;
        this.top = top;
        this.bottomStyle = bottomStyle;
        this.bottom = bottom;
        this.shoe = shoe;
        this.accent = accent;
        return this;
    }

    /** A neck this much longer than most. */
    private Coach neck(float times) {
        // The height stays: what the neck gains, the back gives.
        back -= neck * (times - 1);
        neck *= times;
        return this;
    }

    private Coach says(String about, String[]... lines) {
        this.about = about;
        this.own = lines;
        return this;
    }

    private static String[] l(String... parts) {
        return parts;
    }

    private boolean has(int extra) {
        return (extras & extra) != 0;
    }

    private static final int FAIR = 0xFFF2CFB4, TAN = 0xFFDDAA80, LIGHT = 0xFFEFC7A4;

    /** The twelve, in the order they are offered. */
    static final Coach[] ALL = {
            new Coach("Chris Sharma", false, 183, 75, 4, 5)
                    .looks(TAN, SHAGGY, 0xFF5A3A22, STUBBLE)
                    .wears(BARE, 0, TROUSERS, 0xFF7B6B45, 0xFF2B2B2B, 0xFFC0392B)
                    .says("Tall, broad shoulders, long arms",
                            l("Pssaaat!"), l("Deep water soloing later?"), l("\u00A1Venga!"), l("\u00A1A muerte!")),
            new Coach("Magnus Midtb\u00F8", false, 173, 70, 5, 3)
                    .looks(FAIR, SHORT, 0xFFD6AE62, 0)
                    .wears(TEE, 0xFF1F1F23, SHORTS, 0xFF3B4048, 0xFFE8E8E8, 0xFF2D6CDF)
                    .says("Compact and very muscular",
                            l("Kom igjen!"), l("One more set of pull-ups?"), l("Heia, heia!"), l("Bra jobba!"),
                            l("That looked strong!"), l("Ready? Three, two, one\u2026", "\u2026go!")),
            new Coach("Janja Garnbret", true, 164, 50, 3, 2)
                    .looks(FAIR, PONYTAIL, 0xFFD9B36E, 0)
                    .wears(TANK, 0xFF17A398, SHORTS, 0xFF1D1D22, 0xFFF2C12E, 0xFFE94F8A)
                    .says("Medium height, lean",
                            l("Being light does not mean\u2026", "\u2026being strong."), l("Gremo!"), l("Dajmo!"), l("Bravo, odli\u010Dno!"),
                            l("Trust your feet."), l("One more try!")),
            new Coach("Adam Ondra", false, 186, 70, 2, 1)
                    .looks(FAIR, CURLY, 0xFF8B6337, GLASSES).neck(1.7f)
                    .wears(TEE, 0xFF2F7FD0, SHORTS, 0xFF1E2A44, 0xFFE9D21F, 0xFFF39C12)
                    .says("Tall and thin, long neck",
                            l("Use your neck!"), l("Stretch more!"), l("Raaarrr!"), l("AAAAAAHHHHHH!"), l("Poj\u010F!"),
                            l("Makej!"), l("Dob\u0159e!"), l("Scream if it helps!")),
            new Coach("Jakob Schubert", false, 176, 63, 3, 2)
                    .looks(FAIR, SHORT, 0xFF4B3424, STUBBLE | STRIPE)
                    .wears(TANK, 0xFFC8102E, SHORTS, 0xFF26262B, 0xFFF4F4F4, 0xFFC8102E)
                    .says("Medium height, wiry",
                            l("Just enjoy what you are doing."), l("Auf geht's!"), l("Gemma!"), l("Stark!"),
                            l("Stay calm\u2026", "\u2026then fight!")),
            new Coach("Paul Robinson", false, 178, 59, 2, 4)
                    .looks(FAIR, SHORT, 0xFF5A4030, STUBBLE | BEANIE)
                    .wears(TEE, 0xFF2F6B3C, TROUSERS, 0xFFB08D57, 0xFF3A2C22, 0xFF4B6584)
                    .says("Tall and very thin, long limbs",
                            l("Boulders after this?"), l("Find the line.")),
            new Coach("Alex Megos", false, 173, 57, 3, 2)
                    .looks(FAIR, SHORT, 0xFFC39A5B, STUBBLE)
                    .wears(TEE, 0xFFE67E22, SHORTS, 0xFF2D4F8B, 0xFF222226, 0xFF27AE60)
                    .says("Lean, strong forearms",
                            l("Allez!"), l("Komm schon!"), l("Weiter, weiter!"), l("Sauber!"),
                            l("No excuses. Pull!"), l("That was the warm-up, right?")),
            new Coach("Brooke Raboutou", true, 158, 50, 3, 0)
                    .looks(LIGHT, BRAID, 0xFF4F3221, 0)
                    .wears(TANK, 0xFFAE4A93, SHORTS, 0xFF23304F, 0xFFEFEFEF, 0xFFF2C12E)
                    .says("Short, compact, athletic",
                            l("Let's go!")),
            new Coach("Daniel Woods", false, 170, 61, 4, 4)
                    .looks(LIGHT, SHAVED, 0xFF2A211C, BEARD | BEANIE | TATTOOS)
                    .wears(BARE, 0, TROUSERS, 0xFF2C2C30, 0xFF8E1B1B, 0xFF232326)
                    .says("Short and powerful",
                            l("Try harder!"), l("Stay psyched!")),
            new Coach("Ben Moon", false, 175, 64, 3, 2)
                    .looks(FAIR, SHORT, 0xFF8E6B3C, STUBBLE)
                    .wears(TANK, 0xFFFFDD1A, TIGHTS, 0xFFF5C400, 0xFF26262B, 0xFF26262B)
                    .says("Lean and wiry, all in yellow",
                            l("You are weak."), l("This is not soft."), l("Like my holds?"), l("Train hard, climb harder.")),
            // No height or weight of his is published: shorter than Daniel Woods and lighter than Alex Megos, by one who has seen them.
            new Coach("Hoseok Lee", false, 165, 54, 4, 3)
                    .looks(LIGHT, SHORT, 0xFF19191C, 0)
                    .wears(TEE, 0xFF7FD6B9, TROUSERS, 0xFF45484F, 0xFFF0F0F0, 0xFFE94F37)
                    .says("Short, light and strong, likes to campus",
                            l("Just campus!"), l("No feet, no problem!"), l("One more time!"), l("Hold on, hold on!"),
                            l("Nice, very nice!"), l("Fighting!"), l("Feet are optional."),
                            l("\uD654\uC774\uD305!"), l("\uAC00\uC790!"), l("\uB098\uC774\uC2A4!"),
                            l("\uBC84\uD168!"), l("\uD560 \uC218 \uC788\uC5B4!"), l("\uD55C \uBC88 \uB354!")),
            new Coach("Ravioli Biceps", false, 178, 72, 4, 5)
                    .looks(LIGHT, HOOD, 0xFF2A2A2E, MASK | SHADES)
                    .wears(HOODIE, 0xFFB5332A, SHORTS, 0xFF30343B, 0xFFF2DFA8, 0xFFF2DFA8)
                    .says("Nobody knows the face",
                            l("Try as hard as you can."), l("Benchmarks. All of them."),
                            l("Ravioli, ravioli\u2026", "\u2026give me the send-ioli!")),
    };

    // ------------------------------------------------------------------ what they say

    private static final String[][] EVERYONE = {
            l("You got this!"), l("Send it!"), l("Next go, best go!"), l("Use your feet!"), l("Try harder!"), l("Hard is easy!"),
            l("Light weight!", "Light weight, baaaby!", "AAAHHHH!!"),
    };
    private static final String[][] WOMEN = {
            l("You are the best!"), l("You are amazing!"), l("When you look good, you climb well\u2026", "\u2026am I right?"),
    };

    /** Every line this coach has: everyone's, the women's for a woman, and the coach's own. */
    List<String[]> lines() {
        List<String[]> all = new ArrayList<>();
        for (String[] s : EVERYONE) all.add(s);
        if (woman) for (String[] s : WOMEN) all.add(s);
        for (String[] s : own) all.add(s);
        return all;
    }

    /**
     * When a coach speaks and what. A line begins 10 to 60 seconds after the one before began,
     * any moment in between as likely as another (35 seconds on average). A bubble stays
     * 5 seconds; a line in several parts shows the next part 3 seconds after the one before,
     * and the next line waits until such a long one has been gone for 2.5 seconds.
     */
    static final class Talk {
        static final long FIRST = 10_000, LAST = 60_000, PART = 3_000, STAY = 5_000, BREATH = 2_500;
        private final Random chance;
        private Coach who;
        private String[] line;
        private long lineAt, next = -1;
        private int last = -1;

        Talk(long seed) {
            chance = new Random(seed);
        }

        /** From the beginning of a line to the beginning of the next, in milliseconds. */
        long gap() {
            return FIRST + (long) (chance.nextDouble() * (LAST - FIRST));
        }

        /** Another coach (or none): the waiting starts again. */
        void coach(Coach c, long now) {
            who = c;
            line = null;
            last = -1;
            next = c == null ? -1 : now + gap();
        }

        /** Says a line now (the coach has just been chosen, or a problem was sent). */
        void say(long now) {
            if (who == null) return;
            List<String[]> all = who.lines();
            int own = who.own.length, n = all.size(), pick;
            do {
                // The coach's own lines come up as often as all the others together.
                pick = own > 0 && chance.nextBoolean() ? n - own + chance.nextInt(own) : chance.nextInt(n);
            } while (pick == last && n > 1);
            last = pick;
            line = all.get(pick);
            lineAt = now;
            next = now + Math.max(gap(), (line.length - 1) * PART + STAY + BREATH);
        }

        /** The words in the bubble at this moment, or null. */
        String now(long now) {
            if (who == null) return null;
            if (next >= 0 && now >= next) say(now);
            if (line == null) return null;
            long t = now - lineAt;
            if (t < 0) return null;
            int part = (int) Math.min(line.length - 1, t / PART);
            if (t >= (line.length - 1) * PART + STAY) {
                line = null;
                return null;
            }
            return line[part];
        }

        /** Whether what is said now is shouted (the arms go up). */
        static boolean shout(String words) {
            if (words == null) return false;
            int caps = 0, letters = 0;
            for (int i = 0; i < words.length(); i++) {
                char ch = words.charAt(i);
                if (Character.isLetter(ch)) {
                    letters++;
                    if (Character.isUpperCase(ch)) caps++;
                }
            }
            return words.endsWith("!!") || (letters >= 4 && caps * 2 > letters) || words.startsWith("Raa") || words.startsWith("Pss");
        }
    }

    // ------------------------------------------------------------------ the figure

    static final int HEAD = 0, SL = 1, SR = 2, EL = 3, ER = 4, HL = 5, HR = 6, PL = 7, PR = 8, KL = 9, KR = 10, FL = 11, FR = 12, JOINTS = 13;

    /** Where the joints are (cm). Left and right are the picture's. */
    static final class Pose {
        final float[] x = new float[JOINTS], y = new float[JOINTS];
        /** Seen from behind: on the wall. */
        boolean back;
        /** 0 a smile, 1 speaking (open as far as "open", 0 to 1), 2 a shout. */
        int mouth;
        float open;
        /** How far the hair swings to the side (cm). */
        float swing;
        /** Feet on a hold: the shoe follows the shin. */
        boolean toes;
    }

    /** What a figure is drawn with. Colours are ARGB. */
    interface Pen {
        /** A line with round ends. */
        void line(float x1, float y1, float x2, float y2, float width, int color);

        void dot(float x, float y, float r, int color);

        /** A filled shape through the first n points of xy (x0, y0, x1, y1, ...). */
        void shape(float[] xy, int n, int color);
    }

    private static int shade(int color, float f) {
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        if (f <= 1) {
            r = (int) (r * f);
            g = (int) (g * f);
            b = (int) (b * f);
        } else {
            float k = f - 1;
            r = (int) (r + (255 - r) * k);
            g = (int) (g + (255 - g) * k);
            b = (int) (b + (255 - b) * k);
        }
        return (color & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    /**
     * The joint between the two bones of a limb that starts at (ax, ay) and ends at (tx, ty), or
     * as near to it as the limb is long. It bends towards (sx, sy). out = {joint x, y, end x, y}.
     */
    static void bend(float ax, float ay, float tx, float ty, float l1, float l2, float sx, float sy, float[] out) {
        float dx = tx - ax, dy = ty - ay, d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.001f) {
            dx = 0;
            dy = 1;
            d = 0.001f;
        }
        float ux = dx / d, uy = dy / d, far = l1 + l2 - 0.01f, near = Math.abs(l1 - l2) + 0.01f;
        float r = Math.max(near, Math.min(far, d));
        float a = (l1 * l1 - l2 * l2 + r * r) / (2 * r), h = (float) Math.sqrt(Math.max(0, l1 * l1 - a * a));
        float bx = ax + ux * a, by = ay + uy * a, nx = -uy, ny = ux;
        if (nx * sx + ny * sy < 0) {
            nx = -nx;
            ny = -ny;
        }
        out[0] = bx + nx * h;
        out[1] = by + ny * h;
        out[2] = ax + ux * r;
        out[3] = ay + uy * r;
    }

    private final float[] ik = new float[4];

    private void limb(Pose p, int from, int mid, int end, float tx, float ty, float l1, float l2, float sx, float sy) {
        bend(p.x[from], p.y[from], tx, ty, l1, l2, sx, sy, ik);
        p.x[mid] = ik[0];
        p.y[mid] = ik[1];
        p.x[end] = ik[2];
        p.y[end] = ik[3];
    }

    /** How far a knee turns out to its side against how far it points into the wall (or at us, standing). */
    private static final float KNEE_OUT = 0.62f, KNEE_UP = -0.12f;

    /**
     * A leg from its hip to the foot at (tx, ty), or straight towards it where it does not reach. A
     * knee does not bend flat in the picture as an elbow nearly does: on a steep wall most of the bend points
     * into the wall, and from behind the thigh and the shin look shorter for it. So the leg is bent in
     * space, the knee pointing into the wall and a little to its own side, and drawn as it is seen:
     * the knee stays between the hip and the foot, close under the body.
     */
    private void leg(Pose p, int side, float tx, float ty) {
        int from = side < 0 ? PL : PR, mid = side < 0 ? KL : KR, end = side < 0 ? FL : FR;
        float ax = p.x[from], ay = p.y[from], dx = tx - ax, dy = ty - ay, d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.001f) {
            dx = 0;
            dy = d = 0.001f;
        }
        float ux = dx / d, uy = dy / d, r = Math.min(d, leg - 0.01f);
        float h = (float) Math.sqrt(Math.max(0, thigh * thigh - r * r / 4));
        // The way the knee points, square to the line from the hip to the foot: across, down, and (1) into the wall.
        // Of a foot set high the knee comes up beside the body.
        float up = KNEE_UP - 0.6f * ease(Math.max(0, Math.min(1, (0.3f - dy / leg) / 0.35f)));
        float vx = side * KNEE_OUT, dot = vx * ux + up * uy;
        float wx = vx - dot * ux, wy = up - dot * uy, n = (float) Math.sqrt(wx * wx + wy * wy + 1);
        p.x[mid] = ax + ux * r / 2 + wx / n * h;
        p.y[mid] = ay + uy * r / 2 + wy / n * h;
        p.x[end] = ax + ux * r;
        p.y[end] = ay + uy * r;
    }

    /**
     * Standing on the floor at (0, 0), facing us.
     *
     * @param t    seconds, for the small movements
     * @param mood EASE, SPEAK, CHEER (both arms up, hopping), STRETCH (arms over the head, bending to the sides),
     *             SHAKE (one arm hangs and is shaken out), CARRIED (picked up by a finger: it dangles)
     * @param walk 0 standing still; else it walks, to the right if positive
     */
    Pose stand(float t, int mood, float walk) {
        Pose p = new Pose();
        if (walk != 0) mood = EASE;
        float step = walk == 0 ? 0 : (float) Math.sin(t * 9), pace = walk == 0 ? 0 : (float) Math.cos(t * 9) * Math.signum(walk);
        float bob = walk == 0 ? 0.35f * (float) Math.sin(t * 1.7f) : 1.2f * Math.abs(step);
        float lean = walk == 0 ? 0.015f * (float) Math.sin(t * 0.9f) : 0.07f * Math.signum(walk);
        float hop = 0, sway = 30;
        if (mood == CHEER) {
            // A hop on every beat.
            float beat = (float) Math.sin(t * 7);
            bob += 1.5f * Math.abs(beat);
            hop = Math.max(0, beat) * 0.03f * cm;
        } else if (mood == STRETCH) {
            lean = 0.21f * (float) Math.sin(t * 1.5f);
            sway = -24;         // the hips go the other way
        } else if (mood == CARRIED) {
            lean = 0.09f * (float) Math.sin(t * 5.5f);
        }
        float stance = hip / 2 + 0.018f * cm, off = stance - hip / 2;
        float hy = -(ankle + (float) Math.sqrt(leg * leg - off * off) * 0.999f) - bob - hop, hx = lean * sway;
        float ux = (float) Math.sin(lean), uy = (float) Math.cos(lean);
        float sx = hx + ux * back, sy = hy - uy * back;
        p.x[PL] = hx - hip / 2;
        p.x[PR] = hx + hip / 2;
        p.y[PL] = p.y[PR] = hy;
        // The shoulders lie across the back.
        p.x[SL] = sx - uy * shoulder / 2;
        p.y[SL] = sy - ux * shoulder / 2;
        p.x[SR] = sx + uy * shoulder / 2;
        p.y[SR] = sy + ux * shoulder / 2;
        if (mood == CARRIED) {
            // Off the floor: the legs hang and swing.
            float kick = (float) Math.sin(t * 6);
            leg(p, -1, hx - stance - 5 * kick, hy + leg * (0.93f - 0.05f * Math.max(0, kick)));
            leg(p, 1, hx + stance - 5 * kick, hy + leg * (0.93f - 0.05f * Math.max(0, -kick)));
        } else {
            // A step: the foot in the air goes forward, the one on the floor stays behind as the body goes on.
            float liftL = walk == 0 ? hop : Math.max(0, step) * 0.05f * cm, liftR = walk == 0 ? hop : Math.max(0, -step) * 0.05f * cm;
            float stride = 0.05f * cm * pace, feet = mood == STRETCH ? 0 : hx;
            leg(p, -1, feet - stance - stride, -ankle - liftL);
            leg(p, 1, feet + stance + stride, -ankle - liftR);
        }
        float out = wArm * 0.55f + 0.03f * cm, hang = arm * 0.988f;
        float lx = p.x[SL] - out - 1.2f * (float) Math.sin(t * 1.3f), ly = p.y[SL] + hang;
        float rx = p.x[SR] + out + 1.2f * (float) Math.sin(t * 1.3f + 1), ry = p.y[SR] + hang;
        float bendL = 0.25f, bendR = 0.25f;
        if (walk != 0) {
            lx += step * 5;
            rx += step * 5;
        } else if (mood == SPEAK) {
            // One hand comes up and makes the point.
            rx = p.x[SR] + arm * 0.42f;
            ry = sy + arm * 0.12f - 3.5f * (float) Math.sin(t * 6.5f);
            bendR = 0.9f;
        } else if (mood == CHEER) {
            float pump = 3f * (float) Math.sin(t * 9);
            lx = p.x[SL] - arm * 0.42f;
            ly = sy - arm * 0.84f + pump;
            rx = p.x[SR] + arm * 0.42f;
            ry = sy - arm * 0.84f - pump;
            bendL = bendR = 0.6f;
        } else if (mood == STRETCH) {
            // The hands meet over the head and go along with the back.
            lx = sx + ux * arm * 0.92f - 2.5f;
            rx = sx + ux * arm * 0.92f + 2.5f;
            ly = ry = sy - uy * arm * 0.92f;
            bendL = bendR = 0.6f;
        } else if (mood == SHAKE) {
            // One arm hangs and is shaken out, the other hand is on the hip; then the other way round.
            boolean left = ((int) (t / 1.7f) & 1) == 0;
            float wx = 2.4f * (float) Math.sin(t * 26), wy = 1.4f * (float) Math.sin(t * 33);
            if (left) {
                lx = p.x[SL] - out + wx;
                ly = p.y[SL] + hang - 2 + wy;
                rx = p.x[PR] + wArm * 0.5f;
                ry = hy - back * 0.1f;
                bendR = 0.1f;
            } else {
                rx = p.x[SR] + out + wx;
                ry = p.y[SR] + hang - 2 + wy;
                lx = p.x[PL] - wArm * 0.5f;
                ly = hy - back * 0.1f;
                bendL = 0.1f;
            }
        } else if (mood == CARRIED) {
            float flail = 3f * (float) Math.sin(t * 11);
            lx = p.x[SL] - arm * 0.8f;
            ly = sy - arm * 0.3f + flail;
            rx = p.x[SR] + arm * 0.8f;
            ry = sy - arm * 0.3f - flail;
            bendL = bendR = 0.6f;
        }
        limb(p, SL, EL, HL, lx, ly, upperArm, foreArm, -1, bendL);
        limb(p, SR, ER, HR, rx, ry, upperArm, foreArm, 1, bendR);
        p.x[HEAD] = sx + ux * (neck + headRy) * (mood == STRETCH ? 1 : -1);
        p.y[HEAD] = sy - (neck + headRy) + (mood == EASE || mood == STRETCH ? 0 : 0.3f * (float) Math.sin(t * 5));
        p.mouth = mood == SPEAK ? 1 : mood == CHEER || mood == CARRIED ? 2 : 0;
        p.open = 0.5f + 0.5f * (float) Math.sin(t * 13);
        p.swing = walk != 0 ? -2.5f * Math.signum(walk) : mood == STRETCH ? -lean * 14 : 0.8f * (float) Math.sin(t * 1.1f);
        return p;
    }

    /** What a coach that stands on the floor is doing (stand). */
    static final int EASE = 0, SPEAK = 1, CHEER = 2, STRETCH = 3, SHAKE = 4, CARRIED = 5;

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** How long one move of a climb gone through in the air takes, and how long the last pose is held (s). */
    static final float MIME_MOVE = 1.3f, MIME_END = 0.9f;
    /** In the air the distances between a climb's holds are this much of what they are on the wall. */
    private static final float MIME = 0.55f;

    /** Where a hand is in the air for a hold of the climb, the body being where the middle (cx, cy) of the hands' holds is. */
    private void air(float[] hold, float cx, float cy, float sx, float sy, int side, float[] out) {
        float jx = sx + side * shoulder * 0.5f;
        if (hold == null) {
            // On nothing yet: it hangs.
            out[0] = jx + side * (wArm * 0.55f + 0.03f * cm);
            out[1] = sy + arm * 0.97f;
            return;
        }
        float x = sx + side * arm * 0.3f + MIME * (hold[0] - cx), y = sy - arm * 0.6f + MIME * (hold[1] - cy);
        // Never behind the head.
        float clear = headRx * 1.25f;
        if (y < sy && side * (x - sx) < clear) x = sx + side * clear;
        float dx = x - jx, dy = y - sy, d = (float) Math.sqrt(dx * dx + dy * dy), most = arm * 0.96f;
        if (d > most) {
            x = jx + dx / d * most;
            y = sy + dy / d * most;
        }
        out[0] = x;
        out[1] = y;
    }

    /** The middle of two hands' holds; with one hand on, half a shoulder beside its hold. */
    private static void middle(float[] l, float[] r, float half, float[] out) {
        if (l != null && r != null) {
            out[0] = (l[0] + r[0]) / 2;
            out[1] = (l[1] + r[1]) / 2;
        } else if (l != null) {
            out[0] = l[0] + half;
            out[1] = l[1];
        } else if (r != null) {
            out[0] = r[0] - half;
            out[1] = r[1];
        }
    }

    /**
     * Standing in place with the back to us, the arms going through a climb's hand moves in the
     * air: the hand of a move reaches for its hold, then the body "follows" and both hands come
     * to lie as the two holds lie to one another.
     *
     * @param moves {hand (0 left, 1 right, 2 both), x, y} of every move in order, cm on the wall (y down)
     * @param at    the move that is being made
     * @param t     0 to 1 through it
     * @param time  seconds, for the small movements
     */
    Pose mime(float[][] moves, int at, float t, float time) {
        if (moves == null || moves.length == 0) return stand(time, EASE, 0);
        Pose p = new Pose();
        p.back = true;
        at = Math.max(0, Math.min(moves.length - 1, at));
        t = Math.max(0, Math.min(1, t));
        float[] l0 = null, r0 = null;
        for (int i = 0; i < at; i++) {
            float[] g = moves[i];
            int h = (int) g[0];
            if (h != 1) l0 = new float[]{g[1] - (h == 2 ? 4 : 0), g[2]};
            if (h != 0) r0 = new float[]{g[1] + (h == 2 ? 4 : 0), g[2]};
        }
        float[] g = moves[at];
        int h = (int) g[0];
        float[] l1 = h != 1 ? new float[]{g[1] - (h == 2 ? 4 : 0), g[2]} : l0, r1 = h != 0 ? new float[]{g[1] + (h == 2 ? 4 : 0), g[2]} : r0;
        float[] c0 = {g[1], g[2]}, c1 = {g[1], g[2]};
        middle(l0, r0, shoulder * 0.5f, c0);
        middle(l1, r1, shoulder * 0.5f, c1);
        float reach = ease(part(t, 0.05f, 0.5f)), follow = ease(part(t, 0.58f, 0.4f));
        float cx = lerp(c0[0], c1[0], follow), cy = lerp(c0[1], c1[1], follow);
        // The body goes along: up on the toes for a hold above, leaning the way the hand goes.
        float wantX = Math.max(-1, Math.min(1, (g[1] - c0[0]) / 60f)), wantY = Math.max(0, Math.min(1, (c0[1] - g[2]) / 70f));
        float go = (float) Math.sin(Math.PI * part(t, 0f, 0.95f));
        float lean = 0.08f * wantX * go, lift = 0.022f * cm * wantY * go;
        float stance = hip / 2 + 0.03f * cm, off = stance - hip / 2;
        float hy = -(ankle + (float) Math.sqrt(leg * leg - off * off) * 0.999f) - lift - 0.35f * (float) Math.sin(time * 1.7f), hx = -lean * 20;
        float ux = (float) Math.sin(lean), uy = (float) Math.cos(lean);
        float sx = hx + ux * back, sy = hy - uy * back;
        p.x[PL] = hx - hip / 2;
        p.x[PR] = hx + hip / 2;
        p.y[PL] = p.y[PR] = hy;
        p.x[SL] = sx - uy * shoulder / 2;
        p.y[SL] = sy - ux * shoulder / 2;
        p.x[SR] = sx + uy * shoulder / 2;
        p.y[SR] = sy + ux * shoulder / 2;
        leg(p, -1, -stance, -ankle - lift);
        leg(p, 1, stance, -ankle - lift);
        float[] lt = new float[2], rt = new float[2], was = new float[2];
        air(l1, cx, cy, sx, sy, -1, lt);
        air(r1, cx, cy, sx, sy, 1, rt);
        float arc = 7f * (float) Math.sin(Math.PI * reach);
        if (h != 1 && reach < 1) {
            air(l0, cx, cy, sx, sy, -1, was);
            lt[0] = lerp(was[0], lt[0], reach) - arc * 0.5f;
            lt[1] = lerp(was[1], lt[1], reach) - arc * 0.3f;
        }
        if (h != 0 && reach < 1) {
            air(r0, cx, cy, sx, sy, 1, was);
            rt[0] = lerp(was[0], rt[0], reach) + arc * 0.5f;
            rt[1] = lerp(was[1], rt[1], reach) - arc * 0.3f;
        }
        limb(p, SL, EL, HL, lt[0], lt[1], upperArm, foreArm, -0.15f, 1f);
        limb(p, SR, ER, HR, rt[0], rt[1], upperArm, foreArm, 0.15f, 1f);
        p.x[HEAD] = sx + ux * (neck + headRy);
        p.y[HEAD] = sy - uy * (neck + headRy);
        p.swing = -lean * 20 + 0.8f * (float) Math.sin(time * 1.1f);
        return p;
    }

    // ------------------------------------------------------------------ on the wall

    /** Where the hands and feet are, and where that puts the body. */
    static final class Stance {
        /** {x, y} of the hold a hand or foot is on; null when it is on nothing. */
        float[] lh, rh, lf, rf;
        /** The hold a hand that is on nothing takes next, when that is known: it is held up towards it. */
        float[] la, ra;
        /** The hold a hand that is on nothing held last: the arm stays straight towards it. */
        float[] lo, ro;
        /** The kicker's foothold a foot is on (its number), or -1. */
        int lk = -1, rk = -1;
        /** The middle of the shoulders, and how the back leans (radians; hips to the right if positive). */
        float sx, sy, lean;
        float cost;
        /** Where the floor is, when the kicker says so: a leg that hangs does not go through it. */
        float floor = Float.MAX_VALUE;
        /** The stance on the way here from "whence": the hand has moved and the feet have not yet, or, going down, the other way round. */
        Stance via, whence;
        boolean feetFirst;

        Stance copy() {
            Stance s = new Stance();
            s.lh = lh;
            s.rh = rh;
            s.la = la;
            s.ra = ra;
            s.lf = lf;
            s.rf = rf;
            s.lk = lk;
            s.rk = rk;
            s.sx = sx;
            s.sy = sy;
            s.lean = lean;
            s.cost = cost;
            s.floor = floor;
            return s;
        }

        int feet() {
            return (lf == null ? 0 : 1) + (rf == null ? 0 : 1);
        }
    }

    private static float dist(float[] a, float x, float y) {
        float dx = a[0] - x, dy = a[1] - y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** How far a hand or foot can be from its shoulder or hip and still be on its hold. */
    private static final float REACH = 0.985f;

    /** For a natural knee a foot is at least this much of the leg's length under its hip, and this far from it. */
    private static final float UNDER = 0.22f, NEAR = 0.4f;

    /** So much higher (of the leg's length) a foot may be when the body leans over to its other side for it. */
    private static final float LIFT = 0.3f;

    /** How much higher than usual a foot (0 left, 1 right) may stand with this lean: the shoulders go to its other side, and its hip comes up. */
    private static float lifted(float lean, int k) {
        return LIFT * Math.max(0, Math.min(1, (k == 0 ? -lean : lean) / 0.5f));
    }

    /** Nearer to its hip than this much of the leg's length, a foot folds the leg up. */
    private static final float CRAMPED = 0.62f;

    /** How good a place for the body this is with the hands and feet where they are: less is better. */
    private float cost(Stance s, float sx, float sy, float lean, boolean strict) {
        float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean), px = dy, py = -dx;
        float hx = sx + dx * back, hy = sy + dy * back;
        float c = 0, top = Float.MAX_VALUE, handX = 0, footX = 0, left = Float.MAX_VALUE, right = -Float.MAX_VALUE;
        int hands = 0, feet = 0;
        boolean highFoot = false;
        for (int k = 0; k < 2; k++) {
            float[] h = k == 0 ? s.lh : s.rh;
            if (h == null) continue;
            float side = k == 0 ? -0.5f : 0.5f;
            float d = dist(h, sx + px * shoulder * side, sy + py * shoulder * side), over = d - arm * REACH;
            if (over > 0) c += 400 * over * over;
            // Arms held bent cost strength: the body hangs as low as they let it.
            float bent = arm * 0.92f - d;
            if (bent > 0) c += 0.045f * bent * bent;
            top = Math.min(top, h[1]);
            left = Math.min(left, h[0]);
            right = Math.max(right, h[0]);
            handX += h[0];
            hands++;
        }
        if (hands == 0) return Float.MAX_VALUE;
        // The shoulders are not far out to the side of both hands.
        float past = Math.max(left - sx, sx - right) - shoulder * 0.5f;
        if (past > 0) c += 0.06f * past * past;
        handX /= hands;
        for (int k = 0; k < 2; k++) {
            float[] f = k == 0 ? s.lf : s.rf;
            if (f == null) continue;
            float side = k == 0 ? -0.5f : 0.5f;
            float d = dist(f, hx + px * hip * side, hy + py * hip * side), over = d - leg * REACH;
            if (over > 0) c += 400 * over * over;
            // Not folded up: the legs carry the body, a good way above its feet, as far as the arms can bend for it.
            float cramped = leg * CRAMPED - d;
            if (cramped > 0) c += 0.09f * cramped * cramped;
            float low = hy - (f[1] - leg * 0.3f);
            if (low > 0) c += 0.14f * low * low;
            // A leg does not go across under the other hip.
            float across = (hx - f[0]) * (k == 0 ? -1 : 1) - hip * 0.5f;
            if (across > 0) c += 0.05f * across * across;
            float jy = hy + py * hip * side;
            // Leaning over to the other side for a high foot.
            if (lean * side > 0 && f[1] - jy < leg * (UNDER + 0.1f)) highFoot = true;
            if (strict) {
                // The knee in a natural place (see natural()), whatever the arms have to do for it.
                float jx = hx + px * hip * side, off = Math.max(0, leg * (UNDER + 0.02f - lifted(lean, k)) - (f[1] - jy));
                c += 60 * off * off;
                off = Math.max(0, leg * (NEAR + 0.02f) - d);
                c += 60 * off * off;
                off = Math.max(0, -(f[0] - jx) * (k == 0 ? -1 : 1) - (d < leg * 0.8f ? 0.14f : 0.38f) * leg);
                c += 60 * off * off;
            }
            footX += f[0];
            feet++;
        }
        // It hangs: lower is easier.
        c -= 1.2f * hy;
        float under = feet > 0 ? 0.55f * footX / feet + 0.45f * handX : handX;
        c += 0.012f * (hx - under) * (hx - under);
        float deg = (float) Math.toDegrees(lean);
        c += (highFoot ? 0.03f : 0.07f) * deg * deg;
        // Far over to one side it looks thrown about: that is only for a high foot.
        float tilted = Math.abs(deg) - (highFoot ? 30 : 14);
        if (tilted > 0) c += (highFoot ? 4 : 0.6f) * tilted * tilted;
        // The shoulders hang under the upper hand.
        float high = top + arm * 0.3f - sy;
        if (high > 0) c += 0.35f * high * high;
        return c;
    }

    /**
     * Whether a foot (0 left, 1 right) can stand on its hold with the knee in a natural place, the body where it
     * is: the hold well under the hip (up to beside it when the body leans over to the other side), not so near that the
     * leg folds up, and not across under the other leg, unless the leg is nearly straight. Where it can't, the foot does
     * not take the hold: that leg hangs.
     */
    boolean natural(Stance s, int k) {
        return knee(s, k) == 0;
    }

    /** What the place of a knee counts: nothing where it is natural, HIGH_STEP for a foot set high under the body (only taken when no foot would be on otherwise). */
    private float knee(Stance s, int k) {
        float[] f = k == 0 ? s.lf : s.rf;
        if (f == null) return 0;
        float dx = (float) Math.sin(s.lean), dy = (float) Math.cos(s.lean), side = k == 0 ? -1 : 1;
        float jx = s.sx + dx * back + dy * hip * 0.5f * side, jy = s.sy + dy * back - dx * hip * 0.5f * side;
        float out = (f[0] - jx) * side, under = f[1] - jy, d = (float) Math.sqrt(out * out + under * under);
        if (d > leg || out <= -(d < leg * 0.8f ? 0.16f : 0.4f) * leg) return UNNATURAL;
        float lift = lifted(s.lean, k);
        if (d >= leg * NEAR && under >= leg * (UNDER - lift)) return 0;
        return d >= leg * 0.3f && under >= leg * Math.max(-0.08f, 0.1f - lift) ? HIGH_STEP : UNNATURAL;
    }

    private static float missing(Stance t) {
        return t.feet() == 0 ? NO_FEET : t.feet() == 1 ? ONE_FOOT : 0;
    }

    /** How much worse a stance is for the feet it has on: every foot that is off counts, and one with its knee in an unnatural place more than that. */
    private float footing(Stance t) {
        float c = missing(t);
        for (int k = 0; k < 2; k++) c += knee(t, k);
        return c;
    }

    /** Puts the body where it hangs best from these hands and feet; if a knee is in an unnatural place there, where both are natural, if it can. */
    void settle(Stance s) {
        settle(s, false);
        if (natural(s, 0) && natural(s, 1)) return;
        settle(s, true);
    }

    private void settle(Stance s, boolean strict) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, top = Float.MAX_VALUE;
        for (int k = 0; k < 2; k++) {
            float[] h = k == 0 ? s.lh : s.rh;
            if (h == null) continue;
            lo = Math.min(lo, h[0]);
            hi = Math.max(hi, h[0]);
            top = Math.min(top, h[1]);
        }
        if (top == Float.MAX_VALUE) return;
        float best = Float.MAX_VALUE, bx = lo, by = top + arm, bl = 0;
        for (float x = lo - arm; x <= hi + arm; x += 6) {
            for (float y = top - 6; y <= top + arm + 12; y += 6) {
                for (float l = -0.5f; l <= 0.501f; l += 0.125f) {
                    float c = cost(s, x, y, l, strict);
                    if (c < best) {
                        best = c;
                        bx = x;
                        by = y;
                        bl = l;
                    }
                }
            }
        }
        float step = 3, turn = 0.06f;
        for (int round = 0; round < 4; round++) {
            float cx = bx, cy = by, cl = bl;
            for (int i = -2; i <= 2; i++) {
                for (int j = -2; j <= 2; j++) {
                    for (int k = -1; k <= 1; k++) {
                        float x = cx + i * step, y = cy + j * step, l = cl + k * turn;
                        float c = cost(s, x, y, l, strict);
                        if (c < best) {
                            best = c;
                            bx = x;
                            by = y;
                            bl = l;
                        }
                    }
                }
            }
            step /= 2;
            turn /= 2;
        }
        s.sx = bx;
        s.sy = by;
        s.lean = bl;
        s.cost = best;
    }

    /** A move of the beta: the hand (0 left, 1 right, 2 both) and its hold. */
    static final class Grip {
        final int hand;
        final float x, y;
        final boolean start;

        Grip(int hand, float x, float y, boolean start) {
            this.hand = hand;
            this.x = x;
            this.y = y;
            this.start = start;
        }
    }

    private static final float NO_FEET = 900, ONE_FOOT = 190, KEPT = 70, UNNATURAL = 1000, HIGH_STEP = 320;

    /**
     * The stances of a climb: one after every move of the beta. The beta says where the hands
     * go; the feet are worked out here, from the problem's own holds and the kicker, by what
     * this coach's legs reach. Where nothing is in reach a foot hangs, or both.
     *
     * @param holds  every hold of the problem, {x, y}
     * @param kicker the kicker's footholds, {x, y}
     */
    List<Stance> climb(List<Grip> beta, float[][] holds, float[][] kicker) {
        List<Stance> out = new ArrayList<>();
        Stance now = new Stance();
        for (Grip g : beta) {
            Stance s = new Stance();
            s.lh = now.lh;
            s.rh = now.rh;
            if (g.hand == 2) {
                s.lh = new float[]{g.x - 4, g.y};
                s.rh = new float[]{g.x + 4, g.y};
            } else {
                float[] other = g.hand == 0 ? s.rh : s.lh;
                // Two hands on one hold sit side by side.
                boolean match = other != null && Math.abs(other[0] - g.x) < 9 && Math.abs(other[1] - g.y) < 1;
                float[] at = {g.x + (match ? (g.hand == 0 ? -4 : 4) : 0), g.y};
                if (match) other[0] = g.x + (g.hand == 0 ? 4 : -4);
                else if (other != null && Math.abs(other[1] - g.y) < 1 && Math.abs(Math.abs(other[0] - g.x) - 4) < 0.01f) other[0] = g.x;
                if (g.hand == 0) s.lh = at;
                else s.rh = at;
                // The hand that left a matched hold leaves the other in the middle of it.
                float[] left = g.hand == 0 ? now.lh : now.rh;
                if (other != null && left != null && !match && Math.abs(left[1] - other[1]) < 1 && Math.abs(Math.abs(left[0] - other[0]) - 8) < 0.01f) {
                    float[] mid = {(left[0] + other[0]) / 2, other[1]};
                    if (g.hand == 0) s.rh = mid;
                    else s.lh = mid;
                }
            }
            // A move so big that both holds can't be held: it lets go of the one behind and hangs from the new one.
            if (g.hand != 2 && s.lh != null && s.rh != null && dist(s.lh, s.rh[0], s.rh[1]) > (shoulder + 2 * arm) * REACH) {
                if (g.hand == 0) s.rh = null;
                else s.lh = null;
            }
            feet(s, now, holds, kicker, Integer.MAX_VALUE);
            out.add(s);
            now = s;
        }
        // A hand that is on nothing remembers the hold it held last.
        float[] lastL = null, lastR = null;
        for (Stance s : out) {
            if (s.lh != null) lastL = s.lh;
            else s.lo = lastL;
            if (s.rh != null) lastR = s.rh;
            else s.ro = lastR;
        }
        // A hand that is on nothing is on its way to the hold it takes next.
        float[] nextL = null, nextR = null;
        for (int i = out.size() - 1; i >= 0; i--) {
            Stance s = out.get(i);
            if (s.lh == null) s.la = nextL;
            else nextL = s.lh;
            if (s.rh == null) s.ra = nextR;
            else nextR = s.rh;
        }
        for (int i = 1; i < out.size(); i++) via(out.get(i - 1), out.get(i));
        return out;
    }

    private static boolean same(float[] a, float[] b) {
        return a == b || a != null && b != null && a[0] == b[0] && a[1] == b[1];
    }

    /**
     * The stance a move goes through. Going up or across, the hand goes first: the feet stay on their
     * holds, the legs push the body up straight, and only when the hand has caught do the
     * feet step up. Going down the feet go first. A foot whose hold is out of reach on the way comes off there.
     */
    private Stance via(Stance a, Stance b) {
        if (b.whence == a && b.via != null) return b.via;
        boolean down = b.sy > a.sy + 0.05f * cm;
        Stance feet = down ? b : a, best = null;
        float least = Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            if ((k & 1) != 0 && feet.lf == null || (k & 2) != 0 && feet.rf == null) continue;
            Stance t = new Stance();
            t.lh = down ? a.lh : b.lh;
            t.rh = down ? a.rh : b.rh;
            if ((k & 1) == 0) t.lf = feet.lf;
            if ((k & 2) == 0) t.rf = feet.rf;
            settle(t);
            float score = t.cost + footing(t);
            if (best == null || score < least) {
                least = score;
                best = t;
            }
        }
        b.feetFirst = down;
        b.via = best;
        b.whence = a;
        return best;
    }

    /** On a climb that goes on, the feet choose among this many holds at most (every pair of them is tried). */
    private static final int LIVE_SPOTS = 10;

    /**
     * One more stance of a climb that comes hold by hold (an endless route): the hands are
     * given, the feet are worked out as in climb() from what may be stood on.
     *
     * @param before the stance it comes from; null at the start
     * @param lh     the hold under the left hand, {x, y}; null when that hand is on nothing
     * @param holds  what the feet may stand on: the holds lit for them, or every hold of the wall
     * @param keep   with no hold to stand on, the feet stay on the holds they have (a route that lights the feet's holds)
     */
    Stance step(Stance before, float[] lh, float[] rh, float[][] holds, float[][] kicker, boolean keep) {
        Stance s = new Stance();
        s.lh = lh;
        s.rh = rh;
        if (lh != null && rh != null && Math.abs(lh[0] - rh[0]) < 1 && Math.abs(lh[1] - rh[1]) < 1) {
            // Two hands on one hold sit side by side.
            s.lh = new float[]{lh[0] - 4, lh[1]};
            s.rh = new float[]{rh[0] + 4, rh[1]};
        }
        float[][] from = holds;
        if (keep && before != null && (holds == null || holds.length == 0)) {
            // No hold is lit for the feet just now: they stay where they are, while they still reach.
            List<float[]> stay = new ArrayList<>();
            if (before.lf != null && before.lk < 0) stay.add(before.lf);
            if (before.rf != null && before.rk < 0) stay.add(before.rf);
            from = stay.toArray(new float[0][]);
        }
        feet(s, before == null ? new Stance() : before, from, kicker, LIVE_SPOTS);
        if (keep && before != null && s.feet() == 0 && (before.lk >= 0 || before.rk >= 0) && (kicker == null || kicker.length == 0)) {
            // Nothing that is lit can be stood on: then the feet don't leave the kicker for nothing.
            List<float[]> stay = new ArrayList<>();
            int[] stood = new int[2];
            for (int k = 0; k < 2; k++) {
                int at = k == 0 ? before.lk : before.rk;
                float[] f = k == 0 ? before.lf : before.rf;
                if (f == null || at < 0) continue;
                stood[stay.size()] = at;
                stay.add(f);
            }
            feet(s, before, null, stay.toArray(new float[0][]), LIVE_SPOTS);
            if (s.lk >= 0) s.lk = stood[s.lk];
            if (s.rk >= 0) s.rk = stood[s.rk];
        }
        if (before != null) via(before, s);
        return s;
    }

    /** How well a hold lies for a foot, before any is tried: less is better. The holds stood on now come first. */
    private static float rank(float[] f, Stance was, float wantX, float wantY, float half) {
        if (f == was.lf || f == was.rf) return -1;
        float dx = Math.max(0, Math.abs(f[0] - wantX) - half), dy = f[1] - wantY;
        return dx * dx + dy * dy;
    }

    /**
     * Picks the footholds for these hands: the pair, the one or none that the body hangs best from.
     *
     * @param most of the holds in reach, how many are tried at most
     */
    private void feet(Stance s, Stance before, float[][] holds, float[][] kicker, int most) {
        s.floor = before.floor;
        if (kicker != null && kicker.length > 0) {
            // The kicker stands on the floor.
            s.floor = -Float.MAX_VALUE;
            for (float[] f : kicker) s.floor = Math.max(s.floor, f[1] + 6);
        }
        float low = -Float.MAX_VALUE, top = Float.MAX_VALUE, handX = 0;
        int hands = 0;
        for (int k = 0; k < 2; k++) {
            float[] h = k == 0 ? s.lh : s.rh;
            if (h == null) continue;
            low = Math.max(low, h[1]);
            top = Math.min(top, h[1]);
            handX += h[0];
            hands++;
        }
        if (hands == 0) return;
        handX /= hands;
        // What a foot could stand on: under the lower hand, and not out of all reach.
        List<float[]> spots = new ArrayList<>();
        List<Integer> kick = new ArrayList<>();
        float deepest = top + (arm + back + leg) * 1.02f, wide = arm + leg;
        for (int pass = 0; pass < 2; pass++) {
            float[][] from = pass == 0 ? holds : kicker;
            if (from == null) continue;
            for (int i = 0; i < from.length; i++) {
                float[] f = from[i];
                if (f[1] < low + 28 || f[1] > deepest || Math.abs(f[0] - handX) > wide) continue;
                spots.add(f);
                kick.add(pass == 0 ? -1 : i);
            }
        }
        if (spots.size() > most) {
            // Too many to try every pair (any feet on an endless climb: the whole wall). Kept are
            // the holds it stands on now, and those nearest to where the feet hang best.
            final float wantX = handX, wantY = top + 0.9f * arm + back + 0.6f * leg, half = 0.3f * leg;
            final List<float[]> all = spots;
            final Stance was = before;
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) order.add(i);
            java.util.Collections.sort(order, (p, q) -> Float.compare(rank(all.get(p), was, wantX, wantY, half),
                    rank(all.get(q), was, wantX, wantY, half)));
            List<float[]> nearSpots = new ArrayList<>();
            List<Integer> nearKick = new ArrayList<>();
            for (int i = 0; i < most; i++) {
                nearSpots.add(spots.get(order.get(i)));
                nearKick.add(kick.get(order.get(i)));
            }
            spots = nearSpots;
            kick = nearKick;
        }
        Stance best = null;
        float bestScore = Float.MAX_VALUE;
        Stance t = new Stance();
        t.lh = s.lh;
        t.rh = s.rh;
        int n = spots.size();
        for (int i = -1; i < n; i++) {
            for (int j = i; j < n; j++) {
                if (i >= 0 && j == i) continue;
                float[] a = i < 0 ? null : spots.get(i), b = j < 0 ? null : spots.get(j);
                int ka = i < 0 ? -1 : kick.get(i), kb = j < 0 ? -1 : kick.get(j);
                if (a != null && b != null && a[0] > b[0]) {
                    float[] sw = a;
                    a = b;
                    b = sw;
                    int ks = ka;
                    ka = kb;
                    kb = ks;
                } else if (a == null && b != null && b[0] < handX) {
                    a = b;
                    b = null;
                    ka = kb;
                    kb = -1;
                }
                t.lf = a;
                t.rf = b;
                t.lk = ka;
                t.rk = kb;
                float kept = (a != null && a == before.lf ? KEPT : 0) + (b != null && b == before.rf ? KEPT : 0);
                settle(t, false);
                if (!natural(t, 0) || !natural(t, 1)) {
                    // Pulled up until both knees are natural it hangs worse than this: only worth a try if this could win.
                    if (t.cost + missing(t) - kept >= bestScore) continue;
                    settle(t, true);
                }
                float score = t.cost + footing(t) - kept;
                float hy = t.sy + (float) Math.cos(t.lean) * back;
                for (int k = 0; k < 2; k++) {
                    float[] f = k == 0 ? a : b;
                    // A foot above the hips is a high step: possible, not liked.
                    if (f != null && f[1] < hy) score += 0.25f * (hy - f[1]) * (hy - f[1]);
                }
                if (a != null && b != null) {
                    float apart = b[0] - a[0], split = leg * 1.25f;
                    if (apart > split) score += 0.06f * (apart - split) * (apart - split);
                }
                if (score < bestScore) {
                    bestScore = score;
                    best = t.copy();
                }
            }
        }
        if (best == null) {
            settle(s);
            return;
        }
        s.lf = best.lf;
        s.rf = best.rf;
        s.lk = best.lk;
        s.rk = best.rk;
        s.sx = best.sx;
        s.sy = best.sy;
        s.lean = best.lean;
        s.cost = best.cost;
    }

    private static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static float part(float t, float from, float len) {
        return Math.max(0, Math.min(1, (t - from) / len));
    }

    /** Where a foot is when it is on nothing: the leg hangs straight down from its hip, swinging a little; near the floor the foot is on it. */
    private void loose(float sx, float sy, float lean, float floor, int side, float time, float[] out) {
        float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean);
        out[0] = sx + dx * back + dy * hip * 0.5f * side + 2.5f * (float) Math.sin(time * 1.9f + side);
        out[1] = Math.min(floor, sy + dy * back - dx * hip * 0.5f * side + leg * 0.985f);
    }

    /** A leg that swings about its hip from one place of the foot to another; m goes from 0 to 1. */
    private void swing(float[] from, float[] to, float m, float sx, float sy, float lean, int side, float[] out) {
        float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean);
        float jx = sx + dx * back + dy * hip * 0.5f * side, jy = sy + dy * back - dx * hip * 0.5f * side;
        float ax = from[0] - jx, ay = from[1] - jy, bx = to[0] - jx, by = to[1] - jy;
        float w = lerp((float) Math.atan2(ax, ay), (float) Math.atan2(bx, by), m);      // 0 is straight down
        float r = lerp((float) Math.sqrt(ax * ax + ay * ay), (float) Math.sqrt(bx * bx + by * by), m);
        out[0] = jx + (float) Math.sin(w) * r;
        out[1] = jy + (float) Math.cos(w) * r;
    }

    /** The part of the way from one stance to the next after which a foot that lets go is off its hold: as soon as the leg doesn't reach it any more. */
    private float comesOff(Stance s, Stance e, float[] hold, int side) {
        for (float u = 0; u < 0.45f; u += 0.05f) {
            float m = ease(u), lean = lerp(s.lean, e.lean, m), dx = (float) Math.sin(lean), dy = (float) Math.cos(lean);
            float jx = lerp(s.sx, e.sx, m) + dx * back + dy * hip * 0.5f * side, jy = lerp(s.sy, e.sy, m) + dy * back - dx * hip * 0.5f * side;
            if (dist(hold, jx, jy) > leg * REACH) return u;
        }
        return 0.45f;
    }

    /**
     * Where a hand is when it is on nothing. It does not hang: it is held up towards the hold it
     * takes next, the arm not yet straight; with no such hold it is up beside the shoulder, ready.
     */
    private void idle(Stance s, int side, float[] out) {
        float jx = s.sx + side * shoulder * 0.5f, jy = s.sy;
        float[] old = side < 0 ? s.lo : s.ro;
        if (old != null) {
            // It has just let go: the arm is still straight towards the hold it left.
            float px = (float) Math.cos(s.lean), py = -(float) Math.sin(s.lean);
            float ox = s.sx + px * shoulder * side * 0.5f, oy = s.sy + py * shoulder * side * 0.5f;
            float dx = old[0] - ox, dy = old[1] - oy, d = (float) Math.sqrt(dx * dx + dy * dy), r = Math.min(d, arm * REACH);
            if (d > 1) {
                out[0] = ox + dx / d * r;
                out[1] = oy + dy / d * r;
                return;
            }
        }
        float[] aim = side < 0 ? s.la : s.ra;
        if (aim != null) {
            float dx = aim[0] - jx, dy = aim[1] - jy, d = (float) Math.sqrt(dx * dx + dy * dy), r = Math.min(d * 0.8f, arm * 0.74f);
            if (d > 1) {
                out[0] = jx + dx / d * r;
                out[1] = jy + dy / d * r;
                return;
            }
        }
        out[0] = jx + side * arm * 0.42f;
        out[1] = jy - arm * 0.2f;
    }

    /**
     * The figure on the wall, on the way from one stance to the next.
     *
     * @param t    0 in the first stance, 1 in the second. Going up the hand goes first, the legs pushing, and the
     *             feet step up after it; going down the feet go first.
     * @param time seconds, for the swing of a foot that hangs
     */
    Pose pose(Stance a, Stance b, float t, float time) {
        Pose p = new Pose();
        p.back = true;
        p.toes = true;
        // A really big move: the legs push until they are straight, then the feet come off the wall and swing under the
        // body, which hangs from the hand that stays (from nothing, when both hands go); after the catch the
        // feet find their holds again.
        boolean big = a != b && big(a, b);
        // Else the move has two halves: the hand's and the feet's. Where only one of them moves it has all the time.
        Stance mid = a == b || big ? null : via(a, b);
        boolean down = mid != null && b.feetFirst;
        boolean handsStay = same(a.lh, b.lh) && same(a.rh, b.rh), feetStay = same(a.lf, b.lf) && same(a.rf, b.rf);
        float half = mid == null || (down ? handsStay : feetStay) ? 1 : (down ? feetStay : handsStay) ? 0 : down ? 0.48f : 0.55f;
        float first = half <= 0 ? 1 : Math.min(1, t / half), second = half >= 1 ? 0 : part(t, half, 1 - half);
        Stance s0 = a, s1 = b;
        float e = ease(t);
        if (mid != null && half > 0 && half < 1) {
            if (t < half) {
                s1 = mid;
                e = ease(first);
            } else {
                s0 = mid;
                e = ease(second);
            }
        }
        float sx = lerp(s0.sx, s1.sx, e), sy = lerp(s0.sy, s1.sy, e), lean = lerp(s0.lean, s1.lean, e);
        float handT = down ? half <= 0 ? t : second : half <= 0 ? 1 : first;
        // The feet: from the holds they have in one stance (or none) to those of the next, by way of the stance between.
        float footT = s0 == mid ? second : s1 == mid ? first : t;
        float trailX = 0, trailY = 0;
        if (big) {
            float bx = b.sx - a.sx, by = b.sy - a.sy, d = (float) Math.sqrt(bx * bx + by * by);
            if (d > 1) {
                // The legs trail behind the way the body goes.
                float swing = 0.09f * cm * (float) Math.sin(Math.PI * part(t, 0.3f, 0.7f));
                trailX = bx / d * swing;
                trailY = by / d * swing;
            }
        }
        float[][] limbs = new float[4][2];      // left hand, right hand, left foot, right foot
        boolean[] planted = new boolean[4];
        float[] holds = {1, 1, 1, 1};           // how much a hand or foot that is planted still holds the body: it lets go over a moment
        float[][] anchor = new float[4][];      // the hold it does that from
        float[] gone = new float[4];            // how far each foot is on its way
        float[][] late = new float[2][];
        float[] from = new float[2], to = new float[2], free = new float[2];
        for (int k = 0; k < 4; k++) {
            float[] ha = k == 0 ? a.lh : k == 1 ? a.rh : k == 2 ? a.lf : a.rf, hb = k == 0 ? b.lh : k == 1 ? b.rh : k == 2 ? b.lf : b.rf;
            int side = k % 2 == 0 ? -1 : 1;
            boolean hand = k < 2, stays = ha != null && hb != null && same(ha, hb);
            if (!hand) {
                // The feet are placed below, once the body is. Here: whether a foot holds the body.
                float m;
                if (big) {
                    m = stays ? 1 : t < 0.34f ? 0 : t >= 1 ? 1 : 0.5f;
                } else {
                    ha = k == 2 ? s0.lf : s0.rf;
                    hb = k == 2 ? s1.lf : s1.rf;
                    if (ha != null && hb == null) {
                        // It lets go: the leg swings down from there.
                        float off = comesOff(s0, s1, ha, side);
                        m = part(footT, off, 1 - off);
                    } else {
                        // From hanging to a hold: the body goes up first, or the hold would still be beside the hip.
                        m = same(ha, hb) ? 1 : ha == null ? part(footT, k == 2 ? 0.25f : 0.4f, 0.6f) : part(footT, k == 2 ? 0f : 0.38f, 0.62f);
                    }
                }
                gone[k] = m;
                float[] at = m <= 0 ? ha : m >= 1 ? hb : null;
                if (stays && big && t > 0.34f && t < 1) at = null;
                if (at != null) {
                    limbs[k][0] = at[0];
                    limbs[k][1] = at[1];
                    planted[k] = !(big && t > 0.05f && t < 1);
                } else if (!big && ha != null && hb != null && m < 0.4f) {
                    planted[k] = true;
                    holds[k] = 1 - (float) Math.pow(ease(m / 0.4f), 1 / 6.0);
                    anchor[k] = ha;
                }
                continue;
            }
            if (ha != null) {
                from[0] = ha[0];
                from[1] = ha[1];
            } else idle(a, side, from);
            if (hb != null) {
                to[0] = hb[0];
                to[1] = hb[1];
            } else idle(b, side, to);
            if (ha != null && hb == null) {
                // A hand that must let go keeps its hold while its arm reaches it, straightening as the body
                // goes; where it is then is worked out below, once the body is placed.
                limbs[k][0] = ha[0];
                limbs[k][1] = ha[1];
                late[k] = ha;
                continue;
            }
            float m = stays ? 1 : big ? part(t, 0.3f, 0.5f) : part(handT, 0.3f, 0.66f);
            float me = ease(m);
            limbs[k][0] = from[0] + (to[0] - from[0]) * me;
            limbs[k][1] = from[1] + (to[1] - from[1]) * me - (stays || ha == null && hb == null ? 0 : 9 * (float) Math.sin(Math.PI * m));
            planted[k] = stays || (m >= 1 && hb != null) || (m <= 0 && ha != null);
            if (!planted[k] && ha != null && m < 0.3f) {
                planted[k] = true;
                holds[k] = 1 - (float) Math.pow(ease(m / 0.3f), 1 / 6.0);
                anchor[k] = ha;
            }
        }
        // Between two stances the body may be where a hand or foot that is on its hold can't follow: it gives way.
        for (int round = 0; round < 6; round++) {
            float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean), px = dy, py = -dx;
            for (int k = 3; k >= 0; k--) {
                if (!planted[k]) continue;
                boolean hand = k < 2;
                float side = k % 2 == 0 ? -0.5f : 0.5f, w = hand ? shoulder : hip, len = (hand ? arm : leg) * 0.995f;
                float jx = sx + (hand ? 0 : dx * back) + px * w * side, jy = sy + (hand ? 0 : dy * back) + py * w * side;
                float[] on = anchor[k] != null ? anchor[k] : limbs[k];
                float lx = on[0] - jx, ly = on[1] - jy, d = (float) Math.sqrt(lx * lx + ly * ly);
                if (d > len) {
                    float pull = (d - len) / d * holds[k] * (hand ? 1 : 0.6f);
                    sx += lx * pull;
                    sy += ly * pull;
                }
            }
        }
        for (int k = 0; k < 2; k++) {
            // Still in reach: the hand is on its hold, the arm straight or nearly. Out of reach: it has let go,
            // and the arm stays straight towards the hold.
            if (late[k] != null) towards(late[k], sx, sy, lean, k, limbs[k]);
        }
        for (int k = 2; k < 4; k++) {
            Stance f0 = big ? a : s0, f1 = big ? b : s1;
            float[] ha = k == 2 ? f0.lf : f0.rf, hb = k == 2 ? f1.lf : f1.rf;
            int side = k == 2 ? -1 : 1;
            loose(sx, sy, lean, b.floor, side, time, free);
            // The hold it leaves: the foot stays on it, or, out of reach, comes off with the leg still straight towards it.
            if (ha != null) towards(ha, sx, sy, lean, k, from);
            else loose(sx, sy, lean, b.floor, side, time, from);
            if (hb != null) towards(hb, sx, sy, lean, k, to);
            else loose(sx, sy, lean, b.floor, side, time, to);
            if (big) {
                float up = ease(part(t, 0.34f, 0.26f)), land = ease(part(t, 0.8f, 0.2f));
                swing(from, free, up, sx, sy, lean, side, from);
                from[0] -= trailX * up;
                from[1] -= trailY * up;
                limbs[k][0] = lerp(from[0], to[0], land);
                limbs[k][1] = lerp(from[1], to[1], land);
                continue;
            }
            float me = ease(gone[k]);
            if (hb == null) {
                swing(from, to, me, sx, sy, lean, side, limbs[k]);
                continue;
            }
            limbs[k][0] = lerp(from[0], to[0], me);
            limbs[k][1] = lerp(from[1], to[1], me) - (same(ha, hb) ? 0 : 6 * (float) Math.sin(Math.PI * gone[k]));
        }
        return frame(p, sx, sy, lean, limbs, time);
    }

    /** Where a hand (0, 1) or foot (2, 3) is that goes for a hold: on it, or as near as the straight limb comes from where the body is. */
    private void towards(float[] hold, float sx, float sy, float lean, int k, float[] out) {
        float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean), side = k % 2 == 0 ? -0.5f : 0.5f, w = k < 2 ? shoulder : hip;
        float jx = sx + (k < 2 ? 0 : dx * back) + dy * w * side, jy = sy + (k < 2 ? 0 : dy * back) - dx * w * side;
        float lx = hold[0] - jx, ly = hold[1] - jy, d = (float) Math.sqrt(lx * lx + ly * ly), r = (k < 2 ? arm * REACH : leg * 0.997f);
        out[0] = hold[0];
        out[1] = hold[1];
        if (d <= r) return;
        out[0] = jx + lx / d * r;
        out[1] = jy + ly / d * r;
    }

    /** A move is "really big" when a hand goes this much of the coach's height from one hold to the next. */
    static final float BIG_REACH = 0.7f;

    /**
     * Whether the move from one stance to the next is so big that the feet cut loose for it: a
     * hand goes very far, or a hand has to let go of its hold because both can't be held.
     */
    boolean big(Stance a, Stance b) {
        float far = 0;
        boolean letGo = false;
        for (int k = 0; k < 2; k++) {
            float[] ha = k == 0 ? a.lh : a.rh, hb = k == 0 ? b.lh : b.rh;
            if (ha != null && hb != null) far = Math.max(far, dist(ha, hb[0], hb[1]));
            if (ha != null && hb == null) letGo = true;
        }
        return letGo || far >= BIG_REACH * cm;
    }

    /** The joints of a figure on the wall: from where the middle of the shoulders is, how the back leans, and where the hands and feet are. */
    private Pose frame(Pose p, float sx, float sy, float lean, float[][] limbs, float time) {
        float dx = (float) Math.sin(lean), dy = (float) Math.cos(lean), px = dy, py = -dx;
        float hx = sx + dx * back, hy = sy + dy * back;
        p.x[SL] = sx - px * shoulder / 2;
        p.y[SL] = sy - py * shoulder / 2;
        p.x[SR] = sx + px * shoulder / 2;
        p.y[SR] = sy + py * shoulder / 2;
        p.x[PL] = hx - px * hip / 2;
        p.y[PL] = hy - py * hip / 2;
        p.x[PR] = hx + px * hip / 2;
        p.y[PR] = hy + py * hip / 2;
        // On a steep wall the elbow hangs: of the two ways an arm can bend it takes the lower one. With the
        // hand on a hold below the shoulder that keeps the elbow under the shoulder and close to the body,
        // and the arm straightens downwards as the body goes up past the hold.
        limb(p, SL, EL, HL, limbs[0][0], limbs[0][1], upperArm, foreArm, -0.15f, 1f);
        limb(p, SR, ER, HR, limbs[1][0], limbs[1][1], upperArm, foreArm, 0.15f, 1f);
        leg(p, -1, limbs[2][0], limbs[2][1]);
        leg(p, 1, limbs[3][0], limbs[3][1]);
        p.x[HEAD] = sx - dx * (neck + headRy) * 0.9f;
        p.y[HEAD] = sy - dy * (neck + headRy) * 0.9f;
        p.swing = -dx * 14 + 1.5f * (float) Math.sin(time * 2.1f);
        return p;
    }

    /** How far the body goes up the side of the board with each reach of a hand (cm). */
    float sideStep() {
        return 0.14f * cm;
    }

    /** How far beside the board's edge the middle of the body is when it climbs the side (cm). */
    float sideOut() {
        return 0.3f * shoulder;
    }

    /**
     * Climbing the side of the board, seen from behind: the board's edge is the line x = 0, the
     * floor is y = 0. Hands and feet are on the edge; a hand and the foot of the other side go
     * up together, two steps at a time, and the body goes up all the while.
     *
     * @param rise how far the body has gone up (cm)
     * @param out  1 with the body to the right of the edge, -1 to the left
     * @param wave 0 climbing; else 0 to 1 through a wave of the outer hand, hanging on the other
     */
    Pose side(float rise, int out, float wave, float time) {
        Pose p = new Pose();
        p.back = true;
        p.toes = true;
        float s = sideStep(), u = Math.max(0, rise) / s;
        int n = (int) u;
        float f = u - n;
        float w = wave <= 0 ? 0 : ease(Math.min(1, Math.min(wave * 7, (1 - wave) * 7)));
        float lean = out * (0.1f + 0.1f * w);
        float sx = out * sideOut(), sy = -(ankle + leg * 0.93f + Math.max(0, rise)) - (float) Math.cos(lean) * back;
        float[][] limbs = new float[4][2];
        for (int k = 0; k < 4; k++) {
            boolean hand = k < 2, left = k % 2 == 0, even = hand == left;
            int done = even ? (n + 1) / 2 : n / 2;         // the reaches it has made
            boolean moving = (n % 2 == 0) == even;
            float m = !moving ? 0 : ease(hand ? part(f, 0f, 0.6f) : part(f, 0.35f, 0.65f));
            float up = s * (2 * done + (even ? 0 : 1)) + (moving ? 2 * s * m : 0);
            limbs[k][0] = (left ? -1 : 1) * (hand ? 2.5f : 6f) + (moving ? out * 7f * (float) Math.sin(Math.PI * m) : 0);
            limbs[k][1] = -((hand ? ankle + leg * 0.93f + back + arm * 0.36f : ankle) + up);
        }
        if (w > 0) {
            // At the top: it hangs on the inner hand and waves with the outer one.
            int k = out > 0 ? 1 : 0;
            limbs[k][0] = lerp(limbs[k][0], sx + out * (shoulder * 0.5f + arm * 0.6f) + 7f * (float) Math.sin(wave * Math.PI * 9), w);
            limbs[k][1] = lerp(limbs[k][1], sy - arm * 0.62f, w);
        }
        return frame(p, sx, sy, lean, limbs, time);
    }

    // ------------------------------------------------------------------ drawing

    private static void quad(Pen p, float x1, float y1, float x2, float y2, float w1, float w2, int color, float[] q) {
        quad(p, x1, y1, x2, y2, w1, w2, color, q, true);
    }

    /** A limb's piece from one point to another, as wide as w1 there and w2 here; round at its ends, or cut straight at the far one. */
    private static void quad(Pen p, float x1, float y1, float x2, float y2, float w1, float w2, int color, float[] q, boolean round) {
        float dx = x2 - x1, dy = y2 - y1, d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 0.001f) {
            p.dot(x1, y1, Math.max(w1, w2) / 2, color);
            return;
        }
        float nx = -dy / d, ny = dx / d;
        q[0] = x1 + nx * w1 / 2;
        q[1] = y1 + ny * w1 / 2;
        q[2] = x2 + nx * w2 / 2;
        q[3] = y2 + ny * w2 / 2;
        q[4] = x2 - nx * w2 / 2;
        q[5] = y2 - ny * w2 / 2;
        q[6] = x1 - nx * w1 / 2;
        q[7] = y1 - ny * w1 / 2;
        p.shape(q, 4, color);
        p.dot(x1, y1, w1 / 2, color);
        if (round) p.dot(x2, y2, w2 / 2, color);
    }

    /** Points on an oval: from angle a0 to a1 (degrees; 0 right, 90 down, 270 up), into xy from index at. Returns the next index. */
    private static int arc(float[] xy, int at, float cx, float cy, float rx, float ry, float a0, float a1, int n) {
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / n);
            xy[at++] = cx + rx * (float) Math.cos(a);
            xy[at++] = cy + ry * (float) Math.sin(a);
        }
        return at;
    }

    private static void oval(Pen p, float cx, float cy, float rx, float ry, int color, float[] xy) {
        int n = arc(xy, 0, cx, cy, rx, ry, 0, 345, 23);
        p.shape(xy, n / 2, color);
    }

    private static void ring(Pen p, float cx, float cy, float r, float w, int color) {
        float lx = cx + r, ly = cy;
        for (int i = 1; i <= 14; i++) {
            double a = Math.PI * 2 * i / 14;
            float x = cx + r * (float) Math.cos(a), y = cy + r * (float) Math.sin(a);
            p.line(lx, ly, x, y, w, color);
            lx = x;
            ly = y;
        }
    }

    /** Half the body's width at a place down the back (0 the shoulders, 1 the hips). */
    private float half(float f) {
        float s = shoulder / 2 + wArm * 0.3f, c = chest / 2, w = waist / 2, h = hips / 2;
        if (f <= 0) return s;
        if (f < 0.3f) return s + (c - s) * f / 0.3f;
        if (f < 0.72f) return c + (w - c) * (f - 0.3f) / 0.42f;
        if (f < 1) return w + (h - w) * (f - 0.72f) / 0.28f;
        return h * (1 - 0.5f * (f - 1));
    }

    private final float[] xy = new float[160], q = new float[8];

    /** A band of the body between two places down the back, as wide as the body there (times wide), narrowed to "narrow" of it at the top. */
    private void band(Pen p, float scx, float scy, float bx, float by, float len, float f0, float f1, float narrow, float wide, int color, float s) {
        float ax = by, ay = -bx;
        int n = 0;
        int steps = Math.max(2, (int) Math.ceil((f1 - f0) / 0.1f));
        for (int i = 0; i <= steps; i++) {
            float f = f0 + (f1 - f0) * i / steps, w = half(f) * wide * s * (i == 0 ? narrow : 1);
            xy[n++] = scx + bx * len * f + ax * w;
            xy[n++] = scy + by * len * f + ay * w;
        }
        for (int i = steps; i >= 0; i--) {
            float f = f0 + (f1 - f0) * i / steps, w = half(f) * wide * s * (i == 0 ? narrow : 1);
            xy[n++] = scx + bx * len * f - ax * w;
            xy[n++] = scy + by * len * f - ay * w;
        }
        p.shape(xy, n / 2, color);
    }

    /** Both arms, from the shoulders to the hands. */
    private void arms(Pen p, float[] X, float[] Y, float s, int sleeve, boolean back) {
        for (int k = 0; k < 2; k++) {
            int sh = k == 0 ? SL : SR, el = k == 0 ? EL : ER, ha = k == 0 ? HL : HR;
            float wa = wArm * s, wf = wFore * s;
            boolean covered = topStyle == HOODIE;
            p.dot(X[sh], Y[sh], wa * 0.66f, sleeve);
            quad(p, X[sh], Y[sh], X[el], Y[el], wa * (covered ? 1.15f : 1), wa * 0.84f * (covered ? 1.15f : 1), covered ? top : skin, q);
            quad(p, X[el], Y[el], X[ha], Y[ha], wf * (covered ? 1.2f : 1), wf * 0.68f * (covered ? 1.25f : 1), covered ? top : skin, q);
            if (topStyle == TEE) {
                float mx = X[sh] + (X[el] - X[sh]) * 0.45f, my = Y[sh] + (Y[el] - Y[sh]) * 0.45f;
                quad(p, X[sh], Y[sh], mx, my, wa * 1.22f, wa * 1.14f, sleeve, q, false);
            }
            if (has(TATTOOS) && !covered) {
                // Ink: a sleeve of it, darker than the skin, on both parts of the arm.
                int ink = 0x8A2F3B4A;
                float ux = X[sh] + (X[el] - X[sh]) * 0.3f, uy = Y[sh] + (Y[el] - Y[sh]) * 0.3f;
                quad(p, ux, uy, X[sh] + (X[el] - X[sh]) * 0.92f, Y[sh] + (Y[el] - Y[sh]) * 0.92f, wa * 0.92f, wa * 0.8f, ink, q, false);
                float lx = X[el] + (X[ha] - X[el]) * 0.12f, ly = Y[el] + (Y[ha] - Y[el]) * 0.12f;
                quad(p, lx, ly, X[el] + (X[ha] - X[el]) * 0.72f, Y[el] + (Y[ha] - Y[el]) * 0.72f, wf * 0.9f, wf * 0.72f, ink, q, false);
            }
            float hr = 0.024f * cm * s;
            p.dot(X[ha], Y[ha], hr, covered ? skin : skin);
            if (back) p.dot(X[ha], Y[ha], hr * 0.62f, 0xD8FFFFFF);          // chalk
        }
    }

    /**
     * Draws the figure.
     *
     * @param ox, oy where the pose's (0, 0) is
     * @param s      pixels to a centimetre
     */
    void draw(Pen p, Pose q0, float ox, float oy, float s) {
        float[] X = new float[JOINTS], Y = new float[JOINTS];
        for (int i = 0; i < JOINTS; i++) {
            X[i] = ox + q0.x[i] * s;
            Y[i] = oy + q0.y[i] * s;
        }
        final boolean back = q0.back;
        float scx = (X[SL] + X[SR]) / 2, scy = (Y[SL] + Y[SR]) / 2, hcx = (X[PL] + X[PR]) / 2, hcy = (Y[PL] + Y[PR]) / 2;
        float bx = hcx - scx, by = hcy - scy, len = (float) Math.sqrt(bx * bx + by * by);
        if (len < 0.001f) len = 0.001f;
        bx /= len;
        by /= len;
        float hx = X[HEAD], hy = Y[HEAD], rx = headRx * s, ry = headRy * s;
        int cloth = bottom, dark = 0xFF1B1B1F, skinDark = shade(skin, 0.82f);
        int sleeve = topStyle == TEE || topStyle == HOODIE ? top : skin;
        boolean beanie = has(BEANIE), hood = hairStyle == HOOD;

        // Long hair that hangs behind the shoulders, seen from the front.
        if (!back) {
            if (hood) oval(p, hx, hy - ry * 0.05f, rx * 1.34f, ry * 1.3f, shade(top, 0.8f), xy);
            if (hairStyle == DREADS) {
                for (int i = 0; i < 7; i++) {
                    float fx = hx + rx * (-1.1f + 0.37f * i);
                    rope(p, fx, hy - ry * 0.2f, fx + (i - 3) * rx * 0.14f + q0.swing * s * 0.6f, hy + ry * (1.75f + 0.22f * (i % 3)), rx * 0.17f, shade(hair, i % 2 == 0 ? 0.78f : 0.9f));
                }
            }
        }

        // Legs.
        for (int k = 0; k < 2; k++) {
            int hipJ = k == 0 ? PL : PR, knee = k == 0 ? KL : KR, foot = k == 0 ? FL : FR;
            boolean bare = bottomStyle == SHORTS;
            float wt = wThigh * s, wc = wCalf * s, loose = bottomStyle == TROUSERS ? 1.16f : 1f;
            quad(p, X[hipJ], Y[hipJ], X[knee], Y[knee], wt * loose, wt * 0.74f * loose, bare ? skin : cloth, q);
            quad(p, X[knee], Y[knee], X[foot], Y[foot], wc * loose, wc * 0.6f * loose, bare ? skin : cloth, q);
            if (bare) {
                float mx = X[hipJ] + (X[knee] - X[hipJ]) * 0.58f, my = Y[hipJ] + (Y[knee] - Y[hipJ]) * 0.58f;
                quad(p, X[hipJ], Y[hipJ], mx, my, wt * 1.16f, wt * 1.06f, cloth, q, false);
            }
            // The shoe.
            float fx = X[foot], fy = Y[foot];
            if (q0.toes) {
                float dx = X[foot] - X[knee], dy = Y[foot] - Y[knee], d = (float) Math.sqrt(dx * dx + dy * dy) + 0.001f;
                dx /= d;
                dy /= d;
                quad(p, fx - dx * 0.035f * cm * s, fy - dy * 0.035f * cm * s, fx + dx * 0.012f * cm * s, fy + dy * 0.012f * cm * s, 0.05f * cm * s, 0.038f * cm * s, shoe, q);
                p.line(fx - dx * 0.012f * cm * s, fy - dy * 0.012f * cm * s, fx - dx * 0.012f * cm * s, fy - dy * 0.012f * cm * s, 0.02f * cm * s, accent);
            } else {
                float outX = (k == 0 ? -1 : 1) * 0.028f * cm * s;
                quad(p, fx - outX * 0.3f, fy + ankle * s * 0.45f, fx + outX, fy + ankle * s * 0.62f, 0.046f * cm * s, 0.04f * cm * s, shoe, q);
            }
        }

        // On the wall the arms reach in front of the climber: seen from behind, the body hides
        // the part of an arm that crosses it.
        if (back) arms(p, X, Y, s, sleeve, true);

        // The body.
        int body = topStyle == BARE || topStyle == TANK ? skin : top;
        band(p, scx, scy, bx, by, len, -0.045f, 1.0f, 0.86f, 1, body, s);
        if (topStyle == TANK) band(p, scx, scy, bx, by, len, -0.03f, 1.0f, 0.5f, 0.97f, top, s);
        if (topStyle == TANK) {
            // The arm holes: skin at the shoulders.
            p.dot(X[SL], Y[SL], wArm * 0.62f * s, skin);
            p.dot(X[SR], Y[SR], wArm * 0.62f * s, skin);
        }
        if (has(STRIPE)) band(p, scx, scy, bx, by, len, 0.3f, 0.44f, 1, 0.97f, 0xFFF4F4F4, s);
        float ax = by, ay = -bx;
        if (topStyle == BARE) {
            if (back) {
                p.line(scx + bx * len * 0.06f, scy + by * len * 0.06f, scx + bx * len * 0.78f, scy + by * len * 0.78f, 0.006f * cm * s, alpha(skinDark, 150));
                for (int k = -1; k <= 1; k += 2) {
                    float mx = scx + bx * len * 0.2f + ax * chest * 0.26f * s * k, my = scy + by * len * 0.2f + ay * chest * 0.26f * s * k;
                    p.line(mx, my, mx + bx * len * 0.16f - ax * chest * 0.05f * s * k, my + by * len * 0.16f - ay * chest * 0.05f * s * k, 0.006f * cm * s, alpha(skinDark, 120));
                }
            } else {
                for (int k = -1; k <= 1; k += 2) {
                    float mx = scx + bx * len * 0.3f, my = scy + by * len * 0.3f;
                    p.line(mx + ax * chest * 0.06f * s * k, my + ay * chest * 0.06f * s * k, mx + ax * chest * 0.36f * s * k - bx * len * 0.03f, my + ay * chest * 0.36f * s * k - by * len * 0.03f,
                            0.007f * cm * s, alpha(skinDark, 170));
                }
                if (muscle >= 4) {
                    p.line(scx + bx * len * 0.36f, scy + by * len * 0.36f, scx + bx * len * 0.74f, scy + by * len * 0.74f, 0.005f * cm * s, alpha(skinDark, 130));
                    for (int i = 0; i < 3; i++) {
                        float f = 0.46f + 0.1f * i, mx = scx + bx * len * f, my = scy + by * len * f;
                        p.line(mx - ax * waist * 0.2f * s, my - ay * waist * 0.2f * s, mx + ax * waist * 0.2f * s, my + ay * waist * 0.2f * s, 0.004f * cm * s, alpha(skinDark, 110));
                    }
                }
            }
        }
        // The trousers' top.
        band(p, scx, scy, bx, by, len, 0.8f, 1.1f, 1, 1.03f, cloth, s);
        if (hood && !back) {
            // A ravioli on the hoodie.
            float mx = scx + bx * len * 0.36f, my = scy + by * len * 0.36f, side = 0.045f * cm * s;
            for (int k = 0; k < 2; k++) {
                float r = side * (k == 0 ? 1 : 0.62f);
                xy[0] = mx - ax * r - bx * r;
                xy[1] = my - ay * r - by * r;
                xy[2] = mx + ax * r - bx * r;
                xy[3] = my + ay * r - by * r;
                xy[4] = mx + ax * r + bx * r;
                xy[5] = my + ay * r + by * r;
                xy[6] = mx - ax * r + bx * r;
                xy[7] = my - ay * r + by * r;
                p.shape(xy, 4, k == 0 ? 0xFFF2DFA8 : 0xFFE3C777);
            }
        }
        if (back) {
            // The chalk bag.
            float mx = scx + bx * len * 1.02f, my = scy + by * len * 1.02f;
            oval(p, mx, my, 0.034f * cm * s, 0.042f * cm * s, accent, xy);
            oval(p, mx, my - 0.03f * cm * s, 0.034f * cm * s, 0.014f * cm * s, shade(accent, 1.45f), xy);
        }

        // Arms: over the body when it faces us.
        if (!back) arms(p, X, Y, s, sleeve, false);

        // A woman's long hair comes forward over the shoulder.
        if (!back && hairStyle == PONYTAIL) quad(p, hx + rx * 0.55f, hy - ry * 0.3f, hx + rx * 1.05f + q0.swing * s, hy + ry * 3.0f, rx * 0.95f, rx * 0.3f, shade(hair, 0.9f), q);
        if (!back && hairStyle == BRAID) braid(p, hx + rx * 0.6f, hy - ry * 0.2f, hx + rx * 1.0f + q0.swing * s, hy + ry * 3.4f, rx * 1.25f, shade(hair, 0.9f));

        // Neck and head.
        quad(p, scx - bx * len * 0.02f, scy - by * len * 0.02f, hx + bx * ry * 0.6f, hy + by * ry * 0.6f, 0.062f * cm * s, 0.052f * cm * s, shade(skin, 0.93f), q);
        if (back && hood) {
            oval(p, hx, hy, rx * 1.3f, ry * 1.26f, top, xy);
            p.line(hx, hy - ry * 1.1f, hx, hy + ry * 0.9f, rx * 0.07f, shade(top, 0.75f));
            return;
        }
        if (!back) {
            p.dot(hx - rx * 0.98f, hy + ry * 0.06f, rx * 0.2f, skinDark);
            p.dot(hx + rx * 0.98f, hy + ry * 0.06f, rx * 0.2f, skinDark);
        }
        oval(p, hx, hy, rx, ry, skin, xy);
        if (back) {
            p.dot(hx - rx * 0.98f, hy + ry * 0.1f, rx * 0.18f, skinDark);
            p.dot(hx + rx * 0.98f, hy + ry * 0.1f, rx * 0.18f, skinDark);
            backHair(p, q0, hx, hy, rx, ry, s);
            return;
        }
        // The face.
        if (has(BEARD) || has(STUBBLE)) {
            boolean full = has(BEARD);
            int n = arc(xy, 0, hx, hy, rx * 1.0f, ry * 1.0f, 12, 168, 14);
            n = arc(xy, n, hx, hy + ry * (full ? 0.02f : 0.1f), rx * (full ? 0.6f : 0.74f), ry * (full ? 0.5f : 0.68f), 165, 15, 12);
            p.shape(xy, n / 2, full ? alpha(shade(hair, 1.25f), 235) : alpha(hair, 62));
            if (full) p.line(hx - rx * 0.3f, hy + ry * 0.36f, hx + rx * 0.3f, hy + ry * 0.36f, rx * 0.16f, alpha(shade(hair, 1.25f), 235));
        }
        if (has(MASK)) {
            int n = arc(xy, 0, hx, hy, rx * 1.0f, ry * 1.0f, 2, 178, 14);
            p.shape(xy, n / 2, 0xFF26262B);
        }
        float ex = rx * 0.4f, ey = hy - ry * 0.08f;
        if (has(SHADES)) {
            oval(p, hx - ex, ey, rx * 0.32f, ry * 0.19f, dark, xy);
            oval(p, hx + ex, ey, rx * 0.32f, ry * 0.19f, dark, xy);
            p.line(hx - ex, ey - ry * 0.05f, hx + ex, ey - ry * 0.05f, rx * 0.09f, dark);
        } else {
            float er = rx * 0.105f;
            p.dot(hx - ex, ey, er, dark);
            p.dot(hx + ex, ey, er, dark);
            float lift = q0.mouth == 2 ? ry * 0.1f : 0;
            p.line(hx - ex - rx * 0.2f, ey - ry * 0.24f - lift, hx - ex + rx * 0.18f, ey - ry * 0.26f + lift * 0.3f, rx * 0.075f, shade(hair, 0.75f));
            p.line(hx + ex - rx * 0.18f, ey - ry * 0.26f + lift * 0.3f, hx + ex + rx * 0.2f, ey - ry * 0.24f - lift, rx * 0.075f, shade(hair, 0.75f));
            if (has(GLASSES)) {
                ring(p, hx - ex, ey, rx * 0.3f, rx * 0.07f, dark);
                ring(p, hx + ex, ey, rx * 0.3f, rx * 0.07f, dark);
                p.line(hx - ex + rx * 0.3f, ey, hx + ex - rx * 0.3f, ey, rx * 0.07f, dark);
            }
        }
        if (!has(MASK)) {
            float my = hy + ry * 0.5f;
            if (q0.mouth == 0) {
                p.line(hx - rx * 0.3f, my - ry * 0.07f, hx, my + ry * 0.03f, rx * 0.085f, 0xFF7C3B2E);
                p.line(hx, my + ry * 0.03f, hx + rx * 0.3f, my - ry * 0.07f, rx * 0.085f, 0xFF7C3B2E);
            } else if (q0.mouth == 1) {
                oval(p, hx, my, rx * 0.22f, ry * (0.07f + 0.13f * q0.open), 0xFF5A1D1D, xy);
            } else {
                oval(p, hx, my + ry * 0.04f, rx * 0.3f, ry * 0.27f, 0xFF5A1D1D, xy);
                oval(p, hx, my - ry * 0.11f, rx * 0.22f, ry * 0.06f, 0xFFF4F4F4, xy);
            }
        }
        frontHair(p, hx, hy, rx, ry);
    }

    /** A cap of hair (or a hat): from the outline of the head, grown by "big", down to a line across the forehead. */
    private void cap(Pen p, float hx, float hy, float rx, float ry, float big, float line, float arch, int color) {
        int n = arc(xy, 0, hx, hy, rx * big, ry * big, 186, 354, 16);
        n = arc(xy, n, hx, hy - ry * line, rx * 0.97f, ry * arch, 354, 186, 12);
        p.shape(xy, n / 2, color);
    }

    /** A dreadlock: a rope of hair. */
    private static void rope(Pen p, float x1, float y1, float x2, float y2, float r, int color) {
        int n = Math.max(4, (int) (Math.abs(y2 - y1) / (r * 1.3f)));
        for (int i = 0; i <= n; i++) {
            float f = i / (float) n;
            p.dot(x1 + (x2 - x1) * f + (float) Math.sin(f * 5 + x1) * r * 0.35f, y1 + (y2 - y1) * f, r * (1.05f - 0.25f * f), i % 2 == 0 ? color : shade(color, 1.16f));
        }
    }

    private void braid(Pen p, float x1, float y1, float x2, float y2, float rx, int color) {
        for (int i = 0; i <= 9; i++) {
            float f = i / 9f, bow = (float) Math.sin(f * Math.PI) * rx * 0.25f;
            p.dot(x1 + (x2 - x1) * f + bow, y1 + (y2 - y1) * f, rx * (0.34f - 0.16f * f), i % 2 == 0 ? color : shade(color, 1.18f));
        }
        p.dot(x2, y2, rx * 0.12f, accent);
    }

    private void frontHair(Pen p, float hx, float hy, float rx, float ry) {
        boolean beanie = has(BEANIE);
        switch (hairStyle) {
            case SHAGGY:
                cap(p, hx, hy, rx, ry, 1.2f, 0.2f, 0.26f, hair);
                for (int k = -1; k <= 1; k += 2) {
                    p.dot(hx + k * rx * 1.02f, hy - ry * 0.12f, rx * 0.3f, hair);
                    p.dot(hx + k * rx * 1.0f, hy + ry * 0.14f, rx * 0.22f, hair);
                    p.dot(hx + k * rx * 0.45f, hy - ry * 0.5f, rx * 0.3f, shade(hair, 1.12f));
                }
                break;
            case CURLY:
                cap(p, hx, hy, rx, ry, 1.1f, 0.36f, 0.3f, hair);
                for (int a = 180; a <= 360; a += 20) {
                    double r = Math.toRadians(a);
                    p.dot(hx + rx * 1.08f * (float) Math.cos(r), hy + ry * 1.08f * (float) Math.sin(r), rx * 0.3f, a % 40 == 0 ? hair : shade(hair, 1.14f));
                }
                for (int a = 205; a <= 335; a += 26) {
                    double r = Math.toRadians(a);
                    p.dot(hx + rx * 0.72f * (float) Math.cos(r), hy - ry * 0.22f + ry * 0.72f * (float) Math.sin(r), rx * 0.27f, shade(hair, 1.08f));
                }
                break;
            case SHAVED:
                cap(p, hx, hy, rx, ry, 1.01f, 0.36f, 0.3f, alpha(hair, 110));
                break;
            case DREADS:
                cap(p, hx, hy, rx, ry, 1.14f, 0.34f, 0.3f, hair);
                for (int i = 0; i < 5; i++) p.line(hx + rx * (-0.7f + 0.35f * i), hy - ry * 1.05f, hx + rx * (-0.95f + 0.47f * i), hy - ry * 0.55f, rx * 0.2f, shade(hair, i % 2 == 0 ? 1.12f : 0.9f));
                for (int k = -1; k <= 1; k += 2) {
                    rope(p, hx + k * rx * 1.04f, hy - ry * 0.5f, hx + k * rx * 1.2f, hy + ry * 1.35f, rx * 0.17f, hair);
                    rope(p, hx + k * rx * 0.84f, hy - ry * 0.62f, hx + k * rx * 0.98f, hy + ry * 1.6f, rx * 0.16f, shade(hair, 1.1f));
                }
                break;
            case PONYTAIL:
            case BRAID:
                cap(p, hx, hy, rx, ry, 1.1f, 0.4f, 0.34f, hair);
                for (int k = -1; k <= 1; k += 2) p.line(hx + k * rx * 0.99f, hy - ry * 0.3f, hx + k * rx * 0.97f, hy + ry * 0.2f, rx * 0.16f, hair);
                break;
            case HOOD:
                cap(p, hx, hy, rx, ry, 1.3f, 0.16f, 0.2f, top);
                for (int k = -1; k <= 1; k += 2) p.line(hx + k * rx * 1.12f, hy - ry * 0.3f, hx + k * rx * 0.98f, hy + ry * 0.95f, rx * 0.34f, top);
                break;
            default:
                cap(p, hx, hy, rx, ry, 1.1f, 0.36f, 0.3f, hair);
        }
        if (beanie) {
            cap(p, hx, hy, rx, ry, 1.16f, 0.3f, 0.16f, accent);
            int n = arc(xy, 0, hx, hy - ry * 0.3f, rx * 1.04f, ry * 0.22f, 186, 354, 10);
            n = arc(xy, n, hx, hy - ry * 0.12f, rx * 1.04f, ry * 0.2f, 354, 186, 10);
            p.shape(xy, n / 2, shade(accent, 0.72f));
        }
    }

    private void backHair(Pen p, Pose q0, float hx, float hy, float rx, float ry, float s) {
        boolean beanie = has(BEANIE);
        float sw = q0.swing * s;
        switch (hairStyle) {
            case SHAVED:
                oval(p, hx, hy - ry * 0.1f, rx * 1.0f, ry * 0.92f, alpha(hair, 110), xy);
                break;
            case SHAGGY:
                oval(p, hx, hy - ry * 0.02f, rx * 1.2f, ry * 1.16f, hair, xy);
                for (int i = -2; i <= 2; i++) p.dot(hx + i * rx * 0.48f, hy + ry * 0.95f, rx * 0.3f, i % 2 == 0 ? hair : shade(hair, 1.12f));
                break;
            case CURLY:
                oval(p, hx, hy - ry * 0.04f, rx * 1.1f, ry * 1.08f, hair, xy);
                for (int a = 0; a < 360; a += 24) {
                    double r = Math.toRadians(a);
                    p.dot(hx + rx * 1.06f * (float) Math.cos(r), hy - ry * 0.04f + ry * 1.04f * (float) Math.sin(r), rx * 0.3f, a % 48 == 0 ? hair : shade(hair, 1.14f));
                    p.dot(hx + rx * 0.5f * (float) Math.cos(r + 0.4), hy - ry * 0.04f + ry * 0.5f * (float) Math.sin(r + 0.4), rx * 0.27f, shade(hair, 1.08f));
                }
                break;
            case DREADS:
                oval(p, hx, hy - ry * 0.04f, rx * 1.12f, ry * 1.08f, hair, xy);
                for (int i = 0; i < 9; i++) {
                    float fx = hx + rx * (-1.0f + 0.25f * i);
                    rope(p, fx, hy - ry * 0.2f, fx + (i - 4) * rx * 0.1f + sw * 0.7f, hy + ry * (1.9f + 0.3f * (i % 3)), rx * 0.16f, shade(hair, i % 2 == 0 ? 0.86f : 1.05f));
                }
                break;
            case PONYTAIL:
                oval(p, hx, hy - ry * 0.03f, rx * 1.08f, ry * 1.06f, hair, xy);
                quad(p, hx, hy - ry * 0.3f, hx + sw, hy + ry * 2.9f, rx * 0.8f, rx * 0.24f, shade(hair, 0.9f), q);
                p.dot(hx, hy - ry * 0.3f, rx * 0.3f, accent);
                break;
            case BRAID:
                oval(p, hx, hy - ry * 0.03f, rx * 1.08f, ry * 1.06f, hair, xy);
                braid(p, hx, hy - ry * 0.2f, hx + sw, hy + ry * 3.3f, rx, shade(hair, 0.9f));
                break;
            default:
                oval(p, hx, hy - ry * 0.05f, rx * 1.08f, ry * 1.04f, hair, xy);
        }
        if (beanie) {
            int n = arc(xy, 0, hx, hy, rx * 1.16f, ry * 1.16f, 176, 364, 16);
            n = arc(xy, n, hx, hy + ry * 0.08f, rx * 1.14f, ry * 0.2f, 0, 180, 8);
            p.shape(xy, n / 2, accent);
            n = arc(xy, 0, hx, hy - ry * 0.1f, rx * 1.16f, ry * 0.2f, 0, 180, 8);
            n = arc(xy, n, hx, hy + ry * 0.1f, rx * 1.16f, ry * 0.22f, 180, 0, 8);
            p.shape(xy, n / 2, shade(accent, 0.72f));
        }
    }
}
