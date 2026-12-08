package com.bemyeyes.app.voice;

import com.bemyeyes.app.accessibility.BeMyEyesAccessibilityService;
import com.bemyeyes.app.utils.ContactResolver;

import java.util.ArrayList;
import java.util.List;

/**
 * Maintains conversation context for multi-turn follow-ups,
 * entity resolution, confirmation safety, and conversational controls (Stop, Repeat, Cancel).
 *
 * Stage 2 Additions:
 * - Rolling 3-turn conversation history
 * - Last spoken assistant message caching for REPEAT
 * - Pending contact disambiguation state (ambiguous candidate list)
 * - Pending multiple phone numbers choice state (Mobile vs Work etc.)
 * - Configurable TTL timeout with safe automatic expiration
 */
public class ConversationContext {

    public static final long DEFAULT_CONTEXT_TTL_MS = 45000; // 45 seconds default context window
    public static final int MAX_TURNS = 3;

    public static class ConversationTurn {
        private final String userInput;
        private final String assistantResponse;
        private final CommandAction action;
        private final long timestamp;

        public ConversationTurn(String userInput, String assistantResponse, CommandAction action) {
            this.userInput = (userInput != null) ? userInput : "";
            this.assistantResponse = (assistantResponse != null) ? assistantResponse : "";
            this.action = action;
            this.timestamp = System.currentTimeMillis();
        }

        public String getUserInput() {
            return userInput;
        }

        public String getAssistantResponse() {
            return assistantResponse;
        }

        public CommandAction getAction() {
            return action;
        }

        public long getTimestamp() {
            return timestamp;
        }
    }

    private long contextTtlMs = DEFAULT_CONTEXT_TTL_MS;
    private final List<ConversationTurn> recentTurns = new ArrayList<>();
    private String lastSpokenResponse;

    private String lastApp;
    private String lastContact;
    private String lastQuery;
    private CommandAction lastAction;

    private boolean awaitingConfirmation;
    private Runnable pendingConfirmationAction;

    private List<ContactResolver.ContactRecord> pendingCandidates;
    private ContactResolver.ContactRecord pendingMultiNumberContact;
    private CommandAction pendingAction;
    private String pendingTargetPhone;
    private String pendingDraftMessage;
    private boolean waitingForDictation;
    private boolean waitingForSpelling;
    private boolean awaitingSpellingConfirmation;
    private String pendingSpelledLetters;
    private String lastReconstructedSpelling;
    private ContactResolver.ContactRecord selectedContact;
    private String selectedContactPhone;
    private int messageNavIndex;

    private NavigationState currentNavigationState = NavigationState.IDLE;
    private String currentForegroundApp;
    private String currentForegroundScreen;
    private String currentWhatsAppContact;
    private String lastCompletedTask;
    private boolean waitingForNextCommand;

    private long lastInteractionTime;

    public ConversationContext() {
        clear();
    }

    public synchronized void setContextTtlMs(long ttlMs) {
        this.contextTtlMs = ttlMs > 0 ? ttlMs : DEFAULT_CONTEXT_TTL_MS;
    }

    public synchronized long getContextTtlMs() {
        return contextTtlMs;
    }

    /**
     * Records a complete conversational turn, maintaining a sliding window of the last 3 turns.
     */
    public synchronized void recordTurn(String userInput, String assistantResponse, CommandAction action) {
        if (recentTurns.size() >= MAX_TURNS) {
            recentTurns.remove(0);
        }
        recentTurns.add(new ConversationTurn(userInput, assistantResponse, action));
        this.lastSpokenResponse = assistantResponse;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized List<ConversationTurn> getRecentTurns() {
        return new ArrayList<>(recentTurns);
    }

    public synchronized int getTurnCount() {
        return recentTurns.size();
    }

    public synchronized void setLastSpokenResponse(String response) {
        if (response != null && !response.trim().isEmpty()) {
            this.lastSpokenResponse = response;
        }
    }

    public synchronized String getLastSpokenResponse() {
        return lastSpokenResponse;
    }

    public synchronized void recordInteraction(CommandAction action, String app, String contact, String query) {
        this.lastAction = action;
        if (app != null && !app.isEmpty()) {
            this.lastApp = app;
        }
        if (contact != null && !contact.isEmpty()) {
            this.lastContact = contact;
        }
        if (query != null && !query.isEmpty()) {
            this.lastQuery = query;
        }
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized void setAwaitingConfirmation(Runnable action) {
        this.awaitingConfirmation = true;
        this.pendingConfirmationAction = action;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized boolean isAwaitingConfirmation() {
        if (isExpired()) {
            clear();
            return false;
        }
        return awaitingConfirmation;
    }

    public synchronized Runnable consumeConfirmationAction() {
        if (!awaitingConfirmation || isExpired()) {
            return null;
        }
        Runnable action = pendingConfirmationAction;
        this.awaitingConfirmation = false;
        this.pendingConfirmationAction = null;
        this.lastInteractionTime = System.currentTimeMillis();
        return action;
    }

    public synchronized void setPendingCandidates(List<ContactResolver.ContactRecord> candidates) {
        this.pendingCandidates = (candidates != null && !candidates.isEmpty()) ? new ArrayList<>(candidates) : null;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized List<ContactResolver.ContactRecord> getPendingCandidates() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingCandidates;
    }

    public synchronized boolean hasPendingCandidates() {
        if (isExpired()) {
            clear();
            return false;
        }
        return pendingCandidates != null && !pendingCandidates.isEmpty();
    }

    public synchronized void setPendingMultiNumberContact(ContactResolver.ContactRecord contact) {
        this.pendingMultiNumberContact = contact;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized ContactResolver.ContactRecord getPendingMultiNumberContact() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingMultiNumberContact;
    }

    public synchronized boolean hasPendingMultiNumbers() {
        if (isExpired()) {
            clear();
            return false;
        }
        return pendingMultiNumberContact != null && pendingMultiNumberContact.hasMultipleNumbers();
    }

    public synchronized void setPendingAction(CommandAction action) {
        this.pendingAction = action;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized CommandAction getPendingAction() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingAction;
    }

    public synchronized void setPendingTargetPhone(String phone) {
        this.pendingTargetPhone = phone;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getPendingTargetPhone() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingTargetPhone;
    }

    public synchronized void setPendingDraftMessage(String draft) {
        this.pendingDraftMessage = draft;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getPendingDraftMessage() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingDraftMessage;
    }

    public synchronized void setWaitingForDictation(boolean waiting) {
        this.waitingForDictation = waiting;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized boolean isWaitingForDictation() {
        if (isExpired()) {
            clear();
            return false;
        }
        return waitingForDictation;
    }

    public synchronized void setWaitingForSpelling(boolean waiting) {
        this.waitingForSpelling = waiting;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized boolean isWaitingForSpelling() {
        if (isExpired()) {
            clear();
            return false;
        }
        return waitingForSpelling;
    }

    public synchronized void setLastReconstructedSpelling(String spelling) {
        this.lastReconstructedSpelling = spelling;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getLastReconstructedSpelling() {
        if (isExpired()) {
            clear();
            return null;
        }
        return lastReconstructedSpelling;
    }

    public synchronized void setAwaitingSpellingConfirmation(boolean awaiting) {
        this.awaitingSpellingConfirmation = awaiting;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized boolean isAwaitingSpellingConfirmation() {
        if (isExpired()) {
            clear();
            return false;
        }
        return awaitingSpellingConfirmation;
    }

    public synchronized void setPendingSpelledLetters(String letters) {
        this.pendingSpelledLetters = letters;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getPendingSpelledLetters() {
        if (isExpired()) {
            clear();
            return null;
        }
        return pendingSpelledLetters;
    }

    public synchronized void appendSpelledLetters(String newLetters) {
        if (newLetters == null || newLetters.isEmpty()) return;
        if (this.pendingSpelledLetters == null) {
            this.pendingSpelledLetters = newLetters;
        } else {
            this.pendingSpelledLetters += newLetters;
        }
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized void setSelectedContact(ContactResolver.ContactRecord contact) {
        this.selectedContact = contact;
        if (contact != null) {
            this.lastContact = contact.getDisplayName();
            if (contact.getPrimaryNumber() != null) {
                this.selectedContactPhone = contact.getPrimaryNumber().getNumber();
            }
        }
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized ContactResolver.ContactRecord getSelectedContact() {
        if (isExpired()) {
            clear();
            return null;
        }
        return selectedContact;
    }

    public synchronized void setSelectedContactPhone(String phone) {
        this.selectedContactPhone = phone;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getSelectedContactPhone() {
        if (isExpired()) {
            clear();
            return null;
        }
        return selectedContactPhone;
    }

    public synchronized int getMessageNavIndex() {
        return messageNavIndex;
    }

    public synchronized void setMessageNavIndex(int index) {
        this.messageNavIndex = index;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized void setNavigationState(NavigationState state) {
        this.currentNavigationState = state != null ? state : NavigationState.IDLE;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized NavigationState getNavigationState() {
        return currentNavigationState;
    }

    public synchronized void setCurrentForegroundApp(String app) {
        this.currentForegroundApp = app;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getCurrentForegroundApp() {
        return currentForegroundApp;
    }

    public synchronized void setCurrentForegroundScreen(String screen) {
        this.currentForegroundScreen = screen;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getCurrentForegroundScreen() {
        return currentForegroundScreen;
    }

    public synchronized void setCurrentWhatsAppContact(String contact) {
        this.currentWhatsAppContact = contact;
        if (contact != null && !contact.isEmpty()) {
            this.lastContact = contact;
        }
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getCurrentWhatsAppContact() {
        return currentWhatsAppContact;
    }

    public synchronized void setLastCompletedTask(String task) {
        this.lastCompletedTask = task;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized String getLastCompletedTask() {
        return lastCompletedTask;
    }

    public synchronized void setWaitingForNextCommand(boolean waiting) {
        this.waitingForNextCommand = waiting;
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized boolean isWaitingForNextCommand() {
        return waitingForNextCommand;
    }

    /**
     * Synchronizes conversational context with real-time accessibility ScreenInfo.
     */
    public synchronized void updateFromScreenInfo(BeMyEyesAccessibilityService.ScreenInfo info) {
        if (info == null) return;

        this.currentForegroundApp = info.getAppName();
        this.currentForegroundScreen = info.getScreenDescription();
        this.currentNavigationState = info.getNavigationState();

        if (info.getContactName() != null && !info.getContactName().isEmpty()) {
            this.currentWhatsAppContact = info.getContactName();
            this.lastContact = info.getContactName();
        } else if (info.getNavigationState() != NavigationState.WHATSAPP_CONVERSATION
                && info.getNavigationState() != NavigationState.WHATSAPP_CALL_SCREEN
                && info.getNavigationState() != NavigationState.WHATSAPP_CALL_CONFIRMATION) {
            // Clears stale contact if user manually navigated away
            this.currentWhatsAppContact = null;
        }
        this.lastInteractionTime = System.currentTimeMillis();
    }

    public synchronized void clearPendingSelections() {
        this.pendingCandidates = null;
        this.pendingMultiNumberContact = null;
        this.pendingAction = null;
        this.pendingTargetPhone = null;
        this.pendingDraftMessage = null;
        this.waitingForDictation = false;
        this.waitingForSpelling = false;
        this.awaitingSpellingConfirmation = false;
        this.pendingSpelledLetters = null;
        this.lastReconstructedSpelling = null;
        this.messageNavIndex = 0;
    }

    public synchronized boolean isExpired() {
        if (lastInteractionTime == 0) return false;
        return (System.currentTimeMillis() - lastInteractionTime) > contextTtlMs;
    }

    public synchronized String getLastApp() {
        if (isExpired()) {
            return null;
        }
        return lastApp;
    }

    public synchronized String getLastContact() {
        if (isExpired()) {
            return null;
        }
        return lastContact;
    }

    public synchronized String getLastQuery() {
        if (isExpired()) {
            return null;
        }
        return lastQuery;
    }

    public synchronized CommandAction getLastAction() {
        if (isExpired()) {
            return null;
        }
        return lastAction;
    }

    /**
     * Clears active transient context (pending actions and selections) safely.
     * Preserves recentTurns and lastSpokenResponse so REPEAT can still function.
     */
    public synchronized void clear() {
        this.lastApp = null;
        this.lastContact = null;
        this.lastQuery = null;
        this.lastAction = null;
        this.awaitingConfirmation = false;
        this.pendingConfirmationAction = null;
        this.pendingCandidates = null;
        this.pendingMultiNumberContact = null;
        this.pendingAction = null;
        this.pendingTargetPhone = null;
        this.pendingDraftMessage = null;
        this.waitingForDictation = false;
        this.waitingForSpelling = false;
        this.awaitingSpellingConfirmation = false;
        this.pendingSpelledLetters = null;
        this.lastReconstructedSpelling = null;
        this.selectedContact = null;
        this.selectedContactPhone = null;
        this.messageNavIndex = 0;
        this.currentNavigationState = NavigationState.IDLE;
        this.currentForegroundApp = null;
        this.currentForegroundScreen = null;
        this.currentWhatsAppContact = null;
        this.lastCompletedTask = null;
        this.waitingForNextCommand = false;
        this.lastInteractionTime = 0;
    }

    /**
     * Resets everything including turn history and last spoken message.
     */
    public synchronized void resetAll() {
        clear();
        this.recentTurns.clear();
        this.lastSpokenResponse = null;
    }
}
