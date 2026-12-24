package local.boardlights;

import java.util.ArrayList;
import java.util.List;

/**
 * An endless climb somebody set by hand: the holds in the order they are climbed (a hold may
 * come more than once), and how it is played. Kept as one line of text.
 */
final class Route {
    static final int MOST = 400;

    String name = "";
    /** Seconds for each move. */
    int pace = 5;
    /** How many holds are lit at a time. */
    int lit = 4;
    /** At the last hold it carries on from the first. */
    boolean again;
    final List<String> holds = new ArrayList<>();

    Route copy() {
        Route r = new Route();
        r.name = name;
        r.pace = pace;
        r.lit = lit;
        r.again = again;
        r.holds.addAll(holds);
        return r;
    }

    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : (s == null ? "" : s).toCharArray()) b.append(c < ' ' || c == 0x7f ? ' ' : c);
        String t = b.toString().trim();
        return t.length() > 40 ? t.substring(0, 40).trim() : t;
    }

    private static boolean token(String t) {
        if (t.isEmpty() || t.length() > 24) return false;
        for (char c : t.toCharArray()) {
            if (!(c >= 'A' && c <= 'Z') && !(c >= 'a' && c <= 'z') && !(c >= '0' && c <= '9') && c != ':' && c != '_' && c != '-') return false;
        }
        return true;
    }

    String line() {
        StringBuilder b = new StringBuilder(clean(name)).append('\t').append(pace).append('\t').append(lit).append('\t').append(again ? 1 : 0).append('\t');
        for (int i = 0; i < holds.size(); i++) b.append(i == 0 ? "" : ",").append(holds.get(i));
        return b.toString();
    }

    /** @return null for a line that isn't one */
    static Route parse(String line) {
        if (line == null) return null;
        String[] f = line.split("\t", -1);
        if (f.length != 5) return null;
        Route r = new Route();
        r.name = clean(f[0]);
        try {
            r.pace = Math.max(3, Math.min(20, Integer.parseInt(f[1])));
            r.lit = Math.max(3, Math.min(6, Integer.parseInt(f[2])));
        } catch (NumberFormatException e) {
            return null;
        }
        r.again = f[3].equals("1");
        for (String t : f[4].split(",")) {
            if (!token(t)) continue;
            if (r.holds.size() < MOST) r.holds.add(t);
        }
        return r;
    }

    static List<Route> all(String text) {
        List<Route> out = new ArrayList<>();
        for (String l : (text == null ? "" : text).split("\n")) {
            Route r = parse(l);
            if (r != null && !r.name.isEmpty() && !r.holds.isEmpty()) out.add(r);
        }
        return out;
    }

    static String text(List<Route> routes) {
        StringBuilder b = new StringBuilder();
        for (Route r : routes) b.append(b.length() == 0 ? "" : "\n").append(r.line());
        return b.toString();
    }
}
