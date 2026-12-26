package local.boardlights;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a newer version of the app is out. It asks GitHub for the app's latest release (the
 * page anyone can open) and reads the version number from the release's title: one small
 * request when the start screen opens, at most once in 20 hours, and only while the switch in
 * Set up is on. The request carries nothing about the phone or who uses it.
 */
final class Latest {
    static final String ADDRESS = "https://api.github.com/repos/jackalak/moonboard-lights/releases/latest";
    /** Where the newest version is downloaded. */
    static final String PAGE = Welcome.APP_REPO + "/releases/latest";
    /** How long after an answer the next question is asked, and how long after a failed one (ms). */
    static final long EVERY = 20 * 60 * 60 * 1000L, AGAIN = 30 * 60 * 1000L;
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"Board Lights (\\d+(?:\\.\\d+){1,3})\"");

    private Latest() {
    }

    /** The latest release's version, like "4.23"; null when the answer names none. */
    static String fetch() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(ADDRESS).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "BoardLights");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0 && all.size() < 512 * 1024) all.write(buf, 0, n);
                return version(new String(all.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            c.disconnect();
        }
    }

    /** The version in GitHub's answer: the release is called "Board Lights 4.23". */
    static String version(String answer) {
        Matcher m = NAME.matcher(answer == null ? "" : answer);
        return m.find() ? m.group(1) : null;
    }

    private static int number(String[] parts, int i) {
        try {
            return i < parts.length ? Integer.parseInt(parts[i].trim()) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Whether version a is newer than version b: "4.23" is newer than "4.9", "4.10" is not newer than "4.10". */
    static boolean newer(String a, String b) {
        if (a == null || b == null || a.trim().isEmpty() || b.trim().isEmpty()) return false;
        String[] x = a.trim().split("\\."), y = b.trim().split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = number(x, i), q = number(y, i);
            if (p != q) return p > q;
        }
        return false;
    }
}
