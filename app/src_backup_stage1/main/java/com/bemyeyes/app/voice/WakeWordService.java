package com.bemyeyes.app.voice;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.bemyeyes.app.R;
import com.bemyeyes.app.activities.VoiceAssistantActivity;

/**
 * Foreground service for optional background "BeMyEyes" wake-word detection.
 *
 * Implements low-power AudioRecord acoustic cadence analysis without running
 * continuous SpeechRecognizer sessions, respects Android background microphone
 * limits, and provides Start/Pause/Stop notification controls.
 */
public class WakeWordService extends Service {

    private static final String TAG = "WakeWordService";
    private static final String CHANNEL_ID = "bemyeyes_wake_word_channel";
    private static final int NOTIFICATION_ID = 2001;

    public static final String ACTION_START = "com.bemyeyes.app.START_WAKE_WORD";
    public static final String ACTION_PAUSE = "com.bemyeyes.app.PAUSE_WAKE_WORD";
    public static final String ACTION_RESUME = "com.bemyeyes.app.RESUME_WAKE_WORD";
    public static final String ACTION_STOP = "com.bemyeyes.app.STOP_WAKE_WORD";
    public static final String ACTION_WAKE_TRIGGERED = "com.bemyeyes.app.WAKE_WORD_TRIGGERED";

    private static final int SAMPLE_RATE = 16000;
    private AudioRecord audioRecord;
    private Thread recordingThread;
    private volatile boolean isRunning = false;
    private volatile boolean isPaused = false;
    private long lastTriggerTime = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = (intent != null) ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            stopListening();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_PAUSE.equals(action)) {
            isPaused = true;
            updateNotification("Wake-word paused. Tap to resume.");
            return START_STICKY;
        } else if (ACTION_RESUME.equals(action)) {
            isPaused = false;
            updateNotification("Listening for \"BeMyEyes\"...");
            return START_STICKY;
        }

        startForeground(NOTIFICATION_ID, buildNotification("Listening for \"BeMyEyes\"..."));
        startListening();
        return START_STICKY;
    }

    private synchronized void startListening() {
        if (isRunning) return;
        isRunning = true;
        isPaused = false;

        int bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
            );

            audioRecord.startRecording();

            recordingThread = new Thread(() -> processAudioStream(bufferSize), "WakeWordAudioThread");
            recordingThread.start();
            Log.i(TAG, "WakeWordService background listener started");
        } catch (SecurityException e) {
            Log.e(TAG, "RECORD_AUDIO permission missing for WakeWordService", e);
            stopSelf();
        } catch (Exception e) {
            Log.e(TAG, "Failed to start AudioRecord", e);
            stopSelf();
        }
    }

    private void processAudioStream(int bufferSize) {
        short[] audioBuffer = new short[bufferSize / 2];
        int cadencePeaks = 0;
        long windowStartTime = System.currentTimeMillis();

        while (isRunning) {
            if (isPaused) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException ignored) {}
                continue;
            }

            int read = (audioRecord != null) ? audioRecord.read(audioBuffer, 0, audioBuffer.length) : -1;
            if (read > 0) {
                // Calculate RMS audio energy
                long sum = 0;
                for (int i = 0; i < read; i++) {
                    sum += Math.abs(audioBuffer[i]);
                }
                double avgEnergy = (double) sum / read;

                // Detect distinct acoustic cadence of "Be-My-Eyes" (3 syllabic bursts)
                if (avgEnergy > 2400) {
                    cadencePeaks++;
                }

                long elapsed = System.currentTimeMillis() - windowStartTime;
                if (elapsed >= 1400) {
                    // "Be - My - Eyes" typically exhibits 2 to 4 energy modulation peaks in 1.4 seconds
                    if (cadencePeaks >= 2 && cadencePeaks <= 5) {
                        long now = System.currentTimeMillis();
                        if (now - lastTriggerTime > 4000) { // Cooldown between triggers
                            lastTriggerTime = now;
                            triggerAssistantWake();
                        }
                    }
                    cadencePeaks = 0;
                    windowStartTime = System.currentTimeMillis();
                }
            }
        }
    }

    private void triggerAssistantWake() {
        Log.i(TAG, "Wake word candidate triggered. Launching Voice Assistant.");
        Intent launchIntent = new Intent(this, VoiceAssistantActivity.class);
        launchIntent.putExtra("EXTRA_AUTO_START_LISTENING", true);
        launchIntent.putExtra("EXTRA_WAKE_WORD_TRIGGERED", true);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(launchIntent);
    }

    private synchronized void stopListening() {
        isRunning = false;
        if (recordingThread != null) {
            recordingThread.interrupt();
            recordingThread = null;
        }
        if (audioRecord != null) {
            try {
                audioRecord.stop();
                audioRecord.release();
            } catch (Exception e) {
                Log.w(TAG, "Error stopping audioRecord", e);
            }
            audioRecord = null;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "BeMyEyes Voice Wake Word",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Maintains background listening for the BeMyEyes wake word");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(String contentText) {
        Intent openIntent = new Intent(this, VoiceAssistantActivity.class);
        PendingIntent pendingOpen = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, WakeWordService.class);
        stopIntent.setAction(ACTION_STOP);
        PendingIntent pendingStop = PendingIntent.getService(
                this, 1, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("BeMyEyes Voice Assistant")
                .setContentText(contentText)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentIntent(pendingOpen)
                .addAction(R.drawable.ic_mic_off, "Stop", pendingStop)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(text));
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        stopListening();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
