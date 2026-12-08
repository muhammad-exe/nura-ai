package com.bemyeyes.app.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Local JSON-backed persistence for Smart Reader documents and Object Detection scene scans.
 * Stores up to MAX_ITEMS entries sorted newest-first in SharedPreferences.
 */
public final class HistoryManager {

    private static final String TAG = "HistoryManager";
    private static final String PREFS_NAME = "bemyeyes_history_prefs";
    private static final String KEY_ITEMS = "history_items_json";
    private static final int MAX_ITEMS = 100;
    private static final long SCENE_DEDUP_WINDOW_MS = 15_000L;

    private static final Object LOCK = new Object();

    private HistoryManager() {}

    public static void saveOcrDocument(@NonNull Context context,
                                       @Nullable String mainContent,
                                       @Nullable String fullContent,
                                       @Nullable String pageNumber,
                                       @Nullable String firstHeading) {
        String text = !TextUtils.isEmpty(mainContent) && !mainContent.trim().isEmpty()
                ? mainContent.trim()
                : (fullContent != null ? fullContent.trim() : "");
        if (text.isEmpty()) {
            return;
        }

        String title = buildOcrTitle(text, pageNumber, firstHeading);
        String preview = buildPreview(text);
        int words = text.split("\\s+").length;

        synchronized (LOCK) {
            List<HistoryItem> items = loadLocked(context);
            if (!items.isEmpty()) {
                HistoryItem latest = items.get(0);
                if (HistoryItem.TYPE_OCR.equals(latest.type) && latest.content.equals(text)) {
                    return;
                }
            }
            HistoryItem item = new HistoryItem(
                    UUID.randomUUID().toString(),
                    HistoryItem.TYPE_OCR,
                    title,
                    text,
                    preview,
                    System.currentTimeMillis(),
                    words,
                    pageNumber
            );
            items.add(0, item);
            trimAndSaveLocked(context, items);
        }
    }

    public static void saveSceneScan(@NonNull Context context, @Nullable String description) {
        if (description == null || description.trim().isEmpty()) {
            return;
        }
        String clean = description.trim();
        String preview = buildPreview(clean);
        int words = clean.split("\\s+").length;
        long now = System.currentTimeMillis();

        synchronized (LOCK) {
            List<HistoryItem> items = loadLocked(context);
            if (!items.isEmpty()) {
                HistoryItem latest = items.get(0);
                if (HistoryItem.TYPE_SCENE.equals(latest.type)
                        && latest.content.equals(clean)
                        && (now - latest.timestampMs) < SCENE_DEDUP_WINDOW_MS) {
                    return;
                }
            }
            HistoryItem item = new HistoryItem(
                    UUID.randomUUID().toString(),
                    HistoryItem.TYPE_SCENE,
                    "Scene Scan",
                    clean,
                    preview,
                    now,
                    words,
                    null
            );
            items.add(0, item);
            trimAndSaveLocked(context, items);
        }
    }

    @NonNull
    public static List<HistoryItem> getAllItems(@NonNull Context context) {
        synchronized (LOCK) {
            return loadLocked(context);
        }
    }

    @NonNull
    public static List<HistoryItem> searchItems(@NonNull Context context,
                                                @Nullable String query,
                                                @Nullable String typeFilter) {
        List<HistoryItem> all = getAllItems(context);
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        boolean hasTypeFilter = typeFilter != null && !typeFilter.isEmpty() && !"ALL".equals(typeFilter);

        if (normalizedQuery.isEmpty() && !hasTypeFilter) {
            return all;
        }

        List<HistoryItem> filtered = new ArrayList<>();
        for (HistoryItem item : all) {
            if (hasTypeFilter && !typeFilter.equals(item.type)) {
                continue;
            }
            if (!normalizedQuery.isEmpty()) {
                boolean matchesTitle = item.title.toLowerCase(Locale.ROOT).contains(normalizedQuery);
                boolean matchesContent = item.content.toLowerCase(Locale.ROOT).contains(normalizedQuery);
                if (!matchesTitle && !matchesContent) {
                    continue;
                }
            }
            filtered.add(item);
        }
        return filtered;
    }

    public static boolean deleteItem(@NonNull Context context, @NonNull String id) {
        synchronized (LOCK) {
            List<HistoryItem> items = loadLocked(context);
            boolean removed = false;
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).id.equals(id)) {
                    items.remove(i);
                    removed = true;
                    break;
                }
            }
            if (removed) {
                trimAndSaveLocked(context, items);
            }
            return removed;
        }
    }

    public static void clearAll(@NonNull Context context) {
        synchronized (LOCK) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().remove(KEY_ITEMS).apply();
        }
    }

    @NonNull
    private static List<HistoryItem> loadLocked(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_ITEMS, "[]");
        List<HistoryItem> items = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                HistoryItem item = HistoryItem.fromJson(array.optJSONObject(i));
                if (item != null) {
                    items.add(item);
                }
            }
        } catch (JSONException e) {
            Log.w(TAG, "Failed to parse history JSON", e);
        }
        return items;
    }

    private static void trimAndSaveLocked(@NonNull Context context, @NonNull List<HistoryItem> items) {
        while (items.size() > MAX_ITEMS) {
            items.remove(items.size() - 1);
        }
        JSONArray array = new JSONArray();
        for (HistoryItem item : items) {
            try {
                array.put(item.toJson());
            } catch (JSONException e) {
                Log.w(TAG, "Failed to serialize history item", e);
            }
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply();
    }

    @NonNull
    private static String buildOcrTitle(@NonNull String text,
                                        @Nullable String pageNumber,
                                        @Nullable String firstHeading) {
        if (firstHeading != null && !firstHeading.trim().isEmpty()) {
            String cleanHeading = firstHeading.trim();
            if (cleanHeading.length() > 48) {
                cleanHeading = cleanHeading.substring(0, 45).trim() + "…";
            }
            if (pageNumber != null && !pageNumber.trim().isEmpty()) {
                return "Page " + pageNumber.trim() + " • " + cleanHeading;
            }
            return cleanHeading;
        }
        if (pageNumber != null && !pageNumber.trim().isEmpty()) {
            return "Scanned Page " + pageNumber.trim();
        }
        String firstLine = text.split("\\r?\\n")[0].trim();
        if (firstLine.length() > 44) {
            return firstLine.substring(0, 41).trim() + "…";
        }
        return firstLine.isEmpty() ? "Scanned Document" : firstLine;
    }

    @NonNull
    private static String buildPreview(@NonNull String text) {
        String singleLine = text.replaceAll("\\s+", " ").trim();
        if (singleLine.length() <= 130) {
            return singleLine;
        }
        return singleLine.substring(0, 127).trim() + "…";
    }
}
