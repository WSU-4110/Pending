package com.pending.notifications;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.RingtoneManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.pending.MainActivity;
import com.pending.R;
import com.pending.settings.NotificationPreferences;
import com.pending.ui.PendingDetailsActivity;

public final class ReminderNotificationHelper {

    private static final int BRAND_ACCENT_COLOR = Color.parseColor("#2B806B");

    private ReminderNotificationHelper() {}

    public static void showReminderPopup(Context context, long reminderId, long taskId, String taskTitle, String waitingOn) {
        NotificationPreferences prefs = NotificationPreferences.forSignedInUser(context);
        if (prefs != null && !prefs.isNotificationsEnabled()) {
            return;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        boolean soundEnabled = prefs == null || prefs.isSoundEnabled();
        boolean vibrationEnabled = prefs == null || prefs.isVibrationEnabled();
        boolean largeIcon = prefs != null && prefs.getIconStyle() == NotificationPreferences.IconStyle.LARGE;

        String channelId = getOrCreateChannel(context, soundEnabled, vibrationEnabled);

        Intent targetIntent;
        if (taskId > 0) {
            targetIntent = new Intent(context, PendingDetailsActivity.class);
            targetIntent.putExtra("task_id", taskId);
        } else {
            targetIntent = new Intent(context, MainActivity.class);
        }
        targetIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        int requestCode = (int) (reminderId != 0 ? reminderId : taskId);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context,
                requestCode,
                targetIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String title = (taskTitle != null && !taskTitle.trim().isEmpty())
                ? taskTitle.trim()
                : "Pending Task Reminder";

        String compactBody = (waitingOn != null && !waitingOn.trim().isEmpty())
                ? "Waiting on " + waitingOn.trim() + " • Tap to follow up"
                : "Scheduled follow-up is due now";

        String expandedBody = (waitingOn != null && !waitingOn.trim().isEmpty())
                ? "You scheduled a reminder to follow up with " + waitingOn.trim() + " on \"" + title + "\"."
                : "Your scheduled reminder for \"" + title + "\" is due now.";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.pending_ui_ic_bell)
                .setColor(BRAND_ACCENT_COLOR)
                .setSubText("Task Reminder")
                .setContentTitle(title)
                .setContentText(compactBody)
                .setStyle(new NotificationCompat.BigTextStyle()
                        .setBigContentTitle(title)
                        .bigText(expandedBody)
                        .setSummaryText("Pending"))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .addAction(R.drawable.pending_ui_ic_check, "View Task", contentIntent);

        if (largeIcon) {
            builder.setLargeIcon(BitmapFactory.decodeResource(context.getResources(), R.mipmap.ic_launcher));
        }

        if (!soundEnabled) {
            builder.setSilent(true);
        } else {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        }

        if (vibrationEnabled) {
            builder.setVibrate(new long[]{0, 220, 120, 220});
        } else {
            builder.setVibrate(new long[]{0L});
        }

        NotificationManagerCompat.from(context).notify(requestCode, builder.build());
    }

    private static String getOrCreateChannel(Context context, boolean sound, boolean vibrate) {
        String channelId = "pending_reminders_v2_" + (sound ? "s1_" : "s0_") + (vibrate ? "v1" : "v0");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null && manager.getNotificationChannel(channelId) == null) {
                NotificationChannel channel = new NotificationChannel(
                        channelId,
                        "Task Reminders",
                        NotificationManager.IMPORTANCE_HIGH
                );
                channel.setDescription("Alerts when a pending task reminder is due");
                channel.enableLights(true);
                channel.setLightColor(BRAND_ACCENT_COLOR);

                if (sound) {
                    channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), null);
                } else {
                    channel.setSound(null, null);
                }

                channel.enableVibration(vibrate);
                if (vibrate) {
                    channel.setVibrationPattern(new long[]{0, 220, 120, 220});
                }

                manager.createNotificationChannel(channel);
            }
        }
        return channelId;
    }
}