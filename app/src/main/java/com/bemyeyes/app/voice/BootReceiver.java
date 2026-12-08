package com.bemyeyes.app.voice;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * BroadcastReceiver restoring background wake-word listening on system boot
 * ONLY IF the user explicitly opted-in via Settings.
 */
public class BootReceiver extends BroadcastReceiver {

    private static final String TAG = "BootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;

        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || "android.intent.action.QUICKBOOT_POWERON".equals(intent.getAction())) {
            Log.i(TAG, "Device boot completed received.");

            // 1. Restore active scheduled reminders
            try {
                com.bemyeyes.app.reminders.ReminderManager.getInstance(context).rescheduleAllReminders();
            } catch (Exception e) {
                Log.e(TAG, "Failed rescheduling reminders on boot", e);
            }

            // 2. Restore background wake-word if enabled
            boolean wakeWordEnabled = WakeWordService.isWakeWordPreferenceEnabled(context);
            if (wakeWordEnabled) {
                Log.i(TAG, "Wake word was enabled in preferences. Restoring WakeWordService.");
                WakeWordService.start(context);
            } else {
                Log.i(TAG, "Wake word is not enabled. Skipping service restoration.");
            }
        }
    }
}
