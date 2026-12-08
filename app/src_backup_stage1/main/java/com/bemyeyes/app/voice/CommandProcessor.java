package com.bemyeyes.app.voice;

import com.bemyeyes.app.activities.EmergencyActivity;
import com.bemyeyes.app.activities.HistoryActivity;
import com.bemyeyes.app.activities.MainActivity;
import com.bemyeyes.app.activities.ObjectDetectionActivity;
import com.bemyeyes.app.activities.ReaderActivity;
import com.bemyeyes.app.activities.RemindersActivity;
import com.bemyeyes.app.activities.SettingsActivity;
import com.bemyeyes.app.dsa.CustomTrie;

/**
 * Advanced Bilingual NLU Command Processor for BeMyEyes.
 *
 * Normalizes English, Urdu script, Roman Urdu, and mixed speech,
 * extracts entities (apps, contacts, queries, destinations), manages
 * short-lived conversation context, and safely routes to in-app screens
 * or external applications.
 */
public class CommandProcessor {

    private final CustomTrie commandTrie;
    private final ConversationContext conversationContext;

    public CommandProcessor() {
        this.commandTrie = new CustomTrie();
        this.conversationContext = new ConversationContext();
        registerCommands();
    }

    public ConversationContext getConversationContext() {
        return conversationContext;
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
        register(CommandAction.OPEN_READER.name(), "read document", "Opening Smart Reader.");

        // --- 2. Smart Reader variations ---
        register(CommandAction.OPEN_SMART_READER.name(), "open smart reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_SMART_READER.name(), "smart reader", "Opening Smart Reader.");
        register(CommandAction.OPEN_SMART_READER.name(), "smart reader kholo", "Opening Smart Reader.");

        // --- 3. Object Detection ---
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "open object detection", "Opening Object Detection. (آبجیکٹ ڈیٹیکشن کھول رہے ہیں)");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detection", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "object detection kholo", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "detect objects", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "detect object", "Opening Object Detection.");
        register(CommandAction.OPEN_OBJECT_DETECTION.name(), "cheezain dekho", "Opening Object Detection.");

        // --- 4. Reminders ---
        register(CommandAction.CREATE_REMINDER.name(), "create reminder", "Opening Voice Reminders. (ریمائنڈرز کھول رہے ہیں)");
        register(CommandAction.CREATE_REMINDER.name(), "reminder", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "reminder kholo", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "set reminder", "Opening Voice Reminders.");
        register(CommandAction.CREATE_REMINDER.name(), "aaj ka reminder batao", "Opening Voice Reminders. (آج کے ریمائنڈرز دیکھ رہے ہیں)");
        register(CommandAction.CREATE_REMINDER.name(), "reminder batao", "Opening Voice Reminders.");

        // --- 5. Emergency SOS (Strict safety gate) ---
        register(CommandAction.EMERGENCY_HELP.name(), "emergency help", "Opening Emergency SOS. Please confirm before sending alerts. (ایمرجنسی ایس او ایس کھول رہے ہیں، تصدیق ضروری ہے)");
        register(CommandAction.EMERGENCY_HELP.name(), "emergency", "Opening Emergency SOS. Please confirm before sending alerts.");
        register(CommandAction.EMERGENCY_HELP.name(), "sos", "Opening Emergency SOS.");
        register(CommandAction.EMERGENCY_HELP.name(), "call for help", "Opening Emergency SOS.");
        register(CommandAction.EMERGENCY_HELP.name(), "madad chahiye", "Opening Emergency SOS. Please confirm before alerts.");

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

        String normalized = normalize(rawSpeech);
        if (normalized.isEmpty()) {
            return CommandResult.empty(rawSpeech);
        }

        // 1. Check for immediate cancellation intent
        if (isCancellation(normalized)) {
            conversationContext.clear();
            return new CommandResult(
                    CommandAction.CANCEL_ACTION,
                    rawSpeech,
                    normalized,
                    "Cancelled. How else can I help? (منسوخ کر دیا گیا، فرمائیے؟)",
                    null,
                    false,
                    true,
                    false
            );
        }

        // 2. Check for confirmation response if waiting for confirmation
        if (conversationContext.isAwaitingConfirmation() && isConfirmation(normalized)) {
            Runnable action = conversationContext.consumeConfirmationAction();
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
            return result;
        }

        // 3. Search exact match in CustomTrie
        CustomTrie.MatchResult match = commandTrie.search(normalized);

        // 4. Longest prefix match in CustomTrie
        if (!match.isMatched()) {
            match = commandTrie.findLongestPrefixMatch(normalized);
        }

        if (match.isMatched()) {
            CommandAction action = CommandAction.valueOf(match.getCommandKey());
            Class<?> targetActivity = resolveTargetActivity(action);
            conversationContext.recordInteraction(action, null, null, null);
            return new CommandResult(
                    action,
                    rawSpeech,
                    normalized,
                    match.getFeedbackMessage(),
                    targetActivity,
                    (targetActivity != null),
                    true,
                    (action == CommandAction.EMERGENCY_HELP)
            );
        }

        // 5. Intelligent Entity & Intent Extraction (Advanced NLU Pipeline)
        CommandResult advancedResult = extractAdvancedIntent(rawSpeech, normalized);
        if (advancedResult != null) {
            return advancedResult;
        }

        // 6. Unknown fallback with clarification
        return CommandResult.unknown(rawSpeech, normalized);
    }

    private CommandResult extractAdvancedIntent(String rawSpeech, String text) {
        // --- A. Device Torch / Flashlight Control ---
        if (text.contains("torch") || text.contains("flashlight") || text.contains("batti")) {
            boolean turnOn = text.contains("on") || text.contains("chala") || text.contains("jalao") || text.contains("kholo");
            String feedback = turnOn ? "Turning torch ON. (ٹارچ آن کر دی گئی ہے)" : "Turning torch OFF. (ٹارچ بند کر دی گئی ہے)";
            CommandResult result = new CommandResult(CommandAction.DEVICE_TORCH, rawSpeech, text, feedback, null, false, true, false);
            result.setEntityType(turnOn ? "on" : "off");
            return result;
        }

        // --- B. Google Maps / Direction Intent ---
        if (text.contains("rasta") || text.contains("direction") || text.contains("maps") || text.contains("map")) {
            String destination = extractDestination(text);
            String feedback = (destination != null && !destination.isEmpty())
                    ? "Opening Maps for directions to " + destination + ". (گوگل میپس پر راستہ دکھا رہے ہیں)"
                    : "Opening Google Maps. (گوگل میپس کھول رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.NAVIGATE_MAPS, rawSpeech, text, feedback, null, false, true, false);
            result.setTargetPackage(AppLauncherManager.PKG_MAPS);
            result.setEntityName(destination);
            result.setEntityType("destination");
            result.setExternalAction(true);
            conversationContext.recordInteraction(CommandAction.NAVIGATE_MAPS, "maps", null, destination);
            return result;
        }

        // --- C. YouTube Video Search Intent ---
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

        // --- D. Contextual Follow-up Search (e.g. YouTube open -> "Ab cricket search karo") ---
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

        // --- E. Messaging Intent (e.g., "Ali ko WhatsApp par message karo", "Message Ali") ---
        if (text.contains("message") || text.contains("text") || text.contains("bhejna") || text.contains("bhejo") || text.contains("chat")) {
            String contact = extractContact(text);
            boolean isWhatsApp = text.contains("whatsapp") || "whatsapp".equals(conversationContext.getLastApp());
            if (contact != null && !contact.isEmpty()) {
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

        // --- F. Phone Call Intent (e.g., "Ali ko call karo", "Call phone") ---
        if (text.contains("call") || text.contains("phone")) {
            String contact = extractContact(text);
            String feedback = (contact != null && !contact.isEmpty())
                    ? "Opening dialer for " + contact + ". Please confirm the call. (" + contact + " کو کال ملانے سے پہلے تصدیق کریں)"
                    : "Opening Phone Dialer. (فون ڈائلر کھول رہے ہیں)";
            CommandResult result = new CommandResult(CommandAction.PHONE_CALL, rawSpeech, text, feedback, null, false, true, true);
            result.setEntityName(contact);
            result.setEntityType("contact");
            result.setExternalAction(true);
            return result;
        }

        // --- G. Universal External App Launching ---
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

    private String extractAppToLaunch(String text) {
        String[] apps = {"whatsapp", "youtube", "instagram", "facebook", "maps", "chrome", "gmail", "play store", "camera", "gallery"};
        for (String app : apps) {
            if (text.contains(app)) {
                return app;
            }
        }
        return null;
    }

    private String extractContact(String text) {
        // Examples: "ali ko message", "ali ki chat", "message to ali", "ali ko call"
        String cleaned = text.replace("whatsapp", "").replace("par", "").replace("message", "")
                .replace("bhejna", "").replace("bhejo", "").replace("hai", "").replace("mujhe", "")
                .replace("karo", "").replace("chat", "").replace("kholo", "").replace("call", "").trim();

        if (cleaned.contains(" ko ")) {
            return cleaned.substring(0, cleaned.indexOf(" ko ")).trim();
        }
        if (cleaned.endsWith(" ko")) {
            return cleaned.substring(0, cleaned.length() - 3).trim();
        }
        if (cleaned.contains(" ki ")) {
            return cleaned.substring(0, cleaned.indexOf(" ki ")).trim();
        }
        if (cleaned.endsWith(" ki")) {
            return cleaned.substring(0, cleaned.length() - 3).trim();
        }
        if (cleaned.startsWith("to ")) {
            return cleaned.substring(3).trim();
        }

        // Single word residual may be the contact name
        if (!cleaned.isEmpty() && !cleaned.contains(" ")) {
            return cleaned;
        }
        return null;
    }

    private String extractDestination(String text) {
        // e.g. "mujhe ghar ka rasta dikhao" -> "ghar"
        if (text.contains(" ka rasta")) {
            String before = text.substring(0, text.indexOf(" ka rasta")).replace("mujhe", "").trim();
            if (!before.isEmpty()) return before;
        }
        if (text.contains("to ")) {
            return text.substring(text.indexOf("to ") + 3).trim();
        }
        if (text.contains("ghar")) return "ghar";
        return null;
    }

    private String extractSearchQuery(String text) {
        // e.g. "ab cricket search karo" -> "cricket"
        String cleaned = text.replace("ab ", "").replace("youtube", "").replace("par", "").trim();
        if (cleaned.contains("search karo")) {
            return cleaned.replace("search karo", "").trim();
        }
        if (cleaned.startsWith("search ")) {
            return cleaned.substring(7).trim();
        }
        if (cleaned.contains("dhundo")) {
            return cleaned.replace("dhundo", "").trim();
        }
        return cleaned.replace("search", "").trim();
    }

    private String extractQueryAfterKeyword(String text, String keyword) {
        int idx = text.indexOf(keyword);
        if (idx != -1) {
            String remainder = text.substring(idx + keyword.length()).replace("par", "").replace("chalao", "").replace("search", "").replace("karo", "").trim();
            if (!remainder.isEmpty()) return remainder;
        }
        return null;
    }

    private boolean isCancellation(String text) {
        return text.equals("ruko") || text.equals("cancel") || text.equals("band karo")
                || text.equals("khatam karo") || text.equals("stop") || text.equals("منسوخ کرو");
    }

    private boolean isConfirmation(String text) {
        return text.equals("haan") || text.equals("yes") || text.equals("theek hai")
                || text.equals("confirm") || text.equals("bhejo") || text.equals("ok");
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
                return RemindersActivity.class;
            case EMERGENCY_HELP:
                return EmergencyActivity.class;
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
}
