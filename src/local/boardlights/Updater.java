package local.boardlights;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Fetches a newer problem list for a board. The lists come from the open Boardsesh project,
 * which publishes a snapshot of every board's problems (a SQLite file) and an index of the
 * snapshots. The app turns a snapshot into its own problem file, the same way
 * tools/build_assets.py made the lists shipped in the app.
 */
public final class Updater {
    static final String INDEX = "https://snapshots.boardsesh.com/board-snapshots/v1-gzip/manifest.json";
    /** The snapshot the lists shipped in the app were made from. */
    static final String SHIPPED = "2026-12-20T07:22:11.845Z";

    public interface Progress {
        void say(String text);
    }

    public static final class Snapshot {
        public String url;
        public String built = "";
        public long bytes;
    }

    private Updater() {}

    /** The number Boardsesh uses for each board type. */
    static int layout(String setup) {
        switch (setup) {
            case "2010": return 1;
            case "2016": return 2;
            case "2024": return 3;
            case "2017": return 4;
            case "2019": return 5;
            case "mini2020": return 6;
            case "mini2025": return 7;
            default: return 0;
        }
    }

    private static final String[] FONT = {
        "5+", "5+", "5+", "6A", "6A+", "6B", "6B+", "6C", "6C+", "7A", "7A+", "7B", "7B+", "7C", "7C+", "8A", "8A+",
        "8B", "8B+", "8C", "8C+"
    };

    /** Boardsesh difficulty number (13 ... 33) to a Font grade. */
    static String grade(double difficulty) {
        long d = Math.round(difficulty);
        return d < 13 || d > 33 ? "?" : FONT[(int) d - 13];
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "BoardLights");
        // Take the bytes as stored; whether they are gzip is checked below.
        c.setRequestProperty("Accept-Encoding", "identity");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("The problem server answered " + code);
        }
        return c;
    }

    /** Wraps a stream in a gunzip if it starts with the gzip marker. */
    private static InputStream maybeGunzip(InputStream raw) throws IOException {
        BufferedInputStream in = new BufferedInputStream(raw, 65536);
        in.mark(4);
        int a = in.read(), b = in.read();
        in.reset();
        return a == 0x1f && b == 0x8b ? new GZIPInputStream(in, 65536) : in;
    }

    /** The newest snapshot for a board, from the index. */
    public static Snapshot newest(String setup) throws IOException {
        int layout = layout(setup);
        if (layout == 0) throw new IOException("No problem lists for " + setup);
        HttpURLConnection c = open(INDEX);
        String text;
        try (InputStream in = maybeGunzip(c.getInputStream())) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 4_000_000) throw new IOException("The index is too big");
            }
            text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
        try {
            org.json.JSONArray entries = new org.json.JSONObject(text).getJSONArray("entries");
            Snapshot best = null;
            for (int i = 0; i < entries.length(); i++) {
                org.json.JSONObject e = entries.getJSONObject(i);
                if (!"moonboard".equals(e.optString("boardType")) || e.optInt("layoutId") != layout) continue;
                String url = e.optString("url");
                if (!url.startsWith("https://snapshots.boardsesh.com/")) continue;
                String built = e.optString("builtAt");
                if (best == null || built.compareTo(best.built) > 0) {
                    best = new Snapshot();
                    best.url = url;
                    best.built = built;
                    best.bytes = e.optLong("bytes");
                }
            }
            if (best == null) throw new IOException("No list for this board in the index");
            return best;
        } catch (org.json.JSONException e) {
            throw new IOException("Couldn't read the index");
        }
    }

    /** Clears away what an update left behind if the app was closed in the middle of one. */
    public static void sweep(Context ctx) {
        File[] old = ctx.getCacheDir().listFiles();
        if (old != null) for (File f : old) if (f.getName().startsWith("snapshot_")) f.delete();
        old = ctx.getFilesDir().listFiles();
        if (old != null) for (File f : old) if (f.getName().endsWith(".tsv.gz.new")) f.delete();
    }

    /** The list was fetched but can't be used: trying the same one again won't help. */
    public static final class BadList extends IOException {
        BadList(String why) {
            super(why);
        }
    }

    /**
     * Downloads a snapshot and writes the board's problem file from it.
     *
     * @param had how many problems the list in use has
     * @return how many problems the new list has
     */
    public static int install(Context ctx, String setup, Snapshot snap, int had, Progress progress) throws IOException {
        File db = new File(ctx.getCacheDir(), "snapshot_" + setup + ".db");
        File tmp = new File(ctx.getFilesDir(), "problems_" + setup + ".tsv.gz.new");
        try {
            HttpURLConnection c = open(snap.url);
            long done = 0, lastSaid = 0;
            try (InputStream in = maybeGunzip(c.getInputStream()); OutputStream out = new FileOutputStream(db)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    if (done > 400_000_000L) throw new IOException("The list is too big");
                    if (done - lastSaid > 4_000_000) {
                        lastSaid = done;
                        progress.say("Getting new problems\u2026 " + done / 1_000_000 + " MB");
                    }
                    if (Thread.currentThread().isInterrupted()) throw new IOException("Stopped");
                }
            } finally {
                c.disconnect();
            }
            progress.say("Reading the new problems\u2026");
            int count = convert(db, setup, tmp);
            // Lists grow; one that lost a third of its problems is broken.
            if (count < 20 || count < had * 2 / 3) {
                throw new BadList("The new list looks wrong (only " + count + " problems); kept the old one");
            }
            File target = ProblemStore.updatedFile(ctx, setup);
            if (!tmp.renameTo(target)) throw new IOException("Couldn't save the new list");
            return count;
        } finally {
            db.delete();
            new File(db.getPath() + "-journal").delete();
            tmp.delete();
        }
    }

    private static final Pattern HOLD = Pattern.compile("p(\\d+)r(\\d+)");

    private static int convert(File dbFile, String setup, File outFile) throws IOException {
        final int layout = layout(setup), rows = Board.rows(setup);
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        SQLiteDatabase db = null;
        try {
            db = SQLiteDatabase.openDatabase(dbFile.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            String q = "select b.name,b.setter_username,b.frames,b.created_at,s.angle,s.display_difficulty,"
                    + "s.benchmark_difficulty,s.ascensionist_count,s.quality_average"
                    + " from board_climbs b join board_climb_stats s on s.climb_uuid=b.uuid"
                    + " where b.layout_id=" + layout + " and b.is_listed=1 and coalesce(b.is_draft,0)=0"
                    + " and coalesce(b.is_hidden,0)=0 and coalesce(b.retired_by_reset,0)=0"
                    + " and s.display_difficulty is not null";
            try (Cursor c = db.rawQuery(q, null)) {
                StringBuilder s = new StringBuilder(), m = new StringBuilder(), e = new StringBuilder();
                while (c.moveToNext()) {
                    s.setLength(0);
                    m.setLength(0);
                    e.setLength(0);
                    boolean ok = true;
                    String frames = c.isNull(2) ? "" : c.getString(2);
                    Matcher h = HOLD.matcher(frames);
                    while (h.find()) {
                        int id, role;
                        try {
                            id = Integer.parseInt(h.group(1));
                            role = Integer.parseInt(h.group(2));
                        } catch (NumberFormatException x) {
                            ok = false;
                            break;
                        }
                        int row = (id - 1) / 11 + 1, col = (id - 1) % 11;
                        if (id < 1 || row > rows) {
                            ok = false;
                            break;
                        }
                        StringBuilder to = role == 42 ? s : role == 44 ? e : m;
                        if (to.length() > 0) to.append(',');
                        to.append((char) ('A' + col)).append(row);
                    }
                    if (!ok || s.length() == 0 || e.length() == 0) continue;
                    String name = Problem.clean(c.isNull(0) ? "" : c.getString(0));
                    int angle = c.isNull(4) ? 0 : c.getInt(4);
                    if (!seen.add(name + "|" + angle + "|" + s + "|" + m + "|" + e)) continue;
                    boolean bench = !c.isNull(6);
                    String grade = grade(bench ? c.getDouble(6) : c.getDouble(5));
                    String created = c.isNull(3) ? "" : c.getString(3);
                    double stars = c.isNull(8) ? 0 : c.getDouble(8);
                    out.add(new String[]{
                        name.isEmpty() ? "Unnamed" : name, grade, Problem.clean(c.isNull(1) ? "" : c.getString(1)),
                        String.valueOf(c.isNull(7) ? 0 : c.getInt(7)), bench ? "1" : "0", String.valueOf(angle),
                        s.toString(), m.toString(), e.toString(),
                        created.length() > 10 ? created.substring(0, 10) : created,
                        stars > 0 ? String.format(java.util.Locale.ROOT, "%.1f", stars) : ""
                    });
                }
            }
        } catch (android.database.SQLException x) {
            throw new BadList("The problem lists changed format. Update Board Lights to read them.");
        } finally {
            if (db != null) db.close();
        }
        // Benchmarks first, then the most repeated.
        Collections.sort(out, (x, y) -> {
            int k = y[4].compareTo(x[4]);
            return k != 0 ? k : Integer.compare(Integer.parseInt(y[3]), Integer.parseInt(x[3]));
        });
        try (Writer w = new OutputStreamWriter(new GZIPOutputStream(new FileOutputStream(outFile), 65536),
                StandardCharsets.UTF_8)) {
            w.write("name\tgrade\tsetter\trepeats\tbenchmark\tangle\tstart\tmoves\tend\tdate\tstars\n");
            for (String[] r : out) {
                for (int i = 0; i < r.length; i++) {
                    if (i > 0) w.write('\t');
                    w.write(r[i]);
                }
                w.write('\n');
            }
        }
        return out.size();
    }
}
