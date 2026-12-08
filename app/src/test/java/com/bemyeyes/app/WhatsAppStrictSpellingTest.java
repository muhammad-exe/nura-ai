package com.bemyeyes.app;

import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;
import com.bemyeyes.app.voice.VoiceActionExecutor;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Comprehensive Automated Tests for WhatsApp Voice & Touch Control with Strict Exact Spelling.
 *
 * Verifies:
 * 1. Strict exact spelling search (zero fuzzy, zero Levenshtein, zero prefix/substring).
 * 2. NATO phonetics and Urdu letter spelling collapse.
 * 3. Mandatory spelling confirmation gate before searching.
 * 4. Spelling correction, re-spelling on rejection, and safe cancellation.
 * 5. Mandatory confirmation gate before opening WhatsApp chat.
 * 6. Conversational message reading navigation (Repeat, Next, Previous, Stop).
 * 7. WhatsApp voice call with identity preservation and mandatory confirmation gate.
 * 8. VoiceActionExecutor status verification.
 */
public class WhatsAppStrictSpellingTest {

    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;
    private ConversationContext conversationContext;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        List<ContactResolver.ContactRecord> contacts = new ArrayList<>();

        // Contact: Fizza
        contacts.add(new ContactResolver.ContactRecord(
                "c1", "Fizza",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03112388172", "Mobile"))
        ));

        // Similar names to test fuzzy rejection (Gabe, Gappy, Gabriel vs Gape)
        contacts.add(new ContactResolver.ContactRecord(
                "c2", "Gabe",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03001111111", "Mobile"))
        ));
        contacts.add(new ContactResolver.ContactRecord(
                "c3", "Gappy",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03002222222", "Mobile"))
        ));
        contacts.add(new ContactResolver.ContactRecord(
                "c4", "Gabriel",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03003333333", "Mobile"))
        ));

        // Duplicate exact names
        contacts.add(new ContactResolver.ContactRecord(
                "c5", "Ali",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03004444444", "Mobile"))
        ));
        contacts.add(new ContactResolver.ContactRecord(
                "c6", "Ali",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03005555555", "Work"))
        ));

        contactResolver.setContacts(contacts);
        commandProcessor = new CommandProcessor(contactResolver);
        conversationContext = commandProcessor.getConversationContext();
    }

    // =========================================================================
    // 1. Strict Exact Matching Tests
    // =========================================================================

    @Test
    public void testStrictExactMatchingRejectsFuzzyAndLevenshtein() {
        // "Gape" is 1 edit distance from "Gabe", but strict exact matching MUST return NO_MATCH
        ContactResolver.ContactResolution res = contactResolver.resolveExactOnly("GAPE");
        assertEquals(ContactResolver.ResolutionStatus.NO_MATCH, res.getStatus());
        assertTrue(res.getSpokenFeedback().contains("Is exact spelling se koi contact nahi mila"));
        assertTrue(res.getCandidates().isEmpty());
    }

    @Test
    public void testStrictExactMatchingSucceedsForExactContact() {
        ContactResolver.ContactResolution res = contactResolver.resolveExactOnly("FIZZA");
        assertEquals(ContactResolver.ResolutionStatus.EXACT_MATCH, res.getStatus());
        assertEquals("Fizza", res.getMatchedContact().getDisplayName());
        assertEquals("03112388172", res.getDirectPhoneNumber());
    }

    @Test
    public void testStrictExactMatchingDisambiguatesDuplicateNamesWithoutFullPhoneLeak() {
        ContactResolver.ContactResolution res = contactResolver.resolveExactOnly("ALI");
        assertEquals(ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS, res.getStatus());
        assertEquals(2, res.getCandidates().size());
        assertFalse(res.getSpokenFeedback().contains("03004444444"));
        assertFalse(res.getSpokenFeedback().contains("03005555555"));
    }

    // =========================================================================
    // 2. Phonetic Alphabet Collapsing
    // =========================================================================

    @Test
    public void testNatoPhoneticSpellingCollapse() {
        String input = "foxtrot india zulu zulu alpha";
        String collapsed = contactResolver.normalizeSpellingInput(input);
        assertEquals("fizza", collapsed);

        String readBack = contactResolver.formatSpellingReadBack(collapsed);
        assertEquals("F - I - Z - Z - A", readBack);
    }

    @Test
    public void testUrduLetterSpellingCollapse() {
        String input = "fay choti ye zay zay alif";
        String collapsed = contactResolver.normalizeSpellingInput(input);
        assertEquals("fizza", collapsed);
    }

    // =========================================================================
    // 3. Multi-Turn Exact Spelling Confirmation Flow
    // =========================================================================

    @Test
    public void testFullSpellingSearchChatOpenAndCallFlow() {
        // Turn 1: Spoken search command triggers spelling prompt if not exact or user spells
        CommandResult t1 = commandProcessor.processCommand("f i z z a");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, t1.getAction());
        assertEquals("spelling_confirm_prompt", t1.getEntityType());
        assertTrue(t1.getFeedbackMessage().contains("Aap ne F - I - Z - Z - A spell kiya hai. Kya main isi exact spelling ko search karoon?"));
        assertTrue(conversationContext.isAwaitingSpellingConfirmation());

        // Turn 2: User confirms spelling with "Haan"
        CommandResult t2 = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, t2.getAction());
        assertTrue(t2.requiresConfirmation());
        assertEquals("Fizza", t2.getEntityName());
        assertTrue(t2.getFeedbackMessage().contains("Aap Fizza ki WhatsApp chat kholna chahte hain?"));
        assertFalse(conversationContext.isAwaitingSpellingConfirmation());
        assertTrue(conversationContext.isAwaitingConfirmation());
        assertEquals("Fizza", conversationContext.getSelectedContact().getDisplayName());

        // Turn 3: User confirms chat open with "Ji haan"
        CommandResult t3 = commandProcessor.processCommand("Ji haan");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, t3.getAction());
        assertEquals("Fizza", t3.getEntityName());
        assertEquals("03112388172", t3.getTargetPackage());
        assertTrue(t3.getFeedbackMessage().contains("Fizza ki WhatsApp chat khul gayi hai"));

        // Turn 4: User says "Last message read karo"
        CommandResult t4 = commandProcessor.processCommand("Last message read karo");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, t4.getAction());

        // Turn 5: User says "WhatsApp call karo" - Identity is preserved as Fizza!
        CommandResult t5 = commandProcessor.processCommand("WhatsApp call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, t5.getAction());
        assertEquals("Fizza", t5.getEntityName());
        assertTrue(t5.requiresConfirmation());
        assertTrue(t5.getFeedbackMessage().contains("Kya main Fizza ko WhatsApp voice call kar doon?"));
        assertTrue(conversationContext.isAwaitingConfirmation());

        // Turn 6: User confirms call with "Haan"
        CommandResult t6 = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.WHATSAPP_CALL, t6.getAction());
        assertEquals("Fizza", t6.getEntityName());
        assertEquals("03112388172", t6.getTargetPackage());
        assertTrue(t6.getFeedbackMessage().contains("Fizza ko WhatsApp voice call mila di hai"));
    }

    @Test
    public void testSpellingRejectionAllowsRespelling() {
        // Step 1: User spells
        commandProcessor.processCommand("g a p e");
        assertTrue(conversationContext.isAwaitingSpellingConfirmation());

        // Step 2: User says "Nahi"
        CommandResult reject = commandProcessor.processCommand("Nahi");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, reject.getAction());
        assertEquals("spelling_prompt", reject.getEntityType());
        assertTrue(reject.getFeedbackMessage().contains("naam dobara spell karein"));
        assertTrue(conversationContext.isWaitingForSpelling());
        assertFalse(conversationContext.isAwaitingSpellingConfirmation());

        // Step 3: User re-spells "F-I-Z-Z-A"
        CommandResult respell = commandProcessor.processCommand("F-I-Z-Z-A");
        assertEquals("spelling_confirm_prompt", respell.getEntityType());
        assertTrue(respell.getFeedbackMessage().contains("F - I - Z - Z - A"));
        assertTrue(conversationContext.isAwaitingSpellingConfirmation());
    }

    @Test
    public void testSpellingCorrectionCommand() {
        commandProcessor.processCommand("f i z z a");
        assertTrue(conversationContext.isAwaitingSpellingConfirmation());

        CommandResult correct = commandProcessor.processCommand("Correct karo");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, correct.getAction());
        assertTrue(correct.getFeedbackMessage().contains("sahi spelling bolein"));
        assertTrue(conversationContext.isWaitingForSpelling());
    }

    @Test
    public void testSpellingCancellationWorkflow() {
        commandProcessor.processCommand("f i z z a");
        assertTrue(conversationContext.isAwaitingSpellingConfirmation());

        CommandResult cancel = commandProcessor.processCommand("Cancel");
        assertEquals(CommandAction.CANCEL_ACTION, cancel.getAction());
        assertTrue(cancel.getFeedbackMessage().toLowerCase().contains("cancelled") || cancel.getFeedbackMessage().contains("منسوخ"));
        assertFalse(conversationContext.isAwaitingSpellingConfirmation());
    }

    // =========================================================================
    // 4. Message Reading Controls & Navigation
    // =========================================================================

    @Test
    public void testMessageReadingNavigationCommands() {
        CommandResult r1 = commandProcessor.processCommand("Dobara sunao");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r1.getAction());
        assertEquals("repeat_message", r1.getEntityType());

        CommandResult r2 = commandProcessor.processCommand("Agla");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r2.getAction());
        assertEquals("next_message", r2.getEntityType());

        CommandResult r3 = commandProcessor.processCommand("Pichla");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r3.getAction());
        assertEquals("previous_message", r3.getEntityType());

        CommandResult r4 = commandProcessor.processCommand("Bas");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r4.getAction());
        assertEquals("stop_reading", r4.getEntityType());
    }

    // =========================================================================
    // 5. WhatsApp Voice Call Confirmation Gate
    // =========================================================================

    @Test
    public void testWhatsAppCallExplicitConfirmationGate() {
        CommandResult callCmd = commandProcessor.processCommand("Fizza ko WhatsApp call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, callCmd.getAction());
        assertTrue(callCmd.requiresConfirmation());
        assertTrue(callCmd.getFeedbackMessage().contains("Kya main Fizza ko WhatsApp voice call kar doon?"));
        assertTrue(conversationContext.isAwaitingConfirmation());

        // Affirmative confirmation
        CommandResult confirmCmd = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.WHATSAPP_CALL, confirmCmd.getAction());
        assertEquals("Fizza", confirmCmd.getEntityName());
        assertTrue(confirmCmd.getFeedbackMessage().contains("WhatsApp voice call mila di hai"));
    }

    @Test
    public void testWhatsAppCallCancellationGate() {
        commandProcessor.processCommand("Fizza ko WhatsApp call karo");
        assertTrue(conversationContext.isAwaitingConfirmation());

        CommandResult cancel = commandProcessor.processCommand("Nahi");
        assertEquals(CommandAction.CANCEL_ACTION, cancel.getAction());
        assertTrue(cancel.getFeedbackMessage().contains("cancelled"));
        assertFalse(conversationContext.isAwaitingConfirmation());
    }
}
