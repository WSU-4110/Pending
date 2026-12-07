package com.pending.ui;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.view.Window;

import org.junit.Test;
import org.junit.runner.RunWith;

import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AssignmentFiveProgressAndChromeTest {
    @Test
    public void setProgressReportsNormalAndClampedValues() {
        PendingProgressRingView ring = new PendingProgressRingView(
                RuntimeEnvironment.getApplication(), null);
        ring.setProgress(47);
        assertEquals("47 percent completed", ring.getContentDescription());
        ring.setProgress(Integer.MIN_VALUE);
        assertEquals("0 percent completed", ring.getContentDescription());
        ring.setProgress(Integer.MAX_VALUE);
        assertEquals("100 percent completed", ring.getContentDescription());
    }

    @Test
    public void setUnavailableReplacesNumericAccessibilityDescription() {
        PendingProgressRingView ring = new PendingProgressRingView(
                RuntimeEnvironment.getApplication(), null);
        ring.setProgress(35);
        ring.setUnavailable();
        assertEquals("Task progress unavailable", ring.getContentDescription());
        ring.setUnavailable();
        assertEquals("Task progress unavailable", ring.getContentDescription());
    }

    @Test
    public void restoreReinstatesOriginalBarColorsAndFlags() {
        try (ActivityController<Activity> controller =
                     Robolectric.buildActivity(Activity.class).setup()) {
            Window window = controller.get().getWindow();
            View decor = window.getDecorView();
            window.setStatusBarColor(Color.BLUE);
            window.setNavigationBarColor(Color.RED);
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            int savedStatus = window.getStatusBarColor();
            int savedNavigation = window.getNavigationBarColor();
            int savedFlags = decor.getSystemUiVisibility();

            PendingUiChrome chrome = new PendingUiChrome(controller.get());
            window.setStatusBarColor(Color.GREEN);
            window.setNavigationBarColor(Color.YELLOW);
            decor.setSystemUiVisibility(0);
            chrome.restore();

            assertEquals(savedStatus, window.getStatusBarColor());
            assertEquals(savedNavigation, window.getNavigationBarColor());
            assertEquals(savedFlags, decor.getSystemUiVisibility());
        }
    }
}
