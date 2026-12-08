package com.bemyeyes.app.voice;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight ElevenLabs Text-to-Speech client with on-disk MP3 caching.
 * Defaults to the Farooq Naeem Urdu/multilingual voice ID and falls back cleanly
 * to Android's built-in TextToSpeech whenever offline, unconfigured, or over quota.
 */
public final class ElevenLabsTtsClient {

    private static final String TAG = "ElevenLabsTtsClient";
    private static final String PREFS_NAME = "bemyeyes_elevenlabs_prefs";
    private static final String KEY_ENABLED = "elevenlabs_enabled";
    private static final String KEY_API_KEY = "elevenlabs_api_key";
    private static final String KEY_VOICE_ID = "elevenlabs_voice_id";

    public static final String DEFAULT_VOICE_ID = "EOVWRw7W6a4APRVJCVFC";
    private static final String MODEL_ID = "eleven_multilingual_v2";
    private static final String BASE_URL = "https://api.elevenlabs.io/v1/text-to-speech/";
    private static final int MAX_CLOUD_CHARS = 350;
    private static final int MAX_CACHE_FILES = 150;
    private static final int CONNECT_TIMEOUT_MS = 4500;
    private static final int READ_TIMEOUT_MS = 9000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    public interface AudioCallback {
        void onAudioReady(@NonNull File mp3File);
        void onFallbackNeeded(@NonNull String reason);
    }

    private ElevenLabsTtsClient() {}

    public static boolean isEnabled(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, true) && !getApiKey(context).isEmpty();
    }

    public static boolean isToggleOn(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(@NonNull Context context, boolean enabled) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply();
    }

    @NonNull
    public static String getApiKey(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_API_KEY, "").trim();
    }

    public static void setApiKey(@NonNull Context context, @Nullable String apiKey) {
        String clean = apiKey == null ? "" : apiKey.trim();
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_API_KEY, clean)
                .apply();
    }

    @NonNull
    public static String getVoiceId(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_VOICE_ID, DEFAULT_VOICE_ID).trim();
        return saved.isEmpty() ? DEFAULT_VOICE_ID : saved;
    }

    public static void setVoiceId(@NonNull Context context, @Nullable String voiceId) {
        String clean = voiceId == null ? "" : voiceId.trim();
        if (clean.isEmpty()) {
            clean = DEFAULT_VOICE_ID;
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VOICE_ID, clean)
                .apply();
    }

    public static boolean shouldUseForText(@NonNull Context context, @Nullable String text) {
        return text != null
                && !text.trim().isEmpty()
                && text.length() <= MAX_CLOUD_CHARS
                && isEnabled(context);
    }

    public static void fetchAudioAsync(@NonNull Context context,
                                       @NonNull String text,
                                       @NonNull AudioCallback callback) {
        final Context appContext = context.getApplicationContext();
        final String apiKey = getApiKey(appContext);
        final String voiceId = getVoiceId(appContext);

        if (apiKey.isEmpty()) {
            callback.onFallbackNeeded("API key not configured");
            return;
        }

        EXECUTOR.execute(() -> {
            try {
                File cacheDir = new File(appContext.getCacheDir(), "elevenlabs_tts");
                if (!cacheDir.exists() && !cacheDir.mkdirs()) {
                    callback.onFallbackNeeded("Cache directory unavailable");
                    return;
                }

                String hash = sha256Hex(voiceId + "|" + text);
                File cachedFile = new File(cacheDir, hash + ".mp3");
                if (cachedFile.exists() && cachedFile.length() > 0) {
                    cachedFile.setLastModified(System.currentTimeMillis());
                    callback.onAudioReady(cachedFile);
                    return;
                }

                byte[] audioBytes = requestSpeechBytes(apiKey, voiceId, text);
                if (audioBytes == null || audioBytes.length == 0) {
                    callback.onFallbackNeeded("Empty audio response");
                    return;
                }

                File tempFile = new File(cacheDir, hash + ".tmp");
                try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                    fos.write(audioBytes);
                }
                if (!tempFile.renameTo(cachedFile)) {
                    try (FileOutputStream fos = new FileOutputStream(cachedFile)) {
                        fos.write(audioBytes);
                    }
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }

                trimCacheIfNeeded(cacheDir);
                callback.onAudioReady(cachedFile);
            } catch (Exception e) {
                Log.w(TAG, "ElevenLabs TTS failed, falling back to local TTS: " + e.getMessage());
                callback.onFallbackNeeded(e.getMessage() != null ? e.getMessage() : "Network error");
            }
        });
    }

    @Nullable
    private static byte[] requestSpeechBytes(@NonNull String apiKey,
                                             @NonNull String voiceId,
                                             @NonNull String text) throws Exception {
        URL url = new URL(BASE_URL + voiceId);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setDoOutput(true);
        conn.setRequestProperty("xi-api-key", apiKey);
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("Accept", "audio/mpeg");

        JSONObject voiceSettings = new JSONObject();
        voiceSettings.put("stability", 0.55);
        voiceSettings.put("similarity_boost", 0.78);

        JSONObject payload = new JSONObject();
        payload.put("text", text);
        payload.put("model_id", MODEL_ID);
        payload.put("voice_settings", voiceSettings);

        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body);
        }

        int status = conn.getResponseCode();
        if (status < 200 || status >= 300) {
            String errBody = "";
            try (InputStream err = conn.getErrorStream()) {
                if (err != null) {
                    ByteArrayOutputStream eb = new ByteArrayOutputStream();
                    byte[] buf = new byte[1024];
                    int r;
                    while ((r = err.read(buf)) != -1) {
                        eb.write(buf, 0, r);
                    }
                    errBody = eb.toString(StandardCharsets.UTF_8.name());
                }
            } catch (Exception ignored) {}
            throw new IllegalStateException("HTTP " + status + (errBody.isEmpty() ? "" : ": " + errBody));
        }

        try (InputStream is = conn.getInputStream();
             ByteArrayOutputStream buffer = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            int read;
            while ((read = is.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        } finally {
            conn.disconnect();
        }
    }

    private static void trimCacheIfNeeded(@NonNull File cacheDir) {
        File[] files = cacheDir.listFiles((dir, name) -> name.endsWith(".mp3"));
        if (files == null || files.length <= MAX_CACHE_FILES) {
            return;
        }
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        int toDelete = files.length - MAX_CACHE_FILES;
        for (int i = 0; i < toDelete; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    @NonNull
    private static String sha256Hex(@NonNull String input) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
