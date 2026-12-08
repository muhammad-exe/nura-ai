package com.bemyeyes.app.ocr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Performs document perspective correction (4-corner unskewing via Matrix.setPolyToPoly),
 * gentle illumination/contrast enhancement preserving small text & punctuation,
 * and page rotation alignment to prepare captured document pages for OCR.
 */
public class DocumentPerspectiveWarper {

    private static final int MAX_OCR_DIMENSION = 2048;

    public static class QualityCheckResult {
        public final boolean isAcceptable;
        public final float luminance;
        public final float blurScore;
        public final String failureReasonRomanUrdu;

        public QualityCheckResult(boolean isAcceptable, float luminance, float blurScore, @NonNull String failureReasonRomanUrdu) {
            this.isAcceptable = isAcceptable;
            this.luminance = luminance;
            this.blurScore = blurScore;
            this.failureReasonRomanUrdu = failureReasonRomanUrdu;
        }
    }

    /**
     * Rotates a bitmap by the specified degrees (0, 90, 180, 270) and normalizes dimensions.
     */
    @NonNull
    public static Bitmap rotateBitmap(@NonNull Bitmap source, int rotationDegrees) {
        Bitmap rotated = source;
        if (rotationDegrees % 360 != 0) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotationDegrees);
            rotated = Bitmap.createBitmap(
                    source, 0, 0,
                    source.getWidth(), source.getHeight(),
                    matrix, true
            );
        }

        // Bounded scale to keep memory safe while retaining crisp detail for text recognition
        int width = rotated.getWidth();
        int height = rotated.getHeight();
        int maxDim = Math.max(width, height);
        if (maxDim > MAX_OCR_DIMENSION) {
            float scale = (float) MAX_OCR_DIMENSION / maxDim;
            int targetW = Math.round(width * scale);
            int targetH = Math.round(height * scale);
            Bitmap scaled = Bitmap.createScaledBitmap(rotated, targetW, targetH, true);
            if (rotated != source) {
                rotated.recycle();
            }
            rotated = scaled;
        }

        return rotated;
    }

    /**
     * Corrects perspective distortion by mapping 4 detected page corners (TL, TR, BR, BL)
     * into an upright rectangle using Matrix.setPolyToPoly.
     * Safely returns the original bitmap if corners are degenerate or cover < 20% of frame.
     */
    @NonNull
    public static Bitmap warpPerspective(@NonNull Bitmap source, @Nullable Point[] corners) {
        if (corners == null || corners.length != 4) {
            return source;
        }
        int srcW = source.getWidth();
        int srcH = source.getHeight();

        Point tl = corners[0];
        Point tr = corners[1];
        Point br = corners[2];
        Point bl = corners[3];

        // Compute target width & height from opposite edge lengths
        double topW = Math.hypot(tr.x - tl.x, tr.y - tl.y);
        double botW = Math.hypot(br.x - bl.x, br.y - bl.y);
        double leftH = Math.hypot(bl.x - tl.x, bl.y - tl.y);
        double rightH = Math.hypot(br.x - tr.x, br.y - tr.y);

        int targetW = (int) Math.round(Math.max(topW, botW));
        int targetH = (int) Math.round(Math.max(leftH, rightH));

        // Guard against invalid/degenerate quads or tiny false crops
        if (targetW < srcW * 0.35 || targetH < srcH * 0.35 || targetW > srcW * 1.2 || targetH > srcH * 1.2) {
            return source;
        }

        // If already nearly axis-aligned and covering > 88% of frame, skip resampling to preserve raw sharpness
        float skewRatio = Math.max(
                (float) Math.abs(topW - botW) / Math.max(1f, (float) Math.max(topW, botW)),
                (float) Math.abs(leftH - rightH) / Math.max(1f, (float) Math.max(leftH, rightH))
        );
        float areaRatio = (float) (targetW * targetH) / (float) (srcW * srcH);
        if (skewRatio < 0.04f && areaRatio > 0.88f) {
            return source;
        }

        float[] srcPts = new float[]{
                tl.x, tl.y,
                tr.x, tr.y,
                br.x, br.y,
                bl.x, bl.y
        };
        float[] dstPts = new float[]{
                0f, 0f,
                targetW, 0f,
                targetW, targetH,
                0f, targetH
        };

        Matrix warpMatrix = new Matrix();
        if (!warpMatrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) {
            return source;
        }

        Bitmap warped = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(warped);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        canvas.drawBitmap(source, warpMatrix, paint);
        return warped;
    }

    /**
     * Crops the document region safely without throwing out-of-bounds exceptions.
     */
    @NonNull
    public static Bitmap cropDocumentRegion(@NonNull Bitmap source, @NonNull Rect cropBounds) {
        int left = Math.max(0, Math.min(cropBounds.left, source.getWidth() - 1));
        int top = Math.max(0, Math.min(cropBounds.top, source.getHeight() - 1));
        int width = Math.max(1, Math.min(cropBounds.width(), source.getWidth() - left));
        int height = Math.max(1, Math.min(cropBounds.height(), source.getHeight() - top));

        return Bitmap.createBitmap(source, left, top, width, height);
    }

    /**
     * Gentle hardware-accelerated contrast and exposure enhancement.
     * Enhances dark ink on off-white/yellowish pages without excessive sharpening
     * that would break small characters or punctuation.
     */
    @NonNull
    public static Bitmap enhanceContrastAndExposure(@NonNull Bitmap source) {
        int width = source.getWidth();
        int height = source.getHeight();

        Bitmap enhanced = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(enhanced);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        ColorMatrix cm = new ColorMatrix();
        float contrast = 1.20f;
        float brightness = 6.0f;
        cm.set(new float[]{
                contrast, 0, 0, 0, brightness,
                0, contrast, 0, 0, brightness,
                0, 0, contrast, 0, brightness,
                0, 0, 0, 1, 0
        });

        paint.setColorFilter(new ColorMatrixColorFilter(cm));
        canvas.drawBitmap(source, 0, 0, paint);
        return enhanced;
    }

    /**
     * Evaluates captured high-res image quality before running OCR.
     */
    @NonNull
    public static QualityCheckResult evaluateImageQuality(@NonNull Bitmap bitmap) {
        DocumentCaptureGuide guide = new DocumentCaptureGuide();
        DocumentCaptureGuide.GuidanceResult res = guide.evaluateFrame(bitmap);
        if (res.luminance < 32.0f) {
            return new QualityCheckResult(false, res.luminance, res.blurScore,
                    "Roshni bohat kam hai. Behtar roshni mein dobara capture karein.");
        }
        if (res.blurScore < 6.5f) {
            return new QualityCheckResult(false, res.luminance, res.blurScore,
                    "Tasweer dhundli hai. Phone stable rakh kar dobara capture karein.");
        }
        return new QualityCheckResult(true, res.luminance, res.blurScore, "");
    }
}
