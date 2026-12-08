package com.bemyeyes.app.detection;

import android.graphics.Rect;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Encapsulates a detected object region, semantic label, confidence,
 * spatial direction, dominant color, and multi-frame temporal persistence.
 */
public class DetectedItem {

    private final Rect boundingBox;
    private final String label;
    private final float confidence;
    private final ObjectAnnouncementFilter.SpatialDirection direction;
    private final ColorClassifier.ColorResult dominantColor;
    private int persistenceCount;

    public DetectedItem(@NonNull Rect boundingBox,
                        @NonNull String label,
                        float confidence,
                        @NonNull ObjectAnnouncementFilter.SpatialDirection direction) {
        this(boundingBox, label, confidence, direction, ColorClassifier.UNKNOWN, 1);
    }

    public DetectedItem(@NonNull Rect boundingBox,
                        @NonNull String label,
                        float confidence,
                        @NonNull ObjectAnnouncementFilter.SpatialDirection direction,
                        @Nullable ColorClassifier.ColorResult dominantColor,
                        int persistenceCount) {
        this.boundingBox = boundingBox;
        this.label = label;
        this.confidence = confidence;
        this.direction = direction;
        this.dominantColor = (dominantColor != null) ? dominantColor : ColorClassifier.UNKNOWN;
        this.persistenceCount = Math.max(1, persistenceCount);
    }

    @NonNull
    public Rect getBoundingBox() {
        return boundingBox;
    }

    @NonNull
    public String getLabel() {
        return label;
    }

    public float getConfidence() {
        return confidence;
    }

    @NonNull
    public ObjectAnnouncementFilter.SpatialDirection getDirection() {
        return direction;
    }

    @NonNull
    public ColorClassifier.ColorResult getDominantColor() {
        return dominantColor;
    }

    public int getPersistenceCount() {
        return persistenceCount;
    }

    public void incrementPersistence() {
        this.persistenceCount++;
    }

    public void setPersistenceCount(int count) {
        this.persistenceCount = count;
    }

    /**
     * Calculates normalized distance of bounding box center from the frame center (0.0 to 1.0+).
     */
    public double getCenterFocalDistance(int frameWidth, int frameHeight) {
        if (frameWidth <= 0 || frameHeight <= 0) return 1.0;
        float boxCenterX = boundingBox.centerX();
        float boxCenterY = boundingBox.centerY();

        float normX = (boxCenterX / frameWidth) - 0.5f;
        float normY = (boxCenterY / frameHeight) - 0.5f;

        return Math.sqrt(normX * normX + normY * normY);
    }

    @Override
    public String toString() {
        return "DetectedItem{" +
                "label='" + label + '\'' +
                ", confidence=" + confidence +
                ", direction=" + direction +
                ", color=" + dominantColor +
                ", persistence=" + persistenceCount +
                ", box=" + boundingBox +
                '}';
    }
}
