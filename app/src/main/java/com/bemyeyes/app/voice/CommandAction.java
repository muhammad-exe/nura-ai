package com.bemyeyes.app.voice;

/**
 * Enumeration of discrete voice actions supported by BeMyEyes,
 * focused on blind accessibility: main voice menu, Smart Reader,
 * Object Detection, Voice Assistant app launching, Reminders, and Emergency SOS.
 */
public enum CommandAction {
    // In-app core actions & Main Voice Menu
    VOICE_MENU_PROMPT,
    OPEN_VOICE_ASSISTANT,
    OPEN_READER,
    OPEN_SMART_READER,
    OPEN_OBJECT_DETECTION,
    OPEN_REMINDERS,
    OPEN_EMERGENCY,
    CREATE_REMINDER,
    SHOW_REMINDERS,
    CANCEL_REMINDER,
    DELETE_ALL_REMINDERS,
    EMERGENCY_HELP,
    EMERGENCY_STATUS,
    SET_EMERGENCY_CONTACT,
    CONFIRM_EMERGENCY_CALL,
    GO_TO_SETTINGS,
    OPEN_HISTORY,
    WHAT_CAN_YOU_DO,
    HELP,
    GO_HOME,

    // External App & Deep-link actions
    LAUNCH_EXTERNAL_APP,
    SEARCH_YOUTUBE,
    NAVIGATE_MAPS,

    // Legacy communication actions (simplified to direct app launching)
    @Deprecated WHATSAPP_MESSAGE,
    @Deprecated WHATSAPP_OPEN_CHAT,
    @Deprecated WHATSAPP_READ_MESSAGES,
    @Deprecated WHATSAPP_CALL,
    @Deprecated WHATSAPP_END_CALL,
    @Deprecated WHATSAPP_VOICE_NOTE,
    @Deprecated SEND_SMS,
    @Deprecated PHONE_CALL,

    // Hardware & Device controls
    DEVICE_TORCH,
    DEVICE_VOLUME,
    DEVICE_BATTERY,
    DEVICE_TIME,
    OPEN_SETTINGS_SHORTCUT,

    // Conversational & Navigation control
    CANCEL_ACTION,
    CONFIRM_ACTION,
    STOP_SPEECH,
    REPEAT_SPEECH,
    GREETING,
    CLARIFY_FOLLOWUP,
    GET_CURRENT_STATE,

    // Visual Scene Understanding (Object Detection)
    SCENE_QUERY_FRONT,
    SCENE_QUERY_RIGHT,
    SCENE_QUERY_LEFT,
    SCENE_QUERY_WHAT_IS_THIS,
    SCENE_QUERY_NEAR_ME,
    SCENE_QUERY_COLOR,
    SCENE_QUERY_SURROUNDINGS,
    SCENE_SCAN_AND_TELL,
    SCENE_STOP_ANNOUNCEMENTS,
    SCENE_START_DETECTION,
    SCENE_EXIT_DETECTION,

    // Smart Reader Voice Commands
    READER_SCAN_PAGE,
    READER_READ_MAIN,
    READER_READ_FULL,
    READER_READ_HEADING,
    READER_PAUSE,
    READER_RESUME,
    READER_STOP,
    READER_REPEAT,
    READER_NEXT_PARAGRAPH,
    READER_PREVIOUS_PARAGRAPH,
    READER_CONFIRM_START,
    READER_REJECT_START,

    // Status / Fallbacks
    UNKNOWN,
    EMPTY
}
