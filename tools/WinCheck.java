package local.boardlights;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/**
 * The window nets in Java against the same nets on the PC, on real problems: the rows of the check
 * file tools/fit_window_nets.py writes (row of DumpSeq's output, net, angle, the PC's answers).
 * Args: assets dir, the nets file, the check file.
 */
public class WinCheck {
    static final String[] G = {"5+","6A","6A+","6B","6B+","6C","6C+","7A","7A+","7B","7B+","7C","7C+","8A","8A+","8B","8B+","8C","8C+"};
    static List<Moves.Hold> holds(String part, HoldInfo info, int angle, String board, Map<Moves.Hold, String> ids) {
        List<Moves.Hold> l = new ArrayList<>();
        for (String h : part.split(",")) { if (h.isEmpty()) continue; int c = h.charAt(0) - 'A', r = Integer.parseInt(h.substring(1)); int pos = c * 18 + r - 1;
            Moves.Hold x = new Moves.Hold(c, r, info.arrow[pos], info.grade(pos, angle), h, info.room[pos], info.hard(pos, angle), false, info.fromLeft[pos], info.fromRight[pos], info.sideLeft[pos], info.sideRight[pos]);
            l.add(x); ids.put(x, board + ":" + h); }
        return l;
    }
    public static void main(String[] a) throws Exception {
        try (InputStream in = new FileInputStream(a[0] + "/holds.tsv")) { HoldInfo.load(in); }
        try (InputStream in = new FileInputStream(a[1])) { WindowNet.load(in); }
        Map<Integer, List<String[]>> want = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(a[2]))) {
            for (String line; (line = r.readLine()) != null; ) { String[] p = line.split("\t"); want.computeIfAbsent(Integer.parseInt(p[0]), k -> new ArrayList<>()).add(p); }
        }
        int n = 0, done = 0, none = 0; double worst = 0; String where = ""; Map<String, double[]> by = new TreeMap<>();
        for (String b : new String[]{"2016","2017","2019","2024","mini2020","mini2025"}) {
            HoldInfo info = HoldInfo.of(b);
            BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(a[0] + "/problems_" + b + ".tsv.gz")), "UTF-8"));
            for (String line; (line = r.readLine()) != null; ) {
                String[] x = line.split("\t", -1); if (x.length < 9) continue;
                int g = Arrays.asList(G).indexOf(x[1]); if (g < 0) continue;
                int rep, ang; try { rep = Integer.parseInt(x[3]); ang = Integer.parseInt(x[5]); } catch (Exception e) { continue; }
                boolean bench = x[4].equals("1"); if ((rep < 10 && !bench) || (ang != 40 && ang != 25)) continue;
                Map<Moves.Hold, String> ids = new IdentityHashMap<>();
                List<Moves.Hold> s = holds(x[6], info, ang, b, ids), m = holds(x[7], info, ang, b, ids), e = holds(x[8], info, ang, b, ids);
                if (s.isEmpty() || e.isEmpty()) continue;
                List<String[]> w = want.get(n);
                if (w == null) { // the cheap test DumpSeq makes after solving: only solve where the row is asked for, but count it the same
                    Moves.Beta beta = Moves.solve(s, m, e); if (beta.steps.isEmpty()) continue;
                    n++; continue;
                }
                Moves.Beta beta = Moves.solve(s, m, e); if (beta.steps.isEmpty()) continue;
                List<Moves.Hold> all = new ArrayList<>(s); all.addAll(m); all.addAll(e);
                for (String[] p : w) {
                    if (!p[1].equals("all") && !p[1].equals(b)) throw new IllegalStateException("row " + n + " is of " + b + ", the check says " + p[1]);
                    String key = p[1].equals("all") ? "all/0" : p[1] + "/" + p[2];
                    float[] got = WindowNet.raws(key, beta, all, ids, ang);
                    if (got == null) { none++; continue; }
                    if (got.length != p.length - 3) throw new IllegalStateException(key + ": " + got.length + " nets here, " + (p.length - 3) + " answers in the check");
                    for (int k = 0; k < got.length; k++) {
                        double d = Math.abs(got[k] - Double.parseDouble(p[3 + k]));
                        double[] v = by.computeIfAbsent(key, q -> new double[2]); v[0] = Math.max(v[0], d); v[1]++;
                        if (d > worst) { worst = d; where = key + " row " + n + ": here " + got[k] + ", the PC " + p[3 + k]; }
                    }
                    done++;
                }
                n++;
            }
        }
        for (Map.Entry<String, double[]> e : by.entrySet()) System.out.printf("  %-12s %4.0f answers, furthest from the PC's %.5f%n", e.getKey(), e.getValue()[1], e.getValue()[0]);
        System.out.println(done + " of " + want.values().stream().mapToInt(List::size).sum() + " checked, " + none + " without an answer; furthest apart " + String.format("%.5f", worst) + " (" + where + ")");
        System.out.println(done > 0 && none == 0 && worst < 0.01 ? "WINDOW NETS: JAVA = PC" : "WINDOW NETS: NOT THE SAME");
    }
}
