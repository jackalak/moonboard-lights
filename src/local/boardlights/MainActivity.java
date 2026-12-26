package local.boardlights;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_LOCATION = 1;
    private static final int REQ_BT_ON = 2;
    private static final int REQ_IMPORT = 3;
    private static final int REQ_EXPORT = 4;

    private static final int ACCENT = Color.rgb(21, 101, 192);
    private static final int GREEN = Color.rgb(0, 150, 70);
    private static final int INK = Color.rgb(28, 28, 32);

    private static final String[] SHOW = {
        "All problems", "Benchmarks only", "Not benchmarks", "My problems", "Favourites", "My sends", "My AI climbs"
    };
    private static final String AI_SETTER = "Board Lights AI";
    // The wall stands at one angle: the list is for 40 degrees or for 25, never both.
    private static final String[] ANGLES = {"40°", "25°"};
    private static final String[] SORTS = {
        "Most repeats", "Best rated", "Newest", "Grade: easiest first", "Grade: hardest first", "Name"
    };

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Loading and filtering the list. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** The backup server. */
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    /** Newer problem lists (a long download mustn't hold up the backup). */
    private final ExecutorService lists = Executors.newSingleThreadExecutor();
    /** The AI setter, and the threads it shares its tries out over. */
    private final ExecutorService ai = Executors.newSingleThreadExecutor();
    private static final int AI_THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    private final ExecutorService aiPool = Executors.newFixedThreadPool(AI_THREADS);
    private final Random rnd = new Random();
    private SharedPreferences prefs;
    private boolean destroyed;

    /**
     * Home wall: Moonboard A (left: 2024 + 2016) and Moonboard B (right: 2017 + 2019), connected
     * together. Another MoonBoard ("gym"): one LED box, linkG.
     */
    private BleLink linkA, linkB, linkG;
    private String statusA = "not connected", statusB = "not connected", statusG = "not connected";
    private boolean connA, connB, connG;

    // Data for the selected board.
    private String setup;
    private List<Problem> builtIn = new ArrayList<>();
    private List<Problem> mine = new ArrayList<>();        // including deleted ones, for the backup
    private Map<Long, ProblemStore.Send> sends = new HashMap<>();
    private Map<Long, Long> favs = new HashMap<>();
    private List<Problem> shown = new ArrayList<>();
    private boolean loading;
    private boolean saveBlocked;    // our files for this board couldn't be read: don't write over them
    private boolean draftDirty;     // the problem in the editor has changes that aren't saved
    // Boards with changes that haven't been backed up, each with how often it changed (so a
    // change made while a backup is under way isn't counted as backed up). Kept in the settings.
    private final Map<String, Integer> unsynced = new HashMap<>();

    private void markChanged(String boardKey) {
        Integer n = unsynced.get(boardKey);
        unsynced.put(boardKey, n == null ? 1 : n + 1);
        saveUnsynced();
    }

    private void saveUnsynced() {
        prefs.edit().putStringSet("unsynced", new java.util.HashSet<>(unsynced.keySet())).apply();
    }

    /** Whether our own data may be changed now; says why not. */
    private boolean canChange() {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return false;
        }
        if (saveBlocked) {
            toast("Couldn't read your saved problems on this board, so nothing is changed. Close the app and open it again.");
            return false;
        }
        return true;
    }

    /** A change time that is later than now and later than the copy it replaces. */
    private static long stamp(long old) {
        return Math.max(System.currentTimeMillis(), Math.abs(old) + 1);
    }
    private int loadGeneration;
    private int filterGeneration;
    private Problem current;
    private Problem draft;          // the problem being made, in edit mode
    private Problem editingOriginal; // set when editing one of my problems

    // Filters (remembered).
    private int fShow, fAngle, fFrom, fTo, fSort;
    private boolean fHideSent;
    private String query = "";
    private boolean autoLight;

    // ------------------------------------------------------------------ life cycle

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        Board.gym = prefs.getBoolean("gym", false);
        applyLayout();
        // Until the choice is made in the menu: green / blue / red where nothing is beside its light.
        Board.standardColors = prefs.contains("standardColors") ? prefs.getBoolean("standardColors", false)
                : !Board.staggered();
        Board.loadHoldSets(this, prefs);
        Board.loadMissing(prefs);
        Board.jugs = prefs.getBoolean(Board.gym ? "aiJugsGym" : "aiJugs", false);
        redFeet = prefs.getBoolean("redFeet", false);
        Maker.jugs = Board::jugSpot;
        linkA = new BleLink(this, (t, c) -> onLinkStatus('A', t, c));
        linkB = new BleLink(this, (t, c) -> onLinkStatus('B', t, c));
        linkG = new BleLink(this, (t, c) -> onLinkStatus('G', t, c));
        linkB.setBigPackets(true);
        // The official boxes take one phone at a time, so only hold them while lighting.
        linkA.setRelease(prefs.getBoolean("shareA", true));
        linkG.setRelease(prefs.getBoolean("shareG", true));

        fShow = clamp(prefs.getInt("show2", 0), SHOW.length);
        fAngle = prefs.getInt("angle", 1) == 2 ? 2 : 1;          // 1 = 40 degrees, 2 = 25
        fFrom = clamp(prefs.getInt("from", 0), Grades.FONT.length);
        fTo = clamp(prefs.getInt("to", Grades.FONT.length - 1), Grades.FONT.length);
        fSort = clamp(prefs.getInt("sort2", 0), SORTS.length);
        fHideSent = prefs.getBoolean("hideSent", false);
        query = prefs.getString("search", "");
        autoLight = prefs.getBoolean("auto", true);
        for (String k : prefs.getStringSet("unsynced", java.util.Collections.<String>emptySet())) unsynced.put(k, 1);
        setup = savedSetup();

        Edges.back(this, this::onBackPressed);
        buildUi();
        Edges.fit(findViewById(android.R.id.content));
        barColor();
        loadSetup(setup);
        // A fresh start opens on the start screen; coming back to where you were doesn't.
        if (saved == null && !welcomed) showWelcome();
        // The tutorial: the first time, and once after every update.
        // A new install is asked once what it climbs on; one that has been used before is the home wall's.
        final boolean fresh = !prefs.contains("wallAsked") && !prefs.contains("setupKey") && !prefs.contains("setup")
                && !prefs.contains("dev_A") && !prefs.contains("dev_B") && !prefs.contains("dev_G")
                && !prefs.contains("boardsOff") && !prefs.contains("gym") && prefs.getInt("tourSeen", 0) == 0;
        if (!fresh && !prefs.contains("wallAsked")) prefs.edit().putBoolean("wallAsked", true).apply();
        if (welcome != null && prefs.getInt("tourSeen", 0) != versionCode() && getIntent().getStringExtra("do") == null) {
            main.postDelayed(() -> {
                if (destroyed || testing) return;
                if (fresh && welcome != null) askWall(() -> {
                    if (!destroyed && welcome != null) startTour();
                });
                else startTour();
            }, 700);
        }
        startBluetooth();
        main.postDelayed(rescan, 20000);
        registerReceiver(bluetoothState, new android.content.IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED));
        // Before any update starts (updates run on this same thread).
        lists.execute(() -> Updater.sweep(getApplicationContext()));
        findBackupServer();
        if (saved == null) handleIntent(getIntent());
    }

    // ------------------------------------------------------------------ the start screen
    private static boolean welcomed;    // Begin was pressed since the app started
    private View welcome;

    private void showWelcome() {
        if (welcome != null) return;
        String version = "";
        try {
            version = "version " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        welcome = Welcome.build(this, version, piInUse(), () -> {
            welcomed = true;
            closeWelcome();
            playBeginSound();
        }, this::showSetup, this::startTour, this::startGuide, new Welcome.Sound() {
            @Override
            public void toggle() {
                boolean on = !musicOn();
                prefs.edit().putBoolean("musicOff", !on).apply();
                musicAsked = on;
                if (on) musicLost = false;
                syncMusic();
            }

            @Override
            public void next() {
                if (!musicOn()) {
                    toggle();
                    return;
                }
                musicAsked = true;
                musicLost = false;
                if (Music.playing()) Music.next();
                else syncMusic();
            }

            @Override
            public void order() {
                toggleMusicOrder();
            }

            @Override
            public void stay() {
                boolean on = !prefs.getBoolean("musicStay", false);
                SharedPreferences.Editor e = prefs.edit().putBoolean("musicStay", on);
                if (on && !musicOn()) {
                    // Asked to keep it playing: then it is wanted on.
                    e.putBoolean("musicOff", false);
                    musicAsked = true;
                    musicLost = false;
                }
                e.apply();
                toast(on ? "The music keeps playing while you climb. The \u22EE menu has the next track, the albums and music off."
                        : "The music stops when you press Begin.");
                syncMusic();
            }

            @Override
            public void album() {
                pickAlbum();
            }

            @Override
            public void coach() {
                pickCoach();
            }

            @Override
            public void wall() {
                pickBoard();
            }
        });
        Welcome.wall(wallName());
        addContentView(welcome, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        placeCoach();
        barColor();
        newerNote();
        // The walkthrough's card stays on top of it.
        if (guide != null) guide.bringToFront();
        syncMusic();
    }

    /** Behind the status and navigation bars: black around the start screen, the app's own grey elsewhere. */
    private void barColor() {
        Edges.bars(this, welcome != null ? Color.BLACK : Color.rgb(245, 245, 247));
    }

    // ---- the coach: a cartoon climber that stands on the screen, says things, and climbs the beta (Coach, CoachLayer)
    private CoachLayer coachLayer;

    /** The chosen coach, or null: none until one is chosen on the start screen. */
    private Coach coach() {
        int i = prefs.getInt("coach", -1);
        return i < 0 || i >= Coach.ALL.length ? null : Coach.ALL[i];
    }

    /** Puts the coach's layer over the screen as it is now (the start screen, or the app), or takes it away. */
    private void placeCoach() {
        Coach c = coach();
        Welcome.coach(c == null ? "" : c.name);
        if (c == null) {
            if (coachLayer != null) {
                coachLayer.coach(null, false);
                if (coachLayer.getParent() instanceof ViewGroup) ((ViewGroup) coachLayer.getParent()).removeView(coachLayer);
                coachLayer = null;
            }
            return;
        }
        if (coachLayer == null) {
            coachLayer = new CoachLayer(this);
            final int[] at = new int[2];
            coachLayer.wall(new CoachLayer.Wall() {
                @Override
                public boolean climb(android.graphics.Canvas canvas, int x, int y, float[] head) {
                    if (board == null) return false;
                    board.climbLayer(coachLayer);
                    board.getLocationInWindow(at);
                    return board.climbOver(canvas, at[0] - x, at[1] - y, head);
                }

                @Override
                public int pause() {
                    return board == null ? 80 : board.climbPause();
                }
            });
            coachLayer.climb(this::coachMoves);
            coachLayer.grabbed(this::letGoOfTouch);
            // A dialog (the filters, a menu's choice) is another view: the coach goes back to its usual place.
            Dlg.opened = () -> {
                if (coachLayer != null) coachLayer.home();
            };
        }
        coachLayer.away(welcome != null);       // no coach on the start screen
        coachLayer.coach(c, !testing);
        coachLayer.scene(root);
        if (root == null) return;
        // On top of the screen, under the walkthrough's card.
        if (coachLayer.getParent() instanceof ViewGroup) ((ViewGroup) coachLayer.getParent()).removeView(coachLayer);
        addContentView(coachLayer, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (tour != null) tour.bringToFront();
        if (guide != null) guide.bringToFront();
    }

    /** A finger that stays on the coach picks it up; from then on the touch is the coach's, and nothing under it gets it. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (coachLayer != null && coachLayer.touch(ev)) return true;
        return super.dispatchTouchEvent(ev);
    }

    /** The coach was picked up: what was under the finger is told that its touch is over. */
    private void letGoOfTouch() {
        long now = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_CANCEL, 0, 0, 0);
        try {
            super.dispatchTouchEvent(cancel);
        } finally {
            cancel.recycle();
        }
    }

    // The coach goes through the hand moves of the problem that is up, standing on the ground
    // (CoachLayer.Climb). They are the moves the Beta button shows: the climber's own beta when
    // one is saved, else the app's. Worked out off the screen's thread, once a problem has been
    // up for a moment, and kept for as long as it is up.
    private float[][] mimeMoves;
    private long mimeKey, mimeWant, mimeSince;
    private String mimeSetup = "", mimeWantSetup = "";
    private int mimeAngle;
    private boolean mimeKnown, mimeBusy;

    /** The hand moves of the problem that is up, {hand, x, y} in cm on the wall; null when none is up, the beta itself is open, or they are not worked out (yet). */
    private float[][] coachMoves() {
        if (destroyed || board == null || welcome != null || picking != 0 || editing || betaMoves != null || betaEdit != null) return null;
        final Problem p = current;
        // (A test draws the screen without showing it.)
        if (p == null || p.start.isEmpty() || p.end.isEmpty() || (!testing && !board.isShown())) return null;
        if (pages ? !showingProblem : listOnly) return null;
        final long key = p.holdsKey();
        final String boardKey = setup;
        final int angle = p.angle == 25 ? 25 : 40;
        if (mimeKnown && key == mimeKey && boardKey.equals(mimeSetup) && angle == mimeAngle) return mimeMoves;
        final boolean mix = isMixed();
        final Problem copy = copyOf(p, true);
        if (testing) {
            // A test's picture: worked out here and now.
            float[][] got = null;
            try {
                got = movesOf(copy, mix, boardKey, angle);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "coach moves", e);
            }
            mimeKnown = true;
            mimeKey = key;
            mimeSetup = boardKey;
            mimeAngle = angle;
            mimeMoves = got;
            return got;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (key != mimeWant || !boardKey.equals(mimeWantSetup)) {
            mimeWant = key;
            mimeWantSetup = boardKey;
            mimeSince = now;
            return null;
        }
        if (mimeBusy || now - mimeSince < 2500) return null;        // not for every problem that is flicked past
        mimeBusy = true;
        ai.execute(() -> {
            float[][] got = null;
            try {
                got = movesOf(copy, mix, boardKey, angle);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "coach moves", e);
            }
            final float[][] moves = got;
            main.post(() -> {
                mimeBusy = false;
                mimeKnown = true;
                mimeKey = key;
                mimeSetup = boardKey;
                mimeAngle = angle;
                mimeMoves = moves;
            });
        });
        return null;
    }

    private float[][] movesOf(Problem copy, boolean mix, String boardKey, int angle) throws Exception {
        List<String> tokens = new ArrayList<>();
        List<Integer> hands = new ArrayList<>();
        String[] saved = ProblemStore.loadBetas(this, boardKey).get(copy.holdsKey());
        if (saved != null && !saved[1].isEmpty()) {
            UserBeta mine = UserBeta.parse(saved[1], saved[2]);
            List<String> all = new ArrayList<>(copy.start);
            all.addAll(copy.moves);
            all.addAll(copy.end);
            if (mine.size() > 0 && mine.fits(all)) {
                UserBeta.Shown s = mine.show(copy.start, this::holdName);
                for (int i = 0; i < s.token.size(); i++) {
                    tokens.add(s.token.get(i));
                    hands.add(s.hand.get(i));
                }
            }
        }
        if (tokens.isEmpty()) {
            holdInfo();
            Map<Moves.Hold, String> names = new java.util.IdentityHashMap<>();
            Maker.Made m = madeOf(copy, mix, boardKey, angle, names);
            if (m == null || m.beta == null) return null;
            for (Moves.Step st : m.beta.steps) {
                String token = names.get(st.to);
                if (token == null) continue;
                tokens.add(token);
                hands.add(st.start && st.to == st.other ? 2 : st.hand);
            }
        }
        if (tokens.size() < 2) return null;
        float[][] out = new float[tokens.size()][];
        for (int i = 0; i < out.length; i++) {
            String set = Board.setOf(tokens.get(i), boardKey), h = Board.holdOf(tokens.get(i));
            out[i] = new float[]{hands.get(i), Board.wallX(set, Board.col(h)) * Coach.HOLE, -Board.wallY(set, Board.row(h)) * Coach.HOLE};
        }
        return out;
    }

    /** A coach as it stands, for the list to choose from: all drawn to one scale, so the tall are tall. */
    private View coachPicture(final Coach c) {
        final CoachLayer.CanvasPen pen = new CoachLayer.CanvasPen();
        return new View(this) {
            @Override
            protected void onDraw(android.graphics.Canvas canvas) {
                float s = (getHeight() - dp(6)) / 200f;
                pen.canvas = canvas;
                c.draw(pen, c.stand(1.3f, 0, 0), getWidth() / 2f, getHeight() - dp(3), s);
            }
        };
    }

    static final String COACH_FUN = "Just for fun! Any resemblance to the real climbers is all in good fun and doesn't reflect "
            + "how awesome they are in real life.";

    /** Which coach, or none. */
    private void pickCoach() {
        final int n = Coach.ALL.length;
        final android.widget.RadioButton[] marks = new android.widget.RadioButton[n + 1];
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), dp(4), dp(8), dp(4));
        // The first thing the list says.
        TextView fun = new TextView(this);
        fun.setText(COACH_FUN);
        fun.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        fun.setTypeface(Typeface.DEFAULT_BOLD);
        fun.setPadding(dp(8), dp(2), dp(8), dp(8));
        fun.setTag("coachFun");
        col.addView(fun);
        TextView note = new TextView(this);
        note.setText("Once you are in the app (not on the start screen), your coach stands where there is room and says something every 10 to 60 seconds. It cheers when "
                + "you log a send, stretches, shakes out, walks about, climbs up the side of the board, and goes through the hand "
                + "moves of the problem that is up, standing with its back to you. It gets on the wall to climb: the moves of a "
                + "problem when you open its Beta, and an \u221E Climb hold by hold as the lights change. The hands go where the "
                + "beta or the route says, the feet where that coach's legs reach; on a really big move the feet cut loose.\n"
                + "Touch and hold the coach to carry it somewhere else. It stays there until the screen shows something else; "
                + "after five minutes it walks to the board, climbs its side and comes back.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        note.setPadding(dp(8), dp(2), dp(8), dp(6));
        col.addView(note);
        final int now = prefs.getInt("coach", -1);
        for (int i = -1; i < n; i++) {
            final int w = i;
            final Coach c = i < 0 ? null : Coach.ALL[i];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(c == null ? 50 : 92));
            row.setPadding(dp(2), dp(2), dp(6), dp(2));
            TypedValue ripple = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) row.setBackgroundResource(ripple.resourceId);
            marks[i + 1] = new android.widget.RadioButton(this);
            marks[i + 1].setChecked(i == now || (i < 0 && (now < 0 || now >= n)));
            marks[i + 1].setClickable(false);
            marks[i + 1].setFocusable(false);
            row.addView(marks[i + 1]);
            if (c != null) row.addView(coachPicture(c), new LinearLayout.LayoutParams(dp(58), dp(88)));
            String title = c == null ? "No coach" : c.name, about = c == null ? "Nobody on the screen" : c.cm + " cm \u00B7 " + c.kg + " kg \u00B7 " + c.about;
            android.text.SpannableString words = new android.text.SpannableString(title + "\n" + about);
            words.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, title.length(), 0);
            words.setSpan(new android.text.style.RelativeSizeSpan(0.8f), title.length() + 1, words.length(), 0);
            words.setSpan(new android.text.style.ForegroundColorSpan(0xFF808080), title.length() + 1, words.length(), 0);
            TextView t = new TextView(this);
            t.setText(words);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            tp.leftMargin = dp(c == null ? 0 : 6);
            row.addView(t, tp);
            row.setContentDescription(title + ". " + about);
            row.setTag("coach" + i);
            row.setOnClickListener(v -> {
                for (int k = 0; k < marks.length; k++) marks[k].setChecked(k == w + 1);
                if (prefs.getInt("coach", -1) == w) return;
                prefs.edit().putInt("coach", w).apply();
                placeCoach();
                coachClimb();
            });
            col.addView(row);
        }
        TextView names = new TextView(this);
        names.setText("Fan cartoons, drawn by the app. The climbers have nothing to do with this app and have not approved it; what the "
                + "cartoons say are jokes written for it, not the climbers' words. Heights and weights are from public sources, some estimated.");
        names.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        names.setTextColor(0xFF808080);
        names.setPadding(dp(8), dp(6), dp(8), dp(2));
        col.addView(names);
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Choose your climbing coach")
                .setView(sv)
                .setPositiveButton("Done", null)
                .show();
    }

    /** The coach gets on the wall for the beta that is open (and off it when there is none, or while it is being written). */
    private void coachClimb() {
        if (board == null) return;
        Coach c = coach();
        if (c == null || betaMoves == null || betaMoves.isEmpty() || betaEdit != null) {
            board.setClimber(null, null, null, 0);
            return;
        }
        List<String> tokens = new ArrayList<>();
        int[] hands = new int[betaMoves.size()];
        int starts = 0;
        for (int i = 0; i < betaMoves.size(); i++) {
            BetaMove b = betaMoves.get(i);
            tokens.add(b.token);
            hands[i] = b.hand;
            if (b.start && starts == i) starts++;
        }
        board.setClimber(c, tokens, hands, starts);
        board.climbStep(betaAt);
    }

    // ---- the music: 17 albums of 24 tracks, made as they play (Synth, Songs, Albums, Music)
    private boolean resumed, musicAsked;

    /** The album that plays: the first one, until another is chosen on the start screen. */
    private int album() {
        return clamp(prefs.getInt("album", 0), Albums.all().length);
    }

    /** Which album plays. Each is played as it is chosen, so it is picked by ear; the choice stays. */
    private void pickAlbum() {
        final Albums.Album[] all = Albums.all();
        final android.widget.RadioButton[] marks = new android.widget.RadioButton[all.length];
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(8), dp(4), dp(8), dp(4));
        TextView note = new TextView(this);
        note.setText("Seventeen albums of 24 tracks, each in another kind of electronic music; the last four are the dark, heavy ones. The one you choose plays at once, "
                + "in a random order, and is what plays from now on.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        note.setPadding(dp(8), dp(2), dp(8), dp(6));
        col.addView(note);
        final int now = album();
        for (int i = 0; i < all.length; i++) {
            final int w = i;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(dp(50));
            row.setPadding(dp(2), dp(3), dp(6), dp(3));
            TypedValue ripple = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) row.setBackgroundResource(ripple.resourceId);
            marks[i] = new android.widget.RadioButton(this);
            marks[i].setChecked(i == now);
            marks[i].setClickable(false);
            marks[i].setFocusable(false);
            row.addView(marks[i]);
            String title = all[i].title();
            android.text.SpannableString words = new android.text.SpannableString(title + "\n" + all[i].about);
            words.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, title.length(), 0);
            words.setSpan(new android.text.style.RelativeSizeSpan(0.8f), title.length() + 1, words.length(), 0);
            words.setSpan(new android.text.style.ForegroundColorSpan(0xFF808080), title.length() + 1, words.length(), 0);
            TextView t = new TextView(this);
            t.setText(words);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.setContentDescription(title + ". " + all[i].about);
            row.setTag("album" + i);
            row.setOnClickListener(v -> {
                for (int k = 0; k < marks.length; k++) marks[k].setChecked(k == w);
                if (w == album() && Music.playing() && Music.album() == w) return;
                // Chosen: it plays now, with the music turned on if it was off, and it is what plays from here on.
                prefs.edit().putInt("album", w).putInt("musicAt", -1).putBoolean("musicOff", false).apply();
                trackNo = -1;
                musicAsked = true;
                musicLost = false;
                Music.stop();
                syncMusic();
            });
            col.addView(row);
        }
        TextView names = new TextView(this);
        names.setText("The names of climbers, makers and products belong to their owners; none of them has anything to do with this app.");
        names.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        names.setTextColor(0xFF808080);
        names.setPadding(dp(8), dp(6), dp(8), dp(2));
        col.addView(names);
        ScrollView sv = new ScrollView(this);
        sv.addView(col);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Change album")
                .setView(sv)
                .setPositiveButton("Done", null)
                .show();
    }

    private String trackName = "";
    private int trackNo = -1;

    private boolean musicOn() {
        return !prefs.getBoolean("musicOff", false);
    }

    /** Another app took the sound (its own music, a call): ours stops, and comes back when a call is over. */
    private boolean musicLost;
    private final android.media.AudioManager.OnAudioFocusChangeListener musicFocus = change -> {
        if (change == android.media.AudioManager.AUDIOFOCUS_LOSS || change == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            musicLost = true;
            musicAsked = false;
            syncMusic();
        } else if (change == android.media.AudioManager.AUDIOFOCUS_GAIN && musicLost) {
            musicLost = false;
            syncMusic();
        }
    };

    /** Whether the music goes on after Begin, while you climb: chosen on the start screen. */
    /** The tracks in order or shuffled: the other one from now on, beginning with the next track. */
    private void toggleMusicOrder() {
        boolean inOrder = !prefs.getBoolean("musicOrder", false);
        prefs.edit().putBoolean("musicOrder", inOrder).apply();
        Music.order(inOrder);
        toast(inOrder ? "In order: the tracks play one after the other, 1 to " + Albums.album(album()).count() + " and round again."
                : "Shuffle: the tracks play in an order drawn by chance.");
        showMusic();
    }

    private boolean musicStays() {
        return prefs.getBoolean("musicStay", false);
    }

    /** The music plays while the start screen is in front; and on from there, while the app is, if that was chosen. */
    @SuppressWarnings("deprecation")
    private void syncMusic() {
        boolean want = (welcome != null || musicStays()) && resumed && !testing && !destroyed && musicOn() && !musicLost;
        Music.order(prefs.getBoolean("musicOrder", false));
        android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        if (!want) {
            if (Music.playing()) {
                Music.stop();
                // After a call the sound comes back to us: for that, the claim on it is kept.
                if (am != null && !musicLost) am.abandonAudioFocus(musicFocus);
            }
        } else if (!Music.playing()) {
            // Not over music of your own, unless you ask for it with its button.
            if (musicAsked || am == null || !am.isMusicActive() || Music.ours()) {
                if (am != null) am.requestAudioFocus(musicFocus, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN);
                Music.start(album(), prefs.getInt("musicAt", -1), main, (n, name) -> {
                    trackNo = n;
                    trackName = name;
                    prefs.edit().putInt("musicAt", n).apply();
                    showMusic();
                });
            }
        }
        showMusic();
    }

    private void showMusic() {
        if (welcome == null) return;
        boolean on = musicOn();
        String text = testing ? "\u266A (no sound in tests)" : !on ? "Music is off"
                : !Music.playing() ? "\u266A Other sound is playing: tap for our music"
                : trackNo < 0 ? "\u266A \u2026"
                : "\u266A " + trackName + "  \u00B7  " + (trackNo + 1) + "/" + Albums.album(album()).count() + "  \u23ED";
        Welcome.music(welcome, on, text, musicStays(), Albums.album(album()).title());
        Welcome.order(testOrder != null ? testOrder : prefs.getBoolean("musicOrder", false));
    }

    /** The cheer for a send. */
    private void cheer() {
        if (!testing && prefs.getBoolean("cheer", true)) Music.cheer(cheerSound());
        if (coachLayer != null) coachLayer.cheer();
    }

    /**
     * Which hooray: clapping and whistles unless the chime was chosen. (Up to 4.22 there were three kinds, two of them
     * with voices, kept under another name: that choice is not carried over, so everyone gets the clapping.)
     */
    private int cheerSound() {
        return clamp(prefs.getInt("cheerSound", Cheer.CLAPS), Cheer.KINDS.length);
    }

    /** Which hooray a logged send gets, or none. Each one is played as it is chosen, so it is picked by ear. */
    private void pickCheer() {
        final int kinds = Cheer.KINDS.length;
        final String[] names = new String[kinds + 1];
        System.arraycopy(Cheer.KINDS, 0, names, 0, kinds);
        names[kinds] = "No hooray";
        int now = prefs.getBoolean("cheer", true) ? cheerSound() : kinds;
        new Dlg(this)
                .setTitle("Hooray when you log a send")
                .setSingleChoiceItems(names, now, (d, w) -> {
                    boolean on = w < kinds;
                    SharedPreferences.Editor e = prefs.edit().putBoolean("cheer", on);
                    if (on) e.putInt("cheerSound", w);
                    e.apply();
                    if (on && !testing) Music.cheer(w);
                })
                .setPositiveButton("Done", (d, w) -> showSetup())
                .setOnCancelListener(d -> showSetup())
                .show();
    }

    private void closeWelcome() {
        if (welcome == null) return;
        View v = welcome;
        welcome = null;
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        Welcome.release(v);
        placeCoach();
        barColor();
        syncMusic();
        askForBox();
    }

    private static int clamp(int v, int count) {
        return v < 0 || v >= count ? 0 : v;
    }

    /** The board to open on: the one used last in this place (home wall or another board). */
    private String savedSetup() {
        if (Board.gym) {
            String s = prefs.getString("gymSetup", "2016");
            return Board.isSetup(s) ? s : "2016";
        }
        String s = prefs.getString("setupKey", null);
        if (s == null) {
            // Before version 4 the board was remembered by its place in the list.
            String[] old = {"2016", "2017", "2019", "2024", Board.MIXED};
            int i = prefs.getInt("setup", 3);
            s = old[i < 0 || i >= old.length ? 3 : i];
        }
        return Board.MIXED.equals(s) || java.util.Arrays.asList(Board.HOME_SETUPS).contains(s) ? s : "2024";
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    /**
     * Testing aids: "am start -n local.boardlights/.Test --ez party true", "--es message 'SEND IT'",
     * "--ez ai true". Only through the .Test name, which only adb may start (see the manifest):
     * other apps can't use them to change anything here.
     */
    private void handleIntent(Intent intent) {
        if (intent == null || intent.getComponent() == null
                || !intent.getComponent().getClassName().endsWith(".Test")) return;
        if (intent.getBooleanExtra("party", false)) startParty();
        String m = intent.getStringExtra("message");
        if (m != null) main.postDelayed(() -> playMessage(m, 3, 1000, false), 500);
        if (intent.getBooleanExtra("ai", false)) main.postDelayed(this::showAi, 500);
        if (intent.getStringExtra("shot") != null) testShot(intent);
    }

    // Testing aid: draws the screen into a picture file as it would look on a screen of
    // w x h dp, so every layout can be checked on one device (even with its screen locked):
    //   am start -n local.boardlights/.Test --es shot phone --ei w 360 --ei h 760
    //       [--ez menu true: then a tap on the Menu button] [--es board gym:mini2025] [--es do problem|edit|ai|message] [--ei wait 2500]
    // The picture goes to the app's folder under Android/data on the shared storage.
    private int testW, testH;
    private int testDpi;            // the screen's own, while a test picture is drawn finer or coarser
    private boolean testClean;      // a test picture without the notes about the lights

    /** For a picture finer than this screen: the app's own sizes only, no setting of the device. 0 = as it was. */
    private void testDensity(int dpi) {
        Configuration c = new Configuration(getResources().getConfiguration());
        if (testDpi == 0) testDpi = c.densityDpi;
        c.densityDpi = dpi > 0 ? dpi : testDpi;
        if (dpi <= 0) testDpi = 0;
        getResources().updateConfiguration(c, getResources().getDisplayMetrics());
    }
    private boolean testing;        // the filters chosen for a test aren't remembered
    private boolean testKeep;       // this test is about keeping an unsaved problem
    private boolean testUnsave;     // what this test saves is taken out again, and is not backed up
    private Problem testSaved;      // the problem saved last
    private int testTries;
    private View testDialogView;    // what the AI dialog shows, for a test's picture of it
    private Boolean testOrder;      // a test's picture shows the music's order button this way, whatever is saved

    /** In a test that isn't about it, the problem the user hadn't saved is left as it was kept. */
    private boolean leaveKept() {
        return testing && !testKeep;
    }

    private void testShot(final Intent in) {
        testing = true;
        Music.stop();
        // "home": the start screen; "hometour": the short Tutorial on it (--ei step K: at that step).
        if ("home".equals(in.getStringExtra("do")) || "hometour".equals(in.getStringExtra("do"))) showWelcome();
        else closeWelcome();
        if (in.getStringExtra("name") != null) prefs.edit().putString("userName", in.getStringExtra("name")).apply();
        testW = Math.min(2000, in.getIntExtra("w", 0));
        testH = Math.min(2000, in.getIntExtra("h", 0));
        testClean = in.getBooleanExtra("clean", false);
        if (in.hasExtra("dpi")) testDensity(Math.min(480, in.getIntExtra("dpi", 0)));
        String b = in.getStringExtra("board");
        if (b != null && b.contains(":")) {
            String key = b.substring(b.indexOf(':') + 1);
            boolean gym = b.startsWith("gym");
            if (gym ? Board.isSetup(key) : Board.MIXED.equals(key) || java.util.Arrays.asList(Board.HOME_SETUPS).contains(key)) {
                switchBoard(key, gym);
            }
        }
        if (in.hasExtra("std")) Board.standardColors = in.getBooleanExtra("std", false);     // for this run only
        if (in.hasExtra("coach")) {
            // A coach for the picture: standing still, with these words in the bubble.
            prefs.edit().putInt("coach", in.getIntExtra("coach", -1)).apply();
            BoardView.climbStill = true;
            CoachLayer.DEBUG = in.getBooleanExtra("coachlog", false);
            placeCoach();
            if (in.hasExtra("newer")) Welcome.newer(in.getStringExtra("newer"));      // the note, for a picture
            if (in.hasExtra("order")) testOrder = in.getBooleanExtra("order", false);     // the music's order button, for a picture
            if (coachLayer != null) {
                coachLayer.fix(in.getStringExtra("say"));
                coachLayer.fixAct(in.getStringExtra("coachact"), in.getFloatExtra("coachphase", 0f));
            }
        }
        testKeep = in.getBooleanExtra("keep", false) || in.hasExtra("draft");
        testUnsave = in.getBooleanExtra("unsave", false);
        if (editing && !testKeep) {
            // Out of the editor for the test, but the user's unsaved problem stays kept for later.
            String kept = prefs.getString(draftKey(), null);
            stopEditing();
            if (kept != null) prefs.edit().putString(draftKey(), kept).apply();
        }
        stopMessage(false);
        showingProblem = false;
        rebuildUi();
        testTries = 0;
        final String act = String.valueOf(in.getStringExtra("do"));
        final int wait = in.getIntExtra("wait", 2500);
        final Runnable[] go = new Runnable[1];
        go[0] = () -> {
            if (destroyed) return;
            // The list too: a test that opens a problem needs one to open.
            if (loading || (shown.isEmpty() && testTries++ < 60)) {
                main.postDelayed(go[0], 200);
                return;
            }
            main.postDelayed(() -> {
                if (destroyed) return;
                if (act.equals("music")) {
                    // Without sound: how this device keeps up with the synthesizer.
                    final int n = in.getIntExtra("track", 0), al = in.getIntExtra("album", 0);
                    Thread t = new Thread(() -> android.util.Log.i("BoardLights", "music test " + Music.test(al, n, 6)), "music-test");
                    t.setDaemon(true);
                    t.start();
                }
                if (act.equals("guide")) {
                    // The walkthrough, done by its stand-ins; it takes its own picture.
                    testGuide(in);
                    return;
                }
                AiParams a = new AiParams();
                a.target = act.startsWith("ai:") ? act.substring(3) : setup;
                a.grade = 4;
                a.angle = 40;
                a.length = 3;
                a.reach = in.getIntExtra("reach", 6);
                a.feel = in.getIntExtra("feel", 0);
                a.feetRed = in.getBooleanExtra("feetred", false);
                a.feet = a.feetRed || in.getBooleanExtra("feet", false);
                a.pair = in.getBooleanExtra("pair", false);
                a.temperature = 1f;
                if (in.hasExtra("grade")) a.grade = clamp(in.getIntExtra("grade", 4), Grades.FONT.length);
                if (in.hasExtra("show")) {
                    fShow = clamp(in.getIntExtra("show", 0), SHOW.length);
                    refilterNow();
                }
                if (act.equals("problem") && !shown.isEmpty()) select(shown.get(Math.min(3, shown.size() - 1)));
                else if (in.hasExtra("draft")) {
                    // Puts an unsaved problem back: a saved-problem line with | for the tabs.
                    Problem p = Problem.fromTsv(in.getStringExtra("draft").replace('|', '\t'));
                    if (p != null && in.getBooleanExtra("view", false)) {
                        if (editing) stopEditing();
                        select(p);          // as a saved problem, not in the editor
                    } else if (p != null) {
                        p.mine = true;
                        editingOriginal = null;
                        aiLast = null;
                        startEditing(p);
                        draftDirty = true;
                        keepDraft();
                    }
                } else if (act.equals("list") && !shown.isEmpty()) {
                    select(shown.get(Math.min(3, shown.size() - 1)));
                    toList();
                } else if (act.equals("edit")) startEditing(null);
                else if (act.equals("aidialog")) showAi();
                else if (act.startsWith("ai")) buildAi(a);
                else if (act.equals("message")) playMessage("SEND IT", 3, testClean ? 60000 : 1000, true);     // for a picture: stays on SE
                else if (act.equals("sync")) syncNow(true);
                else if (act.equals("update")) checkForProblems(true);
                else if (act.equals("tour") || act.equals("hometour")) {
                    startTour();
                    if (tour != null && in.getIntExtra("step", -1) > 0) tour.jump(in.getIntExtra("step", -1));
                    // --ez skip true: all the way through with Next, and the log says on which screen each step was.
                    if (in.getBooleanExtra("skip", false)) main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (tour == null) {
                                android.util.Log.i("BoardLights", "test tour over, on the " + (welcome != null ? "start screen" : "app's screen"));
                                return;
                            }
                            boolean start = welcome != null;
                            String step = tour.pressNext();
                            android.util.Log.i("BoardLights", "test tour on the " + (start ? "start screen" : "app's screen") + " " + step.substring(0, Math.min(90, step.length())).replace('\n', ' '));
                            main.postDelayed(this, 1500);
                        }
                    }, 1500);
                }
                else if (act.equals("setup")) showSetup();
                else if (act.equals("queue")) showQueue();
                else if (act.equals("lists")) showLists();
                else if (act.equals("pick")) startPick(1);
                else if (act.equals("missing")) startPick(2);
                else if (act.equals("lighttest")) askLightTest();
                else if (act.equals("session")) buildSession(30, Grades.rank("6B"), 40);
                else if (act.equals("addon") || act.equals("simon")) {
                    addOnNames.clear();
                    addOnNames.add("Jack");
                    addOnNames.add("Josh");
                    addOnHolds.clear();
                    addOnLog.clear();
                    addOnStrikes = new int[]{0, 1};
                    addOnTurn = 0;
                    addOnSimon = act.equals("simon");
                    startPick(3);
                    if (in.getStringExtra("prob") != null) for (String t : sampleProblem(in.getStringExtra("prob"), 40).allHolds()) addOnTap(t);
                } else if (act.startsWith("game:")) {
                    testGame(act.substring(5), in.getStringExtra("prob"));
                } else if (act.equals("dlg:games")) {
                    testDialogView = null;
                    showGames();
                } else if (act.equals("dlg:minute")) {
                    testDialogView = null;
                    askMinute();
                } else if (act.equals("dlg:mystery")) {
                    testDialogView = null;
                    askMystery();
                } else if (act.equals("dlg:duel")) {
                    testDialogView = null;
                    askDuelGrades(java.util.Arrays.asList("Jack", "Josh", "Sam"), true, 5);
                } else if (act.equals("dlg:horse")) {
                    testDialogView = null;
                    askHorse();
                } else if (act.equals("dlg:race")) {
                    testDialogView = null;
                    askRace();
                } else if (act.equals("dlg:vary")) {
                    testDialogView = null;
                    testGame("vary", in.getStringExtra("prob"));
                    // Drawn once ahead of the picture: that is when the small boards ask for their photos.
                    main.postDelayed(() -> {
                        if (testDialogView == null) return;
                        View c = ((ViewGroup) testDialogView).getChildAt(0);
                        if (c.getWidth() <= 0 || c.getHeight() <= 0) return;
                        android.graphics.Bitmap once = android.graphics.Bitmap.createBitmap(c.getWidth(), c.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
                        c.draw(new android.graphics.Canvas(once));
                        once.recycle();
                    }, 800);
                } else if (act.startsWith("route")) {
                    // route:n or routeplay:n: an endless climb of one's own with n holds, in the editor or playing
                    String[] f = act.split(":");
                    int n = f.length > 1 ? Integer.parseInt(f[1]) : 14;
                    Route tr = new Route();
                    tr.name = "Test climb";
                    tr.pace = 4;
                    String[] sets = isMixed() ? Board.WALL_SETS : new String[]{setup};
                    for (int k = 0; tr.holds.size() < n && k < 600; k++) {
                        String set = sets[k % sets.length], h = Board.name((k * 7) % Board.COLS, 2 + (k * 5) % (Board.rows(setup) - 1));
                        String t = isMixed() ? Board.canonicalToken(set + ":" + h) : h;
                        if (Board.hasHold(set, h) && !tr.holds.contains(t)) tr.holds.add(t);
                        if (tr.holds.size() == n - 3) tr.holds.add(tr.holds.get(n - 6));       // one hold twice
                    }
                    if (f[0].equals("routeplay")) playRoute(tr);
                    else editRoute(tr, null, true);
                } else if (act.startsWith("elim")) {
                    String[] f = act.split(":");
                    startEliminate(3, 40, f.length > 1 ? Integer.parseInt(f[1]) : 10);
                    if (f.length > 2) {
                        final int off = Integer.parseInt(f[2]);
                        main.postDelayed(() -> {
                            if (elim == null) return;
                            elim.gone = Math.min(off, elim.out.size());
                            showElim();
                        }, wait - 1500);
                    }
                } else if (act.equals("kicker")) {
                    // the kicker's strip, with two of its holds marked for the feet
                    if (!shown.isEmpty()) select(shown.get(Math.min(3, shown.size() - 1)));
                    board.setKicker(true, new java.util.HashSet<>(java.util.Arrays.asList("A1", "A12", "B16")));
                } else if (act.equals("dlg:album")) {
                    testDialogView = null;
                    pickAlbum();
                } else if (act.equals("dlg:coach")) {
                    testDialogView = null;
                    pickCoach();
                } else if (act.equals("dlg:mywall")) {
                    testDialogView = null;
                    showMyWall();
                } else if (act.equals("dlg:elim")) {
                    testDialogView = null;
                    askEliminate();
                } else if (act.equals("dlg:routesave")) {
                    testDialogView = null;
                    routeHolds.clear();
                    routeHolds.addAll(java.util.Arrays.asList("E5", "F7", "E9", "G11"));
                    routeSave();
                } else if (act.startsWith("endless")) {
                    // endless:grade:pace:minutes, e.g. endless:1:3:5
                    String[] f = act.split(":");
                    int ang = fAngle == 2 ? 25 : 40;
                    startEndless(f.length > 1 ? Integer.parseInt(f[1]) : Endless.base(ang), ang, 6, 0,
                            f.length > 2 ? Integer.parseInt(f[2]) : 5, f.length > 3 ? Integer.parseInt(f[3]) : 10, true,
                            !(f.length > 4 && f[4].equals("any")));
                } else if (act.startsWith("tool:") && !shown.isEmpty()) {
                    Problem tp = shown.get(Math.min(3, shown.size() - 1));
                    select(tp);
                    for (String what : act.substring(5).split(",")) {
                        if (what.equals("rest")) startRest(0, 60);
                        else if (what.equals("rest2")) startRest(1, 120);
                        else if (what.equals("beta")) {
                            showBeta(tp);
                            // The coach's picture: the step asked for, as it ends.
                            final int step = in.getIntExtra("step", -1);
                            if (step >= 0) main.postDelayed(() -> betaStep(step + 1), Math.max(600, wait - 900));
                        }
                        else if (what.equals("betaedit")) main.postDelayed(this::betaStartEdit, 2500);
                        else if (what.equals("like")) {
                            AiParams la = new AiParams();
                            la.target = Board.gym ? setup : isMixed() ? "mix2" : setup;
                            la.like = copyOf(tp, true);
                            la.angle = tp.angle == 25 ? 25 : 40;
                            la.grade = Math.max(0, Grades.rank(tp.grade));
                            la.length = 3;
                            la.reach = 6;
                            la.temperature = 1f;
                            buildAi(la);
                        }
                    }
                }
                drawScreen(null);
                if (in.getBooleanExtra("menu", false)) {
                    // Then a tap on ☰ Menu; a question it asks is answered with "Don't save" or "Stop it".
                    main.postDelayed(() -> {
                        boardButton.performClick();
                        main.postDelayed(() -> {
                            boolean asked = Dlg.any();
                            if (asked) Dlg.press(editing ? AlertDialog.BUTTON_NEUTRAL : AlertDialog.BUTTON_POSITIVE);
                            main.postDelayed(() -> android.util.Log.i("BoardLights", "test menu after " + act + ": asked " + asked + ", at the menu "
                                    + (plain() && circuit == null && betaMoves == null && !Dlg.any()) + ", tools shown " + (actionRow.getVisibility() == View.VISIBLE)
                                    + ", climbs " + shown.size()), 500);
                        }, 500);
                    }, Math.max(800, wait - 1500));
                }
                main.postDelayed(() -> {
                    if (in.getBooleanExtra("save", false) && editing) saveDraft();
                    if (in.getBooleanExtra("guess", false) && editing) guessGrade();
                    drawScreen(null);       // lets pictures asked for in this draw load
                    main.postDelayed(() -> {
                        if ((act.equals("aidialog") || act.startsWith("dlg:")) && testDialogView != null) {
                            // A dialog is its own window: its contents go into a picture of their own.
                            View v = testDialogView;
                            int dw = Math.min(dp(testW > 0 ? testW : 600), dp(560)) - dp(48);
                            android.graphics.Bitmap dlg = android.graphics.Bitmap.createBitmap(dw, Math.max(1, v.getHeight() > 0
                                    ? ((ViewGroup) v).getChildAt(0).getHeight() : dp(600)), android.graphics.Bitmap.Config.ARGB_8888);
                            android.graphics.Canvas cv = new android.graphics.Canvas(dlg);
                            cv.drawColor(0xFFFFFFFF);
                            ((ViewGroup) v).getChildAt(0).draw(cv);
                            try (OutputStream out = new java.io.FileOutputStream(new java.io.File(getExternalFilesDir(null), act.replaceAll("[^a-z]", "") + ".png"))) {
                                dlg.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                            } catch (IOException e) {
                                android.util.Log.w("BoardLights", "dialog picture", e);
                            }
                        }
                        if (in.getBooleanExtra("light", false) && current != null) light(current, true);
                        drawScreen(in.getStringExtra("shot"));
                        if (testUnsave && testSaved != null && !loading) {
                            // The test's problem and its copy for the other angle go out again, as if never saved.
                            Problem tw = twinOf(testSaved);
                            android.util.Log.i("BoardLights", "test saved " + testSaved.name + " " + testSaved.angle + " " + testSaved.grade
                                    + " | twin " + (tw == null ? "none" : tw.name + " " + tw.angle + " " + tw.grade + " same holds "
                                    + (tw.start.equals(testSaved.start) && tw.moves.equals(testSaved.moves) && tw.end.equals(testSaved.end))));
                            mine.remove(testSaved);
                            if (tw != null) mine.remove(tw);
                            try {
                                ProblemStore.saveMine(MainActivity.this, setup, mine);
                            } catch (Exception e) {
                                android.util.Log.w("BoardLights", "test clean-up", e);
                            }
                            current = null;
                            refilterNow();
                        }
                        testW = testH = 0;
                        testClean = false;
                        if (testDpi != 0) testDensity(0);
                        rebuildUi();
                    }, in.getBooleanExtra("guess", false) ? 6000 : 700);
                }, wait);
            }, 1200);
        };
        go[0].run();
    }

    private void drawScreen(String name) {
        if (destroyed) return;
        Configuration c = getResources().getConfiguration();
        int[] room = Edges.room(this, c);
        int w = dp(testW > 0 ? testW : room[0]), h = dp(testH > 0 ? testH : room[1]);
        final View root = welcome != null ? welcome : this.root;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        if (root == this.root) {
            // The board's share of the height follows the bar's real height at this size.
            fitModesNow();
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, w, h);
        }
        // As the screen does before it draws: single-line texts settle where they belong at this width.
        root.getViewTreeObserver().dispatchOnPreDraw();
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
        root.draw(cv);
        if (coachLayer != null && testing) coachLayer.drawFor(cv, root, w, h);
        if (guide != null && guide.getParent() != null) drawGuide(cv, w, h);
        if (tour != null && tour.getParent() != null) {
            // The short Tutorial's card and bright spot.
            try {
                for (int pass = 0; pass < 2; pass++) {
                    tour.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                    tour.layout(0, 0, w, h);
                    tour.place();
                }
                tour.draw(cv);
                tour.requestLayout();
            } catch (RuntimeException e) {
                android.util.Log.w("BoardLights", "tutorial picture", e);
            }
        }
        if (name != null) {
            java.io.File f = new java.io.File(getExternalFilesDir(null), name.replaceAll("[^A-Za-z0-9_-]", "") + ".png");
            try (OutputStream out = new java.io.FileOutputStream(f)) {
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                android.util.Log.i("BoardLights", "mine=" + myProblems().size() + " sends=" + sends.size() + " server=" + syncBase);
                android.util.Log.i("BoardLights", "shot saved " + f + " phone=" + phone + " pages=" + pages + " twoPane=" + twoPane
                        + " compact=" + compact + " shown=" + shown.size() + " editing=" + editing);
            } catch (Exception e) {
                android.util.Log.w("BoardLights", "shot failed", e);
            }
        }
        bmp.recycle();
        root.requestLayout();
    }

    @Override
    protected void onPause() {
        if (!testing) saveFilterPrefs();
        keepDraft();
        resumed = false;
        syncMusic();
        super.onPause();
    }

    @Override
    protected void onStart() {
        super.onStart();
        inSight = true;
        for (BleLink l : new BleLink[]{linkA, linkB, linkG}) l.setPaused(false);
        holdBoxes();
        if (board != null) board.invalidate();      // its pictures may have been let go
        if (!unsynced.isEmpty()) syncSoon(2000);
        main.removeCallbacks(wallPoll);
        main.postDelayed(wallPoll, 4000);
    }

    /** Out of sight: leave Bluetooth alone, apart from a connection that works. */
    @Override
    protected void onStop() {
        if (picking == 4) endlessPause();
        inSight = false;
        linkA.setHold(false);
        linkG.setHold(false);
        for (BleLink l : new BleLink[]{linkA, linkB, linkG}) l.setPaused(true);
        super.onStop();
    }

    private boolean inSight;

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        // The board pictures are the big thing, and are quickly made again.
        if (level >= TRIM_MEMORY_UI_HIDDEN) BoardView.freePictures();
    }

    /** Bluetooth switched on again while the app is open: connect again. */
    private final android.content.BroadcastReceiver bluetoothState = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(android.content.Context c, Intent i) {
            int state = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1);
            if (destroyed || root == null) return;
            if (state == BluetoothAdapter.STATE_ON && hasBluetoothPermissions()) autoConnect();
            if (state == BluetoothAdapter.STATE_ON || state == BluetoothAdapter.STATE_OFF) showLinkStatus();
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        syncMusic();
        // Back at the app (perhaps back home): try the backup.
        if (root != null && !loading) syncSoon(1500);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        Dlg.opened = null;
        Music.stop();
        stopGuide();
        try {
            unregisterReceiver(bluetoothState);
        } catch (RuntimeException e) {
            // wasn't registered
        }
        main.removeCallbacksAndMessages(null);
        linkA.shutdown();
        linkB.shutdown();
        linkG.shutdown();
        worker.shutdownNow();
        net.shutdownNow();
        lists.shutdownNow();
        ai.shutdownNow();
        aiPool.shutdownNow();
        live.shutdownNow();
        uploads.shutdownNow();
        if (beginPlayer != null) beginPlayer.release();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Turning the device, folding or unfolding it, or resizing its window can change the
        // layout: build the screen again, keeping what's on it.
        boolean wasPhone = phone, wasCompact = compact, wasTwoPane = twoPane, wasPages = pages;
        boolean otherScale = c.densityDpi != builtDpi;
        measureScreen(c);
        if (phone != wasPhone || compact != wasCompact || twoPane != wasTwoPane || pages != wasPages || otherScale) rebuildUi();
        else arrangeBody();
    }

    // -------------------------------------------------------------- screen sizes
    //
    // twoPane: a screen on its side that is wide enough: the list and the board side by side
    //          (tablets and unfolded phones on their side, and ordinary phones on their side).
    // pages:   every other screen: the list and the problem each get the whole screen, with a
    //          button back to the list. A full list and a big board beat a piece of the list
    //          under a smaller board (the owner's choice, a tablet held upright included).
    // phone:   a small upright screen: the rows of buttons are arranged to fit its width.
    // compact: not much height (a phone on its side): the top of the screen is one row.

    // tall:    an upright screen wider than a phone (a tablet held upright, an opened Fold): the board in the
    //          middle and as large as the screen allows, the buttons at both sides of it or above and under it.
    private boolean phone, compact, twoPane, pages, tall;
    private int screenH;
    private boolean builtTwoPane;       // the screen that is up was built with the list and the board side by side

    private void measureScreen(Configuration c) {
        int[] room = Edges.room(this, c);
        int w = testW > 0 ? testW : room[0], h = testH > 0 ? testH : room[1];
        screenW = w;
        screenH = h;
        twoPane = w >= 560 && w > h;
        phone = !twoPane && Math.min(w, h) < 520;
        compact = h < 480;
        pages = !twoPane;
        tall = !twoPane && !phone;
    }

    // ------------------------------------------------------------------------- UI

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private LinearLayout root, body, listPane, editPane, sideCol, chips;
    private View boardPane, searchRow, actionRow, navBar;
    private TextView boardButton, filterButton, banner, countText, infoText, legend, sideLegend;
    private TextView chipA, chipB, chipG;
    private Button backButton, sideBack, stopButton, anotherButton, optionsButton, guessButton, undoButton;
    private final List<Button> sentButtons = new ArrayList<>(), favButtons = new ArrayList<>();
    private EditText search, editName;
    private Spinner editGrade, editAngle;
    private ListView list;
    private ProblemAdapter adapter;
    private BoardView board;
    private boolean showingProblem; // where the list and the problem are separate screens (pages)
    private boolean listOnly;       // elsewhere (a tablet upright): the list has the whole screen for now
    private boolean editing;

    private int builtDpi;           // the pixel density the screen was built for

    private void buildUi() {
        measureScreen(getResources().getConfiguration());
        builtDpi = getResources().getConfiguration().densityDpi;
        if (builtTwoPane && pages && (picking != 0 || betaMoves != null || betaEdit != null)) {
            // Turned upright in the middle of a game, an endless climb or a beta: its board stays up, not the list.
            showingProblem = true;
            if (picking != 0) pickFromList = true;
        }
        builtTwoPane = twoPane;
        sentButtons.clear();
        favButtons.clear();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 247));

        // The way back to the tools, one dot per LED box, and the ⋮ menu.
        // Back to the tools and the list of climbs from anywhere. It names the wall; choosing another is on the start screen.
        boardButton = pill("", false, v -> toMenu());
        boardButton.setSingleLine(true);
        boardButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipA = chip("A");
        chipB = chip("B");
        chipG = chip("\u2022");
        TextView menu = pill("\u22EE", false, this::showMenu);
        menu.setContentDescription("More: logbook, backup, settings and help");
        menuPill = menu;
        menu.setTypeface(Typeface.DEFAULT_BOLD);
        pillHome = pill(phone || compact ? "\u2302" : "\u2302 Home", false, v -> {
            hideKeyboard();
            showWelcome();
        });
        pillHome.setContentDescription("Home: the start screen");

        search = new EditText(this);
        search.setHint("Search name or setter");
        search.setText(query);
        search.setSingleLine(true);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                query = s.toString();
                showCross();
                main.removeCallbacks(refilter);
                main.postDelayed(refilter, 250);
            }
        });
        cross = getDrawable(android.R.drawable.ic_menu_close_clear_cancel);
        if (cross != null) {
            cross = cross.mutate();
            cross.setTint(Color.rgb(110, 110, 115));
            cross.setBounds(0, 0, dp(22), dp(22));
        }
        showCross();
        search.setOnTouchListener((v, e) -> {
            if (search.length() == 0 || e.getX() < search.getWidth() - dp(40)) return false;
            if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                search.setText("");
                hideKeyboard();
            }
            return true;
        });
        filterButton = pill("Filters", false, v -> showFilters());
        TextView sortButton = pill("Sort", false, v -> new Dlg(this)
                .setTitle("Sort problems by")
                .setSingleChoiceItems(SORTS, fSort, (d, w) -> {
                    fSort = w;
                    saveFilterPrefs();
                    refilterNow();
                    d.dismiss();
                })
                .show());

        // A phone on its side: everything but the board goes in a column on the left, so the
        // board can use the full height of the screen on the right.
        wideShort = twoPane && compact;
        LinearLayout chrome = root;
        if (wideShort) {
            root.setOrientation(LinearLayout.HORIZONTAL);
            chrome = new LinearLayout(this);
            chrome.setOrientation(LinearLayout.VERTICAL);
            root.addView(chrome, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        LinearLayout top = row();
        if ((compact && !wideShort) || (twoPane && !compact && screenW >= 700)) {
            // Not much height, or plenty of width: everything on one row, and the board gets the height.
            top.addView(pillHome);
            top.addView(boardButton, new LinearLayout.LayoutParams(-2, -2));
            top.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(filterButton);
            top.addView(sortButton);
            top.addView(chips);
            top.addView(menu);
            chrome.addView(top);
            searchRow = search;
        } else {
            top.addView(pillHome);
            top.addView(boardButton, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(chips);
            top.addView(menu);
            chrome.addView(top);
            LinearLayout second = row();
            second.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
            second.addView(filterButton);
            second.addView(sortButton);
            chrome.addView(second);
            searchRow = second;
        }

        // The things you can do, in a row that scrolls sideways when it doesn't fit.
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(dp(4), 0, dp(4), dp(2));
        actions.addView(pill("+ New", true, v -> {
            Runnable make = () -> leaveDraft(() -> startEditing(null));
            // While the board loads: a problem that wasn't saved may still be on its way.
            if (loading) whenLoaded = make;
            else make.run();
        }));
        // Which of these show is chosen under Set up.
        if (tool("ai")) actions.addView(pillAi = pill("\u2728 AI problem", false, v -> leaveForAi(this::showAi)));
        if (tool("ai")) actions.addView(pill("\u221E Climb", false, v -> showEndless()));
        if (tool("lists")) actions.addView(pillLists = pill("\u2630 Lists", false, v -> showLists()));
        if (tool("queue")) {
            actions.addView(pillQueue = pill("\uD83D\uDC65 Queue", false, v -> showQueue()));
            wallShown();
        } else {
            pillQueue = null;
        }
        if (tool("random")) actions.addView(pill("\uD83C\uDFB2 Random", false, v -> leaveDraft(this::pickRandom)));
        if (tool("games")) actions.addView(pillGames = pill("\uD83C\uDFAE Games", false, v -> showGames()));
        if (tool("off")) actions.addView(pill("Lights off", false, v -> lightsOff()));
        int count = actions.getChildCount();
        if (phone && count > 4) {
            // A phone: two rows, so nothing is off the edge.
            LinearLayout two = new LinearLayout(this);
            two.setOrientation(LinearLayout.VERTICAL);
            two.setPadding(dp(4), 0, dp(4), dp(2));
            List<View> all = new ArrayList<>();
            for (int i = 0; i < count; i++) all.add(actions.getChildAt(i));
            actions.removeAllViews();
            LinearLayout line = null;
            int first = (count + 1) / 2;
            for (int i = 0; i < count; i++) {
                if (i == 0 || i == first) {
                    line = new LinearLayout(this);
                    two.addView(line, new LinearLayout.LayoutParams(-1, -2));
                }
                TextView b = (TextView) all.get(i);
                b.setPadding(dp(6), dp(8), dp(6), dp(8));
                b.setMaxLines(1);
                b.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2, 1);
                lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                line.addView(b, lp);
            }
            actionRow = two;
            chrome.addView(two);
        } else {
            if (tall && screenW < 780) {
                // A tablet upright: a little tighter and they all fit.
                for (int i = 0; i < count; i++) {
                    TextView b = (TextView) actions.getChildAt(i);
                    b.setPadding(dp(6), dp(8), dp(6), dp(8));
                    b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(dp(2), dp(3), dp(2), dp(3));
                }
            }
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setHorizontalFadingEdgeEnabled(true);
            hs.setFadingEdgeLength(dp(28));
            hs.addView(actions);
            actionRow = hs;
            chrome.addView(hs);
        }

        // Shown only while a board we need isn't connected.
        banner = new TextView(this);
        banner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        banner.setPadding(dp(12), dp(5), dp(12), dp(5));
        banner.setBackgroundColor(Color.rgb(255, 236, 179));
        banner.setTextColor(Color.rgb(90, 60, 0));
        banner.setOnClickListener(v -> onConnectClick());
        chrome.addView(banner);

        // List.
        listPane = new LinearLayout(this);
        listPane.setOrientation(LinearLayout.VERTICAL);
        countText = new TextView(this);
        countText.setPadding(dp(10), dp(2), dp(10), dp(2));
        countText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        countText.setOnClickListener(v -> {
            if (!fList.isEmpty()) showLists();
            else showFilters();
        });
        listPane.addView(countText);
        list = new ListView(this);
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        list.setFastScrollEnabled(true);
        adapter = new ProblemAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= shown.size()) return;
            final Problem picked = shown.get(pos);
            leaveDraft(() -> select(picked));
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pos < shown.size()) onLongPress(shown.get(pos));
            return true;
        });
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            public void onScrollStateChanged(android.widget.AbsListView v, int state) {
                if (state == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            public void onScroll(android.widget.AbsListView v, int first, int visible, int total) {}
        });
        listPane.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        emptyText = new TextView(this);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(dp(24), dp(24), dp(24), dp(24));
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        listPane.addView(emptyText, new LinearLayout.LayoutParams(-1, -2));
        list.setEmptyView(emptyText);

        editPane = buildEditPane();

        // Problem: details, board, colour key, and buttons to step through the list.
        LinearLayout boardCol = new LinearLayout(this);
        boardCol.setOrientation(LinearLayout.VERTICAL);
        infoText = new TextView(this);
        infoText.setPadding(dp(8), dp(4), dp(8), dp(2));
        infoText.setGravity(Gravity.CENTER_HORIZONTAL);
        infoText.setTextColor(INK);
        infoText.setOnClickListener(v -> {
            if (current != null && !editing && messageText == null) onLongPress(current);
            else if (editing && editingOriginal == null && aiLast != null && !aiNote.isEmpty()) {
                // Above the board is only the first line: the hands and the feet are here.
                new Dlg(this).setMessage(aiNote).setPositiveButton("OK", null).show();
            }
        });
        if (compact) infoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        boardCol.addView(infoText);
        // What you can do with the open problem, and a bar for whatever is going on (a rest, the beta ...).
        toolRow = buildToolRow();
        boardCol.addView(toolRow, new LinearLayout.LayoutParams(-1, -2));
        modeBox = new LinearLayout(this);
        modeBox.setOrientation(LinearLayout.VERTICAL);
        // Under the banner, so it shows with the list as well as with the board; sideways it goes above
        // the list instead (arrangeBody), where the board has no height to spare.
        if (!twoPane) chrome.addView(modeBox, chrome.indexOfChild(banner) + 1, new LinearLayout.LayoutParams(-1, -2));
        stopButton = button("\u25A0 Stop the message", v -> stopMessage(true));
        stopButton.setVisibility(View.GONE);
        boardCol.addView(stopButton, new LinearLayout.LayoutParams(-1, -2));
        board = new BoardView(this);
        LinearLayout boardRow = new BoardRow();
        boardRow.setOrientation(LinearLayout.HORIZONTAL);
        colL = column();
        colR = column();
        boardRow.addView(colL, new LinearLayout.LayoutParams(dp(COL_MIN), -1));
        boardRow.addView(board, new LinearLayout.LayoutParams(0, -1, 1));
        boardRow.addView(colR, new LinearLayout.LayoutParams(dp(COL_MIN), -1));
        problemColumns();
        // Beside the board when there's width to spare ...
        sideCol = new LinearLayout(this);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setGravity(Gravity.CENTER_VERTICAL);
        sideCol.setPadding(dp(4), 0, dp(8), 0);
        sideLegend = new TextView(this);
        sideLegend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        sideLegend.setLineSpacing(dp(6), 1f);
        sideLegend.setPadding(dp(4), 0, 0, dp(8));
        if (compact) {
            sideLegend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sideLegend.setLineSpacing(0, 1f);
        }
        sideCol.addView(sideLegend);
        LinearLayout prevNext = new LinearLayout(this);
        prevNext.addView(button("\u25B2 Prev", v -> step(-1)), new LinearLayout.LayoutParams(0, -2, 1));
        prevNext.addView(button("Next \u25BC", v -> step(1)), new LinearLayout.LayoutParams(0, -2, 1));
        sideCol.addView(prevNext, new LinearLayout.LayoutParams(-1, -2));
        Button sideLight = button("Light it", v -> light(current, true));
        primary(sideLight);
        sideCol.addView(sideLight, new LinearLayout.LayoutParams(-1, dp(compact ? 48 : 64)));
        LinearLayout marks = new LinearLayout(this);
        marks.addView(sentButton(true), new LinearLayout.LayoutParams(0, -2, 1.6f));
        marks.addView(favButton(false), new LinearLayout.LayoutParams(0, -2, 1));
        sideCol.addView(marks, new LinearLayout.LayoutParams(-1, -2));
        sideButtons = new View[]{prevNext, sideLight, marks};
        boardRow.addView(sideCol, new LinearLayout.LayoutParams(dp(176), -1));
        boardCol.addView(boardRow, new LinearLayout.LayoutParams(-1, 0, 1));
        legend = new TextView(this);
        legend.setGravity(Gravity.CENTER_HORIZONTAL);
        legend.setTextColor(INK);
        sideLegend.setTextColor(INK);
        legend.setPadding(0, dp(2), 0, dp(2));
        if (phone || compact || twoPane || tall) legend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        boardCol.addView(legend);
        // ... or under it.
        LinearLayout nav = row();
        nav.setGravity(Gravity.CENTER);
        backButton = button("\u2630", v -> toList());
        backButton.setContentDescription("Back to the list");
        // On a wide screen there is room to say what the button is.
        if (!phone) backButton.setText("\u2039 List");
        nav.addView(backButton, new LinearLayout.LayoutParams(phone ? dp(48) : -2, -2));
        Button prev = button("\u25C0", v -> step(-1)), next = button("\u25B6", v -> step(1));
        prev.setContentDescription("Previous problem");
        next.setContentDescription("Next problem");
        nav.addView(prev, new LinearLayout.LayoutParams(dp(52), -2));
        Button lightButton = button("Light it", v -> light(current, true));
        primary(lightButton);
        nav.addView(lightButton, new LinearLayout.LayoutParams(0, -2, 1));
        nav.addView(next, new LinearLayout.LayoutParams(dp(52), -2));
        nav.addView(sentButton(false), new LinearLayout.LayoutParams(dp(52), -2));
        nav.addView(favButton(false), new LinearLayout.LayoutParams(dp(52), -2));
        navBar = nav;
        boardCol.addView(nav);
        boardPane = boardCol;

        body = new LinearLayout(this);
        chrome.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        boardHolder = null;
        if (wideShort) {
            boardHolder = new android.widget.FrameLayout(this);
            root.addView(boardHolder, new LinearLayout.LayoutParams(0, -1, 1.1f));
        }
        arrangeBody();
        setContentView(root);
        if (welcome != null) {
            // The start screen stays on top of a screen that was built again (turned, resized).
            if (welcome.getParent() instanceof ViewGroup) ((ViewGroup) welcome.getParent()).removeView(welcome);
            addContentView(welcome, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        placeCoach();
        if (tour != null) {
            // The tutorial stays on top of the screen built again.
            if (tour.getParent() instanceof ViewGroup) ((ViewGroup) tour.getParent()).removeView(tour);
            addContentView(tour, new ViewGroup.LayoutParams(-1, -1));
        }
        if (guide != null) {
            // And so does the walkthrough's card.
            if (guide.getParent() instanceof ViewGroup) ((ViewGroup) guide.getParent()).removeView(guide);
            addContentView(guide, new ViewGroup.LayoutParams(-1, -1));
        }
        showBoardName();
        showLinkStatus();
        showProblem(current);
        updateFilterButton();
    }

    private TextView emptyText;
    private boolean wideShort;
    private View[] sideButtons = new View[0];
    private int screenW;            // dp
    private android.widget.FrameLayout boardHolder;

    /** Build the screen again for a new size, keeping the problem, the editor and the search. */
    private void rebuildUi() {
        if (editing && draft != null) readEditor();
        int first = list == null ? 0 : list.getFirstVisiblePosition();
        hideKeyboard();
        buildUi();
        adapter.notifyDataSetChanged();
        list.setSelection(first);
        showCount();
        if (editing && draft != null) {
            fillEditor();
            board.setProblem(draft, setup);
            board.setEditing(true, this::cycleHold);
            showEditTitle();
        }
        if (messageText != null) {
            stopButton.setVisibility(View.VISIBLE);
            showMessageFrame();
        }
        // The board is a new one: what was shown on it goes on again.
        if (picking != 0) {
            board.setProblem(pickShown, setup);
            board.setEditing(true, this::pickTap);
            infoText.setText(pickTitle(picking));
            if (picking == 4) endlessDraw(false);
            if (picking == 5) routeDraw();
            if (picking == 6) raceDraw(false);
            if (picking == 7) pointDraw();
            if (picking == 3) simonDraw();
        } else if (betaEdit != null) {
            board.setEditing(true, this::betaTap);
            betaEditShow();
        } else if (betaMoves != null) {
            int was = betaAt;
            betaAt = -1;
            board.setBeta(betaLabels, null);
            coachClimb();       // the board was built again: the coach gets back on
            if (was >= 0) betaStep(was + 1);
        }
        showModes();
    }

    private TextView pill(String text, boolean filled, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setMinWidth(dp(44));
        t.setTextColor(filled ? Color.WHITE : Color.rgb(30, 30, 35));
        if (filled) t.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(filled ? ACCENT : Color.WHITE);
        if (!filled) g.setStroke(dp(1), Color.rgb(205, 205, 212));
        t.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), g, g));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        t.setLayoutParams(lp);
        t.setOnClickListener(l);
        return t;
    }

    private android.graphics.drawable.Drawable cross;

    /** A cross to empty the search box, while there's something in it. */
    private void showCross() {
        search.setCompoundDrawables(null, null, search.length() > 0 ? cross : null, null);
    }

    private void primary(Button b) {
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ACCENT));
    }

    private Button sentButton(boolean wide) {
        Button b = button(wide ? "\u2713 Sent" : "\u2713", v -> onSentClick(current));
        b.setTag(wide);
        sentButtons.add(b);
        return b;
    }

    private Button favButton(boolean wide) {
        Button b = button(wide ? "\u2661 Favourite" : "\u2661", v -> toggleFav(current));
        b.setTag(wide);
        favButtons.add(b);
        return b;
    }

    private TextView chip(String side) {
        TextView t = new TextView(this);
        t.setText(side);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        int s = dp(32);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.setMargins(dp(3), 0, dp(3), 0);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> onConnectClick());
        return t;
    }

    private static void detach(View v) {
        if (v != null && v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    // ------------------------------------------------------------- choosing a board

    /** "2016 (A)": a home board and the LED box it is on. */
    private static String homeLabel(String key) {
        return Board.MIXED.equals(key) ? "Mixed wall" : key + " (" + Board.side(key) + ")";
    }

    private static String[] homeLabels() {
        String[] out = new String[Board.HOME_SETUPS.length];
        for (int i = 0; i < out.length; i++) out[i] = homeLabel(Board.HOME_SETUPS[i]);
        return out;
    }

    /** "Mixed wall (both boards)", or on a wall of one board what it is made of. */
    private static String mixedLabel() {
        if (Board.hasSide('B')) return "Mixed wall (both boards)";
        String by = Board.layerSet('A', true);
        return "Mixed wall (" + Board.layerSet('A', false) + (by == null ? "" : " + " + Board.shortName(by)) + ")";
    }

    /** What a board on the second LED box needs. */
    private static String needsB() {
        return Board.sidePi('B') ? " \u00B7 needs the Pi" : " \u00B7 needs LED box B";
    }

    /**
     * The home wall's layout, from the settings: which boards, and the layers of holds on each.
     * The setter and the endless route get to know where the holds are.
     */
    private void applyLayout() {
        Board.loadLayout(prefs);
        ProblemSetter.wall = new ProblemSetter.Wall() {
            public boolean sideB(String set) {
                return Board.side(set) == 'B';
            }

            public float x(String set, int col) {
                return Board.wallX(set, col);
            }

            public float y(String set, int row) {
                return Board.wallY(set, row);
            }
        };
        List<String> sets = new ArrayList<>(java.util.Arrays.asList(Board.HOME_SETUPS));
        for (String s : Board.WALL_SETS) if (Board.isOwn(s)) sets.add(s);
        Maker.wallSets = sets.toArray(new String[0]);
    }

    private boolean isMixed() {
        return Board.MIXED.equals(setup);
    }

    private void showBoardName() {
        SpannableStringBuilder s = new SpannableStringBuilder();
        append(s, "\u2630 Menu", new StyleSpan(Typeface.BOLD));
        String wall = Board.gym ? Board.setupName(setup) : homeLabel(setup);
        if (screenW >= 340) append(s, "  " + wall, new RelativeSizeSpan(0.85f), new ForegroundColorSpan(Color.rgb(95, 95, 100)));
        boardButton.setText(s);
        boardButton.setContentDescription("Menu: back to the tools and the list of climbs. The wall is " + wall + "; choose another on the start screen");
        Welcome.wall(wallName());
    }

    /** The wall in use, as the start screen's button names it. */
    private String wallName() {
        return Board.gym ? Board.setupName(setup) : "Home \u00B7 " + homeLabel(setup);
    }

    private boolean menuAsked;      // ☰ Menu was tapped: the tools stay in sight on a phone on its side, timers or not
    private int menuTaps;           // for the walkthrough

    /** ☰ Menu: out of whatever is open or running, back to the tools with the list of climbs under them. */
    private void toMenu() {
        hideKeyboard();
        leaveAll(() -> {
            elim = null;
            stopLightTest();
            closeBeta();
            if (!fList.isEmpty()) showList("");
            menuAsked = true;
            menuTaps++;
            if (pages || !twoPane) toList();
            else arrangeBody();
            showModes();
        });
    }

    /** Leaves the editor and ends what is running on the board, asking first where something would be lost, and then goes on. */
    private void leaveAll(final Runnable then) {
        leaveDraft(() -> leaveRunning(then));
    }

    private void leaveRunning(final Runnable then) {
        if (picking != 0) {
            leavePicking(() -> leaveRunning(then));
        } else if (play != null) {
            play.leave(() -> leaveRunning(then));
        } else if (circuit != null) {
            new Dlg(this)
                    .setMessage("Stop the circuit? Starting it again begins at the first problem.")
                    .setPositiveButton("Stop it", (d, w) -> {
                        stopCircuit();
                        then.run();
                    })
                    .setNegativeButton("Keep going", null)
                    .show();
        } else {
            then.run();
        }
    }

    /** Ends a game on the board, an ∞ Climb or the picking of holds, asking first where something would be lost. */
    private void leavePicking(final Runnable then) {
        final Runnable end = () -> {
            endPick(false);
            then.run();
        };
        if (picking == 3) {
            addOnAskQuit(then);
        } else if (picking == 5) {
            routeAskQuit(then);
        } else if (picking == 4 && endStage < 4) {
            endlessAskStop(then);
        } else if (picking == 6 && raceStage == 2) {
            new Dlg(this)
                    .setMessage("Stop the endurance duel?")
                    .setPositiveButton("Stop it", (d, w) -> end.run())
                    .setNegativeButton("Keep climbing", null)
                    .show();
        } else if (picking == 7 && pointHolds.size() >= 6) {
            new Dlg(this)
                    .setMessage("Leave the pointer? Its " + pointHolds.size() + " moves are lost unless you save them.")
                    .setPositiveButton("Leave", (d, w) -> end.run())
                    .setNegativeButton("Stay", null)
                    .show();
        } else {
            end.run();
        }
    }

    /** On the start screen: the home wall's boards, then every MoonBoard type for climbing somewhere else. */
    private void pickBoard() {
        final List<String> labels = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        final List<Boolean> gyms = new ArrayList<>();
        // Only the boards ticked under Set up, and the one on screen.
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) {
            if (!boardOn(Board.HOME_SETUPS[i], false) && !(Board.HOME_SETUPS[i].equals(setup) && !Board.gym)) continue;
            labels.add("Home wall \u00B7 " + homeLabel(Board.HOME_SETUPS[i]));
            keys.add(Board.HOME_SETUPS[i]);
            gyms.add(false);
        }
        if (Board.hasMixed() && (boardOn(Board.MIXED, false) || (isMixed() && !Board.gym))) {
            labels.add("Home wall \u00B7 " + mixedLabel());
            keys.add(Board.MIXED);
            gyms.add(false);
        }
        for (int i = 0; i < Board.SETUPS.length; i++) {
            if (!boardOn(Board.SETUPS[i], true) && !(Board.SETUPS[i].equals(setup) && Board.gym)) continue;
            labels.add(Board.SETUP_NAMES[i]);
            keys.add(Board.SETUPS[i]);
            gyms.add(true);
        }
        int now = -1;
        for (int i = 0; i < keys.size(); i++) if (keys.get(i).equals(setup) && gyms.get(i) == Board.gym) now = i;
        new Dlg(this)
                .setTitle("Which wall are you on?")
                .setNeutralButton("Boards you have\u2026", (d, w) -> {
                    ownedFromPick = true;
                    pickBoardsOwned();
                })
                .setSingleChoiceItems(labels.toArray(new String[0]), now, (d, w) -> {
                    d.dismiss();
                    if (keys.get(w).equals(setup) && gyms.get(w) == Board.gym) return;
                    // Behind the start screen a problem may be open that isn't saved, or a game may be running.
                    leaveAll(() -> switchBoard(keys.get(w), gyms.get(w)));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean ownedFromPick;      // "Boards you have" was opened from the choice of the wall: back to that
    private boolean boxWanted;          // a wall away from home was chosen on the start screen: ask for its LED box once that closes
    private boolean reloadBoard;        // the wall's layout changed: load the board on screen again

    private void switchBoard(String key, boolean gym) {
        if (key.equals(setup) && gym == Board.gym && !reloadBoard) return;
        reloadBoard = false;
        endPlay();      // a game is on one board
        endModes();
        stopRest(-1);
        if (editing) {
            hideKeyboard();
            dropDraft();
            board.setEditing(false, null);
        }
        boolean playing = messageText != null || SystemClock.uptimeMillis() < partyEnd;
        if (playing) {
            // A letter or a party pattern mustn't stay behind on the board we leave.
            for (BleLink l : messageText != null ? messageLinks() : links()) l.clear();
        }
        main.removeCallbacks(partyTick);
        partyEnd = 0;
        stopMessage(false);
        boolean placeChanged = gym != Board.gym;
        // Its LED numbers are for the board we're leaving.
        linkA.forgetLast();
        linkB.forgetLast();
        linkG.forgetLast();
        Board.gym = gym;
        setup = key;
        if (!gym && !piInUse()) linkB.disconnect();
        Board.jugs = prefs.getBoolean(jugsKey(), false);
        prefs.edit().putBoolean("gym", gym).putString(gym ? "gymSetup" : "setupKey", key).apply();
        current = null;
        showingProblem = false;
        showBoardName();
        loadSetup(key);
        arrangeBody();
        showProblem(null);
        if (placeChanged) {
            // Let go of the boxes of the place we left, and find this place's.
            for (BleLink l : new BleLink[]{linkA, linkB, linkG}) {
                if (playing) l.finishAndDisconnect();
                else l.disconnect();
            }
            startBluetooth();
            boxWanted = gym;
            if (welcome == null) askForBox();
        }
        showLinkStatus();
    }

    /** A MoonBoard away from home with no LED box chosen for it yet: which one is it? */
    private void askForBox() {
        if (!boxWanted) return;
        boxWanted = false;
        if (Board.gym && !touring && guide == null && prefs.getString("dev_G", null) == null
                && hasBluetoothPermissions() && linkG.isBluetoothOn()) {
            pickGymBox(false);
        }
    }

    // -------------------------------------------------------------------- filters

    private void showFilters() {
        if (!fList.isEmpty()) {
            toast("A list shows all its problems. For the filters, go back with \"All problems\".");
            return;
        }
        LinearLayout fp = new LinearLayout(this);
        fp.setOrientation(LinearLayout.VERTICAL);
        fp.setPadding(dp(16), dp(8), dp(16), dp(8));
        final Spinner show = spinner(SHOW, fShow), angle = spinner(ANGLES, fAngle == 2 ? 1 : 0);
        final Spinner from = spinner(gradeLabels(), fFrom), to = spinner(gradeLabels(), fTo);
        final Spinner sort = spinner(SORTS, fSort);
        final CheckBox hide = new CheckBox(this);
        hide.setText("Hide problems I've sent");
        hide.setChecked(fHideSent);
        fp.addView(label("Show"));
        fp.addView(show);
        fp.addView(hide);
        fp.addView(label("Wall angle"));
        fp.addView(angle);
        fp.addView(label("Grade from"));
        fp.addView(from);
        fp.addView(label("to"));
        fp.addView(to);
        fp.addView(label("Sort by"));
        fp.addView(sort);
        ScrollView sv = new ScrollView(this);
        sv.addView(fp);
        new Dlg(this)
                .setTitle("Filters")
                .setView(sv)
                .setPositiveButton("Done", null)
                .setNegativeButton(holdFilter.isEmpty() ? "Find by hold\u2026" : "Find by hold (" + holdFilter.size() + ")\u2026",
                        (d, w) -> main.post(() -> startPick(1)))
                .setNeutralButton("Clear", (d, w) -> {
                    holdFilter.clear();
                    show.setSelection(0);
                    from.setSelection(0);
                    to.setSelection(Grades.FONT.length - 1);
                    hide.setChecked(false);
                })
                .setOnDismissListener(d -> {
                    fShow = show.getSelectedItemPosition();
                    fAngle = angle.getSelectedItemPosition() == 1 ? 2 : 1;
                    fFrom = from.getSelectedItemPosition();
                    fTo = to.getSelectedItemPosition();
                    fSort = sort.getSelectedItemPosition();
                    fHideSent = hide.isChecked();
                    saveFilterPrefs();
                    refilterNow();
                })
                .show();
    }

    private void saveFilterPrefs() {
        prefs.edit()
                .putInt("show2", fShow).putInt("angle", fAngle).putInt("from", fFrom).putInt("to", fTo)
                .putInt("sort2", fSort).putBoolean("hideSent", fHideSent).putString("search", query)
                .apply();
    }

    private boolean isFiltered() {
        return fShow != 0 || fFrom != 0 || fTo != Grades.FONT.length - 1 || fHideSent;
    }

    private void updateFilterButton() {
        filterButton.setText(isFiltered() || !holdFilter.isEmpty() ? "Filters \u2022" : "Filters");
    }

    private String filterSummary() {
        String grades = fFrom == 0 && fTo == Grades.FONT.length - 1 ? "all grades"
                : Grades.FONT[Math.min(fFrom, fTo)] + "\u2013" + Grades.FONT[Math.max(fFrom, fTo)];
        return SHOW[fShow] + (fHideSent ? " \u00B7 not sent" : "") + " \u00B7 " + ANGLES[fAngle == 2 ? 1 : 0] + " \u00B7 " + grades
                + " \u00B7 " + SORTS[fSort];
    }

    // ------------------------------------------------------------------ party mode
    // Random colours on every LED for 5 seconds, sent over Bluetooth (so the official boxes
    // join in), then back to the last problem.
    private static final long PARTY_MS = 5000;
    private static final long PARTY_STEP_MS = 333;   // 3 changes a second
    private long partyEnd;
    private final Runnable partyTick = this::partyTick;
    // Party pattern per board: a colour letter index for each LED, or -1 for off.
    private int[] partyA = new int[0], partyB = new int[0];
    // How many lights a board can have on and still get a new pattern every step. The official
    // box takes slow, confirmed writes, so it starts low and adjusts itself. One count for
    // both boards, so they look the same; set by the slower board.
    private int partyCap = 20;

    private void startParty() {
        if (picking == 4) endPick(false);
        stopMessage(false);
        wallForShow();
        int leds = Board.COLS * Board.rows(setup);
        partyA = new int[leds];
        partyB = new int[leds];
        java.util.Arrays.fill(partyA, -1);
        java.util.Arrays.fill(partyB, -1);
        partyEnd = SystemClock.uptimeMillis() + PARTY_MS;
        for (BleLink l : links()) l.wake();
        main.removeCallbacks(partyTick);
        main.post(partyTick);
        Toast.makeText(this, "Party! \uD83C\uDF89", Toast.LENGTH_SHORT).show();
    }

    /** The LED boxes of the place we're in. */
    private BleLink[] links() {
        return Board.gym ? new BleLink[]{linkG} : piInUse() ? new BleLink[]{linkA, linkB} : new BleLink[]{linkA};
    }

    private void partyTick() {
        BleLink[] ls = links();
        if (SystemClock.uptimeMillis() < partyEnd) {
            boolean busy = false;
            for (BleLink l : ls) busy |= l.isReady() && !l.isIdle();
            if (busy) {
                // A board is still sending: fewer lights next time, and wait for it.
                partyCap = Math.max(6, partyCap * 85 / 100);
            } else {
                partyCap = Math.min(partyA.length, partyCap);
                for (int i = 0; i < ls.length; i++) {
                    // The Pi (B) has more colours than the official boxes.
                    partyStep(ls[i], ls[i] == linkB ? "SPEUVWXYZ" : "SPE", i == 0 ? partyA : partyB, partyCap);
                }
                // Both kept up: try a few more lights next time.
                partyCap = Math.min(partyA.length, partyCap + Math.max(1, partyCap / 20));
            }
            main.postDelayed(partyTick, PARTY_STEP_MS);
        } else {
            partyEnd = 0;
            for (BleLink l : ls) restoreWhenIdle(l, 0);
        }
    }

    /** Change a third of the lights at random and send the board its new pattern. */
    private void partyStep(BleLink l, String letters, int[] st, int cap) {
        if (!l.isReady()) {
            l.wake();
            return;
        }
        final int leds = st.length;
        int lit = 0;
        for (int v : st) if (v >= 0) lit++;
        // Exactly a third of the lit lights change, picked at random. Each gets a new
        // colour; if the board isn't full, some move to a new spot instead.
        int[] on = new int[lit];
        int k = 0;
        for (int i = 0; i < leds; i++) if (st[i] >= 0) on[k++] = i;
        int change = lit / 3;
        for (int n = 0; n < change; n++) {
            int pick = n + rnd.nextInt(lit - n);
            int i = on[pick];
            on[pick] = on[n];
            on[n] = i;
            if (lit < leds && rnd.nextBoolean()) {
                int j = randomLed(st, false);
                st[j] = newColour(-1, letters.length());
                st[i] = -1;
            } else {
                st[i] = newColour(st[i], letters.length());
            }
        }
        // Keep the number of lights at the cap.
        while (lit < cap) { st[randomLed(st, false)] = rnd.nextInt(letters.length()); lit++; }
        while (lit > cap) { st[randomLed(st, true)] = -1; lit--; }
        StringBuilder b = new StringBuilder(ledFlags(false)).append("l#");
        int start = b.length();
        for (int i = 0; i < leds; i++) {
            if (st[i] < 0) continue;
            if (b.length() > start) b.append(',');
            b.append(letters.charAt(st[i])).append(i);
        }
        l.sendOnce(b.append('#').toString());
    }

    /** A random colour different from the old one. */
    private int newColour(int old, int count) {
        int c = rnd.nextInt(count);
        return c == old ? (c + 1) % count : c;
    }

    /** A random LED that is on (lit = true) or off. */
    private int randomLed(int[] st, boolean lit) {
        while (true) {
            int i = rnd.nextInt(st.length);
            if ((st[i] >= 0) == lit) return i;
        }
    }

    /** Put the last problem back once the last pattern has gone out, so the messages don't mix. */
    private void restoreWhenIdle(BleLink l, int tries) {
        if (l.isReady() && !l.isIdle() && tries < 60) {
            main.postDelayed(() -> restoreWhenIdle(l, tries + 1), 50);
            return;
        }
        l.resendLast();
    }

    // ------------------------------------------------------- messages on the board
    // A word or two written on the LEDs, one letter at a time; on the mixed wall two, one on each board.

    private static final String[] MESSAGE_COLOURS = {"Blue", "Green", "Red", "A new colour each letter"};
    private static final String[] MESSAGE_SPEEDS = {"Slow", "Normal", "Fast"};
    private static final int[] MESSAGE_MS = {1600, 1000, 650};
    private String messageText;      // null when no message is playing
    private int messageAt, messageColour, messageMs, messageWaits;      // messageAt: which of the frames
    private List<int[]> messageFrames = new ArrayList<>();
    private boolean messageRepeat, messageGap, messageTwo;
    private final Runnable messageTick = this::messageTick;

    private void showMessage() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText text = new EditText(this);
        text.setHint("SEND IT");
        text.setSingleLine(true);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        text.setText(prefs.getString("message", ""));
        text.setSelectAllOnFocus(true);
        p.addView(text);
        LinearLayout quick = new LinearLayout(this);
        for (String s : new String[]{"SEND IT", "ALLEZ", "COME ON", "321 GO", "\u2665"}) {
            quick.addView(pill(s, false, v -> {
                text.setText(s);
                text.setSelection(s.length());
            }));
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(quick);
        p.addView(hs);
        final Spinner colour = spinner(MESSAGE_COLOURS, clamp(prefs.getInt("messageColour", 3), 4));
        final Spinner speed = spinner(MESSAGE_SPEEDS, clamp(prefs.getInt("messageSpeed", 1), 3));
        LinearLayout r = row();
        r.addView(label("Colour"));
        r.addView(colour, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(label("Speed"));
        r.addView(speed);
        p.addView(r);
        final CheckBox repeat = new CheckBox(this);
        repeat.setText("Keep repeating until I stop it");
        p.addView(repeat);
        TextView note = new TextView(this);
        note.setText(twoLetters() ? "The wall shows two letters at a time, one on each board, then goes back to the problem."
                : "The board shows one letter at a time, then goes back to the problem.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(dp(4), dp(4), dp(4), 0);
        p.addView(note);
        ScrollView sv = new ScrollView(this);       // the keyboard leaves little room on a small phone
        sv.addView(p);
        AlertDialog d = new Dlg(this)
                .setTitle("Write on the board")
                .setView(sv)
                .setPositiveButton("Send", (dd, w) -> {
                    String m = text.getText().toString();
                    if (m.trim().isEmpty()) m = "SEND IT";
                    prefs.edit().putString("message", m).putInt("messageColour", colour.getSelectedItemPosition())
                            .putInt("messageSpeed", speed.getSelectedItemPosition()).apply();
                    hideKeyboard();
                    final String say = m;
                    leaveDraft(() -> playMessage(say, colour.getSelectedItemPosition(),
                            MESSAGE_MS[speed.getSelectedItemPosition()], repeat.isChecked()));
                })
                .setNegativeButton("Cancel", null)
                .create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        text.requestFocus();
    }

    private void playMessage(String raw, int colour, int letterMs, boolean repeat) {
        String m = Letters.clean(raw);
        if (m.isEmpty()) {
            toast("Nothing to show: use letters, numbers and ! ? . , - + : /");
            return;
        }
        if (picking == 4) endPick(false);
        wallForShow();
        if (editing) stopEditing();
        main.removeCallbacks(partyTick);
        if (partyEnd > 0) {
            // The party stops here: a board that isn't in the message goes back to its problem.
            List<BleLink> in = java.util.Arrays.asList(messageLinks());
            for (BleLink l : links()) if (!in.contains(l)) restoreWhenIdle(l, 0);
        }
        partyEnd = 0;
        boolean any = false;
        for (BleLink l : messageLinks()) {
            l.wake();
            any |= l.isSet();
        }
        if (!any) toast("No board connected: showing it here only");
        messageText = m;
        messageTwo = twoLetters();
        messageFrames = Letters.frames(m, messageTwo);
        messageAt = 0;
        messageColour = colour;
        messageMs = letterMs;
        messageRepeat = repeat;
        messageGap = false;
        messageWaits = 0;
        if ((pages && !showingProblem) || listOnly) {
            showingProblem = true;
            listOnly = false;
            arrangeBody();
        }
        stopButton.setVisibility(View.VISIBLE);
        main.removeCallbacks(messageTick);
        main.post(messageTick);
    }

    /** The boxes a message goes to: the board on screen, or both boards of the mixed wall. */
    private BleLink[] messageLinks() {
        if (Board.gym) return new BleLink[]{linkG};
        if (isMixed()) return new BleLink[]{linkA, linkB};
        return new BleLink[]{link(Board.side(setup))};
    }

    /** Whether two boards stand next to each other: a message then has a letter on each. */
    private boolean twoLetters() {
        return isMixed() && Board.hasSide('A') && Board.hasSide('B');
    }

    private char messageMarker(int index) {
        return "PSE".charAt(messageColour < 3 ? messageColour : index % 3);
    }

    private void messageTick() {
        if (messageText == null) return;
        BleLink[] ls = messageLinks();
        // Wait for the last letter to finish sending; before the first letter, also give a box
        // that was let go for other phones a few seconds to reconnect. A board that isn't
        // there doesn't hold the message up: it still shows on the screen.
        boolean busy = false;
        for (BleLink l : ls) {
            busy |= l.isReady() && !l.isIdle();
            if (messageAt == 0 && l.isSet() && !l.isReady()) {
                l.wake();
                busy = true;
            }
        }
        if (busy && messageWaits++ < 40) {
            main.postDelayed(messageTick, 100);
            return;
        }
        messageWaits = 0;
        if (messageAt == 0 && twoLetters()) {
            // With only one of the two boards connected half the letters would be missing on the wall: that
            // one then writes the whole message, a letter at a time.
            boolean one = !testClean && linkA.isReady() != linkB.isReady();
            if (one && messageTwo) toast("Only Moonboard " + (linkA.isReady() ? "A" : "B") + " is connected: one letter at a time");
            messageTwo = !one;
            messageFrames = Letters.frames(messageText, messageTwo);
        }
        if (messageAt >= messageFrames.size()) {
            if (messageRepeat) {
                messageAt = 0;
                for (BleLink l : ls) l.sendOnce("l##");
                board.setPixels(new int[Board.COLS * Board.rows(setup)]);
                main.postDelayed(messageTick, messageMs);
            } else {
                stopMessage(true);
            }
            return;
        }
        final int rows = Board.rows(setup);
        final int[] f = messageFrames.get(messageAt);
        char left = Letters.shown(messageText, f, messageTwo, false), right = Letters.shown(messageText, f, messageTwo, true);
        final int[] was = messageAt == 0 ? null : messageFrames.get(messageAt - 1);
        // The same letter (or the same two) twice in a row: a blink in between, so it reads as two.
        if (!messageGap && was != null && left != ' ' && Letters.shown(messageText, was, messageTwo, false) == left
                && Letters.shown(messageText, was, messageTwo, true) == right) {
            messageGap = true;
            for (BleLink l : ls) l.sendOnce("l##");
            board.setPixels(new int[Board.COLS * rows]);
            main.postDelayed(messageTick, 180);
            return;
        }
        messageGap = false;
        for (BleLink l : ls) {
            boolean second = messageTwo && l == linkB;
            l.sendOnce(Letters.ledMessage(Letters.lit(second ? right : left, rows), rows,
                    messageMarker(second ? f[1] - 1 : f[0]), ledFlags(false)));
        }
        showMessageFrame();
        messageAt++;
        main.postDelayed(messageTick, messageMs);
    }

    /** The letter being shown (or the two), on the board picture and in the line above it. */
    private void showMessageFrame() {
        if (messageText == null) return;
        infoText.setVisibility(View.VISIBLE);
        final int[] f = messageFrames.get(Math.min(messageAt, messageFrames.size() - 1));
        final int rows = Board.rows(setup), leds = Board.COLS * rows;
        int[] px = new int[leds * (messageTwo ? 2 : 1)];
        for (int n = 0; n < px.length / leds; n++) {
            boolean[] lit = Letters.lit(Letters.shown(messageText, f, messageTwo, n == 1), rows);
            char marker = messageMarker(n == 1 ? f[1] - 1 : f[0]);
            int colour = marker == 'P' ? 0xFF2878FF : marker == 'S' ? 0xFF00C846 : 0xFFEB2828;
            for (int i = 0; i < leds; i++) px[n * leds + i] = lit[i] ? colour : 0;
        }
        board.setPixels(px);
        SpannableStringBuilder s = new SpannableStringBuilder();
        s.append(messageText, 0, f[0]);
        append(s, messageText.substring(f[0], f[1]), new StyleSpan(Typeface.BOLD),
                new BackgroundColorSpan(Color.rgb(255, 224, 130)));
        s.append(messageText, f[1], messageText.length());
        s.setSpan(new RelativeSizeSpan(1.5f), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        infoText.setText(s);
    }

    private void stopMessage(boolean restore) {
        if (messageText == null) return;
        messageText = null;
        main.removeCallbacks(messageTick);
        if (stopButton != null) stopButton.setVisibility(View.GONE);
        if (board != null) board.setPixels(null);
        if (restore) {
            for (BleLink l : messageLinks()) restoreWhenIdle(l, 0);
            showProblem(current);
        }
    }

    /** Clear the boards. */
    private void lightsOff() {
        offAsked++;
        if (picking == 4 || picking == 6) endPick(false);
        final boolean rested = resting();
        stopMessage(false);
        stopRest(-1);
        stopLightTest();
        closeBeta();
        tellLit(null);
        main.removeCallbacks(partyTick);
        partyEnd = 0;
        boolean any = false;
        for (BleLink l : links()) any |= l.send("l##");
        toast(any ? (rested ? "Lights off, rest timers stopped" : "Lights off") : "No board connected");
        showProblem(current);
    }

    /** Text sent before a problem: "~M*" tells an official box it is a Mini (12 rows). */
    /**
     * @param problem for a problem; false for a message or party pattern, where "also light the
     *                LED above each hold" would smear the picture
     */
    private String ledFlags(boolean problem) {
        if (!Board.gym) return "";
        StringBuilder f = new StringBuilder();
        if (problem && prefs.getBoolean("lightAbove", false)) f.append('D');
        if (Board.rows(setup) == 12) f.append(f.length() > 0 ? "," : "").append('M');
        return f.length() == 0 ? "" : "~" + f + "*";
    }

    // ----------------------------------------------------------------------- menu

    private void showMenu(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        menuPopup = m;
        menuOpened++;
        m.setOnDismissListener(x -> {
            if (menuPopup == x) menuPopup = null;
        });
        android.view.Menu mm = m.getMenu();
        if (musicStays() && musicOn() && !testing) {
            mm.add(0, 18, 0, "\u266A Next track" + (Music.playing() && trackNo >= 0 ? "  (now: " + trackName + ")" : ""));
            mm.add(0, 20, 0, "\u266A Change album\u2026");
            mm.add(0, 21, 0, prefs.getBoolean("musicOrder", false) ? "\u266A Shuffle: off, the tracks play in order" : "\u266A Shuffle: on");
            mm.add(0, 19, 0, "\u266A Music off");
        }
        mm.add(0, 2, 0, "Light a problem when I tap it").setCheckable(true).setChecked(autoLight);
        mm.add(0, 3, 0, Board.gym ? "Board: connect / choose another" : "Boards: connect / disconnect");
        mm.add(0, 6, 0, Board.gym || !piInUse() ? "Let other phones use the board too" : "Share Moonboard A with other phones")
                .setCheckable(true).setChecked(prefs.getBoolean(Board.gym ? "shareG" : "shareA", true));
        mm.add(0, 7, 0, "Holds on the wall\u2026");
        if (!Board.gym && (!isMixed() || !Board.staggered())) {
            mm.add(0, 8, 0, "Standard colours (green, blue, red)").setCheckable(true).setChecked(Board.standardColors);
        }
        if (Board.gym) {
            mm.add(0, 9, 0, "Also light the LED above each hold").setCheckable(true)
                    .setChecked(prefs.getBoolean("lightAbove", false));
        }
        mm.add(0, 10, 0, "My logbook");
        mm.add(0, 11, 0, "Check for new problems");
        mm.add(0, 12, 0, "Backup\u2026");
        mm.add(0, 4, 0, "Import problems from a file");
        mm.add(0, 5, 0, "Save my problems to a file");
        mm.add(0, 16, 0, "Share climbs with someone nearby\u2026");
        mm.add(0, 14, 0, "Set up: boards, buttons, wall\u2026");
        mm.add(0, 15, 0, "Tutorial");
        mm.add(0, 17, 0, "Walkthrough: try it all yourself");
        mm.add(0, 13, 0, "Help");
        m.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 2:
                    autoLight = !autoLight;
                    prefs.edit().putBoolean("auto", autoLight).apply();
                    toast(autoLight ? "Tapping a problem lights it" : "Use \"Light it\" to light a problem");
                    break;
                case 3: onConnectClick(); break;
                case 4: pickImport(); break;
                case 5: pickExport(); break;
                case 16: showShare(); break;
                case 6: {
                    String key = Board.gym ? "shareG" : "shareA";
                    boolean on = !prefs.getBoolean(key, true);
                    prefs.edit().putBoolean(key, on).apply();
                    (Board.gym ? linkG : linkA).setRelease(on);
                    toast(on ? "The board is let go a few seconds after each problem lights"
                             : "The board stays connected to this device");
                    break;
                }
                case 7: pickHoldSetBoard(); break;
                case 8:
                    Board.standardColors = !Board.standardColors;
                    prefs.edit().putBoolean("standardColors", Board.standardColors).apply();
                    showProblem(current);
                    board.invalidate();
                    if (current != null && !editing) light(current, false);
                    break;
                case 9: {
                    boolean on = !prefs.getBoolean("lightAbove", false);
                    prefs.edit().putBoolean("lightAbove", on).apply();
                    if (current != null && !editing) light(current, false);
                    break;
                }
                case 10: showLogbook(); break;
                case 11: checkForProblems(true); break;
                case 12: showBackup(); break;
                case 13: showHelp(); break;
                case 14: showSetup(); break;
                case 15: startTour(); break;
                case 17: startGuide(); break;
                case 18:
                    musicAsked = true;
                    musicLost = false;
                    if (Music.playing()) Music.next();
                    else syncMusic();
                    break;
                case 20: pickAlbum(); break;
                case 21: toggleMusicOrder(); break;
                case 19:
                    prefs.edit().putBoolean("musicOff", true).apply();
                    syncMusic();
                    toast("Music off. \uD83D\uDD0A on the start screen (\u2302 Home) turns it on again.");
                    break;
            }
            return true;
        });
        m.show();
    }

    private void showHelp() {
        String t = "\u2022 Choose your wall on the start screen (\u2302 Home), with the button Wall. " + (piInUse() ? "\"Home wall\" is our two boards; "
                + "the others are for any MoonBoard anywhere: pick its type, then its LED box.\n\n" : "Pick your MoonBoard's type, then its LED box.\n\n")
                + "\u2022 \u2630 Menu (top left) brings you back from anywhere, a problem, the AI, a game or an \u221E Climb, to the buttons for all "
                + "of these, with the list of climbs under them. It asks first if something isn't saved or a game is running.\n\n"
                + "\u2022 Tap a problem to see it and light it up. \u25C0 \u25B6 step through the list.\n\n"
                + "\u2022 \u2713 logs a send; \u2661 keeps a favourite. Filters can hide what you've sent.\n\n"
                + "\u2022 + New: tap holds to set your own problem. Each tap changes a hold: start, hand, "
                + "finish, off. \"Jugs on\" shows a dot in every spot with no MoonBoard hold, for a jug of your own: "
                + "a problem can be all jugs, or jugs and MoonBoard holds.\n\n"
                + "\u2022 AI problem: the app sets one for you at the grade and reach you ask for. Change it "
                + "if you like. Save keeps it under Filters, Show, My AI climbs; Another makes a new one; Beta shows how the "
                + "hands go as the setter sees it (Edit writes your own, which is then the one shown); \u2039 List goes back "
                + "to the problems. Up to 6B it sets no problem that hinges on a cross of the hands, two gastons at once, "
                + "a match on a hold too small for two hands, or a hold taken from its hard side; on the mixed wall, where a problem "
                + "goes far sideways, it keeps clear of them at every grade.\n\n"
                + "\u2022 Filters: the wall's angle is 40\u00B0 or 25\u00B0, never both. A problem of yours is kept for both, "
                + "and the list shows the one for the angle chosen.\n\n"
                + "\u2022 With a problem open: Rest puts a timer on the wall in lights (one column at the edge), Beta shows which hand goes where (Edit there writes your own, kept on this device), "
                + "Video keeps clips of the problem and links to videos of it on Instagram or YouTube, " + (tool("queue") ? "+ Queue lines it up for the next climber, " : "") + "+ List keeps it on a list, "
                + "Like this makes a new problem much like it.\n\n"
                + "\u2022 Lists: your own lists, circuits (a list climbed in order with rests) and sessions the app builds.\n\n"
                + (tool("queue") ? "\u2022 Queue: what is on the wall now and who is up next, shared by every phone at the wall.\n\n" : "")
                + "\u2022 \u221E Climb: an endless route. Two holds light to get on; after 20 seconds they flash, and from then on a new hold "
                + "lights every few seconds (3 to 20, yours to set), for 5 to 30 minutes or with no limit. It goes up (straight, on a "
                + "diagonal, or some of each), across the top row four columns a move until one hand is at the far side, down on the "
                + "biggest holds until your hands are on rows 4 to 6, and up again another way. The last six holds stay lit: a way up keeps all its holds lit until there are "
                + "six, and from then on the oldest goes out as a new one lights. With hands and feet the board on screen says which "
                + "are for the hands (L, R) and which for the feet (ft); the ones with no letter are the holds left behind. Going "
                + "down the feet lead; your hands stop on rows 4 to 6, your feet go on to the kicker, and the foot holds go out one "
                + "by one until only the two hand holds are lit. "
                + "With any feet, the six are all hand holds. Grades "
                + "run from \"Jugs only\" (our own jugs) to 6C. \"Your own\u2026\" there is for a route you set yourself: tap the holds "
                + "in the order you climb them (a hold can come more than once), ten moves show at a time with a slider to look back, "
                + "and you choose the seconds for each move.\n\n"
                + (Board.gym ? "" : "\u2022 Our own jugs: \"Jugs on\" in + New shows a dot wherever the board has no MoonBoard hold; set problems from jugs, "
                + "or jugs and MoonBoard holds. The AI can mix them in, and then goes a step easier (5 at 25\u00B0, 6A at 40\u00B0).\n\n")
                + (Board.gym ? "" : "\u2022 Red on the mixed wall: both holds of that light, or a hold for the feet only. The pill \"Red: \u2026\" in + New "
                + "chooses, and the line under the board says which it is for the problem on screen.\n\n")
                + "\u2022 AI problem has two boxes for the feet. \"Add foot holds where the hands have no feet below\" adds holds to stand on "
                + "that light like any other hold" + (Board.gym ? "" : " (on the mixed wall such a problem can still use both holds of one light)")
                + ". \"Make them feet-only holds (red)\" is the separate choice: those holds then light red with an F, no hands.\n\n"
                + "\u2022 Holds for the feet only, on any board: the pill \"Feet only\" in + New. Such a hold is red with an F; the problem's hands "
                + "then light blue. MoonBoard's own app has no such hold. Problems without them use green start, blue hand, red finish on a "
                + "wall with nothing beside its lights (\u22EE \u2192 Standard colours changes that).\n\n"
                + "\u2022 The kicker's holds for the feet show under the board in an endless climb with hands and feet, with \"ft\" where the feet go. "
                + "On the mixed wall the offset sets have their own there, half a hold over like the sets themselves.\n\n"
                + "\u2022 \u22EE \u2192 Share climbs with someone nearby: your problems (and their videos, if wanted) go to another device over "
                + "the same Wi-Fi, found by itself, or as a file.\n\n"
                + "\u2022 Games, on your own: Lights out (the problem shows for a few seconds, then the wall and the screen go dark), On the minute "
                + "(a new problem every minute or two), Mystery grade (climb it, then guess), Handicap dice (a rule thrown for the open problem), "
                + "and Twins and mirrors: the open problem on the other holds of your wall and flipped left to right, each one to light or to save "
                + "(also by holding a finger on a problem).\n\n"
                + "\u2022 Games, together: Duel with handicap (each at their own grade, 3-2-1 points), H-O-R-S-E (set one; whoever can't repeat it "
                + "takes a letter), Endurance duel (two endless climbs side by side on the two boards, faster and faster), Pointer (tap holds and "
                + "the lights lead the climber), Simon (add-on from memory), the add-on game and Eliminate (an AI climb loses a hold every round, "
                + "down to three). A message written on the wall a letter at a time and the party lights are there too.\n\n"
                + "\u2022 Filters has \"Find by hold\": tap holds and see the problems that use them.\n\n"
                + "\u2022 \u2302 Home goes to the start screen: Set up (your boards, which buttons show, missing holds, "
                + "the light test), the one-minute tutorial that taps for you, and the walkthrough, the long one in which you "
                + "do every step yourself (also in the \u22EE menu; it never starts by itself).\n\n"
                + "\u2022 The start screen plays the app's own music, 24 techno tracks in a random order: \uD83D\uDD0A mutes it, a "
                + "tap on the track's name goes to another one, the button beside it (Shuffle / In order) plays the tracks shuffled or one after the other, Change album has sixteen more albums of 24 tracks, each in another kind "
                + "of electronic music (the one you choose is what plays from then on), and Climb with music keeps it playing after "
                + "Begin (the \u22EE menu then has Next track, Change album, Shuffle and Music off). A logged send gets a hooray: people clapping, with a few whistles. Set up has a chime instead, or none.\n\n"
                + "\u2022 Choose your climbing coach, on the start screen, puts a cartoon coach in the app (not on the start screen itself): it stands where there is "
                + "room, says something now and then, cheers a send, and when you open Beta it gets on the wall and climbs the moves, "
                + "hands where the beta (the app's or your own) says, feet where its own legs reach. It climbs an \u221E Climb too, "
                + "moving to every new hold as it lights. The climbing coach is in front of everything else on the screen. Each is drawn to its height and "
                + "build, so a short one cuts loose where a tall one keeps the feet on; on a really big move every coach's feet "
                + "come off, and it hangs from one hand for a moment. On the ground it speaks every 10 to 60 seconds, cheers, "
                + "stretches, walks about, climbs the side of the board, and goes through the hand moves of the problem that is up. "
                + "Touch and hold the coach to carry it to another place: it stays there until you change the view (the list, "
                + "the filters, the start screen), and after five minutes it walks to the board, climbs its side and comes back. "
                + "\"No coach\" takes it away.\n\n"
                + "\u2022 When a newer version of the app is out, the start screen says so, and a tap on the note opens the download "
                + "page. For that the app asks GitHub for the latest version when the start screen opens, at most once a day; "
                + "Set up has the switch \"Tell me when a newer version is out\".\n\n"
                + (piInUse() && !Board.gym ? "\u2022 The dots (A, B) are the LED boxes: green means connected. Tap one to connect.\n\n"
                        : "\u2022 The dot at the top is the LED box: green means connected. Tap it to connect.\n\n")
                + "\u2022 Pinch the board to zoom; double-tap to zoom in and out.\n\n"
                + "\u2022 Hold a finger on a problem in the list for more: copy, edit, delete.\n\n"
                + "\u2022 The \u22EE menu has the logbook, updates to the problems, backup and the hold sets on your wall.";
        new Dlg(this).setTitle("How to use Board Lights").setMessage(t)
                .setPositiveButton("OK", null).show();
    }

    /** Choose which board's hold sets to change (the mixed wall has four). */
    private void pickHoldSetBoard() {
        if (!isMixed()) {
            showHoldSets(setup);
            return;
        }
        new Dlg(this)
                .setTitle("Which board's holds?")
                .setItems(homeLabels(), (d, w) -> showHoldSets(Board.HOME_SETUPS[w]))
                .show();
    }

    /** Tick the hold sets that are on the wall; problems needing other holds are hidden. */
    private void showHoldSets(String which) {
        final List<String> names = Board.holdSetNames(which);
        if (names.isEmpty()) return;
        final String[] items = names.toArray(new String[0]);
        final boolean[] on = new boolean[items.length];
        for (int i = 0; i < items.length; i++) on[i] = Board.isSetOn(which, items[i]);
        new Dlg(this)
                .setTitle("Hold sets on " + (Board.gym ? "this " + Board.setupName(which) : "our " + which + " board"))
                .setMultiChoiceItems(items, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    java.util.Set<String> off = new java.util.HashSet<>();
                    for (int i = 0; i < items.length; i++) if (!on[i]) off.add(items[i]);
                    Board.setSetsOff(which, off);
                    board.invalidate();
                    refilterNow();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Move to the previous or next problem in the list. */
    private int lastIndex = -1;     // where the open problem is, or was, in the list
    private String shownFor = "";   // the filters the list was made with
    private String askedFor;        // the same without the search words; null until the first list is up

    private void step(int d) {
        if (shown.isEmpty()) return;
        int i = current == null ? -1 : shown.indexOf(current);
        int n = 0;
        if (i >= 0) n = i + d;
        // The open problem has left the list (just sent, say): the one after it is in its place now.
        else if (current != null && lastIndex >= 0) n = d > 0 ? lastIndex : lastIndex - 1;
        n = Math.max(0, Math.min(shown.size() - 1, n));
        select(shown.get(n));
        list.setItemChecked(n, true);
        list.setSelection(Math.max(0, n - 2));
    }

    private void pickRandom() {
        if (shown.isEmpty()) {
            toast("No problems to pick from");
            return;
        }
        int n = rnd.nextInt(shown.size());
        select(shown.get(n));
        list.setItemChecked(n, true);
        list.setSelection(Math.max(0, n - 2));
    }

    @Override
    public void onBackPressed() {
        if (tour != null) {
            tour.skip();
        } else if (welcome != null) {
            welcomed = true;
            closeWelcome();
        } else if (messageText != null) {
            stopMessage(true);
        } else if (picking != 0) {
            leavePicking(() -> { });
        } else if (betaEdit != null) {
            betaLeaveEdit();
        } else if (betaMoves != null) {
            closeBeta();
        } else if (editing) {
            // A new problem or one the AI set came from the list; one of yours that is being changed, from its own page.
            if (editingOriginal == null) leaveDraft(this::toList);
            else leaveDraft(() -> { });
        } else if (listOnly) {
            listOnly = false;
            arrangeBody();
        } else if (pages && showingProblem) {
            showingProblem = false;
            arrangeBody();
        } else if (!fList.isEmpty()) {
            stopCircuit();
            showList("");
        } else {
            super.onBackPressed();
        }
    }

    /**
     * Two panes: the list and the board side by side. Tablet upright: the board above the list.
     * Phone: the list, or the problem, one screen at a time.
     * Editing: the board with the editor next to it or under it.
     */
    private String bodyKind = "";

    private void arrangeBody() {
        if (editing || picking != 0) menuAsked = false;
        // Another screen (the list, a problem, the editor): a coach that was put somewhere is back at its usual place.
        String kind = (pages ? (showingProblem ? "P" : "L") : listOnly ? "L" : "B") + (editing ? "E" : "") + (twoPane ? "2" : "");
        if (!kind.equals(bodyKind)) {
            bodyKind = kind;
            if (coachLayer != null) coachLayer.home();
        }
        // The list only hears about new data while on screen, so refresh it after moving it.
        main.post(() -> {
            if (destroyed) return;
            adapter.notifyDataSetChanged();
            int i = current == null ? -1 : shown.indexOf(current);
            if (i >= 0) list.setItemChecked(i, true);
        });
        body.removeAllViews();
        detach(listPane);
        detach(editPane);
        detach(boardPane);
        boolean wall = isMixed();
        boolean onlyBoard = phone && (showingProblem || editing);
        // A phone showing the problem gives the search and the action buttons' room to the board.
        boolean pick = picking != 0;
        // A tablet upright and an opened Fold do so too, unless the board can't use that room: two boards next
        // to each other are as wide as the screen, and what is left under and over them is there for the buttons.
        boolean open = tall && (showingProblem || editing || pick), beside = open && besideBoard();
        boolean hideTools = onlyBoard || (compact && editing && !wideShort) || (open && (beside || !roomForTools()))
                || (wideShort && !menuAsked && modeBox != null && modeBox.getChildCount() > 0);
        columns = !beside || pick ? 0 : editing ? 2 : 1;
        fillColumns();
        updateToolRow();        // not while editing
        if (searchRow != search) searchRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        actionRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        backButton.setVisibility((pages || !twoPane) && !editing ? View.VISIBLE : View.GONE);
        // Beside the board on a phone on its side; underneath otherwise (or in the columns: fillColumns).
        // ... and on a wide tablet on its side, where the board pane has width to spare but little height.
        boolean side = !wall && twoPane && (wideShort || screenW >= 800);
        sideCol.setVisibility(side && !editing ? View.VISIBLE : View.GONE);
        // While holds are being picked no problem is on the board: nothing to light, log or step through.
        navBar.setVisibility(!side && !editing && !pick && columns == 0 ? View.VISIBLE : View.GONE);
        for (View v : sideButtons) v.setVisibility(pick ? View.INVISIBLE : View.VISIBLE);
        legend.setVisibility(side && !editing ? View.GONE : View.VISIBLE);
        // The bar over the board already says what is going on (the duel's has only the names).
        infoText.setVisibility(pick && picking != 6 ? View.GONE : View.VISIBLE);
        if (tall && board != null) updateLegend();
        if (pages) {
            body.setOrientation(LinearLayout.VERTICAL);
            if (editing) {
                // The board gets all the room the (short) editor doesn't need.
                body.addView(boardPane, new LinearLayout.LayoutParams(-1, 0, 1f));
                body.addView(scroll(editPane), new LinearLayout.LayoutParams(-1, -2));
            } else if (showingProblem) {
                body.addView(boardPane, new LinearLayout.LayoutParams(-1, -1));
            } else {
                body.addView(listPane, new LinearLayout.LayoutParams(-1, -1));
            }
            return;
        }
        if (listOnly && !editing && !twoPane) {
            // A tablet upright, after "List": the list by itself until a problem is picked.
            body.setOrientation(LinearLayout.VERTICAL);
            body.addView(listPane, new LinearLayout.LayoutParams(-1, -1));
            return;
        }
        View other = editing ? scroll(editPane) : listPane;
        if (twoPane && modeBox != null) {
            // Timers, beta and the like sit above the list, and the board keeps its height.
            detach(modeBox);
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(modeBox, new LinearLayout.LayoutParams(-1, -2));
            col.addView(other, new LinearLayout.LayoutParams(-1, 0, 1f));
            other = col;
        }
        body.setOrientation(twoPane ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wideShort) {
            body.addView(other, new LinearLayout.LayoutParams(-1, -1));
            boardHolder.removeAllViews();
            boardHolder.addView(boardPane, new android.widget.FrameLayout.LayoutParams(-1, -1));
            ((LinearLayout.LayoutParams) boardHolder.getLayoutParams()).weight = wall ? 1.8f : 1.1f;
        } else if (twoPane) {
            body.addView(other, new LinearLayout.LayoutParams(0, -1, 1f));
            // The editor needs more width than the list to fit its buttons.
            body.addView(boardPane, new LinearLayout.LayoutParams(0, -1, !wall ? 1.1f : editing ? 1.6f : 2.2f));
        } else if (editing) {
            body.addView(boardPane, new LinearLayout.LayoutParams(-1, 0, 1f));
            body.addView(other, new LinearLayout.LayoutParams(-1, -2));
        } else {
            body.addView(boardPane, new LinearLayout.LayoutParams(-1, 0, wall ? 2.8f : 2.2f));
            body.addView(other, new LinearLayout.LayoutParams(-1, 0, 1f));
            fitModes();
        }
    }

    /** The list by itself: its own screen where there are pages, the whole screen for now on a tablet. */
    private void toList() {
        if (pages) showingProblem = false;
        else listOnly = true;
        arrangeBody();
    }

    // ---- upright on a wide screen: the board in the middle

    private static final int COL_MIN = 45, COL_BUTTON = 104;
    private LinearLayout colL, colR, editTop, editButtons;
    /** What the columns at the board's sides hold: 0 nothing (they are gone), 1 the open problem's buttons, 2 the editor's. */
    private int columns;
    private final List<View> colLeft = new ArrayList<>(), colRight = new ArrayList<>(), colTools = new ArrayList<>();

    /** The board between its two columns: they are as wide as what the board can't use, so it is in the middle and as large as the height allows. */
    private final class BoardRow extends LinearLayout {
        BoardRow() {
            super(MainActivity.this);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            boolean cols = colL.getVisibility() == VISIBLE;
            board.setBetween(cols);
            if (cols) {
                int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), min = dp(COL_MIN);
                int[] need = board.widthFor(h);
                // The panel itself in the middle: the row numbers at its left take their room from the left column.
                float half = (float) need[1] / need[0];
                int wide = Math.min(need[0], Math.min(w - 2 * min, (int) ((w / 2f - min) / half)));
                int left = Math.max(min, Math.min(w - wide - min, Math.round(w / 2f - wide * half)));
                size(colL, left);
                size(colR, w - wide - left);
            }
            super.onMeasure(ws, hs);
        }

        private void size(LinearLayout c, int width) {
            c.getLayoutParams().width = width;
            for (int i = 0; i < c.getChildCount(); i++) c.getChildAt(i).getLayoutParams().width = Math.min(width - dp(5), dp(COL_BUTTON));
        }
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setVisibility(View.GONE);
        return c;
    }

    /** Height a step from hold to hold gets (dp), with the buttons at the board's sides or above and under it. */
    private float stepFor(boolean beside) {
        float[] u = BoardView.units(setup);
        // The top row, the title and the colour key; the open problem's two rows of buttons.
        float w = screenW - (beside ? 110 : 0), h = screenH - 114 - (beside ? 0 : 96);
        return Math.min(w * 0.96f / u[0], h / u[1]);
    }

    private boolean besideBoard() {
        return stepFor(true) > stepFor(false);
    }

    /** Whether the search and the action buttons fit over the board without making it smaller. */
    private boolean roomForTools() {
        float[] u = BoardView.units(setup);
        return screenH - 210 - 96 >= screenW * 0.96f / u[0] * u[1];
    }

    /** A column button's text: the sign on the first line a size larger than the word under it. */
    private static CharSequence signed(String text) {
        SpannableStringBuilder s = new SpannableStringBuilder(text);
        s.setSpan(new RelativeSizeSpan(1.4f), 0, Math.max(0, text.indexOf('\n')), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Whether the columns have room for the larger type: not where the board takes nearly all the width (a Mini on an opened Fold). */
    private boolean wideColumns() {
        return (screenW - stepFor(true) * BoardView.units(setup)[0]) / 2 >= 76;
    }

    private Button colLight;

    private Button colButton(String text, View.OnClickListener l) {
        Button b = button("", l);
        b.setText(signed(text));
        columnLook(b, false);
        return b;
    }

    /** A button in a column at the board's side: its sign above its word. */
    private void columnLook(TextView b, boolean filled) {
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, wideColumns() ? 14 : 12);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(1), dp(5), dp(1), dp(5));
        b.setMinHeight(dp(50));
        b.setMinimumHeight(dp(50));
        b.setMaxLines(3);
        if (b instanceof Button) {
            b.setBackgroundTintList(null);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(14));
            g.setColor(filled ? ACCENT : Color.WHITE);
            if (!filled) g.setStroke(dp(1), Color.rgb(205, 205, 212));
            b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), g, g));
            b.setStateListAnimator(null);
            b.setTextColor(filled ? Color.WHITE : Color.rgb(30, 30, 35));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(COL_MIN - 6), -2);
        lp.setMargins(0, dp(3), 0, dp(3));
        b.setLayoutParams(lp);
    }

    /** The open problem's buttons for the columns: what can be done with it on the left, lighting it and stepping on the right. */
    private void problemColumns() {
        colLeft.clear();
        colRight.clear();
        colTools.clear();
        if (!tall) return;
        sideBack = colButton("\u2039\nList", v -> toList());
        sideBack.setContentDescription("Back to the list");
        colLeft.add(sideBack);
        if (tool("rest")) colTools.add(colButton("\u23F1\nRest", v -> askRest()));
        if (tool("beta")) colTools.add(colButton("\uD83D\uDD90\nBeta", v -> showBeta(current)));
        if (tool("video")) colTools.add(colButton("\u25B6\nVideo", v -> showVideos(current)));
        if (tool("queue")) colTools.add(colButton("+\nQueue", v -> queueAdd(current)));
        if (tool("lists")) colTools.add(colButton("+\nLists", v -> addToList(current)));
        if (tool("ai")) colTools.add(colButton(screenW >= 660 ? "\u2728\nLike this" : "\u2728\nLike", v -> likeThis(current)));
        colLeft.addAll(colTools);
        Button up = colButton("\u25B2\nPrev", v -> step(-1)), down = colButton("\u25BC\nNext", v -> step(1));
        up.setContentDescription("Previous problem");
        down.setContentDescription("Next problem");
        Button light = colButton("Light\nit", v -> light(current, true));
        light.setText("Light\nit");
        light.setContentDescription("Light it");
        columnLook(light, true);
        light.setTypeface(Typeface.DEFAULT_BOLD);
        colLight = light;
        light.setMinHeight(dp(104));
        light.setMinimumHeight(dp(104));
        Button sent = sentButton(false), fav = favButton(false);
        for (Button b : new Button[]{sent, fav}) {
            b.setTag("col");
            columnLook(b, false);
        }
        java.util.Collections.addAll(colRight, up, light, down, sent, fav);
    }

    /** Puts the open problem's or the editor's buttons at the board's sides, or the editor's back under the board. */
    private void fillColumns() {
        if (!tall || colL == null) return;
        colL.removeAllViews();
        colR.removeAllViews();
        colL.setVisibility(columns == 0 ? View.GONE : View.VISIBLE);
        colR.setVisibility(columns == 0 ? View.GONE : View.VISIBLE);
        placeEditor();
        if (columns != 1) return;
        for (View v : colLeft) colL.addView(v);
        for (View v : colRight) colR.addView(v);
        boolean large = wideColumns();
        for (LinearLayout c : new LinearLayout[]{colL, colR}) {
            for (int i = 0; i < c.getChildCount(); i++) {
                TextView b = (TextView) c.getChildAt(i);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, (large ? 14 : 12) + (b == colLight ? 3 : 0));
            }
        }
    }

    /** On a tall screen: the editor's switches and buttons, at the board's sides (one board) or in two rows under it. */
    private void placeEditor() {
        if (editTop == null) return;
        boolean cols = columns == 2;
        View[] switches = {jugsToggle, editBeta, redToggle};
        for (View v : switches) detach(v);
        for (Button b : editAll) detach(b);
        // Two boards on an opened Fold: the wall needs the height, so the switches share the buttons' row.
        packed = !cols && screenW >= 580 && !roomForTools();
        editTop.setVisibility(cols || packed ? View.GONE : View.VISIBLE);
        editButtons.setVisibility(cols ? View.GONE : View.VISIBLE);
        for (Button b : editAll) {
            CharSequence word = b.getText();
            if (cols) {
                columnLook(b, b == editAll.get(1));
                if (b == editAll.get(1)) b.setMinHeight(dp(72));
                if (b == optionsButton) b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
                (b == editAll.get(0) ? colL : colR).addView(b);
            } else {
                rowLook(b);
                editButtons.addView(b);
            }
            b.setText(word);
        }
        for (View v : switches) {
            TextView s = (TextView) v;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cols ? dp(COL_MIN - 6) : -2, -2);
            if (cols) lp.setMargins(0, dp(3), 0, dp(3));
            else if (packed) {
                lp = new LinearLayout.LayoutParams(0, -2, v == redToggle ? 1.15f : 1);
                lp.setMargins(dp(2), 0, dp(2), 0);
            } else lp.setMargins(dp(6), 0, 0, 0);
            s.setPadding(dp(cols || packed ? 2 : 10), dp(cols || packed ? 3 : 5), dp(cols || packed ? 2 : 10), dp(cols || packed ? 3 : 5));
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, packed || (cols && !wideColumns()) ? 12 : 13);
            s.setMinHeight(dp(cols ? 50 : 40));
            s.setMaxLines(cols ? 3 : packed ? 2 : 1);
            s.setLayoutParams(lp);
            (cols ? colL : packed ? editButtons : editTop).addView(s);
        }
    }

    private boolean packed;
    private final List<Button> editAll = new ArrayList<>();

    /** An editor's button in the row under the board, where the buttons share the width. */
    private void rowLook(Button x) {
        android.graphics.drawable.Drawable plain = new Button(this).getBackground();
        x.setBackground(plain);
        x.setMinHeight(dp(48));
        x.setMinimumHeight(dp(48));
        x.setPadding(dp(6), 0, dp(6), 0);
        x.setTextColor(Color.rgb(30, 30, 35));
        if (x == editAll.get(1)) primary(x);
        x.setLayoutParams(new LinearLayout.LayoutParams(0, -2, x == optionsButton ? 0.55f : 1));
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, x == optionsButton ? 17 : 13);
        x.setMaxLines(1);
        if (packed) x.setPadding(dp(1), 0, dp(1), 0);
    }

    private View scroll(View v) {
        detach(v);
        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        return sv;
    }

    private LinearLayout buildEditPane() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(12), dp(4), dp(12), dp(4));
        TextView help = new TextView(this);
        // Short, so the board can be bigger. The colour key under the board has the colours.
        help.setText("Tap a hold: start \u2192 hand \u2192 finish \u2192 off. Pinch to zoom.");
        help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        // Our own jugs, shown on the board and there to tap, or not: beside the help line.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(help, new LinearLayout.LayoutParams(0, -2, 1));
        jugsToggle = new TextView(this);
        jugsToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        jugsToggle.setGravity(Gravity.CENTER);
        jugsToggle.setPadding(dp(10), dp(5), dp(10), dp(5));
        jugsToggle.setOnClickListener(v -> setJugs(!Board.jugs));
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(-2, -2);
        jl.setMargins(dp(6), 0, 0, 0);
        top.addView(jugsToggle, jl);
        // How the hands go, also for a problem that is not saved yet (one the AI has just set):
        // the same Beta as on a saved problem, with Edit to write your own, which is then the one shown.
        editBeta = smallPill("\uD83D\uDD90 Beta", v -> showBeta(draft));
        editBeta.setContentDescription("Beta: which hand goes where");
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
        bl.setMargins(dp(6), 0, 0, 0);
        top.addView(editBeta, bl);
        editHelp = help;
        editTop = top;
        p.addView(top);
        showJugsToggle();
        // The mixed wall: what a red light means in this problem, on a line of its own (it is long).
        redToggle = new TextView(this);
        redToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        redToggle.setGravity(Gravity.CENTER);
        redToggle.setPadding(dp(10), dp(5), dp(10), dp(5));
        redToggle.setOnClickListener(v -> setRedFeet(!redFeet));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.setMargins(0, dp(3), 0, dp(1));
        rl.gravity = Gravity.END;
        p.addView(redToggle, rl);
        showRedToggle();
        editName = new EditText(this);
        editName.setHint("Problem name");
        editName.setSingleLine(true);
        editGrade = spinner(editGradeLabels(), 5);
        editAngle = spinner(new String[]{"40°", "25°"}, 0);
        // Asks the AI setter's model what grade the holds look like.
        guessButton = button("Guess", v -> guessGrade());
        guessButton.setContentDescription("Guess the grade");
        undoButton = button("\u21B6", v -> undo());
        undoButton.setContentDescription("Undo");
        LinearLayout r = row();
        if (!wideShort && !twoPane && (compact || !phone)) {
            // Room for the name and the grade on one row (not beside the board: that pane is narrow).
            r.addView(editName, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(guessButton);
            r.addView(editGrade);
        } else {
            p.addView(editName);
            r.addView(guessButton);
            r.addView(editGrade, new LinearLayout.LayoutParams(0, -2, 1));
        }
        r.addView(editAngle);
        r.addView(undoButton);
        p.addView(r);
        LinearLayout b = row();
        // The way out, always in the same place: back to the list of problems (it asks first
        // when there is something to save). No need to pick the wall again to get there.
        Button out = button("\u2039 List", v -> leaveDraft(this::toList));
        out.setContentDescription("Back to the list of problems");
        b.addView(out);
        Button save = button("Save", v -> saveDraft());
        primary(save);
        b.addView(save);
        b.addView(button("Light it", v -> light(draft, true)));
        anotherButton = button("Another", v -> buildAi(aiLast));
        b.addView(anotherButton);
        // The AI's settings without going back to where the problem was asked for.
        optionsButton = button("\u2699", v -> showAi());
        optionsButton.setContentDescription("AI options");
        b.addView(optionsButton);
        b.addView(button("Clear", v -> {
            if (draft == null || draft.holdCount() == 0) return;
            remember(false);
            draft.start.clear();
            draft.moves.clear();
            draft.end.clear();
            draft.feet.clear();
            draft.holdsChanged();
            draftDirty = editingOriginal != null;
            board.invalidate();
        }));
        // The buttons on one row, sharing the width.
        for (int i = 0; i < b.getChildCount(); i++) {
            Button x = (Button) b.getChildAt(i);
            x.setLayoutParams(new LinearLayout.LayoutParams(0, -2, x == optionsButton ? 0.55f : 1));
            x.setTextSize(TypedValue.COMPLEX_UNIT_SP, x == optionsButton ? 17 : 13);
            x.setMaxLines(1);
            x.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        editAll.clear();
        for (int i = 0; i < b.getChildCount(); i++) editAll.add((Button) b.getChildAt(i));
        editButtons = b;
        p.addView(b);
        return p;
    }

    private TextView jugsToggle, editHelp, redToggle, editBeta;
    /**
     * The mixed wall, while setting a problem: what a red light is for. False: both holds of that
     * light are used. True: a hold for the feet only, and then a light is for one hold.
     * A problem says which it is by itself: one with foot holds has red for the feet.
     */
    private boolean redFeet;

    private boolean hasPair(Problem p) {
        return p != null && isMixed() && (!p.sharedLeds('A', setup).isEmpty() || !p.sharedLeds('B', setup).isEmpty());
    }

    /** Whether a problem on this board can have holds for the feet only (holds above their lights). */
    private boolean feetCan() {
        return isMixed() || Board.isAbove(setup);
    }

    /** Whether two holds can share a light here (the wall with a set beside its lights). */
    private boolean pairsCan() {
        return isMixed() && Board.staggered();
    }

    private void showRedToggle() {
        if (redToggle == null) return;
        redToggle.setVisibility(feetCan() ? View.VISIBLE : View.GONE);
        SpannableStringBuilder t = new SpannableStringBuilder();
        append(t, "\u25CF", new ForegroundColorSpan(Board.FOOT_RED));
        // Where two holds can share a light, red is one or the other; elsewhere it is the feet or nothing.
        t.append(pairsCan() ? (redFeet ? " Red: feet only" : " Red: both holds")
                : (redFeet ? " Feet only: on" : " Feet only: off"));
        redToggle.setText(t);
        redToggle.setContentDescription(!pairsCan()
                ? (redFeet ? "Holds for the feet only are on: a fourth tap makes a hold red, for the feet. Tap to switch them off"
                        : "Holds for the feet only are off. Tap to be able to mark holds red, for the feet only")
                : redFeet ? "A red light is a hold for the feet only. Tap to make it mean both holds of a light"
                : "A red light means both holds of that light. Tap to make it a hold for the feet only");
        redToggle.setTextColor(Color.rgb(30, 30, 35));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(Color.WHITE);
        g.setStroke(dp(1), Color.rgb(205, 205, 212));
        redToggle.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), g, g));
    }

    private void setRedFeet(boolean on) {
        if (editing && draft != null) {
            if (on && hasPair(draft)) {
                toast("Two holds share a light in this problem (it shows red). Take one of them out first.");
                return;
            }
            if (!on && !draft.feet.isEmpty()) {
                toast("Take the red foot holds out first: tap each one until it is off.");
                return;
            }
        }
        redFeet = on;
        prefs.edit().putBoolean("redFeet", on).apply();
        if (editing && draft != null) {
            draft.feetMode = on;
            board.invalidate();
        }
        showRedToggle();
        showJugsToggle();
        updateLegend();
        if (board != null) board.invalidate();
        toast(!pairsCan() ? (on ? "Feet-only holds on: tap a hold past \"finish\" and it turns red with an F, for the feet only. "
                        + "The hands then light blue (light = start, dark = finish)."
                        : "Feet-only holds off.")
                : on ? "Red = a hold for the feet only, no hands. Tap a hold above its light past \"finish\" to make it one. A light is for one hold."
                : "Red = both holds of one light are used: tap the hold above a light and the one beside it.");
    }

    /** The share of a problem's hand holds that are in spots for a jug of our own. */
    private float jugShare(Problem p) {
        int n = 0, j = 0;
        for (List<String> l : java.util.Arrays.asList(p.start, p.moves, p.end)) {
            for (String t : l) {
                n++;
                if (Board.emptySpot(Board.setOf(t, setup), Board.holdOf(t))) j++;
            }
        }
        return n == 0 ? 0 : (float) j / n;
    }

    /** The spots on this wall where a jug of our own can be. */
    private int jugSpots() {
        int n = 0;
        for (String set : isMixed() ? Board.WALL_SETS : new String[]{setup}) n += Board.emptySpots(set);
        return n;
    }

    /** The editor's switch for our own jugs: there when the board has empty spots, and saying how it stands. */
    private void showJugsToggle() {
        if (jugsToggle == null) return;
        boolean any = jugSpots() > 0, on = Board.jugs;
        jugsToggle.setVisibility(any ? View.VISIBLE : View.GONE);
        // With the switch beside it the help line is one line on a phone too.
        if (editHelp != null) {
            // With "Red: feet only" on the mixed wall a fourth tap makes a hold above its light one for the feet.
            String taps = feetCan() && redFeet ? "Tap a hold: start \u2192 hand \u2192 finish \u2192 foot \u2192 off."
                    : "Tap a hold: start \u2192 hand \u2192 finish \u2192 off.";
            editHelp.setText(any && (phone || compact) || (feetCan() && redFeet) ? taps : taps + " Pinch to zoom.");
        }
        SpannableStringBuilder t = new SpannableStringBuilder();
        append(t, "\u25CF", new ForegroundColorSpan(on ? Board.JUG_COLOR : Color.rgb(170, 170, 176)));
        t.append(on ? " Jugs on" : " Jugs off");
        jugsToggle.setText(t);
        jugsToggle.setContentDescription(on ? "Our own jugs are on. Tap to turn them off" : "Our own jugs are off. Tap to turn them on");
        jugsToggle.setTextColor(on ? Color.WHITE : Color.rgb(30, 30, 35));
        jugsToggle.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        g.setColor(on ? Color.rgb(40, 40, 46) : Color.WHITE);
        if (!on) g.setStroke(dp(1), Color.rgb(205, 205, 212));
        jugsToggle.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), g, g));
    }

    /** Our own jugs on or off: on the board's picture, for tapping, and for the AI setter. */
    private void setJugs(boolean on) {
        if (endless != null) return;        // a running route has its own say
        Board.jugs = on;
        prefs.edit().putBoolean(jugsKey(), on).apply();
        showJugsToggle();
        updateLegend();
        if (board != null) board.invalidate();
        if (on && !prefs.getBoolean("saidJugs", false)) {
            prefs.edit().putBoolean("saidJugs", true).apply();
            toast("The dots are the spots with no MoonBoard hold, for a jug of your own. Tap them like any hold: "
                    + "a problem can be all jugs, or jugs and MoonBoard holds.");
        }
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(1), dp(4), dp(1));
        return r;
    }

    private Spinner spinner(String[] items, int selected) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        if (selected >= 0 && selected < items.length) s.setSelection(selected);
        return s;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setPadding(dp(6), dp(6), dp(2), 0);
        return t;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setOnClickListener(l);
        return b;
    }

    private static String[] gradeLabels() {
        String[] out = new String[Grades.FONT.length];
        for (int i = 0; i < out.length; i++) out[i] = Grades.FONT[i] + " (" + Grades.V[i] + ")";
        return out;
    }

    /** The editor's grades: the list, with the step under it (for a problem made mostly of jugs) first. */
    private static String[] editGradeLabels() {
        String[] g = gradeLabels(), out = new String[g.length + 1];
        out[0] = Grades.LOW + " (V0)";
        System.arraycopy(g, 0, out, 1, g.length);
        return out;
    }

    /** Where a grade is in the editor's list; 6B+ for something that isn't a grade. */
    private static int editGradeAt(String grade) {
        int st = Grades.step(grade);
        return st == Integer.MIN_VALUE ? 5 : st + 1;
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
    }

    // ----------------------------------------------------------------------- data

    private Runnable whenLoaded;    // to do once the board being loaded is there

    private void loadSetup(String s) {
        final int gen = ++loadGeneration;
        filterGeneration++;         // a filter still running on the last board mustn't show here
        whenLoaded = null;
        lastIndex = -1;
        loading = true;
        builtIn = new ArrayList<>();
        mine = new ArrayList<>();
        sends = new HashMap<>();
        favs = new HashMap<>();
        shown = new ArrayList<>();
        fList = "";
        holdFilter.clear();
        listsBlocked = false;
        try {
            myLists = Lists.load(this, s);
        } catch (Exception e) {
            // Nothing is saved over a file that couldn't be read.
            myLists = new HashMap<>();
            listsBlocked = true;
        }
        adapter.notifyDataSetChanged();
        emptyText.setText("");
        countText.setText("Loading " + (Board.MIXED.equals(s) ? "the mixed wall" : Board.setupName(s)) + "\u2026");
        worker.execute(() -> {
            List<Problem> b, m;
            String error = null;
            final long t0 = SystemClock.uptimeMillis();
            try {
                b = Board.MIXED.equals(s) ? new ArrayList<>() : ProblemStore.loadBuiltIn(this, s);
            } catch (Exception | OutOfMemoryError e) {
                b = new ArrayList<>();
                error = "Could not load the problems: " + e.getMessage();
            }
            // If our own files can't be read, nothing may be saved over them.
            boolean blocked = false;
            Map<Long, ProblemStore.Send> sn = new HashMap<>();
            Map<Long, Long> fv = new HashMap<>();
            try {
                m = ProblemStore.loadMine(this, s);
                sn = ProblemStore.loadSends(this, s);
                fv = ProblemStore.loadFavs(this, s);
            } catch (Exception | OutOfMemoryError e) {
                m = new ArrayList<>();
                blocked = true;
                error = "Could not load your problems and sends: " + e.getMessage();
            }
            final Map<Long, ProblemStore.Send> fs = sn;
            final Map<Long, Long> ff = fv;
            final boolean fBlocked = blocked;
            final List<Problem> fb = b, fm = m;
            final String err = error;
            android.util.Log.i("BoardLights", "loaded " + s + ": " + b.size() + " problems in "
                    + (SystemClock.uptimeMillis() - t0) + " ms");
            main.post(() -> {
                if (gen != loadGeneration || destroyed) return;
                builtIn = fb;
                mine = fm;
                sends = fs;
                favs = ff;
                loading = false;
                saveBlocked = fBlocked;
                        if (err != null) toast(err);
                refilterNow();
                showProblem(current);
                bringBackDraft();
                Runnable next = whenLoaded;
                whenLoaded = null;
                if (next != null) next.run();
                syncSoon(1500);
                checkForProblems(false);
            });
        });
    }

    /** After a list update: swap in the new built-in list, leaving our own data as it is. */
    private void reloadBuiltIn(final String s) {
        final int gen = loadGeneration;
        worker.execute(() -> {
            final List<Problem> b;
            try {
                b = ProblemStore.loadBuiltIn(this, s);
            } catch (Exception | OutOfMemoryError e) {
                return;     // the list we have stays
            }
            main.post(() -> {
                if (gen != loadGeneration || destroyed || loading) return;
                builtIn = b;
                refilterNow();
            });
        });
    }

    private final Runnable refilter = this::refilterNow;

    private boolean isSent(Problem p) {
        ProblemStore.Send s = sends.get(p.key());
        return s != null && !s.removed;
    }

    private boolean isFav(Problem p) {
        Long f = favs.get(p.key());
        return f != null && f > 0;
    }

    private void refilterNow() {
        main.removeCallbacks(refilter);
        final int gen = ++filterGeneration;
        final int show = fShow, angle = fAngle, sort = fSort;
        final int lo = Math.min(fFrom, fTo), hi = Math.max(fFrom, fTo);
        final boolean hideSent = fHideSent;
        final String q = query.trim().toLowerCase(Locale.ROOT);
        final boolean onlyMine = show == 3 || show == 6;
        // Favourites and sends always show, whatever the angle and hold set filters.
        final boolean marked = show == 4 || show == 5;
        // One of your lists: just its problems, in its own order, whatever the filters say.
        final Map<Long, Integer> listPlace = fList.isEmpty() ? null : new HashMap<Long, Integer>();
        if (listPlace != null) for (Lists.Entry e : Lists.of(myLists, fList)) listPlace.put(e.key, listPlace.size());
        final List<String> mustHave = new ArrayList<>(holdFilter);
        final String filters = setup + "|" + filterSummary() + "|" + q + "|" + show + angle + sort + hideSent + "|" + fList + mustHave;
        // The same without the search words: what "Filters" (and the sort, the list, the hold filter) asks for.
        final String asked = setup + "|" + filterSummary() + "|" + show + angle + sort + hideSent + "|" + fList + mustHave;
        final List<Problem> source = new ArrayList<>(mine.size() + (onlyMine ? 0 : builtIn.size()));
        for (Problem p : mine) if (!p.deleted) source.add(p);
        if (!onlyMine || listPlace != null) source.addAll(builtIn);
        final boolean allGrades = lo == 0 && hi == Grades.FONT.length - 1;
        final String climbSetup = setup;
        // The worker reads these while this thread may change them: give it copies.
        final java.util.Set<Long> sentKeys = new java.util.HashSet<>(), favKeys = new java.util.HashSet<>();
        for (Map.Entry<Long, ProblemStore.Send> e : sends.entrySet()) if (!e.getValue().removed) sentKeys.add(e.getKey());
        for (Map.Entry<Long, Long> e : favs.entrySet()) if (e.getValue() > 0) favKeys.add(e.getKey());
        final boolean needKeys = hideSent && !sentKeys.isEmpty() || show == 4 || show == 5;
        // A problem of ours is kept for both angles: the list shows the one for the wall's angle.
        // One that has no copy at this angle still shows, so nothing of ours is ever hidden.
        final java.util.Set<Problem> otherAngle = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Problem, Boolean>());
        {
            final int want = angle == 2 ? 25 : 40;
            java.util.Set<String> here = new java.util.HashSet<>();
            for (Problem p : mine) {
                if (p.deleted || (p.angle == 25 ? 25 : 40) != want) continue;
                here.add(p.id);
                here.add(twinId(p.id));
            }
            for (Problem p : mine) {
                if (!p.deleted && (p.angle == 25 ? 25 : 40) != want && (here.contains(twinId(p.id)) || here.contains(p.id))) otherAngle.add(p);
            }
        }
        updateFilterButton();
        worker.execute(() -> {
            List<Problem> out = new ArrayList<>();
            for (Problem p : source) {
                if (gen != filterGeneration) return;
                if (listPlace != null) {
                    // A list shows all its problems whatever the filters say; the search still narrows it.
                    if (listPlace.containsKey(p.key()) && (q.isEmpty() || p.name.toLowerCase(Locale.ROOT).contains(q)
                            || (p.setter != null && p.setter.toLowerCase(Locale.ROOT).contains(q)))) out.add(p);
                    continue;
                }
                if (!mustHave.isEmpty()) {
                    boolean all = true;
                    for (int i = 0; i < mustHave.size() && all; i++) all = p.uses(mustHave.get(i));
                    if (!all) continue;
                }
                if (show == 1 && !p.benchmark) continue;
                if (show == 2 && p.benchmark) continue;
                // Only problems our holds can do.
                if (!p.mine && !marked && !Board.canClimb(p, climbSetup)) continue;
                // Your own problems: the copy for this angle (see otherAngle above).
                if (p.mine && !marked && otherAngle.contains(p)) continue;
                if (!p.mine && !marked && angle == 1 && p.angle == 25) continue;
                if (!p.mine && !marked && angle == 2 && p.angle != 25) continue;
                if (!allGrades) {
                    int r = p.gradeRank();
                    if (r < 0 && Grades.LOW.equals(p.grade)) r = 0;     // the step under the list goes with its first grade
                    if (r < lo || r > hi) continue;
                }
                if (!q.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(q)
                        && (p.setter == null || !p.setter.toLowerCase(Locale.ROOT).contains(q))) continue;
                if (show == 6 && !AI_SETTER.equals(p.setter)) continue;
                if (needKeys) {
                    long k = p.key();
                    if (show == 4 && !favKeys.contains(k)) continue;
                    if (show == 5 && !sentKeys.contains(k)) continue;
                    if (hideSent && show != 5 && sentKeys.contains(k)) continue;
                }
                out.add(p);
            }
            Comparator<Problem> c;
            switch (sort) {
                case 1: c = (x, y) -> {
                    int k = Float.compare(y.stars, x.stars);
                    return k != 0 ? k : Integer.compare(y.repeats, x.repeats);
                }; break;
                case 2: c = (x, y) -> y.date.compareTo(x.date); break;
                case 3: c = (x, y) -> Integer.compare(x.gradeRank(), y.gradeRank()); break;
                case 4: c = (x, y) -> Integer.compare(y.gradeRank(), x.gradeRank()); break;
                case 5: c = (x, y) -> x.name.compareToIgnoreCase(y.name); break;
                default: c = (x, y) -> Integer.compare(y.repeats, x.repeats); break;
            }
            // My problems first, then the chosen order.
            Comparator<Problem> full = (x, y) -> x.mine == y.mine ? 0 : x.mine ? -1 : 1;
            try {
                if (listPlace != null) Collections.sort(out, (x, y) -> Integer.compare(listPlace.get(x.key()), listPlace.get(y.key())));
                else Collections.sort(out, full.thenComparing(c).thenComparing((x, y) -> Integer.compare(y.repeats, x.repeats)));
            } catch (IllegalArgumentException e) {
                // A problem changed while sorting; the next filter run puts it right.
            }
            main.post(() -> {
                if (gen != filterGeneration || destroyed) return;
                shown = out;
                adapter.notifyDataSetChanged();
                list.clearChoices();
                int idx = current == null ? -1 : shown.indexOf(current);
                if (idx < 0 && current != null) {
                    // A newer list has its own copy of the open problem.
                    for (int i = 0; i < shown.size() && idx < 0; i++) {
                        Problem x = shown.get(i);
                        if (x.mine == current.mine && x.name.equals(current.name) && x.key() == current.key()) idx = i;
                    }
                    if (idx >= 0) current = shown.get(idx);
                }
                if (idx >= 0) {
                    list.setItemChecked(idx, true);
                    lastIndex = idx;
                } else if (!filters.equals(shownFor)) {
                    lastIndex = -1;
                }
                shownFor = filters;
                // The filters were changed while a problem had the screen: back to the list, the
                // problem may not be in it any more. (Sideways the list is on the screen already.)
                boolean changed = askedFor != null && !asked.equals(askedFor) && askedFor.startsWith(climbSetup + "|");
                askedFor = asked;
                if (changed && !twoPane && !editing && play == null && picking == 0 && betaEdit == null && betaMoves == null
                        && circuit == null && (pages ? showingProblem : !listOnly && current != null)) toList();
                showCount();
                if (circuit != null && circuitStart) {
                    // The circuit's first problem.
                    circuitStart = false;
                    if (!shown.isEmpty()) {
                        select(shown.get(0));
                        list.setItemChecked(0, true);
                    }
                }
                showModes();
            });
        });
    }

    private boolean hasSends() {
        for (ProblemStore.Send s : sends.values()) if (!s.removed) return true;
        return false;
    }

    private boolean hasFavs() {
        for (long f : favs.values()) if (f > 0) return true;
        return false;
    }

    private void showCount() {
        if (loading) return;
        if (!fList.isEmpty()) {
            countText.setText("\u2630 " + fList + "  \u00B7  " + shown.size() + (shown.size() == 1 ? " problem" : " problems")
                    + "  \u00B7  tap for your lists");
            emptyText.setText("This list is empty.\nGo back to all problems, open one and tap \"+ List\".");
            return;
        }
        countText.setText(NumberFormat.getInstance().format(shown.size()) + " problems  \u00B7  "
                + (holdFilter.isEmpty() ? "" : "with " + holdFilter.size() + (holdFilter.size() == 1 ? " hold" : " holds") + " picked  \u00B7  ")
                + filterSummary()
                + (missingCount() == 0 ? "" : "  \u00B7  " + missingCount() + (missingCount() == 1 ? " hold" : " holds") + " missing"));
        String why;
        if (!query.trim().isEmpty()) why = "Nothing matches \"" + query.trim() + "\".";
        else if (fShow == 4) why = hasFavs() ? "None of your favourites match the filters.\nTap Filters to change them."
                : "No favourites yet.\nOpen a problem and tap \u2661 to keep it here.";
        else if (fShow == 5) why = hasSends() ? "None of your sends match the filters.\nTap Filters to change them."
                : "No sends logged yet.\nOpen a problem and tap \u2713 when you've climbed it.";
        else if (fShow == 6) why = "No AI climbs saved yet.\nTap \"AI problem\", and tap Save on one you like.";
        else if (isMixed() || fShow == 3) why = "No problems of your own here yet.\nTap \"+ New\" to set one, or \"AI problem\" to have one set for you.";
        else why = "No problems match the filters.\nTap Filters to change them.";
        emptyText.setText(why);
    }

    // ----------------------------------------------------------------- selection

    private void select(Problem p) {
        menuAsked = false;
        if (elim != null && p != elim.shown) elim = null;      // another problem: the eliminate game is over
        if (picking == 5 && routeDirty && !routeHolds.isEmpty()) {
            toast("Save your \u221E climb first, or \u2715");
            return;
        }
        if (picking == 3 && !addOnHolds.isEmpty()) {
            toast("Finish the " + (addOnSimon ? "game of Simon" : "add-on game") + " first: Save or \u2715");
            return;
        }
        if (picking == 6 && raceStage == 2) {
            toast("Stop the endurance duel first: \u2715");
            return;
        }
        if (play != null && p != play.up && !play.opened(p)) endPlay();    // another problem: that game is over
        hideKeyboard();
        stopMessage(!autoLight);    // the new problem takes the letter's place, or else the old one comes back
        if (p != current) closeBeta();
        if (picking != 0) {
            // Out of picking holds: the board shows the problem again (the holds picked still filter the list).
            if (picking == 4) stopEndless();
            if (picking == 6) stopRace();
            if (picking == 3 || picking >= 5) board.setBeta(null, null);
            picking = 0;
            board.setEditing(false, null);
            arrangeBody();
        }
        current = p;
        lastIndex = shown.indexOf(p);
        if ((pages && !showingProblem) || listOnly) {
            showingProblem = true;
            listOnly = false;
            arrangeBody();
        }
        showProblem(p);
        if (autoLight) light(p, false);
        showModes();
    }

    /** Colour key matching what the LEDs show for this board. */
    private void updateLegend() {
        boolean wall = isMixed();
        String[] roles = {"start", "hand", "finish"};
        SpannableStringBuilder lg = new SpannableStringBuilder();
        SpannableStringBuilder sl = new SpannableStringBuilder();
        // Two boards on a tablet on its side: the pane is wide and the height is the board's.
        boolean oneLine = tall || (wall && twoPane && !compact && screenW >= 800);
        // The key is the problem's: one with holds for the feet only is in the direction colours.
        final boolean feetNow = editing ? (redFeet && feetCan()) || (draft != null && !draft.feet.isEmpty())
                : current != null && !current.feet.isEmpty();
        if (Board.plainColors(wall, feetNow)) {
            for (int r = 0; r < 3; r++) {
                int col = Board.color(setup, r, false, true);
                append(lg, "\u25CF", new ForegroundColorSpan(col));
                lg.append(" ").append(roles[r]).append(r < 2 ? "   " : "");
                append(sl, "\u25CF", new ForegroundColorSpan(col), new RelativeSizeSpan(1.3f));
                sl.append(" ").append(roles[r]).append(r < 2 ? "\n" : "");
            }
        } else {
            // Blue = the hold above the LED; green = the hold beside it.
            String[] sets = wall ? wallLegendSets() : new String[]{setup};
            for (String set : sets) {
                boolean above = Board.isAbove(set);
                String what = above ? "Blue = above" : wall ? "Green = beside"
                        : "Green = " + (Board.shiftX(set) < 0 ? "left" : "right");
                if (picking == 4) {
                    // An endless climb lights every hold in one shade: no start, no finish.
                    int col = Board.color(set, 1, wall, false);
                    if (lg.length() > 0) lg.append("   ");
                    append(lg, "\u25CF", new ForegroundColorSpan(col));
                    lg.append(" ").append(what);
                    if (sl.length() > 0) sl.append("\n\n");
                    append(sl, "\u25CF", new ForegroundColorSpan(col), new RelativeSizeSpan(1.3f));
                    sl.append(above ? " Blue =\nhold above" : " Green =\nhold " + (wall ? "beside" : Board.shiftX(set) < 0 ? "left" : "right"));
                    continue;
                }
                if (lg.length() > 0) lg.append(oneLine ? "      " : "\n");
                lg.append(what).append(":  ");
                if (sl.length() > 0) sl.append("\n\n");
                append(sl, above ? "Blue = hold above" : "Green = hold " + (wall ? "beside" : Board.shiftX(set) < 0 ? "left" : "right"),
                        new StyleSpan(Typeface.BOLD));
                for (int r = 0; r < 3; r++) {
                    int col = Board.color(set, r, wall, false);
                    append(lg, "\u25CF", new ForegroundColorSpan(col));
                    lg.append(" ").append(roles[r]).append(r < 2 ? "  " : "");
                    sl.append("\n");
                    append(sl, "\u25CF", new ForegroundColorSpan(col), new RelativeSizeSpan(1.3f));
                    sl.append(" ").append(roles[r]);
                }
            }
            // (Not in an endless route: there the lights are the same for hands and feet.)
            if ((wall || Board.isAbove(setup)) && picking != 4) {
                // The mixed wall: red is both holds of one light, unless the problem has holds
                // for the feet (while setting one: unless "Red: feet only" is chosen).
                boolean both = pairsCan() && (editing ? !redFeet && (draft == null || draft.feet.isEmpty())
                        : current != null ? current.feet.isEmpty() : !redFeet);
                // Where no two holds share a light, red is only there with holds for the feet.
                if (both || feetNow || pairsCan()) {
                    lg.append(wall && !oneLine ? "\n" : "   ");
                    append(lg, "\u25CF", new ForegroundColorSpan(Board.FOOT_RED));
                    lg.append(both ? " Red = both holds of that light" : " Red F = feet only");
                    sl.append("\n\n");
                    append(sl, "\u25CF", new ForegroundColorSpan(Board.FOOT_RED), new RelativeSizeSpan(1.3f));
                    sl.append(both ? " Red = both\nholds of\nthat light" : " Red F =\nfeet only");
                }
            }
        }
        if (picking == 2) {
            // Marking missing holds: red here means "missing", not feet.
            legend.setText("Red ring = marked as missing");
            sideLegend.setText("Red ring =\nmarked as\nmissing");
            return;
        }
        if (picking == 4 && endless != null && endless.feetShown()) {
            lg.append(oneLine ? "   " : "\n").append("L R = your hands \u00B7 ft = feet \u00B7 no letter = left behind");
            sl.append("\n\nL R = your hands\nft = for the feet\nno letter =\nleft behind");
        }
        if (Board.jugs && jugSpots() > 0) {
            lg.append("   ");
            append(lg, "\u25CF", new ForegroundColorSpan(Board.JUG_COLOR));
            lg.append(Board.gym ? " my jugs" : " our jugs");
            sl.append("\n\n");
            append(sl, "\u25CF", new ForegroundColorSpan(Board.JUG_COLOR), new RelativeSizeSpan(1.3f));
            sl.append(Board.gym ? " Jugs of my own" : " Our own jugs");
        }
        // With its buttons at the board's sides the editor has no line of its own for this.
        if (columns == 2 && editing) {
            lg.append("      Tap: start \u2192 hand \u2192 finish \u2192 ").append(redFeet && feetCan() ? "foot \u2192 off" : "off");
        }
        legend.setText(lg);
        sideLegend.setText(sl);
    }

    private void showProblem(Problem p) {
        updateLegend();
        updateToolRow();
        if (editing || picking != 0) return;
        board.setProblem(p, setup);
        board.setContentDescription(p == null ? "The board" : "The board. Start " + holdNames(p.start)
                + ". Hands " + holdNames(p.moves) + ". Finish " + holdNames(p.end)
                + (p.feet.isEmpty() ? "" : ". Feet " + holdNames(p.feet)));
        boolean sent = p != null && isSent(p), fav = p != null && isFav(p);
        for (Button b : sentButtons) {
            b.setText("col".equals(b.getTag()) ? signed(sent ? "\u2713\nSent" : "\u2713\nLog")
                    : Boolean.TRUE.equals(b.getTag()) ? (sent ? "\u2713 Sent" : "\u2713 Log send") : "\u2713");
            b.setTextColor(sent ? GREEN : Color.rgb(90, 90, 95));
            b.setContentDescription(sent ? "Sent. Change it" : "Log a send");
            b.setTypeface(sent ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        for (Button b : favButtons) {
            b.setText("col".equals(b.getTag()) ? signed((fav ? "\u2665" : "\u2661") + "\nFav")
                    : (fav ? "\u2665" : "\u2661") + (Boolean.TRUE.equals(b.getTag()) ? " Favourite" : ""));
            b.setTextColor(fav ? Color.rgb(214, 40, 70) : Color.rgb(90, 90, 95));
            b.setContentDescription(fav ? "Remove from favourites" : "Add to favourites");
        }
        if (messageText != null) return;
        if (p == null) {
            infoText.setText(loading ? "" : "Pick a problem");
            return;
        }
        SpannableStringBuilder s = new SpannableStringBuilder();
        // Sideways the height is the board's: the name and the grade share a line.
        boolean tight = compact || twoPane || tall;
        append(s, p.name, new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(compact ? 1.2f : tall ? 1.3f : 1.4f));
        s.append(tight ? "   " : "\n");
        append(s, Grades.label(p.grade), new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(1.2f),
                new ForegroundColorSpan(Color.rgb(170, 60, 0)));
        if (p.stars > 0) {
            s.append("   ");
            append(s, p.starText(), new RelativeSizeSpan(1.2f), new ForegroundColorSpan(Color.rgb(230, 160, 0)));
            s.append(String.format(Locale.ROOT, " %.1f", p.stars));
        }
        if (p.benchmark) {
            s.append("   ");
            // With a long name only the letter, as in the list: the line stays one line.
            append(s, tall && p.name.length() > (screenW >= 660 ? 26 : 18) ? " B " : " BENCHMARK ", new StyleSpan(Typeface.BOLD),
                    new BackgroundColorSpan(Color.rgb(255, 205, 0)));
        }
        s.append("\n");
        if (p.angle > 0) s.append(String.valueOf(p.angle)).append("°");
        if (p.repeats > 0) s.append("  ·  ").append(NumberFormat.getInstance().format(p.repeats)).append(" repeats");
        if (p.setter != null && !p.setter.isEmpty()) s.append("  ·  set by ").append(p.setter);
        if (p.mine) s.append("  ·  mine (tap here to edit)");
        if (sent) {
            ProblemStore.Send sd = sends.get(p.key());
            s.append("  ·  ");
            append(s, "\u2713 sent " + sd.date + triesText(sd.tries), new ForegroundColorSpan(GREEN),
                    new StyleSpan(Typeface.BOLD));
        }
        infoText.setText(s);
    }

    private static String holdNames(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String h : l) b.append(b.length() == 0 ? "" : ", ").append(pretty(h));
        return b.toString();
    }

    private static String triesText(int tries) {
        return tries == 1 ? " (flash)" : tries == 2 ? " (2nd go)" : tries == 3 ? " (3rd go)" : tries > 3 ? " (4+ goes)" : "";
    }

    private static void append(SpannableStringBuilder s, String text, Object... spans) {
        int start = s.length();
        s.append(text);
        for (Object o : spans) s.setSpan(o, start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private boolean wallLit;        // the last problem lit was one on the mixed wall

    private void light(Problem p, boolean userAsked) {
        if (userAsked) lightAsked++;
        if (p == null) {
            if (userAsked) toast("Pick a problem first");
            return;
        }
        if (p.holdCount() == 0) {
            if (userAsked) toast("This problem has no holds");
            return;
        }
        if (touring) return;        // the tutorial lights nothing
        stopMessage(false);
        stopLightTest();
        tellLit(p);
        if (Board.gym) {
            if (!linkG.send(p.ledMessage('G', setup, ledFlags(true))) && userAsked) {
                toast(prefs.getString("dev_G", null) == null ? "Tap the dot at the top to choose the board's LED box"
                        : "Not connected to the board yet");
            }
            return;
        }
        if (isMixed()) {
            wallLit = true;
            // Each controller gets its own side's holds; a side with none is cleared.
            boolean a = linkA.send(p.ledMessage('A', setup, ""));
            boolean b = linkB.send(p.ledMessage('B', setup, ""));
            if (userAsked && (!a && p.usesSide('A', setup) || !b && p.usesSide('B', setup))) {
                toast("Not connected to " + (!a ? "Moonboard A" : "Moonboard B") + " yet");
            }
            return;
        }
        char side = Board.side(setup);
        if (wallLit) {
            // The last problem was on both boards: its other half goes off.
            wallLit = false;
            link(side == 'A' ? 'B' : 'A').send("l##");
        }
        if (!link(side).send(p.ledMessage(side, setup, "")) && userAsked) {
            toast("Not connected to Moonboard " + side + " yet");
        }
    }

    // --------------------------------------------------------- sends and favourites

    private void onSentClick(Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        if (!canChange()) return;
        final long key = p.key();
        final String board = setup;
        if (isSent(p)) {
            ProblemStore.Send s = sends.get(key);
            new Dlg(this)
                    .setTitle(p.name)
                    .setMessage("You logged this as sent on " + s.date + triesText(s.tries) + ".")
                    .setPositiveButton("Keep", null)
                    .setNegativeButton("Remove the send", (d, w) -> {
                        // Looked up again: a backup may have replaced it while this was open.
                        ProblemStore.Send now = sends.get(key);
                        if (!board.equals(setup) || now == null || !canChange()) return;
                        long was = now.modified;
                        now.removed = true;
                        now.modified = stamp(was);
                        if (!sendsChanged()) {
                            now.removed = false;
                            now.modified = was;
                            showProblem(current);
                        }
                    })
                    .show();
            return;
        }
        if (!testing && prefs.getBoolean("cheer", true)) Music.prepareCheer(cheerSound());
        new Dlg(this)
                .setTitle("Sent \"" + p.name + "\"! How many goes?")
                .setItems(new String[]{"Flash (first go)", "2nd go", "3rd go", "More than three", "Not saying"}, (d, w) -> {
                    ProblemStore.Send s = new ProblemStore.Send();
                    s.date = today();
                    s.tries = w == 4 ? 0 : w + 1;
                    s.name = p.name;
                    s.grade = p.grade;
                    if (!board.equals(setup) || !canChange()) return;
                    ProblemStore.Send before = sends.get(key);
                    s.modified = stamp(before == null ? 0 : before.modified);
                    sends.put(key, s);
                    if (sendsChanged()) {
                        toast("Logged. Nice one!");
                        cheer();
                    } else {
                        if (before == null) sends.remove(key);
                        else sends.put(key, before);
                        showProblem(current);
                    }
                })
                .show();
    }

    /** @return whether it could be saved */
    private boolean sendsChanged() {
        try {
            ProblemStore.saveSends(this, setup, sends);
        } catch (Exception e) {
            toast("Could not save the send: " + e.getMessage());
            return false;
        }
        markChanged(setup);
        showProblem(current);
        if (fHideSent || fShow == 5) refilterNow();
        else adapter.notifyDataSetChanged();
        syncSoon(4000);
        return true;
    }

    private void toggleFav(Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        if (!canChange()) return;
        Long before = favs.get(p.key());
        long now = stamp(before == null ? 0 : before);
        favs.put(p.key(), isFav(p) ? -now : now);
        try {
            ProblemStore.saveFavs(this, setup, favs);
        } catch (Exception e) {
            toast("Could not save the favourite: " + e.getMessage());
            if (before == null) favs.remove(p.key());
            else favs.put(p.key(), before);
            return;
        }
        markChanged(setup);
        showProblem(current);
        if (fShow == 4) refilterNow();
        else adapter.notifyDataSetChanged();
        syncSoon(4000);
    }

    /** What you've sent on this board: how many at each grade, and the latest. */
    private void showLogbook() {
        List<ProblemStore.Send> all = new ArrayList<>();
        for (ProblemStore.Send s : sends.values()) if (!s.removed) all.add(s);
        if (all.isEmpty()) {
            new Dlg(this).setTitle("My logbook")
                    .setMessage("Nothing logged on this board yet.\n\nOpen a problem and tap \u2713 when you've climbed it.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        Collections.sort(all, (x, y) -> y.date.compareTo(x.date));
        int[] byGrade = new int[Grades.FONT.length];
        int flashes = 0, hardest = -1, most = 1;
        for (ProblemStore.Send s : all) {
            int g = Grades.rank(s.grade);
            if (g >= 0) {
                byGrade[g]++;
                most = Math.max(most, byGrade[g]);
                hardest = Math.max(hardest, g);
            }
            if (s.tries == 1) flashes++;
        }
        SpannableStringBuilder t = new SpannableStringBuilder();
        append(t, all.size() + (all.size() == 1 ? " send" : " sends"), new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(1.3f));
        t.append("  ·  ").append(String.valueOf(flashes)).append(flashes == 1 ? " flash" : " flashes");
        if (hardest >= 0) t.append("  ·  hardest ").append(Grades.label(Grades.FONT[hardest]));
        t.append("\n\n");
        for (int g = 0; g < byGrade.length; g++) {
            if (byGrade[g] == 0) continue;
            StringBuilder bar = new StringBuilder();
            for (int i = 0, n = Math.max(1, byGrade[g] * 16 / most); i < n; i++) bar.append('\u2588');
            t.append(String.format(Locale.ROOT, "%-4s", Grades.FONT[g]));
            append(t, bar.toString(), new ForegroundColorSpan(ACCENT));
            t.append(" ").append(String.valueOf(byGrade[g])).append("\n");
        }
        t.append("\nLatest\n");
        for (int i = 0; i < Math.min(25, all.size()); i++) {
            ProblemStore.Send s = all.get(i);
            t.append(s.date).append("  ").append(s.name).append("  ").append(s.grade).append(triesText(s.tries)).append("\n");
        }
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(dp(20), dp(12), dp(20), dp(12));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new Dlg(this)
                .setTitle("My logbook \u00B7 " + (isMixed() ? "Mixed wall" : Board.setupName(setup)))
                .setView(sv)
                .setPositiveButton("OK", null)
                .setNeutralButton("Show my sends", (d, w) -> {
                    fShow = 5;
                    fFrom = 0;
                    fTo = Grades.FONT.length - 1;
                    search.setText("");
                    saveFilterPrefs();
                    refilterNow();
                })
                .show();
    }

    private void onLongPress(Problem p) {
        longPressed++;
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (p.mine) {
            items.add("Edit");
            acts.add(() -> leaveDraft(() -> {
                editingOriginal = p;
                startEditing(copyOf(p, true));
            }));
            items.add("Delete");
            acts.add(() -> confirmDelete(p));
        } else {
            items.add("Copy into a new problem of mine");
            acts.add(() -> leaveDraft(() -> startEditing(copyOf(p, false))));
            if (!Board.gym && !isMixed() && boardOn(Board.MIXED, false)) {
                items.add("Copy onto the mixed wall");
                acts.add(() -> copyToWall(p));
            }
        }
        items.add("Twins and mirrors\u2026");
        acts.add(() -> leaveDraft(() -> startVary(p)));
        items.add(isSent(p) ? "Sent \u2713 (change)" : "Log a send");
        acts.add(() -> onSentClick(p));
        items.add(isFav(p) ? "Remove from favourites" : "Add to favourites");
        acts.add(() -> toggleFav(p));
        new Dlg(this)
                .setTitle(p.name)
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    /** Save a copy of a problem as a mixed-wall problem, its holds tagged with this set. */
    private void copyToWall(Problem p) {
        final Problem c = copyOf(p, false);
        for (List<String> l : java.util.Arrays.asList(c.start, c.moves, c.end, c.feet)) {
            for (int i = 0; i < l.size(); i++) l.set(i, Board.canonicalToken(setup + ":" + l.get(i)));
        }
        c.holdsChanged();
        c.setter = prefs.getString("userName", "");
        c.date = today();
        c.id = UUID.randomUUID().toString();
        c.modified = System.currentTimeMillis();
        worker.execute(() -> {
            String say;
            boolean done = false;
            try {
                synchronized (ProblemStore.class) {
                    List<Problem> wall = ProblemStore.loadMine(this, Board.MIXED);
                    wall.add(0, c);
                    ProblemStore.saveMine(this, Board.MIXED, wall);
                }
                done = true;
                say = "Copied to the mixed wall as \"" + c.name + "\". Hold a finger on it there to edit.";
            } catch (Exception e) {
                say = "Could not copy: " + e.getMessage();
            }
            final String s = say;
            final boolean ok = done;
            main.post(() -> {
                if (destroyed) return;
                if (ok) {
                    markChanged(Board.MIXED);
                    syncSoon(4000);
                }
                toast(s);
            });
        });
    }

    /** Our problem with this id, or null. */
    private Problem mineById(String id) {
        for (Problem p : mine) if (p.id.equals(id)) return p;
        return null;
    }

    private void confirmDelete(Problem asked) {
        if (!canChange()) return;
        final String id = asked.id, board = setup;
        new Dlg(this)
                .setMessage("Delete \"" + asked.name + "\"? This can't be undone.")
                .setPositiveButton("Delete", (d, w) -> {
                    // Looked up again: a reload or a backup may have replaced it while this was open.
                    Problem p = mineById(id);
                    if (!board.equals(setup) || p == null || !canChange()) return;
                    // Kept, marked deleted, so the backup and the other devices drop it too.
                    long was = p.modified;
                    p.deleted = true;
                    p.modified = stamp(was);
                    if (!persistMine()) {
                        p.deleted = false;
                        p.modified = was;
                        return;
                    }
                    if (current != null && current.mine && current.id.equals(id)) {
                        current = null;
                        betaGone();
                        showProblem(null);
                    }
                    refilterNow();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static Problem copyOf(Problem p, boolean same) {
        Problem c = new Problem();
        c.name = same ? p.name : p.name + " (copy)";
        c.grade = p.grade;
        c.setter = same ? p.setter : "";
        c.angle = p.angle;
        c.date = p.date;
        c.mine = true;
        if (same) c.id = p.id;
        c.start.addAll(p.start);
        c.moves.addAll(p.moves);
        c.end.addAll(p.end);
        c.feet.addAll(p.feet);
        return c;
    }

    // ------------------------------------------------------------- making problems

    private void startEditing(Problem from) {
        stopMessage(true);
        endModes();
        listOnly = false;
        undo.clear();
        if (from == null) {
            editingOriginal = null;
            aiLast = null;
            from = new Problem();
            from.name = "";
            from.grade = "6B+";
            from.setter = "";
            from.angle = fAngle == 2 ? 25 : 40;
            from.mine = true;
        }
        draft = from;
        draftDirty = false;
        editing = true;
        baseName = from.name;
        baseGrade = editGradeAt(from.grade);
        baseAngle = from.angle == 25 ? 1 : 0;
        fillEditor();
        arrangeBody();
        if (play != null) showModes();      // its line is out of the way while the editor is open
        showEditTitle();
        board.setProblem(draft, setup);
        board.setEditing(true, this::cycleHold);
    }

    private void fillEditor() {
        editName.setText(draft.name);
        editGrade.setSelection(editGradeAt(draft.grade));
        editAngle.setSelection(draft.angle == 25 ? 1 : 0);
        anotherButton.setVisibility(aiLast != null && editingOriginal == null ? View.VISIBLE : View.GONE);
        optionsButton.setVisibility(anotherButton.getVisibility());
        guessButton.setVisibility(View.VISIBLE);
        // For every problem the AI sets, and for the others when the Beta tool is switched on.
        if (editBeta != null) editBeta.setVisibility(tool("beta") || (aiLast != null && editingOriginal == null) ? View.VISIBLE : View.GONE);
        undoButton.setEnabled(!undo.isEmpty());
        if (draft != null) {
            // A problem the AI has just set opens the way it was asked for (its "feet-only holds" box);
            // any other the way the pill was left.
            boolean want = aiLast != null && editingOriginal == null && aiLast.like == null
                    ? aiLast.feetRed : prefs.getBoolean("redFeet", false);
            redFeet = !draft.feet.isEmpty() || (feetCan() && !hasPair(draft) && want);
            draft.feetMode = redFeet;
        }
        showRedToggle();
        updateLegend();
        showJugsToggle();
    }

    // What the name, grade and angle were when editing began.
    private String baseName = "";
    private int baseGrade, baseAngle;

    /** Whether the editor has something that would be lost by leaving it. */
    private boolean unsavedWork() {
        if (!editing || draft == null) return false;
        if (draftDirty) return true;
        String name = editName.getText().toString().trim();
        boolean changed = !name.equals(baseName == null ? "" : baseName.trim())
                || editGrade.getSelectedItemPosition() != baseGrade || editAngle.getSelectedItemPosition() != baseAngle;
        return changed && (draft.holdCount() > 0 || !name.isEmpty());
    }

    /** One step back in the editor: the holds, or with "whole" the problem that was there before. */
    private static final class Step {
        Problem was, original;      // the problem then, and the saved one it is an edit of
        String note;
        boolean whole, dirty;
    }

    private final java.util.ArrayDeque<Step> undo = new java.util.ArrayDeque<>();

    private void remember(boolean whole) {
        Step st = new Step();
        st.was = copyOf(draft, true);
        st.original = editingOriginal;
        st.note = aiNote;
        st.whole = whole;
        st.dirty = draftDirty;
        undo.push(st);
        if (undo.size() > 200) undo.removeLast();
        undoButton.setEnabled(true);
    }

    private void undo() {
        if (draft == null || undo.isEmpty()) return;
        Step st = undo.pop();
        if (st.whole) {
            draft = st.was;
            editingOriginal = st.original;
            aiNote = st.note;
            baseName = draft.name;
            baseGrade = editGradeAt(draft.grade);
            baseAngle = draft.angle == 25 ? 1 : 0;
            fillEditor();
            showEditTitle();
        } else {
            draft.start.clear();
            draft.moves.clear();
            draft.end.clear();
            draft.feet.clear();
            draft.start.addAll(st.was.start);
            draft.moves.addAll(st.was.moves);
            draft.end.addAll(st.was.end);
            draft.feet.addAll(st.was.feet);
            draft.holdsChanged();
        }
        draftDirty = st.dirty;
        undoButton.setEnabled(!undo.isEmpty());
        board.setProblem(draft, setup);
    }

    /** What the setter's model makes of the holds in the editor. */
    private void guessGrade() {
        guessAsked++;
        if (draft == null) return;
        if (draft.start.isEmpty() || draft.end.isEmpty()) {
            toast("Put in the start and the finish first");
            return;
        }
        final boolean mix = isMixed();
        final String board = setup;
        final int angle = editAngle.getSelectedItemPosition() == 1 ? 25 : 40;
        final List<List<String>> parts = new ArrayList<>();
        for (List<String> l : java.util.Arrays.asList(draft.start, draft.moves, draft.end, draft.feet)) parts.add(new ArrayList<>(l));
        final Problem d = draft;
        // A problem the AI made is told on the scale it was made on (see Maker.aim).
        final boolean fromAi = aiLast != null && editingOriginal == null;
        final int feel = prefs.getInt("aiFeel", 0);
        final boolean aiFeet = aiLast != null && aiLast.feet;
        guessButton.setEnabled(false);
        ai.execute(() -> {
            float g = -1;
            String how = "";
            try {
                holdInfo();
                // Climbed by Moves: which hand takes which hold, how each is held, and what that adds up to.
                Maker.Made m = new Maker.Made();
                for (int k = 0; k < 4; k++) {
                    List<Maker.Spot> to = k == 0 ? m.start : k == 1 ? m.moves : k == 2 ? m.end : m.feet;
                    for (String t : parts.get(k)) {
                        Maker.Spot s = Maker.spot(mix ? Board.setOf(t, "") : board, Board.holdOf(t), mix, angle);
                        if (s != null) to.add(s);
                    }
                }
                if (!m.start.isEmpty() && !m.end.isEmpty()) {
                    Maker.measure(m, angle);
                    if (!m.beta.steps.isEmpty()) {
                        g = fromAi ? Math.max(0, Maker.felt(m.grade, feel, aiFeet, angle, mix ? "mix" : board))
                                : Math.max(0, Maker.guess(m, angle));
                        how = m.beta.describe();
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "guess", e);
            }
            final float guess = g;
            final String hands = how;
            main.post(() -> {
                if (destroyed) return;
                guessButton.setEnabled(true);
                if (draft != d) return;
                if (guess < 0) {
                    toast("Can't guess this one: it needs a start and a finish");
                    return;
                }
                int n = Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(guess)));
                editGrade.setSelection(n + 1);
                toast("Looks like " + Grades.label(Grades.FONT[n]) + ". Usually right within a grade or two.\nHands: " + hands);
            });
        });
    }

    /** Where this board's unsaved problem is kept. */
    private String draftKey() {
        return "draft_" + (Board.gym ? "gym_" : "home_") + setup;
    }

    /** Leaving the screen: keep a problem that isn't saved, in case Android closes the app. */
    private void keepDraft() {
        if (!editing || draft == null || loading || saveBlocked || leaveKept()) return;
        boolean fresh = aiLast != null && editingOriginal == null;
        if (!unsavedWork() && !fresh) {
            prefs.edit().remove(draftKey()).apply();
            return;
        }
        readEditor();
        try {
            prefs.edit().putString(draftKey(), new org.json.JSONObject()
                    .put("original", editingOriginal == null ? "" : editingOriginal.id)
                    .put("name", draft.name).put("grade", draft.grade).put("angle", draft.angle)
                    .put("line", draft.toTsv()).toString()).apply();
        } catch (org.json.JSONException e) {
            android.util.Log.w("BoardLights", "draft", e);
        }
    }

    /** This board has just been loaded: put the problem that wasn't saved back in the editor. */
    private void bringBackDraft() {
        String kept = prefs.getString(draftKey(), null);
        if (kept == null || editing || saveBlocked || leaveKept()) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject(kept);
            Problem p = Problem.fromTsv(o.optString("line"));
            if (p == null) {
                // No holds yet, only a name.
                p = new Problem();
                p.name = o.optString("name");
                p.grade = o.optString("grade", "6B+");
                p.setter = "";
                p.angle = o.optInt("angle", 40);
            }
            p.mine = true;
            String id = o.optString("original");
            editingOriginal = id.isEmpty() ? null : mineById(id);
            aiLast = null;
            startEditing(p);
            draftDirty = true;
            toast("Here is the problem you hadn't saved yet");
        } catch (org.json.JSONException e) {
            prefs.edit().remove(draftKey()).apply();
        }
    }

    /** Out of the editor, without saving. */
    private void dropDraft() {
        draftDirty = false;
        draft = null;
        editingOriginal = null;
        aiLast = null;
        editing = false;
        undo.clear();
        if (!leaveKept()) prefs.edit().remove(draftKey()).apply();
    }

    private void readEditor() {
        draft.name = editName.getText().toString().trim();
        draft.grade = Grades.name(editGrade.getSelectedItemPosition() - 1);
        draft.angle = editAngle.getSelectedItemPosition() == 1 ? 25 : 40;
    }

    private String aiNote = "";

    private void showEditTitle() {
        // The room is the board's, on every screen: one short line in small type, and a tap on it for the rest.
        SpannableStringBuilder s = new SpannableStringBuilder();
        String tap = tall && packed && columns == 0 ? "   \u00B7   tap a hold: start \u2192 hand \u2192 finish \u2192 off" : "";
        if (editingOriginal != null) s.append("Editing your problem").append(tap);
        else if (aiLast == null) s.append("New problem").append(tap);
        else {
            int cut = aiNote.indexOf('\n');
            s.append((cut < 0 ? aiNote : aiNote.substring(0, cut)).replaceAll(" \u00B7 reach \\d+ this time", ""));
            if (cut > 0) {
                s.append(" \u00B7 ");
                append(s, "moves \u203A", new StyleSpan(Typeface.BOLD), new ForegroundColorSpan(ACCENT));
            }
        }
        if (!compact) s.setSpan(new RelativeSizeSpan(0.93f), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        infoText.setText(s);
    }

    /** off -> start -> hand -> finish -> for the feet (where a hold can light red) -> off */
    private void cycleHold(String h) {
        if (draft == null) return;
        final String clash = ledClash(h);
        if (!draft.uses(h) && clash != null) {
            if (redFeet || !draft.feet.isEmpty()) {
                toast(pretty(h) + " and " + pretty(clash) + " share one light. With \"Red: feet only\" a light is for one hold: "
                        + "switch to \"Red: both holds\" to use the two together.");
                return;
            }
            if (!prefs.getBoolean("saidBoth", false)) {
                prefs.edit().putBoolean("saidBoth", true).apply();
                toast("Both holds of that light: it shows red.");
            }
        }
        remember(false);
        if (betaMoves != null) closeBeta();     // the holds change: the beta that was showing no longer fits
        board.setBeta(null, null);
        if (draft.start.remove(h)) {
            draft.moves.add(h);
        } else if (draft.moves.remove(h)) {
            draft.end.add(h);
        } else if (draft.end.remove(h)) {
            // On the mixed wall only with "Red: feet only", and not a hold whose light is shared.
            // Only with "feet only" switched on, and not a hold whose light is shared.
            if (Board.footOk(Board.setOf(h, setup), isMixed()) && redFeet && clash == null) {
                draft.feet.add(h);
                if (!prefs.getBoolean("saidFeet", false)) {
                    prefs.edit().putBoolean("saidFeet", true).apply();
                    toast("Red = a hold for the feet only. Tap again to take it out.");
                }
            }
        } else if (!draft.feet.remove(h)) {
            draft.start.add(h);
        }
        draftDirty = true;
        draft.holdsChanged();
        board.invalidate();
    }

    /** Another hold in the draft lighting the same LED, or null. */
    private String ledClash(String h) {
        if (!isMixed()) return null;
        String set = Board.setOf(h, setup);
        for (List<String> l : java.util.Arrays.asList(draft.start, draft.moves, draft.end, draft.feet)) {
            for (String o : l) {
                if (o.equals(h)) continue;
                String os = Board.setOf(o, setup);
                if (Board.side(os) == Board.side(set) && Board.holdOf(o).equals(Board.holdOf(h))) return o;
            }
        }
        return null;
    }

    private static String pretty(String token) {
        int i = token.indexOf(':');
        return i < 0 ? token : token.substring(i + 1) + " (" + token.substring(0, i) + ")";
    }

    /** @return whether it's saved (and the editor closed) */
    private boolean saveDraft() {
        if (draft == null || !canChange()) return false;
        String name = editName.getText().toString().trim();
        if (name.isEmpty()) {
            toast("Give it a name");
            return false;
        }
        if (draft.start.isEmpty() || draft.end.isEmpty()) {
            toast("It needs at least one start hold and one finish hold");
            return false;
        }
        readEditor();
        draft.mine = true;
        draft.deleted = false;
        draft.holdsChanged();
        if (draft.id.isEmpty()) draft.id = UUID.randomUUID().toString();
        // Found by id: a backup may have put a new copy in the list since editing began.
        Problem before = mineById(draft.id);
        draft.modified = stamp(before == null ? 0 : before.modified);
        if (draft.setter == null || draft.setter.isEmpty()) draft.setter = prefs.getString("userName", "");
        if (draft.date == null || draft.date.isEmpty() || editingOriginal == null) draft.date = today();
        int i = before == null ? -1 : mine.indexOf(before);
        if (i >= 0) mine.set(i, draft); else mine.add(0, draft);
        // The same climb for the other angle: same name and holds, the grade two steps away.
        Problem twinBefore = twinOf(draft);
        Problem twin = atOtherAngle(draft, twinBefore);
        int ti = twinBefore == null ? -1 : mine.indexOf(twinBefore);
        if (ti >= 0) mine.set(ti, twin); else mine.add(mine.indexOf(draft) + 1, twin);
        if (!persistMine()) {
            // It's still only here in the editor: leave that open.
            if (ti >= 0) mine.set(ti, twinBefore); else mine.remove(twin);
            if (i >= 0) mine.set(i, before); else mine.remove(draft);
            return false;
        }
        if (before != null && !before.deleted) carryMarks(before.key(), draft);
        if (twinBefore != null && !twinBefore.deleted) carryMarks(twinBefore.key(), twin);
        testSaved = draft;
        Problem saved = draft;
        stopEditing();
        current = saved;
        showProblem(saved);
        refilterNow();
        toast("Saved \"" + saved.name + "\" for " + saved.angle + "\u00B0 (" + saved.grade + ") and for " + twin.angle + "\u00B0 ("
                + twin.grade + "). Find it under Filters \u2192 Show \u2192 "
                + (AI_SETTER.equals(saved.setter) ? "My AI climbs." : "My problems."));
        return true;
    }

    // A problem of ours is kept for both angles: saving it for one makes (or brings up to date)
    // the same climb for the other, with the same name and the grade ANGLE_STEPS away, harder at
    // 40 degrees. The two know each other by their ids: the second one's id is made from the first's.

    private static String twinId(String id) {
        return UUID.nameUUIDFromBytes(("other angle of " + id).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    /** The same climb at the other angle, if we have it (it may be marked deleted). */
    private Problem twinOf(Problem p) {
        String t = twinId(p.id);
        for (Problem o : mine) if (o != p && !o.id.equals(p.id) && (o.id.equals(t) || twinId(o.id).equals(p.id))) return o;
        return null;
    }

    private Problem atOtherAngle(Problem p, Problem old) {
        Problem t = new Problem();
        t.name = p.name;
        t.setter = p.setter;
        t.date = p.date;
        t.mine = true;
        t.angle = p.angle == 25 ? 40 : 25;
        int g = Grades.step(p.grade);
        // Mostly our own jugs: it may go one step under the list at the other angle too.
        t.grade = g == Integer.MIN_VALUE ? p.grade
                : Grades.name(Math.max(jugShare(p) >= 0.5f ? -1 : 0, g + (t.angle == 40 ? Maker.ANGLE_STEPS : -Maker.ANGLE_STEPS)));
        t.start.addAll(p.start);
        t.moves.addAll(p.moves);
        t.end.addAll(p.end);
        t.feet.addAll(p.feet);
        t.holdsChanged();
        t.id = old != null ? old.id : twinId(p.id);
        t.modified = stamp(old == null ? 0 : old.modified);
        return t;
    }

    /** A problem of ours was changed: its send and its heart go along to the new version. */
    private void carryMarks(long old, Problem p) {
        long now = p.key();
        if (now == old) return;
        // Not if they belong to another copy, or to the problem in the list this one was copied from.
        for (Problem o : mine) if (!o.deleted && o.key() == old) return;
        for (Problem o : builtIn) if (o.key() == old) return;
        ProblemStore.Send s = sends.get(old), there = sends.get(now);
        if (s != null && !s.removed) {
            if (there == null || there.removed) {
                ProblemStore.Send c = new ProblemStore.Send();
                c.date = s.date;
                c.tries = s.tries;
                c.name = p.name;
                c.grade = p.grade;
                c.modified = stamp(there == null ? 0 : there.modified);
                sends.put(now, c);
            }
            s.removed = true;
            s.modified = stamp(s.modified);
            sendsChanged();
        }
        Long f = favs.get(old), g = favs.get(now);
        if (f != null && f > 0) {
            if (g == null || g < 0) favs.put(now, stamp(g == null ? 0 : g));
            favs.put(old, -stamp(f));
            try {
                ProblemStore.saveFavs(this, setup, favs);
                markChanged(setup);
            } catch (Exception e) {
                toast("Could not save the favourite: " + e.getMessage());
            }
        }
    }

    /** Runs it now; with a problem in the editor that isn't saved, only after asking. Leaves the editor. */
    private void leaveDraft(final Runnable then) {
        if (!editing) {
            then.run();
        } else if (!unsavedWork() && (aiLast == null || editingOriginal != null)) {
            stopEditing();
            then.run();
        } else {
            String name = editName.getText().toString().trim();
            new Dlg(this)
                    .setMessage(name.isEmpty() ? "Save the problem you're setting?" : "Save \"" + name + "\"?")
                    .setPositiveButton("Save", (d, w) -> {
                        if (!editing || saveDraft()) then.run();
                    })
                    .setNeutralButton("Don't save", (d, w) -> {
                        if (editing) stopEditing();
                        then.run();
                    })
                    .setNegativeButton("Keep editing", null)
                    .show();
        }
    }

    private void stopEditing() {
        hideKeyboard();
        closeBeta();
        dropDraft();
        board.setEditing(false, null);
        arrangeBody();
        showProblem(current);
        if (play != null) showModes();      // a game that went on through the editor has its line again
    }

    /** @return whether it could be saved */
    private boolean persistMine() {
        if (loading || saveBlocked) return false;
        try {
            ProblemStore.saveMine(this, setup, mine);
        } catch (Exception e) {
            toast("Could not save: " + e.getMessage());
            return false;
        }
        if (testing && testUnsave) return true;       // a test's problem never reaches the backup
        markChanged(setup);
        syncSoon(4000);
        return true;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && root != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ AI setter

    /** What was asked of the AI setter, so "Another" can ask again. */
    private static final class AiParams {
        String target;          // a board, or "mix2" (the mixed wall, across both boards)
        int grade, angle, length, reach;
        int feel;               // steps easier (-) or harder (+) than the usual, see Maker.aim
        float temperature;
        boolean feet;           // add foot holds where the hands have nothing to stand on
        boolean feetRed;        // ... as holds for the feet only: lit red, not for the hands (else like any other hold)
        boolean pair;           // no longer used: one light, one hold
        int focus;              // what to work on, see AI_FOCUS
        boolean jugs;           // our own jugs in the spots with no MoonBoard hold may be used
        Problem like;           // "more like this": the problem to make a variation of
        int likeStep;           // ... a step easier (-1), as hard (0) or a step harder (1)
    }

    private static final String AI_MIX = "mix2";
    private static final String[] AI_LENGTHS = {"Any number of holds", "Few holds (6 or fewer)", "Medium (7 to 9)", "Many holds (10 or more)"};
    private static final int[] AI_LENGTH_CODES = {3, 0, 1, 2};
    private static final String[] AI_STYLES = {"Classic", "Balanced", "Wild"};
    private static final float[] AI_TEMPERATURES = {0.8f, 1.0f, 1.25f};
    private AiParams aiLast;
    private int aiGeneration;
    private static final Map<String, SetterModel> setterModels = new HashMap<>();
    private static boolean holdInfoRead;
    private java.util.concurrent.Future<?> aiTask;

    /** On the AI thread: what is known of every hold (its arrow, its usual grade), read from the app the first time. */
    private void holdInfo() throws IOException {
        synchronized (setterModels) {
            if (holdInfoRead) return;
            try (InputStream in = getAssets().open("holds.tsv")) {
                HoldInfo.load(in);
            }
            try (InputStream in = getAssets().open("gradenet.txt")) {
                Moves.loadNet(in);
            } catch (IOException e) {
                android.util.Log.w("BoardLights", "grade net", e);     // the guess falls back on the line
            }
            try (InputStream in = getAssets().open("windownets.txt")) {
                WindowNet.load(in);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("BoardLights", "window nets", e);   // the guess falls back on the old net
            }
            holdInfoRead = true;
        }
    }

    /**
     * On the AI thread: the model for a board ("mix" = the mixed wall) at an angle, or the
     * board's model for the other angle if it has none for this one; null if it has none at all.
     */
    private SetterModel setterModel(String board, int angle) throws IOException {
        synchronized (setterModels) {
            for (int a : new int[]{angle, angle == 25 ? 40 : 25}) {
                String name = "setter_" + board + "_" + a + ".bin";
                SetterModel m = setterModels.get(name);
                if (m != null) return m;
                try (InputStream in = getAssets().open(name)) {
                    m = new SetterModel(in);
                    setterModels.put(name, m);
                    return m;
                } catch (java.io.FileNotFoundException e) {
                    // No benchmarks at this angle: the other one will do.
                }
            }
            return null;
        }
    }

    /** From one AI problem to the next there's no question: "undo" brings the last one back. */
    private void leaveForAi(Runnable then) {
        if (editing && aiLast != null && !unsavedWork()) then.run();
        else leaveDraft(then);
    }

    private void showAi() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        final List<String> tKeys = new ArrayList<>(), tLabels = new ArrayList<>();
        // Across the whole wall only on our wall: that setter learned its layout and knows no other.
        final List<String> all = new ArrayList<>();
        if (Board.isDefaultLayout()) all.add(AI_MIX);
        all.addAll(java.util.Arrays.asList(Board.HOME_SETUPS));
        // On the wall chosen on the start screen. Only a mixed wall that isn't ours leaves a choice: one of its boards.
        final boolean choose = isMixed() && !Board.isDefaultLayout();
        for (String t : all) {
            boolean mixT = t.startsWith("mix");
            boolean here = !Board.gym && (mixT ? isMixed() : t.equals(setup));
            if (!here && (!choose || !boardOn(mixT ? Board.MIXED : t, false))) continue;
            tKeys.add(t);
            tLabels.add(mixT ? "Mixed wall \u00B7 both boards" : homeLabel(t));
        }
        if (tKeys.isEmpty()) {
            tKeys.add(all.get(0));
            tLabels.add(all.get(0).startsWith("mix") ? "Mixed wall \u00B7 both boards" : homeLabel(all.get(0)));
        }
        final Spinner target = spinner(tLabels.toArray(new String[0]), 0);
        if (!Board.gym) {
            int at = isMixed() ? tKeys.indexOf(AI_MIX) : tKeys.indexOf(setup);
            target.setSelection(Math.max(0, at));
            if (choose) {
                p.addView(label("Build it on (one board at a time on this wall)"));
                p.addView(target);
            }
        }
        if (!choose) p.addView(label("On " + (isMixed() ? "the mixed wall" : Board.gym ? Board.setupName(setup) : homeLabel(setup)) + ", your wall"));
        // The setter learned from benchmarks of 5+ to 7A.
        // With jugs of our own on the wall there is one step under the list: a problem made mostly of them.
        final int lowOff = jugSpots() > 0 ? 1 : 0;
        final String[] gradeNames = new String[Maker.MAX_GRADE + 1 + lowOff];
        if (lowOff == 1) gradeNames[0] = Grades.LOW + " (V0), mostly jugs";
        System.arraycopy(gradeLabels(), 0, gradeNames, lowOff, Maker.MAX_GRADE + 1);
        final Spinner grade = spinner(gradeNames, clamp(prefs.getInt("aiGrade", 4) + lowOff, gradeNames.length));
        final android.widget.CheckBox jugs = new android.widget.CheckBox(this);
        final android.widget.CheckBox feet = new android.widget.CheckBox(this), feetRed = new android.widget.CheckBox(this);
        final TextView feetRedNote = new TextView(this);
        final boolean[] ownJugs = {prefs.getBoolean(jugsKey(), false)};
        final Spinner angle = spinner(new String[]{"40°", "25°"}, prefs.getInt("aiAngle", fAngle == 2 ? 1 : 0) == 1 ? 1 : 0);
        LinearLayout r = row();
        r.addView(label("Grade"));
        r.addView(grade, new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(angle);
        p.addView(r);
        final Spinner length = spinner(AI_LENGTHS, clamp(prefs.getInt("aiLength", 0), 4));
        final Spinner style = spinner(AI_STYLES, clamp(prefs.getInt("aiStyle", 1), 3));
        LinearLayout r2 = row();
        r2.addView(length, new LinearLayout.LayoutParams(0, -2, 1));
        r2.addView(style);
        p.addView(r2);
        final TextView reachText = new TextView(this);
        reachText.setPadding(dp(6), dp(10), dp(6), 0);
        final SeekBar reach = new SeekBar(this);
        reach.setMax(10);
        reach.setProgress(Math.max(1, Math.min(11, prefs.getInt("aiReach", 6))) - 1);
        final TextView feelText = new TextView(this);
        feelText.setPadding(dp(6), dp(10), dp(6), 0);
        final SeekBar feel = new SeekBar(this);
        feel.setMax(2 * Maker.MAX_FEEL);
        feel.setProgress(Math.max(-Maker.MAX_FEEL, Math.min(Maker.MAX_FEEL, prefs.getInt("aiFeel", 0))) + Maker.MAX_FEEL);
        final Runnable say = () -> {
            int level = reach.getProgress() + 1, g = grade.getSelectedItemPosition() - lowOff;
            int f = feel.getProgress() - Maker.MAX_FEEL;
            // The step under the list is made of our jugs, whatever the box said.
            if (g < 0) {
                jugs.setEnabled(false);
                jugs.setChecked(true);
            } else if (!jugs.isEnabled()) {
                jugs.setChecked(ownJugs[0]);
                jugs.setEnabled(true);
            }
            feelText.setText("How hard for the grade: " + (f == 0 ? "usual" : Math.abs(f) + (f < 0 ? " easier" : " harder"))
                    + ". Slide left if the problems feel too hard for their grade, right if too easy.");
            int deg = angle.getSelectedItemPosition() == 1 ? 25 : 40;
            final String where = Board.gym ? setup : tKeys.get(clamp(target.getSelectedItemPosition(), tKeys.size()));
            // A hold for the feet only has to light red, and only a hold above its light can.
            final boolean mixW = where.startsWith("mix"), redCan = mixW || Board.isAbove(where);
            if (!redCan && feetRed.isChecked()) feetRed.setChecked(false);
            feetRed.setEnabled(redCan);
            feetRedNote.setText(!redCan ? "Not on this board: its holds sit beside their lights, and such a hold can't be shown as feet only."
                    : "A foot hold then lights red and shows an F: no hands on it. So it can go wherever the feet need one, "
                    + "also where a hand could have used it." + (mixW && Board.staggered()
                    ? " Red means feet only for that problem, so none of them uses both holds of one light." : ""));
            float aim = Maker.aim(g, f, false, deg, where);
            float cm = Maker.targetCm(Maker.moveAim(g, f), level);
            String how = level == 6 ? "the usual for " + Grades.name(g) + " (now and then a little shorter or longer, to mix it up)"
                    : level < 6 ? "shorter than usual for " + Grades.name(g) : "longer than usual for " + Grades.name(g);
            int low = Maker.easiest(where, deg);
            String floor = aim >= low ? "" : "\nAt " + deg + "\u00B0 the easiest benchmarks here are " + Grades.FONT[low]
                    + ": it takes the best holds and short moves, but it may still feel harder than " + Grades.name(g)
                    + (deg == 40 ? ". 25\u00B0 goes easier." : ".");
            reachText.setText(String.format(Locale.ROOT, "Reach %d of 11: biggest move about %.0f cm (%.1f holds apart), %s%s",
                    level, cm, cm / Maker.HOLE_CM, how, floor));
        };
        for (SeekBar bar : new SeekBar[]{reach, feel}) {
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar s, int v, boolean user) { say.run(); }
                public void onStartTrackingTouch(SeekBar s) {}
                public void onStopTrackingTouch(SeekBar s) {}
            });
        }
        for (Spinner sp : new Spinner[]{grade, angle, target}) {
            sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) { say.run(); }
                public void onNothingSelected(android.widget.AdapterView<?> a) {}
            });
        }
        say.run();
        p.addView(reachText);
        p.addView(reach);
        p.addView(feelText);
        p.addView(feel);
        TextView note = new TextView(this);
        note.setText("1 = short moves, 6 = usual, 11 = long moves. The setter learned from benchmark problems "
                + "(5+ to 7A) at this angle. It only uses holds on your wall, never asks for a move longer than the "
                + "reach allows, and works out how each hold is held (down, side pull, gaston, undercling) to keep "
                + "the problem at, or a little under, the grade.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(dp(6), dp(4), dp(6), 0);
        p.addView(note);
        final Spinner focus = spinner(AI_FOCUS, clamp(prefs.getInt("aiFocus", 0), AI_FOCUS.length));
        LinearLayout r3 = row();
        r3.addView(label("Work on"));
        r3.addView(focus, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(r3);
        jugs.setText(Board.gym ? "Mix in jugs of my own (the empty spots)" : "Mix in our own jugs (the empty spots)");
        if (jugs.isEnabled()) jugs.setChecked(ownJugs[0]);
        jugs.setOnCheckedChangeListener((b, on) -> {
            if (b.isEnabled()) ownJugs[0] = on;       // not when it is ticked for the step under the list
        });
        p.addView(jugs);
        TextView jugNote = new TextView(this);
        jugNote.setText("For a wall with a jug of your own wherever the MoonBoard has no hold (the dots on the board; "
                + "\"Jugs on\" in + New shows them too). A jug counts as one of the board's best holds, good from any "
                + "side but not as an undercling. Asked for under 6A+ at 40\u00B0 or under 5+ at 25\u00B0, the problem is "
                + "built mostly from jugs and can come out one step easier: the AI names the grade by how many it used.");
        jugNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        jugNote.setPadding(dp(6), 0, dp(6), dp(4));
        p.addView(jugNote);
        // Two things, two boxes. The first adds holds to stand on, lit like any other hold. The
        // second makes those holds "feet only": red, with an F, no hands. (Until 4.13 one box did both.)
        feet.setText("Add foot holds where the hands have no feet below");
        // Off unless asked for: the problems come out easier with them. ("aiFeet" was the old one, on by default.)
        feet.setChecked(prefs.getBoolean("aiFeet2", false));
        p.addView(feet);
        TextView feetNote = new TextView(this);
        feetNote.setText("Up to three, on top of the number of holds above. They light like any other hold, so one is "
                + "only added where using it as a hand hold wouldn't open an easier way."
                + (Board.staggered() && tKeys.contains(AI_MIX) ? " On the mixed wall about one problem in four still uses both holds of one light, and that light shows red." : ""));
        feetNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        feetNote.setPadding(dp(6), 0, dp(6), dp(4));
        p.addView(feetNote);
        feetRed.setText("Make them feet-only holds (red)");
        feetRed.setChecked(feet.isChecked() && feetRed.isEnabled() && prefs.getBoolean("aiFeetRed", false));
        // Feet-only holds are foot holds: ticking the second ticks the first, clearing the first clears the second.
        feetRed.setOnCheckedChangeListener((b, on) -> {
            if (on && !feet.isChecked()) feet.setChecked(true);
        });
        feet.setOnCheckedChangeListener((b, on) -> {
            if (!on && feetRed.isChecked()) feetRed.setChecked(false);
        });
        p.addView(feetRed);
        feetRedNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        feetRedNote.setPadding(dp(6), 0, dp(6), 0);
        p.addView(feetRedNote);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("\u2728 AI problem")
                .setView(sv)
                .setPositiveButton("Set a problem", (d, w) -> {
                    AiParams a = new AiParams();
                    a.target = Board.gym ? setup : tKeys.get(clamp(target.getSelectedItemPosition(), tKeys.size()));
                    a.grade = grade.getSelectedItemPosition() - lowOff;
                    a.angle = angle.getSelectedItemPosition() == 1 ? 25 : 40;
                    a.length = AI_LENGTH_CODES[length.getSelectedItemPosition()];
                    a.temperature = AI_TEMPERATURES[style.getSelectedItemPosition()];
                    a.reach = reach.getProgress() + 1;
                    a.feel = feel.getProgress() - Maker.MAX_FEEL;
                    a.feetRed = feetRed.isEnabled() && feetRed.isChecked();
                    a.feet = feet.isChecked() || a.feetRed;
                    a.focus = focus.getSelectedItemPosition();
                    a.jugs = jugs.isChecked();
                    Board.jugs = a.jugs;
                    board.invalidate();
                    // The box as it was left; the step under the list ticks it for this problem only.
                    prefs.edit().putBoolean("aiFeet2", a.feet).putBoolean("aiFeetRed", a.feetRed).putBoolean(jugsKey(), a.grade < 0 ? ownJugs[0] || a.jugs : a.jugs)
                            .putInt("aiFocus", a.focus).apply();
                    SharedPreferences.Editor e = prefs.edit().putInt("aiGrade", a.grade)
                            .putInt("aiAngle", angle.getSelectedItemPosition())
                            .putInt("aiLength", length.getSelectedItemPosition())
                            .putInt("aiStyle", style.getSelectedItemPosition()).putInt("aiReach", a.reach)
                            .putInt("aiFeel", a.feel);
                    e.apply();
                    leaveForAi(() -> buildAi(a));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------- the endless route
    // A route that goes on: two holds to get on, then one more hand hold every few seconds, four
    // lit at a time. Up the wall, across the top to the far side, down on the best holds, and up
    // again another way (Endless). It runs as one of the "picking" modes (4): the board on screen
    // shows the holds that are lit, and the wall gets them as a frame for now.

    private static final int[] END_MINUTES = {5, 10, 15, 20, 30, 0};
    private static final int END_GET_ON = 20000;
    private Endless endless, endlessNext;
    private boolean endJugsNext;
    private long[] endSetNext;          // pace, time limit, grade and angle of the route about to start
    private List<Endless.Lit> endLit = new ArrayList<>();       // the holds lit now, and what each is for
    private int endStage;               // 0 getting on, 1 flashing, 2 climbing, 3 paused, 4 over
    private int endWas;                 // paused: the stage to go back to
    private int endFlash, endPace = 5, endGrade, endAngle, endSaid = -1;
    private int endCount;               // holds lit since the start
    private boolean endJugs;            // our own jugs are part of this route
    private long endAt, endLeft;        // when the next thing happens; paused: how long it was away
    private long endLimit, endClimbed, endClimbFrom;
    private TextView endLabel;
    private final Runnable endTick = this::endTick;
    private android.media.ToneGenerator endTone;

    private void showEndless() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        TextView what = new TextView(this);
        what.setText("Two holds light up to get on. After 20 seconds they flash and the next two light; from then on a new "
                + "hold lights every few seconds and an old one goes out. It goes up the wall (straight up, on a diagonal, or "
                + "some of each), across the top row four columns a move until one hand is at the far side, down on the "
                + "biggest holds with small moves until your hands are on rows 4 to 6, and up again another way.\n"
                + "On " + (isMixed() ? "the mixed wall" : Board.setupName(setup)) + ", your wall.");
        what.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        what.setPadding(dp(6), dp(4), dp(6), dp(6));
        p.addView(what);
        final Spinner angle = spinner(new String[]{"40\u00B0", "25\u00B0"}, prefs.getInt("aiAngle", fAngle == 2 ? 1 : 0) == 1 ? 1 : 0);
        // One list of grades for each angle: three steps under the usual setter's easiest, up to 6C.
        final Spinner[] grade = new Spinner[2];
        for (int k = 0; k < 2; k++) {
            int ang = k == 1 ? 25 : 40, low = Endless.lowest(ang);
            String[] names = new String[Endless.MAX_GRADE - low + 1];
            for (int g = low; g <= Endless.MAX_GRADE; g++) names[g - low] = Endless.label(g, ang) + (g == low ? " (our own jugs)" : "");
            grade[k] = spinner(names, clamp(prefs.getInt("endGrade" + ang, Endless.base(ang)) - low, names.length));
        }
        LinearLayout r = row();
        r.addView(label("Grade"));
        r.addView(grade[0], new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(grade[1], new LinearLayout.LayoutParams(0, -2, 1));
        r.addView(angle);
        p.addView(r);
        final TextView paceText = new TextView(this), reachText = new TextView(this), feelText = new TextView(this);
        final TextView jugNote = new TextView(this);
        jugNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        jugNote.setPadding(dp(6), 0, dp(6), dp(8));
        final SeekBar pace = new SeekBar(this), reach = new SeekBar(this), feel = new SeekBar(this);
        pace.setMax(17);
        pace.setProgress(Math.max(3, Math.min(20, prefs.getInt("endPace", 5))) - 3);
        reach.setMax(10);
        reach.setProgress(Math.max(1, Math.min(11, prefs.getInt("aiReach", 6))) - 1);
        feel.setMax(2 * Maker.MAX_FEEL);
        feel.setProgress(Math.max(-Maker.MAX_FEEL, Math.min(Maker.MAX_FEEL, prefs.getInt("aiFeel", 0))) + Maker.MAX_FEEL);
        final android.widget.CheckBox jugs = new android.widget.CheckBox(this);
        jugs.setText(Board.gym ? "Use jugs of my own in the empty spots" : "Use our own jugs in the empty spots");
        final boolean[] ownJugs = {prefs.getBoolean(jugsKey(), false)};
        jugs.setChecked(ownJugs[0]);
        jugs.setOnCheckedChangeListener((b, on) -> {
            if (b.isEnabled()) ownJugs[0] = on;       // not when it is ticked for the lowest step
        });
        int empty = 0;
        for (String set : isMixed() ? Board.HOME_SETUPS : new String[]{setup}) {
            for (int c = 0; c < Board.COLS; c++) {
                for (int rw = 1, rows = Board.rows(set); rw <= rows; rw++) if (Board.emptySpot(set, Board.name(c, rw))) empty++;
            }
        }
        final int emptySpots = empty;
        final Runnable say = () -> {
            int k = angle.getSelectedItemPosition() == 1 ? 1 : 0, ang = k == 1 ? 25 : 40;
            grade[k].setVisibility(View.VISIBLE);
            grade[1 - k].setVisibility(View.GONE);
            int g = Endless.lowest(ang) + grade[k].getSelectedItemPosition(), f = feel.getProgress() - Maker.MAX_FEEL;
            paceText.setText("A new hold every " + (pace.getProgress() + 3) + " seconds");
            float cm = 0.85f * Maker.targetCm(Maker.moveAim(Math.max(g, Endless.lowest(ang) + 1), f), reach.getProgress() + 1);
            reachText.setText(String.format(Locale.ROOT, "Reach %d of 11: the hands about %.0f cm apart on the way up",
                    reach.getProgress() + 1, cm));
            feelText.setText("How hard for the grade: " + (f == 0 ? "usual" : Math.abs(f) + (f < 0 ? " easier" : " harder")));
            // The lowest step is our own jugs and nothing else; above it the box is yours again.
            boolean lowest = g == Endless.lowest(ang);
            if (lowest) {
                jugs.setEnabled(false);
                jugs.setChecked(true);
            } else {
                jugs.setChecked(ownJugs[0]);
                jugs.setEnabled(true);
            }
            jugNote.setText(emptySpots == 0
                    ? "This board has no empty spots: every hold set is marked as on the wall (Home, Set up)."
                            + (lowest ? " Jugs only then takes the best MoonBoard holds instead." : "")
                    : emptySpots + " empty spots on this board" + (lowest && emptySpots < 30
                            ? ". With so few, the jugs can be far apart; where none is in reach it takes a good MoonBoard hold." : "."));
        };
        for (SeekBar bar : new SeekBar[]{pace, reach, feel}) {
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar sb, int v, boolean user) { say.run(); }
                public void onStartTrackingTouch(SeekBar sb) {}
                public void onStopTrackingTouch(SeekBar sb) {}
            });
        }
        for (Spinner sp : new Spinner[]{grade[0], grade[1], angle}) {
            sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) { say.run(); }
                public void onNothingSelected(android.widget.AdapterView<?> a) {}
            });
        }
        for (TextView t : new TextView[]{paceText, reachText, feelText}) t.setPadding(dp(6), dp(10), dp(6), 0);
        p.addView(paceText);
        p.addView(pace);
        final String[] times = new String[END_MINUTES.length];
        for (int i = 0; i < times.length; i++) times[i] = END_MINUTES[i] == 0 ? "No time limit" : END_MINUTES[i] + " minutes";
        final Spinner time = spinner(times, clamp(prefs.getInt("endTime", 1), times.length));
        LinearLayout r2 = row();
        r2.addView(label("For"));
        r2.addView(time, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(r2);
        p.addView(reachText);
        p.addView(reach);
        p.addView(feelText);
        p.addView(feel);
        final Spinner feetPick = spinner(new String[]{"Hands and feet: the last 6 holds lit", "Any feet: the last 6 hand holds lit"},
                prefs.getBoolean("endFeet", true) ? 0 : 1);
        LinearLayout r3 = row();
        r3.addView(label("Feet"));
        r3.addView(feetPick, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(r3);
        TextView feetNote = new TextView(this);
        feetNote.setText("The last six holds stay lit: a way up keeps all of its holds until there are six, then the oldest goes "
                + "out as a new one lights. With hands and feet the board on screen says what each lit hold is for (L, R, ft; no "
                + "letter = a hold left behind); the lights on the wall are the same for all. Going up the hands lead and a hold you let go of is the next one for a foot; "
                + "when a move goes far to the side, a foot hold under the new place lights first (sooner at the easier grades). "
                + "Across the top two foot holds light first, about six rows under the top row, and a new one further along after "
                + "every two hand moves. Going down the feet lead: the new hold is "
                + "for a foot, and your hands follow onto the holds your feet were on, never lower than row 4. With your hands on "
                + "rows 4 to 6 your feet go on to the kicker, which has no lights: the foot holds go out one by one until only "
                + "the two hand holds are lit, then it goes up again.");
        feetNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        feetNote.setPadding(dp(6), 0, dp(6), dp(8));
        p.addView(feetNote);
        p.addView(jugs);
        p.addView(jugNote);
        TextView note = new TextView(this);
        note.setText("The grade is that of each way up, as the AI setter grades a problem; across the top and down it takes "
                + "the best holds there are" + (Board.gym ? "." : ", and your jugs where you have them."));
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(dp(6), 0, dp(6), 0);
        p.addView(note);
        say.run();
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("\u221E Endless route")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    int k = angle.getSelectedItemPosition() == 1 ? 1 : 0, ang = k == 1 ? 25 : 40;
                    int g = Endless.lowest(ang) + grade[k].getSelectedItemPosition();
                    prefs.edit().putInt("endGrade" + ang, g).putInt("aiAngle", k).putInt("endPace", pace.getProgress() + 3)
                            .putInt("endTime", time.getSelectedItemPosition()).putInt("aiReach", reach.getProgress() + 1)
                            .putInt("aiFeel", feel.getProgress() - Maker.MAX_FEEL)
                            .putBoolean("endFeet", feetPick.getSelectedItemPosition() == 0).apply();
                    // Ticked for you on the lowest step: your own choice is kept as it was.
                    prefs.edit().putBoolean(jugsKey(), ownJugs[0]).apply();
                    startEndless(g, ang, reach.getProgress() + 1, feel.getProgress() - Maker.MAX_FEEL, pace.getProgress() + 3,
                            END_MINUTES[clamp(time.getSelectedItemPosition(), END_MINUTES.length)], jugs.isChecked(),
                            feetPick.getSelectedItemPosition() == 0);
                })
                .setNeutralButton("Your own\u2026", (d, w) -> showRoutes())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Works the route out for the board on screen (off the main thread) and starts it. */
    private void startEndless(final int grade, final int angle, final int reach, final int feel, int pace, int minutes, boolean jugs,
            final boolean feetShown) {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        if (picking == 3) {
            toast("End the add-on game first");
            return;
        }
        if (picking == 1 || picking == 2) endPick(false);
        final boolean mix = isMixed();
        final String boardKey = setup, target = mix ? "mix2" : setup;
        // The lowest step is our own jugs and nothing else, whatever the box says.
        final boolean jugOn = jugs || grade == Endless.lowest(angle);
        final Map<String, boolean[]> walls = new HashMap<>();
        final Map<String, boolean[]> jugWalls = jugOn ? new HashMap<String, boolean[]>() : null;
        for (String set : mix ? Board.WALL_SETS : new String[]{setup}) {
            walls.put(set, wallOf(set));
            if (jugWalls == null) continue;
            boolean[] on = new boolean[Board.COLS * Board.ROWS];
            for (int c = 0; c < Board.COLS; c++) {
                for (int r = 1, n = Board.rows(set); r <= n; r++) on[c * Board.ROWS + r - 1] = Board.emptySpot(set, Board.name(c, r));
            }
            jugWalls.put(set, on);
        }
        final int rows = Board.rows(setup);
        final int paceNext = Math.max(3, Math.min(20, pace));
        final long limitNext = Math.max(0, minutes) * 60000L;
        final int gen = ++aiGeneration;
        final boolean[] anyJug = new boolean[1];
        ai.execute(() -> {
            Endless made = null;
            try {
                holdInfo();
                List<Maker.Spot> spots = mix ? Maker.mixSpots(walls, jugWalls, angle)
                        : Maker.boardSpots(boardKey, walls.get(boardKey), jugWalls == null ? null : jugWalls.get(boardKey), rows, angle);
                for (Maker.Spot sp : spots) anyJug[0] |= sp.jug;
                if (spots.size() >= 8) made = Endless.tuned(spots, grade, angle, reach, feel, feetShown, target, new Random());
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "endless", e);
            }
            final Endless e = made;
            main.post(() -> {
                // Not over something else begun in the meantime, and not with nobody looking.
                if (destroyed || gen != aiGeneration || !boardKey.equals(setup) || (!inSight && !testing) || mix != isMixed()
                        || (picking != 0 && picking != 4)) {
                    return;
                }
                if (e == null) {
                    toast("Couldn't make a route on this board");
                    return;
                }
                if (grade == Endless.lowest(angle) && !anyJug[0]) {
                    toast("No empty spots for jugs on this board: it uses the best holds there are instead");
                }
                endlessNext = e;
                endJugsNext = jugOn;
                endSetNext = new long[]{paceNext, limitNext, grade, angle};
                startPick(4);
            });
        });
    }

    /**
     * The kicker's holds for the feet, where the AI's spots are (see Maker.kicker): under the
     * board on screen, or under both boards of the mixed wall.
     */
    private static float[][] kickerSpots(boolean mix, String target) {
        float[][] k = Kicker.of(mix ? Board.ROWS : Board.rows(target));
        if (!mix) return k;
        List<float[]> out = new ArrayList<>();
        // (wallX and wallY move an offset set's own foot holds with it.)
        for (String set : Kicker.sets(Board.WALL_SETS)) {
            for (float[] h : k) out.add(new float[]{Board.wallX(set, 0) + h[0], Board.wallY(set, 1) - 1 + h[1]});
        }
        return out.toArray(new float[0][]);
    }

    /**
     * Endless route, feet on the kicker: which of its holds they are on, for the picture. One
     * under and a little outside each hand; the lower row when the hands are right at the bottom.
     */
    private java.util.Set<String> kickerFeet() {
        java.util.Set<String> on = new java.util.HashSet<>();
        int rows = Board.rows(setup), upper = Kicker.upper(rows);
        List<float[]> hands = new ArrayList<>();         // {side, column, row}
        for (Endless.Lit l : endLit) {
            if (l.spot == null || l.role == Endless.FOOT || l.role == Endless.PAST || l.role == Endless.TRAIL) continue;
            String set = l.spot.set, h = l.spot.name();
            float shift = isMixed() ? Board.shiftX(set) : 0;
            hands.add(new float[]{isMixed() && Board.side(set) == 'B' ? 1 : 0, Board.col(h) + shift, Board.row(h)});
        }
        if (hands.isEmpty()) return on;
        float low = 99;
        for (float[] h : hands) low = Math.min(low, h[2]);
        // Left hand's foot a little to the left, right hand's a little to the right.
        float[] l = hands.get(0), r = hands.get(0);
        for (float[] h : hands) {
            float gx = h[0] * 12 + h[1];
            if (gx < l[0] * 12 + l[1]) l = h;
            if (gx > r[0] * 12 + r[1]) r = h;
        }
        boolean lowRow = upper < Kicker.OFFSET && low <= 2;
        for (int f = 0; f < 2; f++) {
            float[] h = f == 0 ? l : r;
            float want = h[1] + (f == 0 ? -1f : 1f);
            char side = h[0] > 0 ? 'B' : 'A';
            String best = null;
            float off = 0;
            for (String set : isMixed() ? Kicker.sets(Board.WALL_SETS) : new String[]{setup}) {
                boolean shifted = isMixed() && Board.isShifted(set);
                if (isMixed() && Board.side(set) != side) continue;
                float[][] k = Kicker.of(rows, shifted ? Board.shiftX(set) : 0);
                for (int i = lowRow ? upper : 0, n = lowRow ? k.length : upper; i < n; i++) {
                    String key = Kicker.name(side, shifted, i);
                    float d = Math.abs(k[i][0] - want);
                    if (on.contains(key) || best != null && d >= off) continue;
                    best = key;
                    off = d;
                }
            }
            if (best != null) on.add(best);
        }
        return on;
    }

    /** The token of a hold of the route, as problems have them. */
    private String endToken(Maker.Spot spot) {
        return isMixed() ? Board.canonicalToken(spot.set + ":" + spot.name()) : Board.canonical(spot.name());
    }

    /** One more hold of the route is lit. */
    private void endlessNext() {
        if (endless.next() == null) return;     // a route of your own has come to its end
        endLit = endless.lit();
        endCount++;
        if (endless instanceof Endless.Scripted && !endLit.isEmpty()) scriptedHand(endLit.get(endLit.size() - 1).token);
        endlessCoach();
    }

    // The coach on the endless climb. A route of one's own names no hands: its two newest holds
    // are the hands, turn about (the hand on the older hold makes the next move).
    private final String[] endHand = new String[2];
    private int endHandNext;

    private void scriptedHand(String token) {
        if (token == null) return;
        if (endHand[0] == null) {
            endHand[0] = token;
            endHandNext = 1;
        } else if (endHand[1] == null) {
            endHand[1] = token;
            endHandNext = 0;
            // The first two holds: the left hand has the one further left.
            if (board != null && board.wallX(endHand[0]) > board.wallX(token)) {
                endHand[1] = endHand[0];
                endHand[0] = token;
                endHandNext = 1;
            }
        } else {
            endHand[endHandNext] = token;
            endHandNext = 1 - endHandNext;
        }
    }

    /**
     * Endless route with the feet shown: whether they are on the kicker, which has no lights. At
     * the bottom of a way down, and whenever the hands are low with no hold lit for the feet (as
     * at the start).
     */
    private boolean endGround() {
        if (endless == null || !endless.feetShown()) return false;
        if (endless.onKicker()) return true;
        boolean foot = false, hand = false;
        float low = 99;
        for (Endless.Lit l : endLit) {
            if (l.spot == null || l.role == Endless.TRAIL) continue;
            if (l.role == Endless.LEFT || l.role == Endless.RIGHT) {
                hand = true;
                low = Math.min(low, l.spot.y);
            } else {
                foot = true;
            }
        }
        return hand && !foot && low <= 6;
    }

    /**
     * The coach climbs the endless route as its holds come: the hands on the holds lit for
     * them; the feet on the holds lit for the feet, or with any feet wherever its legs reach.
     */
    private void endlessCoach() {
        if (picking != 4 || board == null || endless == null) return;
        Coach c = coach();
        if (c == null) {
            board.setLiveClimber(null);
            return;
        }
        if (!board.liveClimber(c)) board.setLiveClimber(c);
        boolean feetShown = endless.feetShown();
        String left = endHand[0], right = endHand[1];
        List<String> feet = feetShown ? new ArrayList<String>() : null;
        if (!(endless instanceof Endless.Scripted)) {
            left = right = null;
            for (Endless.Lit l : endLit) {
                if (l.spot == null) continue;
                if (l.role == Endless.LEFT) left = endToken(l.spot);
                else if (l.role == Endless.RIGHT) right = endToken(l.spot);
                else if (feetShown && (l.role == Endless.FOOT || l.role == Endless.PAST)) feet.add(endToken(l.spot));
            }
        }
        board.climbLive(left, right, feet, !feetShown || endGround());
    }

    /** Inside startPick: the route that was worked out begins, with its two start holds. */
    private void endlessBegin() {
        main.removeCallbacks(endTick);
        endless = endlessNext;
        endlessNext = null;
        endLit = new ArrayList<>();
        endCount = 0;
        endLabel = null;
        if (endless == null) return;
        if (resting()) stopRest(-1);
        // Our jugs show on the board, and their lights work, while the route uses them.
        endJugs = endJugsNext;
        Board.jugs = endJugs;
        if (endSetNext != null) {
            endPace = (int) endSetNext[0];
            endLimit = endSetNext[1];
            endGrade = (int) endSetNext[2];
            endAngle = (int) endSetNext[3];
        }
        endHand[0] = endHand[1] = null;
        endHandNext = 0;
        endlessNext();
        endlessNext();
        endStage = 0;
        endSaid = -1;
        endClimbed = 0;
        endAt = SystemClock.uptimeMillis() + END_GET_ON;
        main.postDelayed(endTick, 200);
    }

    /** The holds lit now, on the board on screen (with the hand that takes each) and, if asked, on the wall. */
    private void endlessDraw(boolean wall) {
        if (picking != 4 || board == null) return;
        fillPick();
        Map<String, String> labels = new LinkedHashMap<>();
        // What each lit hold is for: a hand, or the feet. (The lights on the wall are the same for all.)
        // A hand hold just left: with the feet shown it is the next hold for a foot; with any feet it has no part.
        boolean feetShown = endless != null && endless.feetShown();
        for (Endless.Lit l : endLit) {
            if (l.token != null) {
                // A route of your own: the number of the move (a hold that comes twice shows both).
                String had = labels.get(l.token);
                labels.put(l.token, had == null ? String.valueOf(l.number) : had + "\u00B7" + l.number);
                continue;
            }
            // One of the last six that is no longer in use: lit, with no letter.
            if (l.role == Endless.TRAIL || (l.role == Endless.PAST && !feetShown)) continue;
            labels.put(endToken(l.spot), l.role == Endless.LEFT ? "L" : l.role == Endless.RIGHT ? "R" : "ft");
        }
        board.setProblem(pickShown, setup);
        board.setBeta(labels, null);
        // The feet on the kicker: with a coach on the wall its own feet show which holds, else the app's guess does.
        board.setKicker(feetShown, feetShown && endGround() && coach() == null ? kickerFeet() : null);
        endlessCoach();
        if (wall) endlessLights(true);
    }

    private void endlessLights(boolean on) {
        Problem show = on ? pickShown : new Problem();
        for (Map.Entry<BleLink, String> e : frames(show).entrySet()) overlay(e.getKey(), e.getValue());
    }

    private long endClimbedNow() {
        return endClimbed + (endStage == 2 ? SystemClock.uptimeMillis() - endClimbFrom : 0);
    }

    private void endTick() {
        main.removeCallbacks(endTick);
        if (picking != 4 || endless == null || destroyed) return;
        if (endStage >= 3) {
            // Paused or over: only that the wall still shows the holds (a box that came back
            // from a lost connection would show the old problem).
            pumpOverlay();
            main.postDelayed(endTick, 1000);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (endStage == 0 && now >= endAt) {
            endStage = 1;
            endFlash = 0;
            showModes();
        }
        if (endStage == 1 && now >= endAt) {
            if (endFlash < 6) {
                // The two holds flash: off, on, three times over.
                endlessLights(endFlash % 2 == 1);
                endFlash++;
                endAt = now + 400;
            } else {
                endStage = 2;
                endClimbFrom = now;
                endlessNext();
                endlessNext();
                endAt = now + endPace * 1000L;
                endBeep(180);
                endlessDraw(true);
                showModes();
            }
        }
        if (endStage == 2) {
            if (endLimit > 0 && endClimbedNow() >= endLimit) {
                endlessOver();
                return;
            }
            if (now >= endAt) {
                endlessNext();
                if (endless.over()) {
                    endlessOver();
                    return;
                }
                // Kept in step with the clock; after a hold-up it doesn't race to catch up.
                endAt = Math.max(endAt + endPace * 1000L, now + endPace * 500L);
                endlessDraw(true);
            }
        }
        int sec = (int) (Math.max(0, endAt - now) / 1000) + (int) (endClimbedNow() / 1000) * 100;
        if (sec != endSaid && endLabel != null) {
            endSaid = sec;
            endLabel.setText(endlessText());
            pumpOverlay();          // once a second: sent again if a box came back with the old problem
        }
        main.postDelayed(endTick, 100);
    }

    private static String clock(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private String endlessText() {
        String head = "\u221E Endless \u00B7 " + Endless.label(endGrade, endAngle);
        long now = SystemClock.uptimeMillis();
        if (endless == null) return head;
        if (endless instanceof Endless.Scripted) return routeText((Endless.Scripted) endless);
        int stage = endStage == 3 ? endWas : endStage;
        long left = endStage == 3 ? endLeft : endAt - now;
        if (stage <= 1) {
            return head + (stage == 1 ? " \u00B7 go!" : " \u00B7 get on the two lit holds \u00B7 starts in " + (Math.max(0, left) + 999) / 1000 + " s")
                    + (endStage == 3 ? " \u00B7 paused" : "");
        }
        String time = clock(endClimbedNow()) + (endLimit > 0 ? " of " + clock(endLimit) : "");
        if (endStage == 4) return head + " \u00B7 done \u00B7 " + time + " \u00B7 " + endCount + " holds \u00B7 " + endless.laps() + (endless.laps() == 1 ? " lap" : " laps");
        return head + " \u00B7 " + time + " \u00B7 hold " + endCount + " \u00B7 "
                + (endless.onKicker() ? "at the bottom, feet on the kicker" : Endless.PHASE[endless.phase()]
                + (endless.feetShown() && endless.phase() == Endless.DOWN ? ", feet first" : ""))
                + (endStage == 3 ? " \u00B7 paused" : " \u00B7 next in " + (Math.max(0, left) + 999) / 1000 + " s (every " + endPace + ")");
    }

    private void showEndlessBar() {
        if (endless == null) return;
        LinearLayout row;
        if (endStage == 4) {
            row = modeRow(endlessText(), "\u2715", (Runnable) () -> endPick(false));
        } else if (endStage == 3) {
            row = modeRow(endlessText(), "Go", (Runnable) this::endlessResume, "\u2715", (Runnable) this::endlessAskStop);
        } else if (endStage <= 1) {
            row = modeRow(endlessText(), "Go now", (Runnable) () -> {
                if (endStage == 0) endAt = SystemClock.uptimeMillis();
            }, "Pause", (Runnable) this::endlessPause, "\u2715", (Runnable) () -> endPick(false));
        } else {
            row = modeRow(phone || twoPane, endlessText(), "Slower", (Runnable) () -> endlessPace(1), "Faster", (Runnable) () -> endlessPace(-1),
                    "Pause", (Runnable) this::endlessPause, "\u2715", (Runnable) this::endlessAskStop);
        }
        endLabel = (TextView) row.getChildAt(0);
        endSaid = -1;
        modeBox.addView(row);
    }

    private void endlessPace(int by) {
        int to = Math.max(3, Math.min(20, endPace + by));
        if (to == endPace) {
            toast(by < 0 ? "3 seconds is the quickest" : "20 seconds is the slowest");
            return;
        }
        // The hold that is on its way comes that much sooner or later.
        endAt += (to - endPace) * 1000L;
        endPace = to;
        prefs.edit().putInt("endPace", to).apply();
        endSaid = -1;
        if (endLabel != null) endLabel.setText(endlessText());
    }

    private void endlessPause() {
        if (picking != 4 || endless == null || endStage >= 3) return;
        long now = SystemClock.uptimeMillis();
        endClimbed = endClimbedNow();
        endWas = endStage;
        endLeft = Math.max(0, endAt - now);
        endStage = 3;
        main.removeCallbacks(endTick);
        if (endWas == 1) endlessLights(true);       // not left dark in the middle of a flash
        main.postDelayed(endTick, 1000);
        showModes();
    }

    private void endlessResume() {
        if (picking != 4 || endless == null || endStage != 3) return;
        long now = SystemClock.uptimeMillis();
        endStage = endWas;
        endAt = now + endLeft;
        endClimbFrom = now;
        showModes();
        endlessLights(true);
        main.removeCallbacks(endTick);
        main.postDelayed(endTick, 100);
    }

    /** Time is up: the last holds flash once and stay. */
    private void endlessOver() {
        endClimbed = endClimbedNow();
        endStage = 4;
        main.removeCallbacks(endTick);
        endBeep(600);
        endlessLights(false);
        main.postDelayed(() -> {
            if (picking == 4 && endStage == 4 && endless != null) endlessLights(true);
        }, 600);
        main.postDelayed(endTick, 1500);
        toast((endless instanceof Endless.Scripted ? "The end! " : "Time! ") + clock(endClimbed) + " on the wall, " + endCount + " holds");
        showModes();
    }

    private void endlessAskStop() {
        endlessAskStop(() -> { });
    }

    private void endlessAskStop(final Runnable then) {
        if (picking != 4) return;
        // Not ended by a slip of the finger in the middle of a long one.
        if (endStage < 2 || endCount < 12) {
            endPick(false);
            then.run();
            return;
        }
        new Dlg(this)
                .setMessage("Stop the endless route?")
                .setPositiveButton("Stop it", (d, w) -> {
                    endPick(false);
                    then.run();
                })
                .setNegativeButton("Keep going", null)
                .show();
    }

    private void stopEndless() {
        main.removeCallbacks(endTick);
        boolean was = endless != null;
        endless = null;
        endLit = new ArrayList<>();
        endLabel = null;
        if (board != null) {
            board.setBeta(null, null);
            board.setKicker(false, null);
        }
        if (was) {
            Board.jugs = prefs.getBoolean(jugsKey(), false);
            endOverlay(true);
        }
    }

    private void endBeep(int ms) {
        try {
            if (endTone == null) endTone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 70);
            endTone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, ms);
        } catch (RuntimeException e) {
            // no sound, then
        }
    }

    /** Which positions of a board type have a hold on the wall: [column * 18 + row - 1]. */
    private static boolean[] wallOf(String set) {
        boolean[] on = new boolean[Board.COLS * Board.ROWS];
        for (int c = 0; c < Board.COLS; c++) {
            for (int r = 1, rows = Board.rows(set); r <= rows; r++) {
                on[c * Board.ROWS + r - 1] = Board.hasHold(set, Board.name(c, r));
            }
        }
        return on;
    }

    /** Where our own jugs are on a board type, like wallOf. */
    private static boolean[] jugsOf(String set) {
        boolean[] on = new boolean[Board.COLS * Board.ROWS];
        for (int c = 0; c < Board.COLS; c++) {
            for (int r = 1, rows = Board.rows(set); r <= rows; r++) {
                on[c * Board.ROWS + r - 1] = Board.jugSpot(set, Board.name(c, r));
            }
        }
        return on;
    }

    /** What the AI setter made. */
    /** "Red light = both holds: 2024 E5 and 2016 E5." for the note of an AI problem. */
    private static String bothSaid(Maker.Made m) {
        StringBuilder b = new StringBuilder();
        for (Maker.Spot[] two : m.sharedLights()) {
            b.append(b.length() == 0 ? "Red light = both holds: " : "; ").append(two[0].hold.label).append(" and ").append(two[1].hold.label);
        }
        return b.length() == 0 ? "" : b + ".\n";
    }

    private static final class AiOut {
        Problem problem;
        String note = "";
    }

    private static final String[] AI_FOCUS = {
        "Anything", "Gastons", "Underclings", "Side pulls", "Long moves", "Small holds", "Crossing moves"
    };

    /** How much of what was asked to work on a try has (about 0 to 3). */
    private static float focusScore(Maker.Made m, int focus) {
        if (m.beta == null || focus <= 0) return 0;
        int n = 0;
        float hard = 0;
        for (Moves.Step s : m.beta.steps) {
            if (focus == 4 && !s.start && s.span > 5f) n++;
            if (focus == 6 && s.cross) n++;
            if (!s.start) hard += s.to.hard;
        }
        switch (focus) {
            case 1: return Math.min(3, m.beta.count(Moves.GASTON));
            case 2: return Math.min(3, m.beta.count(Moves.UNDER));
            case 3: return 0.75f * Math.min(4, m.beta.count(Moves.SIDE));
            case 5: return Math.max(-1f, Math.min(3f, 2f * hard / Math.max(1, m.beta.moves())));
            default: return Math.min(3, n);
        }
    }

    private static String focusSaid(Maker.Made m, int focus) {
        if (m.beta == null || focus <= 0) return "";
        int n = focus == 1 ? m.beta.count(Moves.GASTON) : focus == 2 ? m.beta.count(Moves.UNDER)
                : focus == 3 ? m.beta.count(Moves.SIDE) : -1;
        if (focus == 4 || focus == 6) {
            n = 0;
            for (Moves.Step s : m.beta.steps) if (focus == 4 ? !s.start && s.span > 5f : s.cross) n++;
        }
        String what = AI_FOCUS[focus].toLowerCase(Locale.ROOT);
        if (n < 0) return "Working on " + what + ".\n";
        return n == 0 ? "No " + what + " fitted this time: tap Another.\n" : "Working on " + what + ": " + n + " in this one.\n";
    }

    private void buildAi(final AiParams a) {
        if (a == null) return;
        a.grade = Math.max(a.jugs && a.like == null ? -1 : 0, Math.min(a.like != null ? Grades.FONT.length - 1 : Maker.MAX_GRADE, a.grade));
        final boolean mix = a.target.startsWith("mix");
        if (mix && !Board.isDefaultLayout()) {
            // The setter for the whole wall learned on our wall: it knows no other layout.
            toast("On this wall the AI sets on one board at a time: choose the board under \u2728 AI problem");
            return;
        }
        final String targetSetup = mix ? Board.MIXED : a.target;
        if (!targetSetup.equals(setup)) {
            if (editing) {
                leaveDraft(() -> buildAi(a));
                return;
            }
            switchBoard(targetSetup, Board.gym);
        }
        if (loading) {
            // Its problems are needed, to not set one that exists.
            whenLoaded = () -> leaveForAi(() -> buildAi(a));
            return;
        }
        endModes();
        final Map<String, boolean[]> walls = new HashMap<>();
        final Map<String, boolean[]> jugWalls = a.jugs ? new HashMap<String, boolean[]>() : null;
        for (String s : mix ? Board.HOME_SETUPS : new String[]{a.target}) {
            walls.put(s, wallOf(s));
            if (jugWalls != null) jugWalls.put(s, jugsOf(s));
        }
        final List<Problem> known = new ArrayList<>(mine);
        if (!mix) known.addAll(builtIn);
        final int gen = ++aiGeneration;
        final AlertDialog wait = new Dlg(this)
                .setMessage("Setting a problem\u2026")
                .setNegativeButton("Cancel", (d, w) -> {
                    aiGeneration++;
                    if (aiTask != null) aiTask.cancel(true);
                })
                .setCancelable(false)
                .show();
        aiTask = ai.submit(() -> {
            AiOut out = null;
            String error = null;
            final long t0 = SystemClock.uptimeMillis();
            try {
                out = makeAi(a, walls, jugWalls, known);
                android.util.Log.i("BoardLights", "AI setter took " + (SystemClock.uptimeMillis() - t0) + " ms");
            } catch (Exception | OutOfMemoryError e) {
                error = "The AI setter couldn't start: " + e.getMessage();
            }
            final AiOut result = out;
            final String err = error;
            main.post(() -> {
                if (destroyed) return;
                wait.dismiss();
                if (gen != aiGeneration) return;
                if (err != null || result == null) {
                    toast(err != null ? err : a.like != null ? "Couldn't make one like it. Try again, or try it on another problem."
                            : "Couldn't set a problem with those choices. Try a bigger reach or \"Any number of holds\".");
                    return;
                }
                java.util.ArrayDeque<Step> earlier = new java.util.ArrayDeque<>();
                if (editing && draft != null) {
                    // "Undo" brings back the one that was here.
                    readEditor();
                    remember(true);
                    earlier.addAll(undo);
                }
                editingOriginal = null;
                aiLast = a;
                aiNote = result.note;
                startEditing(result.problem);
                undo.addAll(earlier);
                undoButton.setEnabled(!undo.isEmpty());
                if (autoLight) light(result.problem, false);
            });
        });
    }

    /** The holds a foot may be given: on the mixed wall only those above their light, which can show red. */
    private static List<Maker.Spot> footSpots(List<Maker.Spot> spots, boolean mix) {
        if (!mix) return spots;
        List<Maker.Spot> out = new ArrayList<>();
        for (Maker.Spot s : spots) if (Board.isAbove(s.set)) out.add(s);
        return out;
    }

    private static String tokenOf(Maker.Spot s, boolean mix) {
        return mix ? Board.canonicalToken(s.set + ":" + s.name()) : Board.canonical(s.name());
    }

    /** On the AI thread: one new problem, or null if nothing could be made of what was asked. */
    private AiOut makeAi(AiParams a, Map<String, boolean[]> walls, Map<String, boolean[]> jugWalls, List<Problem> known)
            throws Exception {
        final boolean mix = a.target.startsWith("mix");
        holdInfo();
        List<Maker.Spot> spots = mix ? Maker.mixSpots(walls, jugWalls, a.angle)
                : Maker.boardSpots(a.target, walls.get(a.target), jugWalls == null ? null : jugWalls.get(a.target),
                Board.rows(a.target), a.angle);
        java.util.Set<Long> have = new java.util.HashSet<>();
        for (Problem p : known) if (p.angle == a.angle || mix) have.add(p.key());
        if (a.like != null) return makeLike(a, spots, have);
        SetterModel model = setterModel(mix ? "mix" : a.target, a.angle);
        if (model == null) throw new IOException("this board has no benchmark problems to learn from");
        // The benchmarks it learned from: a problem one hold off one of them is no new problem.
        List<java.util.Set<String>> bench = new ArrayList<>();
        for (Problem p : known) {
            if (!p.benchmark || p.angle != a.angle) continue;
            java.util.Set<String> h = new java.util.HashSet<>(p.start);
            h.addAll(p.moves);
            h.addAll(p.end);
            bench.add(h);
        }
        // Holds for the feet only have to show red: on the mixed wall those above their light.
        // Foot holds that light like any other can be any hold.
        final List<Maker.Spot> forFeet = a.feetRed ? footSpots(spots, mix) : spots;
        // What to aim for so that it feels like the grade asked for.
        final Maker.Ask q = new Maker.Ask();
        q.aim = Maker.aim(a.grade, a.feel, a.feet, a.angle, a.target);
        q.asked = a.grade;
        q.wide = mix;
        // The mixed wall: the problem starts anywhere along it, on holds MoonBoard problems start on.
        if (mix) q.startX = Maker.startAt(spots, rnd);
        q.moveAim = Maker.moveAim(a.grade, a.feel);
        // Asked for easier than the MoonBoard holds give, with our jugs in play: mostly jugs then.
        final int floor = Endless.base(a.angle), need = a.jugs ? Math.max(0, floor - a.grade) : 0;
        q.jugBias = 1.6f * Math.min(3, need);
        q.angle = a.angle;
        q.length = a.length;
        q.reach = Maker.variedReach(a.focus == 4 ? Math.min(11, a.reach + 2) : a.reach, rnd);
        // The mixed wall, one problem in four: both holds of one light, which then shows red.
        // Not with feet-only holds asked for: red is theirs then, and a light is for one hold.
        // (Foot holds that light like any other hold change nothing here.)
        final boolean pair = mix && !a.feetRed && rnd.nextInt(4) == 0;
        q.pairs = pair ? 1 : 0;
        q.footSpots = forFeet;
        // The easier grades: a gaston gets a hold under it for a foot.
        q.gastonFeet = a.grade <= Maker.GASTON_FOOT_TO;
        Problem made = null;
        Maker.Made best = null;
        double bestRank = -1e9;
        // (The mixed wall: also when what it made from the place drawn is too hard for the grade asked.)
        for (int round = 0; round < 3 && (made == null || (mix && best.grade - q.aim > Maker.START_OVER)); round++) {
            q.temperature = a.temperature + 0.15f * round;
            if (mix && round > 0) q.startX = Maker.startAt(spots, rnd);     // nothing from there, or too hard: another place
            // The mixed wall: both boards, unless it starts on the outer half of one.
            final boolean oneBoard = mix && Maker.oneBoard(q.startX, spots);
            // Both holds of one light without an awkward move (see Maker.rank) is a rare find: twice the tries for it.
            for (Maker.Made m : Maker.several(model, aiPool, AI_THREADS, spots, q, pair ? 128 : mix ? 64 : 48, rnd)) {
                if (mix && !oneBoard && !m.onBothBoards()) continue;
                Problem p = problemOf(m, a, mix);
                if (have.contains(p.key())) continue;          // someone already set this one
                double k = Maker.rank(m, q) + 1.2 * focusScore(m, a.focus);
                if (pair && !m.sharedLights().isEmpty()) k += 3;
                if (nearCopy(p, bench)) k -= 2;                // only if there is nothing else
                if (k > bestRank) {
                    bestRank = k;
                    made = p;
                    best = m;
                }
            }
        }
        if (made == null) return null;
        // Under the easiest the MoonBoard holds give, the AI names the grade by the jugs it used:
        // with half or more of the holds jugs, one step under that easiest; with fewer, that easiest.
        int named = a.grade;
        final float share = best.jugShare();
        if (need > 0) {
            named = share >= 0.5f ? Math.max(a.grade, floor - 1) : floor;
            made.grade = Grades.name(named);
        }
        float guess = Maker.felt(best.grade, a.feel, a.feet, a.angle, a.target);
        String moves = best.beta.describe();
        List<String> feet = new ArrayList<>(), under = new ArrayList<>(), jugged = new ArrayList<>();
        for (Maker.Spot s : best.all()) if (s.jug) jugged.add(s.hold.label.replace(" jug", ""));
        if (a.feet) {
            Maker.kicker = kickerSpots(mix, a.target);
            Maker.addFeet(best, forFeet, 3, !a.feetRed, rnd);
        }
        boolean red = false;
        for (Maker.Spot f : best.feet) {
            String t = tokenOf(f, mix);
            // Feet only, red: when that was asked for and the hold can show it. Otherwise a hold
            // for the feet is a hold like any other (also the one under a gaston, which is always there).
            if (Maker.footRed(a.feetRed, Board.footOk(f.set, mix), !best.sharedLights().isEmpty())) {
                made.feet.add(t);
                red = true;
            } else {
                made.moves.add(t);
            }
            (best.underGaston.contains(f) ? under : feet).add(f.hold.label);
        }
        if (!best.feet.isEmpty()) made.holdsChanged();
        // Said when the holds look like quite another grade than the one asked for.
        String odd = Math.abs(guess - named) < 1.5f || need > 0 ? ""
                : " (looks more like " + Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(guess)))] + ")";
        AiOut out = new AiOut();
        out.problem = made;
        out.note = String.format(Locale.ROOT, "AI problem \u00B7 %s%s \u00B7 biggest move %.0f cm%s\n%s%s%s%s%sChange any hold, then Save.",
                Grades.name(named), odd, best.crux * Maker.HOLE_CM,
                q.reach == a.reach || a.focus == 4 ? "" : " \u00B7 reach " + q.reach + " this time",
                moves.isEmpty() ? "" : "Hands: " + moves + ".\n", focusSaid(best, a.focus) + bothSaid(best),
                jugged.isEmpty() ? "" : "Our own jug" + (jugged.size() > 1 ? "s" : "") + ": " + android.text.TextUtils.join(", ", jugged)
                        + (need > 0 ? (share >= 0.5f ? " (half or more of the holds, so " : " (under half of the holds, so ") + Grades.name(named) + ")" : "")
                        + ".\n",
                under.isEmpty() ? "" : "Foot under the gaston: " + android.text.TextUtils.join(", ", under) + ". ",
                feet.isEmpty() ? "" : "For the feet" + (red ? " (red, feet only)" : " (lit like the other holds)") + ": "
                        + android.text.TextUtils.join(", ", feet) + ". ");
        return out;
    }

    /**
     * A problem's holds as the setter sees them, climbed (Maker.measure); null if a hold isn't known.
     *
     * @param tokens filled with each hold's name in the problem, if not null
     */
    private static Maker.Made madeOf(Problem p, boolean mix, String boardKey, int angle, Map<Moves.Hold, String> tokens) {
        Maker.Made m = new Maker.Made();
        int k = 0;
        for (List<String> l : java.util.Arrays.asList(p.start, p.moves, p.end, p.feet)) {
            List<Maker.Spot> to = k == 0 ? m.start : k == 1 ? m.moves : k == 2 ? m.end : m.feet;
            for (String t : l) {
                Maker.Spot s = Maker.spot(mix ? Board.setOf(t, "") : boardKey, Board.holdOf(t), mix, angle);
                if (s == null) return null;
                to.add(s);
                if (tokens != null) tokens.put(s.hold, t);
            }
            k++;
        }
        if (m.start.isEmpty() || m.end.isEmpty()) return null;
        Maker.measure(m, angle);
        return m;
    }

    /**
     * "More like this": the problem with one or two of its holds swapped for others close by, so
     * that it climbs much the same, or a grade harder or easier when that is asked for.
     */
    private AiOut makeLike(AiParams a, List<Maker.Spot> spots, java.util.Set<Long> have) {
        final boolean mix = a.target.startsWith("mix");
        final Maker.Made base = madeOf(a.like, mix, a.target, a.angle, null);
        if (base == null || base.beta == null || base.beta.steps.isEmpty()) return null;
        float top = 0;
        for (Maker.Spot s : spots) top = Math.max(top, s.y);
        final float topRow = top - 0.6f, target = base.grade + a.likeStep;
        final boolean both = base.onBothBoards();
        have.add(a.like.key());
        Maker.Made best = null;
        double bestScore = -1e9;
        int bestSwaps = 0;
        for (int tries = 0; tries < 500; tries++) {
            Maker.Made m = new Maker.Made();
            m.start.addAll(base.start);
            m.moves.addAll(base.moves);
            m.end.addAll(base.end);
            m.feet.addAll(base.feet);       // the holds for the feet stay where they are
            int swaps = 1 + rnd.nextInt(a.likeStep == 0 ? 2 : 3), done = 0;
            for (int c = 0; c < swaps; c++) {
                int pick = rnd.nextInt(10);
                List<Maker.Spot> l = pick < 7 && !m.moves.isEmpty() ? m.moves : pick < 8 ? m.start : m.end;
                if (l.isEmpty()) continue;
                int at = rnd.nextInt(l.size());
                Maker.Spot old = l.get(at);
                java.util.Set<Integer> leds = new java.util.HashSet<>();
                for (Maker.Spot s : m.all()) if (s != old) leds.add(s.led);
                for (Maker.Spot s : m.feet) leds.add(s.led);
                List<Maker.Spot> near = new ArrayList<>();
                for (Maker.Spot s : spots) {
                    float dx = s.x - old.x, dy = s.y - old.y;
                    if (s == old || leds.contains(s.led) || dx * dx + dy * dy > 2.6f * 2.6f) continue;
                    if (l == m.start && s.y > (mix ? Maker.START_HIGH : 6)) continue;
                    if (l == m.end ? s.y < topRow : s.y >= topRow) continue;
                    near.add(s);
                }
                if (near.isEmpty()) continue;
                l.set(at, near.get(rnd.nextInt(near.size())));
                done++;
            }
            if (done == 0) continue;
            for (List<Maker.Spot> l : java.util.Arrays.asList(m.start, m.moves, m.end)) {
                Collections.sort(l, (x, y) -> x.y != y.y ? Float.compare(x.y, y.y) : Float.compare(x.x, y.x));
            }
            Maker.measure(m, a.angle);
            if (m.beta == null || m.beta.steps.isEmpty() || !m.beta.skipped.isEmpty()) continue;
            if (m.crux > Math.max(base.crux + 1f, 6f) || (mix && both && !m.onBothBoards())) continue;
            if (m.underStart() > base.underStart()) continue;       // no new hand hold under the start holds
            if (have.contains(problemOf(m, a, mix).key())) continue;
            double score = -Math.abs(m.grade - target) - 0.15 * Math.abs(m.crux - base.crux) + 0.3 * rnd.nextDouble();
            if (score > bestScore) {
                bestScore = score;
                best = m;
                bestSwaps = done;
            }
        }
        if (best == null || Math.abs(best.grade - target) > 1.5f) return null;
        AiOut out = new AiOut();
        out.problem = problemOf(best, a, mix);
        out.problem.feet.addAll(a.like.feet);
        out.problem.holdsChanged();
        out.note = String.format(Locale.ROOT, "Like \"%s\"%s \u00B7 %d hold%s changed \u00B7 biggest move %.0f cm\nHands: %s.\nChange any hold, then Save.",
                a.like.name, a.likeStep > 0 ? ", a step harder" : a.likeStep < 0 ? ", a step easier" : "",
                bestSwaps, bestSwaps == 1 ? "" : "s", best.crux * Maker.HOLE_CM, best.beta.describe());
        return out;
    }

    /** Asks how the new problem should compare, then makes it. */
    private void likeThis(final Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        if (p.start.isEmpty() || p.end.isEmpty()) {
            toast("It needs a start and a finish to make one like it");
            return;
        }
        new Dlg(this)
                .setTitle("\u2728 More like \"" + p.name + "\"")
                .setItems(new String[]{"About as hard", "A step harder", "A step easier"}, (d, w) -> {
                    AiParams a = new AiParams();
                    a.target = Board.gym ? setup : isMixed() ? "mix2" : setup;
                    a.like = copyOf(p, true);
                    a.likeStep = w == 0 ? 0 : w == 1 ? 1 : -1;
                    a.angle = p.angle == 25 ? 25 : 40;
                    a.grade = Math.max(0, Math.min(Grades.FONT.length - 1, Math.max(0, Grades.rank(p.grade)) + a.likeStep));
                    a.length = 3;
                    a.reach = 6;
                    a.temperature = 1f;
                    a.jugs = Board.jugs;
                    leaveForAi(() -> buildAi(a));
                })
                .show();
    }

    private Problem newAiProblem(AiParams a) {
        Problem p = new Problem();
        p.name = ProblemSetter.name(rnd);
        p.grade = Grades.name(a.grade);
        p.angle = a.angle;
        p.setter = AI_SETTER;
        p.date = today();
        p.mine = true;
        return p;
    }

    /** True if all but one of the problem's holds are one benchmark's holds (or the other way round). */
    private static boolean nearCopy(Problem p, List<java.util.Set<String>> bench) {
        List<String> holds = new ArrayList<>(p.start);
        holds.addAll(p.moves);
        holds.addAll(p.end);
        for (java.util.Set<String> b : bench) {
            if (Math.abs(b.size() - holds.size()) > 1) continue;
            int common = 0;
            for (String h : holds) if (b.contains(h)) common++;
            if (Math.max(b.size(), holds.size()) - common <= 1) return true;
        }
        return false;
    }

    private Problem problemOf(Maker.Made m, AiParams a, boolean mix) {
        Problem p = newAiProblem(a);
        int k = 0;
        for (List<Maker.Spot> l : java.util.Arrays.asList(m.start, m.moves, m.end)) {
            List<String> to = k == 0 ? p.start : k == 1 ? p.moves : p.end;
            for (Maker.Spot s : l) to.add(mix ? Board.canonicalToken(s.set + ":" + s.name()) : Board.canonical(s.name()));
            k++;
        }
        return p;
    }

    // =====================================================================================
    // The tools added in 4.7: which buttons show, the bar that says what is going on, the rest
    // timer, the beta, find by hold and missing holds, lists and circuits.
    // =====================================================================================

    /** The queue, what's lit and the videos: never behind a slow backup. */
    private final ExecutorService live = Executors.newSingleThreadExecutor();
    /** Videos on their way to the backup computer: they can take minutes. */
    private final ExecutorService uploads = Executors.newSingleThreadExecutor();

    // ------------------------------------------------------------ which buttons show
    private static final String[][] TOOLS = {
        {"ai", "\u2728 AI problems, \"more like this\" and \u221E Climb"},
        {"lists", "\u2630 Lists, circuits and sessions"},
        {"queue", "\uD83D\uDC65 Queue and what's lit now (with a backup computer)"},
        {"games", "\uD83C\uDFAE Games: on your own, together, messages, party lights"},
        {"random", "\uD83C\uDFB2 Random pick"},
        {"rest", "\u23F1 Rest timer on the wall"},
        {"beta", "\uD83D\uDD90 Beta: which hand goes where"},
        {"video", "\u25B6 Videos of a problem"},
        {"off", "Lights off"},
    };

    private boolean tool(String id) {
        // The queue lives on the backup computer: without one its buttons would only say so.
        if ("queue".equals(id) && !backupKnown()) return false;
        return prefs.getBoolean("tool_" + id, true);
    }

    private TextView pillHome, pillAi, pillLists, pillQueue, pillGames;
    private View toolRow;
    private LinearLayout modeBox;

    private TextView smallPill(String text, View.OnClickListener l) {
        TextView t = pill(text, false, l);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setPadding(dp(11), dp(5), dp(11), dp(5));
        t.setMinHeight(dp(40));
        t.setMinWidth(dp(48));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(dp(3), dp(1), dp(3), dp(1));
        return t;
    }

    /** What you can do with the open problem, in a row that scrolls sideways. */
    private View buildToolRow() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBaselineAligned(false);
        r.setPadding(dp(4), 0, dp(4), 0);
        if (tool("rest")) r.addView(smallPill("\u23F1 Rest", v -> askRest()));
        if (tool("beta")) r.addView(smallPill("\uD83D\uDD90 Beta", v -> showBeta(current)));
        if (tool("video")) r.addView(smallPill("\u25B6 Video", v -> showVideos(current)));
        if (tool("queue")) r.addView(smallPill("+ Queue", v -> queueAdd(current)));
        if (tool("lists")) r.addView(smallPill("+ List", v -> addToList(current)));
        if (tool("ai")) r.addView(smallPill(phone ? "\u2728 Like" : "\u2728 Like this", v -> likeThis(current)));
        if (phone) {
            // A phone: the buttons share the width, so none is out of sight.
            r.setPadding(dp(2), 0, dp(2), 0);
            for (int i = 0; i < r.getChildCount(); i++) {
                TextView b = (TextView) r.getChildAt(i);
                b.setPadding(dp(1), dp(5), dp(1), dp(5));
                b.setMinWidth(0);
                b.setMaxLines(1);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, screenW < 340 ? 11.5f : 12.5f);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(dp(2), dp(1), dp(2), dp(1));
                b.setLayoutParams(lp);
            }
            r.setTag(r.getChildCount());
            return r;
        }
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(dp(28));
        // In the middle over the board where they all fit.
        r.setGravity(Gravity.CENTER);
        hs.setFillViewport(true);
        hs.addView(r);
        hs.setTag(r.getChildCount());
        return hs;
    }

    private void updateToolRow() {
        if (toolRow == null) return;
        boolean any = toolRow.getTag() instanceof Integer && (Integer) toolRow.getTag() > 0;
        boolean on = any && current != null && !editing && picking == 0 && messageText == null;
        toolRow.setVisibility(on && columns != 1 ? View.VISIBLE : View.GONE);
        for (View v : colTools) v.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    /** One line of the bar under the problem's name: what is going on, and its buttons. */
    private LinearLayout modeRow(CharSequence text, Object... buttons) {
        // Buttons that leave the words no room of their own go under them.
        float room = twoPane ? screenW * 0.32f : screenW, wide = 25;
        for (int i = 0; i + 1 < buttons.length; i += 2) wide += Math.max(48, 7.3f * ((String) buttons[i]).length() + 22) + 6;
        return modeRow((phone && buttons.length >= 8) || ((phone || (twoPane && !compact)) && buttons.length > 2 && room - wide < 140), text, buttons);
    }

    /** @param stack the words above and the buttons below, where there are too many for one line */
    private LinearLayout modeRow(boolean stack, CharSequence text, Object... buttons) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundColor(Color.rgb(255, 243, 205));
        r.setPadding(dp(10), dp(2), dp(4), dp(2));
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.rgb(70, 50, 0));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 13 : 14);
        LinearLayout to = r;
        if (stack) {
            // Too many buttons to share the width with the words: words above, buttons below.
            r.setOrientation(LinearLayout.VERTICAL);
            r.addView(t, new LinearLayout.LayoutParams(-1, -2));
            to = new LinearLayout(this);
            to.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            to.setBaselineAligned(false);
            r.addView(to, new LinearLayout.LayoutParams(-1, -2));
        } else {
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        for (int i = 0; i + 1 < buttons.length; i += 2) {
            final Runnable run = (Runnable) buttons[i + 1];
            TextView b = smallPill((String) buttons[i], v -> run.run());
            b.setTypeface(Typeface.DEFAULT_BOLD);
            // The one that ends things stands a little apart from the ones tapped often.
            if ("\u2715".equals(buttons[i]) && i > 0) ((LinearLayout.LayoutParams) b.getLayoutParams()).leftMargin = dp(14);
            to.addView(b);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(1);
        r.setLayoutParams(lp);
        return r;
    }

    /** Builds the bar again from what is going on. */
    /** A box shared with other phones is let go between messages: not while a timer or a test runs on it in sight. */
    private void holdBoxes() {
        boolean keep = inSight && (restEnd[0] != 0 || restEnd[1] != 0 || lightTest != 0 || (picking == 4 && endStage < 4)
                || (picking == 6 && raceStage < 3) || picking == 7 || wallIsDark);
        linkA.setHold(keep);
        linkG.setHold(keep);
    }

    /**
     * How wide the rest timer is on the wall: one column unless another width was chosen. (Up to
     * 4.14 it took a whole side of the wall with the Pi; that choice was kept under another name,
     * "restSize", and is left alone, so everyone starts with the one column.)
     */
    private int restSize() {
        return clamp(prefs.getInt("restCols", 0), REST_SIZES.length);
    }

    private void showModes() {
        holdBoxes();
        if (modeBox == null) return;
        modeBox.removeAllViews();
        restLabel[0] = restLabel[1] = null;
        if (picking == 1) {
            modeBox.addView(modeRow("Find by hold \u00B7 tap the holds a problem must have \u00B7 " + holdFilter.size() + " picked \u00B7 "
                    + NumberFormat.getInstance().format(shown.size()) + " problems", "Clear", (Runnable) () -> {
                        holdFilter.clear();
                        pickChanged();
                    }, pages ? "Show them" : "Done", (Runnable) () -> endPick(true)));
        } else if (picking == 2) {
            modeBox.addView(modeRow("Missing holds \u00B7 " + missingCount() + " marked \u00B7 tap a hold that is lost or broken "
                    + "(again when it's back). Other people's problems that need one are hidden.", "Clear all", (Runnable) () -> {
                        for (String set : isMixed() ? Board.WALL_SETS : new String[]{setup}) {
                            Board.setMissing(set, new java.util.HashSet<String>());
                        }
                        pickChanged();
                    }, "Done", (Runnable) () -> endPick(false)));
        } else if (picking == 3) {
            showAddOnBar();
        } else if (picking == 4) {
            showEndlessBar();
        } else if (picking == 5) {
            showRouteBar();
        } else if (picking == 6) {
            showRaceBar();
        } else if (picking == 7) {
            showPointBar();
        } else if (picking == 8) {
            showTapBar();
        } else if (!fList.isEmpty() && circuit == null) {
            modeBox.addView(modeRow("List \u00B7 " + fList + " \u00B7 " + shown.size() + (shown.size() == 1 ? " problem" : " problems"),
                    "All problems", (Runnable) () -> showList("")));
        } else if (!holdFilter.isEmpty() && fList.isEmpty()) {
            modeBox.addView(modeRow("The list shows only problems with the " + holdFilter.size()
                    + (holdFilter.size() == 1 ? " hold" : " holds") + " you picked", "Change", (Runnable) () -> startPick(1),
                    "\u2715", (Runnable) () -> {
                        holdFilter.clear();
                        refilterNow();
                    }));
        }
        if (elim != null && current == elim.shown && picking == 0 && !editing) showElimBar();
        if (play != null && picking == 0 && !editing) play.bar();
        if (circuit != null) {
            int at = current == null ? -1 : shown.indexOf(current);
            modeBox.addView(modeRow("Circuit \u00B7 " + circuit + " \u00B7 " + (at < 0 ? "pick a problem" : (at + 1) + " of " + shown.size()),
                    at >= shown.size() - 1 ? "Finish" : "Done, next \u25B6", (Runnable) this::circuitNext, "\u2715", (Runnable) () -> new Dlg(this)
                            .setMessage("Stop the circuit? Starting it again begins at the first problem.")
                            .setPositiveButton("Stop it", (d, w) -> stopCircuit())
                            .setNegativeButton("Keep going", null)
                            .show()));
        }
        if (betaEdit != null) {
            // Writing your own: the words say the step added last.
            UserBeta.Shown es = betaEdit.show(betaFor() == null ? new ArrayList<String>() : betaFor().start, this::holdName);
            String t = es.text.isEmpty() ? "Your beta \u00B7 tap the holds in the order your hands take them"
                    : es.text.get(es.text.size() - 1) + (phone ? "" : " \u00B7 tap the next hold");
            modeBox.addView(modeRow(phone || twoPane, t, "Undo", (Runnable) this::betaUndo, "L\u2194R", (Runnable) this::betaFlip,
                    "More", (Runnable) this::betaMore, "Save", (Runnable) this::betaSave, "\u2715", (Runnable) this::betaLeaveEdit));
        } else if (betaMoves != null) {
            String t;
            if (betaAt >= 0) {
                t = betaMoves.get(betaAt).text;
            } else if (betaMoves.isEmpty()) {
                t = "No beta worked out for this one \u00B7 Edit writes your own";
            } else if (betaMine) {
                t = "Your beta \u00B7 " + betaCount + " moves" + (betaOwn == null || betaOwn.note.isEmpty() ? "" : " \u00B7 " + betaOwn.note);
            } else {
                t = "Beta \u00B7 " + betaCount + " moves" + (phone ? "" : " \u00B7 \"move \u25B6\" lights them one at a time");
            }
            // A phone keeps the short names, so the four buttons and the words share one line.
            modeBox.addView(modeRow(false, t, phone ? "\u25C0" : "\u25C0 move", (Runnable) () -> betaStep(-1),
                    phone ? "\u25B6" : "move \u25B6", (Runnable) () -> betaStep(1),
                    "Edit", (Runnable) this::betaStartEdit, "\u2715", (Runnable) this::closeBeta));
        }
        // Two timers share one row where there is the width for it.
        LinearLayout pair = null;
        if (restEnd[0] != 0 && restEnd[1] != 0 && (twoPane ? screenW / 2 : screenW) >= 560) {
            pair = new LinearLayout(this);
            modeBox.addView(pair, new LinearLayout.LayoutParams(-1, -2));
        }
        // Side by side in a narrow row: the colour of the words says which timer it is.
        restBrief = pair != null && (twoPane ? screenW / 2 : screenW) < 680;
        for (int i = 0; i < 2; i++) {
            if (restEnd[i] == 0) continue;
            final int slot = i;
            LinearLayout r = modeRow(restText(i, (int) ((restEnd[i] - SystemClock.uptimeMillis() + 999) / 1000)),
                    "+30 s", (Runnable) () -> {
                        restEnd[slot] += 30000;
                        restTotal[slot] += 30000;
                    }, "\u2715", (Runnable) () -> stopRest(slot));
            restLabel[i] = (TextView) r.getChildAt(0);
            restLabel[i].setTextColor(i == 0 ? Color.rgb(0, 110, 30) : Color.rgb(20, 70, 200));
            restLabel[i].setTypeface(Typeface.DEFAULT_BOLD);
            if (!phone) restLabel[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, pair != null || twoPane ? 18 : 20);
            restSaid[i] = -1;
            if (pair != null) pair.addView(r, new LinearLayout.LayoutParams(0, -1, 1));
            else modeBox.addView(r);
        }
        if (lightTest != 0) {
            modeBox.addView(modeRow("Light test \u00B7 " + (lightTest == 1 ? "every light" : "column " + (char) ('A' + lightTestCol % Board.COLS)
                    + (isMixed() ? " of Moonboard " + (lightTestCol < Board.COLS ? "A" : "B") : ""))
                    + " in " + new String[]{"green", "blue", "red"}[lightTestColour] + ". A light that stays dark is broken.",
                    "Colour", (Runnable) () -> {
                        lightTestColour = (lightTestColour + 1) % 3;
                        lightTestFrame();
                    }, "\u2715", (Runnable) this::stopLightTest));
        }
        updateToolRow();
        fitModes();
        if (wideShort && !editing && actionRow != null) {
            int v = modeBox.getChildCount() > 0 && !menuAsked ? View.GONE : View.VISIBLE;
            if (searchRow != search) searchRow.setVisibility(v);
            actionRow.setVisibility(v);
        }
    }

    /** A tablet upright: the list gives up the room the bar takes, so the board keeps its size. */
    private void fitModes() {
        fitModesNow();
        // Once more when the bar has its new height.
        if (modeBox != null) modeBox.post(this::fitModesNow);
    }

    private void fitModesNow() {
        if (destroyed || modeBox == null || boardPane == null || body == null || pages || twoPane || editing || listOnly) return;
        if (!(boardPane.getLayoutParams() instanceof LinearLayout.LayoutParams)) return;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) boardPane.getLayoutParams();
        if (lp.height != 0) return;
        float base = isMixed() ? 2.8f : 2.2f, part = base / (base + 1);
        int bar = modeBox.getChildCount() == 0 ? 0 : modeBox.getHeight(), room = body.getHeight();
        if (bar > 0 && room > 0) part = Math.min(0.86f, part * (room + bar) / room);
        else if (modeBox.getChildCount() > 0) part = Math.min(0.86f, part / (1 - 0.07f * Math.min(4, modeBox.getChildCount())));
        float w = part / (1 - part);
        if (Math.abs(lp.weight - w) > 0.01f) {
            lp.weight = w;
            boardPane.setLayoutParams(lp);
        }
    }

    /** Out of whatever is going on that a new task (the editor, the AI, another board) can't share the board with. */
    private void endModes() {
        elim = null;
        if (play != null && !play.keeps()) endPlay();
        if (picking != 0) endPick(false);
        closeBeta();
        stopCircuit();
        stopLightTest();
    }

    // ------------------------------------------------- a frame on the wall for now
    // The rest timer's bar, one move of the beta, the light test: shown without replacing the
    // problem the wall comes back to. A box that is busy or was let go gets it a moment later.

    private final Map<BleLink, String> overlayWant = new HashMap<>(), overlaySent = new HashMap<>();
    private final Runnable overlayPump = this::pumpOverlay;

    private void overlay(BleLink l, String message) {
        overlayWant.put(l, message);
        pumpOverlay();
    }

    private void pumpOverlay() {
        main.removeCallbacks(overlayPump);
        if (touring) return;
        boolean again = false;
        for (Map.Entry<BleLink, String> e : overlayWant.entrySet()) {
            BleLink l = e.getKey();
            // Sent again whenever the box was given the plain problem since.
            String key = l.sendCount() + "@" + e.getValue();
            if (key.equals(overlaySent.get(l)) || !l.isSet()) continue;
            if (l.sendOnce(e.getValue())) overlaySent.put(l, key);
            else again = true;
        }
        if (again) main.postDelayed(overlayPump, 300);
    }

    /** A message or the party lights get the wall to themselves. */
    private void wallForShow() {
        if (resting()) toast("Rest timers stopped: the wall is busy with the show");
        stopRest(-1);
        stopLightTest();
        if (betaAt >= 0) betaStep(-1 - betaAt);
    }

    /** @param restore put the problem back on the wall */
    private void endOverlay(boolean restore) {
        main.removeCallbacks(overlayPump);
        List<BleLink> had = new ArrayList<>(overlayWant.keySet());
        overlayWant.clear();
        overlaySent.clear();
        if (!restore) return;
        for (BleLink l : had) {
            // Nothing to come back to: lights off (this also wakes a box that was let go).
            if (l.lastMessage() == null) l.send("l##");
            else restoreWhenIdle(l, 0);
        }
    }

    /** What each LED box gets to show a problem. */
    private Map<BleLink, String> frames(Problem p) {
        Map<BleLink, String> m = new LinkedHashMap<>();
        if (Board.gym) {
            m.put(linkG, p.ledMessage('G', setup, ledFlags(true)));
        } else if (isMixed()) {
            m.put(linkA, p.ledMessage('A', setup, ""));
            m.put(linkB, p.ledMessage('B', setup, ""));
        } else {
            char side = Board.side(setup);
            m.put(link(side), p.ledMessage(side, setup, ""));
        }
        return m;
    }

    // ------------------------------------------------------------------ rest timers
    // Two of them, one for each climber: green on the left of the wall and blue on the right.
    // A timer lights up its side and runs down from the top, one light at a time; a hold of the
    // problem under it shows again once the timer has passed. Last light out: climb.

    private static final String[] REST_NAME = {"Climber 1 \u00B7 green", "Climber 2 \u00B7 blue"};
    private static final char[] REST_MARK = {'S', 'P'};
    private final long[] restEnd = new long[2], restTotal = new long[2];
    private final int[] restSaid = {-1, -1};
    private final TextView[] restLabel = new TextView[2];
    private final Runnable restTick = this::restTick;

    private boolean resting() {
        return restEnd[0] > 0 || restEnd[1] > 0;
    }

    private boolean restBrief;

    private String restText(int slot, int seconds) {
        String name = REST_NAME[slot];
        if (restBrief && name.indexOf(" \u00B7 ") > 0) name = name.substring(0, name.indexOf(" \u00B7 "));
        return String.format(Locale.ROOT, "\u23F1 %s \u00B7 %d:%02d", name, Math.max(0, seconds) / 60, Math.max(0, seconds) % 60);
    }

    private void askRest() {
        final int[] secs = {30, 60, 90, 120, 180, 240, 300, 480};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), 0);
        final android.widget.RadioGroup who = new android.widget.RadioGroup(this);
        for (int i = 0; i < 2; i++) {
            android.widget.RadioButton rb = new android.widget.RadioButton(this);
            rb.setId(i + 1);
            rb.setText(REST_NAME[i] + (i == 0 ? ", left side" : ", right side") + (restEnd[i] > 0 ? "  (running: starts again)" : ""));
            who.addView(rb);
        }
        who.check(restEnd[0] > 0 && restEnd[1] == 0 ? 2 : 1);
        box.addView(who);
        TextView note = new TextView(this);
        note.setText("The timer is one column of lights at the edge of the wall, clear of the problem where it can be. It "
                + "runs down from the top, one light at a time. When the last light goes out: climb! Two timers at "
                + "once take one edge each. \"On the wall\" makes it wider if you want.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setPadding(dp(4), dp(4), dp(4), dp(4));
        box.addView(note);
        final Spinner sizes = spinner(REST_SIZES, restSize());
        LinearLayout sr = row();
        sr.addView(label("On the wall"));
        sr.addView(sizes, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(sr);
        final AlertDialog[] dialog = new AlertDialog[1];
        int last = prefs.getInt("restSeconds", 180);
        TextView go = label("Tap a time to start");
        go.setPadding(dp(4), dp(8), dp(4), dp(2));
        box.addView(go);
        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER);
            for (int c = 0; c < 4; c++) {
                final int s = secs[r * 4 + c];
                TextView b = pill(s < 60 ? s + " s" : s % 60 == 0 ? s / 60 + " min" : s / 60 + "\u00BD min", s == last, v -> {
                    dialog[0].dismiss();
                    prefs.edit().putInt("restSeconds", s).putInt("restCols", sizes.getSelectedItemPosition()).apply();
                    startRest(who.getCheckedRadioButtonId() == 2 ? 1 : 0, s);
                });
                b.setPadding(dp(4), dp(10), dp(4), dp(10));
                b.setMaxLines(1);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                line.addView(b, lp);
            }
            box.addView(line);
        }
        dialog[0] = new Dlg(this)
                .setTitle("\u23F1 Rest timer on the wall")
                .setView(scroll(box))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startRest(int slot, int seconds) {
        stopMessage(true);
        main.removeCallbacks(partyTick);
        partyEnd = 0;
        stopLightTest();
        if (betaAt >= 0) betaStep(-1 - betaAt);        // the beta keeps its numbers; the wall shows the timers
        restTotal[slot] = seconds * 1000L;
        restEnd[slot] = SystemClock.uptimeMillis() + restTotal[slot];
        restSaid[slot] = -1;
        boolean any = false;
        for (BleLink l : messageLinks()) {
            l.wake();
            any |= l.isSet();
        }
        if (!any && !touring) toast("No board connected: the timer runs here only");
        showModes();
        main.removeCallbacks(restTick);
        main.post(restTick);
    }

    private static final String[] REST_SIZES = {"One column", "Three columns", "A whole side of the wall"};

    /** The lights a problem message turns on: light number -> its colour letter. */
    private static Map<Integer, Character> litBy(String message) {
        Map<Integer, Character> lit = new LinkedHashMap<>();
        if (message == null) return lit;
        int a = message.indexOf("l#"), b = message.lastIndexOf('#');
        if (a < 0 || b <= a + 2) return lit;
        for (String t : message.substring(a + 2, b).split(",")) {
            try {
                lit.put(Integer.parseInt(t.substring(1)), t.charAt(0));
            } catch (RuntimeException e) {
                // not a light
            }
        }
        return lit;
    }

    /**
     * Where a timer's lights go: {first column, width}, counted across the wall's boards.
     *
     * @param from,to the half of the wall that is this timer's (columns from..to-1)
     * @param most    the widest it may be
     * @param whole   take the whole half, over the problem's lights too (they come back as the timer runs down)
     * @param busy    how many of the problem's lights each column has
     * @param left    keep to the left edge when there is a choice (or else the right)
     */
    private static int[] restPlace(int from, int to, int most, boolean whole, int[] busy, boolean left) {
        if (whole) return new int[]{from, to - from};
        // The widest run of columns the problem leaves free, nearest the outer edge.
        int best = -1, bestW = 0;
        for (int c = from; c < to; c++) {
            int w = 0;
            while (c + w < to && w < most && busy[c + w] == 0) w++;
            if (w > bestW || (w == bestW && w > 0 && !left)) {
                best = c;
                bestW = w;
            }
        }
        if (bestW > 0) return new int[]{!left ? Math.min(best, to - bestW) : best, bestW};
        // No free column: the one with the fewest of the problem's lights.
        int c0 = from;
        for (int c = from; c < to; c++) if (busy[c] < busy[c0] || (busy[c] == busy[c0] && !left)) c0 = c;
        return new int[]{c0, 1};
    }

    private void restTick() {
        if (!resting() || destroyed) return;
        long now = SystemClock.uptimeMillis();
        boolean ended = false;
        for (int i = 0; i < 2; i++) {
            if (restEnd[i] > 0 && restEnd[i] <= now) {
                restEnd[i] = 0;
                restOver(i);
                ended = true;
            }
        }
        if (!resting()) {
            main.removeCallbacks(restTick);
            endOverlay(true);
            showModes();
            return;
        }
        if (ended) showModes();
        BleLink[] ls = messageLinks();
        final int rows = Board.rows(setup), cols = Board.COLS * ls.length, size = restSize();
        // What the problem lights, box by box, and how full each column is.
        List<Map<Integer, Character>> problem = new ArrayList<>();
        int[] busy = new int[cols];
        for (int i = 0; i < ls.length; i++) {
            Map<Integer, Character> lit = litBy(ls[i].lastMessage());
            problem.add(lit);
            for (int led : lit.keySet()) if (led >= 0 && led / rows < Board.COLS) busy[i * Board.COLS + led / rows]++;
        }
        // Climber 1 has the left half of the wall, climber 2 the right. A timer is one column of
        // lights at the outer edge, clear of the problem where it can be; wider only if chosen
        // (one timer alone may then take its whole side).
        final boolean two = restEnd[0] > 0 && restEnd[1] > 0;
        final int half = cols / 2, most = size == 0 ? 1 : size == 1 ? 3 : half;
        List<Map<Integer, Character>> timer = new ArrayList<>();
        for (int i = 0; i < ls.length; i++) timer.add(new HashMap<Integer, Character>());
        for (int t = 0; t < 2; t++) {
            if (restEnd[t] == 0) continue;
            int[] at = restPlace(t == 0 ? 0 : cols - half, t == 0 ? half : cols, most, size == 2 && !two, busy, t == 0);
            // One light goes out at a time, from the top row down: the more lights, the faster.
            long left = restEnd[t] - now;
            int all = at[1] * rows, n = (int) Math.max(1, Math.min(all, (left * all + restTotal[t] - 1) / restTotal[t]));
            for (int k = all - n; k < all; k++) {
                int r = rows - k / at[1], g = at[0] + k % at[1];
                timer.get(g / Board.COLS).put(Board.ledIndex(g % Board.COLS, r, rows), REST_MARK[t]);
            }
            int s = (int) ((left + 999) / 1000);
            if (s != restSaid[t] && restLabel[t] != null) {
                restSaid[t] = s;
                restLabel[t].setText(restText(t, s));
            }
        }
        for (int i = 0; i < ls.length; i++) {
            // The problem's lights that the timer isn't over, then the timer's.
            StringBuilder b = new StringBuilder();
            for (Map.Entry<Integer, Character> e : problem.get(i).entrySet()) {
                if (!timer.get(i).containsKey(e.getKey())) b.append(b.length() == 0 ? "" : ",").append(e.getValue()).append(e.getKey());
            }
            for (Map.Entry<Integer, Character> e : timer.get(i).entrySet()) {
                b.append(b.length() == 0 ? "" : ",").append(e.getValue()).append(e.getKey());
            }
            String base = ls[i].lastMessage();
            int cut = base == null ? -1 : base.indexOf("l#");
            String flags = cut > 0 ? base.substring(0, cut) : cut == 0 ? "" : ledFlags(false);
            overlay(ls[i], b.length() == 0 ? "l##" : flags + "l#" + b + "#");
        }
        main.postDelayed(restTick, 250);
    }

    private void restOver(int slot) {
        try {
            final android.media.ToneGenerator tone = new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 90);
            tone.startTone(slot == 0 ? android.media.ToneGenerator.TONE_PROP_BEEP2 : android.media.ToneGenerator.TONE_PROP_ACK, 700);
            main.postDelayed(tone::release, 1500);
        } catch (RuntimeException e) {
            // no sound, then
        }
        toast(REST_NAME[slot].substring(0, 9) + ": rest over. Go!");
    }

    /** @param slot 0 or 1, or -1 for both */
    private void stopRest(int slot) {
        if (!resting()) return;
        for (int i = 0; i < 2; i++) if (slot < 0 || slot == i) restEnd[i] = 0;
        if (!resting()) {
            main.removeCallbacks(restTick);
            endOverlay(true);
        }
        showModes();
    }

    // ------------------------------------------------------------------- the beta
    // The hand sequence the setter's solver finds (Moves), written on the holds: the number is
    // the order, L or R the hand. Stepping through lights one move at a time on the wall.

    private static final class BetaMove {
        String token, other, text;
        int hand;           // 0 left, 1 right, 2 both
        boolean start;      // it only puts a hand on a starting hold
    }

    private List<BetaMove> betaMoves;
    private Map<String, String> betaLabels;
    private int betaAt = -1, betaCount;
    // The app's own sequence stays at hand while a climber's is shown, and to start an edit from.
    private List<BetaMove> appMoves;
    private Map<String, String> appLabels;
    private int appCount;
    private UserBeta betaApp, betaOwn, betaEdit;    // the app's steps, the climber's saved ones, the ones being written
    private boolean betaMine, betaDirty;            // the climber's is the one shown; the edit has changes
    private String betaSetup;                       // the board the open beta was read for
    private long betaKey;                           // the holds of the problem it was read for
    // An edit that was closed before it was saved waits here, so that nothing typed is lost
    // by picking another problem or switching the lights off. Gone when the app closes.
    private UserBeta betaStash;
    private long betaStashKey;
    private String betaStashSetup;

    /** The problem the beta is for: the one in the editor (a new one, or one the AI has just set), or the open one. */
    private Problem betaFor() {
        return editing ? draft : current;
    }

    /** The beta's own taps are over: in the editor a tap changes the problem again. */
    private void betaTapsOff() {
        if (board == null) return;
        if (editing && draft != null) board.setEditing(true, this::cycleHold);
        else board.setEditing(false, null);
    }

    private void showBeta(final Problem p) {
        if (betaEdit != null) {
            betaLeaveEdit();
            return;
        }
        if (betaMoves != null) {
            closeBeta();
            return;
        }
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        if (p.start.isEmpty() || p.end.isEmpty()) {
            toast("It needs a start and a finish to work out the moves");
            return;
        }
        if (editing && p == draft) readEditor();      // its angle is the one the editor shows
        final boolean mix = isMixed();
        final String boardKey = setup;
        final int angle = p.angle == 25 ? 25 : 40;
        final Problem copy = copyOf(p, true);
        ai.execute(() -> {
            List<BetaMove> moves = null;
            final Map<String, String> labels = new LinkedHashMap<>();
            final UserBeta steps = new UserBeta();
            UserBeta mine = null;
            int count = 0;
            try {
                String[] saved = ProblemStore.loadBetas(this, boardKey).get(copy.holdsKey());
                if (saved != null && !saved[1].isEmpty()) {
                    mine = UserBeta.parse(saved[1], saved[2]);
                    List<String> hands = new ArrayList<>(copy.start);
                    hands.addAll(copy.moves);
                    hands.addAll(copy.end);
                    if (mine.size() == 0 || !mine.fits(hands)) mine = null;
                }
            } catch (Exception e) {
                android.util.Log.w("BoardLights", "own beta", e);
            }
            try {
                holdInfo();
                Map<Moves.Hold, String> tokens = new java.util.IdentityHashMap<>();
                Maker.Made m = madeOf(copy, mix, boardKey, angle, tokens);
                if (m != null && m.beta != null && !m.beta.steps.isEmpty()) {
                    moves = new ArrayList<>();
                    for (Moves.Step s : m.beta.steps) {
                        BetaMove b = new BetaMove();
                        b.token = tokens.get(s.to);
                        b.other = tokens.get(s.other);
                        if (b.token == null) continue;
                        boolean two = s.start && s.to == s.other;
                        b.hand = two ? 2 : s.hand;
                        b.start = s.start;
                        String hand = two ? "both hands" : s.hand == 0 ? "left hand" : "right hand";
                        String lab = two ? "LR" : s.hand == 0 ? "L" : "R";
                        if (s.start) {
                            b.text = "Start \u00B7 " + hand + " on " + s.to.label;
                        } else {
                            count++;
                            lab = count + lab;
                            b.text = "Move " + count + " \u00B7 " + hand + (s.match ? " joins on " : " to ") + s.to.label
                                    + (s.grip == Moves.UNKNOWN || s.grip == Moves.DOWN ? "" : " \u00B7 " + Moves.GRIP[s.grip])
                                    + (s.bare ? " \u00B7 no foot under it" : "") + (s.cross ? " \u00B7 crossing" : "")
                                    + (s.twoGastons ? " \u00B7 both hands on gastons" : "")
                                    + (s.hardSide() ? " \u00B7 its hard side" : "")
                                    + (s.tightMatch() ? " \u00B7 tight for both hands" : "");
                        }
                        String had = labels.get(b.token);
                        labels.put(b.token, had == null ? lab : had + "+" + lab);
                        moves.add(b);
                        if (two) {
                            steps.add(b.token, 0);
                            steps.add(b.token, 1);
                        } else {
                            steps.add(b.token, s.hand);
                        }
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "beta", e);
            }
            final List<BetaMove> got = moves == null ? new ArrayList<BetaMove>() : moves;
            final int n = count;
            final UserBeta own = mine;
            main.post(() -> {
                if (destroyed || betaFor() != p || picking != 0 || betaMoves != null || p.holdsKey() != copy.holdsKey()) return;
                if (got.isEmpty() && own == null) toast("Can't work out the moves for this one. Edit writes your own.");
                appMoves = got;
                appLabels = labels;
                appCount = n;
                betaApp = steps;
                betaOwn = own;
                betaSetup = boardKey;
                betaKey = p.holdsKey();
                betaAt = -1;
                useBeta(own != null);
            });
        });
    }

    /** The beta belongs to the problem it was opened for: when that is gone or has other holds, it closes. */
    private boolean betaGone() {
        if (betaMoves == null) return false;
        Problem p = betaFor();
        if (p != null && p.holdsKey() == betaKey) return false;
        closeBeta();
        return true;
    }

    /** What a hold is called in the words: "F12", or with its set on the mixed wall. */
    private String holdName(String token) {
        return token.indexOf(':') < 0 ? token : Board.setOf(token, "") + " " + Board.holdOf(token);
    }

    /** Shows the climber's own sequence, or the app's. */
    private void useBeta(boolean mine) {
        final Problem of = betaFor();
        if (of == null || appMoves == null) return;
        if (mine && betaOwn != null) {
            UserBeta.Shown s = betaOwn.show(of.start, this::holdName);
            List<BetaMove> l = new ArrayList<>();
            for (int i = 0; i < s.token.size(); i++) {
                BetaMove b = new BetaMove();
                b.token = s.token.get(i);
                b.other = s.other.get(i);
                b.text = s.text.get(i);
                b.hand = s.hand.get(i);
                b.start = i < s.starts;
                l.add(b);
            }
            betaMoves = l;
            betaLabels = s.labels;
            betaCount = s.count;
            betaMine = true;
        } else {
            betaMoves = appMoves;
            betaLabels = appLabels;
            betaCount = appCount;
            betaMine = false;
        }
        betaAt = -1;
        board.setBeta(betaLabels, null);
        coachClimb();
        showModes();
    }

    // Writing your own: tap the holds in the order the hands take them. The hands take turns;
    // "L<->R" gives the last step to the other hand, and tapping a hold twice in a row brings
    // the second hand onto it.

    private void betaStartEdit() {
        if (betaMoves == null || betaEdit != null || touring || betaGone()) return;
        if (betaAt >= 0) betaStep(-1 - betaAt);        // the wall goes back to the whole problem
        if (betaStash != null && betaStashKey == betaKey && betaStashSetup != null && betaStashSetup.equals(betaSetup)) {
            // What was being written when the beta was closed comes back.
            betaEdit = betaStash;
            betaDirty = true;
            toast("Your unsaved changes are back. Save keeps them.");
        } else {
            UserBeta from = betaMine && betaOwn != null ? betaOwn : betaApp;
            betaEdit = from == null ? new UserBeta() : from.copy();
            if (!betaMine) betaEdit.note = "";
            betaDirty = false;
        }
        betaStash = null;
        board.setEditing(true, this::betaTap);
        board.setClimber(null, null, null, 0);       // the holds must be seen and tapped
        betaEditShow();
    }

    /** The board as the edit stands: every step written on its hold, the last one standing out. */
    private void betaEditShow() {
        final Problem of = betaFor();
        if (betaEdit == null || of == null) return;
        UserBeta.Shown s = betaEdit.show(of.start, this::holdName);
        java.util.Set<String> focus = null;
        int n = s.token.size();
        if (n > 0) {
            focus = new java.util.HashSet<>();
            focus.add(s.token.get(n - 1));
            if (s.other.get(n - 1) != null) focus.add(s.other.get(n - 1));
        }
        board.setBeta(s.labels, focus);
        showModes();
    }

    private void betaTap(String token) {
        if (betaEdit == null || betaGone()) return;
        final Problem current = betaFor();
        if (!current.start.contains(token) && !current.moves.contains(token) && !current.end.contains(token)) {
            toast(current.feet.contains(token) ? "That one is for the feet" : "That hold isn't part of this problem");
            return;
        }
        if (betaEdit.size() >= UserBeta.MAX_STEPS) {
            toast("That's as many moves as a beta can have");
            return;
        }
        int hand = betaEdit.nextHand();
        if (betaEdit.size() == 0 && current.start.size() > 1 && current.start.contains(token)) {
            // The first hand on a start hold: the right hand if another start hold is to its left.
            for (String o : current.start) if (holdX(o) < holdX(token)) hand = 1;
        }
        betaEdit.add(token, hand);
        betaDirty = true;
        betaEditShow();
    }

    /** How far right a hold is, across both boards of the mixed wall. */
    private static float holdX(String token) {
        String set = Board.setOf(token, "");
        float x = Board.col(Board.holdOf(token));
        if (!set.isEmpty()) x += (Board.side(set) == 'B' ? Board.COLS + Board.gap() : 0) + Board.shiftX(set);
        return x;
    }

    private void betaUndo() {
        if (betaEdit == null) return;
        if (betaEdit.size() == 0) {
            toast("Nothing to undo");
            return;
        }
        betaEdit.removeLast();
        betaDirty = true;
        betaEditShow();
    }

    private void betaFlip() {
        if (betaEdit == null) return;
        if (betaEdit.size() == 0) {
            toast("Tap a hold first");
            return;
        }
        betaEdit.flipLast();
        betaDirty = true;
        betaEditShow();
    }

    private void betaMore() {
        if (betaEdit == null) return;
        final List<String> names = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        names.add(betaEdit.note.isEmpty() ? "Add a note (a heel hook, a drop knee ...)" : "Change the note");
        acts.add(this::betaNote);
        names.add("Start over: take every move off");
        acts.add(() -> {
            if (betaEdit == null) return;
            String note = betaEdit.note;
            betaEdit = new UserBeta();
            betaEdit.note = note;
            betaDirty = true;
            betaEditShow();
        });
        if (betaApp != null && betaApp.size() > 0) {
            names.add("Start from the app's beta");
            acts.add(() -> {
                if (betaEdit == null) return;
                String note = betaEdit.note;
                betaEdit = betaApp.copy();
                betaEdit.note = note;
                betaDirty = true;
                betaEditShow();
            });
        }
        if (betaOwn != null) {
            names.add("Delete my beta and show the app's again");
            acts.add(() -> new Dlg(this)
                    .setMessage("Delete your beta for this problem? The app's own comes back.")
                    .setPositiveButton("Delete it", (d, w) -> betaDelete())
                    .setNegativeButton("Keep it", null)
                    .show());
        }
        new Dlg(this)
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    private void betaNote() {
        if (betaEdit == null) return;
        final android.widget.EditText in = new android.widget.EditText(this);
        in.setSingleLine(true);
        in.setText(betaEdit.note);
        in.setHint("Heel hook on move 3, drop knee to finish ...");
        in.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(UserBeta.MAX_NOTE)});
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(dp(20), dp(4), dp(20), 0);
        box.addView(in);
        new Dlg(this)
                .setTitle("A note for this problem")
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    if (betaEdit == null) return;
                    String note = UserBeta.cleanNote(in.getText().toString());
                    if (!note.equals(betaEdit.note)) betaDirty = true;
                    betaEdit.note = note;
                    showModes();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void betaSave() {
        if (betaEdit == null || betaGone()) return;
        if (betaEdit.size() == 0) {
            toast("Tap the holds first, in the order your hands take them");
            return;
        }
        try {
            ProblemStore.saveBeta(this, betaSetup == null ? setup : betaSetup, betaKey, betaEdit.text(), betaEdit.note);
        } catch (Exception e) {
            toast("Could not save your beta: " + e.getMessage());
            return;
        }
        betaOwn = betaEdit;
        betaEdit = null;
        betaStash = null;
        betaDirty = false;
        betaTapsOff();
        useBeta(true);
        toast("Your beta is saved on this " + (phone ? "phone" : "tablet"));
    }

    private void betaDelete() {
        if (betaMoves == null || betaGone()) return;
        try {
            ProblemStore.saveBeta(this, betaSetup == null ? setup : betaSetup, betaKey, "", "");
        } catch (Exception e) {
            toast("Could not delete it: " + e.getMessage());
            return;
        }
        betaOwn = null;
        betaEdit = null;
        betaStash = null;
        betaDirty = false;
        betaTapsOff();
        useBeta(false);
    }

    /** Out of the edit, back to the beta as it was; asks first when something was changed. */
    private void betaLeaveEdit() {
        if (betaEdit == null) return;
        if (betaDirty) {
            new Dlg(this)
                    .setMessage("Leave without saving your changes to the beta?")
                    .setPositiveButton("Leave", (d, w) -> {
                        betaDirty = false;
                        betaLeaveEdit();
                    })
                    .setNegativeButton("Keep editing", null)
                    .show();
            return;
        }
        betaEdit = null;
        if (board != null) {
            betaTapsOff();
            board.setBeta(betaLabels, null);
            coachClimb();
        }
        showModes();
    }

    private void betaStep(int by) {
        if (betaMoves == null || betaGone()) return;
        int to = Math.max(-1, Math.min(betaMoves.size() - 1, betaAt + by));
        if (to == betaAt) return;
        betaAt = to;
        board.climbStep(to);
        if (to < 0) {
            board.setBeta(betaLabels, null);
            if (!resting()) endOverlay(true);
        } else {
            BetaMove b = betaMoves.get(to);
            java.util.Set<String> focus = new java.util.HashSet<>();
            focus.add(b.token);
            if (b.other != null) focus.add(b.other);
            board.setBeta(betaLabels, focus);
            final Problem current = betaFor();
            if (!resting() && current != null && !touring) {
                // Only the holds the hands are on, each in its own colour.
                Problem sub = new Problem();
                sub.angle = current.angle;
                for (String t : current.start) if (focus.contains(t)) sub.start.add(t);
                for (String t : current.moves) if (focus.contains(t)) sub.moves.add(t);
                for (String t : current.end) if (focus.contains(t)) sub.end.add(t);
                for (Map.Entry<BleLink, String> e : frames(sub).entrySet()) overlay(e.getKey(), e.getValue());
            }
        }
        showModes();
    }

    private void closeBeta() {
        if (betaMoves == null) return;
        boolean onWall = betaAt >= 0 && !resting();
        if (betaEdit != null && board != null) betaTapsOff();
        final Problem current = betaFor();
        if (betaEdit != null && betaDirty && current != null && current.holdsKey() == betaKey
                && (betaEdit.size() > 0 || !betaEdit.note.isEmpty())) {
            betaStash = betaEdit;
            betaStashKey = betaKey;
            betaStashSetup = betaSetup;
            toast("Your beta isn't saved yet. Open Beta and Edit on this problem to carry on.");
        }
        betaEdit = null;
        betaDirty = false;
        betaMoves = appMoves = null;
        betaLabels = appLabels = null;
        betaApp = betaOwn = null;
        betaMine = false;
        betaAt = -1;
        if (board != null) board.setBeta(null, null);
        if (onWall) endOverlay(true);
        showModes();
    }

    // ---------------------------------------------- tapping holds that aren't a problem
    // Find by hold (1): the list shows only problems that have every hold picked.
    // Missing holds (2): a hold that is lost or broken; problems that need it are hidden.
    // The add-on game (3) is further down.

    private int picking;
    private boolean pickFromList;       // the mode was started from the list: leaving it goes back there
    private final List<String> holdFilter = new ArrayList<>();
    private final Problem pickShown = new Problem();

    private void startPick(final int mode) {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        leaveDraft(() -> {
            if (mode >= 3 && mode != 8) endPlay();      // a game of its own
            endModes();
            stopMessage(true);
            picking = mode;
            if (mode == 4) endlessBegin();
            if (mode == 6) raceBegin();
            updateLegend();
            fillPick();
            board.setBeta(null, null);
            board.setProblem(pickShown, setup);
            board.setEditing(true, this::pickTap);
            pickFromList = (pages && !showingProblem) || listOnly;
            if (pickFromList) {
                showingProblem = true;
                listOnly = false;
            }
            arrangeBody();
            infoText.setText(pickTitle(mode));
            showModes();
            if (mode == 4) endlessDraw(true);
            if (mode == 5) routeDraw();
            if (mode == 6) raceDraw(true);
            if (mode == 7) pointChanged();
            if (mode == 8) tapChanged();
        });
    }

    private String pickTitle(int mode) {
        return mode == 1 ? "Find by hold" : mode == 2 ? "Missing holds" : mode == 4 ? "Endless route" : mode == 5 ? "Your \u221E climb"
                : mode == 6 ? "Endurance duel" : mode == 7 ? "Pointer" : mode == 8 ? "Set one by tapping" : addOnSimon ? "Simon" : "Add-on";
    }

    /** Holds marked as missing on the board (or wall) on screen. */
    private int missingCount() {
        int n = 0;
        for (String set : isMixed() ? Board.WALL_SETS : new String[]{setup}) n += Board.missing(set).size();
        return n;
    }

    private void fillPick() {
        pickShown.start.clear();
        pickShown.moves.clear();
        pickShown.end.clear();
        pickShown.feet.clear();
        if (picking == 1) {
            pickShown.moves.addAll(holdFilter);
        } else if (picking == 2) {
            for (String set : isMixed() ? Board.WALL_SETS : new String[]{setup}) {
                for (String h : Board.missing(set)) pickShown.feet.add(isMixed() ? Board.canonicalToken(set + ":" + h) : h);
            }
        } else if (picking == 3) {
            int n = addOnHolds.size();
            for (int i = 0; i < n; i++) (i < Math.min(2, n - 1) ? pickShown.start : i == n - 1 ? pickShown.end : pickShown.moves).add(addOnHolds.get(i));
        } else if (picking == 4) {
            // The holds lit now, hands and feet alike: one kind of light for all of them.
            for (Endless.Lit l : endLit) {
                String t = l.token != null ? l.token : endToken(l.spot);
                if (!pickShown.moves.contains(t)) pickShown.moves.add(t);
            }
        } else if (picking == 5) {
            // The ten moves on screen; hold 1 in the colour of a start hold.
            for (int i = routeFrom, n = Math.min(routeHolds.size(), routeFrom + ROUTE_SHOWN); i < n; i++) {
                String t = routeHolds.get(i);
                if (pickShown.start.contains(t) || pickShown.moves.contains(t)) continue;
                (i == 0 ? pickShown.start : pickShown.moves).add(t);
            }
        } else if (picking == 6) {
            // Both climbers' holds, hands and feet alike.
            for (Endless.Lit l : raceLit) {
                if (l.spot == null) continue;
                String t = endToken(l.spot);
                if (!pickShown.moves.contains(t)) pickShown.moves.add(t);
            }
        } else if (picking == 7) {
            // The last few moves; the newest in the colour of a start hold.
            int n = pointHolds.size();
            for (int i = Math.max(0, n - pointLit); i < n; i++) (i == n - 1 ? pickShown.start : pickShown.moves).add(pointHolds.get(i));
        } else if (picking == 8) {
            int n = tapHolds.size();
            for (int i = 0; i < n; i++) (i < Math.min(2, n - 1) ? pickShown.start : i == n - 1 ? pickShown.end : pickShown.moves).add(tapHolds.get(i));
        }
        pickShown.holdsChanged();
    }

    private void pickTap(String token) {
        if (picking == 1) {
            if (!holdFilter.remove(token)) holdFilter.add(token);
            pickChanged();
        } else if (picking == 2) {
            String set = Board.setOf(token, setup), hold = Board.holdOf(token);
            java.util.Set<String> m = new java.util.HashSet<>(Board.missing(set));
            if (!m.remove(hold)) m.add(hold);
            Board.setMissing(set, m);
            pickChanged();
        } else if (picking == 3) {
            addOnTap(token);
        } else if (picking == 5) {
            routeAdd(token);
        } else if (picking == 7) {
            pointTap(token);
        } else if (picking == 8) {
            tapTap(token);
        }
    }

    private void pickChanged() {
        fillPick();
        board.invalidate();
        showModes();
        main.removeCallbacks(refilter);
        main.postDelayed(refilter, 200);
    }

    /** @param toList on a phone, go and look at the list */
    private void endPick(boolean toList) {
        if (picking == 0) return;
        if (picking == 4) stopEndless();
        if (picking == 6) stopRace();
        if (picking == 3 || picking >= 5) board.setBeta(null, null);
        main.removeCallbacks(simonBack);
        final boolean ours = picking == 7 || picking == 8;     // its holds are on the wall: the open problem comes back
        picking = 0;
        board.setEditing(false, null);
        // Back to where it was started from: the list, if that was where.
        if ((toList || pickFromList) && pages) showingProblem = false;
        else if (pickFromList && !twoPane) listOnly = true;
        pickFromList = false;
        arrangeBody();
        showProblem(current);
        showModes();
        refilterNow();
        if (ours) wallToCurrent();
    }

    // ------------------------------------------------------------ lists and circuits
    // Your own lists on this board. A list keeps its order, so it can be climbed top to bottom
    // as a circuit: "Done, next" starts the rest timer on the wall and then lights the next one.

    private Map<String, Lists.Entry> myLists = new HashMap<>();
    private boolean listsBlocked;       // the lists file couldn't be read: don't write over it
    private String fList = "";          // the list on screen, or "" for the usual list
    private String circuit;             // the list being climbed as a circuit
    private int circuitRest;            // seconds
    private boolean circuitStart;

    /** @return whether it could be saved */
    private boolean listsChanged() {
        if (listsBlocked) {
            toast("Your lists for this board couldn't be read, so they can't be changed now");
            return false;
        }
        try {
            Lists.save(this, setup, myLists);
        } catch (Exception e) {
            toast("Could not save the list: " + e.getMessage());
            return false;
        }
        if (!fList.isEmpty() && !Lists.exists(myLists, fList)) fList = "";
        markChanged(setup);
        syncSoon(4000);
        refilterNow();
        return true;
    }

    private void showList(String name) {
        if (circuit != null && !circuit.equals(name)) stopCircuit();
        fList = name;
        if (picking != 0) endPick(false);
        if (pages && showingProblem) {
            showingProblem = false;
            arrangeBody();
        }
        refilterNow();
    }

    private void showLists() {
        if (!canChange()) return;
        final List<String> names = Lists.names(myLists);
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (!fList.isEmpty()) {
            items.add("\u2190 Back to all problems");
            acts.add(() -> {
                stopCircuit();
                showList("");
            });
        }
        for (final String n : names) {
            int count = Lists.of(myLists, n).size();
            items.add(n + "  \u00B7  " + count + (count == 1 ? " problem" : " problems"));
            acts.add(() -> listMenu(n));
        }
        items.add("+ New list\u2026");
        acts.add(() -> askListName("New list", "", n -> {
            Lists.create(myLists, n);
            if (listsChanged()) toast("\"" + n + "\" is made. Open a problem and tap \"+ List\" to put it on.");
        }));
        items.add("\u2728 Build a session\u2026");
        acts.add(this::askSession);
        new Dlg(this)
                .setTitle("\u2630 Lists")
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    private void listMenu(final String name) {
        new Dlg(this)
                .setTitle(name)
                .setItems(new String[]{"Show it", "Climb it as a circuit", "Rename", "Delete the list"}, (d, w) -> {
                    if (w == 0) {
                        showList(name);
                    } else if (w == 1) {
                        askCircuit(name);
                    } else if (w == 2) {
                        askListName("Rename \"" + name + "\"", name, n -> {
                            Lists.rename(myLists, name, n);
                            if (name.equals(fList)) fList = n;
                            if (name.equals(circuit)) circuit = n;
                            listsChanged();
                        });
                    } else {
                        new Dlg(this)
                                .setMessage("Delete the list \"" + name + "\"? The problems themselves stay.")
                                .setPositiveButton("Delete", (d2, w2) -> {
                                    if (name.equals(circuit)) stopCircuit();
                                    Lists.delete(myLists, name);
                                    listsChanged();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .show();
    }

    private interface Named {
        void got(String name);
    }

    private void askListName(String title, String preset, final Named then) {
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint("Projects, Warm-ups, For Josh \u2026");
        name.setText(preset);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Lists.NAME_MOST)});
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        new Dlg(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    hideKeyboard();
                    String n = Lists.cleanName(name.getText().toString());
                    if (n.isEmpty()) toast("Give the list a name");
                    else if (!n.equals(preset) && Lists.exists(myLists, n)) toast("There is a list called \"" + n + "\" already");
                    else if (canChange()) then.got(n);
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    private void addToList(final Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        if (!canChange()) return;
        final List<String> names = Lists.names(myLists);
        if (names.isEmpty()) {
            askListName("New list for \"" + p.name + "\"", "", n -> {
                Lists.add(myLists, n, p);
                if (listsChanged()) toast("On \"" + n + "\"");
            });
            return;
        }
        final boolean[] on = new boolean[names.size()];
        for (int i = 0; i < on.length; i++) on[i] = Lists.find(myLists, names.get(i), p.key()) != null;
        final boolean[] was = on.clone();
        new Dlg(this)
                .setTitle("Lists for \"" + p.name + "\"")
                .setMultiChoiceItems(names.toArray(new String[0]), on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    if (!canChange()) return;
                    boolean any = false;
                    for (int i = 0; i < on.length; i++) {
                        if (on[i] == was[i]) continue;
                        any = true;
                        if (on[i]) Lists.add(myLists, names.get(i), p);
                        else Lists.remove(myLists, names.get(i), p.key());
                    }
                    if (any) listsChanged();
                })
                .setNeutralButton("New list\u2026", (d, w) -> askListName("New list for \"" + p.name + "\"", "", n -> {
                    Lists.add(myLists, n, p);
                    if (listsChanged()) toast("On \"" + n + "\"");
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void askCircuit(final String name) {
        if (Lists.of(myLists, name).isEmpty()) {
            toast("\"" + name + "\" has no problems yet");
            return;
        }
        final int[] secs = {0, 30, 60, 120, 180, 240, 300};
        final String[] names = {"No rest timer", "30 seconds", "1 minute", "2 minutes", "3 minutes", "4 minutes", "5 minutes"};
        int last = prefs.getInt("circuitRest", 120), at = 3;
        for (int i = 0; i < secs.length; i++) if (secs[i] == last) at = i;
        new Dlg(this)
                .setTitle("Circuit \u00B7 rest between problems")
                .setSingleChoiceItems(names, at, (d, w) -> {
                    d.dismiss();
                    prefs.edit().putInt("circuitRest", secs[w]).apply();
                    startCircuit(name, secs[w]);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startCircuit(final String name, final int rest) {
        leaveDraft(() -> {
            endModes();
            circuit = name;
            circuitRest = rest;
            circuitStart = true;        // the first problem opens once the list is on screen
            fList = name;
            refilterNow();
        });
    }

    private void circuitNext() {
        if (circuit == null) return;
        int at = current == null ? -1 : shown.indexOf(current);
        if (at >= shown.size() - 1) {
            String done = circuit;
            stopCircuit();
            toast("Circuit \"" + done + "\" done. Nice work!");
            return;
        }
        final Problem next = shown.get(at + 1);
        select(next);
        if (!autoLight) light(next, false);
        list.setItemChecked(at + 1, true);
        list.setSelection(Math.max(0, at - 1));
        // The next one is lit to look at while the timer runs beside it.
        if (circuitRest > 0 && at >= 0) startRest(0, circuitRest);
        showModes();
    }

    private void stopCircuit() {
        if (circuit == null) return;
        circuit = null;
        circuitStart = false;
        showModes();
    }

    // -------------------------------------------------- the queue, and what's lit now
    // Kept by the backup computer, so every phone and tablet at the wall sees the same: what
    // was lit last and by whom, and the problems people have lined up to climb next.

    private Sync.Wall wallState;
    private long wallHave = -1;
    private AlertDialog queueDialog;
    private LinearLayout queueBox;
    private final Runnable wallPoll = () -> wallAsk(null, false);

    private void wallAsk(final List<String> ops, final boolean say) {
        main.removeCallbacks(wallPoll);
        if (!tool("queue") || touring || destroyed) return;
        final String base = syncBase, user = userId();
        if (base == null || user.isEmpty()) {
            if (say) {
                toast(base == null ? "The queue is kept by the backup computer, and it isn't found. Menu \u22EE \u2192 Backup."
                        : "Enter your name first: menu \u22EE \u2192 Backup");
            }
            if (inSight) main.postDelayed(wallPoll, 30000);
            return;
        }
        final long have = wallHave;
        live.execute(() -> {
            Sync.Wall w = null;
            String err = null;
            try {
                w = Sync.wall(base, have, user, ops);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final Sync.Wall got = w;
            final String bad = err;
            main.post(() -> {
                if (destroyed) return;
                if (bad != null) {
                    queueAdded = null;
                    if (say) toast("The queue: " + bad);
                } else if (got != null) {
                    wallState = got;
                    wallHave = got.version;
                    wallShown();
                }
                main.removeCallbacks(wallPoll);
                if (inSight) main.postDelayed(wallPoll, queueDialog != null ? 4000 : 20000);
            });
        });
    }

    private static String wallLine(String what, String setup, boolean gym, Problem p) {
        return what + "\t" + setup + "\t" + (gym ? 1 : 0) + "\t" + (p == null ? "" : p.toTsv());
    }

    /** Tells the others what this device just lit (null: lights off). */
    private void tellLit(Problem p) {
        if (!tool("queue") || touring || testing || syncBase == null || userId().isEmpty() || Board.gym) return;
        wallAsk(Collections.singletonList(wallLine("lit", setup, false, p)), false);
    }

    private void queueAdd(Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        queueAdded = p.toTsv();
        queueAddedName = p.name;
        wallAsk(Collections.singletonList(wallLine("add", setup, Board.gym, p)), true);
    }

    private String queueAdded, queueAddedName;     // what "+ Queue" just sent, until the answer says how it went

    private void wallShown() {
        int n = wallState == null ? 0 : wallState.queue.size();
        if (queueAdded != null && wallState != null) {
            boolean in = false;
            for (Sync.WallItem it : wallState.queue) in |= it.problem.equals(queueAdded);
            toast(in ? "\"" + queueAddedName + "\" is in the queue" : "The queue is full: \"" + queueAddedName + "\" didn't go in");
            queueAdded = null;
        }
        if (pillQueue != null) pillQueue.setText(n == 0 ? "\uD83D\uDC65 Queue" : "\uD83D\uDC65 Queue \u00B7 " + n);
        if (queueDialog != null && queueBox != null) fillQueue();
    }

    private static String ago(long ms) {
        long m = Math.max(0, ms) / 60000;
        return m < 1 ? "just now" : m < 60 ? m + " min ago" : m < 1440 ? m / 60 + " h ago" : m / 1440 + " d ago";
    }

    private String boardSaid(String key, boolean gym) {
        return Board.MIXED.equals(key) ? "Mixed wall" : gym ? Board.setupName(key) : homeLabel(key);
    }

    private TextView queueLine(CharSequence text, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, bold ? 16 : 14);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(8), dp(4), dp(8));
        return t;
    }

    private void fillQueue() {
        queueBox.removeAllViews();
        final Sync.Wall w = wallState;
        if (w == null) {
            queueBox.addView(queueLine(syncBase == null ? "Looking for the backup computer\u2026 The queue is kept there, so it "
                    + "works on the home Wi-Fi." : "Asking the backup computer\u2026", false));
            return;
        }
        TextView h1 = queueLine("On the wall now", true);
        queueBox.addView(h1);
        Sync.WallItem lit = w.lit.isEmpty() ? null : w.lit.get(0);
        final Problem lp = lit == null || lit.problem.isEmpty() ? null : Problem.fromTsv(lit.problem);
        if (lit == null) {
            queueBox.addView(queueLine("Nothing has been lit yet.", false));
        } else if (lp == null) {
            queueBox.addView(queueLine("Lights off \u00B7 " + lit.user + ", " + ago(w.now - lit.time), false));
        } else {
            final Sync.WallItem it = lit;
            LinearLayout r = modeRow(lp.name + " \u00B7 " + lp.grade + " \u00B7 " + lp.angle + "\u00B0\n" + boardSaid(it.setup, it.gym)
                    + " \u00B7 lit by " + it.user + ", " + ago(w.now - it.time), "Open", (Runnable) () -> openWallItem(it, false));
            r.setBackgroundColor(Color.rgb(232, 245, 233));
            queueBox.addView(r);
        }
        queueBox.addView(queueLine("Up next" + (w.queue.isEmpty() ? "" : " \u00B7 " + w.queue.size()), true));
        if (w.queue.isEmpty()) {
            queueBox.addView(queueLine("Nothing is lined up. Open a problem and tap \"+ Queue\", here or on any other phone "
                    + "at the wall.", false));
        }
        int n = 0;
        for (final Sync.WallItem it : w.queue) {
            Problem p = Problem.fromTsv(it.problem);
            if (p == null) continue;
            LinearLayout r = modeRow(++n + ". " + p.name + " \u00B7 " + p.grade + " \u00B7 " + p.angle + "\u00B0\n"
                            + boardSaid(it.setup, it.gym) + " \u00B7 " + it.user,
                    "Light it", (Runnable) () -> openWallItem(it, true),
                    "\u2715", (Runnable) () -> wallAsk(Collections.singletonList("remove\t" + it.id), true));
            r.setBackgroundColor(Color.WHITE);
            queueBox.addView(r);
        }
    }

    private void showQueue() {
        if (queueDialog != null) return;
        queueBox = new LinearLayout(this);
        queueBox.setOrientation(LinearLayout.VERTICAL);
        queueBox.setPadding(dp(14), dp(4), dp(14), dp(4));
        ScrollView sv = new ScrollView(this);
        sv.addView(queueBox);
        AlertDialog.Builder b = new Dlg(this)
                .setTitle("\uD83D\uDC65 Queue")
                .setView(sv)
                .setNegativeButton("Close", null)
                .setOnDismissListener(d -> {
                    queueDialog = null;
                    queueBox = null;
                });
        if (current != null && !editing) b.setPositiveButton("+ Add \"" + shortName(current.name) + "\"", (d, w) -> queueAdd(current));
        queueDialog = b.show();
        fillQueue();
        wallAsk(null, true);
    }

    private static String shortName(String n) {
        return n.length() > 16 ? n.substring(0, 15).trim() + "\u2026" : n;
    }

    /** Opens and lights a problem from the queue, switching to its board first if it is on another one. */
    private void openWallItem(final Sync.WallItem it, final boolean fromQueue) {
        final Problem p = Problem.fromTsv(it.problem);
        if (p == null) return;
        if (queueDialog != null) queueDialog.dismiss();
        leaveDraft(() -> {
            endModes();
            Runnable open = () -> {
                Problem found = null;
                long key = p.key();
                for (Problem x : shown) if (x.key() == key && x.angle == p.angle) found = x;
                if (found == null) for (Problem x : builtIn) if (x.key() == key && x.angle == p.angle) found = x;
                if (found == null) for (Problem x : mine) if (!x.deleted && x.key() == key && x.angle == p.angle) found = x;
                Problem show = found != null ? found : p;
                select(show);
                if (!autoLight) light(show, true);
                int at = shown.indexOf(show);
                if (at >= 0) {
                    list.setItemChecked(at, true);
                    list.setSelection(Math.max(0, at - 2));
                }
                if (fromQueue) wallAsk(Collections.singletonList("remove\t" + it.id), false);
            };
            if (!it.setup.equals(setup) || it.gym != Board.gym) {
                if (!Board.isSetup(it.setup) && !Board.MIXED.equals(it.setup)) return;
                switchBoard(it.setup, it.gym);
                whenLoaded = open;
            } else if (loading) {
                whenLoaded = open;
            } else {
                open.run();
            }
        });
    }

    // ------------------------------------------------------------------ videos
    // A video of someone on the problem: recorded here or picked from the phone, kept on the
    // device and on the backup computer, where the other phones find it.

    private static final int REQ_VIDEO = 11, REQ_VIDEO_PICK = 12, REQ_SOUND = 13;

    private File videoDir(String boardKey) {
        return new File(getExternalFilesDir("videos"), boardKey);
    }

    private static String videoSaid(String name) {
        String[] f = name.substring(0, name.length() - 4).split("_", 3);
        String when = "";
        try {
            when = new java.text.SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new java.util.Date(Long.parseLong(f[1])));
        } catch (RuntimeException e) {
            // no date, then
        }
        return (f.length > 2 ? f[2] : "?") + " \u00B7 " + when;
    }

    private void showVideos(final Problem p) {
        if (p == null) {
            toast("Pick a problem first");
            return;
        }
        final String boardKey = setup, base = syncBase, prefix = Long.toHexString(p.key()) + "_";
        final File dir = videoDir(boardKey);
        live.execute(() -> {
            final java.util.TreeMap<String, Boolean> names = new java.util.TreeMap<>(Collections.reverseOrder());  // name -> here?
            File[] here = dir.listFiles();
            if (here != null) for (File f : here) if (f.getName().startsWith(prefix) && f.getName().endsWith(".mp4")) names.put(f.getName(), true);
            String note = base == null && backupKnown() ? "The backup computer isn't found: only this device's videos." : "";
            if (base != null) {
                try {
                    java.util.Set<String> there = new java.util.HashSet<>();
                    for (String[] v : Sync.videos(base, boardKey)) {
                        there.add(v[0]);
                        if (v[0].startsWith(prefix) && !names.containsKey(v[0])) names.put(v[0], false);
                    }
                    // What was recorded while the backup computer was away goes there now, in its own time.
                    for (Map.Entry<String, Boolean> e : names.entrySet()) {
                        if (!e.getValue() || there.contains(e.getKey())) continue;
                        final File f = new File(dir, e.getKey());
                        uploads.execute(() -> {
                            try {
                                Sync.sendVideo(base, boardKey, f);
                            } catch (Exception x) {
                                android.util.Log.w("BoardLights", "video not sent: " + x.getMessage());
                            }
                        });
                    }
                } catch (Exception e) {
                    note = "The backup computer: " + e.getMessage();
                }
            }
            final String say = note;
            main.post(() -> {
                if (destroyed || !boardKey.equals(setup)) return;
                final List<String> files = new ArrayList<>(names.keySet());
                final List<String> urls = linksOf(boardKey, p.key());
                final List<String> items = new ArrayList<>();
                for (String u : urls) items.add("\uD83D\uDD17 " + linkSaid(u));
                for (String f : files) {
                    items.add("\u25B6 " + videoSaid(f) + (names.get(f) ? "" : "  (on the backup computer)"));
                }
                final int nl = urls.size(), nv = files.size();
                items.add("\uFF0B Add a link to a video (Instagram, YouTube\u2026)");
                items.add("\uD83D\uDD0E Look for it on YouTube");
                items.add("\uD83D\uDD0E Look for it on Instagram");
                new Dlg(this)
                        .setTitle("Videos \u00B7 " + p.name)
                        .setPositiveButton("Record", (d, w) -> takeVideo(p, true))
                        .setNeutralButton("From the phone", (d, w) -> takeVideo(p, false))
                        .setNegativeButton("Close", null)
                        .setItems(items.toArray(new String[0]), (d, w) -> {
                            if (w < nl) linkMenu(p, boardKey, urls.get(w));
                            else if (w < nl + nv) videoMenu(p, boardKey, files.get(w - nl));
                            else if (w == nl + nv) askLink(p, boardKey);
                            else findBeta(p, boardKey, w == nl + nv + 1);
                        })
                        .show();
                if (nl + nv == 0 && say.isEmpty()) toast("No video of this climb yet: record one, pick one from the phone, or add a link");
                if (!say.isEmpty()) toast(say);
            });
        });
    }

    private void videoMenu(final Problem p, final String boardKey, final String name) {
        final boolean own = name.endsWith("_" + videoUser() + ".mp4");
        new Dlg(this)
                .setTitle(videoSaid(name))
                .setItems(own ? new String[]{"Play", "Delete"} : new String[]{"Play"}, (d, w) -> {
                    if (w == 0) {
                        fetchVideo(boardKey, name);
                    } else {
                        new Dlg(this)
                                .setMessage(backupKnown() ? "Delete this video, here and on the backup computer?" : "Delete this video?")
                                .setPositiveButton("Delete", (d2, w2) -> {
                                    final String base = syncBase, user = userId();
                                    final File f = new File(videoDir(boardKey), name);
                                    live.execute(() -> {
                                        String say = "Video deleted";
                                        try {
                                            if (base != null) Sync.deleteVideo(base, boardKey, name, user);
                                            else say = "Deleted here. The backup computer isn't found, so its copy stays.";
                                        } catch (Exception e) {
                                            say = "Deleted here, but not on the backup computer: " + e.getMessage();
                                        }
                                        f.delete();
                                        final String s = say;
                                        main.post(() -> toast(s));
                                    });
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .show();
    }

    private String videoUser() {
        String u = userId();
        return u.isEmpty() ? "me" : u;
    }

    private void fetchVideo(final String boardKey, final String name) {
        final File f = new File(videoDir(boardKey), name);
        if (f.isFile()) {
            playVideo(f);
            return;
        }
        final String base = syncBase;
        if (base == null) {
            toast("The backup computer isn't found");
            return;
        }
        toast("Getting the video\u2026");
        live.execute(() -> {
            String err = null;
            try {
                f.getParentFile().mkdirs();
                Sync.getVideo(base, boardKey, name, f);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String bad = err;
            main.post(() -> {
                if (destroyed) return;
                if (bad != null) toast("Couldn't get the video: " + bad);
                else playVideo(f);
            });
        });
    }

    /** The whole screen; a tap stops and starts it, and it can run at half speed to see a move. */
    private void playVideo(File f) {
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        android.widget.FrameLayout fl = new android.widget.FrameLayout(this);
        fl.setBackgroundColor(Color.BLACK);
        final android.widget.VideoView vv = new android.widget.VideoView(this);
        fl.addView(vv, new android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        final android.media.MediaPlayer[] player = new android.media.MediaPlayer[1];
        final boolean[] slow = {false};
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(6), dp(6), dp(6), dp(10));
        final TextView speed = pill("\u00BD speed", false, null);
        speed.setOnClickListener(v -> {
            if (player[0] == null) return;
            slow[0] = !slow[0];
            try {
                boolean was = vv.isPlaying();
                player[0].setPlaybackParams(player[0].getPlaybackParams().setSpeed(slow[0] ? 0.5f : 1f));
                if (!was) player[0].pause();
            } catch (RuntimeException e) {
                slow[0] = false;
            }
            speed.setText(slow[0] ? "Full speed" : "\u00BD speed");
        });
        bar.addView(speed);
        bar.addView(pill("\u21BA Again", false, v -> {
            vv.seekTo(0);
            vv.start();
        }));
        bar.addView(pill("\u2715 Close", true, v -> d.dismiss()));
        fl.addView(bar, new android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        vv.setOnPreparedListener(mp -> {
            player[0] = mp;
            mp.setLooping(true);
            vv.start();
        });
        vv.setOnErrorListener((mp, what, extra) -> {
            toast("This video can't be played here");
            d.dismiss();
            return true;
        });
        vv.setOnClickListener(v -> {
            if (vv.isPlaying()) vv.pause();
            else vv.start();
        });
        vv.setVideoURI(Uri.fromFile(f));
        d.setContentView(fl);
        Edges.fit(fl);
        d.setOnDismissListener(x -> vv.stopPlayback());
        d.show();
    }

    private void takeVideo(Problem p, boolean record) {
        prefs.edit().putLong("videoKey", p.key()).putString("videoName", p.name).putString("videoBoard", setup).apply();
        try {
            if (record) {
                Intent i = new Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE);
                i.putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, 120);
                startActivityForResult(i, REQ_VIDEO);
            } else {
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.setType("video/*");
                i.addCategory(Intent.CATEGORY_OPENABLE);
                startActivityForResult(i, REQ_VIDEO_PICK);
            }
        } catch (RuntimeException e) {
            toast(record ? "No camera app found" : "No app found to pick a video with");
        }
    }

    /** Copies the video in from the camera or the phone's files, then sends it to the backup computer. */
    private void keepVideo(final Uri from) {
        // From the settings, not a field: the app may have been restarted behind the camera.
        final long key = prefs.getLong("videoKey", 0);
        final String name = prefs.getString("videoName", ""), boardKey = prefs.getString("videoBoard", setup), base = syncBase;
        prefs.edit().remove("videoKey").apply();
        if (key == 0 || from == null) return;
        final File dir = videoDir(boardKey);
        final File to = new File(dir, Long.toHexString(key) + "_" + System.currentTimeMillis() + "_" + videoUser() + ".mp4");
        toast("Keeping the video\u2026");
        uploads.execute(() -> {
            String say;
            try {
                dir.mkdirs();
                File part = new File(dir, to.getName() + ".part");
                long size = 0;
                try (java.io.InputStream in = getContentResolver().openInputStream(from);
                     java.io.OutputStream out = new java.io.FileOutputStream(part)) {
                    if (in == null) throw new IOException("the video can't be read");
                    byte[] buf = new byte[1 << 16];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        out.write(buf, 0, n);
                        size += n;
                        if (size > 400_000_000L) throw new IOException("the video is too long (400 MB at most)");
                    }
                } catch (IOException e) {
                    part.delete();
                    throw e;
                }
                if (size == 0 || !part.renameTo(to)) {
                    part.delete();
                    throw new IOException("the video is empty");
                }
                say = "Video kept for \"" + name + "\"";
                if (base == null) {
                    if (backupKnown()) say += ". It goes to the backup computer when that is found.";
                } else {
                    try {
                        Sync.sendVideo(base, boardKey, to);
                    } catch (Exception e) {
                        say += ", on this device only for now: " + e.getMessage();
                    }
                }
            } catch (Exception e) {
                say = "Couldn't keep the video: " + e.getMessage();
            }
            final String s = say;
            main.post(() -> {
                if (!destroyed) toast(s);
            });
        });
    }

    // -------------------------------------------------------------- session builder
    // Minutes and a top grade in; a list out, from warm-ups up to the top grade and back down,
    // climbed as a circuit. Real problems where the board has them, fresh AI ones where not.

    private void askSession() {
        if (loading || !canChange()) return;
        final int[] mins = {20, 30, 45, 60, 90};
        final Spinner time = spinner(new String[]{"20 minutes", "30 minutes", "45 minutes", "1 hour", "1\u00BD hours"},
                clamp(prefs.getInt("sessionTime", 2), mins.length));
        final int low = 2;      // the grades from 5+ up
        final String[] grades = java.util.Arrays.copyOfRange(Grades.FONT, low, Grades.FONT.length);
        final Spinner top = spinner(grades, clamp(prefs.getInt("sessionTop", Math.max(0, Grades.rank("6B+") - low)), grades.length));
        final Spinner angle = spinner(new String[]{"40\u00B0", "25\u00B0"}, clamp(prefs.getInt("sessionAngle", 0), 2));
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(16), dp(8), dp(16), 0);
        for (Object[] r : new Object[][]{{"How long", time}, {"Hardest grade", top}, {"Angle", angle}}) {
            LinearLayout line = row();
            line.addView(label((String) r[0]));
            line.addView((View) r[1], new LinearLayout.LayoutParams(0, -2, 1));
            p.addView(line);
        }
        TextView note = new TextView(this);
        note.setText("Makes a list that warms up, works at your hardest grade and cools down, and starts it as a circuit. "
                + "It picks problems you haven't sent first.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setPadding(dp(6), dp(8), dp(6), 0);
        p.addView(note);
        new Dlg(this)
                .setTitle("\u2728 Build a session")
                .setView(p)
                .setPositiveButton("Build it", (d, w) -> {
                    prefs.edit().putInt("sessionTime", time.getSelectedItemPosition()).putInt("sessionTop", top.getSelectedItemPosition())
                            .putInt("sessionAngle", angle.getSelectedItemPosition()).apply();
                    leaveDraft(() -> buildSession(mins[time.getSelectedItemPosition()], low + top.getSelectedItemPosition(),
                            angle.getSelectedItemPosition() == 0 ? 40 : 25));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void buildSession(final int minutes, final int top, final int angle) {
        if (loading || !canChange()) return;
        endModes();
        // About one problem every five minutes, tries and rests included.
        final int count = Math.max(4, minutes / 5);
        final int[] plan = new int[count];
        int warm = Math.max(2, Math.min(4, count / 3));
        for (int i = 0; i < count; i++) {
            if (i < warm) plan[i] = top - (warm - i) - 1;            // up to two below the top
            else if (i == count - 1) plan[i] = top - 3;              // one to cool down
            else plan[i] = top - ((i - warm) % 3 == 2 ? 1 : 0);      // at the top, with an easier one now and then
            plan[i] = Math.max(0, plan[i]);
        }
        final List<Problem> pool = new ArrayList<>(builtIn);
        for (Problem m : mine) if (!m.deleted) pool.add(m);
        final List<Problem> picked = new ArrayList<>();
        final java.util.Set<Long> used = new java.util.HashSet<>();
        final List<Integer> missing = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            List<Problem> fit = new ArrayList<>();
            for (Problem x : pool) {
                if (x.angle != angle || x.gradeRank() != plan[i] || used.contains(x.key()) || !Board.canClimb(x, setup)) continue;
                fit.add(x);
            }
            // The ones not sent first, then the benchmarks and the most climbed.
            Collections.sort(fit, (x, y) -> {
                boolean sx = sends.containsKey(x.key()), sy = sends.containsKey(y.key());
                if (sx != sy) return sx ? 1 : -1;
                if (x.benchmark != y.benchmark) return x.benchmark ? -1 : 1;
                return Integer.compare(y.repeats, x.repeats);
            });
            if (fit.isEmpty()) {
                picked.add(null);
                missing.add(i);
                continue;
            }
            Problem take = fit.get(rnd.nextInt(Math.min(fit.size(), 12)));
            used.add(take.key());
            picked.add(take);
        }
        if (missing.isEmpty()) {
            finishSession(picked, minutes);
            return;
        }
        if (!tool("ai") || (isMixed() && !Board.isDefaultLayout())) {
            toast("This board has too few problems at those grades for a session");
            return;
        }
        // The gaps are set by the AI.
        final boolean mix = isMixed();
        final Map<String, boolean[]> walls = new HashMap<>();
        for (String s : mix ? Board.HOME_SETUPS : new String[]{setup}) walls.put(s, wallOf(s));
        final List<Problem> known = new ArrayList<>(mine);
        if (!mix) known.addAll(builtIn);
        final String boardKey = setup;
        final int gen = ++aiGeneration;
        final AlertDialog wait = new Dlg(this)
                .setMessage("Setting " + missing.size() + " new problem" + (missing.size() == 1 ? "" : "s") + " for the session\u2026")
                .setNegativeButton("Cancel", (d, w) -> {
                    aiGeneration++;
                    if (aiTask != null) aiTask.cancel(true);
                })
                .setCancelable(false)
                .show();
        aiTask = ai.submit(() -> {
            final List<Problem> made = new ArrayList<>();
            String err = null;
            try {
                for (int i : missing) {
                    AiParams a = new AiParams();
                    a.target = mix ? "mix2" : boardKey;
                    a.grade = Math.min(Maker.MAX_GRADE, plan[i]);
                    a.angle = angle;
                    a.length = 3;
                    a.reach = 6;
                    a.feel = prefs.getInt("aiFeel", 0);
                    a.temperature = 1f;
                    AiOut out = makeAi(a, walls, null, known);
                    if (Thread.currentThread().isInterrupted()) return;
                    if (out == null) continue;
                    known.add(out.problem);
                    made.add(out.problem);
                    picked.set(i, out.problem);
                }
            } catch (Exception | OutOfMemoryError e) {
                err = "The AI setter couldn't start: " + e.getMessage();
            }
            final String bad = err;
            main.post(() -> {
                if (destroyed) return;
                wait.dismiss();
                if (gen != aiGeneration || !boardKey.equals(setup) || loading) return;
                if (bad != null) {
                    toast(bad);
                    return;
                }
                // The new ones are saved like any AI climb, so that the list can hold them.
                for (Problem p : made) {
                    p.id = UUID.randomUUID().toString();
                    p.modified = stamp(0);
                    p.holdsChanged();
                    mine.add(0, p);
                }
                if (!made.isEmpty() && !persistMine()) {
                    mine.removeAll(made);
                    return;
                }
                finishSession(picked, minutes);
            });
        });
    }

    private void finishSession(List<Problem> picked, int minutes) {
        String base = "Session " + new java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(new java.util.Date());
        String name = base;
        for (int n = 2; Lists.exists(myLists, name); n++) name = base + " (" + n + ")";
        int count = 0;
        for (Problem p : picked) {
            if (p == null) continue;
            Lists.add(myLists, name, p);
            count++;
        }
        if (count < 3) {
            Lists.delete(myLists, name);
            toast("This board has too few problems at those grades for a session");
            return;
        }
        if (!listsChanged()) return;
        toast("\"" + name + "\": " + count + " problems for about " + minutes + " minutes. It's kept under Lists.");
        startCircuit(name, prefs.getInt("circuitRest", 120));
    }

    // ------------------------------------------------------------ an endless climb of your own
    // Set by tapping the holds in the order they are climbed (a hold may come more than once);
    // ten moves are on screen at a time, picked with the slider. Saved with its own seconds per
    // move, and played by the endless route's player: 20 seconds to get on, then a hold a move.

    private static final int ROUTE_SHOWN = 10;
    private final List<String> routeHolds = new ArrayList<>();
    private int routeFrom;                  // the first of the moves on screen (0 = hold 1)
    private Route routeOf = new Route();    // its name and timing, as saved or chosen last
    private String routeOld;                // the saved one being changed; null for a new one
    private boolean routeDirty;
    private TextView routeLabel;

    private SharedPreferences routePrefs() {
        return getSharedPreferences("routes", MODE_PRIVATE);
    }

    private String routeKey() {
        return (Board.gym ? "g:" : "h:") + setup;
    }

    private List<Route> routes() {
        return Route.all(routePrefs().getString(routeKey(), ""));
    }

    private void showRoutes() {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        for (final Route r : routes()) {
            items.add(r.name + "  \u00B7  " + r.holds.size() + " holds  \u00B7  " + r.pace + " s a move" + (r.again ? "  \u00B7  loops" : ""));
            acts.add(() -> routeMenu(r));
        }
        final Route draft = Route.parse(routePrefs().getString("draft:" + routeKey(), ""));
        if (draft != null && !draft.holds.isEmpty()) {
            final String old = routePrefs().getString("draftOld:" + routeKey(), "");
            items.add("Carry on with the one that isn't saved yet (" + draft.holds.size() + " holds)");
            acts.add(() -> editRoute(draft, old.isEmpty() ? null : old, true));
        }
        items.add("+ Set one of your own\u2026");
        acts.add(() -> editRoute(null, null, false));
        new Dlg(this)
                .setTitle("\u221E climbs of your own")
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    private void routeMenu(final Route r) {
        new Dlg(this)
                .setTitle(r.name)
                .setItems(new String[]{"Climb it", "Change it (holds, name, timing)", "Delete it"}, (d, w) -> {
                    if (w == 0) {
                        playRoute(r);
                    } else if (w == 1) {
                        editRoute(r, r.name, false);
                    } else {
                        new Dlg(this)
                                .setMessage("Delete \"" + r.name + "\" (" + r.holds.size() + " holds)? This can't be undone.")
                                .setPositiveButton("Delete", (d2, w2) -> {
                                    List<Route> all = routes();
                                    for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).name.equals(r.name)) all.remove(i);
                                    routePrefs().edit().putString(routeKey(), Route.text(all)).apply();
                                    toast("Deleted");
                                })
                                .setNegativeButton("Keep it", null)
                                .show();
                    }
                })
                .show();
    }

    private void editRoute(Route from, String old, boolean dirty) {
        routeHolds.clear();
        if (from != null) routeHolds.addAll(from.holds);
        routeOf = from != null ? from.copy() : new Route();
        if (from == null) routeOf.pace = Math.max(3, Math.min(20, prefs.getInt("endPace", 5)));
        routeOld = old;
        routeDirty = dirty;
        routeFrom = Math.max(0, routeHolds.size() - ROUTE_SHOWN);
        startPick(5);
    }

    private void routeAdd(String token) {
        int n = routeHolds.size();
        if (n > 0 && routeHolds.get(n - 1).equals(token)) {
            toast("That is the hold you are on: tap the next one");
            return;
        }
        if (n >= Route.MOST) {
            toast("That is as long as one can be: " + Route.MOST + " holds");
            return;
        }
        routeHolds.add(token);
        routeChanged();
    }

    /** A hold more or less: the last ten are on screen again, and what there is is kept in case the app is closed. */
    private void routeChanged() {
        routeDirty = true;
        routeFrom = Math.max(0, routeHolds.size() - ROUTE_SHOWN);
        Route d = routeOf.copy();
        d.holds.clear();
        d.holds.addAll(routeHolds);
        routePrefs().edit().putString("draft:" + routeKey(), d.line())
                .putString("draftOld:" + routeKey(), routeOld == null ? "" : routeOld).apply();
        routeDraw();
        showModes();
    }

    private void routeDrop() {
        routePrefs().edit().remove("draft:" + routeKey()).remove("draftOld:" + routeKey()).apply();
        routeHolds.clear();
        routeDirty = false;
        routeOld = null;
    }

    /** The moves on screen, each hold with its number (a hold that comes twice in them shows both). */
    private void routeDraw() {
        if (picking != 5 || board == null) return;
        fillPick();
        Map<String, String> labels = new LinkedHashMap<>();
        for (int i = routeFrom, n = Math.min(routeHolds.size(), routeFrom + ROUTE_SHOWN); i < n; i++) {
            String t = routeHolds.get(i), had = labels.get(t);
            labels.put(t, had == null ? String.valueOf(i + 1) : had + "\u00B7" + (i + 1));
        }
        board.setProblem(pickShown, setup);
        board.setBeta(labels, null);
    }

    private String routeBarText() {
        int n = routeHolds.size();
        if (n == 0) return "Your \u221E climb \u00B7 tap the holds in the order you climb them. A hold can come more than once.";
        return "Your \u221E climb \u00B7 " + n + (n == 1 ? " hold" : " holds")
                + (n > ROUTE_SHOWN ? " \u00B7 showing " + (routeFrom + 1) + " to " + Math.min(n, routeFrom + ROUTE_SHOWN) : "")
                + " \u00B7 tap hold " + (n + 1);
    }

    private void showRouteBar() {
        final int n = routeHolds.size();
        List<Object> b = new ArrayList<>();
        if (jugSpots() > 0) {
            b.add(Board.jugs ? "Jugs: on" : "Jugs: off");
            b.add((Runnable) () -> {
                setJugs(!Board.jugs);
                showModes();
            });
        }
        b.add("Undo");
        b.add((Runnable) () -> {
            if (routeHolds.isEmpty()) return;
            routeHolds.remove(routeHolds.size() - 1);
            routeChanged();
        });
        b.add("Save\u2026");
        b.add((Runnable) this::routeSave);
        b.add("\u2715");
        b.add((Runnable) this::routeAskQuit);
        LinearLayout row = modeRow(phone || twoPane, routeBarText(), b.toArray());
        routeLabel = (TextView) row.getChildAt(0);
        modeBox.addView(row);
        if (n <= ROUTE_SHOWN) return;
        // Which ten moves are on screen: all the way left is hold 1, all the way right the newest.
        LinearLayout slide = new LinearLayout(this);
        slide.setGravity(Gravity.CENTER_VERTICAL);
        slide.setBackgroundColor(Color.rgb(255, 243, 205));
        slide.setPadding(dp(10), 0, dp(10), dp(4));
        TextView first = new TextView(this), last = new TextView(this);
        first.setText("1");
        last.setText(String.valueOf(n));
        for (TextView t : new TextView[]{first, last}) {
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            t.setTextColor(Color.rgb(60, 50, 20));
        }
        SeekBar bar = new SeekBar(this);
        bar.setMax(n - ROUTE_SHOWN);
        bar.setProgress(Math.max(0, Math.min(n - ROUTE_SHOWN, routeFrom)));
        bar.setContentDescription("Which ten moves are shown");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int v, boolean user) {
                if (!user || picking != 5) return;
                routeFrom = v;
                routeDraw();
                if (routeLabel != null) routeLabel.setText(routeBarText());
            }

            public void onStartTrackingTouch(SeekBar sb) {
            }

            public void onStopTrackingTouch(SeekBar sb) {
            }
        });
        slide.addView(first);
        slide.addView(bar, new LinearLayout.LayoutParams(0, dp(36), 1));
        slide.addView(last);
        modeBox.addView(slide);
    }

    private void routeAskQuit() {
        routeAskQuit(() -> { });
    }

    private void routeAskQuit(final Runnable then) {
        if (!routeDirty || routeHolds.isEmpty()) {
            routeDrop();
            endPick(false);
            then.run();
            return;
        }
        new Dlg(this)
                .setMessage("This \u221E climb has " + routeHolds.size() + " holds and isn't saved.")
                .setPositiveButton("Save\u2026", (d, w) -> routeSave())
                .setNeutralButton("Throw it away", (d, w) -> {
                    routeDrop();
                    endPick(false);
                    then.run();
                })
                .setNegativeButton("Keep setting", null)
                .show();
    }

    private void routeSave() {
        if (routeHolds.size() < 3) {
            toast("Tap at least three holds first");
            return;
        }
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        final EditText name = new EditText(this);
        name.setHint("Name");
        name.setSingleLine(true);
        name.setText(routeOf.name);
        p.addView(name);
        String[] secs = new String[18];
        for (int i = 0; i < secs.length; i++) secs[i] = (i + 3) + " seconds";
        final Spinner pace = spinner(secs, clamp(routeOf.pace - 3, secs.length));
        p.addView(label("Time for each move (after 20 seconds to get on holds 1 and 2)"));
        p.addView(pace);
        final Spinner lit = spinner(new String[]{"3 holds", "4 holds", "5 holds", "6 holds"}, clamp(routeOf.lit - 3, 4));
        p.addView(label("Lit at a time"));
        p.addView(lit);
        final CheckBox again = new CheckBox(this);
        again.setText("At the last hold, carry on from hold 1 again (a loop)");
        again.setChecked(routeOf.again);
        p.addView(again);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        final Runnable[] save = new Runnable[2];
        for (int k = 0; k < 2; k++) {
            final boolean climb = k == 1;
            save[k] = () -> {
                routeOf.name = Route.clean(name.getText().toString());
                routeOf.pace = pace.getSelectedItemPosition() + 3;
                routeOf.lit = lit.getSelectedItemPosition() + 3;
                routeOf.again = again.isChecked();
                List<Route> all = routes();
                if (routeOf.name.isEmpty()) routeOf.name = "My \u221E climb " + (all.size() + 1);
                for (Route r : all) {
                    if (r.name.equalsIgnoreCase(routeOf.name) && !r.name.equals(routeOld)) {
                        toast("You have one called \"" + r.name + "\" already: give this one another name");
                        routeSave();
                        return;
                    }
                }
                Route r = routeOf.copy();
                r.holds.clear();
                r.holds.addAll(routeHolds);
                int at = -1;
                for (int i = all.size() - 1; i >= 0; i--) {
                    if (all.get(i).name.equals(routeOld)) {
                        all.remove(i);
                        at = i;
                    }
                }
                if (at >= 0) all.add(Math.min(at, all.size()), r);
                else all.add(r);
                routePrefs().edit().putString(routeKey(), Route.text(all)).apply();
                routeDrop();
                if (climb) {
                    playRoute(r);
                } else {
                    endPick(false);
                    toast("Saved. It is under \u221E Climb, \"Your own\u2026\"");
                }
            };
        }
        new Dlg(this)
                .setTitle("Save your \u221E climb \u00B7 " + routeHolds.size() + " holds")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> save[0].run())
                .setNeutralButton("Save and climb", (d, w) -> save[1].run())
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Plays a climb of your own with the endless route's player. */
    private void playRoute(Route r) {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        if (picking == 3) {
            toast("End the add-on game first");
            return;
        }
        boolean anyJug = false;
        for (String t : r.holds) anyJug |= Board.emptySpot(Board.setOf(t, setup), Board.holdOf(t));
        endlessNext = new Endless.Scripted(r.name, r.holds, r.lit, r.again);
        endJugsNext = anyJug || prefs.getBoolean(jugsKey(), false);
        endSetNext = new long[]{r.pace, 0, 0, 40};
        startPick(4);
    }

    private String routeText(Endless.Scripted r) {
        long now = SystemClock.uptimeMillis();
        String head = "\u221E " + r.name;
        int stage = endStage == 3 ? endWas : endStage;
        long left = endStage == 3 ? endLeft : endAt - now;
        if (stage <= 1) {
            return head + (stage == 1 ? " \u00B7 go!" : " \u00B7 get on holds 1 and 2 \u00B7 starts in " + (Math.max(0, left) + 999) / 1000 + " s")
                    + (endStage == 3 ? " \u00B7 paused" : "");
        }
        String time = clock(endClimbedNow());
        if (endStage == 4) return head + " \u00B7 the end \u00B7 " + time + " \u00B7 " + endCount + " holds";
        return head + " \u00B7 " + time + " \u00B7 hold " + r.number() + " of " + r.size() + (r.laps() > 0 ? " \u00B7 time round " + (r.laps() + 1) : "")
                + (endStage == 3 ? " \u00B7 paused" : " \u00B7 next in " + (Math.max(0, left) + 999) / 1000 + " s (every " + endPace + ")");
    }

    // ------------------------------------------------------------------ the eliminate game
    // The AI sets a problem with many holds. Every round one hold comes off (Eliminate.order):
    // never the first start hold or the finish, and so that the rest stay evenly spread. It ends
    // at three holds. Nothing is saved: the rounds are shown and lit like any problem.

    private static final class Elim {
        Problem base;                               // the problem with all its holds
        final List<String> out = new ArrayList<>(); // the holds, in the order they come off
        int gone;                                   // how many are off now
        Problem shown;                              // the round on screen
        String[] looks;                             // the grade each round looks like, where the setter can tell
        int grade, angle, holds;                    // as asked, for "Again"
    }

    private Elim elim;

    private void askEliminate() {
        if (!tool("ai") && !tool("games")) return;
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        if (isMixed() && !Board.isDefaultLayout()) {
            toast("On this wall the AI sets on one board at a time: choose a board first");
            return;
        }
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        TextView intro = new TextView(this);
        intro.setText("The AI sets a climb with plenty of holds. Everyone climbs it, then \"Take one off\": a hold goes. "
                + "The first start hold and the finish always stay, and the holds that are left stay evenly spread. "
                + "It ends at three holds.");
        intro.setTextSize(13);
        p.addView(intro);
        final Spinner grade = spinner(java.util.Arrays.copyOf(gradeLabels(), Maker.MAX_GRADE + 1),
                clamp(prefs.getInt("elimGrade", Math.max(0, prefs.getInt("aiGrade", 4))), Maker.MAX_GRADE + 1));
        p.addView(label("How hard it starts"));
        p.addView(grade);
        final Spinner angle = spinner(new String[]{"40\u00B0", "25\u00B0"}, clamp(prefs.getInt("aiAngle", 0), 2));
        p.addView(label("Wall angle"));
        p.addView(angle);
        final TextView count = label("");
        final SeekBar holds = new SeekBar(this);
        holds.setMax(9);                    // 5 to 14 holds
        holds.setProgress(Math.max(0, Math.min(9, prefs.getInt("elimHolds", 10) - 5)));
        final Runnable say = () -> count.setText("Holds to start with: " + (holds.getProgress() + 5)
                + " (" + (holds.getProgress() + 2) + " rounds of taking one off)");
        holds.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                say.run();
            }

            public void onStartTrackingTouch(SeekBar b) {
            }

            public void onStopTrackingTouch(SeekBar b) {
            }
        });
        say.run();
        p.addView(count);
        p.addView(holds);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Eliminate")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    int g = grade.getSelectedItemPosition(), n = holds.getProgress() + 5;
                    int ang = angle.getSelectedItemPosition() == 1 ? 25 : 40;
                    prefs.edit().putInt("elimGrade", g).putInt("elimHolds", n).putInt("aiAngle", angle.getSelectedItemPosition()).apply();
                    startEliminate(g, ang, n);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static int handHolds(Problem p) {
        return p.start.size() + p.moves.size() + p.end.size();
    }

    /** A hold of a problem as the game sees it: where it is on the wall, and its light. */
    private static Eliminate.H elimHold(String token, boolean mix, String boardKey, int angle) {
        String set = mix ? Board.setOf(token, boardKey) : boardKey, h = Board.holdOf(token);
        int col = Board.col(h), row = Board.row(h), pos = col * Board.ROWS + row - 1;
        float x = mix ? Board.wallX(set, col) : col, y = mix ? Board.wallY(set, row) : row;
        int led = (mix && Board.side(set) == 'B' ? 1000 : 0) + pos;
        return new Eliminate.H(token, x, y, led, HoldInfo.of(set).grade(pos, angle));
    }

    private void startEliminate(final int grade, final int angle, final int n) {
        if (loading || !canChange()) return;
        newGame();
        final boolean mix = isMixed();
        final String boardKey = setup;
        final AiParams a = new AiParams();
        a.target = Board.gym ? setup : mix ? AI_MIX : setup;
        a.grade = Math.max(0, Math.min(Maker.MAX_GRADE, grade));
        a.angle = angle;
        a.length = n <= 6 ? 0 : n <= 9 ? 1 : 2;
        a.reach = Math.max(1, Math.min(11, prefs.getInt("aiReach", 6)));
        a.feel = prefs.getInt("aiFeel", 0);
        a.temperature = 1.0f;
        a.jugs = Board.jugs;
        final Map<String, boolean[]> walls = new HashMap<>();
        final Map<String, boolean[]> jugWalls = a.jugs ? new HashMap<String, boolean[]>() : null;
        final List<String> sets = new ArrayList<>(java.util.Arrays.asList(mix ? Board.HOME_SETUPS : new String[]{setup}));
        for (String s : sets) {
            walls.put(s, wallOf(s));
            if (jugWalls != null) jugWalls.put(s, jugsOf(s));
        }
        final List<Problem> known = new ArrayList<>();
        final int gen = ++aiGeneration;
        final AlertDialog wait = new Dlg(this)
                .setMessage("Setting a climb with " + n + " holds\u2026")
                .setNegativeButton("Cancel", (d, w) -> {
                    aiGeneration++;
                    if (aiTask != null) aiTask.cancel(true);
                })
                .setCancelable(false)
                .show();
        aiTask = ai.submit(() -> {
            Elim made = null;
            String error = null;
            try {
                // A few tries: the one whose number of holds is nearest to what was asked.
                Problem best = null;
                int bestOff = Integer.MAX_VALUE;
                for (int t = 0; t < 4 && bestOff > 0; t++) {
                    AiOut o = makeAi(a, walls, jugWalls, known);
                    if (o == null || o.problem == null) continue;
                    int c = handHolds(o.problem), off = c >= n ? c - n : 2 * (n - c);
                    if (off < bestOff) {
                        bestOff = off;
                        best = o.problem;
                    }
                }
                if (best != null) made = elimOf(best, mix, boardKey, angle, n, sets);
            } catch (Exception | OutOfMemoryError e) {
                error = "The AI setter couldn't start: " + e.getMessage();
            }
            final Elim e = made;
            final String err = error;
            main.post(() -> {
                if (destroyed) return;
                wait.dismiss();
                if (gen != aiGeneration || !boardKey.equals(setup)) return;
                if (err != null || e == null) {
                    toast(err != null ? err : "Couldn't set a climb for the game. Try another grade.");
                    return;
                }
                e.grade = grade;
                e.angle = angle;
                e.holds = n;
                elim = e;
                int have = handHolds(e.base);
                if (have != n) toast("This one has " + have + " holds: there was no good place for " + (have < n ? "more" : "fewer"));
                showElim();
            });
        });
    }

    /** On the AI thread: the game for a problem: holds added or taken off to make n, and the order they go in. */
    private Elim elimOf(Problem made, boolean mix, String boardKey, int angle, int n, List<String> sets) {
        Elim e = new Elim();
        Problem b = new Problem();
        b.start.addAll(made.start);
        b.moves.addAll(made.moves);
        b.end.addAll(made.end);
        b.grade = made.grade;
        b.angle = angle;
        if (b.start.isEmpty() || b.end.isEmpty()) return null;
        List<Eliminate.H> holds = new ArrayList<>();
        for (List<String> l : java.util.Arrays.asList(b.start, b.moves, b.end)) {
            for (String t : l) holds.add(elimHold(t, mix, boardKey, angle));
        }
        // The first start hold is the lowest one; the finish, the highest.
        Eliminate.H s = null, f = null;
        for (Eliminate.H h : holds) {
            if (b.start.contains(h.token) && (s == null || h.y < s.y || (h.y == s.y && h.x < s.x))) s = h;
            if (b.end.contains(h.token) && (f == null || h.y > f.y)) f = h;
        }
        if (holds.size() < n) {
            List<Eliminate.H> pool = new ArrayList<>();
            for (String set : sets) {
                for (int c = 0; c < Board.COLS; c++) {
                    for (int r = 1, rows = Board.rows(set); r <= rows; r++) {
                        String h = Board.name(c, r);
                        if (!Board.hasHold(set, h)) continue;
                        pool.add(elimHold(mix ? Board.canonicalToken(set + ":" + h) : h, mix, boardKey, angle));
                    }
                }
            }
            for (Eliminate.H h : Eliminate.fill(holds, pool, s.token, f.token, n)) {
                holds.add(h);
                b.moves.add(h.token);
            }
        }
        List<String> order = Eliminate.order(holds, s.token, f.token);
        // Too many: the first to go are never there.
        while (holds.size() > n && order.size() > 1) {
            String t = order.remove(0);
            b.start.remove(t);
            b.moves.remove(t);
            b.end.remove(t);
            for (int i = holds.size() - 1; i >= 0; i--) if (holds.get(i).token.equals(t)) holds.remove(i);
        }
        // Down to three holds, and no further.
        while (holds.size() - order.size() < 3 && !order.isEmpty()) order.remove(order.size() - 1);
        b.holdsChanged();
        e.base = b;
        e.out.addAll(order);
        e.looks = new String[order.size() + 1];
        for (int k = 0; k <= order.size(); k++) {
            try {
                Maker.Made m = madeOf(elimRound(e, k, angle), mix, mix ? "mix" : boardKey, angle, null);
                if (m != null && m.beta != null && !m.beta.steps.isEmpty() && m.beta.skipped.isEmpty()) {
                    e.looks[k] = Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(m.grade)))];
                }
            } catch (RuntimeException x) {
                // no guess for this round, then
            }
        }
        return e;
    }

    /** The problem as it stands after k holds have come off. */
    private static Problem elimRound(Elim e, int k, int angle) {
        java.util.Set<String> off = new java.util.HashSet<>(e.out.subList(0, Math.min(k, e.out.size())));
        Problem p = new Problem();
        for (String h : e.base.start) if (!off.contains(h)) p.start.add(h);
        for (String h : e.base.moves) if (!off.contains(h)) p.moves.add(h);
        for (String h : e.base.end) if (!off.contains(h)) p.end.add(h);
        int n = handHolds(p);
        p.name = "Eliminate \u00B7 " + n + " holds";
        p.grade = e.looks != null && k < e.looks.length && e.looks[k] != null ? e.looks[k] : e.base.grade;
        p.angle = angle;
        p.setter = AI_SETTER;
        p.date = "";
        p.holdsChanged();
        return p;
    }

    private void showElim() {
        if (elim == null) return;
        Problem p = elimRound(elim, elim.gone, elim.angle);
        elim.shown = p;
        select(p);
        if (!autoLight) light(p, false);
    }

    private void showElimBar() {
        final int left = handHolds(elim.shown), round = elim.gone + 1;
        String look = elim.looks != null && elim.gone < elim.looks.length && elim.looks[elim.gone] != null
                ? " \u00B7 looks like " + elim.looks[elim.gone] : "";
        boolean last = elim.gone >= elim.out.size();
        String text = "Eliminate \u00B7 " + left + " holds" + look + (last ? " \u00B7 the last round" : " \u00B7 round " + round);
        Runnable back = () -> {
            if (elim == null) return;
            if (elim.gone == 0) {
                toast("All the holds are on");
                return;
            }
            elim.gone--;
            showElim();
        };
        Runnable stop = () -> {
            elim = null;
            showModes();
        };
        if (last) {
            final int g = elim.grade, ang = elim.angle, n = elim.holds;
            modeBox.addView(modeRow(text, "New game", (Runnable) () -> startEliminate(g, ang, n), "Put one back", back, "\u2715", stop));
        } else {
            modeBox.addView(modeRow(text, "Take one off", (Runnable) () -> {
                if (elim == null || elim.gone >= elim.out.size()) return;
                String t = elim.out.get(elim.gone);
                elim.gone++;
                toast("Off: " + pretty(t));
                showElim();
            }, "Put one back", back, "\u2715", stop));
        }
    }

    // ------------------------------------------------------------------ the add-on game
    // The climbers take turns. Each climbs everything so far and then adds one hold; whoever
    // falls gets a strike, and three strikes is out. The wall shows the problem as it grows.

    private final List<String> addOnHolds = new ArrayList<>(), addOnNames = new ArrayList<>();
    private int[] addOnStrikes = new int[0];
    private int addOnTurn;
    private boolean addOnSimon;     // from memory: the wall shows only the newest hold
    private final Runnable simonBack = () -> {
        if (picking == 3 && addOnSimon) addOnWall();
    };

    private void askAddOn(final boolean simon) {
        final EditText names = new EditText(this);
        names.setSingleLine(true);
        names.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        String me = prefs.getString("userName", "").trim();
        names.setText(prefs.getString("addOnNames", (me.isEmpty() ? "Climber 1" : me) + ", Climber 2"));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), 0);
        TextView how = new TextView(this);
        how.setText((simon ? "Add-on from memory. Take turns: climb everything so far, then tap one new hold on the board to add it. "
                + "The wall lights only the newest hold; the screen shows them all, numbered, for whoever is judging. \"Show\" lights "
                + "the whole climb for five seconds. Fall, or use a hold that isn't in it, and you get a strike: three and you're out. "
                : "Take turns. Climb everything so far, then tap one new hold on the board to add it. Fall, and you "
                + "get a strike: three and you're out. ") + "The first two holds are the start.\n\nWho is climbing? (names with commas)");
        how.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        box.addView(how);
        box.addView(names, new LinearLayout.LayoutParams(-1, -2));
        new Dlg(this)
                .setTitle(simon ? "\uD83C\uDFAE Simon" : "\uD83C\uDFAE Add-on")
                .setView(box)
                .setPositiveButton("Start", (d, w) -> {
                    hideKeyboard();
                    addOnNames.clear();
                    for (String n : names.getText().toString().split(",")) {
                        n = Problem.clean(n).trim();
                        if (!n.isEmpty() && addOnNames.size() < 6) addOnNames.add(n.length() > 14 ? n.substring(0, 14) : n);
                    }
                    if (addOnNames.size() < 2) {
                        toast("It takes at least two climbers");
                        return;
                    }
                    prefs.edit().putString("addOnNames", android.text.TextUtils.join(", ", addOnNames)).apply();
                    addOnHolds.clear();
                    addOnLog.clear();
                    addOnStrikes = new int[addOnNames.size()];
                    addOnTurn = 0;
                    addOnSimon = simon;
                    startPick(3);
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    private void showAddOnBar() {
        if (addOnNames.isEmpty()) return;
        int n = addOnHolds.size();
        StringBuilder t = new StringBuilder(addOnSimon ? "Simon \u00B7 " : "Add-on \u00B7 ").append(n).append(n == 1 ? " hold" : " holds").append("\n");
        t.append(addOnNames.get(addOnTurn)).append(n < 2 ? ": tap a start hold"
                : addOnSimon ? ": climb it from memory, then tap a hold to add" : ": climb it, then tap a hold to add");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < addOnStrikes.length; i++) {
            if (addOnStrikes[i] > 0) s.append(s.length() == 0 ? "\n" : " \u00B7 ").append(addOnNames.get(i)).append(' ')
                    .append(addOnStrikes[i] >= 3 ? ": out" : addOnStrikes[i] == 1 ? ": 1 fall" : ": " + addOnStrikes[i] + " falls");
        }
        if (addOnSimon) {
            modeBox.addView(modeRow(t.append(s), "Fell", (Runnable) this::addOnFell, "Undo", (Runnable) this::addOnUndo, "Show", (Runnable) () -> {
                // The whole climb on the wall for five seconds, then only the newest hold again.
                if (touring || pickShown.holdCount() == 0) return;
                for (Map.Entry<BleLink, String> e : frames(pickShown).entrySet()) e.getKey().send(e.getValue());
                main.removeCallbacks(simonBack);
                main.postDelayed(simonBack, 5000);
            }, "Save", (Runnable) this::addOnSave, "\u2715", (Runnable) this::addOnAskQuit));
            return;
        }
        modeBox.addView(modeRow(t.append(s), "Fell", (Runnable) this::addOnFell, "Undo", (Runnable) this::addOnUndo,
                "Save", (Runnable) this::addOnSave, "\u2715", (Runnable) this::addOnAskQuit));
    }

    /** What happened, newest last: whose turn it was, +100 when a hold went on (else that climber fell). */
    private final List<Integer> addOnLog = new ArrayList<>();

    /** Takes back the last thing: the hold added, or the fall. */
    private void addOnUndo() {
        if (addOnLog.isEmpty()) return;
        int last = addOnLog.remove(addOnLog.size() - 1);
        if (last >= 100) {
            if (!addOnHolds.isEmpty()) addOnHolds.remove(addOnHolds.size() - 1);
            addOnTurn = last - 100;
            addOnChanged();
        } else {
            if (addOnStrikes[last] > 0) addOnStrikes[last]--;
            addOnTurn = last;
            showModes();
        }
    }

    /** Leaving loses the game: ask once there is something to lose. */
    private void addOnAskQuit() {
        addOnAskQuit(() -> { });
    }

    private void addOnAskQuit(final Runnable then) {
        if (addOnHolds.size() < 2) {
            addOnQuit();
            then.run();
            return;
        }
        new Dlg(this)
                .setMessage("End the add-on game? Its " + addOnHolds.size() + " holds are lost unless you save it.")
                .setPositiveButton("End it", (d, w) -> {
                    addOnQuit();
                    then.run();
                })
                .setNegativeButton("Keep playing", null)
                .show();
    }

    /** Out of the game: the wall shows the open problem again, or nothing. */
    private void addOnQuit() {
        addOnHolds.clear();
        endPick(false);
        if (touring) return;
        if (current != null) light(current, false);
        else for (BleLink l : messageLinks()) l.send("l##");
    }

    private void addOnNext(int by) {
        for (int i = 0; i < addOnNames.size(); i++) {
            addOnTurn = (addOnTurn + by + addOnNames.size()) % addOnNames.size();
            if (addOnStrikes[addOnTurn] < 3) return;
        }
    }

    private void addOnTap(String token) {
        if (addOnHolds.contains(token)) {
            toast("That hold is in it already");
            return;
        }
        if (isMixed()) {
            // One light, one hold.
            String set = Board.setOf(token, setup);
            for (String o : addOnHolds) {
                if (Board.side(Board.setOf(o, setup)) == Board.side(set) && Board.holdOf(o).equals(Board.holdOf(token))) {
                    toast(pretty(token) + " and " + pretty(o) + " share one light, so only one of them can be in it.");
                    return;
                }
            }
        }
        addOnLog.add(100 + addOnTurn);
        addOnHolds.add(token);
        if (addOnHolds.size() >= 2) addOnNext(1);
        addOnChanged();
    }

    private void addOnFell() {
        if (addOnHolds.size() < 2) return;
        addOnLog.add(addOnTurn);
        addOnStrikes[addOnTurn]++;
        int alive = 0, last = 0;
        for (int i = 0; i < addOnStrikes.length; i++) {
            if (addOnStrikes[i] < 3) {
                alive++;
                last = i;
            }
        }
        if (alive <= 1) {
            new Dlg(this)
                    .setTitle(addOnNames.get(last) + " wins!")
                    .setMessage(addOnHolds.size() + " holds. Save it as a problem?")
                    .setPositiveButton("Save it", (d, w) -> addOnSave())
                    .setNegativeButton("No", (d, w) -> addOnQuit())
                    .show();
            return;
        }
        addOnNext(1);
        showModes();
    }

    private void addOnChanged() {
        fillPick();
        simonDraw();
        board.invalidate();
        showModes();
        addOnWall();
    }

    /** Simon: on the screen every hold has its number, for whoever is judging. */
    private void simonDraw() {
        if (picking != 3 || !addOnSimon || board == null) return;
        Map<String, String> labels = new LinkedHashMap<>();
        for (int i = 0; i < addOnHolds.size(); i++) labels.put(addOnHolds.get(i), String.valueOf(i + 1));
        board.setBeta(labels, null);
    }

    /** The add-on game's holds on the wall; in Simon only the newest one (the two start holds at first). */
    private void addOnWall() {
        main.removeCallbacks(simonBack);
        if (touring || pickShown.holdCount() == 0) return;
        Problem show = pickShown;
        int n = addOnHolds.size();
        if (addOnSimon && n > 2) {
            show = new Problem();
            show.end.add(addOnHolds.get(n - 1));
            show.holdsChanged();
        }
        for (Map.Entry<BleLink, String> e : frames(show).entrySet()) e.getKey().send(e.getValue());
    }

    /** Into the editor, to give it a name and a grade. */
    private void addOnSave() {
        if (addOnHolds.size() < 3) {
            toast("It needs at least three holds to be a problem");
            return;
        }
        Problem p = copyOf(pickShown, true);
        p.name = (addOnSimon ? "Simon " : "Add-on ") + new java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(new java.util.Date());
        p.angle = prefs.getInt("draftAngle", 40) == 25 ? 25 : 40;
        p.grade = "6A";
        p.id = "";
        p.mine = true;
        p.setter = android.text.TextUtils.join(" & ", addOnNames);
        endPick(false);
        editingOriginal = null;
        aiLast = null;
        startEditing(p);
    }

    // ------------------------------------------------------------------ light test
    // Every light on, or one column after the other, to find one that has died. Works with the
    // MoonBoard's own LED box and with the Pi: it is sent like a problem.

    private int lightTest, lightTestCol, lightTestColour;
    private final Runnable lightTestStep = () -> {
        if (lightTest != 2) return;
        lightTestCol = (lightTestCol + 1) % (Board.COLS * messageLinks().length);
        lightTestFrame();
        showModes();
    };

    private void askLightTest() {
        new Dlg(this)
                .setTitle("Light test \u00B7 " + boardSaid(setup, Board.gym))
                .setItems(new String[]{"One column after the other", "Every light at once"}, (d, w) -> leaveDraft(() -> {
                    boolean own = false;        // MoonBoard's own LED box is among the boards to light
                    for (BleLink l : messageLinks()) own |= l != linkB;
                    if (w == 1 && own && !lightTestSure) {
                        new Dlg(this)
                                .setMessage("This lights every light at once. MoonBoard's own LED box and its power supply "
                                        + "may not be made for that. Watch the wall, and stop the test if the lights dim, "
                                        + "flicker or go out. \"One column after the other\" is the gentle test.")
                                .setPositiveButton("Light them all", (d2, w2) -> {
                                    lightTestSure = true;
                                    startLightTest(1);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                        return;
                    }
                    startLightTest(w);
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean lightTestSure;      // "every light" on MoonBoard's own box was agreed to this session

    private void startLightTest(int w) {
        endModes();
        stopMessage(false);
        stopRest(-1);
        main.removeCallbacks(partyTick);
        partyEnd = 0;
        boolean any = false;
        for (BleLink l : messageLinks()) {
            l.wake();
            any |= l.isSet();
        }
        if (!any) {
            toast("No board connected. Tap the dot" + (links().length > 1 ? "s" : "") + " at the top first.");
            return;
        }
        lightTest = w == 0 ? 2 : 1;
        lightTestCol = 0;
        lightTestFrame();
        showModes();
    }


    private void lightTestFrame() {
        main.removeCallbacks(lightTestStep);
        if (lightTest == 0) return;
        BleLink[] ls = messageLinks();
        final int rows = Board.rows(setup);
        char mark = "SPE".charAt(lightTestColour);
        for (int i = 0; i < ls.length; i++) {
            StringBuilder b = new StringBuilder();
            for (int c = 0; c < Board.COLS; c++) {
                if (lightTest == 2 && i * Board.COLS + c != lightTestCol) continue;
                for (int r = 1; r <= rows; r++) b.append(b.length() == 0 ? "" : ",").append(mark).append(Board.ledIndex(c, r, rows));
            }
            overlay(ls[i], b.length() == 0 ? "l##" : ledFlags(false) + "l#" + b + "#");
        }
        if (lightTest == 2) main.postDelayed(lightTestStep, 2500);
        showModes();
    }

    private void stopLightTest() {
        if (lightTest == 0) return;
        lightTest = 0;
        main.removeCallbacks(lightTestStep);
        endOverlay(true);
        showModes();
    }

    // ------------------------------------------------------------------ games
    private void showGames() {
        final AlertDialog[] dlg = new AlertDialog[1];
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(6), dp(2), dp(6), dp(8));
        gameHead(p, "On your own");
        gameRow(p, dlg, "Lights out", "learn the problem, then the wall goes dark", () -> leaveDraft(this::askLightsOut));
        gameRow(p, dlg, "On the minute", "a new problem every minute or two", () -> leaveDraft(this::askMinute));
        gameRow(p, dlg, "Mystery grade", "climb it, then guess its grade", () -> leaveDraft(this::askMystery));
        gameRow(p, dlg, "Handicap dice", "a rule thrown for the open problem", () -> leaveDraft(this::startDice));
        gameRow(p, dlg, "Twins and mirrors", "the open problem on your other holds, and mirrored", () -> leaveDraft(() -> startVary(current)));
        gameHead(p, "Together");
        gameRow(p, dlg, "Duel with handicap", "each at their own grade, points for few tries", () -> leaveDraft(this::askDuel));
        gameRow(p, dlg, "H-O-R-S-E", "set one; whoever can't repeat it takes a letter", () -> leaveDraft(this::askHorse));
        gameRow(p, dlg, "Endurance duel", "two endless climbs side by side, faster and faster", () -> leaveDraft(this::askRace));
        gameRow(p, dlg, "Pointer", "tap holds and the lights lead the climber", () -> leaveDraft(this::startPointer));
        gameRow(p, dlg, "Simon", "add-on from memory: only the newest hold is lit", () -> leaveDraft(() -> askAddOn(true)));
        gameRow(p, dlg, "Add-on", "take turns adding a hold", () -> leaveDraft(() -> askAddOn(false)));
        gameRow(p, dlg, "Eliminate", "an AI climb loses a hold every round", () -> leaveDraft(this::askEliminate));
        gameHead(p, "Lights");
        gameRow(p, dlg, "\uD83D\uDCAC Message", "write on the wall in lights", () -> leaveDraft(this::showMessage));
        gameRow(p, dlg, "\uD83C\uDF89 Party lights", "", this::startParty);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        dlg[0] = new Dlg(this)
                .setTitle("\uD83C\uDFAE Games")
                .setView(sv)
                .setNegativeButton("Close", null)
                .show();
    }

    private void gameHead(LinearLayout to, String text) {
        TextView t = new TextView(this);
        t.setText(text.toUpperCase(Locale.ROOT));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.rgb(120, 120, 125));
        t.setPadding(dp(14), dp(12), dp(14), dp(2));
        to.addView(t);
    }

    private void gameRow(LinearLayout to, final AlertDialog[] dlg, String title, String what, final Runnable run) {
        TextView t = new TextView(this);
        SpannableStringBuilder s = new SpannableStringBuilder();
        append(s, title, new StyleSpan(Typeface.BOLD));
        if (!what.isEmpty()) {
            s.append("\n");
            append(s, what, new RelativeSizeSpan(0.85f), new ForegroundColorSpan(Color.rgb(95, 95, 100)));
        }
        t.setText(s);
        t.setTextColor(Color.rgb(28, 28, 32));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setMinHeight(dp(48));
        t.setGravity(Gravity.CENTER_VERTICAL);
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        t.setBackgroundResource(tv.resourceId);
        t.setOnClickListener(x -> {
            if (dlg[0] != null) dlg[0].dismiss();
            run.run();
        });
        to.addView(t, new LinearLayout.LayoutParams(-1, -2));
    }

    // ------------------------------------------------------------------ games that run on problems
    // Lights out, On the minute, Mystery grade, the handicap dice, twins and mirrors, the duel
    // and H-O-R-S-E all put problems on the board and keep a line in the bar while they last.
    // Nothing of a game is saved unless its Save button is used.

    /** A game that runs on the open problem, or on problems it puts up itself. */
    private abstract class Play {
        /** The problem the game put on screen. Any other one was opened by hand. */
        Problem up;

        /** Adds the game's line to the bar. */
        abstract void bar();

        /** Another problem was opened by hand. False: that ends the game. */
        boolean opened(Problem p) {
            return false;
        }

        /** True: opening the editor or the AI setter doesn't end the game (that is how a problem for it gets made). */
        boolean keeps() {
            return false;
        }

        /** Out of it and on to something else; a game with a score asks first. */
        void leave(Runnable then) {
            quitPlay();
            then.run();
        }

        /** The question before a game with a score ends. */
        final void askLeave(String question, final Runnable then) {
            new Dlg(MainActivity.this)
                    .setMessage(question)
                    .setPositiveButton("End it", (d, x) -> {
                        quitPlay();
                        then.run();
                    })
                    .setNegativeButton("Keep playing", null)
                    .show();
        }

        /** Its timers off, the wall as it was. */
        void stop() {
        }
    }

    private Play play;

    /** Whatever else is going on ends: a new game begins. */
    private void newGame() {
        endPlay();
        endModes();
    }

    private void endPlay() {
        if (play == null) return;
        Play p = play;
        play = null;
        p.stop();
    }

    /** Out of a game by its own button. */
    private void quitPlay() {
        endPlay();
        showProblem(current);
        showModes();
    }

    /** A game's problem goes on the board and on the wall. */
    private void playShow(Play g, Problem p) {
        if (p == null) return;
        g.up = p;
        int at = shown.indexOf(p);
        select(p);
        if (!autoLight) light(p, false);
        if (at >= 0 && list != null) {
            list.setItemChecked(at, true);
            list.setSelection(Math.max(0, at - 2));
        }
    }

    private boolean wallIsDark;

    /** The wall dark for now (the problem comes back with wallBack). @param screen the holds off the app's board too */
    private void wallDark(boolean screen) {
        stopLightTest();
        closeBeta();
        wallIsDark = true;
        // A rest timer keeps the wall until it is done (keepDark puts the dark on after it).
        if (!touring && !resting()) for (Map.Entry<BleLink, String> e : frames(new Problem()).entrySet()) overlay(e.getKey(), e.getValue());
        if (board != null) board.setDark(screen);
    }

    private void wallBack() {
        if (board != null) board.setDark(false);
        if (!wallIsDark) return;
        wallIsDark = false;
        if (!resting()) endOverlay(true);
    }

    /** Still dark: again after a rest timer had the wall, or a box came back showing the problem. */
    private void keepDark() {
        if (!wallIsDark || touring) return;
        if (overlayWant.isEmpty() && !resting()) {
            for (Map.Entry<BleLink, String> e : frames(new Problem()).entrySet()) overlay(e.getKey(), e.getValue());
        } else {
            pumpOverlay();
        }
    }

    /** The wall shows the open problem again, or nothing. */
    private void wallToCurrent() {
        if (touring) return;
        if (current != null) light(current, false);
        else for (BleLink l : messageLinks()) l.send("l##");
    }

    private interface Got {
        void got(Problem p);
    }

    private boolean gameCancelled;      // while a game is told there is no problem: because Cancel was tapped

    /** The AI setter can set on the board on screen (on a wall built differently from ours, only on one board at a time). */
    private boolean aiCan() {
        return tool("ai") && !(isMixed() && !Board.isDefaultLayout());
    }

    private int gameAngle() {
        return fAngle == 2 ? 25 : 40;
    }

    /**
     * A new AI problem for a game, on the board on screen. Nothing is saved.
     *
     * @param wait what to say while it is made; null to make it quietly
     * @param then gets the problem on the main thread, or null if none could be made
     */
    private void gameAi(int grade, final int angle, String wait, final Got then) {
        final boolean mix = isMixed();
        final String boardKey = setup;
        final AiParams a = new AiParams();
        a.target = Board.gym ? setup : mix ? AI_MIX : setup;
        a.grade = Math.max(0, Math.min(Maker.MAX_GRADE, grade));
        a.angle = angle;
        a.length = 3;
        a.reach = Math.max(1, Math.min(11, prefs.getInt("aiReach", 6)));
        a.feel = prefs.getInt("aiFeel", 0);
        a.temperature = 1.0f;
        a.jugs = Board.jugs;
        final Map<String, boolean[]> walls = new HashMap<>();
        final Map<String, boolean[]> jugWalls = a.jugs ? new HashMap<String, boolean[]>() : null;
        for (String s : mix ? Board.HOME_SETUPS : new String[]{setup}) {
            walls.put(s, wallOf(s));
            if (jugWalls != null) jugWalls.put(s, jugsOf(s));
        }
        final List<Problem> known = new ArrayList<>(mine);
        if (!mix) known.addAll(builtIn);
        final int gen = ++aiGeneration;
        final AlertDialog box = wait == null ? null : new Dlg(this)
                .setMessage(wait)
                .setNegativeButton("Cancel", (d, w) -> {
                    aiGeneration++;
                    if (aiTask != null) aiTask.cancel(true);
                    gameCancelled = true;
                    then.got(null);
                    gameCancelled = false;
                })
                .setCancelable(false)
                .show();
        aiTask = ai.submit(() -> {
            Problem made = null;
            try {
                AiOut o = makeAi(a, walls, jugWalls, known);
                if (o != null) made = o.problem;
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "a game's problem", e);
            }
            final Problem p = made;
            main.post(() -> {
                if (destroyed) return;
                if (box != null) box.dismiss();
                if (gen != aiGeneration || !boardKey.equals(setup)) return;
                then.got(p);
            });
        });
    }

    /** The problems in the list, as it is filtered, with grades in this range. */
    private List<Problem> listPool(int from, int to) {
        List<Problem> out = new ArrayList<>();
        for (Problem p : shown) {
            int r = p.gradeRank();
            if (r >= from && r <= to && p.holdCount() >= 3) out.add(p);
        }
        return out;
    }

    /** Another problem of the list, picked by chance. */
    private Problem randomOther() {
        if (shown.isEmpty()) return null;
        for (int i = 0; i < 8; i++) {
            Problem p = shown.get(rnd.nextInt(shown.size()));
            if (p != current || shown.size() == 1) return p;
        }
        return shown.get(0);
    }

    /** A problem's holds, name, grade and angle, as a problem that is nobody's yet. */
    private static Problem holdsCopy(Problem p) {
        Problem c = new Problem();
        c.name = p.name;
        c.grade = p.grade;
        c.setter = "";
        c.date = "";
        c.angle = p.angle;
        int k = 0;
        for (List<String> from : java.util.Arrays.asList(p.start, p.moves, p.end, p.feet)) {
            List<String> to = k == 0 ? c.start : k == 1 ? c.moves : k == 2 ? c.end : c.feet;
            for (String t : from) {
                String s = Board.canonicalToken(t);
                to.add(s == null ? t : s);
            }
            k++;
        }
        c.holdsChanged();
        return c;
    }

    /** Saves a new problem of ours without the editor, with its copy for the other angle. */
    private boolean saveOwn(Problem p) {
        if (!canChange()) return false;
        for (Problem o : mine) {
            if (!o.deleted && o.key() == p.key()) {
                toast("You have this one already: \"" + o.name + "\"");
                return false;
            }
        }
        p.mine = true;
        p.deleted = false;
        p.id = UUID.randomUUID().toString();
        p.modified = stamp(0);
        if (p.setter == null || p.setter.isEmpty()) p.setter = prefs.getString("userName", "");
        p.date = today();
        p.holdsChanged();
        Problem twin = atOtherAngle(p, null);
        mine.add(0, p);
        mine.add(1, twin);
        if (!persistMine()) {
            mine.remove(twin);
            mine.remove(p);
            return false;
        }
        testSaved = p;
        refilterNow();
        toast("Saved \"" + p.name + "\" for " + p.angle + "\u00B0 (" + p.grade + ") and for " + twin.angle + "\u00B0 (" + twin.grade
                + "). Find it under Filters \u2192 Show \u2192 My problems.");
        return true;
    }

    private List<String> namesOf(String text, int most) {
        List<String> out = new ArrayList<>();
        for (String n : text.split(",")) {
            n = Problem.clean(n).trim();
            if (!n.isEmpty() && out.size() < most) out.add(n.length() > 14 ? n.substring(0, 14) : n);
        }
        return out;
    }

    private EditText namesBox() {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        String me = prefs.getString("userName", "").trim();
        e.setText(prefs.getString("addOnNames", (me.isEmpty() ? "Climber 1" : me) + ", Climber 2"));
        return e;
    }

    private LinearLayout gameBox(String intro) {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        TextView t = new TextView(this);
        t.setText(intro);
        t.setTextColor(Color.rgb(50, 50, 55));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(dp(4), dp(4), dp(4), dp(6));
        p.addView(t);
        return p;
    }

    private void onPick(Spinner s, final Runnable r) {
        s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) {
                r.run();
            }

            public void onNothingSelected(android.widget.AdapterView<?> a) {
            }
        });
    }

    private boolean gameReady() {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return false;
        }
        return true;
    }

    // ---- lights out: the problem shows for a few seconds, then the wall and the screen go dark

    private final class LightsOut extends Play {
        final int secs;
        int stage;              // 0 learning it, 1 dark, 2 a peek
        long until;
        int peeks, said = -1;
        TextView line;
        final Runnable tick = this::tick;

        LightsOut(int secs) {
            this.secs = secs;
        }

        void begin(Problem p) {
            main.removeCallbacks(tick);
            wallBack();
            stage = 0;
            peeks = 0;
            if (p == null) {
                showModes();
                return;
            }
            until = SystemClock.uptimeMillis() + secs * 1000L;
            light(p, false);
            showModes();
            main.postDelayed(tick, 200);
        }

        void tick() {
            main.removeCallbacks(tick);
            if (play != this || destroyed) return;
            long now = SystemClock.uptimeMillis();
            if (stage != 1 && now >= until) {
                stage = 1;
                wallDark(true);
                endBeep(120);
                showModes();
            }
            if (stage == 1) {
                keepDark();
                main.postDelayed(tick, 1000);
                return;
            }
            int s = (int) ((until - now + 999) / 1000);
            if (s != said && line != null) {
                said = s;
                line.setText(text());
            }
            main.postDelayed(tick, 200);
        }

        String text() {
            if (current == null) return "Lights out \u00B7 open a problem";
            if (stage == 1) {
                return "Lights out \u00B7 climb it from memory" + (peeks == 0 ? "" : " \u00B7 " + peeks + (peeks == 1 ? " peek" : " peeks"));
            }
            long s = Math.max(0, (until - SystemClock.uptimeMillis() + 999) / 1000);
            return (stage == 2 ? "Lights out \u00B7 a peek \u00B7 dark again in " : "Lights out \u00B7 learn it \u00B7 dark in ") + s + " s";
        }

        void next() {
            Problem p = randomOther();
            if (p == null) {
                toast("No problems in the list");
                return;
            }
            playShow(this, p);
            up = null;
            begin(p);
        }

        @Override
        void bar() {
            LinearLayout r;
            if (stage == 1) {
                r = modeRow(text(), "Peek", (Runnable) () -> {
                    stage = 2;
                    peeks++;
                    until = SystemClock.uptimeMillis() + 3000;
                    wallBack();
                    showModes();
                    main.postDelayed(tick, 200);
                }, "Again", (Runnable) () -> begin(current), "Next", (Runnable) this::next, "\u2715", (Runnable) MainActivity.this::quitPlay);
            } else {
                r = modeRow(text(), "Dark now", (Runnable) () -> {
                    until = SystemClock.uptimeMillis();
                    tick();
                }, "Next", (Runnable) this::next, "\u2715", (Runnable) MainActivity.this::quitPlay);
            }
            line = (TextView) r.getChildAt(0);
            said = -1;
            modeBox.addView(r);
        }

        @Override
        boolean opened(final Problem p) {
            // Any problem opened while the game is on is played the same way.
            main.post(() -> {
                if (play == this) begin(p);
            });
            return true;
        }

        @Override
        void stop() {
            main.removeCallbacks(tick);
            wallBack();
        }
    }

    private void askLightsOut() {
        if (!gameReady()) return;
        final int[] secs = {5, 10, 15, 20, 30};
        String[] names = new String[secs.length];
        for (int i = 0; i < secs.length; i++) names[i] = secs[i] + " seconds to learn it" + (secs[i] == prefs.getInt("darkSecs", 10) ? "  \u2713" : "");
        new Dlg(this)
                .setTitle("Lights out")
                .setItems(names, (d, w) -> {
                    prefs.edit().putInt("darkSecs", secs[w]).apply();
                    newGame();
                    LightsOut g = new LightsOut(secs[w]);
                    play = g;
                    if (current == null) g.next();
                    else g.begin(current);
                    toast("The problem shows for " + secs[w] + " seconds, then the wall and this screen go dark. "
                            + "Any problem you open is played the same way.");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- on the minute: a new problem every minute or two, for so many rounds

    private final class Minute extends Play {
        final List<Problem> pool;
        final boolean useAi;
        final int from, to, angle, rounds;
        final long gap;
        final List<String> log = new ArrayList<>();
        int round, sent, said = -1, aiFails;
        boolean thisSent, waiting;
        long nextAt, left = -1, began;
        Problem coming;
        TextView line;
        final Runnable tick = this::tick;

        Minute(List<Problem> pool, boolean useAi, int from, int to, int angle, int rounds, long gap) {
            this.pool = pool;
            this.useAi = useAi;
            this.from = from;
            this.to = to;
            this.angle = angle;
            this.rounds = rounds;
            this.gap = gap;
        }

        void start() {
            began = SystemClock.uptimeMillis();
            if (useAi) {
                waiting = true;
                ahead();
                showModes();
            } else {
                advance();
            }
        }

        /** AI problems: the next one is made while this one is climbed. */
        void ahead() {
            gameAi(from + rnd.nextInt(to - from + 1), angle, null, p -> {
                if (play != this) return;
                if (p == null && ++aiFails < 3) {
                    ahead();
                    return;
                }
                if (p != null) aiFails = 0;
                coming = p;
                if (waiting) {
                    waiting = false;
                    advance();
                }
            });
        }

        void advance() {
            main.removeCallbacks(tick);
            if (play != this) return;
            if (round >= rounds) {
                finish();
                return;
            }
            Problem p;
            if (useAi) {
                p = coming;
                coming = null;
                if (p == null) {
                    if (aiFails >= 3) {
                        toast("The AI setter couldn't set one at these grades");
                        finish();
                        return;
                    }
                    waiting = true;
                    showModes();
                    return;
                }
            } else {
                if (pool.isEmpty()) {
                    finish();
                    return;
                }
                p = pool.remove(rnd.nextInt(pool.size()));
            }
            round++;
            thisSent = false;
            left = -1;
            playShow(this, p);
            nextAt = SystemClock.uptimeMillis() + gap;
            endBeep(300);
            if (useAi && round < rounds) ahead();
            showModes();
            main.postDelayed(tick, 200);
        }

        /** The round is over: into the list of what was climbed, and on to the next. */
        void endRound() {
            if (up != null) log.add(round + ".  " + up.name + "  " + up.grade + (thisSent ? "  \u2713" : ""));
            advance();
        }

        void finish() {
            main.removeCallbacks(tick);
            if (play == this) endPlay();
            showModes();
            StringBuilder b = new StringBuilder();
            b.append(log.size()).append(log.size() == 1 ? " problem in " : " problems in ").append(clock(SystemClock.uptimeMillis() - began))
                    .append(" \u00B7 sent ").append(sent).append("\n");
            for (String l : log) b.append("\n").append(l);
            new Dlg(MainActivity.this)
                    .setTitle("On the minute \u00B7 done")
                    .setMessage(b)
                    .setPositiveButton("Close", null)
                    .show();
        }

        void tick() {
            main.removeCallbacks(tick);
            if (play != this || destroyed || left >= 0 || waiting) return;
            long now = SystemClock.uptimeMillis();
            if (now >= nextAt) {
                endRound();
                return;
            }
            int s = (int) ((nextAt - now + 999) / 1000);
            if (s != said) {
                if (said > s && s <= 3) endBeep(70);        // three, two, one
                said = s;
                if (line != null) line.setText(text());
            }
            main.postDelayed(tick, 200);
        }

        String text() {
            if (waiting) return "On the minute \u00B7 setting the " + (round == 0 ? "first" : "next") + " problem\u2026";
            long ms = left >= 0 ? left : nextAt - SystemClock.uptimeMillis();
            return "On the minute \u00B7 " + round + " of " + rounds + " \u00B7 " + (round < rounds ? "next in " : "ends in ") + clock(ms + 999)
                    + (left >= 0 ? " \u00B7 paused" : "") + (sent > 0 ? " \u00B7 sent " + sent : "");
        }

        @Override
        void bar() {
            LinearLayout r = modeRow(text(), thisSent ? "Sent \u2713" : "Sent?", (Runnable) () -> {
                if (waiting) return;
                thisSent = !thisSent;
                sent += thisSent ? 1 : -1;
                showModes();
            }, "Skip", (Runnable) () -> {
                if (!waiting) endRound();
            }, left >= 0 ? "Go" : "Pause", (Runnable) () -> {
                if (waiting) return;
                long now = SystemClock.uptimeMillis();
                if (left >= 0) {
                    nextAt = now + left;
                    left = -1;
                    main.postDelayed(tick, 200);
                } else {
                    left = Math.max(0, nextAt - now);
                }
                showModes();
            }, "\u2715", (Runnable) MainActivity.this::quitPlay);
            line = (TextView) r.getChildAt(0);
            modeBox.addView(r);
        }

        @Override
        void stop() {
            main.removeCallbacks(tick);
        }
    }

    private void askMinute() {
        if (!gameReady()) return;
        LinearLayout p = gameBox("A new problem lights up every minute or two. Climb it, rest for what is left of the time, and go again "
                + "when the next one lights. A beep counts the last three seconds.");
        final boolean ai = aiCan();
        final Spinner src = spinner(ai ? new String[]{"Problems from the list, as it is filtered", "New AI problems (5+ to 7A)"}
                : new String[]{"Problems from the list, as it is filtered"}, clamp(prefs.getInt("minSrc", 0), ai ? 2 : 1));
        p.addView(label("Problems"));
        p.addView(src);
        final Spinner from = spinner(gradeLabels(), clamp(prefs.getInt("minFrom", 3), Grades.FONT.length));
        final Spinner to = spinner(gradeLabels(), clamp(prefs.getInt("minTo", 5), Grades.FONT.length));
        LinearLayout g = row();
        g.addView(label("Grades"));
        g.addView(from, new LinearLayout.LayoutParams(0, -2, 1));
        g.addView(label("to"));
        g.addView(to, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(g);
        final int[] gaps = {60, 90, 120, 180, 240, 300}, counts = {5, 8, 10, 12, 15, 20};
        final Spinner gap = spinner(new String[]{"1:00", "1:30", "2:00", "3:00", "4:00", "5:00"}, clamp(prefs.getInt("minGap", 2), gaps.length));
        final Spinner count = spinner(new String[]{"5", "8", "10", "12", "15", "20"}, clamp(prefs.getInt("minRounds", 2), counts.length));
        LinearLayout t = row();
        t.addView(label("A new one every"));
        t.addView(gap, new LinearLayout.LayoutParams(0, -2, 1));
        t.addView(label("Rounds"));
        t.addView(count, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(t);
        final TextView note = label("");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        p.addView(note);
        final Runnable say = () -> {
            int f = Math.min(from.getSelectedItemPosition(), to.getSelectedItemPosition());
            int h = Math.max(from.getSelectedItemPosition(), to.getSelectedItemPosition());
            int n = counts[count.getSelectedItemPosition()], secs = n * gaps[gap.getSelectedItemPosition()];
            String time = "Takes " + clock(secs * 1000L) + ".";
            if (src.getSelectedItemPosition() == 1) {
                note.setText(time + (h > Maker.MAX_GRADE ? " The AI sets up to 7A." : ""));
            } else {
                int have = listPool(f, h).size();
                note.setText(time + " " + have + (have == 1 ? " problem" : " problems") + " of these grades in the list"
                        + (have < n ? ": it ends when they run out." : "."));
            }
        };
        for (Spinner s : new Spinner[]{src, from, to, gap, count}) onPick(s, say);
        say.run();
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("On the minute")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    int f = Math.min(from.getSelectedItemPosition(), to.getSelectedItemPosition());
                    int h = Math.max(from.getSelectedItemPosition(), to.getSelectedItemPosition());
                    boolean useAi = src.getSelectedItemPosition() == 1;
                    prefs.edit().putInt("minSrc", src.getSelectedItemPosition()).putInt("minFrom", f).putInt("minTo", h)
                            .putInt("minGap", gap.getSelectedItemPosition()).putInt("minRounds", count.getSelectedItemPosition()).apply();
                    List<Problem> pool = useAi ? new ArrayList<Problem>() : listPool(f, h);
                    if (!useAi && pool.isEmpty()) {
                        toast("No problems of " + Grades.FONT[f] + " to " + Grades.FONT[h] + " in the list as it is filtered");
                        return;
                    }
                    if (useAi) {
                        f = Math.min(f, Maker.MAX_GRADE);
                        h = Math.min(h, Maker.MAX_GRADE);
                    }
                    newGame();
                    Minute m = new Minute(pool, useAi, f, h, gameAngle(), counts[count.getSelectedItemPosition()],
                            gaps[gap.getSelectedItemPosition()] * 1000L);
                    play = m;
                    m.start();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- mystery grade: the grade is hidden until you have said what you think it is

    private final class Mystery extends Play {
        final boolean useAi;
        final int from, to, angle;
        final java.util.Set<Long> used = new java.util.HashSet<>();
        Problem real;
        int round, right, close, guess = -1;
        boolean told;

        Mystery(boolean useAi, int from, int to, int angle) {
            this.useAi = useAi;
            this.from = from;
            this.to = to;
            this.angle = angle;
        }

        void next() {
            told = false;
            guess = -1;
            if (useAi) {
                gameAi(from + rnd.nextInt(to - from + 1), angle, "Setting a mystery problem\u2026", p -> {
                    if (play != this) return;
                    if (p == null) {
                        if (!gameCancelled) toast("The AI setter couldn't set one. Try other grades.");
                        quitPlay();
                        return;
                    }
                    put(p);
                });
                return;
            }
            List<Problem> pool = listPool(from, to);
            for (int i = pool.size() - 1; i >= 0; i--) if (used.contains(pool.get(i).key())) pool.remove(i);
            if (pool.isEmpty()) {
                toast(round == 0 ? "No problems of these grades in the list as it is filtered" : "That was every problem of these grades in the list");
                quitPlay();
                return;
            }
            put(pool.get(rnd.nextInt(pool.size())));
        }

        void put(Problem p) {
            real = p;
            used.add(p.key());
            round++;
            Problem m = holdsCopy(p);
            m.name = "Mystery problem " + round;
            m.grade = "?";
            playShow(this, m);
            showModes();
        }

        void ask() {
            final int lo = Math.max(0, from - 2), hi = Math.min(Grades.FONT.length - 1, to + 2);
            String[] g = new String[hi - lo + 1];
            for (int i = 0; i < g.length; i++) g[i] = Grades.label(Grades.FONT[lo + i]);
            new Dlg(MainActivity.this)
                    .setTitle("What grade is it?")
                    .setItems(g, (d, w) -> tell(lo + w))
                    .show();
        }

        void tell(int g) {
            if (told || real == null || play != this) return;
            told = true;
            guess = g;
            int r = Grades.rank(real.grade);
            if (r == g) right++;
            else if (r >= 0 && Math.abs(r - g) == 1) close++;
            playShow(this, real);
            showModes();
        }

        String score() {
            int n = told ? round : round - 1;
            return n <= 0 ? "" : " \u00B7 " + right + " right" + (close > 0 ? ", " + close + " close" : "") + " of " + n;
        }

        @Override
        void bar() {
            if (real == null) return;
            if (!told) {
                modeBox.addView(modeRow("Mystery grade \u00B7 problem " + round + " \u00B7 climb it, then say what you think it is" + score(),
                        "Guess", (Runnable) this::ask, "Skip", (Runnable) this::next, "\u2715", (Runnable) MainActivity.this::quitPlay));
                return;
            }
            int r = Grades.rank(real.grade), off = r < 0 ? -1 : Math.abs(r - guess);
            modeBox.addView(modeRow("You said " + Grades.FONT[guess] + " \u00B7 " + (useAi ? "the setter aimed at " : "it is ") + real.grade
                    + (off == 0 ? " \u00B7 right!" : off == 1 ? " \u00B7 one off" : off > 1 ? " \u00B7 " + off + " off" : "") + score(),
                    "Next", (Runnable) this::next, "\u2715", (Runnable) MainActivity.this::quitPlay));
        }
    }

    private void askMystery() {
        if (!gameReady()) return;
        LinearLayout p = gameBox("A problem lights up with its name and grade hidden. Climb it, then say what grade you think it is.");
        final boolean ai = aiCan();
        final Spinner src = spinner(ai ? new String[]{"Problems from the list, as it is filtered", "New AI problems (5+ to 7A)"}
                : new String[]{"Problems from the list, as it is filtered"}, clamp(prefs.getInt("mysSrc", 0), ai ? 2 : 1));
        p.addView(label("Problems"));
        p.addView(src);
        final Spinner from = spinner(gradeLabels(), clamp(prefs.getInt("mysFrom", 1), Grades.FONT.length));
        final Spinner to = spinner(gradeLabels(), clamp(prefs.getInt("mysTo", 7), Grades.FONT.length));
        LinearLayout g = row();
        g.addView(label("Grades"));
        g.addView(from, new LinearLayout.LayoutParams(0, -2, 1));
        g.addView(label("to"));
        g.addView(to, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(g);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Mystery grade")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    int f = Math.min(from.getSelectedItemPosition(), to.getSelectedItemPosition());
                    int h = Math.max(from.getSelectedItemPosition(), to.getSelectedItemPosition());
                    boolean useAi = src.getSelectedItemPosition() == 1;
                    prefs.edit().putInt("mysSrc", src.getSelectedItemPosition()).putInt("mysFrom", f).putInt("mysTo", h).apply();
                    if (useAi) {
                        f = Math.min(f, Maker.MAX_GRADE);
                        h = Math.min(h, Maker.MAX_GRADE);
                    }
                    newGame();
                    Mystery m = new Mystery(useAi, f, h, gameAngle());
                    play = m;
                    m.next();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- handicap dice: one throw gives the open problem a rule

    private final class Dice extends Play {
        Problem base;
        Games.Rule rule;
        String outHold = "";
        long darkAt;
        boolean dark;
        int said = -1;
        TextView line;
        final Runnable tick = this::tick;

        void roll() {
            main.removeCallbacks(tick);
            wallBack();
            dark = false;
            darkAt = 0;
            if (base == null) return;
            Problem mirror = mirrorHere(base);
            rule = Games.roll(rnd, base.moves.size() >= 2, mirror != null, rule);
            Problem show = base;
            outHold = "";
            if (rule.kind == Games.HOLD_OUT) {
                String t = base.moves.get(rnd.nextInt(base.moves.size()));
                show = holdsCopy(base);
                show.moves.remove(t);
                show.holdsChanged();
                show.name = base.name + " without " + pretty(t);
                outHold = pretty(t);
            } else if (rule.kind == Games.MIRROR) {
                show = mirror;
                show.name = base.name + " (mirror)";
            }
            playShow(this, show);
            if (rule.kind == Games.DARK) {
                darkAt = SystemClock.uptimeMillis() + 10000;
                main.postDelayed(tick, 200);
            }
            showModes();
        }

        void tick() {
            main.removeCallbacks(tick);
            if (play != this || destroyed || darkAt == 0) return;
            long now = SystemClock.uptimeMillis();
            if (!dark && now >= darkAt) {
                dark = true;
                wallDark(true);
                endBeep(120);
                showModes();
            }
            if (dark) {
                keepDark();
                main.postDelayed(tick, 1000);
                return;
            }
            int s = (int) ((darkAt - now + 999) / 1000);
            if (s != said && line != null) {
                said = s;
                line.setText(text());
            }
            main.postDelayed(tick, 200);
        }

        String text() {
            if (rule == null) return "\uD83C\uDFB2 Handicap dice \u00B7 open a problem";
            String what = rule.kind == Games.HOLD_OUT ? rule.text + " " + outHold
                    : rule.kind == Games.DARK ? (dark ? "climb it from memory" : "dark in " + Math.max(0, (darkAt - SystemClock.uptimeMillis() + 999) / 1000) + " s")
                    : rule.text;
            return "\uD83C\uDFB2 " + rule.title + " \u00B7 " + what;
        }

        @Override
        void bar() {
            LinearLayout r = modeRow(text(), "Roll", (Runnable) this::roll, "Next problem", (Runnable) () -> {
                Problem p = randomOther();
                if (p == null) return;
                base = p;
                roll();
            }, "\u2715", (Runnable) MainActivity.this::quitPlay);
            line = (TextView) r.getChildAt(0);
            said = -1;
            modeBox.addView(r);
        }

        @Override
        boolean opened(final Problem p) {
            main.post(() -> {
                if (play != this) return;
                base = p;
                roll();
            });
            return true;
        }

        @Override
        void stop() {
            main.removeCallbacks(tick);
            wallBack();
        }
    }

    private void startDice() {
        if (!gameReady()) return;
        Problem p = current != null ? current : randomOther();
        if (p == null) {
            toast("Open a problem first: the dice give it a rule");
            return;
        }
        newGame();
        Dice g = new Dice();
        play = g;
        g.base = p;
        g.roll();
    }

    // ---- twins and mirrors: the open problem on the wall's other holds, and flipped (Games.variants)

    /** A version from Games.variants as a problem of the board on screen; null if it belongs on another board. */
    private Problem variantHere(Games.Variant v) {
        if (v.problem == null) return null;
        if (Board.gym || isMixed()) return holdsCopy(v.problem);
        if (v.set == null || !v.set.equals(setup)) return null;
        return holdsCopy(Games.plain(v.problem));
    }

    /** The problem flipped left to right on the board on screen, if that can be made. */
    private Problem mirrorHere(Problem p) {
        for (Games.Variant v : Games.variants(p, setup)) {
            if (!v.mirror || v.problem == null) continue;
            Problem h = variantHere(v);
            if (h != null) return h;
        }
        return null;
    }

    private final class Vary extends Play {
        final Problem base;
        final String baseSet;
        final List<Games.Variant> can, not;
        final Map<Games.Variant, String> looks = new java.util.concurrent.ConcurrentHashMap<>();
        final List<TextView> captions = new ArrayList<>();
        int at = -1;
        AlertDialog box;

        Vary(Problem base, List<Games.Variant> can, List<Games.Variant> not) {
            this.base = base;
            this.can = can;
            this.not = not;
            baseSet = isMixed() ? null : setup;
        }

        /** What each version looks like for a grade, worked out behind the scenes. */
        void guess() {
            final int angle = base.angle == 25 ? 25 : 40;
            final boolean gymNow = Board.gym;
            final String key = setup;
            ai.execute(() -> {
                try {
                    holdInfo();
                } catch (Exception e) {
                    return;
                }
                for (Games.Variant v : can) {
                    try {
                        Maker.Made m = gymNow ? madeOf(v.problem, false, key, angle, null)
                                : v.set != null ? madeOf(Games.plain(v.problem), false, v.set, angle, null)
                                : madeOf(v.problem, true, "mix", angle, null);
                        if (m != null && m.beta != null && !m.beta.steps.isEmpty() && m.beta.skipped.isEmpty()) {
                            looks.put(v, Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(Maker.guess(m, angle))))]);
                        }
                    } catch (RuntimeException e) {
                        // no guess for this one, then
                    }
                }
                main.post(() -> {
                    if (play != this || destroyed) return;
                    captions();
                    if (at >= 0 && up != null && looks.containsKey(can.get(at))) {
                        up.grade = looks.get(can.get(at));
                        showProblem(current);
                    }
                    showModes();
                });
            });
        }

        String caption(Games.Variant v) {
            return v.label + (looks.containsKey(v) ? "\nlooks like " + looks.get(v) : "");
        }

        void captions() {
            for (int i = 0; i < captions.size() && i < can.size(); i++) captions.get(i).setText(caption(can.get(i)));
        }

        /** The name a version is shown and saved under. */
        String nameOf(Games.Variant v) {
            String tag;
            if (v.set == null) tag = v.mirror ? "mirror" : "moved";
            else if (Board.gym || v.set.equals(baseSet)) tag = "mirror";
            else tag = (v.mirror ? "mirror " : "twin ") + Board.shortName(v.set);
            return base.name + " (" + tag + ")";
        }

        /** Every version as a small board to tap. */
        void choose() {
            captions.clear();
            final boolean mix = isMixed();
            final int perRow = mix ? (screenW >= 700 ? 2 : 1) : (screenW >= 700 ? 3 : 2);
            final float high = mix ? 0.84f : Board.rows(setup) == 12 ? 1.14f : 1.64f;
            LinearLayout col = gameBox("\"" + base.name + "\" on the other holds of " + (Board.gym ? "this board" : "your wall")
                    + ", and flipped left to right. Tap one to put it on the board; from there you can light it or save it.");
            col.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout line = null;
            for (int i = 0; i < can.size(); i++) {
                final int index = i;
                final Games.Variant v = can.get(i);
                if (i % perRow == 0) {
                    line = new LinearLayout(MainActivity.this);
                    col.addView(line, new LinearLayout.LayoutParams(-1, -2));
                }
                LinearLayout cell = new LinearLayout(MainActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding(dp(3), dp(4), dp(3), dp(6));
                android.widget.FrameLayout frame = new android.widget.FrameLayout(MainActivity.this) {
                    @Override
                    protected void onMeasure(int w, int h) {
                        int width = View.MeasureSpec.getSize(w);
                        super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(Math.round(width * high), View.MeasureSpec.EXACTLY));
                    }
                };
                BoardView small = new BoardView(MainActivity.this);
                if (Board.gym || mix) small.setProblem(v.problem, setup);
                else small.setProblem(Games.plain(v.problem), v.set);
                frame.addView(small, new android.widget.FrameLayout.LayoutParams(-1, -1));
                View tap = new View(MainActivity.this);        // the small board would take the touch for its own zoom
                tap.setContentDescription(v.label);
                tap.setOnClickListener(x -> {
                    if (box != null) box.dismiss();
                    show(index);
                });
                frame.addView(tap, new android.widget.FrameLayout.LayoutParams(-1, -1));
                cell.addView(frame, new LinearLayout.LayoutParams(-1, -2));
                TextView cap = new TextView(MainActivity.this);
                cap.setText(caption(v));
                cap.setTextColor(Color.rgb(28, 28, 32));
                cap.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                cap.setGravity(Gravity.CENTER_HORIZONTAL);
                cap.setTypeface(Typeface.DEFAULT_BOLD);
                captions.add(cap);
                cell.addView(cap, new LinearLayout.LayoutParams(-1, -2));
                line.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
            }
            for (int i = can.size(); line != null && i % perRow != 0; i++) line.addView(new View(MainActivity.this), new LinearLayout.LayoutParams(0, 1, 1));
            if (!not.isEmpty()) {
                StringBuilder b = new StringBuilder("Not on this wall:");
                for (Games.Variant v : not) b.append("\n\u2022 ").append(v.label).append(": ").append(v.why);
                TextView t = new TextView(MainActivity.this);
                t.setText(b);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                t.setTextColor(Color.rgb(110, 110, 115));
                t.setPadding(dp(6), dp(8), dp(6), dp(4));
                col.addView(t);
            }
            ScrollView sv = new ScrollView(MainActivity.this);
            sv.addView(col);
            testDialogView = sv;
            box = new Dlg(MainActivity.this)
                    .setTitle("Twins and mirrors")
                    .setView(sv)
                    .setNegativeButton("Close", null)
                    .show();
        }

        void show(int i) {
            if (play != this || i < 0 || i >= can.size()) return;
            at = i;
            final Games.Variant v = can.get(i);
            Problem here = variantHere(v);
            if (here != null) {
                put(v, here);
                return;
            }
            // It is on another board of the wall: over to that one.
            final Vary me = this;
            switchBoard(v.set, false);          // ends the game for the moment
            final Runnable open = () -> {
                if (editing) {
                    toast("That board has a problem you haven't saved yet. Save or cancel it, then open Twins and mirrors again.");
                    return;
                }
                if (play != null || !v.set.equals(setup)) return;
                play = me;
                put(v, holdsCopy(Games.plain(v.problem)));
            };
            if (loading) whenLoaded = open;
            else open.run();
        }

        void put(Games.Variant v, Problem here) {
            here.name = nameOf(v);
            here.angle = base.angle;
            here.grade = looks.containsKey(v) ? looks.get(v) : Grades.rank(base.grade) >= 0 ? base.grade : "6B+";
            playShow(this, here);
            showModes();
        }

        void save() {
            if (up == null || at < 0) return;
            saveOwn(holdsCopy(up));
        }

        @Override
        void bar() {
            final int n = can.size();
            if (at < 0) {
                modeBox.addView(modeRow("Twins and mirrors of " + base.name + " \u00B7 " + n + (n == 1 ? " version" : " versions"),
                        "Show them", (Runnable) this::choose, "\u2715", (Runnable) MainActivity.this::quitPlay));
                return;
            }
            Games.Variant v = can.get(at);
            String text = "Twins and mirrors \u00B7 " + (at + 1) + " of " + n + " \u00B7 " + v.label
                    + (looks.containsKey(v) ? " \u00B7 looks like " + looks.get(v) : "");
            modeBox.addView(modeRow(phone || twoPane, text, "\u25C0", (Runnable) () -> show((at + n - 1) % n), "\u25B6", (Runnable) () -> show((at + 1) % n),
                    "Light", (Runnable) () -> light(current, true), "Save", (Runnable) this::save, "All", (Runnable) this::choose,
                    "\u2715", (Runnable) MainActivity.this::quitPlay));
        }
    }

    private void startVary(final Problem p) {
        if (!gameReady()) return;
        if (p == null) {
            toast("Open a problem first: its twins and mirrors are made from it");
            return;
        }
        final List<Games.Variant> can = new ArrayList<>(), not = new ArrayList<>();
        for (Games.Variant v : Games.variants(p, setup)) {
            if (v.problem == null) {
                not.add(v);
                continue;
            }
            // On a single board: a twin has to be on a board you have.
            if (!Board.gym && !isMixed() && (v.set == null || (!v.set.equals(setup) && (Board.isOwn(v.set) || !boardOn(v.set, false))))) continue;
            can.add(v);
        }
        if (can.isEmpty()) {
            toast(not.isEmpty() ? "This problem has no twin or mirror on this wall" : "No twin or mirror of it fits the wall: " + not.get(0).why);
            return;
        }
        newGame();
        if (current != p) select(p);
        Vary g = new Vary(p, can, not);
        g.up = p;
        play = g;
        g.guess();
        g.choose();
        showModes();
    }

    // ---- duel with handicap: each climber gets a problem at their own grade; few tries, many points

    private final class Duel extends Play {
        final List<String> names;
        final int[] grade;
        final int rounds, angle;
        final boolean useAi;
        final int[][] pts;
        final List<Problem> turns = new ArrayList<>();
        final java.util.Set<Long> used = new java.util.HashSet<>();
        int round, who;
        boolean waiting;

        Duel(List<String> names, int[] grade, int rounds, int angle, boolean useAi) {
            this.names = names;
            this.grade = grade;
            this.rounds = rounds;
            this.angle = angle;
            this.useAi = useAi;
            pts = new int[rounds][names.size()];
            for (int[] r : pts) java.util.Arrays.fill(r, -1);
        }

        int total(int i) {
            int t = 0;
            for (int[] r : pts) if (r[i] > 0) t += r[i];
            return t;
        }

        String totals() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < names.size(); i++) b.append(i == 0 ? "" : " \u00B7 ").append(names.get(i)).append(' ').append(total(i));
            return b.toString();
        }

        /** The problem for whoever's go it is. */
        void put() {
            final int index = round * names.size() + who, g = grade[who];
            if (index < turns.size()) {
                playShow(this, turns.get(index));
                showModes();
                return;
            }
            if (useAi) {
                waiting = true;
                showModes();
                gameAi(g, angle, "Setting a problem for " + names.get(who) + "\u2026", p -> {
                    if (play != this) return;
                    waiting = false;
                    if (p == null) {
                        if (!gameCancelled) toast("The AI setter couldn't set one at " + Grades.FONT[g] + ". The duel ends here.");
                        finish();
                        return;
                    }
                    turns.add(p);
                    playShow(this, p);
                    showModes();
                });
                return;
            }
            List<Problem> pool = listPool(g, g);
            for (int i = pool.size() - 1; i >= 0; i--) if (used.contains(pool.get(i).key())) pool.remove(i);
            if (pool.isEmpty()) {
                // None left at the grade itself: one step either side.
                pool = listPool(g - 1, g + 1);
                for (int i = pool.size() - 1; i >= 0; i--) if (used.contains(pool.get(i).key())) pool.remove(i);
            }
            if (pool.isEmpty()) {
                toast("No more problems around " + Grades.FONT[g] + " in the list. The duel ends here.");
                finish();
                return;
            }
            Problem p = pool.get(rnd.nextInt(pool.size()));
            used.add(p.key());
            turns.add(p);
            playShow(this, p);
            showModes();
        }

        void result(int tries) {
            if (waiting || play != this) return;
            pts[round][who] = Games.points(tries);
            if (++who >= names.size()) {
                who = 0;
                round++;
            }
            if (round >= rounds) finish();
            else put();
        }

        /** Takes back the last result: that climber's problem is up again. */
        void back() {
            if (waiting || (round == 0 && who == 0)) return;
            if (who == 0) {
                round--;
                who = names.size() - 1;
            } else {
                who--;
            }
            pts[round][who] = -1;
            put();
        }

        String table() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < names.size(); i++) {
                b.append(names.get(i)).append(" (").append(Grades.FONT[grade[i]]).append("):  ");
                for (int r = 0; r < rounds; r++) b.append(pts[r][i] < 0 ? "\u00B7" : String.valueOf(pts[r][i])).append(r == rounds - 1 ? "" : "  ");
                b.append("   =  ").append(total(i)).append("\n");
            }
            return b.append("\nA flash is 3 points, the second go 2, the third 1.").toString();
        }

        void finish() {
            if (play == this) endPlay();
            showModes();
            if (round == 0 && who == 0) return;     // nobody has climbed yet: nothing to say
            int best = 0, count = 0;
            for (int i = 0; i < names.size(); i++) best = Math.max(best, total(i));
            StringBuilder w = new StringBuilder();
            for (int i = 0; i < names.size(); i++) {
                if (total(i) != best) continue;
                w.append(count++ == 0 ? "" : " and ").append(names.get(i));
            }
            new Dlg(MainActivity.this)
                    .setTitle(count == 1 ? w + " wins!" : "A draw: " + w)
                    .setMessage(table())
                    .setPositiveButton("Close", null)
                    .setNeutralButton("Again", (d, x) -> {
                        if (!gameReady()) return;
                        newGame();
                        Duel g = new Duel(names, grade, rounds, angle, useAi);
                        play = g;
                        g.put();
                    })
                    .show();
        }

        @Override
        void bar() {
            String head = "Duel \u00B7 round " + (round + 1) + " of " + rounds + " \u00B7 " + names.get(who)
                    + (waiting ? ": a problem is being set\u2026" : " climbs (" + Grades.FONT[grade[who]] + ")");
            modeBox.addView(modeRow(phone, head, "Flash", (Runnable) () -> result(1), "2nd go", (Runnable) () -> result(2),
                    "3rd go", (Runnable) () -> result(3), "No send", (Runnable) () -> result(0)));
            modeBox.addView(modeRow(totals(), "Undo", (Runnable) this::back, "Scores", (Runnable) () -> new Dlg(MainActivity.this)
                    .setTitle("Duel \u00B7 round " + (round + 1) + " of " + rounds)
                    .setMessage(table())
                    .setPositiveButton("Close", null)
                    .show(), "\u2715", (Runnable) () -> leave(() -> { })));
        }

        @Override
        void leave(Runnable then) {
            askLeave("End the duel? " + totals(), then);
        }

        @Override
        boolean opened(Problem p) {
            return true;        // looking at another problem doesn't end the duel
        }

        @Override
        boolean keeps() {
            return true;
        }
    }

    private void askDuel() {
        if (!gameReady()) return;
        LinearLayout p = gameBox("Everyone climbs a problem at their own grade, in turn. A flash is 3 points, the second go 2, the third 1. "
                + "Most points after the last round wins.\n\nWho is climbing? (names with commas)");
        final EditText names = namesBox();
        p.addView(names, new LinearLayout.LayoutParams(-1, -2));
        final boolean ai = aiCan();
        final Spinner src = spinner(ai ? new String[]{"New AI problems (5+ to 7A)", "Problems from the list, as it is filtered"}
                : new String[]{"Problems from the list, as it is filtered"}, clamp(prefs.getInt("duelSrc", 0), ai ? 2 : 1));
        p.addView(label("Problems"));
        p.addView(src);
        final int[] counts = {3, 5, 7, 10};
        final Spinner count = spinner(new String[]{"3 rounds", "5 rounds", "7 rounds", "10 rounds"}, clamp(prefs.getInt("duelRounds", 1), counts.length));
        p.addView(count);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        new Dlg(this)
                .setTitle("Duel with handicap")
                .setView(sv)
                .setPositiveButton("Next", (d, w) -> {
                    hideKeyboard();
                    List<String> who = namesOf(names.getText().toString(), 6);
                    if (who.size() < 2) {
                        toast("It takes at least two climbers");
                        return;
                    }
                    boolean useAi = ai && src.getSelectedItemPosition() == 0;
                    prefs.edit().putString("addOnNames", android.text.TextUtils.join(", ", who)).putInt("duelSrc", src.getSelectedItemPosition())
                            .putInt("duelRounds", count.getSelectedItemPosition()).apply();
                    askDuelGrades(who, useAi, counts[count.getSelectedItemPosition()]);
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    private void askDuelGrades(final List<String> who, final boolean useAi, final int rounds) {
        final int top = useAi ? Maker.MAX_GRADE + 1 : Grades.FONT.length;
        // The grade each one had last time.
        Map<String, Integer> was = new HashMap<>();
        for (String f : prefs.getString("duelGrades", "").split(";")) {
            int i = f.lastIndexOf('=');
            try {
                if (i > 0) was.put(f.substring(0, i), Integer.parseInt(f.substring(i + 1)));
            } catch (NumberFormatException e) {
                // not kept, then
            }
        }
        LinearLayout p = gameBox("The grade each climber gets their problems at" + (useAi ? " (the AI sets 5+ to 7A)." : "."));
        final Spinner[] grade = new Spinner[who.size()];
        for (int i = 0; i < grade.length; i++) {
            LinearLayout r = row();
            r.addView(label(who.get(i)), new LinearLayout.LayoutParams(0, -2, 1));
            Integer g = was.get(who.get(i));
            grade[i] = spinner(java.util.Arrays.copyOf(gradeLabels(), top), clamp(g == null ? 3 : g, top));
            r.addView(grade[i], new LinearLayout.LayoutParams(0, -2, 1));
            p.addView(r);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Duel with handicap")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    if (!gameReady()) return;
                    int[] g = new int[grade.length];
                    StringBuilder keep = new StringBuilder();
                    for (int i = 0; i < g.length; i++) {
                        g[i] = grade[i].getSelectedItemPosition();
                        keep.append(i == 0 ? "" : ";").append(who.get(i)).append('=').append(g[i]);
                        if (!useAi && listPool(g[i] - 1, g[i] + 1).isEmpty()) {
                            toast("No problems around " + Grades.FONT[g[i]] + " in the list as it is filtered (for " + who.get(i) + ")");
                            return;
                        }
                    }
                    prefs.edit().putString("duelGrades", keep.toString()).apply();
                    newGame();
                    Duel duel = new Duel(who, g, rounds, gameAngle(), useAi);
                    play = duel;
                    duel.put();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- H-O-R-S-E: one sets a problem and climbs it; whoever can't repeat it takes a letter (Games.Horse)

    private final class HorsePlay extends Play {
        final Games.Horse g;
        Problem challenge;

        HorsePlay(Games.Horse g) {
            this.g = g;
        }

        String letters() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < g.names.size(); i++) {
                b.append(i == 0 ? "" : " \u00B7 ").append(g.names.get(i)).append(' ').append(g.out(i) ? "out" : g.lettersOf(i));
            }
            return b.toString();
        }

        /** The open problem is the one to repeat. */
        void take() {
            if (current == null) {
                toast("Open a problem first, or make one");
                return;
            }
            challenge = current;
            up = current;
            g.chosen();
            light(current, false);
            showModes();
        }

        void tap() {
            tapHolds.clear();
            startPick(8);
        }

        void askAi() {
            if (!aiCan()) {
                toast("The AI setter can't set on this board");
                return;
            }
            new Dlg(MainActivity.this)
                    .setTitle("How hard?")
                    .setItems(java.util.Arrays.copyOf(gradeLabels(), Maker.MAX_GRADE + 1), (d, w) ->
                            gameAi(w, gameAngle(), "Setting a problem\u2026", p -> {
                                if (play != this) return;
                                if (p != null) playShow(this, p);
                                else if (!gameCancelled) toast("The AI setter couldn't set one at that grade");
                                showModes();
                            }))
                    .show();
        }

        void did(boolean sent) {
            if (g.phase == Games.Horse.FIRST) g.setterDid(sent);
            else g.did(sent);
            after();
        }

        void after() {
            if (g.phase == Games.Horse.OVER) {
                int w = g.winner();
                if (play == this) endPlay();
                showModes();
                new Dlg(MainActivity.this)
                        .setTitle((w < 0 ? "Nobody" : g.names.get(w)) + " wins!")
                        .setMessage(letters())
                        .setPositiveButton("Close", null)
                        .show();
                return;
            }
            if (g.phase != Games.Horse.CHOOSE && challenge != null && current != challenge) playShow(this, challenge);
            showModes();
        }

        @Override
        void leave(Runnable then) {
            askLeave("End the game? " + letters(), then);
        }

        @Override
        void bar() {
            String setter = g.names.get(g.setter);
            Runnable quit = () -> leave(() -> { });
            Runnable back = () -> {
                g.undo();
                after();
            };
            if (g.phase == Games.Horse.CHOOSE) {
                modeBox.addView(modeRow(phone, g.word + " \u00B7 " + setter + " sets one: open any problem, or make one, then \"This one\"",
                        "This one", (Runnable) this::take, "Tap holds", (Runnable) this::tap, "AI sets", (Runnable) this::askAi));
            } else {
                boolean first = g.phase == Games.Horse.FIRST;
                String name = first ? setter : g.names.get(g.at);
                modeBox.addView(modeRow(phone, g.word + " \u00B7 " + (first ? setter + " set it, and climbs it first"
                        : name + ": repeat it, or take a letter (" + (g.lettersOf(g.at).equals("\u2013") ? "none yet" : g.lettersOf(g.at)) + ")"),
                        name + " sent it", (Runnable) () -> did(true), name + " fell", (Runnable) () -> did(false)));
            }
            if (g.canUndo()) modeBox.addView(modeRow(letters(), "Undo", back, "\u2715", quit));
            else modeBox.addView(modeRow(letters(), "\u2715", quit));
        }

        @Override
        boolean opened(Problem p) {
            return true;        // the setter looks around; the others may too
        }

        @Override
        boolean keeps() {
            return true;        // the setter may make the problem in the editor, or have the AI set it
        }
    }

    private void askHorse() {
        if (!gameReady()) return;
        LinearLayout p = gameBox("One climber sets a problem (any problem here, an AI one, or holds tapped on the board) and climbs it first. "
                + "Then the others try it in turn: whoever can't repeat it takes a letter. If the setter falls on their own problem, "
                + "nobody takes one. Then the next climber sets. Spell the whole word and you're out.\n\nWho is climbing? (names with commas)");
        final EditText names = namesBox();
        p.addView(names, new LinearLayout.LayoutParams(-1, -2));
        final String[] words = {"HORSE", "SEND", "MOON", "PIG", "GO"};
        final Spinner word = spinner(new String[]{"HORSE (five letters)", "SEND (four)", "MOON (four)", "PIG (three)", "GO (two: a short game)"},
                clamp(prefs.getInt("horseWord", 0), words.length));
        p.addView(label("The word"));
        p.addView(word);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("H-O-R-S-E")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    hideKeyboard();
                    List<String> who = namesOf(names.getText().toString(), 6);
                    if (who.size() < 2) {
                        toast("It takes at least two climbers");
                        return;
                    }
                    prefs.edit().putString("addOnNames", android.text.TextUtils.join(", ", who)).putInt("horseWord", word.getSelectedItemPosition()).apply();
                    newGame();
                    play = new HorsePlay(new Games.Horse(who, words[word.getSelectedItemPosition()]));
                    showModes();
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    // Tapping a problem together on the board, for a game: the holds from the bottom up. The
    // first two are the start and the last is the finish, as in the add-on game.

    private final List<String> tapHolds = new ArrayList<>();

    private void tapTap(String token) {
        if (!tapHolds.remove(token)) tapHolds.add(token);
        tapChanged();
    }

    private void tapChanged() {
        fillPick();
        board.invalidate();
        showModes();
        if (touring) return;
        if (pickShown.holdCount() == 0) {
            for (BleLink l : messageLinks()) l.send("l##");
            return;
        }
        for (Map.Entry<BleLink, String> e : frames(pickShown).entrySet()) e.getKey().send(e.getValue());
    }

    private String tapSetter() {
        return play instanceof HorsePlay ? ((HorsePlay) play).g.names.get(((HorsePlay) play).g.setter) : "";
    }

    private void showTapBar() {
        int n = tapHolds.size();
        String who = tapSetter();
        modeBox.addView(modeRow((who.isEmpty() ? "Set one" : who + " sets one") + " \u00B7 tap the holds from the bottom up: the first two are the start, "
                + "the last one the finish \u00B7 " + n + (n == 1 ? " hold" : " holds"), "Undo", (Runnable) () -> {
                    if (tapHolds.isEmpty()) return;
                    tapHolds.remove(tapHolds.size() - 1);
                    tapChanged();
                }, "Done", (Runnable) this::tapDone, "\u2715", (Runnable) () -> endPick(false)));
    }

    private void tapDone() {
        if (tapHolds.size() < 3) {
            toast("It needs at least three holds");
            return;
        }
        String who = tapSetter();
        Problem c = holdsCopy(pickShown);
        c.name = who.isEmpty() ? "Tapped problem" : who + "'s problem";
        c.grade = "?";
        c.angle = gameAngle();
        c.setter = who;
        endPick(false);
        if (play instanceof HorsePlay) {
            HorsePlay h = (HorsePlay) play;
            h.challenge = c;
            playShow(h, c);
            h.g.chosen();
            showModes();
        } else {
            select(c);
        }
    }

    // ---- endurance duel: two endless routes side by side, one on each board, every hold a little sooner
    // than the last (Games.pace), until one of the two comes off.

    private Endless[] raceRun, raceNext;
    private final String[] raceName = {"", ""};
    private final int[] raceGrade = new int[2];
    private int raceAngle = 40, raceStage, raceFlash, raceHolds, raceLoser = -1, raceSaid = -1;
    private float racePace = 6;
    private boolean raceFeet;
    private long raceAt, raceFrom, raceTime;
    private TextView raceLine;
    private final List<Endless.Lit> raceLit = new ArrayList<>();
    private final Runnable raceTick = this::raceTick;

    private boolean raceCan() {
        return !Board.gym && isMixed() && Board.layerSet('A', false) != null && Board.layerSet('B', false) != null;
    }

    private void askRace() {
        if (!gameReady()) return;
        if (!raceCan()) {
            toast("The endurance duel needs two boards side by side: choose the wall with both boards at the top of the screen");
            return;
        }
        final int angle = gameAngle(), low = Endless.lowest(angle) + 1;
        LinearLayout p = gameBox("Two endless routes at once: the first climber on the left board (" + Board.layerSet('A', false) + "), the second on the right ("
                + Board.layerSet('B', false) + "), each at their own grade, at " + angle + "\u00B0. Two holds light to get on; then a new hold lights for both "
                + "at the same moment, a tenth sooner every half minute, down to one every two seconds. Whoever stays on longer wins."
                + "\n\nWho is climbing? (left, right)");
        final EditText names = namesBox();
        p.addView(names, new LinearLayout.LayoutParams(-1, -2));
        String[] grades = new String[Endless.MAX_GRADE - low + 1];
        for (int g = low; g <= Endless.MAX_GRADE; g++) grades[g - low] = Endless.label(g, angle);
        final Spinner[] grade = new Spinner[2];
        LinearLayout r = row();
        for (int k = 0; k < 2; k++) {
            grade[k] = spinner(grades, clamp(prefs.getInt("raceGrade" + k, Endless.base(angle)) - low, grades.length));
            r.addView(label(k == 0 ? "Left" : "Right"));
            r.addView(grade[k], new LinearLayout.LayoutParams(0, -2, 1));
        }
        p.addView(r);
        final int[] paces = {4, 5, 6, 7, 8, 10};
        final Spinner pace = spinner(new String[]{"A hold every 4 s to start", "Every 5 s to start", "Every 6 s to start", "Every 7 s to start",
                "Every 8 s to start", "Every 10 s to start"}, clamp(prefs.getInt("racePace", 2), paces.length));
        p.addView(pace);
        final android.widget.CheckBox feet = new android.widget.CheckBox(this);
        feet.setText("Light holds for the feet too (off: any feet, hand holds only)");
        feet.setChecked(prefs.getBoolean("raceFeet", false));
        p.addView(feet);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new Dlg(this)
                .setTitle("Endurance duel")
                .setView(sv)
                .setPositiveButton("Start", (d, w) -> {
                    hideKeyboard();
                    List<String> who = namesOf(names.getText().toString(), 2);
                    if (who.size() < 2) {
                        toast("It takes two climbers");
                        return;
                    }
                    prefs.edit().putString("addOnNames", android.text.TextUtils.join(", ", who)).putInt("raceGrade0", low + grade[0].getSelectedItemPosition())
                            .putInt("raceGrade1", low + grade[1].getSelectedItemPosition()).putInt("racePace", pace.getSelectedItemPosition())
                            .putBoolean("raceFeet", feet.isChecked()).apply();
                    startRace(new String[]{who.get(0), who.get(1)}, new int[]{low + grade[0].getSelectedItemPosition(), low + grade[1].getSelectedItemPosition()},
                            angle, paces[pace.getSelectedItemPosition()], feet.isChecked());
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    private void startRace(final String[] names, final int[] grades, final int angle, final float pace, final boolean feet) {
        if (!gameReady() || !raceCan()) return;
        final String[] sets = {Board.layerSet('A', false), Board.layerSet('B', false)};
        final boolean[][] walls = {wallOf(sets[0]), wallOf(sets[1])};
        final boolean[][] jugs = Board.jugs ? new boolean[][]{jugsOf(sets[0]), jugsOf(sets[1])} : null;
        final int reach = Math.max(1, Math.min(11, prefs.getInt("aiReach", 6))), feel = prefs.getInt("aiFeel", 0);
        final int gen = ++aiGeneration;
        ai.execute(() -> {
            final Endless[] made = new Endless[2];
            try {
                holdInfo();
                for (int k = 0; k < 2; k++) {
                    List<Maker.Spot> spots = Maker.boardSpots(sets[k], walls[k], jugs == null ? null : jugs[k], Board.ROWS, angle);
                    if (spots.size() >= 8) made[k] = Endless.tuned(spots, grades[k], angle, reach, feel, feet, sets[k], new Random());
                }
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("BoardLights", "endurance duel", e);
            }
            main.post(() -> {
                if (destroyed || gen != aiGeneration || !raceCan()) return;
                if (made[0] == null || made[1] == null) {
                    toast("Couldn't make the two routes on these boards");
                    return;
                }
                raceNext = made;
                raceName[0] = names[0];
                raceName[1] = names[1];
                raceGrade[0] = grades[0];
                raceGrade[1] = grades[1];
                raceAngle = angle;
                racePace = pace;
                raceFeet = feet;
                startPick(6);
            });
        });
    }

    /** Inside startPick: both routes begin, each with its two holds to get on. */
    private void raceBegin() {
        main.removeCallbacks(raceTick);
        raceRun = raceNext;
        raceNext = null;
        raceLit.clear();
        raceHolds = 0;
        raceLoser = -1;
        raceLine = null;
        if (raceRun == null) return;
        if (resting()) stopRest(-1);
        raceStep();
        raceStep();
        raceHolds = 0;
        raceStage = 0;
        raceSaid = -1;
        raceAt = SystemClock.uptimeMillis() + END_GET_ON;
        main.postDelayed(raceTick, 200);
    }

    /** One more hold for each of the two. */
    private void raceStep() {
        raceLit.clear();
        for (Endless e : raceRun) {
            e.next();
            raceLit.addAll(e.lit());
        }
        raceHolds++;
    }

    private void raceDraw(boolean wall) {
        if (picking != 6 || board == null || raceRun == null) return;
        fillPick();
        Map<String, String> labels = new LinkedHashMap<>();
        for (Endless.Lit l : raceLit) {
            if (l.spot == null || l.role == Endless.TRAIL || (l.role == Endless.PAST && !raceFeet)) continue;
            labels.put(endToken(l.spot), l.role == Endless.LEFT ? "L" : l.role == Endless.RIGHT ? "R" : "ft");
        }
        board.setProblem(pickShown, setup);
        board.setBeta(labels, null);
        if (wall) raceLights(true);
    }

    private void raceLights(boolean on) {
        Problem show = on ? pickShown : new Problem();
        for (Map.Entry<BleLink, String> e : frames(show).entrySet()) overlay(e.getKey(), e.getValue());
    }

    private void raceTick() {
        main.removeCallbacks(raceTick);
        if (picking != 6 || raceRun == null || destroyed) return;
        long now = SystemClock.uptimeMillis();
        if (raceStage == 3) {
            pumpOverlay();
            main.postDelayed(raceTick, 1000);
            return;
        }
        if (raceStage == 0 && now >= raceAt) {
            raceStage = 1;
            raceFlash = 0;
            showModes();
        }
        if (raceStage == 1 && now >= raceAt) {
            if (raceFlash < 6) {
                raceLights(raceFlash % 2 == 1);
                raceFlash++;
                raceAt = now + 400;
            } else {
                raceStage = 2;
                raceFrom = now;
                raceStep();
                raceStep();
                raceHolds = 2;
                raceAt = now + (long) (racePace * 1000);
                endBeep(180);
                raceDraw(true);
                showModes();
            }
        }
        if (raceStage == 2 && now >= raceAt) {
            raceStep();
            long gap = (long) (Games.pace(racePace, now - raceFrom) * 1000);
            raceAt = Math.max(raceAt + gap, now + gap / 2);
            raceDraw(true);
        }
        int sec = (int) (Math.max(0, raceAt - now) / 1000) + (raceStage == 2 ? (int) ((now - raceFrom) / 1000) * 100 : 0);
        if (sec != raceSaid && raceLine != null) {
            raceSaid = sec;
            raceLine.setText(raceText());
            pumpOverlay();
        }
        main.postDelayed(raceTick, 100);
    }

    private String raceText() {
        String who = raceName[0] + " left (" + Endless.label(raceGrade[0], raceAngle) + "), " + raceName[1] + " right (" + Endless.label(raceGrade[1], raceAngle) + ")";
        long now = SystemClock.uptimeMillis();
        if (raceStage <= 1) {
            return "Endurance duel \u00B7 " + who + (raceStage == 1 ? " \u00B7 go!"
                    : " \u00B7 get on your two lit holds \u00B7 starts in " + (Math.max(0, raceAt - now) + 999) / 1000 + " s");
        }
        if (raceStage == 3) {
            return raceName[1 - raceLoser] + " wins! " + raceName[raceLoser] + " came off after " + clock(raceTime) + " and " + raceHolds
                    + " holds, at a hold every " + String.format(Locale.ROOT, "%.1f", Games.pace(racePace, raceTime)) + " s";
        }
        return "Endurance duel \u00B7 " + clock(now - raceFrom) + " \u00B7 a hold every "
                + String.format(Locale.ROOT, "%.1f", Games.pace(racePace, now - raceFrom)) + " s \u00B7 " + who;
    }

    private void showRaceBar() {
        if (raceRun == null) return;
        LinearLayout r;
        if (raceStage == 3) {
            r = modeRow(raceText(), "Again", (Runnable) () -> startRace(raceName.clone(), raceGrade.clone(), raceAngle, racePace, raceFeet),
                    "\u2715", (Runnable) () -> endPick(false));
        } else if (raceStage <= 1) {
            r = modeRow(raceText(), "Go now", (Runnable) () -> {
                if (raceStage == 0) raceAt = SystemClock.uptimeMillis();
            }, "\u2715", (Runnable) () -> endPick(false));
        } else {
            r = modeRow(phone, raceText(), raceName[0] + " fell", (Runnable) () -> raceFell(0), raceName[1] + " fell", (Runnable) () -> raceFell(1),
                    "\u2715", (Runnable) () -> new Dlg(this)
                            .setMessage("Stop the endurance duel?")
                            .setPositiveButton("Stop it", (d, w) -> endPick(false))
                            .setNegativeButton("Keep climbing", null)
                            .show());
        }
        raceLine = (TextView) r.getChildAt(0);
        raceSaid = -1;
        modeBox.addView(r);
    }

    private void raceFell(int who) {
        if (raceStage != 2) return;
        raceStage = 3;
        raceLoser = who;
        raceTime = SystemClock.uptimeMillis() - raceFrom;
        endBeep(400);
        showModes();
    }

    private void stopRace() {
        main.removeCallbacks(raceTick);
        boolean was = raceRun != null;
        raceRun = null;
        raceLit.clear();
        raceLine = null;
        if (board != null) board.setBeta(null, null);
        if (was) endOverlay(true);
    }

    // ---- pointer: whoever holds the screen taps holds, and the lights lead the climber. The
    // last few stay lit; the whole way is kept and can be saved as an endless climb of your own.

    private final List<String> pointHolds = new ArrayList<>();
    private int pointLit = 3;

    private void startPointer() {
        if (!gameReady()) return;
        pointHolds.clear();
        pointLit = Math.max(1, Math.min(5, prefs.getInt("pointLit", 3)));
        startPick(7);
    }

    private void pointTap(String token) {
        int n = pointHolds.size(), at = -1;
        // A hold that is lit now goes out again; any other one is the next move.
        for (int i = n - 1; i >= Math.max(0, n - pointLit); i--) {
            if (pointHolds.get(i).equals(token)) {
                at = i;
                break;
            }
        }
        if (at >= 0) {
            pointHolds.remove(at);
        } else if (n >= Route.MOST) {
            toast("That is as long as a climb can be");
            return;
        } else {
            pointHolds.add(token);
        }
        pointChanged();
    }

    /** The moves lit now on the board on screen, each with its number. */
    private void pointDraw() {
        if (picking != 7 || board == null) return;
        fillPick();
        Map<String, String> labels = new LinkedHashMap<>();
        int n = pointHolds.size();
        for (int i = Math.max(0, n - pointLit); i < n; i++) labels.put(pointHolds.get(i), String.valueOf(i + 1));
        board.setProblem(pickShown, setup);
        board.setBeta(labels, null);
        board.invalidate();
    }

    private void pointChanged() {
        if (picking != 7) return;
        pointDraw();
        showModes();
        if (touring) return;
        if (pickShown.holdCount() == 0) {
            for (BleLink l : messageLinks()) l.send("l##");
            return;
        }
        for (Map.Entry<BleLink, String> e : frames(pickShown).entrySet()) e.getKey().send(e.getValue());
    }

    private void showPointBar() {
        final int n = pointHolds.size();
        modeBox.addView(modeRow(phone, "Pointer \u00B7 tap a hold and it lights; the last " + pointLit + (pointLit == 1 ? " stays" : " stay") + " lit \u00B7 "
                + n + (n == 1 ? " move" : " moves"), "Lit: " + pointLit, (Runnable) () -> {
                    pointLit = pointLit % 5 + 1;
                    prefs.edit().putInt("pointLit", pointLit).apply();
                    pointChanged();
                }, "Undo", (Runnable) () -> {
                    if (pointHolds.isEmpty()) return;
                    pointHolds.remove(pointHolds.size() - 1);
                    pointChanged();
                }, "Clear", (Runnable) () -> {
                    pointHolds.clear();
                    pointChanged();
                }, "Save", (Runnable) () -> {
                    if (pointHolds.size() < 3) {
                        toast("It needs at least three moves to be worth keeping");
                        return;
                    }
                    Route r = new Route();
                    r.holds.addAll(pointHolds);
                    r.lit = Math.max(3, Math.min(6, pointLit));
                    r.pace = Math.max(3, Math.min(20, prefs.getInt("endPace", 5)));
                    editRoute(r, null, true);
                    toast("Here it is as an endless climb of your own: Save gives it a name");
                }, "\u2715", (Runnable) () -> endPick(false)));
    }

    // ---- for the test pictures

    private static Problem sampleProblem(String csv, int angle) {
        Problem p = new Problem();
        p.name = "Sample";
        p.grade = "6B";
        p.setter = "";
        p.date = "";
        p.angle = angle;
        String[] t = csv.split(",");
        for (int i = 0; i < t.length; i++) {
            boolean foot = t[i].endsWith("f");
            String h = Board.canonicalToken(foot ? t[i].substring(0, t[i].length() - 1) : t[i]);
            if (h == null) continue;
            (foot ? p.feet : i == 0 ? p.start : i == t.length - 1 ? p.end : p.moves).add(h);
        }
        p.holdsChanged();
        return p;
    }

    /** A game in the state a test asks for: game:name[:detail], with an optional problem ("E5,C9,F11,K18"). */
    private void testGame(String what, String prob) {
        final String[] f = what.split(":");
        Problem tp = prob != null ? sampleProblem(prob, gameAngle()) : shown.isEmpty() ? null : shown.get(Math.min(3, shown.size() - 1));
        if (tp != null && !f[0].equals("pointer") && !f[0].equals("race") && !f[0].equals("tap")) select(tp);
        switch (f[0]) {
            case "dark": {
                final LightsOut g = new LightsOut(10);
                play = g;
                g.begin(current);
                if (f.length > 1) main.postDelayed(() -> {
                    if (play != g) return;
                    g.until = 0;
                    g.tick();
                }, 500);
                break;
            }
            case "minute": {
                boolean useAi = f.length > 1;
                Minute m = new Minute(useAi ? new ArrayList<Problem>() : listPool(0, 18), useAi, 3, 5, gameAngle(), 10, 90000);
                play = m;
                m.start();
                break;
            }
            case "mystery": {
                final Mystery m = new Mystery(f.length > 1 && f[1].equals("ai"), 2, 6, gameAngle());
                play = m;
                m.next();
                if (f.length > 1 && !m.useAi) main.postDelayed(() -> m.tell(4), 500);
                break;
            }
            case "duelai": {
                Duel d = new Duel(java.util.Arrays.asList("Jack", "Josh"), new int[]{1, 4}, 3, gameAngle(), true);
                play = d;
                d.put();
                break;
            }
            case "duelend": {
                // the last result of a duel: the winner's box
                Duel d = new Duel(java.util.Arrays.asList("Jack", "Josh"), new int[]{3, 5}, 3, gameAngle(), false);
                play = d;
                d.pts[0][0] = 3;
                d.pts[0][1] = 2;
                d.pts[1][0] = 0;
                d.pts[1][1] = 2;
                d.pts[2][0] = 1;
                d.round = 2;
                d.who = 1;
                for (int i = 0; i < 6; i++) d.turns.add(current);
                d.put();
                d.result(1);
                break;
            }
            case "varysave": {
                startVary(current);
                if (play instanceof Vary) {
                    final Vary v = (Vary) play;
                    main.postDelayed(() -> {
                        if (v.box != null) v.box.dismiss();
                        v.show(Math.min(f.length > 1 ? Integer.parseInt(f[1]) : 0, v.can.size() - 1));
                        v.save();
                    }, 400);
                }
                break;
            }
            case "dice": {
                Dice d = new Dice();
                play = d;
                d.base = current;
                d.roll();
                // a rule of the kind asked for
                for (int i = 0; f.length > 1 && i < 60 && d.rule != null && d.rule.kind != Integer.parseInt(f[1]); i++) d.roll();
                break;
            }
            case "vary":
            case "varydlg": {
                startVary(current);
                if (f.length > 1 && play instanceof Vary) {
                    final Vary v = (Vary) play;
                    main.postDelayed(() -> {
                        if (v.box != null) v.box.dismiss();
                        v.show(Math.min(Integer.parseInt(f[1]), v.can.size() - 1));
                    }, 400);
                }
                break;
            }
            case "duel": {
                Duel d = new Duel(java.util.Arrays.asList("Jack", "Josh"), new int[]{3, 5}, 5, gameAngle(), false);
                play = d;
                d.pts[0][0] = 3;
                d.pts[0][1] = 2;
                d.round = 1;
                d.turns.add(current);
                d.turns.add(current);
                d.put();
                break;
            }
            case "horse": {
                Games.Horse g = new Games.Horse(java.util.Arrays.asList("Jack", "Josh", "Sam"), "HORSE");
                HorsePlay h = new HorsePlay(g);
                play = h;
                if (f.length > 1) {
                    // some way in: Josh has two letters and is trying Jack's problem
                    g.letters[1] = 2;
                    g.letters[2] = 1;
                    h.take();
                    g.setterDid(true);
                }
                showModes();
                break;
            }
            case "tap": {
                play = new HorsePlay(new Games.Horse(java.util.Arrays.asList("Jack", "Josh"), "PIG"));
                ((HorsePlay) play).tap();
                if (tp != null) for (String t : tp.allHolds()) tapTap(t);
                break;
            }
            case "race":
                startRace(new String[]{"Jack", "Josh"}, new int[]{2, 3}, 40, 4, f.length > 1 && f[1].equals("feet"));
                // race:go: past the twenty seconds to get on, and climbing
                if (f.length > 1 && f[1].startsWith("go")) main.postDelayed(() -> {
                    if (picking == 6 && raceStage == 0) raceAt = SystemClock.uptimeMillis();
                }, 1500);
                if (f.length > 1 && f[1].equals("gofell")) main.postDelayed(() -> raceFell(1), 6000);
                break;
            case "pointer": {
                startPointer();
                if (tp != null) for (String t : tp.allHolds()) pointTap(t);
                break;
            }
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ set up
    // Which boards you have, which buttons you want to see, and the wall's own things.

    private boolean boardOn(String key, boolean gymBoard) {
        return !prefs.getStringSet("boardsOff", Collections.<String>emptySet()).contains((gymBoard ? "g:" : "h:") + key);
    }

    /**
     * A board lit by the Raspberry Pi ("Moonboard B") is ticked under Set up, or is the one on
     * screen. Without one, nothing looks for Moonboard B or speaks of it: the app is then for
     * MoonBoard's own LED box (somebody else's board, or another gym).
     */
    private boolean piInUse() {
        if (!Board.hasSide('B')) return false;          // a wall of one board
        if (boardOn(Board.MIXED, false)) return true;
        for (String s : Board.HOME_SETUPS) if (Board.side(s) == 'B' && boardOn(s, false)) return true;
        return !Board.gym && setup != null && (isMixed() || Board.side(setup) == 'B');
    }

    /** The mixed wall's legend: the two layers of a board that has both. */
    private static String[] wallLegendSets() {
        for (char side : new char[]{'A', 'B'}) {
            String by = Board.layerSet(side, true);
            if (by != null) return new String[]{Board.layerSet(side, false), by};
        }
        return new String[]{Board.layerSet('A', false)};
    }

    /** A backup computer has just turned up for the first time: the queue's buttons can show now. */
    private void queueMaybe() {
        if (destroyed || touring || pillQueue != null || !tool("queue")) return;
        rebuildUi();
        main.removeCallbacks(wallPoll);
        main.postDelayed(wallPoll, 2000);
    }

    /** A backup computer was typed in, or has been found at some time. The queue lives on it. */
    private boolean backupKnown() {
        return syncBase != null || Sync.normalize(prefs.getString("syncUrl", "")) != null
                || prefs.getString("syncFound", null) != null;
    }

    /** The AI's "use our own jugs" is kept apart for the home wall and for other boards. */
    private String jugsKey() {
        return Board.gym ? "aiJugsGym" : "aiJugs";
    }

    private void showSetup() {
        String sound = prefs.getString("beginSound", "");
        List<String> rows = new ArrayList<>(java.util.Arrays.asList("Boards you have", "My wall: boards and layers of holds\u2026", "Buttons to show",
                        "Holds on the wall\u2026", "Missing or broken holds",
                        "Light test: find a dead light", "Sound when you press Begin" + (sound.isEmpty() ? "" : "  \u2713"),
                        "Hooray when you log a send" + (prefs.getBoolean("cheer", true) ? "\u2026  \u2713" : ": off"),
                        "Tell me when a newer version is out" + (prefs.getBoolean("newerCheck", true) ? "  \u2713" : ": off"),
                        "Your name and backup\u2026", "Privacy\u2026"));
        new Dlg(this)
                .setTitle("Set up")
                .setItems(rows.toArray(new String[0]), (d, w) -> {
                    switch (w) {
                        case 10: showPrivacy(); break;
                        case 0: pickBoardsOwned(); break;
                        case 1: showMyWall(); break;
                        case 2: pickTools(); break;
                        case 3: enter(); pickHoldSetBoard(); break;
                        case 4: enter(); startPick(2); break;
                        case 5: enter(); askLightTest(); break;
                        case 6: askBeginSound(); break;
                        case 7: pickCheer(); break;
                        case 8:
                            // The switch: on, the start screen asks GitHub for the latest version, at most once a day.
                            prefs.edit().putBoolean("newerCheck", !prefs.getBoolean("newerCheck", true)).apply();
                            toast(prefs.getBoolean("newerCheck", true) ? "On: the start screen says when a newer version is out"
                                    : "Off: the app no longer asks whether a newer version is out");
                            newerNote();
                            showSetup();
                            break;
                        default: enter(); showBackup(); break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** What the app sends and keeps, in short; the whole policy is PRIVACY.md. */
    private void showPrivacy() {
        new Dlg(this)
                .setTitle("Privacy")
                .setMessage("No account, no ads, no trackers. The app's maker receives nothing about you.\n\n"
                        + "Your problems, sends, lists, names and videos stay on this device, unless you send them somewhere yourself: "
                        + "to a backup computer of your own, to somebody next to you, or with Share.\n\n"
                        + "From the internet the app fetches new problems (Boardsesh), the climbing channels' newest videos (YouTube) "
                        + "and the number of its newest version (GitHub). As with any web page, those sites see your internet address.")
                .setPositiveButton("OK", null)
                .setNeutralButton("Read it all", (d, w) -> Welcome.open(this, Welcome.PRIVACY))
                .show();
    }

    // ---- a note on the start screen when a newer version is out (Latest): one small request when
    // the start screen opens, at most once in 20 hours, and a switch for it in Set up.
    private void newerNote() {
        String have = "";
        try {
            have = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        if (!prefs.getBoolean("newerCheck", true) || have.isEmpty()) {
            Welcome.newer("");
            return;
        }
        final String mine = have;
        String known = prefs.getString("newerSeen", "");
        Welcome.newer(Latest.newer(known, mine) ? known : "");
        long now = System.currentTimeMillis(), next = prefs.getLong("newerNext", 0);
        if (testing || (now < next && next - now <= Latest.EVERY)) return;
        prefs.edit().putLong("newerNext", now + Latest.AGAIN).apply();
        Thread t = new Thread(() -> {
            try {
                final String latest = Latest.fetch();
                if (latest == null) return;
                main.post(() -> {
                    if (destroyed) return;
                    prefs.edit().putString("newerSeen", latest).putLong("newerNext", System.currentTimeMillis() + Latest.EVERY).apply();
                    if (prefs.getBoolean("newerCheck", true)) Welcome.newer(Latest.newer(latest, mine) ? latest : "");
                });
            } catch (Exception e) {
                android.util.Log.i("BoardLights", "newer version: " + e);
            }
        }, "newer-version");
        t.setDaemon(true);
        t.start();
    }

    /** From the start screen into the app, without the sound. */
    private void enter() {
        welcomed = true;
        closeWelcome();
    }

    // ------------------------------------------------------------------ my wall

    /** The full-size boards: the ones that can share a wall. */
    private static List<String> fullBoards() {
        List<String> out = new ArrayList<>();
        for (String s : Board.SETUPS) if (Board.rows(s) == Board.ROWS) out.add(s);
        return out;
    }

    /**
     * Set up: how the home wall is built. One or two boards; on each a MoonBoard set on the grid
     * (its holds above the lights) and, if you like, a second layer half a hole down and to the
     * left or right of each light: another MoonBoard set, or holds of your own.
     */
    private void showMyWall() {
        final List<String> boards = fullBoards();
        final String[] onNames = new String[boards.size()], byNames = new String[boards.size() + 2];
        byNames[0] = "Nothing";
        for (int i = 0; i < boards.size(); i++) {
            onNames[i] = Board.setupName(boards.get(i));
            byNames[i + 1] = Board.setupName(boards.get(i));
        }
        final int ownAt = byNames.length - 1;
        byNames[ownAt] = "Holds of our own (jugs)";
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(4), dp(20), 0);
        TextView intro = new TextView(this);
        intro.setText("Each board has its own LED box. A MoonBoard hold set goes on the grid: its holds are above the lights. "
                + "A second layer of holds can sit half a hole lower, to the left or right of each light: another "
                + "MoonBoard set, or holds of your own. A light shows blue for the hold above it and green for the hold beside it.");
        intro.setTextSize(13);
        p.addView(intro);
        final Spinner count = spinner(new String[]{"Two boards, side by side", "One board"}, Board.hasSide('B') ? 0 : 1);
        p.addView(label("The wall"));
        p.addView(count);
        final Spinner[] on = new Spinner[2], by = new Spinner[2], dir = new Spinner[2], box = new Spinner[2];
        final LinearLayout[] part = new LinearLayout[2];
        final TextView[] dirLabel = new TextView[2];
        final Button[] mark = new Button[2];
        final List<java.util.Set<String>> own = new ArrayList<>();
        final Runnable[] show = new Runnable[1];
        final android.widget.AdapterView.OnItemSelectedListener changed = new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> a, View v, int at, long id) {
                show[0].run();
            }

            public void onNothingSelected(android.widget.AdapterView<?> a) {
            }
        };
        for (int s = 0; s < 2; s++) {
            final int si = s;
            final char side = (char) ('A' + s);
            String onSet = Board.layerSet(side, false), bySet = Board.layerSet(side, true);
            // A board that isn't there yet starts as ours is.
            if (onSet == null) onSet = s == 0 ? "2024" : "2017";
            own.add(new java.util.HashSet<>(Board.own(s == 0 ? Board.OWN_A : Board.OWN_B)));
            part[s] = new LinearLayout(this);
            part[s].setOrientation(LinearLayout.VERTICAL);
            TextView head = label(s == 0 ? "LEFT BOARD (LED BOX A)" : "RIGHT BOARD (LED BOX B)");
            head.setTypeface(Typeface.DEFAULT_BOLD);
            head.setPadding(0, dp(14), 0, 0);
            part[s].addView(head);
            part[s].addView(label("On the grid, above the lights"));
            on[s] = spinner(onNames, Math.max(0, boards.indexOf(onSet)));
            part[s].addView(on[s]);
            part[s].addView(label("Second layer, beside the lights"));
            by[s] = spinner(byNames, bySet == null ? 0 : Board.isOwn(bySet) ? ownAt : boards.indexOf(bySet) + 1);
            part[s].addView(by[s]);
            dirLabel[s] = label("It sits");
            part[s].addView(dirLabel[s]);
            dir[s] = spinner(new String[]{"Down and to the left of each light", "Down and to the right of each light"},
                    bySet != null ? (Board.shiftX(bySet) < 0 ? 0 : 1) : s);
            part[s].addView(dir[s]);
            mark[s] = button("", v -> pickOwn(boards.get(on[si].getSelectedItemPosition()),
                    dir[si].getSelectedItemPosition() == 0 ? -1 : 1, own.get(si), () -> show[0].run()));
            part[s].addView(mark[s]);
            part[s].addView(label("LED box"));
            box[s] = spinner(new String[]{"MoonBoard's own LED box", "Raspberry Pi (moonboard-pi)"}, Board.sidePi(side) ? 1 : 0);
            part[s].addView(box[s]);
            p.addView(part[s]);
            by[s].setOnItemSelectedListener(changed);
        }
        count.setOnItemSelectedListener(changed);
        final CheckBox grid = new CheckBox(this);
        grid.setText("There is a jug of our own wherever the grid has no MoonBoard hold");
        grid.setChecked(Board.gridJugs);
        p.addView(grid);
        TextView note = new TextView(this);
        note.setText("Our own holds show as dots when \"Jugs on\" is set (in + New, \u2728 AI problem or \u221E Climb). "
                + "The \u2728 AI sets across both boards at once only on the wall this app was made for "
                + "(2024 + 2016 left, 2017 + 2019 right); on any other wall it sets on one board at a time. "
                + "Problems you set yourself, \u221E Climb and the lights work on every wall.");
        note.setTextSize(12);
        note.setTextColor(0xFF9AA0A6);
        p.addView(note);
        show[0] = () -> {
            part[1].setVisibility(count.getSelectedItemPosition() == 0 ? View.VISIBLE : View.GONE);
            for (int s = 0; s < 2; s++) {
                int b = by[s].getSelectedItemPosition();
                dirLabel[s].setVisibility(b == 0 ? View.GONE : View.VISIBLE);
                dir[s].setVisibility(b == 0 ? View.GONE : View.VISIBLE);
                mark[s].setVisibility(b == ownAt ? View.VISIBLE : View.GONE);
                mark[s].setText("Mark where our own holds are (" + own.get(s).size() + ")\u2026");
            }
        };
        show[0].run();
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        final AlertDialog dialog = new Dlg(this)
                .setTitle("My wall")
                .setView(sv)
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Back to our wall", null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (welcome != null) showSetup();
        });
        dialog.setOnShowListener(d -> {
            // "Back to our wall" fills in the wall the app was made for; nothing is saved until Save.
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                count.setSelection(0);
                on[0].setSelection(boards.indexOf("2024"));
                by[0].setSelection(boards.indexOf("2016") + 1);
                dir[0].setSelection(0);
                box[0].setSelection(0);
                on[1].setSelection(boards.indexOf("2017"));
                by[1].setSelection(boards.indexOf("2019") + 1);
                dir[1].setSelection(1);
                box[1].setSelection(1);
                grid.setChecked(true);
                show[0].run();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                StringBuilder t = new StringBuilder();
                java.util.Set<String> seen = new java.util.HashSet<>();
                int n = count.getSelectedItemPosition() == 0 ? 2 : 1;
                for (int s = 0; s < n; s++) {
                    char side = (char) ('A' + s);
                    String o = boards.get(on[s].getSelectedItemPosition());
                    int b = by[s].getSelectedItemPosition();
                    String second = b == 0 ? null : b == ownAt ? (s == 0 ? Board.OWN_A : Board.OWN_B) : boards.get(b - 1);
                    if (!seen.add(o) || (second != null && !seen.add(second))) {
                        toast("Each MoonBoard set can be on the wall once");
                        return;
                    }
                    if (b == ownAt && own.get(s).isEmpty()) {
                        toast("Mark where your own holds are on the " + (s == 0 ? "left" : "right") + " board");
                        return;
                    }
                    t.append(s == 0 ? "" : ";").append(o).append('@').append(side).append('0');
                    if (second != null) {
                        t.append(';').append(second).append('@').append(side).append(dir[s].getSelectedItemPosition() == 0 ? '-' : '+');
                    }
                }
                final String text = t.toString();
                if (Board.parseLayout(text) == null) {
                    toast("That wall can't be built");
                    return;
                }
                final boolean pA = box[0].getSelectedItemPosition() == 1;
                final boolean pB = n == 2 ? box[1].getSelectedItemPosition() == 1 : Board.sidePi('B');
                final boolean g = grid.isChecked();
                dialog.dismiss();
                // An unsaved problem is asked about first: its holds may not be on the new wall.
                leaveDraft(() -> saveWall(text, pA, pB, g, own));
            });
        });
        dialog.show();
    }

    private void saveWall(String text, boolean pA, boolean pB, boolean gridJugs, List<java.util.Set<String>> own) {
        final boolean hadPi = piInUse(), wasStaggered = Board.staggered();
        Board.setOwn(Board.OWN_A, own.get(0));
        Board.setOwn(Board.OWN_B, own.get(1));
        prefs.edit().putString("wallLayout", text).putBoolean("wallPiA", pA).putBoolean("wallPiB", pB)
                .putBoolean("wallGridJugs", gridJugs).apply();
        applyLayout();
        // A wall with holds beside its lights starts in our colours (blue above, green beside);
        // one without starts in green / blue / red. The menu changes it from there.
        final boolean colours = Board.staggered() != wasStaggered;
        if (colours) {
            prefs.edit().remove("standardColors").apply();
            Board.standardColors = !Board.staggered();
        }
        if (!Board.gym) {
            // The board on screen may be gone from the wall: on to one that is there.
            String to = setup;
            if (isMixed() ? !Board.hasMixed() : !java.util.Arrays.asList(Board.HOME_SETUPS).contains(setup)) {
                to = Board.hasMixed() && boardOn(Board.MIXED, false) ? Board.MIXED : Board.HOME_SETUPS[0];
            }
            reloadBoard = true;
            switchBoard(to, false);
        }
        boardsChanged(hadPi);
        board.invalidate();
        toast((Board.isDefaultLayout() ? "Wall saved: our wall" : "Wall saved: " + Board.sideTitle('A')
                + (Board.hasSide('B') ? ", " + Board.sideTitle('B') : ""))
                + (!colours ? "" : Board.standardColors ? ". Lights: green start, blue hand, red finish"
                : ". Lights: blue = hold above, green = hold beside"));
    }

    /**
     * Where the holds of your own are on a board: a tap puts one beside a light or takes it away.
     * The small dark dots are the MoonBoard holds on the grid, to find your way.
     */
    private void pickOwn(final String onSet, final int dx, final java.util.Set<String> picked, final Runnable done) {
        final View gridView = new View(this) {
            final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            float cell, ox, oy;

            @Override
            protected void onMeasure(int w, int h) {
                int width = Math.min(MeasureSpec.getSize(w), dp(420));
                int tall = Math.round(width * (Board.ROWS + 1.2f) / (Board.COLS + 1.2f));
                // Never taller than the room there is: the whole board stays in sight.
                int room = getResources().getDisplayMetrics().heightPixels - dp(230);
                if (tall > room && room > 0) {
                    tall = room;
                    width = Math.round(tall * (Board.COLS + 1.2f) / (Board.ROWS + 1.2f));
                }
                setMeasuredDimension(width, tall);
            }

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                cell = getWidth() / (Board.COLS + 1.2f);
                ox = cell * 1.1f;
                oy = cell * 0.6f;
                pt.setStyle(android.graphics.Paint.Style.FILL);
                pt.setColor(Color.rgb(232, 184, 40));
                c.drawRect(0, 0, getWidth(), getHeight(), pt);
                for (int col = 0; col < Board.COLS; col++) {
                    for (int r = 1; r <= Board.ROWS; r++) {
                        String h = Board.name(col, r);
                        float x = ox + cell * col, y = oy + cell * (Board.ROWS - r);
                        pt.setStyle(android.graphics.Paint.Style.FILL);
                        pt.setColor(0xFF3A3A3A);
                        c.drawCircle(x, y, cell * (Board.hasHold(onSet, h) ? 0.13f : 0.05f), pt);
                        float jx = x + cell * 0.5f * dx, jy = y + cell * 0.5f;
                        if (picked.contains(h)) {
                            pt.setColor(Board.JUG_COLOR);
                            c.drawCircle(jx, jy, cell * 0.24f, pt);
                            pt.setStyle(android.graphics.Paint.Style.STROKE);
                            pt.setStrokeWidth(cell * 0.06f);
                            pt.setColor(0xE6000000);
                            c.drawCircle(jx, jy, cell * 0.24f, pt);
                        } else {
                            pt.setStyle(android.graphics.Paint.Style.STROKE);
                            pt.setStrokeWidth(cell * 0.04f);
                            pt.setColor(0x70000000);
                            c.drawCircle(jx, jy, cell * 0.2f, pt);
                        }
                    }
                }
            }

            @Override
            public boolean onTouchEvent(android.view.MotionEvent e) {
                if (e.getAction() == android.view.MotionEvent.ACTION_UP && cell > 0) {
                    int col = Math.round((e.getX() - ox) / cell - 0.5f * dx);
                    int r = Board.ROWS - Math.round((e.getY() - oy) / cell - 0.5f);
                    if (col >= 0 && col < Board.COLS && r >= 1 && r <= Board.ROWS) {
                        String h = Board.name(col, r);
                        if (!picked.remove(h)) picked.add(h);
                        invalidate();
                    }
                }
                return true;
            }
        };
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        p.setPadding(dp(12), dp(8), dp(12), 0);
        p.addView(gridView);
        final AlertDialog dialog = new Dlg(this)
                .setTitle("Tap where your own holds are")
                .setView(p)
                .setPositiveButton("Done", null)
                .setNeutralButton("All / none", null)
                .create();
        dialog.setOnDismissListener(d -> done.run());
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            if (picked.size() == Board.COLS * Board.ROWS) {
                picked.clear();
            } else {
                for (int col = 0; col < Board.COLS; col++) for (int r = 1; r <= Board.ROWS; r++) picked.add(Board.name(col, r));
            }
            gridView.invalidate();
        }));
        dialog.show();
    }

    private void pickBoardsOwned() {
        final List<String> labels = new ArrayList<>(), keys = new ArrayList<>();
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) {
            labels.add("Home wall \u00B7 " + homeLabel(Board.HOME_SETUPS[i]) + (Board.side(Board.HOME_SETUPS[i]) == 'B' ? needsB() : ""));
            keys.add("h:" + Board.HOME_SETUPS[i]);
        }
        if (Board.hasMixed()) {
            labels.add("Home wall \u00B7 " + mixedLabel() + (Board.hasSide('B') ? needsB() : ""));
            keys.add("h:" + Board.MIXED);
        }
        for (int i = 0; i < Board.SETUPS.length; i++) {
            labels.add(Board.SETUP_NAMES[i]);
            keys.add("g:" + Board.SETUPS[i]);
        }
        final java.util.Set<String> off = new java.util.HashSet<>(prefs.getStringSet("boardsOff", Collections.<String>emptySet()));
        final boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < on.length; i++) on[i] = !off.contains(keys.get(i));
        new Dlg(this)
                .setTitle("Boards you have")
                .setMultiChoiceItems(labels.toArray(new String[0]), on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Done", (d, w) -> {
                    java.util.Set<String> now = new java.util.HashSet<>();
                    for (int i = 0; i < on.length; i++) if (!on[i]) now.add(keys.get(i));
                    if (now.size() == keys.size()) {
                        toast("Keep at least one board");
                        return;
                    }
                    final boolean hadPi = piInUse();
                    prefs.edit().putStringSet("boardsOff", now).apply();
                    toast("Only the ticked boards show when you choose a board");
                    // The board on screen was unticked: on to the first that is left.
                    if (now.contains((Board.gym ? "g:" : "h:") + setup)) {
                        for (final String k : keys) {
                            if (now.contains(k)) continue;
                            leaveDraft(() -> {
                                switchBoard(k.substring(2), k.startsWith("g:"));
                                boardsChanged(hadPi);
                            });
                            return;
                        }
                    }
                    boardsChanged(hadPi);
                })
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Official boards only", (d, w) -> {
                    officialPending = true;
                    officialOnly(true);
                })
                .setOnDismissListener(d -> {
                    boolean own = officialPending, back = ownedFromPick;
                    officialPending = ownedFromPick = false;
                    if (own) return;
                    if (back) pickBoard();
                    else if (welcome != null) showSetup();
                })
                .show();
    }

    /** The ticks changed: let go of the Pi's box if no board needs it now; look for it if one newly does. */
    private void boardsChanged(boolean hadPi) {
        if (!piInUse()) {
            linkB.disconnect();
        } else if (!hadPi && !Board.gym && inSight && !linkB.isSet()) {
            String addr = prefs.getString("dev_B", null);
            if (addr != null) linkB.connect(addr, prefs.getString("devName_B", "Moonboard B"));
            else findControllers(false);
        }
        showLinkStatus();
    }

    private boolean officialPending;    // "Official boards only" was tapped: it reopens Set up itself

    /**
     * For a MoonBoard with its own LED box and nothing else (a friend's board, another gym): the
     * home wall's boards go away, and with them everything that needs the Raspberry Pi.
     */
    private void officialOnly(final boolean say) {
        final java.util.Set<String> off = new java.util.HashSet<>(prefs.getStringSet("boardsOff", Collections.<String>emptySet()));
        for (String h : Board.HOME_SETUPS) off.add("h:" + h);
        off.add("h:" + Board.MIXED);
        boolean any = false;
        for (String g : Board.SETUPS) any |= !off.contains("g:" + g);
        if (!any) for (String g : Board.SETUPS) off.remove("g:" + g);
        String to = prefs.getString("gymSetup", "2016");
        if (!Board.isSetup(to) || off.contains("g:" + to)) {
            for (String g : Board.SETUPS) {
                if (!off.contains("g:" + g)) {
                    to = g;
                    break;
                }
            }
        }
        final String go = Board.gym ? null : to;
        // An unsaved problem is asked about first; "keep editing" leaves everything as it was.
        leaveDraft(() -> {
            boolean hadPi = piInUse();
            prefs.edit().putStringSet("boardsOff", off).apply();
            if (go != null) switchBoard(go, true);
            boardsChanged(hadPi);
            if (welcome != null) {
                // The start screen says what the app is for: draw it again.
                closeWelcome();
                showWelcome();
                if (say) showSetup();
            }
            if (say) toast("Home wall boards hidden. Tap the board name to pick your MoonBoard.");
        });
    }

    /** The very first start: which kind of wall this is. Asked once; Set up changes it later. */
    private void askWall(final Runnable then) {
        prefs.edit().putBoolean("wallAsked", true).apply();
        new Dlg(this)
                .setTitle("What do you climb on?")
                .setItems(new String[]{"A MoonBoard with its own LED box (at home or in a gym)",
                        "Our home wall: two boards, one of them on a Raspberry Pi"}, (d, w) -> {
                    if (w == 0) officialOnly(false);
                })
                .setOnDismissListener(d -> then.run())
                .show();
    }

    private void pickTools() {
        final String[] labels = new String[TOOLS.length];
        final boolean[] on = new boolean[TOOLS.length];
        for (int i = 0; i < TOOLS.length; i++) {
            boolean queue = "queue".equals(TOOLS[i][0]);
            labels[i] = queue && !backupKnown() ? "\uD83D\uDC65 Queue and what's lit now (hidden: no backup computer found yet)" : TOOLS[i][1];
            on[i] = prefs.getBoolean("tool_" + TOOLS[i][0], true);
        }
        new Dlg(this)
                .setTitle("Buttons to show")
                .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Done", (d, w) -> {
                    SharedPreferences.Editor e = prefs.edit();
                    for (int i = 0; i < TOOLS.length; i++) e.putBoolean("tool_" + TOOLS[i][0], on[i]);
                    e.apply();
                    if (!tool("rest")) stopRest(-1);
                    if (!tool("beta")) closeBeta();
                    if (!tool("lists")) {
                        stopCircuit();
                        if (!fList.isEmpty()) showList("");
                    }
                    rebuildUi();
                })
                .setNegativeButton("Cancel", null)
                .setOnDismissListener(d -> {
                    if (welcome != null) showSetup();
                })
                .show();
    }

    // ------------------------------------------------------- the sound on "Begin"
    private File beginSoundFile() {
        return new File(getFilesDir(), "begin_sound");
    }

    private void askBeginSound() {
        final boolean has = !prefs.getString("beginSound", "").isEmpty();
        new Dlg(this)
                .setTitle("Sound when you press Begin")
                .setMessage("Pick any sound file on this device (mp3, m4a, wav, ogg): your own shout, or a clip you saved. "
                        + "It plays each time you press Begin." + (has ? "\n\nNow: " + prefs.getString("beginSound", "") : ""))
                .setPositiveButton("Pick a sound", (d, w) -> {
                    try {
                        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                        i.setType("audio/*");
                        i.addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(i, REQ_SOUND);
                    } catch (RuntimeException e) {
                        toast("No app found to pick a sound with");
                    }
                })
                .setNeutralButton(has ? "Play it" : "Cancel", (d, w) -> {
                    if (has) playBeginSound();
                })
                .setNegativeButton(has ? "No sound" : "", (d, w) -> {
                    beginSoundFile().delete();
                    prefs.edit().remove("beginSound").apply();
                })
                .show();
    }

    private void keepBeginSound(final Uri from) {
        if (from == null) return;
        String shown = "sound";
        try (android.database.Cursor c = getContentResolver().query(from, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) shown = c.getString(0);
        } catch (RuntimeException e) {
            // no name, then
        }
        final String name = shown;
        live.execute(() -> {
            String say = "\"" + name + "\" plays when you press Begin";
            File part = new File(getFilesDir(), "begin_sound.part");
            try (java.io.InputStream in = getContentResolver().openInputStream(from); java.io.OutputStream out = new java.io.FileOutputStream(part)) {
                if (in == null) throw new IOException("it can't be read");
                byte[] buf = new byte[1 << 16];
                long size = 0;
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if ((size += n) > 20_000_000L) throw new IOException("it is too long (20 MB at most)");
                }
            } catch (Exception e) {
                part.delete();
                say = "Couldn't take that sound: " + e.getMessage();
            }
            final boolean ok = part.isFile() && part.renameTo(beginSoundFile());
            final String s = say;
            main.post(() -> {
                if (destroyed) return;
                if (ok) {
                    prefs.edit().putString("beginSound", name).apply();
                    playBeginSound();
                }
                toast(s);
            });
        });
    }

    private android.media.MediaPlayer beginPlayer;

    private void playBeginSound() {
        if (prefs.getString("beginSound", "").isEmpty() || !beginSoundFile().isFile()) return;
        try {
            if (beginPlayer != null) beginPlayer.release();
            final android.media.MediaPlayer mp = new android.media.MediaPlayer();
            beginPlayer = mp;
            mp.setDataSource(beginSoundFile().getPath());
            mp.setOnCompletionListener(x -> {
                x.release();
                if (beginPlayer == x) beginPlayer = null;
            });
            mp.prepare();
            mp.start();
        } catch (Exception e) {
            beginPlayer = null;
        }
    }

    // ------------------------------------------------------------------ the tutorial
    // A pointer goes from button to button on the real screen and taps them, with a line about
    // each. While it runs nothing is lit and nothing is saved.

    private boolean touring;
    private Tour tour;

    private int versionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    // ---- the walkthrough (Guide): the long one, where you do the tapping yourself

    private Guide guide;
    private TextView menuPill;
    private android.widget.PopupMenu menuPopup;
    private int lightAsked, offAsked, guessAsked, longPressed, menuOpened;
    private List<Guide.Step> gSteps;
    private List<String> gParts;
    private Guide.Check gWhen;
    private int gPlace;         // the screen the steps being written are about
    // What a step noted when it came up, to tell what the user changed since.
    private Problem gWas, gMade;
    private int gInt;

    private void part(String name) {
        gParts.add(name);
        gWhen = null;
        gPlace = Guide.APP;
    }

    /** A step that is read: Next goes on. */
    private Guide.Step tell(String words) {
        return ask(() -> words, null, null);
    }

    private Guide.Step tell(String words, Guide.Target target) {
        return ask(() -> words, target, null);
    }

    /** A step the user does: it is done when the app shows that it is. */
    private Guide.Step ask(String words, Guide.Target target, Guide.Check done) {
        return ask(() -> words, target, done);
    }

    private Guide.Step ask(Guide.Words words, Guide.Target target, Guide.Check done) {
        Guide.Step s = new Guide.Step();
        s.chapter = gParts.size() - 1;
        s.words = words;
        s.target = target;
        s.done = done;
        s.when = gWhen;
        s.place = gPlace;
        gSteps.add(s);
        return s;
    }

    private View onScreen(String start) {
        return Dlg.find(root, start, false);
    }

    private View inBar(String start) {
        return Dlg.find(modeBox, start, true);
    }

    private View inTools(String start) {
        return Dlg.find(columns == 1 ? colL : toolRow, start, true);
    }

    private View inEditor(String start) {
        View v = Dlg.find(editPane, start, true);
        if (v == null && columns == 2) v = Dlg.find(colL, start, true);
        if (v == null && columns == 2) v = Dlg.find(colR, start, true);
        return v;
    }

    private View onStart(String tag) {
        return welcome == null ? null : welcome.findViewWithTag(tag);
    }

    private View seenOf(List<Button> l) {
        for (Button b : l) if (Guide.seen(b)) return b;
        return null;
    }

    private View listRow() {
        return list != null && list.getChildCount() > 0 ? list.getChildAt(0) : null;
    }

    private View backView() {
        return columns == 1 && Guide.seen(sideBack) ? sideBack : backButton;
    }

    private String backName() {
        View v = backView();
        return v instanceof TextView ? "*" + ((TextView) v).getText().toString().replace('\n', ' ') + "*" : "*\u2039 List*";
    }

    /** At the plain list, with nothing running. */
    private boolean plain() {
        return welcome == null && !editing && picking == 0 && play == null && fList.isEmpty() && !(pages && showingProblem);
    }

    private void makePlain() {
        if (welcome != null) {
            welcomed = true;
            closeWelcome();
        }
        if (editing) stopEditing();
        if (picking != 0) endPick(false);
        if (play != null) quitPlay();
        if (!fList.isEmpty()) {
            stopCircuit();
            showList("");
        }
        if (pages && showingProblem) toList();
    }

    /** A step that brings the user back to the plain list from wherever they are; left out when they are there. */
    private void needList() {
        ask(() -> welcome != null ? "First into the app: tap *Begin*."
                        : editing ? "First leave the editor: tap *\u2039 List* (and *Don't save*, unless you want to keep it)."
                        : picking != 0 || play != null ? "First end what is running: tap *\u2715* in the bar."
                        : !fList.isEmpty() ? "First back to all problems: tap *All problems* in the bar."
                        : "First back to the list: tap " + backName() + ".",
                () -> welcome != null ? onStart("begin") : editing ? inEditor("\u2039 List") : picking != 0 || play != null ? inBar("\u2715")
                        : !fList.isEmpty() ? inBar("All problems") : backView(),
                this::plain).auto(this::makePlain).skip(this::toMenu);
    }

    private boolean narrowed() {
        return isFiltered() || !query.trim().isEmpty() || !holdFilter.isEmpty();
    }

    /** A step that gets some problems into the list; left out when it has some. */
    private void needSome() {
        ask(() -> welcome != null ? (shown.isEmpty() ? "Tap *Wall* and choose one that has problems." : "Now tap *Begin*.")
                        : narrowed() ? "The list is empty as it is filtered. Tap *Filters*, then *Clear*, and empty the search box."
                        : "The list for this wall is empty" + (isMixed() ? ": the mixed wall has only the problems you set or save on it" : "")
                        + ". Tap *\u2302* (Home), then *Wall*, and choose one that has problems.",
                () -> welcome != null ? onStart(shown.isEmpty() ? "wall" : "begin") : narrowed() ? filterButton : pillHome,
                () -> welcome == null && !shown.isEmpty() && !Dlg.any() && !loading).auto(() -> { });
    }

    private boolean atProblem() {
        return welcome == null && !editing && picking == 0 && current != null && (!pages || showingProblem);
    }

    /** A step that gets a problem open on screen; left out when one is. */
    private void needProblem() {
        ask(() -> welcome != null ? (shown.isEmpty() && !narrowed() && !loading ? "This wall has no problems yet: tap *Wall* and choose one that has some."
                        : "First into the app: tap *Begin*.")
                        : editing ? "First leave the editor: tap *\u2039 List* (and *Don't save*, unless you want to keep it)."
                        : picking != 0 ? "First end what is running: tap *\u2715* in the bar."
                        : shown.isEmpty() ? (narrowed() ? "The list is empty as it is filtered. Tap *Filters*, then *Clear*, and empty the "
                        + "search box. Then tap a problem." : "The list for this wall is empty. Tap *\u2302* (Home), then *Wall*, and choose one "
                        + "that has problems.")
                        : "First open a problem: tap one in the list.",
                () -> welcome != null ? onStart(shown.isEmpty() && !narrowed() && !loading ? "wall" : "begin")
                        : editing ? inEditor("\u2039 List") : picking != 0 ? inBar("\u2715")
                        : shown.isEmpty() ? (narrowed() ? filterButton : pillHome) : listRow(),
                this::atProblem).auto(() -> {
                    if (welcome != null) {
                        welcomed = true;
                        closeWelcome();
                    }
                    if (editing) stopEditing();
                    if (picking != 0) endPick(false);
                    if (!shown.isEmpty()) select(shown.get(0));
                }).skip(() -> leaveAll(() -> {
                    if (!shown.isEmpty()) select(current != null && shown.contains(current) ? current : shown.get(0));
                }));
    }

    /** Something a test does a moment later, once a dialog has had time to open. */
    private void soon(Runnable r) {
        main.postDelayed(() -> {
            if (!destroyed && guide != null) r.run();
        }, 350);
    }

    private void guideSteps() {
        gSteps = new ArrayList<>();
        gParts = new ArrayList<>();
        final int ok = AlertDialog.BUTTON_POSITIVE, no = AlertDialog.BUTTON_NEGATIVE;

        part("The start screen");
        gPlace = Guide.ANY;
        tell("This is the long walkthrough: it goes through the whole app, and *you* do the tapping. Each step says what to tap and puts an "
                + "orange ring around it. When you have done it, the next step comes by itself.\n\n*Skip* passes a step, *Stop* ends the "
                + "walkthrough, *\u21C5* moves this card out of the way, and a tap on the part's name (\u25BE) jumps to another part.");
        tell("What you do here is real: the lights light and what you save is saved. Where a step has you make something, a later step "
                + "has you take it out again.");
        ask("Go to the start screen: tap *\u2302* (Home) in the top row.", () -> pillHome, () -> welcome != null).auto(this::showWelcome);
        gPlace = Guide.START;
        tell("The start screen plays music that the app makes itself. *\uD83D\uDD0A* mutes it, and the app remembers that. "
                + "A tap on the track's name, beside the speaker, goes on to another one.", () -> onStart("mute"));
        ask("The button after the track's name says how the tracks follow each other: *Shuffle* draws them by chance, new every "
                + "time; *In order* plays the album from its first track to its last and round again. Tap it.", () -> onStart("order"),
                () -> prefs.getBoolean("musicOrder", false) != (gInt == 1)).enter(() -> gInt = prefs.getBoolean("musicOrder", false) ? 1 : 0);
        ask("Tap it again to put it back as it was. (Or *Skip* to keep it.)", () -> onStart("order"),
                () -> prefs.getBoolean("musicOrder", false) != (gInt == 1)).enter(() -> gInt = prefs.getBoolean("musicOrder", false) ? 1 : 0);
        ask("Tap *Change album*.", () -> onStart("album"), () -> Dlg.open("Change album"));
        ask("Seventeen albums of 24 tracks, each in another kind of electronic music; the last four are dark and heavy. Tap one "
                + "to hear it: the one you choose is what plays from then on. Then tap *Done*.", null, () -> !Dlg.open("Change album"))
                .auto(() -> Dlg.press(ok));
        ask("*Climb with music* keeps the music playing after Begin, while you climb. Tap it.", () -> onStart("stay"),
                () -> prefs.getBoolean("musicStay", false) != (gInt == 1)).enter(() -> gInt = prefs.getBoolean("musicStay", false) ? 1 : 0);
        ask("Tap it once more to put it back as it was. (Or *Skip* to keep it.)", () -> onStart("stay"),
                () -> prefs.getBoolean("musicStay", false) != (gInt == 1)).enter(() -> gInt = prefs.getBoolean("musicStay", false) ? 1 : 0);
        ask("Tap *Choose your climbing coach*.", () -> onStart("coach"), () -> Dlg.open("Choose your climbing coach"));
        ask("Twelve cartoon coaches, each drawn to its own height and build, and *No coach*. Tap the one you want, then *Done*.",
                null, () -> !Dlg.open("Choose your climbing coach")).auto(() -> Dlg.press(ok));
        tell("You will see your coach once you are in the app: it stands where there is room on the screen, says something now and then, and cheers when you log a send. "
                + "On the wall it climbs: the moves of a problem's *Beta*, and an *\u221E Climb* hold by hold as the lights change. "
                + "A tall coach bends more; a short one cuts its feet loose where it cannot reach. On the ground it also "
                + "stretches, walks about, climbs the side of the board, and goes through the hand moves of the problem that is up. "
                + "*No coach* in that list takes it off the screen again.").when(() -> coach() != null);
        tell("When a newer version of the app is out, a green note on this screen says so, and a tap on it opens the page it is "
                + "downloaded from. For that the app asks GitHub for the latest version when this screen opens, at most once a "
                + "day; *Set up* has the switch *Tell me when a newer version is out*.");
        tell("*Set up* is where you say which boards you have, how your wall is built and which buttons you want. *? Tutorial* is the "
                + "one-minute tour that taps for you. The small buttons open the climbing videos, the two projects on GitHub, and "
                + "MoonBoard's own app, shop and community.", () -> onStart("setup"));
        ask("*Wall* is the wall you are climbing on. This is the one place where you choose it. Tap it.", () -> onStart("wall"),
                () -> Dlg.open("Which wall"));
        ask("These are the boards ticked under Set up. Choose the one you are standing at, or tap *Cancel* to stay on this one.",
                null, () -> !Dlg.open("Which wall") && !loading).auto(() -> Dlg.press(no));
        ask("Now into the app: tap *Begin*.", () -> onStart("begin"), () -> welcome == null).auto(() -> {
            welcomed = true;
            closeWelcome();
        });

        part("The Menu button, and the lights");
        needList();
        tell("This is the main screen: the buttons for everything the app does (your own problem, *AI problem*, *\u221E Climb*, *Games* and "
                + "more), and the list of climbs under them.", () -> actionRow);
        ask("There is your coach. You can put it where you like: *touch and hold* it until it lifts, drag it to another place and let go. It "
                + "stays there until the screen shows something else; after five minutes it walks to the board, climbs its side "
                + "and comes back.", null, () -> coachLayer != null && coachLayer.moved())
                .when(() -> coach() != null && coachLayer != null).auto(() -> coachLayer.carryTo(0.3f, 0.45f));
        needProblem();
        ask("*\u2630 Menu*, top left, with your wall's name on it, brings you back to those buttons and the list from anywhere: from a "
                + "problem, the AI, a game or an *\u221E Climb*. It asks first if something isn't saved. Tap it.", () -> boardButton,
                () -> menuTaps != gInt && !Dlg.any()).enter(() -> gInt = menuTaps).auto(this::toMenu).skip(this::toMenu);
        tell("These marks are the Bluetooth link to each board's lights; their colour changes when a board is connected. The app looks "
                + "for the boards and connects by itself, with no pairing. A tap on a mark connects again, looks for the boards afresh "
                + "or disconnects.", () -> chips);
        tell("When a board is not connected, a line under the top rows says why (Bluetooth off, a permission missing, board not found), "
                + "and a tap on it puts it right. Everything else in the app works without a board; only the lights need one.");

        part("The list: search, filters, sort");
        needList();
        tell("This is the list of problems for your board, with grade, setter and how often each was climbed. It scrolls. The line "
                + "above it says how many there are.", () -> list);
        ask("Search: tap the search box and type part of a name or of a setter, for example *the*.", () -> search,
                () -> !query.trim().isEmpty()).auto(() -> search.setText("the"));
        ask("The list now holds only what matches. Empty the search box again.", () -> search, () -> query.trim().isEmpty())
                .auto(() -> search.setText(""));
        ask("Tap *Filters*.", () -> filterButton, () -> Dlg.open("Filters"));
        ask("*Show* picks benchmarks, your own problems, favourites, your sends or the AI climbs you saved. Below it: hide what you have sent, the wall's angle, "
                + "and the grades from and to. Set what suits you, then tap *Done*. (*Clear* puts it all back.)",
                null, () -> !Dlg.open("Filters")).auto(() -> Dlg.press(ok));
        tell("While something is filtered the button shows a dot: *Filters \u2022*.", () -> filterButton);
        ask("Tap *Sort*.", () -> onScreen("Sort"), () -> Dlg.open("Sort problems by"));
        ask("Pick an order: most repeats, best rated, newest, by grade or by name.", null, () -> !Dlg.open("Sort problems by"))
                .auto(Dlg::back);

        part("Find by hold");
        needList();
        ask("You can also look for problems by the holds they use. Tap *Filters*, then *Find by hold\u2026* at the bottom.",
                () -> filterButton, () -> picking == 1).auto(() -> startPick(1));
        ask("Tap a hold or two on the picture. The list keeps only the problems that use all of them, and the bar counts them.",
                () -> board, () -> !holdFilter.isEmpty()).auto(() -> {
                    for (Problem p : shown) {
                        if (!p.start.isEmpty()) {
                            pickTap(p.start.get(0));
                            return;
                        }
                    }
                });
        ask(() -> "Tap *" + (pages ? "Show them" : "Done") + "* in the bar.", () -> inBar(pages ? "Show them" : "Done"), () -> picking == 0);
        ask("The bar says the list is narrowed to those holds: *Change* picks others. Tap its *\u2715* to see everything again.",
                () -> inBar("\u2715"), () -> holdFilter.isEmpty());

        part("Open a problem and light it");
        needList();
        needSome();
        ask("Tap a problem in the list.", this::listRow, () -> current != null && (pages ? showingProblem : current != gWas))
                .enter(() -> gWas = current).auto(() -> {
                    for (Problem p : shown) {
                        if (p != gWas) {
                            select(p);
                            return;
                        }
                    }
                });
        tell("The picture shows its holds on your board. The line by the picture says what each colour and shape means here. "
                + "Two fingers zoom and move the picture; a double tap zooms in and back out.", () -> board);
        ask("Tap *Light it* to put the problem on the wall. (With *Light a problem when I tap it* ticked in the \u22EE menu it lit "
                + "already when you opened it.)", () -> onScreen("Light it"), () -> lightAsked != gInt).enter(() -> gInt = lightAsked);
        ask("The arrows step through the list without going back to it. Tap the one for the next problem.",
                () -> onScreen("Next \u25BC") != null ? onScreen("Next \u25BC") : Dlg.described(root, "Next problem"), () -> current != gWas)
                .enter(() -> gWas = current).auto(() -> step(1));
        tell("This line has the name, grade, setter and repeats. A tap on it opens everything you can do with the problem; so does "
                + "a long press on a problem in the list.", () -> infoText);
        ask("Try it: tap that line (or press and hold a problem in the list).", () -> infoText, () -> longPressed != gInt)
                .enter(() -> gInt = longPressed).when(() -> current != null).auto(() -> onLongPress(current));
        ask("*Copy into a new problem of mine* opens it in the editor to change. *Twins and mirrors* shows the same climb mirrored, "
                + "or on your other holds. Sends and favourites are here too, and for your own problems *Edit* and *Delete*. "
                + "Close this again: tap beside it or press Back.", null, () -> !Dlg.any()).when(Dlg::any).auto(Dlg::back);
        tell("On one board of a wall with two boards, that list also has *Copy onto the mixed wall*: the same problem, set on "
                + "both boards together.").when(() -> !Board.gym && !isMixed() && boardOn(Board.MIXED, false));

        part("Sends, favourites, logbook");
        needProblem();
        ask("This one is logged as sent already. Open a problem you have not sent.", this::listRow, () -> current != null && !isSent(current))
                .auto(() -> {
                    for (Problem p : shown) {
                        if (!isSent(p)) {
                            select(p);
                            return;
                        }
                    }
                });
        needProblem();
        ask("Say you climbed it: tap *\u2713*.", () -> seenOf(sentButtons), () -> Dlg.open("Sent \""));
        ask("Tap how many goes it took. That logs the send, with a hooray, and a cheer from your coach if you chose one.", null,
                () -> isSent(gWas) && !Dlg.any())
                .enter(() -> gWas = current).auto(() -> Dlg.tap("Flash"));
        tell("The \u2713 is filled in now, here and in the list, and the send is in your logbook. *Hide problems I've sent* in "
                + "Filters takes sent problems out of the list.", () -> seenOf(sentButtons));
        ask("If you did not really climb it, take the send out again: tap *\u2713* once more and choose *Remove the send*. "
                + "(Or *Skip* to keep it.)", () -> seenOf(sentButtons), () -> !isSent(gWas) && !Dlg.any())
                .when(() -> gWas != null && isSent(gWas)).auto(() -> {
                    onSentClick(gWas);
                    soon(() -> Dlg.tap("Remove the send"));
                });
        ask("*\u2661* keeps a favourite. Tap it.", () -> seenOf(favButtons), () -> current != null && isFav(current) != (gInt == 1))
                .enter(() -> gInt = current != null && isFav(current) ? 1 : 0);
        ask("Tap it once more to put it back as it was. (Or *Skip*.)", () -> seenOf(favButtons),
                () -> current != null && isFav(current) != (gInt == 1)).enter(() -> gInt = current != null && isFav(current) ? 1 : 0);
        ask("Your logbook: tap *\u22EE*, top right, then *My logbook*.", () -> menuPill, () -> Dlg.open("My logbook"))
                .auto(this::showLogbook);
        ask("It counts your sends by grade, with the latest below. *Show my sends* puts them in the list. Close it with *OK*.",
                null, () -> !Dlg.open("My logbook")).auto(() -> Dlg.press(ok));

        part("Set a problem of your own");
        needList();
        ask("Tap *+ New*.", () -> onScreen("+ New"), () -> editing);
        tell("This is the editor. Each tap on a hold changes it: first a *start* hold, then a *hand* hold, then the *finish*, "
                + "then off again. The line by the picture shows the colours.", () -> board);
        ask("Make a small problem: tap holds until it has at least one start hold and one finish hold.", () -> board,
                () -> draft != null && !draft.start.isEmpty() && !draft.end.isEmpty()).auto(() -> {
                    for (Problem p : shown) {
                        if (p.start.isEmpty() || p.end.isEmpty() || p.start.get(0).equals(p.end.get(0))) continue;
                        cycleHold(p.start.get(0));
                        for (int i = 0; i < 3; i++) cycleHold(p.end.get(0));
                        if (draft != null && !draft.start.isEmpty() && !draft.end.isEmpty()) return;
                    }
                });
        ask("Give it a name: tap *Problem name* and type one, say *Walkthrough*.", () -> editName,
                () -> editName != null && editName.getText().toString().trim().length() > 0).auto(() -> editName.setText("Walkthrough"));
        ask("Tap *Guess*: the app proposes a grade from the holds and the moves. The boxes beside it set the grade and the wall "
                + "angle by hand.", () -> inEditor("Guess"), () -> guessAsked != gInt).enter(() -> gInt = guessAsked);
        tell("*\u21B6* takes back the last tap, *Clear* empties the board, and *Light it* shows it on the wall before you save.",
                () -> inEditor("Light it"));
        tell("More in the editor, where your board has it: the pill *Feet only* (on the mixed wall it reads *Red: \u2026*) lets one "
                + "more tap make a hold red, for the feet only; *Jugs on* shows a dot in every spot with no MoonBoard hold, for a "
                + "jug of your own; and *\uD83D\uDD90 Beta* shows which hand the app would put on which hold of what you have set.");
        ask("Tap *Save*.", () -> inEditor("Save"), () -> !editing && current != null && current.mine && !Dlg.any())
                .enter(() -> gMade = null).after(() -> gMade = current);
        tell("Saved. The app also made a copy for the other wall angle, with the grade moved two steps. Your own problems are found "
                + "with *Filters*, *Show*, *My problems*.");
        ask("Now take it out again. This is the one you saved: tap the line with its name under the picture, choose *Delete*, "
                + "then *Delete* once more. Its copy for the other angle goes with it. (*Skip* keeps both.)",
                () -> infoText, () -> gMade != null && gMade.deleted)
                .when(() -> gMade != null && !gMade.deleted).enter(() -> {
                    if (gMade != null && !editing && picking == 0 && (current != gMade || (pages && !showingProblem))) select(gMade);
                }).after(() -> {
                    // The copy for the other angle was made by this walkthrough too.
                    Problem tw = twinOf(gMade);
                    if (tw == null || tw.deleted || !canChange()) return;
                    long was = tw.modified;
                    tw.deleted = true;
                    tw.modified = stamp(was);
                    if (!persistMine()) {
                        tw.deleted = false;
                        tw.modified = was;
                    }
                    refilterNow();
                }).auto(() -> {
                    confirmDelete(gMade);
                    soon(() -> Dlg.press(ok));
                });

        part("The AI setter");
        tell("The AI buttons are switched off on this device: *Set up*, then *Buttons to show*, turns them on. *Next* goes on to the next part.")
                .when(() -> !(tool("ai")));
        gWhen = () -> tool("ai");
        needList();
        ask("Tap *\u2728 AI problem*.", () -> pillAi, () -> Dlg.open("\u2728 AI problem"));
        ask("Choose the *grade* and the wall *angle*. The rest can stay as it is: how many holds, the style, the reach (6 is the "
                + "middle), how hard for the grade, jugs of your own and foot holds. Then tap *Set a problem*.", null,
                () -> editing && aiLast != null && editingOriginal == null && !Dlg.any()).auto(() -> Dlg.press(ok));
        tell("The app set this problem and opened it in the editor. The line above the board has the grade and the biggest move; a tap on it shows all the moves. "
                + "You can change holds as in any problem of yours.", () -> infoText);
        ask("*Another* sets a new one with the same choices; *\u2699* changes the choices. Tap *Another*.", () -> inEditor("Another"),
                () -> editing && draft != gWas && !Dlg.any()).enter(() -> gWas = draft);
        ask("One you like gets a name and *Save*, like your own. For now leave without saving: tap *\u2039 List*, then *Don't save*.",
                () -> inEditor("\u2039 List"), () -> !editing && !Dlg.any()).auto(() -> {
                    leaveDraft(this::toList);
                    soon(() -> Dlg.tap("Don't save"));
                });
        tell("With a problem open, *\u2728 Like this* in the row under it has the app set a new problem much like that one: about as "
                + "hard, a step harder or a step easier.");

        part("\u221E Climb: the endless route");
        tell("The AI buttons, and \u221E Climb with them, are switched off on this device: *Set up*, then *Buttons to show*, turns them on. *Next* goes on to the next part.")
                .when(() -> !(tool("ai")));
        gWhen = () -> tool("ai");
        needList();
        ask("Tap *\u221E Climb*.", () -> onScreen("\u221E Climb"), () -> Dlg.open("\u221E Endless route"));
        ask("An endless route lights hold after hold: up the wall, across the top, down again, for as long as you set. Choose a "
                + "grade, the seconds for each new hold and how long it runs, then tap *Start*.", null, () -> picking == 4 && !Dlg.any())
                .auto(() -> Dlg.press(ok));
        tell("You have 20 seconds to get on the wall (*Go now* starts at once). Then the first holds flash and it begins. The bar "
                + "says which holds are for the hands and which for the feet, and counts the time; *Slower* and *Faster* in it "
                + "change the seconds for each new hold while you climb.", () -> modeBox);
        tell("Your coach climbs the route with you. On the picture it moves to every new hold as it lights: its hands on the "
                + "holds for the hands, its feet on the holds for the feet, or with *any feet* wherever its legs reach.", () -> board)
                .when(() -> picking == 4 && coach() != null);
        ask("Tap *Pause* in the bar.", () -> inBar("Pause"), () -> picking == 4 && endStage == 3);
        ask("And *Go* to carry on.", () -> inBar("Go"), () -> picking == 4 && endStage != 3).when(() -> picking == 4);
        ask("End it with *\u2715* (it asks first when you are well into it).", () -> inBar("\u2715"), () -> picking != 4 && !Dlg.any())
                .auto(() -> endPick(false));
        tell("*Your own\u2026* in that dialog is for endless climbs you set yourself: you tap the holds in order, as many as you "
                + "like, and choose the seconds per move. They are kept on this device.");

        part("Rest timer, beta, videos");
        needProblem();
        tell("These buttons are for the open problem. Where they are in a row that is longer than the screen, it scrolls sideways.",
                () -> columns == 1 ? colL : toolRow);
        ask("Tap *\u23F1 Rest*.", () -> inTools("\u23F1 Rest"), () -> Dlg.open("\u23F1 Rest timer")).when(() -> tool("rest"));
        ask("The rest timer counts down *on the wall*: a column of lights that empties from the top, while the problem stays lit. "
                + "Two climbers can each have one, and *On the wall* makes the column wider. Tap a time, say *30 s*.", null, this::resting).when(() -> tool("rest"))
                .auto(() -> Dlg.tap("30 s"));
        ask("The bar shows the time left; *+30 s* adds to it. Stop the timer with *\u2715*.", () -> inBar("\u2715"), () -> !resting())
                .when(() -> tool("rest") && resting());
        ask("Tap *\uD83D\uDD90 Beta*: the app works out which hand goes to which hold.", () -> inTools("\uD83D\uDD90 Beta"),
                () -> betaMoves != null).when(() -> tool("beta"));
        tell("Your coach is on the wall and climbs the problem by this beta, over and over. The beta says where the hands go; the "
                + "feet are the coach's own, where its legs reach, so another coach climbs it another way.", () -> board)
                .when(() -> tool("beta") && betaMoves != null && coach() != null);
        ask("*move \u25B6* (or *\u25B6*) lights the moves one at a time, and your coach makes each move. *Edit* lets you put in your own beta, which is then the one "
                + "shown; its bar has *Undo*, *L\u2194R* for the other hand, *More* (a note, or starting over) and *Save*. "
                + "Close the beta with *\u2715*.", () -> inBar("\u2715"), () -> betaMoves == null && betaEdit == null)
                .when(() -> tool("beta") && betaMoves != null).auto(this::closeBeta);
        ask("Tap *\u25B6 Video*.", () -> inTools("\u25B6 Video"), () -> Dlg.open("Videos")).when(() -> tool("video"));
        ask("Videos of the problem are kept here: *Record* one, take one *From the phone*, or add a link to Instagram or YouTube. "
                + "The two searches look for other people's videos of it. A video of your own plays in the app, at *\u00BD speed* if you "
                + "like, and a link can be taken off again. Tap *Close*.", null, () -> !Dlg.open("Videos"))
                .when(() -> tool("video")).auto(Dlg::back);

        part("Lists, circuits, sessions, queue");
        tell("The lists are switched off on this device: *Set up*, then *Buttons to show*, turns them on. *Next* goes on to the next part.")
                .when(() -> !(tool("lists")));
        gWhen = () -> tool("lists");
        needProblem();
        ask("Lists are your own collections: a warm-up, projects, a circuit. Tap *+ List* to put this problem on one.",
                () -> inTools("+ List"), () -> Dlg.open("New list for") || Dlg.open("Lists for"));
        ask(() -> Dlg.open("New list for") ? "You have no list yet. Type a name for one, say *Warm-up*, and tap *OK*."
                        : "Tick a list (or make one with *New list\u2026*), then tap *Save*.", null, () -> !Dlg.any())
                .auto(() -> {
                    if (Dlg.open("New list for")) Dlg.type("Walkthrough list");
                    else Dlg.row(0);
                    soon(() -> Dlg.press(ok));
                });
        needList();
        ask("Now tap *\u2630 Lists* in the row of buttons.", () -> pillLists, () -> Dlg.open("\u2630 Lists"));
        ask("Tap your list, then *Show it*.", null, () -> !fList.isEmpty() && !Dlg.any()).auto(() -> {
            List<String> names = Lists.names(myLists);
            while (Dlg.back()) { }
            if (!names.isEmpty()) showList(names.get(0));
        });
        tell("The list now holds only that list's problems, and the bar says so. *Climb it as a circuit*, in the same menu, takes you "
                + "through them one after the other, with a rest timer between if you want one; *Rename* is there too.", () -> modeBox);
        ask("Back to everything: tap *All problems* in the bar.", () -> inBar("All problems"), () -> fList.isEmpty())
                .when(() -> !fList.isEmpty());
        tell("*\u2728 Build a session\u2026*, under \u2630 Lists, makes a list for today: a warm-up, problems around your grade and "
                + "easier ones to finish, for the time you have.");
        ask("To delete a list: *\u2630 Lists*, tap the list, *Delete the list*. Do that with the practice one now, or tap *Skip* to "
                + "keep it.", () -> pillLists, () -> Lists.names(myLists).size() < gInt && !Dlg.any())
                .enter(() -> gInt = Lists.names(myLists).size()).when(() -> !Lists.names(myLists).isEmpty()).auto(() -> {
                    List<String> names = Lists.names(myLists);
                    if (names.isEmpty()) return;
                    listMenu(names.contains("Walkthrough list") ? "Walkthrough list" : names.get(0));
                    soon(() -> {
                        Dlg.tap("Delete the list");
                        soon(() -> Dlg.press(ok));
                    });
                });
        tell(tool("queue") ? "*\uD83D\uDC65 Queue* is a waiting list shared by everyone at the wall who uses the same backup computer: "
                + "*+ Queue* under a problem adds it, and everyone sees what is on the wall now and what is next."
                : "The *Queue* is a waiting list shared by everyone at the wall. It needs a backup computer (\u22EE, then Backup\u2026) "
                + "and stays hidden until one is found.");

        part("Random pick and games");
        tell("Random and the games are switched off on this device: *Set up*, then *Buttons to show*, turns them on. *Next* goes on to the next part.")
                .when(() -> !(tool("games") || tool("random")));
        gWhen = () -> tool("games") || tool("random");
        needList();
        ask("*\uD83C\uDFB2 Random* opens any problem from the list as it is filtered now. Tap it.", () -> onScreen("\uD83C\uDFB2 Random"),
                () -> current != gWas && current != null).enter(() -> gWas = current).when(() -> tool("random") && shown.size() > 1);
        needList();
        ask("Tap *\uD83C\uDFAE Games*.", () -> pillGames, () -> Dlg.open("\uD83C\uDFAE Games")).when(() -> tool("games"));
        ask("On your own: Lights out, On the minute, Mystery grade, Handicap dice, Twins and mirrors. Together: duels, H-O-R-S-E, "
                + "Pointer, Simon, Add-on, Eliminate. Each row says what the game is. Try one: tap *Handicap dice*.", null,
                () -> play != null && !Dlg.any()).when(() -> tool("games")).auto(() -> Dlg.tap("Handicap dice"));
        ask("The dice gave the problem a rule: the bar says which. *Roll* throws again. End the game with *\u2715*.",
                () -> inBar("\u2715"), () -> play == null).when(() -> tool("games") && play != null);
        needList();
        ask("One more: *\uD83C\uDFAE Games* again, then *\uD83C\uDF89 Party lights* at the bottom.", () -> pillGames,
                () -> partyEnd > SystemClock.uptimeMillis()).when(() -> tool("games")).auto(this::startParty);
        tell("Every game ends with the *\u2715* in its bar. The games for two or more ask for the climbers' names first and keep "
                + "the score.");

        part("A message on the board");
        tell("The games, and the message with them, are switched off on this device: *Set up*, then *Buttons to show*, turns them on. *Next* goes on to the next part.")
                .when(() -> !(tool("games")));
        gWhen = () -> tool("games");
        needList();
        ask("The lights can write. Tap *\uD83C\uDFAE Games*, then *\uD83D\uDCAC Message*.", () -> pillGames,
                () -> Dlg.open("Write on the board")).auto(this::showMessage);
        ask("Type a few words, or tap a ready one like *SEND IT*. Choose a colour and a speed, then tap *Send*.", null,
                () -> messageText != null && !Dlg.any()).auto(() -> {
                    Dlg.type("GO");
                    Dlg.press(ok);
                });
        ask("The letters come one at a time, on the mixed wall two at a time: one on each board. The screen shows them too. Stop it with *\u25A0 Stop the message* "
                + "(the Back key does the same).", () -> stopButton, () -> messageText == null).when(() -> messageText != null)
                .auto(() -> stopMessage(true));

        part("Lights off and the \u22EE menu");
        needList();
        ask("*Lights off* turns every light off and stops the timers. Tap it.", () -> onScreen("Lights off"), () -> offAsked != gInt)
                .enter(() -> gInt = offAsked).when(() -> tool("off"));
        ask("Open the *\u22EE* menu, top right: tap it.", () -> menuPill, () -> menuOpened != gInt).enter(() -> gInt = menuOpened);
        ask("From the top: whether a problem lights as soon as you tap it; connecting the boards; letting other phones use the "
                + "board too; which hold sets are on the wall; the standard MoonBoard colours (on a wall with nothing beside its lights) or, on a gym "
                + "board, the light above each hold as well; the logbook; a check for new problems; the backup; problems to and "
                + "from a file; sharing with someone nearby; Set up; the short Tutorial, this Walkthrough, and Help. "
                + "While the music plays in here (*Climb with music*), the menu also has *\u266A Next track*, *\u266A Change album\u2026*, *\u266A Shuffle* "
                + "and *\u266A Music off*. Close the menu: tap beside it.", null, () -> menuPopup == null).auto(() -> {
                    if (menuPopup != null) menuPopup.dismiss();
                });
        tell("*Help* in that menu has the whole app in writing, to read up on anything.");

        part("Set up");
        needList();
        gPlace = Guide.ANY;
        ask("Set up is on the start screen. Tap *\u2302* (Home).", () -> pillHome, () -> welcome != null).auto(this::showWelcome);
        gPlace = Guide.START;
        ask("Tap *\u2699 Set up*.", () -> onStart("setup"), () -> Dlg.open("Set up"));
        gPlace = Guide.ANY;
        ask("Tap *Boards you have*.", null, () -> Dlg.open("Boards you have")).auto(() -> Dlg.tap("Boards you have"));
        ask("Tick the boards you really climb on: the others leave the board list. (Leave *Official boards only* alone unless you "
                + "mean it: it unticks your home wall.) Tap *Cancel*, or *Done* if you changed something.", null,
                () -> !Dlg.open("Boards you have")).auto(() -> Dlg.press(no));
        ask("Next, in Set up, tap *Buttons to show*. (If Set up closed, open it again with *\u2699 Set up*, or from the \u22EE menu.)",
                () -> onStart("setup"), () -> Dlg.open("Buttons to show")).auto(() -> {
                    if (!Dlg.open("Set up")) showSetup();
                    soon(() -> Dlg.tap("Buttons to show"));
                });
        ask("Every tick is a button on the main screen. Untick what you never use and the screen gets calmer; it can all be "
                + "ticked again here. Tap *Cancel*, or *Done* if you changed something.", null, () -> !Dlg.open("Buttons to show"))
                .auto(() -> Dlg.press(no));
        tell("Also in Set up: *My wall* (one board or two side by side, which hold sets sit on the grid and which beside the "
                + "lights, where jugs of your own are); *Holds on the wall*; *Missing or broken holds* (tap a lost hold and other "
                + "people's problems that need it are hidden); *Light test*, which finds a dead light; the *sound when you press "
                + "Begin*; the *hooray* for a send (clapping and whistles, a chime, or none); "
                + "*Tell me when a newer version is out*, the switch for the note on the start screen; *Your name and backup*; and *Privacy*, what the app keeps and sends.");
        ask("Close Set up: tap *Close*.", null, () -> !Dlg.any()).when(Dlg::any).auto(() -> {
            for (int i = 0; i < 4 && Dlg.back(); i++) { }
        });

        part("Backup, sharing and help");
        gPlace = Guide.ANY;
        tell("*\u22EE*, then *Backup\u2026*: give your name and the address of a computer of yours that keeps a copy of your problems, "
                + "sends, favourites, lists and beta. The app then backs up by itself whenever that computer is in reach, and other "
                + "devices with the same backup share them.");
        tell("*Save my problems to a file* and *Import problems from a file* move your problems by hand. *Share climbs with someone "
                + "nearby\u2026* sends them to another phone on the same Wi-Fi, or as a file by Quick Share or Bluetooth.");
        tell("*Check for new problems* looks for a newer list of problems for the boards and adds what is new.");
        tell("Board Lights also runs in a web browser, on an iPhone too, to look problems up and set your own, and as a program on "
                + "a Linux or Windows computer that lights the wall over Bluetooth. Both have the problems and your own, not the "
                + "AI, the games or the coaches. The *Board Lights* link on the start screen leads to the page that says how.");
        tell("That was the whole app. This walkthrough opens again at any part from the start screen or the \u22EE menu, and *Help* "
                + "there has it all in writing. Have a good session!");
        gWhen = null;
    }

    /** The walkthrough's button: asks which part, then starts there. */
    private void startGuide() {
        if (tour != null || root == null) return;
        guideSteps();
        final int n = gParts.size(), at = Math.max(0, Math.min(prefs.getInt("guideAt", 0), n - 1)), been = prefs.getInt("guideDone", 0);
        String[] items = new String[n];
        for (int i = 0; i < n; i++) items[i] = (i + 1) + "  \u00B7  " + gParts.get(i) + ((been >> i & 1) != 0 ? "   \u2713" : "");
        new AlertDialog.Builder(this)
                .setTitle("Walkthrough \u00B7 you do the tapping \u00B7 " + gSteps.size() + " steps in " + n + " parts")
                .setItems(items, (d, w) -> beginGuide(w))
                .setPositiveButton(at > 0 ? "Carry on at part " + (at + 1) : "Start at part 1", (d, w) -> beginGuide(at))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void beginGuide(int part) {
        stopGuide();
        guideSteps();
        guide = new Guide(this, main, gParts, gSteps, new Guide.Events() {
            @Override
            public void choose() {
                startGuide();
            }

            @Override
            public void arrive(Guide.Step s) {
                guideArrive(s);
            }

            @Override
            public boolean fits(Guide.Step s) {
                return guideFits(s);
            }

            @Override
            public void finished(int chapter) {
                prefs.edit().putInt("guideDone", prefs.getInt("guideDone", 0) | 1 << chapter)
                        .putInt("guideAt", Math.min(chapter + 1, gParts.size() - 1)).apply();
            }

            @Override
            public void over(boolean all) {
                Guide g = guide;
                guide = null;
                Dlg.say(null);
                if (all) {
                    prefs.edit().putInt("guideAt", 0).apply();
                } else if (g != null) {
                    prefs.edit().putInt("guideAt", Math.max(0, g.chapter())).apply();
                    toast("Walkthrough stopped. It carries on from this part: \u22EE, then Walkthrough.");
                }
            }
        });
        addContentView(guide, new ViewGroup.LayoutParams(-1, -1));
        guide.go(part);
    }

    /** The walkthrough is about the start screen or about the app: whichever it is comes up, so it never talks of a screen that isn't there. */
    private void guideArrive(Guide.Step s) {
        if (s.place == Guide.START && welcome == null) showWelcome();
        else if (s.place == Guide.APP && welcome != null) enter();
    }

    private boolean guideFits(Guide.Step s) {
        return s.place == Guide.ANY || (s.place == Guide.START) == (welcome != null);
    }

    private void stopGuide() {
        if (guide != null) guide.end();
        guide = null;
        Dlg.say(null);
    }

    /** A test: runs the walkthrough by its stand-ins, to the end or to one step, and takes a picture. */
    private void testGuide(final Intent in) {
        final int part = in.getIntExtra("part", 0), stop = in.getIntExtra("stop", -1);
        final String shot = in.getStringExtra("shot");
        stopGuide();
        guideSteps();
        if (part == 0) showWelcome();
        final Guide[] g = new Guide[1];
        final Runnable picture = () -> {
            if (destroyed) return;
            android.util.Log.i("BoardLights", "guide summary " + g[0].summary() + " | parts " + gParts.size() + " | at step " + (g[0].at() + 1)
                    + " | dialog \"" + Dlg.title() + "\" | mine " + myProblems().size() + " sends " + sends.size()
                    + " lists " + Lists.names(myLists).size());
            drawScreen(shot);
            stopGuide();
            for (int i = 0; i < 6 && Dlg.back(); i++) { }
            if (menuPopup != null) menuPopup.dismiss();
            testW = testH = 0;
            rebuildUi();
        };
        g[0] = guide = new Guide(this, main, gParts, gSteps, new Guide.Events() {
            @Override
            public void choose() {
            }

            @Override
            public void arrive(Guide.Step s) {
                guideArrive(s);
            }

            @Override
            public boolean fits(Guide.Step s) {
                return guideFits(s);
            }

            @Override
            public void finished(int chapter) {
                android.util.Log.i("BoardLights", "guide part " + (chapter + 1) + " gone through: " + gParts.get(chapter));
            }

            @Override
            public void over(boolean all) {
                guide = null;
                Dlg.say(null);
                main.postDelayed(picture, 400);
            }
        });
        addContentView(guide, new ViewGroup.LayoutParams(-1, -1));
        guide.skipping = in.getBooleanExtra("skip", false);
        guide.run(part, stop, picture);
    }

    /** The walkthrough's card and ring, and the dialog that is open, into a test's picture. */
    private void drawGuide(android.graphics.Canvas cv, int w, int h) {
        try {
            for (int pass = 0; pass < 2; pass++) {
                guide.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                guide.layout(0, 0, w, h);
                guide.place();
            }
            guide.draw(cv);
            guide.requestLayout();
            AlertDialog a = Dlg.top();
            View decor = a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
            if (decor != null) {
                cv.drawColor(0x88000000);
                decor.measure(View.MeasureSpec.makeMeasureSpec(Math.min(w - dp(32), dp(520)), View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(h - dp(48), View.MeasureSpec.AT_MOST));
                decor.layout(0, 0, decor.getMeasuredWidth(), decor.getMeasuredHeight());
                cv.save();
                cv.translate((w - decor.getMeasuredWidth()) / 2f, (h - decor.getMeasuredHeight()) / 2f);
                decor.draw(cv);
                cv.restore();
                decor.requestLayout();
            }
        } catch (RuntimeException e) {
            android.util.Log.w("BoardLights", "walkthrough picture", e);
        }
    }

    private View firstRow() {
        return list != null && list.getChildCount() > 0 && list.isShown() ? list.getChildAt(0) : null;
    }

    private void startTour() {
        if (tour != null || root == null) return;
        stopGuide();
        prefs.edit().putInt("tourSeen", versionCode()).apply();
        touring = true;
        final Problem was = current;
        final boolean wasPage = showingProblem, wasListOnly = listOnly;
        List<Tour.Step> s = new ArrayList<>();
        if (welcome != null) {
            s.add(new Tour.Step("Welcome to Board Lights! A one-minute tour: the pointer shows each thing and taps it for you. "
                    + "Tap Next to go on, or Skip.", null, null));
            s.add(new Tour.Step("This is the start screen. \"Set up\" is where you choose the boards you have and which buttons "
                    + "you want to see. \"Tutorial\" shows this tour again; \"Walkthrough\" is the long one, where you do the tapping yourself.", () -> welcome == null ? null : welcome.findViewWithTag("setup"), null));
            s.add(new Tour.Step("The start screen plays music the app makes itself. The speaker mutes it, Shuffle / In order beside the track's name says how the tracks follow each other, \"Change album\" has "
                    + "17 albums, each in another kind of electronic music, and \"Climb with music\" keeps it playing while you climb.",
                    () -> welcome == null ? null : welcome.findViewWithTag("album"), null));
            s.add(new Tour.Step("\"Choose your climbing coach\" puts a cartoon coach on the screen once you are in the app. It cheers you on, goes through "
                    + "a problem's moves, and on the wall it climbs a problem's beta and the endless \u221E Climb, hold by hold. "
                    + "Touch and hold the coach to move it.",
                    () -> welcome == null ? null : welcome.findViewWithTag("coach"), null));
            s.add(new Tour.Step("\"Wall\" is the wall you are climbing on. Here is where you choose it.",
                    () -> welcome == null ? null : welcome.findViewWithTag("wall"), null));
            s.add(new Tour.Step("Begin opens your wall.", () -> welcome == null ? null : welcome.findViewWithTag("begin"), this::enter));
        } else {
            s.add(new Tour.Step("A one-minute tour: the pointer shows each thing and taps it for you. Tap Next to go on, or Skip.",
                    null, null));
        }
        s.add(new Tour.Step(Board.gym || !piInUse()
                ? "\u2630 Menu, with your wall's name: from anywhere it brings you back to this screen, the tools with the list of climbs under them. "
                + "The dot beside it shows whether the light box is connected: tap it to connect."
                : "\u2630 Menu, with your wall's name: from anywhere it brings you back to this screen, the tools with the list of climbs under them. "
                + "The dots beside it show whether each light box is connected: tap them to connect.", () -> boardButton, () -> {
                    if (pages && showingProblem && !editing) toList();
                }));
        s.add(new Tour.Step("Find a problem: search by name, put the list in another order with Sort, or open Filters for grade, angle, benchmarks, your sends, "
                + "and \"Find by hold\".", () -> filterButton, null));
        List<String> can = new ArrayList<>();
        can.add("set your own problem with \"+ New\" (with holds for the feet only, if you like)");
        if (tool("ai")) can.add("let the AI set one");
        if (tool("ai")) can.add("climb an endless route with \"\u221E Climb\"");
        if (tool("lists")) can.add("keep lists and circuits");
        if (tool("queue")) can.add("share a queue with your friends");
        if (tool("games")) can.add("play a game");
        if (tool("random")) can.add("open a problem at random");
        if (tool("off")) can.add("turn the lights off");
        s.add(new Tour.Step("The row of tools: " + android.text.TextUtils.join(", ", can) + ". Set up chooses which buttons show.",
                () -> actionRow, null));
        s.add(new Tour.Step("Tap a problem to see it on the board. With a light box connected it lights up on the wall too.",
                this::firstRow, () -> {
                    if (!editing && picking == 0 && !shown.isEmpty()) {
                        select(shown.get(0));
                        list.setItemChecked(0, true);
                    }
                }));
        s.add(new Tour.Step("The board shows the holds; the colour key says what each colour means. Pinch to zoom in.",
                () -> board, null));
        s.add(new Tour.Step("\"Light it\" puts the problem on the wall. The arrows go to the next problem, \u2713 logs your send "
                + "and \u2661 keeps a favourite.", () -> columns == 1 ? colR : sideCol.isShown() ? sideCol : navBar, null));
        s.add(new Tour.Step("A tap on the line with the problem's name, or a long press on a problem in the list, opens everything "
                + "else you can do with it: copy it into a problem of your own, see its twins and mirrors, edit or delete yours.",
                () -> infoText, null));
        List<String> with = new ArrayList<>();
        if (tool("rest")) with.add("a rest timer shown on the wall");
        if (tool("beta")) with.add("the beta (which hand goes where, climbed by your coach if you chose one)");
        if (tool("video")) with.add("videos");
        if (tool("queue")) with.add("the queue");
        if (tool("lists")) with.add("your lists");
        if (tool("ai")) with.add("\"Like\" for a new problem much like it");
        if (!with.isEmpty()) {
            s.add(new Tour.Step("For the open problem: " + android.text.TextUtils.join(", ", with) + ".", () -> columns == 1 ? colL : toolRow, null));
        }
        s.add(new Tour.Step("\u22EE has the rest: connecting the boards, your logbook, the backup, sharing climbs with someone "
                + "nearby, Set up, the long Walkthrough, and Help, which has the whole app in writing.", () -> menuPill, null));
        s.add(new Tour.Step("\u2302 Home goes back to the start screen, to choose another wall, and for Set up, the music and its albums, your climbing "
                + "coach and this tour. That's it. Have a good session!",
                () -> pillHome, null));
        tour = new Tour(this, s, () -> {
            touring = false;
            tour = null;
            // Back to how it was.
            if (!editing && picking == 0 && was != current) {
                current = was;
                showingProblem = wasPage && was != null;
                listOnly = wasListOnly;
                arrangeBody();
                showProblem(was);
                list.clearChoices();
                int at = was == null ? -1 : shown.indexOf(was);
                if (at >= 0) list.setItemChecked(at, true);
                list.requestLayout();
            }
            queueMaybe();
            main.postDelayed(wallPoll, 2000);
        });
        addContentView(tour, new ViewGroup.LayoutParams(-1, -1));
        tour.start();
    }

    // ------------------------------------------------------ sharing with someone nearby
    // Our own problems go to the phone next to us: over the Wi-Fi both are on (the phones find
    // each other by themselves), or as a file through Quick Share, Bluetooth or anything else
    // the phone can send a file with. Over the Wi-Fi our videos of them can go along.

    private interface PackUse {
        void use(Nearby.Pack pack, Map<String, File> videos);
    }

    private void showShare() {
        new Dlg(this)
                .setTitle("Share climbs with someone nearby")
                .setItems(new String[]{"Send over Wi-Fi (both on the same Wi-Fi)", "Get over Wi-Fi (both on the same Wi-Fi)",
                        "Send as a file: Quick Share, Bluetooth\u2026", "Open a file someone sent me"}, (d, w) -> {
                    switch (w) {
                        case 0: askWhatToShare(true); break;
                        case 1: getNearby(); break;
                        case 2: askWhatToShare(false); break;
                        default: pickImport(); break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private String boardSaid(String key) {
        return Board.MIXED.equals(key) ? "the mixed wall" : Board.setupName(key);
    }

    private static String megabytes(long bytes) {
        return Math.max(1, (bytes + 500_000) / 1_000_000) + " MB";
    }

    private void askWhatToShare(final boolean wifi) {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        final List<String> labels = new ArrayList<>();
        final List<Integer> kinds = new ArrayList<>();
        if (current != null && current.mine && !current.deleted && !editing) {
            labels.add("This climb: " + current.name);
            kinds.add(0);
        }
        int n = myProblems().size();
        if (n > 0) {
            labels.add("My climbs on " + boardSaid(setup) + " (" + n + ")");
            kinds.add(1);
        }
        labels.add("My climbs on every board");
        kinds.add(2);
        new Dlg(this)
                .setTitle("What to send")
                .setItems(labels.toArray(new String[0]), (d, w) -> buildPack(kinds.get(w), (pack, videos) -> {
                    if (!wifi) {
                        // A file holds the climbs and the links; videos are too big for it.
                        pack.videos.clear();
                        sendFile(pack);
                    } else if (pack.videoCount() == 0) {
                        sendNearby(pack, videos);
                    } else {
                        new Dlg(this)
                                .setTitle("Send the videos too?")
                                .setMessage("There " + (pack.videoCount() == 1 ? "is 1 video" : "are " + pack.videoCount() + " videos")
                                        + " of these climbs on this device (" + megabytes(pack.videoBytes())
                                        + "). The other person can choose to take them along.")
                                .setPositiveButton("With the videos", (d2, w2) -> sendNearby(pack, videos))
                                .setNegativeButton("Climbs only", (d2, w2) -> {
                                    pack.videos.clear();
                                    sendNearby(pack, null);
                                })
                                .show();
                    }
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Gathers what to share: 0 = the problem on screen, 1 = this board's, 2 = every board's. */
    private void buildPack(final int kind, final PackUse then) {
        final Nearby.Pack pack = new Nearby.Pack();
        pack.from = prefs.getString("userName", "").trim();
        pack.wall = Board.layout();
        final String boardKey = setup;
        final Problem one = current;
        final List<Problem> here = myProblems();
        final Map<String, File> videos = new HashMap<>();
        worker.execute(() -> {
            String err = null;
            try {
                if (kind == 0) {
                    if (one != null) pack.boards.put(boardKey, Collections.singletonList(one));
                } else if (kind == 1) {
                    pack.boards.put(boardKey, here);
                } else {
                    List<String> keys = new ArrayList<>(java.util.Arrays.asList(Board.SETUPS));
                    keys.add(Board.MIXED);
                    for (String k : keys) {
                        List<Problem> l = new ArrayList<>();
                        if (k.equals(boardKey)) l.addAll(here);
                        else for (Problem p : ProblemStore.loadMine(this, k)) if (!p.deleted) l.add(p);
                        if (!l.isEmpty()) pack.boards.put(k, l);
                    }
                }
                for (Map.Entry<String, List<Problem>> e : pack.boards.entrySet()) {
                    // The links to videos of them go along,
                    List<String> ll = new ArrayList<>();
                    java.util.Set<String> prefixes = new java.util.HashSet<>();
                    for (Problem p : e.getValue()) {
                        for (String u : linksOf(e.getKey(), p.key())) ll.add(Long.toHexString(p.key()) + "\t" + u);
                        prefixes.add(Long.toHexString(p.key()));
                    }
                    if (!ll.isEmpty()) pack.links.put(e.getKey(), ll);
                    // and the videos of them that are on this device are on offer.
                    File[] files = videoDir(e.getKey()).listFiles();
                    List<String> vl = new ArrayList<>();
                    if (files != null) {
                        for (File f : files) {
                            String name = f.getName();
                            int cut = name.indexOf('_', 1);
                            if (cut < 0 || !prefixes.contains(name.substring(0, cut)) || !Nearby.goodVideoName(name)) continue;
                            if (f.length() <= 0 || f.length() > Nearby.MOST_VIDEO) continue;
                            vl.add(name + "\t" + f.length());
                            videos.put(e.getKey() + "/" + name, f);
                        }
                    }
                    if (!vl.isEmpty()) pack.videos.put(e.getKey(), vl);
                }
            } catch (Exception e) {
                err = "Couldn't read your climbs: " + e.getMessage();
            }
            final String bad = err;
            main.post(() -> {
                if (destroyed) return;
                if (bad != null) toast(bad);
                else if (pack.count() == 0) toast("You have no climbs of your own to share yet");
                else then.use(pack, videos);
            });
        });
    }

    private static String climbs(int n) {
        return n + (n == 1 ? " climb" : " climbs");
    }

    /** Over the Wi-Fi: this phone shows up on the other one's "Get over Wi-Fi" until Stop. */
    private void sendNearby(final Nearby.Pack pack, Map<String, File> videos) {
        final Nearby.Server server;
        try {
            server = new Nearby.Server(Nearby.pack(pack), videos);
        } catch (IOException e) {
            toast("Couldn't start sending: " + e.getMessage());
            return;
        }
        final android.net.nsd.NsdManager nsd = (android.net.nsd.NsdManager) getSystemService(NSD_SERVICE);
        String who = pack.from.isEmpty() ? android.os.Build.MODEL : pack.from;
        if (who.length() > 30) who = who.substring(0, 30);
        final android.net.nsd.NsdServiceInfo info = new android.net.nsd.NsdServiceInfo();
        info.setServiceName("Board Lights: " + who);
        info.setServiceType(Nearby.SERVICE);
        info.setPort(server.port());
        final int[] taken = {0, 0};
        final int nv = pack.videoCount();
        final String[] shown = {info.getServiceName()};
        final boolean[] failed = {false};
        final AlertDialog dialog = new Dlg(this)
                .setTitle("Sending " + climbs(pack.count()) + (nv == 0 ? "" : " and " + nv + (nv == 1 ? " video" : " videos")))
                .setMessage("")
                .setPositiveButton("Stop", null)
                .create();
        final Runnable say = () -> dialog.setMessage(failed[0]
                ? "This phone couldn't announce itself on the Wi-Fi. Is Wi-Fi on? Send as a file instead (Quick Share, Bluetooth)."
                : "On the other phone: Board Lights, \u22EE menu, Share climbs with someone nearby, Get over Wi-Fi.\n\n"
                        + "Both phones must be on the same Wi-Fi.\n\nThis phone shows there as \"" + shown[0] + "\".\n\n"
                        + (taken[0] == 0 ? "Nobody has taken them yet." : "Taken " + taken[0] + (taken[0] == 1 ? " time." : " times."))
                        + (nv == 0 ? "" : "\nVideos handed over: " + taken[1] + ". Videos take a while: leave this open until the other phone has them."));
        final android.net.nsd.NsdManager.RegistrationListener reg = new android.net.nsd.NsdManager.RegistrationListener() {
            public void onServiceRegistered(android.net.nsd.NsdServiceInfo i) {
                final String name = i.getServiceName();
                main.post(() -> {
                    shown[0] = name;
                    say.run();
                });
            }

            public void onRegistrationFailed(android.net.nsd.NsdServiceInfo i, int code) {
                main.post(() -> {
                    failed[0] = true;
                    say.run();
                });
            }

            public void onServiceUnregistered(android.net.nsd.NsdServiceInfo i) {
            }

            public void onUnregistrationFailed(android.net.nsd.NsdServiceInfo i, int code) {
            }
        };
        server.onTaken = () -> main.post(() -> {
            taken[0]++;
            say.run();
        });
        server.onVideo = () -> main.post(() -> {
            taken[1]++;
            say.run();
        });
        boolean on = true;
        try {
            nsd.registerService(info, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, reg);
        } catch (RuntimeException e) {
            on = false;
            failed[0] = true;
        }
        final boolean registered = on;
        dialog.setOnDismissListener(d -> {
            server.close();
            if (!registered) return;
            try {
                nsd.unregisterService(reg);
            } catch (RuntimeException e) {
                // it never got registered
            }
        });
        say.run();
        dialog.show();
    }

    /** Over the Wi-Fi: lists the phones that are sending; a tap fetches what one has. */
    private void getNearby() {
        final android.net.nsd.NsdManager nsd = (android.net.nsd.NsdManager) getSystemService(NSD_SERVICE);
        final List<String> names = new ArrayList<>();
        final List<android.net.nsd.NsdServiceInfo> found = new ArrayList<>();
        final ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, names);
        final ListView lv = new ListView(this);
        lv.setAdapter(adapter);
        final TextView status = new TextView(this);
        status.setPadding(dp(24), dp(8), dp(24), dp(8));
        final String looking = "Looking for phones that are sending\u2026\n\nOn the other phone: Board Lights, \u22EE menu, "
                + "Share climbs with someone nearby, Send over Wi-Fi. Both phones must be on the same Wi-Fi.";
        status.setText(looking);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.addView(status);
        p.addView(lv);
        final AlertDialog dialog = new Dlg(this)
                .setTitle("Get climbs over Wi-Fi")
                .setView(p)
                .setNegativeButton("Close", null)
                .create();
        // Everything below runs on the main thread: the listeners post to it.
        final java.util.ArrayDeque<android.net.nsd.NsdServiceInfo> queue = new java.util.ArrayDeque<>();
        final boolean[] resolving = {false}, open = {true};
        final Runnable[] next = new Runnable[1];
        next[0] = () -> {
            // One at a time: older Androids refuse a second question while one is open.
            if (!open[0] || resolving[0] || queue.isEmpty()) return;
            resolving[0] = true;
            try {
                nsd.resolveService(queue.poll(), new android.net.nsd.NsdManager.ResolveListener() {
                    public void onResolveFailed(android.net.nsd.NsdServiceInfo i, int code) {
                        main.post(() -> {
                            resolving[0] = false;
                            next[0].run();
                        });
                    }

                    public void onServiceResolved(final android.net.nsd.NsdServiceInfo i) {
                        main.post(() -> {
                            resolving[0] = false;
                            if (open[0] && i.getHost() != null) {
                                for (int k = found.size() - 1; k >= 0; k--) {
                                    if (found.get(k).getServiceName().equals(i.getServiceName())) {
                                        found.remove(k);
                                        names.remove(k);
                                    }
                                }
                                found.add(i);
                                names.add(i.getServiceName().replaceFirst("^Board Lights: ", ""));
                                adapter.notifyDataSetChanged();
                                status.setText("Tap who to get climbs from:");
                            }
                            next[0].run();
                        });
                    }
                });
            } catch (RuntimeException e) {
                resolving[0] = false;
            }
        };
        final android.net.nsd.NsdManager.DiscoveryListener disc = new android.net.nsd.NsdManager.DiscoveryListener() {
            public void onServiceFound(final android.net.nsd.NsdServiceInfo i) {
                main.post(() -> {
                    queue.add(i);
                    next[0].run();
                });
            }

            public void onServiceLost(final android.net.nsd.NsdServiceInfo i) {
                main.post(() -> {
                    for (int k = found.size() - 1; k >= 0; k--) {
                        if (found.get(k).getServiceName().equals(i.getServiceName())) {
                            found.remove(k);
                            names.remove(k);
                        }
                    }
                    adapter.notifyDataSetChanged();
                    if (names.isEmpty()) status.setText(looking);
                });
            }

            public void onDiscoveryStarted(String type) {
            }

            public void onDiscoveryStopped(String type) {
            }

            public void onStartDiscoveryFailed(String type, int code) {
                main.post(() -> status.setText("This phone can't look on the Wi-Fi now. Is Wi-Fi on? "
                        + "The other person can send a file instead (Quick Share, Bluetooth)."));
            }

            public void onStopDiscoveryFailed(String type, int code) {
            }
        };
        boolean on = true;
        try {
            nsd.discoverServices(Nearby.SERVICE, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, disc);
        } catch (RuntimeException e) {
            on = false;
            status.setText("This phone can't look on the Wi-Fi now.");
        }
        final boolean started = on;
        dialog.setOnDismissListener(d -> {
            open[0] = false;
            if (!started) return;
            try {
                nsd.stopServiceDiscovery(disc);
            } catch (RuntimeException e) {
                // it never started
            }
        });
        lv.setOnItemClickListener((a, v, at, id) -> {
            if (at < 0 || at >= found.size()) return;
            final java.net.InetAddress host = found.get(at).getHost();
            final int port = found.get(at).getPort();
            dialog.dismiss();
            toast("Getting the climbs\u2026");
            worker.execute(() -> {
                String text = null, bad = null;
                try {
                    text = Nearby.fetch(host, port);
                } catch (Exception e) {
                    bad = "Couldn't get them: " + e.getMessage();
                }
                final String t = text, b = bad;
                main.post(() -> {
                    if (destroyed) return;
                    if (b != null) toast(b);
                    else offerPack(t, host, port);
                });
            });
        });
        dialog.show();
    }

    /** As a file, through whatever the phone sends files with: Quick Share, Bluetooth, mail. */
    private void sendFile(final Nearby.Pack pack) {
        final String text = Nearby.pack(pack);
        final String who = userId();
        worker.execute(() -> {
            File f = null;
            String bad = null;
            try {
                File dir = ShareProvider.dir(this);
                dir.mkdirs();
                File[] old = dir.listFiles();
                if (old != null) for (File o : old) o.delete();
                f = new File(dir, "BoardLights_climbs" + (who.isEmpty() ? "" : "_" + who) + ".txt");
                try (OutputStream out = new java.io.FileOutputStream(f)) {
                    out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            } catch (Exception e) {
                bad = "Couldn't write the file: " + e.getMessage();
            }
            final File file = f;
            final String b = bad;
            main.post(() -> {
                if (destroyed) return;
                if (b != null) {
                    toast(b);
                    return;
                }
                Uri u = ShareProvider.uriFor(this, file);
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType("text/plain");
                i.putExtra(Intent.EXTRA_STREAM, u);
                i.putExtra(Intent.EXTRA_SUBJECT, "Board Lights climbs");
                i.setClipData(android.content.ClipData.newRawUri("Board Lights climbs", u));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try {
                    startActivity(Intent.createChooser(i, "Send " + climbs(pack.count()) + " with"));
                    toast("The other person opens the file with \u22EE, Share climbs, Open a file someone sent me");
                } catch (Exception e) {
                    toast("This device has nothing to send a file with");
                }
            });
        });
    }

    /**
     * A share came in (over the Wi-Fi or in a file): says what is in it and asks before taking it.
     *
     * @param host the phone it came from over the Wi-Fi, to fetch its videos from; null for a file
     */
    private void offerPack(String text, final java.net.InetAddress host, final int port) {
        final Nearby.Pack pack = Nearby.unpack(text);
        if (pack == null || pack.count() == 0) {
            toast("No climbs in that");
            return;
        }
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        final String boardKey = setup;
        final java.util.Set<String> haveHere = new java.util.HashSet<>();
        for (Problem p : mine) if (!p.deleted) haveHere.add(p.id);
        final boolean sameWall = pack.wall.isEmpty() || pack.wall.equals(Board.layout());
        worker.execute(() -> {
            final StringBuilder said = new StringBuilder();
            int fresh = 0;
            final Map<String, List<Problem>> take = new LinkedHashMap<>();
            for (Map.Entry<String, List<Problem>> e : pack.boards.entrySet()) {
                String k = e.getKey();
                boolean known = Board.MIXED.equals(k) || Board.isSetup(k);
                if (!known) continue;
                said.append(said.length() == 0 ? "" : "\n").append(Board.MIXED.equals(k) ? "Mixed wall" : Board.setupName(k))
                        .append(": ").append(e.getValue().size());
                if (Board.MIXED.equals(k) && !sameWall) {
                    said.append(" (left out: their wall is built differently)");
                    continue;
                }
                java.util.Set<String> have = haveHere;
                if (!k.equals(boardKey)) {
                    have = new java.util.HashSet<>();
                    try {
                        for (Problem p : ProblemStore.loadMine(this, k)) if (!p.deleted) have.add(p.id);
                    } catch (Exception x) {
                        said.append(" (left out: your own climbs on that board can't be read)");
                        continue;
                    }
                }
                List<Problem> l = new ArrayList<>();
                for (Problem p : e.getValue()) {
                    boolean fits = true;
                    for (List<String> hl : java.util.Arrays.asList(p.start, p.moves, p.end, p.feet)) {
                        for (String h : hl) fits &= h.contains(":") == Board.MIXED.equals(k);
                    }
                    if (fits && (p.id.isEmpty() || !have.contains(p.id))) l.add(p);
                }
                said.append(l.isEmpty() ? " (you have them all)" : " (" + l.size() + " new)");
                if (!l.isEmpty()) take.put(k, l);
                fresh += l.size();
            }
            // Their videos of them, less the ones that are here already.
            final Map<String, List<String>> videos = new LinkedHashMap<>();
            int vn = 0;
            long vb = 0;
            if (host != null) {
                for (Map.Entry<String, List<String>> e : pack.videos.entrySet()) {
                    String k = e.getKey();
                    if (!(Board.MIXED.equals(k) ? sameWall : Board.isSetup(k))) continue;
                    List<String> l = new ArrayList<>();
                    for (String v : e.getValue()) {
                        String[] f = v.split("\t");
                        if (new File(videoDir(k), f[0]).exists()) continue;
                        l.add(v);
                        vn++;
                        vb += Long.parseLong(f[1]);
                    }
                    if (!l.isEmpty()) videos.put(k, l);
                }
            }
            final int n = fresh, nv = vn;
            final long bytes = vb;
            main.post(() -> {
                if (destroyed) return;
                final CheckBox withVideos = new CheckBox(this);
                withVideos.setText("Also get " + (nv == 1 ? "the video" : "the " + nv + " videos") + " of them (" + megabytes(bytes) + ")");
                withVideos.setChecked(true);
                LinearLayout box = new LinearLayout(this);
                box.setPadding(dp(18), 0, dp(18), 0);
                box.addView(withVideos);
                AlertDialog.Builder b = new Dlg(this)
                        .setTitle("Climbs from " + (pack.from.isEmpty() ? "another phone" : pack.from))
                        .setMessage(said + (n == 0 ? "\n\nNo new climbs to take." : "\n\nThey are added to your own climbs."))
                        .setNegativeButton(n == 0 && nv == 0 ? "Close" : "Cancel", null);
                if (nv > 0) b.setView(box);
                if (n > 0 || nv > 0) {
                    b.setPositiveButton(n > 0 ? "Take " + climbs(n) : "Get the videos", (d, w) ->
                            takePack(pack, take, nv > 0 && withVideos.isChecked() ? videos : null, host, port));
                }
                b.show();
            });
        });
    }

    private void takePack(final Nearby.Pack pack, final Map<String, List<Problem>> take, final Map<String, List<String>> videos,
            final java.net.InetAddress host, final int port) {
        if (!canChange()) return;
        final String boardKey = setup;
        final List<Problem> here = take.get(boardKey);
        worker.execute(() -> {
            int added = 0;
            final List<String> touched = new ArrayList<>();
            String bad = null;
            long now = System.currentTimeMillis();
            for (Map.Entry<String, List<Problem>> e : take.entrySet()) {
                String k = e.getKey();
                if (k.equals(boardKey)) continue;        // the board on screen: on the main thread, below
                try {
                    // Read, add and write holding the lock: the backup writes these files too.
                    synchronized (ProblemStore.class) {
                        List<Problem> lm = ProblemStore.loadMine(this, k);
                        Map<String, Integer> at = new HashMap<>();
                        for (int i = 0; i < lm.size(); i++) at.put(lm.get(i).id, i);
                        int n = 0;
                        for (Problem p : e.getValue()) {
                            if (p.id.isEmpty() || !ProblemStore.goodId(p.id)) p.id = UUID.randomUUID().toString();
                            Integer i = at.get(p.id);
                            Problem have = i == null ? null : lm.get(i);
                            if (have != null && !have.deleted) continue;
                            p.modified = have != null ? Math.max(have.modified + 1, now) : p.modified > 0 ? Math.min(p.modified, now) : now;
                            if (have != null) {
                                lm.set(i, p);
                            } else {
                                at.put(p.id, lm.size());
                                lm.add(p);
                            }
                            n++;
                        }
                        if (n > 0) ProblemStore.saveMine(this, k, lm);
                        added += n;
                        if (n > 0) touched.add(k);
                    }
                } catch (Exception x) {
                    bad = boardSaid(k);
                }
            }
            // The links to videos of them.
            for (Map.Entry<String, List<String>> e : pack.links.entrySet()) {
                if (!Board.MIXED.equals(e.getKey()) && !Board.isSetup(e.getKey())) continue;
                for (String line : e.getValue()) {
                    String[] f = line.split("\t", 2);
                    if (f.length == 2) addLink(e.getKey(), f[0], f[1]);
                }
            }
            final int others = added;
            final String failed = bad;
            main.post(() -> {
                if (destroyed) return;
                int n = others;
                for (String k : touched) markChanged(k);
                if (here != null && boardKey.equals(setup) && canChange()) {
                    importQuiet = true;
                    try {
                        addImported(here);
                    } finally {
                        importQuiet = false;
                    }
                    n += importAdded;
                }
                if (!touched.isEmpty()) syncSoon(4000);
                toast((n > 0 ? "Added " + climbs(n) + " to your own" : "No new climbs")
                        + (failed == null ? "" : ". Couldn't write those for " + failed)
                        + (videos == null ? "" : ". Getting the videos\u2026"));
            });
            if (videos == null || host == null) return;
            // The videos, one by one: they can take minutes.
            uploads.execute(() -> {
                int got = 0, missed = 0;
                for (Map.Entry<String, List<String>> e : videos.entrySet()) {
                    File dir = videoDir(e.getKey());
                    dir.mkdirs();
                    for (String v : e.getValue()) {
                        String[] f = v.split("\t");
                        try {
                            Nearby.fetchFile(host, port, e.getKey() + "/" + f[0], new File(dir, f[0]), Long.parseLong(f[1]));
                            got++;
                        } catch (Exception x) {
                            missed++;
                            android.util.Log.w("BoardLights", "video not fetched: " + x.getMessage());
                        }
                    }
                }
                final int g = got, m = missed;
                main.post(() -> {
                    if (!destroyed) toast("Got " + g + (g == 1 ? " video" : " videos") + (m == 0 ? "" : "; " + m
                            + " didn't come (was sending stopped on the other phone?)") + ". They are under \u25B6 Video on each climb.");
                });
            });
        });
    }

    // ------------------------------------------------------------------ links to videos
    // A link to a video of someone on the problem (Instagram, YouTube, anywhere on the web),
    // kept on this device with the problem: it survives app updates and goes along when the
    // problem is shared.

    private SharedPreferences linkPrefs() {
        return getSharedPreferences("links", MODE_PRIVATE);
    }

    private List<String> linksOf(String boardKey, long key) {
        List<String> out = new ArrayList<>();
        for (String u : linkPrefs().getString(boardKey + ":" + Long.toHexString(key), "").split("\n")) {
            if (Nearby.goodLink(u)) out.add(u.trim());
        }
        return out;
    }

    /** False if it isn't a link, is there already, or the problem has 20. */
    private synchronized boolean addLink(String boardKey, String hexKey, String url) {
        if (!Nearby.goodLink(url) || !hexKey.matches("-?[0-9a-f]{1,16}")) return false;
        url = url.trim();
        String k = boardKey + ":" + hexKey, have = linkPrefs().getString(k, "");
        List<String> l = new ArrayList<>();
        for (String u : have.split("\n")) if (!u.trim().isEmpty()) l.add(u.trim());
        if (l.contains(url) || l.size() >= 20) return false;
        l.add(url);
        linkPrefs().edit().putString(k, android.text.TextUtils.join("\n", l)).apply();
        return true;
    }

    private synchronized void removeLink(String boardKey, long key, String url) {
        String k = boardKey + ":" + Long.toHexString(key);
        List<String> l = linksOf(boardKey, key);
        l.remove(url);
        if (l.isEmpty()) linkPrefs().edit().remove(k).apply();
        else linkPrefs().edit().putString(k, android.text.TextUtils.join("\n", l)).apply();
    }

    /** "instagram.com/reel/Cabc123": a link short enough for a list. */
    private static String linkSaid(String url) {
        String s = url.replaceFirst("^https?://", "").replaceFirst("^(www|m)\\.", "");
        int q = s.indexOf('?');
        if (q > 0 && !s.startsWith("youtube.com/watch")) s = s.substring(0, q);
        if (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s.length() > 42 ? s.substring(0, 41) + "\u2026" : s;
    }

    private void askLink(final Problem p, final String boardKey) {
        final EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setHint("https://\u2026");
        // A link that was just copied is what's wanted, most of the time.
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd != null && cd.getItemCount() > 0) {
                CharSequence t = cd.getItemAt(0).coerceToText(this);
                if (t != null && Nearby.goodLink(t.toString())) e.setText(t.toString().trim());
            }
        } catch (RuntimeException x) {
            // no clipboard to read: it is typed or pasted then
        }
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), 0, dp(20), 0);
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new Dlg(this)
                .setTitle("Link to a video of \"" + p.name + "\"")
                .setMessage("In Instagram or YouTube: Share, Copy link. Then paste it here.")
                .setView(box)
                .setPositiveButton("Keep", (d, w) -> {
                    String url = e.getText().toString().trim();
                    if (!Nearby.goodLink(url)) toast("That isn't a link (it starts with https://)");
                    else if (!addLink(boardKey, Long.toHexString(p.key()), url)) toast("That link is already there");
                    else toast("Link kept");
                    if (boardKey.equals(setup)) showVideos(p);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void linkMenu(final Problem p, final String boardKey, final String url) {
        new Dlg(this)
                .setTitle(linkSaid(url))
                .setItems(new String[]{"Open", "Remove this link"}, (d, w) -> {
                    if (w == 0) {
                        Welcome.openAny(this, url);
                    } else {
                        removeLink(boardKey, p.key(), url);
                        toast("Link removed");
                        if (boardKey.equals(setup)) showVideos(p);
                    }
                })
                .show();
    }

    /** Looks for videos of the problem where climbers post them. */
    private void findBeta(Problem p, String boardKey, boolean youtube) {
        String board = Board.MIXED.equals(boardKey) ? "" : Board.setupName(boardKey).replace("MoonBoard", "").trim() + " ";
        try {
            String q = java.net.URLEncoder.encode("moonboard " + board + p.name + (youtube ? " " + p.grade : ""), "UTF-8");
            Welcome.openAny(this, youtube ? "https://www.youtube.com/results?search_query=" + q
                    : "https://www.instagram.com/explore/search/keyword/?q=" + q);
        } catch (java.io.UnsupportedEncodingException e) {
            toast("Couldn't make the search");
        }
    }

    // ---------------------------------------------------------- import / export

    private void pickImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (android.content.ActivityNotFoundException e) {
            toast("This device has no file picker");
        }
    }

    private List<Problem> myProblems() {
        List<Problem> out = new ArrayList<>();
        for (Problem p : mine) if (!p.deleted) out.add(p);
        return out;
    }

    private void pickExport() {
        if (myProblems().isEmpty()) {
            toast("You have no problems of your own on this board yet");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/tab-separated-values");
        i.putExtra(Intent.EXTRA_TITLE, "my_problems_" + setup + ".tsv");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (android.content.ActivityNotFoundException e) {
            toast("This device has no file picker");
        }
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_BT_ON) {
            if (result == RESULT_OK) autoConnect();
            showLinkStatus();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (req == REQ_VIDEO || req == REQ_VIDEO_PICK) {
            keepVideo(uri);
        } else if (req == REQ_SOUND) {
            keepBeginSound(uri);
        } else if (req == REQ_IMPORT) {
            if (canChange()) importFrom(uri);
        } else if (req == REQ_EXPORT) {
            if (loading) {
                // The app was restarted while the file picker was open: the list isn't here yet.
                toast("Still loading. Use \"Save my problems to a file\" again.");
                return;
            }
            final List<Problem> my = myProblems();
            worker.execute(() -> {
                String say = "Saved " + my.size() + " problems";
                // "wt": cut the file to length when saving over a longer one.
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    ProblemStore.write(out, my);
                } catch (Exception e) {
                    say = "Saving failed: " + e.getMessage();
                }
                final String t = say;
                main.post(() -> toast(t));
            });
        }
    }

    private static final int IMPORT_MOST = 5000;

    private void importFrom(final Uri uri) {
        final int gen = loadGeneration;
        worker.execute(() -> {
            List<Problem> got = null;
            String error = null;
            try (InputStream raw = getContentResolver().openInputStream(uri)) {
                // At most 8 MB: a wrong file (a video, say) mustn't fill the memory.
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[65536];
                int n;
                while ((n = raw.read(chunk)) > 0) {
                    buf.write(chunk, 0, n);
                    if (buf.size() > 8_000_000) throw new IOException("that file is too big to be a problem list");
                }
                final String text = new String(buf.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
                if (Nearby.isPack(text)) {
                    // A file someone shared: climbs for any of the boards, each to its own.
                    main.post(() -> {
                        if (!destroyed) offerPack(text, null, 0);
                    });
                    return;
                }
                got = ProblemStore.read(new java.io.ByteArrayInputStream(buf.toByteArray()), true);
                if (got.size() > IMPORT_MOST) throw new IOException("that file has " + got.size()
                        + " problems; at most " + IMPORT_MOST + " can be your own");
            } catch (Exception | OutOfMemoryError e) {
                error = "Import failed: " + e.getMessage();
            }
            final List<Problem> list = got;
            final String err = error;
            main.post(() -> {
                if (destroyed) return;
                if (err != null) toast(err);
                else if (gen != loadGeneration) toast("The board changed meanwhile. Import the file again.");
                else if (canChange()) addImported(list);
            });
        });
    }

    private boolean importQuiet;        // a share is coming in: it says what happened itself
    private int importAdded;

    private void importSay(String text) {
        if (!importQuiet) toast(text);
    }

    private void addImported(List<Problem> got) {
        importAdded = 0;
        int added = 0, wrongBoard = 0;
        long now = System.currentTimeMillis();
        List<Problem> before = new ArrayList<>(mine);
        Map<String, Integer> at = new HashMap<>();
        for (int i = 0; i < mine.size(); i++) at.put(mine.get(i).id, i);
        List<Problem> fresh = new ArrayList<>();
        for (Problem p : got) {
            if (p.deleted) continue;
            // Mixed-wall holds say which board they're on ("2024:E5"); single-board holds don't.
            boolean fits = true;
            for (List<String> l : java.util.Arrays.asList(p.start, p.moves, p.end, p.feet)) {
                for (String h : l) fits &= h.contains(":") == isMixed();
            }
            if (!fits) {
                wrongBoard++;
                continue;
            }
            if (p.id.isEmpty() || !ProblemStore.goodId(p.id)) p.id = UUID.randomUUID().toString();
            Integer i = at.get(p.id);
            Problem have = i == null || i < 0 ? null : mine.get(i);
            // One already here is left alone; one that was deleted here comes back.
            if (i != null && (have == null || !have.deleted)) continue;
            p.modified = have != null ? stamp(have.modified) : p.modified > 0 ? Math.min(p.modified, now) : now;
            if (have != null) mine.set(i, p);
            else fresh.add(p);
            at.put(p.id, have != null ? i : -1);
            added++;
        }
        mine.addAll(0, fresh);
        importAdded = added;
        String where = isMixed() ? "the mixed wall" : Board.setupName(setup);
        if (added == 0) {
            importSay(wrongBoard > 0 ? "Those problems are for " + (isMixed() ? "a single board" : "the mixed wall")
                    + ". Pick that board first."
                    : got.isEmpty() ? "No problems found in that file" : "Those problems are already here");
            return;
        }
        if (!persistMine()) {
            mine.clear();
            mine.addAll(before);
            return;
        }
        refilterNow();
        importSay("Imported " + added + " problems into " + where
                + (wrongBoard > 0 ? " (" + wrongBoard + " for another kind of board were skipped)" : ""));
    }

    // --------------------------------------------------------------------- backup
    // Our own problems, sends and favourites go to the backup computer at home whenever it
    // can be reached, and what other devices put there comes back.

    private String syncBase;        // the backup computer's address, once found
    private long lastLocate;        // when we last looked for it after losing it
    private boolean syncBusy;
    private final Runnable syncRun = () -> syncNow(false);

    private void syncSoon(long ms) {
        main.removeCallbacks(syncRun);
        main.postDelayed(syncRun, ms);
    }

    /** The name to file sends under: letters, digits, - and _ only. */
    private String userId() {
        String raw = prefs.getString("userName", "").trim();
        String n = raw.replaceAll("[^A-Za-z0-9_-]+", "_");
        if (n.length() > 18) n = n.substring(0, 18);
        // Letters that had to be replaced: tell such names apart by a few digits made from them.
        if (!n.equals(raw)) n += "-" + Integer.toHexString(raw.hashCode() & 0xffff);
        return n;
    }

    /** Runs on the net thread: the typed address if it answers, or a search of the network. */
    private String locateServer() {
        String typed = Sync.normalize(prefs.getString("syncUrl", ""));
        if (typed != null && Sync.ping(typed)) return typed;
        String last = prefs.getString("syncFound", null);
        if (last != null && Sync.ping(last)) return last;
        String found = Sync.discover(1500);
        if (found != null) prefs.edit().putString("syncFound", found).apply();
        return found;
    }

    private void findBackupServer() {
        net.execute(() -> {
            final String base = locateServer();
            main.post(() -> {
                if (destroyed) return;
                syncBase = base;
                if (base == null) return;
                queueMaybe();
                if (userId().isEmpty()) {
                    if (!prefs.getBoolean("askedName", false)) {
                        prefs.edit().putBoolean("askedName", true).apply();
                        showBackup();
                    }
                } else {
                    syncSoon(500);
                }
            });
        });
    }

    private static List<String> problemLines(List<Problem> l) {
        List<String> out = new ArrayList<>();
        for (Problem p : l) if (!p.id.isEmpty()) out.add(p.toTsv());
        return out;
    }

    private static List<String> sendLines(Map<Long, ProblemStore.Send> m) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<Long, ProblemStore.Send> e : m.entrySet()) out.add(ProblemStore.sendLine(e.getKey(), e.getValue()));
        return out;
    }

    private static List<String> favLines(Map<Long, Long> m) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<Long, Long> e : m.entrySet()) out.add(ProblemStore.favLine(e.getKey(), e.getValue()));
        return out;
    }

    private static List<Problem> problemsFrom(List<String> lines) {
        List<Problem> out = new ArrayList<>();
        if (lines == null) return out;
        for (String line : lines) {
            Problem p = Problem.fromTsv(line);
            if (p == null || p.id.isEmpty()) continue;
            p.mine = true;
            out.add(p);
        }
        return out;
    }

    /**
     * The board on screen, and any other with changes that aren't backed up yet.
     *
     * @param manual the user asked: say what happened, and do every board
     */
    private void syncNow(final boolean manual) {
        final String user = userId();
        if (user.isEmpty() || loading || saveBlocked || syncBusy) {
            if (manual) toast(user.isEmpty() ? "Enter your name first" : "Busy; try again in a moment");
            return;
        }
        if (editing && !manual) {
            syncSoon(20000);        // not under an edit: the list would change while it's open
            return;
        }
        if (syncBase == null && !manual) {
            // Look for the backup computer again, but not more than once a minute.
            long since = SystemClock.uptimeMillis() - lastLocate;
            if (lastLocate > 0 && since < 60000) {
                if (!unsynced.isEmpty() && inSight) syncSoon(61000 - since);
                return;
            }
            lastLocate = SystemClock.uptimeMillis();
        }
        syncBusy = true;
        final String boardKey = setup;
        final Map<String, Integer> sending = new HashMap<>(unsynced);
        final List<String> others = new ArrayList<>();
        if (manual) {
            others.addAll(java.util.Arrays.asList(Board.SETUPS));
            others.add(Board.MIXED);
        } else {
            others.addAll(unsynced.keySet());
        }
        others.remove(boardKey);
        final List<String> done = java.util.Collections.synchronizedList(new ArrayList<String>());
        final Map<String, List<String>> out = new LinkedHashMap<>();
        out.put("mine", problemLines(mine));
        out.put("sends", sendLines(sends));
        out.put("favs", favLines(favs));
        out.put("lists", Lists.lines(myLists));
        net.execute(() -> {
            String say = null;
            Map<String, List<String>> back = null;
            String base = syncBase;
            try {
                if (base == null || manual && !Sync.ping(base)) base = locateServer();
                if (base == null) {
                    say = "Couldn't find the backup computer. It's found by itself on the home Wi-Fi; "
                            + "anywhere else, type its address.";
                } else {
                    back = Sync.exchange(base, boardKey, user, out);
                    done.add(boardKey);
                    // The other boards, straight from and to their files.
                    String bad = null;
                    for (String k : others) {
                        Map<String, List<String>> o = new LinkedHashMap<>();
                        try {
                            o.put("mine", problemLines(ProblemStore.loadMine(this, k)));
                            o.put("sends", sendLines(ProblemStore.loadSends(this, k)));
                            o.put("favs", favLines(ProblemStore.loadFavs(this, k)));
                            o.put("lists", Lists.lines(Lists.load(this, k)));
                        } catch (Exception e) {
                            bad = Board.MIXED.equals(k) ? "the mixed wall" : Board.setupName(k);
                            continue;       // one unreadable file mustn't stop the rest
                        }
                        Map<String, List<String>> b = Sync.exchange(base, k, user, o);
                        Map<Long, ProblemStore.Send> s = new HashMap<>();
                        if (b.get("sends") != null) for (String line : b.get("sends")) ProblemStore.parseSend(line, s);
                        Map<Long, Long> f = new HashMap<>();
                        if (b.get("favs") != null) for (String line : b.get("favs")) ProblemStore.parseFav(line, f);
                        Map<String, Lists.Entry> fl = new HashMap<>();
                        if (b.get("lists") != null) for (String line : b.get("lists")) Lists.parse(line, fl);
                        // The files are read again and the answer merged into them, holding the
                        // lock: something may have been saved while the backup computer answered.
                        synchronized (ProblemStore.class) {
                            List<Problem> lm = ProblemStore.loadMine(this, k);
                            if (ProblemStore.mergeMine(lm, problemsFrom(b.get("mine")))) ProblemStore.saveMine(this, k, lm);
                            Map<Long, ProblemStore.Send> ls = ProblemStore.loadSends(this, k);
                            if (ProblemStore.mergeSends(ls, s)) ProblemStore.saveSends(this, k, ls);
                            Map<Long, Long> lf = ProblemStore.loadFavs(this, k);
                            if (ProblemStore.mergeFavs(lf, f)) ProblemStore.saveFavs(this, k, lf);
                            Map<String, Lists.Entry> ll = Lists.load(this, k);
                            if (Lists.merge(ll, fl)) Lists.save(this, k, ll);
                        }
                        done.add(k);
                    }
                    say = bad == null ? "Backed up" : "Backed up, except " + bad + ": its file here can't be read";
                }
            } catch (Exception e) {
                say = "Backup didn't work: " + e.getMessage();
                back = null;
                base = null;
            }
            final String fSay = say, fBase = base;
            final Map<String, List<String>> fBack = back;
            main.post(() -> {
                syncBusy = false;
                if (destroyed) return;
                syncBase = fBase;
                queueMaybe();
                if (fBack != null && boardKey.equals(setup) && !loading && !saveBlocked) {
                    if (editing) {
                        syncSoon(20000);     // not under an edit; what came back is fetched again then
                    } else {
                        // Merged, so it doesn't matter if something was changed here meanwhile.
                        applyBackup(fBack);
                        prefs.edit().putLong("lastBackup", System.currentTimeMillis()).apply();
                    }
                }
                // What was sent is safe; what changed here meanwhile still has to go.
                boolean more = false;
                for (Map.Entry<String, Integer> e : new HashMap<>(unsynced).entrySet()) {
                    boolean same = e.getValue().equals(sending.get(e.getKey()));
                    if (same && done.contains(e.getKey())) unsynced.remove(e.getKey());
                    more |= !same;
                }
                saveUnsynced();
                if (fBack != null && more) syncSoon(3000);
                else if (!unsynced.isEmpty() && inSight) syncSoon(120000);  // try again in a while
                if (manual && fSay != null) toast(fSay);
            });
        });
    }

    /**
     * Merge in what the backup computer sent back. For each problem, send and favourite the copy
     * changed last wins; anything of ours that it didn't send back stays as it is.
     */
    private void applyBackup(Map<String, List<String>> back) {
        Map<Long, ProblemStore.Send> s = new HashMap<>();
        if (back.get("sends") != null) for (String line : back.get("sends")) ProblemStore.parseSend(line, s);
        Map<Long, Long> f = new HashMap<>();
        if (back.get("favs") != null) for (String line : back.get("favs")) ProblemStore.parseFav(line, f);
        boolean m1 = ProblemStore.mergeMine(mine, problemsFrom(back.get("mine")));
        boolean m2 = ProblemStore.mergeSends(sends, s);
        boolean m3 = ProblemStore.mergeFavs(favs, f);
        Map<String, Lists.Entry> fl = new HashMap<>();
        if (back.get("lists") != null) for (String line : back.get("lists")) Lists.parse(line, fl);
        if (!listsBlocked && Lists.merge(myLists, fl)) {
            try {
                Lists.save(this, setup, myLists);
            } catch (Exception e) {
                android.util.Log.w("BoardLights", "lists not saved", e);
            }
            boolean gone = !fList.isEmpty() && !Lists.exists(myLists, fList);
            if (gone) {
                fList = "";
                stopCircuit();
            }
            if (!m1 && !m2 && !m3 && (gone || !fList.isEmpty())) refilterNow();
        }
        if (!m1 && !m2 && !m3) return;
        if (current != null && current.mine) {
            Problem again = mineById(current.id);
            current = again == null || again.deleted ? null : again;
            betaGone();     // deleted or set again on another device: its beta is no longer this one
        }
        try {
            if (m1) ProblemStore.saveMine(this, setup, mine);
            if (m2) ProblemStore.saveSends(this, setup, sends);
            if (m3) ProblemStore.saveFavs(this, setup, favs);
        } catch (Exception e) {
            toast("Could not save: " + e.getMessage());
        }
        refilterNow();
        showProblem(current);
    }

    /** Sets the name, asking first if it replaces another: the logbook on this device goes with it. */
    private void setUserName(final String typed, final Runnable then) {
        final String old = prefs.getString("userName", "").trim();
        if (old.isEmpty() || old.equals(typed) || typed.isEmpty()) {
            if (!typed.isEmpty()) prefs.edit().putString("userName", typed).apply();
            then.run();
            return;
        }
        new Dlg(this)
                .setTitle("Change the name from " + old + " to " + typed + "?")
                .setMessage("This device keeps one logbook. Its sends and favourites will be backed up under "
                        + typed + " from now on, as well as under " + old + ".")
                .setPositiveButton("Change", (d, w) -> {
                    prefs.edit().putString("userName", typed).apply();
                    then.run();
                })
                .setNegativeButton("Keep " + old, (d, w) -> then.run())
                .show();
    }

    private void showBackup() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(20), dp(8), dp(20), 0);
        TextView about = new TextView(this);
        long last = prefs.getLong("lastBackup", 0);
        about.setText("Your own problems, sends and favourites are copied to the backup computer at home "
                + "whenever it can be reached, and shared with the other devices that use it.\n\n"
                + (syncBase != null ? "Backup computer: found \u2713" : "Backup computer: not found yet")
                + (last > 0 ? "\nLast backup: " + new SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(new Date(last)) : ""));
        p.addView(about);
        p.addView(label("Your name (goes on your problems and your sends)"));
        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        name.setText(prefs.getString("userName", ""));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        p.addView(name);
        p.addView(label("Backup computer's address (leave empty at home: it's found by itself)"));
        final EditText url = new EditText(this);
        url.setSingleLine(true);
        url.setHint("for example 100.64.0.5");
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        url.setText(prefs.getString("syncUrl", ""));
        p.addView(url);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        new Dlg(this)
                .setTitle("Backup")
                .setView(sv)
                .setPositiveButton("Back up now", (d, w) -> {
                    hideKeyboard();
                    prefs.edit().putString("syncUrl", url.getText().toString().trim()).apply();
                    syncBase = null;
                    queueMaybe();
                    setUserName(name.getText().toString().trim(), () -> syncNow(true));
                })
                .setNegativeButton("Close", (d, w) -> {
                    hideKeyboard();
                    prefs.edit().putString("syncUrl", url.getText().toString().trim()).apply();
                    queueMaybe();
                    setUserName(name.getText().toString().trim(), () -> syncSoon(500));
                })
                .show();
    }

    // --------------------------------------------------------------- new problems
    // The app gets newer problem lists by itself: once a week per board, on Wi-Fi.

    private boolean updating;

    private boolean onUnmeteredNetwork() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            return cm != null && cm.getActiveNetwork() != null && !cm.isActiveNetworkMetered();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private long appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    private void checkForProblems(final boolean manual) {
        if (isMixed()) {
            if (manual) toast("Pick a single board first: the mixed wall only has problems you made");
            return;
        }
        final String s = setup;
        long now = System.currentTimeMillis();
        if (!manual && (now - prefs.getLong("listChecked_" + s, 0) < 7L * 24 * 3600 * 1000 || !onUnmeteredNetwork())) return;
        if (updating) {
            if (manual) toast("Already checking");
            return;
        }
        updating = true;
        if (manual) toast("Checking for new " + Board.setupName(s) + " problems\u2026");
        final int had = builtIn.size();
        lists.execute(() -> {
            String say = null;
            boolean reload = false;
            try {
                Updater.Snapshot snap = Updater.newest(s);
                String have = prefs.getString("listBuilt_" + s, Updater.SHIPPED);
                // A list this version of the app couldn't use isn't fetched over and over.
                final String tried = snap.built + " " + appVersion();
                if (tried.equals(prefs.getString("listBad_" + s, ""))) {
                    say = manual ? "The newest list can't be used by this version of the app" : null;
                } else if (snap.built.compareTo(have) <= 0) {
                    say = manual ? "You already have the newest " + Board.setupName(s) + " problems" : null;
                } else {
                    int n;
                    try {
                        n = Updater.install(this, s, snap, had, text -> {
                            if (manual) main.post(() -> {
                                if (!destroyed && s.equals(setup)) countText.setText(text);
                            });
                        });
                    } catch (Updater.BadList e) {
                        prefs.edit().putString("listBad_" + s, tried)
                                .putLong("listChecked_" + s, System.currentTimeMillis()).apply();
                        throw e;
                    }
                    prefs.edit().putString("listBuilt_" + s, snap.built).apply();
                    say = "New " + Board.setupName(s) + " problems: " + NumberFormat.getInstance().format(n) + " in the list"
                            + (n > had && had > 0 ? " (" + NumberFormat.getInstance().format(n - had) + " more)" : "");
                    reload = true;
                }
                prefs.edit().putLong("listChecked_" + s, System.currentTimeMillis()).apply();
            } catch (Exception | OutOfMemoryError e) {
                say = manual ? "Couldn't get new problems: " + e.getMessage() : null;
            }
            final String fSay = say;
            final boolean fReload = reload;
            main.post(() -> {
                updating = false;
                if (destroyed) return;
                if (fSay != null) toast(fSay);
                // Show them now, unless that would pull the list from under an edit.
                if (fReload && s.equals(setup)) reloadBuiltIn(s);
                else if (manual && s.equals(setup)) showCount();
            });
        });
    }

    // ----------------------------------------------------------------- Bluetooth

    /** Location on Android 10-11; "Nearby devices" on Android 12 and later. */
    private String[] bluetoothPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean hasBluetoothPermissions() {
        for (String p : bluetoothPermissions()) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private BleLink link(char side) {
        return side == 'A' ? linkA : side == 'B' ? linkB : linkG;
    }

    private boolean askedPermission;

    private void startBluetooth() {
        if (!hasBluetoothPermissions()) {
            if (!askedPermission) {
                askedPermission = true;
                requestPermissions(bluetoothPermissions(), REQ_LOCATION);
            }
            showLinkStatus();
            return;
        }
        if (!linkA.isBluetoothOn()) {
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ON);
            } catch (RuntimeException e) {
                // no Bluetooth settings on this device
            }
            showLinkStatus();
            return;
        }
        autoConnect();
    }

    /** Reconnect to the saved controllers; at home, look for any side not known yet. */
    private void autoConnect() {
        if (Board.gym) {
            String addr = prefs.getString("dev_G", null);
            if (addr != null) linkG.connect(addr, prefs.getString("devName_G", "the board"));
            return;
        }
        boolean missing = false;
        for (char side : new char[]{'A', 'B'}) {
            if (side == 'B' && !piInUse()) continue;        // no board on the Pi: nothing to look for
            String addr = prefs.getString("dev_" + side, null);
            if (addr != null) {
                link(side).connect(addr, prefs.getString("devName_" + side, "Moonboard " + side));
            } else {
                missing = true;
            }
        }
        if (missing) findControllers(false);
    }

    /** At home, every 20 s, look again for a side with no controller yet (e.g. a phone was holding it). */
    private final Runnable rescan = new Runnable() {
        public void run() {
            if (!Board.gym && inSight) {
                boolean missingA = prefs.getString("dev_A", null) == null && !connA;
                boolean missingB = piInUse() && prefs.getString("dev_B", null) == null && !connB;
                if ((missingA || missingB) && hasBluetoothPermissions() && linkA.isBluetoothOn()) {
                    findControllers(false);
                }
            }
            main.postDelayed(this, 20000);
        }
    };

    /** Home wall: scan and give each side a controller: by name ("...A" / "...B"), or by asking. */
    private void findControllers(boolean askForUnknown) {
        linkA.scan((devices, names) -> {
            if (destroyed || Board.gym) return;
            List<BluetoothDevice> others = new ArrayList<>();
            List<String> otherNames = new ArrayList<>();
            boolean gotA = connA || prefs.getString("dev_A", null) != null;
            boolean gotB = !piInUse() || connB || prefs.getString("dev_B", null) != null;
            for (int i = 0; i < devices.size(); i++) {
                String n = names.get(i).trim().toUpperCase(Locale.ROOT);
                if (!gotA && n.endsWith(" A")) {
                    assign('A', devices.get(i), names.get(i));
                    gotA = true;
                } else if (!gotB && n.endsWith(" B")) {
                    assign('B', devices.get(i), names.get(i));
                    gotB = true;
                } else if (Board.isDefaultLayout() ? !n.endsWith(" A") && !n.endsWith(" B")
                        : !devices.get(i).getAddress().equals(prefs.getString("dev_A", null))
                                && !devices.get(i).getAddress().equals(prefs.getString("dev_B", null))) {
                    // On another wall two boxes may carry the same name: any box not yet given a side can be asked about.
                    others.add(devices.get(i));
                    otherNames.add(names.get(i));
                }
            }
            if (!gotA && askForUnknown && !others.isEmpty()) {
                askSide('A', others, otherNames, gotB);
            } else if (!gotB && askForUnknown && !others.isEmpty()) {
                askSide('B', others, otherNames, true);
            } else if (askForUnknown && (!gotA || !gotB)) {
                toast("Didn't find Moonboard " + (!gotA ? "A" : "B") + ". Is it powered, and is another phone using it?");
            }
            showLinkStatus();
        });
    }

    private void askSide(char side, List<BluetoothDevice> devs, List<String> names, boolean otherDone) {
        String[] items = new String[devs.size()];
        for (int i = 0; i < items.length; i++) items[i] = names.get(i) + "  (" + devs.get(i).getAddress() + ")";
        new Dlg(this)
                .setTitle(side == 'B' ? "Which is the right board (" + Board.sideTitle('B') + ")?"
                        : piInUse() ? "Which is the left board (" + Board.sideTitle('A') + ")?" : "Which is your board's LED box?")
                .setItems(items, (d, w) -> {
                    assign(side, devs.get(w), names.get(w));
                    if (!otherDone && devs.size() > 1) {
                        List<BluetoothDevice> rest = new ArrayList<>(devs);
                        List<String> restNames = new ArrayList<>(names);
                        rest.remove(w);
                        restNames.remove(w);
                        askSide('B', rest, restNames, true);
                    }
                })
                .setNegativeButton("Skip", null)
                .show();
    }

    private void assign(char side, BluetoothDevice d, String name) {
        if (!d.getAddress().equals(prefs.getString("dev_" + side, null))) link(side).forgetLast();
        prefs.edit().putString("dev_" + side, d.getAddress()).putString("devName_" + side, name).apply();
        link(side).connect(d, name);
    }

    /** Another board: look for LED boxes nearby and let the user pick this board's. */
    private void pickGymBox(final boolean everything) {
        Toast.makeText(this, everything ? "Looking for Bluetooth devices\u2026" : "Looking for MoonBoards nearby\u2026",
                Toast.LENGTH_SHORT).show();
        linkG.scan((devices, names) -> {
            if (destroyed || !Board.gym) return;
            String[] items = new String[devices.size()];
            for (int i = 0; i < items.length; i++) {
                int r = linkG.rssi(devices.get(i).getAddress());
                items[i] = names.get(i) + "\n" + (r > -62 ? "very close" : r > -76 ? "near" : "far") + "  \u00B7  "
                        + devices.get(i).getAddress();
            }
            AlertDialog.Builder b = new Dlg(this)
                    .setTitle(items.length == 0 ? "No MoonBoard found" : "Which LED box is this board's? (nearest first)");
            if (items.length == 0) {
                b.setMessage("Stand near the board's LED box and check that it's switched on. A box that another "
                        + "phone is connected to doesn't show up: ask them to close their app.");
            } else {
                b.setItems(items, (d, w) -> assign('G', devices.get(w), names.get(w).isEmpty() ? "the board" : names.get(w)));
            }
            b.setPositiveButton("Look again", (d, w) -> pickGymBox(everything));
            if (!everything) b.setNeutralButton("Show every Bluetooth device", (d, w) -> pickGymBox(true));
            b.setNegativeButton("Cancel", null);
            b.show();
        }, everything);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req != REQ_LOCATION) return;
        if (hasBluetoothPermissions()) startBluetooth();
        showLinkStatus();
    }

    private void onConnectClick() {
        if (!hasBluetoothPermissions()) {
            askedPermission = false;
            startBluetooth();
            if (!hasBluetoothPermissions() && !shouldShowRequestPermissionRationale(bluetoothPermissions()[0])) {
                // Refused for good: only the settings screen can turn it back on.
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    // no settings screen
                }
            }
            return;
        }
        if (!linkA.isBluetoothOn()) {
            startBluetooth();
            return;
        }
        if (Board.gym) {
            if (prefs.getString("dev_G", null) == null) {
                pickGymBox(false);
                return;
            }
            new Dlg(this)
                    .setTitle(prefs.getString("devName_G", "The board") + ": " + statusG)
                    .setItems(new String[]{"Connect again", "Choose another LED box", "Disconnect"}, (d, w) -> {
                        if (w == 0) {
                            autoConnect();
                        } else if (w == 1) {
                            pickGymBox(false);
                        } else {
                            linkG.disconnect();
                        }
                    })
                    .show();
            return;
        }
        final boolean pi = piInUse();
        new Dlg(this)
                .setTitle(pi ? "A: " + statusA + "\nB: " + statusB : "LED box: " + statusA)
                .setItems(pi ? new String[]{"Connect again", "Find Moonboard A and B afresh", "Disconnect both"}
                        : new String[]{"Connect again", "Find the LED box afresh", "Disconnect"}, (d, w) -> {
                    linkA.disconnect();
                    linkB.disconnect();
                    if (w == 0) {
                        autoConnect();
                    } else if (w == 1) {
                        SharedPreferences.Editor e = prefs.edit().remove("dev_A");
                        if (pi) e.remove("dev_B");
                        e.apply();
                        findControllers(true);
                    }
                })
                .show();
    }

    private void onLinkStatus(char side, String text, boolean isConnected) {
        if (side == 'A') {
            statusA = text;
            connA = isConnected;
        } else if (side == 'B') {
            statusB = text;
            connB = isConnected;
        } else {
            statusG = text;
            connG = isConnected;
        }
        if (!destroyed && root != null) showLinkStatus();
    }

    private android.graphics.drawable.Drawable dot(boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(on ? Color.rgb(0, 160, 70) : Color.rgb(170, 170, 175));
        return g;
    }

    /** The dots, and a line saying what's wrong while a board we need isn't connected. */
    private void showLinkStatus() {
        chips.removeAllViews();
        if (Board.gym) {
            chips.addView(chipG);
        } else {
            chips.addView(chipA);
            if (piInUse()) chips.addView(chipB);
        }
        chipA.setBackground(dot(connA));
        chipB.setBackground(dot(connB));
        chipG.setBackground(dot(connG));
        chipA.setContentDescription("Moonboard A: " + statusA);
        chipB.setContentDescription("Moonboard B: " + statusB);
        chipG.setContentDescription("LED box: " + statusG);
        String say = null;
        if (!hasBluetoothPermissions()) {
            say = android.os.Build.VERSION.SDK_INT >= 31
                    ? "Tap here and allow \"Nearby devices\" so the app can find the board"
                    : "Tap here and allow Location: Android needs it to find Bluetooth boards";
        } else if (!linkA.isBluetoothOn()) {
            say = "Bluetooth is off. Tap here to turn it on.";
        } else if (Board.gym) {
            if (prefs.getString("dev_G", null) == null) say = "Tap here to choose this board's LED box";
            else if (!connG) say = prefs.getString("devName_G", "The board") + ": " + statusG;
        } else {
            boolean needA = isMixed() || Board.side(setup) == 'A', needB = isMixed() || Board.side(setup) == 'B';
            StringBuilder b = new StringBuilder();
            if (needA && !connA) b.append("Moonboard A: ").append(statusA);
            if (needB && !connB) b.append(b.length() == 0 ? "" : phone ? "\n" : "   \u00B7   ").append("Moonboard B: ").append(statusB);
            if (b.length() > 0) say = b.toString();
        }
        banner.setVisibility(say == null || testClean ? View.GONE : View.VISIBLE);
        if (say != null) banner.setText(say);
    }

    private Toast lastToast;

    private void toast(String s) {
        if (destroyed || s == null) return;
        android.util.Log.i("BoardLights", "says: " + s);
        // One at a time: a new message replaces the one on screen instead of queueing behind it.
        if (lastToast != null) lastToast.cancel();
        lastToast = Toast.makeText(this, s, Toast.LENGTH_LONG);
        lastToast.show();
    }

    // ------------------------------------------------------------------- list rows

    private class ProblemAdapter extends BaseAdapter {
        private final NumberFormat nf = NumberFormat.getInstance();

        public int getCount() {
            return shown.size();
        }

        public Object getItem(int i) {
            return shown.get(i);
        }

        public long getItemId(int i) {
            return i;
        }

        public View getView(int i, View v, ViewGroup parent) {
            TextView t = (TextView) v;
            if (t == null) {
                t = new TextView(MainActivity.this);
                t.setPadding(dp(12), dp(8), dp(12), dp(8));
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                t.setTextColor(INK);
                // The problem that is open: a pale blue row (the grade stays readable on it).
                android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
                bg.addState(new int[]{android.R.attr.state_activated},
                        new android.graphics.drawable.ColorDrawable(Color.rgb(205, 224, 252)));
                bg.addState(new int[0], new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                t.setBackground(bg);
            }
            Problem p = shown.get(i);
            SpannableStringBuilder s = new SpannableStringBuilder();
            if (isSent(p)) append(s, "\u2713 ", new ForegroundColorSpan(GREEN), new StyleSpan(Typeface.BOLD));
            append(s, p.name, new StyleSpan(Typeface.BOLD));
            if (isFav(p)) append(s, " \u2665", new ForegroundColorSpan(Color.rgb(214, 40, 70)));
            s.append("   ");
            append(s, Grades.label(p.grade), new ForegroundColorSpan(Color.rgb(170, 60, 0)));
            if (p.stars > 0) {
                s.append("  ");
                append(s, p.starText(), new ForegroundColorSpan(Color.rgb(230, 160, 0)));
            }
            if (p.benchmark) {
                s.append("  ");
                append(s, " B ", new StyleSpan(Typeface.BOLD), new BackgroundColorSpan(Color.rgb(255, 205, 0)));
            }
            StringBuilder sub = new StringBuilder("\n");
            if (p.angle > 0) sub.append(p.angle).append("°");
            if (p.benchmark) sub.append("  ·  benchmark");
            if (p.mine) sub.append("  ·  mine");
            if (p.repeats > 0) sub.append("  ·  ").append(nf.format(p.repeats)).append(" repeats");
            if (p.setter != null && !p.setter.isEmpty()) sub.append("  ·  ").append(p.setter);
            append(s, sub.toString(), new RelativeSizeSpan(0.8f), new ForegroundColorSpan(Color.GRAY));
            t.setText(s);
            return t;
        }
    }
}
