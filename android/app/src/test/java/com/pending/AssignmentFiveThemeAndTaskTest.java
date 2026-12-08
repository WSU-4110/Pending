package com.pending;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

import com.google.gson.Gson;
import com.pending.model.PendingItem;
import com.pending.model.TaskCategory;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = PendingApplication.class)
public class AssignmentFiveThemeAndTaskTest {
    private PendingApplication app;
    private SharedPreferences appearance;
    private boolean savedChoice;
    private boolean savedDark;
    private int savedMode;

    @Before
    public void rememberAppearance() {
        app = (PendingApplication) RuntimeEnvironment.getApplication();
        appearance = app.getSharedPreferences("appearance", Context.MODE_PRIVATE);
        savedChoice = appearance.contains("dark_theme");
        savedDark = appearance.getBoolean("dark_theme", false);
        savedMode = AppCompatDelegate.getDefaultNightMode();
    }

    @After
    public void restoreAppearance() {
        SharedPreferences.Editor editor = appearance.edit();
        if (savedChoice) {
            editor.putBoolean("dark_theme", savedDark);
        } else {
            editor.remove("dark_theme");
        }
        editor.apply();
        AppCompatDelegate.setDefaultNightMode(savedMode);
    }

    @Test
    public void setDarkThemePersistsAndAppliesBothChoices() {
        app.setDarkTheme(true);
        assertEquals(Boolean.TRUE, appearance.getAll().get("dark_theme"));
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode());

        app.setDarkTheme(false);
        assertEquals(Boolean.FALSE, appearance.getAll().get("dark_theme"));
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void onCreateRestoresSavedThemeAndHonorsSystemWithoutChoice() {
        appearance.edit().remove("dark_theme").apply();
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        app.onCreate();
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                AppCompatDelegate.getDefaultNightMode());
        assertFalse(appearance.contains("dark_theme"));

        appearance.edit().putBoolean("dark_theme", true).apply();
        app.onCreate();
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, AppCompatDelegate.getDefaultNightMode());

        appearance.edit().putBoolean("dark_theme", false).apply();
        app.onCreate();
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.getDefaultNightMode());
    }

    @Test
    public void newIntentHandlesCreateEditDefaultPriorityAndMissingId() {
        Intent create = CreateTaskActivity.newIntent(app, null);
        assertEquals(new ComponentName(app, CreateTaskActivity.class), create.getComponent());
        assertNull(create.getExtras());

        PendingItem task = new PendingItem(19L, "Review draft", "Design team", "2026-12-01",
                "2026-12-07", 0, "Check final layout", 2);
        task.setId(42L);
        task.setCategory(TaskCategory.Work);
        Intent edit = CreateTaskActivity.newIntent(app, task);
        assertEquals(create.getComponent(), edit.getComponent());
        assertEquals(42L, edit.getLongExtra("TASK_ID", -1));
        assertEquals("Review draft", edit.getStringExtra("TASK_TITLE"));
        assertEquals("Check final layout", edit.getStringExtra("TASK_NOTES"));
        assertEquals("2026-12-07", edit.getStringExtra("TASK_DATE"));
        assertEquals(2, edit.getIntExtra("TASK_PRIORITY", -1));
        PendingItem snapshot = new Gson().fromJson(edit.getStringExtra("TASK_SNAPSHOT"),
                PendingItem.class);
        assertEquals("Design team", snapshot.getWaitingOn());
        assertEquals(TaskCategory.Work, snapshot.getCategory());

        task.setPriority(null);
        assertEquals(1, CreateTaskActivity.newIntent(app, task).getIntExtra("TASK_PRIORITY", -1));
        assertThrows(NullPointerException.class,
                () -> CreateTaskActivity.newIntent(app, new PendingItem()));
    }
}
