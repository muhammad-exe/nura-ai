package com.bemyeyes.app.voice;

import com.bemyeyes.app.activities.EmergencyActivity;
import com.bemyeyes.app.activities.HistoryActivity;
import com.bemyeyes.app.activities.MainActivity;
import com.bemyeyes.app.activities.ObjectDetectionActivity;
import com.bemyeyes.app.activities.ReaderActivity;
import com.bemyeyes.app.activities.RemindersActivity;
import com.bemyeyes.app.activities.SettingsActivity;
import com.bemyeyes.app.dsa.CustomTrie;
import com.bemyeyes.app.utils.ContactResolver;
import android.util.Log;

import java.util.List;

/**
 * Advanced Bilingual NLU Command Processor for BeMyEyes.
 *
 * Normalizes English, Urdu script, Roman Urdu, and mixed speech,
 * integrates ContactResolver for contact ambiguity and multi-number resolution,
 * manages short-lived conversation context, and safely routes commands.
 *
 * Stage 2 Conversational Loop:
 * - STOP: immediately silences audio and stops speech playback
 * - REPEAT: repeats the last complete spoken response without re-executing any action
 * - CANCEL: cancels pending confirmations and selections safely
 * - GREETINGS: friendly greeting with usage guide
 * - Multi-turn disambiguation: handles "first one", "second one", "mobile wala", "work", last-4 digits
 * - Strict safety: no calls placed, no repeated execution on repeat, unrelated "yes" does not trigger actions
 */
public class CommandProcessor {

    private static final String TAG = "CommandProcessor";

    private final CustomTrie commandTrie;
    private final ConversationContext conversationContext;
    private ContactResolver contactResolver;

    public CommandProcessor() {
        this(new ContactResolver());
    }

    public CommandProcessor(ContactResolver contactResolver) {
        this.commandTrie = new CustomTrie();
        this.conversationContext = new ConversationContext();
        this.contactResolver = (contactResolver != null) ? contactResolver : new ContactResolver();
        registerCommands();
    }

    public ConversationContext getConversationContext() {
        return conversationContext;
    }

    public ContactResolver getContactResolver() {
        return contactResolver;
    }

    public void setContactResolver(ContactResolver contactResolver) {
        if (contactResolver != null) {
            this.contactResolver = contactResolver;
        }
    }

    /**
     * Registers all supported commands and their natural accessibility variations
     * into the CustomTrie data structure.
     */
    private void registerCommands() {
        // --- 1. Smart Reader (English, Roman Urdu, Urdu Script) ---
        register(CommandAction.OPEN_READER.name(), "open reader", "Opening Smart Reader. (اسمارٹ ریڈر کھول رہے ہیں)");
        register(CommandAction.OPEN_READER.name(), "reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "reader kholo", "Opening Smart Reader. (ریڈر کھول رہے ہیں)");
        register(CommandAction.OPEN_READER.name(), "reader chalao", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "open book reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "read text", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "text read karo", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "read document", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "kitab parho", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "kitab parh kar sunao", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "text parho", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "ye parho", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "parh kar sunao", "Opening Smart Reader.");
        register(CommandAction.OPEN_READER.name(), "dastaveez parho", "Opening Smart Reader.");

        // --- 2. Smart Reader variations ---
        register(CommandAction.OPEN_SMART_READER.name(), "open smart reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_SMART_READER.name(), "smart reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_SMART_READER.name(), "smart reader kholo", "Opening Smart Reader.");
        register(CommandAction.OPEN_SMART_READER.name(), "smart reader chalao", "Opening Smart Reader.");

        // --- 3. Object Detection ---
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "open object detection", "Opening Object Detection. (آبجیکٹ ڈیٹیکشن کھول رہے ہیں)");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detection", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detection kholo", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detector", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detector kholo", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "detect objects", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "detect object", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "objects detect karo", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detect karo", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "cheezain dekho", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "cheezain pehchano", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "samnay kya hai", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "aaspas kya hai", "Opening Object Detection.");

        // --- 4. Reminders ---
        register(CommandAction.OPEN_REMINDERS.name(), "reminders", "Opening Voice Reminders.");
        register(CommandAction.OPEN_REMINDERS.name(), "reminders kholo", "Opening Voice Reminders.");
        register(CommandAction.OPEN_REMINDERS.name(), "open reminders", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "create reminder", "Opening Voice Reminders. (ریمائنڈرز کھول رہے ہیں)");
        register(CommandAction.CREATE_REMINDER.name(), "reminder", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "reminder kholo", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "set reminder", "Opening Voice Reminders.");
        register(CommandAction.SHOW_REMINDERS.name(), "show reminders", "Listing reminders.");
        register(CommandAction.SHOW_REMINDERS.name(), "show my reminders", "Listing reminders.");
        register(CommandAction.SHOW_REMINDERS.name(), "reminders sunao", "Listing reminders.");
        register(CommandAction.SHOW_REMINDERS.name(), "reminders batao", "Listing reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "aaj ka reminder batao", "Opening Voice Reminders. (آج کے ریمائنڈرز دیکھ رہے ہیں)");
        register(CommandAction.SHOW_REMINDERS.name(), "reminder batao", "Opening Voice Reminders.");
        register(CommandAction.DELETE_ALL_REMINDERS.name(), "delete all reminders", "Deleting all reminders.");
        register(CommandAction.DELETE_ALL_REMINDERS.name(), "tamam reminders delete karo", "Deleting all reminders.");

        // --- 5. Emergency SOS (Strict safety gate) ---
        register(CommandAction.OPEN_EMERGENCY.name(), "open emergency", "Opening Emergency SOS.");
        register(CommandAction.OPEN_EMERGENCY.name(), "emergency screen", "Opening Emergency SOS.");
        register(CommandAction.EMERGENCY_HELP.name(), "emergency help", "Opening Emergency SOS. Please confirm before sending alerts. (ایمرجنسی ایس او ایس کھول رہے ہیں، تصدیق ضروری ہے)");
        register(CommandAction.EMERGENCY_HELP.name(), "emergency", "Opening Emergency SOS. Please confirm before sending alerts.");
        register(CommandAction.EMERGENCY_HELP.name(), "sos", "Opening Emergency SOS.");
        register(CommandAction.EMERGENCY_HELP.name(), "call for help", "Opening Emergency SOS.");
        register(CommandAction.EMERGENCY_HELP.name(), "madad chahiye", "Opening Emergency SOS. Please confirm before alerts.");
        register(CommandAction.EMERGENCY_STATUS.name(), "emergency status", "Emergency status.");
        register(CommandAction.EMERGENCY_STATUS.name(), "emergency contact", "Emergency status.");
        register(CommandAction.EMERGENCY_STATUS.name(), "emergency number", "Emergency status.");

        // --- 5B. Voice Menu & Voice Assistant ---
        register(CommandAction.VOICE_MENU_PROMPT.name(), "main menu", "Ji, main sun raha hoon. Aap kya karna chahte hain?");
        register(CommandAction.VOICE_MENU_PROMPT.name(), "menu", "Ji, main sun raha hoon. Aap kya karna chahte hain?");
        register(CommandAction.VOICE_MENU_PROMPT.name(), "menu kholo", "Ji, main sun raha hoon. Aap kya karna chahte hain?");
        register(CommandAction.OPEN_VOICE_ASSISTANT.name(), "voice assistant", "Opening Voice Assistant.");
        register(CommandAction.OPEN_VOICE_ASSISTANT.name(), "assistant", "Opening Voice Assistant.");
        register(CommandAction.OPEN_VOICE_ASSISTANT.name(), "assistant kholo", "Opening Voice Assistant.");

        // --- 6. Settings ---
        register(CommandAction.GO_TO_SETTINGS.name(), "go to settings", "Opening Settings. (سیٹنگز کھول رہے ہیں)");
        register(CommandAction.GO_TO_SETTINGS.name(), "settings", "Opening Settings.");
        register(CommandAction.GO_TO_SETTINGS.name(), "settings kholo", "Opening Settings. (سیٹنگز کھول رہے ہیں)");
        register(CommandAction.GO_TO_SETTINGS.name(), "settings open karo", "Opening Settings.");
        register(CommandAction.GO_TO_SETTINGS.name(), "accessibility settings", "Opening Settings.");

        // --- 7. History & Saved Documents ---
        register(CommandAction.OPEN_HISTORY.name(), "open history", "Opening History. (ہسٹری کھول رہے ہیں)");
        register(CommandAction.OPEN_HISTORY.name(), "history", "Opening History.");
        register(CommandAction.OPEN_HISTORY.name(), "history kholo", "Opening History.");
        register(CommandAction.OPEN_HISTORY.name(), "saved documents", "Opening History.");
        register(CommandAction.OPEN_HISTORY.name(), "meri saved documents kholo", "Opening History. (محفوظ شدہ دستاویزات کھول رہے ہیں)");

        // --- 8. What can you do? ---
        register(CommandAction.WHAT_CAN_YOU_DO.name(), "what can you do", "I can open apps like WhatsApp and YouTube, help you read, detect objects, navigate maps, and toggle the torch. (میں ایپس کھولنے، میپ دیکھنے، اور ریڈر چلانے میں مدد کر سکتا ہوں)");
        register(CommandAction.WHAT_CAN_YOU_DO.name(), "tum kya kar sakte ho", "I can open apps like WhatsApp and YouTube, help you read, detect objects, and navigate maps. (میں ایپس کھولنے اور رہنمائی میں مدد کر سکتا ہوں)");

        // --- 9. Help ---
        register(CommandAction.HELP.name(), "help", "Say: Open WhatsApp, YouTube kholo, Torch on karo, Ghar ka rasta dikhao, or Open reader. (آپ واٹس ایپ کھولو، یوٹیوب یا ریڈر کہہ سکتے ہیں)");
        register(CommandAction.HELP.name(), "madad", "Say: Open WhatsApp, YouTube kholo, Torch on karo, or Open reader. (مدد کے لیے واٹس ایپ کھولو یا ریڈر بولیں)");

        // --- 10. Go Home ---
        register(CommandAction.GO_HOME.name(), "go home", "Going to Home dashboard. (ہوم اسکرین پر جا رہے ہیں)");
        register(CommandAction.GO_HOME.name(), "home", "Going to Home dashboard.");
        register(CommandAction.GO_HOME.name(), "home screen", "Going to Home dashboard.");
        register(CommandAction.GO_HOME.name(), "dashboard", "Going to Home dashboard.");
        register(CommandAction.GO_HOME.name(), "home par jao", "Going to Home dashboard.");
        register(CommandAction.GO_HOME.name(), "home screen par jao", "Going to Home dashboard.");
        register(CommandAction.GO_HOME.name(), "home jao", "Going to Home dashboard.");

        // --- 10B. Current State Query ---
        register(CommandAction.GET_CURRENT_STATE.name(), "main kahan hoon", "Screen status");
        register(CommandAction.GET_CURRENT_STATE.name(), "where am i", "Screen status");
        register(CommandAction.GET_CURRENT_STATE.name(), "current state", "Screen status");
        register(CommandAction.GET_CURRENT_STATE.name(), "state kya hai", "Screen status");

        // --- 10C. WhatsApp End Call ---
        register(CommandAction.WHATSAPP_END_CALL.name(), "end call", "WhatsApp call khatam kar di gayi hai.");
        register(CommandAction.WHATSAPP_END_CALL.name(), "call end karo", "WhatsApp call khatam kar di gayi hai.");
        register(CommandAction.WHATSAPP_END_CALL.name(), "call kato", "WhatsApp call khatam kar di gayi hai.");
        register(CommandAction.WHATSAPP_END_CALL.name(), "call band karo", "WhatsApp call khatam kar di gayi hai.");

        // --- 11. Conversational Cancellation ---
        register(CommandAction.CANCEL_ACTION.name(), "cancel", "Action cancelled. (عمل منسوخ کر دیا گیا)");
        register(CommandAction.CANCEL_ACTION.name(), "ruko", "Action cancelled. (روک دیا گیا)");
        register(CommandAction.CANCEL_ACTION.name(), "band karo", "Action cancelled. (بند کر دیا گیا)");
        register(CommandAction.CANCEL_ACTION.name(), "khatam karo", "Action cancelled.");
    }

    private void register(String actionKey, String phrase, String feedback) {
        commandTrie.insert(normalize(phrase), actionKey, phrase, feedback);
    }

    public String normalize(String text) {
        return BilingualNormalizer.normalize(text);
    }

    /**
     * Processes recognized speech, performs entity extraction and context resolution,
     * and produces a structured CommandResult.
     */
    public CommandResult processCommand(String rawSpeech) {
        if (rawSpeech == null || rawSpeech.trim().isEmpty()) {
            return CommandResult.empty(rawSpeech);
        }

        // Live Accessibility Screen Synchronization
        com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService a11y = com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService.getInstance();
        if (a11y != null) {
            try {
                com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService.ScreenInfo screenInfo = a11y.getCurrentScreenInfo();
                if (screenInfo != null) {
                    conversationContext.updateFromScreenInfo(screenInfo);
                }
            } catch (Exception ignored) {}
        }

        String normalized = normalize(rawSpeech);
        if (normalized.isEmpty()) {
            return CommandResult.empty(rawSpeech);
        }

        // 1. STOP control: immediately silence audio and return to idle state
        if (isStopCommand(normalized)) {
            CommandResult result = new CommandResult(
                    CommandAction.STOP_SPEECH,
                    rawSpeech,
                    normalized,
                    "Stopped. (خاموش)",
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.STOP_SPEECH);
            return result;
        }

        // 2. REPEAT control: repeat the last complete spoken response without re-executing any action
        if (isRepeatCommand(normalized)) {
            String lastSpoken = conversationContext.getLastSpokenResponse();
            String feedback = (lastSpoken != null && !lastSpoken.trim().isEmpty())
                    ? lastSpoken
                    : "Nothing to repeat. (دہرانے کے لیے کچھ نہیں ہے)";
            CommandResult result = new CommandResult(
                    CommandAction.REPEAT_SPEECH,
                    rawSpeech,
                    normalized,
                    feedback,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.REPEAT_SPEECH);
            return result;
        }

        // 3. CANCEL control: cancel pending confirmations, selections, or ongoing operations
        if (isCancellation(normalized)) {
            boolean hadPending = conversationContext.hasPendingMultiNumbers()
                    || conversationContext.hasPendingCandidates()
                    || conversationContext.isAwaitingConfirmation();
            conversationContext.clear();
            String msg = hadPending
                    ? "Selection cancelled. How else can I help? (انتخاب منسوخ کر دیا گیا)"
                    : "Cancelled. How else can I help? (منسوخ کر دیا گیا، فرمائیے؟)";
            CommandResult result = new CommandResult(
                    CommandAction.CANCEL_ACTION,
                    rawSpeech,
                    normalized,
                    msg,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.CANCEL_ACTION);
            return result;
        }

        // 3B. Current State Query: "Main kahan hoon?", "Where am I?", "Status kya hai"
        if (isCurrentStateQuery(normalized)) {
            String desc = conversationContext.getCurrentForegroundScreen();
            if (desc == null || desc.isEmpty()) {
                desc = "Aap phone ki home screen par hain.";
            }
            String feedback = desc + " Ab kya karna hai?";
            CommandResult result = new CommandResult(
                    CommandAction.GET_CURRENT_STATE,
                    rawSpeech,
                    normalized,
                    feedback,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.setWaitingForNextCommand(true);
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.GET_CURRENT_STATE);
            return result;
        }

        // 3C. WhatsApp End Call Control: "Call end karo", "Call kato", "Call band karo"
        if (isCallEndCommand(normalized)) {
            com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService a11ySvc = com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService.getInstance();
            if (a11ySvc != null) {
                a11ySvc.endWhatsAppCall();
            }
            String feedback = "WhatsApp call khatam kar di gayi hai. Ab kya karna hai?";
            CommandResult result = new CommandResult(
                    CommandAction.WHATSAPP_END_CALL,
                    rawSpeech,
                    normalized,
                    feedback,
                    null,
                    false,
                    true,
                    false
            );
            result.setExternalAction(true);
            conversationContext.setNavigationState(NavigationState.WHATSAPP_CONVERSATION);
            conversationContext.setWaitingForNextCommand(true);
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_END_CALL);
            return result;
        }

        // 3D. Go Home Control: "Home par jao", "Home screen par jao", "Home jao"
        if (isGoHomeCommand(normalized)) {
            com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService a11ySvc = com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService.getInstance();
            if (a11ySvc != null) {
                a11ySvc.performGlobalHome();
            }
            String feedback = "Home screen par aa gaye hain. Ab kya karna hai?";
            CommandResult result = new CommandResult(
                    CommandAction.GO_HOME,
                    rawSpeech,
                    normalized,
                    feedback,
                    MainActivity.class,
                    true,
                    true,
                    false
            );
            result.setExternalAction(true);
            conversationContext.setNavigationState(NavigationState.APP_HOME);
            conversationContext.setCurrentForegroundApp("Home Screen");
            conversationContext.setCurrentForegroundScreen("Aap phone ki home screen par hain.");
            conversationContext.setCurrentWhatsAppContact(null);
            conversationContext.setWaitingForNextCommand(true);
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.GO_HOME);
            return result;
        }

        // 4. Natural Conversational Greetings
        if (isGreeting(normalized)) {
            String greetingFeedback = "Assalam-o-Alaikum! Main Nura voice assistant hoon. Aap mujhse kisi bhi contact ko call karne, apps kholne, ya kisi screen par jane ka keh sakte hain. (Hello! I am here to help. How can I assist you?)";
            CommandResult result = new CommandResult(
                    CommandAction.GREETING,
                    rawSpeech,
                    normalized,
                    greetingFeedback,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, greetingFeedback, CommandAction.GREETING);
            return result;
        }

        // 4B. Visual Scene Understanding Queries (Phase 2.6)
        com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType visualQuery =
                com.bemyeyes.app.detection.SceneUnderstandingEngine.parseQueryType(normalized);

        if (visualQuery != com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.UNKNOWN
                && visualQuery != com.bemyeyes.app.detection.SceneUnderstandingEngine.VisualQueryType.STOP) {
            com.bemyeyes.app.detection.SceneUnderstandingEngine engine =
                    com.bemyeyes.app.detection.SceneUnderstandingEngine.getActiveInstance();

            CommandAction action;
            switch (visualQuery) {
                case FRONT: action = CommandAction.SCENE_QUERY_FRONT; break;
                case RIGHT: action = CommandAction.SCENE_QUERY_RIGHT; break;
                case LEFT: action = CommandAction.SCENE_QUERY_LEFT; break;
                case WHAT_IS_THIS: action = CommandAction.SCENE_QUERY_WHAT_IS_THIS; break;
                case COLOR: action = CommandAction.SCENE_QUERY_COLOR; break;
                case SURROUNDINGS:
                case DESCRIBE_ROOM: action = CommandAction.SCENE_QUERY_SURROUNDINGS; break;
                case NEAR_ME: action = CommandAction.SCENE_QUERY_NEAR_ME; break;
                case SCAN_AND_TELL: action = CommandAction.SCENE_SCAN_AND_TELL; break;
                default: action = CommandAction.UNKNOWN; break;
            }

            String feedback;
            Class<?> targetActivity = null;
            boolean launchActivity = false;

            if (engine != null) {
                com.bemyeyes.app.detection.SceneUnderstandingEngine.SceneAnswer answer = engine.answerQuery(visualQuery);
                feedback = answer.getUrduResponse();
            } else {
                targetActivity = ObjectDetectionActivity.class;
                launchActivity = true;
                feedback = "Object Detection kholi ja rahi hai taakay aapke manzar ko dekha ja sakay. (Opening Object Detection)";
            }

            CommandResult result = new CommandResult(
                    action,
                    rawSpeech,
                    normalized,
                    feedback,
                    targetActivity,
                    launchActivity,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, feedback, action);
            return result;
        }

        // 4C. Smart Reader Voice Commands (Phase 3)
        CommandAction readerAction = parseReaderVoiceCommand(normalized);
        if (readerAction != null) {
            com.bemyeyes.app.ocr.SmartReaderManager readerManager =
                    com.bemyeyes.app.ocr.SmartReaderManager.getActiveInstance();
            String feedback = "";
            Class<?> targetActivity = null;
            boolean launchActivity = false;

            if (readerManager != null) {
                switch (readerAction) {
                    case READER_SCAN_PAGE:
                        readerManager.triggerScan();
                        feedback = "Scanning page...";
                        break;
                    case READER_READ_MAIN:
                        readerManager.startReadingMain();
                        feedback = "Reading main content.";
                        break;
                    case READER_READ_FULL:
                        readerManager.startReadingFullPage();
                        feedback = "Reading full page.";
                        break;
                    case READER_PAUSE:
                        readerManager.pauseReading();
                        feedback = "Reading paused.";
                        break;
                    case READER_RESUME:
                        readerManager.resumeReading();
                        feedback = "Resuming reading.";
                        break;
                    case READER_STOP:
                        readerManager.stopReading();
                        feedback = "Reading stopped.";
                        break;
                    case READER_REPEAT:
                        readerManager.repeatCurrentChunk();
                        feedback = "Repeating paragraph.";
                        break;
                    case READER_NEXT_PARAGRAPH:
                        readerManager.nextParagraph();
                        feedback = "Next paragraph.";
                        break;
                    case READER_PREVIOUS_PARAGRAPH:
                        readerManager.previousParagraph();
                        feedback = "Previous paragraph.";
                        break;
                    default:
                        break;
                }
            } else {
                targetActivity = com.bemyeyes.app.activities.ReaderActivity.class;
                launchActivity = true;
                feedback = "Opening Smart Reader. (اسمارٹ ریڈر کھول رہے ہیں)";
            }

            CommandResult result = new CommandResult(
                    readerAction,
                    rawSpeech,
                    normalized,
                    feedback,
                    targetActivity,
                    launchActivity,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, feedback, readerAction);
            return result;
        }

        // 5. Active Pending Context Resolution (if context window has not expired)
        if (!conversationContext.isExpired()) {

            // A0. Pending WhatsApp Message Dictation
            if (conversationContext.isWaitingForDictation()) {
                if (isCancellation(normalized) || isRejection(normalized)) {
                    conversationContext.clear();
                    String msg = "Message drafting cancelled. (میسج منسوخ کر دیا گیا)";
                    CommandResult result = new CommandResult(CommandAction.CANCEL_ACTION, rawSpeech, normalized, msg, null, false, true, false);
                    conversationContext.recordTurn(rawSpeech, msg, CommandAction.CANCEL_ACTION);
                    return result;
                }

                String contact = conversationContext.getLastContact();
                String targetPhone = conversationContext.getPendingTargetPhone();
                conversationContext.setWaitingForDictation(false);
                conversationContext.setPendingDraftMessage(rawSpeech);
                conversationContext.setAwaitingConfirmation(() -> {});

                String displayName = (contact != null && !contact.isEmpty()) ? contact : "Contact";
                String feedback = displayName + " ke liye message draft hai: '" + rawSpeech + "'. Kya main yeh message send kar doon? Say 'haan' to send, 'nahi' to cancel, ya 'message change karo' to change. (" + displayName + " کے لیے میسج: '" + rawSpeech + "'. کیا میں بھیج دوں؟)";

                CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, true);
                result.setEntityName(displayName);
                result.setTargetPackage(targetPhone);
                result.setEntityType("message_drafted");
                result.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                return result;
            }

            // A0a. Pending Confirmation of Spelled Name
            if (conversationContext.isAwaitingSpellingConfirmation()) {
                if (isCancellation(normalized)) {
                    conversationContext.clearPendingSelections();
                    conversationContext.setAwaitingSpellingConfirmation(false);
                    String msg = "Spelling search mansookh kar di gayi. (Spelling search cancelled)";
                    CommandResult result = new CommandResult(CommandAction.CANCEL_ACTION, rawSpeech, normalized, msg, null, false, true, false);
                    conversationContext.recordTurn(rawSpeech, msg, CommandAction.CANCEL_ACTION);
                    return result;
                }

                if (isRejection(normalized)) {
                    conversationContext.setAwaitingSpellingConfirmation(false);
                    conversationContext.setPendingSpelledLetters(null);
                    conversationContext.setWaitingForSpelling(true);
                    String prompt = "Theek hai, naam dobara spell karein, ek ek letter bol kar. (Please spell the name again, letter by letter)";
                    CommandResult res = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, true, true);
                    res.setEntityType("spelling_prompt");
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return res;
                }

                if (normalized.contains("correct") || normalized.contains("change") || normalized.contains("badlo") || normalized.contains("sahi") || normalized.contains("ghalat") || normalized.contains("edit")) {
                    conversationContext.setAwaitingSpellingConfirmation(false);
                    conversationContext.setPendingSpelledLetters(null);
                    conversationContext.setWaitingForSpelling(true);
                    String prompt = "Theek hai, sahi spelling bolein, ek ek letter bol kar. (Please spell the corrected name)";
                    CommandResult res = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, true, true);
                    res.setEntityType("spelling_prompt");
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return res;
                }

                if (isConfirmation(normalized)) {
                    conversationContext.setAwaitingSpellingConfirmation(false);
                    String exactSpelling = conversationContext.getPendingSpelledLetters();
                    conversationContext.setPendingSpelledLetters(null);

                    ContactResolver.ContactResolution sRes = contactResolver.resolveExactOnly(exactSpelling);
                    if (sRes.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                        ContactResolver.ContactRecord matched = sRes.getMatchedContact();
                        conversationContext.setSelectedContact(matched);
                        conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                        String phone = (matched.getPrimaryNumber() != null) ? matched.getPrimaryNumber().getNumber() : "";
                        conversationContext.setSelectedContactPhone(phone);
                        conversationContext.setAwaitingConfirmation(() -> {});

                        String feedback = "Aap " + matched.getDisplayName() + " ki WhatsApp chat kholna chahte hain?";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, feedback, null, false, true, true);
                        result.setEntityName(matched.getDisplayName());
                        result.setTargetPackage(phone);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                        return result;
                    } else if (sRes.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
                        conversationContext.setPendingCandidates(sRes.getCandidates());
                        conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, sRes.getSpokenFeedback(), null, false, true, true);
                        result.setEntityType("ambiguous_contacts");
                        return result;
                    } else if (sRes.getStatus() == ContactResolver.ResolutionStatus.MULTIPLE_NUMBERS) {
                        conversationContext.setPendingMultiNumberContact(sRes.getMatchedContact());
                        conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, buildMultiNumberFeedback(sRes.getMatchedContact()), null, false, true, true);
                        result.setEntityName(sRes.getMatchedContact().getDisplayName());
                        result.setEntityType("multiple_numbers");
                        return result;
                    } else {
                        // Strict exact: zero fuzzy!
                        conversationContext.clearPendingSelections();
                        String feedback = "Is exact spelling se koi contact nahi mila. (No contact found with this exact spelling.)";
                        CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, feedback, null, false, false, false);
                        result.setEntityType("spelling_no_match");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CLARIFY_FOLLOWUP);
                        return result;
                    }
                }
            }

            // A0b. Pending Contact Spelling Input
            if (conversationContext.isWaitingForSpelling() && !conversationContext.hasPendingCandidates()) {
                if (isCancellation(normalized) || isRejection(normalized)) {
                    conversationContext.clearPendingSelections();
                    conversationContext.setWaitingForSpelling(false);
                    String msg = "Spelling search mansookh kar di gayi. (Spelling search cancelled)";
                    CommandResult result = new CommandResult(CommandAction.CANCEL_ACTION, rawSpeech, normalized, msg, null, false, true, false);
                    conversationContext.recordTurn(rawSpeech, msg, CommandAction.CANCEL_ACTION);
                    return result;
                }

                if (normalized.equals("clear") || normalized.equals("restart") || normalized.equals("dobara") || normalized.equals("phir se")) {
                    conversationContext.setPendingSpelledLetters(null);
                    String prompt = "Theek hai, naam dobara spell karein, ek ek letter bol kar. (Please spell the name again, letter by letter)";
                    CommandResult res = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, true, true);
                    res.setEntityType("spelling_prompt");
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return res;
                }

                if (isRepeatCommand(normalized)) {
                    String lastSpelling = conversationContext.getLastReconstructedSpelling();
                    String prompt = (lastSpelling != null)
                            ? "Aakhri spelling thi: " + contactResolver.formatSpellingReadBack(lastSpelling) + ". Kya main isi exact spelling ko search karoon?"
                            : "Naam spell karein, ek ek letter bol kar. (Please spell the name, one letter at a time)";
                    CommandResult res = new CommandResult(CommandAction.REPEAT_SPEECH, rawSpeech, normalized, prompt, null, false, true, true);
                    return res;
                }

                if (conversationContext.getPendingAction() == CommandAction.PHONE_CALL) {
                    return handleSpellingResolution(rawSpeech, normalized);
                }

                String letters = contactResolver.normalizeSpellingInput(rawSpeech);
                if (letters == null || letters.isEmpty()) {
                    letters = contactResolver.normalizeContactName(rawSpeech);
                }

                if (letters != null && !letters.isEmpty()) {
                    conversationContext.appendSpelledLetters(letters);
                    String accumulated = conversationContext.getPendingSpelledLetters();
                    conversationContext.setLastReconstructedSpelling(accumulated);
                    conversationContext.setWaitingForSpelling(false);
                    conversationContext.setAwaitingSpellingConfirmation(true);

                    String readBack = contactResolver.formatSpellingReadBack(accumulated);
                    String prompt = "Aap ne " + readBack + " spell kiya hai. Kya main isi exact spelling ko search karoon?";
                    CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, true, true);
                    result.setEntityType("spelling_confirm_prompt");
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                } else {
                    String prompt = "Naam ke hifz samajh nahi aaye. Meharbani karke ek ek letter bol kar spell karein. (Could not recognize spelling. Please spell letter by letter.)";
                    CommandResult res = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, false, true);
                    res.setEntityType("spelling_retry");
                    return res;
                }
            }

            // A. Pending Confirmation (e.g. for WhatsApp or dangerous action)
            if (conversationContext.isAwaitingConfirmation()) {
                // Check if user requested to change the drafted message
                if (normalized.contains("change") || normalized.contains("badlo") || normalized.contains("tabdeel") || normalized.contains("dobara likho")) {
                    conversationContext.setWaitingForDictation(true);
                    conversationContext.setPendingDraftMessage(null);
                    String prompt = "Theek hai, naya message dictate karein. (ٹھیک ہے، نیا میسج بولیں)";
                    CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, true, false);
                    result.setEntityType("dictate_new");
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                }

                if (isConfirmation(normalized)) {
                    CommandAction pAction = conversationContext.getPendingAction();
                    ContactResolver.ContactRecord contact = conversationContext.getSelectedContact();
                    String name = (contact != null) ? contact.getDisplayName() : "Contact";
                    if (name.equals("Contact")) {
                        if (conversationContext.getCurrentWhatsAppContact() != null) {
                            name = conversationContext.getCurrentWhatsAppContact();
                        } else if (conversationContext.getLastContact() != null) {
                            name = conversationContext.getLastContact();
                        }
                    }
                    String phone = conversationContext.getSelectedContactPhone();
                    if (phone == null || phone.isEmpty()) {
                        phone = AppLauncherManager.PKG_WHATSAPP;
                    }
                    Runnable action = conversationContext.consumeConfirmationAction();

                    if (pAction == CommandAction.WHATSAPP_OPEN_CHAT) {
                        conversationContext.setNavigationState(NavigationState.WHATSAPP_CONVERSATION);
                        conversationContext.setCurrentForegroundApp("WhatsApp");
                        conversationContext.setCurrentWhatsAppContact(name);
                        String feedback = name + " ki WhatsApp chat khul gayi hai.";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(name);
                        result.setTargetPackage(phone);
                        result.setExternalAction(true);
                        logDiagnostic(conversationContext.getCurrentForegroundApp(),
                                (conversationContext.getNavigationState() != null ? conversationContext.getNavigationState().name() : "WHATSAPP_CONVERSATION"),
                                conversationContext.getCurrentWhatsAppContact(),
                                name, "CONFIRM_ACTION -> WHATSAPP_OPEN_CHAT", false,
                                "User confirmed WhatsApp chat open for " + name,
                                "WHATSAPP_OPEN_CHAT", "Chat opened");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                        return result;
                    } else if (pAction == CommandAction.WHATSAPP_CALL) {
                        String feedback = name + " ko WhatsApp voice call mila di hai.";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(name);
                        if (phone == null || phone.isEmpty() || AppLauncherManager.PKG_WHATSAPP.equals(phone)) {
                            if (conversationContext.getSelectedContact() != null && conversationContext.getSelectedContact().getPrimaryNumber() != null) {
                                phone = conversationContext.getSelectedContact().getPrimaryNumber().getNumber();
                            } else {
                                phone = AppLauncherManager.PKG_WHATSAPP;
                            }
                        }
                        result.setTargetPackage(phone);
                        result.setEntityType("voice");
                        result.setExternalAction(true);
                        logDiagnostic(conversationContext.getCurrentForegroundApp(),
                                (conversationContext.getNavigationState() != null ? conversationContext.getNavigationState().name() : "WHATSAPP_CONVERSATION"),
                                conversationContext.getCurrentWhatsAppContact(),
                                name, "CONFIRM_ACTION -> WHATSAPP_CALL", false,
                                "User confirmed WhatsApp voice call for " + name,
                                "WHATSAPP_CALL", "Call initiated");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                        return result;
                    } else if (pAction == CommandAction.WHATSAPP_MESSAGE) {
                        String draft = conversationContext.getPendingDraftMessage();
                        String feedback = name + " ko message bhej diya gaya hai: '" + (draft != null ? draft : "") + "'.";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(name);
                        result.setTargetPackage(phone);
                        result.setEntityType("message_sent");
                        result.setExternalAction(true);
                        conversationContext.setPendingDraftMessage(null);
                        logDiagnostic(conversationContext.getCurrentForegroundApp(),
                                (conversationContext.getNavigationState() != null ? conversationContext.getNavigationState().name() : "WHATSAPP_CONVERSATION"),
                                conversationContext.getCurrentWhatsAppContact(),
                                name, "CONFIRM_ACTION -> WHATSAPP_MESSAGE", false,
                                "User confirmed WhatsApp message send for " + name,
                                "WHATSAPP_MESSAGE", "Message sent");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                        return result;
                    }

                    CommandResult result = new CommandResult(
                            CommandAction.CONFIRM_ACTION,
                            rawSpeech,
                            normalized,
                            "Confirmed. Proceeding now. (تصدیق ہو گئی، عمل کیا جا رہا ہے)",
                            null,
                            false,
                            true,
                            false
                    );
                    result.setDirectAction(action);
                    logDiagnostic(conversationContext.getCurrentForegroundApp(),
                            (conversationContext.getNavigationState() != null ? conversationContext.getNavigationState().name() : "UNKNOWN"),
                            conversationContext.getCurrentWhatsAppContact(),
                            name, "CONFIRM_ACTION", false,
                            "User confirmed pending action",
                            "CONFIRM_ACTION", "Proceeding");
                    conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.CONFIRM_ACTION);
                    return result;
                } else if (isRejection(normalized)) {
                    CommandAction pAction = conversationContext.getPendingAction();
                    String lastContact = conversationContext.getLastContact();
                    conversationContext.clear();
                    CommandResult result = new CommandResult(
                            CommandAction.CANCEL_ACTION,
                            rawSpeech,
                            normalized,
                            "Action cancelled. How else can I help? (عمل منسوخ کر دیا گیا)",
                            null,
                            false,
                            true,
                            false
                    );
                    logDiagnostic(conversationContext.getCurrentForegroundApp(),
                            (conversationContext.getNavigationState() != null ? conversationContext.getNavigationState().name() : "UNKNOWN"),
                            null, lastContact, "CANCEL_ACTION", false,
                            "User rejected confirmation for " + pAction,
                            "CANCEL_ACTION", "Cancelled; no call placed");
                    conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.CANCEL_ACTION);
                    return result;
                } else if (!isKnownCommandPrefix(normalized)) {
                    // Ask clarification question instead of guessing
                    String prompt = "Please say 'yes' to confirm or 'no' to cancel. (براہ کرم تصدیق کے لیے ہاں یا منسوخ کے لیے نا کہیں)";
                    CommandResult result = new CommandResult(
                            CommandAction.CLARIFY_FOLLOWUP,
                            rawSpeech,
                            normalized,
                            prompt,
                            null,
                            false,
                            true,
                            false
                    );
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                } else {
                    conversationContext.clear();
                }
            }

            // B. Pending Multiple Phone Numbers Choice (e.g., user asked for Sarah Ahmad who has Mobile + Work)
            if (conversationContext.hasPendingMultiNumbers()) {
                ContactResolver.ContactRecord contact = conversationContext.getPendingMultiNumberContact();
                ContactResolver.PhoneNumberEntry chosen = resolvePhoneNumberChoice(normalized, contact);
                if (chosen != null) {
                    CommandAction pAction = conversationContext.getPendingAction();
                    conversationContext.clearPendingSelections();

                    if (pAction == CommandAction.WHATSAPP_OPEN_CHAT) {
                        String feedback = "Selected " + contact.getDisplayName() + " (" + chosen.getTypeLabel() + "). Opening WhatsApp chat. (" + contact.getDisplayName() + " کی چیٹ کھولی جا رہی ہے)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(contact.getDisplayName());
                        result.setTargetPackage(chosen.getNumber());
                        result.setExternalAction(true);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                        return result;
                    } else if (pAction == CommandAction.WHATSAPP_MESSAGE) {
                        String feedback = "Selected " + contact.getDisplayName() + " (" + chosen.getTypeLabel() + "). " + contact.getDisplayName() + " ko kya message bhejna hai? Dictate karein. (" + contact.getDisplayName() + " کو کیا میسج بھیجنا چاہتے ہیں؟)";
                        conversationContext.setWaitingForDictation(true);
                        conversationContext.setPendingTargetPhone(chosen.getNumber());
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", contact.getDisplayName(), null);
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(contact.getDisplayName());
                        result.setTargetPackage(chosen.getNumber());
                        result.setEntityType("dictate_prompt");
                        result.setExternalAction(true);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                        return result;
                    } else {
                        String feedback = "Selected " + contact.getDisplayName() + " (" + chosen.getTypeLabel() + ": " + chosen.getNumber() + "). " + contact.getDisplayName() + " (" + chosen.getTypeLabel() + ") ko call karna hai? Kya main call karoon? (Confirm call to " + contact.getDisplayName() + "? Stage 2 validation: No call placed)";
                        CommandResult result = new CommandResult(
                                CommandAction.PHONE_CALL,
                                rawSpeech,
                                normalized,
                                feedback,
                                null,
                                false,
                                true,
                                true
                        );
                        result.setEntityName(contact.getDisplayName());
                        result.setTargetPackage(chosen.getNumber());
                        result.setEntityType("number_selected");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.PHONE_CALL);
                        return result;
                    }
                } else if (isRejection(normalized)) {
                    conversationContext.clearPendingSelections();
                    CommandResult result = new CommandResult(
                            CommandAction.CANCEL_ACTION,
                            rawSpeech,
                            normalized,
                            "Selection cancelled. (انتخاب منسوخ کر دیا گیا)",
                            null,
                            false,
                            true,
                            false
                    );
                    conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.CANCEL_ACTION);
                    return result;
                } else if (contactResolver.tryCollapseSpelling(rawSpeech) != null) {
                    conversationContext.clearPendingSelections();
                    conversationContext.setWaitingForSpelling(true);
                    return handleSpellingResolution(rawSpeech, normalized);
                } else if (!isKnownCommandPrefix(normalized)) {
                    // Ask clarification question instead of guessing or abandoning
                    String prompt = "Please specify 'mobile', 'work', 'first one', 'second one', or 'cancel'. (براہ کرم موبائل یا ورک منتخب کریں یا منسوخ کہیں)";
                    CommandResult result = new CommandResult(
                            CommandAction.CLARIFY_FOLLOWUP,
                            rawSpeech,
                            normalized,
                            prompt,
                            null,
                            false,
                            true,
                            false
                    );
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                } else {
                    conversationContext.clearPendingSelections();
                }
            }

            // C. Pending Ambiguous Contacts Choice (e.g., 2 contacts named "Ali Khan")
            if (conversationContext.hasPendingCandidates()) {
                List<ContactResolver.ContactRecord> candidates = conversationContext.getPendingCandidates();
                ContactResolver.ContactRecord chosen = resolveCandidateChoice(rawSpeech, normalized, candidates);
                if (chosen != null) {
                    CommandAction pAction = conversationContext.getPendingAction();
                    conversationContext.clearPendingSelections();

                    if (chosen.hasMultipleNumbers()) {
                        conversationContext.setPendingMultiNumberContact(chosen);
                        conversationContext.setPendingAction(pAction);
                        String feedback = buildMultiNumberFeedback(chosen);
                        CommandAction resAction = (pAction != null) ? pAction : CommandAction.PHONE_CALL;
                        CommandResult result = new CommandResult(
                                resAction,
                                rawSpeech,
                                normalized,
                                feedback,
                                null,
                                false,
                                true,
                                true
                        );
                        result.setEntityName(chosen.getDisplayName());
                        result.setEntityType("multiple_numbers");
                        conversationContext.recordTurn(rawSpeech, feedback, resAction);
                        return result;
                    }

                    String phone = (chosen.getPrimaryNumber() != null) ? chosen.getPrimaryNumber().getNumber() : "";

                    if (pAction == CommandAction.WHATSAPP_OPEN_CHAT) {
                        String feedback = "Selected " + chosen.getDisplayName() + ". Opening WhatsApp chat. (" + chosen.getDisplayName() + " کی واٹس ایپ چیٹ کھولی جا رہی ہے)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(chosen.getDisplayName());
                        result.setTargetPackage(phone);
                        result.setExternalAction(true);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_OPEN_CHAT, "whatsapp", chosen.getDisplayName(), null);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                        return result;
                    } else if (pAction == CommandAction.WHATSAPP_MESSAGE) {
                        if (conversationContext.getPendingDraftMessage() != null) {
                            String draft = conversationContext.getPendingDraftMessage();
                            String feedback = chosen.getDisplayName() + " ke liye message draft hai: '" + draft + "'. Kya main yeh message send kar doon? Say 'haan' to send ya 'nahi' to cancel. (" + chosen.getDisplayName() + " کے لیے میسج: '" + draft + "'. کیا میں بھیج دوں؟)";
                            conversationContext.setPendingTargetPhone(phone);
                            conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", chosen.getDisplayName(), null);
                            CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, true);
                            result.setEntityName(chosen.getDisplayName());
                            result.setTargetPackage(phone);
                            result.setEntityType("message_drafted");
                            result.setExternalAction(true);
                            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                            return result;
                        } else {
                            String feedback = "Selected " + chosen.getDisplayName() + ". " + chosen.getDisplayName() + " ko kya message bhejna hai? Dictate karein. (" + chosen.getDisplayName() + " کو کیا میسج بھیجنا چاہتے ہیں؟)";
                            conversationContext.setWaitingForDictation(true);
                            conversationContext.setPendingTargetPhone(phone);
                            conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", chosen.getDisplayName(), null);
                            CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, false);
                            result.setEntityName(chosen.getDisplayName());
                            result.setTargetPackage(phone);
                            result.setEntityType("dictate_prompt");
                            result.setExternalAction(true);
                            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                            return result;
                        }
                    } else if (pAction == CommandAction.WHATSAPP_CALL) {
                        boolean isVideo = "video".equals(conversationContext.getLastQuery());
                        String callType = isVideo ? "video call" : "voice call";
                        String feedback = "Selected " + chosen.getDisplayName() + ". " + chosen.getDisplayName() + " ko WhatsApp " + callType + " karni hai? Kya main call shuru karoon? (Confirm WhatsApp " + callType + " to " + chosen.getDisplayName() + "?)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, normalized, feedback, null, false, true, true);
                        result.setEntityName(chosen.getDisplayName());
                        result.setTargetPackage(phone);
                        result.setEntityType(isVideo ? "video" : "voice");
                        result.setExternalAction(true);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", chosen.getDisplayName(), isVideo ? "video" : "voice");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                        return result;
                    } else if (pAction == CommandAction.WHATSAPP_VOICE_NOTE) {
                        String feedback = "Selected " + chosen.getDisplayName() + ". Opening WhatsApp chat for voice note. (" + chosen.getDisplayName() + " کی چیٹ میں وائس نوٹ کھول رہے ہیں)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_VOICE_NOTE, rawSpeech, normalized, feedback, null, false, true, false);
                        result.setEntityName(chosen.getDisplayName());
                        result.setTargetPackage(phone);
                        result.setExternalAction(true);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_VOICE_NOTE, "whatsapp", chosen.getDisplayName(), null);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_VOICE_NOTE);
                        return result;
                    } else {
                        String feedback = "Selected " + chosen.getDisplayName() + " at " + phone + ". " + chosen.getDisplayName() + " ko call karna hai? Kya main call karoon? (Confirm call to " + chosen.getDisplayName() + "? Stage 2 validation: No call placed)";
                        CommandResult result = new CommandResult(
                                CommandAction.PHONE_CALL,
                                rawSpeech,
                                normalized,
                                feedback,
                                null,
                                false,
                                true,
                                true
                        );
                        result.setEntityName(chosen.getDisplayName());
                        result.setTargetPackage(phone);
                        result.setEntityType("contact_selected");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.PHONE_CALL);
                        return result;
                    }
                } else if (isRejection(normalized)) {
                    conversationContext.clearPendingSelections();
                    CommandResult result = new CommandResult(
                            CommandAction.CANCEL_ACTION,
                            rawSpeech,
                            normalized,
                            "Selection cancelled. (انتخاب منسوخ کر دیا گیا)",
                            null,
                            false,
                            true,
                            false
                    );
                    conversationContext.recordTurn(rawSpeech, result.getFeedbackMessage(), CommandAction.CANCEL_ACTION);
                    return result;
                } else if (contactResolver.tryCollapseSpelling(rawSpeech) != null) {
                    conversationContext.clearPendingSelections();
                    conversationContext.setWaitingForSpelling(true);
                    return handleSpellingResolution(rawSpeech, normalized);
                } else if (!isKnownCommandPrefix(normalized)) {
                    // Ask clarification question instead of guessing
                    String prompt = "Please say 'first one', 'second one', spell the name, or say 'cancel'. (براہ کرم پہلا یا دوسرا منتخب کریں یا منسوخ کہیں)";
                    CommandResult result = new CommandResult(
                            CommandAction.CLARIFY_FOLLOWUP,
                            rawSpeech,
                            normalized,
                            prompt,
                            null,
                            false,
                            true,
                            false
                    );
                    conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                } else {
                    conversationContext.clearPendingSelections();
                }
            }
        }

        // 6. Safe handling of standalone Yes/No when no confirmation or selection is pending
        // Strict safety rule: Never treat an unrelated "yes" as permission for an action
        if (isConfirmation(normalized)) {
            String feedback = "Ji, farmayein, main kya karoon? (Yes, how can I help you?)";
            CommandResult result = new CommandResult(
                    CommandAction.CONFIRM_ACTION,
                    rawSpeech,
                    normalized,
                    feedback,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CONFIRM_ACTION);
            return result;
        }

        if (isRejection(normalized)) {
            String feedback = "Theek hai, koi baat nahi. (Alright, no problem.)";
            CommandResult result = new CommandResult(
                    CommandAction.CANCEL_ACTION,
                    rawSpeech,
                    normalized,
                    feedback,
                    null,
                    false,
                    true,
                    false
            );
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CANCEL_ACTION);
            return result;
        }

        // 7. Direct phone number check across entire utterance (e.g. "Call 0300 1234567")
        String directDigits = contactResolver.extractDirectPhoneNumber(rawSpeech);
        if (directDigits != null && (normalized.contains("call") || normalized.contains("phone") || normalized.contains("dial") || normalized.contains("number") || normalized.length() < 20)) {
            String feedback = "Recognized direct phone number: " + directDigits + ". (Stage 1 validation: No call placed)";
            CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, feedback, null, false, true, true);
            result.setEntityName(directDigits);
            result.setEntityType("direct_number");
            result.setTargetPackage(directDigits);
            result.setExternalAction(true);
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.PHONE_CALL);
            return result;
        }

        // 7B. Active Foreground Screen Actions (Priority 4)
        CommandResult screenActionResult = handleForegroundScreenAction(rawSpeech, normalized);
        if (screenActionResult != null) {
            return screenActionResult;
        }

        // 8. Search exact match in CustomTrie
        CustomTrie.MatchResult match = commandTrie.search(normalized);

        // 9. Longest prefix match in CustomTrie
        if (!match.isMatched()) {
            match = commandTrie.findLongestPrefixMatch(normalized);
        }

        if (match.isMatched()) {
            CommandAction action = CommandAction.valueOf(match.getCommandKey());
            Class<?> targetActivity = resolveTargetActivity(action);
            conversationContext.recordInteraction(action, null, null, null);
            CommandResult result = new CommandResult(
                    action,
                    rawSpeech,
                    normalized,
                    match.getFeedbackMessage(),
                    targetActivity,
                    (targetActivity != null),
                    true,
                    (action == CommandAction.EMERGENCY_HELP)
            );
            conversationContext.recordTurn(rawSpeech, match.getFeedbackMessage(), action);
            return result;
        }

        // 10. Intelligent Entity & Intent Extraction (Advanced NLU Pipeline)
        CommandResult advancedResult = extractAdvancedIntent(rawSpeech, normalized);
        if (advancedResult != null) {
            conversationContext.recordTurn(rawSpeech, advancedResult.getFeedbackMessage(), advancedResult.getAction());
            return advancedResult;
        }

        // 11. Check if input is a spelled-out name (e.g. "F I Z Z A" or "A L I")
        String spelledName = contactResolver.tryCollapseSpelling(rawSpeech);
        if (spelledName != null) {
            ContactResolver.ContactResolution resolution = contactResolver.resolve(spelledName);
            if (resolution.getStatus() != ContactResolver.ResolutionStatus.NO_MATCH) {
                CommandResult resResult = buildContactResolutionResult(rawSpeech, normalized, resolution);
                conversationContext.recordTurn(rawSpeech, resResult.getFeedbackMessage(), resResult.getAction());
                return resResult;
            }
        }

        // 12. Unknown fallback with clarification
        CommandResult unknownResult = CommandResult.unknown(rawSpeech, normalized);
        return unknownResult;
    }

    private CommandResult extractAdvancedIntent(String rawSpeech, String text) {
        // --- 0A. Main Menu & Assistant Prompts ---
        if (text.equals("main menu") || text.equals("menu") || text.equals("voice menu") || text.equals("menu kholo")) {
            String feedback = "Ji, main sun raha hoon. Aap kya karna chahte hain? Main menu mein Voice Assistant, Book Reading, Object Detection, Reminders, aur Emergency SOS shamil hain.";
            return new CommandResult(CommandAction.VOICE_MENU_PROMPT, rawSpeech, text, feedback, MainActivity.class, true, true, false);
        }

        if (text.equals("voice assistant") || text.equals("assistant") || text.equals("assistant kholo")) {
            String feedback = "Voice Assistant khol diya gaya hai. Aap kya poochna chahte hain?";
            return new CommandResult(CommandAction.OPEN_VOICE_ASSISTANT, rawSpeech, text, feedback, MainActivity.class, true, true, false);
        }

        // --- 0B. Emergency SOS ---
        if (text.contains("emergency status") || text.contains("emergency contact") || text.contains("emergency number")) {
            String feedback = "Checking Emergency SOS status...";
            return new CommandResult(CommandAction.EMERGENCY_STATUS, rawSpeech, text, feedback, EmergencyActivity.class, true, true, false);
        }

        if (text.equals("emergency") || text.equals("sos") || text.contains("madad chahiye") || text.contains("bachao")
                || text.contains("emergency call") || text.contains("emergency sos") || text.contains("call emergency")) {
            String feedback = "Emergency SOS trigger kiya ja raha hai. Bounded check aur call jaari hai.";
            return new CommandResult(CommandAction.EMERGENCY_HELP, rawSpeech, text, feedback, EmergencyActivity.class, true, true, false);
        }

        // --- 0C. Reminders Module ---
        if (text.contains("delete all reminders") || text.contains("tamam reminders delete") || text.contains("sab reminders delete")) {
            return new CommandResult(CommandAction.DELETE_ALL_REMINDERS, rawSpeech, text, "Tamam reminders delete kiye ja rahe hain.", RemindersActivity.class, false, true, false);
        }

        if (text.startsWith("cancel reminder") || text.contains("reminder cancel karo")) {
            String query = text.replace("cancel reminder", "").replace("reminder cancel karo", "").trim();
            CommandResult res = new CommandResult(CommandAction.CANCEL_REMINDER, rawSpeech, text, "Reminder cancel kiya ja raha hai.", RemindersActivity.class, false, true, false);
            res.setEntityName(query);
            return res;
        }

        if (text.contains("show reminders") || text.contains("show my reminders") || text.contains("reminders dikhao")
                || text.contains("reminders sunao") || text.contains("list reminders") || text.contains("reminders batao")) {
            return new CommandResult(CommandAction.SHOW_REMINDERS, rawSpeech, text, "Reminders sunaye ja rahe hain.", RemindersActivity.class, true, true, false);
        }

        if (text.contains("remind me") || text.contains("yaad dilana") || text.contains("reminder lagao") || text.contains("reminder set karo")) {
            com.bemyeyes.app.reminders.ReminderItem parsed = com.bemyeyes.app.reminders.ReminderManager.parseReminderFromSpeech(rawSpeech);
            if (parsed != null) {
                String feedback = "Reminder note ho gaya: " + parsed.getConfirmationPrompt();
                CommandResult res = new CommandResult(CommandAction.CREATE_REMINDER, rawSpeech, text, feedback, RemindersActivity.class, true, true, false);
                res.setEntityName(parsed.getTitle());
                res.setTargetPackage(parsed.getFormattedTime());
                return res;
            } else {
                return new CommandResult(CommandAction.OPEN_REMINDERS, rawSpeech, text, "Opening Voice Reminders.", RemindersActivity.class, true, true, false);
            }
        }

        // --- 0D. Simplified App Launching (WhatsApp, YouTube) ---
        if (text.equals("open whatsapp") || text.equals("whatsapp") || text.equals("whatsapp kholo") || text.equals("launch whatsapp") || text.equals("واٹس ایپ کھولو")) {
            CommandResult res = new CommandResult(CommandAction.LAUNCH_EXTERNAL_APP, rawSpeech, text, "Opening WhatsApp.", null, false, true, false);
            res.setEntityName("whatsapp");
            res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            res.setExternalAction(true);
            conversationContext.recordInteraction(CommandAction.LAUNCH_EXTERNAL_APP, "whatsapp", null, null);
            return res;
        }

        if (text.equals("open youtube") || text.equals("youtube") || text.equals("youtube kholo") || text.equals("launch youtube") || text.equals("یوٹیوب کھولو")) {
            CommandResult res = new CommandResult(CommandAction.LAUNCH_EXTERNAL_APP, rawSpeech, text, "Opening YouTube.", null, false, true, false);
            res.setEntityName("youtube");
            res.setTargetPackage(AppLauncherManager.PKG_YOUTUBE);
            res.setExternalAction(true);
            conversationContext.recordInteraction(CommandAction.LAUNCH_EXTERNAL_APP, "youtube", null, null);
            return res;
        }

        // --- 1. Device Battery Status ---
        if (text.contains("battery") || text.contains("charge kitna") || text.contains("charging")) {
            String feedback = "Checking battery status... (بیٹری کا اسٹیٹس چیک کر رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.DEVICE_BATTERY, rawSpeech, text, feedback, null, false, true, false);
            return result;
        }

        // --- 2. Current Time & Date ---
        if (text.contains("waqt") || text.contains("time") || text.contains("tareekh") || text.contains("date")) {
            String feedback = "Checking time and date... (وقت اور تاریخ چیک کر رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.DEVICE_TIME, rawSpeech, text, feedback, null, false, true, false);
            return result;
        }

        // --- 3. Volume Control ---
        if (text.contains("volume") || text.contains("awaz") || text.contains("awaaz") || text.contains("sound") || text.contains("mute") || text.contains("silent")) {
            boolean increase = text.contains("barha") || text.contains("up") || text.contains("teez") || text.contains("ziada");
            boolean mute = text.contains("mute") || text.contains("silent") || text.contains("band");
            String feedback = mute ? "Muting media volume. (آواز بند کر دی گئی ہے)"
                    : (increase ? "Increasing volume. (آواز بڑھا دی گئی ہے)" : "Decreasing volume. (آواز کم کر دی گئی ہے)");
            CommandResult result = new CommandResult(CommandAction.DEVICE_VOLUME, rawSpeech, text, feedback, null, false, true, false);
            result.setEntityType(mute ? "mute" : (increase ? "up" : "down"));
            return result;
        }

        // --- 4. Android Settings Shortcuts ---
        if (text.contains("wifi") || text.contains("wi fi")) {
            CommandResult result = new CommandResult(CommandAction.OPEN_SETTINGS_SHORTCUT, rawSpeech, text, "Opening Wi-Fi settings. (وائی فائی سیٹنگز کھول رہے ہیں)", null, false, true, false);
            result.setEntityType("wifi");
            return result;
        }
        if (text.contains("bluetooth")) {
            CommandResult result = new CommandResult(CommandAction.OPEN_SETTINGS_SHORTCUT, rawSpeech, text, "Opening Bluetooth settings. (بلوٹوتھ سیٹنگز کھول رہے ہیں)", null, false, true, false);
            result.setEntityType("bluetooth");
            return result;
        }

        // --- 5. Device Torch / Flashlight Control ---
        if (text.contains("torch") || text.contains("flashlight") || text.contains("batti")) {
            boolean turnOn = text.contains("on") || text.contains("chala") || text.contains("jalao") || text.contains("kholo");
            String feedback = turnOn ? "Turning torch ON. (ٹارچ آن کر دی گئی ہے)" : "Turning torch OFF. (ٹارچ بند کر دی گئی ہے)";
            CommandResult result = new CommandResult(CommandAction.DEVICE_TORCH, rawSpeech, text, feedback, null, false, true, false);
            result.setEntityType(turnOn ? "on" : "off");
            return result;
        }

        // --- 5B. Message Reading Navigation Controls ---
        if (text.equals("dobara sunao") || text.equals("repeat") || text.equals("phir se sunao") || text.equals("repeat message")) {
            CommandResult res = new CommandResult(CommandAction.WHATSAPP_READ_MESSAGES, rawSpeech, text, "Message dobara sunaya ja raha hai.", null, false, true, false);
            res.setEntityType("repeat_message");
            res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            res.setExternalAction(true);
            return res;
        }

        if (text.equals("agla") || text.equals("agla message") || text.equals("next") || text.equals("next message")) {
            CommandResult res = new CommandResult(CommandAction.WHATSAPP_READ_MESSAGES, rawSpeech, text, "Agla message parha ja raha hai.", null, false, true, false);
            res.setEntityType("next_message");
            res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            res.setExternalAction(true);
            return res;
        }

        if (text.equals("pichla") || text.equals("pichla message") || text.equals("previous") || text.equals("previous message") || text.equals("pehle wala")) {
            CommandResult res = new CommandResult(CommandAction.WHATSAPP_READ_MESSAGES, rawSpeech, text, "Pichla message parha ja raha hai.", null, false, true, false);
            res.setEntityType("previous_message");
            res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            res.setExternalAction(true);
            return res;
        }

        if (text.equals("bas") || text.equals("ruko") || text.equals("stop") || text.equals("stop reading")) {
            CommandResult res = new CommandResult(CommandAction.WHATSAPP_READ_MESSAGES, rawSpeech, text, "Message reading rokh di gayi hai.", null, false, true, false);
            res.setEntityType("stop_reading");
            res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            res.setExternalAction(true);
            return res;
        }

        // --- 5C. Direct Spelled Letters While Idle ---
        String idleSpelling = contactResolver.tryCollapseSpelling(rawSpeech);
        if (idleSpelling != null && idleSpelling.length() >= 2) {
            conversationContext.setPendingSpelledLetters(idleSpelling);
            conversationContext.setLastReconstructedSpelling(idleSpelling);
            conversationContext.setWaitingForSpelling(false);
            conversationContext.setAwaitingSpellingConfirmation(true);
            String readBack = contactResolver.formatSpellingReadBack(idleSpelling);
            String prompt = "Aap ne " + readBack + " spell kiya hai. Kya main isi exact spelling ko search karoon?";
            CommandResult res = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, text, prompt, null, false, true, true);
            res.setEntityType("spelling_confirm_prompt");
            conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
            return res;
        }

        // --- 6. WhatsApp Open Chat ---
        if (text.contains("chat") && (text.contains("kholo") || text.contains("open") || text.contains("dekho") || text.contains("start"))) {
            String contact = extractContact(text);
            if (contact != null && !contact.isEmpty()) {
                ContactResolver.ContactResolution res = contactResolver.resolve(contact);
                if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                    ContactResolver.ContactRecord matched = res.getMatchedContact();
                    conversationContext.setSelectedContact(matched);
                    String name = matched.getDisplayName();
                    String phone = matched.getPrimaryNumber() != null ? matched.getPrimaryNumber().getNumber() : "";
                    conversationContext.setSelectedContactPhone(phone);
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    conversationContext.setAwaitingConfirmation(() -> {});

                    String feedback = "Opening WhatsApp chat with " + name + ". (" + name + " کی واٹس ایپ چیٹ کھولی جا رہی ہے)";
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, text, feedback, null, false, true, false);
                    result.setEntityName(name);
                    result.setTargetPackage(phone);
                    result.setExternalAction(true);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_OPEN_CHAT, "whatsapp", name, null);
                    return result;
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
                    conversationContext.setPendingCandidates(res.getCandidates());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, text, res.getSpokenFeedback(), null, false, true, true);
                    result.setEntityName(contact);
                    result.setEntityType("ambiguous_contacts");
                    return result;
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.MULTIPLE_NUMBERS) {
                    conversationContext.setPendingMultiNumberContact(res.getMatchedContact());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, text, buildMultiNumberFeedback(res.getMatchedContact()), null, false, true, true);
                    result.setEntityName(res.getMatchedContact().getDisplayName());
                    result.setEntityType("multiple_numbers");
                    return result;
                } else {
                    conversationContext.setWaitingForSpelling(true);
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    String feedback = "No contact found for " + contact + ". Naam spell karein, ek ek letter bol kar. (Please spell the contact name, letter by letter)";
                    CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, text, feedback, null, false, false, true);
                    result.setEntityName(contact);
                    result.setEntityType("spelling_prompt");
                    return result;
                }
            } else {
                String feedback = "Opening WhatsApp. (واٹس ایپ کھول رہے ہیں)";
                CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, text, feedback, null, false, true, false);
                result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                result.setExternalAction(true);
                return result;
            }
        }

        // --- 6B. WhatsApp Voice Notes ---
        if (text.contains("voice note") || text.contains("voice message") || text.contains("audio message")) {
            String contact = extractContact(text);
            if (contact != null && !contact.isEmpty()) {
                ContactResolver.ContactResolution res = contactResolver.resolve(contact);
                if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                    String name = res.getMatchedContact().getDisplayName();
                    String phone = res.getMatchedContact().getPrimaryNumber() != null ? res.getMatchedContact().getPrimaryNumber().getNumber() : "";
                    String feedback = "Opening WhatsApp chat with " + name + " for voice note. (وائس نوٹ کے لیے چیٹ کھول رہے ہیں)";
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_VOICE_NOTE, rawSpeech, text, feedback, null, false, true, false);
                    result.setEntityName(name);
                    result.setTargetPackage(phone);
                    result.setExternalAction(true);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_VOICE_NOTE, "whatsapp", name, null);
                    return result;
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
                    conversationContext.setPendingCandidates(res.getCandidates());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_VOICE_NOTE);
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_VOICE_NOTE, rawSpeech, text, res.getSpokenFeedback(), null, false, true, true);
                    result.setEntityName(contact);
                    result.setEntityType("ambiguous_contacts");
                    return result;
                }
            }
            String feedback = "Opening WhatsApp for voice note. (وائس نوٹ کے لیے واٹس ایپ کھول رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.WHATSAPP_VOICE_NOTE, rawSpeech, text, feedback, null, false, true, false);
            result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            result.setExternalAction(true);
            return result;
        }

        // --- 6C. WhatsApp Read Messages ---
        if (text.contains("parho") || text.contains("read") || text.contains("kis ka hai") || text.contains("unread") || text.contains("sunao")) {
            if (text.contains("message") || text.contains("whatsapp") || text.contains("chat") || text.contains("kis ka hai") || text.contains("unread")
                    || conversationContext.getNavigationState() == NavigationState.WHATSAPP_CONVERSATION
                    || conversationContext.getCurrentWhatsAppContact() != null) {
                String contact = extractContact(text);
                if ((contact == null || contact.isEmpty()) && conversationContext.getCurrentWhatsAppContact() != null) {
                    contact = conversationContext.getCurrentWhatsAppContact();
                }
                String subType = "last_incoming";
                if (text.contains("mera") || text.contains("my ") || text.contains("outgoing")) {
                    subType = "my_last_message";
                } else if (text.contains("pehle wala") || text.contains("pichla") || text.contains("previous")) {
                    subType = "previous_message";
                } else if (text.contains("kis ka hai") || text.contains("who sent")) {
                    subType = "who_sent";
                } else if (text.contains("unread")) {
                    subType = "unread_summary";
                }

                String feedback = (contact != null && !contact.isEmpty())
                        ? "Reading messages for " + contact + "... (" + contact + " کے پیغامات پڑھے جا رہے ہیں)"
                        : "Reading WhatsApp messages... (واٹس ایپ پیغامات پڑھے جا رہے ہیں)";
                CommandResult result = new CommandResult(CommandAction.WHATSAPP_READ_MESSAGES, rawSpeech, text, feedback, null, false, true, false);
                result.setEntityName(contact);
                result.setEntityType(subType);
                result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                result.setExternalAction(true);
                return result;
            }
        }

        // --- 7. WhatsApp Voice Call ---
        if (text.contains("whatsapp") && (text.contains("call") || text.contains("video call"))) {
            String contact = extractContact(text);
            if ((contact == null || contact.isEmpty()) && conversationContext.getCurrentWhatsAppContact() != null) {
                contact = conversationContext.getCurrentWhatsAppContact();
            } else if ((contact == null || contact.isEmpty()) && conversationContext.getSelectedContact() != null) {
                contact = conversationContext.getSelectedContact().getDisplayName();
            }
            boolean isVideo = text.contains("video");
            String typeStr = isVideo ? "video call" : "voice call";

            if (contact != null && !contact.isEmpty()) {
                ContactResolver.ContactResolution res = contactResolver.resolve(contact);
                if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                    ContactResolver.ContactRecord matched = res.getMatchedContact();
                    conversationContext.setSelectedContact(matched);
                    String name = matched.getDisplayName();
                    String phone = matched.getPrimaryNumber() != null ? matched.getPrimaryNumber().getNumber() : "";
                    conversationContext.setSelectedContactPhone(phone);
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                    conversationContext.setAwaitingConfirmation(() -> {});

                    String feedback = name + " ko WhatsApp " + typeStr + " karni hai? Kya main " + name + " ko WhatsApp " + typeStr + " kar doon? (Confirm WhatsApp " + typeStr + " to " + name + "?)";
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, text, feedback, null, false, true, true);
                    result.setEntityName(contact);
                    result.setTargetPackage(phone);
                    result.setEntityType(isVideo ? "video" : "voice");
                    result.setExternalAction(true);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", name, isVideo ? "video" : "voice");
                    return result;
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
                    conversationContext.setPendingCandidates(res.getCandidates());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", contact, isVideo ? "video" : "voice");
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, text, res.getSpokenFeedback(), null, false, true, true);
                    result.setEntityName(contact);
                    result.setEntityType("ambiguous_contacts");
                    return result;
                }
            }
            String feedback = (contact != null && !contact.isEmpty())
                    ? "Kya main " + contact + " ko WhatsApp " + typeStr + " kar doon?"
                    : "WhatsApp call karni hai? Kya main call karoon?";
            CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, text, feedback, null, false, true, true);
            result.setEntityName(contact);
            result.setEntityType(isVideo ? "video" : "voice");
            result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
            result.setExternalAction(true);
            return result;
        }

        // --- 7B. WhatsApp Contact Search & Explicit Spelling Triggers ---
        if ((text.contains("whatsapp") && (text.contains("search") || text.contains("dhundo") || text.contains("find")))
                || (text.contains("search") && !text.contains("youtube") && !text.contains("maps") && !"youtube".equals(conversationContext.getLastApp()) && !"maps".equals(conversationContext.getLastApp()))) {
            String contactQuery = extractContact(text);
            if (contactQuery == null || contactQuery.isEmpty()) {
                contactQuery = extractSearchQuery(text);
            }
            if (contactQuery != null && !contactQuery.isEmpty()) {
                ContactResolver.ContactResolution res = contactResolver.resolve(contactQuery);
                if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                    ContactResolver.ContactRecord matched = res.getMatchedContact();
                    conversationContext.setSelectedContact(matched);
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    String phone = (matched.getPrimaryNumber() != null) ? matched.getPrimaryNumber().getNumber() : "";
                    conversationContext.setSelectedContactPhone(phone);
                    conversationContext.setAwaitingConfirmation(() -> {});

                    String feedback = "Aap " + matched.getDisplayName() + " ki WhatsApp chat kholna chahte hain?";
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, text, feedback, null, false, true, true);
                    result.setEntityName(matched.getDisplayName());
                    result.setTargetPackage(phone);
                    conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                    return result;
                } else {
                    conversationContext.setWaitingForSpelling(true);
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                    String feedback = contactQuery + " contacts mein wazeh nahi mila. Naam spell karein, ek ek letter bol kar. (Please spell the contact name, letter by letter)";
                    CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, text, feedback, null, false, false, true);
                    result.setEntityName(contactQuery);
                    result.setEntityType("spelling_prompt");
                    conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CLARIFY_FOLLOWUP);
                    return result;
                }
            } else {
                conversationContext.setWaitingForSpelling(true);
                conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
                String feedback = "Naam spell karein, ek ek letter bol kar. (Please spell the contact name, letter by letter)";
                CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, text, feedback, null, false, false, true);
                result.setEntityType("spelling_prompt");
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CLARIFY_FOLLOWUP);
                return result;
            }
        }

        if (text.contains("spell") || text.contains("hifz") || text.equals("naam spell karein") || text.equals("naam spell karo")) {
            conversationContext.setWaitingForSpelling(true);
            conversationContext.setPendingAction(CommandAction.WHATSAPP_OPEN_CHAT);
            String feedback = "Ji, naam spell karein, ek ek letter bol kar. (Please spell the contact name, letter by letter)";
            CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, text, feedback, null, false, false, true);
            result.setEntityType("spelling_prompt");
            conversationContext.recordTurn(rawSpeech, feedback, CommandAction.CLARIFY_FOLLOWUP);
            return result;
        }

        // --- 8. SMS Messaging ---
        if (text.startsWith("sms ") || text.contains("sms bhejo") || text.contains("text karo")) {
            String contact = extractContact(text);
            String feedback = (contact != null && !contact.isEmpty())
                    ? "Preparing SMS for " + contact + ". Please confirm before sending."
                    : "Opening SMS composer. Please confirm before sending.";
            CommandResult result = new CommandResult(CommandAction.SEND_SMS, rawSpeech, text, feedback, null, false, true, true);
            result.setEntityName(contact);
            result.setEntityType("sms");
            result.setExternalAction(true);
            return result;
        }

        // --- 9. Google Maps / Direction Intent ---
        if (text.contains("rasta") || text.contains("direction") || text.contains("maps") || text.contains("map")) {
            String destination = extractDestination(text);
            String feedback = (destination != null && !destination.isEmpty())
                    ? destination + " ka rasta dekhna hai? Kya main Maps kholoon? (Open Maps for directions to " + destination + "?)"
                    : "Opening Google Maps. (گوگل میپس کھول رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.NAVIGATE_MAPS, rawSpeech, text, feedback, null, false, true, (destination != null && !destination.isEmpty()));
            result.setTargetPackage(AppLauncherManager.PKG_MAPS);
            result.setEntityName(destination);
            result.setEntityType("destination");
            result.setExternalAction(true);
            conversationContext.recordInteraction(CommandAction.NAVIGATE_MAPS, "maps", null, destination);
            return result;
        }

        // --- 10. YouTube Video Search Intent ---
        if (text.contains("youtube") && (text.contains("search") || text.contains("chalao") || text.contains("play") || text.contains("dikh"))) {
            String query = extractQueryAfterKeyword(text, "youtube");
            if (query == null || query.isEmpty()) {
                query = extractSearchQuery(text);
            }
            if (query != null && !query.isEmpty()) {
                String feedback = "Searching YouTube for " + query + ". (یوٹیوب پر تلاش کر رہے ہیں)";
                CommandResult result = new CommandResult(CommandAction.SEARCH_YOUTUBE, rawSpeech, text, feedback, null, false, true, false);
                result.setTargetPackage(AppLauncherManager.PKG_YOUTUBE);
                result.setEntityName(query);
                result.setEntityType("search_query");
                result.setExternalAction(true);
                conversationContext.recordInteraction(CommandAction.SEARCH_YOUTUBE, "youtube", null, query);
                return result;
            }
        }

        // --- 11. Contextual Follow-up Search (e.g. YouTube open -> "Ab cricket search karo") ---
        if (text.contains("search") || text.contains("dhundo") || text.startsWith("ab ")) {
            String query = extractSearchQuery(text);
            if ("youtube".equals(conversationContext.getLastApp()) && query != null && !query.isEmpty()) {
                String feedback = "Searching YouTube for " + query + ". (یوٹیوب پر تلاش کر رہے ہیں)";
                CommandResult result = new CommandResult(CommandAction.SEARCH_YOUTUBE, rawSpeech, text, feedback, null, false, true, false);
                result.setTargetPackage(AppLauncherManager.PKG_YOUTUBE);
                result.setEntityName(query);
                result.setEntityType("search_query");
                result.setExternalAction(true);
                return result;
            }
        }

        // --- 12. Messaging Intent (e.g., "Ali ko WhatsApp par message karo", "Message Ali") ---
        if (text.contains("message") || text.contains("text") || text.contains("bhejna") || text.contains("bhejo")) {
            String contact = extractContact(text);
            if ((contact == null || contact.isEmpty()) && conversationContext.getCurrentWhatsAppContact() != null) {
                contact = conversationContext.getCurrentWhatsAppContact();
            }
            boolean isWhatsApp = text.contains("whatsapp") || "whatsapp".equals(conversationContext.getLastApp());
            String messageBody = extractMessageBody(rawSpeech, text, contact);

            if (contact != null && !contact.isEmpty()) {
                ContactResolver.ContactResolution res = contactResolver.resolve(contact);
                if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                    String name = res.getMatchedContact().getDisplayName();
                    String phone = res.getMatchedContact().getPrimaryNumber() != null ? res.getMatchedContact().getPrimaryNumber().getNumber() : "";

                    if (messageBody != null && !messageBody.isEmpty()) {
                        conversationContext.setPendingDraftMessage(messageBody);
                        conversationContext.setPendingTargetPhone(phone);
                        conversationContext.setAwaitingConfirmation(() -> {});
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, isWhatsApp ? "whatsapp" : "sms", name, null);

                        String feedback = "Preparing message for " + contact + ". Please confirm before sending. " + name + " ke liye message draft hai: '" + messageBody + "'. Kya main yeh message send kar doon? Say 'haan' to send ya 'nahi' to cancel. (" + name + " کے لیے میسج: '" + messageBody + "'. کیا میں بھیج دوں؟)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, text, feedback, null, false, true, true);
                        result.setEntityName(contact);
                        result.setTargetPackage(phone);
                        result.setEntityType("message_drafted");
                        result.setExternalAction(true);
                        return result;
                    } else {
                        conversationContext.setWaitingForDictation(true);
                        conversationContext.setPendingTargetPhone(phone);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, isWhatsApp ? "whatsapp" : "sms", name, null);

                        String feedback = "Preparing message for " + contact + ". Please confirm before sending. " + name + " ko kya message bhejna hai? Dictate karein. (" + name + " کو کیا میسج بھیجنا چاہتے ہیں؟)";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, text, feedback, null, false, true, true);
                        result.setEntityName(contact);
                        result.setTargetPackage(phone);
                        result.setEntityType("dictate_prompt");
                        result.setExternalAction(true);
                        return result;
                    }
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
                    conversationContext.setPendingCandidates(res.getCandidates());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_MESSAGE);
                    if (messageBody != null && !messageBody.isEmpty()) {
                        conversationContext.setPendingDraftMessage(messageBody);
                    }
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, text, res.getSpokenFeedback(), null, false, true, true);
                    result.setEntityName(contact);
                    result.setEntityType("ambiguous_contacts");
                    return result;
                } else if (res.getStatus() == ContactResolver.ResolutionStatus.MULTIPLE_NUMBERS) {
                    conversationContext.setPendingMultiNumberContact(res.getMatchedContact());
                    conversationContext.setPendingAction(CommandAction.WHATSAPP_MESSAGE);
                    if (messageBody != null && !messageBody.isEmpty()) {
                        conversationContext.setPendingDraftMessage(messageBody);
                    }
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, text, buildMultiNumberFeedback(res.getMatchedContact()), null, false, true, true);
                    result.setEntityName(res.getMatchedContact().getDisplayName());
                    result.setEntityType("multiple_numbers");
                    return result;
                } else {
                    String feedback = "Preparing message for " + contact + ". Please confirm before sending. (" + contact + " کو میسج بھیجنے سے پہلے تصدیق کریں)";
                    CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, text, feedback, null, false, true, true);
                    result.setTargetPackage(isWhatsApp ? AppLauncherManager.PKG_WHATSAPP : null);
                    result.setEntityName(contact);
                    result.setEntityType("contact");
                    result.setExternalAction(true);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", contact, null);
                    return result;
                }
            }
        }

        // --- 13. Phone Call / Contact Resolution Intent (e.g., "Ali ko call karo", "Call Fizza", "Search Fizza") ---
        if (text.contains("call") || text.contains("phone") || text.contains("dial") || text.contains("contact")) {
            String contactQuery = extractContact(text);
            if (contactQuery == null || contactQuery.isEmpty()) {
                if (conversationContext.getCurrentWhatsAppContact() != null && !conversationContext.getCurrentWhatsAppContact().isEmpty()) {
                    contactQuery = conversationContext.getCurrentWhatsAppContact();
                    ContactResolver.ContactResolution res = contactResolver.resolve(contactQuery);
                    if (res.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
                        ContactResolver.ContactRecord matched = res.getMatchedContact();
                        conversationContext.setSelectedContact(matched);
                        String name = matched.getDisplayName();
                        String phone = matched.getPrimaryNumber() != null ? matched.getPrimaryNumber().getNumber() : "";
                        conversationContext.setSelectedContactPhone(phone);
                        conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                        conversationContext.setAwaitingConfirmation(() -> {});

                        String feedback = "Kya main " + name + " ko WhatsApp voice call kar doon?";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, text, feedback, null, false, true, true);
                        result.setEntityName(name);
                        result.setTargetPackage(phone);
                        result.setEntityType("voice");
                        result.setExternalAction(true);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", name, "voice");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                        return result;
                    } else {
                        conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                        conversationContext.setAwaitingConfirmation(() -> {});
                        String feedback = "Kya main " + contactQuery + " ko WhatsApp voice call kar doon?";
                        CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, text, feedback, null, false, true, true);
                        result.setEntityName(contactQuery);
                        result.setEntityType("voice");
                        result.setExternalAction(true);
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                        return result;
                    }
                }
            }
            if (contactQuery != null && !contactQuery.isEmpty()) {
                // Perform ContactResolver lookup across indexed contacts
                ContactResolver.ContactResolution resolution = contactResolver.resolve(contactQuery);
                if (resolution.getStatus() != ContactResolver.ResolutionStatus.NO_MATCH) {
                    return buildContactResolutionResult(rawSpeech, text, resolution);
                } else {
                    conversationContext.setWaitingForSpelling(true);
                    conversationContext.setPendingAction(CommandAction.PHONE_CALL);
                    String feedback = "No contact found for " + contactQuery + ". Naam spell karein, ek ek letter bol kar. (کوئی کانٹیکٹ نہیں ملا، نام کے ہجے بولیں)";
                    CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, text, feedback, null, false, false, true);
                    result.setEntityName(contactQuery);
                    result.setEntityType("spelling_prompt");
                    return result;
                }
            } else {
                String feedback = "Opening Phone Dialer. (فون ڈائلر کھول رہے ہیں)";
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, text, feedback, null, false, true, true);
                result.setEntityName("");
                result.setEntityType("contact");
                result.setExternalAction(true);
                return result;
            }
        }

        // --- 14. Universal External App Launching ---
        String identifiedApp = extractAppToLaunch(text);
        if (identifiedApp != null) {
            String feedback = "Opening " + capitalize(identifiedApp) + ". (" + identifiedApp + " کھول رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.LAUNCH_EXTERNAL_APP, rawSpeech, text, feedback, null, false, true, false);
            result.setEntityName(identifiedApp);
            result.setEntityType("app");
            result.setExternalAction(true);
            conversationContext.recordInteraction(CommandAction.LAUNCH_EXTERNAL_APP, identifiedApp, null, null);
            return result;
        }

        return null;
    }

    private CommandResult buildContactResolutionResult(String rawSpeech, String normalized, ContactResolver.ContactResolution resolution) {
        switch (resolution.getStatus()) {
            case EXACT_MATCH: {
                String name = resolution.getMatchedContact().getDisplayName();
                String phone = (resolution.getMatchedContact().getPrimaryNumber() != null)
                        ? resolution.getMatchedContact().getPrimaryNumber().getNumber() : "";
                String feedback = "Contact resolved: " + name + " at " + phone + ". " + name + " ko call karna hai? Kya main call karoon? (Stage 1 validation: No call placed)";
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, feedback, null, false, true, true);
                result.setEntityName(name);
                result.setTargetPackage(phone);
                result.setEntityType("contact_resolved");
                return result;
            }
            case MULTIPLE_NUMBERS: {
                String name = resolution.getMatchedContact().getDisplayName();
                conversationContext.setPendingMultiNumberContact(resolution.getMatchedContact());
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, resolution.getSpokenFeedback(), null, false, true, true);
                result.setEntityName(name);
                result.setEntityType("multiple_numbers");
                return result;
            }
            case AMBIGUOUS_CONTACTS: {
                conversationContext.setPendingCandidates(resolution.getCandidates());
                conversationContext.setWaitingForSpelling(true);
                conversationContext.setPendingAction(CommandAction.PHONE_CALL);
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, resolution.getSpokenFeedback(), null, false, true, true);
                result.setEntityName(normalized);
                result.setEntityType("ambiguous_contacts");
                return result;
            }
            case DIRECT_PHONE_NUMBER: {
                String feedback = "Recognized direct phone number: " + resolution.getDirectPhoneNumber() + ". Kya main call karoon? (Stage 1 validation: No call placed)";
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, feedback, null, false, true, true);
                result.setEntityName(resolution.getDirectPhoneNumber());
                result.setTargetPackage(resolution.getDirectPhoneNumber());
                result.setEntityType("direct_number");
                return result;
            }
            default:
                return CommandResult.unknown(rawSpeech, normalized);
        }
    }

    private int parseOrdinalChoice(String text) {
        if (text == null) return -1;
        String t = text.trim().toLowerCase();
        // Option 1 / First / Pehla
        if (t.equals("option 1") || t.equals("option 1 wala") || t.equals("option one")
                || t.equals("first one") || t.equals("first") || t.equals("pehla")
                || t.equals("pehla wala") || t.equals("1") || t.equals("one") || t.equals("number one")
                || t.equals("pehla option") || t.equals("pehli")) {
            return 0;
        }
        // Option 2 / Second / Doosra
        if (t.equals("option 2") || t.equals("option 2 wala") || t.equals("option two")
                || t.equals("second one") || t.equals("second") || t.equals("doosra")
                || t.equals("doosra wala") || t.equals("2") || t.equals("two") || t.equals("number two")
                || t.equals("doosra option") || t.equals("doosri")) {
            return 1;
        }
        // Option 3 / Third / Teesra
        if (t.equals("option 3") || t.equals("option 3 wala") || t.equals("option three")
                || t.equals("third one") || t.equals("third") || t.equals("teesra")
                || t.equals("teesra wala") || t.equals("3") || t.equals("three") || t.equals("number three")
                || t.equals("teesra option")) {
            return 2;
        }
        // Option 4 / Fourth / Chautha
        if (t.equals("option 4") || t.equals("option 4 wala") || t.equals("option four")
                || t.equals("fourth one") || t.equals("fourth") || t.equals("chautha")
                || t.equals("chautha wala") || t.equals("4") || t.equals("four") || t.equals("number four")
                || t.equals("chautha option")) {
            return 3;
        }
        return -1;
    }

    private ContactResolver.PhoneNumberEntry resolvePhoneNumberChoice(String text, ContactResolver.ContactRecord contact) {
        if (contact == null || contact.getPhoneNumbers() == null || contact.getPhoneNumbers().isEmpty()) {
            return null;
        }
        List<ContactResolver.PhoneNumberEntry> list = contact.getPhoneNumbers();

        // 1. Ordinals & Digits
        int ordinal = parseOrdinalChoice(text);
        if (ordinal >= 0 && ordinal < list.size()) {
            return list.get(ordinal);
        }

        // 2. Type Labels
        if (text.contains("mobile")) {
            for (ContactResolver.PhoneNumberEntry entry : list) {
                if ("mobile".equalsIgnoreCase(entry.getTypeLabel())) return entry;
            }
        }
        if (text.contains("work") || text.contains("office")) {
            for (ContactResolver.PhoneNumberEntry entry : list) {
                if ("work".equalsIgnoreCase(entry.getTypeLabel())) return entry;
            }
        }
        if (text.contains("home") || text.contains("ghar")) {
            for (ContactResolver.PhoneNumberEntry entry : list) {
                if ("home".equalsIgnoreCase(entry.getTypeLabel())) return entry;
            }
        }

        // 3. Last four digits
        String digits = text.replaceAll("[^0-9]", "");
        if (digits.length() >= 4) {
            String suffix = digits.substring(digits.length() - 4);
            for (ContactResolver.PhoneNumberEntry entry : list) {
                if (entry.getLastFourDigits().equals(suffix)) {
                    return entry;
                }
            }
        }

        return null;
    }

    private ContactResolver.ContactRecord resolveCandidateChoice(String rawSpeech, String text, List<ContactResolver.ContactRecord> candidates) {
        if (candidates == null || candidates.isEmpty()) return null;

        // 1. Ordinals & Digits
        int ordinal = parseOrdinalChoice(text);
        if (ordinal >= 0 && ordinal < candidates.size()) {
            return candidates.get(ordinal);
        }

        // 2. Spelled name or matching candidate tokens
        String collapsed = contactResolver.normalizeSpellingInput(rawSpeech);
        String query = (collapsed != null) ? collapsed : text;

        // 2a. First pass: exact match on normalized name
        for (ContactResolver.ContactRecord candidate : candidates) {
            String norm = contactResolver.normalizeContactName(candidate.getDisplayName());
            if (norm.equalsIgnoreCase(query) || norm.equalsIgnoreCase(text)) {
                return candidate;
            }
        }

        // 2b. Second pass: partial / substring match
        for (ContactResolver.ContactRecord candidate : candidates) {
            String norm = contactResolver.normalizeContactName(candidate.getDisplayName());
            if (norm.isEmpty()) continue;
            if (!query.isEmpty() && (norm.startsWith(query) || norm.contains(query))) {
                return candidate;
            }
            if (!text.isEmpty() && (norm.startsWith(text) || norm.contains(text))) {
                return candidate;
            }
            for (ContactResolver.PhoneNumberEntry entry : candidate.getPhoneNumbers()) {
                if (entry.getTypeLabel() != null && text.toLowerCase().contains(entry.getTypeLabel().toLowerCase())) {
                    return candidate;
                }
            }
        }

        return null;
    }

    private CommandResult handleSpellingResolution(String rawSpeech, String normalized) {
        ContactResolver.ContactResolution sRes = contactResolver.resolveSpelling(rawSpeech);
        String reconstructed = contactResolver.normalizeSpellingInput(rawSpeech);
        if (reconstructed != null) {
            conversationContext.setLastReconstructedSpelling(reconstructed);
        }

        CommandAction pAction = conversationContext.getPendingAction();
        if (pAction == null) pAction = CommandAction.PHONE_CALL;

        if (sRes.getStatus() == ContactResolver.ResolutionStatus.EXACT_MATCH) {
            conversationContext.setWaitingForSpelling(false);
            conversationContext.clearPendingSelections();
            ContactResolver.ContactRecord matched = sRes.getMatchedContact();
            String name = matched.getDisplayName();
            String phone = (matched.getPrimaryNumber() != null) ? matched.getPrimaryNumber().getNumber() : "";

            if (pAction == CommandAction.WHATSAPP_OPEN_CHAT) {
                String feedback = "Spelling matched: " + contactResolver.formatSpellingReadBack(reconstructed)
                        + ". Opening WhatsApp chat with " + name + ". (" + name + " کی واٹس ایپ چیٹ کھولی جا رہی ہے)";
                CommandResult result = new CommandResult(CommandAction.WHATSAPP_OPEN_CHAT, rawSpeech, normalized, feedback, null, false, true, false);
                result.setEntityName(name);
                result.setTargetPackage(phone);
                result.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_OPEN_CHAT);
                return result;
            } else if (pAction == CommandAction.WHATSAPP_MESSAGE) {
                String feedback = "Spelling matched: " + name + ". " + name + " ko kya message bhejna hai? Dictate karein.";
                conversationContext.setWaitingForDictation(true);
                conversationContext.setPendingTargetPhone(phone);
                conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", name, null);
                CommandResult result = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalized, feedback, null, false, true, false);
                result.setEntityName(name);
                result.setTargetPackage(phone);
                result.setEntityType("dictate_prompt");
                result.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                return result;
            } else if (pAction == CommandAction.WHATSAPP_CALL) {
                boolean isVideo = "video".equals(conversationContext.getLastQuery());
                String callType = isVideo ? "video call" : "voice call";
                String feedback = "Spelling matched: " + name + " at " + phone + ". " + name + " ko WhatsApp " + callType + " karni hai? Kya main call shuru karoon?";
                CommandResult result = new CommandResult(CommandAction.WHATSAPP_CALL, rawSpeech, normalized, feedback, null, false, true, true);
                result.setEntityName(name);
                result.setTargetPackage(phone);
                result.setEntityType(isVideo ? "video" : "voice");
                result.setExternalAction(true);
                conversationContext.setAwaitingConfirmation(() -> {});
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                return result;
            } else {
                String feedback = "Spelling matched: " + contactResolver.formatSpellingReadBack(reconstructed)
                        + ". Found " + name + " at " + phone + ". " + name + " ko call karna hai? Kya main call karoon? (Confirm call to " + name + "? Stage 2 validation: No call placed)";
                CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalized, feedback, null, false, true, true);
                result.setEntityName(name);
                result.setTargetPackage(phone);
                result.setEntityType("contact_resolved");
                result.setExternalAction(true);
                conversationContext.setAwaitingConfirmation(() -> {});
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.PHONE_CALL);
                return result;
            }
        } else if (sRes.getStatus() == ContactResolver.ResolutionStatus.AMBIGUOUS_CONTACTS) {
            conversationContext.setPendingCandidates(sRes.getCandidates());
            CommandResult result = new CommandResult(pAction, rawSpeech, normalized, sRes.getSpokenFeedback(), null, false, true, true);
            result.setEntityName(normalized);
            result.setEntityType("ambiguous_contacts");
            return result;
        } else {
            String prompt = sRes.getSpokenFeedback();
            CommandResult result = new CommandResult(CommandAction.CLARIFY_FOLLOWUP, rawSpeech, normalized, prompt, null, false, false, true);
            result.setEntityType("spelling_no_match");
            conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
            return result;
        }
    }

    private String buildMultiNumberFeedback(ContactResolver.ContactRecord contact) {
        StringBuilder sb = new StringBuilder();
        sb.append(contact.getDisplayName()).append(" has ").append(contact.getPhoneNumbers().size()).append(" phone numbers: ");
        for (int i = 0; i < contact.getPhoneNumbers().size(); i++) {
            ContactResolver.PhoneNumberEntry entry = contact.getPhoneNumbers().get(i);
            sb.append(entry.getTypeLabel()).append(" ending in ").append(entry.getLastFourDigits());
            if (i < contact.getPhoneNumbers().size() - 1) {
                sb.append(", ");
            }
        }
        sb.append(". Which number would you like? (کون سے نمبر پر رابطہ کرنا چاہتے ہیں؟)");
        return sb.toString();
    }

    private String extractAppToLaunch(String text) {
        String[] apps = {"whatsapp", "youtube", "instagram", "facebook", "maps", "chrome", "gmail", "play store", "camera", "gallery"};
        for (String app : apps) {
            if (text.contains(app)) {
                return app;
            }
        }
        return null;
    }

    public static boolean isVerbOrStopWord(String word) {
        if (word == null || word.isEmpty()) return true;
        String w = word.trim().toLowerCase();
        return w.equals("call") || w.equals("karo") || w.equals("lagao") || w.equals("milao")
                || w.equals("phone") || w.equals("dial") || w.equals("bhejo") || w.equals("bhejna")
                || w.equals("parho") || w.equals("sunao") || w.equals("kholo") || w.equals("open")
                || w.equals("voice") || w.equals("audio") || w.equals("video") || w.equals("sms")
                || w.equals("text") || w.equals("whatsapp") || w.equals("kar do") || w.equals("bhej do")
                || w.equals("laga do") || w.equals("mila do") || w.equals("ha") || w.equals("ho")
                || w.equals("ko") || w.equals("ki") || w.equals("ka") || w.equals("pe") || w.equals("par")
                || w.equals("ab") || w.equals("abhi") || w.equals("please") || w.equals("dobara");
    }

    private String extractContact(String text) {
        String cleaned = text.replace("whatsapp", "")
                .replace("messages", "")
                .replace("message", "")
                .replace("unread", "")
                .replace("parho", "")
                .replace("read", "")
                .replace("bhejna", "")
                .replace("bhejo", "")
                .replace("kholo", "")
                .replace("karo", "")
                .replace("chat", "")
                .replace("call", "")
                .replace("last", "")
                .replace("video", "")
                .replace("mujhe", "")
                .replace("hai", "")
                .replace("sms", "");
        // Strip isolated prepositions/particles
        cleaned = cleaned.replaceAll("\\b(?:par|pe|ho)\\b", "").trim();

        String raw = null;
        if (cleaned.contains("with ")) {
            raw = cleaned.substring(cleaned.indexOf("with ") + 5).trim();
        } else if (cleaned.contains(" ko ")) {
            raw = cleaned.substring(0, cleaned.indexOf(" ko ")).trim();
        } else if (cleaned.endsWith(" ko")) {
            raw = cleaned.substring(0, cleaned.length() - 3).trim();
        } else if (cleaned.contains(" ki ")) {
            raw = cleaned.substring(0, cleaned.indexOf(" ki ")).trim();
        } else if (cleaned.endsWith(" ki")) {
            raw = cleaned.substring(0, cleaned.length() - 3).trim();
        } else if (cleaned.contains(" ka ")) {
            raw = cleaned.substring(0, cleaned.indexOf(" ka ")).trim();
        } else if (cleaned.endsWith(" ka")) {
            raw = cleaned.substring(0, cleaned.length() - 3).trim();
        } else if (cleaned.startsWith("to ")) {
            raw = cleaned.substring(3).trim();
        } else if (!cleaned.isEmpty()) {
            raw = cleaned;
        }

        if (raw != null) {
            String candidate = cleanSearchRemainder(raw);
            if (!candidate.isEmpty()) {
                String candLower = candidate.toLowerCase();
                if (isVerbOrStopWord(candLower)) {
                    return null;
                }
                return candLower;
            }
        }
        return null;
    }

    public String extractMessageBody(String rawSpeech, String text, String contact) {
        if (text == null) return null;
        String[] triggers = {
                "par message bhejo", "par message karo", "message send karo",
                "message bhej do", "message bhejo", "message karo", "message "
        };
        for (String trigger : triggers) {
            int idx = text.indexOf(trigger);
            if (idx != -1) {
                String remainder = text.substring(idx + trigger.length()).trim();
                if (contact != null && remainder.toLowerCase().startsWith(contact.toLowerCase())) {
                    remainder = remainder.substring(contact.length()).trim();
                }
                remainder = cleanSearchRemainder(remainder);
                // Strip redundant command verbs if accidentally captured
                remainder = remainder.replaceAll("(?i)^(?:bhejo|bhejna|karo|send|likho|bhej do)\\s*", "");
                remainder = remainder.replaceAll("(?i)\\s*(?:bhejo|bhejna|karo|send|likho|bhej do)$", "").trim();
                if (!remainder.isEmpty() && !remainder.equalsIgnoreCase(contact)) {
                    return remainder;
                }
                // If a specific trigger matched but had no message body, do not fall back to "message "
                if (!trigger.equals("message ")) {
                    return null;
                }
            }
        }
        return null;
    }

    private String extractDestination(String text) {
        String t = text.replace("google", "").replace("maps", "").replace("map", "").trim();
        if (t.contains("ghar")) return "ghar";

        if (t.contains(" ka rasta")) {
            String before = t.substring(0, t.indexOf(" ka rasta")).replace("mujhe", "").replace("par", "").replace("pe", "").trim();
            if (!before.isEmpty()) return cleanSearchRemainder(before);
        }
        if (t.contains("to ")) {
            return cleanSearchRemainder(t.substring(t.indexOf("to ") + 3).trim());
        }

        String cleaned = cleanSearchRemainder(t);
        if (!cleaned.isEmpty()) return cleaned;
        return null;
    }

    public static String cleanSearchRemainder(String remainder) {
        if (remainder == null) return "";
        String s = remainder.trim();
        // Strip common prefixes: "and", "aur", "search", "dhundo", "for", "par", "pe", "ko", "play", "mein", "open"
        s = s.replaceAll("(?i)^(?:and\\s+|aur\\s+|for\\s+|search\\s+|dhundo\\s+|pe\\s+|par\\s+|mein\\s+|ko\\s+|play\\s+|open\\s+)+", "");
        // Strip common suffixes: "search karo", "dhundo", "chalao", "play karo", "par", "pe", "open karo"
        s = s.replaceAll("(?i)(?:\\s+par|\\s+pe|\\s+chalao|\\s+search(?:\\s+karo)?|\\s+karo|\\s+play|\\s+dhundo|\\s+lagao|\\s+dikhayein|\\s+dekho|\\s+open|\\s+open\\s+karo)+$", "");
        s = s.replaceAll("(?i)^(?:and\\s+|search\\s+|open\\s+)+", "");
        return s.trim();
    }

    private String extractSearchQuery(String text) {
        String cleaned = text.replace("ab ", "").replace("youtube", "").trim();
        return cleanSearchRemainder(cleaned);
    }

    private String extractQueryAfterKeyword(String text, String keyword) {
        int idx = text.indexOf(keyword);
        if (idx != -1) {
            String remainder = text.substring(idx + keyword.length());
            String cleaned = cleanSearchRemainder(remainder);
            if (!cleaned.isEmpty()) return cleaned;
        }
        return null;
    }

    private boolean isStopCommand(String text) {
        return text.equals("stop") || text.equals("chup") || text.equals("khamosh")
                || text.equals("ruk jao") || text.equals("chup raho") || text.equals("khamosh raho")
                || text.equals("chup ho jao") || text.equals("خاموش") || text.equals("چپ") || text.equals("رک جاؤ");
    }

    private boolean isRepeatCommand(String text) {
        return text.equals("repeat") || text.equals("dobara bolo") || text.equals("phir se kaho")
                || text.equals("phir bolo") || text.equals("dobara batao") || text.equals("phir kaho")
                || text.equals("repeat that") || text.equals("what did you say") || text.equals("kya kaha")
                || text.equals("دوبارہ بولو") || text.equals("پھر کہو");
    }

    public static CommandAction parseReaderVoiceCommand(String text) {
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        String s = text.trim().toLowerCase();
        boolean isReaderActive = com.bemyeyes.app.ocr.SmartReaderManager.getActiveInstance() != null;

        // Scan page commands
        if (s.equals("scan page") || s.equals("scan document") || s.equals("scan book")
                || s.equals("scan paper") || s.equals("capture page") || s.equals("scan")
                || s.equals("scan karo") || s.equals("page scan karo") || s.equals("safha scan karo")
                || s.equals("scan this") || s.equals("document scan karo") || s.equals("read this page")
                || s.equals("page scan") || s.contains("scan page") || s.contains("page scan")
                || s.contains("safha scan") || s.equals("capture document") || s.equals("read book")
                || s.equals("read page") || s.equals("read document")) {
            return CommandAction.READER_SCAN_PAGE;
        }

        // Read main content
        if (s.equals("read main content") || s.equals("read main") || s.equals("main content")
                || s.equals("main section") || s.equals("read main text") || s.equals("main text")
                || s.contains("main content") || s.contains("main section")
                || s.equals("asli content parho") || s.equals("main content parho")
                || s.equals("main text parho") || s.equals("sirf main parho") || s.equals("main parho")) {
            return CommandAction.READER_READ_MAIN;
        }

        // Read full page
        if (s.equals("read full page") || s.equals("read full") || s.equals("full page")
                || s.equals("read everything") || s.equals("read all") || s.contains("full page")
                || s.contains("pura safha") || s.contains("pura page") || s.contains("tamam parho")
                || s.equals("pura safha parho") || s.equals("pura page parho") || s.equals("sab parho")
                || s.equals("mukammal parho") || s.equals("tamam parho") || s.equals("pura parho")
                || s.equals("read full document") || s.equals("read whole page")) {
            return CommandAction.READER_READ_FULL;
        }

        // Pause reading
        if (s.equals("pause reading") || s.equals("pause reader") || s.equals("reading pause karo")
                || s.equals("pause karo") || s.contains("pause reading")
                || (isReaderActive && (s.equals("pause") || s.equals("thehro") || s.equals("roko")))) {
            return CommandAction.READER_PAUSE;
        }

        // Resume reading
        if (s.equals("resume reading") || s.equals("resume reader") || s.equals("continue reading")
                || s.equals("agay parho") || s.equals("resume karo") || s.equals("parhna shuru karo")
                || s.contains("resume reading") || s.contains("continue reading")
                || (isReaderActive && (s.equals("resume") || s.equals("continue") || s.equals("shuru karo")))) {
            return CommandAction.READER_RESUME;
        }

        // Stop reading
        if (s.equals("stop reading") || s.equals("reader band karo") || s.equals("stop reader")
                || s.equals("parhna band karo") || s.contains("stop reading")
                || (isReaderActive && (s.equals("stop reader") || s.equals("band karo") || s.equals("khatam karo")))) {
            return CommandAction.READER_STOP;
        }

        // Repeat paragraph
        if (s.equals("repeat paragraph") || s.equals("repeat section") || s.equals("paragraph repeat karo")
                || s.equals("dobara parho") || s.equals("phir se parho")
                || s.contains("repeat paragraph")
                || (isReaderActive && (s.equals("repeat") || s.equals("repeat karo") || s.equals("dobara bolo") || s.equals("phir se bolo")))) {
            return CommandAction.READER_REPEAT;
        }

        // Next paragraph
        if (s.equals("next paragraph") || s.equals("next section") || s.equals("agla paragraph")
                || s.equals("agla pehra") || s.equals("agay chalo") || s.contains("next paragraph")
                || s.contains("agla paragraph") || s.contains("agla pehra")
                || (isReaderActive && (s.equals("next") || s.equals("agla") || s.equals("forward")))) {
            return CommandAction.READER_NEXT_PARAGRAPH;
        }

        // Previous paragraph
        if (s.equals("previous paragraph") || s.equals("previous section") || s.equals("pichla paragraph")
                || s.equals("pichla pehra") || s.equals("peechay jao") || s.contains("previous paragraph")
                || s.contains("pichla paragraph") || s.contains("pichla pehra")
                || (isReaderActive && (s.equals("previous") || s.equals("pichla") || s.equals("back") || s.equals("rewind")))) {
            return CommandAction.READER_PREVIOUS_PARAGRAPH;
        }

        return null;
    }

    private boolean isCancellation(String text) {
        if (text == null) return false;
        return text.equals("ruko") || text.equals("cancel") || text.equals("band karo")
                || text.equals("khatam karo") || text.equals("rehne do") || text.equals("nahi chahiye")
                || text.equals("cancel karo") || text.contains("cancel") || text.contains("rehne do")
                || text.equals("منسوخ کرو") || text.equals("رہنے دو")
                || text.equals("نہیں چاہیے");
    }

    private boolean isGreeting(String text) {
        if (text == null) return false;
        return text.equals("hello") || text.equals("hi") || text.equals("hey")
                || text.equals("salam") || text.equals("assalam o alaikum") || text.equals("assalam u alaikum")
                || text.equals("assalam alaikum") || text.equals("assalam-o-alaikum") || text.equals("adaab")
                || text.equals("good morning") || text.equals("good afternoon") || text.equals("good evening")
                || text.equals("اسلام علیکم") || text.equals("سلام") || text.equals("آداب");
    }

    private boolean isConfirmation(String text) {
        if (text == null) return false;
        return text.equals("haan") || text.equals("yes") || text.equals("theek hai")
                || text.equals("confirm") || text.equals("bhejo") || text.equals("ok")
                || text.equals("ji") || text.equals("ji haan") || text.equals("ہاں") || text.equals("جی")
                || text.equals("karo") || text.equals("bhej do") || text.equals("ha")
                || text.startsWith("haan") || text.startsWith("yes") || text.startsWith("ji haan");
    }

    private boolean isRejection(String text) {
        if (text == null) return false;
        return text.equals("no") || text.equals("nahi") || text.equals("rehne do")
                || text.equals("nahin") || text.equals("na") || text.equals("mat karo")
                || text.equals("cancel") || text.equals("wapas") || text.equals("wapis")
                || text.equals("ruko") || text.equals("cancel karo")
                || text.startsWith("nahi") || text.startsWith("nahin") || text.contains("cancel")
                || text.equals("نہیں") || text.equals("نہ") || text.equals("واپس") || text.equals("منسوخ");
    }

    public boolean isCurrentStateQuery(String text) {
        if (text == null) return false;
        return text.contains("kahan hoon") || text.contains("kahan hon")
                || text.contains("where am i") || text.contains("current state")
                || text.contains("state kya hai") || text.contains("status kya hai")
                || text.contains("state batao") || text.contains("status batao")
                || text.contains("screen batao") || text.contains("kis screen")
                || text.contains("current screen") || text.contains("screen kya hai")
                || text.equals("kahan hoon main") || text.equals("status");
    }

    public boolean isCallEndCommand(String text) {
        if (text == null) return false;
        return text.contains("end call") || text.contains("call end")
                || text.contains("call kato") || text.contains("call kaato")
                || text.contains("call band") || text.contains("hang up")
                || text.contains("call disconnect");
    }

    public boolean isGoHomeCommand(String text) {
        if (text == null) return false;
        return text.equals("home") || text.equals("home screen") || text.equals("go home")
                || text.contains("home par") || text.contains("home jao")
                || text.contains("home chalain") || text.contains("home screen par");
    }

    public void setScreenInfo(com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService.ScreenInfo info) {
        if (conversationContext != null && info != null) {
            conversationContext.updateFromScreenInfo(info);
        }
    }

    private CommandResult handleForegroundScreenAction(String rawSpeech, String normalized) {
        NavigationState navState = conversationContext.getNavigationState();
        String activeContact = conversationContext.getCurrentWhatsAppContact();
        String currentApp = conversationContext.getCurrentForegroundApp();

        boolean isWhatsAppChatList = (navState == NavigationState.WHATSAPP_CHAT_LIST);
        boolean isHomeScreen = (navState == NavigationState.APP_HOME)
                || (currentApp != null && currentApp.toLowerCase().contains("home"));

        if (isHomeScreen || isWhatsAppChatList) {
            // When on Home Screen or WhatsApp Chat List, clear active contact
            activeContact = null;
        } else if (activeContact == null || activeContact.isEmpty()) {
            if (conversationContext.getSelectedContact() != null) {
                activeContact = conversationContext.getSelectedContact().getDisplayName();
            } else if (conversationContext.getLastContact() != null && ("WhatsApp".equalsIgnoreCase(currentApp) || "com.whatsapp".equalsIgnoreCase(currentApp))) {
                activeContact = conversationContext.getLastContact();
            }
        }

        boolean isWhatsAppApp = "WhatsApp".equalsIgnoreCase(currentApp) || "com.whatsapp".equalsIgnoreCase(currentApp);
        boolean isWhatsAppConversation = (navState == NavigationState.WHATSAPP_CONVERSATION)
                || (activeContact != null && !activeContact.isEmpty() && isWhatsAppApp && !isWhatsAppChatList);

        // 1. Inside Active Individual WhatsApp Conversation
        if (isWhatsAppConversation) {
            String displayName = (activeContact != null && !activeContact.isEmpty()) ? activeContact : "Contact";
            if ("Contact".equals(displayName) && conversationContext.getLastContact() != null) {
                displayName = conversationContext.getLastContact();
                activeContact = displayName;
            }

            // Case 1A: Calling in active conversation
            if (isCallRequest(normalized)) {
                String mentionedContact = extractContact(normalized);
                // If no specific different contact was named, or if the mentioned contact is the active one:
                if (mentionedContact == null || mentionedContact.isEmpty()
                        || (activeContact != null && mentionedContact.equalsIgnoreCase(activeContact))) {
                    boolean isVideo = normalized.contains("video");
                    String typeStr = isVideo ? "video call" : "voice call";
                    String feedback = "Kya main " + displayName + " ko WhatsApp " + typeStr + " kar doon?";

                    conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                    String phone = conversationContext.getSelectedContactPhone();
                    if ((phone == null || phone.isEmpty()) && conversationContext.getSelectedContact() != null && conversationContext.getSelectedContact().getPrimaryNumber() != null) {
                        phone = conversationContext.getSelectedContact().getPrimaryNumber().getNumber();
                        conversationContext.setSelectedContactPhone(phone);
                    }
                    if (phone == null || phone.isEmpty()) {
                        phone = AppLauncherManager.PKG_WHATSAPP;
                    }
                    conversationContext.setAwaitingConfirmation(() -> {});
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", displayName, isVideo ? "video" : "voice");

                    CommandResult result = new CommandResult(
                            CommandAction.WHATSAPP_CALL,
                            rawSpeech,
                            normalized,
                            feedback,
                            null,
                            false,
                            true,
                            true
                    );
                    result.setEntityName(displayName);
                    result.setEntityType(isVideo ? "video" : "voice");
                    result.setTargetPackage(phone);
                    result.setExternalAction(true);

                    logDiagnostic(currentApp, (navState != null ? navState.name() : "WHATSAPP_CONVERSATION"),
                            activeContact, displayName, "WHATSAPP_CALL", false,
                            "Active conversation with " + displayName + "; bypassing contact search",
                            "WHATSAPP_CALL", "Awaiting user confirmation");

                    conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                    return result;
                } else {
                    // User explicitly asked to call someone else (e.g. "Ali ko call karo" while viewing Fizza's chat)
                    logDiagnostic(currentApp, (navState != null ? navState.name() : "WHATSAPP_CONVERSATION"),
                            activeContact, displayName, "PHONE_CALL / WHATSAPP_CALL", true,
                            "Explicit different contact named (" + mentionedContact + ") while viewing " + displayName,
                            "SEARCH_CONTACT", "Proceeding to contact search");
                    return null; // Fall through to contact resolution for mentionedContact
                }
            }

            // Case 1B: Reading messages in active conversation
            if (isMessageReadCommand(normalized)) {
                String subType = "last_incoming";
                String feedback;
                if (normalized.equals("bas") || normalized.equals("ruko") || normalized.equals("stop") || normalized.equals("stop reading")) {
                    subType = "stop_reading";
                    feedback = "Message reading rokh di gayi hai.";
                } else if (normalized.equals("agla") || normalized.equals("agla message") || normalized.equals("next") || normalized.equals("next message")) {
                    subType = "next_message";
                    feedback = "Agla message parha ja raha hai.";
                } else if (normalized.equals("pichla") || normalized.equals("pichla message") || normalized.equals("previous") || normalized.equals("previous message") || normalized.equals("pehle wala")) {
                    subType = "previous_message";
                    feedback = "Pichla message parha ja raha hai.";
                } else if (normalized.equals("dobara sunao") || normalized.equals("repeat") || normalized.equals("phir se sunao") || normalized.equals("repeat message")) {
                    subType = "repeat_message";
                    feedback = "Message dobara sunaya ja raha hai.";
                } else {
                    feedback = "Reading messages for " + displayName + "... (" + displayName + " کے پیغامات پڑھے جا رہے ہیں)";
                }

                CommandResult result = new CommandResult(
                        CommandAction.WHATSAPP_READ_MESSAGES,
                        rawSpeech,
                        normalized,
                        feedback,
                        null,
                        false,
                        true,
                        false
                );
                result.setEntityName(displayName);
                result.setEntityType(subType);
                result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                result.setExternalAction(true);

                logDiagnostic(currentApp, (navState != null ? navState.name() : "WHATSAPP_CONVERSATION"),
                        activeContact, displayName, "WHATSAPP_READ_MESSAGES", false,
                        "Read message in active conversation with " + displayName,
                        "WHATSAPP_READ_MESSAGES", "Reading message");

                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_READ_MESSAGES);
                return result;
            }

            // Case 1C: Sending message in active conversation
            if (isMessageSendCommand(normalized)) {
                String mentionedContact = extractContact(normalized);
                if (mentionedContact == null || mentionedContact.isEmpty()
                        || (activeContact != null && mentionedContact.equalsIgnoreCase(activeContact))) {
                    String messageBody = extractMessageBody(rawSpeech, normalized, displayName);
                    if (messageBody != null && !messageBody.isEmpty()) {
                        conversationContext.setPendingDraftMessage(messageBody);
                        conversationContext.setPendingTargetPhone(AppLauncherManager.PKG_WHATSAPP);
                        conversationContext.setAwaitingConfirmation(() -> {});
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", displayName, null);

                        String feedback = displayName + " ke liye message draft hai: '" + messageBody + "'. Kya main yeh message send kar doon? Say 'haan' to send ya 'nahi' to cancel.";
                        CommandResult result = new CommandResult(
                                CommandAction.WHATSAPP_MESSAGE,
                                rawSpeech,
                                normalized,
                                feedback,
                                null,
                                false,
                                true,
                                true
                        );
                        result.setEntityName(displayName);
                        result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                        result.setEntityType("message_drafted");
                        result.setExternalAction(true);

                        logDiagnostic(currentApp, (navState != null ? navState.name() : "WHATSAPP_CONVERSATION"),
                                activeContact, displayName, "WHATSAPP_MESSAGE", false,
                                "Drafted message in active conversation with " + displayName,
                                "WHATSAPP_MESSAGE", "Awaiting confirmation");

                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                        return result;
                    } else {
                        conversationContext.setWaitingForDictation(true);
                        conversationContext.setPendingTargetPhone(AppLauncherManager.PKG_WHATSAPP);
                        conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", displayName, null);

                        String feedback = displayName + " ko kya message bhejna hai? Dictate karein. (" + displayName + " کو کیا میسج بھیجنا چاہتے ہیں؟)";
                        CommandResult result = new CommandResult(
                                CommandAction.WHATSAPP_MESSAGE,
                                rawSpeech,
                                normalized,
                                feedback,
                                null,
                                false,
                                true,
                                true
                        );
                        result.setEntityName(displayName);
                        result.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                        result.setEntityType("dictate_prompt");
                        result.setExternalAction(true);

                        logDiagnostic(currentApp, (navState != null ? navState.name() : "WHATSAPP_CONVERSATION"),
                                activeContact, displayName, "WHATSAPP_MESSAGE", false,
                                "Prompted dictation in active conversation with " + displayName,
                                "WHATSAPP_MESSAGE", "Waiting for dictation");

                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                        return result;
                    }
                } else {
                    return null; // Fall through for different contact
                }
            }
        }

        // 2. On WhatsApp Chat List, Home Screen, or Idle: "Call karo" without specifying a contact
        if (isCallRequest(normalized)) {
            String mentionedContact = extractContact(normalized);
            if (mentionedContact == null || mentionedContact.isEmpty()) {
                if (activeContact != null && !activeContact.isEmpty()) {
                    boolean isVideo = normalized.contains("video");
                    String typeStr = isVideo ? "video call" : "voice call";
                    String feedback = "Kya main " + activeContact + " ko WhatsApp " + typeStr + " kar doon?";

                    conversationContext.setPendingAction(CommandAction.WHATSAPP_CALL);
                    String phone = conversationContext.getSelectedContactPhone();
                    if ((phone == null || phone.isEmpty()) && conversationContext.getSelectedContact() != null && conversationContext.getSelectedContact().getPrimaryNumber() != null) {
                        phone = conversationContext.getSelectedContact().getPrimaryNumber().getNumber();
                        conversationContext.setSelectedContactPhone(phone);
                    }
                    if (phone == null || phone.isEmpty()) {
                        phone = AppLauncherManager.PKG_WHATSAPP;
                    }
                    conversationContext.setAwaitingConfirmation(() -> {});
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_CALL, "whatsapp", activeContact, isVideo ? "video" : "voice");

                    CommandResult result = new CommandResult(
                            CommandAction.WHATSAPP_CALL,
                            rawSpeech,
                            normalized,
                            feedback,
                            null,
                            false,
                            true,
                            true
                    );
                    result.setEntityName(activeContact);
                    result.setEntityType(isVideo ? "video" : "voice");
                    result.setTargetPackage(phone);
                    result.setExternalAction(true);

                    logDiagnostic(currentApp, (navState != null ? navState.name() : "CONVERSATION_CONTEXT"),
                            activeContact, activeContact, "WHATSAPP_CALL", false,
                            "Contextual contact " + activeContact + "; bypassing contact search",
                            "WHATSAPP_CALL", "Awaiting user confirmation");

                    conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_CALL);
                    return result;
                }

                String prompt = "Kisko call karni hai? Contact ka naam batayein. (Who do you want to call? Please tell the contact name.)";
                CommandResult result = new CommandResult(
                        CommandAction.CLARIFY_FOLLOWUP,
                        rawSpeech,
                        normalized,
                        prompt,
                        null,
                        false,
                        true,
                        true
                );
                result.setEntityType("contact_prompt");

                logDiagnostic(currentApp, (navState != null ? navState.name() : "NON_CONVERSATION"),
                        null, null, "CLARIFY_FOLLOWUP", false,
                        "Call command without contact on " + (navState != null ? navState : "screen"),
                        "CLARIFY_FOLLOWUP", "Prompted for contact name");

                conversationContext.recordTurn(rawSpeech, prompt, CommandAction.CLARIFY_FOLLOWUP);
                return result;
            }
        }

        return null;
    }

    private boolean isCallRequest(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase().trim();
        if (isCallEndCommand(lower)) return false;
        if (lower.contains("call") || lower.contains("phone") || lower.contains("dial")) {
            return true;
        }
        if (lower.contains("lagao") || lower.contains("milao")) {
            return lower.contains("call") || lower.contains("phone") || lower.contains("number")
                    || lower.equals("lagao") || lower.equals("milao") || lower.endsWith("ko lagao")
                    || lower.endsWith("ko milao") || lower.equals("call lagao") || lower.equals("call milao");
        }
        return false;
    }

    private boolean isMessageReadCommand(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase().trim();
        return lower.contains("parho") || lower.contains("read") || lower.contains("sunao")
                || lower.contains("kis ka hai") || lower.contains("unread")
                || lower.equals("agla") || lower.equals("agla message") || lower.equals("next") || lower.equals("next message")
                || lower.equals("pichla") || lower.equals("pichla message") || lower.equals("previous") || lower.equals("previous message")
                || lower.equals("dobara sunao") || lower.equals("repeat") || lower.equals("repeat message") || lower.equals("phir se sunao")
                || lower.equals("bas") || lower.equals("ruko") || lower.equals("stop") || lower.equals("stop reading");
    }

    private boolean isMessageSendCommand(String text) {
        if (text == null) return false;
        String lower = text.toLowerCase().trim();
        if (isMessageReadCommand(lower)) return false;
        return lower.contains("message") || lower.contains("text") || lower.contains("bhejo")
                || lower.contains("bhejna") || lower.contains("likho");
    }

    public static void logDiagnostic(String foregroundPkg, String screenType, String convTitle,
                                     String activeContact, String parsedAction,
                                     boolean contactSearchInvoked, String reason,
                                     String executedAction, String verificationResult) {
        String logLine = String.format(
                "[COMMAND_DIAGNOSTIC] ForegroundPackage=%s | DetectedScreenType=%s | VisibleConversationTitle=%s | " +
                        "ActiveContactContext=%s | ParsedCommand/Action=%s | ContactSearchInvoked=%s | Reason=%s | " +
                        "ExecutedAction=%s | VerificationResult=%s",
                (foregroundPkg != null ? foregroundPkg : "Unknown"),
                (screenType != null ? screenType : "Unknown"),
                (convTitle != null ? convTitle : "None"),
                (activeContact != null ? activeContact : "None"),
                (parsedAction != null ? parsedAction : "None"),
                contactSearchInvoked,
                (reason != null ? reason : "None"),
                (executedAction != null ? executedAction : "None"),
                (verificationResult != null ? verificationResult : "None")
        );
        Log.i(TAG, logLine);
        System.out.println(logLine);
    }

    private boolean isKnownCommandPrefix(String text) {
        return text.contains("open") || text.contains("kholo") || text.contains("torch")
                || text.contains("call") || text.contains("message") || text.contains("search")
                || text.contains("maps") || text.contains("youtube") || text.contains("settings")
                || text.contains("reminder") || text.contains("emergency") || text.contains("sos")
                || text.contains("reader") || text.contains("object") || text.contains("detection") || text.contains("history");
    }

    private String capitalize(String text) {
        if (text == null || text.isEmpty()) return text;
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private Class<?> resolveTargetActivity(CommandAction action) {
        switch (action) {
            case OPEN_READER:
            case OPEN_SMART_READER:
                return ReaderActivity.class;
            case OPEN_OBJECT_DETECTION:
                return ObjectDetectionActivity.class;
            case CREATE_REMINDER:
            case OPEN_REMINDERS:
            case SHOW_REMINDERS:
                return RemindersActivity.class;
            case EMERGENCY_HELP:
            case OPEN_EMERGENCY:
            case EMERGENCY_STATUS:
                return EmergencyActivity.class;
            case OPEN_VOICE_ASSISTANT:
                return MainActivity.class;
            case GO_TO_SETTINGS:
                return SettingsActivity.class;
            case OPEN_HISTORY:
                return HistoryActivity.class;
            case GO_HOME:
                return MainActivity.class;
            default:
                return null;
        }
    }

    public CustomTrie getCommandTrie() {
        return commandTrie;
    }

    /**
     * Stage 3D: Validates and executes an AI-proposed structured action through the safe Java engine.
     * Enforces whitelist validation, ContactResolver verification, and confirmation gates.
     */
    public CommandResult processAiProposedAction(com.bemyeyes.app.ai.ActionProposal proposal, String rawSpeech) {
        if (proposal == null || !proposal.hasAction() || proposal.getAction() == null) {
            String speech = (proposal != null && !proposal.getSpokenText().isEmpty())
                    ? proposal.getSpokenText()
                    : "I am listening. How can I help you? (جی فرمائیے)";
            CommandResult result = new CommandResult(CommandAction.UNKNOWN, rawSpeech, normalize(rawSpeech), speech, null, false, true, false);
            return result;
        }

        com.bemyeyes.app.ai.AiActionParser.AiActionResult legacyResult = new com.bemyeyes.app.ai.AiActionParser.AiActionResult(
                proposal.hasAction(),
                proposal.getAction(),
                proposal.getPrimaryEntity(),
                proposal.getSpokenText(),
                proposal.getRawPayload(),
                proposal
        );
        return processAiProposedAction(legacyResult, rawSpeech);
    }

    public CommandResult processAiProposedAction(com.bemyeyes.app.ai.AiActionParser.AiActionResult proposal, String rawSpeech) {
        if (proposal == null || !proposal.hasAction() || proposal.getAction() == null) {
            String speech = (proposal != null && !proposal.getSpokenText().isEmpty())
                    ? proposal.getSpokenText()
                    : "I am listening. How can I help you? (جی فرمائیے)";
            CommandResult result = new CommandResult(CommandAction.UNKNOWN, rawSpeech, normalize(rawSpeech), speech, null, false, true, false);
            conversationContext.recordTurn(rawSpeech, speech, CommandAction.UNKNOWN);
            return result;
        }

        CommandAction action = proposal.getAction();
        String target = proposal.getTarget();
        String spoken = proposal.getSpokenText();

        switch (action) {
            case PHONE_CALL: {
                if (target != null && !target.isEmpty()) {
                    ContactResolver.ContactResolution resolution = contactResolver.resolve(target);
                    if (resolution.getStatus() != ContactResolver.ResolutionStatus.NO_MATCH) {
                        return buildContactResolutionResult(rawSpeech, normalize(rawSpeech), resolution);
                    } else {
                        String feedback = spoken.isEmpty()
                                ? ("No contact found for " + target + ". (کوئی کانٹیکٹ نہیں ملا)")
                                : spoken;
                        CommandResult res = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, normalize(rawSpeech), feedback, null, false, false, true);
                        res.setEntityName(target);
                        res.setEntityType("contact");
                        conversationContext.recordTurn(rawSpeech, feedback, CommandAction.PHONE_CALL);
                        return res;
                    }
                }
                break;
            }
            case WHATSAPP_MESSAGE: {
                if (target != null && !target.isEmpty()) {
                    String feedback = spoken.isEmpty()
                            ? ("Preparing message for " + target + ". Please confirm before sending.")
                            : spoken;
                    CommandResult res = new CommandResult(CommandAction.WHATSAPP_MESSAGE, rawSpeech, normalize(rawSpeech), feedback, null, false, true, true);
                    res.setTargetPackage(AppLauncherManager.PKG_WHATSAPP);
                    res.setEntityName(target);
                    res.setEntityType("contact");
                    res.setExternalAction(true);
                    conversationContext.recordInteraction(CommandAction.WHATSAPP_MESSAGE, "whatsapp", target, null);
                    conversationContext.recordTurn(rawSpeech, feedback, CommandAction.WHATSAPP_MESSAGE);
                    return res;
                }
                break;
            }
            case DEVICE_TORCH: {
                boolean turnOn = "on".equalsIgnoreCase(target) || !target.contains("off");
                String feedback = spoken.isEmpty()
                        ? (turnOn ? "Turning torch ON. (ٹارچ آن کر دی گئی ہے)" : "Turning torch OFF. (ٹارچ بند کر دی گئی ہے)")
                        : spoken;
                CommandResult res = new CommandResult(CommandAction.DEVICE_TORCH, rawSpeech, normalize(rawSpeech), feedback, null, false, true, false);
                res.setEntityType(turnOn ? "on" : "off");
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.DEVICE_TORCH);
                return res;
            }
            case LAUNCH_EXTERNAL_APP: {
                String feedback = spoken.isEmpty()
                        ? ("Opening " + capitalize(target) + ".")
                        : spoken;
                CommandResult res = new CommandResult(CommandAction.LAUNCH_EXTERNAL_APP, rawSpeech, normalize(rawSpeech), feedback, null, false, true, false);
                res.setEntityName(target);
                res.setEntityType("app");
                res.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.LAUNCH_EXTERNAL_APP);
                return res;
            }
            case NAVIGATE_MAPS: {
                String feedback = spoken.isEmpty()
                        ? ("Opening Maps for " + target + ".")
                        : spoken;
                CommandResult res = new CommandResult(CommandAction.NAVIGATE_MAPS, rawSpeech, normalize(rawSpeech), feedback, null, false, true, false);
                res.setTargetPackage(AppLauncherManager.PKG_MAPS);
                res.setEntityName(target);
                res.setEntityType("destination");
                res.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.NAVIGATE_MAPS);
                return res;
            }
            case SEARCH_YOUTUBE: {
                String feedback = spoken.isEmpty()
                        ? ("Searching YouTube for " + target + ".")
                        : spoken;
                CommandResult res = new CommandResult(CommandAction.SEARCH_YOUTUBE, rawSpeech, normalize(rawSpeech), feedback, null, false, true, false);
                res.setTargetPackage(AppLauncherManager.PKG_YOUTUBE);
                res.setEntityName(target);
                res.setEntityType("search_query");
                res.setExternalAction(true);
                conversationContext.recordTurn(rawSpeech, feedback, CommandAction.SEARCH_YOUTUBE);
                return res;
            }
            default:
                break;
        }

        String fallback = spoken.isEmpty() ? "I am here to help. (فرمائیے)" : spoken;
        CommandResult res = new CommandResult(CommandAction.UNKNOWN, rawSpeech, normalize(rawSpeech), fallback, null, false, true, false);
        return res;
    }
}
