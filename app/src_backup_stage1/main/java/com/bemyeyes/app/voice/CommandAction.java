package com.bemyeyes.app.voice;

/**
 * Enumeration of discrete voice actions supported by BeMyEyes,
 * including in-app navigation, external app launching, and conversational actions.
 */
public enum CommandAction {
    // In-app core actions
    OPEN_READER,
    OPEN_SMART_READER,
    OPEN_OBJECT_DETECTION,
    CREATE_REMINDER,
    EMERGENCY_HELP,
    GO_TO_SETTINGS,
    OPEN_HISTORY,
    WHAT_CAN_YOU_DO,
    HELP,
    GO_HOME,

    // External App & Deep-link actions
    LAUNCH_EXTERNAL_APP,
    SEARCH_YOUTUBE,
    NAVIGATE_MAPS,
    WHATSAPP_MESSAGE,
    PHONE_CALL,
    DEVICE_TORCH,

    // Conversational control
    CANCEL_ACTION,
    CONFIRM_ACTION,

    // Status / Fallbacks
    UNKNOWN,
    EMPTY
}
