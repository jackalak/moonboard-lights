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

    /** How many of them are in the upper row. */
    static int upper(int rows) {
        return rows == 12 ? 10 : 5;
    }
}
