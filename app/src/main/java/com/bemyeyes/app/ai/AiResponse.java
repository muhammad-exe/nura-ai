package com.bemyeyes.app.ai;

/**
 * Standardized AI response encapsulation containing the sanitized spoken text,
 * action proposal, responding provider name, and token metrics.
 */
public class AiResponse {

    private final String spokenText;
    private final ActionProposal actionProposal;
    private final String providerName;
    private final String modelName;
    private final int promptTokens;
    private final int completionTokens;

    public AiResponse(String spokenText,
                      ActionProposal actionProposal,
                      String providerName,
                      String modelName,
                      int promptTokens,
                      int completionTokens) {
        this.spokenText = (spokenText != null) ? spokenText.trim() : "";
        this.actionProposal = (actionProposal != null) ? actionProposal : ActionProposal.empty(this.spokenText);
        this.providerName = (providerName != null) ? providerName : "Unknown";
        this.modelName = (modelName != null) ? modelName : "";
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    public String getSpokenText() {
        return spokenText;
    }

    public ActionProposal getActionProposal() {
        return actionProposal;
    }

    public boolean hasAction() {
        return actionProposal != null && actionProposal.hasAction();
    }

    public String getProviderName() {
        return providerName;
    }

    public String getModelName() {
        return modelName;
    }

    public int getPromptTokens() {
        return promptTokens;
    }

    public int getCompletionTokens() {
        return completionTokens;
    }

    /**
     * Spoken badge indicating which provider generated the response.
     */
    public String getProviderBadge() {
        if ("Gemini".equalsIgnoreCase(providerName)) {
            return "Gemini se jawab mila";
        } else if ("Groq".equalsIgnoreCase(providerName)) {
            return "Groq se jawab mila";
        }
        return providerName + " se jawab mila";
    }
}
