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
 * Talks to the MoonBoard LED box (the Pi's "Moonboard B") the way the
 * MoonBoard app does: Nordic UART service, text written to the RX
 * characteristic in 20-byte pieces. No pairing.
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

    // ---------------------------------------------------------------- scanning

    /** Look for boards for a few seconds; connect to the one found, or ask if there are several. */
    private ScanDone scanDone;

    /** Look for controllers for a few seconds and report them all. */
    public void scan(ScanDone done) {
        this.scanDone = done;
        if (!isBluetoothOn()) {
            status("Bluetooth is off", false);
            return;
        }
        BluetoothLeScanner s = adapter.getBluetoothLeScanner();
        if (s == null || scanning) return;
        found.clear();
        foundNames.clear();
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
        s.startScan(filters, settings, scanCallback);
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
            boolean moon = name != null && name.toLowerCase().contains("moonboard");
            if (!moon && !uart) return;
            String addr = r.getDevice().getAddress();
            android.util.Log.i("BoardLights", "found " + name + " " + addr);
            String shown = name != null ? name : addr;
            main.post(() -> {
                found.put(addr, r.getDevice());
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
        if (done != null) done.onScanDone(new ArrayList<>(found.values()), new ArrayList<>(foundNames.values()));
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
        gatt = device.connectGatt(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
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
        queue.clear();
        rx = null;
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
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
        return isReady() && !writing && queue.isEmpty();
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

    private void transmit(String message) {
        main.removeCallbacks(releaseNow);
        queue.clear();
        byte[] all = message.getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i < all.length; i += chunk) {
            int n = Math.min(chunk, all.length - i);
            byte[] part = new byte[n];
            System.arraycopy(all, i, part, 0, n);
            queue.add(part);
        }
        pump();
    }

    private void pump() {
        if (!writing && queue.isEmpty() && release) {
            main.removeCallbacks(releaseNow);
            main.postDelayed(releaseNow, RELEASE_MS);
        }
        if (writing || queue.isEmpty() || gatt == null || rx == null) return;
        rx.setValue(queue.peek());
        if (gatt.writeCharacteristic(rx)) {
            queue.poll();
            writing = true;
        } else {
            // The stack is busy; try again shortly.
            main.postDelayed(this::pump, 30);
        }
    }

    private void status(String text, boolean connected) {
        android.util.Log.i("BoardLights", "status " + deviceName + ": " + text);
        listener.onStatus(text, connected);
    }
}
