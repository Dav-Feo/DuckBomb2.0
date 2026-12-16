package it.stark.duckbomb;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import java.util.ArrayList;
import java.util.Collections;
import org.json.JSONObject;
import org.json.JSONException;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class GameSetupActivity extends StarkLocalizedActivity {
    private EditText editGameName, editGameDuration, editGameDelay;
    private TextView txtSetupStatus;
    private Button btnGameMode;
    private GameMode gameMode = GameMode.STANDARD;
    private View root;
    private SharedPreferences preferences, presets;
    private String selectedPreset;

    private static final class Configuration {
        final String gameName;
        final int duration, delay;
        final GameMode mode;
        Configuration(String gameName, int duration, int delay, GameMode mode) {
            this.gameName = gameName;
            this.duration = duration;
            this.delay = delay;
            this.mode = mode;
        }
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(R.layout.activity_game_setup);
        root = findViewById(R.id.main);
        editGameName = findViewById(R.id.editGameName);
        editGameDuration = findViewById(R.id.editGameDuration);
        editGameDelay = findViewById(R.id.editGameDelay);
        txtSetupStatus = findViewById(R.id.txtSetupStatus);
        btnGameMode = findViewById(R.id.btnGameMode);
        btnGameMode.setOnClickListener(v -> chooseGameMode());
        configureLayout();
        enableFullscreen();
        preferences = getSharedPreferences("GameConfiguration", MODE_PRIVATE);
        presets = getSharedPreferences("GamePresets", MODE_PRIVATE);
        if (savedInstanceState == null) loadConfiguration();
        else {
            selectedPreset = savedInstanceState.getString("selectedPreset");
            setGameMode(GameMode.from(savedInstanceState.getString("gameMode")));
        }
        root.requestFocus();
        findViewById(R.id.btnBack).setOnClickListener(v -> { hideKeyboard(); finish(); });
        findViewById(R.id.btnSave).setOnClickListener(v -> saveConfiguration(false));
        findViewById(R.id.btnPrepare).setOnClickListener(v -> saveConfiguration(true));
        findViewById(R.id.btnSavePreset).setOnClickListener(v -> promptSavePreset());
        findViewById(R.id.btnLoadPreset).setOnClickListener(v -> showPresets());
    }

    @Override protected void onResume() {
        super.onResume();
        refreshLocalNetworkInfo();
    }

    // Read-only local diagnostics: no sockets, no remote checks, no session actions.
    private void refreshLocalNetworkInfo() {
        TextView wifiStatus = findViewById(R.id.txtSetupWifiStatus);
        TextView reference = findViewById(R.id.txtSetupReference);
        String note = getSharedPreferences("diagnostic_reference", MODE_PRIVATE)
                .getString("ipv4_note", "");
        reference.setText(getString(R.string.setup_network_reference,
                note.isEmpty() ? getString(R.string.setup_network_unset) : note));
        int message = R.string.setup_network_unknown;
        int color = 0xFF8B949E;
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (wifi != null && !wifi.isWifiEnabled()) {
                message = R.string.setup_network_disabled;
                color = 0xFFFFC078;
            } else if (wifi != null && cm != null) {
                message = R.string.setup_network_disconnected;
                color = 0xFFFFC078;
                for (Network network : cm.getAllNetworks()) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        message = R.string.setup_network_connected;
                        color = 0xFF91AA78;
                        break;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            message = R.string.setup_network_unknown;
            color = 0xFF8B949E;
        }
        wifiStatus.setText(message);
        wifiStatus.setTextColor(color);
    }

    // Preserve the keyboard layout fix verified on the tablet.
    private void configureLayout() {
        int horizontalPadding = dpToPx(28), verticalPadding = dpToPx(20);
        LinearLayout container = (LinearLayout) root;
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            int keyboardHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            boolean keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) || keyboardHeight > 0;
            for (int i = 0; i < container.getChildCount(); i++) {
                View child = container.getChildAt(i);
                child.setVisibility(child instanceof ScrollView || !keyboardVisible ? View.VISIBLE : View.GONE);
            }
            int padding = keyboardVisible ? dpToPx(8) : verticalPadding;
            view.setPadding(horizontalPadding, padding, horizontalPadding, padding + keyboardHeight);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private int dpToPx(int dp) { return Math.round(dp * getResources().getDisplayMetrics().density); }

    private void setGameMode(GameMode mode) {
        gameMode = mode;
        btnGameMode.setText(mode.name());
        btnGameMode.setContentDescription(getString(R.string.stark_l10n_174) + mode.name());
    }

    private void chooseGameMode() {
        finishEditing();
        String[] options = {"STANDARD", "ADVANCED", "TRAINING"};
        StarkDialog.builder(this, StarkDialog.Level.NORMAL, getString(R.string.stark_l10n_080))
                .setItems(options, (d, i) -> setGameMode(GameMode.values()[i]))
                .setNegativeButton(getString(R.string.stark_l10n_081), null).show();
    }

    private void loadConfiguration() {
        editGameName.setText(preferences.getString("gameName", "Operation 01"));
        editGameDuration.setText(String.valueOf(preferences.getInt("gameDuration", 20)));
        editGameDelay.setText(String.valueOf(preferences.getInt("gameDelay", 60)));
        setGameMode(GameMode.from(preferences.getString("gameMode", "STANDARD")));
    }

    private Configuration readConfiguration() {
        String gameName = editGameName.getText().toString().trim();
        if (gameName.isEmpty()) { editGameName.setError(getString(R.string.stark_l10n_082)); return null; }
        int duration, delay;
        try { duration = Integer.parseInt(editGameDuration.getText().toString().trim()); }
        catch (NumberFormatException e) { editGameDuration.setError(getString(R.string.stark_l10n_083)); return null; }
        if (duration < 1 || duration > 180) {
            editGameDuration.setError(getString(R.string.stark_l10n_084)); return null;
        }
        try { delay = Integer.parseInt(editGameDelay.getText().toString().trim()); }
        catch (NumberFormatException e) { editGameDelay.setError(getString(R.string.stark_l10n_085)); return null; }
        if (delay < 1 || delay > 3600) {
            editGameDelay.setError(getString(R.string.stark_l10n_086)); return null;
        }
        return new Configuration(gameName, duration, delay, gameMode);
    }

    private void finishEditing() {
        hideKeyboard();
        editGameName.clearFocus(); editGameDuration.clearFocus(); editGameDelay.clearFocus();
        root.requestFocus();
    }

    private void saveConfiguration(boolean prepare) {
        Configuration c = readConfiguration();
        if (c == null) return;
        preferences.edit().putString("gameName", c.gameName).putInt("gameDuration", c.duration)
                .putInt("gameDelay", c.delay).putString("gameMode", c.mode.name()).apply();
        finishEditing();
        txtSetupStatus.setText(getString(R.string.stark_l10n_087));
        if (prepare) {
            Intent intent = new Intent(this, GameActivity.class);
            intent.putExtra("gameName", c.gameName); intent.putExtra("gameDuration", c.duration);
            intent.putExtra("gameDelay", c.delay);
            intent.putExtra("gameMode", c.mode.name());
            startActivity(intent);
        } else {
            StarkDialog.toast(this, getString(R.string.stark_l10n_088), Toast.LENGTH_SHORT, StarkDialog.Level.NORMAL);
            enableFullscreen();
        }
    }

    private void promptSavePreset() {
        Configuration c = readConfiguration();
        if (c == null) return;
        finishEditing();
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(60) });
        input.setText(selectedPreset == null ? c.gameName : selectedPreset);
        input.selectAll();
        AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL, getString(R.string.stark_l10n_089))
                .setMessage(getString(R.string.stark_l10n_090))
                .setView(input).setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setPositiveButton(getString(R.string.stark_l10n_091), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) { input.setError(getString(R.string.stark_l10n_092)); return; }
                dialog.dismiss();
                if (presets.contains(name)) {
                    StarkDialog.builder(this, StarkDialog.Level.CAUTION, getString(R.string.stark_l10n_093))
                            .setMessage(getString(R.string.stark_l10n_175) + name + "?")
                            .setNegativeButton(getString(R.string.stark_l10n_081), null)
                            .setPositiveButton(getString(R.string.stark_l10n_094), (dd, w) -> writePreset(name, c)).show();
                } else writePreset(name, c);
            });
        });
        StarkDialog.show(dialog, StarkDialog.Level.NORMAL);
    }

    private void writePreset(String name, Configuration c) {
        try {
            JSONObject data = new JSONObject();
            data.put("gameName", c.gameName);
            data.put("duration", c.duration);
            data.put("delay", c.delay);
            data.put("gameMode", c.mode.name());
            presets.edit().putString(name, data.toString()).apply();
            selectedPreset = name;
            txtSetupStatus.setText(getString(R.string.stark_l10n_095));
            StarkDialog.toast(this, getString(R.string.stark_l10n_176) + name, Toast.LENGTH_SHORT, StarkDialog.Level.NORMAL);
        } catch (JSONException e) {
            Log.w("GameSetup", "Could not save preset", e);
            StarkDialog.toast(this, getString(R.string.stark_l10n_096), Toast.LENGTH_SHORT, StarkDialog.Level.WARNING);
        }
    }

    private Configuration readPreset(String name) {
        try {
            JSONObject data = new JSONObject(presets.getString(name, ""));
            String gameName = data.getString("gameName").trim();
            int duration = data.getInt("duration"), delay = data.getInt("delay");
            if (gameName.isEmpty() || duration < 1 || duration > 180 || delay < 1 || delay > 3600)
                return null;
            return new Configuration(gameName, duration, delay, GameMode.from(data.optString("gameMode", "STANDARD")));
        } catch (JSONException | ClassCastException e) {
            Log.w("GameSetup", "Could not read preset", e);
            return null;
        }
    }

    private void showPresets() {
        finishEditing();
        ArrayList<String> names = new ArrayList<>(presets.getAll().keySet());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) {
            StarkDialog.builder(this, StarkDialog.Level.NORMAL, getString(R.string.stark_l10n_016))
                    .setMessage(getString(R.string.stark_l10n_097))
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[names.size()];
        for (int i = 0; i < names.size(); i++) {
            Configuration c = readPreset(names.get(i));
            labels[i] = names.get(i) + (c == null ? getString(R.string.stark_l10n_177)
                    : "  /  " + c.duration + " min  /  " + c.delay + " s  /  " + c.mode.name());
        }
        StarkDialog.builder(this, StarkDialog.Level.NORMAL, getString(R.string.stark_l10n_016))
                .setItems(labels, (d, i) -> showPresetActions(names.get(i)))
                .setNegativeButton(getString(R.string.stark_l10n_098), null).show();
    }

    private void showPresetActions(String name) {
        Configuration c = readPreset(name);
        StarkDialog.Builder builder = StarkDialog.builder(this, StarkDialog.Level.NORMAL, name)
                .setMessage(c == null ? getString(R.string.stark_l10n_099) : c.gameName + getString(R.string.stark_l10n_178) + c.duration
                        + getString(R.string.stark_l10n_179) + c.delay + getString(R.string.stark_l10n_180) + c.mode.name())
                .setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setNeutralButton(getString(R.string.stark_l10n_100), (d, w) -> confirmDeletePreset(name));
        if (c != null) builder.setPositiveButton(getString(R.string.stark_l10n_101), (d, w) -> {
            editGameName.setText(c.gameName);
            editGameDuration.setText(String.valueOf(c.duration));
            editGameDelay.setText(String.valueOf(c.delay));
            setGameMode(c.mode);
            editGameName.setError(null); editGameDuration.setError(null); editGameDelay.setError(null);
            selectedPreset = name;
            txtSetupStatus.setText(getString(R.string.stark_l10n_102));
        });
        builder.show();
    }

    private void confirmDeletePreset(String name) {
        StarkDialog.builder(this, StarkDialog.Level.WARNING, getString(R.string.stark_l10n_103))
                .setMessage(getString(R.string.stark_l10n_181) + name + "?")
                .setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setPositiveButton(getString(R.string.stark_l10n_100), (d, w) -> {
                    presets.edit().remove(name).apply();
                    if (name.equals(selectedPreset)) selectedPreset = null;
                    txtSetupStatus.setText(getString(R.string.stark_l10n_104));
                }).show();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("selectedPreset", selectedPreset);
        out.putString("gameMode", gameMode.name());
        super.onSaveInstanceState(out);
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        View focusedView = getCurrentFocus();
        if (keyboard != null && focusedView != null) keyboard.hideSoftInputFromWindow(focusedView.getWindowToken(), 0);
    }
    private void enableFullscreen() {
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsetsCompat.Type.systemBars());
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            enableFullscreen();
            if (root != null) refreshLocalNetworkInfo();
        }
    }
}
