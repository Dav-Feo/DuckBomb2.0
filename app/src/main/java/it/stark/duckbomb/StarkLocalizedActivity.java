package it.stark.duckbomb;

import android.content.Context;
import android.content.res.Configuration;
import androidx.appcompat.app.AppCompatActivity;
import java.util.Locale;

/** App-only language preference; independent from display/audio reset. */
public abstract class StarkLocalizedActivity extends AppCompatActivity {
    private String attachedLanguage;
    static String selectedLanguage(Context context) {
        return "it".equals(context.getSharedPreferences("StarkLanguage", Context.MODE_PRIVATE)
                .getString("language", "en")) ? "it" : "en";
    }
    static void saveLanguage(Context context, String language) {
        context.getSharedPreferences("StarkLanguage", Context.MODE_PRIVATE).edit()
                .putString("language", language).apply();
    }
    @Override protected void attachBaseContext(Context base) {
        attachedLanguage = selectedLanguage(base);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(attachedLanguage));
        super.attachBaseContext(base.createConfigurationContext(config));
    }
    protected final boolean languageChanged() {
        return !selectedLanguage(this).equals(attachedLanguage);
    }
    @Override protected void onResume() {
        super.onResume();
        if (languageChanged()) recreate();
    }
}
