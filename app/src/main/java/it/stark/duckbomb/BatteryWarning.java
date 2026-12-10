package it.stark.duckbomb;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.widget.Toast;

/** Battery warnings while a supported screen is visible. */
public final class BatteryWarning {
    private BatteryWarning() {}
    public static void check(Activity a, boolean modal) {
        if (a.isFinishing() || a.isDestroyed()) return;
        Intent b=a.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b==null) return;
        int level=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1), scale=b.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
        if (level<0 || scale<=0) return;
        int pct=Math.round(level*100f/scale);
        SharedPreferences p=a.getSharedPreferences("StarkBatteryWarnings",0);
        if (b.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0 || pct>20) {
            if (p.getInt("level",0)!=0) p.edit().remove("level").apply();
            return;
        }
        int severity=pct<=10?2:1;
        if (p.getInt("level",0)>=severity) return;
        p.edit().putInt("level",severity).apply();
        StarkDialog.Level kind=severity==2?StarkDialog.Level.WARNING:StarkDialog.Level.CAUTION;
        String title=severity==2?a.getString(R.string.stark_l10n_075):a.getString(R.string.stark_l10n_076);
        String message=a.getString(R.string.stark_l10n_195)+pct+a.getString(R.string.stark_l10n_196);
        SystemLogStore.record(a,"BATTERY",(severity==2?"CRITICAL BATTERY":"LOW BATTERY")+" / "+pct+"%",null);
        if (modal) StarkDialog.builder(a,kind,title).setMessage(message).setPositiveButton(a.getString(R.string.stark_l10n_077),null).show();
        else StarkDialog.toast(a,title+" — "+message,Toast.LENGTH_LONG,kind);
    }
}
