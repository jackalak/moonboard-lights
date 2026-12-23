package local.boardlights;

/**
 * The MoonBoard grid (columns A-K, rows 1-18 from the bottom; 1-12 on a Mini), the board types
 * the app knows, and which hold sets are on the wall.
 *
 * Two places to climb: the home wall (two boards side by side, each with a second hold set half
 * a hole off the LED grid, so the colours say which hold is meant) and any other MoonBoard
 * ("gym": one board, one LED box, the normal green / blue / red).
 */
public final class Board {
    public static final int COLS = 11;
    /** Rows on a full board; a Mini has 12 (see rows()). */
    public static final int ROWS = 18;

    /** Every board type, by the key used in file names, and its name. */
    public static final String[] SETUPS = {"2016", "2017", "2019", "2024", "mini2020", "mini2025", "2010"};
    public static final String[] SETUP_NAMES = {
        "MoonBoard 2016", "MoonBoard Masters 2017", "MoonBoard Masters 2019", "MoonBoard 2024",
        "Mini MoonBoard 2020", "Mini MoonBoard 2025", "MoonBoard 2010"
    };
    /** The four hold setups on the home wall. */
    public static final String[] HOME_SETUPS = {"2016", "2017", "2019", "2024"};

    /** True when climbing on some other MoonBoard, not the home wall. */
    public static volatile boolean gym;

    public static boolean isSetup(String key) {
        return java.util.Arrays.asList(SETUPS).contains(key);
    }

    public static String setupName(String key) {
        for (int i = 0; i < SETUPS.length; i++) if (SETUPS[i].equals(key)) return SETUP_NAMES[i];
        return MIXED.equals(key) ? "Mixed wall" : key;
    }

    /** Rows of holds on a board type: 12 on the Minis, 18 on the others and on the mixed wall. */
    public static int rows(String setup) {
        return setup != null && setup.startsWith("mini") ? 12 : ROWS;
    }

    /** One shared String per hold, so 100,000 problems don't each keep their own copies. */
    private static final String[] NAMES = new String[COLS * (ROWS + 1)];
    static {
        for (int c = 0; c < COLS; c++) {
            for (int r = 1; r <= ROWS; r++) {
                NAMES[c * (ROWS + 1) + r] = String.valueOf((char) ('A' + c)) + r;
            }
        }
    }

    private Board() {}

    // ------------------------------------------------------------------ the home wall
    //
    // Left board, controller "MoonBoard A": 2024 holds on the grid, 2016 holds
    // half a hole down and left. Right board, controller "Moonboard B" (the Pi):
    // 2017 holds on the grid, 2019 holds half a hole down and right. A hold and
    // the hold with the same number in the other set share one LED.

    /** The mixed-wall pseudo setup: problems whose holds carry their set ("2016:E5"). */
    public static final String MIXED = "mixed";
    public static final String[] WALL_SETS = {"2024", "2016", "2017", "2019"};

    /** Controller side for a hold set: 'A' (left) or 'B' (right). */
    public static char side(String set) {
        return "2016".equals(set) || "2024".equals(set) ? 'A' : 'B';
    }

    /** The set sitting half a hole off the LED grid on its side. */
    public static boolean isShifted(String set) {
        return "2016".equals(set) || "2019".equals(set);
    }

    /** Sideways offset, in holes, of a set on the wall drawing. */
    public static float shiftX(String set) {
        if ("2016".equals(set)) return -0.5f;
        if ("2019".equals(set)) return 0.5f;
        return 0f;
    }

    /** Flag sent before a problem using shifted holds; none (plain like the official app). */
    static final String SHIFT_FLAG = null;

    /** Single board only: green start, blue hand, red finish instead of the direction colours. */
    public static volatile boolean standardColors = false;

    /** Green / blue / red: always on another board, and by choice on a single home board. */
    public static boolean plainColors(boolean mixed) {
        return gym || (standardColors && !mixed);
    }

    /** The main grid set on each board (2024, 2017): its holds are above the LED. */
    public static boolean isAbove(String set) {
        return !isShifted(set);
    }

    /**
     * Marker letter for a hold (role 0 start, 1 hand, 2 finish).
     * Direction colours: blue = the hold above the LED, green = the hold beside it
     * (left on A, right on B). Moonboard A's own box knows only S green, P blue,
     * E red, so there it's flat blue (P) or green (S). The Pi on B shows shades:
     * U/V/W light/full/dark blue, X/Y/Z light/full/dark green.
     */
    public static char marker(String set, int role, boolean mixed) {
        if (plainColors(mixed)) return "SPE".charAt(role);
        if (side(set) == 'A') return isAbove(set) ? 'P' : 'S';
        return (isAbove(set) ? "UVW" : "XYZ").charAt(role);
    }

    /**
     * Whether a hold of this set can be marked "for the feet" and light red: only with the
     * direction colours (red is the finish otherwise), and only a hold above its light.
     */
    public static boolean footOk(String set, boolean mixed) {
        return !plainColors(mixed) && isAbove(set);
    }

    public static final int FOOT_RED = 0xFFEB2828;

    /** Colours for drawing a hold in the app (the shades show start / hand / finish; role 3 = for the feet). */
    public static int color(String set, int role, boolean mixed) {
        if (role == 3) return plainColors(mixed) ? 0xFF2878FF : FOOT_RED;
        if (plainColors(mixed)) return role == 0 ? 0xFF00C846 : role == 1 ? 0xFF2878FF : 0xFFEB2828;
        if (isAbove(set)) return role == 0 ? 0xFF8CC8FF : role == 1 ? 0xFF2878FF : 0xFF0A2A8C;
        return role == 0 ? 0xFFA0F0A0 : role == 1 ? 0xFF00C846 : 0xFF0A6420;
    }

    // Hold sets: which set each grid position's hold belongs to, and which sets are on the wall.
    // The home wall and other boards keep separate lists of what's on the wall.
    private static final java.util.Map<String, java.util.Map<String, String>> SET_OF_HOLD = new java.util.HashMap<>();
    private static final java.util.Map<String, java.util.List<String>> SET_NAMES_BY_SETUP = new java.util.HashMap<>();
    private static final java.util.Map<String, java.util.Map<String, Integer>> SET_IDS = new java.util.HashMap<>();
    private static final java.util.Map<String, java.util.Set<String>> OFF = new java.util.concurrent.ConcurrentHashMap<>();
    private static android.content.SharedPreferences setPrefs;

    /** Home sets off by default: our 2024 has only the blue sets, our 2017 has no wooden holds. */
    private static String defaultOff(boolean gymPlace, String setup) {
        if (gymPlace) return "";
        if ("2024".equals(setup)) return "Wooden Holds|Wooden Holds B|Wooden Holds C";
        if ("2017".equals(setup)) return "Wooden Holds";
        return "";
    }

    private static String offKey(boolean gymPlace, String setup) {
        return (gymPlace ? "gymSetsOff_" : "setsOff_") + setup;
    }

    public static synchronized void loadHoldSets(android.content.Context ctx, android.content.SharedPreferences prefs) {
        setPrefs = prefs;
        for (String setup : SETUPS) {
            java.util.Map<String, String> m = new java.util.HashMap<>();
            java.util.Map<String, Integer> ids = new java.util.LinkedHashMap<>();
            java.util.List<String> names = new java.util.ArrayList<>();
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    ctx.getAssets().open("holdsets_" + setup + ".txt"), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t");
                    if (f.length < 3) continue;
                    String hold = canonical(f[0]);
                    if (hold == null) continue;
                    m.put(hold, f[2]);
                    if (!names.contains(f[2])) {
                        names.add(f[2]);
                        try {
                            ids.put(f[2], Integer.parseInt(f[1]));
                        } catch (NumberFormatException ignored) {
                            // no picture for this set
                        }
                    }
                }
            } catch (java.io.IOException e) {
                continue;
            }
            java.util.Collections.sort(names);
            SET_OF_HOLD.put(setup, m);
            SET_NAMES_BY_SETUP.put(setup, names);
            SET_IDS.put(setup, ids);
            for (boolean g : new boolean[]{false, true}) {
                String off = prefs.getString(offKey(g, setup), defaultOff(g, setup));
                OFF.put(offKey(g, setup), new java.util.HashSet<>(off.isEmpty()
                        ? java.util.Collections.<String>emptyList() : java.util.Arrays.asList(off.split("\\|"))));
            }
        }
    }

    public static java.util.List<String> holdSetNames(String setup) {
        java.util.List<String> n = SET_NAMES_BY_SETUP.get(setup);
        return n == null ? java.util.Collections.<String>emptyList() : n;
    }

    public static boolean isSetOn(String setup, String setName) {
        java.util.Set<String> off = OFF.get(offKey(gym, setup));
        return off == null || !off.contains(setName);
    }

    public static void setSetsOff(String setup, java.util.Set<String> off) {
        OFF.put(offKey(gym, setup), new java.util.HashSet<>(off));
        StringBuilder b = new StringBuilder();
        for (String s : off) b.append(b.length() == 0 ? "" : "|").append(s);
        if (setPrefs != null) setPrefs.edit().putString(offKey(gym, setup), b.toString()).apply();
    }

    /** The hold sets of a board that are not on the wall. */
    private static java.util.Set<String> offSets(String setup) {
        java.util.Set<String> off = new java.util.HashSet<>();
        for (String n : holdSetNames(setup)) if (!isSetOn(setup, n)) off.add(n);
        return off;
    }

    /**
     * The photo of this board (assets/bg_*.jpg), if there is one showing exactly the hold sets
     * that are on the wall; otherwise null, and the board is drawn from the hold-set pictures.
     */
    public static String photoName(String setup) {
        java.util.Set<String> off = offSets(setup);
        if ("2016".equals(setup) || "2019".equals(setup)) return off.isEmpty() ? "bg_" + setup + ".jpg" : null;
        if ("2017".equals(setup)) {
            return off.equals(java.util.Collections.singleton("Wooden Holds")) ? "bg_2017.jpg" : null;
        }
        if ("2024".equals(setup)) {
            if (off.isEmpty()) return "bg_2024_all.jpg";
            return off.equals(new java.util.HashSet<>(java.util.Arrays.asList(
                    "Wooden Holds", "Wooden Holds B", "Wooden Holds C"))) ? "bg_2024.jpg" : null;
        }
        return null;
    }

    /** The holds of an offset set cut out of its photo (mixed wall), if all its hold sets are on the wall. */
    public static String cutoutName(String setup) {
        if (!"2016".equals(setup) && !"2019".equals(setup)) return null;
        return offSets(setup).isEmpty() ? "cut_" + setup + ".png" : null;
    }

    /** Picture numbers of the hold sets on the wall, e.g. "2,3" (the pictures are holds_<setup>_<n>.webp). */
    public static String onSetIds(String setup) {
        java.util.Map<String, Integer> ids = SET_IDS.get(setup);
        if (ids == null) return "";
        java.util.List<Integer> on = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, Integer> e : ids.entrySet()) if (isSetOn(setup, e.getKey())) on.add(e.getValue());
        java.util.Collections.sort(on);
        StringBuilder b = new StringBuilder();
        for (int i : on) b.append(b.length() == 0 ? "" : ",").append(i);
        return b.toString();
    }

    /** Whether the board type has a hold at this position at all (any hold set). */
    public static boolean hasPosition(String set, String hold) {
        java.util.Map<String, String> m = SET_OF_HOLD.get(set);
        return m == null || m.containsKey(hold);
    }

    /**
     * Whether the wall has a hold here: the position has one, its hold set is on the wall, and
     * the hold isn't marked as missing.
     */
    public static boolean hasHold(String set, String hold) {
        java.util.Map<String, String> m = SET_OF_HOLD.get(set);
        if (m == null) return true;
        String name = m.get(hold);
        return name != null && isSetOn(set, name) && !isMissing(set, hold);
    }

    // Holds that are lost or broken, per place and board: problems that need one are hidden and
    // the AI leaves it out, until it is back.
    private static final java.util.Map<String, java.util.Set<String>> MISSING = new java.util.concurrent.ConcurrentHashMap<>();

    private static String missingKey(boolean gymPlace, String setup) {
        return (gymPlace ? "gymMissing_" : "missing_") + setup;
    }

    public static void loadMissing(android.content.SharedPreferences prefs) {
        for (String setup : SETUPS) {
            for (boolean g : new boolean[]{false, true}) {
                java.util.Set<String> got = new java.util.HashSet<>();
                for (String h : prefs.getString(missingKey(g, setup), "").split("\\|")) {
                    String c = canonical(h);
                    if (c != null) got.add(c);
                }
                MISSING.put(missingKey(g, setup), got);
            }
        }
        indexMissing();
    }

    // The same sets by place and board, without building a name each time: this is asked for
    // every hold of every problem when the list is filtered.
    private static final java.util.Map<String, java.util.Set<String>> MISSING_HOME = new java.util.concurrent.ConcurrentHashMap<>(),
            MISSING_GYM = new java.util.concurrent.ConcurrentHashMap<>();

    private static void indexMissing() {
        for (String setup : SETUPS) {
            for (boolean g : new boolean[]{false, true}) {
                java.util.Set<String> m = MISSING.get(missingKey(g, setup));
                (g ? MISSING_GYM : MISSING_HOME).put(setup, m == null ? java.util.Collections.<String>emptySet() : m);
            }
        }
    }

    public static java.util.Set<String> missing(String setup) {
        java.util.Set<String> m = (gym ? MISSING_GYM : MISSING_HOME).get(setup);
        return m == null ? java.util.Collections.<String>emptySet() : m;
    }

    public static boolean isMissing(String set, String hold) {
        java.util.Set<String> m = (gym ? MISSING_GYM : MISSING_HOME).get(set);
        return m != null && !m.isEmpty() && m.contains(hold);
    }

    public static void setMissing(String setup, java.util.Set<String> holds) {
        MISSING.put(missingKey(gym, setup), new java.util.HashSet<>(holds));
        indexMissing();
        StringBuilder b = new StringBuilder();
        for (String s : holds) b.append(b.length() == 0 ? "" : "|").append(s);
        if (setPrefs != null) setPrefs.edit().putString(missingKey(gym, setup), b.toString()).apply();
    }

    /** "Our own jugs fill the empty spots": chosen for the AI setter, and then the editor takes them too. */
    public static volatile boolean jugs;

    /**
     * A spot on the board with no MoonBoard hold, where we have a jug of our own: a position
     * above a light (on the home wall the offset sets have no spots of their own) that has no
     * hold on the wall and isn't a hold marked as missing.
     */
    public static boolean jugSpot(String set, String hold) {
        return jugs && emptySpot(set, hold);
    }

    /** A spot where a jug of our own can be, whether or not they are in use. */
    public static boolean emptySpot(String set, String hold) {
        if ((!gym && !isAbove(set)) || row(hold) > rows(set)) return false;
        return SET_OF_HOLD.get(set) != null && !hasHold(set, hold) && !isMissing(set, hold);
    }

    /** Whether every hold of a problem is on the wall. */
    public static boolean canClimb(Problem p, String defaultSet) {
        return allOn(p.start, defaultSet) && allOn(p.moves, defaultSet) && allOn(p.end, defaultSet) && allOn(p.feet, defaultSet);
    }

    private static boolean allOn(java.util.List<String> l, String defaultSet) {
        for (int i = 0, n = l.size(); i < n; i++) {
            String t = l.get(i);
            String set = setOf(t, defaultSet), hold = holdOf(t);
            if (!hasHold(set, hold) && !jugSpot(set, hold)) return false;
        }
        return true;
    }

    public static String setOf(String token, String defaultSet) {
        int i = token.indexOf(':');
        return i < 0 ? defaultSet : token.substring(0, i);
    }

    public static String holdOf(String token) {
        int i = token.indexOf(':');
        return i < 0 ? token : token.substring(i + 1);
    }

    private static final java.util.Map<String, String> TOKENS = new java.util.concurrent.ConcurrentHashMap<>();

    /** A plain hold ("E5") or a hold with its set ("2016:E5"), shared; null if invalid. */
    public static String canonicalToken(String t) {
        if (t == null) return null;
        t = t.trim();
        int i = t.indexOf(':');
        if (i < 0) return canonical(t);
        String set = t.substring(0, i);
        if (!java.util.Arrays.asList(WALL_SETS).contains(set)) return null;
        String h = canonical(t.substring(i + 1));
        if (h == null) return null;
        String key = set + ":" + h;
        String old = TOKENS.putIfAbsent(key, key);
        return old != null ? old : key;
    }

    /** The shared name for a hold such as "e2" or " E2 ", or null if it isn't on the board. */
    public static String canonical(String h) {
        if (h == null) return null;
        h = h.trim();
        if (h.length() < 2 || h.length() > 3) return null;
        char c = Character.toUpperCase(h.charAt(0));
        if (c < 'A' || c >= 'A' + COLS) return null;
        int r;
        try {
            r = Integer.parseInt(h.substring(1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (r < 1 || r > ROWS) return null;
        return NAMES[(c - 'A') * (ROWS + 1) + r];
    }

    public static boolean isValidHold(String h) {
        return canonical(h) != null;
    }

    public static int col(String h) {
        return h.charAt(0) - 'A';
    }

    public static int row(String h) {
        return Integer.parseInt(h.substring(1));
    }

    public static String name(int col, int row) {
        return NAMES[col * (ROWS + 1) + row];
    }

    /**
     * LED number for a hold on a board with this many rows: the strip runs up
     * column A, down column B, up column C, and so on.
     */
    public static int ledIndex(String h, int rows) {
        return ledIndex(col(h), row(h), rows);
    }

    public static int ledIndex(int c, int r, int rows) {
        if (c % 2 == 0) return c * rows + (r - 1);
        return c * rows + (rows - r);
    }
}
