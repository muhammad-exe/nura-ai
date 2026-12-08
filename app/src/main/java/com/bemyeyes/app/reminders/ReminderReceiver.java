package com.bemyeyes.app.reminders;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.activities.RemindersActivity;
import com.bemyeyes.app.voice.TtsManager;

/**
 * BroadcastReceiver triggered by AlarmManager when a scheduled reminder is due.
 * Posts high-priority notification and speaks spoken alert for visually impaired users.
 */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String TAG = "ReminderReceiver";
    public static final String CHANNEL_ID = "bemyeyes_reminders_channel";
    public static final String EXTRA_REMINDER_ID = "extra_reminder_id";
    public static final String EXTRA_REMINDER_TITLE = "extra_reminder_title";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;

        long reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L);
        String title = intent.getStringExtra(EXTRA_REMINDER_TITLE);
        if (title == null || title.trim().isEmpty()) {
            title = "Scheduled Task";
        }

        Log.i(TAG, "Reminder alarm fired! ID=" + reminderId + ", Title='" + title + "'");

        // 1. Mark reminder completed or advance recurrence
        ReminderManager manager = ReminderManager.getInstance(context);
        manager.markReminderTriggered(reminderId);

        // 2. Deliver Notification
        showNotification(context, (int) reminderId, title);

        // 3. Spoken TTS Alert
        final String announcement = "Yaad-dahani: " + title + " ka waqt ho gaya hai. (Reminder: It's time for " + title + ")";
        Handler handler = new Handler(Looper.getMainLooper());
        handler.post(() -> {
            try {
                TtsManager tts = new TtsManager(context);
                tts.speak(announcement);
            } catch (Exception e) {
                Log.e(TAG, "Failed to speak reminder announcement", e);
            }
        });
    }

    private void showNotification(Context context, int notificationId, String title) {
        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "BeMyEyes Reminders",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Spoken audio and visual alerts for scheduled reminders");
            channel.enableVibration(true);
            notificationManager.createNotificationChannel(channel);
        }

        Intent openIntent = new Intent(context, RemindersActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0)
        );

        Uri alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle("BeMyEyes Reminder")
                .setContentText(title)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setSound(alarmSound)
                .setVibrate(new long[]{0, 500, 200, 500})
                .setContentIntent(pendingIntent);

        notificationManager.notify(notificationId, builder.build());
    }
}
