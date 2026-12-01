package com.pending;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;

import android.text.InputType;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.pending.model.AppPreferences;
import com.pending.model.AuthResponse;
import com.pending.model.PendingItem;
import com.pending.network.SessionManager;
import com.pending.repository.NetworkCallback;
import com.pending.repository.PendingRepository;
import com.pending.settings.NotificationPreferences;
import com.pending.settings.NotificationSettingsActivity;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;

import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;


import java.util.List;

public class MainActivity extends AppCompatActivity {
  
    private PendingRepository repository;
    private SessionManager sessionManager;

    private final androidx.activity.result.ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(
                    new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    isGranted -> {
                        if (isGranted && repository != null) {
                            repository.syncRemindersOnStartup();
                        }
                    }
            );

    private void ensureNotificationPermissionAndSync() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                        this, android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            showBrandedNotificationPrompt();
        } else if (repository != null) {
            repository.syncRemindersOnStartup();
        }
    }

    private void showBrandedNotificationPrompt() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_notification_permission, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .setCancelable(true)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        dialogView.findViewById(R.id.btnAllowNotifications).setOnClickListener(v -> {
            dialog.dismiss();
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        });

        dialogView.findViewById(R.id.btnSkipNotifications).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        repository = new PendingRepository(this);
        sessionManager = SessionManager.getInstance(this);

        if (sessionManager.isLoggedIn()) {
            if (Boolean.TRUE.equals(getLastCustomNonConfigurationInstance())) {
                showSettingsScreen();
            } else {
                validateSessionOnBoot();
            }
        } else {
            showLandingScreen();
        }
    }

    @Override
    public Object onRetainCustomNonConfigurationInstance() {
        return findViewById(R.id.settingsRoot) != null;
    }

    private void validateSessionOnBoot() {
        repository.verifySession(new NetworkCallback<Boolean>() {
            @Override
            public void onSuccess(Boolean result) {
                syncPreferencesFromServer();
                showDashboardScreen();
            }

            @Override
            public void onError(String errorType) {
                getPreferences(MODE_PRIVATE).edit().remove("first_name").apply();

                if(errorType.equals("INVALID_TOKEN")) {
                    Toast.makeText(MainActivity.this, "Your session has expired. Please sign in again.", Toast.LENGTH_LONG).show();
                }else{
                    Toast.makeText(MainActivity.this, "Unable to connect to the server. You have been logged out.", Toast.LENGTH_LONG).show();
                }

                showLoginScreen();
            }
        });
    }

    private void showLandingScreen() {
        setContentView(R.layout.account_page);

        Button createAccountButton = findViewById(R.id.createAccountButton);
        Button loginButton = findViewById(R.id.loginButton);

        if (createAccountButton != null) {
            createAccountButton.setOnClickListener(v -> showRegisterScreen());
        }

        if (loginButton != null) {
            loginButton.setOnClickListener(v -> showLoginScreen());
        }
    }

    private void showLoginScreen() {
        setContentView(R.layout.login_account_page);

        EditText emailInput = findViewById(R.id.editTextEmailAddress2);
        EditText passwordInput = findViewById(R.id.editTextPassword2);
        Button confirmLoginButton = findViewById(R.id.confirmLoginButton);
        ImageButton backButton = findViewById(R.id.backButtonLogin);

        if (backButton != null) {
            backButton.setOnClickListener(v -> showLandingScreen());
        }

        TextView createAccountLink =
                findViewById(R.id.loginToRegisterLink);

        if (createAccountLink != null) {
            createAccountLink.setOnClickListener(v -> showRegisterScreen());
        }

        if (backButton != null) {
            backButton.setOnClickListener(v -> showLandingScreen());
        }

        if (confirmLoginButton != null) {
            confirmLoginButton.setOnClickListener(v -> {
                String email = emailInput != null ? emailInput.getText().toString().trim() : "";
                String password = passwordInput != null ? passwordInput.getText().toString() : "";

                if (TextUtils.isEmpty(email) || TextUtils.isEmpty(password)) {
                    Toast.makeText(MainActivity.this, "Please enter both email and password", Toast.LENGTH_SHORT).show();
                    return;
                }

                repository.login(email, password, new NetworkCallback<AuthResponse>() {

                    @Override
                    public void onSuccess(AuthResponse result) {

                        String firstName = result.getFirstName();

                        getPreferences(MODE_PRIVATE)
                                .edit()
                                .putString("first_name",
                                        firstName != null ? firstName : "")
                                .apply();

                        syncPreferencesFromServer();
                        Toast.makeText(MainActivity.this,
                                "Logged in successfully!",
                                Toast.LENGTH_SHORT).show();

                        showDashboardScreen();
                    }



                    @Override
                    public void onError(String errorMessage) {
                        if(errorMessage.equals("UNVERIFIED")) {
                            Toast.makeText(MainActivity.this, "Please verify your email before logging in.", Toast.LENGTH_LONG).show();
                            showVerifyEmailScreen(email);
                        } else {
                            Toast.makeText(MainActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                        }
                    }
                });
            });
        }
    }

    private void showRegisterScreen() {
        setContentView(R.layout.create_account);

        EditText firstNameInput = findViewById(R.id.editTextFirstName);
        EditText lastNameInput = findViewById(R.id.editTextLastName);

        EditText emailInput = findViewById(R.id.editTextEmailAddress);
        EditText passwordInput = findViewById(R.id.editTextPassword);

        TextView passwordRequirements =
                findViewById(R.id.passwordCorrectnessText);

        if (passwordInput != null && passwordRequirements != null) {
            passwordInput.addTextChangedListener(
                    new android.text.TextWatcher() {

                        @Override
                        public void beforeTextChanged(
                                CharSequence s, int start, int count, int after) {
                        }

                        @Override
                        public void onTextChanged(
                                CharSequence s, int start, int before, int count) {

                            String password = s.toString();

                            boolean lengthValid = password.length() >= 13;
                            boolean uppercaseValid =
                                    password.matches("(?s).*[A-Z].*");
                            boolean specialValid =
                                    password.matches("(?s).*[^a-zA-Z0-9].*");

                            passwordRequirements.setText(
                                    (lengthValid ? "✅" : "○") +
                                            "  13 or more characters\n" +
                                            (uppercaseValid ? "✅" : "○") +
                                            "  1 uppercase letter\n" +
                                            (specialValid ? "✅" : "○") +
                                            "  1 special character"
                            );
                        }

                        @Override
                        public void afterTextChanged(android.text.Editable s) {
                        }
                    }
            );
        }

        EditText confirmPasswordInput = findViewById(R.id.editTextConfirmPassword);
        Button confirmCreateAccountButton = findViewById(R.id.confirmCreateAccountButton);
        ImageButton backButton = findViewById(R.id.backButtonLogin);

        TextView loginLink = findViewById(R.id.alreadyRegisteredLink);

        if (loginLink != null) {
            loginLink.setOnClickListener(v -> showLoginScreen());
        }

        if (backButton != null) {
            backButton.setOnClickListener(v -> showLandingScreen());
        }

        if (confirmCreateAccountButton != null) {
            confirmCreateAccountButton.setOnClickListener(v -> {
                String email = emailInput != null ? emailInput.getText().toString().trim() : "";
                String password = passwordInput != null ? passwordInput.getText().toString() : "";
                String confirmPassword = confirmPasswordInput != null ? confirmPasswordInput.getText().toString() : "";

                if (TextUtils.isEmpty(email) || TextUtils.isEmpty(password)) {
                    Toast.makeText(MainActivity.this, "Email and password are required", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (!password.equals(confirmPassword)) {
                    Toast.makeText(MainActivity.this, "Passwords do not match", Toast.LENGTH_SHORT).show();
                    return;
                }

                boolean lengthValid = password.length() >= 13;
                boolean uppercaseValid = password.matches("(?s).*[A-Z].*");
                boolean specialValid =
                        password.matches("(?s).*[^a-zA-Z0-9].*");

                if (!lengthValid || !uppercaseValid || !specialValid) {
                    passwordInput.setError(
                            "Password must have at least 13 characters, " +
                                    "1 uppercase letter, and 1 special character."
                    );
                    passwordInput.requestFocus();
                    return;
                }

                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    emailInput.setError("Enter a valid email address");
                    emailInput.requestFocus();
                    return;
                }


                String firstName = firstNameInput.getText().toString().trim();
                String lastName = lastNameInput.getText().toString().trim();

                if (firstName.isEmpty()) {
                    firstNameInput.setError("First name is required");
                    firstNameInput.requestFocus();
                    return;
                }

                if (lastName.isEmpty()) {
                    lastNameInput.setError("Last name is required");
                    lastNameInput.requestFocus();
                    return;
                }


                repository.register(email, password, firstName, lastName, new NetworkCallback<AuthResponse>() {

                    @Override
                    public void onSuccess(AuthResponse result) {

                        getPreferences(MODE_PRIVATE)
                                .edit()
                                .putString("first_name", firstName)
                                .apply();

                        Toast.makeText(
                                MainActivity.this,
                                "Account created successfully! Check your email for the verification code.",
                                Toast.LENGTH_SHORT
                        ).show();

                        showVerifyEmailScreen(email);
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(
                                MainActivity.this,
                                errorMessage,
                                Toast.LENGTH_LONG
                        ).show();
                    }

                });
            });
        }
    }

    private com.pending.ui.PendingOverviewController pendingUi;
    private androidx.activity.OnBackPressedCallback pendingBack;

    private void showDashboardScreen() {
        ensureNotificationPermissionAndSync();
        showPendingScreen(false); }

    private void showPendingScreen(boolean overview) {
        disposePendingScreen();
        if (pendingBack == null) {
            pendingBack = new androidx.activity.OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {
                    showDashboardScreen();
                }
            };
            getOnBackPressedDispatcher().addCallback(this, pendingBack);
        }
        pendingBack.setEnabled(overview);
        pendingUi = new com.pending.ui.PendingOverviewController(this, repository,
            new com.pending.ui.PendingOverviewController.Host() {
                public void home() { showDashboardScreen(); }
                public void overview() { showPendingScreen(true); }
                public void completed() { showCompletedScreen(); }
                public void settings() { showSettingsScreen(); }
                public void create() { startActivity(CreateTaskActivity.newIntent(MainActivity.this, null)); }
                public void edit(PendingItem item) { startActivity(CreateTaskActivity.newIntent(MainActivity.this, item)); }
            }, overview, getPreferences(MODE_PRIVATE).getString("first_name", ""));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingUi != null) pendingUi.refresh();
        if (findViewById(R.id.completedRecyclerView) != null) refreshCompleted();
    }

    @Override
    protected void onDestroy() {
        if (pendingUi != null) pendingUi.dispose();
        super.onDestroy();
    }

    private void showSettingsScreen() {
        disposePendingScreen();
        setContentView(R.layout.activity_settings);

        com.google.android.material.materialswitch.MaterialSwitch darkTheme =
                findViewById(R.id.settingsDarkTheme);
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        darkTheme.setChecked(nightMode == Configuration.UI_MODE_NIGHT_YES);
        darkTheme.setOnCheckedChangeListener((button, checked) -> {
                ((PendingApplication) getApplication()).setDarkTheme(checked);
                NotificationPreferences prefs = NotificationPreferences.forSignedInUser(MainActivity.this);
                if(prefs != null) {
                    prefs.pushToServer(null);
                }
        });


        // Match the Settings canvas while this screen is visible.
        final int previousStatusColor = getWindow().getStatusBarColor();
        final int previousNavigationColor = getWindow().getNavigationBarColor();
        final int previousSystemUi = getWindow().getDecorView().getSystemUiVisibility();
        int canvasColor = androidx.core.content.ContextCompat.getColor(this, R.color.settings_background);
        getWindow().setStatusBarColor(canvasColor);
        getWindow().setNavigationBarColor(canvasColor);
        int lightBarFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(getResources().getBoolean(R.bool.light_system_bars)
                ? previousSystemUi | lightBarFlags : previousSystemUi & ~lightBarFlags);
        findViewById(R.id.settingsRoot).addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) { }

            @Override
            public void onViewDetachedFromWindow(View view) {
                getWindow().setStatusBarColor(previousStatusColor);
                getWindow().setNavigationBarColor(previousNavigationColor);
                getWindow().getDecorView().setSystemUiVisibility(previousSystemUi);
                view.removeOnAttachStateChangeListener(this);
            }
        });

        String name = sessionManager.getUserName();
        String email = sessionManager.getUserEmail();
        TextView profileName = findViewById(R.id.settingsProfileName);
        TextView profileEmail = findViewById(R.id.settingsProfileEmail);
        TextView avatar = findViewById(R.id.settingsAvatar);
        profileName.setText(TextUtils.isEmpty(name) ? getString(R.string.settings_profile_fallback) : name);
        profileEmail.setText(TextUtils.isEmpty(email) ? getString(R.string.settings_email_fallback) : email);
        StringBuilder initials = new StringBuilder();
        if (!TextUtils.isEmpty(name) && !name.trim().isEmpty()) {
            String[] parts = name.trim().split("\\s+");
            initials.appendCodePoint(parts[0].codePointAt(0));
            if (parts.length > 1) {
                initials.appendCodePoint(parts[parts.length - 1].codePointAt(0));
            }
        }
        avatar.setText(initials.length() == 0 ? getString(R.string.settings_avatar_fallback)
                : initials.toString().toUpperCase(Locale.getDefault()));
        TextView version = findViewById(R.id.settingsVersion);
        try {
            String versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            version.setText(getString(R.string.settings_version, versionName));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            version.setVisibility(View.GONE);
        }

        NotificationPreferences notificationPreferences = NotificationPreferences.forSignedInUser(this);
        MaterialSwitch notifications = findViewById(R.id.settingsNotificationsSwitch);
        notifications.setEnabled(notificationPreferences != null);
        if (notificationPreferences != null) {
            final boolean[] isBindingNotifications = {false};

            notifications.setChecked(notificationPreferences.isNotificationsEnabled());
            notifications.setOnCheckedChangeListener((button, checked) -> {
                if(isBindingNotifications[0]) return;
                notificationPreferences.setNotificationsEnabled(checked);
                notificationPreferences.pushToServer(new NetworkCallback<AppPreferences>() {
                    @Override
                    public void onSuccess(AppPreferences result) {

                    }

                    @Override
                    public void onError(String errorMessage) {
                        if(!isFinishing() && !isDestroyed()) {
                            Toast.makeText(
                                    MainActivity.this,
                                    "Saved locally; failed to sync: " + errorMessage,
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                    }
                });

                notificationPreferences.syncFromServer(new NetworkCallback<AppPreferences>() {
                    @Override
                    public void onSuccess(AppPreferences result) {
                        if (!isFinishing() && !isDestroyed() && findViewById(R.id.settingsRoot) != null) {
                            isBindingNotifications[0] = true;
                            notifications.setChecked(notificationPreferences.isNotificationsEnabled());
                            isBindingNotifications[0] = false;
                        }
                    }

                    @Override
                    public void onError(String errorMessage) { }
                });
            });
        }

        findViewById(R.id.settingsNotificationsEntry).setOnClickListener(v ->
                startActivity(new Intent(this, NotificationSettingsActivity.class)));

        findViewById(R.id.logoutButton).setOnClickListener(v -> {
            com.pending.notifications.ReminderScheduler.clearAll(this);
            sessionManager.logout();
            getPreferences(MODE_PRIVATE)
                    .edit()
                    .remove("first_name")
                    .apply();

            showLoginScreen();
        });

        com.google.android.material.bottomnavigation.BottomNavigationView bottomNav =
                findViewById(R.id.bottomNavigation);

        // The scoped item background highlights icon and label together, as in the references.
        bottomNav.setItemActiveIndicatorEnabled(false);
        bottomNav.setSelectedItemId(R.id.nav_settings);

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_pending) {
                showDashboardScreen();
                return true;
            }

            if (id == R.id.nav_settings) {
                return true;
            }

            if (id == R.id.nav_completed) {
                showCompletedScreen();
                return true;
            }

            return false;
        });
    }

    private void showCompletedScreen() {
        disposePendingScreen();
        setContentView(R.layout.activity_completed);

        com.google.android.material.bottomnavigation.BottomNavigationView bottomNav =
                findViewById(R.id.bottomNavigation);

        refreshCompleted();
        bottomNav.setSelectedItemId(R.id.nav_completed);

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();

            if (id == R.id.nav_pending) {
                showDashboardScreen();
                return true;
            }

            if (id == R.id.nav_completed) {
                return true;
            }

            if (id == R.id.nav_settings) {
                showSettingsScreen();
                return true;
            }

            return false;
        });
    }

    private int completedRequest;

    private void refreshCompleted() {
        androidx.recyclerview.widget.RecyclerView list = findViewById(R.id.completedRecyclerView);
        TextView message = findViewById(R.id.completedEmptyText);
        int request = ++completedRequest;
        if (list.getAdapter() == null) {
            list.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this));
            list.setAdapter(new com.pending.ui.PendingUiTaskAdapter(false, null));
        }
        list.setVisibility(View.GONE);
        message.setVisibility(View.VISIBLE);
        message.setText("Loading completed tasks…");
        message.setOnClickListener(null);
        repository.fetchAllItems(new NetworkCallback<java.util.List<PendingItem>>() {
            private boolean current() {
                return request == completedRequest && !isDestroyed()
                        && list == findViewById(R.id.completedRecyclerView);
            }

            public void onSuccess(java.util.List<PendingItem> items) {
                if (!current()) return;
                java.util.List<PendingItem> done = com.pending.ui.PendingTaskPresentation.filter(items, "", null, 2);
                ((com.pending.ui.PendingUiTaskAdapter) list.getAdapter()).submit(done);
                list.setVisibility(done.isEmpty() ? View.GONE : View.VISIBLE);
                message.setText("No completed tasks yet.\nFinished tasks will appear here.");
                message.setVisibility(done.isEmpty() ? View.VISIBLE : View.GONE);
            }

            public void onError(String error) {
                if (!current()) return;
                message.setText("Couldn’t load completed tasks. Tap to retry.");
                message.setOnClickListener(v -> refreshCompleted());
            }
        });
    }

    private void disposePendingScreen() {
        if (pendingUi != null) {
            pendingUi.dispose();
            pendingUi = null;
        }
        if (pendingBack != null) pendingBack.setEnabled(false);
    }

    private void showVerifyEmailScreen(String email) {
        setContentView(R.layout.verify_email);

        // Resize only this screen above the keyboard, then restore the shared Activity window.
        final int previousSoftInputMode = getWindow().getAttributes().softInputMode;
        getWindow().setSoftInputMode((previousSoftInputMode
                & ~android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        findViewById(R.id.verificationScroll).addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) { }

            @Override
            public void onViewDetachedFromWindow(View view) {
                getWindow().setSoftInputMode(previousSoftInputMode);
                view.removeOnAttachStateChangeListener(this);
            }
        });

        TextView recipient = findViewById(R.id.userEmailText);
        if (recipient != null) recipient.setText(email);

        EditText codeInput = findViewById(R.id.editInboxCodeNumberSigned);
        Button verifyButton = findViewById(R.id.confirmEmailVerificationButton);
        Button resendButton = findViewById(R.id.resendCodeText);
        ImageButton backButton = findViewById(R.id.backButtonLogin);

        if (backButton != null) {
            backButton.setOnClickListener(v -> showLandingScreen());
        }

        if (verifyButton != null) {
            verifyButton.setOnClickListener(v -> {
                String code = codeInput != null ? codeInput.getText().toString().trim() : "";

                if(TextUtils.isEmpty(code)) {
                    Toast.makeText(MainActivity.this, "Please enter the 6-digit code", Toast.LENGTH_SHORT).show();
                    return;
                }

                repository.verifyEmail(email, code, new NetworkCallback<AuthResponse>() {
                    @Override
                    public void onSuccess(AuthResponse result) {
                        syncPreferencesFromServer();
                        Toast.makeText(MainActivity.this, "Email verified successfully!", Toast.LENGTH_SHORT).show();
                        showDashboardScreen();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(MainActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    }
                });
            });
        }

        if (resendButton != null) {
            resendButton.setOnClickListener(v -> {
                repository.resendVerification(email, new NetworkCallback<String>() {
                    @Override
                    public void onSuccess(String result) {
                        Toast.makeText(MainActivity.this, "A new code has been sent.", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Toast.makeText(MainActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                    }
                });
            });
        }
    }

    private void syncPreferencesFromServer() {
        NotificationPreferences prefs = NotificationPreferences.forSignedInUser(this);
        if(prefs != null) {
            prefs.syncFromServer(null);
        }
    }
}
