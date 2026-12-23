package local.boardlights;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Your own lists of problems on one board ("Projects", "Warm-ups"). A list keeps its order, so
 * it can be climbed from top to bottom as a circuit.
 *
 * One line per problem on a list, and one line (problem 0) for the list itself, so that a list
 * with nothing on it yet exists too. Like sends and favourites, a line taken off is kept, marked
 * as off, so that the backup and the other devices take it off as well.
 */
public final class Lists {
    private Lists() {}

    public static final int NAME_MOST = 40;

    public static final class Entry {
        public String list = "";
        public int place;          // order within the list
        public long key;           // Problem.key(); 0 for the list itself
        public String name = "", grade = "";
        public long modified;
        public boolean on = true;

        String id() {
            return Long.toHexString(hash(list)) + "-" + Long.toHexString(key);
        }
    }

    /** The same number for the same list name on every device. */
    static long hash(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return h;
    }

    static String cleanName(String raw) {
        String n = Problem.clean(raw);
        return n.length() > NAME_MOST ? n.substring(0, NAME_MOST).trim() : n;
    }

    static File file(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "lists_" + setup + ".tsv");
    }

    /** id -> entry. */
    static Map<String, Entry> load(Context ctx, String setup) throws IOException {
        synchronized (ProblemStore.class) {
            Map<String, Entry> out = new HashMap<>();
            File f = file(ctx, setup);
            if (!f.exists()) return out;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) parse(line, out);
            }
            return out;
        }
    }

    static void save(Context ctx, String setup, Map<String, Entry> all) throws IOException {
        synchronized (ProblemStore.class) {
            try (ProblemStore.Atomic out = new ProblemStore.Atomic(file(ctx, setup))) {
                Writer w = new OutputStreamWriter(out.stream, StandardCharsets.UTF_8);
                for (Entry e : all.values()) {
                    w.write(line(e));
                    w.write('\n');
                }
                w.flush();
                out.commit();
            }
        }
    }

    /** id TAB modified TAB list TAB place TAB problem (hex) TAB name TAB grade TAB 1 or 0. */
    static String line(Entry e) {
        return e.id() + "\t" + e.modified + "\t" + Problem.clean(e.list) + "\t" + e.place + "\t"
                + Long.toHexString(e.key) + "\t" + Problem.clean(e.name) + "\t" + Problem.clean(e.grade) + "\t" + (e.on ? 1 : 0);
    }

    /** Kept if newer than what the map has under that id. Returns false if it isn't such a line. */
    static boolean parse(String line, Map<String, Entry> into) {
        String[] f = line.split("\t", -1);
        if (f.length < 8 || f[2].isEmpty()) return false;
        Entry e = new Entry();
        try {
            e.modified = Math.max(1, ProblemStore.sane(Long.parseLong(f[1].trim())));
            e.place = Integer.parseInt(f[3].trim());
            e.key = Long.parseUnsignedLong(f[4], 16);
        } catch (NumberFormatException x) {
            return false;
        }
        e.list = f[2];
        e.name = f[5];
        e.grade = f[6];
        e.on = "1".equals(f[7]);
        Entry old = into.get(e.id());
        if (old == null || newer(e, old)) into.put(e.id(), e);
        return true;
    }

    /** As on the backup computer: changed later, or at the same moment and off, or sorting last. */
    private static boolean newer(Entry a, Entry b) {
        if (a.modified != b.modified) return a.modified > b.modified;
        if (a.on != b.on) return !a.on;
        return line(a).compareTo(line(b)) > 0;
    }

    /** Returns true if anything changed. */
    static boolean merge(Map<String, Entry> mine, Map<String, Entry> from) {
        boolean changed = false;
        for (Map.Entry<String, Entry> x : from.entrySet()) {
            Entry old = mine.get(x.getKey());
            if (old == null || newer(x.getValue(), old)) {
                mine.put(x.getKey(), x.getValue());
                changed = true;
            }
        }
        return changed;
    }

    static List<String> lines(Map<String, Entry> all) {
        List<String> out = new ArrayList<>();
        for (Entry e : all.values()) out.add(line(e));
        return out;
    }

    /** The names of the lists there are, in alphabetical order. */
    static List<String> names(Map<String, Entry> all) {
        List<String> out = new ArrayList<>();
        for (Entry e : all.values()) if (e.on && e.key == 0 && !out.contains(e.list)) out.add(e.list);
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    static boolean exists(Map<String, Entry> all, String list) {
        Entry e = all.get(Long.toHexString(hash(list)) + "-0");
        return e != null && e.on;
    }

    /** The problems on a list, in its order. */
    static List<Entry> of(Map<String, Entry> all, String list) {
        List<Entry> out = new ArrayList<>();
        if (!exists(all, list)) return out;
        for (Entry e : all.values()) if (e.on && e.key != 0 && e.list.equals(list)) out.add(e);
        Collections.sort(out, (a, b) -> a.place != b.place ? Integer.compare(a.place, b.place) : Long.compare(a.modified, b.modified));
        return out;
    }

    static Entry find(Map<String, Entry> all, String list, long key) {
        Entry e = all.get(Long.toHexString(hash(list)) + "-" + Long.toHexString(key));
        return e != null && e.on && exists(all, list) ? e : null;
    }

    /** Puts a line in, changed now (and later than the line it replaces). */
    static void put(Map<String, Entry> all, Entry e) {
        Entry old = all.get(e.id());
        e.modified = Math.max(System.currentTimeMillis(), old == null ? 0 : old.modified + 1);
        all.put(e.id(), e);
    }

    /** Makes the list if it isn't there. */
    static void create(Map<String, Entry> all, String list) {
        if (exists(all, list)) return;
        Entry e = new Entry();
        e.list = list;
        put(all, e);
    }

    /** Adds a problem at the end; false if it was on the list already. */
    static boolean add(Map<String, Entry> all, String list, Problem p) {
        create(all, list);
        if (find(all, list, p.key()) != null) return false;
        int last = 0;
        for (Entry x : of(all, list)) last = Math.max(last, x.place);
        Entry e = new Entry();
        e.list = list;
        e.key = p.key();
        e.name = p.name == null ? "" : p.name;
        e.grade = p.grade == null ? "" : p.grade;
        e.place = last + 1;
        put(all, e);
        return true;
    }

    private static Entry off(Entry from) {
        Entry e = new Entry();
        e.list = from.list;
        e.key = from.key;
        e.name = from.name;
        e.grade = from.grade;
        e.place = from.place;
        e.on = false;
        return e;
    }

    static void remove(Map<String, Entry> all, String list, long key) {
        Entry e = find(all, list, key);
        if (e != null) put(all, off(e));
    }

    /** Takes the list away with everything on it. */
    static void delete(Map<String, Entry> all, String list) {
        for (Entry e : new ArrayList<>(all.values())) if (e.on && e.list.equals(list)) put(all, off(e));
    }

    /** The same problems in the same order under a new name. */
    static void rename(Map<String, Entry> all, String list, String to) {
        List<Entry> had = of(all, list);
        delete(all, list);
        create(all, to);
        for (Entry x : had) {
            Entry e = new Entry();
            e.list = to;
            e.key = x.key;
            e.name = x.name;
            e.grade = x.grade;
            e.place = x.place;
            put(all, e);
        }
    }

    /** Moves a problem one place up (-1) or down (+1). */
    static void move(Map<String, Entry> all, String list, long key, int by) {
        List<Entry> l = of(all, list);
        int at = -1;
        for (int i = 0; i < l.size(); i++) if (l.get(i).key == key) at = i;
        int to = at + by;
        if (at < 0 || to < 0 || to >= l.size()) return;
        Collections.swap(l, at, to);
        // Numbered afresh from 1: only the lines whose place changes are written.
        for (int i = 0; i < l.size(); i++) {
            Entry x = l.get(i);
            if (x.place == i + 1) continue;
            Entry e = new Entry();
            e.list = x.list;
            e.key = x.key;
            e.name = x.name;
            e.grade = x.grade;
            e.place = i + 1;
            put(all, e);
        }
    }
}
