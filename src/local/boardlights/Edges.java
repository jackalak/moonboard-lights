package local.boardlights;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowMetrics;
import android.window.OnBackInvokedDispatcher;

/**
 * What newer Androids want from an app that is made for them (Google Play asks for that):
 * from Android 15 on the screen reaches under the status bar, the navigation bar and the
 * camera hole, so the app keeps clear of them itself; and Back comes as a call of its own.
 * On older Androids (the tablet has 10) none of this does anything: the system still sees to it.
 */
final class Edges {
    private Edges() {
    }

    /** Whether the screen reaches under the bars here. */
    static boolean on(Context c) {
        return Build.VERSION.SDK_INT >= 35 && c.getApplicationInfo().targetSdkVersion >= 35;
    }

    /** Keeps what is in this view clear of the bars, the camera hole and (where the screen makes room for it) the keyboard. */
    @SuppressWarnings("deprecation")
    static void fit(View v) {
        if (v == null || !on(v.getContext())) return;
        v.setOnApplyWindowInsetsListener((x, in) -> {
            // The "system window" insets hold the keyboard only while the window makes room for it, as before Android 15.
            x.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return WindowInsets.CONSUMED;
        });
        v.requestApplyInsets();
    }

    /** The colour behind the bars, with their icons dark on a light one and light on a dark one. */
    static void bars(Activity a, int color) {
        if (!on(a)) return;
        Window w = a.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(color));
        w.setNavigationBarContrastEnforced(false);
        WindowInsetsController k = w.getInsetsController();
        int dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (k != null) k.setSystemBarsAppearance(android.graphics.Color.luminance(color) > 0.4f ? dark : 0, dark);
    }

    /** The width and height there is for the app between the bars, in dp. */
    static int[] room(Activity a, Configuration c) {
        if (!on(a)) return new int[] {c.screenWidthDp, c.screenHeightDp};
        WindowMetrics m = a.getWindowManager().getCurrentWindowMetrics();
        Rect all = m.getBounds();
        Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        float d = c.densityDpi / 160f;
        return new int[] {(int) ((all.width() - in.left - in.right) / d), (int) ((all.height() - in.top - in.bottom) / d)};
    }

    /** Back, where it comes as a call (Android 13 and later); before that the system calls onBackPressed itself. */
    static void back(Activity a, Runnable then) {
        if (Build.VERSION.SDK_INT < 33) return;
        a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, then::run);
    }
}
