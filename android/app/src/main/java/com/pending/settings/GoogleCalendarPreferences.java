package com.pending.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.pending.model.GoogleCalendarStatus;
import com.pending.network.SessionManager;

public class GoogleCalendarPreferences {

    private static final String FILE_PREFIX = "pending_google_calendar_user_id_";
    private static final String KEY_CONNECTED = "connected";
    private static final String KEY_SYNC_ENABLED = "sync_enabled";
    private static final String KEY_GOOGLE_EMAIL = "google_email";

    private final SharedPreferences preferences;
    private final long userId;

    private GoogleCalendarPreferences(@NonNull Context context, long userId) {
        this.userId = userId;
        this.preferences = context.getApplicationContext()
                .getSharedPreferences(FILE_PREFIX + userId, Context.MODE_PRIVATE);
    }

    @Nullable
    public static GoogleCalendarPreferences forSignedInUser(@NonNull Context context) {
        Long userId = SessionManager.getInstance(context).getSignedInUserId();
        return userId == null ? null : new GoogleCalendarPreferences(context, userId);
    }

    public boolean belongsToSignedInUser(@NonNull Context context) {
        Long signedInUserId = SessionManager.getInstance(context).getSignedInUserId();
        return signedInUserId != null && signedInUserId == userId;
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
