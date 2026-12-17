package it.stark.duckbomb;

import android.content.Context;
import android.content.SharedPreferences;

/** Local checkpoint of an interrupted game simulation. Never starts a session automatically. */
public final class SessionRecoveryStore {
    private static final String FILE = "StarkSessionRecovery";
    private SessionRecoveryStore() {}
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }
    public static final class Entry {
        public final String id, name, advancedSeed;
        public final long total, remaining, opened;
        public final int pauses, delay;
        public final GameMode mode;
        private Entry(String id, String name, long total, long remaining, long opened, int pauses, int delay, GameMode mode, String advancedSeed) {
            this.mode=mode; this.advancedSeed=advancedSeed;
            this.id=id; this.name=name; this.total=total; this.remaining=remaining;
            this.opened=opened; this.pauses=pauses; this.delay=delay;
        }
    }
    public static synchronized Entry read(Context c) {
        SharedPreferences p=prefs(c);
        String id=p.getString("id", "");
        long total=p.getLong("total", 0), remaining=p.getLong("remaining", 0);
        if (id.isEmpty() || total<60000 || total>10800000 || remaining<=0 || remaining>total) return null;
        return new Entry(id,p.getString("name","Operation 01"),total,remaining,p.getLong("opened",0),
                Math.max(0,p.getInt("pauses",0)),Math.max(1,Math.min(3600,p.getInt("delay",60))),
                GameMode.from(p.getString("gameMode","STANDARD")), p.getString("advancedSeed", ""));
    }
    public static synchronized boolean save(Context c, String id, String name, long total, long remaining,
            long opened, int pauses, int delay, GameMode mode, String advancedSeed) {
        return prefs(c).edit().putString("id",id).putString("name",name).putLong("total",total)
                .putLong("remaining",remaining).putLong("opened",opened).putInt("pauses",pauses)
                .putInt("delay",delay).putString("gameMode",mode.name()).putString("advancedSeed", advancedSeed).commit();
    }
    public static synchronized void clear(Context c, String id) {
        SharedPreferences p=prefs(c);
        if (id.equals(p.getString("id",""))) p.edit().clear().commit();
    }
}
