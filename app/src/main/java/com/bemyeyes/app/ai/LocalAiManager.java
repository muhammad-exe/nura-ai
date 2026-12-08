package com.bemyeyes.app.ai;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.bemyeyes.app.voice.ConversationContext;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * High-level On-Device AI Manager for BeMyEyes.
 *
 * Coordinates:
 * - Model storage verification & download status
 * - Thread-safe asynchronous native model initialization
 * - Device memory safety (prevents OOM on low-memory conditions)
 * - Clear AssistantAiState state machine
 * - ChatML prompt formatting with multi-turn context
 * - Structured action parsing via AiActionParser
 */
public class LocalAiManager {

    private static final String TAG = "LocalAiManager";
    public static final long MIN_RECOMMENDED_FREE_RAM_BYTES = 1073741824L; // 1.0 GB

    public enum AssistantAiState {
        NOT_DOWNLOADED,
        NOT_LOADED,
        LOADING,
        READY,
        ERROR
    }

    public interface InitCallback {
        void onSuccess();
        void onError(String message);
    }

    public interface AiCompletionCallback {
        void onResponse(String spokenResponse, AiActionParser.AiActionResult actionResult);
        default void onError(String errorMessage) {}
    }

    public interface AiStreamCallback {
        void onSentenceChunk(String sentence);
        void onComplete(String fullSpokenResponse, AiActionParser.AiActionResult actionResult);
        void onError(String errorMessage);
    }

    public static final int MAX_CONVERSATIONAL_TOKENS = 48;

    private static LocalAiManager instance;
    private final LlamaEngine llamaEngine;
    private final ModelDownloadManager downloadManager;
    private final ExecutorService executorService;
    private final AtomicBoolean isInitializing = new AtomicBoolean(false);
    private Handler mainHandler;

    private boolean isInitialized = false;

    public static synchronized LocalAiManager getInstance() {
        if (instance == null) {
            instance = new LocalAiManager();
        }
        return instance;
    }

    private LocalAiManager() {
        this.llamaEngine = new LlamaEngine();
        this.downloadManager = ModelDownloadManager.getInstance();
        this.executorService = Executors.newSingleThreadExecutor();
    }

    private synchronized Handler getMainHandler() {
        if (mainHandler == null) {
            try {
                if (Looper.getMainLooper() != null) {
                    mainHandler = new Handler(Looper.getMainLooper());
                }
            } catch (Throwable ignored) {
            }
        }
        return mainHandler;
    }

    private void postToMain(Runnable r) {
        Handler h = getMainHandler();
        if (h != null) {
            h.post(r);
        } else {
            r.run();
        }
    }

    public LlamaEngine getLlamaEngine() {
        return llamaEngine;
    }

    public ModelDownloadManager getDownloadManager() {
        return downloadManager;
    }

    public boolean isModelReady() {
        return llamaEngine.getState() == LlamaEngine.ModelState.READY;
    }

    public boolean isModelLoading() {
        return llamaEngine.getState() == LlamaEngine.ModelState.LOADING || isInitializing.get();
    }

    public AssistantAiState getAssistantAiState(Context context) {
        if (!downloadManager.isModelDownloaded(context)) {
            return AssistantAiState.NOT_DOWNLOADED;
        }
        LlamaEngine.ModelState engineState = llamaEngine.getState();
        if (isInitializing.get() || engineState == LlamaEngine.ModelState.LOADING) {
            return AssistantAiState.LOADING;
        }
        switch (engineState) {
            case READY:
                return AssistantAiState.READY;
            case ERROR:
                return AssistantAiState.ERROR;
            case NOT_LOADED:
            default:
                return AssistantAiState.NOT_LOADED;
        }
    }

    /**
     * Inspects available RAM to ensure safe execution without triggering Low Memory Killer.
     */
    public boolean hasSafeMemoryMargin(Context context) {
        if (context == null) return true;
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                return mi.availMem >= MIN_RECOMMENDED_FREE_RAM_BYTES;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error checking memory", e);
        }
        return true;
    }

    /**
     * Loads the on-device model asynchronously with duplicate-prevention gates.
     */
    public synchronized void initializeModel(Context context, InitCallback callback) {
        if (isModelReady()) {
            Log.d(TAG, "initializeModel: Model already loaded into RAM.");
            if (callback != null) {
                postToMain(callback::onSuccess);
            }
            return;
        }

        if (isInitializing.get() || llamaEngine.getState() == LlamaEngine.ModelState.LOADING) {
            Log.d(TAG, "initializeModel: Initialization already in progress, ignoring duplicate call.");
            return;
        }

        if (context == null || !downloadManager.isModelDownloaded(context)) {
            postError(callback, "Model weights not found. Please download in Settings.");
            return;
        }

        isInitializing.set(true);
        executorService.execute(() -> {
            try {
                if (!hasSafeMemoryMargin(context)) {
                    postError(callback, "Device memory is low (< 1 GB available). Closing background apps is recommended.");
                    return;
                }

                File modelFile = downloadManager.getModelFile(context);
                if (modelFile == null || !modelFile.exists()) {
                    postError(callback, "Model weights not found on device.");
                    return;
                }

                // Optimal CPU configuration for Helio G90: 4 threads, 1536 ctx
                boolean success = llamaEngine.loadModel(modelFile.getAbsolutePath(), 4, 1536);
                if (success) {
                    isInitialized = true;
                    if (callback != null) {
                        postToMain(callback::onSuccess);
                    }
                } else {
                    postError(callback, llamaEngine.getLastErrorMessage());
                }
            } finally {
                isInitializing.set(false);
            }
        });
    }

    /**
     * Generates a conversational response with incremental sentence streaming.
     */
    public void generateConversationalResponse(
            String userQuery,
            ConversationContext conversationContext,
            AiStreamCallback callback
    ) {
        executorService.execute(() -> {
            if (!isModelReady()) {
                LlamaEngine.ModelState engineState = llamaEngine.getState();
                String fallbackText;
                if (engineState == LlamaEngine.ModelState.LOADING || isInitializing.get()) {
                    fallbackText = "AI model load ho raha hai. Barahe karam intezar karein. (AI model is loading, please wait a moment.)";
                } else if (engineState == LlamaEngine.ModelState.ERROR) {
                    fallbackText = "AI model load karne mein masla paish aaya: " + llamaEngine.getLastErrorMessage() +
                            ". (Error loading AI model: " + llamaEngine.getLastErrorMessage() + ")";
                } else {
                    fallbackText = "Main aapka sawal samajh sakta hoon, lekin mukammal offline AI model abhi download nahi hua. " +
                            "Aap Settings mein ja kar Qwen 2.5 model download kar sakte hain. " +
                            "Filhal main aapke liye apps kholne, contacts ko call milane aur torch chalane mein madad kar sakta hoon. " +
                            "(Offline AI model is not yet downloaded. You can download it in Settings.)";
                }

                AiActionParser.AiActionResult emptyAction = new AiActionParser.AiActionResult(false, null, "", fallbackText, null);
                if (callback != null) {
                    postToMain(() -> {
                        callback.onSentenceChunk(fallbackText);
                        callback.onComplete(fallbackText, emptyAction);
                    });
                }
                return;
            }

            String prompt = ConversationPromptFormatter.formatPrompt(userQuery, conversationContext);
            SentenceStreamBuffer streamBuffer = new SentenceStreamBuffer();

            String rawResponse = llamaEngine.generate(prompt, MAX_CONVERSATIONAL_TOKENS, 0.7f, chunk -> {
                List<String> sentences = streamBuffer.appendChunk(chunk);
                for (String sentence : sentences) {
                    if (callback != null) {
                        postToMain(() -> callback.onSentenceChunk(sentence));
                    }
                }
            });

            // Emit any remaining incomplete sentence that didn't end with a punctuation mark
            String remaining = streamBuffer.getRemainingSentence();
            if (!remaining.isEmpty() && callback != null) {
                postToMain(() -> callback.onSentenceChunk(remaining));
            }

            // Parse structured actions from complete raw output
            String completeRaw = streamBuffer.getRawText();
            if (completeRaw.isEmpty()) {
                completeRaw = (rawResponse != null) ? rawResponse : "";
            }
            AiActionParser.AiActionResult actionResult = AiActionParser.parse(completeRaw);
            String spokenText = actionResult.getSpokenText();
            if (spokenText.isEmpty()) {
                spokenText = completeRaw;
            }

            final String finalSpoken = spokenText;
            if (callback != null) {
                postToMain(() -> callback.onComplete(finalSpoken, actionResult));
            }
        });
    }

    /**
     * Legacy conversational response method for backward compatibility.
     */
    public void generateConversationalResponse(
            String userQuery,
            ConversationContext conversationContext,
            AiCompletionCallback callback
    ) {
        generateConversationalResponse(userQuery, conversationContext, new AiStreamCallback() {
            @Override
            public void onSentenceChunk(String sentence) {
                // Streaming ignored when legacy completion callback is provided
            }

            @Override
            public void onComplete(String fullSpokenResponse, AiActionParser.AiActionResult actionResult) {
                if (callback != null) {
                    callback.onResponse(fullSpokenResponse, actionResult);
                }
            }

            @Override
            public void onError(String errorMessage) {
                if (callback != null) {
                    callback.onError(errorMessage);
                }
            }
        });
    }

    /**
     * Thread-safe streaming sentence accumulator.
     * Emits clean sentence units to TTS while shielding action markers (<<<ACTION...ACTION>>>).
     */
    public static class SentenceStreamBuffer {
        private final StringBuilder rawAccumulator = new StringBuilder();
        private final StringBuilder sentenceBuffer = new StringBuilder();
        private boolean insideAction = false;
        private final StringBuilder actionBuffer = new StringBuilder();

        public synchronized List<String> appendChunk(String chunk) {
            List<String> readySentences = new ArrayList<>();
            if (chunk == null || chunk.isEmpty()) {
                return readySentences;
            }
            rawAccumulator.append(chunk);

            for (int i = 0; i < chunk.length(); i++) {
                char c = chunk.charAt(i);

                if (insideAction) {
                    actionBuffer.append(c);
                    if (actionBuffer.toString().endsWith("ACTION>>>") || actionBuffer.toString().endsWith(">>>")) {
                        insideAction = false;
                        actionBuffer.setLength(0);
                    }
                    continue;
                }

                // Check for action tag opener "<<<"
                if (c == '<') {
                    sentenceBuffer.append(c);
                    if (sentenceBuffer.toString().endsWith("<<<")) {
                        sentenceBuffer.setLength(sentenceBuffer.length() - 3);
                        insideAction = true;
                        actionBuffer.setLength(0);
                        actionBuffer.append("<<<");
                    }
                    continue;
                }

                sentenceBuffer.append(c);

                if (isSentenceTerminator(c)) {
                    // Check for decimal point (e.g. 3.5)
                    if (c == '.' && isDecimalPoint(sentenceBuffer, sentenceBuffer.length() - 1)) {
                        continue;
                    }
                    // Check for ellipsis in progress ".."
                    if (c == '.' && sentenceBuffer.length() >= 2 && sentenceBuffer.charAt(sentenceBuffer.length() - 2) == '.') {
                        continue;
                    }

                    String sentence = cleanSentence(sentenceBuffer.toString());
                    if (!sentence.isEmpty()) {
                        readySentences.add(sentence);
                        sentenceBuffer.setLength(0);
                    }
                }
            }

            return readySentences;
        }

        private boolean isSentenceTerminator(char c) {
            return c == '.' || c == '?' || c == '!' || c == '\n' || c == '۔' || c == '؟';
        }

        private boolean isDecimalPoint(StringBuilder sb, int dotIndex) {
            if (dotIndex > 0 && Character.isDigit(sb.charAt(dotIndex - 1))) {
                return true;
            }
            return false;
        }

        private String cleanSentence(String text) {
            if (text == null) return "";
            return text.replaceAll("<<<ACTION[\\s\\S]*?ACTION>>>", "")
                       .replaceAll("<<<[\\s\\S]*?>>>", "")
                       .trim();
        }

        public synchronized String getRemainingSentence() {
            String remaining = cleanSentence(sentenceBuffer.toString());
            sentenceBuffer.setLength(0);
            return remaining;
        }

        public synchronized String getRawText() {
            return rawAccumulator.toString();
        }
    }

    public void stopGeneration() {
        llamaEngine.requestStop();
    }

    public void unload() {
        if (llamaEngine.getState() == LlamaEngine.ModelState.GENERATING) {
            llamaEngine.requestStop();
        }
        executorService.execute(() -> {
            llamaEngine.freeModel();
            isInitialized = false;
        });
    }

    private void postError(InitCallback callback, String message) {
        if (callback != null) {
            postToMain(() -> callback.onError(message));
        }
    }
}
