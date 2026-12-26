package local.boardlights;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The tutorial: a dark veil over the real screen with one thing left bright, a pointer that
 * goes to it and taps it, and a card that says what it is. Nothing under it can be touched.
 */
final class Tour extends FrameLayout {
    /** Finds the thing to point at; null if it isn't on screen. */
    interface Target {
        View get();
    }

    static final class Step {
        final String text;
        final Target target;
        final Runnable tap;         // what tapping it does, done when the step is left; may be null

        Step(String text, Target target, Runnable tap) {
            this.text = text;
            this.target = target;
            this.tap = tap;
        }
    }

    private final List<Step> steps;
    private final Runnable done;
    private final Paint veil = new Paint(), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hole = new RectF();
    private boolean hasHole;
    private final TextView pointer, text, count, next;
    private final LinearLayout card;
    private int at = -1;
    private boolean busy, over;
    private final float d;

    Tour(Activity a, List<Step> steps, Runnable done) {
        super(a);
        this.steps = steps;
        this.done = done;
        d = a.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClickable(true);         // nothing underneath gets a touch
        setFocusable(true);
        veil.setColor(0xB0000000);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3 * d);
        ring.setColor(0xFFF2A33A);

        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(14 * d);
        card.setBackground(bg);
        card.setElevation(8 * d);
        int p = (int) (14 * d);
        card.setPadding(p, p, p, (int) (8 * d));
        text = new TextView(a);
        text.setTextColor(Color.rgb(28, 28, 32));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        card.addView(text);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (8 * d), 0, 0);
        TextView skip = button(a, "Skip", false);
        skip.setOnClickListener(v -> finish());
        row.addView(skip);
        count = new TextView(a);
        count.setGravity(Gravity.CENTER);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        count.setTextColor(Color.GRAY);
        row.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        next = button(a, "Next \u25B6", true);
        next.setOnClickListener(v -> advance());
        row.addView(next);
        card.addView(row);
        LayoutParams lp = new LayoutParams((int) Math.min(420 * d, a.getResources().getDisplayMetrics().widthPixels - 24 * d), -2);
        lp.gravity = Gravity.CENTER;
        addView(card, lp);

        pointer = new TextView(a);
        pointer.setText("\uD83D\uDC46");
        pointer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        pointer.setElevation(10 * d);
        pointer.setVisibility(INVISIBLE);
        addView(pointer, new LayoutParams(-2, -2));
    }

    private TextView button(Activity a, String label, boolean filled) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(filled ? Color.WHITE : Color.rgb(60, 60, 70));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(22 * d);
        g.setColor(filled ? Color.rgb(25, 118, 210) : Color.rgb(236, 236, 240));
        t.setBackground(g);
        t.setPadding((int) (18 * d), (int) (10 * d), (int) (18 * d), (int) (10 * d));
        t.setMinWidth((int) (72 * d));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    void start() {
        show(0);
    }

    private void show(int i) {
        if (over) return;
        at = i;
        busy = false;
        Step s = steps.get(i);
        text.setText(s.text);
        count.setText((i + 1) + " of " + steps.size());
        next.setText(i == steps.size() - 1 ? "Done" : "Next \u25B6");
        place();
    }

    /** Puts the bright spot on the step's target, the card clear of it and the pointer on it. */
    void place() {
        if (over || at < 0 || getWidth() == 0) return;
        Step s = steps.get(at);
        View v = s.target == null ? null : s.target.get();
        hasHole = v != null && v.isShown() && v.getWidth() > 0;
        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        if (hasHole) {
            int[] me = new int[2], it = new int[2];
            getLocationInWindow(me);
            v.getLocationInWindow(it);
            float pad = 4 * d;
            hole.set(Math.max(0, it[0] - me[0] - pad), Math.max(0, it[1] - me[1] - pad),
                    Math.min(getWidth(), it[0] - me[0] + v.getWidth() + pad), Math.min(getHeight(), it[1] - me[1] + v.getHeight() + pad));
            hasHole = hole.width() > 0 && hole.height() > 0;
        }
        if (hasHole) {
            // The card goes to whichever side of the bright spot has more room.
            boolean below = hole.centerY() < getHeight() / 2f;
            float room = below ? getHeight() - hole.bottom : hole.top;
            if (room < 150 * d) {
                // The spot fills the screen (the board): the card sits over its lower part.
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.topMargin = 0;
                lp.bottomMargin = (int) (16 * d);
            } else if (below) {
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.topMargin = (int) (hole.bottom + 44 * d);
                lp.bottomMargin = 0;
            } else {
                lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                lp.bottomMargin = (int) (getHeight() - hole.top + 12 * d);
                lp.topMargin = 0;
            }
            float px = Math.min(hole.centerX(), getWidth() - 48 * d) - 14 * d;
            float py = Math.min(hole.centerY(), getHeight() - 60 * d);
            if (pointer.getVisibility() != VISIBLE) {
                pointer.setX(getWidth() / 2f);
                pointer.setY(getHeight() / 2f);
                pointer.setVisibility(VISIBLE);
            }
            pointer.animate().cancel();
            pointer.animate().x(px).y(py).scaleX(1).scaleY(1).setDuration(450).start();
        } else {
            lp.gravity = Gravity.CENTER;
            lp.topMargin = lp.bottomMargin = 0;
            pointer.setVisibility(INVISIBLE);
        }
        card.setLayoutParams(lp);
        invalidate();
    }

    private void advance() {
        if (busy || over) return;
        final Step s = steps.get(at);
        final int to = at + 1;
        busy = true;
        Runnable go = () -> {
            if (over) return;
            if (s.tap != null) s.tap.run();
            if (to >= steps.size()) {
                finish();
                return;
            }
            // The screen may have changed under the tap: wait for it to settle.
            postDelayed(() -> show(to), s.tap != null ? 350 : 0);
        };
        if (s.tap != null && hasHole) {
            // The tap: the finger dips.
            pointer.animate().cancel();
            pointer.animate().scaleX(0.75f).scaleY(0.75f).setDuration(140).withEndAction(() ->
                    pointer.animate().scaleX(1).scaleY(1).setDuration(140).start()).start();
            // Not as the animation's end: one that is cancelled (the screen is laid out anew) never ends, and Next would be dead.
            postDelayed(go, 290);
        } else {
            go.run();
        }
    }

    /** For a test's picture: straight to a step, without what the steps before it do. */
    void jump(int i) {
        show(Math.max(0, Math.min(steps.size() - 1, i)));
    }

    /** For a test: Next is pressed. Gives the step it was pressed on and what it says. */
    String pressNext() {
        String was = (at + 1) + " of " + steps.size() + (hasHole ? ", its target in sight" : ", no target") + ": " + text.getText();
        next.performClick();
        return was;
    }

    /** Out of the tour, from anywhere. */
    void skip() {
        finish();
    }

    private void finish() {
        if (over) return;
        over = true;
        pointer.animate().cancel();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        done.run();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) post(this::place);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (!hasHole) {
            c.drawRect(0, 0, w, h, veil);
            return;
        }
        c.drawRect(0, 0, w, hole.top, veil);
        c.drawRect(0, hole.bottom, w, h, veil);
        c.drawRect(0, hole.top, hole.left, hole.bottom, veil);
        c.drawRect(hole.right, hole.top, w, hole.bottom, veil);
        c.drawRoundRect(hole, 8 * d, 8 * d, ring);
    }
}
