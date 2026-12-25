package local.boardlights;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The chosen coach on the screen: a figure that stands where nothing else is, walks to another
 * such place now and then, and says something in a speech bubble (Coach.Talk). It lies over
 * the whole screen and takes no touches: what is under it is used as before.
 *
 * Where it stands: every few moments the screen's buttons, texts, rows and the board are
 * measured, and the figure takes a place none of them covers, the nearest to the lower right
 * corner first. Where everything is covered it stands in that corner, faint.
 *
 * While the coach climbs a problem's beta on the board (BoardView), only the speech bubble is
 * drawn here, at the climber's head.
 */
final class CoachLayer extends View {
    /** Draws a coach on a canvas. */
    static final class CanvasPen implements Coach.Pen {
        Canvas canvas;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        @Override
        public void line(float x1, float y1, float x2, float y2, float width, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(width);
            paint.setColor(color);
            canvas.drawLine(x1, y1, x2, y2, paint);
        }

        @Override
        public void dot(float x, float y, float r, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawCircle(x, y, r, paint);
        }

        @Override
        public void shape(float[] xy, int n, int color) {
            path.rewind();
            path.moveTo(xy[0], xy[1]);
            for (int i = 1; i < n; i++) path.lineTo(xy[2 * i], xy[2 * i + 1]);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawPath(path, paint);
        }
    }

    /** Where the climbing coach's head is, in the window; false when no coach is on the wall. */
    interface Wall {
        boolean head(float[] xy);
    }

    private static final int FAINT = 96;
    static boolean DEBUG;
    private final float dp;
    private final CanvasPen pen = new CanvasPen();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint words = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path tail = new Path();
    private final RectF box = new RectF();
    private final Random chance = new Random();
    private final Coach.Talk talk = new Coach.Talk(System.nanoTime());
    private final long born = SystemClock.uptimeMillis();
    private final List<Rect> taken = new ArrayList<>();
    private final List<float[]> free = new ArrayList<>();
    private final float[] head = new float[2];
    private final int[] place = new int[2];

    private Coach coach;
    private View scene;
    private Wall wall;
    private float x, y, toX, toY;
    private boolean placed, faint, walking;
    private long scanned, walkAt, cheerUntil, moved = born;
    private StaticLayout bubble;
    private String bubbleWords;
    private int bubbleWide;
    // A test's picture: the words to show and the moment, instead of the clock's.
    private String fixedWords;
    private boolean fixed;

    CoachLayer(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        words.setColor(0xFF141414);
        words.setTextSize(15 * c.getResources().getDisplayMetrics().scaledDensity);
        words.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Another coach, or none. The new one says something at once. */
    void coach(Coach c, boolean greet) {
        if (c == coach) return;
        coach = c;
        long now = SystemClock.uptimeMillis();
        talk.coach(c, now);
        if (c != null && greet) talk.say(now);
        placed = false;
        walking = false;
        setVisibility(c == null ? GONE : VISIBLE);
        invalidate();
    }

    Coach coach() {
        return coach;
    }

    /** The screen the coach stands on: its buttons and texts are what it keeps off. */
    void scene(View v) {
        if (scene == v) return;
        scene = v;
        scanned = 0;
        invalidate();
    }

    void wall(Wall w) {
        wall = w;
    }

    /** A send was logged: both arms go up, with a line. */
    void cheer() {
        if (coach == null) return;
        long now = SystemClock.uptimeMillis();
        talk.say(now);
        cheerUntil = now + 2600;
        invalidate();
    }

    /** For a test's picture: these words in the bubble, and the figure standing still. */
    void fix(String say) {
        fixed = true;
        fixedWords = say;
    }

    /** Smaller where the full size finds no room: the sizes that are tried, largest first. */
    private static final float[] SIZES = {1f, 0.86f, 0.74f, 0.64f};
    private float size = 1f;

    private float scale() {
        // The tallest coach is a fifth of the screen high, or less where that leaves it no room.
        return Math.min(getHeight(), getWidth() * 1.6f) * 0.2f / 186f * size;
    }

    private float wide() {
        return coach.cm * 0.46f * scale();
    }

    private float high() {
        return (coach.cm + 9) * scale();
    }

    // ---- what is on the screen

    private void collect(View v, int left, int top, Rect clip) {
        if (v == this || v.getVisibility() != VISIBLE || v.getAlpha() < 0.1f) return;
        int l = left + v.getLeft() + (int) v.getTranslationX(), t = top + v.getTop() + (int) v.getTranslationY();
        Rect r = new Rect(l, t, l + v.getWidth(), t + v.getHeight());
        if (!r.intersect(clip)) return;
        if (v instanceof BoardView) {
            // Only where the board is drawn: beside it the view is empty.
            RectF drawn = new RectF();
            if (!((BoardView) v).drawn(drawn)) return;
            Rect b = new Rect(l + (int) drawn.left, t + (int) drawn.top, l + (int) drawn.right, t + (int) drawn.bottom);
            if (b.intersect(r)) taken.add(b);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collect(g.getChildAt(i), l - g.getScrollX(), t - g.getScrollY(), r);
            return;
        }
        if (v.getClass() == View.class && v.getBackground() == null) return;       // a gap
        // A picture behind everything is not in the way.
        if ((long) r.width() * r.height() > 0.8 * getWidth() * getHeight()) return;
        if (r.width() < 3 || r.height() < 3) return;
        if (DEBUG) android.util.Log.i("BoardLights", "coach sees " + v.getClass().getSimpleName() + " " + r.toShortString()
                + (v instanceof android.widget.TextView ? " \"" + ((android.widget.TextView) v).getText() + "\"" : ""));
        taken.add(r);
    }

    private float covered(float l, float t, float r, float b) {
        float sum = 0;
        for (int i = 0; i < taken.size(); i++) {
            Rect k = taken.get(i);
            float w = Math.min(r, k.right) - Math.max(l, k.left), h = Math.min(b, k.bottom) - Math.max(t, k.top);
            if (w > 0 && h > 0) sum += w * h;
        }
        return sum / ((r - l) * (b - t));
    }

    /** Measures the screen and lists the places where the figure covers nothing: the nearest to the lower right first. */
    private void scan() {
        taken.clear();
        free.clear();
        int w = getWidth(), h = getHeight();
        if (scene != null && w > 0 && h > 0) collect(scene, -scene.getLeft(), -scene.getTop(), new Rect(0, 0, w, h));
        float edge = 5 * dp;
        for (float tried : SIZES) {
            size = tried;
            float fw = wide(), fh = high();
            for (float fy = h - edge; fy - fh >= edge; fy -= fh / 5) {
                for (float fx = w - edge - fw / 2; fx - fw / 2 >= edge; fx -= fw / 4) {
                    if (covered(fx - fw / 2, fy - fh, fx + fw / 2, fy) <= 0.015f) free.add(new float[]{fx, fy});
                }
            }
            if (!free.isEmpty()) return;
        }
    }

    private boolean freeAt(float fx, float fy) {
        float fw = wide(), fh = high();
        return covered(fx - fw / 2, fy - fh, fx + fw / 2, fy) <= 0.015f;
    }

    /** Stands, walks, or goes to the corner, as the screen is now. */
    private void move(long now) {
        float edge = 5 * dp;
        boolean first = !placed;
        if (first || now - scanned > 1500) {
            scanned = now;
            scan();
            float fw = wide(), fh = high();
            boolean lost = first || (!walking && !faint && !freeAt(x, y)) || (walking && !freeAt(toX, toY)) || (faint && !free.isEmpty());
            if (lost) {
                if (free.isEmpty()) {
                    faint = true;
                    toX = getWidth() - edge - fw / 2;
                    toY = getHeight() - edge;
                } else {
                    faint = false;
                    // The nearest free place to where it is; on a new screen the one nearest the lower right.
                    float[] to = free.get(0);
                    if (!first) {
                        float best = Float.MAX_VALUE;
                        for (float[] f : free) {
                            float d = Math.abs(f[0] - x) + 2 * Math.abs(f[1] - y);
                            if (d < best) {
                                best = d;
                                to = f;
                            }
                        }
                    }
                    toX = to[0];
                    toY = to[1];
                }
                if (first) {
                    x = toX;
                    y = toY;
                    placed = true;
                    walking = false;
                } else {
                    walking = true;
                }
                walkAt = now + 22000 + chance.nextInt(26000);
            } else if (!walking && !faint && now >= walkAt && free.size() > 1) {
                // Time to stretch the legs: another free place, not right beside this one.
                List<float[]> far = new ArrayList<>();
                for (float[] f : free) if (Math.abs(f[0] - x) > fw || Math.abs(f[1] - y) > fh * 0.5f) far.add(f);
                if (!far.isEmpty()) {
                    float[] to = far.get(chance.nextInt(far.size()));
                    toX = to[0];
                    toY = to[1];
                    walking = true;
                }
                walkAt = now + 22000 + chance.nextInt(26000);
            }
        }
        float dt = Math.min(0.2f, (now - moved) / 1000f);
        moved = now;
        if (walking) {
            float dx = toX - x, dy = toY - y, d = (float) Math.sqrt(dx * dx + dy * dy), step = high() * 0.75f * dt;
            if (d <= step || d < 1) {
                x = toX;
                y = toY;
                walking = false;
            } else {
                x += dx / d * step;
                y += dy / d * step;
            }
        }
    }

    // ---- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        if (coach == null || getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        paint(canvas, now);
        // It moves: the next picture follows.
        if (!fixed) postInvalidateDelayed(walking || bubbleWords != null || now < cheerUntil ? 33 : 80);
    }

    private void paint(Canvas canvas, long now) {
        String say = fixed ? fixedWords : talk.now(now);
        float t = fixed ? 1.3f : (now - born) / 1000f, s = scale();
        boolean climbing = wall != null && wall.head(head);
        if (climbing) {
            getLocationInWindow(place);
            if (say != null) bubble(canvas, say, head[0] - place[0], head[1] - place[1]);
            else bubbleWords = null;
            return;
        }
        move(now);
        int mood = now < cheerUntil || Coach.Talk.shout(say) ? 2 : say != null ? 1 : 0;
        float dx = toX - x;
        Coach.Pose pose = coach.stand(t, walking ? 0 : mood, walking ? (Math.abs(dx) < 2 ? 1 : Math.signum(dx)) : 0);
        if (walking && say != null) pose.mouth = 1;
        pen.canvas = canvas;
        int layer = faint ? canvas.saveLayerAlpha(x - wide(), y - high() * 1.35f, x + wide(), y + 4 * dp, FAINT) : -1;
        // A shadow under the feet, so that it stands on something.
        fill.setColor(0x38000000);
        box.set(x - wide() * 0.42f, y - 3.5f * s, x + wide() * 0.42f, y + 3.5f * s);
        canvas.drawOval(box, fill);
        coach.draw(pen, pose, x, y, s);
        if (layer >= 0) canvas.restoreToCount(layer);
        if (say != null) bubble(canvas, say, x + pose.x[Coach.HEAD] * s, y + (pose.y[Coach.HEAD] - coach.headRy * 1.5f) * s - (mood == 2 ? coach.arm * 0.5f * s : 0));
        else bubbleWords = null;
    }

    /** The speech bubble, its point at (px, py). It stays on the screen. */
    private void bubble(Canvas canvas, String say, float px, float py) {
        int most = (int) Math.min(getWidth() - 16 * dp, 230 * dp);
        if (most < 40) return;
        if (!say.equals(bubbleWords) || bubbleWide != most) {
            int need = (int) Math.ceil(Math.min(most, Layout.getDesiredWidth(say, words) + 1));
            bubble = new StaticLayout(say, words, need, Layout.Alignment.ALIGN_CENTER, 1.05f, 0, false);
            bubbleWords = say;
            bubbleWide = most;
        }
        float padX = 11 * dp, padY = 7 * dp, w = bubble.getWidth() + 2 * padX, h = bubble.getHeight() + 2 * padY, point = 9 * dp;
        float l = Math.max(4 * dp, Math.min(getWidth() - 4 * dp - w, px - w / 2));
        float top = py - point - h;
        boolean under = top < 4 * dp;
        if (under) top = Math.min(getHeight() - 4 * dp - h, py + coach.headRy * 3.4f * scale() + point);
        box.set(l, top, l + w, top + h);
        float tx = Math.max(l + 14 * dp, Math.min(l + w - 14 * dp, px));
        for (int pass = 0; pass < 2; pass++) {
            // An outline first, then the white inside.
            float grow = pass == 0 ? 1.6f * dp : 0;
            fill.setColor(pass == 0 ? 0xFF1E1E1E : 0xFFFFFFFF);
            box.set(l - grow, top - grow, l + w + grow, top + h + grow);
            canvas.drawRoundRect(box, 13 * dp + grow, 13 * dp + grow, fill);
            tail.rewind();
            float base = under ? top + grow : top + h - grow, tip = under ? top - point - grow * 1.6f : top + h + point + grow * 1.6f;
            tail.moveTo(tx - 7 * dp - grow, base);
            tail.lineTo(tx + 7 * dp + grow, base);
            tail.lineTo(tx + (px > tx ? 3 : -3) * dp, tip);
            tail.close();
            canvas.drawPath(tail, fill);
        }
        canvas.save();
        canvas.translate(l + padX, top + padY);
        bubble.draw(canvas);
        canvas.restore();
    }

    /** A test's picture: the layer as it would lie over this screen of this size. */
    void drawFor(Canvas canvas, View over, int w, int h) {
        if (coach == null) return;
        View was = scene;
        scene = over;
        layout(0, 0, w, h);
        placed = false;
        paint(canvas, SystemClock.uptimeMillis());
        android.util.Log.i("BoardLights", "coach " + coach.name + " at " + (int) x + "," + (int) y + " of " + w + "x" + h + (faint ? " faint" : " free")
                + ", free places " + free.size() + ", things on the screen " + taken.size() + (bubbleWords == null ? "" : ", says " + bubbleWords));
        scene = was;
        placed = false;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            moved = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        placed = false;
    }
}
