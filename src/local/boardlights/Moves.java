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

        public Hold(float x, float y, float arrow, float grade, String label) {
            this.x = x;
            this.y = y;
            this.arrow = arrow;
            this.grade = grade;
            this.label = label;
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
                if (s.match) continue;
                if (b.length() > 0) b.append(", ");
                b.append(s.start && s.to == s.other ? "" : s.hand == 0 ? "L " : "R ").append(s.to.label);
                if (s.grip != UNKNOWN) b.append(' ').append(GRIP[s.grip]);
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
        if (h.arrow < 0) return 0.3f;
        float vx = body[0] - h.x, vy = body[1] - h.y;
        float len = (float) Math.sqrt(vx * vx + vy * vy);
        if (len < 0.01f) return (1 + h.py()) / 2;
        return (1 - (h.px() * vx + h.py() * vy) / len) / 2;
    }

    /** How a hold is held with the body there. */
    static int grip(Hold h, float[] body) {
        if (h.arrow < 0) return UNKNOWN;
        float px = h.px(), py = h.py();
        if (py > 0.5f) return UNDER;
        if (Math.abs(px) < 0.4f) return DOWN;
        float side = body[0] - h.x;
        if (px * side >= 0 || Math.abs(side) < 0.5f) return SIDE;
        // Pulled away from the body: a gaston on a sideways hold; a slanting hold a little to
        // the wrong side is still just pulled down on.
        return Math.abs(px) > 0.9f || Math.abs(side) > 1.5f ? GASTON : DOWN;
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

    private static Step move(List<Hold> h, int from, int stay, int hand, int to) {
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
            c += 0.5f + 0.2f * (lx - rx);
        }
        float[] b = body(s.to, s.other);
        s.gripCost = gripCost(s.to, b);
        s.grip = grip(s.to, b);
        c += 0.9f * s.gripCost + (s.match ? 0.2f : 0.6f * gripCost(s.other, b));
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
                    Step st = move(h, from, stay, hand, i);
                    Node moved = new Node(hand == 0 ? i : at.l, hand == 0 ? at.r : i, at.cost + st.cost, at, st, null);
                    if (!(lastOne && oneFinish)) offer(next, moved);
                    // ... and the other hand may come to the same hold.
                    Step mt = move(h, stay, i, 1 - hand, i);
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
        int moves = 0, cross = 0;
        for (Step s : b.steps) {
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
            b.cost / Math.max(1, moves), costMax, b.skipped.size(), all.size()
        };
    }

    // Fitted on the benchmark problems and the problems with 10 or more repeats of every board, up
    // to 7B (tools/fit_grade.py), one set of weights for 40 degrees and one for 25. On problems
    // left out of the fit: 1.0 grades off on average at 40 degrees (90 in 100 within two grades),
    // 1.2 at 25 (81 in 100 within two).
    static float[] W40 = {-1.6584f, 0.8252f, -0.0429f, 0.5404f, 0.4694f, -0.1821f, 0.0418f, 0.0182f, 0.1279f,
        0.0368f, 0.1850f, 0.2701f, 0.0000f, 0.0000f, 0.3164f, -0.3289f};
    static float[] W25 = {-2.7971f, 1.8470f, 0.0187f, 0.1754f, 0.5808f, -0.1635f, 0.1338f, -0.8316f, 0.2570f,
        0.0903f, 0.1294f, 0.3683f, 0.0000f, 0.0000f, 0.4081f, -0.4286f};

    /** The grade the moves and holds add up to: 0 (5+) upward, with a fraction. */
    public static float grade(Beta b, List<Hold> all, int angle) {
        float[] f = features(b, all), w = angle == 25 ? W25 : W40;
        float g = 0;
        for (int i = 0; i < f.length; i++) g += f[i] * w[i];
        return Math.max(0, Math.min(18, g));
    }
}
