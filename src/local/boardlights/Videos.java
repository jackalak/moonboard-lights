package local.boardlights;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The start screen's row of the newest Real World Climbing videos: a picture and the title of
 * each; a tap opens the video. The list comes from the channel's public feed each time the start
 * screen opens. The last one fetched is kept on the device, so the row is there at once and
 * without a connection; with nothing kept and no connection there is no row.
 */
final class Videos extends LinearLayout {
    private static final String FEED = "https://www.youtube.com/feeds/videos.xml?channel_id=UCWSfYjtKHWZA6hsHPhUMDfA";
    private static final String WATCH = "https://www.youtube.com/watch?v=";
    private static final int MAX = 8;
    private static final long AGAIN_MS = 60000;     // turning the screen doesn't fetch again

    private static final class Video {
        String id, title;
        Bitmap picture;
    }

    private static List<Video> kept;                // the last list shown, for the next start screen
    private static long fetched;
    private static boolean fetching;

    private final Activity a;
    private final TextView label;
    private final LinearLayout strip;
    private List<Video> list = new ArrayList<>();
    private int shape = -1;

    Videos(Activity a) {
        super(a);
        this.a = a;
        setOrientation(VERTICAL);
        label = new TextView(a);
        label.setText("Latest videos");
        label.setTextColor(0xFFC8C8C8);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        label.setGravity(Gravity.CENTER);
        label.setShadowLayer(dp(3), 0, dp(1), Color.BLACK);
        label.setPadding(0, 0, 0, dp(5));
        addView(label, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        HorizontalScrollView across = new HorizontalScrollView(a);
        across.setHorizontalScrollBarEnabled(false);
        across.setHorizontalFadingEdgeEnabled(true);
        across.setFadingEdgeLength(dp(18));
        strip = new LinearLayout(a);
        // From the left edge: the newest first (a centred strip wider than the screen can't be scrolled to its start).
        across.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(across, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
        final File dir = new File(a.getCacheDir(), "videos");
        if (kept == null) kept = fromDisk(dir);
        list = kept;
        long now = System.currentTimeMillis();
        if (fetching || now - fetched < AGAIN_MS) return;
        fetching = true;
        fetched = now;
        final Handler main = new Handler(Looper.getMainLooper());
        Thread t = new Thread(() -> {
            List<Video> got = null;
            try {
                got = fetch(dir);
            } catch (Exception | OutOfMemoryError e) {
                got = null;                         // no connection: the kept list stays
            }
            final List<Video> fresh = got;
            main.post(() -> {
                fetching = false;
                if (fresh == null || fresh.isEmpty()) return;
                kept = fresh;
                list = fresh;
                fill();
            });
        }, "videos");
        t.setDaemon(true);
        t.start();
    }

    /** 0 upright, 1 upright on a low screen, 2 a wide screen, 3 a wide and low one. */
    void shape(int s) {
        if (s == shape) return;
        shape = s;
        fill();
    }

    private void fill() {
        strip.removeAllViews();
        if (shape < 0 || list.isEmpty()) {
            setVisibility(GONE);
            return;
        }
        setVisibility(VISIBLE);
        boolean wide = shape >= 2;
        label.setVisibility(shape == 0 ? VISIBLE : GONE);
        int high = dp(shape == 0 ? 82 : shape == 1 ? 58 : shape == 2 ? 62 : 46), across = high * 16 / 9;
        for (final Video v : list) {
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(VERTICAL);
            ImageView picture = new ImageView(a);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setImageBitmap(v.picture);
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF202020);
            g.setCornerRadius(dp(7));
            picture.setBackground(g);
            picture.setClipToOutline(true);
            card.addView(picture, new LayoutParams(across, high));
            TextView title = new TextView(a);
            title.setText(v.title);
            title.setTextColor(0xFFE6E6E6);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, shape == 0 ? 11.5f : 10.5f);
            title.setMaxLines(shape == 0 ? 2 : 1);
            title.setMinLines(shape == 0 ? 2 : 1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setShadowLayer(dp(3), 0, dp(1), Color.BLACK);
            title.setPadding(dp(2), dp(3), dp(2), 0);
            card.addView(title, new LayoutParams(across, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setClickable(true);
            card.setFocusable(true);
            card.setContentDescription("Video: " + v.title);
            card.setOnClickListener(x -> Welcome.openAny(a, WATCH + v.id));
            LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (strip.getChildCount() > 0) lp.leftMargin = dp(wide ? 7 : 8);
            strip.addView(card, lp);
        }
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()));
    }

    // ------------------------------------------------------------------ the feed and its pictures

    /** The feed's newest videos. The ids are checked: they go into addresses and file names. */
    static List<String[]> parse(String xml) {
        List<String[]> out = new ArrayList<>();
        Matcher m = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL).matcher(xml);
        Pattern id = Pattern.compile("<yt:videoId>([A-Za-z0-9_-]{6,20})</yt:videoId>");
        Pattern title = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
        Set<String> seen = new HashSet<>();
        while (m.find() && out.size() < MAX) {
            Matcher i = id.matcher(m.group(1)), t = title.matcher(m.group(1));
            if (!i.find() || !seen.add(i.group(1))) continue;
            String name = t.find() ? plain(t.group(1)) : "";
            if (name.length() > 140) name = name.substring(0, 140);
            out.add(new String[]{i.group(1), name});
        }
        return out;
    }

    private static String plain(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&amp;", "&").replaceAll("\\s+", " ").trim();
    }

    private static List<Video> fromDisk(File dir) {
        List<Video> out = new ArrayList<>();
        try {
            File feed = new File(dir, "feed.xml");
            if (!feed.isFile() || feed.length() > 400000) return out;
            for (String[] e : parse(new String(read(feed), StandardCharsets.UTF_8))) {
                Bitmap b = picture(new File(dir, e[0] + ".jpg"));
                if (b != null) out.add(video(e, b));
            }
        } catch (Exception | OutOfMemoryError e) {
            out.clear();
        }
        return out;
    }

    private static List<Video> fetch(File dir) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder");
        byte[] xml = get(FEED, 400000);
        List<String[]> entries = parse(new String(xml, StandardCharsets.UTF_8));
        if (entries.isEmpty()) throw new IOException("empty feed");
        List<Video> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        names.add("feed.xml");
        for (String[] e : entries) {
            File f = new File(dir, e[0] + ".jpg");
            Bitmap b = picture(f);
            if (b == null) {
                try {
                    write(f, get("https://i.ytimg.com/vi/" + e[0] + "/mqdefault.jpg", 300000));
                    b = picture(f);
                } catch (IOException x) {
                    b = null;
                }
            }
            if (b == null) continue;                // no picture: not shown this time
            names.add(f.getName());
            out.add(video(e, b));
        }
        if (out.isEmpty()) throw new IOException("no pictures");
        write(new File(dir, "feed.xml"), xml);
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (!names.contains(f.getName())) f.delete();
        return out;
    }

    private static Video video(String[] e, Bitmap b) {
        Video v = new Video();
        v.id = e[0];
        v.title = e[1];
        v.picture = b;
        return v;
    }

    private static Bitmap picture(File f) {
        if (!f.isFile() || f.length() == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }

    private static byte[] get(String address, int most) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "BoardLights");
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                return all(in, most);
            }
        } finally {
            c.disconnect();
        }
    }

    private static byte[] read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return all(in, 400000);
        }
    }

    private static byte[] all(InputStream in, int most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) {
            if (out.size() + n > most) throw new IOException("too big");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void write(File f, byte[] data) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(data);
        }
        if (!tmp.renameTo(f)) {
            tmp.delete();
            throw new IOException("can't keep " + f.getName());
        }
    }
}
