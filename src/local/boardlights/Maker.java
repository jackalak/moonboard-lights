package local.boardlights;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Sets problems with the models trained on benchmark problems (5+ to 7A): one model for each
 * board at each angle, and one for the mixed wall at each angle (tools/train_setter.py).
 *
 * A model is asked for one hold at a time and may only pick holds that are on the wall, within
 * reach of the holds it already has, so every result is a real problem: one or two start holds
 * low down, hand holds going up, a finish on the top row. Holds that mostly turn up in problems
 * harder than the grade asked for are steered away from.
 *
 * Every try is then climbed by Moves: which hand goes where, whether each hold is pulled straight
 * down, as a side pull, as a gaston or as an undercling, and what grade the holds and moves add
 * up to. Of several tries the one kept is close to the reach asked for and at, or a little under,
 * the grade asked for; a try that looks harder than asked loses out to one that looks easier.
 *
 * Plain Java (no Android), so it can be tested on a computer.
 */
public final class Maker {
    private static final int SEP_S = 1, SEP_M = 2, SEP_E = 3, EOS = 4;
    private static final int BOARD = 5, ANGLE = 6, GRADE0 = 7, LEN0 = 15;
    private static final int ROWS = 18;
    /** The hardest grade the models know: 7A. */
    public static final int MAX_GRADE = 7;
    /** How hard the setter is steered away from holds usual on problems more than a grade harder than asked. */
    public static float EASE = 0.8f;
    /** How much the second hold of a light is favoured when a problem is to have one (the models never saw one). */
    public static float PAIR = 3f;
    /** What each grade over the aim costs a try when the best is chosen. */
    public static float OVER = 1.0f;
    private static final int MAX_HOLDS = 16;
    public static final float HOLE_CM = 20f;
    /** The order of the mixed wall's hold sets in its model. */
    public static final String[] MIX_SETS = {"2016", "2017", "2019", "2024"};
    /**
     * Every layer of holds on the wall the app is set up for: MIX_SETS on ours. Another wall may
     * have other MoonBoard sets, or layers of own holds ("ownA", "ownB": jugs, no MoonBoard holds).
     */
    public static volatile String[] wallSets = MIX_SETS;

    /** A number for each layer: the model's for our wall's four sets, past them for any other. */
    static int setIndex(String set) {
        int i = java.util.Arrays.asList(MIX_SETS).indexOf(set);
        if (i >= 0) return i;
        i = java.util.Arrays.asList(wallSets).indexOf(set);
        return i < 0 ? -1 : MIX_SETS.length + i;
    }

    /** The wall's MoonBoard sets: what a jug of our own is measured against. */
    static String[] moonSets() {
        List<String> out = new ArrayList<>();
        for (String s : wallSets) if (!s.startsWith("own")) out.add(s);
        return out.toArray(new String[0]);
    }

    // The biggest move to aim for, in cm, at reach 1, 6 and 11, for each grade of Moves' estimate
    // (5+ ... 7A; what is asked for is turned into that by aim()). From 6B+ up the middle one sits
    // between the shorter quarter and the middle of what popular problems of the grade have (72 to
    // 89 cm at 6B+), a hold nearer than benchmarks usually go. Under that it comes down 4 cm a
    // grade, where the holds no longer get much better and shorter moves are what makes it easier.
    private static final int[][] REACH_CM = {
        {54, 68, 100}, {57, 72, 104}, {60, 76, 108}, {62, 80, 112},
        {64, 84, 120}, {68, 88, 124}, {70, 92, 128}, {72, 96, 132}
    };

    /**
     * The easiest grade a board's benchmarks have at an angle (0 = 5+). Asked for less, the
     * setter does what it can, but the holds are what they are and it comes out about this hard.
     * Board "mix..." is the mixed wall.
     */
    public static int easiest(String board, int angle) {
        boolean hard = board.startsWith("mix") || board.equals("2016") || board.equals("2024");
        if (angle == 25) return board.startsWith("mix") || board.equals("2024") ? 1 : 0;
        return hard ? 4 : 2;
    }

    /** The "feel" setting goes this many steps easier (-) and harder (+). */
    public static final int MAX_FEEL = 3;
    /** A problem may start on one hold only if the hold has this much room for two hands (HoldInfo.room). */
    public static final float ONE_START_ROOM = 0.35f;

    /**
     * What to aim for, on the scale of Moves' grade estimate (0 = 5+, may go under 0), so that the
     * problem feels like the grade asked for.
     *
     * The estimate was fitted to the grades other climbers logged for real problems. The problems
     * made here feel harder than their estimate: on our wall one made for 6A felt like 6B and one
     * made for 6B+ like 7A+. (The setter keeps the tries the estimate likes best, which are the
     * ones it underrates most.) A line through those two: felt = 1.67 * estimate + 1.33, so
     * estimate = 0.6 * felt - 0.8. Each step of "feel" moves it half a grade of estimate.
     *
     * That came out too easy: by half a grade (a 6B felt half-way to 6A+), and with holds added
     * for the feet by a whole one (a 6B felt like 6A+). So it aims that much higher.
     */
    public static float aim(int asked, int feel, boolean feet) {
        return aim25(asked, feel, feet);
    }

    private static float aim25(float asked, int feel, boolean feet) {
        return 0.6f * (asked + (feet ? 1f : 0.5f)) - 0.8f + 0.5f * Math.max(-MAX_FEEL, Math.min(MAX_FEEL, feel));
    }

    /** The other way round: what a problem with this estimate feels like (0 = 5+). */
    public static float felt(float estimate, int feel, boolean feet) {
        return (estimate + 0.8f - 0.5f * Math.max(-MAX_FEEL, Math.min(MAX_FEEL, feel))) / 0.6f - (feet ? 1f : 0.5f);
    }

    /**
     * The same holds are this many grades harder at 40 degrees than at 25 (ANGLE_STEPS). The
     * estimate of the same holds at 40 is a40(board) + B40 x their estimate at 25: measured on
     * 200 problems the setter made on each board (half made for 25 degrees, half for 40), the
     * two estimates were 2.2 apart on average: 2.3 on the mixed wall, 2.8 on 2016 and 2024, 1.6
     * on 2017 and 1.8 on 2019.
     */
    public static final int ANGLE_STEPS = 2;
    static final float B40 = 0.96f;

    static float a40(String board) {
        if (board == null || board.startsWith("mix")) return 2.33f;
        switch (board) {
            case "2016": return 2.81f;
            case "2024": return 2.88f;
            case "2017": return 1.62f;
            case "2019": return 1.81f;
            default: return 2.3f;
        }
    }

    /**
     * aim() for an angle. The aim above is the one for 25 degrees, the angle it was tuned at by
     * climbing. At 40 it is set so that the same holds get a grade two steps up: a problem
     * asked for as 6B at 40 is made of holds that would be asked for as 6A at 25.
     */
    public static float aim(int asked, int feel, boolean feet, int angle, String board) {
        if (angle == 25) return aim25(asked, feel, feet);
        return a40(board) + B40 * aim25(asked - ANGLE_STEPS, feel, feet);
    }

    /** felt() for an angle. Board "mix..." is the mixed wall. */
    public static float felt(float estimate, int feel, boolean feet, int angle, String board) {
        if (angle == 25) return felt(estimate, feel, feet);
        return felt((estimate - a40(board)) / B40, feel, feet) + ANGLE_STEPS;
    }

    /**
     * The aim that sets how long the moves are (targetCm, capCm). It is aim() without what was
     * added for "too easy": the length of the moves was right as it was.
     */
    public static float moveAim(int asked, int feel) {
        return 0.6f * asked - 0.8f + 0.5f * Math.max(-MAX_FEEL, Math.min(MAX_FEEL, feel));
    }

    /**
     * With the reach left at 6, the usual: mostly 6, now and then 5 or 7 (15 in 100 each), and
     * 8 for one problem in ten, so the problems don't all move alike. Any other setting is kept.
     */
    public static int variedReach(int reach, Random rnd) {
        if (reach != 6) return reach;
        int r = rnd.nextInt(20);
        return r < 2 ? 8 : r < 5 ? 5 : r < 8 ? 7 : 6;
    }

    /**
     * The mixed wall's start holds. The model for that wall starts nearly every problem between
     * the middle of one board and the middle of the other (in 100 tries, none on the left third of
     * the left board and one on the right third of the right board), although MoonBoard's own
     * problems start in every column. So there the start is not left to it: a place along the wall
     * is drawn evenly from end to end (startAt()), and the start holds are taken near it from the
     * holds that MoonBoard problems start on (at least START_USE of them, HoldInfo.starts), on
     * rows 3 to 7. (START_LOW is row 3 of a set that sits half a hold lower.)
     */
    public static final int START_USE = 5;
    public static final float START_LOW = 2.4f, START_HIGH = 7.1f, START_SIDE = 2.2f;
    /**
     * The hand holds after the start are never further below the lowest start hold than this, in
     * rows. (Half a row counts as level: two sets of the mixed wall sit half a hold lower than the
     * other two.) MoonBoard's own problems list low holds for the feet among their holds, and the
     * models learned it: 156 of 2,200 problems had one (4.18), 42 of 120 on the Mini 2020. Here a
     * hold for the feet is asked for with its own box and kept apart (Made.feet).
     */
    public static final float UNDER_START = 0.55f;
    /** With a place to start at: how often a problem starts on one hold, where the hold has room for both hands. */
    static final float ONE_START = 0.4f;

    public static boolean startHold(Spot s) {
        return !s.jug && s.starts >= START_USE && s.y >= START_LOW && s.y <= START_HIGH;
    }

    /** A hold a problem with a place to start at (Ask.startX) may start on: a start hold near it, or a jug of ours there. */
    private static boolean startsAt(Spot s, float startX) {
        return Math.abs(s.x - startX) <= START_SIDE && (s.jug ? s.y >= START_LOW && s.y <= START_HIGH : startHold(s));
    }

    /** A place for a problem to start, anywhere along the wall with a start hold near it; NaN if the wall has none. */
    public static float startAt(List<Spot> spots, Random rnd) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (Spot s : spots) {
            if (!startHold(s)) continue;
            lo = Math.min(lo, s.x);
            hi = Math.max(hi, s.x);
        }
        if (lo > hi) return Float.NaN;
        // (A hold further out than the outermost holds are: those come up as often as the rest.)
        for (int tries = 0; tries < 40; tries++) {
            float x = lo - 1f + rnd.nextFloat() * (hi - lo + 2f);
            for (Spot s : spots) if (startHold(s) && Math.abs(s.x - x) <= START_SIDE) return x;
        }
        return Float.NaN;
    }

    /**
     * The mixed wall's problems use both boards, except those that start further than this many
     * holes from where the boards meet (the outer half of a board): they may stay on their board.
     * Measured over 280 problems with every start made to reach the other board: from the outer
     * thirds of the wall the problems came out 13 to 14 holes wide, and 57 to 71% of them had a
     * crossed or doubly awkward move (Moves.awkward); free to stay (560 problems), 5 to 8 holes
     * wide and 0 to 3%.
     */
    public static final float ONE_BOARD_FROM = 5.5f;

    /**
     * The mixed wall: when the best problem from the place drawn is harder than asked by more than
     * this (in grade steps of the estimate), another place is drawn, up to three in all. The
     * easiest grades cannot be set from everywhere: at 40 degrees the left board's two sets have
     * no benchmark under 6B+. Of 40 problems asked at 6A+ at 40 degrees, 25 were this much too hard
     * without it and 11 with it (4.17, which started where the model liked: 29).
     */
    public static final float START_OVER = 0.75f;

    /** Whether a problem that starts at this place (Ask.startX) on the mixed wall may stay on its own board. */
    public static boolean oneBoard(float startX, List<Spot> spots) {
        if (Float.isNaN(startX)) return false;
        float left = -Float.MAX_VALUE, right = Float.MAX_VALUE;     // the boards' edges where they meet
        for (Spot s : spots) {
            if (s.led >= 1000) right = Math.min(right, s.x);
            else left = Math.max(left, s.x);
        }
        if (left == -Float.MAX_VALUE || right == Float.MAX_VALUE) return false;
        return Math.abs(startX - (left + right) / 2) > ONE_BOARD_FROM;
    }

    /** What is asked of the setter for one problem. */
    public static final class Ask {
        /** The grade to aim for on the scale of Moves' estimate (aim()). */
        public float aim;
        /** The grade that was asked for (0 = 5+), where the caller says; else it is worked back from the aim. */
        public int asked = Integer.MIN_VALUE;
        /**
         * The mixed wall, twice as wide as one board: its problems go sideways much more, and that
         * is where the awkward moves come from (see rank()). They count against a try at every grade.
         */
        public boolean wide;
        /**
         * The mixed wall: where along the wall the problem starts (startAt()). Its start holds are
         * then holds MoonBoard problems start on (startHold()), within START_SIDE holes of here.
         * NaN: wherever the model starts, on any hold up to row 6.
         */
        public float startX = Float.NaN;
        /** The same for the length of the moves (moveAim()). */
        public float moveAim;
        public int angle = 40, length = 3, reach = 6;
        public float temperature = 1f;
        /**
         * The mixed wall: how many lights may have both their holds in the problem (the hold above
         * the light and the one beside it, 14 cm apart; the light then shows red). 0 = none.
         */
        public int pairs;
        /** A gaston with no hold under it gets one for a foot (the easier grades). */
        public boolean gastonFeet;
        /** The holds a foot may be given (on the home wall: only those above their light); null = any. */
        public List<Spot> footSpots;
        /**
         * How much our own jugs are favoured, for a problem easier than the MoonBoard holds give:
         * 0 = a jug now and then; each 1.4 doubles their share twice over.
         */
        public float jugBias;
    }

    /**
     * The biggest move to aim for, in cm, for an aim (see aim(); 0 = 5+) and a reach setting
     * (1-11, 6 = usual). Under 5+ the moves go on getting shorter, 4 cm a grade.
     */
    public static float targetCm(float aim, int reach) {
        float a = Math.max(-2f, Math.min(REACH_CM.length - 1, aim)), under = Math.max(0, -a);
        a = Math.max(0, a);
        int lo = (int) a, hi = Math.min(REACH_CM.length - 1, lo + 1);
        float f = a - lo;
        float[] t = new float[3];
        for (int k = 0; k < 3; k++) t[k] = REACH_CM[lo][k] + (REACH_CM[hi][k] - REACH_CM[lo][k]) * f - (k == 0 ? 3 : 4) * under;
        int r = Math.max(1, Math.min(11, reach));
        return r <= 6 ? t[0] + (t[1] - t[0]) * (r - 1) / 5f : t[1] + (t[2] - t[1]) * (r - 6) / 5f;
    }

    /** No move may be longer than this, in cm: a little over the target, and never more than a climber spans. */
    public static float capCm(float aim, int reach) {
        int r = Math.max(1, Math.min(11, reach));
        return Math.min(targetCm(aim, reach) + 10, 150 + (r - 6) * 8);
    }

    /** A hold the setter may use. */
    public static final class Spot {
        public final String set;
        public final int pos;         // column * 18 + row - 1
        public final float x, y;      // on the wall, in holes
        public final int led;         // two hold sets of one board share its lights
        public final Moves.Hold hold;
        final int token;              // in the model, counted from its first hold
        /** One of our own jugs, in a spot with no MoonBoard hold: the model has never seen it. */
        public final boolean jug;
        /** How many MoonBoard problems start on this hold (HoldInfo.starts); none on a jug of our own. */
        public final int starts;

        /**
         * A jug of our own: as good as the best MoonBoard hold here (best = its usual grade and how
         * hard it is to hold, see best()), held from any side, with room for both hands.
         */
        Spot(String set, int pos, float x, float y, int led, int token, String label, float[] best) {
            this.set = set;
            this.pos = pos;
            this.x = x;
            this.y = y;
            this.led = led;
            this.token = token;
            this.jug = true;
            this.starts = 0;
            this.hold = new Moves.Hold(x, y, 0f, best[0], label + " jug", 1f, best[1], true);
        }

        Spot(String set, int pos, float x, float y, int led, int token, HoldInfo info, int angle, String label) {
            this.set = set;
            this.pos = pos;
            this.x = x;
            this.y = y;
            this.led = led;
            this.token = token;
            this.jug = false;
            this.starts = info.starts[pos];
            this.hold = new Moves.Hold(x, y, info.arrow[pos], info.grade(pos, angle), label, info.room[pos], info.hard(pos, angle),
                    false, info.fromLeft[pos], info.fromRight[pos], info.sideLeft[pos], info.sideRight[pos]);
        }

        public String name() {
            return String.valueOf((char) ('A' + pos / ROWS)) + (pos % ROWS + 1);
        }
    }

    /**
     * What our own jugs are taken to be: one of the board's best holds at this angle. Its usual
     * grade and how hard it is to hold are those of the hold one in twenty is better than (the
     * very best few are freaks of the numbers). On the mixed wall, of all its hold sets together.
     */
    static float[] best(int angle, String... sets) {
        List<Float> grades = new ArrayList<>(), hards = new ArrayList<>();
        for (String set : sets) {
            HoldInfo info = HoldInfo.of(set);
            for (int pos = 0; pos < 11 * ROWS; pos++) {
                if (info.sure[pos] == 0 && info.hard(pos, angle) == 0) continue;      // nothing known of it
                grades.add(info.grade(pos, angle));
                hards.add(info.hard(pos, angle));
            }
        }
        if (grades.isEmpty()) return new float[]{angle == 25 ? 1f : 3f, -1.5f};
        java.util.Collections.sort(grades);
        java.util.Collections.sort(hards);
        return new float[]{grades.get(grades.size() / 20), Math.min(0, hards.get(hards.size() / 20))};
    }

    /** Tells where our own jugs are (see Board.jugSpot); null when there are none. */
    public interface Jugs {
        boolean at(String set, String hold);
    }

    public static volatile Jugs jugs;

    /** One board's holds that are on the wall. */
    public static List<Spot> boardSpots(String board, boolean[] onWall, int rows, int angle) {
        return boardSpots(board, onWall, null, rows, angle);
    }

    /** @param jug where our own jugs are, like onWall; may be null */
    public static List<Spot> boardSpots(String board, boolean[] onWall, boolean[] jug, int rows, int angle) {
        HoldInfo info = HoldInfo.of(board);
        final float[] best = best(angle, board);
        List<Spot> out = new ArrayList<>();
        for (int pos = 0; pos < onWall.length; pos++) {
            int row = pos % ROWS + 1;
            if (row > rows) continue;
            String name = String.valueOf((char) ('A' + pos / ROWS)) + row;
            if (onWall[pos]) out.add(new Spot(board, pos, pos / ROWS, row, pos, pos, info, angle, name));
            else if (jug != null && jug[pos]) out.add(new Spot(board, pos, pos / ROWS, row, pos, pos, name, best));
        }
        return out;
    }

    /** The mixed wall's holds: all four hold sets, each where it really is. */
    public static List<Spot> mixSpots(java.util.Map<String, boolean[]> walls, int angle) {
        return mixSpots(walls, null, angle);
    }

    public static List<Spot> mixSpots(java.util.Map<String, boolean[]> walls, java.util.Map<String, boolean[]> jugWalls, int angle) {
        List<Spot> out = new ArrayList<>();
        final float[] best = best(angle, moonSets());
        for (String set : wallSets) {
            final int s = setIndex(set);
            boolean[] on = walls.get(set), jug = jugWalls == null ? null : jugWalls.get(set);
            if (on == null) continue;
            HoldInfo info = HoldInfo.of(set);
            for (int pos = 0; pos < on.length; pos++) {
                boolean j = !on[pos] && jug != null && jug[pos];
                if (!on[pos] && !j) continue;
                int row = pos % ROWS + 1;
                String name = set + " " + (char) ('A' + pos / ROWS) + row;
                float x = ProblemSetter.wallX(set, pos / ROWS), y = ProblemSetter.wallY(set, row);
                int led = (ProblemSetter.sideB(set) ? 1000 : 0) + pos, token = s * 11 * ROWS + pos;
                out.add(j ? new Spot(set, pos, x, y, led, token, name, best) : new Spot(set, pos, x, y, led, token, info, angle, name));
            }
        }
        return out;
    }

    /**
     * One hold by its name ("E5"): on a board by itself, or (wall = true) in one of the mixed
     * wall's four hold sets, where it really is. Null if there is no such hold.
     */
    public static Spot spot(String set, String name, boolean wall, int angle) {
        int si = setIndex(set);
        if (name == null || name.length() < 2 || (wall && si < 0)) return null;
        int col = name.charAt(0) - 'A', row;
        try {
            row = Integer.parseInt(name.substring(1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (col < 0 || col >= 11 || row < 1 || row > ROWS) return null;
        int pos = col * ROWS + row - 1;
        Jugs j = jugs;
        boolean jug = j != null && j.at(set, name);
        HoldInfo info = HoldInfo.of(set);
        if (!wall) return jug ? new Spot(set, pos, col, row, pos, pos, name, best(angle, set)) : new Spot(set, pos, col, row, pos, pos, info, angle, name);
        float x = ProblemSetter.wallX(set, col), y = ProblemSetter.wallY(set, row);
        int led = (ProblemSetter.sideB(set) ? 1000 : 0) + pos, token = si * 11 * ROWS + pos;
        return jug ? new Spot(set, pos, x, y, led, token, set + " " + name, best(angle, moonSets())) : new Spot(set, pos, x, y, led, token, info, angle, set + " " + name);
    }

    /** A problem that was made. */
    public static final class Made {
        public final List<Spot> start = new ArrayList<>(), moves = new ArrayList<>(), end = new ArrayList<>();
        /** Holds added for the feet; not part of the moves. */
        public final List<Spot> feet = new ArrayList<>();
        /** Those of the feet that were put under a gaston (gastonFeet()). */
        public final List<Spot> underGaston = new ArrayList<>();
        /** Average log-probability per choice: nearer 0 = more like the benchmarks. */
        public double score;
        /** The biggest move, in holes. */
        public float crux;
        /** The grade the holds and moves add up to (0 = 5+), with a fraction. */
        public float grade;
        public Moves.Beta beta;

        /** The share of the hand holds that are jugs of our own. */
        public float jugShare() {
            int n = 0, j = 0;
            for (List<Spot> l : java.util.Arrays.asList(start, moves, end)) {
                for (Spot s : l) {
                    n++;
                    if (s.jug) j++;
                }
            }
            return n == 0 ? 0 : (float) j / n;
        }

        public List<Spot> all() {
            List<Spot> a = new ArrayList<>(start);
            a.addAll(moves);
            a.addAll(end);
            return a;
        }

        long signature() {
            long h = 17;
            for (Spot p : start) h = h * 1000003 + p.token + 1;
            h = h * 31 + 7;
            for (Spot p : moves) h = h * 1000003 + p.token + 1;
            h = h * 31 + 7;
            for (Spot p : end) h = h * 1000003 + p.token + 1;
            return h;
        }

        /** The lights that have both their holds in the problem: each as {the lower hold, the upper one}. */
        public List<Spot[]> sharedLights() {
            List<Spot[]> out = new ArrayList<>();
            List<Spot> all = all();
            for (int i = 0; i < all.size(); i++) {
                for (int j = i + 1; j < all.size(); j++) {
                    Spot a = all.get(i), b = all.get(j);
                    if (a.led == b.led && a != b) out.add(a.y <= b.y ? new Spot[]{a, b} : new Spot[]{b, a});
                }
            }
            return out;
        }

        /** How many of the hand holds after the start are below the lowest start hold (by more than UNDER_START). */
        public int underStart() {
            float low = Float.MAX_VALUE;
            for (Spot s : start) low = Math.min(low, s.y);
            int n = 0;
            for (Spot s : moves) if (s.y < low - UNDER_START) n++;
            for (Spot s : end) if (s.y < low - UNDER_START) n++;
            return n;
        }

        /** True if the problem has a hand hold on each of the mixed wall's two boards. */
        public boolean onBothBoards() {
            boolean a = false, b = false;
            for (Spot s : all()) {
                if (s.led >= 1000) b = true;
                else a = true;
            }
            return a && b;
        }
    }

    /**
     * After measure(): the grade for the editor's "Guess". The window nets' where they have one
     * (WindowNet: the board's own net on a single board, the net of all boards on the mixed
     * wall), else the old net's (Moves.guess). Either way never more than a grade and a half
     * from the straight line: a net can go anywhere on a kind of problem it has not seen.
     */
    public static float guess(Made m, int angle) {
        if (m.beta == null) return m.grade;
        List<Spot> spots = m.all();
        List<Moves.Hold> all = holds(spots);
        float n = WindowNet.guess(m.beta, all, ids(spots), angle);
        if (Float.isNaN(n)) return Moves.guess(m.beta, all, angle);
        float line = Moves.grade(m.beta, all, angle);
        return Math.max(0, Math.min(18, Math.max(line - 1.5f, Math.min(line + 1.5f, n))));
    }

    /** Every hold's set and name for the window nets: "2016:C8", a jug of our own "2016:*C8". */
    static java.util.Map<Moves.Hold, String> ids(List<Spot> l) {
        java.util.Map<Moves.Hold, String> out = new java.util.IdentityHashMap<>();
        for (Spot s : l) out.put(s.hold, s.set + ":" + (s.jug ? "*" : "") + s.name());
        return out;
    }

    static List<Moves.Hold> holds(List<Spot> l) {
        List<Moves.Hold> out = new ArrayList<>();
        for (Spot s : l) out.add(s.hold);
        return out;
    }

    /** Climbs the problem: fills in its biggest move, its moves and the grade they add up to. */
    public static void measure(Made m, int angle) {
        List<float[]> pts = new ArrayList<>();
        for (Spot s : m.all()) pts.add(new float[]{s.x, s.y});
        m.crux = ProblemSetter.crux(pts);
        m.beta = Moves.solve(holds(m.start), holds(m.moves), holds(m.end), false, holds(m.feet));
        m.grade = Moves.grade(m.beta, holds(m.all()), angle);
    }

    /**
     * Up to this grade asked for (6B), a gaston gets a hold under it for a foot. From 6B+ on it is
     * left bare, and the problem counts as that much harder (Moves.BARE_GRADE).
     */
    public static final int GASTON_FOOT_TO = 3;

    /**
     * Puts a hold for a foot under every gaston that has none (into m.feet and m.underGaston), and
     * climbs the problem again. The hold: at most one and a half holes to the side of the gaston
     * and three to eight holes below it, best five or six below and straight under, with its edge on top, and one from easy problems. Like every hold for the feet it
     * must be no use to the hands: with it the easiest way up may not get easier, and it is not
     * right next to another hold of the problem.
     */
    public static void gastonFeet(Made m, List<Spot> spots, int angle, Random rnd) {
        for (int round = 0; round < 3 && m.beta != null; round++) {
            Moves.Step bare = null;
            for (Moves.Step st : m.beta.steps) if (st.bare) bare = bare == null ? st : bare;
            if (bare == null) return;
            List<Spot> all = m.all();
            java.util.Set<Integer> leds = new java.util.HashSet<>();
            for (Spot s : all) leds.add(s.led);
            for (Spot s : m.feet) leds.add(s.led);
            List<Moves.Hold> start = holds(m.start), between = holds(m.moves), end = holds(m.end);
            final float base = Moves.solve(start, between, end, true).cost;
            List<Spot> good = new ArrayList<>();
            final List<Float> cost = new ArrayList<>();
            for (Spot s : spots) {
                if (leds.contains(s.led) || !Moves.underGaston(bare.to, s.x, s.y)) continue;
                boolean bad = false;
                for (Spot h : all) bad |= dist(s, h) < 1.4f;
                for (Spot f : m.feet) bad |= dist(s, f) < 1.4f;
                if (bad) continue;
                good.add(s);
                cost.add(Math.abs(bare.to.y - s.y - 5.5f) + 0.8f * Math.abs(s.x - bare.to.x)
                        + (s.hold.arrow < 0 ? 0.3f : 0.6f * (1 + s.hold.py())) + 0.25f * s.hold.grade + 0.5f * rnd.nextFloat());
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < good.size(); i++) order.add(i);
            java.util.Collections.sort(order, (a, b) -> Float.compare(cost.get(a), cost.get(b)));
            Spot foot = null;
            for (int k = 0; k < order.size() && k < 6 && foot == null; k++) {
                Spot s = good.get(order.get(k));
                List<Moves.Hold> with = new ArrayList<>(between);
                with.add(s.hold);
                for (Spot f : m.feet) with.add(f.hold);
                Moves.Beta b = Moves.solve(start, with, end, true);
                if (!b.steps.isEmpty() && b.cost >= base - 0.05f) foot = s;       // the hands have no use for it
            }
            if (foot == null) return;                 // nothing fits: the gaston stays bare, and is counted so
            m.feet.add(foot);
            m.underGaston.add(foot);
            measure(m, angle);
        }
    }

    private final SetterModel model;
    private float[] logits = new float[0], nudge = new float[0];
    private int[] cand = new int[0];

    public Maker(SetterModel model) {
        this.model = model;
    }

    /** One problem, or null if the model painted itself into a corner (rare). */
    public Made one(List<Spot> spots, Ask q, Random rnd) {
        final float aim = q.aim, temperature = q.temperature;
        final int angle = q.angle, length = q.length, reach = q.reach;
        final int n0 = spots.size() + 1;
        if (logits.length < n0) {
            logits = new float[n0];
            nudge = new float[n0];
            cand = new int[n0];
        }
        final float cap = capCm(q.moveAim, reach) / HOLE_CM;
        final boolean anchored = !Float.isNaN(q.startX);
        // Long-reach settings nudge the model toward far holds, short ones toward near holds.
        final float pull = 0.12f * (Math.max(1, Math.min(11, reach)) - 6);
        float top = 0;
        for (Spot s : spots) top = Math.max(top, s.y);
        final float topRow = top - 0.6f;
        model.reset();
        model.step(BOARD);
        model.step(ANGLE);
        model.step(GRADE0 + Math.max(0, Math.min(MAX_GRADE, Math.round(aim))));
        model.step(LEN0 + Math.max(0, Math.min(3, length)));
        model.step(SEP_S);

        Made out = new Made();
        java.util.Set<Integer> leds = new java.util.HashSet<>();
        List<Spot> picked = new ArrayList<>();
        int segment = 0;                        // 0 start holds, 1 hand holds, 2 finish holds
        float lastY = -1, lastX = -1, highest = 0, lowStart = 0;
        double logp = 0;
        int choices = 0;
        // Both holds of one light: from this hold on, the second hold of a light is welcome.
        int pairs = 0;
        final int pairFrom = q.pairs > 0 ? rnd.nextInt(5) : 0;
        for (int guard = 0; guard < model.maxLen - 7; guard++) {
            int n = 0, jugCount = 0;
            float bestReal = Float.NEGATIVE_INFINITY;
            List<Spot> here = segment == 0 ? out.start : segment == 1 ? out.moves : out.end;
            boolean mayAdd = segment == 1 ? picked.size() < MAX_HOLDS - 1 : here.size() < 2;
            if (mayAdd) {
                for (int i = 0, size = spots.size(); i < size; i++) {
                    Spot s = spots.get(i);
                    // The other hold of a light that is in the problem already: only when asked for.
                    final boolean second = leds.contains(s.led);
                    if (second && (pairs >= q.pairs || picked.size() < pairFrom || picked.contains(s))) continue;
                    if (s.y < lastY || (s.y == lastY && s.x <= lastX)) continue;   // holds come bottom to top
                    // Start low; on the mixed wall, on a start hold of MoonBoard's near the place drawn for it.
                    if (segment == 0 && (anchored ? !startsAt(s, q.startX) : s.y > 6)) continue;
                    if (segment > 0 && s.y < lowStart - UNDER_START) continue;     // never under the start holds
                    if (segment == 2 && (s.y < topRow || s.y < highest)) continue; // finish on the top row
                    if (segment == 1 && s.y >= topRow) continue;                   // which is for finishing
                    float far = 0;
                    if (!picked.isEmpty()) {
                        far = nearest(picked, s);
                        if (far > cap || cruxWith(picked, s) > cap) continue;
                    }
                    cand[n] = i;
                    // Holds that mostly turn up in harder problems are steered away from.
                    nudge[n] = pull * far - EASE * Math.max(0, s.hold.grade - aim - 1f) + (second ? PAIR : 0);
                    if (s.jug) {
                        logits[n++] = Float.NaN;        // filled in below
                        jugCount++;
                    } else {
                        // (A start hold at a place the model never starts: by how many problems start on it.)
                        logits[n] = segment == 0 && anchored ? 0.5f * (float) Math.log(s.starts) : model.score(model.pos0 + s.token);
                        bestReal = Math.max(bestReal, logits[n++]);
                    }
                }
            }
            int next = segment == 0 ? SEP_M : segment == 1 ? SEP_E : EOS;
            boolean mayMoveOn = segment == 1 || !here.isEmpty();
            // Starting on one hold is with both hands on it: not on a hold without room for two.
            if (segment == 0 && here.size() == 1 && n > 0 && here.get(0).hold.room < ONE_START_ROOM) mayMoveOn = false;
            float nextScore = mayMoveOn ? model.score(next) : Float.NEGATIVE_INFINITY;
            if (mayMoveOn && segment == 0 && anchored && n > 0) {
                // One start hold or two: not the model's to say here either. (Our jugs have no score yet.)
                double sum = 0;
                for (int i = 0; i < n; i++) if (!Float.isNaN(logits[i])) sum += Math.exp(logits[i]);
                if (sum > 0) nextScore = (float) (Math.log(sum) + Math.log(ONE_START / (1 - ONE_START)));
            }
            if (jugCount > 0) {
                // The model has never seen our jugs. Together they get about half the chance of
                // the hold it likes best here, so that a jug turns up now and then.
                float base = Math.max(bestReal, nextScore);
                float each = (base == Float.NEGATIVE_INFINITY ? 0 : base) - (float) Math.log(jugCount) - 0.7f + q.jugBias;
                for (int i = 0; i < n; i++) if (Float.isNaN(logits[i])) logits[i] = each;
            }
            if (mayMoveOn) {
                cand[n] = -1;
                nudge[n] = 0;
                logits[n++] = nextScore;
            }
            if (n == 0) return null;
            int pick = sample(n, temperature, rnd);
            logp += logProb(n, pick);
            choices++;
            if (cand[pick] < 0) {
                model.step(next);
                if (next == EOS) break;
                if (segment == 0) {
                    lowStart = Float.MAX_VALUE;
                    for (Spot s : out.start) lowStart = Math.min(lowStart, s.y);
                }
                segment++;
                lastY = lastX = -1;
                continue;
            }
            Spot s = spots.get(cand[pick]);
            if (!s.jug) model.step(model.pos0 + s.token);
            if (!leds.add(s.led)) pairs++;
            picked.add(s);
            here.add(s);
            lastY = s.y;
            lastX = s.x;
            highest = Math.max(highest, s.y);
        }
        if (out.start.isEmpty() || out.end.isEmpty()) return null;
        out.score = logp / Math.max(1, choices);
        measure(out, angle);
        if (q.gastonFeet) gastonFeet(out, q.footSpots != null ? q.footSpots : spots, angle, rnd);
        return out;
    }

    private static float nearest(List<Spot> have, Spot s) {
        float best = Float.MAX_VALUE;
        for (int i = 0, n = have.size(); i < n; i++) {
            Spot h = have.get(i);
            float dx = s.x - h.x, dy = s.y - h.y;
            best = Math.min(best, dx * dx + dy * dy);
        }
        return (float) Math.sqrt(best);
    }

    private static float cruxWith(List<Spot> have, Spot s) {
        List<float[]> pts = new ArrayList<>();
        for (Spot h : have) pts.add(new float[]{h.x, h.y});
        pts.add(new float[]{s.x, s.y});
        return ProblemSetter.crux(pts);
    }

    private int sample(int n, float temperature, Random rnd) {
        float max = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) max = Math.max(max, logits[i] + nudge[i]);
        double sum = 0;
        double[] p = new double[n];
        for (int i = 0; i < n; i++) {
            p[i] = Math.exp((logits[i] + nudge[i] - max) / temperature);
            sum += p[i];
        }
        double x = rnd.nextDouble() * sum;
        for (int i = 0; i < n; i++) {
            x -= p[i];
            if (x <= 0) return i;
        }
        return n - 1;
    }

    private double logProb(int n, int pick) {
        float max = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) max = Math.max(max, logits[i]);
        double sum = 0;
        for (int i = 0; i < n; i++) sum += Math.exp(logits[i] - max);
        return logits[pick] - max - Math.log(sum);
    }

    /** Several tries, shared out over threads (each with its own decoder on the same weights). */
    public static List<Made> several(final SetterModel shared, java.util.concurrent.ExecutorService pool, int threads,
                                     final List<Spot> spots, final Ask q, int tries, Random rnd)
            throws InterruptedException, java.util.concurrent.ExecutionException {
        List<java.util.concurrent.Future<List<Made>>> parts = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int share = tries / threads + (t < tries % threads ? 1 : 0);
            final long seed = rnd.nextLong();
            if (share == 0) continue;
            parts.add(pool.submit(() -> {
                Maker mk = new Maker(new SetterModel(shared));
                Random r = new Random(seed);
                List<Made> l = new ArrayList<>();
                for (int i = 0; i < share && !Thread.currentThread().isInterrupted(); i++) {
                    Made m = mk.one(spots, q, r);
                    if (m != null) l.add(m);
                }
                return l;
            }));
        }
        List<Made> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        try {
            for (java.util.concurrent.Future<List<Made>> f : parts) {
                for (Made m : f.get()) if (seen.add(m.signature())) out.add(m);
            }
        } finally {
            // Stopped half-way: the other threads needn't finish either.
            for (java.util.concurrent.Future<List<Made>> f : parts) f.cancel(true);
        }
        return out;
    }

    /**
     * How good a try is. What the model thinks of it, less: 0.02 for each cm its biggest move is
     * off the target; 1.0 for each grade its moves and holds come out over the aim (a harder
     * problem than asked is the worse miss), and 0.25 for each grade under it; 0.3 for each hold
     * no hand needs; and on the easier grades, 0.25 for each gaston and undercling.
     *
     * And for every awkward move (Moves.awkward: a cross of the hands, a gaston taken with the
     * other hand on a gaston, a match in the middle on a hold that is tight for two hands, a hold
     * come to from its hard side): 3.0 up to 6B, which all but rules it out there, and 0.6 up to 6C.
     * Above that such a move is part of the climbing and only counts through the grade it adds
     * (Moves.feel). On the wall these were what made easy problems feel harder than their grade.
     *
     * On the mixed wall (Ask.wide) it is 3.0 up to 6B, 1.5 up to 6C and 0.75 above: a problem there
     * is ten holes wide where one on a single board is four, and of the problems 4.14 set there
     * four in five had such a move (one in twenty on one board, up to 6B).
     */
    public static double rank(Made m, Ask q) {
        final float aim = q.aim;
        double off = m.grade - aim;
        double r = m.score - 0.02 * Math.abs(m.crux * HOLE_CM - targetCm(q.moveAim, q.reach))
                - (off > 0 ? OVER * off : -0.25 * off);
        if (m.beta != null) {
            r -= 0.3 * m.beta.skipped.size();
            if (aim <= 3) r -= 0.25 * (m.beta.count(Moves.GASTON) + m.beta.count(Moves.UNDER));
            float asked = q.asked != Integer.MIN_VALUE ? q.asked : felt(aim, 0, false, q.angle, null);
            r -= (asked <= 3.5f ? 3.0 : asked <= 5.5f ? (q.wide ? 1.5 : 0.6) : q.wide ? 0.75 : 0) * Moves.awkward(m.beta);
        }
        // Asked for easier than the MoonBoard holds give: the tries with the most jugs.
        if (q.jugBias > 0) r += 2.5 * Math.min(0.7f, m.jugShare());
        return r;
    }

    // ------------------------------------------------------------------ feet
    //
    // Every hold can be a hand hold too, so a hold for the feet is only added where the feet have
    // nothing, and only if grabbing it would not help: with it, the easiest way up for the hands
    // (Moves.solve) must not get any easier, it may not be within reach of a higher hold more
    // easily than the hold that is meant to be used, and it is never right next to a hold of
    // the problem. Where the feet are for each move comes from the moves themselves: the feet
    // sit two and a half to six holes below the chest, at most three holes to the side.

    private static boolean stands(float[] chest, float x, float y) {
        float dy = chest[1] - y;
        return dy >= 2.5f && dy <= 6f && Math.abs(x - chest[0]) <= 3f;
    }

    /**
     * Adds holds for the feet (into m.feet), at most max of them.
     *
     * @param spots every hold on the wall the feet may use
     */
    /**
     * The kicker's holds for the feet, where the spots are ({x, y} in holes; see Kicker). They
     * have no lights: a position they serve needs no lit hold for the feet.
     */
    public static volatile float[][] kicker = Kicker.of(18);

    public static void addFeet(Made m, List<Spot> spots, int max, Random rnd) {
        addFeet(m, spots, max, true, rnd);
    }

    /**
     * @param handsMay the holds added light like any other, so the hands may take them: one is
     *                 only added where that opens no easier way. False: they are for the feet only
     *                 (lit red), and the best hold to stand on is taken whatever the hands could
     *                 do with it.
     */
    public static void addFeet(Made m, List<Spot> spots, int max, boolean handsMay, Random rnd) {
        m.feet.retainAll(m.underGaston);
        max += m.feet.size();
        if (m.beta == null || m.beta.steps.isEmpty()) return;
        List<Spot> all = m.all();
        java.util.Set<Integer> leds = new java.util.HashSet<>();
        for (Spot s : all) leds.add(s.led);
        List<Moves.Hold> start = holds(m.start), between = holds(m.moves), end = holds(m.end);
        final float base = Moves.solve(start, between, end, true).cost;
        // Where the chest is for each position on the way up, lowest first.
        List<float[]> chests = new ArrayList<>();
        for (Moves.Step st : m.beta.steps) {
            float[] c = Moves.body(st.to, st.other);
            chests.add(new float[]{c[0], c[1], st.to.x, st.to.y, st.other.x, st.other.y});
        }
        for (float[] chest : chests) {
            if (m.feet.size() >= max) break;
            if (chest[1] < 2.5f) continue;                 // so low that the feet are on the ground or the kickboard
            boolean footed = false;
            for (float[] k : kicker) footed |= stands(chest, k[0], k[1]);
            for (Spot s : all) {
                boolean inHand = (s.x == chest[2] && s.y == chest[3]) || (s.x == chest[4] && s.y == chest[5]);
                footed |= !inHand && stands(chest, s.x, s.y);
            }
            for (Spot s : m.feet) footed |= stands(chest, s.x, s.y);
            if (footed) continue;
            List<Spot> good = new ArrayList<>();
            List<Float> cost = new ArrayList<>();
            float least = Float.MAX_VALUE;
            for (Spot s : spots) {
                if (leds.contains(s.led) || !stands(chest, s.x, s.y)) continue;
                boolean bad = false;
                for (Spot h : all) bad |= dist(s, h) < 1.4f;
                for (Spot f : m.feet) bad |= dist(s, f) < 1.4f;
                if (bad) continue;
                // Good to stand on: under the body, four holes below the chest, a hold with its
                // edge on top, and one from easy problems (they are the bigger holds).
                float c = Math.abs(chest[1] - s.y - 4f) + 0.6f * Math.abs(s.x - chest[0])
                        + (s.hold.arrow < 0 ? 0.3f : 0.6f * (1 + s.hold.py())) + 0.25f * s.hold.grade;
                good.add(s);
                cost.add(c);
                least = Math.min(least, c);
            }
            // One of the best few that is no help to the hands.
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < good.size(); i++) if (cost.get(i) <= least + 1f) order.add(i);
            java.util.Collections.shuffle(order, rnd);
            for (int i : order) {
                Spot s = good.get(i);
                if (handsMay) {
                    List<Moves.Hold> with = new ArrayList<>(between);
                    with.add(s.hold);
                    for (Spot f : m.feet) with.add(f.hold);
                    Moves.Beta b = Moves.solve(start, with, end, true);
                    if (b.steps.isEmpty() || b.cost < base - 0.05f) continue;   // the hands would use it
                }
                m.feet.add(s);
                leds.add(s.led);
                break;
            }
        }
    }

    /**
     * Whether a hold the setter added for the feet becomes a "feet only" hold (red, no hands):
     * only when that was asked for, the hold can light red, and no light of the problem is
     * already red for its two holds. Otherwise it is a hold like any other.
     */
    public static boolean footRed(boolean asked, boolean canShowRed, boolean problemHasSharedLight) {
        return asked && canShowRed && !problemHasSharedLight;
    }

    private static float dist(Spot a, Spot b) {
        float dx = a.x - b.x, dy = a.y - b.y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
