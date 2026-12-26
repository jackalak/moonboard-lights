package local.boardlights;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;

/**
 * The screen the app opens on: the Real World Climbing picture, a button to its YouTube channel,
 * its newest videos (see Videos), two smaller ones to the GitHub pages of the Pi's LED program and of this app, four to the
 * original MoonBoard (its app in the two stores, its community site, its shop), Begin, and a
 * line saying this app is not MoonBoard's.
 */
final class Welcome {
    static final String YOUTUBE = "https://www.youtube.com/@RealWorldClimbing";
    static final String PI_REPO = "https://github.com/jackalak/moonboard-pi";
    static final String APP_REPO = "https://github.com/jackalak/moonboard-lights";
    /** The original MoonBoard app by Moon Climbing, in the two stores. */
    static final String PLAY = "https://play.google.com/store/apps/details?id=com.trainingboard.moon";
    static final String APP_STORE = "https://apps.apple.com/app/id6446842142";
    /** MoonBoard's own site (problems, logbook, rankings) and Moon Climbing's shop. */
    static final String COMMUNITY = "https://www.moonboard.com/";
    static final String SHOP = "https://moonclimbing.com/";
    static final String NOT_MOONBOARD = "This app is free fan material inspired by MoonBoard. It is not affiliated with, or approved by, MoonBoard or Moon Climbing.";
    /** The privacy policy (Google Play wants it in the app too). */
    static final String PRIVACY = APP_REPO + "/blob/main/PRIVACY.md";
    private static final int ORANGE = 0xFFF2A33A;

    private Welcome() {
    }

    /** The picture: across the top, as much of it as fits, fading into black where the buttons are. */
    private static final class Backdrop extends View {
        private Bitmap picture;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), fade = new Paint();
        private final RectF to = new RectF();
        private int strip;

        Backdrop(Activity a) {
            super(a);
            try (InputStream in = a.getAssets().open("home.jpg")) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                picture = BitmapFactory.decodeStream(in, null, o);
            } catch (Exception | OutOfMemoryError e) {
                picture = null;                // a plain black screen then
            }
        }

        void release() {
            if (picture != null) picture.recycle();
            picture = null;
        }

        /** On a wide screen: how much of the bottom the buttons take. 0 on an upright one. */
        void strip(int px) {
            if (px == strip) return;
            strip = px;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(Color.BLACK);
            if (picture == null || picture.isRecycled() || w == 0 || h == 0) return;
            float pw = picture.getWidth(), ph = picture.getHeight();
            if (strip > 0 && strip < h) {
                // Wide: the picture fills what is left above the buttons, held on the boards
                // and the name (they are around 47% across and 48% down the picture).
                float area = h - strip, scale = Math.max(w / pw, area / ph);
                float dw = pw * scale, dh = ph * scale;
                float left = Math.max(w - dw, Math.min(0, w / 2f - 0.47f * dw));
                float top = Math.max(area - dh, Math.min(0, area / 2f - 0.48f * dh));
                c.save();
                c.clipRect(0, 0, w, area);
                to.set(left, top, left + dw, top + dh);
                c.drawBitmap(picture, null, to, paint);
                c.restore();
                float from = area * 0.8f;
                fade.setShader(new LinearGradient(0, from, 0, area, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
                c.drawRect(0, from, w, area, fade);
                return;
            }
            // Upright: at least the whole width; closer in, up to where the two boards and the
            // name (the middle 64% of the picture) just fill the width, as long as the picture
            // takes no more than six tenths of the height.
            float whole = w / pw, close = w / (0.64f * pw), tall = 0.6f * h / ph;
            float scale = Math.max(whole, Math.min(close, tall));
            float dw = pw * scale, dh = ph * scale;
            float left = Math.max(w - dw, Math.min(0, w / 2f - 0.47f * dw));
            to.set(left, 0, left + dw, dh);
            c.drawBitmap(picture, null, to, paint);
            float bottom = Math.min(dh, h), from = bottom * 0.45f;
            fade.setShader(new LinearGradient(0, from, 0, bottom, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
            c.drawRect(0, from, w, h, fade);
        }
    }

    private static int dp(Activity a, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, a.getResources().getDisplayMetrics()));
    }

    private static TextView button(Activity a, String text, float sp, int fill, int line, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(a, 10));
        if (line != 0) g.setStroke(dp(a, 1.5f), line);
        t.setBackground(g);
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** A small button's words: what it is and where it goes, on two lines or on one. */
    private static void words(TextView t, String what, String where, boolean twoLines) {
        if (!twoLines) {
            t.setMaxLines(1);
            t.setText(what + " \u00B7 " + where);
            return;
        }
        SpannableString s = new SpannableString(what + "\n" + where);
        s.setSpan(new RelativeSizeSpan(0.86f), what.length() + 1, s.length(), 0);
        s.setSpan(new ForegroundColorSpan(0xFFBDBDBD), what.length() + 1, s.length(), 0);
        t.setMaxLines(2);
        t.setText(s);
    }

    private static TextView link(Activity a, String what, String where) {
        TextView t = button(a, "", 12.5f, 0x22000000, 0x99FFFFFF, 0xFFE6E6E6);
        t.setPadding(dp(a, 6), 0, dp(a, 6), 0);
        words(t, what, where, true);
        return t;
    }

    /** Buttons side by side, all as wide as each other. */
    private static LinearLayout row(Activity a, int height, View... buttons) {
        LinearLayout row = new LinearLayout(a);
        row.setBaselineAligned(false);      // buttons with one line and with two stand level
        for (int i = 0; i < buttons.length; i++) {
            if (buttons[i].getParent() instanceof ViewGroup) ((ViewGroup) buttons[i].getParent()).removeView(buttons[i]);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(a, height), 1);
            if (i > 0) p.leftMargin = dp(a, 4);
            if (i < buttons.length - 1) p.rightMargin = dp(a, 4);
            row.addView(buttons[i], p);
        }
        return row;
    }

    private static LinearLayout.LayoutParams under(Activity a, int height, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                height < 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : dp(a, height));
        lp.topMargin = dp(a, gap);
        return lp;
    }

    /** Opens a page the way the device likes best: a store page in the store app if there is one. */
    static void openAny(Activity a, String url) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            open(a, url);
        }
    }

    /** Opens a web page in the default browser (not in an app that has claimed the address). */
    static void open(Activity a, String url) {
        Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            Intent browser = new Intent(view);
            browser.setSelector(new Intent(Intent.ACTION_VIEW, Uri.parse("http://")).addCategory(Intent.CATEGORY_BROWSABLE));
            a.startActivity(browser);
        } catch (Exception e) {
            try {
                a.startActivity(view);
            } catch (Exception e2) {
                Toast.makeText(a, "No browser to open " + url, Toast.LENGTH_LONG).show();
            }
        }
    }

    /** The start screen's music, as the screen needs it. */
    interface Sound {
        /** The button with the speaker: music on or off. */
        void toggle();

        /** The button with the track's name: on to another one. */
        void next();

        /** The button "Shuffle" / "In order": whether the tracks play by chance or one after the other. */
        void order();

        /** The button "Climb with music": whether the music goes on after Begin. */
        void stay();

        /** The button "Change album". */
        void album();

        /** The button "Choose your climbing coach". */
        void coach();

        /** The button "Wall": which wall you are climbing on. */
        void wall();
    }

    private static java.lang.ref.WeakReference<TextView> wallButton;
    private static String wallNow = "";

    /** Shows on its button which wall is chosen. */
    static void wall(String name) {
        wallNow = name;
        TextView t = wallButton == null ? null : wallButton.get();
        if (t == null) return;
        words(t, "Wall  \u25BE", name, true);
        t.setContentDescription("Your wall is " + name + ": tap to choose another");
    }

    private static java.lang.ref.WeakReference<TextView> muteButton, trackButton, stayButton, albumButton, coachButton, orderButton;
    private static boolean orderNow;

    /** Shows on its button whether the tracks play in order or shuffled. */
    static void order(boolean inOrder) {
        orderNow = inOrder;
        TextView t = orderButton == null ? null : orderButton.get();
        if (t == null) return;
        t.setText(inOrder ? "\uD83D\uDD01 In order" : "\uD83D\uDD00 Shuffle");
        t.setContentDescription(inOrder ? "The tracks play in order: tap to shuffle them" : "The tracks are shuffled: tap to play them in order");
    }

    private static boolean twoLines = true;
    private static String albumNow = "", coachNow = "";

    private static java.lang.ref.WeakReference<TextView> newerNote;
    private static String newerNow = "";

    /** Shows that a newer version of the app is out ("" when none is known): a note that opens the page it is downloaded from. */
    static void newer(String version) {
        newerNow = version == null ? "" : version;
        TextView t = newerNote == null ? null : newerNote.get();
        if (t == null) return;
        t.setText("\u2191  Version " + newerNow + " is out \u00B7 tap to get it");
        t.setVisibility(newerNow.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Shows which coach is chosen ("" for none) on its button. */
    static void coach(String name) {
        coachNow = name == null ? "" : name;
        musicWords();
    }

    private static boolean stayNow;

    /** The words of the two buttons under the track: on two lines where they have a row of their own, else on one. */
    private static void musicWords() {
        TextView album = albumButton == null ? null : albumButton.get(), keep = stayButton == null ? null : stayButton.get();
        TextView co = coachButton == null ? null : coachButton.get();
        if (co != null) {
            co.setText(!coachNow.isEmpty() ? "Coach: " + coachNow + "  \u25BE" : twoLines ? "Choose your climbing coach" : "Choose coach  \u25BE");
            co.setContentDescription(coachNow.isEmpty() ? "Choose your climbing coach" : "Your coach is " + coachNow + ": tap to choose another, or none");
        }
        if (album != null) {
            if (twoLines) words(album, "Change album", albumNow, true);
            else {
                album.setMaxLines(1);
                album.setText("Album: " + albumNow + "  \u25BE");
            }
            album.setContentDescription("Change album: now " + albumNow);
        }
        if (keep != null) {
            if (twoLines) words(keep, "Climb with music", stayNow ? "on  \u2713" : "off", true);
            else {
                keep.setMaxLines(1);
                keep.setText("Climb with music" + (stayNow ? "  \u2713" : ": off"));
            }
            keep.setTextColor(stayNow ? Color.WHITE : 0xFFBDBDBD);
            keep.setContentDescription(stayNow ? "The music keeps playing while you climb: tap to have it stop when you press Begin"
                    : "The music stops when you press Begin: tap to keep it playing while you climb");
        }
    }

    /** Shows whether the music is on, what is playing, whether it goes on while you climb, and the album. */
    static void music(View screen, boolean on, String playing, boolean stay, String album) {
        if (screen == null) return;
        albumNow = album;
        stayNow = stay;
        // Kept here: they are put into the screen only once its size is known, so a search of the screen misses them.
        View mute = muteButton == null ? null : muteButton.get(), track = trackButton == null ? null : trackButton.get();
        if (mute instanceof TextView) {
            ((TextView) mute).setText(on ? "\uD83D\uDD0A" : "\uD83D\uDD07");
            mute.setContentDescription(on ? "Music is on: tap to mute it" : "Music is off: tap to turn it on");
        }
        if (track instanceof TextView) ((TextView) track).setText(playing);
        musicWords();
    }

    /** The three small buttons share a row: their words shrink to fit rather than being cut off. */
    private static void fit(Activity a, TextView t) {
        t.setPadding(dp(a, 5), 0, dp(a, 5), 0);
        t.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, TypedValue.COMPLEX_UNIT_SP);
    }

    /** Builds the screen. begin runs when Begin is pressed, guide starts the long walkthrough. */
    static View build(final Activity a, String version, boolean homeWall, final Runnable begin, final Runnable setup, final Runnable tour,
                      final Runnable guide, final Sound sound) {
        final LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        final FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        final Backdrop back = new Backdrop(a);
        // On a screen too low for all of it the buttons scroll.
        final ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView title = new TextView(a), sub = new TextView(a), from = new TextView(a), not = new TextView(a);
        title.setText("Board Lights");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(dp(a, 4), 0, dp(a, 1), Color.BLACK);
        sub.setText("MoonBoard lights and problems" + (homeWall ? " for the home wall" : "") + (version.isEmpty() ? "" : "\n" + version));
        sub.setTextColor(0xFFD8D8D8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        sub.setShadowLayer(dp(a, 3), 0, dp(a, 1), Color.BLACK);
        from.setText("The original MoonBoard, by Moon Climbing");
        from.setTextColor(0xFFC8C8C8);
        from.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        from.setGravity(Gravity.CENTER);
        from.setShadowLayer(dp(a, 3), 0, dp(a, 1), Color.BLACK);
        not.setText(NOT_MOONBOARD);
        not.setTextColor(0xFFB4B4B4);
        not.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        not.setGravity(Gravity.CENTER);

        final TextView newer = button(a, "", 13.5f, 0xE62E7D32, 0xFFA5D6A7, Color.WHITE);
        newer.setTag("newer");
        newer.setOnClickListener(v -> open(a, Latest.PAGE));
        newerNote = new java.lang.ref.WeakReference<>(newer);
        newer(newerNow);
        final TextView tube = button(a, "\u25B6  Real World Climbing on YouTube", 16, 0x33FFFFFF, Color.WHITE, Color.WHITE);
        tube.setOnClickListener(v -> open(a, YOUTUBE));
        final TextView pi = link(a, "Pi LED code", "GitHub"), app = link(a, "Board Lights", "GitHub");
        pi.setOnClickListener(v -> open(a, PI_REPO));
        app.setOnClickListener(v -> open(a, APP_REPO));
        final TextView play = link(a, "MoonBoard app", "Google Play"), apple = link(a, "MoonBoard app", "App Store");
        play.setOnClickListener(v -> openAny(a, PLAY));
        apple.setOnClickListener(v -> openAny(a, APP_STORE));
        final TextView club = link(a, "Community", "moonboard.com"), shop = link(a, "Shop", "moonclimbing.com");
        club.setOnClickListener(v -> open(a, COMMUNITY));
        shop.setOnClickListener(v -> open(a, SHOP));
        final TextView go = button(a, "Begin", 20, ORANGE, 0, 0xFF1A1A1A);
        go.setOnClickListener(v -> begin.run());
        go.setTag("begin");
        final TextView set = button(a, "\u2699 Set up", 15, 0x33FFFFFF, Color.WHITE, Color.WHITE);
        set.setOnClickListener(v -> setup.run());
        set.setTag("setup");
        final TextView learn = button(a, "? Tutorial", 15, 0x33FFFFFF, Color.WHITE, Color.WHITE);
        learn.setOnClickListener(v -> tour.run());
        // The long one, where you do the tapping yourself.
        final TextView walk = button(a, "Walkthrough", 15, 0x33FFFFFF, Color.WHITE, Color.WHITE);
        walk.setOnClickListener(v -> guide.run());
        walk.setTag("guide");
        walk.setContentDescription("Walkthrough: try every part of the app yourself");
        fit(a, set);
        fit(a, learn);
        fit(a, walk);
        // The music: a button to mute it, and the track's name, which goes on to the next one.
        final TextView mute = button(a, "\uD83D\uDD0A", 16, 0x33000000, 0x99FFFFFF, Color.WHITE);
        mute.setTag("mute");
        mute.setOnClickListener(v -> sound.toggle());
        final TextView track = button(a, "", 12.5f, 0x33000000, 0x99FFFFFF, 0xFFE6E6E6);
        track.setTag("track");
        muteButton = new java.lang.ref.WeakReference<>(mute);
        trackButton = new java.lang.ref.WeakReference<>(track);
        track.setOnClickListener(v -> sound.next());
        // Whether the tracks come in the album's order or shuffled.
        final TextView order = button(a, "", 12.5f, 0x33000000, 0x99FFFFFF, 0xFFE6E6E6);
        order.setTag("order");
        orderButton = new java.lang.ref.WeakReference<>(order);
        order.setOnClickListener(v -> sound.order());
        order(orderNow);
        // Whether the music goes on after Begin, while you climb.
        final TextView stay = button(a, "Climb with music: off", 12.5f, 0x33000000, 0x99FFFFFF, 0xFFBDBDBD);
        stay.setTag("stay");
        stayButton = new java.lang.ref.WeakReference<>(stay);
        stay.setOnClickListener(v -> sound.stay());
        // Which album plays: the first one, until another is chosen here.
        final TextView album = button(a, "Change album", 12.5f, 0x33000000, 0x99FFFFFF, 0xFFE6E6E6);
        album.setTag("album");
        albumButton = new java.lang.ref.WeakReference<>(album);
        album.setOnClickListener(v -> sound.album());
        // A coach: a cartoon climber that stands on the screen, cheers, and climbs the beta.
        final TextView coach = button(a, "Choose your climbing coach", 12.5f, 0x33000000, 0x99FFFFFF, 0xFFE6E6E6);
        coach.setTag("coach");
        coachButton = new java.lang.ref.WeakReference<>(coach);
        coach.setOnClickListener(v -> sound.coach());
        // Which wall: this is the one place where it is chosen.
        final TextView wall = button(a, "", 16, 0x33F2A33A, ORANGE, Color.WHITE);
        wall.setTag("wall");
        wallButton = new java.lang.ref.WeakReference<>(wall);
        wall.setOnClickListener(v -> sound.wall());
        fit(a, wall);
        wall(wallNow);
        for (TextView t : new TextView[]{track, order, stay, album, coach}) {
            t.setPadding(dp(a, 5), 0, dp(a, 5), 0);
            t.setMaxLines(1);
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1, TypedValue.COMPLEX_UNIT_SP);
        }
        final LinearLayout tune = new LinearLayout(a), tune2 = new LinearLayout(a);
        final Videos videos = new Videos(a);

        FrameLayout all = new FrameLayout(a) {
            private int shape = -1;             // 0 upright, 1 upright with room across, 2 wide

            /** Upright: one column under the picture. Wide: a low strip, the picture above it. */
            private void arrange(boolean wide, boolean roomy) {
                col.removeAllViews();
                // The music's buttons: one row on a wide screen, else the album and "Climb with music" in a row of their own.
                tune.removeAllViews();
                tune2.removeAllViews();
                twoLines = !wide;
                View[] first = wide ? new View[]{mute, track, order, album, stay, coach} : new View[]{mute, track, order};
                float[] share = {0, 1.25f, 0.62f, 1.2f, 1, 1};
                for (int i = 0; i < first.length; i++) {
                    if (first[i].getParent() instanceof ViewGroup) ((ViewGroup) first[i].getParent()).removeView(first[i]);
                    // On a narrow screen the speaker's button is smaller, so the words beside it have room.
                    LinearLayout.LayoutParams p = i == 0 ? new LinearLayout.LayoutParams(dp(a, !wide && !roomy ? 42 : 54), ViewGroup.LayoutParams.MATCH_PARENT)
                            : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, share[i]);
                    if (i > 0) p.leftMargin = dp(a, 8);
                    tune.addView(first[i], p);
                }
                if (!wide) {
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f);
                    tune2.addView(album, p);
                    p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    p.leftMargin = dp(a, 8);
                    tune2.addView(stay, p);
                }
                musicWords();
                words(pi, "Pi LED code", "GitHub", wide);
                words(app, "Board Lights", "GitHub", wide);
                tube.setMaxLines(1);
                tube.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                tube.setText("\u25B6  Real World Climbing on YouTube");
                if (wide) {
                    col.setPadding(dp(a, 14), dp(a, 6), dp(a, 14), dp(a, 6));
                    col.addView(newer, under(a, 30, 0));
                    col.addView(videos, under(a, -1, 0));
                    col.addView(row(a, 42, pi, app, play, apple, club, shop), under(a, -1, 6));
                    col.addView(tune, under(a, 32, 6));
                    words(tube, "\u25B6  Real World Climbing", "on YouTube", true);
                    tube.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    LinearLayout low = row(a, 48, row(a, 48, set, learn, walk), tube, wall, go);
                    float[] part = {1.4f, 0.95f, 0.95f, 0.8f};      // three buttons in the first
                    for (int i = 0; i < part.length; i++) ((LinearLayout.LayoutParams) low.getChildAt(i).getLayoutParams()).weight = part[i];
                    col.addView(low, under(a, -1, 6));
                    col.addView(not, under(a, -1, 5));
                    return;
                }
                // Not wider than a hand: on a tablet the buttons sit in the middle. Kept close
                // together, so the column stays under the name on the picture.
                col.setPadding(dp(a, 20), dp(a, 10), dp(a, 20), dp(a, 12));
                col.addView(title);
                // On a tablet these words can come to lie on the letters of the picture: a dark ground keeps them readable.
                GradientDrawable ground = new GradientDrawable();
                ground.setColor(roomy ? 0xB0000000 : 0);
                ground.setCornerRadius(dp(a, 8));
                sub.setBackground(ground);
                sub.setPadding(dp(a, 10), dp(a, roomy ? 2 : 0), dp(a, 10), dp(a, roomy ? 3 : 0));
                LinearLayout.LayoutParams words = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                words.gravity = Gravity.CENTER_HORIZONTAL;
                col.addView(sub, words);
                col.addView(newer, under(a, 34, 6));
                col.addView(row(a, 44, tube), under(a, -1, 10));
                col.addView(videos, under(a, -1, 8));
                col.addView(row(a, 36, pi, app), under(a, -1, 8));
                col.addView(from, under(a, -1, 8));
                col.addView(row(a, 40, play, apple), under(a, -1, 5));
                col.addView(row(a, 40, club, shop), under(a, -1, 6));
                col.addView(tune, under(a, 36, 8));
                col.addView(tune2, under(a, 40, 6));
                col.addView(row(a, 36, coach), under(a, -1, 6));
                col.addView(row(a, roomy ? 48 : 44, set, learn, walk), under(a, -1, 8));
                col.addView(row(a, 56, wall, go), under(a, -1, 8));
                col.addView(not, under(a, -1, 7));
            }

            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
                // A wide screen is nearly all picture, and the picture has its own name on it.
                boolean wide = w > h * 1.2f, roomy = w >= dp(a, 440);
                int now = wide ? 2 : roomy ? 1 : 0;
                if (shape != now) {
                    shape = now;
                    arrange(wide, roomy);
                }
                // Smaller pictures where the height is short: the buttons come first.
                float high = h / a.getResources().getDisplayMetrics().density;
                videos.shape(wide ? (high < 420 ? 3 : 2) : (high < 840 ? 1 : 0));
                cl.width = Math.min(w, dp(a, wide ? 920 : 460));
                super.onMeasure(wSpec, hSpec);
                back.strip(wide ? scroll.getMeasuredHeight() : 0);
            }
        };
        all.setClickable(true);                 // nothing behind it is touched
        all.setBackgroundColor(Color.BLACK);
        all.addView(back, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        all.setTag(back);
        all.addView(scroll, cl);
        return all;
    }

    /** Lets go of the picture once the screen is closed. */
    static void release(View screen) {
        if (screen != null && screen.getTag() instanceof Backdrop) ((Backdrop) screen.getTag()).release();
    }
}
