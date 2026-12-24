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
    /** The MoonBoard hold setups on the home wall, in the order they are offered (see setLayout). */
    public static volatile String[] HOME_SETUPS = {"2016", "2017", "2019", "2024"};

    /** True when climbing on some other MoonBoard, not the home wall. */
    public static volatile boolean gym;

    public static boolean isSetup(String key) {
        return java.util.Arrays.asList(SETUPS).contains(key);
    }

    public static String setupName(String key) {
        for (int i = 0; i < SETUPS.length; i++) if (SETUPS[i].equals(key)) return SETUP_NAMES[i];
        return MIXED.equals(key) ? "Mixed wall" : isOwn(key) ? "Own holds" : key;
    }

    /** Rows of holds on a board type: 12 on the Minis, 18 on the others and on the mixed wall. */
    public static int rows(String setup) {
        return setup != null && setup.startsWith("mini") ? 12 : ROWS;
    }

    /** A short name for a layer of the wall: "2016", or "own holds". */
    public static String shortName(String set) {
        return isOwn(set) ? "own holds" : set;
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
    // One or two boards side by side, each with its own LED box. A board has a MoonBoard hold
    // set on the grid, its holds above the lights, and may have a second layer of holds half a
    // hole down and to the left or right of each light: another MoonBoard set, or holds of
    // your own. A hold and the hold with the same number in the other layer share one LED.
    //
    // Ours, and the layout the app starts with: left board, controller "MoonBoard A", 2024 on
    // the grid and 2016 down-left; right board, controller "Moonboard B" (the Pi), 2017 on the
    // grid and 2019 down-right.

    /** The mixed-wall pseudo setup: problems whose holds carry their set ("2016:E5"). */
    public static final String MIXED = "mixed";
    /** Every layer of the wall: for each board the set on the grid, then the one beside the lights. */
    public static volatile String[] WALL_SETS = {"2024", "2016", "2017", "2019"};

    /** A layer of holds of your own beside the lights of board A or B: no MoonBoard set, a jug wherever you say. */
    public static final String OWN_A = "ownA", OWN_B = "ownB";

    public static boolean isOwn(String set) {
        return OWN_A.equals(set) || OWN_B.equals(set);
    }

    /** One layer of holds on the wall. */
    public static final class Layer {
        public final String set;
        /** 'A' = the left board, 'B' = the right one. */
        public final char side;
        /** 0 = above its light; -1 / +1 = half a hole down and to the left / right of it. */
        public final int dx;

        public Layer(String set, char side, int dx) {
            this.set = set;
            this.side = side;
            this.dx = dx;
        }
    }

    public static final String DEFAULT_LAYOUT = "2024@A0;2016@A-;2017@B0;2019@B+";
    private static volatile Layer[] layers = parseLayout(DEFAULT_LAYOUT);
    private static volatile String layoutText = DEFAULT_LAYOUT;
    private static volatile java.util.Map<String, Layer> layerOf = index(layers);
    /** Home wall: whether there is a jug of our own wherever the grid has no MoonBoard hold (as on ours). */
    public static volatile boolean gridJugs = true;
    /** Whether each board's LED box is a Raspberry Pi running moonboard-pi (it shows shades of blue and green). */
    private static volatile boolean piA = false, piB = true;

    private static java.util.Map<String, Layer> index(Layer[] l) {
        java.util.Map<String, Layer> m = new java.util.HashMap<>();
        for (Layer x : l) m.put(x.set, x);
        return m;
    }

    /**
     * A layout as text, e.g. "2024@A0;2016@A-;2017@B0;2019@B+" (set @ board, then 0 on the grid,
     * - beside the light to the left, + to the right). Null if it isn't one: board A needs a
     * set on its grid, so does board B if it has anything, a board has one layer beside its
     * lights at most, no set is there twice, and only the full-size boards can share a wall.
     */
    public static Layer[] parseLayout(String text) {
        if (text == null) return null;
        java.util.List<Layer> out = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int[][] count = new int[2][2];         // [board][on the grid, beside]
        for (String part : text.split(";")) {
            int at = part.indexOf('@');
            if (at <= 0 || part.length() != at + 3) return null;
            String set = part.substring(0, at);
            char side = part.charAt(at + 1), d = part.charAt(at + 2);
            if ((side != 'A' && side != 'B') || "0-+".indexOf(d) < 0 || !seen.add(set)) return null;
            boolean own = isOwn(set);
            if (own ? (d == '0' || !set.equals(side == 'A' ? OWN_A : OWN_B)) : (!isSetup(set) || rows(set) != ROWS)) return null;
            count[side - 'A'][d == '0' ? 0 : 1]++;
            out.add(new Layer(set, side, d == '0' ? 0 : d == '-' ? -1 : 1));
        }
        if (count[0][0] != 1 || count[0][1] > 1 || count[1][0] > 1 || count[1][1] > 1 || (count[1][1] == 1 && count[1][0] == 0)) return null;
        // Board A first, and on each board the set on the grid first.
        java.util.Collections.sort(out, (x, y) -> x.side != y.side ? x.side - y.side : Math.abs(x.dx) - Math.abs(y.dx));
        return out.toArray(new Layer[0]);
    }

    /** Sets the wall's layout; false (and nothing changed) if the text isn't one. */
    public static synchronized boolean setLayout(String text, boolean boxA, boolean boxB) {
        Layer[] l = parseLayout(text);
        if (l == null) return false;
        String[] all = new String[l.length];
        java.util.List<String> boards = new java.util.ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.length; i++) {
            all[i] = l[i].set;
            if (!isOwn(l[i].set)) boards.add(l[i].set);
            b.append(i == 0 ? "" : ";").append(l[i].set).append('@').append(l[i].side).append(l[i].dx == 0 ? '0' : l[i].dx < 0 ? '-' : '+');
        }
        java.util.Collections.sort(boards);
        layers = l;
        layerOf = index(l);
        layoutText = b.toString();
        WALL_SETS = all;
        HOME_SETUPS = boards.toArray(new String[0]);
        piA = boxA;
        piB = boxB;
        return true;
    }

    public static String layout() {
        return layoutText;
    }

    /** The wall the app was made for: its mixed-wall AI setter only knows this one. */
    public static boolean isDefaultLayout() {
        return DEFAULT_LAYOUT.equals(layoutText);
    }

    public static Layer[] layers() {
        return layers;
    }

    /** Whether the wall has a board on that side. */
    public static boolean hasSide(char side) {
        for (Layer l : layers) if (l.side == side) return true;
        return false;
    }

    /** The layer of a board that sits on the grid (dx 0) or beside the lights (dx anything else); null if none. */
    public static String layerSet(char side, boolean beside) {
        for (Layer l : layers) if (l.side == side && (l.dx != 0) == beside) return l.set;
        return null;
    }

    /** "A: 2024 + 2016", for a board's title. */
    public static String sideTitle(char side) {
        String on = layerSet(side, false), by = layerSet(side, true);
        return side + ": " + (on == null ? "" : on) + (by == null ? "" : " + " + shortName(by));
    }

    /** Whether a board's LED box is a Raspberry Pi with moonboard-pi (true) or MoonBoard's own box. */
    public static boolean sidePi(char side) {
        return side == 'A' ? piA : piB;
    }

    /** Whether a wall with more than one layer of holds is there to climb on as a whole. */
    public static boolean hasMixed() {
        return layers.length > 1;
    }

    /** Controller side for a hold set: 'A' (left) or 'B' (right). A set that isn't on the wall: as on ours. */
    public static char side(String set) {
        Layer l = layerOf.get(set);
        if (l != null) return l.side;
        return "2016".equals(set) || "2024".equals(set) || OWN_A.equals(set) ? 'A' : 'B';
    }

    /** The set sitting half a hole off the LED grid on its side. */
    public static boolean isShifted(String set) {
        Layer l = layerOf.get(set);
        if (l != null) return l.dx != 0;
        return "2016".equals(set) || "2019".equals(set) || isOwn(set);
    }

    /** Sideways offset, in holes, of a set on the wall drawing. */
    public static float shiftX(String set) {
        Layer l = layerOf.get(set);
        if (l != null) return 0.5f * l.dx;
        if ("2016".equals(set)) return -0.5f;
        if ("2019".equals(set)) return 0.5f;
        return 0f;
    }

    /** Holes between the two boards: none (they touch), or one where both have holds leaning into the join. */
    public static float gap() {
        boolean a = false, b = false;
        for (Layer l : layers) {
            a |= l.side == 'A' && l.dx > 0;
            b |= l.side == 'B' && l.dx < 0;
        }
        return a && b ? 1f : 0f;
    }

    /** Where a hold is on the wall, in holes: column A of board A is x = 0, row 1 is y = 1. */
    public static float wallX(String set, int col) {
        return (side(set) == 'B' ? COLS + gap() : 0) + col + shiftX(set);
    }

    public static float wallY(String set, int row) {
        return row - (isShifted(set) ? 0.5f : 0f);
    }

    // Where the holds of your own are (an OWN layer), per board.
    private static final java.util.Map<String, java.util.Set<String>> OWN = new java.util.concurrent.ConcurrentHashMap<>();

    public static java.util.Set<String> own(String set) {
        java.util.Set<String> o = OWN.get(set);
        return o == null ? java.util.Collections.<String>emptySet() : o;
    }

    public static void setOwn(String set, java.util.Set<String> holds) {
        OWN.put(set, new java.util.HashSet<>(holds));
        StringBuilder b = new StringBuilder();
        for (String h : holds) b.append(b.length() == 0 ? "" : "|").append(h);
        if (setPrefs != null) setPrefs.edit().putString("own_" + set, b.toString()).apply();
    }

    /** Reads the wall's layout and where the holds of your own are; our wall if nothing was set. */
    public static void loadLayout(android.content.SharedPreferences prefs) {
        if (!setLayout(prefs.getString("wallLayout", DEFAULT_LAYOUT), prefs.getBoolean("wallPiA", false), prefs.getBoolean("wallPiB", true))) {
            setLayout(DEFAULT_LAYOUT, false, true);
        }
        gridJugs = prefs.getBoolean("wallGridJugs", true);
        for (String set : new String[]{OWN_A, OWN_B}) {
            java.util.Set<String> got = new java.util.HashSet<>();
            for (String h : prefs.getString("own_" + set, "").split("\\|")) {
                String c = canonical(h);
                if (c != null) got.add(c);
            }
            OWN.put(set, got);
        }
    }

    /** Flag sent before a problem using shifted holds; none (plain like the official app). */
    static final String SHIFT_FLAG = null;

    /**
     * Green start, blue hand, red finish (as MoonBoard's own app lights a problem) instead of
     * the direction colours. The choice in the menu; until it is made, on where no set of the
     * wall is beside its lights.
     */
    public static volatile boolean standardColors = false;

    /** Whether the wall has holds beside its lights (a staggered wall, like ours). */
    public static boolean staggered() {
        for (Layer l : layers) if (l.dx != 0) return true;
        return false;
    }

    /**
     * Green / blue / red: always on another board; by choice on a single home board and on a
     * wall whose holds are all above their lights.
     */
    public static boolean plainColors(boolean mixed) {
        return gym || (standardColors && (!mixed || !staggered()));
    }

    /**
     * The same for one problem. One with holds for the feet only takes the direction colours
     * whatever the choice: red is the finish in green / blue / red, and the feet need it.
     */
    public static boolean plainColors(boolean mixed, boolean feet) {
        return !feet && plainColors(mixed);
    }

    /** The main grid set on each board (2024, 2017): its holds are above the LED. */
    public static boolean isAbove(String set) {
        return gym || !isShifted(set);      // on another board every hold is above its light
    }

    /**
     * Marker letter for a hold (role 0 start, 1 hand, 2 finish).
     * Direction colours: blue = the hold above the LED, green = the hold beside it
     * (left on A, right on B). Moonboard A's own box knows only S green, P blue,
     * E red, so there it's flat blue (P) or green (S). The Pi on B shows shades:
     * U/V/W light/full/dark blue, X/Y/Z light/full/dark green.
     */
    public static char marker(String set, int role, boolean mixed, boolean plain) {
        if (plain) return "SPE".charAt(role);
        if (gym || !sidePi(side(set))) return isAbove(set) ? 'P' : 'S';
        return (isAbove(set) ? "UVW" : "XYZ").charAt(role);
    }

    /**
     * Whether a hold of this set can be marked "for the feet only" and light red: only a hold
     * above its light. (A problem with such holds is lit in the direction colours.)
     */
    public static boolean footOk(String set, boolean mixed) {
        return isAbove(set);
    }

    public static final int FOOT_RED = 0xFFEB2828;

    /** Colours for drawing a hold in the app (the shades show start / hand / finish; role 3 = for the feet). */
    public static int color(String set, int role, boolean mixed, boolean plain) {
        if (role == 3) return plain ? 0xFF2878FF : FOOT_RED;
        if (plain) return role == 0 ? 0xFF00C846 : role == 1 ? 0xFF2878FF : 0xFFEB2828;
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
    /** The board's own artwork (the circle, the logo, the words) under a board that is drawn from hold pictures. */
    public static String artName(String setup) {
        return rows(setup) == 12 ? "art_mini.jpg" : "art_full.jpg";
    }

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
        if (isOwn(set)) return own(set).contains(hold);
        java.util.Map<String, String> m = SET_OF_HOLD.get(set);
        return m == null || m.containsKey(hold);
    }

    /**
     * Whether the wall has a hold here: the position has one, its hold set is on the wall, and
     * the hold isn't marked as missing.
     */
    public static boolean hasHold(String set, String hold) {
        if (isOwn(set)) return false;       // holds of your own are jugs (jugSpot), not MoonBoard holds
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

    /**
     * "Our own jugs fill the empty spots": switched on in the editor, for the AI setter or for an
     * endless route. Then the board shows them and a problem can use them.
     */
    public static volatile boolean jugs;

    /** The colour of a jug of our own on the app's board. */
    public static final int JUG_COLOR = 0xFFFFB300;

    /** How many spots of a board type could have a jug of our own. */
    public static int emptySpots(String set) {
        int n = 0;
        for (int c = 0; c < COLS; c++) {
            for (int r = 1, rows = rows(set); r <= rows; r++) if (emptySpot(set, name(c, r))) n++;
        }
        return n;
    }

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
        if (isOwn(set)) return !gym && layerOf.containsKey(set) && own(set).contains(hold);
        if ((!gym && (!isAbove(set) || !gridJugs)) || row(hold) > rows(set)) return false;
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
        // Any board type: a problem keeps its holds when the wall's layout is changed and changed back.
        if (!isSetup(set) && !isOwn(set)) return null;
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
