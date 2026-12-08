package com.bemyeyes.app.voice;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.Settings;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Universal External App Launcher and public Intent integration manager.
 * Safely handles app availability, deep links, dialer, maps, and device flashlight.
 */
public class AppLauncherManager {

    private static final String TAG = "AppLauncherManager";

    // Known package names
    public static final String PKG_WHATSAPP = "com.whatsapp";
    public static final String PKG_YOUTUBE = "com.google.android.youtube";
    public static final String PKG_MAPS = "com.google.android.apps.maps";
    public static final String PKG_INSTAGRAM = "com.instagram.android";
    public static final String PKG_FACEBOOK = "com.facebook.katana";
    public static final String PKG_CHROME = "com.android.chrome";
    public static final String PKG_GMAIL = "com.google.android.gm";
    public static final String PKG_PLAYSTORE = "com.android.vending";

    private static final Map<String, String> APP_PACKAGE_MAP = new HashMap<>();

    static {
        APP_PACKAGE_MAP.put("whatsapp", PKG_WHATSAPP);
        APP_PACKAGE_MAP.put("youtube", PKG_YOUTUBE);
        APP_PACKAGE_MAP.put("maps", PKG_MAPS);
        APP_PACKAGE_MAP.put("google maps", PKG_MAPS);
        APP_PACKAGE_MAP.put("instagram", PKG_INSTAGRAM);
        APP_PACKAGE_MAP.put("facebook", PKG_FACEBOOK);
        APP_PACKAGE_MAP.put("chrome", PKG_CHROME);
        APP_PACKAGE_MAP.put("gmail", PKG_GMAIL);
        APP_PACKAGE_MAP.put("play store", PKG_PLAYSTORE);
    }

    private final Context context;
    private final PackageManager packageManager;
    private boolean isTorchOn = false;

    public AppLauncherManager(Context context) {
        this.context = context.getApplicationContext();
        this.packageManager = context.getPackageManager();
    }

    public boolean isAppInstalled(String packageName) {
        if (packageName == null) return false;
        try {
            packageManager.getPackageInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public String resolvePackageForAlias(String appAlias) {
        if (appAlias == null) return null;
        String clean = appAlias.trim().toLowerCase();
        return APP_PACKAGE_MAP.get(clean);
    }

    public enum TorchStatus {
        SUCCESS,
        FAILED,
        NEEDS_PERMISSION
    }

    /**
     * Safely dispatches an activity launch intent with Android 10+ Background Activity Launch (BAL)
     * exemption support via BeMyEyesAccessibilityService when running from background services.
     */
    public boolean startActivitySafely(Intent intent) {
        if (intent == null) return false;
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            BeMyEyesAccessibilityService a11y = BeMyEyesAccessibilityService.getInstance();
            Log.i(TAG, "startActivitySafely: intent=" + intent + " | a11yBound=" + (a11y != null));
            if (a11y != null) {
                a11y.startActivity(intent);
                return true;
            } else {
                context.startActivity(intent);
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to start activity safely for intent: " + intent, e);
            return false;
        }
    }

    /**
     * Launches external application by package name.
     */
    public boolean launchApp(String packageName) {
        if (packageName == null) return false;
        try {
            Intent intent = packageManager.getLaunchIntentForPackage(packageName);
            if (intent != null) {
                return startActivitySafely(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch package: " + packageName, e);
        }
        return false;
    }

    /**
     * Launches camera application.
     */
    public boolean launchCamera() {
        try {
            Intent intent = new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            if (intent.resolveActivity(packageManager) != null) {
                return startActivitySafely(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch camera", e);
        }
        return false;
    }

    /**
     * Launches gallery application.
     */
    public boolean launchGallery() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setType("image/*");
            if (intent.resolveActivity(packageManager) != null) {
                return startActivitySafely(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch gallery", e);
        }
        return false;
    }

    /**
     * Launches device system settings.
     */
    public boolean launchSystemSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_SETTINGS);
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to launch settings", e);
            return false;
        }
    }

    /**
     * Searches YouTube for video titles.
     */
    public boolean searchYouTube(String query) {
        try {
            String encodedQuery = URLEncoder.encode(query, "UTF-8");
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + encodedQuery));
            if (isAppInstalled(PKG_YOUTUBE)) {
                intent.setPackage(PKG_YOUTUBE);
            }
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to search YouTube", e);
            return false;
        }
    }

    /**
     * Opens Google Maps for directions or destination query.
     */
    public boolean openMapsDestination(String destination) {
        try {
            String encoded = URLEncoder.encode(destination, "UTF-8");
            Uri gmmIntentUri = Uri.parse("google.navigation:q=" + encoded);
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
            if (isAppInstalled(PKG_MAPS)) {
                mapIntent.setPackage(PKG_MAPS);
            } else {
                mapIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + encoded));
            }
            return startActivitySafely(mapIntent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to open Maps", e);
            return false;
        }
    }

    /**
     * Prepares a WhatsApp message without automatic unconfirmed sending.
     */
    public boolean prepareWhatsAppMessage(String contactOrNumber, String messageText) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.setPackage(PKG_WHATSAPP);
            if (messageText != null && !messageText.isEmpty()) {
                intent.putExtra(Intent.EXTRA_TEXT, messageText);
            }
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to prepare WhatsApp message", e);
            return launchApp(PKG_WHATSAPP);
        }
    }

    /**
     * Opens system phone dialer with number prefilled (requires user tap to place call).
     */
    public boolean openPhoneDialer(String phoneNumber) {
        try {
            String uri = (phoneNumber != null && !phoneNumber.isEmpty())
                    ? "tel:" + Uri.encode(phoneNumber)
                    : "tel:";
            Intent intent = new Intent(Intent.ACTION_DIAL, Uri.parse(uri));
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to open phone dialer", e);
            return false;
        }
    }

    /**
     * Toggles hardware torch / flashlight with exact back-facing camera flash resolution.
     */
    public synchronized TorchStatus setTorch(boolean enable) {
        try {
            CameraManager cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cameraManager == null) return TorchStatus.FAILED;

            String targetCameraId = null;
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics chars = cameraManager.getCameraCharacteristics(id);
                Boolean hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = chars.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    targetCameraId = id;
                    break;
                }
            }
            if (targetCameraId == null && cameraManager.getCameraIdList().length > 0) {
                targetCameraId = cameraManager.getCameraIdList()[0];
            }
            if (targetCameraId != null) {
                cameraManager.setTorchMode(targetCameraId, enable);
                this.isTorchOn = enable;
                return TorchStatus.SUCCESS;
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Torch permission missing", e);
            return TorchStatus.NEEDS_PERMISSION;
        } catch (Exception e) {
            Log.e(TAG, "Torch control unavailable", e);
            return TorchStatus.FAILED;
        }
        return TorchStatus.FAILED;
    }

    public boolean toggleTorch(boolean enable) {
        return setTorch(enable) == TorchStatus.SUCCESS;
    }

    public boolean isTorchOn() {
        return isTorchOn;
    }

    /**
     * Opens a specific WhatsApp chat using official WhatsApp deep link.
     */
    public boolean openWhatsAppChat(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            return launchApp(PKG_WHATSAPP);
        }
        try {
            String clean = phoneNumber.replaceAll("[^0-9]", "");
            if (clean.startsWith("0") && clean.length() == 11) {
                clean = "92" + clean.substring(1);
            }
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("https://api.whatsapp.com/send?phone=" + clean));
            intent.setPackage(PKG_WHATSAPP);
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.w(TAG, "Failed to open WhatsApp deep link, opening standard WhatsApp", e);
            return launchApp(PKG_WHATSAPP);
        }
    }

    /**
     * Initiates confirmed call via ACTION_CALL if permission granted, otherwise ACTION_DIAL.
     */
    public boolean makeConfirmedCall(String phoneNumber) {
        if (phoneNumber == null || phoneNumber.trim().isEmpty()) {
            return openPhoneDialer(null);
        }
        try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                Intent intent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(phoneNumber)));
                return startActivitySafely(intent);
            }
        } catch (SecurityException ignored) {}
        return openPhoneDialer(phoneNumber);
    }

    /**
     * Composes SMS with prefilled message draft.
     */
    public boolean composeSms(String phoneNumber, String messageText) {
        try {
            String uri = (phoneNumber != null && !phoneNumber.isEmpty()) ? "smsto:" + Uri.encode(phoneNumber) : "smsto:";
            Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse(uri));
            if (messageText != null && !messageText.isEmpty()) {
                intent.putExtra("sms_body", messageText);
            }
            return startActivitySafely(intent);
        } catch (Exception e) {
            Log.e(TAG, "Failed to compose SMS", e);
            return false;
        }
    }

    /**
     * Adjusts system stream volume (increase, decrease, or mute).
     */
    public boolean adjustVolume(int direction) {
        try {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to adjust volume", e);
        }
        return false;
    }

    /**
     * Returns spoken string describing battery level and charging state.
     */
    public String getBatteryStatus() {
        try {
            IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            Intent batteryStatus = context.registerReceiver(null, ifilter);
            if (batteryStatus != null) {
                int level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                int status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean isCharging = (status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);

                float pct = (level >= 0 && scale > 0) ? (level * 100f / scale) : -1f;
                int percentInt = Math.round(pct);

                if (isCharging) {
                    return "Battery level is " + percentInt + " percent and currently charging. (بیٹری " + percentInt + " فیصد ہے اور چارج ہو رہی ہے)";
                } else {
                    return "Battery level is " + percentInt + " percent. (بیٹری " + percentInt + " فیصد ہے)";
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to get battery status", e);
        }
        return "Battery status is currently unavailable.";
    }

    /**
     * Returns spoken string describing current system date and time.
     */
    public String getCurrentDateTimeString() {
        Date now = new Date();
        SimpleDateFormat timeFormat = new SimpleDateFormat("h:mm a", Locale.US);
        SimpleDateFormat dateFormat = new SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.US);
        String timeStr = timeFormat.format(now);
        String dateStr = dateFormat.format(now);
        return "Waqt hua hai " + timeStr + ". Aaj ki tareekh hai " + dateStr + ".";
    }

    /**
     * Launches Wi-Fi settings.
     */
    public boolean launchWifiSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return launchSystemSettings();
        }
    }

    /**
     * Launches Bluetooth settings.
     */
    public boolean launchBluetoothSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return launchSystemSettings();
        }
    }

    /**
     * Launches Sound settings.
     */
    public boolean launchSoundSettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_SOUND_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return launchSystemSettings();
        }
    }

    /**
     * Launches Display settings.
     */
    public boolean launchDisplaySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return launchSystemSettings();
        }
    }
}
