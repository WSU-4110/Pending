package com.pending.settings;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.pending.model.GoogleCalendarStatus;
import com.pending.network.SessionManager;

import java.util.Locale;

public class GoogleCalendarPreferences {

    private static final String FILE_PREFIX = "pending_google_calendar_";
    private static final String KEY_CONNECTED = "connected";
    private static final String KEY_SYNC_ENABLED = "sync_enabled";
    private static final String KEY_GOOGLE_EMAIL = "google_email";

    private final SharedPreferences preferences;

    private GoogleCalendarPreferences(@NonNull Context context, @NonNull String accountKey) {
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(FILE_PREFIX + accountKey, Context.MODE_PRIVATE);
    }

    @Nullable
    public static GoogleCalendarPreferences forSignedInUser(@NonNull Context context) {
        SessionManager session = SessionManager.getInstance(context);
        if (!session.isLoggedIn()) {
            return null;
        }
        String email = session.getUserEmail();
        String accountKey = TextUtils.isEmpty(email)
                ? "default"
                : email.trim().toLowerCase(Locale.US).replaceAll("[^a-z0-9._-]", "_");
        return new GoogleCalendarPreferences(context, accountKey);
    }

    public GoogleCalendarStatus loadCachedStatus() {
        return new GoogleCalendarStatus(
                preferences.getBoolean(KEY_CONNECTED, false),
                preferences.getBoolean(KEY_SYNC_ENABLED, false),
                preferences.getString(KEY_GOOGLE_EMAIL, null)
        );
    }

    public void saveStatus(@NonNull GoogleCalendarStatus status) {
        preferences.edit()
                .putBoolean(KEY_CONNECTED, status.isConnected())
                .putBoolean(KEY_SYNC_ENABLED, status.isSyncEnabled())
                .putString(KEY_GOOGLE_EMAIL, status.getGoogleEmail())
                .apply();
    }

    public void clear() {
        preferences.edit().clear().apply();
    }

}
