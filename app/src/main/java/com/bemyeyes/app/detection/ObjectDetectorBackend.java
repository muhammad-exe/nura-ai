package com.bemyeyes.app.detection;

import android.graphics.Bitmap;
import androidx.annotation.NonNull;

import java.util.List;

/**
 * Common abstraction for pluggable on-device object detection backends
 * (EfficientDet-Lite0, EfficientDet-Lite2, and ML Kit Baseline).
 */
public interface ObjectDetectorBackend {

    enum BackendType {
        EFFICIENTDET_LITE0,
        EFFICIENTDET_LITE2,
        MLKIT_BASELINE
    }

    @NonNull
    List<DetectedItem> detect(@NonNull Bitmap bitmap, int rotationDegrees);

    @NonNull
    String getModelName();

    long getLastInferenceLatencyMs();

    void close();
}
