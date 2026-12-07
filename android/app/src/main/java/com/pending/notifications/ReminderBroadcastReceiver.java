package com.pending.notifications;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ReminderBroadcastReceiver extends BroadcastReceiver {

    public static final String EXTRA_REMINDER_ID = "REMINDER_ID";
    public static final String EXTRA_TASK_ID = "TASK_ID";
    public static final String EXTRA_TASK_TITLE = "TASK_TITLE";
    public static final String EXTRA_WAITING_ON = "WAITING_ON";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            ReminderScheduler.rescheduleFromCache(context);
            return;
        }

        long reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, 0L);
        long taskId = intent.getLongExtra(EXTRA_TASK_ID, 0L);
        String taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE);
        String waitingOn = intent.getStringExtra(EXTRA_WAITING_ON);

        ReminderNotificationHelper.showReminderPopup(context, reminderId, taskId, taskTitle, waitingOn);
    }
}