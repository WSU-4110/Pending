package com.pending.ui;

import static org.junit.Assert.assertEquals;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.view.Window;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.pending.CreateTaskActivity;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class AssignmentFiveProgressAndChromeTest {
    @Test
    public void setProgressReportsNormalAndClampedValues() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            PendingProgressRingView ring = new PendingProgressRingView(
                    instrumentation.getTargetContext(), null);
            ring.setProgress(47);
            assertEquals("47 percent completed", ring.getContentDescription());
            ring.setProgress(Integer.MIN_VALUE);
            assertEquals("0 percent completed", ring.getContentDescription());
            ring.setProgress(Integer.MAX_VALUE);
            assertEquals("100 percent completed", ring.getContentDescription());
        });
    }

    @Test
    public void setUnavailableReplacesNumericAccessibilityDescription() {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            PendingProgressRingView ring = new PendingProgressRingView(
                    instrumentation.getTargetContext(), null);
            ring.setProgress(35);
            ring.setUnavailable();
            assertEquals("Task progress unavailable", ring.getContentDescription());
            ring.setUnavailable();
            assertEquals("Task progress unavailable", ring.getContentDescription());
        });
    }

    @Test
    public void restoreReinstatesOriginalBarColorsAndFlags() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<CreateTaskActivity> scenario =
                     ActivityScenario.launch(CreateTaskActivity.newIntent(context, null))) {
            scenario.onActivity(activity -> {
                Window window = activity.getWindow();
                View decor = window.getDecorView();
                window.setStatusBarColor(Color.BLUE);
                window.setNavigationBarColor(Color.RED);
                decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
                int savedStatus = window.getStatusBarColor();
                int savedNavigation = window.getNavigationBarColor();
                int savedFlags = decor.getSystemUiVisibility();

                PendingUiChrome chrome = new PendingUiChrome(activity);
                decor.setSystemUiVisibility(0);
                chrome.restore();

                assertEquals(savedStatus, window.getStatusBarColor());
                assertEquals(savedNavigation, window.getNavigationBarColor());
                assertEquals(savedFlags, decor.getSystemUiVisibility());
            });
        }
    }
}
