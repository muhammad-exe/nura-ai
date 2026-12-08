package com.bemyeyes.app.activities;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.ui.WaveformView;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.AppLauncherManager;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.SpeechManager;
import com.bemyeyes.app.voice.TtsManager;
import com.bemyeyes.app.voice.VoiceState;
import com.google.android.material.card.MaterialCardView;

/**
 * Advanced Bilingual Smart Voice Assistant Activity for BeMyEyes.
 *
 * Supports English, Urdu script, and Roman Urdu voice commands,
 * external app launching, YouTube search, Maps navigation, WhatsApp message
 * preparation with safety confirmations, torch control, and wake-word wakeups.
 */
public class VoiceAssistantActivity extends AppCompatActivity {

    private ImageButton btnBack;
    private ImageButton btnSettings;
    private ImageButton btnMic;
    private View viewMicOuterGlow;
    private View viewMicMiddleRing;
    private WaveformView waveformView;
    private TextView tvStatusTitle;
    private TextView tvStatusSubtitle;
    private MaterialCardView cardTranscript;
    private TextView tvTranscript;

    private SpeechManager speechManager;
    private TtsManager ttsManager;
    private CommandProcessor commandProcessor;
    private AppLauncherManager appLauncherManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private VoiceState currentState = VoiceState.IDLE;
    private AnimatorSet pulseAnimatorSet;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    startVoiceCapture();
                } else {
                    handlePermissionDenied();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_voice_assistant);

        NavigationStackManager.getInstance().recordNavigation("VoiceAssistantActivity");

        initializeComponents();
        setupViews();
        setupPulseAnimation();
        updateUiState(VoiceState.IDLE);

        handleIntentExtras(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntentExtras(intent);
    }

    private void handleIntentExtras(Intent intent) {
        if (intent != null && intent.getBooleanExtra("EXTRA_WAKE_WORD_TRIGGERED", false)) {
            // Wake word "BeMyEyes" detected! Greet bilingual acknowledgment and start listening
            ttsManager.speak("Ji, main sun raha hoon. (I am listening)", true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
        }
    }

    private void initializeComponents() {
        speechManager = new SpeechManager(this);
        ttsManager = new TtsManager(this);
        commandProcessor = new CommandProcessor();
        appLauncherManager = new AppLauncherManager(this);

        speechManager.setCallback(new SpeechManager.SpeechRecognitionCallback() {
            @Override
            public void onListeningStarted() {
                updateUiState(VoiceState.LISTENING);
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                if (currentState == VoiceState.LISTENING) {
                    waveformView.setRmsLevel(rmsdB);
                }
            }

            @Override
            public void onSpeechEndOfInput() {
                updateUiState(VoiceState.PROCESSING);
            }

            @Override
            public void onResults(String recognizedText) {
                handleSpeechResult(recognizedText);
            }

            @Override
            public void onError(int errorCode, String errorMessage) {
                handleSpeechError(errorMessage);
            }
        });

        ttsManager.setCallback(new TtsManager.TtsCallback() {
            @Override
            public void onTtsInitialized(boolean success) {
                if (!success) {
                    Toast.makeText(VoiceAssistantActivity.this,
                            "TextToSpeech initialization failed", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onSpeechStarted(String utteranceId, String text) {
                updateUiState(VoiceState.SPEAKING);
            }

            @Override
            public void onSpeechCompleted(String utteranceId) {
                if (currentState == VoiceState.SPEAKING) {
                    updateUiState(VoiceState.IDLE);
                }
            }

            @Override
            public void onSpeechError(String utteranceId, String errorMessage) {
                updateUiState(VoiceState.IDLE);
            }
        });
    }

    private void setupViews() {
        btnBack = findViewById(R.id.btnBack);
        btnSettings = findViewById(R.id.btnSettings);
        btnMic = findViewById(R.id.btnMic);
        viewMicOuterGlow = findViewById(R.id.viewMicOuterGlow);
        viewMicMiddleRing = findViewById(R.id.viewMicMiddleRing);
        waveformView = findViewById(R.id.waveformView);
        tvStatusTitle = findViewById(R.id.tvStatusTitle);
        tvStatusSubtitle = findViewById(R.id.tvStatusSubtitle);
        cardTranscript = findViewById(R.id.cardTranscript);
        tvTranscript = findViewById(R.id.tvTranscript);

        btnBack.setOnClickListener(v -> finish());

        btnSettings.setOnClickListener(v -> {
            stopCurrentVoiceOperations();
            startActivity(new Intent(VoiceAssistantActivity.this, SettingsActivity.class));
        });

        btnMic.setOnClickListener(v -> handleMicButtonClick());
    }

    private void setupPulseAnimation() {
        ObjectAnimator scaleXGlow = ObjectAnimator.ofFloat(viewMicOuterGlow, View.SCALE_X, 1.0f, 1.15f, 1.0f);
        ObjectAnimator scaleYGlow = ObjectAnimator.ofFloat(viewMicOuterGlow, View.SCALE_Y, 1.0f, 1.15f, 1.0f);
        ObjectAnimator scaleXRing = ObjectAnimator.ofFloat(viewMicMiddleRing, View.SCALE_X, 1.0f, 1.08f, 1.0f);
        ObjectAnimator scaleYRing = ObjectAnimator.ofFloat(viewMicMiddleRing, View.SCALE_Y, 1.0f, 1.08f, 1.0f);

        scaleXGlow.setRepeatCount(ObjectAnimator.INFINITE);
        scaleYGlow.setRepeatCount(ObjectAnimator.INFINITE);
        scaleXRing.setRepeatCount(ObjectAnimator.INFINITE);
        scaleYRing.setRepeatCount(ObjectAnimator.INFINITE);

        pulseAnimatorSet = new AnimatorSet();
        pulseAnimatorSet.playTogether(scaleXGlow, scaleYGlow, scaleXRing, scaleYRing);
        pulseAnimatorSet.setDuration(1500);
        pulseAnimatorSet.setInterpolator(new AccelerateDecelerateInterpolator());
    }

    private void handleMicButtonClick() {
        if (currentState == VoiceState.IDLE || currentState == VoiceState.ERROR) {
            checkAndRequestAudioPermission();
        } else if (currentState == VoiceState.LISTENING) {
            speechManager.stopListening();
            updateUiState(VoiceState.PROCESSING);
        } else if (currentState == VoiceState.SPEAKING) {
            ttsManager.stop();
            updateUiState(VoiceState.IDLE);
        }
    }

    private void checkAndRequestAudioPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) {
            startVoiceCapture();
        } else if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            showPermissionRationaleDialog();
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void showPermissionRationaleDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.title_voice_assistant)
                .setMessage(R.string.permission_mic_rationale)
                .setPositiveButton(R.string.permission_grant, (dialog, which) ->
                        requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO))
                .setNegativeButton(R.string.permission_cancel, (dialog, which) ->
                        handlePermissionDenied())
                .show();
    }

    private void handlePermissionDenied() {
        updateUiState(VoiceState.ERROR);
        tvStatusTitle.setText(R.string.status_error);
        tvStatusSubtitle.setText(R.string.permission_denied_tts);
        ttsManager.speak(getString(R.string.permission_denied_tts));
    }

    private void startVoiceCapture() {
        ttsManager.stop();
        speechManager.startListening();
    }

    private void handleSpeechResult(String rawSpeech) {
        CommandResult result = commandProcessor.processCommand(rawSpeech);

        cardTranscript.setVisibility(View.VISIBLE);
        if (result.getAction() == CommandAction.EMPTY) {
            tvTranscript.setText(R.string.subtitle_listening);
        } else {
            tvTranscript.setText(String.format("You said: \"%s\"", rawSpeech));
        }

        tvStatusTitle.setText(result.isSuccess() ? "Command Recognized" : "Clarification Needed");
        tvStatusSubtitle.setText(result.getFeedbackMessage());

        // --- 1. In-App Navigation ---
        if (result.isNavigation() && result.getTargetActivity() != null) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> {
                    Intent navIntent = new Intent(VoiceAssistantActivity.this, result.getTargetActivity());
                    if (result.requiresConfirmation()) {
                        navIntent.putExtra("requires_confirmation", true);
                    }
                    startActivity(navIntent);
                });
            });
            return;
        }

        // --- 2. Universal External App Launch ---
        if (result.getAction() == CommandAction.LAUNCH_EXTERNAL_APP) {
            handleExternalAppLaunch(result);
            return;
        }

        // --- 3. YouTube Search ---
        if (result.getAction() == CommandAction.SEARCH_YOUTUBE) {
            final String query = result.getEntityName();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.searchYouTube(query));
            });
            return;
        }

        // --- 4. Google Maps Directions ---
        if (result.getAction() == CommandAction.NAVIGATE_MAPS) {
            final String dest = result.getEntityName();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.openMapsDestination(dest));
            });
            return;
        }

        // --- 5. WhatsApp Messaging (Confirmation Gate) ---
        if (result.getAction() == CommandAction.WHATSAPP_MESSAGE) {
            final String contact = result.getEntityName();
            commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                appLauncherManager.prepareWhatsAppMessage(contact, null);
            });
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        // --- 6. Phone Dialer (Confirmation Gate) ---
        if (result.getAction() == CommandAction.PHONE_CALL) {
            final String contact = result.getEntityName();
            commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                appLauncherManager.openPhoneDialer(contact);
            });
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        // --- 7. Device Torch Control ---
        if (result.getAction() == CommandAction.DEVICE_TORCH) {
            boolean turnOn = "on".equals(result.getEntityType());
            appLauncherManager.toggleTorch(turnOn);
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        // --- 8. Direct Action (e.g. Confirmation Executed) ---
        if (result.getAction() == CommandAction.CONFIRM_ACTION && result.getDirectAction() != null) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> result.getDirectAction().run());
            });
            return;
        }

        // Default speech feedback for help, what can you do, or cancellation
        ttsManager.speak(result.getFeedbackMessage());
    }

    private void handleExternalAppLaunch(CommandResult result) {
        String appName = result.getEntityName();
        if ("camera".equalsIgnoreCase(appName)) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.launchCamera());
            });
            return;
        }
        if ("gallery".equalsIgnoreCase(appName)) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.launchGallery());
            });
            return;
        }

        String pkg = appLauncherManager.resolvePackageForAlias(appName);
        if (pkg != null && appLauncherManager.isAppInstalled(pkg)) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.launchApp(pkg));
            });
        } else {
            String notInstalledMsg = "The app " + appName + " is not installed on this device. (یہ ایپلیکیشن انسٹال نہیں ہے)";
            tvStatusSubtitle.setText(notInstalledMsg);
            ttsManager.speak(notInstalledMsg);
        }
    }

    private void handleSpeechError(String errorMessage) {
        updateUiState(VoiceState.ERROR);
        tvStatusTitle.setText(R.string.status_error);
        tvStatusSubtitle.setText(errorMessage);
        cardTranscript.setVisibility(View.GONE);
        ttsManager.speak(errorMessage);
    }

    private void updateUiState(VoiceState newState) {
        this.currentState = newState;
        waveformView.setVoiceState(newState);

        switch (newState) {
            case IDLE:
                tvStatusTitle.setText(R.string.status_tap_to_speak);
                tvStatusSubtitle.setText(R.string.subtitle_voice_assistant);
                btnMic.setContentDescription(getString(R.string.desc_btn_mic_idle));
                btnMic.setImageResource(R.drawable.ic_mic);
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                break;

            case LISTENING:
                tvStatusTitle.setText(R.string.status_listening);
                tvStatusSubtitle.setText(R.string.subtitle_listening);
                btnMic.setContentDescription(getString(R.string.desc_btn_mic_listening));
                btnMic.setImageResource(R.drawable.ic_mic);
                cardTranscript.setVisibility(View.GONE);
                if (pulseAnimatorSet != null && !pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.start();
                }
                announceAccessibility(getString(R.string.status_listening));
                break;

            case PROCESSING:
                tvStatusTitle.setText(R.string.status_processing);
                tvStatusSubtitle.setText(R.string.subtitle_processing);
                btnMic.setContentDescription(getString(R.string.status_processing));
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                announceAccessibility(getString(R.string.status_processing));
                break;

            case SPEAKING:
                tvStatusTitle.setText(R.string.status_speaking);
                btnMic.setContentDescription(getString(R.string.desc_btn_mic_speaking));
                if (pulseAnimatorSet != null && !pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.start();
                }
                break;

            case ERROR:
                btnMic.setContentDescription(getString(R.string.status_error));
                btnMic.setImageResource(R.drawable.ic_mic_off);
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                break;
        }
    }

    private void resetMicPulseScale() {
        viewMicOuterGlow.setScaleX(1.0f);
        viewMicOuterGlow.setScaleY(1.0f);
        viewMicMiddleRing.setScaleX(1.0f);
        viewMicMiddleRing.setScaleY(1.0f);
    }

    private void announceAccessibility(String text) {
        tvStatusTitle.announceForAccessibility(text);
    }

    private void stopCurrentVoiceOperations() {
        if (speechManager != null) {
            speechManager.cancel();
        }
        if (ttsManager != null) {
            ttsManager.stop();
        }
        updateUiState(VoiceState.IDLE);
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopCurrentVoiceOperations();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pulseAnimatorSet != null) {
            pulseAnimatorSet.cancel();
        }
        if (speechManager != null) {
            speechManager.destroy();
        }
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
    }
}
