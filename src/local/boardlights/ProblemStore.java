package local.boardlights;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

/**
 * Files: the built-in problems for a board (in the app, or a newer list the app downloaded),
 * our own problems, the log of sends and the favourites, each in one small file per board.
 */
public final class ProblemStore {
    static final String HEADER = "name\tgrade\tsetter\trepeats\tbenchmark\tangle\tstart\tmoves\tend\tdate\tstars\tid\tmodified\tdeleted";

    private ProblemStore() {}

    /** A newer problem list downloaded by the app, if there is one. */
    static File updatedFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "problems_" + setup + ".tsv.gz");
    }

    /** Built-in problems for a board: the downloaded list if any, else the one shipped in the app. */
    static List<Problem> loadBuiltIn(Context ctx, String setup) throws IOException {
        File f = updatedFile(ctx, setup);
        android.content.SharedPreferences prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
        // A new version of the app can come with a newer list than the one downloaded before it.
        boolean newer = prefs.getString("listBuilt_" + setup, "").compareTo(Updater.SHIPPED) > 0;
        if (f.exists() != newer) forgetUpdate(ctx, setup);
        else if (f.exists()) {
            try (InputStream in = new GZIPInputStream(new FileInputStream(f), 65536)) {
                List<Problem> l = read(in, false);
                if (!l.isEmpty()) return l;
            } catch (IOException | RuntimeException e) {
                // A broken download: fall back to the list in the app.
                android.util.Log.w("BoardLights", "bad updated list for " + setup, e);
            }
            forgetUpdate(ctx, setup);       // so that it is downloaded again
        }
        try (InputStream in = new GZIPInputStream(
                ctx.getAssets().open("problems_" + setup + ".tsv.gz"), 65536)) {
            return read(in, false);
        }
    }

    private static void forgetUpdate(Context ctx, String setup) {
        updatedFile(ctx, setup).delete();
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
                .remove("listBuilt_" + setup).remove("listChecked_" + setup).apply();
    }

    static File mineFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "mine_" + setup + ".tsv");
    }

    /** Our own problems, including deleted ones (see Problem.deleted). */
    static synchronized List<Problem> loadMine(Context ctx, String setup) throws IOException {
        File f = mineFile(ctx, setup);
        if (!f.exists()) return new ArrayList<>();
        healed = false;
        List<Problem> l;
        try (InputStream in = new FileInputStream(f)) {
            l = read(in, true);
            for (Problem p : l) {
                // Problems from before version 4 have no id yet. Theirs is made from what they
                // are, so it comes out the same every time and on every device: a random one
                // would turn each problem into a new one at the next backup.
                if (p.id.isEmpty()) {
                    p.id = "old-" + Long.toHexString(p.key()) + "-" + Integer.toHexString(p.name.hashCode());
                } else if (!goodId(p.id)) {
                    p.id = UUID.randomUUID().toString();     // the backup refuses other ids
                }
                if (p.modified <= 0) p.modified = 1;
                p.modified = sane(p.modified);
            }
        }
        l = withoutTwins(l);
        if (healed) {
            try {
                saveMine(ctx, setup, l);
            } catch (IOException e) {
                android.util.Log.w("BoardLights", "times not written back", e);    // next time, then
            }
        }
        return l;
    }

    /**
     * Two problems with one id (an old version could import a file twice) would be deleted and
     * changed as one by the backup: exact twins are dropped, others get an id of their own that
     * comes out the same every time.
     */
    private static List<Problem> withoutTwins(List<Problem> l) {
        Map<String, Problem> seen = new HashMap<>();
        List<Problem> out = new ArrayList<>(l.size());
        for (Problem p : l) {
            Problem twin = seen.get(p.id);
            if (twin != null) {
                if (twin.toTsv().equals(p.toTsv())) continue;
                String base = p.id.length() > 50 ? p.id.substring(0, 50) : p.id;
                p.id = base + "-" + Integer.toHexString(p.toTsv().hashCode());
                if (seen.containsKey(p.id)) continue;
            }
            seen.put(p.id, p);
            out.add(p);
        }
        return out;
    }

    /** A change time from the future (the clock was wrong when it was made) counts as now. */
    static long sane(long modified) {
        long now = System.currentTimeMillis();
        if (modified <= now + 24L * 3600 * 1000) return modified;
        healed = true;
        return now;
    }

    // Set when a time was put right. A file with such a time is written again straight away:
    // otherwise it would count as changed "now" at every start, and win from newer changes.
    private static volatile boolean healed;

    /** The ids the backup server takes. */
    static boolean goodId(String id) {
        return id.matches("[A-Za-z0-9-]{1,64}");
    }

    // Every save and every load-change-save of these files happens holding this class's lock:
    // the main thread, the copy-to-wall worker and the backup all write them.

    static synchronized void saveMine(Context ctx, String setup, List<Problem> mine) throws IOException {
        File f = mineFile(ctx, setup);
        try (Atomic out = new Atomic(f)) {
            write(out.stream, mine);
            out.commit();
        }
    }

    /** Writes to a temporary file and swaps it in only when everything is on disk. */
    static final class Atomic implements java.io.Closeable {
        final File target, tmp;
        final FileOutputStream stream;
        private boolean done;

        Atomic(File target) throws IOException {
            this.target = target;
            tmp = new File(target.getPath() + ".tmp");
            stream = new FileOutputStream(tmp);
        }

        void commit() throws IOException {
            stream.flush();
            stream.getFD().sync();
            stream.close();
            if (!tmp.renameTo(target)) throw new IOException("Could not save " + target.getName());
            done = true;
        }

        @Override
        public void close() throws IOException {
            if (!done) {
                stream.close();
                tmp.delete();
            }
        }
    }

    /** Read problems in the tab-separated format; the header line and bad lines are skipped. */
    static List<Problem> read(InputStream in, boolean mine) throws IOException {
        List<Problem> out = new ArrayList<>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 65536);
        String line;
        boolean first = true;
        while ((line = r.readLine()) != null) {
            // Only the first line can be the header: problems can be called "name" or "#1".
            boolean header = first && line.startsWith("name\tgrade\t");
            first = false;
            if (header || line.isEmpty()) continue;
            Problem p = Problem.fromTsv(line);
            if (p == null) continue;
            p.mine = mine;
            out.add(p);
        }
        return out;
    }

    static void write(OutputStream out, List<Problem> problems) throws IOException {
        Writer w = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        w.write(HEADER);
        w.write('\n');
        for (Problem p : problems) {
            w.write(p.toTsv());
            w.write('\n');
        }
        w.flush();
    }

    // ------------------------------------------------------------------ sends

    /** One logged send. A removed send is kept (removed = true) so the removal reaches the backup. */
    public static final class Send {
        public String date = "";   // yyyy-MM-dd
        public int tries;          // 1 = flash, 0 = not noted
        public String name = "";
        public String grade = "";
        public long modified;      // when it was logged or removed, ms since 1970
        public boolean removed;
    }

    static File sendsFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "sends_" + setup + ".tsv");
    }

    static synchronized Map<Long, Send> loadSends(Context ctx, String setup) throws IOException {
        Map<Long, Send> out = new HashMap<>();
        File f = sendsFile(ctx, setup);
        if (!f.exists()) return out;
        healed = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) parseSend(line, out);
        }
        if (healed) {
            try {
                saveSends(ctx, setup, out);
            } catch (IOException e) {
                android.util.Log.w("BoardLights", "times not written back", e);    // next time, then
            }
        }
        return out;
    }

    /**
     * One line: key (hex) TAB date TAB tries TAB name TAB grade TAB modified TAB removed.
     * Kept if newer than what the map has for that problem. Returns false if it isn't a send.
     */
    static boolean parseSend(String line, Map<Long, Send> into) {
        String[] f = line.split("\t", -1);
        if (f.length < 2 || f[0].isEmpty() || f[0].charAt(0) == '#') return false;
        long key;
        try {
            key = Long.parseUnsignedLong(f[0], 16);
        } catch (NumberFormatException e) {
            return false;
        }
        Send s = new Send();
        s.date = f[1];
        s.tries = f.length > 2 ? num(f[2]) > 99 ? 99 : (int) num(f[2]) : 0;
        if (f.length > 3) s.name = f[3];
        if (f.length > 4) s.grade = f[4];
        s.modified = f.length > 5 ? sane(num(f[5])) : 0;
        s.removed = f.length > 6 && "1".equals(f[6]);
        Send old = into.get(key);
        if (old == null || s.modified > old.modified) into.put(key, s);
        return true;
    }

    private static long num(String s) {
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String sendLine(long key, Send s) {
        return Long.toHexString(key) + "\t" + Problem.clean(s.date) + "\t" + s.tries + "\t"
                + Problem.clean(s.name) + "\t" + Problem.clean(s.grade) + "\t" + s.modified + "\t" + (s.removed ? 1 : 0);
    }

    static synchronized void saveSends(Context ctx, String setup, Map<Long, Send> sends) throws IOException {
        try (Atomic out = new Atomic(sendsFile(ctx, setup))) {
            Writer w = new OutputStreamWriter(out.stream, StandardCharsets.UTF_8);
            for (Map.Entry<Long, Send> e : sends.entrySet()) {
                w.write(sendLine(e.getKey(), e.getValue()));
                w.write('\n');
            }
            w.flush();
            out.commit();
        }
    }

    // -------------------------------------------------------------- favourites
    // key -> when it was last changed (ms since 1970); negative when it was taken off again.

    static File favsFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "favs_" + setup + ".tsv");
    }

    static synchronized Map<Long, Long> loadFavs(Context ctx, String setup) throws IOException {
        Map<Long, Long> out = new HashMap<>();
        File f = favsFile(ctx, setup);
        if (!f.exists()) return out;
        healed = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) parseFav(line, out);
        }
        if (healed) {
            try {
                saveFavs(ctx, setup, out);
            } catch (IOException e) {
                android.util.Log.w("BoardLights", "times not written back", e);    // next time, then
            }
        }
        return out;
    }

    /** One line: key (hex) TAB modified TAB 1 or 0. */
    static boolean parseFav(String line, Map<Long, Long> into) {
        String[] f = line.split("\t", -1);
        if (f.length < 3 || f[0].isEmpty() || f[0].charAt(0) == '#') return false;
        long key;
        try {
            key = Long.parseUnsignedLong(f[0], 16);
        } catch (NumberFormatException e) {
            return false;
        }
        long mod = Math.max(1, sane(num(f[1])));
        Long old = into.get(key);
        if (old == null || mod > Math.abs(old)) into.put(key, "1".equals(f[2]) ? mod : -mod);
        return true;
    }

    static String favLine(long key, long value) {
        return Long.toHexString(key) + "\t" + Math.abs(value) + "\t" + (value > 0 ? 1 : 0);
    }

    static synchronized void saveFavs(Context ctx, String setup, Map<Long, Long> favs) throws IOException {
        try (Atomic out = new Atomic(favsFile(ctx, setup))) {
            Writer w = new OutputStreamWriter(out.stream, StandardCharsets.UTF_8);
            for (Map.Entry<Long, Long> e : favs.entrySet()) {
                w.write(favLine(e.getKey(), e.getValue()));
                w.write('\n');
            }
            w.flush();
            out.commit();
        }
    }

    // ------------------------------------------------------------- your own beta
    // The hand sequence a climber wrote for a problem (UserBeta). A line: key of the holds (hex)
    // TAB when it was changed (ms since 1970) TAB the steps TAB a note. No steps: taken off again.
    // In the app's own files, so an update of the app keeps it.

    static File betaFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "beta_" + setup + ".tsv");
    }

    /** key -> {changed, steps, note} */
    static synchronized Map<Long, String[]> loadBetas(Context ctx, String setup) throws IOException {
        Map<Long, String[]> out = new java.util.LinkedHashMap<>();
        File f = betaFile(ctx, setup);
        if (!f.exists()) return out;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] c = line.split("\t", -1);
                if (c.length < 3 || c[0].isEmpty() || c[0].charAt(0) == '#') continue;
                try {
                    out.put(Long.parseUnsignedLong(c[0], 16), new String[]{c[1], c[2], c.length > 3 ? c[3] : ""});
                } catch (NumberFormatException e) {
                    // not one of ours
                }
            }
        }
        return out;
    }

    /** Saves the steps for one problem; empty steps take the climber's beta off again. */
    static synchronized void saveBeta(Context ctx, String setup, long key, String steps, String note) throws IOException {
        Map<Long, String[]> all = loadBetas(ctx, setup);
        all.put(key, new String[]{String.valueOf(System.currentTimeMillis()), steps, steps.isEmpty() ? "" : UserBeta.cleanNote(note)});
        try (Atomic out = new Atomic(betaFile(ctx, setup))) {
            Writer w = new OutputStreamWriter(out.stream, StandardCharsets.UTF_8);
            for (Map.Entry<Long, String[]> e : all.entrySet()) {
                String[] v = e.getValue();
                w.write(Long.toHexString(e.getKey()) + "\t" + v[0] + "\t" + v[1] + "\t" + v[2] + "\n");
            }
            w.flush();
            out.commit();
        }
    }

    // ------------------------------------------------------------------ merging
    // What the backup sends back is merged into what we have: for each id the copy changed
    // last wins, and anything of ours the backup didn't send back stays. Changed at the same
    // moment: the deleted one wins, else the one whose text sorts last (as on the server).

    private static boolean newer(long mod, boolean gone, String text, long oldMod, boolean oldGone, String oldText) {
        if (mod != oldMod) return mod > oldMod;
        if (gone != oldGone) return gone;
        return text.compareTo(oldText) > 0;
    }

    /** Returns true if anything changed. */
    static boolean mergeMine(List<Problem> mine, List<Problem> from) {
        Map<String, Integer> at = new HashMap<>();
        for (int i = 0; i < mine.size(); i++) at.put(mine.get(i).id, i);
        boolean changed = false;
        for (Problem p : from) {
            if (p.id.isEmpty()) continue;
            Integer i = at.get(p.id);
            if (i == null) {
                at.put(p.id, mine.size());
                mine.add(p);
                changed = true;
            } else {
                Problem old = mine.get(i);
                if (newer(p.modified, p.deleted, p.toTsv(), old.modified, old.deleted, old.toTsv())) {
                    mine.set(i, p);
                    changed = true;
                }
            }
        }
        return changed;
    }

    static boolean mergeSends(Map<Long, Send> sends, Map<Long, Send> from) {
        boolean changed = false;
        for (Map.Entry<Long, Send> e : from.entrySet()) {
            Send old = sends.get(e.getKey()), s = e.getValue();
            if (old == null || newer(s.modified, s.removed, sendLine(0, s), old.modified, old.removed, sendLine(0, old))) {
                sends.put(e.getKey(), e.getValue());
                changed = true;
            }
        }
        return changed;
    }

    static boolean mergeFavs(Map<Long, Long> favs, Map<Long, Long> from) {
        boolean changed = false;
        for (Map.Entry<Long, Long> e : from.entrySet()) {
            Long old = favs.get(e.getKey());
            if (old == null || newer(Math.abs(e.getValue()), e.getValue() < 0, "", Math.abs(old), old < 0, "")) {
                favs.put(e.getKey(), e.getValue());
                changed = true;
            }
        }
        return changed;
    }
}
