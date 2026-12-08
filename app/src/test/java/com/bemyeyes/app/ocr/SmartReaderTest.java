package com.bemyeyes.app.ocr;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.activities.ReaderActivity;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;

import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for Smart Reader OCR repeat filtering, text normalization,
 * and voice command routing.
 */
public class SmartReaderTest {

    private TextRepeatFilter filter;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        filter = new TextRepeatFilter();
        commandProcessor = new CommandProcessor();
    }

    @Test
    public void testNormalizeText_removesPunctuationAndExtraSpaces() {
        String input = "  Hello,   World!  This is a   Test.  ";
        String normalized = TextRepeatFilter.normalizeText(input);
        assertEquals("hello world this is a test", normalized);
    }

    @Test
    public void testNormalizeText_handlesUrduScript() {
        String input = "یہ ایک کتاب ہے! ";
        String normalized = TextRepeatFilter.normalizeText(input);
        assertTrue(normalized.contains("یہ"));
        assertTrue(normalized.contains("کتاب"));
    }

    @Test
    public void testCalculateJaccardSimilarity_identicalStrings() {
        String s = "chapter one the journey begins";
        double score = TextRepeatFilter.calculateJaccardSimilarity(s, s);
        assertEquals(1.0, score, 0.001);
    }

    @Test
    public void testCalculateJaccardSimilarity_disjointStrings() {
        String s1 = "chapter one the journey begins";
        String s2 = "complete different page of numbers";
        double score = TextRepeatFilter.calculateJaccardSimilarity(s1, s2);
        assertEquals(0.0, score, 0.001);
    }

    @Test
    public void testRepeatFilter_suppressesSubstantiallyIdenticalFrames() {
        String frame1 = "The quick brown fox jumps over the lazy dog in the meadow.";
        assertTrue(filter.isSignificantlyNew(frame1));
        filter.recordSpokenText(frame1);

        // Frame 2 with 1 minor word flicker
        String frame2 = "The quick brown fox jumps over the lazy dog in meadow.";
        assertFalse("Substantially identical frame should be suppressed", filter.isSignificantlyNew(frame2));

        // Frame 3 from a completely new page
        String frame3 = "Instructions for operating the microwave oven safely.";
        assertTrue("Completely new content should be accepted", filter.isSignificantlyNew(frame3));
    }

    @Test
    public void testRepeatFilter_resetClearsHistory() {
        String text = "Page one content";
        assertTrue(filter.isSignificantlyNew(text));
        filter.recordSpokenText(text);
        assertFalse(filter.isSignificantlyNew(text));

        filter.reset();
        assertTrue("After reset, same text should be accepted again", filter.isSignificantlyNew(text));
    }

    @Test
    public void testCommandProcessor_routesToReaderActivity() {
        String[] readerPhrases = {
                "open reader",
                "reader kholo",
                "smart reader",
                "smart reader kholo",
                "read text",
                "text read karo",
                "kitab parho"
        };

        for (String phrase : readerPhrases) {
            CommandResult result = commandProcessor.processCommand(phrase);
            assertNotNull("Result should not be null for phrase: " + phrase, result);
            assertTrue("Should map to reader action for phrase: " + phrase,
                    result.getAction() == CommandAction.OPEN_READER
                            || result.getAction() == CommandAction.OPEN_SMART_READER);
            assertEquals("Target activity should be ReaderActivity",
                    ReaderActivity.class, result.getTargetActivity());
        }
    }
}
