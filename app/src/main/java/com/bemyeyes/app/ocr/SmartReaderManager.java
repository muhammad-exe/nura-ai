package com.bemyeyes.app.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bemyeyes.app.camera.CameraHelper;
import com.bemyeyes.app.utils.HistoryManager;
import com.bemyeyes.app.voice.TtsManager;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * High-performance, voice-first Smart Reader Manager dedicated to English document and textbook reading.
 * Pure on-device processing via Google ML Kit Text Recognition (Latin) and geometric layout engine.
 *
 * Capabilities:
 * 1. Viewfinder guidance (distance, lighting, blur, glare).
 * 2. High-resolution document capture with rotation/perspective correction.
 * 3. Two-column and single-column textbook layout parsing.
 * 4. Verbatim English reading with paragraph navigation (next, previous, repeat, pause, resume).
 * 5. Layout ambiguity handling: prompts user when main-content separation is uncertain.
 * 6. Zero touch required: all controls operable via voice.
 */
public class SmartReaderManager implements AutoCloseable {

    private static final String TAG = "SmartReaderManager";

    public interface ReaderListener {
        void onGuidanceUpdated(@NonNull DocumentCaptureGuide.GuidanceResult guidance);
        void onContentExtracted(@NonNull String mainContent, @NonNull String fullPageContent, @Nullable String pageNumber, int wordCount, boolean isAmbiguous);
        void onReadingStateChanged(@NonNull ReadingState state, @NonNull String currentChunk, int chunkIndex, int totalChunks);
        void onError(@NonNull String errorMessage);
        void onScanTriggerRequested();
    }

    public enum ReadingState {
        IDLE,
        GUIDING,
        CAPTURING,
        ANALYZING,
        AWAITING_CHOICE,
        AWAITING_CONFIRMATION,
        READING_MAIN,
        READING_FULL,
        PAUSED,
        COMPLETED
    }

    private static volatile SmartReaderManager activeInstance;

    @Nullable
    public static SmartReaderManager getActiveInstance() {
        return activeInstance;
    }

    private final Context context;
    private final ReaderListener listener;
    private final TtsManager ttsManager;
    private final DocumentCaptureGuide captureGuide;

    private TextRecognizer mlKitRecognizer;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ReadingState currentState = ReadingState.IDLE;

    private String detectedPageNumber = null;
    private String extractedMainContent = "";
    private String extractedFullContent = "";
    private boolean isLayoutAmbiguous = false;

    private final List<String> readingChunks = new ArrayList<>();
    private final List<String> detectedHeadings = new ArrayList<>();
    private int headingCount = 0;
    private int paragraphCount = 0;
    private int currentChunkIndex = 0;
    private boolean isPaused = false;
    private File lastSavedImageFile = null;

    private int consecutiveStableFrames = 0;
    private static final int REQUIRED_STABLE_FRAMES = 3;

    // Multi-page session state: cross-page repeated running header/footer & duplicate page tracking
    private final Set<String> seenMarginCandidates = new HashSet<>();
    private final Set<String> repeatedMarginTexts = new HashSet<>();
    private final TextRepeatFilter pageRepeatFilter = new TextRepeatFilter();
    private int pagesScannedInSession = 0;
    private long lastCaptureStartMs = 0L;

    public SmartReaderManager(@NonNull Context context,
                              @NonNull TtsManager ttsManager,
                              @NonNull ReaderListener listener) {
        this.context = context.getApplicationContext();
        this.ttsManager = ttsManager;
        this.listener = listener;

        this.captureGuide = new DocumentCaptureGuide();

        try {
            this.mlKitRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Log.i(TAG, "ML Kit English TextRecognizer initialized.");
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize ML Kit text recognizer", e);
        }

        activeInstance = this;
    }

    @NonNull
    public ReadingState getCurrentState() {
        return currentState;
    }

    @Nullable
    public String getDetectedPageNumber() {
        return detectedPageNumber;
    }

    @NonNull
    public String getExtractedMainContent() {
        return extractedMainContent;
    }

    @NonNull
    public String getExtractedFullContent() {
        return extractedFullContent;
    }

    public boolean isLayoutAmbiguous() {
        return isLayoutAmbiguous;
    }

    @Nullable
    public File getLastSavedImageFile() {
        return lastSavedImageFile;
    }

    public int getCurrentChunkIndex() {
        return currentChunkIndex;
    }

    public int getTotalChunks() {
        return readingChunks.size();
    }

    /**
     * Voice command: "Scan page"
     */
    public void triggerScan() {
        if (listener != null) {
            mainHandler.post(listener::onScanTriggerRequested);
        }
    }

    /**
     * Resets guidance and multi-page session history.
     */
    public synchronized void clearSession() {
        stopReading();
        captureGuide.reset();
        seenMarginCandidates.clear();
        repeatedMarginTexts.clear();
        pageRepeatFilter.reset();
        pagesScannedInSession = 0;
        extractedMainContent = "";
        extractedFullContent = "";
        detectedPageNumber = null;
        detectedHeadings.clear();
        headingCount = 0;
        paragraphCount = 0;
    }

    /**
     * Evaluates a real-time upright viewfinder frame for positioning, blur, and lighting (Guidance Only).
     */
    public void evaluateLiveFrame(@Nullable Bitmap previewBitmap) {
        long t0 = SystemClock.elapsedRealtime();
        DocumentCaptureGuide.GuidanceResult guidance = captureGuide.evaluateFrame(previewBitmap);
        long dt = SystemClock.elapsedRealtime() - t0;
        if (dt > 25) {
            Log.d(TAG, "[PERF] Live guidance frame took " + dt + " ms");
        }
        if (listener != null) {
            mainHandler.post(() -> listener.onGuidanceUpdated(guidance));
        }
        // Guidance-only mode: Do NOT automatically capture, do NOT run OCR, do NOT auto-proceed to reading
    }

    /**
     * Processes a captured high-resolution still image.
     */
    public void processCapturedDocument(@NonNull Bitmap rawBitmap, int rotationDegrees) {
        setState(ReadingState.ANALYZING, "");
        lastCaptureStartMs = SystemClock.elapsedRealtime();

        new Thread(() -> {
            Bitmap rectifiedBitmap = null;
            Bitmap warpedBitmap = null;
            Bitmap enhancedBitmap = null;
            try {
                // 1. Rotation and bounded scaling
                rectifiedBitmap = DocumentPerspectiveWarper.rotateBitmap(rawBitmap, rotationDegrees);
                if (rawBitmap != rectifiedBitmap && !rawBitmap.isRecycled()) {
                    rawBitmap.recycle();
                }

                // 2. Post-capture quality check
                DocumentPerspectiveWarper.QualityCheckResult qc =
                        DocumentPerspectiveWarper.evaluateImageQuality(rectifiedBitmap);
                if (!qc.isAcceptable) {
                    Log.w(TAG, "Captured image rejected by quality check: " + qc.failureReasonRomanUrdu
                            + " (lum=" + qc.luminance + ", blur=" + qc.blurScore + ")");
                    if (!rectifiedBitmap.isRecycled()) {
                        rectifiedBitmap.recycle();
                    }
                    mainHandler.post(() -> {
                        setState(ReadingState.IDLE, "");
                        listener.onError(qc.failureReasonRomanUrdu);
                    });
                    return;
                }

                // 3. Detect 4 page corners on upright image and apply perspective correction
                DocumentCaptureGuide cornerDetector = new DocumentCaptureGuide();
                Point[] corners = cornerDetector.evaluateFrame(rectifiedBitmap).corners;
                warpedBitmap = DocumentPerspectiveWarper.warpPerspective(rectifiedBitmap, corners);
                if (warpedBitmap != rectifiedBitmap && !rectifiedBitmap.isRecycled()) {
                    rectifiedBitmap.recycle();
                }

                // 4. Gentle contrast and illumination enhancement
                enhancedBitmap = DocumentPerspectiveWarper.enhanceContrastAndExposure(warpedBitmap);
                if (enhancedBitmap != warpedBitmap && !warpedBitmap.isRecycled()) {
                    warpedBitmap.recycle();
                }

                // 5. Save document image locally
                saveCapturedImage(enhancedBitmap);

                // 6. Perform on-device English OCR & Deterministic Layout Classification
                performLayoutAndOcr(enhancedBitmap);

            } catch (Exception e) {
                Log.e(TAG, "Error processing document", e);
                if (enhancedBitmap != null && !enhancedBitmap.isRecycled()) {
                    enhancedBitmap.recycle();
                }
                mainHandler.post(() -> {
                    setState(ReadingState.IDLE, "");
                    listener.onError("Error analyzing document: " + e.getMessage());
                });
            }
        }).start();
    }

    private void performLayoutAndOcr(@NonNull Bitmap bitmap) {
        InputImage inputImage = InputImage.fromBitmap(bitmap, 0);

        if (mlKitRecognizer == null) {
            if (!bitmap.isRecycled()) bitmap.recycle();
            mainHandler.post(() -> listener.onError("OCR Engine is not initialized"));
            return;
        }

        final long ocrStartMs = SystemClock.elapsedRealtime();
        mlKitRecognizer.process(inputImage)
                .addOnSuccessListener(visionText -> {
                    long ocrMs = SystemClock.elapsedRealtime() - ocrStartMs;
                    Log.i(TAG, "[PERF] ML Kit OCR completed in " + ocrMs + " ms (total capture-to-OCR: "
                            + (SystemClock.elapsedRealtime() - lastCaptureStartMs) + " ms)");
                    new Thread(() -> parseMlKitAndLayout(visionText, bitmap)).start();
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "ML Kit text recognition failed", e);
                    if (!bitmap.isRecycled()) bitmap.recycle();
                    mainHandler.post(() -> {
                        setState(ReadingState.IDLE, "");
                        listener.onError("Text recognition failed: " + e.getMessage());
                    });
                });
    }

    private void parseMlKitAndLayout(@NonNull Text visionText, @NonNull Bitmap documentBitmap) {
        long layoutStartMs = SystemClock.elapsedRealtime();
        List<DocumentLayoutEngine.TextLine> lines = new ArrayList<>();
        StringBuilder rawOcrSb = new StringBuilder();

        for (Text.TextBlock block : visionText.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                Rect box = line.getBoundingBox();
                int l = box != null ? box.left : 0;
                int t = box != null ? box.top : 0;
                int r = box != null ? box.right : 10;
                int b = box != null ? box.bottom : 10;

                String text = line.getText();
                if (text != null && !text.trim().isEmpty()) {
                    rawOcrSb.append(text.trim()).append("\n");
                    lines.add(new DocumentLayoutEngine.TextLine(
                            text,
                            l, t, r, b,
                            line.getConfidence() > 0 ? line.getConfidence() : 0.85f
                    ));
                }
            }
        }

        int pageW = documentBitmap.getWidth();
        int pageH = documentBitmap.getHeight();
        if (!documentBitmap.isRecycled()) {
            documentBitmap.recycle();
        }

        // Deterministic geometric + semantic + cross-page layout analysis (NOT generative AI)
        DocumentLayoutEngine.DocumentLayout layout =
                DocumentLayoutEngine.analyzeLayout(lines, pageW, pageH, false, repeatedMarginTexts);

        // Update cross-page repeated header/footer tracking
        for (String marginCand : layout.marginCandidates) {
            if (!seenMarginCandidates.add(marginCand)) {
                repeatedMarginTexts.add(marginCand);
            }
        }
        pagesScannedInSession++;

        this.detectedPageNumber = layout.detectedPageNumber;
        this.extractedMainContent = layout.getMainReadingText();
        this.extractedFullContent = layout.getFullPageText();
        this.isLayoutAmbiguous = layout.isAmbiguous;

        this.detectedHeadings.clear();
        int hCount = 0;
        int pCount = 0;
        for (DocumentLayoutEngine.LayoutSection section : layout.sections) {
            if (section.type == DocumentLayoutEngine.BlockType.HEADING) {
                hCount++;
                detectedHeadings.add(section.text);
            } else if (section.type == DocumentLayoutEngine.BlockType.MAIN_PARAGRAPH
                    || section.type == DocumentLayoutEngine.BlockType.LIST_ITEM) {
                pCount++;
            }
        }
        this.headingCount = hCount;
        this.paragraphCount = pCount;

        long layoutMs = SystemClock.elapsedRealtime() - layoutStartMs;
        Log.i(TAG, "[PERF] Layout & main-content classification took " + layoutMs + " ms. "
                + "Headings=" + hCount + ", Paragraphs/Lists=" + pCount + ", PageNo=" + detectedPageNumber);

        saveDiagnosticReport(rawOcrSb.toString().trim(), layout);

        boolean isDuplicatePage = !extractedMainContent.isEmpty()
                && pagesScannedInSession > 1
                && !pageRepeatFilter.isSignificantlyNew(extractedMainContent);
        if (!extractedMainContent.isEmpty()) {
            pageRepeatFilter.recordSpokenText(extractedMainContent);
        }

        int wordCount = extractedMainContent.isEmpty() ? 0 : extractedMainContent.split("\\s+").length;

        if (!extractedMainContent.isEmpty() || !extractedFullContent.isEmpty()) {
            String firstHeading = detectedHeadings.isEmpty() ? null : detectedHeadings.get(0);
            HistoryManager.saveOcrDocument(context, extractedMainContent, extractedFullContent, detectedPageNumber, firstHeading);
        }

        mainHandler.post(() -> {
            listener.onContentExtracted(extractedMainContent, extractedFullContent, detectedPageNumber, wordCount, isLayoutAmbiguous);

            if (extractedMainContent.isEmpty() && extractedFullContent.isEmpty()) {
                ttsManager.speak("Safhay par parhne ke qabil English text nahi mila. Camera seedha rakh kar dobara capture karein.");
                setState(ReadingState.IDLE, "");
            } else if (isDuplicatePage) {
                setState(ReadingState.AWAITING_CONFIRMATION, "Duplicate page detected");
                ttsManager.speak("Yeh wohi safha lagta hai jo aap pehle scan kar chuke hain. Agar dobara parhna hai to Start Reading dabayein.");
            } else if (layout.hasUncertainContent) {
                setState(ReadingState.AWAITING_CONFIRMATION, "Uncertain OCR");
                ttsManager.speak("Tasweer kuch hisson mein saaf nahi hai. Behtar nateeje ke liye dobara capture karein, ya parhne ke liye Start Reading dabayein.");
            } else if (isLayoutAmbiguous) {
                setState(ReadingState.AWAITING_CHOICE, "Choice");
                ttsManager.speak("Safha scan ho gaya hai. Sirf ahem matan ke liye Read Main, ya poore safhay ke liye Read Full dabayein.");
            } else {
                setState(ReadingState.AWAITING_CONFIRMATION, "Awaiting confirmation");
                String prompt;
                if (headingCount > 0) {
                    prompt = String.format(Locale.getDefault(),
                            "Safha scan ho gaya hai. Is mein %d heading aur %d paragraphs hain. Parhne ke liye Start Reading dabayein.",
                            headingCount, paragraphCount);
                } else {
                    prompt = String.format(Locale.getDefault(),
                            "Safha scan ho gaya hai. Is mein %d paragraphs hain. Parhne ke liye Start Reading dabayein.",
                            paragraphCount);
                }
                ttsManager.speak(prompt);
            }
        });
    }

    private void saveDiagnosticReport(@NonNull String rawOcr, @NonNull DocumentLayoutEngine.DocumentLayout layout) {
        if (lastSavedImageFile == null) return;
        try {
            String baseName = lastSavedImageFile.getName().replace(".jpg", "_report.txt");
            File reportFile = new File(lastSavedImageFile.getParentFile(), baseName);
            StringBuilder sb = new StringBuilder();
            sb.append("=== CAPTURE IMAGE ===\n").append(lastSavedImageFile.getAbsolutePath()).append("\n\n");
            sb.append("=== RAW OCR OUTPUT ===\n").append(rawOcr).append("\n\n");
            sb.append("=== CLASSIFIED BLOCKS ===\n");
            for (DocumentLayoutEngine.LayoutSection s : layout.sections) {
                sb.append("[").append(s.type.name()).append(" | col=").append(s.column)
                        .append(" | main=").append(s.isMainContent()).append("] ")
                        .append(s.text).append("\n");
            }
            sb.append("\n=== FINAL MAIN CONTENT ONLY ===\n").append(layout.getMainReadingText()).append("\n");
            try (FileOutputStream fos = new FileOutputStream(reportFile)) {
                fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            Log.i(TAG, "Saved OCR diagnostic report to: " + reportFile.getAbsolutePath());
        } catch (IOException e) {
            Log.e(TAG, "Failed to save diagnostic report", e);
        }
    }

    /**
     * Voice confirmation to start reading after page analysis.
     */
    public synchronized void confirmStartReading() {
        if (currentState == ReadingState.AWAITING_CONFIRMATION || currentState == ReadingState.AWAITING_CHOICE) {
            startReadingMain();
        } else if (currentState == ReadingState.PAUSED) {
            resumeReading();
        }
    }

    /**
     * Voice command to reject/cancel reading.
     */
    public synchronized void rejectStartReading() {
        if (currentState == ReadingState.AWAITING_CONFIRMATION || currentState == ReadingState.AWAITING_CHOICE) {
            setState(ReadingState.IDLE, "");
            ttsManager.speak("Theek hai. Jab aap kahenge main parhunga.");
        }
    }

    /**
     * Voice command: "Read headings"
     */
    public synchronized void readHeadings() {
        if (detectedHeadings.isEmpty()) {
            ttsManager.speak("Is page par koi heading nahi mili.");
            return;
        }
        StringBuilder sb = new StringBuilder("Detected headings: ");
        for (int i = 0; i < detectedHeadings.size(); i++) {
            sb.append(i + 1).append(". ").append(detectedHeadings.get(i)).append(". ");
        }
        sb.append("Kya main poora page parhna shuru karoon?");
        ttsManager.speak(sb.toString());
    }

    /**
     * Voice command: "Read main content"
     */
    public synchronized void startReadingMain() {
        if (extractedMainContent == null || extractedMainContent.trim().isEmpty()) {
            ttsManager.speak("No main content identified. Reading full page.");
            startReadingFullPage();
            return;
        }

        prepareChunks(extractedMainContent);
        setState(ReadingState.READING_MAIN, "");
        playCurrentChunk();
    }

    /**
     * Voice command: "Read full page"
     */
    public synchronized void startReadingFullPage() {
        if (extractedFullContent == null || extractedFullContent.trim().isEmpty()) {
            ttsManager.speak("No text found on this page.");
            setState(ReadingState.IDLE, "");
            return;
        }

        prepareChunks(extractedFullContent);
        setState(ReadingState.READING_FULL, "");
        playCurrentChunk();
    }

    private void prepareChunks(@NonNull String text) {
        readingChunks.clear();
        currentChunkIndex = 0;
        isPaused = false;

        // Split by natural paragraph breaks (\n\n) to preserve textbook paragraph hierarchy
        String[] paragraphs = text.split("\n\n+");
        for (String p : paragraphs) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                readingChunks.add(trimmed);
            }
        }

        if (readingChunks.isEmpty() && !text.trim().isEmpty()) {
            readingChunks.add(text.trim());
        }
    }

    private void playCurrentChunk() {
        if (isPaused || currentChunkIndex >= readingChunks.size()) {
            if (currentChunkIndex >= readingChunks.size() && !readingChunks.isEmpty()) {
                setState(ReadingState.COMPLETED, "Reading completed.");
                ttsManager.speak("Reading completed.");
            }
            return;
        }

        String chunk = readingChunks.get(currentChunkIndex);
        listener.onReadingStateChanged(currentState, chunk, currentChunkIndex + 1, readingChunks.size());

        ttsManager.speak(chunk, true, () -> {
            mainHandler.post(() -> {
                if (!isPaused && (currentState == ReadingState.READING_MAIN || currentState == ReadingState.READING_FULL)) {
                    currentChunkIndex++;
                    playCurrentChunk();
                }
            });
        });
    }

    /**
     * Voice command: "Pause reading"
     */
    public synchronized void pauseReading() {
        if (currentState == ReadingState.READING_MAIN || currentState == ReadingState.READING_FULL) {
            isPaused = true;
            ttsManager.stop();
            setState(ReadingState.PAUSED, "Paused");
            ttsManager.speak("Reading paused.");
        }
    }

    /**
     * Voice command: "Resume reading"
     */
    public synchronized void resumeReading() {
        if (currentState == ReadingState.PAUSED) {
            isPaused = false;
            setState(ReadingState.READING_MAIN, "");
            playCurrentChunk();
        }
    }

    /**
     * Voice command: "Stop reading"
     */
    public synchronized void stopReading() {
        isPaused = false;
        currentChunkIndex = 0;
        ttsManager.stop();
        setState(ReadingState.IDLE, "");
    }

    /**
     * Voice command: "Repeat"
     */
    public synchronized void repeatCurrentChunk() {
        if (!readingChunks.isEmpty() && currentChunkIndex < readingChunks.size()) {
            isPaused = false;
            playCurrentChunk();
        }
    }

    /**
     * Voice command: "Next paragraph"
     */
    public synchronized void nextParagraph() {
        if (currentChunkIndex + 1 < readingChunks.size()) {
            currentChunkIndex++;
            isPaused = false;
            ttsManager.stop();
            playCurrentChunk();
        } else {
            ttsManager.speak("Already at the last paragraph.");
        }
    }

    /**
     * Voice command: "Previous paragraph"
     */
    public synchronized void previousParagraph() {
        if (currentChunkIndex > 0) {
            currentChunkIndex--;
            isPaused = false;
            ttsManager.stop();
            playCurrentChunk();
        } else {
            ttsManager.speak("Already at the first paragraph.");
        }
    }

    private void setState(@NonNull ReadingState newState, @NonNull String extra) {
        this.currentState = newState;
        mainHandler.post(() -> listener.onReadingStateChanged(newState, extra, currentChunkIndex + 1, readingChunks.size()));
    }

    private void saveCapturedImage(@NonNull Bitmap bitmap) {
        try {
            File docsDir = new File(context.getExternalFilesDir(null), "bemyeyes_docs");
            if (!docsDir.exists()) {
                docsDir.mkdirs();
            }
            String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
            File imageFile = new File(docsDir, "DOC_" + timeStamp + ".jpg");

            try (FileOutputStream fos = new FileOutputStream(imageFile)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos);
                fos.flush();
            }
            this.lastSavedImageFile = imageFile;
            Log.i(TAG, "Saved captured document image to: " + imageFile.getAbsolutePath());
        } catch (IOException e) {
            Log.e(TAG, "Failed to save captured document image", e);
        }
    }

    @Override
    public void close() {
        stopReading();
        if (mlKitRecognizer != null) {
            mlKitRecognizer.close();
            mlKitRecognizer = null;
        }
        if (activeInstance == this) {
            activeInstance = null;
        }
    }
}
