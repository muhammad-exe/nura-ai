package com.bemyeyes.app.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Represents a single persisted history entry (scanned document or scene description).
 */
public class HistoryItem {

    public static final String TYPE_OCR = "OCR";
    public static final String TYPE_SCENE = "SCENE";

    @NonNull
    public final String id;
    @NonNull
    public final String type;
    @NonNull
    public final String title;
    @NonNull
    public final String content;
    @NonNull
    public final String preview;
    public final long timestampMs;
    public final int wordCount;
    @Nullable
    public final String pageNumber;

    public HistoryItem(@NonNull String id,
                       @NonNull String type,
                       @NonNull String title,
                       @NonNull String content,
                       @NonNull String preview,
                       long timestampMs,
                       int wordCount,
                       @Nullable String pageNumber) {
        this.id = id;
        this.type = type;
        this.title = title;
        this.content = content;
        this.preview = preview;
        this.timestampMs = timestampMs;
        this.wordCount = wordCount;
        this.pageNumber = pageNumber;
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("type", type);
        obj.put("title", title);
        obj.put("content", content);
        obj.put("preview", preview);
        obj.put("timestampMs", timestampMs);
        obj.put("wordCount", wordCount);
        if (pageNumber != null) {
            obj.put("pageNumber", pageNumber);
        }
        return obj;
    }

    @Nullable
    public static HistoryItem fromJson(@Nullable JSONObject obj) {
        if (obj == null) return null;
        String id = obj.optString("id", "");
        String content = obj.optString("content", "");
        if (id.isEmpty() || content.isEmpty()) return null;

        String type = obj.optString("type", TYPE_OCR);
        String title = obj.optString("title", "Saved Document");
        String preview = obj.optString("preview", "");
        long timestampMs = obj.optLong("timestampMs", 0L);
        int wordCount = obj.optInt("wordCount", 0);
        String pageNumber = obj.has("pageNumber") && !obj.isNull("pageNumber")
                ? obj.optString("pageNumber", null)
                : null;
        return new HistoryItem(id, type, title, content, preview, timestampMs, wordCount, pageNumber);
    }
}
