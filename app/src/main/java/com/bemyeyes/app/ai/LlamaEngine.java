package com.bemyeyes.app.ai;

import android.util.Log;

import java.io.File;

/**
 * Genuine Native llama.cpp JNI wrapper for BeMyEyes.
 *
 * Interfaces directly with ARM64 llama.cpp native library to run quantized GGUF models
 * (specifically Qwen 2.5 1.5B Instruct Q4_K_M) on-device.
 *
 * Enforces:
 * - Genuine native inference (no simulated responses)
 * - Clear error reporting when native library or model weights are missing
 * - Safe memory lifecycle and execution thread management
 */
public class LlamaEngine {

    private static final String TAG = "LlamaEngine";
    private static boolean isNativeLibraryLoaded = false;
    private static String nativeLoadError = "";

    static {
        try {
            System.loadLibrary("llama-android");
            isNativeLibraryLoaded = true;
        } catch (Throwable e) {
            isNativeLibraryLoaded = false;
            nativeLoadError = e.getMessage() != null ? e.getMessage() : e.toString();
        }
    }

    public enum ModelState {
        NOT_LOADED,
        LOADING,
        READY,
        GENERATING,
        ERROR
    }

    public interface GenerationCallback {
        void onToken(String token);
        void onComplete(String fullResponse);
        void onError(String errorMessage);
    }

    public interface TokenBridge {
        void onTokenChunk(String chunk);
    }

    private final Object lifecycleLock = new Object();
    private final java.util.concurrent.atomic.AtomicBoolean isGenerating = new java.util.concurrent.atomic.AtomicBoolean(false);

    private ModelState state = ModelState.NOT_LOADED;
    private volatile long nativeHandle = 0;
    private volatile boolean stopRequested = false;
    private String lastErrorMessage = "";

    public boolean isNativeLibraryAvailable() {
        return isNativeLibraryLoaded;
    }

    public String getNativeLoadError() {
        return nativeLoadError;
    }

    public ModelState getState() {
        synchronized (lifecycleLock) {
            return state;
        }
    }

    public String getLastErrorMessage() {
        synchronized (lifecycleLock) {
            return lastErrorMessage;
        }
    }

    public boolean isGenerating() {
        return isGenerating.get();
    }

    /**
     * Initializes the GGUF model from the specified file path using native llama.cpp.
     *
     * @param modelPath Absolute file path to the .gguf model weights
     * @param nThreads  Number of CPU execution threads (recommended: 4 for Helio G90)
     * @param nCtx      Context window size (recommended: 1536)
     * @return true if initialized successfully, false otherwise
     */
    public boolean loadModel(String modelPath, int nThreads, int nCtx) {
        if (modelPath == null || modelPath.trim().isEmpty()) {
            synchronized (lifecycleLock) {
                state = ModelState.ERROR;
                lastErrorMessage = "Model path cannot be null or empty";
            }
            return false;
        }

        File modelFile = new File(modelPath);
        if (!modelFile.exists() || modelFile.length() == 0) {
            synchronized (lifecycleLock) {
                state = ModelState.ERROR;
                lastErrorMessage = "Model file does not exist at: " + modelPath;
            }
            return false;
        }

        if (!isNativeLibraryLoaded) {
            synchronized (lifecycleLock) {
                state = ModelState.ERROR;
                lastErrorMessage = "Native llama.cpp library (libllama-android.so) is not loaded: " + nativeLoadError;
            }
            Log.e(TAG, lastErrorMessage);
            return false;
        }

        synchronized (lifecycleLock) {
            state = ModelState.LOADING;
            stopRequested = false;

            try {
                nativeHandle = nativeInitModel(modelPath, nThreads, nCtx);
                if (nativeHandle != 0) {
                    state = ModelState.READY;
                    lastErrorMessage = "";
                    Log.i(TAG, "Model loaded successfully via native JNI. Handle: " + nativeHandle);
                    return true;
                } else {
                    state = ModelState.ERROR;
                    lastErrorMessage = "Native JNI initialization returned null handle (invalid model format or insufficient memory)";
                    Log.e(TAG, lastErrorMessage);
                    return false;
                }
            } catch (Throwable t) {
                state = ModelState.ERROR;
                lastErrorMessage = "Native exception loading model: " + t.getMessage();
                Log.e(TAG, lastErrorMessage, t);
                return false;
            }
        }
    }

    /**
     * Generates a conversational response to the given prompt using genuine on-device inference.
     * Non-blocking to requestStop() — does NOT hold monitor lock during native execution.
     */
    public String generate(String prompt, int maxTokens, float temperature, GenerationCallback callback) {
        TokenBridge bridge = (callback != null) ? callback::onToken : null;
        String result = generate(prompt, maxTokens, temperature, bridge);
        if (callback != null) {
            if (result != null && (result.startsWith("Cannot generate") || result.startsWith("Error:"))) {
                callback.onError(result);
            } else {
                callback.onComplete(result);
            }
        }
        return result;
    }

    /**
     * Generates a conversational response streaming tokens incrementally via TokenBridge.
     */
    public String generate(String prompt, int maxTokens, float temperature, TokenBridge tokenBridge) {
        if (!isGenerating.compareAndSet(false, true)) {
            String err = "Cannot generate: inference is already active on this engine";
            return err;
        }

        long handle;
        synchronized (lifecycleLock) {
            if (state != ModelState.READY || nativeHandle == 0) {
                isGenerating.set(false);
                String err = "Cannot generate: model is not ready (state: " + state + ", handle: " + nativeHandle + ")";
                return err;
            }
            handle = nativeHandle;
            state = ModelState.GENERATING;
            stopRequested = false;
        }

        try {
            Log.i(TAG, "generate: starting native inference. Prompt length: " + (prompt != null ? prompt.length() : 0) + ", maxTokens: " + maxTokens);
            long startMs = System.currentTimeMillis();
            String result = nativeGenerate(handle, prompt, maxTokens, temperature, tokenBridge);
            long elapsedMs = System.currentTimeMillis() - startMs;
            Log.i(TAG, "generate: native inference completed in " + elapsedMs + " ms. Output: " + result);
            synchronized (lifecycleLock) {
                if (state == ModelState.GENERATING) {
                    state = ModelState.READY;
                }
            }
            return result;
        } catch (Throwable t) {
            synchronized (lifecycleLock) {
                state = ModelState.ERROR;
                lastErrorMessage = "Native generation failure: " + t.getMessage();
            }
            Log.e(TAG, lastErrorMessage, t);
            return lastErrorMessage;
        } finally {
            isGenerating.set(false);
            synchronized (lifecycleLock) {
                lifecycleLock.notifyAll();
            }
        }
    }

    /**
     * Lock-free, non-blocking request to stop in-flight native generation immediately.
     */
    public void requestStop() {
        stopRequested = true;
        long handle = this.nativeHandle;
        if (isNativeLibraryLoaded && handle != 0) {
            try {
                nativeStop(handle);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Safely frees model resources after ensuring active generation has exited.
     */
    public void freeModel() {
        requestStop();
        synchronized (lifecycleLock) {
            long start = System.currentTimeMillis();
            while (isGenerating.get() && (System.currentTimeMillis() - start < 2000)) {
                try {
                    lifecycleLock.wait(50);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            long handle = nativeHandle;
            nativeHandle = 0;
            state = ModelState.NOT_LOADED;
            if (isNativeLibraryLoaded && handle != 0) {
                try {
                    nativeFreeModel(handle);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // Native JNI method declarations
    private native long nativeInitModel(String modelPath, int numThreads, int contextSize);
    private native String nativeGenerate(long handle, String prompt, int maxTokens, float temperature, Object callback);
    private native void nativeStop(long handle);
    private native void nativeFreeModel(long handle);
}
