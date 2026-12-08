package com.bemyeyes.app.ai;

import android.util.Log;

import com.bemyeyes.app.voice.ConversationContext;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Groq OpenAI-compatible Chat Completions API provider implementation.
 *
 * Secondary / Fallback AI provider for BeMyEyes with ultra-fast inference speed,
 * rate-limit resilience, and robust action parsing.
 */
public class GroqAiProvider implements AiProvider {

    private static final String TAG = "GroqAiProvider";
    private static final String ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";

    public static final String SYSTEM_INSTRUCTION =
            "You are Nura, an accessible voice assistant for blind users. You understand English, Urdu, and Roman Urdu.\n" +
            "Respond naturally and concisely (1-2 sentences) in the user's language.\n" +
            "CRITICAL RULES:\n" +
            "1. For greetings, general questions, explanations, feelings, introductions, or user names (e.g. 'Mera naam Ali hai'), respond purely with conversational speech. NEVER suggest phone actions for conversation.\n" +
            "2. ONLY when the user explicitly commands a phone action (e.g. open an app, search YouTube, call someone, send a message, navigate, toggle torch), append a structured action tag:\n" +
            "<<<ACTION {\"action\": \"ACTION_TYPE\", \"target\": \"NAME_OR_APP\", \"query\": \"SEARCH_TERM\", \"message\": \"TEXT\"} ACTION>>>\n" +
            "Supported actions: SEARCH_YOUTUBE, LAUNCH_EXTERNAL_APP, WHATSAPP_MESSAGE, PHONE_CALL, NAVIGATE_MAPS, DEVICE_TORCH.\n" +
            "Never invent unsupported actions. Do not output markdown code blocks or reasoning.";

    private final AiProviderConfig config;
    private final ExecutorService executor;
    private final AtomicReference<HttpURLConnection> activeConnection = new AtomicReference<>(null);

    public GroqAiProvider(AiProviderConfig config) {
        this.config = config;
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public String getProviderName() {
        return "Groq";
    }

    @Override
    public String getModelName() {
        return config.getGroqModel();
    }

    @Override
    public boolean isConfigured() {
        return config.isGroqConfigured();
    }

    @Override
    public void cancelRequest() {
        HttpURLConnection conn = activeConnection.getAndSet(null);
        if (conn != null) {
            try {
                conn.disconnect();
                Log.d(TAG, "Active Groq HTTP connection disconnected.");
            } catch (Exception e) {
                Log.w(TAG, "Error disconnecting Groq request", e);
            }
        }
    }

    @Override
    public void sendMessage(String userMessage,
                            List<ConversationContext.ConversationTurn> history,
                            Callback callback) {
        if (!isConfigured()) {
            if (callback != null) {
                callback.onError(401, "Groq API key is not configured. Please add GROQ_API_KEY in local.properties or Settings.", true);
            }
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String apiKey = config.getGroqApiKey();
                String model = config.getGroqModel();

                URL url = new URL(ENDPOINT);
                conn = (HttpURLConnection) url.openConnection();
                activeConnection.set(conn);

                conn.setRequestMethod("POST");
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setRequestProperty("User-Agent", "BeMyEyes-Android/1.0");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);

                // Build OpenAI-compatible request payload
                JSONObject payload = new JSONObject();
                payload.put("model", model);

                JSONArray messages = new JSONArray();

                // 1. System prompt
                JSONObject sysMsg = new JSONObject();
                sysMsg.put("role", "system");
                sysMsg.put("content", SYSTEM_INSTRUCTION);
                messages.put(sysMsg);

                // 2. History turns
                if (history != null && !history.isEmpty()) {
                    int startIdx = Math.max(0, history.size() - 2);
                    for (int i = startIdx; i < history.size(); i++) {
                        ConversationContext.ConversationTurn turn = history.get(i);
                        if (turn.getUserInput() != null && !turn.getUserInput().trim().isEmpty()) {
                            JSONObject uMsg = new JSONObject();
                            uMsg.put("role", "user");
                            uMsg.put("content", turn.getUserInput().trim());
                            messages.put(uMsg);
                        }
                        if (turn.getAssistantResponse() != null && !turn.getAssistantResponse().trim().isEmpty()) {
                            JSONObject aMsg = new JSONObject();
                            aMsg.put("role", "assistant");
                            String cleanReply = AiActionParser.stripRemnants(turn.getAssistantResponse().trim());
                            aMsg.put("content", cleanReply);
                            messages.put(aMsg);
                        }
                    }
                }

                // 3. Current user message
                JSONObject currentMsg = new JSONObject();
                currentMsg.put("role", "user");
                currentMsg.put("content", userMessage != null ? userMessage.trim() : "");
                messages.put(currentMsg);

                payload.put("messages", messages);
                payload.put("max_tokens", config.getMaxOutputTokens());
                payload.put("temperature", 0.3);

                byte[] postData = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData);
                    os.flush();
                }

                int statusCode = conn.getResponseCode();
                Log.d(TAG, "Groq response HTTP status: " + statusCode);

                if (statusCode >= 200 && statusCode < 300) {
                    String responseBody = readStream(conn.getInputStream());
                    JSONObject responseJson = new JSONObject(responseBody);

                    String text = "";
                    JSONArray choices = responseJson.optJSONArray("choices");
                    if (choices != null && choices.length() > 0) {
                        JSONObject firstChoice = choices.getJSONObject(0);
                        JSONObject msgObj = firstChoice.optJSONObject("message");
                        if (msgObj != null) {
                            text = msgObj.optString("content", "");
                        }
                    }

                    int promptTokens = 0;
                    int completionTokens = 0;
                    JSONObject usageObj = responseJson.optJSONObject("usage");
                    if (usageObj != null) {
                        promptTokens = usageObj.optInt("prompt_tokens", 0);
                        completionTokens = usageObj.optInt("completion_tokens", 0);
                    }

                    AiActionParser.AiActionResult parsedResult = AiActionParser.parse(text);
                    ActionProposal proposal = parsedResult.getProposal() != null
                            ? parsedResult.getProposal()
                            : new ActionProposal(
                                    parsedResult.hasAction(),
                                    parsedResult.getAction(),
                                    parsedResult.getTarget(),
                                    parsedResult.getTarget(),
                                    "",
                                    parsedResult.getSpokenText(),
                                    parsedResult.getRawJson()
                            );

                    AiResponse aiResponse = new AiResponse(
                            parsedResult.getSpokenText(),
                            proposal,
                            "Groq",
                            model,
                            promptTokens,
                            completionTokens
                    );

                    config.recordRequest("Groq");

                    if (callback != null) {
                        callback.onSuccess(aiResponse);
                    }
                } else {
                    String errorBody = readStream(conn.getErrorStream());
                    Log.w(TAG, "Groq API error (" + statusCode + "): " + errorBody);

                    String userErrorMessage = parseErrorMessage(statusCode, errorBody);
                    boolean isDefiniteFailure = (statusCode == 401 || statusCode == 403 || statusCode == 404 || statusCode == 429 || statusCode == 503);

                    if (callback != null) {
                        callback.onError(statusCode, userErrorMessage, isDefiniteFailure);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Groq network exception", e);
                if (callback != null) {
                    callback.onError(-1, "Groq network error: " + e.getMessage(), false);
                }
            } finally {
                activeConnection.set(null);
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    private String parseErrorMessage(int statusCode, String errorBody) {
        String msg = "HTTP " + statusCode;
        try {
            if (errorBody != null && !errorBody.isEmpty()) {
                JSONObject obj = new JSONObject(errorBody);
                if (obj.has("error")) {
                    JSONObject errObj = obj.getJSONObject("error");
                    msg = errObj.optString("message", msg);
                }
            }
        } catch (Exception ignored) {
        }

        switch (statusCode) {
            case 401:
            case 403:
                return "Groq API key is invalid or unauthorized.";
            case 404:
                return "Configured Groq model not found (" + config.getGroqModel() + ").";
            case 429:
                return "Groq rate limit exceeded.";
            case 503:
                return "Groq service is temporarily unavailable.";
            default:
                return "Groq error: " + msg;
        }
    }

    private static String readStream(InputStream in) {
        if (in == null) return "";
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
