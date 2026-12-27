package com.vydrop.mobile;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/** Follow the device unless the user explicitly chooses a different appearance or language. */
final class AppDisplay {
    private static final String[] LANGUAGES = {"", "en", "ar"};
    private static final int[] THEMES = {0, Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES};

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("display", Context.MODE_PRIVATE);
    }

    static int theme(Context context) {
        return prefs(context).getInt("theme", 0);
    }

    static int language(Context context) {
        if (Build.VERSION.SDK_INT < 33) return prefs(context).getInt("language", 0);
        LocaleList locales = context.getSystemService(LocaleManager.class).getApplicationLocales();
        if (locales.isEmpty()) return 0;
        return "ar".equals(locales.get(0).getLanguage()) ? 2 : 1;
    }

    static void setTheme(Context context, int index) {
        prefs(context).edit().putInt("theme", index).apply();
    }

    static void setLanguage(Context context, int index) {
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager.class)
                    .setApplicationLocales(LocaleList.forLanguageTags(LANGUAGES[index]));
        } else prefs(context).edit().putInt("language", index).apply();
    }

    static Context forUser(Context base) {
        int theme = theme(base);
        // LocaleManager already updates the app configuration on Android 13 and later.
        int language = Build.VERSION.SDK_INT < 33 ? language(base) : 0;
        if (theme == 0 && language == 0) return base;
        Configuration override = new Configuration();
        override.fontScale = 0;
        if (theme != 0) override.uiMode = THEMES[theme];
        if (language != 0) override.setLocale(Locale.forLanguageTag(LANGUAGES[language]));
        return base.createConfigurationContext(override);
    }
}
