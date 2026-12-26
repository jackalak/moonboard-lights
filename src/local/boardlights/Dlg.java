package local.boardlights;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Adapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * The app's dialogs are made with this in place of AlertDialog.Builder. It is the same thing,
 * and it keeps track of which dialogs are open and what they are called, so that the
 * walkthrough can tell where the user is, and can say its step inside the dialog: the screen
 * behind a dialog is dimmed, and the walkthrough's own card with it.
 */
final class Dlg extends AlertDialog.Builder {
    private static final class Open {
        WeakReference<AlertDialog> dialog;
        WeakReference<TextView> banner;
        String title;
    }

    private static final List<Open> made = new ArrayList<>();
    /** Run whenever a dialog is made: the screen shows something else now. */
    static Runnable opened;
    private static CharSequence words;      // the walkthrough's step; null when none is running

    private final Context context;
    private CharSequence title;

    Dlg(Context c) {
        super(c);
        context = c;
    }

    @Override
    public AlertDialog.Builder setTitle(CharSequence t) {
        title = t;
        return super.setTitle(t);
    }

    @Override
    public AlertDialog create() {
        if (opened != null) opened.run();
        TextView banner = null;
        if (words != null) {
            // The walkthrough is on: its step goes above the dialog's own title.
            float d = context.getResources().getDisplayMetrics().density;
            LinearLayout head = new LinearLayout(context);
            head.setOrientation(LinearLayout.VERTICAL);
            banner = new TextView(context);
            banner.setText(words);
            banner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            banner.setTextColor(Color.rgb(60, 40, 0));
            banner.setBackgroundColor(0xFFFFE9C4);
            banner.setLineSpacing(2 * d, 1);
            banner.setPadding((int) (20 * d), (int) (10 * d), (int) (20 * d), (int) (10 * d));
            head.addView(banner, new LinearLayout.LayoutParams(-1, -2));
            if (title != null && title.length() > 0) {
                TextView t = new TextView(context);
                t.setText(title);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
                t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                t.setTextColor(Color.rgb(28, 28, 32));
                t.setPadding((int) (24 * d), (int) (14 * d), (int) (24 * d), (int) (2 * d));
                head.addView(t, new LinearLayout.LayoutParams(-1, -2));
            }
            setCustomTitle(head);
        }
        AlertDialog a = super.create();
        Open o = new Open();
        o.dialog = new WeakReference<>(a);
        o.banner = banner == null ? null : new WeakReference<>(banner);
        o.title = title == null ? "" : title.toString();
        synchronized (made) {
            for (int i = made.size() - 1; i >= 0; i--) if (made.get(i).dialog.get() == null) made.remove(i);
            while (made.size() >= 16) made.remove(0);
            made.add(o);
        }
        return a;
    }

    /** The walkthrough's step, shown in the dialogs that are open and in those opened from now on. Null: it is over. */
    static void say(CharSequence step) {
        words = step == null || step.length() == 0 ? null : step;
        synchronized (made) {
            for (Open o : made) {
                TextView b = o.banner == null ? null : o.banner.get();
                if (b == null) continue;
                if (words == null) b.setVisibility(View.GONE);
                else b.setText(words);
            }
        }
    }

    /** The dialog opened last that is still open. */
    static AlertDialog top() {
        synchronized (made) {
            for (int i = made.size() - 1; i >= 0; i--) {
                AlertDialog a = made.get(i).dialog.get();
                if (a != null && a.isShowing()) return a;
            }
        }
        return null;
    }

    static boolean any() {
        return top() != null;
    }

    /** Is a dialog open whose title begins like this? */
    static boolean open(String start) {
        synchronized (made) {
            for (Open o : made) {
                AlertDialog a = o.dialog.get();
                if (a != null && a.isShowing() && o.title.startsWith(start)) return true;
            }
        }
        return false;
    }

    /** The title of the dialog on top; "" when it has none or none is open. */
    static String title() {
        synchronized (made) {
            for (int i = made.size() - 1; i >= 0; i--) {
                AlertDialog a = made.get(i).dialog.get();
                if (a != null && a.isShowing()) return made.get(i).title;
            }
        }
        return "";
    }

    // ---- what a test does in the user's place

    /** Presses one of the three buttons of the dialog on top. */
    static boolean press(int which) {
        AlertDialog a = top();
        View b = a == null ? null : a.getButton(which);
        return b != null && b.getVisibility() == View.VISIBLE && b.performClick();
    }

    /** Taps the row, button, box or text of the dialog on top that begins like this. */
    static boolean tap(String start) {
        AlertDialog a = top();
        if (a == null) return false;
        ListView l = a.getListView();
        Adapter ad = l == null ? null : l.getAdapter();
        if (ad != null) {
            for (int i = 0; i < ad.getCount(); i++) {
                Object it = ad.getItem(i);
                if (it != null && it.toString().startsWith(start)) {
                    l.performItemClick(null, i, ad.getItemId(i));
                    return true;
                }
            }
        }
        View v = a.getWindow() == null ? null : find(inside(a.getWindow().getDecorView()), start, true);
        return v != null && v.performClick();
    }

    /** Types into the first text box of the dialog on top. */
    static boolean type(String text) {
        AlertDialog a = top();
        View v = a == null || a.getWindow() == null ? null : box(inside(a.getWindow().getDecorView()));
        if (v == null) return false;
        ((android.widget.EditText) v).setText(text);
        return true;
    }

    /** What a window's top view holds. The top view itself is not asked whether it shows: the system hides it while the screen is off. */
    private static View inside(View top) {
        return top instanceof ViewGroup && ((ViewGroup) top).getChildCount() > 0 ? ((ViewGroup) top).getChildAt(0) : top;
    }

    private static View box(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof android.widget.EditText) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = box(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }

    /** Taps a row of the list of the dialog on top. */
    static boolean row(int i) {
        AlertDialog a = top();
        ListView l = a == null ? null : a.getListView();
        if (l == null || l.getAdapter() == null || i >= l.getAdapter().getCount()) return false;
        l.performItemClick(null, i, l.getAdapter().getItemId(i));
        return true;
    }

    /** Closes the dialog on top the way Back does. */
    static boolean back() {
        AlertDialog a = top();
        if (a == null) return false;
        a.cancel();
        return true;
    }

    /** The first thing in sight, under this view, that is described like this to a screen reader. */
    static View described(View v, String what) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (what.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = described(g.getChildAt(i), what);
                if (f != null) return f;
            }
        }
        return null;
    }

    /** The first text in sight, under this view, that begins like this. */
    static View find(View v, String start, boolean clickable) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && (!clickable || v.isClickable())) {
            CharSequence t = ((TextView) v).getText();
            // (A button at the board's side has its sign on a line of its own.)
            if (t != null && t.toString().replace('\n', ' ').startsWith(start)) return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = find(g.getChildAt(i), start, clickable);
                if (f != null) return f;
            }
        }
        return null;
    }
}
