package com.bemyeyes.app.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.bemyeyes.app.R;
import com.bemyeyes.app.ai.AiProviderConfig;
import com.bemyeyes.app.ai.AiProviderManager;
import com.bemyeyes.app.ai.ModelDownloadManager;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.ElevenLabsTtsClient;
import com.bemyeyes.app.voice.TtsManager;
import com.bemyeyes.app.voice.WakeWordService;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.File;

/**
 * Accessibility Settings Activity allowing blind and visually impaired users
 * to adjust voice language, background wake-word listening, on-device AI model downloads,
 * and accessibility preferences.
 */
public class SettingsActivity extends AppCompatActivity {

    private MaterialButton btnLanguageToggle;
    private SwitchMaterial switchWakeWord;
    private TextView tvModelStatus;
    private MaterialButton btnDownloadModel;
    private MaterialButton btnDeleteModel;

    // Dual Cloud AI UI Controls
    private MaterialButton btnProviderMode;
    private TextView tvGeminiStatus;
    private TextView tvGroqStatus;
    private TextView tvAiUsageToday;
    private SwitchMaterial switchPaidUsage;
    private MaterialButton btnTestAiConnection;
    private AiProviderConfig aiConfig;

    // ElevenLabs Natural Voice Controls
    private SwitchMaterial switchElevenLabsVoice;
    private TextView tvElevenLabsStatus;
    private MaterialButton btnConfigureElevenLabs;
    private MaterialButton btnTestElevenLabs;

    private TtsManager ttsManager;
    private AccessibleButtonHandler buttonHandler;

    private int currentLangIndex = 0;
    private final String[] languages = {"Auto (English/Urdu)", "English (US)", "Urdu (اردو)"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        NavigationStackManager.getInstance().recordNavigation("SettingsActivity");
        aiConfig = AiProviderConfig.getInstance(this);
        ttsManager = new TtsManager(this);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);

        ImageButton btnBack = findViewById(R.id.btnSettingsBack);
        btnLanguageToggle = findViewById(R.id.btnLanguageToggle);
        switchWakeWord = findViewById(R.id.switchWakeWord);
        MaterialButton btnAssistant = findViewById(R.id.btnLaunchAssistantFromSettings);

        tvModelStatus = findViewById(R.id.tvModelStatus);
        btnDownloadModel = findViewById(R.id.btnDownloadModel);
        btnDeleteModel = findViewById(R.id.btnDeleteModel);

        // Bind Dual Cloud AI Controls
        btnProviderMode = findViewById(R.id.btnProviderMode);
        tvGeminiStatus = findViewById(R.id.tvGeminiStatus);
        tvGroqStatus = findViewById(R.id.tvGroqStatus);
        tvAiUsageToday = findViewById(R.id.tvAiUsageToday);
        switchPaidUsage = findViewById(R.id.switchPaidUsage);
        btnTestAiConnection = findViewById(R.id.btnTestAiConnection);

        switchElevenLabsVoice = findViewById(R.id.switchElevenLabsVoice);
        tvElevenLabsStatus = findViewById(R.id.tvElevenLabsStatus);
        btnConfigureElevenLabs = findViewById(R.id.btnConfigureElevenLabs);
        btnTestElevenLabs = findViewById(R.id.btnTestElevenLabs);

        updateModelStatusUi();
        updateAiProviderUi();
        setupElevenLabsControls();

        buttonHandler.attachButton(btnBack, "Back", "Wapas main menu par jayein", this::finish);

        buttonHandler.attachButton(btnLanguageToggle, "Language", languages[currentLangIndex], () -> {
            currentLangIndex = (currentLangIndex + 1) % languages.length;
            String selected = languages[currentLangIndex];
            btnLanguageToggle.setText(selected);
            btnLanguageToggle.setContentDescription("Assistant Language set to " + selected + ". Double tap to cycle.");
            ttsManager.speak("Language changed to " + selected);
            Toast.makeText(this, "Language: " + selected, Toast.LENGTH_SHORT).show();
        });

        buttonHandler.attachButton(btnDownloadModel, "Download On-Device Model", "Qwen 2.5 AI model download karein", this::showModelDownloadConsentDialog);

        buttonHandler.attachButton(btnDeleteModel, "Delete On-Device Model", "Downloaded model delete karein", () -> {
            boolean deleted = ModelDownloadManager.getInstance().deleteModel(this);
            if (deleted) {
                ttsManager.speak("Model removed from storage.");
                Toast.makeText(this, "Model removed from storage", Toast.LENGTH_SHORT).show();
            }
            updateModelStatusUi();
        });

        buttonHandler.attachButton(btnAssistant, "Voice Assistant", "Voice Assistant screen kholiye", () -> {
            startActivity(new Intent(SettingsActivity.this, VoiceAssistantActivity.class));
            finish();
        });

        setupAiProviderListeners();

        boolean wakeWordActive = WakeWordService.isWakeWordPreferenceEnabled(this) || WakeWordService.isServiceRunning();
        switchWakeWord.setChecked(wakeWordActive);
        switchWakeWord.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                WakeWordService.start(SettingsActivity.this);
                ttsManager.speak("Wake word listening started.");
                Toast.makeText(this, "Wake-Word Service Started (\"Nura\")", Toast.LENGTH_SHORT).show();
            } else {
                WakeWordService.stop(SettingsActivity.this);
                ttsManager.speak("Wake word listening stopped.");
                Toast.makeText(this, "Wake-Word Service Stopped", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateModelStatusUi() {
        boolean downloaded = ModelDownloadManager.getInstance().isModelDownloaded(this);
        if (downloaded) {
            tvModelStatus.setText("Status: Ready (Qwen 2.5 1.5B downloaded on-device)");
            btnDownloadModel.setEnabled(false);
            btnDeleteModel.setEnabled(true);
        } else {
            tvModelStatus.setText("Status: Not Downloaded (Voice commands active)");
            btnDownloadModel.setEnabled(true);
            btnDeleteModel.setEnabled(false);
        }
    }

    private void showModelDownloadConsentDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Download Qwen 2.5 1.5B AI?")
                .setMessage("This will download ~986 MB of model weights directly to your phone for on-device natural conversation. Wi-Fi connection is recommended.")
                .setPositiveButton("Download", (dialog, which) -> {
                    ModelDownloadManager.getInstance().setUserConsent(true);
                    tvModelStatus.setText("Status: Downloading Qwen 2.5 1.5B...");
                    btnDownloadModel.setEnabled(false);
                    ModelDownloadManager.getInstance().startDownload(this, new ModelDownloadManager.DownloadListener() {
                        @Override
                        public void onStateChanged(ModelDownloadManager.DownloadState state, String statusMessage) {
                            runOnUiThread(() -> tvModelStatus.setText("Status: " + statusMessage));
                        }

                        @Override
                        public void onProgress(int progressPercent, long bytesDownloaded, long totalBytes) {
                            runOnUiThread(() -> tvModelStatus.setText("Status: Downloading " + progressPercent + "%"));
                        }

                        @Override
                        public void onCompleted(File modelFile) {
                            runOnUiThread(() -> {
                                Toast.makeText(SettingsActivity.this, "AI Model Ready!", Toast.LENGTH_LONG).show();
                                updateModelStatusUi();
                            });
                        }

                        @Override
                        public void onError(String errorMessage) {
                            runOnUiThread(() -> {
                                Toast.makeText(SettingsActivity.this, errorMessage, Toast.LENGTH_LONG).show();
                                updateModelStatusUi();
                            });
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateAiProviderUi() {
        if (aiConfig == null) return;

        AiProviderConfig.ProviderMode mode = aiConfig.getProviderMode();
        btnProviderMode.setText(mode.getDisplayName());

        boolean geminiConfigured = aiConfig.isGeminiConfigured();
        String geminiMasked = geminiConfigured ? AiProviderConfig.maskApiKey(aiConfig.getGeminiApiKey()) : "Missing";
        tvGeminiStatus.setText("Gemini (Primary): " + (geminiConfigured ? "Ready (" + aiConfig.getGeminiModel() + ", " + geminiMasked + ")" : "Not Configured"));

        boolean groqConfigured = aiConfig.isGroqConfigured();
        String groqMasked = groqConfigured ? AiProviderConfig.maskApiKey(aiConfig.getGroqApiKey()) : "Missing";
        tvGroqStatus.setText("Groq (Fallback): " + (groqConfigured ? "Ready (" + aiConfig.getGroqModel() + ", " + groqMasked + ")" : "Not Configured"));

        int gemCount = aiConfig.getGeminiTodayCount();
        int groqCount = aiConfig.getGroqTodayCount();
        int limit = aiConfig.getDailyRequestLimit();
        tvAiUsageToday.setText("Today's Requests: Gemini: " + gemCount + ", Groq: " + groqCount + " (Daily Limit: " + limit + ")");

        switchPaidUsage.setChecked(aiConfig.isPaidUsageAllowed());
    }

    private void setupAiProviderListeners() {
        buttonHandler.attachButton(btnProviderMode, "AI Provider Mode", "Cycle between cloud and local AI", () -> {
            AiProviderConfig.ProviderMode[] modes = AiProviderConfig.ProviderMode.values();
            int currentIdx = aiConfig.getProviderMode().ordinal();
            int nextIdx = (currentIdx + 1) % modes.length;
            aiConfig.setProviderMode(modes[nextIdx]);
            updateAiProviderUi();
            ttsManager.speak("AI Provider set to " + modes[nextIdx].getDisplayName());
            Toast.makeText(this, "AI Provider: " + modes[nextIdx].getDisplayName(), Toast.LENGTH_SHORT).show();
        });

        switchPaidUsage.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && !aiConfig.isPaidUsageAllowed()) {
                new AlertDialog.Builder(this)
                        .setTitle("Enable Paid API Usage?")
                        .setMessage("By enabling this, requests may consume paid API credits if free tiers are exhausted. Nura does NOT automatically upgrade billing plans.")
                        .setPositiveButton("Enable", (dialog, which) -> {
                            aiConfig.setAllowPaidUsage(true);
                            updateAiProviderUi();
                        })
                        .setNegativeButton("Keep Free Only", (dialog, which) -> {
                            switchPaidUsage.setChecked(false);
                            aiConfig.setAllowPaidUsage(false);
                            updateAiProviderUi();
                        })
                        .show();
            } else {
                aiConfig.setAllowPaidUsage(isChecked);
                updateAiProviderUi();
            }
        });

        buttonHandler.attachButton(btnTestAiConnection, "Test AI Connection", "Verify cloud provider status", () -> {
            btnTestAiConnection.setEnabled(false);
            btnTestAiConnection.setText("Testing Connection...");
            ttsManager.speak("Testing AI connection.");

            AiProviderConfig.ProviderMode mode = aiConfig.getProviderMode();
            AiProviderManager.getInstance(this).testConnection(mode, (success, providerName, modelName, message) -> {
                btnTestAiConnection.setEnabled(true);
                btnTestAiConnection.setText("Test AI Connection");

                new AlertDialog.Builder(SettingsActivity.this)
                        .setTitle(success ? "Connection Successful" : "Connection Failed")
                        .setMessage("Provider: " + providerName + "\nModel: " + modelName + "\n\n" + message)
                        .setPositiveButton("OK", null)
                        .show();
                updateAiProviderUi();
            });
        });
    }

    private void setupElevenLabsControls() {
        switchElevenLabsVoice.setChecked(ElevenLabsTtsClient.isToggleOn(this));
        updateElevenLabsUi();

        switchElevenLabsVoice.setOnCheckedChangeListener((buttonView, isChecked) -> {
            ElevenLabsTtsClient.setEnabled(this, isChecked);
            updateElevenLabsUi();
            if (isChecked && ElevenLabsTtsClient.getApiKey(this).isEmpty()) {
                Toast.makeText(this, "Tap 'Set API Key' to paste your ElevenLabs key", Toast.LENGTH_SHORT).show();
            } else {
                ttsManager.speak(isChecked
                        ? "ElevenLabs natural voice enabled."
                        : "Built-in voice enabled.");
            }
        });

        buttonHandler.attachButton(
                btnConfigureElevenLabs,
                "Set ElevenLabs API Key",
                "ElevenLabs API key aur Voice ID set karein",
                this::showElevenLabsConfigDialog
        );

        buttonHandler.attachButton(
                btnTestElevenLabs,
                "Test Voice",
                "Farooq Naeem Urdu voice test karein",
                () -> {
                    String sample = "السلام علیکم! میں نورا ہوں، آپ کی مدد کے لیے تیار۔";
                    if (ElevenLabsTtsClient.getApiKey(this).isEmpty()) {
                        Toast.makeText(this, "Please set your ElevenLabs API Key first", Toast.LENGTH_LONG).show();
                        ttsManager.speak(sample);
                        return;
                    }
                    tvElevenLabsStatus.setText("Status: Testing ElevenLabs voice...");
                    ElevenLabsTtsClient.fetchAudioAsync(this, sample, new ElevenLabsTtsClient.AudioCallback() {
                        @Override
                        public void onAudioReady(File mp3File) {
                            runOnUiThread(() -> {
                                updateElevenLabsUi();
                                Toast.makeText(SettingsActivity.this, "ElevenLabs voice OK!", Toast.LENGTH_SHORT).show();
                                ttsManager.speak(sample);
                            });
                        }

                        @Override
                        public void onFallbackNeeded(String reason) {
                            runOnUiThread(() -> {
                                tvElevenLabsStatus.setText("Status: Fallback — " + reason);
                                Toast.makeText(SettingsActivity.this, "ElevenLabs error: " + reason, Toast.LENGTH_LONG).show();
                                ttsManager.speak(sample);
                            });
                        }
                    });
                }
        );
    }

    private void updateElevenLabsUi() {
        String key = ElevenLabsTtsClient.getApiKey(this);
        String voiceId = ElevenLabsTtsClient.getVoiceId(this);
        boolean toggleOn = ElevenLabsTtsClient.isToggleOn(this);

        if (key.isEmpty()) {
            tvElevenLabsStatus.setText("Status: API Key not set (using built-in TTS)");
        } else if (!toggleOn) {
            tvElevenLabsStatus.setText("Status: Paused (using built-in TTS)");
        } else {
            String voiceLabel = ElevenLabsTtsClient.DEFAULT_VOICE_ID.equals(voiceId)
                    ? "Farooq Naeem (" + voiceId + ")"
                    : "Voice " + voiceId;
            tvElevenLabsStatus.setText("Status: Active — " + voiceLabel);
        }
    }

    private void showElevenLabsConfigDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);

        TextView lblKey = new TextView(this);
        lblKey.setText("ElevenLabs API Key");
        container.addView(lblKey);

        EditText etApiKey = new EditText(this);
        etApiKey.setHint("sk_...");
        etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etApiKey.setText(ElevenLabsTtsClient.getApiKey(this));
        container.addView(etApiKey);

        TextView lblVoice = new TextView(this);
        lblVoice.setText("Voice ID (Default: Farooq Naeem)");
        lblVoice.setPadding(0, pad / 2, 0, 0);
        container.addView(lblVoice);

        EditText etVoiceId = new EditText(this);
        etVoiceId.setHint(ElevenLabsTtsClient.DEFAULT_VOICE_ID);
        etVoiceId.setText(ElevenLabsTtsClient.getVoiceId(this));
        container.addView(etVoiceId);

        new AlertDialog.Builder(this)
                .setTitle("ElevenLabs Voice Settings")
                .setMessage("Paste your ElevenLabs API key. If offline or out of credits, Nura automatically falls back to built-in TTS.")
                .setView(container)
                .setPositiveButton("Save", (dialog, which) -> {
                    ElevenLabsTtsClient.setApiKey(this, etApiKey.getText().toString());
                    ElevenLabsTtsClient.setVoiceId(this, etVoiceId.getText().toString());
                    updateElevenLabsUi();
                    Toast.makeText(this, "ElevenLabs settings saved", Toast.LENGTH_SHORT).show();
                    ttsManager.speak("السلام علیکم! ElevenLabs voice set ho gayi hai.");
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
    }
}
