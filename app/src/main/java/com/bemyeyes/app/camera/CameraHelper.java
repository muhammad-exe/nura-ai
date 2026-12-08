package com.bemyeyes.app.camera;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraControl;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import android.graphics.Bitmap;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shared, lifecycle-aware CameraX controller for BeMyEyes.
 * Powers both Smart Reader (OCR) and Object Detection modules
 * while preventing concurrent camera locks, resource contention, and memory leaks.
 */
public class CameraHelper {

    private static final String TAG = "CameraHelper";

    public interface CameraCallback {
        void onCameraReady();
        void onCameraError(@NonNull Throwable throwable);
    }

    public interface StillCaptureCallback {
        void onCaptureSuccess(@NonNull Bitmap bitmap, int rotationDegrees);
        void onCaptureError(@NonNull Throwable error);
    }

    private final Context context;
    private final ExecutorService cameraExecutor;

    private ProcessCameraProvider cameraProvider;
    private Camera camera;
    private ImageAnalysis imageAnalysis;
    private ImageCapture imageCapture;
    private Preview preview;
    private boolean isTorchOn = false;

    public CameraHelper(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.cameraExecutor = Executors.newSingleThreadExecutor();
    }

    /**
     * Checks whether CAMERA permission has been granted.
     */
    public static boolean hasCameraPermission(@NonNull Context ctx) {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Binds CameraX Preview and ImageAnalysis to the given LifecycleOwner.
     */
    public void startCamera(@NonNull LifecycleOwner lifecycleOwner,
                            @NonNull PreviewView previewView,
                            @Nullable ImageAnalysis.Analyzer analyzer,
                            @Nullable CameraCallback callback) {
        ListenableFuture<ProcessCameraProvider> cameraProviderFuture =
                ProcessCameraProvider.getInstance(context);

        cameraProviderFuture.addListener(() -> {
            try {
                cameraProvider = cameraProviderFuture.get();

                // Unbind previous use-cases before rebinding
                cameraProvider.unbindAll();

                // Configure Preview use-case
                preview = new Preview.Builder()
                        .setTargetAspectRatio(androidx.camera.core.AspectRatio.RATIO_4_3)
                        .build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                // Configure Camera Selector (Back camera by default for accessibility scanning)
                CameraSelector cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA;

                // Configure ImageCapture use-case for high-resolution document and object capture
                imageCapture = new ImageCapture.Builder()
                        .setTargetAspectRatio(androidx.camera.core.AspectRatio.RATIO_4_3)
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build();

                if (analyzer != null) {
                    // Configure ImageAnalysis use-case with backpressure strategy and consistent aspect ratio
                    imageAnalysis = new ImageAnalysis.Builder()
                            .setTargetAspectRatio(androidx.camera.core.AspectRatio.RATIO_4_3)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                            .build();

                    imageAnalysis.setAnalyzer(cameraExecutor, analyzer);

                    camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageAnalysis,
                            imageCapture
                    );
                } else {
                    camera = cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageCapture
                    );
                }

                isTorchOn = false;
                Log.i(TAG, "CameraX successfully bound to lifecycle.");
                if (callback != null) {
                    callback.onCameraReady();
                }

            } catch (ExecutionException | InterruptedException | RuntimeException e) {
                Log.e(TAG, "CameraX initialization failed", e);
                if (callback != null) {
                    callback.onCameraError(e);
                }
            }
        }, ContextCompat.getMainExecutor(context));
    }

    /**
     * Toggles hardware torch / flashlight.
     */
    public void toggleTorch() {
        setTorch(!isTorchOn);
    }

    /**
     * Turns hardware torch ON or OFF.
     */
    public void setTorch(boolean enable) {
        if (camera != null && camera.getCameraInfo().hasFlashUnit()) {
            CameraControl control = camera.getCameraControl();
            control.enableTorch(enable);
            isTorchOn = enable;
            Log.i(TAG, "Torch state changed: " + enable);
        } else {
            Log.w(TAG, "Cannot change torch: camera unavailable or has no flash unit");
        }
    }

    public boolean isTorchOn() {
        return isTorchOn;
    }

    /**
     * Captures a high-resolution still image using CameraX ImageCapture.
     */
    public void captureStillImage(@NonNull StillCaptureCallback callback) {
        if (imageCapture == null) {
            callback.onCaptureError(new IllegalStateException("ImageCapture is not bound to lifecycle"));
            return;
        }

        imageCapture.takePicture(cameraExecutor, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(@NonNull ImageProxy imageProxy) {
                try {
                    Bitmap bitmap = imageProxy.toBitmap();
                    int rotation = imageProxy.getImageInfo().getRotationDegrees();
                    callback.onCaptureSuccess(bitmap, rotation);
                } catch (Exception e) {
                    Log.e(TAG, "Failed to decode captured image", e);
                    callback.onCaptureError(e);
                } finally {
                    imageProxy.close();
                }
            }

            @Override
            public void onError(@NonNull ImageCaptureException exception) {
                Log.e(TAG, "ImageCapture failed", exception);
                callback.onCaptureError(exception);
            }
        });
    }

    /**
     * Unbinds all CameraX use cases.
     */
    public void stopCamera() {
        if (cameraProvider != null) {
            try {
                cameraProvider.unbindAll();
            } catch (Exception e) {
                Log.e(TAG, "Error unbinding CameraProvider", e);
            }
        }
        isTorchOn = false;
    }

    /**
     * Shuts down background analysis executor and unbinds camera.
     */
    public void shutdown() {
        stopCamera();
        if (!cameraExecutor.isShutdown()) {
            cameraExecutor.shutdown();
        }
    }
}
