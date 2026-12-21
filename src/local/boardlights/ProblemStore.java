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
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Loads the built-in problems for a setup and keeps your own problems in a file per setup. */
public final class ProblemStore {
    static final String HEADER = "name\tgrade\tsetter\trepeats\tbenchmark\tangle\tstart\tmoves\tend\tdate\tstars";

    private ProblemStore() {}

    /** Built-in problems for a setup, from assets/problems_<setup>.tsv.gz. */
    static List<Problem> loadBuiltIn(Context ctx, String setup) throws IOException {
        try (InputStream in = new GZIPInputStream(
                ctx.getAssets().open("problems_" + setup + ".tsv.gz"), 65536)) {
            return read(in, false);
        }
    }

    static File mineFile(Context ctx, String setup) {
        return new File(ctx.getFilesDir(), "mine_" + setup + ".tsv");
    }

    static List<Problem> loadMine(Context ctx, String setup) throws IOException {
        File f = mineFile(ctx, setup);
        if (!f.exists()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(f)) {
            return read(in, true);
        }
    }

    static void saveMine(Context ctx, String setup, List<Problem> mine) throws IOException {
        File f = mineFile(ctx, setup);
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            write(out, mine);
        }
        if (!tmp.renameTo(f)) throw new IOException("Could not save " + f);
    }

    /** Read problems in the tab-separated format; the header line and bad lines are skipped. */
    static List<Problem> read(InputStream in, boolean mine) throws IOException {
        List<Problem> out = new ArrayList<>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 65536);
        String line;
        while ((line = r.readLine()) != null) {
            if (line.startsWith("name\t") || line.trim().isEmpty()) continue;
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
}
