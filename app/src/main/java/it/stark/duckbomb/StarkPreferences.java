package it.stark.duckbomb;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.WindowManager;

public final class StarkPreferences {
    public static final String BRIGHTNESS = "brightness";
    public static final String VOLUME = "volume";
    public static final String ANIMATION = "startupAnimation";
    public static final String WELCOME_VOICE = "welcomeVoice";
    public static final String VOICE_ANNOUNCEMENTS = "voiceAnnouncements";
    public static final String AWAKE = "keepMenusAwake";
    public static final int DEFAULT_BRIGHTNESS = 80;
    public static final int DEFAULT_VOLUME = 70;

    private StarkPreferences() {}

    public static SharedPreferences get(Context context) {
        return context.getSharedPreferences("StarkSettings", Context.MODE_PRIVATE);
    }

    public static void applyDisplay(Activity activity) {
        SharedPreferences p = get(activity);
        int brightness = Math.max(10, Math.min(100,
                p.getInt(BRIGHTNESS, DEFAULT_BRIGHTNESS)));
        WindowManager.LayoutParams params = activity.getWindow().getAttributes();
        params.screenBrightness = brightness / 100f;
        activity.getWindow().setAttributes(params);

        // The game screen already handles its own screen-awake policy.
        if (!(activity instanceof GameActivity)) {
            if (p.getBoolean(AWAKE, false)) {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        }
    }
}
