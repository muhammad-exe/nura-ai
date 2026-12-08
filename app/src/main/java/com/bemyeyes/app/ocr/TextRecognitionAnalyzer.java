package com.bemyeyes.app.ocr;

import android.media.Image;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.List;

/**
 * CameraX ImageAnalysis analyzer utilizing on-device Google ML Kit Text Recognition.
 * Includes throttling to conserve device thermals and battery,
 * and guarantees ImageProxy closure on all execution paths.
 */
public class TextRecognitionAnalyzer implements ImageAnalysis.Analyzer {

    private static final String TAG = "TextRecognitionAnalyzer";
    private static final long DEFAULT_THROTTLE_MS = 500L;

    public interface TextRecognitionListener {
        void onTextDetected(@NonNull String fullText, @NonNull List<Text.TextBlock> blocks);
        void onRecognitionError(@NonNull Exception e);
    }

    private final TextRecognizer textRecognizer;
    private final TextRecognitionListener listener;
    private final long throttleIntervalMs;

    private long lastAnalysisTimestamp = 0L;
    private volatile boolean isProcessing = false;

    public TextRecognitionAnalyzer(@NonNull TextRecognitionListener listener) {
        this(listener, DEFAULT_THROTTLE_MS);
    }

    public TextRecognitionAnalyzer(@NonNull TextRecognitionListener listener, long throttleIntervalMs) {
        this.listener = listener;
        this.throttleIntervalMs = throttleIntervalMs;
        this.textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    }

    @Override
    @OptIn(markerClass = ExperimentalGetImage.class)
    public void analyze(@NonNull ImageProxy imageProxy) {
        long currentTimestamp = SystemClock.elapsedRealtime();

        // Throttle frame processing rate or skip if previous inference is still running
        if (isProcessing || (currentTimestamp - lastAnalysisTimestamp < throttleIntervalMs)) {
            imageProxy.close();
            return;
        }

        Image mediaImage = imageProxy.getImage();
        if (mediaImage == null) {
            imageProxy.close();
            return;
        }

        isProcessing = true;
        lastAnalysisTimestamp = currentTimestamp;

        InputImage inputImage = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.getImageInfo().getRotationDegrees()
        );

        textRecognizer.process(inputImage)
                .addOnSuccessListener(visionText -> {
                    String recognizedText = visionText.getText();
                    List<Text.TextBlock> blocks = visionText.getTextBlocks();
                    if (recognizedText != null && !recognizedText.trim().isEmpty()) {
                        listener.onTextDetected(recognizedText, blocks);
                    } else {
                        listener.onTextDetected("", blocks);
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "ML Kit text recognition failed", e);
                    listener.onRecognitionError(e);
                })
                .addOnCompleteListener(task -> {
                    isProcessing = false;
                    imageProxy.close();
                });
    }

    /**
     * Closes the underlying ML Kit TextRecognizer.
     */
    public void close() {
        try {
            textRecognizer.close();
        } catch (Exception e) {
            Log.e(TAG, "Error closing TextRecognizer", e);
        }
    }
}
