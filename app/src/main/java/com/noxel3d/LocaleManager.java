package com.noxel3d;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

/** Applies the app-selected language before an Activity inflates its resources. */
public final class LocaleManager {
    private static final String PREFS = "noxel3d_settings";
    private LocaleManager() {}

    public static Context wrap(Context base) {
        SharedPreferences prefs = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String selected = prefs.getString("language", "es");
        String language = "en".equals(selected) ? "en" : "es";
        Locale locale = Locale.forLanguageTag(language);
        Locale.setDefault(locale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }
}
