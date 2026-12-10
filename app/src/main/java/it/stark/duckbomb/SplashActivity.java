package it.stark.duckbomb;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends StarkLocalizedActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ValueAnimator animator;
    private View brandContainer;
    private MediaPlayer welcomePlayer;
    private boolean animationEnabled, welcomeEnabled, delayFinished, voiceFinished;
    private boolean started, opening;
    private int volume;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences prefs = StarkPreferences.get(this);
        animationEnabled = prefs.getBoolean(StarkPreferences.ANIMATION, true);
        volume = Math.max(0, Math.min(100, prefs.getInt(StarkPreferences.VOLUME,
                StarkPreferences.DEFAULT_VOLUME)));
        welcomeEnabled = prefs.getBoolean(StarkPreferences.WELCOME_VOICE, true) && volume > 0;
        setContentView(R.layout.activity_splash);
        brandContainer = findViewById(R.id.brandContainer);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        enableFullscreen();
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (opening) return;
        if (!animationEnabled && !welcomeEnabled) {
            openMenu();
            return;
        }
        delayFinished = !animationEnabled;
        voiceFinished = !welcomeEnabled;
        ProgressBar progress = findViewById(R.id.progressLoading);
        TextView percentage = findViewById(R.id.txtPercentage);
        TextView loading = findViewById(R.id.txtLoading);
        brandContainer.setAlpha(animationEnabled ? 0f : 1f);
        if (animationEnabled) {
            brandContainer.animate().alpha(1f).setDuration(1000).start();
            progress.setProgress(0);
            percentage.setText("0%");
            loading.setText(getString(R.string.stark_l10n_078));
            animator = ValueAnimator.ofInt(0, 100);
            animator.setDuration(2200);
            animator.setInterpolator(new LinearInterpolator());
            animator.addUpdateListener(animation -> {
                int value = (int) animation.getAnimatedValue();
                progress.setProgress(value);
                percentage.setText(value + "%");
                if (value == 100) loading.setText(getString(R.string.stark_l10n_079));
            });
            animator.start();
            handler.postDelayed(() -> { delayFinished = true; maybeOpenMenu(); }, 2500);
        } else {
            progress.setProgress(100);
            percentage.setText("100%");
            loading.setText(getString(R.string.stark_l10n_079));
        }
        if (welcomeEnabled) playWelcome();
        maybeOpenMenu();
    }

    private void playWelcome() {
        try {
            welcomePlayer = MediaPlayer.create(this, R.raw.voice_welcome);
            if (welcomePlayer == null) { SystemLogStore.record(this,"AUDIO","Welcome audio unavailable",null); voiceFinished = true; return; }
            welcomePlayer.setVolume(volume / 100f, volume / 100f);
            welcomePlayer.setOnCompletionListener(player -> {
                if (welcomePlayer == player) finishVoice();
            });
            welcomePlayer.setOnErrorListener((player, what, extra) -> {
                SystemLogStore.record(this,"AUDIO","Welcome decoder error "+what+" / "+extra,null);
                if (welcomePlayer == player) finishVoice();
                return true;
            });
            // Fallback in case the decoder never sends a completion event.
            long timeout = Math.max(3000L, (long) welcomePlayer.getDuration() + 2000L);
            handler.postDelayed(() -> { if (!voiceFinished) finishVoice(); }, timeout);
            welcomePlayer.start();
        } catch (RuntimeException e) {
            Log.w("SplashActivity", "Welcome audio unavailable", e);
            SystemLogStore.record(this,"AUDIO","Welcome audio unavailable",e);
            releaseWelcome();
            voiceFinished = true;
        }
    }

    private void finishVoice() {
        releaseWelcome();
        voiceFinished = true;
        maybeOpenMenu();
    }

    private void releaseWelcome() {
        MediaPlayer player = welcomePlayer;
        welcomePlayer = null;
        if (player != null) player.release();
    }

    private void maybeOpenMenu() {
        if (started && delayFinished && voiceFinished) openMenu();
    }

    private void openMenu() {
        if (opening || isFinishing() || isDestroyed()) return;
        opening = true;
        handler.removeCallbacksAndMessages(null);
        startActivity(new Intent(this, MainActivity.class));
        if (animationEnabled) overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        else overridePendingTransition(0, 0);
        finish();
    }

    private void enableFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enableFullscreen();
    }

    @Override protected void onStop() {
        started = false;
        handler.removeCallbacksAndMessages(null);
        if (animator != null) { animator.cancel(); animator = null; }
        if (brandContainer != null) brandContainer.animate().cancel();
        releaseWelcome();
        super.onStop();
    }
}
