package local.boardlights;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The endless route: one hold after another, for as long as you can hang on.
 *
 * It climbs to the top of the wall, goes across the top row until one hand is at the side that
 * is furthest away, climbs down on the biggest holds with small moves until the hands are on
 * rows 4 to 6 (never lower: HAND_FLOOR, HAND_STOP) and the feet at the bottom, and sets off up
 * again on other holds. A third of the ways up go straight up, a third on a
 * diagonal, a third some of each; one way down in three is straight down, the others part
 * diagonal. Nothing here knows about time or lights: next() lights one more hold, and lit() tells
 * what is lit after it and what each hold is for.
 *
 * Six holds are lit (SHOWN): the ones in use and, behind them, the ones left last.
 * With the feet shown, the ones in use are the two the hands are on and two for the feet.
 * <ul>
 * <li>Going up the hands lead: the new hold is a hand hold, the hold that hand leaves is one
 * for the feet, and the lowest foot hold goes out. When a move goes so far to the side that no
 * foot hold would be under the climber (how far that is grows with the grade), a foot hold
 * under the new place lights first and the hand moves after it.</li>
 * <li>Across the top the hands are on the top row and the feet on holds of their own well
 * under them, about six rows down (FEET_UNDER): first two low foot holds light, then lead hand,
 * other hand, a foot hold further along, and again. A hand goes on four columns at a time
 * (ACROSS_STEP), so a foot hold lights between the two hand moves as well where the climber
 * would otherwise leave the feet behind (sooner on the easier grades).</li>
 * <li>Going down the feet lead: the new hold is a foot hold under the feet, the upper foot hold
 * becomes the hold of the higher hand, and the highest hand hold goes out. A foot hold under
 * row 4 is never taken by a hand. When the feet are at the bottom and the hands on rows 4 to 6,
 * the feet go to the kicker, which has no lights (land()): the foot holds go out one at a time,
 * the lowest first, until the two hand holds are all that is lit. The next hold is the first
 * of the way up.</li>
 * </ul>
 * With any feet, only hand holds are lit, and the hands lead all the way; the way down ends
 * when both hands are on rows 4 to 6.
 *
 * The holds left behind (the trail) are the ones lit last, newest first. A way up starts with
 * none: its holds stay lit until there are six, and from then on the oldest goes out as a new
 * one lights. Across the top and down it stays at six. At the bottom, with the feet on the
 * kicker, the trail runs out, and for a moment only the two hand holds are lit.
 *
 * How hard it is comes from two things, as with the usual setter: how good the holds are that
 * it may pick on the way up, and how far apart they are (the reach setting). The holds of the
 * wall are put in order from the easiest to hold (our own jugs first, then by HoldInfo's
 * "hard to hold") and a grade takes its holds from a stretch of that order. Which stretch is
 * found by trying (tuned()): the way up is made a few times over, each time it is graded as a
 * problem the way the usual setter grades its own (Moves.grade against Maker.aim), and the
 * stretch is moved until the ways up come out at the grade asked for. Going across and down it
 * always takes the best holds there are, whatever the grade.
 */
class Endless {
    /** Holds lit at once: the ones in use (IN_USE or IN_USE_HANDS of them) and the ones left last. */
    static final int SHOWN = 6;
    /** Of those, in use with the feet shown: two for the hands, two for the feet. */
    static final int IN_USE = 4;
    /** ... and with any feet: the two the hands are on and the one a hand left last. */
    static final int IN_USE_HANDS = 3;
    /** The hardest grade: 6C. */
    static final int MAX_GRADE = 5;
    static final int UP = 0, ACROSS = 1, DOWN = 2;
    static final String[] PHASE = {"up", "across the top", "down"};
    /** What a lit hold is for: the left hand, the right hand, the feet, or a hand hold just left (any feet). */
    static final int LEFT = 0, RIGHT = 1, FOOT = 2, PAST = 3;
    /** A hold left behind that is still lit: one of the last six. */
    static final int TRAIL = 4;
    /**
     * The way down ends with the hands on rows 4 to 6: under row 4 a hand hold is too low to hang
     * from with the feet on the kicker. (A hold of row 4 that sits half a hold lower, as two
     * sets of the mixed wall do, counts as row 4.)
     */
    static final float HAND_FLOOR = 3.4f, HAND_STOP = 6.1f;
    /** Across the top the foot holds are this many rows under the top row: about, at least, at most. */
    static final float FEET_UNDER = 6.5f, FEET_UNDER_MIN = 5f, FEET_UNDER_MAX = 8.5f;
    /** ... and a hand goes this many columns on at a move (two, up to 4.24), the hands never further apart than this. */
    static final float ACROSS_STEP = 4f, ACROSS_SPAN = 5.3f;

    /** The easiest grade of the usual setter: 5+ at 25 degrees, 6A+ at 40. */
    static int base(int angle) {
        return angle == 25 ? 0 : 2;
    }

    /** The easiest step here, three under that: our own jugs and nothing else. */
    static int lowest(int angle) {
        return base(angle) - 3;
    }

    /** A grade as it is called (0 = 5+): the lowest step is "Jugs only". */
    static String label(int grade, int angle) {
        if (grade <= lowest(angle)) return "Jugs only";
        if (grade < 0) return grade == -1 ? "5" : "4+";
        return Grades.FONT[Math.min(grade, Grades.FONT.length - 1)];
    }

    /** A hold that is lit, and what it is for. */
    static final class Lit {
        final Maker.Spot spot;
        final int role;
        /** A route set by hand: the hold as problems name it, and which move it is (from 1). */
        final String token;
        final int number;

        Lit(Maker.Spot spot, int role) {
            this.spot = spot;
            this.role = role;
            this.token = null;
            this.number = 0;
        }

        Lit(String token, int number) {
            this.spot = null;
            this.role = LEFT;
            this.token = token;
            this.number = number;
        }
    }

    /**
     * A route somebody set by hand, hold by hold (Route): played as it stands, the last few
     * holds lit. At its end it is over, or it carries on from the first hold.
     */
    static final class Scripted extends Endless {
        final String name;
        private final List<String> holds;
        private final int shown;
        private final boolean again;
        private int lit;            // how many holds have been lit since the start
        private boolean over;

        Scripted(String name, List<String> holds, int shown, boolean again) {
            super(new ArrayList<Maker.Spot>(), 0, 40, 6, 0, false, new Random(0), 0.5f);
            this.name = name;
            this.holds = new ArrayList<>(holds);
            this.shown = Math.max(1, shown);
            this.again = again;
        }

        @Override
        Step next() {
            if (holds.isEmpty() || (!again && lit >= holds.size())) {
                over = true;
                return null;
            }
            lit++;
            return new Step(null, LEFT, UP, 0);
        }

        @Override
        List<Lit> lit() {
            List<Lit> l = new ArrayList<>();
            for (int k = Math.max(0, lit - shown); k < lit; k++) {
                int i = k % holds.size();
                l.add(new Lit(holds.get(i), i + 1));
            }
            return l;
        }

        @Override
        boolean over() {
            return over;
        }

        /** Times round so far, before the one it is on. */
        @Override
        int laps() {
            return lit == 0 ? 0 : (lit - 1) / holds.size();
        }

        /** Which hold of the route was lit last (from 1). */
        int number() {
            return lit == 0 ? 0 : (lit - 1) % holds.size() + 1;
        }

        int size() {
            return holds.size();
        }

        @Override
        int phase() {
            return UP;
        }
    }

    /** A route set by hand has come to its end. */
    boolean over() {
        return false;
    }

    /** The hold that was lit last. */
    static final class Step {
        final Maker.Spot spot;
        final int role;         // LEFT, RIGHT or FOOT
        final int phase;
        final float span;       // between the hands after it, in holes

        Step(Maker.Spot spot, int role, int phase, float span) {
            this.spot = spot;
            this.role = role;
            this.phase = phase;
            this.span = span;
        }
    }

    /** Scores a hold for the move in hand; NaN when it won't do. */
    private interface Score {
        float of(Maker.Spot c, float ease, int relax);
    }

    private final List<Maker.Spot> spots = new ArrayList<>();
    private final float[] ease;         // 0 = the easiest hold to hang on to ... 1 = the worst, by the spot's place in "spots"
    private final Random rnd;
    private final boolean jugsOnly, feetShown;
    private final int angle;
    private final float aimEase, target, small, minX, maxX, top, bottom, footTol;
    private Maker.Spot plan, keep;      // the hand hold picked before a foot went first; that foot hold
    // The ways up, each graded as a problem: how hard the route really is.
    private final List<Maker.Spot> way = new ArrayList<>();
    private float gradeSum;
    private int gradeN;
    private final Maker.Spot[] hands = new Maker.Spot[2];
    private final List<Maker.Spot> feet = new ArrayList<>();        // with the feet shown: up to two
    private final List<Maker.Spot> past = new ArrayList<>();        // any feet: the hand hold left last
    private final List<Maker.Spot> recent = new ArrayList<>();      // newest last
    // The holds left behind that may still be lit, the one lit last first; when each hold was lit.
    private final List<Maker.Spot> trail = new ArrayList<>();
    private final java.util.Map<Maker.Spot, Integer> litAt = new java.util.IdentityHashMap<>();
    private boolean fresh;          // a way up has just begun: its trail starts empty
    // ... and takes only that way's own holds: the two it starts from and what is lit after them.
    private int turnAt;
    private final Maker.Spot[] upFrom = new Maker.Spot[2];
    private final List<Maker.Spot> lastUp = new ArrayList<>(), thisUp = new ArrayList<>();
    private int phase = UP, dir = 1, count, laps, borrowed, lastHand = 1, seq;
    private boolean atEdge, kicker;
    /** How a way up or down goes. */
    static final int STRAIGHT = 0, DIAGONAL = 1, MIXED = 2;
    // The line it keeps to: three points, by height.
    private final float[] lineX = new float[3], lineY = new float[3];
    private int shape;
    /** How often nothing fitted and the rules had to be bent (for the tests). */
    int bent;

    /**
     * @param all       the holds on the wall (with our own jugs among them, if they may be used)
     * @param grade     0 = 5+; from lowest(angle) to MAX_GRADE
     * @param reach     1 to 11, 6 the usual
     * @param feel      steps easier (-) or harder (+) for the grade
     * @param feetShown two of the lit holds are for the feet; otherwise any feet, and only hand holds
     */
    Endless(List<Maker.Spot> all, int grade, int angle, int reach, int feel, boolean feetShown, Random rnd) {
        this(all, grade, angle, reach, feel, feetShown, rnd, -1);
    }

    /**
     * The route with its holds picked so that the ways up come out at the grade asked for, as
     * the usual setter aims (Maker.aim). Takes a moment: it climbs the wall a few dozen times.
     *
     * @param board the board, or "mix..." for the mixed wall (the angles differ by board)
     */
    static Endless tuned(List<Maker.Spot> all, int grade, int angle, int reach, int feel, boolean feetShown, String board, Random rnd) {
        grade = Math.max(lowest(angle), Math.min(MAX_GRADE, grade));
        if (grade == lowest(angle)) return new Endless(all, grade, angle, reach, feel, feetShown, rnd, -1);
        float aim = Maker.aim(grade, feel, false, angle, board);
        float lo = 0.02f, hi = 0.8f;
        for (int i = 0; i < 7; i++) {
            float mid = (lo + hi) / 2;
            // The hands pick their holds by the same rules with and without the feet; without is quicker.
            Endless e = new Endless(all, grade, angle, reach, feel, false, new Random(4711), mid);
            for (int k = 0; k < 400 && e.gradeN < 8; k++) e.next();
            // Easier than asked for: worse holds. No way up was finished: easier ones.
            if (e.gradeN > 0 && e.gradeSum / e.gradeN < aim) lo = mid;
            else hi = mid;
        }
        // The estimate can't go under what the wall's best holds give, so the easy steps would
        // all land on the same holds: each step up takes its holds from a little further on.
        float floor = 0.03f + 0.035f * (grade - lowest(angle) - 1);
        return new Endless(all, grade, angle, reach, feel, feetShown, rnd, Math.max((lo + hi) / 2, floor));
    }

    /** The stretch of holds it takes on the way up: 0 the very best, 1 all of them (for the tests). */
    float stretch() {
        return aimEase;
    }

    /** MoonBoard holds taken although the grade is jugs only, because no jug was in reach. */
    int borrowed() {
        return borrowed;
    }

    /** The grade the ways up have come out at so far, as Moves.grade gives it (0 = 5+); below 0 if none yet. */
    float climbed() {
        return gradeN == 0 ? -1 : gradeSum / gradeN;
    }

    private Endless(List<Maker.Spot> all, int grade, int angle, int reach, int feel, boolean feetShown, Random rnd, float easeAt) {
        this.rnd = rnd;
        this.angle = angle;
        this.feetShown = feetShown;
        boolean anyJug = false;
        for (Maker.Spot s : all) anyJug |= s.jug;
        grade = Math.max(lowest(angle), Math.min(MAX_GRADE, grade));
        // No jugs on this wall: the lowest step is the very best holds instead.
        jugsOnly = grade == lowest(angle) && anyJug;
        spots.addAll(all);
        // From the easiest to hold to the worst. Our own jugs come first.
        List<Maker.Spot> order = new ArrayList<>(all);
        Collections.sort(order, (a, b) -> a.jug != b.jug ? (a.jug ? -1 : 1) : Float.compare(a.hold.hard, b.hold.hard));
        java.util.Map<Maker.Spot, Float> place = new java.util.IdentityHashMap<>();
        for (int i = 0; i < order.size(); i++) place.put(order.get(i), order.size() < 2 ? 0f : i / (float) (order.size() - 1));
        ease = new float[spots.size()];
        float x0 = 1e9f, x1 = -1e9f, y1 = -1e9f, y0 = 1e9f;
        for (int i = 0; i < spots.size(); i++) {
            Maker.Spot s = spots.get(i);
            ease[i] = place.get(s);
            x0 = Math.min(x0, s.x);
            x1 = Math.max(x1, s.x);
            y1 = Math.max(y1, s.y);
            y0 = Math.min(y0, s.y);
        }
        minX = x0;
        maxX = x1;
        top = y1;
        bottom = y0;
        // Where in that order a grade takes its holds from: the best tenth for the lowest step
        // with MoonBoard holds, around the middle for 6C.
        int first = lowest(angle) + 1;
        float r = (grade - first) / (float) Math.max(1, MAX_GRADE - first);
        aimEase = easeAt >= 0 ? easeAt : grade == lowest(angle) ? 0.02f
                : Math.max(0.02f, Math.min(0.75f, 0.08f + 0.47f * Math.max(0, r) + 0.04f * Math.max(-3, Math.min(3, feel))));
        // The usual length of a move, in holes: the setter's biggest move for the grade is a
        // one-off in a problem, here every move is one, so a little under it.
        float cm = Maker.targetCm(Maker.moveAim(Math.max(grade, first), feel), reach);
        target = Math.max(1.6f, 0.85f * cm / Maker.HOLE_CM);
        // How far to the side of the climber a foot hold may be before one is lit first: under two
        // holes on the easiest step, a third of a hole more with every grade (at 6C the feet look after themselves).
        footTol = 1.3f + 0.35f * (grade - lowest(angle));
        small = Math.min(target, 2.4f);
    }

    int laps() {
        return laps;
    }

    int phase() {
        return phase;
    }

    boolean feetShown() {
        return feetShown;
    }

    /** With the feet shown: they are on the kicker, which has no lights, so no hold is lit for them. */
    boolean onKicker() {
        return feetShown && kicker;
    }

    /** How the way up or down it is on goes: STRAIGHT, DIAGONAL or MIXED (for the tests). */
    int shape() {
        return shape;
    }

    /**
     * Draws the line for the way up, or the way down, from where the hands are.
     * Up: a third straight, a third diagonal, a third some of each. Down: a third straight,
     * the others part diagonal and part straight.
     */
    private void drawLine(boolean up) {
        float x = (hands[0].x + hands[1].x) / 2, y = (hands[0].y + hands[1].y) / 2;
        // (Down with any feet the hands stop on row 4: the line ends there. With the feet shown they go on to the bottom.)
        float end = up ? top : feetShown ? bottom + 1f : Math.max(bottom + 1f, HAND_FLOOR + 0.6f), h = Math.abs(end - y);
        int pick = rnd.nextInt(3);
        shape = up ? pick : pick == 0 ? STRAIGHT : MIXED;
        // How much of the height is on the diagonal, and whether that part comes first.
        float part = shape == STRAIGHT ? 0 : shape == DIAGONAL ? 1 : up ? 0.4f + 0.2f * rnd.nextFloat() : 0.45f + 0.4f * rnd.nextFloat();
        boolean first = rnd.nextBoolean();
        // To the side with room; either, when both have it.
        float right = maxX - 0.8f - x, left = x - minX - 0.8f;
        int side = Math.abs(right - left) < 1.5f ? (rnd.nextBoolean() ? 1 : -1) : right >= left ? 1 : -1;
        float room = Math.max(0, side > 0 ? right : left), rows = part * h;
        // Never steeper sideways than up: the moves stay moves, not a traverse.
        float dx = shape == STRAIGHT ? 0 : side * Math.min(room, Math.min(up ? rows : 0.75f * rows, Math.max(3.5f, 0.7f * rows)));
        float dy = (up ? 1 : -1) * (first ? rows : h - rows);
        lineX[0] = x;
        lineY[0] = y;
        lineX[1] = first ? x + dx : x;
        lineY[1] = y + dy;
        lineX[2] = x + dx;
        lineY[2] = end;
    }

    /** Where the line is at a height. */
    private float lineAt(float y) {
        float s = lineY[2] >= lineY[0] ? 1 : -1, a = s * lineY[0], b = s * lineY[1], c = s * lineY[2], q = s * y;
        if (q <= a) return lineX[0];
        if (q >= c) return lineX[2];
        if (q <= b) return b - a < 0.01f ? lineX[1] : lineX[0] + (lineX[1] - lineX[0]) * (q - a) / (b - a);
        return c - b < 0.01f ? lineX[2] : lineX[1] + (lineX[2] - lineX[1]) * (q - b) / (c - b);
    }

    /** How far off the line a hold is, past what is no matter. */
    private float off(Maker.Spot c, float side, float free) {
        return Math.max(0, Math.abs(c.x - lineAt(c.y) - side) - free);
    }

    /** What is lit now, and what each hold is for. */
    List<Lit> lit() {
        List<Lit> l = new ArrayList<>();
        for (Maker.Spot s : past) l.add(new Lit(s, PAST));
        for (Maker.Spot s : feet) l.add(new Lit(s, FOOT));
        for (int h = 0; h < 2; h++) if (hands[h] != null && (count > 1 || h < count)) l.add(new Lit(hands[h], h));
        // Behind them the holds left last, six lit in all (see trimTrail()).
        for (Maker.Spot t : trail) l.add(new Lit(t, TRAIL));
        return l;
    }

    /**
     * Keeps of the trail what is lit: the newest, as many as make six with the holds in use.
     * With the feet on the kicker the trail runs out: one more than the holds in use while a
     * foot hold is still lit, then none. A hold that has gone out does not come on again.
     */
    private void trimTrail() {
        final List<Maker.Spot> use = inUse();
        final int room = (onKicker() ? Math.min(SHOWN, use.size() + feet.size()) : SHOWN) - use.size();
        List<Maker.Spot> keep = new ArrayList<>();
        for (Maker.Spot t : trail) {
            if (keep.size() >= room) break;
            boolean clash = false;
            for (Maker.Spot u : use) clash |= u == t || u.led == t.led;      // one light, one hold
            for (Maker.Spot k : keep) clash |= k.led == t.led;
            if (!clash) keep.add(t);
        }
        trail.clear();
        trail.addAll(keep);
    }

    /** The holds in use: under a hand, for the feet, or just left by a hand. */
    private List<Maker.Spot> inUse() {
        List<Maker.Spot> l = new ArrayList<>(past);
        l.addAll(feet);
        for (int h = 0; h < 2; h++) if (hands[h] != null && (count > 1 || h < count)) l.add(hands[h]);
        return l;
    }

    private static float dist(Maker.Spot a, Maker.Spot b) {
        float dx = a.x - b.x, dy = a.y - b.y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private float ease(Maker.Spot s) {
        return ease[spots.indexOf(s)];
    }

    private float span() {
        return hands[0] == null || hands[1] == null ? 0 : dist(hands[0], hands[1]);
    }

    /** Lights the next hold. The first two are where the hands start: left, then right. */
    Step next() {
        Step st;
        final List<Maker.Spot> before = inUse();
        if (count == 0) {
            start();
            st = new Step(hands[0], LEFT, UP, 0);
        } else if (count == 1) {
            st = new Step(hands[1], RIGHT, UP, span());
        } else {
            st = tick();
        }
        count++;
        Maker.Spot s = st.spot;
        // The trail: what was in use and no longer is joins it, what is in use again leaves it,
        // and a way up that has just begun starts without one.
        litAt.put(s, count);
        final List<Maker.Spot> now = inUse();
        for (Maker.Spot b : before) {
            if (now.contains(b) || trail.contains(b)) continue;
            // (A hold of the way down that is still in use at the turn just goes out.)
            if (when(b) > turnAt || b == upFrom[0] || b == upFrom[1]) trail.add(b);
        }
        trail.removeAll(now);
        if (fresh) trail.clear();
        fresh = false;
        Collections.sort(trail, (a, b) -> Integer.compare(when(b), when(a)));
        trimTrail();
        if (jugsOnly && !s.jug) borrowed++;
        recent.add(s);
        if (recent.size() > 12) recent.remove(0);
        if (st.phase == UP && st.role != FOOT) {
            thisUp.add(s);
            way.add(s);
            if (phase != UP) gradeWay();
        }
        return st;
    }

    private int when(Maker.Spot s) {
        Integer n = litAt.get(s);
        return n == null ? 0 : n;
    }

    /** One more hold, in the part of the round the route is in; the next part when nothing fits. */
    private Step tick() {
        for (int turns = 0; turns < 4; turns++) {
            Step st = phase == UP ? up() : phase == ACROSS ? across() : down();
            if (st != null) return st;
            // Nothing that way at all (or, across the top, there): the next part of the round starts here.
            if (!(phase == ACROSS && atEdge)) bent++;
            if (phase == UP) toAcross();
            else if (phase == ACROSS) toDown();
            else turnUp();
        }
        // Can't happen on a wall with holds on it: the nearest hold not in sight, for the lower hand.
        int m = lower();
        Maker.Spot stay = hands[1 - m], best = null;
        for (Maker.Spot s : spots) {
            if (shown(s)) continue;
            if (best == null || dist(s, stay) < dist(best, stay)) best = s;
        }
        if (best == null) best = spots.get(rnd.nextInt(spots.size()));
        return hand(m, best, phase, feetShown && hands[m].y < best.y);
    }

    private int lower() {
        if (hands[0].y != hands[1].y) return hands[0].y < hands[1].y ? 0 : 1;
        return 1 - lastHand;
    }

    private int higher() {
        if (hands[0].y != hands[1].y) return hands[0].y > hands[1].y ? 0 : 1;
        return 1 - lastHand;
    }

    /** A hand goes to a hold. The hold it leaves is one for the feet (on the way up), or just goes out. */
    private Step hand(int m, Maker.Spot to, int was, boolean leftIsFoot) {
        Maker.Spot left = hands[m];
        hands[m] = to;
        lastHand = m;
        List<Maker.Spot> before = new ArrayList<>(past);
        past.clear();
        if (!feetShown) {
            past.add(left);
        } else if (leftIsFoot) {
            kicker = false;
            float under = Math.min(hands[0].y, hands[1].y) - 0.4f;
            // A hold left a move ago that was level with the other hand then (the start) is under both now.
            for (Maker.Spot p : before) if (p.y <= under) feet.add(p);
            if (left.y <= under) {
                // Under both hands: a hold for the feet.
                feet.add(left);
                trimFeet(true);
            } else {
                // Level with the other hand: the next move makes it one. Lit meanwhile.
                trimFeet(true);
                past.add(left);
                while (feet.size() > 1) trimFeet1();
            }
        }
        keep = null;
        return new Step(to, m, was, span());
    }

    private void trimFeet1() {
        feet.remove(lowestFoot());
    }

    /** The lowest foot hold; not the one that was lit ahead of a hand move, while there is another. */
    private int lowestFoot() {
        int out = -1;
        for (int i = 0; i < feet.size(); i++) {
            if (feet.get(i) == keep && feet.size() > 1) continue;
            if (out < 0 || feet.get(i).y < feet.get(out).y) out = i;
        }
        return Math.max(out, 0);
    }

    /** Two foot holds at most: on the way up the lowest goes out, otherwise the oldest. */
    private void trimFeet(boolean lowest) {
        while (feet.size() > 2) feet.remove(lowest ? lowestFoot() : 0);
    }

    private void toDown() {
        phase = DOWN;
        kicker = false;
        landing = 0;
        drawLine(false);
    }

    private void toAcross() {
        phase = ACROSS;
        kicker = false;
        plan = null;
        footFor = -1;
        // To the side that is furthest away.
        dir = (hands[0].x + hands[1].x) / 2 <= (minX + maxX) / 2 ? 1 : -1;
        atEdge = false;
        seq = 0;
        stuck = 0;
        settle = 0;
        walked = false;
        arrived = false;
    }

    /** The way up that has just reached the top, graded as a problem: two start holds, the rest, the top one. */
    private void gradeWay() {
        if (way.size() >= 4) {
            List<Moves.Hold> st = new ArrayList<>(), mid = new ArrayList<>(), en = new ArrayList<>(), all = new ArrayList<>();
            for (int i = 0; i < way.size(); i++) {
                (i < 2 ? st : i == way.size() - 1 ? en : mid).add(way.get(i).hold);
                all.add(way.get(i).hold);
            }
            Moves.Beta b = Moves.solve(st, mid, en);
            if (!b.steps.isEmpty()) {
                gradeSum += Moves.grade(b, all, angle);
                gradeN++;
            }
        }
        way.clear();
    }

    private void turnUp() {
        phase = UP;
        laps++;
        fresh = true;
        turnAt = count;
        upFrom[0] = hands[0];
        upFrom[1] = hands[1];
        // The next way up starts from the two holds the hands are on.
        way.clear();
        way.add(hands[lower()]);
        way.add(hands[1 - lower()]);
        lastUp.clear();
        lastUp.addAll(thisUp);
        thisUp.clear();
        drawLine(true);
    }

    /** Two holds near the bottom, a comfortable way apart. */
    private void start() {
        List<Maker.Spot[]> pairs = new ArrayList<>();
        List<Float> cost = new ArrayList<>();
        for (int relax = 0; relax < 4 && pairs.isEmpty(); relax++) {
            float yMax = relax < 2 ? 6.6f : 9f, yMin = relax < 1 ? 3.4f : 0f, e = relax < 1 ? aimEase + 0.1f : relax < 3 ? 0.6f : 2f;
            for (Maker.Spot a : spots) {
                if (!startOk(a, yMin, yMax, e, relax)) continue;
                for (Maker.Spot b : spots) {
                    if (b == a || b.led == a.led || !startOk(b, yMin, yMax, e, relax)) continue;
                    float dx = b.x - a.x, dy = Math.abs(b.y - a.y);
                    if (dx < 1f || dx > 3.6f + relax || dy > 1.6f + relax) continue;
                    pairs.add(new Maker.Spot[]{a, b});
                    cost.add(ease(a) + ease(b) + 0.1f * Math.abs(dx - 2f) + 0.1f * dy);
                }
            }
            if (relax > 0 && !pairs.isEmpty()) bent++;
        }
        if (pairs.isEmpty()) {
            // A wall with next to nothing on it: the two lowest holds.
            List<Maker.Spot> l = new ArrayList<>(spots);
            Collections.sort(l, (a, b) -> Float.compare(a.y, b.y));
            Maker.Spot a = l.get(0), b = l.get(Math.min(1, l.size() - 1));
            hands[0] = a.x <= b.x ? a : b;
            hands[1] = a.x <= b.x ? b : a;
            bent++;
            drawLine(true);
            return;
        }
        Maker.Spot[] p = pairs.get(draw(cost, 0.12f));
        hands[0] = p[0];
        hands[1] = p[1];
        drawLine(true);
    }

    private boolean startOk(Maker.Spot s, float yMin, float yMax, float e, int relax) {
        if (s.y < yMin || s.y > yMax) return false;
        if (jugsOnly && relax < 3) return s.jug;
        return ease(s) <= e;
    }

    /** One of the choices, the cheaper the likelier. */
    private int draw(List<Float> cost, float temperature) {
        float best = Float.MAX_VALUE;
        for (float c : cost) best = Math.min(best, c);
        double sum = 0;
        double[] w = new double[cost.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = Math.exp(-(cost.get(i) - best) / temperature);
            sum += w[i];
        }
        double at = rnd.nextDouble() * sum;
        for (int i = 0; i < w.length; i++) {
            at -= w[i];
            if (at <= 0) return i;
        }
        return w.length - 1;
    }

    /** Lit now, or sharing its light with one that is, or right next to one in use. */
    private boolean shown(Maker.Spot s) {
        for (int h = 0; h < 2; h++) if (near(hands[h], s)) return true;
        for (Maker.Spot f : feet) if (near(f, s)) return true;
        for (Maker.Spot p : past) if (near(p, s)) return true;
        // A hold of the trail is lit already: it can't light up as the new one.
        for (Maker.Spot t : trail) if (t == s || t.led == s.led) return true;
        return false;
    }

    private static boolean near(Maker.Spot r, Maker.Spot s) {
        return r != null && (r == s || r.led == s.led || dist(r, s) < 0.9f);
    }

    /** How far the hands may be apart: the usual for the grade, stretched when nothing fits, never more than most people span comfortably. */
    private float cap(boolean big, int relax) {
        return Math.min(7.5f, (big ? target * 1.25f : small * 1.2f) * (1 + 0.35f * Math.min(relax, 3))
                + (jugsOnly ? (relax >= 3 ? 1f : 0) : relax == 4 ? 2f : 0));
    }

    /** Whether a hand on this hold would cross the other arm. */
    private boolean crosses(int m, Maker.Spot c, Maker.Spot other) {
        float lx = m == 0 ? c.x : other.x, rx = m == 0 ? other.x : c.x;
        return lx > rx + 0.75f;
    }

    /** The best hold for a move by its score; the rules are bent a little at a time when nothing fits. */
    private Maker.Spot choose(Score score, float temperature) {
        for (int relax = 0; relax < 5; relax++) {
            List<Maker.Spot> can = new ArrayList<>();
            List<Float> cost = new ArrayList<>();
            for (int i = 0; i < spots.size(); i++) {
                Maker.Spot c = spots.get(i);
                if (shown(c)) continue;
                // Jugs only: a jug further off comes before any MoonBoard hold; those only when no jug
                // is in reach at all, the best of them first.
                if (jugsOnly && !c.jug && (relax < 3 || (relax == 3 && ease[i] > 0.35f))) continue;
                float k = score.of(c, ease[i], relax);
                if (Float.isNaN(k)) continue;
                if (recent.contains(c)) k += 0.4f;
                can.add(c);
                cost.add(k);
            }
            if (can.isEmpty()) continue;
            if (relax > 1) bent++;
            return can.get(draw(cost, temperature));
        }
        return null;
    }

    private static float grip(Maker.Spot c, Maker.Spot other) {
        return Moves.pullCost(c.hold, Moves.body(c.hold, other.hold));
    }

    // ---------------------------------------------------------------- up: the hands lead

    private Step up() {
        final int m = lower();
        final Maker.Spot from = hands[m], stay = hands[1 - m];
        // A foot went first last time: now the hand move it was for.
        boolean footWent = plan != null && !near(hands[0], plan) && !near(hands[1], plan);
        Maker.Spot s = footWent ? plan : choose((c, e, relax) -> {
            float span = dist(c, stay), rise = c.y - stay.y;
            if (span > cap(true, relax) || crosses(m, c, stay) || rise < 0.5f || c.y <= from.y) return Float.NaN;
            if (!jugsOnly && relax < 2 && e > aimEase + 0.22f) return Float.NaN;
            // Along its line (straight up, or on the diagonal): the left hand to the left of it, the right to the right.
            float away = off(c, m == 0 ? -0.7f : 0.7f, 0.7f);
            if (away > 2.2f + relax) return Float.NaN;
            float want = jugsOnly ? 0 : aimEase;
            float k = 0.4f * away + 1.6f * Math.abs(e - want) + 0.7f * sq((span - target) / target) + 0.35f * Math.abs(rise - 0.75f * target) / target
                    + 0.5f * grip(c, stay);
            // Too easy is no better than too hard: a route at 6C isn't a ladder of jugs.
            if (!jugsOnly && e < want - 0.25f) k += 0.6f;
            if (lastUp.contains(c)) k += 0.5f;         // another way up than last time
            return k;
        }, 0.12f);
        plan = null;
        if (s == null) return null;
        // (Not for the two holds after the start: those are for the hands.)
        if (feetShown && !footWent && count >= 4) {
            final Maker.Spot f = footFirst(s, from, stay);
            if (f != null) {
                // The feet would be left behind: a hold for them under the new place, then the hand.
                plan = s;
                keep = f;
                kicker = false;
                past.clear();
                feet.add(f);
                while (feet.size() > 2) feet.remove(lowestFoot());
                return new Step(f, FOOT, UP, span());
            }
        }
        Step st = hand(m, s, UP, true);
        if (s.y >= top - 1.25f) toAcross();
        return st;
    }

    /**
     * Whether the feet need a hold before a hand goes to "to": none of the foot holds there
     * will be is under the climber then. The hold for them, or null when they are fine (or
     * nothing fits, or the hands are still low enough for the kicker).
     */
    private Maker.Spot footFirst(final Maker.Spot to, Maker.Spot from, Maker.Spot stay) {
        final float body = (to.x + stay.x) / 2, lo = Math.min(to.y, stay.y), now = Math.min(from.y, stay.y);
        if (lo <= bottom + 4.5f) return null;
        // The foot holds there will be after the move, as hand() leaves them: the hold the hand
        // lets go of (if it is under both hands by then) and what was lit before, two at most,
        // the lowest going out.
        List<Maker.Spot> after = new ArrayList<>(feet);
        for (Maker.Spot p : past) if (p.y <= lo - 0.4f) after.add(p);
        boolean under = from.y <= lo - 0.4f;
        if (under) after.add(from);
        while (after.size() > (under ? 2 : 1)) {
            int out = 0;
            for (int i = 1; i < after.size(); i++) if (after.get(i).y < after.get(out).y) out = i;
            after.remove(out);
        }
        for (Maker.Spot f : after) {
            if (f.y <= lo - 0.4f && lo - f.y <= 6.5f && Math.abs(f.x - body) <= footTol) return null;
        }
        return choose((c, e, relax) -> {
            if (relax > 2 || near(to, c)) return Float.NaN;
            float drop = lo - c.y;
            if (drop < 2f || drop > 5.5f + 0.5f * relax || c.y > now - 1.5f || Math.abs(c.x - body) > 1.4f + 0.4f * relax) return Float.NaN;
            return e + 0.25f * Math.abs(c.x - body) + 0.15f * Math.abs(drop - 3.5f);
        }, 0.08f);
    }

    // ------------------------------------------- across the top, to the side that is further away

    private Step across() {
        final int lead = dir > 0 ? 1 : 0, trail = 1 - lead;
        final float band = top - 2.6f;
        // One hand at the far side is enough: down from here.
        if (atEdge) return arrive();
        // A hand that is still under the top row comes up first.
        if (hands[trail].y < band || hands[lead].y < band) {
            int m = hands[trail].y < band ? trail : lead;
            Maker.Spot s = acrossHand(m, lead);
            if (s == null) s = acrossHand(1 - m, lead);
            if (s == null) return null;
            // Still on its way up: the hold it leaves is one for the feet. In the middle of the
            // traverse (the top row had a gap) it just goes out: the feet have their low holds.
            Step st = hand(handOf, s, ACROSS, !walked);
            if (handOf == lead && dir * s.x >= dir * (dir > 0 ? maxX : minX) - 1.01f) atEdge = true;
            return st;
        }
        // Before it sets off sideways the feet go down: two holds well under the top row (the ones
        // left from the way up are right under the hands), and holds down there carry the traverse.
        walked = true;
        if (feetShown && seq == 0 && settle < 2 && lowFeet() < 2) {
            settle++;
            Step fs = acrossFootStep();
            if (fs != null) return fs;
            settle = 2;                                         // nothing down there: on with the hands
        }
        for (int tries = 0; tries < 3; tries++) {
            if (seq == 0) {
                if (atEdge) return arrive();                    // there: down from here
                Step fs = acrossFootFirst();
                if (fs != null) return fs;
                if (dir * (hands[lead].x - hands[trail].x) > 2.4f) {
                    // The other hand is a long way behind (as it is off the way up): it comes along
                    // first, so that the leading hand can reach on the whole way.
                    Maker.Spot t = acrossHand(trail, lead);
                    if (t != null) return acrossStep(trail, t, lead);
                }
                Maker.Spot s = acrossHand(lead, lead);
                seq = 1;
                if (s != null) {
                    stuck = 0;
                    return acrossStep(lead, s, lead);
                }
                // Nothing in reach: the other hand comes closer first. Twice over: no further that way.
                if (++stuck >= 2) atEdge = true;
            } else if (seq == 1) {
                Step fs = acrossFootFirst();
                if (fs != null) return fs;
                Maker.Spot s = acrossHand(trail, lead);
                seq = feetShown ? 2 : 0;
                if (s != null) return acrossStep(trail, s, lead);
            } else {
                seq = 0;
                // (Not when the feet went ahead of the hands this time round.)
                boolean early = footFor >= 0;
                footFor = -1;
                Step fs = early ? null : acrossFootStep();
                if (fs != null) return fs;
            }
        }
        return null;
    }

    /** A hold for the feet before the hand move that is due, when that would leave none under the climber (sooner on the easier grades); null when the hand can go. */
    private Step acrossFootFirst() {
        if (!feetShown || footFor == seq) return null;
        // Where the climber is after the move: the middle between the hands goes half as far as the hand.
        if (footUnder((hands[0].x + hands[1].x) / 2 + dir * ACROSS_STEP / 2, Math.min(footTol, 2f) + 0.4f)) return null;
        Step fs = acrossFootStep();
        if (fs != null) footFor = seq;
        return fs;
    }

    /** At the far side: a hold for the feet under the climber, if they are still on their way there; then null: down from here. */
    private Step arrive() {
        if (!feetShown || arrived) return null;
        arrived = true;
        return footUnder((hands[0].x + hands[1].x) / 2 + dir * 0.5f, 1.3f) ? null : acrossFootStep();
    }

    /** Whether a foot hold of the traverse is no further than this to the side of a place. */
    private boolean footUnder(float x, float side) {
        for (Maker.Spot f : feet) if (f.y <= top - 2.9f && Math.abs(f.x - x) <= side) return true;
        return false;
    }

    /** Whether a foot hold is one of the low ones that carry the traverse. */
    private boolean low(Maker.Spot f) {
        return f.y <= top - FEET_UNDER_MIN + 0.6f;
    }

    private int lowFeet() {
        int n = 0;
        for (Maker.Spot f : feet) if (low(f)) n++;
        return n;
    }

    /** A hold for the feet well under the top row: the foot hold that is furthest behind goes out, or one left over from the way up. */
    private Step acrossFootStep() {
        Maker.Spot f = acrossFoot();
        if (f == null) return null;
        feet.add(f);
        // Out goes a hold the climber has long left behind, then one still up under the hands
        // (off the way up), then the one furthest behind. Never the new one.
        final float cx = (hands[0].x + hands[1].x) / 2;
        while (feet.size() > 2) {
            int out = 0;
            float worst = -1e9f;
            for (int i = 0; i < feet.size() - 1; i++) {
                Maker.Spot a = feet.get(i);
                float behind = dir * (cx - a.x), w = behind + (low(a) ? 0 : 4f) + (behind > 3.5f ? 8f : 0);
                if (w > worst) {
                    worst = w;
                    out = i;
                }
            }
            feet.remove(out);
        }
        past.clear();
        return new Step(f, FOOT, ACROSS, span());
    }

    private int handOf, stuck, settle, landing;
    private boolean walked, arrived;
    /** The hand move of the traverse (seq) that a foot hold has lit ahead of, this time round; -1 for none. */
    private int footFor = -1;

    private Step acrossStep(int m, Maker.Spot s, int lead) {
        Step st = hand(m, s, ACROSS, false);
        if (m == lead && dir * s.x >= dir * (dir > 0 ? maxX : minX) - 1.01f) atEdge = true;
        return st;
    }

    /**
     * A hold on the top row for a hand: the leading hand reaches on, the other comes along behind
     * it, each four columns at a move (so the hands are side by side, then five apart, and again).
     * Less where the hands were further apart to begin with, where the row has a gap, or at the
     * far side.
     */
    private Maker.Spot acrossHand(final int m, final int lead) {
        final Maker.Spot from = hands[m], stay = hands[1 - m];
        handOf = m;
        // As far as a hand goes: up to the far side and no further from the other hand than ACROSS_SPAN; the other comes up beside the leading one.
        final float gap = dir * (hands[lead].x - hands[1 - lead].x);
        final float want = Math.max(1f, Math.min(ACROSS_STEP, m == lead ? Math.min(ACROSS_SPAN - gap, dir * ((dir > 0 ? maxX : minX) - from.x)) : gap - 1f));
        return choose((c, e, relax) -> {
            // The top row; a row or two under it where the top has nothing in reach.
            if (c.y < top - (relax == 0 ? 1.6f : relax < 3 ? 2.6f : 4.2f)) return Float.NaN;
            float span = dist(c, stay);
            // Along a row of holds the hands can be further apart than on the way down.
            if (span > Math.max(cap(false, relax), ACROSS_SPAN) || crosses(m, c, stay)) return Float.NaN;
            // Never level with the feet.
            for (Maker.Spot f : feet) if (c.y < f.y + 1f) return Float.NaN;
            // Always onward; a hand that comes up from under the top row may come straight up.
            float adv = dir * (c.x - from.x), ahead = dir * (c.x - stay.x);
            boolean under = from.y < top - 2.6f;
            if (adv < (under ? -0.6f : 0.5f) || (under && c.y < from.y + 0.5f)) return Float.NaN;
            if (m == lead ? ahead < 0.4f : ahead > -0.4f) return Float.NaN;
            float k = 0.9f * e + 0.4f * grip(c, stay) + 0.3f * (top - c.y);
            if (under) return k + 0.3f * sq(span / 3f) - (m == lead ? 0.3f : 0.15f) * Math.min(adv, 2.5f);
            if (relax < 2 && adv < want - (relax == 0 ? 0.6f : 1.1f)) return Float.NaN;
            return k + 0.6f * Math.abs(adv - want);
        }, 0.08f);
    }

    /**
     * A hold for the feet well under the hands on the top row: the first right under the climber,
     * every one after it further on in the way the traverse is going.
     */
    private Maker.Spot acrossFoot() {
        final float cx = (hands[0].x + hands[1].x) / 2, lowHand = Math.min(hands[0].y, hands[1].y);
        // (Setting off: one foot hold under the climber, one a little further on. After that they go on with the hands.)
        final float want = cx + dir * (lowFeet() == 0 ? -0.3f : lowFeet() == 1 ? 1f : arrived ? 0.5f : 1.5f);
        return choose((c, e, relax) -> {
            float under = top - c.y;
            if (c.y > lowHand - 1.5f) return Float.NaN;
            if (under < FEET_UNDER_MIN - 0.4f * relax || under > FEET_UNDER_MAX + 0.5f * relax || Math.abs(c.x - cx) > 2.6f + 0.6f * relax) return Float.NaN;
            // On from the low foot holds there are; failing that, at least not back where the feet have been.
            for (Maker.Spot f : feet) if (low(f) && dir * (c.x - f.x) < (relax < 2 ? 0.9f : -0.6f)) return Float.NaN;
            return 0.6f * e + 0.25f * Math.abs(c.x - want) + 0.15f * Math.abs(under - FEET_UNDER);
        }, 0.08f);
    }

    // ------------------------------------- down: the feet lead (any feet: the higher hand goes under the other)

    private Step down() {
        final int hi = higher(), o = 1 - hi;
        if (!feetShown) {
            final Maker.Spot from = hands[hi], stay = hands[o];
            // The other hand is as low as hands go: this one comes down beside it.
            final boolean beside = stay.y <= HAND_FLOOR + 0.7f;
            Maker.Spot s = choose((c, e, relax) -> {
                float span = dist(c, stay), drop = stay.y - c.y;
                if (span > cap(false, relax) || crosses(hi, c, stay)) return Float.NaN;
                // Never under row 4: hanging lower than that with the feet on the kicker is too hard.
                if (c.y < HAND_FLOOR || c.y >= from.y || Math.abs(c.x - stay.x) > 2.6f + relax) return Float.NaN;
                if (beside ? c.y > HAND_STOP : drop < 0.4f) return Float.NaN;
                // Hanging under it on a steep wall: the best hold there is, and not far.
                return 1.3f * e + 0.6f * sq(span / small) + 0.6f * grip(c, stay) + (drop > 2.5f ? 0.3f * (drop - 2.5f) : 0)
                        + 0.35f * off(c, 0, 0.6f);
            }, 0.08f);
            if (s == null && stay.y > HAND_STOP) {
                // Nowhere for the higher hand to go under the other (one above the other at the
                // side of the wall, say): the lower hand goes on down instead.
                Maker.Spot t = choose((c, e, relax) -> {
                    float span = dist(c, from);
                    if (span > cap(false, relax) || crosses(o, c, from)) return Float.NaN;
                    if (c.y < HAND_FLOOR || c.y > stay.y - 0.4f || Math.abs(c.x - from.x) > 2.6f + relax) return Float.NaN;
                    return 1.3f * e + 0.6f * sq(span / small) + 0.6f * grip(c, from) + 0.35f * off(c, 0, 0.6f);
                }, 0.08f);
                if (t != null) return hand(o, t, DOWN, false);
            }
            if (s == null) {
                // Nothing lower that a hand may take: that was the way down.
                if (stay.y > HAND_STOP + 1.5f) return null;
                turnUp();
                return up();
            }
            Step st = hand(hi, s, DOWN, false);
            // Both hands on rows 4 to 6: up again from here.
            if (Math.max(hands[0].y, hands[1].y) <= HAND_STOP) turnUp();
            return st;
        }
        if (kicker) return land();
        if (feet.isEmpty()) {
            // Down already, with nothing lit for the feet: up again.
            if (Math.max(hands[0].y, hands[1].y) <= HAND_STOP) return land();
            // No foot hold yet (straight from the start): one well under the hands.
            final Maker.Spot ref = hands[o];
            Maker.Spot f = choose((c, e, relax) -> {
                float drop = ref.y - c.y;
                if (drop < 2.5f || drop > 5.5f + relax || Math.abs(c.x - ref.x) > 2.6f + relax) return Float.NaN;
                return 1.3f * e + 0.3f * Math.abs(drop - 3.5f);
            }, 0.08f);
            if (f == null) return null;
            feet.add(f);
            return foot(f);
        }
        Maker.Spot u = feet.get(0), l = feet.get(0);
        for (Maker.Spot f : feet) {
            if (f.y > u.y) u = f;
            if (f.y < l.y) l = f;
        }
        final Maker.Spot upper = u, lowerFoot = l, stay = hands[o], from = hands[hi];
        // The hands go no lower than row 4. The foot holds are all under that: the hands stop
        // here, and the feet go on to the kicker.
        if (upper.y < HAND_FLOOR) return land();
        // At the bottom of the board there is nothing further down for the feet.
        if (feet.size() == 2 && lowerFoot.y <= bottom + 1.1f) return land();
        if (feet.size() == 2 && upper.y - lowerFoot.y < 1f) {
            // The feet are level (off the traverse): one of them steps down first.
            Maker.Spot f = footBelow(lowerFoot, hi, lowerFoot);
            if (f == null) return noFoot(lowerFoot, hi, upper);
            feet.remove(upper);
            feet.add(f);
            return foot(f);
        }
        // The feet are a long way under the hands (straight off the top row), or the upper foot
        // hold is no hold for that hand: the higher hand comes down a hold first.
        boolean far = stay.y - upper.y > 3.4f || crosses(hi, upper, stay) || dist(upper, stay) > 7.5f || feet.size() < 2;
        if (far && stay.y - upper.y > 1.9f) {
            Maker.Spot s = handDown(hi, upper);
            if (s != null) return hand(hi, s, DOWN, false);
        }
        if (feet.size() < 2) {
            Maker.Spot f = footBelow(lowerFoot, 1 - hi, stay);
            if (f == null) return noFoot(lowerFoot, hi, upper);
            feet.add(f);
            return foot(f);
        }
        // The new foot hold will be a hand hold two holds on (if it is on row 4 or higher): for
        // the hand that moves now, with the other hand on what is the lower foot hold now.
        Maker.Spot f = footBelow(lowerFoot, hi, lowerFoot);
        if (f == null) return noFoot(lowerFoot, hi, upper);
        // The higher hand takes the upper foot hold; the other one, if that would cross the arms.
        int taker = crosses(hi, upper, stay) && !crosses(o, upper, from) ? o : hi;
        if (dist(upper, hands[1 - taker]) > 7.5f || crosses(taker, upper, hands[1 - taker])) {
            // Out of reach of the other hand, or across it: the higher hand comes closer first.
            return noFoot(null, hi, upper);
        }
        hands[taker] = upper;
        lastHand = taker;
        feet.remove(upper);
        feet.add(f);
        return foot(f);
    }

    /**
     * The end of a way down. The hands stop on rows 4 to 6: a foot hold on row 4 or higher is
     * still one a hand comes down onto, and a hand left above row 6 comes down beside the other.
     * The feet are on the bottom rows by then, and from there they step off on to the kicker,
     * which has holds but no lights: the foot holds go out one at a step, the lowest first, and
     * with the last one out only the two hand holds are lit. The next hold after that is the
     * first one up.
     */
    private Step land() {
        past.clear();
        if (feet.isEmpty()) {
            kicker = true;
            turnUp();
            return up();
        }
        Maker.Spot u = feet.get(0), l = feet.get(0);
        for (Maker.Spot f : feet) {
            if (f.y > u.y) u = f;
            if (f.y < l.y) l = f;
        }
        final int hi = higher(), o = 1 - hi;
        if (!kicker && u.y >= HAND_FLOOR) {
            // Still a hold for a hand: the higher one (the other, if that would cross the arms).
            feet.remove(u);
            int taker = crosses(hi, u, hands[o]) && !crosses(o, u, hands[hi]) ? o : hi;
            if (dist(u, hands[1 - taker]) > 7.5f) taker = 1 - taker;
            Step st;
            if (u.y >= hands[taker].y || dist(u, hands[1 - taker]) > 7.5f || crosses(taker, u, hands[1 - taker])) {
                // A hold neither hand can take just goes out.
                st = new Step(hands[lower()], lower(), DOWN, span());
            } else {
                hands[taker] = u;
                lastHand = taker;
                st = new Step(u, taker, DOWN, span());
            }
            if (feet.isEmpty()) {
                kicker = true;
                turnUp();
            }
            return st;
        }
        if (!kicker && landing < 3 && hands[hi].y > HAND_STOP) {
            // A hand is still above row 6: it comes down beside the other.
            landing++;
            Maker.Spot s = handLow(hi, u);
            if (s != null) return hand(hi, s, DOWN, false);
        }
        // The feet step off on to the kicker: the lowest foot hold goes out.
        kicker = true;
        feet.remove(l);
        Step st = new Step(hands[lower()], lower(), DOWN, span());
        if (feet.isEmpty()) turnUp();
        return st;
    }

    /**
     * No hold for the feet further down (or none the hands could follow to). On the bottom rows
     * that is the end of the board, and the way down ends (land()); higher up the higher hand
     * comes down a hold instead, and failing that the way down ends here.
     *
     * @param lowerFoot the lower foot hold; null when the end of the board is not the answer
     */
    private Step noFoot(Maker.Spot lowerFoot, int hi, Maker.Spot upper) {
        if (lowerFoot != null && lowerFoot.y <= bottom + 3.6f) return land();
        Maker.Spot s = handDown(hi, upper);
        if (s != null) return hand(hi, s, DOWN, false);
        Maker.Spot low = feet.get(0);
        for (Maker.Spot f : feet) if (f.y < low.y) low = f;
        return low.y <= bottom + 3.6f ? land() : null;
    }

    /**
     * A hold for the higher hand a little further down, above the feet and never under row 4:
     * under the other hand, or, when that hand is far off to a side, one that brings this hand
     * down and nearer to it.
     */
    private Maker.Spot handDown(int hi, Maker.Spot upper) {
        Maker.Spot s = handDown(hi, upper, false);
        return s != null ? s : handDown(hi, upper, true);
    }

    private Maker.Spot handDown(final int hi, final Maker.Spot upper, final boolean nearer) {
        final Maker.Spot stay = hands[1 - hi], from = hands[hi];
        final float was = dist(from, stay);
        return choose((c, e, relax) -> {
            float span = dist(c, stay), drop = stay.y - c.y;
            if (span > cap(false, relax) || crosses(hi, c, stay)) return Float.NaN;
            if (c.y < HAND_FLOOR || c.y >= from.y || c.y < upper.y + 0.9f) return Float.NaN;
            if (nearer ? c.y > from.y - 0.9f || span > was - 0.4f : drop < 0.4f || Math.abs(c.x - stay.x) > 2.6f + relax) return Float.NaN;
            return 1.3f * e + 0.6f * sq(span / small) + 0.6f * grip(c, stay) + (nearer ? 0 : 0.2f * Math.abs(drop - 1.8f)) + 0.2f * off(c, 0, 0.8f);
        }, 0.08f);
    }

    /** A hold on rows 4 to 6 for the hand that is still above them, beside the other hand or under it. */
    private Maker.Spot handLow(final int hi, final Maker.Spot upper) {
        final Maker.Spot stay = hands[1 - hi], from = hands[hi];
        return choose((c, e, relax) -> {
            float span = dist(c, stay);
            if (span > cap(false, relax) || crosses(hi, c, stay)) return Float.NaN;
            if (c.y < HAND_FLOOR || c.y > HAND_STOP || c.y >= from.y || c.y < upper.y + 0.9f || Math.abs(c.x - stay.x) > 2.6f + relax) return Float.NaN;
            return 1.3f * e + 0.6f * sq(span / small) + 0.6f * grip(c, stay) + 0.2f * off(c, 0, 0.8f);
        }, 0.08f);
    }

    /**
     * A hold for the feet under the lowest one: big, since a hand takes it later, and not far,
     * since that is how far apart the hands will be.
     *
     * @param taker the hand that will take it, with the other hand on "other" by then
     */
    private Maker.Spot footBelow(Maker.Spot under, int taker, Maker.Spot other) {
        Maker.Spot f = footBelow(under, taker, other, false);
        // Nothing that hand could take without crossing the other: the other hand takes it when its turn comes.
        return f != null || under.y <= bottom + 2.6f ? f : footBelow(under, taker, other, true);
    }

    private Maker.Spot footBelow(final Maker.Spot under, final int taker, final Maker.Spot other, final boolean anyHand) {
        final float body = (hands[0].x + hands[1].x) / 2;
        return choose((c, e, relax) -> {
            if (Math.abs(c.x - body) > 3.4f + 0.5f * relax) return Float.NaN;       // under the climber, not off to a side
            float drop = under.y - c.y, span = dist(c, under);
            if (drop < 1.2f - 0.2f * relax || drop > 2.8f + 0.4f * relax || span > cap(false, relax) + 0.4f) return Float.NaN;
            if (Math.abs(c.x - under.x) > 2.2f + 0.5f * relax || (!anyHand && crosses(taker, c, other))) return Float.NaN;
            // Along the line of this way down: straight under, or off on the diagonal.
            return 1.3f * e + 0.3f * Math.abs(drop - 2f) + 0.2f * sq(span / small) + 0.6f * grip(c, under) + 0.4f * off(c, 0, 0.5f);
        }, 0.08f);
    }

    private Step foot(Maker.Spot f) {
        past.clear();
        return new Step(f, FOOT, DOWN, span());
    }

    private static float sq(float v) {
        return v * v;
    }
}
