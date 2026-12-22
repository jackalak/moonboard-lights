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
    /** What each grade over the aim costs a try when the best is chosen. */
    public static float OVER = 1.0f;
    private static final int MAX_HOLDS = 16;
    public static final float HOLE_CM = 20f;
    /** The order of the mixed wall's hold sets in its model. */
    public static final String[] MIX_SETS = {"2016", "2017", "2019", "2024"};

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

    /**
     * What to aim for, on the scale of Moves' grade estimate (0 = 5+, may go under 0), so that the
     * problem feels like the grade asked for.
     *
     * The estimate was fitted to the grades other climbers logged for real problems. The problems
     * made here feel harder than their estimate: on our wall one made for 6A felt like 6B and one
     * made for 6B+ like 7A+. (The setter keeps the tries the estimate likes best, which are the
     * ones it underrates most.) A line through those two: felt = 1.67 * estimate + 1.33, so
     * estimate = 0.6 * felt - 0.8. Each step of "feel" moves it half a grade of estimate.
     */
    public static float aim(int asked, int feel) {
        return 0.6f * asked - 0.8f + 0.5f * Math.max(-MAX_FEEL, Math.min(MAX_FEEL, feel));
    }

    /** The other way round: what a problem with this estimate feels like (0 = 5+). */
    public static float felt(float estimate, int feel) {
        return (estimate + 0.8f - 0.5f * Math.max(-MAX_FEEL, Math.min(MAX_FEEL, feel))) / 0.6f;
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

        Spot(String set, int pos, float x, float y, int led, int token, float arrow, float grade, String label) {
            this.set = set;
            this.pos = pos;
            this.x = x;
            this.y = y;
            this.led = led;
            this.token = token;
            this.hold = new Moves.Hold(x, y, arrow, grade, label);
        }

        public String name() {
            return String.valueOf((char) ('A' + pos / ROWS)) + (pos % ROWS + 1);
        }
    }

    /** One board's holds that are on the wall. */
    public static List<Spot> boardSpots(String board, boolean[] onWall, int rows, int angle) {
        HoldInfo info = HoldInfo.of(board);
        List<Spot> out = new ArrayList<>();
        for (int pos = 0; pos < onWall.length; pos++) {
            int row = pos % ROWS + 1;
            if (!onWall[pos] || row > rows) continue;
            String name = String.valueOf((char) ('A' + pos / ROWS)) + row;
            out.add(new Spot(board, pos, pos / ROWS, row, pos, pos, info.arrow[pos], info.grade(pos, angle), name));
        }
        return out;
    }

    /** The mixed wall's holds: all four hold sets, each where it really is. */
    public static List<Spot> mixSpots(java.util.Map<String, boolean[]> walls, int angle) {
        List<Spot> out = new ArrayList<>();
        for (int s = 0; s < MIX_SETS.length; s++) {
            String set = MIX_SETS[s];
            boolean[] on = walls.get(set);
            if (on == null) continue;
            HoldInfo info = HoldInfo.of(set);
            for (int pos = 0; pos < on.length; pos++) {
                if (!on[pos]) continue;
                int row = pos % ROWS + 1;
                String name = set + " " + (char) ('A' + pos / ROWS) + row;
                out.add(new Spot(set, pos, ProblemSetter.wallX(set, pos / ROWS), ProblemSetter.wallY(set, row),
                        (ProblemSetter.sideB(set) ? 1000 : 0) + pos, s * 11 * ROWS + pos,
                        info.arrow[pos], info.grade(pos, angle), name));
            }
        }
        return out;
    }

    /**
     * One hold by its name ("E5"): on a board by itself, or (wall = true) in one of the mixed
     * wall's four hold sets, where it really is. Null if there is no such hold.
     */
    public static Spot spot(String set, String name, boolean wall, int angle) {
        int si = java.util.Arrays.asList(MIX_SETS).indexOf(set);
        if (name == null || name.length() < 2 || (wall && si < 0)) return null;
        int col = name.charAt(0) - 'A', row;
        try {
            row = Integer.parseInt(name.substring(1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (col < 0 || col >= 11 || row < 1 || row > ROWS) return null;
        int pos = col * ROWS + row - 1;
        HoldInfo info = HoldInfo.of(set);
        if (!wall) return new Spot(set, pos, col, row, pos, pos, info.arrow[pos], info.grade(pos, angle), name);
        return new Spot(set, pos, ProblemSetter.wallX(set, col), ProblemSetter.wallY(set, row),
                (ProblemSetter.sideB(set) ? 1000 : 0) + pos, si * 11 * ROWS + pos,
                info.arrow[pos], info.grade(pos, angle), set + " " + name);
    }

    /** A problem that was made. */
    public static final class Made {
        public final List<Spot> start = new ArrayList<>(), moves = new ArrayList<>(), end = new ArrayList<>();
        /** Holds added for the feet; not part of the moves. */
        public final List<Spot> feet = new ArrayList<>();
        /** Average log-probability per choice: nearer 0 = more like the benchmarks. */
        public double score;
        /** The biggest move, in holes. */
        public float crux;
        /** The grade the holds and moves add up to (0 = 5+), with a fraction. */
        public float grade;
        public Moves.Beta beta;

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
        m.beta = Moves.solve(holds(m.start), holds(m.moves), holds(m.end));
        m.grade = Moves.grade(m.beta, holds(m.all()), angle);
    }

    private final SetterModel model;
    private float[] logits = new float[0], nudge = new float[0];
    private int[] cand = new int[0];

    public Maker(SetterModel model) {
        this.model = model;
    }

    /** One problem, or null if the model painted itself into a corner (rare). */
    public Made one(List<Spot> spots, float aim, int angle, int length, float temperature, int reach, Random rnd) {
        final int n0 = spots.size() + 1;
        if (logits.length < n0) {
            logits = new float[n0];
            nudge = new float[n0];
            cand = new int[n0];
        }
        final float cap = capCm(aim, reach) / HOLE_CM;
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
        float lastY = -1, lastX = -1, highest = 0;
        double logp = 0;
        int choices = 0;
        for (int guard = 0; guard < model.maxLen - 7; guard++) {
            int n = 0;
            List<Spot> here = segment == 0 ? out.start : segment == 1 ? out.moves : out.end;
            boolean mayAdd = segment == 1 ? picked.size() < MAX_HOLDS - 1 : here.size() < 2;
            if (mayAdd) {
                for (int i = 0, size = spots.size(); i < size; i++) {
                    Spot s = spots.get(i);
                    if (leds.contains(s.led)) continue;
                    if (s.y < lastY || (s.y == lastY && s.x <= lastX)) continue;   // holds come bottom to top
                    if (segment == 0 && s.y > 6) continue;                         // start low
                    if (segment == 2 && (s.y < topRow || s.y < highest)) continue; // finish on the top row
                    if (segment == 1 && s.y >= topRow) continue;                   // which is for finishing
                    float far = 0;
                    if (!picked.isEmpty()) {
                        far = nearest(picked, s);
                        if (far > cap || cruxWith(picked, s) > cap) continue;
                    }
                    cand[n] = i;
                    // Holds that mostly turn up in harder problems are steered away from.
                    nudge[n] = pull * far - EASE * Math.max(0, s.hold.grade - aim - 1f);
                    logits[n++] = model.score(model.pos0 + s.token);
                }
            }
            int next = segment == 0 ? SEP_M : segment == 1 ? SEP_E : EOS;
            boolean mayMoveOn = segment == 1 || !here.isEmpty();
            if (mayMoveOn) {
                cand[n] = -1;
                nudge[n] = 0;
                logits[n++] = model.score(next);
            }
            if (n == 0) return null;
            int pick = sample(n, temperature, rnd);
            logp += logProb(n, pick);
            choices++;
            if (cand[pick] < 0) {
                model.step(next);
                if (next == EOS) break;
                segment++;
                lastY = lastX = -1;
                continue;
            }
            Spot s = spots.get(cand[pick]);
            model.step(model.pos0 + s.token);
            leds.add(s.led);
            picked.add(s);
            here.add(s);
            lastY = s.y;
            lastX = s.x;
            highest = Math.max(highest, s.y);
        }
        if (out.start.isEmpty() || out.end.isEmpty()) return null;
        out.score = logp / Math.max(1, choices);
        measure(out, angle);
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
                                     final List<Spot> spots, final float aim, final int angle, final int length,
                                     final float temperature, final int reach, int tries, Random rnd)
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
                    Made m = mk.one(spots, aim, angle, length, temperature, reach, r);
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
     */
    public static double rank(Made m, float aim, int reach) {
        double off = m.grade - aim;
        double r = m.score - 0.02 * Math.abs(m.crux * HOLE_CM - targetCm(aim, reach))
                - (off > 0 ? OVER * off : -0.25 * off);
        if (m.beta != null) {
            r -= 0.3 * m.beta.skipped.size();
            if (aim <= 3) r -= 0.25 * (m.beta.count(Moves.GASTON) + m.beta.count(Moves.UNDER));
        }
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
    public static void addFeet(Made m, List<Spot> spots, int max, Random rnd) {
        m.feet.clear();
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
                List<Moves.Hold> with = new ArrayList<>(between);
                with.add(s.hold);
                for (Spot f : m.feet) with.add(f.hold);
                Moves.Beta b = Moves.solve(start, with, end, true);
                if (b.steps.isEmpty() || b.cost < base - 0.05f) continue;       // the hands would use it
                m.feet.add(s);
                leds.add(s.led);
                break;
            }
        }
    }

    private static float dist(Spot a, Spot b) {
        float dx = a.x - b.x, dy = a.y - b.y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
