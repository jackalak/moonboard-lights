package local.boardlights;

import java.util.ArrayList;
import java.util.List;

/** One problem: its name, grade and the holds that make it up. */
public class Problem {
    public String name;
    public String grade;
    public String setter;
    public int repeats;
    public boolean benchmark;
    public int angle;          // 25 or 40, or 0 when unknown
    public String date;
    public float stars;        // average rating 1-5, 0 when unrated
    public boolean mine;       // made in this app (by anyone who shares our backup)
    // For our own problems, so two devices can tell which copy is newer:
    public String id = "";     // never changes once given
    public long modified;      // when it was last changed, ms since 1970
    public boolean deleted;    // deleted here; kept so the deletion reaches the other devices
    public final List<String> start = new ArrayList<>(2);
    public final List<String> moves = new ArrayList<>(8);
    public final List<String> end = new ArrayList<>(2);
    /** Holds for the feet only (they light red on the home wall). Written with the hand holds, each with an "f" after it. */
    public final List<String> feet = new ArrayList<>(2);
    /** While it is being set: "feet only" is switched on, though no such hold may be in yet. Not saved. */
    transient boolean feetMode;

    /** Whether it has (or, being set, is to have) holds for the feet only: red is theirs then. */
    boolean feetOn() {
        return feetMode || !feet.isEmpty();
    }
    private long key;
    private String rankOf;     // the grade that rank is for
    private int rank;

    /** Stars like "★★★★☆", rounded to the nearest whole star; empty when unrated. */
    public String starText() {
        if (stars <= 0) return "";
        int n = Math.max(1, Math.min(5, Math.round(stars)));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 5; i++) b.append(i < n ? '\u2605' : '\u2606');
        return b.toString();
    }

    /** Index used to sort and filter by grade: 5+ = 0 ... 8C+ = 18. */
    public int gradeRank() {
        // Remembered: sorting a long list by grade asks for it a few million times.
        if (rankOf != grade) {
            rank = Grades.rank(grade);
            rankOf = grade;
        }
        return rank;
    }

    public int holdCount() {
        return start.size() + moves.size() + end.size() + feet.size();
    }

    /**
     * A number that identifies this climb: the same holds in the same roles at the same angle
     * give the same number on every device, whatever order they are listed in. Used for the
     * log of sends and for favourites.
     */
    public long key() {
        long k = key;
        if (k == 0) {
            k = 0x9E3779B97F4A7C15L * (angle + 1);
            k += part(start, 1) + part(moves, 2) + part(end, 3) + part(feet, 4);
            if (k == 0) k = 1;
            key = k;
        }
        return k;
    }

    void holdsChanged() {
        key = 0;
    }

    /** The holds alone, so the same at 25 and at 40 degrees: what a climber's own beta is kept under. */
    public long holdsKey() {
        long k = part(start, 1) + part(moves, 2) + part(end, 3) + part(feet, 4);
        return k == 0 ? 1 : k;
    }

    private static long part(List<String> holds, int role) {
        long sum = 0;
        for (int i = 0, n = holds.size(); i < n; i++) {
            long h = holds.get(i).hashCode() * 31L + role;
            h *= 0xFF51AFD7ED558CCDL;
            h ^= h >>> 33;
            h *= 0xC4CEB9FE1A85EC53L;
            h ^= h >>> 29;
            sum += h;
        }
        return sum;
    }

    /** Same holds in the same roles (any order), whatever the name. */
    public boolean sameHolds(Problem o) {
        return o != null && start.size() == o.start.size() && moves.size() == o.moves.size()
                && end.size() == o.end.size() && feet.size() == o.feet.size() && start.containsAll(o.start)
                && moves.containsAll(o.moves) && end.containsAll(o.end) && feet.containsAll(o.feet);
    }

    static void split(String s, List<String> out) {
        split(s, out, null);
    }

    /** @param feet where the holds marked for the feet ("E5f") go; null to leave them out */
    static void split(String s, List<String> out, List<String> feet) {
        out.clear();
        if (feet != null) feet.clear();
        if (s == null || s.isEmpty()) return;
        int from = 0;
        while (from <= s.length()) {
            int to = s.indexOf(',', from);
            if (to < 0) to = s.length();
            if (to > from) {
                String t = s.substring(from, to).trim();
                boolean foot = t.endsWith("f");
                String h = Board.canonicalToken(foot ? t.substring(0, t.length() - 1) : t);
                List<String> into = foot ? feet : out;
                if (h != null && into != null && !out.contains(h) && (feet == null || !feet.contains(h))) into.add(h);
            }
            from = to + 1;
        }
    }

    /** The hand holds, then the holds for the feet with an "f" after each. */
    private String movesText() {
        StringBuilder b = new StringBuilder(join(moves));
        for (String h : feet) {
            if (b.length() > 0) b.append(',');
            b.append(h).append('f');
        }
        return b.toString();
    }

    /** Every hold of the problem, whatever it is for. */
    public List<String> allHolds() {
        List<String> all = new ArrayList<>(holdCount());
        all.addAll(start);
        all.addAll(moves);
        all.addAll(end);
        all.addAll(feet);
        return all;
    }

    public boolean uses(String token) {
        return start.contains(token) || moves.contains(token) || end.contains(token) || feet.contains(token);
    }

    static String join(List<String> holds) {
        StringBuilder b = new StringBuilder();
        for (String h : holds) {
            if (b.length() > 0) b.append(',');
            b.append(h);
        }
        return b.toString();
    }

    private static int toInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Parse one line of the tab-separated problem file; null if it isn't a problem. */
    static Problem fromTsv(String line) {
        String[] f = line.split("\t", -1);
        if (f.length < 9) return null;
        Problem p = new Problem();
        p.name = f[0];
        p.grade = f[1];
        p.setter = f[2];
        p.repeats = toInt(f[3]);
        p.benchmark = "1".equals(f[4]);
        p.angle = toInt(f[5]);
        split(f[6], p.start);
        split(f[7], p.moves, p.feet);
        split(f[8], p.end);
        p.date = f.length > 9 ? f[9] : "";
        if (f.length > 10 && !f[10].isEmpty()) {
            try {
                p.stars = Float.parseFloat(f[10]);
            } catch (NumberFormatException e) {
                p.stars = 0;
            }
        }
        if (f.length > 11) p.id = f[11].trim();
        if (f.length > 12) {
            try {
                p.modified = Long.parseLong(f[12].trim());
            } catch (NumberFormatException e) {
                p.modified = 0;
            }
        }
        p.deleted = f.length > 13 && "1".equals(f[13]);
        if (p.start.isEmpty() && p.moves.isEmpty() && p.end.isEmpty() && p.feet.isEmpty() && !p.deleted) return null;
        return p;
    }

    String toTsv() {
        return clean(name) + "\t" + clean(grade) + "\t" + clean(setter) + "\t" + repeats + "\t"
                + (benchmark ? 1 : 0) + "\t" + angle + "\t" + join(start) + "\t" + movesText()
                + "\t" + join(end) + "\t" + clean(date) + "\t" + (stars > 0 ? String.valueOf(stars) : "")
                + "\t" + clean(id) + "\t" + modified + "\t" + (deleted ? 1 : 0);
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    /**
     * The text the MoonBoard app sends to the LED box: "l#S<led>,P<led>,E<led>#" with
     * S = start, P = hand hold, E = finish.
     *
     * Home wall: only the holds on the given controller side ('A' or 'B') are included, and
     * the letters are the direction colours (see Board.marker), and a hold for the feet is red.
     * Two holds that share a light (mixed wall): the light shows red for "both", unless the problem
     * has holds for the feet: then red is theirs and the light shows the first of the two. Holds are plain ("E5", in hold
     * set defaultSet) or carry their set ("2016:E5") in a mixed-wall problem.
     * Another board (Board.gym): every hold, plain S / P / E.
     * With no holds the message is "l##", which clears the board.
     */
    String ledMessage(char side, String defaultSet, String flags) {
        StringBuilder holds = new StringBuilder();
        List<List<String>> roles = new ArrayList<>();
        roles.add(start);
        roles.add(moves);
        roles.add(end);
        roles.add(feet);
        boolean mixed = Board.MIXED.equals(defaultSet);
        int rows = Board.rows(defaultSet);
        // Mixed wall, a problem with no holds for the feet: a light whose hold above and hold
        // beside are both used shows red, once. (With foot holds red is theirs.)
        java.util.Set<Integer> both = mixed && feet.isEmpty() && !Board.gym ? sharedLeds(side, defaultSet)
                : java.util.Collections.<Integer>emptySet();
        java.util.Set<Integer> sent = new java.util.HashSet<>();
        final boolean plain = Board.plainColors(mixed, feetOn());
        for (int role = 0; role < 4; role++) {
            for (String h : roles.get(role)) {
                String set = Board.setOf(h, defaultSet);
                if (!Board.gym && Board.side(set) != side) continue;
                String hold = Board.holdOf(h);
                if (Board.row(hold) > rows) continue;
                int led = Board.ledIndex(hold, rows);
                if (!sent.add(led)) continue;          // one LED, one colour
                if (holds.length() > 0) holds.append(',');
                // A problem with holds for the feet is never in green / blue / red (red is
                // the finish there): its hands show the direction colours, its feet red.
                if (both.contains(led)) holds.append('E').append(led);
                else if (role == 3) holds.append('E').append(led);
                else holds.append(Board.marker(set, role, mixed, plain)).append(led);
            }
        }
        if (holds.length() == 0) return "l##";
        return (flags == null ? "" : flags) + "l#" + holds + '#';
    }

    /** LEDs on a side used by both the hold above and the hold beside (mixed wall). */
    java.util.Set<Integer> sharedLeds(char side, String defaultSet) {
        java.util.Map<Integer, String> setAt = new java.util.HashMap<>();
        java.util.Set<Integer> both = new java.util.HashSet<>();
        for (List<String> l : java.util.Arrays.asList(start, moves, end, feet)) {
            for (String h : l) {
                String set = Board.setOf(h, defaultSet);
                if (Board.side(set) != side) continue;
                int led = Board.ledIndex(Board.holdOf(h), Board.ROWS);
                String other = setAt.put(led, set);
                if (other != null && !other.equals(set)) both.add(led);
            }
        }
        return both;
    }

    /** Whether this hold shares its LED with another hold in the problem (it lights red). */
    boolean litRed(String token, String defaultSet) {
        if (!Board.MIXED.equals(defaultSet)) return false;
        char side = Board.side(Board.setOf(token, defaultSet));
        return sharedLeds(side, defaultSet).contains(Board.ledIndex(Board.holdOf(token), Board.ROWS));
    }

    /** True if any hold is on that side. */
    boolean usesSide(char side, String defaultSet) {
        for (List<String> l : java.util.Arrays.asList(start, moves, end, feet)) {
            for (String h : l) if (Board.side(Board.setOf(h, defaultSet)) == side) return true;
        }
        return false;
    }
}
