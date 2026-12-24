package local.boardlights;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The rules of the games that need no screen: a problem's twins and mirrors on the wall, the
 * handicap dice, H-O-R-S-E, the duel's points and the endurance duel's pace.
 */
final class Games {
    private Games() {}

    // ------------------------------------------------------------ twins and mirrors
    // A twin is the same climb moved onto another layer of holds of the wall: the same grid
    // positions in another hold set. A mirror is the climb flipped left to right. Both are
    // worked out on the wall as it is built (Board.wallX / wallY), so on a wall like ours a
    // problem of 2024 has a twin on 2016, 2017 and 2019 and a mirror on each of the four, and a
    // problem across both boards has the mirror of the whole wall. A version only counts if
    // every hold of it lands on a hold that is there (or on a jug of our own, when they are on).

    static final class Variant {
        String label;
        /** The one set all its holds are in; null when there are several. */
        String set;
        boolean mirror;
        /** Its holds as "set:hold" on a home wall, plain on another board. Null: it can't be made here. */
        Problem problem;
        /** Why it can't be made. */
        String why;
    }

    private static float x(String set, int col) {
        return Board.gym ? col : Board.wallX(set, col);
    }

    private static float y(String set, int row) {
        return Board.gym ? row : Board.wallY(set, row);
    }

    private static String said(String set) {
        return Board.gym ? Board.setupName(set) : Board.shortName(set) + " (" + Board.side(set) + ")";
    }

    /** The holds of a problem with their sets and what each is, sorted: two problems with the same one are the same climb. */
    private static String signature(Problem p, String setup) {
        List<String> all = new ArrayList<>();
        List<List<String>> in = Arrays.asList(p.start, p.moves, p.end, p.feet);
        for (int k = 0; k < 4; k++) {
            for (String t : in.get(k)) all.add(k + Board.setOf(t, setup) + ":" + Board.holdOf(t));
        }
        java.util.Collections.sort(all);
        return all.toString();
    }

    /**
     * Every twin and mirror of a problem on the wall as it is built: the ones that can be made
     * first, then the ones that can't with the reason.
     *
     * @param setup the board on screen: a hold set, or Board.MIXED
     */
    static List<Variant> variants(Problem p, String setup) {
        List<Variant> out = new ArrayList<>();
        List<String> all = p.allHolds();
        if (all.isEmpty()) return out;
        List<String> sets = new ArrayList<>();
        if (Board.gym) {
            sets.add(setup);
        } else {
            for (Board.Layer l : Board.layers()) sets.add(l.set);
        }
        // The set most of the problem is in: a version is named after where that one goes.
        Map<String, Integer> count = new LinkedHashMap<>();
        String from = null;
        int most = 0;
        for (String t : all) {
            String s = Board.setOf(t, setup);
            if (!sets.contains(s)) return out;      // a hold of a set that isn't on this wall
            int n = count.containsKey(s) ? count.get(s) + 1 : 1;
            count.put(s, n);
            if (n > most) {
                most = n;
                from = s;
            }
        }
        final boolean several = count.size() > 1;
        Set<String> seen = new HashSet<>();
        seen.add(signature(p, setup));
        List<Variant> not = new ArrayList<>();
        // The mirror where it is, then the twins, then the twins' mirrors; a problem in several
        // sets has its mirrors first (the whole wall's is the one people mean).
        for (int turn = 0; turn < 3; turn++) {
            final int pass = several && turn > 0 ? 3 - turn : turn;
            for (String to : sets) {
                boolean same = to.equals(from);
                if (pass == 0 ? !same : same) continue;
                Variant v = make(p, setup, sets, from, to, pass != 1, several);
                if (v.problem == null) {
                    not.add(v);
                } else if (seen.add(signature(v.problem, setup))) {
                    out.add(v);
                }
            }
        }
        out.addAll(not);
        return out;
    }

    private static Variant make(Problem p, String setup, List<String> sets, String from, String to, boolean mirror, boolean several) {
        final boolean gym = Board.gym;
        Variant v = new Variant();
        v.mirror = mirror;
        final float ax = x(from, 0), ay = y(from, 1), bx = x(to, 0), by = y(to, 1);
        // A problem of one set is named after the set it goes to; one in several sets, after what is done to it.
        // Flipped about the line between the two boards, a problem of one set lands on the other board's set.
        boolean wall = false;
        if (mirror && !gym && !several) {
            String a = Board.layerSet('A', false), b = Board.layerSet('B', false);
            wall = a != null && b != null && Math.abs(ax + bx - x(a, 0) - x(b, 0)) < 0.01f && Math.abs(by - ay) < 0.01f;
        }
        v.label = several ? motion(mirror, ax + bx + Board.COLS - 1, bx - ax, by - ay)
                : !mirror ? "Twin on " + said(to)
                : to.equals(from) ? (gym ? "Mirror" : "Mirror on " + said(to))
                : wall ? "Whole-wall mirror on " + said(to)
                : "Mirror twin on " + said(to);
        Problem q = new Problem();
        q.name = p.name;
        q.grade = p.grade;
        q.angle = p.angle;
        q.setter = "";
        q.date = "";
        int missing = 0;
        boolean footOff = false;
        Set<String> into = new HashSet<>();
        List<List<String>> in = Arrays.asList(p.start, p.moves, p.end, p.feet), o = Arrays.asList(q.start, q.moves, q.end, q.feet);
        for (int k = 0; k < 4; k++) {
            for (String t : in.get(k)) {
                String r = Board.setOf(t, setup), h = Board.holdOf(t);
                float px = x(r, Board.col(h)), py = y(r, Board.row(h));
                float nx = mirror ? ax + bx + (Board.COLS - 1) - px : px + bx - ax, ny = py + by - ay;
                String at = null, atSet = null;
                for (String s : sets) {
                    float c = nx - x(s, 0), rw = ny - y(s, 1) + 1;
                    int ci = Math.round(c), ri = Math.round(rw);
                    if (Math.abs(c - ci) > 0.01f || Math.abs(rw - ri) > 0.01f) continue;
                    if (ci < 0 || ci >= Board.COLS || ri < 1 || ri > Board.rows(s)) continue;
                    String name = Board.name(ci, ri);
                    if (Board.hasHold(s, name) || Board.jugSpot(s, name)) {
                        at = name;
                        atSet = s;
                        break;
                    }
                }
                if (at == null) {
                    missing++;
                    continue;
                }
                if (k == 3 && !Board.isAbove(atSet)) footOff = true;
                into.add(atSet);
                o.get(k).add(gym ? Board.canonical(at) : Board.canonicalToken(atSet + ":" + at));
            }
        }
        if (missing > 0) {
            v.why = missing == 1 ? "one of its holds would be where the wall has none"
                    : missing + " of its holds would be where the wall has none";
            return v;
        }
        if (footOff) {
            v.why = "a hold for the feet would be beside its light, and those can't be shown as feet";
            return v;
        }
        if (!q.feet.isEmpty() && !gym) {
            Set<String> lights = new HashSet<>();
            for (String t : q.allHolds()) {
                if (!lights.add(Board.side(Board.setOf(t, setup)) + Board.holdOf(t))) {
                    v.why = "two of its holds would share one light, which a problem with holds for the feet can't have";
                    return v;
                }
            }
        }
        q.holdsChanged();
        v.set = into.size() == 1 ? into.iterator().next() : null;
        v.problem = q;
        return v;
    }

    /**
     * What is done to a problem that is in several sets, in words.
     *
     * @param k a mirror takes x to k - x
     * @param dx,dy how far it is moved, in holes (for a mirror only dy is used)
     */
    private static String motion(boolean mirror, float k, float dx, float dy) {
        if (!mirror) return "Moved " + how(dx, dy);
        // Named after the mirror line it is nearest to: the whole wall's, or one board's.
        String a = Board.layerSet('A', false), b = Board.layerSet('B', false);
        if (a == null) return "Mirror";
        float ka = 2 * x(a, 0) + Board.COLS - 1;
        if (b == null) return Math.abs(k - ka) < 0.01f && Math.abs(dy) < 0.01f ? "Mirror" : "Mirror, " + how(k - ka, dy);
        float kb = 2 * x(b, 0) + Board.COLS - 1, kw = x(a, 0) + x(b, 0) + Board.COLS - 1;
        String name = "Mirror of the whole wall";
        float off = k - kw;
        if (Math.abs(k - ka) < Math.abs(off)) {
            name = "Mirror on board A";
            off = k - ka;
        }
        if (Math.abs(k - kb) < Math.abs(off)) {
            name = "Mirror on board B";
            off = k - kb;
        }
        return Math.abs(off) < 0.01f && Math.abs(dy) < 0.01f ? name : name + ", " + how(off, dy);
    }

    private static String amount(float d) {
        return Math.abs(Math.abs(d) - 0.5f) < 0.01f ? "half a hold" : Math.abs(Math.abs(d) - 1f) < 0.01f ? "one hold"
                : String.format(java.util.Locale.ROOT, "%.1f holds", Math.abs(d));
    }

    private static String how(float dx, float dy) {
        StringBuilder s = new StringBuilder();
        if (Math.abs(dx) > 5) {
            s.append(dx > 0 ? "onto board B" : "onto board A");
            dx -= Math.signum(dx) * (Board.COLS + Board.gap());
        }
        boolean x = Math.abs(dx) > 0.01f, y = Math.abs(dy) > 0.01f;
        if (x || y) {
            if (s.length() > 0) s.append(", ");
            String up = dy < 0 ? "down" : "up", side = dx < 0 ? "left" : "right";
            if (x && y && Math.abs(Math.abs(dx) - Math.abs(dy)) < 0.01f) s.append(amount(dx)).append(' ').append(up).append(" and ").append(side);
            else if (x && y) s.append(amount(dy)).append(' ').append(up).append(" and ").append(amount(dx)).append(' ').append(side);
            else s.append(amount(x ? dx : dy)).append(' ').append(x ? side : up);
        }
        return s.length() == 0 ? "as it is" : s.toString();
    }

    /** A problem whose holds carry their set, as the board of that one set has it: plain hold names. */
    static Problem plain(Problem p) {
        Problem q = new Problem();
        q.name = p.name;
        q.grade = p.grade;
        q.angle = p.angle;
        q.setter = p.setter;
        q.date = p.date;
        List<List<String>> in = Arrays.asList(p.start, p.moves, p.end, p.feet), o = Arrays.asList(q.start, q.moves, q.end, q.feet);
        for (int k = 0; k < 4; k++) for (String t : in.get(k)) o.get(k).add(Board.canonical(Board.holdOf(t)));
        q.holdsChanged();
        return q;
    }

    // ------------------------------------------------------------ handicap dice
    // One throw gives the open problem a rule. Most rules are only said; three change the
    // lights: a hold is taken out, the problem is mirrored, or the wall goes dark.

    static final int SAY = 0, HOLD_OUT = 1, MIRROR = 2, DARK = 3;

    static final class Rule {
        final int kind;
        final String title, text;

        Rule(int kind, String title, String text) {
            this.kind = kind;
            this.title = title;
            this.text = text;
        }
    }

    static final String[][] SAID = {
        {"No matching", "one hand on each hold, never both"},
        {"Slow motion", "three seconds on every hold before the next move"},
        {"No readjusting", "the way you first take a hold is how you hold it"},
        {"Silent feet", "a foot that makes a sound on the wall is a fall"},
        {"Hover", "hold your hand over each hold for two seconds before you take it"},
        {"Feet follow hands", "feet only on holds your hands have used, and the kicker to start"},
        {"Cut loose", "both feet off the wall once, somewhere in the middle"},
        {"Down again", "top it, then climb back down to the start holds"},
        {"Open hands", "no crimping: open hand on every hold"},
        {"Touch first", "tap each hold with your hand before you take it"},
        {"Two goes", "you get two goes at it, no more"},
        {"Swapped start", "start with your hands the other way round on the start holds"},
    };

    /**
     * One throw of the dice.
     *
     * @param holdOut whether the problem has a hold that can come out
     * @param mirror whether its mirror can be made on this board
     * @param last the rule thrown before: not the same one again
     */
    static Rule roll(Random rnd, boolean holdOut, boolean mirror, Rule last) {
        for (int tries = 0; ; tries++) {
            // Twelve said rules, and the three that change the lights count for seven more.
            int n = rnd.nextInt(SAID.length + 7);
            Rule r;
            if (n < SAID.length) {
                r = new Rule(SAY, SAID[n][0], SAID[n][1]);
            } else if (n < SAID.length + 3) {
                if (!holdOut) continue;
                r = new Rule(HOLD_OUT, "One hold out", "climb it without");
            } else if (n < SAID.length + 5) {
                if (!mirror) continue;
                r = new Rule(MIRROR, "Mirror image", "the same climb, flipped left to right");
            } else {
                r = new Rule(DARK, "Lights out", "ten seconds to learn it, then the wall goes dark");
            }
            if (last == null || tries > 20 || !r.title.equals(last.title)) return r;
        }
    }

    // ------------------------------------------------------------ the duel
    /** Points for a send: three for a flash, two for the second go, one for the third. */
    static int points(int tries) {
        return tries == 1 ? 3 : tries == 2 ? 2 : tries == 3 ? 1 : 0;
    }

    /**
     * The endurance duel: seconds between two holds after this much climbing. A tenth quicker
     * every half minute, and never under two seconds.
     */
    static float pace(float start, long climbedMs) {
        int steps = (int) (Math.max(0, climbedMs) / 30000);
        return Math.max(2f, (float) (start * Math.pow(0.9, steps)));
    }

    // ------------------------------------------------------------ H-O-R-S-E
    // One climber sets a problem and must climb it first. If they can, the others try it in
    // turn, and whoever can't takes a letter. Then the next climber sets. Whoever has the whole
    // word is out; the last one left wins.

    static final class Horse {
        static final int CHOOSE = 0, FIRST = 1, REPEAT = 2, OVER = 3;
        final List<String> names;
        final String word;
        final int[] letters;
        int setter, at = -1, phase = CHOOSE;
        private final List<int[]> before = new ArrayList<>();

        Horse(List<String> names, String word) {
            this.names = new ArrayList<>(names);
            this.word = word;
            letters = new int[names.size()];
        }

        boolean out(int i) {
            return letters[i] >= word.length();
        }

        int alive() {
            int n = 0;
            for (int i = 0; i < letters.length; i++) if (!out(i)) n++;
            return n;
        }

        /** The one climber left, or -1 while more than one is in. */
        int winner() {
            if (alive() != 1) return -1;
            for (int i = 0; i < letters.length; i++) if (!out(i)) return i;
            return -1;
        }

        /** The letters a climber has, such as "H-O"; a dash for none. */
        String lettersOf(int i) {
            if (letters[i] == 0) return "\u2013";
            StringBuilder b = new StringBuilder();
            for (int k = 0; k < Math.min(letters[i], word.length()); k++) b.append(k == 0 ? "" : "-").append(word.charAt(k));
            return b.toString();
        }

        private int nextIn(int i) {
            for (int k = 1; k <= letters.length; k++) {
                int j = (i + k) % letters.length;
                if (!out(j)) return j;
            }
            return i;
        }

        private void keep() {
            int[] s = new int[letters.length + 3];
            System.arraycopy(letters, 0, s, 0, letters.length);
            s[letters.length] = setter;
            s[letters.length + 1] = at;
            s[letters.length + 2] = phase;
            before.add(s);
        }

        boolean canUndo() {
            return !before.isEmpty();
        }

        /** Takes back the last thing that was said. */
        void undo() {
            if (before.isEmpty()) return;
            int[] s = before.remove(before.size() - 1);
            System.arraycopy(s, 0, letters, 0, letters.length);
            setter = s[letters.length];
            at = s[letters.length + 1];
            phase = s[letters.length + 2];
        }

        private void pass() {
            setter = nextIn(setter);
            at = -1;
            phase = CHOOSE;
        }

        /** The setter has chosen the problem: now they climb it first. */
        void chosen() {
            if (phase != CHOOSE) return;
            keep();
            phase = FIRST;
        }

        /** The setter climbed their own problem, or fell: then nobody takes a letter and the next one sets. */
        void setterDid(boolean sent) {
            if (phase != FIRST) return;
            keep();
            if (!sent) {
                pass();
                return;
            }
            phase = REPEAT;
            at = nextIn(setter);
            if (at == setter) pass();
        }

        /** The climber whose go it is repeated it, or takes a letter. */
        void did(boolean sent) {
            if (phase != REPEAT) return;
            keep();
            if (!sent) letters[at]++;
            if (alive() <= 1) {
                phase = OVER;
                return;
            }
            int j = nextIn(at);
            if (j == setter) pass();
            else at = j;
        }
    }
}
