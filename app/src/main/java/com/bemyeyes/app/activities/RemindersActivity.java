package com.bemyeyes.app.activities;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.reminders.ReminderItem;
import com.bemyeyes.app.reminders.ReminderManager;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.SpeechManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

/**
 * Production Voice Reminders Activity for visually impaired users.
 * Supports complete speech-driven creation, confirmation, listing, and cancellation.
 */
public class RemindersActivity extends AppCompatActivity {

    private static final String TAG = "RemindersActivity";
    private static final int REQ_AUDIO_PERMISSION = 3001;

    private ReminderManager reminderManager;
    private TtsManager ttsManager;
    private SpeechManager speechManager;

    private LinearLayout layoutRemindersContainer;
    private TextView tvNoReminders;
    private TextView tvPrompt;
    private MaterialButton btnAddVoice;
    private MaterialButton btnDeleteAll;

    private ReminderItem pendingReminderItem = null;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reminders);

        NavigationStackManager.getInstance().recordNavigation("RemindersActivity");

        reminderManager = ReminderManager.getInstance(this);
        ttsManager = new TtsManager(this);
        speechManager = new SpeechManager(this);

        initializeViews();
        setupSpeechRecognizer();
        refreshRemindersList();

        // Request notification permission for Android 13+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3002);
            }
        }

        // Spoken greeting and listing
        String listSpoken = reminderManager.formatActiveRemindersSpoken();
        ttsManager.speak(listSpoken);

        handleTestIntent(getIntent());
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleTestIntent(intent);
    }

    private void handleTestIntent(android.content.Intent intent) {
        if (intent != null && intent.hasExtra("EXTRA_REMINDER_INPUT")) {
            String text = intent.getStringExtra("EXTRA_REMINDER_INPUT");
            Log.i(TAG, "[TEST_REMINDER_INPUT] Processing input: " + text);
            handleSpokenInput(text);
        }
    }

    private void initializeViews() {
        ImageButton btnBack = findViewById(R.id.btnRemindersBack);
        btnBack.setOnClickListener(v -> finish());

        layoutRemindersContainer = findViewById(R.id.layoutRemindersContainer);
        tvNoReminders = findViewById(R.id.tvNoReminders);
        tvPrompt = findViewById(R.id.tvRemindersVoicePrompt);
        btnAddVoice = findViewById(R.id.btnAddReminderVoice);
        btnDeleteAll = findViewById(R.id.btnDeleteAllReminders);

        btnAddVoice.setOnClickListener(v -> startVoiceListening());

        btnDeleteAll.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Delete All Reminders")
                    .setMessage("Are you sure you want to delete all scheduled reminders?")
                    .setPositiveButton("Delete All", (dialog, which) -> {
                        reminderManager.deleteAllReminders();
                        refreshRemindersList();
                        ttsManager.speak("Tamam reminders delete kar diye gaye hain. (All reminders deleted)");
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void setupSpeechRecognizer() {
        speechManager.setCallback(new SpeechManager.SpeechRecognitionCallback() {
            @Override
            public void onListeningStarted() {
                runOnUiThread(() -> {
                    tvPrompt.setText("Listening for reminder command…");
                    btnAddVoice.setText("Listening…");
                });
            }

            @Override
            public void onRmsChanged(float rmsdB) {}

            @Override
            public void onSpeechEndOfInput() {
                runOnUiThread(() -> {
                    tvPrompt.setText("Processing reminder…");
                    btnAddVoice.setText("Processing…");
                });
            }

            @Override
            public void onResults(String recognizedText) {
                runOnUiThread(() -> {
                    btnAddVoice.setText("Speak Reminder");
                    if (recognizedText != null && !recognizedText.trim().isEmpty()) {
                        handleSpokenInput(recognizedText.trim());
                    } else {
                        tvPrompt.setText("Speak: 'Remind me at 6 PM for a walk'");
                    }
                });
            }

            @Override
            public void onError(int errorCode, String errorMessage) {
                runOnUiThread(() -> {
                    btnAddVoice.setText("Speak Reminder");
                    tvPrompt.setText("Speak: 'Remind me at 6 PM for a walk'");
                });
            }
        });
    }

    private void startVoiceListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERMISSION);
            return;
        }
        ttsManager.stop();
        speechManager.startListening();
    }

    private void handleSpokenInput(String text) {
        String lower = text.toLowerCase().trim();
        Log.i(TAG, "Spoken reminder command: " + text);

        // 1. Pending confirmation handling
        if (pendingReminderItem != null) {
            if (lower.equals("haan") || lower.equals("yes") || lower.equals("theek hai")
                    || lower.equals("sahi hai") || lower.equals("save") || lower.equals("confirm")
                    || lower.startsWith("haan") || lower.startsWith("yes")) {
                reminderManager.scheduleReminder(pendingReminderItem);
                String successMsg = "Reminder save kar liya gaya hai: " + pendingReminderItem.getTitle() + " " + pendingReminderItem.getNaturalTimeDescription();
                pendingReminderItem = null;
                refreshRemindersList();
                tvPrompt.setText(successMsg);
                ttsManager.speak(successMsg);
                Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show();
                return;
            } else if (lower.equals("nahi") || lower.equals("no") || lower.equals("cancel") || lower.equals("rehne do")) {
                pendingReminderItem = null;
                String cancelMsg = "Reminder cancel kar diya gaya. (Reminder cancelled)";
                tvPrompt.setText(cancelMsg);
                ttsManager.speak(cancelMsg);
                return;
            }
        }

        // 2. Listing queries
        if (lower.contains("show") || lower.contains("batao") || lower.contains("list")
                || lower.equals("reminders") || lower.contains("mere reminders")) {
            String listSpoken = reminderManager.formatActiveRemindersSpoken();
            tvPrompt.setText(listSpoken);
            ttsManager.speak(listSpoken);
            return;
        }

        // 3. Cancel / delete query
        if (lower.startsWith("cancel") || lower.startsWith("delete") || lower.contains("khatam karo")) {
            if (lower.contains("all") || lower.contains("tamam") || lower.contains("sab")) {
                reminderManager.deleteAllReminders();
                refreshRemindersList();
                String msg = "Tamam reminders delete kar diye gaye hain. (All reminders deleted)";
                tvPrompt.setText(msg);
                ttsManager.speak(msg);
                return;
            }

            // Extract target task title e.g. "cancel my walk reminder"
            String target = lower.replaceAll("(?i)\\b(cancel|delete|my|mera|reminder|yaad)\\b", "").trim();
            if (!target.isEmpty()) {
                boolean removed = reminderManager.cancelReminderByTitle(target);
                if (removed) {
                    refreshRemindersList();
                    String msg = target + " reminder cancel kar diya gaya hai.";
                    tvPrompt.setText(msg);
                    ttsManager.speak(msg);
                    return;
                }
            }
        }

        // 4. Parse as new reminder
        ReminderItem parsed = reminderManager.parseSpokenReminder(text);
        if (parsed != null) {
            pendingReminderItem = parsed;
            String prompt = reminderManager.getConfirmationPrompt(parsed);
            tvPrompt.setText(prompt);
            ttsManager.speak(prompt, true, () -> {
                mainHandler.postDelayed(this::startVoiceListening, 400);
            });
        } else {
            String clarify = "Waqt samajh nahi aaya. Kripya kahein: 'Remind me at 6 PM for walk'.";
            tvPrompt.setText(clarify);
            ttsManager.speak(clarify);
        }
    }

    private void refreshRemindersList() {
        layoutRemindersContainer.removeAllViews();
        List<ReminderItem> active = reminderManager.getActiveReminders();

        if (active.isEmpty()) {
            tvNoReminders.setVisibility(View.VISIBLE);
            layoutRemindersContainer.addView(tvNoReminders);
            return;
        }

        tvNoReminders.setVisibility(View.GONE);

        for (ReminderItem item : active) {
            MaterialCardView card = new MaterialCardView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(0, 0, 0, 16);
            card.setLayoutParams(lp);
            card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.card_background));
            card.setRadius(14f);
            card.setStrokeColor(ContextCompat.getColor(this, R.color.border_color));
            card.setStrokeWidth(1);

            LinearLayout contentLayout = new LinearLayout(this);
            contentLayout.setOrientation(LinearLayout.VERTICAL);
            contentLayout.setPadding(20, 16, 20, 16);

            TextView tvTitle = new TextView(this);
            tvTitle.setText(item.getTitle());
            tvTitle.setTextSize(18f);
            tvTitle.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvTitle.getPaint().setFakeBoldText(true);

            TextView tvTime = new TextView(this);
            tvTime.setText(item.getNaturalTimeDescription() + " (" + item.getTimeFormatted() + ")");
            tvTime.setTextSize(14f);
            tvTime.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));

            contentLayout.addView(tvTitle);
            contentLayout.addView(tvTime);
            card.addView(contentLayout);

            card.setContentDescription("Reminder: " + item.getTitle() + " at " + item.getNaturalTimeDescription());
            layoutRemindersContainer.addView(card);
        }
    }

    private android.content.BroadcastReceiver testReminderReceiver;

    @Override
    protected void onResume() {
        super.onResume();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(true);

        testReminderReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(android.content.Context context, android.content.Intent intent) {
                if (intent != null && intent.hasExtra("text")) {
                    String text = intent.getStringExtra("text");
                    Log.i(TAG, "[TEST_BROADCAST_REMINDER] Received input: " + text);
                    handleSpokenInput(text);
                }
            }
        };
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(testReminderReceiver, new android.content.IntentFilter("com.bemyeyes.app.TEST_REMINDER_INPUT"), android.content.Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(testReminderReceiver, new android.content.IntentFilter("com.bemyeyes.app.TEST_REMINDER_INPUT"));
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (testReminderReceiver != null) {
            try { unregisterReceiver(testReminderReceiver); } catch (Exception ignored) {}
            testReminderReceiver = null;
        }
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        if (ttsManager != null) {
            ttsManager.stop();
        }
        if (speechManager != null) {
            speechManager.stopListening();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        if (speechManager != null) {
            speechManager.destroy();
        }
    }
}
