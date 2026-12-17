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
public class GameActivity extends StarkLocalizedActivity {
    private enum State { STANDBY, PRE_GAME, ACTIVE, PAUSED, EXPIRED, SUCCESS, INCORRECT }
    private static final int WHITE = Color.WHITE;
    private static final int GREEN = Color.rgb(145, 170, 120);
    private static final int AMBER = Color.rgb(229, 186, 104);
    private static final int BLUE = Color.rgb(87, 155, 213);
    private static final int RED = Color.rgb(255, 53, 53);
    private static final int RED_DIM = Color.rgb(195, 40, 40);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object successAudioToken = new Object();
    private State state = State.STANDBY;
    private long totalMs, remainingMs, deadlineMs, preGameMs;
    private int delaySeconds = 60;
    private TextView timer, label, status, message, detail;
    private ProgressBar progress, rotationProgress;
    private View rotationPanel;
    private TextView rotationTimer;
    private Button primary, end, delayValue, autoStart;
    private View autoPanel, keyboardPanel, gameBody, resultPanel;
    private TextView resultOperation, resultDuration, resultPlayed, resultPauses;
    // Local software-only training puzzle.
    private final StringBuilder previewInput = new StringBuilder();
    private TextView previewCode;
    private Button submit;
    private boolean foreground;
    private ToneGenerator gameTone;
    private int gameVolume;
    private MediaPlayer voicePlayer;
    private boolean voiceEnabled;
    private State lastAudioState;
    private long lastAudioSecond = -1L;
    // Local history metadata only; independent of the session clock and audio.
    private String sessionId, sessionName;
    private GameMode gameMode = GameMode.STANDARD;
    private long sessionOpenedAt;
    private int sessionPauses;
    private boolean sessionPlayed, sessionRecorded;
    private String sessionNoticeStatus = "IDLE";
    private static final long SESSION_NOTICE_RETRY_MS = 3000L;
    private long nextSessionNoticeAttempt;
    private SessionNoticePublisher.Attempt sessionNoticeAttempt;
    private String lastLoggedNoticeResult = "";
    // Public label for the local software puzzle in Standard mode.
    private String publicSessionLabel = "";
    private int publicLabelFeedback;
    // Advanced uses a reproducible sequence tied to elapsed active play, not wall time.
    private String advancedSeed = "";
    private AdvancedLabelSequence advancedLabels;
    private int advancedSlot = -1;
    private boolean advancedCheckpointReady;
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
        gameMode = GameMode.from(getIntent().getStringExtra("gameMode"));
        sessionId = UUID.randomUUID().toString();
        sessionOpenedAt = System.currentTimeMillis();
        totalMs = minutes * 60_000L;
        remainingMs = totalMs;
        delaySeconds = Math.max(1, Math.min(3600, getIntent().getIntExtra("gameDelay", 60)));
        if (saved != null) {
            sessionName = saved.getString("logName", sessionName);
            gameMode = GameMode.from(saved.getString("gameMode", gameMode.name()));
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
            sessionNoticeStatus = saved.getString("sessionNoticeStatus", "IDLE");
            advancedSeed = saved.getString("advancedSeed", "");
            if ("SENDING".equals(sessionNoticeStatus)) sessionNoticeStatus = "UNKNOWN";
        }
        if (saved == null && getIntent().hasExtra("recoverSessionId")) {
            SessionRecoveryStore.Entry entry=SessionRecoveryStore.read(this);
            if (entry!=null && entry.id.equals(getIntent().getStringExtra("recoverSessionId"))) {
                operation=entry.name; sessionName=entry.name; sessionId=entry.id;
                sessionOpenedAt=entry.opened; totalMs=entry.total; remainingMs=entry.remaining;
                sessionPauses=entry.pauses; delaySeconds=entry.delay; sessionPlayed=true;
                gameMode=entry.mode;
                if (usesPublicLabel()) sessionNoticeStatus = "UNKNOWN";
                advancedSeed = entry.advancedSeed;
                deadlineMs=0; state=State.PAUSED;
                SystemLogStore.record(this,"RECOVERY","Session restored in standby",null);
            } else {
                finish(); return;
            }
        }
        if (saved != null && gameMode == GameMode.ADVANCED && sessionPlayed
                && (state == State.ACTIVE || state == State.PAUSED)) {
            // onStop may have persisted a newer checkpoint than the instance-state bundle.
            SessionRecoveryStore.Entry entry = SessionRecoveryStore.read(this);
            if (entry != null && sessionId.equals(entry.id) && entry.mode == GameMode.ADVANCED
                    && AdvancedLabelSequence.validSeed(entry.advancedSeed) && entry.remaining <= remainingMs) {
                remainingMs = entry.remaining;
                advancedSeed = entry.advancedSeed;
                sessionPauses = Math.max(sessionPauses, entry.pauses);
            }
        }
        if (gameMode == GameMode.STANDARD && sessionPlayed) {
            android.content.SharedPreferences labels = getSharedPreferences("public_session_label", MODE_PRIVATE);
            if (sessionId.equals(labels.getString("session", ""))) {
                String previous = labels.getString("label", "");
                if (PublicLabelCheck.valid(previous)) publicSessionLabel = previous;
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
        rotationPanel = findViewById(R.id.advancedRotationPanel);
        rotationTimer = findViewById(R.id.txtAdvancedRotationTimer);
        rotationProgress = findViewById(R.id.advancedRotationProgress);
        primary = findViewById(R.id.btnGamePrimary);
        end = findViewById(R.id.btnEndSession);
        autoPanel = findViewById(R.id.autoPanel);
        keyboardPanel = findViewById(R.id.keyboardPanel);
        gameBody = findViewById(R.id.gameBody);
        resultPanel = findViewById(R.id.resultPanel);
        resultOperation = resultPanel.findViewById(R.id.resultOperation);
        resultDuration = resultPanel.findViewById(R.id.resultDuration);
        resultPlayed = resultPanel.findViewById(R.id.resultPlayed);
        resultPauses = resultPanel.findViewById(R.id.resultPauses);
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
        submit = findViewById(R.id.btnPreviewSubmit);
        submit.setOnClickListener(v -> {
            if (usesPublicLabel()) checkPublicLabel();
            else submitTrainingAnswer();
        });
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
        updateSubmit();
    }

    private boolean usesPublicLabel() {
        return gameMode == GameMode.STANDARD || gameMode == GameMode.ADVANCED;
    }

    private void updateSubmit() {
        boolean supported = gameMode == GameMode.TRAINING
                || (usesPublicLabel() && PublicLabelCheck.valid(publicSessionLabel)
                    && (gameMode != GameMode.ADVANCED || advancedCheckpointReady));
        boolean enabled = state == State.ACTIVE && supported && previewInput.length() == 6;
        submit.setEnabled(enabled);
        submit.setAlpha(enabled ? 1f : 0.55f);
    }

    private void checkPublicLabel() {
        refresh(); // Deadline takes priority over a late answer, just as in Training.
        if (!usesPublicLabel() || state != State.ACTIVE
                || previewInput.length() != 6 || !PublicLabelCheck.valid(publicSessionLabel)
                || (gameMode == GameMode.ADVANCED && !advancedCheckpointReady)) return;
        boolean matches = PublicLabelCheck.matches(publicSessionLabel, previewInput.toString());
        publicLabelFeedback = matches ? R.string.public_label_check_match : R.string.public_label_check_mismatch;
        previewInput.setLength(0);
        completeLocalPuzzle(matches);
        updateKeyboardPreview();
    }

    private boolean isResult() {
        return state == State.EXPIRED || state == State.SUCCESS || state == State.INCORRECT;
    }

    private void submitTrainingAnswer() {
        refresh(); // Deadline takes priority over a late answer.
        if (state != State.ACTIVE || gameMode != GameMode.TRAINING
                || previewInput.length() != 6) return;
        completeLocalPuzzle("STARK1".contentEquals(previewInput));
    }

    // Both local game modes use the same terminal state, audio, and history path.
    private void completeLocalPuzzle(boolean correct) {
        if (state != State.ACTIVE) return;
        deadlineMs = 0L;
        state = correct ? State.SUCCESS : State.INCORRECT;
        refresh();
    }

    private void setDelay(int seconds) {
        delaySeconds = Math.max(1, Math.min(3600, seconds));
        delayValue.setText(delaySeconds + " s");
        autoStart.setText(getString(R.string.stark_l10n_197) + delaySeconds + getString(R.string.stark_l10n_198));
    }

    private void editDelay() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setText(String.valueOf(delaySeconds));
        input.selectAll();
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        AlertDialog dialog = StarkDialog.builder(this, StarkDialog.Level.NORMAL, getString(R.string.stark_l10n_164))
                .setMessage(getString(R.string.stark_l10n_165))
                .setView(input).setNegativeButton(getString(R.string.stark_l10n_166), null)
                .setPositiveButton(getString(R.string.stark_l10n_167), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    int n = Integer.parseInt(input.getText().toString().trim());
                    if (n < 1 || n > 3600) throw new NumberFormatException();
                    setDelay(n);
                    dialog.dismiss();
                } catch (NumberFormatException e) { input.setError(getString(R.string.stark_l10n_168)); }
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
            case SUCCESS:
            case INCORRECT:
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
        boolean firstStandardStart = state == State.ACTIVE && !sessionPlayed
                && gameMode == GameMode.STANDARD;
        if (state == State.ACTIVE || state == State.PAUSED || isResult()) {
            sessionPlayed = true;
        }
        if (firstStandardStart) initializeSessionNotice();
        if (gameMode == GameMode.ADVANCED && (state == State.ACTIVE || state == State.PAUSED)) {
            updateAdvancedLabel();
        }
        updateSessionNotice(now);
        updateGameAudio();
        long shown = state == State.PRE_GAME ? Math.max(0, deadlineMs - now) : remainingMs;
        int color = WHITE;
        String stateLabel = "STANDBY", hint = getString(R.string.stark_l10n_029), action = getString(R.string.stark_l10n_162);
        int actionColor = Color.rgb(53, 71, 45);
        switch (state) {
            case PRE_GAME:
                color = AMBER; stateLabel = getString(R.string.stark_l10n_110);
                hint = getString(R.string.stark_l10n_169); action = getString(R.string.stark_l10n_111);
                actionColor = Color.rgb(33, 38, 45); break;
            case ACTIVE:
                color = GREEN; stateLabel = getString(R.string.stark_l10n_112); hint = getString(R.string.stark_l10n_113);
                action = "STANDBY"; actionColor = Color.rgb(33, 38, 45);
                if (remainingMs <= 30_000L) {
                    color = RED; hint = getString(R.string.stark_l10n_114);
                }
                break;
            case PAUSED:
                color = BLUE; stateLabel = "STANDBY"; hint = getString(R.string.stark_l10n_115); break;
            case SUCCESS:
                color = GREEN; stateLabel = getString(R.string.stark_l10n_157); hint = getString(R.string.stark_l10n_063);
                action = getString(R.string.stark_l10n_023); break;
            case INCORRECT:
                color = RED; stateLabel = getString(R.string.stark_l10n_158); hint = getString(R.string.stark_l10n_116);
                action = getString(R.string.stark_l10n_023); break;
            case EXPIRED:
                color = RED; stateLabel = getString(R.string.stark_l10n_159); hint = getString(R.string.stark_l10n_074);
                action = getString(R.string.stark_l10n_023); actionColor = Color.rgb(33, 38, 45); break;
            default: break;
        }
        boolean critical = state == State.ACTIVE && remainingMs <= 30_000L;
        // Gentle 1 Hz contrast pulse: the numbers never disappear.
        timer.setTextColor(critical && now % 1000L >= 500L ? RED_DIM : color);
        setTextIfChanged(timer, formatTime(shown));
        label.setText(state == State.PRE_GAME ? getString(R.string.stark_l10n_170) : getString(R.string.stark_l10n_028));
        status.setText("● " + stateLabel);
        status.setTextColor(state == State.STANDBY ? AMBER : color);
        message.setText(hint);
        message.setTextColor(state == State.STANDBY ? AMBER : color);
        String modeDetail = state == State.PRE_GAME
                ? getString(R.string.stark_l10n_182) + gameMode.name() + getString(R.string.stark_l10n_183) + formatTime(remainingMs)
                : getString(R.string.stark_l10n_184) + gameMode.name();
        if (usesPublicLabel() && sessionPlayed) {
            modeDetail += "\n" + getString(sessionNoticeStatusResource());
            if (canPublishSessionNotice() && !"ACKNOWLEDGED".equals(sessionNoticeStatus)
                    && !"SENDING".equals(sessionNoticeStatus)) {
                modeDetail += " · " + getString(R.string.session_notice_retrying);
            }
            if (!PublicLabelCheck.valid(publicSessionLabel)) {
                modeDetail += " · " + getString(R.string.public_label_check_unavailable);
            } else if (publicLabelFeedback != 0) {
                modeDetail += " · " + getString(publicLabelFeedback);
            }
        }
        setTextIfChanged(detail, modeDetail);
        long denominator = state == State.PRE_GAME ? preGameMs : totalMs;
        progress.setProgress((int) Math.max(0, Math.min(1000,
                Math.round(1000.0 * shown / Math.max(1L, denominator)))));
        progress.setProgressTintList(ColorStateList.valueOf(color));
        renderRotationCountdown(now);
        primary.setText(action);
        primary.setBackgroundTintList(ColorStateList.valueOf(actionColor));
        autoPanel.setVisibility(state == State.STANDBY ? View.VISIBLE : View.GONE);
        // The local keyboard is visible only during active play.
        keyboardPanel.setVisibility(state == State.ACTIVE ? View.VISIBLE : View.GONE);
        end.setVisibility(isResult() ? View.GONE : View.VISIBLE);
        updateSubmit();
        renderResultPanel();
        if (isResult()) {
            saveSessionHistory(true);
            if (sessionRecorded) SessionRecoveryStore.clear(this,sessionId);
        } else if (sessionPlayed && !leavingSession && foreground) {
            saveCheckpoint(false);
        }
    }

    // A view of the existing active-play clock, not a second independent timer.
    private void renderRotationCountdown(long now) {
        boolean visible = gameMode == GameMode.ADVANCED
                && (state == State.ACTIVE || state == State.PAUSED);
        rotationPanel.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        long left = AdvancedLabelSequence.untilNextSlotMs(totalMs, remainingMs);
        int color = left <= 5_000L ? RED : left <= 15_000L ? AMBER : GREEN;
        boolean pulse = state == State.ACTIVE && left <= 5_000L && now % 1000L >= 500L;
        rotationTimer.setTextColor(pulse ? RED_DIM : color);
        setTextIfChanged(rotationTimer, formatTime(left));
        rotationProgress.setProgress((int)(1000L * left / AdvancedLabelSequence.INTERVAL_MS));
        rotationProgress.setProgressTintList(ColorStateList.valueOf(pulse ? RED_DIM : color));
    }

    // One identifier per local session; networking never changes the session clock.
    private void initializeSessionNotice() {
        publicSessionLabel = SessionNoticeTransport.newIdentifier();
        getSharedPreferences("public_session_label", MODE_PRIVATE).edit()
                .putString("session", sessionId).putString("label", publicSessionLabel).apply();
        sessionNoticeStatus = "UNKNOWN";
        nextSessionNoticeAttempt = 0L;
    }

    private void updateAdvancedLabel() {
        if (advancedLabels == null) {
            if (!AdvancedLabelSequence.validSeed(advancedSeed)) {
                advancedSeed = AdvancedLabelSequence.newSeed();
            }
            advancedLabels = new AdvancedLabelSequence(advancedSeed);
        }
        int slot = AdvancedLabelSequence.slot(totalMs, remainingMs);
        if (slot == advancedSlot) return;
        // Cancel obsolete in-flight sends and ignore their callbacks, even after an ACK race.
        cancelSessionNotice();
        advancedSlot = slot;
        publicSessionLabel = advancedLabels.labelAt(slot);
        sessionNoticeStatus = "UNKNOWN";
        publicLabelFeedback = 0;
        advancedCheckpointReady = false;
        // Persist the seed and matching clock before allowing this label to be published.
        saveCheckpoint(true);
    }

    private boolean canPublishSessionNotice() {
        return foreground && !leavingSession && !isFinishing() && !isDestroyed()
                && usesPublicLabel() && sessionPlayed && !sessionRecorded
                && (gameMode != GameMode.ADVANCED || advancedCheckpointReady)
                && (state == State.ACTIVE || state == State.PAUSED)
                && PublicLabelCheck.valid(publicSessionLabel);
    }

    private void updateSessionNotice(long now) {
        if (!canPublishSessionNotice()) {
            cancelSessionNotice();
            return;
        }
        if ("ACKNOWLEDGED".equals(sessionNoticeStatus)
                || sessionNoticeAttempt != null || now < nextSessionNoticeAttempt) return;

        final SessionNoticePublisher.Attempt attempt = new SessionNoticePublisher.Attempt();
        sessionNoticeAttempt = attempt;
        sessionNoticeStatus = "SENDING";
        final String identifier = publicSessionLabel;
        final android.content.Context app = getApplicationContext();
        final String previousResult = lastLoggedNoticeResult;
        new Thread(() -> {
            final SessionNoticePublisher.Result result = SessionNoticePublisher.publish(app, identifier, attempt);
            // Avoid logging every failed retry; disk writes also stay off the UI thread.
            if (!attempt.isCancelled() && !result.name().equals(previousResult)) {
                SystemLogStore.record(app, "SESSION NOTICE", result.name(), null);
            }
            handler.post(() -> {
                // Ignore late callbacks after cancellation, recreation, or session end.
                if (sessionNoticeAttempt != attempt) return;
                sessionNoticeAttempt = null;
                if (!canPublishSessionNotice()) {
                    sessionNoticeStatus = "UNKNOWN";
                    return;
                }
                sessionNoticeStatus = result.name();
                nextSessionNoticeAttempt = SystemClock.elapsedRealtime() + SESSION_NOTICE_RETRY_MS;
                lastLoggedNoticeResult = sessionNoticeStatus;
            });
        }, "session-notice").start();
    }

    private void cancelSessionNotice() {
        if (sessionNoticeAttempt != null) {
            SessionNoticePublisher.Attempt attempt = sessionNoticeAttempt;
            sessionNoticeAttempt = null;
            attempt.cancel();
        }
        if ("SENDING".equals(sessionNoticeStatus)) sessionNoticeStatus = "UNKNOWN";
        nextSessionNoticeAttempt = 0L;
    }

    private int sessionNoticeStatusResource() {
        switch (sessionNoticeStatus) {
            case "SENDING": return R.string.session_notice_sending;
            case "ACKNOWLEDGED": return R.string.session_notice_ok;
            case "NOT_CONFIGURED": return R.string.session_notice_no_ip;
            case "NO_LOCAL_WIFI": return R.string.session_notice_no_wifi;
            case "FAILED": return R.string.session_notice_failed;
            default: return R.string.session_notice_unknown;
        }
    }

    // Display the result of the local software puzzle or elapsed session.
    private void renderResultPanel() {
        boolean showResult = isResult();
        if (!showResult) {
            gameBody.setVisibility(View.VISIBLE);
            resultPanel.setVisibility(View.GONE);
            return;
        }
        boolean success = state == State.SUCCESS;
        primary.setBackgroundTintList(ColorStateList.valueOf(success
                ? Color.rgb(53, 71, 45) : Color.rgb(99, 44, 44)));
        if (resultPanel.getVisibility() == View.VISIBLE) return;
        populateResultPresentation(resultPanel, success, state == State.INCORRECT);
        gameBody.setVisibility(View.GONE);
        resultPanel.setAlpha(0f);
        resultPanel.setVisibility(View.VISIBLE);
        resultPanel.animate().alpha(1f).setDuration(350L).start();
    }

    // Shared presentation: reads the local session statistics without changing them.
    private void populateResultPresentation(View panel, boolean success, boolean incorrect) {
        int accent = success ? GREEN : Color.rgb(255, 102, 102);
        int dark = success ? Color.rgb(38, 50, 37) : Color.rgb(57, 34, 34);
        TextView heading = panel.findViewById(R.id.resultHeading);
        TextView symbol = panel.findViewById(R.id.resultSymbol);
        TextView title = panel.findViewById(R.id.resultTitle);
        TextView reason = panel.findViewById(R.id.resultReason);
        TextView time = panel.findViewById(R.id.resultTime);
        heading.setTextColor(accent);
        symbol.setText(success ? "✓" : "×");
        symbol.setTextColor(accent);
        symbol.setBackgroundTintList(ColorStateList.valueOf(dark));
        title.setText(success ? getString(R.string.stark_l10n_062) : getString(R.string.stark_l10n_073));
        title.setTextColor(accent);
        reason.setText(success ? getString(R.string.stark_l10n_063) : incorrect
                ? getString(R.string.stark_l10n_116) : getString(R.string.stark_l10n_074));
        reason.setTextColor(accent);
        time.setText(formatTime(remainingMs));
        time.setTextColor(accent);
        panel.findViewById(R.id.resultAccent).setBackgroundColor(accent);
        panel.findViewById(R.id.resultSeparator).setBackgroundColor(dark);
        ((TextView) panel.findViewById(R.id.resultOperation)).setText(sessionName);
        ((TextView) panel.findViewById(R.id.resultDuration)).setText(formatTime(totalMs));
        ((TextView) panel.findViewById(R.id.resultPlayed)).setText(formatTime(Math.max(0L, Math.min(totalMs, totalMs - remainingMs))));
        ((TextView) panel.findViewById(R.id.resultPauses)).setText(String.valueOf(sessionPauses));
    }

    private void saveCheckpoint(boolean force) {
        if (!sessionPlayed || sessionRecorded || remainingMs<=0 || leavingSession) return;
        if (state!=State.ACTIVE && state!=State.PAUSED) return;
        long now=SystemClock.elapsedRealtime();
        if (!force && checkpointState==state && now-lastCheckpoint<5000L) return;
        if (!force && checkpointState==state && state==State.PAUSED
                && (gameMode != GameMode.ADVANCED || advancedCheckpointReady)) return;
        lastCheckpoint=now; checkpointState=state;
        if (!SessionRecoveryStore.save(this,sessionId,sessionName,totalMs,remainingMs,sessionOpenedAt,sessionPauses,delaySeconds,gameMode,advancedSeed)) {
            SystemLogStore.record(this,"RECOVERY","Checkpoint write failed",null);
        } else if (gameMode == GameMode.ADVANCED) {
            advancedCheckpointReady = true;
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

        if (previous == State.ACTIVE && (state == State.EXPIRED || state == State.INCORRECT)) {
            playLocalAudio(R.raw.sfx_explosion);
            playGameTone(ToneGenerator.TONE_DTMF_0, 5000);
            return;
        }
        if (previous == State.ACTIVE && state == State.SUCCESS) {
            playSuccessBeeps();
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

    private void playSuccessBeeps() {
        handler.removeCallbacksAndMessages(successAudioToken);
        releaseVoice();
        if (gameTone == null) return;
        gameTone.stopTone();
        long start = SystemClock.uptimeMillis();
        for (int i = 0; i < 7; i++) {
            handler.postAtTime(() -> {
                if (foreground && !leavingSession && state == State.SUCCESS) {
                    playGameTone(ToneGenerator.TONE_DTMF_2, 200);
                }
            }, successAudioToken, start + i * 300L);
        }
    }

    private void releaseGameAudio() {
        handler.removeCallbacksAndMessages(successAudioToken);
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
        if (isResult()) { returnToMenu(); return; }
        StarkDialog.builder(this, StarkDialog.Level.WARNING, getString(R.string.stark_l10n_034))
                .setMessage(getString(R.string.stark_l10n_171))
                .setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setPositiveButton(getString(R.string.stark_l10n_034), (d, w) -> returnToMenu()).show();
    }

    private void saveSessionHistory(boolean completed) {
        if (!sessionPlayed || sessionRecorded) return;
        long played = Math.max(0L, Math.min(totalMs, totalMs - remainingMs));
        sessionRecorded = SessionLogStore.record(this, sessionId, sessionName,
                sessionOpenedAt, totalMs, played, sessionPauses, completed, gameMode,
                completed ? state.name() : "ENDED_EARLY");
    }

    private void returnToMenu() {
        leavingSession=true;
        cancelSessionNotice();
        refresh();
        saveSessionHistory(isResult());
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
        cancelSessionNotice();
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
        out.putString("gameMode", gameMode.name());
        out.putLong("logTotal", totalMs);
        out.putLong("logOpened", sessionOpenedAt);
        out.putInt("logPauses", sessionPauses);
        out.putBoolean("logPlayed", sessionPlayed);
        out.putBoolean("logRecorded", sessionRecorded);
        out.putString("sessionNoticeStatus", sessionNoticeStatus);
        out.putString("advancedSeed", advancedSeed);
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
