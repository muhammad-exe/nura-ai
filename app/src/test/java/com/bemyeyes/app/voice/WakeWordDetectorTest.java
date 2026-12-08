package com.bemyeyes.app.voice;

import org.junit.Test;

import static org.junit.Assert.*;

public class WakeWordDetectorTest {

    @Test
    public void testRejectsOrdinarySpeechAndUnrelatedCommands() {
        assertFalse(WakeWordDetector.analyzeUtterance("Hello").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("WhatsApp kholo").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("torch on karo").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Open YouTube").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("How are you today?").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Call Ali").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Kya time hua hai").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance(null).isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("   ").isWakePhrase());
    }

    @Test
    public void testRejectsSimilarSoundingNonWakePhrases() {
        // Words containing "eyes" or "eye" without "be/bee my"
        assertFalse(WakeWordDetector.analyzeUtterance("In my eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Close my eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Open my eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("Look into my eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("With my eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("I see blue eyes").isWakePhrase());
        assertFalse(WakeWordDetector.analyzeUtterance("My eyes hurt").isWakePhrase());
    }

    @Test
    public void testAcceptsExactWakePhraseAlone_StyleA() {
        // "BeMyEyes"
        WakeWordDetector.WakeWordResult r1 = WakeWordDetector.analyzeUtterance("BeMyEyes");
        assertTrue(r1.isWakePhrase());
        assertFalse(r1.hasCommand());
        assertEquals("", r1.getTrailingCommand());

        // "Be my eyes"
        WakeWordDetector.WakeWordResult r2 = WakeWordDetector.analyzeUtterance("Be my eyes");
        assertTrue(r2.isWakePhrase());
        assertFalse(r2.hasCommand());
        assertEquals("", r2.getTrailingCommand());

        // Case insensitivity & phonetic variants
        WakeWordDetector.WakeWordResult r3 = WakeWordDetector.analyzeUtterance("bemyeyes");
        assertTrue(r3.isWakePhrase());
        assertFalse(r3.hasCommand());

        WakeWordDetector.WakeWordResult r4 = WakeWordDetector.analyzeUtterance("bee my eyes");
        assertTrue(r4.isWakePhrase());
        assertFalse(r4.hasCommand());

        WakeWordDetector.WakeWordResult r5 = WakeWordDetector.analyzeUtterance("Be My Eye");
        assertTrue(r5.isWakePhrase());
        assertFalse(r5.hasCommand());

        WakeWordDetector.WakeWordResult r6 = WakeWordDetector.analyzeUtterance("bemyeye");
        assertTrue(r6.isWakePhrase());
        assertFalse(r6.hasCommand());

        // Punctuation after wake word (e.g. from ASR)
        WakeWordDetector.WakeWordResult r7 = WakeWordDetector.analyzeUtterance("BeMyEyes!");
        assertTrue(r7.isWakePhrase());
        assertFalse(r7.hasCommand());
    }

    @Test
    public void testExtractsOneSentenceWakePhraseAndCommand_StyleB() {
        // "BeMyEyes, WhatsApp kholo"
        WakeWordDetector.WakeWordResult r1 = WakeWordDetector.analyzeUtterance("BeMyEyes, WhatsApp kholo");
        assertTrue(r1.isWakePhrase());
        assertTrue(r1.hasCommand());
        assertEquals("WhatsApp kholo", r1.getTrailingCommand());

        // "Be My Eyes, torch on karo"
        WakeWordDetector.WakeWordResult r2 = WakeWordDetector.analyzeUtterance("Be My Eyes, torch on karo");
        assertTrue(r2.isWakePhrase());
        assertTrue(r2.hasCommand());
        assertEquals("torch on karo", r2.getTrailingCommand());

        // "BeMyEyes YouTube kholo"
        WakeWordDetector.WakeWordResult r3 = WakeWordDetector.analyzeUtterance("BeMyEyes YouTube kholo");
        assertTrue(r3.isWakePhrase());
        assertTrue(r3.hasCommand());
        assertEquals("YouTube kholo", r3.getTrailingCommand());

        // "Be my eyes - call Fizza"
        WakeWordDetector.WakeWordResult r4 = WakeWordDetector.analyzeUtterance("Be my eyes - call Fizza");
        assertTrue(r4.isWakePhrase());
        assertTrue(r4.hasCommand());
        assertEquals("call Fizza", r4.getTrailingCommand());

        // "bemyeyes Ali ko message karo"
        WakeWordDetector.WakeWordResult r5 = WakeWordDetector.analyzeUtterance("bemyeyes Ali ko message karo");
        assertTrue(r5.isWakePhrase());
        assertTrue(r5.hasCommand());
        assertEquals("Ali ko message karo", r5.getTrailingCommand());

        // "Be My Eyes torch off karo"
        WakeWordDetector.WakeWordResult r6 = WakeWordDetector.analyzeUtterance("Be My Eyes torch off karo");
        assertTrue(r6.isWakePhrase());
        assertTrue(r6.hasCommand());
        assertEquals("torch off karo", r6.getTrailingCommand());
    }

    @Test
    public void testUrduPhoneticWakePhrase() {
        WakeWordDetector.WakeWordResult r1 = WakeWordDetector.analyzeUtterance("بی مائی آئیز");
        assertTrue(r1.isWakePhrase());
        assertFalse(r1.hasCommand());

        WakeWordDetector.WakeWordResult r2 = WakeWordDetector.analyzeUtterance("بی مائی آئیز واٹس ایپ کھولو");
        assertTrue(r2.isWakePhrase());
        assertTrue(r2.hasCommand());
        assertEquals("واٹس ایپ کھولو", r2.getTrailingCommand());
    }
}
