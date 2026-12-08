package com.bemyeyes.app.activities;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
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
import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.accessibility.BeMyEyesNotificationListener;
import com.bemyeyes.app.ai.ActionProposal;
import com.bemyeyes.app.ai.AiActionParser;
import com.bemyeyes.app.ai.AiProviderConfig;
import com.bemyeyes.app.ai.AiProviderManager;
import com.bemyeyes.app.ai.AiResponse;
import com.bemyeyes.app.ui.WaveformView;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.AppLauncherManager;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.SpeechManager;
import com.bemyeyes.app.voice.TtsManager;
import com.bemyeyes.app.voice.VoiceState;
import com.bemyeyes.app.voice.WakeWordDetector;
import com.bemyeyes.app.voice.WakeWordService;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

/**
 * Advanced Bilingual Smart Voice Assistant Activity for BeMyEyes.
 *
 * Stage 1: Supports English, Urdu script, and Roman Urdu voice commands,
 * contact resolution, ambiguity disambiguation, multiple numbers per contact,
 * direct phone digits, and external app launching.
 *
 * Stage 1 Safety: Resolves entities and provides spoken clarification; NEVER calls.
 */
public class VoiceAssistantActivity extends AppCompatActivity {

    private static final String TAG = "VoiceAssistantActivity";
    private static volatile boolean isForeground = false;

    public static boolean isActivityForeground() {
        return isForeground;
    }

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
    private ContactResolver contactResolver;
    private AppLauncherManager appLauncherManager;
    private AiProviderManager aiProviderManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private VoiceState currentState = VoiceState.IDLE;
    private AnimatorSet pulseAnimatorSet;
    private Runnable pendingOnContactsPermissionGranted;
    private int consecutiveAutonomousTurns = 0;
    private static final int MAX_AUTONOMOUS_TURNS = 3;

    private final ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    startVoiceCapture();
                } else {
                    handlePermissionDenied();
                }
            });

    private final ActivityResultLauncher<String> requestContactsPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    contactResolver.loadDeviceContacts(this);
                    ttsManager.speak("Contacts permission granted. Contacts are now searchable. (کانٹیکٹس کی اجازت مل گئی ہے)");
                    if (pendingOnContactsPermissionGranted != null) {
                        Runnable action = pendingOnContactsPermissionGranted;
                        pendingOnContactsPermissionGranted = null;
                        action.run();
                    }
                } else {
                    ttsManager.speak("Contacts permission was not granted. You can still speak phone numbers directly. (کانٹیکٹس کی اجازت نہیں ملی، آپ نمبر بول سکتے ہیں)");
                    pendingOnContactsPermissionGranted = null;
                }
            });

    private AccessibilityManager accessibilityManager;
    private AccessibleButtonHandler buttonHandler;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_voice_assistant);

        NavigationStackManager.getInstance().recordNavigation("VoiceAssistantActivity");
        accessibilityManager = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);

        initializeComponents();
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);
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
            ttsManager.speak("Ji, main sun raha hoon. (I am listening)", true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
        }
        if (intent != null && intent.hasExtra("EXTRA_TEST_QUERY")) {
            String testQuery = intent.getStringExtra("EXTRA_TEST_QUERY");
            mainHandler.postDelayed(() -> handleSpeechResult(testQuery), 400);
        }
    }

    private void initializeComponents() {
        speechManager = new SpeechManager(this);
        ttsManager = new TtsManager(this);
        contactResolver = new ContactResolver();
        commandProcessor = new CommandProcessor(contactResolver);
        appLauncherManager = new AppLauncherManager(this);
        aiProviderManager = AiProviderManager.getInstance(this);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            contactResolver.loadDeviceContacts(this);
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            if (WakeWordService.isWakeWordPreferenceEnabled(this)) {
                WakeWordService.start(this);
            }
        }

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
                WakeWordService.setMicrophoneArbitrated(false);
                if (speechManager != null) {
                    speechManager.cancel();
                }
                updateUiState(VoiceState.PROCESSING);
                handleSpeechResult(recognizedText);
            }

            @Override
            public void onError(int errorCode, String errorMessage) {
                WakeWordService.setMicrophoneArbitrated(false);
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
                if (currentState == VoiceState.SPEAKING && (ttsManager == null || !ttsManager.isBusy())) {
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

        buttonHandler.attachButton(btnBack, "Back", "Wapas main menu par jayein", () -> {
            stopCurrentVoiceOperations();
            finish();
        });

        buttonHandler.attachButton(btnSettings, "Settings", "Settings screen kholiye", () -> {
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
        consecutiveAutonomousTurns = 0;
        if (currentState == VoiceState.IDLE || currentState == VoiceState.ERROR) {
            checkAndRequestAudioPermission();
        } else if (currentState == VoiceState.LISTENING) {
            speechManager.stopListening();
            updateUiState(VoiceState.PROCESSING);
        } else if (currentState == VoiceState.PROCESSING || currentState == VoiceState.THINKING) {
            stopCurrentVoiceOperations();
            if (tvStatusSubtitle != null) {
                tvStatusSubtitle.setText(R.string.subtitle_voice_assistant);
            }
        } else if (currentState == VoiceState.SPEAKING) {
            stopCurrentVoiceOperations();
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

    public void checkAndRequestContactsPermission(Runnable onGranted) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            if (contactResolver.getContactCount() == 0) {
                contactResolver.loadDeviceContacts(this);
            }
            if (onGranted != null) onGranted.run();
        } else {
            this.pendingOnContactsPermissionGranted = onGranted;
            new AlertDialog.Builder(this)
                    .setTitle("Contacts Access Required")
                    .setMessage("Nura requires contacts permission to search and resolve your saved contacts by name. (کانٹیکٹس تلاش کرنے کے لیے اجازت درکار ہے)")
                    .setPositiveButton("Grant", (dialog, which) -> requestContactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS))
                    .setNegativeButton("Cancel", (dialog, which) -> {
                        pendingOnContactsPermissionGranted = null;
                        ttsManager.speak("Contacts permission was not granted. You can still speak phone numbers directly.");
                    })
                    .show();
        }
    }

    private void handlePermissionDenied() {
        updateUiState(VoiceState.ERROR);
        tvStatusTitle.setText(R.string.status_error);
        tvStatusSubtitle.setText(R.string.permission_denied_tts);
        ttsManager.speak(getString(R.string.permission_denied_tts));
    }

    private void startVoiceCapture() {
        WakeWordService.setMicrophoneArbitrated(true);
        ttsManager.stop();
        speechManager.startListening();
    }

    private void handleSpeechResult(String rawSpeech) {
        Log.i(TAG, "handleSpeechResult: received rawSpeech: '" + rawSpeech + "'");
        if (rawSpeech == null || rawSpeech.trim().isEmpty()) {
            updateUiState(VoiceState.IDLE);
            return;
        }

        // Check if user spoke wake-phrase with trailing command (e.g. "BeMyEyes, WhatsApp kholo")
        WakeWordDetector.WakeWordResult wakeResult = WakeWordDetector.analyzeUtterance(rawSpeech);
        if (wakeResult.isWakePhrase()) {
            if (wakeResult.hasCommand()) {
                rawSpeech = wakeResult.getTrailingCommand();
                Log.i(TAG, "Extracted command after wake phrase: '" + rawSpeech + "'");
            } else {
                updateUiState(VoiceState.SPEAKING);
                tvStatusTitle.setText("Nura");
                tvStatusSubtitle.setText("Ji, boliye.");
                ttsManager.speak("Ji, boliye.", true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }
        }

        CommandResult result = commandProcessor.processCommand(rawSpeech);
        Log.i(TAG, "CommandResult: action=" + result.getAction() + ", status=" + result.isSuccess() + ", entity=" + result.getEntityName() + ", entityType=" + result.getEntityType() + ", feedback=" + result.getFeedbackMessage());

        cardTranscript.setVisibility(View.VISIBLE);
        tvTranscript.setText(String.format("You said: \"%s\"", rawSpeech));

        // --- Stage 3C: If query is not a predefined command, route to On-Device Conversational AI ---
        if (result.getAction() == CommandAction.UNKNOWN) {
            handleConversationalAiQuery(rawSpeech);
            return;
        }

        executeValidatedCommandResult(result, rawSpeech);
    }

    private void handleConversationalAiQuery(String rawSpeech) {
        Log.i(TAG, "handleConversationalAiQuery: routing query to Dual AI Provider (Gemini/Groq): '" + rawSpeech + "'");
        updateUiState(VoiceState.THINKING);

        aiProviderManager.generateResponse(
                rawSpeech,
                commandProcessor.getConversationContext(),
                new AiProviderManager.ResponseCallback() {
                    @Override
                    public void onSuccess(AiResponse response) {
                        Log.i(TAG, "AI response from " + response.getProviderName() + ": '" + response.getSpokenText() + "'");
                        if (isFinishing() || isDestroyed()) return;

                        if (response.hasAction()) {
                            CommandResult validatedResult = commandProcessor.processAiProposedAction(response.getActionProposal(), rawSpeech);
                            executeValidatedCommandResult(validatedResult, rawSpeech);
                        } else {
                            String spoken = response.getSpokenText();
                            if (commandProcessor != null && commandProcessor.getConversationContext() != null && !spoken.isEmpty()) {
                                commandProcessor.getConversationContext().recordTurn(rawSpeech, spoken, CommandAction.UNKNOWN);
                            }

                            updateUiState(VoiceState.SPEAKING);
                            if (tvStatusTitle != null) {
                                tvStatusTitle.setText(response.getProviderBadge());
                            }
                            if (tvStatusSubtitle != null) {
                                tvStatusSubtitle.setText(spoken);
                            }
                            if (ttsManager != null) {
                                ttsManager.speak(spoken, true, VoiceAssistantActivity.this::onConversationalTurnCompleted);
                            }
                        }
                    }

                    @Override
                    public void onError(String errorMessage) {
                        Log.w(TAG, "AI generation error: " + errorMessage);
                        if (isFinishing() || isDestroyed()) return;

                        updateUiState(VoiceState.ERROR);
                        if (tvStatusTitle != null) {
                            tvStatusTitle.setText("AI Error");
                        }
                        if (tvStatusSubtitle != null) {
                            tvStatusSubtitle.setText(errorMessage);
                        }
                        if (ttsManager != null) {
                            ttsManager.speak("AI assistant error: " + errorMessage, true, VoiceAssistantActivity.this::onConversationalTurnCompleted);
                        }
                    }
                }
        );
    }

    private void onConversationalTurnCompleted() {
        mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;

            // Turn-taking loop guardrail: only reopen mic up to MAX_AUTONOMOUS_TURNS
            if (consecutiveAutonomousTurns < MAX_AUTONOMOUS_TURNS) {
                consecutiveAutonomousTurns++;
                updateUiState(VoiceState.IDLE);
                // Pause 400ms after speaking before listening again for user follow-up
                mainHandler.postDelayed(this::startVoiceCapture, 400);
            } else {
                consecutiveAutonomousTurns = 0;
                updateUiState(VoiceState.IDLE);
                WakeWordService.setMicrophoneArbitrated(false);
                tvStatusSubtitle.setText("I am here whenever you need me. Tap microphone to speak.");
            }
        });
    }

    private void executeValidatedCommandResult(CommandResult result, String rawSpeech) {
        tvStatusTitle.setText(result.isSuccess() ? "Command Recognized" : "Clarification Needed");
        tvStatusSubtitle.setText(result.getFeedbackMessage());

        // --- 0. Conversational Controls (Stop, Repeat, Greeting, Clarification) ---
        if (result.getAction() == CommandAction.STOP_SPEECH) {
            ttsManager.stop();
            consecutiveAutonomousTurns = 0;
            updateUiState(VoiceState.IDLE);
            tvStatusTitle.setText("Stopped");
            tvStatusSubtitle.setText("Playback stopped.");
            return;
        }

        if (result.getAction() == CommandAction.REPEAT_SPEECH) {
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        if (result.getAction() == CommandAction.GREETING) {
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        if (result.getAction() == CommandAction.CLARIFY_FOLLOWUP) {
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
            return;
        }

        // --- 1. In-App Navigation ---
        if (result.isNavigation() && result.getTargetActivity() != null) {
            consecutiveAutonomousTurns = 0;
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
            consecutiveAutonomousTurns = 0;
            handleExternalAppLaunch(result);
            return;
        }

        // --- 3. YouTube Search ---
        if (result.getAction() == CommandAction.SEARCH_YOUTUBE) {
            consecutiveAutonomousTurns = 0;
            final String query = result.getEntityName();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.searchYouTube(query));
            });
            return;
        }

        // --- 4. Google Maps Directions ---
        if (result.getAction() == CommandAction.NAVIGATE_MAPS) {
            consecutiveAutonomousTurns = 0;
            final String dest = result.getEntityName();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.openMapsDestination(dest));
            });
            return;
        }

        // --- 5. WhatsApp Messaging (Multi-stage confirmation gate) ---
        if (result.getAction() == CommandAction.WHATSAPP_MESSAGE) {
            consecutiveAutonomousTurns = 0;
            final String contact = result.getEntityName();
            final String targetPhone = result.getTargetPackage();

            if ("dictate_prompt".equals(result.getEntityType())) {
                updateUiState(VoiceState.COMMAND_LISTENING);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }

            if ("ambiguous_contacts".equals(result.getEntityType()) || "multiple_numbers".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_SELECTION);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }

            updateUiState(VoiceState.WAITING_FOR_CONFIRMATION);
            final String draftText = commandProcessor.getConversationContext().getPendingDraftMessage();
            commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                appLauncherManager.openWhatsAppChat(targetPhone);
                mainHandler.postDelayed(() -> {
                    if (BeMyEyesAccessibilityService.isServiceBound() && draftText != null && !draftText.isEmpty()) {
                        boolean inserted = BeMyEyesAccessibilityService.getInstance().insertTextIntoWhatsAppComposer(draftText);
                        if (inserted) {
                            mainHandler.postDelayed(() -> {
                                BeMyEyesAccessibilityService.getInstance().clickWhatsAppSendButton();
                            }, 600);
                        }
                    }
                }, 1200);
            });
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
            return;
        }

        // --- 5B. WhatsApp Open Chat ---
        if (result.getAction() == CommandAction.WHATSAPP_OPEN_CHAT) {
            consecutiveAutonomousTurns = 0;
            if ("ambiguous_contacts".equals(result.getEntityType()) || "multiple_numbers".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_SELECTION);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }
            final String number = result.getTargetPackage();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> appLauncherManager.openWhatsAppChat(number));
            });
            return;
        }

        // --- 5C. WhatsApp Read Messages ---
        if (result.getAction() == CommandAction.WHATSAPP_READ_MESSAGES) {
            consecutiveAutonomousTurns = 0;
            handleWhatsAppReadMessages(result);
            return;
        }

        // --- 5D. WhatsApp Voice / Video Call ---
        if (result.getAction() == CommandAction.WHATSAPP_CALL) {
            consecutiveAutonomousTurns = 0;
            if ("ambiguous_contacts".equals(result.getEntityType()) || "multiple_numbers".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_SELECTION);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }
            updateUiState(VoiceState.WAITING_FOR_CONFIRMATION);
            final boolean isVideo = "video".equals(result.getEntityType());
            final String phone = result.getTargetPackage();
            commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                appLauncherManager.openWhatsAppChat(phone);
                mainHandler.postDelayed(() -> {
                    if (BeMyEyesAccessibilityService.isServiceBound()) {
                        BeMyEyesAccessibilityService.getInstance().triggerWhatsAppCall(isVideo);
                    }
                }, 1200);
            });
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
            return;
        }

        // --- 5E. WhatsApp Voice Note ---
        if (result.getAction() == CommandAction.WHATSAPP_VOICE_NOTE) {
            consecutiveAutonomousTurns = 0;
            if ("ambiguous_contacts".equals(result.getEntityType()) || "multiple_numbers".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_SELECTION);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
                return;
            }
            final String phone = result.getTargetPackage();
            WakeWordService.setMicrophoneArbitrated(true);
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(() -> {
                    appLauncherManager.openWhatsAppChat(phone);
                    mainHandler.postDelayed(() -> {
                        if (BeMyEyesAccessibilityService.isServiceBound()) {
                            BeMyEyesAccessibilityService.getInstance().triggerWhatsAppVoiceNote();
                        }
                    }, 1200);
                });
            });
            return;
        }

        // --- 5E. SMS Messaging ---
        if (result.getAction() == CommandAction.SEND_SMS) {
            consecutiveAutonomousTurns = 0;
            updateUiState(VoiceState.WAITING_FOR_CONFIRMATION);
            final String contact = result.getEntityName();
            commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                appLauncherManager.composeSms(null, null);
            });
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                mainHandler.post(this::startVoiceCapture);
            });
            return;
        }

        // --- 6. Contact Resolution & Phone Queries ---
        if (result.getAction() == CommandAction.PHONE_CALL) {
            consecutiveAutonomousTurns = 0;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED
                    && !"direct_number".equals(result.getEntityType())) {
                checkAndRequestContactsPermission(() -> handleSpeechResult(rawSpeech));
                return;
            }

            if ("multiple_numbers".equals(result.getEntityType()) || "ambiguous_contacts".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_SELECTION);
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
            } else if ("contact_resolved".equals(result.getEntityType()) || "contact_selected".equals(result.getEntityType())
                    || "number_selected".equals(result.getEntityType()) || "direct_number".equals(result.getEntityType())) {
                updateUiState(VoiceState.WAITING_FOR_CONFIRMATION);
                final String targetPhone = result.getTargetPackage();
                commandProcessor.getConversationContext().setAwaitingConfirmation(() -> {
                    appLauncherManager.makeConfirmedCall(targetPhone);
                });
                ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                    mainHandler.post(this::startVoiceCapture);
                });
            } else {
                ttsManager.speak(result.getFeedbackMessage());
            }
            return;
        }

        // --- 7. Device Torch Control ---
        if (result.getAction() == CommandAction.DEVICE_TORCH) {
            consecutiveAutonomousTurns = 0;
            boolean turnOn = "on".equalsIgnoreCase(result.getEntityType());
            AppLauncherManager.TorchStatus torchStatus = appLauncherManager.setTorch(turnOn);
            String feedback;
            if (torchStatus == AppLauncherManager.TorchStatus.SUCCESS) {
                feedback = turnOn ? "Flashlight on kar di hai." : "Flashlight off kar di hai.";
            } else if (torchStatus == AppLauncherManager.TorchStatus.NEEDS_PERMISSION) {
                feedback = "Flashlight ke liye camera permission darkaar hai.";
            } else {
                feedback = "Flashlight control nahi ho saki. Dobara koshish karein.";
            }
            tvStatusSubtitle.setText(feedback);
            ttsManager.speak(feedback);
            return;
        }

        // --- 7B. Device Battery Status ---
        if (result.getAction() == CommandAction.DEVICE_BATTERY) {
            consecutiveAutonomousTurns = 0;
            String batteryStatus = appLauncherManager.getBatteryStatus();
            tvStatusSubtitle.setText(batteryStatus);
            ttsManager.speak(batteryStatus);
            return;
        }

        // --- 7C. Device Time & Date ---
        if (result.getAction() == CommandAction.DEVICE_TIME) {
            consecutiveAutonomousTurns = 0;
            String dt = appLauncherManager.getCurrentDateTimeString();
            tvStatusSubtitle.setText(dt);
            ttsManager.speak(dt);
            return;
        }

        // --- 7D. Device Volume Control ---
        if (result.getAction() == CommandAction.DEVICE_VOLUME) {
            consecutiveAutonomousTurns = 0;
            if ("mute".equals(result.getEntityType())) {
                appLauncherManager.adjustVolume(android.media.AudioManager.ADJUST_MUTE);
            } else if ("up".equals(result.getEntityType())) {
                appLauncherManager.adjustVolume(android.media.AudioManager.ADJUST_RAISE);
            } else {
                appLauncherManager.adjustVolume(android.media.AudioManager.ADJUST_LOWER);
            }
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        // --- 7E. Settings Shortcuts ---
        if (result.getAction() == CommandAction.OPEN_SETTINGS_SHORTCUT) {
            consecutiveAutonomousTurns = 0;
            if ("wifi".equals(result.getEntityType())) {
                appLauncherManager.launchWifiSettings();
            } else if ("bluetooth".equals(result.getEntityType())) {
                appLauncherManager.launchBluetoothSettings();
            } else {
                appLauncherManager.launchSystemSettings();
            }
            ttsManager.speak(result.getFeedbackMessage());
            return;
        }

        // --- 8. Confirmation & Cancellation Actions ---
        if (result.getAction() == CommandAction.CONFIRM_ACTION) {
            consecutiveAutonomousTurns = 0;
            updateUiState(VoiceState.EXECUTING);
            Runnable action = (result.getDirectAction() != null)
                    ? result.getDirectAction()
                    : commandProcessor.getConversationContext().consumeConfirmationAction();
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                if (action != null) {
                    mainHandler.post(action);
                }
            });
            return;
        }

        if (result.getAction() == CommandAction.CANCEL_ACTION) {
            consecutiveAutonomousTurns = 0;
            commandProcessor.getConversationContext().clear();
            updateUiState(VoiceState.CANCELLED);
            ttsManager.speak(result.getFeedbackMessage(), true, () -> {
                updateUiState(VoiceState.IDLE);
            });
            return;
        }

        // Default speech feedback for help, what can you do, or cancellation
        ttsManager.speak(result.getFeedbackMessage());
    }

    private void handleWhatsAppReadMessages(CommandResult result) {
        String subType = (result != null) ? result.getEntityType() : null;
        String senderFilter = (result != null) ? result.getEntityName() : null;

        // 1. "Mera last message parho"
        if ("my_last_message".equals(subType)) {
            if (BeMyEyesAccessibilityService.isServiceBound()) {
                BeMyEyesAccessibilityService.WhatsAppMessage msg =
                        BeMyEyesAccessibilityService.getInstance().getLastOutgoingWhatsAppMessage();
                if (msg != null) {
                    String spoken = "Aap ka last message tha: " + msg.getText();
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            String fallback = "Koi outgoing WhatsApp message nahi mila. Make sure WhatsApp chat is open.";
            tvStatusSubtitle.setText(fallback);
            ttsManager.speak(fallback);
            return;
        }

        // 2. "Us se pehle wala message parho"
        if ("previous_message".equals(subType)) {
            if (BeMyEyesAccessibilityService.isServiceBound()) {
                BeMyEyesAccessibilityService.WhatsAppMessage msg =
                        BeMyEyesAccessibilityService.getInstance().getPreviousWhatsAppMessage();
                if (msg != null) {
                    String spoken = "Pehle wala message " + msg.getSender() + " ka tha: " + msg.getText();
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            if (BeMyEyesNotificationListener.isServiceConnected()) {
                BeMyEyesNotificationListener.CachedNotification notif =
                        BeMyEyesNotificationListener.getInstance().getPreviousWhatsAppNotification(1);
                if (notif != null) {
                    String spoken = "Pehle wala notification " + notif.getSender() + " ka tha: " + notif.getMessageText();
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            String fallback = "Pehle wala message available nahi hai.";
            tvStatusSubtitle.setText(fallback);
            ttsManager.speak(fallback);
            return;
        }

        // 3. "Last message kis ka hai?"
        if ("who_sent".equals(subType)) {
            if (BeMyEyesAccessibilityService.isServiceBound()) {
                BeMyEyesAccessibilityService.WhatsAppMessage msg =
                        BeMyEyesAccessibilityService.getInstance().getLastIncomingWhatsAppMessage();
                if (msg != null) {
                    String spoken = "Last message " + msg.getSender() + " ka hai: " + msg.getText();
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            if (BeMyEyesNotificationListener.isServiceConnected()) {
                String sender = BeMyEyesNotificationListener.getInstance().getLatestWhatsAppSender();
                if (sender != null) {
                    String spoken = "Last WhatsApp message " + sender + " ka aaya hai.";
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            String fallback = "Koi latest message ka pata nahi chal saka.";
            tvStatusSubtitle.setText(fallback);
            ttsManager.speak(fallback);
            return;
        }

        // 4. "Unread messages sunao"
        if ("unread_summary".equals(subType)) {
            if (BeMyEyesNotificationListener.isServiceConnected()) {
                List<BeMyEyesNotificationListener.CachedNotification> notifs =
                        BeMyEyesNotificationListener.getInstance().getRecentWhatsAppNotifications();
                if (notifs != null && !notifs.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    sb.append("Aap ke ").append(notifs.size()).append(" unread WhatsApp messages hain:\n");
                    for (int i = 0; i < Math.min(notifs.size(), 3); i++) {
                        BeMyEyesNotificationListener.CachedNotification n = notifs.get(i);
                        sb.append(n.getSender()).append(": ").append(n.getMessageText()).append(".\n");
                    }
                    String spoken = sb.toString();
                    tvStatusSubtitle.setText(spoken);
                    ttsManager.speak(spoken);
                    return;
                }
            }
            String fallback = "Koi unread WhatsApp messages nahi hain.";
            tvStatusSubtitle.setText(fallback);
            ttsManager.speak(fallback);
            return;
        }

        // 5. Default: Try reading visible WhatsApp message nodes first
        if (BeMyEyesAccessibilityService.isServiceBound()) {
            List<BeMyEyesAccessibilityService.WhatsAppMessage> messages =
                    BeMyEyesAccessibilityService.getInstance().readActiveWhatsAppMessages(3);
            if (messages != null && !messages.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                sb.append("WhatsApp messages:\n");
                for (BeMyEyesAccessibilityService.WhatsAppMessage msg : messages) {
                    sb.append(msg.getSender()).append(": ").append(msg.getText()).append(".\n");
                }
                String spoken = sb.toString();
                tvStatusSubtitle.setText(spoken);
                ttsManager.speak(spoken);
                return;
            }
        }

        // Fallback to recent notification previews
        if (BeMyEyesNotificationListener.isServiceConnected()) {
            BeMyEyesNotificationListener.CachedNotification notif =
                    BeMyEyesNotificationListener.getInstance().getLatestWhatsAppNotification(senderFilter);
            if (notif != null) {
                String spoken = "Recent WhatsApp notification from " + notif.getSender() + ": " + notif.getMessageText();
                tvStatusSubtitle.setText(spoken);
                ttsManager.speak(spoken);
                return;
            }
        }

        String fallback = "No accessible WhatsApp messages or notifications found. Make sure WhatsApp is open or notifications are received.";
        tvStatusSubtitle.setText(fallback);
        ttsManager.speak(fallback);
    }

    private void handleExternalAppLaunch(CommandResult result) {
        String appName = result.getEntityName();
        if ("camera".equalsIgnoreCase(appName)) {
            boolean ok = appLauncherManager.launchCamera();
            String msg = ok ? "Camera open kar diya hai." : "Camera open nahi ho saka.";
            tvStatusSubtitle.setText(msg);
            ttsManager.speak(msg);
            return;
        }
        if ("gallery".equalsIgnoreCase(appName)) {
            boolean ok = appLauncherManager.launchGallery();
            String msg = ok ? "Gallery open kar di hai." : "Gallery open nahi ho saki.";
            tvStatusSubtitle.setText(msg);
            ttsManager.speak(msg);
            return;
        }

        String pkg = (result.getTargetPackage() != null && !result.getTargetPackage().isEmpty())
                ? result.getTargetPackage()
                : appLauncherManager.resolvePackageForAlias(appName);

        if (pkg != null && appLauncherManager.isAppInstalled(pkg)) {
            boolean ok = appLauncherManager.launchApp(pkg);
            String msg = ok ? appName + " open kar diya hai." : appName + " open nahi ho saka. Dobara koshish karein.";
            tvStatusSubtitle.setText(msg);
            ttsManager.speak(msg);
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

            case WAKE_WORD_LISTENING:
                tvStatusTitle.setText("Wake Word Active");
                tvStatusSubtitle.setText("Say \"Nura\" to activate");
                btnMic.setContentDescription("Background wake word active. Say Nura.");
                btnMic.setImageResource(R.drawable.ic_mic);
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                break;

            case COMMAND_LISTENING:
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

            case THINKING:
                tvStatusTitle.setText(R.string.status_thinking);
                tvStatusSubtitle.setText(R.string.subtitle_thinking);
                btnMic.setContentDescription(getString(R.string.desc_btn_mic_thinking));
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                announceAccessibility(getString(R.string.status_thinking));
                break;

            case SPEAKING:
                tvStatusTitle.setText(R.string.status_speaking);
                btnMic.setContentDescription(getString(R.string.desc_btn_mic_speaking));
                if (pulseAnimatorSet != null && !pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.start();
                }
                break;

            case WAITING_FOR_SELECTION:
                tvStatusTitle.setText(R.string.status_waiting_selection);
                btnMic.setContentDescription("Awaiting your contact or number selection. Say Option 1, Option 2, or the name.");
                if (pulseAnimatorSet != null && !pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.start();
                }
                announceAccessibility(getString(R.string.status_waiting_selection));
                break;

            case WAITING_FOR_CONFIRMATION:
                tvStatusTitle.setText(R.string.status_waiting_confirmation);
                btnMic.setContentDescription("Awaiting confirmation. Say Yes to proceed, or No to cancel.");
                if (pulseAnimatorSet != null && !pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.start();
                }
                announceAccessibility(getString(R.string.status_waiting_confirmation));
                break;

            case EXECUTING:
                tvStatusTitle.setText(R.string.status_executing);
                btnMic.setContentDescription("Executing confirmed action.");
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                announceAccessibility(getString(R.string.status_executing));
                break;

            case CANCELLED:
                tvStatusTitle.setText(R.string.status_cancelled);
                tvStatusSubtitle.setText("Action cancelled.");
                btnMic.setContentDescription("Action cancelled.");
                if (pulseAnimatorSet != null && pulseAnimatorSet.isRunning()) {
                    pulseAnimatorSet.cancel();
                    resetMicPulseScale();
                }
                announceAccessibility(getString(R.string.status_cancelled));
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
        WakeWordService.setMicrophoneArbitrated(false);
        if (speechManager != null) {
            speechManager.cancel();
        }
        if (ttsManager != null) {
            ttsManager.stop();
        }
        if (aiProviderManager != null) {
            aiProviderManager.cancelActiveRequest();
        }
        updateUiState(VoiceState.IDLE);
    }

    @Override
    public void onBackPressed() {
        stopCurrentVoiceOperations();
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
    }

    @Override
    protected void onPause() {
        isForeground = false;
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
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
        if (aiProviderManager != null) {
            aiProviderManager.cancelActiveRequest();
        }
    }
}
