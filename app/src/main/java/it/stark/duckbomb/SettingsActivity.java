package it.stark.duckbomb;

import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class SettingsActivity extends StarkLocalizedActivity {
    private SharedPreferences prefs;
    private SeekBar brightness, volume;
    private TextView brightnessValue, volumeValue;
    private Switch animations, awake, welcomeVoice, announcements;
    private ToneGenerator tone;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean loading;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        enableFullscreen();
        prefs = StarkPreferences.get(this);
        android.widget.Button language = findViewById(R.id.btnLanguage);
        styleLanguageButton(language, StarkLocalizedActivity.selectedLanguage(this));
        language.setOnClickListener(v -> chooseLanguage());
        brightness = findViewById(R.id.seekBrightness);
        volume = findViewById(R.id.seekVolume);
        brightnessValue = findViewById(R.id.txtBrightness);
        volumeValue = findViewById(R.id.txtVolume);
        animations = findViewById(R.id.switchAnimation);
        awake = findViewById(R.id.switchAwake);
        welcomeVoice = findViewById(R.id.switchWelcomeVoice);
        announcements = findViewById(R.id.switchVoiceAnnouncements);
        TextView build = findViewById(R.id.txtVersionBuild);
        try {
            build.setText(getString(R.string.stark_l10n_173) + getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName);
        } catch (PackageManager.NameNotFoundException e) {
            build.setText(getString(R.string.stark_l10n_059));
        }
        loadValues();
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                int value = progress + 10;
                brightnessValue.setText(value + "%");
                if (!loading && fromUser) {
                    prefs.edit().putInt(StarkPreferences.BRIGHTNESS, value).apply();
                    StarkPreferences.applyDisplay(SettingsActivity.this);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                volumeValue.setText(value + "%");
                if (!loading && fromUser)
                    prefs.edit().putInt(StarkPreferences.VOLUME, value).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        animations.setOnCheckedChangeListener((button, checked) -> {
            if (!loading) prefs.edit().putBoolean(StarkPreferences.ANIMATION, checked).apply();
        });
        welcomeVoice.setOnCheckedChangeListener((button, checked) -> {
            if (!loading) prefs.edit().putBoolean(StarkPreferences.WELCOME_VOICE, checked).apply();
        });
        announcements.setOnCheckedChangeListener((button, checked) -> {
            if (!loading) prefs.edit().putBoolean(StarkPreferences.VOICE_ANNOUNCEMENTS, checked).apply();
        });
        awake.setOnCheckedChangeListener((button, checked) -> {
            if (!loading) {
                prefs.edit().putBoolean(StarkPreferences.AWAKE, checked).apply();
                StarkPreferences.applyDisplay(this);
            }
        });
        findViewById(R.id.btnSoundTest).setOnClickListener(v -> testSound());
        findViewById(R.id.btnSettingsBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnResetSettings).setOnClickListener(v -> confirmReset());
    }

    private void styleLanguageButton(android.widget.Button button, String code) {
        boolean italian = "it".equals(code);
        button.setText(italian ? R.string.stark_l10n_156 : R.string.stark_l10n_155);
        android.graphics.drawable.Drawable flag = androidx.core.content.ContextCompat.getDrawable(this,
                italian ? R.drawable.stark_flag_it : R.drawable.stark_flag_gb);
        if (flag != null) {
            float density = getResources().getDisplayMetrics().density;
            flag.setBounds(0, 0, Math.round(32*density), Math.round(22*density));
        }
        button.setCompoundDrawablesRelative(flag, null, null, null);
        button.setCompoundDrawablePadding(Math.round(12*getResources().getDisplayMetrics().density));
    }

    private void chooseLanguage() {
        android.widget.LinearLayout choices = new android.widget.LinearLayout(this);
        choices.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = Math.round(16*getResources().getDisplayMetrics().density);
        choices.setPadding(pad, pad, pad, pad);
        androidx.appcompat.app.AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL,
                getString(R.string.stark_l10n_154))
                .setCustomContent(choices).setNegativeButton(getString(R.string.stark_l10n_081), null).create();
        for (String code : new String[]{"en", "it"}) {
            android.widget.Button option = new android.widget.Button(this);
            styleLanguageButton(option, code);
            option.setTextColor(android.graphics.Color.WHITE);
            option.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    code.equals(StarkLocalizedActivity.selectedLanguage(this)) ? 0xFF35472D : 0xFF21262D));
            choices.addView(option, new android.widget.LinearLayout.LayoutParams(-1, -2));
            option.setOnClickListener(v -> {
                dialog.dismiss();
                if (!code.equals(StarkLocalizedActivity.selectedLanguage(this))) {
                    StarkLocalizedActivity.saveLanguage(this, code);
                    recreate();
                }
            });
        }
        StarkDialog.show(dialog, StarkDialog.Level.NORMAL);
    }

    private void loadValues() {
        loading = true;
        int b = Math.max(10, Math.min(100, prefs.getInt(StarkPreferences.BRIGHTNESS,
                StarkPreferences.DEFAULT_BRIGHTNESS)));
        int a = Math.max(0, Math.min(100, prefs.getInt(StarkPreferences.VOLUME,
                StarkPreferences.DEFAULT_VOLUME)));
        brightness.setProgress(b - 10);
        volume.setProgress(a);
        brightnessValue.setText(b + "%");
        volumeValue.setText(a + "%");
        animations.setChecked(prefs.getBoolean(StarkPreferences.ANIMATION, true));
        awake.setChecked(prefs.getBoolean(StarkPreferences.AWAKE, false));
        welcomeVoice.setChecked(prefs.getBoolean(StarkPreferences.WELCOME_VOICE, true));
        announcements.setChecked(prefs.getBoolean(StarkPreferences.VOICE_ANNOUNCEMENTS, true));
        loading = false;
        StarkPreferences.applyDisplay(this);
    }

    private void confirmReset() {
        StarkDialog.builder(this, StarkDialog.Level.CAUTION, getString(R.string.stark_l10n_060))
                .setMessage(getString(R.string.stark_l10n_105))
                .setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setPositiveButton(getString(R.string.stark_l10n_106), (dialog, which) -> {
                    prefs.edit().clear().apply();
                    loadValues();
                    StarkDialog.toast(this, getString(R.string.stark_l10n_107), Toast.LENGTH_SHORT, StarkDialog.Level.NORMAL);
                }).show();
    }

    private void testSound() {
        releaseTone();
        int value = volume.getProgress();
        if (value == 0) {
            StarkDialog.toast(this, getString(R.string.stark_l10n_108), Toast.LENGTH_SHORT, StarkDialog.Level.CAUTION);
            return;
        }
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, value);
            if (tone.startTone(ToneGenerator.TONE_PROP_BEEP, 160)) {
                handler.postDelayed(this::releaseTone, 350);
            } else {
                SystemLogStore.record(this,"AUDIO","Sound test rejected",null);
                releaseTone();
                StarkDialog.toast(this, getString(R.string.stark_l10n_109), Toast.LENGTH_SHORT, StarkDialog.Level.WARNING);
            }
        } catch (RuntimeException e) {
            SystemLogStore.record(this,"AUDIO","Sound test failed",e);
            releaseTone();
            StarkDialog.toast(this, getString(R.string.stark_l10n_109), Toast.LENGTH_SHORT, StarkDialog.Level.WARNING);
        }
    }

    private void releaseTone() {
        handler.removeCallbacksAndMessages(null);
        if (tone != null) {
            tone.release();
            tone = null;
        }
    }

    private void enableFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enableFullscreen();
    }

    @Override protected void onPause() {
        releaseTone();
        super.onPause();
    }
}
