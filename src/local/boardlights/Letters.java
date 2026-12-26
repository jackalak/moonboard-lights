package local.boardlights;

/**
 * Letters for writing a message on the board, one letter at a time (two on two boards next to each
 * other: frames). Each letter is the classic
 * 5 x 7 dot font, spread out so it fills the board: one LED per dot, every second hole.
 *
 * Plain Java (no Android).
 */
public final class Letters {
    private Letters() {}

    // Columns left to right; in each, bit 0 is the top dot and bit 6 the bottom.
    private static final String CHARS = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ\u2665";
    private static final int[] FONT = {
        0x00, 0x00, 0x00, 0x00, 0x00,  0x00, 0x00, 0x5F, 0x00, 0x00,  0x00, 0x07, 0x00, 0x07, 0x00,
        0x14, 0x7F, 0x14, 0x7F, 0x14,  0x24, 0x2A, 0x7F, 0x2A, 0x12,  0x23, 0x13, 0x08, 0x64, 0x62,
        0x36, 0x49, 0x55, 0x22, 0x50,  0x00, 0x05, 0x03, 0x00, 0x00,  0x00, 0x1C, 0x22, 0x41, 0x00,
        0x00, 0x41, 0x22, 0x1C, 0x00,  0x14, 0x08, 0x3E, 0x08, 0x14,  0x08, 0x08, 0x3E, 0x08, 0x08,
        0x00, 0x50, 0x30, 0x00, 0x00,  0x08, 0x08, 0x08, 0x08, 0x08,  0x00, 0x60, 0x60, 0x00, 0x00,
        0x20, 0x10, 0x08, 0x04, 0x02,
        0x3E, 0x51, 0x49, 0x45, 0x3E,  0x00, 0x42, 0x7F, 0x40, 0x00,  0x42, 0x61, 0x51, 0x49, 0x46,
        0x21, 0x41, 0x45, 0x4B, 0x31,  0x18, 0x14, 0x12, 0x7F, 0x10,  0x27, 0x45, 0x45, 0x45, 0x39,
        0x3C, 0x4A, 0x49, 0x49, 0x30,  0x01, 0x71, 0x09, 0x05, 0x03,  0x36, 0x49, 0x49, 0x49, 0x36,
        0x06, 0x49, 0x49, 0x29, 0x1E,
        0x00, 0x36, 0x36, 0x00, 0x00,  0x00, 0x56, 0x36, 0x00, 0x00,  0x08, 0x14, 0x22, 0x41, 0x00,
        0x14, 0x14, 0x14, 0x14, 0x14,  0x00, 0x41, 0x22, 0x14, 0x08,  0x02, 0x01, 0x51, 0x09, 0x06,
        0x32, 0x49, 0x79, 0x41, 0x3E,
        0x7E, 0x11, 0x11, 0x11, 0x7E,  0x7F, 0x49, 0x49, 0x49, 0x36,  0x3E, 0x41, 0x41, 0x41, 0x22,
        0x7F, 0x41, 0x41, 0x22, 0x1C,  0x7F, 0x49, 0x49, 0x49, 0x41,  0x7F, 0x09, 0x09, 0x09, 0x01,
        0x3E, 0x41, 0x49, 0x49, 0x7A,  0x7F, 0x08, 0x08, 0x08, 0x7F,  0x00, 0x41, 0x7F, 0x41, 0x00,
        0x20, 0x40, 0x41, 0x3F, 0x01,  0x7F, 0x08, 0x14, 0x22, 0x41,  0x7F, 0x40, 0x40, 0x40, 0x40,
        0x7F, 0x02, 0x0C, 0x02, 0x7F,  0x7F, 0x04, 0x08, 0x10, 0x7F,  0x3E, 0x41, 0x41, 0x41, 0x3E,
        0x7F, 0x09, 0x09, 0x09, 0x06,  0x3E, 0x41, 0x51, 0x21, 0x5E,  0x7F, 0x09, 0x19, 0x29, 0x46,
        0x46, 0x49, 0x49, 0x49, 0x31,  0x01, 0x01, 0x7F, 0x01, 0x01,  0x3F, 0x40, 0x40, 0x40, 0x3F,
        0x1F, 0x20, 0x40, 0x20, 0x1F,  0x3F, 0x40, 0x38, 0x40, 0x3F,  0x63, 0x14, 0x08, 0x14, 0x63,
        0x07, 0x08, 0x70, 0x08, 0x07,  0x61, 0x51, 0x49, 0x45, 0x43,
        0x0E, 0x1F, 0x3E, 0x1F, 0x0E,
    };

    /** Whether the font has this character (letters count in either case). */
    public static boolean has(char ch) {
        return CHARS.indexOf(Character.toUpperCase(ch)) >= 0;
    }

    /** Keep only what can be shown; "<3" becomes a heart. */
    public static String clean(String text) {
        StringBuilder b = new StringBuilder();
        String t = text.replace("<3", "\u2665").replace("\u2764", "\u2665");
        for (int i = 0; i < t.length(); i++) {
            char ch = Character.toUpperCase(t.charAt(i));
            if (ch == '\u2019') ch = '\'';
            if (has(ch)) b.append(ch);
        }
        return b.toString().trim();
    }

    /**
     * What a message shows one after the other: each time from which character to which (the end not
     * included). One letter at a time, or with two boards next to each other two: "SEND IT" is SE, ND,
     * nothing for the space, IT. A pair never reaches over a space, so the last letter of a word can be by itself.
     */
    public static java.util.List<int[]> frames(String text, boolean two) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < text.length(); ) {
            boolean pair = two && text.charAt(i) != ' ' && i + 1 < text.length() && text.charAt(i + 1) != ' ';
            out.add(new int[]{i, i + (pair ? 2 : 1)});
            i += pair ? 2 : 1;
        }
        return out;
    }

    /**
     * The character a board shows in a frame: on two boards the left one has the first letter and the
     * right one the second, or nothing. A message of one character only (a heart) is on both.
     */
    public static char shown(String text, int[] frame, boolean two, boolean right) {
        if (!two || !right || text.length() == 1) return text.charAt(frame[0]);
        return frame[1] - frame[0] == 2 ? text.charAt(frame[0] + 1) : ' ';
    }

    /**
     * The lit positions for one character on a board with this many rows:
     * true at [column * rows + (row - 1)], row 1 at the bottom.
     */
    public static boolean[] lit(char ch, int rows) {
        boolean[] out = new boolean[Board.COLS * rows];
        int g = CHARS.indexOf(Character.toUpperCase(ch));
        if (g < 0) return out;
        // Seven dot rows spread over up to 13 board rows; five dot columns over nine board columns.
        int high = Math.min(13, rows);
        int bottom = (rows - high) / 2 + 1;            // board row of the lowest dot
        for (int x = 0; x < 5; x++) {
            int bits = FONT[g * 5 + x];
            int col = 1 + x * 2;
            for (int y = 0; y < 7; y++) {
                if ((bits >> y & 1) == 0) continue;
                // y = 0 is the top of the letter
                int row = bottom + Math.round((6 - y) * (high - 1) / 6f);
                out[col * rows + row - 1] = true;
            }
        }
        return out;
    }

    /** The message that lights those positions in one colour ('S' green, 'P' blue, 'E' red). */
    public static String ledMessage(boolean[] lit, int rows, char marker, String flags) {
        StringBuilder b = new StringBuilder();
        for (int c = 0; c < Board.COLS; c++) {
            for (int r = 1; r <= rows; r++) {
                if (!lit[c * rows + r - 1]) continue;
                if (b.length() > 0) b.append(',');
                b.append(marker).append(Board.ledIndex(c, r, rows));
            }
        }
        if (b.length() == 0) return "l##";
        return (flags == null ? "" : flags) + "l#" + b + "#";
    }
}
