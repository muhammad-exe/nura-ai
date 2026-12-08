package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.activities.ReaderActivity;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.utils.ContactResolver.ContactRecord;
import com.bemyeyes.app.utils.ContactResolver.PhoneNumberEntry;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Comprehensive unit tests for Stage 2: Conversational Loop, Controls,
 * Multi-turn Context, Disambiguation, and Safety Gates.
 */
public class ConversationalLoopTest {

    private CommandProcessor processor;
    private ContactResolver contactResolver;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();

        List<ContactRecord> testContacts = new ArrayList<>();

        // Contact 1: Single number
        testContacts.add(new ContactRecord("1", "Fizza", Collections.singletonList(
                new PhoneNumberEntry("+923001112233", "Mobile")
        )));

        // Contact 2: Multi-number (Mobile + Work)
        testContacts.add(new ContactRecord("2", "Sarah Ahmad", Arrays.asList(
                new PhoneNumberEntry("+923337778899", "Mobile"),
                new PhoneNumberEntry("+924235551234", "Work")
        )));

        // Contact 3 & 4: Duplicate names ("Ali Khan")
        testContacts.add(new ContactRecord("3", "Ali Khan", Collections.singletonList(
                new PhoneNumberEntry("+923009990001", "Mobile")
        )));
        testContacts.add(new ContactRecord("4", "Ali Khan", Collections.singletonList(
                new PhoneNumberEntry("+923009990002", "Home")
        )));

        contactResolver.setContacts(testContacts);
        processor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // 1. Conversation Controls: STOP
    // =========================================================================

    @Test
    public void testStopSpeechCommands() {
        String[] stopPhrases = {"Stop", "stop", "Chup", "Khamosh", "Ruk jao", "chup raho", "khamosh raho"};
        for (String phrase : stopPhrases) {
            CommandResult result = processor.processCommand(phrase);
            assertEquals("Failed for: " + phrase, CommandAction.STOP_SPEECH, result.getAction());
            assertTrue(result.isSuccess());
            assertNull(result.getTargetActivity());
            assertNull(result.getDirectAction());
        }
    }

    // =========================================================================
    // 2. Conversation Controls: REPEAT
    // =========================================================================

    @Test
    public void testRepeatSpeechWithPreviousResponse() {
        // First command produces spoken feedback
        processor.processCommand("Open reader");

        // Repeat should repeat the previous response
        CommandResult repeatResult = processor.processCommand("Repeat");
        assertEquals(CommandAction.REPEAT_SPEECH, repeatResult.getAction());
        assertTrue(repeatResult.isSuccess());
        assertTrue(repeatResult.getFeedbackMessage().contains("Smart Reader"));

        // CRITICAL SAFETY TEST: Repeat must NEVER re-execute the previous action (no navigation, no intent)
        assertNull(repeatResult.getTargetActivity());
        assertNull(repeatResult.getDirectAction());
        assertFalse(repeatResult.isNavigation());
    }

    @Test
    public void testRepeatSpeechUrduPhrases() {
        processor.processCommand("Torch on karo");

        CommandResult r1 = processor.processCommand("Dobara bolo");
        assertEquals(CommandAction.REPEAT_SPEECH, r1.getAction());
        assertTrue(r1.getFeedbackMessage().contains("Turning torch ON"));

        CommandResult r2 = processor.processCommand("Phir se kaho");
        assertEquals(CommandAction.REPEAT_SPEECH, r2.getAction());
        assertTrue(r2.getFeedbackMessage().contains("Turning torch ON"));
    }

    @Test
    public void testRepeatSpeechWithoutPreviousResponse() {
        processor.getConversationContext().resetAll();

        CommandResult result = processor.processCommand("Repeat");
        assertEquals(CommandAction.REPEAT_SPEECH, result.getAction());
        assertTrue(result.getFeedbackMessage().contains("Nothing to repeat"));
    }

    // =========================================================================
    // 3. Conversation Controls: CANCEL
    // =========================================================================

    @Test
    public void testCancelControls() {
        String[] cancelPhrases = {"Cancel", "Rehne do", "Nahi chahiye", "Ruko", "Band karo", "cancel karo"};
        for (String phrase : cancelPhrases) {
            CommandResult result = processor.processCommand(phrase);
            assertEquals("Failed for: " + phrase, CommandAction.CANCEL_ACTION, result.getAction());
            assertTrue(result.isSuccess());
            assertNull(result.getTargetActivity());
        }
    }

    // =========================================================================
    // 4. Natural Conversational Basics: GREETINGS
    // =========================================================================

    @Test
    public void testGreetingCommands() {
        String[] greetings = {"Hello", "Hi", "Salam", "Assalam-o-Alaikum", "Assalam o alaikum", "Adaab"};
        for (String greeting : greetings) {
            CommandResult result = processor.processCommand(greeting);
            assertEquals("Failed for: " + greeting, CommandAction.GREETING, result.getAction());
            assertTrue(result.isSuccess());
            assertTrue(result.getFeedbackMessage().contains("BeMyEyes"));
            assertNull(result.getTargetActivity());
        }
    }

    // =========================================================================
    // 5. Unrelated Yes/No Safety Gate
    // =========================================================================

    @Test
    public void testUnrelatedYesDoesNotTriggerAction() {
        // User says "Yes" out of nowhere without any pending confirmation
        assertFalse(processor.getConversationContext().isAwaitingConfirmation());

        CommandResult result = processor.processCommand("Yes");
        assertEquals(CommandAction.CONFIRM_ACTION, result.getAction());
        // Must NOT have any runnable action attached
        assertNull(result.getDirectAction());
        assertNull(result.getTargetActivity());
        assertFalse(result.isExternalAction());
        assertTrue(result.getFeedbackMessage().contains("Yes, how can I help"));
    }

    @Test
    public void testUnrelatedNoDoesNotTriggerAction() {
        assertFalse(processor.getConversationContext().isAwaitingConfirmation());

        CommandResult result = processor.processCommand("No");
        assertEquals(CommandAction.CANCEL_ACTION, result.getAction());
        assertNull(result.getDirectAction());
        assertTrue(result.getFeedbackMessage().contains("Alright, no problem"));
    }

    // =========================================================================
    // 6. Pending Confirmation Handling
    // =========================================================================

    @Test
    public void testPendingConfirmationYesExecutes() {
        final boolean[] executed = {false};
        processor.getConversationContext().setAwaitingConfirmation(() -> executed[0] = true);
        assertTrue(processor.getConversationContext().isAwaitingConfirmation());

        CommandResult result = processor.processCommand("Haan");
        assertEquals(CommandAction.CONFIRM_ACTION, result.getAction());
        assertNotNull(result.getDirectAction());

        result.getDirectAction().run();
        assertTrue(executed[0]);
        assertFalse(processor.getConversationContext().isAwaitingConfirmation());
    }

    @Test
    public void testPendingConfirmationNoCancels() {
        final boolean[] executed = {false};
        processor.getConversationContext().setAwaitingConfirmation(() -> executed[0] = true);

        CommandResult result = processor.processCommand("Nahi");
        assertEquals(CommandAction.CANCEL_ACTION, result.getAction());
        assertNull(result.getDirectAction());
        assertFalse(executed[0]);
        assertFalse(processor.getConversationContext().isAwaitingConfirmation());
    }

    // =========================================================================
    // 7. Multi-Turn History Tracking (Last 3 Turns)
    // =========================================================================

    @Test
    public void testMultiTurnHistorySlidingWindow() {
        processor.getConversationContext().resetAll();

        processor.processCommand("Hello");
        assertEquals(1, processor.getConversationContext().getTurnCount());

        processor.processCommand("Torch on karo");
        assertEquals(2, processor.getConversationContext().getTurnCount());

        processor.processCommand("Open reader");
        assertEquals(3, processor.getConversationContext().getTurnCount());

        // 4th turn pushes the sliding window to drop the 1st turn
        processor.processCommand("Repeat");
        assertEquals(3, processor.getConversationContext().getTurnCount());

        List<ConversationContext.ConversationTurn> turns = processor.getConversationContext().getRecentTurns();
        assertEquals(3, turns.size());
        assertEquals("Torch on karo", turns.get(0).getUserInput());
        assertEquals("Open reader", turns.get(1).getUserInput());
        assertEquals("Repeat", turns.get(2).getUserInput());
    }

    // =========================================================================
    // 8. Multi-Number Selection Disambiguation
    // =========================================================================

    @Test
    public void testPendingMultiNumberOrdinalSelection() {
        // Turn 1: Ask to call Sarah Ahmad (has Mobile and Work numbers)
        CommandResult r1 = processor.processCommand("Call Sarah Ahmad");
        assertEquals(CommandAction.PHONE_CALL, r1.getAction());
        assertEquals("multiple_numbers", r1.getEntityType());
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // Turn 2: Follow-up "first one"
        CommandResult r2 = processor.processCommand("first one");
        assertEquals(CommandAction.PHONE_CALL, r2.getAction());
        assertEquals("number_selected", r2.getEntityType());
        assertEquals("Sarah Ahmad", r2.getEntityName());
        assertEquals("+923337778899", r2.getTargetPackage());
        assertTrue(r2.getFeedbackMessage().contains("Mobile: +923337778899"));
        // Context pending selection cleared
        assertFalse(processor.getConversationContext().hasPendingMultiNumbers());
    }

    @Test
    public void testPendingMultiNumberLabelSelection() {
        processor.processCommand("Call Sarah Ahmad");
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // Turn 2: Follow-up "work wala"
        CommandResult r2 = processor.processCommand("work wala");
        assertEquals(CommandAction.PHONE_CALL, r2.getAction());
        assertEquals("number_selected", r2.getEntityType());
        assertEquals("+924235551234", r2.getTargetPackage());
        assertTrue(r2.getFeedbackMessage().contains("Work: +924235551234"));
    }

    @Test
    public void testPendingMultiNumberLastDigitsSelection() {
        processor.processCommand("Call Sarah Ahmad");

        // Turn 2: Follow-up with last 4 digits "8899"
        CommandResult r2 = processor.processCommand("8899");
        assertEquals(CommandAction.PHONE_CALL, r2.getAction());
        assertEquals("+923337778899", r2.getTargetPackage());
    }

    @Test
    public void testPendingMultiNumberUnclearClarification() {
        processor.processCommand("Call Sarah Ahmad");
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // Turn 2: Unclear input
        CommandResult r2 = processor.processCommand("kuch bhi");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, r2.getAction());
        assertTrue(r2.getFeedbackMessage().contains("Please specify 'mobile', 'work'"));
        // Context MUST NOT be abandoned
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());
    }

    @Test
    public void testPendingMultiNumberCancel() {
        processor.processCommand("Call Sarah Ahmad");
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // Turn 2: Cancel selection
        CommandResult r2 = processor.processCommand("Rehne do");
        assertEquals(CommandAction.CANCEL_ACTION, r2.getAction());
        assertTrue(r2.getFeedbackMessage().contains("Selection cancelled"));
        assertFalse(processor.getConversationContext().hasPendingMultiNumbers());
    }

    // =========================================================================
    // 9. Ambiguous Contact Disambiguation
    // =========================================================================

    @Test
    public void testPendingAmbiguousContactSelection() {
        // Turn 1: Ask to call duplicate "Ali Khan"
        CommandResult r1 = processor.processCommand("Call Ali Khan");
        assertEquals(CommandAction.PHONE_CALL, r1.getAction());
        assertEquals("ambiguous_contacts", r1.getEntityType());
        assertTrue(processor.getConversationContext().hasPendingCandidates());

        // Turn 2: Choose "second one"
        CommandResult r2 = processor.processCommand("second one");
        assertEquals(CommandAction.PHONE_CALL, r2.getAction());
        assertEquals("contact_selected", r2.getEntityType());
        assertEquals("+923009990002", r2.getTargetPackage());
        assertFalse(processor.getConversationContext().hasPendingCandidates());
    }

    @Test
    public void testPendingAmbiguousContactClarification() {
        processor.processCommand("Call Ali Khan");
        assertTrue(processor.getConversationContext().hasPendingCandidates());

        // Turn 2: Unclear input asks for clarification without dropping context
        CommandResult r2 = processor.processCommand("koi sa bhi");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, r2.getAction());
        assertTrue(r2.getFeedbackMessage().contains("Please say 'first one', 'second one'"));
        assertTrue(processor.getConversationContext().hasPendingCandidates());
    }

    // =========================================================================
    // 10. Configurable Context Timeout
    // =========================================================================

    @Test
    public void testConfigurableContextTimeout() throws InterruptedException {
        // Set very short TTL for testing (10 milliseconds)
        processor.getConversationContext().setContextTtlMs(10);
        assertEquals(10, processor.getConversationContext().getContextTtlMs());

        processor.processCommand("Call Sarah Ahmad");
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // Sleep 25 ms to exceed TTL
        Thread.sleep(25);

        assertTrue(processor.getConversationContext().isExpired());
        // Inquiries after expiration safely return null/false and clear state
        assertFalse(processor.getConversationContext().hasPendingMultiNumbers());
        assertNull(processor.getConversationContext().getPendingMultiNumberContact());
    }

    // =========================================================================
    // 11. New Explicit Command Interrupts Pending Selection
    // =========================================================================

    @Test
    public void testNewCommandInterruptsPendingSelection() {
        processor.processCommand("Call Sarah Ahmad");
        assertTrue(processor.getConversationContext().hasPendingMultiNumbers());

        // User changes mind and speaks an explicit command instead of choosing a number
        CommandResult newCmd = processor.processCommand("Open reader");
        assertEquals(CommandAction.OPEN_READER, newCmd.getAction());
        assertEquals(ReaderActivity.class, newCmd.getTargetActivity());

        // Pending selection state was safely cleared
        assertFalse(processor.getConversationContext().hasPendingMultiNumbers());
    }
}
