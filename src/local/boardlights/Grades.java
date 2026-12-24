package local.boardlights;

/** Font grades in order, with their V-grade equivalents. */
public final class Grades {
    public static final String[] FONT = {
        "5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+",
        "7B", "7B+", "7C", "7C+", "8A", "8A+", "8B", "8B+", "8C", "8C+"
    };
    public static final String[] V = {
        "V1", "V2", "V3", "V4", "V4", "V5", "V5", "V6", "V7",
        "V8", "V8", "V9", "V10", "V11", "V12", "V13", "V14", "V15", "V16"
    };

    /** One step under the list: only for a problem made mostly of jugs of our own. */
    public static final String LOW = "5";

    private Grades() {}

    /** A grade's step: 0 = 5+ and up as rank(), -1 for LOW, Integer.MIN_VALUE if it isn't a grade. */
    public static int step(String grade) {
        if (grade != null && LOW.equals(grade.trim())) return -1;
        int r = rank(grade);
        return r < 0 ? Integer.MIN_VALUE : r;
    }

    /** The grade of a step, from LOW (-1) up. */
    public static String name(int step) {
        return step < 0 ? LOW : FONT[Math.min(step, FONT.length - 1)];
    }

    public static int rank(String grade) {
        if (grade == null) return -1;
        String g = grade.trim().toUpperCase();
        for (int i = 0; i < FONT.length; i++) {
            if (FONT[i].equals(g)) return i;
        }
        return -1;
    }

    public static String label(String grade) {
        int r = rank(grade);
        if (r < 0 && grade != null && LOW.equals(grade.trim())) return LOW + " / V0";
        return r < 0 ? grade : FONT[r] + " / " + V[r];
    }
}
