package com.bemyeyes.app.detection;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * CameraX ImageAnalysis analyzer providing high-accuracy, on-device Object Detection.
 * Utilizes a pluggable backend defaulting to EfficientDet-Lite2 INT8 with fallback/rollback
 * to EfficientDet-Lite0 and ML Kit baseline.
 *
 * Guarantees zero ambient/whole-image classification labels are injected into the detected-object pool.
 * Fully lifecycle-aware with thread-safe execution and reliable ImageProxy closure.
 */
public class ObjectDetectionAnalyzer implements ImageAnalysis.Analyzer {

    private static final String TAG = "ObjectDetectionAnalyzer";
    private static final long DEFAULT_THROTTLE_MS = 250L;

    public interface ObjectDetectionListener {
        void onItemsDetected(@NonNull List<DetectedItem> items,
                             @NonNull List<String> ambientLabels,
                             int previewWidth,
                             int previewHeight,
                             int rotationDegrees);

        void onDetectionError(@NonNull Exception e);
    }

    private final ObjectDetectionListener listener;
    private final long throttleIntervalMs;
    private final ExecutorService processingExecutor;

    private ObjectDetectorBackend detectorBackend;
    private long lastAnalysisTimestamp = 0L;
    private volatile boolean isProcessing = false;

    private long totalFramesProcessed = 0L;
    private long totalInferenceLatencyMs = 0L;

    public ObjectDetectionAnalyzer(@NonNull ObjectDetectionListener listener) {
        this(listener, DEFAULT_THROTTLE_MS, (listener instanceof Context) ? (Context) listener : null, ObjectDetectorBackend.BackendType.EFFICIENTDET_LITE2);
    }

    public ObjectDetectionAnalyzer(@NonNull ObjectDetectionListener listener,
                                   @Nullable Context context) {
        this(listener, DEFAULT_THROTTLE_MS, context, ObjectDetectorBackend.BackendType.EFFICIENTDET_LITE2);
    }

    public ObjectDetectionAnalyzer(@NonNull ObjectDetectionListener listener,
                                   long throttleIntervalMs,
                                   @Nullable Context context,
                                   @NonNull ObjectDetectorBackend.BackendType backendType) {
        this.listener = listener;
        this.throttleIntervalMs = throttleIntervalMs;
        this.processingExecutor = Executors.newSingleThreadExecutor();

        setBackend(context, backendType);
    }

    public synchronized void setBackend(@Nullable Context context, @NonNull ObjectDetectorBackend.BackendType backendType) {
        if (this.detectorBackend != null) {
            try {
                this.detectorBackend.close();
            } catch (Exception ignored) {}
            this.detectorBackend = null;
        }

        if (context != null) {
            try {
                if (backendType == ObjectDetectorBackend.BackendType.EFFICIENTDET_LITE2) {
                    this.detectorBackend = new TfLiteObjectDetector(
                            context,
                            TfLiteObjectDetector.ModelVariant.EFFICIENTDET_LITE2
                    );
                } else if (backendType == ObjectDetectorBackend.BackendType.EFFICIENTDET_LITE0) {
                    this.detectorBackend = new TfLiteObjectDetector(
                            context,
                            TfLiteObjectDetector.ModelVariant.EFFICIENTDET_LITE0
                    );
                } else {
                    this.detectorBackend = new MlKitBaselineDetector();
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed initializing requested backend; falling back to EfficientDet-Lite0", e);
                try {
                    this.detectorBackend = new TfLiteObjectDetector(
                            context,
                            TfLiteObjectDetector.ModelVariant.EFFICIENTDET_LITE0
                    );
                } catch (Exception ex) {
                    this.detectorBackend = new MlKitBaselineDetector();
                }
            }
        } else {
            this.detectorBackend = new MlKitBaselineDetector();
        }

        Log.i(TAG, "Active object detection backend set to: " + detectorBackend.getModelName());
    }

    @NonNull
    public ObjectDetectorBackend getDetectorBackend() {
        return detectorBackend;
    }

    public long getAverageInferenceLatencyMs() {
        return totalFramesProcessed == 0 ? 0 : totalInferenceLatencyMs / totalFramesProcessed;
    }

    @Override
    public void analyze(@NonNull ImageProxy imageProxy) {
        long currentTimestamp = SystemClock.elapsedRealtime();

        if (isProcessing || (currentTimestamp - lastAnalysisTimestamp < throttleIntervalMs)) {
            imageProxy.close();
            return;
        }

        isProcessing = true;
        lastAnalysisTimestamp = currentTimestamp;

        processingExecutor.execute(() -> {
            try {
                int rotationDegrees = imageProxy.getImageInfo().getRotationDegrees();
                int proxyWidth = imageProxy.getWidth();
                int proxyHeight = imageProxy.getHeight();

                int effectiveWidth = (rotationDegrees == 90 || rotationDegrees == 270) ? proxyHeight : proxyWidth;
                int effectiveHeight = (rotationDegrees == 90 || rotationDegrees == 270) ? proxyWidth : proxyHeight;

                Bitmap rawBitmap = imageProxy.toBitmap();
                if (rawBitmap == null) {
                    return;
                }

                long startT = SystemClock.elapsedRealtime();
                List<DetectedItem> items = detectorBackend.detect(rawBitmap, rotationDegrees);
                long latency = SystemClock.elapsedRealtime() - startT;

                totalFramesProcessed++;
                totalInferenceLatencyMs += latency;

                // Explicitly provide ZERO artificial ambient/scene classification labels
                // Spatially detected items are the ONLY items passed to the listener
                List<String> ambientLabels = Collections.emptyList();

                Log.d(TAG, "Detection completed in " + latency + " ms [" + detectorBackend.getModelName() + "]. Found: " + items.size());

                listener.onItemsDetected(items, ambientLabels, effectiveWidth, effectiveHeight, rotationDegrees);

            } catch (Exception e) {
                Log.e(TAG, "Error in ObjectDetectionAnalyzer frame processing", e);
                listener.onDetectionError(e);
            } finally {
                isProcessing = false;
                imageProxy.close();
            }
        });
    }

    public synchronized void close() {
        if (detectorBackend != null) {
            detectorBackend.close();
            detectorBackend = null;
        }
        if (processingExecutor != null && !processingExecutor.isShutdown()) {
            processingExecutor.shutdown();
        }
    }
}
