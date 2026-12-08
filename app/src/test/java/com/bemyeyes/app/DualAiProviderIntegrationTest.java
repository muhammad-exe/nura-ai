package com.bemyeyes.app;

import com.bemyeyes.app.ai.ActionProposal;
import com.bemyeyes.app.ai.AiActionParser;
import com.bemyeyes.app.ai.AiProviderConfig;
import com.bemyeyes.app.ai.AiResponse;
import com.bemyeyes.app.ai.ConversationPromptFormatter;
import com.bemyeyes.app.ai.GeminiAiProvider;
import com.bemyeyes.app.ai.GroqAiProvider;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Rigorous Unit Test Suite for BeMyEyes Dual AI Architecture (Gemini Primary + Groq Secondary).
 *
 * Covers:
 * 1. Action parsing across multiple delimiters (<<<ACTION...ACTION>>>, <<<ACTION...>>>, <<<{...}>>>)
 * 2. Parameter harmonization ("query", "search_query", "name", "target", "message")
 * 3. Complete sanitization of spoken text (no JSON, no action delimiters, no ChatML tokens)
 * 4. Whitelist and required parameter enforcement
 * 5. YouTube query extraction (removing "and", "search", "par", "karo")
 * 6. Multi-turn conversation memory preservation without placeholder turns
 * 7. Provider response encapsulation and badges
 */
public class DualAiProviderIntegrationTest {

    private CommandProcessor commandProcessor;
    private ContactResolver contactResolver;

    @Before
    public void setUp() {
        contactResolver = new ContactResolver();
        java.util.List<ContactResolver.ContactRecord> testContacts = new java.util.ArrayList<>();
        testContacts.add(new ContactResolver.ContactRecord("1", "Fizza", java.util.Collections.singletonList(
                new ContactResolver.PhoneNumberEntry("+923001234567", "Mobile")
        )));
        testContacts.add(new ContactResolver.ContactRecord("2", "Ali Khan", java.util.Collections.singletonList(
                new ContactResolver.PhoneNumberEntry("+923219876543", "Mobile")
        )));
        contactResolver.setContacts(testContacts);
        commandProcessor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // 1. Action Parser Delimiters & Parameter Extraction Tests
    // =========================================================================

    @Test
    public void testParseStandardActionWithActionClosingTag() {
        String raw = "Opening YouTube for John Cena. <<<ACTION {\"action\": \"SEARCH_YOUTUBE\", \"query\": \"John Cena\"} ACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("John Cena", result.getTarget());
        assertEquals("Opening YouTube for John Cena.", result.getSpokenText());
        assertFalse(result.getSpokenText().contains("<<<"));
        assertFalse(result.getSpokenText().contains("ACTION"));
        assertFalse(result.getSpokenText().contains("{"));
    }

    @Test
    public void testParseAlternativeDelimiterWithoutActionKeyword() {
        String raw = "Sure! <<<ACTION {\"action\": \"SEARCH_YOUTUBE\", \"target\": \"John Cena\"}>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("John Cena", result.getTarget());
        assertEquals("Sure!", result.getSpokenText());
    }

    @Test
    public void testParseRawJsonBraceDelimiter() {
        String raw = "I will search that. <<< {\"action\": \"SEARCH_YOUTUBE\", \"search_query\": \"John Cena\"} >>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("John Cena", result.getTarget());
        assertEquals("I will search that.", result.getSpokenText());
    }

    @Test
    public void testParseContactNameFieldHarmonization() {
        String raw = "Calling Fizza now. <<<ACTION {\"action\": \"PHONE_CALL\", \"name\": \"Fizza\"} ACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("Fizza", result.getTarget());
        assertEquals("Calling Fizza now.", result.getSpokenText());
    }

    @Test
    public void testParseWhatsAppMessageWithMessagePayload() {
        String raw = "Sending message to Fizza. <<<ACTION {\"action\": \"WHATSAPP_MESSAGE\", \"target\": \"Fizza\", \"message\": \"Hello, how are you?\"} ACTION>>>";
        ActionProposal proposal = AiActionParser.parseProposal(raw);

        assertTrue(proposal.hasAction());
        assertEquals(CommandAction.WHATSAPP_MESSAGE, proposal.getAction());
        assertEquals("Fizza", proposal.getTarget());
        assertEquals("Hello, how are you?", proposal.getMessageText());
        assertEquals("Sending message to Fizza.", proposal.getSpokenText());
    }

    @Test
    public void testParseMalformedJsonHandledSafelyWithoutCrash() {
        String raw = "Here is some text. <<<ACTION {bad_json_not_valid} ACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertFalse(result.hasAction());
        assertEquals("Here is some text.", result.getSpokenText());
        assertFalse(result.getSpokenText().contains("ACTION"));
    }

    @Test
    public void testParseMissingRequiredParameterRejectsAction() {
        // Missing target / query for SEARCH_YOUTUBE
        String raw = "Searching YouTube. <<<ACTION {\"action\": \"SEARCH_YOUTUBE\"} ACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertFalse(result.hasAction());
        assertEquals("Searching YouTube.", result.getSpokenText());
    }

    @Test
    public void testParseUnwhitelistedActionRejectedSafely() {
        String raw = "Restarting phone. <<<ACTION {\"action\": \"REBOOT_DEVICE\", \"target\": \"system\"} ACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertFalse(result.hasAction());
        assertEquals("Restarting phone.", result.getSpokenText());
    }

    @Test
    public void testParsePureConversationNeverGeneratesAction() {
        String raw = "Allama Iqbal was a philosopher, poet and politician in British India who inspired the Pakistan Movement.";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertFalse(result.hasAction());
        assertNull(result.getAction());
        assertEquals(raw, result.getSpokenText());
    }

    @Test
    public void testParseStripChatMlTokens() {
        String raw = "<|im_start|>assistant\nI am doing great, how can I assist you today?<|im_end|>";
        AiActionParser.AiActionResult result = AiActionParser.parse(raw);

        assertFalse(result.hasAction());
        assertEquals("I am doing great, how can I assist you today?", result.getSpokenText());
    }

    // =========================================================================
    // 2. Command Processor YouTube & Action Extraction Tests
    // =========================================================================

    @Test
    public void testYouTubeQueryExtractionWithAndKeyword() {
        CommandResult result = commandProcessor.processCommand("Open YouTube and search John Cena.");
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("john cena", result.getEntityName().toLowerCase());
    }

    @Test
    public void testYouTubeQueryExtractionUrduStyle() {
        CommandResult result = commandProcessor.processCommand("YouTube par John Cena search karo");
        assertEquals(CommandAction.SEARCH_YOUTUBE, result.getAction());
        assertEquals("john cena", result.getEntityName().toLowerCase());
    }

    @Test
    public void testWhatsAppLaunchCommand() {
        CommandResult result = commandProcessor.processCommand("WhatsApp kholo");
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, result.getAction());
        assertEquals("whatsapp", result.getEntityName());
    }

    @Test
    public void testGoogleMapsSearchCommand() {
        CommandResult result = commandProcessor.processCommand("Google Maps par Lahore search karo");
        assertEquals(CommandAction.NAVIGATE_MAPS, result.getAction());
        assertEquals("lahore", result.getEntityName().toLowerCase());
    }

    @Test
    public void testFlashlightOnCommand() {
        CommandResult result = commandProcessor.processCommand("Flashlight on karo");
        assertEquals(CommandAction.DEVICE_TORCH, result.getAction());
        assertEquals("on", result.getEntityType());
    }

    // =========================================================================
    // 3. Conversation Memory & No-Placeholder Tests
    // =========================================================================

    @Test
    public void testUnknownCommandDoesNotAddPlaceholderTurn() {
        ConversationContext context = commandProcessor.getConversationContext();
        assertEquals(0, context.getTurnCount());

        // Processing an unknown command that routes to AI
        CommandResult result = commandProcessor.processCommand("Who was Allama Iqbal?");
        assertEquals(CommandAction.UNKNOWN, result.getAction());

        // CRITICAL: Turn count must STILL be 0! No premature placeholder turn!
        assertEquals(0, context.getTurnCount());
    }

    @Test
    public void testMultiTurnNameRecallContextPipeline() {
        ConversationContext context = commandProcessor.getConversationContext();

        // Turn 1: User introduces name, AI responds
        context.recordTurn("Mera naam Ali hai.", "Aap se mil kar khushi hui, Ali.", CommandAction.UNKNOWN);
        assertEquals(1, context.getTurnCount());

        // Format prompt for Turn 2
        String prompt = ConversationPromptFormatter.formatPrompt("Mera naam kya hai?", context);

        // Verify past user turn and past assistant turn are in the prompt
        assertTrue(prompt.contains("Mera naam Ali hai."));
        assertTrue(prompt.contains("Aap se mil kar khushi hui, Ali."));
        assertTrue(prompt.contains("Mera naam kya hai?"));
    }

    @Test
    public void testConversationTurnSanitizationInPrompt() {
        ConversationContext context = commandProcessor.getConversationContext();

        // Past turn contained internal action
        context.recordTurn("Call Ali", "Calling Ali now. <<<ACTION {\"action\": \"PHONE_CALL\", \"target\": \"Ali\"} ACTION>>>", CommandAction.PHONE_CALL);

        String prompt = ConversationPromptFormatter.formatPrompt("What is the time?", context);

        // Internal action tag must be stripped from injected prompt history (excluding system prompt instructions)
        int historyStart = prompt.indexOf("<|im_end|>\n<|im_start|>user");
        String historyPart = (historyStart >= 0) ? prompt.substring(historyStart) : prompt;
        assertFalse(historyPart.contains("<<<ACTION"));
        assertTrue(historyPart.contains("Calling Ali now."));
    }

    // =========================================================================
    // 4. Provider Response & Configuration Tests
    // =========================================================================

    @Test
    public void testGeminiResponseBadge() {
        AiResponse res = new AiResponse("Hello!", null, "Gemini", "gemini-3.1-flash-lite", 10, 5);
        assertEquals("Gemini se jawab mila", res.getProviderBadge());
        assertEquals("Gemini", res.getProviderName());
        assertEquals("gemini-3.1-flash-lite", res.getModelName());
    }

    @Test
    public void testGroqResponseBadge() {
        AiResponse res = new AiResponse("Hello from Groq!", null, "Groq", "openai/gpt-oss-20b", 12, 6);
        assertEquals("Groq se jawab mila", res.getProviderBadge());
        assertEquals("Groq", res.getProviderName());
    }

    @Test
    public void testApiKeyMasking() {
        String masked = AiProviderConfig.maskApiKey("TEST_DUMMY_KEY_1234567890_ABCD");
        assertEquals("TEST••••••••ABCD", masked);
        assertFalse(masked.contains("1234567890"));
    }
}
