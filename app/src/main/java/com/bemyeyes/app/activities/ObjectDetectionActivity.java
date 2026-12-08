package com.bemyeyes.app.activities;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.Log;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.camera.CameraHelper;
import com.bemyeyes.app.detection.DetectedItem;
import com.bemyeyes.app.detection.ObjectAnnouncementFilter;
import com.bemyeyes.app.detection.ObjectDetectionAnalyzer;
import com.bemyeyes.app.detection.ObjectOverlayView;
import com.bemyeyes.app.detection.SceneSnapshot;
import com.bemyeyes.app.detection.SceneUnderstandingEngine;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.HistoryManager;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Button-Only Object Detection Activity for BeMyEyes.
 *
 * Implements:
 * 1. Screen button-only controls: Start/Stop Detection, Scan Scene, Repeat Description, Clear, Flashlight, Back.
 * 2. Complete removal of microphone and SpeechRecognizer.
 * 3. Initial Scene Description: Multi-frame accumulation followed by a single complete natural description.
 * 4. Quiet Monitoring: Silent on-device tracking without frame-by-frame repeating.
 * 5. Two-tap accessible button navigation with TalkBack compatibility.
 */
public class ObjectDetectionActivity extends AppCompatActivity
        implements ObjectDetectionAnalyzer.ObjectDetectionListener {

    private static final String TAG = "ObjectDetectionActivity";
    private static final int REQUEST_CODE_CAMERA_PERMISSION = 2002;

    private CameraHelper cameraHelper;
    private ObjectDetectionAnalyzer detectionAnalyzer;
    private TtsManager ttsManager;
    private SceneUnderstandingEngine sceneEngine;
    private AccessibleButtonHandler buttonHandler;

    private PreviewView previewView;
    private ObjectOverlayView overlayView;
    private TextView tvStatusBanner;
    private TextView tvSummary;
    private TextView tvObjectCount;
    private ImageButton btnBack;
    private ImageButton btnTorch;
    private MaterialButton btnScanAndTell;
    private MaterialButton btnToggleDetection;
    private MaterialButton btnRepeatDescription;
    private MaterialButton btnClear;

    private boolean isCameraRunning = false;
    private boolean isDetectionPaused = false;

    private String lastUrduDescription = "";
    private String lastRomanUrduDescription = "";
    private String lastEnglishDescription = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_object_detection);

        NavigationStackManager.getInstance().recordNavigation("ObjectDetectionActivity");

        initializeViews();
        initializeServices();
        setupListeners();

        if (CameraHelper.hasCameraPermission(this)) {
            startCameraAndAnalysis();
        } else {
            requestCameraPermission();
        }
    }

    private void initializeViews() {
        previewView = findViewById(R.id.previewViewDetection);
        overlayView = findViewById(R.id.overlayViewDetection);
        tvStatusBanner = findViewById(R.id.tvDetectionStatusBanner);
        tvSummary = findViewById(R.id.tvDetectedObjectsSummary);
        tvObjectCount = findViewById(R.id.tvObjectCount);
        btnBack = findViewById(R.id.btnDetectionBack);
        btnTorch = findViewById(R.id.btnDetectionTorch);
        btnScanAndTell = findViewById(R.id.btnScanAndTell);
        btnToggleDetection = findViewById(R.id.btnToggleDetection);
        btnRepeatDescription = findViewById(R.id.btnRepeatDescription);
        btnClear = findViewById(R.id.btnClearDetections);
    }

    private void initializeServices() {
        cameraHelper = new CameraHelper(this);
        detectionAnalyzer = new ObjectDetectionAnalyzer(this, this);
        ttsManager = new TtsManager(this);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);

        sceneEngine = new SceneUnderstandingEngine(new SceneUnderstandingEngine.SceneUnderstandingListener() {
            @Override
            public void onSceneDescriptionReady(@NonNull SceneSnapshot snapshot,
                                                 @NonNull String urduText,
                                                 @NonNull String romanUrduText,
                                                 @NonNull String englishText,
                                                 boolean isInitial) {
                runOnUiThread(() -> {
                    tvStatusBanner.setText("Detection active. Point camera at objects.");
                    String displaySummary = ttsManager.isUrduVoiceSupported() ? urduText : romanUrduText;
                    tvSummary.setText(displaySummary);

                    lastUrduDescription = urduText;
                    lastRomanUrduDescription = romanUrduText;
                    lastEnglishDescription = englishText;

                    HistoryManager.saveSceneScan(ObjectDetectionActivity.this,
                            englishText.isEmpty() ? displaySummary : englishText);

                    if (!isDetectionPaused) {
                        speakBilingualOrUrdu(urduText, romanUrduText, englishText, null);
                    }
                });
            }

            @Override
            public void onQueryAnswered(@NonNull SceneUnderstandingEngine.SceneAnswer answer) {
                runOnUiThread(() -> {
                    tvStatusBanner.setText("Answered: " + answer.getQueryType());
                    tvSummary.setText(ttsManager.isUrduVoiceSupported()
                            ? answer.getUrduResponse()
                            : answer.getRomanUrduResponse());

                    lastUrduDescription = answer.getUrduResponse();
                    lastRomanUrduDescription = answer.getRomanUrduResponse();
                    lastEnglishDescription = answer.getEnglishResponse();

                    if (!isDetectionPaused) {
                        speakBilingualOrUrdu(answer.getUrduResponse(),
                                answer.getRomanUrduResponse(),
                                answer.getEnglishResponse(),
                                null);
                    }
                });
            }

            @Override
            public void onStateChanged(@NonNull SceneUnderstandingEngine.State oldState,
                                       @NonNull SceneUnderstandingEngine.State newState) {
                runOnUiThread(() -> {
                    if (newState == SceneUnderstandingEngine.State.RESCANNING) {
                        tvStatusBanner.setText("Scanning surroundings…");
                    } else if (newState == SceneUnderstandingEngine.State.QUIET_MONITORING) {
                        tvStatusBanner.setText("Detection active. Point camera at objects.");
                    }
                });
            }
        });
    }

    private void setupListeners() {
        buttonHandler.attachButton(btnBack, "Back", "Wapas main menu par jayein", this::finish);

        buttonHandler.attachButton(btnTorch, "Flashlight", "Roshni on ya off karein", () -> {
            cameraHelper.toggleTorch();
            boolean on = cameraHelper.isTorchOn();
            String msg = on ? "Flashlight on." : "Flashlight off.";
            ttsManager.speak(msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });

        buttonHandler.attachButton(btnScanAndTell, "Scan Scene", "Aas paas ka jaiza lein aur tafseel sunein", () -> {
            ttsManager.stop();
            tvStatusBanner.setText("Scanning surroundings…");
            ttsManager.speak("Scanning surroundings.");
            sceneEngine.triggerRescan();
        });

        buttonHandler.attachButton(btnToggleDetection, "Start or Stop Detection", "Object detection rokein ya chalayein", () -> {
            isDetectionPaused = !isDetectionPaused;
            if (isDetectionPaused) {
                btnToggleDetection.setText("Start");
                tvStatusBanner.setText("Object detection stopped.");
                ttsManager.speak("Object detection roki gayi hai.");
                overlayView.clear();
            } else {
                btnToggleDetection.setText("Stop");
                tvStatusBanner.setText("Object detection started.");
                ttsManager.speak("Object detection shuru ho gayi hai.");
                sceneEngine.triggerRescan();
            }
        });

        buttonHandler.attachButton(btnRepeatDescription, "Repeat Description", "Pichli tafseel dobara sunein", () -> {
            if (!lastUrduDescription.isEmpty() || !lastRomanUrduDescription.isEmpty()) {
                speakBilingualOrUrdu(lastUrduDescription, lastRomanUrduDescription, lastEnglishDescription, null);
            } else {
                ttsManager.speak("No scene description available yet. Tap Scan Scene to describe.");
            }
        });

        buttonHandler.attachButton(btnClear, "Clear", "Screen saaf karein", () -> {
            ttsManager.stop();
            overlayView.clear();
            sceneEngine.reset();
            tvObjectCount.setText("0 objects");
            tvSummary.setText("Scene cleared. Point camera at surrounding area.");
            ttsManager.speak("Scene cleared.");
        });
    }

    private void speakBilingualOrUrdu(String urdu, String romanUrdu, String english, @Nullable Runnable onComplete) {
        if (ttsManager == null) return;
        if (ttsManager.isUrduVoiceSupported()) {
            ttsManager.speak(urdu, true, onComplete);
        } else {
            String combined = romanUrdu + ". " + english;
            ttsManager.speak(combined, true, onComplete);
        }
    }

    private void requestCameraPermission() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.CAMERA},
                REQUEST_CODE_CAMERA_PERMISSION
        );
    }

    private void startCameraAndAnalysis() {
        if (isCameraRunning) {
            return;
        }

        cameraHelper.startCamera(this, previewView, detectionAnalyzer, new CameraHelper.CameraCallback() {
            @Override
            public void onCameraReady() {
                isCameraRunning = true;
                tvStatusBanner.setText("Camera ready. Stabilizing scene…");
                ttsManager.speak("Object detection camera ready. Stabilizing surroundings.");
            }

            @Override
            public void onCameraError(@NonNull Throwable throwable) {
                isCameraRunning = false;
                Log.e(TAG, "Failed to start CameraX", throwable);
                tvStatusBanner.setText("Camera error: " + throwable.getMessage());
                ttsManager.speak("Camera start nahi ho saka: " + throwable.getMessage());
            }
        });
    }

    @Override
    public void onItemsDetected(@NonNull List<DetectedItem> items,
                                @NonNull List<String> ambientLabels,
                                int previewWidth,
                                int previewHeight,
                                int rotationDegrees) {
        if (isDetectionPaused) {
            return;
        }

        runOnUiThread(() -> {
            if (overlayView != null) {
                overlayView.setFrameDimensions(previewWidth, previewHeight, false);
                List<ObjectOverlayView.BoxItem> boxItems = new ArrayList<>();
                for (DetectedItem item : items) {
                    if (item.getBoundingBox() != null) {
                        boxItems.add(new ObjectOverlayView.BoxItem(
                                new RectF(item.getBoundingBox()),
                                item.getLabel(),
                                item.getDirection() != null ? item.getDirection().name() : ""
                        ));
                    }
                }
                overlayView.setObjects(boxItems);
            }

            int count = items.size();
            tvObjectCount.setText(count + (count == 1 ? " object" : " objects"));

            if (sceneEngine != null) {
                sceneEngine.onFrameAnalyzed(items, ambientLabels, previewWidth, previewHeight);
                if (sceneEngine.getCurrentState() == SceneUnderstandingEngine.State.QUIET_MONITORING) {
                    tvStatusBanner.setText(count + (count == 1 ? " object" : " objects") + " tracked silently.");
                }
            }
        });
    }

    @Override
    public void onDetectionError(@NonNull Exception e) {
        Log.e(TAG, "Object detection error received", e);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_CAMERA_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startCameraAndAnalysis();
            } else {
                tvStatusBanner.setText("Camera permission denied.");
                ttsManager.speak("Camera permission na milne ki wajah se Object Detection nahi chal sakti.");
                Toast.makeText(this, "Camera permission is required for Object Detection", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(true);
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        if (sceneEngine != null) {
            sceneEngine.registerAsActive();
        }
        if (CameraHelper.hasCameraPermission(this) && !isCameraRunning) {
            startCameraAndAnalysis();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        if (buttonHandler != null) {
            buttonHandler.reset();
        }
        if (sceneEngine != null) {
            sceneEngine.unregister();
        }
        if (isCameraRunning) {
            cameraHelper.stopCamera();
            isCameraRunning = false;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        if (cameraHelper != null) {
            cameraHelper.shutdown();
        }
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
        if (overlayView != null) {
            overlayView.clear();
        }
    }
}
