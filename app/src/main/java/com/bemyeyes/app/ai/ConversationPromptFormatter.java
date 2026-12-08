package com.bemyeyes.app.ai;

import com.bemyeyes.app.voice.ConversationContext;

import java.util.List;

/**
 * ChatML prompt formatter for Qwen 2.5 1.5B Instruct.
 *
 * Injects:
 * 1. Accessibility-first bilingual persona (English, Urdu, Roman Urdu)
 * 2. Strict honest offline limitations (no false claims of live internet info)
 * 3. Structured action proposal instructions (<<<ACTION ... ACTION>>>)
 * 4. Sliding window of recent conversation turns for context-aware follow-ups
 */
public class ConversationPromptFormatter {

    public static final String DEFAULT_SYSTEM_PROMPT =
            "You are Nura, an accessible voice assistant for blind users. Speak English, Urdu, and Roman Urdu.\n" +
            "Respond in 1 short friendly sentence using the user's language.\n" +
            "For phone actions, append:\n" +
            "<<<ACTION {\"action\": \"ACTION_TYPE\", \"target\": \"NAME\"} ACTION>>>\n" +
            "Actions: PHONE_CALL, WHATSAPP_MESSAGE, LAUNCH_EXTERNAL_APP, NAVIGATE_MAPS, SEARCH_YOUTUBE, DEVICE_TORCH.";

    /**
     * Builds the complete ChatML prompt string including system instructions,
     * conversation history, and current user input.
     */
    public static String formatPrompt(String currentQuery, ConversationContext context) {
        StringBuilder sb = new StringBuilder();

        // 1. System Block
        sb.append("<|im_start|>system\n")
          .append(DEFAULT_SYSTEM_PROMPT)
          .append("\n<|im_end|>\n");

        // 2. Multi-Turn History (Latest turns for conversational context)
        if (context != null) {
            List<ConversationContext.ConversationTurn> turns = context.getRecentTurns();
            int startIdx = Math.max(0, turns.size() - 2);
            for (int i = startIdx; i < turns.size(); i++) {
                ConversationContext.ConversationTurn turn = turns.get(i);
                // Don't include turn if it's the exact same query currently being processed
                if (currentQuery != null && currentQuery.trim().equalsIgnoreCase(turn.getUserInput().trim())) {
                    continue;
                }
                String cleanReply = AiActionParser.stripRemnants(turn.getAssistantResponse());
                if (turn.getUserInput() != null && !turn.getUserInput().trim().isEmpty()) {
                    sb.append("<|im_start|>user\n")
                      .append(turn.getUserInput().trim())
                      .append("\n<|im_end|>\n");
                }
                if (!cleanReply.isEmpty()) {
                    sb.append("<|im_start|>assistant\n")
                      .append(cleanReply)
                      .append("\n<|im_end|>\n");
                }
            }
        }

        // 3. Current User Turn
        sb.append("<|im_start|>user\n")
          .append(currentQuery != null ? currentQuery.trim() : "")
          .append("\n<|im_end|>\n");

        // 4. Assistant Generation Starter
        sb.append("<|im_start|>assistant\n");

        return sb.toString();
    }
}
