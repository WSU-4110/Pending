package com.pending.settings;

import android.os.Bundle;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.pending.R;
import com.pending.model.AppPreferences;
import com.pending.repository.NetworkCallback;

public final class NotificationSettingsActivity extends AppCompatActivity {

    private boolean isBindingUI = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        NotificationPreferences preferences = NotificationPreferences.forSignedInUser(this);
        if (preferences == null) {
            Toast.makeText(this, R.string.settings_notifications_sign_in, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_notification_settings);
        View root = findViewById(R.id.notificationSettingsRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);

        int background = ContextCompat.getColor(this, R.color.notification_settings_background);
        boolean lightBackground = ColorUtils.calculateLuminance(background) > 0.5;
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), root);
        bars.setAppearanceLightStatusBars(lightBackground);
        bars.setAppearanceLightNavigationBars(lightBackground);

        findViewById(R.id.notificationSettingsBack).setOnClickListener(view -> finish());
        ViewCompat.setAccessibilityHeading(findViewById(R.id.notificationSettingsTitle), true);
        ViewCompat.setAccessibilityHeading(findViewById(R.id.notificationIconStyleTitle), true);

        RadioGroup iconStyle = findViewById(R.id.notificationIconStyle);
        iconStyle.check(preferences.getIconStyle() == NotificationPreferences.IconStyle.LARGE
                ? R.id.notificationIconLarge : R.id.notificationIconSmall);
        iconStyle.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.notificationIconSmall) {
                preferences.setIconStyle(NotificationPreferences.IconStyle.SMALL);
            } else if (checkedId == R.id.notificationIconLarge) {
                preferences.setIconStyle(NotificationPreferences.IconStyle.LARGE);
            }
        });

        MaterialSwitch sound = findViewById(R.id.notificationSound);
        sound.setChecked(preferences.isSoundEnabled());
        sound.setOnCheckedChangeListener((button, checked) -> {
            if(isBindingUI) return;
            preferences.setSoundEnabled(checked);
            pushChanges(preferences);
        });

        MaterialSwitch vibration = findViewById(R.id.notificationVibration);
        vibration.setChecked(preferences.isVibrationEnabled());
        vibration.setOnCheckedChangeListener((button, checked) -> {
            if(isBindingUI) return;
            preferences.setVibrationEnabled(checked);
            pushChanges(preferences);
        });

        MaterialSwitch email = findViewById(R.id.notificationEmail);
        email.setChecked(preferences.isEmailEnabled());
        email.setOnCheckedChangeListener((button, checked) -> {
            if(isBindingUI) return;
            preferences.setEmailEnabled(checked);
            pushChanges(preferences);
        });

        preferences.syncFromServer(new NetworkCallback<AppPreferences>() {
            @Override
            public void onSuccess(AppPreferences result) {
                if(!isFinishing() && !isDestroyed()) {
                    bindSwitches(preferences, sound, vibration, email);
                }
            }

            // Empty since we want to keep cached values if the server doesn't respond.
            @Override
            public void onError(String errorMessage) {}
        });
    }

    private void bindSwitches(NotificationPreferences preferences,
                              MaterialSwitch sound,
                              MaterialSwitch vibration,
                              MaterialSwitch email) {
        isBindingUI = true;
        sound.setChecked(preferences.isSoundEnabled());
        vibration.setChecked(preferences.isVibrationEnabled());
        email.setChecked(preferences.isEmailEnabled());
        isBindingUI = false;
    }

    private void pushChanges(NotificationPreferences preferences) {
        preferences.pushToServer(new NetworkCallback<AppPreferences>() {
            @Override
            public void onSuccess(AppPreferences result) {}

            @Override
            public void onError(String errorMessage) {
                if(!isFinishing() && !isDestroyed()) {
                    Toast.makeText(
                            NotificationSettingsActivity.this,
                            "Saved locally; failed to sync: " + errorMessage,
                            Toast.LENGTH_SHORT
                    ).show();
                }
            }
        });
    }
}
