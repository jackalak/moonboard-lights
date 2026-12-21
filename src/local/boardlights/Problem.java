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
    public boolean mine;       // created on this tablet
    public final List<String> start = new ArrayList<>();
    public final List<String> moves = new ArrayList<>();
    public final List<String> end = new ArrayList<>();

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
        return Grades.rank(grade);
    }

    static void split(String s, List<String> out) {
        out.clear();
        if (s == null) return;
        for (String h : s.split(",")) {
            h = Board.canonicalToken(h);
            if (h != null) out.add(h);
        }
    }

    static String join(List<String> holds) {
        StringBuilder b = new StringBuilder();
        for (String h : holds) {
            if (b.length() > 0) b.append(',');
            b.append(h);
        }
        return b.toString();
    }

    /** Parse one line of the tab-separated problem file. */
    static Problem fromTsv(String line) {
        String[] f = line.split("\t", -1);
        if (f.length < 9) return null;
        Problem p = new Problem();
        p.name = f[0];
        p.grade = f[1];
        p.setter = f[2];
        try { p.repeats = Integer.parseInt(f[3]); } catch (NumberFormatException e) { p.repeats = 0; }
        p.benchmark = "1".equals(f[4]);
        try { p.angle = Integer.parseInt(f[5]); } catch (NumberFormatException e) { p.angle = 0; }
        split(f[6], p.start);
        split(f[7], p.moves);
        split(f[8], p.end);
        p.date = f.length > 9 ? f[9] : "";
        try { p.stars = f.length > 10 && !f[10].isEmpty() ? Float.parseFloat(f[10]) : 0; } catch (NumberFormatException e) { p.stars = 0; }
        if (p.start.isEmpty() && p.moves.isEmpty() && p.end.isEmpty()) return null;
        return p;
    }

    String toTsv() {
        return clean(name) + "\t" + clean(grade) + "\t" + clean(setter) + "\t" + repeats + "\t"
                + (benchmark ? 1 : 0) + "\t" + angle + "\t" + join(start) + "\t" + join(moves)
                + "\t" + join(end) + "\t" + (date == null ? "" : date) + "\t" + (stars > 0 ? String.valueOf(stars) : "");
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    /**
     * The text the MoonBoard app sends to the LED box, which the Pi decodes:
     * "l#S<led>,P<led>,E<led>#" with S = start, P = hand hold, E = finish.
     *
     * Only the holds on the given controller side ('A' or 'B') are included.
     * Holds are plain ("E5", in hold set defaultSet) or carry their set
     * ("2016:E5") in a mixed-wall problem. With no holds on that side the
     * message is "l##", which clears the board.
     */
    String ledMessage(char side, String defaultSet) {
        StringBuilder b = new StringBuilder();
        boolean flagged = false;
        StringBuilder holds = new StringBuilder();
        List<List<String>> roles = new ArrayList<>();
        roles.add(start);
        roles.add(moves);
        roles.add(end);
        for (int role = 0; role < 3; role++) {
            for (String h : roles.get(role)) {
                String set = Board.setOf(h, defaultSet);
                if (Board.side(set) != side) continue;
                if (holds.length() > 0) holds.append(',');
                holds.append(Board.marker(set, role, Board.MIXED.equals(defaultSet))).append(Board.ledIndex(Board.holdOf(h)));
                if (Board.isShifted(set)) flagged = true;
            }
        }
        if (flagged && Board.SHIFT_FLAG != null) b.append(Board.SHIFT_FLAG);
        b.append("l#").append(holds).append('#');
        return b.toString();
    }

    /** True if any hold is on that side. */
    boolean usesSide(char side, String defaultSet) {
        for (List<String> l : java.util.Arrays.asList(start, moves, end)) {
            for (String h : l) if (Board.side(Board.setOf(h, defaultSet)) == side) return true;
        }
        return false;
    }
}
