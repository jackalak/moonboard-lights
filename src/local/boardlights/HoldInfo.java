package local.boardlights;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/**
 * What is known about every hold of every board (assets/holds.tsv, made by tools/hold_data.py):
 * which way its arrow points, how hard the problems that use it usually are, whether it has
 * room for two hands, and how hard it is to hold.
 *
 * The arrow is the one moulded into every MoonBoard hold. With the arrow up, a hold's best edge
 * is on top, so a hold is best pulled in the direction opposite its arrow: arrow up = pull
 * straight down, arrow to the right = pull to the left (a side pull), arrow down = an undercling.
 */
public final class HoldInfo {
    private static final int N = 11 * 18;
    private static final Map<String, HoldInfo> BOARDS = new HashMap<>();

    /** Arrow direction in degrees clockwise from straight up, or -1 if not known. */
    public final float[] arrow = new float[N];
    /** 2 = from MoonBoard's setup list, 1 = matched or judged from the hold's picture, 0 = unknown. */
    public final int[] sure = new int[N];
    /** The usual grade (0 = 5+, with a fraction) of popular problems using the hold, at 40 and at 25 degrees. */
    public final float[] grade40 = new float[N], grade25 = new float[N];
    /**
     * Room for two hands, 0 (one hand only) to 1 (plenty): from the hold's length, and from how
     * often problems start on it alone with both hands.
     */
    public final float[] room = new float[N];
    /**
     * How hard the hold is to hold, in grades over (+) or under (-) the board's middle hold, at 40
     * and at 25 degrees. Not its size: what the hold itself adds to the grades of the problems it
     * is in, once what their other holds add is taken off.
     */
    public final float[] hard40 = new float[N], hard25 = new float[N];
    /**
     * How the hold is held when you come to it from the left (your body on its left) and from the
     * right: Moves.DOWN, SIDE, GASTON or UNDER; -1 if not known. They follow from the arrow, unless
     * hold_labels.tsv says otherwise for the hold (that file is for people to correct).
     */
    public final int[] fromLeft = new int[N], fromRight = new int[N];
    /**
     * What coming to the hold from the left, and from the right, adds to the grade (in grades at
     * 40 degrees; less than 0 = its good side). Measured on the real problems, one board at a
     * time (tools/fit_window.py), or set in hold_labels.tsv ("harder from"). NaN: nothing is known
     * about the hold's sides, and its words (fromLeft, fromRight) decide.
     */
    public final float[] sideLeft = new float[N], sideRight = new float[N];
    /** How many of the board's problems (benchmarks, and those with 5 or more repeats) start on the hold. */
    public final int[] starts = new int[N];

    private HoldInfo() {
        java.util.Arrays.fill(sideLeft, Float.NaN);
        java.util.Arrays.fill(sideRight, Float.NaN);
        java.util.Arrays.fill(arrow, -1);
        java.util.Arrays.fill(fromLeft, -1);
        java.util.Arrays.fill(fromRight, -1);
        java.util.Arrays.fill(grade40, 5);
        java.util.Arrays.fill(grade25, 3);
        java.util.Arrays.fill(room, 0.5f);
    }

    /**
     * Reads holds.tsv: board, hold (A1 ... K18), arrow, how sure, grade at 40 x 10, grade at 25 x 10,
     * room for two hands x 100, hard to hold at 40 x 10, at 25 x 10, held from the left, from the right,
     * (where known) what its left side and its right side add to the grade x 100, and how many
     * problems start on it.
     */
    public static synchronized void load(InputStream in) throws IOException {
        BOARDS.clear();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        for (String line; (line = r.readLine()) != null; ) {
            String[] f = line.split("\t");
            if (f.length < 6 || f[1].length() < 2) continue;
            try {
                int pos = (f[1].charAt(0) - 'A') * 18 + Integer.parseInt(f[1].substring(1)) - 1;
                if (pos < 0 || pos >= N) continue;
                HoldInfo b = BOARDS.get(f[0]);
                if (b == null) BOARDS.put(f[0], b = new HoldInfo());
                b.arrow[pos] = Float.parseFloat(f[2]);
                b.sure[pos] = Integer.parseInt(f[3]);
                b.grade40[pos] = Integer.parseInt(f[4]) / 10f;
                b.grade25[pos] = Integer.parseInt(f[5]) / 10f;
                if (f.length >= 9) {
                    b.room[pos] = Integer.parseInt(f[6]) / 100f;
                    b.hard40[pos] = Integer.parseInt(f[7]) / 10f;
                    b.hard25[pos] = Integer.parseInt(f[8]) / 10f;
                }
                if (f.length >= 11) {
                    b.fromLeft[pos] = Integer.parseInt(f[9]);
                    b.fromRight[pos] = Integer.parseInt(f[10]);
                } else {
                    b.fromLeft[pos] = Moves.ruleGrip(b.arrow[pos], true);
                    b.fromRight[pos] = Moves.ruleGrip(b.arrow[pos], false);
                }
                if (f.length >= 13 && !f[11].isEmpty() && !f[12].isEmpty()) {
                    b.sideLeft[pos] = Integer.parseInt(f[11]) / 100f;
                    b.sideRight[pos] = Integer.parseInt(f[12]) / 100f;
                }
                if (f.length >= 14) b.starts[pos] = Integer.parseInt(f[13]);
            } catch (NumberFormatException ignored) {
            }
        }
    }

    public static synchronized boolean loaded() {
        return !BOARDS.isEmpty();
    }

    /** The board's holds; an empty table (nothing known) for a board that isn't in the file. */
    public static synchronized HoldInfo of(String board) {
        HoldInfo b = BOARDS.get(board);
        return b != null ? b : new HoldInfo();
    }

    public float grade(int pos, int angle) {
        return angle == 25 ? grade25[pos] : grade40[pos];
    }

    public float hard(int pos, int angle) {
        return angle == 25 ? hard25[pos] : hard40[pos];
    }
}
