package com.bemyeyes.app.voice;

/**
 * Enumeration representing the current navigation state of the user and application.
 * Used by the state-aware command-by-command navigation engine.
 */
public enum NavigationState {
    IDLE,
    APP_OPENING,
    APP_HOME,
    WHATSAPP_CHAT_LIST,
    WHATSAPP_CONTACT_SEARCH,
    WHATSAPP_CONTACT_CONFIRMATION,
    WHATSAPP_CONTACT_INFO,
    WHATSAPP_CONVERSATION,
    WHATSAPP_MESSAGE_READING,
    WHATSAPP_CALL_CONFIRMATION,
    WHATSAPP_CALL_SCREEN,
    WHATSAPP_VIDEO_CALL_SCREEN,
    WHATSAPP_OTHER_SCREEN,
    OTHER_APP_SCREEN,
    WAITING_FOR_COMMAND,
    WAITING_FOR_CONFIRMATION,
    ERROR
}
