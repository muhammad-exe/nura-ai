package com.bemyeyes.app.detection;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.label.ImageLabel;
import com.google.mlkit.vision.label.ImageLabeler;
import com.google.mlkit.vision.label.ImageLabeling;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.objects.DetectedObject;
import com.google.mlkit.vision.objects.ObjectDetection;
import com.google.mlkit.vision.objects.ObjectDetector;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Baseline Object Detection backend wrapping Google ML Kit Object Detection
 * and secondary Image Labeling crop classification for empirical comparative benchmarking.
 */
public class MlKitBaselineDetector implements ObjectDetectorBackend {

    private static final String TAG = "MlKitBaselineDetector";

    private final ObjectDetector objectDetector;
    private final ImageLabeler imageLabeler;
    private long lastInferenceLatencyMs = 0L;

    public MlKitBaselineDetector() {
        ObjectDetectorOptions detectorOptions = new ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .build();
        this.objectDetector = ObjectDetection.getClient(detectorOptions);

        ImageLabelerOptions labelerOptions = new ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.40f)
                .build();
        this.imageLabeler = ImageLabeling.getClient(labelerOptions);
    }

    @NonNull
    @Override
    public List<DetectedItem> detect(@NonNull Bitmap rawBitmap, int rotationDegrees) {
        long startNs = SystemClock.elapsedRealtimeNanos();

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

        InputImage inputImage = InputImage.fromBitmap(rotatedBitmap, 0);
        List<DetectedItem> result = new ArrayList<>();

        try {
            Task<List<DetectedObject>> task = objectDetector.process(inputImage);
            List<DetectedObject> objects = Tasks.await(task);

            for (DetectedObject obj : objects) {
                Rect box = obj.getBoundingBox();
                Rect clamped = clamp(box, width, height);
                if (clamped.width() < 20 || clamped.height() < 20) continue;

                String label = "Object";
                float confidence = 0.50f;

                try {
                    Bitmap crop = Bitmap.createBitmap(
                            rotatedBitmap,
                            clamped.left, clamped.top,
                            clamped.width(), clamped.height()
                    );
                    Task<List<ImageLabel>> labelTask = imageLabeler.process(InputImage.fromBitmap(crop, 0));
                    List<ImageLabel> labels = Tasks.await(labelTask);
                    if (labels != null && !labels.isEmpty()) {
                        label = labels.get(0).getText();
                        confidence = labels.get(0).getConfidence();
                    }
                    if (crop != null && !crop.isRecycled() && crop != rotatedBitmap) {
                        crop.recycle();
                    }
                } catch (Exception ignored) {}

                ObjectAnnouncementFilter.SpatialDirection dir =
                        ObjectAnnouncementFilter.determineSpatialDirection(clamped, width);

                result.add(new DetectedItem(clamped, label, confidence, dir, ColorClassifier.UNKNOWN, 1));
            }
        } catch (Exception e) {
            Log.e(TAG, "ML Kit baseline detection failed", e);
        } finally {
            if (recycledRotated && rotatedBitmap != null && !rotatedBitmap.isRecycled()) {
                rotatedBitmap.recycle();
            }
            lastInferenceLatencyMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L;
        }

        return result;
    }

    @NonNull
    @Override
    public String getModelName() {
        return "ML Kit Baseline (5-Class Proposal + Crop Labeling)";
    }

    @Override
    public long getLastInferenceLatencyMs() {
        return lastInferenceLatencyMs;
    }

    @Override
    public void close() {
        try {
            objectDetector.close();
            imageLabeler.close();
        } catch (Exception e) {
            Log.w(TAG, "Error closing ML Kit baseline", e);
        }
    }

    private Rect clamp(Rect rect, int maxWidth, int maxHeight) {
        int left = Math.max(0, Math.min(rect.left, maxWidth - 1));
        int top = Math.max(0, Math.min(rect.top, maxHeight - 1));
        int right = Math.max(left + 1, Math.min(rect.right, maxWidth));
        int bottom = Math.max(top + 1, Math.min(rect.bottom, maxHeight));
        return new Rect(left, top, right, bottom);
    }
}
