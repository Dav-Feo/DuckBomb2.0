package it.stark.duckbomb;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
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

public class GameSetupActivity extends AppCompatActivity {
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
        btnGameMode.setContentDescription("Game mode: " + mode.name());
    }

    private void chooseGameMode() {
        finishEditing();
        String[] options = {"STANDARD", "ADVANCED", "TRAINING"};
        StarkDialog.builder(this, StarkDialog.Level.NORMAL, "SELECT GAME MODE")
                .setItems(options, (d, i) -> setGameMode(GameMode.values()[i]))
                .setNegativeButton("CANCEL", null).show();
    }

    private void loadConfiguration() {
        editGameName.setText(preferences.getString("gameName", "Operation 01"));
        editGameDuration.setText(String.valueOf(preferences.getInt("gameDuration", 20)));
        editGameDelay.setText(String.valueOf(preferences.getInt("gameDelay", 60)));
        setGameMode(GameMode.from(preferences.getString("gameMode", "STANDARD")));
    }

    private Configuration readConfiguration() {
        String gameName = editGameName.getText().toString().trim();
        if (gameName.isEmpty()) { editGameName.setError("Enter a game name"); return null; }
        int duration, delay;
        try { duration = Integer.parseInt(editGameDuration.getText().toString().trim()); }
        catch (NumberFormatException e) { editGameDuration.setError("Invalid duration"); return null; }
        if (duration < 1 || duration > 180) {
            editGameDuration.setError("Enter a duration between 1 and 180"); return null;
        }
        try { delay = Integer.parseInt(editGameDelay.getText().toString().trim()); }
        catch (NumberFormatException e) { editGameDelay.setError("Invalid delay"); return null; }
        if (delay < 1 || delay > 3600) {
            editGameDelay.setError("Enter a delay between 1 and 3600"); return null;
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
        txtSetupStatus.setText("CONFIGURATION SAVED");
        if (prepare) {
            Intent intent = new Intent(this, GameActivity.class);
            intent.putExtra("gameName", c.gameName); intent.putExtra("gameDuration", c.duration);
            intent.putExtra("gameDelay", c.delay);
            intent.putExtra("gameMode", c.mode.name());
            startActivity(intent);
        } else {
            StarkDialog.toast(this, "Configuration saved successfully", Toast.LENGTH_SHORT, StarkDialog.Level.NORMAL);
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
        AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL, "SAVE GAME PRESET")
                .setMessage("Choose a profile name.")
                .setView(input).setNegativeButton("CANCEL", null)
                .setPositiveButton("SAVE", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) { input.setError("Enter a preset name"); return; }
                dialog.dismiss();
                if (presets.contains(name)) {
                    StarkDialog.builder(this, StarkDialog.Level.CAUTION, "UPDATE PRESET")
                            .setMessage("Replace the saved configuration for " + name + "?")
                            .setNegativeButton("CANCEL", null)
                            .setPositiveButton("UPDATE", (dd, w) -> writePreset(name, c)).show();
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
            txtSetupStatus.setText("PRESET SAVED");
            StarkDialog.toast(this, "Preset saved: " + name, Toast.LENGTH_SHORT, StarkDialog.Level.NORMAL);
        } catch (JSONException e) {
            Log.w("GameSetup", "Could not save preset", e);
            StarkDialog.toast(this, "Could not save preset", Toast.LENGTH_SHORT, StarkDialog.Level.WARNING);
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
            StarkDialog.builder(this, StarkDialog.Level.NORMAL, "GAME PRESETS")
                    .setMessage("No saved profiles. Use SAVE AS PRESET to create one.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] labels = new String[names.size()];
        for (int i = 0; i < names.size(); i++) {
            Configuration c = readPreset(names.get(i));
            labels[i] = names.get(i) + (c == null ? "  /  UNAVAILABLE"
                    : "  /  " + c.duration + " min  /  " + c.delay + " s  /  " + c.mode.name());
        }
        StarkDialog.builder(this, StarkDialog.Level.NORMAL, "GAME PRESETS")
                .setItems(labels, (d, i) -> showPresetActions(names.get(i)))
                .setNegativeButton("CLOSE", null).show();
    }

    private void showPresetActions(String name) {
        Configuration c = readPreset(name);
        StarkDialog.Builder builder = StarkDialog.builder(this, StarkDialog.Level.NORMAL, name)
                .setMessage(c == null ? "Profile unavailable" : c.gameName + "\nDuration: " + c.duration
                        + " min\nStart delay: " + c.delay + " s\nMode: " + c.mode.name())
                .setNegativeButton("CANCEL", null)
                .setNeutralButton("DELETE", (d, w) -> confirmDeletePreset(name));
        if (c != null) builder.setPositiveButton("LOAD", (d, w) -> {
            editGameName.setText(c.gameName);
            editGameDuration.setText(String.valueOf(c.duration));
            editGameDelay.setText(String.valueOf(c.delay));
            setGameMode(c.mode);
            editGameName.setError(null); editGameDuration.setError(null); editGameDelay.setError(null);
            selectedPreset = name;
            txtSetupStatus.setText("PRESET LOADED");
        });
        builder.show();
    }

    private void confirmDeletePreset(String name) {
        StarkDialog.builder(this, StarkDialog.Level.WARNING, "DELETE PRESET")
                .setMessage("Delete the saved profile " + name + "?")
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("DELETE", (d, w) -> {
                    presets.edit().remove(name).apply();
                    if (name.equals(selectedPreset)) selectedPreset = null;
                    txtSetupStatus.setText("PRESET DELETED");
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
        super.onWindowFocusChanged(hasFocus); if (hasFocus) enableFullscreen();
    }
}
