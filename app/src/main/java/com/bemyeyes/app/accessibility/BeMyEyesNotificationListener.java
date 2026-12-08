package com.bemyeyes.app.accessibility;

import android.app.Notification;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * NotificationListenerService capturing authorized notification previews (WhatsApp, SMS, Phone).
 *
 * Provides accessible reading of incoming messages without violating privacy or claiming
 * private database access.
 */
public class BeMyEyesNotificationListener extends NotificationListenerService {

    private static final String TAG = "BeMyEyesNotifListener";
    private static WeakReference<BeMyEyesNotificationListener> sInstance;

    public static class CachedNotification {
        private final String packageName;
        private final String sender;
        private final String messageText;
        private final long timestamp;

        public CachedNotification(String packageName, String sender, String messageText) {
            this.packageName = packageName != null ? packageName : "";
            this.sender = sender != null ? sender : "Unknown";
            this.messageText = messageText != null ? messageText : "";
            this.timestamp = System.currentTimeMillis();
        }

        public String getPackageName() {
            return packageName;
        }

        public String getSender() {
            return sender;
        }

        public String getMessageText() {
            return messageText;
        }

        public long getTimestamp() {
            return timestamp;
        }
    }

    private final List<CachedNotification> recentNotifications = Collections.synchronizedList(new ArrayList<>());
    private static final int MAX_CACHE_SIZE = 20;

    public static synchronized BeMyEyesNotificationListener getInstance() {
        return (sInstance != null) ? sInstance.get() : null;
    }

    public static boolean isServiceConnected() {
        return getInstance() != null;
    }

    public static Intent getNotificationListenerSettingsIntent() {
        return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        sInstance = new WeakReference<>(this);
        Log.i(TAG, "BeMyEyesNotificationListener connected");
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        sInstance = null;
        Log.i(TAG, "BeMyEyesNotificationListener disconnected");
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;

        String pkg = sbn.getPackageName();
        if (pkg == null) return;

        Notification notification = sbn.getNotification();
        if (notification == null) return;

        Bundle extras = notification.extras;
        if (extras == null) return;

        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);

        CharSequence content = !TextUtils.isEmpty(bigText) ? bigText : text;

        if (!TextUtils.isEmpty(title) && !TextUtils.isEmpty(content)) {
            CachedNotification item = new CachedNotification(pkg, title.toString().trim(), content.toString().trim());
            recentNotifications.add(0, item);
            if (recentNotifications.size() > MAX_CACHE_SIZE) {
                recentNotifications.remove(recentNotifications.size() - 1);
            }
            Log.d(TAG, "Captured notification from " + pkg + ": " + title + " -> " + content);
        }
    }

    public CachedNotification getLatestWhatsAppNotification(String senderQuery) {
        synchronized (recentNotifications) {
            for (CachedNotification notif : recentNotifications) {
                if (BeMyEyesAccessibilityService.WHATSAPP_PKG.equals(notif.getPackageName())) {
                    if (senderQuery == null || senderQuery.isEmpty()) {
                        return notif;
                    }
                    if (notif.getSender().toLowerCase().contains(senderQuery.toLowerCase())) {
                        return notif;
                    }
                }
            }
        }
        return null;
    }

    public CachedNotification getPreviousWhatsAppNotification(int offset) {
        synchronized (recentNotifications) {
            int count = 0;
            for (CachedNotification notif : recentNotifications) {
                if (BeMyEyesAccessibilityService.WHATSAPP_PKG.equals(notif.getPackageName())) {
                    if (count == offset) {
                        return notif;
                    }
                    count++;
                }
            }
        }
        return null;
    }

    public String getLatestWhatsAppSender() {
        CachedNotification notif = getLatestWhatsAppNotification(null);
        return (notif != null) ? notif.getSender() : null;
    }

    public List<CachedNotification> getRecentWhatsAppNotifications() {
        List<CachedNotification> result = new ArrayList<>();
        synchronized (recentNotifications) {
            for (CachedNotification notif : recentNotifications) {
                if (BeMyEyesAccessibilityService.WHATSAPP_PKG.equals(notif.getPackageName())) {
                    result.add(notif);
                }
            }
        }
        return result;
    }
}
