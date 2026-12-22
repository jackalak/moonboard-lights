package local.boardlights;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Sets problems with the on-device model (SetterModel): asks it for one hold at a time and only
 * lets it pick holds that are on the wall, so every result is a real, climbable-looking problem:
 * one or two start holds low down, hand holds going up, and a finish on the top row.
 *
 * Reach: holds are 20 cm apart. The "biggest move" of a problem is, going up the wall, the
 * furthest any hold is from the nearest hold below it. REACH_CM holds what that is in the
 * benchmarks of each grade; the reach setting (1 short ... 6 usual ... 11 long) picks a target
 * from it, no next hold is ever further than a little over the target, and of several tries
 * the one nearest the target is kept.
 *
 * On the mixed wall a problem starts on one board and finishes on the other, using both hold
 * sets of each (the second set sits half a hole off).
 *
 * Feet: see addFeet. The model sets hand holds; a last step adds a hold for the feet wherever
 * the hands would have nothing to stand on, placed so that grabbing it is no help.
 *
 * Plain Java (no Android), so it can be tested on a computer.
 */
public final class ProblemSetter {
    /** Board order the model was trained with. */
    public static final String[] BOARDS = {"2010", "2016", "2017", "2019", "2024", "mini2020", "mini2025"};
    private static final int SEP_S = 1, SEP_M = 2, SEP_E = 3, EOS = 4;
    private static final int BOARD0 = 5, GRADE0 = 12, ANGLE0 = 31, QUAL0 = 34, LEN0 = 39;
    private static final int COLS = 11, ROWS = 18;
    /** Most holds in one problem (the model saw up to 23). */
    private static final int MAX_HOLDS = 16;
    /** Holds are this far apart, in cm. */
    public static final float HOLE_CM = 20f;

    // Biggest move in the benchmark problems of each grade (5+ ... 8A+ and harder), in cm:
    // short (5 in 100 are shorter), usual (the middle one), long (5 in 100 are longer).
    // Measured from the benchmarks of the 2016, 2017, 2019 and 2024 boards.
    private static final int[][] REACH_CM = {
        {72, 89, 108}, {72, 100, 120}, {72, 100, 128}, {76, 100, 140}, {76, 100, 144}, {80, 100, 142},
        {82, 100, 144}, {84, 102, 145}, {84, 108, 156}, {85, 108, 156}, {87, 108, 158}, {88, 113, 166},
        {96, 117, 166}, {100, 117, 168}, {103, 131, 177}, {103, 131, 177}, {103, 131, 177}, {103, 131, 177},
        {103, 131, 177}
    };

    /** The biggest move to aim for, in cm, at a grade (0 = 5+) and reach setting (1-11, 6 = usual). */
    public static float targetCm(int grade, int reach) {
        int[] t = REACH_CM[Math.max(0, Math.min(REACH_CM.length - 1, grade))];
        int r = Math.max(1, Math.min(11, reach));
        // Shorter than any benchmark at 1, longer than nearly all of them at 11.
        float low = t[0] - 10, high = t[2] + 10;
        return r <= 6 ? low + (t[1] - low) * (r - 1) / 5f : t[1] + (high - t[1]) * (r - 6) / 5f;
    }

    /**
     * No move is allowed to be longer than this, in cm: a little over the target, and never
     * more than a climber can span (about 150 cm between hands for someone of average height
     * at the usual setting; 8 cm less or more per step of the reach setting).
     */
    public static float capCm(int grade, int reach) {
        int r = Math.max(1, Math.min(11, reach));
        return Math.min(targetCm(grade, reach) + 13, 150 + (r - 6) * 8);
    }

    /** What came out: holds as grid positions (column * 18 + row - 1), and how sure the model was. */
    public static final class Result {
        public final List<Integer> start = new ArrayList<>(), moves = new ArrayList<>(), end = new ArrayList<>();
        /** Holds added for the feet (see addFeet); not counted in the biggest move. */
        public final List<Integer> feet = new ArrayList<>();
        /** Average log-probability per choice: nearer 0 = more like the problems people set. */
        public double score;
        /** The biggest move, in holes. */
        public float crux;
        /** The grade the model itself gives the problem (0 = 5+ ... 18 = 8C+), or -1 if not asked. */
        public float guess = -1;

        public static String name(int pos) {
            return String.valueOf((char) ('A' + pos / ROWS)) + (pos % ROWS + 1);
        }

        long signature() {
            long h = 17;
            for (int p : start) h = h * 1000003 + p + 1;
            h = h * 31 + 7;
            for (int p : moves) h = h * 1000003 + p + 1;
            h = h * 31 + 7;
            for (int p : end) h = h * 1000003 + p + 1;
            return h;
        }
    }

    private final SetterModel model;
    private final float[] logits = new float[COLS * ROWS + 1];
    private final int[] cand = new int[COLS * ROWS + 1];
    private final float[] nudge = new float[COLS * ROWS + 1];

    public ProblemSetter(SetterModel model) {
        this.model = model;
    }

    public static int boardIndex(String setup) {
        for (int i = 0; i < BOARDS.length; i++) if (BOARDS[i].equals(setup)) return i;
        return -1;
    }

    /**
     * Several tries on one board.
     *
     * @param board   index into BOARDS
     * @param rows    rows on the board (18, or 12 on a Mini)
     * @param onWall  for each position (column * 18 + row - 1): is there a hold on the wall
     * @param grade   0 (5+) to 18 (8C+)
     * @param angle   40 or 25
     * @param length  0 few holds, 1 medium, 2 many, 3 any
     * @param temperature 0.7 safe ... 1.3 wild
     * @param reach   1 (short moves) ... 6 (usual for the grade) ... 11 (long moves)
     * @param tries   how many to make
     */
    public List<Result> several(int board, int rows, boolean[] onWall, int grade, int angle, int length,
                                float temperature, int reach, int tries, Random rnd) {
        List<Result> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        float cap = capCm(grade, reach) / HOLE_CM;
        for (int i = 0; i < tries; i++) {
            if (Thread.currentThread().isInterrupted()) break;
            Result r = one(board, rows, onWall, grade, angle, length, temperature, cap, reach, rnd);
            if (r != null && seen.add(r.signature())) out.add(r);
        }
        return out;
    }

    /**
     * Several tries, shared out over threads (each with its own decoder on the same weights),
     * and each try's grade guessed by the model.
     */
    public static List<Result> several(final SetterModel shared, java.util.concurrent.ExecutorService pool, int threads,
                                       final int board, final int rows, final boolean[] onWall, final int grade,
                                       final int angle, final int length, final float temperature, final int reach,
                                       int tries, Random rnd) throws InterruptedException, java.util.concurrent.ExecutionException {
        List<java.util.concurrent.Future<List<Result>>> parts = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int share = tries / threads + (t < tries % threads ? 1 : 0);
            final long seed = rnd.nextLong();
            if (share == 0) continue;
            parts.add(pool.submit(() -> {
                ProblemSetter ps = new ProblemSetter(new SetterModel(shared));
                List<Result> l = ps.several(board, rows, onWall, grade, angle, length, temperature, reach, share, new Random(seed));
                for (Result r : l) r.guess = ps.guessGrade(board, r.start, r.moves, r.end, angle);
                return l;
            }));
        }
        List<Result> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        try {
            for (java.util.concurrent.Future<List<Result>> f : parts) {
                for (Result r : f.get()) if (seen.add(r.signature())) out.add(r);
            }
        } finally {
            // Stopped half-way: the other threads needn't finish either.
            for (java.util.concurrent.Future<List<Result>> f : parts) f.cancel(true);
        }
        return out;
    }

    /**
     * How good a try is: what the model thinks of it, less 0.02 for each cm its biggest move is
     * off the target, less a quarter for each grade the model's own guess is off the one asked for.
     */
    public static double rank(double score, double cruxCm, float guess, int grade, int reach) {
        return score - 0.02 * Math.abs(cruxCm - targetCm(grade, reach))
                - (guess < 0 ? 0 : 0.25 * Math.abs(guess - grade));
    }

    // -------------------------------------------------------------- the grade of a problem
    //
    // The model writes problems for a grade, so it can also be asked the other way round: under
    // which grade is this problem the most likely one to be written? On 583 popular problems it
    // was not trained on, the answer was 0.9 grades off on average, and within two grades for
    // 89 in 100 (always answering the middle grade: 2.0 off).

    /** How common each grade is among the popular problems of each board (per thousand). */
    private static final int[][] COMMON = {
        {10, 7, 5, 8, 471, 144, 86, 88, 62, 48, 30, 24, 12, 5, 1, 0, 0, 0, 0},      // 2010 (too few to count: as 2016)
        {10, 7, 5, 8, 471, 144, 86, 88, 62, 48, 30, 24, 12, 5, 1, 0, 0, 0, 0},      // 2016
        {115, 47, 383, 119, 78, 66, 48, 62, 30, 24, 11, 11, 4, 1, 0, 0, 0, 0, 0},   // 2017
        {86, 35, 338, 112, 94, 81, 54, 79, 42, 28, 20, 18, 8, 3, 1, 0, 0, 0, 0},    // 2019
        {66, 35, 23, 21, 328, 124, 74, 100, 62, 52, 29, 40, 26, 10, 7, 1, 0, 0, 0}, // 2024
        {0, 0, 549, 164, 86, 61, 42, 41, 23, 14, 7, 5, 5, 2, 1, 0, 0, 0, 0},        // Mini 2020
        {0, 0, 477, 117, 90, 76, 50, 52, 34, 35, 30, 23, 12, 4, 0, 0, 0, 0, 0}      // Mini 2025
    };

    /**
     * The grade the model would give a problem on one board: 0 (5+) to 18 (8C+), with a
     * fraction; -1 if it can't say (no start or finish, or too many holds).
     */
    public float guessGrade(int board, List<Integer> start, List<Integer> moves, List<Integer> end, int angle) {
        int n = start.size() + moves.size() + end.size();
        if (board < 0 || board >= BOARDS.length || start.isEmpty() || end.isEmpty()
                || start.size() > 2 || end.size() > 2 || n > model.maxLen - 9) return -1;
        final int base = model.pos0 + board * COLS * ROWS;
        int[] seq = new int[n + 3];
        int k = 0;
        for (int s = 0; s < 3; s++) {
            List<Integer> l = new ArrayList<>(s == 0 ? start : s == 1 ? moves : end);
            // Bottom to top, left to right: the order the model was trained with.
            java.util.Collections.sort(l, (p, q) -> p % ROWS != q % ROWS ? p % ROWS - q % ROWS : p / ROWS - q / ROWS);
            for (int p : l) seq[k++] = base + p;
            seq[k++] = s == 0 ? SEP_M : s == 1 ? SEP_E : EOS;
        }
        // Every other grade is enough: the odds change smoothly from grade to grade.
        double[] log = new double[10];
        double max = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < log.length; i++) {
            int g = 2 * i;
            double common = COMMON[board][g] + (g > 0 ? COMMON[board][g - 1] / 2.0 : 0) + (g < 18 ? COMMON[board][g + 1] / 2.0 : 0);
            log[i] = Double.NEGATIVE_INFINITY;
            if (g > 16) continue;                       // almost nothing to go by up there
            log[i] = Math.log(common + 2) + likelihood(board, g, angle, base, seq);
            max = Math.max(max, log[i]);
        }
        double sum = 0, mean = 0;
        for (int i = 0; i < log.length; i++) {
            double p = Math.exp(log[i] - max);
            sum += p;
            mean += p * 2 * i;
        }
        return (float) (mean / sum);
    }

    /** Log-probability of writing these holds for a grade. */
    private double likelihood(int board, int grade, int angle, int base, int[] seq) {
        model.reset();
        model.step(BOARD0 + board);
        model.step(GRADE0 + grade);
        model.step(ANGLE0 + (angle == 40 ? 0 : angle == 25 ? 1 : 2));
        model.step(QUAL0 + 3);
        model.step(LEN0 + 3);
        model.step(SEP_S);
        double total = 0;
        float[] s = new float[COLS * ROWS + 4];
        for (int i = 0; i < seq.length; i++) {
            float max = Float.NEGATIVE_INFINITY;
            for (int j = 0; j < s.length; j++) {
                s[j] = model.score(j < COLS * ROWS ? base + j : SEP_S + j - COLS * ROWS);
                max = Math.max(max, s[j]);
            }
            double sum = 0;
            for (float v : s) sum += Math.exp(v - max);
            total += model.score(seq[i]) - max - Math.log(sum);
            if (i < seq.length - 1) model.step(seq[i]);
        }
        return total;
    }

    /** One problem, or null if the model painted itself into a corner (rare). */
    public Result one(int board, int rows, boolean[] onWall, int grade, int angle, int length,
                      float temperature, float cap, int reach, Random rnd) {
        // Long-reach settings nudge the model toward far holds, short ones toward near holds.
        final float pull = 0.12f * (Math.max(1, Math.min(11, reach)) - 6);
        if (board < 0 || board >= BOARDS.length) return null;
        final int base = model.pos0 + board * COLS * ROWS;
        boolean topRowHasHold = false;
        for (int c = 0; c < COLS; c++) topRowHasHold |= onWall[c * ROWS + rows - 1];
        model.reset();
        model.step(BOARD0 + board);
        model.step(GRADE0 + Math.max(0, Math.min(18, grade)));
        model.step(ANGLE0 + (angle == 40 ? 0 : angle == 25 ? 1 : 2));
        // Ask for the kind of problem lots of people repeat; now and then, a benchmark.
        model.step(QUAL0 + (rnd.nextInt(4) == 0 ? 4 : 3));
        model.step(LEN0 + Math.max(0, Math.min(3, length)));
        model.step(SEP_S);

        Result out = new Result();
        boolean[] used = new boolean[COLS * ROWS];
        int segment = 0;          // 0 start holds, 1 hand holds, 2 finish holds
        int last = -1;            // order of the last hold in this segment: row * 11 + column
        int highestRow = 0;
        double logp = 0;
        int choices = 0;
        for (int guard = 0; guard < model.maxLen - 7; guard++) {
            int n = 0;
            int total = out.start.size() + out.moves.size() + out.end.size();
            List<Integer> here = segment == 0 ? out.start : segment == 1 ? out.moves : out.end;
            boolean mayAdd = segment == 1 ? total < MAX_HOLDS - 1 : here.size() < 2;
            if (mayAdd) {
                for (int c = 0; c < COLS; c++) {
                    for (int r = 1; r <= rows; r++) {
                        int pos = c * ROWS + r - 1;
                        if (!onWall[pos] || used[pos]) continue;
                        if ((r - 1) * COLS + c <= last) continue;                 // holds come bottom to top
                        if (segment == 0 && r > 6) continue;                      // start low
                        if (segment == 2 && topRowHasHold && r != rows) continue; // finish on the top row
                        if (segment == 2 && r < highestRow) continue;
                        if (segment == 1 && r == rows && topRowHasHold) continue; // the top row is for finishing
                        // Within reach of a hold already in the problem (two start holds, or
                        // two finish holds, are for two hands, so they count too).
                        float far = 0;
                        if (total > 0) {
                            far = nearest(out, c, r);
                            if (far > cap || cruxWith(out, c, r) > cap) continue;
                        }
                        cand[n] = base + pos;
                        nudge[n] = pull * far;
                        logits[n++] = model.score(base + pos);
                    }
                }
            }
            // Moving on: after at least one start hold; any time from the hand holds; after a finish hold.
            int next = segment == 0 ? SEP_M : segment == 1 ? SEP_E : EOS;
            boolean mayMoveOn = segment == 1 || !here.isEmpty();
            if (mayMoveOn) {
                cand[n] = next;
                nudge[n] = 0;
                logits[n++] = model.score(next);
            }
            if (n == 0) return null;
            int pick = sample(n, temperature, rnd);
            logp += logProb(n, pick);
            choices++;
            int token = cand[pick];
            model.step(token);
            if (token == EOS) break;
            if (token == next) {
                segment++;
                last = -1;
                continue;
            }
            int pos = token - base;
            used[pos] = true;
            here.add(pos);
            int row = pos % ROWS + 1;
            last = (row - 1) * COLS + pos / ROWS;
            highestRow = Math.max(highestRow, row);
        }
        if (out.start.isEmpty() || out.end.isEmpty()) return null;
        out.score = logp / Math.max(1, choices);
        List<float[]> pts = new ArrayList<>();
        for (List<Integer> l : java.util.Arrays.asList(out.start, out.moves, out.end)) {
            for (int p : l) pts.add(new float[]{p / ROWS, p % ROWS + 1});
        }
        out.crux = crux(pts);
        return out;
    }

    /** The biggest move the problem would have with one more hold at this position, in holes. */
    private static float cruxWith(Result r, int c, int row) {
        List<float[]> pts = new ArrayList<>();
        for (List<Integer> l : java.util.Arrays.asList(r.start, r.moves, r.end)) {
            for (int p : l) pts.add(new float[]{p / ROWS, p % ROWS + 1});
        }
        pts.add(new float[]{c, row});
        return crux(pts);
    }

    /** Distance, in holes, from a position to the nearest hold already in the problem. */
    private static float nearest(Result r, int c, int row) {
        float best = Float.MAX_VALUE;
        for (List<Integer> l : java.util.Arrays.asList(r.start, r.moves, r.end)) {
            for (int i = 0, n = l.size(); i < n; i++) {
                int p = l.get(i);
                float dc = c - p / ROWS, dr = row - (p % ROWS + 1);
                best = Math.min(best, dc * dc + dr * dr);
            }
        }
        return (float) Math.sqrt(best);
    }

    /**
     * The biggest move of a problem, in holes: going up the wall, the furthest any hold is
     * from the nearest hold below it. Each point is {x, y} in holes.
     */
    public static float crux(List<float[]> pts) {
        List<float[]> p = new ArrayList<>(pts);
        java.util.Collections.sort(p, (a, b) -> a[1] != b[1] ? Float.compare(a[1], b[1]) : Float.compare(a[0], b[0]));
        float worst = 0;
        for (int i = 1; i < p.size(); i++) {
            float best = Float.MAX_VALUE;
            for (int j = 0; j < i; j++) {
                float dx = p.get(i)[0] - p.get(j)[0], dy = p.get(i)[1] - p.get(j)[1];
                best = Math.min(best, dx * dx + dy * dy);
            }
            worst = Math.max(worst, best);
        }
        return (float) Math.sqrt(worst);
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

    // ------------------------------------------------------------- the mixed wall
    //
    // Positions in holes across the whole wall. Board A's column A is x = 0. The two boards
    // touch and the grid carries on across them, so board B's column A is one hole right of
    // board A's column K. The second hold set on each board sits half a hole down, and half a
    // hole left (2016) or right (2019).

    public static final float BOARD_B_X = 11f;

    public static boolean sideB(String set) {
        return "2017".equals(set) || "2019".equals(set);
    }

    public static float wallX(String set, int col) {
        return (sideB(set) ? BOARD_B_X : 0) + col + ("2016".equals(set) ? -0.5f : "2019".equals(set) ? 0.5f : 0f);
    }

    public static float wallY(String set, int row) {
        return row - ("2016".equals(set) || "2019".equals(set) ? 0.5f : 0f);
    }

    /** The other hold set on the same board. */
    public static String partner(String set) {
        switch (set) {
            case "2024": return "2016";
            case "2016": return "2024";
            case "2017": return "2019";
            default: return "2017";
        }
    }

    /** A hold on the wall: its set and position (column * 18 + row - 1). */
    public static final class WallHold {
        public final String set;
        public final int pos;

        WallHold(String set, int pos) {
            this.set = set;
            this.pos = pos;
        }

        public String token() {
            return set + ":" + Result.name(pos);
        }

        float[] point() {
            return new float[]{wallX(set, pos / ROWS), wallY(set, pos % ROWS + 1)};
        }
    }

    /** A problem on the mixed wall. */
    public static final class WallProblem {
        public final List<WallHold> start = new ArrayList<>(), moves = new ArrayList<>(), end = new ArrayList<>();
        /** Holds added for the feet (see addFeet); not counted in the biggest move. */
        public final List<WallHold> feet = new ArrayList<>();
        public double score;
        public float crux;       // biggest move, in holes
        public float guess = -1; // the model's grade for the two problems it was made from, averaged

        List<WallHold> all() {
            List<WallHold> a = new ArrayList<>(start);
            a.addAll(moves);
            a.addAll(end);
            return a;
        }

        void measure() {
            List<float[]> pts = new ArrayList<>();
            for (WallHold h : all()) pts.add(h.point());
            crux = ProblemSetter.crux(pts);
        }

        /** True if two holds would light the same LED (same board, same position, different sets). */
        boolean ledClash() {
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            for (WallHold h : all()) if (!seen.add((sideB(h.set) ? 1000 : 0) + h.pos)) return true;
            return false;
        }
    }

    public static WallProblem onWall(Result r, String set) {
        WallProblem w = new WallProblem();
        for (int p : r.start) w.start.add(new WallHold(set, p));
        for (int p : r.moves) w.moves.add(new WallHold(set, p));
        for (int p : r.end) w.end.add(new WallHold(set, p));
        w.score = r.score;
        w.measure();
        return w;
    }

    /**
     * Mix in the board's other hold set: some holds are swapped for one of the (up to four)
     * holds of the other set right next to them, as long as no move gets longer than the cap
     * and no two holds end up on one LED.
     */
    public static WallProblem mixSets(Result r, String set, boolean[] partnerOnWall, float cap, Random rnd) {
        WallProblem w = onWall(r, set);
        String other = partner(set);
        // The other set's hold with the same number is half a hole away diagonally; which
        // diagonal depends on which of the two sets this is.
        boolean mainSet = "2024".equals(set) || "2017".equals(set);
        int dc = "2024".equals(set) || "2019".equals(set) ? 1 : -1;   // the column the far neighbours are in
        int dr = mainSet ? 1 : -1;                                    // and the row
        for (List<WallHold> seg : java.util.Arrays.asList(w.start, w.moves)) {
            for (int i = 0; i < seg.size(); i++) {
                if (rnd.nextInt(100) >= 40) continue;
                WallHold old = seg.get(i);
                int c = old.pos / ROWS, row = old.pos % ROWS + 1;
                int[][] near = {{c, row}, {c + dc, row}, {c, row + dr}, {c + dc, row + dr}};
                int from = rnd.nextInt(4);
                for (int k = 0; k < 4; k++) {
                    int[] n = near[(from + k) % 4];
                    if (n[0] < 0 || n[0] >= COLS || n[1] < 1 || n[1] > ROWS) continue;
                    if (seg == w.start && n[1] > 6) continue;
                    int pos = n[0] * ROWS + n[1] - 1;
                    if (!partnerOnWall[pos]) continue;
                    seg.set(i, new WallHold(other, pos));
                    w.measure();
                    if (w.crux <= cap && !w.ledClash()) break;
                    seg.set(i, old);
                }
            }
        }
        w.measure();
        return w;
    }

    /**
     * Swap some holds of a wall problem for a neighbouring hold of the same board's other hold
     * set, as long as no move gets longer than the cap and no two holds end up on one LED.
     *
     * @param walls for each of the four sets, which positions have a hold on the wall
     */
    public static void mixWall(WallProblem w, java.util.Map<String, boolean[]> walls, float cap, Random rnd) {
        cap = Math.max(cap, w.crux);        // never worse than it already is
        for (List<WallHold> seg : java.util.Arrays.asList(w.start, w.moves)) {
            for (int i = 0; i < seg.size(); i++) {
                if (rnd.nextInt(100) >= 35) continue;
                WallHold old = seg.get(i);
                String other = partner(old.set);
                boolean[] onWall = walls.get(other);
                if (onWall == null) continue;
                boolean mainSet = "2024".equals(old.set) || "2017".equals(old.set);
                int dc = "2024".equals(old.set) || "2019".equals(old.set) ? 1 : -1;
                int dr = mainSet ? 1 : -1;
                int c = old.pos / ROWS, row = old.pos % ROWS + 1;
                int[][] near = {{c, row}, {c + dc, row}, {c, row + dr}, {c + dc, row + dr}};
                int from = rnd.nextInt(4);
                for (int k = 0; k < 4; k++) {
                    int[] n = near[(from + k) % 4];
                    if (n[0] < 0 || n[0] >= COLS || n[1] < 1 || n[1] > ROWS) continue;
                    if (seg == w.start && n[1] > 6) continue;
                    int pos = n[0] * ROWS + n[1] - 1;
                    if (!onWall[pos]) continue;
                    seg.set(i, new WallHold(other, pos));
                    w.measure();
                    if (w.crux <= cap && !w.ledClash()) break;
                    seg.set(i, old);
                }
            }
        }
        w.measure();
    }

    /** How many of the problem's holds are on board B. */
    public static int onBoardB(WallProblem w) {
        int n = 0;
        for (WallHold h : w.all()) if (sideB(h.set)) n++;
        return n;
    }

    /**
     * Start on one board and finish on the other: the bottom of one problem and the top of
     * another, joined where the two meet within reach. If no pair meets within the reach asked
     * for, the pair that comes closest is used (its crux says how far it is), so there is an
     * answer whenever both lists have a problem. Null only if a list is empty.
     */
    public static WallProblem acrossBoards(List<Result> a, String setA, List<Result> b, String setB,
                                           int grade, int reach) {
        float cap = capCm(grade, reach) / HOLE_CM;
        WallProblem best = null, closest = null;
        double bestRank = -1e9;
        for (int dir = 0; dir < 2; dir++) {
            List<Result> low = dir == 0 ? a : b, high = dir == 0 ? b : a;
            String lowSet = dir == 0 ? setA : setB, highSet = dir == 0 ? setB : setA;
            for (Result lo : low) {
                for (Result hi : high) {
                    for (int split = 5; split <= 13; split++) {
                        WallProblem w = new WallProblem();
                        for (int p : lo.start) w.start.add(new WallHold(lowSet, p));
                        for (int p : lo.moves) if (p % ROWS + 1 <= split) w.moves.add(new WallHold(lowSet, p));
                        int fromHigh = 0;
                        for (int p : hi.moves) {
                            if (p % ROWS + 1 > split) {
                                w.moves.add(new WallHold(highSet, p));
                                fromHigh++;
                            }
                        }
                        for (int p : hi.end) w.end.add(new WallHold(highSet, p));
                        int n = w.start.size() + w.moves.size() + w.end.size();
                        // At least a move on each board, and not a ladder of twenty holds.
                        if (fromHigh < 1 || w.moves.size() - fromHigh < 1 || n > MAX_HOLDS || n < 5) continue;
                        w.measure();
                        w.score = (lo.score + hi.score) / 2;
                        w.guess = lo.guess < 0 || hi.guess < 0 ? -1 : (lo.guess + hi.guess) / 2;
                        if (closest == null || w.crux < closest.crux) closest = w;
                        if (w.crux > cap) continue;
                        double rank = rank(w.score, w.crux * HOLE_CM, w.guess, grade, reach);
                        if (rank > bestRank) {
                            bestRank = rank;
                            best = w;
                        }
                    }
                }
            }
        }
        return best != null ? best : closest;
    }

    // ------------------------------------------------------------------- feet
    //
    // The model sets hand holds, and the reach is measured between hands. On a MoonBoard the
    // same holds are the footholds: in the benchmarks, nine hand holds in ten have another hold
    // of the problem 4 to 9 rows below them and within 3.5 columns, which is where the feet
    // are when that hold is taken. This step finds the hand holds of a new problem that have
    // nothing there (and a start with nothing below it: our wall has no screw-on footholds)
    // and adds a hold for the feet.
    //
    // Every hold can be a hand hold too, so a foot hold is only ever put where grabbing it
    // would not help: no hand hold above it may be nearer to it than to the hold it is
    // reached from (with a quarter of a hole to spare), it may not open an easier way round to
    // any hold (see opensShortcut), and it is never right next to another hold of the problem.
    // If no hold on the wall passes, none is added.

    private static final float FOOT_SIDE = 3.5f;

    /**
     * @param holds the problem's holds: {x, y, kind} in holes; kind 0 = start hold
     * @param spots the other holds on the wall: {x, y}
     * @param max   the most to add
     * @return which spots to add for the feet (indexes into spots), lowest need first
     */
    static List<Integer> pickFeet(List<float[]> holds, List<float[]> spots, int max, Random rnd) {
        final List<float[]> p = new ArrayList<>(holds);
        java.util.Collections.sort(p, (a, b) -> a[1] != b[1] ? Float.compare(a[1], b[1]) : Float.compare(a[0], b[0]));
        final int n = p.size();
        // For each hold: the hold below it that it is reached from, and how far that is.
        int[] from = new int[n];
        float[] move = new float[n];
        for (int i = 0; i < n; i++) {
            from[i] = -1;
            float best = Float.MAX_VALUE;
            for (int j = 0; j < i; j++) {
                float d = dist(p.get(i), p.get(j));
                if (d < best) {
                    best = d;
                    from[i] = j;
                }
            }
            move[i] = best;
        }
        List<Integer> chosen = new ArrayList<>();
        // What needs a foot hold: {x, y of the hands, nearest, furthest, best rows below}.
        List<float[]> needs = new ArrayList<>();
        float startY = -1, startX = 0;
        int starts = 0;
        for (float[] h : p) {
            if (h[2] != 0) continue;
            startY = Math.max(startY, h[1]);
            startX += h[0];
            starts++;
        }
        if (starts > 0) {
            startX /= starts;
            boolean has = false;
            for (float[] h : p) has |= startY - h[1] >= 2 && Math.abs(h[0] - startX) <= FOOT_SIDE;
            if (!has && startY >= 3.5f) needs.add(new float[]{startX, startY, 2.5f, 6f, 4f});
        }
        for (int i = 0; i < n; i++) {
            float[] h = p.get(i);
            if (h[2] == 0 || from[i] < 0 || h[1] < 7.5f) continue;     // low down, the feet are at the bottom
            needs.add(new float[]{(h[0] + p.get(from[i])[0]) / 2, h[1], 4f, 8f, 5f, 1});
        }
        for (float[] need : needs) {
            if (chosen.size() >= max) break;
            if (need.length > 5) {
                // A hand hold: is there already somewhere to stand?
                boolean footed = false;
                for (float[] f : p) footed |= stands(need, f);
                for (int c : chosen) footed |= stands(need, spots.get(c));
                if (footed) continue;
            }
            int[] ok = new int[spots.size()];
            float[] cost = new float[spots.size()];
            int count = 0;
            float least = Float.MAX_VALUE;
            for (int k = 0; k < spots.size(); k++) {
                float[] s = spots.get(k);
                float dy = need[1] - s[1], dx = Math.abs(s[0] - need[0]);
                if (dy < need[2] || dy > need[3] || dx > 3f || chosen.contains(k)) continue;
                boolean bad = false;
                for (int i = 0; i < n && !bad; i++) {
                    float[] h = p.get(i);
                    float d = dist(s, h);
                    if (d < 1.4f) bad = true;                               // right next to a hold
                    boolean above = h[1] > s[1] || (h[1] == s[1] && h[0] > s[0]);
                    if (above && h[2] != 0 && from[i] >= 0 && d < move[i] + 0.25f) bad = true;   // a shortcut for the hands
                }
                for (int c : chosen) bad |= dist(s, spots.get(c)) < 1.4f;
                if (bad || opensShortcut(p, spots, chosen, k)) continue;
                ok[count] = k;
                cost[count] = Math.abs(dy - need[4]) + 0.6f * dx;
                least = Math.min(least, cost[count]);
                count++;
            }
            // One of the best few, so the same problem doesn't always get the same foot hold.
            List<Integer> good = new ArrayList<>();
            for (int k = 0; k < count; k++) if (cost[k] <= least + 0.75f) good.add(ok[k]);
            if (!good.isEmpty()) chosen.add(good.get(rnd.nextInt(good.size())));
        }
        return chosen;
    }

    /**
     * Whether one more foot hold would give the hands an easier way to any hold of the problem:
     * a way with a shorter biggest move, or one that is less work in all (the sum of the moves
     * squared), such as one round the hardest move. Looks at every way up, not just at the next hold.
     */
    private static boolean opensShortcut(List<float[]> holds, List<float[]> spots, List<Integer> chosen, int extra) {
        List<float[]> with = new ArrayList<>(holds);
        for (int c : chosen) with.add(foot(spots.get(c)));
        with.add(foot(spots.get(extra)));
        for (int kind = 0; kind < 2; kind++) {
            float[] before = easiest(holds, kind == 0), after = easiest(with, kind == 0);
            for (int i = 0; i < holds.size(); i++) if (after[i] < before[i] - 1e-3f) return true;
        }
        return false;
    }

    private static float[] foot(float[] spot) {
        return new float[]{spot[0], spot[1], 1};
    }

    /**
     * For each hold, the easiest way there from a start hold over the holds of the problem: its
     * biggest move (biggest = true), or its moves squared and added up. Holds are {x, y, kind}.
     */
    static float[] easiest(List<float[]> holds, boolean biggest) {
        int n = holds.size();
        float[] cost = new float[n];
        boolean[] done = new boolean[n];
        for (int i = 0; i < n; i++) cost[i] = holds.get(i)[2] == 0 ? 0 : Float.MAX_VALUE;
        for (int round = 0; round < n; round++) {
            int u = -1;
            for (int i = 0; i < n; i++) if (!done[i] && (u < 0 || cost[i] < cost[u])) u = i;
            if (cost[u] == Float.MAX_VALUE) break;
            done[u] = true;
            for (int v = 0; v < n; v++) {
                if (done[v]) continue;
                float step = dist(holds.get(u), holds.get(v));
                cost[v] = Math.min(cost[v], biggest ? Math.max(cost[u], step) : cost[u] + step * step);
            }
        }
        return cost;
    }

    private static float dist(float[] a, float[] b) {
        float dx = a[0] - b[0], dy = a[1] - b[1];
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** Whether a hold is somewhere to stand for the hands at need = {x, y, ...}. */
    private static boolean stands(float[] need, float[] hold) {
        float dy = need[1] - hold[1];
        return dy >= 3.5f && dy <= 9f && Math.abs(hold[0] - need[0]) <= FOOT_SIDE;
    }

    /** Adds foot holds to a problem on one board (into r.feet) where its hands have nothing to stand on. */
    public static void addFeet(Result r, boolean[] onWall, int rows, Random rnd) {
        r.feet.clear();
        List<float[]> holds = new ArrayList<>();
        boolean[] used = new boolean[COLS * ROWS];
        int kind = 0;
        for (List<Integer> l : java.util.Arrays.asList(r.start, r.moves, r.end)) {
            for (int pos : l) {
                holds.add(new float[]{pos / ROWS, pos % ROWS + 1, kind});
                used[pos] = true;
            }
            kind++;
        }
        List<float[]> spots = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        for (int pos = 0; pos < COLS * ROWS; pos++) {
            if (!onWall[pos] || used[pos] || pos % ROWS + 1 > rows) continue;
            spots.add(new float[]{pos / ROWS, pos % ROWS + 1});
            ids.add(pos);
        }
        for (int k : pickFeet(holds, spots, 3, rnd)) r.feet.add(ids.get(k));
    }

    /** The same on the mixed wall (into w.feet): any of the four hold sets, never on an LED the problem uses. */
    public static void addFeet(WallProblem w, java.util.Map<String, boolean[]> walls, Random rnd) {
        w.feet.clear();
        List<float[]> holds = new ArrayList<>();
        java.util.Set<Integer> leds = new java.util.HashSet<>();
        int kind = 0;
        for (List<WallHold> l : java.util.Arrays.asList(w.start, w.moves, w.end)) {
            for (WallHold h : l) {
                float[] pt = h.point();
                holds.add(new float[]{pt[0], pt[1], kind});
                leds.add((sideB(h.set) ? 1000 : 0) + h.pos);
            }
            kind++;
        }
        List<float[]> spots = new ArrayList<>();
        List<WallHold> ids = new ArrayList<>();
        for (String set : new String[]{"2024", "2016", "2017", "2019"}) {
            boolean[] on = walls.get(set);
            if (on == null) continue;
            for (int pos = 0; pos < COLS * ROWS; pos++) {
                if (!on[pos] || leds.contains((sideB(set) ? 1000 : 0) + pos)) continue;
                WallHold h = new WallHold(set, pos);
                spots.add(h.point());
                ids.add(h);
            }
        }
        for (int k : pickFeet(holds, spots, 3, rnd)) {
            WallHold h = ids.get(k);
            if (leds.add((sideB(h.set) ? 1000 : 0) + h.pos)) w.feet.add(h);
        }
    }

    // ------------------------------------------------------------------ names

    private static final String[] FIRST = {
        "Robot", "Silicon", "Electric", "Midnight", "Lucky", "Crimpy", "Burly", "Sneaky", "Spicy", "Wobbly",
        "Golden", "Tiny", "Angry", "Lazy", "Turbo", "Frozen", "Cosmic", "Dusty", "Salty", "Feral", "Mellow", "Rowdy",
        "Chalky", "Greasy", "Sketchy", "Sendy", "Pumpy", "Juggy", "Slopey", "Thuggy", "Dainty", "Savage", "Gentle",
        "Grumpy", "Sleepy", "Hungry", "Thirsty", "Jolly", "Moody", "Bashful", "Reckless", "Fearless", "Nervous",
        "Mighty", "Humble", "Noble", "Rusty", "Shiny", "Velvet", "Granite", "Sandstone", "Plywood", "Yellow",
        "Crimson", "Indigo", "Neon", "Pastel", "Chrome", "Copper", "Iron", "Paper", "Rubber", "Wooden",
        "Atomic", "Lunar", "Solar", "Stellar", "Orbital", "Galactic", "Quantum", "Analog", "Digital", "Static",
        "Thunder", "Lightning", "Monsoon", "Blizzard", "Desert", "Alpine", "Mile High", "Front Range", "Basement",
        "Garage", "Backyard", "Weekend", "Monday", "Sunday", "After Work", "Late Night", "Early Bird", "Rest Day",
        "Last Go", "One More", "Flash", "Project", "Warm Up", "Cool Down", "Double", "Triple", "Half", "Extra",
        "Secret", "Forbidden", "Haunted", "Enchanted", "Cursed", "Blessed", "Ancient", "Future", "Retro", "Vintage",
        "Funky", "Groovy", "Jazzy", "Disco", "Punk", "Heavy Metal", "Bluegrass", "Lo-Fi", "Honky Tonk",
        "Banana", "Pickle", "Pancake", "Waffle", "Burrito", "Noodle", "Dumpling", "Biscuit", "Pretzel", "Nacho",
        "Espresso", "Green Chile", "Hot Sauce", "Maple", "Honey", "Peanut Butter", "Sourdough", "Ramen",
        "Sloth", "Badger", "Marmot", "Pika", "Raccoon", "Possum", "Magpie", "Otter", "Walrus", "Narwhal"
    };
    private static final String[] SECOND = {
        "Gecko", "Pinch", "Dyno", "Moon", "Sloper", "Heel Hook", "Monkey", "Crimp", "Jug Haul", "Lunge", "Yeti",
        "Send", "Deadpoint", "Flapper", "Pocket", "Campus", "Mantel", "Barn Door", "Toe Hook", "Whipper", "Beta", "Tendon",
        "Gaston", "Undercling", "Sidepull", "Drop Knee", "Knee Bar", "Bat Hang", "Flag", "Match", "Cross", "Bump",
        "Lock Off", "Rose Move", "Figure Four", "Cut Loose", "Foot Swap", "Smear", "High Step", "Rock Over",
        "Pogo", "Paddle", "Double Clutch", "Skate", "Run and Jump", "Top Out", "Down Climb", "Traverse",
        "Chalk Bag", "Brush", "Tape Job", "Skin Split", "Callus", "Pulley", "Forearm", "Knuckle", "Elbow", "Lat",
        "Pump", "Redpoint", "Onsight", "Session", "Warm Up", "Burn", "Attempt", "Whiff", "Punt", "Dab",
        "Ladder", "Staircase", "Elevator", "Escalator", "Trampoline", "Catapult", "Rocket", "Zipline", "Slingshot",
        "Goat", "Squirrel", "Lizard", "Spider", "Octopus", "Koala", "Gibbon", "Lemur", "Ibex", "Chameleon",
        "Wizard", "Goblin", "Gremlin", "Ninja", "Pirate", "Cowboy", "Astronaut", "Librarian", "Plumber", "Accountant",
        "Machine", "Engine", "Circuit", "Algorithm", "Neuron", "Glitch", "Reboot", "Firmware", "Pixel", "LED",
        "Sunrise", "Sunset", "Eclipse", "Comet", "Crater", "Orbit", "Gravity", "Tide", "Avalanche", "Landslide",
        "Sandwich", "Taco", "Milkshake", "Casserole", "Smoothie", "Omelette", "Stew", "Souffle", "Crumble",
        "Boogie", "Shuffle", "Tango", "Waltz", "Polka", "Mosh", "Encore", "Remix", "Solo", "Riff",
        "Dream", "Nightmare", "Daydream", "Rumour", "Mystery", "Riddle", "Paradox", "Shortcut", "Detour", "Plan B"
    };
    private static final String[] PLACE = {
        "the Garage", "the Basement", "the Moon", "the Front Range", "Denver", "the Dark Side", "the Top Row",
        "the Kick Board", "Column K", "the Left Board", "the Right Board", "Both Boards", "the Seam", "the Middle",
        "Row Eighteen", "the Wooden Holds", "the Yellow Holds", "the Blue Holds", "Last Winter", "Next Summer"
    };

    /** A made-up name. Tens of thousands of them, in a few shapes. */
    public static String name(Random rnd) {
        String a = FIRST[rnd.nextInt(FIRST.length)], b = SECOND[rnd.nextInt(SECOND.length)];
        switch (rnd.nextInt(10)) {
            case 0: return "The " + a + " " + b;
            case 1: return b + " of " + PLACE[rnd.nextInt(PLACE.length)];
            case 2: return a + " " + b + " " + (2 + rnd.nextInt(8));
            case 3: {
                String c = SECOND[rnd.nextInt(SECOND.length)];
                return c.equals(b) ? a + " " + b : b + " and " + c;
            }
            default: return a + " " + b;
        }
    }
}
