import local.boardlights.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/**
 * The same problems as DumpMoves, in the same order and with the same columns, and after them the
 * climb itself, hold by hold in the order the hands take them: what tools/fit_window.py slides its
 * window over. Args: assets dir, least number of repeats (10), output file (seq.tsv).
 *
 * A step is  hold|hand|x|y|start|match|cross|finish|grip|bare|other x|other y|from x|from y|room|hard|usual grade|side
 * (hand 0 = left, 1 = right; "other" is where the other hand is, "from" the hold this hand left;
 * empty where there is none; "side" is what the side the hold is come to from adds, empty where
 * the hold has no measurement). The last column has the holds no hand took: hold|x|y.
 */
public class DumpSeq {
    static final String[] G = {"5+","6A","6A+","6B","6B+","6C","6C+","7A","7A+","7B","7B+","7C","7C+","8A","8A+","8B","8B+","8C","8C+"};
    static String n(float v) { return v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v); }
    public static void main(String[] a) throws Exception {
        try (InputStream in = new FileInputStream(a[0] + "/holds.tsv")) { HoldInfo.load(in); }
        int min = a.length > 1 ? Integer.parseInt(a[1]) : 10;
        PrintStream out = new PrintStream(new BufferedOutputStream(new FileOutputStream(a.length > 2 ? a[2] : "seq.tsv")));
        int n = 0;
        for (String b : new String[]{"2016","2017","2019","2024","mini2020","mini2025"}) {
            HoldInfo info = HoldInfo.of(b);
            BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(a[0] + "/problems_" + b + ".tsv.gz")), "UTF-8"));
            for (String line; (line = r.readLine()) != null; ) {
                String[] x = line.split("\t", -1); if (x.length < 9) continue;
                int g = Arrays.asList(G).indexOf(x[1]); if (g < 0) continue;
                int rep, ang; try { rep = Integer.parseInt(x[3]); ang = Integer.parseInt(x[5]); } catch (Exception e) { continue; }
                boolean bench = x[4].equals("1"); if ((rep < min && !bench) || (ang != 40 && ang != 25)) continue;
                List<Moves.Hold> s = DumpMoves.holds(x[6], info, ang), m = DumpMoves.holds(x[7], info, ang), e = DumpMoves.holds(x[8], info, ang);
                if (s.isEmpty() || e.isEmpty()) continue;
                Moves.Beta beta = Moves.solve(s, m, e); if (beta.steps.isEmpty()) continue;
                List<Moves.Hold> all = new ArrayList<>(s); all.addAll(m); all.addAll(e);
                StringBuilder sb = new StringBuilder(b + "\t" + ang + "\t" + g + "\t" + (bench ? 1 : 0) + "\t" + rep);
                for (float v : Moves.features(beta, all)) sb.append('\t').append(v);
                for (float v : Moves.extras(beta)) sb.append('\t').append(v);
                sb.append('\t').append(Moves.grade(beta, all, ang)).append('\t');
                boolean first = true;
                for (Moves.Step st : beta.steps) {
                    if (!first) sb.append(';'); first = false;
                    sb.append(st.to.label).append('|').append(st.hand).append('|').append(n(st.to.x)).append('|').append(n(st.to.y)).append('|')
                      .append(st.start ? 1 : 0).append('|').append(st.match ? 1 : 0).append('|').append(st.cross ? 1 : 0).append('|').append(st.finish ? 1 : 0).append('|')
                      .append(st.grip).append('|').append(st.bare ? 1 : 0).append('|')
                      .append(st.other == null ? "" : n(st.other.x)).append('|').append(st.other == null ? "" : n(st.other.y)).append('|')
                      .append(st.from == null ? "" : n(st.from.x)).append('|').append(st.from == null ? "" : n(st.from.y)).append('|')
                      .append(st.to.room).append('|').append(st.to.hard).append('|').append(st.to.grade).append('|')
                      .append(Float.isNaN(st.side()) ? "" : String.valueOf(st.side()));
                }
                sb.append('\t');
                first = true;
                for (Moves.Hold h : beta.skipped) { if (!first) sb.append(';'); first = false; sb.append(h.label).append('|').append(n(h.x)).append('|').append(n(h.y)); }
                out.println(sb); n++;
            }
        }
        out.close();
        System.out.println(n + " problems");
    }
}
