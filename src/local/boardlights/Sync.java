package local.boardlights;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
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
     * @param sections name -> lines, for "mine", "sends", "favs" and "lists"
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
                    if (line.equals("#mine") || line.equals("#sends") || line.equals("#favs") || line.equals("#lists")) {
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

    // ------------------------------------------------------------ the wall, live
    // What was lit on the wall last and by whom, and the queue of problems to climb next that
    // every device at the wall shares. Kept by the backup computer.

    /** A problem that was lit (lit = true) or that waits in the queue. */
    public static final class WallItem {
        public boolean lit;
        public String id = "", user = "", setup = "", problem = "";
        public long time;          // by the backup computer's clock
        public boolean gym;
    }

    public static final class Wall {
        public long version;
        public long now;           // the backup computer's clock when it answered
        public final List<WallItem> lit = new ArrayList<>(), queue = new ArrayList<>();
    }

    /**
     * Asks for the wall's state, after carrying out our changes if there are any.
     *
     * @param have the version we have, or -1
     * @param ops  lines "lit TAB board TAB gym TAB problem", "add ...", "remove TAB id" or "clear"; may be null
     * @return null if nothing changed since the version we have
     */
    public static Wall wall(String base, long have, String user, List<String> ops) throws IOException {
        boolean post = ops != null && !ops.isEmpty();
        URL url = new URL(base + (post ? "/wall?user=" + URLEncoder.encode(user, "UTF-8") : "/wall?v=" + have));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(6000);
        try {
            if (post) {
                StringBuilder body = new StringBuilder();
                for (String op : ops) body.append(op).append('\n');
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(bytes.length);
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = c.getResponseCode();
            if (code == 404) throw new IOException("The backup computer needs the newer backup program for this");
            if (code != 200) throw new IOException("The backup computer answered " + code);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String head = r.readLine();
                if (head == null) throw new IOException("The backup computer gave a strange answer");
                String[] h = head.trim().split(" ");
                if (h[0].equals("same")) return null;
                if (!h[0].equals("wall") || h.length < 3) throw new IOException("The backup computer gave a strange answer");
                Wall w = new Wall();
                try {
                    w.version = Long.parseLong(h[1]);
                    w.now = Long.parseLong(h[2]);
                } catch (NumberFormatException e) {
                    throw new IOException("The backup computer gave a strange answer");
                }
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t", 7);
                    if (f.length < 7) continue;
                    WallItem it = new WallItem();
                    it.lit = f[0].equals("lit");
                    it.id = f[1];
                    try {
                        it.time = Long.parseLong(f[2]);
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    it.user = f[3];
                    it.setup = f[4];
                    it.gym = "1".equals(f[5]);
                    it.problem = f[6];
                    (it.lit ? w.lit : w.queue).add(it);
                }
                return w;
            }
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ videos
    // A video's file name says what it is: problem (hex) _ when (ms) _ who .mp4

    /** The videos the backup computer has for a board: {file name, size}. */
    public static List<String[]> videos(String base, String board) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/videos/" + URLEncoder.encode(board, "UTF-8")).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(8000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("The backup computer answered " + c.getResponseCode());
            List<String[]> out = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String[] f = line.split("\t");
                    if (f.length >= 2 && f[0].endsWith(".mp4")) out.add(f);
                }
            }
            return out;
        } finally {
            c.disconnect();
        }
    }

    public static void sendVideo(String base, String board, File f) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/video/" + URLEncoder.encode(board, "UTF-8") + "/"
                + URLEncoder.encode(f.getName(), "UTF-8")).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(60000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(f.length());
        c.setRequestProperty("Content-Type", "video/mp4");
        try {
            try (OutputStream out = c.getOutputStream(); InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            int code = c.getResponseCode();
            if (code == 413) throw new IOException("The video is too big for the backup computer");
            if (code == 507) throw new IOException("The backup computer is full");
            if (code != 200) throw new IOException("The backup computer answered " + code);
        } finally {
            c.disconnect();
        }
    }

    /** Fetches a video into a file; the file is only there once it is complete. */
    public static void getVideo(String base, String board, String name, File to) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/video/" + URLEncoder.encode(board, "UTF-8") + "/"
                + URLEncoder.encode(name, "UTF-8")).openConnection();
        c.setConnectTimeout(4000);
        c.setReadTimeout(30000);
        File part = new File(to.getPath() + ".part");
        try {
            if (c.getResponseCode() != 200) throw new IOException("The backup computer answered " + c.getResponseCode());
            long want = c.getContentLengthLong(), got = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                }
            }
            if (want >= 0 && got != want) throw new IOException("The video came through cut short");
            if (!part.renameTo(to)) throw new IOException("Could not keep the video");
        } finally {
            c.disconnect();
            part.delete();
        }
    }

    public static void deleteVideo(String base, String board, String name, String user) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/video-delete/" + URLEncoder.encode(board, "UTF-8") + "/"
                + URLEncoder.encode(name, "UTF-8") + "?user=" + URLEncoder.encode(user, "UTF-8")).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(8000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(0);
        try {
            c.getOutputStream().close();
            if (c.getResponseCode() != 200) throw new IOException("The backup computer answered " + c.getResponseCode());
        } finally {
            c.disconnect();
        }
    }
}
