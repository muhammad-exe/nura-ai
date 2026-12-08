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
 * Official Google Gemini Developer API provider implementation.
 *
 * Primary AI provider for BeMyEyes with low-latency conversational generation,
 * system instruction support, multi-turn history, and structured action proposals.
 */
public class GeminiAiProvider implements AiProvider {

    private static final String TAG = "GeminiAiProvider";
    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/";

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

    public GeminiAiProvider(AiProviderConfig config) {
        this.config = config;
        this.executor = Executors.newSingleThreadExecutor();
    }

    @Override
    public String getProviderName() {
        return "Gemini";
    }

    @Override
    public String getModelName() {
        return config.getGeminiModel();
    }

    @Override
    public boolean isConfigured() {
        return config.isGeminiConfigured();
    }

    @Override
    public void cancelRequest() {
        HttpURLConnection conn = activeConnection.getAndSet(null);
        if (conn != null) {
            try {
                conn.disconnect();
                Log.d(TAG, "Active Gemini HTTP connection disconnected.");
            } catch (Exception e) {
                Log.w(TAG, "Error disconnecting Gemini request", e);
            }
        }
    }

    @Override
    public void sendMessage(String userMessage,
                            List<ConversationContext.ConversationTurn> history,
                            Callback callback) {
        if (!isConfigured()) {
            if (callback != null) {
                callback.onError(401, "Gemini API key is not configured. Please add GEMINI_API_KEY in local.properties or Settings.", true);
            }
            return;
        }

        executor.execute(() -> {
            HttpURLConnection conn = null;
            try {
                String apiKey = config.getGeminiApiKey();
                String model = config.getGeminiModel();
                String endpoint = BASE_URL + model + ":generateContent?key=" + apiKey;

                URL url = new URL(endpoint);
                conn = (HttpURLConnection) url.openConnection();
                activeConnection.set(conn);

                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setRequestProperty("User-Agent", "BeMyEyes-Android/1.0");
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);

                // Build request payload
                JSONObject payload = new JSONObject();

                // 1. System instructions
                JSONObject systemInstructionObj = new JSONObject();
                JSONArray sysParts = new JSONArray();
                sysParts.put(new JSONObject().put("text", SYSTEM_INSTRUCTION));
                systemInstructionObj.put("parts", sysParts);
                payload.put("systemInstruction", systemInstructionObj);

                // 2. Contents array (History + Current user query)
                JSONArray contentsArray = new JSONArray();

                if (history != null && !history.isEmpty()) {
                    int startIdx = Math.max(0, history.size() - 2); // Last 2 turns for conversational context
                    for (int i = startIdx; i < history.size(); i++) {
                        ConversationContext.ConversationTurn turn = history.get(i);
                        if (turn.getUserInput() != null && !turn.getUserInput().trim().isEmpty()) {
                            JSONObject uTurn = new JSONObject();
                            uTurn.put("role", "user");
                            JSONArray uParts = new JSONArray();
                            uParts.put(new JSONObject().put("text", turn.getUserInput().trim()));
                            uTurn.put("parts", uParts);
                            contentsArray.put(uTurn);
                        }
                        if (turn.getAssistantResponse() != null && !turn.getAssistantResponse().trim().isEmpty()) {
                            JSONObject mTurn = new JSONObject();
                            mTurn.put("role", "model");
                            JSONArray mParts = new JSONArray();
                            String cleanReply = AiActionParser.stripRemnants(turn.getAssistantResponse().trim());
                            mParts.put(new JSONObject().put("text", cleanReply));
                            mTurn.put("parts", mParts);
                            contentsArray.put(mTurn);
                        }
                    }
                }

                // Current user message
                JSONObject currentTurn = new JSONObject();
                currentTurn.put("role", "user");
                JSONArray currentParts = new JSONArray();
                currentParts.put(new JSONObject().put("text", userMessage != null ? userMessage.trim() : ""));
                currentTurn.put("parts", currentParts);
                contentsArray.put(currentTurn);

                payload.put("contents", contentsArray);

                // 3. Generation config
                JSONObject genConfig = new JSONObject();
                genConfig.put("maxOutputTokens", config.getMaxOutputTokens());
                genConfig.put("temperature", 0.3);
                payload.put("generationConfig", genConfig);

                // Send request
                byte[] postData = payload.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(postData);
                    os.flush();
                }

                int statusCode = conn.getResponseCode();
                Log.d(TAG, "Gemini response HTTP status: " + statusCode);

                if (statusCode >= 200 && statusCode < 300) {
                    String responseBody = readStream(conn.getInputStream());
                    JSONObject responseJson = new JSONObject(responseBody);

                    String text = "";
                    JSONArray candidates = responseJson.optJSONArray("candidates");
                    if (candidates != null && candidates.length() > 0) {
                        JSONObject firstCandidate = candidates.getJSONObject(0);
                        JSONObject contentObj = firstCandidate.optJSONObject("content");
                        if (contentObj != null) {
                            JSONArray parts = contentObj.optJSONArray("parts");
                            if (parts != null && parts.length() > 0) {
                                text = parts.getJSONObject(0).optString("text", "");
                            }
                        }
                    }

                    int promptTokens = 0;
                    int completionTokens = 0;
                    JSONObject usageMetadata = responseJson.optJSONObject("usageMetadata");
                    if (usageMetadata != null) {
                        promptTokens = usageMetadata.optInt("promptTokenCount", 0);
                        completionTokens = usageMetadata.optInt("candidatesTokenCount", 0);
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
                            "Gemini",
                            model,
                            promptTokens,
                            completionTokens
                    );

                    config.recordRequest("Gemini");

                    if (callback != null) {
                        callback.onSuccess(aiResponse);
                    }
                } else {
                    String errorBody = readStream(conn.getErrorStream());
                    Log.w(TAG, "Gemini API error (" + statusCode + "): " + errorBody);

                    String userErrorMessage = parseErrorMessage(statusCode, errorBody);
                    boolean isDefiniteFailure = (statusCode == 401 || statusCode == 403 || statusCode == 404 || statusCode == 429 || statusCode == 503);

                    if (callback != null) {
                        callback.onError(statusCode, userErrorMessage, isDefiniteFailure);
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Gemini network exception", e);
                if (callback != null) {
                    callback.onError(-1, "Gemini network error: " + e.getMessage(), false);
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
                return "Gemini API key is invalid or unauthorized.";
            case 404:
                return "Configured Gemini model not found (" + config.getGeminiModel() + ").";
            case 429:
                return "Gemini API rate limit exceeded.";
            case 503:
                return "Gemini service temporarily unavailable (spikes in demand).";
            default:
                return "Gemini error: " + msg;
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
