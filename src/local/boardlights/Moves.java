package local.boardlights;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out how a problem is climbed: which hand takes which hold, where the body is for each
 * move, and so how each hold is held: straight down, as a side pull, as a gaston or as an
 * undercling. From that comes a guess at the grade that needs no AI model.
 *
 * A gaston: a hold whose good edge faces sideways, taken from its wrong side. A hold best pulled
 * to the left (arrow to the right) is a side pull when the other hand, and so the body, is to
 * its left, and a gaston when you come to it from the right. Pressing out on a gaston needs a
 * foot under it. A problem has only its own holds for the feet, so a gaston with none of them
 * below it (and too high for the kickboard) is a "bare" gaston, and counts as harder.
 *
 * Two hands on one hold (a match, or a problem that starts on one hold) is easy on a hold with
 * room for two and hard on one without (HoldInfo.room).
 *
 * Which of the four a hold is, coming from the left and coming from the right, is written down
 * for every hold in hold_labels.tsv (HoldInfo.fromLeft, fromRight): it follows from the arrow
 * (ruleGrip), and people who know the hold can correct it there.
 *
 * Positions are in holes (20 cm) on the wall. A hold is best pulled opposite to its arrow
 * (see HoldInfo). The body is taken to hang between the hands, about two holes below the lower
 * one, or nearer the upper one when the hands are far apart.
 */
public final class Moves {
    public static final int DOWN = 0, SIDE = 1, GASTON = 2, UNDER = 3, UNKNOWN = 4;
    public static final String[] GRIP = {"down", "side pull", "gaston", "undercling", ""};

    /** Further than this between the two hands is more than most people span: 175 cm. */
    public static final float MAX_SPAN = 8.75f;
    private static final float SKIP = 2.2f;

    public static final class Hold {
        public final float x, y;
        /** Arrow direction, degrees clockwise from up; below 0 if not known. */
        public final float arrow;
        /** The usual grade of problems that use the hold (0 = 5+). */
        public final float grade;
        public final String label;
        /** Room for two hands: 0 (none) to 1 (plenty). */
        public final float room;
        /** How hard the hold is to hold, in grades over or under the board's middle hold. */
        public final float hard;
        /**
         * A jug of our own: it has no direction. It is as good pulled to either side as straight
         * down, so it is never a gaston; only as an undercling, from above, is it no use.
         */
        public final boolean any;
        /** How it is held coming from the left, and from the right: DOWN, SIDE, GASTON, UNDER; -1 = not known. */
        public final int gl, gr;
        /**
         * What coming to it from the left, and from the right, adds to the grade (grades at 40
         * degrees), as the real problems on its board show it; NaN where they don't tell.
         */
        public final float sl, sr;

        public Hold(float x, float y, float arrow, float grade, String label) {
            this(x, y, arrow, grade, label, 0.5f, 0);
        }

        public Hold(float x, float y, float arrow, float grade, String label, float room, float hard) {
            this(x, y, arrow, grade, label, room, hard, false);
        }

        public Hold(float x, float y, float arrow, float grade, String label, float room, float hard, boolean any) {
            this(x, y, arrow, grade, label, room, hard, any, ruleGrip(arrow, true), ruleGrip(arrow, false));
        }

        public Hold(float x, float y, float arrow, float grade, String label, float room, float hard, boolean any, int gl, int gr) {
            this(x, y, arrow, grade, label, room, hard, any, gl, gr, Float.NaN, Float.NaN);
        }

        public Hold(float x, float y, float arrow, float grade, String label, float room, float hard, boolean any, int gl, int gr,
                    float sl, float sr) {
            this.sl = sl;
            this.sr = sr;
            this.gl = gl;
            this.gr = gr;
            this.any = any;
            this.x = x;
            this.y = y;
            this.arrow = arrow;
            this.grade = grade;
            this.label = label;
            this.room = room;
            this.hard = hard;
        }

        /** The direction the hold is best pulled in (unit vector; straight down if unknown). */
        float px() {
            return arrow < 0 ? 0 : (float) -Math.sin(Math.toRadians(arrow));
        }

        float py() {
            return arrow < 0 ? -1 : (float) -Math.cos(Math.toRadians(arrow));
        }
    }

    public static final class Step {
        /** 0 = left hand, 1 = right hand. */
        public int hand;
        public Hold to, from, other;
        /** How the hold is held once the move is made: DOWN, SIDE, GASTON, UNDER or UNKNOWN. */
        public int grip;
        /** Between the two hands once the move is made, in holes. */
        public float span;
        /** 0 = held just as the hold is made for ... 1 = pulled the wrong way round. */
        public float gripCost;
        public float cost;
        public boolean cross, match, start;
        /** The hold is a finish hold. Matching it is how a problem ends, not an awkward move. */
        public boolean finish;

        /** Both hands on a hold in the middle of the problem that is tight for two (or has no room at all). */
        public boolean tightMatch() {
            return match && !start && !finish && squeeze > 0.4f;
        }
        /** A gaston with no hold of the problem under it for a foot. */
        public boolean bare;
        /** Two hands on this hold: 0 when it has room for both ... 1 when it has none. */
        public float squeeze;
        /** A gaston taken while the other hand is on a gaston too. */
        public boolean twoGastons;
        /** A cross: how far the left hand is to the right of the right hand, in holes. */
        public float crossBy;

        /**
         * A cross that takes some doing: the hands a hole and a half or more past each other. (One
         * hand a single column past the other, on a hold well above it, is hands stacked, not crossed.)
         */
        public boolean hardCross() {
            return cross && crossBy >= HARD_CROSS;
        }

        /**
         * What the side this hold is come to from adds to the grade (grades at 40 degrees): its
         * measured left or right side when the other hand, and so the body, is a column or more to
         * that side; 0 from below. NaN where the hold has no measured sides (its words decide).
         */
        public float side() {
            if (start || match || other == null || to == null) return 0;
            if (Float.isNaN(to.sl) || Float.isNaN(to.sr)) return Float.NaN;
            float dx = other.x - to.x;
            return dx >= SIDE_AT ? to.sr : dx <= -SIDE_AT ? to.sl : 0;
        }

        /**
         * Come to from its hard side: a hold the real problems show to be a third of a grade or
         * more harder from here; or, where they don't tell, a gaston by its label with the hands
         * two and a half holes or more apart sideways.
         */
        public boolean hardSide() {
            if (start || match || other == null || to == null) return false;
            float sd = side();
            if (!Float.isNaN(sd)) return sd >= HARD_SIDE;
            return grip == GASTON && Math.abs(other.x - to.x) >= 2.5f;
        }
    }

    public static final class Beta {
        public final List<Step> steps = new ArrayList<>();
        public final List<Hold> skipped = new ArrayList<>();
        public float cost;

        /** The hand moves, without the start. */
        public int moves() {
            int n = 0;
            for (Step s : steps) if (!s.start) n++;
            return n;
        }

        public float maxSpan() {
            float m = 0;
            for (Step s : steps) m = Math.max(m, s.span);
            return m;
        }

        public int count(int grip) {
            int n = 0;
            for (Step s : steps) if (s.grip == grip) n++;
            return n;
        }

        /** "L F5 down, R E8 side pull, L H10 gaston, ...": each hold in the order the hands take it. */
        public String describe() {
            StringBuilder b = new StringBuilder();
            for (Step s : steps) {
                if (s.match) {
                    // Not a line of its own; a match on a hold that is tight for two is worth a word.
                    if (s.tightMatch()) b.append(" (then both hands on it: tight)");
                    continue;
                }
                if (b.length() > 0) b.append(", ");
                b.append(s.start && s.to == s.other ? "" : s.hand == 0 ? "L " : "R ").append(s.to.label);
                if (s.grip != UNKNOWN) b.append(' ').append(GRIP[s.grip]);
                if (s.bare) b.append(" (no foot under it)");
                if (s.twoGastons) b.append(" (both hands on gastons)");
                if (s.hardSide()) b.append(" (its hard side)");
                if (s.cross) b.append(" (crossing)");
            }
            return b.toString();
        }
    }

    private static float dist(Hold a, Hold b) {
        float dx = a.x - b.x, dy = a.y - b.y;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    /** Where the chest is with the hands on these two holds: {x, y}. */
    static float[] body(Hold a, Hold b) {
        float lo = Math.min(a.y, b.y), hi = Math.max(a.y, b.y);
        float y = Math.max(Math.min(lo - 1.75f, hi - 3f), hi - 4.25f);
        return new float[]{(a.x + b.x) / 2, y};
    }

    /** 0 when the body pulls the hold just the way it is made for, 1 when the opposite way. */
    static float gripCost(Hold h, float[] body) {
        if (h.any) {
            // Nothing from below or from either side; from above (an undercling) as bad as it gets.
            float ax = body[0] - h.x, ay = body[1] - h.y, al = (float) Math.sqrt(ax * ax + ay * ay);
            return ay <= 0 || al < 0.01f ? 0 : ay / al;
        }
        if (h.arrow < 0 && h.gl < 0) return 0.3f;
        float c = pullCost(h, body);
        // What the hold is called from this side has its say: a gaston is never a good grip,
        // a side pull never a bad one, however the angles happen to work out.
        int g = grip(h, body);
        if (g == GASTON) return Math.max(c, 0.6f);
        if (g == SIDE) return Math.min(c, 0.4f);
        return c;
    }

    /**
     * The same from the arrow alone: how far the pull on the hold is from the way it is made for.
     * (The endless climb picks its holds by this, as it did before the holds had their labels.)
     */
    static float pullCost(Hold h, float[] body) {
        if (h.any) {
            float ax = body[0] - h.x, ay = body[1] - h.y, al = (float) Math.sqrt(ax * ax + ay * ay);
            return ay <= 0 || al < 0.01f ? 0 : ay / al;
        }
        if (h.arrow < 0) return 0.3f;
        float vx = body[0] - h.x, vy = body[1] - h.y;
        float len = (float) Math.sqrt(vx * vx + vy * vy);
        if (len < 0.01f) return (1 + h.py()) / 2;
        return (1 - (h.px() * vx + h.py() * vy) / len) / 2;
    }

    /**
     * How a hold with this arrow is held coming from the left (the body on its left) or from the
     * right, when nobody has said otherwise. The arrow points at the hold's best edge, and the hold
     * is pulled the other way:
     *   arrow up: straight down from either side
     *   arrow up and to the right, or to the right: pulled to the left, so a side pull from the
     *     left and a gaston from the right (and the mirror image for an arrow to the left)
     *   arrow down: an undercling
     *   arrow down and to one side: an undercling from its good side, as bad as a gaston from the other
     * The same table as RULE in tools/hold_data.py.
     */
    public static int ruleGrip(float arrow, boolean fromLeft) {
        if (arrow < 0) return -1;
        int d = (Math.round(arrow / 45f) % 8 + 8) % 8;        // 0 = N, 1 = NE ... 7 = NW
        switch (d) {
            case 0: return DOWN;
            case 1: case 2: return fromLeft ? SIDE : GASTON;
            case 3: return fromLeft ? UNDER : GASTON;
            case 4: return UNDER;
            case 5: return fromLeft ? GASTON : UNDER;
            default: return fromLeft ? GASTON : SIDE;
        }
    }

    // Which is the easier way to hold a hold, for the body straight under it: down, side pull, undercling, gaston.
    private static final int[] RANK = {0, 1, 3, 2, 4};

    /** How a hold is held with the body there. */
    static int grip(Hold h, float[] body) {
        if (h.any) return DOWN;
        if (h.gl < 0 || h.gr < 0 || h.gl > UNDER || h.gr > UNDER) return UNKNOWN;
        if (h.gl == h.gr) return h.gl;
        float side = body[0] - h.x;
        // Under the hold, or nearly: neither side, and it is held the easier of its two ways. A hold
        // that slants (arrow up and to one side) has a wider "under" than one that faces sideways.
        boolean slants = h.arrow >= 0 && Math.abs(h.px()) < 0.9f && Math.abs(h.py()) < 0.9f;
        if (Math.abs(side) < (slants ? 1f : 0.5f)) return RANK[h.gl] <= RANK[h.gr] ? h.gl : h.gr;
        return side < 0 ? h.gl : h.gr;
    }

    private static final class Node {
        final int l, r;
        final float cost;
        final Node prev;
        final Step step;        // the move that led here; null for the start or a skipped hold
        final Hold skipped;

        Node(int l, int r, float cost, Node prev, Step step, Hold skipped) {
            this.l = l;
            this.r = r;
            this.cost = cost;
            this.prev = prev;
            this.step = step;
            this.skipped = skipped;
        }
    }

    /** A gaston on a hold this low has the kickboard under it. */
    static final float KICKBOARD_ROW = 6.5f;
    /**
     * Extra cost of a gaston with no foot under it, of two hands on a hold with no room, and of
     * taking a gaston while the other hand is on one too. (The match was 0.8 up to 4.14: the hands
     * were sent to match on holds that take two fingers each.)
     */
    static float BARE = 0.5f, SQUEEZE = 1.2f, TWO_GASTONS = 0.6f;
    static final float HARD_CROSS = 1.5f;

    /** True if x, y is a place for the foot that presses against a gaston on this hold. */
    public static boolean underGaston(Hold gaston, float x, float y) {
        float dy = gaston.y - y;
        return dy >= 3f && dy <= 8f && Math.abs(x - gaston.x) <= 1.5f;
    }

    /** True if the gaston on hold "to" has no foot: none of the other holds, nor the kickboard, is under it. */
    private static boolean bare(List<Hold> h, int to, int stay, List<Hold> feet) {
        Hold g = h.get(to);
        if (g.y <= KICKBOARD_ROW) return false;
        for (int i = 0, n = h.size(); i < n; i++) {
            if (i == to || i == stay) continue;
            Hold f = h.get(i);
            if (underGaston(g, f.x, f.y)) return false;
        }
        if (feet != null) for (Hold f : feet) if (underGaston(g, f.x, f.y)) return false;
        return true;
    }

    private static Step move(List<Hold> h, int from, int stay, int hand, int to, List<Hold> feet) {
        Step s = new Step();
        s.hand = hand;
        s.to = h.get(to);
        s.from = h.get(from);
        s.other = h.get(stay);
        s.match = to == stay;
        s.span = s.match ? 0 : dist(s.to, s.other);
        float c = 0.15f;
        if (s.span > MAX_SPAN) c += 6 + (s.span - MAX_SPAN) * 3;
        float far = Math.max(0, s.span - 3);
        c += 0.12f * far * far;
        float travel = Math.max(0, dist(s.from, s.to) - 3);
        c += 0.03f * travel * travel;
        if (s.to.y < s.other.y - 1.5f) c += 0.3f;
        float lx = hand == 0 ? s.to.x : s.other.x, rx = hand == 0 ? s.other.x : s.to.x;
        if (!s.match && lx > rx + 0.75f) {
            s.cross = true;
            s.crossBy = lx - rx;
            c += 0.5f + 0.2f * (lx - rx);
        }
        float[] b = body(s.to, s.other);
        s.gripCost = gripCost(s.to, b);
        s.grip = grip(s.to, b);
        c += 0.9f * s.gripCost + (s.match ? 0.2f : 0.6f * gripCost(s.other, b));
        if (s.match) {
            s.squeeze = 1 - s.to.room;
            c += SQUEEZE * s.squeeze;
        }
        if (s.grip == GASTON && bare(h, to, stay, feet)) {
            s.bare = true;
            c += BARE;
        }
        if (s.grip == GASTON && !s.match && grip(s.other, b) == GASTON) {
            s.twoGastons = true;
            c += TWO_GASTONS;
        }
        s.cost = c;
        return s;
    }

    private static void offer(Map<Integer, Node> layer, Node n) {
        int key = n.l * 64 + n.r;
        Node old = layer.get(key);
        if (old == null || n.cost < old.cost) layer.put(key, n);
    }

    /**
     * The easiest way up: start holds (one or two), the holds between, finish holds (one or two).
     * A hold between that no hand needs is left out (it is for the feet) and listed as skipped.
     */
    public static Beta solve(List<Hold> start, List<Hold> between, List<Hold> end) {
        return solve(start, between, end, false);
    }

    /**
     * @param freeSkip leaving a hold out costs nothing: the easiest way up for the hands over any
     *                 of the holds, used to see whether one more hold would make it easier
     */
    public static Beta solve(List<Hold> start, List<Hold> between, List<Hold> end, boolean freeSkip) {
        return solve(start, between, end, freeSkip, null);
    }

    /** @param feet holds that are only for the feet (may be null): they count as a foot under a gaston */
    public static Beta solve(List<Hold> start, List<Hold> between, List<Hold> end, boolean freeSkip, List<Hold> feet) {
        Beta out = new Beta();
        if (start.isEmpty() || end.isEmpty()) return out;
        final List<Hold> h = new ArrayList<>();
        List<Hold> s = new ArrayList<>(start.subList(0, Math.min(2, start.size())));
        Collections.sort(s, (a, b) -> Float.compare(a.x, b.x));
        h.addAll(s);
        List<Hold> m = new ArrayList<>(between);
        if (start.size() > 2) m.addAll(start.subList(2, start.size()));
        Collections.sort(m, (a, b) -> a.y != b.y ? Float.compare(a.y, b.y) : Float.compare(a.x, b.x));
        h.addAll(m);
        List<Hold> e = new ArrayList<>(end.subList(0, Math.min(2, end.size())));
        Collections.sort(e, (a, b) -> a.y != b.y ? Float.compare(a.y, b.y) : Float.compare(a.x, b.x));
        final int firstEnd = h.size();
        h.addAll(e);
        final int n = h.size();
        if (n > 60) return out;

        Map<Integer, Node> layer = new HashMap<>();
        Node first = new Node(0, s.size() - 1, 0, null, null, null);
        layer.put(first.l * 64 + first.r, first);
        for (int i = s.size(); i < n; i++) {
            Map<Integer, Node> next = new HashMap<>();
            boolean finish = i >= firstEnd, lastOne = i == n - 1, oneFinish = n - firstEnd == 1;
            for (Node at : layer.values()) {
                for (int hand = 0; hand < 2; hand++) {
                    int from = hand == 0 ? at.l : at.r, stay = hand == 0 ? at.r : at.l;
                    // Two finish holds: one hand each.
                    if (finish && !oneFinish && lastOne && stay != n - 2) continue;
                    Step st = move(h, from, stay, hand, i, feet);
                    st.finish = finish;
                    Node moved = new Node(hand == 0 ? i : at.l, hand == 0 ? at.r : i, at.cost + st.cost, at, st, null);
                    if (!(lastOne && oneFinish)) offer(next, moved);
                    // ... and the other hand may come to the same hold.
                    Step mt = move(h, stay, i, 1 - hand, i, feet);
                    mt.finish = finish;
                    offer(next, new Node(i, i, moved.cost + mt.cost, moved, mt, null));
                }
                if (!finish) offer(next, new Node(at.l, at.r, at.cost + (freeSkip ? 0 : SKIP), at, null, h.get(i)));
            }
            if (next.isEmpty()) return out;
            layer = next;
        }
        Node best = null;
        for (Node at : layer.values()) if (best == null || at.cost < best.cost) best = at;
        if (best == null) return out;
        out.cost = best.cost;
        List<Step> rev = new ArrayList<>();
        for (Node at = best; at != null; at = at.prev) {
            if (at.step != null) rev.add(at.step);
            if (at.skipped != null) out.skipped.add(at.skipped);
        }
        // How the start holds are held, hanging below them.
        for (int i = 0; i < s.size(); i++) {
            Step st = new Step();
            st.start = true;
            st.hand = s.size() == 1 ? 0 : i;
            st.to = st.from = s.get(i);
            st.other = s.get(s.size() - 1 - i);
            st.span = dist(st.to, st.other);
            float[] b = body(st.to, st.other);
            st.grip = grip(st.to, b);
            st.gripCost = gripCost(st.to, b);
            if (s.size() == 1) st.squeeze = 1 - st.to.room;       // both hands start on the one hold
            out.steps.add(st);
        }
        Collections.reverse(rev);
        out.steps.addAll(rev);
        return out;
    }

    // ------------------------------------------------------------------ the grade

    /** What the grade is worked out from. */
    public static float[] features(Beta b, List<Hold> all) {
        float sum = 0, max = 0;
        float[] top = new float[3];
        for (Hold h : all) {
            sum += h.grade;
            max = Math.max(max, h.grade);
            float g = h.grade;
            for (int i = 0; i < 3; i++) {
                if (g > top[i]) {
                    float t = top[i];
                    top[i] = g;
                    g = t;
                }
            }
        }
        int nTop = Math.min(3, all.size());
        float topMean = 0;
        for (int i = 0; i < nTop; i++) topMean += top[i] / Math.max(1, nTop);
        float spanSum = 0, spanMax = 0, gripSum = 0, gripMax = 0, costMax = 0;
        float hardSum = 0, hardMax = -9, squeeze = 0;
        int moves = 0, cross = 0, bare = 0, hands = 0;
        Hold before = null;
        for (Step s : b.steps) {
            if (s.bare) bare++;
            squeeze += s.squeeze;
            if (s.to != before) {
                hardSum += s.to.hard;
                hardMax = Math.max(hardMax, s.to.hard);
                hands++;
            }
            before = s.to;
            gripSum += s.gripCost;
            gripMax = Math.max(gripMax, s.gripCost);
            if (s.start) continue;
            moves++;
            spanSum += s.span;
            spanMax = Math.max(spanMax, s.span);
            costMax = Math.max(costMax, s.cost);
            if (s.cross) cross++;
        }
        int n = Math.max(1, all.size()), st = Math.max(1, b.steps.size());
        return new float[]{
            1, sum / n, max, topMean, spanMax, spanSum / Math.max(1, moves), moves,
            gripSum / st, gripMax, b.count(GASTON), b.count(UNDER), cross,
            b.cost / Math.max(1, moves), costMax, b.skipped.size(), all.size(),
            bare, squeeze, hardSum / Math.max(1, hands), hands == 0 ? 0 : hardMax
        };
    }

    // Fitted on the benchmark problems and the problems with 10 or more repeats of every board, up
    // to 7B (tools/fit_grade.py), one set of weights for 40 degrees and one for 25. On problems
    // left out of the fit: 0.9 grades off on average at 40 degrees (91 in 100 within two grades),
    // 1.1 at 25 (83 in 100 within two).
    //
    // The last four: gastons with no foot under them, two hands on holds without room for two,
    // and how hard the holds the hands use are to hold (their average, and the worst). The fit
    // gave a bare gaston 0.22 of a grade at 40 degrees and 0.30 at 25, over a gaston with a foot.
    // That is on the low side: where the body is for a move is a guess, and a feature that is
    // partly noise comes out of a fit too small. On our wall they felt clearly harder, so a bare
    // gaston counts half a grade (BARE_GRADE).
    static final float BARE_GRADE = 0.5f;
    static float[] W40 = {0.2122f, 0.7195f, -0.0282f, 0.2643f, 0.3293f, 0.1228f, 0.0497f, -0.6639f, 0.0948f,
        -0.1202f, 0.0785f, 0.2455f, 0.0000f, 0.0000f, 0.2229f, -0.2175f, BARE_GRADE, 0.5444f, 0.3981f, 0.0194f};
    static float[] W25 = {1.0913f, 1.0125f, -0.0126f, -0.1884f, 0.3999f, 0.1473f, 0.0042f, 0.8497f, 0.0184f,
        -0.0788f, -0.0551f, 0.4214f, 0.0000f, 0.0000f, 0.3383f, -0.2411f, BARE_GRADE, 0.6963f, 0.6102f, 0.0268f};

    // ---- the editor's "Guess": a small net on the same 20 numbers (tools/fit_grade_net.py).
    // On problems left out of both fits it is 0.69 grades off on average at 40 degrees (the
    // straight line above: 0.89) and within one grade 76 times in 100 (65); at 25 degrees 1.06
    // (1.14) and 63 in 100 (55). The AI setter keeps the line: its grades were tuned by feel on it.
    private static final int NET_IN = 20, NET_H = 24, NET_SIZE = 2 * NET_IN + NET_IN * NET_H + NET_H + NET_H * NET_H + NET_H + NET_H + 1;
    private static volatile float[] net40, net25;

    /** Reads the net's numbers: a line for 40 degrees and one for 25 (the angle, then NET_SIZE numbers). */
    public static void loadNet(java.io.InputStream in) throws java.io.IOException {
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
        for (String line; (line = r.readLine()) != null; ) {
            String[] p = line.trim().split(" ");
            if (p.length != NET_SIZE + 1) continue;
            float[] v = new float[NET_SIZE];
            try {
                for (int i = 0; i < NET_SIZE; i++) v[i] = Float.parseFloat(p[i + 1]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (p[0].equals("40")) net40 = v;
            else if (p[0].equals("25")) net25 = v;
        }
    }

    /** What the net alone makes of the 20 numbers; NaN if it has not been read. */
    static float net(float[] f, int angle) {
        float[] v = angle == 25 ? net25 : net40;
        if (v == null || f.length != NET_IN) return Float.NaN;
        float[] x = new float[NET_IN], h1 = new float[NET_H], h2 = new float[NET_H];
        for (int i = 0; i < NET_IN; i++) x[i] = i == 12 || i == 13 ? 0 : (f[i] - v[i]) / v[NET_IN + i];
        int at = 2 * NET_IN;
        for (int o = 0; o < NET_H; o++) {
            float s = v[at + NET_IN * NET_H + o];
            for (int i = 0; i < NET_IN; i++) s += v[at + o * NET_IN + i] * x[i];
            h1[o] = Math.max(0, s);
        }
        at += NET_IN * NET_H + NET_H;
        for (int o = 0; o < NET_H; o++) {
            float s = v[at + NET_H * NET_H + o];
            for (int i = 0; i < NET_H; i++) s += v[at + o * NET_H + i] * h1[i];
            h2[o] = Math.max(0, s);
        }
        at += NET_H * NET_H + NET_H;
        float out = v[at + NET_H];
        for (int i = 0; i < NET_H; i++) out += v[at + i] * h2[i];
        return out;
    }

    /**
     * The grade for the editor's "Guess": the net's, never more than a grade and a half from
     * the straight line's (a net can go anywhere on a kind of problem it has not seen, such
     * as the mixed wall or our own jugs). Without the net: the line's.
     */
    public static float guess(Beta b, List<Hold> all, int angle) {
        float line = grade(b, all, angle), n = net(features(b, all), angle);
        if (Float.isNaN(n)) return line;
        return Math.max(0, Math.min(18, Math.max(line - 1.5f, Math.min(line + 1.5f, n))));
    }

    // ---- what the fitted line misses, set by feel on the wall (4.15)
    //
    // The line above is fitted to the real problems, where awkward moves are rare and sit on good
    // holds, so it gives them next to nothing (a gaston even comes out a shade under no gaston).
    // On the wall they are what makes an easy problem hard. Each of these is added on top:
    //   a cross of the hands (a real one, see Step.hardCross); a gaston taken while the other hand is on a gaston too; a gaston at
    //   all; a long move to a gaston (for each hole over three between the hands); a match in the
    //   middle of the problem on a hold without room for two hands.
    // A long move to a side pull is the other way round: easier than the same move to a hold
    // pulled straight down, so it takes a little off.
    // CENTRE takes off what all this adds to an ordinary problem with none of the awkward moves,
    // so that the grades of ordinary problems stay where they were.
    static float CROSS_FEEL = 0.4f, TWO_GASTONS_FEEL = 0.5f, GASTON_FEEL = 0.2f, FAR_GASTON_FEEL = 0.15f,
            MID_SQUEEZE_FEEL = 0.6f, FAR_SIDE_FEEL = -0.05f;
    // ---- the side a hold is come to from, measured (4.16)
    //
    // Fitted one board at a time (tools/fit_window.py), the real problems do tell which side of a
    // hold is the hard one, for about a third of the holds that are used from both sides: half to
    // three quarters of a grade on the clearest (2016 F14, F10, C13, F7). Pooled over all holds
    // and boards, as the line above is, it averages out to nothing, which is why 4.15 had to set
    // the gaston by feel. Where a hold has measured sides they are used as they are (Hold.sl, sr;
    // Step.side()), and GASTON_FEEL is only for the holds without. At 25 degrees a side counts
    // for less: the same holds measured at both angles give 0.5 to 0.7 of the 40 degree figure,
    // and the 40 degree sides, tried on the 25 degree problems, fit best at 0.75 (fit_extras.py).
    static final float SIDE_AT = 0.75f, HARD_SIDE = 0.3f, SIDE25 = 0.7f;
    // Measured on 1,120 problems the 4.14 setter made for our wall (each board alone and the mixed
    // wall, every grade): those with no awkward move came out 0.31 of a grade higher at 40 degrees
    // and 0.22 at 25 with the hold labels and the weights above (4.15); with the measured sides
    // in place of the gaston by label on the holds that have them, 0.15 and 0.14 (4.16).
    static float CENTRE40 = 0.15f, CENTRE25 = 0.14f;

    /**
     * The awkward moves, counted: {hard crosses, gastons taken with the other hand on a gaston, gastons,
     * holes over three on moves to a gaston, squeeze of matches in the middle of the problem (not the finish), holes
     * over three on moves to a side pull, the same on moves to a hold pulled straight down, and what the
     * measured sides of the holds add (Step.side(), grades at 40 degrees)}. A hold with measured sides
     * is a "gaston" here when it is come to from its hard side, whatever its label; one without, by its label.
     */
    public static float[] extras(Beta b) {
        float cross = 0, two = 0, gaston = 0, farGaston = 0, squeeze = 0, farSide = 0, farDown = 0, side = 0;
        for (Step s : b.steps) {
            if (s.start) continue;
            if (s.hardCross()) cross++;
            if (s.twoGastons) two++;
            if (s.match && !s.finish) squeeze += s.squeeze;
            float far = Math.max(0, s.span - 3), sd = s.side();
            boolean known = !Float.isNaN(sd);
            if (known) side += sd;
            if (known ? sd >= HARD_SIDE / 2 : s.grip == GASTON) {
                if (!known) gaston++;
                farGaston += far;
            } else if (s.grip == SIDE) {
                farSide += far;
            } else if (s.grip == DOWN) {
                farDown += far;
            }
        }
        return new float[]{cross, two, gaston, farGaston, squeeze, farSide, farDown, side};
    }

    /** What the awkward moves add to the grade (see above), before CENTRE comes off. */
    static float feel(Beta b, int angle) {
        float[] e = extras(b);
        return CROSS_FEEL * e[0] + TWO_GASTONS_FEEL * e[1] + GASTON_FEEL * e[2] + FAR_GASTON_FEEL * Math.min(6, e[3])
                + MID_SQUEEZE_FEEL * e[4] + Math.max(-0.3f, FAR_SIDE_FEEL * e[5]) + (angle == 25 ? SIDE25 : 1) * e[7];
    }

    /**
     * How many moves an easy problem should not hinge on: hard crosses, gastons with the other hand on
     * a gaston, matches in the middle of the problem on a hold that is tight for two hands, and holds
     * come to from their hard side (Step.hardSide()).
     */
    public static int awkward(Beta b) {
        int n = 0;
        for (Step s : b.steps) {
            if (s.start) continue;
            if (s.hardCross()) n++;
            if (s.twoGastons) n++;
            if (s.tightMatch()) n++;
            if (s.hardSide()) n++;
        }
        return n;
    }

    /** The grade the moves and holds add up to: 0 (5+) upward, with a fraction. */
    public static float grade(Beta b, List<Hold> all, int angle) {
        float[] f = features(b, all), w = angle == 25 ? W25 : W40;
        float g = 0;
        for (int i = 0; i < f.length; i++) g += f[i] * w[i];
        g += feel(b, angle) - (angle == 25 ? CENTRE25 : CENTRE40);
        return Math.max(0, Math.min(18, g));
    }
}
