package com.bemyeyes.app.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.emergency.EmergencyManager;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.android.material.button.MaterialButton;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * High-Priority Emergency SOS Activity for blind and visually impaired users.
 * Provides a large 100dp high-contrast tactile button with a 2-second press-and-hold
 * gesture, vibration countdown ticks, immediate direct cellular dispatch,
 * and spoken verification of saved contact.
 */
public class EmergencyActivity extends AppCompatActivity {

    private static final String TAG = "EmergencyActivity";
    private static final long REQUIRED_HOLD_MS = 2000L;
    private static final long DOUBLE_TAP_WINDOW_MS = 2500L;

    private EmergencyManager emergencyManager;
    private TtsManager ttsManager;
    private Vibrator vibrator;
    private AccessibilityManager accessibilityManager;
    private AccessibleButtonHandler buttonHandler;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView tvContactName;
    private TextView tvContactPhone;
    private MaterialButton btnTriggerSosNow;
    private MaterialButton btnSetContact;
    private MaterialButton btnOpenSystemSettings;

    private boolean isHolding = false;
    private long holdStartTime = 0L;
    private Runnable tickRunnable;
    private Runnable completeHoldRunnable;
    private final AtomicBoolean callDispatched = new AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_emergency);

        NavigationStackManager.getInstance().recordNavigation("EmergencyActivity");

        emergencyManager = EmergencyManager.getInstance(this);
        ttsManager = new TtsManager(this);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        accessibilityManager = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);

        initializeViews();
        updateContactUi();

        // Speak status and clear instructions for blind user
        speakContactVerification();
    }

    private void speakContactVerification() {
        if (emergencyManager.hasEmergencyContact()) {
            String name = emergencyManager.getEmergencyContactName();
            String phone = emergencyManager.getEmergencyContactPhone();
            String msg = "Emergency SOS screen khul gayi hai. Aapka saved contact " + (name != null ? name : "") + " " + phone + " hai. Direct emergency call karne ke liye screen par mojood laal button ko do second tak daba kar rakhein.";
            ttsManager.speak(msg);
        } else {
            String msg = "Emergency SOS screen khul gayi hai. Koyi emergency contact set nahi hai. Helpline 1122 par call karne ke liye laal button ko do second tak daba kar rakhein.";
            ttsManager.speak(msg);
        }
    }

    private void initializeViews() {
        ImageButton btnBack = findViewById(R.id.btnEmergencyBack);
        tvContactName = findViewById(R.id.tvEmergencyContactName);
        tvContactPhone = findViewById(R.id.tvEmergencyContactPhone);
        btnTriggerSosNow = findViewById(R.id.btnTriggerSosNow);
        btnSetContact = findViewById(R.id.btnSetEmergencyContact);
        btnOpenSystemSettings = findViewById(R.id.btnOpenSystemSosSettings);

        setupTactileSosButton();

        buttonHandler.attachButton(btnBack, "Back", "Wapas main menu par jayein", this::finish);

        buttonHandler.attachButton(btnSetContact, "Configure Emergency Contact", "Naya number darj karein", this::showConfigureContactDialog);

        buttonHandler.attachButton(btnOpenSystemSettings, "Android Safety Settings", "System emergency settings kholein", () -> {
            emergencyManager.launchSystemEmergencySettings(EmergencyActivity.this);
        });
    }

    private void setupTactileSosButton() {
        btnTriggerSosNow.setText("HOLD FOR 2 SECONDS TO CALL");
        btnTriggerSosNow.setContentDescription("Emergency SOS Button. Press and hold firmly for two seconds to trigger direct cellular call.");

        btnTriggerSosNow.setOnTouchListener((v, event) -> {
            boolean isTouchExploration = accessibilityManager != null
                    && accessibilityManager.isEnabled()
                    && accessibilityManager.isTouchExplorationEnabled();
            if (isTouchExploration) {
                return false;
            }

            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startHoldGesture();
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    cancelHoldGesture();
                    return true;

                default:
                    return false;
            }
        });

        btnTriggerSosNow.setOnClickListener(v -> {
            boolean isTouchExploration = accessibilityManager != null
                    && accessibilityManager.isEnabled()
                    && accessibilityManager.isTouchExplorationEnabled();
            if (isTouchExploration) {
                triggerEmergencyWithSafety();
            } else {
                ttsManager.speak("Emergency call karne ke liye laal button ko do second tak daba kar rakhein.");
                Toast.makeText(this, "Press and hold for 2 seconds to call", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void startHoldGesture() {
        if (isHolding) return;
        isHolding = true;
        callDispatched.set(false);
        holdStartTime = System.currentTimeMillis();

        vibrateShort(80);
        btnTriggerSosNow.setText("HOLDING... 2 SECONDS");

        tickRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isHolding) return;
                long elapsed = System.currentTimeMillis() - holdStartTime;
                long remainingSec = Math.max(1, (REQUIRED_HOLD_MS - elapsed + 999) / 1000);
                btnTriggerSosNow.setText("HOLDING... " + remainingSec + "s");
                vibrateShort(50);
                handler.postDelayed(this, 500);
            }
        };
        handler.postDelayed(tickRunnable, 500);

        completeHoldRunnable = () -> {
            if (isHolding) {
                isHolding = false;
                handler.removeCallbacks(tickRunnable);
                btnTriggerSosNow.setText("DIALING EMERGENCY NOW...");
                vibrateStrong();
                triggerEmergencyWithSafety();
            }
        };
        handler.postDelayed(completeHoldRunnable, REQUIRED_HOLD_MS);
    }

    private void cancelHoldGesture() {
        if (!isHolding) return;
        long elapsed = System.currentTimeMillis() - holdStartTime;
        isHolding = false;
        handler.removeCallbacks(tickRunnable);
        handler.removeCallbacks(completeHoldRunnable);

        btnTriggerSosNow.setText("HOLD FOR 2 SECONDS TO CALL");

        if (elapsed < REQUIRED_HOLD_MS) {
            ttsManager.speak("Emergency call cancelled. Call karne ke liye button ko do second tak dabaye rakhein.");
            Toast.makeText(this, "Press and hold for 2 seconds to call", Toast.LENGTH_SHORT).show();
        }
    }

    private void triggerEmergencyWithSafety() {
        if (!callDispatched.compareAndSet(false, true)) {
            return;
        }

        String phone = emergencyManager.getEmergencyContactPhone();
        String name = emergencyManager.getEmergencyContactName();
        if (phone == null || phone.trim().isEmpty()) {
            phone = "1122";
            name = "Emergency Helpline 1122";
        }

        final String finalName = name;
        ttsManager.speak("Emergency call shuru ho rahi hai. " + finalName + " ko milaya ja raha hai.", true, () -> {
            emergencyManager.triggerDirectCellularCall(EmergencyActivity.this);
        });

        handler.postDelayed(() -> {
            emergencyManager.triggerDirectCellularCall(EmergencyActivity.this);
        }, 1200);
    }

    private void vibrateShort(long ms) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Exception e) {
            Log.w(TAG, "vibrateShort failed", e);
        }
    }

    private void vibrateStrong() {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 200, 100, 300}, -1));
            } else {
                vibrator.vibrate(500);
            }
        } catch (Exception e) {
            Log.w(TAG, "vibrateStrong failed", e);
        }
    }

    private void updateContactUi() {
        if (emergencyManager.hasEmergencyContact()) {
            tvContactName.setText(emergencyManager.getEmergencyContactName());
            tvContactPhone.setText(emergencyManager.getEmergencyContactPhone());
        } else {
            tvContactName.setText("No Emergency Contact Configured");
            tvContactPhone.setText("Tap Configure Contact or say: 'Set emergency contact'");
        }
    }

    private void showConfigureContactDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Set Emergency Contact");

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_emergency_contact, null, false);
        EditText etName = dialogView.findViewById(R.id.etEmergencyName);
        EditText etPhone = dialogView.findViewById(R.id.etEmergencyPhone);

        if (emergencyManager.hasEmergencyContact()) {
            etName.setText(emergencyManager.getEmergencyContactName());
            etPhone.setText(emergencyManager.getEmergencyContactPhone());
        }

        builder.setView(dialogView);
        builder.setPositiveButton("Save", (dialog, which) -> {
            String name = etName.getText().toString().trim();
            String phone = etPhone.getText().toString().trim();
            if (!phone.isEmpty()) {
                if (name.isEmpty()) name = "Emergency Contact";
                emergencyManager.setEmergencyContact(name, phone);
                updateContactUi();
                String msg = "Emergency contact " + name + " saved.";
                ttsManager.speak(msg);
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Phone number cannot be empty", Toast.LENGTH_SHORT).show();
            }
        });
        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private android.content.BroadcastReceiver testEmergencyReceiver;

    @Override
    protected void onResume() {
        super.onResume();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(true);
        if (buttonHandler != null) {
            buttonHandler.reset();
        }

        testEmergencyReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context context, android.content.Intent intent) {
                if (intent != null && intent.hasExtra("action")) {
                    String action = intent.getStringExtra("action");
                    Log.i(TAG, "[TEST_EMERGENCY] action: " + action);
                    if ("START_HOLD".equals(action)) {
                        startHoldGesture();
                    } else if ("CANCEL_HOLD".equals(action)) {
                        cancelHoldGesture();
                    }
                }
            }
        };
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(testEmergencyReceiver, new android.content.IntentFilter("com.bemyeyes.app.TEST_EMERGENCY"), android.content.Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(testEmergencyReceiver, new android.content.IntentFilter("com.bemyeyes.app.TEST_EMERGENCY"));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        if (testEmergencyReceiver != null) {
            try { unregisterReceiver(testEmergencyReceiver); } catch (Exception ignored) {}
            testEmergencyReceiver = null;
        }
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        cancelHoldGesture();
        if (ttsManager != null) {
            ttsManager.stop();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelHoldGesture();
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
    }
}
