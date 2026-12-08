package com.bemyeyes.app.voice;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strict offline wake-phrase detector and command extractor for Nura.
 *
 * Ensures that ONLY the exact wake phrase ("Nura", phonetic variants)
 * triggers assistant activation. Generic speech, background chatter, and commands spoken
 * without the wake phrase are strictly rejected.
 *
 * Also supports one-sentence multi-part utterances (Style B):
 * e.g. "Nura, WhatsApp kholo" -> matches wake phrase AND extracts trailing command "WhatsApp kholo".
 */
public class WakeWordDetector {

    // Regex pattern matching exact English wake phrase variations with word boundaries,
    // or Urdu script phonetic representations with whitespace/boundary flexibility.
    private static final Pattern WAKE_PHRASE_PATTERN = Pattern.compile(
            "(?i)(?:\\b(?:nura|nuraa|noora|nora|neura|noura|noor|nu\\s+ra|noo\\s+ra|new\\s+ra)\\b|(?:نورا|نورہ|نور))"
    );

    /**
     * Result of analyzing a spoken utterance.
     */
    public static class WakeWordResult {
        private final boolean isWakePhrase;
        private final String detectedPhrase;
        private final String trailingCommand;
        private final boolean hasCommand;

        public WakeWordResult(boolean isWakePhrase, String detectedPhrase, String trailingCommand, boolean hasCommand) {
            this.isWakePhrase = isWakePhrase;
            this.detectedPhrase = detectedPhrase;
            this.trailingCommand = (trailingCommand != null) ? trailingCommand.trim() : "";
            this.hasCommand = hasCommand && !this.trailingCommand.isEmpty();
        }

        public boolean isWakePhrase() {
            return isWakePhrase;
        }

        public String getDetectedPhrase() {
            return detectedPhrase;
        }

        public String getTrailingCommand() {
            return trailingCommand;
        }

        public boolean hasCommand() {
            return hasCommand;
        }

        @Override
        public String toString() {
            return "WakeWordResult{" +
                    "isWakePhrase=" + isWakePhrase +
                    ", detectedPhrase='" + detectedPhrase + '\'' +
                    ", trailingCommand='" + trailingCommand + '\'' +
                    ", hasCommand=" + hasCommand +
                    '}';
        }
    }

    /**
     * Analyzes raw recognized speech against the strict wake phrase specification.
     *
     * @param rawText Raw recognized text from SpeechRecognizer
     * @return WakeWordResult indicating if wake phrase matched and any trailing command.
     */
    public static WakeWordResult analyzeUtterance(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return new WakeWordResult(false, null, null, false);
        }

        Matcher matcher = WAKE_PHRASE_PATTERN.matcher(rawText);
        if (!matcher.find()) {
            // Wake phrase was not spoken. Reject immediately.
            return new WakeWordResult(false, null, null, false);
        }

        String matchedPhrase = matcher.group();
        int matchEnd = matcher.end();

        // Extract any words spoken after the wake phrase in the same utterance
        String trailing = "";
        if (matchEnd < rawText.length()) {
            trailing = rawText.substring(matchEnd).trim();
            // Clean all leading and trailing punctuation, symbols, and whitespace
            trailing = trailing.replaceAll("^[\\p{Punct}\\s]+", "")
                               .replaceAll("[\\p{Punct}\\s]+$", "")
                               .trim();
        }

        boolean hasCommand = !trailing.isEmpty();
        return new WakeWordResult(true, matchedPhrase, trailing, hasCommand);
    }

    /**
     * Helper to verify if an utterance is wake-only (Style A: e.g. "BeMyEyes").
     */
    public static boolean isWakeOnly(String rawText) {
        WakeWordResult result = analyzeUtterance(rawText);
        return result.isWakePhrase() && !result.hasCommand();
    }
}
