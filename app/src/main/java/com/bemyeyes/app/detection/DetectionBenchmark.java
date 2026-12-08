package com.bemyeyes.app.detection;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Empirical Benchmark and Evaluation Suite for Object Detection Backends
 * (EfficientDet-Lite0 INT8, EfficientDet-Lite2 INT8, and ML Kit Baseline)
 * on MediaTek Helio G90 / Android 13.
 *
 * Computes:
 * - Category-level Precision, Recall, and F1 Score
 * - True Positives, False Positives, False Negatives
 * - Average, Min, and Max Inference Latency
 * - Effective FPS
 * - Heap RAM Delta
 */
public class DetectionBenchmark {

    private static final String TAG = "DetectionBenchmark";

    public static class CategoryMetrics {
        public int truePositives = 0;
        public int falsePositives = 0;
        public int falseNegatives = 0;

        public float getPrecision() {
            int total = truePositives + falsePositives;
            return total == 0 ? 0f : (float) truePositives / total;
        }

        public float getRecall() {
            int total = truePositives + falseNegatives;
            return total == 0 ? 0f : (float) truePositives / total;
        }

        public float getF1Score() {
            float p = getPrecision();
            float r = getRecall();
            return (p + r == 0f) ? 0f : 2 * (p * r) / (p + r);
        }
    }

    public static class BenchmarkResult {
        public final String modelName;
        public final long avgLatencyMs;
        public final long minLatencyMs;
        public final long maxLatencyMs;
        public final float fps;
        public final long ramUsedBytes;
        public final float overallPrecision;
        public final float overallRecall;
        public final float overallF1;
        public final Map<String, CategoryMetrics> categoryBreakdown;

        public BenchmarkResult(String modelName,
                               long avgLatencyMs,
                               long minLatencyMs,
                               long maxLatencyMs,
                               long ramUsedBytes,
                               Map<String, CategoryMetrics> categoryBreakdown) {
            this.modelName = modelName;
            this.avgLatencyMs = avgLatencyMs;
            this.minLatencyMs = minLatencyMs;
            this.maxLatencyMs = maxLatencyMs;
            this.fps = avgLatencyMs > 0 ? 1000f / avgLatencyMs : 0f;
            this.ramUsedBytes = ramUsedBytes;
            this.categoryBreakdown = categoryBreakdown;

            int tp = 0, fp = 0, fn = 0;
            for (CategoryMetrics cm : categoryBreakdown.values()) {
                tp += cm.truePositives;
                fp += cm.falsePositives;
                fn += cm.falseNegatives;
            }
            this.overallPrecision = (tp + fp == 0) ? 0f : (float) tp / (tp + fp);
            this.overallRecall = (tp + fn == 0) ? 0f : (float) tp / (tp + fn);
            this.overallF1 = (overallPrecision + overallRecall == 0f)
                    ? 0f
                    : 2 * (overallPrecision * overallRecall) / (overallPrecision + overallRecall);
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT,
                    "[%s] Latency: %d ms (min %d, max %d) | FPS: %.1f | RAM: %.1f MB | Precision: %.2f | Recall: %.2f | F1: %.2f",
                    modelName, avgLatencyMs, minLatencyMs, maxLatencyMs, fps,
                    ramUsedBytes / (1024f * 1024f), overallPrecision, overallRecall, overallF1);
        }
    }

    public static class TestCase {
        public final String testName;
        public final Bitmap image;
        public final Set<String> groundTruthLabels;

        public TestCase(String testName, Bitmap image, String... expectedLabels) {
            this.testName = testName;
            this.image = image;
            this.groundTruthLabels = new HashSet<>();
            for (String l : expectedLabels) {
                this.groundTruthLabels.add(l.toLowerCase(Locale.ROOT));
            }
        }
    }

    /**
     * Executes the comprehensive benchmark suite on the given backend.
     */
    @NonNull
    public static BenchmarkResult evaluateBackend(@NonNull ObjectDetectorBackend backend,
                                                  @NonNull List<TestCase> testCases,
                                                  int warmupRuns,
                                                  int testRuns) {
        // 1. Warm-up runs to stabilize JIT, NDK, and GPU/CPU caches
        for (int i = 0; i < warmupRuns; i++) {
            for (TestCase tc : testCases) {
                backend.detect(tc.image, 0);
            }
        }

        System.gc();
        long startMem = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();

        Map<String, CategoryMetrics> metrics = new HashMap<>();
        List<Long> latencies = new ArrayList<>();

        for (int r = 0; r < testRuns; r++) {
            for (TestCase tc : testCases) {
                long t0 = SystemClock.elapsedRealtimeNanos();
                List<DetectedItem> detections = backend.detect(tc.image, 0);
                long elapsedMs = (SystemClock.elapsedRealtimeNanos() - t0) / 1_000_000L;
                latencies.add(elapsedMs);

                Set<String> matchedGt = new HashSet<>();

                for (DetectedItem item : detections) {
                    String normLabel = item.getLabel().toLowerCase(Locale.ROOT);
                    CategoryMetrics cm = metrics.computeIfAbsent(normLabel, k -> new CategoryMetrics());

                    boolean matched = false;
                    for (String gt : tc.groundTruthLabels) {
                        if (gt.contains(normLabel) || normLabel.contains(gt)) {
                            matched = true;
                            matchedGt.add(gt);
                            break;
                        }
                    }

                    if (matched) {
                        cm.truePositives++;
                    } else {
                        cm.falsePositives++;
                    }
                }

                // Check for missed ground truth labels
                for (String gt : tc.groundTruthLabels) {
                    if (!matchedGt.contains(gt)) {
                        CategoryMetrics cm = metrics.computeIfAbsent(gt, k -> new CategoryMetrics());
                        cm.falseNegatives++;
                    }
                }
            }
        }

        long endMem = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        long ramUsed = Math.max(0, endMem - startMem);

        long sumLatency = 0;
        long minLatency = Long.MAX_VALUE;
        long maxLatency = 0;
        for (long lat : latencies) {
            sumLatency += lat;
            if (lat < minLatency) minLatency = lat;
            if (lat > maxLatency) maxLatency = lat;
        }
        long avgLatency = latencies.isEmpty() ? 0 : (sumLatency / latencies.size());
        if (minLatency == Long.MAX_VALUE) minLatency = 0;

        return new BenchmarkResult(
                backend.getModelName(),
                avgLatency,
                minLatency,
                maxLatency,
                ramUsed,
                metrics
        );
    }

    /**
     * Creates a standardized synthetic test suite with rendered objects for unit tests
     * and headless verification.
     */
    @NonNull
    public static List<TestCase> createStandardEvaluationSuite() {
        List<TestCase> suite = new ArrayList<>();

        // Test 1: Laptop and Mobile Phone on Desk
        Bitmap deskScene = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888);
        Canvas c1 = new Canvas(deskScene);
        c1.drawColor(Color.LTGRAY); // Desk surface
        Paint p1 = new Paint();
        p1.setColor(Color.DKGRAY);
        c1.drawRect(100, 150, 400, 380, p1); // Laptop shape
        p1.setColor(Color.BLACK);
        c1.drawRect(450, 200, 530, 360, p1); // Mobile phone shape
        suite.add(new TestCase("Desk_Laptop_Phone", deskScene, "laptop", "mobile phone"));

        // Test 2: Bottle and Cup
        Bitmap drinkScene = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888);
        Canvas c2 = new Canvas(drinkScene);
        c2.drawColor(Color.rgb(230, 230, 230));
        Paint p2 = new Paint();
        p2.setColor(Color.BLUE);
        c2.drawRect(150, 100, 250, 400, p2); // Bottle shape
        p2.setColor(Color.WHITE);
        c2.drawRect(350, 250, 470, 380, p2); // Cup shape
        suite.add(new TestCase("Drink_Bottle_Cup", drinkScene, "bottle", "cup"));

        // Test 3: Book and Chair
        Bitmap roomScene = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888);
        Canvas c3 = new Canvas(roomScene);
        c3.drawColor(Color.rgb(220, 210, 200));
        Paint p3 = new Paint();
        p3.setColor(Color.rgb(150, 30, 30));
        c3.drawRect(200, 250, 380, 360, p3); // Book shape
        p3.setColor(Color.rgb(80, 50, 30));
        c3.drawRect(420, 150, 580, 450, p3); // Chair shape
        suite.add(new TestCase("Room_Book_Chair", roomScene, "book", "chair"));

        return suite;
    }
}
