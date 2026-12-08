package com.pending.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockConstruction;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.widget.Button;
import android.widget.CompoundButton;

import androidx.appcompat.app.AlertDialog;

import com.pending.R;
import com.pending.model.GoogleCalendarStatus;
import com.pending.network.SessionManager;
import com.pending.repository.NetworkCallback;
import com.pending.repository.PendingRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedConstruction;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AuthorizationSecuritySettingsActivityTest {
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String LINK = "Link to Google Calendar";
    private static final String UNLINK = "Unlink from Google Calendar";
    private GoogleCalendarStatus serverStatus;
    private boolean statusUnavailable;
    private boolean disconnectFails;

    @Before
    public void signIn() {
        session().saveSession("test-token", 42L, "calendar_test@example.com", "Calendar Test");
    }

    @After
    public void clearSession() {
        GoogleCalendarPreferences.forSignedInUser(RuntimeEnvironment.getApplication()).clear();
        session().clearSession();
    }

    @Test
    public void browserReturnUsesServerStatusAndConfirmedLinkIsCached() {
        serverStatus = new GoogleCalendarStatus(false, false, null);
        try (MockedConstruction<PendingRepository> ignored = mockCalendarRequests()) {
            try (var controller = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
                var activity = controller.get();
                Button button = activity.findViewById(R.id.googleCalendarLinkButton);
                assertEquals(LINK, button.getText().toString());
                button.performClick();
                assertEquals(Uri.parse(AUTH_URL), shadowOf(activity).getNextStartedActivity().getData());

                Intent successCallback = new Intent(Intent.ACTION_VIEW,
                        Uri.parse("pending://calendar-callback?status=success"));
                controller.pause().newIntent(successCallback).resume();
                assertEquals(LINK, button.getText().toString());

                serverStatus = new GoogleCalendarStatus(true, false, "linked@example.com");
                controller.pause().newIntent(successCallback).resume();
                assertEquals(UNLINK, button.getText().toString());
                assertFalse(activity.<CompoundButton>findViewById(
                        R.id.googleCalendarSyncSwitch).isChecked());
            }

            statusUnavailable = true;
            try (var reopened = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
                assertEquals(UNLINK, label(reopened.get()));
            }
        }
    }

    @Test
    @Config(qualifiers = "night")
    public void unlinkKeepsConfirmedStateOnErrorAndClearsCacheOnSuccess() {
        serverStatus = new GoogleCalendarStatus(true, true, "linked@example.com");
        try (MockedConstruction<PendingRepository> ignored = mockCalendarRequests()) {
            try (var controller = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
                var activity = controller.get();
                Button button = activity.findViewById(R.id.googleCalendarLinkButton);
                assertEquals(UNLINK, label(activity));

                disconnectFails = true;
                confirmUnlink(button);
                assertEquals(UNLINK, label(activity));
                assertTrue(button.isEnabled());

                disconnectFails = false;
                confirmUnlink(button);
                assertEquals(LINK, label(activity));
            }

            statusUnavailable = true;
            try (var reopened = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
                assertEquals(LINK, label(reopened.get()));
            }
        }
    }

    @Test
    public void accountSwitchKeepsCachedCalendarStatusPrivate() {
        serverStatus = new GoogleCalendarStatus(true, false, "linked@example.com");
        try (MockedConstruction<PendingRepository> ignored = mockCalendarRequests();
             var first = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
            assertEquals(UNLINK, label(first.get()));
            first.pause();
            statusUnavailable = true;
            // These distinct Pending emails collided in the old email-based cache key.
            session().saveSession("other-test-token", 43L, "calendar+test@example.com", "Other Test");
            try (var second = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
                assertEquals(LINK, label(second.get()));
            }

            first.resume();
            assertTrue(first.get().isFinishing());
        } finally {
            signIn();
        }

        try (MockedConstruction<PendingRepository> ignored = mockCalendarRequests();
             var reopened = Robolectric.buildActivity(AuthorizationSecuritySettingsActivity.class).setup()) {
            assertEquals(UNLINK, label(reopened.get()));
        }
    }

    private MockedConstruction<PendingRepository> mockCalendarRequests() {
        return mockConstruction(PendingRepository.class, (repository, context) -> {
            doAnswer(invocation -> {
                NetworkCallback<GoogleCalendarStatus> callback = invocation.getArgument(0);
                if (statusUnavailable) {
                    callback.onError("Status unavailable");
                } else {
                    callback.onSuccess(serverStatus);
                }
                return null;
            }).when(repository).getGoogleCalendarStatus(any());

            doAnswer(invocation -> {
                NetworkCallback<String> callback = invocation.getArgument(0);
                callback.onSuccess(AUTH_URL);
                return null;
            }).when(repository).getGoogleCalendarAuthUrl(any());

            doAnswer(invocation -> {
                NetworkCallback<Void> callback = invocation.getArgument(0);
                if (disconnectFails) {
                    callback.onError("Unlink failed");
                } else {
                    serverStatus = new GoogleCalendarStatus(false, false, null);
                    callback.onSuccess(null);
                }
                return null;
            }).when(repository).disconnectGoogleCalendar(any());
        });
    }

    private static void confirmUnlink(Button button) {
        button.performClick();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static String label(AuthorizationSecuritySettingsActivity activity) {
        return activity.<Button>findViewById(R.id.googleCalendarLinkButton).getText().toString();
    }

    private static SessionManager session() {
        return SessionManager.getInstance(RuntimeEnvironment.getApplication());
    }
}
