package it.stark.duckbomb;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Bounded local diagnostic events; no personal data or network access. */
public final class SystemLogStore {
    private static final String FILE = "StarkSystemLogs", KEY = "events";
    private static final int LIMIT = 100;
    private SystemLogStore() {}
    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
    public static synchronized void record(Context c, String source, String event, Throwable error) {
        try {
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            String line = stamp + " | " + source + " | " + event;
            if (error != null) line += " | " + error.getClass().getSimpleName();
            line = line.replace('\n', ' ').replace('\r', ' ');
            String[] previous = read(c).split("\n");
            StringBuilder result = new StringBuilder(line);
            for (int i = 0; i < previous.length && i < LIMIT - 1; i++) {
                if (!previous[i].isEmpty()) result.append('\n').append(previous[i]);
            }
            prefs(c).edit().putString(KEY, result.toString()).commit();
        } catch (RuntimeException e) { Log.w("StarkSystemLogs", "Diagnostic event not saved", e); }
    }
    public static synchronized String read(Context c) { return prefs(c).getString(KEY, ""); }
    public static synchronized boolean clear(Context c) { return prefs(c).edit().remove(KEY).commit(); }
}
