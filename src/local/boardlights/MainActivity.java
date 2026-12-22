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
        welcome = Welcome.build(this, version, () -> {
            welcomed = true;
            closeWelcome();
        });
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
        final String act = String.valueOf(in.getStringExtra("do"));
        final int wait = in.getIntExtra("wait", 2500);
        final Runnable[] go = new Runnable[1];
        go[0] = () -> {
            if (destroyed) return;
            if (loading) {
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
        if (board != null) board.invalidate();      // its pictures may have been let go
        if (!unsynced.isEmpty()) syncSoon(2000);
    }

    /** Out of sight: leave Bluetooth alone, apart from a connection that works. */
    @Override
    protected void onStop() {
        inSight = false;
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
    // twoPane: wide enough for the list and the board side by side (tablets and unfolded
    //          phones on their side, and ordinary phones on their side).
    // phone:   too small for both at once: the list and the problem are separate screens.
    // compact: not much height (a phone on its side): the top of the screen is one row.
    // pages:   the list and the problem each get the whole screen, with a button back to the
    //          list: phones, and upright screens that are nearly square (an unfolded Galaxy
    //          Fold is about 670 to 750 dp wide and 745 to 765 dp high: under the board there
    //          would only be room for two problems). Otherwise such a screen looks like a tablet.

    private boolean phone, compact, twoPane, pages;

    private void measureScreen(Configuration c) {
        int w = testW > 0 ? testW : c.screenWidthDp, h = testH > 0 ? testH : c.screenHeightDp;
        twoPane = w >= 560 && w > h;
        phone = !twoPane && Math.min(w, h) < 520;
        compact = h < 480;
        pages = phone || (!twoPane && h < w * 1.35f);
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
        if (compact && !wideShort) {
            // Not much height: everything on one row.
            top.addView(boardButton, new LinearLayout.LayoutParams(-2, -2));
            top.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
            top.addView(filterButton);
            top.addView(sortButton);
            top.addView(chips);
            top.addView(menu);
            chrome.addView(top);
            searchRow = search;
        } else {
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
        actions.addView(pill("\u2728 AI problem", false, v -> {
            leaveForAi(this::showAi);
        }));
        actions.addView(pill("\uD83C\uDFB2 Random", false, v -> leaveDraft(this::pickRandom)));
        actions.addView(pill("\uD83D\uDCAC Message", false, v -> leaveDraft(this::showMessage)));
        actions.addView(pill("\uD83C\uDF89 Party", false, v -> startParty()));
        actions.addView(pill("Lights off", false, v -> lightsOff()));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(actions);
        actionRow = hs;
        chrome.addView(hs);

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
        countText.setOnClickListener(v -> showFilters());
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
        sideBack = button("\u2630 List", v -> toList());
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
        boardRow.addView(sideCol, new LinearLayout.LayoutParams(dp(176), -1));
        boardCol.addView(boardRow, new LinearLayout.LayoutParams(-1, 0, 1));
        legend = new TextView(this);
        legend.setGravity(Gravity.CENTER_HORIZONTAL);
        legend.setTextColor(INK);
        sideLegend.setTextColor(INK);
        legend.setPadding(0, dp(2), 0, dp(2));
        if (phone || compact) legend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        boardCol.addView(legend);
        // ... or under it.
        LinearLayout nav = row();
        nav.setGravity(Gravity.CENTER);
        backButton = button("\u2630", v -> toList());
        backButton.setContentDescription("Back to the list");
        // On a wide screen there is room to say what the button is.
        if (!phone) backButton.setText("\u2630 List");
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
        showBoardName();
        showLinkStatus();
        showProblem(current);
        updateFilterButton();
    }

    private TextView emptyText;
    private boolean wideShort;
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
        boardButton.setText((Board.gym ? Board.setupName(setup) : "Home \u00B7 " + homeLabel(setup)) + "  \u25BE");
    }

    /** The home wall's boards, then every MoonBoard type for climbing somewhere else. */
    private void pickBoard() {
        final List<String> labels = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        final List<Boolean> gyms = new ArrayList<>();
        for (int i = 0; i < Board.HOME_SETUPS.length; i++) {
            labels.add("Home wall \u00B7 " + HOME_LABELS[i]);
            keys.add(Board.HOME_SETUPS[i]);
            gyms.add(false);
        }
        labels.add("Home wall \u00B7 Mixed wall (both boards)");
        keys.add(Board.MIXED);
        gyms.add(false);
        for (int i = 0; i < Board.SETUPS.length; i++) {
            labels.add(Board.SETUP_NAMES[i]);
            keys.add(Board.SETUPS[i]);
            gyms.add(true);
        }
        int now = -1;
        for (int i = 0; i < keys.size(); i++) if (keys.get(i).equals(setup) && gyms.get(i) == Board.gym) now = i;
        new AlertDialog.Builder(this)
                .setTitle("Which board are you on?")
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
            if (gym && prefs.getString("dev_G", null) == null && hasBluetoothPermissions() && linkG.isBluetoothOn()) {
                pickGymBox(false);
            }
        }
        showLinkStatus();
    }

    // -------------------------------------------------------------------- filters

    private void showFilters() {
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
                .setNeutralButton("Clear", (d, w) -> {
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
        filterButton.setText(isFiltered() ? "Filters \u2022" : "Filters");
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
        stopMessage(false);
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
        return Board.gym ? new BleLink[]{linkG} : new BleLink[]{linkA, linkB};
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
        stopMessage(false);
        main.removeCallbacks(partyTick);
        partyEnd = 0;
        boolean any = false;
        for (BleLink l : links()) any |= l.send("l##");
        toast(any ? "Lights off" : "No board connected");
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
        mm.add(0, 6, 0, Board.gym ? "Let other phones use the board too" : "Share Moonboard A with other phones")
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
            }
            return true;
        });
        m.show();
    }

    private void showHelp() {
        String t = "\u2022 Tap the board name (top left) to choose your board. \"Home wall\" is our two boards; "
                + "the others are for any MoonBoard anywhere: pick its type, then its LED box.\n\n"
                + "\u2022 Tap a problem to see it and light it up. \u25C0 \u25B6 step through the list.\n\n"
                + "\u2022 \u2713 logs a send; \u2661 keeps a favourite. Filters can hide what you've sent.\n\n"
                + "\u2022 + New: tap holds to set your own problem. Each tap changes a hold: start, hand, "
                + "finish, off.\n\n"
                + "\u2022 AI problem: the app sets one for you at the grade and reach you ask for. Change it "
                + "if you like. Save keeps it under Filters, Show, My AI climbs; Another makes a new one.\n\n"
                + "\u2022 Message: writes a word on the board, a letter at a time.\n\n"
                + "\u2022 The dots (A, B) are the LED boxes: green means connected. Tap one to connect.\n\n"
                + "\u2022 Pinch the board to zoom; double-tap to zoom in and out.\n\n"
                + "\u2022 Hold a finger on a problem in the list for more: copy, edit, delete.\n\n"
                + "\u2022 The \u22EE menu has the logbook, new problem lists, backup and the hold sets on your wall.";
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
        if (welcome != null) {
            welcomed = true;
            closeWelcome();
        } else if (messageText != null) {
            stopMessage(true);
        } else if (editing) {
            leaveDraft(() -> { });
        } else if (listOnly) {
            listOnly = false;
            arrangeBody();
        } else if (pages && showingProblem) {
            showingProblem = false;
            arrangeBody();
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
        boolean wall = isMixed();
        boolean onlyBoard = phone && (showingProblem || editing);
        // A phone showing the problem gives the search and the action buttons' room to the board.
        boolean hideTools = onlyBoard || (compact && editing && !wideShort);
        if (searchRow != search) searchRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        actionRow.setVisibility(hideTools ? View.GONE : View.VISIBLE);
        backButton.setVisibility((pages || !twoPane) && !editing ? View.VISIBLE : View.GONE);
        sideBack.setVisibility(!phone && !twoPane && !editing ? View.VISIBLE : View.GONE);
        // Beside the board on a tablet upright showing one board, and on a phone on its side;
        // underneath otherwise.
        boolean side = wideShort ? !wall : !phone && !twoPane && !wall;
        sideCol.setVisibility(side && !editing ? View.VISIBLE : View.GONE);
        navBar.setVisibility(!side && !editing ? View.VISIBLE : View.GONE);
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
        final String filters = setup + "|" + filterSummary() + "|" + q + "|" + show + angle + sort + hideSent;
        final List<Problem> source = new ArrayList<>(mine.size() + (onlyMine ? 0 : builtIn.size()));
        for (Problem p : mine) if (!p.deleted) source.add(p);
        if (!onlyMine) source.addAll(builtIn);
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
                Collections.sort(out, full.thenComparing(c).thenComparing((x, y) -> Integer.compare(y.repeats, x.repeats)));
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
        countText.setText(NumberFormat.getInstance().format(shown.size()) + " problems  \u00B7  " + filterSummary());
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
        hideKeyboard();
        stopMessage(!autoLight);    // the new problem takes the letter's place, or else the old one comes back
        current = p;
        lastIndex = shown.indexOf(p);
        if ((pages && !showingProblem) || listOnly) {
            showingProblem = true;
            listOnly = false;
            arrangeBody();
        }
        showProblem(p);
        if (autoLight) light(p, false);
    }

    /** Colour key matching what the LEDs show for this board. */
    private void updateLegend() {
        boolean wall = isMixed();
        String[] roles = {"start", "hand", "finish"};
        SpannableStringBuilder lg = new SpannableStringBuilder();
        SpannableStringBuilder sl = new SpannableStringBuilder();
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
                if (lg.length() > 0) lg.append("\n");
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
            if (wall) {
                lg.append("\n");
                append(lg, "\u25CF", new ForegroundColorSpan(0xFFEB2828));
                lg.append(" Red = both");
            }
        }
        legend.setText(lg);
        sideLegend.setText(sl);
    }

    private void showProblem(Problem p) {
        updateLegend();
        if (editing) return;
        board.setProblem(p, setup);
        board.setContentDescription(p == null ? "The board" : "The board. Start " + holdNames(p.start)
                + ". Hands " + holdNames(p.moves) + ". Finish " + holdNames(p.end));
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
        append(s, p.name, new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(compact ? 1.2f : 1.4f));
        s.append(compact ? "   " : "\n");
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
        if (p.start.isEmpty() && p.moves.isEmpty() && p.end.isEmpty()) {
            if (userAsked) toast("This problem has no holds");
            return;
        }
        stopMessage(false);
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
            if (!Board.gym && !isMixed()) {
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
        for (List<String> l : java.util.Arrays.asList(c.start, c.moves, c.end)) {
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
        return c;
    }

    // ------------------------------------------------------------- making problems

    private void startEditing(Problem from) {
        stopMessage(true);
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
            draft.start.addAll(st.was.start);
            draft.moves.addAll(st.was.moves);
            draft.end.addAll(st.was.end);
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
        for (List<String> l : java.util.Arrays.asList(draft.start, draft.moves, draft.end)) parts.add(new ArrayList<>(l));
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
                for (int k = 0; k < 3; k++) {
                    List<Maker.Spot> to = k == 0 ? m.start : k == 1 ? m.moves : m.end;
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

    /** off -> start -> hand -> finish -> off */
    private void cycleHold(String h) {
        if (draft == null) return;
        remember(false);
        boolean adding = !draft.start.contains(h) && !draft.moves.contains(h) && !draft.end.contains(h);
        if (adding) {
            String clash = ledClash(h);
            if (clash != null) {
                toast(pretty(h) + " and " + pretty(clash) + " share one LED. It lights red for both.");
            }
        }
        if (draft.start.remove(h)) {
            draft.moves.add(h);
        } else if (draft.moves.remove(h)) {
            draft.end.add(h);
        } else if (!draft.end.remove(h)) {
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
        for (List<String> l : java.util.Arrays.asList(draft.start, draft.moves, draft.end)) {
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
        boolean pair;           // a test: the mixed wall problem is to use both holds of a light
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
        final Spinner target = spinner(AI_TARGET_LABELS, 0);
        if (!Board.gym) {
            int at = isMixed() ? 0 : java.util.Arrays.asList(AI_TARGETS).indexOf(setup);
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
            final String where = Board.gym ? setup : AI_TARGETS[target.getSelectedItemPosition()];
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
        final android.widget.CheckBox feet = new android.widget.CheckBox(this);
        feet.setText("Add foot holds where the feet would have nothing");
        // Off unless asked for: the problems come out easier with them. ("aiFeet" was the old one, on by default.)
        feet.setChecked(prefs.getBoolean("aiFeet2", false));
        p.addView(feet);
        TextView feetNote = new TextView(this);
        feetNote.setText("Up to three, on top of the number of holds above, and only where using one as a hand "
                + "hold wouldn't open an easier way.");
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
                    a.target = Board.gym ? setup : AI_TARGETS[target.getSelectedItemPosition()];
                    a.grade = grade.getSelectedItemPosition();
                    a.angle = angle.getSelectedItemPosition() == 1 ? 25 : 40;
                    a.length = AI_LENGTH_CODES[length.getSelectedItemPosition()];
                    a.temperature = AI_TEMPERATURES[style.getSelectedItemPosition()];
                    a.reach = reach.getProgress() + 1;
                    a.feel = feel.getProgress() - Maker.MAX_FEEL;
                    a.feet = feet.isChecked();
                    prefs.edit().putBoolean("aiFeet2", a.feet).apply();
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

    private void buildAi(final AiParams a) {
        if (a == null) return;
        a.grade = Math.max(0, Math.min(Maker.MAX_GRADE, a.grade));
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
        final Map<String, boolean[]> walls = new HashMap<>();
        for (String s : mix ? Board.HOME_SETUPS : new String[]{a.target}) walls.put(s, wallOf(s));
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
            Problem made = null;
            String note = "", error = null;
            final long t0 = SystemClock.uptimeMillis();
            try {
                holdInfo();
                SetterModel model = setterModel(mix ? "mix" : a.target, a.angle);
                if (model == null) throw new IOException("this board has no benchmark problems to learn from");
                java.util.Set<Long> have = new java.util.HashSet<>();
                for (Problem p : known) if (p.angle == a.angle || mix) have.add(p.key());
                // The benchmarks it learned from: a problem one hold off one of them is no new problem.
                List<java.util.Set<String>> bench = new ArrayList<>();
                for (Problem p : known) {
                    if (!p.benchmark || p.angle != a.angle) continue;
                    java.util.Set<String> h = new java.util.HashSet<>(p.start);
                    h.addAll(p.moves);
                    h.addAll(p.end);
                    bench.add(h);
                }
                List<Maker.Spot> spots = mix ? Maker.mixSpots(walls, a.angle)
                        : Maker.boardSpots(a.target, walls.get(a.target), Board.rows(a.target), a.angle);
                // What to aim for so that it feels like the grade asked for.
                final Maker.Ask q = new Maker.Ask();
                q.aim = Maker.aim(a.grade, a.feel, a.feet, a.angle, a.target);
                q.moveAim = Maker.moveAim(a.grade, a.feel);
                q.angle = a.angle;
                q.length = a.length;
                q.reach = Maker.variedReach(a.reach, rnd);
                // The mixed wall, one problem in four: both holds of one light, which then shows red.
                final boolean pair = mix && (a.pair || rnd.nextInt(4) == 0);
                q.pairs = pair ? 1 : 0;
                // The easier grades: a gaston gets a hold under it for a foot.
                q.gastonFeet = a.grade <= Maker.GASTON_FOOT_TO;
                Maker.Made best = null;
                double bestRank = -1e9;
                float crux = 0, guess = -1;
                String moves = "", red = "";
                List<String> feet = new ArrayList<>(), under = new ArrayList<>();
                for (int round = 0; round < 3 && made == null; round++) {
                    q.temperature = a.temperature + 0.15f * round;
                    for (Maker.Made m : Maker.several(model, aiPool, AI_THREADS, spots, q, mix ? 64 : 48, rnd)) {
                        if (mix && !m.onBothBoards()) continue;        // the mixed wall: always both boards
                        Problem p = problemOf(m, a, mix);
                        if (have.contains(p.key())) continue;          // someone already set this one
                        double k = Maker.rank(m, q);
                        if (nearCopy(p, bench)) k -= 2;                // only if there is nothing else
                        if (pair && !m.sharedLights().isEmpty()) k += 3;   // asked for: before any without
                        if (k > bestRank) {
                            bestRank = k;
                            made = p;
                            best = m;
                        }
                    }
                }
                if (best != null) {
                    crux = best.crux;
                    guess = Maker.felt(best.grade, a.feel, a.feet, a.angle, a.target);
                    moves = best.beta.describe();
                    for (Maker.Spot[] two : best.sharedLights()) {
                        red += (red.isEmpty() ? "Red light = both holds: " : "; ") + two[0].hold.label + " and " + two[1].hold.label;
                    }
                    if (!red.isEmpty()) red += ".\n";
                    if (a.feet) Maker.addFeet(best, spots, 3, rnd);
                    for (Maker.Spot f : best.feet) {
                        made.moves.add(mix ? Board.canonicalToken(f.set + ":" + f.name()) : Board.canonical(f.name()));
                        (best.underGaston.contains(f) ? under : feet).add(f.hold.label);
                    }
                    if (!best.feet.isEmpty()) made.holdsChanged();
                }
                android.util.Log.i("BoardLights", "AI setter took " + (SystemClock.uptimeMillis() - t0) + " ms");
                if (made != null) {
                    // Said when the holds look like quite another grade than the one asked for.
                    String odd = best == null || Math.abs(guess - a.grade) < 1.5f ? ""
                            : " (looks more like " + Grades.FONT[Math.max(0, Math.min(Grades.FONT.length - 1, Math.round(guess)))] + ")";
                    note += String.format(Locale.ROOT, "AI problem \u00B7 %s%s \u00B7 biggest move %.0f cm%s\n%s%s%s%sChange any hold, then Save.",
                            Grades.FONT[a.grade], odd, crux * Maker.HOLE_CM,
                            q.reach == a.reach ? "" : " \u00B7 reach " + q.reach + " this time",
                            moves.isEmpty() ? "" : "Hands: " + moves + ".\n", red,
                            under.isEmpty() ? "" : "Foot under the gaston: " + android.text.TextUtils.join(", ", under) + ". ",
                            feet.isEmpty() ? "" : "For the feet: " + android.text.TextUtils.join(", ", feet) + ". ");
                    android.util.Log.i("BoardLights", "AI feet " + feet);
                }
            } catch (Exception | OutOfMemoryError e) {
                error = "The AI setter couldn't start: " + e.getMessage();
            }
            final Problem result = made;
            final String n = note, err = error;
            main.post(() -> {
                if (destroyed) return;
                wait.dismiss();
                if (gen != aiGeneration) return;
                if (err != null || result == null) {
                    toast(err != null ? err : "Couldn't set a problem with those choices. Try a bigger reach or \"Any number of holds\".");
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
                aiNote = n;
                startEditing(result);
                undo.addAll(earlier);
                undoButton.setEnabled(!undo.isEmpty());
                if (autoLight) light(result, false);
            });
        });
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
        if (req == REQ_IMPORT) {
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
            for (List<String> l : java.util.Arrays.asList(p.start, p.moves, p.end)) {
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
                        } catch (Exception e) {
                            bad = Board.MIXED.equals(k) ? "the mixed wall" : Board.setupName(k);
                            continue;       // one unreadable file mustn't stop the rest
                        }
                        Map<String, List<String>> b = Sync.exchange(base, k, user, o);
                        Map<Long, ProblemStore.Send> s = new HashMap<>();
                        if (b.get("sends") != null) for (String line : b.get("sends")) ProblemStore.parseSend(line, s);
                        Map<Long, Long> f = new HashMap<>();
                        if (b.get("favs") != null) for (String line : b.get("favs")) ProblemStore.parseFav(line, f);
                        // The files are read again and the answer merged into them, holding the
                        // lock: something may have been saved while the backup computer answered.
                        synchronized (ProblemStore.class) {
                            List<Problem> lm = ProblemStore.loadMine(this, k);
                            if (ProblemStore.mergeMine(lm, problemsFrom(b.get("mine")))) ProblemStore.saveMine(this, k, lm);
                            Map<Long, ProblemStore.Send> ls = ProblemStore.loadSends(this, k);
                            if (ProblemStore.mergeSends(ls, s)) ProblemStore.saveSends(this, k, ls);
                            Map<Long, Long> lf = ProblemStore.loadFavs(this, k);
                            if (ProblemStore.mergeFavs(lf, f)) ProblemStore.saveFavs(this, k, lf);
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
        if (!m1 && !m2 && !m3) return;
        if (current != null && current.mine) {
            Problem again = mineById(current.id);
            current = again == null || again.deleted ? null : again;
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
                    setUserName(name.getText().toString().trim(), () -> syncNow(true));
                })
                .setNegativeButton("Close", (d, w) -> {
                    hideKeyboard();
                    prefs.edit().putString("syncUrl", url.getText().toString().trim()).apply();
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
                boolean missingB = prefs.getString("dev_B", null) == null && !connB;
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
            boolean gotB = connB || prefs.getString("dev_B", null) != null;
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
                .setTitle(side == 'A' ? "Which is the left board (A: 2024 + 2016)?" : "Which is the right board (B: 2017 + 2019)?")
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
        new AlertDialog.Builder(this)
                .setTitle("A: " + statusA + "\nB: " + statusB)
                .setItems(new String[]{"Connect again", "Find Moonboard A and B afresh", "Disconnect both"}, (d, w) -> {
                    linkA.disconnect();
                    linkB.disconnect();
                    if (w == 0) {
                        autoConnect();
                    } else if (w == 1) {
                        prefs.edit().remove("dev_A").remove("dev_B").apply();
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
            chips.addView(chipB);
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
