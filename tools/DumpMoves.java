import local.boardlights.*;
import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
/** For every popular or benchmark problem: board, angle, grade, benchmark, repeats, then the features the grade is worked out from. */
public class DumpMoves {
    static final String[] G = {"5+","6A","6A+","6B","6B+","6C","6C+","7A","7A+","7B","7B+","7C","7C+","8A","8A+","8B","8B+","8C","8C+"};
    static List<Moves.Hold> holds(String part, HoldInfo info, int angle) {
        List<Moves.Hold> l = new ArrayList<>();
        for (String h : part.split(",")) { if (h.isEmpty()) continue; int c = h.charAt(0) - 'A', r = Integer.parseInt(h.substring(1)); int pos = c * 18 + r - 1;
            l.add(new Moves.Hold(c, r, info.arrow[pos], info.grade(pos, angle), h, info.room[pos], info.hard(pos, angle), false, info.fromLeft[pos], info.fromRight[pos], info.sideLeft[pos], info.sideRight[pos])); }
        return l;
    }
    public static void main(String[] a) throws Exception {
        try (InputStream in = new FileInputStream(a[0] + "/holds.tsv")) { HoldInfo.load(in); }
        int min = a.length > 1 ? Integer.parseInt(a[1]) : 10;
        PrintStream out = new PrintStream(new BufferedOutputStream(new FileOutputStream("moves.tsv")));
        int[][] grips = new int[2][5]; int[] bare = new int[2]; long t0 = System.currentTimeMillis(); int n = 0;
        for (String b : new String[]{"2016","2017","2019","2024","mini2020","mini2025"}) {
            HoldInfo info = HoldInfo.of(b);
            BufferedReader r = new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(a[0] + "/problems_" + b + ".tsv.gz")), "UTF-8"));
            for (String line; (line = r.readLine()) != null; ) {
                String[] x = line.split("\t", -1); if (x.length < 9) continue;
                int g = Arrays.asList(G).indexOf(x[1]); if (g < 0) continue;
                int rep, ang; try { rep = Integer.parseInt(x[3]); ang = Integer.parseInt(x[5]); } catch (Exception e) { continue; }
                boolean bench = x[4].equals("1"); if ((rep < min && !bench) || (ang != 40 && ang != 25)) continue;
                List<Moves.Hold> s = holds(x[6], info, ang), m = holds(x[7], info, ang), e = holds(x[8], info, ang);
                if (s.isEmpty() || e.isEmpty()) continue;
                Moves.Beta beta = Moves.solve(s, m, e); if (beta.steps.isEmpty()) continue;
                List<Moves.Hold> all = new ArrayList<>(s); all.addAll(m); all.addAll(e);
                float[] f = Moves.features(beta, all);
                StringBuilder sb = new StringBuilder(b + "\t" + ang + "\t" + g + "\t" + (bench ? 1 : 0) + "\t" + rep);
                for (float v : f) sb.append('\t').append(v);
                for (float v : Moves.extras(beta)) sb.append('\t').append(v);        // after the 20: what Moves.feel is made of
                sb.append('\t').append(Moves.grade(beta, all, ang));
                out.println(sb); n++;
                for (Moves.Step st : beta.steps) { grips[ang == 25 ? 1 : 0][st.grip]++; if (st.bare) bare[ang == 25 ? 1 : 0]++; }
                if (n <= 3) System.out.println(x[0] + " " + x[1] + ": " + beta.describe() + " | skipped " + beta.skipped.size());
            }
        }
        out.close();
        System.out.println(n + " problems in " + (System.currentTimeMillis() - t0) + " ms");
        for (int i = 0; i < 2; i++) System.out.println((i == 0 ? "40" : "25") + " degrees, holds held as: straight " + grips[i][0] + ", side pull " + grips[i][1] + ", gaston " + grips[i][2] + ", undercling " + grips[i][3] + ", unknown " + grips[i][4] + "; gastons with no foot under them " + bare[i]);
    }
}
