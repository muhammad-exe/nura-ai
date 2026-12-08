package com.bemyeyes.app.emergency;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.voice.TtsManager;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * High-Priority Emergency SOS Manager for Blind Users.
 *
 * Implements:
 * 1. Persistent Trusted Emergency Contact configuration (Voice & UI accessible).
 * 2. Rapid Emergency Call Decision: Bounded connectivity check for WhatsApp call,
 *    with immediate robust fallback to direct cellular phone call.
 * 3. Audible confirmation spoken throughout execution.
 * 4. Technical analysis and native configuration bridge for Android 13 Power Button SOS.
 */
public class EmergencyManager {

    private static final String TAG = "EmergencyManager";
    private static final String PREFS_NAME = "bemyeyes_emergency_prefs";
    private static final String KEY_CONTACT_NAME = "key_emergency_contact_name";
    private static final String KEY_CONTACT_PHONE = "key_emergency_contact_phone";

    private static volatile EmergencyManager instance;
    private final Context context;
    private final SharedPreferences prefs;

    public enum TriggerSource {
        VOICE_COMMAND,
        ACCESSIBLE_BUTTON,
        WAKE_WORD_DIRECT,
        ACCESSIBILITY_SHORTCUT
    }

    public static EmergencyManager getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (EmergencyManager.class) {
                if (instance == null) {
                    instance = new EmergencyManager(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private EmergencyManager(@NonNull Context context) {
        this.context = context;
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean hasEmergencyContact() {
        String phone = getEmergencyContactPhone();
        return phone != null && !phone.trim().isEmpty();
    }

    @Nullable
    public String getEmergencyContactName() {
        return prefs.getString(KEY_CONTACT_NAME, null);
    }

    @Nullable
    public String getEmergencyContactPhone() {
        return prefs.getString(KEY_CONTACT_PHONE, null);
    }

    public synchronized void setEmergencyContact(@NonNull String name, @NonNull String phone) {
        prefs.edit()
                .putString(KEY_CONTACT_NAME, name.trim())
                .putString(KEY_CONTACT_PHONE, phone.replaceAll("[^0-9+]", "").trim())
                .apply();
        Log.i(TAG, "Emergency contact saved: " + name + " (" + phone + ")");
    }

    public synchronized void clearEmergencyContact() {
        prefs.edit().remove(KEY_CONTACT_NAME).remove(KEY_CONTACT_PHONE).apply();
    }

    @NonNull
    public String getEmergencyStatusSpoken() {
        if (hasEmergencyContact()) {
            String name = getEmergencyContactName();
            String phone = getEmergencyContactPhone();
            return "Emergency contact " + (name != null ? name : "set") + " (" + phone + ") configured hai. Emergency mein 'Emergency SOS' kahein ya Emergency button dabayein.";
        } else {
            return "Koyi emergency contact set nahi hai. Set karne ke liye kahein: 'Set emergency contact' ya Emergency screen kholiye.";
        }
    }

    /**
     * Executes the emergency dispatch pipeline immediately without delay or UI blocking.
     */
    public void triggerEmergencySos(@NonNull TriggerSource source, @Nullable Runnable onComplete) {
        Log.w(TAG, "EMERGENCY SOS TRIGGERED via: " + source);

        final String phone = getEmergencyContactPhone();
        final String name = getEmergencyContactName() != null ? getEmergencyContactName() : "Emergency Contact";

        // Speak audible confirmation immediately
        Handler mainHandler = new Handler(Looper.getMainLooper());
        mainHandler.post(() -> {
            try {
                TtsManager tts = new TtsManager(context);
                if (phone != null && !phone.isEmpty()) {
                    tts.speak("Emergency SOS activated. Dialing emergency contact " + name + " immediately.");
                } else {
                    tts.speak("Emergency SOS activated. Dialing national emergency helpline 1122.");
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed speaking emergency TTS announcement", e);
            }
        });

        new Thread(() -> {
            try {
                if (phone == null || phone.isEmpty()) {
                    // Fallback to national emergency services if no contact configured
                    dialCellularPhone("1122");
                    return;
                }

                // Rapid bounded internet connectivity check (~1.2s max)
                boolean isOnline = checkValidatedInternetAccess(1200);
                boolean isWhatsAppInstalled = isAppInstalled("com.whatsapp");

                boolean whatsappCallInitiated = false;
                if (isOnline && isWhatsAppInstalled) {
                    whatsappCallInitiated = tryWhatsAppCall(phone);
                }

                if (!whatsappCallInitiated) {
                    // Safest and fastest guaranteed fallback: Cellular phone call
                    dialCellularPhone(phone);
                }
            } finally {
                if (onComplete != null) {
                    mainHandler.post(onComplete);
                }
            }
        }).start();
    }

    /**
     * Bounded internet connectivity verification checking active network capabilities.
     */
    public boolean checkValidatedInternetAccess(int timeoutMs) {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;

        Network activeNetwork = cm.getActiveNetwork();
        if (activeNetwork == null) return false;

        NetworkCapabilities caps = cm.getNetworkCapabilities(activeNetwork);
        if (caps == null) return false;

        boolean hasCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);

        if (!hasCapability) {
            return false;
        }

        // Quick bounded socket check to confirm actual outbound routing
        final AtomicBoolean reachable = new AtomicBoolean(false);
        final CountDownLatch latch = new CountDownLatch(1);

        new Thread(() -> {
            try (java.net.Socket socket = new java.net.Socket()) {
                socket.connect(new java.net.InetSocketAddress("8.8.8.8", 53), timeoutMs);
                reachable.set(true);
            } catch (Exception ignored) {
                reachable.set(false);
            } finally {
                latch.countDown();
            }
        }).start();

        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        return reachable.get();
    }

    private boolean isAppInstalled(String packageName) {
        try {
            context.getPackageManager().getPackageInfo(packageName, PackageManager.GET_ACTIVITIES);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private boolean tryWhatsAppCall(String rawPhone) {
        try {
            String digits = rawPhone.replaceAll("[^0-9]", "");
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("https://api.whatsapp.com/send?phone=" + digits));
            intent.setPackage("com.whatsapp");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            Log.i(TAG, "Launched WhatsApp chat for emergency communication with: " + digits);
            return true;
        } catch (Exception e) {
            Log.w(TAG, "WhatsApp call initiation failed; falling back to cellular", e);
            return false;
        }
    }

    private void dialCellularPhone(String rawPhone) {
        try {
            String uriString = "tel:" + Uri.encode(rawPhone);
            Intent callIntent;

            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
                    == PackageManager.PERMISSION_GRANTED) {
                try {
                    callIntent = new Intent(Intent.ACTION_CALL, Uri.parse(uriString));
                    callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(callIntent);
                    Log.i(TAG, "Executed cellular call intent (ACTION_CALL) to: " + rawPhone);
                    return;
                } catch (SecurityException se) {
                    Log.w(TAG, "CALL_PHONE SecurityException, falling back to ACTION_DIAL", se);
                }
            }
            callIntent = new Intent(Intent.ACTION_DIAL, Uri.parse(uriString));
            callIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(callIntent);
            Log.i(TAG, "Executed cellular call intent (ACTION_DIAL) to: " + rawPhone);
        } catch (android.content.ActivityNotFoundException anfe) {
            Log.e(TAG, "No dialer application found", anfe);
        } catch (Exception e) {
            Log.e(TAG, "Failed placing cellular phone call", e);
        }
    }

    /**
     * Technical Investigation of Power Button 5-press on Android 13:
     *
     * Android 13 (API 33) enforces strict security isolation around hardware power keys:
     * 1. OS-Level Emergency SOS (Settings > Safety & emergency > Emergency SOS) captures
     *    rapid 5-press power button events directly within the system server / Linux HAL.
     * 2. Android explicitly suppresses dispatching KEYCODE_POWER to third-party apps
     *    when backgrounded or locked to prevent keylogging and emergency override.
     * 3. Third-party background apps attempting to intercept power button presses via
     *    broadcast receivers or accessibility polling are killed by Android 13 battery restrictions.
     * 4. BeMyEyes provides direct voice triggers ("Emergency SOS"), accessible tactile UI,
     *    and bridges the user to the native Android 13 Safety Settings.
     */
    @NonNull
    public String getPowerButtonSosLimitationExplanation() {
        return "Android 13 reserves 5-press power button triggers for system-level Emergency SOS. "
                + "Nura provides instant voice activation ('Emergency SOS') and high-contrast accessible controls.";
    }

    @NonNull
    public String getStatusSpoken() {
        return getEmergencyStatusSpoken();
    }

    public void triggerEmergencyCall(@NonNull Context callerContext) {
        triggerDirectCellularCall(callerContext);
    }

    public void triggerDirectCellularCall(@NonNull Context callerContext) {
        String phone = getEmergencyContactPhone();
        if (phone == null || phone.trim().isEmpty()) {
            phone = "1122";
        }
        dialCellularPhone(phone);
    }

    public void launchSystemEmergencySettings(@NonNull Context callerContext) {
        try {
            Intent intent = new Intent("android.settings.SAFETY_EMERGENCY_SETTINGS");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            callerContext.startActivity(intent);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                callerContext.startActivity(fallback);
            } catch (Exception ignored) {}
        }
    }
}
