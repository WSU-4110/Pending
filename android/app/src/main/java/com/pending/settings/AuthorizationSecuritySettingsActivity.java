package com.pending.settings;

import android.content.Intent;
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
    private MaterialButton connectButton;
    private MaterialSwitch syncSwitch;
    private LinearLayout connectedActions;
    private MaterialButton syncAllButton;
    private MaterialButton disconnectButton;

    private GoogleCalendarStatus currentStatus = new GoogleCalendarStatus(false, false, null);
    private boolean isBindingUi = false;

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
        connectButton = findViewById(R.id.connectGoogleCalendarButton);
        syncSwitch = findViewById(R.id.googleCalendarSyncSwitch);
        connectedActions = findViewById(R.id.googleCalendarConnectedActions);
        syncAllButton = findViewById(R.id.syncAllCalendarButton);
        disconnectButton = findViewById(R.id.disconnectGoogleCalendarButton);

        // Immediately display remembered connection state from local cache
        renderStatus(calendarPreferences.loadCachedStatus());

        setupListeners();
        handleCallbackIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleCallbackIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Always refresh authoritative status from backend (covers returning from Custom Tab)
        refreshStatusFromServer();
    }

    private void handleCallbackIntent(Intent intent) {
        if (intent == null || intent.getData() == null) {
            return;
        }
        Uri data = intent.getData();
        if ("pending".equals(data.getScheme()) && "calendar-callback".equals(data.getHost())) {
            String result = data.getQueryParameter("status");
            if ("success".equals(result)) {
                Toast.makeText(this, "Google Calendar connected!", Toast.LENGTH_SHORT).show();
            } else if ("cancelled".equals(result)) {
                Toast.makeText(this, "Google sign-in cancelled.", Toast.LENGTH_SHORT).show();
            }
            // Clear data so configuration changes don't re-trigger the Toast
            intent.setData(null);
            refreshStatusFromServer();
        }
    }

    private void setupListeners() {
        connectButton.setOnClickListener(v -> startGoogleOAuthFlow());

        syncSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isBindingUi) {
                return;
            }
            if (!currentStatus.isConnected()) {
                isBindingUi = true;
                syncSwitch.setChecked(false);
                isBindingUi = false;
                return;
            }

            syncSwitch.setEnabled(false);
            repository.toggleGoogleCalendarSync(isChecked, new NetworkCallback<GoogleCalendarStatus>() {
                @Override
                public void onSuccess(GoogleCalendarStatus updated) {
                    if (isFinishing() || isDestroyed()) return;
                    calendarPreferences.saveStatus(updated);
                    renderStatus(updated);
                }

                @Override
                public void onError(String errorMessage) {
                    if (isFinishing() || isDestroyed()) return;
                    // Revert switch back to previous confirmed state
                    renderStatus(currentStatus);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            errorMessage,
                            Toast.LENGTH_SHORT
                    ).show();
                }
            });
        });

        syncAllButton.setOnClickListener(v -> {
            if (!currentStatus.isConnected()) {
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
                    if (isFinishing() || isDestroyed()) return;
                    syncAllButton.setEnabled(true);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            "Synced " + syncedCount + " task(s) to Google Calendar.",
                            Toast.LENGTH_SHORT
                    ).show();
                }

                @Override
                public void onError(String errorMessage) {
                    if (isFinishing() || isDestroyed()) return;
                    syncAllButton.setEnabled(true);
                    Toast.makeText(
                            AuthorizationSecuritySettingsActivity.this,
                            errorMessage,
                            Toast.LENGTH_LONG
                    ).show();
                }
            });
        });

        disconnectButton.setOnClickListener(v -> confirmDisconnect());
    }

    private void startGoogleOAuthFlow() {
        connectButton.setEnabled(false);
        repository.getGoogleCalendarAuthUrl(new NetworkCallback<String>() {
            @Override
            public void onSuccess(String authUrl) {
                if (isFinishing() || isDestroyed()) return;
                connectButton.setEnabled(true);

                CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder()
                        .setShowTitle(true)
                        .build();
                customTabsIntent.launchUrl(AuthorizationSecuritySettingsActivity.this, Uri.parse(authUrl));
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) return;
                connectButton.setEnabled(true);
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        errorMessage,
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void refreshStatusFromServer() {
        repository.getGoogleCalendarStatus(new NetworkCallback<GoogleCalendarStatus>() {
            @Override
            public void onSuccess(GoogleCalendarStatus remote) {
                if (isFinishing() || isDestroyed()) return;
                calendarPreferences.saveStatus(remote);
                renderStatus(remote);
            }

            @Override
            public void onError(String errorMessage) {
                // Keep locally cached status if server is temporarily unreachable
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
        disconnectButton.setEnabled(false);
        repository.disconnectGoogleCalendar(new NetworkCallback<Void>() {
            @Override
            public void onSuccess(Void unused) {
                if (isFinishing() || isDestroyed()) return;
                disconnectButton.setEnabled(true);
                calendarPreferences.clear();
                renderStatus(new GoogleCalendarStatus(false, false, null));
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        "Google Calendar disconnected.",
                        Toast.LENGTH_SHORT
                ).show();
            }

            @Override
            public void onError(String errorMessage) {
                if (isFinishing() || isDestroyed()) return;
                disconnectButton.setEnabled(true);
                Toast.makeText(
                        AuthorizationSecuritySettingsActivity.this,
                        errorMessage,
                        Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    private void renderStatus(GoogleCalendarStatus status) {
        currentStatus = status;
        boolean connected = status.isConnected();

        if (connected && !TextUtils.isEmpty(status.getGoogleEmail())) {
            statusText.setText(getString(R.string.settings_calendar_connected_as, status.getGoogleEmail()));
        } else {
            statusText.setText(R.string.settings_calendar_not_connected);
        }

        connectButton.setVisibility(connected ? View.GONE : View.VISIBLE);
        connectedActions.setVisibility(connected ? View.VISIBLE : View.GONE);

        isBindingUi = true;
        syncSwitch.setEnabled(connected);
        syncSwitch.setChecked(connected && status.isSyncEnabled());
        isBindingUi = false;
    }
}
