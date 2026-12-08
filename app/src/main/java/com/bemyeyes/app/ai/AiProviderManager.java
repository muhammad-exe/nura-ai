package com.bemyeyes.app.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.bemyeyes.app.voice.ConversationContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Central orchestrator for BeMyEyes Dual AI architecture.
 *
 * Implements:
 * - AUTO Mode (Gemini Primary -> Groq Fallback on definite failure: 401, 403, 404, 429, 503)
 * - MANUAL GEMINI Mode
 * - MANUAL GROQ Mode
 * - Spending safeguards & daily request limit checks
 * - Thread-safe asynchronous dispatch to main thread callbacks
 * - Request cancellation and network connection abortion
 */
public class AiProviderManager {

    private static final String TAG = "AiProviderManager";

    public interface ResponseCallback {
        void onSuccess(AiResponse response);
        void onError(String errorMessage);
    }

    public interface TestCallback {
        void onResult(boolean success, String providerName, String modelName, String message);
    }

    private static AiProviderManager instance;

    private final Context context;
    private final AiProviderConfig config;
    private final GeminiAiProvider geminiProvider;
    private final GroqAiProvider groqProvider;
    private final Handler mainHandler;

    private AiProvider activeProviderForRequest = null;

    public static synchronized AiProviderManager getInstance(Context context) {
        if (instance == null) {
            instance = new AiProviderManager(context.getApplicationContext());
        }
        return instance;
    }

    private AiProviderManager(Context context) {
        this.context = context.getApplicationContext();
        this.config = AiProviderConfig.getInstance(context);
        this.geminiProvider = new GeminiAiProvider(config);
        this.groqProvider = new GroqAiProvider(config);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public AiProviderConfig getConfig() {
        return config;
    }

    public GeminiAiProvider getGeminiProvider() {
        return geminiProvider;
    }

    public GroqAiProvider getGroqProvider() {
        return groqProvider;
    }

    /**
     * Aborts any in-flight HTTP request on either Gemini or Groq immediately.
     */
    public synchronized void cancelActiveRequest() {
        if (activeProviderForRequest != null) {
            activeProviderForRequest.cancelRequest();
            activeProviderForRequest = null;
        }
        geminiProvider.cancelRequest();
        groqProvider.cancelRequest();
    }

    /**
     * Dispatches user message according to configured ProviderMode.
     */
    public synchronized void generateResponse(String userMessage,
                                              ConversationContext conversationContext,
                                              ResponseCallback callback) {
        if (config.hasExceededDailyLimit()) {
            postError(callback, "Daily AI request limit reached (" + config.getDailyRequestLimit() + " requests). You can adjust this in Settings.");
            return;
        }

        List<ConversationContext.ConversationTurn> history = (conversationContext != null)
                ? conversationContext.getRecentTurns()
                : new ArrayList<>();

        AiProviderConfig.ProviderMode mode = config.getProviderMode();

        switch (mode) {
            case GEMINI:
                executeSingleProvider(geminiProvider, userMessage, history, callback);
                break;

            case GROQ:
                executeSingleProvider(groqProvider, userMessage, history, callback);
                break;

            case AUTO:
            default:
                executeAutoWithFallback(userMessage, history, callback);
                break;
        }
    }

    private void executeSingleProvider(AiProvider provider,
                                       String userMessage,
                                       List<ConversationContext.ConversationTurn> history,
                                       ResponseCallback callback) {
        if (!provider.isConfigured()) {
            postError(callback, provider.getProviderName() + " API key is not configured. Please configure in Settings.");
            return;
        }

        activeProviderForRequest = provider;
        provider.sendMessage(userMessage, history, new AiProvider.Callback() {
            @Override
            public void onSuccess(AiResponse response) {
                activeProviderForRequest = null;
                postSuccess(callback, response);
            }

            @Override
            public void onError(int httpStatusCode, String errorMessage, boolean isDefiniteFailure) {
                activeProviderForRequest = null;
                postError(callback, errorMessage);
            }
        });
    }

    private void executeAutoWithFallback(String userMessage,
                                         List<ConversationContext.ConversationTurn> history,
                                         ResponseCallback callback) {
        // Step 1: If Gemini is configured, attempt primary Gemini first
        if (geminiProvider.isConfigured()) {
            activeProviderForRequest = geminiProvider;
            Log.i(TAG, "AUTO mode: Sending query to PRIMARY provider (Gemini)...");

            geminiProvider.sendMessage(userMessage, history, new AiProvider.Callback() {
                @Override
                public void onSuccess(AiResponse response) {
                    activeProviderForRequest = null;
                    postSuccess(callback, response);
                }

                @Override
                public void onError(int httpStatusCode, String errorMessage, boolean isDefiniteFailure) {
                    Log.w(TAG, "Gemini failed with code " + httpStatusCode + ": " + errorMessage + ". Definite failure: " + isDefiniteFailure);

                    // Step 2: Fall back to Groq if failure is definite (401, 403, 404, 429, 503) and Groq is configured
                    if (isDefiniteFailure && groqProvider.isConfigured()) {
                        Log.i(TAG, "AUTO mode: Falling back to SECONDARY provider (Groq)...");
                        activeProviderForRequest = groqProvider;

                        groqProvider.sendMessage(userMessage, history, new AiProvider.Callback() {
                            @Override
                            public void onSuccess(AiResponse response) {
                                activeProviderForRequest = null;
                                postSuccess(callback, response);
                            }

                            @Override
                            public void onError(int groqStatusCode, String groqErrorMessage, boolean isGroqDefinite) {
                                activeProviderForRequest = null;
                                postError(callback, "Gemini error: " + errorMessage + "\nGroq fallback error: " + groqErrorMessage);
                            }
                        });
                    } else if (!groqProvider.isConfigured()) {
                        activeProviderForRequest = null;
                        postError(callback, errorMessage + " (Groq fallback not configured).");
                    } else {
                        activeProviderForRequest = null;
                        postError(callback, errorMessage);
                    }
                }
            });
        } else if (groqProvider.isConfigured()) {
            // Gemini not configured; route directly to Groq
            Log.i(TAG, "AUTO mode: Gemini not configured, using configured secondary (Groq)...");
            activeProviderForRequest = groqProvider;
            groqProvider.sendMessage(userMessage, history, new AiProvider.Callback() {
                @Override
                public void onSuccess(AiResponse response) {
                    activeProviderForRequest = null;
                    postSuccess(callback, response);
                }

                @Override
                public void onError(int httpStatusCode, String errorMessage, boolean isDefiniteFailure) {
                    activeProviderForRequest = null;
                    postError(callback, errorMessage);
                }
            });
        } else {
            postError(callback, "Neither Gemini nor Groq API keys are configured. Please enter API keys in Settings or local.properties.");
        }
    }

    /**
     * Verifies connectivity and model availability for the requested provider.
     */
    public void testConnection(AiProviderConfig.ProviderMode mode, TestCallback callback) {
        AiProvider targetProvider = (mode == AiProviderConfig.ProviderMode.GROQ) ? groqProvider : geminiProvider;
        if (!targetProvider.isConfigured()) {
            if (callback != null) {
                callback.onResult(false, targetProvider.getProviderName(), targetProvider.getModelName(), "API key not configured.");
            }
            return;
        }

        String testQuery = "Hello, please reply with 'OK'.";
        targetProvider.sendMessage(testQuery, new ArrayList<>(), new AiProvider.Callback() {
            @Override
            public void onSuccess(AiResponse response) {
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onResult(true, response.getProviderName(), response.getModelName(), "Connection successful: " + response.getSpokenText());
                    }
                });
            }

            @Override
            public void onError(int httpStatusCode, String errorMessage, boolean isDefiniteFailure) {
                mainHandler.post(() -> {
                    if (callback != null) {
                        callback.onResult(false, targetProvider.getProviderName(), targetProvider.getModelName(), "Failed (" + httpStatusCode + "): " + errorMessage);
                    }
                });
            }
        });
    }

    private void postSuccess(ResponseCallback callback, AiResponse response) {
        mainHandler.post(() -> {
            if (callback != null) {
                callback.onSuccess(response);
            }
        });
    }

    private void postError(ResponseCallback callback, String message) {
        mainHandler.post(() -> {
            if (callback != null) {
                callback.onError(message);
            }
        });
    }
}
