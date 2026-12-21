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
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.io.OutputStream;
import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_LOCATION = 1;
    private static final int REQ_BT_ON = 2;
    private static final int REQ_IMPORT = 3;
    private static final int REQ_EXPORT = 4;

    private static final String[] SETUP_LABELS = {
        "2016 (A)", "2017 (B)", "2019 (B)", "2024 (A)", "Mixed wall"
    };

    private static String setupAt(int pos) {
        return pos < Board.SETUPS.length ? Board.SETUPS[pos] : Board.MIXED;
    }

    private boolean isMixed() {
        return Board.MIXED.equals(setup);
    }

    private static final String[] SHOW = {"All problems", "Benchmarks only", "Not benchmarks", "My problems"};
    private static final String[] ANGLES = {"40° and 25°", "40° only", "25° only"};
    private static final String[] SORTS = {"Most repeats", "Best rated", "Newest", "Grade: easiest first", "Grade: hardest first", "Name"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    /** Moonboard A (left: 2024 + 2016) and Moonboard B (right: 2017 + 2019), connected together. */
    private BleLink linkA, linkB;
    private String statusA = "not connected", statusB = "not connected";
    private boolean connA, connB;

    // Data for the selected setup.
    private String setup;
    private List<Problem> builtIn = new ArrayList<>();
    private List<Problem> mine = new ArrayList<>();
    private List<Problem> shown = new ArrayList<>();
    private int loadGeneration;
    private int filterGeneration;
    private Problem current;
    private Problem draft;          // the problem being made, in edit mode
    private Problem editingOriginal; // set when editing one of my problems

    // Views.
    private Spinner setupSpinner, showSpinner, angleSpinner, fromSpinner, toSpinner, sortSpinner;
    private EditText search;
    private TextView statusText, countText, infoText;
    private Button connectButton, lightButton;
    private CheckBox autoLight;
    private ListView list;
    private ProblemAdapter adapter;
    private BoardView board;
    private LinearLayout listPane, editPane;
    private EditText editName;
    private Spinner editGrade, editAngle;
    private boolean ready; // spinners set up; ignore their first callbacks

    // ------------------------------------------------------------------ life cycle

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        Board.loadHoldSets(this, prefs);
        linkA = new BleLink(this, (t, c) -> onLinkStatus('A', t, c));
        linkB = new BleLink(this, (t, c) -> onLinkStatus('B', t, c));
        linkB.setBigPackets(true);
        // The official box on side A takes one phone at a time, so only hold it while lighting.
        linkA.setRelease(prefs.getBoolean("shareA", true));
        buildUi();
        loadSetup(setupAt(setupSpinner.getSelectedItemPosition()));
        startBluetooth();
        main.postDelayed(rescan, 20000);
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        // Testing aid: "am start ... --ez party true" starts party mode.
        if (intent.getBooleanExtra("party", false)) startParty();
    }

    @Override
    protected void onPause() {
        // Reopen on the same board, filters, sort and search.
        if (ready) saveFilterPrefs();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(rescan);
        linkA.disconnect();
        linkB.disconnect();
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        // Folding or unfolding a phone like the Galaxy Fold switches between the phone
        // and tablet layouts: build the screen again.
        if (isPhoneSize(c) != phone) {
            saveFilterPrefs();
            recreate();
            return;
        }
        arrangeBody();
    }

    /**
     * Phone layout on small screens; tablet layout when the screen is big both ways
     * (tablets, and a Fold opened up, whose inner screen is just under 600 dp on its short side).
     */
    private static boolean isPhoneSize(Configuration c) {
        return Math.min(c.screenWidthDp, c.screenHeightDp) < 520;
    }

    // ------------------------------------------------------------------------- UI

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private LinearLayout root, body;
    private View boardPane, filterPanel;
    private TextView chipA, chipB, filterButton;
    /** Phone: the list and the problem are separate screens. Tablet: side by side or stacked. */
    private boolean phone;
    private boolean showingProblem; // phone only
    private boolean editing;

    private void buildUi() {
        phone = isPhoneSize(getResources().getConfiguration());
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 245, 247));

        // Top bar: board, filters, menu, and one dot per controller.
        LinearLayout top = row();
        setupSpinner = spinner(SETUP_LABELS, prefs.getInt("setup", 3));
        top.addView(setupSpinner, new LinearLayout.LayoutParams(0, -2, 1));
        filterButton = button("Filters", v -> showFilters());
        Button newButton = button("+ New", v -> startEditing(null));
        newButton.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(newButton);
        top.addView(filterButton);
        top.addView(button("Sort", v -> new AlertDialog.Builder(this)
                .setTitle("Sort problems by")
                .setSingleChoiceItems(SORTS, sortSpinner.getSelectedItemPosition(), (d, w) -> {
                    sortSpinner.setSelection(w);
                    // The sort list is in the closed Filters window, which doesn't report changes: re-sort now.
                    saveFilterPrefs();
                    main.removeCallbacks(refilter);
                    main.post(refilter);
                    d.dismiss();
                })
                .show()));
        Button party = button("\uD83C\uDF89 Party", v -> startParty());
        top.addView(party);
        chipA = chip("A");
        chipB = chip("B");
        top.addView(chipA);
        top.addView(chipB);
        top.addView(button("\u22EE", this::showMenu));
        if (phone) {
            // Phones: two rows, so nothing is cut off. Board, A, B and the menu on top;
            // New, Filters, Sort and Party below, sharing the width.
            LinearLayout second = row();
            for (int i = 1; i <= 4; i++) {
                View v = top.getChildAt(1);
                top.removeView(v);
                second.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
            }
            root.addView(top);
            root.addView(second);
        } else {
            root.addView(top);
        }

        // Search row.
        LinearLayout tools = row();
        search = new EditText(this);
        search.setHint("Search name or setter");
        search.setText(prefs.getString("search", ""));
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                main.removeCallbacks(refilter);
                main.postDelayed(refilter, 250);
            }
        });
        tools.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        statusText = new TextView(this);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusText.setPadding(dp(6), 0, dp(4), 0);
        statusText.setOnClickListener(v -> onConnectClick());
        if (!phone) tools.addView(statusText);
        root.addView(tools);
        // Off-screen holders for things now shown elsewhere.
        connectButton = new Button(this);
        autoLight = new CheckBox(this);
        autoLight.setChecked(prefs.getBoolean("auto", true));

        // Filters live in a dialog.
        showSpinner = spinner(SHOW, prefs.getInt("show2", 0));
        angleSpinner = spinner(ANGLES, prefs.getInt("angle", 1));
        fromSpinner = spinner(gradeLabels(), prefs.getInt("from", 0));
        toSpinner = spinner(gradeLabels(), prefs.getInt("to", Grades.FONT.length - 1));
        sortSpinner = spinner(SORTS, prefs.getInt("sort2", 0));
        LinearLayout fp = new LinearLayout(this);
        fp.setOrientation(LinearLayout.VERTICAL);
        fp.setPadding(dp(16), dp(8), dp(16), dp(8));
        fp.addView(label("Show"));
        fp.addView(showSpinner);
        fp.addView(label("Angle"));
        fp.addView(angleSpinner);
        fp.addView(label("Grade from"));
        fp.addView(fromSpinner);
        fp.addView(label("to"));
        fp.addView(toSpinner);
        fp.addView(label("Sort by"));
        fp.addView(sortSpinner);
        Board.standardColors = prefs.getBoolean("standardColors", false);
        CheckBox std = new CheckBox(this);
        std.setText("Standard MoonBoard colours on a single board\n(green start, blue hand, red finish)");
        std.setChecked(Board.standardColors);
        std.setPadding(0, dp(12), 0, dp(4));
        std.setOnCheckedChangeListener((v, on) -> {
            Board.standardColors = on;
            prefs.edit().putBoolean("standardColors", on).apply();
            updateLegend();
            board.invalidate();
            if (current != null && !editing) light(current, false);
        });
        fp.addView(std);
        filterPanel = fp;

        // List.
        listPane = new LinearLayout(this);
        listPane.setOrientation(LinearLayout.VERTICAL);
        countText = new TextView(this);
        countText.setPadding(dp(8), dp(2), dp(8), dp(2));
        countText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        countText.setOnClickListener(v -> showFilters());
        listPane.addView(countText);
        list = new ListView(this);
        list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        list.setFastScrollEnabled(true);
        adapter = new ProblemAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> select(shown.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            onLongPress(shown.get(pos));
            return true;
        });
        listPane.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView empty = new TextView(this);
        empty.setText("No problems here yet.\nTap \"+ New\" to set one: tap holds on the board, name it and save.");
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(24), dp(24), dp(24));
        empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        listPane.addView(empty, new LinearLayout.LayoutParams(-1, -2));
        list.setEmptyView(empty);

        editPane = buildEditPane();

        // Problem: details, board, legend, and buttons to step through the list.
        LinearLayout boardCol = new LinearLayout(this);
        boardCol.setOrientation(LinearLayout.VERTICAL);
        infoText = new TextView(this);
        infoText.setPadding(dp(8), dp(4), dp(8), dp(2));
        infoText.setGravity(Gravity.CENTER_HORIZONTAL);
        boardCol.addView(infoText);
        board = new BoardView(this);
        // Board, with the colour key and buttons beside it (tablet, single board) ...
        LinearLayout boardRow = new LinearLayout(this);
        boardRow.setOrientation(LinearLayout.HORIZONTAL);
        boardRow.addView(board, new LinearLayout.LayoutParams(0, -1, 1));
        sideCol = new LinearLayout(this);
        sideCol.setOrientation(LinearLayout.VERTICAL);
        sideCol.setGravity(Gravity.CENTER_VERTICAL);
        sideCol.setPadding(dp(4), 0, dp(8), 0);
        sideLegend = new TextView(this);
        sideLegend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        sideLegend.setLineSpacing(dp(6), 1f);
        sideLegend.setPadding(dp(4), 0, 0, dp(16));
        sideCol.addView(sideLegend);
        sideCol.addView(button("\u25B2 Prev", v -> step(-1)), new LinearLayout.LayoutParams(-1, -2));
        Button sideLight = button("Light it", v -> light(current, true));
        sideLight.setTypeface(Typeface.DEFAULT_BOLD);
        sideCol.addView(sideLight, new LinearLayout.LayoutParams(-1, dp(72)));
        sideCol.addView(button("Next \u25BC", v -> step(1)), new LinearLayout.LayoutParams(-1, -2));
        boardRow.addView(sideCol, new LinearLayout.LayoutParams(-2, -1));
        boardCol.addView(boardRow, new LinearLayout.LayoutParams(-1, 0, 1));
        legend = new TextView(this);
        legend.setGravity(Gravity.CENTER_HORIZONTAL);
        legend.setPadding(0, dp(2), 0, dp(2));
        if (phone) legend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        boardCol.addView(legend);
        LinearLayout nav = row();
        nav.setGravity(Gravity.CENTER);
        backButton = button("\u2630 List", v -> {
            showingProblem = false;
            arrangeBody();
        });
        nav.addView(backButton);
        nav.addView(button("\u25C0 Prev", v -> step(-1)));
        lightButton = button("Light it", v -> light(current, true));
        nav.addView(lightButton);
        nav.addView(button("Next \u25B6", v -> step(1)));
        navBar = nav;
        boardCol.addView(nav);
        boardPane = boardCol;

        body = new LinearLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        arrangeBody();
        setContentView(root);

        AdapterView.OnItemSelectedListener changed = new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (!ready) return;
                saveFilterPrefs();
                if (p == setupSpinner) {
                    if (editing) {
                        hideKeyboard();
                        draft = null;
                        editingOriginal = null;
                        editing = false;
                        board.setEditing(false, null);
                    }
                    current = null;
                    showingProblem = false;
                    loadSetup(setupAt(pos));
                    arrangeBody();
                    showProblem(null);
                } else {
                    refilter.run();
                }
            }
            public void onNothingSelected(AdapterView<?> p) {}
        };
        for (Spinner s : new Spinner[]{setupSpinner, showSpinner, angleSpinner, fromSpinner, toSpinner, sortSpinner}) {
            s.setOnItemSelectedListener(changed);
        }
        main.post(() -> ready = true);
        showLinkStatus();
        showProblem(null);
    }

    private TextView legend, sideLegend;
    private LinearLayout sideCol;
    private Button backButton;
    private View navBar;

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
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    private void showFilters() {
        detach(filterPanel);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(filterPanel);
        new AlertDialog.Builder(this)
                .setTitle("Filters")
                .setView(sv)
                .setPositiveButton("Done", null)
                .setNeutralButton("Holds on our wall\u2026", (d, w) -> pickHoldSetBoard())
                .setOnDismissListener(d -> detach(filterPanel))
                .show();
    }

    // ------------------------------------------------------------------ party mode
    // Random colours on every LED of both boards for 5 seconds, sent over Bluetooth
    // (so the official box on A joins in), then back to the last problem.
    private static final long PARTY_MS = 5000;
    private long partyEnd;
    private final java.util.Random rnd = new java.util.Random();
    private final Runnable partyTick = this::partyTick;

    private void startParty() {
        partyEnd = android.os.SystemClock.uptimeMillis() + PARTY_MS;
        linkA.wake();
        linkB.wake();
        java.util.Arrays.fill(partyA, -1);
        java.util.Arrays.fill(partyB, -1);
        main.removeCallbacks(partyTick);
        main.post(partyTick);
        Toast.makeText(this, "Party! \uD83C\uDF89", Toast.LENGTH_SHORT).show();
    }

    // Party pattern per board: a colour letter index for each LED, or -1 for off.
    private static final int LEDS = Board.COLS * Board.ROWS;
    private static final long PARTY_STEP_MS = 333;   // 3 changes a second
    private final int[] partyA = new int[LEDS], partyB = new int[LEDS];
    // How many lights each board can have on and still get a new pattern every 250 ms.
    // A's box takes slow, confirmed writes, so it starts low and adjusts itself.
    // One count for both boards, so they look the same; set by the slower board (A).
    private int partyCap = 20;

    private void partyTick() {
        if (android.os.SystemClock.uptimeMillis() < partyEnd) {
            // Both boards change together, with the same number of lights.
            boolean aBusy = linkA.isReady() && !linkA.isIdle();
            boolean bBusy = linkB.isReady() && !linkB.isIdle();
            if (aBusy || bBusy) {
                // A board is still sending: fewer lights next time, and wait for it.
                partyCap = Math.max(6, partyCap * 85 / 100);
            } else {
                partyStep(linkA, 'A', partyA, partyCap);
                partyStep(linkB, 'B', partyB, partyCap);
                // Both kept up: try a few more lights next time.
                partyCap = Math.min(LEDS, partyCap + Math.max(1, partyCap / 20));
            }
            main.postDelayed(partyTick, PARTY_STEP_MS);
        } else {
            restoreAfterParty(linkA, 0);
            restoreAfterParty(linkB, 0);
        }
    }

    /** Change a third of the lights at random and send the board its new pattern. */
    private void partyStep(BleLink l, char side, int[] st, int cap) {
        if (!l.isReady()) {
            l.wake();
            return;
        }
        String letters = side == 'A' ? "SPE" : "SPEUVWXYZ";
        int lit = 0;
        for (int v : st) if (v >= 0) lit++;
        // Exactly a third of the lit lights change, picked at random. Each gets a new
        // colour; if the board isn't full, some move to a new spot instead.
        int[] on = new int[lit];
        int k = 0;
        for (int i = 0; i < LEDS; i++) if (st[i] >= 0) on[k++] = i;
        int change = lit / 3;
        for (int n = 0; n < change; n++) {
            int pick = n + rnd.nextInt(lit - n);
            int i = on[pick];
            on[pick] = on[n];
            on[n] = i;
            if (lit < LEDS && rnd.nextBoolean()) {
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
        StringBuilder b = new StringBuilder("l#");
        for (int i = 0; i < LEDS; i++) {
            if (st[i] < 0) continue;
            if (b.length() > 2) b.append(',');
            b.append(letters.charAt(st[i])).append(i);
        }
        if (l.sendOnce(b.append('#').toString())) {
            android.util.Log.i("BoardLights", "party frame " + side + " lights " + cap);
        }
    }

    /** A random colour different from the old one. */
    private int newColour(int old, int count) {
        int c = rnd.nextInt(count);
        return c == old ? (c + 1) % count : c;
    }

    /** A random LED that is on (lit = true) or off. */
    private int randomLed(int[] st, boolean lit) {
        while (true) {
            int i = rnd.nextInt(LEDS);
            if ((st[i] >= 0) == lit) return i;
        }
    }

    private void restoreAfterParty(BleLink l, int tries) {
        // Let the last pattern finish sending first, so the messages don't mix.
        if (l.isReady() && !l.isIdle() && tries < 60) {
            main.postDelayed(() -> restoreAfterParty(l, tries + 1), 50);
            return;
        }
        l.resendLast();
    }

    /** Choose which board's hold sets to change (the mixed wall has four). */
    private void pickHoldSetBoard() {
        if (!isMixed()) {
            showHoldSets(setup);
            return;
        }
        String[] labels = new String[Board.SETUPS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = SETUP_LABELS[i];
        new AlertDialog.Builder(this)
                .setTitle("Which board's holds?")
                .setItems(labels, (d, w) -> showHoldSets(Board.SETUPS[w]))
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
                .setTitle("Holds on our " + which + " board")
                .setMultiChoiceItems(items, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    java.util.Set<String> off = new java.util.HashSet<>();
                    for (int i = 0; i < items.length; i++) if (!on[i]) off.add(items[i]);
                    Board.setSetsOff(which, off);
                    board.invalidate();
                    main.post(refilter);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showMenu(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "New problem");
        m.getMenu().add(0, 2, 0, "Light on tap").setCheckable(true).setChecked(autoLight.isChecked());
        m.getMenu().add(0, 3, 0, "Boards: connect / disconnect");
        m.getMenu().add(0, 6, 0, "Share Moonboard A with other phones").setCheckable(true)
                .setChecked(prefs.getBoolean("shareA", true));
        m.getMenu().add(0, 4, 0, "Import problems");
        m.getMenu().add(0, 5, 0, "Export my problems");
        m.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: startEditing(null); break;
                case 2:
                    autoLight.setChecked(!autoLight.isChecked());
                    prefs.edit().putBoolean("auto", autoLight.isChecked()).apply();
                    toast(autoLight.isChecked() ? "Tapping a problem lights it" : "Use \"Light it\" to light a problem");
                    break;
                case 3: onConnectClick(); break;
                case 4: pickImport(); break;
                case 5: pickExport(); break;
                case 6:
                    boolean on = !prefs.getBoolean("shareA", true);
                    prefs.edit().putBoolean("shareA", on).apply();
                    linkA.setRelease(on);
                    toast(on ? "Moonboard A is let go a few seconds after each problem lights"
                             : "Moonboard A stays connected to this device");
                    break;
            }
            return true;
        });
        m.show();
    }

    /** Move to the previous or next problem in the list. */
    private void step(int d) {
        if (shown.isEmpty()) return;
        int i = current == null ? -1 : shown.indexOf(current);
        int n = Math.max(0, Math.min(shown.size() - 1, i + d));
        if (i < 0) n = 0;
        select(shown.get(n));
        list.setItemChecked(n, true);
        list.setSelection(Math.max(0, n - 2));
    }

    @Override
    public void onBackPressed() {
        if (editing) {
            stopEditing();
        } else if (phone && showingProblem) {
            showingProblem = false;
            arrangeBody();
        } else {
            super.onBackPressed();
        }
    }

    /**
     * Tablet: list and board side by side in landscape, board above the list in portrait.
     * Phone: the list, or the problem, one screen at a time.
     * Editing: the board with the editor next to it (tablet) or under it (phone).
     */
    private void arrangeBody() {
        // The list only hears about new data while on screen, so refresh it after moving it.
        main.post(() -> {
            adapter.notifyDataSetChanged();
            int i = current == null ? -1 : shown.indexOf(current);
            if (i >= 0) list.setItemChecked(i, true);
        });
        body.removeAllViews();
        detach(listPane);
        detach(editPane);
        detach(boardPane);
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean wall = Board.MIXED.equals(setup);
        backButton.setVisibility(phone && !editing ? View.VISIBLE : View.GONE);
        // Beside the board on a tablet showing one board; underneath for the wide wall and on phones.
        boolean side = !phone && !wall && !landscape;
        sideCol.setVisibility(side && !editing ? View.VISIBLE : View.GONE);
        navBar.setVisibility(!side && !editing ? View.VISIBLE : View.GONE);
        legend.setVisibility(side && !editing ? View.GONE : View.VISIBLE);
        if (phone) {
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
        View other = editing ? scroll(editPane) : listPane;
        body.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (landscape) {
            body.addView(other, new LinearLayout.LayoutParams(0, -1, 1f));
            body.addView(boardPane, new LinearLayout.LayoutParams(0, -1, wall ? 2.2f : 1.1f));
        } else {
            body.addView(boardPane, new LinearLayout.LayoutParams(-1, 0, wall ? 2.8f : 1.8f));
            body.addView(other, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
    }

    private View scroll(View v) {
        detach(v);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        return sv;
    }

    private LinearLayout buildEditPane() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(12), dp(8), dp(12), dp(8));
        TextView help = new TextView(this);
        if (phone) {
            // Phones: short and small, so the board can be bigger. The legend has the colours.
            help.setText("Tap a hold: start \u2192 hand \u2192 finish \u2192 off. Pinch to zoom.");
            help.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        } else help.setText("Tap a hold to add it, tap again to change it: start, hand, finish, then off.\n"
                + "On the wall, blue means the hold above the LED (2024, 2017: circles in the app) and green "
                + "means the hold beside it (2016 to the left, 2019 to the right: squares). Moonboard B "
                + "shows light / full / dark shades for start / hand / finish; Moonboard A can only show "
                + "plain blue or green. If a problem uses both holds of one LED, it lights red.");
        p.addView(help);
        editName = new EditText(this);
        editName.setHint("Problem name");
        editName.setSingleLine(true);
        p.addView(editName);
        LinearLayout r = row();
        r.addView(label("Grade"));
        editGrade = spinner(gradeLabels(), 4);
        r.addView(editGrade);
        r.addView(label("Angle"));
        editAngle = spinner(new String[]{"40°", "25°"}, 0);
        r.addView(editAngle);
        p.addView(r);
        LinearLayout b = row();
        b.addView(button("Save", v -> saveDraft()));
        b.addView(button("Light it", v -> light(draft, true)));
        if (!phone) {
            p.addView(b);
            b = row();
        }
        b.addView(button(phone ? "Clear" : "Clear holds", v -> {
            draft.start.clear();
            draft.moves.clear();
            draft.end.clear();
            board.invalidate();
        }));
        b.addView(button("Cancel", v -> stopEditing()));
        if (phone) {
            // All four buttons on one row, sharing the width.
            for (int i = 0; i < b.getChildCount(); i++)
                b.getChildAt(i).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        }
        p.addView(b);
        return p;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(4), dp(2), dp(4), dp(2));
        return r;
    }

    private View scrollRow(View content) {
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.addView(content);
        return s;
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
        t.setPadding(dp(6), 0, dp(2), 0);
        return t;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private static String[] gradeLabels() {
        String[] out = new String[Grades.FONT.length];
        for (int i = 0; i < out.length; i++) out[i] = Grades.FONT[i] + " (" + Grades.V[i] + ")";
        return out;
    }

    private void saveFilterPrefs() {
        prefs.edit()
                .putInt("setup", setupSpinner.getSelectedItemPosition())
                .putInt("show2", showSpinner.getSelectedItemPosition())
                .putInt("angle", angleSpinner.getSelectedItemPosition())
                .putInt("from", fromSpinner.getSelectedItemPosition())
                .putInt("to", toSpinner.getSelectedItemPosition())
                .putInt("sort2", sortSpinner.getSelectedItemPosition())
                .putString("search", search.getText().toString())
                .apply();
    }

    // ----------------------------------------------------------------------- data

    private void loadSetup(String s) {
        setup = s;
        final int gen = ++loadGeneration;
        builtIn = new ArrayList<>();
        mine = new ArrayList<>();
        shown = new ArrayList<>();
        adapter.notifyDataSetChanged();
        countText.setText("Loading " + s + " problems...");
        worker.execute(() -> {
            List<Problem> b, m;
            String error = null;
            try {
                b = Board.MIXED.equals(s) ? new ArrayList<>() : ProblemStore.loadBuiltIn(this, s);
            } catch (Exception e) {
                b = new ArrayList<>();
                error = "Could not load built-in problems: " + e.getMessage();
            }
            try {
                m = ProblemStore.loadMine(this, s);
            } catch (Exception e) {
                m = new ArrayList<>();
                error = "Could not load your problems: " + e.getMessage();
            }
            final List<Problem> fb = b, fm = m;
            final String err = error;
            main.post(() -> {
                if (gen != loadGeneration) return;
                builtIn = fb;
                mine = fm;
                if (err != null) toast(err);
                refilter.run();
            });
        });
    }

    private final Runnable refilter = this::refilterNow;

    private void refilterNow() {
        final int gen = ++filterGeneration;
        final int show = showSpinner.getSelectedItemPosition();
        final int angle = angleSpinner.getSelectedItemPosition();
        int a = fromSpinner.getSelectedItemPosition(), b = toSpinner.getSelectedItemPosition();
        final int lo = Math.min(a, b), hi = Math.max(a, b);
        final int sort = sortSpinner.getSelectedItemPosition();
        final String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        final List<Problem> source = new ArrayList<>(mine.size() + (show == 3 ? 0 : builtIn.size()));
        source.addAll(mine);
        if (show != 3) source.addAll(builtIn);
        final boolean allGrades = lo == 0 && hi == Grades.FONT.length - 1;
        final String climbSetup = setup;
        worker.execute(() -> {
            List<Problem> out = new ArrayList<>();
            for (Problem p : source) {
                if (gen != filterGeneration) return;
                if (show == 1 && !p.benchmark) continue;
                if (show == 2 && p.benchmark) continue;
                // Only problems our holds can do.
                if (!p.mine && !Board.canClimb(p, climbSetup)) continue;
                // Your own problems always show, whatever the angle filter.
                if (!p.mine && angle == 1 && p.angle == 25) continue;
                if (!p.mine && angle == 2 && p.angle != 25) continue;
                if (!allGrades) {
                    int r = p.gradeRank();
                    if (r < lo || r > hi) continue;
                }
                if (!q.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(q)
                        && (p.setter == null || !p.setter.toLowerCase(Locale.ROOT).contains(q))) continue;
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
            // My problems first, then benchmarks, then the chosen order.
            Comparator<Problem> full = (x, y) -> {
                if (x.mine != y.mine) return x.mine ? -1 : 1;
                return 0;
            };
            Collections.sort(out, full.thenComparing(c).thenComparing((x, y) -> Integer.compare(y.repeats, x.repeats)));
            main.post(() -> {
                if (gen != filterGeneration) return;
                shown = out;
                adapter.notifyDataSetChanged();
                list.clearChoices();
                int idx = current == null ? -1 : shown.indexOf(current);
                if (idx >= 0) list.setItemChecked(idx, true);
                countText.setText(NumberFormat.getInstance().format(shown.size()) + " problems  \u00B7  "
                        + filterSummary());
                filterButton.setText(isFiltered() ? "Filters \u2022" : "Filters");
            });
        });
    }

    // ----------------------------------------------------------------- selection

    private String filterSummary() {
        int a = fromSpinner.getSelectedItemPosition(), b = toSpinner.getSelectedItemPosition();
        String grades = a == 0 && b == Grades.FONT.length - 1 ? "all grades"
                : Grades.FONT[Math.min(a, b)] + "\u2013" + Grades.FONT[Math.max(a, b)];
        return SHOW[showSpinner.getSelectedItemPosition()] + " \u00B7 " + ANGLES[angleSpinner.getSelectedItemPosition()]
                + " \u00B7 " + grades + " \u00B7 " + SORTS[sortSpinner.getSelectedItemPosition()];
    }

    private boolean isFiltered() {
        return showSpinner.getSelectedItemPosition() != 0 || angleSpinner.getSelectedItemPosition() != 0
                || fromSpinner.getSelectedItemPosition() != 0 || toSpinner.getSelectedItemPosition() != Grades.FONT.length - 1;
    }

    private void select(Problem p) {
        current = p;
        if (phone && !showingProblem) {
            showingProblem = true;
            arrangeBody();
        }
        showProblem(p);
        if (autoLight.isChecked()) light(p, false);
    }

    /** Colour key matching what the LEDs show for this board. */
    private void updateLegend() {
        boolean wall = isMixed();
        String[] roles = {"start", "hand", "finish"};
        SpannableStringBuilder lg = new SpannableStringBuilder();
        SpannableStringBuilder sl = new SpannableStringBuilder();
        if (!wall && Board.standardColors) {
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
                if (set == null) continue;
                boolean above = Board.isAbove(set);
                String what = phone ? (above ? "Blue = above" : wall ? "Green = beside" : "Green = "
                        + (Board.side(set) == 'A' ? "left" : "right"))
                        : above ? "Blue = hold above" : wall ? "Green = hold beside (2016 left, 2019 right)"
                        : "Green = hold to the " + (Board.side(set) == 'A' ? "left" : "right");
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
                lg.append(phone ? " Red = both" : " Red = both holds (above and beside) are used");
            }
            if (!phone) lg.append("\nMoonboard A lights plain blue / green; B shows the shades.");
        }
        legend.setText(lg);
        sideLegend.setText(sl);
    }

    private void showProblem(Problem p) {
        updateLegend();
        board.setProblem(p, setup);
        if (p == null) {
            infoText.setText("Pick a problem");
            return;
        }
        SpannableStringBuilder s = new SpannableStringBuilder();
        append(s, p.name, new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(1.4f));
        s.append("\n");
        append(s, Grades.label(p.grade), new StyleSpan(Typeface.BOLD), new RelativeSizeSpan(1.2f),
                new ForegroundColorSpan(Color.rgb(170, 60, 0)));
        if (p.stars > 0) {
            s.append("   ");
            append(s, p.starText(), new RelativeSizeSpan(1.2f), new ForegroundColorSpan(Color.rgb(230, 160, 0)));
            s.append(String.format(Locale.ROOT, " %.1f", p.stars));
        }
        if (p.benchmark) {
            s.append("   ");
            append(s, " BENCHMARK ", new StyleSpan(Typeface.BOLD),
                    new android.text.style.BackgroundColorSpan(Color.rgb(255, 205, 0)));
        }
        s.append("\n");
        if (p.angle > 0) s.append(String.valueOf(p.angle)).append("°");
        if (p.repeats > 0) s.append("  ·  ").append(NumberFormat.getInstance().format(p.repeats)).append(" repeats");
        if (p.setter != null && !p.setter.isEmpty()) s.append("  ·  set by ").append(p.setter);
        if (p.mine) s.append("  ·  mine");
        infoText.setText(s);
    }

    private static void append(SpannableStringBuilder s, String text, Object... spans) {
        int start = s.length();
        s.append(text);
        for (Object o : spans) s.setSpan(o, start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private void light(Problem p, boolean userAsked) {
        if (p == null) {
            if (userAsked) toast("Pick a problem first");
            return;
        }
        if (p.start.isEmpty() && p.moves.isEmpty() && p.end.isEmpty()) {
            if (userAsked) toast("This problem has no holds");
            return;
        }
        if (isMixed()) {
            // Each controller gets its own side's holds; a side with none is cleared.
            boolean a = linkA.send(p.ledMessage('A', setup));
            boolean b = linkB.send(p.ledMessage('B', setup));
            if (userAsked && (!a && p.usesSide('A', setup) || !b && p.usesSide('B', setup))) {
                toast("Not connected to " + (!a ? "Moonboard A" : "Moonboard B") + " yet");
            }
            return;
        }
        char side = Board.side(setup);
        if (!link(side).send(p.ledMessage(side, setup)) && userAsked) {
            toast("Not connected to Moonboard " + side + " yet");
        }
    }

    private void onLongPress(Problem p) {
        if (!p.mine) {
            new AlertDialog.Builder(this)
                    .setTitle(p.name)
                    .setItems(new String[]{"Copy into a new problem of mine", "Copy onto the mixed wall"}, (d, w) -> {
                        if (w == 0) startEditing(copyOf(p, false));
                        else copyToWall(p);
                    })
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(p.name)
                .setItems(new String[]{"Edit", "Delete"}, (d, which) -> {
                    if (which == 0) {
                        editingOriginal = p;
                        startEditing(copyOf(p, true));
                    } else {
                        confirmDelete(p);
                    }
                })
                .show();
    }

    /** Save a copy of a problem as a mixed-wall problem, its holds tagged with this set. */
    private void copyToWall(Problem p) {
        Problem c = copyOf(p, false);
        for (List<String> l : java.util.Arrays.asList(c.start, c.moves, c.end)) {
            for (int i = 0; i < l.size(); i++) l.set(i, Board.canonicalToken(setup + ":" + l.get(i)));
        }
        c.setter = "";
        c.date = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        try {
            List<Problem> wall = ProblemStore.loadMine(this, Board.MIXED);
            wall.add(0, c);
            ProblemStore.saveMine(this, Board.MIXED, wall);
            toast("Copied to the mixed wall as \"" + c.name + "\". Long-press it there to edit.");
        } catch (Exception e) {
            toast("Could not copy: " + e.getMessage());
        }
    }

    private void confirmDelete(Problem p) {
        new AlertDialog.Builder(this)
                .setMessage("Delete \"" + p.name + "\"? This can't be undone.")
                .setPositiveButton("Delete", (d, w) -> {
                    mine.remove(p);
                    persistMine();
                    if (current == p) {
                        current = null;
                        showProblem(null);
                    }
                    refilterNow();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static Problem copyOf(Problem p, boolean keepName) {
        Problem c = new Problem();
        c.name = keepName ? p.name : p.name + " (copy)";
        c.grade = p.grade;
        c.setter = keepName ? p.setter : "";
        c.angle = p.angle;
        c.date = p.date;
        c.mine = true;
        c.start.addAll(p.start);
        c.moves.addAll(p.moves);
        c.end.addAll(p.end);
        return c;
    }

    // ------------------------------------------------------------- making problems

    private void startEditing(Problem from) {
        if (from == null) {
            editingOriginal = null;
            from = new Problem();
            from.name = "";
            from.grade = "6B+";
            from.setter = "";
            from.angle = 40;
            from.mine = true;
        }
        draft = from;
        editName.setText(draft.name);
        int g = Grades.rank(draft.grade);
        editGrade.setSelection(g < 0 ? 4 : g);
        editAngle.setSelection(draft.angle == 25 ? 1 : 0);
        editing = true;
        arrangeBody();
        infoText.setText(editingOriginal != null ? "Editing your problem" : "New problem");
        board.setProblem(draft, setup);
        board.setEditing(true, this::cycleHold);
    }

    /** off -> start -> hand -> finish -> off */
    private void cycleHold(String h) {
        boolean adding = !draft.start.contains(h) && !draft.moves.contains(h) && !draft.end.contains(h);
        if (adding) {
            String clash = ledClash(h);
            if (clash != null) {
                toast(pretty(h) + " and " + pretty(clash)
                        + " share one LED. It lights red for both.");
            }
        }
        if (draft.start.remove(h)) {
            draft.moves.add(h);
        } else if (draft.moves.remove(h)) {
            draft.end.add(h);
        } else if (!draft.end.remove(h)) {
            draft.start.add(h);
        }
        board.invalidate();
    }

    /** Another hold in the draft lighting the same LED, or null. */
    private String ledClash(String h) {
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

    private void saveDraft() {
        String name = editName.getText().toString().trim();
        if (name.isEmpty()) {
            toast("Give it a name");
            return;
        }
        if (draft.start.isEmpty() || draft.end.isEmpty()) {
            toast("It needs at least one start hold and one finish hold");
            return;
        }
        draft.name = name;
        draft.grade = Grades.FONT[editGrade.getSelectedItemPosition()];
        draft.angle = editAngle.getSelectedItemPosition() == 1 ? 25 : 40;
        draft.mine = true;
        if (draft.date == null || draft.date.isEmpty() || editingOriginal == null) {
            draft.date = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date());
        }
        if (editingOriginal != null) {
            int i = mine.indexOf(editingOriginal);
            if (i >= 0) mine.set(i, draft); else mine.add(0, draft);
        } else {
            mine.add(0, draft);
        }
        persistMine();
        Problem saved = draft;
        stopEditing();
        current = saved;
        showProblem(saved);
        refilterNow();
        toast("Saved");
    }

    private void stopEditing() {
        hideKeyboard();
        draft = null;
        editingOriginal = null;
        board.setEditing(false, null);
        editing = false;
        arrangeBody();
        showProblem(current);
    }

    private void persistMine() {
        try {
            ProblemStore.saveMine(this, setup, mine);
        } catch (Exception e) {
            toast("Could not save: " + e.getMessage());
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ---------------------------------------------------------- import / export

    private void pickImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    private void pickExport() {
        if (mine.isEmpty()) {
            toast("You have no problems of your own on this board yet");
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/tab-separated-values");
        i.putExtra(Intent.EXTRA_TITLE, "my_problems_" + setup + ".tsv");
        startActivityForResult(i, REQ_EXPORT);
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_BT_ON) {
            if (result == RESULT_OK) autoConnect();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (req == REQ_IMPORT) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                List<Problem> got = ProblemStore.read(in, true);
                if (got.isEmpty()) {
                    toast("No problems found in that file");
                    return;
                }
                mine.addAll(0, got);
                persistMine();
                refilterNow();
                toast("Imported " + got.size() + " problems into " + SETUP_LABELS[setupSpinner.getSelectedItemPosition()]);
            } catch (Exception e) {
                toast("Import failed: " + e.getMessage());
            }
        } else if (req == REQ_EXPORT) {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                ProblemStore.write(out, mine);
                toast("Exported " + mine.size() + " problems");
            } catch (Exception e) {
                toast("Export failed: " + e.getMessage());
            }
        }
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
        return side == 'A' ? linkA : linkB;
    }

    private void startBluetooth() {
        if (!hasBluetoothPermissions()) {
            requestPermissions(bluetoothPermissions(), REQ_LOCATION);
            return;
        }
        if (!linkA.isBluetoothOn()) {
            startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT_ON);
            return;
        }
        autoConnect();
    }

    /** Reconnect to the saved controllers; look for any side not known yet. */
    private void autoConnect() {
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

    /** Every 20 s, look again for a side with no controller yet (e.g. a phone was holding it). */
    private final Runnable rescan = new Runnable() {
        public void run() {
            boolean missingA = prefs.getString("dev_A", null) == null && !connA;
            boolean missingB = prefs.getString("dev_B", null) == null && !connB;
            if ((missingA || missingB) && hasBluetoothPermissions() && linkA.isBluetoothOn()) {
                findControllers(false);
            }
            main.postDelayed(this, 20000);
        }
    };

    /** Scan and give each side a controller: by name ("...A" / "...B"), or by asking. */
    private void findControllers(boolean askForUnknown) {
        statusText.setText("Looking for Moonboard A and B...");
        linkA.scan((devices, names) -> {
            List<BluetoothDevice> others = new ArrayList<>();
            List<String> otherNames = new ArrayList<>();
            boolean gotA = connA, gotB = connB;
            for (int i = 0; i < devices.size(); i++) {
                String n = names.get(i).trim().toUpperCase(Locale.ROOT);
                if (!gotA && n.endsWith(" A")) {
                    assign('A', devices.get(i), names.get(i));
                    gotA = true;
                } else if (!gotB && n.endsWith(" B")) {
                    assign('B', devices.get(i), names.get(i));
                    gotB = true;
                } else {
                    others.add(devices.get(i));
                    otherNames.add(names.get(i));
                }
            }
            if (!gotA && askForUnknown && !others.isEmpty()) {
                askSide('A', others, otherNames, gotB);
            } else if (!gotB && askForUnknown && !others.isEmpty()) {
                askSide('B', others, otherNames, true);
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
        prefs.edit().putString("dev_" + side, d.getAddress()).putString("devName_" + side, name).apply();
        link(side).connect(d, name);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req != REQ_LOCATION) return;
        if (hasBluetoothPermissions()) {
            startBluetooth();
        } else {
            statusText.setText(android.os.Build.VERSION.SDK_INT >= 31
                    ? "Allow \"Nearby devices\" so the app can find the board"
                    : "Android needs the location permission to find Bluetooth boards");
        }
    }

    private void onConnectClick() {
        if (!hasBluetoothPermissions() || !linkA.isBluetoothOn()) {
            startBluetooth();
            return;
        }
        new AlertDialog.Builder(this)
                .setItems(new String[]{"Find Moonboard A and B again", "Disconnect both"}, (d, w) -> {
                    linkA.disconnect();
                    linkB.disconnect();
                    if (w == 0) {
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
        } else {
            statusB = text;
            connB = isConnected;
        }
        showLinkStatus();
    }

    private android.graphics.drawable.Drawable dot(int color) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private void showLinkStatus() {
        statusText.setText("A: " + statusA + "\nB: " + statusB);
        statusText.setTextColor(connA && connB ? Color.rgb(0, 140, 60) : Color.DKGRAY);
        chipA.setBackground(dot(connA ? Color.rgb(0, 160, 70) : Color.rgb(170, 170, 175)));
        chipB.setBackground(dot(connB ? Color.rgb(0, 160, 70) : Color.rgb(170, 170, 175)));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------- list rows

    private class ProblemAdapter extends BaseAdapter {
        private final NumberFormat nf = NumberFormat.getInstance();
        private int activatedBg = -1;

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
                t.setPadding(dp(10), dp(8), dp(10), dp(8));
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                if (activatedBg == -1) {
                    TypedValue tv = new TypedValue();
                    getTheme().resolveAttribute(android.R.attr.activatedBackgroundIndicator, tv, true);
                    activatedBg = tv.resourceId;
                }
                if (activatedBg != 0) t.setBackgroundResource(activatedBg);
            }
            Problem p = shown.get(i);
            SpannableStringBuilder s = new SpannableStringBuilder();
            append(s, p.name, new StyleSpan(Typeface.BOLD));
            s.append("   ");
            append(s, Grades.label(p.grade), new ForegroundColorSpan(Color.rgb(170, 60, 0)));
            if (p.stars > 0) {
                s.append("  ");
                append(s, p.starText(), new ForegroundColorSpan(Color.rgb(230, 160, 0)));
            }
            if (p.benchmark) {
                s.append("  ");
                append(s, " B ", new StyleSpan(Typeface.BOLD),
                        new android.text.style.BackgroundColorSpan(Color.rgb(255, 205, 0)));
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
