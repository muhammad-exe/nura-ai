package com.bemyeyes.app.ocr;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;

/**
 * Intelligent Document Capture Guidance Engine for blind and visually impaired users.
 *
 * Analyzes upright CameraX preview frames in real-time using lightweight downscaled
 * luminance, gradient, motion, and boundary-strip analysis:
 * 1. Illumination (low light & specular glare)
 * 2. Camera motion / frame-to-frame stability
 * 3. Focus / blur (Laplacian energy)
 * 4. Page visibility, 4-corner geometry, and clipped-edge detection
 * 5. Physically validated X/Y direction mapping with dead zones & hysteresis
 * 6. Consecutive-frame stability gate before announcing "Page ready hai. Capture button dabayein."
 */
public class DocumentCaptureGuide {

    public static final float MIN_BLUR_THRESHOLD = 10.0f;
    public static final float MIN_LUMINANCE = 45.0f;
    public static final float MAX_GLARE_RATIO = 0.20f;
    public static final float MAX_SKEW_RATIO = 0.22f;
    public static final float MAX_MOTION_DIFF = 14.0f;
    public static final int REQUIRED_STABLE_FRAMES = 3;

    private static final int WORK_MAX_DIM = 160;

    public enum GuidanceStatus {
        PAGE_READY,
        ALIGNED_STABILIZING,
        NO_PAGE_DETECTED,
        TOO_DARK,
        GLARE_DETECTED,
        UNSTABLE_MOTION,
        BLURRY,
        EDGE_CLIPPED_LEFT,
        EDGE_CLIPPED_RIGHT,
        EDGE_CLIPPED_TOP,
        EDGE_CLIPPED_BOTTOM,
        TOO_CLOSE,
        TOO_FAR,
        MOVE_LEFT,
        MOVE_RIGHT,
        MOVE_UP,
        MOVE_DOWN,
        PAGE_TILTED
    }

    public static class GuidanceResult {
        public final GuidanceStatus status;
        public final boolean isAcceptable;
        public final boolean isReadyToCapture;
        public final float luminance;
        public final float blurScore;
        public final float glareRatio;
        public final float motionScore;
        public final Rect pageBounds;
        public final Point[] corners; // 4 corners: TL, TR, BR, BL (normalized to input bitmap)
        public final String spokenUrdu;
        public final String spokenRomanUrdu;
        public final String spokenEnglish;

        public GuidanceResult(@NonNull GuidanceStatus status,
                              boolean isAcceptable,
                              boolean isReadyToCapture,
                              float luminance,
                              float blurScore,
                              float glareRatio,
                              float motionScore,
                              @NonNull Rect pageBounds,
                              @NonNull Point[] corners,
                              @NonNull String spokenUrdu,
                              @NonNull String spokenRomanUrdu,
                              @NonNull String spokenEnglish) {
            this.status = status;
            this.isAcceptable = isAcceptable;
            this.isReadyToCapture = isReadyToCapture;
            this.luminance = luminance;
            this.blurScore = blurScore;
            this.glareRatio = glareRatio;
            this.motionScore = motionScore;
            this.pageBounds = pageBounds;
            this.corners = corners;
            this.spokenUrdu = spokenUrdu;
            this.spokenRomanUrdu = spokenRomanUrdu;
            this.spokenEnglish = spokenEnglish;
        }
    }

    private long lastGuidanceTimestamp = -1L;
    private GuidanceStatus lastAnnouncedStatus = null;
    private final long guidanceCooldownMs;

    private int[] prevLumBuffer = null;
    private int prevWorkW = 0;
    private int prevWorkH = 0;
    private int consecutiveAcceptableFrames = 0;
    private GuidanceStatus activeDirectionalHint = null;

    public DocumentCaptureGuide() {
        this(3200L);
    }

    public DocumentCaptureGuide(long cooldownMs) {
        this.guidanceCooldownMs = cooldownMs;
    }

    public void reset() {
        lastGuidanceTimestamp = -1L;
        lastAnnouncedStatus = null;
        prevLumBuffer = null;
        prevWorkW = 0;
        prevWorkH = 0;
        consecutiveAcceptableFrames = 0;
        activeDirectionalHint = null;
    }

    public boolean shouldVoiceGuidance(@NonNull GuidanceStatus currentStatus) {
        // Never speak intermediate stabilizing state
        if (currentStatus == GuidanceStatus.ALIGNED_STABILIZING) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        // Enforce minimum 2.4s cooldown between ANY spoken guidance prompts to prevent overlap/chatter
        if (lastGuidanceTimestamp > 0 && (now - lastGuidanceTimestamp < 2400L)) {
            return false;
        }
        if (currentStatus != lastAnnouncedStatus || lastGuidanceTimestamp < 0
                || (now - lastGuidanceTimestamp >= guidanceCooldownMs)) {
            lastGuidanceTimestamp = now;
            lastAnnouncedStatus = currentStatus;
            return true;
        }
        return false;
    }

    /**
     * Evaluates an UPRIGHT camera frame (already rotated by sensor rotationDegrees)
     * for document visibility, boundaries, clipping, centering, distance, tilt, blur, motion, and lighting.
     */
    @NonNull
    public GuidanceResult evaluateFrame(@Nullable Bitmap bitmap) {
        if (bitmap == null || bitmap.getWidth() < 50 || bitmap.getHeight() < 50) {
            consecutiveAcceptableFrames = 0;
            Point[] emptyCorners = new Point[]{new Point(0, 0), new Point(0, 0), new Point(0, 0), new Point(0, 0)};
            return new GuidanceResult(
                    GuidanceStatus.NO_PAGE_DETECTED, false, false, 0f, 0f, 0f, 0f,
                    new Rect(0, 0, 0, 0), emptyCorners,
                    "صفحہ کیمرے میں نظر نہیں آ رہا۔",
                    "Safha camera mein nazar nahi aa raha.",
                    "Page is not visible in camera."
            );
        }

        int srcW = bitmap.getWidth();
        int srcH = bitmap.getHeight();

        // Downscale to lightweight working buffer for fast (<10ms) analysis on Helio G90
        float scale = Math.min(1.0f, (float) WORK_MAX_DIM / Math.max(srcW, srcH));
        int w = Math.max(48, Math.round(srcW * scale));
        int h = Math.max(48, Math.round(srcH * scale));

        Bitmap workBmp = (w == srcW && h == srcH) ? bitmap : Bitmap.createScaledBitmap(bitmap, w, h, false);
        int[] pixels = new int[w * h];
        workBmp.getPixels(pixels, 0, w, 0, 0, w, h);
        if (workBmp != bitmap) {
            workBmp.recycle();
        }

        int[] lum = new int[w * h];
        long sumLum = 0;
        int glareCount = 0;
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int l = (int) (0.299f * ((p >> 16) & 0xFF) + 0.587f * ((p >> 8) & 0xFF) + 0.114f * (p & 0xFF));
            lum[i] = l;
            sumLum += l;
            if (l > 248) {
                glareCount++;
            }
        }

        float avgLum = (float) sumLum / lum.length;
        float glareRatio = (float) glareCount / lum.length;

        // Frame-to-frame motion check
        float motionScore = 0f;
        if (prevLumBuffer != null && prevWorkW == w && prevWorkH == h) {
            long diffSum = 0;
            for (int i = 0; i < lum.length; i += 2) {
                diffSum += Math.abs(lum[i] - prevLumBuffer[i]);
            }
            motionScore = (float) diffSum / (lum.length / 2f);
        }
        prevLumBuffer = lum;
        prevWorkW = w;
        prevWorkH = h;

        // Focus / blur score (Laplacian energy)
        float blurScore = computeLaplacianEnergy(lum, w, h);

        // Detect document region, 4 corners, and edge clipping
        PageGeometry geom = detectPageGeometry(lum, w, h, avgLum);
        Point[] scaledCorners = scaleCornersToSource(geom.corners, w, h, srcW, srcH);
        Rect scaledBounds = computeBoundingBox(scaledCorners, srcW, srcH);

        // 1. Low Lighting
        if (avgLum < MIN_LUMINANCE) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = null;
            return new GuidanceResult(
                    GuidanceStatus.TOO_DARK, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "روشنی کم ہے۔ بہتر روشنی میں اسکین کریں۔",
                    "Roshni kam hai.",
                    "Roshni kam hai. Lighting is low."
            );
        }

        // 2. Glare
        if (glareRatio > MAX_GLARE_RATIO) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = null;
            return new GuidanceResult(
                    GuidanceStatus.GLARE_DETECTED, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحے پر چمک آ رہی ہے۔ فون کا زاویہ تھوڑا تبدیل کریں۔",
                    "Safhay par chamak aa rahi hai. Phone ka angle thora tabdeel karein.",
                    "Glare detected on page. Tilt phone slightly."
            );
        }

        // 3. Motion / Unstable Camera
        if (motionScore > MAX_MOTION_DIFF) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.UNSTABLE_MOTION, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "فون ساکت رکھیں۔",
                    "Phone stable rakhein.",
                    "Phone stable rakhein. Hold steady."
            );
        }

        // 4. Blur
        if (blurScore < MIN_BLUR_THRESHOLD) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.BLURRY, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "تصویر دھندلی ہے۔ فون کو ہاتھ میں ساکت رکھیں۔",
                    "Tasweer dhundli hai. Phone stable rakhein.",
                    "Image is blurry. Phone stable rakhein."
            );
        }

        // 5. Page Visibility
        if (!geom.pageDetected || geom.areaRatio < 0.16f) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = null;
            return new GuidanceResult(
                    GuidanceStatus.NO_PAGE_DETECTED, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحہ نظر نہیں آ رہا۔ کتاب یا کاغذ کیمرے کے سامنے رکھیں۔",
                    "Safha nazar nahi aa raha. Kitab ya kagaz camera ke samne rakhein.",
                    "No page detected. Place document in front of camera."
            );
        }

        // 6. Too Close (all edges clipped or page fills > 94%)
        if ((geom.leftClipped && geom.rightClipped && geom.topClipped && geom.bottomClipped)
                || geom.areaRatio > 0.94f) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = null;
            return new GuidanceResult(
                    GuidanceStatus.TOO_CLOSE, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ تھوڑا دور کریں۔",
                    "Camera ko thora door karein.",
                    "Camera ko thora door karein."
            );
        }

        // 7. Specific Clipped Edges (page corner/edge outside frame)
        if (geom.leftClipped && !geom.rightClipped) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.EDGE_CLIPPED_LEFT, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحے کا بایاں کنارہ فریم سے باہر ہے۔ کیمرہ بائیں کریں۔",
                    "Page ka left corner frame se bahar hai. Camera ko thora left move karein.",
                    "Page left edge is outside frame. Move camera left."
            );
        }
        if (geom.rightClipped && !geom.leftClipped) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.EDGE_CLIPPED_RIGHT, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحے کا دایاں کنارہ فریم سے باہر ہے۔ کیمرہ دائیں کریں۔",
                    "Page ka right corner frame se bahar hai. Camera ko right karein.",
                    "Page right edge is outside frame. Move camera right."
            );
        }
        if (geom.topClipped && !geom.bottomClipped) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.EDGE_CLIPPED_TOP, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحے کا اوپری حصہ فریم سے باہر ہے۔ کیمرہ اوپر کریں۔",
                    "Page ka upar wala hissa frame se bahar hai. Camera ko thora upar karein.",
                    "Page top edge is outside frame. Move camera up."
            );
        }
        if (geom.bottomClipped && !geom.topClipped) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.EDGE_CLIPPED_BOTTOM, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحے کا نچلا حصہ فریم سے باہر ہے۔ کیمرہ نیچے کریں۔",
                    "Page ka neeche wala hissa frame se bahar hai. Camera ko neeche karein.",
                    "Page bottom edge is outside frame. Move camera down."
            );
        }

        // 8. Distance (Too Far)
        if (geom.areaRatio < 0.30f) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = null;
            return new GuidanceResult(
                    GuidanceStatus.TOO_FAR, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ تھوڑا پاس لائیں۔",
                    "Camera ko thora paas laayein.",
                    "Camera ko thora paas laayein."
            );
        }

        // 9. Physically Validated X-Axis Centering with Dead Zone & Hysteresis
        // If page center is on the LEFT of frame (centerXRatio < 0.40), user must move CAMERA LEFT.
        float leftEnter = 0.40f;
        float leftExit = 0.44f;
        float rightEnter = 0.60f;
        float rightExit = 0.56f;

        if (geom.centerXRatio < leftEnter || (activeDirectionalHint == GuidanceStatus.MOVE_LEFT && geom.centerXRatio < leftExit)) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = GuidanceStatus.MOVE_LEFT;
            return new GuidanceResult(
                    GuidanceStatus.MOVE_LEFT, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ تھوڑا بائیں کریں۔",
                    "Camera ko thora left move karein.",
                    "Camera ko thora left move karein."
            );
        }
        if (geom.centerXRatio > rightEnter || (activeDirectionalHint == GuidanceStatus.MOVE_RIGHT && geom.centerXRatio > rightExit)) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = GuidanceStatus.MOVE_RIGHT;
            return new GuidanceResult(
                    GuidanceStatus.MOVE_RIGHT, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ دائیں کریں۔",
                    "Camera ko right karein.",
                    "Camera ko right karein."
            );
        }

        // 10. Physically Validated Y-Axis Centering with Dead Zone & Hysteresis
        // If page center is ABOVE frame center (centerYRatio < 0.38), user must move CAMERA UP.
        float upEnter = 0.38f;
        float upExit = 0.42f;
        float downEnter = 0.62f;
        float downExit = 0.58f;

        if (geom.centerYRatio < upEnter || (activeDirectionalHint == GuidanceStatus.MOVE_UP && geom.centerYRatio < upExit)) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = GuidanceStatus.MOVE_UP;
            return new GuidanceResult(
                    GuidanceStatus.MOVE_UP, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ تھوڑا اوپر کریں۔",
                    "Camera ko thora upar karein.",
                    "Camera ko thora upar karein."
            );
        }
        if (geom.centerYRatio > downEnter || (activeDirectionalHint == GuidanceStatus.MOVE_DOWN && geom.centerYRatio > downExit)) {
            consecutiveAcceptableFrames = 0;
            activeDirectionalHint = GuidanceStatus.MOVE_DOWN;
            return new GuidanceResult(
                    GuidanceStatus.MOVE_DOWN, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "کیمرہ نیچے کریں۔",
                    "Camera ko neeche karein.",
                    "Camera ko neeche karein."
            );
        }

        activeDirectionalHint = null;

        // 11. Page Tilt / Perspective Skew
        if (geom.heightSkew > MAX_SKEW_RATIO || geom.widthSkew > MAX_SKEW_RATIO) {
            consecutiveAcceptableFrames = 0;
            return new GuidanceResult(
                    GuidanceStatus.PAGE_TILTED, false, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "فون کو سیدھا کریں۔",
                    "Phone ko seedha karein.",
                    "Phone ko seedha karein."
            );
        }

        // 12. Consecutive Frame Stability Gate
        consecutiveAcceptableFrames++;
        if (consecutiveAcceptableFrames < REQUIRED_STABLE_FRAMES) {
            return new GuidanceResult(
                    GuidanceStatus.ALIGNED_STABILIZING, true, false, avgLum, blurScore, glareRatio, motionScore,
                    scaledBounds, scaledCorners,
                    "صفحہ سیدھا ہے، ساکت رہیں۔",
                    "Safha seedha hai, stable rahein.",
                    "Page aligned, stabilizing..."
            );
        }

        return new GuidanceResult(
                GuidanceStatus.PAGE_READY, true, true, avgLum, blurScore, glareRatio, motionScore,
                scaledBounds, scaledCorners,
                "صفحہ تیار ہے۔ کیپچر بٹن دبائیں۔",
                "Page ready hai. Capture button dabayein.",
                "Page ready hai. Capture button dabayein."
        );
    }

    private float computeLaplacianEnergy(@NonNull int[] lum, int w, int h) {
        long sumGrad = 0;
        int count = 0;
        int step = 2;
        for (int y = step; y < h - step; y += step) {
            int rowOff = y * w;
            for (int x = step; x < w - step; x += step) {
                int c = lum[rowOff + x];
                int l = lum[rowOff + x - step];
                int r = lum[rowOff + x + step];
                int t = lum[(y - step) * w + x];
                int b = lum[(y + step) * w + x];
                sumGrad += Math.abs(4 * c - l - r - t - b);
                count++;
            }
        }
        return count == 0 ? 0f : (float) sumGrad / count;
    }

    private static class PageGeometry {
        final boolean pageDetected;
        final Point[] corners;
        final float areaRatio;
        final float centerXRatio;
        final float centerYRatio;
        final float heightSkew;
        final float widthSkew;
        final boolean leftClipped;
        final boolean rightClipped;
        final boolean topClipped;
        final boolean bottomClipped;

        PageGeometry(boolean pageDetected, Point[] corners, float areaRatio,
                     float centerXRatio, float centerYRatio,
                     float heightSkew, float widthSkew,
                     boolean leftClipped, boolean rightClipped,
                     boolean topClipped, boolean bottomClipped) {
            this.pageDetected = pageDetected;
            this.corners = corners;
            this.areaRatio = areaRatio;
            this.centerXRatio = centerXRatio;
            this.centerYRatio = centerYRatio;
            this.heightSkew = heightSkew;
            this.widthSkew = widthSkew;
            this.leftClipped = leftClipped;
            this.rightClipped = rightClipped;
            this.topClipped = topClipped;
            this.bottomClipped = bottomClipped;
        }
    }

    /**
     * Detects actual page boundaries and 4 corners by combining bright-paper segmentation
     * and local text-stroke gradient density across 8 horizontal and 8 vertical strips.
     */
    @NonNull
    private PageGeometry detectPageGeometry(@NonNull int[] lum, int w, int h, float avgLum) {
        // Compute local horizontal gradient map (captures printed text strokes)
        boolean[] isPagePixel = new boolean[w * h];
        int paperThresh = Math.max(85, Math.min(180, (int) (avgLum * 0.90f)));
        int textStrokePixels = 0;

        for (int y = 1; y < h - 1; y++) {
            int rowOff = y * w;
            for (int x = 1; x < w - 1; x++) {
                int idx = rowOff + x;
                int c = lum[idx];
                int gradH = Math.abs(c - lum[idx - 1]);
                int gradV = Math.abs(c - lum[idx - w]);
                boolean hasStroke = (gradH > 16 || gradV > 16);
                if (hasStroke) {
                    textStrokePixels++;
                }
                if (c >= paperThresh || (hasStroke && c >= 55)) {
                    isPagePixel[idx] = true;
                }
            }
        }

        // Require either meaningful text/print structure or clear paper contrast
        float strokeDensity = (float) textStrokePixels / (w * h);

        int bands = 8;
        int[] leftEdges = new int[bands];
        int[] rightEdges = new int[bands];
        int[] topEdges = new int[bands];
        int[] bottomEdges = new int[bands];
        Arrays.fill(leftEdges, -1);
        Arrays.fill(rightEdges, -1);
        Arrays.fill(topEdges, -1);
        Arrays.fill(bottomEdges, -1);

        int validRowBands = 0;
        for (int b = 0; b < bands; b++) {
            int y = (int) ((b + 0.5f) * h / bands);
            if (y < 1 || y >= h - 1) continue;
            int rowOff = y * w;

            int l = -1;
            for (int x = 1; x < w - 4; x++) {
                if (isPagePixel[rowOff + x] && isPagePixel[rowOff + x + 1] && isPagePixel[rowOff + x + 2]) {
                    l = x;
                    break;
                }
            }
            int r = -1;
            for (int x = w - 2; x > 3; x--) {
                if (isPagePixel[rowOff + x] && isPagePixel[rowOff + x - 1] && isPagePixel[rowOff + x - 2]) {
                    r = x;
                    break;
                }
            }
            if (l >= 0 && r > l + (w / 6)) {
                leftEdges[b] = l;
                rightEdges[b] = r;
                validRowBands++;
            }
        }

        int validColBands = 0;
        for (int b = 0; b < bands; b++) {
            int x = (int) ((b + 0.5f) * w / bands);
            if (x < 1 || x >= w - 1) continue;

            int t = -1;
            for (int y = 1; y < h - 4; y++) {
                if (isPagePixel[y * w + x] && isPagePixel[(y + 1) * w + x] && isPagePixel[(y + 2) * w + x]) {
                    t = y;
                    break;
                }
            }
            int bt = -1;
            for (int y = h - 2; y > 3; y--) {
                if (isPagePixel[y * w + x] && isPagePixel[(y - 1) * w + x] && isPagePixel[(y - 2) * w + x]) {
                    bt = y;
                    break;
                }
            }
            if (t >= 0 && bt > t + (h / 6)) {
                topEdges[b] = t;
                bottomEdges[b] = bt;
                validColBands++;
            }
        }

        if (validRowBands < 3 || validColBands < 3 || strokeDensity < 0.008f) {
            Point[] empty = new Point[]{new Point(0, 0), new Point(0, 0), new Point(0, 0), new Point(0, 0)};
            return new PageGeometry(false, empty, 0f, 0.5f, 0.5f, 0f, 0f, false, false, false, false);
        }

        // Compute 4 real corners from upper/lower and left/right band quartiles
        int tlX = averageValid(leftEdges, 0, bands / 2);
        int blX = averageValid(leftEdges, bands / 2, bands);
        int trX = averageValid(rightEdges, 0, bands / 2);
        int brX = averageValid(rightEdges, bands / 2, bands);

        int tlY = averageValid(topEdges, 0, bands / 2);
        int trY = averageValid(topEdges, bands / 2, bands);
        int blY = averageValid(bottomEdges, 0, bands / 2);
        int brY = averageValid(bottomEdges, bands / 2, bands);

        if (tlX < 0 || blX < 0 || trX < 0 || brX < 0 || tlY < 0 || trY < 0 || blY < 0 || brY < 0) {
            Point[] empty = new Point[]{new Point(0, 0), new Point(0, 0), new Point(0, 0), new Point(0, 0)};
            return new PageGeometry(false, empty, 0f, 0.5f, 0.5f, 0f, 0f, false, false, false, false);
        }

        Point[] corners = new Point[]{
                new Point(tlX, tlY),
                new Point(trX, trY),
                new Point(brX, brY),
                new Point(blX, blY)
        };

        Rect bounds = computeBoundingBox(corners, w, h);
        float areaRatio = (float) (bounds.width() * bounds.height()) / (float) (w * h);
        float centerXRatio = (float) bounds.centerX() / w;
        float centerYRatio = (float) bounds.centerY() / h;

        float leftHeight = Math.abs(corners[3].y - corners[0].y);
        float rightHeight = Math.abs(corners[2].y - corners[1].y);
        float heightSkew = Math.abs(leftHeight - rightHeight) / Math.max(1f, Math.max(leftHeight, rightHeight));

        float topWidth = Math.abs(corners[1].x - corners[0].x);
        float bottomWidth = Math.abs(corners[2].x - corners[3].x);
        float widthSkew = Math.abs(topWidth - bottomWidth) / Math.max(1f, Math.max(topWidth, bottomWidth));

        int edgeMargin = 3;
        boolean leftClipped = (bounds.left <= edgeMargin) && (hasBorderTextActivity(lum, w, h, 0) > 0.03f);
        boolean rightClipped = (bounds.right >= w - edgeMargin) && (hasBorderTextActivity(lum, w, h, 1) > 0.03f);
        boolean topClipped = (bounds.top <= edgeMargin) && (hasBorderTextActivity(lum, w, h, 2) > 0.03f);
        boolean bottomClipped = (bounds.bottom >= h - edgeMargin) && (hasBorderTextActivity(lum, w, h, 3) > 0.03f);

        return new PageGeometry(true, corners, areaRatio, centerXRatio, centerYRatio,
                heightSkew, widthSkew, leftClipped, rightClipped, topClipped, bottomClipped);
    }

    private float hasBorderTextActivity(@NonNull int[] lum, int w, int h, int side) {
        int active = 0;
        int total = 0;
        if (side == 0 || side == 1) { // Left or Right border
            int x = (side == 0) ? 2 : (w - 3);
            for (int y = h / 6; y < 5 * h / 6; y++) {
                total++;
                if (Math.abs(lum[y * w + x] - lum[(y - 1) * w + x]) > 14) active++;
            }
        } else { // Top or Bottom border
            int y = (side == 2) ? 2 : (h - 3);
            for (int x = w / 6; x < 5 * w / 6; x++) {
                total++;
                if (Math.abs(lum[y * w + x] - lum[y * w + x - 1]) > 14) active++;
            }
        }
        return total == 0 ? 0f : (float) active / total;
    }

    private int averageValid(@NonNull int[] arr, int start, int end) {
        int sum = 0;
        int count = 0;
        for (int i = start; i < end && i < arr.length; i++) {
            if (arr[i] >= 0) {
                sum += arr[i];
                count++;
            }
        }
        return count == 0 ? -1 : (sum / count);
    }

    @NonNull
    private Point[] scaleCornersToSource(@NonNull Point[] workCorners, int workW, int workH, int srcW, int srcH) {
        float sx = (float) srcW / workW;
        float sy = (float) srcH / workH;
        Point[] out = new Point[4];
        for (int i = 0; i < 4; i++) {
            out[i] = new Point(
                    Math.max(0, Math.min(srcW, Math.round(workCorners[i].x * sx))),
                    Math.max(0, Math.min(srcH, Math.round(workCorners[i].y * sy)))
            );
        }
        return out;
    }

    @NonNull
    private Rect computeBoundingBox(@NonNull Point[] corners, int width, int height) {
        int minX = width;
        int minY = height;
        int maxX = 0;
        int maxY = 0;

        for (Point p : corners) {
            minX = Math.min(minX, p.x);
            minY = Math.min(minY, p.y);
            maxX = Math.max(maxX, p.x);
            maxY = Math.max(maxY, p.y);
        }

        return new Rect(Math.max(0, minX), Math.max(0, minY), Math.min(width, maxX), Math.min(height, maxY));
    }
}
