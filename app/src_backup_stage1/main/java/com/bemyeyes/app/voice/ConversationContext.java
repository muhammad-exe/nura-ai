package com.bemyeyes.app.voice;

/**
 * Maintains short-lived conversation context for multi-turn follow-ups,
 * entity resolution, and confirmation safety.
 */
public class ConversationContext {

    private static final long CONTEXT_TTL_MS = 45000; // 45 seconds context window

    private String lastApp;
    private String lastContact;
    private String lastQuery;
    private CommandAction lastAction;
    private boolean awaitingConfirmation;
    private Runnable pendingConfirmationAction;
    private long lastInteractionTime;

    public ConversationContext() {
        clear();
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
            clear();
            return null;
        }
        Runnable action = pendingConfirmationAction;
        clear();
        return action;
    }

    public synchronized boolean isExpired() {
        return (System.currentTimeMillis() - lastInteractionTime) > CONTEXT_TTL_MS;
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

    public synchronized void clear() {
        this.lastApp = null;
        this.lastContact = null;
        this.lastQuery = null;
        this.lastAction = null;
        this.awaitingConfirmation = false;
        this.pendingConfirmationAction = null;
        this.lastInteractionTime = 0;
    }
}
