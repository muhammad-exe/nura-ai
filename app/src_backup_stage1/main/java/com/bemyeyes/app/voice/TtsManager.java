package com.bemyeyes.app.voice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import com.bemyeyes.app.dsa.CustomQueue;

import java.util.Locale;
import java.util.UUID;

/**
 * Manages Android TextToSpeech engine with speech queuing powered by CustomQueue
 * and bilingual Urdu / English voice routing.
 */
public class TtsManager implements TextToSpeech.OnInitListener {

    private static final String TAG = "TtsManager";

    public interface TtsCallback {
        void onTtsInitialized(boolean success);
        void onSpeechStarted(String utteranceId, String text);
        void onSpeechCompleted(String utteranceId);
        void onSpeechError(String utteranceId, String errorMessage);
    }

    public static class SpeechItem {
        private final String id;
        private final String text;
        private final boolean flushQueue;
        private final Runnable onComplete;

        public SpeechItem(String text, boolean flushQueue, Runnable onComplete) {
            this.id = UUID.randomUUID().toString();
            this.text = text;
            this.flushQueue = flushQueue;
            this.onComplete = onComplete;
        }

        public String getId() {
            return id;
        }

        public String getText() {
            return text;
        }

        public boolean isFlushQueue() {
            return flushQueue;
        }

        public Runnable getOnComplete() {
            return onComplete;
        }
    }

    private final Context appContext;
    private final Handler mainHandler;
    private final CustomQueue<SpeechItem> speechQueue;

    private TextToSpeech textToSpeech;
    private boolean isInitialized = false;
    private boolean isSpeaking = false;
    private boolean isUrduVoiceSupported = false;
    private String preferredResponseLanguage = "auto"; // "auto", "ur", "en"
    private SpeechItem currentItem = null;
    private TtsCallback callback;

    public TtsManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.speechQueue = new CustomQueue<>();
        initializeTts();
    }

    private void initializeTts() {
        try {
            this.textToSpeech = new TextToSpeech(appContext, this);
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e);
            if (callback != null) {
                callback.onTtsInitialized(false);
            }
        }
    }

    public void setCallback(TtsCallback callback) {
        this.callback = callback;
    }

    public void setPreferredResponseLanguage(String lang) {
        this.preferredResponseLanguage = (lang != null) ? lang : "auto";
    }

    public boolean isUrduVoiceSupported() {
        return isUrduVoiceSupported;
    }

    @Override
    public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            // Check Urdu voice availability
            Locale urduLocale = new Locale("ur", "PK");
            int urduStatus = textToSpeech.isLanguageAvailable(urduLocale);
            isUrduVoiceSupported = (urduStatus >= TextToSpeech.LANG_AVAILABLE);

            // Default to English initially
            int result = textToSpeech.setLanguage(Locale.US);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.w(TAG, "Locale US not supported; falling back to default locale");
                textToSpeech.setLanguage(Locale.getDefault());
            }

            textToSpeech.setPitch(1.0f);
            textToSpeech.setSpeechRate(1.0f);

            setupProgressListener();
            isInitialized = true;
            Log.i(TAG, "TextToSpeech successfully initialized. Urdu voice supported: " + isUrduVoiceSupported);

            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onTtsInitialized(true);
                }
                processNextInQueue();
            });
        } else {
            Log.e(TAG, "TextToSpeech initialization failed with status: " + status);
            isInitialized = false;
            mainHandler.post(() -> {
                if (callback != null) {
                    callback.onTtsInitialized(false);
                }
            });
        }
    }

    private void setupProgressListener() {
        textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                isSpeaking = true;
                mainHandler.post(() -> {
                    if (callback != null && currentItem != null) {
                        callback.onSpeechStarted(utteranceId, currentItem.getText());
                    }
                });
            }

            @Override
            public void onDone(String utteranceId) {
                mainHandler.post(() -> {
                    isSpeaking = false;
                    if (currentItem != null && currentItem.getOnComplete() != null) {
                        currentItem.getOnComplete().run();
                    }
                    if (callback != null) {
                        callback.onSpeechCompleted(utteranceId);
                    }
                    currentItem = null;
                    processNextInQueue();
                });
            }

            @Override
            public void onError(String utteranceId) {
                mainHandler.post(() -> {
                    isSpeaking = false;
                    if (callback != null) {
                        callback.onSpeechError(utteranceId, "Speech playback error");
                    }
                    currentItem = null;
                    processNextInQueue();
                });
            }
        });
    }

    public synchronized void speak(String text, boolean flush, Runnable onComplete) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }

        SpeechItem item = new SpeechItem(text, flush, onComplete);

        if (flush) {
            speechQueue.clear();
            if (isInitialized && textToSpeech != null) {
                textToSpeech.stop();
            }
            isSpeaking = false;
            currentItem = null;
        }

        speechQueue.enqueue(item);

        if (isInitialized && !isSpeaking) {
            processNextInQueue();
        }
    }

    public synchronized void speak(String text) {
        speak(text, true, null);
    }

    public synchronized void speakQueued(String text) {
        speak(text, false, null);
    }

    private synchronized void processNextInQueue() {
        if (!isInitialized || isSpeaking || speechQueue.isEmpty()) {
            return;
        }

        currentItem = speechQueue.dequeue();
        String textToSpeak = currentItem.getText();

        // Dynamically configure language for utterance
        boolean hasUrduScript = BilingualNormalizer.containsUrduScript(textToSpeak);
        if (("ur".equalsIgnoreCase(preferredResponseLanguage) || hasUrduScript) && isUrduVoiceSupported) {
            textToSpeech.setLanguage(new Locale("ur", "PK"));
        } else {
            textToSpeech.setLanguage(Locale.US);
        }

        int queueMode = currentItem.isFlushQueue() ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        textToSpeech.speak(textToSpeak, queueMode, null, currentItem.getId());
    }

    public synchronized void stop() {
        speechQueue.clear();
        currentItem = null;
        isSpeaking = false;
        if (textToSpeech != null) {
            textToSpeech.stop();
        }
    }

    public boolean isSpeaking() {
        return isSpeaking;
    }

    public boolean isInitialized() {
        return isInitialized;
    }

    public synchronized void shutdown() {
        stop();
        if (textToSpeech != null) {
            textToSpeech.shutdown();
            textToSpeech = null;
        }
        isInitialized = false;
    }
}
