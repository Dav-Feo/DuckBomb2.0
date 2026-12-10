package it.stark.duckbomb;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends StarkLocalizedActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        enableFullscreen();
        findViewById(R.id.btnNewGame).setOnClickListener(v ->
                startActivity(new Intent(this, GameSetupActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.btnDiagnostics).setOnClickListener(v ->
                startActivity(new Intent(this, DiagnosticsActivity.class)));
        findViewById(R.id.btnSessionLog).setOnClickListener(v ->
                startActivity(new Intent(this, SessionLogActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        if (languageChanged()) return;
        SessionRecoveryStore.Entry entry = SessionRecoveryStore.read(this);
        if (entry == null) { BatteryWarning.check(this, true); return; }
        long seconds=(entry.remaining+999L)/1000L;
        androidx.appcompat.app.AlertDialog dialog=StarkDialog.builder(this, StarkDialog.Level.CAUTION, getString(R.string.stark_l10n_117))
                .setMessage(getString(R.string.stark_l10n_185) + entry.name + getString(R.string.stark_l10n_186)
                        + String.format(java.util.Locale.US,"%02d:%02d",seconds/60,seconds%60)
                        + getString(R.string.stark_l10n_187))
                .setNegativeButton(getString(R.string.stark_l10n_118), (d,w) -> {
                    SessionRecoveryStore.clear(this,entry.id);
                    SystemLogStore.record(this,"RECOVERY","Checkpoint discarded",null);
                    BatteryWarning.check(this,true);
                })
                .setPositiveButton(getString(R.string.stark_l10n_119), (d,w) -> {
                    Intent i=new Intent(this,GameActivity.class);
                    i.putExtra("recoverSessionId",entry.id);
                    startActivity(i);
                }).show();
        dialog.setCancelable(false);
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

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enableFullscreen();
    }
}
