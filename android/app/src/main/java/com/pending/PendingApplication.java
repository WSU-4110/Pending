package com.pending;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

public class PendingApplication extends Application {
    private static final String APPEARANCE_PREFERENCES = "appearance";
    private static final String DARK_THEME = "dark_theme";

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences appearance = getSharedPreferences(APPEARANCE_PREFERENCES, MODE_PRIVATE);
        if (appearance.contains(DARK_THEME)) {
            applyTheme(appearance.getBoolean(DARK_THEME, false));
        }
    }

    public static boolean isDarkTheme(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(APPEARANCE_PREFERENCES, MODE_PRIVATE)
                .getBoolean(DARK_THEME, false);
    }

    public static String getThemeName(Context context) {
        return isDarkTheme(context) ? "DARK" : "LIGHT";
    }

    public static void setDarkTheme(Context context, boolean dark) {
        context.getApplicationContext()
                .getSharedPreferences(APPEARANCE_PREFERENCES, MODE_PRIVATE)
                .edit()
                .putBoolean(DARK_THEME, dark)
                .apply();
        applyTheme(dark);
    }

    void setDarkTheme(boolean dark) {
        getSharedPreferences(APPEARANCE_PREFERENCES, MODE_PRIVATE)
                .edit().putBoolean(DARK_THEME, dark).apply();
        applyTheme(dark);
    }

    private static void applyTheme(boolean dark) {
        int desiredMode = dark
                ? AppCompatDelegate.MODE_NIGHT_YES
                : AppCompatDelegate.MODE_NIGHT_NO;
        if(AppCompatDelegate.getDefaultNightMode() != desiredMode) {
            AppCompatDelegate.setDefaultNightMode(desiredMode);
        }
    }
}
