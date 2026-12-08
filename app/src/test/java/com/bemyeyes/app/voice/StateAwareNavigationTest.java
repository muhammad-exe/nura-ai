package com.bemyeyes.app.voice;

import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.utils.ContactResolver;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Unit test suite for State-Aware Command-by-Command Voice Navigation Engine.
 * Tests screen detection, state transitions, context re-use, manual screen switches,
 * confirmation gates, and "Ab kya karna hai?" prompt rules.
 */
public class StateAwareNavigationTest {

    private CommandProcessor processor;
    private ConversationContext context;
    private ContactResolver resolver;

    @Before
    public void setUp() {
        resolver = new ContactResolver();
        List<ContactResolver.ContactRecord> contacts = new ArrayList<>();

        contacts.add(new ContactResolver.ContactRecord(
                "1", "Fizza",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03001234567", "Mobile"))
        ));
        contacts.add(new ContactResolver.ContactRecord(
                "2", "Ali",
                Arrays.asList(new ContactResolver.PhoneNumberEntry("03129876543", "Mobile"))
        ));
        resolver.setContacts(contacts);

        processor = new CommandProcessor(resolver);
        context = processor.getConversationContext();
    }

    @Test
    public void testCurrentStateQueryDefaultHomeScreen() {
        CommandResult result = processor.processCommand("Main kahan hoon?");
        assertEquals(CommandAction.GET_CURRENT_STATE, result.getAction());
        assertTrue(result.getFeedbackMessage().contains("home screen"));
        assertTrue(result.getFeedbackMessage().endsWith("Ab kya karna hai?"));
        assertTrue(context.isWaitingForNextCommand());
    }

    @Test
    public void testCurrentStateQueryInWhatsAppConversation() {
        BeMyEyesAccessibilityService.ScreenInfo screenInfo = new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp",
                "WhatsApp",
                NavigationState.WHATSAPP_CONVERSATION,
                "Fizza",
                "Aap WhatsApp par Fizza ki chat mein hain."
        );
        processor.setScreenInfo(screenInfo);

        CommandResult result = processor.processCommand("Where am I?");
        assertEquals(CommandAction.GET_CURRENT_STATE, result.getAction());
        assertTrue(result.getFeedbackMessage().contains("Fizza ki chat"));
        assertTrue(result.getFeedbackMessage().endsWith("Ab kya karna hai?"));
    }

    @Test
    public void testCallKaroReusesActiveWhatsAppContactWithConfirmation() {
        BeMyEyesAccessibilityService.ScreenInfo screenInfo = new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp",
                "WhatsApp",
                NavigationState.WHATSAPP_CONVERSATION,
                "Fizza",
                "Aap WhatsApp par Fizza ki chat mein hain."
        );
        processor.setScreenInfo(screenInfo);

        CommandResult result = processor.processCommand("Call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, result.getAction());
        assertTrue(result.requiresConfirmation());
        assertEquals("Fizza", result.getEntityName());
        assertTrue(result.getFeedbackMessage().contains("Kya main Fizza ko WhatsApp voice call kar doon?"));
        // Negative prompt rule: must NOT ask "Ab kya karna hai?" while confirmation is pending
        assertFalse(result.getFeedbackMessage().contains("Ab kya karna hai?"));
    }

    @Test
    public void testReadMessagesReusesActiveWhatsAppContact() {
        BeMyEyesAccessibilityService.ScreenInfo screenInfo = new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp",
                "WhatsApp",
                NavigationState.WHATSAPP_CONVERSATION,
                "Fizza",
                "Aap WhatsApp par Fizza ki chat mein hain."
        );
        processor.setScreenInfo(screenInfo);

        CommandResult result = processor.processCommand("Message parho");
        assertEquals(CommandAction.WHATSAPP_READ_MESSAGES, result.getAction());
        assertEquals("Fizza", result.getEntityName());
    }

    @Test
    public void testManualScreenSwitchToHomeClearsStaleContact() {
        // Step 1: User was in Fizza's chat
        BeMyEyesAccessibilityService.ScreenInfo chatScreen = new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp",
                "WhatsApp",
                NavigationState.WHATSAPP_CONVERSATION,
                "Fizza",
                "Aap WhatsApp par Fizza ki chat mein hain."
        );
        processor.setScreenInfo(chatScreen);
        assertEquals("Fizza", context.getCurrentWhatsAppContact());

        // Step 2: User manually went to Android Home screen
        BeMyEyesAccessibilityService.ScreenInfo homeScreen = new BeMyEyesAccessibilityService.ScreenInfo(
                "com.android.launcher3",
                "Home Screen",
                NavigationState.APP_HOME,
                null,
                "Aap phone ki home screen par hain."
        );
        processor.setScreenInfo(homeScreen);
        assertNull(context.getCurrentWhatsAppContact());

        // Step 3: Saying "Call karo" does NOT call Fizza
        CommandResult result = processor.processCommand("Call karo");
        assertNotEquals("Fizza", result.getEntityName());
    }

    @Test
    public void testManualScreenSwitchToAliUpdatesActiveContact() {
        // Step 1: User was in Fizza's chat
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Fizza", "Fizza chat"
        ));
        assertEquals("Fizza", context.getCurrentWhatsAppContact());

        // Step 2: User manually opened Ali's chat
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Ali", "Ali chat"
        ));
        assertEquals("Ali", context.getCurrentWhatsAppContact());

        // Step 3: Saying "Call karo" targets Ali
        CommandResult result = processor.processCommand("Call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, result.getAction());
        assertEquals("Ali", result.getEntityName());
        assertTrue(result.getFeedbackMessage().contains("Ali"));
        assertFalse(result.getFeedbackMessage().contains("Fizza"));
    }

    @Test
    public void testEndCallCommand() {
        CommandResult result = processor.processCommand("Call kato");
        assertEquals(CommandAction.WHATSAPP_END_CALL, result.getAction());
        assertTrue(result.getFeedbackMessage().contains("WhatsApp call khatam kar di gayi hai."));
        assertTrue(result.getFeedbackMessage().endsWith("Ab kya karna hai?"));
        assertTrue(context.isWaitingForNextCommand());
    }

    @Test
    public void testGoHomeCommand() {
        CommandResult result = processor.processCommand("Home par jao");
        assertEquals(CommandAction.GO_HOME, result.getAction());
        assertTrue(result.getFeedbackMessage().contains("Home screen par aa gaye hain."));
        assertTrue(result.getFeedbackMessage().endsWith("Ab kya karna hai?"));
        assertEquals(NavigationState.APP_HOME, context.getNavigationState());
        assertNull(context.getCurrentWhatsAppContact());
    }

    @Test
    public void testNegativePromptRuleForStopAndCancel() {
        CommandResult stopRes = processor.processCommand("Stop");
        assertEquals(CommandAction.STOP_SPEECH, stopRes.getAction());
        assertFalse(stopRes.getFeedbackMessage().contains("Ab kya karna hai?"));

        CommandResult cancelRes = processor.processCommand("Cancel");
        assertEquals(CommandAction.CANCEL_ACTION, cancelRes.getAction());
        assertFalse(cancelRes.getFeedbackMessage().contains("Ab kya karna hai?"));
    }

    @Test
    public void testVoiceActionExecutorCompletedActionAppendsAbKyaKarnaHai() {
        VoiceActionExecutor executor = new VoiceActionExecutor(null, null, null, context);

        // Flashlight ON
        CommandResult torchCmd = new CommandResult(
                CommandAction.DEVICE_TORCH, "torch on karo", "torch on karo",
                "Flashlight on kar di hai.", null, false, true, false
        );
        torchCmd.setEntityType("on");
        VoiceActionExecutor.ExecutionResult res = executor.execute(torchCmd);
        assertTrue(res.getSpokenFeedback().endsWith("Ab kya karna hai?"));
        assertTrue(context.isWaitingForNextCommand());

        // Time query
        CommandResult timeCmd = new CommandResult(
                CommandAction.DEVICE_TIME, "waqt batao", "waqt batao",
                "Time", null, false, true, false
        );
        VoiceActionExecutor.ExecutionResult timeRes = executor.execute(timeCmd);
        assertTrue(timeRes.getSpokenFeedback().endsWith("Ab kya karna hai?"));

        // Battery query
        CommandResult batteryCmd = new CommandResult(
                CommandAction.DEVICE_BATTERY, "battery kitni hai", "battery kitni hai",
                "Battery", null, false, true, false
        );
        VoiceActionExecutor.ExecutionResult battRes = executor.execute(batteryCmd);
        assertTrue(battRes.getSpokenFeedback().endsWith("Ab kya karna hai?"));
    }

    @Test
    public void testCallKaroInActiveChatFollowedByHaanInitiatesCall() {
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Fizza", "Aap WhatsApp par Fizza ki chat mein hain."
        ));

        // Step 1: "Call karo" inside Fizza chat
        CommandResult callRes = processor.processCommand("Call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, callRes.getAction());
        assertEquals("Fizza", callRes.getEntityName());
        assertTrue(callRes.requiresConfirmation());
        assertTrue(callRes.getFeedbackMessage().contains("Kya main Fizza ko WhatsApp voice call kar doon?"));
        assertTrue(context.isAwaitingConfirmation());

        // Step 2: User says "Haan" -> Initiates WhatsApp voice call
        CommandResult haanRes = processor.processCommand("Haan");
        assertEquals(CommandAction.WHATSAPP_CALL, haanRes.getAction());
        assertEquals("Fizza", haanRes.getEntityName());
        assertFalse(haanRes.requiresConfirmation());
        assertTrue(haanRes.getFeedbackMessage().contains("Fizza ko WhatsApp voice call mila di hai"));
    }

    @Test
    public void testCallKaroInActiveChatFollowedByNahiCancelsCall() {
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Fizza", "Aap WhatsApp par Fizza ki chat mein hain."
        ));

        // Step 1: "Call karo"
        CommandResult callRes = processor.processCommand("Call karo");
        assertEquals(CommandAction.WHATSAPP_CALL, callRes.getAction());
        assertTrue(callRes.requiresConfirmation());

        // Step 2: User says "Nahi" -> Cancels and places no call
        CommandResult nahiRes = processor.processCommand("Nahi");
        assertEquals(CommandAction.CANCEL_ACTION, nahiRes.getAction());
        assertFalse(nahiRes.requiresConfirmation());
        assertFalse(context.isAwaitingConfirmation());
        assertTrue(nahiRes.getFeedbackMessage().contains("cancelled") || nahiRes.getFeedbackMessage().contains("منسوخ"));
    }

    @Test
    public void testCallKaroOnWhatsAppChatListPromptsForContact() {
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CHAT_LIST, null, "Aap WhatsApp ki main screen par hain."
        ));

        CommandResult res = processor.processCommand("Call karo");
        assertEquals(CommandAction.CLARIFY_FOLLOWUP, res.getAction());
        assertTrue(res.getFeedbackMessage().contains("Kisko call karni hai"));
        assertFalse(res.getFeedbackMessage().contains("No contact found"));
    }

    @Test
    public void testExplicitDifferentContactInActiveChatInvokesContactSearch() {
        // Active chat is Fizza
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Fizza", "Aap WhatsApp par Fizza ki chat mein hain."
        ));

        // User explicitly names Ali: "Ali ko call karo"
        CommandResult res = processor.processCommand("Ali ko call karo");
        // Should resolve Ali from contacts
        assertEquals("Ali", res.getEntityName());
        assertTrue(res.getFeedbackMessage().contains("Ali"));
        assertFalse(res.getFeedbackMessage().contains("Fizza"));
    }

    @Test
    public void testMessageBhejoInActiveChatDraftsForActiveContact() {
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.whatsapp", "WhatsApp", NavigationState.WHATSAPP_CONVERSATION, "Fizza", "Aap WhatsApp par Fizza ki chat mein hain."
        ));

        // "Message bhejo" without body prompts dictation for Fizza
        CommandResult res = processor.processCommand("Message bhejo");
        assertEquals(CommandAction.WHATSAPP_MESSAGE, res.getAction());
        assertEquals("Fizza", res.getEntityName());
        assertTrue(res.getFeedbackMessage().contains("Fizza ko kya message bhejna hai"));
        assertTrue(context.isWaitingForDictation());
    }

    @Test
    public void testCurrentStateInYouTube() {
        processor.setScreenInfo(new BeMyEyesAccessibilityService.ScreenInfo(
                "com.google.android.youtube", "YouTube", NavigationState.OTHER_APP_SCREEN, null, "Aap YouTube app mein hain."
        ));

        CommandResult res = processor.processCommand("Current state batao");
        assertEquals(CommandAction.GET_CURRENT_STATE, res.getAction());
        assertTrue(res.getFeedbackMessage().contains("YouTube"));
        assertTrue(res.getFeedbackMessage().endsWith("Ab kya karna hai?"));
    }
}
