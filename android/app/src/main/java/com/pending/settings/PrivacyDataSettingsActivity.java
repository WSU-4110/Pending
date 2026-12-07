package com.pending.settings;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.pending.MainActivity;
import com.pending.R;
import com.pending.notifications.ReminderScheduler;
import com.pending.repository.NetworkCallback;
import com.pending.repository.PendingRepository;

public class PrivacyDataSettingsActivity extends AppCompatActivity {

    private PendingRepository repository;
    private boolean deleting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_privacydata_settings);
        View root = findViewById(R.id.pirvacyDataRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(root);
        repository = new PendingRepository(this);

        findViewById(R.id.privacyDataSettingsBack).setOnClickListener(view -> finish());
        ViewCompat.setAccessibilityHeading(findViewById(R.id.privacyDataSettingsTitle), true);

        View deleteAccountButton = findViewById(R.id.settingsPrivacyDataDeleteAccount);
        if (deleteAccountButton != null) {
            deleteAccountButton.setOnClickListener(view -> confirmDeleteAccount(deleteAccountButton));
        }
    }

    private void confirmDeleteAccount(View triggerButton) {
        if (deleting) return;

        new AlertDialog.Builder(this)
                .setTitle("Delete Account")
                .setMessage("This will permanently delete your account, tasks, and reminders. This action cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {
                    if (deleting) return;
                    deleting = true;
                    triggerButton.setEnabled(false);

                    repository.deleteAccount(new NetworkCallback<String>() {
                        @Override
                        public void onSuccess(String result) {
                            if (isFinishing() || isDestroyed()) return;
                            ReminderScheduler.clearAll(PrivacyDataSettingsActivity.this);
                            getSharedPreferences("MainActivity", MODE_PRIVATE)
                                    .edit()
                                    .remove("first_name")
                                    .apply();

                            Toast.makeText(
                                    PrivacyDataSettingsActivity.this,
                                    "Your account has been deleted.",
                                    Toast.LENGTH_LONG
                            ).show();

                            Intent intent = new Intent(PrivacyDataSettingsActivity.this, MainActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            finish();
                        }

                        @Override
                        public void onError(String errorMessage) {
                            deleting = false;
                            if (isFinishing() || isDestroyed()) return;
                            triggerButton.setEnabled(true);
                            Toast.makeText(
                                    PrivacyDataSettingsActivity.this,
                                    errorMessage,
                                    Toast.LENGTH_LONG
                            ).show();
                        }
                    });
                })
                .show();
    }
}