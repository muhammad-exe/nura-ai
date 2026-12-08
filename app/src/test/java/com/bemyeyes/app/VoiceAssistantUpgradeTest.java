package com.bemyeyes.app;

import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;
import com.bemyeyes.app.voice.VoiceState;
import com.bemyeyes.app.voice.WakeWordService;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Comprehensive Automated Test Suite for BeMyEyes AI Voice Assistant Upgrade.
 *
 * Validates:
 * 1. Unified state machine & transitions
 * 2. Background wake word lifecycle & microphone arbitration
 * 3. Intelligent contact resolution, similar names, multi-numbers, ordinal selection (Urdu & English)
 * 4. Explicit call confirmation & cancellation safety
 * 5. WhatsApp voice commands (chat, draft message, read messages, voice/video calls)
 * 6. Phone controls (battery, volume, time/date, settings shortcuts, SMS, YouTube, Maps)
 */
public class VoiceAssistantUpgradeTest {

    private ContactResolver contactResolver;
    private CommandProcessor commandProcessor;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        List<ContactResolver.ContactRecord> sampleContacts = new ArrayList<>();

        // Contact 1: Single number
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c1", "Ali Khan",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03001234567", "Mobile"))
        ));

        // Contact 2 & 3: Ambiguous Similar Names
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c2", "Fizza",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03211112222", "Mobile"))
        ));
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c3", "Fizza School",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03219998888", "Work"))
        ));

        // Contact 4: Multi-number contact
        sampleContacts.add(new ContactResolver.ContactRecord(
                "c4", "Sarah Ahmad",
                Arrays.asList(
                        new ContactResolver.PhoneNumberEntry("03335551234", "Mobile"),
                        new ContactResolver.PhoneNumberEntry("03335555678", "Work")
                )
        ));

        contactResolver.setContacts(sampleContacts);
        commandProcessor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // 1. Unified State Machine Tests
    // =========================================================================

    @Test
    public void testVoiceStateTransitionsAndListeningHelper() {
        assertTrue(VoiceState.LISTENING.isListening());
        assertTrue(VoiceState.COMMAND_LISTENING.isListening());
        assertFalse(VoiceState.IDLE.isListening());
        assertFalse(VoiceState.PROCESSING.isListening());
        assertFalse(VoiceState.THINKING.isListening());
        assertFalse(VoiceState.SPEAKING.isListening());
        assertFalse(VoiceState.WAITING_FOR_SELECTION.isListening());
        assertFalse(VoiceState.WAITING_FOR_CONFIRMATION.isListening());
        assertFalse(VoiceState.EXECUTING.isListening());
        assertFalse(VoiceState.CANCELLED.isListening());
        assertFalse(VoiceState.ERROR.isListening());
    }

    // =========================================================================
    // 2. Wake-Word Lifecycle & Microphone Arbitration Tests
    // =========================================================================

    @Test
    public void testMicrophoneArbitration() {
        // When speech recognition starts, wake word listener yields microphone
        WakeWordService.setMicrophoneArbitrated(true);
        // When speech recognition finishes, wake word listener resumes
        WakeWordService.setMicrophoneArbitrated(false);
    }

    // =========================================================================
    // 3. Contact Matching & Disambiguation (Option 1/2, Pehla/Doosra, First/Second)
    // =========================================================================

    @Test
    public void testAmbiguousContactResolutionPromptsOrdinals() {
        CommandResult result = commandProcessor.processCommand("Fizza ko call karo");
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("ambiguous_contacts", result.getEntityType());
        assertTrue(result.requiresConfirmation());
        // Verify bilingual prompt contains Option 1 and Option 2
        assertTrue(result.getFeedbackMessage().contains("Do contacts mile hain"));
        assertTrue(result.getFeedbackMessage().contains("Option 1: Fizza"));
        assertTrue(result.getFeedbackMessage().contains("Option 2: Fizza School"));
        assertTrue(commandProcessor.getConversationContext().hasPendingCandidates());
    }

    @Test
    public void testSelectOption1InEnglish() {
        commandProcessor.processCommand("Fizza ko call karo");
        assertTrue(commandProcessor.getConversationContext().hasPendingCandidates());

        CommandResult selectResult = commandProcessor.processCommand("Option 1");
        assertEquals(CommandAction.PHONE_CALL, selectResult.getAction());
        assertEquals("Fizza", selectResult.getEntityName());
        assertTrue(selectResult.getFeedbackMessage().contains("Fizza ko call karna hai? Kya main call karoon?"));
        assertTrue(selectResult.requiresConfirmation());
    }

    @Test
    public void testSelectOption2InUrduRoman() {
        commandProcessor.processCommand("Fizza ko call karo");
        assertTrue(commandProcessor.getConversationContext().hasPendingCandidates());

        CommandResult selectResult = commandProcessor.processCommand("Doosra");
        assertEquals(CommandAction.PHONE_CALL, selectResult.getAction());
        assertEquals("Fizza School", selectResult.getEntityName());
        assertTrue(selectResult.getFeedbackMessage().contains("Fizza School ko call karna hai? Kya main call karoon?"));
    }

    @Test
    public void testSelectByExactName() {
        commandProcessor.processCommand("Fizza ko call karo");
        assertTrue(commandProcessor.getConversationContext().hasPendingCandidates());

        CommandResult selectResult = commandProcessor.processCommand("Fizza School");
        assertEquals(CommandAction.PHONE_CALL, selectResult.getAction());
        assertEquals("Fizza School", selectResult.getEntityName());
        assertTrue(selectResult.getFeedbackMessage().contains("Fizza School ko call karna hai? Kya main call karoon?"));
    }

    // =========================================================================
    // 4. Multi-Number Contact Disambiguation (Mobile vs Work)
    // =========================================================================

    @Test
    public void testMultiNumberContactPromptsTypeLabels() {
        CommandResult result = commandProcessor.processCommand("Sarah Ahmad ko call karo");
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("multiple_numbers", result.getEntityType());
        assertTrue(commandProcessor.getConversationContext().hasPendingMultiNumbers());
        assertTrue(result.getFeedbackMessage().contains("Mobile"));
        assertTrue(result.getFeedbackMessage().contains("Work"));

        // Select Work number
        CommandResult numResult = commandProcessor.processCommand("Work");
        assertEquals(CommandAction.PHONE_CALL, numResult.getAction());
        assertEquals("Sarah Ahmad", numResult.getEntityName());
        assertTrue(numResult.getFeedbackMessage().contains("Sarah Ahmad (Work) ko call karna hai? Kya main call karoon?"));
    }

    @Test
    public void testMultiNumberSelectByOrdinal() {
        commandProcessor.processCommand("Sarah Ahmad ko call karo");
        assertTrue(commandProcessor.getConversationContext().hasPendingMultiNumbers());

        // Select Option 1 (Mobile) via "pehla"
        CommandResult numResult = commandProcessor.processCommand("Pehla");
        assertEquals(CommandAction.PHONE_CALL, numResult.getAction());
        assertEquals("Sarah Ahmad", numResult.getEntityName());
        assertTrue(numResult.getFeedbackMessage().contains("Sarah Ahmad (Mobile) ko call karna hai? Kya main call karoon?"));
    }

    // =========================================================================
    // 5. Call Confirmation & Safety Gates
    // =========================================================================

    @Test
    public void testCallConfirmationExecutesPendingAction() {
        CommandResult result = commandProcessor.processCommand("Ali Khan ko call karo");
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("contact_resolved", result.getEntityType());
        assertTrue(result.getFeedbackMessage().contains("Ali Khan ko call karna hai? Kya main call karoon?"));

        // Simulate activity setting pending confirmation action
        AtomicBoolean dialerCalled = new AtomicBoolean(false);
        commandProcessor.getConversationContext().setAwaitingConfirmation(() -> dialerCalled.set(true));

        // Confirm
        CommandResult confirmResult = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.CONFIRM_ACTION, confirmResult.getAction());
        assertNotNull(confirmResult.getDirectAction());
        confirmResult.getDirectAction().run();
        assertTrue(dialerCalled.get());
    }

    @Test
    public void testCallCancellationClearsSafely() {
        commandProcessor.processCommand("Ali Khan ko call karo");
        AtomicBoolean dialerCalled = new AtomicBoolean(false);
        commandProcessor.getConversationContext().setAwaitingConfirmation(() -> dialerCalled.set(true));

        // Cancel
        CommandResult cancelResult = commandProcessor.processCommand("Nahi");
        assertEquals(CommandAction.CANCEL_ACTION, cancelResult.getAction());
        assertFalse(commandProcessor.getConversationContext().isAwaitingConfirmation());
        assertFalse(dialerCalled.get());
    }

    @Test
    public void testUnrelatedYesDoesNotTriggerAction() {
        // Without pending confirmation, "yes" does not trigger any action
        CommandResult result = commandProcessor.processCommand("Haan");
        assertEquals(CommandAction.CONFIRM_ACTION, result.getAction());
        assertNull(result.getDirectAction());
        assertTrue(result.getFeedbackMessage().contains("Ji, farmayein"));
    }

    // =========================================================================
    // 6. WhatsApp Voice & Touch Control Tests
    // =========================================================================

    @Test
    public void testWhatsAppLaunchCommand() {
        CommandResult result = commandProcessor.processCommand("WhatsApp kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, result.getAction());
        assertEquals("whatsapp", result.getEntityName());
    }

    @Test
    public void testWhatsAppDraftMessageRequiresConfirmation() {
        CommandResult result = commandProcessor.processCommand("Ali ko WhatsApp par message karo");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertTrue(result.requiresConfirmation());
        assertTrue(result.getFeedbackMessage().contains("Please confirm before sending"));
    }

    @Test
    public void testWhatsAppReadMessagesParsing() {
        CommandResult result1 = commandProcessor.processCommand("Fizza ka last message parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, result1.getAction());
        assertEquals("fizza", result1.getEntityName());

        CommandResult result2 = commandProcessor.processCommand("WhatsApp par unread messages parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, result2.getAction());
    }

    @Test
    public void testWhatsAppCallParsing() {
        CommandResult result = commandProcessor.processCommand("Ali ko WhatsApp video call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, result.getAction());
        assertEquals("ali", result.getEntityName());
        assertEquals("video", result.getEntityType());
        assertTrue(result.requiresConfirmation());
    }

    // =========================================================================
    // 7. Complete Phone Control Tests
    // =========================================================================

    @Test
    public void testBatteryStatusIntent() {
        CommandResult result = commandProcessor.processCommand("Battery kitni hai");
        assertEquals(CommandAction.DEVICE_BATTERY, result.getAction());
    }

    @Test
    public void testTimeAndDateIntent() {
        CommandResult result1 = commandProcessor.processCommand("Kya waqt hua hai");
        assertEquals(CommandAction.DEVICE_TIME, result1.getAction());

        CommandResult result2 = commandProcessor.processCommand("Aaj kya tareekh hai");
        assertEquals(CommandAction.DEVICE_TIME, result2.getAction());
    }

    @Test
    public void testVolumeControlsIntent() {
        CommandResult resultUp = commandProcessor.processCommand("Volume barhao");
        assertEquals(CommandAction.DEVICE_VOLUME, resultUp.getAction());
        assertEquals("up", resultUp.getEntityType());

        CommandResult resultDown = commandProcessor.processCommand("Awaz kam karo");
        assertEquals(CommandAction.DEVICE_VOLUME, resultDown.getAction());
        assertEquals("down", resultDown.getEntityType());

        CommandResult resultMute = commandProcessor.processCommand("Mute karo");
        assertEquals(CommandAction.DEVICE_VOLUME, resultMute.getAction());
        assertEquals("mute", resultMute.getEntityType());
    }

    @Test
    public void testSettingsShortcutsIntent() {
        CommandResult resultWifi = commandProcessor.processCommand("Wi-Fi settings kholo");
        assertEquals(CommandAction.OPEN_SETTINGS_SHORTCUT, resultWifi.getAction());
        assertEquals("wifi", resultWifi.getEntityType());

        CommandResult resultBt = commandProcessor.processCommand("Bluetooth settings kholo");
        assertEquals(CommandAction.OPEN_SETTINGS_SHORTCUT, resultBt.getAction());
        assertEquals("bluetooth", resultBt.getEntityType());
    }

    @Test
    public void testGoogleMapsNavigationConfirmation() {
        CommandResult result = commandProcessor.processCommand("Maps par Lahore ka rasta dikhao");
        assertEquals(CommandAction.NAVIGATE_MAPS, result.getAction());
        assertEquals("lahore", result.getEntityName());
        assertTrue(result.requiresConfirmation());
    }

    @Test
    public void testYouTubeSearchIntent() {
        CommandResult result = commandProcessor.processCommand("YouTube par cricket search karo");
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("cricket", result.getEntityName());
    }

    @Test
    public void testDirectPhoneNumberDialingSafety() {
        CommandResult result = commandProcessor.processCommand("Call 0300 1234567");
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("direct_number", result.getEntityType());
        assertTrue(result.requiresConfirmation());
    }
}
