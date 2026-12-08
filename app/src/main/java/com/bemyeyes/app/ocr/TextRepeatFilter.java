package com.bemyeyes.app.ocr;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Normalizes OCR text and filters out duplicate / unchanged content
 * to prevent annoying speech repetition for visually impaired users.
 */
public class TextRepeatFilter {

    private static final double SIMILARITY_THRESHOLD = 0.80; // 80% token overlap considered unchanged
    private String lastSpokenNormalizedText = "";

    /**
     * Cleans and normalizes text for comparison.
     */
    @NonNull
    public static String normalizeText(@Nullable String text) {
        if (text == null) {
            return "";
        }
        return text.trim()
                .toLowerCase()
                .replaceAll("\\s+", " ")
                .replaceAll("[^a-zA-Z0-9\\s\u0600-\u06FF]", "");
    }

    /**
     * Determines whether the new text is significantly different from the last spoken text.
     */
    public synchronized boolean isSignificantlyNew(@Nullable String newText) {
        String normalizedNew = normalizeText(newText);
        if (normalizedNew.isEmpty()) {
            return false;
        }

        if (lastSpokenNormalizedText.isEmpty()) {
            return true;
        }

        double similarity = calculateJaccardSimilarity(lastSpokenNormalizedText, normalizedNew);
        return similarity < SIMILARITY_THRESHOLD;
    }

    /**
     * Records text that was spoken aloud.
     */
    public synchronized void recordSpokenText(@Nullable String text) {
        this.lastSpokenNormalizedText = normalizeText(text);
    }

    /**
     * Clears filter history (e.g. when user switches documents or presses Clear).
     */
    public synchronized void reset() {
        this.lastSpokenNormalizedText = "";
    }

    @NonNull
    public synchronized String getLastSpokenText() {
        return lastSpokenNormalizedText;
    }

    /**
     * Computes Jaccard word-level similarity between two normalized strings.
     */
    public static double calculateJaccardSimilarity(@NonNull String s1, @NonNull String s2) {
        if (s1.equals(s2)) {
            return 1.0;
        }
        if (s1.isEmpty() || s2.isEmpty()) {
            return 0.0;
        }

        String[] words1 = s1.split(" ");
        String[] words2 = s2.split(" ");

        Set<String> set1 = new HashSet<>(Arrays.asList(words1));
        Set<String> set2 = new HashSet<>(Arrays.asList(words2));

        Set<String> intersection = new HashSet<>(set1);
        intersection.retainAll(set2);

        Set<String> union = new HashSet<>(set1);
        union.addAll(set2);

        if (union.isEmpty()) {
            return 0.0;
        }

        return (double) intersection.size() / (double) union.size();
    }
}
