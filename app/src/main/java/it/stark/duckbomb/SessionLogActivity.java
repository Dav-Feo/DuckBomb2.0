package it.stark.duckbomb;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.json.JSONException;

public class SessionLogActivity extends StarkLocalizedActivity {
    private static final int GREEN = Color.rgb(145, 170, 120);
    private static final int AMBER = Color.rgb(229, 186, 104);
    private static final int MUTED = Color.rgb(166, 176, 186);
    private LinearLayout rows;
    private TextView total, completed, early;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_session_log);
        rows = findViewById(R.id.sessionLogRows);
        total = findViewById(R.id.sessionLogTotal);
        completed = findViewById(R.id.sessionLogCompleted);
        early = findViewById(R.id.sessionLogEarly);
        findViewById(R.id.btnSessionLogBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnSessionLogClear).setOnClickListener(v -> StarkDialog.builder(this, StarkDialog.Level.WARNING, getString(R.string.stark_l10n_071))
                .setMessage(getString(R.string.stark_l10n_172))
                .setNegativeButton(getString(R.string.stark_l10n_081), null)
                .setPositiveButton(getString(R.string.stark_l10n_031), (d, w) -> {
                    if (!SessionLogStore.clear(this)) StarkDialog.toast(this, getString(R.string.stark_l10n_120), Toast.LENGTH_LONG, StarkDialog.Level.WARNING);
                    render();
                }).show());
        fullscreen();
    }

    @Override protected void onResume() { super.onResume(); render(); }

    private void render() {
        rows.removeAllViews();
        List<SessionLogStore.Entry> entries;
        try { entries = SessionLogStore.read(this); }
        catch (JSONException e) {
            total.setText("N/A"); completed.setText("N/A"); early.setText("N/A");
            rows.addView(text(getString(R.string.stark_l10n_121), 16, AMBER, true));
            return;
        }
        int count = 0, endedEarly = 0;
        for (SessionLogStore.Entry e : entries) {
            SessionLogPresentation display = presentation(e);
            if (!display.hasResult) continue;
            if (display.completed) count++; else endedEarly++;
        }
        total.setText(String.valueOf(entries.size()));
        completed.setText(String.valueOf(count));
        early.setText(String.valueOf(endedEarly));
        if (entries.isEmpty()) {
            TextView empty = text(getString(R.string.stark_l10n_122), 16, MUTED, true);
            empty.setGravity(Gravity.CENTER); empty.setPadding(0, dp(24), 0, dp(24));
            rows.addView(empty);
            return;
        }
        SimpleDateFormat date = new SimpleDateFormat("dd/MM/yyyy — HH:mm", Locale.ITALY);
        for (SessionLogStore.Entry e : entries) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.rgb(22, 27, 34)); bg.setCornerRadius(dp(10));
            card.setBackground(bg); card.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
            cp.bottomMargin = dp(6); rows.addView(card, cp);
            LinearLayout header = new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(e.name, 16, Color.WHITE, true);
            header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            SessionLogPresentation display = presentation(e);
            String outcomeLabel = display.completed ? getString(R.string.stark_l10n_068) : getString(R.string.stark_l10n_069);
            int outcomeColor = display.completed ? GREEN : AMBER;
            if ("SUCCESS".equals(display.outcome)) { outcomeLabel = getString(R.string.stark_l10n_062); outcomeColor = GREEN; }
            else if ("INCORRECT".equals(display.outcome)) { outcomeLabel = getString(R.string.stark_l10n_116); outcomeColor = Color.rgb(255, 102, 102); }
            else if ("EXPIRED".equals(display.outcome)) { outcomeLabel = getString(R.string.stark_l10n_074); outcomeColor = Color.rgb(255, 102, 102); }
            if (!display.hasResult) { outcomeLabel = getString(R.string.verification_log_open); outcomeColor = MUTED; }
            TextView outcome = text(outcomeLabel, 11, outcomeColor, true);
            outcome.setPadding(dp(8), 0, 0, 0); header.addView(outcome);
            card.addView(header);
            card.addView(text(date.format(new Date(e.openedAt)) + getString(R.string.stark_l10n_188) + e.mode, 12, MUTED, false));
            LinearLayout detail = new LinearLayout(this);
            detail.setPadding(0, dp(4), 0, 0);
            detail.addView(text(getString(R.string.stark_l10n_189) + duration(display.playedMs) + " / " + duration(e.plannedMs),
                    12, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1));
            detail.addView(text(getString(R.string.stark_l10n_190) + display.pauses, 12, MUTED, false));
            card.addView(detail);

        }
    }

    // Read-only historical presentation; never changes the stored clock outcome.
    private SessionLogPresentation presentation(SessionLogStore.Entry e) {
        return SessionLogPresentation.from(e.mode, e.outcome, e.verification,
                e.finalized, e.completed, e.plannedMs, e.playedMs, e.pauses,
                e.verificationPlayedMs, e.verificationPauses);
    }

    private TextView text(String value, int sp, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(sp);
        view.setTextColor(color); if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private String duration(long ms) {
        long seconds = Math.max(0L, ms) / 1000L;
        return String.format(Locale.US, "%02d:%02d", seconds / 60L, seconds % 60L);
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void fullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus); if (focus) fullscreen();
    }
}
