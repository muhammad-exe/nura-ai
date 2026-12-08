package com.bemyeyes.app.voice;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Encapsulates Android SpeechRecognizer lifecycle, audio level updates,
 * multilingual recognition (English & Urdu), error mapping, and safety constraints.
 */
public class SpeechManager {

    private static final String TAG = "SpeechManager";

    public interface SpeechRecognitionCallback {
        void onListeningStarted();
        void onRmsChanged(float rmsdB);
        void onSpeechEndOfInput();
        void onResults(String recognizedText);
        void onError(int errorCode, String errorMessage);
    }

    private final Context context;
    private final Handler mainHandler;
    private SpeechRecognizer speechRecognizer;
    private SpeechRecognitionCallback callback;
    private boolean isListening = false;
    private String preferredLanguage = "auto"; // "en", "ur", or "auto"

    public SpeechManager(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setCallback(SpeechRecognitionCallback callback) {
        this.callback = callback;
    }

    public void setPreferredLanguage(String lang) {
        this.preferredLanguage = (lang != null) ? lang : "auto";
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    /**
     * Checks if speech recognition services are available on the device.
     */
    public boolean isRecognitionAvailable() {
        return SpeechRecognizer.isRecognitionAvailable(context);
    }

    /**
     * Begins listening for voice commands.
     */
    public synchronized void startListening() {
        mainHandler.post(() -> {
            if (isListening) {
                Log.d(TAG, "Already listening; canceling previous session before restart");
                if (speechRecognizer != null) {
                    try {
                        speechRecognizer.cancel();
                    } catch (Exception ignored) {}
                }
                isListening = false;
            }

            if (!isRecognitionAvailable()) {
                if (callback != null) {
                    callback.onError(
                            SpeechRecognizer.ERROR_CLIENT,
                            "Speech recognition service is not available on this device."
                    );
                }
                return;
            }

            try {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context);
                    attachRecognitionListener();
                }

                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);

                // Configure language preference
                if ("ur".equalsIgnoreCase(preferredLanguage)) {
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ur-PK");
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ur-PK");
                } else if ("en".equalsIgnoreCase(preferredLanguage)) {
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US");
                } else {
                    // Auto: default to system locale, or allow multilingual recognition
                    intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag());
                }

                // Prefer offline recognition if supported on the device
                intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
                intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName());
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);

                speechRecognizer.startListening(intent);
            } catch (Exception e) {
                isListening = false;
                cleanupRecognizer();
                Log.e(TAG, "Failed to start SpeechRecognizer", e);
                if (callback != null) {
                    callback.onError(SpeechRecognizer.ERROR_CLIENT, "Unable to start speech recognition.");
                }
            }
        });
    }

    private void attachRecognitionListener() {
        if (speechRecognizer == null) return;
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override
            public void onReadyForSpeech(Bundle params) {
                isListening = true;
                if (callback != null) {
                    callback.onListeningStarted();
                }
            }

            @Override
            public void onBeginningOfSpeech() {
                Log.d(TAG, "Speech input began");
            }

            @Override
            public void onRmsChanged(float rmsdB) {
                if (callback != null) {
                    callback.onRmsChanged(rmsdB);
                }
            }

            @Override
            public void onBufferReceived(byte[] buffer) {
            }

            @Override
            public void onEndOfSpeech() {
                isListening = false;
                if (callback != null) {
                    callback.onSpeechEndOfInput();
                }
            }

            @Override
            public void onError(int error) {
                isListening = false;
                String message = getErrorMessage(error);
                Log.w(TAG, "Speech recognition error (" + error + "): " + message);
                if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
                    cleanupRecognizer();
                }
                if (callback != null) {
                    callback.onError(error, message);
                }
            }

            @Override
            public void onResults(Bundle results) {
                isListening = false;
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String topMatch = (matches != null && !matches.isEmpty()) ? matches.get(0) : "";
                if (callback != null) {
                    callback.onResults(topMatch);
                }
            }

            @Override
            public void onPartialResults(Bundle partialResults) {
            }

            @Override
            public void onEvent(int eventType, Bundle params) {
            }
        });
    }

    /**
     * Stops listening and waits for final transcription.
     */
    public synchronized void stopListening() {
        mainHandler.post(() -> {
            if (speechRecognizer != null && isListening) {
                try {
                    speechRecognizer.stopListening();
                } catch (Exception e) {
                    Log.w(TAG, "Error stopping speech recognizer", e);
                }
            }
            isListening = false;
        });
    }

    /**
     * Cancels active recognition immediately.
     */
    public synchronized void cancel() {
        mainHandler.post(() -> {
            if (speechRecognizer != null) {
                try {
                    speechRecognizer.cancel();
                } catch (Exception e) {
                    Log.w(TAG, "Error canceling speech recognizer", e);
                }
            }
            isListening = false;
        });
    }

    /**
     * Completely cleans up speech recognizer resources.
     */
    public synchronized void destroy() {
        mainHandler.post(() -> {
            cancel();
            cleanupRecognizer();
        });
    }

    private void cleanupRecognizer() {
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception e) {
                Log.w(TAG, "Error destroying speech recognizer", e);
            }
            speechRecognizer = null;
        }
    }

    public boolean isListening() {
        return isListening;
    }

    private String getErrorMessage(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_AUDIO:
                return "Audio recording error. Please check microphone hardware.";
            case SpeechRecognizer.ERROR_CLIENT:
                return "Client side speech recognition error.";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Microphone permission is required to listen to voice commands.";
            case SpeechRecognizer.ERROR_NETWORK:
                return "Network connection error occurred during recognition.";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "Network request timed out. Please try again.";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "No matching speech detected. Please speak clearly.";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY:
                return "Speech recognizer is busy. Please wait a moment.";
            case SpeechRecognizer.ERROR_SERVER:
                return "Speech recognition server error. Please retry.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "No speech was heard. Please tap the microphone and speak.";
            default:
                return "Voice recognition error (" + errorCode + "). Please try again.";
        }
    }
}
