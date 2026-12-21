package local.boardlights;

/** The 11 x 18 MoonBoard grid (columns A-K, rows 1-18 from the bottom). */
public final class Board {
    public static final int COLS = 11;
    public static final int ROWS = 18;

    /** The four hold setups at home, and the asset file holding each one's problems. */
    public static final String[] SETUPS = {"2016", "2017", "2019", "2024"};
    public static final String[] SETUP_NAMES = {
        "MoonBoard 2016", "Masters 2017", "Masters 2019", "MoonBoard 2024"
    };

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
        if (standardColors && !mixed) return "SPE".charAt(role);
        if (side(set) == 'A') return isAbove(set) ? 'P' : 'S';
        return (isAbove(set) ? "UVW" : "XYZ").charAt(role);
    }

    /** Colours for drawing a hold in the app (the shades show start / hand / finish). */
    public static int color(String set, int role, boolean mixed) {
        if (standardColors && !mixed) return role == 0 ? 0xFF00C846 : role == 1 ? 0xFF2878FF : 0xFFEB2828;
        if (isAbove(set)) return role == 0 ? 0xFF8CC8FF : role == 1 ? 0xFF2878FF : 0xFF0A2A8C;
        return role == 0 ? 0xFFA0F0A0 : role == 1 ? 0xFF00C846 : 0xFF0A6420;
    }

    /** 2016 has holds at only some grid points; the other sets fill the grid. */
    private static final java.util.Set<String> HOLDS_2016 = new java.util.HashSet<>(
            java.util.Arrays.asList("A5,A9,A10,A11,A12,A13,A14,A15,A16,A18,B3,B4,B6,B7,B8,B9,B10,B11,B12,B13,B15,B16,B18,C5,C6,C7,C8,C9,C10,C11,C12,C13,C14,C15,C16,C18,D3,D5,D6,D7,D8,D9,D10,D11,D12,D13,D14,D15,D16,D17,D18,E6,E7,E8,E9,E10,E11,E12,E13,E14,E15,E16,E18,F5,F6,F7,F8,F9,F10,F11,F12,F13,F14,F15,F16,G2,G4,G6,G7,G8,G9,G10,G11,G12,G13,G14,G15,G16,G17,G18,H5,H7,H8,H9,H10,H11,H12,H13,H14,H15,H16,H18,I4,I5,I6,I7,I8,I9,I10,I11,I12,I13,I14,I15,I16,I18,J2,J5,J6,J7,J8,J9,J10,J11,J12,J13,J14,J16,K5,K6,K7,K8,K9,K10,K11,K12,K13,K14,K16,K18".split(",")));

    // Hold sets: which set each grid position's hold belongs to, and which sets are on the wall.
    private static final java.util.Map<String, java.util.Map<String, String>> SET_OF_HOLD = new java.util.HashMap<>();
    private static final java.util.Map<String, java.util.List<String>> SET_NAMES_BY_SETUP = new java.util.HashMap<>();
    private static final java.util.Map<String, java.util.Set<String>> OFF = new java.util.concurrent.ConcurrentHashMap<>();
    private static android.content.SharedPreferences setPrefs;

    /** Sets off by default: our 2024 has only the blue sets, our 2017 has no wooden holds. */
    private static String defaultOff(String setup) {
        if ("2024".equals(setup)) return "Wooden Holds|Wooden Holds B|Wooden Holds C";
        if ("2017".equals(setup)) return "Wooden Holds";
        return "";
    }

    public static synchronized void loadHoldSets(android.content.Context ctx, android.content.SharedPreferences prefs) {
        setPrefs = prefs;
        for (String setup : SETUPS) {
            java.util.Map<String, String> m = new java.util.HashMap<>();
            java.util.List<String> names = new java.util.ArrayList<>();
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    ctx.getAssets().open("holdsets_" + setup + ".txt"), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t");
                    if (f.length < 3) continue;
                    m.put(f[0], f[2]);
                    if (!names.contains(f[2])) names.add(f[2]);
                }
            } catch (java.io.IOException e) {
                continue;
            }
            SET_OF_HOLD.put(setup, m);
            SET_NAMES_BY_SETUP.put(setup, names);
            String off = prefs.getString("setsOff_" + setup, defaultOff(setup));
            OFF.put(setup, new java.util.HashSet<>(off.isEmpty()
                    ? java.util.Collections.<String>emptyList() : java.util.Arrays.asList(off.split("\\|"))));
        }
    }

    /** Whether a set that's off by default (holds we don't have yet) has been turned on. */
    public static boolean usesExtraSets(String setup) {
        String d = defaultOff(setup);
        if (d.isEmpty()) return false;
        for (String name : d.split("\\|")) if (isSetOn(setup, name)) return true;
        return false;
    }

    public static java.util.List<String> holdSetNames(String setup) {
        java.util.List<String> n = SET_NAMES_BY_SETUP.get(setup);
        return n == null ? java.util.Collections.<String>emptyList() : n;
    }

    public static boolean isSetOn(String setup, String setName) {
        java.util.Set<String> off = OFF.get(setup);
        return off == null || !off.contains(setName);
    }

    public static void setSetsOff(String setup, java.util.Set<String> off) {
        OFF.put(setup, new java.util.HashSet<>(off));
        StringBuilder b = new StringBuilder();
        for (String s : off) b.append(b.length() == 0 ? "" : "|").append(s);
        if (setPrefs != null) setPrefs.edit().putString("setsOff_" + setup, b.toString()).apply();
    }

    /** Whether the wall has a hold here: the position has one, and its hold set is on the wall. */
    public static boolean hasHold(String set, String hold) {
        java.util.Map<String, String> m = SET_OF_HOLD.get(set);
        if (m == null) return !"2016".equals(set) || HOLDS_2016.contains(hold);
        String name = m.get(hold);
        return name != null && isSetOn(set, name);
    }

    /** Whether every hold of a problem is on the wall. */
    public static boolean canClimb(Problem p, String defaultSet) {
        for (java.util.List<String> l : java.util.Arrays.asList(p.start, p.moves, p.end)) {
            for (String t : l) {
                if (!hasHold(setOf(t, defaultSet), holdOf(t))) return false;
            }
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
     * LED number for a hold, matching the Pi's decoder: the strip runs up
     * column A, down column B, up column C, and so on.
     */
    public static int ledIndex(String h) {
        int c = col(h);
        int r = row(h);
        if (c % 2 == 0) return c * ROWS + (r - 1);
        return c * ROWS + (ROWS - r);
    }
}
