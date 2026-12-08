package com.bemyeyes.app.voice;

/**
 * Structured result returned by CommandProcessor after speech normalization,
 * intent detection, entity extraction, and context resolution.
 */
public class CommandResult {

    private final CommandAction action;
    private final String rawInput;
    private final String normalizedInput;
    private final String feedbackMessage;
    private final Class<?> targetActivity;
    private final boolean isNavigation;
    private final boolean isSuccess;
    private final boolean requiresConfirmation;

    // Extended entities for Universal App Launching & Public Actions
    private String targetPackage;
    private String entityName;
    private String entityType;
    private boolean isExternalAction;
    private Runnable directAction;

    public CommandResult(
            CommandAction action,
            String rawInput,
            String normalizedInput,
            String feedbackMessage,
            Class<?> targetActivity,
            boolean isNavigation,
            boolean isSuccess,
            boolean requiresConfirmation
    ) {
        this.action = action;
        this.rawInput = rawInput;
        this.normalizedInput = normalizedInput;
        this.feedbackMessage = feedbackMessage;
        this.targetActivity = targetActivity;
        this.isNavigation = isNavigation;
        this.isSuccess = isSuccess;
        this.requiresConfirmation = requiresConfirmation;
        this.targetPackage = null;
        this.entityName = null;
        this.entityType = null;
        this.isExternalAction = false;
        this.directAction = null;
    }

    public static CommandResult empty(String rawInput) {
        return new CommandResult(
                CommandAction.EMPTY,
                rawInput,
                "",
                "I didn't hear anything. Please tap the microphone and try speaking again. (کچھ سنائی نہیں دیا، دوبارہ بولیں)",
                null,
                false,
                false,
                false
        );
    }

    public static CommandResult unknown(String rawInput, String normalizedInput) {
        return new CommandResult(
                CommandAction.UNKNOWN,
                rawInput,
                normalizedInput,
                "I didn't recognize that command. Say 'Help' or 'What can you do' to hear available options. (معذرت، سمجھ نہیں آیا۔ 'مدد' بولیں)",
                null,
                false,
                false,
                false
        );
    }

    public static CommandResult clarification(String rawInput, String prompt) {
        return new CommandResult(
                CommandAction.UNKNOWN,
                rawInput,
                rawInput,
                prompt,
                null,
                false,
                false,
                false
        );
    }

    public CommandAction getAction() {
        return action;
    }

    public String getRawInput() {
        return rawInput;
    }

    public String getNormalizedInput() {
        return normalizedInput;
    }

    public String getFeedbackMessage() {
        return feedbackMessage;
    }

    public Class<?> getTargetActivity() {
        return targetActivity;
    }

    public boolean isNavigation() {
        return isNavigation;
    }

    public boolean isSuccess() {
        return isSuccess;
    }

    public boolean requiresConfirmation() {
        return requiresConfirmation;
    }

    public String getTargetPackage() {
        return targetPackage;
    }

    public void setTargetPackage(String targetPackage) {
        this.targetPackage = targetPackage;
    }

    public String getEntityName() {
        return entityName;
    }

    public void setEntityName(String entityName) {
        this.entityName = entityName;
    }

    public String getEntityType() {
        return entityType;
    }

    public void setEntityType(String entityType) {
        this.entityType = entityType;
    }

    public boolean isExternalAction() {
        return isExternalAction;
    }

    public void setExternalAction(boolean externalAction) {
        isExternalAction = externalAction;
    }

    public Runnable getDirectAction() {
        return directAction;
    }

    public void setDirectAction(Runnable directAction) {
        this.directAction = directAction;
    }
}
