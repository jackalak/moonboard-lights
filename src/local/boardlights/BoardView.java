package local.boardlights;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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
    private static final int PICTURE_CELL = 56;
    private static final java.util.LinkedHashMap<String, Bitmap> PICTURES =
            new java.util.LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> e) {
                    return size() > 6;
                }
            };
    private static final java.util.Set<String> LOADING = new java.util.HashSet<>();
    private static final java.util.Set<BoardView> VIEWS =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<BoardView, Boolean>());
    private static final java.util.concurrent.ExecutorService LOADER =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Let the pictures go (they load again when a board is drawn). */
    static void freePictures() {
        synchronized (PICTURES) {
            PICTURES.clear();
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
            synchronized (PICTURES) {
                if (out != null) PICTURES.put(key, out);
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
            synchronized (PICTURES) {
                // A failure isn't kept: the next time the board is drawn it tries again.
                if (out != null) PICTURES.put(key, out);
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

    // Lights to show without a problem (a letter of a message): colour per LED, 0 = off.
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
    public void setBeta(java.util.Map<String, String> labels, java.util.Set<String> focus) {
        beta = labels;
        this.focus = focus;
        invalidate();
    }

    private final RectF tmp = new RectF();
    private final RectF photoRect = new RectF();

    // Geometry from the last draw: screen x = ox + u * cell, y = oy + v * cell.
    private float ox, oy, cell;

    // Layout in hold units. Single board: label column, then 11 columns.
    // Wall: label column, left board, a gap, right board, half a hole spare.
    private static final float LABEL = 1f;
    private static final float GAP = 0f;       // our two boards touch: the grid carries on across
    /** Mixed wall: room left of board A for the row numbers (0.7) and the 2016 holds (0.6). */
    private static final float MIX_LEFT = 1.3f;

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
        panelPaint.setColor(Color.rgb(232, 184, 40));       // MoonBoard yellow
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
        return mixed() ? MIX_LEFT + 11 + GAP + 11 + 0.6f : LABEL + 11;
    }

    private float unitsHigh() {
        return rows() + 1.1f + topSpace();
    }

    /** Room above the wall for the "A: ..." / "B: ..." titles. */
    private float topSpace() {
        return mixed() ? 0.8f : 0f;
    }

    /** Left edge (in units) of the board a set sits on. */
    private float boardLeft(String set) {
        if (!mixed()) return LABEL;
        return Board.side(set) == 'A' ? MIX_LEFT : MIX_LEFT + 11 + GAP;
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
        cell = Math.min(w / unitsWide(), h / unitsHigh());
        ox = (w - cell * unitsWide()) / 2f;
        oy = (h - cell * unitsHigh()) / 2f + cell * topSpace();

        String[] sets = mixed() ? Board.WALL_SETS : new String[]{setup};
        final int rows = rows();
        // Board panels, with a dot at every bolt hole.
        for (String set : sets) {
            if (Board.isShifted(set) && mixed()) continue;
            // Under a photo the panel takes the photo's yellow, so its edges don't show.
            panelPaint.setColor(Board.photoName(set) != null ? Color.rgb(238, 223, 80) : Color.rgb(232, 184, 40));
            drawPanel(canvas, set, rows, panelPaint);
            // A photo covers the grid: no use drawing the dots under it.
            String photo = Board.photoName(set);
            if (photo != null && photo(photo) != null) continue;
            float dot = cell * 0.07f;
            for (int c = 0; c < Board.COLS; c++) {
                for (int row = 1; row <= rows; row++) {
                    canvas.drawCircle(ox + cell * u(set, c), oy + cell * v(set, row), dot, dotPaint);
                }
            }
        }
        // The holds: each set's pictures, the offset sets half a hole over on the mixed wall.
        // A picture has half a hold of margin all round.
        // Where we have a photo of the board with exactly these hold sets, the photo is used
        // (and, for an offset set, its holds cut out of its photo). The boards first, then the
        // offset sets on top of them.
        for (int pass = 0; pass < 2; pass++) {
            for (String set : sets) {
                boolean offset = mixed() && Board.isShifted(set);
                if (offset != (pass == 1)) continue;
                String name = offset ? Board.cutoutName(set) : Board.photoName(set);
                if (name != null) {
                    Bitmap b = photo(name);
                    if (b == null) continue;
                    // A photo covers the grid exactly.
                    float left = ox + cell * (u(set, 0) - 0.5f), top = oy + cell * (v(set, rows) - 0.5f);
                    photoRect.set(left, top, left + cell * Board.COLS, top + cell * rows);
                    canvas.drawBitmap(b, null, photoRect, photoPaint);
                } else {
                    Bitmap b = pictureFor(set);
                    if (b == null) continue;
                    float left = ox + cell * (u(set, 0) - 1f), top = oy + cell * (v(set, rows) - 1f);
                    photoRect.set(left, top, left + cell * (Board.COLS + 1), top + cell * (rows + 1));
                    canvas.drawBitmap(b, null, photoRect, photoPaint);
                }
            }
        }

        labelPaint.setTextSize(cell * (mixed() ? 0.45f : 0.42f));
        float textDy = labelPaint.getTextSize() * 0.35f;
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            for (int c = 0; c < Board.COLS; c++) {
                canvas.drawText(String.valueOf((char) ('A' + c)), ox + cell * (boardLeft(set) + c + 0.5f),
                        oy + cell * (rows + 0.95f) + textDy, labelPaint);
            }
        }
        for (int r = 1; r <= rows; r++) {
            canvas.drawText(String.valueOf(r), ox + cell * (mixed() ? 0.35f : LABEL / 2f),
                    oy + cell * (rows - r + 0.5f) + textDy, labelPaint);
        }
        if (mixed()) {
            labelPaint.setTextSize(cell * 0.55f);
            canvas.drawText("A: 2024 + 2016", ox + cell * (MIX_LEFT + 5.5f), oy - cell * 0.3f, labelPaint);
            canvas.drawText("B: 2017 + 2019", ox + cell * (MIX_LEFT + 11 + GAP + 5.5f), oy - cell * 0.3f, labelPaint);
        }

        if (pixels != null) {
            drawPixels(canvas, sets, rows);
            return;
        }
        drawSpots(canvas, sets, rows);
        if (problem != null) {
            drawHolds(canvas, problem.start, 0);
            drawHolds(canvas, problem.moves, 1);
            drawHolds(canvas, problem.end, 2);
            drawHolds(canvas, problem.feet, 3);
            if (beta != null) drawBeta(canvas);
        }
    }

    /** A cross on each hold marked as missing, and a small ring where one of our own jugs is. */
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
            if (!Board.jugs) continue;
            markPaint.setColor(0xB0FFFFFF);
            markPaint.setStrokeWidth(cell * 0.06f);
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= rows; r++) {
                    if (!Board.jugSpot(set, Board.name(c, r))) continue;
                    canvas.drawCircle(ox + cell * u(set, c), oy + cell * v(set, r), cell * 0.2f, markPaint);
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
        float l = ox + cell * (boardLeft(set) - (!mixed() ? 0.1f : Board.side(set) == 'A' ? 0.6f : 0f));
        float r = ox + cell * (boardLeft(set) + 11 + (!mixed() ? 0.1f : Board.side(set) == 'B' ? 0.6f : 0f));
        tmp.set(l, oy, r, oy + cell * (rows + 0.6f));
        if (mixed()) canvas.drawRect(tmp, paint);
        else canvas.drawRoundRect(tmp, cell * 0.25f, cell * 0.25f, paint);
    }

    /** A message letter: the board dimmed, with the lit LEDs glowing. */
    private void drawPixels(Canvas canvas, String[] sets, int rows) {
        fillPaint.setColor(0xB0000000);
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            drawPanel(canvas, set, rows, fillPaint);
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= rows; r++) {
                    int i = c * rows + (r - 1);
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
            int color = Board.color(set, role, mixed());
            // Showing one move: the holds that aren't part of it step back.
            boolean dim = focus != null && beta != null && !focus.contains(token);
            if (dim) color = (color & 0x00ffffff) | 0x66000000;
            boolean shifted = mixed() && Board.isShifted(set);
            float radius = cell * (shifted ? 0.36f : 0.42f);
            float x = ox + cell * u(set, Board.col(h)), y = oy + cell * v(set, Board.row(h));
            ringPaint.setColor(color);
            ringPaint.setStrokeWidth(cell * 0.12f);
            fillPaint.setColor((color & 0x00ffffff) | (dim ? 0x00000000 : 0x40000000));
            // A dark edge round each ring, so it shows on any hold colour and on the yellow.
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
