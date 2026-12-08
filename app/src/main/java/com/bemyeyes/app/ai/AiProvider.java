package com.bemyeyes.app.ai;

import com.bemyeyes.app.voice.ConversationContext;

import java.util.List;

/**
 * Common abstraction implemented by Gemini and Groq providers.
 */
public interface AiProvider {

    interface Callback {
        void onSuccess(AiResponse response);
        void onError(int httpStatusCode, String errorMessage, boolean isDefiniteFailure);
    }

    /**
     * Sends user query with relevant past conversation turns asynchronously.
     */
    void sendMessage(String userMessage,
                     List<ConversationContext.ConversationTurn> history,
                     Callback callback);

    /**
     * Aborts active HTTP connections immediately without blocking.
     */
    void cancelRequest();

    /**
     * Checks if the required API key and configuration are present.
     */
    boolean isConfigured();

    /**
     * Returns human-readable provider name ("Gemini" or "Groq").
     */
    String getProviderName();

    /**
     * Returns currently configured model name.
     */
    String getModelName();
}
