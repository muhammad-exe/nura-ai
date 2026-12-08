package com.bemyeyes.app.voice;

/**
 * Visual and operational states of the Voice Assistant.
 */
public enum VoiceState {
    /** Waiting for user interaction. Microphone is inactive. */
    IDLE,

    /** Active listening for user speech via SpeechRecognizer. */
    LISTENING,

    /** Audio captured; transcribing and matching command. */
    PROCESSING,

    /** Assistant is reading response or guidance via TextToSpeech. */
    SPEAKING,

    /** An error occurred (e.g. recognition timeout, network, permission). */
    ERROR
}
