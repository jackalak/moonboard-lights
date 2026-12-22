package local.boardlights;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Talks to a MoonBoard LED box (the official ones, and the Pi's "Moonboard B") the way the
 * MoonBoard app does: text written to the box's serial characteristic in 20-byte pieces.
 * No pairing.
 */
public class BleLink {
    public interface Listener {
        void onStatus(String text, boolean connected);
    }

    /** What a scan found: controllers and their names, in the same order. */
    public interface ScanDone {
        void onScanDone(List<BluetoothDevice> devices, List<String> names);
    }

    static final UUID UART = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e");
    static final UUID RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e");
    /** Original MoonBoard LED boxes (RedBearLab BLE module). */
    static final UUID REDBEAR = UUID.fromString("713d0000-503e-4c75-ba94-3148f18d941e");
    static final UUID REDBEAR_WRITE = UUID.fromString("713d0003-503e-4c75-ba94-3148f18d941e");
    /** A third legacy controller profile used by the official app. */
    static final UUID LEGACY3 = UUID.fromString("2c9285bc-dfd0-4fd8-a13d-393660f8a060");
    static final UUID LEGACY3_WRITE = UUID.fromString("5b2bf25f-9a69-4a5a-8788-6f3ddcb97fc4");
    /** Service and write characteristic pairs, tried in this order. */
    static final UUID[][] PROFILES = {{UART, RX}, {REDBEAR, REDBEAR_WRITE}, {LEGACY3, LEGACY3_WRITE}};
    private static final int CHUNK = 20;
    // Piece size: 20 like the official app; bigger for the Pi once the link allows it.
    private int chunk = CHUNK;
    private boolean bigPackets;

    /** Ask for bigger pieces (the Pi handles them; the official box may not). */
    public void setBigPackets(boolean on) {
        bigPackets = on;
    }
    private static final long SCAN_MS = 4000;

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BluetoothAdapter adapter;

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx;
    private BluetoothDevice device;
    private String deviceName = "";
    private boolean wantConnected;
    private boolean ready;
    private boolean scanning;
    private boolean writing;
    private int retries;
    /** Let go of the controller a few seconds after lighting (for boxes that take one phone). */
    private boolean release;
    private boolean standby;
    private static final long RELEASE_MS = 4000;
    private final Runnable releaseNow = this::releaseIfIdle;

    private void releaseIfIdle() {
        if (release && ready && queue.isEmpty() && !writing) {
            wantConnected = false;
            closeGatt();
            standby = true;
            status("Ready (free for other phones)", true);
        }
    }

    public void setRelease(boolean on) {
        release = on;
    }
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private String lastMessage;
    private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
    private final Map<String, String> foundNames = new LinkedHashMap<>();
    private final Map<String, Integer> foundRssi = new java.util.HashMap<>();
    private boolean scanAll;
    private int writeFails;
    private final Runnable writeStuck = () -> {
        // The box never confirmed a piece: carry on rather than hang for good.
        if (writing) {
            writing = false;
            pump();
        }
    };

    /** Signal strength of a controller in the last scan (dBm; higher is nearer), or -999. */
    public int rssi(String address) {
        Integer r = foundRssi.get(address);
        return r == null ? -999 : r;
    }

    public BleLink(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
        BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm == null ? null : bm.getAdapter();
    }

    public boolean isBluetoothOn() {
        return adapter != null && adapter.isEnabled();
    }

    public boolean isReady() {
        return ready && rx != null;
    }

    public String deviceAddress() {
        return device == null ? null : device.getAddress();
    }

    public String deviceName() {
        return deviceName;
    }

    /** Connected, connecting, or let go for other phones but ready to light. */
    public boolean isSet() {
        return device != null && (wantConnected || standby);
    }

    /** Forget the problem to relight after a reconnect. */
    public void forgetLast() {
        lastMessage = null;
    }

    // ---------------------------------------------------------------- scanning

    /** Look for boards for a few seconds; connect to the one found, or ask if there are several. */
    private ScanDone scanDone;

    /** Look for MoonBoard controllers for a few seconds and report them all, nearest first. */
    public void scan(ScanDone done) {
        scan(done, false);
    }

    /**
     * @param everything report every named Bluetooth device, for a box that doesn't say it's a MoonBoard
     */
    public void scan(ScanDone done, boolean everything) {
        if (scanning) {
            // One scan at a time: this caller gets the results of the scan under way.
            if (done != null) this.scanDone = done;
            return;
        }
        this.scanDone = done;
        scanAll = everything;
        if (!isBluetoothOn()) {
            status("Bluetooth is off", false);
            return;
        }
        BluetoothLeScanner s = adapter.getBluetoothLeScanner();
        if (s == null) return;
        found.clear();
        foundNames.clear();
        foundRssi.clear();
        scanning = true;
        if (!ready) status("Looking for boards...", false);
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        // Filtered, so Android keeps scanning while the screen is off.
        List<android.bluetooth.le.ScanFilter> filters = new ArrayList<>();
        for (UUID[] prof : PROFILES) {
            filters.add(new android.bluetooth.le.ScanFilter.Builder().setServiceUuid(new ParcelUuid(prof[0])).build());
        }
        for (String n : new String[]{"MoonBoard A", "Moonboard A", "MoonBoard B", "Moonboard B", "MoonBoard", "Moonboard"}) {
            filters.add(new android.bluetooth.le.ScanFilter.Builder().setDeviceName(n).build());
        }
        android.util.Log.i("BoardLights", "scan start");
        try {
            s.startScan(everything ? null : filters, settings, scanCallback);
        } catch (RuntimeException e) {
            // Permission taken away, or Bluetooth switched off this instant.
            scanning = false;
            status("Can't scan for boards (check the Nearby devices permission)", ready);
            return;
        }
        main.postDelayed(this::finishScan, SCAN_MS);
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult r) {
            ScanRecord rec = r.getScanRecord();
            String advName = rec == null ? null : rec.getDeviceName();
            final String name = advName != null ? advName : r.getDevice().getName();
            boolean uart = false;
            if (rec != null && rec.getServiceUuids() != null) {
                for (UUID[] prof : PROFILES) {
                    if (rec.getServiceUuids().contains(new ParcelUuid(prof[0]))) uart = true;
                }
            }
            boolean moon = name != null && name.toLowerCase(java.util.Locale.ROOT).contains("moonboard");
            if (!moon && !uart && !(scanAll && name != null)) return;
            String addr = r.getDevice().getAddress();
            String shown = name != null ? name : addr;
            final int rssi = r.getRssi();
            main.post(() -> {
                if (!found.containsKey(addr)) android.util.Log.i("BoardLights", "found " + name + " " + addr);
                found.put(addr, r.getDevice());
                Integer old = foundRssi.get(addr);
                if (old == null || rssi > old) foundRssi.put(addr, rssi);
                if (name != null || !foundNames.containsKey(addr)) foundNames.put(addr, shown);
            });
        }

        @Override
        public void onScanFailed(int errorCode) {
            main.post(() -> {
                scanning = false;
                status("Scan failed (" + errorCode + "). Turn Bluetooth off and on.", ready);
            });
        }
    };

    private void finishScan() {
        if (!scanning) return;
        scanning = false;
        BluetoothLeScanner s = adapter.getBluetoothLeScanner();
        if (s != null) {
            try {
                s.stopScan(scanCallback);
            } catch (IllegalStateException ignored) {
                // Bluetooth was switched off meanwhile.
            }
        }
        ScanDone done = scanDone;
        scanDone = null;
        if (done == null) return;
        // Nearest (strongest signal) first.
        List<String> order = new ArrayList<>(found.keySet());
        java.util.Collections.sort(order, (a, b) -> rssi(b) - rssi(a));
        List<BluetoothDevice> devices = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String addr : order) {
            devices.add(found.get(addr));
            String n = foundNames.get(addr);
            names.add(n == null ? addr : n);
        }
        done.onScanDone(devices, names);
    }

    // -------------------------------------------------------------- connecting

    /** Connect straight to a board we know, without scanning. */
    public void connect(String address, String name) {
        if (!isBluetoothOn() || address == null) return;
        try {
            connect(adapter.getRemoteDevice(address), name);
        } catch (IllegalArgumentException e) {
            status("Bad controller address", false);
        }
    }

    public void connect(BluetoothDevice d, String name) {
        closeGatt();
        standby = false;
        device = d;
        deviceName = name == null ? d.getAddress() : name;
        wantConnected = true;
        retries = 0;
        openGatt();
    }

    private void openGatt() {
        status("Connecting to " + deviceName + "...", false);
        try {
            gatt = device.connectGatt(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
        } catch (RuntimeException e) {
            gatt = null;
        }
        if (gatt == null) status("Can't connect to " + deviceName, false);
    }

    public void disconnect() {
        wantConnected = false;
        standby = false;
        closeGatt();
        status("Not connected", false);
    }

    private void closeGatt() {
        ready = false;
        writing = false;
        writeFails = 0;
        main.removeCallbacks(writeStuck);
        main.removeCallbacks(finishSetup);
        queue.clear();
        pending = null;
        rx = null;
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (RuntimeException e) {
                // Bluetooth went away under us; nothing left to close.
            }
            gatt = null;
        }
    }

    /** Stop everything (the screen is going away). */
    public void shutdown() {
        wantConnected = false;
        standby = false;
        main.removeCallbacksAndMessages(null);
        if (scanning) {
            scanning = false;
            try {
                BluetoothLeScanner s = adapter.getBluetoothLeScanner();
                if (s != null) s.stopScan(scanCallback);
            } catch (RuntimeException ignored) {
                // Bluetooth is off
            }
        }
        closeGatt();
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int st, int newState) {
            main.post(() -> {
                if (g != gatt) return;
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    status("Connected, setting up...", false);
                    g.discoverServices();
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    closeGatt();
                    if (wantConnected && release && retries >= 2) {
                        wantConnected = false;
                        standby = true;
                        status("Busy: another phone may be connected", false);
                    } else if (wantConnected) {
                        retries++;
                        status("Lost " + deviceName + ", reconnecting...", false);
                        main.postDelayed(() -> {
                            if (wantConnected && gatt == null) openGatt();
                        }, Math.min(10000, 1000L * retries));
                    } else {
                        status("Not connected", false);
                    }
                }
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int st) {
            main.post(() -> {
                if (g != gatt) return;
                BluetoothGattCharacteristic c = null;
                for (UUID[] prof : PROFILES) {
                    BluetoothGattService svc = g.getService(prof[0]);
                    if (svc != null) c = svc.getCharacteristic(prof[1]);
                    if (c != null) break;
                }
                if (c == null) {
                    status(deviceName + " is not a MoonBoard LED box", false);
                    wantConnected = false;
                    closeGatt();
                    return;
                }
                // Like the official app: without response when the controller allows it.
                boolean noResponse = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
                c.setWriteType(noResponse ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                        : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                rx = c;
                chunk = CHUNK;
                // Fastest connection: quicker lighting, and party mode flashes faster.
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                if (bigPackets && g.requestMtu(247)) {
                    main.postDelayed(finishSetup, 2000);   // in case the answer never comes
                } else {
                    finishSetup.run();
                }
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int st) {
            main.post(() -> {
                if (g != gatt) return;
                if (st == BluetoothGatt.GATT_SUCCESS && mtu > 23) chunk = Math.min(mtu - 3, 240);
                android.util.Log.i("BoardLights", deviceName + " MTU " + mtu + ", pieces of " + chunk);
                finishSetup.run();
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            // Short gap between pieces, as the official app leaves.
            main.postDelayed(() -> {
                if (g != gatt) return;
                main.removeCallbacks(writeStuck);
                writing = false;
                pump();
            }, 5);
        }
    };

    private final Runnable finishSetup = this::finishSetupNow;

    private void finishSetupNow() {
        main.removeCallbacks(finishSetup);
        if (ready || rx == null || gatt == null) return;
        ready = true;
        retries = 0;
        status("Connected to " + deviceName, true);
        // Relight the last problem after a reconnect.
        if (lastMessage != null) send(lastMessage);
        else if (release) main.postDelayed(releaseNow, RELEASE_MS);
    }

    // ----------------------------------------------------------------- sending

    /** Send one problem message; a newer message replaces anything not yet sent. */
    public boolean send(String message) {
        lastMessage = message;
        if (!ready || rx == null) {
            if (standby && device != null) {
                // Connect just for this; the message goes out once set up.
                standby = false;
                wantConnected = true;
                retries = 0;
                closeGatt();
                openGatt();
                return true;
            }
            return false;
        }
        transmit(message);
        return true;
    }

    /** Ready, and nothing still being sent. */
    public boolean isIdle() {
        return isReady() && !writing && queue.isEmpty() && pending == null;
    }

    /** If let go for other phones, connect again. */
    public void wake() {
        if (!isReady() && standby && device != null) {
            standby = false;
            wantConnected = true;
            retries = 0;
            closeGatt();
            openGatt();
        }
    }

    /** Send a one-off message (party mode) without replacing the problem to come back to. */
    public boolean sendOnce(String message) {
        if (!isReady()) {
            wake();
            return false;
        }
        if (!isIdle()) return false;
        transmit(message);
        return true;
    }

    /** Light the last problem again, or clear the board if there wasn't one. */
    public void resendLast() {
        if (lastMessage != null) send(lastMessage);
        else if (isReady()) transmit("l##");
    }

    // A message that arrived while another was part-way out. The one going out is finished
    // first: a box that got half a message and then a new one would show neither properly.
    private String pending;

    private void transmit(String message) {
        main.removeCallbacks(releaseNow);
        if (writing || !queue.isEmpty()) {
            pending = message;      // the newest replaces any other still waiting
            return;
        }
        byte[] all = message.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < all.length; i += chunk) {
            int n = Math.min(chunk, all.length - i);
            byte[] part = new byte[n];
            System.arraycopy(all, i, part, 0, n);
            queue.add(part);
        }
        pump();
    }

    private final Runnable pumpAgain = this::pump;

    private void pump() {
        if (!writing && queue.isEmpty() && pending != null) {
            String next = pending;
            pending = null;
            transmit(next);
            return;
        }
        if (!writing && queue.isEmpty() && release) {
            main.removeCallbacks(releaseNow);
            main.postDelayed(releaseNow, RELEASE_MS);
        }
        if (writing || queue.isEmpty() || gatt == null || rx == null) return;
        rx.setValue(queue.peek());
        if (gatt.writeCharacteristic(rx)) {
            queue.poll();
            writing = true;
            writeFails = 0;
            main.removeCallbacks(writeStuck);
            main.postDelayed(writeStuck, 3000);
        } else if (++writeFails > 100) {
            // Three seconds of refusals: the link is dead. Start it afresh.
            android.util.Log.w("BoardLights", deviceName + ": writes refused, reconnecting");
            closeGatt();
            if (wantConnected) openGatt();
        } else {
            // The stack is busy; try again shortly.
            main.removeCallbacks(pumpAgain);
            main.postDelayed(pumpAgain, 30);
        }
    }

    private void status(String text, boolean connected) {
        android.util.Log.i("BoardLights", "status " + deviceName + ": " + text);
        listener.onStatus(text, connected);
    }
}
