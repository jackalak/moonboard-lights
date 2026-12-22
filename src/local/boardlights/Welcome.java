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
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;

/**
 * The screen the app opens on: the Real World Climbing picture, a button to its YouTube channel,
 * two smaller ones to the GitHub pages of the Pi's LED program and of this app, and Begin.
 */
final class Welcome {
    static final String YOUTUBE = "https://www.youtube.com/@RealWorldClimbing";
    static final String PI_REPO = "https://github.com/jackalak/moonboard-pi";
    static final String APP_REPO = "https://github.com/jackalak/moonboard-lights";
    private static final int ORANGE = 0xFFF2A33A;

    private Welcome() {
    }

    /** The picture: across the top, as much of it as fits, fading into black where the buttons are. */
    private static final class Backdrop extends View {
        private Bitmap picture;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), fade = new Paint();
        private final RectF to = new RectF();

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

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(Color.BLACK);
            if (picture == null || picture.isRecycled() || w == 0 || h == 0) return;
            float pw = picture.getWidth(), ph = picture.getHeight();
            // At least the whole width; on an upright screen closer in, up to where the two
            // boards and the name (the middle 64% of the picture) just fill the width, as long
            // as the picture takes no more than six tenths of the height. A wide screen is filled.
            float whole = w / pw, close = w / (0.64f * pw), tall = 0.6f * h / ph;
            float scale = Math.max(whole, Math.min(close, tall));
            if (w > h * 1.2f) scale = Math.max(whole, h / ph);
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

    /** Builds the screen. begin runs when Begin is pressed. */
    static View build(final Activity a, String version, final Runnable begin) {
        final LinearLayout col = new LinearLayout(a);
        final FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        // Not wider than a hand: on a tablet the buttons sit in the middle.
        final int max = dp(a, 460);
        final TextView title = new TextView(a), sub = new TextView(a);
        FrameLayout all = new FrameLayout(a) {
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                int w = MeasureSpec.getSize(wSpec), h = MeasureSpec.getSize(hSpec);
                cl.width = Math.min(w, max);
                // A wide screen is all picture, and the picture has its own name on it.
                int show = w > h * 1.2f ? View.GONE : View.VISIBLE;
                title.setVisibility(show);
                sub.setVisibility(show);
                super.onMeasure(wSpec, hSpec);
            }
        };
        all.setClickable(true);                 // nothing behind it is touched
        all.setBackgroundColor(Color.BLACK);
        final Backdrop back = new Backdrop(a);
        all.addView(back, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        all.setTag(back);

        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(a, 20), dp(a, 12), dp(a, 20), dp(a, 22));
        all.addView(col, cl);

        title.setText("Board Lights");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setShadowLayer(dp(a, 4), 0, dp(a, 1), Color.BLACK);
        col.addView(title);
        sub.setText("MoonBoard lights and problems for the home wall" + (version.isEmpty() ? "" : "\n" + version));
        sub.setTextColor(0xFFD8D8D8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        sub.setShadowLayer(dp(a, 3), 0, dp(a, 1), Color.BLACK);
        col.addView(sub);

        TextView tube = button(a, "\u25B6  Real World Climbing on YouTube", 16, 0x33FFFFFF, Color.WHITE, Color.WHITE);
        tube.setOnClickListener(v -> open(a, YOUTUBE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 50));
        lp.topMargin = dp(a, 16);
        col.addView(tube, lp);

        LinearLayout row = new LinearLayout(a);
        TextView pi = button(a, "Pi LED code \u00B7 GitHub", 12.5f, 0x22000000, 0x99FFFFFF, 0xFFE6E6E6);
        pi.setOnClickListener(v -> open(a, PI_REPO));
        TextView app = button(a, "Board Lights \u00B7 GitHub", 12.5f, 0x22000000, 0x99FFFFFF, 0xFFE6E6E6);
        app.setOnClickListener(v -> open(a, APP_REPO));
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(a, 38), 1);
        half.rightMargin = dp(a, 5);
        row.addView(pi, half);
        half = new LinearLayout.LayoutParams(0, dp(a, 38), 1);
        half.leftMargin = dp(a, 5);
        row.addView(app, half);
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, 10);
        col.addView(row, lp);

        TextView go = button(a, "Begin", 20, ORANGE, 0, 0xFF1A1A1A);
        go.setOnClickListener(v -> begin.run());
        lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 58));
        lp.topMargin = dp(a, 20);
        col.addView(go, lp);
        return all;
    }

    /** Lets go of the picture once the screen is closed. */
    static void release(View screen) {
        if (screen != null && screen.getTag() instanceof Backdrop) ((Backdrop) screen.getTag()).release();
    }
}
