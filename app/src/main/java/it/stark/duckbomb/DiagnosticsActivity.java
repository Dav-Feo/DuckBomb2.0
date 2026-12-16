package it.stark.duckbomb;

import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.wifi.WifiInfo;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import android.net.RouteInfo;
import android.widget.Button;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.EditText;
import android.text.InputType;
import androidx.appcompat.app.AlertDialog;
import android.content.DialogInterface;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public class DiagnosticsActivity extends StarkLocalizedActivity {
    private static final String NA = "N/A";
    private static final int EXPORT_LOGS = 801;
    private static final String REFERENCE_PREFS = "diagnostic_reference";
    private static final String REFERENCE_KEY = "ipv4_note";

    private boolean gatewayTestRunning;
    private int gatewayTestGeneration;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_diagnostics);
        enableFullscreen();
        findViewById(R.id.btnDiagnosticsBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefreshDiagnostics).setOnClickListener(v -> refreshDiagnostics());
        findViewById(R.id.btnSystemLogs).setOnClickListener(v -> showLogs());
        findViewById(R.id.btnDiagReference).setOnClickListener(v -> editReference());
        findViewById(R.id.btnGatewayTest).setOnClickListener(v -> testWifiGateway());
    }

    @Override protected void onResume() {
        super.onResume();
        refreshDiagnostics();
        enableFullscreen();
    }

    @Override protected void onPause() {
        super.onPause();
        gatewayTestGeneration++;
        gatewayTestRunning = false;
        Button button = findViewById(R.id.btnGatewayTest);
        button.setEnabled(true);
        button.setText(R.string.diag_gateway_test);
    }

    // User-initiated network health test of the Wi-Fi gateway only.
    // No application messages, saved peer address or game state are involved.
    private void testWifiGateway() {
        if (gatewayTestRunning) return;
        final Button button = findViewById(R.id.btnGatewayTest);
        final int generation = ++gatewayTestGeneration;
        gatewayTestRunning = true;
        button.setEnabled(false);
        button.setText(R.string.diag_gateway_testing);
        new Thread(() -> {
            String result;
            boolean success = false;
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                LinkProperties wifi = null;
                if (cm != null) {
                    for (Network network : cm.getAllNetworks()) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                            wifi = cm.getLinkProperties(network);
                            if (wifi != null) break;
                        }
                    }
                }
                if (wifi == null) {
                    result = getString(R.string.diag_gateway_no_wifi);
                } else {
                    InetAddress gateway = null;
                    for (RouteInfo route : wifi.getRoutes()) {
                        if (route.isDefaultRoute() && route.getGateway() instanceof Inet4Address
                                && !route.getGateway().isAnyLocalAddress()) {
                            gateway = route.getGateway();
                            break;
                        }
                    }
                    String ifaceName = wifi.getInterfaceName();
                    NetworkInterface iface = ifaceName == null ? null : NetworkInterface.getByName(ifaceName);
                    if (gateway == null || iface == null) {
                        result = getString(R.string.diag_gateway_unavailable);
                    } else {
                        success = gateway.isReachable(iface, 1, 2000);
                        result = getString(success ? R.string.diag_gateway_ok : R.string.diag_gateway_no_reply,
                                gateway.getHostAddress());
                    }
                }
            } catch (java.io.IOException | RuntimeException e) {
                result = getString(R.string.diag_gateway_error);
            }
            final String message = result;
            final boolean responded = success;
            runOnUiThread(() -> {
                if (generation != gatewayTestGeneration || isFinishing() || isDestroyed()) return;
                gatewayTestRunning = false;
                button.setEnabled(true);
                button.setText(R.string.diag_gateway_test);
                StarkDialog.builder(this, responded ? StarkDialog.Level.NORMAL : StarkDialog.Level.CAUTION,
                        getString(R.string.diag_gateway_title))
                        .setMessage(message)
                        .setPositiveButton(getString(android.R.string.ok), null).show();
            });
        }, "wifi-gateway-diagnostic").start();
    }

    private void refreshDiagnostics() {
        battery();
        memory();
        storage();
        put(R.id.diagCpu, Runtime.getRuntime().availableProcessors() + getString(R.string.stark_l10n_191));
        put(R.id.diagWifi, wifiStatus());
        wifiDetails();
        refreshReference();
        put(R.id.diagBluetooth, bluetoothStatus());
        put(R.id.diagAudio, audioDevices());
        put(R.id.diagAndroid, Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT);
        put(R.id.diagModel, Build.MANUFACTURER + " " + Build.MODEL);
        long seconds = SystemClock.elapsedRealtime() / 1000;
        put(R.id.diagUptime, String.format(Locale.US, "%dd %02dh %02dm", seconds / 86400, (seconds / 3600) % 24, (seconds / 60) % 60));
        put(R.id.diagUpdated, getString(R.string.stark_l10n_192) + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()));
    }

    // Local Wi-Fi destination for a public session notice; no remote control.
    private String referenceValue() {
        return getSharedPreferences(REFERENCE_PREFS, MODE_PRIVATE)
                .getString(REFERENCE_KEY, "");
    }

    private void refreshReference() {
        String value = referenceValue();
        put(R.id.diagReferenceIp, value.isEmpty()
                ? getString(R.string.diag_ref_unset) : value);
    }

    private boolean validReference(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) return false;
        for (String part : parts) {
            if (!part.matches("[0-9]{1,3}")) return false;
            if (Integer.parseInt(part) > 255) return false;
            if (part.length() > 1 && part.charAt(0) == '0') return false;
        }
        return SessionNoticePublisher.privateAddress(value) != null;
    }

    private void editReference() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint("192.168.1.25");
        field.setText(referenceValue());
        field.setSelection(field.length());
        AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL,
                getString(R.string.diag_ref_title))
                .setMessage(getString(R.string.diag_ref_help))
                .setView(field)
                .setNegativeButton(getString(R.string.diag_ref_cancel), null)
                .setNeutralButton(getString(R.string.diag_ref_clear), (d, w) -> {
                    getSharedPreferences(REFERENCE_PREFS, MODE_PRIVATE).edit().remove(REFERENCE_KEY).apply();
                    refreshReference();
                })
                .setPositiveButton(getString(R.string.diag_ref_save), null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = field.getText().toString().trim();
            if (!validReference(value)) {
                field.setError(getString(R.string.diag_ref_invalid));
                return;
            }
            getSharedPreferences(REFERENCE_PREFS, MODE_PRIVATE).edit()
                    .putString(REFERENCE_KEY, value).apply();
            refreshReference();
            dialog.dismiss();
        });
    }

    private void showLogs() {
        String raw=SystemLogStore.read(this);
        String[] lines=raw.split("\n");
        StringBuilder preview=new StringBuilder();
        for (int i=0;i<Math.min(lines.length,15);i++) {
            if (i>0) preview.append("\n\n");
            preview.append(lines[i]);
        }
        String message=raw.isEmpty()?getString(R.string.stark_l10n_127):preview.toString();
        if (lines.length>15) message+=getString(R.string.stark_l10n_193);
        StarkDialog.builder(this,StarkDialog.Level.NORMAL,getString(R.string.stark_l10n_045))
                .setMessage(message).setNegativeButton(getString(R.string.stark_l10n_098),null)
                .setNeutralButton(getString(R.string.stark_l10n_031),(d,w)->confirmClearLogs())
                .setPositiveButton(getString(R.string.stark_l10n_130),(d,w)->exportLogs()).show();
    }

    private void confirmClearLogs() {
        StarkDialog.builder(this,StarkDialog.Level.WARNING,getString(R.string.stark_l10n_128))
                .setMessage(getString(R.string.stark_l10n_129))
                .setNegativeButton(getString(R.string.stark_l10n_081),null)
                .setPositiveButton(getString(R.string.stark_l10n_031),(d,w)->{
                    boolean ok=SystemLogStore.clear(this);
                    StarkDialog.toast(this,ok?getString(R.string.stark_l10n_131):getString(R.string.stark_l10n_132),
                        android.widget.Toast.LENGTH_SHORT,ok?StarkDialog.Level.NORMAL:StarkDialog.Level.WARNING);
                }).show();
    }

    private void exportLogs() {
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE,"stark-system-logs.txt");
        try { startActivityForResult(intent,EXPORT_LOGS); }
        catch (android.content.ActivityNotFoundException e) {
            StarkDialog.toast(this,getString(R.string.stark_l10n_133),android.widget.Toast.LENGTH_LONG,StarkDialog.Level.WARNING);
        }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (requestCode!=EXPORT_LOGS || resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        try (java.io.OutputStream stream=getContentResolver().openOutputStream(data.getData(),"wt")) {
            if (stream==null) throw new java.io.IOException("No output stream");
            String content="STARK SYSTEMS / SYSTEM LOGS\n\n"+SystemLogStore.read(this)+"\n";
            stream.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StarkDialog.toast(this,getString(R.string.stark_l10n_134),android.widget.Toast.LENGTH_SHORT,StarkDialog.Level.NORMAL);
        } catch (java.io.IOException | RuntimeException e) {
            SystemLogStore.record(this,"EXPORT","Log export failed",e);
            StarkDialog.toast(this,getString(R.string.stark_l10n_135),android.widget.Toast.LENGTH_LONG,StarkDialog.Level.WARNING);
        }
    }

    private void battery() {
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) {
            put(R.id.diagBattery, NA); put(R.id.diagTemperature, NA); progress(R.id.diagBatteryBar, 0); return;
        }
        int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        String charging = status == BatteryManager.BATTERY_STATUS_CHARGING ? getString(R.string.stark_l10n_136) : status == BatteryManager.BATTERY_STATUS_FULL ? getString(R.string.stark_l10n_137) : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? getString(R.string.stark_l10n_138) : getString(R.string.stark_l10n_139);
        if (level >= 0 && scale > 0) {
            int pct = Math.round(level * 100f / scale);
            put(R.id.diagBattery, pct + "% / " + charging); progress(R.id.diagBatteryBar, pct);
        } else { put(R.id.diagBattery, NA); progress(R.id.diagBatteryBar, 0); }
        int temp = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        put(R.id.diagTemperature, temp == Integer.MIN_VALUE ? NA : String.format(Locale.US, "%.1f °C", temp / 10f));
    }

    private void memory() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am == null) { put(R.id.diagRam, NA); progress(R.id.diagRamBar, 0); return; }
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        long used = Math.max(0, info.totalMem - info.availMem);
        put(R.id.diagRam, info.totalMem > 0 ? gib(used) + " / " + gib(info.totalMem) : NA);
        progress(R.id.diagRamBar, info.totalMem > 0 ? (int) (100.0 * used / info.totalMem) : 0);
    }

    private void storage() {
        try {
            StatFs stats = new StatFs(getFilesDir().getAbsolutePath());
            put(R.id.diagStorage, gib(stats.getAvailableBytes()) + " / " + gib(stats.getTotalBytes()));
        } catch (RuntimeException e) { put(R.id.diagStorage, NA); }
    }

    private String wifiStatus() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wifi == null) return NA;
            if (!wifi.isWifiEnabled()) return getString(R.string.stark_l10n_140);
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return getString(R.string.stark_l10n_141);
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(network);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return getString(R.string.stark_l10n_142);
            }
            return getString(R.string.stark_l10n_143);
        } catch (SecurityException e) { return getString(R.string.stark_l10n_144); }
    }

    // Local, read-only diagnostics. No network traffic is generated.
    private void wifiDetails() {
        String unavailable = getString(R.string.diag_network_unavailable);
        put(R.id.diagWifiSsid, unavailable);
        put(R.id.diagWifiIp, unavailable);
        put(R.id.diagWifiRssi, unavailable);
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (wifi == null || !wifi.isWifiEnabled() || cm == null) return;
            Network wifiNetwork = null;
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    wifiNetwork = network;
                    break;
                }
            }
            if (wifiNetwork == null) return;
            LinkProperties props = cm.getLinkProperties(wifiNetwork);
            if (props != null) {
                for (LinkAddress link : props.getLinkAddresses()) {
                    if (link.getAddress() instanceof Inet4Address && !link.getAddress().isLoopbackAddress()) {
                        put(R.id.diagWifiIp, link.getAddress().getHostAddress());
                        break;
                    }
                }
            }
            WifiInfo info = wifi.getConnectionInfo();
            if (info == null) return;
            int rssi = info.getRssi();
            if (rssi > -127 && rssi <= 0) {
                put(R.id.diagWifiRssi, rssi + " dBm");
            }
            String ssid = info.getSSID();
            if (ssid != null && !ssid.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(ssid)) {
                if (ssid.length() >= 2 && ssid.charAt(0) == '"' && ssid.charAt(ssid.length() - 1) == '"') {
                    ssid = ssid.substring(1, ssid.length() - 1);
                }
                if (!ssid.isEmpty()) put(R.id.diagWifiSsid, ssid);
            }
        } catch (RuntimeException ignored) {
            // Some Android builds restrict Wi-Fi information. Keep unavailable values.
        }
    }

    private String bluetoothStatus() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
            return adapter == null ? getString(R.string.stark_l10n_145) : adapter.isEnabled() ? getString(R.string.stark_l10n_146) : getString(R.string.stark_l10n_140);
        } catch (SecurityException e) { return getString(R.string.stark_l10n_144); }
    }

    private String audioDevices() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return NA;
        Set<String> names = new LinkedHashSet<>();
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: names.add(getString(R.string.stark_l10n_147)); break;
                case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE: names.add(getString(R.string.stark_l10n_148)); break;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: names.add(getString(R.string.stark_l10n_149)); break;
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_WIRED_HEADSET: names.add(getString(R.string.stark_l10n_150)); break;
                case AudioDeviceInfo.TYPE_USB_DEVICE:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_USB_ACCESSORY: names.add(getString(R.string.stark_l10n_151)); break;
                case AudioDeviceInfo.TYPE_HDMI: names.add("HDMI"); break;
                default: names.add(getString(R.string.stark_l10n_194) + d.getType() + ")"); break;
            }
        }
        return names.isEmpty() ? getString(R.string.stark_l10n_152) : android.text.TextUtils.join(" / ", names);
    }

    private String gib(long bytes) { return String.format(Locale.US, "%.1f GiB", bytes / 1073741824.0); }
    private void put(int id, String text) { ((TextView) findViewById(id)).setText(text); }
    private void progress(int id, int value) { ((ProgressBar) findViewById(id)).setProgress(Math.max(0, Math.min(100, value))); }
    private void enableFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enableFullscreen();
    }
}
