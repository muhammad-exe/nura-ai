package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.dsa.CustomTrie;

import org.junit.Before;
import org.junit.Test;

/**
 * Unit tests for CustomTrie prefix tree data structure.
 */
public class CustomTrieTest {

    private CustomTrie trie;

    @Before
    public void setUp() {
        trie = new CustomTrie();
    }

    @Test
    public void testEmptyTrie() {
        assertTrue(trie.isEmpty());
        assertEquals(0, trie.size());
        assertFalse(trie.search("open reader").isMatched());
        assertFalse(trie.startsWith("open"));
    }

    @Test
    public void testInsertAndExactSearch() {
        trie.insert("open reader", "OPEN_READER", "open reader", "Opening Smart Reader.");

        assertEquals(1, trie.size());
        assertFalse(trie.isEmpty());

        CustomTrie.MatchResult result = trie.search("open reader");
        assertTrue(result.isMatched());
        assertEquals("OPEN_READER", result.getCommandKey());
        assertEquals("Opening Smart Reader.", result.getFeedbackMessage());
    }

    @Test
    public void testCaseInsensitiveAndWhitespaceHandling() {
        trie.insert("Open Reader", "OPEN_READER", "open reader", "Opening Smart Reader.");

        assertTrue(trie.search("open reader").isMatched());
        assertTrue(trie.search("OPEN READER").isMatched());
        assertTrue(trie.search("  Open Reader  ").isMatched());
    }

    @Test
    public void testPrefixMatching() {
        trie.insert("open reader", "OPEN_READER", "open reader", "Opening Smart Reader.");
        trie.insert("open object detection", "OPEN_OBJECT_DETECTION", "open object detection", "Opening Object Detection.");

        assertTrue(trie.startsWith("open"));
        assertTrue(trie.startsWith("open r"));
        assertTrue(trie.startsWith("open obj"));
        assertFalse(trie.startsWith("close"));
    }

    @Test
    public void testLongestPrefixMatch() {
        trie.insert("open reader", "OPEN_READER", "open reader", "Opening Smart Reader.");

        // Spoken variations with trailing words
        CustomTrie.MatchResult match = trie.findLongestPrefixMatch("open reader please");
        assertTrue(match.isMatched());
        assertEquals("OPEN_READER", match.getCommandKey());

        CustomTrie.MatchResult noMatch = trie.findLongestPrefixMatch("open");
        assertFalse(noMatch.isMatched());
    }

    @Test
    public void testDuplicateCommandRegistration() {
        trie.insert("help", "HELP", "help", "First help message.");
        assertEquals(1, trie.size());

        // Update existing command with updated feedback
        trie.insert("help", "HELP", "help", "Updated help message.");
        assertEquals(1, trie.size());

        CustomTrie.MatchResult match = trie.search("help");
        assertTrue(match.isMatched());
        assertEquals("Updated help message.", match.getFeedbackMessage());
    }

    @Test
    public void testNullAndEmptyInputs() {
        trie.insert(null, "KEY", "canonical", "feedback");
        trie.insert("", "KEY", "canonical", "feedback");
        trie.insert("   ", "KEY", "canonical", "feedback");
        assertEquals(0, trie.size());

        assertFalse(trie.search(null).isMatched());
        assertFalse(trie.search("").isMatched());
        assertFalse(trie.startsWith(null));
        assertFalse(trie.findLongestPrefixMatch(null).isMatched());
    }

    @Test
    public void testClear() {
        trie.insert("open reader", "OPEN_READER", "open reader", "Opening.");
        trie.insert("help", "HELP", "help", "Help.");
        assertEquals(2, trie.size());

        trie.clear();
        assertTrue(trie.isEmpty());
        assertEquals(0, trie.size());
        assertFalse(trie.search("help").isMatched());
    }
}
