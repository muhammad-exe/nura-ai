package com.bemyeyes.app;

import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.accessibility.BeMyEyesNotificationListener;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;
import com.bemyeyes.app.voice.WakeWordService;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Dedicated Automated Test Suite for BeMyEyes WhatsApp Voice + Touch Control Upgrade.
 *
 * Validates:
 * 1. Phase 1: Contact resolution & WhatsApp chat opening with ambiguity disambiguation
 * 2. Phase 2: Multi-step text message composing, dictation, draft read-back, confirmation, change & cancel
 * 3. Phase 3: Message reading (last incoming, my outgoing, previous, who sent, unread summary)
 * 4. Phase 4: Voice notes workflow and microphone arbitration
 * 5. Phase 5: Touch accessibility semantic models and fallback
 * 6. Phase 6: Voice and video calls with mandatory affirmative confirmation
 * 7. Phase 7: Strict safety gates preventing unconfirmed actions
 */
public class WhatsAppVoiceTouchTest {

    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        List<ContactResolver.ContactRecord> sampleContacts = new ArrayList<>();

        // Contact 1: Single Number Ali
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c1", "Ali Khan",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03001234567", "Mobile"))
        ));

        // Contact 2 & 3: Ambiguous Fizza
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c2", "Fizza",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03112388172", "Mobile"))
        ));
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c3", "Fizza College",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03172279642", "Work"))
        ));

        // Contact 4: Multi-number Contact
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c4", "Sarah Ahmad",
                Arrays.asList(
                        new ContactResolver.PhoneNumberEntry("03451111111", "Mobile"),
                        new ContactResolver.PhoneNumberEntry("03452222222", "Work")
                )
        ));

        contactResolver.setContacts(sampleContacts);
        commandProcessor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // Phase 1: Chat Opening & Disambiguation
    // =========================================================================

    @Test
    public void testOpenWhatsAppMain() {
        CommandResult result = commandProcessor.processCommand("WhatsApp kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, result.getAction());
        assertEquals("whatsapp", result.getEntityName());
    }

    @Test
    public void testOpenWhatsAppChatExactContact() {
        CommandResult result = commandProcessor.processCommand("Ali ki chat open karo");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, result.getAction());
        assertEquals("Ali Khan", result.getEntityName());
        assertEquals("03001234567", result.getTargetPackage());
        assertTrue(result.getFeedbackMessage().contains("Opening WhatsApp chat with Ali Khan"));
    }

    @Test
    public void testOpenWhatsAppChatAmbiguousDisambiguation() {
        // "Fizza ki WhatsApp chat kholo" has multiple candidates (Fizza, Fizza College)
        CommandResult result = commandProcessor.processCommand("Fizza ki WhatsApp chat kholo");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, result.getAction());
        assertEquals("ambiguous_contacts", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Option 1"));
        assertTrue(result.getFeedbackMessage().contains("Option 2"));

        // User chooses "Pehla"
        CommandResult selectResult = commandProcessor.processCommand("Pehla");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, selectResult.getAction());
        assertEquals("Fizza", selectResult.getEntityName());
        assertEquals("03112388172", selectResult.getTargetPackage());
        assertTrue(selectResult.getFeedbackMessage().contains("Opening WhatsApp chat"));
    }

    @Test
    public void testOpenChatWithEnglishSyntax() {
        CommandResult result = commandProcessor.processCommand("Open chat with Ali");
        assertEquals(CommandAction.WHATSAPP_OPEN_CHAT, result.getAction());
        assertEquals("Ali Khan", result.getEntityName());
        assertEquals("03001234567", result.getTargetPackage());
    }

    // =========================================================================
    // Phase 2: Text Message Composing, Dictation & Confirmation Gate
    // =========================================================================

    @Test
    public void testWhatsAppMessageMultiStepDictationFlow() {
        // Step 1: User asks to send message without dictating body upfront
        CommandResult step1 = commandProcessor.processCommand("Ali ko WhatsApp message bhejo");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, step1.getAction());
        assertEquals("ali", step1.getEntityName());
        assertEquals("dictate_prompt", step1.getEntityType());
        assertTrue(step1.getFeedbackMessage().contains("Dictate karein"));
        assertTrue(commandProcessor.getConversationContext().isWaitingForDictation());

        // Step 2: User dictates message
        CommandResult step2 = commandProcessor.processCommand("Main thori der mein pohnch raha hoon");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, step2.getAction());
        assertEquals("message_drafted", step2.getEntityType());
        assertTrue(step2.requiresConfirmation());
        assertTrue(step2.getFeedbackMessage().contains("Main thori der mein pohnch raha hoon"));
        assertTrue(step2.getFeedbackMessage().contains("Kya main yeh message send kar doon?"));
        assertEquals("Main thori der mein pohnch raha hoon", commandProcessor.getConversationContext().getPendingDraftMessage());

        // Step 3: User says "Haan" to confirm
        CommandResult step3 = commandProcessor.processCommand("Haan send karo");
        assertEquals(CommandAction.CONFIRM_ACTION, step3.getAction());
        assertTrue(step3.getFeedbackMessage().contains("Confirmed"));
    }

    @Test
    public void testWhatsAppMessageChangeDraftWorkflow() {
        // Step 1: Start message
        commandProcessor.processCommand("Ali ko WhatsApp message bhejo");

        // Step 2: Dictate first version
        commandProcessor.processCommand("Pehla draft");

        // Step 3: User says "Message change karo"
        CommandResult step3 = commandProcessor.processCommand("Message change karo");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, step3.getAction());
        assertEquals("dictate_new", step3.getEntityType());
        assertTrue(step3.getFeedbackMessage().contains("naya message dictate karein"));
        assertTrue(commandProcessor.getConversationContext().isWaitingForDictation());

        // Step 4: Dictate revised version
        CommandResult step4 = commandProcessor.processCommand("Doosra revised draft");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, step4.getAction());
        assertEquals("message_drafted", step4.getEntityType());
        assertTrue(step4.getFeedbackMessage().contains("Doosra revised draft"));
        assertEquals("Doosra revised draft", commandProcessor.getConversationContext().getPendingDraftMessage());

        // Step 5: User says "Nahi cancel karo"
        CommandResult step5 = commandProcessor.processCommand("Nahi cancel karo");
        assertEquals(CommandAction.CANCEL_ACTION, step5.getAction());
        assertNull(commandProcessor.getConversationContext().getPendingDraftMessage());
    }

    @Test
    public void testWhatsAppMessageWithDirectBody() {
        CommandResult result = commandProcessor.processCommand("Ali ko WhatsApp par message karo kahan ho");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertEquals("message_drafted", result.getEntityType());
        assertTrue(result.requiresConfirmation());
        assertTrue(result.getFeedbackMessage().contains("kahan ho"));
        assertEquals("kahan ho", commandProcessor.getConversationContext().getPendingDraftMessage());
    }

    @Test
    public void testWhatsAppMessageCancellationDuringDictation() {
        commandProcessor.processCommand("Ali ko WhatsApp message bhejo");
        assertTrue(commandProcessor.getConversationContext().isWaitingForDictation());

        CommandResult cancelResult = commandProcessor.processCommand("Cancel karo");
        assertEquals(CommandAction.CANCEL_ACTION, cancelResult.getAction());
        assertFalse(commandProcessor.getConversationContext().isWaitingForDictation());
    }

    // =========================================================================
    // Phase 3: Message Reading Queries
    // =========================================================================

    @Test
    public void testWhatsAppReadMessagesSubtypes() {
        // Last incoming message from contact
        CommandResult r1 = commandProcessor.processCommand("Fizza ka last message parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r1.getAction());
        assertEquals("last_incoming", r1.getEntityType());
        assertEquals("fizza", r1.getEntityName());

        // My last outgoing message
        CommandResult r2 = commandProcessor.processCommand("Mera last message parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r2.getAction());
        assertEquals("my_last_message", r2.getEntityType());

        // Previous message
        CommandResult r3 = commandProcessor.processCommand("Us se pehle wala message parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r3.getAction());
        assertEquals("previous_message", r3.getEntityType());

        // Who sent the last message
        CommandResult r4 = commandProcessor.processCommand("Last message kis ka hai?");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r4.getAction());
        assertEquals("who_sent", r4.getEntityType());

        // Unread messages summary
        CommandResult r5 = commandProcessor.processCommand("Unread messages sunao");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, r5.getAction());
        assertEquals("unread_summary", r5.getEntityType());
    }

    // =========================================================================
    // Phase 4 & 5: Voice Notes & Touch Accessibility Models
    // =========================================================================

    @Test
    public void testWhatsAppVoiceNoteIntent() {
        CommandResult result = commandProcessor.processCommand("Ali ko voice note bhejo");
        assertEquals(CommandAction.WHATSAPP_VOICE_NOTE, result.getAction());
        assertEquals("Ali Khan", result.getEntityName());
        assertEquals("03001234567", result.getTargetPackage());
        assertTrue(result.getFeedbackMessage().contains("voice note"));
    }

    @Test
    public void testWhatsAppAccessibilityMessageModel() {
        BeMyEyesAccessibilityService.WhatsAppMessage incoming =
                new BeMyEyesAccessibilityService.WhatsAppMessage("Fizza", "Kahan ho?", false);
        assertEquals("Fizza", incoming.getSender());
        assertEquals("Kahan ho?", incoming.getText());
        assertFalse(incoming.isOutgoing());

        BeMyEyesAccessibilityService.WhatsAppMessage outgoing =
                new BeMyEyesAccessibilityService.WhatsAppMessage("You", "Main pohnch raha hoon", true);
        assertEquals("You", outgoing.getSender());
        assertTrue(outgoing.isOutgoing());
    }

    @Test
    public void testNotificationListenerCachedNotificationModel() {
        BeMyEyesNotificationListener.CachedNotification notif =
                new BeMyEyesNotificationListener.CachedNotification(
                        BeMyEyesAccessibilityService.WHATSAPP_PKG,
                        "Fizza",
                        "Are you ready?"
                );
        assertEquals(BeMyEyesAccessibilityService.WHATSAPP_PKG, notif.getPackageName());
        assertEquals("Fizza", notif.getSender());
        assertEquals("Are you ready?", notif.getMessageText());
        assertTrue(notif.getTimestamp() > 0);
    }

    // =========================================================================
    // Phase 6: Voice & Video Calls Confirmation Safety
    // =========================================================================

    @Test
    public void testWhatsAppVoiceCallRequiresConfirmation() {
        CommandResult result = commandProcessor.processCommand("Ali ko WhatsApp voice call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertEquals("voice", result.getEntityType());
        assertTrue(result.requiresConfirmation());
        assertTrue(result.getFeedbackMessage().contains("voice call"));
    }

    @Test
    public void testWhatsAppVideoCallRequiresConfirmation() {
        CommandResult result = commandProcessor.processCommand("Ali ko WhatsApp video call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertEquals("video", result.getEntityType());
        assertTrue(result.requiresConfirmation());
        assertTrue(result.getFeedbackMessage().contains("video call"));
    }

    // =========================================================================
    // Phase 7: Microphone Arbitration
    // =========================================================================

    @Test
    public void testMicrophoneArbitrationFlags() {
        WakeWordService.setMicrophoneArbitrated(true);
        assertTrue(WakeWordService.isMicrophoneArbitrated());

        WakeWordService.setMicrophoneArbitrated(false);
        assertFalse(WakeWordService.isMicrophoneArbitrated());
    }
}
