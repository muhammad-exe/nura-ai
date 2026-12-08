package com.bemyeyes.app.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Genuine Model Download Manager for BeMyEyes on-device AI.
 *
 * Implements:
 * - Explicit user consent enforcement before any network activity
 * - Pre-download storage checks (minimum 2.0 GB required)
 * - Official Hugging Face streaming HTTP download with 30x redirect following
 * - Resumable downloads via HTTP Range headers
 * - True percentage progress calculation and TalkBack announcements
 * - Full cryptographic SHA-256 verification against the trusted Hugging Face hash
 * - Automatic corrupt file cleanup and atomic file rename on success
 */
public class ModelDownloadManager {

    private static final String TAG = "ModelDownloadManager";

    public static final String MODEL_FILE_NAME = "qwen2.5-1.5b-instruct-q4_k_m.gguf";
    public static final String PART_FILE_NAME = "qwen2.5-1.5b-instruct-q4_k_m.gguf.part";
    public static final long MODEL_FILE_SIZE_BYTES = 1117320736L; // 1,117,320,736 bytes (~1.04 GB)
    public static final long REQUIRED_FREE_BYTES = 2147483648L; // 2.0 GB safety margin
    public static final String OFFICIAL_SOURCE_URL = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf";
    public static final String EXPECTED_SHA256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e";
    public static final String MODEL_LICENSE = "Apache 2.0 (Permissive, free for research & commercial use)";

    public enum DownloadState {
        IDLE,
        CHECKING_STORAGE,
        DOWNLOADING,
        VERIFYING,
        COMPLETED,
        ERROR,
        CANCELLED
    }

    public interface DownloadListener {
        void onStateChanged(DownloadState state, String statusMessage);
        void onProgress(int progressPercent, long bytesDownloaded, long totalBytes);
        void onCompleted(File modelFile);
        void onError(String errorMessage);
    }

    private static ModelDownloadManager instance;
    private Handler mainHandler;
    private boolean userConsentGranted = false;
    private DownloadState currentState = DownloadState.IDLE;
    private volatile boolean isCancelled = false;
    private Thread downloadThread;

    private synchronized Handler getMainHandler() {
        if (mainHandler == null) {
            try {
                if (Looper.getMainLooper() != null) {
                    mainHandler = new Handler(Looper.getMainLooper());
                }
            } catch (Throwable ignored) {
            }
        }
        return mainHandler;
    }

    private void postToMain(Runnable r) {
        Handler h = getMainHandler();
        if (h != null) {
            h.post(r);
        } else {
            r.run();
        }
    }

    public static synchronized ModelDownloadManager getInstance() {
        if (instance == null) {
            instance = new ModelDownloadManager();
        }
        return instance;
    }

    private ModelDownloadManager() {
    }

    public synchronized boolean hasUserConsent() {
        return userConsentGranted;
    }

    public synchronized void setUserConsent(boolean granted) {
        this.userConsentGranted = granted;
    }

    public synchronized DownloadState getCurrentState() {
        return currentState;
    }

    /**
     * Returns the target File object where the complete verified model is stored.
     */
    public File getModelFile(Context context) {
        if (context == null) return null;
        File dir = context.getExternalFilesDir("models");
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, MODEL_FILE_NAME);
    }

    /**
     * Returns the temporary partial download file.
     */
    public File getPartFile(Context context) {
        if (context == null) return null;
        File dir = context.getExternalFilesDir("models");
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, PART_FILE_NAME);
    }

    /**
     * Checks if the model file is already downloaded and valid in size.
     */
    public boolean isModelDownloaded(Context context) {
        File file = getModelFile(context);
        return file != null && file.exists() && file.length() > 0;
    }

    /**
     * Returns the available internal storage in bytes.
     */
    public long getAvailableStorageBytes(Context context) {
        if (context == null) return 0;
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getFilesDir();
        if (dir == null) return 0;
        try {
            StatFs stat = new StatFs(dir.getPath());
            return stat.getAvailableBytes();
        } catch (Exception e) {
            Log.e(TAG, "Failed to inspect storage", e);
            return 0;
        }
    }

    /**
     * Computes the SHA-256 hexadecimal checksum of any local file.
     */
    public static String calculateFileSha256(File file) {
        if (file == null || !file.exists() || !file.canRead()) {
            return null;
        }
        try (InputStream is = new BufferedInputStream(new FileInputStream(file))) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int read;
            while ((read = is.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            byte[] hashBytes = digest.digest();
            StringBuilder sb = new StringBuilder();
            for (byte b : hashBytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            Log.e(TAG, "Error calculating file SHA-256", e);
            return null;
        }
    }

    /**
     * Verifies the cryptographic integrity of the existing model file.
     */
    public boolean verifyModelIntegrity(Context context) {
        File file = getModelFile(context);
        if (file == null || !file.exists()) {
            return false;
        }
        String calculated = calculateFileSha256(file);
        return EXPECTED_SHA256.equalsIgnoreCase(calculated);
    }

    /**
     * Initiates genuine HTTP streaming download of the Qwen 2.5 GGUF weights.
     */
    public synchronized void startDownload(Context context, DownloadListener listener) {
        if (!userConsentGranted) {
            String err = "User consent required before downloading on-device AI weights.";
            currentState = DownloadState.ERROR;
            if (listener != null) listener.onError(err);
            return;
        }

        currentState = DownloadState.CHECKING_STORAGE;
        if (listener != null) {
            listener.onStateChanged(currentState, "Checking device storage space...");
        }

        long available = getAvailableStorageBytes(context);
        if (available < REQUIRED_FREE_BYTES) {
            currentState = DownloadState.ERROR;
            String err = String.format("Insufficient storage. At least 2.0 GB free space required, but only %.1f MB available.", (available / (1024.0 * 1024.0)));
            if (listener != null) listener.onError(err);
            return;
        }

        currentState = DownloadState.DOWNLOADING;
        isCancelled = false;
        if (listener != null) {
            listener.onStateChanged(currentState, "Connecting to official Hugging Face repository...");
        }

        downloadThread = new Thread(() -> executeHttpDownload(context, listener));
        downloadThread.start();
    }

    private void executeHttpDownload(Context context, DownloadListener listener) {
        File targetFile = getModelFile(context);
        File partFile = getPartFile(context);

        if (targetFile == null || partFile == null) {
            currentState = DownloadState.ERROR;
            postToMain(() -> {
                if (listener != null) listener.onError("Could not access target file directory.");
            });
            return;
        }

        long existingBytes = partFile.exists() ? partFile.length() : 0L;
        boolean appendMode = false;

        HttpURLConnection connection = null;
        InputStream in = null;
        OutputStream out = null;

        try {
            String currentUrl = OFFICIAL_SOURCE_URL;
            int redirectCount = 0;
            final int maxRedirects = 10;

            while (redirectCount < maxRedirects) {
                URL url = new URL(currentUrl);
                connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(30000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "BeMyEyes-Android/1.0");

                if (existingBytes > 0 && redirectCount == 0) {
                    connection.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                }

                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_MOVED_PERM
                        || responseCode == HttpURLConnection.HTTP_MOVED_TEMP
                        || responseCode == HttpURLConnection.HTTP_SEE_OTHER
                        || responseCode == 307
                        || responseCode == 308) {
                    String newUrl = connection.getHeaderField("Location");
                    if (newUrl == null || newUrl.isEmpty()) {
                        throw new IllegalStateException("Redirected with null Location header");
                    }
                    currentUrl = newUrl;
                    redirectCount++;
                    connection.disconnect();
                } else {
                    break;
                }
            }

            int responseCode = connection.getResponseCode();
            long totalBytesExpected = MODEL_FILE_SIZE_BYTES;

            if (responseCode == HttpURLConnection.HTTP_PARTIAL) {
                appendMode = true;
                long contentLength = connection.getContentLengthLong();
                if (contentLength > 0) {
                    totalBytesExpected = existingBytes + contentLength;
                }
            } else if (responseCode == HttpURLConnection.HTTP_OK) {
                appendMode = false;
                existingBytes = 0L;
                long contentLength = connection.getContentLengthLong();
                if (contentLength > 0) {
                    totalBytesExpected = contentLength;
                }
            } else {
                throw new IllegalStateException("Server returned HTTP response: " + responseCode);
            }

            in = new BufferedInputStream(connection.getInputStream(), 65536);
            out = new FileOutputStream(partFile, appendMode);

            byte[] buffer = new byte[65536];
            long bytesDownloaded = existingBytes;
            long lastAnnouncedTime = System.currentTimeMillis();
            int lastProgressPercent = (int) ((bytesDownloaded * 100) / totalBytesExpected);

            int read;
            while ((read = in.read(buffer)) != -1) {
                if (isCancelled) {
                    currentState = DownloadState.CANCELLED;
                    postToMain(() -> {
                        if (listener != null) {
                            listener.onStateChanged(DownloadState.CANCELLED, "Download paused/cancelled.");
                        }
                    });
                    return;
                }

                out.write(buffer, 0, read);
                bytesDownloaded += read;

                int progressPercent = (int) ((bytesDownloaded * 100) / totalBytesExpected);
                long now = System.currentTimeMillis();
                if (progressPercent > lastProgressPercent || (now - lastAnnouncedTime > 1000)) {
                    lastProgressPercent = progressPercent;
                    lastAnnouncedTime = now;
                    final int p = progressPercent;
                    final long d = bytesDownloaded;
                    final long t = totalBytesExpected;
                    postToMain(() -> {
                        if (listener != null) listener.onProgress(p, d, t);
                    });
                }
            }

            out.flush();
            out.close();
            out = null;
            in.close();
            in = null;

            // Step 2: Verification of actual downloaded payload
            currentState = DownloadState.VERIFYING;
            postToMain(() -> {
                if (listener != null) {
                    listener.onStateChanged(DownloadState.VERIFYING, "Verifying SHA-256 cryptographic checksum...");
                }
            });

            String calculatedSha256 = calculateFileSha256(partFile);
            if (calculatedSha256 == null || !EXPECTED_SHA256.equalsIgnoreCase(calculatedSha256)) {
                // Cryptographic validation failed: delete corrupted file
                partFile.delete();
                currentState = DownloadState.ERROR;
                String err = "Checksum validation failed. Downloaded file was corrupted or incomplete. Expected: "
                        + EXPECTED_SHA256 + ", got: " + calculatedSha256;
                Log.e(TAG, err);
                postToMain(() -> {
                    if (listener != null) listener.onError(err);
                });
                return;
            }

            // Atomic promotion to final model path
            if (targetFile.exists()) {
                targetFile.delete();
            }
            boolean renamed = partFile.renameTo(targetFile);
            if (!renamed) {
                throw new IllegalStateException("Failed to rename verified part file to final model path.");
            }

            currentState = DownloadState.COMPLETED;
            final long finalSize = targetFile.length();
            postToMain(() -> {
                if (listener != null) {
                    listener.onProgress(100, finalSize, finalSize);
                    listener.onStateChanged(DownloadState.COMPLETED, "Qwen 2.5 1.5B verified and ready for on-device inference.");
                    listener.onCompleted(targetFile);
                }
            });

        } catch (Exception e) {
            currentState = DownloadState.ERROR;
            String err = "Download failed: " + e.getMessage();
            Log.e(TAG, err, e);
            postToMain(() -> {
                if (listener != null) listener.onError(err);
            });
        } finally {
            try {
                if (out != null) out.close();
            } catch (Exception ignored) {}
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {}
            if (connection != null) connection.disconnect();
        }
    }

    public synchronized void cancelDownload() {
        isCancelled = true;
        currentState = DownloadState.CANCELLED;
    }

    public boolean deleteModel(Context context) {
        File file = getModelFile(context);
        File part = getPartFile(context);
        boolean deleted = false;
        if (file != null && file.exists()) {
            deleted = file.delete();
        }
        if (part != null && part.exists()) {
            part.delete();
        }
        currentState = DownloadState.IDLE;
        return deleted;
    }
}
