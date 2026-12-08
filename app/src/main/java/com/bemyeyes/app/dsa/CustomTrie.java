package com.bemyeyes.app.dsa;

/**
 * Custom Trie (Prefix Tree) implementation for voice command recognition and matching.
 *
 * Implemented using a custom Left-Child Right-Sibling (LCRS) tree node representation,
 * completely independent of any java.util collections.
 *
 * Time Complexity:
 * - Insert: O(L) where L is the character length of the command phrase.
 * - Search (Exact Match): O(L)
 * - StartsWith: O(P) where P is prefix length.
 * - Longest Prefix Match: O(L)
 *
 * Space Complexity:
 * - O(Total unique characters across all command prefixes).
 */
public class CustomTrie {

    public static class TrieNode {
        public final char character;
        public boolean isTerminal;
        public String commandKey;          // e.g. "OPEN_READER"
        public String canonicalCommand;    // e.g. "open reader"
        public String feedbackMessage;     // e.g. "Opening Smart Reader."

        public TrieNode firstChild;
        public TrieNode nextSibling;

        public TrieNode(char character) {
            this.character = character;
            this.isTerminal = false;
            this.commandKey = null;
            this.canonicalCommand = null;
            this.feedbackMessage = null;
            this.firstChild = null;
            this.nextSibling = null;
        }
    }

    public static class MatchResult {
        private final boolean matched;
        private final String commandKey;
        private final String canonicalCommand;
        private final String feedbackMessage;

        public MatchResult(boolean matched, String commandKey, String canonicalCommand, String feedbackMessage) {
            this.matched = matched;
            this.commandKey = commandKey;
            this.canonicalCommand = canonicalCommand;
            this.feedbackMessage = feedbackMessage;
        }

        public static MatchResult noMatch() {
            return new MatchResult(false, null, null, null);
        }

        public boolean isMatched() {
            return matched;
        }

        public String getCommandKey() {
            return commandKey;
        }

        public String getCanonicalCommand() {
            return canonicalCommand;
        }

        public String getFeedbackMessage() {
            return feedbackMessage;
        }
    }

    private final TrieNode root;
    private int size;

    public CustomTrie() {
        this.root = new TrieNode('\0');
        this.size = 0;
    }

    /**
     * Inserts a command phrase into the Trie.
     * Duplicate registrations update metadata without increasing size.
     */
    public synchronized void insert(String phrase, String commandKey, String canonicalCommand, String feedbackMessage) {
        if (phrase == null) {
            return;
        }
        String clean = phrase.trim().toLowerCase();
        if (clean.isEmpty()) {
            return;
        }

        TrieNode current = root;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            TrieNode child = findChild(current, c);
            if (child == null) {
                child = new TrieNode(c);
                child.nextSibling = current.firstChild;
                current.firstChild = child;
            }
            current = child;
        }

        if (!current.isTerminal) {
            current.isTerminal = true;
            size++;
        }
        current.commandKey = commandKey;
        current.canonicalCommand = canonicalCommand;
        current.feedbackMessage = feedbackMessage;
    }

    /**
     * Performs exact search for a normalized phrase.
     */
    public synchronized MatchResult search(String phrase) {
        if (phrase == null) {
            return MatchResult.noMatch();
        }
        String clean = phrase.trim().toLowerCase();
        if (clean.isEmpty()) {
            return MatchResult.noMatch();
        }

        TrieNode current = root;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            current = findChild(current, c);
            if (current == null) {
                return MatchResult.noMatch();
            }
        }

        if (current.isTerminal) {
            return new MatchResult(true, current.commandKey, current.canonicalCommand, current.feedbackMessage);
        }
        return MatchResult.noMatch();
    }

    /**
     * Checks if any registered command starts with the given prefix.
     */
    public synchronized boolean startsWith(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return false;
        }
        String clean = prefix.trim().toLowerCase();
        TrieNode current = root;
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            current = findChild(current, c);
            if (current == null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Matches the longest valid command registered as a prefix of input.
     * For example, given "open reader please", will match "open reader".
     */
    public synchronized MatchResult findLongestPrefixMatch(String input) {
        if (input == null) {
            return MatchResult.noMatch();
        }
        String clean = input.trim().toLowerCase();
        if (clean.isEmpty()) {
            return MatchResult.noMatch();
        }

        TrieNode current = root;
        TrieNode lastTerminal = null;

        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            current = findChild(current, c);
            if (current == null) {
                break;
            }
            if (current.isTerminal) {
                // Ensure boundary is either end of string or followed by space/punctuation
                if (i == clean.length() - 1 || Character.isWhitespace(clean.charAt(i + 1))) {
                    lastTerminal = current;
                }
            }
        }

        if (lastTerminal != null) {
            return new MatchResult(true, lastTerminal.commandKey, lastTerminal.canonicalCommand, lastTerminal.feedbackMessage);
        }
        return MatchResult.noMatch();
    }

    private TrieNode findChild(TrieNode parent, char c) {
        TrieNode child = parent.firstChild;
        while (child != null) {
            if (child.character == c) {
                return child;
            }
            child = child.nextSibling;
        }
        return null;
    }

    public synchronized int size() {
        return size;
    }

    public synchronized boolean isEmpty() {
        return size == 0;
    }

    public synchronized void clear() {
        root.firstChild = null;
        size = 0;
    }
}
