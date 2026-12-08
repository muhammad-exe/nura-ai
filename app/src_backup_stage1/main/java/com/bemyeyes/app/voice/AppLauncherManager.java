package com.bemyeyes.app.voice;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.HashMap;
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

    /**
     * Launches external application by package name.
     */
    public boolean launchApp(String packageName) {
        if (packageName == null) return false;
        try {
            Intent intent = packageManager.getLaunchIntentForPackage(packageName);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(packageManager) != null) {
                context.startActivity(intent);
                return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(packageManager) != null) {
                context.startActivity(intent);
                return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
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
            mapIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(mapIntent);
            return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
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
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to open phone dialer", e);
            return false;
        }
    }

    /**
     * Toggles hardware torch / flashlight.
     */
    public boolean toggleTorch(boolean enable) {
        try {
            CameraManager cameraManager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (cameraManager != null) {
                String cameraId = cameraManager.getCameraIdList()[0];
                cameraManager.setTorchMode(cameraId, enable);
                this.isTorchOn = enable;
                return true;
            }
        } catch (Exception e) {
            Log.e(TAG, "Torch control unavailable", e);
        }
        return false;
    }

    public boolean isTorchOn() {
        return isTorchOn;
    }
}
