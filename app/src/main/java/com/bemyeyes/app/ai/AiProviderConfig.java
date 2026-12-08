package com.bemyeyes.app.ai;

import android.content.Context;
import android.content.SharedPreferences;

import com.bemyeyes.app.BuildConfig;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Manages configuration, API keys, spending limits, daily quotas,
 * and persistence for dual AI providers (Gemini & Groq).
 */
public class AiProviderConfig {

    private static final String PREF_NAME = "bemyeyes_ai_provider_config";

    public enum ProviderMode {
        AUTO("Auto (Gemini -> Groq)"),
        GEMINI("Gemini Only"),
        GROQ("Groq Only");

        private final String displayName;

        ProviderMode(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    // Default Models
    public static final String DEFAULT_GEMINI_MODEL = "gemini-3.5-flash";
    public static final String DEFAULT_GROQ_MODEL = "openai/gpt-oss-20b";

    // Preference Keys
    private static final String KEY_PROVIDER_MODE = "provider_mode";
    private static final String KEY_GEMINI_KEY = "gemini_api_key";
    private static final String KEY_GROQ_KEY = "groq_api_key";
    private static final String KEY_GEMINI_MODEL = "gemini_model";
    private static final String KEY_GROQ_MODEL = "groq_model";
    private static final String KEY_ALLOW_PAID_USAGE = "allow_paid_usage";
    private static final String KEY_DAILY_REQUEST_LIMIT = "daily_request_limit";
    private static final String KEY_MAX_OUTPUT_TOKENS = "max_output_tokens";

    // Usage Tracking
    private static final String KEY_LAST_RESET_DATE = "usage_last_reset_date";
    private static final String KEY_GEMINI_TODAY_COUNT = "gemini_today_count";
    private static final String KEY_GROQ_TODAY_COUNT = "groq_today_count";

    private static AiProviderConfig instance;
    private final SharedPreferences prefs;

    public static synchronized AiProviderConfig getInstance(Context context) {
        if (instance == null) {
            instance = new AiProviderConfig(context.getApplicationContext());
        }
        return instance;
    }

    private AiProviderConfig(Context context) {
        this.prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        checkAndResetDailyCounters();
    }

    // --- Provider Mode ---

    public ProviderMode getProviderMode() {
        String modeName = prefs.getString(KEY_PROVIDER_MODE, ProviderMode.AUTO.name());
        try {
            return ProviderMode.valueOf(modeName);
        } catch (Exception e) {
            return ProviderMode.AUTO;
        }
    }

    public void setProviderMode(ProviderMode mode) {
        prefs.edit().putString(KEY_PROVIDER_MODE, mode.name()).apply();
    }

    // --- API Keys ---

    public String getGeminiApiKey() {
        String customKey = prefs.getString(KEY_GEMINI_KEY, "").trim();
        if (!customKey.isEmpty()) {
            return customKey;
        }
        // Fall back to untracked local.properties key generated in BuildConfig
        try {
            return BuildConfig.GEMINI_API_KEY != null ? BuildConfig.GEMINI_API_KEY.trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public void setGeminiApiKey(String key) {
        prefs.edit().putString(KEY_GEMINI_KEY, (key != null) ? key.trim() : "").apply();
    }

    public String getGroqApiKey() {
        String customKey = prefs.getString(KEY_GROQ_KEY, "").trim();
        if (!customKey.isEmpty()) {
            return customKey;
        }
        try {
            return BuildConfig.GROQ_API_KEY != null ? BuildConfig.GROQ_API_KEY.trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public void setGroqApiKey(String key) {
        prefs.edit().putString(KEY_GROQ_KEY, (key != null) ? key.trim() : "").apply();
    }

    public boolean isGeminiConfigured() {
        String key = getGeminiApiKey();
        return key != null && !key.isEmpty();
    }

    public boolean isGroqConfigured() {
        String key = getGroqApiKey();
        return key != null && !key.isEmpty();
    }

    // --- Models ---

    public String getGeminiModel() {
        return prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL);
    }

    public void setGeminiModel(String model) {
        prefs.edit().putString(KEY_GEMINI_MODEL, (model != null && !model.trim().isEmpty()) ? model.trim() : DEFAULT_GEMINI_MODEL).apply();
    }

    public String getGroqModel() {
        return prefs.getString(KEY_GROQ_MODEL, DEFAULT_GROQ_MODEL);
    }

    public void setGroqModel(String model) {
        prefs.edit().putString(KEY_GROQ_MODEL, (model != null && !model.trim().isEmpty()) ? model.trim() : DEFAULT_GROQ_MODEL).apply();
    }

    // --- Spending & Quota Safeguards ---

    /**
     * Paid API usage is disabled by default. Explicit user opt-in is required.
     */
    public boolean isPaidUsageAllowed() {
        return prefs.getBoolean(KEY_ALLOW_PAID_USAGE, false);
    }

    public void setAllowPaidUsage(boolean allow) {
        prefs.edit().putBoolean(KEY_ALLOW_PAID_USAGE, allow).apply();
    }

    public int getDailyRequestLimit() {
        return prefs.getInt(KEY_DAILY_REQUEST_LIMIT, 100);
    }

    public void setDailyRequestLimit(int limit) {
        prefs.edit().putInt(KEY_DAILY_REQUEST_LIMIT, Math.max(0, limit)).apply();
    }

    public int getMaxOutputTokens() {
        return prefs.getInt(KEY_MAX_OUTPUT_TOKENS, 256);
    }

    public void setMaxOutputTokens(int tokens) {
        prefs.edit().putInt(KEY_MAX_OUTPUT_TOKENS, Math.max(32, tokens)).apply();
    }

    // --- Daily Request Counters ---

    private synchronized void checkAndResetDailyCounters() {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String lastReset = prefs.getString(KEY_LAST_RESET_DATE, "");
        if (!today.equals(lastReset)) {
            prefs.edit()
                    .putString(KEY_LAST_RESET_DATE, today)
                    .putInt(KEY_GEMINI_TODAY_COUNT, 0)
                    .putInt(KEY_GROQ_TODAY_COUNT, 0)
                    .apply();
        }
    }

    public synchronized void recordRequest(String providerName) {
        checkAndResetDailyCounters();
        if ("Gemini".equalsIgnoreCase(providerName)) {
            int current = prefs.getInt(KEY_GEMINI_TODAY_COUNT, 0);
            prefs.edit().putInt(KEY_GEMINI_TODAY_COUNT, current + 1).apply();
        } else if ("Groq".equalsIgnoreCase(providerName)) {
            int current = prefs.getInt(KEY_GROQ_TODAY_COUNT, 0);
            prefs.edit().putInt(KEY_GROQ_TODAY_COUNT, current + 1).apply();
        }
    }

    public synchronized int getGeminiTodayCount() {
        checkAndResetDailyCounters();
        return prefs.getInt(KEY_GEMINI_TODAY_COUNT, 0);
    }

    public synchronized int getGroqTodayCount() {
        checkAndResetDailyCounters();
        return prefs.getInt(KEY_GROQ_TODAY_COUNT, 0);
    }

    public synchronized int getTotalRequestsToday() {
        return getGeminiTodayCount() + getGroqTodayCount();
    }

    public synchronized boolean hasExceededDailyLimit() {
        int limit = getDailyRequestLimit();
        if (limit <= 0) return false; // 0 = unlimited
        return getTotalRequestsToday() >= limit;
    }

    // --- Key Masking Helper ---

    public static String maskApiKey(String key) {
        if (key == null || key.length() < 8) return "••••••••";
        return key.substring(0, 4) + "••••••••" + key.substring(key.length() - 4);
    }
}
