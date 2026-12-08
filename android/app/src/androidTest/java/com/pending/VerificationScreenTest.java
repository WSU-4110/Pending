package com.pending;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.pending.model.AuthResponse;
import com.pending.network.SessionManager;
import com.pending.repository.NetworkCallback;
import com.pending.repository.PendingRepository;
import com.pending.ui.VerificationCodeInput;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

@RunWith(AndroidJUnit4.class)
public class VerificationScreenTest {
    private static final String EMAIL = "skyler.lee@example.test";

    private SessionManager session;
    private String previousToken;
    private Long previousUserId;
    private String previousEmail;
    private String previousName;

    @Before
    public void suspendExistingSession() {
        // A previously signed-in Activity can navigate to the dashboard while a test opens verification.
        session = SessionManager.getInstance(ApplicationProvider.getApplicationContext());
        if (!session.isLoggedIn()) return;

        previousToken = session.getToken();
        previousUserId = session.getUserId();
        previousEmail = session.getUserEmail();
        previousName = session.getUserName();
        session.clearSession();
    }

    @After
    public void restoreExistingSession() {
        if (previousToken != null) {
            session.saveSession(previousToken, previousUserId, previousEmail, previousName);
        }
    }

    @Test
    public void nativeEditingAndAutofillKeepOnlySixVisibleDigits() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                showVerification(activity);
                VerificationCodeInput code = activity.findViewById(R.id.editInboxCodeNumberSigned);
                assertFalse(code.hasFocus());
                code.requestFocus();
                InputConnection input = code.onCreateInputConnection(new EditorInfo());
                assertNotNull(input);

                input.commitText("a-+", 1);
                assertEquals("", code.getText().toString());
                input.commitText("00-123456", 1);
                assertEquals("001234", code.getText().toString());
                assertTrue(code.hasCompleteCode());
                if (code.getTransformationMethod() != null) {
                    assertEquals("001234", code.getTransformationMethod()
                            .getTransformation(code.getText(), code).toString());
                }

                input.deleteSurroundingText(1, 0);
                assertEquals("00123", code.getText().toString());
                assertFalse(code.hasCompleteCode());
                input.setSelection(2, 3);
                input.commitText("9", 1);
                assertEquals("00923", code.getText().toString());

                code.setSelection(0, code.length());
                ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData previousClip = clipboard.getPrimaryClip();
                try {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Test code", "000456"));
                    assertTrue(code.onTextContextMenuItem(android.R.id.paste));
                    assertEquals("000456", code.getText().toString());
                } finally {
                    if (previousClip != null) clipboard.setPrimaryClip(previousClip);
                    else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip();
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    assertArrayEquals(new String[]{"smsOTPCode"}, code.getAutofillHints());
                    code.autofill(AutofillValue.forText("006789"));
                    assertEquals("006789", code.getText().toString());
                }
            });
        }
    }

    @Test
    public void onlyCompleteCodeReachesRepositoryAndResendUsesRecipient() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                RecordingRepository repository = new RecordingRepository(activity);
                setRepository(activity, repository);
                showVerification(activity);
                TextView recipient = activity.findViewById(R.id.userEmailText);
                assertEquals(EMAIL, recipient.getText().toString());
                VerificationCodeInput code = activity.findViewById(R.id.editInboxCodeNumberSigned);
                View error = activity.findViewById(R.id.verificationError);
                View verify = activity.findViewById(R.id.confirmEmailVerificationButton);

                verify.performClick();
                assertEquals(View.VISIBLE, error.getVisibility());
                assertEquals(0, repository.verifyCalls);
                code.setText("001");
                assertEquals(View.GONE, error.getVisibility());
                verify.performClick();
                assertEquals(View.VISIBLE, error.getVisibility());
                assertEquals(0, repository.verifyCalls);

                code.setText("001234");
                verify.performClick();
                assertEquals(View.GONE, error.getVisibility());
                assertEquals(1, repository.verifyCalls);
                assertEquals(EMAIL, repository.verifyEmail);
                assertEquals("001234", repository.verifyCode);

                activity.findViewById(R.id.resendCodeText).performClick();
                assertEquals(EMAIL, repository.resendEmail);
                activity.findViewById(R.id.backButtonLogin).performClick();
                assertNotNull(activity.findViewById(R.id.createAccountButton));
            });
        }
    }

    @Test
    public void keyboardRevealsWholeRowAndAllowsScrollingToVerify() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(VerificationScreenTest::showVerification);
            assertKeyboard(scenario, false);
            onView(withId(R.id.editInboxCodeNumberSigned)).perform(click());
            assertKeyboard(scenario, true);

            scenario.onActivity(activity -> {
                NestedScrollView scroll = activity.findViewById(R.id.verificationScroll);
                VerificationCodeInput code = activity.findViewById(R.id.editInboxCodeNumberSigned);
                assertInViewport(scroll, code);
                View verify = activity.findViewById(R.id.confirmEmailVerificationButton);
                scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
                assertInViewport(scroll, verify);
                code.setText("001");
                code.setSelection(code.length());
            });
            assertKeyboard(scenario, true);
            scenario.onActivity(activity ->
                    assertInViewport(activity.findViewById(R.id.verificationScroll),
                            activity.findViewById(R.id.confirmEmailVerificationButton)));
            pressBack();
            assertKeyboard(scenario, false);
            scenario.onActivity(activity -> {
                VerificationCodeInput code = activity.findViewById(R.id.editInboxCodeNumberSigned);
                assertEquals("001", code.getText().toString());
            });
        }
    }

    private static void assertKeyboard(ActivityScenario<MainActivity> scenario, boolean expected) {
        AtomicBoolean visible = new AtomicBoolean();
        long deadline = SystemClock.uptimeMillis() + 5000;
        do {
            scenario.onActivity(activity -> {
                WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(
                        activity.findViewById(R.id.verificationScroll));
                visible.set(insets != null && insets.isVisible(WindowInsetsCompat.Type.ime()));
            });
            if (visible.get() == expected) return;
            SystemClock.sleep(50);
        } while (SystemClock.uptimeMillis() < deadline);
        assertEquals("Keyboard visibility", expected, visible.get());
    }

    private static void assertInViewport(NestedScrollView scroll, View view) {
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        scroll.offsetDescendantRectToMyCoords(view, bounds);
        int top = scroll.getScrollY() + scroll.getPaddingTop();
        int bottom = scroll.getScrollY() + scroll.getHeight() - scroll.getPaddingBottom();
        assertTrue("View " + bounds + " must fit within " + top + "–" + bottom,
                bounds.top >= top && bounds.bottom <= bottom);
    }

    private static void showVerification(MainActivity activity) {
        try {
            Method method = MainActivity.class.getDeclaredMethod("showVerifyEmailScreen", String.class);
            method.setAccessible(true);
            method.invoke(activity, EMAIL);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void setRepository(MainActivity activity, PendingRepository repository) {
        try {
            Field field = MainActivity.class.getDeclaredField("repository");
            field.setAccessible(true);
            field.set(activity, repository);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static final class RecordingRepository extends PendingRepository {
        int verifyCalls;
        String verifyEmail;
        String verifyCode;
        String resendEmail;

        RecordingRepository(Context context) {
            super(context);
        }

        @Override
        public void verifyEmail(String email, String code, NetworkCallback<AuthResponse> callback) {
            verifyCalls++;
            verifyEmail = email;
            verifyCode = code;
        }

        @Override
        public void resendVerification(String email, NetworkCallback<String> callback) {
            resendEmail = email;
        }
    }
}
