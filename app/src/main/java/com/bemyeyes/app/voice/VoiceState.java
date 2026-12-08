package com.bemyeyes.app.voice;

/**
 * Visual and operational states of the Voice Assistant.
 *
 * Unified State Machine flow:
 * IDLE -> WAKE_WORD_LISTENING -> COMMAND_LISTENING -> PROCESSING -> THINKING ->
 * SPEAKING -> WAITING_FOR_SELECTION -> WAITING_FOR_CONFIRMATION -> EXECUTING ->
 * CANCELLED -> ERROR
 */
public enum VoiceState {
    /** Waiting for user interaction. Microphone is inactive. */
    IDLE,

    /** Active background listening for the "BeMyEyes" wake-word. */
    WAKE_WORD_LISTENING,

    /** Active listening for speech recognition command input via SpeechRecognizer. */
    COMMAND_LISTENING,

    /** Active listening alias for backward compatibility. */
    LISTENING,

    /** Audio captured; transcribing and matching command. */
    PROCESSING,

    /** Waiting for AI provider (Gemini / Groq) to evaluate query. Microphone is inactive. */
    THINKING,

    /** Assistant is reading response or guidance via TextToSpeech. */
    SPEAKING,

    /** Awaiting user to select among multiple contact candidates or phone numbers. */
    WAITING_FOR_SELECTION,

    /** Awaiting user confirmation ("Haan", "Yes", "Ji") before executing sensitive phone action. */
    WAITING_FOR_CONFIRMATION,

    /** Executing confirmed phone, WhatsApp, or navigation action. */
    EXECUTING,

    /** User cancelled action or confirmation timed out. */
    CANCELLED,

    /** An error occurred (e.g. recognition timeout, network, permission). */
    ERROR;

    /**
     * Checks if this state represents an active speech recognition listening state.
     */
    public boolean isListening() {
        return this == LISTENING || this == COMMAND_LISTENING;
    }
}
