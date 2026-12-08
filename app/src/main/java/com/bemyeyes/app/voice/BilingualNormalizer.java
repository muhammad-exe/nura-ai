package com.bemyeyes.app.voice;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Normalizes multilingual input across English, Urdu script (Perso-Arabic),
 * Roman Urdu, and phonetically spelled app names and action verbs.
 */
public class BilingualNormalizer {

    // Common Urdu script to Roman Urdu transliteration / phonetic mapping
    private static final Map<String, String> URDU_SCRIPT_MAP = new HashMap<>();

    // Common phonetic variations for app names
    private static final Map<String, String> APP_ALIASES = new HashMap<>();

    static {
        // App names in Urdu script
        URDU_SCRIPT_MAP.put("واٹس ایپ", "whatsapp");
        URDU_SCRIPT_MAP.put("واٹسایپ", "whatsapp");
        URDU_SCRIPT_MAP.put("یوٹیوب", "youtube");
        URDU_SCRIPT_MAP.put("یو ٹیوب", "youtube");
        URDU_SCRIPT_MAP.put("انسٹاگرام", "instagram");
        URDU_SCRIPT_MAP.put("گوگل میپس", "google maps");
        URDU_SCRIPT_MAP.put("گوگل میپ", "google maps");
        URDU_SCRIPT_MAP.put("میپس", "maps");
        URDU_SCRIPT_MAP.put("کیمرہ", "camera");
        URDU_SCRIPT_MAP.put("گیلری", "gallery");
        URDU_SCRIPT_MAP.put("سیٹنگز", "settings");
        URDU_SCRIPT_MAP.put("سیٹنگ", "settings");
        URDU_SCRIPT_MAP.put("فون", "phone");
        URDU_SCRIPT_MAP.put("میسج", "message");
        URDU_SCRIPT_MAP.put("کروم", "chrome");
        URDU_SCRIPT_MAP.put("فیس بک", "facebook");
        URDU_SCRIPT_MAP.put("ٹارچ", "torch");
        URDU_SCRIPT_MAP.put("ریڈر", "reader");
        URDU_SCRIPT_MAP.put("ہسٹری", "history");
        URDU_SCRIPT_MAP.put("ریمائنڈر", "reminder");

        // Action verbs in Urdu script
        URDU_SCRIPT_MAP.put("کھولو", "kholo");
        URDU_SCRIPT_MAP.put("کھول دو", "khol do");
        URDU_SCRIPT_MAP.put("کھولیں", "kholein");
        URDU_SCRIPT_MAP.put("چلاؤ", "chalao");
        URDU_SCRIPT_MAP.put("چلا دو", "chala do");
        URDU_SCRIPT_MAP.put("بند کرو", "band karo");
        URDU_SCRIPT_MAP.put("روکو", "ruko");
        URDU_SCRIPT_MAP.put("منسوخ کرو", "cancel");
        URDU_SCRIPT_MAP.put("بھیجو", "bhejo");
        URDU_SCRIPT_MAP.put("میسج کرو", "message karo");
        URDU_SCRIPT_MAP.put("دکھاؤ", "dikhao");
        URDU_SCRIPT_MAP.put("آن کرو", "on karo");
        URDU_SCRIPT_MAP.put("آف کرو", "off karo");
        URDU_SCRIPT_MAP.put("تلاش کرو", "search karo");
        URDU_SCRIPT_MAP.put("ڈھونڈو", "search karo");
        URDU_SCRIPT_MAP.put("مدد", "help");
        URDU_SCRIPT_MAP.put("گھر", "ghar");
        URDU_SCRIPT_MAP.put("راستہ", "rasta");

        // Roman Urdu phonetic variations for App Names
        APP_ALIASES.put("wat sap", "whatsapp");
        APP_ALIASES.put("whatsap", "whatsapp");
        APP_ALIASES.put("what's app", "whatsapp");
        APP_ALIASES.put("whats app", "whatsapp");
        APP_ALIASES.put("watsapp", "whatsapp");
        APP_ALIASES.put("vatsapp", "whatsapp");
        APP_ALIASES.put("vat sap", "whatsapp");

        APP_ALIASES.put("you tube", "youtube");
        APP_ALIASES.put("yutub", "youtube");
        APP_ALIASES.put("utube", "youtube");
        APP_ALIASES.put("u tube", "youtube");

        APP_ALIASES.put("insta", "instagram");
        APP_ALIASES.put("insta gram", "instagram");

        APP_ALIASES.put("g maps", "google maps");
        APP_ALIASES.put("g map", "google maps");
        APP_ALIASES.put("map", "maps");
        APP_ALIASES.put("google map", "google maps");

        APP_ALIASES.put("fb", "facebook");
        APP_ALIASES.put("face book", "facebook");

        APP_ALIASES.put("playstore", "play store");
        APP_ALIASES.put("google play", "play store");
        APP_ALIASES.put("play store", "play store");

        APP_ALIASES.put("flashlight", "torch");
        APP_ALIASES.put("flash light", "torch");
        APP_ALIASES.put("batti", "torch");
    }

    /**
     * Cleans and normalizes text into standard phonetic tokens.
     */
    public static String normalize(String rawInput) {
        if (rawInput == null) {
            return "";
        }

        String text = rawInput.trim();
        if (text.isEmpty()) {
            return "";
        }

        // Replace Urdu script phrases with standardized Roman tokens
        for (Map.Entry<String, String> entry : URDU_SCRIPT_MAP.entrySet()) {
            text = text.replace(entry.getKey(), entry.getValue());
        }

        // Remove punctuation while preserving alphanumeric characters and Urdu letters
        text = text.replaceAll("[^\\p{L}\\p{Nd}\\s]", " ")
                   .toLowerCase(Locale.US)
                   .replaceAll("\\s+", " ")
                   .trim();

        // Standardize common multi-word app alias spellings
        for (Map.Entry<String, String> entry : APP_ALIASES.entrySet()) {
            text = replaceWholePhrase(text, entry.getKey(), entry.getValue());
        }

        return text;
    }

    /**
     * Checks if input contains Urdu characters (Perso-Arabic block).
     */
    public static boolean containsUrduScript(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            // Arabic / Urdu unicode range
            if (c >= '\u0600' && c <= '\u06FF') {
                return true;
            }
        }
        return false;
    }

    private static String replaceWholePhrase(String source, String phrase, String replacement) {
        String target = " " + phrase + " ";
        String with = " " + replacement + " ";
        String padded = " " + source + " ";
        if (padded.contains(target)) {
            padded = padded.replace(target, with);
            return padded.trim();
        }
        if (source.equals(phrase)) {
            return replacement;
        }
        if (source.startsWith(phrase + " ")) {
            source = replacement + source.substring(phrase.length());
        }
        if (source.endsWith(" " + phrase)) {
            source = source.substring(0, source.length() - phrase.length()) + replacement;
        }
        return source.trim();
    }
}
