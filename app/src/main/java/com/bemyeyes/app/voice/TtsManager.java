package com.bemyeyes.app.voice;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import com.bemyeyes.app.dsa.CustomQueue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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
    private MediaPlayer mediaPlayer;
    private boolean isInitialized = false;
    private boolean isSpeaking = false;
    private boolean isUrduVoiceSupported = false;
    private String preferredResponseLanguage = "auto"; // "auto", "ur", "en"
    private SpeechItem currentItem = null;
    private String activePlaybackId = null;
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
            activePlaybackId = null;
            stopMediaPlayer();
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

    public synchronized void speakQueued(String text, Runnable onComplete) {
        speak(text, false, onComplete);
    }

    public synchronized boolean isBusy() {
        return isSpeaking || !speechQueue.isEmpty();
    }

    public synchronized void runOnQueueCompleted(Runnable onComplete) {
        if (onComplete == null) return;
        if (!isSpeaking && speechQueue.isEmpty()) {
            mainHandler.post(onComplete);
        } else {
            speechQueue.enqueue(new SpeechItem("", false, onComplete));
        }
    }

    private synchronized void processNextInQueue() {
        if (!isInitialized || isSpeaking || speechQueue.isEmpty()) {
            return;
        }

        currentItem = speechQueue.dequeue();
        String textToSpeak = currentItem.getText();
        Log.i(TAG, "TTS speaking: '" + textToSpeak + "'");
        if (textToSpeak == null || textToSpeak.trim().isEmpty()) {
            if (currentItem.getOnComplete() != null) {
                mainHandler.post(currentItem.getOnComplete());
            }
            currentItem = null;
            processNextInQueue();
            return;
        }

        final SpeechItem item = currentItem;
        final String itemId = item.getId();
        activePlaybackId = itemId;
        isSpeaking = true;

        if (playBundledUrduAsset(item)) {
            return;
        }

        if (ElevenLabsTtsClient.shouldUseForText(appContext, textToSpeak)) {
            ElevenLabsTtsClient.fetchAudioAsync(appContext, textToSpeak, new ElevenLabsTtsClient.AudioCallback() {
                @Override
                public void onAudioReady(File mp3File) {
                    mainHandler.post(() -> {
                        synchronized (TtsManager.this) {
                            if (!itemId.equals(activePlaybackId)) {
                                return;
                            }
                            playElevenLabsFile(item, mp3File);
                        }
                    });
                }

                @Override
                public void onFallbackNeeded(String reason) {
                    mainHandler.post(() -> {
                        synchronized (TtsManager.this) {
                            if (!itemId.equals(activePlaybackId)) {
                                return;
                            }
                            speakWithLocalTts(item);
                        }
                    });
                }
            });
        } else {
            speakWithLocalTts(item);
        }
    }

    private synchronized void speakWithLocalTts(SpeechItem item) {
        if (textToSpeech == null || !isInitialized) {
            isSpeaking = false;
            currentItem = null;
            processNextInQueue();
            return;
        }
        String textToSpeak = item.getText();
        boolean hasUrduScript = BilingualNormalizer.containsUrduScript(textToSpeak);
        if (("ur".equalsIgnoreCase(preferredResponseLanguage) || hasUrduScript) && isUrduVoiceSupported) {
            textToSpeech.setLanguage(new Locale("ur", "PK"));
        } else {
            textToSpeech.setLanguage(Locale.US);
        }

        int queueMode = item.isFlushQueue() ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD;
        textToSpeech.speak(textToSpeak, queueMode, null, item.getId());
    }

    private synchronized boolean playBundledUrduAsset(SpeechItem item) {
        String text = item.getText();
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        String hash = sha256Hex(text);
        if (hash == null) {
            return false;
        }
        try {
            AssetFileDescriptor afd = appContext.getAssets().openFd("urdu_voice/" + hash + ".mp3");
            stopMediaPlayer();
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .build());
            mediaPlayer.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            attachMediaPlayerListeners(item);
            mediaPlayer.prepareAsync();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format(Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private synchronized void playElevenLabsFile(SpeechItem item, File mp3File) {
        try {
            stopMediaPlayer();
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(new AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .build());
            mediaPlayer.setDataSource(mp3File.getAbsolutePath());
            attachMediaPlayerListeners(item);
            mediaPlayer.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "MediaPlayer failed for ElevenLabs audio, falling back to local TTS", e);
            stopMediaPlayer();
            speakWithLocalTts(item);
        }
    }

    private void attachMediaPlayerListeners(SpeechItem item) {
        mediaPlayer.setOnPreparedListener(mp -> {
            synchronized (TtsManager.this) {
                if (!item.getId().equals(activePlaybackId)) {
                    stopMediaPlayer();
                    return;
                }
                isSpeaking = true;
                if (callback != null) {
                    callback.onSpeechStarted(item.getId(), item.getText());
                }
                mp.start();
            }
        });
        mediaPlayer.setOnCompletionListener(mp -> mainHandler.post(() -> {
            synchronized (TtsManager.this) {
                stopMediaPlayer();
                if (!item.getId().equals(activePlaybackId)) {
                    return;
                }
                isSpeaking = false;
                activePlaybackId = null;
                if (item.getOnComplete() != null) {
                    item.getOnComplete().run();
                }
                if (callback != null) {
                    callback.onSpeechCompleted(item.getId());
                }
                currentItem = null;
                processNextInQueue();
            }
        }));
        mediaPlayer.setOnErrorListener((mp, what, extra) -> {
            mainHandler.post(() -> {
                synchronized (TtsManager.this) {
                    stopMediaPlayer();
                    if (!item.getId().equals(activePlaybackId)) {
                        return;
                    }
                    speakWithLocalTts(item);
                }
            });
            return true;
        });
    }

    private void stopMediaPlayer() {
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) {
                    mediaPlayer.stop();
                }
                mediaPlayer.reset();
                mediaPlayer.release();
            } catch (Exception ignored) {
            } finally {
                mediaPlayer = null;
            }
        }
    }

    public synchronized void stop() {
        speechQueue.clear();
        activePlaybackId = null;
        currentItem = null;
        isSpeaking = false;
        stopMediaPlayer();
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
