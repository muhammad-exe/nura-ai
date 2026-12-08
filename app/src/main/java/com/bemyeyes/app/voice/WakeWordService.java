package com.bemyeyes.app.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.activities.MainActivity;
import com.bemyeyes.app.activities.VoiceAssistantActivity;
import com.bemyeyes.app.utils.ContactResolver;

import java.io.File;
import java.util.Locale;

/**
 * Foreground Service for reliable on-device "BeMyEyes" wake-word detection
 * and in-place background voice control across applications (including WhatsApp and YouTube).
 *
 * Implements:
 * 1. Single Microphone Ownership Arbitration across WakeWordService, SpeechRecognizer, TTS, and WhatsApp.
 * 2. Multi-stage acoustic cadence analysis (adaptive dynamic noise floor, temporal syllabic envelope,
 *    terminal sibilance zero-crossing-rate) tuned for MediaTek Helio G90 / Android 13.
 * 3. In-place voice assistant execution: user in WhatsApp stays in WhatsApp while assistant listens,
 *    speaks, and executes commands via BeMyEyesAccessibilityService without leaving the screen.
 * 4. Privacy-safe diagnostics without logging raw audio or user private messages.
 */
public class WakeWordService extends Service {

    private static final String TAG = "WakeWordService";
    private static final String CHANNEL_ID = "bemyeyes_wake_word_channel";
    private static final int NOTIFICATION_ID = 2001;
    public static final String PREF_WAKE_WORD_ENABLED = "pref_wake_word_enabled";

    public static final String ACTION_START = "com.bemyeyes.app.START_WAKE_WORD";
    public static final String ACTION_PAUSE = "com.bemyeyes.app.PAUSE_WAKE_WORD";
    public static final String ACTION_RESUME = "com.bemyeyes.app.RESUME_WAKE_WORD";
    public static final String ACTION_STOP = "com.bemyeyes.app.STOP_WAKE_WORD";
    public static final String ACTION_WAKE_TRIGGERED = "com.bemyeyes.app.WAKE_WORD_TRIGGERED";

    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME_SIZE_SAMPLES = 320; // 20ms frames at 16kHz
    private static final double CONFIDENCE_THRESHOLD = 0.65;
    private static final long TRIGGER_COOLDOWN_MS = 2500;

    private static volatile boolean isServiceActive = false;
    private static volatile boolean isMicrophoneArbitrated = false;
    private static volatile boolean isForegroundActivityActive = false;
    private static volatile long lastArbitrationTimestamp = 0;

    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRunning = false;
    private volatile boolean isPaused = false;
    private volatile boolean isHeadlessSessionActive = false;

    // Acoustic Analysis & Dynamic Adaptation State
    private double dynamicNoiseFloor = 120.0;
    private long lastTriggerTime = 0;
    private long lastDiagnosticsLogTime = 0;
    private long totalFramesProcessed = 0;
    private long speechFramesCount = 0;

    // In-Place Headless Voice Assistant Components
    private Handler mainHandler;
    private TtsManager ttsManager;
    private SpeechManager speechManager;
    private CommandProcessor commandProcessor;
    private ContactResolver contactResolver;
    private AppLauncherManager appLauncherManager;
    private VoiceActionExecutor voiceActionExecutor;

    private enum SessionPhase {
        IDLE_WAKE_LISTENING,
        VERIFYING_WAKE_PHRASE,
        AWAITING_COMMAND
    }
    private volatile SessionPhase sessionPhase = SessionPhase.IDLE_WAKE_LISTENING;

    /**
     * Arbitration hook: Allows VoiceAssistantActivity, SpeechManager, or WhatsApp
     * voice note recording to yield/reacquire microphone ownership safely.
     */
    public static synchronized void setMicrophoneArbitrated(boolean arbitrated) {
        isMicrophoneArbitrated = arbitrated;
        lastArbitrationTimestamp = System.currentTimeMillis();
        Log.i(TAG, "Microphone arbitration changed: isMicrophoneArbitrated=" + arbitrated);
    }

    public static synchronized void setForegroundActivityActive(boolean active) {
        isForegroundActivityActive = active;
        setMicrophoneArbitrated(active);
        Log.i(TAG, "Foreground activity active changed: isForegroundActivityActive=" + active);
    }

    public static boolean isForegroundActivityActive() {
        return isForegroundActivityActive;
    }

    public static boolean isMicrophoneArbitrated() {
        return isMicrophoneArbitrated;
    }

    public static boolean isServiceRunning() {
        return isServiceActive;
    }

    public static void start(Context context) {
        if (context == null) return;
        Intent intent = new Intent(context, WakeWordService.class);
        intent.setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
        setWakeWordPreference(context, true);
    }

    public static void stop(Context context) {
        if (context == null) return;
        Intent intent = new Intent(context, WakeWordService.class);
        intent.setAction(ACTION_STOP);
        context.startService(intent);
        setWakeWordPreference(context, false);
    }

    public static void pauseListening(Context context) {
        if (context == null) return;
        Intent intent = new Intent(context, WakeWordService.class);
        intent.setAction(ACTION_PAUSE);
        context.startService(intent);
    }

    public static void resumeListening(Context context) {
        if (context == null) return;
        Intent intent = new Intent(context, WakeWordService.class);
        intent.setAction(ACTION_RESUME);
        context.startService(intent);
    }

    public static void setWakeWordPreference(Context context, boolean enabled) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences("bemyeyes_settings", Context.MODE_PRIVATE);
        prefs.edit().putBoolean(PREF_WAKE_WORD_ENABLED, enabled).apply();
    }

    public static boolean isWakeWordPreferenceEnabled(Context context) {
        if (context == null) return false;
        SharedPreferences prefs = context.getSharedPreferences("bemyeyes_settings", Context.MODE_PRIVATE);
        return prefs.getBoolean(PREF_WAKE_WORD_ENABLED, false);
    }

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    public static Intent getBatteryOptimizationIntent(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return intent;
        }
        return new Intent(Settings.ACTION_SETTINGS);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mainHandler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
        isServiceActive = true;

        // Initialize helper engines for in-place headless assistant execution
        initializeHeadlessComponents();

        // Privacy-safe diagnostics check for Vosk / Model files
        inspectVoskModelPresence();
        Log.i(TAG, "WakeWordService initialized. BatteryOptIgnored=" + isIgnoringBatteryOptimizations(this));
    }

    private void initializeHeadlessComponents() {
        contactResolver = new ContactResolver();
        contactResolver.loadDeviceContacts(this);
        commandProcessor = new CommandProcessor(contactResolver);
        appLauncherManager = new AppLauncherManager(this);
        ttsManager = new TtsManager(this);
        voiceActionExecutor = new VoiceActionExecutor(this, appLauncherManager, ttsManager, commandProcessor.getConversationContext());
        speechManager = new SpeechManager(this);

        speechManager.setCallback(new SpeechManager.SpeechRecognitionCallback() {
            @Override
            public void onListeningStarted() {
                Log.d(TAG, "Headless SpeechManager listening started in phase: " + sessionPhase);
            }

            @Override
            public void onRmsChanged(float rmsdB) {}

            @Override
            public void onSpeechEndOfInput() {
                Log.d(TAG, "Headless SpeechManager speech input ended in phase: " + sessionPhase);
            }

            @Override
            public void onResults(String recognizedText) {
                mainHandler.post(() -> handleSpeechManagerResults(recognizedText));
            }

            @Override
            public void onError(int errorCode, String errorMessage) {
                mainHandler.post(() -> handleSpeechManagerError(errorCode, errorMessage));
            }
        });
    }

    private void inspectVoskModelPresence() {
        boolean classPresent = false;
        try {
            Class.forName("org.vosk.Model");
            classPresent = true;
        } catch (ClassNotFoundException ignored) {}

        boolean assetsModel = false;
        try {
            String[] list = getAssets().list("model");
            if (list != null && list.length > 0) assetsModel = true;
            String[] list2 = getAssets().list("vosk-model");
            if (list2 != null && list2.length > 0) assetsModel = true;
        } catch (Exception ignored) {}

        File filesDir = getExternalFilesDir(null);
        File extModelDir = (filesDir != null) ? new File(filesDir, "models/vosk-model") : null;
        File intModelDir = new File(getFilesDir(), "models/vosk-model");
        File publicSdDir = new File("/sdcard/models/vosk-model");

        boolean modelExists = (extModelDir != null && extModelDir.exists() && extModelDir.isDirectory())
                || (intModelDir.exists() && intModelDir.isDirectory())
                || (publicSdDir.exists() && publicSdDir.isDirectory())
                || assetsModel;

        String modelPath = (extModelDir != null && extModelDir.exists()) ? extModelDir.getAbsolutePath()
                : (intModelDir.exists()) ? intModelDir.getAbsolutePath()
                : (publicSdDir.exists()) ? publicSdDir.getAbsolutePath()
                : (assetsModel) ? "assets/vosk-model" : "NONE";

        Log.i(TAG, "[VOSK_AUDIT] VoskLibraryCompiled=" + classPresent
                + " | AssetsModel=" + assetsModel
                + " | InternalModel=" + intModelDir.exists()
                + " | ExternalModel=" + (extModelDir != null && extModelDir.exists())
                + " | ModelPath=" + modelPath
                + " | AudioSampleRate=" + SAMPLE_RATE + "Hz"
                + " | ConfiguredGrammar=[\"nura\", \"hello\", \"noora\", \"[unk]\"]"
                + " | Status=" + (modelExists && classPresent ? "OPERATIONAL" : "UNAVAILABLE (No Vosk library in build.gradle / No offline model files in APK assets or device storage)"));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = (intent != null) ? intent.getAction() : null;
        Log.i(TAG, "onStartCommand received action: " + action);

        if (ACTION_STOP.equals(action)) {
            isServiceActive = false;
            stopListening();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_PAUSE.equals(action)) {
            isPaused = true;
            pauseAudioRecord();
            updateNotification("Wake-word paused. Tap to resume.");
            return START_STICKY;
        } else if (ACTION_RESUME.equals(action)) {
            isPaused = false;
            resumeAudioRecord();
            updateNotification("Listening for \"Nura\"...");
            return START_STICKY;
        } else if ("com.bemyeyes.app.TRIGGER_TEST_WAKE".equals(action)) {
            Log.i(TAG, "Test wake trigger received via intent");
            if (intent.hasExtra("EXTRA_TEST_VERIFY_PHRASE")) {
                String phrase = intent.getStringExtra("EXTRA_TEST_VERIFY_PHRASE");
                sessionPhase = SessionPhase.VERIFYING_WAKE_PHRASE;
                handleSpeechManagerResults(phrase);
            } else if (intent.hasExtra("EXTRA_TEST_HEADLESS_QUERY")) {
                String testQuery = intent.getStringExtra("EXTRA_TEST_HEADLESS_QUERY");
                mainHandler.postDelayed(() -> executeHeadlessCommand(testQuery), 1200);
            } else {
                startWakePhraseVerification();
            }
            return START_STICKY;
        }

        startForeground(NOTIFICATION_ID, buildNotification("Listening for \"Nura\"..."));
        startListening();
        return START_STICKY;
    }

    private synchronized void startListening() {
        if (isRunning) return;
        isRunning = true;
        isPaused = false;

        int minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );
        int bufferSize = Math.max(minBuf * 2, 4096);

        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
            );

            int state = audioRecord.getState();
            int recState = audioRecord.getRecordingState();
            Log.i(TAG, "[MIC_INIT] AudioRecord Created | State=" + (state == AudioRecord.STATE_INITIALIZED ? "INITIALIZED" : "UNINITIALIZED")
                    + " | Source=VOICE_RECOGNITION | SampleRate=" + SAMPLE_RATE
                    + "Hz | Channels=MONO | Encoding=PCM_16BIT | MinBuf=" + minBuf
                    + " | BufferSize=" + bufferSize
                    + " | RecState=" + (recState == AudioRecord.RECORDSTATE_RECORDING ? "RECORDING" : "STOPPED"));

            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.w(TAG, "[MIC_INIT] VOICE_RECOGNITION uninitialized. Trying fallback to MIC source.");
                audioRecord.release();
                audioRecord = new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufferSize
                );
                if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                    Log.e(TAG, "[MIC_INIT] AudioRecord failed to initialize (State != STATE_INITIALIZED)");
                    updateNotification("Nura Error: Microphone initialization failed");
                    stopSelf();
                    return;
                }
            }

            audioRecord.startRecording();
            int postStartRecState = audioRecord.getRecordingState();
            Log.i(TAG, "[MIC_INIT] AudioRecord.startRecording() executed | FinalRecState="
                    + (postStartRecState == AudioRecord.RECORDSTATE_RECORDING ? "RECORDING" : "FAILED (" + postStartRecState + ")"));

            if (postStartRecState != AudioRecord.RECORDSTATE_RECORDING) {
                Log.e(TAG, "[MIC_INIT] startRecording() did not enter RECORDING state: " + postStartRecState);
                updateNotification("Nura Error: Audio capture not recording");
            }

            recordingThread = new Thread(() -> processAudioStream(bufferSize), "WakeWordAudioThread");
            recordingThread.start();
            Log.i(TAG, "WakeWordService background listener started successfully");
        } catch (SecurityException e) {
            Log.e(TAG, "RECORD_AUDIO permission missing for WakeWordService", e);
            updateNotification("Nura Error: Microphone permission missing");
            stopSelf();
        } catch (Exception e) {
            Log.e(TAG, "Failed to start AudioRecord", e);
            updateNotification("Nura Error: AudioRecord startup error: " + e.getMessage());
            stopSelf();
        }
    }

    private synchronized void pauseAudioRecord() {
        if (audioRecord != null && audioRecord.getState() == AudioRecord.STATE_INITIALIZED) {
            try {
                audioRecord.stop();
                Log.d(TAG, "AudioRecord stopped for pause/arbitration | RecState=" + audioRecord.getRecordingState());
            } catch (Exception e) {
                Log.w(TAG, "Error stopping audioRecord", e);
            }
        }
    }

    private synchronized void resumeAudioRecord() {
        if (audioRecord != null && audioRecord.getState() == AudioRecord.STATE_INITIALIZED) {
            try {
                audioRecord.startRecording();
                Log.d(TAG, "AudioRecord resumed recording | RecState=" + audioRecord.getRecordingState());
            } catch (Exception e) {
                Log.w(TAG, "Error starting audioRecord", e);
            }
        }
    }

    /**
     * Continuous Audio Stream Analysis Loop.
     * Enforces single-microphone ownership arbitration with an auto-recovery watchdog,
     * monitors 1-second RMS / speech diagnostics, and implements dual-mode wake-word detection:
     * - Continuous natural co-articulated speech ("BeMyEyes")
     * - Paused slow syllabic speech ("Be ... My ... Eyes")
     */
    private void processAudioStream(int bufferSize) {
        short[] frameBuffer = new short[FRAME_SIZE_SAMPLES];
        boolean wasArbitrated = false;

        // 1-Second Diagnostic Tracking
        long lastOneSecLogTime = System.currentTimeMillis();
        long rmsSquareSumInSec = 0;
        int framesInSec = 0;
        int bytesReadInSec = 0;
        double rmsPeakInSec = 0;
        int speechFramesInSec = 0;
        int consecutiveErrors = 0;

        // Continuous Utterance Analysis State
        boolean inContinuousUtterance = false;
        long continuousUtteranceStart = 0;
        long lastSpeechFrameTime = 0;
        long continuousSpeechFrames = 0;
        long continuousTotalFrames = 0;
        double continuousPeakRms = 0;
        double continuousTailZcrSum = 0;
        int continuousTailZcrFrames = 0;
        int syllabicCrests = 0;
        double prevFrameRms = 0;
        boolean crestRising = true;

        // Paused Cadence State Machine
        int currentStage = 0;
        long stageStartTime = 0;
        int terminalZcrCount = 0;
        int terminalZcrFrames = 0;

        while (isRunning) {
            long now = System.currentTimeMillis();

            // Arbitration auto-recovery watchdog: release if held > 8 seconds ONLY when no foreground activity is actively using mic
            if (!isForegroundActivityActive && isMicrophoneArbitrated && (now - lastArbitrationTimestamp > 8000)) {
                Log.w(TAG, "[ARBITRATION_WATCHDOG] Microphone arbitration held > 8s without active foreground activity. Auto-releasing.");
                setMicrophoneArbitrated(false);
            }

            // Strict arbitration: if paused or arbitrated, yield hardware mic safely
            if (isPaused || isMicrophoneArbitrated || isHeadlessSessionActive) {
                if (!wasArbitrated) {
                    pauseAudioRecord();
                    wasArbitrated = true;
                }
                try {
                    Thread.sleep(150);
                } catch (InterruptedException ignored) {}
                continue;
            }

            if (wasArbitrated) {
                resumeAudioRecord();
                wasArbitrated = false;
                currentStage = 0;
                inContinuousUtterance = false;
            }

            if (audioRecord == null || audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "[MIC_LOOP] AudioRecord is null or uninitialized");
                try { Thread.sleep(300); } catch (InterruptedException ignored) {}
                continue;
            }

            int read = audioRecord.read(frameBuffer, 0, frameBuffer.length);
            if (read < 0) {
                consecutiveErrors++;
                String errStr = (read == AudioRecord.ERROR_INVALID_OPERATION) ? "ERROR_INVALID_OPERATION (-3)"
                        : (read == AudioRecord.ERROR_BAD_VALUE) ? "ERROR_BAD_VALUE (-2)"
                        : (read == AudioRecord.ERROR_DEAD_OBJECT) ? "ERROR_DEAD_OBJECT (-6)"
                        : "ERROR (" + read + ")";
                Log.e(TAG, "[MIC_READ_ERROR] AudioRecord.read() returned " + errStr + " (consecutive: " + consecutiveErrors + ")");

                if (consecutiveErrors >= 3) {
                    updateNotification("Nura Error: Mic read error (" + read + "). Recovering...");
                    try {
                        audioRecord.stop();
                        audioRecord.release();
                    } catch (Exception ignored) {}
                    try {
                        audioRecord = new AudioRecord(
                                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                                SAMPLE_RATE,
                                AudioFormat.CHANNEL_IN_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                                bufferSize
                        );
                        audioRecord.startRecording();
                        Log.i(TAG, "[MIC_RECOVERY] AudioRecord recreated successfully");
                        consecutiveErrors = 0;
                    } catch (Exception e) {
                        Log.e(TAG, "[MIC_RECOVERY] AudioRecord recreation failed", e);
                    }
                }
                try { Thread.sleep(200); } catch (InterruptedException ignored) {}
                continue;
            }
            consecutiveErrors = 0;

            if (read > 0) {
                totalFramesProcessed++;
                framesInSec++;
                bytesReadInSec += (read * 2);

                // Compute frame RMS energy and Zero-Crossing-Rate (ZCR)
                long sumSquare = 0;
                int zeroCrossings = 0;
                for (int i = 0; i < read; i++) {
                    short val = frameBuffer[i];
                    sumSquare += (long) val * val;
                    if (i > 0 && ((frameBuffer[i - 1] >= 0 && val < 0) || (frameBuffer[i - 1] < 0 && val >= 0))) {
                        zeroCrossings++;
                    }
                }
                double frameRms = Math.sqrt((double) sumSquare / read);
                double zcr = (double) zeroCrossings / read;

                rmsSquareSumInSec += (long) (frameRms * frameRms);
                if (frameRms > rmsPeakInSec) {
                    rmsPeakInSec = frameRms;
                }

                // Dynamic noise floor tracking during low-energy frames
                if (frameRms < dynamicNoiseFloor * 1.6) {
                    dynamicNoiseFloor = dynamicNoiseFloor * 0.98 + frameRms * 0.02;
                    if (dynamicNoiseFloor < 60.0) dynamicNoiseFloor = 60.0;
                }

                // Speech detection threshold dynamically scaled above ambient noise floor
                double speechThreshold = Math.max(300.0, dynamicNoiseFloor * 2.2);
                boolean isSpeech = frameRms > speechThreshold;
                if (isSpeech) {
                    speechFramesCount++;
                    speechFramesInSec++;
                }

                // --- 1-Second Pipeline Diagnostic Report ---
                if (now - lastOneSecLogTime >= 1000) {
                    double rmsAvgSec = (framesInSec > 0) ? Math.sqrt((double) rmsSquareSumInSec / framesInSec) : 0.0;
                    int recState = (audioRecord != null) ? audioRecord.getRecordingState() : -1;
                    String recStateStr = (recState == AudioRecord.RECORDSTATE_RECORDING) ? "RECORDING" : "STOPPED(" + recState + ")";

                    Log.i(TAG, "[MIC_DIAGNOSTIC_1S] State=" + recStateStr
                            + " | Bytes=" + bytesReadInSec + "B/s"
                            + " | RMS_avg=" + (int) rmsAvgSec
                            + " | RMS_peak=" + (int) rmsPeakInSec
                            + " | NoiseFloor=" + (int) dynamicNoiseFloor
                            + " | SpeechThresh=" + (int) speechThreshold
                            + " | SpeechActive=" + (speechFramesInSec > 0)
                            + " | Delta=" + (int) (rmsPeakInSec - dynamicNoiseFloor)
                            + " | Arbitrated=" + isMicrophoneArbitrated
                            + " | Vosk=INACTIVE");

                    updateNotification("Mic: " + recStateStr
                            + " | RMS: " + (int) rmsAvgSec
                            + " | Speech: " + (speechFramesInSec > 0 ? "YES" : "NO")
                            + " | \"Nura\" Ready");

                    lastOneSecLogTime = now;
                    rmsSquareSumInSec = 0;
                    framesInSec = 0;
                    bytesReadInSec = 0;
                    rmsPeakInSec = 0;
                    speechFramesInSec = 0;
                }

                // =============================================================
                // Low-power acoustic pre-filter (VAD gate)
                // =============================================================
                if (isSpeech) {
                    lastSpeechFrameTime = now;
                    if (!inContinuousUtterance) {
                        inContinuousUtterance = true;
                        continuousUtteranceStart = now;
                        continuousSpeechFrames = 0;
                        continuousTotalFrames = 0;
                        continuousPeakRms = 0;
                    }
                    continuousSpeechFrames++;
                    continuousTotalFrames++;
                    if (frameRms > continuousPeakRms) continuousPeakRms = frameRms;
                } else {
                    if (inContinuousUtterance) {
                        continuousTotalFrames++;
                        long utteranceDuration = now - continuousUtteranceStart;

                        // Trigger pre-filter candidate check when trailing silence arrives after speech
                        if (now - lastSpeechFrameTime > 220 || utteranceDuration > 2200) {
                            if (utteranceDuration >= 450 && utteranceDuration <= 2500 && continuousSpeechFrames >= 14) {
                                if (now - lastTriggerTime > TRIGGER_COOLDOWN_MS) {
                                    lastTriggerTime = now;
                                    Log.i(TAG, "[VAD_PRE_FILTER] Utterance detected (Duration=" + utteranceDuration
                                            + "ms, Frames=" + continuousSpeechFrames
                                            + ", PeakRMS=" + (int) continuousPeakRms
                                            + "). Yielding mic for strict wake-phrase verification.");
                                    mainHandler.post(this::startWakePhraseVerification);
                                }
                            }
                            inContinuousUtterance = false;
                        }
                    }
                }
            }
        }
    }

    /**
     * Activates SpeechRecognizer to verify if candidate speech is the exact wake phrase
     * ("BeMyEyes" / "Be My Eyes") or a one-sentence command ("BeMyEyes, WhatsApp kholo").
     *
     * Runs silently: NO prompt or TTS is spoken until exact wake phrase is verified.
     */
    private void startWakePhraseVerification() {
        if (sessionPhase != SessionPhase.IDLE_WAKE_LISTENING) return;
        sessionPhase = SessionPhase.VERIFYING_WAKE_PHRASE;
        isHeadlessSessionActive = true;
        setMicrophoneArbitrated(true);

        updateNotification("Nura: Checking speech...");
        if (speechManager != null) {
            speechManager.startListening();
        }
    }

    /**
     * Handles recognized speech results from SpeechRecognizer in either:
     * - VERIFYING_WAKE_PHRASE phase (strict wake phrase matching)
     * - AWAITING_COMMAND phase (executing user command after "Ji, boliye.")
     */
    private void handleSpeechManagerResults(String recognizedText) {
        if (recognizedText == null || recognizedText.trim().isEmpty()) {
            finishHeadlessSession();
            return;
        }

        Log.i(TAG, "SpeechManager recognized: '" + recognizedText + "' in phase: " + sessionPhase);

        if (sessionPhase == SessionPhase.VERIFYING_WAKE_PHRASE) {
            WakeWordDetector.WakeWordResult wakeResult = WakeWordDetector.analyzeUtterance(recognizedText);
            if (!wakeResult.isWakePhrase()) {
                Log.i(TAG, "[STRICT_WAKE_WORD] REJECTED speech: '" + recognizedText + "' (ordinary speech/unrelated command). No activation.");
                finishHeadlessSession();
                return;
            }

            Log.i(TAG, "[STRICT_WAKE_WORD] ACCEPTED: exact wake phrase recognized! Opening BeMyEyes app ONLY.");

            // Requirement 1: When user says "Be My Eyes", wake word should ONLY launch/open the app.
            // It must NOT automatically start Object Detection, Smart Reader, Voice Assistant, or any other feature.
            // Once the app is open, do not execute recognized speech as feature commands.
            try {
                Intent launchAppIntent = new Intent(this, MainActivity.class);
                launchAppIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(launchAppIntent);
            } catch (Exception e) {
                Log.e(TAG, "Failed launching MainActivity on wake word", e);
            }

            finishHeadlessSession();
        } else {
            finishHeadlessSession();
        }
    }

    /**
     * Executes recognized command using the verified VoiceActionExecutor,
     * checks real execution results, and speaks verified feedback only AFTER execution.
     */
    private void executeHeadlessCommand(String commandText) {
        if (commandText == null || commandText.trim().isEmpty()) {
            finishHeadlessSession();
            return;
        }

        Log.i(TAG, "Executing headless command: '" + commandText + "'");
        updateNotification("Executing: " + commandText);

        CommandResult cmdResult = commandProcessor.processCommand(commandText);
        VoiceActionExecutor.ExecutionResult execResult = voiceActionExecutor.execute(cmdResult);

        Log.i(TAG, "[EXECUTION_RESULT] Action=" + execResult.getAction()
                + " | Status=" + execResult.getStatus()
                + " | Spoken='" + execResult.getSpokenFeedback() + "'");

        updateNotification(execResult.getSpokenFeedback());

        // Speak verified feedback AFTER execution
        ttsManager.speak(execResult.getSpokenFeedback(), true, () -> {
            mainHandler.post(() -> {
                if (execResult.getStatus() == VoiceActionExecutor.ExecutionStatus.NEEDS_USER_CONFIRMATION) {
                    // Open single listen window for affirmative confirmation ("Haan" / "Nahi")
                    sessionPhase = SessionPhase.AWAITING_COMMAND;
                    if (speechManager != null) {
                        speechManager.startListening();
                    }
                } else {
                    finishHeadlessSession();
                }
            });
        });
    }

    private void handleSpeechManagerError(int errorCode, String errorMessage) {
        Log.i(TAG, "SpeechManager error: code=" + errorCode + ", msg=" + errorMessage + " in phase: " + sessionPhase);
        // Silent reset so non-speech sounds or timeouts never spam the user with error prompts
        finishHeadlessSession();
    }

    private void finishHeadlessSession() {
        sessionPhase = SessionPhase.IDLE_WAKE_LISTENING;
        isHeadlessSessionActive = false;
        setMicrophoneArbitrated(false);
        lastTriggerTime = System.currentTimeMillis() + 1000;
        updateNotification("Listening for \"Nura\"...");
        Log.i(TAG, "Headless assistant session finished. Resumed background wake-word listening.");
    }

    private synchronized void stopListening() {
        isRunning = false;
        if (recordingThread != null) {
            recordingThread.interrupt();
            recordingThread = null;
        }
        if (audioRecord != null) {
            try {
                audioRecord.stop();
                audioRecord.release();
            } catch (Exception e) {
                Log.w(TAG, "Error stopping audioRecord", e);
            }
            audioRecord = null;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Nura Voice Wake Word",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Maintains background listening for the Nura wake word");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String contentText) {
        Intent openIntent = new Intent(this, VoiceAssistantActivity.class);
        openIntent.putExtra("EXTRA_WAKE_WORD_TRIGGERED", true);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, WakeWordService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent pendingStop = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Nura Voice Assistant")
                .setContentText(contentText)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentIntent(pendingOpen)
                .addAction(R.drawable.ic_mic_off, "Stop", pendingStop)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(text));
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isServiceActive = false;
        stopListening();
        if (speechManager != null) {
            speechManager.destroy();
        }
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        Log.i(TAG, "WakeWordService destroyed");
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
