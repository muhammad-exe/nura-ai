package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.voice.BilingualNormalizer;

import org.junit.Test;

/**
 * Unit tests verifying multilingual normalization across Urdu script,
 * Roman Urdu, and English phonetic variations.
 */
public class BilingualNormalizerTest {

    @Test
    public void testUrduScriptNormalization() {
        assertEquals("whatsapp kholo", BilingualNormalizer.normalize("واٹس ایپ کھولو"));
        assertEquals("youtube kholo", BilingualNormalizer.normalize("یوٹیوب کھولو"));
        assertEquals("instagram khol do", BilingualNormalizer.normalize("انسٹاگرام کھول دو"));
        assertEquals("torch on karo", BilingualNormalizer.normalize("ٹارچ آن کرو"));
        assertEquals("cancel", BilingualNormalizer.normalize("منسوخ کرو"));
    }

    @Test
    public void testPhoneticAppAliases() {
        assertEquals("whatsapp kholo", BilingualNormalizer.normalize("wat sap kholo"));
        assertEquals("whatsapp open karo", BilingualNormalizer.normalize("watsapp open karo"));
        assertEquals("youtube chalao", BilingualNormalizer.normalize("yutub chalao"));
        assertEquals("youtube search karo", BilingualNormalizer.normalize("utube search karo"));
        assertEquals("google maps chalao", BilingualNormalizer.normalize("g maps chalao"));
        assertEquals("torch on karo", BilingualNormalizer.normalize("flashlight on karo"));
    }

    @Test
    public void testUrduScriptDetection() {
        assertTrue(BilingualNormalizer.containsUrduScript("واٹس ایپ"));
        assertTrue(BilingualNormalizer.containsUrduScript("یہ اردو ہے"));
        assertFalse(BilingualNormalizer.containsUrduScript("WhatsApp kholo"));
        assertFalse(BilingualNormalizer.containsUrduScript("Open YouTube"));
    }
}
