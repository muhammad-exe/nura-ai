package com.bemyeyes.app.detection;

import android.graphics.Bitmap;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Pure on-device Color Classifier for visual question answering ("Iska rang kya hai?").
 * Evaluates dominant color in RGB/HSV color space without external API dependencies.
 * Uses pure Java calculations so it executes reliably across JVM unit tests and Android runtime.
 */
public class ColorClassifier {

    public static class ColorResult {
        private final String englishName;
        private final String urduName;
        private final String romanUrduName;
        private final int rgb;

        public ColorResult(@NonNull String englishName,
                           @NonNull String urduName,
                           @NonNull String romanUrduName,
                           int rgb) {
            this.englishName = englishName;
            this.urduName = urduName;
            this.romanUrduName = romanUrduName;
            this.rgb = rgb;
        }

        @NonNull
        public String getEnglishName() {
            return englishName;
        }

        @NonNull
        public String getUrduName() {
            return urduName;
        }

        @NonNull
        public String getRomanUrduName() {
            return romanUrduName;
        }

        public int getRgb() {
            return rgb;
        }

        @Override
        public String toString() {
            return englishName + " (" + urduName + " / " + romanUrduName + ")";
        }
    }

    public static final ColorResult BLACK = new ColorResult("black", "سیاہ", "kaala", 0xFF000000);
    public static final ColorResult WHITE = new ColorResult("white", "سفید", "safed", 0xFFFFFFFF);
    public static final ColorResult GRAY = new ColorResult("gray", "سرمئی", "gray", 0xFF888888);
    public static final ColorResult RED = new ColorResult("red", "سرخ", "laal", 0xFFFF0000);
    public static final ColorResult ORANGE = new ColorResult("orange", "نارنجی", "naaranji", 0xFFFFA500);
    public static final ColorResult YELLOW = new ColorResult("yellow", "پیلا", "peela", 0xFFFFFF00);
    public static final ColorResult GREEN = new ColorResult("green", "سبز", "sabz", 0xFF00FF00);
    public static final ColorResult BLUE = new ColorResult("blue", "نیلا", "neela", 0xFF0000FF);
    public static final ColorResult PURPLE = new ColorResult("purple", "جامنی", "jaamni", 0xFF800080);
    public static final ColorResult PINK = new ColorResult("pink", "گلابی", "gulabi", 0xFFFF69B4);
    public static final ColorResult BROWN = new ColorResult("brown", "بھورا", "bhoora", 0xFF8B4513);
    public static final ColorResult UNKNOWN = new ColorResult("unclear", "غیر واضح", "wazeh nahi", 0);

    /**
     * Converts RGB (0..255) to HSV using pure Java mathematics.
     */
    public static void rgbToHsv(int r, int g, int b, float[] hsv) {
        float rf = r / 255.0f;
        float gf = g / 255.0f;
        float bf = b / 255.0f;

        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;

        float h = 0.0f;
        if (delta != 0.0f) {
            if (max == rf) {
                h = ((gf - bf) / delta) % 6.0f;
            } else if (max == gf) {
                h = ((bf - rf) / delta) + 2.0f;
            } else {
                h = ((rf - gf) / delta) + 4.0f;
            }
            h *= 60.0f;
            if (h < 0.0f) h += 360.0f;
        }

        float s = (max == 0.0f) ? 0.0f : (delta / max);
        float v = max;

        hsv[0] = h;
        hsv[1] = s;
        hsv[2] = v;
    }

    /**
     * Classifies a single RGB color value into a discrete, natural color category.
     */
    @NonNull
    public static ColorResult classify(int red, int green, int blue) {
        float[] hsv = new float[3];
        rgbToHsv(red, green, blue, hsv);

        float hue = hsv[0];        // 0 .. 360
        float sat = hsv[1];        // 0 .. 1
        float val = hsv[2];        // 0 .. 1

        // 1. Very dark -> Black
        if (val < 0.22f) {
            return BLACK;
        }

        // 2. Low saturation -> White or Gray
        if (sat < 0.18f) {
            if (val > 0.78f) {
                return WHITE;
            } else {
                return GRAY;
            }
        }

        // 3. Brown detection (low brightness orange/red with moderate saturation)
        if (hue >= 10.0f && hue <= 45.0f && val < 0.58f && sat > 0.30f) {
            return BROWN;
        }

        // 4. Hue spectrum classification
        if (hue >= 345.0f || hue < 15.0f) {
            return RED;
        } else if (hue >= 15.0f && hue < 45.0f) {
            return ORANGE;
        } else if (hue >= 45.0f && hue < 70.0f) {
            return YELLOW;
        } else if (hue >= 70.0f && hue < 165.0f) {
            return GREEN;
        } else if (hue >= 165.0f && hue < 260.0f) {
            return BLUE;
        } else if (hue >= 260.0f && hue < 315.0f) {
            return PURPLE;
        } else if (hue >= 315.0f && hue < 345.0f) {
            return PINK;
        }

        return UNKNOWN;
    }

    /**
     * Samples the central core of an object bitmap crop to evaluate dominant color
     * while avoiding boundary/background artifacts.
     */
    @NonNull
    public static ColorResult classifyCrop(@Nullable Bitmap crop) {
        if (crop == null || crop.getWidth() <= 0 || crop.getHeight() <= 0) {
            return UNKNOWN;
        }

        int width = crop.getWidth();
        int height = crop.getHeight();

        // Sample the central 50% region
        int startX = width / 4;
        int endX = Math.max(startX + 1, width * 3 / 4);
        int startY = height / 4;
        int endY = Math.max(startY + 1, height * 3 / 4);

        long sumR = 0;
        long sumG = 0;
        long sumB = 0;
        int sampleCount = 0;

        int stepX = Math.max(1, (endX - startX) / 16);
        int stepY = Math.max(1, (endY - startY) / 16);

        for (int x = startX; x < endX; x += stepX) {
            for (int y = startY; y < endY; y += stepY) {
                int pixel = crop.getPixel(x, y);
                sumR += (pixel >> 16) & 0xFF;
                sumG += (pixel >> 8) & 0xFF;
                sumB += pixel & 0xFF;
                sampleCount++;
            }
        }

        if (sampleCount == 0) {
            return UNKNOWN;
        }

        int avgR = (int) (sumR / sampleCount);
        int avgG = (int) (sumG / sampleCount);
        int avgB = (int) (sumB / sampleCount);

        return classify(avgR, avgG, avgB);
    }
}
