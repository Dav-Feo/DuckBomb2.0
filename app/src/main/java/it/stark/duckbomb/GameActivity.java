package it.stark.duckbomb;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.util.Log;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import java.util.Locale;
import java.util.UUID;

/** Local game session clock with multimedia feedback only. */
public class GameActivity extends AppCompatActivity {
    private enum State { STANDBY, PRE_GAME, ACTIVE, PAUSED, EXPIRED }
    private static final int WHITE = Color.WHITE;
    private static final int GREEN = Color.rgb(145, 170, 120);
    private static final int AMBER = Color.rgb(229, 186, 104);
    private static final int BLUE = Color.rgb(87, 155, 213);
    private static final int RED = Color.rgb(255, 53, 53);
    private static final int RED_DIM = Color.rgb(195, 40, 40);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private State state = State.STANDBY;
    private long totalMs, remainingMs, deadlineMs, preGameMs;
    private int delaySeconds = 60;
    private TextView timer, label, status, message, detail;
    private ProgressBar progress;
    private Button primary, end, delayValue, autoStart;
    private View autoPanel, keyboardPanel;
    // Standalone keyboard UI preview; no game-state or hardware integration.
    private final StringBuilder previewInput = new StringBuilder();
    private TextView previewCode;
    private boolean foreground;
    private ToneGenerator gameTone;
    private int gameVolume;
    private MediaPlayer voicePlayer;
    private boolean voiceEnabled;
    private State lastAudioState;
    private long lastAudioSecond = -1L;
    // Local history metadata only; independent of the session clock and audio.
    private String sessionId, sessionName;
    private long sessionOpenedAt;
    private int sessionPauses;
    private boolean sessionPlayed, sessionRecorded;
    private boolean leavingSession;
    private long lastCheckpoint = -1L, lastBatteryCheck = -1L;
    private State checkpointState;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            long now=SystemClock.elapsedRealtime();
            if (lastBatteryCheck<0 || now-lastBatteryCheck>=30000L) {
                lastBatteryCheck=now;
                BatteryWarning.check(GameActivity.this,false);
            }
            if (foreground) handler.postDelayed(this, 100);
        }
    };

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_game);
        String operation = getIntent().getStringExtra("gameName");
        if (operation == null || operation.trim().isEmpty()) operation = "Operation 01";
        int minutes = Math.max(1, Math.min(180, getIntent().getIntExtra("gameDuration", 20)));
        sessionName = operation;
        sessionId = UUID.randomUUID().toString();
        sessionOpenedAt = System.currentTimeMillis();
        totalMs = minutes * 60_000L;
        remainingMs = totalMs;
        delaySeconds = Math.max(1, Math.min(3600, getIntent().getIntExtra("gameDelay", 60)));
        if (saved != null) {
            sessionName = saved.getString("logName", sessionName);
            operation = sessionName;
            totalMs = saved.getLong("logTotal", totalMs);
            state = State.valueOf(saved.getString("state", State.STANDBY.name()));
            remainingMs = saved.getLong("remainingMs", totalMs);
            deadlineMs = saved.getLong("deadlineMs", 0L);
            preGameMs = saved.getLong("preGameMs", 0L);
            delaySeconds = saved.getInt("delaySeconds", 60);
            sessionId = saved.getString("logId", sessionId);
            sessionOpenedAt = saved.getLong("logOpened", sessionOpenedAt);
            sessionPauses = saved.getInt("logPauses", 0);
            sessionPlayed = saved.getBoolean("logPlayed", false);
            sessionRecorded = saved.getBoolean("logRecorded", false);
        }
        if (saved == null && getIntent().hasExtra("recoverSessionId")) {
            SessionRecoveryStore.Entry entry=SessionRecoveryStore.read(this);
            if (entry!=null && entry.id.equals(getIntent().getStringExtra("recoverSessionId"))) {
                operation=entry.name; sessionName=entry.name; sessionId=entry.id;
                sessionOpenedAt=entry.opened; totalMs=entry.total; remainingMs=entry.remaining;
                sessionPauses=entry.pauses; delaySeconds=entry.delay; sessionPlayed=true;
                deadlineMs=0; state=State.PAUSED;
                SystemLogStore.record(this,"RECOVERY","Session restored in standby",null);
            } else {
                finish(); return;
            }
        }
        // A recreated screen must never automatically resume a running simulation.
        if (state==State.ACTIVE) { state=State.PAUSED; deadlineMs=0; sessionPauses++; }
        if (state==State.PRE_GAME) { state=State.STANDBY; deadlineMs=0; }
        ((TextView) findViewById(R.id.txtOperation)).setText(operation);
        timer = findViewById(R.id.txtGameTimer);
        label = findViewById(R.id.txtTimerLabel);
        status = findViewById(R.id.txtGameState);
        message = findViewById(R.id.txtGameMessage);
        detail = findViewById(R.id.txtGameDetail);
        progress = findViewById(R.id.gameProgress);
        primary = findViewById(R.id.btnGamePrimary);
        end = findViewById(R.id.btnEndSession);
        autoPanel = findViewById(R.id.autoPanel);
        keyboardPanel = findViewById(R.id.keyboardPanel);
        delayValue = findViewById(R.id.btnDelayValue);
        autoStart = findViewById(R.id.btnAutoStart);
        primary.setOnClickListener(v -> primaryAction());
        end.setOnClickListener(v -> confirmEnd());
        findViewById(R.id.btnDelayMinus).setOnClickListener(v -> setDelay(delaySeconds - 10));
        findViewById(R.id.btnDelayPlus).setOnClickListener(v -> setDelay(delaySeconds + 10));
        delayValue.setOnClickListener(v -> editDelay());
        findViewById(R.id.btnPreset30).setOnClickListener(v -> setDelay(30));
        findViewById(R.id.btnPreset60).setOnClickListener(v -> setDelay(60));
        findViewById(R.id.btnPreset120).setOnClickListener(v -> setDelay(120));
        findViewById(R.id.btnPreset300).setOnClickListener(v -> setDelay(300));
        autoStart.setOnClickListener(v -> {
            if (state != State.STANDBY) return;
            preGameMs = delaySeconds * 1000L;
            deadlineMs = SystemClock.elapsedRealtime() + preGameMs;
            state = State.PRE_GAME;
            refresh();
        });
        setupKeyboardPreview();
        setDelay(delaySeconds);
        enableFullscreen();
        refresh();
    }

    private void setupKeyboardPreview() {
        previewCode = findViewById(R.id.txtPreviewCode);
        ViewGroup keyboard = findViewById(R.id.keyboardPreview);
        for (int i = 0; i < keyboard.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) keyboard.getChildAt(i);
            for (int k = 0; k < row.getChildCount(); k++) {
                View key = row.getChildAt(k);
                if (!(key instanceof Button)) continue;
                final String character = ((Button) key).getText().toString();
                key.setOnClickListener(v -> {
                    if (previewInput.length() < 6) {
                        previewInput.append(character);
                        updateKeyboardPreview();
                    }
                });
            }
        }
        findViewById(R.id.btnPreviewClear).setOnClickListener(v -> {
            previewInput.setLength(0);
            updateKeyboardPreview();
        });
        findViewById(R.id.btnPreviewDelete).setOnClickListener(v -> {
            if (previewInput.length() > 0) {
                previewInput.deleteCharAt(previewInput.length() - 1);
                updateKeyboardPreview();
            }
        });
        updateKeyboardPreview();
    }

    private void updateKeyboardPreview() {
        StringBuilder display = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) display.append(' ');
            display.append(i < previewInput.length() ? previewInput.charAt(i) : '–');
        }
        previewCode.setText(display.toString());
    }

    private void setDelay(int seconds) {
        delaySeconds = Math.max(1, Math.min(3600, seconds));
        delayValue.setText(delaySeconds + " s");
        autoStart.setText("LUCE VERDE TRA " + delaySeconds + " SECONDI");
    }

    private void editDelay() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setText(String.valueOf(delaySeconds));
        input.selectAll();
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL, "Luce verde automatica")
                .setMessage("Inserisci un ritardo da 1 a 3600 secondi.")
                .setView(input).setNegativeButton("Annulla", null)
                .setPositiveButton("Conferma", null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    int n = Integer.parseInt(input.getText().toString().trim());
                    if (n < 1 || n > 3600) throw new NumberFormatException();
                    setDelay(n);
                    dialog.dismiss();
                } catch (NumberFormatException e) { input.setError("Da 1 a 3600 secondi"); }
            });
            input.requestFocus();
            if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        });
        StarkDialog.show(dialog, StarkDialog.Level.NORMAL);
    }

    private void primaryAction() {
        State before = state;
        refresh();
        if (before != state) return;
        long now = SystemClock.elapsedRealtime();
        switch (state) {
            case STANDBY:
            case PAUSED:
                deadlineMs = now + remainingMs;
                state = State.ACTIVE;
                break;
            case PRE_GAME:
                deadlineMs = 0;
                state = State.STANDBY;
                break;
            case ACTIVE:
                remainingMs = Math.max(0, deadlineMs - now);
                deadlineMs = 0;
                state = remainingMs > 0 ? State.PAUSED : State.EXPIRED;
                if (state == State.PAUSED) sessionPauses++;
                break;
            case EXPIRED:
                returnToMenu();
                return;
        }
        refresh();
    }

    private void refresh() {
        long now = SystemClock.elapsedRealtime();
        if (state == State.PRE_GAME && now >= deadlineMs) {
            // Start the local session at the scheduled instant, not at the next UI tick.
            deadlineMs += remainingMs;
            state = State.ACTIVE;
        }
        if (state == State.ACTIVE) {
            remainingMs = Math.max(0, deadlineMs - now);
            if (remainingMs == 0) state = State.EXPIRED;
        }
        if (state == State.ACTIVE || state == State.PAUSED || state == State.EXPIRED) {
            sessionPlayed = true;
        }
        updateGameAudio();
        long shown = state == State.PRE_GAME ? Math.max(0, deadlineMs - now) : remainingMs;
        int color = WHITE;
        String stateLabel = "STANDBY", hint = "WAITING FOR GREEN LIGHT", action = "LUCE VERDE!";
        int actionColor = Color.rgb(53, 71, 45);
        switch (state) {
            case PRE_GAME:
                color = AMBER; stateLabel = "PRE-GAME";
                hint = "LUCE VERDE IN AUTOMATICO"; action = "CANCEL AUTO START";
                actionColor = Color.rgb(33, 38, 45); break;
            case ACTIVE:
                color = GREEN; stateLabel = "ACTIVE"; hint = "GAME IN PROGRESS";
                action = "STANDBY"; actionColor = Color.rgb(33, 38, 45);
                if (remainingMs <= 30_000L) {
                    color = RED; hint = "TIME CRITICAL";
                }
                break;
            case PAUSED:
                color = BLUE; stateLabel = "STANDBY"; hint = "GAME ON STANDBY"; break;
            case EXPIRED:
                color = RED; stateLabel = "EXPIRED"; hint = "TIME EXPIRED";
                action = "BACK TO MENU"; actionColor = Color.rgb(33, 38, 45); break;
            default: break;
        }
        boolean critical = state == State.ACTIVE && remainingMs <= 30_000L;
        // Gentle 1 Hz contrast pulse: the numbers never disappear.
        timer.setTextColor(critical && now % 1000L >= 500L ? RED_DIM : color);
        setTextIfChanged(timer, formatTime(shown));
        label.setText(state == State.PRE_GAME ? "LUCE VERDE IN" : "TIME REMAINING");
        status.setText("● " + stateLabel);
        status.setTextColor(state == State.STANDBY ? AMBER : color);
        message.setText(hint);
        message.setTextColor(state == State.STANDBY ? AMBER : color);
        detail.setText(state == State.PRE_GAME ? "GAME DURATION: " + formatTime(remainingMs)
                : "AIRSOFT SIMULATION  /  LOCAL SESSION");
        long denominator = state == State.PRE_GAME ? preGameMs : totalMs;
        progress.setProgress((int) Math.max(0, Math.min(1000,
                Math.round(1000.0 * shown / Math.max(1L, denominator)))));
        progress.setProgressTintList(ColorStateList.valueOf(color));
        primary.setText(action);
        primary.setBackgroundTintList(ColorStateList.valueOf(actionColor));
        autoPanel.setVisibility(state == State.STANDBY ? View.VISIBLE : View.GONE);
        // Presentation only: show the standalone keyboard preview during active play.
        keyboardPanel.setVisibility(state == State.ACTIVE ? View.VISIBLE : View.GONE);
        end.setVisibility(state == State.EXPIRED ? View.GONE : View.VISIBLE);
        if (state == State.EXPIRED) {
            saveSessionHistory(true);
            if (sessionRecorded) SessionRecoveryStore.clear(this,sessionId);
        } else if (sessionPlayed && !leavingSession && foreground) {
            saveCheckpoint(false);
        }
    }

    private void saveCheckpoint(boolean force) {
        if (!sessionPlayed || sessionRecorded || remainingMs<=0 || leavingSession) return;
        if (state!=State.ACTIVE && state!=State.PAUSED) return;
        long now=SystemClock.elapsedRealtime();
        if (!force && checkpointState==state && (state==State.PAUSED || now-lastCheckpoint<5000L)) return;
        lastCheckpoint=now; checkpointState=state;
        if (!SessionRecoveryStore.save(this,sessionId,sessionName,totalMs,remainingMs,sessionOpenedAt,sessionPauses,delaySeconds)) {
            SystemLogStore.record(this,"RECOVERY","Checkpoint write failed",null);
        }
    }

    // Local audio cues; no hardware control.
    private void updateGameAudio() {
        if (!foreground) return;
        long second = (Math.max(0L, remainingMs) + 999L) / 1000L;
        State previous = lastAudioState;
        long previousSecond = lastAudioSecond;
        lastAudioState = state;
        lastAudioSecond = second;

        if (previous == State.ACTIVE && state == State.EXPIRED) {
            playLocalAudio(R.raw.sfx_explosion);
            playGameTone(ToneGenerator.TONE_DTMF_0, 5000);
            return;
        }
        if (state != State.ACTIVE) {
            if (previous == State.ACTIVE) {
                releaseVoice();
                if (gameTone != null) gameTone.stopTone();
            }
            return;
        }
        // If a session starts at an announcement mark, announce it once.
        if (previous == State.STANDBY || previous == State.PRE_GAME) {
            playAnnouncement(second);
            return;
        }
        // Resume without repeating an announcement already reached.
        if (previous != State.ACTIVE || second >= previousSecond || second == 0L) return;
        if (playAnnouncement(second)) return;
        if (voicePlayer != null) return;
        if (second <= 30L) {
            playGameTone(ToneGenerator.TONE_DTMF_9, 150);
        } else if (second % 5L == 0L) {
            playGameTone(ToneGenerator.TONE_DTMF_1, 1000);
        }
    }

    private boolean playAnnouncement(long second) {
        if (!voiceEnabled || gameVolume == 0) return false;
        final int resource;
        if (second == 180L) resource = R.raw.voice_three_minutes;
        else if (second == 120L) resource = R.raw.voice_two_minutes;
        else if (second == 60L) resource = R.raw.voice_one_minute;
        else if (second == 30L) resource = R.raw.voice_thirty_seconds;
        else return false;
        return playLocalAudio(resource);
    }

    // Play a packaged audio effect or voice clip through the media stream.
    private boolean playLocalAudio(int resource) {
        releaseVoice();
        if (gameVolume == 0) return false;
        try {
            if (gameTone != null) gameTone.stopTone();
            voicePlayer = MediaPlayer.create(this, resource);
            if (voicePlayer == null) {
                SystemLogStore.record(this,"AUDIO","MediaPlayer unavailable",null);
                return false;
            }
            voicePlayer.setVolume(gameVolume / 100f, gameVolume / 100f);
            voicePlayer.setOnCompletionListener(player -> {
                if (voicePlayer == player) releaseVoice();
            });
            voicePlayer.setOnErrorListener((player, what, extra) -> {
                SystemLogStore.record(this,"AUDIO","Decoder error "+what+" / "+extra,null);
                if (voicePlayer == player) releaseVoice();
                return true;
            });
            voicePlayer.start();
            return true;
        } catch (RuntimeException e) {
            Log.w("GameActivity", "Local audio unavailable", e);
            SystemLogStore.record(this,"AUDIO","Local audio unavailable",e);
            releaseVoice();
            return false;
        }
    }

    private void releaseVoice() {
        MediaPlayer player = voicePlayer;
        voicePlayer = null;
        if (player != null) player.release();
    }

    private void prepareGameAudio() {
        releaseGameAudio();
        gameVolume = Math.max(0, Math.min(100, StarkPreferences.get(this)
                .getInt(StarkPreferences.VOLUME, StarkPreferences.DEFAULT_VOLUME)));
        voiceEnabled = StarkPreferences.get(this)
                .getBoolean(StarkPreferences.VOICE_ANNOUNCEMENTS, true);
        if (gameVolume == 0) return;
        try {
            gameTone = new ToneGenerator(AudioManager.STREAM_MUSIC, gameVolume);
        } catch (RuntimeException e) {
            Log.w("GameActivity", "Game audio unavailable", e);
            SystemLogStore.record(this,"AUDIO","Tone generator unavailable",e);
        }
    }

    private void playGameTone(int type, int durationMs) {
        if (gameTone == null) return;
        try {
            if (!gameTone.startTone(type, durationMs)) {
                SystemLogStore.record(this,"AUDIO","Tone playback rejected",null);
            }
        } catch (RuntimeException e) {
            Log.w("GameActivity", "Could not play game sound", e);
            SystemLogStore.record(this,"AUDIO","Tone playback failed",e);
            releaseToneOnly();
        }
    }

    private void releaseGameAudio() {
        releaseVoice();
        releaseToneOnly();
    }

    private void releaseToneOnly() {
        if (gameTone != null) {
            try {
                gameTone.release();
            } finally {
                gameTone = null;
            }
        }
    }

    private void setTextIfChanged(TextView v, String value) {
        if (!value.contentEquals(v.getText())) v.setText(value);
    }

    private String formatTime(long ms) {
        long seconds = (Math.max(0L, ms) + 999L) / 1000L;
        return String.format(Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L);
    }

    private void confirmEnd() {
        if (state == State.EXPIRED) { returnToMenu(); return; }
        StarkDialog.builder(this, StarkDialog.Level.WARNING, "END SESSION")
                .setMessage("Terminare la sessione di gioco?")
                .setNegativeButton("CANCEL", null)
                .setPositiveButton("END SESSION", (d, w) -> returnToMenu()).show();
    }

    private void saveSessionHistory(boolean completed) {
        if (!sessionPlayed || sessionRecorded) return;
        long played = Math.max(0L, Math.min(totalMs, totalMs - remainingMs));
        sessionRecorded = SessionLogStore.record(this, sessionId, sessionName,
                sessionOpenedAt, totalMs, played, sessionPauses, completed);
    }

    private void returnToMenu() {
        refresh();
        saveSessionHistory(state == State.EXPIRED);
        leavingSession=true;
        SessionRecoveryStore.clear(this,sessionId);
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    @Override public void onBackPressed() { confirmEnd(); }
    @Override protected void onStart() {
        super.onStart();
        if (isFinishing()) return;
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prepareGameAudio();
        lastAudioState = null;
        lastAudioSecond = -1L;
        foreground = true;
        handler.removeCallbacks(tick);
        tick.run();
    }
    @Override protected void onStop() {
        foreground = false;
        handler.removeCallbacks(tick);
        if (!leavingSession && !isFinishing()) {
            if (state==State.ACTIVE) {
                remainingMs=Math.max(0L,deadlineMs-SystemClock.elapsedRealtime());
                deadlineMs=0;
                if (remainingMs>0) { state=State.PAUSED; sessionPauses++; saveCheckpoint(true); }
                else { state=State.EXPIRED; saveSessionHistory(true); if (sessionRecorded) SessionRecoveryStore.clear(this,sessionId); }
            } else if (state==State.PRE_GAME) {
                state=State.STANDBY; deadlineMs=0;
            } else if (state==State.PAUSED) saveCheckpoint(true);
        }
        releaseGameAudio();
        lastAudioState = null;
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        if (isFinishing()) { super.onSaveInstanceState(out); return; }
        refresh();
        out.putString("state", state.name()); out.putLong("remainingMs", remainingMs);
        out.putLong("deadlineMs", deadlineMs); out.putLong("preGameMs", preGameMs);
        out.putInt("delaySeconds", delaySeconds);
        out.putString("logId", sessionId);
        out.putString("logName", sessionName);
        out.putLong("logTotal", totalMs);
        out.putLong("logOpened", sessionOpenedAt);
        out.putInt("logPauses", sessionPauses);
        out.putBoolean("logPlayed", sessionPlayed);
        out.putBoolean("logRecorded", sessionRecorded);
        super.onSaveInstanceState(out);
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
