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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The chosen coach on the screen: a figure that stands where nothing else is and says
 * something in a speech bubble (Coach.Talk). Every few seconds it does something: it walks to
 * another free place, cheers, stretches, shakes out an arm, goes through the hand moves of the
 * climb that is up (standing, with its back to us), or walks to the board and climbs up its
 * side, waves and comes back. It lies over the whole screen and takes no touches of its own:
 * what is under it is used as before.
 *
 * A finger that stays on the coach picks it up (MainActivity hands every touch to touch()
 * first): it goes along with the finger and stays where it is put down. There it keeps to its
 * place; five minutes later it walks to the board, climbs its side and walks back. When the
 * screen shows something else (home()), it is back at its usual place.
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
        /**
         * Above 0, everything is drawn in one dark colour and this much larger all round. Drawn like that first and
         * then as it is, a coach has a thin dark edge: skin and light clothes hardly show on plywood without one.
         */
        float edge;
        private static final int EDGE = 0xFF2B211A;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        @Override
        public void line(float x1, float y1, float x2, float y2, float width, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(width + 2 * edge);
            paint.setColor(edge > 0 ? EDGE : color);
            canvas.drawLine(x1, y1, x2, y2, paint);
        }

        @Override
        public void dot(float x, float y, float r, int color) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(edge > 0 ? EDGE : color);
            canvas.drawCircle(x, y, r + edge, paint);
        }

        @Override
        public void shape(float[] xy, int n, int color) {
            path.rewind();
            path.moveTo(xy[0], xy[1]);
            for (int i = 1; i < n; i++) path.lineTo(xy[2 * i], xy[2 * i + 1]);
            path.close();
            paint.setStyle(edge > 0 ? Paint.Style.FILL_AND_STROKE : Paint.Style.FILL);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2 * edge);
            paint.setColor(edge > 0 ? EDGE : color);
            canvas.drawPath(path, paint);
        }
    }

    /** The board, for the coach that climbs on it. */
    interface Wall {
        /** Draws the climbing coach here, over everything, and says where its head is; false when no coach is on the wall. x, y: where this layer is in the window. */
        boolean climb(Canvas canvas, int x, int y, float[] head);

        /** How long that picture stays as it is, in ms. */
        int pause();
    }

    /** The climb that is up, for the coach to go through on the ground. */
    interface Climb {
        /** {hand (0 left, 1 right, 2 both), x, y} of every move in order, cm on the wall (y down); null when no climb is up or its moves are not known (yet). */
        float[][] moves();
    }

    private static final int FAINT = 96;
    static boolean DEBUG;
    // What the coach is doing when it is not just standing, or walking to another place.
    private static final int NONE = 0, CHEER = 1, STRETCH = 2, SHAKE = 3, MIME = 4, TO_WALL = 5, UP = 6, TOP = 7, DOWN = 8, BACK = 9;
    private static final String[] ACTS = {"stands", "cheers", "stretches", "shakes out", "goes through the moves", "walks to the wall", "climbs the side",
            "waves from the side", "climbs down", "walks back"};
    /** A coach that was put somewhere walks to the wall and climbs its side this long after, and again as long after that. */
    static final long TRIP_EVERY = 5 * 60_000;
    private static final long TOP_MS = 2600;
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
    private Climb climb;
    private Runnable grabbed;
    private float x, y, toX, toY;
    private boolean placed, faint, walking;
    private long scanned, cheerUntil, moved = born;
    // What it is doing, since when and until when; when the next thing begins; what the last was (an index of the choices).
    private int act, lastChoice = -1;
    private long actSince, actUntil, nextAct;
    // The climb's moves as they were last told, the ones being gone through, and whether a new climb waits to be gone through.
    private float[][] seen, miming;
    private boolean mimeDue;
    // The board on the screen, as the last look found it: its panel, and what of its view is to be seen.
    private final RectF panel = new RectF(), panelIn = new RectF();
    private final Rect clip = new Rect();
    private boolean wallSeen;
    // The climb up the board's side: the edge and the floor (px), which side of the edge the body is, how high it is and how high it goes (cm).
    private float edgeX, floorY, rise, riseTop, homeX, homeY;
    private int out = 1;
    private boolean edgeRight;
    // Where the user put the coach, and when.
    private boolean mine, carried, down, swallow;
    private long mineAt;
    private float downX, downY, grabX, grabY;
    private final RectF hit = new RectF();
    private final int[] onScreen = new int[2];
    private boolean onWall;
    // On the start screen there is no coach. One that was chosen there says its first line when the app itself is in front.
    private boolean away, greetLater;
    private StaticLayout bubble;
    private String bubbleWords;
    private int bubbleWide;
    // A test's picture: the words to show and the moment, instead of the clock's; what it is doing, and how far through.
    private String fixedWords, fixedAct;
    private float fixedPhase;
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
        greetLater = c != null && greet && away;
        if (c != null && greet && !away) talk.say(now);
        placed = false;
        walking = false;
        mine = carried = down = false;
        act = NONE;
        nextAct = now + pause();
        setVisibility(c == null || away ? GONE : VISIBLE);
        invalidate();
    }

    /** The start screen is in front (true): no coach and no speech bubble on it. Back in the app the coach is at its usual place. */
    void away(boolean start) {
        if (start == away) return;
        away = start;
        long now = SystemClock.uptimeMillis();
        home();
        // Nothing half said, and no waiting line that is due at once.
        talk.coach(coach, now);
        bubbleWords = null;
        cheerUntil = 0;
        if (act != NONE) {
            act = NONE;
            nextAct = now + pause();
        }
        if (!away && greetLater) {
            greetLater = false;
            if (coach != null) talk.say(now);
        }
        setVisibility(coach == null || away ? GONE : VISIBLE);
    }

    Coach coach() {
        return coach;
    }

    /** The screen the coach stands on: its buttons and texts are what it keeps off. */
    void scene(View v) {
        if (scene == v) return;
        scene = v;
        home();
    }

    void wall(Wall w) {
        wall = w;
    }

    void climb(Climb c) {
        climb = c;
    }

    /** Run when a finger has picked the coach up: what was under the finger must let go of the touch. */
    void grabbed(Runnable r) {
        grabbed = r;
    }

    /** The screen shows something else now (the list, the filters, the start screen, turned round): the coach is back at its usual place. */
    void home() {
        boolean elsewhere = mine || carried || act >= TO_WALL;
        mine = carried = down = false;
        removeCallbacks(pick);
        if (act >= MIME) {
            act = NONE;
            nextAct = SystemClock.uptimeMillis() + pause();
        }
        if (elsewhere) {
            placed = false;
            walking = false;
        }
        scanned = 0;
        invalidate();
    }

    /** Whether the user has put the coach somewhere (for the tests). */
    boolean put() {
        return mine;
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

    /**
     * For a test's picture: what the coach is doing, and how far through it is. "cheer", "stretch",
     * "shake", "carried", "walk" (phase: seconds), "mime" (phase: the move, and how far through it),
     * "side" (phase: 0 to 1 up the side; more than 1 is the wave at the top), "put" (phase: where
     * it was put, across the screen, at 0.3 of its height).
     */
    void fixAct(String name, float phase) {
        fixedAct = name;
        fixedPhase = phase;
        if ("mime".equals(name) && climb != null) climb.moves();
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
            if (((BoardView) v).panel(panelIn)) {
                panel.set(l + panelIn.left, t + panelIn.top, l + panelIn.right, t + panelIn.bottom);
                this.clip.set(r);       // the field: what of the board is on the screen (not the caller's rectangle of the same name)
                wallSeen = true;
            }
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
        wallSeen = false;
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

    /** The wait before the coach does the next thing. */
    private long pause() {
        return 7000 + chance.nextInt(11000);
    }

    /** Where the foot of the board's side is that the coach climbs, as the screen is now; false when there is none to climb. */
    private boolean side(boolean keep) {
        if (!wallSeen || coach == null) return false;
        float s = scale(), need = (coach.sideOut() + coach.shoulder * 0.75f) * s, w = getWidth();
        boolean leftSeen = panel.left >= clip.left - 1 && panel.left <= clip.right + 1, rightSeen = panel.right >= clip.left - 1 && panel.right <= clip.right + 1;
        if (!leftSeen && !rightSeen) return false;
        // The nearer side; the body beside the board where there is room, else on the board's side of its edge.
        boolean right = keep ? edgeRight : rightSeen && (!leftSeen || Math.abs(x - panel.right) <= Math.abs(x - panel.left));
        if (right ? !rightSeen : !leftSeen) return false;
        float ex = right ? panel.right : panel.left;
        int o = right ? 1 : -1;
        if (ex + o * need > w - 2 * dp || ex + o * need < 2 * dp) o = -o;
        float floor = Math.min(panel.bottom, getHeight() - 5 * dp), top = Math.max(panel.top, clip.top);
        float step = coach.sideStep(), up = (float) Math.floor(Math.min((floor - top) / s - coach.cm * 1.08f, coach.cm * 2.4f) / step) * step;
        if (up < step * 3) return false;
        if (keep && (Math.abs(ex - edgeX) > 2 || Math.abs(floor - floorY) > 2)) return false;      // it is not where it was
        edgeRight = right;
        out = o;
        edgeX = ex;
        floorY = floor;
        riseTop = up;
        return true;
    }

    /** Sets off to the board, to climb its side. False when there is no side to climb. */
    private boolean trip(long now) {
        if (!side(false)) return false;
        homeX = x;
        homeY = y;
        toX = edgeX + out * coach.sideOut() * scale();
        toY = floorY;
        rise = 0;
        walking = true;
        act = TO_WALL;
        actSince = now;
        return true;
    }

    /** Back to where it came from, from the wall. */
    private void goBack(long now) {
        rise = 0;
        act = BACK;
        actSince = now;
        toX = homeX;
        toY = homeY;
        walking = true;
    }

    /** Picks the next thing to do. */
    private void choose(long now) {
        if (mine && now - mineAt >= TRIP_EVERY) {
            // Five minutes where it was put: off to the wall, up its side, and back.
            mineAt = now;
            if (trip(now)) return;
        }
        float fw = wide(), fh = high();
        List<float[]> far = new ArrayList<>();
        if (!mine) for (float[] f : free) if (Math.abs(f[0] - x) > fw || Math.abs(f[1] - y) > fh * 0.5f) far.add(f);
        float[][] m = seen;
        // Walk elsewhere, cheer, stretch, shake out, go through the moves, climb the board's side.
        int[] w = {far.isEmpty() ? 0 : 22, 20, 12, 12, m != null && m.length >= 2 ? (mimeDue ? 600 : 34) : 0, !mine && wallSeen ? 16 : 0};
        if (lastChoice >= 0 && !mimeDue) w[lastChoice] /= 4;
        int sum = 0;
        for (int v : w) sum += v;
        int pick = chance.nextInt(Math.max(1, sum)), choice = 0;
        while (choice < w.length - 1 && pick >= w[choice]) pick -= w[choice++];
        lastChoice = choice;
        actSince = now;
        nextAct = now + pause();
        if (choice == 0) {
            float[] to = far.get(chance.nextInt(far.size()));
            toX = to[0];
            toY = to[1];
            walking = true;
        } else if (choice == 1) {
            act = CHEER;
            actUntil = now + 2600;
        } else if (choice == 2) {
            act = STRETCH;
            actUntil = now + 4190;          // to one side, to the other, and upright again
        } else if (choice == 3) {
            act = SHAKE;
            actUntil = now + 3400;
        } else if (choice == 4) {
            miming = m;
            mimeDue = false;
            act = MIME;
            actUntil = now + (long) ((m.length * Coach.MIME_MOVE + Coach.MIME_END) * 1000);
        } else if (!trip(now)) {
            act = CHEER;
            actUntil = now + 2600;
        }
        if (DEBUG) android.util.Log.i("BoardLights", "coach " + coach.name + " " + (choice == 0 ? "walks elsewhere" : ACTS[act]));
    }

    /** Stands, walks, does what it is doing, or goes to the corner, as the screen is now. */
    private void move(long now) {
        float edge = 5 * dp;
        boolean first = !placed;
        if (first || now - scanned > 1500) {
            scanned = now;
            float keep = size;
            scan();
            float[][] m = climb == null || fixed ? null : climb.moves();
            if (m != seen) {
                // Another climb is up: its moves are gone through soon.
                seen = m;
                mimeDue = m != null && m.length >= 2;
                if (mimeDue && act == NONE) nextAct = Math.min(nextAct, now + 2500 + chance.nextInt(2500));
                if (act == MIME) {
                    act = NONE;
                    nextAct = now + 2500 + chance.nextInt(2500);
                }
            }
            if (!first && (mine || act >= TO_WALL)) {
                // Where it was put, or on its way to the wall and back: it keeps its size and is not sent elsewhere.
                size = keep;
                faint = false;
                if (act >= TO_WALL && act <= DOWN && !side(true)) goBack(now);      // the board has gone, or is elsewhere now
            } else {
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
                    if (act != NONE && act < TO_WALL) act = NONE;
                    nextAct = Math.max(nextAct, now + 4000);
                }
            }
        }
        float dt = Math.min(0.2f, (now - moved) / 1000f);
        moved = now;
        if (fixed) return;
        if (walking) {
            float dx = toX - x, dy = toY - y, d = (float) Math.sqrt(dx * dx + dy * dy), step = high() * 0.75f * dt;
            if (d <= step || d < 1) {
                x = toX;
                y = toY;
                walking = false;
                if (act == TO_WALL) {
                    act = UP;
                    actSince = now;
                } else if (act == BACK) {
                    act = NONE;
                    nextAct = now + pause();
                    if (mine) mineAt = now;
                }
            } else {
                x += dx / d * step;
                y += dy / d * step;
            }
            return;
        }
        switch (act) {
            case UP:
                rise += dt * coach.sideStep() / 0.42f;
                if (rise >= riseTop) {
                    rise = riseTop;
                    act = TOP;
                    actSince = now;
                }
                break;
            case TOP:
                if (now - actSince >= TOP_MS) act = DOWN;
                break;
            case DOWN:
                rise -= dt * coach.sideStep() / 0.24f;
                if (rise <= 0) goBack(now);
                break;
            case CHEER:
            case STRETCH:
            case SHAKE:
            case MIME:
                if (now >= actUntil) {
                    act = NONE;
                    nextAct = now + pause();
                }
                break;
            case TO_WALL:
            case BACK:
                // Not walking any more, and not there: something sent it elsewhere.
                act = NONE;
                break;
            default:
                if (!faint && now >= nextAct) choose(now);
        }
    }

    // ---- a finger picks the coach up

    private final Runnable pick = new Runnable() {
        @Override
        public void run() {
            if (!down || coach == null) return;
            down = false;
            carried = swallow = true;
            // Whatever it was doing is over; it comes along from where it is.
            if (act >= UP && act <= DOWN) {
                x = edgeX + out * coach.sideOut() * scale();
                y = floorY - rise * scale();
            }
            act = NONE;
            walking = false;
            faint = false;
            placed = true;
            grabX = x - downX;
            grabY = y - downY;
            if (grabbed != null) grabbed.run();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        }
    };

    /** Puts the carried coach where the finger is, on the screen. */
    /** Whether the coach stands where the user put it (it has not gone back to its own place since). */
    boolean moved() {
        return mine;
    }

    /** Puts the coach at a place (as parts of the screen's width and height) the way a finger would: the walkthrough's stand-in. */
    void carryTo(float fx, float fy) {
        if (coach == null || getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        float fw = wide(), fh = high();
        x = Math.max(fw * 0.5f, Math.min(getWidth() - fw * 0.5f, getWidth() * fx));
        y = Math.max(fh, Math.min(getHeight() - 2 * dp, getHeight() * fy));
        mine = true;
        mineAt = now;
        nextAct = now + 5000 + chance.nextInt(6000);
        invalidate();
    }

    private void carry(float fx, float fy) {
        float fw = wide(), fh = high();
        x = Math.max(fw * 0.5f, Math.min(getWidth() - fw * 0.5f, fx + grabX));
        y = Math.max(fh, Math.min(getHeight() - 2 * dp, fy + grabY));
        invalidate();
    }

    /**
     * Every touch on the screen comes here first. A finger that stays on the coach picks it up;
     * from then until the finger lifts the touch is the coach's (true), and nothing else gets it.
     */
    boolean touch(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (coach == null || fixed || getVisibility() != VISIBLE || getWidth() == 0) {
            down = carried = false;
            if (swallow && (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)) swallow = false;
            return false;
        }
        getLocationOnScreen(onScreen);
        float fx = ev.getRawX() - onScreen[0], fy = ev.getRawY() - onScreen[1];
        long now = SystemClock.uptimeMillis();
        if (a == MotionEvent.ACTION_DOWN) {
            carried = swallow = false;
            removeCallbacks(pick);
            down = !onWall && hit.contains(fx, fy);
            if (down) {
                downX = fx;
                downY = fy;
                postDelayed(pick, Math.max(250, ViewConfiguration.getLongPressTimeout() - 110));
            }
            return false;
        }
        if (carried) {
            if (a == MotionEvent.ACTION_MOVE && ev.getPointerCount() == 1) {
                carry(fx, fy);
                return true;
            }
            // The finger lifts (or another comes): here the coach stays.
            carried = false;
            mine = true;
            mineAt = now;
            nextAct = now + 5000 + chance.nextInt(6000);
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallow = false;
            invalidate();
            return true;
        }
        if (swallow) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallow = false;
            return true;
        }
        if (down) {
            float slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (a != MotionEvent.ACTION_MOVE || Math.abs(fx - downX) > slop || Math.abs(fy - downY) > slop) {
                // It moved, lifted, or a second finger came: not a hold on the coach.
                down = false;
                removeCallbacks(pick);
            }
        }
        return false;
    }

    // ---- drawing

    @Override
    protected void onDraw(Canvas canvas) {
        if (coach == null || away || getWidth() == 0) return;
        long now = SystemClock.uptimeMillis();
        paint(canvas, now);
        // It moves: the next picture follows.
        if (!fixed) postInvalidateDelayed(onWall ? wall.pause() : walking || carried || act != NONE || bubbleWords != null || now < cheerUntil ? 33 : 80);
    }

    private void paint(Canvas canvas, long now) {
        String say = fixed ? fixedWords : talk.now(now);
        float t = fixed ? 1.3f : (now - born) / 1000f;
        getLocationInWindow(place);
        onWall = wall != null && wall.climb(canvas, place[0], place[1], head);
        if (onWall) {
            hit.setEmpty();
            if (say != null) bubble(canvas, say, head[0], head[1]);
            else bubbleWords = null;
            return;
        }
        if (!carried) move(now);
        float s = scale(), px = x, py = y, at = (now - actSince) / 1000f;
        boolean ground = true;
        int doing = carried ? -1 : act;
        float phase = 0;
        if (fixed && fixedAct != null) {
            // A test's picture of one thing it does.
            doing = NONE;
            phase = fixedPhase;
            if (fixedAct.equals("put")) {
                x = px = getWidth() * fixedPhase;
                y = py = getHeight() * 0.3f;
                faint = false;
                mine = true;
            } else if (fixedAct.equals("side") && side(false)) {
                x = edgeX + out * coach.sideOut() * s;
                y = floorY;
                rise = (float) Math.floor(Math.min(1, fixedPhase) * riseTop / coach.sideStep() * 2) / 2 * coach.sideStep();
                doing = fixedPhase > 1 ? TOP : UP;
                if (doing == TOP) rise = riseTop;
                faint = false;
            } else if (fixedAct.equals("mime")) {
                miming = climb == null ? null : climb.moves();
                if (miming != null) doing = MIME;
                at = fixedPhase * Coach.MIME_MOVE;
            } else if (fixedAct.equals("carried")) {
                doing = -1;
            } else {
                doing = fixedAct.equals("cheer") ? CHEER : fixedAct.equals("stretch") ? STRETCH : fixedAct.equals("shake") ? SHAKE : NONE;
                at = fixedPhase;
            }
        }
        Coach.Pose pose;
        if (doing == -1) {
            pose = coach.stand(t, Coach.CARRIED, 0);
            ground = false;
        } else if (doing == UP || doing == TOP || doing == DOWN) {
            float wave = doing != TOP ? 0 : fixed ? Math.max(0.01f, Math.min(1, phase - 1)) : Math.max(0.01f, Math.min(1, (now - actSince) / (float) TOP_MS));
            pose = coach.side(rise, out, wave, t);
            px = edgeX;
            py = floorY;
            ground = false;
        } else if (doing == MIME && miming != null) {
            int k = (int) (at / Coach.MIME_MOVE);
            pose = coach.mime(miming, Math.min(k, miming.length - 1), k >= miming.length ? 1 : at / Coach.MIME_MOVE - k, t);
        } else {
            boolean walk = walking || (fixed && "walk".equals(fixedAct));
            int mood = now < cheerUntil || doing == CHEER || Coach.Talk.shout(say) ? Coach.CHEER : doing == STRETCH ? Coach.STRETCH
                    : doing == SHAKE ? Coach.SHAKE : say != null ? Coach.SPEAK : Coach.EASE;
            float dx = toX - x;
            pose = coach.stand(fixed && fixedAct != null ? phase : doing == STRETCH || doing == SHAKE ? at : t, mood, walk ? (Math.abs(dx) < 2 ? 1 : Math.signum(dx)) : 0);
        }
        if (say != null && pose.mouth == 0) pose.mouth = 1;
        // Where the figure is on the screen: what a finger must be on to pick it up, and where its bubble points.
        float l = Float.MAX_VALUE, top = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (int i = 0; i < Coach.JOINTS; i++) {
            l = Math.min(l, pose.x[i]);
            r = Math.max(r, pose.x[i]);
            top = Math.min(top, pose.y[i]);
            b = Math.max(b, pose.y[i]);
        }
        top = Math.min(top, pose.y[Coach.HEAD] - coach.headRy * 1.5f);
        if (ground) {
            // An arm that reaches out stays on the screen: the coach stands that much further in.
            float hand = 0.035f * coach.cm * s, over = px + r * s + hand - getWidth(), under = px + l * s - hand;
            if (over > 0) px -= over;
            else if (under < 0) px -= under;
        }
        float pad = coach.headRx * s + 6 * dp;
        hit.set(px + l * s - pad, py + top * s - pad * 0.4f, px + r * s + pad, py + b * s + pad);
        pen.canvas = canvas;
        int layer = faint ? canvas.saveLayerAlpha(hit.left - pad, hit.top - pad, hit.right + pad, hit.bottom + pad, FAINT) : -1;
        if (ground) {
            // A shadow under the feet, so that it stands on something.
            fill.setColor(0x38000000);
            box.set(px - wide() * 0.42f, y - 3.5f * s, px + wide() * 0.42f, y + 3.5f * s);
            canvas.drawOval(box, fill);
        }
        pen.edge = 1.1f * s;
        coach.draw(pen, pose, px, py, s);
        pen.edge = 0;
        coach.draw(pen, pose, px, py, s);
        if (layer >= 0) canvas.restoreToCount(layer);
        if (say != null) bubble(canvas, say, px + pose.x[Coach.HEAD] * s, py + top * s);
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
        if (coach == null || away) return;
        View was = scene;
        scene = over;
        layout(0, 0, w, h);
        placed = false;
        mine = false;
        paint(canvas, SystemClock.uptimeMillis());
        android.util.Log.i("BoardLights", "coach " + coach.name + " at " + (int) x + "," + (int) y + " of " + w + "x" + h + (faint ? " faint" : " free")
                + ", free places " + free.size() + ", things on the screen " + taken.size() + (bubbleWords == null ? "" : ", says " + bubbleWords)
                + (fixedAct == null ? "" : ", act " + fixedAct + " " + fixedPhase + (wallSeen ? ", wall " + panel.toShortString() + " edge " + (int) edgeX + " floor "
                + (int) floorY + " up " + (int) rise + " of " + (int) riseTop + " cm, body " + (out > 0 ? "right" : "left") + " of the " + (edgeRight ? "right" : "left") + " edge" : ", no wall seen")
                + (miming == null ? "" : ", moves " + miming.length)));
        scene = was;
        placed = false;
        mine = false;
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
        home();
    }
}
