package com.bemyeyes.app.detection;

import android.graphics.Rect;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Spatial reasoning, natural bilingual announcement formatting,
 * and repeat-suppression engine for Object Detection.
 * Generates natural Roman Urdu ("Aapke samne ek book hai") and English announcements,
 * supports configurable confidence thresholds, and provides intelligent camera positioning guidance.
 */
public class ObjectAnnouncementFilter {

    public static final long DEFAULT_COOLDOWN_MS = 3500L; // 3.5 seconds cooldown per object key
    public static final long DEFAULT_GUIDANCE_COOLDOWN_MS = 10000L; // 10 seconds between empty scene guidance prompts
    public static final float DEFAULT_MIN_CONFIDENCE = 0.50f;

    public enum SpatialDirection {
        LEFT("on your left", "Aapke baayen taraf", "left side par"),
        CENTER("in front of you", "Aapke samnay", "samne"),
        RIGHT("on your right", "Aapke daayen taraf", "right side par");

        private final String enDesc;
        private final String urDesc;
        private final String romanUrduLoc;

        SpatialDirection(String enDesc, String urDesc, String romanUrduLoc) {
            this.enDesc = enDesc;
            this.urDesc = urDesc;
            this.romanUrduLoc = romanUrduLoc;
        }

        public String getEnglishDescription() {
            return enDesc;
        }

        public String getUrduDescription() {
            return urDesc;
        }

        public String getRomanUrduLocation() {
            return romanUrduLoc;
        }
    }

    public interface Clock {
        long getElapsedTime();
    }

    private final long cooldownMs;
    private final long guidanceCooldownMs;
    private final Clock clock;
    private float minConfidence = DEFAULT_MIN_CONFIDENCE;

    private final Map<String, Long> lastAnnouncedTimestamps = new HashMap<>();
    private long lastGuidanceTimestamp = -1L;

    public ObjectAnnouncementFilter() {
        this(DEFAULT_COOLDOWN_MS, DEFAULT_GUIDANCE_COOLDOWN_MS, DEFAULT_MIN_CONFIDENCE, SystemClock::elapsedRealtime);
    }

    public ObjectAnnouncementFilter(long cooldownMs) {
        this(cooldownMs, DEFAULT_GUIDANCE_COOLDOWN_MS, DEFAULT_MIN_CONFIDENCE, SystemClock::elapsedRealtime);
    }

    public ObjectAnnouncementFilter(long cooldownMs, @NonNull Clock clock) {
        this(cooldownMs, DEFAULT_GUIDANCE_COOLDOWN_MS, DEFAULT_MIN_CONFIDENCE, clock);
    }

    public ObjectAnnouncementFilter(long cooldownMs,
                                    long guidanceCooldownMs,
                                    float minConfidence,
                                    @NonNull Clock clock) {
        this.cooldownMs = cooldownMs;
        this.guidanceCooldownMs = guidanceCooldownMs;
        this.minConfidence = minConfidence;
        this.clock = clock;
    }

    public void setMinConfidence(float minConfidence) {
        this.minConfidence = Math.max(0.0f, Math.min(1.0f, minConfidence));
    }

    public float getMinConfidence() {
        return minConfidence;
    }

    public boolean isConfidenceSufficient(float confidence) {
        return confidence >= minConfidence;
    }

    /**
     * Determines spatial direction based on bounding box horizontal coordinates and frame width.
     */
    @NonNull
    public static SpatialDirection determineSpatialDirection(int left, int right, int frameWidth) {
        if (frameWidth <= 0) {
            return SpatialDirection.CENTER;
        }

        int centerX = (left + right) / 2;
        float ratio = (float) centerX / (float) frameWidth;

        if (ratio < 0.35f) {
            return SpatialDirection.LEFT;
        } else if (ratio > 0.65f) {
            return SpatialDirection.RIGHT;
        } else {
            return SpatialDirection.CENTER;
        }
    }

    /**
     * Determines spatial direction of an object based on its horizontal bounding box center.
     */
    @NonNull
    public static SpatialDirection determineSpatialDirection(@NonNull Rect boundingBox, int frameWidth) {
        return determineSpatialDirection(boundingBox.left, boundingBox.right, frameWidth);
    }

    /**
     * Evaluates whether an object announcement should be voiced or suppressed due to cooldown.
     * If eligible, updates the cooldown timestamp.
     */
    public synchronized boolean shouldAnnounce(@NonNull String label, @NonNull SpatialDirection direction) {
        long now = clock.getElapsedTime();
        String key = (label + "_" + direction.name()).toLowerCase(Locale.ROOT);

        Long lastTime = lastAnnouncedTimestamps.get(key);
        if (lastTime == null || (now - lastTime >= cooldownMs)) {
            lastAnnouncedTimestamps.put(key, now);
            return true;
        }
        return false;
    }

    /**
     * Evaluates whether positioning guidance should be voiced when scene has no detected objects.
     */
    public synchronized boolean shouldProvideGuidance() {
        long now = clock.getElapsedTime();
        if (lastGuidanceTimestamp < 0 || (now - lastGuidanceTimestamp >= guidanceCooldownMs)) {
            lastGuidanceTimestamp = now;
            return true;
        }
        return false;
    }

    /**
     * Returns natural camera-positioning guidance text when no objects are in view.
     */
    @NonNull
    public static String getEmptyGuidanceAnnouncement() {
        return "Koyi cheez nazar nahi aa rahi. Camera ko thora peechay karein aur roshni check karein.";
    }

    /**
     * Maps common ML Kit / Vision labels to clean, natural Roman Urdu nouns.
     */
    @NonNull
    public static String mapToNaturalName(@Nullable String rawLabel) {
        if (rawLabel == null) return "cheez";
        String lower = rawLabel.trim().toLowerCase(Locale.ROOT);

        if (lower.contains("book") || lower.contains("novel") || lower.contains("publication")) {
            return "book";
        } else if (lower.contains("bottle") || lower.contains("water bottle") || lower.contains("drinkware")) {
            return "bottle";
        } else if (lower.contains("mobile") || lower.contains("phone") || lower.contains("cellular") || lower.contains("smartphone")) {
            return "mobile";
        } else if (lower.contains("cup") || lower.contains("mug") || lower.contains("coffeecup")) {
            return "cup";
        } else if (lower.contains("laptop") || lower.contains("computer") || lower.contains("notebook")) {
            return "laptop";
        } else if (lower.contains("chair") || lower.contains("seat")) {
            return "chair";
        } else if (lower.contains("table") || lower.contains("desk")) {
            return "table";
        } else if (lower.contains("pen") || lower.contains("pencil") || lower.contains("marker")) {
            return "pen";
        } else if (lower.contains("glasses") || lower.contains("sunglasses")) {
            return "glasses";
        } else if (lower.contains("clock") || lower.contains("watch")) {
            return "ghari";
        } else if (lower.contains("door")) {
            return "darwaza";
        } else if (lower.contains("bag") || lower.contains("backpack") || lower.contains("handbag")) {
            return "bag";
        } else if (lower.contains("person") || lower.contains("human") || lower.contains("man") || lower.contains("woman")) {
            return "person";
        } else if (lower.contains("television") || lower.contains("tv")) {
            return "TV";
        } else if (lower.contains("musical instrument") || lower.contains("instrument")) {
            return "musical instrument";
        } else if (lower.contains("jacket") || lower.contains("coat")) {
            return "jacket";
        } else if (lower.isEmpty() || lower.equals("unknown") || lower.equals("object")) {
            return "cheez";
        }

        return lower;
    }

    /**
     * Formats a natural conversational Roman Urdu announcement matching the exact specification:
     * - "Aapke samne ek book hai."
     * - "Aapke right side par ek bottle hai."
     * - "Aapke left side par ek mobile hai."
     */
    @NonNull
    public static String formatNaturalAnnouncement(@NonNull String label, @NonNull SpatialDirection direction) {
        String naturalName = mapToNaturalName(label);
        String loc = direction.getRomanUrduLocation();

        if (direction == SpatialDirection.CENTER) {
            return "Aapke " + loc + " ek " + naturalName + " hai.";
        } else {
            return "Aapke " + loc + " ek " + naturalName + " hai.";
        }
    }

    /**
     * Formats an accessible spoken announcement (legacy / bilingual format).
     */
    @NonNull
    public static String formatAnnouncement(@NonNull String label, @NonNull SpatialDirection direction) {
        String cleanLabel = label.trim();
        if (cleanLabel.isEmpty() || "unknown".equalsIgnoreCase(cleanLabel)) {
            cleanLabel = "Object";
        }
        return cleanLabel + " " + direction.getEnglishDescription() + ". (" + direction.getUrduDescription() + ")";
    }

    /**
     * Clears cooldown history (e.g. when user clears detection or changes camera orientation).
     */
    public synchronized void reset() {
        lastAnnouncedTimestamps.clear();
        lastGuidanceTimestamp = -1L;
    }
}
