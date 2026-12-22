package local.boardlights;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Backs up our own problems, sends and favourites to the Board Lights backup server
 * (tools/backup_server.py, running on a computer at home), and brings back what other devices
 * put there. The server keeps, for each line, whichever copy was changed last.
 *
 * Plain Java (no Android).
 */
public final class Sync {
    public static final int PORT = 8765;
    private static final String HELLO = "boardlights-backup?";

    private Sync() {}

    /** Looks for a backup server on the local network; returns "http://address:port" or null. */
    public static String discover(int waitMs) {
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            s.setSoTimeout(Math.max(100, waitMs / 4));
            byte[] q = HELLO.getBytes(StandardCharsets.US_ASCII);
            byte[] buf = new byte[128];
            DatagramPacket p = new DatagramPacket(buf, buf.length);
            // Asked a few times over: a single packet easily gets lost on Wi-Fi.
            for (int tries = 0; ; tries++) {
                s.send(new DatagramPacket(q, q.length, InetAddress.getByName("255.255.255.255"), PORT));
                try {
                    s.receive(p);
                    break;
                } catch (SocketTimeoutException e) {
                    if (tries >= 3) return null;
                }
            }
            String answer = new String(buf, 0, p.getLength(), StandardCharsets.US_ASCII).trim();
            if (!answer.startsWith("boardlights-backup ")) return null;
            int port = Integer.parseInt(answer.substring(19).trim());
            return "http://" + p.getAddress().getHostAddress() + ":" + port;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** "192.168.1.5", "192.168.1.5:8765" or a full address, as a base address; null if blank. */
    public static String normalize(String typed) {
        if (typed == null) return null;
        String t = typed.trim();
        if (t.isEmpty()) return null;
        if (!t.startsWith("http://") && !t.startsWith("https://")) t = "http://" + t;
        while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
        int afterScheme = t.indexOf("://") + 3;
        if (t.indexOf(':', afterScheme) < 0 && t.indexOf('/', afterScheme) < 0) t += ":" + PORT;
        return t;
    }

    /** Whether a server answers at this address. */
    public static boolean ping(String base) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(base + "/ping").openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line = r.readLine();
                return line != null && line.startsWith("boardlights-backup");
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Sends our lines for one board and gets back the merged lines.
     *
     * @param sections name -> lines, for "mine", "sends" and "favs"
     * @return the same sections, merged with what the server had
     */
    public static Map<String, List<String>> exchange(String base, String board, String user,
                                                     Map<String, List<String>> sections) throws IOException {
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, List<String>> e : sections.entrySet()) {
            body.append('#').append(e.getKey()).append('\n');
            for (String line : e.getValue()) body.append(line).append('\n');
        }
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        URL url = new URL(base + "/sync/" + URLEncoder.encode(board, "UTF-8") + "?user=" + URLEncoder.encode(user, "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(bytes.length);
        c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
        try {
            try (OutputStream out = c.getOutputStream()) {
                out.write(bytes);
            }
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("The backup server answered " + code);
            Map<String, List<String>> out = new LinkedHashMap<>();
            List<String> into = null;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    // Only these exact lines are markers: a problem's name may start with '#'.
                    if (line.equals("#mine") || line.equals("#sends") || line.equals("#favs")) {
                        into = new ArrayList<>();
                        out.put(line.substring(1), into);
                    } else if (into != null && !line.isEmpty()) {
                        into.add(line);
                    }
                }
            }
            if (!out.containsKey("mine")) throw new IOException("The backup server gave a strange answer");
            return out;
        } finally {
            c.disconnect();
        }
    }
}
