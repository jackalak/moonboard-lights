package local.boardlights;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Handing our own problems to someone next to us: what goes over (one piece of text), and the
 * small server and client that carry it between two phones on the same Wi-Fi. The same text
 * goes in a file for Quick Share or Bluetooth.
 */
final class Nearby {
    private Nearby() {
    }

    /** The first line of a share. */
    static final String MAGIC = "BoardLights-share 1";
    /** The service two phones find each other by on the Wi-Fi. */
    static final String SERVICE = "_boardlights._tcp";
    static final int MOST_BYTES = 8_000_000;

    /** What one person shares. */
    static final class Pack {
        String from = "";
        /** How the sender's home wall is built (Board.layout()): mixed-wall problems only fit the same wall. */
        String wall = "";
        /** Board ("2016", ... or "mixed") -> its problems. */
        final Map<String, List<Problem>> boards = new LinkedHashMap<>();
        /** Board -> lines "problem key in hex, tab, link": beta videos on the web. */
        final Map<String, List<String>> links = new LinkedHashMap<>();
        /** Board -> lines "video file name, tab, size in bytes": our own videos of them, fetched one by one. */
        final Map<String, List<String>> videos = new LinkedHashMap<>();

        int videoCount() {
            int n = 0;
            for (List<String> l : videos.values()) n += l.size();
            return n;
        }

        long videoBytes() {
            long n = 0;
            for (List<String> l : videos.values()) for (String v : l) n += Long.parseLong(v.substring(v.indexOf('\t') + 1));
            return n;
        }

        int count() {
            int n = 0;
            for (List<Problem> l : boards.values()) n += l.size();
            return n;
        }
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
    }

    /** A share as text: lines, with a control character in front of the ones that aren't problems. */
    static String pack(Pack p) {
        StringBuilder b = new StringBuilder(MAGIC).append('\n');
        b.append("\u0001from\t").append(oneLine(p.from)).append('\n');
        b.append("\u0001wall\t").append(oneLine(p.wall)).append('\n');
        for (Map.Entry<String, List<Problem>> e : p.boards.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            b.append("\u0001board\t").append(oneLine(e.getKey())).append('\n');
            for (Problem q : e.getValue()) b.append(q.toTsv()).append('\n');
        }
        for (Map.Entry<String, List<String>> e : p.links.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            b.append("\u0001links\t").append(oneLine(e.getKey())).append('\n');
            for (String l : e.getValue()) b.append(l).append('\n');
        }
        for (Map.Entry<String, List<String>> e : p.videos.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            b.append("\u0001videos\t").append(oneLine(e.getKey())).append('\n');
            for (String l : e.getValue()) b.append(l).append('\n');
        }
        return b.toString();
    }

    /** A video's file name as this app makes them: problem key, time, who. Nothing that could leave its folder. */
    static boolean goodVideoName(String name) {
        return name != null && name.matches("-?[0-9a-f]{1,16}_[0-9]{1,16}_[A-Za-z0-9_-]{0,40}\\.mp4");
    }

    static final long MOST_VIDEO = 400_000_000L;

    static boolean isPack(String text) {
        return text != null && text.startsWith(MAGIC);
    }

    /** Reads a share; lines that make no sense are skipped. Null if the text isn't one. */
    static Pack unpack(String text) {
        if (!isPack(text)) return null;
        Pack p = new Pack();
        String board = null;
        boolean links = false, videos = false;
        for (String line : text.split("\n")) {
            if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            if (line.isEmpty() || line.equals(MAGIC)) continue;
            if (line.charAt(0) == '\u0001') {
                String[] f = line.substring(1).split("\t", -1);
                String v = f.length > 1 ? f[1].trim() : "";
                if (f[0].equals("from")) p.from = v.length() > 40 ? v.substring(0, 40) : v;
                else if (f[0].equals("wall")) p.wall = v;
                else if (f[0].equals("board") || f[0].equals("links") || f[0].equals("videos")) {
                    // Only names a board can have: they become part of a file name.
                    board = v.matches("[A-Za-z0-9]{1,12}") ? v : null;
                    links = f[0].equals("links");
                    videos = f[0].equals("videos");
                } else {
                    board = null;       // something from a newer version: not for us
                }
                continue;
            }
            if (board == null) continue;
            if (videos) {
                String[] f = line.split("\t", -1);
                if (f.length != 2 || !goodVideoName(f[0]) || !f[1].matches("[0-9]{1,10}")) continue;
                long size = Long.parseLong(f[1]);
                if (size <= 0 || size > MOST_VIDEO) continue;
                List<String> l = p.videos.get(board);
                if (l == null) p.videos.put(board, l = new ArrayList<>());
                if (l.size() < 2000) l.add(f[0] + "\t" + size);
            } else if (links) {
                String[] f = line.split("\t", -1);
                if (f.length != 2 || !f[0].matches("-?[0-9a-f]{1,16}") || !goodLink(f[1])) continue;
                List<String> l = p.links.get(board);
                if (l == null) p.links.put(board, l = new ArrayList<>());
                if (l.size() < 5000) l.add(f[0] + "\t" + f[1].trim());
            } else {
                Problem q = Problem.fromTsv(line);
                if (q == null || q.deleted) continue;
                q.mine = true;
                List<Problem> l = p.boards.get(board);
                if (l == null) p.boards.put(board, l = new ArrayList<>());
                if (l.size() < 5000) l.add(q);
            }
        }
        return p;
    }

    /** A web link we would open: http or https, no blanks, not endless. */
    static boolean goodLink(String url) {
        if (url == null) return false;
        url = url.trim();
        return url.length() <= 500 && url.matches("https?://[^\\s]{4,}");
    }

    // ------------------------------------------------------------------ over the Wi-Fi

    /**
     * Hands the text to every phone that asks, until closed; a browser can read it too. Asked
     * for /v/<board>/<name> it hands over that video, if it is one of those on offer.
     */
    static final class Server implements java.io.Closeable {
        private final ServerSocket socket;
        private final byte[] body;
        private final Map<String, java.io.File> files;
        private volatile boolean closed;
        /** Called (on the server's thread) each time the text, or a video, has been handed over. */
        Runnable onTaken, onVideo;

        Server(String text) throws IOException {
            this(text, null);
        }

        /** @param files "board/name" -> the video; may be null */
        Server(String text, Map<String, java.io.File> files) throws IOException {
            body = text.getBytes(StandardCharsets.UTF_8);
            this.files = files == null ? new java.util.HashMap<String, java.io.File>() : files;
            socket = new ServerSocket(0);
            Thread t = new Thread(this::serve, "nearby-share");
            t.setDaemon(true);
            t.start();
        }

        int port() {
            return socket.getLocalPort();
        }

        private void serve() {
            while (!closed) {
                try (Socket s = socket.accept()) {
                    s.setSoTimeout(15000);
                    // The question is read first: some clients mind an answer that comes before it.
                    InputStream in = s.getInputStream();
                    int c, n = 0;
                    StringBuilder seen = new StringBuilder();
                    while (n++ < 8192 && (c = in.read()) >= 0) {
                        seen.append((char) c);
                        if (c == '\n' && (seen.toString().endsWith("\r\n\r\n") || seen.toString().endsWith("\n\n"))) break;
                    }
                    String[] first = seen.toString().split("\r?\n", 2)[0].split(" ");
                    String path = first.length > 1 ? first[1] : "/";
                    OutputStream out = s.getOutputStream();
                    java.io.File f = path.startsWith("/v/") ? files.get(path.substring(3)) : null;
                    if (path.startsWith("/v/")) {
                        if (f == null || !f.isFile()) {
                            out.write("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                            out.flush();
                            continue;
                        }
                        out.write(("HTTP/1.0 200 OK\r\nContent-Type: video/mp4\r\nContent-Length: " + f.length()
                                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                        byte[] chunk = new byte[65536];
                        int k;
                        try (InputStream fi = new java.io.FileInputStream(f)) {
                            while ((k = fi.read(chunk)) > 0) out.write(chunk, 0, k);
                        }
                        out.flush();
                        Runnable r = onVideo;
                        if (r != null) r.run();
                        continue;
                    }
                    out.write(("HTTP/1.0 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: " + body.length
                            + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    out.write(body);
                    out.flush();
                    Runnable r = onTaken;
                    if (r != null) r.run();
                } catch (IOException e) {
                    // A phone that went away mid-way: on to the next. A closed socket ends the loop.
                }
            }
        }

        @Override
        public void close() {
            closed = true;
            try {
                socket.close();
            } catch (IOException e) {
                // closed is closed
            }
        }
    }

    /** Fetches one video ("board/name") from a phone that is sending, into a file; the size must be as promised. */
    static void fetchFile(java.net.InetAddress host, int port, String key, java.io.File to, long size) throws IOException {
        java.io.File tmp = new java.io.File(to.getPath() + ".part");
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 6000);
            s.setSoTimeout(20000);
            s.getOutputStream().write(("GET /v/" + key + " HTTP/1.0\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            s.getOutputStream().flush();
            InputStream in = new java.io.BufferedInputStream(s.getInputStream(), 65536);
            StringBuilder head = new StringBuilder();
            int c;
            while (head.length() < 4096 && (c = in.read()) >= 0) {
                head.append((char) c);
                if (c == '\n' && head.toString().endsWith("\r\n\r\n")) break;
            }
            if (!head.toString().startsWith("HTTP/1.0 200")) throw new IOException("the video isn't there any more");
            long got = 0;
            byte[] chunk = new byte[65536];
            int n;
            try (OutputStream out = new java.io.FileOutputStream(tmp)) {
                while ((n = in.read(chunk)) > 0) {
                    got += n;
                    if (got > size) throw new IOException("the video is bigger than was said");
                    out.write(chunk, 0, n);
                }
            }
            if (got != size) throw new IOException("the video came only in part");
            if (!tmp.renameTo(to)) throw new IOException("the video couldn't be kept");
        } finally {
            tmp.delete();
        }
    }

    /** Fetches a share from a phone that is sending. */
    static String fetch(java.net.InetAddress host, int port) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), 6000);
            s.setSoTimeout(10000);
            s.getOutputStream().write("GET /climbs HTTP/1.0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            s.getOutputStream().flush();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            int n;
            InputStream in = s.getInputStream();
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                if (buf.size() > MOST_BYTES) throw new IOException("too much was sent");
            }
            String all = new String(buf.toByteArray(), StandardCharsets.UTF_8);
            int at = all.indexOf("\r\n\r\n");
            if (!all.startsWith("HTTP/") || at < 0) throw new IOException("that isn't Board Lights");
            String text = all.substring(at + 4);
            if (!isPack(text)) throw new IOException("that isn't a list of climbs");
            return text;
        }
    }
}
