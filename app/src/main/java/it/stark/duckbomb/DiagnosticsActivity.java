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
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public class DiagnosticsActivity extends AppCompatActivity {
    private static final String NA = "N/A";
    private static final int EXPORT_LOGS = 801;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_diagnostics);
        enableFullscreen();
        findViewById(R.id.btnDiagnosticsBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRefreshDiagnostics).setOnClickListener(v -> refreshDiagnostics());
        findViewById(R.id.btnSystemLogs).setOnClickListener(v -> showLogs());
    }

    @Override protected void onResume() {
        super.onResume();
        refreshDiagnostics();
        enableFullscreen();
    }

    private void refreshDiagnostics() {
        battery();
        memory();
        storage();
        put(R.id.diagCpu, Runtime.getRuntime().availableProcessors() + " logical processors");
        put(R.id.diagWifi, wifiStatus());
        put(R.id.diagBluetooth, bluetoothStatus());
        put(R.id.diagAudio, audioDevices());
        put(R.id.diagAndroid, Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT);
        put(R.id.diagModel, Build.MANUFACTURER + " " + Build.MODEL);
        long seconds = SystemClock.elapsedRealtime() / 1000;
        put(R.id.diagUptime, String.format(Locale.US, "%dd %02dh %02dm", seconds / 86400, (seconds / 3600) % 24, (seconds / 60) % 60));
        put(R.id.diagUpdated, "UPDATED " + new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()));
    }

    private void showLogs() {
        String raw=SystemLogStore.read(this);
        String[] lines=raw.split("\n");
        StringBuilder preview=new StringBuilder();
        for (int i=0;i<Math.min(lines.length,15);i++) {
            if (i>0) preview.append("\n\n");
            preview.append(lines[i]);
        }
        String message=raw.isEmpty()?"No diagnostic events recorded.":preview.toString();
        if (lines.length>15) message+="\n\nExport to view all events.";
        StarkDialog.builder(this,StarkDialog.Level.NORMAL,"SYSTEM LOGS")
                .setMessage(message).setNegativeButton("CLOSE",null)
                .setNeutralButton("CLEAR",(d,w)->confirmClearLogs())
                .setPositiveButton("EXPORT",(d,w)->exportLogs()).show();
    }

    private void confirmClearLogs() {
        StarkDialog.builder(this,StarkDialog.Level.WARNING,"CLEAR SYSTEM LOGS")
                .setMessage("Delete all diagnostic events? Session history will not be affected.")
                .setNegativeButton("CANCEL",null)
                .setPositiveButton("CLEAR",(d,w)->{
                    boolean ok=SystemLogStore.clear(this);
                    StarkDialog.toast(this,ok?"System logs cleared":"Could not clear logs",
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
            StarkDialog.toast(this,"No file picker available",android.widget.Toast.LENGTH_LONG,StarkDialog.Level.WARNING);
        }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (requestCode!=EXPORT_LOGS || resultCode!=RESULT_OK || data==null || data.getData()==null) return;
        try (java.io.OutputStream stream=getContentResolver().openOutputStream(data.getData(),"wt")) {
            if (stream==null) throw new java.io.IOException("No output stream");
            String content="STARK SYSTEMS / SYSTEM LOGS\n\n"+SystemLogStore.read(this)+"\n";
            stream.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StarkDialog.toast(this,"System logs exported",android.widget.Toast.LENGTH_SHORT,StarkDialog.Level.NORMAL);
        } catch (java.io.IOException | RuntimeException e) {
            SystemLogStore.record(this,"EXPORT","Log export failed",e);
            StarkDialog.toast(this,"Export failed",android.widget.Toast.LENGTH_LONG,StarkDialog.Level.WARNING);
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
        String charging = status == BatteryManager.BATTERY_STATUS_CHARGING ? "CHARGING" : status == BatteryManager.BATTERY_STATUS_FULL ? "FULL" : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0 ? "PLUGGED IN" : "ON BATTERY";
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
            if (!wifi.isWifiEnabled()) return "DISABLED";
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return "ENABLED / CONNECTION UNKNOWN";
            for (Network network : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(network);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "CONNECTED";
            }
            return "ENABLED / NOT CONNECTED";
        } catch (SecurityException e) { return "PERMISSION REQUIRED"; }
    }

    private String bluetoothStatus() {
        try {
            BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
            return adapter == null ? "NOT AVAILABLE" : adapter.isEnabled() ? "ENABLED" : "DISABLED";
        } catch (SecurityException e) { return "PERMISSION REQUIRED"; }
    }

    private String audioDevices() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return NA;
        Set<String> names = new LinkedHashSet<>();
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: names.add("INTERNAL SPEAKER"); break;
                case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE: names.add("EARPIECE"); break;
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: names.add("BLUETOOTH AUDIO"); break;
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_WIRED_HEADSET: names.add("WIRED AUDIO"); break;
                case AudioDeviceInfo.TYPE_USB_DEVICE:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                case AudioDeviceInfo.TYPE_USB_ACCESSORY: names.add("USB AUDIO"); break;
                case AudioDeviceInfo.TYPE_HDMI: names.add("HDMI"); break;
                default: names.add("OTHER OUTPUT (" + d.getType() + ")"); break;
            }
        }
        return names.isEmpty() ? "NONE REPORTED" : android.text.TextUtils.join(" / ", names);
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
