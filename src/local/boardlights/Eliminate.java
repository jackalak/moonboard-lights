package local.boardlights;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The eliminate game: a problem loses one hold every round, down to three. The first start hold
 * and the finish hold never go, and the holds that are left stay spread out as evenly as they
 * can, so the last one in the middle is near the middle of the climb.
 */
final class Eliminate {
    private Eliminate() {
    }

    /** One hold: its name in the problem, where it is on the wall (in holes), and the light it has. */
    static final class H {
        final String token;
        final float x, y;
        final int led;
        /** How hard it is to hold (anything; only compared), for choosing which hold to add. */
        final float cost;

        H(String token, float x, float y, int led, float cost) {
            this.token = token;
            this.x = x;
            this.y = y;
            this.led = led;
            this.cost = cost;
        }
    }

    private static float dist(H a, H b) {
        return (float) Math.hypot(a.x - b.x, a.y - b.y);
    }

    /** How far along the climb a hold is: 0 at the start hold, 1 at the finish. */
    static float along(H h, H s, H f) {
        float dx = f.x - s.x, dy = f.y - s.y, len = dx * dx + dy * dy;
        if (len < 0.01f) return 0.5f;
        return ((h.x - s.x) * dx + (h.y - s.y) * dy) / len;
    }

    private static List<H> inOrder(List<H> mid, final H s, final H f) {
        List<H> all = new ArrayList<>(mid);
        Collections.sort(all, new Comparator<H>() {
            public int compare(H a, H b) {
                int c = Float.compare(along(a, s, f), along(b, s, f));
                return c != 0 ? c : a.token.compareTo(b.token);
            }
        });
        all.add(0, s);
        all.add(f);
        return all;
    }

    /** How uneven the spacing is, from the start hold through these to the finish: {the biggest gap, all gaps squared}. */
    static double[] spread(List<H> mid, H s, H f) {
        List<H> all = inOrder(mid, s, f);
        double max = 0, sq = 0;
        for (int i = 1; i < all.size(); i++) {
            double d = dist(all.get(i - 1), all.get(i));
            max = Math.max(max, d);
            sq += d * d;
        }
        return new double[]{max, sq};
    }

    private static H find(List<H> holds, String token) {
        for (H h : holds) if (h.token.equals(token)) return h;
        return null;
    }

    /**
     * The order the holds come off in; never the start or the finish hold. It is worked out from
     * the end: first the hold that splits the climb most evenly (it is the last one standing
     * between start and finish), then the one that best splits what is left, and so on. Taken
     * off in the opposite order, every round leaves the holds as evenly spread as can be.
     *
     * @return every other hold's name, the first to go first
     */
    static List<String> order(List<H> holds, String start, String finish) {
        H s = find(holds, start), f = find(holds, finish);
        List<String> out = new ArrayList<>();
        if (s == null || f == null) return out;
        List<H> rest = new ArrayList<>();
        for (H h : holds) if (h != s && h != f) rest.add(h);
        List<H> kept = new ArrayList<>();
        while (!rest.isEmpty()) {
            H best = null;
            double[] bs = null;
            for (H h : rest) {
                kept.add(h);
                double[] sp = spread(kept, s, f);
                kept.remove(kept.size() - 1);
                boolean better = bs == null || sp[0] < bs[0] - 1e-4
                        || (Math.abs(sp[0] - bs[0]) <= 1e-4 && (sp[1] < bs[1] - 1e-4
                        || (Math.abs(sp[1] - bs[1]) <= 1e-4 && h.token.compareTo(best.token) < 0)));
                if (better) {
                    best = h;
                    bs = sp;
                }
            }
            kept.add(best);
            rest.remove(best);
            out.add(0, best.token);
        }
        return out;
    }

    /**
     * More holds for a problem that has too few: into the biggest gap goes the hold from the
     * pool that sits best between the two holds on either side of it, until there are n.
     *
     * @return the holds added
     */
    static List<H> fill(List<H> holds, List<H> pool, String start, String finish, int n) {
        List<H> added = new ArrayList<>();
        H s = find(holds, start), f = find(holds, finish);
        if (s == null || f == null) return added;
        List<H> mid = new ArrayList<>();
        Set<Integer> leds = new HashSet<>();
        Set<String> used = new HashSet<>();
        for (H h : holds) {
            if (h != s && h != f) mid.add(h);
            leds.add(h.led);
            used.add(h.token);
        }
        while (mid.size() + 2 < n) {
            List<H> all = inOrder(mid, s, f);
            // The gaps, biggest first: the first one a hold fits into gets it.
            List<Integer> gaps = new ArrayList<>();
            for (int i = 1; i < all.size(); i++) gaps.add(i);
            final List<H> line = all;
            Collections.sort(gaps, new Comparator<Integer>() {
                public int compare(Integer a, Integer b) {
                    return Float.compare(dist(line.get(b - 1), line.get(b)), dist(line.get(a - 1), line.get(a)));
                }
            });
            H pick = null;
            for (int g : gaps) {
                H a = all.get(g - 1), b = all.get(g);
                float ta = along(a, s, f), tb = along(b, s, f), gap = dist(a, b);
                if (gap < 1.9f) break;                  // no room left between any two holds
                float bestScore = Float.MAX_VALUE;
                for (H h : pool) {
                    if (used.contains(h.token) || leds.contains(h.led)) continue;
                    float t = along(h, s, f);
                    if (t <= ta || t >= tb) continue;
                    float da = dist(a, h), db = dist(h, b);
                    if (da < 0.95f || db < 0.95f || da + db > gap + 2.5f) continue;     // not on top of one, not far off the way
                    float score = Math.max(da, db) + 0.3f * (da + db - gap) + 0.25f * h.cost;
                    if (score < bestScore) {
                        bestScore = score;
                        pick = h;
                    }
                }
                if (pick != null) break;
            }
            if (pick == null) break;
            mid.add(pick);
            added.add(pick);
            leds.add(pick.led);
            used.add(pick.token);
        }
        return added;
    }
}
