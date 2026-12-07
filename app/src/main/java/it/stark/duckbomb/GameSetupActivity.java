package it.stark.duckbomb;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class GameSetupActivity extends AppCompatActivity {
    private EditText editGameName, editGameDuration;
    private TextView txtSetupStatus;
    private View root;
    private SharedPreferences preferences;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(R.layout.activity_game_setup);
        root = findViewById(R.id.main);
        editGameName = findViewById(R.id.editGameName);
        editGameDuration = findViewById(R.id.editGameDuration);
        txtSetupStatus = findViewById(R.id.txtSetupStatus);
        configureLayout();
        enableFullscreen();
        preferences = getSharedPreferences("GameConfiguration", MODE_PRIVATE);
        if (savedInstanceState == null) loadConfiguration();
        root.requestFocus();
        findViewById(R.id.btnBack).setOnClickListener(v -> { hideKeyboard(); finish(); });
        findViewById(R.id.btnSave).setOnClickListener(v -> saveConfiguration(false));
        findViewById(R.id.btnPrepare).setOnClickListener(v -> saveConfiguration(true));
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

    private void loadConfiguration() {
        editGameName.setText(preferences.getString("gameName", "Operation 01"));
        editGameDuration.setText(String.valueOf(preferences.getInt("gameDuration", 20)));
    }

    private void saveConfiguration(boolean prepare) {
        String gameName = editGameName.getText().toString().trim();
        if (gameName.isEmpty()) { editGameName.setError("Enter a game name"); return; }
        int duration;
        try { duration = Integer.parseInt(editGameDuration.getText().toString().trim()); }
        catch (NumberFormatException e) { editGameDuration.setError("Invalid duration"); return; }
        if (duration < 1 || duration > 180) {
            editGameDuration.setError("Enter a duration between 1 and 180"); return;
        }
        preferences.edit().putString("gameName", gameName).putInt("gameDuration", duration).apply();
        hideKeyboard(); editGameName.clearFocus(); editGameDuration.clearFocus(); root.requestFocus();
        txtSetupStatus.setText("CONFIGURATION SAVED");
        if (prepare) {
            Intent intent = new Intent(this, GameActivity.class);
            intent.putExtra("gameName", gameName); intent.putExtra("gameDuration", duration);
            startActivity(intent);
        } else {
            Toast.makeText(this, "Configuration saved successfully", Toast.LENGTH_SHORT).show();
            enableFullscreen();
        }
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
