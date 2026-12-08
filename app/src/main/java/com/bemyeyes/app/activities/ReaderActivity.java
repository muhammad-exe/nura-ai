package com.bemyeyes.app.activities;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.camera.CameraHelper;
import com.bemyeyes.app.ocr.DocumentCaptureGuide;
import com.bemyeyes.app.ocr.DocumentPerspectiveWarper;
import com.bemyeyes.app.ocr.SmartReaderManager;
import com.bemyeyes.app.utils.AccessibleButtonHandler;
import com.bemyeyes.app.utils.NavigationStackManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.android.material.button.MaterialButton;

/**
 * Smart Reader Activity with High-Accuracy English OCR and Complete Touch Controls:
 * - Real-time camera positioning guidance (distance, angle, lighting, blur, tilt).
 * - Spoken instructions with cooldown.
 * - Deliberate manual Capture Page button.
 * - Accurate English OCR via ML Kit Latin + geometric layout parsing.
 * - Touch-controlled reading buttons: Read Main, Read Full, Pause, Resume, Repeat, Stop, Next, Previous.
 * - Fully accessible two-tap button interaction.
 */
public class ReaderActivity extends AppCompatActivity
        implements SmartReaderManager.ReaderListener, ImageAnalysis.Analyzer {

    private static final String TAG = "ReaderActivity";
    private static final int REQUEST_CODE_PERMISSIONS = 2001;

    private CameraHelper cameraHelper;
    private TtsManager ttsManager;
    private SmartReaderManager smartReaderManager;
    private AccessibleButtonHandler buttonHandler;

    private PreviewView previewView;
    private TextView tvStatusBanner;
    private TextView tvRecognizedText;
    private TextView tvTextWordCount;
    private TextView tvCardHeader;
    private ImageButton btnBack;
    private ImageButton btnTorch;

    private LinearLayout layoutPageConfirmation;
    private TextView tvPageConfirmationPrompt;
    private MaterialButton btnConfirmPage;
    private MaterialButton btnRejectPage;

    private MaterialButton btnCapturePage;
    private MaterialButton btnReadMain;
    private MaterialButton btnReadFull;
    private MaterialButton btnPauseResume;
    private MaterialButton btnRepeatChunk;
    private MaterialButton btnStopReading;
    private MaterialButton btnPrevParagraph;
    private MaterialButton btnNextParagraph;
    private MaterialButton btnClearText;

    private boolean isCameraRunning = false;
    private final DocumentCaptureGuide captureGuide = new DocumentCaptureGuide(3200L);
    private static final long LIVE_ANALYSIS_INTERVAL_MS = 250L;
    private long lastLiveAnalysisMs = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        NavigationStackManager.getInstance().recordNavigation("ReaderActivity");

        initializeViews();
        initializeServices();
        setupListeners();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCameraAndAnalysis();
        } else {
            requestPermissions();
        }
    }

    private void initializeViews() {
        previewView = findViewById(R.id.previewViewReader);
        tvStatusBanner = findViewById(R.id.tvReaderStatusBanner);
        tvRecognizedText = findViewById(R.id.tvRecognizedText);
        tvTextWordCount = findViewById(R.id.tvTextWordCount);
        tvCardHeader = findViewById(R.id.tvCardHeader);
        btnBack = findViewById(R.id.btnReaderBack);
        btnTorch = findViewById(R.id.btnReaderTorch);

        layoutPageConfirmation = findViewById(R.id.layoutPageConfirmation);
        tvPageConfirmationPrompt = findViewById(R.id.tvPageConfirmationPrompt);
        btnConfirmPage = findViewById(R.id.btnConfirmPage);
        btnRejectPage = findViewById(R.id.btnRejectPage);

        btnCapturePage = findViewById(R.id.btnCapturePage);
        btnReadMain = findViewById(R.id.btnReadMain);
        btnReadFull = findViewById(R.id.btnReadFull);
        btnPauseResume = findViewById(R.id.btnPauseResume);
        btnRepeatChunk = findViewById(R.id.btnRepeatChunk);
        btnStopReading = findViewById(R.id.btnStopReading);
        btnPrevParagraph = findViewById(R.id.btnPrevParagraph);
        btnNextParagraph = findViewById(R.id.btnNextParagraph);
        btnClearText = findViewById(R.id.btnClearText);
    }

    private void initializeServices() {
        cameraHelper = new CameraHelper(this);
        ttsManager = new TtsManager(this);
        smartReaderManager = new SmartReaderManager(this, ttsManager, this);
        buttonHandler = new AccessibleButtonHandler(this, ttsManager);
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

        buttonHandler.attachButton(btnCapturePage, "Capture Document", "Dastawez ki tasweer lein aur parhein", this::triggerPageCapture);

        buttonHandler.attachButton(btnReadMain, "Read Main", "Sirf ahem content parhein", () -> {
            layoutPageConfirmation.setVisibility(View.GONE);
            smartReaderManager.startReadingMain();
        });

        buttonHandler.attachButton(btnReadFull, "Read Full", "Pura safha parhein", () -> {
            layoutPageConfirmation.setVisibility(View.GONE);
            smartReaderManager.startReadingFullPage();
        });

        buttonHandler.attachButton(btnConfirmPage, "Start Reading", "Safha parhna shuru karein", () -> {
            layoutPageConfirmation.setVisibility(View.GONE);
            smartReaderManager.startReadingMain();
        });

        buttonHandler.attachButton(btnRejectPage, "Cancel or Read Full", "Cancel karein ya pura safha parhein", () -> {
            layoutPageConfirmation.setVisibility(View.GONE);
            if (smartReaderManager.getCurrentState() == SmartReaderManager.ReadingState.AWAITING_CHOICE) {
                smartReaderManager.startReadingFullPage();
            } else {
                smartReaderManager.rejectStartReading();
            }
        });

        buttonHandler.attachButton(btnPauseResume, "Pause or Resume", "Parhna rokein ya jari rakhein", () -> {
            if (smartReaderManager.getCurrentState() == SmartReaderManager.ReadingState.PAUSED) {
                smartReaderManager.resumeReading();
                btnPauseResume.setText("Pause");
            } else {
                smartReaderManager.pauseReading();
                btnPauseResume.setText("Resume");
            }
        });

        if (btnRepeatChunk != null) {
            buttonHandler.attachButton(btnRepeatChunk, "Repeat Paragraph", "Maujooda paragraph dobara sunein", () -> {
                smartReaderManager.repeatCurrentChunk();
            });
        }

        buttonHandler.attachButton(btnStopReading, "Stop Reading", "Parhna band karein", () -> {
            smartReaderManager.stopReading();
            tvCardHeader.setText("Reading Stopped");
            btnPauseResume.setText("Pause");
            ttsManager.speak("Reading stopped.");
        });

        if (btnPrevParagraph != null) {
            buttonHandler.attachButton(btnPrevParagraph, "Previous Paragraph", "Pichlay paragraph par jayein", () -> {
                smartReaderManager.previousParagraph();
            });
        }

        if (btnNextParagraph != null) {
            buttonHandler.attachButton(btnNextParagraph, "Next Paragraph", "Aglay paragraph par jayein", () -> {
                smartReaderManager.nextParagraph();
            });
        }

        buttonHandler.attachButton(btnClearText, "Clear Text", "Matan saaf karein", () -> {
            smartReaderManager.clearSession();
            layoutPageConfirmation.setVisibility(View.GONE);
            tvRecognizedText.setText("Position book in front of camera.");
            tvTextWordCount.setText("0 words");
            tvCardHeader.setText("Extracted Text");
            btnPauseResume.setText("Pause");
            ttsManager.speak("Text cleared.");
        });
    }

    private void requestPermissions() {
        ActivityCompat.requestPermissions(
                this,
                new String[]{Manifest.permission.CAMERA},
                REQUEST_CODE_PERMISSIONS
        );
    }

    private void startCameraAndAnalysis() {
        if (isCameraRunning) {
            return;
        }
        cameraHelper.startCamera(this, previewView, this, new CameraHelper.CameraCallback() {
            @Override
            public void onCameraReady() {
                isCameraRunning = true;
                tvStatusBanner.setText("Smart Reader ready. Position document in view.");
                ttsManager.speak("Smart Reader ready. Position your book or document in front of camera.");
            }

            @Override
            public void onCameraError(@NonNull Throwable throwable) {
                isCameraRunning = false;
                Log.e(TAG, "Failed to start camera", throwable);
                tvStatusBanner.setText("Camera error: " + throwable.getMessage());
                ttsManager.speak("Camera start nahi ho saka. Error: " + throwable.getMessage());
            }
        });
    }

    private void triggerPageCapture() {
        if (!isCameraRunning) {
            ttsManager.speak("Camera is not ready yet. Please wait.");
            return;
        }

        ttsManager.speak("Capturing document, hold steady.");
        tvStatusBanner.setText("Capturing high-resolution document image…");

        cameraHelper.captureStillImage(new CameraHelper.StillCaptureCallback() {
            @Override
            public void onCaptureSuccess(@NonNull Bitmap bitmap, int rotationDegrees) {
                runOnUiThread(() -> {
                    tvStatusBanner.setText("Analyzing English layout…");
                    smartReaderManager.processCapturedDocument(bitmap, rotationDegrees);
                });
            }

            @Override
            public void onCaptureError(@NonNull Throwable error) {
                Log.e(TAG, "Failed to capture still image", error);
                runOnUiThread(() -> {
                    tvStatusBanner.setText("Capture error: " + error.getMessage());
                    ttsManager.speak("Image capture failed. Please try again.");
                });
            }
        });
    }

    @Override
    public void onScanTriggerRequested() {
        // Guidance-only mode: Do NOT auto-trigger capture, OCR, or reading
    }

    @Override
    public void analyze(@NonNull ImageProxy imageProxy) {
        try {
            long now = SystemClock.elapsedRealtime();
            if ((now - lastLiveAnalysisMs >= LIVE_ANALYSIS_INTERVAL_MS)
                    && (smartReaderManager.getCurrentState() == SmartReaderManager.ReadingState.IDLE
                    || smartReaderManager.getCurrentState() == SmartReaderManager.ReadingState.GUIDING)) {
                lastLiveAnalysisMs = now;
                int rotationDegrees = imageProxy.getImageInfo().getRotationDegrees();
                Bitmap rawBitmap = imageProxy.toBitmap();
                Bitmap uprightBitmap = DocumentPerspectiveWarper.rotateBitmap(rawBitmap, rotationDegrees);
                if (uprightBitmap != rawBitmap && !rawBitmap.isRecycled()) {
                    rawBitmap.recycle();
                }
                smartReaderManager.evaluateLiveFrame(uprightBitmap);
                if (!uprightBitmap.isRecycled()) {
                    uprightBitmap.recycle();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in viewfinder frame analysis", e);
        } finally {
            imageProxy.close();
        }
    }

    @Override
    public void onGuidanceUpdated(@NonNull DocumentCaptureGuide.GuidanceResult guidance) {
        tvStatusBanner.setText(guidance.spokenRomanUrdu);
        if (ttsManager != null && ttsManager.isBusy()) {
            return;
        }
        if (captureGuide.shouldVoiceGuidance(guidance.status)) {
            ttsManager.speak(guidance.spokenRomanUrdu);
        }
    }

    @Override
    public void onContentExtracted(@NonNull String mainContent,
                                   @NonNull String fullPageContent,
                                   @Nullable String pageNumber,
                                   int wordCount,
                                   boolean isAmbiguous) {
        tvRecognizedText.setText(mainContent.isEmpty() ? fullPageContent : mainContent);
        tvTextWordCount.setText(wordCount + " words");
        String banner = (pageNumber != null ? ("Page " + pageNumber + " - ") : "") + wordCount + " words detected";
        tvStatusBanner.setText(banner);

        if (isAmbiguous) {
            tvPageConfirmationPrompt.setText("Multiple sections detected. Choose reading mode:");
            btnConfirmPage.setText("Read Main");
            btnRejectPage.setText("Read Full");
            layoutPageConfirmation.setVisibility(View.VISIBLE);
        } else {
            layoutPageConfirmation.setVisibility(View.GONE);
        }
    }

    @Override
    public void onReadingStateChanged(@NonNull SmartReaderManager.ReadingState state,
                                      @NonNull String currentChunk,
                                      int chunkIndex,
                                      int totalChunks) {
        switch (state) {
            case READING_MAIN:
                tvCardHeader.setText("Reading Main (" + chunkIndex + "/" + totalChunks + ")…");
                btnPauseResume.setText("Pause");
                break;
            case READING_FULL:
                tvCardHeader.setText("Reading Full (" + chunkIndex + "/" + totalChunks + ")…");
                btnPauseResume.setText("Pause");
                break;
            case PAUSED:
                tvCardHeader.setText("Reading Paused (" + chunkIndex + "/" + totalChunks + ")");
                btnPauseResume.setText("Resume");
                break;
            case COMPLETED:
                tvCardHeader.setText("Reading Completed");
                btnPauseResume.setText("Pause");
                break;
            case AWAITING_CHOICE:
                tvCardHeader.setText("Choose Reading Mode");
                break;
            case AWAITING_CONFIRMATION:
                tvCardHeader.setText("Awaiting Confirmation");
                tvPageConfirmationPrompt.setText("Page scanned. Confirm to start reading:");
                btnConfirmPage.setText("Start Reading (Haan)");
                btnRejectPage.setText("Cancel (Nahi)");
                layoutPageConfirmation.setVisibility(View.VISIBLE);
                break;
            default:
                break;
        }
    }

    @Override
    public void onError(@NonNull String errorMessage) {
        tvStatusBanner.setText(errorMessage);
        ttsManager.speak(errorMessage);
        Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                startCameraAndAnalysis();
            } else {
                tvStatusBanner.setText("Camera permission denied.");
                ttsManager.speak("Camera permission na milne ki wajah se Smart Reader nahi chal sakta.");
                Toast.makeText(this, "Camera permission is required for Smart Reader", Toast.LENGTH_LONG).show();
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
        if (isCameraRunning) {
            cameraHelper.stopCamera();
            isCameraRunning = false;
        }
        if (smartReaderManager != null) {
            smartReaderManager.stopReading();
        }
        if (ttsManager != null) {
            ttsManager.stop();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        com.bemyeyes.app.voice.WakeWordService.setForegroundActivityActive(false);
        if (cameraHelper != null) {
            cameraHelper.shutdown();
        }
        if (smartReaderManager != null) {
            smartReaderManager.close();
        }
        if (ttsManager != null) {
            ttsManager.shutdown();
        }
    }
}
