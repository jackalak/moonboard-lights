package local.boardlights;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.List;

/**
 * Draws one board (11 columns, 18 rows or 12 on a Mini) or, in mixed mode, the whole home wall:
 * left board 2024 + 2016 (half a hole down-left), right board 2017 + 2019 (half a hole
 * down-right). The holds are pictures, one per hold set, stacked for the sets on the wall.
 * A problem's holds are ringed in the colours their LEDs show. In edit mode a tap reports the
 * hold under the finger.
 */
public class BoardView extends View {
    public interface OnHoldTap {
        void onHoldTap(String hold);
    }

    // Kept for the legend.
    static final int START = Color.rgb(0, 200, 70);
    static final int MOVE = Color.rgb(40, 120, 255);
    static final int END = Color.rgb(235, 40, 40);

    private Problem problem;
    private String setup = "2024";
    private OnHoldTap tapListener;
    private boolean editing;

    private final Paint boardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shiftDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint photoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // The hold pictures: one bitmap per board with the pictures of every hold set on the wall
    // stacked into it. Made on a background thread and kept for the few boards in use.
    private static final int PICTURE_CELL = 96;
    private static final int MOST = 8;             // the mixed wall needs six: four hold pictures, the plywood and its logo
    private static final java.util.LinkedHashMap<String, Bitmap> PICTURES =
            new java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> e) {
                    return size() > MOST;
                }
            };
    /** The same pictures at half the size, for a board that is drawn small: made smaller in one go they would flicker. */
    private static final java.util.LinkedHashMap<String, Bitmap> HALVES =
            new java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> e) {
                    return size() > MOST;
                }
            };

    private static Bitmap halfOf(Bitmap b) {
        try {
            return b == null ? null : Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() / 2), Math.max(1, b.getHeight() / 2), true);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** The picture to draw so many pixels wide on the screen: the full one, or its half where that is enough. */
    private static Bitmap forWidth(Bitmap b, String key, float pixels) {
        if (b == null || pixels > b.getWidth() * 0.55f) return b;
        synchronized (PICTURES) {
            Bitmap h = HALVES.get(key);
            return h == null ? b : h;
        }
    }
    private static final java.util.Set<String> LOADING = new java.util.HashSet<>();
    private static final java.util.Set<BoardView> VIEWS =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<BoardView, Boolean>());
    private static final java.util.concurrent.ExecutorService LOADER =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Let the pictures go (they load again when a board is drawn). */
    static void freePictures() {
        synchronized (PICTURES) {
            PICTURES.clear();
            HALVES.clear();
        }
    }

    /** A photo of a board (or the cut-out holds of an offset set) from the assets; null while it loads. */
    private Bitmap photo(final String name) {
        final String key = "photo:" + name;
        synchronized (PICTURES) {
            Bitmap b = PICTURES.get(key);
            if (b != null) return b;
            if (!LOADING.add(key)) return null;
        }
        final android.content.res.AssetManager assets = getContext().getAssets();
        LOADER.execute(() -> {
            Bitmap out = null;
            try (java.io.InputStream in = assets.open(name)) {
                out = BitmapFactory.decodeStream(in);
            } catch (java.io.IOException | OutOfMemoryError | RuntimeException e) {
                android.util.Log.w("BoardLights", "photo " + name, e);
            }
            Bitmap half = halfOf(out);
            synchronized (PICTURES) {
                if (out != null) PICTURES.put(key, out);
                if (half != null) HALVES.put(key, half);
                LOADING.remove(key);
            }
            if (out == null) return;
            synchronized (VIEWS) {
                for (BoardView v : VIEWS) v.postInvalidate();
            }
        });
        return null;
    }

    /** The stacked hold pictures for a board type, or null while they load (or with none on the wall). */
    private Bitmap pictureFor(final String set) {
        final String ids = Board.onSetIds(set);
        if (ids.isEmpty()) return null;
        final String key = set + ":" + ids;
        synchronized (PICTURES) {
            Bitmap b = PICTURES.get(key);
            if (b != null || PICTURES.containsKey(key)) return b;
            if (!LOADING.add(key)) return null;
        }
        final android.content.res.AssetManager assets = getContext().getAssets();
        LOADER.execute(() -> {
            Bitmap out = null;
            try {
                int rows = Board.rows(set);
                out = Bitmap.createBitmap(PICTURE_CELL * (Board.COLS + 1), PICTURE_CELL * (rows + 1),
                        Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(out);
                for (String id : ids.split(",")) {
                    try (java.io.InputStream in = assets.open("holds_" + set + "_" + id + ".webp")) {
                        Bitmap layer = BitmapFactory.decodeStream(in);
                        if (layer == null) continue;
                        c.drawBitmap(layer, null, new RectF(0, 0, out.getWidth(), out.getHeight()), null);
                        layer.recycle();
                    } catch (java.io.IOException e) {
                        // no picture for this set: its positions show as plain dots
                    }
                }
            } catch (OutOfMemoryError | RuntimeException e) {
                android.util.Log.w("BoardLights", "hold pictures for " + key, e);
                out = null;
            }
            Bitmap half = halfOf(out);
            synchronized (PICTURES) {
                // A failure isn't kept: the next time the board is drawn it tries again.
                if (out != null) PICTURES.put(key, out);
                if (half != null) HALVES.put(key, half);
                LOADING.remove(key);
            }
            if (out == null) return;
            // Every board on screen, not just the one that asked: the screen may have been
            // rebuilt (turned, unfolded) while the pictures loaded.
            synchronized (VIEWS) {
                for (BoardView v : VIEWS) v.postInvalidate();
            }
        });
        return null;
    }

    // Lights to show without a problem (a letter of a message): colour per LED, 0 = off. On the mixed
    // wall both boards show the same, or with twice as many the second half is the right board's.
    private int[] pixels;

    /** Show these lights on the board (one colour per position, column by column from the bottom), or null for none. */
    public void setPixels(int[] colors) {
        pixels = colors;
        invalidate();
    }

    // The moves, written on the holds ("L", "2R"), and the holds of the move being shown.
    private java.util.Map<String, String> beta;
    private java.util.Set<String> focus;
    private final Paint betaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * Writes the hand sequence on the holds.
     *
     * @param labels hold -> what to write on it; null for nothing
     * @param focus  the holds of the move being shown (the others are dimmed); null for all
     */
    private boolean dark;

    /** The holds of the problem are not drawn: a game has you climb it from memory. */
    public void setDark(boolean d) {
        if (dark == d) return;
        dark = d;
        invalidate();
    }

    public void setBeta(java.util.Map<String, String> labels, java.util.Set<String> focus) {
        beta = labels;
        this.focus = focus;
        if (labels == null) setClimber(null, null, null, 0);       // no beta, nobody on the wall
        invalidate();
    }

    // ---- the coach on the wall. The beta says where the hands go; the coach (Coach.climb)
    // works out its own feet from the problem's holds and the kicker, by what its legs reach.
    private Coach climber;
    private List<Coach.Stance> climb;
    private String[] climbKick = new String[0];     // the kicker's holds as the coach got them: side + number
    private int climbAt = -1, climbFrom = -1, climbFirst, climbRun;
    private long climbSince;
    private final long climbBorn = android.os.SystemClock.uptimeMillis();
    private final CoachLayer.CanvasPen climbPen = new CoachLayer.CanvasPen();
    private Coach.Stance climbA, climbB, climbDrawn;
    private float climbT;
    /** The layer over the whole screen: it draws the climbing coach, above everything (climbOver). */
    private View over;
    /** For a test's picture: nothing moves, a step is shown as it ends. */
    static boolean climbStill;
    // On an endless climb the route comes hold by hold, and so do the coach's stances (climbLive).
    private boolean live;
    private Coach.Stance liveA, liveB;
    /** Stances that came while a move was still being made: made one after another. */
    private final java.util.ArrayDeque<Coach.Stance> liveNext = new java.util.ArrayDeque<>();
    private String liveKey = "";
    /** The stance worked out last, for the next to come from: one box for each climb, touched by the worker only. */
    private volatile Coach.Stance[] liveChain;
    /** One array for each hold, so that a foot that stays where it is is known as the same hold. */
    private final java.util.Map<String, float[]> livePlaces = new java.util.HashMap<>();
    private float[][] liveAll, liveKicker;
    private java.util.concurrent.ThreadPoolExecutor liveQueue;
    /** For the tests: how long the last stance took to work out, in ms, and how many there were. */
    static volatile int liveMs, liveCount;

    /**
     * Puts a coach on the wall to climb these moves, or takes it off (null).
     *
     * @param tokens the hold of every step of the beta, in order
     * @param hands  the hand of every step: 0 left, 1 right, 2 both
     * @param starts how many of the first steps only put the hands on the starting holds
     */
    public void setClimber(final Coach c, List<String> tokens, int[] hands, int starts) {
        final int run = ++climbRun;
        boolean was = climber != null;
        climb = null;
        climber = null;
        live = false;
        liveA = liveB = null;
        liveNext.clear();
        liveChain = null;
        liveKey = "";
        climbA = climbB = null;
        climbAt = climbFrom = -1;
        if (c == null || tokens == null || tokens.isEmpty() || problem == null) {
            if (was) invalidate();
            return;
        }
        final int rows = rows();
        final List<Coach.Grip> beta = new java.util.ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i), set = Board.setOf(token, setup), h = Board.holdOf(token);
            if (!uses(token) || Board.row(h) > rows) {
                if (was) invalidate();
                return;         // a step on a hold this board doesn't show: no climbing
            }
            beta.add(new Coach.Grip(hands[i], u(set, Board.col(h)) * Coach.HOLE, v(set, Board.row(h)) * Coach.HOLE, i < starts));
        }
        final List<float[]> holds = new java.util.ArrayList<>();
        for (int k = 0; k < 4; k++) {
            for (String token : k == 0 ? problem.start : k == 1 ? problem.moves : k == 2 ? problem.end : problem.feet) {
                String set = Board.setOf(token, setup), h = Board.holdOf(token);
                if (uses(token) && Board.row(h) <= rows) holds.add(new float[]{u(set, Board.col(h)) * Coach.HOLE, v(set, Board.row(h)) * Coach.HOLE});
            }
        }
        final List<float[]> kick = new java.util.ArrayList<>();
        final List<String> names = new java.util.ArrayList<>();
        kickerPlaces(kick, names);
        climber = c;
        climbFirst = Math.max(0, Math.min(tokens.size() - 1, starts - 1));
        invalidate();
        // The stances take a moment to work out on an old tablet: not on the screen's own thread.
        Thread t = new Thread(() -> {
            final List<Coach.Stance> st;
            try {
                st = c.climb(beta, holds.toArray(new float[0][]), kick.toArray(new float[0][]));
            } catch (RuntimeException e) {
                android.util.Log.w("BoardLights", "coach climb", e);
                return;
            }
            post(() -> {
                if (run != climbRun) return;
                climb = st;
                climbKick = names.toArray(new String[0]);
                climbSince = android.os.SystemClock.uptimeMillis();
                invalidate();
            });
        }, "coach-climb");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    /** The kicker's footholds, where the coach's feet find them ({x, y}), and their names: side + number. */
    private void kickerPlaces(List<float[]> kick, List<String> names) {
        final int rows = rows();
        for (String set : mixed() ? Kicker.sets(Board.WALL_SETS) : new String[]{setup}) {
            boolean offset = mixed() && Board.isShifted(set);
            float[][] k = Kicker.of(rows, offset ? Board.shiftX(set) : 0);
            char side = mixed() ? Board.side(set) : 'A';
            for (int i = 0; i < k.length; i++) {
                String name = Kicker.name(side, offset, i);
                if (names.contains(name)) continue;
                kick.add(new float[]{(boardLeft(set) + k[i][0] + 0.5f) * Coach.HOLE, (rows + 0.6f + Kicker.down(rows, i, offset)) * Coach.HOLE});
                names.add(name);
            }
        }
    }

    /**
     * Puts a coach on the wall that climbs as the holds come (an endless climb: climbLive says
     * where the hands are after every new hold), or takes it off (null).
     */
    public void setLiveClimber(Coach c) {
        setClimber(null, null, null, 0);
        livePlaces.clear();
        liveAll = null;
        if (c == null) return;
        List<float[]> kick = new java.util.ArrayList<>();
        List<String> names = new java.util.ArrayList<>();
        kickerPlaces(kick, names);
        liveKicker = kick.toArray(new float[0][]);
        climbKick = names.toArray(new String[0]);
        liveChain = new Coach.Stance[1];
        climber = c;
        live = true;
        invalidate();
    }

    /** Whether this coach is on the wall for a climb that comes hold by hold. */
    public boolean liveClimber(Coach c) {
        return live && climber == c;
    }

    /** How far right a hold is on the wall, in holds (to tell which of two is the left one). */
    public float wallX(String token) {
        return u(Board.setOf(token, setup), Board.col(Board.holdOf(token)));
    }

    private float[] livePlace(String token) {
        float[] p = livePlaces.get(token);
        if (p == null) {
            String set = Board.setOf(token, setup), h = Board.holdOf(token);
            if (Board.row(h) > rows()) return null;
            p = new float[]{u(set, Board.col(h)) * Coach.HOLE, v(set, Board.row(h)) * Coach.HOLE};
            livePlaces.put(token, p);
        }
        return p;
    }

    /** Every hold on the wall, our own jugs with them: what any feet may stand on. */
    private float[][] liveAll() {
        if (liveAll == null) {
            List<float[]> all = new java.util.ArrayList<>();
            for (String set : mixed() ? Board.WALL_SETS : new String[]{setup}) {
                for (int c = 0; c < Board.COLS; c++) {
                    for (int r = 1, rows = rows(); r <= rows; r++) {
                        String h = Board.name(c, r);
                        if (!Board.hasHold(set, h) && !Board.jugSpot(set, h)) continue;
                        float[] p = livePlace(mixed() ? Board.canonicalToken(set + ":" + h) : h);
                        if (p != null) all.add(p);
                    }
                }
            }
            liveAll = all.toArray(new float[0][]);
        }
        return liveAll;
    }

    /**
     * The next move of the coach that climbs as the holds come: it goes to these holds.
     *
     * @param left   the hold under the left hand, as problems name it; null when that hand has none yet
     * @param feet   the holds lit for the feet; null for any feet: every hold on the wall
     * @param ground whether the feet may stand on the kicker
     */
    public void climbLive(String left, String right, final List<String> feet, boolean ground) {
        if (!live || climber == null) return;
        String key = left + "|" + right + "|" + feet + "|" + ground;
        if (key.equals(liveKey)) return;        // the same holds as before: nothing moves
        liveKey = key;
        final float[] lh = left == null ? null : livePlace(left), rh = right == null ? null : livePlace(right);
        if (lh == null && rh == null) return;
        final float[][] holds;
        if (feet == null) {
            holds = liveAll();
        } else {
            List<float[]> l = new java.util.ArrayList<>();
            for (String t : feet) {
                float[] p = livePlace(t);
                if (p != null) l.add(p);
            }
            holds = l.toArray(new float[0][]);
        }
        final float[][] kick = ground ? liveKicker : new float[0][];
        final Coach c = climber;
        final Coach.Stance[] chain = liveChain;
        final int run = climbRun;
        if (liveQueue == null) {
            // One at a time and in order: every stance comes from the one before. The thread goes when there is nothing to do.
            liveQueue = new java.util.concurrent.ThreadPoolExecutor(1, 1, 8, java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.LinkedBlockingQueue<Runnable>(), r -> {
                        Thread t = new Thread(r, "coach-live");
                        t.setDaemon(true);
                        t.setPriority(Thread.NORM_PRIORITY - 1);
                        return t;
                    });
            liveQueue.allowCoreThreadTimeOut(true);
        }
        liveQueue.execute(() -> {
            if (chain != liveChain) return;     // that climb is over
            final Coach.Stance st;
            long began = android.os.SystemClock.uptimeMillis();
            try {
                st = c.step(chain[0], lh, rh, holds, kick, feet != null);
            } catch (RuntimeException e) {
                android.util.Log.w("BoardLights", "coach live", e);
                return;
            }
            chain[0] = st;
            liveMs = (int) (android.os.SystemClock.uptimeMillis() - began);
            liveCount++;
            if (climbStill) android.util.Log.i("BoardLights", "coach live: stance " + liveCount + " worked out in " + liveMs + " ms, feet on " + st.feet());
            post(() -> {
                if (run != climbRun || !live) return;
                if (liveB == null || climbStill) {
                    liveA = liveB = st;
                    liveNext.clear();
                    climbSince = android.os.SystemClock.uptimeMillis();
                } else {
                    liveNext.add(st);
                    // Held up for a while: it does not climb all it missed, it goes on from where the route is.
                    while (liveNext.size() > 3) liveNext.poll();
                }
                invalidate();
            });
        });
    }

    /** The step of the beta the coach shows: it makes that move. -1: it climbs the whole problem, over and over. */
    public void climbStep(int at) {
        if (climber == null || at == climbAt) return;
        climbFrom = climbAt;
        climbAt = at;
        climbSince = android.os.SystemClock.uptimeMillis();
        invalidate();
    }

    /** The layer that draws the climbing coach (it calls climbOver): told whenever the board changes, so that the two move together. */
    void climbLayer(View v) {
        over = v;
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (over != null) over.invalidate();
    }

    /**
     * Draws the climbing coach on the layer over the whole screen: a coach that leans past the
     * board's edge covers what is beside it. False when nobody climbs, or the board is not to be seen.
     *
     * @param x    where this view is on that layer
     * @param head filled in: the top of the coach's head on that layer, for its speech bubble
     */
    boolean climbOver(Canvas canvas, float x, float y, float[] head) {
        // (A test draws the screen without showing it.)
        if (climber == null || cell <= 0 || (climbStill ? getParent() == null : !isShown())) return false;
        climbFrame();
        if (climbB == null) return false;
        // The kicker shows which holds the feet are on: the board follows when the coach gets to another stance.
        if (climbB != climbDrawn) super.invalidate();
        Coach.Pose p = climber.pose(climbA, climbB, climbT, climbStill ? 0.4f : (android.os.SystemClock.uptimeMillis() - climbBorn) / 1000f);
        float s = cell / Coach.HOLE;
        canvas.save();
        canvas.translate(x, y);
        // Zoomed in, only a part of the wall is in the view: the rest of the coach stays outside, as the wall does.
        if (zoom > 1.01f) canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.translate(panX, panY);
        canvas.scale(zoom, zoom);
        climbPen.canvas = canvas;
        climbPen.edge = 1.1f * s;             // about a centimetre on the wall
        climber.draw(climbPen, p, ox, oy, s);
        climbPen.edge = 0;
        climber.draw(climbPen, p, ox, oy, s);
        canvas.restore();
        head[0] = x + panX + zoom * (ox + p.x[Coach.HEAD] * s);
        head[1] = y + panY + zoom * (oy + (p.y[Coach.HEAD] - climber.headRy * 1.4f) * s);
        return true;
    }

    /** How long the picture climbOver drew stays as it is, in ms: longer for a coach that hangs still. */
    int climbPause() {
        return climbB != null && (live || climbAt >= 0) && climbT >= 1 && climbB.feet() == 2 ? 250 : 33;
    }

    /** How long one move takes when it is shown by itself: the hand goes, then the feet follow. */
    private static final float MOVE_MS = 1600f;

    /** Which two stances the coach is between at this moment, and how far. */
    private void climbFrame() {
        climbA = climbB = null;
        if (climber == null || problem == null || dark || pixels != null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (live) {
            // From where it was to where the newest hold took it.
            if (liveB == null) return;
            float t = climbStill ? 1 : Math.min(1f, (now - climbSince) / MOVE_MS);
            if (t >= 1 && !liveNext.isEmpty()) {
                liveA = liveB;
                liveB = liveNext.poll();
                climbSince = now;
                t = 0;
            }
            climbB = liveB;
            climbA = liveA == null ? liveB : liveA;
            climbT = t;
            return;
        }
        if (climb == null || climb.isEmpty()) return;
        int n = climb.size();
        if (climbAt >= 0) {
            climbB = climb.get(Math.min(climbAt, n - 1));
            climbA = climbFrom >= 0 ? climb.get(Math.min(climbFrom, n - 1)) : climbB;
            climbT = climbStill ? 1 : Math.min(1f, (now - climbSince) / MOVE_MS);
            return;
        }
        int first = Math.min(climbFirst, n - 1), moves = n - 1 - first;
        if (moves <= 0) {
            climbA = climbB = climb.get(n - 1);
            climbT = 1;
            return;
        }
        // The whole problem: a moment on the start, every move, a while on the last hold, and again.
        final float begin = 1.2f, move = 1.9f, hold = 0.4f, end = 2.4f;
        float tt = climbStill ? begin + (moves / 2) * (move + hold) + move * 0.5f : ((now - climbSince) / 1000f) % (begin + moves * (move + hold) + end);
        if (tt < begin) {
            climbA = climbB = climb.get(first);
            climbT = 1;
            return;
        }
        tt -= begin;
        int at = (int) (tt / (move + hold));
        if (at >= moves) {
            climbA = climbB = climb.get(n - 1);
            climbT = 1;
            return;
        }
        climbA = climb.get(first + at);
        climbB = climb.get(first + at + 1);
        climbT = Math.min(1f, (tt - at * (move + hold)) / move);
    }

    /** Where the board's panel is drawn inside this view, the kicker with it: its sides are what a coach climbs. False before the first draw. */
    public boolean panel(RectF out) {
        if (cell <= 0) return false;
        float l = panelLeft(), r = panelRight();
        out.set(panX + zoom * (ox + cell * l), panY + zoom * oy, panX + zoom * (ox + cell * r), panY + zoom * (oy + cell * (rows() + 0.6f + kickerHigh())));
        return true;
    }

    /** Where the board is drawn inside this view (beside it the view is empty). False before the first draw. */
    public boolean drawn(RectF out) {
        if (cell <= 0) return false;
        out.set(panX + zoom * ox - cell, panY + zoom * (oy - cell * topSpace()), panX + zoom * (ox + cell * (unitsWide() - 0.2f)),
                panY + zoom * (oy + cell * (unitsHigh() - topSpace())));
        return true;
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && climber != null) invalidate();
    }

    private final RectF tmp = new RectF();
    private final RectF photoRect = new RectF();

    // Geometry from the last draw: screen x = ox + u * cell, y = oy + v * cell.
    private float ox, oy, cell;

    // Layout in hold units. Single board: label column, then 11 columns.
    // Wall: label column, left board, a gap, right board, half a hole spare.
    private static final float LABEL = 0.72f, NUMBER = 0.3f;      // the row numbers' column, and the middle of the numbers in it
    /** Mixed wall: holes between the boards. Ours touch: the grid carries on across. */
    private static float gap() {
        return Board.gap();
    }

    /** Whether a board has its second layer of holds leaning out to that side (-1 left, 1 right). */
    private static boolean leans(char side, int dx) {
        String by = Board.layerSet(side, true);
        return by != null && Board.shiftX(by) * dx > 0;
    }

    /** Mixed wall: room left of board A for the row numbers (0.7) and for holds beside its lights on the left (0.6). */
    private static float mixLeft() {
        return 0.7f + (leans('A', -1) ? 0.6f : 0.1f);
    }

    /** Mixed wall: room right of the last board, for holds beside its lights on the right. */
    private static float mixRight() {
        return leans(Board.hasSide('B') ? 'B' : 'A', 1) ? 0.6f : 0.1f;
    }

    // Pinch zoom and drag (screen = base * zoom + pan).
    private float zoom = 1f, panX = 0f, panY = 0f;
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;
    private final GestureDetector.SimpleOnGestureListener gestureListener;

    public BoardView(Context context) {
        super(context);
        synchronized (VIEWS) {
            VIEWS.add(this);
        }
        scaler = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float nz = Math.max(1f, Math.min(5f, zoom * d.getScaleFactor()));
                float f = nz / zoom;
                // Keep the point between the fingers still.
                panX = d.getFocusX() - (d.getFocusX() - panX) * f;
                panY = d.getFocusY() - (d.getFocusY() - panY) * f;
                zoom = nz;
                clampPan();
                invalidate();
                return true;
            }
        });
        gestureListener = new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (zoom <= 1f) return false;
                panX -= dx;
                panY -= dy;
                clampPan();
                invalidate();
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                // The zoom note at the bottom: tap it to see the whole board again.
                if (zoom > 1f && e.getY() > getHeight() - hintHeight()) {
                    resetZoom();
                    return true;
                }
                // Setting a problem: every tap counts, straight away.
                if (editing) tapAt((e.getX() - panX) / zoom, (e.getY() - panY) / zoom);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (zoom > 1f) {
                    resetZoom();
                } else {
                    // Zoom in on the spot double-tapped.
                    zoom = 2.5f;
                    panX = e.getX() - e.getX() * zoom;
                    panY = e.getY() - e.getY() * zoom;
                    clampPan();
                    invalidate();
                }
                return true;
            }
        };
        gestures = new GestureDetector(context, gestureListener);
        // A slow press on a hold is a tap too.
        gestures.setIsLongpressEnabled(false);
        boardPaint.setColor(Color.rgb(38, 38, 42));
        panelPaint.setColor(Color.rgb(221, 194, 148));      // wood, until its picture is there
        dotPaint.setColor(Color.rgb(120, 92, 14));
        shiftDotPaint.setColor(Color.rgb(150, 110, 40));
        labelPaint.setColor(Color.rgb(90, 90, 95));
        hintPaint.setColor(Color.WHITE);
        hintPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextAlign(Paint.Align.CENTER);
        ringPaint.setStyle(Paint.Style.STROKE);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    /** Show a problem; setup is its hold set ("2016"...) or Board.MIXED. */
    public void setProblem(Problem p, String setup) {
        problem = p;
        if (!setup.equals(this.setup) && Board.rows(setup) != Board.rows(this.setup)) resetZoom();
        this.setup = setup;
        invalidate();
    }

    private int rows() {
        return Board.rows(setup);
    }

    public void setProblem(Problem p) {
        problem = p;
        invalidate();
    }

    public void resetZoom() {
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    /** Height of the tappable zoom note at the bottom of the view. */
    private float hintHeight() {
        return getResources().getDisplayMetrics().density * 32;
    }

    private void clampPan() {
        float w = getWidth(), h = getHeight();
        panX = Math.min(0f, Math.max(w - w * zoom, panX));
        panY = Math.min(0f, Math.max(h - h * zoom, panY));
    }

    public void setEditing(boolean editing, OnHoldTap listener) {
        if (this.editing != editing) resetZoom();
        this.editing = editing;
        // No double-tap zoom while setting, so quick taps on two holds both count.
        gestures.setOnDoubleTapListener(editing ? null : gestureListener);
        this.tapListener = listener;
        invalidate();
    }

    private boolean mixed() {
        return Board.MIXED.equals(setup);
    }

    private float unitsWide() {
        return units(setup)[0];
    }

    private float panelLeft() {
        return mixed() ? 0.7f : LABEL - 0.1f;
    }

    private float panelRight() {
        return mixed() ? mixLeft() + 11 + (Board.hasSide('B') ? gap() + 11 : 0) + mixRight() : LABEL + 11.1f;
    }

    /** A board's size in steps from hold to hold, the row numbers and the letters with it: width, height (without the kicker). */
    static float[] units(String setup) {
        boolean m = Board.MIXED.equals(setup);
        return new float[]{m ? mixLeft() + 11 + (Board.hasSide('B') ? gap() + 11 : 0) + mixRight()
                // To the panel's edge and the rings of column K; a Mini's holds stand out over its edge.
                : LABEL + (Board.rows(setup) < 18 ? 11.3f : 11.15f),
                Board.rows(setup) + 1.1f + (m ? 0.8f : 0f)};
    }

    private boolean between;

    /** Whether the board stands between two columns of buttons (then it needs no clear strip of its own). */
    void setBetween(boolean on) {
        if (between == on) return;
        between = on;
        invalidate();
    }

    /** Between two columns: the width the board uses at this height, and where the middle of its panel is in it. */
    int[] widthFor(int h) {
        float px = getResources().getDisplayMetrics().density;
        float step = (h - 2 * Math.min(4 * px, h * 0.015f)) / unitsHigh();
        return new int[]{(int) Math.ceil(step * unitsWide() + 4 * px), Math.round(2 * px + step * (panelLeft() + panelRight()) / 2f)};
    }

    private float unitsHigh() {
        return rows() + 1.1f + topSpace() + kickerHigh();
    }

    // The kicker: a strip under the board with its holds for the feet (Kicker). Shown while an
    // endless route with hands and feet runs; the holds the feet are on get "ft".
    private boolean kickerShown;
    private java.util.Set<String> kickerOn = java.util.Collections.emptySet();

    /** @param on the holds the feet are on now: the board's side and the hold's place in Kicker.of, like "A2" */
    public void setKicker(boolean show, java.util.Set<String> on) {
        java.util.Set<String> o = on == null ? java.util.Collections.<String>emptySet() : on;
        if (show == kickerShown && o.equals(kickerOn)) return;
        kickerShown = show;
        kickerOn = o;
        invalidate();
    }

    private float kickerHigh() {
        // A climbing coach needs the kicker to stand on.
        return !kickerShown && climber == null ? 0f : Kicker.high(rows(), offsetKicker());
    }

    /** Whether the kicker has a second set of foot holds: those of a set that sits half a hole off, on the mixed wall. */
    private boolean offsetKicker() {
        if (mixed()) for (String set : Kicker.sets(Board.WALL_SETS)) if (Board.isShifted(set)) return true;
        return false;
    }

    /** Whether the climbing coach has a foot on this hold of the kicker. */
    private boolean climbOn(String name) {
        if (climbB == null) return false;
        return (climbB.lk >= 0 && climbB.lk < climbKick.length && climbKick[climbB.lk].equals(name))
                || (climbB.rk >= 0 && climbB.rk < climbKick.length && climbKick[climbB.rk].equals(name));
    }

    private void drawKicker(Canvas canvas, String[] sets, int rows) {
        float top = oy + cell * (rows + 0.6f), high = cell * kickerHigh();
        if (mixed()) sets = Kicker.sets(sets);
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            boolean a = Board.side(set) == 'A', last = !a || !Board.hasSide('B');
            float outL = !mixed() ? 0.1f : a ? mixLeft() - 0.7f : gap() > 0 ? 0.6f : 0f;
            float outR = !mixed() ? 0.1f : last ? mixRight() : gap() > 0 ? 0.6f : 0f;
            tmp.set(ox + cell * (boardLeft(set) - outL), top, ox + cell * (boardLeft(set) + 11 + outR), top + high);
            fillPaint.setColor(Color.rgb(198, 170, 124));
            canvas.drawRect(tmp, fillPaint);
        }
        // Each set's own foot holds: the offset sets' sit half a hole over, like the sets themselves. The feet's go on top.
        for (int n = 0; n < 2 * sets.length; n++) {
            String set = sets[n % sets.length];
            boolean offset = mixed() && Board.isShifted(set);
            float[][] k = Kicker.of(rows, offset ? Board.shiftX(set) : 0);
            char side = mixed() ? Board.side(set) : 'A';
            for (int i = 0; i < k.length; i++) {
                float x = ox + cell * (boardLeft(set) + k[i][0] + 0.5f);
                float y = top + cell * Kicker.down(rows, i, offset);
                String name = Kicker.name(side, offset, i);
                boolean on = kickerOn.contains(name) || climbOn(name);
                if (on != n >= sets.length) continue;
                fillPaint.setColor(on ? Board.FOOT_RED : Color.rgb(96, 84, 50));
                canvas.drawCircle(x, y, cell * (on ? 0.3f : 0.12f), fillPaint);
                if (!on) continue;
                betaPaint.setTextAlign(Paint.Align.CENTER);
                betaPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                betaPaint.setTextSize(cell * 0.34f);
                betaPaint.setStyle(Paint.Style.FILL);
                betaPaint.setColor(0xFFFFFFFF);
                canvas.drawText("ft", x, y + betaPaint.getTextSize() * 0.36f, betaPaint);
            }
        }
        float size = labelPaint.getTextSize();
        labelPaint.setTextSize(cell * 0.3f);
        canvas.drawText("kick", ox + cell * (mixed() ? 0.35f : NUMBER), top + high / 2 + cell * 0.1f, labelPaint);
        labelPaint.setTextSize(size);
    }

    /** Room above the wall for the "A: ..." / "B: ..." titles. */
    private float topSpace() {
        return mixed() ? 0.8f : 0f;
    }

    /** Left edge (in units) of the board a set sits on. */
    private float boardLeft(String set) {
        if (!mixed()) return LABEL;
        return Board.side(set) == 'A' ? mixLeft() : mixLeft() + 11 + gap();
    }

    /** Centre of a hold, in units. */
    private float u(String set, int col) {
        float u = boardLeft(set) + col + 0.5f;
        if (mixed()) u += Board.shiftX(set);
        return u;
    }

    private float v(String set, int row) {
        float v = rows() - row + 0.5f;
        if (mixed() && Board.isShifted(set)) v += 0.5f;
        return v;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(panX, panY);
        canvas.scale(zoom, zoom);
        drawBoard(canvas);
        canvas.restore();
        if (zoom > 1f) {
            float px = getResources().getDisplayMetrics().density;
            hintPaint.setTextSize(px * 12);
            // Setting a problem has no double-tap (quick taps on two holds must both count).
            String hint = String.format(java.util.Locale.ROOT, editing
                    ? "%.1fx  (tap here or pinch to fit)" : "%.1fx  (tap here or double-tap to fit)", zoom);
            float half = hintPaint.measureText(hint) / 2f + px * 10, mid = getWidth() / 2f;
            tmp.set(mid - half, getHeight() - px * 24, mid + half, getHeight() - px * 2);
            fillPaint.setColor(0xB0000000);
            canvas.drawRoundRect(tmp, px * 11, px * 11, fillPaint);
            canvas.drawText(hint, mid, getHeight() - px * 9, hintPaint);
        }
    }

    private void drawBoard(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        // Never right up against the edge: a clear strip stays at both sides (wider on a wide screen), a narrow one above and below.
        float px = getResources().getDisplayMetrics().density;
        // (With a column of buttons at each side the screen's edge is not next to it.)
        float side = between ? 2 * px : Math.min(Math.max(8 * px, w * 0.02f), w * 0.03f), end = Math.min(4 * px, h * 0.015f);
        cell = Math.min((w - 2 * side) / unitsWide(), (h - 2 * end) / unitsHigh());
        // The panel in the middle, not the panel with its row numbers, as far as the width allows.
        float spare = w - cell * unitsWide(), in = Math.min(side, spare / 2);
        ox = Math.max(in, Math.min(spare - in, w / 2f - cell * (panelLeft() + panelRight()) / 2f));
        oy = (h - cell * unitsHigh()) / 2f + cell * topSpace();

        String[] sets = mixed() ? Board.WALL_SETS : new String[]{setup};
        final int rows = rows();
        // Board panels, with a dot at every bolt hole.
        for (String set : sets) {
            if (Board.isShifted(set) && mixed()) continue;
            drawPanel(canvas, set, rows, panelPaint);
            drawWood(canvas, set, rows);
        }
        // The holds: each set's pictures, the offset sets half a hole over on the mixed wall.
        // A picture has half a hold of margin all round.
        // The boards first, then the offset sets on top of them.
        for (int pass = 0; pass < 2; pass++) {
            for (String set : sets) {
                boolean offset = mixed() && Board.isShifted(set);
                if (offset != (pass == 1)) continue;
                Bitmap b = forWidth(pictureFor(set), set + ":" + Board.onSetIds(set), cell * zoom * (Board.COLS + 1));
                if (b == null) continue;
                float left = ox + cell * (u(set, 0) - 1f), top = oy + cell * (v(set, rows) - 1f);
                photoRect.set(left, top, left + cell * (Board.COLS + 1), top + cell * (rows + 1));
                canvas.drawBitmap(b, null, photoRect, photoPaint);
            }
        }

        labelPaint.setTextSize(cell * (mixed() ? 0.45f : 0.42f));
        float textDy = labelPaint.getTextSize() * 0.35f;
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            for (int c = 0; c < Board.COLS; c++) {
                canvas.drawText(String.valueOf((char) ('A' + c)), ox + cell * (boardLeft(set) + c + 0.5f),
                        oy + cell * (rows + 0.95f + kickerHigh()) + textDy, labelPaint);
            }
        }
        for (int r = 1; r <= rows; r++) {
            canvas.drawText(String.valueOf(r), ox + cell * (mixed() ? 0.35f : NUMBER),
                    oy + cell * (rows - r + 0.5f) + textDy, labelPaint);
        }
        if (mixed()) {
            labelPaint.setTextSize(cell * 0.55f);
            canvas.drawText(Board.sideTitle('A'), ox + cell * (mixLeft() + 5.5f), oy - cell * 0.3f, labelPaint);
            if (Board.hasSide('B')) {
                canvas.drawText(Board.sideTitle('B'), ox + cell * (mixLeft() + 11 + gap() + 5.5f), oy - cell * 0.3f, labelPaint);
            }
        }

        if (pixels != null) {
            drawPixels(canvas, sets, rows);
            return;
        }
        climbFrame();
        climbDrawn = climbB;
        if (kickerShown || climber != null) drawKicker(canvas, sets, rows);
        drawSpots(canvas, sets, rows);
        if (problem != null && !dark) {
            drawHolds(canvas, problem.start, 0);
            drawHolds(canvas, problem.moves, 1);
            drawHolds(canvas, problem.end, 2);
            drawHolds(canvas, problem.feet, 3);
            if (beta != null) drawBeta(canvas);
        }
    }

    private final Rect woodPart = new Rect();
    private final android.graphics.Path woodEdge = new android.graphics.Path();
    private final Paint woodHole = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** A board of plywood: the sheets, the logo painted on them, and the bolt holes that have no hold. */
    private void drawWood(Canvas canvas, String set, int rows) {
        float left = ox + cell * (u(set, 0) - 0.5f), top = oy + cell * (v(set, rows) - 0.5f);
        float wide = cell * Board.COLS, high = cell * rows;
        Bitmap b = forWidth(photo("wood.webp"), "photo:wood.webp", wide * zoom);
        if (b != null) {
            // The low boards take the upper sheets; the right-hand board is turned over, so the two don't look alike.
            // They cover the whole panel (tmp, as drawPanel just left it), to its round corners.
            woodPart.set(0, 0, b.getWidth(), Math.min(b.getHeight(), b.getHeight() * rows / Board.ROWS));
            photoRect.set(tmp);
            canvas.save();
            if (!mixed()) {
                woodEdge.rewind();
                woodEdge.addRoundRect(tmp, cell * 0.25f, cell * 0.25f, android.graphics.Path.Direction.CW);
                canvas.clipPath(woodEdge);
            }
            if (Board.side(set) == 'B') canvas.scale(-1, 1, photoRect.centerX(), 0);
            canvas.drawBitmap(b, woodPart, photoRect, photoPaint);
            canvas.restore();
        }
        b = photo("wood_logo.webp");
        if (b != null) {
            float h = high * LOGO_HIGH, w = h * b.getWidth() / b.getHeight(), x = left + (wide - w) / 2, y = top + high * LOGO_AT - h / 2;
            photoRect.set(x, y, x + w, y + h);
            canvas.drawBitmap(forWidth(b, "photo:wood_logo.webp", w * zoom), null, photoRect, photoPaint);
        }
        woodHole.setColor(Color.rgb(64, 46, 30));
        for (int c = 0; c < Board.COLS; c++) {
            for (int row = 1; row <= rows; row++) {
                // (Beside a hold that is smaller than its bolt hole the dot would peep out.)
                if (Board.hasHold(set, (char) ('A' + c) + "" + row)) continue;
                canvas.drawCircle(ox + cell * u(set, c), oy + cell * v(set, row), cell * 0.07f, woodHole);
            }
        }
    }

    /** The logo on the plywood: its height and where its middle is, as parts of the board's height. */
    private static final float LOGO_HIGH = 10f / 18, LOGO_AT = 0.47f;

    /** A cross on each hold marked as missing, and a dot where one of our own jugs is. */
    private void drawSpots(Canvas canvas, String[] sets, int rows) {
        markPaint.setStyle(Paint.Style.STROKE);
        markPaint.setStrokeCap(Paint.Cap.ROUND);
        for (String set : sets) {
            for (String h : Board.missing(set)) {
                if (Board.row(h) > rows) continue;
                float x = ox + cell * u(set, Board.col(h)), y = oy + cell * v(set, Board.row(h)), r = cell * 0.3f;
                for (int pass = 0; pass < 2; pass++) {
                    markPaint.setColor(pass == 0 ? 0xE6FFFFFF : 0xFFC81E1E);
                    markPaint.setStrokeWidth(cell * (pass == 0 ? 0.2f : 0.1f));
                    canvas.drawLine(x - r, y - r, x + r, y + r, markPaint);
                    canvas.drawLine(x - r, y + r, x + r, y - r, markPaint);
                }
            }
            // Every jug of our own looks the same: one size, one colour, whatever the board.
            float jr = cell * 0.2f;
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= rows; r++) {
                    if (!Board.jugSpot(set, Board.name(c, r))) continue;
                    float x = ox + cell * u(set, c), y = oy + cell * v(set, r);
                    fillPaint.setColor(Board.JUG_COLOR);
                    canvas.drawCircle(x, y, jr, fillPaint);
                    markPaint.setColor(0xE6000000);
                    markPaint.setStrokeWidth(cell * 0.05f);
                    canvas.drawCircle(x, y, jr, markPaint);
                }
            }
        }
    }

    private void drawBeta(Canvas canvas) {
        betaPaint.setTextAlign(Paint.Align.CENTER);
        betaPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        for (java.util.Map.Entry<String, String> e : beta.entrySet()) {
            String token = e.getKey(), text = e.getValue();
            if (!uses(token)) continue;
            String set = Board.setOf(token, setup), h = Board.holdOf(token);
            if (Board.row(h) > rows()) continue;
            float x = ox + cell * u(set, Board.col(h)), y = oy + cell * v(set, Board.row(h));
            boolean dim = focus != null && !focus.contains(token);
            betaPaint.setTextSize(cell * (text.length() > 3 ? 0.3f : text.length() > 2 ? 0.38f : 0.5f));
            float dy = betaPaint.getTextSize() * 0.36f;
            betaPaint.setStyle(Paint.Style.STROKE);
            betaPaint.setStrokeWidth(cell * 0.12f);
            betaPaint.setColor(dim ? 0x70000000 : 0xFF000000);
            canvas.drawText(text, x, y + dy, betaPaint);
            betaPaint.setStyle(Paint.Style.FILL);
            betaPaint.setColor(dim ? 0x90FFFFFF : 0xFFFFFFFF);
            canvas.drawText(text, x, y + dy, betaPaint);
        }
    }

    /**
     * The background of a board. On the mixed wall the two panels meet in the middle; each has
     * room on its outer side for the offset set's holds.
     */
    private void drawPanel(Canvas canvas, String set, int rows, Paint paint) {
        // On the mixed wall a panel reaches out under the holds that lean off its board, and the
        // two panels meet in the middle.
        boolean a = Board.side(set) == 'A', last = !a || !Board.hasSide('B');
        float outL = !mixed() ? 0.1f : a ? mixLeft() - 0.7f : gap() > 0 ? 0.6f : 0f;
        float outR = !mixed() ? 0.1f : last ? mixRight() : gap() > 0 ? 0.6f : 0f;
        float l = ox + cell * (boardLeft(set) - outL);
        float r = ox + cell * (boardLeft(set) + 11 + outR);
        tmp.set(l, oy, r, oy + cell * (rows + 0.6f));
        if (mixed()) canvas.drawRect(tmp, paint);
        else canvas.drawRoundRect(tmp, cell * 0.25f, cell * 0.25f, paint);
    }

    /** A message letter: the board dimmed, with the lit LEDs glowing. */
    private void drawPixels(Canvas canvas, String[] sets, int rows) {
        fillPaint.setColor(0xB0000000);
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            int own = mixed() && Board.side(set) == 'B' && pixels.length > Board.COLS * rows ? Board.COLS * rows : 0;
            drawPanel(canvas, set, rows, fillPaint);
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= rows; r++) {
                    int i = own + c * rows + (r - 1);
                    if (i >= pixels.length || pixels[i] == 0) continue;
                    float x = ox + cell * u(set, c), y = oy + cell * v(set, r);
                    glowPaint.setColor((pixels[i] & 0x00ffffff) | 0x50000000);
                    canvas.drawCircle(x, y, cell * 0.48f, glowPaint);
                    glowPaint.setColor(pixels[i] | 0xFF000000);
                    canvas.drawCircle(x, y, cell * 0.3f, glowPaint);
                }
            }
        }
    }

    private void drawHolds(Canvas canvas, List<String> holds, int role) {
        final int rows = rows();
        for (String token : holds) {
            String set = Board.setOf(token, setup);
            String h = Board.holdOf(token);
            if (Board.row(h) > rows) continue;
            int color = Board.color(set, role, mixed(), Board.plainColors(mixed(), problem != null && problem.feetOn()));
            // Both holds of one light are used (and red isn't taken by the feet): it lights red, so they are drawn red too.
            if (mixed() && role < 3 && problem != null && problem.feet.isEmpty() && problem.litRed(token, setup)) color = Board.FOOT_RED;
            // Showing one move: the holds that aren't part of it step back.
            boolean dim = focus != null && beta != null && !focus.contains(token);
            if (dim) color = (color & 0x00ffffff) | 0x66000000;
            boolean shifted = mixed() && Board.isShifted(set);
            float radius = cell * (shifted ? 0.36f : 0.42f);
            float x = ox + cell * u(set, Board.col(h)), y = oy + cell * v(set, Board.row(h));
            ringPaint.setColor(color);
            ringPaint.setStrokeWidth(cell * 0.12f);
            fillPaint.setColor((color & 0x00ffffff) | (dim ? 0x00000000 : 0x40000000));
            // A dark edge round each ring, so it shows on any hold colour and on the red logo.
            outlinePaint.setStyle(Paint.Style.STROKE);
            outlinePaint.setColor(dim ? 0x40000000 : 0xE6000000);
            outlinePaint.setStrokeWidth(cell * 0.24f);
            if (shifted) {
                // Offset-set holds are squares, so they can't be mixed up with grid holds.
                tmp.set(x - radius, y - radius, x + radius, y + radius);
                canvas.drawRect(tmp, fillPaint);
                canvas.drawRect(tmp, outlinePaint);
                canvas.drawRect(tmp, ringPaint);
            } else {
                canvas.drawCircle(x, y, radius, fillPaint);
                canvas.drawCircle(x, y, radius, outlinePaint);
                canvas.drawCircle(x, y, radius, ringPaint);
            }
            // A hold for the feet only says so: red can also be the two holds of one light,
            // which have no letter. (Not under a label of the beta.)
            if (role == 3 && (beta == null || !beta.containsKey(token))) {
                betaPaint.setTextAlign(Paint.Align.CENTER);
                betaPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                betaPaint.setTextSize(cell * 0.5f);
                float dy = betaPaint.getTextSize() * 0.36f;
                betaPaint.setStyle(Paint.Style.STROKE);
                betaPaint.setStrokeWidth(cell * 0.12f);
                betaPaint.setColor(dim ? 0x70000000 : 0xFF000000);
                canvas.drawText("F", x, y + dy, betaPaint);
                betaPaint.setStyle(Paint.Style.FILL);
                betaPaint.setColor(dim ? 0x90FFFFFF : 0xFFFFFFFF);
                canvas.drawText("F", x, y + dy, betaPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            multiTouch = false;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN && !multiTouch) {
            // A second finger: this is a pinch, not a tap, double-tap or drag. Cancel the tap
            // detector so lifting the fingers afterwards doesn't count as a tap on a hold.
            multiTouch = true;
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            gestures.onTouchEvent(cancel);
            cancel.recycle();
        }
        if (!multiTouch) gestures.onTouchEvent(e);
        if (editing || e.getPointerCount() > 1 || zoom > 1f) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    /** True from a second finger going down until every finger is up. */
    private boolean multiTouch;

    private boolean uses(String token) {
        return problem != null && problem.uses(token);
    }

    /** A tap at a point in unzoomed view coordinates. */
    private void tapAt(float x, float y) {
        if (!editing || tapListener == null || cell <= 0) return;
        float tu = (x - ox) / cell, tv = (y - oy) / cell;
        String[] sets = mixed() ? Board.WALL_SETS : new String[]{setup};
        String best = null;
        // On the mixed wall the two sets are 0.7 of a hold apart: the nearest hold wins.
        float bestD = mixed() ? 0.55f * 0.55f : 0.7f * 0.7f;
        for (String set : sets) {
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1, rows = rows(); r <= rows; r++) {
                    String h = Board.name(c, r);
                    // A hold that isn't on the wall can still be taken out of a problem that has it.
                    if (!Board.hasHold(set, h) && !Board.jugSpot(set, h)
                            && !uses(mixed() ? Board.canonicalToken(set + ":" + h) : h)) continue;
                    float du = u(set, c) - tu, dv = v(set, r) - tv;
                    float d = du * du + dv * dv;
                    if (d < bestD) {
                        bestD = d;
                        best = mixed() ? Board.canonicalToken(set + ":" + h) : h;
                    }
                }
            }
        }
        if (best != null) tapListener.onHoldTap(best);
    }
}
