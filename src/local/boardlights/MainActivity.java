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
    private static final String[] ANGLES = {"40° and 25°", "40° only", "25° only"};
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
        Board.standardColors = prefs.getBoolean("standardColors", false);
        Board.loadHoldSets(this, prefs);
        Board.loadMissing(prefs);
        Board.jugs = prefs.getBoolean(Board.gym ? "aiJugsGym" : "aiJugs", false);
        Maker.jugs = Board::jugSpot;
        linkA = new BleLink(this, (t, c) -> onLinkStatus('A', t, c));
        linkB = new BleLink(this, (t, c) -> onLinkStatus('B', t, c));
        linkG = new BleLink(this, (t, c) -> onLinkStatus('G', t, c));
        linkB.setBigPackets(true);
        // The official boxes take one phone at a time, so only hold them while lighting.
        linkA.setRelease(prefs.getBoolean("shareA", true));
        linkG.setRelease(prefs.getBoolean("shareG", true));

        fShow = clamp(prefs.getInt("show2", 0), SHOW.length);
        fAngle = clamp(prefs.getInt("angle", 1), ANGLES.length);
        fFrom = clamp(prefs.getInt("from", 0), Grades.FONT.length);
        fTo = clamp(prefs.getInt("to", Grades.FONT.length - 1), Grades.FONT.length);
        fSort = clamp(prefs.getInt("sort2", 0), SORTS.length);
        fHideSent = prefs.getBoolean("hideSent", false);
        query = prefs.getString("search", "");
        autoLight = prefs.getBoolean("auto", true);
        for (String k : prefs.getStringSet("unsynced", java.util.Collections.<String>emptySet())) unsynced.put(k, 1);
        setup = savedSetup();

        buildUi();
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
        }, this::showSetup, this::startTour);
        addContentView(welcome, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void closeWelcome() {
        if (welcome == null) return;
        View v = welcome;
        welcome = null;
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        Welcome.release(v);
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
    //       [--es board gym:mini2025] [--es do problem|edit|ai|message] [--ei wait 2500]
    // The picture goes to the app's folder under Android/data on the shared storage.
    private int testW, testH;
    private boolean testing;        // the filters chosen for a test aren't remembered
    private boolean testKeep;       // this test is about keeping an unsaved problem
    private boolean testUnsave;     // what this test saves is taken out again, and is not backed up
    private Problem testSaved;      // the problem saved last
    private int testTries;
    private View testDialogView;    // what the AI dialog shows, for a test's picture of it

    /** In a test that isn't about it, the problem the user hadn't saved is left as it was kept. */
    private boolean leaveKept() {
        return testing && !testKeep;
    }

    private void testShot(final Intent in) {
        testing = true;
        if (!"home".equals(in.getStringExtra("do"))) closeWelcome();
        else showWelcome();
        if (in.getStringExtra("name") != null) prefs.edit().putString("userName", in.getStringExtra("name")).apply();
        testW = Math.min(2000, in.getIntExtra("w", 0));
        testH = Math.min(2000, in.getIntExtra("h", 0));
        String b = in.getStringExtra("board");
        if (b != null && b.contains(":")) {
            String key = b.substring(b.indexOf(':') + 1);
            boolean gym = b.startsWith("gym");
            if (gym ? Board.isSetup(key) : Board.MIXED.equals(key) || java.util.Arrays.asList(Board.HOME_SETUPS).contains(key)) {
                switchBoard(key, gym);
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
                AiParams a = new AiParams();
                a.target = act.startsWith("ai:") ? act.substring(3) : setup;
                a.grade = 4;
                a.angle = 40;
                a.length = 3;
                a.reach = in.getIntExtra("reach", 6);
                a.feel = in.getIntExtra("feel", 0);
                a.feet = in.getBooleanExtra("feet", false);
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
                    if (p != null) {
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
                else if (act.equals("message")) playMessage("SEND IT", 3, 1000, true);
                else if (act.equals("sync")) syncNow(true);
                else if (act.equals("update")) checkForProblems(true);
                else if (act.equals("tour")) startTour();
                else if (act.equals("setup")) showSetup();
                else if (act.equals("queue")) showQueue();
                else if (act.equals("lists")) showLists();
                else if (act.equals("pick")) startPick(1);
                else if (act.equals("missing")) startPick(2);
                else if (act.equals("lighttest")) askLightTest();
                else if (act.equals("session")) buildSession(30, Grades.rank("6B"), 40);
                else if (act.equals("addon")) {
                    addOnNames.clear();
                    addOnNames.add("Jack");
                    addOnNames.add("Josh");
                    addOnHolds.clear();
                    addOnStrikes = new int[]{0, 1};
                    addOnTurn = 0;
                    startPick(3);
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
                        else if (what.equals("beta")) showBeta(tp);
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
                main.postDelayed(() -> {
                    if (in.getBooleanExtra("save", false) && editing) saveDraft();
                    if (in.getBooleanExtra("guess", false) && editing) guessGrade();
                    drawScreen(null);       // lets pictures asked for in this draw load
                    main.postDelayed(() -> {
                        if (act.equals("aidialog") && testDialogView != null) {
                            // A dialog is its own window: its contents go into a picture of their own.
                            View v = testDialogView;
                            int dw = Math.min(dp(testW > 0 ? testW : 600), dp(560)) - dp(48);
                            android.graphics.Bitmap dlg = android.graphics.Bitmap.createBitmap(dw, Math.max(1, v.getHeight() > 0
                                    ? ((ViewGroup) v).getChildAt(0).getHeight() : dp(600)), android.graphics.Bitmap.Config.ARGB_8888);
                            android.graphics.Canvas cv = new android.graphics.Canvas(dlg);
                            cv.drawColor(0xFFFFFFFF);
                            ((ViewGroup) v).getChildAt(0).draw(cv);
                            try (OutputStream out = new java.io.FileOutputStream(new java.io.File(getExternalFilesDir(null), "aidialog.png"))) {
                                dlg.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
                            } catch (IOException e) {
                                android.util.Log.w("BoardLights", "dialog picture", e);
                            }
                        }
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
        int w = dp(testW > 0 ? testW : c.screenWidthDp), h = dp(testH > 0 ? testH : c.screenHeightDp);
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
        root.draw(new android.graphics.Canvas(bmp));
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
        // Back at the app (perhaps back home): try the backup.
        if (root != null && !loading) syncSoon(1500);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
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

    private boolean phone, compact, twoPane, pages;

    private void measureScreen(Configuration c) {
        int w = testW > 0 ? testW : c.screenWidthDp, h = testH > 0 ? testH : c.screenHeightDp;
        screenW = w;
        twoPane = w >= 560 && w > h;
        phone = !twoPane && Math.min(w, h) < 520;
        compact = h < 480;
        pages = !twoPane;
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
        sentButtons.clear();
        favButtons.clear();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 247));

        // The board in use, one dot per LED box, and the menu.
        boardButton = pill("", false, v -> leaveDraft(this::pickBoard));
        boardButton.setTypeface(Typeface.DEFAULT_BOLD);
        boardButton.setSingleLine(true);
        boardButton.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chips = new LinearLayout(this);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipA = chip("A");
        chipB = chip("B");
        chipG = chip("\u2022");
        TextView menu = pill("\u22EE", false, this::showMenu);
        menu.setContentDescription("Menu");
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
        TextView sortButton = pill("Sort", false, v -> new AlertDialog.Builder(this)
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
            if (!phone && screenW < 700) {
                // A tablet upright: a little tighter and they all fit.
                for (int i = 0; i < count; i++) actions.getChildAt(i).setPadding(dp(8), dp(8), dp(8), dp(8));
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
                // A phone only has room for the first line: the hands and the feet are here.
                new AlertDialog.Builder(this).setMessage(aiNote).setPositiveButton("OK", null).show();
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
        LinearLayout boardRow = new LinearLayout(this);
        boardRow.setOrientation(LinearLayout.HORIZONTAL);
        boardRow.addView(board, new LinearLayout.LayoutParams(0, -1, 1));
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
        // The way to the list by itself: where it has its own screen (an unfolded Fold), and on a
        // tablet upright, where the list under the board only shows a few problems.
        sideBack = button("\u2039 Back to list", v -> toList());
        sideBack.setContentDescription("Back to the list");
        sideCol.addView(sideBack, new LinearLayout.LayoutParams(-1, -2));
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
        if (phone || compact || twoPane) legend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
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
        if (tour != null) {
            // The tutorial stays on top of the screen built again.
            if (tour.getParent() instanceof ViewGroup) ((ViewGroup) tour.getParent()).removeView(tour);
            addContentView(tour, new ViewGroup.LayoutParams(-1, -1));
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
            infoText.setText(picking == 1 ? "Find by hold" : picking == 2 ? "Missing holds" : picking == 4 ? "Endless route" : "Add-on");
            if (picking == 4) endlessDraw(false);
        } else if (betaEdit != null) {
            board.setEditing(true, this::betaTap);
            betaEditShow();
        } else if (betaMoves != null) {
            int was = betaAt;
            betaAt = -1;
            board.setBeta(betaLabels, null);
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

    private static final String[] HOME_LABELS = {"2016 (A)", "2017 (B)", "2019 (B)", "2024 (A)"};

    private static String homeLabel(String key) {
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) if (Board.HOME_SETUPS[i].equals(key)) return HOME_LABELS[i];
        return "Mixed wall";
    }

    private boolean isMixed() {
        return Board.MIXED.equals(setup);
    }

    private void showBoardName() {
        boardButton.setText((Board.gym ? Board.setupName(setup) : (screenW < 340 ? "" : "Home \u00B7 ") + homeLabel(setup)) + "  \u25BE");
    }

    /** The home wall's boards, then every MoonBoard type for climbing somewhere else. */
    private void pickBoard() {
        final List<String> labels = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        final List<Boolean> gyms = new ArrayList<>();
        // Only the boards ticked under Set up, and the one on screen.
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) {
            if (!boardOn(Board.HOME_SETUPS[i], false) && !(Board.HOME_SETUPS[i].equals(setup) && !Board.gym)) continue;
            labels.add("Home wall \u00B7 " + HOME_LABELS[i]);
            keys.add(Board.HOME_SETUPS[i]);
            gyms.add(false);
        }
        if (boardOn(Board.MIXED, false) || (isMixed() && !Board.gym)) {
            labels.add("Home wall \u00B7 Mixed wall (both boards)");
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
        new AlertDialog.Builder(this)
                .setTitle("Which board are you on?")
                .setNeutralButton("Boards you have\u2026", (d, w) -> pickBoardsOwned())
                .setSingleChoiceItems(labels.toArray(new String[0]), now, (d, w) -> {
                    d.dismiss();
                    // Asked here too: the board may have finished loading behind this dialog, with
                    // a problem that wasn't saved.
                    leaveDraft(() -> switchBoard(keys.get(w), gyms.get(w)));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void switchBoard(String key, boolean gym) {
        if (key.equals(setup) && gym == Board.gym) return;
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
            if (gym && welcome == null && !touring && prefs.getString("dev_G", null) == null
                    && hasBluetoothPermissions() && linkG.isBluetoothOn()) {
                pickGymBox(false);
            }
        }
        showLinkStatus();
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
        final Spinner show = spinner(SHOW, fShow), angle = spinner(ANGLES, fAngle);
        final Spinner from = spinner(gradeLabels(), fFrom), to = spinner(gradeLabels(), fTo);
        final Spinner sort = spinner(SORTS, fSort);
        final CheckBox hide = new CheckBox(this);
        hide.setText("Hide problems I've sent");
        hide.setChecked(fHideSent);
        fp.addView(label("Show"));
        fp.addView(show);
        fp.addView(hide);
        fp.addView(label("Angle"));
        fp.addView(angle);
        fp.addView(label("Grade from"));
        fp.addView(from);
        fp.addView(label("to"));
        fp.addView(to);
        fp.addView(label("Sort by"));
        fp.addView(sort);
        ScrollView sv = new ScrollView(this);
        sv.addView(fp);
        new AlertDialog.Builder(this)
                .setTitle("Filters")
                .setView(sv)
                .setPositiveButton("Done", null)
                .setNegativeButton(holdFilter.isEmpty() ? "Find by hold\u2026" : "Find by hold (" + holdFilter.size() + ")\u2026",
                        (d, w) -> main.post(() -> startPick(1)))
                .setNeutralButton("Clear", (d, w) -> {
                    holdFilter.clear();
                    show.setSelection(0);
                    angle.setSelection(0);
                    from.setSelection(0);
                    to.setSelection(Grades.FONT.length - 1);
                    hide.setChecked(false);
                })
                .setOnDismissListener(d -> {
                    fShow = show.getSelectedItemPosition();
                    fAngle = angle.getSelectedItemPosition();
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
        return fShow != 0 || fAngle != 0 || fFrom != 0 || fTo != Grades.FONT.length - 1 || fHideSent;
    }

    private void updateFilterButton() {
        filterButton.setText(isFiltered() || !holdFilter.isEmpty() ? "Filters \u2022" : "Filters");
    }

    private String filterSummary() {
        String grades = fFrom == 0 && fTo == Grades.FONT.length - 1 ? "all grades"
                : Grades.FONT[Math.min(fFrom, fTo)] + "\u2013" + Grades.FONT[Math.max(fFrom, fTo)];
        return SHOW[fShow] + (fHideSent ? " \u00B7 not sent" : "") + " \u00B7 " + ANGLES[fAngle] + " \u00B7 " + grades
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
    // A word or two written on the LEDs, one letter at a time.

    private static final String[] MESSAGE_COLOURS = {"Blue", "Green", "Red", "A new colour each letter"};
    private static final String[] MESSAGE_SPEEDS = {"Slow", "Normal", "Fast"};
    private static final int[] MESSAGE_MS = {1600, 1000, 650};
    private String messageText;      // null when no message is playing
    private int messageAt, messageColour, messageMs, messageWaits;
    private boolean messageRepeat, messageGap;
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
        note.setText("The board shows one letter at a time, then goes back to the problem.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(dp(4), dp(4), dp(4), 0);
        p.addView(note);
        ScrollView sv = new ScrollView(this);       // the keyboard leaves little room on a small phone
        sv.addView(p);
        AlertDialog d = new AlertDialog.Builder(this)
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
        if (messageAt >= messageText.length()) {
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
        char ch = messageText.charAt(messageAt);
        // The same letter twice in a row: a blink in between, so it reads as two.
        if (!messageGap && messageAt > 0 && messageText.charAt(messageAt - 1) == ch && ch != ' ') {
            messageGap = true;
            for (BleLink l : ls) l.sendOnce("l##");
            board.setPixels(new int[Board.COLS * rows]);
            main.postDelayed(messageTick, 180);
            return;
        }
        messageGap = false;
        String msg = Letters.ledMessage(Letters.lit(ch, rows), rows, messageMarker(messageAt), ledFlags(false));
        for (BleLink l : ls) l.sendOnce(msg);
        showMessageFrame();
        messageAt++;
        main.postDelayed(messageTick, messageMs);
    }

    /** The letter being shown, on the board picture and in the line above it. */
    private void showMessageFrame() {
        if (messageText == null) return;
        int at = Math.min(messageAt, messageText.length() - 1);
        final int rows = Board.rows(setup);
        boolean[] lit = Letters.lit(messageText.charAt(at), rows);
        char marker = messageMarker(at);
        int colour = marker == 'P' ? 0xFF2878FF : marker == 'S' ? 0xFF00C846 : 0xFFEB2828;
        int[] px = new int[lit.length];
        for (int i = 0; i < px.length; i++) px[i] = lit[i] ? colour : 0;
        board.setPixels(px);
        SpannableStringBuilder s = new SpannableStringBuilder();
        s.append(messageText, 0, at);
        append(s, String.valueOf(messageText.charAt(at)), new StyleSpan(Typeface.BOLD),
                new BackgroundColorSpan(Color.rgb(255, 224, 130)));
        s.append(messageText, at + 1, messageText.length());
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
        if (picking == 4) endPick(false);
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
        android.view.Menu mm = m.getMenu();
        mm.add(0, 2, 0, "Light a problem when I tap it").setCheckable(true).setChecked(autoLight);
        mm.add(0, 3, 0, Board.gym ? "Board: connect / choose another" : "Boards: connect / disconnect");
        mm.add(0, 6, 0, Board.gym || !piInUse() ? "Let other phones use the board too" : "Share Moonboard A with other phones")
                .setCheckable(true).setChecked(prefs.getBoolean(Board.gym ? "shareG" : "shareA", true));
        mm.add(0, 7, 0, "Holds on the wall\u2026");
        if (!Board.gym && !isMixed()) {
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
        mm.add(0, 14, 0, "Set up: boards, buttons, wall\u2026");
        mm.add(0, 15, 0, "Tutorial");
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
            }
            return true;
        });
        m.show();
    }

    private void showHelp() {
        String t = "\u2022 Tap the board name (top left) to choose your board. " + (piInUse() ? "\"Home wall\" is our two boards; "
                + "the others are for any MoonBoard anywhere: pick its type, then its LED box.\n\n" : "Pick your MoonBoard's type, then its LED box.\n\n")
                + "\u2022 Tap a problem to see it and light it up. \u25C0 \u25B6 step through the list.\n\n"
                + "\u2022 \u2713 logs a send; \u2661 keeps a favourite. Filters can hide what you've sent.\n\n"
                + "\u2022 + New: tap holds to set your own problem. Each tap changes a hold: start, hand, "
                + "finish, off.\n\n"
                + "\u2022 AI problem: the app sets one for you at the grade and reach you ask for. Change it "
                + "if you like. Save keeps it under Filters, Show, My AI climbs; Another makes a new one.\n\n"
                + "\u2022 With a problem open: Rest puts a timer on the wall in lights, Beta shows which hand goes where (Edit there writes your own, kept on this device), "
                + "Video keeps clips of the problem, " + (tool("queue") ? "+ Queue lines it up for the next climber, " : "") + "+ List keeps it on a list, "
                + "Like this makes a new problem much like it.\n\n"
                + "\u2022 Lists: your own lists, circuits (a list climbed in order with rests) and sessions the app builds.\n\n"
                + (tool("queue") ? "\u2022 Queue: what is on the wall now and who is up next, shared by every phone at the wall.\n\n" : "")
                + "\u2022 \u221E Climb: an endless route. Two holds light to get on; after 20 seconds they flash, and from then on a new hold "
                + "lights every few seconds (3 to 20, yours to set), for 5 to 30 minutes or with no limit. It goes up (straight, on a "
                + "diagonal, or some of each), across the top row until one hand is at the far side, down to the very bottom on the "
                + "biggest holds, and up again another way. With hands and feet, four holds are lit and the board on screen says which "
                + "are for the hands (L, R) and which for the feet (ft); going down the feet lead, and at the bottom they go on to the "
                + "kicker, so only the two hand holds are lit for a moment. With any feet, the last three hand holds are lit. Grades "
                + "run from \"Jugs only\" (our own jugs) to 6C.\n\n"
                + "\u2022 Games: the add-on game, a message written on the wall a letter at a time, and party lights.\n\n"
                + "\u2022 Filters has \"Find by hold\": tap holds and see the problems that use them.\n\n"
                + "\u2022 \u2302 Home goes to the start screen: Set up (your boards, which buttons show, missing holds, "
                + "the light test) and the tutorial.\n\n"
                + (piInUse() && !Board.gym ? "\u2022 The dots (A, B) are the LED boxes: green means connected. Tap one to connect.\n\n"
                        : "\u2022 The dot at the top is the LED box: green means connected. Tap it to connect.\n\n")
                + "\u2022 Pinch the board to zoom; double-tap to zoom in and out.\n\n"
                + "\u2022 Hold a finger on a problem in the list for more: copy, edit, delete.\n\n"
                + "\u2022 The \u22EE menu has the logbook, updates to the problems, backup and the hold sets on your wall.";
        new AlertDialog.Builder(this).setTitle("How to use Board Lights").setMessage(t)
                .setPositiveButton("OK", null).show();
    }

    /** Choose which board's hold sets to change (the mixed wall has four). */
    private void pickHoldSetBoard() {
        if (!isMixed()) {
            showHoldSets(setup);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Which board's holds?")
                .setItems(HOME_LABELS, (d, w) -> showHoldSets(Board.HOME_SETUPS[w]))
                .show();
    }

    /** Tick the hold sets that are on the wall; problems needing other holds are hidden. */
    private void showHoldSets(String which) {
        final List<String> names = Board.holdSetNames(which);
        if (names.isEmpty()) return;
        final String[] items = names.toArray(new String[0]);
        final boolean[] on = new boolean[items.length];
        for (int i = 0; i < items.length; i++) on[i] = Board.isSetOn(which, items[i]);
        new AlertDialog.Builder(this)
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
        } else if (picking == 3) {
            addOnAskQuit();
        } else if (picking == 4 && endStage < 4) {
            endlessAskStop();
        } else if (picking != 0) {
            endPick(false);
        } else if (betaEdit != null) {
            betaLeaveEdit();
        } else if (betaMoves != null) {
            closeBeta();
        } else if (editing) {
            leaveDraft(() -> { });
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
    private void arrangeBody() {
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
        updateToolRow();        // not while editing
        boolean wall = isMixed();
        boolean onlyBoard = phone && (showingProblem || editing);
        // A phone showing the problem gives the search and the action buttons' room to the board.
        boolean hideTools = onlyBoard || (compact && editing && !wideShort)
                || (wideShort && modeBox != null && modeBox.getChildCount() > 0);
        boolean pick = picking != 0;
        if (searchRow != search) searchRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        actionRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        backButton.setVisibility((pages || !twoPane) && !editing ? View.VISIBLE : View.GONE);
        sideBack.setVisibility(!phone && !twoPane && !editing && !pick ? View.VISIBLE : View.GONE);
        // Beside the board on a tablet upright showing one board, and on a phone on its side;
        // underneath otherwise.
        // ... and on a wide tablet on its side, where the board pane has width to spare but little height.
        boolean side = !wall && (wideShort || (twoPane ? screenW >= 800 : !phone));
        sideCol.setVisibility(side && !editing ? View.VISIBLE : View.GONE);
        // While holds are being picked no problem is on the board: nothing to light, log or step through.
        navBar.setVisibility(!side && !editing && !pick ? View.VISIBLE : View.GONE);
        for (View v : sideButtons) v.setVisibility(pick ? View.INVISIBLE : View.VISIBLE);
        legend.setVisibility(side && !editing ? View.GONE : View.VISIBLE);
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
        p.addView(help);
        editName = new EditText(this);
        editName.setHint("Problem name");
        editName.setSingleLine(true);
        editGrade = spinner(gradeLabels(), 4);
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
        b.addView(button("Cancel", v -> {
            if (unsavedWork()) leaveDraft(() -> { });
            else stopEditing();
        }));
        // The buttons on one row, sharing the width.
        for (int i = 0; i < b.getChildCount(); i++) {
            Button x = (Button) b.getChildAt(i);
            x.setLayoutParams(new LinearLayout.LayoutParams(0, -2, x == optionsButton ? 0.55f : 1));
            x.setTextSize(TypedValue.COMPLEX_UNIT_SP, x == optionsButton ? 17 : 13);
            x.setMaxLines(1);
            x.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        p.addView(b);
        return p;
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
                // Your own problems always show, whatever the angle filter.
                if (!p.mine && !marked && angle == 1 && p.angle == 25) continue;
                if (!p.mine && !marked && angle == 2 && p.angle != 25) continue;
                if (!allGrades) {
                    int r = p.gradeRank();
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
        if (picking == 3 && !addOnHolds.isEmpty()) {
            toast("Finish the add-on game first: Save or \u2715");
            return;
        }
        hideKeyboard();
        stopMessage(!autoLight);    // the new problem takes the letter's place, or else the old one comes back
        if (p != current) closeBeta();
        if (picking != 0) {
            // Out of picking holds: the board shows the problem again (the holds picked still filter the list).
            if (picking == 4) stopEndless();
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
        boolean oneLine = wall && twoPane && !compact && screenW >= 800;
        if (Board.plainColors(wall)) {
            for (int r = 0; r < 3; r++) {
                int col = Board.color(setup, r, false);
                append(lg, "\u25CF", new ForegroundColorSpan(col));
                lg.append(" ").append(roles[r]).append(r < 2 ? "   " : "");
                append(sl, "\u25CF", new ForegroundColorSpan(col), new RelativeSizeSpan(1.3f));
                sl.append(" ").append(roles[r]).append(r < 2 ? "\n" : "");
            }
        } else {
            // Blue = the hold above the LED; green = the hold beside it.
            String[] sets = wall ? new String[]{"2024", "2016"} : new String[]{setup};
            for (String set : sets) {
                boolean above = Board.isAbove(set);
                String what = above ? "Blue = above" : wall ? "Green = beside"
                        : "Green = " + (Board.side(set) == 'A' ? "left" : "right");
                if (lg.length() > 0) lg.append(oneLine ? "      " : "\n");
                lg.append(what).append(":  ");
                if (sl.length() > 0) sl.append("\n\n");
                append(sl, above ? "Blue = hold above" : "Green = hold " + (Board.side(set) == 'A' ? "left" : "right"),
                        new StyleSpan(Typeface.BOLD));
                for (int r = 0; r < 3; r++) {
                    int col = Board.color(set, r, wall);
                    append(lg, "\u25CF", new ForegroundColorSpan(col));
                    lg.append(" ").append(roles[r]).append(r < 2 ? "  " : "");
                    sl.append("\n");
                    append(sl, "\u25CF", new ForegroundColorSpan(col), new RelativeSizeSpan(1.3f));
                    sl.append(" ").append(roles[r]);
                }
            }
            // (Not in an endless route: there the lights are the same for hands and feet.)
            if ((wall || Board.isAbove(setup)) && picking != 4) {
                lg.append(wall && !oneLine ? "\n" : "   ");
                append(lg, "\u25CF", new ForegroundColorSpan(Board.FOOT_RED));
                lg.append(" Red = feet");
                sl.append("\n\n");
                append(sl, "\u25CF", new ForegroundColorSpan(Board.FOOT_RED), new RelativeSizeSpan(1.3f));
                sl.append(" Red = feet only");
            }
        }
        if (picking == 2) {
            // Marking missing holds: red here means "missing", not feet.
            legend.setText("Red ring = marked as missing");
            sideLegend.setText("Red ring =\nmarked as\nmissing");
            return;
        }
        if (picking == 4 && endless != null && endless.feetShown()) {
            lg.append("   L R = your hands \u00B7 ft = feet");
            sl.append("\n\nL R = your hands\nft = for the feet");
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
            b.setText(Boolean.TRUE.equals(b.getTag()) ? (sent ? "\u2713 Sent" : "\u2713 Log send") : "\u2713");
            b.setTextColor(sent ? GREEN : Color.rgb(90, 90, 95));
            b.setContentDescription(sent ? "Sent. Change it" : "Log a send");
            b.setTypeface(sent ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        for (Button b : favButtons) {
            b.setText((fav ? "\u2665" : "\u2661") + (Boolean.TRUE.equals(b.getTag()) ? " Favourite" : ""));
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
        boolean tight = compact || twoPane;
        append(s, p.name, new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(compact ? 1.2f : 1.4f));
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
            append(s, " BENCHMARK ", new StyleSpan(Typeface.BOLD), new BackgroundColorSpan(Color.rgb(255, 205, 0)));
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
            new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
            new AlertDialog.Builder(this).setTitle("My logbook")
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
        new AlertDialog.Builder(this)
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
        items.add(isSent(p) ? "Sent \u2713 (change)" : "Log a send");
        acts.add(() -> onSentClick(p));
        items.add(isFav(p) ? "Remove from favourites" : "Add to favourites");
        acts.add(() -> toggleFav(p));
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        baseGrade = Math.max(0, Grades.rank(from.grade));
        baseAngle = from.angle == 25 ? 1 : 0;
        fillEditor();
        arrangeBody();
        showEditTitle();
        board.setProblem(draft, setup);
        board.setEditing(true, this::cycleHold);
    }

    private void fillEditor() {
        editName.setText(draft.name);
        int g = Grades.rank(draft.grade);
        editGrade.setSelection(g < 0 ? 4 : g);
        editAngle.setSelection(draft.angle == 25 ? 1 : 0);
        anotherButton.setVisibility(aiLast != null && editingOriginal == null ? View.VISIBLE : View.GONE);
        optionsButton.setVisibility(anotherButton.getVisibility());
        guessButton.setVisibility(View.VISIBLE);
        undoButton.setEnabled(!undo.isEmpty());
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
            baseGrade = Math.max(0, Grades.rank(draft.grade));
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
                        g = fromAi ? Math.max(0, Maker.felt(m.grade, feel, aiFeet, angle, mix ? "mix" : board)) : Math.max(0, m.grade);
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
                editGrade.setSelection(n);
                toast("Looks like " + Grades.label(Grades.FONT[n]) + ". Usually right within two grades.\nHands: " + hands);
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
        draft.grade = Grades.FONT[editGrade.getSelectedItemPosition()];
        draft.angle = editAngle.getSelectedItemPosition() == 1 ? 25 : 40;
    }

    private String aiNote = "";

    private void showEditTitle() {
        String note = aiNote;
        int cut = note.indexOf("\nHands: ");
        // A phone keeps the room for the board: the first line, and a tap for the rest.
        if (phone && cut > 0) note = note.substring(0, cut) + " \u00B7 tap for the moves";
        infoText.setText(editingOriginal != null ? "Editing your problem"
                : aiLast != null ? note : "New problem");
    }

    /** off -> start -> hand -> finish -> for the feet (where a hold can light red) -> off */
    private void cycleHold(String h) {
        if (draft == null) return;
        if (!draft.uses(h)) {
            String clash = ledClash(h);
            if (clash != null) {
                toast(pretty(h) + " and " + pretty(clash) + " share one light, so only one of them can be in a problem.");
                return;
            }
        }
        remember(false);
        board.setBeta(null, null);
        if (draft.start.remove(h)) {
            draft.moves.add(h);
        } else if (draft.moves.remove(h)) {
            draft.end.add(h);
        } else if (draft.end.remove(h)) {
            if (Board.footOk(Board.setOf(h, setup), isMixed())) {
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
        int g = Grades.rank(p.grade);
        t.grade = g < 0 ? p.grade
                : Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, g + (t.angle == 40 ? Maker.ANGLE_STEPS : -Maker.ANGLE_STEPS)))];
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
            new AlertDialog.Builder(this)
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
        dropDraft();
        board.setEditing(false, null);
        arrangeBody();
        showProblem(current);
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
        boolean pair;           // no longer used: one light, one hold
        int focus;              // what to work on, see AI_FOCUS
        boolean jugs;           // our own jugs in the spots with no MoonBoard hold may be used
        Problem like;           // "more like this": the problem to make a variation of
        int likeStep;           // ... a step easier (-1), as hard (0) or a step harder (1)
    }

    private static final String[] AI_TARGETS = {"mix2", "2016", "2017", "2019", "2024"};
    private static final String[] AI_TARGET_LABELS = {
        "Mixed wall \u00B7 both boards", "2016 (A)", "2017 (B)", "2019 (B)", "2024 (A)"
    };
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
        for (int i = 0; i < AI_TARGETS.length; i++) {
            boolean mixT = AI_TARGETS[i].startsWith("mix");
            boolean here = !Board.gym && (mixT ? isMixed() : AI_TARGETS[i].equals(setup));
            if (!here && !boardOn(mixT ? Board.MIXED : AI_TARGETS[i], false)) continue;
            tKeys.add(AI_TARGETS[i]);
            tLabels.add(AI_TARGET_LABELS[i]);
        }
        if (tKeys.isEmpty()) {
            tKeys.add(AI_TARGETS[0]);
            tLabels.add(AI_TARGET_LABELS[0]);
        }
        final Spinner target = spinner(tLabels.toArray(new String[0]), 0);
        if (!Board.gym) {
            int at = isMixed() ? tKeys.indexOf(AI_TARGETS[0]) : tKeys.indexOf(setup);
            target.setSelection(Math.max(0, at));
            p.addView(label("Build it on"));
            p.addView(target);
        }
        // The setter learned from benchmarks of 5+ to 7A.
        final Spinner grade = spinner(java.util.Arrays.copyOf(gradeLabels(), Maker.MAX_GRADE + 1),
                clamp(prefs.getInt("aiGrade", 4), Maker.MAX_GRADE + 1));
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
            int level = reach.getProgress() + 1, g = grade.getSelectedItemPosition();
            int f = feel.getProgress() - Maker.MAX_FEEL;
            feelText.setText("How hard for the grade: " + (f == 0 ? "usual" : Math.abs(f) + (f < 0 ? " easier" : " harder"))
                    + ". Slide left if the problems feel too hard for their grade, right if too easy.");
            int deg = angle.getSelectedItemPosition() == 1 ? 25 : 40;
            final String where = Board.gym ? setup : tKeys.get(clamp(target.getSelectedItemPosition(), tKeys.size()));
            float aim = Maker.aim(g, f, false, deg, where);
            float cm = Maker.targetCm(Maker.moveAim(g, f), level);
            String how = level == 6 ? "the usual for " + Grades.FONT[g] + " (now and then a little shorter or longer, to mix it up)"
                    : level < 6 ? "shorter than usual for " + Grades.FONT[g] : "longer than usual for " + Grades.FONT[g];
            int low = Maker.easiest(where, deg);
            String floor = aim >= low ? "" : "\nAt " + deg + "\u00B0 the easiest benchmarks here are " + Grades.FONT[low]
                    + ": it takes the best holds and short moves, but it may still feel harder than " + Grades.FONT[g]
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
        final android.widget.CheckBox jugs = new android.widget.CheckBox(this);
        jugs.setText(Board.gym ? "Use jugs of my own in the empty spots" : "Use our own jugs in the empty spots");
        jugs.setChecked(prefs.getBoolean(jugsKey(), false));
        p.addView(jugs);
        TextView jugNote = new TextView(this);
        jugNote.setText("For a wall with a jug of your own wherever the MoonBoard has no hold. A small ring on the "
                + "board shows each spot, and you can tap them when you set a problem yourself.");
        jugNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        jugNote.setPadding(dp(6), 0, dp(6), dp(4));
        p.addView(jugNote);
        final android.widget.CheckBox feet = new android.widget.CheckBox(this);
        feet.setText("Add foot holds where the feet would have nothing");
        // Off unless asked for: the problems come out easier with them. ("aiFeet" was the old one, on by default.)
        feet.setChecked(prefs.getBoolean("aiFeet2", false));
        p.addView(feet);
        TextView feetNote = new TextView(this);
        feetNote.setText("Up to three, on top of the number of holds above, and only where using one as a hand "
                + "hold wouldn't open an easier way." + (Board.gym ? "" : " On the home wall they light red: feet only."));
        feetNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        feetNote.setPadding(dp(6), 0, dp(6), 0);
        p.addView(feetNote);
        ScrollView sv = new ScrollView(this);
        sv.addView(p);
        testDialogView = sv;
        new AlertDialog.Builder(this)
                .setTitle("\u2728 AI problem")
                .setView(sv)
                .setPositiveButton("Set a problem", (d, w) -> {
                    AiParams a = new AiParams();
                    a.target = Board.gym ? setup : tKeys.get(clamp(target.getSelectedItemPosition(), tKeys.size()));
                    a.grade = grade.getSelectedItemPosition();
                    a.angle = angle.getSelectedItemPosition() == 1 ? 25 : 40;
                    a.length = AI_LENGTH_CODES[length.getSelectedItemPosition()];
                    a.temperature = AI_TEMPERATURES[style.getSelectedItemPosition()];
                    a.reach = reach.getProgress() + 1;
                    a.feel = feel.getProgress() - Maker.MAX_FEEL;
                    a.feet = feet.isChecked();
                    a.focus = focus.getSelectedItemPosition();
                    a.jugs = jugs.isChecked();
                    Board.jugs = a.jugs;
                    board.invalidate();
                    prefs.edit().putBoolean("aiFeet2", a.feet).putBoolean(jugsKey(), a.jugs).putInt("aiFocus", a.focus).apply();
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
                + "some of each), across the top row until one hand is at the far side, down to the very bottom on the "
                + "biggest holds with small moves, and up again another way.\n"
                + "On " + (isMixed() ? "the mixed wall" : Board.setupName(setup)) + ", the board on screen.");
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
        final Spinner feetPick = spinner(new String[]{"Hands and feet: 4 lit, 2 of them for the feet", "Any feet: the last 3 hand holds lit"},
                prefs.getBoolean("endFeet", true) ? 0 : 1);
        LinearLayout r3 = row();
        r3.addView(label("Feet"));
        r3.addView(feetPick, new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(r3);
        TextView feetNote = new TextView(this);
        feetNote.setText("With hands and feet the board on screen says what each lit hold is for (L, R, ft); the lights on the wall "
                + "are the same for both. Going up the hands lead and a hold you let go of is the next one for a foot; "
                + "when a move goes far to the side, a foot hold under the new place lights first (sooner at the easier grades). "
                + "Across the top the feet get holds of their own lower down. Going down the feet lead: the new hold is "
                + "for a foot, and your hands follow onto the holds your feet were on. At the bottom your feet go on to "
                + "the kicker, which has no lights: for a moment only the two hand holds are lit, then it goes up again.");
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
        new AlertDialog.Builder(this)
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
        for (String set : mix ? Board.HOME_SETUPS : new String[]{setup}) {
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
                if (destroyed || gen != aiGeneration || !boardKey.equals(setup) || !inSight || mix != isMixed()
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

    /** The token of a hold of the route, as problems have them. */
    private String endToken(Maker.Spot spot) {
        return isMixed() ? Board.canonicalToken(spot.set + ":" + spot.name()) : Board.canonical(spot.name());
    }

    /** One more hold of the route is lit. */
    private void endlessNext() {
        endless.next();
        endLit = endless.lit();
        endCount++;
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
            if (l.role == Endless.PAST && !feetShown) continue;
            labels.put(endToken(l.spot), l.role == Endless.LEFT ? "L" : l.role == Endless.RIGHT ? "R" : "ft");
        }
        board.setProblem(pickShown, setup);
        board.setBeta(labels, null);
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
        toast("Time! " + clock(endClimbed) + " on the wall, " + endCount + " holds");
        showModes();
    }

    private void endlessAskStop() {
        if (picking != 4) return;
        // Not ended by a slip of the finger in the middle of a long one.
        if (endStage < 2 || endCount < 12) {
            endPick(false);
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage("Stop the endless route?")
                .setPositiveButton("Stop it", (d, w) -> endPick(false))
                .setNegativeButton("Keep going", null)
                .show();
    }

    private void stopEndless() {
        main.removeCallbacks(endTick);
        boolean was = endless != null;
        endless = null;
        endLit = new ArrayList<>();
        endLabel = null;
        if (board != null) board.setBeta(null, null);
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
        a.grade = Math.max(0, Math.min(a.like != null ? Grades.FONT.length - 1 : Maker.MAX_GRADE, a.grade));
        final boolean mix = a.target.startsWith("mix");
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
        final AlertDialog wait = new AlertDialog.Builder(this)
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
        final List<Maker.Spot> forFeet = footSpots(spots, mix);
        // What to aim for so that it feels like the grade asked for.
        final Maker.Ask q = new Maker.Ask();
        q.aim = Maker.aim(a.grade, a.feel, a.feet, a.angle, a.target);
        q.moveAim = Maker.moveAim(a.grade, a.feel);
        q.angle = a.angle;
        q.length = a.length;
        q.reach = Maker.variedReach(a.focus == 4 ? Math.min(11, a.reach + 2) : a.reach, rnd);
        q.pairs = 0;        // one light, one hold: red is for the feet now
        q.footSpots = forFeet;
        // The easier grades: a gaston gets a hold under it for a foot.
        q.gastonFeet = a.grade <= Maker.GASTON_FOOT_TO;
        Problem made = null;
        Maker.Made best = null;
        double bestRank = -1e9;
        for (int round = 0; round < 3 && made == null; round++) {
            q.temperature = a.temperature + 0.15f * round;
            for (Maker.Made m : Maker.several(model, aiPool, AI_THREADS, spots, q, mix ? 64 : 48, rnd)) {
                if (mix && !m.onBothBoards()) continue;        // the mixed wall: always both boards
                Problem p = problemOf(m, a, mix);
                if (have.contains(p.key())) continue;          // someone already set this one
                double k = Maker.rank(m, q) + 1.2 * focusScore(m, a.focus);
                if (nearCopy(p, bench)) k -= 2;                // only if there is nothing else
                if (k > bestRank) {
                    bestRank = k;
                    made = p;
                    best = m;
                }
            }
        }
        if (made == null) return null;
        float guess = Maker.felt(best.grade, a.feel, a.feet, a.angle, a.target);
        String moves = best.beta.describe();
        List<String> feet = new ArrayList<>(), under = new ArrayList<>(), jugged = new ArrayList<>();
        for (Maker.Spot s : best.all()) if (s.jug) jugged.add(s.hold.label.replace(" jug", ""));
        if (a.feet) Maker.addFeet(best, forFeet, 3, rnd);
        boolean red = false;
        for (Maker.Spot f : best.feet) {
            String t = tokenOf(f, mix);
            // Red where a hold can show it; elsewhere a hold for the feet looks like any other.
            if (Board.footOk(f.set, mix)) {
                made.feet.add(t);
                red = true;
            } else {
                made.moves.add(t);
            }
            (best.underGaston.contains(f) ? under : feet).add(f.hold.label);
        }
        if (!best.feet.isEmpty()) made.holdsChanged();
        // Said when the holds look like quite another grade than the one asked for.
        String odd = Math.abs(guess - a.grade) < 1.5f ? ""
                : " (looks more like " + Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(guess)))] + ")";
        AiOut out = new AiOut();
        out.problem = made;
        out.note = String.format(Locale.ROOT, "AI problem \u00B7 %s%s \u00B7 biggest move %.0f cm%s\n%s%s%s%s%sChange any hold, then Save.",
                Grades.FONT[a.grade], odd, best.crux * Maker.HOLE_CM,
                q.reach == a.reach || a.focus == 4 ? "" : " \u00B7 reach " + q.reach + " this time",
                moves.isEmpty() ? "" : "Hands: " + moves + ".\n", focusSaid(best, a.focus),
                jugged.isEmpty() ? "" : "Our own jug" + (jugged.size() > 1 ? "s" : "") + ": " + android.text.TextUtils.join(", ", jugged) + ".\n",
                under.isEmpty() ? "" : "Foot under the gaston: " + android.text.TextUtils.join(", ", under) + ". ",
                feet.isEmpty() ? "" : "For the feet" + (red ? " (red)" : "") + ": " + android.text.TextUtils.join(", ", feet) + ". ");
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
                    if (l == m.start && s.y > 6) continue;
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
        new AlertDialog.Builder(this)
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
        p.grade = Grades.FONT[a.grade];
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
        {"games", "\uD83C\uDFAE Games: add-on, messages, party lights"},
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
        hs.addView(r);
        hs.setTag(r.getChildCount());
        return hs;
    }

    private void updateToolRow() {
        if (toolRow == null) return;
        boolean any = toolRow.getTag() instanceof Integer && (Integer) toolRow.getTag() > 0;
        toolRow.setVisibility(any && current != null && !editing && picking == 0 && messageText == null ? View.VISIBLE : View.GONE);
    }

    /** One line of the bar under the problem's name: what is going on, and its buttons. */
    private LinearLayout modeRow(CharSequence text, Object... buttons) {
        return modeRow(phone && buttons.length >= 8, text, buttons);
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
            to.setGravity(Gravity.END);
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
        boolean keep = inSight && (restEnd[0] != 0 || restEnd[1] != 0 || lightTest != 0 || (picking == 4 && endStage < 4));
        linkA.setHold(keep);
        linkG.setHold(keep);
    }

    /** Three columns where only MoonBoard's own box is used (it takes long messages slowly); a whole side with the Pi. */
    private int restSizeDefault() {
        return Board.gym || !piInUse() ? 1 : 0;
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
        if (circuit != null) {
            int at = current == null ? -1 : shown.indexOf(current);
            modeBox.addView(modeRow("Circuit \u00B7 " + circuit + " \u00B7 " + (at < 0 ? "pick a problem" : (at + 1) + " of " + shown.size()),
                    at >= shown.size() - 1 ? "Finish" : "Done, next \u25B6", (Runnable) this::circuitNext, "\u2715", (Runnable) () -> new AlertDialog.Builder(this)
                            .setMessage("Stop the circuit? Starting it again begins at the first problem.")
                            .setPositiveButton("Stop it", (d, w) -> stopCircuit())
                            .setNegativeButton("Keep going", null)
                            .show()));
        }
        if (betaEdit != null) {
            // Writing your own: the words say the step added last.
            UserBeta.Shown es = betaEdit.show(current == null ? new ArrayList<String>() : current.start, this::holdName);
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
            int v = modeBox.getChildCount() > 0 ? View.GONE : View.VISIBLE;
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
        note.setText("The timer lights up its side of the wall and runs down from the top, one light at a time. A hold of "
                + "the problem that it covers shows again once it has passed. When the last light goes out: climb! "
                + "Two timers at once share the wall, one each side, clear of the problem.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        note.setPadding(dp(4), dp(4), dp(4), dp(4));
        box.addView(note);
        final Spinner sizes = spinner(REST_SIZES, clamp(prefs.getInt("restSize", restSizeDefault()), REST_SIZES.length));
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
                    prefs.edit().putInt("restSeconds", s).putInt("restSize", sizes.getSelectedItemPosition()).apply();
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
        dialog[0] = new AlertDialog.Builder(this)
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

    private static final String[] REST_SIZES = {"A whole side of the wall", "Three columns", "One column"};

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
        final int rows = Board.rows(setup), cols = Board.COLS * ls.length, size = clamp(prefs.getInt("restSize", restSizeDefault()), REST_SIZES.length);
        // What the problem lights, box by box, and how full each column is.
        List<Map<Integer, Character>> problem = new ArrayList<>();
        int[] busy = new int[cols];
        for (int i = 0; i < ls.length; i++) {
            Map<Integer, Character> lit = litBy(ls[i].lastMessage());
            problem.add(lit);
            for (int led : lit.keySet()) if (led >= 0 && led / rows < Board.COLS) busy[i * Board.COLS + led / rows]++;
        }
        // Climber 1 has the left half of the wall, climber 2 the right. One timer alone may take
        // its whole side; two keep clear of the problem where they can.
        final boolean two = restEnd[0] > 0 && restEnd[1] > 0;
        final int half = cols / 2, most = size == 2 ? 1 : size == 1 ? 3 : half;
        List<Map<Integer, Character>> timer = new ArrayList<>();
        for (int i = 0; i < ls.length; i++) timer.add(new HashMap<Integer, Character>());
        for (int t = 0; t < 2; t++) {
            if (restEnd[t] == 0) continue;
            int[] at = restPlace(t == 0 ? 0 : cols - half, t == 0 ? half : cols, most, size == 0 && !two, busy, t == 0);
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
                        String hand = two ? "both hands" : s.hand == 0 ? "left hand" : "right hand";
                        String lab = two ? "LR" : s.hand == 0 ? "L" : "R";
                        if (s.start) {
                            b.text = "Start \u00B7 " + hand + " on " + s.to.label;
                        } else {
                            count++;
                            lab = count + lab;
                            b.text = "Move " + count + " \u00B7 " + hand + (s.match ? " joins on " : " to ") + s.to.label
                                    + (s.grip == Moves.UNKNOWN || s.grip == Moves.DOWN ? "" : " \u00B7 " + Moves.GRIP[s.grip])
                                    + (s.bare ? " \u00B7 no foot under it" : "") + (s.cross ? " \u00B7 crossing" : "");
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
                if (destroyed || current != p || editing || picking != 0 || betaMoves != null) return;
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
        if (current != null && current.holdsKey() == betaKey) return false;
        closeBeta();
        return true;
    }

    /** What a hold is called in the words: "F12", or with its set on the mixed wall. */
    private String holdName(String token) {
        return token.indexOf(':') < 0 ? token : Board.setOf(token, "") + " " + Board.holdOf(token);
    }

    /** Shows the climber's own sequence, or the app's. */
    private void useBeta(boolean mine) {
        if (current == null || appMoves == null) return;
        if (mine && betaOwn != null) {
            UserBeta.Shown s = betaOwn.show(current.start, this::holdName);
            List<BetaMove> l = new ArrayList<>();
            for (int i = 0; i < s.token.size(); i++) {
                BetaMove b = new BetaMove();
                b.token = s.token.get(i);
                b.other = s.other.get(i);
                b.text = s.text.get(i);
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
        betaEditShow();
    }

    /** The board as the edit stands: every step written on its hold, the last one standing out. */
    private void betaEditShow() {
        if (betaEdit == null || current == null) return;
        UserBeta.Shown s = betaEdit.show(current.start, this::holdName);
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
        if (!set.isEmpty()) x += (Board.side(set) == 'B' ? Board.COLS : 0) + (Board.isShifted(set) ? (Board.side(set) == 'B' ? 0.5f : -0.5f) : 0f);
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
            acts.add(() -> new AlertDialog.Builder(this)
                    .setMessage("Delete your beta for this problem? The app's own comes back.")
                    .setPositiveButton("Delete it", (d, w) -> betaDelete())
                    .setNegativeButton("Keep it", null)
                    .show());
        }
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        board.setEditing(false, null);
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
        board.setEditing(false, null);
        useBeta(false);
    }

    /** Out of the edit, back to the beta as it was; asks first when something was changed. */
    private void betaLeaveEdit() {
        if (betaEdit == null) return;
        if (betaDirty) {
            new AlertDialog.Builder(this)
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
            board.setEditing(false, null);
            board.setBeta(betaLabels, null);
        }
        showModes();
    }

    private void betaStep(int by) {
        if (betaMoves == null || betaGone()) return;
        int to = Math.max(-1, Math.min(betaMoves.size() - 1, betaAt + by));
        if (to == betaAt) return;
        betaAt = to;
        if (to < 0) {
            board.setBeta(betaLabels, null);
            if (!resting()) endOverlay(true);
        } else {
            BetaMove b = betaMoves.get(to);
            java.util.Set<String> focus = new java.util.HashSet<>();
            focus.add(b.token);
            if (b.other != null) focus.add(b.other);
            board.setBeta(betaLabels, focus);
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
        if (betaEdit != null && board != null) board.setEditing(false, null);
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
    private final List<String> holdFilter = new ArrayList<>();
    private final Problem pickShown = new Problem();

    private void startPick(final int mode) {
        if (loading) {
            toast("Still loading this board. Try again in a moment.");
            return;
        }
        leaveDraft(() -> {
            endModes();
            stopMessage(true);
            picking = mode;
            if (mode == 4) endlessBegin();
            updateLegend();
            fillPick();
            board.setBeta(null, null);
            board.setProblem(pickShown, setup);
            board.setEditing(true, this::pickTap);
            if ((pages && !showingProblem) || listOnly) {
                showingProblem = true;
                listOnly = false;
            }
            arrangeBody();
            infoText.setText(mode == 1 ? "Find by hold" : mode == 2 ? "Missing holds" : mode == 4 ? "Endless route" : "Add-on");
            showModes();
            if (mode == 4) endlessDraw(true);
        });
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
            for (Endless.Lit l : endLit) pickShown.moves.add(endToken(l.spot));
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
        picking = 0;
        board.setEditing(false, null);
        if (toList && pages) showingProblem = false;
        arrangeBody();
        showProblem(current);
        showModes();
        refilterNow();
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
        new AlertDialog.Builder(this)
                .setTitle("\u2630 Lists")
                .setItems(items.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    private void listMenu(final String name) {
        new AlertDialog.Builder(this)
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
                        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        AlertDialog.Builder b = new AlertDialog.Builder(this)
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
                String[] items = new String[files.size()];
                for (int i = 0; i < items.length; i++) {
                    items[i] = "\u25B6 " + videoSaid(files.get(i)) + (names.get(files.get(i)) ? "" : "  (on the backup computer)");
                }
                AlertDialog.Builder b = new AlertDialog.Builder(this)
                        .setTitle("Videos \u00B7 " + p.name)
                        .setPositiveButton("Record", (d, w) -> takeVideo(p, true))
                        .setNeutralButton("From the phone", (d, w) -> takeVideo(p, false))
                        .setNegativeButton("Close", null);
                if (items.length == 0) {
                    b.setMessage("No video of this problem yet. Record one, or pick one from the phone: it shows how it's "
                            + "climbed" + (backupKnown() ? ", for you and for everyone who uses the same backup computer." : ".")
                            + (say.isEmpty() ? "" : "\n\n" + say));
                } else {
                    b.setItems(items, (d, w) -> videoMenu(p, boardKey, files.get(w)));
                }
                b.show();
                if (!say.isEmpty() && items.length > 0) toast(say);
            });
        });
    }

    private void videoMenu(final Problem p, final String boardKey, final String name) {
        final boolean own = name.endsWith("_" + videoUser() + ".mp4");
        new AlertDialog.Builder(this)
                .setTitle(videoSaid(name))
                .setItems(own ? new String[]{"Play", "Delete"} : new String[]{"Play"}, (d, w) -> {
                    if (w == 0) {
                        fetchVideo(boardKey, name);
                    } else {
                        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        if (!tool("ai")) {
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
        final AlertDialog wait = new AlertDialog.Builder(this)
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

    // ------------------------------------------------------------------ the add-on game
    // The climbers take turns. Each climbs everything so far and then adds one hold; whoever
    // falls gets a strike, and three strikes is out. The wall shows the problem as it grows.

    private final List<String> addOnHolds = new ArrayList<>(), addOnNames = new ArrayList<>();
    private int[] addOnStrikes = new int[0];
    private int addOnTurn;

    private void askAddOn() {
        final EditText names = new EditText(this);
        names.setSingleLine(true);
        names.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        String me = prefs.getString("userName", "").trim();
        names.setText(prefs.getString("addOnNames", (me.isEmpty() ? "Climber 1" : me) + ", Climber 2"));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), 0);
        TextView how = new TextView(this);
        how.setText("Take turns. Climb everything so far, then tap one new hold on the board to add it. Fall, and you "
                + "get a strike: three and you're out. The first two holds are the start.\n\nWho is climbing? (names with commas)");
        how.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        box.addView(how);
        box.addView(names, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
                .setTitle("\uD83C\uDFAE Add-on")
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
                    startPick(3);
                })
                .setNegativeButton("Cancel", (d, w) -> hideKeyboard())
                .show();
    }

    private void showAddOnBar() {
        if (addOnNames.isEmpty()) return;
        int n = addOnHolds.size();
        StringBuilder t = new StringBuilder("Add-on \u00B7 ").append(n).append(n == 1 ? " hold" : " holds").append("\n");
        t.append(addOnNames.get(addOnTurn)).append(n < 2 ? ": tap a start hold" : ": climb it, then tap a hold to add");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < addOnStrikes.length; i++) {
            if (addOnStrikes[i] > 0) s.append(s.length() == 0 ? "\n" : " \u00B7 ").append(addOnNames.get(i)).append(' ')
                    .append(addOnStrikes[i] >= 3 ? ": out" : addOnStrikes[i] == 1 ? ": 1 fall" : ": " + addOnStrikes[i] + " falls");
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
        if (addOnHolds.size() < 2) {
            addOnQuit();
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage("End the add-on game? Its " + addOnHolds.size() + " holds are lost unless you save it.")
                .setPositiveButton("End it", (d, w) -> addOnQuit())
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
            new AlertDialog.Builder(this)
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
        board.invalidate();
        showModes();
        if (touring || pickShown.holdCount() == 0) return;
        for (Map.Entry<BleLink, String> e : frames(pickShown).entrySet()) e.getKey().send(e.getValue());
    }

    /** Into the editor, to give it a name and a grade. */
    private void addOnSave() {
        if (addOnHolds.size() < 3) {
            toast("It needs at least three holds to be a problem");
            return;
        }
        Problem p = copyOf(pickShown, true);
        p.name = "Add-on " + new java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(new java.util.Date());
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
        new AlertDialog.Builder(this)
                .setTitle("Light test \u00B7 " + boardSaid(setup, Board.gym))
                .setItems(new String[]{"One column after the other", "Every light at once"}, (d, w) -> leaveDraft(() -> {
                    boolean own = false;        // MoonBoard's own LED box is among the boards to light
                    for (BleLink l : messageLinks()) own |= l != linkB;
                    if (w == 1 && own && !lightTestSure) {
                        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
                .setTitle("\uD83C\uDFAE Games")
                .setItems(new String[]{"Add-on \u00B7 take turns adding a hold", "\uD83D\uDCAC Message \u00B7 write on the wall in lights",
                        "\uD83C\uDF89 Party lights"}, (d, w) -> {
                    if (w == 0) leaveDraft(this::askAddOn);
                    else if (w == 1) leaveDraft(this::showMessage);
                    else startParty();
                })
                .show();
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
        return boardOn("2017", false) || boardOn("2019", false) || boardOn(Board.MIXED, false)
                || (!Board.gym && setup != null && (isMixed() || Board.side(setup) == 'B'));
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
        new AlertDialog.Builder(this)
                .setTitle("Set up")
                .setItems(new String[]{"Boards you have", "Buttons to show", "Holds on the wall\u2026", "Missing or broken holds",
                        "Light test: find a dead light", "Sound when you press Begin" + (sound.isEmpty() ? "" : "  \u2713"),
                        "Your name and backup\u2026"}, (d, w) -> {
                    switch (w) {
                        case 0: pickBoardsOwned(); break;
                        case 1: pickTools(); break;
                        case 2: enter(); pickHoldSetBoard(); break;
                        case 3: enter(); startPick(2); break;
                        case 4: enter(); askLightTest(); break;
                        case 5: askBeginSound(); break;
                        default: enter(); showBackup(); break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    /** From the start screen into the app, without the sound. */
    private void enter() {
        welcomed = true;
        closeWelcome();
    }

    private void pickBoardsOwned() {
        final List<String> labels = new ArrayList<>(), keys = new ArrayList<>();
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) {
            labels.add("Home wall \u00B7 " + HOME_LABELS[i] + (Board.side(Board.HOME_SETUPS[i]) == 'B' ? " \u00B7 needs the Pi" : ""));
            keys.add("h:" + Board.HOME_SETUPS[i]);
        }
        labels.add("Home wall \u00B7 Mixed wall (both boards) \u00B7 needs the Pi");
        keys.add("h:" + Board.MIXED);
        for (int i = 0; i < Board.SETUPS.length; i++) {
            labels.add(Board.SETUP_NAMES[i]);
            keys.add("g:" + Board.SETUPS[i]);
        }
        final java.util.Set<String> off = new java.util.HashSet<>(prefs.getStringSet("boardsOff", Collections.<String>emptySet()));
        final boolean[] on = new boolean[keys.size()];
        for (int i = 0; i < on.length; i++) on[i] = !off.contains(keys.get(i));
        new AlertDialog.Builder(this)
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
                    boolean own = officialPending;
                    officialPending = false;
                    if (welcome != null && !own) showSetup();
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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

    private View firstRow() {
        return list != null && list.getChildCount() > 0 && list.isShown() ? list.getChildAt(0) : null;
    }

    private void startTour() {
        if (tour != null || root == null) return;
        prefs.edit().putInt("tourSeen", versionCode()).apply();
        touring = true;
        final Problem was = current;
        final boolean wasPage = showingProblem, wasListOnly = listOnly;
        List<Tour.Step> s = new ArrayList<>();
        if (welcome != null) {
            s.add(new Tour.Step("Welcome to Board Lights! A one-minute tour: the pointer shows each thing and taps it for you. "
                    + "Tap Next to go on, or Skip.", null, null));
            s.add(new Tour.Step("This is the start screen. \"Set up\" is where you choose the boards you have and which buttons "
                    + "you want to see. \"Tutorial\" shows this tour again.", () -> welcome == null ? null : welcome.findViewWithTag("setup"), null));
            s.add(new Tour.Step("Begin opens your wall.", () -> welcome == null ? null : welcome.findViewWithTag("begin"), this::enter));
        } else {
            s.add(new Tour.Step("A one-minute tour: the pointer shows each thing and taps it for you. Tap Next to go on, or Skip.",
                    null, null));
        }
        s.add(new Tour.Step(Board.gym || !piInUse()
                ? "Your board. Tap it to change board. The dot beside it shows whether the light box is connected: tap it to connect."
                : "Your board. Tap it to change board. The dots beside it show whether each light box is connected: "
                + "tap them to connect.", () -> boardButton, () -> {
                    if (pages && showingProblem && !editing) toList();
                }));
        s.add(new Tour.Step("Find a problem: search by name, or open Filters for grade, angle, benchmarks, your sends, "
                + "and \"Find by hold\".", () -> filterButton, null));
        List<String> can = new ArrayList<>();
        can.add("set your own problem with \"+ New\"");
        if (tool("ai")) can.add("let the AI set one");
        if (tool("lists")) can.add("keep lists and circuits");
        if (tool("queue")) can.add("share a queue with your friends");
        if (tool("games")) can.add("play a game");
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
                + "and \u2661 keeps a favourite.", () -> sideCol.isShown() ? sideCol : navBar, null));
        List<String> with = new ArrayList<>();
        if (tool("rest")) with.add("a rest timer shown on the wall");
        if (tool("beta")) with.add("the beta (which hand goes where)");
        if (tool("video")) with.add("videos");
        if (tool("queue")) with.add("the queue");
        if (tool("lists")) with.add("your lists");
        if (tool("ai")) with.add("\"Like\" for a new problem much like it");
        if (!with.isEmpty()) {
            s.add(new Tour.Step("For the open problem: " + android.text.TextUtils.join(", ", with) + ".", () -> toolRow, null));
        }
        s.add(new Tour.Step("\u2302 Home goes back to the start screen, for Set up and this tour. That's it. Have a good session!",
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

    private void addImported(List<Problem> got) {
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
        String where = isMixed() ? "the mixed wall" : Board.setupName(setup);
        if (added == 0) {
            toast(wrongBoard > 0 ? "Those problems are for " + (isMixed() ? "a single board" : "the mixed wall")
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
        toast("Imported " + added + " problems into " + where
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
        new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
                } else if (!n.endsWith(" A") && !n.endsWith(" B")) {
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
        new AlertDialog.Builder(this)
                .setTitle(side == 'B' ? "Which is the right board (B: 2017 + 2019)?"
                        : piInUse() ? "Which is the left board (A: 2024 + 2016)?" : "Which is your board's LED box?")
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
            AlertDialog.Builder b = new AlertDialog.Builder(this)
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
            new AlertDialog.Builder(this)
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
        new AlertDialog.Builder(this)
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
            if (needB && !connB) b.append(b.length() > 0 ? "\n" : "").append("Moonboard B: ").append(statusB);
            if (b.length() > 0) say = b.toString();
        }
        banner.setVisibility(say == null ? View.GONE : View.VISIBLE);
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
