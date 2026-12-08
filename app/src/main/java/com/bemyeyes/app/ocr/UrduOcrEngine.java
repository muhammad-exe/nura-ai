package com.bemyeyes.app.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * On-device Urdu & Arabic text recognition engine powered by PP-OCR Mobile
 * and Microsoft ONNX Runtime Android.
 *
 * Runs locally on-device with zero cloud dependencies.
 * Input: High-contrast line crops of Urdu/Arabic script.
 * Output: Decoded Unicode Urdu text via CTC Greedy Decoder.
 */
public class UrduOcrEngine implements AutoCloseable {

    private static final String TAG = "UrduOcrEngine";
    private static final String MODEL_ASSET_PATH = "models/ocr/arabic_rec.onnx";
    private static final String DICT_ASSET_PATH = "models/ocr/arabic_dict.txt";

    private static final int TARGET_HEIGHT = 48;
    private static final int MIN_WIDTH = 48;
    private static final int MAX_WIDTH = 960;

    private OrtEnvironment ortEnvironment;
    private OrtSession ortSession;
    private List<String> characterDict;
    private String inputName;
    private boolean isInitialized = false;

    public UrduOcrEngine(@NonNull Context context) {
        try {
            long startTime = System.currentTimeMillis();
            ortEnvironment = OrtEnvironment.getEnvironment();

            // Load character dictionary
            characterDict = loadDictionary(context, DICT_ASSET_PATH);

            // Load ONNX model bytes from assets
            byte[] modelBytes = loadModelBytes(context, MODEL_ASSET_PATH);
            OrtSession.SessionOptions sessionOptions = new OrtSession.SessionOptions();
            sessionOptions.setIntraOpNumThreads(4);

            ortSession = ortEnvironment.createSession(modelBytes, sessionOptions);
            inputName = ortSession.getInputNames().iterator().next();

            isInitialized = true;
            Log.i(TAG, "UrduOcrEngine initialized in " + (System.currentTimeMillis() - startTime)
                    + "ms. Dict size: " + characterDict.size() + ", input: " + inputName);
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize UrduOcrEngine", e);
            isInitialized = false;
        }
    }

    public boolean isReady() {
        return isInitialized && ortSession != null;
    }

    /**
     * Recognizes Urdu text from a cropped line bitmap.
     *
     * @param lineCrop Cropped line image.
     * @return Decoded Urdu text string, or empty string if recognition fails.
     */
    @NonNull
    public String recognizeLine(@Nullable Bitmap lineCrop) {
        if (!isReady() || lineCrop == null || lineCrop.getWidth() <= 2 || lineCrop.getHeight() <= 2) {
            return "";
        }

        try {
            // Compute scaled dimensions preserving aspect ratio
            float aspect = (float) lineCrop.getWidth() / (float) lineCrop.getHeight();
            int targetWidth = Math.round(TARGET_HEIGHT * aspect);
            if (targetWidth < MIN_WIDTH) targetWidth = MIN_WIDTH;
            if (targetWidth > MAX_WIDTH) targetWidth = MAX_WIDTH;

            Bitmap scaledBitmap = Bitmap.createScaledBitmap(lineCrop, targetWidth, TARGET_HEIGHT, true);

            // Preprocess into NCHW FloatBuffer: [1, 3, 48, targetWidth]
            // Standard PaddleOCR normalization: (pixel / 255.0 - 0.5) / 0.5 = (pixel - 127.5) / 127.5
            FloatBuffer floatBuffer = preprocessBitmap(scaledBitmap, TARGET_HEIGHT, targetWidth);

            long[] shape = new long[]{1, 3, TARGET_HEIGHT, targetWidth};
            OnnxTensor inputTensor = OnnxTensor.createTensor(ortEnvironment, floatBuffer, shape);

            try (OrtSession.Result result = ortSession.run(Collections.singletonMap(inputName, inputTensor))) {
                float[][][] outputArray = (float[][][]) result.get(0).getValue();
                return decodeCtcOutput(outputArray);
            } finally {
                inputTensor.close();
                if (scaledBitmap != lineCrop) {
                    scaledBitmap.recycle();
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error during Urdu line recognition", e);
            return "";
        }
    }

    /**
     * CTC Greedy Decoder: finds argmax for each time step, collapses duplicates,
     * skips blank tokens (index 0).
     */
    @NonNull
    private String decodeCtcOutput(float[][][] output) {
        if (output == null || output.length == 0 || output[0].length == 0) {
            return "";
        }

        int sequenceLength = output[0].length;
        int numClasses = output[0][0].length;
        StringBuilder sb = new StringBuilder();
        int prevIndex = 0; // 0 is blank

        for (int t = 0; t < sequenceLength; t++) {
            int bestIdx = 0;
            float maxVal = output[0][t][0];

            for (int c = 1; c < numClasses; c++) {
                if (output[0][t][c] > maxVal) {
                    maxVal = output[0][t][c];
                    bestIdx = c;
                }
            }

            if (bestIdx != 0 && bestIdx != prevIndex) {
                if (bestIdx < characterDict.size()) {
                    sb.append(characterDict.get(bestIdx));
                }
            }
            prevIndex = bestIdx;
        }

        return sb.toString().trim();
    }

    /**
     * Preprocesses bitmap into CHW float buffer normalized to [-1.0, 1.0].
     */
    @NonNull
    private FloatBuffer preprocessBitmap(@NonNull Bitmap bitmap, int height, int width) {
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        ByteBuffer byteBuffer = ByteBuffer.allocateDirect(1 * 3 * height * width * 4);
        byteBuffer.order(ByteOrder.nativeOrder());
        FloatBuffer floatBuffer = byteBuffer.asFloatBuffer();

        int planeSize = height * width;
        float[] rChannel = new float[planeSize];
        float[] gChannel = new float[planeSize];
        float[] bChannel = new float[planeSize];

        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            float r = (Color.red(pixel) - 127.5f) / 127.5f;
            float g = (Color.green(pixel) - 127.5f) / 127.5f;
            float b = (Color.blue(pixel) - 127.5f) / 127.5f;

            rChannel[i] = r;
            gChannel[i] = g;
            bChannel[i] = b;
        }

        floatBuffer.put(rChannel);
        floatBuffer.put(gChannel);
        floatBuffer.put(bChannel);
        floatBuffer.rewind();

        return floatBuffer;
    }

    @NonNull
    private List<String> loadDictionary(@NonNull Context context, @NonNull String assetPath) throws Exception {
        List<String> dict = new ArrayList<>();
        // Index 0 in CTC is the blank token
        dict.add("");

        try (InputStream is = context.getAssets().open(assetPath);
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                dict.add(line);
            }
        }

        // Add space token at the end if not present
        if (!dict.contains(" ")) {
            dict.add(" ");
        }

        return dict;
    }

    @NonNull
    private byte[] loadModelBytes(@NonNull Context context, @NonNull String assetPath) throws Exception {
        try (InputStream is = context.getAssets().open(assetPath);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) {
                bos.write(buffer, 0, read);
            }
            return bos.toByteArray();
        }
    }

    @Override
    public void close() {
        try {
            if (ortSession != null) {
                ortSession.close();
                ortSession = null;
            }
            if (ortEnvironment != null) {
                ortEnvironment.close();
                ortEnvironment = null;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error closing ONNX runtime resources", e);
        }
    }
}
