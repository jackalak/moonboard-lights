package local.boardlights;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * The walkthrough: a card over the real screen that says what to tap, a ring around the thing
 * it means, and nothing else in the way. Touches go through to the app: the user does every
 * step, and the card moves on when the app shows that the step was done. (The short tutorial,
 * Tour, is the other way round: it taps for you and nothing under it can be touched.)
 */
final class Guide extends FrameLayout {
    /** Finds the thing to ring; null if it isn't on screen. */
    interface Target {
        View get();
    }

    interface Check {
        boolean ok();
    }

    /** A step's words, asked for again and again: they may follow what is on screen. */
    interface Words {
        String get();
    }

    interface Events {
        /** The user wants another part: show the list of parts. */
        void choose();

        /** A part was gone through to its end. */
        void finished(int chapter);

        /** A step comes up: the app goes to the screen it is about (Step.place), if it isn't there. */
        void arrive(Step s);

        /** Whether the app is on the screen the step is about. */
        boolean fits(Step s);

        /** It is over: stopped, or the last step was done. */
        void over(boolean all);
    }

    /** The screens a step can be about: whichever is up, the start screen, or the app behind it. */
    static final int ANY = 0, START = 1, APP = 2;

    static final class Step {
        int chapter;
        Words words;
        Target target;
        Check done;             // null: a step that is only read, Next goes on
        Check when;             // the step is left out when this says no (a button that is switched off, another layout)
        Runnable enter;         // run when the step comes up: notes how things stand, or puts right what it needs
        Runnable after;         // run once the user has done it
        Runnable auto;          // what a test does in the user's place; without one a test taps the target
        boolean must;           // not passed over when it is found done on arrival
        int place;              // the screen it is about: ANY, START or APP
        Runnable skip;          // what Skip does in the user's place, where the steps after it need it done

        Step enter(Runnable r) {
            enter = r;
            return this;
        }

        Step after(Runnable r) {
            after = r;
            return this;
        }

        Step auto(Runnable r) {
            auto = r;
            return this;
        }

        Step skip(Runnable r) {
            skip = r;
            return this;
        }

        Step must() {
            must = true;
            return this;
        }

        Step when(Check c) {
            final Check before = when;
            when = before == null ? c : () -> before.ok() && c.ok();
            return this;
        }
    }

    private final Activity activity;
    private final Handler main;
    private final List<String> chapters;
    private final List<Step> steps;
    private final Events events;
    private final float d;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF hole = new RectF();
    private boolean hasHole;
    private float pulse;
    private final ValueAnimator beat;
    private final LinearLayout card;
    private final TextView part, count, text, go, stop, flipButton;
    private int at = -1;
    private boolean over;
    private Boolean top;            // where the user put the card; null: away from the ring
    private String said = "";
    private long doneAt;            // when the step was seen done: the card shows it for a moment

    // A test: every step is done by its own stand-in, and what happened is kept.
    private boolean auto;
    private int autoStop = -1;
    private Runnable autoReached;
    private long autoUntil;
    private boolean autoFired;
    final List<String> log = new ArrayList<>();
    private int ranOk, ranBad, ranNone;

    Guide(Activity a, Handler main, List<String> chapters, List<Step> steps, Events events) {
        super(a);
        activity = a;
        this.main = main;
        this.chapters = chapters;
        this.steps = steps;
        this.events = events;
        d = a.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        // Not clickable: what is under it is used as always.
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3 * d);
        ring.setColor(0xFFF2A33A);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeWidth(3 * d);
        glow.setColor(0xFFF2A33A);

        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(14 * d);
        bg.setStroke((int) (1.5f * d), 0xFFF2A33A);
        card.setBackground(bg);
        card.setElevation(10 * d);
        card.setClickable(true);        // a touch on the card itself stays on the card
        int p = (int) (12 * d);
        card.setPadding(p, (int) (8 * d), p, (int) (6 * d));

        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        part = new TextView(a);
        part.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        part.setTextColor(Color.rgb(21, 101, 192));
        part.setTypeface(Typeface.DEFAULT_BOLD);
        part.setMaxLines(1);
        part.setEllipsize(android.text.TextUtils.TruncateAt.END);
        part.setPadding(0, (int) (4 * d), 0, (int) (4 * d));
        part.setOnClickListener(v -> events.choose());
        part.setContentDescription("Go to another part of the walkthrough");
        head.addView(part, new LinearLayout.LayoutParams(0, -2, 1));
        count = new TextView(a);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        count.setTextColor(Color.GRAY);
        head.addView(count);
        card.addView(head);

        text = new TextView(a);
        text.setTextColor(Color.rgb(28, 28, 32));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setLineSpacing(2 * d, 1);
        card.addView(text);

        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, (int) (6 * d), 0, 0);
        stop = button("Stop", false);
        stop.setOnClickListener(v -> finish(false));
        row.addView(stop);
        flipButton = button("\u21C5", false);
        flipButton.setContentDescription("Move this card to the other end of the screen");
        flipButton.setOnClickListener(v -> {
            LayoutParams lp = (LayoutParams) card.getLayoutParams();
            top = (lp.gravity & Gravity.VERTICAL_GRAVITY_MASK) != Gravity.TOP;
            place();
        });
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-2, -2);
        fl.leftMargin = (int) (6 * d);
        row.addView(flipButton, fl);
        row.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
        go = button("Next \u25B8", true);
        go.setOnClickListener(v -> {
            if (over || at < 0 || doneAt != 0) return;
            Step s = steps.get(at);
            if (s.done != null && s.skip != null && !ok(s.done)) run(s.skip, "skip");
            if (!over) show(at + 1);
        });
        row.addView(go);
        card.addView(row);
        card.setVisibility(INVISIBLE);
        LayoutParams lp = new LayoutParams((int) Math.min(460 * d, a.getResources().getDisplayMetrics().widthPixels - 16 * d), -2);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = lp.topMargin = (int) (8 * d);
        addView(card, lp);

        beat = ValueAnimator.ofFloat(0, 1);
        beat.setDuration(1200);
        beat.setRepeatCount(ValueAnimator.INFINITE);
        beat.addUpdateListener(v -> {
            pulse = (Float) v.getAnimatedValue();
            if (hasHole) invalidate();
        });
    }

    private TextView button(String label, boolean filled) {
        TextView t = new TextView(activity);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(filled ? Color.WHITE : Color.rgb(60, 60, 70));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(20 * d);
        g.setColor(filled ? Color.rgb(25, 118, 210) : Color.rgb(236, 236, 240));
        t.setBackground(g);
        t.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        t.setMinWidth((int) (56 * d));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    List<String> chapters() {
        return chapters;
    }

    int chapter() {
        return at < 0 ? -1 : steps.get(Math.min(at, steps.size() - 1)).chapter;
    }

    /** The words of the step that is up, as a dialog shows them. */
    CharSequence words() {
        return at < 0 || over ? "" : bold("Step " + (at + 1) + ": " + said);
    }

    /** Text between two * is bold. */
    static CharSequence bold(String s) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        boolean on = false;
        int from = 0;
        for (String piece : s.split("\\*", -1)) {
            from = b.length();
            b.append(piece);
            if (on) b.setSpan(new StyleSpan(Typeface.BOLD), from, b.length(), 0);
            on = !on;
        }
        return b;
    }

    /** Starts at the first step of a part. */
    void go(int chapter) {
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).chapter == chapter) {
                show(i);
                return;
            }
        }
    }

    /** A test: every part from this one on, each step done by its stand-in; it stops for a picture at a step of that part. */
    void run(int chapter, int stopAt, Runnable reached) {
        auto = true;
        autoStop = stopAt;
        autoReached = reached;
        go(chapter);
    }

    int at() {
        return at;
    }

    boolean skipping;               // a test: every step is passed over with the card's own button

    private void show(int i) {
        if (over) return;
        main.removeCallbacks(tick);
        // Steps that are found done on arrival are passed over: the app is already there.
        while (true) {
            if (i >= steps.size()) {
                if (at >= 0) events.finished(steps.get(at).chapter);
                finish(true);
                return;
            }
            Step s = steps.get(i);
            if (s.when != null && !ok(s.when)) {
                // Not on this device as it is set up.
                i++;
                continue;
            }
            if (at >= 0 && at < steps.size() && s.chapter != steps.get(at).chapter && i > at) events.finished(steps.get(at).chapter);
            at = i;
            doneAt = 0;
            events.arrive(s);
            if (over) return;
            if (s.enter != null) run(s.enter, "enter");
            if (over) return;
            if (s.done != null && !s.must && ok(s.done)) {
                if (auto) note("already so");
                i++;
                continue;
            }
            break;
        }
        Step s = steps.get(at);
        part.setText((s.chapter + 1) + " \u00B7 " + chapters.get(s.chapter) + "  \u25BE");
        count.setText((at + 1) + " of " + steps.size());
        go.setText(s.done == null ? (at == steps.size() - 1 ? "Done" : "Next \u25B8") : "Skip \u25B8");
        GradientDrawable g = (GradientDrawable) go.getBackground();
        g.setColor(s.done == null ? Color.rgb(25, 118, 210) : Color.rgb(236, 236, 240));
        go.setTextColor(s.done == null ? Color.WHITE : Color.rgb(60, 60, 70));
        said = "";
        say();
        card.setVisibility(VISIBLE);
        View v = find(s);
        if (seen(v) && v.isShown()) {
            // In a row that scrolls sideways it may be out of sight.
            v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
        }
        place();
        if (!beat.isStarted()) beat.start();
        if (auto) {
            if (autoStop >= 0 && at + 1 >= autoStop) {
                // Here the test wants its picture: from now on it is as the user has it.
                auto = false;
                note("stopped here for the picture");
                if (autoReached != null) main.postDelayed(autoReached, 500);
            }
            autoFired = false;
            autoUntil = SystemClock.uptimeMillis() + 12000;
        }
        main.postDelayed(tick, auto ? 120 : 250);
    }

    private boolean ok(Check c) {
        try {
            return c.ok();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private View find(Step s) {
        try {
            return s.target == null ? null : s.target.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** In sight as far as the views say: it and everything it sits in are showing. */
    static boolean seen(View v) {
        if (v == null) return false;
        View x = v;
        // Up to the window's own top view, which is not asked: the system hides that one while the screen is off.
        while (x.getParent() instanceof View) {
            if (x.getVisibility() != VISIBLE) return false;
            x = (View) x.getParent();
        }
        return true;
    }

    private void run(Runnable r, String what) {
        try {
            r.run();
        } catch (RuntimeException e) {
            android.util.Log.w("BoardLights", "walkthrough step " + (at + 1) + " " + what, e);
            if (auto) note("FAILED in " + what + ": " + e);
        }
    }

    private void say() {
        if (at < 0 || at >= steps.size()) return;
        String now;
        try {
            now = steps.get(at).words.get();
        } catch (RuntimeException e) {
            now = said;
        }
        if (now == null || now.equals(said)) return;
        said = now;
        text.setText(bold(now));
        Dlg.say(words());
    }

    private void note(String what) {
        Step s = steps.get(at);
        String words;
        try {
            words = s.words.get();
        } catch (RuntimeException e) {
            words = said;
        }
        String line = "step " + (at + 1) + " [" + (s.chapter + 1) + "] " + what + " | " + String.valueOf(words).replace("*", "").replace('\n', ' ');
        line = line.length() > 150 ? line.substring(0, 150) : line;
        log.add(line);
        android.util.Log.i("BoardLights", "guide " + line);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (over || at < 0) return;
            Step s = steps.get(at);
            long now = SystemClock.uptimeMillis();
            if (doneAt != 0) {
                if (now - doneAt >= (auto ? 0 : 550)) {
                    show(at + 1);
                    return;
                }
            } else if (s.done != null && ok(s.done)) {
                // Done: a tick on the card for a moment, then the next step.
                doneAt = now;
                if (s.after != null) Guide.this.run(s.after, "after");
                text.setText(bold("\u2713 " + said));
                text.setTextColor(Color.rgb(0, 130, 60));
                main.postDelayed(() -> text.setTextColor(Color.rgb(28, 28, 32)), 560);
                if (auto) {
                    ranOk++;
                    note("done");
                }
            } else if (s.place == START && s.chapter == 0 && !events.fits(s)) {
                // Begin was tapped before this part was through: on with the next one, in the app.
                go(1);
                return;
            } else if (auto) {
                autoStep(s, now);
                if (over || steps.get(at) != s) return;
            }
            say();
            place();
            main.postDelayed(this, auto ? 120 : 250);
        }
    };

    private void autoStep(Step s, long now) {
        View v = find(s);
        boolean seen = seen(v);
        if (skipping) {
            // A user who only ever taps Next and Skip: the app has to be on the right screen all the same.
            if (events.fits(s)) ranOk++;
            else ranBad++;
            note((events.fits(s) ? "skipped" : "WRONG SCREEN") + (s.target != null && !seen ? ", its target is not in sight" : ""));
            go.performClick();
            return;
        }
        if (s.done == null) {
            note(s.target == null ? "read" : seen ? "read, its target is there" : "read, TARGET MISSING");
            if (s.target != null && !seen) ranBad++;
            show(at + 1);
        } else if (!autoFired) {
            autoFired = true;
            if (s.target != null && !seen && s.auto == null) {
                ranBad++;
                note("TARGET MISSING, nothing to tap");
                show(at + 1);
            } else if (s.auto != null) {
                if (s.target != null && !seen) note("its target is not in sight");
                run(s.auto, "its stand-in");
            } else if (v != null) {
                v.performClick();
            } else {
                ranNone++;
                note("no stand-in: not tried");
                show(at + 1);
            }
        } else if (now > autoUntil) {
            ranBad++;
            note("NOT DONE in 12 s");
            show(at + 1);
        }
    }

    /** What a test's run came to. */
    String summary() {
        return steps.size() + " steps: " + ranOk + " done, " + ranBad + " wrong, " + ranNone + " not tried";
    }

    /** Puts the ring on the step's target and the card clear of it. */
    void place() {
        if (over || at < 0 || getWidth() == 0) return;
        Step s = steps.get(at);
        View v = Dlg.any() ? null : find(s);
        boolean had = hasHole;
        hasHole = seen(v) && v.getWidth() > 0;
        if (hasHole) {
            int[] me = new int[2], it = new int[2];
            getLocationInWindow(me);
            v.getLocationInWindow(it);
            float pad = 3 * d;
            hole.set(Math.max(pad, it[0] - me[0] - pad), Math.max(pad, it[1] - me[1] - pad),
                    Math.min(getWidth() - pad, it[0] - me[0] + v.getWidth() + pad), Math.min(getHeight() - pad, it[1] - me[1] + v.getHeight() + pad));
            hasHole = hole.width() > 0 && hole.height() > 0;
        }
        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        // The card goes to the end of the screen the ring is not at, unless the user moved it.
        boolean up = top != null ? top : hasHole && hole.centerY() > getHeight() * 0.55f;
        int want = (up ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        if (lp.gravity != want) {
            lp.gravity = want;
            card.setLayoutParams(lp);
        }
        // With the keyboard up, a card at the bottom moves up to stay in sight.
        float lift = 0;
        if (!up && hasWindowFocus()) {
            Rect vis = new Rect();
            int[] me = new int[2];
            getWindowVisibleDisplayFrame(vis);
            getLocationOnScreen(me);
            lift = Math.max(0, me[1] + getHeight() - vis.bottom);
            if (lift > getHeight() * 0.6f) lift = 0;
        }
        if (card.getTranslationY() != -lift) card.setTranslationY(-lift);
        if (hasHole || had) invalidate();
    }

    /** Stops it, from outside. */
    void end() {
        if (over) return;
        over = true;
        close();
    }

    private void finish(boolean all) {
        if (over) return;
        over = true;
        close();
        events.over(all);
    }

    private void close() {
        main.removeCallbacks(tick);
        beat.cancel();
        if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        card.getLayoutParams().width = (int) Math.min(460 * d, MeasureSpec.getSize(widthSpec) - 16 * d);
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) post(this::place);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!hasHole || over) return;
        c.drawRoundRect(hole, 9 * d, 9 * d, ring);
        // A second ring that grows and fades: it draws the eye.
        float grow = pulse * 7 * d;
        glow.setAlpha((int) (150 * (1 - pulse)));
        c.drawRoundRect(hole.left - grow, hole.top - grow, hole.right + grow, hole.bottom + grow, 9 * d + grow, 9 * d + grow, glow);
    }
}
