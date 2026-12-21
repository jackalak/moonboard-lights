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
 * Draws one board (11 x 18 grid) or, in mixed mode, the whole home wall:
 * left board 2024 + 2016 (half a hole down-left), right board 2017 + 2019
 * (half a hole down-right). Holds are drawn in the colours their LEDs show.
 * In edit mode a tap reports the hold under the finger.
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
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint photoPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Photos of our boards (bg_*) and hold cut-outs for the offset sets on the mixed wall (cut_*).
    private static final java.util.Map<String, Bitmap> PHOTOS = new java.util.HashMap<>();

    private Bitmap photo(String name) {
        if (PHOTOS.containsKey(name)) return PHOTOS.get(name);
        Bitmap b = null;
        try (java.io.InputStream in = getContext().getAssets().open(name)) {
            b = BitmapFactory.decodeStream(in);
        } catch (java.io.IOException | OutOfMemoryError e) {
            b = null;
        }
        PHOTOS.put(name, b);
        return b;
    }

    /** The picture for a set: the full photo, or the cut-out of an offset set on the mixed wall. */
    private Bitmap pictureFor(String set) {
        if (mixed() && Board.isShifted(set)) return photo("cut_" + set + ".png");
        // Bought more holds? Show the photo of the board with every hold.
        if (Board.usesExtraSets(set)) {
            Bitmap all = photo("bg_" + set + "_all.jpg");
            if (all != null) return all;
        }
        return photo("bg_" + set + ".jpg");
    }
    private final RectF tmp = new RectF();
    private final RectF photoRect = new RectF();

    // Geometry from the last draw: screen x = ox + u * cell, y = oy + v * cell.
    private float ox, oy, cell;

    // Layout in hold units. Single board: label column, then 11 columns.
    // Wall: label column, left board, a gap, right board, half a hole spare.
    private static final float LABEL = 1f;
    private static final float GAP = 0.7f;
    /** Mixed wall: room left of board A for the row numbers (0.7) and the 2016 holds (0.6). */
    private static final float MIX_LEFT = 1.3f;

    // Pinch zoom and drag (screen = base * zoom + pan).
    private float zoom = 1f, panX = 0f, panY = 0f;
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;
    private final GestureDetector.SimpleOnGestureListener gestureListener;

    public BoardView(Context context) {
        super(context);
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
        boardPaint.setColor(Color.rgb(38, 38, 42));
        dotPaint.setColor(Color.rgb(105, 105, 115));
        shiftDotPaint.setColor(Color.rgb(150, 130, 90));
        labelPaint.setColor(Color.rgb(200, 200, 205));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        ringPaint.setStyle(Paint.Style.STROKE);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    /** Show a problem; setup is its hold set ("2016"...) or Board.MIXED. */
    public void setProblem(Problem p, String setup) {
        problem = p;
        this.setup = setup;
        invalidate();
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
        return Board.ROWS + 1.1f + topSpace();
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
        float v = Board.ROWS - row + 0.5f;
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
            labelPaint.setTextSize(getResources().getDisplayMetrics().density * 12);
            // Setting a problem has no double-tap (quick taps on two holds must both count).
            canvas.drawText(String.format(java.util.Locale.ROOT, editing
                            ? "%.1fx  (tap here or pinch to fit)" : "%.1fx  (tap here or double-tap to fit)", zoom),
                    getWidth() / 2f, getHeight() - labelPaint.getTextSize() * 0.6f, labelPaint);
        }
    }

    private void drawBoard(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        cell = Math.min(w / unitsWide(), h / unitsHigh());
        ox = (w - cell * unitsWide()) / 2f;
        oy = (h - cell * unitsHigh()) / 2f + cell * topSpace();

        String[] sets = mixed() ? Board.WALL_SETS : new String[]{setup};
        // Board panels.
        for (String set : sets) {
            if (Board.isShifted(set) && mixed()) continue;
            float l = ox + cell * (boardLeft(set) - (mixed() && Board.side(set) == 'A' ? 0.6f : 0.1f));
            float r = ox + cell * (boardLeft(set) + 11 + (mixed() && Board.side(set) == 'B' ? 0.6f : 0.1f));
            tmp.set(l, oy, r, oy + cell * (Board.ROWS + 0.6f));
            canvas.drawRoundRect(tmp, cell * 0.3f, cell * 0.3f, boardPaint);
            // The photos: the board itself, then (mixed wall) the offset set's holds on top.
            canvas.save();
            canvas.clipRect(tmp);
            for (String s2 : sets) {
                if (s2 == null || set == null) continue;
                if (Board.side(s2) != Board.side(set) && mixed()) continue;
                if (!mixed() && !s2.equals(set)) continue;
                Bitmap b = pictureFor(s2);
                if (b == null) continue;
                float left = ox + cell * (u(s2, 0) - 0.5f), top = oy + cell * (v(s2, Board.ROWS) - 0.5f);
                photoRect.set(left, top, left + cell * Board.COLS, top + cell * Board.ROWS);
                canvas.drawBitmap(b, null, photoRect, photoPaint);
            }
            canvas.restore();
        }

        labelPaint.setTextSize(cell * (mixed() ? 0.45f : 0.42f));
        float textDy = labelPaint.getTextSize() * 0.35f;
        for (String set : sets) {
            if (mixed() && Board.isShifted(set)) continue;
            for (int c = 0; c < Board.COLS; c++) {
                canvas.drawText(String.valueOf((char) ('A' + c)), ox + cell * (boardLeft(set) + c + 0.5f),
                        oy + cell * (Board.ROWS + 0.95f) + textDy, labelPaint);
            }
        }
        for (int r = 1; r <= Board.ROWS; r++) {
            canvas.drawText(String.valueOf(r), ox + cell * (mixed() ? 0.35f : LABEL / 2f),
                    oy + cell * (Board.ROWS - r + 0.5f) + textDy, labelPaint);
        }
        if (mixed()) {
            labelPaint.setTextSize(cell * 0.55f);
            canvas.drawText("A: 2024 + 2016", ox + cell * (MIX_LEFT + 5.5f), oy - cell * 0.3f, labelPaint);
            canvas.drawText("B: 2017 + 2019", ox + cell * (MIX_LEFT + 11 + GAP + 5.5f), oy - cell * 0.3f, labelPaint);
        }

        // Every hold position, so you can see where to tap.
        for (String set : sets) {
            boolean shifted = mixed() && Board.isShifted(set);
            Paint p = shifted ? shiftDotPaint : dotPaint;
            float dot = cell * (shifted ? 0.08f : 0.09f);
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= Board.ROWS; r++) {
                    if (pictureFor(set) != null) break;  // the photo shows the holds
                    if (!Board.hasHold(set, Board.name(c, r))) continue;
                    canvas.drawCircle(ox + cell * u(set, c), oy + cell * v(set, r), dot, p);
                }
            }
        }

        if (problem != null) {
            drawHolds(canvas, problem.start, 0);
            drawHolds(canvas, problem.moves, 1);
            drawHolds(canvas, problem.end, 2);
        }
    }

    private void drawHolds(Canvas canvas, List<String> holds, int role) {
        for (String token : holds) {
            String set = Board.setOf(token, setup);
            String h = Board.holdOf(token);
            int color = Board.color(set, role, mixed());
            // Both holds of one LED are used: it lights red, so draw them red too.
            if (problem != null && problem.litRed(token, setup)) color = 0xFFEB2828;
            boolean shifted = mixed() && Board.isShifted(set);
            float radius = cell * (shifted ? 0.36f : 0.42f);
            float x = ox + cell * u(set, Board.col(h)), y = oy + cell * v(set, Board.row(h));
            if (shifted) {
                // Show which LED this hold uses: a short line to its hole on the main grid
                // (half a hole up and to the right on A, up and to the left on B).
                String main = Board.side(set) == 'A' ? "2024" : "2017";
                float lx = ox + cell * u(main, Board.col(h)), ly = oy + cell * v(main, Board.row(h));
                outlinePaint.setStyle(Paint.Style.STROKE);
                outlinePaint.setColor(0xCC000000);
                outlinePaint.setStrokeWidth(cell * 0.16f);
                canvas.drawLine(x, y, lx, ly, outlinePaint);
                ringPaint.setColor(color);
                ringPaint.setStrokeWidth(cell * 0.07f);
                canvas.drawLine(x, y, lx, ly, ringPaint);
                fillPaint.setColor(color | 0xFF000000);
                canvas.drawCircle(lx, ly, cell * 0.1f, outlinePaint);
                canvas.drawCircle(lx, ly, cell * 0.1f, fillPaint);
            }
            ringPaint.setColor(color);
            ringPaint.setStrokeWidth(cell * 0.12f);
            fillPaint.setColor((color & 0x00ffffff) | 0x55000000);
            // A dark edge round each ring, so it shows on any hold colour.
            outlinePaint.setStyle(Paint.Style.STROKE);
            outlinePaint.setColor(0xCC000000);
            outlinePaint.setStrokeWidth(cell * 0.22f);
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

    /** A tap at a point in unzoomed view coordinates. */
    private void tapAt(float x, float y) {
        if (!editing || tapListener == null || cell <= 0) return;
        float tu = (x - ox) / cell, tv = (y - oy) / cell;
        String[] sets = mixed() ? Board.WALL_SETS : new String[]{setup};
        String best = null;
        float bestD = mixed() ? 0.36f * 0.36f : 0.7f * 0.7f;
        for (String set : sets) {
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1; r <= Board.ROWS; r++) {
                    String h = Board.name(c, r);
                    if (!Board.hasHold(set, h)) continue;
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
