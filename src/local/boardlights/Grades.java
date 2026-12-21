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

    private Grades() {}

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
        return r < 0 ? grade : FONT[r] + " / " + V[r];
    }
}
