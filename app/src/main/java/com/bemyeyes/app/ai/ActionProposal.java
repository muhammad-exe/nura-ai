package com.bemyeyes.app.ai;

import com.bemyeyes.app.voice.CommandAction;

/**
 * Common internal structured action proposal format produced by either Gemini or Groq,
 * validated and executed by the Java phone control safety layer.
 */
public class ActionProposal {

    private final boolean hasAction;
    private final CommandAction action;
    private final String target;
    private final String query;
    private final String messageText;
    private final String spokenText;
    private final String rawPayload;

    public ActionProposal(boolean hasAction,
                          CommandAction action,
                          String target,
                          String query,
                          String messageText,
                          String spokenText,
                          String rawPayload) {
        this.hasAction = hasAction;
        this.action = (action != null) ? action : CommandAction.UNKNOWN;
        this.target = (target != null) ? target.trim() : "";
        this.query = (query != null) ? query.trim() : "";
        this.messageText = (messageText != null) ? messageText.trim() : "";
        this.spokenText = (spokenText != null) ? spokenText.trim() : "";
        this.rawPayload = (rawPayload != null) ? rawPayload.trim() : "";
    }

    public static ActionProposal empty(String spokenText) {
        return new ActionProposal(false, CommandAction.UNKNOWN, "", "", "", spokenText, null);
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

    public String getQuery() {
        return query;
    }

    public String getMessageText() {
        return messageText;
    }

    public String getSpokenText() {
        return spokenText;
    }

    public String getRawPayload() {
        return rawPayload;
    }

    /**
     * Resolves the primary entity name (target or query) for downstream execution.
     */
    public String getPrimaryEntity() {
        if (!query.isEmpty()) return query;
        if (!target.isEmpty()) return target;
        return "";
    }
}
