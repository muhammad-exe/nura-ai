package com.bemyeyes.app.ai;

import android.util.Log;

import com.bemyeyes.app.voice.CommandAction;

import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Robust Action Parser and Sanitizer for BeMyEyes AI Integration.
 *
 * Responsibilities:
 * 1. Extracts structured action JSON from Gemini / Groq / Qwen output safely.
 * 2. Tolerates multiple delimiter formats (<<<ACTION...ACTION>>>, <<<ACTION...>>>, <<<...>>>).
 * 3. Extracts parameters across variations: "target", "query", "search_query", "name", "message".
 * 4. Validates action against strict Java whitelist and validates required parameters.
 * 5. Completely removes action tags, JSON blocks, ChatML tokens, and internal instructions from spoken text.
 * 6. Never speaks raw JSON, action tags, or internal prompts to TextToSpeech.
 */
public class AiActionParser {

    private static final String TAG = "AiActionParser";

    // Matches multiple delimiter formats
    private static final Pattern ACTION_DELIMITER_PATTERN = Pattern.compile(
            "<<<ACTION\\s*([\\s\\S]*?)\\s*(?:ACTION)?>>>|<<<\\s*(\\{[\\s\\S]*?\\})\\s*>>>",
            Pattern.CASE_INSENSITIVE
    );

    // Matches unclosed or malformed action remnants for stripping
    private static final Pattern REMNANT_ACTION_PATTERN = Pattern.compile(
            "<<<[\\s\\S]*?(?:>>>|$)|\\{[\\s\\S]*?\\}",
            Pattern.CASE_INSENSITIVE
    );

    // ChatML tokens cleanup (strips role headers and turn end markers without deleting turn content)
    private static final Pattern CHATML_PATTERN = Pattern.compile(
            "<\\|im_start\\|>(?:assistant|user|system)?\\s*|<\\|im_end\\|>|<\\|endoftext\\|>",
            Pattern.CASE_INSENSITIVE
    );

    /**
     * Backward-compatible result wrapper for existing caller sites.
     */
    public static class AiActionResult {
        private final boolean hasAction;
        private final CommandAction action;
        private final String target;
        private final String spokenText;
        private final String rawJson;
        private final ActionProposal proposal;

        public AiActionResult(boolean hasAction, CommandAction action, String target, String spokenText, String rawJson, ActionProposal proposal) {
            this.hasAction = hasAction;
            this.action = action;
            this.target = (target != null) ? target.trim() : "";
            this.spokenText = (spokenText != null) ? spokenText.trim() : "";
            this.rawJson = rawJson;
            this.proposal = proposal;
        }

        public AiActionResult(boolean hasAction, CommandAction action, String target, String spokenText, String rawJson) {
            this(hasAction, action, target, spokenText, rawJson, null);
        }

        public boolean hasAction() {
            return hasAction;
        }

        public CommandAction getAction() {
            return action;
        }

        public String getTarget() {
            return target;
        }

        public String getSpokenText() {
            return spokenText;
        }

        public String getRawJson() {
            return rawJson;
        }

        public ActionProposal getProposal() {
            return proposal;
        }
    }

    /**
     * Primary parsing method returning an ActionProposal and sanitized spoken text.
     */
    public static ActionProposal parseProposal(String rawCompletion) {
        AiActionResult result = parse(rawCompletion);
        if (result.getProposal() != null) {
            return result.getProposal();
        }
        return new ActionProposal(
                result.hasAction(),
                result.getAction(),
                result.getTarget(),
                result.getTarget(),
                "",
                result.getSpokenText(),
                result.getRawJson()
        );
    }

    /**
     * Comprehensive parser validating structure, extracting parameters,
     * enforcing whitelist and stripping all JSON from spoken feedback.
     */
    public static AiActionResult parse(String rawCompletion) {
        if (rawCompletion == null || rawCompletion.trim().isEmpty()) {
            return new AiActionResult(false, null, "", "", null);
        }

        String sanitizedText = stripChatMl(rawCompletion);
        String jsonBlock = null;

        Matcher matcher = ACTION_DELIMITER_PATTERN.matcher(sanitizedText);
        if (matcher.find()) {
            jsonBlock = matcher.group(1);
            if (jsonBlock == null || jsonBlock.trim().isEmpty()) {
                jsonBlock = matcher.group(2);
            }
            sanitizedText = matcher.replaceAll("").trim();
        }

        // Even if no delimiter matched, check if completion contains raw JSON block
        if (jsonBlock == null) {
            int openBrace = sanitizedText.indexOf('{');
            int closeBrace = sanitizedText.lastIndexOf('}');
            if (openBrace >= 0 && closeBrace > openBrace) {
                String candidate = sanitizedText.substring(openBrace, closeBrace + 1);
                if (candidate.contains("\"action\"")) {
                    jsonBlock = candidate;
                    sanitizedText = sanitizedText.substring(0, openBrace).trim() + " " + sanitizedText.substring(closeBrace + 1).trim();
                }
            }
        }

        // Clean any remnant <<< ... >>> tags or brackets from spoken text
        sanitizedText = stripRemnants(sanitizedText);

        if (jsonBlock == null || jsonBlock.trim().isEmpty()) {
            // Pure conversational message
            return new AiActionResult(false, null, "", sanitizedText, null);
        }

        // Parse JSON object
        String actionName = "";
        String target = "";
        String query = "";
        String messageText = "";
        String replyOverride = "";

        try {
            JSONObject obj = new JSONObject(jsonBlock);
            actionName = obj.optString("action", "").trim();
            target = obj.optString("target", "").trim();
            query = obj.optString("query", "").trim();
            if (query.isEmpty()) {
                query = obj.optString("search_query", "").trim();
            }
            if (target.isEmpty()) {
                target = obj.optString("name", "").trim();
            }
            messageText = obj.optString("message", "").trim();
            if (messageText.isEmpty()) {
                messageText = obj.optString("text", "").trim();
            }
            replyOverride = obj.optString("reply", "").trim();
        } catch (Throwable t) {
            // Fallback key-value extraction for slightly malformed JSON
            actionName = extractField(jsonBlock, "action");
            target = extractField(jsonBlock, "target");
            if (target.isEmpty()) target = extractField(jsonBlock, "name");
            query = extractField(jsonBlock, "query");
            if (query.isEmpty()) query = extractField(jsonBlock, "search_query");
            messageText = extractField(jsonBlock, "message");
            if (messageText.isEmpty()) messageText = extractField(jsonBlock, "text");
            replyOverride = extractField(jsonBlock, "reply");
        }

        CommandAction action = validateActionWhitelist(actionName);
        if (action == null) {
            // Discard unknown or invalid actions, keep spoken response clean
            return new AiActionResult(false, CommandAction.UNKNOWN, "", sanitizedText, jsonBlock);
        }

        // Parameter harmonization
        String primaryTarget = !target.isEmpty() ? target : query;
        if (query.isEmpty() && !target.isEmpty()) {
            query = target;
        }

        // Validate required parameters per action
        boolean isValid = validateRequiredParameters(action, primaryTarget, query);
        if (!isValid) {
            Log.w(TAG, "Action " + action + " rejected due to missing required parameters.");
            return new AiActionResult(false, CommandAction.UNKNOWN, "", sanitizedText, jsonBlock);
        }

        String finalSpoken = !sanitizedText.isEmpty() ? sanitizedText : replyOverride;
        if (finalSpoken.isEmpty()) {
            finalSpoken = buildDefaultSpokenText(action, primaryTarget);
        }

        ActionProposal proposal = new ActionProposal(
                true,
                action,
                primaryTarget,
                query,
                messageText,
                finalSpoken,
                jsonBlock
        );

        return new AiActionResult(true, action, primaryTarget, finalSpoken, jsonBlock, proposal);
    }

    private static boolean validateRequiredParameters(CommandAction action, String target, String query) {
        switch (action) {
            case SEARCH_YOUTUBE:
                return (query != null && !query.trim().isEmpty()) || (target != null && !target.trim().isEmpty());
            case LAUNCH_EXTERNAL_APP:
                return target != null && !target.trim().isEmpty();
            case WHATSAPP_MESSAGE:
            case PHONE_CALL:
                return target != null && !target.trim().isEmpty();
            case NAVIGATE_MAPS:
                return (target != null && !target.trim().isEmpty()) || (query != null && !query.trim().isEmpty());
            case DEVICE_TORCH:
                return true;
            default:
                return false;
        }
    }

    private static String buildDefaultSpokenText(CommandAction action, String target) {
        switch (action) {
            case SEARCH_YOUTUBE:
                return "Searching YouTube for " + target + ".";
            case LAUNCH_EXTERNAL_APP:
                return "Opening " + target + ".";
            case WHATSAPP_MESSAGE:
                return "Preparing message for " + target + ".";
            case PHONE_CALL:
                return "Calling " + target + "...";
            case NAVIGATE_MAPS:
                return "Navigating to " + target + ".";
            case DEVICE_TORCH:
                return "Toggling torch.";
            default:
                return "Processing request.";
        }
    }

    public static String stripRemnants(String text) {
        if (text == null) return "";
        String cleaned = REMNANT_ACTION_PATTERN.matcher(text).replaceAll("").trim();
        // Remove trailing or leading brackets/delimiters
        cleaned = cleaned.replaceAll("<<<|>>>|<<|>>", "").trim();
        return cleaned;
    }

    private static String stripChatMl(String text) {
        if (text == null) return "";
        return CHATML_PATTERN.matcher(text).replaceAll("").trim();
    }

    private static String extractField(String json, String fieldName) {
        if (json == null || fieldName == null) return "";
        Pattern p = Pattern.compile("\"" + fieldName + "\"\\s*:\\s*\"([^\"]*)\"", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(json);
        if (m.find()) {
            return m.group(1).trim();
        }
        return "";
    }

    public static CommandAction validateActionWhitelist(String actionName) {
        if (actionName == null) return null;
        String normalized = actionName.toUpperCase().trim();

        switch (normalized) {
            case "PHONE_CALL":
            case "CALL_CONTACT":
            case "CALL":
                return CommandAction.PHONE_CALL;
            case "WHATSAPP_MESSAGE":
            case "SEND_WHATSAPP":
            case "SEND_SMS":
                return CommandAction.WHATSAPP_MESSAGE;
            case "LAUNCH_EXTERNAL_APP":
            case "OPEN_APP":
                return CommandAction.LAUNCH_EXTERNAL_APP;
            case "NAVIGATE_MAPS":
            case "OPEN_MAPS":
                return CommandAction.NAVIGATE_MAPS;
            case "SEARCH_YOUTUBE":
            case "YOUTUBE":
                return CommandAction.SEARCH_YOUTUBE;
            case "DEVICE_TORCH":
            case "TOGGLE_TORCH":
            case "FLASHLIGHT":
                return CommandAction.DEVICE_TORCH;
            default:
                return null;
        }
    }
}
