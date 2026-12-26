package local.boardlights;

/**
 * The kickboard under a MoonBoard: holds for the feet, with no lights. From MoonBoard's
 * template guides. A full board's kicker is 37 cm high with two rows of five T-nuts, 40 cm
 * apart (under columns B, D, F, H and J), 30 cm and 10 cm above the floor. A Mini's is a
 * 15 cm strip with one row of ten, about 25 cm apart.
 */
final class Kicker {
    private Kicker() {
    }

    /**
     * The foot holds as {column, row} in holes, counted like the board's own (column 0 = A;
     * row 1 is the bottom row of the board, so the kicker's rows are below 1). The upper row
     * comes first. The kicker stands upright under the leaning board; this is how far down
     * the wall's own face they would be, which is near enough for reach.
     */
    static float[][] of(int rows) {
        if (rows == 12) {
            float[][] k = new float[10][];
            for (int i = 0; i < 10; i++) k[i] = new float[]{-0.5f + 1.2445f * i, 0.125f};
            return k;
        }
        float[][] k = new float[10][];
        for (int i = 0; i < 5; i++) {
            k[i] = new float[]{1 + 2 * i, 0.15f};
            k[5 + i] = new float[]{1 + 2 * i, -0.85f};
        }
        return k;
    }

    /**
     * The foot holds that go with one set of the wall: a set that sits half a hole off the lights
     * has its own ten on the kicker, off by as much as the set itself (half a hole to its side and
     * half a hole down).
     */
    static float[][] of(int rows, float shift) {
        float[][] k = of(rows);
        if (shift != 0) {
            for (float[] f : k) {
                f[0] += shift;
                f[1] -= 0.5f;
            }
        }
        return k;
    }

    /** What a foot hold is called: the board's side and its number; the offset set's go on where the first ten stop. */
    static String name(char side, boolean shifted, int i) {
        return side + String.valueOf(shifted ? OFFSET + i : i);
    }

    static final int OFFSET = 10;

    /** The sets of the mixed wall that have foot holds on the kicker: MoonBoard's own, not a layer of jugs of your own. */
    static String[] sets(String[] wall) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String set : wall) if (!Board.isOwn(set)) out.add(set);
        return out.toArray(new String[0]);
    }

    /** How high the strip is drawn, in holes. With the offset holds on it, it is a little higher. */
    static float high(int rows, boolean offset) {
        return rows == 12 ? 0.75f : offset ? 1.4f : 1.15f;
    }

    /** Where a foot hold is drawn: this far under the top of the strip, in holes. */
    static float down(int rows, int i, boolean shifted) {
        return (rows == 12 ? 0.375f : i < 5 ? 0.345f : 0.828f) + (shifted ? 0.25f : 0);
    }

    /** How many of them are in the upper row. */
    static int upper(int rows) {
        return rows == 12 ? 10 : 5;
    }
}
