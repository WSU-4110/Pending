package com.pending.notifications;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.pending.model.PendingItem;
import com.pending.model.Reminder;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ReminderScheduler {

    private static final String PREF_NAME = "pending_scheduled_reminders";
    private static final String KEY_CACHED_LIST = "cached_reminders_json";

    public static class CachedReminder {
        public long reminderId;
        public long taskId;
        public long triggerAtMillis;
        public String taskTitle;
        public String waitingOn;

        public CachedReminder(long reminderId, long taskId, long triggerAtMillis, String taskTitle, String waitingOn) {
            this.reminderId = reminderId;
            this.taskId = taskId;
            this.triggerAtMillis = triggerAtMillis;
            this.taskTitle = taskTitle;
            this.waitingOn = waitingOn;
        }
    }

    private ReminderScheduler() {}


    public static void syncAll(Context context, List<Reminder> serverReminders, List<PendingItem> tasks) {
        Context appContext = context.getApplicationContext();
        Map<Long, PendingItem> taskMap = new HashMap<>();
        if (tasks != null) {
            for (PendingItem item : tasks) {
                if (item != null && item.getId() != null) {
                    taskMap.put(item.getId(), item);
                }
            }
        }

        // Cancel previously scheduled alarms that are no longer on the server
        Set<Long> incomingIds = new HashSet<>();
        if (serverReminders != null) {
            for (Reminder r : serverReminders) {
                if (r.getId() != null) incomingIds.add(r.getId());
            }
        }
        for (CachedReminder old : loadCached(appContext)) {
            if (!incomingIds.contains(old.reminderId)) {
                cancelAlarm(appContext, old.reminderId);
            }
        }

        List<CachedReminder> updatedCache = new ArrayList<>();
        long now = System.currentTimeMillis();

        if (serverReminders != null) {
            for (Reminder r : serverReminders) {
                if (r.getId() == null || r.getTaskId() == null) continue;
                long triggerMillis = parseIsoToMillis(r.getReminderTime());
                if (triggerMillis <= now) {
                    continue; // Already passed
                }

                PendingItem task = taskMap.get(r.getTaskId());
                String title = task != null ? task.getTitle() : "Pending Task Reminder";
                String waitingOn = task != null ? task.getWaitingOn() : "";

                CachedReminder entry = new CachedReminder(r.getId(), r.getTaskId(), triggerMillis, title, waitingOn);
                updatedCache.add(entry);
                scheduleAlarm(appContext, entry);
            }
        }

        saveCached(appContext, updatedCache);
    }

    /**
     * Schedules or updates a single reminder immediately when created/edited in CreateTaskActivity.
     */
    public static void scheduleSingle(Context context, Reminder reminder, String taskTitle, String waitingOn) {
        if (reminder == null || reminder.getId() == null || reminder.getTaskId() == null) return;
        long triggerMillis = parseIsoToMillis(reminder.getReminderTime());
        if (triggerMillis <= System.currentTimeMillis()) return;

        Context appContext = context.getApplicationContext();
        CachedReminder entry = new CachedReminder(
                reminder.getId(),
                reminder.getTaskId(),
                triggerMillis,
                taskTitle != null ? taskTitle : "Pending Task Reminder",
                waitingOn != null ? waitingOn : ""
        );

        List<CachedReminder> current = loadCached(appContext);
        current.removeIf(item -> item.reminderId == entry.reminderId);
        current.add(entry);
        saveCached(appContext, current);

        scheduleAlarm(appContext, entry);
    }

    public static void cancelById(Context context, long reminderId) {
        Context appContext = context.getApplicationContext();
        cancelAlarm(appContext, reminderId);

        List<CachedReminder> current = loadCached(appContext);
        current.removeIf(item -> item.reminderId == reminderId);
        saveCached(appContext, current);
    }

    public static void clearAll(Context context) {
        Context appContext = context.getApplicationContext();
        for (CachedReminder item : loadCached(appContext)) {
            cancelAlarm(appContext, item.reminderId);
        }
        saveCached(appContext, new ArrayList<>());
    }

    public static void rescheduleFromCache(Context context) {
        Context appContext = context.getApplicationContext();
        long now = System.currentTimeMillis();
        List<CachedReminder> valid = new ArrayList<>();
        for (CachedReminder item : loadCached(appContext)) {
            if (item.triggerAtMillis > now) {
                scheduleAlarm(appContext, item);
                valid.add(item);
            }
        }
        saveCached(appContext, valid);
    }

    private static void scheduleAlarm(Context context, CachedReminder entry) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        PendingIntent operationIntent = buildPendingIntent(context, entry);

        Intent showIntent = new Intent(context, com.pending.MainActivity.class);
        showIntent.putExtra("OPEN_TASK_ID", entry.taskId);
        PendingIntent showPendingIntent = PendingIntent.getActivity(
                context,
                (int) entry.reminderId,
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        AlarmManager.AlarmClockInfo clockInfo =
                new AlarmManager.AlarmClockInfo(entry.triggerAtMillis, showPendingIntent);
        alarmManager.setAlarmClock(clockInfo, operationIntent);
    }
    private static void cancelAlarm(Context context, long reminderId) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, ReminderBroadcastReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(
                context,
                (int) reminderId,
                intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        );
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent);
            pendingIntent.cancel();
        }
    }

    private static PendingIntent buildPendingIntent(Context context, CachedReminder entry) {
        Intent intent = new Intent(context, ReminderBroadcastReceiver.class);
        intent.putExtra(ReminderBroadcastReceiver.EXTRA_REMINDER_ID, entry.reminderId);
        intent.putExtra(ReminderBroadcastReceiver.EXTRA_TASK_ID, entry.taskId);
        intent.putExtra(ReminderBroadcastReceiver.EXTRA_TASK_TITLE, entry.taskTitle);
        intent.putExtra(ReminderBroadcastReceiver.EXTRA_WAITING_ON, entry.waitingOn);

        return PendingIntent.getBroadcast(
                context,
                (int) entry.reminderId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private static List<CachedReminder> loadCached(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_CACHED_LIST, null);
        if (json == null || json.isEmpty()) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<CachedReminder>>() {}.getType();
            List<CachedReminder> parsed = new Gson().fromJson(json, type);
            return parsed != null ? parsed : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private static void saveCached(Context context, List<CachedReminder> list) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_CACHED_LIST, new Gson().toJson(list)).apply();
    }

    public static long parseIsoToMillis(String isoString) {
        if (isoString == null || isoString.isEmpty()) return -1L;
        try {
            String normalized = isoString.replaceFirst("\\.\\d+", "");
            if (normalized.endsWith("Z")) {
                normalized = normalized.substring(0, normalized.length() - 1) + "+0000";
            } else {
                normalized = normalized.replaceFirst("([+-]\\d{2}):(\\d{2})$", "$1$2");
            }
            SimpleDateFormat parser = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US);
            Date date = parser.parse(normalized);
            return date != null ? date.getTime() : -1L;
        } catch (Exception e) {
            return -1L;
        }
    }
}