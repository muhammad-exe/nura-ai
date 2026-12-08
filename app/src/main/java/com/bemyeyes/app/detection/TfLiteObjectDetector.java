package com.bemyeyes.app.detection;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.tensorflow.lite.support.image.TensorImage;
import org.tensorflow.lite.support.label.Category;
import org.tensorflow.lite.task.core.BaseOptions;
import org.tensorflow.lite.task.vision.detector.Detection;
import org.tensorflow.lite.task.vision.detector.ObjectDetector;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * On-device Object Detection backend utilizing Google TensorFlow Lite Task Vision
 * with INT8 quantized EfficientDet-Lite models running multi-threaded CPU inference.
 *
 * Supports both:
 * - EfficientDet-Lite0 INT8 (320x320 baseline)
 * - EfficientDet-Lite2 INT8 (448x448 high-accuracy candidate)
 */
public class TfLiteObjectDetector implements ObjectDetectorBackend {

    private static final String TAG = "TfLiteObjectDetector";

    public enum ModelVariant {
        EFFICIENTDET_LITE0(
                "models/detection/efficientdet_lite0.tflite",
                "EfficientDet-Lite0 INT8",
                320
        ),
        EFFICIENTDET_LITE2(
                "models/detection/efficientdet_lite2.tflite",
                "EfficientDet-Lite2 INT8",
                448
        );

        private final String assetPath;
        private final String displayName;
        private final int inputSize;

        ModelVariant(String assetPath, String displayName, int inputSize) {
            this.assetPath = assetPath;
            this.displayName = displayName;
            this.inputSize = inputSize;
        }

        public String getAssetPath() {
            return assetPath;
        }

        public String getDisplayName() {
            return displayName;
        }

        public int getInputSize() {
            return inputSize;
        }
    }

    private final Context context;
    private final ModelVariant variant;
    private float scoreThreshold;
    private final int maxResults;

    private ObjectDetector detector;
    private long lastInferenceLatencyMs = 0L;
    private boolean isInitialized = false;

    public TfLiteObjectDetector(@NonNull Context context, @NonNull ModelVariant variant) {
        this(context, variant, 0.45f, 6);
    }

    public TfLiteObjectDetector(@NonNull Context context,
                                @NonNull ModelVariant variant,
                                float scoreThreshold,
                                int maxResults) {
        this.context = context.getApplicationContext();
        this.variant = variant;
        this.scoreThreshold = scoreThreshold;
        this.maxResults = maxResults;
        initialize();
    }

    public synchronized void setScoreThreshold(float threshold) {
        if (threshold > 0f && threshold < 1f && threshold != this.scoreThreshold) {
            this.scoreThreshold = threshold;
            initialize();
        }
    }

    public float getScoreThreshold() {
        return scoreThreshold;
    }

    public ModelVariant getVariant() {
        return variant;
    }

    private synchronized void initialize() {
        if (detector != null) {
            try {
                detector.close();
            } catch (Exception ignored) {}
            detector = null;
        }

        try {
            BaseOptions baseOptions = BaseOptions.builder()
                    .setNumThreads(4) // Optimal 4-thread execution for MediaTek Helio G90 ARM64
                    .build();

            ObjectDetector.ObjectDetectorOptions options = ObjectDetector.ObjectDetectorOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setMaxResults(maxResults)
                    .setScoreThreshold(scoreThreshold)
                    .build();

            detector = ObjectDetector.createFromFileAndOptions(
                    context,
                    variant.getAssetPath(),
                    options
            );
            isInitialized = true;
            Log.i(TAG, "Initialized " + variant.getDisplayName() + " (threshold: " + scoreThreshold + ") from " + variant.getAssetPath());
        } catch (IOException e) {
            Log.e(TAG, "Failed to initialize " + variant.getDisplayName(), e);
            isInitialized = false;
        }
    }

    @NonNull
    @Override
    public synchronized List<DetectedItem> detect(@NonNull Bitmap rawBitmap, int rotationDegrees) {
        if (!isInitialized || detector == null) {
            return Collections.emptyList();
        }

        long startNs = SystemClock.elapsedRealtimeNanos();

        // 1. Apply camera sensor rotation if necessary
        Bitmap rotatedBitmap = rawBitmap;
        boolean recycledRotated = false;
        if (rotationDegrees != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            rotatedBitmap = Bitmap.createBitmap(
                    rawBitmap, 0, 0,
                    rawBitmap.getWidth(), rawBitmap.getHeight(),
                    matrix, true
            );
            recycledRotated = (rotatedBitmap != rawBitmap);
        }

        int width = rotatedBitmap.getWidth();
        int height = rotatedBitmap.getHeight();

        TensorImage tensorImage = TensorImage.fromBitmap(rotatedBitmap);
        List<Detection> rawDetections = detector.detect(tensorImage);

        lastInferenceLatencyMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L;

        List<DetectedItem> detectedItems = new ArrayList<>();

        for (Detection detection : rawDetections) {
            if (detection.getCategories().isEmpty()) continue;

            Category topCategory = detection.getCategories().get(0);
            String rawLabel = topCategory.getLabel();
            float score = topCategory.getScore();

            if (score < scoreThreshold) continue;

            RectF boxF = detection.getBoundingBox();
            Rect clampedRect = clampRect(boxF, width, height);

            if (clampedRect.width() < 15 || clampedRect.height() < 15) {
                continue;
            }

            // Map COCO label to domain nouns
            String cleanLabel = mapCocoToDomain(rawLabel);

            // Compute spatial direction (Center, Right, Left)
            ObjectAnnouncementFilter.SpatialDirection direction =
                    ObjectAnnouncementFilter.determineSpatialDirection(clampedRect, width);

            // Extract dominant color from crop
            ColorClassifier.ColorResult dominantColor = ColorClassifier.UNKNOWN;
            try {
                Bitmap crop = Bitmap.createBitmap(
                        rotatedBitmap,
                        clampedRect.left,
                        clampedRect.top,
                        clampedRect.width(),
                        clampedRect.height()
                );
                dominantColor = ColorClassifier.classifyCrop(crop);
                if (crop != null && !crop.isRecycled() && crop != rotatedBitmap) {
                    crop.recycle();
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed color extraction on crop", e);
            }

            detectedItems.add(new DetectedItem(
                    clampedRect,
                    cleanLabel,
                    score,
                    direction,
                    dominantColor,
                    1
            ));
        }

        if (recycledRotated && rotatedBitmap != null && !rotatedBitmap.isRecycled()) {
            rotatedBitmap.recycle();
        }

        return detectedItems;
    }

    @NonNull
    @Override
    public String getModelName() {
        return variant.getDisplayName();
    }

    @Override
    public long getLastInferenceLatencyMs() {
        return lastInferenceLatencyMs;
    }

    @Override
    public synchronized void close() {
        if (detector != null) {
            try {
                detector.close();
            } catch (Exception e) {
                Log.w(TAG, "Error closing ObjectDetector", e);
            }
            detector = null;
        }
        isInitialized = false;
    }

    private Rect clampRect(@NonNull RectF rectF, int maxWidth, int maxHeight) {
        int left = Math.max(0, Math.min((int) rectF.left, maxWidth - 1));
        int top = Math.max(0, Math.min((int) rectF.top, maxHeight - 1));
        int right = Math.max(left + 1, Math.min((int) rectF.right, maxWidth));
        int bottom = Math.max(top + 1, Math.min((int) rectF.bottom, maxHeight));
        return new Rect(left, top, right, bottom);
    }

    /**
     * Maps COCO dataset labels directly to everyday human/accessible terminology.
     */
    @NonNull
    public static String mapCocoToDomain(@Nullable String cocoLabel) {
        if (cocoLabel == null) return "Object";
        String lower = cocoLabel.trim().toLowerCase(Locale.ROOT);

        switch (lower) {
            case "cell phone":
                return "Mobile phone";
            case "dining table":
                return "Table";
            case "couch":
                return "Sofa";
            case "potted plant":
                return "Plant";
            case "tv":
                return "Television";
            case "wine glass":
                return "Glass";
            case "backpack":
                return "Backpack";
            case "handbag":
                return "Bag";
            case "suitcase":
                return "Suitcase";
            default:
                if (lower.length() > 1) {
                    return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
                }
                return lower;
        }
    }
}
