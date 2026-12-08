package com.bemyeyes.app.activities;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.SpeechManager;
import com.bemyeyes.app.voice.TtsManager;
import com.bemyeyes.app.voice.WakeWordService;
import com.google.android.material.card.MaterialCardView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Main dashboard activity providing full blind-accessible navigation:
 * 1. Spoken Menu Greeting & Option Narration on wake/open.
 * 2. Predictable Explore-then-Open tap behavior:
 *    - TalkBack OFF: 1st tap speaks description, 2nd tap on same item within 2.5s opens it.
 *    - TalkBack ON: Native TalkBack exploration and double-tap activation.
 * 3. Complete Hands-Free Voice Menu Navigation ("Smart Reader kholo", "Agla option", etc.).
 */
public class MainActivity extends AppCompatActivity {

    private static final String TAG = "MainActivity";

    private TtsManager ttsManager;
    private SpeechManager speechManager;
    private AccessibilityManager accessibilityManager;
    private AccessibleButtonHandler buttonHandler;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int currentHighlightedIndex = 0;

    private static class MenuItem {
        final int viewId;
        final String title;
        final String description;
        final Runnable onActivate;

        MenuItem(int viewId, String title, String description, Runnable onActivate) {
            this.viewId = viewId;
            this.title = title;
            this.description = description;
            this.onActivate = onActivate;
        }
    }

    private final List<MenuItem> menuItems = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        NavigationStackManager.getInstance().recordNavigation("MainActivity");

        ttsManager = new TtsManager(this);
        speechManager = new SpeechManager(this);
        accessibilityManager = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);

        setupNavigationCards();
        handleIntentExtras(getIntent());

        // Speak menu announcement. Navigation is touch-controlled.
        mainHandler.postDelayed(this::announceMainMenu, 600);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentExtras(intent);
    }

    private void handleIntentExtras(Intent intent) {
        if (intent != null && intent.hasExtra("EXTRA_TEST_QUERY")) {
            Intent vaIntent = new Intent(this, VoiceAssistantActivity.class);
            vaIntent.putExtra("EXTRA_TEST_QUERY", intent.getStringExtra("EXTRA_TEST_QUERY"));
            startActivity(vaIntent);
        }
    }

    private void announceMainMenu() {
        String greeting = "Nura khul gaya hai. Main menu mein 5 options hain: "
                + "1: Voice Assistant. "
                + "2: Smart Reader. "
                + "3: Object Detection. "
                + "4: Voice Reminders. "
                + "5: Emergency SOS. "
                + "Kisi bhi option par ek baar tap karke sunein, aur kholne ke liye dobara tap karein.";

        ttsManager.speak(greeting);
    }

    private void setupNavigationCards() {
        MaterialCardView cardVoiceBanner = findViewById(R.id.cardVoiceBanner);
        MaterialCardView cardVoiceAssistant = findViewById(R.id.cardVoiceAssistant);
        MaterialCardView cardSmartReader = findViewById(R.id.cardSmartReader);
        MaterialCardView cardObjectDetection = findViewById(R.id.cardObjectDetection);
        MaterialCardView cardEmergencySos = findViewById(R.id.cardEmergencySos);
        MaterialCardView cardReminders = findViewById(R.id.cardReminders);
        MaterialCardView cardSettings = findViewById(R.id.cardSettings);

        LinearLayout btnNavHistory = findViewById(R.id.btnNavHistory);
        LinearLayout btnNavSettings = findViewById(R.id.btnNavSettings);

        menuItems.clear();
        menuItems.add(new MenuItem(
                R.id.cardVoiceAssistant,
                "Voice Assistant",
                "Awaaz se baat karein",
                () -> startActivity(new Intent(MainActivity.this, VoiceAssistantActivity.class))
        ));
        menuItems.add(new MenuItem(
                R.id.cardSmartReader,
                "Smart Reader",
                "Kitabein aur dastawez parhein",
                () -> startActivity(new Intent(MainActivity.this, ReaderActivity.class))
        ));
        menuItems.add(new MenuItem(
                R.id.cardObjectDetection,
                "Object Detection",
                "Aas paas ki cheezein pehchanein",
                () -> startActivity(new Intent(MainActivity.this, ObjectDetectionActivity.class))
        ));
        menuItems.add(new MenuItem(
                R.id.cardReminders,
                "Voice Reminders",
                "Yaad-dahani lagayein aur sunein",
                () -> startActivity(new Intent(MainActivity.this, RemindersActivity.class))
        ));
        menuItems.add(new MenuItem(
                R.id.cardEmergencySos,
                "Emergency SOS",
                "Emergency call milayein",
                () -> startActivity(new Intent(MainActivity.this, EmergencyActivity.class))
        ));

        // Setup Explore-then-Open touch behavior for cards
        setupAccessibleCard(cardVoiceBanner, "Voice Assistant Hero Banner", "Awaaz se madad lene ke liye tap karein",
                () -> startActivity(new Intent(MainActivity.this, VoiceAssistantActivity.class)));

        setupAccessibleCard(cardVoiceAssistant, "Voice Assistant", "Awaaz se baat karein",
                () -> startActivity(new Intent(MainActivity.this, VoiceAssistantActivity.class)));

        setupAccessibleCard(cardSmartReader, "Smart Reader", "Kitabein aur dastawez parhein",
                () -> startActivity(new Intent(MainActivity.this, ReaderActivity.class)));

        setupAccessibleCard(cardObjectDetection, "Object Detection", "Aas paas ki cheezein pehchanein",
                () -> startActivity(new Intent(MainActivity.this, ObjectDetectionActivity.class)));

        setupAccessibleCard(cardReminders, "Voice Reminders", "Yaad-dahani lagayein aur sunein",
                () -> startActivity(new Intent(MainActivity.this, RemindersActivity.class)));

        setupAccessibleCard(cardEmergencySos, "Emergency SOS", "Emergency call milayein",
                () -> startActivity(new Intent(MainActivity.this, EmergencyActivity.class)));

        setupAccessibleCard(cardSettings, "Settings", "App settings aur preferences",
                () -> startActivity(new Intent(MainActivity.this, SettingsActivity.class)));

        if (btnNavHistory != null) {
            setupAccessibleCard(btnNavHistory, "History", "Pichli activities ki history",
                    () -> startActivity(new Intent(MainActivity.this, HistoryActivity.class)));
        }

        if (btnNavSettings != null) {
            setupAccessibleCard(btnNavSettings, "Settings Tab", "Settings kholiye",
                    () -> startActivity(new Intent(MainActivity.this, SettingsActivity.class)));
        }
    }

    private void setupAccessibleCard(View cardView, String title, String description, Runnable onActivate) {
        if (cardView == null) return;
        buttonHandler.attachButton(cardView, title, description, onActivate);
    }

    @Override
    protected void onResume() {
        super.onResume();
        WakeWordService.setForegroundActivityActive(true);
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        WakeWordService.setForegroundActivityActive(false);
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        if (ttsManager != null) {
            ttsManager.stop();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        WakeWordService.setForegroundActivityActive(false);
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        if (speechManager != null) {
            speechManager.destroy();
        }
    }
}
