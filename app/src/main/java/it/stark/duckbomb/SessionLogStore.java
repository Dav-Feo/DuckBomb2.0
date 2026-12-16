package it.stark.duckbomb;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Private, local history of completed or manually ended game sessions. */
public final class SessionLogStore {
    private static final String FILE = "StarkSessionHistory";
    private static final String KEY = "sessions";
    private static final int LIMIT = 200;
    private SessionLogStore() {}

    public static final class Entry {
        public final String id, name;
        public final long openedAt, plannedMs, playedMs;
        public final int pauses;
        public final boolean completed;
        public final String mode, outcome, verification;
        public final long verificationPlayedMs;
        public final int verificationPauses;
        public final boolean finalized;
        Entry(String id, String name, long openedAt, long plannedMs, long playedMs,
              int pauses, boolean completed, String mode, String outcome,
              String verification, long verificationPlayedMs, int verificationPauses, boolean finalized) {
            this.verification = verification;
            this.verificationPlayedMs = verificationPlayedMs;
            this.verificationPauses = verificationPauses;
            this.finalized = finalized;
            this.outcome = outcome;
            this.mode = mode;
            this.id = id; this.name = name; this.openedAt = openedAt;
            this.plannedMs = plannedMs; this.playedMs = playedMs;
            this.pauses = pauses; this.completed = completed;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static synchronized List<Entry> read(Context context) throws JSONException {
        JSONArray data = new JSONArray(prefs(context).getString(KEY, "[]"));
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.getJSONObject(i);
            entries.add(new Entry(row.getString("id"), row.getString("name"),
                    row.getLong("openedAt"), row.getLong("plannedMs"),
                    row.getLong("playedMs"), row.getInt("pauses"), row.getBoolean("completed"),
                    row.optString("gameMode", "LEGACY"), row.optString("outcome", ""),
                    row.optString("verification", ""), row.optLong("verificationPlayedMs", 0L),
                    row.optInt("verificationPauses", 0), row.optBoolean("finalized", true)));
        }
        Collections.sort(entries, (a, b) -> Long.compare(b.openedAt, a.openedAt));
        return entries;
    }

    public static synchronized boolean record(Context context, String id, String name,
            long openedAt, long plannedMs, long playedMs, int pauses, boolean completed, GameMode mode) {
        return record(context, id, name, openedAt, plannedMs, playedMs, pauses, completed, mode, "");
    }

    public static synchronized boolean record(Context context, String id, String name,
            long openedAt, long plannedMs, long playedMs, int pauses, boolean completed, GameMode mode, String outcome) {
        try {
            JSONArray previous = new JSONArray(prefs(context).getString(KEY, "[]"));
            JSONObject row = findRow(previous, id);
            // Preserve a previously recorded final clock outcome and all puzzle metadata.
            if (row != null && row.optBoolean("finalized", true)) return true;
            if (row == null) row = new JSONObject();
            putSession(row, id, name, openedAt, plannedMs, playedMs, pauses, completed, mode, outcome);
            row.put("finalized", true);
            return writeRow(context, previous, row, id);
        } catch (JSONException e) {
            android.util.Log.w("SessionLog", "Could not save local history", e);
            return false;
        }
    }

    /** Record the first local puzzle verification, independently of the clock outcome. */
    public static synchronized boolean recordVerification(Context context, String id, String name,
            long openedAt, long plannedMs, long playedMs, int pauses, GameMode mode, boolean matches) {
        try {
            JSONArray previous = new JSONArray(prefs(context).getString(KEY, "[]"));
            JSONObject row = findRow(previous, id);
            if (row != null && !row.optString("verification", "").isEmpty()) return true;
            if (row == null) {
                row = new JSONObject();
                putSession(row, id, name, openedAt, plannedMs, playedMs, pauses, false, mode, "");
                row.put("finalized", false);
            }
            row.put("verification", matches ? "MATCH" : "MISMATCH");
            row.put("verificationPlayedMs", Math.max(0L, Math.min(plannedMs, playedMs)));
            row.put("verificationPauses", Math.max(0, pauses));
            return writeRow(context, previous, row, id);
        } catch (JSONException e) {
            android.util.Log.w("SessionLog", "Could not save verification metadata", e);
            return false;
        }
    }

    private static JSONObject findRow(JSONArray previous, String id) throws JSONException {
        for (int i = 0; i < previous.length(); i++) {
            JSONObject row = previous.getJSONObject(i);
            if (id.equals(row.getString("id"))) return row;
        }
        return null;
    }

    private static void putSession(JSONObject row, String id, String name, long openedAt,
            long plannedMs, long playedMs, int pauses, boolean completed, GameMode mode,
            String outcome) throws JSONException {
        row.put("id", id); row.put("name", name); row.put("openedAt", openedAt);
        row.put("plannedMs", plannedMs); row.put("playedMs", playedMs);
        row.put("pauses", pauses); row.put("completed", completed);
        row.put("gameMode", mode.name()); row.put("outcome", outcome);
    }

    private static boolean writeRow(Context context, JSONArray previous, JSONObject row, String id)
            throws JSONException {
        JSONArray next = new JSONArray();
        next.put(row);
        for (int i = 0; i < previous.length() && next.length() < LIMIT; i++) {
            JSONObject old = previous.getJSONObject(i);
            if (!id.equals(old.getString("id"))) next.put(old);
        }
        return prefs(context).edit().putString(KEY, next.toString()).commit();
    }

    public static synchronized boolean clear(Context context) {
        return prefs(context).edit().remove(KEY).commit();
    }
}
