package com.bemyeyes.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.bemyeyes.app.ai.AiActionParser;
import com.bemyeyes.app.ai.ConversationPromptFormatter;
import com.bemyeyes.app.ai.LlamaEngine;
import com.bemyeyes.app.ai.LocalAiManager;
import com.bemyeyes.app.ai.ModelDownloadManager;
import com.bemyeyes.app.utils.ContactResolver;
import com.bemyeyes.app.voice.CommandAction;
import com.bemyeyes.app.voice.CommandProcessor;
import com.bemyeyes.app.voice.CommandResult;
import com.bemyeyes.app.voice.ConversationContext;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Comprehensive unit tests for Stages 3B–3E: Local AI Runtime,
 * Prompt Formatting, Structured Action Proposals, Whitelist Validation, and Safety Gates.
 */
public class LocalAiIntegrationTest {

    private LlamaEngine llamaEngine;
    private CommandProcessor processor;
    private ContactResolver contactResolver;

    @Before
    public void setUp() {
        llamaEngine = new LlamaEngine();
        contactResolver = new ContactResolver();
        contactResolver.setContacts(Collections.singletonList(
                new ContactResolver.ContactRecord("1", "Ali", Collections.singletonList(
                        new ContactResolver.PhoneNumberEntry("+923001234567", "Mobile")
                ))
        ));
        processor = new CommandProcessor(contactResolver);
    }

    // =========================================================================
    // 1. Stage 3B: LlamaEngine Lifecycle & Error Gates (No Simulation)
    // =========================================================================

    @Test
    public void testLlamaEngineInitialState() {
        assertEquals(LlamaEngine.ModelState.NOT_LOADED, llamaEngine.getState());
        assertEquals("", llamaEngine.getLastErrorMessage());
    }

    @Test
    public void testLlamaEngineLoadModelEmptyPathFails() {
        boolean success = llamaEngine.loadModel("", 4, 1536);
        assertFalse(success);
        assertEquals(LlamaEngine.ModelState.ERROR, llamaEngine.getState());
        assertTrue(llamaEngine.getLastErrorMessage().contains("Model path cannot be null or empty"));
    }

    @Test
    public void testLlamaEngineLoadModelNonExistentFileFails() {
        boolean success = llamaEngine.loadModel("/non/existent/path/qwen2.5-1.5b.gguf", 4, 1536);
        assertFalse(success);
        assertEquals(LlamaEngine.ModelState.ERROR, llamaEngine.getState());
        assertTrue(llamaEngine.getLastErrorMessage().contains("Model file does not exist"));
    }

    @Test
    public void testLlamaEngineGenerateWithoutModelLoadedFails() {
        AtomicBoolean errorCalled = new AtomicBoolean(false);
        String result = llamaEngine.generate("Hello", 64, 0.7f, new LlamaEngine.GenerationCallback() {
            @Override
            public void onToken(String token) {}

            @Override
            public void onComplete(String fullResponse) {}

            @Override
            public void onError(String errorMessage) {
                errorCalled.set(true);
                assertTrue(errorMessage.contains("Cannot generate: model is not ready"));
            }
        });

        assertTrue(errorCalled.get());
        assertTrue(result.contains("Cannot generate"));
    }

    // =========================================================================
    // 2. Stage 3B: ModelDownloadManager Metadata, Consent & Checksums
    // =========================================================================

    @Test
    public void testModelMetadataVerification() {
        assertEquals("qwen2.5-1.5b-instruct-q4_k_m.gguf", ModelDownloadManager.MODEL_FILE_NAME);
        assertEquals("qwen2.5-1.5b-instruct-q4_k_m.gguf.part", ModelDownloadManager.PART_FILE_NAME);
        assertEquals(1117320736L, ModelDownloadManager.MODEL_FILE_SIZE_BYTES); // 1,117,320,736 bytes (~1.04 GB)
        assertTrue(ModelDownloadManager.REQUIRED_FREE_BYTES >= 2_000_000_000L); // 2.0 GB
        assertEquals("6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", ModelDownloadManager.EXPECTED_SHA256);
        assertTrue(ModelDownloadManager.MODEL_LICENSE.contains("Apache 2.0"));
    }

    @Test
    public void testDownloadRequiresUserConsent() {
        ModelDownloadManager dm = ModelDownloadManager.getInstance();
        dm.setUserConsent(false);
        assertFalse(dm.hasUserConsent());

        AtomicBoolean errorCalled = new AtomicBoolean(false);
        dm.startDownload(null, new ModelDownloadManager.DownloadListener() {
            @Override
            public void onStateChanged(ModelDownloadManager.DownloadState state, String statusMessage) {}

            @Override
            public void onProgress(int progressPercent, long bytesDownloaded, long totalBytes) {}

            @Override
            public void onCompleted(java.io.File modelFile) {}

            @Override
            public void onError(String errorMessage) {
                errorCalled.set(true);
                assertTrue(errorMessage.contains("User consent required"));
            }
        });

        assertTrue(errorCalled.get());
    }

    @Test
    public void testCalculateSha256OfFile() throws Exception {
        File temp = File.createTempFile("test_hash", ".txt");
        temp.deleteOnExit();
        try (FileOutputStream fos = new FileOutputStream(temp)) {
            fos.write("BeMyEyes Official Model Checksum Test".getBytes(StandardCharsets.UTF_8));
        }

        String hash = ModelDownloadManager.calculateFileSha256(temp);
        assertNotNull(hash);
        assertEquals(64, hash.length()); // SHA-256 is 64 hex characters
    }

    @Test
    public void testVerifyModelIntegrityReturnsFalseWhenFileMissing() {
        ModelDownloadManager dm = ModelDownloadManager.getInstance();
        assertFalse(dm.verifyModelIntegrity(null));
    }

    // =========================================================================
    // 3. Stage 3C: ChatML Prompt Formatter & Multi-Turn Context
    // =========================================================================

    @Test
    public void testPromptFormatterStructure() {
        ConversationContext context = new ConversationContext();
        context.recordTurn("What is the sun?", "The sun is a star.", CommandAction.UNKNOWN);

        String formatted = ConversationPromptFormatter.formatPrompt("Why is it so hot?", context);

        assertTrue(formatted.contains("<|im_start|>system"));
        assertTrue(formatted.contains("BeMyEyes"));
        assertTrue(formatted.contains("English, Urdu, and Roman Urdu"));
        assertTrue(formatted.contains("<<<ACTION"));
        assertTrue(formatted.contains("<|im_end|>"));

        // Context injection
        assertTrue(formatted.contains("<|im_start|>user\nWhat is the sun?\n<|im_end|>"));
        assertTrue(formatted.contains("<|im_start|>assistant\nThe sun is a star.\n<|im_end|>"));

        // Current query
        assertTrue(formatted.contains("<|im_start|>user\nWhy is it so hot?\n<|im_end|>"));
        assertTrue(formatted.endsWith("<|im_start|>assistant\n"));
    }

    // =========================================================================
    // 4. Stage 3D: AiActionParser & Whitelist Security Gate
    // =========================================================================

    @Test
    public void testParsePhoneCallAction() {
        String completion = "I will call Ali for you.\n<<<ACTION\n{\"action\": \"PHONE_CALL\", \"target\": \"Ali\", \"reply\": \"Calling Ali.\"}\nACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.PHONE_CALL, result.getAction());
        assertEquals("Ali", result.getTarget());
        assertEquals("I will call Ali for you.", result.getSpokenText());
        assertFalse(result.getSpokenText().contains("<<<ACTION"));
    }

    @Test
    public void testParseTorchAction() {
        String completion = "Switching on the torch now.\n<<<ACTION\n{\"action\": \"DEVICE_TORCH\", \"target\": \"on\", \"reply\": \"Turning torch on.\"}\nACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.DEVICE_TORCH, result.getAction());
        assertEquals("on", result.getTarget());
    }

    @Test
    public void testParseAppLaunch() {
        String completion = "Opening WhatsApp.\n<<<ACTION\n{\"action\": \"LAUNCH_EXTERNAL_APP\", \"target\": \"whatsapp\", \"reply\": \"Opening WhatsApp.\"}\nACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        assertTrue(result.hasAction());
        assertEquals(CommandAction.LAUNCH_EXTERNAL_APP, result.getAction());
        assertEquals("whatsapp", result.getTarget());
    }

    @Test
    public void testParseRejectsUnwhitelistedAction() {
        String completion = "Transferring payment.\n<<<ACTION\n{\"action\": \"SEND_PAYMENT\", \"target\": \"100\", \"reply\": \"Transferring 100.\"}\nACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        // Security check: Must NOT approve unwhitelisted action
        assertFalse(result.hasAction());
        assertEquals(CommandAction.UNKNOWN, result.getAction());
        assertEquals("Transferring payment.", result.getSpokenText());
    }

    @Test
    public void testParseMalformedJsonSafeHandling() {
        String completion = "Opening camera.\n<<<ACTION\n{not_valid_json}\nACTION>>>";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        assertFalse(result.hasAction());
        assertEquals(CommandAction.UNKNOWN, result.getAction());
        assertEquals("Opening camera.", result.getSpokenText());
    }

    @Test
    public void testParsePureConversationalResponse() {
        String completion = "The sky is blue because of Rayleigh scattering in Earth's atmosphere.";
        AiActionParser.AiActionResult result = AiActionParser.parse(completion);

        assertFalse(result.hasAction());
        assertNull(result.getAction());
        assertEquals("The sky is blue because of Rayleigh scattering in Earth's atmosphere.", result.getSpokenText());
    }

    // =========================================================================
    // 5. Stage 3D: CommandProcessor Safe Action Execution
    // =========================================================================

    @Test
    public void testProcessAiProposedPhoneCallAction() {
        AiActionParser.AiActionResult action = new AiActionParser.AiActionResult(
                true, CommandAction.PHONE_CALL, "Ali", "Calling Ali.", null
        );

        CommandResult res = processor.processAiProposedAction(action, "Phone Ali");
        assertEquals(CommandAction.PHONE_CALL, res.getAction());
        assertEquals("Ali", res.getEntityName());
        assertEquals("contact_resolved", res.getEntityType());
        assertTrue(res.getFeedbackMessage().contains("Contact resolved: Ali"));
        // CRITICAL SAFETY CHECK: No call placed without explicit affirmative confirmation
        assertTrue(res.requiresConfirmation());
    }

    @Test
    public void testProcessAiProposedTorchAction() {
        AiActionParser.AiActionResult action = new AiActionParser.AiActionResult(
                true, CommandAction.DEVICE_TORCH, "on", "Turning torch on.", null
        );

        CommandResult res = processor.processAiProposedAction(action, "Turn on the flashlight");
        assertEquals(CommandAction.DEVICE_TORCH, res.getAction());
        assertEquals("on", res.getEntityType());
    }

    @Test
    public void testProcessAiProposedMapsAction() {
        AiActionParser.AiActionResult action = new AiActionParser.AiActionResult(
                true, CommandAction.NAVIGATE_MAPS, "Lahore Fort", "Opening Maps for Lahore Fort.", null
        );

        CommandResult res = processor.processAiProposedAction(action, "Take me to Lahore Fort");
        assertEquals(CommandAction.NAVIGATE_MAPS, res.getAction());
        assertEquals("Lahore Fort", res.getEntityName());
        assertTrue(res.isExternalAction());
    }

    // =========================================================================
    // 6. Stage 3E: LocalAiManager Initialization States & Robustness
    // =========================================================================

    @Test
    public void testAssistantAiStateNotDownloadedWhenNoFile() {
        LocalAiManager aiManager = LocalAiManager.getInstance();
        LocalAiManager.AssistantAiState state = aiManager.getAssistantAiState(null);
        assertEquals(LocalAiManager.AssistantAiState.NOT_DOWNLOADED, state);
    }

    @Test
    public void testInitializeModelMissingFileReportsError() throws Exception {
        LocalAiManager aiManager = LocalAiManager.getInstance();
        AtomicBoolean errorReported = new AtomicBoolean(false);

        aiManager.initializeModel(null, new LocalAiManager.InitCallback() {
            @Override
            public void onSuccess() {}

            @Override
            public void onError(String message) {
                errorReported.set(true);
                assertTrue(message.contains("Model weights not found") || message.contains("Model file not found"));
            }
        });

        Thread.sleep(100);
        assertTrue(errorReported.get());
    }

    @Test
    public void testDuplicateInitializationPrevention() {
        LocalAiManager aiManager = LocalAiManager.getInstance();
        // If already ready or loading, calling initializeModel does not throw or re-trigger
        aiManager.initializeModel(null, null);
        aiManager.initializeModel(null, null);
        assertNotNull(aiManager.getAssistantAiState(null));
    }

    @Test
    public void testConversationalResponseWhileNotDownloadedExplainsSettings() throws Exception {
        LocalAiManager aiManager = LocalAiManager.getInstance();
        AtomicBoolean responseReceived = new AtomicBoolean(false);

        aiManager.generateConversationalResponse(
                "How are you?",
                new ConversationContext(),
                (spokenResponse, actionResult) -> {
                    responseReceived.set(true);
                    assertNotNull(spokenResponse);
                    assertTrue(spokenResponse.contains("Settings") || spokenResponse.contains("download nahi hua"));
                }
        );

        Thread.sleep(150); // Wait for background executor
        assertTrue(responseReceived.get());
    }

    @Test
    public void testNativeInitializationFailureReportsActualError() {
        LlamaEngine engine = new LlamaEngine();
        boolean loaded = engine.loadModel("/invalid/path.gguf", 4, 1536);
        assertFalse(loaded);
        assertEquals(LlamaEngine.ModelState.ERROR, engine.getState());
        assertTrue(engine.getLastErrorMessage().contains("Model file does not exist"));
    }

    @Test
    public void testSentenceStreamBufferSplitsSentencesAndShieldsActionTags() {
        LocalAiManager.SentenceStreamBuffer buffer = new LocalAiManager.SentenceStreamBuffer();

        // 1. Chunked stream with action block and two conversational sentences
        List<String> s1 = buffer.appendChunk("Main theek ");
        assertTrue(s1.isEmpty());

        List<String> s2 = buffer.appendChunk("hoon. Aap kaise ");
        assertEquals(1, s2.size());
        assertEquals("Main theek hoon.", s2.get(0));

        List<String> s3 = buffer.appendChunk("hain? <<<ACTION {\"action\": \"DEVICE_TORCH\"} ACTION>>>");
        assertEquals(1, s3.size());
        assertEquals("Aap kaise hain?", s3.get(0));

        String remaining = buffer.getRemainingSentence();
        assertTrue(remaining.isEmpty());

        // Verify raw text preserves the action tag for AiActionParser
        String raw = buffer.getRawText();
        assertTrue(raw.contains("<<<ACTION"));
        AiActionParser.AiActionResult action = AiActionParser.parse(raw);
        assertTrue(action.hasAction());
        assertEquals(CommandAction.DEVICE_TORCH, action.getAction());
    }

    @Test
    public void testSentenceStreamBufferUrduPunctuationAndDecimals() {
        LocalAiManager.SentenceStreamBuffer buffer = new LocalAiManager.SentenceStreamBuffer();

        // Decimals (e.g. 3.14) must not break sentence
        List<String> s1 = buffer.appendChunk("Version 2.5 is ready. ");
        assertEquals(1, s1.size());
        assertEquals("Version 2.5 is ready.", s1.get(0));

        // Urdu terminators (۔ and ؟)
        List<String> s2 = buffer.appendChunk("میں بالکل ٹھیک ہوں۔ ");
        assertEquals(1, s2.size());
        assertEquals("میں بالکل ٹھیک ہوں۔", s2.get(0));

        List<String> s3 = buffer.appendChunk("آپ کا کیا حال ہے؟");
        assertEquals(1, s3.size());
        assertEquals("آپ کا کیا حال ہے؟", s3.get(0));
    }
}
