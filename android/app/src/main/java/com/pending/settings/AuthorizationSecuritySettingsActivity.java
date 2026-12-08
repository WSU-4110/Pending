package com.pending.settings;

import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabsIntent;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.pending.R;
import com.pending.model.GoogleCalendarStatus;
import com.pending.repository.NetworkCallback;
import com.pending.repository.PendingRepository;

public class AuthorizationSecuritySettingsActivity extends AppCompatActivity {

    private PendingRepository repository;
    private GoogleCalendarPreferences calendarPreferences;

    private TextView statusText;
    private MaterialButton calendarLinkButton;
    private MaterialSwitch syncSwitch;
    private LinearLayout connectedActions;
    private MaterialButton syncAllButton;

    private GoogleCalendarStatus currentStatus;
    private boolean isBindingUi;
    private boolean statusRequestInProgress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        calendarPreferences = GoogleCalendarPreferences.forSignedInUser(this);
        if (calendarPreferences == null) {
            Toast.makeText(this, R.string.settings_auth_security_sign_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        repository = new PendingRepository(this);

        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_authorization_security_settings);

        View root = findViewById(R.id.authSecuritySettingsRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);

        int background = ContextCompat.getColor(this, R.color.settings_background);
        boolean lightBackground = ColorUtils.calculateLuminance(background) > 0.5;
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), root);
        bars.setAppearanceLightStatusBars(lightBackground);
        bars.setAppearanceLightNavigationBars(lightBackground);

        findViewById(R.id.authSecurityBack).setOnClickListener(v -> finish());
        ViewCompat.setAccessibilityHeading(findViewById(R.id.authSecurityTitle), true);

        statusText = findViewById(R.id.googleCalendarStatusText);
        calendarLinkButton = findViewById(R.id.googleCalendarLinkButton);
        syncSwitch = findViewById(R.id.googleCalendarSyncSwitch);
        connectedActions = findViewById(R.id.googleCalendarConnectedActions);
        syncAllButton = findViewById(R.id.syncAllCalendarButton);

        currentStatus = calendarPreferences.loadCachedStatus();
        renderStatus();

        setupListeners();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Returning from Google only signals that it is time to check the server.
        if (canUseCalendarSession() && !statusRequestInProgress) {
            refreshStatusFromServer();
        }
    }

    private boolean canUseCalendarSession() {
        if (isFinishing() || isDestroyed() || calendarPreferences == null) {
            return false;
        }
        if (!calendarPreferences.belongsToSignedInUser(this)) {
            finish();
            return false;
        }
        return true;
    }

    private void setupListeners() {
        calendarLinkButton.setOnClickListener(v -> {
            if (!canUseCalendarSession()) return;
            if (currentStatus.isConnected()) {
                confirmDisconnect();
            } else {
                startGoogleOAuthFlow();
            }
        });

        syncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi || !currentStatus.isConnected() || !canUseCalendarSession()) {
                return;
            }

            setStatusRequestInProgress(true);
            repository.toggleGoogleCalendarSync(isChecked, new NetworkCallback<GoogleCalendarStatus>() {
                @Override
                public void onSuccess(GoogleCalendarStatus updated) {
                    if (!canUseCalendarSession()) return;
                    calendarPreferences.saveStatus(updated);
                    currentStatus = updated;
                    setStatusRequestInProgress(false);
                }

                @Override
                public void onError(String errorMessage) {
                    if (!canUseCalendarSession()) return;
                    setStatusRequestInProgress(false);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            errorMessage,
                            Toast.LENGTH_SHORT
                    ).show();
                }
            });
        });

        syncAllButton.setOnClickListener(v -> {
            if (!currentStatus.isConnected() || !canUseCalendarSession()) {
                return;
            }
            if (!currentStatus.isSyncEnabled()) {
                Toast.makeText(
                        this,
                        R.string.settings_calendar_sync_enable_first,
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            syncAllButton.setEnabled(false);
            repository.syncAllGoogleCalendarTasks(new NetworkCallback<Integer>() {
                @Override
                public void onSuccess(Integer syncedCount) {
                    if (!canUseCalendarSession()) return;
                    syncAllButton.setEnabled(true);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            "Synced " + syncedCount + " task(s) to Google Calendar.",
                            Toast.LENGTH_SHORT
                    ).show();
                }

                @Override
                public void onError(String errorMessage) {
                    if (!canUseCalendarSession()) return;
                    syncAllButton.setEnabled(true);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            errorMessage,
                            Toast.LENGTH_LONG
                    ).show();
                }
            });
        });
    }

    private void startGoogleOAuthFlow() {
        setStatusRequestInProgress(true);
        repository.getGoogleCalendarAuthUrl(new NetworkCallback<String>() {
            @Override
            public void onSuccess(String authUrl) {
                if (!canUseCalendarSession()) return;
                setStatusRequestInProgress(false);

                CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .build();
                try {
                    customTabsIntent.launchUrl(AuthorizationSecuritySettingsActivity.this, Uri.parse(authUrl));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(AuthorizationSecuritySettingsActivity.this,
                            R.string.settings_calendar_browser_unavailable, Toast.LENGTH_LONG).show();
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (!canUseCalendarSession()) return;
                setStatusRequestInProgress(false);
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        errorMessage,
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void refreshStatusFromServer() {
        setStatusRequestInProgress(true);
        repository.getGoogleCalendarStatus(new NetworkCallback<GoogleCalendarStatus>() {
            @Override
            public void onSuccess(GoogleCalendarStatus remote) {
                if (!canUseCalendarSession()) return;
                calendarPreferences.saveStatus(remote);
                currentStatus = remote;
                setStatusRequestInProgress(false);
            }

            @Override
            public void onError(String errorMessage) {
                if (!canUseCalendarSession()) return;
                setStatusRequestInProgress(false);
            }
        });
    }

    private void confirmDisconnect() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_calendar_disconnect_confirm_title)
                .setMessage(R.string.settings_calendar_disconnect_confirm_message)
                .setPositiveButton(R.string.settings_calendar_disconnect_confirm_action, (dialog, which) -> performDisconnect())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void performDisconnect() {
        if (!canUseCalendarSession()) return;
        setStatusRequestInProgress(true);
        repository.disconnectGoogleCalendar(new NetworkCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                if (!canUseCalendarSession()) return;
                calendarPreferences.clear();
                currentStatus = calendarPreferences.loadCachedStatus();
                setStatusRequestInProgress(false);
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        "Google Calendar disconnected.",
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onError(String errorMessage) {
                if (!canUseCalendarSession()) return;
                setStatusRequestInProgress(false);
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        errorMessage,
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void setStatusRequestInProgress(boolean inProgress) {
        statusRequestInProgress = inProgress;
        renderStatus();
    }

    private void renderStatus() {
        boolean connected = currentStatus.isConnected();

        if (connected) {
            statusText.setText(TextUtils.isEmpty(currentStatus.getGoogleEmail())
                    ? getString(R.string.settings_calendar_connected)
                    : getString(R.string.settings_calendar_connected_as, currentStatus.getGoogleEmail()));
        } else {
            statusText.setText(R.string.settings_calendar_not_connected);
        }

        calendarLinkButton.setText(connected
                ? R.string.settings_calendar_disconnect_button
                : R.string.settings_calendar_connect_button);
        calendarLinkButton.setEnabled(!statusRequestInProgress);
        connectedActions.setVisibility(connected ? View.VISIBLE : View.GONE);

        isBindingUi = true;
        syncSwitch.setEnabled(connected && !statusRequestInProgress);
        syncSwitch.setChecked(connected && currentStatus.isSyncEnabled());
        isBindingUi = false;
    }
}
