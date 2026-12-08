package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.utils.ContactResolver.ContactRecord;
import com.bemyeyes.app.utils.ContactResolver.ContactResolution;
import com.bemyeyes.app.utils.ContactResolver.PhoneNumberEntry;
import com.bemyeyes.app.utils.ContactResolver.ResolutionStatus;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.WakeWordService;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Dedicated Unit Test Suite for:
 * 1. Accurate Spelling-Based Contact Resolution (Part A)
 * 2. Background Wake-Word Microphone Arbitration & State Management (Part B & C & D)
 */
public class SpellingAndWakeWordTest {

    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        List<ContactRecord> testContacts = new ArrayList<>();

        // 1. Exact contact "Fizza"
        testContacts.add(new ContactRecord("c1", "Fizza", Collections.singletonList(
                new PhoneNumberEntry("03112388172", "Mobile")
        )));

        // 2. Similar prefix contact "Fizza College"
        testContacts.add(new ContactRecord("c2", "Fizza College", Collections.singletonList(
                new PhoneNumberEntry("03172279642", "Work")
        )));

        // 3. Multi-word contact "Ali Khan"
        testContacts.add(new ContactRecord("c3", "Ali Khan", Collections.singletonList(
                new PhoneNumberEntry("03001234567", "Mobile")
        )));

        // 4. Duplicate contacts with identical names: "Usman Tariq"
        testContacts.add(new ContactRecord("c4", "Usman Tariq", Collections.singletonList(
                new PhoneNumberEntry("03211112222", "Mobile")
        )));
        testContacts.add(new ContactRecord("c5", "Usman Tariq", Collections.singletonList(
                new PhoneNumberEntry("03213334444", "Work")
        )));

        // 5. Contact with distinct spelling: "Bilal"
        testContacts.add(new ContactRecord("c6", "Bilal", Collections.singletonList(
                new PhoneNumberEntry("03335556666", "Mobile")
        )));

        contactResolver.setContacts(testContacts);
        commandProcessor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // 1. Spelling Normalization & Reconstructed Read-Back Tests
    // =========================================================================

    @Test
    public void testSpellingNormalizationSeparators() {
        // Hyphens
        assertEquals("fizza", contactResolver.tryCollapseSpelling("F-I-Z-Z-A"));
        // Spaces
        assertEquals("fizza", contactResolver.tryCollapseSpelling("F I Z Z A"));
        // Dots
        assertEquals("fizza", contactResolver.tryCollapseSpelling("f. i. z. z. a."));
        // Commas
        assertEquals("fizza", contactResolver.tryCollapseSpelling("f, i, z, z, a"));
        // Mixed case with dashes
        assertEquals("ali", contactResolver.tryCollapseSpelling("A-l-I"));
    }

    @Test
    public void testSpellingNormalizationEnglishPhoneticNames() {
        // "eff eye zee zee ay" -> "fizza"
        assertEquals("fizza", contactResolver.tryCollapseSpelling("eff eye zee zee ay"));
        // "ay el eye" -> "ali"
        assertEquals("ali", contactResolver.tryCollapseSpelling("ay el eye"));
        // "bee eye el ay el" -> "bilal"
        assertEquals("bilal", contactResolver.tryCollapseSpelling("bee eye el ay el"));
    }

    @Test
    public void testSpellingNormalizationUrduLetterNames() {
        // "fay yay zay zay alif" -> "fizza"
        assertEquals("fizza", contactResolver.tryCollapseSpelling("fay yay zay zay alif"));
        // "alif laam choti ye" -> "ali"
        assertEquals("ali", contactResolver.tryCollapseSpelling("alif laam choti ye"));
    }

    @Test
    public void testSpellingWithCommandPrefixes() {
        assertEquals("fizza", contactResolver.tryCollapseSpelling("spell f-i-z-z-a"));
        assertEquals("fizza", contactResolver.tryCollapseSpelling("naam spell karo f i z z a"));
        assertEquals("fizza", contactResolver.tryCollapseSpelling("spelling f-i-z-z-a"));
    }

    @Test
    public void testFormatSpellingReadBack() {
        assertEquals("F - I - Z - Z - A", contactResolver.formatSpellingReadBack("fizza"));
        assertEquals("A - L - I", contactResolver.formatSpellingReadBack("ali"));
        assertEquals("", contactResolver.formatSpellingReadBack(""));
    }

    // =========================================================================
    // 2. High-Precision Spelling Matching Priority Tests
    // =========================================================================

    @Test
    public void testSpellingExplicitPriorityExactMatchOverPrefix() {
        // When both "Fizza" and "Fizza College" are in contacts:
        // Spelled "F-I-Z-Z-A" must resolve specifically to "Fizza" as EXACT_MATCH
        ContactResolution resolution = contactResolver.resolveSpelling("F-I-Z-Z-A");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertTrue(resolution.isSuccess());
        assertNotNull(resolution.getMatchedContact());
        assertEquals("Fizza", resolution.getMatchedContact().getDisplayName());
        assertEquals("03112388172", resolution.getMatchedContact().getPrimaryNumber().getNumber());
        assertTrue(resolution.getSpokenFeedback().contains("F - I - Z - Z - A"));
    }

    @Test
    public void testSpellingMatchesWordTokenWhenExactFullNameNotFound() {
        // Contact "Ali Khan" exists. User spells "A-L-I".
        // Should resolve to "Ali Khan" via token match.
        ContactResolution resolution = contactResolver.resolveSpelling("A-L-I");

        assertEquals(ResolutionStatus.EXACT_MATCH, resolution.getStatus());
        assertEquals("Ali Khan", resolution.getMatchedContact().getDisplayName());
    }

    @Test
    public void testDuplicateContactsInSpellingModeAreGrouped() {
        // Two distinct contacts named "Usman Tariq"
        ContactResolution resolution = contactResolver.resolveSpelling("U-S-M-A-N");

        assertEquals(ResolutionStatus.AMBIGUOUS_CONTACTS, resolution.getStatus());
        assertEquals(2, resolution.getCandidates().size());
        assertTrue(resolution.getSpokenFeedback().contains("Option 1"));
        assertTrue(resolution.getSpokenFeedback().contains("Option 2"));
    }

    @Test
    public void testControlledFuzzyMatchingDoesNotAutoCall() {
        // User spells "B-I-L-E-L" (close to "Bilal")
        ContactResolution resolution = contactResolver.resolveSpelling("B-I-L-E-L");

        // Controlled rule: must return NO_MATCH with suggestions, NEVER auto-calling
        assertEquals(ResolutionStatus.NO_MATCH, resolution.getStatus());
        assertTrue(resolution.getSpokenFeedback().contains("Did you mean"));
        assertTrue(resolution.getSpokenFeedback().contains("Bilal"));
        assertTrue(resolution.getSpokenFeedback().contains("Please spell again"));
    }

    @Test
    public void testSpellingNoMatchReportsReconstructedLetters() {
        // Completely nonexistent contact: "Z-U-B-A-I-R"
        ContactResolution resolution = contactResolver.resolveSpelling("Z-U-B-A-I-R");

        assertEquals(ResolutionStatus.NO_MATCH, resolution.getStatus());
        assertTrue(resolution.getSpokenFeedback().contains("Z - U - B - A - I - R"));
        assertTrue(resolution.getSpokenFeedback().contains("No contact found for spelling"));
    }

    // =========================================================================
    // 3. Multi-Turn Conversational Spelling Workflows
    // =========================================================================

    @Test
    public void testMultiStepSpellingResolutionAndConfirmationFlow() {
        // Step 1: User says call command for unknown name
        CommandResult step1 = commandProcessor.processCommand("Zaid ko call karo");
        assertEquals(CommandAction.PHONE_CALL, step1.getAction());
        assertEquals("spelling_prompt", step1.getEntityType());
        assertTrue(step1.getFeedbackMessage().contains("Naam spell karein"));
        assertTrue(commandProcessor.getConversationContext().isWaitingForSpelling());

        // Step 2: User spells "F-I-Z-Z-A"
        CommandResult step2 = commandProcessor.processCommand("F-I-Z-Z-A");
        assertEquals(CommandAction.PHONE_CALL, step2.getAction());
        assertEquals("contact_resolved", step2.getEntityType());
        assertEquals("Fizza", step2.getEntityName());
        assertEquals("03112388172", step2.getTargetPackage());
        assertTrue(step2.requiresConfirmation());
        assertTrue(step2.getFeedbackMessage().contains("Fizza ko call karna hai? Kya main call karoon?"));
        assertFalse(commandProcessor.getConversationContext().isWaitingForSpelling());
        assertTrue(commandProcessor.getConversationContext().isAwaitingConfirmation());

        // Step 3: User confirms with "Haan"
        CommandResult step3 = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.CONFIRM_ACTION, step3.getAction());
        assertTrue(step3.getFeedbackMessage().contains("Confirmed"));
    }

    @Test
    public void testSpellingCancellationWorkflow() {
        commandProcessor.processCommand("Zaid ko call karo");
        assertTrue(commandProcessor.getConversationContext().isWaitingForSpelling());

        CommandResult cancelResult = commandProcessor.processCommand("Cancel karo");
        assertEquals(CommandAction.CANCEL_ACTION, cancelResult.getAction());
        assertFalse(commandProcessor.getConversationContext().isWaitingForSpelling());
    }

    @Test
    public void testSpellingRestartWorkflow() {
        commandProcessor.processCommand("Zaid ko call karo");
        assertTrue(commandProcessor.getConversationContext().isWaitingForSpelling());

        CommandResult restartResult = commandProcessor.processCommand("restart");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, restartResult.getAction());
        assertEquals("spelling_prompt", restartResult.getEntityType());
        assertTrue(restartResult.getFeedbackMessage().contains("naam dobara spell karein"));
        assertTrue(commandProcessor.getConversationContext().isWaitingForSpelling());
    }

    // =========================================================================
    // 4. Background Wake-Word & Microphone Ownership Arbitration Tests
    // =========================================================================

    @Test
    public void testMicrophoneArbitrationStateTransitions() {
        // Initially mic is not arbitrated
        WakeWordService.setMicrophoneArbitrated(false);
        assertFalse(WakeWordService.isMicrophoneArbitrated());

        // Yield microphone to SpeechRecognizer / Assistant
        WakeWordService.setMicrophoneArbitrated(true);
        assertTrue(WakeWordService.isMicrophoneArbitrated());

        // Reacquire microphone for WakeWordService
        WakeWordService.setMicrophoneArbitrated(false);
        assertFalse(WakeWordService.isMicrophoneArbitrated());
    }

    @Test
    public void testLevenshteinDistanceCalculation() {
        assertEquals(0, ContactResolver.computeLevenshteinDistance("fizza", "fizza"));
        assertEquals(1, ContactResolver.computeLevenshteinDistance("fizza", "fizz"));
        assertEquals(1, ContactResolver.computeLevenshteinDistance("bilal", "bilel"));
        assertEquals(2, ContactResolver.computeLevenshteinDistance("usman", "osmen"));
    }
}
